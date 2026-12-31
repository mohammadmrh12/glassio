package com.glasslauncher.tv.saver

import com.glasslauncher.tv.data.Bg
import android.os.Bundle
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.annotation.OptIn
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import coil3.compose.AsyncImage
import coil3.toBitmap
import com.glasslauncher.tv.GlassApp
import com.glasslauncher.tv.ui.clockText
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import com.glasslauncher.tv.ui.Text

/** Full-screen aerial video (or backdrop slideshow). Any key press or touch dismisses it. */
class ScreensaverActivity : ComponentActivity() {
    private fun app() = application as GlassApp
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        WindowInsetsControllerCompat(window, window.decorView).apply {
            hide(WindowInsetsCompat.Type.systemBars())
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        }
        val app = application as GlassApp
        if (app.settings.saverMode == "system") {
            // Hand over to the TV's own screensaver (e.g. Aerial Views): the posters play for the few seconds
            // until the system starts it, then this screen steps aside. If the local shell is not allowed,
            // the posters simply stay.
            setContent { Box(Modifier.fillMaxSize().background(Color.Black)) }
            Bg.io("glass-saver") {
                val now = SystemDream.startNow(applicationContext)
                runOnUiThread {
                    if (now.isSuccess) { finish(); overridePendingTransition(0, 0); return@runOnUiThread }
                    // Fallback: let the system start it after its shortest timeout, posters meanwhile.
                    window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                    setContent { com.glasslauncher.tv.ui.GlassType { SaverContent(app, forceSlideshow = true) } }
                    Bg.io("glass-saver") {
                        if (SystemDream.arm(applicationContext).isSuccess)
                            SystemDream.awaitAndRestore(applicationContext) { runOnUiThread { if (!isFinishing) finish() } }
                        else runOnUiThread {
                            window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                            com.glasslauncher.tv.Notice.toast(this, com.glasslauncher.tv.data.I18n.tr("Allow USB debugging for Glassio to use the TV screensaver"))
                        }
                    }
                }
            }
            return
        }
        setContent { com.glasslauncher.tv.ui.GlassType { SaverContent(app) } }
    }

    // The TV started its own screensaver on top (another app's): step aside, so one Back gets you home (issue #9).
    private val dreamReceiver = object : android.content.BroadcastReceiver() {
        override fun onReceive(c: android.content.Context, i: android.content.Intent) { if (!isFinishing) finish() }
    }
    override fun onStart() {
        SaverControl.inSaver = true
        super.onStart()
        runCatching {
            val f = android.content.IntentFilter(android.content.Intent.ACTION_DREAMING_STARTED)
            if (android.os.Build.VERSION.SDK_INT >= 33) registerReceiver(dreamReceiver, f, android.content.Context.RECEIVER_EXPORTED)
            else @Suppress("UnspecifiedRegisterReceiverFlag") registerReceiver(dreamReceiver, f)
        }
    }
    override fun onStop() {
        SaverControl.inSaver = false
        runCatching { unregisterReceiver(dreamReceiver) }
        super.onStop()
        // Out of sight (Home pressed, another app opened over it): it ends. Left behind the home screen it kept
        // loading and decoding its pictures, a burst of work every few seconds while you were on the home screen.
        if (!isChangingConfigurations && !isFinishing) finish()
    }

    @android.annotation.SuppressLint("RestrictedApi")
    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        // ◀ ▶ change the video, OK shows / hides the info; any other key ends it.
        val k = event.keyCode
        val st = app().settings
        // A menu open on it (hold OK on a trailer): the keys are the menu's.
        if (SaverControl.popOpen.value) return super.dispatchKeyEvent(event)
        if (st.saverMode != "system" && SaverControl.onKey(event, st)) return true
        if (event.action == KeyEvent.ACTION_DOWN) exit()
        return true
    }
    // Touch (a tablet): a swipe is the screensaver's own key (◀ ▶ the next one, up from the bottom ▼ the cameras, down
    // from the top's middle ▲ the island); a tap ends it, as any key does.
    private var downX = 0f; private var downY = 0f; private var swiped = true
    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        if (!com.glasslauncher.tv.ui.Touch.on) { if (ev.actionMasked == MotionEvent.ACTION_DOWN) exit(); return true }
        val w = window.decorView.width.toFloat().coerceAtLeast(1f); val h = window.decorView.height.toFloat().coerceAtLeast(1f)
        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN -> { downX = ev.x; downY = ev.y; swiped = false }
            MotionEvent.ACTION_MOVE -> if (!swiped) {
                val dx = ev.x - downX; val dy = ev.y - downY; val far = 60 * resources.displayMetrics.density
                val code = when {
                    kotlin.math.abs(dx) > far && kotlin.math.abs(dx) > kotlin.math.abs(dy) -> if (dx < 0) KeyEvent.KEYCODE_DPAD_RIGHT else KeyEvent.KEYCODE_DPAD_LEFT
                    dy < -far && downY > h * 0.8f -> KeyEvent.KEYCODE_DPAD_DOWN
                    dy > far && downY < h * 0.15f && downX in w * 0.3f..w * 0.7f -> KeyEvent.KEYCODE_DPAD_UP
                    else -> 0
                }
                if (code != 0) { swiped = true; val t = android.os.SystemClock.uptimeMillis()
                    dispatchKeyEvent(KeyEvent(t, t, KeyEvent.ACTION_DOWN, code, 0)); dispatchKeyEvent(KeyEvent(t, t, KeyEvent.ACTION_UP, code, 0)) }
            }
            MotionEvent.ACTION_UP -> if (!swiped) exit()
        }
        return true
    }
    // A mouse: a press, the wheel or the pointer really moved (an air mouse trembles; the pointer comes in after a click).
    private val openedAt = android.os.SystemClock.uptimeMillis()
    private val wake by lazy { com.glasslauncher.tv.ui.PointerWake(40 * resources.displayMetrics.density) { openedAt } }
    override fun dispatchGenericMotionEvent(ev: MotionEvent): Boolean { if (wake.wakes(ev)) exit(); return true }

    /**
     * Closes it faded to black, and the home screen then comes out of black. Closing straight away showed the home
     * screen half over the video for a moment, then it snapped (the video's surface went before the fade ended).
     */
    private var exiting = false
    private fun exit() {
        if (exiting || isFinishing) return
        exiting = true
        SaverControl.out.value = true
        // What it was showing, for the background (Same video).
        SaverControl.endedTitle = SaverControl.playingTitle
        SaverControl.endedId = SaverControl.currentId()
        SaverControl.endedLooping = SaverControl.looping((application as com.glasslauncher.tv.GlassApp).settings)
        // (The player's own place: counted from when the video was asked for, it ran ahead by the loading time.)
        SaverControl.endedPos = SaverControl.positionNow?.invoke()?.takeIf { it > 0 } ?: (SaverControl.playingFrom + (android.os.SystemClock.uptimeMillis() - SaverControl.playingSince))
        SaverControl.positionNow = null
        SaverControl.endedAt = android.os.SystemClock.uptimeMillis()
        window.decorView.postDelayed({
            com.glasslauncher.tv.ui.SaverGate.cover.floatValue = 1f
            com.glasslauncher.tv.ui.VideoFrames.saverClosed()
            finish(); @Suppress("DEPRECATION") overridePendingTransition(0, 0)
        }, 230)
    }
}

/** How a poster moves while it shows (*Posters move*): the page's picture and the glass over it read the same two. */
private class Drift(how: String) {
    val go = androidx.compose.animation.core.Animatable(0f)
    val zoom = androidx.compose.runtime.derivedStateOf { when (how) { "zoom" -> 1f + 0.14f * go.value; "off" -> 1f; else -> 1.12f } }
    // (Never past the picture's edge: half of what the zoom adds on each side.)
    val pan = androidx.compose.runtime.derivedStateOf { if (how == "slide") (go.value - 0.5f) * 0.12f else 0f }
}

/** The catalog backdrops, slowly moving, with each title's logo. */
@Composable
internal fun Slideshow(app: GlassApp) {
    val raw by app.catalogs.items.collectAsState()
    val enriched by app.catalogs.enrichedItems.collectAsState()
    // The ones not shown lately first, as the trailers (it went through the carousel's order from its first title at every start: the same few each time).
    var items by remember { mutableStateOf(emptyList<com.glasslauncher.tv.data.HeroItem>()) }
    var index by remember { mutableIntStateOf(0) }
    LaunchedEffect(raw) {
        val have = items.map { it.key }.toSet()
        val fresh = raw.filter { it.background.isNotBlank() && it.key !in have }.distinctBy { it.key }
        if (fresh.isEmpty()) return@LaunchedEffect
        val shown = com.glasslauncher.tv.ui.SaverPlayed.keys(app, "posters")
        if (items.isNotEmpty()) index = index.mod(items.size)
        val i = if (items.isEmpty()) 0 else (index + 2).coerceAtMost(items.size)
        items = items.take(i) + com.glasslauncher.tv.ui.SaverPlayed.order(items.drop(i) + fresh, shown) { it.key }
    }
    var skip by remember { mutableIntStateOf(0) }
    LaunchedEffect(items.size, skip) { while (items.size > 1) { delay(12_000); index++ } }
    // ◀ ▶: the one before or the next (the 12 s start again).
    LaunchedEffect(Unit) {
        while (true) {
            delay(100)
            val k = SaverControl.step
            if (k != 0) { SaverControl.step = 0; index += k; skip++ }
        }
    }
    val item = items.takeIf { it.isNotEmpty() }?.let { val r = it[index.mod(it.size)]; enriched[r.key] ?: r }
    // (Passed over quickly with ◀ ▶: not counted as shown.)
    LaunchedEffect(item?.key) { item?.key?.let { delay(4_000); com.glasslauncher.tv.ui.SaverPlayed.add(app, it, "posters") } }
    val ctx = androidx.compose.ui.platform.LocalContext.current
    // The next one's picture and logo are got ready while this one shows (titles from anywhere in the list aren't on the TV yet: the screen went black till theirs came).
    LaunchedEffect(index, items) {
        val n = items.takeIf { it.size > 1 }?.let { val r = it[(index + 1).mod(it.size)]; enriched[r.key] ?: r } ?: return@LaunchedEffect
        for (u in listOf(n.background, n.logo)) if (u.isNotBlank()) coil3.SingletonImageLoader.get(ctx).enqueue(coil3.request.ImageRequest.Builder(ctx).data(u).size(ctx.resources.displayMetrics.widthPixels, ctx.resources.displayMetrics.heightPixels).build())
    }
    // OK opens the title on screen in Nuvio.
    val itemNow = androidx.compose.runtime.rememberUpdatedState(item)
    // Held OK: the title's menu, as on the trailers (it opened the title like OK, and the next keys went to Nuvio).
    var pop by remember { mutableStateOf<com.glasslauncher.tv.ui.PopState?>(null) }
    fun openIt(it: com.glasslauncher.tv.data.HeroItem) { com.glasslauncher.tv.data.NuvioLaunch.open(ctx, app.settings, app.http, it); SaverControl.afterOpen?.invoke() }
    fun menuFor(it: com.glasslauncher.tv.data.HeroItem) {
        val inLib = app.library.has(it.key)
        val liked = app.settings.liked(it.key)
        pop = com.glasslauncher.tv.ui.PopState(it.name, listOf(
            com.glasslauncher.tv.ui.PopOption("Open in Nuvio") { openIt(it) },
            com.glasslauncher.tv.ui.PopOption("Next") { SaverControl.step = 1 },
            com.glasslauncher.tv.ui.PopOption(if (inLib) "Remove from Library" else "Add to Library", if (inLib) "✓" else "") {
                val now = app.library.toggle(it)
                com.glasslauncher.tv.ui.toast(ctx, if (now) "Saved to Library · ${it.name}" else "Removed from Library · ${it.name}")
            },
            com.glasslauncher.tv.ui.PopOption(if (liked) "Liked" else "Like", if (liked) "♥" else "") {
                val now = app.library.toggleLike(it)
                com.glasslauncher.tv.ui.toast(ctx, if (now) "Liked · ${it.name}" else "Like removed · ${it.name}")
            },
        ), null)
    }
    androidx.compose.runtime.DisposableEffect(Unit) {
        SaverControl.onOk = { itemNow.value?.let { openIt(it) } }
        SaverControl.onLong = { itemNow.value?.let { menuFor(it) } }
        onDispose { SaverControl.onOk = null; SaverControl.onLong = null; SaverControl.popOpen.value = false }
    }
    LaunchedEffect(pop) { SaverControl.popOpen.value = pop != null }
    val url = item?.background
    // (The glass over the posters shows the one on screen: a small copy of it, made as it comes.)
    val st = app.settings
    var came by remember { mutableStateOf<Triple<String, coil3.Image, Drift>?>(null) }
    val mine = remember { arrayOfNulls<Still>(1) }
    LaunchedEffect(came) {
        val (u, pic, drift) = came ?: return@LaunchedEffect
        val (small, soft) = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
            runCatching { cut(pic.toBitmap().let { b -> if (b.config == android.graphics.Bitmap.Config.HARDWARE) b.copy(android.graphics.Bitmap.Config.ARGB_8888, false) else b }, 720, 405)
                .let { it to com.glasslauncher.tv.ui.blurredBackdrop(it, st.blurRadius) } }.getOrNull()
        } ?: return@LaunchedEffect
        if (u == itemNow.value?.background) { mine[0] = SaverFrames.show(small, soft, drift.zoom, drift.pan); mine[0]?.mix?.animateTo(1f, tween(1200)) }
    }
    androidx.compose.runtime.DisposableEffect(Unit) { onDispose { SaverFrames.clear(mine[0]) } }
    Crossfade(targetState = url, animationSpec = tween(1600), label = "show") { u ->
        // Each poster its own movement, from its start (one for all of them turned round with every second poster).
        val drift = remember { Drift(st.saverPosterMove) }
        LaunchedEffect(Unit) { drift.go.animateTo(1f, infiniteRepeatable(tween(16_000, easing = LinearEasing), RepeatMode.Reverse)) }
        Box(Modifier.fillMaxSize().clipToBounds()) {
            if (u != null) AsyncImage(
                model = u, contentDescription = null, contentScale = ContentScale.Crop, onSuccess = { if (u == itemNow.value?.background) came = Triple(u, it.result.image, drift) },
                modifier = Modifier.fillMaxSize().graphicsLayer { scaleX = drift.zoom.value; scaleY = scaleX; translationX = drift.pan.value * size.width }.alpha(0.95f),
            )
        }
    }
    // Soft shade so the logo reads on bright frames.
    Box(Modifier.fillMaxSize().background(androidx.compose.ui.graphics.Brush.verticalGradient(
        0.55f to Color.Transparent, 1f to Color.Black.copy(alpha = 0.55f))))
    Crossfade(targetState = item, animationSpec = tween(1600), label = "logo") { it ->
        Box(Modifier.fillMaxSize().padding(start = 64.dp, bottom = 52.dp), contentAlignment = Alignment.BottomStart) {
            if (it != null) {
                if (it.logo.isNotBlank()) AsyncImage(
                    model = it.logo, contentDescription = it.name, contentScale = ContentScale.Fit,
                    alignment = Alignment.BottomStart,
                    modifier = Modifier.size(380.dp, 150.dp),
                ) else com.glasslauncher.tv.ui.Plain(it.name, color = Color.White, fontSize = 40.sp, fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold)
            }
        }
    }
    // The menu (held OK) in the screensaver's own glass, as the trailers' one.
    androidx.compose.foundation.layout.BoxWithConstraints(Modifier.fillMaxSize()) {
        val s = maxWidth.value / 960f
        val env = saverGlass(st, constraints.maxWidth, constraints.maxHeight)
        val envRef = androidx.compose.runtime.rememberUpdatedState(env)
        androidx.compose.runtime.CompositionLocalProvider(com.glasslauncher.tv.ui.LocalGlassEnv provides env, com.glasslauncher.tv.ui.LocalGlassEnvRef provides envRef) {
            com.glasslauncher.tv.ui.PopMenuHost(pop, s, st.menuStyle) { pop = null }
        }
    }
}
