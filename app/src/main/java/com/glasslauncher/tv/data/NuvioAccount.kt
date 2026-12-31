package com.glasslauncher.tv.data

import android.content.Context
import com.glasslauncher.tv.BuildConfig
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

/**
 * The Nuvio account (api.nuvio.tv), signed in on the TV with a code like the Nuvio apps do: its Library is the
 * one Nuvio Legacy, the official Nuvio app and the forks that sync with the account all share.
 *
 * Sign-in: an anonymous session asks for a TV code, the person approves it on nuvio.tv with the phone, and the
 * code is exchanged for the account's tokens. Tokens stay on the TV, in their own preferences file.
 *
 * A self-hosted Nuvio backend (its own Supabase project) works too: its address, its anon key and, if it has one,
 * its TV sign-in page are set in Settings → Connections or on the phone page; without that page, the account
 * signs in with its email and password.
 */
class NuvioAccount(ctx: Context) {
    private val appCtx = ctx.applicationContext
    private val sp = ctx.getSharedPreferences("glass_nuvio", Context.MODE_PRIVATE)
    /** The backend: the official one unless a self-hosted one is set. */
    val server: String get() = sp.getString("server", "").orEmpty()
    private val customKey: String get() = sp.getString("serverKey", "").orEmpty()
    /** The page where a TV code is approved (the official nuvio.tv one by default). */
    val loginPage: String get() = sp.getString("loginPage", "").orEmpty().ifBlank { if (custom) "" else OFFICIAL_LOGIN }
    val custom: Boolean get() = server.isNotBlank()
    private val key: String get() = if (custom) customKey else BuildConfig.NUVIO_ANON_KEY
    private val base: String get() = if (custom) server else OFFICIAL

    /**
     * Uses a self-hosted backend ([url] blank: the official one again). Signs out first: an account's tokens
     * belong to the server that gave them.
     */
    fun setServer(url: String, anonKey: String, login: String) {
        val u = url.trim().trimEnd('/')
        require(u.isBlank() || u.startsWith("https://") || u.startsWith("http://")) { "The address starts with https://" }
        require(u.isBlank() || anonKey.isNotBlank() || u == server && customKey.isNotBlank()) { "Add the server's anon key (Supabase → Project Settings → API)" }
        signOut()
        sp.edit().putString("server", u).apply {
            if (u.isBlank()) { remove("serverKey"); remove("loginPage") }
            else { if (anonKey.isNotBlank()) putString("serverKey", anonKey.trim()); putString("loginPage", login.trim()) }
        }.apply()
    }

    val available: Boolean get() = key.isNotBlank()
    val connected: Boolean get() = sp.getString("refresh", "").orEmpty().isNotBlank()
    val email: String get() = sp.getString("email", "").orEmpty()
    @Volatile var lastError: String = ""

    data class Code(val code: String, val url: String, val nonce: String, val anon: String, val interval: Int)

    private fun call(path: String, body: Any, bearer: String?): Pair<Int, String> {
        val c = URL(base + path).openConnection() as HttpURLConnection
        c.connectTimeout = 8000; c.readTimeout = 15000
        c.requestMethod = "POST"
        c.setRequestProperty("Content-Type", "application/json")
        c.setRequestProperty("apikey", key)
        c.setRequestProperty("Authorization", "Bearer ${bearer ?: key}")
        try {
            c.doOutput = true; c.outputStream.use { it.write(body.toString().toByteArray()) }
            val code = c.responseCode
            val text = runCatching { (if (code in 200..299) c.inputStream else c.errorStream)?.bufferedReader()?.use { it.readText() } }.getOrNull().orEmpty()
            return code to text
        } finally { c.disconnect() }
    }

    /** Step 1: a code to approve at nuvio.tv (shown as a QR). */
    fun startLogin(): Code {
        val (sc, st) = call("/auth/v1/signup", JSONObject(), null)
        val anon = if (sc in 200..299) JSONObject(st).optString("access_token") else ""
        check(anon.isNotBlank()) { "Nuvio answered HTTP $sc" }
        val nonce = java.util.UUID.randomUUID().toString()
        fun start(withName: Boolean) = call("/rest/v1/rpc/start_tv_login_session", JSONObject()
            .put("p_device_nonce", nonce).apply { if (loginPage.isNotBlank()) put("p_redirect_base_url", loginPage) }
            .apply { if (withName) put("p_device_name", "Glassio") }, anon)
        var (code, text) = start(true)
        if (code !in 200..299) { val r = start(false); code = r.first; text = r.second }
        check(code in 200..299) { "Nuvio answered HTTP $code" }
        val o = text.trim().let { if (it.startsWith("[")) JSONArray(it).getJSONObject(0) else JSONObject(it) }
        val c = o.getString("code")
        val page = o.optString("web_url").ifBlank { loginPage.takeIf { it.isNotBlank() }?.let { "$it?code=$c" }.orEmpty() }
        check(page.isNotBlank()) { "This server has no TV sign-in page: sign in with email instead" }
        return Code(c, page, nonce, anon, o.optInt("poll_interval_seconds", 3).coerceIn(1, 30))
    }

    /** Step 2: waits until the code is approved, then keeps the account's tokens. */
    fun waitForApproval(c: Code, cancelled: () -> Boolean): Boolean {
        lastError = "The code expired"
        val end = System.currentTimeMillis() + 10 * 60_000L
        while (System.currentTimeMillis() < end && !cancelled()) {
            Thread.sleep(c.interval * 1000L)
            val (pc, pt) = runCatching { call("/rest/v1/rpc/poll_tv_login_session", JSONObject().put("p_code", c.code).put("p_device_nonce", c.nonce), c.anon) }
                .getOrNull() ?: continue
            if (pc !in 200..299) continue
            val o = pt.trim().let { if (it.startsWith("[")) JSONArray(it).optJSONObject(0) ?: JSONObject() else JSONObject(it) }
            when (val status = o.optString("status")) {
                "", "pending" -> continue
                "expired", "cancelled" -> { lastError = if (status == "expired") "The code expired" else "The code was cancelled"; return false }
                else -> {
                    val (ec, et) = call("/functions/v1/tv-logins-exchange", JSONObject().put("code", c.code).put("device_nonce", c.nonce), c.anon)
                    if (ec in 200..299 && keep(et)) return true
                    if (ec >= 500) continue
                    Glog.w("Nuvio exchange ($status): HTTP $ec"); lastError = "Nuvio refused the sign-in (HTTP $ec)"; return false
                }
            }
        }
        return false
    }

    private fun keep(text: String): Boolean {
        val o = runCatching { JSONObject(text) }.getOrNull() ?: return false
        val s = o.optJSONObject("session") ?: o
        val access = s.optString("access_token"); val refresh = s.optString("refresh_token")
        if (access.isBlank() || refresh.isBlank()) return false
        val exp = System.currentTimeMillis() + s.optLong("expires_in", 3600) * 1000
        val mail = (s.optJSONObject("user") ?: o.optJSONObject("user"))?.optString("email").orEmpty()
        sp.edit().putString("access", access).putString("refresh", refresh).putLong("exp", exp)
            .apply { if (mail.isNotBlank()) putString("email", mail) }.apply()
        return true
    }

    private fun access(force: Boolean = false): String? {
        if (!connected) return null
        val a = sp.getString("access", "").orEmpty()
        if (!force && a.isNotBlank() && System.currentTimeMillis() < sp.getLong("exp", 0) - 60_000) return a
        val (c, t) = call("/auth/v1/token?grant_type=refresh_token", JSONObject().put("refresh_token", sp.getString("refresh", "")), null)
        if (c in 200..299 && keep(t)) return sp.getString("access", null)
        Glog.w("Nuvio refresh: HTTP $c")
        if (c == 400 || c == 401) signOut()
        return null
    }

    /** Signs in with the account's email and password (any Nuvio backend, self-hosted ones included). Blocking. */
    fun signInWithPassword(email: String, password: String): Boolean {
        lastError = ""
        val (c, t) = runCatching { call("/auth/v1/token?grant_type=password", JSONObject().put("email", email.trim()).put("password", password), null) }
            .getOrElse { lastError = it.why ?: "No answer"; return false }
        if (c in 200..299 && keep(t)) {
            if (email.isNotBlank() && this.email.isBlank()) sp.edit().putString("email", email.trim()).apply()
            return true
        }
        lastError = runCatching { JSONObject(t).let { it.optString("error_description").ifBlank { it.optString("msg") } } }.getOrNull()?.ifBlank { null } ?: "HTTP $c"
        return false
    }

    /** Signs out (the server chosen stays, and the profile: without it, signing in again read and changed the main one's Library). */
    fun signOut() { sp.edit().remove("access").remove("refresh").remove("exp").remove("email").apply() }

    /**
     * The account's profile Glassio reads and saves to (Continue Watching, Library, add-ons): 1 is the account's main
     * profile, the one used before this could be chosen (Settings → Connections → Nuvio profile).
     */
    val profile: Int get() = sp.getInt("profile", 1)
    val profileName: String get() = sp.getString("profileName", "").orEmpty()
    fun setProfile(id: Int, name: String) { sp.edit().putInt("profile", id).putString("profileName", name).apply() }

    /** The account's profiles as Nuvio sends them, each with its number. Null when signed out. */
    private fun profileRows(): List<Pair<Int, JSONObject>>? {
        var tok = access() ?: return null
        var (c, t) = call("/rest/v1/rpc/sync_pull_profiles", JSONObject(), tok)
        if (c == 401) { tok = access(force = true) ?: return null; val r = call("/rest/v1/rpc/sync_pull_profiles", JSONObject(), tok); c = r.first; t = r.second }
        check(c in 200..299) { "Nuvio answered HTTP $c" }
        val a = JSONArray(t)
        return (0 until a.length()).mapNotNull { i -> a.optJSONObject(i)?.let { o -> o.optInt("profile_index", -1).takeIf { it > 0 }?.let { it to o } } }.sortedBy { it.first }
            .also { l -> shares = android.os.SystemClock.elapsedRealtime() to listOf("addons", "plugins").associateWith { k -> l.filter { (id, o) -> id != 1 && o.optBoolean("uses_primary_$k") }.map { it.first }.toSet() } }
    }
    /** Which profiles use the main one's, and when that was read. */
    @Volatile private var shares: Pair<Long, Map<String, Set<Int>>>? = null
    /**
     * [profile] uses the main profile's add-ons ([kind] "addons") or plugins ("plugins") in place of its own: a switch in Nuvio,
     * read again when it is older than five minutes. Blocking; an error when it was never read: taken for "its own", a list
     * nobody uses was read as the profile's.
     */
    fun usesMain(kind: String, profile: Int): Boolean {
        if (profile == 1) return false
        if (shares?.let { android.os.SystemClock.elapsedRealtime() - it.first < 300_000L } != true) runCatching { profileRows() }.onFailure { Glog.w("Nuvio profiles", it) }
        return (shares ?: error("Nuvio couldn't be reached")).second[kind]?.contains(profile) == true
    }

    /** The account's profiles (its number and name, in Nuvio's order). Null on failure. */
    fun profiles(): List<Pair<Int, String>>? = runCatching { profileRows()?.map { (id, o) -> id to o.optString("name").ifBlank { "Profile $id" } } }.getOrElse { lastError = it.why.orEmpty(); null }

    /**
     * The account's profiles as the chooser shows them (name, picture, colour, PIN). Null on failure.
     * Their pictures are fetched onto the TV on the way (see [NuvioAvatars]); a picture that can't be fetched
     * leaves the profile with its letter.
     */
    fun profileInfos(): List<Profiles.Info>? = runCatching {
        profileRows()?.map { (id, o) ->
            fun text(k: String) = if (o.isNull(k)) "" else o.optString(k)
            Profiles.Info(id, text("name").ifBlank { "Profile $id" }, text("avatar_url"), text("avatar_color_hex"), o.optBoolean("pin_enabled"),
                avatarId = text("avatar_id"))
        }?.let { list -> runCatching { NuvioAvatars.fetch(appCtx, this, list) }.onFailure { Glog.w("Nuvio profile pictures", it) }.getOrDefault(list) }
    }.getOrElse { lastError = it.why.orEmpty(); null }

    /**
     * Blocking. Asks Nuvio whether [pin] is the PIN of profile [profile] (`verify_profile_pin`, as Nuvio's own TV app
     * does): (unlocked, seconds to wait after too many wrong tries). Null when Nuvio can't be reached or doesn't answer
     * as expected. The PIN goes to Nuvio only, over its own connection; it is never logged.
     */
    fun verifyPin(profile: Int, pin: String): Pair<Boolean, Int>? = runCatching {
        var tok = access() ?: return null
        val body = JSONObject().put("p_profile_id", profile).put("p_pin", pin)
        var (c, t) = call("/rest/v1/rpc/verify_profile_pin", body, tok)
        if (c == 401) { tok = access(force = true) ?: return null; val r = call("/rest/v1/rpc/verify_profile_pin", body, tok); c = r.first; t = r.second }
        check(c in 200..299) { "Nuvio answered HTTP $c" }
        pinAnswer(t)
    }.onFailure { Glog.w("Nuvio PIN check: " + (it.message ?: it.javaClass.simpleName)) }.getOrNull()

    /**
     * Blocking. Approves a Nuvio app's own sign-in code with this account, as Nuvio's sign-in page does on a phone:
     * the short code of six (`approve_device_login_session`) or the older long one (`approve_tv_login_session`).
     * The app then signs itself in at its next poll. Null when Nuvio couldn't be asked, else (approved, Nuvio's words).
     * Nuvio blocks an account for 5 minutes after 5 wrong short codes: never called with a guess.
     */
    fun approveDevice(code: String, short: Boolean): Pair<Boolean, String>? = runCatching {
        var tok = access() ?: return null
        val path = if (short) "/rest/v1/rpc/approve_device_login_session" else "/rest/v1/rpc/approve_tv_login_session"
        val body = if (short) JSONObject().put("p_user_code", code) else JSONObject().put("p_code", code)
        var (c, t) = call(path, body, tok)
        if (c == 401) { tok = access(force = true) ?: return null; val r = call(path, body, tok); c = r.first; t = r.second }
        if (c !in 200..299) return false to (runCatching { JSONObject(t).optString("message") }.getOrNull().orEmpty().ifBlank { "Nuvio answered HTTP $c" })
        val o = t.trim().let { if (it.startsWith("[")) JSONArray(it).optJSONObject(0) ?: JSONObject() else JSONObject(it) }
        o.optBoolean("success") to o.optString("message")
    }.onFailure { Glog.w("Nuvio: approving an app's sign-in", it) }.getOrNull()

    /** For [NuvioAvatars]: one of Nuvio's lists of ready-made pictures ([member]: the supporters' one, which needs the account). */
    internal fun avatarCatalog(member: Boolean): JSONArray? = runCatching {
        val tok = if (member) access() ?: return null else null
        val (c, t) = call("/rest/v1/rpc/" + (if (member) "get_member_profile_avatar_catalog" else "get_avatar_catalog"), JSONObject(), tok)
        check(c in 200..299) { "Nuvio answered HTTP $c" }
        JSONArray(t)
    }.onFailure { Glog.w("Nuvio pictures list" + (if (member) " (supporters)" else ""), it) }.getOrNull()

    /** For [NuvioAvatars]: where a ready-made picture is, and what to send with the request (the supporters' ones need the account). */
    internal fun avatarRequest(path: String, member: Boolean): Pair<String, Map<String, String>>? {
        val p = path.trim().trimStart('/')
        if (p.startsWith("http://") || p.startsWith("https://")) return p to emptyMap()
        if (!member) return "$base/storage/v1/object/public/avatars/$p" to emptyMap()
        val tok = access() ?: return null
        return "$base/storage/v1/object/authenticated/membership-profile-avatars/$p" to mapOf("apikey" to key, "Authorization" to "Bearer $tok")
    }

    /** Test: what Nuvio sends for each profile, as field names with the kind of value (the values only of its number, its ready-made picture and its colours). */
    fun profileFields(): String = runCatching {
        val tok = access() ?: return "not signed in"
        val (c, t) = call("/rest/v1/rpc/sync_pull_profiles", JSONObject(), tok)
        if (c !in 200..299) return "HTTP $c"
        val a = JSONArray(t)
        "${a.length()} profiles; " + (0 until a.length()).joinToString(" | ") { i ->
            val o = a.getJSONObject(i)
            o.keys().asSequence().joinToString(", ") { k -> val v = o.opt(k); "$k:" + when (v) {
                null, JSONObject.NULL -> "null"; is String -> if (k == "avatar_id" || k == "profile_background_id" || v.startsWith("#")) "\"$v\"" else "text(${v.length})" + (if (v.startsWith("http")) " link" else "")
                is Number -> if (k == "profile_index") "number=$v" else "number"; is Boolean -> "yes/no"; else -> v.javaClass.simpleName } }
        }
    }.getOrElse { "failed: ${it.message}" }

    companion object {
        /** Nuvio's answer to a PIN check, a list with one row or the row itself: (unlocked, retry_after_seconds). Null: not that. */
        fun pinAnswer(text: String): Pair<Boolean, Int>? = runCatching {
            val t = text.trim()
            val o = if (t.startsWith("[")) JSONArray(t).optJSONObject(0) else JSONObject(t)
            if (o == null) false to 0 else if (!o.has("unlocked")) null else o.optBoolean("unlocked") to o.optInt("retry_after_seconds", 0)
        }.getOrNull()
        /**
         * A list read [size] rows at a time while other devices may change it. Each page starts with the last row of the one
         * before: when it doesn't, or has a row of an earlier page, rows moved between the two and one may be in neither. It is
         * read again then, three times at most, and what any of them had counts.
         */
        internal fun <T> overlapped(size: Int, key: (T) -> String, page: (offset: Int) -> List<T>): List<T> {
            val all = LinkedHashMap<String, T>()
            repeat(3) {
                val seen = LinkedHashSet<String>(); var moved = false; var offset = 0
                do {
                    val p = page(offset); val keys = p.map(key)
                    if (offset > 0 && (keys.firstOrNull() != seen.last() || keys.drop(1).any { it in seen })) moved = true
                    seen += keys; p.forEachIndexed { i, t -> all[keys[i]] = t }
                    offset += size - 1
                } while (p.size == size && (offset < 20_000 || error("the list doesn't end")))
                if (!moved) return all.values.toList()
            }
            return all.values.toList()
        }
        const val OFFICIAL = "https://api.nuvio.tv"
        const val OFFICIAL_LOGIN = "https://nuvio.tv/tv-login"
    }

    private fun rawPage(profile: Int, offset: Int, tok0: String): Pair<JSONArray, String> {
        var tok = tok0
        val body = JSONObject().put("p_profile_id", profile).put("p_limit", 500).put("p_offset", offset)
        var (c, t) = call("/rest/v1/rpc/sync_pull_library", body, tok)
        if (c == 401) { tok = access(force = true) ?: error("signed out"); val r = call("/rest/v1/rpc/sync_pull_library", body, tok); c = r.first; t = r.second }
        check(c in 200..299) { "Nuvio answered HTTP $c" }
        return JSONArray(t) to tok
    }

    private val clientId: String get() = sp.getString("client", null) ?: java.util.UUID.randomUUID().toString().also { sp.edit().putString("client", it).apply() }

    /** The account's whole Library as the server keeps it, and the token that read it. Never an empty or half-read list for a
     *  failure: the sync would take every title missing from it for a removed one. */
    private fun rawLibrary(profile: Int): Pair<List<JSONObject>, String> {
        var tok = access() ?: error("Nuvio couldn't be reached")
        return overlapped(500, { it.optString("content_type") + ":" + it.optString("content_id") }) { offset ->
            val (a, t) = rawPage(profile, offset, tok); tok = t
            (0 until a.length()).map { a.getJSONObject(it) }
        } to tok
    }

    /**
     * Adds titles to the account's Library, or takes them out: those alone, as Nuvio's own apps do. (The whole list was
     * written back for each change before: whatever another TV or phone had saved meanwhile went with it, and everything
     * after the first 2,000 titles.)
     */
    fun setSaved(add: Boolean, titles: List<HeroItem>, profile: Int = this.profile): Boolean = runCatching {
        val (rows, tok) = rawLibrary(profile)
        val there = rows.groupBy({ it.optString("content_id") }, { it.optString("content_type") })
        val now = System.currentTimeMillis()
        val change = if (add) titles.filter { it.id !in there }.mapIndexed { i, t ->
            JSONObject().put("content_id", t.id).put("content_type", if (t.type.equals("movie", true)) "movie" else "series").put("name", t.name.ifBlank { "Untitled" })
                .put("poster", t.poster.ifBlank { JSONObject.NULL }).put("poster_shape", "POSTER").put("background", t.background.ifBlank { JSONObject.NULL })
                .put("description", "").put("release_info", "").put("imdb_rating", JSONObject.NULL).put("genres", JSONArray()).put("addon_base_url", JSONObject.NULL)
                // (Each its own moment: the server lists them by it, page by page, and equal ones in any order.)
                .put("added_at", now - i)
        } else titles.flatMap { t -> there[t.id].orEmpty().map { type -> JSONObject().put("content_id", t.id).put("content_type", type) } }
        change.chunked(500).all { some ->
            val body = JSONObject().put("p_profile_id", profile).put("p_origin_client_id", clientId).put(if (add) "p_items" else "p_keys", JSONArray(some))
            val (c, _) = call(if (add) "/rest/v1/rpc/sync_push_library_items" else "/rest/v1/rpc/sync_delete_library_items", body, tok)
            if (c !in 200..299) Glog.w("Nuvio library ${if (add) "add" else "remove"}: HTTP $c")
            c in 200..299
        }
    }.getOrElse { Glog.w("Nuvio library change", it); false }

    private fun get(pathQuery: String, bearer: String): Pair<Int, String> {
        val c = URL(base + pathQuery).openConnection() as HttpURLConnection
        c.connectTimeout = 8000; c.readTimeout = 15000
        c.setRequestProperty("apikey", key)
        c.setRequestProperty("Authorization", "Bearer $bearer")
        try {
            val code = c.responseCode
            val text = runCatching { (if (code in 200..299) c.inputStream else c.errorStream)?.bufferedReader()?.use { it.readText() } }.getOrNull().orEmpty()
            return code to text
        } finally { c.disconnect() }
    }

    /** The account id inside the access token (its "sub"). */
    private fun userId(tok: String): String = runCatching {
        val part = tok.split(".")[1]
        JSONObject(String(android.util.Base64.decode(part, android.util.Base64.URL_SAFE or android.util.Base64.NO_PADDING or android.util.Base64.NO_WRAP))).optString("sub")
    }.getOrDefault("")

    /**
     * Blocking. The add-ons ([kind] "addons") or plugins ("plugins") of a profile as the account keeps them, in its order, on and
     * off ones alike; the main profile's for one that uses those. An error when they couldn't be read: never a shorter list.
     */
    fun rows(kind: String, profile: Int): List<JSONObject> {
        var tok = access() ?: error("Nuvio couldn't be reached")
        val uid = userId(tok).ifBlank { error("Nuvio couldn't be reached") }
        val q = "/rest/v1/$kind?user_id=eq.$uid&profile_id=eq.${if (usesMain(kind, profile)) 1 else profile}&select=*&order=sort_order.asc"
        var (c, t) = get(q, tok)
        if (c == 401) { tok = access(force = true) ?: error("Nuvio couldn't be reached"); val r = get(q, tok); c = r.first; t = r.second }
        check(c in 200..299) { "Nuvio answered HTTP $c" }
        val a = JSONArray(t)
        return (0 until a.length()).map { a.getJSONObject(it) }
    }

    /**
     * Blocking. Puts [new] add-ons or plugins ([kind]) after the ones a profile has. Those rows alone are sent: the call Nuvio's
     * own apps make replaces the whole list, and is only used (with everything that is there) where a server takes no row alone.
     */
    fun addRows(kind: String, profile: Int, new: List<JSONObject>) {
        if (new.isEmpty()) return
        val there = rows(kind, profile)
        val tok = access() ?: error("Nuvio couldn't be reached")
        fun row(o: JSONObject, at: Int) = JSONObject().put("url", o.getString("url")).put("name", o.opt("name") ?: JSONObject.NULL).put("enabled", o.optBoolean("enabled", true)).put("sort_order", at)
            .apply { if (kind == "plugins") put("repo_type", o.opt("repo_type") ?: JSONObject.NULL) }
        val end = (there.maxOfOrNull { it.optInt("sort_order") } ?: -1) + 1
        val uid = userId(tok)
        var (c, _) = call("/rest/v1/$kind", JSONArray(new.mapIndexed { i, o -> row(o, end + i).put("user_id", uid).put("profile_id", profile) }), tok)
        if (c in setOf(401, 403, 404, 405)) {
            Glog.w("Nuvio $kind: HTTP $c to new rows; sent as a whole list")
            c = call("/rest/v1/rpc/sync_push_$kind", JSONObject().put("p_profile_id", profile).put("p_origin_client_id", clientId)
                .put("p_$kind", JSONArray(there.map { row(it, it.optInt("sort_order")) } + new.mapIndexed { i, o -> row(o, end + i) })), tok).first
        }
        check(c in 200..299) { "Nuvio answered HTTP $c" }
    }

    /**
     * The add-ons installed on the account's profile (in the account's order, only the ones turned on): the same
     * list Nuvio Legacy and the Nuvio web app read. Null when it couldn't be read (signed out, offline).
     */
    fun addons(profile: Int = this.profile): List<String>? = runCatching {
        rows("addons", profile).filter { !it.has("enabled") || it.opt("enabled").toString() != "false" }
            .map { it.optString("url").trim() }
            .filter { it.startsWith("http") || it.startsWith("stremio") }
    }.getOrElse { if (connected) Glog.w("Nuvio add-ons", it); lastError = it.why.orEmpty(); null }

    data class Progress(val key: String, val imdb: String, val season: Int, val episode: Int, val percent: Int, val at: Long)

    /** What you're watching on the account (Nuvio Legacy, the official app and forks push it). Null on failure. */
    fun progress(profile: Int = this.profile): List<Progress>? = runCatching {
        var tok = access() ?: return null
        val body = JSONObject().put("p_profile_id", profile)
        var (c, t) = call("/rest/v1/rpc/sync_pull_watch_progress", body, tok)
        if (c == 401) { tok = access(force = true) ?: return null; val r = call("/rest/v1/rpc/sync_pull_watch_progress", body, tok); c = r.first; t = r.second }
        check(c in 200..299) { "Nuvio answered HTTP $c" }
        val a = JSONArray(t)
        (0 until a.length()).mapNotNull { i ->
            val o = a.optJSONObject(i) ?: return@mapNotNull null
            val raw = o.optString("content_id")
            val imdb = raw.substringBefore(':')
            if (!imdb.startsWith("tt")) return@mapNotNull null
            fun num(k: String) = o.opt(k).let { (it as? Number)?.toDouble() ?: it?.toString()?.toDoubleOrNull() }
            val pos = num("position_ms") ?: num("position") ?: return@mapNotNull null
            val dur = num("duration_ms") ?: num("duration") ?: return@mapNotNull null
            if (dur <= 1) return@mapNotNull null
            var season = o.optInt("season"); var ep = o.optInt("episode")
            if (ep <= 0) raw.split(':').let { p -> season = p.getOrNull(1)?.toIntOrNull() ?: 0; ep = p.getOrNull(2)?.toIntOrNull() ?: 0 }
            if (ep <= 0) { season = 0; ep = 0 }
            val at = listOf("updated_at", "last_watched", "last_watched_at").firstNotNullOfOrNull { k ->
                o.opt(k)?.let { v -> (v as? Number)?.toLong() ?: runCatching { java.time.OffsetDateTime.parse(v.toString()).toInstant().toEpochMilli() }.getOrNull() }
            } ?: 0L
            Progress(if (ep > 0) "${imdb}_s${season}e$ep" else imdb, imdb, season, ep, (100 * pos / dur).toInt().coerceIn(0, 100), at)
        }
    }.getOrElse { Glog.w("Nuvio progress", it); null }

    /** An episode marked watched on the account (finished in Nuvio, or marked by hand). */
    data class Watched(val imdb: String, val season: Int, val episode: Int, val at: Long)

    /**
     * The account's watched episodes (newest first), where Nuvio's own "Next up" comes from: a finished
     * episode leaves the watch progress, so the next one has to be worked out from these. Null on failure.
     */
    fun watchedEpisodes(profile: Int = this.profile, maxPages: Int = 4): List<Watched>? = runCatching {
        var tok = access() ?: return null
        val out = mutableListOf<Watched>()
        var page = 1
        while (page <= maxPages) {
            val body = JSONObject().put("p_profile_id", profile).put("p_page", page).put("p_page_size", 900)
            var (c, t) = call("/rest/v1/rpc/sync_pull_watched_items", body, tok)
            if (c == 401) { tok = access(force = true) ?: return null; val r = call("/rest/v1/rpc/sync_pull_watched_items", body, tok); c = r.first; t = r.second }
            check(c in 200..299) { "Nuvio answered HTTP $c" }
            val a = JSONArray(t)
            for (i in 0 until a.length()) {
                val o = a.optJSONObject(i) ?: continue
                val imdb = o.optString("content_id").substringBefore(':')
                if (!imdb.startsWith("tt")) continue
                val season = o.optInt("season", 0); val ep = o.optInt("episode", 0)
                if (ep <= 0 || season <= 0) continue
                val at = watchedAt(o)
                out += Watched(imdb, season, ep, at)
            }
            if (a.length() < 900) break
            page++
        }
        out.sortedByDescending { it.at }
    }.getOrElse { Glog.w("Nuvio watched", it); null }

    /** When, as a number or written out: servers give either. */
    private fun watchedAt(o: JSONObject): Long = o.opt("watched_at").let { v -> (v as? Number)?.toLong() ?: runCatching { java.time.OffsetDateTime.parse(v.toString()).toInstant().toEpochMilli() }.getOrNull() } ?: 0L

    private fun watchedCall(what: String, body: JSONObject): JSONArray {
        var tok = access() ?: error("signed out")
        var (c, t) = call("/rest/v1/rpc/sync_${what}_watched_items", body, tok)
        if (c == 401) { tok = access(force = true) ?: error("signed out"); val r = call("/rest/v1/rpc/sync_${what}_watched_items", body, tok); c = r.first; t = r.second }
        check(c in 200..299) { "Nuvio answered HTTP $c" }
        return runCatching { JSONArray(t) }.getOrDefault(JSONArray())
    }

    /** What the account has of [id] among its watched ones: season and episode (null: the title itself) and when. */
    private fun watchedOf(id: String): List<Triple<Int?, Int?, Long>> {
        val out = ArrayList<Triple<Int?, Int?, Long>>()
        for (page in 1..60) {
            val a = watchedCall("pull", JSONObject().put("p_profile_id", profile).put("p_page", page).put("p_page_size", 900))
            for (i in 0 until a.length()) { val o = a.optJSONObject(i) ?: continue
                if (o.optString("content_id") == id) out += Triple(if (o.isNull("season")) null else o.optInt("season"), if (o.isNull("episode")) null else o.optInt("episode"), watchedAt(o)) }
            if (a.length() < 900) break
        }
        return out
    }

    /**
     * Marks a title as watched, as Nuvio's own apps do: a record of the title itself, and one for each of a series' [episodes] it doesn't
     * have yet. The moment sent, to take it back by; "": it had them all. Fails with an exception.
     */
    fun markWatched(item: HeroItem, episodes: List<Pair<Int, Int>>, at: Long): String {
        val had = watchedOf(item.id).map { it.first to it.second }.toSet()
        val new = (listOf<Pair<Int?, Int?>>(null to null) + episodes).filter { it !in had }
        if (new.isEmpty()) return ""
        new.map { (s, e) -> JSONObject().put("content_id", item.id).put("content_type", if (item.type.equals("movie", true)) "movie" else "series").put("title", item.name.ifBlank { "Untitled" })
            .put("season", s ?: JSONObject.NULL).put("episode", e ?: JSONObject.NULL).put("watched_at", at) }.chunked(500).forEach { some ->
            watchedCall("push", JSONObject().put("p_profile_id", profile).put("p_origin_client_id", clientId).put("p_items", JSONArray(some))) }
        return at.toString()
    }

    /** Takes back the records sent at [time] (see [markWatched]): those alone. */
    fun unmarkWatched(item: HeroItem, time: String) {
        watchedOf(item.id).filter { it.third == time.toLong() }.map { (s, e, _) -> JSONObject().put("content_id", item.id).apply { s?.let { put("season", it) }; e?.let { put("episode", it) } } }.chunked(500).forEach { some ->
            watchedCall("delete", JSONObject().put("p_profile_id", profile).put("p_origin_client_id", clientId).put("p_keys", JSONArray(some))) }
    }

    /** Takes a title out of the account's Continue Watching. */
    fun deleteProgress(key: String, profile: Int = this.profile): Boolean = runCatching {
        val tok = access() ?: return false
        call("/rest/v1/rpc/sync_delete_watch_progress", JSONObject().put("p_profile_id", profile).put("p_keys", JSONArray().put(key)), tok).first in 200..299
    }.getOrDefault(false)

    data class Saved(val id: String, val type: String, val name: String, val poster: String, val background: String,
                     val description: String, val year: String, val at: Long)

    /** The account's Library, newest first. */
    fun library(profile: Int = this.profile): List<Saved> = rawLibrary(profile).first.map { o ->
        fun str(k: String) = o.optString(k).takeIf { it.isNotBlank() && it != "null" }.orEmpty()
        val at = runCatching { java.time.OffsetDateTime.parse(str("added_at")).toInstant().toEpochMilli() }.getOrDefault(0L)
        Saved(str("content_id"), str("content_type").ifBlank { "movie" }, str("name"), str("poster"), str("background"),
            str("description"), Regex("(19|20)\\d{2}").find(str("release_info"))?.value.orEmpty(), at)
    }.sortedByDescending { it.at }
}
