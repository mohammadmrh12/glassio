package com.glasslauncher.tv

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.view.KeyEvent
import android.view.accessibility.AccessibilityEvent

/**
 * Home button → Glassio.
 *
 * Google TV sends Home to its own launcher no matter which app is the default home. This service
 * (switched on by the user under Settings > Accessibility) receives the Home key *before* the system
 * does and consumes it, so the stock launcher never appears and there is no flash.
 * The old window-change reaction is kept only as a fallback for devices that don't deliver key events.
 */
class HomeKeyService : AccessibilityService() {
    private var lastLaunch = 0L
    private var homeDownAt = 0L
    private var longDone = false
    private val handler = android.os.Handler(android.os.Looper.getMainLooper())
    private var camera: CameraOverlay? = null
    private var multi: MultiCamOverlay? = null

    /**
     * Multi-view: at the bottom (sliding up, on the screensaver) or in the middle; [full]: the cameras page, filling
     * the screen (#30). Again closes it.
     */
    fun toggleMulti(bottom: Boolean, full: Boolean = false) {
        multi?.let { if (it.showing) { it.close(); multi = null; return } }
        val app = application as GlassApp
        val cams = MultiCamOverlay.cams(app)
        if (cams.isEmpty()) { android.widget.Toast.makeText(this, com.glasslauncher.tv.data.I18n.tr("Add a camera first: Glassio settings → Cameras"), android.widget.Toast.LENGTH_LONG).show(); return }
        multi = MultiCamOverlay(this, cams, bottom && !full, app.settings.multiSec, app.settings.multiScale, app.settings.multiLayout, full).also { it.show() }
    }

    fun closeMulti() { multi?.close(); multi = null }

    /** QA (dev key): the corner camera window on one link, without touching the cameras saved (--es cam_test <link>). */
    fun testCamera(url: String) {
        camera?.close()
        camera = CameraOverlay(this, listOf(com.glasslauncher.tv.ui.Cam("Test", url)), 20).also { it.show() }
    }
    val multiShowing get() = multi?.showing == true

    /** The corner camera from a remote button (like holding Home with "Camera"). */
    fun toggleCorner() = toggleCamera()
    /** Hold Home: what Settings → System → "Hold Home" says. */
    private val longPress = Runnable {
        longDone = true
        when ((application as? GlassApp)?.settings?.homeLong) {
            "recents" -> runCatching { startActivity(Intent(this, RecentsActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
            "library" -> openGlass("open_library")
            "menu" -> openGlass("open_menu")
            "camera" -> toggleCamera()
        }
    }

    private fun openGlass(extra: String) = runCatching {
        // MAIN + HOME, as the Home button: the same Glassio, never a second one beside it.
        startActivity(Intent(this, MainActivity::class.java).setAction(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME).putExtra(extra, true)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_REORDER_TO_FRONT or Intent.FLAG_ACTIVITY_SINGLE_TOP))
    }

    /** A doorbell pop-up (Home Assistant → [com.glasslauncher.tv.net.NotifyServer]): the corner camera with its words. */
    fun showDoorbell(cam: com.glasslauncher.tv.ui.Cam, all: List<com.glasslauncher.tv.ui.Cam>, seconds: Int, caption: Pair<String, String>?) {
        val st = (application as GlassApp).settings
        camera?.close()
        val list = listOf(cam) + all.filterNot { it.url == cam.url }
        camera = CameraOverlay(this, list, seconds, 0, st.doorbellCycleSec, st.doorbellScale, caption).also { it.show() }
        if (st.doorbellChime) Chime.play(application as GlassApp, Chime.DOORBELL)
    }

    fun closeDoorbell() { camera?.close(); camera = null }

    private fun toggleCamera() {
        camera?.let { if (it.showing) { it.close(); camera = null; return } }
        val cams = (application as GlassApp).settings.cameras.mapNotNull { com.glasslauncher.tv.ui.Cam.parse(it) }
        if (cams.isEmpty()) { android.widget.Toast.makeText(this, com.glasslauncher.tv.data.I18n.tr("Add a camera first: Glassio settings → Cameras"), android.widget.Toast.LENGTH_LONG).show(); return }
        val st = (application as GlassApp).settings
        // The camera chosen in Settings → Cameras (the first one if none is chosen or it was removed).
        val start = cams.indexOfFirst { it.url == st.cornerCamera }.coerceAtLeast(0)
        camera = CameraOverlay(this, cams, st.cameraCornerSec, start, st.cameraCycleSec, st.cameraScale).also { it.show() }
    }

    private fun enabled(): Boolean = (application as? GlassApp)?.settings?.interceptHome == true

    /** Glassio's key was allowed while Glassio waited to open (Open Glassio when the TV starts). */
    fun openAfterPrompt() { lastLaunch = 0L; showGlass() }

    private fun showGlass() {
        val now = System.currentTimeMillis()
        if (now - lastLaunch < 1000) return
        lastLaunch = now
        // (The TV can refuse for a moment, e.g. while Glassio is being updated: "Unable to find explicit activity class"
        // closed Glassio from the Home key, #127. Then the next press may try at once.)
        runCatching {
            startActivity(
                Intent(this, MainActivity::class.java)
                    .setAction(Intent.ACTION_MAIN)
                    .addCategory(Intent.CATEGORY_HOME)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_REORDER_TO_FRONT or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            )
        }.onFailure { lastLaunch = 0; com.glasslauncher.tv.data.Glog.w("Home button: Glassio couldn't be opened", it) }
    }

    /** A screensaver (any app's) is the window in front. */
    @Volatile private var dreamFront = false

    /** Home key events reach this service on this TV: the window-change fallback is then never needed. */
    private val sp by lazy { getSharedPreferences("glass_home_key", MODE_PRIVATE) }

    /** The play build: nothing is done with the service until the person agreed to what it is for. */
    private fun agreed(): Boolean = !com.glasslauncher.tv.data.Store.PLAY || (application as? GlassApp)?.settings?.a11yConsent == true

    override fun onKeyEvent(event: KeyEvent): Boolean {
        // (Every key on the TV passes here: someone is at the remote, also for windows whose keys never reach the home
        // screen (the cameras' page, the corner camera): the screensaver doesn't start under them.)
        (application as? GlassApp)?.touch()
        // (Keys the home screen never gets, the TV keyboard's above all, count for the pointer too: an air mouse held while
        // typing on the TV's keyboard drifted, and Glassio's keyboard took its place mid-word: a reviewer's find.)
        if (event.action == KeyEvent.ACTION_DOWN && !event.isFromSource(android.view.InputDevice.SOURCE_MOUSE))
            com.glasslauncher.tv.data.Health.keyAt = android.os.SystemClock.uptimeMillis()
        // An alert in the corner (a goal, a prayer time): OK opens it, Back closes it; other keys go on.
        if (Notice.showing && agreed() && Notice.key(event)) return true
        // The widgets over an app: Home closes them (and goes on as Home); any key keeps them up a while longer.
        if (com.glasslauncher.tv.ui.WidgetsOverlay.showing) {
            if (event.keyCode == KeyEvent.KEYCODE_HOME) com.glasslauncher.tv.ui.WidgetsOverlay.close() else com.glasslauncher.tv.ui.WidgetsOverlay.touched()
        }
        // The camera in the corner: Back closes it (holding Home again too); every other key goes to the app as usual.
        multi?.takeIf { it.showing }?.let { m ->
            // (Back on the cameras page leaves a camera's controls first.)
            if (event.keyCode == KeyEvent.KEYCODE_BACK) { if (event.action == KeyEvent.ACTION_UP && !m.back()) { m.close(); multi = null }; return true }
            if (m.key(event)) return true
        }
        camera?.takeIf { it.showing }?.let { c ->
            if (event.keyCode == KeyEvent.KEYCODE_BACK) { if (event.action == KeyEvent.ACTION_UP) { c.close(); camera = null }; return true }
        }
        if (!agreed()) return false
        // Glassio's own buttons (shuffle, "press the button you want"): every remote button reaches this service first.
        (application as? GlassApp)?.let { if (KeyHub.handle(it, KeyHub.idOf(event), event.action == KeyEvent.ACTION_DOWN)) return true }
        // Home over the TV's "Allow USB debugging?" window would bring Glassio over it, unanswered (see
        // LocalShell.promptUp): Home waits until it is answered (2 minutes at most, if its closing was missed).
        val shell = com.glasslauncher.tv.data.LocalShell
        if (event.keyCode == KeyEvent.KEYCODE_HOME && shell.promptUp && android.os.SystemClock.uptimeMillis() - shell.promptSeenAt < 120_000) return true
        if (event.keyCode != KeyEvent.KEYCODE_HOME || !enabled()) return false
        // (Another app's screensaver up (the TV's own): Home is left to the TV, which ends it; taken here, Glassio
        // opened under it and it stayed. Glassio's own screensaver is ended below.)
        if (dreamFront && com.glasslauncher.tv.saver.GlassDreamService.current == null) {
            // (Then Glassio, a moment later: the TV went on to its own home screen, Google TV's.)
            if (event.action == KeyEvent.ACTION_UP) { com.glasslauncher.tv.data.Glog.i("Home over another screensaver: the TV ends it, then Glassio"); handler.postDelayed({ showGlass() }, 600) }
            return false
        }
        if (!sp.getBoolean("keys", false)) sp.edit().putBoolean("keys", true).apply()
        val recents = (application as? GlassApp)?.settings?.homeLong.let { it != null && it != "off" }
        when (event.action) {
            KeyEvent.ACTION_DOWN -> if (event.repeatCount == 0) {
                homeDownAt = System.currentTimeMillis(); longDone = false
                if (recents) handler.postDelayed(longPress, 600)
            } else if (recents && !longDone && (event.flags and KeyEvent.FLAG_LONG_PRESS != 0 || System.currentTimeMillis() - homeDownAt > 500)) {
                handler.removeCallbacks(longPress); longPress.run()
            }
            KeyEvent.ACTION_UP -> {
                handler.removeCallbacks(longPress)
                // Back from an input Glassio switched to: the TV comes back to this box first.
                if (!longDone) {
                    // (The TV's screensaver up (Glassio's): it goes first, or Glassio opened under it, unseen.)
                    com.glasslauncher.tv.saver.GlassDreamService.current?.let { d -> runCatching { d.wakeUp() }; com.glasslauncher.tv.data.Glog.i("Home over the TV's screensaver: it ends") }
                    com.glasslauncher.tv.data.Inputs.comeBack(this); showGlass()
                }
                longDone = false
            }
        }
        return true
    }

    /**
     * The TV coming back from standby. After a short standby Google TV shows the app that was on screen, after a
     * longer one (minutes) it opens its own launcher instead, and nothing brought Glassio back until Home was
     * pressed. For a short while after the screen comes on, the Google TV launcher's home screen is replaced by
     * Glassio (System → "Open Glassio when the TV starts"); at any other time it is left alone (it also shows up
     * for a moment when Wi-Fi comes back, and Glassio must not jump in front of what you're watching then).
     */
    @Volatile private var screenOnAt = 0L
    @Volatile private var launcherHomeAt = 0L
    private val screenReceiver = object : android.content.BroadcastReceiver() {
        override fun onReceive(c: android.content.Context, i: Intent) {
            if (i.action != Intent.ACTION_SCREEN_ON) return
            screenOnAt = android.os.SystemClock.uptimeMillis()
            // The launcher may have come up just before this broadcast arrived.
            if (screenOnAt - launcherHomeAt < 3_000) wakeToGlass("screen on after the Google TV home")
        }
    }

    private fun wakeOn(): Boolean = enabled() && (application as? GlassApp)?.settings?.bootStart == true

    private fun wakeToGlass(why: String) {
        if (!wakeOn()) return
        com.glasslauncher.tv.data.Glog.i("Back from standby on the Google TV home: opening Glassio ($why)")
        lastLaunch = 0L
        showGlass()
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event?.eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED || !agreed()) return
        // The window on screen, for Nuvio's playback sent to Home Assistant.
        event.packageName?.toString()?.let { p ->
            // (Not the TV's own panels and keyboards: they come and go over the app.)
            // (Nor Glassio's own windows over an app: its alert card, the widgets and the cameras over apps.)
            if (p != packageName && p != "com.android.systemui" && !p.contains("inputmethod") && !p.contains("katniss")) KeyHub.frontPackage = p
            com.glasslauncher.tv.data.NuvioWatch.onWindow(p, event.className?.toString().orEmpty())
            // Recent apps without ADB: the app now on screen.
            (application as? GlassApp)?.let { a -> com.glasslauncher.tv.data.AppHistory.onFront(this, p) { k -> a.apps.apps.value.any { it.pkg == k } } }
            // The app the TV opens itself for a raw remote button just pressed: closed.
            (application as? GlassApp)?.let { a -> com.glasslauncher.tv.data.RawKeys.onFront(this, a.settings, p) }
        }
        // The TV's "Allow USB debugging?" window: nothing of Glassio comes over it (see LocalShell.promptUp). It comes as
        // SystemUI's android.app.Dialog on the Streamer (the activity is UsbDebuggingActivity); a SystemUI dialog only
        // counts while Glassio's own connection is waiting for that answer.
        val shell = com.glasslauncher.tv.data.LocalShell
        val wPkg = event.packageName?.toString().orEmpty()
        val wCls = event.className?.toString().orEmpty()
        android.util.Log.i("GlassA11y", "window $wPkg $wCls")
        // (A screensaver's window comes as its app's FrameLayout, not as an activity: the app the TV has as its screensaver.)
        if (wPkg.isNotEmpty()) dreamFront = wCls == "android.service.dreams.DreamActivity" || (wCls == "android.widget.FrameLayout" &&
            runCatching { android.provider.Settings.Secure.getString(contentResolver, "screensaver_components") }.getOrNull().orEmpty().split(',').any { it.substringBefore('/') == wPkg })
        val justClosed = android.os.SystemClock.uptimeMillis() - shell.promptClosedAt < 5_000
        if (wPkg == "com.android.systemui" && (wCls.contains("UsbDebugging") || (wCls == "android.app.Dialog" && (shell.asking() || justClosed)))) {
            if (!shell.promptUp) { com.glasslauncher.tv.data.Glog.i("The TV asks: Allow USB debugging (Glassio stays behind it)"); shell.promptSeenAt = android.os.SystemClock.uptimeMillis() }
            shell.promptUp = true
        } else if (wPkg.isNotEmpty() && wPkg != "com.android.systemui" && (shell.promptUp ||
                // (Not seen coming up: only another app's window counts. Glassio's own change under it (the TCL never
                // reports the window: its profile chooser and screensaver did).)
                (wPkg != packageName && (shell.askedAt != 0L || (shell.waitedMs() > 3_000 && !android.os.Build.MANUFACTURER.equals("Amazon", true)))))) {
            // (Fire TV's adb at 127.0.0.1 waits without any window (#14): there only a window seen counts.)
            // Answered (or gone): another app's window is in front again. (Also when the window was up before this
            // service started (a TV start): a connection waiting this long is the TV asking.) The TV may bring up the
            // next window of its queue right after (its home showed for a moment between two), and Allow reaches the
            // waiting connection a moment later: decided 2 s on.
            if (android.os.SystemClock.uptimeMillis() - shell.promptClosedAt > 1_000) com.glasslauncher.tv.data.Glog.i("The TV's Allow USB debugging window closed")
            shell.promptClosedAt = android.os.SystemClock.uptimeMillis()
            shell.promptUp = false; shell.askedAt = 0L
            android.os.Handler(android.os.Looper.getMainLooper()).postDelayed({
                if (shell.promptUp) return@postDelayed
                // Not accepted: Cancel (the connection would wait for nothing). Not asked again (LocalShell.open).
                if (shell.waiting()) shell.cancelled = true
                else if (shell.openAfterPrompt) { shell.openAfterPrompt = false; lastLaunch = 0L; showGlass() }
            }, 2000)
        }
        if (!enabled()) return
        val pkg = event.packageName?.toString() ?: return
        val prev = lastFront
        lastFront = pkg
        if (pkg != "com.google.android.apps.tv.launcherx" && pkg != "com.google.android.tvlauncher") return
        val launcherHome = event.className?.toString().orEmpty().let { it.contains("HomeActivity") || it.contains("MainActivity") || it.contains("LauncherActivity") }
        // Back out of the Jellyfin app (opened from Glassio) lands on the TV's own home (it starts its screens "on
        // home"): Glassio again, as Back from any other app (#27).
        if (launcherHome && prev == com.glasslauncher.tv.data.Jellyfin.PKG && System.currentTimeMillis() - com.glasslauncher.tv.data.Jellyfin.openedAt < 6 * 3600_000L) {
            com.glasslauncher.tv.data.Jellyfin.openedAt = 0L
            // (As it was left: the search, the Library, the selection.)
            openGlass("keep_place"); return
        }
        if (launcherHome) {
            val now = android.os.SystemClock.uptimeMillis()
            launcherHomeAt = now
            if (now - screenOnAt < 20_000) { wakeToGlass("launcher home after screen on"); return }
        }
        // The fallback brought Glassio to the front whenever the Google TV launcher showed any window of its own
        // (for example when Wi-Fi dropped and came back), even while you were watching. Where the Home key
        // reaches this service it is never needed; elsewhere only the launcher's main screen counts.
        if (sp.getBoolean("keys", false)) return
        val cls = event.className?.toString().orEmpty()
        if (!cls.contains("MainActivity") && !cls.contains("HomeActivity") && !cls.contains("LauncherActivity")) return
        // Only reached when the Home key was not filtered above (e.g. Home from the Google TV remote app).
        if (System.currentTimeMillis() - homeDownAt < 1500) return
        showGlass()
    }

    /** The app whose window was on screen before the one now (for Back out of Jellyfin). */
    @Volatile private var lastFront = ""

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
        runCatching { registerReceiver(screenReceiver, android.content.IntentFilter(Intent.ACTION_SCREEN_ON)) }.onFailure { com.glasslauncher.tv.data.Glog.w("Home key service: screen receiver", it) }
        // Ask for key events explicitly; some TV builds ignore the flag from the XML alone.
        serviceInfo = serviceInfo.apply {
            flags = flags or android.accessibilityservice.AccessibilityServiceInfo.FLAG_REQUEST_FILTER_KEY_EVENTS
        }
        // Window changes of every app (not only the Google TV launcher's): Recent apps without ADB and Nuvio's
        // playback for Home Assistant both read which app is on screen (a window change is a rare, small event).
        runCatching { serviceInfo = serviceInfo.apply { packageNames = null } }
        // The TV has just started (#65): this service comes up after the screen came on, so its "screen on" never
        // arrived and the Google TV home that shows was taken for an ordinary one (Glassio didn't open, or only late
        // from the boot broadcast, which Android may hold back). In the first minutes after a start it counts as one.
        if (android.os.SystemClock.elapsedRealtime() < 180_000) {
            screenOnAt = android.os.SystemClock.uptimeMillis()
            // (Within the first two minutes, Glassio not in front yet: opened from here, which Android allows a service
            // like this one even in the background; the boot broadcast's own try may have been held back.)
            if (android.os.SystemClock.elapsedRealtime() < 120_000 && !KeyHub.homeInFront) wakeToGlass("the TV started")
        }
    }

    override fun onInterrupt() {}

    companion object {
        /** The running service (the doorbell pop-up is drawn by it). */
        @Volatile var instance: HomeKeyService? = null
    }

    override fun onDestroy() {
        com.glasslauncher.tv.ui.WidgetsOverlay.close()
        if (instance === this) instance = null
        runCatching { unregisterReceiver(screenReceiver) }
        super.onDestroy()
    }
}
