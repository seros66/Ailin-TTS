"""Exact 84-symbol unified Persian + English IPA table for tiny-ava v2
and ByT5 byte-tokenizer for persian-g2p-tiny.

Exact port of PersianPhonemeMapper.kt from tiny-ava v2.1.0.
"""

PAD = "<pad>"
BOS = "<bos>"
EOS = "<eos>"
SP = "<sp>"
UNK = "<unk>"

SYMBOLS = [
    PAD, BOS, EOS, SP, UNK,
    ",", ".", "?", "!", ";", ":", '"', "'", "(", ")", "—", "…",
    # 29 unified consonants
    "p", "b", "t", "d", "k", "ɡ", "f", "v", "θ", "ð", "s", "z", "ʃ", "ʒ", "h",
    "m", "n", "ŋ", "l", "ɹ", "j", "w", "tʃ", "dʒ", "ɾ", "ʔ", "q", "x", "r",
    # 38 unified vowels
    "ə", "ɐ", "ɚ", "ᵻ", "ɪ", "i", "iː", "ɛ", "æ", "ʌ", "ɑː", "ɔ", "ɔː", "ʊ", "uː", "ɜː",
    "eɪ", "aɪ", "ɔɪ", "oʊ", "aʊ", "iə", "oː",
    "ɑːɹ", "ɔːɹ", "oːɹ", "ɪɹ", "ɛɹ", "ʊɹ", "aɪɚ", "aɪə", "əl", "n̩",
    "a", "e", "o", "u", "ɑ",
]

SYMBOL_TO_ID = {s: i for i, s in enumerate(SYMBOLS)}
PUNCTUATION = set([",", ".", "?", "!", ";", ":", '"', "'", "(", ")", "—", "…"])
PHONE_SET = set(SYMBOLS[17:])
VOWELS = set(SYMBOLS[46:])

REPR1_TO_IPA = {
    "a": "a", "A": "ɑ", "e": "e", "o": "o", "O": "oː", "i": "i", "u": "u",
    "p": "p", "b": "b", "t": "t", "d": "d", "k": "k", "g": "ɡ", "q": "q", "?": "ʔ",
    "f": "f", "v": "v", "s": "s", "z": "z", "S": "ʃ", "$": "ʃ", "Z": "ʒ", ";": "ʒ", "x": "x", "h": "h",
    "C": "tʃ", "j": "dʒ", "m": "m", "n": "n", "l": "l", "r": "r", "y": "j",
}


def byt5_encode(text: str):
    raw = text.encode("utf-8")
    return [b + 3 for b in raw] + [1]


def byt5_decode(ids) -> str:
    raw = bytes(i - 3 for i in ids if 3 <= i <= 258)
    return raw.decode("utf-8", errors="ignore").strip()


def fold_shared_punctuation(text: str) -> str:
    return (
        text.replace("،", ",")
        .replace("؟", "?")
        .replace("؛", ";")
        .replace("«", '"')
        .replace("»", '"')
    )


def split_punct_chunks(text: str):
    folded = fold_shared_punctuation(text)
    out = []
    start = 0
    n = len(folded)
    for i, ch in enumerate(folded):
        if ch not in PUNCTUATION:
            continue
        # Keep word-internal apostrophes intact (e.g. "don't", "it's", "Google's")
        if ch == "'" and 0 < i and i + 1 < n and folded[i - 1].isalnum() and folded[i + 1].isalpha():
            continue
        seg = folded[start:i].strip()
        if seg:
            out.append((False, seg))
        out.append((True, ch))
        start = i + 1
    tail = folded[start:].strip()
    if tail:
        out.append((False, tail))
    return out


def repr1_to_words(repr1: str):
    words_out = []
    for raw_w in repr1.strip().split():
        if not raw_w:
            continue
        if raw_w.endswith("-ye") and len(raw_w) > 3:
            raw_stem, ez = raw_w[:-3], "ye"
        elif raw_w.endswith("-e") and len(raw_w) > 2:
            raw_stem, ez = raw_w[:-2], "e"
        else:
            raw_stem, ez = raw_w, ""

        stem = raw_stem.replace("-", "")
        if len(stem) >= 2 and stem[0] == "?" and stem[1] in "aAeoiu":
            stem = stem[1:]

        phones = []
        i = 0
        while i < len(stem):
            if i + 1 < len(stem) and stem[i] == "z" and stem[i + 1] == "h":
                phones.append(["ʒ", 0])
                i += 2
                continue
            ipa = REPR1_TO_IPA.get(stem[i])
            if ipa is not None:
                phones.append([ipa, 0])
            i += 1

        for k in range(len(phones) - 1, -1, -1):
            if phones[k][0] in VOWELS:
                phones[k][1] = 1
                break

        if ez:
            for ch in ez:
                ipa = REPR1_TO_IPA.get(ch)
                if ipa is not None:
                    phones.append([ipa, 2 if ipa in VOWELS else 0])

        if phones:
            words_out.append([(p, l) for p, l in phones])
    return words_out


def build_token_sequence(chunks):
    syms = [BOS]
    stress = [0]
    for is_punct, value in chunks:
        if is_punct:
            mark = value
            if syms[-1] != mark and mark in SYMBOL_TO_ID:
                syms.append(mark)
                stress.append(0)
            continue
        for word in value:
            prev = syms[-1]
            if prev in PHONE_SET or prev == UNK:
                syms.append(SP)
                stress.append(0)
            for ph, lvl in word:
                if ph in PHONE_SET:
                    syms.append(ph)
                    stress.append(lvl)
                else:
                    syms.append(UNK)
                    stress.append(0)
    syms.append(EOS)
    stress.append(0)
    if not any(s in PHONE_SET for s in syms):
        return None
    ids = [SYMBOL_TO_ID[s] for s in syms]
    return syms, ids, stress
