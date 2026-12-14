#pragma once
#include <cstdint>

#if defined(_WIN32)
  #define AILIN2_CDECL __cdecl
  #ifdef AILIN2_DSP_EXPORTS
    #define AILIN2_DSP_API extern "C" __declspec(dllexport)
  #else
    #define AILIN2_DSP_API extern "C"
  #endif
#else
  #define AILIN2_CDECL
  #define AILIN2_DSP_API extern "C" __attribute__((visibility("default")))
#endif

// Voice profiles: 0 = Velvet (current default), 1 = Classic (v1.0.0 backup), 2 = Legacy v1 (original Hybrid 33)
AILIN2_DSP_API void AILIN2_CDECL ailin2_clean_span_profile(
    float* samples,
    int len,
    int sample_rate,
    int is_en,
    int profile,
    int* out_start,
    int* out_len);

AILIN2_DSP_API void AILIN2_CDECL ailin2_clean_span(
    float* samples,
    int len,
    int sample_rate,
    int is_en,
    int* out_start,
    int* out_len);

AILIN2_DSP_API int AILIN2_CDECL ailin2_master_max_frames(int in_len, float speed, float pitch);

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
    int max_out_frames);

AILIN2_DSP_API int AILIN2_CDECL ailin2_master_stereo_pcm16(
    const float* mono_samples,
    int len,
    int sample_rate,
    float speed,
    float pitch,
    float volume,
    int is_char_mode,
    int16_t* out_stereo_pcm,
    int max_out_frames);
