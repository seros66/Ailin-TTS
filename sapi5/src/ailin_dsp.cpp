#define AILIN2_DSP_EXPORTS
#include "ailin_dsp.h"
#include "ailin_noise_psd.h"
#include <algorithm>
#include <cmath>
#include <vector>

namespace {

constexpr float kPi = 3.14159265358979323846f;
constexpr int kNfft = 1024;
constexpr int kHop = 256;
constexpr int kHalfBins = kNfft / 2 + 1;

struct FftTables {
    float hann[kNfft];
    float hann2[kNfft];
    int bit_rev[kNfft];
    double cos_tab[kNfft / 2];
    double sin_tab[kNfft / 2];

    FftTables() {
        for (int i = 0; i < kNfft; ++i) {
            float h = 0.5f * (1.0f - std::cos(2.0f * kPi * static_cast<float>(i) / static_cast<float>(kNfft - 1)));
            hann[i] = h;
            hann2[i] = h * h;
            int rev = 0, x = i;
            for (int b = 0; b < 10; ++b) {
                rev = (rev << 1) | (x & 1);
                x >>= 1;
            }
            bit_rev[i] = rev;
        }
        for (int k = 0; k < kNfft / 2; ++k) {
            double ang = -2.0 * 3.14159265358979323846 * static_cast<double>(k) / static_cast<double>(kNfft);
            cos_tab[k] = std::cos(ang);
            sin_tab[k] = std::sin(ang);
        }
    }
};

const FftTables& get_fft_tables() {
    static const FftTables tbl;
    return tbl;
}

void fft1024(double* re, double* im, bool inverse) {
    const FftTables& tbl = get_fft_tables();
    for (int i = 0; i < kNfft; ++i) {
        int j = tbl.bit_rev[i];
        if (j > i) {
            std::swap(re[i], re[j]);
            std::swap(im[i], im[j]);
        }
    }
    for (int len = 2; len <= kNfft; len <<= 1) {
        int half = len >> 1;
        int step = kNfft / len;
        for (int i = 0; i < kNfft; i += len) {
            int k_idx = 0;
            for (int j = 0; j < half; ++j) {
                double wr = tbl.cos_tab[k_idx];
                double wi = inverse ? -tbl.sin_tab[k_idx] : tbl.sin_tab[k_idx];
                int p = i + j;
                int q = p + half;
                double tr = wr * re[q] - wi * im[q];
                double ti = wr * im[q] + wi * re[q];
                re[q] = re[p] - tr;
                im[q] = im[p] - ti;
                re[p] += tr;
                im[p] += ti;
                k_idx += step;
            }
        }
    }
    if (inverse) {
        constexpr double inv_n = 1.0 / static_cast<double>(kNfft);
        for (int i = 0; i < kNfft; ++i) {
            re[i] *= inv_n;
            im[i] *= inv_n;
        }
    }
}

void apply_biquad(float* s, int len, float b0, float b1, float b2, float a1, float a2) {
    float x1 = 0.0f, x2 = 0.0f, y1 = 0.0f, y2 = 0.0f;
    for (int i = 0; i < len; ++i) {
        float xi = s[i];
        float yi = b0 * xi + b1 * x1 + b2 * x2 - a1 * y1 - a2 * y2;
        x2 = x1;
        x1 = xi;
        y2 = y1;
        y1 = yi;
        s[i] = yi;
    }
}

void high_pass(float* s, int len, int sr, float fc, float q) {
    if (fc >= sr * 0.48f) return;
    float w0 = 2.0f * kPi * fc / static_cast<float>(sr);
    float cw = std::cos(w0);
    float alpha = std::sin(w0) / (2.0f * q);
    float a0 = 1.0f + alpha;
    apply_biquad(
        s, len,
        (1.0f + cw) * 0.5f / a0,
        -(1.0f + cw) / a0,
        (1.0f + cw) * 0.5f / a0,
        (-2.0f * cw) / a0,
        (1.0f - alpha) / a0
    );
}

void low_pass(float* s, int len, int sr, float fc, float q) {
    if (fc >= sr * 0.48f) return;
    float w0 = 2.0f * kPi * fc / static_cast<float>(sr);
    float cw = std::cos(w0);
    float alpha = std::sin(w0) / (2.0f * q);
    float a0 = 1.0f + alpha;
    apply_biquad(
        s, len,
        (1.0f - cw) * 0.5f / a0,
        (1.0f - cw) / a0,
        (1.0f - cw) * 0.5f / a0,
        (-2.0f * cw) / a0,
        (1.0f - alpha) / a0
    );
}

void peaking_eq(float* s, int len, int sr, float fc, float gain_db, float q) {
    if (fc >= sr * 0.48f || std::fabs(gain_db) < 0.05f) return;
    float A = std::pow(10.0f, gain_db / 40.0f);
    float w0 = 2.0f * kPi * fc / static_cast<float>(sr);
    float cw = std::cos(w0);
    float alpha = std::sin(w0) / (2.0f * q);
    float a0 = 1.0f + alpha / A;
    apply_biquad(
        s, len,
        (1.0f + alpha * A) / a0,
        (-2.0f * cw) / a0,
        (1.0f - alpha * A) / a0,
        (-2.0f * cw) / a0,
        (1.0f - alpha / A) / a0
    );
}

void allpass1(const float* in, float* out, int len, int sr, float fc) {
    float t = std::tan(kPi * fc / static_cast<float>(sr));
    float a = (t - 1.0f) / (t + 1.0f);
    float x1 = 0.0f, y1 = 0.0f;
    for (int i = 0; i < len; ++i) {
        float xi = in[i];
        float yi = a * xi + x1 - a * y1;
        x1 = xi;
        y1 = yi;
        out[i] = yi;
    }
}

void wiener_dehiss(
    float* s,
    int len,
    int sr,
    const float* noise_psd,
    float alpha_hi,
    bool preserve_low_band,
    bool adaptive_psd = false
) {
    if (len < 256) return;
    const FftTables& tbl = get_fft_tables();
    const int pad = kNfft;
    std::vector<float> xp(static_cast<size_t>(len + pad * 2), 0.0f);
    std::copy(s, s + len, xp.begin() + pad);

    const int n_frames = (static_cast<int>(xp.size()) - kNfft) / kHop + 1;
    if (n_frames < 6) return;

    std::vector<float> spec_re(static_cast<size_t>(n_frames * kHalfBins));
    std::vector<float> spec_im(static_cast<size_t>(n_frames * kHalfBins));
    std::vector<float> mag2(static_cast<size_t>(n_frames * kHalfBins));
    std::vector<float> frms(static_cast<size_t>(n_frames));
    std::vector<float> nz_frms;
    nz_frms.reserve(n_frames);

    double re[kNfft];
    double im[kNfft];

    for (int t = 0; t < n_frames; ++t) {
        const int off = t * kHop;
        double sum_sq = 0.0;
        for (int i = 0; i < kNfft; ++i) {
            float sample = xp[off + i];
            sum_sq += static_cast<double>(sample) * static_cast<double>(sample);
            re[i] = static_cast<double>(sample * tbl.hann[i]);
            im[i] = 0.0;
        }
        float r = static_cast<float>(std::sqrt(sum_sq / static_cast<double>(kNfft) + 1e-12));
        frms[t] = r;
        if (r > 1e-3f) nz_frms.push_back(r);

        fft1024(re, im, false);
        float* r_dst = &spec_re[static_cast<size_t>(t) * kHalfBins];
        float* i_dst = &spec_im[static_cast<size_t>(t) * kHalfBins];
        float* m_dst = &mag2[static_cast<size_t>(t) * kHalfBins];
        for (int b = 0; b < kHalfBins; ++b) {
            float rb = static_cast<float>(re[b]);
            float ib = static_cast<float>(im[b]);
            r_dst[b] = rb;
            i_dst[b] = ib;
            m_dst[b] = rb * rb + ib * ib;
        }
    }

    // 3x3 time-frequency power smoothing
    std::vector<float> mag2_s(static_cast<size_t>(n_frames * kHalfBins));
    std::vector<float> tmp_row(kHalfBins);
    for (int t = 0; t < n_frames; ++t) {
        const float* tm1 = &mag2[static_cast<size_t>(std::max(0, t - 1)) * kHalfBins];
        const float* t0 = &mag2[static_cast<size_t>(t) * kHalfBins];
        const float* tp1 = &mag2[static_cast<size_t>(std::min(n_frames - 1, t + 1)) * kHalfBins];
        for (int b = 0; b < kHalfBins; ++b) {
            tmp_row[b] = 0.22f * tm1[b] + 0.56f * t0[b] + 0.22f * tp1[b];
        }
        float* dst = &mag2_s[static_cast<size_t>(t) * kHalfBins];
        for (int b = 0; b < kHalfBins; ++b) {
            float bm1 = tmp_row[std::max(0, b - 1)];
            float bp1 = tmp_row[std::min(kHalfBins - 1, b + 1)];
            dst[b] = 0.15f * bm1 + 0.70f * tmp_row[b] + 0.15f * bp1;
        }
    }

    float speech_ref = 0.05f;
    if (nz_frms.size() >= 8) {
        size_t idx88 = static_cast<size_t>(0.88 * static_cast<double>(nz_frms.size() - 1));
        std::nth_element(nz_frms.begin(), nz_frms.begin() + idx88, nz_frms.end());
        speech_ref = nz_frms[idx88];
    } else if (!frms.empty()) {
        speech_ref = *std::max_element(frms.begin(), frms.end()) * 0.5f;
    }
    const float quiet_thr = speech_ref * (adaptive_psd ? 0.060f : 0.042f);
    const float hz_per_bin = static_cast<float>(sr) / static_cast<float>(kNfft);

    // Optional dynamic per-utterance PSD estimate for blends with higher breath/cassette floor
    std::vector<float> eff_psd(noise_psd, noise_psd + kHalfBins);
    if (adaptive_psd && n_frames >= 8) {
        std::vector<float> sorted_r = frms;
        size_t q_idx = static_cast<size_t>(0.22 * static_cast<double>(sorted_r.size() - 1));
        std::nth_element(sorted_r.begin(), sorted_r.begin() + q_idx, sorted_r.end());
        float q_lim = std::max(sorted_r[q_idx], 0.0025f);
        std::vector<double> dyn_sum(kHalfBins, 0.0);
        int dyn_cnt = 0;
        for (int t = 0; t < n_frames; ++t) {
            if (frms[t] <= q_lim) {
                const float* m_row = &mag2[static_cast<size_t>(t) * kHalfBins];
                for (int b = 0; b < kHalfBins; ++b) dyn_sum[b] += static_cast<double>(m_row[b]);
                ++dyn_cnt;
            }
        }
        if (dyn_cnt >= 2) {
            float inv_c = 1.0f / static_cast<float>(dyn_cnt);
            for (int b = 0; b < kHalfBins; ++b) {
                float d = static_cast<float>(dyn_sum[b]) * inv_c;
                if (d > eff_psd[b]) eff_psd[b] = d;
            }
        }
    }

    std::vector<float> alpha_f(kHalfBins);
    for (int b = 0; b < kHalfBins; ++b) {
        float freq = b * hz_per_bin;
        if (preserve_low_band && freq < 1250.0f) {
            alpha_f[b] = 0.0f;
        } else {
            alpha_f[b] = (freq >= 1400.0f) ? alpha_hi : (alpha_hi * 0.55f);
        }
    }

    std::vector<float> g_prev(kHalfBins, 1.0f);
    std::vector<float> out_p(xp.size(), 0.0f);
    std::vector<float> norm_p(xp.size(), 0.0f);

    for (int t = 0; t < n_frames; ++t) {
        float sp_prob = std::max(0.0f, std::min(1.0f, (frms[t] - quiet_thr * 0.35f) / (quiet_thr * 1.15f + 1e-9f)));
        float g_min = 0.0004f + 0.28f * sp_prob;

        const float* m_row = &mag2_s[static_cast<size_t>(t) * kHalfBins];
        const float* r_arr = &spec_re[static_cast<size_t>(t) * kHalfBins];
        const float* i_arr = &spec_im[static_cast<size_t>(t) * kHalfBins];

        for (int b = 0; b < kHalfBins; ++b) {
            float sm_g;
            if (preserve_low_band && (b * hz_per_bin) < 1250.0f) {
                sm_g = 1.0f;
            } else {
                float snr = std::max(0.0f, m_row[b] / (eff_psd[b] + 1e-12f) - 1.0f);
                float raw_g = snr / (snr + alpha_f[b] + 1e-6f);
                float g = std::max(g_min, raw_g);
                float coeff = (g > g_prev[b]) ? 0.20f : 0.68f;
                sm_g = coeff * g_prev[b] + (1.0f - coeff) * g;
            }
            g_prev[b] = sm_g;

            re[b] = static_cast<double>(r_arr[b] * sm_g);
            im[b] = static_cast<double>(i_arr[b] * sm_g);
            if (b > 0 && b < kNfft / 2) {
                re[kNfft - b] = re[b];
                im[kNfft - b] = -im[b];
            }
        }

        fft1024(re, im, true);
        const int off = t * kHop;
        for (int i = 0; i < kNfft; ++i) {
            out_p[off + i] += static_cast<float>(re[i]) * tbl.hann[i];
            norm_p[off + i] += tbl.hann2[i];
        }
    }

    for (int i = 0; i < len; ++i) {
        float denom = std::max(1e-6f, norm_p[pad + i]);
        s[i] = out_p[pad + i] / denom;
    }
}

void soft_compressor(float* s, int len, int sr, float thresh_db, float ratio) {
    if (len < 128) return;
    const float thr = std::pow(10.0f, thresh_db / 20.0f);
    const float a_atk = std::exp(-1.0f / (0.005f * static_cast<float>(sr)));
    const float a_rel = std::exp(-1.0f / (0.080f * static_cast<float>(sr)));
    const float slope = 1.0f - 1.0f / ratio;
    float env = 0.0f;
    for (int i = 0; i < len; ++i) {
        float ax = s[i] >= 0.0f ? s[i] : -s[i];
        float c = (ax > env) ? a_atk : a_rel;
        env = c * env + (1.0f - c) * ax;
        float gain = (env > thr) ? std::pow(thr / env, slope) : 1.0f;
        s[i] *= gain;
    }
}

void pause_gate(float* s, int len, int sr, float ratio_to_speech) {
    if (len < 64 || sr <= 0) return;
    std::vector<double> pref(static_cast<size_t>(len) + 1, 0.0);
    for (int i = 0; i < len; ++i) {
        double v = static_cast<double>(s[i]);
        pref[i + 1] = pref[i] + v * v;
    }
    const int half_win = std::max(16, static_cast<int>(0.010f * sr));
    std::vector<float> rms(static_cast<size_t>(len));
    std::vector<float> act;
    act.reserve(len);
    float max_rms = 0.0f;
    for (int i = 0; i < len; ++i) {
        int lo = std::max(0, i - half_win);
        int hi = std::min(len, i + half_win + 1);
        float val = static_cast<float>(std::sqrt((pref[hi] - pref[lo]) / static_cast<double>(std::max(1, hi - lo)) + 1e-12));
        rms[i] = val;
        if (val > max_rms) max_rms = val;
        if (val > 0.01f) act.push_back(val);
    }
    float sp_rms = max_rms;
    if (act.size() > 32) {
        size_t idx85 = static_cast<size_t>(0.85 * static_cast<double>(act.size() - 1));
        std::nth_element(act.begin(), act.begin() + idx85, act.end());
        sp_rms = act[idx85];
    }
    const float thr = std::max(0.0006f, sp_rms * ratio_to_speech);
    const float thr_lo = thr * 0.25f;
    const float thr_span = 0.75f * thr;
    const float a_atk = std::exp(-1.0f / (0.0010f * static_cast<float>(sr)));
    const float a_rel = std::exp(-1.0f / (0.065f * static_cast<float>(sr)));
    // Guard final 100ms before trailing fade so quiet sentence-ending consonants (/s/, /t/ in "است") stay crisp
    const int tail_guard_start = std::max(0, len - static_cast<int>(0.110f * static_cast<float>(sr)));
    float cur_g = 1.0f;
    for (int i = 0; i < len; ++i) {
        float ri = rms[i];
        float target = 1.0f;
        if (ri <= thr_lo) {
            target = (i >= tail_guard_start) ? 0.35f : 0.0f;
        } else if (ri < thr) {
            float r = (ri - thr_lo) / thr_span;
            target = r * r;
            if (i >= tail_guard_start) target = std::max(0.45f, target);
        }
        float c = (target > cur_g) ? a_atk : a_rel;
        cur_g = c * cur_g + (1.0f - c) * target;
        s[i] *= cur_g;
    }
}

void compact_internal_pauses(std::vector<float>& work, int sr, int max_pause_ms) {
    const int n = static_cast<int>(work.size());
    const int tail_safe = static_cast<int>(0.140f * static_cast<float>(sr));
    if (n <= sr / 3 || n <= tail_safe + 480) return;
    float pk = 0.0f;
    for (int i = 0; i < n; ++i) {
        float ax = std::fabs(work[i]);
        if (ax > pk) pk = ax;
    }
    if (pk < 1e-4f) return;
    const float sil_thr = std::max(0.0045f, pk * 0.015f);
    const int hop = std::max(64, sr / 200); // ~5 ms
    const int max_pause_samp = std::max(hop * 2, (max_pause_ms * sr) / 1000);
    const int scan_end = n - tail_safe;

    std::vector<float> out;
    out.reserve(static_cast<size_t>(n));
    int pos = 0;
    bool in_sil = false;
    int sil_start = 0;
    for (int i = 0; i < scan_end; i += hop) {
        int seg_end = std::min(scan_end, i + hop);
        float seg_max = 0.0f;
        for (int k = i; k < seg_end; ++k) {
            float ax = std::fabs(work[k]);
            if (ax > seg_max) seg_max = ax;
        }
        if (seg_max < sil_thr) {
            if (!in_sil) {
                in_sil = true;
                sil_start = i;
            }
        } else if (in_sil) {
            if (i - sil_start > max_pause_samp) {
                int half = max_pause_samp / 2;
                out.insert(out.end(), work.begin() + pos, work.begin() + sil_start + half);
                pos = i - (max_pause_samp - half);
            }
            in_sil = false;
        }
    }
    if (pos < n) {
        out.insert(out.end(), work.begin() + pos, work.end());
    }
    if (!out.empty()) work.swap(out);
}

int find_pitch_period(const float* s, int offset, int min_p, int max_p) {
    int best_p = min_p;
    float best_diff = 1e30f;
    for (int p = min_p; p <= max_p; p += 2) {
        float diff = 0.0f;
        const float* a = s + offset;
        const float* b = s + offset + p;
        for (int i = 0; i < p; i += 2) {
            diff += std::fabs(a[i] - b[i]);
        }
        float norm = diff / static_cast<float>(p / 2 + 1);
        if (norm < best_diff) {
            best_diff = norm;
            best_p = p;
        }
    }
    int lo = std::max(min_p, best_p - 2);
    int hi = std::min(max_p, best_p + 2);
    int fine_best = best_p;
    float fine_diff = 1e30f;
    for (int cand = lo; cand <= hi; ++cand) {
        float diff = 0.0f;
        const float* a = s + offset;
        const float* b = s + offset + cand;
        for (int i = 0; i < cand; ++i) {
            diff += std::fabs(a[i] - b[i]);
        }
        float norm = diff / static_cast<float>(cand);
        if (norm < fine_diff) {
            fine_diff = norm;
            fine_best = cand;
        }
    }
    return fine_best;
}

inline int16_t float_to_s16(float x) {
    long v = static_cast<long>(std::lrintf(x));
    if (v > 32767L) return 32767;
    if (v < -32768L) return -32768;
    return static_cast<int16_t>(v);
}

} // namespace

AILIN2_DSP_API void AILIN2_CDECL ailin2_clean_span_profile(
    float* samples,
    int len,
    int sample_rate,
    int is_en,
    int profile,
    int* out_start,
    int* out_len
) {
    if (out_start) *out_start = 0;
    if (out_len) *out_len = len;
    if (!samples || len < 256 || sample_rate <= 0) return;

    if (profile == 2) {
        // Legacy v1 (Hybrid 33 / ailin_dsp): pure 90 Hz HPF + 8.8 kHz Butter4 LPF, no Wiener damping
        high_pass(samples, len, sample_rate, 90.0f, 0.7071f);
        low_pass(samples, len, sample_rate, 8800.0f, 0.5411961f);
        low_pass(samples, len, sample_rate, 8800.0f, 1.3065630f);
    } else if (profile == 3 || profile == 4) {
        // Ailin 4 (Mana+Parisa balanced) & Ailin 5 (Deep Parisa): adaptive ultra-clean de-hiss, crisp < 1350 Hz
        high_pass(samples, len, sample_rate, 68.0f, 0.7071f);
        low_pass(samples, len, sample_rate, 8400.0f, 0.5411961f);
        low_pass(samples, len, sample_rate, 8400.0f, 1.3065630f);
        float a_hi = (profile == 3) ? 2.35f : 2.15f;
        wiener_dehiss(samples, len, sample_rate, is_en ? kNoisePsdEn : kNoisePsdFa, a_hi, true, true);
        if (is_en) {
            peaking_eq(samples, len, sample_rate, 220.0f, 0.8f, 0.75f);
            peaking_eq(samples, len, sample_rate, 4400.0f, -0.8f, 0.75f);
        }
    } else if (profile == 1) {
        // Classic (v1.0.0 backup): 75 Hz HPF + 9.4 kHz LPF + fullband Wiener
        high_pass(samples, len, sample_rate, 75.0f, 0.7071f);
        low_pass(samples, len, sample_rate, 9400.0f, 0.5411961f);
        low_pass(samples, len, sample_rate, 9400.0f, 1.3065630f);
        wiener_dehiss(samples, len, sample_rate, is_en ? kNoisePsdEn : kNoisePsdFa, is_en ? 1.65f : 1.90f, false);
        if (is_en) {
            peaking_eq(samples, len, sample_rate, 210.0f, 1.3f, 0.75f);
            peaking_eq(samples, len, sample_rate, 4200.0f, -1.6f, 0.75f);
        }
    } else {
        // Velvet (v1.1.0 default): 58 Hz HPF + preserve < 1250 Hz for clear /b/ onset
        high_pass(samples, len, sample_rate, 58.0f, 0.7071f);
        low_pass(samples, len, sample_rate, 9400.0f, 0.5411961f);
        low_pass(samples, len, sample_rate, 9400.0f, 1.3065630f);
        wiener_dehiss(samples, len, sample_rate, is_en ? kNoisePsdEn : kNoisePsdFa, is_en ? 1.45f : 1.70f, true);
        if (is_en) {
            peaking_eq(samples, len, sample_rate, 230.0f, 0.9f, 0.75f);
            peaking_eq(samples, len, sample_rate, 4500.0f, -0.8f, 0.75f);
        }
    }

    // Match active RMS to 0.14 across FA & EN spans
    double act_sq = 0.0;
    int act_cnt = 0;
    for (int i = 0; i < len; ++i) {
        float ax = samples[i] >= 0.0f ? samples[i] : -samples[i];
        if (ax > 0.01f) {
            act_sq += static_cast<double>(samples[i]) * static_cast<double>(samples[i]);
            ++act_cnt;
        }
    }
    float cur_rms = (act_cnt > 48)
        ? static_cast<float>(std::sqrt(act_sq / static_cast<double>(act_cnt)))
        : 0.0f;
    if (cur_rms > 1e-5f) {
        float gain = std::min(5.0f, 0.14f / cur_rms);
        for (int i = 0; i < len; ++i) samples[i] *= gain;
    }

    // Trim leading/trailing VITS silence padding without clipping /b/ low-frequency voice bar
    std::vector<double> pref(static_cast<size_t>(len) + 1, 0.0);
    for (int i = 0; i < len; ++i) {
        double v = static_cast<double>(samples[i]);
        pref[i + 1] = pref[i] + v * v;
    }
    const int hw = std::max(16, static_cast<int>(0.008f * sample_rate));
    std::vector<float> rms(static_cast<size_t>(len));
    float peak_r = 0.0f;
    for (int i = 0; i < len; ++i) {
        int lo = std::max(0, i - hw);
        int hi = std::min(len, i + hw + 1);
        float val = static_cast<float>(std::sqrt((pref[hi] - pref[lo]) / static_cast<double>(std::max(1, hi - lo)) + 1e-12));
        rms[i] = val;
        if (val > peak_r) peak_r = val;
    }
    if (peak_r < 1e-4f) return;

    int first_act = -1, last_act = -1;
    const float edge_thr_start = (profile == 1)
        ? std::max(0.0020f, peak_r * 0.014f)
        : std::max(0.0010f, peak_r * 0.008f);
    // Preserve quiet final consonants (/s/, /t/, /d/ in "است") at the end of sentences
    const float edge_thr_end = std::max(0.0003f, peak_r * 0.0025f);
    for (int i = 0; i < len; ++i) {
        if (first_act < 0 && rms[i] >= edge_thr_start) first_act = i;
        if (rms[i] >= edge_thr_end) last_act = i;
    }
    if (first_act < 0 || last_act < first_act) return;

    const float pad_start_sec = (profile == 0 || profile >= 3) ? 0.020f : 0.015f;
    const float pad_end_sec = 0.050f;
    const int pad_start = static_cast<int>(pad_start_sec * sample_rate);
    const int pad_end = static_cast<int>(pad_end_sec * sample_rate);
    int s0 = std::max(0, first_act - pad_start);
    int s1 = std::min(len, last_act + pad_end);
    int tlen = std::max(1, s1 - s0);
    int fade = std::min(static_cast<int>(0.003f * sample_rate), tlen / 8);
    if (fade > 0) {
        float inv_f = 1.0f / static_cast<float>(fade);
        for (int i = 0; i < fade; ++i) {
            float w = static_cast<float>(i) * inv_f;
            samples[s0 + i] *= w;
            samples[s0 + tlen - 1 - i] *= w;
        }
    }
    if (out_start) *out_start = s0;
    if (out_len) *out_len = tlen;
}

AILIN2_DSP_API void AILIN2_CDECL ailin2_clean_span(
    float* samples,
    int len,
    int sample_rate,
    int is_en,
    int* out_start,
    int* out_len
) {
    ailin2_clean_span_profile(samples, len, sample_rate, is_en, 0, out_start, out_len);
}

AILIN2_DSP_API int AILIN2_CDECL ailin2_master_max_frames(int in_len, float speed, float pitch) {
    if (in_len <= 0) return 0;
    float eff = std::max(0.20f, speed * pitch);
    return static_cast<int>(std::ceil(static_cast<double>(in_len) / eff)) + 8192;
}

AILIN2_DSP_API int AILIN2_CDECL ailin2_master_stereo_pcm16_profile(
    const float* mono_samples,
    int len,
    int sample_rate,
    float speed,
    float pitch,
    float volume,
    int is_char_mode,
    int profile,
    int16_t* out_stereo_pcm,
    int max_out_frames
) {
    if (!mono_samples || len <= 0 || !out_stereo_pcm || max_out_frames <= 0) return 0;
    if (sample_rate <= 0) sample_rate = 24000;
    volume = std::max(0.0f, std::min(2.0f, volume));
    const bool char_mode = (is_char_mode & 1) != 0;
    const bool force_mono = (is_char_mode & 2) != 0;

    std::vector<float> work(mono_samples, mono_samples + len);
    if (!char_mode && profile >= 3) {
        compact_internal_pauses(work, sample_rate, 52);
        len = static_cast<int>(work.size());
    }

    if (profile == 2) {
        // Legacy v1 (Hybrid 33 / ailin_dsp): exact v1 EQ without heavy compressor
        peaking_eq(work.data(), len, sample_rate, 330.0f, -1.0f, 1.00f);
        peaking_eq(work.data(), len, sample_rate, 2900.0f, 0.9f, 0.90f);
        pause_gate(work.data(), len, sample_rate, char_mode ? 0.008f : 0.016f);
    } else if (profile == 1) {
        // Classic (v1.0.0 backup) bright crisp EQ chain
        peaking_eq(work.data(), len, sample_rate, 190.0f, 1.4f, 0.80f);
        peaking_eq(work.data(), len, sample_rate, 370.0f, -1.6f, 1.00f);
        peaking_eq(work.data(), len, sample_rate, 3100.0f, 2.5f, 0.80f);
        peaking_eq(work.data(), len, sample_rate, 6300.0f, 1.3f, 0.70f);
        pause_gate(work.data(), len, sample_rate, char_mode ? 0.006f : 0.010f);
        soft_compressor(work.data(), len, sample_rate, -17.0f, 2.3f);
    } else {
        // Velvet / Ailin 4 / Ailin 5: smooth velvet EQ + subtle tube warmth + gentler pause gate preserving ending /s t/
        const float inv_warm = 1.0f / std::tanh(1.12f);
        for (int i = 0; i < len; ++i) {
            work[i] = std::tanh(work[i] * 1.12f) * inv_warm;
        }
        peaking_eq(work.data(), len, sample_rate, 210.0f, 1.6f, 0.80f);
        peaking_eq(work.data(), len, sample_rate, 3050.0f, -1.4f, 0.85f);
        peaking_eq(work.data(), len, sample_rate, 6000.0f, -1.5f, 0.75f);
        pause_gate(work.data(), len, sample_rate, char_mode ? 0.006f : (profile >= 3 ? 0.014f : 0.010f));
        soft_compressor(work.data(), len, sample_rate, -17.0f, 2.3f);
    }

    // Active RMS normalize
    const float target_rms = (profile == 2) ? 0.205f : 0.215f;
    double act_sq = 0.0;
    int act_cnt = 0;
    for (int i = 0; i < len; ++i) {
        float ax = work[i] >= 0.0f ? work[i] : -work[i];
        if (ax > 0.02f) {
            act_sq += static_cast<double>(work[i]) * static_cast<double>(work[i]);
            ++act_cnt;
        }
    }
    if (act_cnt > 64) {
        float cur_rms2 = static_cast<float>(std::sqrt(act_sq / static_cast<double>(act_cnt)));
        if (cur_rms2 > 1e-5f) {
            float gain = std::min(3.0f, target_rms / cur_rms2);
            for (int i = 0; i < len; ++i) {
                work[i] *= gain;
                if (std::fabs(work[i]) < 0.00015f) work[i] = 0.0f;
            }
        }
    }

    // WSOLA time-stretch if needed
    std::vector<float> mono_final;
    const bool need_stretch = (std::fabs(speed - 1.0f) >= 0.02f) || (std::fabs(pitch - 1.0f) >= 0.02f);
    if (!need_stretch) {
        mono_final.swap(work);
    } else {
        float time_speed = std::max(0.25f, std::min(4.0f, speed / std::max(0.5f, std::min(2.0f, pitch))));
        std::vector<float> stretched;
        stretched.reserve(static_cast<size_t>(len / time_speed) + 512);
        const int min_period = std::max(32, sample_rate / 420);
        const int max_period = std::min(len / 3, sample_rate / 65);
        if (std::fabs(time_speed - 1.0f) < 0.02f || max_period <= min_period || len < max_period * 3) {
            stretched.swap(work);
        } else {
            int in_pos = 0;
            while (in_pos + max_period * 2 < len) {
                int period = find_pitch_period(work.data(), in_pos, min_period, max_period);
                if (time_speed > 1.0f) {
                    int skip = (time_speed >= 2.0f)
                        ? std::max(period, static_cast<int>(std::lround(period * (time_speed - 1.0f))))
                        : period;
                    int copy_after = (time_speed >= 2.0f)
                        ? 0
                        : std::max(0, static_cast<int>(std::lround(period * (2.0f - time_speed) / (time_speed - 1.0f))));
                    if (in_pos + skip + period >= len) break;
                    const float inv_p = 1.0f / static_cast<float>(period);
                    for (int i = 0; i < period; ++i) {
                        float w = static_cast<float>(i) * inv_p;
                        stretched.push_back(work[in_pos + i] * (1.0f - w) + work[in_pos + skip + i] * w);
                    }
                    in_pos += period + skip;
                    int safe_copy = std::min(copy_after, len - in_pos);
                    if (safe_copy > 0) {
                        stretched.insert(stretched.end(), work.begin() + in_pos, work.begin() + in_pos + safe_copy);
                        in_pos += safe_copy;
                    }
                } else {
                    if (in_pos + period * 2 >= len) break;
                    stretched.insert(stretched.end(), work.begin() + in_pos, work.begin() + in_pos + period);
                    const float inv_p = 1.0f / static_cast<float>(period);
                    int repeats = (time_speed <= 0.5f) ? std::max(1, static_cast<int>(std::lround(1.0f / time_speed)) - 1) : 1;
                    int copy_after = (time_speed <= 0.5f) ? 0 : std::max(0, static_cast<int>(std::lround(period * (2.0f * time_speed - 1.0f) / (1.0f - time_speed))));
                    for (int r = 0; r < repeats; ++r) {
                        for (int i = 0; i < period; ++i) {
                            float w = static_cast<float>(i) * inv_p;
                            stretched.push_back(work[in_pos + period + i] * (1.0f - w) + work[in_pos + i] * w);
                        }
                    }
                    in_pos += period;
                    int safe_copy = std::min(copy_after, len - in_pos);
                    if (safe_copy > 0) {
                        stretched.insert(stretched.end(), work.begin() + in_pos, work.begin() + in_pos + safe_copy);
                        in_pos += safe_copy;
                    }
                }
            }
            if (in_pos < len) {
                stretched.insert(stretched.end(), work.begin() + in_pos, work.end());
            }
        }

        if (std::fabs(pitch - 1.0f) < 0.02f) {
            mono_final.swap(stretched);
        } else {
            const int n_st = static_cast<int>(stretched.size());
            const int out_n = std::max(1, static_cast<int>(n_st / pitch));
            mono_final.resize(out_n);
            for (int i = 0; i < out_n; ++i) {
                float src_idx = static_cast<float>(i) * pitch;
                int i0 = static_cast<int>(src_idx);
                if (i0 >= n_st - 1) {
                    mono_final[i] = stretched[n_st - 1];
                } else {
                    float frac = src_idx - static_cast<float>(i0);
                    mono_final[i] = stretched[i0] * (1.0f - frac) + stretched[i0 + 1] * frac;
                }
            }
        }
    }

    const int n_out = std::min(static_cast<int>(mono_final.size()), max_out_frames);
    if (n_out <= 0) return 0;

    // Zero-echo all-pass stereo doubler (sub-1.5ms spread, 280..6500 Hz) for Stereo; centered pure mono when force_mono is set
    std::vector<float> st_l(n_out);
    std::vector<float> st_r(n_out);
    if (n_out >= 512 && profile != 2 && !force_mono) {
        std::vector<float> band(mono_final.begin(), mono_final.begin() + n_out);
        high_pass(band.data(), n_out, sample_rate, 280.0f, 0.7071f);
        low_pass(band.data(), n_out, sample_rate, 6500.0f, 0.5411961f);
        low_pass(band.data(), n_out, sample_rate, 6500.0f, 1.3065630f);

        std::vector<float> ap_l(n_out);
        std::vector<float> ap_r(n_out);
        allpass1(band.data(), ap_l.data(), n_out, sample_rate, 650.0f);
        allpass1(band.data(), ap_r.data(), n_out, sample_rate, 1450.0f);

        const float kDoubleMix = (profile == 2) ? 0.11f : 0.16f;
        const float w_l = 2.0f * kPi * 0.9f / static_cast<float>(sample_rate);
        const float w_r = 2.0f * kPi * 1.1f / static_cast<float>(sample_rate);
        for (int i = 0; i < n_out; ++i) {
            float ml = static_cast<float>(i) - 16.0f + 2.0f * std::sin(w_l * static_cast<float>(i));
            float mr = static_cast<float>(i) - 32.0f - 2.0f * std::sin(w_r * static_cast<float>(i));
            ml = std::max(0.0f, std::min(static_cast<float>(n_out - 1), ml));
            mr = std::max(0.0f, std::min(static_cast<float>(n_out - 1), mr));
            int i0l = static_cast<int>(ml), i1l = std::min(n_out - 1, i0l + 1);
            int i0r = static_cast<int>(mr), i1r = std::min(n_out - 1, i0r + 1);
            float fl = ml - static_cast<float>(i0l);
            float fr = mr - static_cast<float>(i0r);
            float dl = ap_l[i0l] * (1.0f - fl) + ap_l[i1l] * fl;
            float dr = ap_r[i0r] * (1.0f - fr) + ap_r[i1r] * fr;
            st_l[i] = mono_final[i] + kDoubleMix * dl;
            st_r[i] = mono_final[i] + kDoubleMix * dr;
        }
    } else {
        std::copy(mono_final.begin(), mono_final.begin() + n_out, st_l.begin());
        std::copy(mono_final.begin(), mono_final.begin() + n_out, st_r.begin());
    }

    // Soft limiter at 0.94 + edge fades -> interleaved Stereo PCM16
    float peak = 0.0f;
    for (int i = 0; i < n_out; ++i) {
        peak = std::max(peak, std::max(std::fabs(st_l[i]), std::fabs(st_r[i])));
    }
    if (peak > 0.94f) {
        const float pre_g = (0.94f / peak) * 1.12f;
        const float inv_t = 0.94f / std::tanh(1.12f);
        for (int i = 0; i < n_out; ++i) {
            st_l[i] = std::tanh(st_l[i] * pre_g) * inv_t;
            st_r[i] = std::tanh(st_r[i] * pre_g) * inv_t;
        }
    }

    const int fade = std::min(static_cast<int>(0.005f * sample_rate), n_out / 8);
    if (fade > 0) {
        const float inv_f = 1.0f / static_cast<float>(fade);
        for (int i = 0; i < fade; ++i) {
            float w = static_cast<float>(i) * inv_f;
            st_l[i] *= w;
            st_r[i] *= w;
            st_l[n_out - 1 - i] *= w;
            st_r[n_out - 1 - i] *= w;
        }
    }

    const float scale = volume * 32767.0f;
    for (int i = 0; i < n_out; ++i) {
        out_stereo_pcm[i * 2] = float_to_s16(st_l[i] * scale);
        out_stereo_pcm[i * 2 + 1] = float_to_s16(st_r[i] * scale);
    }
    return n_out;
}

AILIN2_DSP_API int AILIN2_CDECL ailin2_master_stereo_pcm16(
    const float* mono_samples,
    int len,
    int sample_rate,
    float speed,
    float pitch,
    float volume,
    int is_char_mode,
    int16_t* out_stereo_pcm,
    int max_out_frames
) {
    return ailin2_master_stereo_pcm16_profile(
        mono_samples, len, sample_rate, speed, pitch, volume, is_char_mode, 0,
        out_stereo_pcm, max_out_frames
    );
}
