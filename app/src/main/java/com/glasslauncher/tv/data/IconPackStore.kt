package com.glasslauncher.tv.data

import android.content.Context
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

/**
 * Icon packs Glassio can install by itself (Settings → Dock & icons): each one's newest release from its own GitHub
 * page (or F-Droid), installed through the TV's own shell (TV access), else Android's installer.
 */
object IconPackStore {
    /** [repo] GitHub "owner/name" with [asset] a part of the APK's file name; or [fdroid] an F-Droid package. */
    class Pack(val name: String, val pkg: String, val about: String, val repo: String? = null, val asset: String = ".apk", val fdroid: Boolean = false)

    val PACKS = listOf(
        Pack("Projectivy Icon Pack", "dev.projectivy.blueprint.app", "Banner icons made for TV launchers, 800+ apps", repo = "SicMundus86/ProjectivyIconPack"),
        Pack("Core Builds Icon Pack", "tv.corebuilds.iconpack", "Simple coloured line icons, 900+ apps", repo = "brevityA/CoreBuildsApps", asset = "iconpack-release"),
        Pack("Core Builds Glyphs", "tv.corebuilds.iconpack.glyphs", "The same icons as plain glyphs", repo = "brevityA/CoreBuildsApps", asset = "iconpack-glyphs-release"),
        Pack("Minimalist Icon Pack", "com.hqnscl.minimalist.app", "Clean symbols on one background colour", repo = "hqn-scl/android-tv-minimalist-icon-pack"),
        Pack("Arcticons", "com.donnnno.arcticons", "15,000+ line icons (square, made for phones)", repo = "Arcticons-Team/Arcticons", asset = "-normal-release"),
        Pack("Arcticons Day & Night", "com.donnnno.arcticons.daynight", "Arcticons that follow light and dark", repo = "Arcticons-Team/Arcticons", asset = "-dayNight-release"),
        Pack("Appstract", "dev.appstract.iconpack", "Abstract coloured icons (square)", fdroid = true),
    )

    /** What each pack is doing now: "Downloading 40%", "Installing…", an error; absent when idle. */
    val status = MutableStateFlow<Map<String, String>>(emptyMap())
    private fun say(pkg: String, s: String?) { status.update { if (s == null) it - pkg else it + (pkg to s) } }

    fun installed(ctx: Context, pkg: String) = runCatching { ctx.packageManager.getPackageInfo(pkg, 0) }.isSuccess

    internal fun get(url: String): HttpURLConnection {
        var u = URL(url); var hops = 0
        while (true) {
            val c = u.openConnection() as HttpURLConnection
            c.instanceFollowRedirects = false; c.connectTimeout = 10000; c.readTimeout = 30000
            c.setRequestProperty("User-Agent", "Glassio")
            val code = c.responseCode
            if (code in 300..399 && hops++ < 6) {
                u = URL(u, c.getHeaderField("Location")); c.disconnect()
                // (An APK is installed silently: never one that came over plain http.)
                check(u.protocol == "https") { "an http address" }
                continue
            }
            check(code == 200) { "HTTP $code" }
            return c
        }
    }

    /** The newest APK's address (GitHub through [AppSources.github]: kept 6 hours, its pages when the API's hour is used). */
    private fun apkUrl(ctx: Context, p: Pack): String {
        if (p.fdroid) {
            val o = JSONObject(get("https://f-droid.org/api/v1/packages/${p.pkg}").inputStream.bufferedReader().use { it.readText() })
            return "https://f-droid.org/repo/${p.pkg}_${o.getInt("suggestedVersionCode")}.apk"
        }
        return AppSources.github(ctx, p.repo ?: error("no source"), false, "pack:" + p.pkg) { names -> names.firstOrNull { it.contains(p.asset, ignoreCase = true) } }?.url
            ?: error(I18n.tr("No APK in its newest release"))
    }
    /** Blocking. A GitHub pack's newest release (its version), kept with Get apps' (F-Droid packs: null). */
    fun latest(ctx: Context, p: Pack): AppSources.Release? = if (Store.PLAY || p.fdroid || p.repo == null) null
        else AppSources.github(ctx, p.repo, false, "pack:" + p.pkg) { names -> names.firstOrNull { it.contains(p.asset, ignoreCase = true) } }
    /** Blocking. Every pack's newest release, asked side by side (one at a time through GitHub's pages took 20 s). */
    fun latestAll(ctx: Context): Map<String, AppSources.Release?> = kotlinx.coroutines.runBlocking(kotlinx.coroutines.Dispatchers.IO) {
        PACKS.map { p -> async { p.pkg to latest(ctx, p) } }.map { it.await() }.toMap()
    }
    /** The pack on the TV is the newest one. */
    fun upToDate(ctx: Context, p: Pack, r: AppSources.Release?): Boolean =
        r != null && r.version.isNotBlank() && AppSources.version(ctx, p.pkg)?.let { AppSources.same(it, r.version) } == true

    /** Blocking: downloads and installs [p]. True: installed; null: handed to Android's installer (it asks); false: failed. */
    fun install(ctx: Context, p: Pack, installer: (File) -> Unit): Boolean? {
        if (Store.PLAY) return false   // nothing is installed from outside Google Play
        if (!AppSources.claim(status, p.pkg)) return false
        val f = File(ctx.cacheDir, "iconpack-${p.pkg}.apk")
        try {
            say(p.pkg, "Downloading…")
            val c = get(apkUrl(ctx, p))
            val total = c.contentLengthLong
            c.inputStream.use { i -> f.outputStream().use { o ->
                val buf = ByteArray(64 * 1024); var done = 0L
                while (true) { val n = i.read(buf); if (n < 0) break; o.write(buf, 0, n); done += n
                    if (total > 0) say(p.pkg, "Downloading ${(done * 100 / total).toInt()}%") }
            } }
            check(AppSources.isPackage(ctx, f, p.pkg)) { I18n.tr("The download isn't this app") }
            say(p.pkg, "Installing…")
            val r = LocalShell.run(ctx, "true").let { if (it.isSuccess) shellInstall(ctx, f) else Result.failure(it.exceptionOrNull() ?: Exception()) }
            (r.exceptionOrNull() as? Blocked)?.let { throw it }
            if (r.isFailure) installer(f)
            say(p.pkg, null)
            AppSources.forget(ctx, "pack:" + p.pkg)
            return if (r.isSuccess) true else null
        } catch (e: Exception) {
            Glog.w("Icon pack ${p.name}", e)
            say(p.pkg, "Failed: ${e.why}")
            AppSources.forget(ctx, "pack:" + p.pkg)
            return false
        }
    }

    /** Through the TV's own shell: silent, and Glassio isn't restarted (it is not an update of Glassio). */
    class Blocked(why: String) : Exception(why)
    internal fun shellInstall(ctx: Context, f: File): Result<Unit> = runCatching {
        // (The shell can read Glassio's cache only through a copy it can reach: /data/local/tmp.)
        // (Its own name: two installs at once shared one copy, and the first installed the second's APK.)
        val tmp = "/data/local/tmp/glass-${f.name}"
        val bytes = f.length()
        LocalShell.push(ctx, f, tmp)
        val out = LocalShell.run(ctx, "pm install -r $tmp; rm -f $tmp").getOrThrow()
        // (Refused by the TV's own protection: said as it is, and never tried again through another installer.)
        if ("VERIFICATION_FAILURE" in out) throw Blocked(I18n.tr("Google Play Protect blocked it"))
        check(out.contains("Success")) { out.trim().ifBlank { "refused ($bytes bytes)" } }
    }
}
