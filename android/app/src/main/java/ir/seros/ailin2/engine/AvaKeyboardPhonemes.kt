package ir.seros.ailin2.engine

/**
 * Direct, unambiguous spoken phoneme names (Repr. 1 ASCII format for Parisa) for single-character
 * Persian keyboard typing, punctuation fallback, and TalkBack character exploration.
 */
object AvaKeyboardPhonemes {

    private val PERSIAN_CHAR_REPR1: Map<Char, String> = mapOf(
        'آ' to "A",
        'ا' to "alef",
        'ب' to "be",
        'پ' to "pe",
        'ت' to "te",
        'ث' to "se-ye se noqte",
        'ج' to "jim",
        'چ' to "Ce",
        'ح' to "he-ye jimi",
        'خ' to "xe",
        'د' to "dAl",
        'ذ' to "zAl",
        'ر' to "re",
        'ز' to "ze",
        'ژ' to "Ze",
        'س' to "sin",
        'ش' to "Sin",
        'ص' to "sAd",
        'ض' to "zAd",
        'ط' to "tA",
        'ظ' to "zA",
        'ع' to "eyn",
        'غ' to "qeyn",
        'ف' to "fe",
        'ق' to "qAf",
        'ک' to "kAf",
        'گ' to "gAf",
        'ل' to "lAm",
        'م' to "mim",
        'ن' to "nun",
        'و' to "vAv",
        'ه' to "he",
        'ی' to "ye",

        'ك' to "kAf-e ?arabi",
        'ي' to "ye-ye ?arabi",
        'ى' to "ye",
        'ئ' to "ye hamze",
        'ؤ' to "vAv hamze",
        'ۀ' to "he hamze",
        'أ' to "alef hamze",
        'إ' to "alef hamze zir",
        'ٱ' to "alef",
        'ء' to "hamze",
        'ة' to "tA-ye ta?nis",
        'ھ' to "he-ye do CeSm",
        'ە' to "he",
        'ۂ' to "he hamze",
        'ۃ' to "tA-ye ta?nis",
        'ے' to "ye",

        '۰' to "sefr", '٠' to "sefr",
        '۱' to "yek", '١' to "yek",
        '۲' to "do", '٢' to "do",
        '۳' to "se", '٣' to "se",
        '۴' to "CahAr", '٤' to "CahAr",
        '۵' to "panj", '٥' to "panj",
        '۶' to "SeS", '٦' to "SeS",
        '۷' to "haft", '٧' to "haft",
        '۸' to "haSt", '٨' to "haSt",
        '۹' to "nOh", '٩' to "nOh",

        '\u200c' to "nim fAsele",
        '\u064e' to "fathe",
        '\u0650' to "kasre",
        '\u064f' to "zamme",
        '\u0651' to "taSdid",
        '\u0652' to "sAken",
        '\u064b' to "tanvin-e nasb",
        '\u064c' to "tanvin-e raf?",
        '\u064d' to "tanvin-e jar",
        '\u0670' to "alef-e maqsure",
        '\u0653' to "kolAh-e A",
        '\u0640' to "keSide",
        '﷼' to "riyAl",
    )

    private val PERSIAN_SYMBOL_REPR1: Map<Char, String> = mapOf(
        '.' to "noqte",
        '،' to "virgul",
        ',' to "virgul",
        '؛' to "noqte virgul",
        ';' to "noqte virgul",
        '؟' to "alAmat-e so?Al",
        '?' to "alAmat-e so?Al",
        '!' to "alAmat-e ta?ajob",
        ':' to "do noqte",
        '…' to "se noqte",
        '«' to "giyume bAz",
        '»' to "giyume baste",
        '"' to "giyume",
        '\'' to "ApAstorof",
        '(' to "parAntez bAz",
        ')' to "parAntez baste",
        '[' to "keruSe bAz",
        ']' to "keruSe baste",
        '-' to "xat-e tire",
        '—' to "xat-e tire",
        '_' to "AnderlAyn",
        '/' to "eslaS",
        '\\' to "bak eslaS",
        '@' to "at sAyn",
        '#' to "haStag",
        '%' to "darsad",
        '٪' to "darsad",
        '+' to "be ?alAve",
        '=' to "mosAvi",
        '*' to "setAre",
        '$' to "dolAr",
        '&' to "and",
        '{' to "AkolAd bAz",
        '}' to "AkolAd baste",
        '<' to "kuCektar",
        '>' to "bozorgtar",
        '~' to "tildA",
        '^' to "tavAn",
        '|' to "xat-e ?amudi",
        '`' to "bak tik",
        '€' to "yuro",
        '£' to "pond",
        '÷' to "taqsim",
        '×' to "zarb",
        '−' to "manfi",
        '±' to "mosbat va manfi",
        '°' to "daraje",
    )

    private val ASCII_DIGIT_FA_REPR1: Map<Char, String> = mapOf(
        '0' to "sefr",
        '1' to "yek",
        '2' to "do",
        '3' to "se",
        '4' to "CahAr",
        '5' to "panj",
        '6' to "SeS",
        '7' to "haft",
        '8' to "haSt",
        '9' to "nOh",
    )

    fun isSingleKeyboardChar(raw: String): Boolean {
        val ch = extractSingleChar(raw) ?: return false
        return ch in PERSIAN_CHAR_REPR1 || ch in PERSIAN_SYMBOL_REPR1 || ch in ASCII_DIGIT_FA_REPR1
    }

    fun lookupSingleCharRepr1(
        raw: String,
        defaultLang: LanguageSpanSplitter.Lang = LanguageSpanSplitter.Lang.FA,
    ): String? {
        val ch = extractSingleChar(raw) ?: return null
        PERSIAN_CHAR_REPR1[ch]?.let { return it }
        if (ch == '،' || ch == '؛' || ch == '؟' || ch == '٪' || ch == '«' || ch == '»') {
            return PERSIAN_SYMBOL_REPR1[ch]
        }
        if (defaultLang == LanguageSpanSplitter.Lang.FA) {
            ASCII_DIGIT_FA_REPR1[ch]?.let { return it }
            PERSIAN_SYMBOL_REPR1[ch]?.let { return it }
        }
        return null
    }

    private fun extractSingleChar(raw: String): Char? {
        if (raw.isEmpty()) return null
        if (raw == "\u200c") return '\u200c'
        if (raw == " ") return null
        val trimmed = raw.trim()
        if (trimmed.length == 1) return trimmed[0]
        if (trimmed.length == 2 && (trimmed[0] == '\u25cc' || trimmed[0] == 'ـ') && trimmed[1] in PERSIAN_CHAR_REPR1) {
            return trimmed[1]
        }
        return null
    }
}
