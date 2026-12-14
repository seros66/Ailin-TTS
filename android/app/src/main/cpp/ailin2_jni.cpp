#include <jni.h>
#include <algorithm>
#include <mutex>
#include <string>
#include <vector>

#include "ailin2_dsp.h"
#include "espeak-ng/speak_lib.h"

namespace {
std::mutex g_espeak_mtx;
bool g_espeak_ready = false;
} // namespace

extern "C" {

JNIEXPORT jboolean JNICALL
Java_ir_seros_ailin2_engine_Ailin2Native_nativeInitEspeak(
    JNIEnv* env, jclass, jstring dataParentPath
) {
    if (!dataParentPath) return JNI_FALSE;
    const char* raw = env->GetStringUTFChars(dataParentPath, nullptr);
    if (!raw) return JNI_FALSE;
    std::string path(raw);
    env->ReleaseStringUTFChars(dataParentPath, raw);

    std::lock_guard<std::mutex> lock(g_espeak_mtx);
    if (g_espeak_ready) return JNI_TRUE;
    int sr = espeak_Initialize(AUDIO_OUTPUT_SYNCHRONOUS, 0, path.c_str(), espeakINITIALIZE_DONT_EXIT);
    if (sr > 0 && espeak_SetVoiceByName("en-us") == EE_OK) {
        g_espeak_ready = true;
        return JNI_TRUE;
    }
    return JNI_FALSE;
}

JNIEXPORT jstring JNICALL
Java_ir_seros_ailin2_engine_Ailin2Native_nativeEspeakIpa(
    JNIEnv* env, jclass, jstring text
) {
    if (!text) return env->NewStringUTF("");
    const char* raw = env->GetStringUTFChars(text, nullptr);
    if (!raw) return env->NewStringUTF("");
    std::string input(raw);
    env->ReleaseStringUTFChars(text, raw);

    std::lock_guard<std::mutex> lock(g_espeak_mtx);
    if (!g_espeak_ready) return env->NewStringUTF("");

    const void* ptr = input.c_str();
    std::string ipa;
    constexpr int kIpaZwjMode = (0x200d << 8) | espeakPHONEMES_IPA | espeakPHONEMES_TIE;
    while (ptr && *reinterpret_cast<const char*>(ptr) != '\0') {
        const void* prev = ptr;
        const char* ph = espeak_TextToPhonemes(&ptr, espeakCHARS_UTF8, kIpaZwjMode);
        if (!ph) break;
        if (ph[0]) {
            if (!ipa.empty()) ipa.push_back(' ');
            ipa += ph;
        }
        if (ptr == prev) break;
    }
    return env->NewStringUTF(ipa.c_str());
}

JNIEXPORT jfloatArray JNICALL
Java_ir_seros_ailin2_engine_Ailin2Native_nativeCleanSpanProfile(
    JNIEnv* env, jclass, jfloatArray samples, jint sampleRate, jboolean isEn, jint profile
) {
    if (!samples) return env->NewFloatArray(0);
    jsize len = env->GetArrayLength(samples);
    if (len <= 0) return env->NewFloatArray(0);

    std::vector<float> buf(static_cast<size_t>(len));
    env->GetFloatArrayRegion(samples, 0, len, buf.data());

    int outStart = 0;
    int outLen = len;
    ailin2_clean_span_profile(buf.data(), len, sampleRate, isEn ? 1 : 0, profile, &outStart, &outLen);
    if (outLen <= 0 || outStart < 0 || outStart + outLen > len) {
        return env->NewFloatArray(0);
    }
    jfloatArray out = env->NewFloatArray(outLen);
    if (out) {
        env->SetFloatArrayRegion(out, 0, outLen, buf.data() + outStart);
    }
    return out;
}

JNIEXPORT jfloatArray JNICALL
Java_ir_seros_ailin2_engine_Ailin2Native_nativeCleanSpan(
    JNIEnv* env, jclass clazz, jfloatArray samples, jint sampleRate, jboolean isEn
) {
    return Java_ir_seros_ailin2_engine_Ailin2Native_nativeCleanSpanProfile(env, clazz, samples, sampleRate, isEn, 0);
}

JNIEXPORT jbyteArray JNICALL
Java_ir_seros_ailin2_engine_Ailin2Native_nativeMasterStereoPcm16Profile(
    JNIEnv* env, jclass,
    jfloatArray monoSamples, jint sampleRate,
    jfloat speed, jfloat pitch, jfloat volume, jboolean isCharMode, jint profile
) {
    if (!monoSamples) return env->NewByteArray(0);
    jsize len = env->GetArrayLength(monoSamples);
    if (len <= 0) return env->NewByteArray(0);

    std::vector<float> buf(static_cast<size_t>(len));
    env->GetFloatArrayRegion(monoSamples, 0, len, buf.data());

    int maxFrames = ailin2_master_max_frames(len, speed, pitch);
    if (maxFrames <= 0) return env->NewByteArray(0);
    std::vector<int16_t> pcm(static_cast<size_t>(maxFrames) * 2);
    int outFrames = ailin2_master_stereo_pcm16_profile(
        buf.data(), len, sampleRate, speed, pitch, volume, isCharMode ? 1 : 0, profile,
        pcm.data(), maxFrames
    );
    if (outFrames <= 0) return env->NewByteArray(0);

    jsize nBytes = static_cast<jsize>(outFrames * 4);
    jbyteArray out = env->NewByteArray(nBytes);
    if (out) {
        env->SetByteArrayRegion(out, 0, nBytes, reinterpret_cast<const jbyte*>(pcm.data()));
    }
    return out;
}

JNIEXPORT jbyteArray JNICALL
Java_ir_seros_ailin2_engine_Ailin2Native_nativeMasterStereoPcm16(
    JNIEnv* env, jclass clazz,
    jfloatArray monoSamples, jint sampleRate,
    jfloat speed, jfloat pitch, jfloat volume, jboolean isCharMode
) {
    return Java_ir_seros_ailin2_engine_Ailin2Native_nativeMasterStereoPcm16Profile(
        env, clazz, monoSamples, sampleRate, speed, pitch, volume, isCharMode, 0
    );
}

} // extern "C"
