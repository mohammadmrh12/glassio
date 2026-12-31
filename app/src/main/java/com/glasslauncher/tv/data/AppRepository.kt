package com.glasslauncher.tv.data

import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.Drawable
import android.util.LruCache
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.withContext

data class AppEntry(val pkg: String, val label: String, val component: ComponentName, val leanback: Boolean)

/**
 * An app's picture for its tile. [onLight] (white lettering turned dark, for a light plate: *Black on white*) is made
 * the first time it is drawn: made for every see-through icon up front, it doubled their memory on every other theme.
 */
data class Art(val bmp: ImageBitmap, val transparent: Boolean, val light: Boolean = false, private val makeOnLight: (() -> ImageBitmap)? = null) {
    val onLight: ImageBitmap by lazy { makeOnLight?.invoke() ?: bmp }
}

/** [pkg] after [first], the first icon that shows. What is in [saved] and not here now (an input the TV hasn't named yet at the start) keeps its place. */
internal fun nearFront(saved: List<String>, all: List<String>, first: String?, pkg: String): List<String> =
    (saved + all).distinct().filter { it != pkg }.toMutableList().apply { add(indexOf(first) + 1, pkg) }

class AppRepository(private val ctx: Context, private val settings: Settings, private val packs: IconPacks, private val icons: IconStore) {
    private val pm: PackageManager = ctx.packageManager
    private val _apps = MutableStateFlow<List<AppEntry>>(emptyList())
    val apps: StateFlow<List<AppEntry>> = _apps

    /** A new install's dock, the owner's own order: these first, the rest by name. ("input:": every input of the TV.) */
    private val order by lazy { listOf(NuvioLaunch.LEGACY_PKG, NuvioLaunch.OFFICIAL_PKG, NuvioLaunch.OFFICIAL_PLAY_PKG, NuvioLaunch.ARC_PKG, NuvioLaunch.RESHAPED_PKG, NuvioLaunch.ONE_PKG, NuvioLaunch.IPTV_PKG, NuvioLaunch.NUVIOFY_PKG) +
        Search.YOUTUBE_APPS + listOf("com.google.android.apps.youtube.unplugged",
            com.glasslauncher.tv.ui.WidgetsUi.DOCK_PKG, com.glasslauncher.tv.ui.MusicUi.DOCK_PKG, com.glasslauncher.tv.ui.SearchUi.DOCK_PKG, com.glasslauncher.tv.ui.StoreUi.DOCK_PKG, Inputs.DOCK_PKG, Inputs.PREFIX,
            "com.android.vending", "com.google.android.videos", "com.apple.atve.androidtv.appletv", "com.netflix.ninja", "com.disney.disneyplus", "com.amazon.amazonvideo.livingroom",
            NuvioLaunch.STREMIO_PKG, NuvioLaunch.ORIGIN_PKG, "net.mbc.shahidTV", "com.spotify.tv.android", "com.soundcloud.android") }
    /** The order of before 6.3, for a TV that had Glassio then ([Settings.fromBefore]). */
    private val preferred = listOf(
        "space.nuvio.nativelegacy", "com.nuvio.tv", "com.nuvio.app", "com.nuvio.tv.test", "com.nuvioreshaped.tv", "com.apple.atve.androidtv.appletv",
        "com.google.android.youtube.tv", "com.google.android.apps.youtube.unplugged",
        "com.netflix.ninja", "com.disney.disneyplus", "com.amazon.amazonvideo.livingroom",
        "com.google.android.videos", "com.android.vending", com.glasslauncher.tv.ui.StoreUi.DOCK_PKG,
    )

    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(c: Context?, i: Intent?) { reload() }
    }

    /**
     * Asks for the list again, read by one worker (asks that come while it reads make one more read). Reading every
     * app's name opens each app's resources: on a Fire TV (#89) an install's broadcasts held the main thread 5 s.
     */
    private val asks = kotlinx.coroutines.channels.Channel<Unit>(kotlinx.coroutines.channels.Channel.CONFLATED)

    fun start() {
        // The list kept from the last run first (#91: reading every app's name at the start held a TV's main thread 5 s),
        // then read again in the background. Only with none kept (the very first start) is it read here.
        val kept = readKept()
        if (kept.isEmpty()) {
            // (Read on a worker; the start waits for it a little over a second at most, then goes on with an empty dock
            // that fills as soon as the reading ends: on a slow TV it held the first start for 5 s, #128.)
            val done = java.util.concurrent.CountDownLatch(1)
            Thread({ runCatching { reloadNow() }.onFailure { Glog.w("Apps: first reading", it) }; done.countDown() }, "glass-apps-first").start()
            if (!done.await(1200, java.util.concurrent.TimeUnit.MILLISECONDS)) Glog.i("Apps: still being read, the dock fills when they are")
        } else {
            val found = linkedMapOf<String, AppEntry>(); kept.forEach { found[it.pkg] = it }
            publish(found)
            Glog.i("Apps: ${kept.size} from the last run, read again in the background")
            asks.trySend(Unit)
        }
        Bg.io("glass-apps") { for (a in asks) reloadNow() }
        val f = IntentFilter().apply {
            addAction(Intent.ACTION_PACKAGE_ADDED); addAction(Intent.ACTION_PACKAGE_REMOVED)
            addAction(Intent.ACTION_PACKAGE_CHANGED); addDataScheme("package")
        }
        runCatching { ctx.registerReceiver(receiver, f) }.onFailure { Glog.w("Apps: following installs", it) }
    }

    /** Reads the apps again: off the main thread when asked from it (the list follows a moment later), else at once. */
    fun reload() {
        if (android.os.Looper.myLooper() == android.os.Looper.getMainLooper()) asks.trySend(Unit) else reloadNow()
    }

    // (Reads are one at a time on their own lock; the dock's order (noteOrder, dockHeir: asked on the main thread) only
    // waits for the short publish, never for the names being read: the review.)
    private val scanLock = Any()
    private fun reloadNow() = synchronized(scanLock) {
        noteOrder()
        val found = linkedMapOf<String, AppEntry>()
        // An app's name is kept by its install (its file's path changes with every update) and the language: read from the
        // app's own resources only when new (it opens each app's resources: slow on some TVs, #89 #91).
        val names = labels()
        val lang = java.util.Locale.getDefault().toLanguageTag()
        val seen = HashMap<String, String>()
        fun scan(category: String, leanback: Boolean) {
            val intent = Intent(Intent.ACTION_MAIN).addCategory(category)
            for (ri in pm.queryIntentActivities(intent, 0)) {
                val ai = ri.activityInfo ?: continue
                if (ai.packageName == ctx.packageName) continue
                if (found.containsKey(ai.packageName)) continue
                val key = ai.packageName + "|" + ai.name + "|" + ai.applicationInfo?.sourceDir + "|" + lang
                val label = names[key] ?: runCatching { ri.loadLabel(pm).toString() }.getOrDefault("").ifBlank { ai.packageName.substringAfterLast('.') }
                seen[key] = label
                found[ai.packageName] = AppEntry(ai.packageName, label, ComponentName(ai.packageName, ai.name), leanback)
            }
        }
        scan(Intent.CATEGORY_LEANBACK_LAUNCHER, true)
        scan(Intent.CATEGORY_LAUNCHER, false)
        if (seen != names) writeWhole(labelFile, seen.entries.joinToString("\n") { "${it.key}\t${it.value.replace('\t', ' ').replace('\n', ' ')}" })
        keep(found.values.toList())
        publish(found)
    }

    // The names read before, and the list of the last run (both only here, never in a backup or sync).
    private val labelFile get() = java.io.File(ctx.filesDir, "app_labels.tsv")
    private val listFile get() = java.io.File(ctx.filesDir, "apps_list.tsv")
    private fun labels(): Map<String, String> = runCatching {
        labelFile.readLines().mapNotNull { l -> l.split('\t').takeIf { it.size == 2 }?.let { it[0] to it[1] } }.toMap()
    }.getOrDefault(emptyMap())
    private fun keep(l: List<AppEntry>) =
        writeWhole(listFile, l.joinToString("\n") { "${it.pkg}\t${it.label.replace('\t', ' ').replace('\n', ' ')}\t${it.component.className}\t${it.leanback}" })
    /** Written beside, then put in place: a Glassio closed while writing never leaves half a list for the next start. */
    private fun writeWhole(f: java.io.File, text: String) = runCatching {
        val t = java.io.File(f.parentFile, f.name + ".new"); t.writeText(text); if (!t.renameTo(f)) { f.delete(); t.renameTo(f) }
    }
    private fun readKept(): List<AppEntry> = runCatching {
        listFile.readLines().mapNotNull { l -> l.split('\t').takeIf { it.size == 4 }?.let { AppEntry(it[0], it[1], ComponentName(it[0], it[2]), it[3] == "true") } }
    }.getOrDefault(emptyList())

    /** The apps found and Glassio's own icons, given to the dock. */
    private fun publish(found: LinkedHashMap<String, AppEntry>) {
        // The TV's inputs as dock icons (Settings → Menu & themes → Inputs in the dock).
        if (settings.inputsDock) Inputs.list.value.forEach { i ->
            val pkg = Inputs.PREFIX + i.id
            found[pkg] = AppEntry(pkg, i.label, ComponentName(ctx.packageName, "input"), true)
        }
        if (settings.searchOn && settings.searchDock) found[com.glasslauncher.tv.ui.SearchUi.DOCK_PKG] =
            AppEntry(com.glasslauncher.tv.ui.SearchUi.DOCK_PKG, "Search", ComponentName(ctx.packageName, "search"), true)
        if (settings.widgetsOn && settings.widgetsDock) found[com.glasslauncher.tv.ui.WidgetsUi.DOCK_PKG] =
            AppEntry(com.glasslauncher.tv.ui.WidgetsUi.DOCK_PKG, "Widgets", ComponentName(ctx.packageName, "widgets"), true)
        if (!Store.PLAY && settings.storeDock) found[com.glasslauncher.tv.ui.StoreUi.DOCK_PKG] = AppEntry(com.glasslauncher.tv.ui.StoreUi.DOCK_PKG, "Store", ComponentName(ctx.packageName, "store"), true)
        if (settings.inputsIcon) found[Inputs.DOCK_PKG] = AppEntry(Inputs.DOCK_PKG, "Inputs", ComponentName(ctx.packageName, "inputs"), true)
        if (settings.musicOn && settings.musicDock) found[com.glasslauncher.tv.ui.MusicUi.DOCK_PKG] =
            AppEntry(com.glasslauncher.tv.ui.MusicUi.DOCK_PKG, "Music", ComponentName(ctx.packageName, "music"), true)
        synchronized(this) { _apps.value = found.values.toList() }
        // Search is on from the start since 4.1 (his decision): a dock arranged before it has no place for its icon,
        // so it gets one near the front once, as turning it on in Settings does. A new install's dock has no saved
        // order yet and puts it second by itself (ordered()).
        // (The Store icon the same, on from the start too.)
        for (own in listOf(com.glasslauncher.tv.ui.SearchUi.DOCK_PKG, com.glasslauncher.tv.ui.StoreUi.DOCK_PKG))
            if (own in found && settings.dockOrder.isNotEmpty() && own !in settings.dockOrder) placeNearFront(own)
    }

    // The dock's order as it is and as it was before its last change (see [dockHeir]).
    private var orderNow: List<String> = emptyList()
    private var orderWas: List<String> = emptyList()
    @Synchronized private fun noteOrder(): List<String> {
        val now = ordered().map { it.pkg }
        if (now != orderNow) { orderWas = orderNow; orderNow = now }
        return now
    }

    /**
     * The app whose dock icon stands for [pkg] now: itself while it is in the dock, else the one that took its place
     * (the one after it in the order it was last in, else the one before), null when that isn't known. An app
     * uninstalled from its App info (or hidden from outside the dock's menu) left the home screen pointing at an
     * icon that was no longer there, and a selection sent to it went nowhere.
     */
    @Synchronized fun dockHeir(pkg: String): String? {
        val now = noteOrder()
        if (pkg in now) return pkg
        val i = orderWas.indexOf(pkg)
        if (i < 0) return null
        return orderWas.drop(i + 1).firstOrNull { it in now } ?: orderWas.take(i).lastOrNull { it in now }
    }

    /** Apps in the user's saved order, hidden ones removed unless [includeHidden]. */
    fun ordered(includeHidden: Boolean = false): List<AppEntry> {
        val hidden = settings.hiddenApps.toSet()
        val saved = settings.dockOrder
        val all = _apps.value.filter { it.leanback || settings.showMobileApps || it.pkg in saved }
        val byPkg = all.associateBy { it.pkg }
        val result = mutableListOf<AppEntry>()
        saved.forEach { p -> byPkg[p]?.let(result::add) }
        val rest = all.filter { a -> result.none { it.pkg == a.pkg } }
        val first = if (settings.fromBefore) preferred else order
        val rank = { a: AppEntry -> first.indexOf(if (a.pkg.startsWith(Inputs.PREFIX) && a.pkg != Inputs.DOCK_PKG) Inputs.PREFIX else a.pkg).let { if (it < 0) Int.MAX_VALUE else it } }
        result += rest.sortedWith(compareBy<AppEntry> { rank(it) }.thenBy { it.label.lowercase() })
        // (Never arranged on a TV from before: the Search icon second, after the first app, as placeNearFront puts it.)
        if (saved.isEmpty() && settings.fromBefore) result.indexOfFirst { it.pkg == com.glasslauncher.tv.ui.SearchUi.DOCK_PKG }.takeIf { it > 1 }?.let { i -> result.add(1, result.removeAt(i)) }
        return if (includeHidden) result else result.filter { it.pkg !in hidden }
    }

    /**
     * Gives a new icon of Glassio's own (the Search icon) a place near the front, once: at the end of the order,
     * where a new entry lands, it would sit in the Apps folder where nobody looks for it. Second, not first: the
     * first icon is where the selection comes back to (from Settings, after Home), and that stays the person's own
     * app. Moved or hidden afterwards, it stays where it was put.
     */
    fun placeNearFront(pkg: String) {
        if (pkg in settings.dockOrder) return
        settings.dockOrder = nearFront(settings.dockOrder, ordered(includeHidden = true).map { it.pkg }, ordered().firstOrNull { it.pkg != pkg }?.pkg, pkg)
    }

    fun move(pkg: String, delta: Int) {
        val order = ordered(includeHidden = true).map { it.pkg }.toMutableList()
        val i = order.indexOf(pkg)
        if (i < 0) return
        val j = (i + delta).coerceIn(0, order.lastIndex)
        order.removeAt(i); order.add(j, pkg)
        settings.dockOrder = order
    }

    /** Moves an app by [delta] positions among the apps that are visible in the dock. */
    fun moveVisible(pkg: String, delta: Int) {
        val full = ordered(includeHidden = true).map { it.pkg }.toMutableList()
        val vis = ordered(includeHidden = false).map { it.pkg }
        val i = vis.indexOf(pkg)
        if (i < 0) return
        val j = (i + delta).coerceIn(0, vis.lastIndex)
        if (j == i) return
        val target = vis[j]
        full.remove(pkg)
        val ti = full.indexOf(target)
        full.add(if (delta > 0) ti + 1 else ti, pkg)
        settings.dockOrder = full
    }

    fun toggleHidden(pkg: String) {
        noteOrder()
        val h = settings.hiddenApps.toMutableList()
        if (!h.remove(pkg)) h.add(pkg)
        settings.hiddenApps = h
    }

    fun launchIntent(e: AppEntry): Intent? = if (Inputs.isInput(e.pkg) || e.pkg == Inputs.DOCK_PKG || e.pkg == com.glasslauncher.tv.ui.MusicUi.DOCK_PKG || e.pkg == com.glasslauncher.tv.ui.SearchUi.DOCK_PKG || e.pkg == com.glasslauncher.tv.ui.WidgetsUi.DOCK_PKG || e.pkg == com.glasslauncher.tv.ui.StoreUi.DOCK_PKG) null else
        (pm.getLeanbackLaunchIntentForPackage(e.pkg) ?: pm.getLaunchIntentForPackage(e.pkg))
            ?.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)?.let { Channels.account(settings, e.pkg, it) }

    private val cache = object : LruCache<String, Art>(64 * 1024) {
        override fun sizeOf(key: String, value: Art) = value.bmp.width * value.bmp.height * 4 / 1024
    }

    private fun cacheKey(e: AppEntry) = "${settings.iconPack}|${icons.rev.intValue}|${e.pkg}"

    /** Already-decoded artwork, available instantly (no flicker when the dock recomposes). */
    fun cachedArtwork(e: AppEntry): Art? = cache.get(cacheKey(e))

    /** Custom icon, else the icon pack's, else the app's banner, else its icon. */
    suspend fun artwork(e: AppEntry): Art? {
        val key = cacheKey(e)
        cache.get(key)?.let { return it }
        return withContext(Dispatchers.Default) {
            runCatching {
                val custom = icons.fileFor(e.pkg)
                val bmp: Bitmap = if (custom.exists()) {
                    android.graphics.BitmapFactory.decodeFile(custom.absolutePath) ?: error("bad custom icon")
                } else if (Inputs.isInput(e.pkg)) {
                    Inputs.icon(e.label)
                } else if (e.pkg == Inputs.DOCK_PKG) {
                    Inputs.dockIcon()
                } else if (e.pkg == com.glasslauncher.tv.ui.SearchUi.DOCK_PKG) {
                    com.glasslauncher.tv.ui.SearchUi.dockIcon()
                } else if (e.pkg == com.glasslauncher.tv.ui.StoreUi.DOCK_PKG) {
                    com.glasslauncher.tv.ui.StoreUi.dockIcon()
                } else if (e.pkg == com.glasslauncher.tv.ui.WidgetsUi.DOCK_PKG) {
                    com.glasslauncher.tv.ui.WidgetsUi.dockIcon()
                } else if (e.pkg == com.glasslauncher.tv.ui.MusicUi.DOCK_PKG) {
                    com.glasslauncher.tv.ui.MusicUi.dockIcon()
                } else {
                    val pack = settings.iconPack
                    val d: Drawable = (if (pack.isNotEmpty()) packs.drawableFor(pack, e.component) else null)
                        ?: pm.getActivityInfo(e.component, 0).let { ai -> hiRes(ai) ?: ai.loadBanner(pm) ?: ai.loadIcon(pm) }
                    val iw = d.intrinsicWidth; val ih = d.intrinsicHeight
                    val wide = iw > 0 && ih > 0 && iw.toFloat() / ih > 1.3f
                    // (Lighter with Lite / Performance: a tile is ~220-260 px wide on a 1080p screen, so 400 px still
                    // holds it sharp, at 40 % of the memory of 640.)
                    d.toBitmap(if (wide) (if (settings.lean) 400 else 640) else (if (settings.lean) 192 else 256))
                }
                val transparent = isTransparent(bmp)
                Art(bmp.asImageBitmap(), transparent, isLight(bmp), if (transparent) ({ darkenWhites(bmp).asImageBitmap() }) else null)
                    .also { cache.put(key, it) }
            }.getOrNull()
        }
    }

    /**
     * The app's banner (or icon) at the highest density it ships: loadBanner() picks the TV's own density
     * (xhdpi, 320×180) and the tile then scales it up, which made icons soft.
     */
    private fun hiRes(ai: android.content.pm.ActivityInfo): Drawable? = runCatching {
        val res = pm.getResourcesForApplication(ai.applicationInfo)
        val banner = if (ai.banner != 0) ai.banner else ai.applicationInfo.banner
        val icon = if (ai.icon != 0) ai.icon else ai.applicationInfo.icon
        val id = if (banner != 0) banner else icon
        if (id == 0) null else res.getDrawableForDensity(id, android.util.DisplayMetrics.DENSITY_XXHIGH, null)
    }.getOrNull()

    /** White / light-grey parts (lettering) turn near-black; coloured parts keep their colour. */
    private fun darkenWhites(src: Bitmap): Bitmap {
        val b = src.copy(Bitmap.Config.ARGB_8888, true)
        val w = b.width; val h = b.height
        val px = IntArray(w * h); b.getPixels(px, 0, w, 0, 0, w, h)
        for (i in px.indices) {
            val p = px[i]; val a = p ushr 24
            if (a == 0) continue
            val r = (p shr 16) and 255; val g = (p shr 8) and 255; val bl = p and 255
            val mx = maxOf(r, g, bl); val mn = minOf(r, g, bl)
            if (mx - mn < 48 && mn > 150) {
                val v = 0x1C + (255 - mn) / 6
                px[i] = (a shl 24) or (v shl 16) or (v shl 8) or (v + 2).coerceAtMost(255)
            }
        }
        b.setPixels(px, 0, w, 0, 0, w, h)
        return b
    }

    /** True when the visible part of the icon is (near) white: it needs darkening on a light plate. */
    private fun isLight(b: Bitmap): Boolean {
        var n = 0; var light = 0
        val stepX = maxOf(1, b.width / 24); val stepY = maxOf(1, b.height / 14)
        var y = 0
        while (y < b.height) {
            var x = 0
            while (x < b.width) {
                val p = b.getPixel(x, y)
                if ((p ushr 24) > 160) {
                    n++
                    val r = (p shr 16) and 255; val g = (p shr 8) and 255; val bl = p and 255
                    if (minOf(r, g, bl) > 200 && maxOf(r, g, bl) - minOf(r, g, bl) < 40) light++
                }
                x += stepX
            }
            y += stepY
        }
        return n > 0 && light * 100 / n >= 70
    }

    /** True when a good part of the image is see-through (glyph icons), false for full banners. */
    private fun isTransparent(b: Bitmap): Boolean {
        if (!b.hasAlpha()) return false
        var clear = 0; var total = 0
        val stepX = maxOf(1, b.width / 16); val stepY = maxOf(1, b.height / 10)
        var y = 0
        while (y < b.height) {
            var x = 0
            while (x < b.width) { total++; if ((b.getPixel(x, y) ushr 24) < 40) clear++; x += stepX }
            y += stepY
        }
        return total > 0 && clear * 100 / total >= 35
    }

    private fun Drawable.toBitmap(targetW: Int): Bitmap {
        val iw = intrinsicWidth.takeIf { it > 0 } ?: targetW
        val ih = intrinsicHeight.takeIf { it > 0 } ?: targetW
        val scale = targetW.toFloat() / iw
        val w = targetW; val h = (ih * scale).toInt().coerceAtLeast(1)
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        setBounds(0, 0, w, h); draw(c)
        return bmp
    }
}
