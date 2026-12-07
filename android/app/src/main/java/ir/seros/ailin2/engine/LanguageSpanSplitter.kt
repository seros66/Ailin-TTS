package ir.seros.ailin2.engine

/**
 * Splits mixed Persian + English text into clean monolingual spans
 * while preserving punctuation safely inside each span.
 */
object LanguageSpanSplitter {

    enum class Lang { FA, EN }
    data class Span(val lang: Lang, val text: String)

    private val MULTI_SPACE = Regex("\\s+")

    private fun isPersianLetter(ch: Char): Boolean =
        ch in '\u0600'..'\u06FF' || ch in '\u0750'..'\u077F' || ch in '\uFB50'..'\uFDFF' || ch in '\uFE70'..'\uFEFF'

    private fun isLatinLetter(ch: Char): Boolean = ch in 'A'..'Z' || ch in 'a'..'z'

    fun stripEmojisAndNoise(text: String): String {
        val sb = StringBuilder(text.length)
        var i = 0
        while (i < text.length) {
            val cp = text.codePointAt(i)
            val step = Character.charCount(cp)
            val keep = when {
                cp in 0x0020..0x007E -> true
                cp in 0x0600..0x06FF -> true
                cp == 0x200C -> true
                cp == 0x2014 || cp == 0x2013 || cp == 0x2026 || cp == 0x00AB || cp == 0x00BB -> true
                cp == 0x2018 || cp == 0x2019 || cp == 0x201C || cp == 0x201D -> true
                cp == '\n'.code || cp == '\r'.code || cp == '\t'.code -> true
                else -> false
            }
            if (keep) {
                sb.appendCodePoint(cp)
            } else {
                sb.append(' ')
            }
            i += step
        }
        return MULTI_SPACE.replace(sb.toString(), " ").trim()
    }

    fun split(
        rawText: String,
        defaultLang: Lang = Lang.FA,
        alreadyCleaned: Boolean = false,
    ): List<Span> {
        val cleaned = if (alreadyCleaned) rawText else stripEmojisAndNoise(rawText)
        if (cleaned.isBlank()) return emptyList()

        val hasFa = cleaned.any { isPersianLetter(it) }
        val hasEn = cleaned.any { isLatinLetter(it) }
        if (hasFa && !hasEn) return listOf(Span(Lang.FA, cleaned))
        if (hasEn && !hasFa) return listOf(Span(Lang.EN, cleaned))
        if (!hasFa && !hasEn) return listOf(Span(defaultLang, cleaned))

        val tokens = cleaned.split(' ').filter { it.isNotBlank() }
        val out = mutableListOf<Span>()
        var curLang: Lang? = null
        val buf = StringBuilder()

        fun flush() {
            val s = buf.toString().trim()
            if (s.isNotEmpty() && curLang != null) {
                out.add(Span(curLang!!, s))
            }
            buf.setLength(0)
        }

        for (tok in tokens) {
            val tokFa = tok.any { isPersianLetter(it) }
            val tokEn = tok.any { isLatinLetter(it) }
            if (tokFa && tokEn) {
                // Mixed token without spaces (e.g. "برنامهAndroid" or "iOSو") -> split at script boundary
                var subLang: Lang? = null
                val subBuf = StringBuilder()
                for (ch in tok) {
                    val chLang = when {
                        isPersianLetter(ch) -> Lang.FA
                        isLatinLetter(ch) -> Lang.EN
                        else -> subLang ?: curLang ?: defaultLang
                    }
                    if (subLang != null && chLang != subLang) {
                        if (curLang != null && curLang != subLang) flush()
                        curLang = subLang
                        if (buf.isNotEmpty()) buf.append(' ')
                        buf.append(subBuf)
                        subBuf.setLength(0)
                    }
                    subLang = chLang
                    subBuf.append(ch)
                }
                if (subBuf.isNotEmpty() && subLang != null) {
                    if (curLang != null && curLang != subLang) flush()
                    curLang = subLang
                    if (buf.isNotEmpty()) buf.append(' ')
                    buf.append(subBuf)
                }
                continue
            }

            val tokLang = when {
                tokFa -> Lang.FA
                tokEn -> Lang.EN
                else -> curLang ?: defaultLang
            }
            if (curLang != null && tokLang != curLang) {
                flush()
            }
            curLang = tokLang
            if (buf.isNotEmpty()) buf.append(' ')
            buf.append(tok)
        }
        flush()
        return out
    }
}
