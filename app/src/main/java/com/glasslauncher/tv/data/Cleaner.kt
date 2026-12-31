package com.glasslauncher.tv.data

import android.app.ActivityManager
import android.content.Context
import android.os.Environment
import android.os.StatFs

/**
 * *Clean and speed up* (#120, his ask): every app's cache emptied and the apps waiting in the background closed, through
 * the TV's own shell (TV access): `pm trim-caches` (Android's own: it empties caches, never data) and `am kill-all` (only
 * what the system may close: what plays or stays in front, Glassio too, is never touched). Says what was freed.
 */
object Cleaner {
    private val running = java.util.concurrent.atomic.AtomicBoolean(false)

    /** Never stopped: makers' own helpers installed as user apps (remotes, inputs, TV services), Glassio's two builds. */
    private val NEVER = listOf("com.glasslauncher.", "com.android.", "com.google.android.", "com.amazon.", "com.tcl.", "com.tcl", "com.mitv.",
        "com.xiaomi.", "com.nvidia.", "com.homatics", "com.droidlogic", "com.realtek", "com.mediatek", "com.skyworth", "com.hisense", "com.sony.", "com.philips.",
        "com.lge.", "com.samsung.", "com.onn.", "com.walmart.", "com.mstar", "com.amlogic")
    data class Done(val storage: Long, val memory: Long)

    private fun free(ctx: Context): Pair<Long, Long> {
        val st = runCatching { StatFs(Environment.getDataDirectory().path).availableBytes }.getOrDefault(0L)
        val mi = ActivityManager.MemoryInfo().also { ctx.getSystemService(ActivityManager::class.java).getMemoryInfo(it) }
        return st to mi.availMem
    }

    /** Blocking (a few seconds). Without TV access: only the apps in the background closed, where Android still lets an
     *  app do that (below Android 14); null when nothing could be done. */
    fun run(ctx: Context): Done? {
        val before = free(ctx)
        // (A size bigger than any disk: Android then empties every app's cache it can. `pm clear --cache-only` per app
        // was not used: an older pm that doesn't know the option would wipe the app's data.)
        val ok = LocalShell.run(ctx, "pm trim-caches 4096G; am kill-all; true").onFailure { Glog.w("Clean: TV access", it) }.isSuccess
        // (`am kill-all` leaves an app that keeps a service running, Spotify or Nuvio waiting in the background (his
        // report): every installed app still running is stopped, but for Glassio, what plays now, the keyboard, the
        // accessibility services, the VPN in use and the app in front.)
        if (ok) runCatching { stopRunning(ctx) }.onFailure { Glog.w("Clean: stopping apps", it) }
        if (!ok) {
            if (android.os.Build.VERSION.SDK_INT >= 34) return null
            // (Android 8-13: each installed app's background processes, never Glassio's or what is in front.)
            val am = ctx.getSystemService(ActivityManager::class.java)
            val pm = ctx.packageManager
            pm.getInstalledApplications(0).map { it.packageName }.filter { it != ctx.packageName }.forEach { p ->
                @Suppress("DEPRECATION") runCatching { am.killBackgroundProcesses(p) }
            }
            AppHistory.forgetAll(ctx, listOfNotNull(NowPlaying.track.value?.takeIf { it.playing }?.pkg))
            Thread.sleep(1500)
            val after = free(ctx)
            return Done(-1, (after.second - before.second).coerceAtLeast(0)).also { Glog.i("Clean: no TV access, background apps closed (${SystemInfo.gb(it.memory)})") }
        }
        // (Glassio's own cache went with the others: its folders made again and the pictures' disk cache told it is empty,
        // or new pictures were not kept until the next start.)
        runCatching { listOf("images", "api-cache", "video-thumbs").forEach { java.io.File(ctx.cacheDir, it).mkdirs() } }
        runCatching { coil3.SingletonImageLoader.get(ctx).diskCache?.clear() }.onFailure { Glog.w("Clean: picture cache", it) }
        Thread.sleep(1500)
        val after = free(ctx)
        return Done((after.first - before.first).coerceAtLeast(0), (after.second - before.second).coerceAtLeast(0))
            .also { Glog.i("Clean: freed ${SystemInfo.gb(it.storage)} of storage, ${SystemInfo.gb(it.memory)} of memory") }
    }

    private fun stopRunning(ctx: Context) {
        val out = LocalShell.run(ctx, "pm list packages -3; echo '#ps'; ps -A -o NAME; echo '#media'; dumpsys media_session | grep -E 'package=|state=PlaybackState'; " +
            "echo '#keep'; settings get secure default_input_method; settings get secure enabled_accessibility_services; " +
            "settings get secure enabled_notification_listeners; settings get secure screensaver_components; " +
            "cmd package resolve-activity --brief -a android.intent.action.MAIN -c android.intent.category.HOME 2>/dev/null | tail -1; " +
            "dumpsys activity activities | grep -m1 -E 'topResumedActivity|mResumedActivity'; true").getOrNull() ?: return
        val parts = out.split("#ps", "#media", "#keep")
        if (parts.size < 4) return
        val installed = parts[0].lines().mapNotNull { it.trim().removePrefix("package:").takeIf { p -> p.isNotBlank() && !p.contains(' ') } }.toSet()
        val running = parts[1].lines().map { it.trim().substringBefore(':') }.toSet()
        // What plays: the package of a session whose next state line says PLAYING.
        val playing = mutableSetOf<String>(); var last: String? = null
        // (Android 8-12 write the state as a number: "{state=3" playing, 6 buffering; 13+ "PLAYING(3)".)
        val on = Regex("""\{state=(PLAYING|BUFFERING|3\b|6\b)""")
        parts[2].lines().forEach { l -> Regex("package=([\\w.]+)").find(l)?.let { last = it.groupValues[1] }; if (on.containsMatchIn(l)) last?.let(playing::add) }
        // (And what Glassio itself knows plays, from its own reading of the sessions.)
        runCatching { NowPlaying.track.value?.takeIf { it.playing }?.pkg?.let(playing::add) }
        val keep = Regex("[a-zA-Z][\\w]*(?:\\.[\\w]+)+").findAll(parts[3]).map { it.value }.toMutableSet()
        keep += ctx.packageName; keep += playing
        // (The keyboard, screen readers, notification listeners, the TV's screensaver and home app above; the VPN apps while
        // a VPN is up: "" in Settings meant the only one installed, and it was stopped.)
        if (Vpn.active(ctx)) keep += Vpn.apps(ctx).map { it.first }
        keep += listOf("com.glasslauncher.tv", "com.glasslauncher.tv.play")
        // (Apps behind a TV input: live TV, an HDMI helper.)
        keep += runCatching { ctx.packageManager.queryIntentServices(android.content.Intent("android.media.tv.TvInputService"), 0).map { it.serviceInfo.packageName } }.getOrDefault(emptyList())
        val stop = ((installed intersect running) - keep).filter { p -> NEVER.none { p.startsWith(it) } }
        AppHistory.forgetAll(ctx, keep intersect running)
        if (stop.isEmpty()) return
        stop.chunked(40).forEach { group -> LocalShell.run(ctx, group.joinToString("; ") { "am force-stop $it" } + "; true") }
        Glog.i("Clean: stopped ${stop.size} apps in the background (${stop.joinToString()})")
    }

    /** The whole job with its message, off the main thread (the menu, Settings, a remote button). */
    fun runAndSay(ctx: Context) {
        val app = ctx.applicationContext
        // (One at a time: a second press while it runs does nothing.)
        if (!running.compareAndSet(false, true)) return
        com.glasslauncher.tv.Notice.toast(app, I18n.tr("Cleaning…"), long = false)
        Bg.io("glass-clean") {
            val d = try { run(app) } catch (t: Throwable) { running.set(false); throw t }
            val msg = if (d == null) I18n.tr("Clean and speed up needs TV access (ADB): Glassio settings → System")
                else if (d.storage < 0) I18n.tr("Apps in the background closed: {n} of memory freed. Emptying caches needs TV access (ADB)").replace("{n}", SystemInfo.gb(d.memory))
                else I18n.tr("Freed {n} of storage and {n} of memory").let { t -> val parts = t.split("{n}"); if (parts.size == 3) parts[0] + SystemInfo.gb(d.storage) + parts[1] + SystemInfo.gb(d.memory) + parts[2] else t }
            running.set(false)
            android.os.Handler(android.os.Looper.getMainLooper()).post { com.glasslauncher.tv.Notice.toast(app, msg) }
        }
    }
}
