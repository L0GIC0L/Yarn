package com.l0gic0l.materialaudiobook.source

/** Which series a book is in, and as what; [number] can be 2.5 for a story between two books. */
data class InSeries(val name: String, val number: Double?)

/** Reads the series out of the title of a book, where shops and servers like to put it. */
object Series {
    private const val COUNT = "\\d{1,3}(?:\\.\\d)?|one|two|three|four|five|six|seven|eight|nine|ten|eleven|twelve|[ivx]{1,5}"
    private const val WORD = "(?:book|volume|vol\\.?|no\\.?)\\s*#?|#"
    private val WAYS = listOf(
        // "The Two Towers (The Lord of the Rings, Book 2)", also with a square bracket
        Regex("(?i)^.+?[(\\[]\\s*(.{3,}?)[,:;]?\\s+(?:$WORD)\\s*($COUNT)\\s*[)\\]].*$"),
        // "The Two Towers: The Lord of the Rings, Book 2"
        Regex("(?i)^.+?(?::|\\s[-\u2013\u2014])\\s+(.{3,}?),?\\s+(?:$WORD)\\s*($COUNT)$"),
        // "The Lord of the Rings, Book 2: The Two Towers"
        Regex("(?i)^(.{3,}?)[,:]?\\s+(?:$WORD)\\s*($COUNT)\\s*[:,\u2013\u2014-]\\s*.{2,}$"),
        // "Les Mis\u00e9rables, Vol. 2"
        Regex("(?i)^(.{3,}?),?\\s+(?:$WORD)\\s*($COUNT)$"),
    )
    private val WORDS = listOf("one", "two", "three", "four", "five", "six", "seven", "eight", "nine", "ten", "eleven", "twelve")

    fun of(title: String): InSeries? = WAYS.firstNotNullOfOrNull { it.find(title.trim()) }?.let { m ->
        val name = m.groupValues[1].trim(' ', ',', ':', '-', '\u2013', '\u2014')
        InSeries(name, numberOf(m.groupValues[2])).takeIf { name.length > 2 }
    }

    private fun numberOf(word: String): Double? = word.lowercase().let { w -> w.toDoubleOrNull() ?: (WORDS.indexOf(w) + 1).takeIf { it > 0 }?.toDouble() ?: Parts.numbers("Book $w").firstOrNull()?.toDouble() }

    /** The number as it is written: 2, or 2.5. */
    fun written(number: Double?): String = number?.let { if (it % 1 == 0.0) "${it.toInt()}" else "$it" }.orEmpty()
}
