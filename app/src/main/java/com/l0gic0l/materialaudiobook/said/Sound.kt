package com.l0gic0l.materialaudiobook.said

import android.media.AudioFormat
import android.media.MediaCodec
import android.media.MediaFormat
import android.net.Uri
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.extractor.DefaultExtractorsFactory
import androidx.media3.inspector.MediaExtractorCompat
import com.l0gic0l.materialaudiobook.source.Trouble
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** One channel of sound that begins at [from] ms. */
class Take(val from: Long, val rate: Int, val sound: FloatArray) { val until: Long get() = from + sound.size * 1000L / rate }

/** Reads sound out of files and streams with the same parts as the player, so that both mean the same by a time. */
@UnstableApi
class Sound(private val sources: DataSource.Factory) {
    /** Gives [onTake] what lies between [from] and [until], cut where it is quiet, until it answers false. Blocks. */
    fun read(address: Uri, from: Long, until: Long, onTake: (Take) -> Boolean) {
        val extractor = MediaExtractorCompat(DefaultExtractorsFactory().setConstantBitrateSeekingEnabled(true), sources)
        var codec: MediaCodec? = null
        try {
            extractor.setDataSource(address, 0)
            val n = (0 until extractor.trackCount).firstOrNull { extractor.getTrackFormat(it).getString(MediaFormat.KEY_MIME).orEmpty().startsWith("audio/") } ?: throw Trouble("There is no sound in that file.")
            val format = extractor.getTrackFormat(n)
            extractor.selectTrack(n)
            extractor.seekTo(from * 1000, MediaExtractorCompat.SEEK_TO_PREVIOUS_SYNC)
            val c = MediaCodec.createDecoderByType(format.getString(MediaFormat.KEY_MIME)!!).also { codec = it }
            c.configure(format, null, null, 0)
            c.start()
            val cuts = Cuts(onTake)
            val info = MediaCodec.BufferInfo()
            var given = false
            var out = c.outputFormat
            while (true) {
                if (!given) {
                    val i = c.dequeueInputBuffer(10_000)
                    if (i >= 0) {
                        val size = if (extractor.sampleTime / 1000 > until) -1 else extractor.readSampleData(c.getInputBuffer(i)!!, 0)
                        if (size < 0) { c.queueInputBuffer(i, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM); given = true }
                        else { c.queueInputBuffer(i, 0, size, extractor.sampleTime, 0); extractor.advance() }
                    }
                }
                val o = c.dequeueOutputBuffer(info, 10_000)
                if (o == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) out = c.outputFormat
                if (o < 0) continue
                val rate = out.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                val floats = out.containsKey(MediaFormat.KEY_PCM_ENCODING) && out.getInteger(MediaFormat.KEY_PCM_ENCODING) == AudioFormat.ENCODING_PCM_FLOAT
                val mono = mono(c.getOutputBuffer(o)!!.apply { position(info.offset); limit(info.offset + info.size) }, out.getInteger(MediaFormat.KEY_CHANNEL_COUNT), floats)
                c.releaseOutputBuffer(o, false)
                val end = info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0
                // The first samples can lie before the place that was asked for.
                val at = info.presentationTimeUs / 1000
                val skip = ((from - at) * rate / 1000).coerceIn(0, mono.size.toLong()).toInt()
                val keep = ((until - at) * rate / 1000).coerceIn(skip.toLong(), mono.size.toLong()).toInt()
                if (keep > skip && !cuts.add(at + skip * 1000L / rate, rate, mono.copyOfRange(skip, keep))) return
                if (end || at >= until) break
            }
            cuts.finish(until)
        } finally {
            runCatching { codec?.stop() }
            codec?.release()
            extractor.release()
        }
    }

    private fun mono(from: ByteBuffer, channels: Int, floats: Boolean): FloatArray {
        from.order(ByteOrder.nativeOrder())
        val n = from.remaining() / channels / if (floats) 4 else 2
        return FloatArray(n) { var s = 0f; repeat(channels) { s += if (floats) from.getFloat() else from.getShort() / 32768f }; s / channels }
    }
}

/** Cuts sound into takes of 12 to 24 seconds, each at the quietest moment there is, so that no word is torn. */
internal class Cuts(private val onTake: (Take) -> Boolean) {
    private var buffer = FloatArray(0)
    private var size = 0
    private var from = 0L
    private var rate = 0

    /** False when nobody wants more. */
    fun add(at: Long, rate: Int, sound: FloatArray): Boolean {
        if (size == 0) { from = at; this.rate = rate; if (buffer.size < rate * MOST) buffer = FloatArray(rate * (MOST + 2)) }
        if (size + sound.size > buffer.size) buffer = buffer.copyOf(size + sound.size + rate)
        sound.copyInto(buffer, size)
        size += sound.size
        while (size >= rate * MOST) if (!cut(quietest())) return false
        return true
    }

    /** What is left is the last take. It reaches to [until], as a file can be a little shorter than it says. */
    fun finish(until: Long) { if (size > 0) cut(size) else if (rate == 0) onTake(Take(until, 16_000, FloatArray(0))) }

    private fun cut(n: Int): Boolean {
        val take = Take(from, rate, buffer.copyOf(n))
        buffer.copyInto(buffer, 0, n, size)
        size -= n
        from += n * 1000L / rate
        return onTake(take)
    }

    private fun quietest(): Int {
        val step = rate / 20
        // The mean over a fifth of a second, looked at every twentieth.
        val loud = FloatArray(size / step) { k -> var s = 0f; for (i in k * step until (k + 1) * step) s += buffer[i] * buffer[i]; s }
        val first = LEAST * 20
        val best = (first until loud.size - 4).minByOrNull { k -> loud[k] + loud[k + 1] + loud[k + 2] + loud[k + 3] } ?: return size
        return (best + 2) * step
    }

    private companion object { const val LEAST = 12; const val MOST = 24 }
}
