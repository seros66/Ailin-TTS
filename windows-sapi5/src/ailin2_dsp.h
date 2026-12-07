#pragma once
#include <cstdint>

#ifdef AILIN2_DSP_EXPORTS
#define AILIN2_DSP_API extern "C" __declspec(dllexport)
#else
#define AILIN2_DSP_API extern "C"
#endif

AILIN2_DSP_API void __cdecl ailin2_clean_span(
    float* samples,
    int len,
    int sample_rate,
    int is_en,
    int* out_start,
    int* out_len);

AILIN2_DSP_API int __cdecl ailin2_master_max_frames(int in_len, float speed, float pitch);

AILIN2_DSP_API int __cdecl ailin2_master_stereo_pcm16(
    const float* mono_samples,
    int len,
    int sample_rate,
    float speed,
    float pitch,
    float volume,
    int is_char_mode,
    int16_t* out_stereo_pcm,
    int max_out_frames);
