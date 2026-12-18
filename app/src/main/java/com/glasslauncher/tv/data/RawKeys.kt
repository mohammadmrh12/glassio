package com.glasslauncher.tv.data

import android.content.Context
import com.glasslauncher.tv.GlassApp

/**
 * Remote buttons the TV's own system takes before any app sees them (#43, #45, #48: a Homatics Box R 4K Plus opens
 * Netflix from `PhoneWindowManager.launchNetflix`; the button sends HID usage 0x0C0078, KEY_UNKNOWN to Linux, and no
 * key event ever reaches an app or an accessibility service). Glassio reads them below Android, through the TV's own
 * adb (TV access): `getevent` while such a button is mapped.
 *
 * - **Known by** their HID usage (`MSC_SCAN`), as an id below [BASE] (Android scan codes are small negative ids, key
 *   codes positive: see `KeyHub.idOf`). Learnt by the learning window when a raw press comes with no key behind it
 *   ([KeyProbe]).
 * - **A press** goes through `KeyHub.handle` like any button (press, double press, hold).
 * - **The app the system opens for it** (learnt from the log: started by the system, uid 1000, right after the press;
 *   `rawLaunches`) is stopped when it comes up within a few seconds of a press, so the job set for the button stays.
 * - **Asleep:** the press also wakes the TV, before the watcher is back. On the screen coming on, the log of the last
 *   seconds says whether the system just opened that app: then the button's job runs and that app is stopped too.
 */
object RawKeys {
    const val BASE = 100_000_000
    fun isRaw(id: Int) = id <= -BASE
    fun idOf(usage: Int) = -(BASE + usage)
    fun usageOf(id: Int) = -id - BASE

    /**
     * The keys that move around the TV (OK, the arrows, Back, Home, power, the volume), as Linux names them and as a
     * remote's HID usage: never a raw button. One learnt as such (#137: OK, 0C0041, on 5.6.0) did its job at every
     * press, on top of being OK.
     */
    private val NAV_NAMES = setOf("KEY_SELECT", "KEY_OK", "KEY_ENTER", "KEY_KPENTER", "KEY_UP", "KEY_DOWN", "KEY_LEFT", "KEY_RIGHT", "KEY_BACK", "KEY_ESC",
        "KEY_HOMEPAGE", "KEY_HOME", "KEY_POWER", "KEY_SLEEP", "KEY_WAKEUP", "KEY_VOLUMEUP", "KEY_VOLUMEDOWN", "KEY_MUTE",
        "BTN_LEFT", "BTN_MOUSE", "BTN_A", "BTN_SOUTH", "BTN_DPAD_UP", "BTN_DPAD_DOWN", "BTN_DPAD_LEFT", "BTN_DPAD_RIGHT")
    private val NAV_USAGES = setOf(
        // Consumer page: Menu Pick, Up, Down, Left, Right, Escape, AC Home, AC Back, Power, Sleep, Volume up, down, Mute.
        0x0C0041, 0x0C0042, 0x0C0043, 0x0C0044, 0x0C0045, 0x0C0046, 0x0C0223, 0x0C0224, 0x0C0030, 0x0C0032, 0x0C00E9, 0x0C00EA, 0x0C00E2,
        // Keyboard page: Enter, keypad Enter, Escape, Right, Left, Down, Up, Power. Generic desktop: power, sleep. Button 1.
        0x070028, 0x070058, 0x070029, 0x07004F, 0x070050, 0x070051, 0x070052, 0x070066, 0x010081, 0x010082, 0x090001)
    fun isNav(usage: Int, name: String = "") = usage in NAV_USAGES || name in NAV_NAMES
    /** The key's name in a `getevent -l` line ("… EV_KEY  KEY_SELECT  DOWN"). */
    fun keyNameOf(line: String): String = line.trim().split(Regex("\\s+")).let { it.getOrNull(it.size - 2) }.orEmpty()

    /** Takes a button's jobs away (every kind of press, and Glassio's own three buttons). */
    private fun forget(st: Settings, id: Int) {
        RemoteMap.remove(st, id)
        if (st.shuffleKey == id) st.shuffleKey = 0
        if (st.multiKey == id) st.multiKey = 0
        if (st.cornerKey == id) st.cornerKey = 0
        st.rawLaunches = st.rawLaunches.filterNot { it.substringBefore('=') == id.toString() }
        Glog.i("Raw buttons: ${"%06X".format(usageOf(id))} moves around the TV (OK, an arrow, Back, Home): its job is removed")
    }
    /** At the start: a navigation key learnt as a raw button by an earlier version loses that job (#137). */
    fun dropNav(st: Settings) { mapped(st).filter { isNav(usageOf(it)) }.forEach { forget(st, it) } }

    /** The last press of a mapped raw button: its app (from rawLaunches) is stopped if it comes up soon after. */
    @Volatile var pressedAt = 0L
    @Volatile private var pressedId = 0
    @Volatile private var running = false
    @Volatile private var kick = 0L
    /** What the watcher is doing, for problem reports: not started, waiting (nothing mapped), watching, no TV access, dropped. */
    @Volatile private var state = "not started"
    private fun setState(s: String, log: String? = null) { if (state != s) { state = s; log?.let { Glog.i("Raw buttons: $it") } } }
    /** For problem reports (#52): how many raw buttons are set, the apps the TV opens for them, and the watcher's state. */
    fun status(st: Settings): String = "${mapped(st).size} set · ${st.rawLaunches.joinToString(",") { it.substringAfter('=') }.ifBlank { "no app" }} · $state"
    private val main = android.os.Handler(android.os.Looper.getMainLooper())
    private class StopWatching : RuntimeException("no raw button mapped")

    // ---- A held volume button (#155). With an accessibility service that asks for the remote's keys, Android on a TV changes the
    // volume inside that key filter (KeyboardInterceptor.getEventDelay -> PhoneWindowManager.interceptKeyBeforeDispatching ->
    // AudioService.handleVolumeKey) and drops the press there: it never reaches the queue where a held key's repeats are made, nor
    // the service. One step however long it is held. The remote is read here; the steps after the first are Glassio's.
    private var volAm: android.media.AudioManager? = null
    private var volDir = 0; private var volFrom = 0L; private var volSeen = -1; private var volLast = -1; private var volSteps = 0

    /** Whether Glassio makes the next step of a held volume button ([first]: none made yet in this hold). */
    fun volumeStep(first: Boolean, now: Int, seen: Int, last: Int, max: Int, fixed: Boolean, heldMs: Long): Boolean = when {
        fixed || heldMs > 8_000 || now >= max -> false  // not this device's own volume (a soundbar, the TV set over HDMI), too long, the top
        first -> now == seen                             // it moved since it was looked at: the TV repeats by itself
        else -> now != last                              // the step before changed nothing: the bottom, or not its own volume
    }
    private val volLook = Runnable { volSeen = volAm?.getStreamVolume(android.media.AudioManager.STREAM_MUSIC) ?: -1 }
    private val volTick = object : Runnable {
        override fun run() {
            val am = volAm ?: return
            val v = am.getStreamVolume(android.media.AudioManager.STREAM_MUSIC)
            if (volDir == 0 || !volumeStep(volSteps == 0, v, volSeen, volLast, am.getStreamMaxVolume(android.media.AudioManager.STREAM_MUSIC), am.isVolumeFixed,
                    android.os.SystemClock.uptimeMillis() - volFrom)) { volDir = 0; return }
            volLast = v; volSteps++
            runCatching { am.adjustSuggestedStreamVolume(volDir, android.media.AudioManager.STREAM_MUSIC, android.media.AudioManager.FLAG_SHOW_UI) }
            main.postDelayed(this, 70)
        }
    }
    /** A volume button went down ([dir] 1 up, -1 down) or was let go (0; also when the remote can no longer be read). Main thread. */
    private fun volume(app: GlassApp, dir: Int) {
        main.removeCallbacks(volLook); main.removeCallbacks(volTick)
        if (volSteps > 0) Glog.i("Volume held: $volSteps steps made by Glassio")
        volDir = 0; volSteps = 0; volLast = -1; volSeen = -1
        if (dir == 0 || !app.settings.volumeHold) return
        volAm = app.getSystemService(android.media.AudioManager::class.java) ?: return
        volDir = dir; volFrom = android.os.SystemClock.uptimeMillis()
        main.postDelayed(volLook, 250)
        // (After the TV's own first repeat would have come: where it repeats by itself the volume has moved by then.)
        main.postDelayed(volTick, android.view.ViewConfiguration.getKeyRepeatTimeout() + 200L)
    }
    /** The setting changed: the watcher looks again at once. */
    fun wake() { kick = android.os.SystemClock.uptimeMillis() }

    // (Glassio's own Shuffle / Multi-view / Corner camera buttons too: they learn through the same window.)
    private fun mapped(st: Settings) = (RemoteMap.all(st).map { it.code } + listOf(st.shuffleKey, st.multiKey, st.cornerKey)).filter { isRaw(it) }.distinct()
    fun launchOf(st: Settings, id: Int): String? = st.rawLaunches.firstOrNull { it.substringBefore('=') == id.toString() }?.substringAfter('=')?.takeIf { it.isNotBlank() }
    fun setLaunch(st: Settings, id: Int, pkg: String) { st.rawLaunches = st.rawLaunches.filterNot { it.substringBefore('=') == id.toString() } + "$id=$pkg" }

    /** Starts the watcher (once; it waits while nothing is mapped). */
    fun start(app: GlassApp) {
        if (running) return
        running = true
        runCatching { dropNav(app.settings) }.onFailure { Glog.w("Raw buttons: old jobs", it) }
        Bg.io("glass-raw-keys") {
            var wait = 5_000L
            while (true) {
                if (mapped(app.settings).isEmpty() && !(app.settings.volumeHold && LocalShell.worked(app))) { setState("waiting"); pause(15_000); continue }
                val began = android.os.SystemClock.uptimeMillis()
                runCatching { watch(app) }.onFailure { if (it !is StopWatching) Glog.w("Raw buttons", it) }
                main.post { volume(app, 0) }   // the remote can't be read any more: no step goes on without its release
                if (state == "watching") setState("dropped", "the connection to the remote ended, trying again")
                // (A connection that lasted resets the wait; one that drops at once waits longer each time.)
                wait = if (android.os.SystemClock.uptimeMillis() - began > 60_000) 5_000L else (wait * 2).coerceAtMost(60_000L)
                pause(wait)
            }
        }
    }

    /** The screen came on: the watcher tries again at once, and a press that woke the TV is looked for. */
    fun screenOn(app: GlassApp) {
        kick = android.os.SystemClock.uptimeMillis()
        if (mapped(app.settings).isEmpty()) return
        Bg.io("glass-raw-wake") { wokeByButton(app) }
    }

    private suspend fun pause(ms: Long) {
        val from = android.os.SystemClock.uptimeMillis()
        while (android.os.SystemClock.uptimeMillis() - from < ms) {
            if (kick > from) return
            kotlinx.coroutines.delay(1000)
        }
    }

    private fun watch(app: GlassApp) {
        // (Said once, not at every try: before, a TV access that didn't answer left nothing in the log, #52.)
        if (LocalShell.run(app, "true").isFailure) { setState("no TV access", "TV access didn't answer, trying again later"); return }
        state = "watching"
        Glog.i("Raw buttons: watching the remote (${mapped(app.settings).size} mapped)")
        val scan = HashMap<String, Int>()
        LocalShell.stream(app, "getevent -l 2>/dev/null | grep -E 'EV_KEY|EV_MSC'") { line ->
            val dev = line.substringBefore(':').trim()
            when {
                "MSC_SCAN" in line -> line.trim().split(Regex("\\s+")).lastOrNull()?.toIntOrNull(16)?.let { scan[dev] = it }
                "EV_KEY" in line && (line.trimEnd().endsWith("DOWN") || line.trimEnd().endsWith("UP")) -> {
                    // (A volume button: its held steps, #155. Never a raw button.)
                    val vol = keyNameOf(line)
                    if (vol == "KEY_VOLUMEUP" || vol == "KEY_VOLUMEDOWN") {
                        val dir = if (!line.trimEnd().endsWith("DOWN")) 0 else if (vol == "KEY_VOLUMEUP") 1 else -1
                        main.post { volume(app, dir) }; return@stream
                    }
                    val usage = scan[dev] ?: return@stream
                    val id = idOf(usage)
                    // (The last raw button removed: the stream ends here, its adb connection with it.)
                    val ids = mapped(app.settings)
                    if (ids.isEmpty() && !app.settings.volumeHold) throw StopWatching()
                    // (While a button is being learnt the learning window reads the remote itself.)
                    if (com.glasslauncher.tv.KeyHub.capture != null || id !in ids) return@stream
                    // (A remote whose OK or arrow has another number than the known ones: told by the key's name here.)
                    if (isNav(usage, keyNameOf(line))) { main.post { forget(app.settings, id) }; return@stream }
                    val down = line.trimEnd().endsWith("DOWN")
                    if (down) { pressedAt = android.os.SystemClock.uptimeMillis(); pressedId = id }
                    // (On the main thread, as every other button: KeyHub's press timers are main-thread state.)
                    main.post { com.glasslauncher.tv.KeyHub.handle(app, id, down) }
                }
            }
        }
    }

    /**
     * A window came to the front (from the Home button service): the app the system opens for a raw button, right
     * after its press, is stopped (the button's own job stays in front, or what was there before comes back).
     */
    fun onFront(ctx: Context, st: Settings, pkg: String) {
        if (android.os.SystemClock.uptimeMillis() - pressedAt > 4_000) return
        if (pkg != launchOf(st, pressedId)) return
        // (Unless the button's own job opens that very app: then it stays.)
        if (RemoteMap.all(st).any { it.code == pressedId && it.action == "app:$pkg" }) return
        pressedAt = 0L
        Glog.i("Raw buttons: the TV opened $pkg for the button: closed")
        Bg.io("glass-raw-close") { LocalShell.run(ctx, "am force-stop $pkg") }
    }

    /** After the screen comes on: did the system open a mapped button's app in the last seconds (the press woke it)? */
    private suspend fun wokeByButton(app: GlassApp) {
        val st = app.settings
        val apps = mapped(st).mapNotNull { id -> launchOf(st, id)?.let { it to id } }.toMap()
        if (apps.isEmpty()) return
        // (The watcher already saw the press (its connection lived through the sleep): not twice.)
        if (android.os.SystemClock.uptimeMillis() - pressedAt < 30_000) return
        // (TV access comes back a moment after the screen: tried for 20 s.)
        // (`|| true`: grep finding nothing is no failure, which made the shell reconnect ten times at each wake.)
        var log: String? = null
        for (i in 0 until 10) {
            log = LocalShell.run(app, "logcat -d -v epoch -t 3000 2>/dev/null | grep 'START u0' | grep 'from uid 1000' || true").getOrNull()
            if (log != null) break
            kotlinx.coroutines.delay(2000)
        }
        val now = System.currentTimeMillis() / 1000.0
        val hit = log.orEmpty().lines().lastOrNull { l ->
            val t = l.trim().substringBefore(' ').toDoubleOrNull() ?: return@lastOrNull false
            now - t < 25 && apps.keys.any { "pkg=$it " in l || "cmp=$it/" in l }
        } ?: return
        val pkg = apps.keys.first { "pkg=$it " in hit || "cmp=$it/" in hit }
        val id = apps.getValue(pkg)
        Glog.i("Raw buttons: the TV woke with $pkg (the button's press): its job instead")
        LocalShell.run(app, "am force-stop $pkg")
        RemoteMap.find(st, id)?.let { m -> android.os.Handler(android.os.Looper.getMainLooper()).post { RemoteMap.run(app, m) } }
    }
}
