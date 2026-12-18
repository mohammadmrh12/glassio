package com.glasslauncher.tv.data

import android.content.Context
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch

/**
 * Keeps the Library, likes and Continue Watching the same on every connected account (Connections → Sync).
 *
 * Library: each account's list is read; a title saved anywhere is added to the others. What each list held at the
 * last sync is remembered, so a title taken out in Glassio or in Nuvio is taken out of the others too, instead of being
 * brought back. One that left Trakt's watchlist or Simkl's "plan to watch" is only left out there from then on: those two
 * let go of a title by themselves once it is watched, and watching one isn't taking it out of the Library. An account
 * whose list can't be read this time (offline, Simkl's daily limit) is left alone.
 * Likes: Trakt favorites come back as likes; every like goes to Trakt favorites and Simkl (a 10/10 rating).
 * Continue Watching: what you paused in any app is put on Trakt and Simkl.
 */
class Sync(
    ctx: Context,
    private val settings: Settings,
    private val library: Library,
    private val cw: ContinueWatching,
    private val scope: CoroutineScope,
) {
    private val sp = Profiles.prefs(ctx, "glass_sync")
    val status = MutableStateFlow("")
    init { library.takenOut = ::takenOut }

    /** Every 30 minutes while it's on. */
    fun start() {
        scope.launch(Dispatchers.IO) {
            delay(20_000)
            while (true) {
                // (Off: what the lists held is forgotten. Turned on again months later, whatever left one of them meanwhile
                // would be taken for just taken out, and go from the others at once.)
                if (settings.syncAll) sync() else if (sp.all.isNotEmpty()) write { clear() }
                delay(30 * 60_000L)
            }
        }
    }

    fun runSoon(done: (String) -> Unit = {}) = scope.launch(Dispatchers.IO) { done(sync()) }
    private fun sync(): String = runCatching { now() }.getOrElse { Glog.w("Sync", it); "Sync failed: ${it.message}".also { m -> status.value = m } }

    /**
     * One account's Library as read now. [who]: whose account. [titles], by their number: null when it couldn't be read
     * (left alone this time). [own]: a title missing from it was taken out by the person (see [plan]). [stays]: those it
     * keeps, whatever was taken out elsewhere.
     */
    private class Acc(val name: String, val who: String, val titles: Map<String, HeroItem>?, val own: Boolean, val stays: Set<String> = emptySet(),
                      val set: (Boolean, List<HeroItem>) -> Boolean) {
        val ids: Set<String> get() = titles!!.keys
    }

    /**
     * A title the person took out in Glassio with the sync on, and the lists it left ([from]). An account that couldn't be
     * told then is told at the next sync. (The others no longer held it at the last one: saved again anywhere, it is new there.)
     */
    @Synchronized private fun takenOut(id: String, from: List<String>) = write {
        putString("gone", (sp.getString("gone", "").orEmpty().split('\n') - id + id).takeLast(2000).joinToString("\n"))
        for (n in from) sp.getString("snap_$n", null)?.let { putString("snap_$n", (it.split('\n') - id).joinToString("\n")) }
    }
    private fun write(changes: android.content.SharedPreferences.Editor.() -> Unit) { if (!stopped) sp.edit().apply(changes).apply() }

    /** What was kept of [a] at the last sync; null when that was another person's account, or before whose it was got noted. */
    private fun kept(what: String, a: Acc): Set<String>? = sp.getString("${what}_${a.name}", null)
        ?.takeIf { sp.getString("who_${a.name}", null) == a.who }?.split('\n')?.filter { it.isNotBlank() }?.toSet()
    /**
     * Most of [a]'s list gone at once, or all of Nuvio's: a service's bad answer more often than a person's doing. The
     * account is left alone this time; the same again at the next sync, its list is taken as it is: what left it isn't put
     * back there, nor removed from the others.
     */
    private fun odd(a: Acc, notes: MutableList<String>): Boolean {
        val was = kept("snap", a); val now = a.ids; val key = "odd_${a.name}"
        val emptied = a.name == "Nuvio" && now.isEmpty() && !was.isNullOrEmpty()
        if (!a.own || was == null || !emptied && !mostlyGone(was, now)) { if (sp.contains(key)) write { remove(key) }; return false }
        notes += "${a.name}: most of its titles were missing, nothing was removed from the others"
        val again = sp.getInt(key, -1) == now.size
        val left = kept("left", a).orEmpty() + (was - now)
        write { if (again) { remove(key); putString("snap_${a.name}", (was intersect now).joinToString("\n")); putString("left_${a.name}", left.joinToString("\n")) } else putInt(key, now.size) }
        return !again
    }
    private fun cwSent(what: String) = sp.getBoolean("cw|$what", false)
    private fun markCw(what: String) = write { putBoolean("cw|$what", true) }

    /** A title known only by its number. */
    private fun bare(type: String, id: String) = HeroItem("$type:$id", id, type, "", "", "", "", "", "", "", emptyList(), "")

    @Synchronized fun now(): String {
        if (stopped) return status.value
        status.value = "Syncing…"
        val trakt = cw.trakt; val simkl = cw.simkl; val nuvio = library.nuvio
        val notes = ArrayList<String>()
        // Each title by its IMDb number alone (a film here can be a series there: Simkl keeps anime apart), with its name
        // and picture where one of the lists has them.
        val known = HashMap<String, HeroItem>()
        fun know(l: List<HeroItem>): Map<String, HeroItem> { l.forEach { known.putIfAbsent(it.id, it) }; return l.associateBy { it.id } }

        val accounts = ArrayList<Acc>()
        accounts += Acc("Glassio", "", know(library.saved.value), own = true) { on, l -> if (!on) l.forEach { library.remove(it.key) }; true }
        know(library.nuvioList.value + library.watchlist.value + library.simklList.value)
        if (nuvio.connected) {
            val l = runCatching { nuvio.library() }.getOrElse { notes += "Nuvio: couldn't read (${it.why})"; null }?.filter { it.id.isNotBlank() }?.map { s ->
                val type = if (s.type == "movie") "movie" else "series"
                HeroItem("$type:${s.id}", s.id, type, s.name, s.poster, s.background.ifBlank { s.poster }, "", s.description, "", s.year, emptyList(), "")
            }
            accounts += Acc("Nuvio", "${nuvio.server} ${nuvio.email} ${nuvio.profile}", l?.let { know(it) }, own = true) { on, t -> nuvio.setSaved(on, t) }
        }
        if (trakt.connected) {
            val l = runCatching { trakt.watchlist() }.getOrElse { notes += "Trakt: couldn't read (${it.why})"; null }
            accounts += Acc("Trakt", trakt.owner, l?.let { know(it.map { t -> bare(t.type, t.imdb) }) }, own = false) { on, t -> trakt.setWatchlist(on, t) }
        } else notes += "Trakt isn't signed in"
        if (simkl.connected) {
            val l = if (simkl.limited) null else simkl.planToWatch()
            if (l == null) notes += if (simkl.limited) "Simkl's requests for today are used up: tried again tomorrow" else "Simkl: couldn't read (${simkl.lastError.ifBlank { "No answer from the server" }})"
            accounts += Acc("Simkl", simkl.owner, l?.let { know(it.map { t -> bare(t.type, t.imdb).copy(name = t.name, poster = t.poster, background = t.poster) }) }, own = false,
                stays = l.orEmpty().filter { it.stays }.map { it.imdb }.toSet()) { on, t -> simkl.setPlanToWatch(on, t) }
        }
        val read = accounts.filter { it.titles != null && !odd(it, notes) }
        val p = plan(read.map { Side(kept("snap", it), it.ids, it.own, kept("left", it).orEmpty()) },
            sp.getString("gone", "").orEmpty().takeIf { sp.contains("who_Glassio") }.orEmpty().split('\n').filter { it.isNotBlank() }.toSet())

        // (Trakt's list full, or too many requests.)
        fun traktNote(full: String) { if (trakt.lastCode == 420) notes += full else if (trakt.lastCode == 429) notes += "Trakt asked to wait" }
        var added = 0; var removed = 0; var failed = 0
        // (Written at the end, all at once: stopped in the middle, the next sync finds the same work again.)
        val keep = HashMap<String, String>()
        read.forEachIndexed { i, a ->
            val held = a.ids.toMutableSet()
            val out = p.remove[i] - a.stays
            // (One that couldn't be taken out counts as held, seen there or not: it is tried again.)
            if (out.isNotEmpty()) { if (a.set(false, out.map { known[it] ?: bare("", it) })) { held -= out; removed += (out intersect a.ids).size } else { held += out; failed += out.size } }
            // Glassio's own "Saved" isn't filled with every account's titles: the Library already shows each account's list
            // in its own row. (Nuvio keeps a title's name and picture itself: one known only by its number, from Trakt, is
            // looked up first. What isn't found, or not within two minutes, waits for the next time.)
            val add = if (a.name == "Glassio") emptySet() else p.add[i]
            val until = System.currentTimeMillis() + 120_000
            val new = add.mapNotNull { id -> known.getValue(id).let { if (a.name != "Nuvio" || it.name.isNotBlank()) it else if (System.currentTimeMillis() > until) null else library.meta(it.type, id) } }
            failed += add.size - new.size
            if (new.isNotEmpty()) {
                if (a.set(true, new)) {
                    added += new.size
                    // (Counted as held by Trakt and Simkl, so that one they don't know isn't sent again and again. Not by
                    // Nuvio until its list shows it: one lost there, when an older app wrote its own list over this one, would
                    // be taken for taken out.)
                    if (!a.own) held += add
                } else { failed += new.size; if (a.name == "Trakt") traktNote("Trakt: your watchlist is full") }
            }
            keep["snap_${a.name}"] = held.joinToString("\n"); keep["left_${a.name}"] = p.left[i].joinToString("\n"); keep["who_${a.name}"] = a.who
        }
        write {
            keep.forEach { (k, v) -> putString(k, v) }
            putString("gone", p.gone.toList().takeLast(2000).joinToString("\n"))
            // (An account signed out: forgotten, as when the sync is off.)
            for (n in listOf("Nuvio", "Trakt", "Simkl")) if (accounts.none { it.name == n }) listOf("snap", "left", "who", "odd").forEach { remove("${it}_$n") }
        }

        // Likes.
        var likes = 0
        if (trakt.connected) runCatching { trakt.favorites() }.getOrNull()?.forEach { f ->
            val key = "${f.type}:${f.imdb}"
            if (!settings.liked(key)) settings.setLiked(key, true)
            settings.setLikeSent("trakt", key, true)
        }
        fun sendLikes(acc: String, send: (List<HeroItem>) -> Boolean) {
            val keys = settings.likedKeys().filter { it.substringAfter(':').startsWith("tt") && !settings.likeSent(acc, it) }
            if (keys.isEmpty()) return
            if (send(keys.map { bare(it.substringBefore(':'), it.substringAfter(':')) })) { likes += keys.size; keys.forEach { settings.setLikeSent(acc, it, true) } }
            else { failed += keys.size; if (acc == "trakt") traktNote("Trakt: your list of favorites is full") }
        }
        if (trakt.connected) sendLikes("trakt") { trakt.setFavorite(true, it) }
        if (simkl.connected && !simkl.limited) sendLikes("simkl") { simkl.setLiked(true, it) }

        // Continue Watching: what was paused in another app goes to Trakt and Simkl, and leaves them once that app let go of it.
        runCatching { cw.letGoOurs() }.onFailure { Glog.w("Sync: places let go of", it) }
        var paused = 0
        for (e in cw.entries.value) {
            if (e.percent !in 2..90) continue
            val what = "${e.imdb}:${e.season}:${e.episode}:${e.percent / 5}"
            if (trakt.connected && e.app != "Trakt" && !cwSent("trakt|$what")) {
                if (trakt.pausedAt(e.imdb, e.season, e.episode, e.percent)) { paused++; markCw("trakt|$what") } else failed++
            }
            if (simkl.connected && !simkl.limited && e.app != "Simkl" && !cwSent("simkl|$what")) {
                if (simkl.pausedAt(e.imdb, e.season, e.episode, e.percent)) { paused++; markCw("simkl|$what") } else failed++
            }
        }

        if (added + removed > 0) { runCatching { library.refreshNuvio() }.onFailure { Glog.w("Library: Nuvio", it) }; runCatching { library.refreshWatchlist() }.onFailure { Glog.w("Library: watchlist", it) }; runCatching { library.refreshSimkl() }.onFailure { Glog.w("Library: Simkl", it) } }
        val with = read.filter { it.name != "Glassio" }.joinToString(", ") { it.name }
        val counts = listOfNotNull("$added added".takeIf { added > 0 }, "$removed removed".takeIf { removed > 0 },
            "$likes likes sent".takeIf { likes > 0 }, "$paused in progress sent".takeIf { paused > 0 }, "already the same everywhere".takeIf { added + removed + likes + paused + failed == 0 },
            "$failed couldn't be sent (tried again next time)".takeIf { failed > 0 })
        // (Parts with a dot between: the screen puts each into its language, the log stays in English.)
        val msg = ((if (with.isBlank()) listOf("No account could be synced") else listOf("Synced with: $with") + counts) + notes).joinToString(" · ")
        Glog.i("Sync: $msg")
        status.value = msg
        return msg
    }

    /**
     * One account's list for [plan]: what it held at the last sync ([before]; null: not known, it is compared for the first
     * time) and holds [now]; [own]: a title missing from it was taken out by the person; [left]: the titles that left it by
     * themselves before.
     */
    internal class Side(val before: Set<String>?, val now: Set<String>, val own: Boolean, val left: Set<String> = emptySet())
    /** What to take out of each list (not only what is seen in it) and put in it, in the order of the lists given; [gone]: every title taken out so far. */
    internal class Plan(val gone: Set<String>, val left: List<Set<String>>, val remove: List<Set<String>>, val add: List<Set<String>>)

    companion object {
        /** A restore has replaced the settings files: nothing is written over them any more (Glassio starts again right after). */
        @Volatile var stopped = false

        /** More than half of a list of five or more titles missing since the last sync. */
        internal fun mostlyGone(before: Set<String>, now: Set<String>): Boolean = before.size >= 5 && (before - now).size * 2 > before.size

        /**
         * What to change so that every list holds the same titles. Only a title missing from a list of the person's [Side.own]
         * since the last sync is taken out of the others ([goneBefore]: those taken out earlier, so that a list they couldn't be
         * taken out of then doesn't bring them back). A list compared for the first time only ever gets titles.
         */
        internal fun plan(sides: List<Side>, goneBefore: Set<String>): Plan {
            val putIn = sides.flatMap { it.now - it.before.orEmpty() }.toSet()
            val takenOut = sides.filter { it.own }.flatMap { it.before.orEmpty() - it.now }
            val gone = goneBefore - putIn + takenOut
            // (Taken out everywhere: no longer one to leave out there, should it be saved again.)
            val left = sides.map { it.left + (if (it.own) emptySet() else it.before.orEmpty() - it.now) - it.now - gone }
            val all = sides.flatMap { it.now }.filter { it.startsWith("tt") }.toSet() - gone
            // (Trakt and Simkl are asked once for one they held and don't show now, too: Simkl gives much of the anime without its IMDb number.)
            val remove = sides.map { if (it.before == null) emptySet() else (if (it.own) it.now else it.now + it.before + it.left) intersect gone }
            return Plan(gone, left, remove, sides.mapIndexed { i, side -> all - side.now - left[i] })
        }
    }
}
