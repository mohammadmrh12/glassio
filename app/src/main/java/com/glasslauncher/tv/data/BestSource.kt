package com.glasslauncher.tv.data

import android.content.Context
import android.os.SystemClock
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.snapshotFlow
import com.glasslauncher.tv.GlassApp
import com.glasslauncher.tv.KeyHub
import com.glasslauncher.tv.ui.toast
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext

/**
 * A title's best source, found ahead (his asks 2026-12-15, after Nuvio TV Launcher): while it is on screen the add-ons are asked
 * for its sources and the best one for this TV is kept, for two things:
 *  - its badges ([SourceFacts]): under the title in the carousel (`srcBadges`) and on the Library's posters (`posterInfo`);
 *  - *What Play does* (`playAtOnce`): Play hands that very source to Stremio or Stremio Origin, or shows them all to choose
 *    one by hand (`playChoose`, [all]). A Nuvio app picks the source itself.
 * The source is kept in memory only: its address can carry the person's own key of a service.
 */
object BestSource {
    private class Kept(val src: Search.Source?) { val at = SystemClock.elapsedRealtime(); fun min() = (SystemClock.elapsedRealtime() - at) / 60_000L }
    /** What was found, by film or episode: good for 20 minutes, "none" for two. States: what shows them follows. Written on the main thread only. */
    private val kept = mutableStateOf(emptyMap<String, Kept>())
    private val looking = mutableStateOf(emptySet<String>())
    /** Every source of the last titles looked at (whether all the add-ons had answered), for the sheet where one is chosen. On the main thread only. */
    private val lists = LinkedHashMap<String, Pair<Boolean, List<Search.Source>>>()
    /** The title whose sheet is open, and its sources as far as the add-ons have answered. */
    val sheet = mutableStateOf("" to emptyList<Search.Source>())
    private var keptBy = 0
    /** The rules as they are now; with others than before, what was found is forgotten. */
    private fun rules(app: GlassApp): Int = Search.rules(app.settings, app.catalogs.allAddons(), NuvioLaunch.taker(app, app.settings)).also { if (it != keptBy) { keptBy = it; kept.value = emptyMap(); lists.clear(); SourceFacts.now.intValue = it } }
    /** What is asked by itself, for badges: the carousel's titles one after another, the Library's posters two at a time (neither waits for the other). */
    private val slides = Semaphore(1); private val posters = Semaphore(2)
    /** The title Play was pressed on while its source is still looked for: the last one only, and once. */
    @Volatile private var wanted = ""
    private var job: kotlinx.coroutines.Job? = null

    private fun known(id: String) = kept.value[id]?.takeIf { it.min() < (if (it.src == null) 2 else 20) }

    /** *Play starts it at once*, the carousel selected: the source of what Play starts ([Search.startId]) in Stremio or Stremio Origin. */
    suspend fun ahead(app: GlassApp, item: HeroItem) {
        delay(400)
        val id = Search.startId(item) ?: return
        val does = app.settings.playDoes
        if (!Store.PLAY && (does == "choose" && canChoose(app) || does == "best" && withContext(Dispatchers.IO) { NuvioLaunch.resolve(app, app.settings) }.let { it == "stremio" || it == "origin" })) find(app, item, id)
    }

    /** Can a source be chosen by hand here? (The one chosen goes to Stremio or Stremio Origin: no Nuvio app takes a source from outside.) */
    fun canChoose(ctx: Context) = !Store.PLAY && NuvioLaunch.taker(ctx, (ctx.applicationContext as GlassApp).settings) != null
    /** The sheet with a title's sources, over the home screen. False: it can't be shown, or there is nothing to ask for. */
    fun choose(ctx: Context, item: HeroItem): Boolean {
        val id = if (canChoose(ctx) && KeyHub.glassioInFront) Search.startId(item) else null
        com.glasslauncher.tv.ui.AskUi.home(com.glasslauncher.tv.ui.SourcesDialog(item, id ?: return false)); return true
    }
    /** All the sources of [id] into [sheet]: the ones kept, or asked for and shown as each add-on answers. Gives why there are none, in words; "": there are some. */
    suspend fun all(app: GlassApp, item: HeroItem, id: String): String = withContext(Dispatchers.Main.immediate) {
        rules(app); sheet.value = id to lists[id]?.second.orEmpty()
        find(app, item, id, all = true)
        val l = lists[id]?.second ?: return@withContext "The add-ons didn't answer"
        sheet.value = id to l
        if (l.isNotEmpty()) "" else if (withContext(Dispatchers.IO) { Search.streamAddons(app.http, app.settings, app.catalogs.allAddons(), item.type).isEmpty() }) "None of your add-ons gives sources" else "No source was found, or none fits your rules (Settings → Accounts & profiles → Play and sources)"
    }

    /** The badges of a title on screen, looked for when they aren't known or are old. Leaving it stops the asking. */
    suspend fun facts(app: GlassApp, item: HeroItem, poster: Boolean = false) {
        val id = Search.startId(item) ?: return
        if (Store.PLAY || SourceFacts.fresh(id, rules(app))) return
        (if (poster) posters else slides).withPermit {
            // (None the last time: not asked again for half an hour.)
            if (SourceFacts.fresh(id, rules(app)) || kept.value[id]?.let { it.src == null && it.min() < 30 } == true) return
            find(app, item, id, byItself = true)
            delay(300)
        }
    }

    /** [all]: the whole list is wanted, not only the best one. */
    private suspend fun find(app: GlassApp, item: HeroItem, id: String, byItself: Boolean = false, all: Boolean = false): Search.Source? = withContext(Dispatchers.Main.immediate) {
        // (Looked for already: that answer is waited for, not asked for twice.)
        while (id in looking.value) snapshotFlow { id in looking.value }.first { !it }
        val by = rules(app)
        known(id)?.let { if (!all || lists[id]?.first == true) return@withContext it.src }
        looking.value += id
        try {
            val t = SystemClock.elapsedRealtime(); var whole = false
            val main = android.os.Handler(android.os.Looper.getMainLooper())
            val l = runInterruptible(Dispatchers.IO) { Search.sources(app, app.http, app.settings, app.catalogs.allAddons(), item, id, byItself, { whole = it }) { now ->
                if (sheet.value.first == id) now().let { main.post { if (sheet.value.first == id && id in looking.value && id !in lists) sheet.value = id to it } }
            } }
            val best = l.firstOrNull { it.verdict?.plays == true }
            // (With no add-on that gives sources every title on screen would leave a line of nothing: the log is short.)
            if (l.isNotEmpty() || !byItself || SystemClock.elapsedRealtime() - t > 300) Glog.i("Best source: ${l.size} that fit the rules in ${SystemClock.elapsedRealtime() - t} ms" + (best?.let { ", first ${it.line}" } ?: ""))
            // (The rules changed meanwhile: it was chosen by the others.)
            if (by == rules(app)) {
                kept.value = kept.value.filter { it.value.min() < 30 } + (id to Kept(best))
                lists.remove(id); lists[id] = whole to l; while (lists.size > (if (app.settings.lean) 1 else 5)) lists.remove(lists.keys.first())
            }
            withContext(Dispatchers.IO) { SourceFacts.put(app, id, by, best, whole) }
            best
        } catch (e: CancellationException) { throw e } catch (e: Exception) { if (!byItself) Glog.w("Best source", e); null } finally { looking.value -= id }
    }

    /** Beside Play: "4K · 58.4 GB · HDR · Torrentio". Empty while there is nothing to say, and with the badges under the title, which say it. */
    fun line(s: Settings, item: HeroItem): String {
        if (Store.PLAY || s.playDoes == "page" || s.playDoes == "app" || s.srcBadges) return ""
        val id = Search.startId(item) ?: return ""
        return known(id)?.let { it.src?.line ?: "No source that fits" } ?: if (id in looking.value) "Finding the best source…" else ""
    }

    /** Play: true when the title starts (here, or as soon as its source is found); false: its page opens, as without the switch. */
    fun start(ctx: Context, s: Settings, item: HeroItem, target: String): Boolean {
        val takes = target == "stremio" || target == "origin" && !Store.PLAY && !OriginLink.declined(ctx)
        val id = if (Store.PLAY || !takes) null else Search.startId(item)
        if (id != null && id == wanted) return true
        job?.cancel(); wanted = ""
        if (!takes) return NuvioLaunch.play(ctx, target, item)
        if (Store.PLAY || id == null) return false
        val app = ctx.applicationContext as GlassApp; val place = Health.place
        // (None that fits found here: Stremio Origin may still find one by its own add-ons and rules.)
        rules(app); known(id)?.let { k -> k.src?.let { Search.playInStremio(ctx, it, item, id, target); return true }; return target == "origin" && NuvioLaunch.play(ctx, target, item) }
        toast(ctx, "Finding the best source…")
        wanted = id
        job = Bg.io("best-source") {
            val src = try { find(app, item, id) } finally { if (wanted == id) wanted = "" }
            // (Gone on to another page or app meanwhile: nothing comes over it.)
            if (KeyHub.glassioInFront && Health.place == place) withContext(Dispatchers.Main) {
                if (src != null) Search.playInStremio(ctx, src, item, id, target) else if (target == "origin") NuvioLaunch.play(ctx, target, item) else { toast(ctx, I18n.say("No source fits: opening its page in {n}", NuvioLaunch.NAMES.getValue(target))); NuvioLaunch.openIn(ctx, target, item) }
            }
        }
        return true
    }
}
