"""Direct, unambiguous spoken phoneme names (Repr. 1 ASCII format for tiny-ava v2)
for single-character Persian keyboard typing and character-by-character exploration.

Exact port of PersianKeyboardPhonemes.kt from tiny-ava v2.1.0.
"""

PERSIAN_CHAR_REPR1 = {
    # 32 standard Persian letters + Alef-Madda
    "آ": "A",
    "ا": "alef",
    "ب": "be",
    "پ": "pe",
    "ت": "te",
    "ث": "se-ye se noqte",
    "ج": "jim",
    "چ": "Ce",
    "ح": "he-ye jimi",
    "خ": "xe",
    "د": "dAl",
    "ذ": "zAl",
    "ر": "re",
    "ز": "ze",
    "ژ": "Ze",
    "س": "sin",
    "ش": "Sin",
    "ص": "sAd",
    "ض": "zAd",
    "ط": "tA",
    "ظ": "zA",
    "ع": "eyn",
    "غ": "qeyn",
    "ف": "fe",
    "ق": "qAf",
    "ک": "kAf",
    "گ": "gAf",
    "ل": "lAm",
    "م": "mim",
    "ن": "nun",
    "و": "vAv",
    "ه": "he",
    "ی": "ye",
    # Arabic / Hamza variants on Persian keyboards
    "ك": "kAf-e ?arabi",
    "ي": "ye-ye ?arabi",
    "ى": "ye",
    "ئ": "ye hamze",
    "ؤ": "vAv hamze",
    "ۀ": "he hamze",
    "أ": "alef hamze",
    "إ": "alef hamze zir",
    "ٱ": "alef",
    "ء": "hamze",
    "ة": "tA-ye ta?nis",
    "ھ": "he-ye do CeSm",
    "ە": "he",
    "ۂ": "he hamze",
    "ۃ": "tA-ye ta?nis",
    "ے": "ye",
    # Persian & Arabic digits (instant keyboard number-row speech)
    "۰": "sefr",
    "٠": "sefr",
    "۱": "yek",
    "١": "yek",
    "۲": "do",
    "٢": "do",
    "۳": "se",
    "٣": "se",
    "۴": "CahAr",
    "٤": "CahAr",
    "۵": "panj",
    "٥": "panj",
    "۶": "SeS",
    "٦": "SeS",
    "۷": "haft",
    "٧": "haft",
    "۸": "haSt",
    "٨": "haSt",
    "۹": "noh",
    "٩": "noh",
    # Diacritics, ZWNJ (half-space), and Tatweel
    "\u200c": "nim fAsele",
    "\u064e": "fathe",
    "\u0650": "kasre",
    "\u064f": "zamme",
    "\u0651": "taSdid",
    "\u0652": "sAken",
    "\u064b": "tanvin-e nasb",
    "\u064c": "tanvin-e raf?",
    "\u064d": "tanvin-e jar",
    "\u0670": "alef-e maqsure",
    "\u0653": "kolAh-e A",
    "\u0640": "keSide",
    "﷼": "riyAl",
}

PERSIAN_SYMBOL_REPR1 = {
    ".": "noqte",
    "،": "virgul",
    ",": "virgul",
    "؛": "noqte virgul",
    ";": "noqte virgul",
    "؟": "alAmat-e so?Al",
    "?": "alAmat-e so?Al",
    "!": "alAmat-e ta?ajob",
    ":": "do noqte",
    "…": "se noqte",
    "«": "giyume bAz",
    "»": "giyume baste",
    '"': "giyume",
    "'": "ApAstorof",
    "(": "parAntez bAz",
    ")": "parAntez baste",
    "[": "keruSe bAz",
    "]": "keruSe baste",
    "-": "xat-e tire",
    "—": "xat-e tire",
    "_": "AnderlAyn",
    "/": "eslaS",
    "\\": "bak eslaS",
    "@": "at sAyn",
    "#": "haStag",
    "%": "darsad",
    "٪": "darsad",
    "+": "be ?alAve",
    "=": "mosAvi",
    "*": "setAre",
    "$": "dolAr",
    "&": "and",
    "{": "AkolAd bAz",
    "}": "AkolAd baste",
    "<": "kuCektar",
    ">": "bozorgtar",
    "~": "tildA",
    "^": "tavAn",
    "|": "xat-e ?amudi",
    "`": "bak tik",
    "€": "yuro",
    "£": "pond",
    "÷": "taqsim",
    "×": "zarb",
    "°": "daraje",
}

ASCII_DIGIT_FA_REPR1 = {
    "0": "sefr",
    "1": "yek",
    "2": "do",
    "3": "se",
    "4": "CahAr",
    "5": "panj",
    "6": "SeS",
    "7": "haft",
    "8": "haSt",
    "9": "noh",
}


def extract_single_char(raw: str):
    if not raw:
        return None
    if raw == "\u200c":
        return "\u200c"
    if raw == " ":
        return None
    trimmed = raw.strip()
    if len(trimmed) == 1:
        return trimmed[0]
    if len(trimmed) == 2 and trimmed[0] in ("\u25cc", "ـ") and trimmed[1] in PERSIAN_CHAR_REPR1:
        return trimmed[1]
    return None


def is_single_keyboard_char(raw: str) -> bool:
    ch = extract_single_char(raw)
    if ch is None:
        return False
    return (
        ch in PERSIAN_CHAR_REPR1
        or ch in PERSIAN_SYMBOL_REPR1
        or ch in ASCII_DIGIT_FA_REPR1
    )


def lookup_single_char_repr1(raw: str, default_lang: str = "FA"):
    ch = extract_single_char(raw)
    if ch is None:
        return None
    if ch in PERSIAN_CHAR_REPR1:
        return PERSIAN_CHAR_REPR1[ch]
    if ch in ("،", "؛", "؟", "٪", "«", "»"):
        return PERSIAN_SYMBOL_REPR1.get(ch)
    if default_lang == "FA":
        if ch in ASCII_DIGIT_FA_REPR1:
            return ASCII_DIGIT_FA_REPR1[ch]
        if ch in PERSIAN_SYMBOL_REPR1:
            return PERSIAN_SYMBOL_REPR1[ch]
    return None
