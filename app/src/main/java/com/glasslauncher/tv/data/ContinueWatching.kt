package com.glasslauncher.tv.data

import android.content.Context
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale
import kotlin.concurrent.thread

/** One title being watched. season/episode are 0 for movies. */
data class CwEntry(val imdb: String, val season: Int, val episode: Int, val percent: Int, val at: Long, val app: String) {
    val type: String get() = if (season > 0 || episode > 0) "series" else "movie"
    val key: String get() = "$type:$imdb"
}

/**
 * Continue Watching for Nuvio Legacy.
 *
 * Google TV only lets privileged apps read other apps' Watch Next rows, so instead this reads what Nuvio
 * Legacy writes to its own log while you watch ("[atividade] inicio tt… T1E3 42%", "[visto] ponto gravado
 * … (63%)", "[player] saida"). The log is read through the TV's local adb shell (LocalShell), so Android's
 * "Allow access to all device logs?" prompt never appears; only the one-time "Allow USB debugging" does.
 * The list is kept on the TV, newest first; titles past 92% count as finished and leave the list.
 */
class ContinueWatching(
    private val ctx: Context,
    private val settings: Settings,
    private val http: Http,
    private val scope: CoroutineScope,
) {
    private val sp = Profiles.prefs(ctx, "glass_cw")
    val entries = MutableStateFlow(load())
    val items = MutableStateFlow<List<HeroItem>>(emptyList())
    /** Key of the title you were watching last; bumped when you leave the player (carousel jumps to it). */
    val lastWatched = MutableStateFlow<String?>(null)
    val jumpRev = MutableStateFlow(0)

    private var current: Triple<String, Int, Int>? = null
    @Volatile private var started = false

    @Volatile private var access = sp.getBoolean("access", false)
    val trakt = Trakt(ctx)
    val stremio = Stremio(ctx)
    val simkl = Simkl(ctx)
    /** A Jellyfin server (#27): its titles in progress, and more (catalogs, Library, search) through the app. */
    val jellyfin = Jellyfin(ctx)
    /** The Nuvio account (kept by the Library); set once it exists. */
    @Volatile var nuvio: NuvioAccount? = null
    private val syncedAt = java.util.concurrent.ConcurrentHashMap<String, Long>()
    /** Last result per account for Settings ("12 titles", or the error). */
    val status = MutableStateFlow<Map<String, String>>(emptyMap())
    @Volatile private var traktAt = 0L
    @Volatile private var woke = false
    /** Last Trakt sync result for Settings ("12 titles", or the error). */
    val traktStatus = MutableStateFlow("")
    /** Released to wake the poll loop early (Glass came back to the front). */
    private val wake = java.util.concurrent.Semaphore(0)

    /** True once the local adb shell has answered (USB debugging allowed for Glassio). */
    fun hasLogAccess(): Boolean = access

    fun start() {
        if (started) return
        started = true
        scope.launch(Dispatchers.IO) { rebuildItems() }
        Bg.io("glass-cw-log") {
            while (true) {
                if (settings.cwLegacy && settings.continueWanted) poll()
                // Trakt: every 3 minutes, or right away (at most every 45 s) when Glass comes back to the front.
                val now = System.currentTimeMillis()
                if (settings.cwTrakt && settings.continueWanted && trakt.connected &&
                    now - traktAt > (if (woke) 45_000L else 180_000L)) { traktAt = now; syncTrakt() }
                // The other accounts, the same way. Each one's list replaces its own titles here, so a title
                // removed (or finished) in that app leaves Glassio too.
                fun due(k: String) = now - (syncedAt[k] ?: 0L) > (if (woke) 45_000L else 180_000L)
                if (settings.continueWanted) {
                    if (settings.cwStremio && stremio.connected && due("Stremio")) { syncedAt["Stremio"] = now; syncStremio() }
                    // Simkl counts every request against a daily limit: every 10 minutes (2 when back on the home screen).
                    if (settings.cwSimkl && simkl.connected && !simkl.limited && now - (syncedAt["Simkl"] ?: 0L) > (if (woke) 120_000L else 600_000L)) { syncedAt["Simkl"] = now; syncSimkl() }
                    if (settings.cwJellyfin && jellyfin.connected && due("Jellyfin")) { syncedAt["Jellyfin"] = now; syncJellyfin() }
                    // Not signed in, or its switch off: that account's titles leave (nothing would replace them any more).
                    for ((name, on) in listOf("Trakt" to (settings.cwTrakt && trakt.connected), "Stremio" to (settings.cwStremio && stremio.connected), "Simkl" to (settings.cwSimkl && simkl.connected), "Jellyfin" to (settings.cwJellyfin && jellyfin.connected)))
                        if (!on && entries.value.any { it.app == name }) mirror(name, emptyList())
                    if (!stremio.connected) stremioSeen.value = emptyMap()
                    val n = nuvio
                    if (settings.cwNuvioAccount && n?.connected == true && due("Nuvio")) { syncedAt["Nuvio"] = now; syncNuvio(n) }
                }
                if (settings.continueWanted && settings.cwNextUp) runCatching { val before = nextUp.value; updateNextUp(woke); if (nextUp.value != before) rebuildItems() }
                    .onFailure { Glog.w("Next up", it) }
                woke = false
                // Every 20 s, or right away when Glass comes back to the front (pollNow).
                runCatching { wake.tryAcquire(20, java.util.concurrent.TimeUnit.SECONDS) }
                wake.drainPermits()
            }
        }
    }

    /** Called when the home screen resumes, so leaving Nuvio shows up immediately. */
    fun pollNow() { woke = true; wake.release() }

    /** Trakt sign-in in progress: the line to show ("Go to … and enter CODE"), null when idle. */
    val traktCode = MutableStateFlow<String?>(null)
    @Volatile var traktUrl: String = "https://trakt.tv/activate"
    @Volatile private var signIn: kotlinx.coroutines.Job? = null

    /** Starts the device sign-in; it keeps going when you leave Settings. [say] shows a short message. */
    fun connectTrakt(say: (String) -> Unit) {
        if (signIn?.isActive == true) return
        signIn = scope.launch(Dispatchers.IO) {
            val dc = runCatching { trakt.deviceCode() }.getOrElse { say("Trakt: ${it.why}"); return@launch }
            traktUrl = dc.url
            traktCode.value = dc.userCode
            val ok = trakt.waitForApproval(dc) { signIn?.isCancelled == true }
            traktCode.value = null
            say(if (ok) trakt.user.takeIf { it.isNotBlank() }?.let { I18n.say("Trakt connected as {n}", it) } ?: "Trakt connected" else I18n.say("Trakt: {n}. Try again", I18n.tr(trakt.lastError)))
            if (ok) { settings.cwTrakt = true; syncTraktNow() }
        }
    }

    /** Forces a Trakt sync on the next round (after signing in). */
    fun syncTraktNow() { traktAt = 0L; pollNow() }

    private fun traktIds(): JSONObject = runCatching { JSONObject(sp.getString("traktIds", null) ?: "{}") }.getOrDefault(JSONObject())

    /**
     * What you paused on Trakt joins the list. A title Nuvio Legacy saw more recently keeps Legacy's
     * progress; Trakt titles that are no longer paused there (finished or removed) leave the list.
     */
    private fun syncTrakt() {
        val paused = runCatching { trakt.playback() }.getOrElse { Glog.w("Trakt sync", it); traktStatus.value = "Sync failed: ${it.message}"; return }
        synchronized(this) {
            val ids = JSONObject()
            val list = entries.value.filterNot { it.app == "Trakt" }.toMutableList()
            for (p in paused) {
                val e = CwEntry(p.imdb, p.season, p.episode, p.percent, p.at, "Trakt")
                if (p.percent >= 92) { recordFinished(e); continue }
                val other = list.firstOrNull { it.imdb == p.imdb }
                if (other == null && list.size < 30 && ours("trakt", e)) { scope.launch(Dispatchers.IO) { trakt.removePlayback(p.id) }; continue }
                if (other != null && !replaces(other, e, "Trakt")) continue
                list.removeAll { it.imdb == p.imdb }
                list.add(e)
                ids.put(e.key, p.id)
            }
            val trimmed = list.sortedByDescending { it.at }.take(30)
            entries.value = trimmed
            save(trimmed)
            sp.edit().putString("traktIds", ids.toString()).apply()
        }
        traktStatus.value = "${paused.size} paused on Trakt"
        rebuildItems()
    }

    /**
     * A place the accounts' sync itself put on Trakt or Simkl for a title watched in another app (its marks, [sentMarks]), which
     * that app has let go of since (finished or removed there): it is only Glassio's own copy, which came back as "paused at 77%"
     * after the film was finished in Nuvio Legacy. It leaves the account and never shows. Not while the list is full: a title
     * may only have been pushed out of it.
     */
    private fun ours(acc: String, e: CwEntry): Boolean {
        val sent = Profiles.prefs(ctx, "glass_sync")
        val marks = sentMarks(acc, e.imdb, e.season, e.episode, e.percent).filter { sent.getBoolean(it, false) }
        if (marks.isEmpty()) return false
        sent.edit().apply { marks.forEach { remove(it) } }.apply()
        Glog.i("Continue Watching: a place the sync put on $acc was let go of where it was watched, taken off there")
        return true
    }

    /** The same for an account that isn't one of Continue Watching's sources (so never read above): called by the accounts' sync. Blocking. */
    fun letGoOurs() {
        // (Without the accounts' own entries: one left here from when its switch was on is no sign of it being watched.)
        if (entries.value.size >= 30) return
        val here = entries.value.filter { it.app != "Trakt" && it.app != "Simkl" }
        val marks = Profiles.prefs(ctx, "glass_sync").all.keys
        if (trakt.connected && !settings.cwTrakt && marks.any { it.startsWith("cw|trakt|") }) runCatching { trakt.playback() }.getOrNull()?.let { l ->
            val gone = l.filter { p -> here.none { it.imdb == p.imdb } }
            Glog.i("Sync: ${l.size} paused on Trakt, ${gone.size} of them not in progress here any more")
            gone.forEach { p -> if (ours("trakt", CwEntry(p.imdb, p.season, p.episode, p.percent, p.at, "Trakt"))) trakt.removePlayback(p.id) } }
        if (simkl.connected && !settings.cwSimkl && marks.any { it.startsWith("cw|simkl|") }) simkl.playback()?.forEach { p ->
            if (here.none { it.imdb == p.imdb } && ours("simkl", CwEntry(p.imdb, p.season, p.episode, p.percent, p.at, "Simkl"))) simkl.removePlayback(p.id) }
    }

    private class Remote(val e: CwEntry, val ref: String)

    // ---- Next up: after you finish an episode, the next one waits in Continue Watching (like Nuvio's own row).

    /** Finished episodes seen here (any source), newest per series: imdb -> "season:episode:at". */
    private fun finished(): JSONObject = runCatching { JSONObject(sp.getString("finished", null) ?: "{}") }.getOrDefault(JSONObject())

    private fun recordFinished(e: CwEntry) {
        if (e.type != "series" || e.episode <= 0) return
        synchronized(this) {
            val f = finished()
            val old = f.optString(e.imdb).split(':').getOrNull(2)?.toLongOrNull() ?: 0L
            if (e.at >= old) { f.put(e.imdb, "${e.season}:${e.episode}:${e.at}"); sp.edit().putString("finished", f.toString()).apply() }
        }
    }

    /** Next-up episodes you removed (imdb_sXeY): they don't come back. */
    private fun dismissedNext(): MutableSet<String> = sp.getStringSet("nextDismissed", emptySet())!!.toMutableSet()

    /** The next episodes, worked out from finished ones (the Nuvio account's watched list and the ones seen here). */
    val nextUp = MutableStateFlow(loadNext())
    @Volatile private var nextAt = 0L

    private fun updateNextUp(force: Boolean = false) {
        if (!settings.continueWanted) return
        val now = System.currentTimeMillis()
        if (!force && now - nextAt < 10 * 60_000L) return
        nextAt = now
        // Seeds: the newest finished episode of each series, from the last two months.
        val seeds = HashMap<String, Triple<Int, Int, Long>>()
        fun seed(imdb: String, s: Int, e: Int, at: Long) {
            val o = seeds[imdb]
            if (o == null || at > o.third || (at == o.third && (s > o.first || (s == o.first && e > o.second)))) seeds[imdb] = Triple(s, e, at)
        }
        val n = nuvio
        if (settings.cwNuvioAccount && n?.connected == true) n.watchedEpisodes()?.forEach { seed(it.imdb, it.season, it.episode, it.at) }
        val f = finished()
        f.keys().forEach { k -> f.optString(k).split(':').let { p -> if (p.size == 3) seed(k, p[0].toIntOrNull() ?: 0, p[1].toIntOrNull() ?: 0, p[2].toLongOrNull() ?: 0L) } }
        val watching = entries.value
        val dismissed = dismissedNext()
        val out = seeds.entries.asSequence()
            .filter { now - it.value.third < 60L * 24 * 3600 * 1000 }
            // A series already in progress (a later episode started) shows that one instead.
            .filter { (imdb, v) -> watching.none { it.imdb == imdb && it.type == "series" && it.at >= v.third } }
            .sortedByDescending { it.value.third }
            .take(15)
            .mapNotNull { (imdb, v) ->
                val next = nextEpisode(imdb, v.first, v.second) ?: return@mapNotNull null
                if ("${imdb}_s${next.first}e${next.second}" in dismissed) return@mapNotNull null
                CwEntry(imdb, next.first, next.second, 0, v.third, "Next up")
            }.toList()
        if (out.map { it.key } != nextUp.value.map { it.key }) Glog.i("Next up: ${out.size} (from ${seeds.size} finished series): " + out.take(5).joinToString { "${it.imdb} S${it.season}E${it.episode}" })
        nextUp.value = out
        sp.edit().putString("next", JSONArray().apply { out.forEach { put(JSONObject().put("imdb", it.imdb).put("s", it.season).put("e", it.episode).put("at", it.at)) } }.toString()).apply()
    }

    /** The episode after season [s] episode [e] that is already out (Cinemeta's list), or null. */
    private fun nextEpisode(imdb: String, s: Int, e: Int): Pair<Int, Int>? = runCatching { airedEpisodes(imdb) }.getOrNull()?.firstOrNull { (vs, ve) -> vs > s || (vs == s && ve > e) }

    /** Every episode of a series that is out, in order (Cinemeta's list). Blocking; fails when it doesn't answer. */
    fun airedEpisodes(imdb: String): List<Pair<Int, Int>> {
        val vids = http.json("https://v3-cinemeta.strem.io/meta/series/$imdb.json", 24L * 3600 * 1000).optJSONObject("meta")?.optJSONArray("videos") ?: return emptyList()
        val now = System.currentTimeMillis()
        return (0 until vids.length()).mapNotNull { i ->
            val v = vids.optJSONObject(i) ?: return@mapNotNull null
            val vs = v.optInt("season"); val ve = v.optInt("episode", v.optInt("number"))
            if (vs <= 0 || ve <= 0) return@mapNotNull null
            val rel = v.optString("released").takeIf { it.isNotBlank() && it != "null" }?.let { r -> runCatching { java.time.Instant.parse(r).toEpochMilli() }.getOrNull() }
            if (rel != null && rel > now) return@mapNotNull null
            vs to ve
        }.distinct().sortedWith(compareBy({ it.first }, { it.second }))
    }

    private fun loadNext(): List<CwEntry> = runCatching {
        val a = JSONArray(sp.getString("next", "[]"))
        (0 until a.length()).map { i -> a.getJSONObject(i).let { CwEntry(it.getString("imdb"), it.optInt("s"), it.optInt("e"), 0, it.optLong("at"), "Next up") } }
    }.getOrDefault(emptyList())

    /** When each title was last watched by Stremio's account, and the episode it is at ("S2 · E4"), by IMDb number: also one barely begun, or that another source has newer, which isn't listed from it. */
    val stremioSeen = MutableStateFlow<Map<String, Pair<Long, String>>>(emptyMap())
    /** When a title here was last watched, by its key (0: it isn't here). */
    fun at(key: String): Long = (entries.value + nextUp.value).firstOrNull { it.key == key }?.at ?: 0L

    private fun refs(app: String): JSONObject = runCatching { JSONObject(sp.getString("refs_$app", null) ?: "{}") }.getOrDefault(JSONObject())

    /** [app]'s list replaces its titles here; a title another source saw more recently keeps that one's place. */
    private fun mirror(app: String, remote: List<Remote>) {
        synchronized(this) {
            val ids = JSONObject()
            val list = entries.value.filterNot { it.app == app }.toMutableList()
            for (r in remote) {
                if (r.e.percent >= 92) { recordFinished(r.e); continue }
                if (r.e.percent < 1) continue
                val other = list.firstOrNull { it.imdb == r.e.imdb }
                if (other == null && app == "Simkl" && list.size < 40 && ours("simkl", r.e)) { r.ref.toLongOrNull()?.let { id -> scope.launch(Dispatchers.IO) { simkl.removePlayback(id) } }; continue }
                if (other != null && !replaces(other, r.e, app)) continue
                list.removeAll { it.imdb == r.e.imdb }
                list.add(r.e)
                ids.put(r.e.key, r.ref)
            }
            val trimmed = list.sortedByDescending { it.at }.take(40)
            entries.value = trimmed; save(trimmed)
            sp.edit().putString("refs_$app", ids.toString()).apply()
        }
        status.value = status.value + (app to "${remote.size} titles")
        rebuildItems()
    }

    fun syncStremio() {
        val l = stremio.watching() ?: run { status.value = status.value + ("Stremio" to "Sync failed: ${stremio.lastError}"); return }
        stremioSeen.value = l.associate { it.imdb to (it.at to if (it.episode > 0) "S${it.season} · E${it.episode}" else "") }
        mirror("Stremio", l.map { Remote(CwEntry(it.imdb, it.season, it.episode, it.percent, it.at, "Stremio"), it.raw.toString()) })
    }

    /** The Jellyfin item id a title in progress has there (to open it on its own page), by its key. */
    fun jellyfinRef(key: String): String? = refs("Jellyfin").optString(key).ifBlank { null }

    private fun syncJellyfin() {
        val l = runCatching { jellyfin.continueWatching() }.getOrElse { status.value = status.value + ("Jellyfin" to "Sync failed: ${it.why}"); return }
        // Only titles the server knows by IMDb id (the rest of Glassio reads a title by it).
        mirror("Jellyfin", l.filter { it.progress > 0f && it.key.startsWith("tt") }.map { i ->
            Remote(CwEntry(i.key, i.season, i.episode, (i.progress * 100).toInt(), i.lastPlayed.takeIf { it > 0 } ?: System.currentTimeMillis(), "Jellyfin"), i.id)
        })
        // The library's ids, ready for Play and the search ("on your Jellyfin").
        runCatching { jellyfin.byImdb() }
    }

    private fun syncSimkl() {
        val l = simkl.playback() ?: run { status.value = status.value + ("Simkl" to "Sync failed: ${simkl.lastError}"); return }
        mirror("Simkl", l.map { Remote(CwEntry(it.imdb, it.season, it.episode, it.percent, it.at, "Simkl"), it.id.toString()) })
    }

    private fun syncNuvio(n: NuvioAccount) {
        val l = n.progress() ?: run { status.value = status.value + ("Nuvio" to "Sync failed: ${n.lastError}"); return }
        mirror("Nuvio", l.map { Remote(CwEntry(it.imdb, it.season, it.episode, it.percent, it.at, "Nuvio"), it.key) })
        // Nuvio Legacy pushes its progress to the account: a title it shows in its log but that is no longer on the
        // account was removed (or finished) in Nuvio, so it leaves here too (a few minutes' grace for the push).
        val onAccount = l.map { it.imdb }.toSet()
        synchronized(this) {
            val now = System.currentTimeMillis()
            val kept = entries.value.filterNot { it.app == "Nuvio Legacy" && it.imdb !in onAccount && now - it.at > 5 * 60_000L }
            if (kept.size != entries.value.size) { entries.value = kept; save(kept) }
        }
        rebuildItems()
    }

    private val epochLine = Regex("""^(\d+)\.(\d+)\s+\d+\s+\d+\s+[A-Z]\s+nuvio\s*:\s(.*)$""")
    private val startRe get() = NuvioWatch.startRe
    private val pointRe = Regex("""\[visto] ponto gravado .*?\((\d+)%\)""")
    private val exitRe = Regex("""\[player] saida""")

    /** Reads Nuvio's log lines from the buffer; lines already handled (by time) are skipped. */
    private fun poll() {
        val out = LocalShell.run(ctx, "logcat -d -v epoch -s nuvio:I").getOrNull()
        if ((out != null) != access) { access = out != null; sp.edit().putBoolean("access", access).apply() }
        out ?: return
        for (line in out.lineSequence()) {
            val m = epochLine.find(line.trim()) ?: continue
            val at = m.groupValues[1].toLong() * 1000L + m.groupValues[2].padEnd(3, '0').take(3).toLong()
            if (at <= sp.getLong("lastAt", 0L)) continue
            sp.edit().putLong("lastAt", at).apply()
            handle(at, m.groupValues[3])
        }
    }

    private fun handle(at: Long, msg: String) {
        startRe.find(msg)?.let {
            val id = it.groupValues[1]; val s = it.groupValues[2].toInt(); val e = it.groupValues[3].toInt()
            current = Triple(id, s, e)
            upsert(CwEntry(id, s, e, it.groupValues[4].toInt(), at, "Nuvio Legacy"))
            return
        }
        pointRe.find(msg)?.let {
            val c = current ?: return
            upsert(CwEntry(c.first, c.second, c.third, it.groupValues[1].toInt(), at, "Nuvio Legacy"))
            return
        }
        if (exitRe.containsMatchIn(msg)) {
            current?.let { c ->
                val key = CwEntry(c.first, c.second, c.third, 0, at, "").key
                if (entries.value.any { it.key == key }) { lastWatched.value = key; jumpRev.value = jumpRev.value + 1 }
            }
        }
    }

    @Synchronized
    private fun upsert(e: CwEntry) {
        // One entry per title: a newer episode of the same series replaces the older one (a film by its number doesn't, see [replaces]).
        if (e.type == "movie" && entries.value.any { it.imdb == e.imdb && it.type == "series" }) return
        val list = entries.value.filterNot { it.imdb == e.imdb }.toMutableList()
        if (e.percent < 92) list.add(0, e) else recordFinished(e)
        val trimmed = list.sortedByDescending { it.at }.take(30)
        entries.value = trimmed
        save(trimmed)
        lastWatched.value = e.key
        scope.launch(Dispatchers.IO) { rebuildItems() }
    }

    fun clear() { entries.value = emptyList(); save(emptyList()); items.value = emptyList() }

    /** Removes a title here and in the app it came from (Trakt, Simkl, Stremio, the Nuvio account). */
    fun remove(key: String) {
        // A next-up episode: it stays away (until a later episode is finished).
        nextUp.value.firstOrNull { it.key == key && entries.value.none { w -> w.key == key } }?.let { n ->
            val d = dismissedNext(); d += "${n.imdb}_s${n.season}e${n.episode}"
            sp.edit().putStringSet("nextDismissed", d).apply()
            nextUp.value = nextUp.value.filterNot { it.key == key }
            scope.launch(Dispatchers.IO) { rebuildItems() }
            return
        }
        val e = entries.value.firstOrNull { it.key == key }
        if (e?.app == "Trakt") {
            val id = traktIds().optLong(key, 0L)
            if (id > 0) scope.launch(Dispatchers.IO) { trakt.removePlayback(id) }
        }
        if (e != null) scope.launch(Dispatchers.IO) {
            val ref = refs(e.app).optString(key)
            when (e.app) {
                "Simkl" -> ref.toLongOrNull()?.let { simkl.removePlayback(it) }
                "Jellyfin" -> if (ref.isNotBlank()) jellyfin.hideFromResume(ref)
                "Stremio" -> runCatching { val o = JSONObject(ref); stremio.dismiss(Stremio.Progress(o.optString("_id"), e.imdb, e.season, e.episode, e.percent, e.at, o)) }.onFailure { Glog.w("Continue Watching: remove from Stremio", it) }
                "Nuvio" -> nuvio?.deleteProgress(ref.ifBlank { if (e.episode > 0) "${e.imdb}_s${e.season}e${e.episode}" else e.imdb })
                "Nuvio Legacy" -> nuvio?.takeIf { it.connected }?.deleteProgress(if (e.episode > 0) "${e.imdb}_s${e.season}e${e.episode}" else e.imdb)
            }
        }
        val l = entries.value.filterNot { it.key == key }
        entries.value = l; save(l)
        scope.launch(Dispatchers.IO) { rebuildItems() }
    }

    /** Turns entries into carousel items using Cinemeta (name, art, logo, synopsis, rating). */
    private fun isNuvio(app: String) = app == "Nuvio" || app == "Nuvio Legacy"

    /**
     * Nuvio is the truth (Settings → Continue Watching): what Nuvio shows is what shows here, with Nuvio's own
     * progress. The other accounts still sync, but never replace a Nuvio title or add their own (their progress
     * for the same title was often older or rounded differently).
     */
    private fun nuvioFirst(): Boolean = settings.cwNuvioOnly && ((settings.cwNuvioAccount && nuvio?.connected == true) || settings.cwLegacy)

    /**
     * Whether [incoming] from [app] may take the place of [other] (the same title, from another source). An IMDb number is a film's
     * or a series': where one source has an episode by it, the film is another's mistake (Nuvio Legacy made such), and the episode stays.
     */
    private fun replaces(other: CwEntry, incoming: CwEntry, app: String): Boolean = when {
        other.type != incoming.type -> incoming.type == "series"
        nuvioFirst() && isNuvio(app) -> true
        nuvioFirst() && isNuvio(other.app) -> false
        else -> incoming.at > other.at
    }

    /** Builds the list again (after a setting that changes what shows). */
    fun refreshItems() { scope.launch(Dispatchers.IO) { rebuildItems() } }

    private fun rebuildItems() {
        val watching = entries.value.filter { it.percent >= 2 && (!nuvioFirst() || isNuvio(it.app)) }
        val next = if (settings.cwNextUp) nextUp.value.filter { n -> watching.none { it.imdb == n.imdb && it.type == n.type } } else emptyList()
        val out = (watching + next).sortedByDescending { it.at }.mapNotNull { e ->
            runCatching {
                val meta = http.json("https://v3-cinemeta.strem.io/meta/${e.type}/${e.imdb}.json", 7L * 24 * 3600 * 1000).optJSONObject("meta")
                    ?: return@runCatching null
                // (A series Nuvio Legacy took for a film (NuvioLaunch.legacyId): it would show as another film, one that was never watched.
                // Cinemeta answers a number of the other kind too, with no year in it: Fight Club is also given as a series.)
                if (e.type == "movie" && isNuvio(e.app) && meta.optString("year").isBlank() &&
                    runCatching { !http.json("https://v3-cinemeta.strem.io/meta/series/${e.imdb}.json", 30L * 24 * 3600 * 1000).optJSONObject("meta")?.optString("year").isNullOrBlank() }.getOrDefault(false)) return@runCatching null
                fun str(k: String) = meta.optString(k).takeIf { it.isNotBlank() && it != "null" }.orEmpty()
                val rating = meta.optString("imdbRating").toDoubleOrNull()?.let { String.format(Locale.US, "%.1f", it) }.orEmpty()
                val year = Regex("(19|20)\\d{2}").find(str("releaseInfo").ifBlank { str("year") })?.value.orEmpty()
                val genres = meta.optJSONArray("genres")?.let { a -> (0 until minOf(3, a.length())).map { a.optString(it) } }.orEmpty()
                val isNext = e.app == "Next up"
                val sub = if (e.type == "series") "S${e.season} · E${e.episode}" else ""
                HeroItem(
                    key = e.key, id = e.imdb, type = e.type, name = str("name"),
                    poster = str("poster"), background = str("background").ifBlank { str("poster") }, logo = str("logo"),
                    overview = str("description"), rating = rating, year = year, genres = genres, platform = "",
                    progress = e.percent / 100f, sub = sub, nextUp = isNext,
                )
            }.getOrNull()
        }
        items.value = out
    }

    private fun load(): List<CwEntry> = runCatching {
        val a = JSONArray(sp.getString("entries", "[]"))
        (0 until a.length()).map { i ->
            val o = a.getJSONObject(i)
            CwEntry(o.getString("imdb"), o.optInt("s"), o.optInt("e"), o.optInt("p"), o.optLong("at"), o.optString("app"))
        }
    }.getOrDefault(emptyList())

    private fun save(l: List<CwEntry>) {
        val a = JSONArray()
        l.forEach { a.put(JSONObject().put("imdb", it.imdb).put("s", it.season).put("e", it.episode).put("p", it.percent).put("at", it.at).put("app", it.app)) }
        sp.edit().putString("entries", a.toString()).apply()
    }
}

/** The sync's marks ([Sync]) a paused place of [percent] on an account may have come from: it sends 79 for anything above. */
internal fun sentMarks(acc: String, imdb: String, season: Int, episode: Int, percent: Int): List<String> =
    (if (percent == 79) 15..18 else percent / 5..percent / 5).map { "cw|$acc|$imdb:$season:$episode:$it" }
