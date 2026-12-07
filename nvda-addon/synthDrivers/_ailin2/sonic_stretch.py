"""Pitch-preserving time stretching (NVDA _sonic / native ailin_dsp.dll / pure-Python WSOLA fallback)."""

import array
import ctypes
import os

from . import ort_ctypes


_SONIC_READY = False
_DSP_DLL = None
_DSP_CHECKED = False


def _ensure_sonic():
    global _SONIC_READY
    from synthDrivers import _sonic
    if not _SONIC_READY:
        _sonic.initialize()
        _SONIC_READY = True
    return _sonic


def _load_dsp():
    global _DSP_DLL, _DSP_CHECKED
    if _DSP_CHECKED:
        return _DSP_DLL
    _DSP_CHECKED = True
    try:
        base_dir = os.path.dirname(os.path.abspath(__file__))
        dll_path = ort_ctypes.get_dsp_dll_path(base_dir)
        if os.path.isfile(dll_path):
            dll = ctypes.CDLL(dll_path)
            dll.ailin_sonic_max_out_samples.argtypes = [ctypes.c_int, ctypes.c_float, ctypes.c_float]
            dll.ailin_sonic_max_out_samples.restype = ctypes.c_int
            dll.ailin_sonic_pcm16.argtypes = [
                ctypes.POINTER(ctypes.c_float),
                ctypes.c_int,
                ctypes.c_int,
                ctypes.c_float,
                ctypes.c_float,
                ctypes.c_float,
                ctypes.POINTER(ctypes.c_int16),
                ctypes.c_int,
            ]
            dll.ailin_sonic_pcm16.restype = ctypes.c_int
            _DSP_DLL = dll
    except Exception:
        _DSP_DLL = None
    return _DSP_DLL


def _float_to_int16_array(samples, volume: float = 1.0):
    if not samples:
        return array.array("h")
    peak = 0.99
    hi = max(samples)
    lo = min(samples)
    max_abs = hi if hi >= -lo else -lo
    scale = (peak / max_abs) if max_abs > peak and max_abs > 0.0 else 1.0
    factor = scale * volume * 32767.0
    if max_abs * scale * volume <= 0.9999:
        return array.array("h", [int(x * factor) for x in samples])
    return array.array(
        "h",
        [32767 if v > 32767 else (-32768 if v < -32768 else v) for v in (int(x * factor) for x in samples)],
    )


def process_audio_to_pcm16(
    samples,
    sample_rate: int = 24000,
    speed: float = 1.0,
    pitch: float = 1.0,
    volume: float = 1.0,
) -> bytes:
    """Apply Sonic time/pitch scaling + peak limiting + volume and return PCM16 little-endian bytes."""
    n = len(samples)
    if n == 0:
        return b""

    dll = _load_dsp()
    if dll is not None:
        arr = samples if isinstance(samples, array.array) and samples.typecode == "f" else array.array("f", samples)
        in_buf = (ctypes.c_float * n).from_buffer(arr)
        max_out = dll.ailin_sonic_max_out_samples(n, float(speed), float(pitch))
        out_arr = array.array("h", [0]) * max_out
        out_buf = (ctypes.c_int16 * max_out).from_buffer(out_arr)
        got = dll.ailin_sonic_pcm16(
            in_buf, n, int(sample_rate),
            float(speed), float(pitch), float(volume),
            out_buf, max_out,
        )
        if got <= 0:
            return b""
        return memoryview(out_arr)[:got].tobytes()

    need_sonic = abs(speed - 1.0) >= 0.02 or abs(pitch - 1.0) >= 0.02
    if need_sonic:
        pcm_arr = _float_to_int16_array(samples, volume=1.0)
        try:
            _sonic = _ensure_sonic()
            stream = _sonic.SonicStream(sampleRate=sample_rate, channels=1)
            stream.speed = float(speed)
            stream.pitch = float(pitch)
            stream.volume = float(volume)
            stream.quality = 0
            c_buf = (ctypes.c_short * n).from_buffer(pcm_arr)
            stream.writeShort(c_buf, n)
            stream.flush()
            if stream.samplesAvailable > 0:
                short_arr = stream.readShort()
                return bytes(short_arr)
            return b""
        except Exception:
            stretched = _wsola_change_speed(samples, sample_rate, speed)
            pcm_arr = _float_to_int16_array(stretched, volume=volume)
            return pcm_arr.tobytes()

    pcm_arr = _float_to_int16_array(samples, volume=volume)
    return pcm_arr.tobytes()


def _find_pitch_period(samples, offset: int, min_p: int, max_p: int) -> int:
    best_p = min_p
    best_diff = 1e30
    p = min_p
    while p <= max_p:
        diff = 0.0
        for i in range(0, p, 2):
            diff += abs(samples[offset + i] - samples[offset + p + i])
        norm = diff / (p // 2 + 1)
        if norm < best_diff:
            best_diff = norm
            best_p = p
        p += 2

    lo = max(min_p, best_p - 2)
    hi = min(max_p, best_p + 2)
    fine_best = best_p
    fine_diff = 1e30
    for cand in range(lo, hi + 1):
        diff = 0.0
        for i in range(cand):
            diff += abs(samples[offset + i] - samples[offset + cand + i])
        norm = diff / cand
        if norm < fine_diff:
            fine_diff = norm
            fine_best = cand
    return fine_best


def _wsola_change_speed(samples, sample_rate: int, factor: float):
    if not samples or abs(factor - 1.0) < 0.02:
        return samples
    min_period = max(32, sample_rate // 420)
    max_period = min(len(samples) // 3, sample_rate // 65)
    if max_period <= min_period or len(samples) < max_period * 3:
        return samples

    out = []
    in_pos = 0
    n = len(samples)
    while in_pos + max_period * 2 < n:
        period = _find_pitch_period(samples, in_pos, min_period, max_period)
        if factor > 1.0:
            skip = max(period, round(period * (factor - 1.0))) if factor >= 2.0 else period
            copy_after = 0 if factor >= 2.0 else max(0, round(period * (2.0 - factor) / (factor - 1.0)))
            if in_pos + skip + period >= n:
                break
            inv_p = 1.0 / period
            for i in range(period):
                w = i * inv_p
                out.append(samples[in_pos + i] * (1.0 - w) + samples[in_pos + skip + i] * w)
            in_pos += period + skip
            safe_copy = min(copy_after, n - in_pos)
            out.extend(samples[in_pos : in_pos + safe_copy])
            in_pos += safe_copy
        else:
            if in_pos + period * 2 >= n:
                break
            copy_after = 0 if factor <= 0.5 else max(0, round(period * (2.0 * factor - 1.0) / (1.0 - factor)))
            out.extend(samples[in_pos : in_pos + period])
            inv_p = 1.0 / period
            for i in range(period):
                w = i * inv_p
                out.append(samples[in_pos + period + i] * (1.0 - w) + samples[in_pos + i] * w)
            in_pos += period
            safe_copy = min(copy_after, n - in_pos)
            out.extend(samples[in_pos : in_pos + safe_copy])
            in_pos += safe_copy
    while in_pos < n:
        out.append(samples[in_pos])
        in_pos += 1
    return out
