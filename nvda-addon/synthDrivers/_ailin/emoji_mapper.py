"""Persian emoji-to-text mapper (fa_emoji.tsv) for Ailin TTS."""

import os
import re


class EmojiMapper:
    """Replaces Unicode emojis with their Persian spoken descriptions."""

    def __init__(self, tsv_path: str):
        self._map: dict[str, str] = {}
        self._pattern: re.Pattern[str] | None = None
        if os.path.isfile(tsv_path):
            try:
                with open(tsv_path, "r", encoding="utf-8") as f:
                    for line in f:
                        line = line.strip()
                        if not line or line.startswith("#"):
                            continue
                        parts = line.split("\t", 1)
                        if len(parts) == 2:
                            emoji, desc = parts[0].strip(), parts[1].strip()
                            if emoji and desc:
                                self._map[emoji] = desc
            except OSError:
                pass
        if self._map:
            # Sort longest first so multi-codepoint emojis match before single ones
            keys = sorted(self._map.keys(), key=len, reverse=True)
            self._pattern = re.compile("|".join(re.escape(k) for k in keys))

    def replace_emojis(self, text: str) -> str:
        if not self._pattern or not text:
            return text
        return self._pattern.sub(lambda m: f" {self._map[m.group(0)]} ", text)
