package com.glasslauncher.tv.data

import android.os.Handler
import android.os.Looper
import androidx.compose.runtime.mutableIntStateOf
import com.glasslauncher.tv.GlassApp

/**
 * Sleep timer (his ask): the TV goes to sleep after a chosen time, whatever is on screen. Set from the side menu's
 * *Sleep timer* row, from a remote button (action "sleep": each press goes to the next time, then off) or from
 * Settings → System. A minute before the end a note says so; choosing a time again, or Off, cancels it.
 *
 * In memory only: a restart of Glassio or of the TV ends it (a timer that outlived a restart would put the TV to sleep
 * with nobody remembering why). The TV is put to sleep by the Home button service (the screen-off action every
 * accessibility service has, Android 9+), else through TV access (the remote's own sleep key).
 */
object SleepTimer {
    /** The times a press goes through, in minutes; 0: off. */
    val STEPS = listOf(0, 15, 30, 45, 60, 90, 120)
    /** Minutes left, rounded up; 0: off. A state, so a row that shows it follows it. */
    val left = mutableIntStateOf(0)
    /** The time it was set to (one of [STEPS]): the next press goes on from this, not from what is left of it. */
    @Volatile private var chosen = 0
    @Volatile private var endAt = 0L
    private val main = Handler(Looper.getMainLooper())
    private var app: GlassApp? = null
    private var warned = false
    private val tick = object : Runnable {
        override fun run() {
            val a = app ?: return
            if (endAt == 0L) { left.intValue = 0; return }
            val ms = endAt - android.os.SystemClock.elapsedRealtime()
            // (Overdue by more than a moment: the TV slept through its end, see [screenOff]. Never a sleep right after a wake.)
            if (ms < -20_000) { off(); return }
            if (ms <= 0) { off(); sleep(a); return }
            left.intValue = ((ms + 59_999) / 60_000).toInt()
            if (ms <= 60_000 && !warned) { warned = true; say(a, "The TV sleeps in a minute (sleep timer)") }
            // (Up to the last minute in steps that land on it, so the note comes with a whole minute left; then every second.)
            main.postDelayed(this, if (ms > 60_000) minOf(ms - 60_000, 15_000L).coerceAtLeast(200L) else minOf(ms, 1_000L))
        }
    }

    fun label(): String = left.intValue.let { if (it <= 0) "Off" else "$it min" }

    private fun off() { main.removeCallbacks(tick); endAt = 0L; chosen = 0; warned = false; left.intValue = 0 }

    /** The TV's screen went off (the remote, its own sleep): the timer has nothing left to do, and must not fire at the next wake. */
    fun screenOff() = main.post { if (endAt != 0L) { Glog.i("Sleep timer: off (the TV went to sleep)"); off() } }

    /** [minutes] from now (0: off). */
    fun set(a: GlassApp, minutes: Int, seconds: Int = 0) {
        app = a
        off()
        val ms = minutes * 60_000L + seconds * 1000L
        if (ms <= 0) { Glog.i("Sleep timer: off"); return }
        // (Said now, not found out at its end: nothing here can put this TV to sleep.)
        if (!canSleep(a)) { say(a, "The sleep timer needs the Home button service or TV access: Glassio settings → System"); Glog.w("Sleep timer: no way to put this TV to sleep"); return }
        chosen = minutes
        endAt = android.os.SystemClock.elapsedRealtime() + ms
        left.intValue = ((ms + 59_999) / 60_000).toInt()
        Glog.i("Sleep timer: ${ms / 1000} s")
        main.post(tick)
    }

    /** The next time after the one it was set to (15, 30 … 120, then off): what a press does. The time chosen. */
    fun next(a: GlassApp): Int = step(a, 1)
    /** One step up or down the times from the one chosen (the Settings row's ◀ ▶). */
    fun step(a: GlassApp, by: Int): Int {
        val n = STEPS[(STEPS.indexOf(if (endAt == 0L) 0 else chosen).coerceAtLeast(0) + by).mod(STEPS.size)]
        set(a, n)
        return if (endAt == 0L) 0 else n
    }

    private fun say(a: GlassApp, text: String) = main.post { runCatching { android.widget.Toast.makeText(a, I18n.tr(text), android.widget.Toast.LENGTH_LONG).show() } }

    /** The Home button service may act (in the Play build only once the person agreed to it), on Android 9+. */
    private fun service(a: GlassApp) = com.glasslauncher.tv.HomeKeyService.instance?.takeIf { android.os.Build.VERSION.SDK_INT >= 28 && (!Store.PLAY || a.settings.a11yConsent) }
    // (TV access only where it has worked before: tried for the first time at the timer's end, it would bring up the TV's
    // "Allow USB debugging?" window with nobody there.)
    private fun canSleep(a: GlassApp) = service(a) != null || LocalShell.worked(a)

    /** The TV to sleep now (Home Assistant's "TV off"). */
    fun sleepNow(a: GlassApp) = main.post { sleep(a) }
    private fun sleep(a: GlassApp) {
        Glog.i("Sleep timer: the TV goes to sleep")
        val done = service(a)?.let { svc -> runCatching { svc.performGlobalAction(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_LOCK_SCREEN) }.getOrDefault(false) } ?: false
        if (done) return
        if (!LocalShell.worked(a)) { say(a, "The sleep timer could not put the TV to sleep"); return }
        Bg.io("glass-sleep") {
            LocalShell.run(a, "input keyevent 223").onFailure { Glog.w("Sleep timer: the TV could not be put to sleep", it); say(a, "The sleep timer could not put the TV to sleep") }
        }
    }
}
