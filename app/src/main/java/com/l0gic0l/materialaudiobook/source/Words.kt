package com.l0gic0l.materialaudiobook.source

import java.security.MessageDigest

/** The same id for the same address, every time. */
internal fun idOf(kind: String, key: String): String =
    "$kind-" + MessageDigest.getInstance("SHA-256").digest(key.toByteArray()).take(10).joinToString("") { "%02x".format(it) }

private val ENTITIES = mapOf("amp" to "&", "lt" to "<", "gt" to ">", "quot" to "\"", "apos" to "'", "nbsp" to " ", "mdash" to "\u2014", "ndash" to "\u2013", "hellip" to "\u2026", "rsquo" to "\u2019", "lsquo" to "\u2018", "ldquo" to "\u201C", "rdquo" to "\u201D")
private val ENTITY = Regex("&(#x?[0-9a-fA-F]+|[a-zA-Z]+);")
private val BREAK = Regex("(?i)<br\\s*/?>|</p>|</div>|</li>")
private val TAG = Regex("<[^>]*>")

internal fun String.unescaped(): String = replace(ENTITY) { m ->
    val e = m.groupValues[1]
    val code = when {
        e.startsWith("#x") || e.startsWith("#X") -> e.drop(2).toIntOrNull(16)
        e.startsWith("#") -> e.drop(1).toIntOrNull()
        else -> null
    }
    if (code != null && Character.isValidCodePoint(code)) String(Character.toChars(code)) else ENTITIES[e.lowercase()] ?: m.value
}

/** The words of a piece of HTML, with its paragraphs. */
internal fun String.plain(): String =
    replace(BREAK, "\n").replace(TAG, "").unescaped().lines().joinToString("\n") { it.replace(Regex("[ \\t\\u00A0]+"), " ").trim() }.replace(Regex("\n{3,}"), "\n\n").trim()

/** Seconds from "3671.2", "61:11" or "1:01:11"; 0 when it is none of them. */
internal fun secondsOf(text: String?): Double {
    val parts = text?.trim()?.split(':')?.map { it.toDoubleOrNull() ?: return 0.0 } ?: return 0.0
    return parts.fold(0.0) { sum, p -> sum * 60 + p }
}

private val AUDIO = setOf("mp3", "m4a", "m4b", "aac", "ogg", "oga", "opus", "flac", "wav", "mka", "mp4", "webm")

internal fun String.extension(): String = substringBefore('?').substringBefore('#').substringAfterLast('/').substringAfterLast('.', "").lowercase()
internal fun String.isAudioName(): Boolean = extension() in AUDIO

/** "Chapter 2" before "chapter 10". */
internal val naturally: Comparator<String> = Comparator { a, b ->
    val x = PIECES.findAll(a.lowercase()).map { it.value }.toList()
    val y = PIECES.findAll(b.lowercase()).map { it.value }.toList()
    for (i in 0 until minOf(x.size, y.size)) {
        val c = if (x[i][0].isDigit() && y[i][0].isDigit()) x[i].toBigInteger().compareTo(y[i].toBigInteger()) else x[i].compareTo(y[i])
        if (c != 0) return@Comparator c
    }
    x.size - y.size
}
private val PIECES = Regex("[0-9]+|[^0-9]+")

/** A name to show for a file: without its ending, its underscores and its %20s. */
internal fun nameOf(path: String): String {
    val file = path.substringBefore('?').substringBefore('#').trimEnd('/').substringAfterLast('/')
    val clear = runCatching { java.net.URLDecoder.decode(file.replace("+", "%2B"), "UTF-8") }.getOrDefault(file).substringAfterLast('/')
    return (if (clear.isAudioName()) clear.substringBeforeLast('.') else clear).replace('_', ' ').trim().ifEmpty { "Audio" }
}
