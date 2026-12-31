package com.l0gic0l.materialaudiobook.said

/** The names in what was said, and the sentences they are in. */
object Names {
    private val TITLES = setOf("mr", "mrs", "miss", "ms", "dr", "sir", "lady", "lord", "colonel", "captain", "master", "aunt", "uncle", "king", "queen", "prince", "princess", "professor", "father", "sister", "brother")
    private val NEVER = setOf("monday", "tuesday", "wednesday", "thursday", "friday", "saturday", "sunday", "january", "february", "march", "april", "may", "june", "july", "august", "september", "october", "november", "december", "chapter", "god", "oh", "christmas", "english", "french", "librivox")
    /** Words before a name and after it, where a sentence has no end. */
    private const val MOST = 40

    /** The word without its marks and without the 's of an owner. */
    private fun bare(word: String) = word.trim { !it.isLetterOrDigit() }.removeSuffix("'s").removeSuffix("\u2019s")
    private fun plain(name: String) = name.split(' ').map { bare(it).lowercase() }.filter { it.isNotEmpty() }
    private fun ends(word: String) = word.trimEnd('"', '\'', '\u201D', '\u2019', ')').let { it.isNotEmpty() && it.last() in ".!?:;\u2014-" && bare(it).lowercase() !in TITLES }

    /** The names in [words], the one that was heard last first. A word is one when it has a capital within a sentence, more than once, and is never written small. */
    fun of(words: List<String>): List<String> {
        val small = HashSet<String>()
        val bare = words.map(::bare)
        for (b in bare) if (b.isNotEmpty() && b[0].isLowerCase()) small += b
        val count = LinkedHashMap<List<String>, Int>()
        val last = HashMap<List<String>, Int>()
        var capitals = 0
        var i = 1
        while (i < words.size) {
            val run = ArrayList<String>()
            if (!ends(words[i - 1]) && words[i].firstOrNull()?.isLetter() == true) for (j in i until words.size) {
                val b = bare[j]
                if (b.length < 2 || !b[0].isUpperCase() || b.all { it.isUpperCase() } || b.startsWith("I'") || b.startsWith("I\u2019")) break
                run += b
                // A comma, an owner or a full stop ends a name; the stop of a "Mr." doesn't.
                if (words[j] != b && !(words[j] == "$b." && b.lowercase() in TITLES)) break
            }
            capitals += run.size
            if (run.any { b -> b.lowercase().let { it !in TITLES && it !in NEVER && it !in small } }) { count.merge(run, 1, Int::plus); last[run] = i }
            i += run.size.coerceAtLeast(1)
        }
        // Some languages write every noun with a capital. There is no telling which of them are names.
        if (capitals > words.size * 0.15 && words.size > 200) return emptyList()
        val often = count.filterValues { it > 1 }
        // "Darcy" goes without saying where there is a "Mr. Darcy".
        return often.keys.filter { n -> n.size > 1 || often.keys.none { it.size == 2 && it[0].lowercase() in TITLES && it[1] == n[0] } }
            .sortedByDescending { last.getValue(it) }.map { it.joinToString(" ") }
    }

    /** Every sentence of [words] in which [name] is said, as stretches of them. */
    fun sentences(words: List<String>, name: String): List<IntRange> {
        val asked = plain(name).ifEmpty { return emptyList() }
        val bare = words.map { bare(it).lowercase() }
        val out = ArrayList<IntRange>()
        for (i in 0..bare.size - asked.size) {
            if (out.isNotEmpty() && i <= out.last().last || !asked.indices.all { bare[i + it] == asked[it] }) continue
            var from = i
            var to = i + asked.lastIndex
            fun back() { while (from > 0 && i - from < MOST && !ends(words[from - 1])) from-- }
            back()
            while (to < words.lastIndex && to - i < MOST && !ends(words[to])) to++
            // A few words say little, so the sentence before them comes along.
            if (to - from < 6 && from > 0) { from--; back() }
            out += maxOf(from, (out.lastOrNull()?.last ?: -1) + 1)..to
        }
        return out
    }

    /** The one of [names] that sounds most like what was [typed], as nobody knows how a name that was only heard is spelled. */
    fun like(names: List<String>, typed: String): String? {
        val asked = plain(typed).joinToString(" ").ifEmpty { return null }
        fun far(name: String) = plain(name).let { n -> (listOf(n.joinToString(" ")) + n).minOf { steps(it, asked) } }
        return names.minByOrNull(::far)?.takeIf { far(it) <= (asked.length / 3).coerceIn(1, 3) }
    }

    /** How many letters have to change to make [b] of [a]. */
    private fun steps(a: String, b: String): Int {
        var row = IntArray(b.length + 1) { it }
        for (i in a.indices) {
            val next = IntArray(b.length + 1); next[0] = i + 1
            for (j in b.indices) next[j + 1] = minOf(row[j + 1] + 1, next[j] + 1, row[j] + if (a[i] == b[j]) 0 else 1)
            row = next
        }
        return row[b.length]
    }
}
