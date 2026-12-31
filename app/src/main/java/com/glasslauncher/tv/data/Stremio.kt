package com.glasslauncher.tv.data

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

/**
 * Stremio account: its add-ons (as catalogs) and what you're watching (Continue Watching), from api.strem.io.
 * Sign in with a code approved on the phone (link.stremio.com, like the Stremio TV apps) or with email and
 * password. The key stays on the TV, in its own preferences file.
 */
class Stremio(ctx: Context, /** Whose sign-in: each of Glassio's profiles has its own. */ profile: Int = Profiles.active(ctx)) {
    private val sp = Profiles.prefs(ctx, "glass_stremio", profile)
    val connected: Boolean get() = key.isNotBlank()
    val email: String get() = sp.getString("email", "").orEmpty()
    private val key: String get() = sp.getString("authKey", "").orEmpty()
    @Volatile var lastError = ""

    private fun req(url: String, body: JSONObject? = null): Pair<Int, String> {
        val c = URL(url).openConnection() as HttpURLConnection
        c.connectTimeout = 8000; c.readTimeout = 15000
        c.setRequestProperty("Content-Type", "application/json")
        try {
            if (body != null) { c.requestMethod = "POST"; c.doOutput = true; c.outputStream.use { it.write(body.toString().toByteArray()) } }
            val code = c.responseCode
            return code to runCatching { (if (code in 200..299) c.inputStream else c.errorStream)?.bufferedReader()?.use { it.readText() } }.getOrNull().orEmpty()
        } finally { c.disconnect() }
    }

    private fun api(method: String, body: JSONObject): JSONObject {
        val (c, t) = req((AccountsTest.base?.plus("/stremio") ?: "https://api.strem.io/api") + "/$method", body.put("authKey", key))
        check(c in 200..299) { "Stremio answered HTTP $c" }
        val o = JSONObject(t)
        o.optJSONObject("error")?.let { e -> if (e.optInt("code") == 1) signOut(); error(e.optString("message", "Stremio error")) }
        return o
    }

    private fun keep(auth: String, mail: String) { sp.edit().putString("authKey", auth).putString("email", mail).apply() }

    fun signOut() { sp.edit().clear().apply() }

    /** Email and password sign-in (the password isn't kept). */
    fun login(mail: String, password: String): Boolean = runCatching {
        val (c, t) = req("https://api.strem.io/api/login", JSONObject().put("type", "Login").put("email", mail.trim()).put("password", password).put("facebook", false))
        check(c in 200..299) { "Stremio answered HTTP $c" }
        val o = JSONObject(t)
        o.optJSONObject("error")?.let { error(it.optString("message", "Wrong email or password")) }
        val r = o.getJSONObject("result")
        keep(r.getString("authKey"), r.optJSONObject("user")?.optString("email").orEmpty().ifBlank { mail.trim() })
        true
    }.getOrElse { lastError = it.why ?: "Sign-in failed"; false }

    /**
     * Blocking. Approves a Stremio app's own sign-in code with this account, as stremio.com's page does on a phone
     * (POST link.stremio.com/api/write with the account's key). The app then reads the same key at its next poll.
     * Null when Stremio couldn't be asked, else (approved, Stremio's words).
     */
    fun approveLink(code: String): Pair<Boolean, String>? = runCatching {
        if (!connected) return null
        // (A session of its own for the app: signing out there ends only that one. Never this account's own key: Stremio's
        // sign-out deletes the session it is given, and Glassio would be signed out with the app.)
        val own = newSession() ?: return false to I18n.tr("Stremio gave no session for the app")
        val (c, t) = req("https://link.stremio.com/api/write?code=" + java.net.URLEncoder.encode(code, "UTF-8"), JSONObject().put("authKey", own))
        val o = runCatching { JSONObject(t) }.getOrNull()
        val err = o?.optJSONObject("error") ?: o?.optJSONObject("result")?.optJSONObject("error")
        when {
            c !in 200..299 -> false to "Stremio answered HTTP $c"
            o == null -> false to I18n.tr("Stremio answered something else")
            err != null -> false to err.optString("message", "Stremio refused the code")
            else -> true to ""
        }
    }.onFailure { Glog.w("Stremio: approving an app's sign-in", it) }.getOrNull()

    /**
     * A new session of this account (Stremio's loginWithToken with this account's key, as its own clients use it), or
     * null. Kept only when this account's own key still works after it: a token sign-in that ended the old session
     * would otherwise leave Glassio signed out, so then the new key becomes Glassio's and none is handed on.
     */
    private fun newSession(): String? {
        val mine = key
        val (c, t) = req("https://api.strem.io/api/loginWithToken", JSONObject().put("type", "LoginWithToken").put("token", mine))
        if (c !in 200..299) { Glog.i("Stremio: no new session (HTTP $c)"); return null }
        val o = runCatching { JSONObject(t) }.getOrNull() ?: return null
        o.optJSONObject("error")?.let { Glog.i("Stremio: no new session (${it.optString("message")})"); return null }
        val fresh = o.optJSONObject("result")?.optString("authKey").orEmpty()
        if (fresh.isBlank() || fresh == mine) { Glog.i("Stremio: no new session (the same one)"); return null }
        if (!works(mine)) { keep(fresh, email); Glog.i("Stremio: the token sign-in replaced the session: Glassio keeps the new one"); return null }
        return fresh
    }

    /** Does [auth] still open this account (getUser answers without an error)? */
    private fun works(auth: String): Boolean = runCatching {
        val (c, t) = req("https://api.strem.io/api/getUser", JSONObject().put("type", "GetUser").put("authKey", auth))
        c in 200..299 && JSONObject(t).optJSONObject("error") == null
    }.getOrDefault(false)

    /**
     * For QA only (dev key): a second session made and signed out of again, then whether Glassio's own still works.
     * Never logs a key.
     */
    fun qaSessionTest(): String {
        if (!connected) return "not signed in"
        val s = newSession() ?: return "no second session"
        val (c, _) = req("https://api.strem.io/api/logout", JSONObject().put("type", "Logout").put("authKey", s))
        return "second session made, signed out of it (HTTP $c), the second one still works: ${works(s)}, Glassio's still works: ${works(key)}"
    }

    data class Link(val code: String, val url: String)

    /** Phone sign-in step 1: a code to approve at link.stremio.com. */
    fun startLink(): Link {
        val (c, t) = req("https://link.stremio.com/api/v2/create?type=Create")
        check(c in 200..299) { "Stremio answered HTTP $c" }
        val r = JSONObject(t).getJSONObject("result")
        val code = r.getString("code")
        return Link(code, r.optString("link").ifBlank { "https://link.stremio.com/?code=$code" })
    }

    /** Phone sign-in step 2: waits (up to 10 min) for the code to be approved. */
    fun waitLink(l: Link, cancelled: () -> Boolean): Boolean {
        val end = System.currentTimeMillis() + 10 * 60_000L
        while (System.currentTimeMillis() < end && !cancelled()) {
            Thread.sleep(3000)
            val (c, t) = runCatching { req("https://link.stremio.com/api/v2/read?type=Read&code=${l.code}") }.getOrNull() ?: continue
            if (c !in 200..299) continue
            val auth = runCatching { JSONObject(t).optJSONObject("result")?.optString("authKey") }.getOrNull().orEmpty()
            if (auth.isNotBlank()) {
                keep(auth, "")
                // (Stremio hands on the approving device's own key: a session of Glassio's own instead, so a sign-out on
                // that phone or app leaves Glassio signed in. Kept only when Stremio gives one.)
                runCatching { newSession() }.getOrNull()?.let { keep(it, email); Glog.i("Stremio: a session of Glassio's own") }
                runCatching { api("getUser", JSONObject().put("type", "GetUser")).optJSONObject("result")?.optString("email") }.getOrNull()
                    ?.takeIf { it.isNotBlank() }?.let { sp.edit().putString("email", it).apply() }
                return true
            }
        }
        lastError = "The code expired"
        return false
    }

    /** Blocking. The account's add-ons whole, as Stremio keeps them ("transportUrl", "manifest", "flags"). An error when they couldn't be read. */
    fun collection(): List<JSONObject> {
        val a = api("addonCollectionGet", JSONObject().put("type", "AddonCollectionGet").put("update", true)).getJSONObject("result").getJSONArray("addons")
        return (0 until a.length()).map { a.getJSONObject(it) }
    }

    /**
     * Blocking. Puts [new] add-ons ("transportUrl", "manifest") after the account's own. Stremio keeps the list as one and takes it
     * whole, as its own apps send it: read right before, sent back as it came with the new ones at its end, and read again. An
     * empty list (every account has Stremio's own add-ons) was not read right: nothing is sent then.
     */
    fun addAddons(new: List<JSONObject>) {
        val there = collection()
        check(there.isNotEmpty()) { "Your Stremio add-ons couldn't be read, so nothing was changed" }
        fun id(o: JSONObject) = AddonCopy.base(o.optString("transportUrl")).lowercase()
        val have = there.mapTo(HashSet(), ::id); val add = new.filter { have.add(id(it)) }
        if (add.isEmpty()) return
        val flags = JSONObject().put("official", false).put("protected", false)
        api("addonCollectionSet", JSONObject().put("type", "AddonCollectionSet").put("addons", JSONArray(there + add.map { it.put("flags", flags) })))
        check(collection().size >= there.size + add.size) { "Stremio didn't take them" }
    }

    /** The account's add-ons (manifest links). Null when it couldn't be read. */
    fun addons(): List<String>? = runCatching {
        collection().map { it.optString("transportUrl") }.filter { u -> u.startsWith("http") }
            // Stremio's own built-in add-ons give no catalogs worth showing twice.
            .filterNot { it.contains("v3-cinemeta") || it.contains("opensubtitles") || it.contains("local.strem.io") }
    }.getOrElse { Glog.w("Stremio add-ons", it); null }

    data class Progress(val id: String, val imdb: String, val season: Int, val episode: Int, val percent: Int, val at: Long, val raw: JSONObject)

    /** What you're watching in Stremio (library items with a position). */
    fun watching(): List<Progress>? = runCatching {
        val a = api("datastoreGet", JSONObject().put("collection", "libraryItem").put("ids", JSONArray()).put("all", true)).optJSONArray("result") ?: JSONArray()
        (0 until a.length()).mapNotNull { i ->
            val o = a.optJSONObject(i) ?: return@mapNotNull null
            val s = o.optJSONObject("state") ?: return@mapNotNull null
            val off = s.optLong("timeOffset"); val dur = s.optLong("duration")
            if (off <= 0 || dur <= 0 || (o.optBoolean("removed") && !o.optBoolean("temp"))) return@mapNotNull null
            val id = o.optString("_id")
            if (!id.startsWith("tt")) return@mapNotNull null
            val vid = s.optString("video_id").split(':')
            val season = vid.getOrNull(1)?.toIntOrNull() ?: s.optInt("season"); val ep = vid.getOrNull(2)?.toIntOrNull() ?: s.optInt("episode")
            val at = runCatching { java.time.Instant.parse(s.optString("lastWatched")).toEpochMilli() }.getOrDefault(0L)
            Progress(id, id.substringBefore(':'), season, ep, (100 * off / dur).toInt(), at, o)
        }
    }.getOrElse { Glog.w("Stremio watching", it); lastError = it.why ?: ""; null }

    /** What the account has of a title now: the film or episode it is at ("tt…:2:4") and how far into it, in seconds; null: nothing. Blocking; fails when it doesn't answer. */
    fun placeOf(imdb: String): Pair<String, Int>? {
        val o = api("datastoreGet", JSONObject().put("collection", "libraryItem").put("ids", JSONArray().put(imdb)).put("all", false)).optJSONArray("result")?.optJSONObject(0) ?: return null
        val s = o.optJSONObject("state")?.takeIf { !o.optBoolean("removed") || o.optBoolean("temp") } ?: return null
        return s.optString("video_id") to (s.optLong("timeOffset") / 1000).toInt()
    }

    /** Takes a title out of Stremio's Continue Watching (its position goes back to the start). */
    fun dismiss(p: Progress): Boolean = runCatching {
        val o = JSONObject(p.raw.toString())
        o.getJSONObject("state").put("timeOffset", 0)
        o.put("_mtime", java.time.Instant.now().toString())
        api("datastorePut", JSONObject().put("collection", "libraryItem").put("changes", JSONArray().put(o)))
        true
    }.getOrElse { Glog.w("Stremio dismiss", it); false }

    private fun watchedChange(imdb: String, change: (JSONObject) -> Unit): Boolean {
        val o = api("datastoreGet", JSONObject().put("collection", "libraryItem").put("ids", JSONArray().put(imdb)).put("all", false)).optJSONArray("result")?.optJSONObject(0) ?: return false
        change(o.optJSONObject("state") ?: return false)
        o.put("_mtime", java.time.Instant.now().toString())
        api("datastorePut", JSONObject().put("collection", "libraryItem").put("changes", JSONArray().put(o)))
        return true
    }

    /**
     * Marks a title as watched, as Stremio's own apps do (`LibraryItem::mark_as_watched` in stremio-core): the title, not each episode.
     * "": it was watched already; null: the account doesn't have it. Fails with an exception.
     */
    fun markWatched(imdb: String): String? {
        var was = false
        val there = watchedChange(imdb) { s -> was = s.optInt("timesWatched") > 0; if (!was) { s.put("timesWatched", 1); s.put("timeOffset", 0); s.put("lastWatched", java.time.Instant.now().toString()) } }
        return if (!there) null else if (was) "" else "1"
    }
    @Suppress("UNUSED_PARAMETER") fun unmarkWatched(imdb: String, note: String) { watchedChange(imdb) { s -> if (s.optInt("timesWatched") == 1) s.put("timesWatched", 0) } }
}
