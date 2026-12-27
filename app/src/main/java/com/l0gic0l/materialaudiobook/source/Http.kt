package com.l0gic0l.materialaudiobook.source

import com.l0gic0l.materialaudiobook.data.Source
import com.l0gic0l.materialaudiobook.data.SourceKind
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonObject
import okhttp3.Call
import okhttp3.Callback
import okhttp3.Credentials
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Response

/** Something that went wrong, in words for the person. */
open class Trouble(message: String, cause: Throwable? = null) : IOException(message, cause)

/** The server said no, with the number [code]. */
class Refused(val code: Int, message: String) : Trouble(message)

/** The server at [url] wants to know who is asking. */
class Locked(val url: String) : Trouble("That server wants a name and a password.")

/** What an address answered. [text] is null when it is audio, or something else that is not words; [name] is what the server calls the file. */
class Answer(val url: HttpUrl, val type: String, val name: String?, val text: String?)

/** The one connection to the network. It tells servers of the person's own who is asking; [sources] says which those are, and [change] keeps what a server renewed. */
class Http(base: OkHttpClient = OkHttpClient(), private val sources: () -> List<Source> = { emptyList() }, private val change: (String, Source.() -> Source) -> Unit = { _, _ -> }) {
    private val plain = base.newBuilder().connectTimeout(15, TimeUnit.SECONDS).readTimeout(40, TimeUnit.SECONDS).build()

    /** For sign-ins. It does not follow a server that sends us elsewhere, so that secrets stay where they belong. */
    private val door = plain.newBuilder().followRedirects(false).build()

    val client: OkHttpClient = plain.newBuilder()
        .addInterceptor { chain ->
            val asked = chain.request()
            val request = asked.newBuilder().apply { if (asked.header("User-Agent") == null) header("User-Agent", AGENT) }
            // The token goes to the server it belongs to and nowhere else. OkHttp drops it when a server sends us on to another one.
            val source = if (asked.header("Authorization") == null) sources().filter { it.token.isNotEmpty() && asked.url.isFor(it) }.maxByOrNull { it.url.length } else null
            val answer = chain.proceed(request.apply { source?.let { header("Authorization", it.words()) } }.build())
            val fresh = if (answer.code == 401 && source != null) renewed(source) else null
            if (fresh == null) answer else { answer.close(); chain.proceed(request.header("Authorization", fresh.words()).build()) }
        }
        .build()

    /** [old] with a new token, when its server gives one. Many requests can run into the old one at once, and only the first may ask. */
    private fun renewed(old: Source): Source? = synchronized(door) {
        val now = sources().firstOrNull { it.id == old.id } ?: return null
        if (now.token != old.token) return now
        if (now.renew.isEmpty()) return null
        try {
            door.newCall(Request.Builder().url("${now.url.trimEnd('/')}/auth/refresh").header("User-Agent", AGENT).header("x-refresh-token", now.renew).post("".toRequestBody(null)).build()).execute().use { r ->
                // It has run out for good, and asking again and again would only make the server shut us out.
                if (r.code == 401 || r.code == 403) change(now.id) { copy(renew = "") }
                if (!r.isSuccessful) return null
                val user = parse(r.body.string()).obj("user") ?: return null
                val fresh = now.copy(token = user.words("accessToken") ?: return null, renew = user.words("refreshToken") ?: now.renew)
                change(now.id) { copy(token = fresh.token, renew = fresh.renew) }
                fresh
            }
        } catch (_: IOException) {
            null
        }
    }

    /** Sends a name and a password, and gives what the server says about the person. */
    internal suspend fun signIn(url: String, json: String, vararg headers: Pair<String, String>): JsonObject = withContext(Dispatchers.IO) {
        val request = Request.Builder().url(url).header("User-Agent", AGENT).post(json.toRequestBody("application/json".toMediaType()))
        for ((name, value) in headers) request.header(name, value)
        try {
            door.newCall(request.build()).await().use { r ->
                if (r.code == 401) throw Trouble("The server does not take that name and password.")
                if (r.isRedirect) throw Trouble("The server is at another address: ${r.header("Location")?.let { r.request.url.resolve(it) }?.host ?: "it does not say which"}. Enter the one your browser ends up at, with https if it has it.")
                if (!r.isSuccessful) throw Trouble(wordsFor(r.code))
                runCatching { parse(r.body.string()) }.getOrNull() ?: throw Trouble("That address does not answer like the server you chose.")
            }
        } catch (e: Trouble) {
            throw e
        } catch (e: IOException) {
            throw Trouble("Can't reach ${request(url)}. Check the address and your connection.", e)
        }
    }

    suspend fun text(url: String): String = open(url).text ?: throw Trouble("That address has no text to read.")

    suspend fun open(url: String): Answer = withContext(Dispatchers.IO) {
        val at = url.toHttpUrlOrNull() ?: throw Trouble("That is not a web address.")
        call(Request.Builder().url(at).build()) { r ->
            val type = r.header("Content-Type").orEmpty().substringBefore(';').trim().lowercase()
            val readable = type.isEmpty() || type.startsWith("text/") || READABLE.any { it in type }
            // An address without a type can be anything, so it is not read further than a page of words can be long.
            val text = if (readable) r.body.source().let { s -> s.request(MOST); s.buffer.clone().readUtf8(minOf(MOST, s.buffer.size)) } else null
            Answer(r.request.url, type, r.header("Content-Disposition")?.let { Regex("filename\\*?=(?:UTF-8'')?\"?([^\";]+)", RegexOption.IGNORE_CASE).find(it)?.groupValues?.get(1) }, text)
        }
    }

    /** The list of a folder in the words of WebDAV; null when the server does not speak it. */
    suspend fun propfind(url: String): String? = withContext(Dispatchers.IO) {
        try {
            client.newCall(Request.Builder().url(url).header("Depth", "1").method("PROPFIND", "".toRequestBody(null)).build()).await().use { r ->
                if (r.code == 401) throw Locked(url)
                if (r.code == 207) r.body.string() else null
            }
        } catch (e: Trouble) {
            throw e
        } catch (e: IOException) {
            throw Trouble("Can't reach ${request(url)}. Check the address and your connection.", e)
        }
    }

    private fun request(url: String) = url.toHttpUrlOrNull()?.host ?: "the server"

    suspend fun send(method: String, url: String, json: String) = withContext(Dispatchers.IO) {
        call(Request.Builder().url(url).method(method, json.toRequestBody("application/json".toMediaType())).build()) { }
    }

    private suspend fun <T> call(request: Request, read: (Response) -> T): T = try {
        client.newCall(request).await().use { r -> if (r.isSuccessful) read(r) else if (r.code == 401) throw Locked(request.url.toString()) else throw Refused(r.code, wordsFor(r.code)) }
    } catch (e: Trouble) {
        throw e
    } catch (e: IOException) {
        throw Trouble("Can't reach ${request.url.host}. Check the address and your connection.", e)
    }

    private companion object {
        const val MOST = 12L shl 20
        const val AGENT = "MaterialAudiobook/1.0 (Android)"
        val READABLE = listOf("xml", "json", "mpegurl", "scpls", "opds", "rss")
    }
}

private fun wordsFor(code: Int) = when (code) {
    401, 403 -> "The server refuses access ($code)."
    404, 410 -> "There is nothing at that address ($code)."
    429 -> "The server is busy. Try again in a minute."
    in 500..599 -> "The server has a problem ($code). Try again later."
    else -> "The server answered with an error ($code)."
}

/** Whether [source] may be told who is asking at this address. A password counts for its whole server, a key only where it was made. */
private fun HttpUrl.isFor(source: Source): Boolean =
    if (source.kind == SourceKind.SHELF || source.kind == SourceKind.JELLYFIN) isPartOf(source.url) else source.url.toHttpUrlOrNull()?.let { scheme == it.scheme && host == it.host && port == it.port } == true

/** How each kind of server is told who is asking. */
private fun Source.words(): String = when (kind) {
    SourceKind.SHELF -> "Bearer $token"
    SourceKind.JELLYFIN -> Jellyfin.words(device, token)
    else -> Credentials.basic(user, token, Charsets.UTF_8)
}

/** Whether this address lies on the same server and under the same path as [root]. */
internal fun HttpUrl.isPartOf(root: String): Boolean {
    val r = root.toHttpUrlOrNull() ?: return false
    val path = r.encodedPath.trimEnd('/')
    return scheme == r.scheme && host == r.host && port == r.port && (path.isEmpty() || encodedPath == path || encodedPath.startsWith("$path/"))
}

suspend fun Call.await(): Response = suspendCancellableCoroutine { c ->
    c.invokeOnCancellation { cancel() }
    enqueue(object : Callback {
        override fun onFailure(call: Call, e: IOException) { if (c.isActive) c.resumeWithException(e) }
        override fun onResponse(call: Call, response: Response) = c.resume(response) { _, r, _ -> r.close() }
    })
}
