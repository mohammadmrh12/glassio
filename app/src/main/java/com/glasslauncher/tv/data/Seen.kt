package com.glasslauncher.tv.data

import com.glasslauncher.tv.GlassApp
import org.json.JSONObject

/**
 * *Watched* told to the person's accounts (`watchedEverywhere`): Trakt, Simkl, Nuvio, Stremio, Jellyfin.
 *
 * Taking the mark off takes back only what the mark itself added, never a play that was there before: each account's answer
 * is kept with the title ("watchedSent"), and Trakt's and Nuvio's records are known by the very moment they were sent with.
 */
object Seen {
    /** [mark] answers with a note to take it back by, "" when there is nothing to take back (it was watched there before), null when the account doesn't have the title; it fails with an exception. */
    private class Account(val name: String, val on: Boolean, val mark: () -> String?, val unmark: (String) -> Unit)

    private fun accounts(app: GlassApp, item: HeroItem, at: Long): List<Account> {
        val cw = app.cw; val nuvio = app.library.nuvio; val tt = item.id.startsWith("tt")
        val movie = item.type.equals("movie", true)
        return listOf(
            Account("Trakt", tt && cw.trakt.connected, { cw.trakt.markWatched(item, at) }, { cw.trakt.unmarkWatched(item, it) }),
            Account("Simkl", tt && cw.simkl.connected, { cw.simkl.markWatched(item) }, { cw.simkl.unmarkWatched(item, it) }),
            Account("Nuvio", tt && nuvio.connected, { nuvio.markWatched(item, if (movie) emptyList() else cw.airedEpisodes(item.id), at) }, { nuvio.unmarkWatched(item, it) }),
            Account("Stremio", tt && cw.stremio.connected, { cw.stremio.markWatched(item.id) }, { cw.stremio.unmarkWatched(item.id, it) }),
            Account("Jellyfin", cw.jellyfin.connected, { cw.jellyfin.markWatched(item.id) }, { cw.jellyfin.unmarkWatched(it) }),
        ).filter { it.on }
    }

    /** Marks [item] on every account signed in, or takes back what its mark added there. [done]: the accounts told and those that failed. */
    fun tell(app: GlassApp, item: HeroItem, on: Boolean, done: (List<String>, List<String>) -> Unit) = Bg.io("glass-seen") { synchronized(this@Seen) {
        val st = app.settings
        // (Another press meanwhile: the last one counts.)
        if (st.watched(item.key) != on) return@synchronized
        val sent = runCatching { JSONObject(st.watchedSent(item.key)) }.getOrDefault(JSONObject())
        if (!on && sent.length() == 0) return@synchronized
        val ok = ArrayList<String>(); val failed = ArrayList<String>()
        for (a in accounts(app, item, System.currentTimeMillis() / 1000 * 1000)) {
            // (On: one whose mark couldn't be taken back still has it.)
            if (on == sent.has(a.name)) continue
            runCatching { if (on) a.mark()?.also { if (it.isNotEmpty()) sent.put(a.name, it) } else { a.unmark(sent.getString(a.name)); sent.remove(a.name); "" } }
                .onSuccess { if (it != null) ok += a.name }.onFailure { failed += a.name; Glog.w("Watched on ${a.name}", it) }
        }
        st.setWatchedSent(item.key, if (sent.length() > 0) sent.toString() else "")
        Glog.i("Watched ${if (on) "told" else "taken back"}: ${ok.joinToString().ifEmpty { "no account" }}" + if (failed.isEmpty()) "" else " · failed: ${failed.joinToString()}")
        done(ok, failed)
    } }
}
