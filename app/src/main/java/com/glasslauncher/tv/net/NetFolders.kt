package com.glasslauncher.tv.net

import com.glasslauncher.tv.data.why
import com.glasslauncher.tv.GlassApp
import com.glasslauncher.tv.data.Glog
import com.glasslauncher.tv.data.Photos
import com.glasslauncher.tv.data.Settings
import com.glasslauncher.tv.saver.AerialSource
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

/**
 * Pictures and videos from a folder on another machine of the home network (asked for on r/homeassistant: a NAS, a
 * PC, the home server), instead of copies on the TV. Two kinds:
 *
 * - **WebDAV** ("webdav"): an http(s) address of a folder, with a name and password when it asks for them. Every NAS
 *   has it (Synology, QNAP, TrueNAS, Nextcloud, a plain nginx / Apache folder with DAV on). Listed with PROPFIND.
 * - **Home Assistant's media** ("ha"): a folder of its *Media* library (media-source://media_source/local/…), through
 *   the link Glassio already has. Listed and resolved over its WebSocket (media_source/browse_media, resolve_media).
 *
 * The videos join *My videos*, the pictures are the Photos source *Network folders* ("net"). Sub-folders are read
 * three deep, 400 files a folder at most; a list is kept ten minutes.
 *
 * [Settings.netFolders] holds them, one a line: kind, address, name, password, tab-separated. They are this TV's
 * (never synced), a secret in backups, and never logged: a log line says the kind and a count only.
 */
object NetFolders {
    /** A stand-in host for a file of Home Assistant's media: its real, signed address is asked for as it is about to play. */
    const val HA_HOST = "ha-media.glassio.invalid"
    private const val HA_ROOT = "media-source://media_source/local"

    class Folder(val kind: String, val url: String, val user: String, val pass: String) {
        fun line() = listOf(kind, url, user, pass).joinToString("\t") { it.replace('\t', ' ').replace('\n', ' ') }
        /** What Settings shows: never the name or password. */
        val label: String get() = if (kind == "ha") "Home Assistant · " + url.ifBlank { "Media" } else runCatching { java.net.URI(url).let { it.host.orEmpty() + it.path.orEmpty() } }.getOrDefault(url)
    }
    class Entry(val name: String, val url: String, val video: Boolean)

    fun parse(lines: List<String>): List<Folder> = lines.mapNotNull { l ->
        val p = l.split('\t'); if (p.size < 2 || p[0] !in setOf("webdav", "ha")) null else Folder(p[0], p[1].trim(), p.getOrElse(2) { "" }, p.getOrElse(3) { "" }) }
    // (Parsed once a change: [owns] runs for every piece of a video the player opens.)
    @Volatile private var parsed: Pair<List<String>, List<Folder>>? = null
    fun folders(st: Settings): List<Folder> { val l = st.netFolders; parsed?.let { if (it.first == l) return it.second }; return parse(l).also { parsed = l to it } }
    /** An address in one form whatever way it was typed or sent (spaces, non-Latin letters, escapes): OkHttp's. */
    private fun norm(u: String) = u.trim().toHttpUrlOrNull()
    /** The WebDAV folder [url] is in: same scheme, host and port, its path under the folder's; the deepest one when folders are inside each other. */
    private fun folderOf(st: Settings, url: String): Folder? {
        val u = norm(url) ?: return null
        return folders(st).filter { it.kind == "webdav" }.mapNotNull { f -> norm(f.url)?.let { f to it } }
            // (Compared by their decoded parts: servers escape "&", "'", "+" … where the typed address doesn't, and in either case of hex.)
            .filter { (_, r) -> r.scheme == u.scheme && r.host == u.host && r.port == u.port &&
                r.pathSegments.dropLastWhile { it.isEmpty() }.let { rs -> u.pathSegments.size > rs.size && u.pathSegments.take(rs.size) == rs } }
            .maxByOrNull { it.second.pathSegments.size }?.first
    }
    /** For the log and reports: a network folder's address never goes there. */
    fun logName(st: Settings, url: String): String = if (owns(st, url)) "a network folder's file" else url
    /** The same where no settings are at hand: by the folders last read (none read: nothing of theirs can be playing). */
    fun hide(url: String?): String = when {
        url == null -> "none"
        "//$HA_HOST/" in url -> "a network folder's file"
        parsed?.second.orEmpty().any { it.kind == "webdav" && norm(it.url)?.let { r -> norm(url)?.let { u -> u.host == r.host && u.port == r.port } } == true } -> "a network folder's file"
        else -> url
    }

    private val VIDEO = setOf("mp4", "m4v", "mov", "mkv", "webm", "ts", "m3u8", "mpd", "avi")
    private val IMAGE = setOf("jpg", "jpeg", "png", "webp")
    private fun ext(name: String) = name.substringBefore('?').substringAfterLast('.', "").lowercase()

    private val http by lazy { Net.ok.newBuilder().connectTimeout(8, TimeUnit.SECONDS).readTimeout(20, TimeUnit.SECONDS).build() }
    private val kept = ConcurrentHashMap<String, Pair<Long, List<Entry>>>()
    /** Bumped when the folders change or one is read again: what shows their files asks anew. */
    val rev = java.util.concurrent.atomic.AtomicInteger()
    fun forget() { kept.clear(); resolved.clear(); landed.clear(); rev.incrementAndGet() }

    /** Blocking. A folder's pictures and videos (sub-folders too). Throws with words for the person when it can't be read. */
    fun entries(app: GlassApp, f: Folder): List<Entry> {
        kept[f.line()]?.let { if (android.os.SystemClock.elapsedRealtime() - it.first < 600_000) return it.second }
        val out = ArrayList<Entry>()
        // (Only words of Glassio's own reach the screen and the log: the network's own errors carry the folder's address.)
        try { if (f.kind == "ha") ha(app, f, out) else dav(f, out) }
        catch (e: IllegalStateException) { throw e }
        catch (e: java.net.URISyntaxException) { error("That address isn't valid") }
        catch (e: org.xmlpull.v1.XmlPullParserException) { error("That address isn't a WebDAV folder") }
        catch (e: java.net.UnknownHostException) { error("No machine answers to that name on the network") }
        catch (e: java.io.IOException) { error("The folder can't be reached (${e.javaClass.simpleName})") }
        Glog.i("Network folder (${f.kind}): ${out.count { !it.video }} pictures, ${out.count { it.video }} videos")
        kept[f.line()] = android.os.SystemClock.elapsedRealtime() to out
        return out
    }

    // ---- WebDAV ----
    private fun basic(f: Folder): String? = if (f.user.isBlank() && f.pass.isBlank()) null else okhttp3.Credentials.basic(f.user, f.pass, Charsets.UTF_8)
    private const val PROPFIND = """<?xml version="1.0" encoding="utf-8"?><d:propfind xmlns:d="DAV:"><d:prop><d:resourcetype/><d:displayname/></d:prop></d:propfind>"""

    private fun dav(f: Folder, out: MutableList<Entry>) {
        check(f.url.startsWith("http")) { "The folder's address must start with http" }
        val typed = norm(f.url) ?: error("That address isn't valid")
        val root = java.net.URI(typed.toString().let { if (it.endsWith("/")) it else "$it/" })
        var asked = 0
        fun walk(dir: java.net.URI, depth: Int) {
            if (out.size >= 400 || asked >= 40) return
            asked++
            val rb = Request.Builder().url(dir.toString()).method("PROPFIND", PROPFIND.toRequestBody("application/xml; charset=utf-8".toMediaType())).header("Depth", "1")
            basic(f)?.let { rb.header("Authorization", it) }
            val body = http.newCall(rb.build()).execute().use { r ->
                when (r.code) {
                    401, 403 -> error("The folder refused the name or password")
                    404 -> error("No such folder at that address")
                    405, 501 -> error("That address isn't a WebDAV folder")
                }
                check(r.isSuccessful) { "The folder can't be reached (HTTP ${r.code})" }
                r.body?.string().orEmpty()
            }
            val dirs = ArrayList<java.net.URI>()
            val x = android.util.Xml.newPullParser(); x.setFeature(org.xmlpull.v1.XmlPullParser.FEATURE_PROCESS_NAMESPACES, true); x.setInput(java.io.StringReader(body))
            var href = ""; var isDir = false; var inHref = false
            while (true) {
                when (x.next()) {
                    org.xmlpull.v1.XmlPullParser.END_DOCUMENT -> break
                    org.xmlpull.v1.XmlPullParser.START_TAG -> when (x.name) { "response" -> { href = ""; isDir = false }; "href" -> inHref = true; "collection" -> isDir = true }
                    org.xmlpull.v1.XmlPullParser.TEXT -> if (inHref) href += x.text
                    org.xmlpull.v1.XmlPullParser.END_TAG -> when (x.name) {
                        "href" -> inHref = false
                        "response" -> runCatching {
                            val u = dir.resolve(java.net.URI(href.trim()))
                            // (Only what is under the folder asked for, on its own host: an answer can't send the TV elsewhere.)
                            if (u.host != root.host || u.scheme != root.scheme || u.port != root.port || !u.path.orEmpty().startsWith(root.path.orEmpty())) return@runCatching
                            if (u.path.orEmpty().trimEnd('/') == dir.path.orEmpty().trimEnd('/')) return@runCatching
                            val name = java.net.URLDecoder.decode(u.rawPath.trimEnd('/').substringAfterLast('/').replace("+", "%2B"), "UTF-8")
                            if (name.startsWith(".") || name.startsWith("@")) return@runCatching
                            if (isDir) dirs += u
                            else ext(name).let { e -> if (out.size < 400 && (e in VIDEO || e in IMAGE)) out += Entry(name.substringBeforeLast('.'), u.toString(), e in VIDEO) }
                        }
                    }
                }
            }
            if (depth < 3) dirs.sortedBy { it.path }.forEach { walk(it, depth + 1) }
        }
        walk(root, 1)
    }

    // ---- Home Assistant's media ----
    private fun haLink(app: GlassApp): Pair<String, String> {
        val st = app.settings
        check(st.haUrl.startsWith("http") && st.haToken.isNotBlank()) { HaHome.NOT_SET }
        return st.haUrl.trimEnd('/') to st.haToken
    }
    private fun haId(f: Folder) = if (f.url.startsWith("media-source://")) f.url else (HA_ROOT + "/" + f.url.trim().trim('/')).trimEnd('/')
    private fun ha(app: GlassApp, f: Folder, out: MutableList<Entry>) {
        val (base, token) = haLink(app)
        var asked = 0
        fun walk(id: String, depth: Int) {
            if (out.size >= 400 || asked >= 40) return
            asked++
            val a = HaDash.calls(base, token, listOf(JSONObject().put("type", "media_source/browse_media").put("media_content_id", id))).firstOrNull()
                ?: error("Home Assistant didn't answer")
            check(a.optBoolean("success")) { if (depth == 1) "Home Assistant has no such media folder" else "skipped" }
            val kids = a.optJSONObject("result")?.optJSONArray("children") ?: return
            val dirs = ArrayList<String>()
            for (i in 0 until kids.length()) {
                val k = kids.optJSONObject(i) ?: continue
                val cid = k.optString("media_content_id"); val type = k.optString("media_content_type"); val title = k.optString("title")
                if (cid.isBlank()) continue
                if (k.optBoolean("can_expand") && !k.optBoolean("can_play")) dirs += cid
                else if (out.size < 400 && (type.startsWith("video/") || type.startsWith("image/") || ext(title) in VIDEO || ext(title) in IMAGE)) {
                    val video = type.startsWith("video/") || ext(title) in VIDEO
                    // (The file's own ending kept at the end: the player picks its reader by it.)
                    out += Entry(title.substringBeforeLast('.'), "http://$HA_HOST/" + java.net.URLEncoder.encode(cid, "UTF-8") + "/x." + ext(title).ifBlank { if (video) "mp4" else "jpg" }, video)
                }
            }
            if (depth < 3) dirs.forEach { runCatching { walk(it, depth + 1) } }
        }
        walk(haId(f), 1)
    }
    private val resolved = ConcurrentHashMap<String, Pair<Long, String>>()
    /** Blocking. The address to really ask: a Home Assistant media file's signed one (kept an hour), anything else as it is. */
    fun resolve(app: GlassApp, url: String): String {
        val u = runCatching { java.net.URI(url) }.getOrNull() ?: return url
        if (u.host != HA_HOST) return url
        resolved[url]?.let { if (android.os.SystemClock.elapsedRealtime() - it.first < 3_600_000) return it.second }
        val cid = java.net.URLDecoder.decode(u.rawPath.trim('/').substringBefore('/'), "UTF-8")
        val (base, token) = haLink(app)
        val a = HaDash.calls(base, token, listOf(JSONObject().put("type", "media_source/resolve_media").put("media_content_id", cid).put("expires", 6 * 3600))).firstOrNull()
        val path = a?.takeIf { it.optBoolean("success") }?.optJSONObject("result")?.optString("url").orEmpty()
        if (path.isBlank()) throw java.io.IOException("Home Assistant gave no address for that file")
        return (if (path.startsWith("http")) path else base + path).also { resolved[url] = android.os.SystemClock.elapsedRealtime() to it }
    }
    /** What to send with a request for [url]: the name and password of the WebDAV folder it is in. */
    fun headers(st: Settings, url: String): Map<String, String> {
        if (!url.startsWith("http")) return emptyMap()
        val f = folderOf(st, url) ?: return emptyMap()
        return basic(f)?.let { mapOf("Authorization" to it) } ?: emptyMap()
    }
    /** Is this address one of a network folder's files (cheap: asked for every piece of a video)? */
    fun owns(st: Settings, url: String): Boolean = st.netFolders.isNotEmpty() && (("//$HA_HOST/" in url) || folderOf(st, url) != null)

    private val landed = ConcurrentHashMap<String, Pair<Long, Pair<String, Map<String, String>>>>()
    /**
     * Blocking. Where the player really asks for a network folder's video, and with what. Home Assistant's: its signed
     * address. WebDAV's: where the NAS sends it (asked once an hour through OkHttp, which drops the password when a
     * redirect leaves the host), with the password only when that is still the folder's own host. The player's own http
     * source keeps every header across redirects, so it is never given a password for an address that redirects away.
     */
    fun forPlay(app: GlassApp, url: String): Pair<String, Map<String, String>> {
        if ("//$HA_HOST/" in url) return resolve(app, url) to emptyMap()
        val h = headers(app.settings, url)
        if (h.isEmpty()) return url to emptyMap()
        landed[url]?.let { if (android.os.SystemClock.elapsedRealtime() - it.first < 3_600_000) return it.second }
        val start = norm(url) ?: return url to emptyMap()
        // (HEAD first; a server that refuses it, with the first byte. OkHttp follows the redirects and drops the password when
        // one leaves the host. The password goes on only for an answer that is the file, from the folder's own origin: on a
        // failure the player gets none, so a GET it is redirected on can never carry it away.)
        fun probe(head: Boolean) = runCatching {
            val rb = Request.Builder().url(start).header("Authorization", h.getValue("Authorization"))
            if (head) rb.head() else rb.header("Range", "bytes=0-0")
            http.newCall(rb.build()).execute().use { it.code to it.request.url }
        }.getOrNull()
        val got = probe(true)?.takeIf { it.first !in setOf(405, 501) } ?: probe(false) ?: return url to emptyMap()
        val end = got.second
        val same = end.host == start.host && end.port == start.port && end.scheme == start.scheme
        val out = end.toString() to (if (same && got.first in 200..299) h else emptyMap())
        landed[url] = android.os.SystemClock.elapsedRealtime() to out
        return out
    }

    /** Blocking. Every folder's videos, for *My videos*. A folder that can't be read is passed over (logged once a reading). */
    fun videos(app: GlassApp): List<AerialSource.Video> = folders(app.settings).flatMap { f ->
        runCatching { entries(app, f) }.onFailure { Glog.w("Network folder (${f.kind}): ${if (it is IllegalStateException) it.message else it.javaClass.simpleName}") }.getOrDefault(emptyList())
            .filter { it.video }.map { AerialSource.Video(it.url, it.name, "mine", mapOf("1080-H264" to it.url), "") } }
    /** Blocking. Every folder's pictures, for the Photos source *Network folders*. Throws when there are none, saying why. */
    fun photos(app: GlassApp): List<Photos.Photo> {
        val fs = folders(app.settings)
        check(fs.isNotEmpty()) { "No network folder yet: add one under Background & screensaver → Network folders" }
        var why: String? = null
        val l = fs.flatMap { f -> runCatching { entries(app, f) }.onFailure { why = it.why }.getOrDefault(emptyList()).filter { !it.video } }
            .map { Photos.Photo(it.url, it.name.replace('_', ' ').replace('-', ' '), "") }
        if (l.isEmpty()) error(why ?: "No pictures in the network folders")
        return l
    }
}
