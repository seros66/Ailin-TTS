package ir.seros.ailin2.engine

import java.io.BufferedReader
import java.io.InputStream
import java.io.InputStreamReader

/**
 * Exact Repr1 Persian pronunciation dictionary combining:
 * - Curated high-priority entries for TalkBack UI, Iranian numbers, and Ailin brand words
 * - 15k+ Shadyar Khodayari / eSpeak-NG Persian exception dictionary entries (`assets/models/fa/fa_lexicon.tsv`)
 * Uses a zero-latency 0-G2P fast path when all tokens match, and single-pass aligned G2P
 * with kasr-e-ezafe (`-e` / `-ye`) preservation for mixed clauses.
 */
object AilinFaLexicon {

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
        "نه" to "noh",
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
        // Words where ByT5 G2P drifts or mis-vowels
        "مبلغ" to "mablaq",
        "کیبورد" to "kibord",
        "تلگرام" to "telegrAm",
        "موبایل" to "mobAyl",
        "بلوتوث" to "bolutus",
        "واتساپ" to "vAtsAp",
        "اینستاگرام" to "?instAgrAm",
        "وای‌فای" to "vAyfAy",
        "دگمه" to "dokme",
        "دکمه" to "dokme",
        "سلام" to "salAm",
        "شماره" to "SomAre",
        "پیام" to "payAm",
        "تایید" to "ta?yid",
        "تاک‌بک" to "tAkbak",
        "آیلین" to "?Aylin",
    )

    @Volatile
    private var activeLexicon: Map<String, String> = WORD_REPR1

    fun size(): Int = activeLexicon.size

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

        // 1. Zero-G2P fast path when every token is enclitic "و" or in dictionary
        if (tokens.all { it == "و" || it in lexicon }) {
            val out = mutableListOf<MutableList<Pair<String, Int>>>()
            for (tok in tokens) {
                if (tok == "و") {
                    if (out.isNotEmpty()) out.last().add("o" to 0) else out.add(mutableListOf("o" to 0))
                } else {
                    for (w in AvaPhonemeMapper.repr1ToWords(lexicon.getValue(tok))) {
                        out.add(w.toMutableList())
                    }
                }
            }
            return out
        }

        // 2. Single-pass G2P for the whole span: keeps context and kasr-e-ezafe (-e / -ye)
        val fullRepr1 = g2pLookup(tokens.joinToString(" ")).trim()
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
                val lexStem = lexicon[tok]
                val finalRepr1 = if (lexStem != null) {
                    val nextIsWa = i + 1 < tokens.size && tokens[i + 1] == "و"
                    val ez = if (nextIsWa) "" else extractEzafeSuffix(rawR, lexStem)
                    lexStem + ez
                } else {
                    rawR
                }
                for (w in AvaPhonemeMapper.repr1ToWords(finalRepr1)) {
                    out.add(w.toMutableList())
                }
            }
            return out
        }

        // 3. Fallback when G2P splits/merges tokens differently: chunked replacement
        val outWords = mutableListOf<MutableList<Pair<String, Int>>>()
        val buf = mutableListOf<String>()

        fun flushBuf() {
            if (buf.isEmpty()) return
            val repr1 = g2pLookup(buf.joinToString(" "))
            if (repr1.isNotBlank()) {
                for (w in AvaPhonemeMapper.repr1ToWords(repr1)) {
                    outWords.add(w.toMutableList())
                }
            }
            buf.clear()
        }

        for (tok in tokens) {
            when {
                tok == "و" -> {
                    flushBuf()
                    if (outWords.isNotEmpty()) {
                        outWords.last().add("o" to 0)
                    } else {
                        outWords.add(mutableListOf("o" to 0))
                    }
                }
                tok in lexicon -> {
                    flushBuf()
                    for (w in AvaPhonemeMapper.repr1ToWords(lexicon.getValue(tok))) {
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
