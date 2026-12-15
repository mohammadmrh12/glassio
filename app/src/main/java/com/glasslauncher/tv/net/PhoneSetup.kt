package com.glasslauncher.tv.net

import android.os.SystemClock
import android.provider.Settings.Global
import com.glasslauncher.tv.GlassApp
import com.glasslauncher.tv.KeyHub
import com.glasslauncher.tv.data.Bg
import com.glasslauncher.tv.data.DeviceFacts
import com.glasslauncher.tv.data.Glog
import com.glasslauncher.tv.data.LocalShell
import com.glasslauncher.tv.data.NowPlaying
import com.glasslauncher.tv.data.NuvioLaunch
import com.glasslauncher.tv.data.Store
import com.glasslauncher.tv.data.SystemSetup
import com.glasslauncher.tv.data.why
import org.json.JSONObject

/**
 * The TV set up from the phone with one scan (his ask 2026-12-15): the phone page's section "Set up this TV" shows each
 * step with what the TV says about it now, so it gets its tick by itself, and does from there what can be done from there.
 * The TV's own setup stands on its QR code meanwhile. Turning on the TV's debugging stays the person's: no app can.
 */
object PhoneSetup {
    @Volatile private var seenAt = 0L
    /** The phone has the page open now. */
    fun here() = SystemClock.elapsedRealtime() - seenAt < 8_000 && seenAt != 0L
    /** The TV's setup stands on its QR code; the phone's last row ends it ([finished]). */
    @Volatile var waiting = false
    @Volatile var finished = false
    /** The sign-in begun last: the waiting for the ones before it stops. */
    @Volatile private var turn = 0
    /** What runs now, and why the last thing didn't work (both in words). */
    @Volatile var busy = ""; private set
    @Volatile private var said = ""
    private val running = java.util.concurrent.atomic.AtomicBoolean()
    /** A page of the TV was opened from here: the next step follows by itself when that one is done (each once, so Back leads out). */
    private var follow = ""

    /** The TV's setup shows its QR code: everything from the beginning. */
    fun begin() { seenAt = 0L; finished = false; waiting = true; said = ""; follow = "" }

    /** A Fire TV allowed from a computer: its own debugging never lets Glassio in, and isn't waited for. */
    private fun byPc(app: GlassApp) = SystemSetup.isFireTv() && SystemSetup.secureOk(app)
    private fun on(app: GlassApp, key: String) = runCatching { Global.getInt(app.contentResolver, key, 0) == 1 }.getOrDefault(false)

    /** Where this kind of TV keeps the two switches. */
    private fun paths(app: GlassApp): List<String> = when {
        SystemSetup.isFireTv() -> listOf("On the TV: Settings → My Fire TV → About, then OK on the TV's name 7 times", "On the TV: Settings → My Fire TV → Developer options → ADB debugging")
        NuvioLaunch.installed(app, "com.google.android.apps.tv.launcherx") -> listOf("On the TV: Settings → System → About, then OK on \"Android TV OS build\" 7 times", "On the TV: Settings → System → Developer options → USB debugging")
        else -> listOf("On the TV: Settings → Device Preferences → About, then OK on \"Build\" 7 times", "On the TV: Settings → Device Preferences → Developer options → USB debugging (on a Shield: Network debugging)")
    }

    /** What the phone shows (asked every second and a half while its page is open). */
    @Synchronized fun state(app: GlassApp): JSONObject {
        seenAt = SystemClock.elapsedRealtime()
        val st = app.settings; val dev = on(app, Global.DEVELOPMENT_SETTINGS_ENABLED); val usb = on(app, Global.ADB_ENABLED)
        val allowed = LocalShell.worked(app) || byPc(app); val key = SystemSetup.homeKeyOn(app)
        if (!Store.PLAY && !allowed) {
            if (follow == "about" && dev && !usb && KeyHub.glassioInFront) { follow = "dev"; open(app, "dev") }
            if (follow != "" && dev && usb) { follow = ""; run(app, "access") }
        }
        return JSONObject().put("shell", !Store.PLAY).put("dev", dev).put("usb", usb).put("allowed", allowed).put("waiting", waiting).put("busy", tr(busy)).put("said", tr(said))
            .put("how", org.json.JSONArray(paths(app).map(::tr)))
            .put("pc", if (!Store.PLAY && SystemSetup.isFireTv()) SystemSetup.FIRE_TV_COMMANDS.replace("  ·  ", "\n") else "")
            .put("key", key).put("home", SystemSetup.isHomeApp(app)).put("saver", SystemSetup.isScreensaver(app))
            .put("boot", st.bootStart && (key || android.provider.Settings.canDrawOverlays(app))).put("music", NowPlaying.hasAccess(app))
            .put("nuvio", app.library.nuvio.connected).put("stremio", app.cw.stremio.connected).put("trakt", app.cw.trakt.connected).put("simkl", app.cw.simkl.connected)
            .put("plays", DeviceFacts.plays(app)).put("mbps", st.lineMbps)
    }
    private fun tr(s: String) = com.glasslauncher.tv.data.I18n.tr(s)

    private fun open(app: GlassApp, what: String) =
        SystemSetup.openTvSettings(app, if (what == "about") android.provider.Settings.ACTION_DEVICE_INFO_SETTINGS else android.provider.Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS)

    /** Blocking (a sign-in takes a second or two to begin). A press on the phone; the answer is shown there. */
    fun act(app: GlassApp, j: JSONObject): String {
        val go = j.optString("go")
        when (go) {
            // (Once its settings are in front, Android lets Glassio open nothing over them: the person comes back first.)
            "about", "dev" -> { check(KeyHub.glassioInFront) { "Go back to Glassio on the TV first" }; check(open(app, go)) { "The TV has no page for that: open it as written here" }; follow = go }
            "done" -> finished = true
            "sign" -> return signIn(app, j.optString("who"))
            "speed" -> run(app, go)
            "access", "all", "key", "home", "saver", "boot", "music" -> { check(!Store.PLAY) { "Not in this version" }; run(app, go) }
            else -> error("Unknown")
        }
        return ""
    }

    private fun run(app: GlassApp, what: String) {
        if (!running.compareAndSet(false, true)) return
        said = ""; busy = if (what == "speed") "Measuring…" else "Asking the TV…"
        Bg.io("phone-setup") {
            try {
                if (what == "speed") { if (DeviceFacts.lineSpeed(app) == 0) said = "The speed couldn't be measured"; return@io }
                if (!byPc(app) && !SystemSetup.adb(app)) {
                    said = if (!SystemSetup.developerOn(app)) "Turn on USB debugging first" else if (SystemSetup.isFireTv()) "Fire TV doesn't let apps use its own ADB: see \"From a computer\""
                        else "Not allowed yet: press \"Allow Glassio\", then Always allow on the TV"
                    return@io
                }
                busy = "Setting up…"
                fun did(k: String, f: () -> Boolean) { if ((what == "all" || what == k) && !f()) said = "The TV refused a step: try it alone" }
                did("key") { SystemSetup.enableHomeKey(app) }; did("home") { SystemSetup.makeHomeApp(app) }; did("saver") { SystemSetup.makeScreensaver(app) }
                did("boot") { SystemSetup.startWithTv(app, app.settings) }; did("music") { NowPlaying.grant(app) }
                // (The TV still shows its developer page, which isn't needed any more.)
                if (!KeyHub.glassioInFront) LocalShell.run(app, "am start -n ${app.packageName}/com.glasslauncher.tv.MainActivity")
            } catch (e: Exception) { Glog.w("Setup from the phone", e); said = e.why ?: "Failed" } finally { busy = ""; running.set(false) }
        }
    }

    /** Begins a sign-in on the TV; the address to approve it at and, when it has one, its code ("address code"). */
    private fun signIn(app: GlassApp, who: String): String {
        fun until(f: () -> String?): String { repeat(80) { f()?.let { return it }; Thread.sleep(100) }; error("No answer. Try again") }
        val st = app.settings; val cw = app.cw; val me = ++turn
        return when (who) {
            "nuvio" -> { app.library.connectNuvio { }; until { app.library.nuvioUrl.value } }
            "trakt" -> { cw.connectTrakt { }; until { cw.traktCode.value }.let { "${cw.traktUrl} $it" } }
            "stremio" -> cw.stremio.startLink().let { l -> Bg.io("stremio-link") { if (cw.stremio.waitLink(l) { turn != me }) { st.cwStremio = true; cw.pollNow() } }; "${l.url} ${l.code}" }
            "simkl" -> cw.simkl.startPin().let { p -> Bg.io("simkl-link") { if (cw.simkl.waitPin(p) { turn != me }) { st.cwSimkl = true; cw.pollNow() } }; "${p.qr} ${p.code}" }
            else -> error("Unknown")
        }
    }
}
