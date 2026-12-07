package ir.seros.ailin2.engine

import java.io.InputStream
import java.util.LinkedHashMap

/**
 * English word -> unified 84-symbol IPA converter backed by live embedded eSpeak NG 1.52.0 (`en-us`)
 * with static `lexicon_en.tsv`, acronym spelling, and English letter-to-phoneme fallback.
 */
class AvaEnglishPhonemizer(
    private val lexicon: Map<String, String>,
    @Volatile var espeakFn: ((String) -> String)? = null,
) {
    private val espeakCache = object : LinkedHashMap<String, List<List<Pair<String, Int>>>>(256, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, List<List<Pair<String, Int>>>>?): Boolean {
            return size > 2048
        }
    }

    companion object {
        private const val ZWJ = '\u200d'
        private val MULTI_PHONES: List<String> = AvaPhonemeMapper.PHONE_SET
            .filter { it.length > 1 }
            .sortedByDescending { it.length }

        private val CAMEL_RE = Regex("([a-z])([A-Z])")
        private val WORD_RE = Regex("[A-Za-z0-9]+(?:'[A-Za-z]+)?")
        private val WHITESPACE_RE = Regex("\\s+")
        private val SPECIAL_ACRONYMS = setOf("AI", "UI", "UX", "ID", "OS", "TV", "PC", "OK", "FT", "IR")
        private val SPECIAL_LOWER_ACRONYMS = setOf(
            "ir", "ui", "ux", "tv", "pc", "os", "txt", "pdf", "exe", "rar",
            "apk", "png", "jpg", "jpeg", "gif", "svg", "ogg", "mkv",
            "csv", "tsv", "dll", "sys", "cmd", "py", "kt", "js", "ts",
            "css", "html", "xml", "json", "docx", "xlsx", "pptx",
            "url", "api", "usb", "cpu", "gpu", "ssd", "hdd", "vpn",
            "dns", "ssh", "ftp", "sql", "nvda", "tts", "sapi", "bios", "uefi",
        )
        private val BUILTIN_EN_OVERRIDES = mapOf(
            "unigram" to "j ˈuː n ɪ ɡ ɹ æ m",
            "ailin" to "ˈɑː j l ɪ n",
            "telegram" to "t ˈɛ l ɪ ɡ ɹ æ m",
            "whatsapp" to "w ˈʌ t s æ p",
            "youtube" to "j ˈuː t uː b",
            "instagram" to "ˈɪ n s t ə ɡ ɹ æ m",
            "chatgpt" to "tʃ ˈæ t dʒ ˌiː p ˌiː t ˈiː",
            "openai" to "ˈoʊ p ə n ˌeɪ ˈaɪ",
            "gemini" to "dʒ ˈɛ m ɪ n aɪ",
            "github" to "ɡ ˈɪ t h ʌ b",
            "wifi" to "w ˈaɪ f aɪ",
            "nvda" to "ˈɛ n v ˈiː d ˈiː ˈeɪ",
            "sapi" to "s ˈæ p i",
        )
        private val ONES = listOf(
            "zero", "one", "two", "three", "four", "five", "six", "seven", "eight", "nine",
            "ten", "eleven", "twelve", "thirteen", "fourteen", "fifteen", "sixteen", "seventeen", "eighteen", "nineteen"
        )
        private val TENS = listOf("", "", "twenty", "thirty", "forty", "fifty", "sixty", "seventy", "eighty", "ninety")

        private fun intToEnWords(numStr: String): List<String> {
            if (numStr.length > 6) return numStr.mapNotNull { it.digitToIntOrNull()?.let { d -> ONES[d] } }
            val n = numStr.toIntOrNull() ?: return emptyList()
            if (n < 20) return listOf(ONES[n])
            if (n < 100) {
                val t = n / 10
                val o = n % 10
                return if (o == 0) listOf(TENS[t]) else listOf(TENS[t], ONES[o])
            }
            if (n < 1000) {
                val h = n / 100
                val r = n % 100
                val res = mutableListOf(ONES[h], "hundred")
                if (r > 0) res.addAll(intToEnWords(r.toString()))
                return res
            }
            val k = n / 1000
            val r = n % 1000
            val res = intToEnWords(k.toString()).toMutableList()
            res.add("thousand")
            if (r > 0) res.addAll(intToEnWords(r.toString()))
            return res
        }

        private val EN_LETTERS = mapOf(
            'a' to "ˈeɪ", 'b' to "b ˈiː", 'c' to "s ˈiː", 'd' to "d ˈiː",
            'e' to "ˈiː", 'f' to "ˈɛ f", 'g' to "dʒ ˈiː", 'h' to "ˈeɪ tʃ",
            'i' to "ˈaɪ", 'j' to "dʒ ˈeɪ", 'k' to "k ˈeɪ", 'l' to "ˈɛ l",
            'm' to "ˈɛ m", 'n' to "ˈɛ n", 'o' to "ˈoʊ", 'p' to "p ˈiː",
            'q' to "k j ˈuː", 'r' to "ˈɑːɹ", 's' to "ˈɛ s", 't' to "t ˈiː",
            'u' to "j ˈuː", 'v' to "v ˈiː", 'w' to "d ˈʌ b əl j ˌuː",
            'x' to "ˈɛ k s", 'y' to "w ˈaɪ", 'z' to "z ˈiː",
        )

        private val FALLBACK_SINGLE = mapOf(
            'a' to "æ", 'b' to "b", 'c' to "k", 'd' to "d", 'e' to "ɛ",
            'f' to "f", 'g' to "ɡ", 'h' to "h", 'i' to "ɪ", 'j' to "dʒ",
            'k' to "k", 'l' to "l", 'm' to "m", 'n' to "n", 'o' to "ɑː",
            'p' to "p", 'q' to "k", 'r' to "ɹ", 's' to "s", 't' to "t",
            'u' to "ʌ", 'v' to "v", 'w' to "w", 'x' to "k s", 'y' to "j", 'z' to "z",
        )

        fun loadFromStream(
            stream: InputStream,
            espeakFn: ((String) -> String)? = null,
        ): AvaEnglishPhonemizer {
            val map = HashMap<String, String>(65_536)
            stream.bufferedReader(Charsets.UTF_8).useLines { lines ->
                for (line in lines) {
                    val tab = line.indexOf('\t')
                    if (tab <= 0 || tab + 1 >= line.length) continue
                    val word = line.substring(0, tab).trim().lowercase()
                    val ipa = line.substring(tab + 1).trim()
                    if (word.isNotEmpty() && ipa.isNotEmpty()) {
                        map.putIfAbsent(word, ipa)
                    }
                }
            }
            return AvaEnglishPhonemizer(map, espeakFn)
        }

        private fun ruleFallback(word: String): String {
            val out = mutableListOf<String>()
            var i = 0
            while (i < word.length) {
                val r = word.substring(i)
                when {
                    r.startsWith("uni") && i == 0 -> { out += listOf("j", "uː", "n", "ɪ"); i += 3 }
                    r.startsWith("tion") -> { out += listOf("ʃ", "ə", "n"); i += 4 }
                    r.startsWith("ch") -> { out += "tʃ"; i += 2 }
                    r.startsWith("sh") -> { out += "ʃ"; i += 2 }
                    r.startsWith("th") -> { out += "θ"; i += 2 }
                    r.startsWith("ph") -> { out += "f"; i += 2 }
                    r.startsWith("ng") -> { out += "ŋ"; i += 2 }
                    r.startsWith("ee") || r.startsWith("ea") -> { out += "iː"; i += 2 }
                    r.startsWith("oo") -> { out += "uː"; i += 2 }
                    r.startsWith("ou") || r.startsWith("ow") -> { out += "aʊ"; i += 2 }
                    r.startsWith("ai") || r.startsWith("ay") -> { out += "eɪ"; i += 2 }
                    r.startsWith("ck") -> { out += "k"; i += 2 }
                    else -> {
                        FALLBACK_SINGLE[word[i]]?.let { m ->
                            for (p in m.split(' ')) if (p.isNotEmpty()) out += p
                        }
                        i++
                    }
                }
            }
            return out.joinToString(" ")
        }
    }

    private fun ipaToUnits(ipaStr: String): List<Pair<String, Int>> {
        val units = mutableListOf<Pair<String, Int>>()
        for (rawUnit in ipaStr.split(WHITESPACE_RE)) {
            if (rawUnit.isEmpty()) continue
            var u = rawUnit
            var lvl = 0
            if (u.startsWith("ˈ")) {
                lvl = 1
                u = u.substring(1)
            } else if (u.startsWith("ˌ")) {
                lvl = 2
                u = u.substring(1)
            }
            if (u in AvaPhonemeMapper.PHONE_SET) {
                units.add(u to lvl)
            }
        }
        return units
    }

    private fun espeakIpaToWords(ipaStr: String): List<List<Pair<String, Int>>> {
        val words = mutableListOf<List<Pair<String, Int>>>()
        val ps = AvaPhonemeMapper.PHONE_SET
        for (wtok in ipaStr.trim().split(WHITESPACE_RE)) {
            if (wtok.isEmpty()) continue
            val units = mutableListOf<Pair<String, Int>>()
            var i = 0
            val n = wtok.length
            var pendingLvl = 0
            while (i < n) {
                val ch = wtok[i]
                if (ch == 'ˈ') {
                    pendingLvl = 1
                    i++
                    continue
                }
                if (ch == 'ˌ') {
                    pendingLvl = 2
                    i++
                    continue
                }
                if (ch == ZWJ) {
                    i++
                    continue
                }
                // Handle ZWJ-tied multi-character IPA symbols (e.g., t‍ʃ, d‍ʒ, a‍ɪ, ɑː‍ɹ, ə‍l, a‍ɪ‍ə)
                if (i + 1 < n && (wtok[i + 1] == ZWJ || (i + 2 < n && (wtok[i + 1] == 'ː' || wtok[i + 1] == '̩') && wtok[i + 2] == ZWJ))) {
                    var j = i + 1
                    val cand = StringBuilder().append(ch)
                    var rawEnd = j
                    while (j < n) {
                        if (wtok[j] == 'ː' || wtok[j] == '̩') {
                            cand.append(wtok[j])
                            j++
                            rawEnd = j
                        } else if (wtok[j] == ZWJ && j + 1 < n) {
                            cand.append(wtok[j + 1])
                            j += 2
                            rawEnd = j
                        } else {
                            break
                        }
                    }
                    val candStr = cand.toString()
                    if (rawEnd > i + 1 && candStr in ps) {
                        units.add(candStr to pendingLvl)
                        pendingLvl = 0
                        i = rawEnd
                        continue
                    }
                }
                var matched: String? = null
                for (m in MULTI_PHONES) {
                    if (wtok.startsWith(m, i)) {
                        matched = m
                        i += m.length
                        break
                    }
                }
                if (matched != null) {
                    units.add(matched to pendingLvl)
                    pendingLvl = 0
                    continue
                }
                val chStr = ch.toString()
                if (chStr in ps) {
                    units.add(chStr to pendingLvl)
                    pendingLvl = 0
                }
                i++
            }
            if (units.isNotEmpty()) words.add(units)
        }
        return words
    }

    private fun espeakPhraseWords(phrase: String): List<List<Pair<String, Int>>> {
        val fn = espeakFn ?: return emptyList()
        if (phrase.isEmpty()) return emptyList()
        synchronized(espeakCache) {
            espeakCache[phrase]?.let { return it }
        }
        val ipa = runCatching { fn(phrase) }.getOrNull().orEmpty()
        if (ipa.isEmpty()) return emptyList()
        val parsed = espeakIpaToWords(ipa)
        if (parsed.isNotEmpty()) {
            synchronized(espeakCache) {
                espeakCache[phrase] = parsed
            }
        }
        return parsed
    }

    private fun isAcronymToken(w: String, low: String): Boolean {
        val hasVowel = w.any { it in "AEIOUaeiouYy" }
        val allUpper = w.isNotEmpty() && w.all { it in 'A'..'Z' }
        if (w in SPECIAL_ACRONYMS || low in SPECIAL_LOWER_ACRONYMS) return true
        if (w.length in 2..4 && !hasVowel) return true
        if (w.length in 3..5 && allUpper && !lexicon.containsKey(low)) return true
        return false
    }

    private fun lexiconOrFallbackWord(low: String): List<Pair<String, Int>> {
        var ipaStr = lexicon[low]
        if (ipaStr == null) {
            ipaStr = when {
                low.endsWith("s") && low.length > 1 && lexicon.containsKey(low.dropLast(1)) -> {
                    lexicon.getValue(low.dropLast(1)) + " z"
                }
                low.endsWith("ing") && low.length > 3 && (lexicon.containsKey(low.dropLast(3)) || lexicon.containsKey(low.dropLast(3) + "e")) -> {
                    (lexicon[low.dropLast(3)] ?: lexicon.getValue(low.dropLast(3) + "e")) + " ɪ ŋ"
                }
                low.endsWith("ed") && low.length > 2 && (lexicon.containsKey(low.dropLast(2)) || lexicon.containsKey(low.dropLast(2) + "e")) -> {
                    (lexicon[low.dropLast(2)] ?: lexicon.getValue(low.dropLast(2) + "e")) + " d"
                }
                else -> ruleFallback(low)
            }
        }
        return ipaToUnits(ipaStr)
    }

    fun englishToWords(span: String, isCharMode: Boolean = false): List<List<Pair<String, Int>>> {
        val stripped = span.trim()
        if (isCharMode || (stripped.length == 1 && stripped[0].isLetter() && stripped[0].code < 128)) {
            val words = mutableListOf<List<Pair<String, Int>>>()
            for (ch in stripped) {
                if (ch.isWhitespace()) continue
                if (ch.isDigit()) {
                    for (dw in intToEnWords(ch.toString())) {
                        val u = ipaToUnits(lexicon[dw] ?: ruleFallback(dw))
                        if (u.isNotEmpty()) words.add(u)
                    }
                } else if (ch.isLetter() && ch.code < 128) {
                    val letterIpa = EN_LETTERS[ch.lowercaseChar()] ?: continue
                    val u = ipaToUnits(letterIpa)
                    if (u.isNotEmpty()) words.add(u)
                }
            }
            return words
        }

        val rawParts = mutableListOf<String>()
        for (tok in span.split(WHITESPACE_RE)) {
            if (tok.isEmpty()) continue
            if (tok.lowercase() in BUILTIN_EN_OVERRIDES) {
                rawParts.add(tok)
            } else {
                rawParts.add(CAMEL_RE.replace(tok, "$1 $2"))
            }
        }
        val spaced = rawParts.joinToString(" ")

        val words = mutableListOf<List<Pair<String, Int>>>()
        val espeakRun = mutableListOf<String>()

        fun flushEspeakRun() {
            if (espeakRun.isEmpty()) return
            val phrase = espeakRun.joinToString(" ")
            val esWords = espeakPhraseWords(phrase)
            if (esWords.isNotEmpty()) {
                words.addAll(esWords)
            } else {
                for (rw in espeakRun) {
                    val u = lexiconOrFallbackWord(rw.lowercase())
                    if (u.isNotEmpty()) words.add(u)
                }
            }
            espeakRun.clear()
        }

        for (match in WORD_RE.findAll(spaced)) {
            val w = match.value
            if (w.all { it.isDigit() }) {
                flushEspeakRun()
                for (dw in intToEnWords(w)) {
                    val u = ipaToUnits(lexicon[dw] ?: ruleFallback(dw))
                    if (u.isNotEmpty()) words.add(u)
                }
                continue
            }
            val low = w.lowercase()
            val ov = BUILTIN_EN_OVERRIDES[low]
            if (ov != null) {
                flushEspeakRun()
                val u = ipaToUnits(ov)
                if (u.isNotEmpty()) words.add(u)
                continue
            }
            if (isAcronymToken(w, low)) {
                flushEspeakRun()
                val acronymUnits = mutableListOf<Pair<String, Int>>()
                for (ch in low) {
                    val letterIpa = EN_LETTERS[ch] ?: continue
                    acronymUnits.addAll(ipaToUnits(letterIpa))
                }
                if (acronymUnits.isNotEmpty()) words.add(acronymUnits)
                continue
            }
            if (espeakFn != null) {
                // Known uppercase words (SAVE, CANCEL, IT, US) -> lowercase so eSpeak speaks instead of spelling
                if (w.all { it in 'A'..'Z' } && lexicon.containsKey(low)) {
                    espeakRun.add(low)
                } else {
                    espeakRun.add(w)
                }
            } else {
                val u = lexiconOrFallbackWord(low)
                if (u.isNotEmpty()) words.add(u)
            }
        }

        flushEspeakRun()
        return words
    }
}
