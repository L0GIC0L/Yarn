package com.l0gic0l.materialaudiobook.source

import com.l0gic0l.materialaudiobook.data.Origin
import kotlinx.serialization.json.JsonObject
import okhttp3.HttpUrl.Companion.toHttpUrl

/** Podcasts, those that tell stories and those that talk. The directory of Apple says where the feeds are; all else comes from the feeds. */
class Podcasts(private val http: Http, private val root: String = "https://itunes.apple.com") {
    /** There is only one page, as the directory gives everything it has at once. */
    suspend fun search(wish: Wish, page: Int = 1): List<Hit> {
        if (page > 1) return emptyList()
        val url = "$root/search".toHttpUrl().newBuilder().addQueryParameter("media", "podcast").addQueryParameter("entity", "podcast").addQueryParameter("limit", "200").addQueryParameter("term", termOf(wish))
        return parse(http.text(url.build().toString())).arr("results").mapNotNull { it as? JsonObject }.mapNotNull { p ->
            val feed = p.words("feedUrl") ?: return@mapNotNull null
            val parts = p.words("trackCount")?.toIntOrNull() ?: 0
            // Apple lends its pictures only to pages that sell for it. The feed has its own.
            Hit(idOf("feed", feed), p.words("collectionName") ?: return@mapNotNull null, p.words("artistName").orEmpty(), null, origin = Origin.FEED, link = feed, parts = parts)
        }
    }

    companion object {
        /** What Apple calls the kinds that tell stories. They are heard from the start, like a book. */
        internal val STORIES = setOf("Fiction", "Drama", "Science Fiction", "Comedy Fiction", "Books", "Stories for Kids", "Performing Arts")

        internal fun termOf(wish: Wish) = wish.words.trim().ifEmpty { "audio drama" }

        /** Words to begin with. The genres of books say little about podcasts. */
        val TOPICS = listOf("Technology", "Business", "News", "Comedy", "True crime", "Science", "History", "Gaming", "Sports", "Audio drama")
    }
}
