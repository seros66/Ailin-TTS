"""Persian pronunciation lexicon loader (fa_lexicon.tsv + curated overrides) for Ailin 2 TTS."""

import os

CURATED_FA_LEX = {
    "آیلین": "?Aylin",
    "تنظیمات": "tanzimAt",
    "سلام": "salAm",
    "امروز": "emruz",
    "هوا": "havA",
    "خیلی": "xeyli",
    "فایل": "fAyl",
    "برنامه": "barnAme",
    "دگمه": "dokme",
    "دکمه": "dokme",
    "کیبورد": "kibord",
    "تلگرام": "telegrAm",
    "موبایل": "mobAyl",
    "بلوتوث": "bolutus",
    "واتساپ": "vAtsAp",
    "اینستاگرام": "?instAgrAm",
    "وای‌فای": "vAyfAy",
    "تاک‌بک": "tAkbak",
    "نرم‌افزار": "narmafzAr",
}


class FaLexicon:
    """Loads tab-separated Persian word -> phoneme mappings from fa_lexicon.tsv."""

    def __init__(self, tsv_path: str):
        self._entries: dict[str, str] = {}
        if os.path.isfile(tsv_path):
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

    def __len__(self) -> int:
        return len(self._entries)
