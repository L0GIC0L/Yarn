package com.l0gic0l.materialaudiobook.play

import android.net.Uri
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.util.ParsableByteArray
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.FileDataSource
import androidx.media3.extractor.DefaultExtractorInput
import androidx.media3.extractor.ExtractorOutput
import androidx.media3.extractor.PositionHolder
import androidx.media3.extractor.SeekMap
import androidx.media3.extractor.TrackOutput
import androidx.media3.extractor.mp3.Mp3Extractor
import androidx.media3.common.DataReader
import com.l0gic0l.materialaudiobook.data.Noise
import java.io.File
import kotlin.math.abs
import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class AmbienceTest {
    /** What the player gets to know about a file before it plays it. */
    private fun format(file: File): Format {
        var found: Format? = null
        val track = object : TrackOutput {
            override fun format(format: Format) { found = format }
            override fun sampleData(input: DataReader, length: Int, allowEndOfInput: Boolean, sampleDataPart: Int): Int = input.read(ByteArray(length), 0, length)
            override fun sampleData(data: ParsableByteArray, length: Int, sampleDataPart: Int) = data.skipBytes(length)
            override fun sampleMetadata(timeUs: Long, flags: Int, size: Int, offset: Int, cryptoData: TrackOutput.CryptoData?) = Unit
        }
        val source = FileDataSource().apply { open(DataSpec(Uri.fromFile(file))) }
        val input = DefaultExtractorInput(source, 0, file.length())
        val extractor = Mp3Extractor()
        assertTrue(extractor.sniff(input))
        input.resetPeekPosition()
        extractor.init(object : ExtractorOutput {
            override fun track(id: Int, type: Int): TrackOutput = track
            override fun endTracks() = Unit
            override fun seekMap(seekMap: SeekMap) = Unit
        })
        while (found == null && extractor.read(input, PositionHolder()) != C.RESULT_END_OF_INPUT) Unit
        return found!!
    }

    @Test fun `every sound is there and says what to cut at its ends, so that it repeats without a gap`() {
        for (n in Noise.entries - Noise.NONE) {
            val f = format(File("src/main/assets", n.file))
            assertTrue("$n: ${f.encoderDelay} ${f.encoderPadding}", f.encoderDelay > 0 && f.encoderPadding > 0)
            assertEquals("$n", 2, f.channelCount)
        }
    }

    @Test fun `half the way up is a quarter of the loudness`() = assertEquals(0.25f, Beside.gain(50), 1e-6f)

    @Test fun `pieces stay inside of the recording and come from other places`() {
        val r = Random(7)
        for (n in Noise.entries.filter { it.seconds > 0 }) {
            var last: Piece? = null
            var near = 0
            repeat(500) {
                val p = Ambience.draw(n, last, r)
                assertTrue("$n: $p", p.from >= 0 && p.lasts > 0 && p.from + (p.lasts + 2 * Ambience.FADE) * p.speed <= n.seconds * 1000f + 1)
                last?.let { if (abs(it.from - p.from) < n.seconds * 10) near++ }
                last = p
            }
            assertTrue("$n: $near", near < 25)
        }
    }
}
