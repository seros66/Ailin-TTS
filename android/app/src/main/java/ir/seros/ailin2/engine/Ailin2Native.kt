package ir.seros.ailin2.engine

/**
 * Native C/C++ bridge for Ailin 2:
 * - Embedded eSpeak NG 1.52.0 offline English G2P (`en-us`)
 * - C++ studio span cleaner & 24 kHz 16-bit Stereo mastering DSP
 */
object Ailin2Native {
    @Volatile
    var isAvailable: Boolean = false
        private set

    init {
        isAvailable = runCatching {
            System.loadLibrary("ailin2_native")
            true
        }.getOrDefault(false)
    }

    external fun nativeInitEspeak(dataParentPath: String): Boolean
    external fun nativeEspeakIpa(text: String): String
    external fun nativeCleanSpan(samples: FloatArray, sampleRate: Int, isEn: Boolean): FloatArray
    external fun nativeMasterStereoPcm16(
        monoSamples: FloatArray,
        sampleRate: Int,
        speed: Float,
        pitch: Float,
        volume: Float,
        isCharMode: Boolean,
    ): ByteArray
}
