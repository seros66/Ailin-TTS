"""Pure-ctypes ONNX Runtime C API wrapper + x64 out-of-proc bridge for Ailin 2."""

import array
import ctypes
from ctypes import wintypes
import os
import struct
import subprocess


ONNX_TENSOR_ELEMENT_DATA_TYPE_FLOAT = 1
ONNX_TENSOR_ELEMENT_DATA_TYPE_INT64 = 7

ORT_LOGGING_LEVEL_ERROR = 3
ORT_ENABLE_ALL = 99
ORT_ARENA_ALLOCATOR = 1
ORT_MEM_TYPE_DEFAULT = 0

_JOB_OBJECT_EXTENDED_LIMIT_INFORMATION = 9
_JOB_OBJECT_LIMIT_KILL_ON_JOB_CLOSE = 0x2000


class _JOBOBJECT_BASIC_LIMIT_INFORMATION(ctypes.Structure):
    _fields_ = [
        ("PerProcessUserTimeLimit", ctypes.c_int64),
        ("PerJobUserTimeLimit", ctypes.c_int64),
        ("LimitFlags", ctypes.c_uint32),
        ("MinimumWorkingSetSize", ctypes.c_size_t),
        ("MaximumWorkingSetSize", ctypes.c_size_t),
        ("ActiveProcessLimit", ctypes.c_uint32),
        ("Affinity", ctypes.c_size_t),
        ("PriorityClass", ctypes.c_uint32),
        ("SchedulingClass", ctypes.c_uint32),
    ]


class _IO_COUNTERS(ctypes.Structure):
    _fields_ = [
        ("ReadOperationCount", ctypes.c_uint64),
        ("WriteOperationCount", ctypes.c_uint64),
        ("OtherOperationCount", ctypes.c_uint64),
        ("ReadTransferCount", ctypes.c_uint64),
        ("WriteTransferCount", ctypes.c_uint64),
        ("OtherTransferCount", ctypes.c_uint64),
    ]


class _JOBOBJECT_EXTENDED_LIMIT_INFORMATION(ctypes.Structure):
    _fields_ = [
        ("BasicLimitInformation", _JOBOBJECT_BASIC_LIMIT_INFORMATION),
        ("IoInfo", _IO_COUNTERS),
        ("ProcessMemoryLimit", ctypes.c_size_t),
        ("JobMemoryLimit", ctypes.c_size_t),
        ("PeakProcessMemoryUsed", ctypes.c_size_t),
        ("PeakJobMemoryUsed", ctypes.c_size_t),
    ]


class _OrtApiBase(ctypes.Structure):
    _fields_ = [
        ("GetApi", ctypes.CFUNCTYPE(ctypes.c_void_p, ctypes.c_uint32)),
        ("GetVersionString", ctypes.CFUNCTYPE(ctypes.c_char_p)),
    ]


def is_64bit_os() -> bool:
    if struct.calcsize("P") * 8 == 64:
        return True
    try:
        k32 = ctypes.windll.kernel32
        k32.GetCurrentProcess.restype = ctypes.c_void_p
        k32.IsWow64Process.argtypes = [ctypes.c_void_p, ctypes.POINTER(wintypes.BOOL)]
        k32.IsWow64Process.restype = wintypes.BOOL
        wow = wintypes.BOOL(0)
        if k32.IsWow64Process(k32.GetCurrentProcess(), ctypes.byref(wow)):
            return bool(wow.value)
    except Exception:
        pass
    return False


def get_arch_bin_dir(base_dir: str) -> str:
    is_64 = struct.calcsize("P") * 8 == 64
    return os.path.join(base_dir, "bin", "x64" if is_64 else "x86")


def get_dsp_dll_path(base_dir: str) -> str:
    return os.path.join(get_arch_bin_dir(base_dir), "ailin2_dsp.dll")


class OrtRuntime:
    """Minimal, thread-safe wrapper around ONNX Runtime C API v17+."""

    def __init__(self, bin_dir: str):
        if hasattr(os, "add_dll_directory"):
            self._dll_dir_handle = os.add_dll_directory(bin_dir)
        else:
            self._dll_dir_handle = None
        dll_path = os.path.join(bin_dir, "onnxruntime.dll")
        self._dll = ctypes.CDLL(dll_path)
        self._dll.OrtGetApiBase.restype = ctypes.POINTER(_OrtApiBase)
        base = self._dll.OrtGetApiBase().contents
        api_ptr = base.GetApi(17) or base.GetApi(14)
        if not api_ptr:
            raise RuntimeError("Failed to obtain OrtApi from onnxruntime.dll")

        vt = (ctypes.c_void_p * 140).from_address(api_ptr)
        c_void_p = ctypes.c_void_p
        c_int = ctypes.c_int
        c_int64 = ctypes.c_int64
        c_size_t = ctypes.c_size_t
        c_char_p = ctypes.c_char_p
        c_wchar_p = ctypes.c_wchar_p
        PTR = ctypes.POINTER
        FN = ctypes.WINFUNCTYPE

        self._GetErrorMessage = FN(c_char_p, c_void_p)(vt[2])
        self._CreateEnv = FN(c_void_p, c_int, c_char_p, PTR(c_void_p))(vt[3])
        self._CreateSession = FN(c_void_p, c_void_p, c_wchar_p, c_void_p, PTR(c_void_p))(vt[7])
        self._Run = FN(
            c_void_p, c_void_p, c_void_p, PTR(c_char_p), PTR(c_void_p),
            c_size_t, PTR(c_char_p), c_size_t, PTR(c_void_p),
        )(vt[9])
        self._CreateSessionOptions = FN(c_void_p, PTR(c_void_p))(vt[10])
        self._SetGraphOpt = FN(c_void_p, c_void_p, c_int)(vt[23])
        self._SetIntraOp = FN(c_void_p, c_void_p, c_int)(vt[24])
        self._SetInterOp = FN(c_void_p, c_void_p, c_int)(vt[25])
        self._CreateTensorWithData = FN(
            c_void_p, c_void_p, c_void_p, c_size_t, PTR(c_int64), c_size_t, c_int, PTR(c_void_p),
        )(vt[49])
        self._GetTensorMutableData = FN(c_void_p, c_void_p, PTR(c_void_p))(vt[51])
        self._GetDimensionsCount = FN(c_void_p, c_void_p, PTR(c_size_t))(vt[61])
        self._GetDimensions = FN(c_void_p, c_void_p, PTR(c_int64), c_size_t)(vt[62])
        self._GetTensorTypeAndShape = FN(c_void_p, c_void_p, PTR(c_void_p))(vt[65])
        self._CreateCpuMemoryInfo = FN(c_void_p, c_int, c_int, PTR(c_void_p))(vt[69])
        self._ReleaseEnv = FN(None, c_void_p)(vt[92])
        self._ReleaseStatus = FN(None, c_void_p)(vt[93])
        self._ReleaseMemoryInfo = FN(None, c_void_p)(vt[94])
        self._ReleaseSession = FN(None, c_void_p)(vt[95])
        self._ReleaseValue = FN(None, c_void_p)(vt[96])
        self._ReleaseTensorTypeAndShapeInfo = FN(None, c_void_p)(vt[99])
        self._ReleaseSessionOptions = FN(None, c_void_p)(vt[100])
        self._AddSessionConfigEntry = FN(c_void_p, c_void_p, c_char_p, c_char_p)(vt[130])

        self._env = c_void_p()
        self._check(self._CreateEnv(ORT_LOGGING_LEVEL_ERROR, b"ailin2", ctypes.byref(self._env)))
        self._mem = c_void_p()
        self._check(self._CreateCpuMemoryInfo(ORT_ARENA_ALLOCATOR, ORT_MEM_TYPE_DEFAULT, ctypes.byref(self._mem)))

    def _check(self, status):
        if status:
            msg = self._GetErrorMessage(status).decode("utf-8", "replace")
            self._ReleaseStatus(status)
            raise RuntimeError(f"ONNX Runtime error: {msg}")

    def create_session(self, model_path: str, intra_threads: int = 2, allow_spinning: bool = False):
        opts = ctypes.c_void_p()
        self._check(self._CreateSessionOptions(ctypes.byref(opts)))
        try:
            self._check(self._SetIntraOp(opts, intra_threads))
            self._check(self._SetInterOp(opts, 1))
            self._check(self._SetGraphOpt(opts, ORT_ENABLE_ALL))
            if self._AddSessionConfigEntry:
                for k, v in (
                    (b"session.intra_op.allow_spinning", b"1" if allow_spinning else b"0"),
                    (b"session.inter_op.allow_spinning", b"0"),
                    (b"session.set_denormal_as_zero", b"1"),
                ):
                    st = self._AddSessionConfigEntry(opts, k, v)
                    if st:
                        self._ReleaseStatus(st)
            sess = ctypes.c_void_p()
            self._check(self._CreateSession(self._env, model_path, opts, ctypes.byref(sess)))
            return sess
        finally:
            self._ReleaseSessionOptions(opts)

    def release_session(self, sess):
        if sess:
            self._ReleaseSession(sess)

    def make_int64_tensor(self, values, shape):
        n = len(values)
        buf = (ctypes.c_int64 * n)(*values)
        sh = (ctypes.c_int64 * len(shape))(*shape)
        val = ctypes.c_void_p()
        self._check(self._CreateTensorWithData(
            self._mem, ctypes.cast(buf, ctypes.c_void_p), ctypes.sizeof(buf),
            sh, len(shape), ONNX_TENSOR_ELEMENT_DATA_TYPE_INT64, ctypes.byref(val),
        ))
        return val, buf, sh

    def make_float32_tensor(self, values, shape):
        n = len(values)
        buf = (ctypes.c_float * max(1, n))(*values) if n > 0 else (ctypes.c_float * 1)()
        sh = (ctypes.c_int64 * len(shape))(*shape)
        val = ctypes.c_void_p()
        self._check(self._CreateTensorWithData(
            self._mem, ctypes.cast(buf, ctypes.c_void_p), n * ctypes.sizeof(ctypes.c_float),
            sh, len(shape), ONNX_TENSOR_ELEMENT_DATA_TYPE_FLOAT, ctypes.byref(val),
        ))
        return val, buf, sh

    def run(self, sess, input_names, input_values, output_names):
        n_in, n_out = len(input_names), len(output_names)
        in_n = (ctypes.c_char_p * n_in)(*input_names)
        in_v = (ctypes.c_void_p * n_in)(*input_values)
        out_n = (ctypes.c_char_p * n_out)(*output_names)
        out_v = (ctypes.c_void_p * n_out)()
        self._check(self._Run(sess, None, in_n, in_v, n_in, out_n, n_out, out_v))
        return [out_v[i] for i in range(n_out)]

    def release_value(self, val):
        if val:
            self._ReleaseValue(val)

    def get_float_tensor_info(self, val):
        ti = ctypes.c_void_p()
        self._check(self._GetTensorTypeAndShape(val, ctypes.byref(ti)))
        try:
            nd = ctypes.c_size_t()
            self._check(self._GetDimensionsCount(ti, ctypes.byref(nd)))
            dims = (ctypes.c_int64 * nd.value)()
            self._check(self._GetDimensions(ti, dims, nd.value))
            shape = [int(dims[i]) for i in range(nd.value)]
        finally:
            self._ReleaseTensorTypeAndShapeInfo(ti)
        total = 1
        for d in shape:
            total *= d
        data_ptr = ctypes.c_void_p()
        self._check(self._GetTensorMutableData(val, ctypes.byref(data_ptr)))
        return shape, total, data_ptr.value

    def read_float_array(self, val):
        shape, total, addr = self.get_float_tensor_info(val)
        if total <= 0 or not addr:
            return shape, array.array("f")
        arr = array.array("f")
        arr.frombytes(ctypes.string_at(addr, total * 4))
        return shape, arr

    def read_int64_scalar(self, val) -> int:
        data_ptr = ctypes.c_void_p()
        self._check(self._GetTensorMutableData(val, ctypes.byref(data_ptr)))
        if not data_ptr.value:
            return 1
        return int(ctypes.c_int64.from_address(data_ptr.value).value)

    def close(self):
        if getattr(self, "_mem", None):
            self._ReleaseMemoryInfo(self._mem)
            self._mem = None
        if getattr(self, "_env", None):
            self._ReleaseEnv(self._env)
            self._env = None
        if getattr(self, "_dll_dir_handle", None):
            try:
                self._dll_dir_handle.close()
            except Exception:
                pass
            self._dll_dir_handle = None


class OrtX64Bridge:
    """Out-of-process 64-bit ONNX Runtime + native C++ DSP worker."""

    def __init__(self, base_dir: str, fa_dir: str, tts_threads: int = 2):
        x64_dir = os.path.join(base_dir, "bin", "x64")
        exe_path = os.path.join(x64_dir, "ailin2_ort_x64.exe")
        ort_path = os.path.join(x64_dir, "onnxruntime.dll")
        if not (is_64bit_os() and os.path.isfile(exe_path) and os.path.isfile(ort_path)):
            raise RuntimeError("Ailin x64 ORT bridge unavailable")

        k32 = ctypes.windll.kernel32
        k32.CreateJobObjectW.argtypes = [ctypes.c_void_p, ctypes.c_wchar_p]
        k32.CreateJobObjectW.restype = ctypes.c_void_p
        k32.SetInformationJobObject.argtypes = [ctypes.c_void_p, ctypes.c_int, ctypes.c_void_p, ctypes.c_uint32]
        k32.SetInformationJobObject.restype = wintypes.BOOL
        k32.AssignProcessToJobObject.argtypes = [ctypes.c_void_p, ctypes.c_void_p]
        k32.AssignProcessToJobObject.restype = wintypes.BOOL
        k32.CreateEventW.argtypes = [ctypes.c_void_p, wintypes.BOOL, wintypes.BOOL, ctypes.c_wchar_p]
        k32.CreateEventW.restype = ctypes.c_void_p
        k32.SetEvent.argtypes = [ctypes.c_void_p]
        k32.SetEvent.restype = wintypes.BOOL
        k32.ResetEvent.argtypes = [ctypes.c_void_p]
        k32.ResetEvent.restype = wintypes.BOOL
        k32.CloseHandle.argtypes = [ctypes.c_void_p]
        k32.CloseHandle.restype = wintypes.BOOL

        self._k32 = k32
        self._job = None
        self._cancel_evt = None
        self._proc = None

        job = k32.CreateJobObjectW(None, None)
        if job:
            info = _JOBOBJECT_EXTENDED_LIMIT_INFORMATION()
            info.BasicLimitInformation.LimitFlags = _JOB_OBJECT_LIMIT_KILL_ON_JOB_CLOSE
            if k32.SetInformationJobObject(
                job, _JOB_OBJECT_EXTENDED_LIMIT_INFORMATION, ctypes.byref(info), ctypes.sizeof(info),
            ):
                self._job = job
            else:
                k32.CloseHandle(job)

        evt_name = f"Local\\Ailin2OrtCancel_{os.getpid()}_{id(self)}"
        self._cancel_evt = k32.CreateEventW(None, True, False, evt_name)

        si = subprocess.STARTUPINFO()
        si.dwFlags |= subprocess.STARTF_USESHOWWINDOW
        si.wShowWindow = subprocess.SW_HIDE
        creationflags = getattr(subprocess, "CREATE_NO_WINDOW", 0x08000000)

        self._proc = subprocess.Popen(
            [exe_path],
            stdin=subprocess.PIPE,
            stdout=subprocess.PIPE,
            stderr=subprocess.DEVNULL,
            cwd=x64_dir,
            startupinfo=si,
            creationflags=creationflags,
            bufsize=0,
        )
        if self._job and self._proc._handle:
            k32.AssignProcessToJobObject(self._job, ctypes.c_void_p(int(self._proc._handle)))

        try:
            fa_b = fa_dir.encode("utf-8")
            evt_b = evt_name.encode("utf-8")
            pkt = (
                b"I"
                + struct.pack("<I", len(fa_b))
                + fa_b
                + struct.pack("<I", len(evt_b))
                + evt_b
                + struct.pack("<i", int(tts_threads))
            )
            self._proc.stdin.write(pkt)
            self._proc.stdin.flush()
            st = self._read_exact(1)[0]
            if st != 0:
                msg_len = struct.unpack("<I", self._read_exact(4))[0]
                msg = self._read_exact(msg_len).decode("utf-8", "replace") if msg_len else "Init error"
                raise RuntimeError(f"ailin2_ort_x64 init failed: {msg}")
        except Exception:
            self.close()
            raise

    def _read_exact(self, n: int) -> bytes:
        buf = bytearray()
        while len(buf) < n:
            chunk = self._proc.stdout.read(n - len(buf))
            if not chunk:
                raise EOFError("ailin2_ort_x64 pipe closed")
            buf.extend(chunk)
        return bytes(buf)

    def set_cancel(self):
        if self._cancel_evt:
            self._k32.SetEvent(self._cancel_evt)

    def clear_cancel(self):
        if self._cancel_evt:
            self._k32.ResetEvent(self._cancel_evt)

    def run_g2p(self, in_ids) -> tuple[bool, list[int]]:
        n = len(in_ids)
        pkt = struct.pack(f"<BI{n}q", ord("G"), n, *in_ids)
        self._proc.stdin.write(pkt)
        self._proc.stdin.flush()
        st = self._read_exact(1)[0]
        if st == 2:
            return False, []
        if st != 0:
            msg_len = struct.unpack("<I", self._read_exact(4))[0]
            msg = self._read_exact(msg_len).decode("utf-8", "replace") if msg_len else "G2P error"
            raise RuntimeError(msg)
        n_out = struct.unpack("<I", self._read_exact(4))[0]
        if n_out == 0:
            return True, []
        raw = self._read_exact(n_out * 4)
        return True, list(struct.unpack(f"<{n_out}i", raw))

    def run_espeak_ipa(self, text: str) -> str:
        b = text.encode("utf-8")
        pkt = b"E" + struct.pack("<I", len(b)) + b
        self._proc.stdin.write(pkt)
        self._proc.stdin.flush()
        st = self._read_exact(1)[0]
        if st != 0:
            msg_len = struct.unpack("<I", self._read_exact(4))[0]
            if msg_len:
                _ = self._read_exact(msg_len)
            return ""
        out_len = struct.unpack("<I", self._read_exact(4))[0]
        if out_len == 0:
            return ""
        return self._read_exact(out_len).decode("utf-8", "replace")

    def run_batch_stereo_pcm(
        self,
        spans,
        sonic_speed: float,
        sonic_pitch: float,
        volume: float,
        is_char_mode: bool,
        profile: int = 0,
    ) -> tuple[bool, bytes]:
        """spans: list of (tokens, stress, is_en, voice_id, neural_speed, pitch_shift, pitch_range)"""
        parts = [
            struct.pack(
                "<BIifffi",
                ord("V"),
                len(spans),
                int(profile),
                float(sonic_speed),
                float(sonic_pitch),
                float(volume),
                1 if is_char_mode else 0,
            )
        ]
        for tokens, stress, is_en, voice_id, neural_speed, pitch_shift, pitch_range in spans:
            n = len(tokens)
            parts.append(
                struct.pack(
                    "<Iiifff",
                    n,
                    1 if is_en else 0,
                    int(voice_id),
                    float(neural_speed),
                    float(pitch_shift),
                    float(pitch_range),
                )
            )
            if n > 0:
                parts.append(struct.pack(f"<{n}q{n}q", *tokens, *stress))

        self._proc.stdin.write(b"".join(parts))
        self._proc.stdin.flush()
        st = self._read_exact(1)[0]
        if st == 2:
            return False, b""
        if st != 0:
            msg_len = struct.unpack("<I", self._read_exact(4))[0]
            msg = self._read_exact(msg_len).decode("utf-8", "replace") if msg_len else "TTS batch error"
            raise RuntimeError(msg)
        pcm_len = struct.unpack("<I", self._read_exact(4))[0]
        if pcm_len == 0:
            return True, b""
        return True, self._read_exact(pcm_len)

    def close(self):
        proc = getattr(self, "_proc", None)
        self._proc = None
        if proc is not None:
            try:
                if proc.poll() is None and proc.stdin:
                    proc.stdin.write(b"Q")
                    proc.stdin.flush()
                    proc.wait(timeout=0.5)
            except Exception:
                pass
            try:
                if proc.poll() is None:
                    proc.terminate()
                    proc.wait(timeout=0.5)
            except Exception:
                pass
            for s in (proc.stdin, proc.stdout):
                try:
                    if s:
                        s.close()
                except Exception:
                    pass
        if getattr(self, "_cancel_evt", None):
            self._k32.CloseHandle(self._cancel_evt)
            self._cancel_evt = None
        if getattr(self, "_job", None):
            self._k32.CloseHandle(self._job)
            self._job = None
