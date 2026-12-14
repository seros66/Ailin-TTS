"""Bilingual Persian + English neural TTS engine for Ailin (آیلین) — 5 Studio Voices."""

from collections import OrderedDict
import os
import threading
import time

from . import custom_dict
from . import emoji_mapper
from . import en_phonemizer
from . import fa_lexicon
from . import lang_splitter
from . import ort_ctypes
from . import persian_keyboard
from . import persian_normalizer
from . import persian_phonemes
from . import studio_filter


SAMPLE_RATE = 24000
MAX_G2P_LEN = 256
MAX_TOKENS = 512
MIN_NEURAL_SPEED = 0.75
MAX_NEURAL_SPEED = 1.30

VOICE_PROFILES = {
    "velvet": {
        "profile_id": 0,
        "fa_voice_id": 4,
        "en_voice_id": 5,
        "fa_pitch_st": -2.90,
        "en_pitch_st": -5.00,
        "fa_pitch_range": 0.672,
        "en_pitch_range": 0.595,
    },
    "classic": {
        "profile_id": 1,
        "fa_voice_id": 4,
        "en_voice_id": 5,
        "fa_pitch_st": -0.30,
        "en_pitch_st": -2.55,
        "fa_pitch_range": 1.06,
        "en_pitch_range": 0.86,
    },
    "legacy": {
        "profile_id": 2,
        "fa_voice_id": 6,
        "en_voice_id": 6,
        "fa_pitch_st": 0.00,
        "en_pitch_st": 0.00,
        "fa_pitch_range": 1.02,
        "en_pitch_range": 1.02,
    },
    "ailin4": {
        "profile_id": 3,
        "fa_voice_id": 7,
        "en_voice_id": 7,
        "fa_pitch_st": -1.20,
        "en_pitch_st": -1.60,
        "fa_pitch_range": 0.86,
        "en_pitch_range": 0.86,
    },
    "ailin5": {
        "profile_id": 4,
        "fa_voice_id": 8,
        "en_voice_id": 8,
        "fa_pitch_st": -1.40,
        "en_pitch_st": -1.70,
        "fa_pitch_range": 0.84,
        "en_pitch_range": 0.84,
    },
}


def resolve_voice_profile(voice_name: str):
    key = (voice_name or "velvet").strip().lower()
    if key in ("classic", "ailin2", "fa-ir-ailin2", "fa-ir-ailin-classic", "v1.0", "backup"):
        return "classic", VOICE_PROFILES["classic"]
    if key in ("legacy", "ailin3", "fa-ir-ailin3", "fa-ir-ailin-legacy", "legacy_v1", "v1", "original", "ailin_v1"):
        return "legacy", VOICE_PROFILES["legacy"]
    if key in ("ailin4", "fa-ir-ailin4", "blend4"):
        return "ailin4", VOICE_PROFILES["ailin4"]
    if key in ("ailin5", "fa-ir-ailin5", "parisa_deep"):
        return "ailin5", VOICE_PROFILES["ailin5"]
    return "velvet", VOICE_PROFILES["velvet"]

_PUNCT_SPOKEN_FA = {
    ".": " نقطه ",
    "،": " ویرگول ",
    ",": " ویرگول ",
    "؛": " نقطه ویرگول ",
    ";": " نقطه ویرگول ",
    "؟": " علامت سوال ",
    "?": " علامت سوال ",
    "!": " علامت تعجب ",
    ":": " دو نقطه ",
    "…": " سه نقطه ",
    "-": " خط تیره ",
    "—": " خط تیره ",
    "/": " اسلش ",
    "\\": " بک اسلش ",
    "@": " ات ساین ",
    "#": " هشتگ ",
    "%": " درصد ",
    "٪": " درصد ",
    "+": " به علاوه ",
    "=": " مساوی ",
    "*": " ستاره ",
    "$": " دلار ",
    "&": " اند ",
    "(": " پرانتز باز ",
    ")": " پرانتز بسته ",
    "[": " کروشه باز ",
    "]": " کروشه بسته ",
    "«": " گیومه باز ",
    "»": " گیومه بسته ",
    '"': " گیومه ",
    "{": " آکولاد باز ",
    "}": " آکولاد بسته ",
    "<": " کوچکتر ",
    ">": " بزرگتر ",
    "~": " تیلدا ",
    "^": " توان ",
    "|": " خط عمودی ",
    "`": " بک تیک ",
    "€": " یورو ",
    "£": " پوند ",
    "÷": " تقسیم ",
    "×": " ضرب ",
    "−": " منفی ",
    "±": " مثبت و منفی ",
    "°": " درجه ",
}


class _LruCache:
    def __init__(self, capacity: int):
        self._cap = capacity
        self._data = OrderedDict()

    def get(self, key):
        val = self._data.get(key)
        if val is not None:
            self._data.move_to_end(key)
        return val

    def put(self, key, val):
        if key in self._data:
            self._data.move_to_end(key)
        self._data[key] = val
        if len(self._data) > self._cap:
            self._data.popitem(last=False)

    def clear(self):
        self._data.clear()


_G2P_DEC_INPUTS = [
    b"decoder_input_id",
    b"past_k0", b"past_v0", b"past_k1", b"past_v1",
    b"cross_k0", b"cross_v0", b"cross_k1", b"cross_v1",
]
_G2P_DEC_OUTPUTS = [b"next_id", b"present_k0", b"present_v0", b"present_k1", b"present_v1"]
_G2P_CROSS_OUTPUTS = [b"cross_k0", b"cross_v0", b"cross_k1", b"cross_v1"]


class AvaEngine:
    """Thread-safe bilingual 5-voice TTS engine for Ailin (آیلین)."""

    def __init__(self, base_dir: str):
        self._base_dir = base_dir
        self._lock = threading.RLock()
        self._x64 = None
        self._ort = None
        self._g2p_enc = None
        self._g2p_dec = None
        self._fa_tts = None
        self._fa_lexicon = fa_lexicon.FaLexicon(
            os.path.join(base_dir, "models", "fa", "fa_lexicon.tsv")
        )
        self._emoji_mapper = emoji_mapper.EmojiMapper(
            os.path.join(base_dir, "models", "fa", "fa_emoji.tsv")
        )
        self._en_phonemizer = en_phonemizer.EnglishPhonemizer(
            os.path.join(base_dir, "models", "en", "lexicon_en.tsv")
        )
        self._loaded = False

        self._kb_cache = _LruCache(256)
        self._phrase_cache = _LruCache(512)
        self._g2p_cache = _LruCache(2048)

        self._dict_entries = []
        self._compiled_dict = None
        self._dict_mtime = -1.0
        self._dict_check_ts = 0.0

    def replace_emojis(self, text: str) -> str:
        return self._emoji_mapper.replace_emojis(text)

    def request_cancel(self):
        x64 = self._x64
        if x64 is not None:
            try:
                x64.set_cancel()
            except Exception:
                pass

    def clear_cancel(self):
        x64 = self._x64
        if x64 is not None:
            try:
                x64.clear_cancel()
            except Exception:
                pass

    def ensure_loaded(self, en_voice: str = "ailin2"):
        if self._loaded:
            return
        with self._lock:
            if self._loaded:
                return
            fa_dir = os.path.join(self._base_dir, "models", "fa")
            tts_threads = 2
            g2p_threads = 1

            try:
                self._x64 = ort_ctypes.OrtX64Bridge(self._base_dir, fa_dir, tts_threads=tts_threads)
                self._en_phonemizer.set_espeak_fn(self._x64.run_espeak_ipa)
            except Exception:
                self._x64 = None

            if self._x64 is None:
                bin_dir = ort_ctypes.get_arch_bin_dir(self._base_dir)
                self._ort = ort_ctypes.OrtRuntime(bin_dir)
                self._g2p_enc = self._ort.create_session(
                    os.path.join(fa_dir, "g2p_encoder.onnx"), intra_threads=g2p_threads, allow_spinning=False
                )
                self._g2p_dec = self._ort.create_session(
                    os.path.join(fa_dir, "g2p_decoder.onnx"), intra_threads=g2p_threads, allow_spinning=False
                )
                self._fa_tts = self._ort.create_session(
                    os.path.join(fa_dir, "tiny-ava-v2.onnx"), intra_threads=tts_threads, allow_spinning=False
                )

            self._reload_dictionary_if_changed(force=True)
            self._loaded = True

    def prewarm(self, fa_voice: str = "ailin2", en_voice: str = "ailin2"):
        self.ensure_loaded(en_voice=en_voice)
        try:
            self.synthesize_chunk_pcm16("ا", speed=1.08, fa_voice=fa_voice, en_voice=en_voice)
            self.synthesize_chunk_pcm16("a", speed=1.08, fa_voice=fa_voice, en_voice=en_voice, default_lang="EN", is_char_mode=True)
        except Exception:
            pass

    def _reload_dictionary_if_changed(self, force: bool = False):
        now = time.monotonic()
        if not force and (now - self._dict_check_ts) < 1.0:
            return
        self._dict_check_ts = now
        mtime = custom_dict.get_dictionary_mtime()
        if mtime != self._dict_mtime:
            entries = custom_dict.load_dictionary()
            self._dict_entries = [(e.source, e.replacement) for e in entries if e.source.strip()]
            self._compiled_dict = persian_normalizer.compile_custom_dictionary(self._dict_entries)
            self._dict_mtime = mtime
            self._phrase_cache.clear()
            self._kb_cache.clear()

    def clear_caches(self):
        self._kb_cache.clear()
        self._phrase_cache.clear()
        self._g2p_cache.clear()
        self._dict_check_ts = 0.0

    def _run_g2p_clause(self, clause: str, is_cancelled) -> str:
        cached = self._g2p_cache.get(clause)
        if cached is not None:
            return cached

        in_ids = persian_phonemes.byt5_encode(clause)
        if self._x64 is not None:
            ok, out_ids = self._x64.run_g2p(in_ids)
            if not ok or is_cancelled():
                return ""
            repr1 = persian_phonemes.byt5_decode(out_ids)
            if repr1:
                self._g2p_cache.put(clause, repr1)
            return repr1

        n = len(in_ids)
        t_in, _b1, _s1 = self._ort.make_int64_tensor(in_ids, (1, n))
        t_attn, _b2, _s2 = self._ort.make_int64_tensor([1] * n, (1, n))
        ck0 = cv0 = ck1 = cv1 = None
        try:
            ck0, cv0, ck1, cv1 = self._ort.run(
                self._g2p_enc, [b"input_ids", b"attention_mask"], [t_in, t_attn], _G2P_CROSS_OUTPUTS
            )
        finally:
            self._ort.release_value(t_in)
            self._ort.release_value(t_attn)

        out_ids = []
        t_dec, dec_buf, _ = self._ort.make_int64_tensor([0], (1, 1))
        pk0, _, _ = self._ort.make_float32_tensor((), (1, 6, 0, 64))
        pv0, _, _ = self._ort.make_float32_tensor((), (1, 6, 0, 64))
        pk1, _, _ = self._ort.make_float32_tensor((), (1, 6, 0, 64))
        pv1, _, _ = self._ort.make_float32_tensor((), (1, 6, 0, 64))
        try:
            for _ in range(MAX_G2P_LEN):
                if is_cancelled():
                    return ""
                nxt_val, npk0, npv0, npk1, npv1 = self._ort.run(
                    self._g2p_dec, _G2P_DEC_INPUTS, [t_dec, pk0, pv0, pk1, pv1, ck0, cv0, ck1, cv1], _G2P_DEC_OUTPUTS
                )
                try:
                    nxt = self._ort.read_int64_scalar(nxt_val)
                finally:
                    self._ort.release_value(nxt_val)
                for old_p in (pk0, pv0, pk1, pv1):
                    self._ort.release_value(old_p)
                pk0, pv0, pk1, pv1 = npk0, npv0, npk1, npv1
                if nxt == 1:
                    break
                out_ids.append(nxt)
                dec_buf[0] = nxt
        finally:
            self._ort.release_value(t_dec)
            for t in (pk0, pv0, pk1, pv1, ck0, cv0, ck1, cv1):
                if t is not None:
                    self._ort.release_value(t)

        repr1 = persian_phonemes.byt5_decode(out_ids)
        if repr1:
            self._g2p_cache.put(clause, repr1)
        return repr1

    def _fa_clause_words(self, text: str, is_cancelled):
        return self._fa_lexicon.phonemize_persian_span(
            text,
            lambda sub_clause: self._run_g2p_clause(sub_clause, is_cancelled),
        )

    def _run_batch_stereo(self, spans, sonic_speed: float, volume: float, is_char_mode: bool, is_cancelled, profile: int = 0, force_mono: bool = False) -> bytes:
        if is_cancelled() or not spans:
            return b""
        dsp_flags = (1 if is_char_mode else 0) | (2 if force_mono else 0)
        if self._x64 is not None:
            ok, pcm = self._x64.run_batch_stereo_pcm(
                spans, sonic_speed=sonic_speed, sonic_pitch=1.0, volume=volume, is_char_mode=dsp_flags, profile=profile
            )
            return pcm if (ok and not is_cancelled()) else b""

        # Fallback path via in-proc ORT + studio_filter DLL
        joined = []
        gap = [0.0] * int(0.018 * SAMPLE_RATE)
        for tokens, stress, is_en, voice_id, neural_speed, pitch_shift, pitch_range in spans:
            if is_cancelled() or not tokens:
                continue
            n = len(tokens)
            t_tok, _, _ = self._ort.make_int64_tensor(tokens, (1, n))
            t_str, _, _ = self._ort.make_int64_tensor(stress, (1, n))
            t_voi, _, _ = self._ort.make_int64_tensor([int(voice_id)], (1,))
            t_spd, _, _ = self._ort.make_float32_tensor([float(neural_speed)], (1,))
            t_psh, _, _ = self._ort.make_float32_tensor([float(pitch_shift)], (1,))
            t_prg, _, _ = self._ort.make_float32_tensor([float(pitch_range)], (1,))
            out_val = None
            try:
                (out_val,) = self._ort.run(
                    self._fa_tts,
                    [b"tokens", b"stress", b"voice", b"speed", b"pitch_shift", b"pitch_range"],
                    [t_tok, t_str, t_voi, t_spd, t_psh, t_prg],
                    [b"audio"],
                )
                _, samples = self._ort.read_float_array(out_val)
            finally:
                if out_val is not None:
                    self._ort.release_value(out_val)
                for t in (t_tok, t_str, t_voi, t_spd, t_psh, t_prg):
                    self._ort.release_value(t)
            if samples:
                cleaned = studio_filter.clean_span(samples, SAMPLE_RATE, is_en=bool(is_en), profile=profile)
                if cleaned:
                    if joined:
                        joined.extend(gap)
                    joined.extend(cleaned)
        if not joined or is_cancelled():
            return b""
        return studio_filter.master_stereo_pcm16(
            joined, SAMPLE_RATE, speed=sonic_speed, pitch=1.0, volume=volume, is_char_mode=dsp_flags, profile=profile
        )

    def synthesize_chunk_pcm16(
        self,
        raw_text: str,
        speed: float = 1.08,
        pitch_st: float = 0.0,
        pitch_range: float = 1.0,
        volume: float = 1.0,
        fa_voice: str = "ailin2",
        en_voice: str = "ailin2",
        en_speed: float = None,
        en_pitch_st: float = None,
        en_volume: float = None,
        default_lang: str = "FA",
        is_char_mode: bool = False,
        enable_emojis: bool = True,
        number_mode: str = "auto",
        speak_punc: bool = False,
        is_cancelled=lambda: False,
        on_pcm=None,
        append_terminal_mark: bool = True,
        append_tail_silence: bool = True,
        force_mono: bool = False,
    ) -> bytes:
        self.ensure_loaded(en_voice="ailin2")
        if is_cancelled():
            return b""

        prof_key, prof = resolve_voice_profile(fa_voice)
        prof_id = prof["profile_id"]
        target_speed = max(0.60, min(3.50, float(speed)))
        neural_speed = max(MIN_NEURAL_SPEED, min(MAX_NEURAL_SPEED, target_speed))
        sonic_factor = target_speed / neural_speed
        user_pitch_st = max(-6.0, min(6.0, float(pitch_st)))
        fa_pitch_st = prof["fa_pitch_st"] + user_pitch_st
        en_pitch_st_val = prof["en_pitch_st"] + (user_pitch_st if en_pitch_st is None else max(-6.0, min(6.0, float(en_pitch_st))))
        fa_pr = max(0.40, min(1.40, prof["fa_pitch_range"] * float(pitch_range)))
        en_pr = max(0.40, min(1.40, prof["en_pitch_range"] * float(pitch_range)))
        vol = max(0.0, min(1.0, float(volume)))

        # 1. FAST PATH: Single-character Persian keyboard typing
        kb_repr1 = persian_keyboard.lookup_single_char_repr1(raw_text, default_lang=default_lang)
        if kb_repr1 is not None:
            mono_tag = "M" if force_mono else "S"
            kb_key = f"KB|{prof_key}|{mono_tag}|{raw_text}|{target_speed:.2f}|{fa_pitch_st:.1f}|{fa_pr:.2f}|{vol:.2f}"
            cached = self._kb_cache.get(kb_key)
            if cached is not None:
                if on_pcm is not None:
                    on_pcm(cached)
                return cached
            words = persian_phonemes.repr1_to_words(kb_repr1)
            tok = persian_phonemes.build_token_sequence([(False, words)])
            if tok is None:
                return b""
            with self._lock:
                if is_cancelled():
                    return b""
                self.clear_cancel()
                if is_cancelled():
                    self.request_cancel()
                    return b""
                pcm = self._run_batch_stereo(
                    [(tok[1], tok[2], False, prof["fa_voice_id"], neural_speed, fa_pitch_st * 0.058, fa_pr)],
                    sonic_speed=sonic_factor,
                    volume=vol,
                    is_char_mode=True,
                    is_cancelled=is_cancelled,
                    profile=prof_id,
                    force_mono=force_mono,
                )
            if pcm and not is_cancelled():
                self._kb_cache.put(kb_key, pcm)
                if on_pcm is not None:
                    on_pcm(pcm)
            return pcm if not is_cancelled() else b""

        # 1b. Multi-character spelling mode
        stripped_in = raw_text.strip()
        if (
            is_char_mode
            and len(stripped_in) > 1
            and all(
                c.isspace()
                or persian_keyboard.lookup_single_char_repr1(c, default_lang=default_lang) is not None
                or (c.isascii() and c.isalnum())
                for c in stripped_in
            )
        ):
            need_full = on_pcm is None
            spelled_parts = [] if need_full else None
            gap_samples = int(SAMPLE_RATE * 0.055 / max(1.0, sonic_factor))
            gap_pcm = b"\x00\x00\x00\x00" * gap_samples  # Stereo 4 bytes/frame
            chars = [c for c in stripped_in if not c.isspace()]
            for ci, ch in enumerate(chars):
                if is_cancelled():
                    return b""
                cpcm = self.synthesize_chunk_pcm16(
                    raw_text=ch,
                    speed=speed,
                    pitch_st=pitch_st,
                    pitch_range=pitch_range,
                    volume=volume,
                    fa_voice=prof_key,
                    en_voice=prof_key,
                    default_lang=default_lang,
                    is_char_mode=True,
                    enable_emojis=False,
                    number_mode=number_mode,
                    speak_punc=speak_punc,
                    is_cancelled=is_cancelled,
                    on_pcm=on_pcm,
                    force_mono=force_mono,
                )
                if cpcm and not is_cancelled():
                    if spelled_parts is not None:
                        spelled_parts.append(cpcm)
                    if ci < len(chars) - 1 and gap_pcm:
                        if on_pcm is not None:
                            on_pcm(gap_pcm)
                        if spelled_parts is not None:
                            spelled_parts.append(gap_pcm)
            return b"".join(spelled_parts) if spelled_parts else b""

        if speak_punc and raw_text:
            raw_text = "".join(_PUNCT_SPOKEN_FA.get(ch, ch) for ch in raw_text)
        if enable_emojis:
            raw_text = self._emoji_mapper.replace_emojis(raw_text)
        if number_mode == "fa":
            raw_text = raw_text.translate(str.maketrans("0123456789", "۰۱۲۳۴۵۶۷۸۹"))
        elif number_mode == "en":
            raw_text = raw_text.translate(str.maketrans("۰۱۲۳۴۵۶۷۸۹٠١٢٣٤٥٦٧٨٩", "01234567890123456789"))

        stripped_single = raw_text.strip()
        is_single_ascii = is_char_mode and len(stripped_single) == 1 and stripped_single.isascii() and stripped_single.isalnum()
        mono_tag = "M" if force_mono else "S"
        if is_single_ascii:
            kb_en_key = f"KBE|{prof_key}|{mono_tag}|{stripped_single}|{default_lang}|{target_speed:.2f}|{en_pitch_st_val:.1f}|{en_pr:.2f}|{vol:.2f}"
            cached = self._kb_cache.get(kb_en_key)
            if cached is not None:
                if on_pcm is not None:
                    on_pcm(cached)
                return cached

        cleaned_raw = lang_splitter.strip_emojis_and_noise(raw_text)
        if not cleaned_raw:
            return b""

        with self._lock:
            self._reload_dictionary_if_changed()
            compiled_dict = self._compiled_dict

        cache_key = None
        if not is_single_ascii and len(cleaned_raw) <= 60 and not is_char_mode and append_terminal_mark and append_tail_silence:
            cache_key = f"{prof_key}|{mono_tag}|{cleaned_raw}|{default_lang}|{target_speed:.2f}|{fa_pitch_st:.1f}|{fa_pr:.2f}|{vol:.2f}"
            cached = self._phrase_cache.get(cache_key)
            if cached is not None:
                if on_pcm is not None:
                    on_pcm(cached)
                return cached

        with_custom = (
            persian_normalizer.apply_custom_dictionary(cleaned_raw, compiled_dict)
            if compiled_dict is not None
            else cleaned_raw
        )

        norm = persian_normalizer.normalize(with_custom, convert_numbers=True)
        if not norm:
            return b""
        with_mark = norm if (is_char_mode or not append_terminal_mark) else persian_normalizer.ensure_terminal_mark(norm)
        punct_chunks = persian_phonemes.split_punct_chunks(with_mark)

        with self._lock:
            if is_cancelled():
                return b""
            self.clear_cancel()
            if is_cancelled():
                self.request_cancel()
                return b""

            lang_runs = []
            for is_p, piece in punct_chunks:
                if is_cancelled():
                    return b""
                if is_p:
                    if lang_runs:
                        lang_runs[-1][1].append((True, piece))
                    continue
                for sp_lang, sp_text in lang_splitter.split_spans(piece, default_lang=default_lang, already_cleaned=True):
                    if sp_lang == "FA":
                        w = self._fa_clause_words(sp_text, is_cancelled)
                    else:
                        w = self._en_phonemizer.english_to_words(sp_text, is_char_mode=is_char_mode)
                    if is_cancelled():
                        return b""
                    if not w:
                        continue
                    if lang_runs and lang_runs[-1][0] == sp_lang:
                        lang_runs[-1][1].append((False, w))
                    else:
                        lang_runs.append([sp_lang, [(False, w)]])

            batch_jobs = []
            for sp_lang, chunks in lang_runs:
                tok = persian_phonemes.build_token_sequence(chunks)
                if tok is None:
                    continue
                _syms, tids, sids = tok
                if len(tids) > MAX_TOKENS:
                    tids = tids[:MAX_TOKENS]
                    sids = sids[:MAX_TOKENS]
                is_en = (sp_lang != "FA")
                batch_jobs.append((
                    tids,
                    sids,
                    is_en,
                    prof["en_voice_id"] if is_en else prof["fa_voice_id"],
                    neural_speed,
                    (en_pitch_st_val if is_en else fa_pitch_st) * 0.058,
                    en_pr if is_en else fa_pr,
                ))

            if not batch_jobs or is_cancelled():
                return b""

            pcm = self._run_batch_stereo(
                batch_jobs,
                sonic_speed=sonic_factor,
                volume=vol,
                is_char_mode=is_char_mode,
                is_cancelled=is_cancelled,
                profile=prof_id,
                force_mono=force_mono,
            )

        if pcm and not is_cancelled():
            if not is_char_mode and append_tail_silence:
                # 80 ms clean zero-tail so WavePlayer / SAPI5 sinks never clip sentence endings
                pcm = pcm + (b"\x00\x00\x00\x00" * 1920)
            if on_pcm is not None:
                on_pcm(pcm)
            if is_single_ascii:
                self._kb_cache.put(kb_en_key, pcm)
            elif cache_key is not None:
                self._phrase_cache.put(cache_key, pcm)
            return pcm
        return b""

    def close(self):
        with self._lock:
            self._loaded = False
            if self._x64 is not None:
                self._x64.close()
                self._x64 = None
            if self._ort is not None:
                for sess in (self._g2p_enc, self._g2p_dec, self._fa_tts):
                    if sess:
                        self._ort.release_session(sess)
                self._g2p_enc = None
                self._g2p_dec = None
                self._fa_tts = None
                self._ort.close()
                self._ort = None
