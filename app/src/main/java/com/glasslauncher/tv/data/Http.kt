package com.glasslauncher.tv.data

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

/** Small JSON-over-HTTP helper with an on-disk cache that also serves as an offline fallback. */
class Http(ctx: Context) {
    private val dir = File(ctx.cacheDir, "api-cache").apply { mkdirs() }
    /** (One warning a minute at most when saving fails.) */
    @Volatile private var warnedAt = 0L

    private fun key(url: String) =
        MessageDigest.getInstance("SHA-256").digest(url.toByteArray()).joinToString("") { "%02x".format(it) }

    fun text(url: String, ttlMs: Long, bearer: String? = null, key: String? = null, accept: String = "application/json", agent: String = "GlassLauncher/1.0"): String {
        val f = File(dir, key(url) + ".json")
        if (f.exists() && System.currentTimeMillis() - f.lastModified() < ttlMs) {
            runCatching { return f.readText() }
        }
        try {
            val c = URL(url).openConnection() as HttpURLConnection
            c.connectTimeout = 8000; c.readTimeout = 12000
            c.setRequestProperty("Accept", accept)
            c.setRequestProperty("User-Agent", agent)
            if (bearer != null) c.setRequestProperty("Authorization", "Bearer $bearer")
            // (A key sent as it is, without "Bearer": Pexels.)
            if (key != null) c.setRequestProperty("Authorization", key)
            try {
                if (c.responseCode !in 200..299) throw IllegalStateException("HTTP ${c.responseCode}")
                val body = c.inputStream.bufferedReader().use { it.readText() }
                // (Written beside it, then put in its place: another thread could read a half-written file.)
                // (The folder made again when it is gone: a TV short of space empties apps' caches while they run (#83: every
                // save after that failed, the log filled with it and nothing was kept for offline use until a restart).)
                runCatching { if (!dir.isDirectory) dir.mkdirs(); val t = java.io.File(f.path + ".tmp" + Thread.currentThread().id); t.writeText(body); if (!t.renameTo(f)) { f.writeText(body); t.delete() } }
                    .onFailure { val now = System.currentTimeMillis(); if (now - warnedAt > 60_000) { warnedAt = now; Glog.w("Saving a response for later", it) } }
                return body
            } finally { c.disconnect() }
        } catch (e: Exception) {
            if (f.exists()) runCatching { return f.readText() }
            throw e
        }
    }

    fun json(url: String, ttlMs: Long, bearer: String? = null, key: String? = null, agent: String = "GlassLauncher/1.0") = JSONObject(text(url, ttlMs, bearer, key, agent = agent))
    fun jsonArray(url: String, ttlMs: Long = 0) = JSONArray(text(url, ttlMs))

    /** Never cached and never falls back: used for the local Nuvio add-on server. */
    fun liveArray(url: String, timeoutMs: Int = 2500): JSONArray {
        val c = URL(url).openConnection() as HttpURLConnection
        c.connectTimeout = timeoutMs; c.readTimeout = timeoutMs
        try {
            if (c.responseCode !in 200..299) throw IllegalStateException("HTTP ${c.responseCode}")
            return JSONArray(c.inputStream.bufferedReader().use { it.readText() })
        } finally { c.disconnect() }
    }

    /** Fire-and-forget JSON POST (used for the Home Assistant webhook). */
    fun post(url: String, body: JSONObject): Int {
        val c = URL(url).openConnection() as HttpURLConnection
        c.connectTimeout = 4000; c.readTimeout = 6000
        c.requestMethod = "POST"; c.doOutput = true
        c.setRequestProperty("Content-Type", "application/json")
        try {
            c.outputStream.use { it.write(body.toString().toByteArray()) }
            return c.responseCode
        } finally { c.disconnect() }
    }
}

/** Why something failed, in words for the screen: Java's own network errors name hosts and addresses ("Failed to connect to
 *  api.trakt.tv/[2606:…]:443"). Glassio's own words, and the rest, as they are. */
internal val Throwable.why: String? get() = when (this) {
    is java.net.SocketTimeoutException -> "No answer from the server"
    is java.net.UnknownHostException, is java.net.SocketException, is javax.net.ssl.SSLException -> "Can't reach the server"
    is org.json.JSONException -> "The answer couldn't be read"
    else -> message
}

/** Trakt and Simkl take one change a second from an account: one right after another is refused (HTTP 429). Counted from the
 *  answer to the one before: sent 1.1 s apart, two arrived there 0.8 s apart. */
internal class OneASecond {
    private var last = 0L
    @Synchronized fun <T> change(send: () -> T): T {
        val wait = last + 1_100 - android.os.SystemClock.elapsedRealtime()
        if (last > 0 && wait > 0) Thread.sleep(wait)
        try { return send() } finally { last = android.os.SystemClock.elapsedRealtime() }
    }
}

/** Titles as Trakt and Simkl take them: {"movies": [{"ids": {"imdb": …}}], "shows": […]}, each with [more] beside its number. */
internal fun titlesBody(titles: List<HeroItem>, more: JSONObject.() -> Unit = {}): JSONObject = JSONObject().apply {
    for ((kind, l) in titles.groupBy { if (it.type.equals("movie", true)) "movies" else "shows" })
        put(kind, JSONArray(l.map { JSONObject().put("ids", JSONObject().put("imdb", it.id)).apply(more) }))
}

/** QA: Trakt and Simkl at a pretend server ("<base>/trakt", "<base>/simkl"; in memory). */
internal object AccountsTest { @Volatile var base: String? = null }
