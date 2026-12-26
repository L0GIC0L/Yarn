package com.l0gic0l.materialaudiobook.source

import com.l0gic0l.materialaudiobook.data.AppJson
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import okhttp3.HttpUrl
import org.jsoup.Jsoup
import org.jsoup.nodes.Document
import org.jsoup.nodes.Element

/** What a web page says about a book, and the audio and the feed it offers. */
class Listing(val title: String, val author: String, val narrator: String, val about: String, val cover: String?, val sounds: List<String>, val feed: String?)

/**
 * Reads pages about books. Every site is built differently, so each thing is looked for in several places, the most
 * reliable first: what the page states for search engines (JSON-LD), for previews (Open Graph), and then what is on it.
 */
object Pages {
    fun read(html: String, at: HttpUrl): Listing {
        val page = Jsoup.parse(html, at.toString())
        val facts = facts(page)
        val site = page.meta("og:site_name").orEmpty()
        val heading = facts?.words("name") ?: page.meta("og:title", "twitter:title") ?: page.words("[itemprop=name]", "h1", "h2") ?: page.title()
        val (title, by) = split(withoutSite(heading.plain(), site, at.host))
        return Listing(
            title = title.ifEmpty { nameOf(at.toString()) },
            author = facts?.names("author") ?: page.meta("book:author", "books:author", "author").takeIf { it != null && !it.startsWith("http") && !it.equals(site, true) }
                ?: page.words("[itemprop=author] [itemprop=name]", "[itemprop=author]", "[rel=author]", ".author a", ".author", "[class*=author]", "a[href*=/author/]")?.without("by", "author", "written by") ?: labelled(page, "author", "written by") ?: by.orEmpty(),
            narrator = facts?.names("readBy") ?: page.words("[itemprop=readBy]", ".narrator a", ".narrator", "[class*=narrator]", "a[href*=/narrator/]")?.without("narrated by", "narrator", "read by") ?: labelled(page, "narrator", "narrated by", "read by") ?: "",
            about = longest(facts?.words("description"), page.meta("og:description", "twitter:description", "description"), page.selectFirst("[itemprop=description], .description, #description, .summary, .synopsis")?.html()),
            cover = facts?.image()?.let { at.resolve(it)?.toString() } ?: page.meta("og:image", "og:image:url", "twitter:image", "twitter:image:src")?.let { at.resolve(it)?.toString() } ?: cover(page),
            sounds = page.select("a[href], audio[src], source[src]").map { it.absUrl(if (it.hasAttr("href")) "href" else "src").substringBefore('#') }.filter { it.isAudioName() }.distinct(),
            feed = page.select("link[type*=rss][href], link[type*=atom][href]").firstOrNull { "comment" !in it.outerHtml().lowercase() }?.absUrl("href")?.ifEmpty { null },
        )
    }

    private fun Document.meta(vararg names: String): String? = names.firstNotNullOfOrNull { n -> selectFirst("meta[property=$n], meta[name=$n], meta[itemprop=$n]")?.attr("content")?.trim()?.ifEmpty { null } }
    private fun Document.words(vararg queries: String): String? = queries.firstNotNullOfOrNull { q -> selectFirst(q)?.let { it.attr("content").ifEmpty { it.text() } }?.trim()?.takeIf { it.length in 1..200 } }

    /** The first book in what the page states as JSON-LD. */
    private fun facts(page: Document): JsonObject? {
        fun find(e: JsonElement): JsonObject? = when (e) {
            is JsonArray -> e.firstNotNullOfOrNull(::find)
            is JsonObject -> if (e.list("@type").any { it == "Audiobook" || it == "Book" || it == "Product" }) e else e["@graph"]?.let(::find) ?: e["mainEntity"]?.let(::find)
            else -> null
        }
        return page.select("script[type=application/ld+json]").firstNotNullOfOrNull { s -> runCatching { find(AppJson.parseToJsonElement(s.data())) }.getOrNull() }
    }

    private fun JsonObject.names(key: String): String? {
        val all = when (val v = get(key)) { is JsonObject -> listOf(v); is JsonArray -> v.filterIsInstance<JsonObject>(); else -> emptyList() }.mapNotNull { it.words("name") }.ifEmpty { list(key) }
        return all.filter { !it.startsWith("http") }.joinToString(", ") { it.plain() }.ifEmpty { null }
    }

    private fun JsonObject.image(): String? = words("image") ?: obj("image")?.words("url") ?: arr("image").firstNotNullOfOrNull { (it as? JsonObject)?.words("url") }

    /** Text such as "Author: Jane Austen" anywhere on the page. */
    private fun labelled(page: Document, vararg labels: String): String? = labels.firstNotNullOfOrNull { l ->
        page.select("p, li, span, div, td, dd").filter { it.text().length < 120 }.firstNotNullOfOrNull { e ->
            Regex("(?i)^$l\\s*:?\\s+(.{2,80})$").find(e.text().trim())?.groupValues?.get(1)
        }
    }

    /** The picture most likely to be the cover. Many sites load theirs late and keep the address in another place until then. */
    private fun cover(page: Document): String? {
        fun address(e: Element): String? = listOf("data-src", "data-lazy-src", "data-original", "data-lazy", "src").firstNotNullOfOrNull { a -> e.absUrl(a).takeIf { it.startsWith("http") } }
            ?: listOf("data-srcset", "srcset").firstNotNullOfOrNull { a -> e.attr(a).split(',').lastOrNull()?.trim()?.substringBefore(' ')?.ifEmpty { null } }?.let { e.baseUri().let { b -> runCatching { java.net.URI(b).resolve(it).toString() }.getOrNull() } }
        val pictures = page.select("img").mapNotNull { e -> address(e)?.let { e to it } }.filter { (_, u) -> u.extension() != "svg" && listOf("logo", "avatar", "icon", "sprite", "banner").none { it in u.lowercase() } }
        fun hints(e: Element) = "${e.className()} ${e.id()} ${e.attr("alt")} ${e.attr("itemprop")} ${e.parent()?.className()}".lowercase()
        pictures.firstOrNull { (e, u) -> "cover" in hints(e) || "itemprop=\"image\"" in e.outerHtml() || "cover" in u.lowercase() }?.let { return it.second }
        page.select("[style*=background]").firstNotNullOfOrNull { e -> Regex("url\\(\\s*['\"]?([^'\")]+)").find(e.attr("style"))?.groupValues?.get(1)?.let { runCatching { java.net.URI(e.baseUri()).resolve(it).toString() }.getOrNull() } }?.takeIf { it.startsWith("http") }?.let { return it }
        return (pictures.filter { (e, _) -> e.closest("article, main, .post, #content, .content") != null }.ifEmpty { pictures }).firstOrNull()?.second
    }

    private fun longest(vararg texts: String?) = texts.mapNotNull { it?.plain() }.maxByOrNull { it.length }.orEmpty().take(6000)
    private fun String.without(vararg fronts: String) = fronts.sortedByDescending { it.length }.fold(trim()) { s, f -> if (s.startsWith("$f ", true) || s.startsWith("$f:", true)) s.drop(f.length).trim(' ', ':') else s }.ifEmpty { null }

    /** "Emma | Some Site" without the name of the site. */
    private fun withoutSite(title: String, site: String, host: String): String {
        val name = host.removePrefix("www.").substringBeforeLast('.')
        val parts = title.split(Regex("\\s+[|\u2013\u2014-]\\s+"))
        fun isSite(p: String) = p.equals(site, true) || p.lowercase().filter { it.isLetterOrDigit() } == name.filter { it.isLetterOrDigit() }
        return if (parts.size > 1 && isSite(parts.last())) title.substringBeforeLast(parts.last()).trimEnd(' ', '|', '-', '\u2013', '\u2014') else title
    }

    /** "Emma by Jane Austen" as the two it is made of. */
    private fun split(title: String): Pair<String, String?> {
        val m = Regex("^(.{2,}?),?\\s+(?:audiobook\\s+)?by\\s+(\\p{Lu}[^|]{2,60})$").find(title) ?: return title to null
        return m.groupValues[1] to m.groupValues[2].trim()
    }
}
