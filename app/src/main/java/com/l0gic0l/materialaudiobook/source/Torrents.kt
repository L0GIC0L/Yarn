package com.l0gic0l.materialaudiobook.source

import com.l0gic0l.materialaudiobook.data.Book
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

/**
 * The Internet Archive offers a torrent for each of its items, LibriVox recordings among them, which saves it bandwidth.
 * Torrents are taken from these two places only. This is fixed here on purpose and is not a setting.
 */
object Torrents {
    private val HOSTS = setOf("archive.org", "librivox.org")

    internal fun trusted(url: String?): Boolean = url?.toHttpUrlOrNull()?.let { u -> u.isHttps && HOSTS.any { u.host == it || u.host.endsWith(".$it") } } == true

    /** The torrent of [book], if both the page it came from and the torrent itself are at one of the two places. */
    fun of(book: Book): String? = book.torrent?.takeIf { trusted(it) && trusted(book.link) }
}
