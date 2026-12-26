package com.l0gic0l.materialaudiobook.source

import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import java.nio.file.Files
import org.junit.Assert.assertEquals
import org.junit.Test

class MarksTest {
    private fun bytes(write: DataOutputStream.() -> Unit) = ByteArrayOutputStream().also { DataOutputStream(it).write() }.toByteArray()
    private fun box(name: String, inside: ByteArray) = bytes { writeInt(inside.size + 8); writeBytes(name); write(inside) }
    private fun read(bytes: ByteArray) = Files.createTempFile("marks", null).let { f -> Files.write(f, bytes); Files.newByteChannel(f).use(Marks::read).also { Files.delete(f) } }

    @Test fun `chapters of an M4B`() {
        val chpl = bytes {
            writeInt(0x01000000); writeInt(0); writeByte(2)
            for ((t, n) in listOf(0L to "Prologue", 615_000_000L to "Über")) { writeLong(t); n.toByteArray().let { writeByte(it.size); write(it) } }
        }
        val file = box("ftyp", ByteArray(8)) + box("mdat", ByteArray(100)) + box("moov", box("mvhd", ByteArray(20)) + box("udta", box("chpl", chpl)))
        assertEquals(listOf("Prologue" to 0L, "Über" to 61_500L), read(file))
    }

    @Test fun `chapters of an MP3`() {
        fun frame(name: String, inside: ByteArray) = bytes { writeBytes(name); writeInt(inside.size); writeShort(0); write(inside) }
        fun chap(id: String, start: Int, title: String) = frame("CHAP", bytes { writeBytes(id); writeByte(0); writeInt(start); writeInt(0); writeInt(-1); writeInt(-1); write(frame("TIT2", bytes { writeByte(3); write(title.toByteArray()) })) })
        val tag = frame("TIT2", bytes { writeByte(0); writeBytes("Book") }) + chap("b", 90_000, "Two") + chap("a", 0, "One") + ByteArray(30)
        val size = tag.size
        assertEquals(listOf("One" to 0L, "Two" to 90_000L), read(bytes { writeBytes("ID3"); writeByte(3); writeByte(0); writeByte(0); for (s in listOf(21, 14, 7, 0)) writeByte(size shr s and 0x7F); write(tag) }))
    }

    @Test fun `other files have none`() {
        assertEquals(emptyList<Any>(), read(ByteArray(3)))
        assertEquals(emptyList<Any>(), read("ID3\u0003\u0000\u0000\u007f\u007f\u007f\u007fCHAP".toByteArray(Charsets.ISO_8859_1)))
    }
}
