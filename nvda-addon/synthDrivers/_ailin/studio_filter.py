"""C++ ailin2_dsp.dll wrapper for Voice #5 stereo studio mastering (with minimal fallback)."""

import array
import ctypes
import os

from . import ort_ctypes


_DSP_DLL = None
_DSP_CHECKED = False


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
            dll.ailin2_clean_span_profile.argtypes = [
                ctypes.POINTER(ctypes.c_float),
                ctypes.c_int,
                ctypes.c_int,
                ctypes.c_int,
                ctypes.c_int,
                ctypes.POINTER(ctypes.c_int),
                ctypes.POINTER(ctypes.c_int),
            ]
            dll.ailin2_clean_span_profile.restype = None
            dll.ailin2_master_max_frames.argtypes = [ctypes.c_int, ctypes.c_float, ctypes.c_float]
            dll.ailin2_master_max_frames.restype = ctypes.c_int
            dll.ailin2_master_stereo_pcm16_profile.argtypes = [
                ctypes.POINTER(ctypes.c_float),
                ctypes.c_int,
                ctypes.c_int,
                ctypes.c_float,
                ctypes.c_float,
                ctypes.c_float,
                ctypes.c_int,
                ctypes.c_int,
                ctypes.POINTER(ctypes.c_int16),
                ctypes.c_int,
            ]
            dll.ailin2_master_stereo_pcm16_profile.restype = ctypes.c_int
            _DSP_DLL = dll
    except Exception:
        _DSP_DLL = None
    return _DSP_DLL


def clean_span(samples, sample_rate: int = 24000, is_en: bool = False, profile: int = 0):
    n = len(samples)
    if n < 256:
        return list(samples)
    dll = _load_dsp()
    if dll is not None:
        arr = samples if isinstance(samples, array.array) and samples.typecode == "f" else array.array("f", samples)
        ptr = (ctypes.c_float * n).from_buffer(arr)
        s0 = ctypes.c_int(0)
        slen = ctypes.c_int(n)
        dll.ailin2_clean_span_profile(ptr, n, int(sample_rate), 1 if is_en else 0, int(profile), ctypes.byref(s0), ctypes.byref(slen))
        return list(arr[s0.value : s0.value + slen.value])
    return list(samples)


def master_stereo_pcm16(
    mono_samples,
    sample_rate: int = 24000,
    speed: float = 1.0,
    pitch: float = 1.0,
    volume: float = 1.0,
    is_char_mode: bool = False,
    profile: int = 0,
) -> bytes:
    n = len(mono_samples)
    if n <= 0:
        return b""
    dll = _load_dsp()
    if dll is not None:
        arr = mono_samples if isinstance(mono_samples, array.array) and mono_samples.typecode == "f" else array.array("f", mono_samples)
        ptr = (ctypes.c_float * n).from_buffer(arr)
        max_frames = int(dll.ailin2_master_max_frames(n, float(speed), float(pitch)))
        out_arr = array.array("h", [0]) * (max_frames * 2)
        out_ptr = (ctypes.c_int16 * (max_frames * 2)).from_buffer(out_arr)
        frames = int(dll.ailin2_master_stereo_pcm16_profile(
            ptr, n, int(sample_rate), float(speed), float(pitch), float(volume),
            1 if is_char_mode else 0, int(profile), out_ptr, max_frames,
        ))
        if frames <= 0:
            return b""
        return memoryview(out_arr)[: frames * 2].tobytes()
    # Stereo fallback
    pcm = array.array("h")
    for s in mono_samples:
        v = max(-32768, min(32767, int(s * volume * 32767.0)))
        pcm.append(v)
        pcm.append(v)
    return pcm.tobytes()
