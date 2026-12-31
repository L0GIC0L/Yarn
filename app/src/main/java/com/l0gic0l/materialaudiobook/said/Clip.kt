package com.l0gic0l.materialaudiobook.said

import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.media.MediaMuxer
import com.l0gic0l.materialaudiobook.source.Trouble
import java.io.File
import java.nio.ByteOrder

/** Writes a short stretch of one voice as an M4A file, which every app that takes sound can play. */
internal object Clip {
    /** Blocks. The first and the last moment are made softer, so that it neither begins nor ends with a click. */
    fun write(to: File, rate: Int, sound: FloatArray) {
        if (sound.isEmpty()) throw Trouble("There is no sound at that place.")
        val edge = (rate / 40).coerceAtMost(sound.size / 2)
        val samples = ShortArray(sound.size) { i -> (sound[i].coerceIn(-1f, 1f) * minOf(1f, i / edge.coerceAtLeast(1).toFloat(), (sound.size - 1 - i) / edge.coerceAtLeast(1).toFloat()) * 32_767).toInt().toShort() }
        val format = MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_AAC, rate, 1).apply {
            setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC)
            setInteger(MediaFormat.KEY_BIT_RATE, if (rate < 32_000) 64_000 else 96_000)
        }
        val codec = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_AAC)
        val muxer = MediaMuxer(to.path, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
        try {
            codec.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            codec.start()
            val info = MediaCodec.BufferInfo()
            var fed = 0
            var track = -1
            var all = false
            while (true) {
                if (!all) codec.dequeueInputBuffer(5_000).takeIf { it >= 0 }?.let { i ->
                    val room = codec.getInputBuffer(i)!!.apply { clear() }.order(ByteOrder.nativeOrder())
                    val n = minOf(room.remaining() / 2, samples.size - fed)
                    room.asShortBuffer().put(samples, fed, n)
                    val at = fed * 1_000_000L / rate
                    fed += n
                    all = fed == samples.size
                    codec.queueInputBuffer(i, 0, n * 2, at, if (all) MediaCodec.BUFFER_FLAG_END_OF_STREAM else 0)
                }
                val o = codec.dequeueOutputBuffer(info, 5_000)
                if (o == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) { track = muxer.addTrack(codec.outputFormat); muxer.start() }
                if (o < 0) continue
                // The format has the setup already, so it is no piece of its own.
                if (info.size > 0 && info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG == 0) muxer.writeSampleData(track, codec.getOutputBuffer(o)!!, info)
                codec.releaseOutputBuffer(o, false)
                if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) break
            }
            muxer.stop()
        } catch (e: IllegalStateException) {
            throw Trouble("This phone could not make the clip.", e)
        } finally {
            codec.release()
            runCatching { muxer.release() }
        }
    }
}
