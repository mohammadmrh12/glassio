package com.glasslauncher.tv.data

import android.content.Context
import android.content.Intent
import android.net.Uri
import com.glasslauncher.tv.GlassApp
import com.glasslauncher.tv.HomeKeyService
import com.glasslauncher.tv.KeyHub
import com.glasslauncher.tv.net.Net
import com.glasslauncher.tv.ui.PinUi
import com.glasslauncher.tv.ui.WidgetsOverlay
import com.glasslauncher.tv.ui.toast
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import org.json.JSONObject

/**
 * Stremio Origin takes one exact source only from a phone it knows (read in its source, stremio-origin/androidtv: src/core/cast.c and
 * castlink.c): its links open a title's page, or play what it played before. Its receiver is a WebSocket on the TV itself, port 8765,
 * answered while the app is on screen. It shows four digits once; typed here, they give a token for good. From then on Play works as
 * in Stremio: the very source found here starts ("play"), or the one the app picks by its own rules ("playbest"), whatever its own
 * switch for the best stream says.
 * The token has a file of its own (not a `glass…` one: never in a backup, a sync or a report). Neither it nor a source's address, which
 * can carry the person's key of a service, is ever logged.
 */
object OriginLink {
    private fun sp(ctx: Context) = ctx.applicationContext.getSharedPreferences("origin_link", Context.MODE_PRIVATE)
    private fun token(ctx: Context) = sp(ctx).getString("token", null)
    /** Bumped when it is linked (Settings shows it). */
    val rev = androidx.compose.runtime.mutableIntStateOf(0)
    fun linked(ctx: Context) = token(ctx) != null
    /** Back on the code: it isn't asked for at every Play, only where a source is chosen by hand and in Settings. */
    fun declined(ctx: Context) = !linked(ctx) && sp(ctx).getBoolean("no", false)
    fun askAgain(ctx: Context) { sp(ctx).edit().remove("no").apply(); byHand = true }
    /** The person asked for this very source, or for the link itself. */
    @Volatile private var byHand = false

    /** What its player takes as an address: a link, or a torrent in the app's own writing; null: a web page, one that wants headers of its own, or a link longer than it keeps. */
    internal fun address(url: String, hash: String, file: Int?, trackers: List<String>, headers: Boolean): String? = when {
        url.isNotBlank() -> url.takeIf { !headers && it.length < 4096 }
        hash.isNotBlank() -> "p2p://$hash/${file ?: ""}?" + trackers.take(12).joinToString("&") { "tr=" + java.net.URLEncoder.encode(it, "UTF-8") }
        else -> null
    }
    fun address(src: Search.Source): String? = src.json.let { j ->
        val from = j.optJSONArray("sources")
        address(j.optString("url"), j.optString("infoHash"), j.optInt("fileIdx", -1).takeIf { it >= 0 },
            (0 until (from?.length() ?: 0)).map { from!!.optString(it) }.filter { it.startsWith("tracker:") }.map { it.removePrefix("tracker:") },
            (j.optJSONObject("behaviorHints")?.optJSONObject("proxyHeaders")?.optJSONObject("request")?.length() ?: 0) > 0)
    }

    private var job: kotlinx.coroutines.Job? = null
    private var startedAt = 0L

    /** Starts a title there: [src] itself, or (null) what the app picks. [id]: the film, or "tt…:2:4". Where that can't be, its own link, which does what it can. */
    fun play(ctx: Context, item: HeroItem, id: String, src: Search.Source?) {
        val app = ctx.applicationContext as GlassApp
        fun own() { runCatching { app.startActivity(NuvioLaunch.originLink(item, id)) }.onFailure { NuvioLaunch.openIn(app, "origin", item) } }
        val chosen = byHand; byHand = false
        // (Where Android lets nothing come over another app from here, its digits and the pad can't be seen together: not asked for on the way to a film.)
        if (declined(app) || !linked(app) && !chosen && !NuvioLaunch.startsFromBehind(app)) { own(); return }
        // (Asked while the app comes up.)
        val place = if (src != null) null else CompletableDeferred<Pair<String, Int>?>().also { d -> Bg.io("origin-place") { d.complete(placeOf(app, item, id)) } }
        go(app, { own() }) { line ->
            val url = src?.let { address(it) }
            if (src != null && url == null) return@go false
            // (Its own pick starts at the very place said, 0 being the start, and from there on that is the title's place: where it isn't known, its own link goes on from the app's.)
            val (vid, from) = if (place == null) id to 0 else withTimeoutOrNull(6_000) { place.await() } ?: return@go false
            val at = vid.split(':')
            val meta = JSONObject().put("type", if (at.size == 3) "series" else "movie").put("id", at[0]).put("vid", vid)
                .put("poster", item.poster).put("background", item.background).put("logo", item.logo)
            if (at.size == 3) meta.put("season", at[1].toIntOrNull() ?: 0).put("episode", at[2].toIntOrNull() ?: 0)
            // (A source: 0 is where the account has the title.)
            fun ask() = if (url != null) line.say("play", "title" to item.name, "url" to url, "pos" to 0, "meta" to meta)
                else line.say("playbest", "title" to item.name, "pos" to from, "meta" to meta)
            ask()
            // (What it is doing, as it says it about once a second: gone before it took the title, nothing would start.)
            // (None that suits among its own: it says so itself on its screen.)
            val said = line.heard(10_000) { it.optString("t") == "error" || it.optString("s") in setOf("loading", "choosing", "playing") || url == null && it.optString("s") == "error" }
            Glog.i("Stremio Origin: " + (if (src != null) "the source" else "its own pick, from $from s") + " → " + (said?.let { m -> m.optString("s").ifBlank { m.optString("msg").take(40) } } ?: "no answer"))
            // (With another film paused in it, it once gave up a file that plays well, as a decoder wasn't free in time. With its own pick it goes on to the next by itself.)
            if (url != null && said?.optString("t") == "state" && line.heard(30_000) { it.optString("s") !in setOf("", "loading") }?.optString("s") == "error") {
                Glog.i("Stremio Origin: it gave the source up, asked once more")
                ask(); line.heard(5_000) { it.optString("s") == "loading" }
            }
            said?.optString("t") == "state"
        }
    }

    private fun placeOf(app: GlassApp, item: HeroItem, id: String): Pair<String, Int>? {
        val imdb = id.substringBefore(':'); val stremio = app.cw.stremio
        val account = if (!stremio.connected) null else runCatching { stremio.placeOf(imdb) ?: ("" to 0) }.onFailure { Glog.w("Stremio: a title's place", it) }.getOrNull()
        return place(id, Search.videoId(item) != null, account, Channels.standing(imdb)?.let { it.episode to it.secs })
    }
    /**
     * Where its own pick is to start: the film or episode, and how far into it in seconds. [sure]: [id]'s episode is the one in progress, not just the first.
     * [account]: what the person's Stremio account is at, as [Stremio.placeOf] ("" to 0: nothing). [card]: the episode and seconds of the app's own card. null: neither knows.
     */
    internal fun place(id: String, sure: Boolean, account: Pair<String, Int>?, card: Pair<String, Int>?): Pair<String, Int>? {
        val film = ':' !in id
        val vid = if (film || sure) id else account?.first?.takeIf { it.startsWith(id.substringBefore(':') + ":") } ?: id
        val there = account?.let { (v, secs) -> if (film || v == vid) secs else 0 }
        val here = card?.takeIf { (e, _) -> film || e == vid.split(':').let { "S${it[1]} · E${it[2]}" } }?.second
        return (there?.takeIf { it > 0 } ?: here ?: there)?.let { vid to it }
    }

    /** Settings: links it, once, and comes back. */
    fun link(ctx: Context) { val app = ctx.applicationContext as GlassApp; askAgain(app); byHand = false; go(app, {}) { Search.back(app); toast(app, "Stremio Origin is linked"); true } }

    /** Where the person is meanwhile: [left], once they have gone from the app again: back to Glassio, on to another app (which the Home button service tells), or the TV is off. */
    private class Watch(private val app: GlassApp) {
        private var away = false; private var there = false
        fun left(): Boolean {
            val glassio = KeyHub.glassioInFront; val pkg = KeyHub.frontPackage
            if (!glassio) away = true
            if (pkg == NuvioLaunch.ORIGIN_PKG) there = true
            return away && glassio || there && pkg != NuvioLaunch.ORIGIN_PKG && app.apps.apps.value.any { it.pkg == pkg } ||
                app.getSystemService(android.os.PowerManager::class.java)?.isInteractive == false
        }
    }

    /** Opens the app, makes itself known to it, and does [what]; [orElse] when that failed and the person is still there. */
    private fun go(app: GlassApp, orElse: () -> Unit, what: suspend (Line) -> Boolean) {
        // (OK pressed twice.)
        val now = android.os.SystemClock.uptimeMillis(); if (job?.isActive == true && now - startedAt < 2_500) return
        startedAt = now; job?.cancel()
        // (Said while Glassio is still in front: over another app the TV shows no message of it without the service.)
        if (HomeKeyService.instance == null && !linked(app)) toast(app, "Remember the four digits it shows, press Home and type them in Glassio")
        job = Bg.io("origin") {
            val lines = ArrayList<Line>(); val watch = Watch(app)
            val done = try {
                front(app)
                connect(lines, watch)?.let { known(app, it) { connect(lines, watch) } }?.takeIf { !watch.left() }?.let { what(it) } ?: false
            } finally { lines.forEach { it.close() } }
            // (Gone on to something else meanwhile: nothing comes over it.)
            if (!done) { delay(300); if (!KeyHub.glassioInFront && !watch.left()) withContext(Dispatchers.Main) { orElse() } }
        }
    }

    /** In front, told that a title follows (it starts no trailer of its own). */
    private suspend fun front(app: GlassApp) = withContext(Dispatchers.Main) {
        runCatching { app.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("stremioorigin://open?cast=1")).setPackage(NuvioLaunch.ORIGIN_PKG)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)) }.onFailure { Glog.w("Stremio Origin", it) }
    }

    /** Started from nothing, it takes some seconds until its receiver is there. It stands still while another app is in front. */
    private suspend fun connect(lines: MutableList<Line>, watch: Watch): Line? {
        val until = android.os.SystemClock.uptimeMillis() + 20_000
        while (android.os.SystemClock.uptimeMillis() < until) {
            val l = Line().also { lines += it }
            if (l.up()) return l
            if (watch.left()) return null
            delay(350)
        }
        Glog.w("Stremio Origin: its receiver didn't answer"); return null
    }

    /** [first], once the app knows who speaks; an app that doesn't (any more) shows its digits first, on a line made [again]. */
    private suspend fun known(app: GlassApp, first: Line, again: suspend () -> Line?): Line? {
        suspend fun hello(l: Line): String? { l.say("hello", "token" to token(app).orEmpty(), "name" to "Glassio"); return l.heard(8_000) { it.optString("t") in setOf("ready", "denied") }?.optString("t") }
        var line = first
        if (linked(app)) {
            when (hello(line)) { "ready" -> return line; "denied" -> {}; else -> return null }
            // (Its data was cleared: it let go of us, and of the line.)
            sp(app).edit().remove("token").apply(); rev.intValue++; line = again() ?: return null
        }
        return line.takeIf { pair(app, it) && hello(it) == "ready" }
    }

    /** The digits it shows at the top of the screen, typed on a pad under them; without the Home button service, in Glassio. */
    private suspend fun pair(app: GlassApp, line: Line): Boolean {
        line.say("pair")
        // (Three wrong ones, and it takes none for a minute.)
        if (line.heard(700) { it.optString("t") == "error" } != null) {
            toast(app, "Stremio Origin takes no code now: try again in a minute")
            return false
        }
        val done = CompletableDeferred<Boolean>(); val svc = HomeKeyService.instance
        try {
            withContext(Dispatchers.Main) {
                PinUi.show(PinUi.Ask("Link Stremio Origin", "Type the four digits it shows at the top of the screen, only this once", check = { code -> runBlocking { typed(app, line, code, done) } },
                    onCancel = { sp(app).edit().putBoolean("no", true).apply(); done.complete(false) }) { done.complete(true) })
                if (svc != null) WidgetsOverlay.open(svc, pad = true)
            }
            // (They are good for two minutes. The pad over the app closed by something else, Home or the screen going off: not this time, and the next one asks again.)
            return withTimeoutOrNull(115_000) { while (!done.isCompleted) { delay(60); if (svc != null && !WidgetsOverlay.showing) done.complete(false) }; done.await() } ?: false
        } finally { withContext(NonCancellable + Dispatchers.Main) { WidgetsOverlay.close(); PinUi.close() } }
    }

    private suspend fun typed(app: GlassApp, line: Line, code: String, done: CompletableDeferred<Boolean>): ProfilePin.Result {
        // (It stands still while Glassio is in front, and answers once it is back.)
        if (KeyHub.glassioInFront) front(app)
        line.say("pair", "code" to code)
        val a = line.heard(10_000) { it.optString("t") in setOf("paired", "error") }
        val t = a?.optString("token").orEmpty()
        return when {
            t.isNotBlank() -> { sp(app).edit().putString("token", t).remove("no").apply(); rev.intValue++; Glog.i("Stremio Origin: linked"); ProfilePin.Result.Ok }
            // (Three wrong ones: these digits are gone, and the next ones are shown a minute later.)
            a?.optString("msg") == "locked" -> {
                toast(app, "Stremio Origin takes no code now: try again in a minute")
                done.complete(false); ProfilePin.Result.Wrong
            }
            else -> ProfilePin.Result.Wrong
        }
    }

    /** One connection to its receiver: messages as JSON, named by "t". */
    private class Line : WebSocketListener() {
        private val heard = Channel<JSONObject>(Channel.UNLIMITED)
        private val opened = CompletableDeferred<Boolean>()
        @Volatile private var isUp = false
        private val ws = Net.ok.newWebSocket(Request.Builder().url("ws://127.0.0.1:8765/").build(), this)
        override fun onOpen(webSocket: WebSocket, response: Response) { isUp = true; opened.complete(true) }
        override fun onMessage(webSocket: WebSocket, text: String) { runCatching { heard.trySend(JSONObject(text)) } }
        override fun onClosing(webSocket: WebSocket, code: Int, reason: String) { webSocket.close(1000, null); heard.close() }
        override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) { opened.complete(false); heard.close() }
        suspend fun up(): Boolean = (withTimeoutOrNull(3_000) { opened.await() } ?: false).also { if (!it) ws.cancel() }
        fun say(t: String, vararg more: Pair<String, Any>) { ws.send(JSONObject().put("t", t).apply { more.forEach { (k, v) -> put(k, v) } }.toString()) }
        /** The next message that [is] one waited for; null: it didn't come in [ms]. */
        suspend fun heard(ms: Long, isIt: (JSONObject) -> Boolean): JSONObject? = withTimeoutOrNull(ms) { for (m in heard) if (isIt(m)) return@withTimeoutOrNull m; null }
        fun close() { if (isUp) ws.close(1000, null) else ws.cancel() }
    }
}
