package com.l0gic0l.materialaudiobook.data

import java.time.LocalDate
import java.time.YearMonth
import kotlin.math.ceil

/** The numbers behind the statistics, as of [today]. */
class Stats(private val shelf: Shelf, private val today: LocalDate) {
    private val days = shelf.days.mapNotNull { (d, s) -> runCatching { LocalDate.parse(d) }.getOrNull()?.to(s) }.filter { it.second > 0 }

    val seconds: Long = days.sumOf { it.second }
    val finished: Int = shelf.progress.values.count { it.finished }
    val longest: Pair<LocalDate, Long>? = days.maxByOrNull { it.second }

    /** Seconds in each of the last twelve months, the oldest first. */
    val months: List<Pair<YearMonth, Long>> = days.groupBy { YearMonth.from(it.first) }.let { by -> (11 downTo 0).map { n -> YearMonth.from(today).minusMonths(n.toLong()).let { m -> m to by[m].orEmpty().sumOf { it.second } } } }

    /** Seconds for a day, over the last two weeks or since the first day within them. */
    val pace: Long = days.filter { it.first > today.minusDays(14) && it.first <= today }.let { late -> if (late.isEmpty()) 0 else late.sumOf { it.second } / (late.minOf { it.first }.until(today).days + 1) }

    /** Who was heard for how long, the most first. */
    val authors: List<Pair<String, Long>> = shelf.heard.values.filter { it.author.isNotEmpty() }.groupBy { it.author }.map { (a, h) -> a to h.sumOf { it.days.values.sum() } }.filter { it.second >= 60 }.sortedByDescending { it.second }

    val books: List<Pair<String, Long>> = shelf.heard.values.map { it.title to it.days.values.sum() }.filter { it.second >= 60 }.sortedByDescending { it.second }

    /** When the person will have finished [book], if they go on like this and hear only it. Null when that can't be told. */
    fun ends(book: Book): LocalDate? {
        val p = shelf.of(book)
        if (pace < 60 || book.length == 0L || book.isShow || p.finished) return null
        val left = (book.length - book.elapsed(p.spot)) / 1000.0 / (p.speed ?: shelf.prefs.speed)
        return today.plusDays(ceil(left / pace).toLong().coerceIn(0, 3650))
    }

    /** When everything on the shelf that has an end will have been heard, if they go on like this. Null when that can't be told. */
    fun ends(): LocalDate? {
        val open = shelf.books.filter { !it.isShow && it.length > 0 && !shelf.of(it).finished }
        if (pace < 60 || open.isEmpty()) return null
        val left = open.sumOf { b -> shelf.of(b).let { p -> (b.length - b.elapsed(p.spot)) / 1000.0 / (p.speed ?: shelf.prefs.speed) } }
        return today.plusDays(ceil(left / pace).toLong().coerceIn(0, 36500))
    }
}
