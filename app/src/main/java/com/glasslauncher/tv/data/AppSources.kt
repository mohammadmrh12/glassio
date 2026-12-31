package com.glasslauncher.tv.data

import android.content.Context
import android.os.Build
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * Apps Glassio can get straight from their own GitHub releases (Settings → System → *Get apps*, GitHub build only):
 * the Nuvio and Stremio apps and the YouTube clients (also the dock's Store icon, `StoreUi`). The APK for this TV's processor (else the universal one) is downloaded and
 * installed like an icon pack: the TV's own shell (TV access, silent), else Android's installer.
 */
object AppSources {
    /** [pick]: the release's APK for a 64-bit ([wide]) or a 32-bit TV, from its file names. [pre]: also test releases.
     *  [page]: an app whose APKs are links on its maker's own download page instead of a GitHub release (Stremio). */
    class Source(val name: String, picture: String, val pkg: String, val repo: String, val about: String, val pre: Boolean = false, val page: String? = null,
                 /** The same app under another package (Nuvio from Google Play): on the TV, nothing is installed beside it. */
                 val alt: List<String> = emptyList(),
                 val pick: (List<String>, Boolean) -> String?) {
        /** Its TV banner (or icon) as its maker keeps it in the project. */
        val art = "https://raw.githubusercontent.com/$picture"
        val site get() = page?.removePrefix("https://")?.removePrefix("www.") ?: "github.com/$repo"
    }

    private fun abi(names: List<String>, wide: Boolean, a64: String, a32: String, any: String? = null) =
        names.firstOrNull { it.contains(if (wide) a64 else a32) } ?: any?.let { u -> names.firstOrNull { it.contains(u) } }

    val SOURCES = listOf(
        Source("Nuvio", "NuvioMedia/NuvioTV/dev/app/src/main/res/mipmap-xhdpi/banner.png", NuvioLaunch.OFFICIAL_PKG, "NuvioMedia/NuvioTV", "The official app", alt = listOf(NuvioLaunch.OFFICIAL_PLAY_PKG)) { n, w -> abi(n, w, "-arm64-v8a-", "-armeabi-v7a-", "-universal-") },
        Source("Nuvio Legacy", "iqui27/nuvio-native-legacy/master/android/app/src/main/res/drawable-nodpi/banner.png", NuvioLaunch.LEGACY_PKG, "iqui27/nuvio-native-legacy", "The first Nuvio, kept going") { n, _ -> n.firstOrNull { Regex("^Nuvio-[0-9.]+-android\\.apk$").matches(it) } },
        Source("Nuvio Arc", "ysosrs123/NuvioTV-Fork/main/app/src/main/res/mipmap-xxxhdpi/banner.webp", NuvioLaunch.ARC_PKG, "ysosrs123/NuvioTV-Fork", "Nuvio with Jellyfin, Emby, watch parties and a calendar") { n, w -> abi(n, w, "-arm64-v8a-", "-armeabi-v7a-") },
        Source("Nuvio One", "zoga2o3-ops/Nuvio-One/main/app/src/full/res/mipmap-xhdpi/iptv_banner.png", NuvioLaunch.ONE_PKG, "zoga2o3-ops/Nuvio-One", "A fork of Nuvio") { n, w -> abi(n, w, "-arm64-v8a-", "-armeabi-v7a-", "-universal-") },
        Source("Nuvio + IPTV", "homelessbrian/NuvioPlusIPTV/dev/app/src/full/res/mipmap-xhdpi/iptv_banner.png", NuvioLaunch.IPTV_PKG, "homelessbrian/NuvioPlusIPTV", "Nuvio with live TV (test releases only)", pre = true) { n, w -> abi(n, w, "-arm64-v8a-", "-armeabi-v7a-", "-universal-") },
        // (Its maker tests the 32-bit file only: that one wherever the TV runs 32-bit apps.)
        Source("Nuviofy", "jyan1992/nuviofy/main/android/app/src/main/res/drawable-nodpi/banner.png", NuvioLaunch.NUVIOFY_PKG, "jyan1992/nuviofy", "A fork of Nuvio") { n, w -> abi(n, w && "armeabi-v7a" !in Build.SUPPORTED_ABIS, "-arm64.apk", "-armv7.apk") },
        // (Stremio's own page lists its Android TV builds as "…/v1.10.4-androidTV/com.stremio.one-1.10.4-…-armeabi-v7a.apk";
        // test builds carry "-rc" / "-beta" in the version and are left out.)
        Source("Stremio", "Stremio/stremio-web/development/assets/images/icon_512x512.png", NuvioLaunch.STREMIO_PKG, "", "The official app, from Stremio's own page", page = "https://www.stremio.com/downloads") { n, w ->
            val tv = n.mapNotNull { u -> Regex("/v([0-9.]+)-androidTV/").find(u)?.let { it.groupValues[1] to u } }
            val newest = tv.maxByOrNull { (v, _) -> v.split('.').map { it.toIntOrNull() ?: 0 }.fold(0L) { a, x -> a * 1000 + x } }?.first
            tv.filter { it.first == newest }.map { it.second }.let { abi(it, w, "-arm64-v8a.apk", "-armeabi-v7a.apk") }
        },
        Source("Stremio Origin", "stremio-origin/androidtv/main/androidtv/app/src/main/res/drawable-xhdpi/banner.png", "app.stremioorigin.tv", "stremio-origin/androidtv", "A native app for Stremio's add-ons") { n, _ -> n.firstOrNull { it == "stremio-origin-androidtv.apk" } },
        Source("Alder", "aradhyas8/Alder/main/branding/house-lights/alder_tv_banner_1280x720.png", NuvioLaunch.ALDER_PKG, "aradhyas8/Alder", "An Android TV client for Stremio accounts, a profile per person") { n, _ -> n.firstOrNull { it == "Alder.apk" } },
        Source("SmartTube", "yuliskov/SmartTube/master/images/app_banner.png", "org.smarttube.stable", "yuliskov/SmartTube", "YouTube without ads, the stable release") { n, w -> abi(n.filter { "_stable_" in it }, w, "_arm64-v8a", "_armeabi-v7a", "_universal") },
        Source("Electric Eel", "cygnusx-1-org/electriceel/master/smarttubetv/src/ststable/res/mipmap-nodpi/app_banner.png", "org.cygnusx1.electriceel.stable", "cygnusx-1-org/electriceel", "A SmartTube with background play") { n, w -> abi(n, w, "_arm64-v8a", "_armeabi-v7a") },
        Source("TizenTube", "reisxd/TizenTubeCobalt/main/cobalt/shell/android/java/res/drawable-xxxhdpi/app_banner.png", "io.gh.reisxd.tizentube.cobalt", "reisxd/TizenTubeCobalt", "YouTube's TV page with its own extras") { n, w -> abi(n, w, "cobalt-arm64.apk", "cobalt-arm.apk") },
    )

    /** A source's newest release: its version, the APK's address and size. */
    class Release(val version: String, val url: String, val bytes: Long)

    /** What each app is doing now ("Downloading 40%", "Installing…", an error), by package. */
    val status = MutableStateFlow<Map<String, String>>(emptyMap())
    private fun say(pkg: String, s: String?) { status.update { if (s == null) it - pkg else it + (pkg to s) } }
    /** Takes [pkg] for one install: false while another runs (a failure left before is no hold: it can be tried again). */
    internal fun claim(flow: MutableStateFlow<Map<String, String>>, pkg: String): Boolean {
        var got = false
        flow.update { m -> if (m[pkg]?.startsWith("Failed") == false) m else { got = true; m + (pkg to "Downloading…") } }
        return got
    }

    /** The 64-bit APK only where the TV runs 64-bit apps (the Streamer runs only 32-bit ones). */
    private val wide get() = Build.SUPPORTED_ABIS.firstOrNull()?.startsWith("arm64") == true

    /**
     * Blocking. The newest release with an APK for this TV. GitHub gives a home 60 unsigned asks an hour, shared by
     * every device behind it (the page asks for ten apps at once): a release found is kept on the TV for 6 hours, and
     * when GitHub's API says no its own releases pages are read instead (not counted against that limit).
     */
    fun release(ctx: Context, s: Source): Release? {
        if (Store.PLAY) return null
        return if (s.page != null) cached(ctx, s.pkg) { fromPage(s) } else github(ctx, s.repo, s.pre, s.pkg) { s.pick(it, wide) }
    }

    /** A GitHub project's newest release with an APK [pick] chooses among its files, kept under [key] (Get apps, icon packs). */
    fun github(ctx: Context, repo: String, pre: Boolean, key: String, pick: (List<String>) -> String?): Release? = cached(ctx, key) {
        // (GitHub's API refusing is expected once a home's hour is used: only both ways failing is worth a line. Once it
        // refused, it isn't asked again for 15 minutes: GitHub warns that asking on while limited can ban the address.)
        val api = if (System.currentTimeMillis() < apiResting) Result.failure(IllegalStateException("GitHub's hour is used"))
            else runCatching { fromApi(repo, pre, pick) }.onFailure { e ->
                if (e.message.orEmpty().let { "HTTP 403" in it || "HTTP 429" in it }) apiResting = System.currentTimeMillis() + 15 * 60_000L
            }
        api.getOrNull() ?: runCatching { fromWeb(repo, pre, pick) }
            .onFailure { Glog.w("GitHub releases of $repo (API: ${api.exceptionOrNull()?.message}; its page)", it) }.getOrNull()
    }

    @Volatile private var apiResting = 0L

    /** The download is the app it should be (its package name), read from the file itself before it is installed. */
    internal fun isPackage(ctx: Context, f: File, pkg: String): Boolean =
        runCatching { ctx.packageManager.getPackageArchiveInfo(f.path, 0)?.packageName }.getOrNull() == pkg

    /** Kept 6 hours; when nothing can be asked, the last one found, however old, beats "not found". */
    private val asking = java.util.concurrent.ConcurrentHashMap<String, Any>()
    private val missedAt = java.util.concurrent.ConcurrentHashMap<String, Long>()
    private fun cached(ctx: Context, key: String, find: () -> Release?): Release? = synchronized(asking.getOrPut(key) { Any() }) {
        val sp = ctx.getSharedPreferences("get_apps", Context.MODE_PRIVATE)
        val kept = runCatching { JSONObject(sp.getString(key, null) ?: "") }.getOrNull()
            ?.let { o -> o.optLong("t") to Release(o.optString("v"), o.optString("u"), o.optLong("b")) }
        if (kept != null && System.currentTimeMillis() - kept.first < 6 * 3_600_000L) return kept.second
        // (Offline or refused: not asked again for 10 minutes, every page and Settings' search asked anew.)
        if (missedAt[key]?.let { System.currentTimeMillis() - it < 600_000L } == true) return kept?.second
        val r = find()
        if (r != null) { missedAt.remove(key); sp.edit().putString(key, JSONObject().put("v", r.version).put("u", r.url).put("b", r.bytes).put("t", System.currentTimeMillis()).toString()).apply() }
        else missedAt[key] = System.currentTimeMillis()
        r ?: kept?.second
    }
    /** After an install: the next look asks again (a newer release may have come meanwhile). */
    fun forget(ctx: Context, key: String) { missedAt.remove(key); ctx.getSharedPreferences("get_apps", Context.MODE_PRIVATE).edit().remove(key).apply() }

    private fun text(url: String) = IconPackStore.get(url).inputStream.bufferedReader().use { it.readText() }

    /** An app whose APKs are links on its maker's own page (Stremio): the version is in the address. */
    private fun fromPage(s: Source): Release? = runCatching {
        val links = Regex("https://[^\"' <>]+\\.apk").findAll(text(s.page!!)).map { it.value }.distinct().toList()
        s.pick(links, wide)?.let { u -> Release(Regex("/v([0-9.]+)-").find(u)?.groupValues?.get(1).orEmpty(), u, 0L) }
    }.onFailure { Glog.w("Get apps: ${s.name}'s page", it) }.getOrNull()

    private fun fromApi(repo: String, pre: Boolean, pick: (List<String>) -> String?): Release? {
        val list = if (pre) JSONArray(text("https://api.github.com/repos/$repo/releases?per_page=5"))
            else JSONArray().put(JSONObject(text("https://api.github.com/repos/$repo/releases/latest")))
        return (0 until list.length()).asSequence().mapNotNull { list.optJSONObject(it) }.filter { !it.optBoolean("draft") }.firstNotNullOfOrNull { j ->
            val assets = j.optJSONArray("assets") ?: JSONArray()
            val byName = (0 until assets.length()).mapNotNull { assets.optJSONObject(it) }.filter { it.optString("name").endsWith(".apk") }.associateBy { it.optString("name") }
            pick(byName.keys.toList())?.let { n -> byName[n]?.let { a -> Release(j.optString("tag_name").removePrefix("v"), a.optString("browser_download_url"), a.optLong("size")) } }
        }
    }

    /** The same from GitHub's own pages: the newest tag (the latest's address, or the releases list for test builds), then its files. */
    private fun fromWeb(repo: String, pre: Boolean, pick: (List<String>) -> String?): Release? {
        val tag = if (pre) Regex("/releases/tag/([^\"?#<]+)").find(text("https://github.com/$repo/releases"))?.groupValues?.get(1)
            else IconPackStore.get("https://github.com/$repo/releases/latest").let { c -> c.url.path.substringAfter("/releases/tag/", "").also { c.disconnect() } }
        if (tag.isNullOrBlank()) return null
        val names = Regex("/releases/download/[^/\"]+/([^\"/]+\\.apk)").findAll(text("https://github.com/$repo/releases/expanded_assets/$tag"))
            .map { java.net.URLDecoder.decode(it.groupValues[1], "UTF-8") }.distinct().toList()
        val n = pick(names) ?: return null
        return Release(tag.removePrefix("v"), "https://github.com/$repo/releases/download/$tag/" + java.net.URLEncoder.encode(n, "UTF-8").replace("+", "%20"), 0L)
    }

    /** Blocking. Every app's newest release, asked side by side. */
    fun releaseAll(ctx: Context): Map<String, Release?> = kotlinx.coroutines.runBlocking(kotlinx.coroutines.Dispatchers.IO) {
        SOURCES.map { s -> async { s.pkg to release(ctx, s) } }.map { it.await() }.toMap()
    }

    fun version(ctx: Context, pkg: String): String? = runCatching { ctx.packageManager.getPackageInfo(pkg, 0).versionName ?: "" }.getOrNull()
    /** The installed version is the release's, or newer (Stremio from Google Play is ahead of its page's TV build):
     *  numbers compared in turn ("v" and SmartTube's trailing "s" ignored). */
    fun same(installed: String, release: String): Boolean {
        fun parts(v: String) = Regex("[0-9]+").findAll(v.lowercase().removePrefix("v")).map { it.value.toLong() }.toList()
        val a = parts(installed); val b = parts(release)
        for (k in 0 until minOf(a.size, b.size)) if (a[k] != b[k]) return a[k] > b[k]
        // (The same numbers so far: "1.2.0-beta.5.8" against the final "1.2.0" is behind it, "1.2.0.1" ahead.)
        val test = Regex("(alpha|beta|rc|dev|test)", RegexOption.IGNORE_CASE)
        val aTest = test.containsMatchIn(installed); val bTest = test.containsMatchIn(release)
        if (aTest != bTest) return !aTest
        return a.size >= b.size
    }

    /** Asked to stop ([cancel]), by package; [install] looks between its steps. */
    private val stopped = java.util.concurrent.ConcurrentHashMap.newKeySet<String>()
    private class Cancelled : Exception()
    private val lines = java.util.concurrent.ConcurrentHashMap<String, java.net.HttpURLConnection>()

    /** Stops [s]'s download or install. False: too late (an update the TV is already putting in place can't be taken back). */
    fun cancel(ctx: Context, s: Source): Boolean {
        val now = status.value[s.pkg]
        if (now == null || now.startsWith("Failed") || now == "Installing…" && version(ctx, s.pkg) != null) return false
        stopped += s.pkg
        say(s.pkg, "Cancelling…")
        // (A server that has stopped answering would hold it: the line is cut.)
        lines[s.pkg]?.let { c -> Bg.io("glass-store") { c.disconnect() } }
        return true
    }

    /** Blocking: downloads [s]'s newest APK and installs it; [installer] is Android's installer for a TV without TV access. */
    fun install(ctx: Context, s: Source, installer: (File) -> Unit) {
        if (Store.PLAY || !claim(status, s.pkg)) return
        stopped -= s.pkg
        val fresh = version(ctx, s.pkg) == null
        fun goOn() { if (s.pkg in stopped) throw Cancelled() }
        val f = File(ctx.cacheDir, "getapp-${s.pkg}.apk")
        try {
            val r = release(ctx, s) ?: error(I18n.tr("No APK for this TV in its newest release"))
            val c = IconPackStore.get(r.url)
            lines[s.pkg] = c
            val total = c.contentLengthLong.takeIf { it > 0 } ?: r.bytes
            // (A Nuvio One is 125 MB: room for the download and the installed copy, or it fails half way.)
            if (android.os.StatFs(ctx.cacheDir.path).availableBytes < total * 2 + 50_000_000L) { c.disconnect(); error(I18n.tr("Not enough space on the TV")) }
            c.inputStream.use { i -> f.outputStream().use { o ->
                val buf = ByteArray(64 * 1024); var done = 0L; var shown = -1
                while (true) { val n = i.read(buf); if (n < 0) break; goOn(); o.write(buf, 0, n); done += n
                    val pc = if (total > 0) (done * 100 / total).toInt() else -1
                    if (pc != shown) { shown = pc; say(s.pkg, "Downloading $pc%") } }
            } }
            // (Another app under this name, from a changed or hijacked release, is never installed.)
            check(isPackage(ctx, f, s.pkg)) { I18n.tr("The download isn't this app") }
            goOn()
            say(s.pkg, "Installing…")
            val viaShell = LocalShell.run(ctx, "true").let { if (it.isSuccess) IconPackStore.shellInstall(ctx, f) else Result.failure(it.exceptionOrNull() ?: Exception()) }
            // (Cancelled while the TV was installing it: a new app goes again, as if it had never been asked for.)
            if (s.pkg in stopped) { if (viaShell.isSuccess && fresh) LocalShell.run(ctx, "pm uninstall ${s.pkg}"); throw Cancelled() }
            if (viaShell.isFailure) {
                (viaShell.exceptionOrNull() as? IconPackStore.Blocked)?.let { throw it }
                val why = viaShell.exceptionOrNull()?.message.orEmpty()
                // (Another signature: the copy on the TV came from elsewhere; Android's installer would say the same.)
                if ("UPDATE_INCOMPATIBLE" in why || "SIGNATURE" in why) error(I18n.tr("The copy on the TV was signed by someone else: uninstall it first"))
                if ("INSUFFICIENT_STORAGE" in why) error(I18n.tr("Not enough space on the TV"))
                installer(f)
            }
            Glog.i("Get apps: ${s.name} ${r.version} ${if (viaShell.isSuccess) "installed" else "handed to Android's installer"}")
            forget(ctx, s.pkg)
            say(s.pkg, null)
        } catch (e: Exception) {
            if (s.pkg in stopped) { Glog.i("Get apps: ${s.name} cancelled"); say(s.pkg, null); return }
            Glog.w("Get apps: ${s.name}", e)
            say(s.pkg, "Failed: ${e.why}")
            // (A dead address kept 6 hours would fail every try: asked again next time.)
            forget(ctx, s.pkg)
        } finally { lines -= s.pkg; f.delete() }
    }
}
