"""Custom pronunciation dictionary store & flexible JSON/text/TSV importer/exporter.

Exact port of AppSettings.kt custom dictionary & DictionarySerializer from tiny-ava v2.1.0.
"""

import json
import os
from dataclasses import dataclass
from typing import List


@dataclass
class DictEntry:
    source: str
    replacement: str
    note: str = ""


DEFAULT_CUSTOM_DICT = [
    DictEntry("Wi-Fi", "وای‌فای", "کلمه انگلیسی سیستم"),
    DictEntry("WhatsApp", "واتساپ", "نام برنامه"),
    DictEntry("Telegram", "تلگرام", "نام برنامه"),
    DictEntry("Bluetooth", "بلوتوث", "کلمه انگلیسی سیستم"),
    DictEntry("AI", "اِی‌آی", "مخفف انگلیسی"),
]


def get_dictionary_path() -> str:
    try:
        import globalVars
        cfg_dir = getattr(globalVars.appArgs, "configPath", None)
        if cfg_dir:
            return os.path.join(cfg_dir, "ava_dictionary.json")
    except Exception:
        pass
    appdata = os.environ.get("APPDATA") or os.path.expanduser("~")
    nvda_dir = os.path.join(appdata, "nvda")
    os.makedirs(nvda_dir, exist_ok=True)
    return os.path.join(nvda_dir, "ava_dictionary.json")


def parse_flexible(raw: str) -> List[DictEntry]:
    trimmed = raw.lstrip("\ufeff").strip()
    if not trimmed:
        return []
    if trimmed.startswith("["):
        try:
            arr = json.loads(trimmed)
            out = []
            for item in arr:
                if not isinstance(item, dict):
                    continue
                s = str(item.get("source", "")).strip()
                r = str(item.get("replacement", "")).strip()
                n = str(item.get("note", "وارد شده")).strip()
                if s and r:
                    out.append(DictEntry(s, r, n))
            return out
        except Exception:
            return []
    if trimmed.startswith("{"):
        try:
            obj = json.loads(trimmed)
            out = []
            for k, v in obj.items():
                ks = str(k).strip()
                vs = str(v).strip()
                if ks and vs:
                    out.append(DictEntry(ks, vs, "وارد شده"))
            return out
        except Exception:
            return []

    out = []
    for line in trimmed.splitlines():
        l = line.strip()
        if not l or l.startswith("#"):
            continue
        if "\t" in l:
            parts = l.split("\t", 2)
        elif "=" in l:
            parts = l.split("=", 1)
        else:
            continue
        s = parts[0].strip()
        r = parts[1].strip() if len(parts) > 1 else ""
        note = parts[2].strip() if len(parts) > 2 and parts[2].strip() else "وارد شده"
        if s and r:
            out.append(DictEntry(s, r, note))
    return out


def to_pretty_json(entries: List[DictEntry]) -> str:
    payload = [
        {"source": e.source, "replacement": e.replacement, "note": e.note}
        for e in entries
    ]
    return json.dumps(payload, ensure_ascii=False, indent=2)


def load_dictionary() -> List[DictEntry]:
    path = get_dictionary_path()
    if not os.path.isfile(path):
        save_dictionary(DEFAULT_CUSTOM_DICT)
        return list(DEFAULT_CUSTOM_DICT)
    try:
        with open(path, "r", encoding="utf-8") as f:
            entries = parse_flexible(f.read())
        return entries if entries else list(DEFAULT_CUSTOM_DICT)
    except Exception:
        return list(DEFAULT_CUSTOM_DICT)


def save_dictionary(entries: List[DictEntry]) -> None:
    path = get_dictionary_path()
    os.makedirs(os.path.dirname(path), exist_ok=True)
    tmp = path + ".tmp"
    with open(tmp, "w", encoding="utf-8") as f:
        f.write(to_pretty_json(entries))
    os.replace(tmp, path)


def get_dictionary_mtime() -> float:
    path = get_dictionary_path()
    try:
        return os.path.getmtime(path)
    except OSError:
        return 0.0
