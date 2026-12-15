package com.glasslauncher.tv.ui

import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInParent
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
import androidx.compose.foundation.layout.fillMaxSize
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
    // (Never closed by itself while a game is played over the app.)
    // (A game in play gets five minutes without a key, then the window goes: left on its "Game over" it held the remote.)
    private fun idleCheck() { if (playing.value != null && android.os.SystemClock.uptimeMillis() - lastKeyAt < 5 * 60_000L) h.postDelayed(idleAgain, 30_000) else close() }
    private val idle: Runnable = Runnable { idleCheck() }
    private val idleAgain: Runnable = Runnable { idleCheck() }
    @Volatile private var lastKeyAt = 0L
    /** A game played in the window over the app (EB, #73: a quick game in the ads of live TV), or null. */
    val playing = androidx.compose.runtime.mutableStateOf<String?>(null)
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
    fun touched() { lastKeyAt = android.os.SystemClock.uptimeMillis(); h.removeCallbacks(idle); h.removeCallbacks(idleAgain); if (showing && PinUi.ask.value == null) h.postDelayed(idle, 30_000) }

    /** Opened over a screensaver (▼ on it, or the remote's button there): a game is always played right here over it. */
    @Volatile var overSaver = false
    /** [pad]: the code pad ([PinUi]) in place of the widgets, under what the app in front shows at its top ([com.glasslauncher.tv.data.OriginLink]). */
    fun open(svc: HomeKeyService, overSaver: Boolean = false, pad: Boolean = false) {
        if (showing) { if (pad) close() else return }
        this.overSaver = overSaver || com.glasslauncher.tv.saver.HomeSaver.state.value == 1 || com.glasslauncher.tv.saver.SaverControl.inSaver ||
            com.glasslauncher.tv.saver.GlassDreamService.current != null
        val app = svc.application as GlassApp
        val wm = svc.getSystemService(WindowManager::class.java) ?: return
        if (!restored) { saved.performRestore(null); restored = true }
        registry.currentState = Lifecycle.State.RESUMED
        // (Back is taken here, before Compose: with nothing selected inside (an empty row) it never reached the row.)
        // (ComposeView can't be extended: a frame around it takes Back.)
        val cv = ComposeView(svc).apply {
            setViewTreeLifecycleOwner(this@WidgetsOverlay)
            setViewTreeSavedStateRegistryOwner(this@WidgetsOverlay)
            setContent { GlassType { MouseRoot(onUse = { touched() }) { if (pad) PinHost(app) else OverlayRow(app) { close() } } } }
        }
        val v = object : android.widget.FrameLayout(svc) {
            override fun dispatchKeyEvent(event: android.view.KeyEvent): Boolean {
                // (A TV's own Back for the mouse's right button, beside mouseRoot's: one of the two only. Two closed the row
                // and went on to the app behind it: a reviewer's find.)
                if (Touch.mouseKey(event)) return true
                if (pad) return PinUi.onKey(event) || super.dispatchKeyEvent(event)
                // A game in play takes every key itself (Back leaves the game, back to the row).
                if (playing.value != null) { touched(); WidgetsUi.gameKey?.let { return it(event) } }
                if (event.keyCode == android.view.KeyEvent.KEYCODE_BACK && HueLight.editing.value == null && HaCard.editing.value == null) {
                    if (event.action == android.view.KeyEvent.ACTION_UP) close(); return true }
                return super.dispatchKeyEvent(event)
            }
        }.apply { setViewTreeLifecycleOwner(this@WidgetsOverlay); setViewTreeSavedStateRegistryOwner(this@WidgetsOverlay); addView(cv) }
        compose = cv
        val blur = !pad && android.os.Build.VERSION.SDK_INT >= 31 && wm.isCrossWindowBlurEnabled
        val dm = svc.resources.displayMetrics
        val lp = WindowManager.LayoutParams(WindowManager.LayoutParams.MATCH_PARENT, if (pad) dm.heightPixels - (128 * dm.density).toInt() else WindowManager.LayoutParams.WRAP_CONTENT,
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
        com.glasslauncher.tv.data.Glog.i("Widgets over the app in front" + (if (pad) ": the code pad" else ""))
    }

    fun close() {
        h.removeCallbacks(idle); h.removeCallbacks(idleAgain)
        val v = view ?: return
        view = null; up.value = false; playing.value = null
        HueLight.editing.value = null; HaCard.editing.value = null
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
    val g = Widgets.grid(st, st.widgetsRowScale)
    // (The row's widgets in the row's order, his ask: the quick look is the same as the row above the dock.)
    val list = Widgets.rowList(st)
    val reqs = remember { HashMap<String, FocusRequester>() }
    fun req(id: String) = reqs.getOrPut(id) { FocusRequester() }
    val here = setOf("shortcut", "music", "background", "matches", "daily", "news", "photos")
    val first = list.firstOrNull { it.kind != "apps" && it.kind != "music" }?.id
    // (Back from a game: the selection on its card again; the row is built anew then.)
    val back = androidx.compose.runtime.remember { arrayOf<String?>(null) }
    val playingNow = WidgetsOverlay.playing.value
    LaunchedEffect(playingNow) {
        if (playingNow != null) { back[0] = playingNow; return@LaunchedEffect }
        val id = back[0]?.takeIf { b -> list.any { it.id == b } } ?: first ?: return@LaunchedEffect
        repeat(20) { if (runCatching { req(id).requestFocus() }.getOrDefault(false)) return@LaunchedEffect; kotlinx.coroutines.delay(50) }
    }
    LaunchedEffect(first) { first ?: return@LaunchedEffect; repeat(20) { if (runCatching { req(first).requestFocus() }.getOrDefault(false)) return@LaunchedEffect; kotlinx.coroutines.delay(50) } }
    val clock = produceState(0f) { val t0 = System.nanoTime(); while (true) { value = (System.nanoTime() - t0) / 1e9f; kotlinx.coroutines.delay(66) } }
    fun inGlassio(w: Widget) {
        // A game is played right here, over the app (EB, #73), unless *Games over other apps* is off.
        if (w.kind in Widgets.GAMES && (st.widgetsGamesOver || WidgetsOverlay.overSaver)) { WidgetsOverlay.playing.value = w.id; return }
        close(); WidgetsOverlay.wakeDream()
        WidgetsUi.after.value = w.id
        if (w.kind in Widgets.GAMES) WidgetsUi.game.value = w.id
        app.startActivity(android.content.Intent(app, com.glasslauncher.tv.MainActivity::class.java).setAction(android.content.Intent.ACTION_MAIN)
            .addCategory(android.content.Intent.CATEGORY_HOME).putExtra("open_widgets", true)
            .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK or android.content.Intent.FLAG_ACTIVITY_REORDER_TO_FRONT or android.content.Intent.FLAG_ACTIVITY_SINGLE_TOP))
    }
    val playingId = WidgetsOverlay.playing.value
    val game = playingId?.let { id -> Widgets.list(st).firstOrNull { it.id == id } }
    if (playingId != null && game == null) androidx.compose.runtime.SideEffect { WidgetsOverlay.playing.value = null }
    if (game != null) WidgetGame(app, game, s) { WidgetsOverlay.playing.value = null }
    else androidx.compose.runtime.CompositionLocalProvider(LocalBoardClock provides clock) {
        // (Without the TV's blur (before Android 12, or switched off by the TV during a video) the band behind is darker;
        // lighter than at first (his ask: the theme's cards looked dark), the writing has its own shadow.)
        val blurOn = android.os.Build.VERSION.SDK_INT >= 31 && runCatching { app.getSystemService(android.view.WindowManager::class.java)?.isCrossWindowBlurEnabled == true }.getOrDefault(false)
        Column(Modifier.fillMaxWidth().background(androidx.compose.ui.graphics.Brush.verticalGradient(listOf(Color.Black.copy(alpha = if (blurOn) 0f else 0.08f), Color.Black.copy(alpha = if (blurOn) 0.35f else 0.5f))))
            .padding(top = (18 * s).dp, bottom = (26 * s).dp)
            .onPreviewKeyEvent { e ->
                WidgetsOverlay.touched()
                when {
                    HueLight.key(app, e) -> true
                    HaCard.key(app, e) -> true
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
                        .onFocusChanged { litS.value = it.isFocused }.tapFocusable()
                        .onPreviewKeyEvent { e -> if ((e.key == Key.Enter || e.key == Key.DirectionCenter) && e.type == KeyEventType.KeyUp) {
                            close(); WidgetsOverlay.wakeDream()
                            app.startActivity(android.content.Intent(app, com.glasslauncher.tv.MainActivity::class.java).setAction(android.content.Intent.ACTION_MAIN)
                                .addCategory(android.content.Intent.CATEGORY_HOME).putExtra("open_widgets", true).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)); true } else false })
            }
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = (48 * s).dp).focusGroup(),
                horizontalArrangement = Arrangement.spacedBy((g.gap * s).dp), verticalAlignment = Alignment.Bottom) {
                val ks = s * st.widgetsRowScale
                list.forEach { w0 ->
                    androidx.compose.runtime.key(w0.id) {
                        val k = Widgets.kind(w0.kind)
                        val sz = when (w0.size) { "t", "s" -> if ("s" in k.sizes) "s" else w0.size; else -> if ("m" in k.sizes) "m" else if ("s" in k.sizes) "s" else w0.size }
                        // (The theme's glass, as the row above the dock (his ask); it was a dark card.)
                        val w = w0.copy(size = sz).with("look", "theme")
                        val z = Widgets.SIZES.first { it.key == sz }
                        val size = Modifier.size(((z.w * g.cell + (z.w - 1) * g.gap) * s).dp, ((2 * g.cell + g.gap) * s).dp)
                        when (w0.kind) {
                            "apps" -> WidgetCell(st, ks, w, null, size, onFocus = {}, onClick = {}, onLong = {}) {
                                AppsBody(app, w, ks, reqs, onOptions = { inGlassio(w0) }, onFocus = {}, close = close) }
                            "music" -> WidgetCell(st, ks, w, null, size, onFocus = {}, onClick = {}, onLong = {}) {
                                MusicBody(app, w, ks, reqs, onOptions = { inGlassio(w0) }, onFocus = {}) }
                            // (OK: the cameras over it as multi-view, his ask (the whole-screen page covered the app or the screensaver).)
                            "camera" -> WidgetCell(st, ks, w, req(w0.id), size, onFocus = {}, onClick = { close(); com.glasslauncher.tv.MultiHost.toggle(bottom = true) },
                                onLong = { inGlassio(w0) }) { CameraBody(app, w, ks, liveOnlySelected = true) }
                            else -> WidgetCell(st, ks, w, req(w0.id), size, onFocus = {},
                                onClick = { if (w0.kind in here || Widgets.opensApp(w0)) widgetOk(app, w0, {}, close) else inGlassio(w0) },
                                onLong = { inGlassio(w0) }) { WidgetBody(app, w, ks) }
                        }
                    }
                }
            }
        }
    }
}


/**
 * ▼ on the screensaver brings up the widgets' row to use (his ask; *▼ on the screensaver* → Widgets): ◀ ▶ choose, OK
 * does the widget's job, ▼ or Back put it away. The screensaver's keys aren't Compose's (an activity, the TV's
 * screensaver, the home screen's), so the selection is kept here and drawn as [WidgetCell]'s `picked`.
 */
object SaverWidgets {
    val open = androidx.compose.runtime.mutableStateOf(false)
    val sel = androidx.compose.runtime.mutableIntStateOf(0)
    /** The widgets the row shows now, in order (set while drawing). */
    @Volatile var ids: List<String> = emptyList()
    private var okDown = false
    private var closeDown = false
    fun show() { sel.intValue = 0; okDown = false; closeDown = false; open.value = true; com.glasslauncher.tv.data.Glog.i("Screensaver: the widgets' row up (▼)") }
    fun hide() { open.value = false; okDown = false; closeDown = false }

    /** Every key while the row is up is its (true); any other than these ends the screensaver as before (false). */
    fun key(app: GlassApp, e: android.view.KeyEvent): Boolean {
        val down = e.action == android.view.KeyEvent.ACTION_DOWN
        when (e.keyCode) {
            android.view.KeyEvent.KEYCODE_DPAD_LEFT -> if (down) sel.intValue = (sel.intValue - 1).coerceAtLeast(0)
            android.view.KeyEvent.KEYCODE_DPAD_RIGHT -> if (down) sel.intValue = (sel.intValue + 1).coerceAtMost((ids.size - 1).coerceAtLeast(0))
            android.view.KeyEvent.KEYCODE_DPAD_CENTER, android.view.KeyEvent.KEYCODE_ENTER ->
                if (down) { if (e.repeatCount == 0) okDown = true } else if (okDown) { okDown = false; ids.getOrNull(sel.intValue)?.let { act(app, it) } }
            // (Only a ▼ or Back pressed while it is up: the release of the ▼ that brought it up closed it at once.)
            android.view.KeyEvent.KEYCODE_DPAD_DOWN, android.view.KeyEvent.KEYCODE_BACK -> if (down) { if (e.repeatCount == 0) closeDown = true } else if (closeDown) hide()
            android.view.KeyEvent.KEYCODE_DPAD_UP -> {}
            else -> { hide(); return false }
        }
        return true
    }

    private fun act(app: GlassApp, id: String) {
        val w = Widgets.list(app.settings).firstOrNull { it.id == id } ?: return
        val a = w.o("act", "")
        when {
            // (A room's lights: on and off straight, the adjusting needs the board's keys.)
            w.kind == "shortcut" && a.startsWith("hue:") -> com.glasslauncher.tv.data.RemoteMap.run(app, com.glasslauncher.tv.data.RemoteMap.Map(0, a, w.o("label", "")))
            w.kind in setOf("shortcut", "music", "background", "matches", "daily", "news", "photos", "ai") || w.kind in NET_KINDS || Widgets.opensApp(w) -> widgetOk(app, w, {}, { hide() })
            // The rest (a game, a note …) on the board in Glassio: the screensaver ends.
            else -> {
                hide()
                if (com.glasslauncher.tv.saver.HomeSaver.state.value != 0) com.glasslauncher.tv.saver.HomeSaver.exit()
                WidgetsOverlay.wakeDream()
                WidgetsUi.after.value = w.id
                if (w.kind in Widgets.GAMES) WidgetsUi.game.value = w.id
                app.startActivity(android.content.Intent(app, com.glasslauncher.tv.MainActivity::class.java).setAction(android.content.Intent.ACTION_MAIN)
                    .addCategory(android.content.Intent.CATEGORY_HOME).putExtra("open_widgets", true)
                    .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK or android.content.Intent.FLAG_ACTIVITY_REORDER_TO_FRONT or android.content.Intent.FLAG_ACTIVITY_SINGLE_TOP))
            }
        }
    }
}

/**
 * The widgets' row on the screensaver (EB, #73: the long row on the screensaver; *On the screensaver*, off): the
 * row's widgets at the bottom, to look at, as many as fit across; ▼ brings it up to use ([SaverWidgets]). On the
 * theme's glass over the video, as the row above the dock (his ask). It goes while the widgets over it are up.
 */
@Composable
internal fun SaverWidgetsRow(app: GlassApp) {
    val st = app.settings
    val using = SaverWidgets.open.value
    // (The screensaver closing never leaves the row up for the next one.)
    androidx.compose.runtime.DisposableEffect(Unit) { onDispose { SaverWidgets.hide() } }
    // (No early exit among composables: one if around it.)
    val shown = st.widgetsOn && (st.widgetsOnSaver || using) && !WidgetsOverlay.up.value
    val inS = androidx.compose.animation.core.animateFloatAsState(if (shown) 1f else 0f, androidx.compose.animation.core.tween(220), label = "saverRow")
    if (inS.value > 0.01f) androidx.compose.foundation.layout.BoxWithConstraints(Modifier.fillMaxSize().graphicsLayer { alpha = inS.value }, contentAlignment = Alignment.BottomStart) {
        val s = maxWidth.value / 960f
        val g = Widgets.grid(st, st.widgetsRowScale)
        val ks = s * st.widgetsRowScale
        val clock = produceState(0f) { val t0 = System.nanoTime(); while (true) { value = (System.nanoTime() - t0) / 1e9f; kotlinx.coroutines.delay(66) } }
        val env = com.glasslauncher.tv.saver.saverGlass(st, constraints.maxWidth, constraints.maxHeight)
        val envRef = androidx.compose.runtime.rememberUpdatedState(env)
        val look = themeLook(st)
        val rowLook = TileSkin.forPanels()?.let { if (TileSkin.light(TileSkin.panel(it, false))) "clearDark" else "clear" } ?: if (look == "bow") "clearDark" else "clear"
        var used = 48f * 2
        // (In use, every widget of the row (his ask: no exceptions); only looked at, not the live camera and the button cards.)
        val all = Widgets.rowList(st).filter { using || it.kind !in SAVER_LEFT_OUT }
        // (Looking only: as many as fit across. In use: all of them, the row moving to the chosen one.)
        val list = if (using) all else all.takeWhile { w0 ->
            val k = Widgets.kind(w0.kind); val sz = if (w0.size in setOf("t", "s")) "s" else if ("m" in k.sizes) "m" else "s"
            val z = Widgets.SIZES.first { it.key == sz }
            used += z.w * g.cell + (z.w - 1) * g.gap + g.gap; used <= 960f
        }
        androidx.compose.runtime.SideEffect { SaverWidgets.ids = list.map { it.id } }
        val sel = SaverWidgets.sel.intValue.coerceIn(0, (list.size - 1).coerceAtLeast(0))
        val scroll = rememberScrollState()
        val cardsX = remember { HashMap<Int, Pair<Int, Int>>() }
        val margin = with(androidx.compose.ui.platform.LocalDensity.current) { (48 * s).dp.toPx() }
        LaunchedEffect(sel, using) {
            if (!using) { scroll.animateScrollTo(0); return@LaunchedEffect }
            val (x, w) = cardsX[sel] ?: return@LaunchedEffect
            val view = scroll.viewportSize
            // (x is the card's place in the row without the scroll; the row's start padding is the margin itself.)
            val to = when { x < scroll.value -> x; x + w + 2 * margin > scroll.value + view -> (x + w + 2 * margin - view).toInt(); else -> scroll.value }
            scroll.animateScrollTo(to.coerceAtLeast(0), androidx.compose.animation.core.tween(260))
        }
        androidx.compose.runtime.CompositionLocalProvider(LocalBoardClock provides clock, LocalGlassEnv provides env, LocalGlassEnvRef provides envRef) {
            Column {
                if (using) Plain(I18n.tr("Widgets") + "  ·  " + I18n.tr("▼ or Back closes"), color = Color.White.copy(alpha = 0.85f), fontSize = (10 * s).sp, fontWeight = FontWeight.SemiBold,
                    style = androidx.compose.ui.text.TextStyle(shadow = InkShadow), modifier = Modifier.padding(start = (48 * s).dp, bottom = (8 * s).dp))
                Row(Modifier.fillMaxWidth().horizontalScroll(scroll, enabled = false).padding(start = (48 * s).dp, end = (48 * s).dp, bottom = (26 * s).dp),
                    horizontalArrangement = Arrangement.spacedBy((g.gap * s).dp)) {
                    list.forEachIndexed { i, w0 ->
                        androidx.compose.runtime.key(w0.id) {
                            val k = Widgets.kind(w0.kind)
                            val sz = if (w0.size in setOf("t", "s")) (if ("s" in k.sizes) "s" else w0.size) else if ("m" in k.sizes) "m" else if ("s" in k.sizes) "s" else w0.size
                            val w = w0.copy(size = sz).with("look", rowLook)
                            val z = Widgets.SIZES.first { it.key == sz }
                            val size = Modifier.size(((z.w * g.cell + (z.w - 1) * g.gap) * s).dp, ((2 * g.cell + g.gap) * s).dp)
                            Box(size.onGloballyPositioned { c -> cardsX[i] = c.positionInParent().x.toInt() to c.size.width }) {
                                // (No bending: the cards stand over a moving video.)
                                SkinPanel(Modifier.matchParentSize(), radius = (10 * s).dp, style = look, darken = 0f, darkInk = look == "bow", refract = false) {}
                                WidgetCell(st, ks, w, null, Modifier.matchParentSize(), onFocus = {}, onClick = {}, onLong = {}, picked = using && i == sel) {
                                    WidgetBody(app, w, ks)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

/** How far up the row on the screensaver reaches (dp at the screen's scale [s]), for what sits above it. */
/** Kinds the screensaver's row leaves out: a live camera, and the ones made of buttons (apps, the song's player). */
private val SAVER_LEFT_OUT = setOf("camera", "apps", "music")

internal fun saverRowRoom(st: com.glasslauncher.tv.data.Settings, s: Float): Float =
    if (st.widgetsOn && (st.widgetsOnSaver || SaverWidgets.open.value) && !WidgetsOverlay.up.value && Widgets.rowList(st).any { it.kind !in SAVER_LEFT_OUT }) (2 * Widgets.grid(st, st.widgetsRowScale).cell + Widgets.grid(st, st.widgetsRowScale).gap + 26 + 12) * s else 0f
