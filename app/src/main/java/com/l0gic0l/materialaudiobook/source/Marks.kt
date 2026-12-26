package com.l0gic0l.materialaudiobook.source

import java.nio.ByteBuffer
import java.nio.channels.SeekableByteChannel

/** Finds the chapters written inside an audio file: Nero's in M4B, and those of ID3 tags in MP3. */
object Marks {
    /** Titles, and the milliseconds they start at. A file that makes no sense has none. */
    fun read(file: SeekableByteChannel): List<Pair<String, Long>> = runCatching {
        val head = file.bytes(0, 12) ?: return emptyList()
        when {
            String(head, 0, 3, Charsets.ISO_8859_1) == "ID3" -> id3(file, head)
            String(head, 4, 4, Charsets.ISO_8859_1) == "ftyp" -> mp4(file)
            else -> emptyList()
        }
    }.getOrDefault(emptyList()).sortedBy { it.second }

    private fun SeekableByteChannel.bytes(at: Long, count: Int): ByteArray? {
        if (at < 0 || count < 0 || at + count > size()) return null
        val buffer = ByteBuffer.allocate(count)
        position(at)
        while (buffer.hasRemaining()) if (read(buffer) < 0) return null
        return buffer.array()
    }

    /** Where the contents of the box [name] lie between [from] and [to]. */
    private fun SeekableByteChannel.box(name: String, from: Long, to: Long): LongRange? {
        var at = from
        while (at + 8 <= to) {
            val head = bytes(at, 8) ?: return null
            var size = ByteBuffer.wrap(head).int.toLong() and 0xFFFFFFFFL
            var start = 8
            if (size == 1L) { size = ByteBuffer.wrap(bytes(at + 8, 8) ?: return null).long; start = 16 }
            if (size == 0L) size = to - at
            if (size < start) return null
            if (String(head, 4, 4, Charsets.ISO_8859_1) == name) return at + start until minOf(at + size, to)
            at += size
        }
        return null
    }

    private fun mp4(file: SeekableByteChannel): List<Pair<String, Long>> {
        val moov = file.box("moov", 0, file.size()) ?: return emptyList()
        val udta = file.box("udta", moov.first, moov.last + 1) ?: return emptyList()
        val chpl = file.box("chpl", udta.first, udta.last + 1) ?: return emptyList()
        val b = ByteBuffer.wrap(file.bytes(chpl.first, (chpl.last - chpl.first + 1).toInt().coerceAtMost(1 shl 20)) ?: return emptyList())
        // The version, three bytes of flags, four that mean nothing from version 1 on, and the count.
        val version = b.get().toInt()
        b.position(if (version == 0) 4 else 8)
        val count = b.get().toInt() and 0xFF
        return (0 until count).mapNotNull {
            if (b.remaining() < 9) return@mapNotNull null
            val start = b.long / 10_000
            val name = ByteArray((b.get().toInt() and 0xFF).coerceAtMost(b.remaining())).also(b::get)
            String(name, Charsets.UTF_8) to start
        }
    }

    private fun synchsafe(b: ByteArray, at: Int) = (0..3).fold(0) { n, i -> n shl 7 or (b[at + i].toInt() and 0x7F) }

    private fun id3(file: SeekableByteChannel, head: ByteArray): List<Pair<String, Long>> {
        val version = head[3].toInt()
        if (version !in 3..4) return emptyList()
        val tag = file.bytes(10, synchsafe(head, 6).coerceAtMost(32 shl 20).coerceAtMost((file.size() - 10).toInt())) ?: return emptyList()
        val found = ArrayList<Pair<String, Long>>()
        frames(tag, 0, tag.size, version) { name, from, to ->
            if (name != "CHAP") return@frames
            val times = (from until to).first { tag[it].toInt() == 0 } + 1
            val start = ByteBuffer.wrap(tag, times, 4).int.toLong() and 0xFFFFFFFFL
            var title = "Chapter ${found.size + 1}"
            frames(tag, times + 16, to, version) { inner, a, z -> if (inner == "TIT2") title = words(tag, a, z).ifEmpty { title } }
            found += title to start
        }
        return found
    }

    private fun frames(b: ByteArray, from: Int, to: Int, version: Int, each: (String, Int, Int) -> Unit) {
        var at = from
        while (at + 10 <= to && b[at].toInt() != 0) {
            val size = if (version == 4) synchsafe(b, at + 4) else ByteBuffer.wrap(b, at + 4, 4).int
            if (size < 0 || at + 10 + size > to) return
            each(String(b, at, 4, Charsets.ISO_8859_1), at + 10, at + 10 + size)
            at += 10 + size
        }
    }

    private fun words(b: ByteArray, from: Int, to: Int): String {
        val set = when (b[from].toInt()) { 1 -> Charsets.UTF_16; 2 -> Charsets.UTF_16BE; 3 -> Charsets.UTF_8; else -> Charsets.ISO_8859_1 }
        return String(b, from + 1, to - from - 1, set).trim('\u0000', ' ')
    }
}
