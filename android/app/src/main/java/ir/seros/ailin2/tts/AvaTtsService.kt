package ir.seros.ailin2.tts

import android.media.AudioFormat
import android.speech.tts.SynthesisCallback
import android.speech.tts.SynthesisRequest
import android.speech.tts.TextToSpeech
import android.speech.tts.TextToSpeechService
import android.speech.tts.Voice
import ir.seros.ailin2.AvaApp
import ir.seros.ailin2.data.FaVoice
import ir.seros.ailin2.engine.AvaEngine
import ir.seros.ailin2.engine.LanguageSpanSplitter
import java.util.Locale
import java.util.concurrent.atomic.AtomicLong
import kotlin.math.ln

/**
 * Native Android System TTS Service for TalkBack, Commentary (Jieshuo), and apps using Ailin (آیلین),
 * reading both Persian and English seamlessly in one unified 24 kHz stereo stream.
 */
class AvaTtsService : TextToSpeechService() {

    private val synthGen = AtomicLong(0L)
    private lateinit var engine: AvaEngine
    private val persianLocale = Locale.Builder().setLanguage("fa").setRegion("IR").build()
    private val englishLocale = Locale.US

    private val faVoice by lazy {
        Voice("fa-IR-ailin2-local", persianLocale, Voice.QUALITY_VERY_HIGH, Voice.LATENCY_VERY_LOW, false, emptySet())
    }
    private val enVoice by lazy {
        Voice("en-US-ailin2-local", englishLocale, Voice.QUALITY_VERY_HIGH, Voice.LATENCY_VERY_LOW, false, emptySet())
    }

    override fun onCreate() {
        super.onCreate()
        engine = (application as AvaApp).engine
        Thread { runCatching { engine.ensureLoaded() } }.start()
    }

    override fun onIsLanguageAvailable(lang: String?, country: String?, variant: String?): Int {
        val l = lang?.lowercase(Locale.ROOT) ?: return TextToSpeech.LANG_NOT_SUPPORTED
        val c = country?.uppercase(Locale.ROOT) ?: ""
        return when (l) {
            "fas", "fa", "per" -> if (c == "IRN" || c == "IR") TextToSpeech.LANG_COUNTRY_AVAILABLE else TextToSpeech.LANG_AVAILABLE
            "eng", "en" -> if (c == "USA" || c == "US") TextToSpeech.LANG_COUNTRY_AVAILABLE else TextToSpeech.LANG_AVAILABLE
            else -> TextToSpeech.LANG_NOT_SUPPORTED
        }
    }

    override fun onGetLanguage(): Array<String> = arrayOf("fas", "IRN", "")

    override fun onLoadLanguage(lang: String?, country: String?, variant: String?): Int {
        val avail = onIsLanguageAvailable(lang, country, variant)
        if (avail >= TextToSpeech.LANG_AVAILABLE) {
            Thread { runCatching { engine.ensureLoaded() } }.start()
        }
        return avail
    }

    override fun onGetVoices(): MutableList<Voice> = mutableListOf(faVoice, enVoice)

    override fun onGetDefaultVoiceNameFor(lang: String?, country: String?, variant: String?): String? {
        val l = lang?.lowercase(Locale.ROOT) ?: return null
        return when (l) {
            "fas", "fa", "per" -> faVoice.name
            "eng", "en" -> enVoice.name
            else -> null
        }
    }

    override fun onIsValidVoiceName(voiceName: String?): Int {
        return when (voiceName) {
            faVoice.name, enVoice.name -> TextToSpeech.SUCCESS
            else -> TextToSpeech.ERROR
        }
    }

    override fun onLoadVoice(voiceName: String?): Int {
        if (onIsValidVoiceName(voiceName) != TextToSpeech.SUCCESS) return TextToSpeech.ERROR
        Thread { runCatching { engine.ensureLoaded() } }.start()
        return TextToSpeech.SUCCESS
    }

    override fun onStop() {
        synthGen.incrementAndGet()
    }

    override fun onSynthesizeText(request: SynthesisRequest?, callback: SynthesisCallback?) {
        if (request == null || callback == null) return
        val myGen = synthGen.incrementAndGet()
        val isCancelled = { synthGen.get() != myGen }

        val rawChars = request.charSequenceText?.toString().orEmpty()
        val text = if (rawChars == "\u200c") rawChars else rawChars.trim()
        if (text.isEmpty()) {
            callback.start(AvaEngine.SAMPLE_RATE, AudioFormat.ENCODING_PCM_16BIT, 2)
            callback.done()
            return
        }

        val settings = (application as AvaApp).settingsStore.state.value
        val sysRateScale = (request.speechRate.coerceIn(35, 450) / 100f)
        val sysPitchRatio = (request.pitch.coerceIn(50, 200) / 100f)
        val sysPitchDeltaSt = (12.0 * ln(sysPitchRatio.toDouble()) / ln(2.0)).toFloat()

        val reqVoice = request.voiceName.orEmpty()
        val voiceOverride = when {
            reqVoice.contains("ailin5", ignoreCase = true) -> FaVoice.AILIN_5
            reqVoice.contains("ailin4", ignoreCase = true) -> FaVoice.AILIN_4
            reqVoice.contains("classic", ignoreCase = true) || reqVoice.contains("ailin2", ignoreCase = true) -> FaVoice.CLASSIC
            reqVoice.contains("legacy", ignoreCase = true) || reqVoice.contains("ailin3", ignoreCase = true) -> FaVoice.LEGACY_V1
            reqVoice.contains("velvet", ignoreCase = true) || reqVoice.contains("ailin1", ignoreCase = true) -> FaVoice.VELVET
            else -> null
        }
        val reqLang = request.language?.lowercase(Locale.ROOT).orEmpty()
        val defaultLang = when {
            reqVoice == enVoice.name || reqLang == "eng" || reqLang == "en" -> LanguageSpanSplitter.Lang.EN
            else -> LanguageSpanSplitter.Lang.FA
        }

        var started = false
        var maxChunk = 4096

        try {
            engine.synthesizeStreamingPcm16(
                rawText = text,
                settings = settings,
                speedScale = sysRateScale,
                pitchDeltaSt = sysPitchDeltaSt,
                faVoiceOverride = voiceOverride,
                defaultLang = defaultLang,
                isCancelled = isCancelled,
            ) { pcm ->
                if (isCancelled()) return@synthesizeStreamingPcm16 false
                val alignedTotal = pcm.size and -4
                if (alignedTotal <= 0) return@synthesizeStreamingPcm16 true

                if (!started) {
                    val startRes = callback.start(AvaEngine.SAMPLE_RATE, AudioFormat.ENCODING_PCM_16BIT, 2)
                    if (startRes != TextToSpeech.SUCCESS) {
                        return@synthesizeStreamingPcm16 false
                    }
                    started = true
                    val reportedMax = callback.maxBufferSize
                    maxChunk = if (reportedMax > 0) (reportedMax and -4).coerceAtLeast(512) else 4096
                }

                var offset = 0
                while (offset < alignedTotal && !isCancelled()) {
                    val len = minOf(maxChunk, alignedTotal - offset)
                    val res = callback.audioAvailable(pcm, offset, len)
                    if (res != TextToSpeech.SUCCESS) {
                        return@synthesizeStreamingPcm16 false
                    }
                    offset += len
                }
                !isCancelled()
            }
            if (started) {
                callback.done()
            } else if (!isCancelled()) {
                // Nothing synthesized cleanly without cancellation -> emit valid minimal done so engine doesn't error out on symbols/spaces
                callback.start(AvaEngine.SAMPLE_RATE, AudioFormat.ENCODING_PCM_16BIT, 2)
                callback.done()
            }
        } catch (_: Throwable) {
            if (!started || !isCancelled()) {
                runCatching { callback.error() }
            } else {
                runCatching { callback.done() }
            }
        }
    }
}
