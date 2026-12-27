package com.l0gic0l.materialaudiobook.said

import android.app.ActivityManager
import android.content.Context
import android.os.Process
import com.k2fsa.sherpa.onnx.OfflineModelConfig
import com.k2fsa.sherpa.onnx.OfflineNemoEncDecCtcModelConfig
import com.k2fsa.sherpa.onnx.OfflineRecognizer
import com.k2fsa.sherpa.onnx.OfflineRecognizerConfig
import com.k2fsa.sherpa.onnx.OfflineTransducerModelConfig
import com.l0gic0l.materialaudiobook.data.Ear
import com.l0gic0l.materialaudiobook.data.Journal
import com.l0gic0l.materialaudiobook.data.Track
import com.l0gic0l.materialaudiobook.source.Trouble
import com.l0gic0l.materialaudiobook.work.DownloadWorker
import java.io.File
import java.io.InputStream
import java.security.MessageDigest
import kotlin.math.sqrt
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.runInterruptible
import okhttp3.OkHttpClient
import org.apache.commons.compress.archivers.tar.TarArchiveInputStream
import org.apache.commons.compress.compressors.bzip2.BZip2CompressorInputStream

/** How the fetching of a model is doing. */
data class Getting(val ear: Ear, val part: Float = 0f, val unpacking: Boolean = false, val trouble: String? = null)

/** The models that hear words, and the one that is at work. Nothing they hear leaves the phone. */
class Voices(private val context: Context, private val client: () -> OkHttpClient, private val scope: CoroutineScope) {
    private val folder = File(context.noBackupFilesDir, "speech")
    private fun homeOf(ear: Ear) = File(folder, ear.name.lowercase())

    private val have = MutableStateFlow(Ear.entries.filter { File(homeOf(it), DONE).exists() }.toSet())
    /** The models that are on the phone. */
    val there: StateFlow<Set<Ear>> = have.asStateFlow()
    private val going = MutableStateFlow<Getting?>(null)
    val getting: StateFlow<Getting?> = going.asStateFlow()
    private var job: Job? = null

    /** Whether this phone has the memory for [ear]. */
    fun fits(ear: Ear): Boolean = ear == Ear.SMALL || Process.is64Bit() && ActivityManager.MemoryInfo().also { context.getSystemService(ActivityManager::class.java).getMemoryInfo(it) }.totalMem > 5_000_000_000

    fun fetch(ear: Ear, onDone: () -> Unit = {}) {
        if (going.value?.trouble == null && going.value != null) return
        going.value = Getting(ear)
        job = scope.launch {
            try {
                folder.mkdirs()
                val packed = DownloadWorker.fetch(client(), Track(ear.label, ear.url), folder, ear.name.lowercase()) { p -> going.value = Getting(ear, p) }
                going.value = Getting(ear, 1f, unpacking = true)
                runInterruptible(Dispatchers.IO) {
                    try {
                        val home = homeOf(ear).apply { deleteRecursively(); mkdirs() }
                        packed.inputStream().buffered().use { unpack(it, home, ear.sha) }
                        File(home, DONE).createNewFile()
                    } finally {
                        packed.delete()
                    }
                }
                have.update { it + ear }
                going.value = null
                onDone()
            } catch (e: CancellationException) {
                going.value = null
                throw e
            } catch (e: Exception) {
                Journal.note("Speech", "Fetching ${ear.name}: $e")
                going.value = Getting(ear, trouble = if (e is Trouble) e.message else "The download broke off. Try again.")
            }
        }
    }

    fun stop() { job?.cancel() }

    fun delete(ear: Ear) {
        close()
        have.update { it - ear }
        scope.launch(Dispatchers.IO) { homeOf(ear).deleteRecursively() }
    }

    private var loaded: Pair<Ear, OfflineRecognizer>? = null

    /** The words in [sound], which begins at [from] ms. Takes a while, so not for the main thread. */
    @Synchronized fun hear(ear: Ear, sound: FloatArray, rate: Int, from: Long): Pair<List<String>, List<Long>> {
        // Silence has no words, and models make some up.
        if (sound.isEmpty() || sqrt(sound.sumOf { (it * it).toDouble() } / sound.size) < 0.0008) return emptyList<String>() to emptyList()
        val at = loaded?.takeIf { it.first == ear }?.second ?: load(ear)
        val stream = at.createStream()
        try {
            stream.acceptWaveform(sound, rate)
            at.decode(stream)
            return at.getResult(stream).let { joined(it.tokens, it.timestamps, from) }
        } finally {
            stream.release()
        }
    }

    private fun load(ear: Ear): OfflineRecognizer {
        close()
        val home = homeOf(ear)
        fun path(name: String) = File(home, name).path
        val threads = (Runtime.getRuntime().availableProcessors() / 2).coerceIn(1, 4)
        val model = when (ear) {
            Ear.SMALL -> OfflineModelConfig(nemo = OfflineNemoEncDecCtcModelConfig(model = path("model.int8.onnx")), tokens = path("tokens.txt"), numThreads = threads)
            Ear.LARGE -> OfflineModelConfig(transducer = OfflineTransducerModelConfig(encoder = path("encoder.int8.onnx"), decoder = path("decoder.int8.onnx"), joiner = path("joiner.int8.onnx")), tokens = path("tokens.txt"), modelType = "nemo_transducer", numThreads = threads)
        }
        val start = System.currentTimeMillis()
        return OfflineRecognizer(null, OfflineRecognizerConfig(modelConfig = model)).also { loaded = ear to it; Journal.note("Speech", "Loaded ${ear.name} in ${System.currentTimeMillis() - start} ms") }
    }

    /** Gives the memory back. */
    @Synchronized fun close() { loaded?.second?.release(); loaded = null }

    internal companion object {
        private const val DONE = "done"

        /** Puts the pieces of words that a model gives together. A piece that begins a word has a space in front. */
        fun joined(tokens: Array<String>, times: FloatArray, from: Long): Pair<List<String>, List<Long>> {
            val words = ArrayList<StringBuilder>()
            val at = ArrayList<Long>()
            for ((i, t) in tokens.withIndex()) {
                val piece = t.replace('\u2581', ' ')
                val text = piece.trim()
                if (text.startsWith("<") && text.endsWith(">")) continue
                if (words.isEmpty() || piece.startsWith(" ") && (text.isEmpty() || text.any { it.isLetterOrDigit() } || text[0] in "\"\u201C\u2018(")) {
                    if (words.lastOrNull()?.isEmpty() == true) { words.removeAt(words.lastIndex); at.removeAt(at.lastIndex) }
                    words += StringBuilder(text)
                    // Models notice a word a little after it begins.
                    at += from + ((times.getOrElse(i) { 0f } * 1000).toLong() - 80).coerceAtLeast(0)
                } else words.last().append(text)
            }
            if (words.lastOrNull()?.isEmpty() == true) { words.removeAt(words.lastIndex); at.removeAt(at.lastIndex) }
            return words.map { it.toString() } to at
        }

        /** Unpacks the files at the top of an archive, and makes sure it is the one that was meant. */
        fun unpack(from: InputStream, into: File, sha: String) {
            val digest = MessageDigest.getInstance("SHA-256")
            val seen = object : InputStream() {
                override fun read(): Int = from.read().also { if (it >= 0) digest.update(it.toByte()) }
                override fun read(b: ByteArray, off: Int, len: Int): Int = from.read(b, off, len).also { if (it > 0) digest.update(b, off, it) }
            }
            val tar = TarArchiveInputStream(BZip2CompressorInputStream(seen.buffered(1 shl 16)))
            while (true) {
                val e = tar.nextEntry ?: break
                // One folder holds the files of the model, and a further one some recordings to try it with.
                val path = e.name.split('/').filter { it.isNotEmpty() && it != "." }
                if (e.isDirectory || path.size != 2 || ".." in path) continue
                File(into, path[1]).outputStream().use { tar.copyTo(it) }
            }
            val rest = ByteArray(1 shl 16)
            while (seen.read(rest, 0, rest.size) >= 0) Unit
            if (digest.digest().joinToString("") { "%02x".format(it) } != sha) { into.deleteRecursively(); throw Trouble("The download was damaged. Try again.") }
            if (!File(into, "tokens.txt").exists()) throw Trouble("The speech model is not what was expected.")
        }
    }
}
