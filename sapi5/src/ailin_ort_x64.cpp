#define WIN32_LEAN_AND_MEAN
#include <windows.h>
#include <fcntl.h>
#include <io.h>
#include <cstdio>
#include <cstdint>
#include <cstring>
#include <string>
#include <vector>
#include <algorithm>
#include "ailin_dsp.h"

namespace {

constexpr int ORT_TENSOR_FLOAT = 1;
constexpr int ORT_TENSOR_INT64 = 7;
constexpr int ORT_LOGGING_LEVEL_ERROR = 3;
constexpr int ORT_ENABLE_ALL = 99;
constexpr int ORT_ARENA_ALLOCATOR = 1;
constexpr int ORT_MEM_TYPE_DEFAULT = 0;
constexpr int MAX_G2P_LEN = 256;
constexpr int kSampleRate = 24000;
constexpr int kWordGapSamples = 240; // 10 ms at 24 kHz for smooth bilingual continuity

struct OrtApiBase {
    const void* (__stdcall *GetApi)(uint32_t version);
    const char* (__stdcall *GetVersionString)(void);
};

struct OrtFn {
    using FnGetErrorMessage = const char* (__stdcall *)(void* status);
    using FnCreateEnv = void* (__stdcall *)(int log_level, const char* logid, void** out);
    using FnCreateSession = void* (__stdcall *)(void* env, const wchar_t* model_path, void* opts, void** out);
    using FnRun = void* (__stdcall *)(void* sess, void* run_opts, const char* const* in_names, void* const* in_vals, size_t in_len, const char* const* out_names, size_t out_len, void** out_vals);
    using FnCreateSessionOptions = void* (__stdcall *)(void** out);
    using FnSetGraphOpt = void* (__stdcall *)(void* opts, int level);
    using FnSetIntraOp = void* (__stdcall *)(void* opts, int n);
    using FnSetInterOp = void* (__stdcall *)(void* opts, int n);
    using FnCreateTensorWithData = void* (__stdcall *)(void* mem_info, void* data, size_t data_len, const int64_t* shape, size_t shape_len, int elem_type, void** out);
    using FnGetTensorMutableData = void* (__stdcall *)(void* val, void** out);
    using FnGetDimensionsCount = void* (__stdcall *)(const void* info, size_t* out);
    using FnGetDimensions = void* (__stdcall *)(const void* info, int64_t* dims, size_t dims_len);
    using FnGetTensorTypeAndShape = void* (__stdcall *)(const void* val, void** out);
    using FnCreateCpuMemoryInfo = void* (__stdcall *)(int alloc_type, int mem_type, void** out);
    using FnRelease = void (__stdcall *)(void* ptr);
    using FnAddSessionConfigEntry = void* (__stdcall *)(void* opts, const char* key, const char* val);

    FnGetErrorMessage GetErrorMessage = nullptr;
    FnCreateEnv CreateEnv = nullptr;
    FnCreateSession CreateSession = nullptr;
    FnRun Run = nullptr;
    FnCreateSessionOptions CreateSessionOptions = nullptr;
    FnSetGraphOpt SetGraphOpt = nullptr;
    FnSetIntraOp SetIntraOp = nullptr;
    FnSetInterOp SetInterOp = nullptr;
    FnCreateTensorWithData CreateTensorWithData = nullptr;
    FnGetTensorMutableData GetTensorMutableData = nullptr;
    FnGetDimensionsCount GetDimensionsCount = nullptr;
    FnGetDimensions GetDimensions = nullptr;
    FnGetTensorTypeAndShape GetTensorTypeAndShape = nullptr;
    FnCreateCpuMemoryInfo CreateCpuMemoryInfo = nullptr;
    FnRelease ReleaseEnv = nullptr;
    FnRelease ReleaseStatus = nullptr;
    FnRelease ReleaseMemoryInfo = nullptr;
    FnRelease ReleaseSession = nullptr;
    FnRelease ReleaseValue = nullptr;
    FnRelease ReleaseTensorTypeAndShapeInfo = nullptr;
    FnRelease ReleaseSessionOptions = nullptr;
    FnAddSessionConfigEntry AddSessionConfigEntry = nullptr;
};

struct OrtCtx {
    HMODULE dll = nullptr;
    OrtFn fn;
    void* env = nullptr;
    void* mem = nullptr;
    void* g2p_enc = nullptr;
    void* g2p_dec = nullptr;
    void* fa_tts = nullptr;
    HANDLE cancel_event = nullptr;
    HMODULE espeak_dll = nullptr;
    using FnEspeakInit = int (__cdecl *)(int output, int buflength, const char* path, int options);
    using FnEspeakSetVoice = int (__cdecl *)(const char* name);
    using FnEspeakTextToPhonemes = const char* (__cdecl *)(const void** textptr, int textmode, int phonememode);
    FnEspeakInit espeak_init = nullptr;
    FnEspeakSetVoice espeak_set_voice = nullptr;
    FnEspeakTextToPhonemes espeak_text_to_phonemes = nullptr;
    bool espeak_ready = false;
    std::string last_err;

    bool check(void* status) {
        if (!status) return true;
        const char* msg = fn.GetErrorMessage ? fn.GetErrorMessage(status) : "ORT error";
        last_err = msg ? msg : "ORT error";
        if (fn.ReleaseStatus) fn.ReleaseStatus(status);
        return false;
    }

    bool is_cancelled() const {
        return cancel_event && WaitForSingleObject(cancel_event, 0) == WAIT_OBJECT_0;
    }

    bool init_dll(const std::wstring& dir) {
        SetDllDirectoryW(dir.c_str());
        std::wstring dll_path = dir + L"\\onnxruntime.dll";
        dll = LoadLibraryExW(dll_path.c_str(), nullptr, LOAD_WITH_ALTERED_SEARCH_PATH);
        if (!dll) {
            last_err = "Failed to load onnxruntime.dll";
            return false;
        }
        auto get_base = reinterpret_cast<const OrtApiBase* (__stdcall *)(void)>(
            reinterpret_cast<void*>(GetProcAddress(dll, "OrtGetApiBase"))
        );
        if (!get_base) {
            last_err = "OrtGetApiBase missing";
            return false;
        }
        const OrtApiBase* base = get_base();
        const void* api = base ? base->GetApi(17) : nullptr;
        if (!api && base) api = base->GetApi(14);
        if (!api) {
            last_err = "OrtApi unavailable";
            return false;
        }
        const void* const* vt = reinterpret_cast<const void* const*>(api);
        fn.GetErrorMessage = reinterpret_cast<OrtFn::FnGetErrorMessage>(vt[2]);
        fn.CreateEnv = reinterpret_cast<OrtFn::FnCreateEnv>(vt[3]);
        fn.CreateSession = reinterpret_cast<OrtFn::FnCreateSession>(vt[7]);
        fn.Run = reinterpret_cast<OrtFn::FnRun>(vt[9]);
        fn.CreateSessionOptions = reinterpret_cast<OrtFn::FnCreateSessionOptions>(vt[10]);
        fn.SetGraphOpt = reinterpret_cast<OrtFn::FnSetGraphOpt>(vt[23]);
        fn.SetIntraOp = reinterpret_cast<OrtFn::FnSetIntraOp>(vt[24]);
        fn.SetInterOp = reinterpret_cast<OrtFn::FnSetInterOp>(vt[25]);
        fn.CreateTensorWithData = reinterpret_cast<OrtFn::FnCreateTensorWithData>(vt[49]);
        fn.GetTensorMutableData = reinterpret_cast<OrtFn::FnGetTensorMutableData>(vt[51]);
        fn.GetDimensionsCount = reinterpret_cast<OrtFn::FnGetDimensionsCount>(vt[61]);
        fn.GetDimensions = reinterpret_cast<OrtFn::FnGetDimensions>(vt[62]);
        fn.GetTensorTypeAndShape = reinterpret_cast<OrtFn::FnGetTensorTypeAndShape>(vt[65]);
        fn.CreateCpuMemoryInfo = reinterpret_cast<OrtFn::FnCreateCpuMemoryInfo>(vt[69]);
        fn.ReleaseEnv = reinterpret_cast<OrtFn::FnRelease>(vt[92]);
        fn.ReleaseStatus = reinterpret_cast<OrtFn::FnRelease>(vt[93]);
        fn.ReleaseMemoryInfo = reinterpret_cast<OrtFn::FnRelease>(vt[94]);
        fn.ReleaseSession = reinterpret_cast<OrtFn::FnRelease>(vt[95]);
        fn.ReleaseValue = reinterpret_cast<OrtFn::FnRelease>(vt[96]);
        fn.ReleaseTensorTypeAndShapeInfo = reinterpret_cast<OrtFn::FnRelease>(vt[99]);
        fn.ReleaseSessionOptions = reinterpret_cast<OrtFn::FnRelease>(vt[100]);
        fn.AddSessionConfigEntry = reinterpret_cast<OrtFn::FnAddSessionConfigEntry>(vt[130]);

        if (!check(fn.CreateEnv(ORT_LOGGING_LEVEL_ERROR, "ailin2_x64", &env))) return false;
        if (!check(fn.CreateCpuMemoryInfo(ORT_ARENA_ALLOCATOR, ORT_MEM_TYPE_DEFAULT, &mem))) return false;
        return true;
    }

    void* create_session(const std::wstring& model_path, int intra_threads, bool allow_spinning) {
        void* opts = nullptr;
        if (!check(fn.CreateSessionOptions(&opts))) return nullptr;
        void* sess = nullptr;
        bool ok = check(fn.SetIntraOp(opts, intra_threads))
               && check(fn.SetInterOp(opts, 1))
               && check(fn.SetGraphOpt(opts, ORT_ENABLE_ALL));
        if (ok && fn.AddSessionConfigEntry) {
            void* s1 = fn.AddSessionConfigEntry(opts, "session.intra_op.allow_spinning", allow_spinning ? "1" : "0");
            if (s1) fn.ReleaseStatus(s1);
            void* s2 = fn.AddSessionConfigEntry(opts, "session.inter_op.allow_spinning", "0");
            if (s2) fn.ReleaseStatus(s2);
            void* s3 = fn.AddSessionConfigEntry(opts, "session.set_denormal_as_zero", "1");
            if (s3) fn.ReleaseStatus(s3);
        }
        if (ok) {
            check(fn.CreateSession(env, model_path.c_str(), opts, &sess));
        }
        fn.ReleaseSessionOptions(opts);
        return sess;
    }

    void cleanup() {
        if (g2p_enc) { fn.ReleaseSession(g2p_enc); g2p_enc = nullptr; }
        if (g2p_dec) { fn.ReleaseSession(g2p_dec); g2p_dec = nullptr; }
        if (fa_tts) { fn.ReleaseSession(fa_tts); fa_tts = nullptr; }
        if (mem) { fn.ReleaseMemoryInfo(mem); mem = nullptr; }
        if (env) { fn.ReleaseEnv(env); env = nullptr; }
        if (cancel_event) { CloseHandle(cancel_event); cancel_event = nullptr; }
        if (espeak_dll) { FreeLibrary(espeak_dll); espeak_dll = nullptr; }
        if (dll) { FreeLibrary(dll); dll = nullptr; }
    }
};

struct ValHolder {
    const OrtFn& fn;
    void* val = nullptr;
    explicit ValHolder(const OrtFn& f, void* v = nullptr) : fn(f), val(v) {}
    ~ValHolder() { reset(); }
    void reset(void* nv = nullptr) {
        if (val && fn.ReleaseValue) fn.ReleaseValue(val);
        val = nv;
    }
    ValHolder(const ValHolder&) = delete;
    ValHolder& operator=(const ValHolder&) = delete;
};

std::wstring utf8_to_wide(const std::string& s) {
    if (s.empty()) return L"";
    int n = MultiByteToWideChar(CP_UTF8, 0, s.data(), static_cast<int>(s.size()), nullptr, 0);
    std::wstring w(n, L'\0');
    MultiByteToWideChar(CP_UTF8, 0, s.data(), static_cast<int>(s.size()), &w[0], n);
    return w;
}

std::string wide_to_utf8(const std::wstring& w) {
    if (w.empty()) return "";
    int n = WideCharToMultiByte(CP_UTF8, 0, w.data(), static_cast<int>(w.size()), nullptr, 0, nullptr, nullptr);
    std::string s(n, '\0');
    WideCharToMultiByte(CP_UTF8, 0, w.data(), static_cast<int>(w.size()), &s[0], n, nullptr, nullptr);
    return s;
}

std::wstring get_exe_dir() {
    wchar_t buf[MAX_PATH] = {};
    GetModuleFileNameW(nullptr, buf, MAX_PATH);
    std::wstring s(buf);
    size_t p = s.find_last_of(L"\\/");
    return (p != std::wstring::npos) ? s.substr(0, p) : L".";
}

bool read_exact(void* dst, size_t n) {
    uint8_t* p = static_cast<uint8_t*>(dst);
    size_t got = 0;
    while (got < n) {
        int r = _read(0, p + got, static_cast<unsigned int>(n - got));
        if (r <= 0) return false;
        got += static_cast<size_t>(r);
    }
    return true;
}

bool write_exact(const void* src, size_t n) {
    const uint8_t* p = static_cast<const uint8_t*>(src);
    size_t sent = 0;
    while (sent < n) {
        int r = _write(1, p + sent, static_cast<unsigned int>(n - sent));
        if (r <= 0) return false;
        sent += static_cast<size_t>(r);
    }
    return true;
}

bool send_err(const std::string& msg) {
    uint8_t st = 1;
    uint32_t len = static_cast<uint32_t>(msg.size());
    return write_exact(&st, 1) && write_exact(&len, 4) && (len == 0 || write_exact(msg.data(), len));
}

int run_g2p(OrtCtx& ctx, const std::vector<int64_t>& in_ids, std::vector<int32_t>& out_ids) {
    out_ids.clear();
    if (in_ids.empty()) return 0;
    if (ctx.is_cancelled()) return 2;

    const int64_t n = static_cast<int64_t>(in_ids.size());
    std::vector<int64_t> attn(static_cast<size_t>(n), 1);
    const int64_t in_shape[2] = {1, n};

    ValHolder t_in(ctx.fn), t_attn(ctx.fn);
    if (!ctx.check(ctx.fn.CreateTensorWithData(ctx.mem, const_cast<int64_t*>(in_ids.data()), n * sizeof(int64_t), in_shape, 2, ORT_TENSOR_INT64, &t_in.val)))
        return 1;
    if (!ctx.check(ctx.fn.CreateTensorWithData(ctx.mem, attn.data(), n * sizeof(int64_t), in_shape, 2, ORT_TENSOR_INT64, &t_attn.val)))
        return 1;

    static const char* enc_in_names[] = {"input_ids", "attention_mask"};
    static const char* enc_out_names[] = {"cross_k0", "cross_v0", "cross_k1", "cross_v1"};
    void* enc_in_vals[] = {t_in.val, t_attn.val};
    void* enc_out_vals[4] = {};
    if (!ctx.check(ctx.fn.Run(ctx.g2p_enc, nullptr, enc_in_names, enc_in_vals, 2, enc_out_names, 4, enc_out_vals)))
        return 1;

    ValHolder ck0(ctx.fn, enc_out_vals[0]), cv0(ctx.fn, enc_out_vals[1]),
              ck1(ctx.fn, enc_out_vals[2]), cv1(ctx.fn, enc_out_vals[3]);

    if (ctx.is_cancelled()) return 2;

    int64_t dec_id = 0;
    const int64_t dec_shape[2] = {1, 1};
    ValHolder t_dec(ctx.fn);
    if (!ctx.check(ctx.fn.CreateTensorWithData(ctx.mem, &dec_id, sizeof(int64_t), dec_shape, 2, ORT_TENSOR_INT64, &t_dec.val)))
        return 1;

    float dummy_past = 0.0f;
    const int64_t empty_shape[4] = {1, 6, 0, 64};
    ValHolder pk0(ctx.fn), pv0(ctx.fn), pk1(ctx.fn), pv1(ctx.fn);
    if (!ctx.check(ctx.fn.CreateTensorWithData(ctx.mem, &dummy_past, 0, empty_shape, 4, ORT_TENSOR_FLOAT, &pk0.val)) ||
        !ctx.check(ctx.fn.CreateTensorWithData(ctx.mem, &dummy_past, 0, empty_shape, 4, ORT_TENSOR_FLOAT, &pv0.val)) ||
        !ctx.check(ctx.fn.CreateTensorWithData(ctx.mem, &dummy_past, 0, empty_shape, 4, ORT_TENSOR_FLOAT, &pk1.val)) ||
        !ctx.check(ctx.fn.CreateTensorWithData(ctx.mem, &dummy_past, 0, empty_shape, 4, ORT_TENSOR_FLOAT, &pv1.val)))
        return 1;

    static const char* dec_in_names[] = {
        "decoder_input_id",
        "past_k0", "past_v0", "past_k1", "past_v1",
        "cross_k0", "cross_v0", "cross_k1", "cross_v1"
    };
    static const char* dec_out_names[] = {
        "next_id", "present_k0", "present_v0", "present_k1", "present_v1"
    };

    for (int step = 0; step < MAX_G2P_LEN; ++step) {
        if (ctx.is_cancelled()) return 2;
        void* dec_in_vals[] = {t_dec.val, pk0.val, pv0.val, pk1.val, pv1.val, ck0.val, cv0.val, ck1.val, cv1.val};
        void* dec_out_vals[5] = {};
        if (!ctx.check(ctx.fn.Run(ctx.g2p_dec, nullptr, dec_in_names, dec_in_vals, 9, dec_out_names, 5, dec_out_vals)))
            return 1;

        ValHolder nxt_val(ctx.fn, dec_out_vals[0]);
        pk0.reset(dec_out_vals[1]);
        pv0.reset(dec_out_vals[2]);
        pk1.reset(dec_out_vals[3]);
        pv1.reset(dec_out_vals[4]);

        void* nxt_ptr = nullptr;
        if (!ctx.check(ctx.fn.GetTensorMutableData(nxt_val.val, &nxt_ptr)) || !nxt_ptr)
            return 1;
        int64_t nxt = *reinterpret_cast<const int64_t*>(nxt_ptr);
        if (nxt == 1) break;
        out_ids.push_back(static_cast<int32_t>(nxt));
        dec_id = nxt;
    }
    return 0;
}

struct SpanJob {
    int32_t is_en;
    int32_t voice_id;
    float neural_speed;
    float pitch_shift;
    float pitch_range;
    std::vector<int64_t> tokens;
    std::vector<int64_t> stress;
};

int run_tts_span_float(OrtCtx& ctx, const SpanJob& job, int profile, std::vector<float>& out_wave) {
    out_wave.clear();
    if (job.tokens.empty() || job.tokens.size() != job.stress.size()) return 0;
    if (ctx.is_cancelled()) return 2;

    const int64_t n = static_cast<int64_t>(job.tokens.size());
    const int64_t seq_shape[2] = {1, n};
    const int64_t scalar_shape[1] = {1};
    int64_t vid = static_cast<int64_t>(job.voice_id);
    float spd = job.neural_speed;
    float psh = job.pitch_shift;
    float prg = job.pitch_range;

    ValHolder t_tok(ctx.fn), t_str(ctx.fn), t_voi(ctx.fn), t_spd(ctx.fn), t_psh(ctx.fn), t_prg(ctx.fn);
    if (!ctx.check(ctx.fn.CreateTensorWithData(ctx.mem, const_cast<int64_t*>(job.tokens.data()), n * sizeof(int64_t), seq_shape, 2, ORT_TENSOR_INT64, &t_tok.val)) ||
        !ctx.check(ctx.fn.CreateTensorWithData(ctx.mem, const_cast<int64_t*>(job.stress.data()), n * sizeof(int64_t), seq_shape, 2, ORT_TENSOR_INT64, &t_str.val)) ||
        !ctx.check(ctx.fn.CreateTensorWithData(ctx.mem, &vid, sizeof(int64_t), scalar_shape, 1, ORT_TENSOR_INT64, &t_voi.val)) ||
        !ctx.check(ctx.fn.CreateTensorWithData(ctx.mem, &spd, sizeof(float), scalar_shape, 1, ORT_TENSOR_FLOAT, &t_spd.val)) ||
        !ctx.check(ctx.fn.CreateTensorWithData(ctx.mem, &psh, sizeof(float), scalar_shape, 1, ORT_TENSOR_FLOAT, &t_psh.val)) ||
        !ctx.check(ctx.fn.CreateTensorWithData(ctx.mem, &prg, sizeof(float), scalar_shape, 1, ORT_TENSOR_FLOAT, &t_prg.val)))
        return 1;

    static const char* in_names[] = {"tokens", "stress", "voice", "speed", "pitch_shift", "pitch_range"};
    static const char* out_names[] = {"audio"};
    void* in_vals[] = {t_tok.val, t_str.val, t_voi.val, t_spd.val, t_psh.val, t_prg.val};
    void* out_val_raw = nullptr;

    if (!ctx.check(ctx.fn.Run(ctx.fa_tts, nullptr, in_names, in_vals, 6, out_names, 1, &out_val_raw)))
        return 1;

    ValHolder out_val(ctx.fn, out_val_raw);
    if (ctx.is_cancelled()) return 2;

    void* ti = nullptr;
    if (!ctx.check(ctx.fn.GetTensorTypeAndShape(out_val.val, &ti))) return 1;
    size_t nd = 0;
    bool shape_ok = ctx.check(ctx.fn.GetDimensionsCount(ti, &nd));
    std::vector<int64_t> dims(nd, 0);
    if (shape_ok && nd > 0) shape_ok = ctx.check(ctx.fn.GetDimensions(ti, dims.data(), nd));
    ctx.fn.ReleaseTensorTypeAndShapeInfo(ti);
    if (!shape_ok) return 1;

    int64_t total = (nd > 0) ? 1 : 0;
    for (int64_t d : dims) total *= d;
    if (total <= 0) return 0;

    void* data_ptr = nullptr;
    if (!ctx.check(ctx.fn.GetTensorMutableData(out_val.val, &data_ptr)) || !data_ptr)
        return 1;

    const int n_samples = static_cast<int>(total);
    std::vector<float> wave(reinterpret_cast<const float*>(data_ptr), reinterpret_cast<const float*>(data_ptr) + n_samples);
    if (ctx.is_cancelled()) return 2;

    int s0 = 0, slen = n_samples;
    ailin2_clean_span_profile(wave.data(), n_samples, kSampleRate, job.is_en, profile, &s0, &slen);
    if (slen > 0 && s0 >= 0 && s0 + slen <= n_samples) {
        out_wave.assign(wave.begin() + s0, wave.begin() + s0 + slen);
    }
    return 0;
}

int run_batch_stereo(
    OrtCtx& ctx,
    const std::vector<SpanJob>& jobs,
    int profile,
    float sonic_speed,
    float sonic_pitch,
    float volume,
    int is_char_mode,
    std::vector<int16_t>& pcm_stereo_out
) {
    pcm_stereo_out.clear();
    if (jobs.empty()) return 0;
    std::vector<float> joined;
    std::vector<float> span_w;
    for (size_t i = 0; i < jobs.size(); ++i) {
        if (ctx.is_cancelled()) return 2;
        int rc = run_tts_span_float(ctx, jobs[i], profile, span_w);
        if (rc != 0) return rc;
        if (!span_w.empty()) {
            if (!joined.empty()) {
                joined.insert(joined.end(), kWordGapSamples, 0.0f);
            }
            joined.insert(joined.end(), span_w.begin(), span_w.end());
        }
    }
    if (joined.empty()) return 0;
    if (ctx.is_cancelled()) return 2;

    int n_mono = static_cast<int>(joined.size());
    int max_frames = ailin2_master_max_frames(n_mono, sonic_speed, sonic_pitch);
    pcm_stereo_out.resize(static_cast<size_t>(max_frames) * 2);
    int out_frames = ailin2_master_stereo_pcm16_profile(
        joined.data(), n_mono, kSampleRate,
        sonic_speed, sonic_pitch, volume, is_char_mode, profile,
        pcm_stereo_out.data(), max_frames
    );
    pcm_stereo_out.resize(static_cast<size_t>(std::max(0, out_frames)) * 2);
    return 0;
}

} // namespace

int main() {
    _setmode(0, _O_BINARY);
    _setmode(1, _O_BINARY);

    OrtCtx ctx;
    if (!ctx.init_dll(get_exe_dir())) {
        std::fprintf(stderr, "ailin2_ort_x64 init_dll failed: %s\n", ctx.last_err.c_str());
    }

    uint8_t cmd = 0;
    std::vector<int64_t> in_ids;
    std::vector<int32_t> g2p_out;
    std::vector<int16_t> pcm_out;

    while (read_exact(&cmd, 1)) {
        if (cmd == 'Q') {
            uint8_t st = 0;
            write_exact(&st, 1);
            break;
        } else if (cmd == 'I') {
            uint32_t path_len = 0, evt_len = 0;
            int32_t tts_threads = 2;
            if (!read_exact(&path_len, 4)) break;
            std::string fa_dir_utf8(path_len, '\0');
            if (path_len > 0 && !read_exact(&fa_dir_utf8[0], path_len)) break;
            if (!read_exact(&evt_len, 4)) break;
            std::string evt_utf8(evt_len, '\0');
            if (evt_len > 0 && !read_exact(&evt_utf8[0], evt_len)) break;
            if (!read_exact(&tts_threads, 4)) break;

            if (!ctx.dll) {
                if (!send_err(ctx.last_err)) break;
                continue;
            }
            if (!evt_utf8.empty()) {
                std::wstring wevt = utf8_to_wide(evt_utf8);
                ctx.cancel_event = OpenEventW(SYNCHRONIZE, FALSE, wevt.c_str());
            }
            std::wstring fa_dir = utf8_to_wide(fa_dir_utf8);
            tts_threads = std::max(1, std::min(4, tts_threads));
            ctx.g2p_enc = ctx.create_session(fa_dir + L"\\g2p_encoder.onnx", 1, false);
            ctx.g2p_dec = ctx.g2p_enc ? ctx.create_session(fa_dir + L"\\g2p_decoder.onnx", 1, false) : nullptr;
            ctx.fa_tts = ctx.g2p_dec ? ctx.create_session(fa_dir + L"\\tiny-ava-v2.onnx", tts_threads, false) : nullptr;
            if (!ctx.g2p_enc || !ctx.g2p_dec || !ctx.fa_tts) {
                if (!send_err(ctx.last_err)) break;
                continue;
            }
            // Optional bundled eSpeak NG 1.52.0 x64 English phonemizer
            if (!ctx.espeak_dll) {
                std::wstring exe_dir = get_exe_dir();
                std::wstring esp_path = exe_dir + L"\\ailin2_espeak.dll";
                ctx.espeak_dll = LoadLibraryExW(esp_path.c_str(), nullptr, LOAD_WITH_ALTERED_SEARCH_PATH);
                if (ctx.espeak_dll) {
                    ctx.espeak_init = reinterpret_cast<OrtCtx::FnEspeakInit>(
                        reinterpret_cast<void*>(GetProcAddress(ctx.espeak_dll, "espeak_Initialize")));
                    ctx.espeak_set_voice = reinterpret_cast<OrtCtx::FnEspeakSetVoice>(
                        reinterpret_cast<void*>(GetProcAddress(ctx.espeak_dll, "espeak_SetVoiceByName")));
                    ctx.espeak_text_to_phonemes = reinterpret_cast<OrtCtx::FnEspeakTextToPhonemes>(
                        reinterpret_cast<void*>(GetProcAddress(ctx.espeak_dll, "espeak_TextToPhonemes")));
                    if (ctx.espeak_init && ctx.espeak_set_voice && ctx.espeak_text_to_phonemes) {
                        std::string data_parent = wide_to_utf8(exe_dir + L"\\..\\..");
                        int sr_es = ctx.espeak_init(2 /* AUDIO_OUTPUT_SYNCHRONOUS */, 0, data_parent.c_str(), 0x8000 /* DONT_EXIT */);
                        if (sr_es > 0 && ctx.espeak_set_voice("en-us") == 0) {
                            ctx.espeak_ready = true;
                        }
                    }
                }
            }
            uint8_t st = 0;
            if (!write_exact(&st, 1)) break;
        } else if (cmd == 'E') {
            uint32_t text_len = 0;
            if (!read_exact(&text_len, 4)) break;
            if (text_len > 65536) {
                if (!send_err("eSpeak input too large")) break;
                continue;
            }
            std::string txt(text_len, '\0');
            if (text_len > 0 && !read_exact(&txt[0], text_len)) break;
            if (!ctx.espeak_ready) {
                if (!send_err("eSpeak unavailable")) break;
                continue;
            }
            const void* ptr = txt.c_str();
            std::string ipa;
            constexpr int kIpaZwjMode = (0x200d << 8) | 0x82; // espeakPHONEMES_IPA | espeakPHONEMES_TIE with ZWJ
            while (ptr && *reinterpret_cast<const char*>(ptr) != '\0') {
                const void* prev = ptr;
                const char* ph = ctx.espeak_text_to_phonemes(&ptr, 1 /* espeakCHARS_UTF8 */, kIpaZwjMode);
                if (!ph) break;
                if (ph[0]) {
                    if (!ipa.empty()) ipa.push_back(' ');
                    ipa += ph;
                }
                if (ptr == prev) break;
            }
            uint8_t st = 0;
            uint32_t out_len = static_cast<uint32_t>(ipa.size());
            if (!write_exact(&st, 1) || !write_exact(&out_len, 4)) break;
            if (out_len > 0 && !write_exact(ipa.data(), out_len)) break;
        } else if (cmd == 'G') {
            uint32_t n_in = 0;
            if (!read_exact(&n_in, 4)) break;
            if (n_in > 65536) {
                if (!send_err("G2P input too large")) break;
                continue;
            }
            in_ids.resize(n_in);
            if (n_in > 0 && !read_exact(in_ids.data(), n_in * sizeof(int64_t))) break;
            int rc = run_g2p(ctx, in_ids, g2p_out);
            uint8_t st = static_cast<uint8_t>(rc);
            if (rc == 0) {
                uint32_t n_out = static_cast<uint32_t>(g2p_out.size());
                if (!write_exact(&st, 1) || !write_exact(&n_out, 4)) break;
                if (n_out > 0 && !write_exact(g2p_out.data(), n_out * sizeof(int32_t))) break;
            } else if (rc == 2) {
                if (!write_exact(&st, 1)) break;
            } else {
                if (!send_err(ctx.last_err)) break;
            }
        } else if (cmd == 'B' || cmd == 'V') {
            uint32_t n_spans = 0;
            int32_t profile = 0;
            float sonic_speed = 1.0f, sonic_pitch = 1.0f, volume = 1.0f;
            int32_t is_char_mode = 0;
            if (cmd == 'V') {
                struct BatchProfHdr {
                    uint32_t n_spans;
                    int32_t profile;
                    float sonic_speed;
                    float sonic_pitch;
                    float volume;
                    int32_t is_char_mode;
                } hdr{};
                if (!read_exact(&hdr, sizeof(hdr))) break;
                n_spans = hdr.n_spans;
                profile = hdr.profile;
                sonic_speed = hdr.sonic_speed;
                sonic_pitch = hdr.sonic_pitch;
                volume = hdr.volume;
                is_char_mode = hdr.is_char_mode;
            } else {
                struct BatchHdr {
                    uint32_t n_spans;
                    float sonic_speed;
                    float sonic_pitch;
                    float volume;
                    int32_t is_char_mode;
                } hdr{};
                if (!read_exact(&hdr, sizeof(hdr))) break;
                n_spans = hdr.n_spans;
                sonic_speed = hdr.sonic_speed;
                sonic_pitch = hdr.sonic_pitch;
                volume = hdr.volume;
                is_char_mode = hdr.is_char_mode;
            }
            if (n_spans > 256) {
                if (!send_err("Too many spans")) break;
                continue;
            }
            std::vector<SpanJob> jobs(n_spans);
            bool bad = false;
            for (uint32_t i = 0; i < n_spans; ++i) {
                struct SpanHdr {
                    uint32_t n_tok;
                    int32_t is_en;
                    int32_t voice_id;
                    float neural_speed;
                    float pitch_shift;
                    float pitch_range;
                } sh{};
                if (!read_exact(&sh, sizeof(sh))) { bad = true; break; }
                if (sh.n_tok > 65536) { bad = true; break; }
                jobs[i].is_en = sh.is_en;
                jobs[i].voice_id = sh.voice_id;
                jobs[i].neural_speed = sh.neural_speed;
                jobs[i].pitch_shift = sh.pitch_shift;
                jobs[i].pitch_range = sh.pitch_range;
                jobs[i].tokens.resize(sh.n_tok);
                jobs[i].stress.resize(sh.n_tok);
                if (sh.n_tok > 0) {
                    if (!read_exact(jobs[i].tokens.data(), sh.n_tok * sizeof(int64_t)) ||
                        !read_exact(jobs[i].stress.data(), sh.n_tok * sizeof(int64_t))) {
                        bad = true;
                        break;
                    }
                }
            }
            if (bad) break;

            int rc = run_batch_stereo(ctx, jobs, profile, sonic_speed, sonic_pitch, volume, is_char_mode, pcm_out);
            uint8_t st = static_cast<uint8_t>(rc);
            if (rc == 0) {
                uint32_t pcm_bytes = static_cast<uint32_t>(pcm_out.size() * sizeof(int16_t));
                if (!write_exact(&st, 1) || !write_exact(&pcm_bytes, 4)) break;
                if (pcm_bytes > 0 && !write_exact(pcm_out.data(), pcm_bytes)) break;
            } else if (rc == 2) {
                if (!write_exact(&st, 1)) break;
            } else {
                if (!send_err(ctx.last_err)) break;
            }
        } else {
            if (!send_err("Unknown command")) break;
        }
    }

    ctx.cleanup();
    return 0;
}
