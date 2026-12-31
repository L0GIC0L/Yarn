package com.l0gic0l.materialaudiobook.said

import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.Process
import com.l0gic0l.materialaudiobook.data.Ear
import com.l0gic0l.materialaudiobook.data.Journal
import com.l0gic0l.materialaudiobook.source.Trouble
import com.l0gic0l.tritomite.client.Jobs
import com.l0gic0l.tritomite.client.Tritomite
import com.l0gic0l.tritomite.client.TritomiteTrouble
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.sqrt
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.withContext

/** How a model that Yarn has had for itself is moving to Tritomite. */
data class Moving(val ear: Ear, val part: Float = 0f)

/**
 * The models that hear words. They and their engine are in Tritomite, an app of its own that other apps use too. Nothing they
 * hear leaves the phone.
 */
class Voices(private val context: Context, private val scope: CoroutineScope, private val line: Tritomite = Tritomite(context)) {
    /** Where Yarn kept its models up to 0.2.0. */
    private val folder = File(context.noBackupFilesDir, "speech")

    private fun found() = Ear.entries.filter { it.id in line.state.value.parts }.toSet()
    private val have = MutableStateFlow(found())
    /** The models that are there, as of the last look. */
    val there: StateFlow<Set<Ear>> = have.asStateFlow()
    private val going = MutableStateFlow<Moving?>(null)
    val moving: StateFlow<Moving?> = going.asStateFlow()

    /** Whether Tritomite is on the phone. */
    val home: Boolean get() = line.installed

    /** Whether this phone has the memory for [ear]. */
    fun fits(ear: Ear): Boolean = ear == Ear.SMALL || Process.is64Bit() && ActivityManager.MemoryInfo().also { context.getSystemService(ActivityManager::class.java).getMemoryInfo(it) }.totalMem > 5_000_000_000

    /** Opens Tritomite with [ear] on offer, or the page to get Tritomite from. */
    fun opening(ear: Ear? = null): Intent = ((if (ear == null) line.opening() else line.opening(ear.id)) ?: line.getting()).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

    /** Asks Tritomite what is there. */
    suspend fun look() {
        if (line.refresh().here) move()
        have.value = found()
    }

    /** Looks again and again, for as long as it is not cancelled: for pages that wait for a model. */
    suspend fun watch() = line.watch().collect { if (it.here) move(); have.value = found() }

    private val turn = Mutex()

    /** Hands over what an older Yarn has fetched, so that nobody downloads it twice. */
    private suspend fun move() {
        if (!folder.exists() || !turn.tryLock()) return
        try {
            for (ear in Ear.entries) {
                val files = ear.files.map { File(File(folder, ear.name.lowercase()), it) }
                if (!files.all { it.isFile } || !File(files[0].parentFile, "done").exists()) continue
                going.value = Moving(ear)
                line.move(ear.id, files) { n, all -> going.value = Moving(ear, n.toFloat() / all.coerceAtLeast(1)) }
                Journal.note("Speech", "Tritomite has ${ear.name} now")
            }
            withContext(Dispatchers.IO) { folder.deleteRecursively() }
        } catch (e: TritomiteTrouble) {
            // The next look makes another try.
            Journal.note("Speech", "Moving to Tritomite: ${e.message}")
        } finally {
            going.value = null
            turn.unlock()
        }
    }

    /** The words in [sound], which begins at [from] ms. Takes a while, so not for the main thread. */
    fun hear(ear: Ear, sound: FloatArray, rate: Int, from: Long): Pair<List<String>, List<Long>> {
        // Silence has no words, and models make some up.
        if (sound.isEmpty() || sqrt(sound.sumOf { (it * it).toDouble() } / sound.size) < 0.0008) return emptyList<String>() to emptyList()
        val ask = Bundle().apply { putString(Jobs.PART, ear.id); putInt(Jobs.RATE, rate) }
        val bytes = ByteBuffer.allocate(sound.size * 4).order(ByteOrder.LITTLE_ENDIAN).also { it.asFloatBuffer().put(sound) }.array()
        try {
            val heard = runBlocking { line.work(Jobs.WORDS, ask, input = { it.write(bytes) }) }
            return joined(heard.getStringArray(Jobs.TOKENS) ?: emptyArray(), heard.getFloatArray(Jobs.TIMES) ?: FloatArray(0), from)
        } catch (e: TritomiteTrouble) {
            // The model may have been deleted over there.
            scope.launch { look() }
            throw Trouble(e.message ?: "Tritomite could not write that down")
        }
    }

    /** Lets Tritomite give the memory back. */
    fun close() { scope.launch { line.rest() } }

    internal companion object {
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
    }
}
