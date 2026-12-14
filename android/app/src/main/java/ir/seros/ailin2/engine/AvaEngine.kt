package ir.seros.ailin2.engine

import android.app.ActivityManager
import android.content.Context
import android.os.UserManager
import android.util.LruCache
import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import ir.seros.ailin2.data.DictEntry
import ir.seros.ailin2.data.FaVoice
import ir.seros.ailin2.data.SettingsState
import java.io.File
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import java.nio.LongBuffer
import kotlin.math.abs

/**
 * Multi-Profile Bilingual Offline TTS Engine for Ailin:
 * - Supports 3 selectable voice profiles (Velvet, Classic v1.0, Legacy v1 Hybrid 33) on unified FP32 `tiny-ava-v2.onnx`
 * - Seamless inline Persian (ByT5 KV-Cache G2P + fa_lexicon) + English (embedded eSpeak NG 1.52.0 `en-us`)
 * - Native C++ DSP pipeline outputting 24 kHz 16-bit Stereo with profile-specific acoustic voicing
 */
class AvaEngine private constructor(private val appContext: Context) {

    companion object {
        const val SAMPLE_RATE = 24_000
        private const val PEAK = 0.96f
        private const val MAX_G2P_LEN = 256
        private const val MAX_TOKENS = 512
        private const val MAX_NEURAL_SPEED = 1.30f
        private const val MIN_NEURAL_SPEED = 0.75f
        private const val SPAN_GAP_SAMPLES = 240 // 10 ms @ 24 kHz

        @Volatile
        private var instance: AvaEngine? = null

        fun getInstance(context: Context): AvaEngine {
            return instance ?: synchronized(this) {
                instance ?: AvaEngine(context.applicationContext).also { instance = it }
            }
        }
    }

    private val loadLock = Any()
    private val g2pLock = Any()
    private val ttsLock = Any()

    private var ortEnv: OrtEnvironment? = null
    private var g2pEncoder: OrtSession? = null
    private var g2pDecoder: OrtSession? = null
    private var ttsSession: OrtSession? = null
    private var enPhonemizer: AvaEnglishPhonemizer? = null

    private val kbCache = LruCache<String, ByteArray>(256)
    private val phraseCache = LruCache<String, ByteArray>(512)
    private val g2pCache = LruCache<String, String>(2048)

    @Volatile
    private var cachedDictEntries: List<DictEntry>? = null
    @Volatile
    private var cachedCompiledDict: AvaTextNormalizer.CompiledDict? = null

    @Volatile
    var isLoaded: Boolean = false
        private set

    fun ensureLoaded() {
        if (isLoaded) return
        synchronized(loadLock) {
            if (isLoaded) return
            val env = OrtEnvironment.getEnvironment()
            ortEnv = env
            val cores = Runtime.getRuntime().availableProcessors()
            val am = appContext.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
            val memInfo = ActivityManager.MemoryInfo().also { runCatching { am?.getMemoryInfo(it) } }
            val isLowRam = (am?.isLowRamDevice == true) ||
                (memInfo.totalMem > 0L && memInfo.totalMem <= 3L * 1024L * 1024L * 1024L)
            val optLevel = if (isLowRam) {
                OrtSession.SessionOptions.OptLevel.BASIC_OPT
            } else {
                OrtSession.SessionOptions.OptLevel.ALL_OPT
            }

            // Autoregressive ByT5 decoder is latency-sensitive and runs faster single-threaded without barrier overhead
            val g2pOpts = OrtSession.SessionOptions().apply {
                setIntraOpNumThreads(1)
                setInterOpNumThreads(1)
                setOptimizationLevel(optLevel)
            }
            val ttsOpts = OrtSession.SessionOptions().apply {
                setIntraOpNumThreads(if (isLowRam) cores.coerceIn(1, 2) else cores.coerceIn(2, 4))
                setInterOpNumThreads(1)
                setOptimizationLevel(optLevel)
            }

            val modelDir = ensureModelsOnDisk()

            val espeakOk = Ailin2Native.isAvailable && Ailin2Native.nativeInitEspeak(modelDir.absolutePath)
            val espeakFn: ((String) -> String)? = if (espeakOk) Ailin2Native::nativeEspeakIpa else null
            if (espeakFn != null) {
                // Embedded eSpeak NG handles English directly; avoid burning ~40 MB heap on 125k-word HashMap
                enPhonemizer = AvaEnglishPhonemizer(emptyMap(), espeakFn = espeakFn)
            } else {
                appContext.assets.open("models/en/lexicon_en.tsv").use { stream ->
                    enPhonemizer = AvaEnglishPhonemizer.loadFromStream(stream, espeakFn = null)
                }
            }
            runCatching {
                appContext.assets.open("models/fa/fa_lexicon.tsv").use { stream ->
                    AilinFaLexicon.loadFromStream(stream)
                }
            }
            runCatching {
                appContext.assets.open("models/fa/fa_emoji.tsv").use { stream ->
                    AilinEmojiMapper.loadFromStream(stream)
                }
            }

            g2pEncoder = env.createSession(File(modelDir, "fa/g2p_encoder.onnx").absolutePath, g2pOpts)
            g2pDecoder = env.createSession(File(modelDir, "fa/g2p_decoder.onnx").absolutePath, g2pOpts)
            ttsSession = env.createSession(File(modelDir, "fa/tiny-ava-v2.onnx").absolutePath, ttsOpts)

            isLoaded = true
        }
    }

    private fun ensureModelsOnDisk(): File {
        val unlocked = runCatching {
            appContext.getSystemService(UserManager::class.java)?.isUserUnlocked ?: true
        }.getOrDefault(true)
        val dpFilesDir = appContext.createDeviceProtectedStorageContext().filesDir
        val staleNames = listOf(
            "ailin_models_v1", "ailin_models_v2", "ailin_models_v3", "ailin_models_v4",
            "ailin2_models_v1", "ailin2_models_v2",
        )
        for (stale in staleNames) {
            val dpOld = File(dpFilesDir, stale)
            if (dpOld.exists()) runCatching { dpOld.deleteRecursively() }
            if (unlocked) {
                val ceOld = File(appContext.filesDir, stale)
                if (ceOld.exists()) runCatching { ceOld.deleteRecursively() }
            }
        }
        val dir = File(dpFilesDir, "ailin2_models_v3")
        val stamp = File(dir, ".ready_ailin2_v3")
        if (stamp.exists()) return dir
        if (!dir.exists()) dir.mkdirs()

        copyAssetTree("models/fa", File(dir, "fa"))
        copyAssetTree("espeak-ng-data", File(dir, "espeak-ng-data"))
        stamp.writeText("ok")
        return dir
    }

    private fun copyAssetTree(assetPath: String, outDir: File) {
        val list = appContext.assets.list(assetPath) ?: return
        if (list.isEmpty()) {
            outDir.parentFile?.mkdirs()
            if (outDir.exists() && outDir.length() > 0L) return
            val tmp = File(outDir.parentFile, "${outDir.name}.tmp")
            appContext.assets.open(assetPath).use { input ->
                FileOutputStream(tmp).use { output -> input.copyTo(output, bufferSize = 32768) }
            }
            tmp.renameTo(outDir)
            return
        }
        if (!outDir.exists()) outDir.mkdirs()
        for (child in list) {
            copyAssetTree("$assetPath/$child", File(outDir, child))
        }
    }

    fun clearPhraseCache() {
        kbCache.evictAll()
        phraseCache.evictAll()
        cachedDictEntries = null
        cachedCompiledDict = null
    }

    private fun getCompiledDict(entries: List<DictEntry>): AvaTextNormalizer.CompiledDict? {
        if (entries === cachedDictEntries) return cachedCompiledDict
        val map = entries.associate { it.source to it.replacement }
        val compiled = AvaTextNormalizer.compileCustomDictionary(map)
        cachedDictEntries = entries
        cachedCompiledDict = compiled
        return compiled
    }

    private fun runG2pClause(clause: String, isCancelled: () -> Boolean): String {
        g2pCache.get(clause)?.let { return it }

        val env = ortEnv ?: return ""
        val enc = g2pEncoder ?: return ""
        val dec = g2pDecoder ?: return ""

        val repr1 = synchronized(g2pLock) {
            g2pCache.get(clause)?.let { return it }
            if (isCancelled()) return ""

            val inIds = AvaPhonemeMapper.byt5Encode(clause)
            val srcLen = inIds.size.toLong()
            val attn = LongArray(inIds.size) { 1L }

            val inTensor = OnnxTensor.createTensor(env, LongBuffer.wrap(inIds), longArrayOf(1L, srcLen))
            val attnTensor = OnnxTensor.createTensor(env, LongBuffer.wrap(attn), longArrayOf(1L, srcLen))
            val encOut = try {
                enc.run(mapOf("input_ids" to inTensor, "attention_mask" to attnTensor))
            } finally {
                inTensor.close()
                attnTensor.close()
            }

            val ck0 = encOut.get("cross_k0").get() as OnnxTensor
            val cv0 = encOut.get("cross_v0").get() as OnnxTensor
            val ck1 = encOut.get("cross_k1").get() as OnnxTensor
            val cv1 = encOut.get("cross_v1").get() as OnnxTensor

            val initEmptyKv = OnnxTensor.createTensor(env, FloatBuffer.allocate(0), longArrayOf(1L, 6L, 0L, 64L))
            var pk0 = initEmptyKv
            var pv0 = initEmptyKv
            var pk1 = initEmptyKv
            var pv1 = initEmptyKv
            var curResult: OrtSession.Result? = null
            var curTok = 0L
            val outIds = ArrayList<Int>(96)

            val maxSteps = minOf(MAX_G2P_LEN, clause.length * 2 + 16)
            try {
                for (step in 0 until maxSteps) {
                    if (isCancelled()) return ""
                    val decInTensor = OnnxTensor.createTensor(
                        env,
                        LongBuffer.wrap(longArrayOf(curTok)),
                        longArrayOf(1L, 1L),
                    )
                    val nextResult = try {
                        dec.run(
                            mapOf(
                                "decoder_input_id" to decInTensor,
                                "past_k0" to pk0,
                                "past_v0" to pv0,
                                "past_k1" to pk1,
                                "past_v1" to pv1,
                                "cross_k0" to ck0,
                                "cross_v0" to cv0,
                                "cross_k1" to ck1,
                                "cross_v1" to cv1,
                            )
                        )
                    } finally {
                        decInTensor.close()
                    }
                    curResult?.close()
                    curResult = nextResult
                    val nextId = (nextResult.get("next_id").get() as OnnxTensor).longBuffer.get(0).toInt()
                    if (nextId == 1) break
                    outIds.add(nextId)
                    curTok = nextId.toLong()
                    pk0 = nextResult.get("present_k0").get() as OnnxTensor
                    pv0 = nextResult.get("present_v0").get() as OnnxTensor
                    pk1 = nextResult.get("present_k1").get() as OnnxTensor
                    pv1 = nextResult.get("present_v1").get() as OnnxTensor
                }
            } finally {
                curResult?.close()
                initEmptyKv.close()
                encOut.close()
            }
            AvaPhonemeMapper.byt5Decode(outIds)
        }

        if (repr1.isNotBlank() && !isCancelled()) {
            g2pCache.put(clause, repr1)
        }
        return repr1
    }

    fun synthesizeStreamingPcm16(
        rawText: String,
        settings: SettingsState,
        speedScale: Float = 1.0f,
        pitchDeltaSt: Float = 0.0f,
        faVoiceOverride: FaVoice? = null,
        defaultLang: LanguageSpanSplitter.Lang = LanguageSpanSplitter.Lang.FA,
        isCancelled: () -> Boolean = { false },
        onPcmChunk: (ByteArray) -> Boolean,
    ) {
        ensureLoaded()
        if (isCancelled()) return

        val prepared = if (settings.enableEmojis) {
            AilinEmojiMapper.replaceEmojis(rawText)
        } else {
            rawText
        }

        val activeVoice = faVoiceOverride ?: settings.faVoice
        val clauses = AvaTextNormalizer.splitSentences(prepared, maxChunkChars = 75, firstChunkMax = 32)
        for (clause in clauses) {
            if (isCancelled()) return
            val cont = synthesizeClauseUnified(
                rawClause = clause,
                settings = settings,
                voice = activeVoice,
                speedScale = speedScale,
                pitchDeltaSt = pitchDeltaSt,
                defaultLang = defaultLang,
                isCancelled = isCancelled,
                onPcmChunk = onPcmChunk,
            )
            if (!cont || isCancelled()) return
        }
    }

    fun synthesizeAllPcm16(
        rawText: String,
        settings: SettingsState,
        speedScale: Float = 1.0f,
        pitchDeltaSt: Float = 0.0f,
        faVoiceOverride: FaVoice? = null,
        defaultLang: LanguageSpanSplitter.Lang = LanguageSpanSplitter.Lang.FA,
        isCancelled: () -> Boolean = { false },
    ): ByteArray {
        val parts = mutableListOf<ByteArray>()
        synthesizeStreamingPcm16(
            rawText = rawText,
            settings = settings,
            speedScale = speedScale,
            pitchDeltaSt = pitchDeltaSt,
            faVoiceOverride = faVoiceOverride,
            defaultLang = defaultLang,
            isCancelled = isCancelled,
        ) { chunk ->
            parts.add(chunk)
            true
        }
        if (parts.isEmpty() || isCancelled()) return ByteArray(0)
        if (parts.size == 1) return parts[0]
        val total = parts.sumOf { it.size }
        return ByteArray(total).also { dst ->
            var off = 0
            for (p in parts) {
                p.copyInto(dst, off)
                off += p.size
            }
        }
    }

    private fun synthesizeClauseUnified(
        rawClause: String,
        settings: SettingsState,
        voice: FaVoice,
        speedScale: Float,
        pitchDeltaSt: Float,
        defaultLang: LanguageSpanSplitter.Lang,
        isCancelled: () -> Boolean,
        onPcmChunk: (ByteArray) -> Boolean,
    ): Boolean {
        ensureLoaded()
        if (isCancelled()) return false

        val tuning = settings.voiceTuning
        val targetSpeed = (tuning.speed * speedScale).coerceIn(0.65f, 3.5f)
        val neuralSpeed = targetSpeed.coerceIn(MIN_NEURAL_SPEED, MAX_NEURAL_SPEED)
        val sonicFactor = targetSpeed / neuralSpeed
        val faPitchSt = (voice.faPitchSt + tuning.pitchSemitones + pitchDeltaSt).coerceIn(-9.5f, 6.0f)
        val enPitchSt = (voice.enPitchSt + tuning.pitchSemitones + pitchDeltaSt).coerceIn(-9.5f, 6.0f)
        val faPitchRange = (voice.faPitchRange * tuning.pitchRange).coerceIn(0.40f, 1.40f)
        val enPitchRange = (voice.enPitchRange * tuning.pitchRange).coerceIn(0.40f, 1.40f)
        val vol = Math.pow(10.0, tuning.gainDb.toDouble() / 20.0).toFloat()

        // 1. FAST PATH: Single keyboard character / punctuation / ZWNJ
        if (settings.enableKeyboardNames) {
            val kbRepr1 = AvaKeyboardPhonemes.lookupSingleCharRepr1(rawClause, defaultLang)
            if (kbRepr1 != null) {
                val kbKey = "KB|${voice.id}|$rawClause|${"%.2f".format(targetSpeed)}|${"%.1f".format(faPitchSt)}|${"%.2f".format(faPitchRange)}|${"%.2f".format(tuning.gainDb)}|${settings.enableStudioFilter}|${settings.autoBalanceLoudness}"
                if (settings.enablePhraseCache) {
                    kbCache.get(kbKey)?.let { return onPcmChunk(it) }
                }
                val words = AvaPhonemeMapper.repr1ToWords(kbRepr1)
                val tokenized = AvaPhonemeMapper.buildTokenSequence(listOf(false to words))
                    ?: return true
                val rawWave = runTtsForTokenized(
                    tokenized = tokenized,
                    voiceId = voice.faVoiceIndex,
                    neuralSpeed = neuralSpeed,
                    pitchShift = faPitchSt * 0.058f,
                    pitchRange = faPitchRange,
                    isCancelled = isCancelled,
                )
                if (rawWave.isEmpty() || isCancelled()) return false
                val cleaned = cleanSpanAudio(rawWave, isEn = false, profileId = voice.profileId, settings = settings)
                val pcm = masterToStereoPcm16(cleaned, sonicFactor, vol, isCharMode = true, profileId = voice.profileId, settings = settings)
                if (pcm.isEmpty() || isCancelled()) return false
                if (settings.enablePhraseCache) kbCache.put(kbKey, pcm)
                return onPcmChunk(pcm)
            }
        }

        val strippedClause = rawClause.trim()
        val isSingleAscii = strippedClause.length == 1 && strippedClause[0].code < 128 && strippedClause[0].isLetterOrDigit()
        val cleanedRaw = LanguageSpanSplitter.stripEmojisAndNoise(rawClause)
        if (cleanedRaw.isBlank()) return true

        val cacheKey = if (settings.enablePhraseCache && (isSingleAscii || cleanedRaw.length <= 60)) {
            "${voice.id}|$cleanedRaw|${defaultLang.name}|$isSingleAscii|${settings.enableEnglishIpa}|${settings.convertNumbers}|" +
                "${settings.enableStudioFilter}|${settings.autoBalanceLoudness}|" +
                "${"%.2f".format(targetSpeed)}|${"%.1f".format(faPitchSt)}|${"%.2f".format(faPitchRange)}|${"%.2f".format(tuning.gainDb)}"
        } else null

        if (cacheKey != null) {
            phraseCache.get(cacheKey)?.let { return onPcmChunk(it) }
        }

        val compiledDict = getCompiledDict(settings.customDictionary)
        val withCustom = AvaTextNormalizer.applyCompiledDictionary(cleanedRaw, compiledDict)
        val normalized = AvaTextNormalizer.normalize(
            text = withCustom,
            convertNumbers = settings.convertNumbers,
            convertEnglishUi = !settings.enableEnglishIpa,
            customDictionary = emptyMap(),
        )
        if (normalized.isBlank()) return true

        val withMark = if (isSingleAscii) normalized else AvaTextNormalizer.ensureTerminalMark(normalized)
        val punctChunks = AvaPhonemeMapper.splitPunctChunks(withMark)
        val lex = enPhonemizer

        // Group adjacent same-language chunks so Persian & English use their tuned slots & pitch while sharing Voice #5 timbre
        data class LangRun(val lang: LanguageSpanSplitter.Lang, val chunks: MutableList<Pair<Boolean, Any>>)
        val langRuns = mutableListOf<LangRun>()

        for ((isPunct, piece) in punctChunks) {
            if (isCancelled()) return false
            if (isPunct) {
                langRuns.lastOrNull()?.chunks?.add(true to piece)
                continue
            }
            val spans = if (settings.enableEnglishIpa && lex != null) {
                LanguageSpanSplitter.split(piece, defaultLang = defaultLang, alreadyCleaned = true)
            } else {
                listOf(LanguageSpanSplitter.Span(LanguageSpanSplitter.Lang.FA, piece))
            }
            for (span in spans) {
                if (isCancelled()) return false
                val words: List<List<Pair<String, Int>>> = when (span.lang) {
                    LanguageSpanSplitter.Lang.FA -> {
                        if (span.text.any { it.isLetterOrDigit() }) {
                            AilinFaLexicon.phonemizePersianSpan(span.text) { subClause ->
                                runG2pClause(subClause, isCancelled)
                            }
                        } else emptyList()
                    }
                    LanguageSpanSplitter.Lang.EN -> {
                        val ew = lex?.englishToWords(span.text, isCharMode = isSingleAscii).orEmpty()
                        if (ew.isNotEmpty()) {
                            ew
                        } else if (span.text.any { it.isLetterOrDigit() }) {
                            val repr1 = runG2pClause(span.text, isCancelled)
                            if (isCancelled()) return false
                            if (repr1.isNotBlank()) AvaPhonemeMapper.repr1ToWords(repr1) else emptyList()
                        } else emptyList()
                    }
                }
                if (isCancelled()) return false
                if (words.isEmpty()) continue
                val prev = langRuns.lastOrNull()
                if (prev != null && prev.lang == span.lang) {
                    prev.chunks.add(false to words)
                } else {
                    langRuns.add(LangRun(span.lang, mutableListOf(false to words)))
                }
            }
        }

        if (langRuns.isEmpty() || isCancelled()) return true

        val cleanedSpans = mutableListOf<FloatArray>()
        for (run in langRuns) {
            if (isCancelled()) return false
            val tokenized = AvaPhonemeMapper.buildTokenSequence(run.chunks) ?: continue
            val isEn = run.lang == LanguageSpanSplitter.Lang.EN
            val rawWave = runTtsForTokenized(
                tokenized = tokenized,
                voiceId = if (isEn) voice.enVoiceIndex else voice.faVoiceIndex,
                neuralSpeed = neuralSpeed,
                pitchShift = (if (isEn) enPitchSt else faPitchSt) * 0.058f,
                pitchRange = if (isEn) enPitchRange else faPitchRange,
                isCancelled = isCancelled,
            )
            if (rawWave.isEmpty() || isCancelled()) return false
            val cleaned = cleanSpanAudio(rawWave, isEn = isEn, profileId = voice.profileId, settings = settings)
            if (cleaned.isNotEmpty()) {
                cleanedSpans.add(cleaned)
            }
        }

        if (cleanedSpans.isEmpty() || isCancelled()) return false
        val joined = joinSpansWithGap(cleanedSpans, SPAN_GAP_SAMPLES)
        if (isCancelled()) return false
        val rawPcm = masterToStereoPcm16(joined, sonicFactor, vol, isCharMode = isSingleAscii, profileId = voice.profileId, settings = settings)
        if (rawPcm.isEmpty() || isCancelled()) return false
        // Append 80 ms clean zero-tail for non-char speech so Android AudioTrack/callback.done() never clips final words
        val pcm = if (!isSingleAscii) {
            val tailBytes = 1920 * 4 // 80 ms stereo PCM16 @ 24 kHz
            ByteArray(rawPcm.size + tailBytes).also { rawPcm.copyInto(it) }
        } else {
            rawPcm
        }

        if (cacheKey != null) phraseCache.put(cacheKey, pcm)
        return onPcmChunk(pcm)
    }

    private fun runTtsForTokenized(
        tokenized: AvaPhonemeMapper.TokenizedSentence,
        voiceId: Long,
        neuralSpeed: Float,
        pitchShift: Float,
        pitchRange: Float,
        isCancelled: () -> Boolean,
    ): FloatArray {
        if (tokenized.tokenIds.size <= MAX_TOKENS) {
            return synchronized(ttsLock) {
                if (isCancelled()) FloatArray(0)
                else runTtsOnnx(tokenized.tokenIds, tokenized.stressIds, neuralSpeed, pitchShift, pitchRange, voiceId)
            }
        }
        val subWaves = mutableListOf<FloatArray>()
        val bos = AvaPhonemeMapper.SYMBOL_TO_ID.getValue(AvaPhonemeMapper.BOS).toLong()
        val eos = AvaPhonemeMapper.SYMBOL_TO_ID.getValue(AvaPhonemeMapper.EOS).toLong()
        val step = MAX_TOKENS - 2
        var start = 1
        val endLimit = tokenized.tokenIds.size - 1
        while (start < endLimit && !isCancelled()) {
            val end = minOf(start + step, endLimit)
            val len = end - start + 2
            val subTok = LongArray(len)
            val subStr = LongArray(len)
            subTok[0] = bos
            subStr[0] = 0L
            for (i in start until end) {
                subTok[i - start + 1] = tokenized.tokenIds[i]
                subStr[i - start + 1] = tokenized.stressIds[i]
            }
            subTok[len - 1] = eos
            subStr[len - 1] = 0L
            val part = synchronized(ttsLock) {
                if (isCancelled()) FloatArray(0)
                else runTtsOnnx(subTok, subStr, neuralSpeed, pitchShift, pitchRange, voiceId)
            }
            if (part.isNotEmpty()) subWaves.add(part)
            start = end
        }
        if (subWaves.isEmpty()) return FloatArray(0)
        return FloatArray(subWaves.sumOf { it.size }).also { dst ->
            var off = 0
            for (p in subWaves) {
                p.copyInto(dst, off)
                off += p.size
            }
        }
    }

    private fun cleanSpanAudio(rawWave: FloatArray, isEn: Boolean, profileId: Int, settings: SettingsState): FloatArray {
        if (!settings.enableStudioFilter) return rawWave
        if (Ailin2Native.isAvailable) {
            val res = Ailin2Native.nativeCleanSpanProfile(rawWave, SAMPLE_RATE, isEn, profileId)
            if (res.isNotEmpty()) return res
        }
        return StudioAudioFilter.cleanChunk(rawWave, SAMPLE_RATE)
    }

    private fun joinSpansWithGap(spans: List<FloatArray>, gapSamples: Int): FloatArray {
        if (spans.size == 1) return spans[0]
        val total = spans.sumOf { it.size } + (spans.size - 1) * gapSamples
        return FloatArray(total).also { dst ->
            var off = 0
            for ((idx, sp) in spans.withIndex()) {
                sp.copyInto(dst, off)
                off += sp.size
                if (idx < spans.lastIndex) {
                    off += gapSamples
                }
            }
        }
    }

    private fun masterToStereoPcm16(
        monoWave: FloatArray,
        sonicFactor: Float,
        volume: Float,
        isCharMode: Boolean,
        profileId: Int,
        settings: SettingsState,
    ): ByteArray {
        if (monoWave.isEmpty()) return ByteArray(0)
        if (Ailin2Native.isAvailable) {
            val nativePcm = Ailin2Native.nativeMasterStereoPcm16Profile(
                monoSamples = monoWave,
                sampleRate = SAMPLE_RATE,
                speed = sonicFactor,
                pitch = 1.0f,
                volume = volume,
                isCharMode = isCharMode,
                profile = profileId,
            )
            if (nativePcm.isNotEmpty()) return nativePcm
        }
        val stretched = if (abs(sonicFactor - 1.0f) >= 0.02f) {
            SonicTimeStretch.changeSpeed(monoWave, SAMPLE_RATE, sonicFactor)
        } else {
            monoWave
        }
        val balanced = SonicTimeStretch.balanceLoudness(
            stretched,
            autoRms = settings.autoBalanceLoudness,
            extraGainDb = settings.voiceTuning.gainDb,
        )
        return floatToStereoPcm16Bytes(limitPeak(balanced))
    }

    private fun runTtsOnnx(
        tokenIds: LongArray,
        stressIds: LongArray,
        speed: Float,
        pitchShift: Float,
        pitchRange: Float,
        voiceId: Long,
    ): FloatArray {
        val env = ortEnv ?: return FloatArray(0)
        val session = ttsSession ?: return FloatArray(0)
        val n = tokenIds.size.toLong()

        val tTokens = OnnxTensor.createTensor(env, LongBuffer.wrap(tokenIds), longArrayOf(1L, n))
        val tStress = OnnxTensor.createTensor(env, LongBuffer.wrap(stressIds), longArrayOf(1L, n))
        val tVoice = OnnxTensor.createTensor(env, LongBuffer.wrap(longArrayOf(voiceId)), longArrayOf(1L))
        val tSpeed = OnnxTensor.createTensor(env, FloatBuffer.wrap(floatArrayOf(speed)), longArrayOf(1L))
        val tPitch = OnnxTensor.createTensor(env, FloatBuffer.wrap(floatArrayOf(pitchShift)), longArrayOf(1L))
        val tRange = OnnxTensor.createTensor(env, FloatBuffer.wrap(floatArrayOf(pitchRange)), longArrayOf(1L))

        return try {
            session.run(
                mapOf(
                    "tokens" to tTokens,
                    "stress" to tStress,
                    "voice" to tVoice,
                    "speed" to tSpeed,
                    "pitch_shift" to tPitch,
                    "pitch_range" to tRange,
                )
            ).use { out ->
                val audioTensor = out.get("audio").get() as OnnxTensor
                val fb = audioTensor.floatBuffer
                FloatArray(fb.remaining()).also { fb.get(it) }
            }
        } finally {
            tTokens.close()
            tStress.close()
            tVoice.close()
            tSpeed.close()
            tPitch.close()
            tRange.close()
        }
    }

    private fun limitPeak(wave: FloatArray): FloatArray {
        var maxAbs = 0f
        for (x in wave) {
            val a = abs(x)
            if (a > maxAbs) maxAbs = a
        }
        if (maxAbs <= PEAK || maxAbs == 0f) return wave
        val scale = PEAK / maxAbs
        return FloatArray(wave.size) { wave[it] * scale }
    }

    fun floatToStereoPcm16Bytes(samples: FloatArray): ByteArray {
        val buf = ByteBuffer.allocate(samples.size * 4).order(ByteOrder.LITTLE_ENDIAN)
        for (s in samples) {
            val q = (s.coerceIn(-1f, 1f) * 32767f).toInt().toShort()
            buf.putShort(q)
            buf.putShort(q)
        }
        return buf.array()
    }

    fun writeStereoWavFile(pcmStereo16: ByteArray, outFile: File) {
        val header = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN).apply {
            put("RIFF".toByteArray(Charsets.US_ASCII))
            putInt(36 + pcmStereo16.size)
            put("WAVE".toByteArray(Charsets.US_ASCII))
            put("fmt ".toByteArray(Charsets.US_ASCII))
            putInt(16)
            putShort(1)
            putShort(2)
            putInt(SAMPLE_RATE)
            putInt(SAMPLE_RATE * 4)
            putShort(4)
            putShort(16)
            put("data".toByteArray(Charsets.US_ASCII))
            putInt(pcmStereo16.size)
        }.array()
        FileOutputStream(outFile).use {
            it.write(header)
            it.write(pcmStereo16)
        }
    }
}
