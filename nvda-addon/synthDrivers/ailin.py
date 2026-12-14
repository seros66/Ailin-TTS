"""NVDA SynthDriver for Ailin (آیلین) — 5-Voice Bilingual Persian & English Neural TTS."""

from collections import OrderedDict
import copy
import os
import queue
import sys
import threading

_HERE = os.path.dirname(os.path.abspath(__file__))
if _HERE not in sys.path:
    sys.path.insert(0, _HERE)

import config
from logHandler import log
import nvwave
from speech.commands import (
    BreakCommand,
    CharacterModeCommand,
    IndexCommand,
    LangChangeCommand,
    PitchCommand,
    RateCommand,
    VolumeCommand,
)
from synthDriverHandler import SynthDriver, VoiceInfo, synthDoneSpeaking, synthIndexReached

from _ailin import ava_engine
from _ailin import ava_settings
from _ailin import persian_normalizer


class AilinSynthDriver(SynthDriver):
    name = "ailin"
    description = "آیلین (Ailin - فارسی و انگلیسی)"

    supportedSettings = (
        SynthDriver.VoiceSetting(),
        SynthDriver.RateSetting(),
        SynthDriver.RateBoostSetting(),
        SynthDriver.PitchSetting(),
        SynthDriver.InflectionSetting(),
        SynthDriver.VolumeSetting(),
    )

    supportedCommands = {
        IndexCommand,
        CharacterModeCommand,
        LangChangeCommand,
        BreakCommand,
        PitchCommand,
        RateCommand,
        VolumeCommand,
    }

    supportedNotifications = {synthIndexReached, synthDoneSpeaking}

    @classmethod
    def check(cls):
        base = os.path.join(os.path.dirname(__file__), "_ailin")
        fa_ok = os.path.isfile(os.path.join(base, "models", "fa", "tiny-ava-v2.onnx"))
        en_ok = os.path.isfile(os.path.join(base, "models", "en", "lexicon_en.tsv"))
        return fa_ok and en_ok

    def __init__(self):
        super().__init__()
        self._base_dir = os.path.join(os.path.dirname(__file__), "_ailin")
        self._engine = ava_engine.AvaEngine(self._base_dir)

        self._cfg_lock = threading.Lock()
        self._ailin_cfg = ava_settings.load_settings()
        self._sync_fields_from_cfg()
        self._paused = False

        self._cancel_gen = 0
        self._gen_lock = threading.Lock()
        self._queue = queue.Queue()
        self._stop_worker = False

        self._player = self._create_player()
        self._worker = threading.Thread(target=self._worker_loop, name="AilinSynthWorker", daemon=True)
        self._worker.start()

        threading.Thread(target=self._prewarm, name="AilinPrewarm", daemon=True).start()

    _VOICE_ID_TO_PROFILE = {
        "fa-ir-ailin-1": "velvet",
        "fa-ir-ailin-velvet": "velvet",
        "fa-ir-ailin2": "velvet",
        "velvet": "velvet",
        "fa-ir-ailin-2": "classic",
        "fa-ir-ailin-classic": "classic",
        "classic": "classic",
        "fa-ir-ailin-3": "legacy",
        "fa-ir-ailin-legacy": "legacy",
        "legacy": "legacy",
        "fa-ir-ailin-4": "ailin4",
        "ailin4": "ailin4",
        "fa-ir-ailin-5": "ailin5",
        "ailin5": "ailin5",
    }
    _PROFILE_TO_VOICE_ID = {
        "velvet": "fa-IR-ailin-1",
        "classic": "fa-IR-ailin-2",
        "legacy": "fa-IR-ailin-3",
        "ailin4": "fa-IR-ailin-4",
        "ailin5": "fa-IR-ailin-5",
    }

    def _sync_fields_from_cfg(self):
        vp = str(self._ailin_cfg.get("voice_profile", "velvet")).lower()
        self._voice = self._PROFILE_TO_VOICE_ID.get(vp, "fa-IR-ailin-1")
        self._rate = int(self._ailin_cfg["rate"])
        self._rate_boost = bool(self._ailin_cfg["rate_boost"])
        self._pitch = int(self._ailin_cfg["pitch"])
        self._inflection = int(self._ailin_cfg["inflection"])
        self._volume = int(self._ailin_cfg["volume"])

    def reload_settings(self):
        with self._cfg_lock:
            self._ailin_cfg = ava_settings.load_settings()
            self._sync_fields_from_cfg()
            try:
                speech_conf = config.conf.get("speech", {})
                if "ailin" in speech_conf:
                    ailin_conf = speech_conf["ailin"]
                    ailin_conf["voice"] = self._voice
                    ailin_conf["rate"] = self._rate
                    ailin_conf["rateBoost"] = self._rate_boost
                    ailin_conf["pitch"] = self._pitch
                    ailin_conf["inflection"] = self._inflection
                    ailin_conf["volume"] = self._volume
            except Exception:
                pass

    def _save_active_field(self, key: str, value):
        with self._cfg_lock:
            if self._ailin_cfg.get(key) != value:
                self._ailin_cfg[key] = value
                ava_settings.save_settings(self._ailin_cfg)

    def _create_player(self):
        try:
            out_dev = config.conf["audio"]["outputDevice"]
        except Exception:
            try:
                out_dev = config.conf["speech"]["outputDevice"]
            except Exception:
                out_dev = "default"
        try:
            return nvwave.WavePlayer(
                channels=2,
                samplesPerSec=ava_engine.SAMPLE_RATE,
                bitsPerSample=16,
                outputDevice=out_dev,
                wantDucking=True,
                purpose=nvwave.AudioPurpose.SPEECH,
            )
        except Exception:
            return nvwave.WavePlayer(
                channels=2,
                samplesPerSec=ava_engine.SAMPLE_RATE,
                bitsPerSample=16,
                outputDevice=out_dev,
                wantDucking=True,
            )

    def _prewarm(self):
        try:
            vp = self._VOICE_ID_TO_PROFILE.get(self._voice.lower(), "velvet")
            self._engine.prewarm(fa_voice=vp, en_voice=vp)
        except Exception:
            log.error("Ailin prewarm failed", exc_info=True)

    @staticmethod
    def _speed_from_rate_pct(rate_pct: int, rate_boost: bool) -> float:
        r = max(0, min(100, int(rate_pct)))
        if r <= 50:
            base = 0.65 + (r / 50.0) * 0.50
        else:
            base = 1.15 + ((r - 50) / 50.0) * 0.85
        if rate_boost:
            base = min(3.50, base * 1.75)
        return base

    def _speed_from_rate(self, rate_pct: int) -> float:
        return self._speed_from_rate_pct(rate_pct, self._rate_boost)

    def _pitch_st_from_pct(self, pitch_pct: int) -> float:
        p = max(0, min(100, int(pitch_pct)))
        return (p - 50) * 0.12

    def _pitch_range_from_inflection(self, inf_pct: int) -> float:
        i = max(0, min(100, int(inf_pct)))
        return 0.70 + (i / 100.0) * 0.70

    def _get_language(self):
        return "fa_IR"

    def _getAvailableVoices(self):
        return OrderedDict([
            ("fa-IR-ailin-1", VoiceInfo("fa-IR-ailin-1", "آیلین یک", "fa_IR")),
            ("fa-IR-ailin-2", VoiceInfo("fa-IR-ailin-2", "آیلین دو", "fa_IR")),
            ("fa-IR-ailin-3", VoiceInfo("fa-IR-ailin-3", "آیلین سه", "fa_IR")),
            ("fa-IR-ailin-4", VoiceInfo("fa-IR-ailin-4", "آیلین چهار", "fa_IR")),
            ("fa-IR-ailin-5", VoiceInfo("fa-IR-ailin-5", "آیلین پنج", "fa_IR")),
        ])

    def _get_voice(self):
        return self._voice

    def _set_voice(self, value):
        prof = self._VOICE_ID_TO_PROFILE.get(str(value or "").strip().lower(), "velvet")
        self._voice = self._PROFILE_TO_VOICE_ID[prof]
        self._save_active_field("voice_profile", prof)

    def _get_rate(self):
        return self._rate

    def _set_rate(self, value):
        v = max(0, min(100, int(value)))
        self._rate = v
        self._save_active_field("rate", v)

    def _get_rateBoost(self):
        return self._rate_boost

    def _set_rateBoost(self, enable):
        v = bool(enable)
        self._rate_boost = v
        self._save_active_field("rate_boost", v)

    def _get_pitch(self):
        return self._pitch

    def _set_pitch(self, value):
        v = max(0, min(100, int(value)))
        self._pitch = v
        self._save_active_field("pitch", v)

    def _get_inflection(self):
        return self._inflection

    def _set_inflection(self, value):
        v = max(0, min(100, int(value)))
        self._inflection = v
        self._save_active_field("inflection", v)

    def _get_volume(self):
        return self._volume

    def _set_volume(self, value):
        v = max(0, min(100, int(value)))
        self._volume = v
        self._save_active_field("volume", v)

    def pause(self, switch):
        self._paused = bool(switch)
        try:
            self._player.pause(self._paused)
        except Exception:
            log.debugWarning("Ailin WavePlayer pause error", exc_info=True)

    def cancel(self):
        with self._gen_lock:
            self._cancel_gen += 1
        self._engine.request_cancel()
        while True:
            try:
                self._queue.get_nowait()
            except queue.Empty:
                break
        try:
            self._player.stop()
        except Exception:
            log.debugWarning("Ailin WavePlayer stop error", exc_info=True)

    def speak(self, speechSequence):
        with self._gen_lock:
            gen = self._cancel_gen
        self._queue.put((gen, list(speechSequence)))

    def _notify_index(self, idx: int, gen: int):
        if gen == self._cancel_gen:
            synthIndexReached.notify(synth=self, index=idx)

    def _worker_loop(self):
        while not self._stop_worker:
            item = self._queue.get()
            if item is None:
                break
            gen, seq = item
            if gen != self._cancel_gen:
                continue
            try:
                self._process_sequence(gen, seq)
            except Exception:
                log.error("Ailin synthesis error", exc_info=True)
            finally:
                if gen == self._cancel_gen:
                    try:
                        self._player.idle()
                    except Exception:
                        pass
                    synthDoneSpeaking.notify(synth=self)

    def _process_sequence(self, gen: int, seq):
        is_cancelled = lambda: self._stop_worker or gen != self._cancel_gen

        with self._cfg_lock:
            cfg = copy.deepcopy(self._ailin_cfg)

        voice_profile = str(cfg.get("voice_profile", "velvet")).lower()
        base_fa_rate = int(cfg["rate"])
        base_fa_pitch = int(cfg["pitch"])
        base_fa_inflection = int(cfg["inflection"])
        base_fa_volume = int(cfg["volume"])
        fa_boost = bool(cfg["rate_boost"])
        enable_emojis = bool(cfg.get("enable_emojis", True))
        number_mode = str(cfg.get("number_mode", "auto"))

        cur_rate = base_fa_rate
        cur_pitch = base_fa_pitch
        cur_volume = base_fa_volume
        cur_inflection = base_fa_inflection
        cur_lang = "FA"
        char_mode = False

        pending_indexes = []
        saw_audio = False

        def flush_text(text_chunk: str):
            nonlocal saw_audio, pending_indexes
            if is_cancelled() or not text_chunk:
                return
            chunks = (
                [text_chunk]
                if char_mode
                else persian_normalizer.split_sentences(
                    text_chunk,
                    max_chunk_chars=220,
                    first_chunk_max=180,
                )
            )
            if not chunks:
                return

            fa_speed = self._speed_from_rate_pct(cur_rate, fa_boost)
            fa_pitch_st = self._pitch_st_from_pct(cur_pitch)
            fa_pitch_range = self._pitch_range_from_inflection(cur_inflection)
            fa_vol = max(0, min(100, cur_volume)) / 100.0

            last_idx = len(chunks) - 1
            for ci, chunk in enumerate(chunks):
                if is_cancelled():
                    return

                is_last = (ci == last_idx)
                has_punct_end = chunk.rstrip()[-1:] in ".!؟?…،,;؛:"

                def _emit_pcm(pcm: bytes):
                    nonlocal saw_audio, pending_indexes
                    if is_cancelled() or not pcm:
                        return
                    on_done = None
                    if pending_indexes:
                        idxs = pending_indexes
                        pending_indexes = []
                        on_done = lambda ids=idxs: [self._notify_index(i, gen) for i in ids]
                    self._player.feed(pcm, onDone=on_done)
                    saw_audio = True

                self._engine.synthesize_chunk_pcm16(
                    raw_text=chunk,
                    speed=fa_speed,
                    pitch_st=fa_pitch_st,
                    pitch_range=fa_pitch_range,
                    volume=fa_vol,
                    fa_voice=voice_profile,
                    en_voice=voice_profile,
                    default_lang=cur_lang,
                    is_char_mode=char_mode,
                    enable_emojis=enable_emojis,
                    number_mode=number_mode,
                    is_cancelled=is_cancelled,
                    on_pcm=_emit_pcm,
                    append_terminal_mark=(is_last or has_punct_end),
                    append_tail_silence=(is_last or has_punct_end),
                )
                if is_cancelled():
                    return

        text_buf = []

        def flush_buf():
            if text_buf:
                combined = "".join(text_buf)
                text_buf.clear()
                flush_text(combined)

        for cmd in seq:
            if is_cancelled():
                return
            if isinstance(cmd, str):
                text_buf.append(cmd)
            elif isinstance(cmd, IndexCommand):
                flush_buf()
                if saw_audio:
                    pending_indexes.append(cmd.index)
                else:
                    self._notify_index(cmd.index, gen)
            elif isinstance(cmd, CharacterModeCommand):
                flush_buf()
                char_mode = bool(cmd.state)
            elif isinstance(cmd, LangChangeCommand):
                flush_buf()
                lang_str = (cmd.lang or "").lower()
                cur_lang = "EN" if lang_str.startswith("en") else "FA"
            elif isinstance(cmd, RateCommand):
                flush_buf()
                cur_rate = int(round(self._rate * cmd.multiplier)) if getattr(cmd, "multiplier", None) is not None else cmd.newValue
            elif isinstance(cmd, PitchCommand):
                flush_buf()
                cur_pitch = int(round(self._pitch * cmd.multiplier)) if getattr(cmd, "multiplier", None) is not None else cmd.newValue
            elif isinstance(cmd, VolumeCommand):
                flush_buf()
                cur_volume = int(round(self._volume * cmd.multiplier)) if getattr(cmd, "multiplier", None) is not None else cmd.newValue
            elif isinstance(cmd, BreakCommand):
                flush_buf()
                if cmd.time > 0:
                    silence_samples = int(ava_engine.SAMPLE_RATE * (min(cmd.time, 2000) / 1000.0))
                    if silence_samples > 0:
                        self._player.feed(b"\x00\x00\x00\x00" * silence_samples)

        flush_buf()
        if pending_indexes and not is_cancelled():
            for idx in pending_indexes:
                self._notify_index(idx, gen)

    def terminate(self):
        self._stop_worker = True
        self.cancel()
        self._queue.put(None)
        if self._worker.is_alive():
            self._worker.join(timeout=2.0)
        try:
            self._player.close()
        except Exception:
            pass
        self._engine.close()


SynthDriver = AilinSynthDriver
