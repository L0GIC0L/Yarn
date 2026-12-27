package com.l0gic0l.materialaudiobook.play

import kotlin.math.abs
import kotlin.math.pow
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/** Something that is heard beside the book for as long as the book plays. All of it runs on the main thread. */
abstract class Beside<T>(scope: CoroutineScope, private val nothing: T) {
    /** [level] is how loud it is meant to be, [with] how loud the player is, which gets quieter before sleep. */
    private data class Wish<T>(val what: T, val on: Boolean = false, val level: Float = 0f, val with: Float = 1f, val trial: Long = 0)
    private val wish = MutableStateFlow(Wish(nothing))

    /** How loud it is now. It comes and goes softly. */
    private var now = 0f

    init {
        scope.launch { wish.map { Triple(it.what, it.on, it.trial) }.distinctUntilChanged().collectLatest { (what, on, trial) -> if (what != nothing && (on || trial > 0)) play(what, on) } }
    }

    fun choose(what: T, percent: Int) = wish.update { it.copy(what = what, level = gain(percent)) }
    fun louder(percent: Int) = wish.update { it.copy(level = gain(percent)) }
    fun playing(on: Boolean) = wish.update { if (it.on == on) it else it.copy(on = on, trial = 0) }
    fun with(volume: Float) = wish.update { it.copy(with = volume) }
    /** Lets it be heard for a few seconds, also while no book plays. */
    fun trial() = wish.update { if (it.on) it else it.copy(trial = it.trial + 1) }

    /** Begins, or goes on where it was. */
    protected abstract fun begin(what: T)
    /** Runs as long as there is something to hear. */
    protected open suspend fun keep(what: T) = Unit
    /** Waits until there is something to hear. */
    protected open suspend fun ready() = Unit
    protected abstract fun loud(volume: Float)
    protected abstract fun end()

    private suspend fun play(what: T, on: Boolean) {
        begin(what)
        try {
            coroutineScope {
                val work = launch { launch { follow() }; keep(what) }
                if (!on) { withTimeoutOrNull(60_000) { ready() }; delay(TRIAL); work.cancel() }
            }
        } finally {
            withContext(NonCancellable) {
                repeat(10) { now *= 0.65f; loud(now); delay(25) }
                now = 0f
                loud(0f)
                end()
            }
        }
    }

    private suspend fun follow() = wish.map { it.level * it.with }.distinctUntilChanged().collectLatest { to ->
        while (abs(to - now) > 0.002f) { now += (to - now) * 0.12f; loud(now); delay(30) }
        now = to
        loud(now)
    }

    companion object {
        private const val TRIAL = 6_000L
        /** Ears hear loudness by steps, not by amounts. */
        internal fun gain(percent: Int): Float = (percent.coerceIn(0, 100) / 100f).pow(2)
    }
}
