package com.l0gic0l.materialaudiobook.play

import android.net.Uri
import androidx.media3.common.C
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.HttpDataSource
import androidx.media3.datasource.TransferListener
import java.io.EOFException

/**
 * Fetches a file in pieces of [size] bytes, each with a request of its own. YouTube wants it so, and slows down or
 * refuses whoever asks for a long file at once. Other addresses, which [wants] leaves out, are fetched as they are.
 */
internal class Slices(private val inner: HttpDataSource, private val size: Long = 10L shl 20, private val wants: (Uri) -> Boolean = { it.host.orEmpty().endsWith(".googlevideo.com") }) : DataSource {
    /** What was asked for, or null while a file is fetched in one go. */
    private var asked: DataSpec? = null
    private var at = 0L
    private var end = UNKNOWN
    private var left = 0L

    override fun open(spec: DataSpec): Long {
        if (!wants(spec.uri)) { asked = null; return inner.open(spec) }
        asked = spec
        at = spec.position
        end = if (spec.length == UNKNOWN) UNKNOWN else at + spec.length
        next(spec)
        return end - at
    }

    private fun next(spec: DataSpec) {
        val got = inner.open(spec.buildUpon().setPosition(at).setLength(if (end == UNKNOWN) size else minOf(size, end - at)).build())
        if (end == UNKNOWN) end = header("Content-Range")?.substringAfterLast('/')?.toLongOrNull() ?: header("Content-Length")?.toLongOrNull()?.let { at + it } ?: (at + got)
        left = minOf(got, end - at)
    }

    private fun header(name: String) = inner.responseHeaders.entries.firstOrNull { it.key.equals(name, ignoreCase = true) }?.value?.firstOrNull()

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
        val spec = asked ?: return inner.read(buffer, offset, length)
        if (length == 0) return 0
        if (at >= end) return C.RESULT_END_OF_INPUT
        if (left == 0L) { inner.close(); next(spec) }
        val n = inner.read(buffer, offset, minOf(length.toLong(), left).toInt())
        if (n == C.RESULT_END_OF_INPUT) throw EOFException("The server stopped before the end.")
        at += n
        left -= n
        return n
    }

    override fun addTransferListener(listener: TransferListener) = inner.addTransferListener(listener)
    override fun getUri(): Uri? = inner.uri
    override fun getResponseHeaders(): Map<String, List<String>> = inner.responseHeaders
    override fun close() = inner.close()

    private companion object { const val UNKNOWN = C.LENGTH_UNSET.toLong() }
}
