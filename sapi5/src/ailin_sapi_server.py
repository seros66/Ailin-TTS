"""Local TCP server for Ailin (آیلین) SAPI 5 TTS Engine (5 Voices, 24 kHz Stereo)."""

from collections import OrderedDict
import array
import ctypes
from ctypes import wintypes
import json
import os
import select
import socket
import struct
import sys
import threading
import time

HERE = os.path.dirname(os.path.abspath(__file__))
if HERE not in sys.path:
    sys.path.insert(0, HERE)

from _ailin import ava_engine
from _ailin import persian_normalizer

HOST = "127.0.0.1"
PORT = 50557
IDLE_TIMEOUT_SEC = 600.0
CACHE_MAX_ITEMS = 512
CACHE_MAX_TEXT_LEN = 80
LEAD_AHEAD_RESUME_SEC = 2.0
PCM_BYTES_PER_SEC = float(ava_engine.SAMPLE_RATE * 4)  # 24 kHz 16-bit Stereo = 96,000 B/s
SERVER_MUTEX_NAME = "Local\\AilinSapi5ServerMutex"
ERROR_ALREADY_EXISTS = 183

_state_lock = threading.Lock()
_job_cond = threading.Condition(_state_lock)
_current_gen = 0
_pending_job = None
_active_conn = None
_active_gen = 0
_shutdown_event = threading.Event()
_engine_ref = [None]

_cache_lock = threading.Lock()
_pcm_cache: OrderedDict = OrderedDict()


class _SECURITY_ATTRIBUTES(ctypes.Structure):
    _fields_ = [
        ("nLength", wintypes.DWORD),
        ("lpSecurityDescriptor", ctypes.c_void_p),
        ("bInheritHandle", wintypes.BOOL),
    ]


def _acquire_single_instance_mutex():
    try:
        k32 = ctypes.windll.kernel32
        adv = ctypes.windll.advapi32
        k32.CreateMutexW.argtypes = [ctypes.c_void_p, wintypes.BOOL, ctypes.c_wchar_p]
        k32.CreateMutexW.restype = ctypes.c_void_p
        k32.GetLastError.argtypes = []
        k32.GetLastError.restype = wintypes.DWORD
        k32.CloseHandle.argtypes = [ctypes.c_void_p]
        k32.CloseHandle.restype = wintypes.BOOL

        # Permissive NULL DACL so Admin installer, UIAccess Narrator, and standard apps share the mutex cleanly
        sa_ptr = None
        sd_buf = ctypes.create_string_buffer(64)
        if adv.InitializeSecurityDescriptor(sd_buf, 1) and adv.SetSecurityDescriptorDacl(sd_buf, True, None, False):
            sa = _SECURITY_ATTRIBUTES(ctypes.sizeof(_SECURITY_ATTRIBUTES), ctypes.addressof(sd_buf), False)
            sa_ptr = ctypes.byref(sa)

        handle = k32.CreateMutexW(sa_ptr, False, SERVER_MUTEX_NAME)
        if handle and k32.GetLastError() == ERROR_ALREADY_EXISTS:
            k32.CloseHandle(handle)
            return None
        return handle
    except Exception:
        return -1


def _release_mutex(handle):
    if handle and handle != -1:
        try:
            ctypes.windll.kernel32.CloseHandle(handle)
        except Exception:
            pass


def _safe_close_socket(sock: socket.socket):
    if sock is None:
        return
    try:
        sock.shutdown(socket.SHUT_RDWR)
    except Exception:
        pass
    try:
        sock.close()
    except Exception:
        pass


def _request_engine_cancel():
    eng = _engine_ref[0]
    if eng is not None:
        eng.request_cancel()


def _speed_from_sapi_rate(rate: int) -> float:
    # SAPI rate is -10..10 (0 = 1.08x default Voice #5 cadence)
    r = max(-10, min(10, int(rate)))
    if r <= 0:
        return 1.08 + (r / 10.0) * 0.43  # -10 -> 0.65x, 0 -> 1.08x
    return 1.08 + (r / 10.0) * 1.22      # +10 -> 2.30x


def _cancel_socket_if_active_or_pending(conn: socket.socket):
    global _current_gen, _active_conn, _pending_job
    stale_pending = None
    with _state_lock:
        if _active_conn is conn:
            _current_gen += 1
            _active_conn = None
            _request_engine_cancel()
        elif _pending_job is not None and _pending_job[1] is conn:
            _current_gen += 1
            stale_pending = _pending_job[1]
            _pending_job = None
    if stale_pending is not None:
        _safe_close_socket(stale_pending)


def _cancel_gen_if_current(gen: int):
    global _current_gen
    with _state_lock:
        if _current_gen == gen:
            _current_gen += 1
            _request_engine_cancel()


def _read_request_line(conn: socket.socket):
    conn.settimeout(0.5)
    conn.setsockopt(socket.IPPROTO_TCP, socket.TCP_NODELAY, 1)
    try:
        conn.setsockopt(socket.SOL_SOCKET, socket.SO_SNDBUF, 65536)
    except OSError:
        pass
    data = bytearray()
    while b"\n" not in data:
        if len(data) > 262144:
            return None
        chunk = conn.recv(4096)
        if not chunk:
            return None
        data.extend(chunk)
    conn.settimeout(None)
    line = bytes(data).split(b"\n", 1)[0].decode("utf-8", errors="replace")
    return json.loads(line)


def _lookup_cache(cache_key_data, voice_profile: str, mono: bool):
    if cache_key_data is None:
        return None, None
    cache_key = (cache_key_data, voice_profile, mono)
    with _cache_lock:
        cached = _pcm_cache.get(cache_key)
        if cached is not None:
            _pcm_cache.move_to_end(cache_key)
    return cache_key, cached


def _stereo_to_mono_pcm16(pcm_stereo: bytes) -> bytes:
    if not pcm_stereo:
        return b""
    arr = array.array("h")
    arr.frombytes(pcm_stereo)
    return arr[::2].tobytes()


def _process_job(engine: ava_engine.AvaEngine, job):
    global _active_conn, _active_gen
    my_gen, conn, segments, cache_key_data, voice_profile, base_rate, base_volume, mono = job

    def is_cancelled() -> bool:
        return _current_gen != my_gen or _shutdown_event.is_set()

    try:
        if is_cancelled():
            return

        cache_key, cached = _lookup_cache(cache_key_data, voice_profile, mono)
        if cached is not None:
            if not is_cancelled():
                conn.sendall(struct.pack("<I", len(cached)) + cached)
            if not is_cancelled():
                conn.sendall(struct.pack("<I", 0))
            return

        bytes_per_sec = float(ava_engine.SAMPLE_RATE * (2 if mono else 4))
        collected = bytearray() if cache_key is not None else None
        t_play_start = None
        sent_audio_sec = 0.0
        chunk_idx = 0
        last_seg_idx = len(segments) - 1

        for seg_idx, (seg_text, seg_char_mode, seg_rate_adj, seg_pitch_adj, seg_vol_pct) in enumerate(segments):
            if is_cancelled():
                break
            prev_char = segments[seg_idx - 1][1] if seg_idx > 0 else False
            if seg_idx > 0 and (seg_char_mode or prev_char):
                zero_frame = b"\x00\x00" if mono else b"\x00\x00\x00\x00"
                gap_pcm = zero_frame * int(ava_engine.SAMPLE_RATE * 0.035)
                if collected is not None:
                    collected.extend(gap_pcm)
                try:
                    conn.sendall(struct.pack("<I", len(gap_pcm)) + gap_pcm)
                    sent_audio_sec += len(gap_pcm) / bytes_per_sec
                except OSError:
                    _cancel_gen_if_current(my_gen)
                    break

            seg_speed = _speed_from_sapi_rate(base_rate + seg_rate_adj)
            seg_pitch_st = max(-6.0, min(6.0, float(seg_pitch_adj) * 0.45))
            seg_vol = max(0, min(100, int(round(base_volume * (seg_vol_pct / 100.0))))) / 100.0

            if seg_char_mode:
                chunks = [seg_text]
                use_emojis = True
            else:
                prepared = engine.replace_emojis(seg_text)
                chunks = persian_normalizer.split_sentences(prepared, max_chunk_chars=220, first_chunk_max=180)
                use_emojis = False

            last_ch_idx = len(chunks) - 1
            for ci, ch in enumerate(chunks):
                if is_cancelled():
                    break

                if chunk_idx >= 2 and t_play_start is not None:
                    while not is_cancelled():
                        ahead = sent_audio_sec - (time.monotonic() - t_play_start)
                        if ahead <= LEAD_AHEAD_RESUME_SEC:
                            break
                        time.sleep(0.025)
                    if is_cancelled():
                        break

                is_last_ch = (ci == last_ch_idx)
                has_punct_end = ch.rstrip()[-1:] in ".!؟?…،,;؛:"
                is_utterance_tail = (seg_idx == last_seg_idx and is_last_ch) or has_punct_end

                def _send_pcm(pcm: bytes):
                    nonlocal t_play_start, sent_audio_sec
                    if not pcm or is_cancelled():
                        return
                    out_pcm = _stereo_to_mono_pcm16(pcm) if mono else pcm
                    if collected is not None:
                        collected.extend(out_pcm)
                    try:
                        conn.sendall(struct.pack("<I", len(out_pcm)) + out_pcm)
                        if t_play_start is None:
                            t_play_start = time.monotonic()
                        sent_audio_sec += len(out_pcm) / bytes_per_sec
                    except OSError:
                        _cancel_gen_if_current(my_gen)

                engine.synthesize_chunk_pcm16(
                    raw_text=ch,
                    speed=seg_speed,
                    pitch_st=seg_pitch_st,
                    pitch_range=1.0,
                    volume=seg_vol,
                    fa_voice=voice_profile,
                    en_voice=voice_profile,
                    default_lang="FA",
                    is_char_mode=seg_char_mode,
                    enable_emojis=use_emojis,
                    number_mode="auto",
                    is_cancelled=is_cancelled,
                    on_pcm=_send_pcm,
                    append_terminal_mark=(is_last_ch or has_punct_end),
                    append_tail_silence=is_utterance_tail,
                    force_mono=mono,
                )
                chunk_idx += 1

        if cache_key is not None and collected and not is_cancelled():
            with _cache_lock:
                _pcm_cache[cache_key] = bytes(collected)
                _pcm_cache.move_to_end(cache_key)
                while len(_pcm_cache) > CACHE_MAX_ITEMS:
                    _pcm_cache.popitem(last=False)

        if not is_cancelled():
            conn.sendall(struct.pack("<I", 0))
    except OSError:
        _cancel_gen_if_current(my_gen)
    except Exception:
        pass
    finally:
        with _state_lock:
            if _active_conn is conn:
                _active_conn = None
            _active_gen = 0
        _safe_close_socket(conn)


def _worker_loop():
    global _pending_job, _active_conn, _active_gen
    engine = ava_engine.AvaEngine(os.path.join(HERE, "_ailin"))
    _engine_ref[0] = engine
    try:
        engine.prewarm(fa_voice="velvet", en_voice="velvet")
    except Exception:
        pass

    try:
        while not _shutdown_event.is_set():
            with _job_cond:
                while _pending_job is None and not _shutdown_event.is_set():
                    _job_cond.wait(timeout=1.0)
                if _shutdown_event.is_set():
                    break
                job = _pending_job
                _pending_job = None
                _active_gen = job[0]
                _active_conn = job[1]

            _process_job(engine, job)
    finally:
        _engine_ref[0] = None
        try:
            engine.close()
        except Exception:
            pass


def _is_client_disconnected(conn: socket.socket) -> bool:
    try:
        peek = conn.recv(1, socket.MSG_PEEK)
        return len(peek) == 0 or peek == b"C"
    except BlockingIOError:
        return False
    except OSError:
        return True


def main():
    global _current_gen, _pending_job

    mutex_handle = _acquire_single_instance_mutex()
    if mutex_handle is None:
        return

    srv = None
    worker = None

    try:
        srv = socket.socket(socket.AF_INET, socket.SOCK_STREAM)
        srv.setsockopt(socket.SOL_SOCKET, socket.SO_REUSEADDR, 1)
        srv.bind((HOST, PORT))
        srv.listen(16)

        worker = threading.Thread(target=_worker_loop, name="AilinSapiWorker", daemon=True)
        worker.start()

        last_activity = time.monotonic()
        while not _shutdown_event.is_set():
            with _state_lock:
                cur_active = _active_conn
                cur_pending_conn = _pending_job[1] if _pending_job is not None else None

            watch_conn = cur_active if cur_active is not None else cur_pending_conn
            if watch_conn is not None:
                last_activity = time.monotonic()

            watch = [srv]
            if watch_conn is not None:
                watch.append(watch_conn)

            timeout = 0.20 if cur_active is not None else (0.05 if cur_pending_conn is not None else 2.0)

            try:
                readable, _, _ = select.select(watch, [], [], timeout)
            except (OSError, ValueError):
                continue

            if not readable:
                if watch_conn is None and (time.monotonic() - last_activity >= IDLE_TIMEOUT_SEC):
                    break
                continue

            if watch_conn is not None and watch_conn in readable:
                if _is_client_disconnected(watch_conn):
                    _cancel_socket_if_active_or_pending(watch_conn)

            if srv not in readable:
                continue

            try:
                conn, _ = srv.accept()
            except OSError:
                break

            last_activity = time.monotonic()
            try:
                req = _read_request_line(conn)
            except Exception:
                req = None

            if not isinstance(req, dict):
                _safe_close_socket(conn)
                continue

            if req.get("cmd") == "shutdown":
                _shutdown_event.set()
                with _job_cond:
                    _current_gen += 1
                    _request_engine_cancel()
                    stale = _pending_job
                    _pending_job = None
                    _job_cond.notify_all()
                if stale is not None:
                    _safe_close_socket(stale[1])
                try:
                    conn.sendall(struct.pack("<I", 0))
                except Exception:
                    pass
                _safe_close_socket(conn)
                break

            segments = []
            raw_segs = req.get("segments")
            if isinstance(raw_segs, list) and raw_segs:
                for item in raw_segs:
                    if not isinstance(item, dict):
                        continue
                    s_raw = item.get("text", "")
                    if not isinstance(s_raw, str):
                        s_raw = str(s_raw)
                    s_char = bool(item.get("char_mode", False)) or (len(s_raw) == 1) or (len(s_raw.strip()) == 1)
                    s_txt = s_raw if s_char else s_raw.strip()
                    if s_txt:
                        segments.append((
                            s_txt,
                            s_char,
                            int(item.get("rate_adj", 0)),
                            int(item.get("pitch_adj", 0)),
                            max(0, min(100, int(item.get("volume", 100)))),
                        ))
            else:
                raw_text = req.get("text", "")
                if not isinstance(raw_text, str):
                    raw_text = str(raw_text)
                is_char_mode = bool(req.get("char_mode", False)) or (len(raw_text) == 1) or (len(raw_text.strip()) == 1)
                text = raw_text if is_char_mode else raw_text.strip()
                if text:
                    segments.append((
                        text,
                        is_char_mode,
                        0,
                        int(req.get("pitch_adj", 0)),
                        100,
                    ))

            if not segments:
                try:
                    conn.sendall(struct.pack("<I", 0))
                except Exception:
                    pass
                _safe_close_socket(conn)
                continue

            base_rate = int(req.get("rate", 0))
            base_volume = max(0, min(100, int(req.get("volume", 100))))
            mono = bool(req.get("mono", False))
            total_len = sum(len(t[0]) for t in segments)
            cache_key_data = (tuple(segments), base_rate, base_volume) if total_len <= CACHE_MAX_TEXT_LEN else None

            raw_vp = str(req.get("voice_profile", "velvet")).lower()
            voice_profile = raw_vp if raw_vp in ("velvet", "classic", "legacy", "ailin4", "ailin5") else "velvet"

            _, cached = _lookup_cache(cache_key_data, voice_profile, mono)
            if cached is not None:
                superseded = None
                with _job_cond:
                    _current_gen += 1
                    _request_engine_cancel()
                    if _pending_job is not None:
                        superseded = _pending_job[1]
                        _pending_job = None
                if superseded is not None:
                    _safe_close_socket(superseded)
                try:
                    conn.settimeout(0.5)
                    conn.sendall(struct.pack("<I", len(cached)) + cached + struct.pack("<I", 0))
                except Exception:
                    pass
                _safe_close_socket(conn)
                continue

            superseded = None
            with _job_cond:
                _current_gen += 1
                gen = _current_gen
                _request_engine_cancel()
                if _pending_job is not None:
                    superseded = _pending_job[1]
                _pending_job = (gen, conn, segments, cache_key_data, voice_profile, base_rate, base_volume, mono)
                _job_cond.notify()

            if superseded is not None:
                _safe_close_socket(superseded)

        _shutdown_event.set()
        with _job_cond:
            _current_gen += 1
            _request_engine_cancel()
            stale = _pending_job
            _pending_job = None
            _job_cond.notify_all()
        if stale is not None:
            _safe_close_socket(stale[1])

        if worker is not None and worker.is_alive():
            worker.join(timeout=3.0)
    finally:
        if srv is not None:
            try:
                srv.close()
            except Exception:
                pass
        _release_mutex(mutex_handle)


if __name__ == "__main__":
    main()
