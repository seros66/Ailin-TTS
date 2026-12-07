"""English word -> unified 84-symbol IPA converter backed by bundled eSpeak NG 1.52.0 + lexicon_en.tsv.

Priority order for English words/phrases:
1. Typing / character spelling mode (`is_char_mode` or single ASCII letter): `_EN_LETTERS`
2. Curated brand/tech overrides (`_BUILTIN_EN_OVERRIDES`)
3. Acronyms & abbreviations (`_SPECIAL_ACRONYMS`, consonant-only or short unknown ALL-CAPS)
4. Live eSpeak NG 1.52.0 (`en-us` `en_dict`: `en_list` + `en_rules`) via x64 bridge
5. Static `lexicon_en.tsv` + rule fallback when bridge is unavailable
"""

from collections import OrderedDict
import os
import re

from . import persian_phonemes


_ZWJ = "\u200d"
_MULTI_PHONES = sorted(
    (s for s in persian_phonemes.PHONE_SET if len(s) > 1),
    key=len,
    reverse=True,
)


_CAMEL_RE = re.compile(r"([a-z])([A-Z])")
_WORD_RE = re.compile(r"[A-Za-z0-9]+(?:'[A-Za-z]+)?")
_ONES = ["zero", "one", "two", "three", "four", "five", "six", "seven", "eight", "nine",
         "ten", "eleven", "twelve", "thirteen", "fourteen", "fifteen", "sixteen", "seventeen", "eighteen", "nineteen"]
_TENS = ["", "", "twenty", "thirty", "forty", "fifty", "sixty", "seventy", "eighty", "ninety"]


def _int_to_en_words(num_str: str) -> list[str]:
    if len(num_str) > 6:
        return [_ONES[int(c)] for c in num_str]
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
_SPECIAL_ACRONYMS = {"AI", "UI", "UX", "ID", "OS", "TV", "PC", "OK", "FT", "IR"}
_SPECIAL_LOWER_ACRONYMS = {
    "ir", "ui", "ux", "tv", "pc", "os", "txt", "pdf", "exe", "rar",
    "apk", "png", "jpg", "jpeg", "gif", "svg", "ogg", "mkv",
    "csv", "tsv", "dll", "sys", "cmd", "py", "kt", "js", "ts",
    "css", "html", "xml", "json", "docx", "xlsx", "pptx",
    "url", "api", "usb", "cpu", "gpu", "ssd", "hdd", "vpn",
    "dns", "ssh", "ftp", "sql", "nvda", "tts", "sapi", "bios", "uefi",
}

_BUILTIN_EN_OVERRIDES = {
    "unigram": "j ˈuː n ɪ ɡ ɹ æ m",
    "ailin": "ˈɑː j l ɪ n",
    "telegram": "t ˈɛ l ɪ ɡ ɹ æ m",
    "whatsapp": "w ˈʌ t s æ p",
    "youtube": "j ˈuː t uː b",
    "instagram": "ˈɪ n s t ə ɡ ɹ æ m",
    "chatgpt": "tʃ ˈæ t dʒ ˌiː p ˌiː t ˈiː",
    "openai": "ˈoʊ p ə n ˌeɪ ˈaɪ",
    "gemini": "dʒ ˈɛ m ɪ n aɪ",
    "github": "ɡ ˈɪ t h ʌ b",
    "wifi": "w ˈaɪ f aɪ",
    "nvda": "ˈɛ n v ˈiː d ˈiː ˈeɪ",
    "sapi": "s ˈæ p i",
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

    def __init__(self, tsv_path: str, espeak_fn=None):
        self._lexicon: dict[str, str] = {}
        self._espeak_fn = espeak_fn
        self._espeak_cache: OrderedDict[str, list[list[tuple[str, int]]]] = OrderedDict()
        if os.path.isfile(tsv_path):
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
                # Check ZWJ-tied phoneme cluster (e.g. a‍ɪ, t‍ʃ, d‍ʒ, ɑː‍ɹ, ə‍l, a‍ɪ‍ə)
                if i + 1 < n and (wtok[i + 1] == _ZWJ or (i + 2 < n and wtok[i + 1] in ("ː", "̩") and wtok[i + 2] == _ZWJ)):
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
        all_upper = all("A" <= c <= "Z" for c in w)
        if w in _SPECIAL_ACRONYMS or low in _SPECIAL_LOWER_ACRONYMS:
            return True
        if 2 <= len(w) <= 4 and not has_vowel:
            return True
        if 3 <= len(w) <= 5 and all_upper and low not in self._lexicon:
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

        # Split CamelCase unless the whole token is in curated overrides (e.g. GitHub, ChatGPT, YouTube)
        raw_parts = []
        for tok in span.split():
            if tok.lower() in _BUILTIN_EN_OVERRIDES:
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

        for match in _WORD_RE.finditer(spaced):
            w = match.group(0)
            if w.isdigit():
                flush_espeak_run()
                for dw in _int_to_en_words(w):
                    ipa_str = self._lexicon.get(dw, _rule_fallback(dw))
                    units = self._ipa_to_units(ipa_str, phone_set)
                    if units:
                        words.append(units)
                continue
            low = w.lower()
            ov = _BUILTIN_EN_OVERRIDES.get(low)
            if ov is not None:
                flush_espeak_run()
                units = self._ipa_to_units(ov, phone_set)
                if units:
                    words.append(units)
                continue
            if self._is_acronym_token(w, low):
                flush_espeak_run()
                for c in low:
                    letter_ipa = _EN_LETTERS.get(c)
                    if not letter_ipa:
                        continue
                    l_units = self._ipa_to_units(letter_ipa, phone_set)
                    if l_units:
                        words.append(l_units)
                continue
            if self._espeak_fn is not None:
                # Pass lowercase for known ALL-CAPS words (e.g. SAVE, CANCEL, IT, US) so eSpeak doesn't spell them
                if all("A" <= c <= "Z" for c in w) and low in self._lexicon:
                    espeak_run.append(low)
                else:
                    espeak_run.append(w)
            else:
                units = self._lexicon_or_fallback_word(low, phone_set)
                if units:
                    words.append(units)

        flush_espeak_run()
        return words
