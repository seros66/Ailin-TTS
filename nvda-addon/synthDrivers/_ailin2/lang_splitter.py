"""Splits mixed Persian + English text into clean monolingual spans
and strips non-speech emojis/symbols cleanly.

Exact port of LanguageSpanSplitter.kt from tiny-ava v2.1.0.
"""

import re


def is_persian_letter(ch: str) -> bool:
    o = ord(ch)
    return (
        0x0600 <= o <= 0x06FF
        or 0x0750 <= o <= 0x077F
        or 0xFB50 <= o <= 0xFDFF
        or 0xFE70 <= o <= 0xFEFF
    )


def is_latin_letter(ch: str) -> bool:
    return ("A" <= ch <= "Z") or ("a" <= ch <= "z")


_MULTI_SPACE = re.compile(r"\s+")
_NOISE_RE = re.compile(
    r"[^\u0020-\u007E\u0600-\u06FF\u200C\u2014\u2013\u2026\u00AB\u00BB\u2018\u2019\u201C\u201D\n\r\t]+"
)


def strip_emojis_and_noise(text: str) -> str:
    return _MULTI_SPACE.sub(" ", _NOISE_RE.sub(" ", text)).strip()


def split_spans(raw_text: str, default_lang: str = "FA", already_cleaned: bool = False):
    cleaned = raw_text if already_cleaned else strip_emojis_and_noise(raw_text)
    if not cleaned:
        return []

    has_fa = any(is_persian_letter(c) for c in cleaned)
    has_en = any(is_latin_letter(c) for c in cleaned)
    if has_fa and not has_en:
        return [("FA", cleaned)]
    if has_en and not has_fa:
        return [("EN", cleaned)]
    if not has_fa and not has_en:
        return [(default_lang, cleaned)]

    tokens = [t for t in cleaned.split(" ") if t]
    out = []
    cur_lang = None
    buf = []

    def flush():
        s = " ".join(buf).strip()
        if s and cur_lang is not None:
            out.append((cur_lang, s))
        buf.clear()

    for tok in tokens:
        tok_fa = any(is_persian_letter(c) for c in tok)
        tok_en = any(is_latin_letter(c) for c in tok)
        if tok_fa:
            tok_lang = "FA"
        elif tok_en:
            tok_lang = "EN"
        else:
            tok_lang = cur_lang if cur_lang is not None else default_lang

        if cur_lang is not None and tok_lang != cur_lang:
            flush()
        cur_lang = tok_lang
        buf.append(tok)

    flush()
    return out
