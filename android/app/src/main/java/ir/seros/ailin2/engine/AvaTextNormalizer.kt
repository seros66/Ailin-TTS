package ir.seros.ailin2.engine

import java.text.Normalizer

/**
 * Robust Persian text normalizer & streaming clause splitter for Ailin (آیلین).
 * Includes natural Iranian phone/mobile number formatting, leading-zero preservation,
 * thousands-separator support, and compact <= 95 char streaming chunking.
 */
object AvaTextNormalizer {

    private val CHAR_MAP = mapOf(
        '\u064a' to '\u06cc', // ي -> ی
        '\u0649' to '\u06cc', // ى -> ی
        '\u0643' to '\u06a9', // ك -> ک
        '\u0629' to '\u0647', // ة -> ه
        '\u06c0' to '\u0647', // ۀ -> ه
        '\u0623' to '\u0627', // أ -> ا
        '\u0625' to '\u0627', // إ -> ا
        '\u0671' to '\u0627', // ٱ -> ا
        '\u00a0' to ' ',
        ',' to '،',
        '?' to '؟',
        ';' to '؛',
        '–' to '—',
        '―' to '—',
        '"' to '«',
    )

    private val DROP_CHARS = setOf('\u0640', '\u200b', '\u200d', '\ufeff')
    private val NON_KEEP_DIACRITICS = Regex("[\\u064b-\\u064d\\u0652-\\u065f\\u0670]")
    private val MULTI_ZWNJ = Regex("\\u200c+")
    private val SPACE_ZWNJ = Regex("\\s+\\u200c|\\u200c\\s+")
    private val MULTI_SPACE = Regex("\\s+")
    private val CLEAN_SPACE_REGEX = Regex("[\\s\\ufeff]+")
    private val SENTENCE_SPLIT_REGEX = Regex("(?<=[.!؟?…][\"')\\]»]?)\\s+")
    private val CLAUSE_SPLIT_REGEX = Regex("(?<=[،,؛;:—])\\s+")
    private val ENGLISH_UI_REGEX = Regex("\\b[A-Za-z][A-Za-z0-9\\-]*\\b")
    private val ELLIPSIS_REGEX = Regex("\\.{3,}")
    private val DASH_REGEX = Regex("-{2,}|\\s-\\s")
    private val BREAK_WORDS = setOf("و", "که", "اما", "ولی", "یا", "چون", "تا", "اگر", "است", "بود", "شد", "باشد")

    private val TIME_REGEX = Regex("\\b(\\d{1,2}):(\\d{2})(?::(\\d{2}))?\\b")
    private val PERCENT_REGEX = Regex("(?<![A-Za-z0-9_])(\\d+(?:[,٬،]\\d{3})*(?:[./٫]\\d+)?)\\s*[%٪]")
    private val THOUSANDS_REGEX = Regex("(?<![A-Za-z0-9_])(\\d{1,3}(?:[,٬،]\\d{3})+)(?:[.٫](\\d+))?(?![A-Za-z0-9_])")
    private val DOT_THOUSANDS_REGEX = Regex("(?<![A-Za-z0-9_])(\\d{1,3}(?:\\.\\d{3}){2,})(?![A-Za-z0-9_])")
    private val DECIMAL_REGEX = Regex("(?<![A-Za-z0-9_])(\\d+)[.٫](\\d+)(?![A-Za-z0-9_])")

    // International +98 / 0098 mobile & Iranian mobile (09xx...) or landline (0xx...) even with dashes/spaces
    private val INTL_MOBILE_REGEX = Regex("(?:\\+|00)98[\\s\\-]*(9\\d{2})[\\s\\-]*(\\d{3})[\\s\\-]*(\\d{2})[\\s\\-]*(\\d{2})(?!\\d)")
    private val MOBILE_REGEX = Regex("(?<!\\d)(09\\d{2})[\\s\\-]*(\\d{3})[\\s\\-]*(\\d{2})[\\s\\-]*(\\d{2})(?!\\d)")
    private val LANDLINE_REGEX = Regex("(?<!\\d)(0[1-8]\\d)[\\s\\-]*(\\d{2})[\\s\\-]*(\\d{2})[\\s\\-]*(\\d{2})[\\s\\-]*(\\d{2})(?!\\d)")
    private val CARD_REGEX = Regex("(?<!\\d)(\\d{4})[\\s\\-]+(\\d{4})[\\s\\-]+(\\d{4})[\\s\\-]+(\\d{4})(?!\\d)")
    private val INTEGER_REGEX = Regex("(?<![A-Za-z0-9_])\\d+(?![A-Za-z0-9_])")

    val BUILTIN_ENGLISH_UI: Map<String, String> = mapOf(
        "wi-fi" to "وای‌فای",
        "wifi" to "وای‌فای",
        "bluetooth" to "بلوتوث",
        "whatsapp" to "واتساپ",
        "telegram" to "تلگرام",
        "instagram" to "اینستاگرام",
        "youtube" to "یوتیوب",
        "chrome" to "کروم",
        "google" to "گوگل",
        "android" to "اندروید",
        "talkback" to "تاک‌بک",
        "settings" to "تنظیمات",
        "battery" to "باتری",
        "camera" to "دوربین",
        "gallery" to "گالری",
        "gmail" to "جیمیل",
        "maps" to "مپ",
        "gps" to "جی‌پی‌اس",
        "vpn" to "وی‌پی‌ان",
        "sms" to "اس‌ام‌اس",
        "sim" to "سیم‌کارت",
        "usb" to "یو‌اس‌بی",
        "pdf" to "پی‌دی‌اف",
        "wav" to "ویو",
        "mp3" to "ام‌پی‌تری",
        "ai" to "اِی‌آی",
        "ok" to "اوکی",
        "cancel" to "لغو",
        "back" to "بازگشت",
        "home" to "خانه",
        "menu" to "منو",
        "search" to "جستجو",
        "share" to "اشتراک‌گذاری",
        "copy" to "کپی",
        "paste" to "چسباندن",
        "play" to "پخش",
        "pause" to "توقف",
        "stop" to "توقف",
        "next" to "بعدی",
        "previous" to "قبلی",
        "volume" to "صدا",
        "mute" to "بی‌صدا",
        "notification" to "اعلان",
        "notifications" to "اعلان‌ها",
        "download" to "دانلود",
        "upload" to "آپلود",
        "online" to "آنلاین",
        "offline" to "آفلاین",
        "button" to "دکمه",
        "switch" to "کلید",
        "checked" to "انتخاب شده",
        "unchecked" to "انتخاب نشده",
        "on" to "روشن",
        "off" to "خاموش",
        "ailin" to "آیلین",
    )

    private val ONES = arrayOf("صفر", "یک", "دو", "سه", "چهار", "پنج", "شش", "هفت", "هشت", "نه")
    private val TEENS = arrayOf(
        "ده", "یازده", "دوازده", "سیزده", "چهارده", "پانزده", "شانزده", "هفده", "هجده", "نوزده"
    )
    private val TENS = arrayOf("", "ده", "بیست", "سی", "چهل", "پنجاه", "شصت", "هفتاد", "هشتاد", "نود")
    private val HUNDREDS = arrayOf(
        "", "صد", "دویست", "سیصد", "چهارصد", "پانصد", "ششصد", "هفتصد", "هشتصد", "نهصد"
    )

    fun toAsciiDigits(text: String): String {
        val sb = StringBuilder(text.length)
        for (ch in text) {
            when (ch) {
                in '۰'..'۹' -> sb.append(('0'.code + (ch.code - '۰'.code)).toChar())
                in '٠'..'٩' -> sb.append(('0'.code + (ch.code - '٠'.code)).toChar())
                else -> sb.append(ch)
            }
        }
        return sb.toString()
    }

    /** Speak a short digit group while keeping every leading zero ("0912" -> "صفر نهصد و دوازده", "005" -> "صفر صفر پنج"). */
    private fun digitGroupToPersian(group: String): String {
        if (group.isEmpty()) return ""
        var zeros = 0
        while (zeros < group.length && group[zeros] == '0') zeros++
        if (zeros == group.length) {
            return List(zeros) { "صفر" }.joinToString(" ")
        }
        val prefix = if (zeros > 0) List(zeros) { "صفر" }.joinToString(" ") + " " else ""
        val restVal = group.substring(zeros).toLongOrNull() ?: 0L
        return prefix + intToPersian(restVal)
    }

    /** Break long codes/numbers (>= 10 digits) into clean 2-digit / 3-digit Iranian reading groups. */
    private fun longCodeToPersian(digits: String): String {
        if (digits.length == 16) {
            // Bank card style 4x4 -> pairs for extreme clarity
            return (0 until 16 step 2).joinToString("، ") { i -> digitGroupToPersian(digits.substring(i, i + 2)) }
        }
        val out = mutableListOf<String>()
        var i = 0
        while (i < digits.length) {
            val rem = digits.length - i
            val take = if (rem == 3 || rem >= 5 && rem % 2 == 1 && i == 0) 3 else minOf(2, rem)
            out.add(digitGroupToPersian(digits.substring(i, i + take)))
            i += take
        }
        return out.joinToString("، ")
    }

    fun intToPersian(n: Long): String {
        if (n == 0L) return "صفر"
        if (n < 0L) return "منفی " + intToPersian(-n)
        if (n >= 1_000_000_000_000L) {
            return n.toString().map { ONES[it - '0'] }.joinToString(" ")
        }
        val scales = arrayOf("", "هزار", "میلیون", "میلیارد")
        val parts = mutableListOf<String>()
        var rem = n
        var scaleIdx = 0
        while (rem > 0L) {
            val chunk = (rem % 1000L).toInt()
            if (chunk > 0) {
                val words = threeDigitsToPersian(chunk)
                val label = scales[scaleIdx]
                parts.add(
                    when {
                        label.isEmpty() -> words
                        chunk == 1 && scaleIdx == 1 -> "هزار"
                        else -> "$words $label"
                    }
                )
            }
            rem /= 1000L
            scaleIdx++
        }
        return parts.reversed().joinToString(" و ")
    }

    private fun threeDigitsToPersian(num: Int): String {
        val h = num / 100
        val r = num % 100
        val parts = mutableListOf<String>()
        if (h > 0) parts.add(HUNDREDS[h])
        if (r in 10..19) {
            parts.add(TEENS[r - 10])
        } else {
            val t = r / 10
            val o = r % 10
            if (t > 0) parts.add(TENS[t])
            if (o > 0) parts.add(ONES[o])
        }
        return parts.joinToString(" و ")
    }

    private fun fracToPersian(fracStr: String): String {
        if (fracStr.isEmpty()) return ""
        if (fracStr.all { it == '0' }) return List(fracStr.length) { "صفر" }.joinToString(" ")
        val zeros = fracStr.takeWhile { it == '0' }.length
        val prefix = if (zeros > 0) List(zeros) { "صفر" }.joinToString(" ") + " " else ""
        val rest = fracStr.substring(zeros).toLongOrNull() ?: return digitGroupToPersian(fracStr)
        return prefix + intToPersian(rest)
    }

    private fun padFaEdges(src: String, start: Int, end: Int, words: String): String {
        var out = words
        if (start > 0 && src[start - 1] in '\u0600'..'\u06FF') out = " $out"
        if (end < src.length && src[end] in '\u0600'..'\u06FF') out = "$out "
        return out
    }

    fun convertNumbersToPersian(text: String): String {
        var s = toAsciiDigits(text)

        // 1. +98 / 0098 Iranian mobile numbers
        s = INTL_MOBILE_REGEX.replace(s) { m ->
            val prefixWord = if (m.value.startsWith("+")) "مثبت نود و هشت" else "صفر صفر نود و هشت"
            val p1 = digitGroupToPersian(m.groupValues[1])
            val p2 = digitGroupToPersian(m.groupValues[2])
            val p3 = digitGroupToPersian(m.groupValues[3])
            val p4 = digitGroupToPersian(m.groupValues[4])
            "$prefixWord، $p1، $p2، $p3، $p4"
        }

        // 2. Domestic Iranian mobile 09xx xxx xx xx (e.g. 09123456789 or 0912-345-6789)
        s = MOBILE_REGEX.replace(s) { m ->
            val p1 = digitGroupToPersian(m.groupValues[1])
            val p2 = digitGroupToPersian(m.groupValues[2])
            val p3 = digitGroupToPersian(m.groupValues[3])
            val p4 = digitGroupToPersian(m.groupValues[4])
            "$p1، $p2، $p3، $p4"
        }

        // 3. Iranian landline 0xx xx xx xx xx (e.g. 021-88776655)
        s = LANDLINE_REGEX.replace(s) { m ->
            val code = digitGroupToPersian(m.groupValues[1])
            val b1 = digitGroupToPersian(m.groupValues[2])
            val b2 = digitGroupToPersian(m.groupValues[3])
            val b3 = digitGroupToPersian(m.groupValues[4])
            val b4 = digitGroupToPersian(m.groupValues[5])
            "$code، $b1، $b2، $b3، $b4"
        }

        // 4. 16-digit bank card numbers with dashes/spaces
        s = CARD_REGEX.replace(s) { m ->
            listOf(1, 2, 3, 4).joinToString("، ") { idx ->
                val g = m.groupValues[idx]
                "${digitGroupToPersian(g.substring(0, 2))}، ${digitGroupToPersian(g.substring(2, 4))}"
            }
        }

        // 5. Clock times (14:30)
        s = TIME_REGEX.replace(s) { m ->
            val h = m.groupValues[1].toLongOrNull() ?: return@replace m.value
            val min = m.groupValues[2].toLongOrNull() ?: return@replace m.value
            val secStr = m.groupValues[3]
            if (h > 24 || min > 59) return@replace m.value
            val hw = intToPersian(h)
            if (secStr.isNotEmpty()) {
                val sec = secStr.toLongOrNull() ?: 0L
                if (sec > 59) return@replace m.value
                "$hw و ${intToPersian(min)} دقیقه و ${intToPersian(sec)} ثانیه"
            } else if (min == 0L) {
                hw
            } else {
                "$hw و ${intToPersian(min)} دقیقه"
            }
        }

        // 6. Thousands-separated numbers (1,250,000 / ۵۰٬۰۰۰٬۰۰۰ / 2.000.000) + banking decimals
        val beforeThousands = s
        s = THOUSANDS_REGEX.replace(beforeThousands) { m ->
            val raw = m.groupValues[1].replace(",", "").replace("٬", "").replace("،", "")
            val frac = m.groupValues[2]
            val v = raw.toLongOrNull()
            var words = if (v != null && raw.length <= 12) intToPersian(v) else longCodeToPersian(raw)
            if (frac.isNotEmpty()) {
                words = "$words ممیز ${fracToPersian(frac)}"
            }
            padFaEdges(beforeThousands, m.range.first, m.range.last + 1, words)
        }
        val beforeDotThousands = s
        s = DOT_THOUSANDS_REGEX.replace(beforeDotThousands) { m ->
            val raw = m.groupValues[1].replace(".", "")
            val v = raw.toLongOrNull()
            val words = if (v != null && raw.length <= 12) intToPersian(v) else longCodeToPersian(raw)
            padFaEdges(beforeDotThousands, m.range.first, m.range.last + 1, words)
        }

        // 7. Percentages & Decimals
        s = PERCENT_REGEX.replace(s) { m ->
            val numStr = m.groupValues[1]
                .replace(",", "")
                .replace("٬", "")
                .replace("،", "")
                .replace('٫', '.')
                .replace('/', '.')
            val words = if ('.' in numStr) {
                val p = numStr.split('.', limit = 2)
                val a = p[0].toLongOrNull() ?: 0L
                val frac = fracToPersian(p[1])
                if (frac.isNotEmpty()) "${intToPersian(a)} ممیز $frac" else intToPersian(a)
            } else {
                intToPersian(numStr.toLongOrNull() ?: 0L)
            }
            "$words درصد"
        }
        val beforeDecimal = s
        s = DECIMAL_REGEX.replace(beforeDecimal) { m ->
            val a = m.groupValues[1].toLongOrNull() ?: return@replace m.value
            val bStr = m.groupValues[2]
            val words = "${intToPersian(a)} ممیز ${fracToPersian(bStr)}"
            padFaEdges(beforeDecimal, m.range.first, m.range.last + 1, words)
        }

        // 8. Remaining integers: preserve leading zeros, read >=10-digit IDs/codes clearly in groups
        val beforeInt = s
        s = INTEGER_REGEX.replace(beforeInt) { m ->
            val raw = m.value
            val words = when {
                raw.length >= 2 && raw.startsWith("0") -> {
                    if (raw.length <= 5) digitGroupToPersian(raw) else longCodeToPersian(raw)
                }
                raw.length >= 10 -> longCodeToPersian(raw)
                else -> {
                    val v = raw.toLongOrNull()
                    if (v != null) intToPersian(v) else longCodeToPersian(raw)
                }
            }
            padFaEdges(beforeInt, m.range.first, m.range.last + 1, words)
        }
        return s
    }

    data class CompiledDict(
        val regex: Regex,
        val lowerMap: Map<String, String>,
    )

    fun compileCustomDictionary(customDictionary: Map<String, String>): CompiledDict? {
        if (customDictionary.isEmpty()) return null
        val sorted = customDictionary.entries
            .filter { it.key.isNotBlank() }
            .sortedByDescending { it.key.length }
        if (sorted.isEmpty()) return null
        val lowerMap = HashMap<String, String>(sorted.size)
        val parts = ArrayList<String>(sorted.size)
        for ((src, dst) in sorted) {
            val k = src.lowercase()
            if (k !in lowerMap) lowerMap[k] = dst
            val escaped = Regex.escape(src)
            if (src.all { it.isLetterOrDigit() || it == '-' }) {
                parts.add("(?<![\\p{L}\\p{N}])$escaped(?![\\p{L}\\p{N}])")
            } else {
                parts.add(escaped)
            }
        }
        return CompiledDict(Regex(parts.joinToString("|"), RegexOption.IGNORE_CASE), lowerMap)
    }

    fun applyCompiledDictionary(text: String, compiled: CompiledDict?): String {
        if (compiled == null || text.isEmpty()) return text
        return compiled.regex.replace(text) { m ->
            compiled.lowerMap[m.value.lowercase()] ?: m.value
        }
    }

    fun applyCustomDictionary(text: String, customDictionary: Map<String, String>): String {
        return applyCompiledDictionary(text, compileCustomDictionary(customDictionary))
    }

    fun normalize(
        text: String,
        convertNumbers: Boolean = true,
        convertEnglishUi: Boolean = false,
        customDictionary: Map<String, String> = emptyMap(),
    ): String {
        if (text.isBlank()) return ""
        var s = Normalizer.normalize(text, Normalizer.Form.NFC)
        if (customDictionary.isNotEmpty()) {
            s = applyCustomDictionary(s, customDictionary)
        }
        if (convertEnglishUi) {
            s = ENGLISH_UI_REGEX.replace(s) { m ->
                BUILTIN_ENGLISH_UI[m.value.lowercase()] ?: m.value
            }
        }
        if (convertNumbers) {
            s = convertNumbersToPersian(s)
        }

        val sb = StringBuilder(s.length)
        for (ch in s) {
            if (ch in DROP_CHARS) continue
            sb.append(CHAR_MAP[ch] ?: ch)
        }
        s = sb.toString()
        s = NON_KEEP_DIACRITICS.replace(s, "")
        s = ELLIPSIS_REGEX.replace(s, "…")
        s = DASH_REGEX.replace(s, "—")
        s = MULTI_ZWNJ.replace(s, "\u200c")
        s = SPACE_ZWNJ.replace(s, " ")
        return MULTI_SPACE.replace(s, " ").trim()
    }

    fun ensureTerminalMark(text: String): String {
        val s = text.trim()
        if (s.isEmpty()) return s
        val last = s.last()
        return if (last in ".!؟?…،,;؛:") s else "$s."
    }

    fun splitSentences(
        text: String,
        maxChunkChars: Int = 65,
        firstChunkMax: Int = 45,
    ): List<String> {
        if (text == "\u200c") return listOf(text)
        val trimmedInput = text.trim()
        if (trimmedInput.isEmpty()) return emptyList()
        if (AvaKeyboardPhonemes.isSingleKeyboardChar(trimmedInput)) {
            return listOf(trimmedInput)
        }

        val cleaned = CLEAN_SPACE_REGEX.replace(text, " ").trim()
        if (cleaned.isEmpty()) return emptyList()

        val raw = SENTENCE_SPLIT_REGEX.split(cleaned)
        val out = mutableListOf<String>()
        for (part in raw) {
            val trimmed = part.trim()
            if (trimmed.isEmpty()) continue
            if (trimmed.none { it.isLetterOrDigit() }) {
                if (AvaKeyboardPhonemes.isSingleKeyboardChar(trimmed)) {
                    out.add(trimmed)
                }
                continue
            }
            val limit = if (out.isEmpty()) minOf(firstChunkMax, maxChunkChars) else maxChunkChars
            if (trimmed.length <= limit) {
                out.add(trimmed)
            } else {
                val clauses = CLAUSE_SPLIT_REGEX.split(trimmed).filter { it.isNotBlank() }
                val targets = if (clauses.size > 1) clauses else listOf(trimmed)
                for (cl in targets) {
                    val c = cl.trim()
                    if (c.none { it.isLetterOrDigit() }) continue
                    val cLimit = if (out.isEmpty()) minOf(firstChunkMax, maxChunkChars) else maxChunkChars
                    if (c.length <= cLimit) {
                        out.add(c)
                    } else {
                        splitAtWords(c, cLimit, out)
                    }
                }
            }
        }
        return out
    }

    private fun splitAtWords(text: String, maxLen: Int, out: MutableList<String>) {
        val words = text.split(' ').filter { it.isNotBlank() }
        val buf = StringBuilder()
        val softMin = maxOf(18, (maxLen * 0.55f).toInt())
        for (w in words) {
            if (w.length > maxLen) {
                if (buf.isNotEmpty()) {
                    out.add(buf.toString())
                    buf.setLength(0)
                }
                var idx = 0
                while (idx < w.length) {
                    val end = minOf(idx + maxLen, w.length)
                    out.add(w.substring(idx, end))
                    idx = end
                }
                continue
            }
            if (buf.isNotEmpty() && buf.length + 1 + w.length > maxLen) {
                out.add(buf.toString())
                buf.setLength(0)
            }
            if (buf.isNotEmpty()) buf.append(' ')
            buf.append(w)
            if (buf.length >= softMin && w in BREAK_WORDS) {
                out.add(buf.toString())
                buf.setLength(0)
            }
        }
        if (buf.isNotEmpty()) {
            out.add(buf.toString())
        }
    }
}
