"""Persian text normalizer tailored for NVDA & tiny-ava v2.1.0.

Exact port of PersianTextNormalizer.kt, including NFC normalization, Arabic->Persian folding,
diacritic preservation (َ ِ ُ ّ), clock times, percentages, decimals, integer-to-words,
sentence/clause splitting for low-latency streaming.
"""

import re
import unicodedata

from . import persian_keyboard

CHAR_MAP = {
    "\u064a": "\u06cc",  # ي -> ی
    "\u0649": "\u06cc",  # ى -> ی
    "\u0643": "\u06a9",  # ك -> ک
    "\u0629": "\u0647",  # ة -> ه
    "\u06c0": "\u0647",  # ۀ -> ه
    "\u0623": "\u0627",  # أ -> ا
    "\u0625": "\u0627",  # إ -> ا
    "\u0671": "\u0627",  # ٱ -> ا
    "\u00a0": " ",
    ",": "،",
    "?": "؟",
    ";": "؛",
    "–": "—",
    "―": "—",
    '"': "«",
}

DROP_CHARS = {"\u0640", "\u200b", "\u200d", "\ufeff"}
NON_KEEP_DIACRITICS = re.compile(r"[\u064b-\u064d\u0652-\u065f\u0670]")
MULTI_ZWNJ = re.compile(r"\u200c+")
SPACE_ZWNJ = re.compile(r"\s+\u200c|\u200c\s+")
MULTI_SPACE = re.compile(r"\s+")

TIME_REGEX = re.compile(r"\b(\d{1,2}):(\d{2})\b")
PERCENT_REGEX = re.compile(r"(?<![A-Za-z0-9_])(\d+(?:[,٬،]\d{3})*(?:[./٫]\d+)?)\s*[%٪]")
THOUSANDS_REGEX = re.compile(r"(?<![A-Za-z0-9_])(\d{1,3}(?:[,٬،]\d{3})+)(?:[.٫](\d+))?(?![A-Za-z0-9_])")
DOT_THOUSANDS_REGEX = re.compile(r"(?<![A-Za-z0-9_])(\d{1,3}(?:\.\d{3}){2,})(?![A-Za-z0-9_])")
DECIMAL_REGEX = re.compile(r"(?<![A-Za-z0-9_])(\d+)[.٫](\d+)(?![A-Za-z0-9_])")
INTEGER_REGEX = re.compile(r"(?<![A-Za-z0-9_])\d+(?![A-Za-z0-9_])")

BUILTIN_ENGLISH_UI = {
    "wi-fi": "وای‌فای",
    "wifi": "وای‌فای",
    "bluetooth": "بلوتوث",
    "whatsapp": "واتساپ",
    "telegram": "تلگرام",
    "instagram": "اینستاگرام",
    "youtube": "یوتیوب",
    "chrome": "کروم",
    "google": "گوگل",
    "android": "اندروید",
    "talkback": "تاک‌بک",
    "nvda": "اِن‌وی‌دی‌اِی",
    "settings": "تنظیمات",
    "battery": "باتری",
    "camera": "دوربین",
    "gallery": "گالری",
    "gmail": "جیمیل",
    "maps": "مپ",
    "gps": "جی‌پی‌اس",
    "vpn": "وی‌پی‌ان",
    "sms": "اس‌ام‌اس",
    "sim": "سیم‌کارت",
    "usb": "یو‌اس‌بی",
    "pdf": "پی‌دی‌اف",
    "wav": "ویو",
    "mp3": "ام‌پی‌تری",
    "ai": "اِی‌آی",
    "ok": "اوکی",
    "cancel": "لغو",
    "back": "بازگشت",
    "home": "خانه",
    "menu": "منو",
    "search": "جستجو",
    "share": "اشتراک‌گذاری",
    "copy": "کپی",
    "paste": "چسباندن",
    "play": "پخش",
    "pause": "توقف",
    "stop": "توقف",
    "next": "بعدی",
    "previous": "قبلی",
    "volume": "صدا",
    "mute": "بی‌صدا",
    "notification": "اعلان",
    "notifications": "اعلان‌ها",
    "download": "دانلود",
    "upload": "آپلود",
    "online": "آنلاین",
    "offline": "آفلاین",
    "button": "دکمه",
    "switch": "کلید",
    "checked": "انتخاب شده",
    "unchecked": "انتخاب نشده",
    "on": "روشن",
    "off": "خاموش",
    "tiny-ava": "تاینی آوا",
    "oncillaai": "آنسیلا اِی‌آی",
}

ONES = ["", "یک", "دو", "سه", "چهار", "پنج", "شش", "هفت", "هشت", "نه"]
TEENS = ["ده", "یازده", "دوازده", "سیزده", "چهارده", "پانزده", "شانزده", "هفده", "هجده", "نوزده"]
TENS = ["", "ده", "بیست", "سی", "چهل", "پنجاه", "شصت", "هفتاد", "هشتاد", "نود"]
HUNDREDS = ["", "صد", "دویست", "سیصد", "چهارصد", "پانصد", "ششصد", "هفتصد", "هشتصد", "نهصد"]

_SENTENCE_SPLIT_RE = re.compile(r"(?:(?<=[.!؟?…][\"')\]»])|(?<=[.!؟?…]))\s+")
_CLAUSE_SPLIT_RE = re.compile(r"(?<=[،,؛;:—])\s+")
_ENGLISH_UI_RE = re.compile(r"\b[A-Za-z][A-Za-z0-9\-]*\b")
_ELLIPSIS_RE = re.compile(r"\.{3,}")
_DASH_RE = re.compile(r"-{2,}|\s-\s")

_DIGIT_TRANS = str.maketrans(
    "۰۱۲۳۴۵۶۷۸۹٠١٢٣٤٥٦٧٨٩",
    "01234567890123456789",
)
_CHAR_TRANS = str.maketrans({**CHAR_MAP, **{ch: None for ch in DROP_CHARS}})

# Safe syntactic break words for splitting very long unpunctuated Persian clauses
_BREAK_WORDS = frozenset({"و", "که", "اما", "ولی", "یا", "چون", "تا", "اگر", "است", "بود", "شد", "باشد"})


def to_ascii_digits(text: str) -> str:
    return text.translate(_DIGIT_TRANS)


def _three_digits_to_persian(num: int) -> str:
    h = num // 100
    r = num % 100
    parts = []
    if h > 0:
        parts.append(HUNDREDS[h])
    if 10 <= r <= 19:
        parts.append(TEENS[r - 10])
    else:
        t = r // 10
        o = r % 10
        if t > 0:
            parts.append(TENS[t])
        if o > 0:
            parts.append(ONES[o])
    return " و ".join(parts)


def int_to_persian(n: int) -> str:
    if n == 0:
        return "صفر"
    if n < 0:
        return "منفی " + int_to_persian(-n)
    if n >= 1_000_000_000_000:
        return " ".join(ONES[int(c)] or "صفر" for c in str(n))
    scales = ["", "هزار", "میلیون", "میلیارد"]
    parts = []
    rem = n
    scale_idx = 0
    while rem > 0:
        chunk = rem % 1000
        if chunk > 0:
            words = _three_digits_to_persian(chunk)
            label = scales[scale_idx]
            if not label:
                parts.append(words)
            elif chunk == 1 and scale_idx == 1:
                parts.append("هزار")
            else:
                parts.append(f"{words} {label}")
        rem //= 1000
        scale_idx += 1
    return " و ".join(reversed(parts))


def _frac_to_persian(frac_str: str) -> str:
    if not frac_str:
        return "صفر"
    zeros = len(frac_str) - len(frac_str.lstrip("0"))
    if zeros == len(frac_str):
        return " ".join(["صفر"] * zeros)
    prefix = (" ".join(["صفر"] * zeros) + " ") if zeros > 0 else ""
    return prefix + int_to_persian(int(frac_str[zeros:]))


def _pad_fa_edges(s: str, match_start: int, match_end: int, words: str) -> str:
    if match_start > 0 and ("\u0600" <= s[match_start - 1] <= "\u06FF"):
        words = " " + words
    if match_end < len(s) and ("\u0600" <= s[match_end] <= "\u06FF"):
        words = words + " "
    return words


def convert_numbers_to_persian(text: str) -> str:
    s = to_ascii_digits(text)

    def _time_sub(m):
        h = int(m.group(1))
        mn = int(m.group(2))
        if h > 24 or mn > 59:
            return m.group(0)
        hw = int_to_persian(h)
        return hw if mn == 0 else f"{hw} و {int_to_persian(mn)} دقیقه"

    s = TIME_REGEX.sub(_time_sub, s)

    def _percent_sub(m):
        num_str = m.group(1).replace(",", "").replace("٬", "").replace("،", "").replace("٫", ".").replace("/", ".")
        if "." in num_str:
            p = num_str.split(".", 1)
            a = int(p[0]) if p[0].isdigit() else 0
            words = f"{int_to_persian(a)} ممیز {_frac_to_persian(p[1])}" if p[1].isdigit() else int_to_persian(a)
        else:
            words = int_to_persian(int(num_str) if num_str.isdigit() else 0)
        return f"{words} درصد"

    s = PERCENT_REGEX.sub(_percent_sub, s)

    def _thousands_sub(m):
        raw = m.group(1).replace(",", "").replace("٬", "").replace("،", "")
        frac = m.group(2)
        words = int_to_persian(int(raw))
        if frac:
            words = f"{words} ممیز {_frac_to_persian(frac)}"
        return _pad_fa_edges(s, m.start(), m.end(), words)

    s = THOUSANDS_REGEX.sub(_thousands_sub, s)

    def _dot_thousands_sub(m):
        raw = m.group(1).replace(".", "")
        return _pad_fa_edges(s, m.start(), m.end(), int_to_persian(int(raw)))

    s = DOT_THOUSANDS_REGEX.sub(_dot_thousands_sub, s)

    def _decimal_sub(m):
        words = f"{int_to_persian(int(m.group(1)))} ممیز {_frac_to_persian(m.group(2))}"
        return _pad_fa_edges(s, m.start(), m.end(), words)

    s = DECIMAL_REGEX.sub(_decimal_sub, s)

    def _int_sub(m):
        raw = m.group(0)
        if len(raw) <= 12:
            words = int_to_persian(int(raw))
        else:
            words = " ".join(ONES[int(c)] or "صفر" for c in raw)
        return _pad_fa_edges(s, m.start(), m.end(), words)

    return INTEGER_REGEX.sub(_int_sub, s)


def compile_custom_dictionary(custom_dict):
    """Pre-compile [(source, replacement), ...] into a single O(N) regex + lookup map."""
    if not custom_dict:
        return None
    sorted_entries = sorted(
        ((s, d) for s, d in custom_dict if s and s.strip()),
        key=lambda kv: len(kv[0]),
        reverse=True,
    )
    if not sorted_entries:
        return None
    mapping = {}
    parts = []
    for src, dst in sorted_entries:
        key = src.lower()
        if key not in mapping:
            mapping[key] = dst
        esc = re.escape(src)
        if all(c.isalnum() or c == "-" for c in src):
            parts.append(rf"(?<!\w){esc}(?!\w)")
        else:
            parts.append(esc)
    pattern = re.compile("|".join(parts), re.IGNORECASE | re.UNICODE)
    return (pattern, mapping)


def apply_custom_dictionary(text: str, custom_dict) -> str:
    """Apply user custom pronunciation dictionary (pre-compiled tuple or entry list)."""
    if not custom_dict:
        return text
    if isinstance(custom_dict, tuple) and len(custom_dict) == 2:
        pattern, mapping = custom_dict
        return pattern.sub(lambda m: mapping.get(m.group(0).lower(), m.group(0)), text)
    compiled = compile_custom_dictionary(custom_dict)
    if not compiled:
        return text
    pattern, mapping = compiled
    return pattern.sub(lambda m: mapping.get(m.group(0).lower(), m.group(0)), text)


def normalize(
    text: str,
    convert_numbers: bool = True,
    convert_english_ui: bool = False,
    custom_dict=None,
) -> str:
    if not text or not text.strip():
        return ""
    s = unicodedata.normalize("NFC", text)
    if custom_dict:
        s = apply_custom_dictionary(s, custom_dict)
    if convert_english_ui:
        s = _ENGLISH_UI_RE.sub(
            lambda m: BUILTIN_ENGLISH_UI.get(m.group(0).lower(), m.group(0)),
            s,
        )
    if convert_numbers:
        s = convert_numbers_to_persian(s)

    s = s.translate(_CHAR_TRANS)
    s = NON_KEEP_DIACRITICS.sub("", s)
    s = _ELLIPSIS_RE.sub("…", s)
    s = _DASH_RE.sub("—", s)
    s = MULTI_ZWNJ.sub("\u200c", s)
    s = SPACE_ZWNJ.sub(" ", s)
    return MULTI_SPACE.sub(" ", s).strip()


def ensure_terminal_mark(text: str) -> str:
    s = text.strip()
    if not s:
        return s
    return s if s[-1] in ".!؟?…،,;؛:" else s + "."


def _split_long_clause(clause: str, limit: int) -> list:
    """Split an unpunctuated long clause into <= ~limit char chunks at natural word boundaries."""
    if len(clause) <= limit:
        return [clause]
    words = clause.split(" ")
    out = []
    buf = []
    cur_len = 0
    soft_min = max(18, int(limit * 0.55))

    for w in words:
        if not w:
            continue
        add_len = len(w) + (1 if buf else 0)
        if buf and cur_len + add_len > limit:
            out.append(" ".join(buf))
            buf = [w]
            cur_len = len(w)
        else:
            buf.append(w)
            cur_len += add_len
            if cur_len >= soft_min and w in _BREAK_WORDS:
                out.append(" ".join(buf))
                buf = []
                cur_len = 0
    if buf:
        out.append(" ".join(buf))
    return out


def split_sentences(text: str, max_chunk_chars: int = 65, first_chunk_max: int = 45):
    """Split text into fast low-latency chunks for streaming neural TTS + ByT5 G2P."""
    if text == "\u200c":
        return [text]
    trimmed_in = text.strip()
    if not trimmed_in:
        return []
    if persian_keyboard.is_single_keyboard_char(trimmed_in):
        return [trimmed_in]
    cleaned = MULTI_SPACE.sub(" ", text.replace("\ufeff", " ")).strip()
    if not cleaned:
        return []

    raw = _SENTENCE_SPLIT_RE.split(cleaned)
    out = []
    for part in raw:
        trimmed = part.strip()
        if not any(c.isalnum() for c in trimmed):
            continue
        limit = first_chunk_max if not out else max_chunk_chars
        if len(trimmed) <= limit:
            out.append(trimmed)
        else:
            clauses = [c.strip() for c in _CLAUSE_SPLIT_RE.split(trimmed) if c.strip()]
            targets = clauses if len(clauses) > 1 else [trimmed]
            for cl in targets:
                cl_limit = first_chunk_max if not out else max_chunk_chars
                if len(cl) <= cl_limit:
                    out.append(cl)
                else:
                    out.extend(_split_long_clause(cl, cl_limit))
    return out
