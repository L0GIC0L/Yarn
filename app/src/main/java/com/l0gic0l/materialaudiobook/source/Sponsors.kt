package com.l0gic0l.materialaudiobook.source

import com.l0gic0l.materialaudiobook.data.AppJson
import com.l0gic0l.materialaudiobook.data.SkipKind
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

/** A piece of a video nobody comes for, in milliseconds. */
data class Skip(val kind: SkipKind, val from: Long, val to: Long)

/** What the people of SponsorBlock marked in videos. The server is told only the start of a hash, which many videos share. */
class Sponsors(private val http: Http, private val root: String = "https://sponsor.ajay.app") {
    private val known = ConcurrentHashMap<String, List<Skip>>()

    /** The pieces of [kinds] in the video at [page], which is [seconds] long. */
    suspend fun of(page: String, kinds: Set<SkipKind>, seconds: Double): List<Skip> {
        val id = idIn(page) ?: return emptyList()
        if (kinds.isEmpty()) return emptyList()
        val key = "$id ${kinds.sorted()}"
        return known[key] ?: run {
            val url = "$root/api/skipSegments/${hashOf(id).take(4)}".toHttpUrl().newBuilder().addQueryParameter("categories", kinds.sorted().joinToString(",", "[", "]") { "\"${it.id}\"" }).addQueryParameter("actionTypes", "[\"skip\"]").build()
            // It answers 404 when nobody has marked anything.
            val text = try { http.text(url.toString()) } catch (e: Refused) { if (e.code == 404) "[]" else throw e }
            read(text, id, seconds).also { known[key] = it }
        }
    }

    companion object {
        internal fun hashOf(id: String) = MessageDigest.getInstance("SHA-256").digest(id.toByteArray()).joinToString("") { "%02x".format(it) }

        internal fun idIn(page: String): String? = page.toHttpUrlOrNull()?.takeIf { YouTube.knows(page) }?.let { u -> u.queryParameter("v") ?: u.pathSegments.lastOrNull()?.takeIf { u.host == "youtu.be" || u.pathSegments.firstOrNull() in setOf("shorts", "embed", "live") } }?.takeIf { it.isNotEmpty() }

        internal fun read(text: String, id: String, seconds: Double): List<Skip> {
            val video = AppJson.parseToJsonElement(text).jsonArray.mapNotNull { it as? JsonObject }.firstOrNull { it.words("videoID") == id } ?: return emptyList()
            val all = video.arr("segments").mapNotNull { it as? JsonObject }.mapNotNull { s ->
                val kind = SkipKind.entries.firstOrNull { it.id == s.words("category") } ?: return@mapNotNull null
                val (from, to) = s.arr("segment").mapNotNull { it.jsonPrimitive.content.toDoubleOrNull() }.takeIf { it.size == 2 } ?: return@mapNotNull null
                // The video was cut anew since somebody marked it.
                val then = s.words("videoDuration")?.toDoubleOrNull() ?: 0.0
                if (then > 0 && seconds > 0 && kotlin.math.abs(then - seconds) > 3) return@mapNotNull null
                Skip(kind, (from * 1000).toLong(), (to * 1000).toLong()).takeIf { it.to - it.from >= 1_000 }
            }.sortedBy { it.from }
            // Pieces that touch are one skip.
            return all.fold(emptyList()) { done, s -> val last = done.lastOrNull(); if (last != null && s.from <= last.to + 500) done.dropLast(1) + last.copy(to = maxOf(last.to, s.to)) else done + s }
        }
    }
}
