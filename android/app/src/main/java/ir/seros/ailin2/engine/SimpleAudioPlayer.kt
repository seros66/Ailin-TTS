package ir.seros.ailin2.engine

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import java.util.concurrent.atomic.AtomicLong

/**
 * Streaming 24 kHz stereo PCM-16 AudioTrack wrapper with immediate stop support
 * and clean hardware buffer draining so sentence endings are never clipped.
 */
class SimpleAudioPlayer {
    @Volatile
    private var track: AudioTrack? = null
    private val writtenFrames = AtomicLong(0L)

    fun startStream(): AudioTrack {
        stop()
        writtenFrames.set(0L)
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
                writtenFrames.addAndGet((written / 4).toLong())
                offset += written
            }
        } catch (_: IllegalStateException) {
            // Stopped externally
        }
    }

    fun finishStream(t: AudioTrack, isCancelled: () -> Boolean) {
        try {
            if (!isCancelled() && track === t) {
                val speechFrames = writtenFrames.get()
                if (speechFrames > 0L) {
                    // Pad 160 ms of clean silence and wait for AudioTrack hardware head to clear all speech frames
                    val padBytes = ByteArray(3840 * 4)
                    writeChunk(t, padBytes, isCancelled)
                    val target = speechFrames + 1200L // speech + 50 ms margin
                    val deadline = System.currentTimeMillis() + 1800L
                    while (!isCancelled() && track === t && System.currentTimeMillis() < deadline) {
                        val played = t.playbackHeadPosition.toLong() and 0xFFFFFFFFL
                        if (played >= target) break
                        if (t.playState != AudioTrack.PLAYSTATE_PLAYING) break
                        Thread.sleep(12L)
                    }
                }
                t.stop()
            }
        } catch (_: IllegalStateException) {
            // Stopped externally
        } catch (_: InterruptedException) {
            Thread.currentThread().interrupt()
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
