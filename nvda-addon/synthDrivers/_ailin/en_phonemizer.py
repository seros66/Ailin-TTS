"""English word -> unified 84-symbol IPA converter backed by bundled eSpeak NG 1.52.0,
curated en_dictionary.py, static lexicon_en.tsv fallback, acronym spelling, and mixed tokens.
"""

from collections import OrderedDict
import os
import re

from . import en_dictionary
from . import persian_phonemes


_ZWJ = "\u200d"
_MULTI_PHONES = sorted(
    (s for s in persian_phonemes.PHONE_SET if len(s) > 1),
    key=len,
    reverse=True,
)

_CAMEL_RE = re.compile(r"([a-z])([A-Z])")
_WORD_RE = re.compile(r"[A-Za-z0-9]+(?:[-'][A-Za-z0-9]+)*")
_MIXED_PART_RE = re.compile(r"[A-Za-z]+|\d+")
_ORDINAL_RE = re.compile(r"^\d+(?:st|nd|rd|th)$")

_ONES = [
    "zero", "one", "two", "three", "four", "five", "six", "seven", "eight", "nine",
    "ten", "eleven", "twelve", "thirteen", "fourteen", "fifteen", "sixteen", "seventeen", "eighteen", "nineteen",
]
_TENS = ["", "", "twenty", "thirty", "forty", "fifty", "sixty", "seventy", "eighty", "ninety"]


def _int_to_en_words(num_str: str):
    if len(num_str) > 6 or (len(num_str) > 1 and num_str.startswith("0")):
        return [_ONES[int(c)] for c in num_str if c.isdigit()]
    n = int(num_str)
    if n < 20:
        return [_ONES[n]]
    if n < 100:
        t, o = divmod(n, 10)
        return [_TENS[t]] + ([_ONES[o]] if o else [])
    if n < 1000:
        h, r = divmod(n, 100)
        res = [_ONES[h], "hundred"]
        if r:
            res.extend(_int_to_en_words(str(r)))
        return res
    k, r = divmod(n, 1000)
    res = _int_to_en_words(str(k)) + ["thousand"]
    if r:
        res.extend(_int_to_en_words(str(r)))
    return res


_SPECIAL_ACRONYMS = {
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
    "USD", "EUR", "GBP", "BTC", "ETH", "USDT", "USDC", "IPO", "ETF", "ROI", "GDP",
}

_SPECIAL_LOWER_ACRONYMS = {
    "ir", "ui", "ux", "tv", "pc", "os", "txt", "pdf", "exe", "rar",
    "apk", "aab", "png", "jpg", "jpeg", "svg", "ogg", "mkv",
    "csv", "tsv", "dll", "sys", "cmd", "py", "kt", "js", "ts",
    "css", "html", "xml", "docx", "xlsx", "pptx",
    "url", "uri", "api", "sdk", "cli", "gui", "ide",
    "usb", "cpu", "gpu", "ssd", "hdd", "nvme", "hdmi",
    "vpn", "dns", "ssh", "ftp", "sftp", "sql", "otp", "puk",
    "nfc", "gps", "lte", "imei", "ssid", "uuid", "nvda", "tts", "sapi", "bios", "uefi",
    "usd", "eur", "btc", "eth", "usdt", "ipo", "etf", "roi", "gdp",
}

_COMMON_UPPERCASE_WORDS = {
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
    "ready", "android", "windows", "linux", "english", "persian", "ailin", "narrator",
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
}

_EN_LETTERS = {
    "a": "ˈeɪ", "b": "b ˈiː", "c": "s ˈiː", "d": "d ˈiː",
    "e": "ˈiː", "f": "ˈɛ f", "g": "dʒ ˈiː", "h": "ˈeɪ tʃ",
    "i": "ˈaɪ", "j": "dʒ ˈeɪ", "k": "k ˈeɪ", "l": "ˈɛ l",
    "m": "ˈɛ m", "n": "ˈɛ n", "o": "ˈoʊ", "p": "p ˈiː",
    "q": "k j ˈuː", "r": "ˈɑːɹ", "s": "ˈɛ s", "t": "t ˈiː",
    "u": "j ˈuː", "v": "v ˈiː", "w": "d ˈʌ b əl j ˌuː",
    "x": "ˈɛ k s", "y": "w ˈaɪ", "z": "z ˈiː",
}

_FALLBACK_SINGLE = {
    "a": "æ", "b": "b", "c": "k", "d": "d", "e": "ɛ",
    "f": "f", "g": "ɡ", "h": "h", "i": "ɪ", "j": "dʒ",
    "k": "k", "l": "l", "m": "m", "n": "n", "o": "ɑː",
    "p": "p", "q": "k", "r": "ɹ", "s": "s", "t": "t",
    "u": "ʌ", "v": "v", "w": "w", "x": "k s", "y": "j", "z": "z",
}


def _rule_fallback(word: str) -> str:
    out = []
    i = 0
    n = len(word)
    while i < n:
        r = word[i:]
        if r.startswith("uni") and i == 0:
            out.extend(["j", "uː", "n", "ɪ"])
            i += 3
        elif r.startswith("tion"):
            out.extend(["ʃ", "ə", "n"])
            i += 4
        elif r.startswith("ch"):
            out.append("tʃ")
            i += 2
        elif r.startswith("sh"):
            out.append("ʃ")
            i += 2
        elif r.startswith("th"):
            out.append("θ")
            i += 2
        elif r.startswith("ph"):
            out.append("f")
            i += 2
        elif r.startswith("ng"):
            out.append("ŋ")
            i += 2
        elif r.startswith("ee") or r.startswith("ea"):
            out.append("iː")
            i += 2
        elif r.startswith("oo"):
            out.append("uː")
            i += 2
        elif r.startswith("ou") or r.startswith("ow"):
            out.append("aʊ")
            i += 2
        elif r.startswith("ai") or r.startswith("ay"):
            out.append("eɪ")
            i += 2
        elif r.startswith("ck"):
            out.append("k")
            i += 2
        else:
            m = _FALLBACK_SINGLE.get(word[i])
            if m:
                out.extend(p for p in m.split(" ") if p)
            i += 1
    return " ".join(out)


class EnglishPhonemizer:
    """Converts English text spans into (phoneme, stress) word lists for tiny-ava-v2."""

    def __init__(self, tsv_path: str = "", espeak_fn=None):
        self._lexicon: dict[str, str] = {}
        self._espeak_fn = espeak_fn
        self._espeak_cache: OrderedDict[str, list[list[tuple[str, int]]]] = OrderedDict()
        if tsv_path and os.path.isfile(tsv_path):
            try:
                with open(tsv_path, "r", encoding="utf-8") as f:
                    for line in f:
                        tab = line.find("\t")
                        if tab <= 0 or tab + 1 >= len(line):
                            continue
                        word = line[:tab].strip().lower()
                        ipa = line[tab + 1:].strip()
                        if word and ipa and word not in self._lexicon:
                            self._lexicon[word] = ipa
            except OSError:
                pass

    def set_espeak_fn(self, fn):
        self._espeak_fn = fn

    def _lookup_override(self, low: str):
        ov = en_dictionary.WORDS.get(low)
        if ov is not None:
            return ov
        if low.endswith("'s") and len(low) > 2:
            base = en_dictionary.WORDS.get(low[:-2])
            if base is not None:
                return base + " z"
        return None

    def _ipa_to_units(self, ipa_str: str, phone_set) -> list[tuple[str, int]]:
        units = []
        for raw_unit in ipa_str.split():
            if not raw_unit:
                continue
            u = raw_unit
            lvl = 0
            if u.startswith("ˈ"):
                lvl = 1
                u = u[1:]
            elif u.startswith("ˌ"):
                lvl = 2
                u = u[1:]
            if phone_set is None or u in phone_set:
                units.append((u, lvl))
        return units

    def _espeak_ipa_to_words(self, ipa_str: str, phone_set) -> list[list[tuple[str, int]]]:
        words = []
        ps = phone_set if phone_set is not None else persian_phonemes.PHONE_SET
        for wtok in ipa_str.split():
            units = []
            i = 0
            n = len(wtok)
            pending_lvl = 0
            while i < n:
                ch = wtok[i]
                if ch == "ˈ":
                    pending_lvl = 1
                    i += 1
                    continue
                if ch == "ˌ":
                    pending_lvl = 2
                    i += 1
                    continue
                if ch == _ZWJ:
                    i += 1
                    continue
                if i + 1 < n and (
                    wtok[i + 1] == _ZWJ
                    or (i + 2 < n and wtok[i + 1] in ("ː", "̩") and wtok[i + 2] == _ZWJ)
                ):
                    j = i + 1
                    cand = ch
                    raw_end = j
                    while j < n:
                        if wtok[j] in ("ː", "̩"):
                            cand += wtok[j]
                            j += 1
                            raw_end = j
                        elif wtok[j] == _ZWJ and j + 1 < n:
                            cand += wtok[j + 1]
                            j += 2
                            raw_end = j
                        else:
                            break
                    if raw_end > i + 1 and cand in ps:
                        units.append((cand, pending_lvl))
                        pending_lvl = 0
                        i = raw_end
                        continue
                matched = None
                for m in _MULTI_PHONES:
                    if wtok.startswith(m, i):
                        matched = m
                        i += len(m)
                        break
                if matched is not None:
                    units.append((matched, pending_lvl))
                    pending_lvl = 0
                    continue
                if ch in ps:
                    units.append((ch, pending_lvl))
                    pending_lvl = 0
                i += 1
            if units:
                words.append(units)
        return words

    def _espeak_phrase_words(self, phrase: str, phone_set) -> list[list[tuple[str, int]]]:
        fn = self._espeak_fn
        if fn is None or not phrase:
            return []
        cached = self._espeak_cache.get(phrase)
        if cached is not None:
            self._espeak_cache.move_to_end(phrase)
            return [list(w) for w in cached]
        try:
            ipa = fn(phrase)
        except Exception:
            return []
        if not ipa:
            return []
        parsed = self._espeak_ipa_to_words(ipa, phone_set)
        if parsed:
            self._espeak_cache[phrase] = parsed
            if len(self._espeak_cache) > 2048:
                self._espeak_cache.popitem(last=False)
        return [list(w) for w in parsed]

    def _is_acronym_token(self, w: str, low: str) -> bool:
        has_vowel = any(c in "AEIOUaeiouYy" for c in w)
        all_upper = bool(w) and all("A" <= c <= "Z" for c in w)
        if w in _SPECIAL_ACRONYMS or low in _SPECIAL_LOWER_ACRONYMS:
            return True
        if 2 <= len(w) <= 5 and not has_vowel and not any(c.isdigit() for c in w):
            return True
        if low in _COMMON_UPPERCASE_WORDS:
            return False
        if all_upper and 3 <= len(w) <= 5 and self._lexicon and low not in self._lexicon:
            return True
        return False

    def _lexicon_or_fallback_word(self, low: str, phone_set) -> list[tuple[str, int]]:
        ipa_str = self._lexicon.get(low)
        if ipa_str is None:
            if low.endswith("s") and len(low) > 1 and low[:-1] in self._lexicon:
                ipa_str = self._lexicon[low[:-1]] + " z"
            elif low.endswith("ing") and len(low) > 3 and (low[:-3] in self._lexicon or (low[:-3] + "e") in self._lexicon):
                base = self._lexicon.get(low[:-3]) or self._lexicon[low[:-3] + "e"]
                ipa_str = base + " ɪ ŋ"
            elif low.endswith("ed") and len(low) > 2 and (low[:-2] in self._lexicon or (low[:-2] + "e") in self._lexicon):
                base = self._lexicon.get(low[:-2]) or self._lexicon[low[:-2] + "e"]
                ipa_str = base + " d"
            else:
                ipa_str = _rule_fallback(low)
        return self._ipa_to_units(ipa_str, phone_set)

    def english_to_words(self, span: str, is_char_mode: bool = False) -> list[list[tuple[str, int]]]:
        phone_set = persian_phonemes.PHONE_SET if hasattr(persian_phonemes, "PHONE_SET") else None
        stripped = span.strip()
        if is_char_mode or (len(stripped) == 1 and stripped.isascii() and stripped.isalpha()):
            words = []
            for ch in stripped:
                if ch.isspace():
                    continue
                if ch.isdigit():
                    for dw in _int_to_en_words(ch):
                        es = self._espeak_phrase_words(dw, phone_set) if self._espeak_fn is not None else []
                        if es:
                            words.extend(es)
                        else:
                            ipa_str = self._lexicon.get(dw, _rule_fallback(dw))
                            units = self._ipa_to_units(ipa_str, phone_set)
                            if units:
                                words.append(units)
                elif ch.isascii() and ch.isalpha():
                    letter_ipa = _EN_LETTERS.get(ch.lower())
                    if letter_ipa:
                        units = self._ipa_to_units(letter_ipa, phone_set)
                        if units:
                            words.append(units)
            return words

        raw_parts = []
        for tok in span.split():
            low_tok = tok.lower()
            base_tok = low_tok[:-2] if low_tok.endswith("'s") and len(low_tok) > 2 else low_tok
            if low_tok in en_dictionary.WORDS or base_tok in en_dictionary.WORDS or any(c.isdigit() for c in tok):
                raw_parts.append(tok)
            else:
                raw_parts.append(_CAMEL_RE.sub(r"\1 \2", tok))
        spaced = " ".join(raw_parts)

        words = []
        espeak_run: list[str] = []

        def flush_espeak_run():
            if not espeak_run:
                return
            phrase = " ".join(espeak_run)
            es_words = self._espeak_phrase_words(phrase, phone_set)
            if es_words:
                words.extend(es_words)
            else:
                for rw in espeak_run:
                    u = self._lexicon_or_fallback_word(rw.lower(), phone_set)
                    if u:
                        words.append(u)
            espeak_run.clear()

        def emit_digits(num_str: str):
            en_nums = _int_to_en_words(num_str)
            if self._espeak_fn is not None:
                espeak_run.extend(en_nums)
                return
            for dw in en_nums:
                u = self._ipa_to_units(self._lexicon.get(dw, _rule_fallback(dw)), phone_set)
                if u:
                    words.append(u)

        def emit_letters(text: str):
            flush_espeak_run()
            acronym_units = []
            for ch in text.lower():
                letter_ipa = _EN_LETTERS.get(ch)
                if letter_ipa:
                    acronym_units.extend(self._ipa_to_units(letter_ipa, phone_set))
            if acronym_units:
                words.append(acronym_units)

        def process_token(w: str):
            if not w:
                return
            if w.isdigit():
                emit_digits(w)
                return
            low = w.lower()
            ov = self._lookup_override(low)
            if ov is not None:
                flush_espeak_run()
                units = self._ipa_to_units(ov, phone_set)
                if units:
                    words.append(units)
                return
            if "-" in w:
                for sub in w.split("-"):
                    if sub:
                        process_token(sub)
                return
            if _ORDINAL_RE.match(low) and self._espeak_fn is not None:
                espeak_run.append(low)
                return
            if any(c.isdigit() for c in w) and any(c.isalpha() for c in w):
                for part in _MIXED_PART_RE.findall(w):
                    if part.isdigit():
                        emit_digits(part)
                    elif len(part) == 1:
                        emit_letters(part)
                    else:
                        exp = part if part.lower() in en_dictionary.WORDS else _CAMEL_RE.sub(r"\1 \2", part)
                        for sub in exp.split(" "):
                            if sub:
                                process_token(sub)
                return
            if self._is_acronym_token(w, low):
                emit_letters(low)
                return
            if self._espeak_fn is not None:
                espeak_run.append(low if all("A" <= c <= "Z" for c in w) else w)
            else:
                u = self._lexicon_or_fallback_word(low, phone_set)
                if u:
                    words.append(u)

        for match in _WORD_RE.finditer(spaced):
            process_token(match.group(0))

        flush_espeak_run()
        return words
