package com.glasslauncher.tv.ui

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.ui.Modifier
import androidx.compose.runtime.getValue
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.input.pointer.isPrimaryPressed
import androidx.compose.ui.input.pointer.isSecondaryPressed
import androidx.compose.ui.input.pointer.isBackPressed
import androidx.compose.ui.input.pointer.isTertiaryPressed
import androidx.compose.ui.input.pointer.isForwardPressed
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
    /**
     * A mouse is connected (an air mouse, #141): its clicks work as a finger's taps do on a tablet (select, then OK; a long
     * press holds OK), on a TV too. Snapshot state: the screens take clicks from the moment one is connected and stop when it
     * goes. Swipes, the landscape lock and the edges' gestures stay a tablet's ([on]). Not with *Touch* Off.
     */
    val mouse = androidx.compose.runtime.mutableStateOf(false)
    /** When a mouse button was last pressed in one of Glassio's windows ([mouseRoot]). */
    @Volatile var pressedAt = 0L
    /** The selection moving now comes from a mouse's click (not the arrows): a list keeps the clicked row under the pointer. */
    fun justClicked() = android.os.SystemClock.uptimeMillis() - pressedAt < 700
    /** A tap (a finger's, or a mouse's click) selects and presses. Read in composition: it follows a mouse coming or going. */
    val taps: Boolean get() = on || mouse.value
    /** When the pointer itself last moved ([PointerEdges.feed]); the page moving under a still pointer doesn't count. */
    @Volatile var movedAt = 0L
    /** The pointer moved a moment ago: what it rests on may take the selection ([hoverSelects]). */
    fun pointerMoving() = android.os.SystemClock.uptimeMillis() - movedAt < 150
    /** When the pointer last gave the selection to what it rests on. */
    @Volatile var pointerFocusAt = 0L
    /**
     * The selection moving now is the pointer's, not the remote's or the wheel's: the strip dock keeps its place for it
     * (it slid the app pointed at to the middle, so another app came under the pointer, which took the selection, …).
     */
    fun byPointer(): Boolean {
        val at = pointerFocusAt
        return android.os.SystemClock.uptimeMillis() - at < 300 && com.glasslauncher.tv.data.Health.keyAt < at
    }
    /** The home screen is up and nothing is over it (no menu, folder, list, board; set by the home screen): only then
     *  does the pointer select on it, or its edges act. */
    @Volatile var homeFree: () -> Boolean = { false }
    /** The wheel goes along a row here (◀ ▶): the dock (not the column) and the pages of one row above it (set by the home screen). */
    @Volatile var wheelAcross: () -> Boolean = { false }
    /** When a mouse's own Back came as a key (its side button; on some TVs its right one): Glassio's Back for it then isn't sent. */
    @Volatile var mouseBackAt = 0L
    /** When Glassio sent Back for a mouse's right button: a TV's own Back for the same press, right after it, is dropped. */
    @Volatile var ourBackAt = 0L
    /** The TV's own Back for a mouse was dropped at its press: its release goes too (never one without the other). */
    @Volatile private var droppedDown = false
    /** A key from a mouse (a TV that makes its buttons keys): Back is noted, and one right after Glassio's own is the same press. */
    fun mouseKey(e: android.view.KeyEvent): Boolean {
        if (e.keyCode != android.view.KeyEvent.KEYCODE_BACK || !e.isFromSource(android.view.InputDevice.SOURCE_MOUSE)) return false
        val now = android.os.SystemClock.uptimeMillis()
        if (e.action == android.view.KeyEvent.ACTION_DOWN) {
            if (e.repeatCount == 0) { mouseBackAt = now; droppedDown = now - ourBackAt < 600 }
            return droppedDown
        }
        return droppedDown.also { droppedDown = false }
    }
    @Volatile private var setting = "auto"
    @Volatile private var watching = false

    /** Follows the TV's input devices for a mouse (once per process). */
    fun watchMice(ctx: android.content.Context) {
        if (watching) return
        val im = ctx.getSystemService(android.hardware.input.InputManager::class.java) ?: return
        watching = true
        val check = {
            val has = setting != "off" && android.view.InputDevice.getDeviceIds().any { id ->
                android.view.InputDevice.getDevice(id)?.let { d -> !d.isVirtual && d.supportsSource(android.view.InputDevice.SOURCE_MOUSE) } == true }
            if (mouse.value != has) {
                mouse.value = has
                com.glasslauncher.tv.data.Glog.i(if (has) "Touch: a mouse is connected, its clicks press" else "Touch: no mouse now")
            }
        }
        im.registerInputDeviceListener(object : android.hardware.input.InputManager.InputDeviceListener {
            override fun onInputDeviceAdded(deviceId: Int) { check() }
            override fun onInputDeviceRemoved(deviceId: Int) { check() }
            override fun onInputDeviceChanged(deviceId: Int) { check() }
        }, android.os.Handler(android.os.Looper.getMainLooper()))
        check()
    }

    /** Worked out at start (MainActivity): [setting] "auto" / "on" / "off". */
    fun decide(ctx: android.content.Context, setting: String) {
        this.setting = setting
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

/**
 * Whether a mouse's event wakes a screensaver (his report: the right button's Back started it and it went again at once).
 * Android tells that the pointer came in right after every click, and an air mouse is never quite still: neither is
 * someone back. A press, the wheel, or the pointer really moved ([slop] past where it first showed while the screensaver
 * was up, counted from the mouse's own movement too, so a pointer held at the screen's edge still counts) is; nothing of
 * the pointer's moves in the first second ([since]: when the screensaver started), the click that started it still
 * settling. One per screensaver window; [reset] while none shows.
 */
class PointerWake(private val slop: Float, private val since: () -> Long) {
    private var ax = Float.NaN; private var ay = Float.NaN; private var at = 0L
    private var rx = 0f; private var ry = 0f
    fun reset() { ax = Float.NaN; ay = Float.NaN; rx = 0f; ry = 0f }
    fun wakes(ev: android.view.MotionEvent): Boolean {
        // (A joystick, a knob: as before, any of it.)
        if (!ev.isFromSource(android.view.InputDevice.SOURCE_CLASS_POINTER)) return true
        return when (ev.actionMasked) {
            android.view.MotionEvent.ACTION_HOVER_ENTER, android.view.MotionEvent.ACTION_HOVER_EXIT, android.view.MotionEvent.ACTION_BUTTON_RELEASE -> false
            android.view.MotionEvent.ACTION_HOVER_MOVE -> {
                val now = android.os.SystemClock.uptimeMillis()
                if (now - since() < 1000) { reset(); return false }
                // (So far within a second: an air mouse left lying there drifts slowly, and in time that came to as much.)
                if (ax.isNaN() || now - at > 1000) { ax = ev.x; ay = ev.y; at = now; rx = 0f; ry = 0f; return false }
                rx += ev.getAxisValue(android.view.MotionEvent.AXIS_RELATIVE_X); ry += ev.getAxisValue(android.view.MotionEvent.AXIS_RELATIVE_Y)
                kotlin.math.hypot(ev.x - ax, ev.y - ay) > slop || kotlin.math.hypot(rx, ry) > slop
            }
            else -> true
        }
    }
}

/**
 * The mouse's pointer at the screen's edges on the home screen (his asks, with an air mouse): pushed up against the top,
 * the menu; pushed down against the bottom, the remote's ▼ (the dock's other rows, then the Library); resting at the left
 * or right end beside the dock, its apps go by one at a time. Fed by MainActivity with the home window's pointer moves;
 * [acts] is set by the home screen while it is free ([Touch.homeFree]).
 * A push is the mouse moving on while the pointer stands at the edge (Android tells it with every move); a mouse that
 * doesn't tell it: resting there a moment counts.
 */
object PointerEdges {
    /** [sideCount]: how many apps the dock that moves at its ends has (0: none moves). */
    class Acts(val top: () -> Unit, val bottom: () -> Unit, val side: (Int) -> Unit, val sideCount: () -> Int, val dockTop: () -> Float)
    @Volatile var acts: Acts? = null
    private val handler = android.os.Handler(android.os.Looper.getMainLooper())
    /** 0 none, 1 top, 2 bottom, 3 left, 4 right. */
    private var zone = 0
    private var push = 0f
    private var fired = 0
    private var firedAt = 0L
    private var lastX = Float.NaN; private var lastY = Float.NaN
    /** The mouse tells its own movement (a push at an edge can be seen). */
    private var relative = false
    /**
     * After a key the pointer counts as moving again only once it has gone some way ([Touch.movedAt]): an air mouse held
     * while its arrows are pressed trembles all the time, and its pointer took the selection back at every tremble.
     */
    private var keyAnchor = -1L
    private var kx = 0f; private var ky = 0f; private var kAt = 0L
    private var unlocked = true
    /**
     * An edge that acts again only once the pointer has left it (0: none): one whose act took the home screen away (the
     * menu, the Library: closed with the pointer still there, a trembling air mouse opened it again), one clicked on (the
     * click chose what was under the pointer, and the dock went on moving under it), a side that went once round the
     * dock's apps (an air mouse put down there moved the dock for as long as nobody came).
     */
    private var spent = 0
    /** The edge the pointer was at when Android last told it left (just before a press). */
    private var exitZone = 0; private var exitAt = 0L
    /** The last key when the edge last acted (its own arrows included): a key of the remote after it stops the edge. */
    private var keySeen = 0L
    /** When the last push was felt: a push counts only while it goes on (a second without one starts it again). */
    private var pushAt = 0L
    private val dwell = Runnable { if (!relative) fire() }
    private val stepper = object : Runnable {
        override fun run() {
            if (zone < 3) return
            // (A key of the remote: the side is spent until the pointer leaves it. Left only, the next tremble entered it
            // again and the dock went on moving against the remote: a reviewer's find.)
            if (com.glasslauncher.tv.data.Health.keyAt > keySeen) { spent = zone; leave(); return }
            // (A dock with every app in view moves nothing at its ends: before, one step went to its end icon anyway.)
            val c = acts?.sideCount?.invoke() ?: 0
            if (c == 0 || fired >= c) { spent = zone; return }
            fire(); handler.postDelayed(this, 330)
        }
    }

    fun leave() { zone = 0; push = 0f; fired = 0; handler.removeCallbacks(dwell); handler.removeCallbacks(stepper) }

    private fun fire() {
        val a = acts ?: return leave()
        if (!Touch.homeFree()) return leave()
        firedAt = android.os.SystemClock.uptimeMillis(); fired++; push = 0f
        when (zone) { 1 -> a.top(); 2 -> a.bottom(); 3 -> a.side(-1); 4 -> a.side(1) }
        keySeen = com.glasslauncher.tv.data.Health.keyAt; ownKey = keySeen
    }

    /** The key the edge itself last sent (its ▼). */
    private var ownKey = -1L
    /** A key of the remote in the last second (not the edge's own ▼). */
    private fun keyJustNow(t: Long): Boolean { val k = com.glasslauncher.tv.data.Health.keyAt; return k != ownKey && t - k < 1000 }

    /** Every pointer event of the home window ([w] × [h] px; [density] for the distances); [on]: *Screen edges*. */
    fun feed(ev: android.view.MotionEvent, w: Float, h: Float, density: Float, on: Boolean) {
        if (!ev.isFromSource(android.view.InputDevice.SOURCE_MOUSE)) return
        val act = ev.actionMasked
        if (act == android.view.MotionEvent.ACTION_HOVER_EXIT) { exitZone = zone; exitAt = android.os.SystemClock.uptimeMillis(); leave(); lastX = Float.NaN; return }
        // (A click there: what it chose stays, see [spent]. Android tells the pointer left just before every press, and that
        // it came back after it: the edge went on moving under the click, seen.)
        if (act == android.view.MotionEvent.ACTION_BUTTON_PRESS) {
            val z = if (zone != 0) zone else if (android.os.SystemClock.uptimeMillis() - exitAt < 300) exitZone else 0
            if (z != 0) spent = z
            leave(); return
        }
        if (act != android.view.MotionEvent.ACTION_HOVER_MOVE && act != android.view.MotionEvent.ACTION_HOVER_ENTER) return
        val x = ev.x; val y = ev.y
        var dx = ev.getAxisValue(android.view.MotionEvent.AXIS_RELATIVE_X); var dy = ev.getAxisValue(android.view.MotionEvent.AXIS_RELATIVE_Y)
        if (dx != 0f || dy != 0f) relative = true
        else if (!lastX.isNaN()) { dx = x - lastX; dy = y - lastY }
        val moved = act == android.view.MotionEvent.ACTION_HOVER_MOVE && (kotlin.math.abs(dx) >= 0.5f || kotlin.math.abs(dy) >= 0.5f ||
            lastX.isNaN() || kotlin.math.abs(x - lastX) >= 0.5f || kotlin.math.abs(y - lastY) >= 0.5f)
        lastX = x; lastY = y
        val keyAt = com.glasslauncher.tv.data.Health.keyAt
        if (keyAt != keyAnchor) { keyAnchor = keyAt; unlocked = false; kx = 0f; ky = 0f }
        if (moved) {
            // (So far within a second: an air mouse trembling, or drifting slowly, never comes to it.)
            if (!unlocked) {
                val t = android.os.SystemClock.uptimeMillis()
                if (t - kAt > 1000) { kx = 0f; ky = 0f; kAt = t }
                kx += dx; ky += dy; if (kotlin.math.hypot(kx, ky) >= 14 * density) unlocked = true
            }
            if (unlocked) Touch.movedAt = android.os.SystemClock.uptimeMillis()
        }
        val a = acts
        if (!on || a == null || !Touch.homeFree()) { if (zone != 0) { if (zone <= 2) spent = zone; leave() }; return }
        // Which edge, kept until the pointer is clearly away from it (an air mouse trembles across any line).
        val dockTop = a.dockTop()
        val inTop = y <= maxOf(h * 0.02f, 4f); val outTop = y > h * 0.07f
        val inBottom = y >= h - maxOf(h * 0.02f, 4f); val outBottom = y < h * 0.93f
        val inSide = y >= dockTop; val edge = maxOf(w * 0.03f, 6f)
        val inLeft = inSide && x <= edge; val outLeft = x > w * 0.08f || y < dockTop - 30 * density
        val inRight = inSide && x >= w - edge; val outRight = x < w * 0.92f || y < dockTop - 30 * density
        if (spent != 0 && when (spent) { 1 -> outTop; 2 -> outBottom; 3 -> outLeft; else -> outRight }) spent = 0
        // (A bottom corner is the side's, also reached along the bottom: the pointer pushed into the dock's corner means its
        // apps, and the push down still works along the rest of the bottom. A side that is spent leaves its corner quiet.)
        val side = if (inLeft) 3 else if (inRight) 4 else 0
        val stay = zone != spent && when (zone) { 1 -> !outTop; 2 -> !outBottom && side == 0; 3 -> !outLeft; 4 -> !outRight; else -> false }
        // (A side is entered only by a pointer really moving, not in the second after a key.)
        val sideOk = side != 0 && side != spent && unlocked && !keyJustNow(android.os.SystemClock.uptimeMillis())
        val now = if (stay) zone else if (inTop && spent != 1) 1 else if (side != 0) (if (sideOk) side else 0) else if (inBottom && spent != 2) 2 else 0
        if (now != zone) {
            leave(); zone = now; keySeen = com.glasslauncher.tv.data.Health.keyAt
            when (now) {
                1, 2 -> handler.postDelayed(dwell, 450)
                3, 4 -> handler.postDelayed(stepper, 380)
            }
            return
        }
        // Pushing on against the top or the bottom (as a desktop's hot corner: so far within a second, each move
        // counted up to a step, so one fling doesn't do it): the first after a short push, then again every so far.
        // Not in the second after a key of the remote (an air mouse's arrows pressed while its pointer sits there).
        if (zone == 1 || zone == 2) {
            val t = android.os.SystemClock.uptimeMillis()
            val p = (if (zone == 1) -dy else dy).coerceAtMost(25f * density)
            if (t - pushAt > 1000) push = 0f
            if (p > 0f) { push += p; pushAt = t }
            val need = (if (fired == 0) 40f else 80f) * density
            if (push >= need && (fired == 0 || t - firedAt > 550) && !keyJustNow(t)) {
                // (The menu once a visit to the top.)
                if (zone == 1 && fired > 0) return
                handler.removeCallbacks(dwell); fire()
            }
        }
    }
}

/**
 * A mouse's pointer resting on it selects it (his ask: the dock's apps and the carousel). Only when the pointer itself
 * moved ([Touch.pointerMoving]): the page sliding or growing under a still pointer selects nothing (Compose tells the
 * pointer came in then too). And only once it rests there a moment ([REST] ms, or slows on it): swept across the dock it
 * selected every icon on the way. [allowed] is asked each time (the home screen free; the Apps folder's own icons while
 * it is open).
 */
fun Modifier.hoverSelects(req: androidx.compose.ui.focus.FocusRequester, focused: () -> Boolean, allowed: () -> Boolean): Modifier = pointerInput(Unit) {
    awaitPointerEventScope {
        // [done]: selected (or it was already) since the pointer came onto it. A try refused (the page moved under a still
        // pointer, or the home screen wasn't free) isn't done: the pointer's next real move on it tries again.
        var inside = false; var since = 0L; var done = false; var timer = false
        fun take(): Boolean {
            if (focused()) return true
            if (!Touch.pointerMoving() || !allowed()) return false
            Touch.pointerFocusAt = android.os.SystemClock.uptimeMillis()
            runCatching { req.requestFocus() }
            return true
        }
        while (true) {
            val wait = if (inside && !done && timer) (REST - (android.os.SystemClock.uptimeMillis() - since)).coerceAtLeast(1L) else -1L
            val e = if (wait > 0) withTimeoutOrNull(wait) { awaitPointerEvent(PointerEventPass.Main) } else awaitPointerEvent(PointerEventPass.Main)
            // (Rested on it.)
            if (e == null) { timer = false; if (take()) done = true; continue }
            val c = e.changes.firstOrNull() ?: continue
            if (c.type != androidx.compose.ui.input.pointer.PointerType.Mouse) continue
            when (e.type) {
                androidx.compose.ui.input.pointer.PointerEventType.Exit -> { inside = false; timer = false }
                androidx.compose.ui.input.pointer.PointerEventType.Enter, androidx.compose.ui.input.pointer.PointerEventType.Move -> {
                    if (c.pressed || c.isConsumed) { inside = false; timer = false; continue }
                    val now = android.os.SystemClock.uptimeMillis()
                    if (!inside) { inside = true; since = now; done = false }
                    if (done) continue
                    if (now - since >= REST) { if (take()) done = true } else timer = true
                }
                else -> {}
            }
        }
    }
}

/** How long the pointer rests on a dock icon before it is selected. */
private const val REST = 70L

/** The pointer stops here: a panel over the page (the dock's glass), so what is under it (the carousel) doesn't take it. */
fun Modifier.pointerBlock(): Modifier = pointerInput(Unit) { awaitPointerEventScope { while (true) awaitPointerEvent() } }

/**
 * The pointer goes past it as if it weren't there while [off] says so (a dock icon faded out at the screen's edge: still
 * laid out there, the pointer selected it unseen and a click opened it).
 */
@androidx.compose.runtime.Composable
fun Modifier.pointerOff(off: () -> Boolean): Modifier {
    val now by androidx.compose.runtime.rememberUpdatedState(off)
    return pointerInput(Unit) {
        awaitPointerEventScope {
            while (true) {
                val e = awaitPointerEvent(PointerEventPass.Initial)
                if (now()) e.changes.forEach { it.consume() }
            }
        }
    }
}

/** The activity's own key path for a finger's presses (set by MainActivity). */
object TouchKeys {
    @Volatile var send: ((android.view.KeyEvent) -> Unit)? = null
    /**
     * [view]: the pressed element's own view, so the keys go to its own window. A pop-up (a pick list, the menu's
     * lists) is a window of its own: sent to the home screen's, a click in one only selected the row, and the OK pressed
     * whatever was selected on the page behind it (seen with the mouse: the Colour list's "None").
     */
    fun press(code: Int, long: Boolean = false, view: android.view.View? = null) {
        val root = view?.rootView
        val s: (android.view.KeyEvent) -> Unit = if (root != null) { e -> root.dispatchKeyEvent(e) } else send ?: return
        val t = android.os.SystemClock.uptimeMillis()
        s(android.view.KeyEvent(t, t, android.view.KeyEvent.ACTION_DOWN, code, 0))
        // (Held: a repeat, as the remote sends while OK is held: what a long press means to every element.)
        if (long) s(android.view.KeyEvent(t, t + 500, android.view.KeyEvent.ACTION_DOWN, code, 1))
        s(android.view.KeyEvent(t, android.os.SystemClock.uptimeMillis(), android.view.KeyEvent.ACTION_UP, code, 0))
    }
}

/**
 * [focusable] that a finger (a tablet: Touch.on) or a mouse's click (Touch.mouse) can use too: a tap selects it and presses OK, a long press holds OK,
 * through the element's own key handling (each element of Glassio reads the remote's OK itself).
 */
@androidx.compose.runtime.Composable
fun Modifier.tapFocusable(): Modifier {
    // (The same calls whether taps are on or not: a mouse can come while the screen is up.)
    val req = androidx.compose.runtime.remember { androidx.compose.ui.focus.FocusRequester() }
    val view = androidx.compose.ui.platform.LocalView.current
    val tap = if (!Touch.taps) this else this.focusRequester(req).pointerInput(Unit) {
        detectTapGestures(
            onTap = { runCatching { req.requestFocus() }; TouchKeys.press(android.view.KeyEvent.KEYCODE_DPAD_CENTER, view = view) },
            onLongPress = { runCatching { req.requestFocus() }; TouchKeys.press(android.view.KeyEvent.KEYCODE_DPAD_CENTER, long = true, view = view) })
    }
    return tap.focusable()
}

/**
 * A mouse's press (or its wheel) puts the window in Android's touch mode, where nothing that is only selectable without
 * touch (every `clickable`) can take the selection, and Compose takes it off one that has it: seen, Back from a Settings
 * row clicked with the mouse couldn't move the selection to the sections (`requestFocus` false). An air mouse goes with
 * the remote's selection: its presses leave touch mode in the same event, before Compose acts on it (through the view
 * that has the selection, so nothing moves).
 */
internal fun leaveTouchMode(view: android.view.View) {
    if (!view.isInTouchMode) return
    val has = view.rootView.findFocus() ?: return
    runCatching { has.requestFocusFromTouch() }
}

/** A window's content with [mouseRoot] over all of it; [onUse]: someone moved or clicked the mouse there. */
@androidx.compose.runtime.Composable
fun MouseRoot(onUse: () -> Unit = {}, content: @androidx.compose.runtime.Composable () -> Unit) {
    androidx.compose.foundation.layout.Box(Modifier.mouseRoot(onUse)) { content() }
}

/**
 * A mouse (an air mouse) in one of Glassio's windows. Put on the root of each: the home screen, every pop-up
 * ([GlassDialog]), Recent apps, the inputs and the widgets over other apps.
 * - Moving or clicking it is someone there ([GlassApp.touch], [onUse]), like a key. Only keys counted: with the mouse
 *   alone, One player started 30 s in (under an open list, which came back as a new window when the mouse moved, and
 *   the click on it was lost; seen on the Streamer).
 * - Its right button (and its side Back button) is Back, in the window it was pressed in, as everywhere on Android.
 *   (The taps take any button: the right one pressed the row under the pointer; seen: it opened the menu's Colour
 *   list.) An air mouse's own Back is a key: it goes as before.
 */
@androidx.compose.runtime.Composable
fun Modifier.mouseRoot(onUse: () -> Unit = {}): Modifier {
    val view = androidx.compose.ui.platform.LocalView.current
    val app = androidx.compose.ui.platform.LocalContext.current.applicationContext as? com.glasslauncher.tv.GlassApp
    val use by androidx.compose.runtime.rememberUpdatedState(onUse)
    // Compose takes the selection away when a mouse presses anywhere but on the selected item (its default since 1.12,
    // "cursor based", made for computers): on a TV the remote's selection stays whatever the pointer does. Seen: every
    // press of the right button in Settings lost it, Settings gave it back to the row in the page, and its Back only
    // moved it to the sections there, so Settings never closed.
    androidx.compose.runtime.DisposableEffect(view) {
        (view.parent as? androidx.compose.ui.platform.AbstractComposeView)?.autoClearFocusBehavior =
            androidx.compose.ui.platform.AutoClearFocusBehavior.None
        onDispose { }
    }
    return this.pointerInput(Unit) {
        awaitPointerEventScope {
            // A press of a button other than the left one: all of it is taken here (Compose's taps take any button: the
            // right one pressed the row under the pointer). [sendBack]: the right one is Back once let go.
            var other = false; var sendBack = false; var otherAt = 0L
            var usedAt = 0L; var usedX = Float.NaN; var usedY = Float.NaN; var usedFrom = 0L
            var wheelX = 0f; var wheelY = 0f; var wheelAt = 0L
            val far = 12 * density
            while (true) {
                val ev = awaitPointerEvent(PointerEventPass.Initial)
                if (ev.changes.none { it.type == androidx.compose.ui.input.pointer.PointerType.Mouse }) continue
                // (Taken already before it reaches the root: Compose's own "cancel" (all of it let go at once), not a release.)
                val cancel = ev.changes.any { it.isConsumed }
                val now = android.os.SystemClock.uptimeMillis()
                val at = ev.changes.first().position
                // Someone there: a press, the wheel, or the pointer really moved, so far within a second (an air mouse
                // trembles all the time, one left lying there drifts slowly, and Compose tells of the pointer again
                // whenever the page under it changes: none of them kept the screensaver off).
                if (ev.type == androidx.compose.ui.input.pointer.PointerEventType.Move && (usedX.isNaN() || now - usedFrom > 1000)) { usedX = at.x; usedY = at.y; usedFrom = now }
                val moved = ev.type != androidx.compose.ui.input.pointer.PointerEventType.Move || kotlin.math.hypot(at.x - usedX, at.y - usedY) >= far
                if (moved) { usedX = at.x; usedY = at.y; usedFrom = now; if (now - usedAt > 400) { usedAt = now; app?.touch(); use() } }
                if (ev.type == androidx.compose.ui.input.pointer.PointerEventType.Press) Touch.pressedAt = now
                // A field typing with the TV's keyboard, which takes only the remote: the mouse clicked or really moved
                // here, so Glassio's keyboard (it takes the clicks) comes in its place.
                // (Moves only: a press on the field swaps it there (mouseTakes), and one on something else (a result card) goes
                // to that, not to a keyboard that flashes up and away: a reviewer's find.)
                GlassKeys.toGlass?.let { go ->
                    if (ev.type == androidx.compose.ui.input.pointer.PointerEventType.Move && GlassKeys.farMove(at.x, at.y, now, density)) go()
                }
                // At once, in this event: Compose clears the selection only when it sees touch mode afterwards.
                if (ev.type == androidx.compose.ui.input.pointer.PointerEventType.Press || ev.type == androidx.compose.ui.input.pointer.PointerEventType.Scroll) leaveTouchMode(view)
                // The wheel is the remote's arrows, a notch a press (his ask: "the wheel too, everywhere"): every list,
                // page and row of Glassio moves by its selection, so it goes the same way the remote does (a list
                // scrolled under its selection jumped back at the next key). Along the dock and the rows of one line
                // (the carousel, the music apps, the inputs, the widgets' row) it goes ◀ ▶; a sideways wheel always does.
                // Taken here, first: nothing under the pointer scrolls by itself as well. One press per 90 ms at most (a
                // fast spin comes as several notches at once, and its rest went on moving after the wheel stopped).
                if (ev.type == androidx.compose.ui.input.pointer.PointerEventType.Scroll) {
                    if (app?.settings?.mouseWheel == false) continue
                    // (Glassio's keyboard up: its lit key would move with the wheel, and nothing else would.)
                    if (GlassKeys.shown) { ev.changes.forEach { it.consume() }; continue }
                    ev.changes.forEach { it.consume() }
                    var d = androidx.compose.ui.geometry.Offset.Zero
                    ev.changes.forEach { d += it.scrollDelta }
                    wheelX += d.x; wheelY += d.y
                    val code = when {
                        kotlin.math.abs(wheelY) >= 0.99f && kotlin.math.abs(wheelY) >= kotlin.math.abs(wheelX) -> {
                            val down = wheelY > 0f
                            if (Touch.wheelAcross()) (if (down) android.view.KeyEvent.KEYCODE_DPAD_RIGHT else android.view.KeyEvent.KEYCODE_DPAD_LEFT)
                            else if (down) android.view.KeyEvent.KEYCODE_DPAD_DOWN else android.view.KeyEvent.KEYCODE_DPAD_UP
                        }
                        kotlin.math.abs(wheelX) >= 0.99f -> if (wheelX > 0f) android.view.KeyEvent.KEYCODE_DPAD_RIGHT else android.view.KeyEvent.KEYCODE_DPAD_LEFT
                        else -> 0
                    }
                    if (code != 0) {
                        if (now - wheelAt >= 90) { wheelAt = now; TouchKeys.press(code, view = view) }
                        wheelX = 0f; wheelY = 0f
                    }
                    continue
                }
                val b = ev.buttons
                // (A left press alone: a right press whose release never came here (its Back started the screensaver, which
                // took the release) is over. Kept, it swallowed the next left click whole: a reviewer's find.)
                if (other && ev.type == androidx.compose.ui.input.pointer.PointerEventType.Press && b.isPrimaryPressed && !b.isSecondaryPressed) other = false
                if (ev.type == androidx.compose.ui.input.pointer.PointerEventType.Press && !b.isPrimaryPressed && !other) {
                    other = true; otherAt = now
                    // (The side Back button is Android's own Back already; some TVs make the right one Back themselves too.)
                    sendBack = b.isSecondaryPressed && !b.isBackPressed
                }
                if (!other) continue
                ev.changes.forEach { it.consume() }
                if (ev.type == androidx.compose.ui.input.pointer.PointerEventType.Release && !b.isSecondaryPressed && !b.isBackPressed && !b.isTertiaryPressed && !b.isForwardPressed) {
                    other = false
                    leaveTouchMode(view)
                    // (Not when the TV sent its own Back for this press, however long it was held: that made two.)
                    if (sendBack && !cancel && Touch.mouseBackAt < otherAt - 150) { Touch.ourBackAt = now; TouchKeys.press(android.view.KeyEvent.KEYCODE_BACK, view = view) }
                }
            }
        }
    }
}
