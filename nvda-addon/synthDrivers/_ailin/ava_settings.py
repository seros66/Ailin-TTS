"""Persistent settings store for Ailin (آیلین) TTS in NVDA."""

import copy
import json
import os

VOICE_PROFILES = [
    ("velvet", "آیلین یک"),
    ("classic", "آیلین دو"),
    ("legacy", "آیلین سه"),
    ("ailin4", "آیلین چهار"),
    ("ailin5", "آیلین پنج"),
]

VALID_VOICE_KEYS = {k for k, _ in VOICE_PROFILES}

NUMBER_MODES = [
    ("auto", "پیش‌فرض (بر اساس زبان متن)"),
    ("fa", "همیشه فارسی"),
    ("en", "همیشه انگلیسی"),
]

DEFAULT_SETTINGS = {
    "voice_profile": "velvet",
    "rate": 50,
    "rate_boost": False,
    "pitch": 50,
    "inflection": 50,
    "volume": 100,
    "enable_emojis": True,
    "number_mode": "auto",
}


def get_settings_path() -> str:
    try:
        import globalVars
        cfg_dir = getattr(globalVars.appArgs, "configPath", None)
        if cfg_dir:
            return os.path.join(cfg_dir, "ailin_settings.json")
    except Exception:
        pass
    appdata = os.environ.get("APPDATA") or os.path.expanduser("~")
    nvda_dir = os.path.join(appdata, "nvda")
    os.makedirs(nvda_dir, exist_ok=True)
    return os.path.join(nvda_dir, "ailin_settings.json")


def default_settings() -> dict:
    return copy.deepcopy(DEFAULT_SETTINGS)


def _clamp_int(val, lo: int, hi: int, fallback: int) -> int:
    try:
        return max(lo, min(hi, int(val)))
    except Exception:
        return fallback


def normalize_settings(raw: dict) -> dict:
    out = default_settings()
    if not isinstance(raw, dict):
        return out

    src = raw
    if isinstance(raw.get("voices"), dict):
        for key in ("ailin", "ailin2"):
            if isinstance(raw["voices"].get(key), dict):
                src = {**raw["voices"][key], **raw}
                break

    out["rate"] = _clamp_int(src.get("rate"), 0, 100, out["rate"])
    out["rate_boost"] = bool(src.get("rate_boost", out["rate_boost"]))
    out["pitch"] = _clamp_int(src.get("pitch"), 0, 100, out["pitch"])
    out["inflection"] = _clamp_int(src.get("inflection"), 0, 100, out["inflection"])
    out["volume"] = _clamp_int(src.get("volume"), 0, 100, out["volume"])
    out["enable_emojis"] = bool(src.get("enable_emojis", out["enable_emojis"]))

    vp = str(src.get("voice_profile", out["voice_profile"])).strip().lower()
    out["voice_profile"] = vp if vp in VALID_VOICE_KEYS else "velvet"

    nm = str(src.get("number_mode", out["number_mode"]))
    out["number_mode"] = nm if nm in ("auto", "fa", "en") else "auto"
    return out


def load_settings() -> dict:
    path = get_settings_path()
    if not os.path.isfile(path):
        # Migrate legacy settings file name seamlessly if present
        legacy = os.path.join(os.path.dirname(path), "ailin2_settings.json")
        if os.path.isfile(legacy):
            path = legacy
    try:
        with open(path, "r", encoding="utf-8") as f:
            raw = json.load(f)
        return normalize_settings(raw)
    except Exception:
        return default_settings()


def save_settings(cfg: dict) -> None:
    path = get_settings_path()
    norm = normalize_settings(cfg)
    try:
        os.makedirs(os.path.dirname(path), exist_ok=True)
        with open(path, "w", encoding="utf-8") as f:
            json.dump(norm, f, ensure_ascii=False, indent=2)
    except Exception:
        pass
