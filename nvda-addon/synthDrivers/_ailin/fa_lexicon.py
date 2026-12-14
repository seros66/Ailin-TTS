"""Persian pronunciation lexicon loader, curated overrides, diacritic resolver,
and zero-G2P fast-path span phonemizer for Ailin (آیلین) on Windows.
"""

import os
import re

from . import persian_phonemes

DIACRITIC_RE = re.compile(r"[\u064b-\u0652\u0670]")
_MARKS_SET = {"\u064b", "\u064c", "\u064d", "\u064e", "\u064f", "\u0650", "\u0651", "\u0652", "\u0670"}
_SHORT_VOWELS = {"a", "e", "o"}

_FA_LETTER_TO_CONS = {
    "ب": "b", "پ": "p", "ت": "t", "ط": "t",
    "ث": "s", "س": "s", "ص": "s",
    "ج": "j", "چ": "C",
    "ح": "h", "ه": "h", "خ": "x",
    "د": "d", "ذ": "z", "ز": "z", "ض": "z", "ظ": "z",
    "ر": "r", "ژ": "Z", "ش": "S",
    "ع": "?", "ء": "?", "أ": "?", "إ": "?", "ئ": "?", "ؤ": "?",
    "غ": "q", "ق": "q", "ف": "f",
    "ک": "k", "گ": "g", "ل": "l", "م": "m", "ن": "n",
    "و": "v", "ی": "y",
}

CURATED_FA_LEX = {
    # Digits & numbers
    "صفر": "sefr",
    "یک": "yek",
    "دو": "do",
    "سه": "se",
    "چهار": "CahAr",
    "پنج": "panj",
    "شش": "SeS",
    "شیش": "SiS",
    "هفت": "haft",
    "هشت": "haSt",
    "نه": "na",
    "نُه": "nOh",
    "ده": "dah",
    "یازده": "yAzdah",
    "دوازده": "davAzdah",
    "سیزده": "sizdah",
    "چهارده": "CahArdah",
    "پانزده": "pAnzdah",
    "شانزده": "SAnzdah",
    "هفده": "hefdah",
    "هجده": "hejdah",
    "نوزده": "nuzdah",
    "بیست": "bist",
    "سی": "si",
    "چهل": "Cehel",
    "پنجاه": "panjAh",
    "شصت": "Sast",
    "هفتاد": "haftAd",
    "هشتاد": "haStAd",
    "نود": "navad",
    "صد": "sad",
    "دویست": "devist",
    "سیصد": "sisad",
    "چهارصد": "CahArsad",
    "پانصد": "pAnsad",
    "ششصد": "SeSsad",
    "هفتصد": "haftsad",
    "هشتصد": "haStsad",
    "نهصد": "nohsad",
    "هزار": "hezAr",
    "میلیون": "milyun",
    "میلیارد": "milyArd",
    "ممیز": "momayyez",
    "درصد": "darsad",
    "دقیقه": "daqiqe",
    "ثانیه": "sAniye",
    "ساعت": "sA?at",
    "منفی": "manfi",
    "مثبت": "mosbat",
    "منفیه": "manfiye",
    "مثبته": "mosbate",
    "تومان": "tumAn",
    "ریال": "riyAl",
    # Financial & stock market (bourse / crypto) high-frequency terms
    "بورس": "burs",
    "فرابورس": "farAburs",
    "شاخص": "SAxes",
    "سهام": "sahAm",
    "نماد": "namAd",
    "ارز": "?arz",
    "دلار": "dolAr",
    "یورو": "yuro",
    "درهم": "derham",
    "تتر": "teter",
    "طلا": "talA",
    "سکه": "sekke",
    "ارزش": "?arzeS",
    "حجم": "hajm",
    "معاملات": "mo?AmelAt",
    "معامله": "mo?Amele",
    "پایانی": "pAyAni",
    "آخرین": "?Axarin",
    "آستانه": "?AstAne",
    "بازدهی": "bAzdehi",
    "نقدینگی": "naqdinegi",
    "کارمزد": "kArmozd",
    "تعدیل": "ta?dil",
    "حقیقی": "haqiqi",
    "حقوقی": "hoquqi",
    "ناظر": "nAzer",
    "بازگشایی": "bAzgoSAyi",
    "متوقف": "motevaqqef",
    # Days of week
    "شنبه": "Sanbe",
    "یکشنبه": "yekSanbe",
    "یک‌شنبه": "yekSanbe",
    "دوشنبه": "doSanbe",
    "دو‌شنبه": "doSanbe",
    "سه‌شنبه": "seSanbe",
    "سهشنبه": "seSanbe",
    "چهارشنبه": "CahArSanbe",
    "چهار‌شنبه": "CahArSanbe",
    "پنجشنبه": "panjSanbe",
    "پنج‌شنبه": "panjSanbe",
    "جمعه": "jom?e",
    # Messaging, desktop & UI high-frequency words
    "است": "ast",
    "نیست": "nist",
    "هست": "hast",
    "می‌شه": "miSe",
    "میشه": "miSe",
    "مبلغ": "mablaq",
    "آیلین": "?Aylin",
    "تنظیمات": "tanzimAt",
    "سلام": "salAm",
    "امروز": "emruz",
    "دیروز": "diruz",
    "فردا": "fardA",
    "هوا": "havA",
    "خیلی": "xeyli",
    "فایل": "fAyl",
    "برنامه": "barnAme",
    "دگمه": "dokme",
    "دکمه": "dokme",
    "کیبورد": "kibord",
    "تلگرام": "telegrAm",
    "سروش": "soruS",
    "موبایل": "mobAyl",
    "بلوتوث": "bolutus",
    "واتساپ": "vAtsAp",
    "اینستاگرام": "?instAgrAm",
    "وای‌فای": "vAyfAy",
    "ویندوز": "vindoz",
    "نریتور": "nareytor",
    "نرم‌افزار": "narmafzAr",
    "شماره": "SomAre",
    "پیام": "payAm",
    "پیام‌ها": "payAmhA",
    "تایید": "ta?yid",
    "خوانده": "xAnde",
    "نشده": "naSode",
    "گروه": "goruh",
    "کانال": "kAnAl",
    "آنلاین": "?AnlAyn",
    "آفلاین": "?AflAyn",
    "پیش": "piS",
    "قبل": "qabl",
    "بعد": "ba?d",
    "جدید": "jadid",
    "عکس": "?aks",
    "ویدیو": "vidiyo",
    "ویس": "veys",
    "استیکر": "?estiker",
    "پاسخ": "pAsox",
    "فوروارد": "forvArd",
    "ارسال": "?ersAl",
    "دریافت": "daryAft",
    "حذف": "hazf",
    "جستجو": "josteju",
    "بازگشت": "bAzgaSt",
    "بستن": "bastan",
}


def has_diacritics(word: str) -> bool:
    return bool(word and DIACRITIC_RE.search(word))


def strip_diacritics(word: str) -> str:
    return DIACRITIC_RE.sub("", word)


def apply_diacritics_to_repr1(raw_word: str, base_repr1: str) -> str:
    """Apply explicit Persian/Arabic harakat (َ ِ ُ ّ ْ ً ٌ ٍ) onto an undiacritized Repr1 stem."""
    if not raw_word or not has_diacritics(raw_word):
        return base_repr1

    tanvin_tail = ""
    work_word = raw_word
    if "\u064b" in work_word:
        if work_word.endswith("ا\u064b") or work_word.endswith("\u064bا"):
            work_word = work_word[:-2]
            tanvin_tail = "an"
        elif work_word.endswith("\u064b"):
            work_word = work_word[:-1]
            tanvin_tail = "an"

    clusters = []
    for ch in work_word:
        if ch in _MARKS_SET:
            if clusters:
                clusters[-1][1].append(ch)
        else:
            clusters.append([ch, []])

    if not clusters:
        return base_repr1

    stem = base_repr1.replace("-", "").replace("$", "S")
    if tanvin_tail and stem.endswith("A") and len(stem) >= 2:
        stem = stem[:-1]

    out = list(stem)
    pos = 0
    for idx, (ch, marks) in enumerate(clusters):
        if not marks:
            cand = _FA_LETTER_TO_CONS.get(ch)
            if cand:
                for scan in range(pos, min(len(out), pos + 3)):
                    if out[scan] == cand:
                        pos = scan + 1
                        break
            continue

        cand = _FA_LETTER_TO_CONS.get(ch)
        target = -1
        if cand:
            for scan in range(max(0, pos - 1), min(len(out), pos + 4)):
                if out[scan] == cand:
                    target = scan
                    break
        if target < 0 and idx == 0 and ch in ("ا", "آ", "أ", "إ", "ع", "ء"):
            target = -2

        vowel = None
        has_shadda = "\u0651" in marks
        has_sukun = "\u0652" in marks
        if "\u064e" in marks:
            vowel = "a"
        elif "\u0650" in marks:
            vowel = "e"
        elif "\u064f" in marks:
            vowel = "o"
        elif "\u064c" in marks:
            vowel = "on"
        elif "\u064d" in marks:
            vowel = "en"

        if target == -2:
            if vowel:
                if out and out[0] in ("a", "e", "o", "A"):
                    out[0] = vowel[0]
                    if len(vowel) > 1:
                        out.insert(1, vowel[1:])
                else:
                    for vi, vc in enumerate(vowel):
                        out.insert(vi, vc)
                pos = len(vowel)
            continue

        if target < 0:
            continue

        cons_char = out[target]
        cons_end = target
        if has_shadda:
            if target + 1 < len(out) and out[target + 1] == cons_char:
                cons_end = target + 1
            else:
                out.insert(target + 1, cons_char)
                cons_end = target + 1

        after = cons_end + 1
        if has_sukun:
            if after < len(out) and out[after] in _SHORT_VOWELS:
                del out[after]
        elif vowel is not None:
            if after < len(out) and out[after] in _SHORT_VOWELS:
                out[after] = vowel[0]
                if len(vowel) > 1:
                    out.insert(after + 1, vowel[1:])
            else:
                for vi, vc in enumerate(vowel):
                    out.insert(after + vi, vc)
            pos = after + len(vowel)
        else:
            pos = after

    res = "".join(out)
    if tanvin_tail and not res.endswith(tanvin_tail):
        if res.endswith(("a", "e", "o", "A")):
            res = res[:-1]
        res += tanvin_tail
    return res


def _extract_ezafe_suffix(g2p_token: str, target_stem: str) -> str:
    if g2p_token.endswith("-ye") and len(g2p_token) > 3:
        raw_ez = "-ye"
    elif g2p_token.endswith("-e") and len(g2p_token) > 2:
        raw_ez = "-e"
    else:
        return ""
    if raw_ez == "-e" and target_stem and target_stem[-1] in "aAeoiu":
        return "-ye"
    return raw_ez


class FaLexicon:
    """Loads tab-separated Persian word -> phoneme mappings from fa_lexicon.tsv."""

    def __init__(self, tsv_path: str = ""):
        self._entries: dict[str, str] = {}
        if tsv_path and os.path.isfile(tsv_path):
            try:
                with open(tsv_path, "r", encoding="utf-8") as f:
                    for line in f:
                        line = line.strip()
                        if not line or line.startswith("#"):
                            continue
                        parts = line.split("\t", 1)
                        if len(parts) == 2:
                            word, phon = parts[0].strip(), parts[1].strip()
                            if word and phon:
                                self._entries[word] = phon
            except OSError:
                pass
        self._entries.update(CURATED_FA_LEX)

    def lookup(self, word: str):
        return self._entries.get(word)

    def lookup_word_stem(self, raw_token: str):
        exact = self._entries.get(raw_token)
        if exact is not None:
            return exact
        if has_diacritics(raw_token):
            base = strip_diacritics(raw_token)
            base_stem = self._entries.get(base)
            if base_stem is not None:
                return apply_diacritics_to_repr1(raw_token, base_stem)
        return None

    def _phonemize_unknown_chunks_only(self, tokens, resolved_stems, g2p_lookup):
        out_words = []
        buf = []

        def flush_buf():
            if not buf:
                return
            clean_buf = [strip_diacritics(t) if has_diacritics(t) else t for t in buf]
            repr1 = g2p_lookup(" ".join(clean_buf)).strip().replace("$", "S")
            if repr1:
                r_toks = [r for r in repr1.split() if r]
                if len(r_toks) == len(buf):
                    for j, tok in enumerate(buf):
                        final_r = apply_diacritics_to_repr1(tok, r_toks[j]) if has_diacritics(tok) else r_toks[j]
                        out_words.extend(persian_phonemes.repr1_to_words(final_r))
                else:
                    out_words.extend(persian_phonemes.repr1_to_words(repr1))
            buf.clear()

        for tok, stem in zip(tokens, resolved_stems):
            if tok == "و":
                flush_buf()
                if out_words:
                    out_words[-1].append(("o", 0))
                else:
                    out_words.append([("o", 0)])
            elif stem is not None:
                flush_buf()
                out_words.extend(persian_phonemes.repr1_to_words(stem))
            else:
                buf.append(tok)

        flush_buf()
        return out_words

    def phonemize_persian_span(self, span: str, g2p_lookup):
        tokens = [t for t in span.strip().split() if t]
        if not tokens:
            return []

        resolved_stems = [
            "o" if tok == "و" else self.lookup_word_stem(tok)
            for tok in tokens
        ]
        # 1. Zero-G2P fast path when every token resolves from lexicon
        if all(s is not None for s in resolved_stems):
            out = []
            for tok, stem in zip(tokens, resolved_stems):
                if tok == "و":
                    if out:
                        out[-1].append(("o", 0))
                    else:
                        out.append([("o", 0)])
                else:
                    out.extend(persian_phonemes.repr1_to_words(stem))
            return out

        unknown_count = sum(1 for s in resolved_stems if s is None)
        # 2. For long mostly-known spans (> 4 words, <= 45% unknown), run ByT5 only on unknown runs
        if len(tokens) > 4 and unknown_count * 100 <= len(tokens) * 45:
            return self._phonemize_unknown_chunks_only(tokens, resolved_stems, g2p_lookup)

        # 3. Single-pass G2P for whole clause so ezafe (-e/-ye) stays natural while keeping lexicon & diacritics
        clean_tokens = [strip_diacritics(t) if has_diacritics(t) else t for t in tokens]
        full_r1 = g2p_lookup(" ".join(clean_tokens)).strip().replace("$", "S")
        if not full_r1:
            return []
        r_tokens = [r for r in full_r1.split() if r]
        if len(r_tokens) == len(tokens):
            out = []
            for i, tok in enumerate(tokens):
                raw_r = r_tokens[i]
                if tok == "و":
                    if out:
                        out[-1].append(("o", 0))
                    else:
                        out.append([("o", 0)])
                    continue
                lex_stem = resolved_stems[i]
                if lex_stem is not None:
                    next_is_wa = (i + 1 < len(tokens) and tokens[i + 1] == "و")
                    ez = "" if next_is_wa else _extract_ezafe_suffix(raw_r, lex_stem)
                    final_r1 = lex_stem if not ez or lex_stem.endswith(("-e", "-ye")) else (lex_stem + ez)
                elif has_diacritics(tok):
                    final_r1 = apply_diacritics_to_repr1(tok, raw_r)
                else:
                    final_r1 = raw_r
                out.extend(persian_phonemes.repr1_to_words(final_r1))
            return out

        return self._phonemize_unknown_chunks_only(tokens, resolved_stems, g2p_lookup)

    def __len__(self) -> int:
        return len(self._entries)
