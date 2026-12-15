package com.glasslauncher.tv.data

import android.content.Context
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject

/**
 * The Library: titles saved with the + button on the carousel (kept on the TV), and, when a Trakt account
 * is connected, its watchlist. Saving can also add the title to the Trakt watchlist.
 */
class Library(
    ctx: Context,
    private val settings: Settings,
    private val http: Http,
    private val trakt: Trakt,
    private val scope: CoroutineScope,
    private val simkl: Simkl? = null,
) {
    private val sp = Profiles.prefs(ctx, "glass_library")
    val saved = MutableStateFlow(load())
    val watchlist = MutableStateFlow<List<HeroItem>>(emptyList())
    /** Simkl's "Plan to watch". */
    val simklList = MutableStateFlow<List<HeroItem>>(emptyList())
    /** A Jellyfin server's favourites (#27), and each one's id on the server (to take it off there). */
    @Volatile var jellyfin: Jellyfin? = null
    val jellyfinList = MutableStateFlow<List<HeroItem>>(emptyList())
    private val jellyfinIds = java.util.concurrent.ConcurrentHashMap<String, String>()
    /** The Nuvio account's Library (shared by Nuvio Legacy, the official app and the forks that sync with it). */
    val nuvio = NuvioAccount(ctx)
    val nuvioList = MutableStateFlow<List<HeroItem>>(emptyList())
    val nuvioStatus = MutableStateFlow("")
    /** Nuvio sign-in in progress: the page to open (QR), null when idle. */
    val nuvioUrl = MutableStateFlow<String?>(null)
    @Volatile private var nuvioJob: kotlinx.coroutines.Job? = null

    fun connectNuvio(say: (String) -> Unit) {
        if (nuvioJob?.isActive == true) return
        nuvioJob = scope.launch(Dispatchers.IO) {
            val c = runCatching { nuvio.startLogin() }.getOrElse { say("Nuvio: ${it.why}"); return@launch }
            nuvioUrl.value = c.url
            val ok = runCatching { nuvio.waitForApproval(c) { nuvioJob?.isCancelled == true } }.getOrDefault(false)
            nuvioUrl.value = null
            say(if (ok) nuvio.email.takeIf { it.isNotBlank() }?.let { I18n.say("Nuvio connected as {n}", it) } ?: "Nuvio account connected" else I18n.say("Nuvio: {n}. Try again", I18n.tr(nuvio.lastError)))
            if (ok) { settings.libraryNuvio = true; refreshNuvio() }
        }
    }

    /** Reads the Nuvio account's Library. Blocking. */
    fun refreshNuvio() {
        if (!settings.libraryNuvio || !nuvio.connected) { nuvioList.value = emptyList(); return }
        val list = runCatching { nuvio.library() }.getOrElse { Glog.w("Nuvio library", it); nuvioStatus.value = "Nuvio: ${it.why}"; return }
        nuvioStatus.value = ""
        // (One title once in each row: a key met twice closes the Library. Nuvio can hold a title under two types.)
        nuvioList.value = list.filter { it.id.isNotBlank() }.distinctBy { (it.type == "movie") to it.id }.take(300).map { n ->
            val type = if (n.type == "movie") "movie" else "series"
            val m = if (n.poster.isBlank() && n.id.startsWith("tt")) meta(type, n.id) else null
            m ?: HeroItem(
                key = "$type:${n.id}", id = n.id, type = type, name = n.name, poster = n.poster,
                background = n.background.ifBlank { n.poster }, logo = "", overview = n.description, rating = "", year = n.year,
                genres = emptyList(), platform = "",
            )
        }
    }
    /** "" or why the watchlist could not be read. */
    val status = MutableStateFlow("")

    fun has(key: String) = saved.value.any { it.key == key }

    /** Saves or unsaves [item]; returns true when it is now in the Library. */
    fun toggle(item: HeroItem): Boolean {
        val now = !has(item.key)
        if (!now && settings.syncAll) { removeEverywhere(item); return false }
        val l = if (now) listOf(item.copy(progress = -1f, sub = "", gallery = emptyList())) + saved.value.filterNot { it.key == item.key }
        else saved.value.filterNot { it.key == item.key }
        saved.value = l; save(l)
        // (A title only a Jellyfin server knows has no id Nuvio could use.)
        if ((settings.libraryToNuvio || settings.syncAll) && nuvio.connected && item.id.isNotBlank() && !item.id.startsWith("jf:")) scope.launch(Dispatchers.IO) {
            if (nuvio.setSaved(now, listOf(item))) refreshNuvio()
        }
        if ((settings.libraryToTrakt || settings.syncAll) && trakt.connected && item.id.startsWith("tt")) scope.launch(Dispatchers.IO) {
            if (trakt.setWatchlist(now, listOf(item))) refreshWatchlist()
        }
        val sk = simkl
        if ((settings.libraryToSimkl || settings.syncAll) && sk?.connected == true && item.id.startsWith("tt")) scope.launch(Dispatchers.IO) {
            if (sk.setPlanToWatch(now, listOf(item))) refreshSimkl()
        }
        return now
    }

    fun remove(key: String) { val l = saved.value.filterNot { it.key == key }; saved.value = l; save(l) }

    /** The sync: a title the person took out here, and the lists that let go of it at once. */
    @Volatile var takenOut: ((String, List<String>) -> Unit)? = null

    /** Sync on: a title taken out of the Library goes from every account, or the next sync would bring it back. */
    fun removeEverywhere(item: HeroItem) {
        remove(item.key)
        nuvioList.value = nuvioList.value.filterNot { it.key == item.key }
        watchlist.value = watchlist.value.filterNot { it.key == item.key }
        simklList.value = simklList.value.filterNot { it.key == item.key }
        scope.launch(Dispatchers.IO) {
            val from = arrayListOf("Glassio")
            if (nuvio.connected && nuvio.setSaved(false, listOf(item))) from += "Nuvio"
            if (trakt.connected && item.id.startsWith("tt") && trakt.setWatchlist(false, listOf(item))) from += "Trakt"
            val sk = simkl
            if (sk?.connected == true && item.id.startsWith("tt") && sk.setPlanToWatch(false, listOf(item))) from += "Simkl"
            takenOut?.invoke(item.id, from)
        }
    }

    /**
     * Like / unlike a title: kept in Glassio and sent to every account that has something like it (Trakt
     * favorites, a 10/10 rating on Simkl). Nuvio and Stremio have no likes. Returns true when it is now liked.
     */
    fun toggleLike(item: HeroItem): Boolean {
        val now = !settings.liked(item.key)
        settings.setLiked(item.key, now)
        if (trakt.connected && item.id.startsWith("tt")) scope.launch(Dispatchers.IO) {
            if (trakt.setFavorite(now, listOf(item))) settings.setLikeSent("trakt", item.key, now)
        }
        val sk = simkl
        if (sk?.connected == true && item.id.startsWith("tt")) scope.launch(Dispatchers.IO) {
            if (sk.setLiked(now, listOf(item))) settings.setLikeSent("simkl", item.key, now)
        }
        return now
    }

    fun removeFromNuvio(item: HeroItem, done: (Boolean) -> Unit) {
        if (settings.syncAll) { removeEverywhere(item); done(true); return }
        nuvioList.value = nuvioList.value.filterNot { it.key == item.key }
        scope.launch(Dispatchers.IO) { val ok = nuvio.setSaved(false, listOf(item)); if (!ok) refreshNuvio(); done(ok) }
    }

    fun removeFromWatchlist(item: HeroItem) {
        if (settings.syncAll) { removeEverywhere(item); return }
        watchlist.value = watchlist.value.filterNot { it.key == item.key }
        scope.launch(Dispatchers.IO) { trakt.setWatchlist(false, listOf(item)) }
    }

    /** False: it stays in Simkl's list (see [Simkl.setPlanToWatch]). */
    fun removeFromSimkl(item: HeroItem): Boolean {
        if (item.id in simklStays) return false
        if (settings.syncAll) { removeEverywhere(item); return true }
        simklList.value = simklList.value.filterNot { it.key == item.key }
        scope.launch(Dispatchers.IO) { if (simkl?.setPlanToWatch(false, listOf(item)) == false) refreshSimkl() }
        return true
    }
    @Volatile private var simklStays = emptySet<String>()

    /** Reads the Jellyfin server's favourites (its own pictures). Blocking. */
    fun refreshJellyfin() {
        val jf = jellyfin
        if (!settings.libraryJellyfin || jf?.connected != true) { jellyfinList.value = emptyList(); return }
        val l = runCatching { jf.favourites() }.onFailure { Glog.w("Jellyfin favourites", it) }.getOrElse { return }
        jellyfinList.value = l.map { i -> heroOf(jf, i).also { jellyfinIds[it.key] = i.id } }.distinctBy { it.key }
    }

    /** Takes a title off the server's favourites. */
    fun removeFromJellyfin(item: HeroItem) {
        jellyfinList.value = jellyfinList.value.filterNot { it.key == item.key }
        val id = jellyfinIds[item.key] ?: return
        scope.launch(Dispatchers.IO) { jellyfin?.setFavourite(id, false) }
    }

    /** Reads Simkl's "Plan to watch" (posters from Cinemeta). Blocking. */
    fun refreshSimkl() {
        val sk = simkl
        if (!settings.librarySimkl || sk?.connected != true) { simklList.value = emptyList(); return }
        val list = sk.planToWatch() ?: return
        simklStays = list.filter { it.stays }.map { it.imdb }.toSet()
        simklList.value = list.take(120).mapNotNull { meta(it.type, it.imdb) }
    }

    /** Reads the Trakt watchlist and turns it into posters (Cinemeta, cached a week). Blocking. */
    fun refreshWatchlist() {
        if (!settings.libraryTrakt || !trakt.connected) { watchlist.value = emptyList(); return }
        val list = runCatching { trakt.watchlist() }.getOrElse { Glog.w("Trakt watchlist", it); status.value = "Trakt: ${it.why}"; return }
        status.value = ""
        watchlist.value = list.take(120).mapNotNull { meta(it.type, it.imdb) }.distinctBy { it.key }
    }

    /** A title's name and pictures by its IMDb number (Cinemeta, kept a week); null when it can't be found now. */
    internal fun meta(type: String, imdb: String): HeroItem? = runCatching {
        val m = http.json("https://v3-cinemeta.strem.io/meta/$type/$imdb.json", 7L * 24 * 3600 * 1000).optJSONObject("meta") ?: return null
        fun str(k: String) = m.optString(k).takeIf { it.isNotBlank() && it != "null" }.orEmpty()
        HeroItem(
            key = "$type:$imdb", id = imdb, type = type, name = str("name"), poster = str("poster"),
            background = str("background").ifBlank { str("poster") }, logo = str("logo"), overview = str("description"),
            rating = "", year = Regex("(19|20)\\d{2}").find(str("releaseInfo"))?.value.orEmpty(), genres = emptyList(), platform = "",
        ).takeIf { it.name.isNotBlank() }
    }.getOrNull()

    private fun load(): List<HeroItem> = runCatching {
        val a = JSONArray(sp.getString("items", null) ?: "[]")
        (0 until a.length()).map { i ->
            val o = a.getJSONObject(i)
            // (A title saved from the search had a key of its own before 6.3.0: it showed a second time in Nuvio's row, and its + as not saved.)
            HeroItem(o.getString("key").removePrefix("search:"), o.getString("id"), o.optString("type"), o.optString("name"), o.optString("poster"),
                o.optString("background"), o.optString("logo"), o.optString("overview"), o.optString("rating"), o.optString("year"),
                emptyList(), "")
        }.distinctBy { it.key }
    }.getOrDefault(emptyList())

    private fun save(l: List<HeroItem>) {
        val a = JSONArray()
        l.forEach {
            a.put(JSONObject().put("key", it.key).put("id", it.id).put("type", it.type).put("name", it.name).put("poster", it.poster)
                .put("background", it.background).put("logo", it.logo).put("overview", it.overview).put("rating", it.rating).put("year", it.year))
        }
        sp.edit().putString("items", a.toString()).apply()
    }
}
