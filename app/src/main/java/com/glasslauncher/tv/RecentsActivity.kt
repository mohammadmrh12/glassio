package com.glasslauncher.tv

import android.os.Bundle
import android.view.KeyEvent as AKeyEvent
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import com.glasslauncher.tv.ui.Plain
import com.glasslauncher.tv.ui.Text
import com.glasslauncher.tv.ui.requester
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.*
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.glasslauncher.tv.data.AppEntry
import com.glasslauncher.tv.data.AppHistory
import com.glasslauncher.tv.data.LocalShell
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Hold Home: the apps open in the background, like the Apple TV app switcher — big cards side by side,
 * the app's name above each one. OK opens it, Up throws it away (the app is closed for real,
 * force-stopped, so it isn't there next time), Back returns. Only apps with a running process are listed
 * (no PiPup, launchers or system screens). With the TV's ADB access the list is exact (apps with a running process)
 * and closing force-stops; without it (USB debugging off) the apps Glassio saw on screen lately are listed
 * ([AppHistory]) and closing ends their background process.
 */
class RecentsActivity : ComponentActivity() {
    // (A TV's own Back for the mouse's right button and mouseRoot's: one of the two only, as in MainActivity.)
    @android.annotation.SuppressLint("RestrictedApi") // a plain Activity override; lint misreads the androidx stub (as MainActivity)
    override fun dispatchKeyEvent(event: android.view.KeyEvent): Boolean =
        com.glasslauncher.tv.ui.Touch.mouseKey(event) || super.dispatchKeyEvent(event)
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val app = application as GlassApp
        showing = this
        // (A mouse's right button is Back here too.)
        setContent { com.glasslauncher.tv.ui.GlassType { com.glasslauncher.tv.ui.MouseRoot { Recents(app) { close() } } } }
    }

    fun close() { if (!isFinishing) { finish(); overridePendingTransition(0, android.R.anim.fade_out) } }

    override fun onDestroy() {
        if (showing === this) showing = null
        super.onDestroy()
    }

    companion object {
        /** The recent apps on screen now: their remote button pressed again closes them. */
        @Volatile var showing: RecentsActivity? = null
        private val SKIP = setOf(
            "com.glasslauncher.tv", "com.glasslauncher.tv.play", "nl.rogro82.pipup", "com.google.android.apps.tv.launcherx", "com.google.android.tvlauncher",
            "com.android.tv.settings", "com.google.android.tv.settings", "com.android.systemui", "com.google.android.apps.tv.dreamx",
            "com.google.android.katniss", "com.google.android.tvrecommendations", "com.android.vending", "com.google.android.permissioncontroller",
        )

        /** True when the list came from ADB (closing force-stops then). */
        @Volatile var viaAdb = false

        /** Newest first: through ADB when the TV allows it, otherwise the apps used lately (no ADB needed). */
        fun open(app: GlassApp): List<AppEntry> {
            // (#151, a Shield: TV access worked and gave nothing (its apps' processes had been ended for memory), and the
            // list said "No apps used lately". An empty answer now falls back to the apps used lately.)
            val adb = if (app.settings.recentsAdb) openAdb(app)?.takeIf { it.isNotEmpty() } else null
            viaAdb = adb != null
            if (adb != null) return adb
            return AppHistory.recent(app).filter { it !in SKIP && !it.startsWith("com.google.android.apps.tv.launcher") }
                .mapNotNull { entry(app, it) }.take(12)
                .also { com.glasslauncher.tv.data.Glog.i("Recent apps: ${it.size} used lately" + (if (app.settings.recentsAdb) " (TV access gave none)" else "")) }
        }

        private fun entry(app: GlassApp, p: String): AppEntry? {
            val pm = app.packageManager
            return app.apps.apps.value.firstOrNull { it.pkg == p } ?: runCatching {
                val i = pm.getLeanbackLaunchIntentForPackage(p) ?: pm.getLaunchIntentForPackage(p) ?: return@runCatching null
                AppEntry(p, pm.getApplicationLabel(pm.getApplicationInfo(p, 0)).toString(), i.component ?: return@runCatching null, pm.getLeanbackLaunchIntentForPackage(p) != null)
            }.getOrNull()
        }

        /** Without ADB the card goes from the list; the app's background process ends where Android allows it (up to Android 13; newer TVs free its memory themselves). */
        fun closeApp(ctx: android.content.Context, pkg: String, last: Boolean) {
            if (last) AppHistory.forgetAll(ctx, emptyList()) else AppHistory.forget(ctx, pkg)
            if (viaAdb) LocalShell.run(ctx, "am force-stop $pkg; true")
            else runCatching { ctx.getSystemService(android.app.ActivityManager::class.java).killBackgroundProcesses(pkg) }
        }

        /** Apps with a task and a running process, newest first (needs ADB). */
        private fun openAdb(app: GlassApp): List<AppEntry>? {
            val out = LocalShell.run(app, "dumpsys activity recents | grep -E 'Recent #|realActivity=|lastActiveTime='; echo '=====PS'; ps -A -o NAME; true").getOrNull() ?: return null
            val recents = out.substringBefore("=====PS"); val ps = out.substringAfter("=====PS")
            val running = ps.lineSequence().map { it.trim().substringBefore(':') }.filter { it.isNotBlank() }.toHashSet()
            val known = app.apps.apps.value.associateBy { it.pkg }
            val pm = app.packageManager
            fun pkgOf(a: String): String? {
                var x = a
                while (x.contains('.')) {
                    if (known.containsKey(x) || runCatching { pm.getApplicationInfo(x, 0) }.isSuccess) return x
                    x = x.substringBeforeLast('.')
                }
                return null
            }
            // Each task: its app and when it was last used ("inactive for 106s").
            val now = System.currentTimeMillis()
            val named = Regex("type=standard A=\\d+:([A-Za-z0-9_.]+)"); val real = Regex("realActivity=\\{?([A-Za-z0-9_.]+)/"); val idle = Regex("inactive for (\\d+)s")
            val tasks = recents.split(Regex("""\* Recent #""")).drop(1).mapNotNull { t ->
                val p = (named.find(t)?.let { pkgOf(it.groupValues[1]) } ?: real.find(t)?.let { pkgOf(it.groupValues[1]) }) ?: return@mapNotNull null
                p to idle.find(t)?.let { now - it.groupValues[1].toLong() * 1000 }
            }.filter { (p, _) -> p !in SKIP && !p.startsWith("com.google.android.apps.tv.launcher") }
            // (Open ones first; with none still running, the TV's own recent tasks: switching to one starts it again.)
            val open = AppHistory.open(tasks, running, now) { AppHistory.goneAt(app, it) }
            com.glasslauncher.tv.data.Glog.i("Recent apps: ${tasks.size} tasks, ${tasks.count { it.first in running }} running, ${open.size} listed (TV access)")
            return open
                .mapNotNull { p ->
                    known[p] ?: runCatching {
                        val i = pm.getLeanbackLaunchIntentForPackage(p) ?: pm.getLaunchIntentForPackage(p) ?: return@runCatching null
                        AppEntry(p, pm.getApplicationLabel(pm.getApplicationInfo(p, 0)).toString(), i.component ?: return@runCatching null, pm.getLeanbackLaunchIntentForPackage(p) != null)
                    }.getOrNull()
                }.toList()
        }
    }
}

@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
private fun Recents(app: GlassApp, close: () -> Unit) {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    var list by remember { mutableStateOf<List<AppEntry>?>(null) }
    val gone = remember { mutableStateListOf<String>() }
    val scope = rememberCoroutineScope()
    LaunchedEffect(Unit) {
        list = withContext(Dispatchers.IO) { RecentsActivity.open(app) }
    }
    val first = remember { FocusRequester() }
    // Clean and speed up under the cards (asked for in #120): ▼ reaches it, ▲ goes back to the card it came from.
    // (▼ did nothing here before, so every other key is as it was: ◀ ▶ along the cards, ▲ closes one, OK opens, Back leaves.)
    val clean = remember { FocusRequester() }
    val cards = remember { HashMap<String, FocusRequester>() }
    var cur by remember { mutableStateOf<String?>(null) }
    var cleanOn by remember { mutableStateOf(false) }
    val shown = list.orEmpty().filter { it.pkg !in gone }
    val enter = remember { Animatable(0f) }
    LaunchedEffect(Unit) { enter.animateTo(1f, tween(260)) }
    androidx.compose.foundation.layout.BoxWithConstraints(
        Modifier.fillMaxSize().graphicsLayer { alpha = enter.value }.background(Color.Black.copy(alpha = 0.78f))
            .onPreviewKeyEvent { if (it.type == KeyEventType.KeyUp && (it.key == Key.Back || it.key == Key.Escape)) { close(); true } else false },
    ) {
        // Cards about two thirds of the screen wide, the selected one in the middle, the next ones peeking.
        val cardW = maxWidth * 0.62f; val cardH = cardW * 9f / 16f
        val side = (maxWidth - cardW) / 2
        val state = rememberLazyListState()
        if (app.settings.recentsInfo) RecentInfo(app, Modifier.align(Alignment.TopCenter).padding(top = 14.dp))
        // (A little lower with the figures above.)
        Column(Modifier.align(Alignment.Center).fillMaxWidth().padding(top = if (app.settings.recentsInfo) 24.dp else 0.dp)) {
            if (shown.isEmpty()) {
                Text(if (list == null) " " else "No apps used lately",
                    color = Color.White.copy(alpha = 0.65f), fontSize = 18.sp, modifier = Modifier.align(Alignment.CenterHorizontally))
            }
            androidx.compose.runtime.CompositionLocalProvider(androidx.compose.foundation.gestures.LocalBringIntoViewSpec provides CenterSpec) {
                LazyRow(state = state, contentPadding = PaddingValues(horizontal = side), horizontalArrangement = Arrangement.spacedBy(36.dp)) {
                    itemsIndexed(shown, key = { _, e -> e.pkg }) { idx, e ->
                        RecentCard(app, e, cardW, cardH, (if (idx == 0) Modifier.focusRequester(first) else Modifier).focusRequester(cards.requester(e.pkg)),
                            onFocus = { cur = e.pkg }, onDown = { runCatching { clean.requestFocus() } },
                            onOpen = { com.glasslauncher.tv.ui.AppLock.open(app, ctx, e); close() },
                            onClose = {
                                gone.add(e.pkg)
                                // Closed for real (it stayed in the list and came back otherwise).
                                scope.launch(Dispatchers.IO) { RecentsActivity.closeApp(ctx, e.pkg, last = shown.size <= 1) }
                                if (shown.size <= 1) scope.launch { delay(400); close() }
                            })
                    }
                }
            }
            Spacer(Modifier.height(30.dp))
            if (shown.isNotEmpty()) Text("Swipe up (▲) to close an app", color = Color.White.copy(alpha = 0.45f), fontSize = 13.sp,
                modifier = Modifier.align(Alignment.CenterHorizontally))
            if (shown.isNotEmpty()) {
                Spacer(Modifier.height(14.dp))
                Row(Modifier.align(Alignment.CenterHorizontally).clip(RoundedCornerShape(50))
                    .background(if (cleanOn) Color.White else Color.White.copy(alpha = 0.10f)).padding(horizontal = 16.dp, vertical = 7.dp)
                    .focusRequester(clean).onFocusChanged { cleanOn = it.isFocused }
                    .onKeyEvent {
                        if (it.type != KeyEventType.KeyDown) return@onKeyEvent false
                        when (it.nativeKeyEvent.keyCode) {
                            AKeyEvent.KEYCODE_DPAD_UP -> { runCatching { (cards[cur] ?: first).requestFocus() }; true }
                            // (The apps are closed by it: the list would be stale, so this screen goes; the note says what was freed.)
                            AKeyEvent.KEYCODE_DPAD_CENTER, AKeyEvent.KEYCODE_ENTER -> { com.glasslauncher.tv.data.Cleaner.runAndSay(ctx); close(); true }
                            AKeyEvent.KEYCODE_DPAD_LEFT, AKeyEvent.KEYCODE_DPAD_RIGHT, AKeyEvent.KEYCODE_DPAD_DOWN -> true
                            else -> false
                        }
                    }.focusable(), verticalAlignment = Alignment.CenterVertically) {
                    Text("▼  ", color = if (cleanOn) Color.Black.copy(alpha = 0.5f) else Color.White.copy(alpha = 0.4f), fontSize = 11.sp)
                    Text("Clean and speed up", color = if (cleanOn) Color.Black else Color.White.copy(alpha = 0.7f), fontSize = 13.sp, fontWeight = FontWeight.Medium)
                }
            }
        }
        LaunchedEffect(shown.size) { if (shown.isNotEmpty()) { delay(40); runCatching { first.requestFocus() } } }
        if (list != null && shown.isEmpty()) Box(Modifier.fillMaxSize().focusable().onKeyEvent { if (it.type == KeyEventType.KeyUp) { close(); true } else false })
    }
}

/** What the TV has in use, over the cards: memory, processor (through TV access) and storage, read again every two seconds. */
@Composable
private fun RecentInfo(app: GlassApp, modifier: Modifier) {
    val SI = com.glasslauncher.tv.data.SystemInfo
    val y by produceState(SI.latest) {
        value = withContext(Dispatchers.IO) { SI.read(app, false) }
        // (Never asks the TV for access by itself.)
        while (true) { value = withContext(Dispatchers.IO) { SI.read(app, LocalShell.worked(app)) }; delay(2000) }
    }
    @Composable fun one(name: String, words: String, part: Float) = Row(verticalAlignment = Alignment.CenterVertically) {
        Text(name, color = Color.White.copy(alpha = 0.6f), fontSize = 12.sp, fontWeight = FontWeight.Medium)
        Spacer(Modifier.width(7.dp))
        Text(words, color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.width(8.dp))
        val p by animateFloatAsState(part.coerceIn(0f, 1f), tween(400), label = "part")
        val ink = if (part > 0.9f) Color(0xFFFF6B5E) else Color.White.copy(alpha = 0.85f)
        androidx.compose.foundation.Canvas(Modifier.size(54.dp, 4.dp)) {
            val r = androidx.compose.ui.geometry.CornerRadius(size.height / 2)
            drawRoundRect(Color.White.copy(alpha = 0.18f), cornerRadius = r)
            if (p > 0f) drawRoundRect(ink, size = androidx.compose.ui.geometry.Size((size.width * p).coerceAtLeast(size.height), size.height), cornerRadius = r)
        }
    }
    y?.let { v -> Row(modifier, horizontalArrangement = Arrangement.spacedBy(26.dp)) {
        if (v.ramTotal > 0) one("RAM", "${SI.gb(v.ramUsed)} / ${SI.gb(v.ramTotal)}", v.ramUsed.toFloat() / v.ramTotal)
        if (v.cpu >= 0) one("CPU", "${v.cpu}%", v.cpu / 100f)
        if (v.storeTotal > 0) one("Storage", "${SI.gb(v.storeUsed)} / ${SI.gb(v.storeTotal)}", v.storeUsed.toFloat() / v.storeTotal)
    } }
}

/** The selected card sits in the middle of the screen. */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
private object CenterSpec : androidx.compose.foundation.gestures.BringIntoViewSpec {
    override fun calculateScrollDistance(offset: Float, size: Float, containerSize: Float): Float = offset - (containerSize - size) / 2f
}

@Composable
private fun RecentCard(app: GlassApp, e: AppEntry, w: androidx.compose.ui.unit.Dp, h: androidx.compose.ui.unit.Dp, modifier: Modifier, onFocus: () -> Unit, onDown: () -> Unit, onOpen: () -> Unit, onClose: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    var leaving by remember { mutableStateOf(false) }
    var art by remember { mutableStateOf(app.apps.cachedArtwork(e)) }
    LaunchedEffect(e.pkg) { if (art == null) art = withContext(Dispatchers.IO) { app.apps.artwork(e) } }
    val scale by animateFloatAsState(if (focused) 1f else 0.9f, tween(220), label = "s")
    val dim by animateFloatAsState(if (focused) 1f else 0.55f, tween(220), label = "d")
    val lift by animateFloatAsState(if (leaving) -1f else 0f, tween(320), label = "y")
    LaunchedEffect(leaving) { if (leaving) { delay(300); onClose() } }
    Column(
        modifier.width(w)
            .graphicsLayer { scaleX = scale; scaleY = scale; translationY = lift * size.height * 1.4f; alpha = (1f + lift) * dim }
            .onFocusChanged { focused = it.isFocused; if (it.isFocused) onFocus() }
            .onKeyEvent {
                if (it.type != KeyEventType.KeyDown) return@onKeyEvent false
                when (it.nativeKeyEvent.keyCode) {
                    AKeyEvent.KEYCODE_DPAD_UP -> { leaving = true; true }
                    AKeyEvent.KEYCODE_DPAD_DOWN -> { onDown(); true }
                    AKeyEvent.KEYCODE_DPAD_CENTER, AKeyEvent.KEYCODE_ENTER -> { onOpen(); true }
                    else -> false
                }
            }.focusable(),
    ) {
        // Above the card: the app's name (its icon is on the card itself), close to it and clear of the figures at the top.
        Plain(e.label, color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(start = 6.dp, bottom = 6.dp))
        val shape = RoundedCornerShape(26.dp)
        Box(Modifier.size(w, h).clip(shape).background(Color(0xFF1C1C21)), contentAlignment = Alignment.Center) {
            // The app's own picture, large and blurred behind (Apple shows the app's last screen; Android keeps
            // that private, so its artwork stands in), and the icon in the middle.
            art?.let { a ->
                Image(a.bmp, null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize().graphicsLayer {
                    renderEffect = BlurEffect(60f, 60f, TileMode.Clamp); scaleX = 1.3f; scaleY = 1.3f; alpha = 0.85f
                })
                Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.06f), Color.Black.copy(alpha = 0.28f)))))
                Image(a.bmp, e.label, contentScale = ContentScale.Fit, modifier = Modifier.fillMaxWidth(0.34f).aspectRatio(1.6f).clip(RoundedCornerShape(16.dp)))
            } ?: Plain(e.label, color = Color.White, fontSize = 26.sp)
        }
    }
}
