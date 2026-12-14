package ir.seros.ailin2

import ir.seros.ailin2.data.DictionarySerializer
import ir.seros.ailin2.data.FaVoice
import ir.seros.ailin2.data.SettingsState
import ir.seros.ailin2.data.VoiceTuning
import ir.seros.ailin2.engine.AilinEmojiMapper
import ir.seros.ailin2.engine.AilinFaLexicon
import ir.seros.ailin2.engine.AvaEnglishPhonemizer
import ir.seros.ailin2.engine.AvaKeyboardPhonemes
import ir.seros.ailin2.engine.AvaTextNormalizer
import ir.seros.ailin2.engine.LanguageSpanSplitter
import ir.seros.ailin2.engine.SonicTimeStretch
import ir.seros.ailin2.engine.StudioAudioFilter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.sin

class AvaNormalizerAndSplitterTest {

    @Test
    fun `numbers times percents and custom dict normalize accurately`() {
        val out = AvaTextNormalizer.normalize(
            text = "ساعت ۱۴:۳۰ دقیقه و ۸۵٪ شارژ روی Wi-Fi است.",
            convertNumbers = true,
            customDictionary = mapOf("Wi-Fi" to "وای‌فای"),
        )
        assertTrue(out.contains("چهارده و سی دقیقه"))
        assertTrue(out.contains("هشتاد و پنج درصد"))
        assertTrue(out.contains("وای‌فای"))
    }

    @Test
    fun `iranian mobile landline leading zeros and thousands normalize naturally`() {
        val mobile = AvaTextNormalizer.convertNumbersToPersian("شماره 09123456789 و ۰۹۱۲-۳۴۵-۶۷۸۹")
        assertTrue(mobile.contains("صفر نهصد و دوازده، سیصد و چهل و پنج، شصت و هفت، هشتاد و نُه"))
        assertFalse(mobile.contains("میلیارد"))

        val intl = AvaTextNormalizer.convertNumbersToPersian("+98 912 345 6789")
        assertTrue(intl.contains("مثبت نود و هشت، نهصد و دوازده، سیصد و چهل و پنج، شصت و هفت، هشتاد و نُه"))

        val landline = AvaTextNormalizer.convertNumbersToPersian("021-88776655")
        assertTrue(landline.contains("صفر بیست و یک، هشتاد و هشت، هفتاد و هفت، شصت و شش، پنجاه و پنج"))

        val leading = AvaTextNormalizer.convertNumbersToPersian("کد 005 و مبلغ 1,250,000 تومان")
        assertTrue(leading.contains("صفر صفر پنج"))
        assertTrue(leading.contains("یک میلیون و دویست و پنجاه هزار"))

        val banking = AvaTextNormalizer.convertNumbersToPersian(
            "مبلغ 2,000,000 ریال و ۵۰٬۰۰۰٬۰۰۰ تومان و ۲،۰۰۰،۰۰۰ و 2.000.000 و 50,000,000ریال و 50,000,000.05"
        )
        assertTrue(banking.contains("دو میلیون ریال"))
        assertTrue(banking.contains("پنجاه میلیون تومان"))
        assertTrue(banking.contains("پنجاه میلیون"))
        assertTrue(banking.contains("پنجاه میلیون ممیز صفر پنج"))
        assertFalse(banking.contains("دو هزار"))
    }

    @Test
    fun `emoji mapper converts emojis and keycaps cleanly into spoken Persian`() {
        val out = AilinEmojiMapper.replaceEmojis("سلام 😂❤️🔥 1️⃣")
        assertTrue(out.contains("خنده اشک‌بار"))
        assertTrue(out.contains("قلب قرمز"))
        assertTrue(out.contains("آتش"))
        assertTrue(out.contains("کلید یک"))

        val chunks = AvaTextNormalizer.splitSentences(AilinEmojiMapper.replaceEmojis("😂❤️"))
        assertTrue(chunks.isNotEmpty())
    }

    @Test
    fun `long text with punctuation splits into compact clauses without dropping`() {
        val text = "این یک جمله طولانی است که شامل علائم نگارشی مختلف (مثل پرانتز)، ویرگول، نقطه و اعداد ۱۲۳ می‌باشد؛ تا مطمئن شویم هیچ بخشی از متن حذف نمی‌شود!"
        val chunks = AvaTextNormalizer.splitSentences(text, maxChunkChars = 95)
        assertTrue(chunks.size >= 2)
        assertTrue(chunks.all { it.length <= 95 })
        assertTrue(chunks.joinToString(" ").contains("حذف نمی‌شود"))
    }

    @Test
    fun `persian keyboard characters and zwnj map unambiguously`() {
        assertEquals("sin", AvaKeyboardPhonemes.lookupSingleCharRepr1("س"))
        assertEquals("sAd", AvaKeyboardPhonemes.lookupSingleCharRepr1("ص"))
        assertEquals("se-ye se noqte", AvaKeyboardPhonemes.lookupSingleCharRepr1("ث"))
        assertEquals("nim fAsele", AvaKeyboardPhonemes.lookupSingleCharRepr1("\u200c"))
        assertNotNull(AvaKeyboardPhonemes.lookupSingleCharRepr1("."))
    }

    @Test
    fun `mixed persian and english splits cleanly even inside joined tokens`() {
        val spans = LanguageSpanSplitter.split("سلام Androidو iOS خوبی")
        assertTrue(spans.any { it.lang == LanguageSpanSplitter.Lang.FA })
        assertTrue(spans.any { it.lang == LanguageSpanSplitter.Lang.EN && it.text.contains("Android") })
    }

    @Test
    fun `english phonemizer handles lexicon lookup acronyms and fallback cleanly`() {
        val phonemizer = AvaEnglishPhonemizer(
            mapOf(
                "hello" to "h ə l ˈoʊ",
                "android" to "ˈæ n d ɹ ɔɪ d",
                "save" to "s ˈeɪ v",
            )
        )
        val res = phonemizer.englishToWords("Hello AI ir Android by my SAVE")
        assertEquals(7, res.size)
        assertEquals("h", res[0][0].first)
        assertEquals(1, res[1][0].second)
        assertEquals(listOf("aɪ", "ɑːɹ"), res[2].map { it.first })
        assertEquals("æ", res[3][0].first)
        // "by" and "my" contain vowel 'y' so they must NOT be spelled letter-by-letter
        assertEquals("b", res[4][0].first)
        assertEquals("m", res[5][0].first)
        assertEquals(listOf("s", "eɪ", "v"), res[6].map { it.first })

        // Embedded eSpeak NG ZWJ tie & ALL-CAPS known-word lowercase preservation
        val livePh = AvaEnglishPhonemizer(
            lexicon = mapOf("save" to "s ˈeɪ v", "cancel" to "k ˈæ n s ə l"),
            espeakFn = { phrase ->
                assertEquals("save cancel", phrase)
                "sˈe\u200dɪv kˈænsə\u200dl"
            },
        )
        val liveRes = livePh.englishToWords("SAVE CANCEL")
        assertEquals(2, liveRes.size)
        assertEquals(listOf("s", "eɪ", "v"), liveRes[0].map { it.first })
        assertEquals(listOf("k", "æ", "n", "s", "əl"), liveRes[1].map { it.first })
    }

    @Test
    fun `studio audio filter cleans high hiss without NaN or collapse`() {
        val sr = 24000
        val wave = FloatArray(sr) { i ->
            val speech = if (i in 4000 until 16000) 0.25f * sin(2.0 * Math.PI * 300.0 * i / sr).toFloat() else 0f
            val hiss = 0.008f * sin(2.0 * Math.PI * 9500.0 * i / sr).toFloat()
            speech + hiss
        }
        val cleaned = StudioAudioFilter.cleanChunk(wave, sr)
        assertEquals(wave.size, cleaned.size)
        assertFalse(cleaned.any { it.isNaN() })
        val speechPeak = (6000 until 14000).maxOf { kotlin.math.abs(cleaned[it]) }
        val pausePeak = (18000 until 22000).maxOf { kotlin.math.abs(cleaned[it]) }
        assertTrue(speechPeak > 0.10f)
        assertTrue(pausePeak < 0.003f)
    }

    @Test
    fun `sonic time stretch and loudness balance run fast without empty output`() {
        val sr = 24000
        val wave = FloatArray(sr) { i -> 0.25f * sin(2.0 * Math.PI * 180.0 * i / sr).toFloat() }
        val fast = SonicTimeStretch.changeSpeed(wave, sr, 2.5f)
        assertTrue(fast.size < wave.size / 2)
        val balanced = SonicTimeStretch.balanceLoudness(fast, autoRms = true, extraGainDb = 0f)
        assertEquals(fast.size, balanced.size)
    }

    @Test
    fun `dictionary serializer parses text formats and serializes json`() {
        val entries = DictionarySerializer.parseFlexible("Wi-Fi=وای‌فای\nNVDA\tان وی دی ای")
        assertEquals(2, entries.size)
        val json = DictionarySerializer.toPrettyJson(entries)
        assertTrue(json.contains("\"source\": \"Wi-Fi\""))
        assertTrue(json.contains("\"replacement\": \"وای‌فای\""))
    }

    @Test
    fun `ailin lexicon fixes persian number words tricky ui words and enclitic o`() {
        // 1) Pure lexicon + enclitic "و" uses zero-G2P fast path (0 G2P calls)
        val fastG2pCalls = mutableListOf<String>()
        val numWords = AilinFaLexicon.phonemizePersianSpan("صفر چهل و نُه مبلغ دگمه کیبورد") { sub ->
            fastG2pCalls.add(sub)
            ""
        }
        assertTrue(fastG2pCalls.isEmpty())
        // "چهل" + enclitic "و" -> ends with ("o", 0)
        assertEquals("o" to 0, numWords[1].last())
        // "نُه" (9) -> n oː h ("n", "oː", "h"); standalone "نه" -> n a ("n", "a")
        assertEquals(listOf("n", "oː", "h"), numWords[2].map { it.first })
        val negNo = AilinFaLexicon.phonemizePersianSpan("نه") { "" }
        assertEquals(listOf("n", "a"), negNo[0].map { it.first })
        // "مبلغ" -> mablaq (not moballeq)
        assertEquals(listOf("m", "a", "b", "l", "a", "q"), numWords[3].map { it.first })
        // "دگمه" -> dokme ("d", "o", "k", "m", "e")
        assertEquals(listOf("d", "o", "k", "m", "e"), numWords[4].map { it.first })

        // 1b) Days of week & diacritics (اعراب) resolve accurately
        val wedOut = AilinFaLexicon.phonemizePersianSpan("چهارشنبه سه‌شنبه") { error("should not call G2P") }
        assertEquals(listOf("tʃ", "a", "h", "ɑ", "r", "ʃ", "a", "n", "b", "e"), wedOut[0].map { it.first })
        val diacOut = AilinFaLexicon.applyDiacriticsToRepr1("عِلْم", "elm")
        assertEquals("elm", diacOut)
        assertEquals("mokarrar", AilinFaLexicon.applyDiacriticsToRepr1("مُکَرَّر", "mokarar"))
        assertEquals("ehtemAlan", AilinFaLexicon.applyDiacriticsToRepr1("احتمالاً", "ehtemAl"))

        // 2) Single-pass aligned G2P merges dictionary stems while preserving kasr-e-ezafe (-e / -ye)
        val alignedCalls = mutableListOf<String>()
        val ezWords = AilinFaLexicon.phonemizePersianSpan("مبلغ خرید دکمه ورود") { full ->
            alignedCalls.add(full)
            "moballeq-e xarid-e dagme-e vorud"
        }
        assertEquals(listOf("مبلغ خرید دکمه ورود"), alignedCalls)
        assertEquals(4, ezWords.size)
        // "مبلغ" stem replaced with mablaq, ezafe -e preserved!
        assertEquals(listOf("m", "a", "b", "l", "a", "q", "e"), ezWords[0].map { it.first })
        // "دکمه" ends in vowel "e", so -e automatically upgrades to -ye ("d o k m e y e")!
        assertEquals(listOf("d", "o", "k", "m", "e", "j", "e"), ezWords[2].map { it.first })

        // 3) Loading external eSpeak dictionary works cleanly with curated priority
        val dynamicLex = hashMapOf(
            "جغرافیا" to "joqrAfiyA",
            "مبلغ" to "wrong_override_should_lose",
        )
        AilinFaLexicon.loadFromMap(dynamicLex)
        try {
            assertTrue(AilinFaLexicon.size() >= AilinFaLexicon.WORD_REPR1.size + 1)
            val dynOut = AilinFaLexicon.phonemizePersianSpan("جغرافیا مبلغ") { error("should not call G2P") }
            assertEquals(listOf("dʒ", "o", "q", "r", "ɑ", "f", "i", "j", "ɑ"), dynOut[0].map { it.first })
            assertEquals(listOf("m", "a", "b", "l", "a", "q"), dynOut[1].map { it.first })
        } finally {
            AilinFaLexicon.loadFromMap(emptyMap())
        }

        // 4) Emoji mapper resolves eSpeak fa_emoji entries + ZWJ/modifier cleanup alongside curated emojis
        AilinEmojiMapper.loadFromMap(mapOf("€" to "یورو", "🏳️‍🌈" to "پرچم رنگین‌کمان"))
        try {
            val emOut = AilinEmojiMapper.replaceEmojis("قیمت € و پرچم 🏳️‍🌈")
            assertTrue(emOut.contains("یورو"))
            assertTrue(emOut.contains("پرچم رنگین‌کمان"))
        } finally {
            AilinEmojiMapper.loadFromMap(emptyMap())
        }
    }

    @Test
    fun `ailin voice exposes all 5 selectable voice profiles cleanly`() {
        assertEquals("آیلین یک", FaVoice.VELVET.labelFa)
        assertEquals(4L, FaVoice.VELVET.faVoiceIndex)
        assertEquals(5L, FaVoice.VELVET.enVoiceIndex)
        assertEquals(0, FaVoice.VELVET.profileId)
        assertEquals(-2.90f, FaVoice.VELVET.faPitchSt, 0.001f)
        assertEquals(-5.00f, FaVoice.VELVET.enPitchSt, 0.001f)
        assertEquals(0.672f, FaVoice.VELVET.faPitchRange, 0.001f)
        assertEquals(0.595f, FaVoice.VELVET.enPitchRange, 0.001f)
        assertEquals(0.0f, SettingsState().pitchSemitones, 0.001f)
        assertEquals(1.00f, SettingsState().pitchRange, 0.001f)

        assertEquals("آیلین دو", FaVoice.CLASSIC.labelFa)
        assertEquals(4L, FaVoice.CLASSIC.faVoiceIndex)
        assertEquals(1, FaVoice.CLASSIC.profileId)

        assertEquals("آیلین سه", FaVoice.LEGACY_V1.labelFa)
        assertEquals(6L, FaVoice.LEGACY_V1.faVoiceIndex)
        assertEquals(6L, FaVoice.LEGACY_V1.enVoiceIndex)
        assertEquals(2, FaVoice.LEGACY_V1.profileId)

        assertEquals("آیلین چهار", FaVoice.AILIN_4.labelFa)
        assertEquals(7L, FaVoice.AILIN_4.faVoiceIndex)
        assertEquals(7L, FaVoice.AILIN_4.enVoiceIndex)
        assertEquals(3, FaVoice.AILIN_4.profileId)

        assertEquals("آیلین پنج", FaVoice.AILIN_5.labelFa)
        assertEquals(8L, FaVoice.AILIN_5.faVoiceIndex)
        assertEquals(8L, FaVoice.AILIN_5.enVoiceIndex)
        assertEquals(4, FaVoice.AILIN_5.profileId)

        assertEquals(5, FaVoice.entries.size)
        assertEquals(FaVoice.VELVET, FaVoice.fromId(null))
        assertEquals(FaVoice.CLASSIC, FaVoice.fromId("classic"))
        assertEquals(FaVoice.LEGACY_V1, FaVoice.fromId("legacy"))
        assertEquals(FaVoice.AILIN_4, FaVoice.fromId("ailin4"))
        assertEquals(FaVoice.AILIN_5, FaVoice.fromId("ailin5"))

        val distinctSamples = FaVoice.entries.map { it.sampleSentenceFa }.toSet()
        assertEquals(5, distinctSamples.size)
        for (v in FaVoice.entries) {
            assertFalse(v.labelFa.contains("پریسا") || v.labelFa.contains("مانا"))
            assertFalse(v.subtitleFa.contains("پریسا") || v.subtitleFa.contains("مانا"))
            assertFalse(v.sampleSentenceFa.contains("پریسا") || v.sampleSentenceFa.contains("مانا"))
        }

        val s = SettingsState(
            voiceTuning = VoiceTuning(speed = 1.45f, pitchSemitones = -0.5f),
            enableEmojis = false,
            enableStudioFilter = true,
            enableEnglishIpa = true,
        )
        assertEquals(1.45f, s.activeFaTuning.speed, 0.001f)
        assertFalse(s.enableEmojis)
        assertTrue(SettingsState().enableEnglishIpa)
        assertTrue(SettingsState().autoBalanceLoudness)
        assertEquals("فوتبال.", AvaTextNormalizer.ensureTerminalMark("فوتبال"))
        assertEquals("سلام امروز هوا خیلی خوب و آرام است.", AvaTextNormalizer.ensureTerminalMark("سلام امروز هوا خیلی خوب و آرام است"))
    }

    @Test
    fun `all AilinEnDictionary entries use strictly valid PHONE_SET symbols`() {
        assertTrue(ir.seros.ailin2.engine.AilinEnDictionary.WORDS.size >= 300)
        for ((word, ipa) in ir.seros.ailin2.engine.AilinEnDictionary.WORDS) {
            val units = ipa.trim().split(Regex("\\s+"))
            assertTrue("Empty IPA for $word", units.isNotEmpty())
            for (raw in units) {
                val sym = raw.removePrefix("ˈ").removePrefix("ˌ")
                assertTrue(
                    "Invalid IPA symbol '$sym' in entry '$word': $ipa",
                    sym in ir.seros.ailin2.engine.AvaPhonemeMapper.PHONE_SET,
                )
            }
        }
    }

    @Test
    fun `smartphone dictionary fixes brands caps ui mixed tokens contractions emails and domains`() {
        val espeakSeen = mutableListOf<String>()
        val ph = AvaEnglishPhonemizer(
            lexicon = emptyMap(),
            espeakFn = { phrase ->
                espeakSeen.add(phrase)
                when (phrase) {
                    "open save don't" -> "ˈo\u200dʊpən sˈe\u200dɪv dˈo\u200dʊnt"
                    "open gmail don't" -> "ˈo\u200dʊpən d\u200dʒˈiːme\u200dɪl dˈo\u200dʊnt"
                    "sixteen" -> "sˌɪkstˈiːn"
                    "seven" -> "sˈɛvən"
                    else -> "tˈɛst"
                }
            },
        )

        // Curated smartphone & Iranian app dictionary overrides + possessive 's + Wi-Fi hyphen + 5G
        val brandOut = ph.englishToWords("Xiaomi Huawei Xiaomi's Wi-Fi 5G Jieshuo")
        assertEquals(6, brandOut.size)
        assertEquals(listOf("ʃ", "ɑː", "oʊ", "m", "i"), brandOut[0].map { it.first })
        assertEquals(listOf("h", "w", "ɑː", "w", "eɪ"), brandOut[1].map { it.first })
        assertEquals(listOf("ʃ", "ɑː", "oʊ", "m", "i", "z"), brandOut[2].map { it.first })
        assertEquals(listOf("w", "aɪ", "f", "aɪ"), brandOut[3].map { it.first })
        assertEquals(listOf("f", "aɪ", "v", "dʒ", "iː"), brandOut[4].map { it.first })
        assertEquals(listOf("dʒ", "i", "ɛ", "ʃ", "w", "oʊ"), brandOut[5].map { it.first })

        // Mixed alphanumeric model tokens keep both letters and numbers ("A16", "X7")
        val mixedOut = ph.englishToWords("A16 X7")
        assertEquals(4, mixedOut.size) // A, sixteen, X, seven
        assertEquals(listOf("eɪ"), mixedOut[0].map { it.first })
        assertEquals(listOf("ɛ", "k", "s"), mixedOut[2].map { it.first })

        val livePh = AvaEnglishPhonemizer(
            lexicon = emptyMap(),
            espeakFn = { phrase ->
                when (phrase) {
                    "open don't" -> "ˈo\u200dʊpən dˈo\u200dʊnt"
                    "open" -> "ˈo\u200dʊpən"
                    "don't" -> "dˈo\u200dʊnt"
                    "sixteen" -> "sˌɪkstˈiːn"
                    "seven" -> "sˈɛvən"
                    else -> "tˈɛst"
                }
            },
        )
        // ALL-CAPS UI words + contractions pass to eSpeak cleanly ("OPEN SAVE don't"), while "GMAIL" uses curated dictionary
        val capsOnlyOut = ph.englishToWords("OPEN SAVE don't")
        assertTrue(espeakSeen.any { it == "open save don't" })
        assertEquals(3, capsOnlyOut.size)

        val mixedCapDict = livePh.englishToWords("OPEN GMAIL don't")
        assertEquals(3, mixedCapDict.size)
        assertEquals(listOf("dʒ", "iː", "m", "eɪ", "l"), mixedCapDict[1].map { it.first })

        // Word-internal apostrophes are NOT split by punctuation chunker, while emails/domains expand cleanly
        val norm = AvaTextNormalizer.normalize("I don’t use user_name@gmail.com or app.apk", convertNumbers = true)
        assertTrue(norm.contains("don't"))
        assertTrue(norm.contains("user name at gmail dot com"))
        assertTrue(norm.contains("app dot apk"))

        val chunks = ir.seros.ailin2.engine.AvaPhonemeMapper.splitPunctChunks("I don't know 'hi'.")
        assertEquals(false to "I don't know", chunks[0])
        assertTrue(chunks.any { !it.first && it.second.contains("don't") })
    }

    @Test
    fun `financial positive negative bourse signs percents and currency normalize accurately`() {
        val posPct = AvaTextNormalizer.normalize("شاخص کل +3.5% و فولاد+۲/۴٪ و BTC-2.5% شد", convertNumbers = true)
        assertTrue("Expected positive percent in: $posPct", posPct.contains("مثبت سه ممیز پنج درصد"))
        assertTrue("Expected Farsi ticker + positive percent in: $posPct", posPct.contains("فولاد مثبت دو ممیز چهار درصد"))
        assertTrue("Expected English ticker + negative percent in: $posPct", posPct.contains("BTC منفی دو ممیز پنج درصد"))

        val negPct = AvaTextNormalizer.normalize("(-1.25%) و \u200e−2.4% و ٪-۳.۵ و 2.5%- و (-0.5)", convertNumbers = true)
        assertTrue("Expected negative paren percent in: $negPct", negPct.contains("(منفی یک ممیز بیست و پنج درصد)"))
        assertTrue("Expected Unicode minus with BiDi mark in: $negPct", negPct.contains("منفی دو ممیز چهار درصد"))
        assertTrue("Expected RTL percent in: $negPct", negPct.contains("منفی سه ممیز پنج درصد"))
        assertTrue("Expected trailing minus percent in: $negPct", negPct.contains("منفی دو ممیز پنج درصد"))
        assertTrue("Expected negative decimal in: $negPct", negPct.contains("(منفی صفر ممیز پنج)"))

        val signedNums = AvaTextNormalizer.normalize("سود +1,250,000 زیان -50٬000 تغییر: - 2.5% محدوده ±4% قیمت -$150", convertNumbers = true)
        assertTrue(signedNums.contains("مثبت یک میلیون و دویست و پنجاه هزار"))
        assertTrue(signedNums.contains("منفی پنجاه هزار"))
        assertTrue(signedNums.contains("منفی دو ممیز پنج درصد"))
        assertTrue(signedNums.contains("مثبت و منفی چهار درصد"))
        assertTrue(signedNums.contains("منفی صد و پنجاه دلار"))

        // Guard against false negatives on date ranges and alphanumeric model IDs
        val safeIds = AvaTextNormalizer.normalize("سال 1402-1403 و گوشی A-16 و COVID-19", convertNumbers = true)
        assertFalse("Date range or model ID must not be negative: $safeIds", safeIds.contains("منفی"))

        // Bourse lexicon hits zero-G2P fast path cleanly
        val fastG2p = mutableListOf<String>()
        val bourseWords = AilinFaLexicon.phonemizePersianSpan("بورس فرابورس شاخص مثبت منفی دلار یورو درهم") { w ->
            fastG2p.add(w)
            ""
        }
        assertTrue("Bourse words should resolve via lexicon without G2P: $fastG2p", fastG2p.isEmpty())
        assertEquals(8, bourseWords.size)
        assertEquals("o" to 0, bourseWords[3][1]) // mosbat
        assertEquals("a" to 0, bourseWords[4][1]) // manfi
    }
}
