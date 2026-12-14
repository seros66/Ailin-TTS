package ir.seros.ailin2.engine

import java.io.InputStream
import java.util.LinkedHashMap

/**
 * English word -> unified 84-symbol IPA converter backed by live embedded eSpeak NG 1.52.0 (`en-us`),
 * curated smartphone/UI/tech dictionary ([AilinEnDictionary]), static `lexicon_en.tsv` fallback,
 * acronym spelling, mixed alphanumeric splitting (`5G`, `A16`, `120Hz`), and rule fallback.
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
        private val WORD_RE = Regex("[A-Za-z0-9]+(?:[-'][A-Za-z0-9]+)*")
        private val MIXED_PART_RE = Regex("[A-Za-z]+|\\d+")
        private val ORDINAL_RE = Regex("^\\d+(?:st|nd|rd|th)$")
        private val WHITESPACE_RE = Regex("\\s+")
        private val SPECIAL_ACRONYMS = setOf(
            "AI", "UI", "UX", "ID", "OS", "TV", "PC", "OK", "FT", "IR",
            "US", "UK", "UAE", "USA", "DJ", "PR", "VR", "AR", "XR", "IP", "IO", "IQ", "HQ", "AM", "PM",
            "KB", "MB", "GB", "TB", "SD", "HD", "AC", "DC", "AV", "FM",
            "VPN", "DNS", "USB", "OTP", "PUK", "NFC", "GPS", "LTE", "PDF", "APK", "AAB", "EXE",
            "URL", "URI", "API", "SDK", "CLI", "GUI", "IDE", "SSH", "FTP", "SFTP", "SQL",
            "HTML", "HTTP", "HTTPS", "XML", "CSV", "TSV", "PNG", "JPG", "JPEG", "SVG",
            "AAC", "OGG", "MKV", "WAV", "FLAC", "RAR", "CPU", "GPU", "SSD", "HDD", "NVME",
            "HDMI", "VGA", "DPI", "PPI", "FPS", "RGB", "HDR", "FHD", "UHD", "QHD", "LCD", "LED",
            "BIOS", "UEFI", "IMEI", "SSID", "UUID", "RCS", "USSD", "VOIP", "TLS", "SSL", "AES", "RSA", "SHA",
            "OCR", "RTL", "LTR", "FAQ", "ATM", "VIP", "CEO", "CTO", "CFO", "DIY", "ETA", "FYI", "IMO", "ASAP",
        )
        private val SPECIAL_LOWER_ACRONYMS = setOf(
            "ir", "ui", "ux", "tv", "pc", "os", "txt", "pdf", "exe", "rar",
            "apk", "aab", "png", "jpg", "jpeg", "svg", "ogg", "mkv",
            "csv", "tsv", "dll", "sys", "cmd", "py", "kt", "js", "ts",
            "css", "html", "xml", "docx", "xlsx", "pptx",
            "url", "uri", "api", "sdk", "cli", "gui", "ide",
            "usb", "cpu", "gpu", "ssd", "hdd", "nvme", "hdmi",
            "vpn", "dns", "ssh", "ftp", "sftp", "sql", "otp", "puk",
            "nfc", "gps", "lte", "imei", "ssid", "uuid", "bios", "uefi",
        )
        private val COMMON_UPPERCASE_WORDS = setOf(
            "save", "cancel", "open", "close", "back", "next", "done", "exit", "play", "pause",
            "stop", "edit", "copy", "paste", "cut", "send", "read", "find", "help", "info",
            "home", "menu", "list", "view", "note", "notes", "file", "files", "chat", "chats",
            "call", "calls", "user", "name", "date", "time", "wait", "more", "less", "like",
            "pass", "fail", "fast", "slow", "high", "low", "dark", "light", "mode", "auto",
            "full", "free", "safe", "good", "real", "live", "sync", "test", "text", "true",
            "false", "null", "void", "main", "start", "reset", "clear", "apply", "allow",
            "deny", "skip", "retry", "update", "delete", "remove", "create", "select", "search",
            "share", "reply", "mute", "unmute", "lock", "unlock", "login", "logout", "online",
            "offline", "active", "error", "warn", "warning", "success", "failed", "loading",
            "ready", "android", "windows", "linux", "english", "persian", "ailin", "talkback",
            "setting", "settings", "volume", "speed", "pitch", "voice", "sound", "audio",
            "video", "photo", "image", "screen", "button", "apps", "maps", "docs", "mail",
            "gmail", "data", "plus", "mini", "lite", "max", "pro", "card", "bank", "cash",
            "book", "gift", "shop", "cart", "deal", "sale", "cool", "nice", "love", "ring",
            "type", "zoom", "crop", "scan", "wall", "tabs", "icon", "logo", "font", "size",
            "item", "page", "post", "link", "sort", "hide", "show", "turn", "join", "wipe",
            "swap", "drop", "drag", "hold", "push", "pull", "feed", "tags", "poll", "quiz",
            "game", "team", "room", "zone", "plan", "paid", "sign", "form", "song", "clip",
            "shot", "blur", "glow", "warm", "pure", "care", "news", "work", "jobs", "tips",
            "top", "new", "add", "off", "yes", "not", "and", "for", "the", "you", "all",
            "in", "on", "at", "to", "of", "by", "my", "we", "he", "me", "up", "go", "do",
            "so", "no", "or", "as", "is", "be", "an", "if", "it",
        )
        private val ONES = listOf(
            "zero", "one", "two", "three", "four", "five", "six", "seven", "eight", "nine",
            "ten", "eleven", "twelve", "thirteen", "fourteen", "fifteen", "sixteen", "seventeen", "eighteen", "nineteen"
        )
        private val TENS = listOf("", "", "twenty", "thirty", "forty", "fifty", "sixty", "seventy", "eighty", "ninety")

        private fun intToEnWords(numStr: String): List<String> {
            if (numStr.length > 6 || (numStr.length > 1 && numStr.startsWith("0"))) {
                return numStr.mapNotNull { it.digitToIntOrNull()?.let { d -> ONES[d] } }
            }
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

    private fun lookupOverride(low: String): String? {
        AilinEnDictionary.WORDS[low]?.let { return it }
        if (low.endsWith("'s") && low.length > 2) {
            val base = low.dropLast(2)
            AilinEnDictionary.WORDS[base]?.let { return "$it z" }
        }
        return null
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
        if (w.length in 2..5 && !hasVowel && w.none { it.isDigit() }) return true
        if (low in COMMON_UPPERCASE_WORDS) return false
        if (allUpper && w.length in 3..5 && lexicon.isNotEmpty() && !lexicon.containsKey(low)) return true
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
                        val es = if (espeakFn != null) espeakPhraseWords(dw) else emptyList()
                        if (es.isNotEmpty()) {
                            words.addAll(es)
                        } else {
                            val u = ipaToUnits(lexicon[dw] ?: ruleFallback(dw))
                            if (u.isNotEmpty()) words.add(u)
                        }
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
            val lowTok = tok.lowercase()
            val baseTok = if (lowTok.endsWith("'s") && lowTok.length > 2) lowTok.dropLast(2) else lowTok
            if (lowTok in AilinEnDictionary.WORDS || baseTok in AilinEnDictionary.WORDS || tok.any { it.isDigit() }) {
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

        fun emitDigits(numStr: String) {
            val enNums = intToEnWords(numStr)
            if (espeakFn != null) {
                espeakRun.addAll(enNums)
                return
            }
            for (dw in enNums) {
                val u = ipaToUnits(lexicon[dw] ?: ruleFallback(dw))
                if (u.isNotEmpty()) words.add(u)
            }
        }

        fun emitLetters(text: String) {
            flushEspeakRun()
            val acronymUnits = mutableListOf<Pair<String, Int>>()
            for (ch in text.lowercase()) {
                val letterIpa = EN_LETTERS[ch] ?: continue
                acronymUnits.addAll(ipaToUnits(letterIpa))
            }
            if (acronymUnits.isNotEmpty()) words.add(acronymUnits)
        }

        fun processToken(w: String) {
            if (w.isEmpty()) return
            if (w.all { it.isDigit() }) {
                emitDigits(w)
                return
            }
            val low = w.lowercase()
            val ov = lookupOverride(low)
            if (ov != null) {
                flushEspeakRun()
                val u = ipaToUnits(ov)
                if (u.isNotEmpty()) words.add(u)
                return
            }
            if ('-' in w) {
                for (sub in w.split('-')) {
                    if (sub.isNotEmpty()) processToken(sub)
                }
                return
            }
            if (ORDINAL_RE.matches(low) && espeakFn != null) {
                espeakRun.add(low)
                return
            }
            if (w.any { it.isDigit() } && w.any { it.isLetter() }) {
                for (partMatch in MIXED_PART_RE.findAll(w)) {
                    val p = partMatch.value
                    when {
                        p.all { it.isDigit() } -> emitDigits(p)
                        p.length == 1 -> emitLetters(p)
                        else -> {
                            val expanded = if (p.lowercase() in AilinEnDictionary.WORDS) {
                                p
                            } else {
                                CAMEL_RE.replace(p, "$1 $2")
                            }
                            if (' ' in expanded) {
                                for (sub in expanded.split(' ')) {
                                    if (sub.isNotEmpty()) processToken(sub)
                                }
                            } else {
                                processToken(expanded)
                            }
                        }
                    }
                }
                return
            }
            if (isAcronymToken(w, low)) {
                emitLetters(low)
                return
            }
            if (espeakFn != null) {
                val allUpper = w.all { it in 'A'..'Z' }
                if (allUpper) {
                    espeakRun.add(low)
                } else {
                    espeakRun.add(w)
                }
            } else {
                val u = lexiconOrFallbackWord(low)
                if (u.isNotEmpty()) words.add(u)
            }
        }

        for (match in WORD_RE.findAll(spaced)) {
            processToken(match.value)
        }

        flushEspeakRun()
        return words
    }
}
