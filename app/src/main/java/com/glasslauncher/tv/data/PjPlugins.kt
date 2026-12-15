package com.glasslauncher.tv.data

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.os.IBinder
import android.os.Parcel
import com.glasslauncher.tv.GlassApp
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/**
 * Wallpaper plugins made for Projectivy Launcher (his ask 2026-12-12): Glassio as their host. A plugin is an app with
 * an exported service answering the action [ACTION] over Projectivy's published interface
 * (github.com/spocky/projectivy-plugin-wallpaper-provider, Apache-2.0; `IWallpaperProviderService`: `getWallpapers(Event)`
 * is its first method). None of that project's classes are compiled in: the call is written by hand as the interface
 * puts it on the wire (as other open launchers do), which is the same for the old and the new plugins:
 *  - asked: the interface's name, 1 (an event follows), 1 (`TimeElapsed`: "the time for another wallpaper");
 *  - answered: how many, then for each a 1 and `uri, type, displayMode, title, source, author, actionUri`.
 * A plugin's pictures (types 0 image and 1 drawable) are a source of Photos (`photoSource` = "pj:<its id>"); its videos
 * (type 4) a collection of the video library (the same key in `saverSources`). Animated drawables, Lottie files and plain
 * colours are left out. What doesn't work here, and can't: a plugin that only answers Projectivy itself (it checks who
 * asks) or gives its files to Projectivy's package alone; and events about cards or the song (only the timed one is sent).
 */
object PjPlugins {
    const val ACTION = "tv.projectivy.plugin.WALLPAPER_PROVIDER"
    private const val DESC = "tv.projectivy.plugin.wallpaperprovider.api.IWallpaperProviderService"
    const val PREFIX = "pj:"

    class Plugin(val pkg: String, val cls: String, val id: String, val name: String, val settings: ComponentName?, val cacheMs: Long, val perm: String? = null) { val key get() = PREFIX + id }
    /** [action]: what the plugin opens for this wallpaper (a web address or an `intent:` line), or "". */
    class Wall(val uri: String, val type: Int, val title: String, val source: String, val author: String, val action: String = "")

    // What each plugin was last seen to give ("p" pictures, "v" videos, "pv" both; nothing: not asked yet), kept across
    // starts: a plugin of videos is offered among the video collections and not as a source of photos, and the other
    // way round (AerialViews+ gives videos only and stood under Photos, where it showed nothing: his report).
    private fun kinds(ctx: Context) = ctx.applicationContext.getSharedPreferences("pj_kinds", 0)
    fun kind(ctx: Context, key: String): String = kinds(ctx).getString(key, "").orEmpty()
    fun givesPhotos(ctx: Context, key: String) = kind(ctx, key).let { it.isEmpty() || 'p' in it }
    fun givesVideos(ctx: Context, key: String) = kind(ctx, key).let { it.isEmpty() || 'v' in it }
    private fun noteKind(ctx: Context, key: String, walls: List<Wall>) {
        if (walls.isEmpty()) return
        val k = (if (walls.any { it.type == 0 || it.type == 1 || it.type == 5 }) "p" else "") + (if (walls.any { it.type == 4 }) "v" else "")
        if (k.isNotEmpty() && k != kind(ctx, key)) { kinds(ctx).edit().putString(key, k).apply(); listed = null; rev.incrementAndGet() }
    }
    private val learning = java.util.concurrent.ConcurrentHashMap.newKeySet<String>()
    /** Asks, in the background and once a run, each plugin whose kind isn't known yet (a new install), so the lists place it right. */
    fun learn(ctx: Context) {
        val todo = list(ctx).filter { kind(ctx, it.key).isEmpty() && learning.add(it.key) }
        if (todo.isEmpty()) return
        Bg.io("glass-plugins-learn") { todo.forEach { p -> runCatching { wallpapers(ctx, p) }.onFailure { Glog.w("Plugins: ${p.pkg}: ${it.message}") } } }
    }

    @Volatile private var listed: Pair<Long, List<Plugin>>? = null
    /** The plugins installed on this TV (asked of the system at most every five seconds: Settings' rows read it while drawing). */
    fun list(ctx: Context): List<Plugin> {
        listed?.takeIf { android.os.SystemClock.elapsedRealtime() - it.first < 5_000 }?.let { return it.second }
        return listNow(ctx).also { listed = android.os.SystemClock.elapsedRealtime() to it }
    }
    private fun listNow(ctx: Context): List<Plugin> = runCatching {
        val pm = ctx.packageManager
        @Suppress("DEPRECATION")
        pm.queryIntentServices(Intent(ACTION), android.content.pm.PackageManager.GET_META_DATA).mapNotNull { r ->
            val si = r.serviceInfo ?: return@mapNotNull null
            if (!si.exported || si.packageName == ctx.packageName) return@mapNotNull null
            val md = si.metaData ?: android.os.Bundle.EMPTY
            // (A value may be written out or point to the plugin's own strings: the bundle gives the value either way,
            // but an id read as a number is a reference nobody resolved.)
            @Suppress("DEPRECATION") fun text(k: String) = md.get(k)?.toString()?.trim().orEmpty()
            val uuid = text("uuid").takeIf { it.length >= 8 } ?: (si.packageName + "/" + si.name)
            val name = text("name").ifBlank { runCatching { si.loadLabel(pm).toString() }.getOrDefault("") }.ifBlank { si.packageName }
            val act = (text("settingsActivity").ifBlank { text("mainActivity") }).takeIf { it.isNotBlank() }?.let { if (it.startsWith(".")) si.packageName + it else it }
            @Suppress("DEPRECATION") val cache = (md.get("itemsCacheDurationMillis") as? Number)?.toLong() ?: 3_600_000L
            Plugin(si.packageName, si.name, uuid, name, act?.let { ComponentName(si.packageName, it) }, cache.coerceIn(10 * 60_000L, 24 * 3_600_000L), si.permission?.takeIf { it.isNotBlank() })
        }.distinctBy { it.id }.sortedBy { it.name.lowercase() }
    }.onFailure { Glog.w("Plugins: the list", it) }.getOrDefault(emptyList())

    fun byKey(ctx: Context, key: String): Plugin? = list(ctx).firstOrNull { it.key == key }
    fun nameOf(ctx: Context, key: String): String? = byKey(ctx, key)?.name

    /** A plugin's settings screen (its own activity), else the app itself. False when nothing opened. */
    fun openSettings(ctx: Context, p: Plugin): Boolean {
        val i = p.settings?.let { Intent().setComponent(it) } ?: ctx.packageManager.getLeanbackLaunchIntentForPackage(p.pkg) ?: ctx.packageManager.getLaunchIntentForPackage(p.pkg) ?: return false
        return runCatching { ctx.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.onFailure { Glog.w("Plugins: opening ${p.pkg}'s settings (${it.javaClass.simpleName})") }.isSuccess
    }

    private class Kept(val at: Long, val walls: List<Wall>)
    private val kept = java.util.concurrent.ConcurrentHashMap<String, Kept>()
    private val pool by lazy { Executors.newCachedThreadPool { r -> Thread(r, "glass-plugin").apply { isDaemon = true; priority = Thread.MIN_PRIORITY + 1 } } }
    /** Forgets what a plugin answered (its settings were opened: the next asking is new). */
    fun forget(key: String) { kept[key]?.let { kept[key] = Kept(0, it.walls) }; failed.remove(key); fails.remove(key) }
    private val fails = java.util.concurrent.ConcurrentHashMap<String, Int>()
    private val failed = java.util.concurrent.ConcurrentHashMap<String, Pair<Long, String>>()
    /** Goes up when a plugin should be asked anew (its settings were open): Photos reads its list again. */
    val rev = java.util.concurrent.atomic.AtomicInteger()
    @Volatile private var settingsOpen: String? = null
    /** A plugin's settings screen was opened from Glassio: when Glassio is back in front its pictures are asked anew. */
    fun settingsOpened(key: String) { settingsOpen = key }
    /** The action a plugin broadcasts when its wallpapers changed, and the extra with its id (Projectivy's contract). */
    const val UPDATED = "tv.projectivy.plugin.action.WALLPAPER_PROVIDER_UPDATED"
    private const val UPDATED_ID = "tv.projectivy.plugin.extra.PROVIDER_ID"
    private val refreshedAt = java.util.concurrent.ConcurrentHashMap<String, Long>()
    /**
     * A plugin says its wallpapers changed (its settings, new titles): its list is asked anew, for the photos and for the
     * videos. Any app can send this, so it does nothing but that, for a plugin that is in use, at most every ten seconds.
     * (A plugin that sends it to Projectivy's package alone never reaches Glassio: then its own keeping time counts.)
     */
    fun updated(app: GlassApp, i: Intent) {
        val key = PREFIX + (i.getStringExtra(UPDATED_ID)?.takeIf { it.length in 1..200 } ?: return)
        val st = app.settings
        if (st.photoSource != key && st.saverPhotoSource != key && key !in st.saverSources) return
        val now = android.os.SystemClock.elapsedRealtime()
        if (now - (refreshedAt[key] ?: -60_000L) < 10_000) return
        refreshedAt[key] = now
        forget(key); rev.incrementAndGet()
        if (key in st.saverSources) android.os.Handler(android.os.Looper.getMainLooper()).post { com.glasslauncher.tv.ui.CustomBackground.listRev.intValue++ }
        Glog.i("Plugins: a plugin says its wallpapers changed; asked anew")
    }
    fun resumed(ctx: Context? = null) {
        val k = settingsOpen ?: return; settingsOpen = null; forget(k); rev.incrementAndGet()
        // (Its settings may have turned it from pictures to videos or back: what it gives is learnt again.)
        if (ctx != null) list(ctx).firstOrNull { it.key == k }?.let { p -> Bg.io("glass-plugins-learn") { runCatching { wallpapers(ctx, p) } } }
    }
    /** Blocking: [work] on a thread of its own, given up after [seconds] (a plugin's file that never ends). */
    fun <T> timed(seconds: Long, work: () -> T): T = pool.submit<T> { work() }.let { f ->
        try { f.get(seconds, TimeUnit.SECONDS) }
        catch (e: java.util.concurrent.TimeoutException) { f.cancel(true); error("the plugin took too long") }
        catch (e: java.util.concurrent.ExecutionException) { throw e.cause ?: e }
    }

    /**
     * Blocking, never on the main thread. What the plugin offers now: asked again once its own keeping time has passed
     * (an hour when it names none), the first 100 as Projectivy takes them. An error says why in plain words.
     */
    fun wallpapers(ctx: Context, p: Plugin): List<Wall> {
        val now0 = android.os.SystemClock.elapsedRealtime()
        kept[p.key]?.takeIf { it.at > 0 && now0 - it.at < p.cacheMs && it.walls.isNotEmpty() }?.let { return it.walls }
        // (A plugin that just failed or hung isn't asked again for three minutes: every list of videos would wait on it.
        // What it gave last is used meanwhile.)
        // (Longer each time it fails again, up to an hour: one that can never be started was tried and logged every three minutes.)
        val wait = 180_000L shl ((fails[p.key] ?: 1) - 1).coerceIn(0, 5)
        failed[p.key]?.takeIf { now0 - it.first < minOf(wait, 3_600_000L) }?.let { f -> kept[p.key]?.walls?.takeIf { it.isNotEmpty() }?.let { return it }; error(f.second) }
        try { return askPlugin(ctx, p).also { failed.remove(p.key); fails.remove(p.key) } }
        catch (e: Exception) {
            failed[p.key] = android.os.SystemClock.elapsedRealtime() to (e.message ?: "The plugin failed")
            fails.merge(p.key, 1) { a, b -> a + b }
            kept[p.key]?.walls?.takeIf { it.isNotEmpty() }?.let { Glog.w("Plugins: ${p.pkg}: ${e.message}; its last answer is used"); return it }
            throw e
        }
    }

    private fun askPlugin(ctx: Context, p: Plugin): List<Wall> {
        val bound = CountDownLatch(1)
        var binder: IBinder? = null
        val conn = object : ServiceConnection {
            override fun onServiceConnected(n: ComponentName?, b: IBinder?) { binder = b; bound.countDown() }
            override fun onServiceDisconnected(n: ComponentName?) {}
            override fun onNullBinding(n: ComponentName?) { bound.countDown() }
        }
        // (A service kept behind a permission Glassio doesn't hold can't be bound: said as it is, not as "couldn't be started".)
        val locked = p.perm != null && ctx.checkSelfPermission(p.perm) != android.content.pm.PackageManager.PERMISSION_GRANTED
        val bind = if (locked) Result.failure(SecurityException(p.perm)) else runCatching { ctx.bindService(Intent(ACTION).setComponent(ComponentName(p.pkg, p.cls)), conn, Context.BIND_AUTO_CREATE) }
        val ok = bind.getOrDefault(false)
        try {
            if (bind.exceptionOrNull() is SecurityException) error("This plugin only answers Projectivy itself")
            if (!ok) Glog.w("Plugins: ${p.pkg} not bound (${bind.exceptionOrNull()?.javaClass?.simpleName ?: "the system said no"}${p.perm?.let { ", behind a permission" }.orEmpty()})")
            check(ok) { "The plugin couldn't be started" }
            bound.await(10, TimeUnit.SECONDS)
            val b = binder ?: error("The plugin didn't answer")
            // (A plugin may fetch from the internet inside the call: on a thread of its own, given up after 40 seconds.)
            val walls = pool.submit<List<Wall>> { ask(b) }.let { f ->
                try { f.get(40, TimeUnit.SECONDS) }
                catch (e: java.util.concurrent.TimeoutException) { f.cancel(true); error("The plugin took too long") }
                catch (e: java.util.concurrent.ExecutionException) {
                    error(if (e.cause is SecurityException) "This plugin only answers Projectivy itself" else "The plugin failed: " + (e.cause?.javaClass?.simpleName ?: "error"))
                }
            }
            Glog.i("Plugins: ${p.pkg} gave ${walls.size} (${walls.groupingBy { it.type }.eachCount().entries.joinToString { "type ${it.key} ×${it.value}" }})")
            kept[p.key] = Kept(android.os.SystemClock.elapsedRealtime(), walls)
            noteKind(ctx, p.key, walls)
            return walls
        } finally { runCatching { ctx.unbindService(conn) } }
    }

    private fun ask(b: IBinder): List<Wall> {
        val data = Parcel.obtain(); val reply = Parcel.obtain()
        try {
            data.writeInterfaceToken(DESC)
            data.writeInt(1)   // an event follows
            data.writeInt(1)   // TimeElapsed
            check(b.transact(IBinder.FIRST_CALL_TRANSACTION, data, reply, 0)) { "not understood" }
            reply.readException()
            val n = reply.readInt()
            val out = ArrayList<Wall>()
            for (i in 0 until n.coerceAtMost(2000)) {
                if (reply.readInt() == 0) continue
                val uri = reply.readString().orEmpty(); val type = reply.readInt(); reply.readInt()
                val title = reply.readString().orEmpty(); val source = reply.readString().orEmpty(); val author = reply.readString().orEmpty(); val action = reply.readString().orEmpty()
                if (uri.isNotBlank() && out.size < 100) out += Wall(uri, type, title, source, author, action)
            }
            return out
        } finally { data.recycle(); reply.recycle() }
    }

    private fun credit(p: Plugin, w: Wall) = listOf(w.author, w.source).filter { it.isNotBlank() }.distinct().joinToString(" · ").ifBlank { p.name }

    /** Blocking. The plugin's pictures, for Photos. */
    fun photos(app: GlassApp, key: String): List<Photos.Photo> {
        val p = byKey(app, key) ?: error("That plugin isn't installed any more")
        // (Pictures and drawables; a plain colour, type 5, becomes a picture of that colour: "color:<its text>".)
        val l = wallpapers(app, p).filter { it.type == 0 || it.type == 1 || it.type == 5 }.map {
            Photos.Photo(if (it.type == 5) "color:" + it.uri.trim() else it.uri, it.title, credit(p, it), it.action, it.source.takeIf { s -> s.startsWith("http") }.orEmpty()) }
        if (l.isEmpty()) error(if (kept[p.key]?.walls?.any { it.type == 4 } == true) I18n.say("{n} gives videos, not pictures: turn it on under Videos → Collections", p.name) else I18n.say("{n} gave no pictures", p.name))
        return l
    }

    /** What the plugin opens for a wallpaper: a web address or an `intent:` line. False when nothing took it. */
    fun open(app: GlassApp, action: String): Boolean = runCatching {
        val i = Intent.parseUri(action, Intent.URI_INTENT_SCHEME)
        // (An intent written by another app, started as Glassio: nothing hidden behind a selector, no file or installer
        // handed over, and only an exported screen of another app: never one of Glassio's own, or carrying a file grant.)
        i.selector = null; i.clipData = null
        check(i.component?.packageName != app.packageName && i.`package` != app.packageName) { "its own" }
        check(i.scheme != "file" && i.scheme != "content" && i.type?.contains("package-archive") != true) { "a file" }
        val to = app.packageManager.resolveActivity(i, 0)?.activityInfo ?: error("nothing opens it")
        check(to.packageName != app.packageName && to.exported) { "not open to others" }
        i.flags = i.flags and (Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION or Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION or Intent.FLAG_GRANT_PREFIX_URI_PERMISSION).inv()
        app.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }.onFailure { Glog.w("Plugins: the wallpaper's action didn't open (${it.javaClass.simpleName})"); android.os.Handler(android.os.Looper.getMainLooper()).post { com.glasslauncher.tv.ui.toast(app, "Nothing on this TV opens that") } }.isSuccess

    /** A title's kind and TMDB number from its page's address ("…themoviedb.org/movie/603", "/tv/1399"). */
    fun tmdbOf(link: String): Pair<String, String>? = Regex("themoviedb\\.org/(movie|tv)/(\\d+)").find(link)?.let { m -> (if (m.groupValues[1] == "movie") "movie" else "series") to m.groupValues[2] }

    private val items = java.util.concurrent.ConcurrentHashMap<String, HeroItem>()
    /** The title already worked out for [link], or null. */
    fun itemOf(link: String): HeroItem? = items[link]
    /**
     * Blocking. The title a plugin's picture is of, as Glassio's own titles are (name, poster, year, IMDb id), from its TMDB
     * page; kept while Glassio runs. Null: no TMDB page, no TMDB token, or TMDB has no IMDb id for it.
     */
    fun item(app: GlassApp, link: String, fallbackName: String): HeroItem? {
        items[link]?.let { return it }
        val (type, id) = tmdbOf(link) ?: return null
        if (app.settings.tmdbToken.isBlank()) return null
        val kind = if (type == "movie") "movie" else "tv"
        val m = runCatching { app.http.json("https://api.themoviedb.org/3/$kind/$id?language=" + I18n.lang, 7L * 24 * 3600_000, app.settings.tmdbToken) }.getOrNull() ?: org.json.JSONObject()
        fun pic(k: String, size: String) = m.optString(k).takeIf { it.startsWith("/") }?.let { "https://image.tmdb.org/t/p/$size$it" }.orEmpty()
        val raw = HeroItem("$type:tmdb:$id", "tmdb:$id", type, m.optString("title").ifBlank { m.optString("name") }.ifBlank { fallbackName }, pic("poster_path", "w342"), pic("backdrop_path", "w1280"), "",
            m.optString("overview"), m.optDouble("vote_average", 0.0).takeIf { it > 0 }?.let { "%.1f".format(java.util.Locale.US, it) }.orEmpty(),
            m.optString("release_date").ifBlank { m.optString("first_air_date") }.take(4), emptyList(), "")
        return runCatching { Search.resolve(app.http, app.settings, raw) }.getOrNull()?.also { items[link] = it }
    }

    /** The picture's title, opened as any title is in Glassio (the app chosen for titles; *Play opens the streaming app* counts). */
    fun openTitle(app: GlassApp, p: Photos.Photo) {
        val (type, id) = tmdbOf(p.link) ?: return
        Bg.io("glass-plugin-open") {
            val item = runCatching { Search.resolve(app.http, app.settings, HeroItem("$type:tmdb:$id", "tmdb:$id", type, p.title, "", "", "", "", "", "", emptyList(), "")) }.getOrNull()
            android.os.Handler(android.os.Looper.getMainLooper()).post {
                if (item == null) com.glasslauncher.tv.ui.toast(app, I18n.say("{n} can't be opened: it has no IMDb number", p.title))
                else NuvioLaunch.open(app, app.settings, app.http, item)
            }
        }
    }

    /** Blocking. The plugins' videos that are turned on among the collections ([Settings.saverSources] holds their keys). */
    fun videos(app: GlassApp): List<com.glasslauncher.tv.saver.AerialSource.Video> {
        val on = app.settings.saverSources.filter { it.startsWith(PREFIX) }
        if (on.isEmpty()) return emptyList()
        val all = list(app)
        return on.flatMap { key ->
            val p = all.firstOrNull { it.key == key } ?: return@flatMap emptyList()
            runCatching { wallpapers(app, p) }.onFailure { Glog.w("Plugins: ${p.pkg}: ${it.message}") }.getOrDefault(emptyList()).filter { it.type == 4 }.map { w ->
                com.glasslauncher.tv.saver.AerialSource.Video(key + ":" + w.uri.hashCode().toUInt().toString(16), listOf(w.title.ifBlank { p.name }, credit(p, w)).distinct().joinToString(" · "),
                    "plugin", mapOf("1080-H264" to w.uri), "")
            }
        }
    }
}
