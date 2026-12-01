package com.glasslauncher.tv.ui

import android.graphics.PixelFormat
import android.view.Gravity
import android.view.WindowManager
import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.foundation.focusable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.savedstate.SavedStateRegistry
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import com.glasslauncher.tv.GlassApp
import com.glasslauncher.tv.HomeKeyService
import com.glasslauncher.tv.data.I18n

/**
 * The widgets over any app (EB's ask, #73: "launched on top of any app for a quick look, like the cameras"): the
 * board's widgets in one row at the bottom of the screen, in a window of the Home button service, over whatever is
 * playing. The Widgets remote button opens and closes it outside Glassio (*Over other apps*, on). ◀ ▶ along it; OK: a
 * shortcut, a Hue room, the song, a match does its job here; the others (games, notes, apps…) open Glassio on the
 * board. Back or the button again closes it; it closes by itself after 30 s without a key.
 * Its glass is the TV's blur of the app behind (Android 12+) with dark cards: the picture behind can't be read as on
 * the home screen.
 */
object WidgetsOverlay : LifecycleOwner, SavedStateRegistryOwner {
    private val registry = LifecycleRegistry(this)
    private val saved = SavedStateRegistryController.create(this)
    override val lifecycle: Lifecycle get() = registry
    override val savedStateRegistry: SavedStateRegistry get() = saved.savedStateRegistry
    private var restored = false
    private var view: android.widget.FrameLayout? = null
    private var compose: ComposeView? = null
    private val h = android.os.Handler(android.os.Looper.getMainLooper())
    private val idle = Runnable { close() }
    val showing get() = view != null
    /** Up now (the screensaver hides its clock, info and island under it). */
    val up = androidx.compose.runtime.mutableStateOf(false)
    /** A key that reached the screen behind instead (a screensaver keeps the TV's focus): given to the widgets. */
    fun key(e: android.view.KeyEvent): Boolean {
        val v = view ?: return false
        if (!v.isAttachedToWindow) { close(); return false }
        touched(); return v.dispatchKeyEvent(e)
    }
    /** Before opening anything from it: the TV's own screensaver ends first, or the app opens under it. */
    fun wakeDream() { runCatching { com.glasslauncher.tv.saver.GlassDreamService.current?.wakeUp() } }

    fun toggle(svc: HomeKeyService) { if (showing) close() else open(svc) }

    /** A key passed through the service (any key keeps it open 30 s more). */
    fun touched() { h.removeCallbacks(idle); if (showing) h.postDelayed(idle, 30_000) }

    fun open(svc: HomeKeyService) {
        if (showing) return
        val app = svc.application as GlassApp
        val wm = svc.getSystemService(WindowManager::class.java) ?: return
        if (!restored) { saved.performRestore(null); restored = true }
        registry.currentState = Lifecycle.State.RESUMED
        // (Back is taken here, before Compose: with nothing selected inside (an empty row) it never reached the row.)
        // (ComposeView can't be extended: a frame around it takes Back.)
        val cv = ComposeView(svc).apply {
            setViewTreeLifecycleOwner(this@WidgetsOverlay)
            setViewTreeSavedStateRegistryOwner(this@WidgetsOverlay)
            setContent { GlassType { OverlayRow(app) { close() } } }
        }
        val v = object : android.widget.FrameLayout(svc) {
            override fun dispatchKeyEvent(event: android.view.KeyEvent): Boolean {
                if (event.keyCode == android.view.KeyEvent.KEYCODE_BACK && HueLight.editing.value == null) {
                    if (event.action == android.view.KeyEvent.ACTION_UP) close(); return true }
                return super.dispatchKeyEvent(event)
            }
        }.apply { setViewTreeLifecycleOwner(this@WidgetsOverlay); setViewTreeSavedStateRegistryOwner(this@WidgetsOverlay); addView(cv) }
        compose = cv
        val blur = android.os.Build.VERSION.SDK_INT >= 31 && wm.isCrossWindowBlurEnabled
        val lp = WindowManager.LayoutParams(WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            // (Focusable: the remote's arrows and OK reach the widgets while it shows; the app behind keeps playing.)
            // (Hardware-drawn: a window a service adds is drawn in software unless asked, and the pictures (artwork, app
            // icons) are hardware bitmaps: "Software rendering doesn't support hardware bitmaps" closed Glassio.)
            WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED or
                (if (blur) WindowManager.LayoutParams.FLAG_BLUR_BEHIND else 0),
            PixelFormat.TRANSLUCENT).apply {
            gravity = Gravity.BOTTOM
            if (blur) blurBehindRadius = (24 * svc.resources.displayMetrics.density).toInt()
            windowAnimations = android.R.style.Animation_Toast
        }
        runCatching { wm.addView(v, lp) }.onFailure { com.glasslauncher.tv.data.Glog.w("Widgets over apps", it); registry.currentState = Lifecycle.State.CREATED; return }
        view = v; up.value = true
        touched()
        com.glasslauncher.tv.data.Glog.i("Widgets over the app in front")
    }

    fun close() {
        h.removeCallbacks(idle)
        val v = view ?: return
        view = null; up.value = false
        HueLight.editing.value = null
        runCatching { v.context.getSystemService(WindowManager::class.java)?.removeView(v) }
        // (Its lifecycle object lives on for the next time, so the composition is let go here, not by the lifecycle.)
        runCatching { compose?.disposeComposition() }; compose = null
        registry.currentState = Lifecycle.State.CREATED
    }
}

@Composable
private fun OverlayRow(app: GlassApp, close: () -> Unit) {
    val st = app.settings
    val s = androidx.compose.ui.platform.LocalConfiguration.current.screenWidthDp / 960f
    val g = Widgets.grid(st)
    // (The row's widgets in the row's order, his ask: the quick look is the same as the row above the dock.)
    val list = Widgets.rowList(st)
    val reqs = remember { HashMap<String, FocusRequester>() }
    fun req(id: String) = reqs.getOrPut(id) { FocusRequester() }
    val here = setOf("shortcut", "music", "background", "matches", "daily")
    val first = list.firstOrNull { it.kind != "apps" && it.kind != "music" }?.id
    LaunchedEffect(first) { first ?: return@LaunchedEffect; repeat(20) { if (runCatching { req(first).requestFocus() }.getOrDefault(false)) return@LaunchedEffect; kotlinx.coroutines.delay(50) } }
    val clock = produceState(0f) { val t0 = System.nanoTime(); while (true) { value = (System.nanoTime() - t0) / 1e9f; kotlinx.coroutines.delay(66) } }
    fun inGlassio(w: Widget) {
        close(); WidgetsOverlay.wakeDream()
        WidgetsUi.after.value = w.id
        if (w.kind in Widgets.GAMES) WidgetsUi.game.value = w.id
        app.startActivity(android.content.Intent(app, com.glasslauncher.tv.MainActivity::class.java).setAction(android.content.Intent.ACTION_MAIN)
            .addCategory(android.content.Intent.CATEGORY_HOME).putExtra("open_widgets", true)
            .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK or android.content.Intent.FLAG_ACTIVITY_REORDER_TO_FRONT or android.content.Intent.FLAG_ACTIVITY_SINGLE_TOP))
    }
    androidx.compose.runtime.CompositionLocalProvider(LocalBoardClock provides clock) {
        // (Without the TV's blur (before Android 12, or switched off by the TV during a video) the band behind is darker.)
        val blurOn = android.os.Build.VERSION.SDK_INT >= 31 && runCatching { app.getSystemService(android.view.WindowManager::class.java)?.isCrossWindowBlurEnabled == true }.getOrDefault(false)
        Column(Modifier.fillMaxWidth().background(androidx.compose.ui.graphics.Brush.verticalGradient(listOf(Color.Black.copy(alpha = if (blurOn) 0f else 0.25f), Color.Black.copy(alpha = if (blurOn) 0.55f else 0.8f))))
            .padding(top = (18 * s).dp, bottom = (26 * s).dp)
            .onPreviewKeyEvent { e ->
                WidgetsOverlay.touched()
                when {
                    HueLight.key(app, e) -> true
                    e.key == Key.Back -> { if (e.type == KeyEventType.KeyUp) close(); true }
                    // (Up and down have nowhere to go: kept here, never the app's.)
                    e.key == Key.DirectionUp || e.key == Key.DirectionDown -> true
                    else -> false
                }
            }) {
            Plain(I18n.tr("Widgets") + "  ·  " + I18n.tr("Back closes"), color = Color.White.copy(alpha = 0.75f), fontSize = (10 * s).sp, fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(start = (48 * s).dp, bottom = (8 * s).dp))
            // (Nothing in the row: one place to go, so the remote is never held by an empty window.)
            if (list.isEmpty()) {
                val addReq = remember { FocusRequester() }
                LaunchedEffect(Unit) { repeat(20) { if (runCatching { addReq.requestFocus() }.getOrDefault(false)) return@LaunchedEffect; kotlinx.coroutines.delay(50) } }
                val litS = remember { androidx.compose.runtime.mutableStateOf(false) }; val lit = litS.value
                Plain(I18n.tr("No widgets in the row yet: OK adds some"), color = if (lit) Color.Black else Color.White, fontSize = (12 * s).sp,
                    modifier = Modifier.padding(start = (48 * s).dp).background(if (lit) Color.White else Color.White.copy(alpha = 0.12f), RoundedCornerShape(50))
                        .padding(horizontal = (14 * s).dp, vertical = (7 * s).dp).focusRequester(addReq)
                        .onFocusChanged { litS.value = it.isFocused }.focusable()
                        .onPreviewKeyEvent { e -> if ((e.key == Key.Enter || e.key == Key.DirectionCenter) && e.type == KeyEventType.KeyUp) {
                            close(); WidgetsOverlay.wakeDream()
                            app.startActivity(android.content.Intent(app, com.glasslauncher.tv.MainActivity::class.java).setAction(android.content.Intent.ACTION_MAIN)
                                .addCategory(android.content.Intent.CATEGORY_HOME).putExtra("open_widgets", true).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)); true } else false })
            }
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = (48 * s).dp).focusGroup(),
                horizontalArrangement = Arrangement.spacedBy((g.gap * s).dp), verticalAlignment = Alignment.Bottom) {
                val ks = s * st.widgetsScale
                list.forEach { w0 ->
                    androidx.compose.runtime.key(w0.id) {
                        val k = Widgets.kind(w0.kind)
                        val sz = when (w0.size) { "t", "s" -> if ("s" in k.sizes) "s" else w0.size; else -> if ("m" in k.sizes) "m" else if ("s" in k.sizes) "s" else w0.size }
                        val w = w0.copy(size = sz).with("look", "dark")
                        val z = Widgets.SIZES.first { it.key == sz }
                        val size = Modifier.size(((z.w * g.cell + (z.w - 1) * g.gap) * s).dp, ((2 * g.cell + g.gap) * s).dp)
                        when (w0.kind) {
                            "apps" -> WidgetCell(st, ks, w, null, size, onFocus = {}, onClick = {}, onLong = {}) {
                                AppsBody(app, w, ks, reqs, onOptions = { inGlassio(w0) }, onFocus = {}, close = close) }
                            "music" -> WidgetCell(st, ks, w, null, size, onFocus = {}, onClick = {}, onLong = {}) {
                                MusicBody(app, w, ks, reqs, onOptions = { inGlassio(w0) }, onFocus = {}) }
                            "camera" -> WidgetCell(st, ks, w, req(w0.id), size, onFocus = {}, onClick = { close(); com.glasslauncher.tv.MultiHost.toggle(bottom = false, full = true) },
                                onLong = { inGlassio(w0) }) { CameraBody(app, w, ks, liveOnlySelected = true) }
                            else -> WidgetCell(st, ks, w, req(w0.id), size, onFocus = {},
                                onClick = { if (w0.kind in here) widgetOk(app, w0, {}, close) else inGlassio(w0) },
                                onLong = { inGlassio(w0) }) { WidgetBody(app, w, ks) }
                        }
                    }
                }
            }
        }
    }
}
