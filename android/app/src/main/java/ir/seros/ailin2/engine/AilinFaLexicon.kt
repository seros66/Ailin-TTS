package ir.seros.ailin2.engine

import java.io.BufferedReader
import java.io.InputStream
import java.io.InputStreamReader

/**
 * Exact Repr1 Persian pronunciation dictionary combining:
 * - Curated high-priority entries for TalkBack/Commentary UI, days of week, diacritic resolution, and Iranian numbers
 * - 15k+ Shadyar Khodayari / eSpeak-NG Persian exception dictionary entries (`assets/models/fa/fa_lexicon.tsv`)
 * - Full Persian/Arabic diacritic resolver (`َ ِ ُ ّ ْ ً ٌ ٍ`)
 * - Fast word/span routing to minimize autoregressive ByT5 G2P work while scrolling lists.
 */
object AilinFaLexicon {

    private val DIACRITIC_RE = Regex("[\\u064b-\\u0652\\u0670]")
    private val MARKS_SET = setOf('\u064b', '\u064c', '\u064d', '\u064e', '\u064f', '\u0650', '\u0651', '\u0652', '\u0670')
    private val SHORT_VOWELS = setOf('a', 'e', 'o')
    private val FA_LETTER_TO_CONS = mapOf(
        'ب' to 'b', 'پ' to 'p', 'ت' to 't', 'ط' to 't',
        'ث' to 's', 'س' to 's', 'ص' to 's',
        'ج' to 'j', 'چ' to 'C',
        'ح' to 'h', 'ه' to 'h', 'خ' to 'x',
        'د' to 'd', 'ذ' to 'z', 'ز' to 'z', 'ض' to 'z', 'ظ' to 'z',
        'ر' to 'r', 'ژ' to 'Z', 'ش' to 'S',
        'ع' to '?', 'ء' to '?', 'أ' to '?', 'إ' to '?', 'ئ' to '?', 'ؤ' to '?',
        'غ' to 'q', 'ق' to 'q', 'ف' to 'f',
        'ک' to 'k', 'گ' to 'g', 'ل' to 'l', 'م' to 'm', 'ن' to 'n',
        'و' to 'v', 'ی' to 'y',
    )

    val WORD_REPR1: Map<String, String> = mapOf(
        // Digits & numbers
        "صفر" to "sefr",
        "یک" to "yek",
        "دو" to "do",
        "سه" to "se",
        "چهار" to "CahAr",
        "پنج" to "panj",
        "شش" to "SeS",
        "شیش" to "SiS",
        "هفت" to "haft",
        "هشت" to "haSt",
        "نه" to "na",
        "نُه" to "nOh",
        "ده" to "dah",
        "یازده" to "yAzdah",
        "دوازده" to "davAzdah",
        "سیزده" to "sizdah",
        "چهارده" to "CahArdah",
        "پانزده" to "pAnzdah",
        "شانزده" to "SAnzdah",
        "هفده" to "hefdah",
        "هجده" to "hejdah",
        "نوزده" to "nuzdah",
        "بیست" to "bist",
        "سی" to "si",
        "چهل" to "Cehel",
        "پنجاه" to "panjAh",
        "شصت" to "Sast",
        "هفتاد" to "haftAd",
        "هشتاد" to "haStAd",
        "نود" to "navad",
        "صد" to "sad",
        "دویست" to "devist",
        "سیصد" to "sisad",
        "چهارصد" to "CahArsad",
        "پانصد" to "pAnsad",
        "ششصد" to "SeSsad",
        "هفتصد" to "haftsad",
        "هشتصد" to "haStsad",
        "نهصد" to "nohsad",
        "هزار" to "hezAr",
        "میلیون" to "milyun",
        "میلیارد" to "milyArd",
        "ممیز" to "momayyez",
        "درصد" to "darsad",
        "دقیقه" to "daqiqe",
        "ثانیه" to "sAniye",
        "ساعت" to "sA?at",
        "منفی" to "manfi",
        "مثبت" to "mosbat",
        "تومان" to "tumAn",
        "ریال" to "riyAl",
        // Financial & stock market (bourse / crypto) high-frequency terms
        "بورس" to "burs",
        "فرابورس" to "farAburs",
        "شاخص" to "SAxes",
        "سهام" to "sahAm",
        "نماد" to "namAd",
        "ارز" to "?arz",
        "دلار" to "dolAr",
        "یورو" to "yuro",
        "درهم" to "derham",
        "تتر" to "teter",
        "طلا" to "talA",
        "سکه" to "sekke",
        "ارزش" to "?arzeS",
        "حجم" to "hajm",
        "معاملات" to "mo?AmelAt",
        "معامله" to "mo?Amele",
        "پایانی" to "pAyAni",
        "آخرین" to "?Axarin",
        "آستانه" to "?AstAne",
        "بازدهی" to "bAzdehi",
        "نقدینگی" to "naqdinegi",
        "کارمزد" to "kArmozd",
        "تعدیل" to "ta?dil",
        "حقیقی" to "haqiqi",
        "حقوقی" to "hoquqi",
        "ناظر" to "nAzer",
        "بازگشایی" to "bAzgoSAyi",
        "متوقف" to "motevaqqef",
        "مثبته" to "mosbate",
        "منفیه" to "manfiye",
        // Days of the week
        "شنبه" to "Sanbe",
        "یکشنبه" to "yekSanbe",
        "یک‌شنبه" to "yekSanbe",
        "دوشنبه" to "doSanbe",
        "دو‌شنبه" to "doSanbe",
        "سه‌شنبه" to "seSanbe",
        "سهشنبه" to "seSanbe",
        "چهارشنبه" to "CahArSanbe",
        "چهار‌شنبه" to "CahArSanbe",
        "پنجشنبه" to "panjSanbe",
        "پنج‌شنبه" to "panjSanbe",
        "جمعه" to "jom?e",
        // High-frequency messaging, UI & TalkBack/Commentary words (reduces G2P calls during fast scrolling)
        "است" to "ast",
        "نیست" to "nist",
        "هست" to "hast",
        "می‌شه" to "miSe",
        "میشه" to "miSe",
        "مبلغ" to "mablaq",
        "کیبورد" to "kibord",
        "تلگرام" to "telegrAm",
        "سروش" to "soruS",
        "موبایل" to "mobAyl",
        "بلوتوث" to "bolutus",
        "واتساپ" to "vAtsAp",
        "اینستاگرام" to "?instAgrAm",
        "وای‌فای" to "vAyfAy",
        "نرم‌افزار" to "narmafzAr",
        "دگمه" to "dokme",
        "دکمه" to "dokme",
        "سلام" to "salAm",
        "شماره" to "SomAre",
        "پیام" to "payAm",
        "پیام‌ها" to "payAmhA",
        "تایید" to "ta?yid",
        "تاک‌بک" to "tAkbak",
        "کامنتری" to "kAmenteri",
        "آیلین" to "?Aylin",
        "خوانده" to "xAnde",
        "نشده" to "naSode",
        "گروه" to "goruh",
        "کانال" to "kAnAl",
        "آنلاین" to "?AnlAyn",
        "آفلاین" to "?AflAyn",
        "دیروز" to "diruz",
        "امروز" to "emruz",
        "فردا" to "fardA",
        "پیش" to "piS",
        "قبل" to "qabl",
        "بعد" to "ba?d",
        "جدید" to "jadid",
        "عکس" to "?aks",
        "ویدیو" to "vidiyo",
        "ویس" to "veys",
        "فایل" to "fAyl",
        "استیکر" to "?estiker",
        "پاسخ" to "pAsox",
        "فوروارد" to "forvArd",
        "ارسال" to "?ersAl",
        "دریافت" to "daryAft",
        "حذف" to "hazf",
        "جستجو" to "josteju",
        "تنظیمات" to "tanzimAt",
        "بازگشت" to "bAzgaSt",
        "بستن" to "bastan",
        "انتخاب" to "?entexAb",
        "فعال" to "fa??Al",
        "غیرفعال" to "qeyrefa??Al",
        "روشن" to "roSan",
        "خاموش" to "xAmuS",
        "سرعت" to "sor?at",
        "گفتار" to "goftAr",
        "هوا" to "havA",
        "خیلی" to "xeyli",
        "برنامه" to "barnAme",
    )

    @Volatile
    private var activeLexicon: Map<String, String> = WORD_REPR1

    fun size(): Int = activeLexicon.size

    fun hasDiacritics(word: String): Boolean = DIACRITIC_RE.containsMatchIn(word)

    fun stripDiacritics(word: String): String = DIACRITIC_RE.replace(word, "")

    fun applyDiacriticsToRepr1(rawWord: String, baseRepr1: String): String {
        if (rawWord.isEmpty() || !hasDiacritics(rawWord)) return baseRepr1

        var tanvinTail = ""
        var workWord = rawWord
        if ('\u064b' in workWord) {
            when {
                workWord.endsWith("ا\u064b") || workWord.endsWith("\u064bا") -> {
                    workWord = workWord.dropLast(2)
                    tanvinTail = "an"
                }
                workWord.endsWith("\u064b") -> {
                    workWord = workWord.dropLast(1)
                    tanvinTail = "an"
                }
            }
        }

        data class Cluster(val ch: Char, val marks: MutableList<Char> = mutableListOf())
        val clusters = mutableListOf<Cluster>()
        for (ch in workWord) {
            if (ch in MARKS_SET) {
                if (clusters.isNotEmpty()) clusters.last().marks.add(ch)
            } else {
                clusters.add(Cluster(ch))
            }
        }
        if (clusters.isEmpty()) return baseRepr1

        var stem = baseRepr1.replace("-", "").replace("$", "S")
        if (tanvinTail.isNotEmpty() && stem.endsWith("A") && stem.length >= 2) {
            stem = stem.dropLast(1)
        }

        val out = stem.toMutableList()
        var pos = 0
        for ((idx, cluster) in clusters.withIndex()) {
            val ch = cluster.ch
            val marks = cluster.marks
            if (marks.isEmpty()) {
                val cand = FA_LETTER_TO_CONS[ch]
                if (cand != null) {
                    val lim = minOf(out.size, pos + 3)
                    for (scan in pos until lim) {
                        if (out[scan] == cand) {
                            pos = scan + 1
                            break
                        }
                    }
                }
                continue
            }

            val cand = FA_LETTER_TO_CONS[ch]
            var target = -1
            if (cand != null) {
                val lo = maxOf(0, pos - 1)
                val hi = minOf(out.size, pos + 4)
                for (scan in lo until hi) {
                    if (out[scan] == cand) {
                        target = scan
                        break
                    }
                }
            }
            if (target < 0 && idx == 0 && (ch == 'ا' || ch == 'آ' || ch == 'أ' || ch == 'إ' || ch == 'ع' || ch == 'ء')) {
                target = -2
            }

            val hasShadda = '\u0651' in marks
            val hasSukun = '\u0652' in marks
            val vowel: String? = when {
                '\u064e' in marks -> "a"
                '\u0650' in marks -> "e"
                '\u064f' in marks -> "o"
                '\u064c' in marks -> "on"
                '\u064d' in marks -> "en"
                else -> null
            }

            if (target == -2) {
                if (vowel != null) {
                    if (out.isNotEmpty() && (out[0] in SHORT_VOWELS || out[0] == 'A')) {
                        out[0] = vowel[0]
                        if (vowel.length > 1) {
                            for (vi in 1 until vowel.length) out.add(vi, vowel[vi])
                        }
                    } else {
                        for (vi in vowel.indices) out.add(vi, vowel[vi])
                    }
                    pos = vowel.length
                }
                continue
            }

            if (target < 0) continue

            val consChar = out[target]
            val consEnd = if (hasShadda) {
                if (target + 1 < out.size && out[target + 1] == consChar) {
                    target + 1
                } else {
                    out.add(target + 1, consChar)
                    target + 1
                }
            } else {
                target
            }

            val after = consEnd + 1
            if (hasSukun) {
                if (after < out.size && out[after] in SHORT_VOWELS) {
                    out.removeAt(after)
                }
            } else if (vowel != null) {
                if (after < out.size && out[after] in SHORT_VOWELS) {
                    out[after] = vowel[0]
                    if (vowel.length > 1) {
                        for (vi in 1 until vowel.length) out.add(after + vi, vowel[vi])
                    }
                } else {
                    for (vi in vowel.indices) out.add(after + vi, vowel[vi])
                }
                pos = after + vowel.length
            } else {
                pos = after
            }
        }

        var res = out.joinToString("")
        if (tanvinTail.isNotEmpty() && !res.endsWith(tanvinTail)) {
            if (res.isNotEmpty() && (res.last() in SHORT_VOWELS || res.last() == 'A')) {
                res = res.dropLast(1)
            }
            res += tanvinTail
        }
        return res
    }

    private fun lookupWordStem(
        rawTok: String,
        lexicon: Map<String, String>,
    ): String? {
        lexicon[rawTok]?.let { return it }
        if (hasDiacritics(rawTok)) {
            val bare = stripDiacritics(rawTok)
            lexicon[bare]?.let { base -> return applyDiacriticsToRepr1(rawTok, base) }
        }
        return null
    }

    fun loadFromStream(stream: InputStream): Int {
        val map = HashMap<String, String>(20_000)
        BufferedReader(InputStreamReader(stream, Charsets.UTF_8)).use { reader ->
            reader.forEachLine { line ->
                val tab = line.indexOf('\t')
                if (tab > 0 && tab + 1 < line.length) {
                    val word = line.substring(0, tab).trim()
                    val repr1 = line.substring(tab + 1).trim()
                    if (word.isNotEmpty() && repr1.isNotEmpty()) {
                        map[word] = repr1
                    }
                }
            }
        }
        map.putAll(WORD_REPR1)
        activeLexicon = map
        return map.size
    }

    fun loadFromMap(extraLexicon: Map<String, String>) {
        val map = HashMap<String, String>(extraLexicon.size + WORD_REPR1.size)
        map.putAll(extraLexicon)
        map.putAll(WORD_REPR1)
        activeLexicon = map
    }

    private fun extractEzafeSuffix(g2pToken: String, targetStem: String): String {
        val rawEz = when {
            g2pToken.endsWith("-ye") && g2pToken.length > 3 -> "-ye"
            g2pToken.endsWith("-e") && g2pToken.length > 2 -> "-e"
            else -> return ""
        }
        val lastCh = targetStem.lastOrNull() ?: return rawEz
        return if (rawEz == "-e" && (lastCh == 'a' || lastCh == 'A' || lastCh == 'e' || lastCh == 'o' || lastCh == 'i' || lastCh == 'u')) {
            "-ye"
        } else {
            rawEz
        }
    }

    fun phonemizePersianSpan(
        span: String,
        lexicon: Map<String, String> = activeLexicon,
        g2pLookup: (String) -> String,
    ): List<List<Pair<String, Int>>> {
        val tokens = span.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
        if (tokens.isEmpty()) return emptyList()

        // 1. Zero-G2P fast path when every token is enclitic "و", exact lexicon match, or diacritized lexicon stem
        val resolvedStems = Array<String?>(tokens.size) { i ->
            if (tokens[i] == "و") "o" else lookupWordStem(tokens[i], lexicon)
        }
        if (resolvedStems.all { it != null }) {
            val out = mutableListOf<MutableList<Pair<String, Int>>>()
            for (i in tokens.indices) {
                if (tokens[i] == "و") {
                    if (out.isNotEmpty()) out.last().add("o" to 0) else out.add(mutableListOf("o" to 0))
                } else {
                    for (w in AvaPhonemeMapper.repr1ToWords(resolvedStems[i]!!)) {
                        out.add(w.toMutableList())
                    }
                }
            }
            return out
        }

        val unknownCount = resolvedStems.count { it == null }

        // 2. For long mostly-known spans (> 4 words, <= 45% unknown), run ByT5 ONLY on contiguous unknown runs
        // to cut autoregressive decoding latency by 3x-8x while scrolling Soroush/Telegram chats!
        if (tokens.size > 4 && unknownCount * 100 <= tokens.size * 45) {
            return phonemizeUnknownChunksOnly(tokens, resolvedStems, g2pLookup)
        }

        // 3. Single-pass G2P for the whole span on undiacritized text so ByT5 keeps natural -e/-ye ezafe context,
        // while preserving explicit harakat and curated lexicon stems.
        val cleanTokens = tokens.map { if (hasDiacritics(it)) stripDiacritics(it) else it }
        val fullRepr1 = g2pLookup(cleanTokens.joinToString(" ")).trim()
        val rTokens = if (fullRepr1.isEmpty()) {
            return emptyList()
        } else {
            fullRepr1.split(Regex("\\s+")).filter { it.isNotEmpty() }
        }

        if (rTokens.size == tokens.size) {
            val out = mutableListOf<MutableList<Pair<String, Int>>>()
            for (i in tokens.indices) {
                val tok = tokens[i]
                val rawR = rTokens[i]
                if (tok == "و") {
                    if (out.isNotEmpty()) out.last().add("o" to 0) else out.add(mutableListOf("o" to 0))
                    continue
                }
                val lexStem = resolvedStems[i]
                val finalRepr1 = if (lexStem != null) {
                    val nextIsWa = i + 1 < tokens.size && tokens[i + 1] == "و"
                    val ez = if (nextIsWa) "" else extractEzafeSuffix(rawR, lexStem)
                    lexStem + ez
                } else if (hasDiacritics(tok)) {
                    applyDiacriticsToRepr1(tok, rawR)
                } else {
                    rawR
                }
                for (w in AvaPhonemeMapper.repr1ToWords(finalRepr1)) {
                    out.add(w.toMutableList())
                }
            }
            return out
        }

        return phonemizeUnknownChunksOnly(tokens, resolvedStems, g2pLookup)
    }

    private fun phonemizeUnknownChunksOnly(
        tokens: List<String>,
        resolvedStems: Array<String?>,
        g2pLookup: (String) -> String,
    ): List<List<Pair<String, Int>>> {
        val outWords = mutableListOf<MutableList<Pair<String, Int>>>()
        val buf = mutableListOf<String>()

        fun flushBuf() {
            if (buf.isEmpty()) return
            val cleanBuf = buf.map { if (hasDiacritics(it)) stripDiacritics(it) else it }
            val repr1 = g2pLookup(cleanBuf.joinToString(" ")).trim()
            if (repr1.isNotBlank()) {
                val rToks = repr1.split(Regex("\\s+")).filter { it.isNotEmpty() }
                if (rToks.size == buf.size) {
                    for (j in buf.indices) {
                        val finalR = if (hasDiacritics(buf[j])) applyDiacriticsToRepr1(buf[j], rToks[j]) else rToks[j]
                        for (w in AvaPhonemeMapper.repr1ToWords(finalR)) {
                            outWords.add(w.toMutableList())
                        }
                    }
                } else {
                    for (w in AvaPhonemeMapper.repr1ToWords(repr1)) {
                        outWords.add(w.toMutableList())
                    }
                }
            }
            buf.clear()
        }

        for (i in tokens.indices) {
            val tok = tokens[i]
            val stem = resolvedStems[i]
            when {
                tok == "و" -> {
                    flushBuf()
                    if (outWords.isNotEmpty()) {
                        outWords.last().add("o" to 0)
                    } else {
                        outWords.add(mutableListOf("o" to 0))
                    }
                }
                stem != null -> {
                    flushBuf()
                    for (w in AvaPhonemeMapper.repr1ToWords(stem)) {
                        outWords.add(w.toMutableList())
                    }
                }
                else -> buf.add(tok)
            }
        }
        flushBuf()
        return outWords
    }
}
