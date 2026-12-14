"""Persian text normalizer for Ailin (آیلین) on Windows (NVDA & SAPI5).

Synced with AvaTextNormalizer.kt:
- Strips BiDi directional markers before number/sign matching
- Handles positive/negative financial signs (+, -, −, ±, ٪-2.5, 2.5%-, +$150, -$50.25)
- Handles Iranian mobile (+98 / 0098 / 09xx), landline (0xx), 16-digit bank card, clock times,
  thousands-separated & decimal banking numbers, leading-zero groups, email/domain formatting,
  diacritics (َ ِ ُ ّ), Arabic->Persian folding, and <= 65 char sentence/clause splitting.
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
    "\u2019": "'",
    "\u02bc": "'",
}

DROP_CHARS = {"\u0640", "\u061c", "\u200b", "\u200d", "\u200e", "\u200f", "\ufeff"}
BIDI_CONTROL_REGEX = re.compile(r"[\u061C\u200E\u200F\u202A-\u202E\u2066-\u2069]")
NON_KEEP_DIACRITICS = re.compile(r"[\u0653-\u065f\u0670]")
MULTI_ZWNJ = re.compile(r"\u200c+")
SPACE_ZWNJ = re.compile(r"\s+\u200c|\u200c\s+")
MULTI_SPACE = re.compile(r"\s+")
_CLEAN_SPACE_RE = re.compile(r"[\s\ufeff]+")

_SIGN = r"[+\-\u2212\u2013]"
_AFTER_BOUNDARY = rf"(?:(?<=^)|(?<=[:=(\[{{«،؛])|(?<=[:=(\[{{«،؛]\s))({_SIGN})\s+"
_SIGNED_GENERAL = rf"(?:(?<![0-9A-Za-z_+\-\u2212\u2013])({_SIGN})|{_AFTER_BOUNDARY}|(\u2212)\s+)?"
_SIGNED_PCT = rf"(?:(?<![0-9_+\-\u2212\u2013])({_SIGN})|{_AFTER_BOUNDARY}|(\u2212)\s+)?"
_SIGNED_USD = rf"(?:(?<![0-9A-Za-z_+\-\u2212\u2013])({_SIGN})|{_AFTER_BOUNDARY}|(\u2212)\s+)\$(\d+(?:,\d{{3}})*(?:\.\d+)?)"

TIME_REGEX = re.compile(r"\b(\d{1,2}):(\d{2})(?::(\d{2}))?\b")
INTL_MOBILE_REGEX = re.compile(r"(?:\+|00)98[\s\-]*(9\d{2})[\s\-]*(\d{3})[\s\-]*(\d{2})[\s\-]*(\d{2})(?!\d)")
MOBILE_REGEX = re.compile(r"(?<!\d)(09\d{2})[\s\-]*(\d{3})[\s\-]*(\d{2})[\s\-]*(\d{2})(?!\d)")
LANDLINE_REGEX = re.compile(r"(?<!\d)(0[1-8]\d)[\s\-]*(\d{2})[\s\-]*(\d{2})[\s\-]*(\d{2})[\s\-]*(\d{2})(?!\d)")
CARD_REGEX = re.compile(r"(?<!\d)(\d{4})[\s\-]+(\d{4})[\s\-]+(\d{4})[\s\-]+(\d{4})(?!\d)")

PLUS_MINUS_PERCENT_REGEX = re.compile(r"±\s*(\d+(?:[,٬،]\d{3})*(?:[./٫]\d+)?)\s*[%٪]")
PLUS_MINUS_NUMBER_REGEX = re.compile(r"±\s*(\d+(?:[,٬،]\d{3})*(?:[./٫]\d+)?)")
PRE_PERCENT_SIGNED_REGEX = re.compile(
    rf"([%٪])\s*({_SIGN})\s*(\d+(?:[,٬،]\d{{3}})*(?:[./٫]\d+)?)(?!\s*[%٪]|\d)"
)
PERCENT_REGEX = re.compile(
    rf"(?<![0-9_]){_SIGNED_PCT}(\d+(?:[,٬،]\d{{3}})*(?:[./٫]\d+)?)\s*[%٪]({_SIGN})?(?![\dA-Za-z])"
)
SIGNED_USD_REGEX = re.compile(_SIGNED_USD)
THOUSANDS_REGEX = re.compile(
    rf"(?<![0-9A-Za-z_]){_SIGNED_GENERAL}(\d{{1,3}}(?:[,٬،]\d{{3}})+)(?:[.٫](\d+))?(?![A-Za-z0-9_])"
)
DOT_THOUSANDS_REGEX = re.compile(
    rf"(?<![0-9A-Za-z_]){_SIGNED_GENERAL}(\d{{1,3}}(?:\.\d{{3}}){{2,}})(?![A-Za-z0-9_])"
)
DECIMAL_REGEX = re.compile(
    rf"(?<![0-9A-Za-z_]){_SIGNED_GENERAL}(\d+)[.٫](\d+)(?![A-Za-z0-9_])"
)
INTEGER_REGEX = re.compile(
    rf"(?<![0-9A-Za-z_]){_SIGNED_GENERAL}(\d+)(?![A-Za-z0-9_])"
)

EMAIL_AT_REGEX = re.compile(r"(?<=[A-Za-z0-9])@(?=[A-Za-z0-9])")
DOMAIN_DOT_REGEX = re.compile(
    r"(?<=[A-Za-z0-9])\.(?=(?:com|org|net|edu|gov|mil|info|biz|io|ai|dev|app|me|tv|cc|co|ir|uk|de|fr|ru|jp|cn|in|apk|aab|exe|msi|dmg|iso|img|zip|rar|7z|tar|gz|pdf|txt|csv|tsv|doc|docx|xls|xlsx|ppt|pptx|json|xml|html|htm|css|js|ts|py|kt|java|cpp|png|jpg|jpeg|gif|webp|heic|svg|mp3|mp4|wav|ogg|mkv|flac|aac)\b)",
    re.IGNORECASE,
)
UNDERSCORE_JOINED_REGEX = re.compile(r"(?<=[A-Za-z0-9\u0600-\u06FF])_(?=[A-Za-z0-9\u0600-\u06FF])")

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
    "windows": "ویندوز",
    "narrator": "نریتور",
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
    "ailin": "آیلین",
    "xiaomi": "شیائومی",
    "redmi": "ردمی",
    "poco": "پوکو",
    "huawei": "هوآوی",
    "samsung": "سامسونگ",
    "iphone": "آیفون",
    "ipad": "آیپد",
    "ios": "آی‌اُ‌اِس",
    "hotspot": "هات‌اسپات",
    "chatgpt": "چت‌جی‌پی‌تی",
    "gemini": "جمینی",
    "claude": "کلود",
    "deepseek": "دیپ‌سیک",
    "soroush": "سروش",
    "eitaa": "ایتا",
    "rubika": "روبیکا",
    "bale": "بله",
    "shad": "شاد",
    "aparat": "آپارات",
    "digikala": "دیجی‌کالا",
    "divar": "دیوار",
    "torob": "ترب",
    "snapp": "اسنپ",
    "tapsi": "تپسی",
    "tiny-ava": "تاینی آوا",
    "oncillaai": "آنسیلا اِی‌آی",
}

ONES = ["صفر", "یک", "دو", "سه", "چهار", "پنج", "شش", "هفت", "هشت", "نُه"]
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
        return " ".join(ONES[int(c)] for c in str(n))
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


def _digit_group_to_persian(group: str) -> str:
    if not group:
        return ""
    zeros = len(group) - len(group.lstrip("0"))
    if zeros == len(group):
        return " ".join(["صفر"] * zeros)
    prefix = (" ".join(["صفر"] * zeros) + " ") if zeros > 0 else ""
    return prefix + int_to_persian(int(group[zeros:]))


def _long_code_to_persian(digits: str) -> str:
    if len(digits) == 16:
        return "، ".join(_digit_group_to_persian(digits[i : i + 2]) for i in range(0, 16, 2))
    out = []
    i = 0
    n = len(digits)
    while i < n:
        rem = n - i
        take = 3 if (rem == 3 or (rem >= 5 and rem % 2 == 1 and i == 0)) else min(2, rem)
        out.append(_digit_group_to_persian(digits[i : i + take]))
        i += take
    return "، ".join(out)


def _frac_to_persian(frac_str: str) -> str:
    if not frac_str:
        return ""
    zeros = len(frac_str) - len(frac_str.lstrip("0"))
    if zeros == len(frac_str):
        return " ".join(["صفر"] * zeros)
    prefix = (" ".join(["صفر"] * zeros) + " ") if zeros > 0 else ""
    rest_s = frac_str[zeros:]
    if rest_s.isdigit():
        return prefix + int_to_persian(int(rest_s))
    return _digit_group_to_persian(frac_str)


def _sign_to_persian(sign: str) -> str:
    if sign == "+":
        return "مثبت "
    if sign in ("-", "\u2212", "\u2013"):
        return "منفی "
    return ""


def _extract_sign(m, *indices: int) -> str:
    for idx in indices:
        v = m.group(idx)
        if v:
            return _sign_to_persian(v)
    return ""


def _number_expr_to_persian(num_raw: str) -> str:
    clean = num_raw.replace(",", "").replace("٬", "").replace("،", "").replace("٫", ".").replace("/", ".")
    if "." in clean:
        p0, p1 = clean.split(".", 1)
        a = int(p0) if p0.isdigit() else 0
        frac = _frac_to_persian(p1)
        return f"{int_to_persian(a)} ممیز {frac}" if frac else int_to_persian(a)
    if clean.isdigit():
        return int_to_persian(int(clean)) if len(clean) <= 12 else _long_code_to_persian(clean)
    return clean


def _pad_fa_edges(s: str, match_start: int, match_end: int, words: str) -> str:
    if match_start > 0 and s[match_start - 1].isalpha():
        words = " " + words
    if match_end < len(s) and s[match_end].isalpha():
        words = words + " "
    return words


def convert_numbers_to_persian(text: str) -> str:
    s = to_ascii_digits(BIDI_CONTROL_REGEX.sub("", text))

    # 1. +98 / 0098 international mobile
    s = INTL_MOBILE_REGEX.sub(
        lambda m: (
            f"{'مثبت نود و هشت' if m.group(0).startswith('+') else 'صفر صفر نود و هشت'}، "
            f"{_digit_group_to_persian(m.group(1))}، {_digit_group_to_persian(m.group(2))}، "
            f"{_digit_group_to_persian(m.group(3))}، {_digit_group_to_persian(m.group(4))}"
        ),
        s,
    )

    # 2. Domestic Iranian mobile 09xx
    s = MOBILE_REGEX.sub(
        lambda m: "، ".join(_digit_group_to_persian(m.group(i)) for i in (1, 2, 3, 4)),
        s,
    )

    # 3. Iranian landline 0xx
    s = LANDLINE_REGEX.sub(
        lambda m: "، ".join(_digit_group_to_persian(m.group(i)) for i in (1, 2, 3, 4, 5)),
        s,
    )

    # 4. 16-digit bank card numbers
    s = CARD_REGEX.sub(
        lambda m: "، ".join(
            f"{_digit_group_to_persian(m.group(i)[:2])}، {_digit_group_to_persian(m.group(i)[2:4])}"
            for i in (1, 2, 3, 4)
        ),
        s,
    )

    # 5. Clock times
    def _time_sub(m):
        h = int(m.group(1))
        mn = int(m.group(2))
        sec_s = m.group(3)
        if h > 24 or mn > 59:
            return m.group(0)
        hw = int_to_persian(h)
        if sec_s:
            sec = int(sec_s)
            if sec > 59:
                return m.group(0)
            return f"{hw} و {int_to_persian(mn)} دقیقه و {int_to_persian(sec)} ثانیه"
        return hw if mn == 0 else f"{hw} و {int_to_persian(mn)} دقیقه"

    s = TIME_REGEX.sub(_time_sub, s)

    # 5.5 ±, RTL percentages, and signed percentages / USD currency
    before = s
    s = PLUS_MINUS_PERCENT_REGEX.sub(
        lambda m: _pad_fa_edges(before, m.start(), m.end(), f"مثبت و منفی {_number_expr_to_persian(m.group(1))} درصد"),
        before,
    )
    before = s
    s = PLUS_MINUS_NUMBER_REGEX.sub(
        lambda m: _pad_fa_edges(before, m.start(), m.end(), f"مثبت و منفی {_number_expr_to_persian(m.group(1))}"),
        before,
    )
    s = s.replace("±", " مثبت و منفی ")

    before = s
    s = PRE_PERCENT_SIGNED_REGEX.sub(
        lambda m: _pad_fa_edges(
            before,
            m.start(),
            m.end(),
            f"{_sign_to_persian(m.group(2))}{_number_expr_to_persian(m.group(3))} درصد",
        ),
        before,
    )

    before = s

    def _pct_sub(m):
        lead = _extract_sign(m, 1, 2, 3)
        trail = _extract_sign(m, 5) if not lead else ""
        sign_w = lead or trail
        words = f"{sign_w}{_number_expr_to_persian(m.group(4))} درصد"
        return _pad_fa_edges(before, m.start(), m.end(), words)

    s = PERCENT_REGEX.sub(_pct_sub, before)

    before = s
    s = SIGNED_USD_REGEX.sub(
        lambda m: _pad_fa_edges(
            before,
            m.start(),
            m.end(),
            f"{_extract_sign(m, 1, 2, 3)}{_number_expr_to_persian(m.group(4))} دلار",
        ),
        before,
    )

    # 6. Signed/unsigned thousands-separated numbers
    before = s

    def _thousands_sub(m):
        sign_w = _extract_sign(m, 1, 2, 3)
        raw = m.group(4).replace(",", "").replace("٬", "").replace("،", "")
        frac = m.group(5)
        words = int_to_persian(int(raw)) if len(raw) <= 12 else _long_code_to_persian(raw)
        if frac:
            words = f"{words} ممیز {_frac_to_persian(frac)}"
        return _pad_fa_edges(before, m.start(), m.end(), f"{sign_w}{words}")

    s = THOUSANDS_REGEX.sub(_thousands_sub, before)

    before = s
    s = DOT_THOUSANDS_REGEX.sub(
        lambda m: _pad_fa_edges(
            before,
            m.start(),
            m.end(),
            f"{_extract_sign(m, 1, 2, 3)}{int_to_persian(int(m.group(4).replace('.', ''))) if len(m.group(4).replace('.', '')) <= 12 else _long_code_to_persian(m.group(4).replace('.', ''))}",
        ),
        before,
    )

    # 7. Signed/unsigned decimals
    before = s
    s = DECIMAL_REGEX.sub(
        lambda m: _pad_fa_edges(
            before,
            m.start(),
            m.end(),
            f"{_extract_sign(m, 1, 2, 3)}{int_to_persian(int(m.group(4)))} ممیز {_frac_to_persian(m.group(5))}",
        ),
        before,
    )

    # 8. Remaining signed/unsigned integers
    before = s

    def _int_sub(m):
        sign_w = _extract_sign(m, 1, 2, 3)
        raw = m.group(4)
        if not sign_w and len(raw) >= 2 and raw.startswith("0"):
            words = _digit_group_to_persian(raw) if len(raw) <= 5 else _long_code_to_persian(raw)
        elif not sign_w and len(raw) >= 10:
            words = _long_code_to_persian(raw)
        elif len(raw) <= 12:
            words = int_to_persian(int(raw))
        else:
            words = _long_code_to_persian(raw)
        return _pad_fa_edges(before, m.start(), m.end(), f"{sign_w}{words}")

    s = INTEGER_REGEX.sub(_int_sub, before)
    return s.replace("\u2212", " منفی ")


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
    lower_map = {}
    parts = []
    for src, dst in sorted_entries:
        k = src.lower()
        if k not in lower_map:
            lower_map[k] = dst
        esc = re.escape(src)
        if all(ch.isalnum() or ch == "-" for ch in src):
            parts.append(rf"(?<!\w){esc}(?!\w)")
        else:
            parts.append(esc)
    return (re.compile("|".join(parts), re.IGNORECASE), lower_map)


def apply_custom_dictionary(text: str, custom_dict) -> str:
    if not custom_dict or not text:
        return text
    if isinstance(custom_dict, tuple) and len(custom_dict) == 2:
        rx, lower_map = custom_dict
    else:
        compiled = compile_custom_dictionary(custom_dict)
        if compiled is None:
            return text
        rx, lower_map = compiled
    return rx.sub(lambda m: lower_map.get(m.group(0).lower(), m.group(0)), text)


def normalize(
    text: str,
    convert_numbers: bool = True,
    convert_english_ui: bool = False,
    custom_dict=None,
) -> str:
    if not text or not text.strip():
        return ""
    s = BIDI_CONTROL_REGEX.sub("", unicodedata.normalize("NFC", text))
    if custom_dict:
        s = apply_custom_dictionary(s, custom_dict)
    if convert_english_ui:
        s = _ENGLISH_UI_RE.sub(lambda m: BUILTIN_ENGLISH_UI.get(m.group(0).lower(), m.group(0)), s)
    if convert_numbers:
        s = convert_numbers_to_persian(s)

    s = EMAIL_AT_REGEX.sub(" ات " if convert_english_ui else " at ", s)
    s = DOMAIN_DOT_REGEX.sub(" دات " if convert_english_ui else " dot ", s)
    s = UNDERSCORE_JOINED_REGEX.sub(" ", s)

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
    return s if s[-1] in ".!؟?…،,;؛:" else (s + ".")


def _split_at_words(text: str, max_len: int, out: list):
    words = [w for w in text.split(" ") if w]
    buf = []
    buf_len = 0
    soft_min = max(18, int(max_len * 0.55)) if max_len < 120 else max(95, int(max_len * 0.70))
    for w in words:
        wlen = len(w)
        if wlen > max_len:
            if buf:
                out.append(" ".join(buf))
                buf.clear()
                buf_len = 0
            for i in range(0, wlen, max_len):
                out.append(w[i : i + max_len])
            continue
        extra = wlen if not buf else (1 + wlen)
        if buf and buf_len + extra > max_len:
            out.append(" ".join(buf))
            buf.clear()
            buf_len = 0
            extra = wlen
        buf.append(w)
        buf_len += extra
        if buf_len >= soft_min and w in _BREAK_WORDS:
            out.append(" ".join(buf))
            buf.clear()
            buf_len = 0
    if buf:
        out.append(" ".join(buf))


def split_sentences(text: str, max_chunk_chars: int = 65, first_chunk_max: int = 45):
    if text == "\u200c":
        return [text]
    if not text or not text.strip():
        return []
    stripped_in = text.strip()
    if persian_keyboard.is_single_keyboard_char(stripped_in):
        return [stripped_in]

    cleaned = _CLEAN_SPACE_RE.sub(" ", text).strip()
    if not cleaned:
        return []

    out = []
    for part in _SENTENCE_SPLIT_RE.split(cleaned):
        t = part.strip()
        if not t:
            continue
        if not any(ch.isalnum() for ch in t):
            if persian_keyboard.is_single_keyboard_char(t):
                out.append(t)
            continue
        limit = min(first_chunk_max, max_chunk_chars) if not out else max_chunk_chars
        if len(t) <= limit:
            out.append(t)
        else:
            clauses = [c.strip() for c in _CLAUSE_SPLIT_RE.split(t) if c.strip()]
            targets = clauses if len(clauses) > 1 else [t]
            for c in targets:
                if not any(ch.isalnum() for ch in c):
                    continue
                c_limit = min(first_chunk_max, max_chunk_chars) if not out else max_chunk_chars
                if len(c) <= c_limit:
                    out.append(c)
                else:
                    _split_at_words(c, c_limit, out)
    return out
