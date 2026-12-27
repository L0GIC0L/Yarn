package com.l0gic0l.materialaudiobook.play

import com.l0gic0l.materialaudiobook.data.Noise
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

/** Makes sounds to play behind a book out of nothing but chance and filters. Each is a loop whose end runs into its start. */
internal object Noises {
    const val RATE = 44_100
    const val SECONDS = 30
    /** How long the end and the start run into each other. */
    private const val SEAM = 2
    private const val LOUD = 0.09

    /** Left and right by turns. */
    fun render(noise: Noise, rate: Int = RATE, seconds: Int = SECONDS): ShortArray {
        val n = rate * seconds
        val seam = rate * SEAM
        val sides = List(2) { side -> side(noise, rate, n + seam, side) }
        // Both sides get the same gain, or the sound would lean to one.
        val loud = sqrt(sides.sumOf { s -> s.sumOf { (it * it).toDouble() } } / (2.0 * (n + seam)))
        val gain = LOUD / loud.coerceAtLeast(1e-9)
        val out = ShortArray(n * 2)
        for (side in 0..1) {
            val s = sides[side]
            for (i in 0 until n) {
                // Noises that have nothing in common keep their loudness when their powers add up to one.
                val x = if (i >= seam) s[i].toDouble() else { val t = i.toDouble() / seam; s[i] * sin(t * PI / 2) + s[n + i] * cos(t * PI / 2) }
                val y = x * gain
                out[2 * i + side] = ((if (abs(y) < 0.6) y else (if (y < 0) -1 else 1) * (1 - 0.4 * exp(-(abs(y) - 0.6) / 0.4))) * 32_000).toInt().toShort()
            }
        }
        return out
    }

    private fun side(noise: Noise, rate: Int, n: Int, side: Int): FloatArray {
        val r = Random(noise.ordinal * 31 + side)
        // What both ears hear at once: waves, gusts and thunder come from one place.
        val both = Random(noise.ordinal * 31 + 7)
        return when (noise) {
            Noise.NONE -> FloatArray(n)
            Noise.WHITE -> Low(rate, 9_000.0).let { l -> FloatArray(n) { l(r.white()).toFloat() } }
            Noise.PINK -> Pink(r).let { p -> FloatArray(n) { p().toFloat() } }
            Noise.BROWN -> Brown(r, rate).let { b -> FloatArray(n) { b().toFloat() } }
            Noise.RAIN -> rain(r, rate, n)
            Noise.STORM -> rain(r, rate, n).also { thunder(it, both, r, rate) }
            Noise.WAVES -> waves(r, rate, n, side)
            Noise.STREAM -> stream(r, rate, n)
            Noise.WIND -> wind(r, rate, n, side)
            Noise.FIRE -> fire(r, rate, n)
            Noise.NIGHT -> night(r, rate, n, side)
        }
    }

    private fun rain(r: Random, rate: Int, n: Int): FloatArray {
        val pink = Pink(r); val low = Low(rate, 7_000.0); val deep = Low(rate, 350.0)
        val out = FloatArray(n) { val x = pink(); (low(x - deep(x) * 0.8) * 0.8).toFloat() }
        // Drops nearby: each a short ring, most of them small.
        drops(out, r, rate, 260.0) { Ring(1_200 + r.nextDouble() * 4_500, 0.0015 + r.nextDouble() * 0.004, 0.75 * r.nextDouble().pow(4)) }
        return out
    }

    private fun thunder(out: FloatArray, both: Random, r: Random, rate: Int) {
        val brown = Brown(r, rate); val low = Low(rate, 140.0)
        val rolls = List(2) { k -> (4 + k * 14 + both.nextDouble() * 4) to (0.7 + both.nextDouble() * 0.5) }
        for (i in out.indices) {
            val t = i.toDouble() / rate
            var e = 0.0
            for ((at, size) in rolls) if (t > at) (t - at).let { d -> e += size * (1 - exp(-d / 0.25)) * exp(-d / 2.2) * (0.75 + 0.25 * sin(d * 9 + 3 * sin(d * 2.3))) }
            val x = low(brown())
            if (e > 1e-3) out[i] += (x * e * 5).toFloat()
        }
    }

    private fun waves(r: Random, rate: Int, n: Int, side: Int): FloatArray {
        val pink = Pink(r); val low = Low(rate, 500.0); val brown = Brown(r, rate)
        return FloatArray(n) { i ->
            val t = i.toDouble() / rate
            // One wave in ten seconds, and a smaller one that meets it now here, now there. It rises faster than it runs out.
            fun swell(phase: Double): Double { val p = (phase % 1 + 1) % 1; return if (p < 0.35) sin(p / 0.35 * PI / 2).pow(2) else exp(-(p - 0.35) * 4.2) }
            val a = swell(t / 10 - side * 0.012)
            val b = swell(t / 7.5 + 0.4 + side * 0.02) * 0.45
            low.cut(350 + 5_200 * a * a + 1_500 * b)
            (low(pink()) * (0.12 + a + b) + brown() * 0.25 * (0.4 + a)).toFloat()
        }
    }

    private fun stream(r: Random, rate: Int, n: Int): FloatArray {
        val pink = Pink(r); val low = Low(rate, 1_800.0); val deep = Low(rate, 250.0)
        val out = FloatArray(n) { val x = low(pink()); ((x - deep(x)) * 0.7).toFloat() }
        // Bubbles sing a little higher as they come up.
        drops(out, r, rate, 55.0) { Ring(380 + r.nextDouble() * 1_100, 0.012 + r.nextDouble() * 0.03, 0.22 * r.nextDouble().pow(2), 0.5 + r.nextDouble()) }
        return out
    }

    private fun wind(r: Random, rate: Int, n: Int, side: Int): FloatArray {
        val pink = Pink(r); val a = Band(rate); val b = Band(rate); val brown = Brown(r, rate)
        return FloatArray(n) { i ->
            val t = i.toDouble() / rate + side * 0.15
            val gust = 0.5 + 0.28 * sin(2 * PI * t / 15) + 0.22 * sin(2 * PI * t / 6 + 1.3)
            if (i % 32 == 0) { a.at(230 + 380 * gust, 1.6); b.at(620 + 700 * gust, 5.0) }
            val x = pink()
            (a(x) * (0.25 + gust) + b(x) * 0.35 * gust * gust + brown() * 0.2).toFloat()
        }
    }

    private fun fire(r: Random, rate: Int, n: Int): FloatArray {
        val brown = Brown(r, rate); val pink = Pink(r); val low = Low(rate, 900.0)
        val out = FloatArray(n) { i -> val t = i.toDouble() / rate; (brown() * (0.5 + 0.12 * sin(2 * PI * t / 5) + 0.1 * sin(2 * PI * t / 1.9)) + low(pink()) * 0.18).toFloat() }
        drops(out, r, rate, 9.0) { Ring(900 + r.nextDouble() * 3_800, 0.0008 + r.nextDouble() * 0.003, 0.25 + 1.4 * r.nextDouble().pow(5)) }
        // Twigs go off in bursts.
        repeat(n / rate / 3) {
            var at = (r.nextDouble() * n).toInt()
            repeat(4 + r.nextInt(9)) { ring(out, r, rate, at, Ring(1_500 + r.nextDouble() * 3_000, 0.0008 + r.nextDouble() * 0.002, 0.3 + 0.7 * r.nextDouble())); at += (rate * (0.01 + r.nextDouble() * 0.07)).toInt() }
        }
        return out
    }

    private fun night(r: Random, rate: Int, n: Int, side: Int): FloatArray {
        val pink = Pink(r); val low = Low(rate, 1_100.0)
        val out = FloatArray(n) { (low(pink()) * 0.12).toFloat() }
        // Each cricket has its pitch, its beat and its place.
        val some = Random(99)
        repeat(5) { k ->
            val pitch = 3_900 + some.nextDouble() * 1_100; val beat = 0.55 + some.nextDouble() * 0.6; val place = some.nextDouble(); val loud = 0.10 / (1 + k * 0.5) * (if (side == 0) 1 - place * 0.8 else 0.2 + place * 0.8); val shift = some.nextDouble()
            for (i in out.indices) {
                val p = ((i.toDouble() / rate / beat + shift) % 1) * beat
                // Three short pulses, then rest.
                if (p >= 0.105) continue
                val q = p % 0.035
                if (q < 0.022) out[i] += (loud * sin(q / 0.022 * PI).pow(2) * sin(2 * PI * pitch * i / rate)).toFloat()
            }
        }
        return out
    }

    /** A sound that dies away: its pitch, how fast it dies, its size, and how much higher it gets meanwhile. */
    private class Ring(val pitch: Double, val fall: Double, val size: Double, val rise: Double = 0.0)

    private fun drops(out: FloatArray, r: Random, rate: Int, each: Double, drop: () -> Ring) = repeat((out.size / rate * each).toInt()) { ring(out, r, rate, (r.nextDouble() * out.size).toInt(), drop()) }

    private fun ring(out: FloatArray, r: Random, rate: Int, at: Int, d: Ring) {
        val length = (d.fall * 7 * rate).toInt()
        val start = r.nextDouble() * 2 * PI
        var phase = start
        for (i in 0 until length) {
            val k = at + i
            if (k >= out.size) return
            val t = i.toDouble() / rate
            phase += 2 * PI * d.pitch * (1 + d.rise * i / length) / rate
            out[k] += (d.size * exp(-t / d.fall) * (1 - exp(-t * 6_000)) * sin(phase)).toFloat()
        }
    }

    private fun Random.white() = nextDouble() * 2 - 1

    /** Lets low sounds through, up to about [hz]. */
    private class Low(private val rate: Int, hz: Double) {
        private var k = 0.0
        private var y = 0.0
        init { cut(hz) }
        fun cut(hz: Double) { val w = 2 * PI * hz / rate; k = w / (1 + w) }
        operator fun invoke(x: Double): Double { y += k * (x - y); return y }
    }

    /** Lets sounds about one pitch through. */
    private class Band(private val rate: Int) {
        private var g = 0.0; private var q = 1.0; private var a = 0.0; private var b = 0.0
        fun at(hz: Double, sharp: Double) { g = kotlin.math.tan(PI * hz / rate); q = 1 / sharp }
        operator fun invoke(x: Double): Double {
            val high = (x - (q + g) * a - b) / (1 + g * (g + q))
            val band = g * high + a; a = g * high + band
            val low = g * band + b; b = g * band + low
            return band * q
        }
    }

    /** As much of each octave as of the next, by Paul Kellet's filter. */
    private class Pink(private val r: Random) {
        private val b = DoubleArray(6)
        operator fun invoke(): Double {
            val w = r.nextDouble() * 2 - 1
            b[0] = 0.99886 * b[0] + w * 0.0555179; b[1] = 0.99332 * b[1] + w * 0.0750759; b[2] = 0.96900 * b[2] + w * 0.1538520
            b[3] = 0.86650 * b[3] + w * 0.3104856; b[4] = 0.55000 * b[4] + w * 0.5329522; b[5] = -0.7616 * b[5] - w * 0.0168980
            return (b.sum() + w * 0.5362) * 0.2
        }
    }

    /** Deep noise. What lies too low to hear is left out, as it would only shake the speaker. */
    private class Brown(private val r: Random, rate: Int) {
        private val low = Low(rate, 90.0); private val floor = Low(rate, 25.0)
        operator fun invoke(): Double { val x = low((r.nextDouble() * 2 - 1) * 4); return x - floor(x) }
    }
}
