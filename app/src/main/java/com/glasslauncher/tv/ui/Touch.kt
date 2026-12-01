package com.glasslauncher.tv.ui

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.focus.focusRequester

/**
 * Touch on a tablet (his ask: tablets only, not phones; a TV is never touched by any of this). Glassio is built for the
 * remote, so a finger is turned into the remote's own presses:
 * - a tap on anything that takes OK selects it and presses OK; a long press holds OK ([tvPress]);
 * - a swipe where nothing scrolls by itself (the dock, the carousel, an app's rows, the widgets) is arrow presses in
 *   its direction, one per step of the finger ([touchSwipes]); lists that scroll by finger (Settings, the menu) keep it.
 * On when the device has a touchscreen and isn't a TV (*Touch*, System: Automatic / On / Off).
 */
object Touch {
    @Volatile var on = false
    /** Worked out at start (MainActivity): [setting] "auto" / "on" / "off". */
    fun decide(ctx: android.content.Context, setting: String) {
        val tv = (ctx.getSystemService(android.app.UiModeManager::class.java)?.currentModeType == android.content.res.Configuration.UI_MODE_TYPE_TELEVISION) ||
            ctx.packageManager.hasSystemFeature(android.content.pm.PackageManager.FEATURE_LEANBACK)
        val screen = ctx.packageManager.hasSystemFeature(android.content.pm.PackageManager.FEATURE_TOUCHSCREEN)
        on = when (setting) { "on" -> true; "off" -> false; else -> screen && !tv }
        com.glasslauncher.tv.data.Glog.i("Touch: ${if (on) "on" else "off"} (setting $setting, touchscreen $screen, TV $tv)")
    }
}

/**
 * What a swipe means where it is (his asks): set by the screens. Each returns true when it used the swipe.
 * - [horizontal]: anywhere across: the carousel's slides, your own background's photos and videos, the screensaver.
 * - [topRight]: down from the top-right corner: the menu. [topMiddle]: down from the top's middle: the island.
 * - [bottomUp]: up from the bottom edge: the hidden dock, else the Library; on the screensaver the cameras.
 */
object TouchActions {
    /** (dir, where it started down the screen 0..1.) */
    @Volatile var horizontal: (Int, Float) -> Boolean = { _, _ -> false }
    @Volatile var topRight: () -> Boolean = { false }
    @Volatile var topMiddle: () -> Boolean = { false }
    @Volatile var bottomUp: () -> Boolean = { false }
}

/**
 * The swipes that no list took, read on the final pass (a list that scrolls by itself has taken the move by then):
 * first what it means where it started ([TouchActions]: an edge, or across where the screen has its own use for it),
 * else arrow presses sent to the screen ([send], the activity's own key path), one per [step] px of the finger, the
 * way the finger went (to the left: ▶, the content follows the finger).
 */
fun Modifier.touchSwipes(step: Float, send: (Int) -> Unit): Modifier = if (!Touch.on) this else pointerInput(Unit) {
    awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Final)
        val w = size.width.toFloat(); val h = size.height.toFloat()
        val sx = down.position.x; val sy = down.position.y
        val top = sy < h * 0.12f; val bottom = sy > h * 0.86f
        var dx = 0f; var dy = 0f
        var axis = 0  // 0 not yet, 1 across, 2 up and down, -1 done (used, or a list's)
        while (true) {
            val ev = awaitPointerEvent(PointerEventPass.Final)
            val ch = ev.changes.firstOrNull() ?: break
            if (!ch.pressed) break
            // (Taken by a list or a slider of its own: theirs.)
            if (ch.isConsumed) { axis = -1; continue }
            if (axis < 0) continue
            val d = ch.positionChange()
            dx += d.x; dy += d.y
            if (axis == 0 && (kotlin.math.abs(dx) > step / 3 || kotlin.math.abs(dy) > step / 3)) {
                axis = if (kotlin.math.abs(dx) >= kotlin.math.abs(dy)) 1 else 2
                // One gesture, one use: an edge's, or the screen's own across.
                val used = when {
                    axis == 2 && top && dy > 0 && sx > w * 0.72f -> TouchActions.topRight()
                    axis == 2 && top && dy > 0 && sx in w * 0.3f..w * 0.7f -> TouchActions.topMiddle()
                    axis == 2 && bottom && dy < 0 -> TouchActions.bottomUp()
                    axis == 1 -> TouchActions.horizontal(if (dx < 0) 1 else -1, sy / h)
                    else -> false
                }
                if (used) { axis = -1; continue }
            }
            if (axis == 1) while (kotlin.math.abs(dx) >= step) {
                send(if (dx < 0) android.view.KeyEvent.KEYCODE_DPAD_RIGHT else android.view.KeyEvent.KEYCODE_DPAD_LEFT); dx -= kotlin.math.sign(dx) * step }
            if (axis == 2) while (kotlin.math.abs(dy) >= step) {
                send(if (dy < 0) android.view.KeyEvent.KEYCODE_DPAD_DOWN else android.view.KeyEvent.KEYCODE_DPAD_UP); dy -= kotlin.math.sign(dy) * step }
        }
    }
}

/** The activity's own key path for a finger's presses (set by MainActivity). */
object TouchKeys {
    @Volatile var send: ((android.view.KeyEvent) -> Unit)? = null
    fun press(code: Int, long: Boolean = false) {
        val s = send ?: return
        val t = android.os.SystemClock.uptimeMillis()
        s(android.view.KeyEvent(t, t, android.view.KeyEvent.ACTION_DOWN, code, 0))
        // (Held: a repeat, as the remote sends while OK is held: what a long press means to every element.)
        if (long) s(android.view.KeyEvent(t, t + 500, android.view.KeyEvent.ACTION_DOWN, code, 1))
        s(android.view.KeyEvent(t, android.os.SystemClock.uptimeMillis(), android.view.KeyEvent.ACTION_UP, code, 0))
    }
}

/**
 * [focusable] that a finger can use too (a tablet: Touch.on): a tap selects it and presses OK, a long press holds OK,
 * through the element's own key handling (each element of Glassio reads the remote's OK itself).
 */
@androidx.compose.runtime.Composable
fun Modifier.tapFocusable(): Modifier {
    if (!Touch.on) return this.focusable()
    val req = androidx.compose.runtime.remember { androidx.compose.ui.focus.FocusRequester() }
    return this.focusRequester(req).pointerInput(Unit) {
        detectTapGestures(
            onTap = { runCatching { req.requestFocus() }; TouchKeys.press(android.view.KeyEvent.KEYCODE_DPAD_CENTER) },
            onLongPress = { runCatching { req.requestFocus() }; TouchKeys.press(android.view.KeyEvent.KEYCODE_DPAD_CENTER, long = true) })
    }.focusable()
}
