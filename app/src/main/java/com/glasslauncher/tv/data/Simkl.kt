package com.glasslauncher.tv.data

import android.content.Context
import com.glasslauncher.tv.BuildConfig
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

/**
 * Simkl account (PIN sign-in on the phone): what you paused (Continue Watching) and your "Plan to watch" list
 * (Library). Needs a Simkl app id: the build's, or one you create at simkl.com/settings/developer and paste.
 */
class Simkl(ctx: Context) {
    private val sp = Profiles.prefs(ctx, "glass_simkl")
    var clientId: String
        get() = sp.getString("client", "").orEmpty().ifBlank { BuildConfig.SIMKL_CLIENT_ID }
        set(v) { sp.edit().putString("client", v.trim()).apply() }
    val available: Boolean get() = clientId.isNotBlank()
    val connected: Boolean get() = token.isNotBlank()
    val user: String get() = sp.getString("user", "").orEmpty()
    /** Whose account this is, for the sync (a name that couldn't be read: the moment it was signed in). */
    val owner: String get() = user.ifBlank { "since ${sp.getLong("since", 0L)}" }
    private val token: String get() = sp.getString("token", "").orEmpty()
    @Volatile var lastError = ""

    /**
     * Simkl allows each user a number of requests a day; once it's used up it answers 429 until the next day.
     * Glassio then stops asking until the time it gave (asking anyway only kept the limit used up), and reads
     * the lists only when Simkl says something changed (/sync/activities), which is one small request.
     */
    val blockedUntil: Long get() = sp.getLong("blockedUntil", 0L)
    val limited: Boolean get() = System.currentTimeMillis() < blockedUntil
    private fun block(daily: Boolean, seconds: Long?) {
        // (Its days end at midnight in New York.)
        val day = java.time.ZonedDateTime.now(java.time.ZoneId.of("America/New_York")).let { java.time.Duration.between(it, it.toLocalDate().plusDays(1).atStartOfDay(it.zone)).seconds + 60 }
        sp.edit().putLong("blockedUntil", System.currentTimeMillis() + 1000 * (seconds ?: if (daily) day else 300L)).apply()
        lastError = if (daily) "Simkl's daily limit for your account is used up; Glassio tries again tomorrow" else "Simkl asked to wait a few minutes"
    }
    @Volatile private var actAll: String? = null
    @Volatile private var actAt = 0L
    /** Simkl's "something changed" stamp, asked at most once a minute. */
    private fun activity(): String? {
        val now = System.currentTimeMillis()
        if (now - actAt < 60_000L) return actAll
        actAt = now
        val (c, t) = call("GET", "/sync/activities")
        actAll = if (c in 200..299) runCatching { JSONObject(t).optString("all").takeIf { it.isNotBlank() } }.getOrNull() else null
        return actAll
    }
    /** After a change Glassio made itself: the lists are read again next time. */
    private fun changedHere() { actAt = 0L; playbackAct = null; planAct = null }
    @Volatile private var playbackAct: String? = null
    @Volatile private var playbackCache: List<Paused>? = null
    @Volatile private var planAct: String? = null
    @Volatile private var planCache: List<Row>? = null
    private val pace = OneASecond()

    private fun call(method: String, path: String, body: Any? = null, retried: Boolean = false): Pair<Int, String> =
        if (method == "GET") send(method, path, body, retried)
        // (Asking where titles are is a POST too, and changes nothing.)
        else try { pace.change { send(method, path, body, retried) } } finally { if (path != "/sync/watched") changedHere() }

    private fun send(method: String, path: String, body: Any?, retried: Boolean, again: Boolean = false): Pair<Int, String> {
        if (limited) return 429 to lastError
        refreshIfDue()
        val c = URL((AccountsTest.base?.plus("/simkl") ?: "https://api.simkl.com") + path + (if (path.contains('?')) "&" else "?") +
            "client_id=$clientId&app-name=glassio&app-version=${BuildConfig.VERSION_NAME}").openConnection() as HttpURLConnection
        c.connectTimeout = 8000; c.readTimeout = 15000; c.requestMethod = method
        c.setRequestProperty("User-Agent", "Glassio/" + BuildConfig.VERSION_NAME)
        c.setRequestProperty("Content-Type", "application/json")
        c.setRequestProperty("simkl-api-key", clientId)
        if (token.isNotBlank()) c.setRequestProperty("Authorization", "Bearer $token")
        try {
            if (body != null) { c.doOutput = true; c.outputStream.use { it.write(body.toString().toByteArray()) } }
            val code = c.responseCode
            // (412 with an account: asked too often for a while.)
            if (code == 429 || code == 412 && token.isNotBlank()) {
                val t = runCatching { c.errorStream?.bufferedReader()?.use { it.readText() } }.getOrNull().orEmpty()
                val seconds = c.getHeaderField("Retry-After")?.trim()?.toLongOrNull()
                // ("rate_limit": two requests too close to each other, over in a second.)
                if (t.contains("rate_limit") && !again) { Thread.sleep((seconds ?: 1L).coerceIn(1L, 10L) * 1000 + 200); return send(method, path, body, retried, again = true) }
                block(daily = t.contains("limit_exceeded") || t.contains("user_limit") || t.contains("daily"), seconds)
                Glog.w("Simkl: $lastError")
                return code to t
            }
            if (code == 401 && token.isNotBlank()) {
                // Expired: try the refresh token once before signing out.
                if (!retried && refresh()) return call(method, path, body, true)
                signOut()
            }
            return code to runCatching { (if (code in 200..299) c.inputStream else c.errorStream)?.bufferedReader()?.use { it.readText() } }.getOrNull().orEmpty()
        } finally { c.disconnect() }
    }

    /** A form POST to Simkl's OAuth 2.0 endpoints. */
    private fun form(path: String, fields: Map<String, String>): Pair<Int, String> {
        val c = URL("https://api.simkl.com$path").openConnection() as HttpURLConnection
        c.connectTimeout = 8000; c.readTimeout = 15000; c.requestMethod = "POST"; c.doOutput = true
        c.setRequestProperty("Content-Type", "application/x-www-form-urlencoded")
        c.setRequestProperty("User-Agent", "Glassio/" + BuildConfig.VERSION_NAME)
        val body = fields.entries.joinToString("&") { (k, v) -> k + "=" + java.net.URLEncoder.encode(v, "UTF-8") }
        try {
            c.outputStream.use { it.write(body.toByteArray()) }
            val code = c.responseCode
            return code to runCatching { (if (code in 200..299) c.inputStream else c.errorStream)?.bufferedReader()?.use { it.readText() } }.getOrNull().orEmpty()
        } finally { c.disconnect() }
    }

    private fun keepTokens(o: JSONObject) {
        sp.edit().putString("token", o.getString("access_token"))
            .putString("refresh", o.optString("refresh_token", sp.getString("refresh", "").orEmpty()))
            .putLong("expires", if (o.has("expires_in")) System.currentTimeMillis() + o.optLong("expires_in") * 1000L else 0L).apply()
    }

    /** OAuth 2.0 tokens last 7 days: renewed a day before they run out (the refresh token lasts 180 days). */
    private fun refreshIfDue() {
        val exp = sp.getLong("expires", 0L)
        if (exp > 0 && System.currentTimeMillis() > exp - 24 * 3600_000L) refresh()
    }

    @Synchronized private fun refresh(): Boolean = runCatching {
        val r = sp.getString("refresh", "").orEmpty()
        if (r.isBlank()) return false
        val (c, t) = form("/oauth2/token", mapOf("grant_type" to "refresh_token", "refresh_token" to r, "client_id" to clientId))
        if (c !in 200..299) return false
        keepTokens(JSONObject(t)); true
    }.getOrDefault(false)

    fun signOut() { val id = sp.getString("client", ""); sp.edit().clear().putString("client", id).apply() }

    /** [qr] is the page to open on the phone (with the code filled in); [device] is set for the OAuth 2.0 flow. */
    data class Pin(val code: String, val url: String, val interval: Int, val expiresIn: Int, val device: String? = null, val qr: String = url)

    /**
     * Sign-in with a code: Simkl's OAuth 2.0 device flow (apps made now are OAuth 2.0 and refuse the old
     * /oauth/pin, "HTTP 400"), or the old PIN flow for older app ids.
     */
    fun startPin(): Pin {
        check(available) { "Add a Simkl app id first" }
        val (dc, dt) = form("/oauth2/device", mapOf("client_id" to clientId, "scope" to "media:read media:write"))
        if (dc in 200..299) {
            val o = JSONObject(dt)
            val uri = o.optString("verification_uri", "https://simkl.com/pin")
            return Pin(o.getString("user_code"), uri, o.optInt("interval", 5), o.optInt("expires_in", 900),
                device = o.getString("device_code"), qr = o.optString("verification_uri_complete").ifBlank { uri })
        }
        val (c, t) = call("GET", "/oauth/pin")
        check(c in 200..299) {
            val why = runCatching { JSONObject(dt).let { it.optString("error_description").ifBlank { it.optString("message") } } }.getOrNull().orEmpty()
                .ifBlank { runCatching { JSONObject(t).optString("message") }.getOrNull().orEmpty() }
            if (why.isNotBlank()) "Simkl: $why" else "Simkl answered HTTP $dc / $c"
        }
        val o = JSONObject(t)
        val u = o.optString("verification_url", "https://simkl.com/pin/")
        val code = o.getString("user_code")
        return Pin(code, u, o.optInt("interval", 5), o.optInt("expires_in", 900), qr = u.trimEnd('/') + "/" + code)
    }

    fun waitPin(p: Pin, cancelled: () -> Boolean): Boolean {
        val end = System.currentTimeMillis() + p.expiresIn * 1000L
        var every = p.interval.coerceAtLeast(2)
        while (System.currentTimeMillis() < end && !cancelled()) {
            Thread.sleep(every * 1000L)
            if (p.device != null) {
                val (c, t) = runCatching { form("/oauth2/token", mapOf("grant_type" to "urn:ietf:params:oauth:grant-type:device_code", "client_id" to clientId, "device_code" to p.device)) }.getOrNull() ?: continue
                val o = runCatching { JSONObject(t) }.getOrNull() ?: continue
                if (c in 200..299 && o.optString("access_token").isNotBlank()) { keepTokens(o); fetchUser(); return true }
                when (o.optString("error")) {
                    "slow_down" -> every += 5
                    "expired_token" -> { lastError = "The code expired"; return false }
                    "invalid_client" -> { lastError = "Simkl doesn't accept this app id"; return false }
                }
                continue
            }
            val (c, t) = runCatching { call("GET", "/oauth/pin/${p.code}") }.getOrNull() ?: continue
            if (c !in 200..299) continue
            val o = runCatching { JSONObject(t) }.getOrNull() ?: continue
            if (o.optString("result") == "OK" && o.optString("access_token").isNotBlank()) {
                sp.edit().putString("token", o.getString("access_token")).apply()
                fetchUser()
                return true
            }
        }
        lastError = "The code expired"
        return false
    }

    private fun fetchUser() {
        sp.edit().putLong("since", System.currentTimeMillis()).apply()
        runCatching { JSONObject(call("POST", "/users/settings").second).optJSONObject("user")?.optString("name") }.getOrNull()
            ?.takeIf { it.isNotBlank() }?.let { sp.edit().putString("user", it).apply() }
    }

    data class Paused(val id: Long, val imdb: String, val season: Int, val episode: Int, val percent: Int, val at: Long)

    /** What you paused (any app that scrobbles to Simkl). */
    fun playback(): List<Paused>? = runCatching {
        val act = activity()
        playbackCache?.let { if (act != null && act == playbackAct) return@runCatching it }
        val (c, t) = call("GET", "/sync/playback")
        check(c in 200..299) { "Simkl answered HTTP $c" }
        val a = if (t.isBlank() || t == "null") JSONArray() else JSONArray(t)
        (0 until a.length()).mapNotNull { i ->
            val o = a.optJSONObject(i) ?: return@mapNotNull null
            val show = o.optJSONObject("show"); val movie = o.optJSONObject("movie"); val ep = o.optJSONObject("episode")
            val imdb = ((show ?: movie)?.optJSONObject("ids")?.optString("imdb")).orEmpty()
            if (!imdb.startsWith("tt")) return@mapNotNull null
            val at = runCatching { java.time.Instant.parse(o.optString("paused_at")).toEpochMilli() }.getOrDefault(0L)
            Paused(o.optLong("id"), imdb, ep?.optInt("season") ?: 0, ep?.optInt("episode", ep.optInt("number")) ?: 0, o.optDouble("progress", 0.0).toInt(), at)
        }.also { playbackCache = it; playbackAct = act }
    }.getOrElse { Glog.w("Simkl playback", it); if (!limited) lastError = it.why ?: ""; null }

    fun removePlayback(id: Long): Boolean = runCatching { call("DELETE", "/sync/playback/$id").first in 200..299 }.getOrDefault(false)

    /** [stays]: Glassio leaves it in the list (see [setPlanToWatch]). */
    data class Item(val imdb: String, val type: String, val name: String, val poster: String, val stays: Boolean)

    /**
     * A title planned there, or rated by the person ([rating], 0 for none). [kind]: the list it is sent back in. [seen]: when
     * it was last watched, "" for never; [whole]: to its end. [imdb] can be missing (much of the anime), or be that of another too
     * (the parts of one).
     */
    internal class Row(val simkl: Long, val imdb: String, val kind: String, val type: String, val name: String, val poster: String,
                       val planned: Boolean, val rating: Int, val seen: String, val whole: Boolean) {
        /** Rated and never watched: there is no list to move it to, and taken out of this one it loses the rating for good. */
        val stays: Boolean get() = planned && rating > 0 && seen.isBlank()
    }

    private fun rows(): List<Row> {
        val act = activity()
        planCache?.let { if (act != null && act == planAct) return it }
        val (c, t) = call("GET", "/sync/all-items")
        check(c in 200..299) { "Simkl answered HTTP $c" }
        return rowsIn(t).also { planCache = it; planAct = act }
    }

    /** "Plan to watch" (movies and shows). */
    fun planToWatch(): List<Item>? = runCatching {
        rows().filter { it.planned && it.imdb.startsWith("tt") }.groupBy { it.imdb }.map { (imdb, l) -> l[0].let { Item(imdb, it.type, it.name, it.poster, l.any { r -> r.stays }) } }
    }.getOrElse { Glog.w("Simkl list", it); null }

    /** Puts a paused position on Simkl (its Continue Watching). */
    fun pausedAt(imdb: String, season: Int, episode: Int, percent: Int): Boolean = runCatching {
        val body = (if (episode > 0) JSONObject().put("show", JSONObject().put("ids", JSONObject().put("imdb", imdb)))
            .put("episode", JSONObject().put("season", season).put("number", episode))
        else JSONObject().put("movie", JSONObject().put("ids", JSONObject().put("imdb", imdb)))).put("progress", percent.coerceIn(1, 79))
        val (c, t) = call("POST", "/scrobble/pause", body)
        if (c !in 200..299 && c != 409) Glog.w("Simkl pause: HTTP $c $t")
        c in 200..299 || c == 409
    }.getOrDefault(false)

    private fun change(path: String, body: JSONObject): Boolean = call("POST", path, body).first in 200..299

    /** [rows] by Simkl's own numbers: the very titles meant, whichever IMDb number they share or lack. */
    private fun bodyOf(rows: List<Row>, more: JSONObject.(Row) -> Unit = {}) = JSONObject().apply {
        for ((kind, l) in rows.groupBy { it.kind }) put(kind, JSONArray(l.map { r -> JSONObject().put("ids", JSONObject().put("simkl", r.simkl)).apply { more(r) } }))
    }

    /** Where each of [titles] (100 at most) is there, in the same order: "list" is null for one in none, and missing for one Simkl doesn't know. */
    private fun whereAre(titles: List<HeroItem>): List<JSONObject> {
        val (c, t) = call("POST", "/sync/watched", JSONArray(titles.map { JSONObject().put("ids", JSONObject().put("imdb", it.id)) }))
        check(c in 200..299) { "Simkl answered HTTP $c" }
        val r = JSONArray(t)
        check(r.length() == titles.size) { "Simkl answered for ${r.length()} of ${titles.size} titles" }
        return titles.indices.map { r.getJSONObject(it) }
    }

    /**
     * "Like" on Simkl, which has no likes: a 10/10 rating, taken back when you unlike. A title the person rated themselves
     * keeps that rating, whichever it is: a new one would write over it.
     */
    fun setLiked(add: Boolean, titles: List<HeroItem>): Boolean = runCatching {
        val rated = rows().filter { it.rating > 0 }
        titles.filter { t -> !add || rated.none { it.imdb == t.id } }.chunked(50).all { some ->
            val at = whereAre(some).map { it.optLong("simkl", -1) }
            fun of(i: Int) = rated.filter { it.imdb == some[i].id || it.simkl == at[i] }
            if (add) some.filterIndexed { i, _ -> of(i).isEmpty() }.let { it.isEmpty() || change("/sync/ratings", titlesBody(it) { put("rating", 10) }) }
            else some.indices.flatMap { of(it) }.filter { it.rating == 10 }.distinct().let { it.isEmpty() || change("/sync/ratings/remove", bodyOf(it)) }
        }
    }.getOrElse { Glog.w("Simkl like", it); false }

    /**
     * Adds titles to "Plan to watch", or takes them out of it; true when none of those to take out is in it any more.
     *
     * Added: only one that is in none of the lists there. One that is watched, or being watched, would be moved back to
     * planned. Taken out: Simkl's only removal wipes the watched record with the title, and its rating for good, so one that
     * was watched goes to where watched ones are instead (its date kept), and one only rated stays.
     */
    fun setPlanToWatch(add: Boolean, titles: List<HeroItem>): Boolean = runCatching {
        if (add) return@runCatching titles.chunked(50).all { some ->
            val at = whereAre(some)
            some.filterIndexed { i, _ -> at[i].has("list") && at[i].isNull("list") }.let { it.isEmpty() || change("/sync/add-to-list", titlesBody(it) { put("to", "plantowatch") }) }
        }
        var planned = rows().filter { it.planned }
        titles.chunked(50).map { some ->
            val at = whereAre(some).filter { it.optString("list") == "plantowatch" }.map { it.getLong("simkl") }
            // (Planned there, and not in the list as it was last read: it was added a moment ago.)
            fun known() = at.all { n -> planned.any { it.simkl == n } }
            if (!known()) { planAct = null; planned = rows().filter { it.planned } }
            if (!known()) error("the list changed while it was read")
            val these = planned.filter { r -> r.simkl in at || some.any { it.id == r.imdb } }
            val (stay, go) = these.partition { it.stays }
            val (seen, plain) = go.partition { it.seen.isNotBlank() }
            if (stay.isNotEmpty()) Glog.i("Simkl: ${stay.size} titles stay planned, their rating there would go with them")
            (seen.isEmpty() || change("/sync/add-to-list", bodyOf(seen) { r -> put("to", if (r.whole) "completed" else "watching"); if (r.kind == "movies") put("watched_at", r.seen) })) &&
                (plain.isEmpty() || change("/sync/history/remove", bodyOf(plain))) && stay.isEmpty()
        }.all { it }
    }.getOrElse { Glog.w("Simkl plan to watch", it); false }

    /** Moves a title to what was watched. Where it was before ("none" in no list), to take it back by; "": it was there already. Fails with an exception. */
    fun markWatched(item: HeroItem): String {
        val w = whereAre(listOf(item))[0]
        check(w.has("list")) { "Simkl doesn't know this title" }
        val was = if (w.isNull("list")) "none" else w.getString("list")
        if (was == "completed") return ""
        check(change("/sync/add-to-list", titlesBody(listOf(item)) { put("to", "completed") })) { "Simkl refused the change" }
        return was
    }

    /**
     * Puts it back where it was. One that was in no list is taken out again, unless the person rated it meanwhile (its rating would go with
     * it); one that was being watched is in that list again, its episodes still marked: Simkl keeps no record of which the mark added.
     */
    fun unmarkWatched(item: HeroItem, was: String) {
        val done = when (was) {
            "none" -> { planAct = null; rows().any { it.imdb == item.id && it.rating > 0 } || change("/sync/history/remove", titlesBody(listOf(item))) }
            else -> change("/sync/add-to-list", titlesBody(listOf(item)) { put("to", was) })
        }
        check(done) { "Simkl refused the change" }
    }

    companion object {
        /** The rows of /sync/all-items that Glassio needs. (App ids of before get "null" for an empty list.) */
        internal fun rowsIn(text: String): List<Row> {
            val o = if (text.isBlank() || text.trim() == "null") JSONObject() else JSONObject(text)
            return listOf("movies" to "movie", "shows" to "series", "anime" to "series").flatMap { (k, type) ->
                val a = o.optJSONArray(k) ?: JSONArray()
                (0 until a.length()).mapNotNull { i ->
                    val e = a.optJSONObject(i) ?: return@mapNotNull null
                    val m = e.optJSONObject(if (type == "movie") "movie" else "show") ?: return@mapNotNull null
                    val ids = m.optJSONObject("ids") ?: return@mapNotNull null
                    val planned = e.optString("status") == "plantowatch"; val rating = e.optInt("user_rating")
                    if (!planned && rating == 0) return@mapNotNull null
                    // (An anime film is a film everywhere else.)
                    Row(ids.optLong("simkl"), ids.optString("imdb"), if (type == "movie") "movies" else "shows", if (e.optString("anime_type") == "movie") "movie" else type,
                        m.optString("title"), m.optString("poster").takeIf { it.isNotBlank() && !m.isNull("poster") }?.let { "https://wsrv.nl/?url=https://simkl.in/posters/${it}_m.jpg" }.orEmpty(),
                        planned, rating, if (e.isNull("last_watched_at")) "" else e.optString("last_watched_at"),
                        type == "movie" || e.optInt("total_episodes_count") in 1..e.optInt("watched_episodes_count"))
                }
            }
        }
    }
}
