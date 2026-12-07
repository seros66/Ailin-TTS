package ir.seros.ailin2.engine

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack

/**
 * Streaming 24 kHz stereo PCM-16 AudioTrack wrapper with immediate stop support.
 * Keeps a single AudioTrack open across chunks of one utterance for gapless playback.
 */
class SimpleAudioPlayer {
    @Volatile
    private var track: AudioTrack? = null

    fun startStream(): AudioTrack {
        stop()
        val minBuf = AudioTrack.getMinBufferSize(
            AvaEngine.SAMPLE_RATE,
            AudioFormat.CHANNEL_OUT_STEREO,
            AudioFormat.ENCODING_PCM_16BIT,
        )
        val t = AudioTrack.Builder()
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_ASSISTANCE_ACCESSIBILITY)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                    .build()
            )
            .setAudioFormat(
                AudioFormat.Builder()
                    .setSampleRate(AvaEngine.SAMPLE_RATE)
                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .setChannelMask(AudioFormat.CHANNEL_OUT_STEREO)
                    .build()
            )
            .setBufferSizeInBytes(maxOf(minBuf * 2, 32768))
            .setTransferMode(AudioTrack.MODE_STREAM)
            .build()
        track = t
        t.play()
        return t
    }

    fun writeChunk(t: AudioTrack, pcm16: ByteArray, isCancelled: () -> Boolean) {
        if (pcm16.isEmpty() || isCancelled()) return
        try {
            var offset = 0
            val chunk = 4096
            while (offset < pcm16.size && !isCancelled()) {
                val len = minOf(chunk, pcm16.size - offset)
                val written = t.write(pcm16, offset, len)
                if (written <= 0) break
                offset += written
            }
        } catch (_: IllegalStateException) {
            // Stopped externally
        }
    }

    fun finishStream(t: AudioTrack, isCancelled: () -> Boolean) {
        try {
            if (!isCancelled()) {
                t.stop()
            }
        } catch (_: IllegalStateException) {
            // Stopped externally
        } finally {
            runCatching { t.release() }
            if (track === t) track = null
        }
    }

    fun stop() {
        val t = track ?: return
        track = null
        runCatching {
            t.pause()
            t.flush()
            t.stop()
            t.release()
        }
    }
}
