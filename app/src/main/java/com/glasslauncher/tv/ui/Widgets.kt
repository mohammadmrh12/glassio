package com.glasslauncher.tv.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.glasslauncher.tv.GlassApp
import coil3.request.allowHardware
import coil3.toBitmap
import com.glasslauncher.tv.data.I18n
import com.glasslauncher.tv.data.Settings
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.roundToInt
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.ui.platform.LocalDensity

/**
 * Widgets (#56, EB; then his asks): a board over the home screen in the look of Apple's new home view (glass cards
 * with big corners and a light rim over the wallpaper blurred behind them, a small coloured heading, big light
 * numbers), opened from its dock icon ([WidgetsUi.DOCK_PKG]), the menu's *Widgets* row (controls only) or a remote
 * button; or always, as the home screen itself (*Widget home*, `widgetsHomeMode`).
 *
 * Each widget has a size (small 1×1, wide 2×1, large 2×2, big 3×2 on a grid of six), a look (with the theme by
 * default, frosted, in a colour, dark, no plate), a colour and its own options (hold OK). What it shows is fitted to
 * its card ([Fit]): no empty edges. The ＋ card opens the store. Some can also stand on the home screen and on the
 * video screensaver ([MiniWidgets]: small, never selected; on the screensaver always drifting, for OLED screens).
 * Kept per profile in `widgets`, one line a widget.
 */
object WidgetsUi {
    const val DOCK_PKG = "widgets:all"
    val board = mutableStateOf(false)
    /** The dock's end the board was opened from ("right": ▶ past the last app, "left": ◀ past the first; else ""): the way back is the other arrow. */
    @Volatile var side = ""
    /** The dock app the board was opened from with an arrow: the selection goes back to it, not to the Widgets icon. */
    @Volatile var backTo: String? = null
    /** The widget whose game is being played (its id), over the board. */
    val game = mutableStateOf<String?>(null)
    /** A still of the screen as the board opened: lightly blurred behind the board, heavily behind each card (frost). */
    val backdrop = mutableStateOf<Pair<androidx.compose.ui.graphics.ImageBitmap, androidx.compose.ui.graphics.ImageBitmap>?>(null)
    /**
     * Opens the board, with the wallpaper itself behind it (the slide's picture, the photo, the picture or the video's
     * frame, blurred): nothing of the home screen shows under it, the dock neither (his ask), and the home screen isn't
     * drawn while it is up (it was blurred live in every frame: heavy).
     */
    fun open(ctx: android.content.Context? = null, delayMs: Long = 0, side: String = "") {
        this.side = side
        if (side.isEmpty()) backTo = null
        val app = ctx?.applicationContext as? GlassApp
        if (app == null) { board.value = true; return }
        android.os.Handler(android.os.Looper.getMainLooper()).postDelayed({ loadBackdrop(app) { board.value = true } }, delayMs)
    }
    /** Reads and blurs the wallpaper, then [then] on the main thread (also with nothing: a plain dark ground). */
    /** The board's own picture, sent from the phone (Settings: `widgetsBg`). */
    fun bgFile(ctx: android.content.Context) = java.io.File(ctx.filesDir, "widgets-bg.jpg")
    /** Bumped when a new picture of its own arrives. */
    val picRev = mutableIntStateOf(0)
    /** What the picture behind the board was made from (it is made again when this changes). */
    @Volatile var loadedFrom = ""
    fun backdropKey(st: Settings) = "${st.widgetsBg}|${st.widgetsBgBlur}|${picRev.intValue}|${st.bgMode}|" + when (st.bgMode) {
        // (Where the wallpaper comes from too: at a cold start in Widget home it wasn't there yet, and the board kept
        // its plain dark ground for good.)
        // (The picture the carousel shows, not the slide's first one: they differed, his report.)
        "carousel" -> HeroNow.picture.value ?: HeroNow.item.value?.background; "photos" -> com.glasslauncher.tv.data.Photos.current.value?.url
        // (A video: only whether a copy of it was there at all; once the picture is made from one it stays, the copies
        // stopping under the board made it come and go.)
        "image" -> st.bgImage; else -> (loadedFrom.isNotEmpty() || VideoFrames.sharp.value != null).toString() }
    /** Reads and blurs the wallpaper (or the board's own picture), then [then] on the main thread (also with nothing: a plain dark ground). */
    fun loadBackdrop(app: GlassApp, then: () -> Unit = {}) {
        val st = app.settings
        val main = android.os.Handler(android.os.Looper.getMainLooper())
        val own = st.widgetsBg && bgFile(app).isFile
        // (Blur off counts for the wallpaper too, not only for a picture of one's own: his report.)
        val sharp = !st.widgetsBgBlur
        val key = backdropKey(st)
        val video = if (!own && (st.bgMode == "aerial" || st.bgMode == "video")) VideoFrames.sharp.value?.let { runCatching { it.asAndroidBitmap().copy(android.graphics.Bitmap.Config.ARGB_8888, false) }.getOrNull() } else null
        val url = if (own) null else when (st.bgMode) { "carousel" -> HeroNow.picture.value ?: HeroNow.item.value?.background; "photos" -> com.glasslauncher.tv.data.Photos.current.value?.url
            "image" -> st.bgImage.takeIf { it.isNotBlank() }?.let { CustomBackground.uri(it) }; else -> null }
        val no = ++loads
        com.glasslauncher.tv.data.Bg.io("glass-widgets-bg") {
          var pair: Pair<androidx.compose.ui.graphics.ImageBitmap, androidx.compose.ui.graphics.ImageBitmap>? = null
          var got = false
          try {
            val src = if (own) runCatching { decodeFile(bgFile(app)) }.getOrNull() else video ?: url?.let { u -> runCatching {
                val r = coil3.SingletonImageLoader.get(app).execute(coil3.request.ImageRequest.Builder(app).data(u).size(1280, 720)
                    .allowHardware(false).build())
                (r as? coil3.request.SuccessResult)?.image?.toBitmap()
            }.getOrNull() }
            got = src != null
            pair = runCatching { blurPair(src ?: android.graphics.Bitmap.createBitmap(16, 9, android.graphics.Bitmap.Config.ARGB_8888).apply { eraseColor(0xFF1C1C22.toInt()) }, st.widgetsDim, sharp) }
                .onFailure { com.glasslauncher.tv.data.Glog.w("Widgets: the wallpaper behind them", it) }.getOrNull()
          } finally {
            // (Always on: a failure leaves a plain dark ground. A load the board was closed under, or an older one, is dropped.)
            // (Only a real picture counts as loaded: the plain stand-in is made again once the wallpaper is there.)
            com.glasslauncher.tv.data.Glog.i("Widgets: picture behind them from " + (if (own) "their own" else st.bgMode) + if (got) "" else " (not there yet: a plain ground)")
            main.post { if (no == loads) { if (pair != null) { backdrop.value = pair; loadedFrom = if (got) key else "" }; then() } }
          }
        }
    }
    /**
     * Ready pictures for the board (his ask), drawn here (nothing downloaded): soft lights of colour on a deep ground,
     * like Apple's wallpapers. Name, the ground's two colours, the lights.
     */
    val READY = listOf(
        Triple("dusk", "Dusk", listOf(0xFF1B1035, 0xFF3A1A4A, 0xFFFF7A59, 0xFF9B5DE5, 0xFFF15BB5)),
        Triple("ocean", "Ocean", listOf(0xFF031B34, 0xFF06304F, 0xFF00B4D8, 0xFF0077B6, 0xFF90E0EF)),
        Triple("aurora", "Aurora", listOf(0xFF04121A, 0xFF0B2530, 0xFF2EE59D, 0xFF00C2D1, 0xFF7B61FF)),
        Triple("sunset", "Sunset", listOf(0xFF2A0E12, 0xFF4A1620, 0xFFFF9F1C, 0xFFFF4D6D, 0xFFFFD166)),
        Triple("forest", "Forest", listOf(0xFF07140D, 0xFF0F2A1B, 0xFF52B788, 0xFF2D6A4F, 0xFFB7E4C7)),
        Triple("rose", "Rose", listOf(0xFF24101A, 0xFF3D1528, 0xFFFF8FAB, 0xFFC9184A, 0xFFFFB3C6)),
        Triple("graphite", "Graphite", listOf(0xFF0E0F12, 0xFF1C1E24, 0xFF6C757D, 0xFF495057, 0xFFADB5BD)),
        Triple("midnight", "Midnight", listOf(0xFF050816, 0xFF0B1030, 0xFF3A86FF, 0xFF8338EC, 0xFF4CC9F0)),
    )
    /** Draws ready picture [key] as the board's own picture (blurred or not, as set). */
    fun useReady(app: GlassApp, key: String) {
        val p = READY.firstOrNull { it.first == key } ?: return
        com.glasslauncher.tv.data.Bg.io("glass-widgets-ready") {
            val w = 1920; val h = 1080
            val b = android.graphics.Bitmap.createBitmap(w, h, android.graphics.Bitmap.Config.ARGB_8888)
            val c = android.graphics.Canvas(b)
            val cols = p.third.map { it.toInt() }
            c.drawPaint(android.graphics.Paint().apply { shader = android.graphics.LinearGradient(0f, 0f, w.toFloat(), h.toFloat(), cols[0], cols[1], android.graphics.Shader.TileMode.CLAMP) })
            // The lights: big soft circles of the three colours, placed the same every time for one picture.
            val rnd = java.util.Random(key.hashCode().toLong())
            repeat(7) { i ->
                val col = cols[2 + i % 3]
                val x = w * (0.1f + 0.8f * rnd.nextFloat()); val y = h * (0.1f + 0.8f * rnd.nextFloat()); val r = h * (0.35f + 0.35f * rnd.nextFloat())
                val a = (0x55 + rnd.nextInt(0x40)) shl 24
                c.drawCircle(x, y, r, android.graphics.Paint().apply { isAntiAlias = true
                    shader = android.graphics.RadialGradient(x, y, r, (col and 0xFFFFFF) or a, col and 0xFFFFFF, android.graphics.Shader.TileMode.CLAMP) })
            }
            runCatching { bgFile(app).outputStream().use { b.compress(android.graphics.Bitmap.CompressFormat.JPEG, 92, it) } }.onFailure { com.glasslauncher.tv.data.Glog.w("Widgets: ready picture", it) }
            b.recycle()
            android.os.Handler(android.os.Looper.getMainLooper()).post { app.settings.widgetsBg = true; picRev.intValue++ }
        }
    }
    /** A picture from the phone, read at about the screen's size (never the whole photo). */
    private fun decodeFile(f: java.io.File): android.graphics.Bitmap? {
        val o = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
        android.graphics.BitmapFactory.decodeFile(f.absolutePath, o)
        var k = 1; while (minOf(o.outWidth, o.outHeight) / (k * 2) >= 1080) k *= 2
        return android.graphics.BitmapFactory.decodeFile(f.absolutePath, android.graphics.BitmapFactory.Options().apply { inSampleSize = k })
    }
    /** [b] cut to the screen's shape from its middle (a phone's tall photo isn't squeezed). */
    private fun to169(b: android.graphics.Bitmap): android.graphics.Bitmap {
        val want = 16f / 9f; val have = b.width.toFloat() / b.height
        if (kotlin.math.abs(have - want) < 0.02f) return b
        return if (have > want) { val w = (b.height * want).toInt(); android.graphics.Bitmap.createBitmap(b, (b.width - w) / 2, 0, w, b.height) }
        else { val h = (b.width / want).toInt(); android.graphics.Bitmap.createBitmap(b, 0, (b.height - h) / 2, b.width, h) }
    }
    private fun blurPair(src0: android.graphics.Bitmap, dim: Float, sharp: Boolean = false): Pair<androidx.compose.ui.graphics.ImageBitmap, androidx.compose.ui.graphics.ImageBitmap> {
        val src = to169(src0)
        fun sc(b: android.graphics.Bitmap, sw: Int, sh: Int) = android.graphics.Bitmap.createScaledBitmap(b, sw, sh, true)
        // (Halved on the way down and doubled on the way up, each step by two: one step of four, then steps of 4/3 and 3/2,
        // left blocks in it (his "pixelated"); and from a 1280 copy, not a 480 one.)
        fun down(b: android.graphics.Bitmap, to: Int): android.graphics.Bitmap { var x = b; while (x.width / 2 >= to) x = sc(x, x.width / 2, (x.width / 2) * 9 / 16); return x }
        fun up(b: android.graphics.Bitmap, to: Int): android.graphics.Bitmap { var x = b; while (x.width * 2 <= to) x = sc(x, x.width * 2, x.width * 2 * 9 / 16); return x }
        val out = sc(src, 1280, 720)
        // Light behind the board (his "less blur"), heavy behind the cards (frosted); in small steps (one big step showed blocks).
        // (The board's darkening is put into the picture once: drawn as a layer of its own, it cost the GPU in every frame.)
        // A picture of his own without blur: sharp, at the screen's size, only a little darker.
        val lightBmp = (if (sharp) out else up(down(out, 160), 1280)).copy(android.graphics.Bitmap.Config.ARGB_8888, true)
        val d = if (sharp) dim * 0.45f else dim
        android.graphics.Canvas(lightBmp).drawPaint(android.graphics.Paint().apply {
            shader = android.graphics.LinearGradient(0f, 0f, 0f, lightBmp.height.toFloat(), android.graphics.Color.argb((d * 0.55f * 255).toInt(), 0, 0, 0), android.graphics.Color.argb((d * 0.8f * 255).toInt(), 0, 0, 0), android.graphics.Shader.TileMode.CLAMP) })
        val light = lightBmp.asImageBitmap()
        val heavy = up(down(out, 40), 640).asImageBitmap()
        runCatching { light.prepareToDraw(); heavy.prepareToDraw() }
        return light to heavy
    }
    private var loads = 0
    fun closed() { loads++; side = ""; board.value = false; game.value = null; backdrop.value = null; arranging.value = false; moving.value = null }
    /** The Widgets icon's row above the dock (#73; *Widgets icon shows* → In a row on the home screen). */
    val rowOn = mutableStateOf(false)
    val rowPage = mutableStateOf(false)
    /** *Widgets row stays above the dock*: the row stands over this dock app (not the Music, Inputs and Search icons). */
    fun always(st: Settings, pkg: String?) = st.widgetsOn && st.widgetsRowAlways && st.bgMode != "carousel" && pkg != null && pkg != MusicUi.DOCK_PKG &&
        pkg != com.glasslauncher.tv.data.Inputs.DOCK_PKG && pkg != SearchUi.DOCK_PKG
    @Volatile var rowFocused = false
    val rowEntry = FocusRequester()
    /** The board is the home screen now (the pin icon draws itself filled; set by the board). */
    val pinShown = mutableStateOf(false)
    /** The name of the head icon selected now (shown under the title). */
    val headName = mutableStateOf("")
    /** Arranging the board (the head's Arrange icon): OK picks a widget up, the arrows move it, OK puts it down, Back ends. */
    val arranging = mutableStateOf(false)
    /** The widget picked up and moving with the arrows (from Arrange, or its menu's Move), or null. */
    val moving = mutableStateOf<String?>(null)
    /** The open game's keys (set by the game while it shows): MainActivity hands every key here first. */
    @Volatile var gameKey: ((android.view.KeyEvent) -> Boolean)? = null
    /** When a key last went to a game: a game counts as use for the screensaver only while it is being played. */
    @Volatile var gameKeyAt = 0L
    /** The board is up under the home screen (set by the home screen): its video surface steps aside. */
    val under = mutableStateOf(false)
    /** The side menu is open over the board (set by the home screen): the selection is in the menu then. */
    val menuOpen = mutableStateOf(false)
    /** Asks the board to take the selection again (the menu opened from it closed). */
    val refocus = mutableIntStateOf(0)
    /** The card to select next (one beside a card just removed). */
    val after = mutableStateOf<String?>(null)
    /** The board is up: opened, or always as the home screen (*Widget home*). The menu opens over it. */
    fun showing(st: Settings) = st.widgetsOn && (board.value || st.widgetsHomeMode) && !SearchUi.full.value

    /** Four rounded squares, the dock's icon. */
    fun dockIcon(): android.graphics.Bitmap {
        val w = 640; val h = 360
        // (Drawn at half size: a tile is ~230 px wide, and a 640 px picture shrunk to a third had stepped edges.)
        val b = android.graphics.Bitmap.createBitmap(w / 2, h / 2, android.graphics.Bitmap.Config.ARGB_8888)
        val c = android.graphics.Canvas(b).apply { scale(0.5f, 0.5f) }
        val p = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFFFFFFF.toInt(); style = android.graphics.Paint.Style.STROKE; strokeWidth = 14f }
        val f = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFFFFFFF.toInt() }
        val s = h * 0.20f; val g = h * 0.06f; val x0 = w / 2f - s - g / 2; val y0 = h / 2f - s - g / 2
        c.drawRoundRect(x0, y0, x0 + s, y0 + s, 18f, 18f, f)
        c.drawRoundRect(x0 + s + g, y0, x0 + 2 * s + g, y0 + s, 18f, 18f, p)
        c.drawRoundRect(x0, y0 + s + g, x0 + s, y0 + 2 * s + g, 18f, 18f, p)
        c.drawRoundRect(x0 + s + g, y0 + s + g, x0 + 2 * s + g, y0 + 2 * s + g, 18f, 18f, p)
        return b
    }
}

/** One widget: its kind, size ("s", "m", "l", "xl") and options. */
data class Widget(val id: String, val kind: String, val size: String, val opts: Map<String, String>) {
    fun o(k: String, def: String) = opts[k] ?: def
    fun on(k: String, def: Boolean) = (opts[k] ?: if (def) "1" else "0") == "1"
    fun with(k: String, v: String) = copy(opts = opts + (k to v))
    fun line(): String = listOf(id, kind, size, opts.entries.joinToString(";") { (k, v) -> k + "=" + java.net.URLEncoder.encode(v, "UTF-8") }).joinToString("\t")
    companion object {
        fun parse(line: String): Widget? {
            val p = line.split('\t'); if (p.size < 3 || p[1] !in Widgets.KINDS.map { it.key }) return null
            val o = p.getOrNull(3).orEmpty().split(';').filter { '=' in it }.associate { it.substringBefore('=') to runCatching { java.net.URLDecoder.decode(it.substringAfter('='), "UTF-8") }.getOrDefault("") }
            val k = Widgets.kind(p[1])
            return Widget(p[0], p[1], p[2].takeIf { it in k.sizes } ?: k.size, o)
        }
    }
}

object Widgets {
    class Kind(val key: String, val name: String, val what: String, val sizes: List<String>, val size: String, val mini: Boolean = true)
    class Sz(val key: String, val name: String, val w: Int, val h: Int)
    // (On a grid of half cells: a Tiny one is a quarter of a Small one, for a shortcut or an app, his ask.)
    val SIZES = listOf(Sz("t", "Tiny", 1, 1), Sz("s", "Small", 2, 2), Sz("m", "Wide", 4, 2), Sz("l", "Large", 4, 4), Sz("xl", "Big", 6, 4))
    val KINDS = listOf(
        Kind("clock", "Clock", "Digital or with hands, here or in another city, with the date", listOf("s", "m", "l"), "m"),
        Kind("analog", "Analog clock", "A clock with hands, here or in another city", listOf("t", "s", "m", "l"), "s"),
        Kind("camera", "Camera", "One of your cameras, live all the time · OK: the cameras on the whole screen", listOf("m", "l", "xl"), "m"),
        Kind("date", "Today", "The day and the date in big letters, with the week's number", listOf("t", "s", "m"), "s"),
        Kind("calendar", "Calendar", "This month, today marked, the week starting on your day", listOf("l", "xl"), "l"),
        Kind("weather", "Weather", "Now, today's high and low, how it feels, wind and humidity · the next five days from Wide up", listOf("s", "m", "l", "xl"), "m"),
        // (Not pinned on the home screen, his ask: the island already shows the song there.)
        Kind("music", "Now playing", "The song playing and its artwork · OK plays or pauses", listOf("m", "l"), "m", mini = false),
        Kind("system", "TV info", "Processor, memory, storage, Glassio, the network, the TV, how long it has been on", listOf("s", "m", "l", "xl"), "m"),
        // (Connections and upkeep, his ask: each shows its state; OK does what the menu's row does.)
        Kind("wifi", "Wi-Fi", "The network: its name, the address, the signal, a QR code for guests · OK: the code large, or the TV's network settings", listOf("t", "s", "m", "l"), "s", mini = false),
        Kind("bluetooth", "Bluetooth", "The devices connected, the remote left out (needs TV access) · OK: connect or disconnect them", listOf("t", "s", "m"), "s", mini = false),
        Kind("vpn", "VPN", "On or off and the country you are seen from · OK switches it", listOf("t", "s", "m"), "s", mini = false),
        Kind("clean", "Clean and speed up", "Free memory and storage · OK empties the apps' caches and closes what waits in the background", listOf("t", "s", "m"), "s", mini = false),
        Kind("apps", "Apps", "Apps of your choice, opened from here", listOf("t", "s", "m", "l", "xl"), "m", mini = false),
        Kind("shortcut", "Shortcut", "One job a tap away: the cameras, Hue lights off and on, the sleep timer, search, recent apps… (each its own widget)", listOf("t", "s", "m"), "s", mini = false),
        Kind("countdown", "Countdown", "The days left to a date of yours", listOf("t", "s", "m"), "s", mini = false),
        Kind("note", "Note", "A few words of your own · OK writes them", listOf("s", "m", "l"), "m"),
        // (#72) Prayer times on the TV itself, football matches with alerts, the words of the day.
        Kind("prayer", "Prayer times", "Today's prayer times where the weather's city is, the time to the next · an alert when it comes", listOf("t", "s", "m", "l"), "m"),
        Kind("matches", "Matches", "Football and other sports: your leagues' and teams' games, live scores, today, the next days · alerts for goals", listOf("s", "m", "l", "xl"), "m"),
        Kind("stocks", "Stocks", "Prices of your symbols, green or red · the big ones with the day's graph", listOf("t", "s", "m", "l", "xl"), "m"),
        Kind("daily", "Words of the day", "A verse of the Quran, a hadith or a quote, a new one each day · OK: the next one", listOf("m", "l", "xl"), "l", mini = false),
        // (EB's asks, #73.)
        Kind("news", "News", "Headlines in your language and country, or one topic, or a feed of your own · OK: the next ones", listOf("m", "l", "xl"), "l", mini = false),
        Kind("photos", "Photo frame", "Your own pictures one after another: My pictures (send them from your phone) or your favourite photos · OK: the next", listOf("s", "m", "l", "xl"), "m"),
        Kind("background", "Background", "What is behind the home screen and what comes next · OK shows the next one", listOf("m", "l"), "m", mini = false),
        Kind("snake", "Snake", "The classic game · OK plays, the arrows steer", listOf("s", "m", "l"), "s", mini = false),
        Kind("2048", "2048", "Slide the tiles together up to 2048 · OK plays", listOf("s", "m", "l"), "s", mini = false),
        Kind("tictactoe", "Tic-tac-toe", "Three in a row against Glassio · OK plays", listOf("s", "m", "l"), "s", mini = false),
        Kind("memory", "Memory", "Find the pairs in as few turns as you can · OK plays", listOf("s", "m", "l"), "s", mini = false),
        Kind("breakout", "Breakout", "Break the bricks with the ball · ◀ ▶ move the bat", listOf("s", "m", "l"), "s", mini = false),
        // (EB's asks, #73.)
        Kind("pong", "Ping pong", "A rally against Glassio · ◀ ▶ move your bat", listOf("s", "m", "l"), "s", mini = false),
        Kind("tetris", "Blocks", "Falling blocks: fill the rows · ◀ ▶ move, ▲ turns, ▼ drops, OK drops at once", listOf("s", "m", "l"), "s", mini = false),
    ) + if (com.glasslauncher.tv.data.Store.PLAY) emptyList() else listOf(
        // (EB's ask, #110; the GitHub build only, his choice: Play asks more of AI-made content.)
        Kind("ai", "Your own widget", "Describe it in a few words and Gemini designs it, with your own Gemini key · OK reads it again", listOf("s", "m", "l"), "m"),
    )
    val GAMES = setOf("snake", "2048", "tictactoe", "memory", "breakout", "pong", "tetris")
    /** Widgets whose OK has nothing of its own to do: they can open an app the person chooses (#115: a prayer app, a weather
     *  app), from the board, the row above the dock and the widgets over apps alike. */
    val OPENS = setOf("weather", "prayer", "clock", "analog", "date", "calendar", "stocks", "system")
    fun opensApp(w: Widget) = w.kind in OPENS && w.o("app", "").isNotBlank()
    val LEVELS = linkedMapOf("e" to "Easy", "n" to "Normal", "h" to "Hard", "x" to "Expert")
    /** A game's level (the older Speed setting read as one). */
    fun level(w: Widget): String = w.opts["level"] ?: when (w.o("speed", "m")) { "s" -> "e"; "f" -> "h"; else -> "n" }
    fun levelWhat(kind: String) = when (kind) {
        "snake" -> "How fast it goes"; "2048" -> "How often a 4 comes"; "tictactoe" -> "How well Glassio plays"
        "memory" -> "How many cards"; "pong" -> "How fast the ball and Glassio's bat are"; "tetris" -> "How fast the blocks fall"
        else -> "The ball's speed, the bat's size, the rows" }
    fun kind(k: String) = KINDS.first { it.key == k }
    val LOOKS = listOf("theme" to "With the theme", "solid" to "In the colour", "frost" to "Frosted", "dark" to "Dark", "light" to "Light", "clear" to "No plate")
    /** Other cities for a clock: a name and its time zone. */
    val CITIES = listOf("" to "Here", "Europe/London" to "London", "Europe/Paris" to "Paris", "Europe/Istanbul" to "Istanbul", "Asia/Baghdad" to "Baghdad",
        "Asia/Riyadh" to "Riyadh", "Asia/Dubai" to "Dubai", "Asia/Tehran" to "Tehran", "Asia/Kolkata" to "Delhi", "Asia/Shanghai" to "Beijing",
        "Asia/Tokyo" to "Tokyo", "Australia/Sydney" to "Sydney", "America/New_York" to "New York", "America/Chicago" to "Chicago",
        "America/Los_Angeles" to "Los Angeles", "America/Sao_Paulo" to "São Paulo")

    /** A first board until one is saved: clock, weather, calendar, now playing, shortcuts, today, Snake. */
    private val STARTER = listOf("w1\tclock\tm", "w2\tweather\tm", "w3\tcalendar\tl", "w4\tmusic\tm", "w5\tshortcut\ts\tact=sleep;label=Sleep%20timer", "w6\tdate\ts", "w7\tsnake\ts")

    fun list(st: Settings): List<Widget> { val l = st.widgets; return (if (st.widgetsSaved) l else STARTER).flatMap { line -> Widget.parse(line)?.let { listOf(it) } ?: fromOldShortcuts(line) } }
    /**
     * The first board's one card of several shortcuts ("actions"): each becomes its own shortcut widget (his ask). Its
     * jobs were "action|label" lines; never chosen: the four it showed.
     */
    private fun fromOldShortcuts(line: String): List<Widget> {
        val p = line.split('\t'); if (p.size < 3 || p[1] != "actions") return emptyList()
        val acts = p.getOrNull(3).orEmpty().split(';').firstOrNull { it.startsWith("acts=") }?.let { runCatching { java.net.URLDecoder.decode(it.removePrefix("acts="), "UTF-8") }.getOrNull() }
        val jobs = acts?.lines()?.filter { '|' in it }?.map { it.substringBefore('|') to it.substringAfter('|') }
            ?: listOf("cameras" to "Cameras", "sleep" to "Sleep timer", "search" to "Search", "recents" to "Recent apps")
        return jobs.mapIndexed { i, (a, n) -> Widget(p[0] + "s" + i, "shortcut", "s", mapOf("act" to a, "label" to n)) }
    }
    fun save(st: Settings, l: List<Widget>) { st.widgets = l.map { it.line() }; WidgetWatch.again() }
    /** The board's grid at the size chosen (*Widget size*): a cell, the gap, how many across and down (it never scrolls). */
    class Grid(val cell: Float, val gap: Float, val cols: Int, val rows: Int)
    fun grid(st: Settings, k: Float = st.widgetsScale): Grid {
        // (A half cell: two of them and the gap make a Small widget of 128 at the standard size.)
        val gap = (14f * k).coerceAtLeast(9f); val cell = (128f * k - gap) / 2f
        // (Room on a 960-wide screen: 840 across, 430 down under the head.)
        return Grid(cell, gap, ((840f + gap) / (cell + gap)).toInt().coerceIn(8, 18), ((430f + gap) / (cell + gap)).toInt().coerceIn(4, 10))
    }
    /** Adds one, or null when the board has no room left for it. */
    /**
     * Where a widget shows (his ask: the row above the dock and the home screen have their own, never put on the board):
     * on the board unless "board=0"; in the row with "row=1"; pinned on the home screen with "home=1".
     */
    fun onBoard(w: Widget) = w.o("board", "1") != "0"
    fun inRow(w: Widget) = w.o("row", "0") == "1"
    fun pinned(w: Widget) = w.o("home", "0") == "1"
    fun boardList(st: Settings) = list(st).filter { onBoard(it) }
    /** The row's widgets; the first time, the board's as they were (the row showed the board until now). */
    fun rowList(st: Settings): List<Widget> = list(st).filter { inRow(it) }.sortedBy { it.o("ro", "0").toIntOrNull() ?: 0 }
    /** Once (at start, never while drawing): the row gets the board's widgets, in the board's order. */
    fun initRow(st: Settings) {
        if (st.widgetsRowInit) return
        st.widgetsRowInit = true
        var n = 0
        save(st, list(st).map { if (onBoard(it)) it.with("row", "1").with("ro", "${n++}") else it })
    }
    /** [id] one place along the row ([by] -1 / +1): the row's own order, the board's untouched. */
    fun moveInRow(st: Settings, id: String, by: Int) {
        val r = rowList(st); val i = r.indexOfFirst { it.id == id }; val j = i + by
        if (i < 0 || j !in r.indices) return
        val order = r.map { it.id }.toMutableList(); order.add(j, order.removeAt(i))
        save(st, list(st).map { w -> order.indexOf(w.id).takeIf { it >= 0 }?.let { w.with("ro", "$it") } ?: w })
    }
    /** [id] off one place; gone for good when it is in none. */
    fun leave(st: Settings, id: String, place: String) {
        val w = list(st).firstOrNull { it.id == id } ?: return
        val n = when (place) { "board" -> w.with("board", "0"); "row" -> w.with("row", "0"); else -> w.with("home", "0") }
        if (!onBoard(n) && !inRow(n) && !pinned(n)) remove(st, id) else update(st, n)
    }
    fun add(st: Settings, kind: String, opts: Map<String, String> = emptyMap()): Widget? {
        val k = kind(kind)
        val id = "w" + System.currentTimeMillis().toString(36)
        // (Not for the board: added as it is, the board's room doesn't count; at the row's end when it is for the row.)
        if (opts["board"] == "0") return Widget(id, kind, k.size, opts + (if (opts["row"] == "1") mapOf("ro" to "${(rowList(st).maxOfOrNull { it.o("ro", "0").toIntOrNull() ?: 0 } ?: -1) + 1}") else emptyMap()))
            .also { save(st, list(st) + it) }
        // Its own size when there is room, else the largest smaller size it has that fits (down to Tiny, his ask).
        val area = { sz: String -> SIZES.first { it.key == sz }.let { it.w * it.h } }
        val tries = listOf(k.size) + k.sizes.filter { area(it) < area(k.size) }.sortedByDescending(area)
        for (sz in tries) {
            val w = Widget(id, kind, sz, opts)
            val old = list(st)
            val l = old + w
            if (fits(st, l, id, old)) { save(st, l); return w }
        }
        return null
    }
    /** The widgets of [l] that have no place on the board's rows (not drawn). */
    fun overflow(st: Settings, l0: List<Widget>): Set<String> {
        // (Only the board's widgets take room on it.)
        val l = l0.filter { onBoard(it) }
        val g = grid(st)
        val sizes = l.map { w -> SIZES.first { it.key == w.size }.let { it.w to it.h } }
        return place(sizes, g.cols).withIndex().filter { (i, p) -> p.second + sizes[i].second > g.rows }.map { l[it.index].id }.toSet()
    }
    /**
     * [l] is no worse than [before]: the widget [id] has a place and no more widgets are left off than before (one left
     * off after a bigger *Widget size* no longer blocks every addition and change).
     */
    fun fits(st: Settings, l: List<Widget>, id: String? = null, before: List<Widget>? = null): Boolean {
        val out = overflow(st, l)
        if (id != null && id in out) return false
        return out.size <= (before?.let { overflow(st, it).size } ?: 0)
    }
    fun update(st: Settings, w: Widget) = save(st, list(st).map { if (it.id == w.id) w else it })
    fun remove(st: Settings, id: String) = save(st, list(st).filter { it.id != id })
    /** [id] moved to place [to] in the board's order (the board lays them out in that order). */
    fun moveTo(st: Settings, id: String, to: Int): Boolean {
        val before = list(st); val l = before.toMutableList(); val i = l.indexOfFirst { it.id == id }
        if (i < 0 || to !in l.indices || to == i) return false
        l.add(to, l.removeAt(i))
        // (Never off the board, and no other widget pushed off it: a big one moved ahead of the others could do both.)
        if (!fits(st, l, id, before)) return false
        save(st, l); return true
    }
    fun move(st: Settings, id: String, by: Int) {
        val l = list(st).toMutableList(); val i = l.indexOfFirst { it.id == id }; val j = i + by
        if (i < 0 || j !in l.indices) return
        l.add(j, l.removeAt(i)); save(st, l)
    }

    /** Places on a grid [cols] wide, first free spot for each in order: (column, row) per widget. */
    fun place(sizes: List<Pair<Int, Int>>, cols: Int): List<Pair<Int, Int>> {
        val used = HashSet<Pair<Int, Int>>()
        return sizes.map { (w, h) ->
            val ww = w.coerceAtMost(cols)
            var r = 0
            var spot: Pair<Int, Int>? = null
            while (spot == null) {
                val c = (0..cols - ww).firstOrNull { c -> (0 until ww).all { dx -> (0 until h).all { dy -> (c + dx to r + dy) !in used } } }
                if (c != null) { for (dx in 0 until ww) for (dy in 0 until h) used += (c + dx to r + dy); spot = c to r } else r++
            }
            spot
        }
    }

    /** The widget's own colour: the one chosen, else the look's colour, else Apple's soft blue. */
    fun accent(st: Settings, w: Widget): Color {
        val c = TileColors.solid(w.o("color", "")) ?: boardAccent(st)
        // (Fitted to the plate it stands on, his ask: deeper on a light plate, the plate's own writing on a plate of that colour.)
        val look = w.o("look", st.widgetsLook).let { if (it == "theme") when (st.menuStyle) { "bow" -> "light"; "amoled" -> "dark"; else -> "frost" } else it }
        return when (look) {
            "light" -> androidx.compose.ui.graphics.lerp(c, Color.Black, 0.35f)
            "solid" -> if (lum(c) > 0.6f) Color(0xFF111114).copy(alpha = 0.75f) else Color.White.copy(alpha = 0.85f)
            else -> c
        }
    }
    /** The board's colour: the one chosen for it, else the look's colour, else Apple's soft blue. */
    fun boardAccent(st: Settings): Color = TileColors.solid(st.widgetsColor) ?: TileColors.solid(st.skinColor) ?: Color(0xFF64A8FF)

    /** The plate and the writing of a card, by its look. "theme" follows the menus' look and the look's colour. */
    fun plate(st: Settings, look: String, accent: Color, strength: Float): Pair<Color, Color> {
        val tint = TileColors.solid(st.skinColor)
        val dark = Color(0xFF111114)
        return when (if (look == "theme") when (st.menuStyle) { "amoled" -> "dark"; "bow" -> "light"; else -> "frost" } else look) {
            "solid" -> accent.copy(alpha = strength) to (if (lum(accent) > 0.6f) dark else Color.White)
            "dark" -> Color.Black.copy(alpha = 0.3f + 0.55f * strength) to Color.White
            "light" -> Color(0xFFF5F5F7).copy(alpha = 0.55f + 0.4f * strength) to dark
            "clear" -> Color.Transparent to Color.White
            // (See-through with dark writing: on a light glass behind it (Black on white, a light colour).)
            "clearDark" -> Color.Transparent to dark
            // (A dark veil on the frost: white writing reads on a bright picture too.)
            else -> (tint?.let { androidx.compose.ui.graphics.lerp(it, Color.Black, 0.45f).copy(alpha = 0.18f + 0.22f * strength) } ?: Color.Black.copy(alpha = 0.12f + 0.16f * strength)) to Color.White
        }
    }
    fun lum(c: Color) = 0.2126f * c.red + 0.7152f * c.green + 0.0722f * c.blue
}


/** Where a card is in the window (its frost is read there). */
private fun Modifier.onGloballyPositionedCompat(set: (Offset) -> Unit) = this.onGloballyPositioned { set(it.positionInWindow()) }

/** Drawn small on the home screen: nothing moves by itself there (no endless frames at rest). */
/** A copy on the home screen (pinned): its data is read once, not kept fresh (motion is [LocalWidgetStill]). */
internal val LocalWidgetHome = androidx.compose.runtime.compositionLocalOf { false }
internal val LocalWidgetStill = androidx.compose.runtime.compositionLocalOf { false }
/** For the parts inside a card on the board's top row: ▲ goes to the head icon above (null elsewhere). */
private val LocalHeadUp = androidx.compose.runtime.compositionLocalOf<HeadNav?> { null }
/** ▲ from this part to the head's icon right above it, when it is on the top row (see [LocalHeadUp]). */
@Composable
private fun Modifier.upToHead(on: Boolean = true): Modifier {
    val nav = LocalHeadUp.current
    val mid = remember { floatArrayOf(0f) }
    return this.onGloballyPositioned { mid[0] = it.positionInWindow().x + it.size.width / 2f }
        .focusProperties { if (on) nav?.nearest(mid[0])?.let { up = it } }
}
/**
 * The board's one clock for everything that moves by itself (the sky, the games playing in small): 15 steps a second,
 * the same step for all, read only while drawing. Each had its own clock (the sky 20 a second, each game 10, all out
 * of step), and the board drew 31-49 frames a second at rest (measured on the Streamer).
 */
internal val LocalBoardClock = androidx.compose.runtime.compositionLocalOf<androidx.compose.runtime.State<Float>?> { null }
private val NO_TIME: androidx.compose.runtime.State<Float> = androidx.compose.runtime.mutableFloatStateOf(0f)
/** The board's time in seconds (standing still on the home screen, under a game, or outside the board). */
@Composable
private fun boardTime(still: Boolean): androidx.compose.runtime.State<Float> = if (still) NO_TIME else LocalBoardClock.current ?: NO_TIME
/** Its card is selected (a camera's sound comes on then). */
internal val LocalWidgetFocused = androidx.compose.runtime.compositionLocalOf { false }
/** How much its card has grown (selected: 1.045), for writing that moves by whole pixels of the screen ([WidgetName]). */
private val LocalWidgetZoom = androidx.compose.runtime.compositionLocalOf<androidx.compose.runtime.State<Float>?> { null }
/** The look's ink for a widget's writing, given by its card. */
private val LocalWidgetInk = androidx.compose.runtime.compositionLocalOf { Color.White }

/**
 * The widgets' board: the wallpaper blurred behind it (MainActivity), the widgets on their grid, the ＋ card at the
 * end. OK does a widget's own thing (plays a game, plays or pauses the song, writes a note, the next background, an
 * app, a shortcut); hold OK: its options. Back closes (not as the home screen).
 */
@OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
@Composable
internal fun WidgetBoard(app: GlassApp, s: Float, onClose: () -> Unit) {
    val st = app.settings
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val list = Widgets.boardList(st)
    var dialog by remember { mutableStateOf<DialogState?>(null) }
    DialogHost(dialog) { dialog = null }
    val reqs = remember { HashMap<String, FocusRequester>() }
    var focused by remember { mutableStateOf<String?>(null) }
    val game = WidgetsUi.game.value
    val homeMode = st.widgetsHomeMode
    androidx.activity.compose.BackHandler(enabled = game == null && dialog == null && !homeMode) { onClose() }
    // (As the home screen Back does nothing here: Glassio is the home.)
    androidx.activity.compose.BackHandler(enabled = game == null && dialog == null && homeMode) { }
    // (Widget home shows the board without opening it: the wallpaper is read here then.)
    // (Made again when its own picture, or blurring it, changes.)
    val bdKey = WidgetsUi.backdropKey(st)
    LaunchedEffect(bdKey) { if (WidgetsUi.backdrop.value == null || WidgetsUi.loadedFrom != bdKey) WidgetsUi.loadBackdrop(app) }
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    // Where the selection enters the cards: the one last selected while it is still on the board, else the first card
    // (an Apps card by its first app, Now playing by its middle button: their plain ids are never on screen).
    fun entryOf(w: Widget) = when (w.kind) { "apps" -> w.id + ":0"; "music" -> w.id + ":1"; else -> w.id }
    // (Only the widgets drawn: one left off the board has no requester on screen.)
    val off = Widgets.overflow(st, list)
    val ids = list.map { it.id }.toSet() - off
    // (Written after the composition, never during it.)
    val after = WidgetsUi.after.value
    androidx.compose.runtime.SideEffect { after?.let { a -> if (a in ids) { focused = list.firstOrNull { it.id == a }?.let { entryOf(it) }; WidgetsUi.after.value = null } } }
    val entry = focused?.takeIf { it.substringBefore(':') in ids } ?: list.firstOrNull { it.id in ids }?.let { entryOf(it) } ?: "head:add"
    // Down from the head goes to [entry]. Kept in one holder that never changes, so the chip's arguments never change:
    // a head chip composed again by the board with a new argument, right after recomposing itself on a focus change,
    // read another composable's remembered value and Glassio closed (ClassCastException, seen on the Streamer).
    // The selection never stays outside the board while it is up (the home screen is under it, unseen): with no
    // menu, window or game open, it is brought back after a moment.
    var inBoard by remember { mutableStateOf(false) }
    LaunchedEffect(inBoard, WidgetsUi.menuOpen.value, dialog == null, game == null) {
        if (!inBoard && !WidgetsUi.menuOpen.value && dialog == null && game == null) { delay(400); WidgetsUi.refocus.intValue++ }
    }
    // Where each widget stands now (for the arrows while one is moved): set below at every layout.
    val placed = remember { arrayOfNulls<Pair<List<String>, List<Pair<Int, Int>>>>(1) }
    // (The selection is on the cards, not the head: OK there picks a widget up only then.)
    val onCards = remember { booleanArrayOf(false) }
    // [0]: the release of the OK that picked a widget up is still to come (it must not put it down again);
    // [1]: an OK / Back went down while one was moving (its release puts it down).
    val okFlags = remember { booleanArrayOf(false, false) }
    fun arrangeKey(e: androidx.compose.ui.input.key.KeyEvent): Boolean {
        val down = e.type == KeyEventType.KeyDown
        val isOk = e.key == Key.DirectionCenter || e.key == Key.Enter || e.key == Key.NumPadEnter
        val mv = WidgetsUi.moving.value
        if (mv == null) {
            if (!WidgetsUi.arranging.value) return false
            if (e.key == Key.Back) { if (!down) { WidgetsUi.arranging.value = false; toast(ctx, "Arranging ended") }; return true }
            // (OK picks up the selected widget as it goes down: its own OK never runs while arranging. Its release is let
            // go below, then the next OK's release puts it down: picked up and put down on the same edge, one OK did both.)
            if (isOk && onCards[0]) {
                if (down) focused?.substringBefore(':')?.takeIf { id -> id in ids }?.let { WidgetsUi.moving.value = it; okFlags[0] = true; okFlags[1] = false }
                return true
            }
            return false
        }
        if (isOk || e.key == Key.Back) {
            if (down) { if (e.nativeKeyEvent.repeatCount == 0 && !okFlags[0]) okFlags[1] = true }
            else if (okFlags[0] && isOk) okFlags[0] = false
            else if (okFlags[1]) { okFlags[1] = false; WidgetsUi.moving.value = null }
            return true
        }
        if (!down) return e.key == Key.DirectionLeft || e.key == Key.DirectionRight || e.key == Key.DirectionUp || e.key == Key.DirectionDown
        val (order, at) = placed[0] ?: return true
        val i = order.indexOf(mv); if (i < 0) return true
        val (c, r) = at[i]
        // (Only the places of widgets on the board: one left off it isn't a place to go.)
        val drawn = order.indices.filter { order[it] in ids }
        val to = when (e.key) {
            Key.DirectionLeft -> drawn.lastOrNull { it < i } ?: -1
            Key.DirectionRight -> drawn.firstOrNull { it > i } ?: -1
            // (Up and down: to the place of the nearest widget in the row above or below.)
            Key.DirectionUp -> drawn.filter { at[it].second < r }.maxByOrNull { at[it].second * 1000 - kotlin.math.abs(at[it].first - c) } ?: -1
            Key.DirectionDown -> drawn.filter { at[it].second > r }.minByOrNull { at[it].second * 1000 + kotlin.math.abs(at[it].first - c) } ?: -1
            else -> return false
        }
        // (Places counted on the board; the whole list holds the row's and the pinned ones too.)
        if (to >= 0 && !Widgets.moveTo(st, mv, Widgets.list(st).indexOfFirst { it.id == order[to] })) toast(ctx, "No room for it there")
        return true
    }
    val focusMgr = androidx.compose.ui.platform.LocalFocusManager.current
    val downTo = remember { arrayOfNulls<FocusRequester>(1) }
    // (A room being adjusted that is no longer on the board (removed, a sync, another profile): its keys are let go,
    // and the adjusting never outlives the board.)
    val hueOnBoard = list.filter { it.id in ids && it.kind == "shortcut" }.map { it.o("act", "") }
    androidx.compose.runtime.SideEffect { HueLight.editing.value?.let { g -> if ("hue:$g" !in hueOnBoard) HueLight.editing.value = null } }
    androidx.compose.runtime.SideEffect { HaCard.editing.value?.let { g -> if ("ha:$g" !in hueOnBoard && g !in hueOnBoard) HaCard.editing.value = null } }
    DisposableEffect(Unit) { onDispose { HueLight.editing.value = null; HaCard.editing.value = null } }
    // Where the head's icons are across the screen: ▲ from a top-row card goes to the icon above it.
    val nav = remember { HeadNav() }
    // The head's buttons in the board's own look and colour (his ask).
    val headLook = Widgets.plate(st, st.widgetsLook, Widgets.boardAccent(st), 0.7f)
    downTo[0] = if (list.isEmpty()) null else reqs.requester(entry)
    LaunchedEffect(WidgetsUi.refocus.intValue) { repeat(10) {
        delay(40)
        // (The last part selected may be gone (a song's ⏮ when it ended): then the card's own entry.)
        val tries = listOfNotNull(entry, list.firstOrNull { it.id == entry.substringBefore(':') }?.let { entryOf(it) }, "head:add")
        if (tries.any { k -> runCatching { reqs.requester(k).requestFocus() }.getOrDefault(false) }) return@LaunchedEffect
    } }
    fun added(w: Widget?, name: String) { if (w == null) toast(ctx, "The board is full: remove a widget or make one smaller first") else { focused = w.id; toast(ctx, I18n.tr(name) + " · " + I18n.tr("added")) } }
    // Your own widget's window (the head's ✨ and the store): its words, then Gemini makes it on the board.
    fun aiStudio() { if (!com.glasslauncher.tv.data.Store.PLAY) dialog = AiMaking.studio(app, { dialog = it }) { t ->
        dialog = null
        val w = Widgets.add(st, "ai", mapOf("ask" to t)); added(w, "Your own widget"); w?.let { AiMaking.make(app, it.id, t) }
    } }
    fun store() {
        val ha = haStoreRow(app, { dialog = it }) { a, name -> added(Widgets.add(st, "shortcut", mapOf("act" to a, "label" to name)), name) }
        dialog = PickDialog("Widget store", "Every widget Glassio has: OK adds it to the board",
            Widgets.KINDS.flatMap { k -> listOfNotNull(PickRow(k.name, k.what, { if (k.key == "shortcut") "›" else "＋" }) {
                // A shortcut: which job (each is its own widget).
                if (k.key == "shortcut") {
                    shortcutPicker(app, { dialog = it }) { a, name -> added(Widgets.add(st, "shortcut", mapOf("act" to a, "label" to name)), name) }.let { dialog = it }
                // Your own widget: its words first (and the Gemini key), then Gemini designs it on the board.
                } else if (k.key == "ai") aiStudio()
                else added(Widgets.add(st, k.key), k.name)
            }, ha?.takeIf { k.key == "shortcut" }) }, st.menuStyle)
    }
    fun options(w: Widget) { dialog = widgetOptions(app, w, { dialog = it }) }
    // The board's own picture from the phone (a QR code), blurred or not, or the wallpaper again (his ask).
    fun pictureFromPhone() {
        scope.launch(kotlinx.coroutines.Dispatchers.IO) {
            val base = com.glasslauncher.tv.net.PhoneHost.start(app) ?: run { kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) { toast(ctx, "The TV is not on a network") }; return@launch }
            val code = kotlinx.coroutines.flow.MutableStateFlow<String?>("")
            val rev = WidgetsUi.picRev.intValue
            val qr = QrCodeDialog("Widgets picture", base.replace("/?t=", "/widgets?t="), code, "Scan with your phone and choose a picture. This closes by itself when it arrives.")
            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) { dialog = qr }
            try {
                var n = 0
                while (dialog === qr && n++ < 600 && WidgetsUi.picRev.intValue == rev) delay(1000)
                kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) { if (dialog === qr) dialog = null; if (WidgetsUi.picRev.intValue != rev) toast(ctx, "Picture set") }
            } finally {
                // (Also when the board goes while the code is up: the phone page doesn't stay on.)
                code.value = null
                com.glasslauncher.tv.net.PhoneHost.leave(app)
            }
        }
    }
    fun pictureMenu() {
        dialog = PickDialog("Widgets picture", "Behind your widgets: the wallpaper, or a picture of your own", buildList {
            add(PickRow("From your phone (QR code)", "The picture stays behind the widgets", { "›" }) { pictureFromPhone() })
            add(PickRow("Ready pictures", "Soft colours made for the widgets", { "›" }) {
                dialog = PickDialog("Ready pictures", "", WidgetsUi.READY.map { (k, name, cols) ->
                    PickRow(name, "", { "" }, Color(cols[3].toInt())) { WidgetsUi.useReady(app, k); dialog = null } }, st.menuStyle)
            })
            if (WidgetsUi.bgFile(ctx).isFile) add(PickRow("Your picture", "", { if (st.widgetsBg) "On" else "Off" }) { st.widgetsBg = !st.widgetsBg })
            add(PickRow("Blur", "The picture softened behind the widgets", { if (st.widgetsBgBlur) "On" else "Off" }) { st.widgetsBgBlur = !st.widgetsBgBlur })
            if (WidgetsUi.bgFile(ctx).isFile) add(PickRow("Remove your picture", "The wallpaper again", { "" }) {
                WidgetsUi.bgFile(ctx).delete(); st.widgetsBg = false; WidgetsUi.picRev.intValue++; dialog = null })
        }, st.menuStyle)
    }
    // Every widget's look and colour at once from the head (his ask): it changes them all, a look or colour given to
    // one widget alone included (that can be given again in its own options after).
    fun colourMenu() {
        dialog = PickDialog("Widgets' colour", "Every widget takes it", (listOf("" to "The look's colour") + TileColors.NAMES.entries.map { it.key to it.value }).map { (k, name) ->
            PickRow(name, "", { if (st.widgetsColor == k) "✓" else "" }, if (k.isEmpty()) (TileColors.solid(st.skinColor) ?: Color(0xFF64A8FF)) else TileColors.solid(k)) {
                st.widgetsColor = k
                Widgets.save(st, Widgets.list(st).map { it.copy(opts = it.opts - "color") })
            } }, st.menuStyle)
    }
    // The head's own menu (hold OK on an icon).
    fun headMenu(key: String) {
        dialog = PickDialog("Top bar", "", listOf(
            PickRow("Show the bar only with ▲", "Hidden while you are on the widgets; ▲ from the top row shows it", { if (st.widgetsHeadAuto) "On" else "Off" }) { st.widgetsHeadAuto = !st.widgetsHeadAuto }), st.menuStyle)
    }
    fun lookMenu() {
        dialog = PickDialog("Widgets' look", "Every widget takes it", Widgets.LOOKS.map { (k, name) ->
            PickRow(name, "", { if (st.widgetsLook == k) "✓" else "" }) {
                st.widgetsLook = k
                Widgets.save(st, Widgets.list(st).map { it.copy(opts = it.opts - "look") })
            } } + PickRow("Colour", "The headings, bars and coloured plates", { TileColors.NAMES[st.widgetsColor] ?: "The look's" }, Widgets.boardAccent(st)) { colourMenu() }, st.menuStyle)
    }
    // (The selection stays on the board: the dock and the home screen are under it.)
    // The still of the screen behind it, lightly blurred (when there is one; else the home screen blurred live).
    WidgetsUi.backdrop.value?.let { (light, _) -> androidx.compose.foundation.Image(light, null, Modifier.fillMaxSize(), contentScale = ContentScale.FillBounds) }
    // (Open the menu or the Library from the board: as the home screen it steps aside while they are up.)
    Box(Modifier.fillMaxSize().then(if (WidgetsUi.backdrop.value == null) Modifier.background(Brush.verticalGradient(listOf(Color.Black.copy(alpha = st.widgetsDim * 0.55f), Color.Black.copy(alpha = st.widgetsDim * 0.8f)))) else Modifier)
        // (Only the arrows can't leave the board; a menu or search opened from it takes the selection: a full Cancel
        // here kept the side menu from ever being selected, his report.)
        .focusProperties { exit = { d -> if (d == androidx.compose.ui.focus.FocusDirection.Left || d == androidx.compose.ui.focus.FocusDirection.Right
            || d == androidx.compose.ui.focus.FocusDirection.Up || d == androidx.compose.ui.focus.FocusDirection.Down) FocusRequester.Cancel else FocusRequester.Default } }.focusGroup()
        .onPreviewKeyEvent { e -> HueLight.key(app, e) || HaCard.key(app, e) || arrangeKey(e) }
        .onFocusChanged { inBoard = it.hasFocus }) {
        Column(Modifier.fillMaxSize().padding(top = (24 * s).dp)) {
            // The head: the day like Apple's home view, how to use it, the store and Settings.
            val now by produceState(System.currentTimeMillis()) { while (true) { value = System.currentTimeMillis(); delay(10_000) } }
            // (With *Show the bar only with ▲*: hidden until the selection reaches it, hidden again when it goes down.)
            var headIn by remember { mutableStateOf(false) }
            val headA by androidx.compose.animation.core.animateFloatAsState(if (!st.widgetsHeadAuto || headIn) 1f else 0f, androidx.compose.animation.core.tween(220), label = "head")
            Row(Modifier.fillMaxWidth().padding(horizontal = (66 * s).dp).graphicsLayer { alpha = headA }.onFocusChanged { headIn = it.hasFocus }, verticalAlignment = Alignment.Bottom) {
                // (No date here, his ask: the clock and the date widgets have it.)
                Column(Modifier.weight(1f)) {
                    Text("Widgets", color = Color.White, fontSize = (24 * s).sp, fontWeight = FontWeight.Bold, style = TextStyle(shadow = InkShadow))
                    // (While arranging: what the keys do; else the selected icon's name. Its line is always there, empty or
                    // not: coming and going it moved every widget down and up, his video.)
                    Text(if (WidgetsUi.moving.value != null) "◀ ▶ ▲ ▼ move it · OK puts it down" else if (WidgetsUi.arranging.value) "OK picks a widget up · Back ends" else WidgetsUi.headName.value.ifBlank { " " },
                        color = Color.White.copy(alpha = 0.8f), fontSize = (10 * s).sp, maxLines = 1, style = TextStyle(shadow = InkShadow))
                }
                // Icons in the board's look (his ask), each remembered by its place so ▲ from a card lands on the one above it.
                val hl = headLook
                // (Hold OK on an icon: whether the bar shows only once ▲ reaches it, his ask; on by default.)
                HeadIcon("library", reqs.requester("head:lib"), s, hl, nav, down = downTo, onLong = { headMenu("library") }, name = "Library") { if (!homeMode) onClose(); app.requestSettings.intValue = 101; app.requestSettingsRev.intValue++ }
                HeadIcon("menu", reqs.requester("head:menu"), s, hl, nav, down = downTo, onLong = { headMenu("menu") }, name = "Menu") { app.requestSettings.intValue = 100; app.requestSettingsRev.intValue++ }
                // Pinned as the home screen: a clear way back to the usual one first (#73: new people found no way out).
                androidx.compose.runtime.SideEffect { WidgetsUi.pinShown.value = homeMode }
                HeadIcon("home", reqs.requester("head:leave"), s, hl, nav, down = downTo, name = "Back to the home screen (unpins the board)", hidden = !homeMode) {
                    st.widgetsHomeMode = false; onClose(); toast(ctx, "The board is no longer your home screen")
                }
                HeadIcon("pin", reqs.requester("head:home"), s, hl, nav, down = downTo, onLong = { headMenu("home") },
                    name = if (homeMode) "Pinned as the home screen · OK unpins" else "Pin as the home screen") {
                    st.widgetsHomeMode = !homeMode
                    toast(ctx, if (!homeMode) "Widget home on: the board is your home screen" else "Widget home off: Back leaves the board")
                }
                HeadIcon("search", reqs.requester("head:search"), s, hl, nav, down = downTo, onLong = { headMenu("search") }, name = "Search") { com.glasslauncher.tv.data.RemoteMap.run(app, com.glasslauncher.tv.data.RemoteMap.Map(0, "search", "Search")) }
                HeadIcon("picture", reqs.requester("head:pic"), s, hl, nav, down = downTo, onLong = { headMenu("picture") }, name = "Picture behind the board") { pictureMenu() }
                HeadIcon("look", reqs.requester("head:look"), s, hl, nav, down = downTo, onLong = { headMenu("look") }, name = "Look of the widgets") { lookMenu() }
                // Arrange: OK picks a widget up, the arrows move it, OK puts it down (his ask: like the dock).
                HeadIcon("arrange", reqs.requester("head:arrange"), s, hl, nav, down = downTo, onLong = { headMenu("arrange") }, name = "Arrange") {
                    WidgetsUi.moving.value = null; WidgetsUi.arranging.value = !WidgetsUi.arranging.value
                    toast(ctx, if (WidgetsUi.arranging.value) "Arrange: OK picks a widget up, the arrows move it, OK puts it down · Back ends" else "Arranging ended")
                }
                // (GitHub build: Your own widget with Gemini, as in his mockup; hidden in the Play build, always composed.)
                HeadIcon("ai", reqs.requester("head:ai"), s, hl, nav, down = downTo, onLong = { headMenu("ai") }, name = if (com.glasslauncher.tv.data.Store.PLAY) "" else "Your own widget · AI",
                    hidden = com.glasslauncher.tv.data.Store.PLAY) { aiStudio() }
                HeadIcon("add", reqs.requester("head:add"), s, hl, nav, down = downTo, onLong = { headMenu("add") }, name = "Widget store") { store() }
                HeadIcon("settings", reqs.requester("head:set"), s, hl, nav, down = downTo, onLong = { headMenu("settings") }, name = "Settings") { app.requestSettings.intValue = CATEGORY_ORDER.indexOf("Look, menu & widgets").coerceAtLeast(0); app.requestSettingsRev.intValue++ }
                // The profile in use beside Settings (his ask), its picture; OK: who is watching.
                // (Its own composable: drawn inline here, its focus change broke the board's composition and Glassio closed.)
                HeadFace(app, reqs.requester("head:who"), s)
            }
            // (The widgets lower under the head, his asks.)
            Spacer(Modifier.height((38 * s).dp))
            // (Never scrolls: a fixed board of three rows; what doesn't fit isn't on it, and the store says when it's full.)
            val g = Widgets.grid(st)
            val CELL = g.cell; val GAP = g.gap
            // (Writing and pictures inside a card follow the cards' size.)
            val ks = s * st.widgetsScale
            val sizes = list.map { w -> Widgets.SIZES.first { it.key == w.size }.let { it.w to it.h } }
            val at = Widgets.place(sizes, g.cols)
            placed[0] = list.map { it.id } to at
            val width = g.cols * CELL + (g.cols - 1) * GAP
            Box(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.TopCenter) {
                // (Room above: the selected card grows a little and was cut at the top, his photo.)
                // (Only ▲ leaves the cards for the head: ◀ ▶ ▼ at an edge stay put, his ask.)
                // (While a game is open the cards are neither drawn nor moving: the game alone gets the TV's GPU.)
                Box(Modifier.padding(top = (12 * s).dp).width((width * s).dp).height(((g.rows * CELL + (g.rows - 1) * GAP + 12) * s).dp)
                    .graphicsLayer { alpha = if (WidgetsUi.game.value != null) 0f else 1f }
                    .onFocusChanged { onCards[0] = it.hasFocus }
                    .focusProperties { exit = { d -> if (d == androidx.compose.ui.focus.FocusDirection.Left || d == androidx.compose.ui.focus.FocusDirection.Right
                        || d == androidx.compose.ui.focus.FocusDirection.Down) FocusRequester.Cancel else FocusRequester.Default } }.focusGroup()
                    // ▶ at the board's right edge goes back to the home screen, as a page swiped away (#73; *▶ at the edge
                    // leaves the board*, on by default; not while pinned as the home screen, not while arranging).
                    // (Opened with ▶ from the dock's end it is a page to the right: ◀ at its left edge goes back too.)
                    .onKeyEvent { e -> val back = e.key == Key.DirectionLeft && WidgetsUi.side == "right"
                        if ((e.key == Key.DirectionRight || back) && e.type == KeyEventType.KeyDown && e.nativeKeyEvent.repeatCount == 0 && st.widgetsEdgeExit && !homeMode
                        && WidgetsUi.moving.value == null && !WidgetsUi.arranging.value && HueLight.editing.value == null && HaCard.editing.value == null) {
                            // (Only where the arrow can't go on: tried first; at the edge the move is refused (Cancel above).)
                            if (!focusMgr.moveFocus(if (back) androidx.compose.ui.focus.FocusDirection.Left else androidx.compose.ui.focus.FocusDirection.Right)) onClose(); true } else false }) {
                  // (The clock stops while a game is open; nothing reads it then.)
                  val clock = produceState(0f, game == null) { if (game != null) return@produceState; val t0 = System.nanoTime(); while (true) { value = (System.nanoTime() - t0) / 1e9f; delay(66) } }
                  androidx.compose.runtime.CompositionLocalProvider(LocalWidgetStill provides (game != null), LocalBoardClock provides clock) {
                    // (What doesn't fit under the last row isn't drawn: left out before the loop, never with an early exit.)
                    val shown = list.indices.filter { at[it].second + sizes[it].second <= g.rows }
                    for (i in shown) {
                        val w = list[i]
                        val (c, r) = at[i]; val (cw, ch) = sizes[i]
                        androidx.compose.runtime.key(w.id) {
                            val place = Modifier.offset(((c * (CELL + GAP)) * s).dp, ((r * (CELL + GAP)) * s).dp)
                                .size(((cw * CELL + (cw - 1) * GAP) * s).dp, ((ch * CELL + (ch - 1) * GAP) * s).dp)
                            when (w.kind) {
                                "apps" -> WidgetCell(st, ks, w, null, place, onFocus = {}, onClick = {}, onLong = {}) {
                                    androidx.compose.runtime.CompositionLocalProvider(LocalHeadUp provides (if (r == 0) nav else null)) {
                                        AppsBody(app, w, ks, reqs, onOptions = { options(w) }, onFocus = { focused = it }, close = { if (!homeMode) onClose() }) } }
                                "music" -> WidgetCell(st, ks, w, null, place, onFocus = {}, onClick = {}, onLong = {}) {
                                    androidx.compose.runtime.CompositionLocalProvider(LocalHeadUp provides (if (r == 0) nav else null)) {
                                        MusicBody(app, w, ks, reqs, onOptions = { options(w) }, onFocus = { focused = it }) } }
                                "camera" -> WidgetCell(st, ks, w, reqs.requester(w.id), place, nav = if (r == 0) nav else null, onFocus = { focused = w.id },
                                    onClick = { if (!homeMode) onClose(); com.glasslauncher.tv.MultiHost.toggle(bottom = false, full = true) }, onLong = { options(w) }) { CameraBody(app, w, ks, liveOnlySelected = st.lean) }
                                else -> WidgetCell(st, ks, w, reqs.requester(w.id), place, nav = if (r == 0) nav else null,
                                    onFocus = { focused = w.id },
                                    onClick = { widgetOk(app, w, onEdit = { dialog = it }, close = { if (!homeMode) onClose() }) },
                                    onLong = { options(w) }) { WidgetBody(app, w, ks) }
                            }
                        }
                    }
                  }
                }
            }
        }
        // (Among every widget: a game started from the row above the dock isn't on the board, it didn't start, his report.)
        val playing = Widgets.list(st).firstOrNull { it.id == game }
        if (playing != null) WidgetGame(app, playing, s) { WidgetsUi.game.value = null; runCatching { reqs.requester(playing.id).requestFocus() } }
        else if (game != null) androidx.compose.runtime.SideEffect { WidgetsUi.game.value = null }
    }
}

/** The profile in use as a round picture in the head; OK: who is watching. Nothing when no profile is known. */
/** The board, only while Glassio is in front: under another app its camera, sky and TV numbers stop (Widget home kept them going). */
@Composable
internal fun WidgetBoardHost(app: GlassApp, s: Float) {
    // (In the activity's own composition, not inside the home screen's (a BoxWithConstraints): composed in there, a
    // head chip's recomposition read another composition's slots and Glassio closed, ClassCastException in remember.)
    // (Drawn while Glassio is visible at all, not only resumed: a TV side panel or a see-through settings page in
    // front of it left a black screen, the home screen being see-through for the board.)
    val life = androidx.lifecycle.compose.LocalLifecycleOwner.current.lifecycle
    val shown by life.currentStateFlow.collectAsState()
    if (shown.isAtLeast(androidx.lifecycle.Lifecycle.State.STARTED) && WidgetsUi.showing(app.settings)) WidgetBoard(app, s) { WidgetsUi.closed() }
}

@Composable
private fun HeadFace(app: GlassApp, req: FocusRequester, s: Float) {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val who = remember { com.glasslauncher.tv.data.Profiles.let { P -> P.known(ctx).firstOrNull { it.id == P.active(ctx) } } }
    var lit by remember { mutableStateOf(false) }
    if (who != null) Row {
        Spacer(Modifier.width((10 * s).dp))
        Box(Modifier.size((27 * s).dp).clip(RoundedCornerShape(50)).border((2 * s).dp, if (lit) Color.White else Color.Transparent, RoundedCornerShape(50))
            .focusRequester(req).onFocusChanged { lit = it.isFocused }.tvPress(onClick = { ProfilesUi.show(app) })) {
            Face(app, who, Modifier.fillMaxSize(), letter = (14 * s).sp)
        }
    }
}

/** Where the head's icons stand across the window (their middles), to send ▲ to the one above a card. */
internal class HeadNav {
    private val at = java.util.concurrent.ConcurrentHashMap<FocusRequester, Float>()
    fun put(r: FocusRequester, x: Float) { at[r] = x }
    fun nearest(x: Float): FocusRequester? = at.minByOrNull { kotlin.math.abs(it.value - x) }?.key
    fun remove(r: FocusRequester) { at.remove(r) }
}

/** One of the head's round icons, in the board's look (plate and ink); its arguments never change (see the crash). */
@Composable
private fun HeadIcon(kind: String, req: FocusRequester, s: Float, look: Pair<Color, Color>, nav: HeadNav, down: Array<FocusRequester?>? = null, onLong: () -> Unit = {}, name: String = "", hidden: Boolean = false, onClick: () -> Unit) {
    var lit by remember { mutableStateOf(false) }
    // (The name read when selected, from its latest value: never a changed argument the state hangs on.)
    val nameNow by androidx.compose.runtime.rememberUpdatedState(name)
    val click by androidx.compose.runtime.rememberUpdatedState(onClick)
    val long by androidx.compose.runtime.rememberUpdatedState(onLong)
    // [0] a press went down here, [1] it was held long enough for its menu.
    val pressed = remember { booleanArrayOf(false, false) }
    // (Taken off the bar: ▲ no longer aims at it.)
    DisposableEffect(req) { onDispose { nav.remove(req) } }
    val (plate, ink) = look
    // (Selected: white with dark marks, as the menus' selected rows.)
    val fg = if (lit) Color(0xFF111114) else ink
    // (Hidden: always composed, no room, no selection; inserted and taken out it shifted the head's composition, the
    // pattern of the board's earlier crash.)
    Box(Modifier.padding(start = if (hidden) 0.dp else (7 * s).dp).size(if (hidden) 0.dp else (27 * s).dp).clip(RoundedCornerShape(50))
        .background(if (lit) Color.White else if (plate.alpha < 0.05f) Color.White.copy(alpha = 0.12f) else plate.copy(alpha = maxOf(plate.alpha, 0.35f)))
        .border((1f * s).dp, if (lit) Color.White else ink.copy(alpha = 0.22f), RoundedCornerShape(50))
        .onGloballyPositioned { if (hidden) nav.remove(req) else nav.put(req, it.positionInWindow().x + it.size.width / 2f) }
        .focusRequester(req).focusProperties { canFocus = !hidden; down?.get(0)?.let { this.down = it } }.onFocusChanged {
            lit = it.isFocused
            // (Its name under the board's title while selected (#73: what each icon does wasn't clear).)
            if (it.isFocused) WidgetsUi.headName.value = nameNow else if (WidgetsUi.headName.value == nameNow) WidgetsUi.headName.value = "" }
        .onKeyEvent { e -> if (e.isSelect) {
            // (Only a press that went down here: the release of the OK that opened the board isn't one.)
            if (e.type == KeyEventType.KeyDown && e.nativeKeyEvent.repeatCount == 0) { pressed[0] = true; pressed[1] = false }
            else if (e.type == KeyEventType.KeyDown && pressed[0] && !pressed[1] && e.nativeKeyEvent.repeatCount >= 1) { pressed[1] = true; long() }
            else if (e.type == KeyEventType.KeyUp) { if (pressed[0] && !pressed[1]) click(); pressed[0] = false; pressed[1] = false }
            true } else false }.tapFocusable(),
        contentAlignment = Alignment.Center) {
        Canvas(Modifier.size((14 * s).dp)) { headGlyph(kind, fg) }
    }
}

/** The head's line icons, drawn (no font needed), like the menu's. */
private fun androidx.compose.ui.graphics.drawscope.DrawScope.headGlyph(kind: String, c: Color) {
    val w = size.width; val h = size.height; val sw = w * 0.1f
    val st = Stroke(sw, cap = StrokeCap.Round, join = androidx.compose.ui.graphics.StrokeJoin.Round)
    when (kind) {
        "library" -> { // three books, the last leaning
            drawRoundRect(c, Offset(w * 0.1f, h * 0.15f), Size(w * 0.18f, h * 0.75f), CornerRadius(sw), style = st)
            drawRoundRect(c, Offset(w * 0.38f, h * 0.15f), Size(w * 0.18f, h * 0.75f), CornerRadius(sw), style = st)
            rotate(-18f, Offset(w * 0.8f, h * 0.9f)) { drawRoundRect(c, Offset(w * 0.66f, h * 0.15f), Size(w * 0.18f, h * 0.75f), CornerRadius(sw), style = st) }
        }
        "menu" -> for (k in 0 until 3) drawLine(c, Offset(w * 0.15f, h * (0.25f + k * 0.25f)), Offset(w * 0.85f, h * (0.25f + k * 0.25f)), sw, StrokeCap.Round)
        "home", "homeOn" -> {
            val p = androidx.compose.ui.graphics.Path().apply { moveTo(w * 0.12f, h * 0.48f); lineTo(w * 0.5f, h * 0.14f); lineTo(w * 0.88f, h * 0.48f)
                moveTo(w * 0.22f, h * 0.4f); lineTo(w * 0.22f, h * 0.88f); lineTo(w * 0.78f, h * 0.88f); lineTo(w * 0.78f, h * 0.4f) }
            drawPath(p, c, style = st)
            // (On: the board is the home screen, its door filled.)
            if (kind == "homeOn") drawRoundRect(c, Offset(w * 0.42f, h * 0.6f), Size(w * 0.16f, h * 0.28f), CornerRadius(sw * 0.5f))
            else drawRoundRect(c, Offset(w * 0.42f, h * 0.6f), Size(w * 0.16f, h * 0.28f), CornerRadius(sw * 0.5f), style = Stroke(sw * 0.7f))
        }
        "pin", "pinOn" -> { // a pin: pinned (the board is the home screen) filled (#73: a house read as "take me home")
            val head = androidx.compose.ui.graphics.Path().apply { moveTo(w * 0.32f, h * 0.1f); lineTo(w * 0.68f, h * 0.1f); lineTo(w * 0.62f, h * 0.42f)
                lineTo(w * 0.8f, h * 0.6f); lineTo(w * 0.2f, h * 0.6f); lineTo(w * 0.38f, h * 0.42f); close() }
            if (kind == "pinOn" || WidgetsUi.pinShown.value) drawPath(head, c) else drawPath(head, c, style = st)
            drawLine(c, Offset(w * 0.5f, h * 0.6f), Offset(w * 0.5f, h * 0.92f), sw, StrokeCap.Round)
        }
        "search" -> { drawCircle(c, w * 0.27f, Offset(w * 0.43f, h * 0.43f), style = st); drawLine(c, Offset(w * 0.63f, h * 0.63f), Offset(w * 0.88f, h * 0.88f), sw * 1.2f, StrokeCap.Round) }
        "picture" -> {
            drawRoundRect(c, Offset(w * 0.08f, h * 0.18f), Size(w * 0.84f, h * 0.64f), CornerRadius(sw * 1.5f), style = st)
            drawPath(androidx.compose.ui.graphics.Path().apply { moveTo(w * 0.16f, h * 0.74f); lineTo(w * 0.4f, h * 0.46f); lineTo(w * 0.58f, h * 0.64f); lineTo(w * 0.68f, h * 0.54f); lineTo(w * 0.84f, h * 0.74f) }, c, style = st)
            drawCircle(c, w * 0.07f, Offset(w * 0.68f, h * 0.36f))
        }
        "look" -> { // a palette
            drawCircle(c, w * 0.4f, Offset(w * 0.5f, h * 0.5f), style = st)
            for ((x, y) in listOf(0.35f to 0.34f, 0.58f to 0.28f, 0.72f to 0.48f)) drawCircle(c, w * 0.07f, Offset(w * x, h * y))
            drawCircle(c, w * 0.09f, Offset(w * 0.42f, h * 0.66f), style = Stroke(sw * 0.8f))
        }
        "arrange" -> { // four arrows from the middle
            val m = Offset(w / 2, h / 2)
            for ((dx, dy) in listOf(0f to -1f, 0f to 1f, -1f to 0f, 1f to 0f)) {
                val tip = Offset(m.x + dx * w * 0.42f, m.y + dy * h * 0.42f)
                drawLine(c, Offset(m.x + dx * w * 0.1f, m.y + dy * h * 0.1f), tip, sw, StrokeCap.Round)
                drawLine(c, tip, Offset(tip.x - dx * w * 0.13f + dy * w * 0.11f, tip.y - dy * h * 0.13f + dx * h * 0.11f), sw, StrokeCap.Round)
                drawLine(c, tip, Offset(tip.x - dx * w * 0.13f - dy * w * 0.11f, tip.y - dy * h * 0.13f - dx * h * 0.11f), sw, StrokeCap.Round)
            }
        }
        "ai" -> { // two four-pointed sparkles
            fun star(cx: Float, cy: Float, r: Float) {
                val p = androidx.compose.ui.graphics.Path().apply {
                    moveTo(cx, cy - r); quadraticTo(cx, cy, cx + r, cy); quadraticTo(cx, cy, cx, cy + r); quadraticTo(cx, cy, cx - r, cy); quadraticTo(cx, cy, cx, cy - r); close()
                }
                drawPath(p, c)
            }
            star(w * 0.42f, h * 0.56f, w * 0.34f); star(w * 0.78f, h * 0.22f, w * 0.17f)
        }
        "add" -> { drawLine(c, Offset(w * 0.5f, h * 0.16f), Offset(w * 0.5f, h * 0.84f), sw * 1.1f, StrokeCap.Round); drawLine(c, Offset(w * 0.16f, h * 0.5f), Offset(w * 0.84f, h * 0.5f), sw * 1.1f, StrokeCap.Round) }
        "settings" -> { // a cog: a ring and eight teeth
            val cx = Offset(w / 2, h / 2)
            for (k in 0 until 8) { val a = Math.toRadians(k * 45.0); drawLine(c, Offset(cx.x + (w * 0.3f * kotlin.math.cos(a)).toFloat(), cx.y + (w * 0.3f * kotlin.math.sin(a)).toFloat()),
                Offset(cx.x + (w * 0.44f * kotlin.math.cos(a)).toFloat(), cx.y + (w * 0.44f * kotlin.math.sin(a)).toFloat()), sw * 1.3f, StrokeCap.Round) }
            drawCircle(c, w * 0.27f, cx, style = st); drawCircle(c, w * 0.1f, cx, style = Stroke(sw * 0.8f))
        }
    }
}

/**
 * A widget's card, like Apple's: a glass plate with big corners, a light rim brighter at the top, a soft sheen; grown
 * a little and outlined in white while selected. [req] null: the card holds selectable things of its own (apps,
 * shortcuts) and isn't selected itself.
 */
@Composable
internal fun WidgetCell(st: Settings, s: Float, w: Widget?, req: FocusRequester?, modifier: Modifier, onFocus: () -> Unit, onClick: () -> Unit, onLong: () -> Unit,
                       nav: HeadNav? = null, picked: Boolean = false, body: @Composable () -> Unit) {
    var litF by remember { mutableStateOf(false) }
    // (Selected by focus, or by the screensaver's own selection ([picked]: its keys aren't Compose's).)
    val lit = litF || picked
    // (Its middle across the window, for ▲ to the head icon above it.)
    val mid = remember { floatArrayOf(0f) }
    // (Picked up to be moved: lifted higher, its rim in the look's colour.)
    val lifted = w != null && WidgetsUi.moving.value == w.id
    val zoom = androidx.compose.animation.core.animateFloatAsState(if (lifted) 1.09f else if (lit) 1.045f else 1f, androidx.compose.animation.core.tween(160), label = "wz")
    val k by zoom
    // (Its own look, else the board's.)
    val look = w?.o("look", st.widgetsLook) ?: st.widgetsLook
    val accent = w?.let { Widgets.accent(st, it) } ?: Color.White
    val strength = (w?.o("alpha", "70")?.toIntOrNull() ?: 70) / 100f
    val (plate, ink) = Widgets.plate(st, look, accent, strength)
    // (Sharper than at first, his asks.)
    val shape = RoundedCornerShape((10 * s).dp)
    // Frosted: the still of the screen, heavily blurred, at the card's own place (like glass), under its plate.
    val frost = WidgetsUi.backdrop.value?.second
    val view = androidx.compose.ui.platform.LocalView.current
    var at by remember { mutableStateOf(Offset.Zero) }
    val rimTop = if (look == "clear") Color.Transparent else ink.copy(alpha = if (ink == Color.White) 0.38f else 0.25f)
    val rimLow = if (look == "clear") Color.Transparent else ink.copy(alpha = 0.08f)
    // (The background widget's picture fills its card; the others have Apple's even margin.)
    val pad = if (w?.kind == "background" || w?.kind == "camera" || w?.kind == "weather" || (w != null && aiOne(w))) 0f else if (w?.size == "t") 7f else 13f
    // (Lighter on the GPU, drawn in every frame while a camera plays: the corners cut by the card's own layer, the frost
    // and the plate's colour in one draw, no sheen layer of its own.)
    Box(modifier.onGloballyPositionedCompat { at = it }.graphicsLayer { scaleX = k; scaleY = k; this.shape = shape; clip = true }
        .drawBehind {
            if (frost != null && look != "clear" && view.width > 0) {
                val fx = frost.width / view.width.toFloat(); val fy = frost.height / view.height.toFloat()
                drawImage(frost, srcOffset = androidx.compose.ui.unit.IntOffset((at.x * fx).toInt().coerceAtLeast(0), (at.y * fy).toInt().coerceAtLeast(0)),
                    srcSize = androidx.compose.ui.unit.IntSize((size.width * fx).toInt().coerceAtLeast(1), (size.height * fy).toInt().coerceAtLeast(1)),
                    dstSize = androidx.compose.ui.unit.IntSize(size.width.toInt(), size.height.toInt()),
                    colorFilter = androidx.compose.ui.graphics.ColorFilter.tint(plate, androidx.compose.ui.graphics.BlendMode.SrcAtop))
            } else drawRect(plate)
        }
        .border(if (lifted) (2.6f * s).dp else if (lit) (1.6f * s).dp else (1f * s).dp, if (lifted) Brush.verticalGradient(listOf(accent, accent)) else if (lit) Brush.verticalGradient(listOf(Color.White, Color.White)) else Brush.verticalGradient(listOf(rimTop, rimLow)), shape)
        // (One chain for every card, whether it is selectable itself or holds selectable parts: composable calls and
        // lambdas inside one branch of an `if` in a modifier chain broke the board's composition.)
        .onGloballyPositioned { mid[0] = it.positionInWindow().x + it.size.width / 2f }
        .focusProperties { nav?.nearest(mid[0])?.let { this.up = it } }
        .then(if (req != null) Modifier.focusRequester(req) else Modifier)
        // (A card holding its own buttons (apps, Now playing) counts as selected while one of them is.)
        .onFocusChanged { litF = if (req != null) it.isFocused else it.hasFocus; if (it.isFocused) onFocus() }
        // (A card holding its own buttons (apps, Now playing) is never selected itself: its parts are.)
        .focusProperties { canFocus = req != null }
        .tvPress(onLong = onLong, onClick = onClick)
        .padding((pad * s).dp)) {
        // (Still unless moving is wanted here: *Moving widgets* Off, or Only the selected one and this isn't it.)
        val still = LocalWidgetStill.current || st.widgetsMotion == "off" || (st.widgetsMotion == "selected" && !lit)
        androidx.compose.runtime.CompositionLocalProvider(LocalWidgetInk provides ink, LocalWidgetFocused provides lit, LocalWidgetStill provides still, LocalWidgetZoom provides zoom) { WidgetType(st) { body() } }
    }
}

/**
 * A widget's name: cut with "…" at rest; on the selected card a name too long for it slides by twice, then rests again
 * (his ask: the dots hid what was on the card). Its own movement, as the island's and a search card's names: whole pixels
 * of the screen a step (the card's growth taken out), one step every second frame. Moved by fractions of a pixel, the
 * letters were drawn a little differently each frame and seemed to dance. Not with *Moving widgets* Off.
 */
@Composable
internal fun WidgetName(text: String, color: Color, size: androidx.compose.ui.unit.TextUnit, modifier: Modifier = Modifier, weight: FontWeight = FontWeight.SemiBold,
                        lines: Int = 1, align: TextAlign? = null, lineHeight: androidx.compose.ui.unit.TextUnit = androidx.compose.ui.unit.TextUnit.Unspecified,
                        /** Selected, for a row that isn't a widget (Settings' rows); else the card's own state. */
                        selected: Boolean? = null,
                        /** Glassio's own words, translated already. */
                        own: Boolean = false) {
    val sel = (selected ?: LocalWidgetFocused.current) && !LocalWidgetStill.current
    var cut by remember(text) { mutableStateOf(false) }
    var done by remember(text, sel) { mutableStateOf(false) }
    var h by remember { androidx.compose.runtime.mutableIntStateOf(0) }
    // (Two composables, no early return among them: the board's crash taught that.)
    if (!sel || !cut || done) Plain(text, modifier.onSizeChanged { h = it.height }, color = color, fontSize = size, fontWeight = weight, maxLines = lines,
        overflow = TextOverflow.Ellipsis, textAlign = align, lineHeight = lineHeight, own = own, onTextLayout = { cut = it.hasVisualOverflow })
    else SlidingWidgetName(text, color, size, weight, modifier, h, own) { done = true }
}

/** [WidgetName] while it slides: twice, then [onDone]. */
@Composable
private fun SlidingWidgetName(text: String, color: Color, size: androidx.compose.ui.unit.TextUnit, weight: FontWeight, modifier: Modifier, h: Int, own: Boolean, onDone: () -> Unit) {
    val zoom = LocalWidgetZoom.current
    val density = LocalDensity.current
    var textW by remember(text) { androidx.compose.runtime.mutableIntStateOf(0) }
    val x = remember(text) { androidx.compose.runtime.mutableIntStateOf(0) }
    val gap = with(density) { 24.dp.roundToPx() }
    val step = with(density) { (26.dp.toPx() / 30f).roundToInt().coerceAtLeast(1) }
    LaunchedEffect(text) {
        repeat(2) { pass ->
            x.intValue = 0
            delay(if (pass == 0) 700L else 1600L)
            while (textW == 0 || x.intValue + step < textW + gap) {
                androidx.compose.runtime.withFrameNanos { }; androidx.compose.runtime.withFrameNanos { }
                if (textW > 0) x.intValue += step
            }
            x.intValue = 0
        }
        delay(900); onDone()
    }
    @Composable fun words(m: Modifier = Modifier) = Plain(text, m, color = color, fontSize = size, fontWeight = weight, maxLines = 1, softWrap = false, own = own)
    Sliding(text, own) { to ->
        Box(modifier.fillMaxWidth().height(with(density) { h.toDp() }).clipToBounds(), contentAlignment = Alignment.CenterStart) {
            Row(Modifier.wrapContentWidth(Alignment.Start, unbounded = true).graphicsLayer { translationX = to * x.intValue / (zoom?.value ?: 1f) }) {
                words(Modifier.onSizeChanged { textW = it.width }); Spacer(Modifier.width(with(density) { gap.toDp() })); words()
            }
        }
    }
}

/**
 * A row's name and its value side by side, one line each: the name has the first claim on the room, the value keeps a
 * third of it (or its own width, when that is less). The one cut slides by on the selected row ([WidgetName]). A long
 * value took the whole row before, and the name beside it was broken into three lines (his photo).
 */
@Composable
internal fun NameAndValue(modifier: Modifier, gap: androidx.compose.ui.unit.Dp, name: @Composable () -> Unit, value: @Composable () -> Unit) {
    Layout({ Box { name() }; Box { value() } }, modifier) { (n, v), c ->
        val want = v.maxIntrinsicWidth(Constraints.Infinity)
        val room = c.maxWidth - if (want > 0) gap.roundToPx() else 0
        val np = n.measure(Constraints(maxWidth = (room - minOf(want, room * 35 / 100)).coerceAtLeast(0)))
        val vp = v.measure(Constraints(maxWidth = (room - np.width).coerceAtLeast(0)))
        val h = maxOf(np.height, vp.height, c.minHeight)
        layout(c.maxWidth, h) { np.placeRelative(0, (h - np.height) / 2); vp.placeRelative(c.maxWidth - vp.width, (h - vp.height) / 2) }
    }
}

/**
 * Fits what it holds to the card: measured at its own size, then grown or shrunk to fill the card's width or height
 * (whichever comes first) and centred. No empty edges round a small widget, nothing cut in a big one.
 */
@Composable
internal fun Fit(max: Float = 2.4f, min: Float = 0.75f, content: @Composable () -> Unit) {
    Layout(content, Modifier.fillMaxSize()) { ms, c ->
        val p = ms.first().measure(Constraints())
        val k = if (p.width == 0 || p.height == 0) 1f else minOf(c.maxWidth.toFloat() / p.width, c.maxHeight.toFloat() / p.height).coerceIn(min, max)
        layout(c.maxWidth, c.maxHeight) { p.placeWithLayer((c.maxWidth - p.width) / 2, (c.maxHeight - p.height) / 2) { scaleX = k; scaleY = k } }
    }
}

/**
 * Shrinks what it holds when it is taller than the card (a smaller row, larger writing), never grows it: laid out at the
 * card's width (made wider by as much as it is shrunk, so it still fills the card across), scaled from the top left.
 * For layouts that fill their card ([Fit] measures at the content's own size). #115: the last prayer (Isha) was cut off
 * in a smaller row.
 */
@Composable
internal fun FitDown(content: @Composable () -> Unit) {
    Layout(content, Modifier.fillMaxSize()) { ms, c ->
        val m = ms.first()
        val w = c.maxWidth; val h = c.maxHeight
        // (Nothing to fit into without a height (a scroll, a wrap): laid out as it is.)
        if (!c.hasBoundedHeight || !c.hasBoundedWidth) { val p = m.measure(c); return@Layout layout(p.width, p.height) { p.place(0, 0) } }
        // (Heights asked as intrinsics: a Measurable may be measured once only, two measures closed Glassio.)
        val natural = m.maxIntrinsicHeight(w)
        if (natural <= h || natural == 0) {
            // (Up to the card's height, centred: a list shorter than its card sits in its middle, as in a centred row.)
            val p = m.measure(Constraints(minWidth = w, maxWidth = w, maxHeight = h))
            layout(w, h) { p.place(0, (h - p.height) / 2) }
        } else {
            var k = h.toFloat() / natural
            // (Wider, the rows may wrap less: the height at the scaled width settles it.)
            val h2 = m.maxIntrinsicHeight((w / k).toInt())
            k = minOf(k, h.toFloat() / h2.coerceAtLeast(1))
            val p = m.measure(Constraints(minWidth = (w / k).toInt(), maxWidth = (w / k).toInt(), maxHeight = (h / k).toInt()))
            layout(w, h) { p.placeWithLayer(0, ((h - p.height * k) / 2).toInt().coerceAtLeast(0)) { scaleX = k; scaleY = k; transformOrigin = androidx.compose.ui.graphics.TransformOrigin(0f, 0f) } }
        }
    }
}

/**
 * The widgets' writing (his ask): Inter's spacing by size ([tracked]) and figures of one width (a clock, a score or a
 * price never shifts as its digits change). *Widget lettering* → Plain gives the old look.
 */
@Composable
internal fun WidgetType(st: com.glasslauncher.tv.data.Settings, content: @Composable () -> Unit) {
    val on = st.widgetsType != "plain"
    // (Drawn for movement: a selected card grows by a layer, and its letters, placed on whole pixels at each size, spread
    // and drew together as it grew (seen with the TV's animations slowed). Animated text keeps their places exact.)
    val style = androidx.compose.material3.LocalTextStyle.current.copy(textMotion = androidx.compose.ui.text.style.TextMotion.Animated)
    androidx.compose.runtime.CompositionLocalProvider(LocalWidgetType provides on, LocalWidgetText provides st.widgetsText, LocalWidgetSolid provides st.widgetsSolid,
        androidx.compose.material3.LocalTextStyle provides style, content = content)
}

/** The names of the widgets' sizes and of their writing's size (Settings and the menu). */
internal fun sizeName(k: Float) = when { k > 0.9f -> "Standard"; k > 0.75f -> "Smaller"; else -> "Smallest" }
/** ▼ on the screensaver: the widgets' row, the cameras or nothing (Settings, the menu). */
internal fun downName(st: Settings) = if (st.widgetsOn && st.saverDownWidgets) "Widgets" else if (st.saverMultiCam) "Cameras" else "Nothing"
internal fun nextDown(st: Settings, dir: Int = 1) {
    val l = listOf("Cameras", "Widgets", "Nothing"); val n = l[(l.indexOf(downName(st)) + dir).mod(l.size)]
    st.saverDownWidgets = n == "Widgets"; if (n == "Widgets") st.widgetsOn = true
    st.saverMultiCam = n == "Cameras"
}
internal fun textName(k: Float) = when { k < 1.1f -> "Standard"; k < 1.35f -> "Larger"; else -> "Largest" }

/** A widget's small heading in its colour, as on Apple's widgets. */
@Composable
internal fun Head(text: String, accent: Color, s: Float) =
    Plain(text.uppercase(), color = accent, fontSize = (8.5f * s).sp, fontWeight = FontWeight.Bold, letterSpacing = (0.6f * s).sp, maxLines = 1)

/** OK on a widget: its own thing. */
internal fun widgetOk(app: GlassApp, w: Widget, onEdit: (DialogState) -> Unit, close: () -> Unit) {
    val st = app.settings
    if (Widgets.opensApp(w)) {
        close()
        if (!com.glasslauncher.tv.data.NuvioLaunch.openApp(app, w.o("app", ""))) toast(app, "That app isn't installed any more")
        return
    }
    when (w.kind) {
        "shortcut" -> {
            val a = w.o("act", "")
            // (Those that open something over Glassio first close the board; the lights, the timer and the shuffle stay.)
            if (!a.startsWith("hue:") && !a.startsWith("ha") && a != "sleep" && a != "shuffle") close()
            // A Home Assistant device: its own main thing, or the adjusting where ▲ ▼ change something.
            if (a.startsWith("ha:")) { HaCard.ok(app, HaCard.idOf(a)); return }
            // A room: its lights off when any is on, else on. The batteries: all of them. Scenes: picking one (◀ ▶, OK).
            if (a.startsWith("haroom:")) { com.glasslauncher.tv.net.HaHome.roomToggle(app, a.removePrefix("haroom:")); return }
            if (a.startsWith("habatt:")) { onEdit(haBattDialog(app, w)); return }
            if (a.startsWith("hascenes:")) { HaCard.editing.value = if (HaCard.editing.value == a) null else a; HaCard.pick.intValue = 0; return }
            // Hue lights: on and off straight with the bridge, the card shows which (the remote's toggle guessed).
            // (OK selects the card for adjusting: ▲ ▼ the brightness, OK on and off, ◀ ▶ or Back leave, his ask.)
            if (a.startsWith("hue:")) HueLight.editing.value = if (HueLight.editing.value == a.removePrefix("hue:")) null else a.removePrefix("hue:")
            else if (a.isNotBlank()) com.glasslauncher.tv.data.RemoteMap.run(app, com.glasslauncher.tv.data.RemoteMap.Map(0, a, w.o("label", "")))
        }
        in Widgets.GAMES -> WidgetsUi.game.value = w.id
        "music" -> com.glasslauncher.tv.data.NowPlaying.playPause()
        // The carousel's title: plays it, as the carousel's Play does (his ask); a photo, picture or video: the next one.
        "background" -> if (st.bgMode == "carousel" || HeroNow.items.value.isNotEmpty()) (HeroNow.shown.value ?: HeroNow.item.value)?.let { close(); com.glasslauncher.tv.data.NuvioLaunch.open(app, st, app.http, it) } else CustomBackground.nextNow(st)
        "note" -> onEdit(TextEntry("Note", w.o("text", ""), "A few words") { t -> Widgets.update(st, w.with("text", t.take(300))) })
        "countdown" -> onEdit(TextEntry("Countdown · the date", w.o("date", ""), "YYYY-MM-DD, e.g. 2027-01-01") { t ->
            val ok = runCatching { java.time.LocalDate.parse(t.trim()) }.isSuccess
            if (ok) Widgets.update(st, w.with("date", t.trim())) else toast(app, "Write the date as 2027-01-01")
        })
        in NET_KINDS -> netOk(app, w, onEdit, close)
        // (Its source read again now.)
        // (One that was never made (Gemini busy, no source found): OK asks for it again with the same words.)
        "ai" -> if (aiOpen(app, w, close)) Unit else if (w.o("spec", "").isBlank() && w.o("ask", "").isNotBlank()) AiMaking.make(app, w.id, w.o("ask", ""))
            else AiMaking.reread[w.id] = (AiMaking.reread[w.id] ?: 0) + 1
        else -> moreOk(app, w, close)
    }
}

/** The shortcuts a widget can hold: the remote buttons' jobs. */
private fun shortcutChoices(app: GlassApp): List<Triple<String, String, androidx.compose.ui.graphics.ImageBitmap>> = buildList {
    val st = app.settings
    if (st.cameras.isNotEmpty()) { add(Triple("cameras", "Cameras", HueArt.cameras())); add(Triple("multiview", "Multi-view", HueArt.multiview())); add(Triple("corner", "Corner camera", HueArt.corner())) }
    add(Triple("sleep", "Sleep timer", HueArt.sleep()))
    if (st.searchOn) add(Triple("search", "Search", HueArt.search()))
    add(Triple("recents", "Recent apps", HueArt.recents()))
    if (com.glasslauncher.tv.data.Inputs.list.value.isNotEmpty()) add(Triple("inputs", "TV inputs", com.glasslauncher.tv.data.Inputs.dockIcon().asImageBitmap()))
    add(Triple("folder", "Apps folder", HueArt.folder()))
    add(Triple("shuffle", "Shuffle the carousel", HueArt.shuffle()))
    add(Triple("closeapp", "Close the app in front", HueArt.close()))
}
private fun shortcutArt(a: String): androidx.compose.ui.graphics.ImageBitmap = when {
    a.startsWith("hue:") -> HueArt.bulbOff(); a == "cameras" -> HueArt.cameras(); a == "multiview" -> HueArt.multiview(); a == "corner" -> HueArt.corner()
    a == "sleep" -> HueArt.sleep(); a == "search" -> HueArt.search(); a == "recents" -> HueArt.recents(); a == "folder" -> HueArt.folder()
    a == "shuffle" -> HueArt.shuffle(); a == "closeapp" -> HueArt.close(); a == "inputs" -> com.glasslauncher.tv.data.Inputs.dockIcon().asImageBitmap()
    else -> HueArt.home()
}

/** Hold OK on a widget: its options, a list that stays open (each row goes to its next choice on OK). */
internal fun widgetOptions(app: GlassApp, w0: Widget, show: (DialogState?) -> Unit, place: String = "board"): DialogState {
    val st = app.settings
    fun cur() = Widgets.list(st).firstOrNull { it.id == w0.id } ?: w0
    fun set(k: String, v: String) = Widgets.update(st, cur().with(k, v))
    fun <T> next(l: List<T>, v: T) = l[(l.indexOf(v).coerceAtLeast(0) + 1).mod(l.size)]
    fun cycle(k: String, keys: List<String>, def: String) = set(k, next(keys, cur().o(k, def)))
    fun flip(k: String, def: Boolean) = set(k, if (cur().on(k, def)) "0" else "1")
    fun yes(k: String, def: Boolean) = { if (cur().on(k, def)) "On" else "Off" }
    val kind = Widgets.kind(w0.kind)
    val rows = buildList {
        // (Only a size the board has room for: a big one that didn't fit was left off the board, his "it disappears".)
        add(PickRow("Size", "", { Widgets.SIZES.first { it.key == cur().size }.name }) {
            var n = cur().size
            for (i in kind.sizes.indices) {
                n = next(kind.sizes, n)
                if (n == cur().size) break
                val old = Widgets.list(st)
                val l = old.map { if (it.id == w0.id) it.copy(size = n) else it }
                if (Widgets.fits(st, l, w0.id, old)) { Widgets.update(st, cur().copy(size = n)); return@PickRow }
            }
            toast(app, "No room on the board for a bigger one: make another smaller or remove one")
        })
        // (First "The board's": no look of its own, it follows the board's Look.)
        add(PickRow("Look", "", { cur().opts["look"]?.let { l -> Widgets.LOOKS.firstOrNull { it.first == l }?.second } ?: "The board's" }) {
            val keys = listOf("") + Widgets.LOOKS.map { it.first }
            val n = next(keys, cur().opts["look"] ?: "")
            Widgets.update(st, if (n.isEmpty()) cur().copy(opts = cur().opts - "look") else cur().with("look", n))
        })
        add(PickRow("Colour", "", { TileColors.NAMES[cur().o("color", "")] ?: "The look's colour" }, Widgets.accent(st, cur())) { cycle("color", listOf("") + TileColors.NAMES.keys, "") })
        add(PickRow("Plate strength", "", { cur().o("alpha", "70") + " %" }) { cycle("alpha", listOf("30", "50", "70", "90"), "70") })
        // Small, on the home screen (never selected there).
        if (kind.mini) add(PickRow("On the home screen", "Small, at the top left, never in the way (two at most)", yes("home", false)) {
            if (!cur().on("home", false) && Widgets.list(st).count { Widgets.pinned(it) } >= 2) toast(app, "Two at most on the home screen: unpin one first") else flip("home", false) })
        when (w0.kind) {
            "clock", "analog" -> {
                // (The analog clock shows its seconds' hand by default.)
                if (w0.kind == "clock") add(PickRow("Clock", "", { if (cur().o("face", "digital") == "analog") "With hands" else "Digital" }) { cycle("face", listOf("digital", "analog"), "digital") })
                add(PickRow("Hours", "", { when (cur().o("h24", "")) { "1" -> "24 hours"; "0" -> "12 hours"; else -> "As Glassio" } }) { cycle("h24", listOf("", "1", "0"), "") })
                add(PickRow("Seconds", "", yes("sec", w0.kind == "analog")) { flip("sec", w0.kind == "analog") })
                add(PickRow("Date", "", yes("date", true)) { flip("date", true) })
                add(PickRow("City", "", { Widgets.CITIES.firstOrNull { it.first == cur().o("zone", "") }?.second ?: "Here" }) { cycle("zone", Widgets.CITIES.map { it.first }, "") })
            }
            "date" -> add(PickRow("Week number", "", yes("week", true)) { flip("week", true) })
            // A Hue room: how bright, off, or one of its scenes (his ask), straight to the lights.
            "shortcut" -> if (w0.o("act", "").startsWith("haroom:")) {
                add(PickRow("Name", "The name on its card", { cur().o("label", "") }) {
                    show(TextEntry("Name", cur().o("label", ""), "A few words") { t -> if (t.isNotBlank()) set("label", t.take(40)) }) })
                add(PickRow("Another room", "", { "›" }) { haCards(app, show, only = "room") { a, name -> if (a.startsWith("haroom:")) Widgets.update(st, cur().with("act", a).with("label", name)) } })
            } else if (w0.o("act", "").startsWith("habatt:")) {
                add(PickRow("Low under", "Batteries under this count as low", { cur().o("under", "20") + "%" }) { cycle("under", listOf("10", "20", "30", "50"), "20") })
            } else if (w0.o("act", "").startsWith("hascenes:")) {
                add(PickRow("Scenes", "Which scenes are on the card", { "${cur().o("act", "").removePrefix("hascenes:").split(',').count { it.isNotBlank() }}  ›" }) {
                    haCards(app, show, only = "scenes") { a, _ -> if (a.startsWith("hascenes:")) Widgets.update(st, cur().with("act", a)) } })
                add(PickRow("Name", "The name on its card", { cur().o("label", "") }) {
                    show(TextEntry("Name", cur().o("label", ""), "A few words") { t -> if (t.isNotBlank()) set("label", t.take(40)) }) })
            } else if (w0.o("act", "").startsWith("ha:")) {
                // A Home Assistant device: everything it can do, and the name on its card.
                val id = HaCard.idOf(w0.o("act", ""))
                add(PickRow("Controls", "On and off, levels, modes: what this device can do", { com.glasslauncher.tv.net.HaHome.words(com.glasslauncher.tv.net.HaHome.state(id).value) + "  ›" }) { haControls(app, id, show) })
                add(PickRow("Name", "The name on its card", { cur().o("label", "") }) {
                    show(TextEntry("Name", cur().o("label", ""), "A few words") { t -> if (t.isNotBlank()) set("label", t.take(40)) }) })
                // (Scenes, scripts and buttons have no state: the line under the name says the same on every card, #166.)
                if (haOneShot(id)) add(PickRow("Second line", "What OK does and when it last ran, under the name", { if (cur().o("line", "1") == "1") "On" else "Off" }) { set("line", if (cur().o("line", "1") == "1") "0" else "1") })
                add(PickRow("Another device", "", { "›" }) { haPicker(app, "Home Assistant", show) { e -> show(null); Widgets.update(st, cur().with("act", "ha:" + e.id).with("label", e.name)) } })
            } else if (w0.o("act", "").startsWith("hue:")) {
                val g = w0.o("act", "").removePrefix("hue:")
                add(PickRow("Brightness", "The room's lights at this level", { HueLight.state(g).value?.takeIf { it.on }?.let { "${(it.bri * 100f / 254).roundToInt().coerceAtLeast(1)}%" } ?: "Off" }) {
                    val now = HueLight.state(g).value?.takeIf { it.on }?.let { (it.bri * 100f / 254).roundToInt() } ?: 0
                    val steps = listOf(10, 25, 50, 75, 100)
                    HueLight.brightness(app, g, steps.firstOrNull { it > now + 2 } ?: steps.first())
                })
                add(PickRow("Turn off", "", { "" }) { HueLight.off(app, g) })
                add(PickRow("Scenes", "The room's scenes from the Hue app", { "›" }) {
                    HueLight.scenes(app, g) { l ->
                        if (l.isEmpty()) toast(app, "No scenes for this room") else show(PickDialog("Scenes", w0.o("label", ""), l.map { (id, name) ->
                            PickRow(name, "", { "" }) { HueLight.scene(app, g, id) } }, st.menuStyle))
                    }
                })
            }
            "camera" -> {
                add(PickRow("Which camera", "", { camOf(st, cur())?.name ?: "—" }) {
                    val all = st.cameras.mapNotNull { Cam.parse(it) }
                    if (all.isNotEmpty()) set("cam", all[(all.indexOfFirst { it.url == camOf(st, cur())?.url } + 1).mod(all.size)].url)
                })
                add(PickRow("Sound when selected", "The camera is heard while its widget is selected", yes("sound", true)) { flip("sound", true) })
            }
            "calendar" -> {
                add(PickRow("Week starts on", "", { when (cur().o("start", "mon")) { "sun" -> "Sunday"; "sat" -> "Saturday"; else -> "Monday" } }) { cycle("start", listOf("mon", "sun", "sat"), "mon") })
                add(PickRow("Week numbers", "", yes("weeks", false)) { flip("weeks", false) })
            }
            "weather" -> {
                add(PickRow("Details", "Feels like, wind, humidity", yes("more", true)) { flip("more", true) })
                add(PickRow("Next five days", "Wide, Large and Big sizes", yes("days", true)) { flip("days", true) })
            }
            "music" -> add(PickRow("Artwork", "", yes("art", true)) { flip("art", true) })
            // The code guests scan to join the Wi-Fi (EB, #73). The name and password are the TV's own, not the widget's.
            "wifi" -> {
                add(PickRow("QR code for guests", "Guests scan it with a phone's camera and join the Wi-Fi. Needs the password below", yes("qr", true)) { flip("qr", true) })
                add(PickRow("Wi-Fi name", "Empty: the network this TV is on", { st.wifiQrName.ifBlank { "This TV's" } }) {
                    show(TextEntry("Wi-Fi name", st.wifiQrName, "As phones list it. Empty: the network this TV is on") { t -> st.wifiQrName = t }) })
                add(PickRow("Wi-Fi password", "Kept on this TV only. Anyone who sees the code can join", { if (st.wifiQrPass.isBlank()) "Not set" else "Saved" }) {
                    show(TextEntry("Wi-Fi password", st.wifiQrPass, "Empty removes it") { t -> st.wifiQrPass = t }) })
                add(PickRow("Security", "", { when (st.wifiQrSec) { "WEP" -> "WEP"; "nopass" -> "No password"; else -> "WPA / WPA2 / WPA3" } }) { st.wifiQrSec = next(listOf("WPA", "WEP", "nopass"), st.wifiQrSec) })
                add(PickRow("Network settings", "The TV's own page", { "›" }) { show(null); com.glasslauncher.tv.data.SystemSetup.openTvSettings(app, android.provider.Settings.ACTION_WIFI_SETTINGS) })
            }
            "system" -> add(PickRow("Processor", "Its use and heat (needs TV access)", yes("cpu", true)) { flip("cpu", true) })
            "apps" -> add(PickRow("Choose apps", "", { "${cur().o("apps", "").split(',').count { it.isNotBlank() }} ›" }) {
                val all = app.apps.ordered().filter { it.pkg.contains('.') && !com.glasslauncher.tv.data.Inputs.isInput(it.pkg) }
                show(PickDialog("Apps in the widget", "OK adds or takes away", all.map { e -> PickRow(e.label, "", { if (e.pkg in cur().o("apps", "").split(',')) "✓" else "" }) {
                    val l = cur().o("apps", "").split(',').filter { it.isNotBlank() }
                    set("apps", (if (e.pkg in l) l - e.pkg else l + e.pkg).joinToString(","))
                } }, st.menuStyle))
            })
            "shortcut" -> add(PickRow("Its job", "", { cur().o("label", "—") }) {
                show(shortcutPicker(app, show) { a, name -> Widgets.update(st, cur().with("act", a).with("label", name)) })
            })
            "countdown" -> {
                add(PickRow("Name", "", { cur().o("title", "").ifBlank { "—" } }) { show(TextEntry("Countdown · its name", cur().o("title", ""), "New Year") { t -> set("title", t.take(40)) }) })
                add(PickRow("Date", "", { cur().o("date", "").ifBlank { "—" } }) { show(TextEntry("Countdown · the date", cur().o("date", ""), "YYYY-MM-DD") { t ->
                    if (runCatching { java.time.LocalDate.parse(t.trim()) }.isSuccess) set("date", t.trim()) else toast(app, "Write the date as 2027-01-01") }) })
            }
            "note" -> {
                add(PickRow("Words", "", { cur().o("text", "").take(18).ifBlank { "—" } }) { show(TextEntry("Note", cur().o("text", ""), "A few words") { t -> set("text", t.take(300)) }) })
                add(PickRow("Letters", "", { when (cur().o("big", "m")) { "s" -> "Small"; "l" -> "Large"; else -> "Medium" } }) { cycle("big", listOf("s", "m", "l"), "m") })
            }
            "background" -> {
                add(PickRow("Up next", "The next picture, photo or video, when it is known", yes("next", true)) { flip("next", true) })
                add(PickRow("Turns by itself", "The carousel's titles one after another, without moving the carousel", yes("turn", true)) { flip("turn", true) })
                add(PickRow("Every", "", { cur().o("every", "8") + " s" }) { cycle("every", listOf("5", "8", "12", "20"), "8") })
            }
            "snake" -> add(PickRow("Walls", "Off: the snake comes out on the other side", yes("walls", false)) { flip("walls", false) })
        }
        addAll(moreOptions(app, w0, { cur() }, { k, v -> set(k, v) }, show))
        if (w0.kind in Widgets.OPENS) add(PickRow("Opens an app", "OK on the widget opens this app: a prayer app, a weather app, a calendar …", {
            cur().o("app", "").let { p -> if (p.isBlank()) "None" else app.apps.ordered().firstOrNull { it.pkg == p }?.label ?: p } }) {
            val all = app.apps.ordered().filter { it.pkg.contains('.') && !com.glasslauncher.tv.data.Inputs.isInput(it.pkg) }
            show(PickDialog("Opens an app", "", listOf(PickRow("None", "", { if (cur().o("app", "").isBlank()) "✓" else "" }) { set("app", ""); show(null) }) +
                all.map { e -> PickRow(e.label, "", { if (cur().o("app", "") == e.pkg) "✓" else "" }) { set("app", e.pkg); show(null) } }, st.menuStyle))
        })
        if (w0.kind == "ai") addAll(aiOptions(app, w0, { cur() }, show))
        // Every game's difficulty (his ask): four levels.
        if (w0.kind in Widgets.GAMES) add(PickRow("Level", Widgets.levelWhat(w0.kind), { Widgets.LEVELS.getValue(Widgets.level(cur())) }) {
            set("level", next(Widgets.LEVELS.keys.toList(), Widgets.level(cur()))) })
        if (w0.kind in Widgets.GAMES) add(PickRow("Forget the best score", "", { cur().o("best", "0") }) { set("best", "0") })
        // (Picked up: the arrows move it on the board, OK puts it down, his ask.)
        add(PickRow("Move", "The arrows move it, OK puts it down", { "✥" }) { WidgetsUi.moving.value = w0.id; show(null); toast(app, "The arrows move it · OK puts it down") })
        if (place != "row") add(PickRow("Remove", "", { "" }) {
            // (Off the board only: the same widget in the row or pinned on the home screen stays there.)
            val l = Widgets.boardList(st); val i = l.indexOfFirst { it.id == w0.id }
            Widgets.leave(st, w0.id, place); show(null)
            // (The selection to the card beside it, never lost with the card.)
            WidgetsUi.after.value = (l.getOrNull(i + 1) ?: l.getOrNull(i - 1))?.id
            WidgetsUi.refocus.intValue++
        })
    }
    return PickDialog(kind.name, kind.what, rows, st.menuStyle)
}

/**
 * The list of jobs a shortcut widget can have (the remote buttons' jobs, and Hue's rooms off and on); [pick] gets the
 * chosen job and its name. Hue's rooms are read from the bridge first.
 */
internal fun shortcutPicker(app: GlassApp, show: ((DialogState?) -> Unit)? = null, pick: (String, String) -> Unit): DialogState {
    val st = app.settings
    val holder = PickDialog("Shortcut", "One job a tap away", shortcutChoices(app).map { (a, name, _) -> PickRow(name, "", { "＋" }) { pick(a, name) } } +
        (if (st.hueIp.isNotBlank() && st.hueUser.isNotBlank()) listOf(PickRow("Hue lights", "All the lights off, again on", { "＋" }) { pick("hue:0", "All the lights") }) +
            HueRooms.list.map { (id, name) -> PickRow(name, "Hue: off, again on", { "＋" }) { pick("hue:$id", name) } } else emptyList()), st.menuStyle)
    // (Hue's rooms for next time: the list is read once, off the main thread.)
    if (st.hueIp.isNotBlank() && st.hueUser.isNotBlank() && HueRooms.list.isEmpty()) com.glasslauncher.tv.data.Bg.io("glass-widget-hue") {
        HueRooms.list = runCatching { com.glasslauncher.tv.data.Hue.groups(st.hueIp, st.hueUser).filter { it.type != "Entertainment" }.map { it.id to it.name } }.getOrDefault(emptyList())
    }
    return holder
}
private object HueRooms { @Volatile var list: List<Pair<String, String>> = emptyList() }

/** A picture of the remote buttons' kind drawn so its black ground disappears (Screen): only the glyph on the card. */
@Composable
private fun Glyph(img: androidx.compose.ui.graphics.ImageBitmap, size: androidx.compose.ui.unit.Dp) {
    Canvas(Modifier.size(size)) {
        val k = minOf(this.size.width / img.width, this.size.height / img.height)
        val w = (img.width * k).toInt(); val h = (img.height * k).toInt()
        drawImage(img, dstOffset = androidx.compose.ui.unit.IntOffset(((this.size.width - w) / 2).toInt(), ((this.size.height - h) / 2).toInt()),
            dstSize = androidx.compose.ui.unit.IntSize(w, h), blendMode = androidx.compose.ui.graphics.BlendMode.Screen)
    }
}

/** Now playing with its buttons (his ask): ⏮ ⏯ ⏭ selectable inside the card while a song is there. */
@Composable
internal fun MusicBody(app: GlassApp, w: Widget, s: Float, reqs: HashMap<String, FocusRequester>, onOptions: () -> Unit, onFocus: (String) -> Unit) {
    val st = app.settings
    val ink = LocalWidgetInk.current
    // (Brighter with the new lettering: at 0.66 the second line read faint on light glass.)
    val soft = ink.copy(alpha = if (LocalWidgetSolid.current) 0.86f else if (LocalWidgetType.current) 0.76f else 0.66f)
    val accent = Widgets.accent(st, w)
    val tr by com.glasslauncher.tv.data.NowPlaying.track.collectAsState()
    val t = tr
    val tall = w.size == "l" || w.size == "xl"
    val art = remember(t?.art) { t?.art?.asImageBitmap() }
    // (The buttons as big as the room beside the artwork lets them be: in the row above the dock the third was cut.)
    val btn = remember { androidx.compose.runtime.mutableFloatStateOf(34f) }
    @Composable fun Btn(i: Int, glyph: String, act: () -> Unit) {
        var lit by remember { mutableStateOf(false) }
        Box(Modifier.size((btn.floatValue * s).dp).clip(RoundedCornerShape(50)).background(if (lit) Color.White else ink.copy(alpha = 0.12f))
            .upToHead().focusRequester(reqs.requester(w.id + ":" + i)).onFocusChanged { lit = it.isFocused; if (it.isFocused) onFocus(w.id + ":" + i) }
            .tvPress(onLong = onOptions, onClick = act), contentAlignment = Alignment.Center) {
            Plain(glyph, color = if (lit) Color(0xFF111114) else ink, fontSize = (13 * s).sp, fontWeight = FontWeight.Bold)
        }
    }
    val controls: @Composable () -> Unit = {
        BoxWithConstraints(Modifier.fillMaxWidth()) {
        val room = maxWidth.value / s
        androidx.compose.runtime.SideEffect { btn.floatValue = ((room - 2 * 6f) / 3f).coerceIn(18f, 34f) }
        Row(horizontalArrangement = Arrangement.spacedBy((6 * s).dp), verticalAlignment = Alignment.CenterVertically) {
            if (t == null) Btn(1, "♪") { MusicUi.openFromDock(app) }
            else {
                val N = com.glasslauncher.tv.data.NowPlaying
                Btn(0, "⏮") { N.previous() }
                Btn(1, if (t.playing) "❚❚" else "▶") { N.playPause() }
                Btn(2, "⏭") { N.next() }
            }
        }
        }
    }
    val still = LocalWidgetHome.current
    // The place in the song, once a second (not on the home screen's small one).
    val pos by produceState(0f, t, still) {
        while (true) { val x = t; value = if (x != null && x.duration > 0) (x.positionNow().toFloat() / x.duration).coerceIn(0f, 1f) else 0f; if (still || x?.playing != true) break; delay(1000) }
    }
    val words: @Composable () -> Unit = {
        // The heading with the island's bars beside it while it plays (his ask).
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.weight(1f)) { Head(I18n.tr("Now playing"), accent, s) }
            if (t != null) MusicBars(t.playing && !still, accent, Modifier.size((16 * s).dp, (11 * s).dp))
        }
        if (t == null) Text("Nothing playing", color = ink, fontSize = (12 * s).sp, fontWeight = FontWeight.Medium)
        else {
            WidgetName(t.title, ink, (12 * s).sp, lines = if (tall) 2 else 1)
            Plain(t.artist, color = soft, fontSize = (10 * s).sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            // Its progress, as on the island.
            if (t.duration > 0) {
                Spacer(Modifier.height((5 * s).dp))
                Box(Modifier.fillMaxWidth().height((3 * s).dp).clip(RoundedCornerShape(50)).background(ink.copy(alpha = 0.18f))) {
                    Box(Modifier.fillMaxWidth(pos).fillMaxHeight().clip(RoundedCornerShape(50)).background(ink.copy(alpha = 0.85f)))
                }
            }
        }
    }
    if (tall) Column(Modifier.fillMaxSize()) {
        if (art != null && w.on("art", true)) androidx.compose.foundation.Image(art, null, Modifier.fillMaxWidth().weight(1f).clip(RoundedCornerShape((10 * s).dp)), contentScale = ContentScale.Crop)
        else Spacer(Modifier.weight(1f))
        Spacer(Modifier.height((8 * s).dp)); words(); Spacer(Modifier.height((8 * s).dp)); controls()
    } else Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
        if (art != null && w.on("art", true)) { androidx.compose.foundation.Image(art, null, Modifier.fillMaxHeight().aspectRatio(1f).clip(RoundedCornerShape((10 * s).dp)), contentScale = ContentScale.Crop); Spacer(Modifier.width((10 * s).dp)) }
        Column(Modifier.weight(1f)) { words(); Spacer(Modifier.height((6 * s).dp)); controls() }
    }
}

/** Selectable tiles inside a card (apps, shortcuts), laid out by how many there are and the card's size. */
@Composable
private fun <T> TileGrid(w: Widget, s: Float, items: List<T>, reqs: HashMap<String, FocusRequester>, key: (Int) -> String, onFocus: (String) -> Unit,
                         onLong: () -> Unit, onClick: (T) -> Unit, empty: String, tile: @Composable (T, Boolean) -> Unit) {
    val (cols, rows) = when (w.size) { "t" -> 1 to 1; "s" -> 2 to 2; "m" -> 4 to 2; "l" -> 4 to 4; else -> 6 to 4 }
    val shown = items.take(cols * rows)
    if (shown.isEmpty()) {
        var lit by remember { mutableStateOf(false) }
        Box(Modifier.fillMaxSize().clip(RoundedCornerShape((10 * s).dp)).background(Color.White.copy(alpha = if (lit) 0.25f else 0.06f))
            .upToHead().focusRequester(reqs.requester(key(0))).onFocusChanged { lit = it.isFocused; if (it.isFocused) onFocus(key(0)) }.tvPress(onLong = onLong, onClick = onLong),
            contentAlignment = Alignment.Center) { Text(empty, color = Color.White.copy(alpha = 0.8f), fontSize = (10 * s).sp, textAlign = TextAlign.Center) }
    }
    // (Two fill the card rather than standing in a corner of a grid.)
    val c = minOf(cols, shown.size).coerceAtLeast(1)
    val r = ((shown.size + c - 1) / c).coerceAtMost(rows)
    // (The empty card or the tiles: one branch or the other, no early exit among composables.)
    if (shown.isNotEmpty()) Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy((8 * s).dp)) {
        for (row in 0 until r) Row(Modifier.fillMaxWidth().weight(1f), horizontalArrangement = Arrangement.spacedBy((8 * s).dp)) {
            for (col in 0 until c) {
                val i = row * c + col
                val it = shown.getOrNull(i)
                // (An empty place keeps its room; never a `continue` among composables.)
                if (it == null) Spacer(Modifier.weight(1f)) else androidx.compose.runtime.key(i) {
                var lit by remember { mutableStateOf(false) }
                val k by androidx.compose.animation.core.animateFloatAsState(if (lit) 1.08f else 1f, androidx.compose.animation.core.tween(140), label = "tz")
                Box(Modifier.weight(1f).fillMaxHeight().graphicsLayer { scaleX = k; scaleY = k }.clip(RoundedCornerShape((10 * s).dp))
                    .background(Color.White.copy(alpha = if (lit) 0.22f else 0.07f))
                    .border(if (lit) (2f * s).dp else 0.dp, Color.White, RoundedCornerShape((10 * s).dp))
                    .upToHead(row == 0).focusRequester(reqs.requester(key(i))).onFocusChanged { f -> lit = f.isFocused; if (f.isFocused) onFocus(key(i)) }
                    .tvPress(onLong = onLong, onClick = { onClick(it) }), contentAlignment = Alignment.Center) { tile(it, lit) }
                }
            }
        }
    }
}

@Composable
internal fun AppsBody(app: GlassApp, w: Widget, s: Float, reqs: HashMap<String, FocusRequester>, onOptions: () -> Unit, onFocus: (String) -> Unit, close: () -> Unit) {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val pkgs = w.o("apps", "").split(',').filter { it.isNotBlank() }
    val all = app.apps.ordered(includeHidden = true)
    val entries = pkgs.mapNotNull { p -> all.firstOrNull { it.pkg == p } }
    TileGrid(w, s, entries, reqs, { w.id + ":" + it }, onFocus, onOptions, { e -> close(); AppLock.open(app, ctx, e) },
        "Hold OK to choose apps") { e, _ ->
        val art by produceState(app.apps.cachedArtwork(e), e.pkg) { value = app.apps.artwork(e) }
        val a = art
        if (a != null) androidx.compose.foundation.Image(a.bmp, e.label, Modifier.fillMaxSize().padding((6 * s).dp), contentScale = ContentScale.Fit)
        else Plain(e.label, color = Color.White, fontSize = (10 * s).sp, maxLines = 2, textAlign = TextAlign.Center)
    }
}

/** What a widget shows, by its kind and size. */
@Composable
internal fun WidgetBody(app: GlassApp, w0: Widget, s: Float) {
    // The analog clock: the clock with its hands (no early exit among composables).
    val w = if (w0.kind == "analog") w0.copy(kind = "clock", opts = mapOf("sec" to "1") + w0.opts + ("face" to "analog")) else w0
    val st = app.settings
    val ink = LocalWidgetInk.current
    // (Brighter with the new lettering: at 0.66 the second line read faint on light glass.)
    val soft = ink.copy(alpha = if (LocalWidgetSolid.current) 0.86f else if (LocalWidgetType.current) 0.76f else 0.66f)
    val tall = w.size == "l" || w.size == "xl"
    val accent = Widgets.accent(st, w)
    val sh = if (ink == Color.White) InkShadow else null
    // (Each second with seconds on: the hand of the analog clock moves 4 times a second, smoothly.)
    // (The hands' seconds are read only while drawing (below): composing the clock 4 times a second cost the main thread.)
    val tick = if (w.kind == "clock" && w.on("sec", false) && w.o("face", "digital") != "analog") 1000L else 15_000L
    val now by produceState(System.currentTimeMillis(), tick) { while (true) { value = System.currentTimeMillis(); delay(tick - System.currentTimeMillis() % tick) } }
    val loc = I18n.dateLocale
    when (w.kind) {
        "clock" -> {
            val zone = w.o("zone", "").takeIf { it.isNotBlank() }?.let { runCatching { java.util.TimeZone.getTimeZone(it) }.getOrNull() } ?: java.util.TimeZone.getDefault()
            val cal = java.util.Calendar.getInstance(zone).apply { timeInMillis = now }
            val h24 = when (w.o("h24", "")) { "1" -> true; "0" -> false; else -> st.clock24h }
            val city = Widgets.CITIES.firstOrNull { it.first == w.o("zone", "") && it.first.isNotBlank() }?.second
            val handsNow = remember { androidx.compose.runtime.mutableLongStateOf(System.currentTimeMillis()) }
            val stillHere = LocalWidgetStill.current
            if (w.o("face", "digital") == "analog" && w.on("sec", false) && !stillHere) LaunchedEffect(Unit) { while (true) { handsNow.longValue = System.currentTimeMillis(); delay(250) } }
            if (w.o("face", "digital") == "analog") Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
                Canvas(Modifier.fillMaxHeight().aspectRatio(1f)) {
                    val cal = java.util.Calendar.getInstance(zone).apply { timeInMillis = if (w.on("sec", false) && !stillHere) handsNow.longValue else now }
                    val r = size.minDimension / 2f; val c = center
                    drawCircle(ink.copy(alpha = 0.10f), r)
                    for (i in 0 until 12) { val a = Math.toRadians(i * 30.0 - 90); val o = if (i % 3 == 0) 0.76f else 0.84f
                        drawLine(ink, Offset(c.x + (r * o * Math.cos(a)).toFloat(), c.y + (r * o * Math.sin(a)).toFloat()), Offset(c.x + (r * 0.92f * Math.cos(a)).toFloat(), c.y + (r * 0.92f * Math.sin(a)).toFloat()), r * if (i % 3 == 0) 0.05f else 0.025f, StrokeCap.Round) }
                    val m = cal.get(java.util.Calendar.MINUTE); val hh = cal.get(java.util.Calendar.HOUR) + m / 60f
                    fun hand(deg: Double, len: Float, wd: Float, col: Color) { val a = Math.toRadians(deg - 90); drawLine(col, c, Offset(c.x + (r * len * Math.cos(a)).toFloat(), c.y + (r * len * Math.sin(a)).toFloat()), r * wd, StrokeCap.Round) }
                    hand(hh * 30.0, 0.5f, 0.07f, ink); hand(m * 6.0, 0.74f, 0.05f, ink)
                    if (w.on("sec", false)) hand((cal.get(java.util.Calendar.SECOND) + cal.get(java.util.Calendar.MILLISECOND) / 1000.0) * 6.0, 0.82f, 0.018f, accent)
                    drawCircle(accent, r * 0.05f)
                }
                if (w.size == "m") Column(Modifier.weight(1f).padding(start = (12 * s).dp)) {
                    Head(city ?: I18n.tr("Clock"), accent, s)
                    if (w.on("date", true)) Plain(com.glasslauncher.tv.data.I18n.date("EEEE, d MMMM", cal.time, zone), color = soft, fontSize = (10 * s).sp)
                }
            } else Fit {
                Column {
                    if (w.size != "t") Head(city ?: I18n.tr("Clock"), accent, s)
                    // The colon between the hours and the minutes goes on and off every second (his ask; still on the home screen).
                    val still = LocalWidgetStill.current
                    val blink by produceState(true, still) { if (still) return@produceState; while (true) { delay(1000 - System.currentTimeMillis() % 1000); value = (System.currentTimeMillis() / 1000) % 2 == 0L } }
                    val fmt = java.text.SimpleDateFormat(if (h24) "HH" else "h", java.util.Locale.ENGLISH).apply { timeZone = zone }
                    val rest = java.text.SimpleDateFormat("mm" + if (w.on("sec", false)) ":ss" else "", java.util.Locale.ENGLISH).apply { timeZone = zone }
                    Row {
                        val big = (34 * s).sp
                        Plain(fmt.format(cal.time), color = ink, fontSize = big, fontWeight = FontWeight.Light, maxLines = 1, style = TextStyle(shadow = sh))
                        Plain(":", color = ink.copy(alpha = if (blink) 1f else 0.15f), fontSize = big, fontWeight = FontWeight.Light, maxLines = 1, style = TextStyle(shadow = sh))
                        Plain(rest.format(cal.time), color = ink, fontSize = big, fontWeight = FontWeight.Light, maxLines = 1, style = TextStyle(shadow = sh))
                    }
                    if (w.on("date", true) && w.size != "t") Plain(com.glasslauncher.tv.data.I18n.date("EEEE, d MMMM", cal.time, zone), color = soft, fontSize = (9.5f * s).sp, maxLines = 1)
                }
            }
        }
        "date" -> Fit {
            Column(horizontalAlignment = if (w.size == "t") Alignment.CenterHorizontally else Alignment.Start) {
                val d = java.util.Date(now)
                Head(java.text.SimpleDateFormat(if (w.size == "t") "EEE" else "EEEE", loc).format(d), accent, s)
                // (The day's number in an orange red, like a calendar's today, his ask.)
                Plain(java.text.SimpleDateFormat("d", loc).format(d), color = Color(0xFFFF5B3A), fontSize = (40 * s).sp, fontWeight = FontWeight.Light, style = TextStyle(shadow = sh))
                if (w.size != "t") Plain(com.glasslauncher.tv.data.I18n.date("MMMM yyyy", d), color = soft, fontSize = (9.5f * s).sp, maxLines = 1)
                if (w.on("week", true) && w.size != "t") Plain(I18n.tr("Week") + " " + java.util.Calendar.getInstance().apply { minimalDaysInFirstWeek = 4; firstDayOfWeek = java.util.Calendar.MONDAY; timeInMillis = now }.get(java.util.Calendar.WEEK_OF_YEAR), color = soft, fontSize = (9 * s).sp)
            }
        }
        "calendar" -> CalendarBody(w, s, now, ink, soft, accent, loc)
        "weather" -> {
            val wx by app.weather.now.collectAsState()
            val x = wx
            if (x == null) Text("No weather yet: Settings → Look, menu & widgets → the weather's city", color = soft, fontSize = (9.5f * s).sp, modifier = Modifier.padding((12 * s).dp))
            else Box(Modifier.fillMaxSize()) {
              // The sky moving behind it: sun and its rays, clouds drifting, rain or snow falling, a storm's flash (his ask).
              // (Kept inside the card: the sun and the clouds were drawn past its edge, his photo.)
              if (!LocalWidgetStill.current) WeatherScene(x.icon, Modifier.matchParentSize().clip(RoundedCornerShape((10 * s).dp)))
              Box(Modifier.fillMaxSize().padding((13 * s).dp)) { Fit {
                fun t(c: Double) = if (c.isNaN()) "–" else ((if (st.weatherF) c * 9 / 5 + 32 else c).roundToInt().toString() + "°")
                if (w.size == "s") Column {
                    Plain(x.city, color = ink, fontSize = (10 * s).sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                    Plain(x.temp(st.weatherF), color = ink, fontSize = (34 * s).sp, fontWeight = FontWeight.Light, style = TextStyle(shadow = sh))
                    Text(x.condition, color = soft, fontSize = (9 * s).sp, fontWeight = FontWeight.Medium, maxLines = 1)
                } else if (w.size == "m" && w.on("days", true) && x.days.isNotEmpty()) Column {
                    // Wide (his ask): today on top, the next five days across the bottom, like Apple's forecast. The top
                    // right stays free for the sky's sun or moon (beside the days it sat on one of them).
                    Row(verticalAlignment = Alignment.Bottom) {
                        Column {
                            Plain(x.city, color = ink, fontSize = (11 * s).sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                            Plain(x.temp(st.weatherF), color = ink, fontSize = (30 * s).sp, fontWeight = FontWeight.Light, style = TextStyle(shadow = sh))
                        }
                        Spacer(Modifier.width((12 * s).dp))
                        Column(Modifier.padding(bottom = (5 * s).dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                WeatherIcon(x.icon, Modifier.size((12 * s).dp), ink); Spacer(Modifier.width((4 * s).dp))
                                Text(x.condition, color = ink, fontSize = (9.5f * s).sp, fontWeight = FontWeight.Medium, maxLines = 1)
                            }
                            if (!x.hiC.isNaN()) Plain(highLow(t(x.hiC), t(x.loC)), color = soft, fontSize = (9.5f * s).sp)
                        }
                    }
                    Spacer(Modifier.height((8 * s).dp))
                    // (Arabic and Persian read the days from the right: a Reddit report.)
                    DaysRow { Row(horizontalArrangement = Arrangement.spacedBy((16 * s).dp), verticalAlignment = Alignment.CenterVertically) {
                        x.days.take(5).forEach { d ->
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Plain(d.date.dayOfWeek.getDisplayName(java.time.format.TextStyle.SHORT, I18n.dateLocale), color = soft, fontSize = (9.5f * s).sp, fontWeight = FontWeight.Medium, maxLines = 1)
                                Spacer(Modifier.height((3 * s).dp))
                                WeatherIcon(d.icon, Modifier.size((15 * s).dp), ink)
                                Spacer(Modifier.height((3 * s).dp))
                                Row(verticalAlignment = Alignment.Bottom) {
                                    Plain(t(d.hiC), color = ink, fontSize = (10.5f * s).sp, fontWeight = FontWeight.SemiBold)
                                    Spacer(Modifier.width((3 * s).dp))
                                    Plain(t(d.loC), color = soft, fontSize = (9.5f * s).sp)
                                }
                            }
                        }
                    } }
                } else Column {
                    // Like Apple's: the place first, the big temperature, the sky, today's high and low.
                    Plain(x.city, color = ink, fontSize = (11 * s).sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                    Plain(x.temp(st.weatherF), color = ink, fontSize = (36 * s).sp, fontWeight = FontWeight.Light, style = TextStyle(shadow = sh))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        WeatherIcon(x.icon, Modifier.size((13 * s).dp), ink); Spacer(Modifier.width((4 * s).dp))
                        Text(x.condition, color = ink, fontSize = (9.5f * s).sp, fontWeight = FontWeight.Medium, maxLines = 1)
                    }
                    if (!x.hiC.isNaN()) Plain(highLow(t(x.hiC), t(x.loC)), color = soft, fontSize = (9.5f * s).sp)
                    if (tall && w.on("more", true)) {
                        Spacer(Modifier.height((8 * s).dp))
                        if (!x.feelsC.isNaN()) Plain(I18n.tr("Feels like") + " " + t(x.feelsC), color = soft, fontSize = (9.5f * s).sp)
                        if (x.humidity >= 0) Plain(I18n.tr("Humidity") + " ${x.humidity}%", color = soft, fontSize = (9.5f * s).sp)
                        if (!x.windKmh.isNaN()) Plain(I18n.tr("Wind") + " " + I18n.tr("${x.windKmh.roundToInt()} km/h"), color = soft, fontSize = (9.5f * s).sp)
                    }
                    // The next five days (EB, #73): the day's name, its sky, high and low, in a row.
                    if (tall && w.on("days", true) && x.days.isNotEmpty()) {
                        Spacer(Modifier.height((10 * s).dp))
                        DaysRow { Row(horizontalArrangement = Arrangement.spacedBy((10 * s).dp)) {
                            x.days.take(5).forEach { d ->
                                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                    Plain(d.date.dayOfWeek.getDisplayName(java.time.format.TextStyle.SHORT, I18n.dateLocale), color = soft, fontSize = (9 * s).sp, fontWeight = FontWeight.Medium)
                                    Spacer(Modifier.height((3 * s).dp))
                                    WeatherIcon(d.icon, Modifier.size((15 * s).dp), ink)
                                    Spacer(Modifier.height((3 * s).dp))
                                    Plain(t(d.hiC), color = ink, fontSize = (10 * s).sp, fontWeight = FontWeight.SemiBold)
                                    Plain(t(d.loC), color = soft, fontSize = (9 * s).sp)
                                }
                            }
                        } }
                    }
                }
              } }
            }
        }
        "music" -> {
            val tr by com.glasslauncher.tv.data.NowPlaying.track.collectAsState()
            val t = tr
            if (t == null) Fit { Column { Head(I18n.tr("Now playing"), accent, s); Text("Nothing playing", color = ink, fontSize = (12 * s).sp, fontWeight = FontWeight.Medium) } }
            else {
                val art = remember(t.art) { t.art?.asImageBitmap() }
                val content: @Composable () -> Unit = {
                    Head(I18n.tr("Now playing"), accent, s)
                    WidgetName(t.title, ink, (12 * s).sp, lines = 2)
                    Plain(t.artist, color = soft, fontSize = (10 * s).sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(if (t.playing) "▶ Playing · OK pauses" else "❚❚ Paused · OK plays", color = soft, fontSize = (8.5f * s).sp)
                }
                if (tall) Column(Modifier.fillMaxSize()) {
                    if (art != null && w.on("art", true)) androidx.compose.foundation.Image(art, null, Modifier.fillMaxWidth().weight(1f).clip(RoundedCornerShape((10 * s).dp)), contentScale = ContentScale.Crop)
                    Spacer(Modifier.height((8 * s).dp)); content()
                } else Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
                    if (art != null && w.on("art", true)) { androidx.compose.foundation.Image(art, null, Modifier.fillMaxHeight().aspectRatio(1f).clip(RoundedCornerShape((12 * s).dp)), contentScale = ContentScale.Crop); Spacer(Modifier.width((10 * s).dp)) }
                    Column(Modifier.weight(1f)) { content() }
                }
            }
        }
        "system" -> SystemBody(app, w, s, ink, soft, accent)
        in NET_KINDS -> NetBody(app, w, s, ink, soft, accent)
        "prayer" -> PrayerBody(app, w, s, ink, soft, accent, now)
        "matches" -> MatchesBody(app, w, s, ink, soft, accent)
        "daily" -> DailyBody(app, w, s, ink, soft, accent)
        "news" -> NewsBody(app, w, s, ink, soft, accent)
        "photos" -> PhotoFrameBody(app, w, s, ink, soft)
        "stocks" -> StocksBody(app, w, s, ink, soft, accent)
        "ai" -> AiBody(app, w, s, ink, soft, accent)
        "countdown" -> Fit {
            Column {
                val date = runCatching { java.time.LocalDate.parse(w.o("date", "")) }.getOrNull()
                if (date == null) { Head(I18n.tr("Countdown"), accent, s); Text("OK: choose its date", color = ink, fontSize = (11 * s).sp) }
                else {
                    val days = java.time.temporal.ChronoUnit.DAYS.between(java.time.LocalDate.now(), date)
                    if (w.size != "t") Head(w.o("title", "").ifBlank { date.toString() }, accent, s)
                    Plain(if (days >= 0) "$days" else "0", color = ink, fontSize = (38 * s).sp, fontWeight = FontWeight.Light, style = TextStyle(shadow = sh))
                    if (w.size != "t") Text(if (days == 0L) "Today" else if (days < 0) "Passed" else if (days == 1L) "day left" else "days left", color = soft, fontSize = (10 * s).sp, fontWeight = FontWeight.SemiBold)
                }
            }
        }
        "note" -> Column(Modifier.fillMaxSize()) {
            Head(I18n.tr("Note"), accent, s)
            Spacer(Modifier.height((4 * s).dp))
            // (A note with no words of its own (pinned on the home screen, in the row) shows the board's note, his ask:
            // written once, seen everywhere.)
            val txt = w.o("text", "").ifBlank { Widgets.list(st).firstOrNull { it.kind == "note" && it.o("text", "").isNotBlank() }?.o("text", "").orEmpty() }
            if (txt.isBlank()) Text("OK: write a note", color = soft, fontSize = (10 * s).sp)
            else Plain(txt, color = ink, fontSize = ((when (w.o("big", "m")) { "s" -> 10; "l" -> 18; else -> 13 }) * s).sp, lineHeight = ((when (w.o("big", "m")) { "s" -> 13; "l" -> 23; else -> 17 }) * s).sp,
                overflow = TextOverflow.Ellipsis, style = TextStyle(shadow = sh))
        }
        "background" -> BackgroundBody(app, w, s)
        "shortcut" -> if (w.o("act", "").startsWith("ha:")) HaBody(app, w, s, ink, soft)
            else if (w.o("act", "").startsWith("haroom:")) HaRoomBody(app, w, s, ink, soft)
            else if (w.o("act", "").startsWith("habatt:")) HaBattBody(app, w, s, ink, soft)
            else if (w.o("act", "").startsWith("hascenes:")) HaScenesBody(app, w, s, ink, soft)
            else if (w.o("act", "").startsWith("hue:")) HueBody(app, w, s, ink, soft) else Fit(max = 1.6f) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                // (The menu's line icons where there is one: the remote buttons' pictures stand on a dark box.)
                val a = w.o("act", "")
                val line = when { a == "cameras" || a == "multiview" || a == "corner" -> "camera"; a == "sleep" -> "sleep"; a == "search" -> "search"; a == "recents" -> "recents"
                    a == "inputs" -> "inputs"; a == "folder" -> "widgets"; else -> null }
                if (line != null) Canvas(Modifier.size((34 * s).dp)) { menuGlyph(line, ink) } else Glyph(shortcutArt(a), (40 * s).dp)
                // (Tiny: the icon alone.)
                if (w.size != "t") { Spacer(Modifier.height((6 * s).dp)); Text(w.o("label", "—"), color = ink, fontSize = (11 * s).sp, fontWeight = FontWeight.SemiBold, maxLines = 1) }
            }
        }
        in Widgets.GAMES -> GamePreview(w, s, ink, soft, accent)
    }
}

/** TV info: the processor, memory, storage, Glassio's own memory, the network, the TV, how long it has been on. */
@Composable
private fun SystemBody(app: GlassApp, w: Widget, s: Float, ink: Color, soft: Color, accent: Color) {
    // (Small on the home screen: once a minute and without the processor's reading (a TV shell each time).)
    val still = LocalWidgetHome.current
    val cpu = w.on("cpu", true) && !still && com.glasslauncher.tv.data.LocalShell.worked(app)
    val snap by produceState(com.glasslauncher.tv.data.SystemInfo.latest, cpu, still) {
        while (true) { value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { com.glasslauncher.tv.data.SystemInfo.read(app, cpu) }; delay(if (still) 60_000 else 5_000) }
    }
    val y = snap
    val gb = com.glasslauncher.tv.data.SystemInfo::gb
    val net = remember { runCatching { val cm = app.getSystemService(android.net.ConnectivityManager::class.java); val c = cm.getNetworkCapabilities(cm.activeNetwork)
        when { c == null -> "Offline"; c.hasTransport(android.net.NetworkCapabilities.TRANSPORT_ETHERNET) -> "Ethernet"; c.hasTransport(android.net.NetworkCapabilities.TRANSPORT_WIFI) -> "Wi-Fi"; else -> "Network" } }.getOrDefault("") }
    val dm = app.resources.displayMetrics
    val up = android.os.SystemClock.elapsedRealtime() / 60_000
    val lines = when (w.size) { "s" -> 2; "m" -> 3; else -> 9 }
    // Small: the two numbers alone, big (as a list it shrank until it couldn't be read, his photo).
    if (w.size == "s" && y != null) Fit { Column {
        Head("TV", accent, s)
        if (y.cpu >= 0) Row(verticalAlignment = Alignment.Bottom) { Plain("${y.cpu}%", color = ink, fontSize = (24 * s).sp, fontWeight = FontWeight.Light); Spacer(Modifier.width((5 * s).dp)); Text("Processor", color = soft, fontSize = (8.5f * s).sp, modifier = Modifier.padding(bottom = (4 * s).dp)) }
        Row(verticalAlignment = Alignment.Bottom) { Plain("${if (y.ramTotal > 0) y.ramUsed * 100 / y.ramTotal else 0}%", color = ink, fontSize = (24 * s).sp, fontWeight = FontWeight.Light); Spacer(Modifier.width((5 * s).dp)); Text("Memory", color = soft, fontSize = (8.5f * s).sp, modifier = Modifier.padding(bottom = (4 * s).dp)) }
    } }
    // (No early exits among composables: one branch or the other.)
    else Fit(max = 1.8f) {
        Column(Modifier.width((210 * s).dp)) {
            Head("TV · " + android.os.Build.MODEL, accent, s)
            if (y == null) Text("Reading…", color = soft, fontSize = (9 * s).sp)
            else {
            var n = 0
            fun more() = n++ < lines
            if (y.cpu >= 0 && more()) Meter(I18n.tr("Processor"), y.cpu.toLong(), 100, "${y.cpu}%" + if (y.tempC > 0) " · ${y.tempC}°" else "", s, ink, soft, accent)
            if (more()) Meter("RAM", y.ramUsed, y.ramTotal, "${gb(y.ramUsed)} / ${gb(y.ramTotal)}", s, ink, soft, accent)
            if (more()) Meter(I18n.tr("Storage"), y.storeUsed, y.storeTotal, "${gb(y.storeUsed)} / ${gb(y.storeTotal)}", s, ink, soft, accent)
            com.glasslauncher.tv.data.Health.memory.peekFirst()?.let { m -> if (more()) Line2("Glassio", "${m.pssMb} MB", s, ink, soft) }
            if (y.ip.isNotBlank() && more()) Line2(net.ifBlank { "IP" }, y.ip, s, ink, soft)
            if (y.gpu.isNotBlank() && more()) Line2("GPU", y.gpu, s, ink, soft)
            if (more()) Line2("Android", android.os.Build.VERSION.RELEASE + " · " + dm.widthPixels + "×" + dm.heightPixels, s, ink, soft)
            if (more()) Line2(I18n.tr("On for"), (if (up >= 1440) listOf("${up / 1440} d", "${up % 1440 / 60} h") else listOf("${up / 60} h", "${up % 60} min")).joinToString(" ") { I18n.tr(it) }, s, ink, soft)
            }
        }
    }
}

@Composable
private fun Line2(name: String, value: String, s: Float, ink: Color, soft: Color) {
    Row(Modifier.fillMaxWidth().padding(top = (4 * s).dp)) { Plain(name, color = soft, fontSize = (9 * s).sp, modifier = Modifier.weight(1f)); Plain(value, color = ink, fontSize = (9 * s).sp, maxLines = 1) }
}

@Composable
private fun Meter(name: String, used: Long, total: Long, value: String, s: Float, ink: Color, soft: Color, accent: Color) {
    Column(Modifier.fillMaxWidth().padding(top = (5 * s).dp)) {
        Row(Modifier.fillMaxWidth()) { Plain(name, color = soft, fontSize = (9 * s).sp, modifier = Modifier.weight(1f)); Plain(value, color = ink, fontSize = (9 * s).sp) }
        Spacer(Modifier.height((2 * s).dp))
        Box(Modifier.fillMaxWidth().height((5 * s).dp).clip(RoundedCornerShape(50)).background(ink.copy(alpha = 0.15f))) {
            Box(Modifier.fillMaxWidth(if (total > 0) (used.toFloat() / total).coerceIn(0f, 1f) else 0f).height((5 * s).dp).clip(RoundedCornerShape(50)).background(accent))
        }
    }
}

@Composable
private fun CalendarBody(w: Widget, s: Float, now: Long, ink: Color, soft: Color, accent: Color, loc: java.util.Locale) {
    val first = when (w.o("start", "mon")) { "sun" -> java.time.DayOfWeek.SUNDAY; "sat" -> java.time.DayOfWeek.SATURDAY; else -> java.time.DayOfWeek.MONDAY }
    val today = java.time.Instant.ofEpochMilli(now).atZone(java.time.ZoneId.systemDefault()).toLocalDate()
    val month = today.withDayOfMonth(1)
    val lead = ((month.dayOfWeek.value - first.value) + 7) % 7
    val days = month.lengthOfMonth()
    val weeks = w.on("weeks", false)
    val rowsN = (lead + days + 6) / 7
    Column(Modifier.fillMaxSize()) {
        // Like Apple's: the month in its colour, in capitals.
        Head(month.month.getDisplayName(java.time.format.TextStyle.FULL, loc) + " " + month.year, accent, s)
        Spacer(Modifier.height((4 * s).dp))
        val names = (0 until 7).map { first.plus(it.toLong()).getDisplayName(java.time.format.TextStyle.NARROW, loc) }
        BoxWithConstraints(Modifier.fillMaxWidth().weight(1f)) {
            val cols = if (weeks) 8 else 7
            // (As tall as the month's weeks need: no empty band under a month of five weeks.)
            val cw = maxWidth / cols; val ch = maxHeight / (rowsN + 1)
            val fs = (minOf(cw.value, ch.value) * 0.46f).sp
            Column {
                Row { if (weeks) Spacer(Modifier.width(cw)); names.forEach { Box(Modifier.size(cw, ch), contentAlignment = Alignment.Center) { Plain(it, color = soft, fontSize = fs * 0.85f, fontWeight = FontWeight.SemiBold) } } }
                for (r in 0 until rowsN) {
                    val start = r * 7 - lead + 1
                    Row {
                        if (weeks) Box(Modifier.size(cw, ch), contentAlignment = Alignment.Center) {
                            Plain("${month.plusDays((start - 1).coerceAtLeast(0).toLong()).get(java.time.temporal.IsoFields.WEEK_OF_WEEK_BASED_YEAR)}", color = soft.copy(alpha = 0.45f), fontSize = fs * 0.8f)
                        }
                        for (c in 0 until 7) {
                            val d = start + c
                            Box(Modifier.size(cw, ch), contentAlignment = Alignment.Center) {
                                if (d in 1..days) {
                                    val isToday = d == today.dayOfMonth
                                    if (isToday) Box(Modifier.size(minOf(cw, ch) * 0.86f).clip(RoundedCornerShape(50)).background(accent))
                                    Plain("$d", color = if (isToday) (if (Widgets.lum(accent) > 0.6f) Color(0xFF111114) else Color.White) else ink, fontSize = fs, fontWeight = if (isToday) FontWeight.Bold else FontWeight.Medium)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

/** What is behind the home screen: the carousel's slide, the photo, the picture or the video; and what comes next. */
@Composable
private fun BackgroundBody(app: GlassApp, w: Widget, s: Float) {
    val st = app.settings
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val photo = com.glasslauncher.tv.data.Photos.current.value
    val item = CustomBackground.nowItem
    // The carousel's titles in turn, every few seconds, by itself (his ask); the carousel itself stays where it is.
    val all = HeroNow.items.value
    // (The carousel's titles also over your own picture or video: the carousel is there, behind it, his ask.)
    val car = st.bgMode == "carousel" || all.isNotEmpty()
    val turn = w.on("turn", true) && car && all.size > 1
    var at by remember { mutableIntStateOf(-1) }
    LaunchedEffect(turn, all) {
        if (!turn) { at = -1; return@LaunchedEffect }
        if (at !in all.indices) at = all.indexOfFirst { it.key == HeroNow.item.value?.key }.coerceAtLeast(0)
        while (true) { delay((w.o("every", "8").toIntOrNull() ?: 8).coerceIn(3, 60) * 1000L); at = (at + 1).mod(all.size) }
    }
    val slide = if (turn && at in all.indices) all[at] else HeroNow.item.value
    androidx.compose.runtime.SideEffect { HeroNow.shown.value = slide }
    val pic = when (if (car) "carousel" else st.bgMode) {
        "carousel" -> slide?.background
        "photos" -> photo?.url
        else -> remember(item, st.bgMode, CustomBackground.frameRev.intValue) { CustomBackground.still(ctx, st) }
    }
    val name = when (if (car) "carousel" else st.bgMode) {
        "carousel" -> slide?.name.orEmpty()
        "photos" -> photo?.title.orEmpty()
        "aerial", "video" -> item?.let { CustomBackground.aerialTitles[it] }?.takeIf { it.isNotBlank() } ?: item?.let { videoName(it) }.orEmpty()
        else -> I18n.tr("My picture")
    }
    val next = if (!w.on("next", true)) null else if (car) (if (turn && at in all.indices) all[(at + 1).mod(all.size)].name else HeroNow.upNext.value) else CustomBackground.upNext.value
    Box(Modifier.fillMaxSize()) {
        // (One picture fading into the next.)
        androidx.compose.animation.Crossfade(pic, androidx.compose.ui.Modifier.fillMaxSize(), androidx.compose.animation.core.tween(600), label = "bgw") { p ->
            if (p != null) coil3.compose.AsyncImage(model = p, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        }
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.75f)))))
        Column(Modifier.align(Alignment.BottomStart).padding((14 * s).dp)) {
            Text(when (if (car) "carousel" else st.bgMode) { "carousel" -> "On the carousel · OK plays"; "photos" -> "Photo"; "image" -> "My picture"; else -> "Video" }.uppercase(), color = Color.White.copy(alpha = 0.7f), fontSize = (8 * s).sp, fontWeight = FontWeight.Bold)
            WidgetName(name.ifBlank { "—" }, Color.White, (12 * s).sp)
            // The title's rating and year (the carousel's).
            if (car && slide != null) Plain(listOfNotNull(slide.rating.takeIf { it.isNotBlank() }?.let { "★ $it" }, slide.year.takeIf { it.isNotBlank() }).joinToString("  ·  "),
                color = Color.White.copy(alpha = 0.85f), fontSize = (9 * s).sp, fontWeight = FontWeight.Medium)
            if (next != null) Plain(I18n.tr("Up next") + ": " + next, color = Color.White.copy(alpha = 0.75f), fontSize = (9 * s).sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun GamePreview(w: Widget, s: Float, ink: Color, soft: Color, accent: Color) {
    Fit {
        Column(horizontalAlignment = Alignment.Start) {
            Head(I18n.tr("Game"), accent, s)
            Spacer(Modifier.height((4 * s).dp))
            // The game playing itself in small (his ask), ten steps a second.
            val still = LocalWidgetStill.current
            val t by boardTime(still)
            Canvas(Modifier.size((64 * s).dp, (26 * s).dp)) {
                val u = size.height / 3f
                val cols = (size.width / u).toInt().coerceAtLeast(4)
                when (w.kind) {
                    "snake" -> {
                        // Round a loop of the grid's edge: the head ahead, the body behind it.
                        val loop = (0 until cols).map { it to 0 } + (1 until 3).map { cols - 1 to it } + (cols - 2 downTo 0).map { it to 2 } + listOf(0 to 1)
                        val head = (t * 6).toInt()
                        for (k in 0 until 5) { val (x, y) = loop[(head - k).mod(loop.size)]; drawRoundRect(accent.copy(alpha = 1f - k * 0.14f), Offset(x * u, y * u), Size(u * 0.9f, u * 0.9f), CornerRadius(u * 0.3f)) }
                        val (ax, ay) = loop[(head + 6 + (head / loop.size) * 3).mod(loop.size)]
                        drawCircle(Color(0xFFFF6B6B), u * 0.35f, Offset(ax * u + u * 0.45f, ay * u + u * 0.45f))
                    }
                    "2048" -> {
                        // Two tiles slide together and become one, then again.
                        val p = (t % 2f) / 2f
                        val slide = (p / 0.5f).coerceIn(0f, 1f)
                        // (Within the drawing's own width: three places across.)
                        val gap = size.width / 3f; val tw = gap * 0.86f
                        if (p < 0.5f) {
                            drawRoundRect(accent.copy(alpha = 0.5f), Offset(0f, 0f), Size(tw, size.height), CornerRadius(u * 0.6f))
                            drawRoundRect(accent.copy(alpha = 0.5f), Offset(gap * (1 - slide), 0f), Size(tw, size.height), CornerRadius(u * 0.6f))
                        } else { val g = 1f + 0.12f * kotlin.math.sin(((p - 0.5f) / 0.5f) * Math.PI.toFloat())
                            drawRoundRect(accent, Offset(-(tw * (g - 1f)) / 2, -(size.height * (g - 1f)) / 2), Size(tw * g, size.height * g), CornerRadius(u * 0.6f)) }
                        drawRoundRect(accent.copy(alpha = 0.25f), Offset(gap * 2f, 0f), Size(tw, size.height), CornerRadius(u * 0.6f))
                    }
                    "tictactoe" -> {
                        val h = size.height; val c = h / 3f
                        for (k in 1..2) { drawLine(ink.copy(alpha = 0.5f), Offset(k * c, 0f), Offset(k * c, h), 2f); drawLine(ink.copy(alpha = 0.5f), Offset(0f, k * c), Offset(h, k * c), 2f) }
                        // Marks put down one by one, then the board clears.
                        val order = listOf(4, 0, 8, 2, 6, 3, 5)
                        val n = ((t * 1.5f) % (order.size + 3)).toInt().coerceAtMost(order.size)
                        for (k in 0 until n) { val cell = order[k]; val cx = (cell % 3) * c + c / 2; val cy = (cell / 3) * c + c / 2
                            if (k % 2 == 0) drawCircle(accent, c * 0.3f, Offset(cx, cy), style = Stroke(3f))
                            else { val d = c * 0.27f; drawLine(ink, Offset(cx - d, cy - d), Offset(cx + d, cy + d), 3f, StrokeCap.Round); drawLine(ink, Offset(cx - d, cy + d), Offset(cx + d, cy - d), 3f, StrokeCap.Round) } }
                    }
                    "memory" -> for (k in 0 until 4) {
                        val u = size.width / 8.8f
                        // Each card turns over in its turn and back.
                        val ph = ((t * 0.8f - k * 0.5f) % 4f + 4f) % 4f
                        val open = ph < 1f
                        val sx = if (open) kotlin.math.abs(kotlin.math.cos(ph * Math.PI.toFloat())) .coerceAtLeast(0.08f) else 1f
                        val cw = u * 1.8f; val x = k * u * 2.2f
                        drawRoundRect(if (open && ph in 0.5f..1f) accent else ink.copy(alpha = 0.3f), Offset(x + cw * (1 - sx) / 2, 0f), Size(cw * sx, size.height), CornerRadius(u * 0.4f))
                    }
                    "breakout" -> {
                        val bw = size.width / 5f
                        for (k in 0 until 5) drawRoundRect(accent.copy(alpha = 0.5f + k * 0.1f), Offset(k * bw, 0f), Size(bw * 0.9f, u * 0.7f), CornerRadius(u * 0.2f))
                        // The ball bouncing between the bricks and the paddle, the paddle under it.
                        val bx = (kotlin.math.abs(((t * 0.45f) % 2f) - 1f)) * (size.width - u * 0.6f) + u * 0.3f
                        val by = u * 0.9f + (kotlin.math.abs(((t * 1.1f) % 2f) - 1f)) * (size.height - u * 1.5f)
                        drawCircle(ink, u * 0.3f, Offset(bx, by))
                        drawRoundRect(ink, Offset((bx - u * 1.5f).coerceIn(0f, size.width - u * 3f), size.height - u * 0.4f), Size(u * 3f, u * 0.4f), CornerRadius(u * 0.2f))
                    }
                    "pong" -> {
                        // The ball going up and down between two bats that follow it.
                        val bx = (kotlin.math.abs(((t * 0.6f) % 2f) - 1f)) * (size.width - u) + u * 0.5f
                        val by = u * 0.5f + (kotlin.math.abs(((t * 0.9f) % 2f) - 1f)) * (size.height - u)
                        drawRoundRect(accent, Offset((bx - u * 1.4f).coerceIn(0f, size.width - u * 2.8f), 0f), Size(u * 2.8f, u * 0.35f), CornerRadius(u * 0.2f))
                        drawRoundRect(ink, Offset((bx - u * 1.4f).coerceIn(0f, size.width - u * 2.8f), size.height - u * 0.35f), Size(u * 2.8f, u * 0.35f), CornerRadius(u * 0.2f))
                        drawCircle(ink, u * 0.28f, Offset(bx, by))
                    }
                    "tetris" -> {
                        // A block falling onto two rows, the rows clearing.
                        val c = size.height / 6f
                        val cols2 = (size.width / c).toInt()
                        for (x in 0 until cols2) if (x != cols2 / 2) drawRoundRect(accent.copy(alpha = 0.45f), Offset(x * c, size.height - c), Size(c * 0.9f, c * 0.9f), CornerRadius(c * 0.2f))
                        val fall = ((t * 1.2f) % 6f).coerceAtMost(4f)
                        for ((dx, dy) in listOf(0 to 0, 0 to 1, 1 to 1, 0 to 2)) if (fall - 3 + dy >= 0) drawRoundRect(ink, Offset((cols2 / 2 - 1 + dx) * c, (fall - 3 + dy) * c), Size(c * 0.9f, c * 0.9f), CornerRadius(c * 0.2f))
                    }
                }
            }
            Spacer(Modifier.height((6 * s).dp))
            Plain(Widgets.kind(w.kind).name, color = ink, fontSize = (13 * s).sp, fontWeight = FontWeight.SemiBold)
            Plain(I18n.tr("Best") + " " + w.o("best", "0") + " · " + I18n.tr(Widgets.LEVELS.getValue(Widgets.level(w))), color = soft, fontSize = (9 * s).sp)
        }
    }
}

/** A game over the board. The arrows are its own, OK is its own (or plays again once over); Back leaves (the best score is kept). */
@Composable
internal fun WidgetGame(app: GlassApp, w: Widget, s: Float, onExit: () -> Unit) {
    val st = app.settings
    val accent = Widgets.accent(st, w)
    val req = remember { FocusRequester() }
    LaunchedEffect(Unit) { repeat(10) { delay(30); if (runCatching { req.requestFocus() }.getOrDefault(false)) return@LaunchedEffect } }
    var score by remember { mutableIntStateOf(0) }
    var over by remember { mutableStateOf(false) }
    var overAt by remember { androidx.compose.runtime.mutableLongStateOf(0L) }
    var round by remember { mutableIntStateOf(0) }
    fun keepBest() { val b = Widgets.list(st).firstOrNull { it.id == w.id } ?: w; if (score > (b.o("best", "0").toIntOrNull() ?: 0)) Widgets.update(st, b.with("best", "$score")) }
    val moves = remember(round) { kotlinx.coroutines.channels.Channel<Key>(16) }
    // ◀ ▶ held now (-1, 0, 1): Breakout's bat moves smoothly for as long as the key is down (it went step by step).
    val held = remember { intArrayOf(0) }
    val lvl = Widgets.level(w)
    val wide = w.kind == "snake" || w.kind == "breakout" || w.kind == "pong"
    // Every key goes to the game from the activity itself (WidgetsUi.gameKey): the arrows, OK, Back to leave.
    val exit by androidx.compose.runtime.rememberUpdatedState(onExit)
    // (A new round has a new channel: the keys go to the one of now.)
    val movesNow by androidx.compose.runtime.rememberUpdatedState(moves)
    DisposableEffect(Unit) {
        WidgetsUi.gameKey = { e ->
            WidgetsUi.gameKeyAt = android.os.SystemClock.elapsedRealtime()
            val code = e.keyCode
            val down = e.action == android.view.KeyEvent.ACTION_DOWN
            val k = when (code) {
                android.view.KeyEvent.KEYCODE_DPAD_UP -> Key.DirectionUp; android.view.KeyEvent.KEYCODE_DPAD_DOWN -> Key.DirectionDown
                android.view.KeyEvent.KEYCODE_DPAD_LEFT -> Key.DirectionLeft; android.view.KeyEvent.KEYCODE_DPAD_RIGHT -> Key.DirectionRight
                android.view.KeyEvent.KEYCODE_DPAD_CENTER, android.view.KeyEvent.KEYCODE_ENTER, android.view.KeyEvent.KEYCODE_NUMPAD_ENTER -> Key.DirectionCenter
                android.view.KeyEvent.KEYCODE_BACK -> Key.Back
                else -> null
            }
            // (Held ◀ ▶ for the bat: down sets it, its release clears it.)
            if (k == Key.DirectionLeft) held[0] = if (down) -1 else if (held[0] < 0) 0 else held[0]
            if (k == Key.DirectionRight) held[0] = if (down) 1 else if (held[0] > 0) 0 else held[0]
            when {
                k == null -> false
                k == Key.Back -> { if (!down) { keepBest(); exit() }; true }
                !down -> true
                k == Key.DirectionCenter -> { if (e.repeatCount == 0) { if (over) { if (android.os.SystemClock.uptimeMillis() - overAt > 600) { keepBest(); score = 0; over = false; round++ } } else movesNow.trySend(Key.DirectionCenter) }; true }
                else -> { movesNow.trySend(k); true }
            }
        }
        // (Only its own: the board's and the window's games can overlap for a moment; the best score kept when it goes,
        // the window over an app closed by Home or the screen going off.)
        val mine = WidgetsUi.gameKey
        onDispose { if (WidgetsUi.gameKey === mine) WidgetsUi.gameKey = null; keepBest() }
    }
    Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.6f)).focusRequester(req).tapFocusable(), contentAlignment = Alignment.Center) {
        val side = 360f
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Row(Modifier.width((side * (if (wide) 1.6f else 1f) * s).dp), verticalAlignment = Alignment.Bottom) {
                Plain(Widgets.kind(w.kind).name, color = Color.White, fontSize = (20 * s).sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                Plain(I18n.tr("Score") + " $score   " + I18n.tr("Best") + " " + maxOf(score, (Widgets.list(st).firstOrNull { it.id == w.id } ?: w).o("best", "0").toIntOrNull() ?: 0), color = Color.White.copy(alpha = 0.8f), fontSize = (11 * s).sp)
            }
            Spacer(Modifier.height((10 * s).dp))
            Box(Modifier.size(((if (wide) side * 1.6f else side) * s).dp, (side * s).dp).clip(RoundedCornerShape((22 * s).dp)).background(Color(0xFF15161A)), contentAlignment = Alignment.Center) {
                androidx.compose.runtime.key(round) {
                    val onScore: (Int) -> Unit = { score = it }
                    // (OK right after the end waits a moment: the press after Blocks' last drop started a new round unseen.)
                    val onOver: () -> Unit = { over = true; overAt = android.os.SystemClock.uptimeMillis(); keepBest() }
                    when (w.kind) {
                        "snake" -> Snake(w, accent, moves, onScore, onOver)
                        "2048" -> Game2048(s, accent, lvl, moves, onScore, onOver)
                        "tictactoe" -> TicTacToe(s, accent, lvl, moves, onScore, onOver)
                        "memory" -> MemoryGame(s, accent, lvl, moves, onScore, onOver)
                        "breakout" -> Breakout(accent, lvl, held, onScore, onOver)
                        "pong" -> Pong(accent, lvl, held, onScore, onOver)
                        "tetris" -> Blocks(s, accent, lvl, moves, onScore, onOver)
                    }
                }
                if (over) Column(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.6f)), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(if (w.kind == "memory") "Well done" else "Game over", color = Color.White, fontSize = (22 * s).sp, fontWeight = FontWeight.SemiBold)
                    Text("OK plays again · Back leaves", color = Color.White.copy(alpha = 0.75f), fontSize = (10 * s).sp)
                }
            }
            Spacer(Modifier.height((8 * s).dp))
            Text(when (w.kind) { "breakout", "pong" -> "◀ ▶ move the bat · Back leaves"; "tetris" -> "◀ ▶ move · ▲ turns · ▼ down · OK drops · Back leaves"; else -> "The arrows play, OK chooses · Back leaves" }, color = Color.White.copy(alpha = 0.6f), fontSize = (9.5f * s).sp)
        }
    }
}

@Composable
private fun Snake(w: Widget, accent: Color, moves: kotlinx.coroutines.channels.Channel<Key>, onScore: (Int) -> Unit, onOver: () -> Unit) {
    val cols = 32; val rows = 20
    val body = remember { ArrayDeque(listOf(8 to 10, 7 to 10, 6 to 10)) }
    var food by remember { mutableStateOf(20 to 10) }
    var tick by remember { mutableIntStateOf(0) }
    val walls = w.on("walls", false)
    val ms = when (Widgets.level(w)) { "e" -> 160L; "h" -> 80L; "x" -> 55L; else -> 115L }
    LaunchedEffect(Unit) {
        var dx = 1; var dy = 0; var score = 0
        val rnd = java.util.Random()
        while (true) {
            delay(ms)
            // (One turn a step, against the way it last moved: two quick presses turned it back into itself.)
            val mx = dx; val my = dy
            while (true) { val k = moves.tryReceive().getOrNull() ?: break
                val turned = when (k) { Key.DirectionUp -> if (my == 0) { dx = 0; dy = -1; true } else false; Key.DirectionDown -> if (my == 0) { dx = 0; dy = 1; true } else false
                    Key.DirectionLeft -> if (mx == 0) { dx = -1; dy = 0; true } else false; Key.DirectionRight -> if (mx == 0) { dx = 1; dy = 0; true } else false; else -> false }
                if (turned) break }
            val h = body.first()
            var nx = h.first + dx; var ny = h.second + dy
            if (walls && (nx !in 0 until cols || ny !in 0 until rows)) { onOver(); return@LaunchedEffect }
            nx = nx.mod(cols); ny = ny.mod(rows)
            if ((nx to ny) in body) { onOver(); return@LaunchedEffect }
            body.addFirst(nx to ny)
            if ((nx to ny) == food) { score += 10; onScore(score); do { food = rnd.nextInt(cols) to rnd.nextInt(rows) } while (food in body) } else body.removeLast()
            tick++
        }
    }
    Canvas(Modifier.fillMaxSize()) {
        tick
        val u = minOf(size.width / cols, size.height / rows)
        val ox = (size.width - u * cols) / 2f; val oy = (size.height - u * rows) / 2f
        drawCircle(Color(0xFFFF6B6B), u * 0.38f, Offset(ox + food.first * u + u / 2, oy + food.second * u + u / 2))
        body.forEachIndexed { i, (x, y) -> drawRoundRect(if (i == 0) Color.White else accent, Offset(ox + x * u + 1, oy + y * u + 1), Size(u - 2, u - 2), CornerRadius(u * 0.28f)) }
    }
}

@Composable
private fun Game2048(s: Float, accent: Color, lvl: String, moves: kotlinx.coroutines.channels.Channel<Key>, onScore: (Int) -> Unit, onOver: () -> Unit) {
    // (Harder: more 4s come, so the board fills sooner.)
    val four = when (lvl) { "e" -> 0.0; "h" -> 0.25; "x" -> 0.4; else -> 0.1 }
    val grid = remember { IntArray(16).also { g -> repeat(2) { spawn(g, four) } } }
    var rev by remember { mutableIntStateOf(0) }
    LaunchedEffect(Unit) {
        var score = 0
        for (k in moves) {
            if (k == Key.DirectionCenter) continue
            val got = slide(grid, k)
            if (got < 0) continue
            score += got; onScore(score); spawn(grid, four); rev++
            if (!canMove(grid)) { onOver(); return@LaunchedEffect }
        }
    }
    BoxWithConstraints(Modifier.fillMaxSize().padding((10 * s).dp)) {
        rev
        val cell = minOf(maxWidth, maxHeight) / 4
        Column {
            for (r in 0 until 4) Row { for (c in 0 until 4) {
                val v = grid[r * 4 + c]
                val lvl = if (v == 0) 0f else (kotlin.math.ln(v.toFloat()) / kotlin.math.ln(2048f)).coerceIn(0.1f, 1f)
                Box(Modifier.size(cell).padding((4 * s).dp).clip(RoundedCornerShape((8 * s).dp)).background(if (v == 0) Color.White.copy(alpha = 0.06f) else accent.copy(alpha = 0.25f + 0.75f * lvl)), contentAlignment = Alignment.Center) {
                    if (v > 0) Plain("$v", color = Color.White, fontSize = ((if (v >= 1024) 16 else if (v >= 128) 20 else 24) * s).sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
                }
            } }
        }
    }
}

private fun spawn(g: IntArray, four: Double = 0.1) { val free = g.indices.filter { g[it] == 0 }; if (free.isNotEmpty()) g[free.random()] = if (Math.random() < four) 4 else 2 }
private fun canMove(g: IntArray): Boolean {
    if (g.any { it == 0 }) return true
    for (r in 0 until 4) for (c in 0 until 4) { val v = g[r * 4 + c]; if (c < 3 && g[r * 4 + c + 1] == v) return true; if (r < 3 && g[(r + 1) * 4 + c] == v) return true }
    return false
}
/** One move of 2048 towards [k]: the points it made, or -1 when nothing moved. */
internal fun slide(g: IntArray, k: Key): Int {
    var points = 0; var moved = false
    for (line in 0 until 4) {
        val idx = (0 until 4).map { i -> when (k) { Key.DirectionLeft -> line * 4 + i; Key.DirectionRight -> line * 4 + 3 - i; Key.DirectionUp -> i * 4 + line; else -> (3 - i) * 4 + line } }
        val vals = idx.map { g[it] }.filter { it != 0 }.toMutableList()
        val out = ArrayList<Int>()
        var i = 0
        while (i < vals.size) { if (i + 1 < vals.size && vals[i] == vals[i + 1]) { out += vals[i] * 2; points += vals[i] * 2; i += 2 } else { out += vals[i]; i++ } }
        while (out.size < 4) out += 0
        idx.forEachIndexed { j, p -> if (g[p] != out[j]) moved = true; g[p] = out[j] }
    }
    return if (moved) points else -1
}

/** Tic-tac-toe's lines, and who has one (1 you, 2 Glassio, 0 nobody yet). */
private val LINES = listOf(intArrayOf(0, 1, 2), intArrayOf(3, 4, 5), intArrayOf(6, 7, 8), intArrayOf(0, 3, 6), intArrayOf(1, 4, 7), intArrayOf(2, 5, 8), intArrayOf(0, 4, 8), intArrayOf(2, 4, 6))
internal fun winner(b: IntArray): Int = LINES.firstOrNull { l -> b[l[0]] != 0 && b[l[0]] == b[l[1]] && b[l[1]] == b[l[2]] }?.let { b[it[0]] } ?: 0
/** Glassio's move: win, else block, else the middle, a corner, any. */
internal fun glassioMove(b: IntArray, lvl: String = "n"): Int {
    val free = (0 until 9).filter { b[it] == 0 }
    if (free.isEmpty()) return -1
    fun finishing(who: Int) = free.firstOrNull { i -> b.copyOf().also { it[i] = who }.let { winner(it) == who } }
    return when (lvl) {
        // Easy: often a random place, it doesn't always see your line coming.
        "e" -> if (Math.random() < 0.55) free.random() else finishing(2) ?: finishing(1) ?: free.random()
        // Hard and Expert: never loses (it looks at every game to the end); Expert also opens in a corner.
        "h", "x" -> if (lvl == "x" && free.size >= 8 && listOf(0, 2, 6, 8).any { b[it] == 0 } && b[4] != 0) listOf(0, 2, 6, 8).filter { b[it] == 0 }.random() else bestMove(b)
        else -> finishing(2) ?: finishing(1) ?: (if (b[4] == 0) 4 else null) ?: listOf(0, 2, 6, 8).shuffled().firstOrNull { b[it] == 0 } ?: free.random()
    }
}
/** The best place for Glassio (2), every game played to its end (minimax). */
private fun bestMove(b: IntArray): Int {
    fun score(t: IntArray, turn: Int, depth: Int): Int {
        when (winner(t)) { 2 -> return 10 - depth; 1 -> return depth - 10 }
        if (t.none { it == 0 }) return 0
        var best = if (turn == 2) -100 else 100
        for (i in 0 until 9) if (t[i] == 0) { t[i] = turn; val v = score(t, 3 - turn, depth + 1); t[i] = 0; best = if (turn == 2) maxOf(best, v) else minOf(best, v) }
        return best
    }
    var at = -1; var top = -100
    val t = b.copyOf()
    for (i in (0 until 9).shuffled()) if (t[i] == 0) { t[i] = 2; val v = score(t, 1, 1); t[i] = 0; if (v > top) { top = v; at = i } }
    return at
}

@Composable
private fun TicTacToe(s: Float, accent: Color, lvl: String, moves: kotlinx.coroutines.channels.Channel<Key>, onScore: (Int) -> Unit, onOver: () -> Unit) {
    val b = remember { IntArray(9) }
    var cur by remember { mutableIntStateOf(4) }
    var rev by remember { mutableIntStateOf(0) }
    LaunchedEffect(Unit) {
        var wins = 0
        for (k in moves) {
            when (k) {
                Key.DirectionLeft -> if (cur % 3 > 0) cur--
                Key.DirectionRight -> if (cur % 3 < 2) cur++
                Key.DirectionUp -> if (cur > 2) cur -= 3
                Key.DirectionDown -> if (cur < 6) cur += 3
                Key.DirectionCenter -> if (b[cur] == 0) {
                    b[cur] = 1; rev++
                    if (winner(b) == 1) { wins++; onScore(wins * 10); delay(700); b.fill(0); rev++; continue }
                    if (b.none { it == 0 }) { delay(700); b.fill(0); rev++; continue }
                    delay(350)
                    val m = glassioMove(b, lvl); if (m >= 0) b[m] = 2; rev++
                    if (winner(b) == 2) { delay(500); onOver(); return@LaunchedEffect }
                    if (b.none { it == 0 }) { delay(700); b.fill(0); rev++ }
                }
                else -> {}
            }
        }
    }
    Canvas(Modifier.fillMaxSize().padding((28 * s).dp)) {
        rev
        val u = minOf(size.width, size.height) / 3f
        val ox = (size.width - 3 * u) / 2f; val oy = (size.height - 3 * u) / 2f
        for (i in 1..2) { drawLine(Color.White.copy(alpha = 0.3f), Offset(ox + i * u, oy), Offset(ox + i * u, oy + 3 * u), 4f); drawLine(Color.White.copy(alpha = 0.3f), Offset(ox, oy + i * u), Offset(ox + 3 * u, oy + i * u), 4f) }
        drawRoundRect(Color.White.copy(alpha = 0.10f), Offset(ox + (cur % 3) * u + 6, oy + (cur / 3) * u + 6), Size(u - 12, u - 12), CornerRadius(18f))
        for (i in 0 until 9) {
            val c = Offset(ox + (i % 3) * u + u / 2, oy + (i / 3) * u + u / 2); val r = u * 0.28f
            if (b[i] == 1) { drawLine(Color.White, Offset(c.x - r, c.y - r), Offset(c.x + r, c.y + r), 10f, StrokeCap.Round); drawLine(Color.White, Offset(c.x + r, c.y - r), Offset(c.x - r, c.y + r), 10f, StrokeCap.Round) }
            if (b[i] == 2) drawCircle(accent, r, c, style = Stroke(10f))
        }
    }
}

@Composable
private fun MemoryGame(s: Float, accent: Color, lvl: String, moves: kotlinx.coroutines.channels.Channel<Key>, onScore: (Int) -> Unit, onOver: () -> Unit) {
    // More cards at each level: 12, 16, 20, 24.
    val (cols, rows) = when (lvl) { "e" -> 4 to 3; "h" -> 5 to 4; "x" -> 6 to 4; else -> 4 to 4 }
    val n = cols * rows
    val cards = remember { (0 until n / 2).flatMap { listOf(it, it) }.shuffled() }
    val open = remember { BooleanArray(n) }
    val done = remember { BooleanArray(n) }
    var cur by remember { mutableIntStateOf(0) }
    var rev by remember { mutableIntStateOf(0) }
    val colors = listOf(Color(0xFFFF6B6B), Color(0xFFFFB347), Color(0xFFFFE066), Color(0xFF7ED957), Color(0xFF4FC3F7), Color(0xFF9575CD),
        Color(0xFFF06292), Color(0xFFFFFFFF), Color(0xFF26A69A), Color(0xFFA1887F), Color(0xFF5C6BC0), Color(0xFFD4E157))
    // (A shape as well as a colour, so twelve pairs stay apart.)
    LaunchedEffect(Unit) {
        var first = -1; var turns = 0
        for (k in moves) {
            when (k) {
                Key.DirectionLeft -> if (cur % cols > 0) cur--
                Key.DirectionRight -> if (cur % cols < cols - 1) cur++
                Key.DirectionUp -> if (cur >= cols) cur -= cols
                Key.DirectionDown -> if (cur < n - cols) cur += cols
                Key.DirectionCenter -> if (!done[cur] && !open[cur]) {
                    open[cur] = true; rev++
                    if (first < 0) first = cur
                    else {
                        turns++
                        if (cards[first] == cards[cur]) { done[first] = true; done[cur] = true }
                        else { delay(800); open[first] = false; open[cur] = false }
                        first = -1; rev++
                        onScore(maxOf(0, n * 14 - turns * 8))
                        if (done.all { it }) { onOver(); return@LaunchedEffect }
                    }
                }
                else -> {}
            }
        }
    }
    Canvas(Modifier.fillMaxSize().padding((18 * s).dp)) {
        rev
        val u = minOf(size.width / cols, size.height / rows)
        val ox = (size.width - cols * u) / 2f; val oy = (size.height - rows * u) / 2f
        for (i in 0 until n) {
            val o = Offset(ox + (i % cols) * u + 5, oy + (i / cols) * u + 5); val sz = Size(u - 10, u - 10)
            if (open[i] || done[i]) {
                drawRoundRect(Color.White.copy(alpha = if (done[i]) 0.08f else 0.16f), o, sz, CornerRadius(14f))
                val c = Offset(o.x + sz.width / 2, o.y + sz.height / 2); val col = colors[cards[i] % colors.size]; val r = u * 0.22f
                if (cards[i] < colors.size / 2 || cards[i] % 2 == 0) drawCircle(col, r, c) else drawRoundRect(col, Offset(c.x - r, c.y - r), Size(r * 2, r * 2), CornerRadius(r * 0.3f))
            }
            else drawRoundRect(accent.copy(alpha = 0.55f), o, sz, CornerRadius(14f))
            if (i == cur) drawRoundRect(Color.White, o, sz, CornerRadius(14f), style = Stroke(5f))
        }
    }
}

/**
 * Ping pong (EB, #73): your bat at the bottom (◀ ▶ held), Glassio's at the top following the ball at the level's speed.
 * A point each time Glassio misses; over when you miss. The ball speeds up a little with each return.
 */
@Composable
private fun Pong(accent: Color, lvl: String, held: IntArray, onScore: (Int) -> Unit, onOver: () -> Unit) {
    val speed0 = when (lvl) { "e" -> 0.45f; "h" -> 0.75f; "x" -> 0.95f; else -> 0.6f }
    val cpu = when (lvl) { "e" -> 0.35f; "h" -> 0.6f; "x" -> 0.8f; else -> 0.45f }
    val bat = 0.09f
    // Your bat, Glassio's bat, the ball (x, y) and its direction (vx, vy), as shares of the field.
    // (Served towards Glassio first, after a moment: served at you at once, the first point was lost before a key.)
    val f = remember { FloatArray(6).also { it[0] = 0.5f; it[1] = 0.5f; it[2] = 0.5f; it[3] = 0.5f; it[4] = 0.35f; it[5] = -0.9f } }
    var rev by remember { mutableIntStateOf(0) }
    LaunchedEffect(Unit) {
        delay(900)
        var score = 0; var speed = speed0; var last = 0L
        while (true) {
            val now = androidx.compose.runtime.withFrameNanos { it }
            val dt = if (last == 0L) 0f else ((now - last) / 1e9f).coerceAtMost(0.05f)
            last = now
            f[0] = (f[0] + held[0] * 1.2f * dt).coerceIn(bat, 1f - bat)
            // Glassio's bat goes after the ball only while it comes towards it, else back to the middle, no faster than
            // its level lets it. (Following it all the time it was always in place: it practically never missed.)
            val aim = if (f[5] < 0) f[2] else 0.5f
            f[1] = (f[1] + (aim - f[1]).coerceIn(-cpu * dt, cpu * dt)).coerceIn(bat, 1f - bat)
            val len = kotlin.math.sqrt(f[4] * f[4] + f[5] * f[5]).coerceAtLeast(0.01f)
            val py = f[3]
            f[2] += f[4] / len * speed * dt; f[3] += f[5] / len * speed * dt * 1.6f
            if (f[2] < 0.01f) { f[2] = 0.01f; f[4] = kotlin.math.abs(f[4]) }
            if (f[2] > 0.99f) { f[2] = 0.99f; f[4] = -kotlin.math.abs(f[4]) }
            // Your bat (crossed this frame); its ends send the ball to the sides.
            if (f[5] > 0 && py <= 0.93f && f[3] >= 0.93f && kotlin.math.abs(f[2] - f[0]) < bat + 0.01f) {
                f[3] = 0.93f; f[5] = -0.9f; f[4] = ((f[2] - f[0]) / bat).coerceIn(-1f, 1f) * 0.75f; speed = (speed * 1.04f).coerceAtMost(speed0 * 2f)
            }
            // Glassio's bat at the top.
            if (f[5] < 0 && py >= 0.07f && f[3] <= 0.07f) {
                if (kotlin.math.abs(f[2] - f[1]) < bat + 0.01f) { f[3] = 0.07f; f[5] = 0.9f; f[4] = ((f[2] - f[1]) / bat).coerceIn(-1f, 1f) * 0.6f }
                else { score += 10; onScore(score); f[2] = 0.5f; f[3] = 0.5f; f[4] = if (score % 20 == 0) 0.4f else -0.4f; f[5] = -0.9f; speed = speed0 }
            }
            if (f[3] > 1f) { onOver(); return@LaunchedEffect }
            rev++
        }
    }
    Canvas(Modifier.fillMaxSize()) {
        rev
        val W = size.width; val H = size.height
        for (k in 0 until 20) drawRect(Color.White.copy(alpha = 0.12f), Offset(k * W / 20f + W / 80f, H / 2f - 1.5f), Size(W / 40f, 3f))
        drawRoundRect(accent, Offset((f[1] - bat) * W, H * 0.04f), Size(bat * 2 * W, H * 0.025f), CornerRadius(8f))
        drawRoundRect(Color.White, Offset((f[0] - bat) * W, H * 0.94f), Size(bat * 2 * W, H * 0.025f), CornerRadius(8f))
        drawCircle(Color.White, H * 0.02f, Offset(f[2] * W, f[3] * H))
    }
}

/**
 * Falling blocks (EB's Tetris, #73): seven shapes on a 10 × 20 field. ◀ ▶ move, ▲ turns, ▼ one row down, OK all the way
 * down. Full rows go (100 / 300 / 500 / 800 for one to four); faster as the rows add up.
 */
@Composable
private fun Blocks(s: Float, accent: Color, lvl: String, moves: kotlinx.coroutines.channels.Channel<Key>, onScore: (Int) -> Unit, onOver: () -> Unit) {
    val cols = 10; val rows = 20
    val shapes = remember { listOf(
        listOf(0 to 1, 1 to 1, 2 to 1, 3 to 1), listOf(0 to 0, 1 to 0, 0 to 1, 1 to 1), listOf(1 to 0, 0 to 1, 1 to 1, 2 to 1),
        listOf(1 to 0, 2 to 0, 0 to 1, 1 to 1), listOf(0 to 0, 1 to 0, 1 to 1, 2 to 1), listOf(0 to 0, 0 to 1, 1 to 1, 2 to 1), listOf(2 to 0, 0 to 1, 1 to 1, 2 to 1)) }
    val colors = remember(accent) { listOf(accent, Color(0xFFFFD60A), Color(0xFFBF5AF2), Color(0xFF30D158), Color(0xFFFF453A), Color(0xFF0A84FF), Color(0xFFFF9F0A)) }
    val field = remember { IntArray(cols * rows) }
    // The falling piece: its shape's cells (turned), place and colour.
    val cur = remember { arrayOf(shapes[0]) }
    val at = remember { intArrayOf(3, 0, 1) }
    var rev by remember { mutableIntStateOf(0) }
    fun fits(cells: List<Pair<Int, Int>>, x: Int, y: Int) = cells.all { (cx, cy) -> val px = x + cx; val py = y + cy; px in 0 until cols && py < rows && (py < 0 || field[py * cols + px] == 0) }
    fun turn(cells: List<Pair<Int, Int>>): List<Pair<Int, Int>> { val m = cells.maxOf { maxOf(it.first, it.second) }; return cells.map { (x, y) -> (m - y) to x } }
    LaunchedEffect(Unit) {
        val rnd = java.util.Random()
        var score = 0; var lines = 0
        fun spawn(): Boolean { val k = rnd.nextInt(shapes.size); cur[0] = shapes[k]; at[0] = 3; at[1] = 0; at[2] = k + 1; return fits(cur[0], 3, 0) }
        spawn()
        val base = when (lvl) { "e" -> 700L; "h" -> 380L; "x" -> 250L; else -> 520L }
        var next = android.os.SystemClock.uptimeMillis() + base
        while (true) {
            delay(16)
            var drop = false
            while (true) { val k = moves.tryReceive().getOrNull() ?: break
                when (k) {
                    Key.DirectionLeft -> if (fits(cur[0], at[0] - 1, at[1])) at[0]--
                    Key.DirectionRight -> if (fits(cur[0], at[0] + 1, at[1])) at[0]++
                    // (Pushed off a wall by up to two: the long piece upright at the edge needs two.)
                    Key.DirectionUp -> { val t = turn(cur[0]); intArrayOf(0, -1, 1, -2, 2).firstOrNull { fits(t, at[0] + it, at[1]) }?.let { cur[0] = t; at[0] += it } }
                    Key.DirectionDown -> if (fits(cur[0], at[0], at[1] + 1)) { at[1]++; score += 1; onScore(score) }
                    Key.DirectionCenter -> { while (fits(cur[0], at[0], at[1] + 1)) { at[1]++; score += 2 }; onScore(score); drop = true }
                    else -> {}
                }
                rev++
                // (Keys after a drop wait for the next piece: they slid the dropped one along the floor.)
                if (drop) break
            }
            val now = android.os.SystemClock.uptimeMillis()
            if (!drop && now < next) continue
            next = now + (base - lines * 12L).coerceAtLeast(90L)
            if (fits(cur[0], at[0], at[1] + 1)) { at[1]++; rev++; continue }
            // Landed: into the field, full rows out.
            cur[0].forEach { (cx, cy) -> val py = at[1] + cy; if (py >= 0) field[py * cols + at[0] + cx] = at[2] }
            var cleared = 0
            var r = rows - 1
            while (r >= 0) {
                if ((0 until cols).all { field[r * cols + it] != 0 }) {
                    for (y in r downTo 1) for (x in 0 until cols) field[y * cols + x] = field[(y - 1) * cols + x]
                    for (x in 0 until cols) field[x] = 0
                    cleared++
                } else r--
            }
            if (cleared > 0) { lines += cleared; score += listOf(0, 100, 300, 500, 800)[cleared.coerceAtMost(4)]; onScore(score) }
            if (!spawn()) { rev++; onOver(); return@LaunchedEffect }
            rev++
        }
    }
    Canvas(Modifier.fillMaxSize().padding((10 * s).dp)) {
        rev
        val u = minOf(size.width / cols, size.height / rows)
        val ox = (size.width - u * cols) / 2f; val oy = (size.height - u * rows) / 2f
        drawRoundRect(Color.White.copy(alpha = 0.05f), Offset(ox, oy), Size(u * cols, u * rows), CornerRadius(u * 0.3f))
        fun cell(x: Int, y: Int, c: Color) = drawRoundRect(c, Offset(ox + x * u + 1, oy + y * u + 1), Size(u - 2, u - 2), CornerRadius(u * 0.22f))
        for (i in field.indices) if (field[i] != 0) cell(i % cols, i / cols, colors[(field[i] - 1) % colors.size])
        // Where it would land, faint; then the piece itself.
        var gy = at[1]; while (fits(cur[0], at[0], gy + 1)) gy++
        cur[0].forEach { (cx, cy) -> if (gy + cy >= 0) cell(at[0] + cx, gy + cy, Color.White.copy(alpha = 0.12f)) }
        cur[0].forEach { (cx, cy) -> if (at[1] + cy >= 0) cell(at[0] + cx, at[1] + cy, colors[(at[2] - 1) % colors.size]) }
    }
}

/**
 * Breakout, moving by the time that passed (not by frames): the bat glides while ◀ or ▶ is held ([held]), the ball at
 * the level's speed. Harder: a faster ball, a shorter bat, more rows.
 */
@Composable
private fun Breakout(accent: Color, lvl: String, held: IntArray, onScore: (Int) -> Unit, onOver: () -> Unit) {
    val cols = 10
    val rowsN = when (lvl) { "e" -> 4; "h" -> 6; "x" -> 7; else -> 5 }
    val speed = when (lvl) { "e" -> 0.42f; "h" -> 0.78f; "x" -> 1.0f; else -> 0.6f }
    val bat = when (lvl) { "e" -> 0.11f; "h" -> 0.07f; "x" -> 0.055f; else -> 0.085f }
    val bricks = remember { BooleanArray(cols * rowsN) { true } }
    // The bat's middle, the ball's place and its direction (x, y, vx, vy), as shares of the field.
    val f = remember { FloatArray(5).also { it[0] = 0.5f; it[1] = 0.5f; it[2] = 0.8f; it[3] = 0.45f; it[4] = -0.9f } }
    var rev by remember { mutableIntStateOf(0) }
    LaunchedEffect(Unit) {
        var score = 0
        var last = 0L
        while (true) {
            val now = androidx.compose.runtime.withFrameNanos { it }
            // (A slow frame is taken as at most 30 ms: a longer step jumped over a whole row of bricks on Expert.)
            val dt = if (last == 0L) 0f else ((now - last) / 1e9f).coerceAtMost(0.03f)
            last = now
            // The bat: smooth, as fast as about one field's width in 0.9 s.
            f[0] = (f[0] + held[0] * 1.1f * dt).coerceIn(bat, 1f - bat)
            val len = kotlin.math.sqrt(f[3] * f[3] + f[4] * f[4]).coerceAtLeast(0.01f)
            val px = f[2]
            f[1] += f[3] / len * speed * dt; f[2] += f[4] / len * speed * dt * 1.6f
            if (f[1] < 0.01f) { f[1] = 0.01f; f[3] = kotlin.math.abs(f[3]) }
            if (f[1] > 0.99f) { f[1] = 0.99f; f[3] = -kotlin.math.abs(f[3]) }
            if (f[2] < 0.01f) { f[2] = 0.01f; f[4] = kotlin.math.abs(f[4]) }
            // The bat (crossed this frame, never missed between two frames); its ends send the ball to the sides.
            if (f[4] > 0 && px <= 0.93f && f[2] >= 0.93f && kotlin.math.abs(f[1] - f[0]) < bat + 0.01f) {
                f[2] = 0.93f; f[4] = -0.9f; f[3] = ((f[1] - f[0]) / bat).coerceIn(-1f, 1f) * 0.75f
            }
            if (f[2] > 1f) { onOver(); return@LaunchedEffect }
            val bc = (f[1] * cols).toInt(); val br = ((f[2] - 0.06f) / 0.05f).toInt()
            if (f[2] >= 0.06f && br in 0 until rowsN && bc in 0 until cols && bricks[br * cols + bc]) {
                bricks[br * cols + bc] = false; f[4] = -f[4]; score += 10 + 5 * (rowsN - 1 - br); onScore(score)
                if (bricks.none { it }) bricks.fill(true)
            }
            rev++
        }
    }
    Canvas(Modifier.fillMaxSize()) {
        rev
        val W = size.width; val H = size.height
        for (i in bricks.indices) if (bricks[i]) drawRoundRect(accent.copy(alpha = 0.4f + 0.6f * (i / cols) / rowsN), Offset((i % cols) * W / cols + 3, H * (0.06f + 0.05f * (i / cols)) + 2), Size(W / cols - 6, H * 0.05f - 4), CornerRadius(6f))
        drawCircle(Color.White, H * 0.02f, Offset(f[1] * W, f[2] * H))
        drawRoundRect(Color.White, Offset((f[0] - bat) * W, H * 0.93f), Size(W * bat * 2, H * 0.02f), CornerRadius(8f))
    }
}

/**
 * Some widgets, small and never selected: on the home screen (at the top left) or over the video screensaver
 * ([drift]: the whole group moves slowly and all the time, so nothing stands still on an OLED screen).
 */
@Composable
internal fun MiniWidgets(app: GlassApp, s: Float, where: String, modifier: Modifier = Modifier, drift: Boolean = false) {
    val st = app.settings
    // (No early exit among composables: nothing is drawn when there is nothing to show.)
    // (Two at most, his ask: smaller, they end left of the island and above the carousel's logo (its writing starts
    // 130 down, the island in the middle).)
    // *Change them by themselves* (his ask): two of the board's widgets picked at random, others every few minutes,
    // in place of the ones pinned.
    val every = if (where == "home") st.widgetsPinShuffle else 0
    val slot by produceState(if (every > 0) System.currentTimeMillis() / (every * 60_000L) else 0L, every) { if (every <= 0) return@produceState; while (true) { value = System.currentTimeMillis() / (every * 60_000L); delay(every * 60_000L - System.currentTimeMillis() % (every * 60_000L) + 500) } }
    val list = if (!st.widgetsOn) emptyList()
        else if (every > 0) Widgets.boardList(st).filter { Widgets.kind(it.kind).mini }.shuffled(kotlin.random.Random(slot)).take(2)
        else Widgets.list(st).filter { Widgets.kind(it.kind).mini && it.on(where, false) }.take(2)
    // (Each as big as what it shows, his ask: a square for the clock with hands, a wide one for a game or the lines.)
    // (The camera larger, 16:9, his ask: at the others' height it was too small to see anything.)
    // (A pinned camera plays only while the home screen is seen: under another app or a screensaver it held a decoder.)
    val camLive = inFront().value && com.glasslauncher.tv.saver.HomeSaver.state.value == 0
    fun hd(w: Widget): Int = if (w.kind == "camera") 90 else 50
    fun wd(w: Widget): Int = when (w.kind) { "camera" -> 160; "analog" -> 50; "date" -> 62; "clock" -> if (w.o("face", "digital") == "analog") 50 else 92; "weather" -> 132
        "system" -> 128; "matches" -> 128; "stocks", "prayer" -> 108; else -> 100 }
    fun wide(w: Widget) = wd(w) > 110
    // The side menu's own glass, corners and darkening (his ask: exactly the menu's), its writing in the menu's ink.
    val light = st.menuStyle == "bow"
    val skin = TileSkin.forPanels()?.let { TileSkin.panel(it, light) }
    val ink = if (skin != null) TileSkin.ink(skin) else if (light) Color(0xFF111114) else Color.White
    val row: @Composable () -> Unit = {
        list.forEach { w ->
            Box(Modifier.padding(end = (8 * s).dp).size((wd(w) * s).dp, (hd(w) * s).dp)) {
                // (Sharper corners than the board's widgets, his ask; the content fills the card with a thin margin.)
                SkinPanel(Modifier.matchParentSize(), radius = (7 * s).dp, style = st.menuStyle, darken = 0.25f, darkInk = light) {}
                // (Clipped to the card: the weather's clouds were drawn outside it.)
                Box(Modifier.matchParentSize().clip(RoundedCornerShape((7 * s).dp)).padding(horizontal = (6 * s).dp, vertical = (3 * s).dp)) {
                    androidx.compose.runtime.CompositionLocalProvider(LocalWidgetInk provides ink) {
                        // (A month doesn't fit this small: today instead; the clock with hands keeps them, alone.)
                        // (Still: no moving sky, no seconds, no game playing itself on the home screen.)
                        androidx.compose.runtime.CompositionLocalProvider(LocalWidgetStill provides true, LocalWidgetHome provides true) { WidgetType(st) {
                            when (w.kind) {
                                "weather" -> MiniWeather(app, s, ink)
                                // (EB's ask, #73: a camera pinned on the home screen, live.)
                                // (Out to the card's edges past its margin: a layout that grows it, never a negative padding,
                                // which closed Glassio, his report.)
                                "camera" -> Box(Modifier.fillMaxSize().layout { m, c ->
                                    val ex = (6 * s).dp.roundToPx(); val ey = (3 * s).dp.roundToPx()
                                    val p = m.measure(androidx.compose.ui.unit.Constraints.fixed(c.maxWidth + 2 * ex, c.maxHeight + 2 * ey))
                                    layout(c.maxWidth, c.maxHeight) { p.place(-ex, -ey) } }) { if (camLive) CameraBody(app, w, s * 0.7f) else Box(Modifier.fillMaxSize().background(Color.Black)) }
                                "system" -> MiniSystem(app, s, ink)
                                else -> WidgetBody(app, if (w.kind == "calendar") w.copy(kind = "date") else w.copy(size = if (w.kind == "analog" || w.o("face", "") == "analog") "t" else "s", opts = w.opts + ("sec" to "0")), s * 0.7f)
                            }
                        } }
                    }
                }
            }
        }
    }
    if (list.isNotEmpty() && !drift) Row(modifier) { row() }
    // Drifting: slowly round the screen on two different periods (never the same place twice in a row).
    if (list.isNotEmpty() && drift) BoxWithConstraints(Modifier.fillMaxSize()) {
        val t by produceState(0f) { val t0 = System.currentTimeMillis(); while (true) { value = (System.currentTimeMillis() - t0) / 1000f; delay(1000) } }
        val fx = (kotlin.math.sin(t * 2 * Math.PI / 410.0).toFloat() + 1f) / 2f
        val fy = (kotlin.math.sin(t * 2 * Math.PI / 290.0 + 1.3).toFloat() + 1f) / 2f
        val x by androidx.compose.animation.core.animateFloatAsState(fx, androidx.compose.animation.core.tween(1000, easing = androidx.compose.animation.core.LinearEasing), label = "mwx")
        val y by androidx.compose.animation.core.animateFloatAsState(fy, androidx.compose.animation.core.tween(1000, easing = androidx.compose.animation.core.LinearEasing), label = "mwy")
        val groupW = (list.sumOf { wd(it) + 8 } * s).dp
        val groupH = ((list.maxOfOrNull { hd(it) } ?: 50) * s).dp
        Row(Modifier.offset((maxWidth - groupW).coerceAtLeast(0.dp) * (0.04f + 0.92f * x), (maxHeight - groupH).coerceAtLeast(0.dp) * (0.05f + 0.9f * y))) { row() }
    }
}


/** A camera widget's camera: the one chosen, else the first. */
internal fun camOf(st: Settings, w: Widget): Cam? {
    val all = st.cameras.mapNotNull { Cam.parse(it) }
    return all.firstOrNull { it.url == w.o("cam", "") } ?: all.firstOrNull()
}

/** A camera, live all the time while the board is up, its name over it. */
@Composable
internal fun CameraBody(app: GlassApp, w: Widget, s: Float, liveOnlySelected: Boolean = false) {
    val cam = camOf(app.settings, w)
    // (In the row above the dock: live only while selected; a live camera there redrew the whole screen 25 times a
    // second and the row lost its frames. On the board too on a weak TV: the TCL drew the board 16 times a second for it,
    // a third of its processor.)
    val live = !liveOnlySelected || LocalWidgetFocused.current
    Box(Modifier.fillMaxSize().background(Color.Black)) {
        if (cam == null) Text("No camera yet: Settings → Smart home → Cameras", color = Color.White.copy(alpha = 0.8f), fontSize = (10 * s).sp, modifier = Modifier.align(Alignment.Center).padding((10 * s).dp))
        else {
            // (One name, its own at the top; filled and cut, never stretched; heard while selected when chosen, his asks.)
            val heard = LocalWidgetFocused.current && w.on("sound", true)
            if (live) androidx.compose.runtime.key(cam.url) { CameraView(cam, s, Modifier.fillMaxSize(), labels = false, crop = true, sound = heard) }
            else Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { Canvas(Modifier.size((30 * s).dp)) { menuGlyph("camera", Color.White.copy(alpha = 0.7f)) } }
            Row(Modifier.align(Alignment.TopStart).padding((8 * s).dp).clip(RoundedCornerShape(50)).background(Color.Black.copy(alpha = 0.45f)).padding(horizontal = (8 * s).dp, vertical = (3 * s).dp),
                verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size((6 * s).dp).clip(RoundedCornerShape(50)).background(Color(0xFFFF453A)))
                Spacer(Modifier.width((5 * s).dp))
                Plain(cam.name, color = Color.White, fontSize = (9 * s).sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
            }
        }
    }
}


/**
 * The weather's sky, moving (his ask): the sun with turning rays, the moon with stars, clouds drifting across, rain
 * or snow falling, a storm's flash now and then. 20 frames a second, light shapes only.
 */
@Composable
private fun WeatherScene(kind: String, modifier: Modifier) {
    val still = LocalWidgetStill.current
    val t by boardTime(still)
    Canvas(modifier) {
        val w = size.width; val h = size.height
        // (No sky colour behind it: the card's own glass shows, his ask.)
        fun cloud(cx: Float, cy: Float, r: Float, a: Float) {
            val c = Color.White.copy(alpha = a)
            drawCircle(c, r, Offset(cx, cy)); drawCircle(c, r * 0.8f, Offset(cx - r * 0.95f, cy + r * 0.25f)); drawCircle(c, r * 0.85f, Offset(cx + r * 0.95f, cy + r * 0.2f))
            drawRoundRect(c, Offset(cx - r * 1.7f, cy + r * 0.1f), Size(r * 3.4f, r * 0.9f), CornerRadius(r * 0.45f))
        }
        when (kind) {
            "sun", "partly" -> {
                val c = Offset(w * 0.82f, h * 0.22f); val r = minOf(w, h) * 0.13f
                drawCircle(Color(0xFFFFD45C).copy(alpha = 0.25f), r * 2.2f, c)
                drawCircle(Color(0xFFFFD45C).copy(alpha = 0.9f), r, c)
                for (i in 0 until 10) { val a = Math.toRadians(i * 36.0 + t * 20.0); val r1 = r * 1.35f; val r2 = r * (1.8f + 0.15f * kotlin.math.sin(t * 3 + i).toFloat())
                    drawLine(Color(0xFFFFD45C).copy(alpha = 0.7f), Offset(c.x + (r1 * kotlin.math.cos(a)).toFloat(), c.y + (r1 * kotlin.math.sin(a)).toFloat()), Offset(c.x + (r2 * kotlin.math.cos(a)).toFloat(), c.y + (r2 * kotlin.math.sin(a)).toFloat()), r * 0.12f, StrokeCap.Round) }
                if (kind == "partly") cloud(((t * 8f) % (w + 200f)) - 100f, h * 0.35f, minOf(w, h) * 0.12f, 0.55f)
            }
            "moon" -> {
                for (i in 0 until 14) { val x = (i * 73 % 100) / 100f * w; val y = (i * 37 % 60) / 100f * h; drawCircle(Color.White.copy(alpha = 0.3f + 0.3f * (kotlin.math.sin(t * 2 + i).toFloat() + 1f) / 2f), 1.6f, Offset(x, y)) }
                val c = Offset(w * 0.8f, h * 0.25f); val r = minOf(w, h) * 0.12f
                // A crescent: the moon less a circle beside it (nothing painted over the glass).
                val moon = androidx.compose.ui.graphics.Path().apply { addOval(androidx.compose.ui.geometry.Rect(c, r)) }
                val bite = androidx.compose.ui.graphics.Path().apply { addOval(androidx.compose.ui.geometry.Rect(Offset(c.x + r * 0.45f, c.y - r * 0.2f), r * 0.85f)) }
                drawPath(androidx.compose.ui.graphics.Path.combine(androidx.compose.ui.graphics.PathOperation.Difference, moon, bite), Color(0xFFF4F1E0).copy(alpha = 0.9f))
            }
            else -> {
                // Clouds drifting, at two speeds.
                val r = minOf(w, h) * 0.13f
                cloud(((t * 10f) % (w + 3 * r * 2)) - 3 * r, h * 0.22f, r, if (kind == "fog") 0.35f else 0.45f)
                cloud(((t * 6f + w * 0.55f) % (w + 3 * r * 2)) - 3 * r, h * 0.12f, r * 0.75f, 0.3f)
                if (kind == "fog") for (i in 0 until 4) drawRect(Color.White.copy(alpha = 0.10f), Offset(((t * 12f + i * w / 3) % (w * 1.5f)) - w * 0.5f, h * (0.45f + i * 0.13f)), Size(w * 0.6f, h * 0.05f))
                if (kind == "rain" || kind == "drizzle" || kind == "storm") {
                    val n = if (kind == "drizzle") 18 else 34
                    for (i in 0 until n) {
                        val x = ((i * 53) % 97) / 97f * w; val sp = 0.9f + (i % 5) * 0.12f
                        val y = (((t * h * sp * 1.6f) + i * h / n * 3f) % (h * 1.1f)) - h * 0.05f
                        drawLine(Color(0xFFB8D4FF).copy(alpha = 0.55f), Offset(x, y), Offset(x - 3f, y + h * 0.07f), 2f, StrokeCap.Round)
                    }
                    if (kind == "storm" && (t % 4f) < 0.12f) drawRect(Color.White.copy(alpha = 0.35f))
                }
                if (kind == "snow") for (i in 0 until 26) {
                    val x0 = ((i * 41) % 89) / 89f * w; val y = (((t * h * 0.25f) + i * h / 26f * 3f) % (h * 1.1f)) - h * 0.05f
                    drawCircle(Color.White.copy(alpha = 0.8f), 2.2f + (i % 3), Offset(x0 + 6f * kotlin.math.sin(t * 1.5f + i).toFloat(), y))
                }
            }
        }
    }
}


/**
 * Hue lights from a widget (his ask): the room's real state from the bridge, on and off with one command each,
 * brightness and the room's scenes from its options. The colour sync leaves a room alone once it was set here.
 */
internal object HueLight {
    class Lamp(val on: Boolean, val bri: Int)
    /** The room being adjusted with the arrows (its card was OK'd), or null. */
    val editing = mutableStateOf<String?>(null)
    private val pending = HashMap<String, Runnable>()
    /** The arrows while adjusting: the card follows at once, the bridge gets the last level 250 ms after the presses stop. */
    fun step(app: GlassApp, group: String, by: Int) {
        val now = state(group).value
        // (Following the screen: from the colours' own brightness, not the light's, which the colours move all the time.)
        val base = if (syncing(app, group)) app.settings.hueBri else if (now?.on == true) (now.bri * 100f / 254).roundToInt() else 0
        val pct = (base + by).coerceIn(0, 100)
        state(group).value = Lamp(pct > 0, (pct * 254f / 100).roundToInt().coerceAtLeast(1))
        pending.remove(group)?.let { main.removeCallbacks(it) }
        // (From off, ▲ turns the room on as OK does: back into the screen's colours when it was among them. It stayed
        // out of them: a level sent while the room was still held off.)
        val fromOff = now?.on != true
        val r = Runnable { if (pct == 0) off(app, group) else if (fromOff) on(app, group, pct) else brightness(app, group, pct) }
        pending[group] = r; main.postDelayed(r, 250)
    }
    /** The keys while a room is being adjusted (the board hands them here first). */
    fun key(app: GlassApp, e: androidx.compose.ui.input.key.KeyEvent): Boolean {
        val g = editing.value ?: return false
        val down = e.type == KeyEventType.KeyDown
        when (e.key) {
            Key.DirectionUp -> if (down) step(app, g, 10)
            Key.DirectionDown -> if (down) step(app, g, -10)
            Key.DirectionCenter, Key.Enter, Key.NumPadEnter -> if (down && e.nativeKeyEvent.repeatCount == 0) toggle(app, g, "")
            Key.DirectionLeft, Key.DirectionRight, Key.Back -> { if (!down) editing.value = null; return e.key == Key.Back || down.not() }
            else -> return false
        }
        return true
    }
    private val states = HashMap<String, androidx.compose.runtime.MutableState<Lamp?>>()
    fun state(group: String) = states.getOrPut(group) { mutableStateOf(null) }
    private val main = android.os.Handler(android.os.Looper.getMainLooper())
    private fun ready(app: GlassApp) = app.settings.hueIp.isNotBlank() && app.settings.hueUser.isNotBlank()

    /** The rooms on screen now (their cards are composed), read again when the bridge tells of a change. */
    private val shown = java.util.concurrent.ConcurrentHashMap<String, Int>()
    /** The bridge's event stream is up (then the cards don't ask every few seconds). */
    @Volatile var live = false; private set
    @Volatile private var listening = false
    /** A Hue card came on screen ([on]) or went: the stream runs while any is there. */
    fun watch(app: GlassApp, group: String, on: Boolean) {
        if (on) shown.merge(group, 1, Int::plus) else shown.computeIfPresent(group) { _, n -> (n - 1).takeIf { it > 0 } }
        if (shown.isEmpty() || listening || !ready(app)) return
        listening = true
        val st = app.settings
        com.glasslauncher.tv.data.Bg.io("glass-hue-events") {
            var fails = 0
            try {
                while (shown.isNotEmpty() && fails < 5) {
                    var last = 0L
                    runCatching {
                        com.glasslauncher.tv.data.Hue.events(st.hueIp, st.hueUser, stop = { shown.isEmpty() }) {
                            if (!live) com.glasslauncher.tv.data.Glog.i("Hue: listening to the bridge's news")
                            live = true; fails = 0
                            // (Several news at once for one change: the rooms are read again once, 300 ms after the last.)
                            val now = android.os.SystemClock.uptimeMillis(); last = now
                            main.postDelayed({ if (last == now) shown.keys.forEach { refresh(app, it) } }, 300)
                        }
                    }.onFailure { fails++; live = false; com.glasslauncher.tv.data.Glog.w("Hue: the bridge's news stopped (${it.javaClass.simpleName})") }
                    if (shown.isNotEmpty()) kotlinx.coroutines.delay(2_000L * fails.coerceAtLeast(1))
                }
            } finally { live = false; listening = false }
        }
    }

    /** Rooms whose lights are among those the screen's colours follow (read from the bridge's rooms, kept a while). */
    private val inSync = java.util.concurrent.ConcurrentHashMap<String, Boolean>()
    @Volatile private var groups: Pair<Long, List<com.glasslauncher.tv.data.Hue.Group>>? = null
    /**
     * The room follows the screen's colours now: the colours are on (Settings → Hue), the room's lights are among theirs
     * and it isn't taken out (off or a scene from here). Then the brightness is the colours' own (his report: the
     * widget fought the colours, or dimmed badly while they ran).
     */
    fun syncing(app: GlassApp, group: String): Boolean = app.settings.hueOn && group !in com.glasslauncher.tv.data.HueSync.heldOff && inSync[group] == true
    fun refresh(app: GlassApp, group: String) {
        if (!ready(app)) return
        val st = app.settings
        com.glasslauncher.tv.data.Bg.io("glass-widget-hue") {
            // (Whether the room is among the colours' lights: the rooms read once every 5 minutes at most.)
            val gs = groups?.takeIf { android.os.SystemClock.uptimeMillis() - it.first < 300_000 }?.second
                ?: com.glasslauncher.tv.data.Hue.groups(st.hueIp, st.hueUser).also { if (it.isNotEmpty()) groups = android.os.SystemClock.uptimeMillis() to it }
            if (gs.isNotEmpty()) {
                val mine = if (group == "0") gs.flatMap { it.lights }.toSet() else gs.firstOrNull { it.id == group }?.lights.orEmpty().toSet()
                val theirs = (gs.filter { it.id in st.hueGroups }.flatMap { it.lights } + st.hueLights).toSet()
                inSync[group] = group in st.hueGroups || mine.any { it in theirs }
            }
            val r = com.glasslauncher.tv.data.Hue.groupState(st.hueIp, st.hueUser, group)
            // (Not over a newer level still waiting to be sent: the card would jump back and forth. Following the screen,
            // the card shows the colours' own brightness: the lights' moves with every picture.)
            if (r != null) main.post { if (group !in waiting) state(group).value = Lamp(r.first, if (syncing(app, group)) (st.hueBri * 254f / 100).roundToInt() else r.second) }
        }
    }
    /** Sends [cmd] to the room; the card changes at once and is read back from the bridge after. */
    /** [hold]: true takes the room out of the screen's colours, false gives it back, null leaves it as it is. */
    private fun send(app: GlassApp, group: String, cmd: org.json.JSONObject, shown: Lamp, hold: Boolean?) {
        val st = app.settings
        if (!ready(app)) { toast(app, "Connect your Hue Bridge first: Settings → Smart home → Hue Sync"); return }
        val was = state(group).value
        state(group).value = shown
        // Hue takes at most about one command a second for a room (its own guidance): a command that comes sooner
        // waits for its turn, and a newer one takes the place of one still waiting (only the last level is sent).
        queued[group] = Triple(cmd, was, hold)
        if (group in waiting) return
        waiting += group
        val wait = (lastSent[group] ?: 0L) + 1000L - android.os.SystemClock.uptimeMillis()
        main.postDelayed({
            waiting -= group
            val (c, before, keep) = queued.remove(group) ?: return@postDelayed
            lastSent[group] = android.os.SystemClock.uptimeMillis()
            com.glasslauncher.tv.data.Bg.io("glass-widget-hue") {
                // (Off or a scene: this room leaves the screen's colours (they would paint it again) until it is on again by
                // OK; the other rooms go on following the screen.)
                when (keep) { true -> com.glasslauncher.tv.data.HueSync.heldOff += group; false -> com.glasslauncher.tv.data.HueSync.heldOff -= group; null -> {} }
                val ok = com.glasslauncher.tv.data.Hue.groupAction(st.hueIp, st.hueUser, group, c)
                if (!ok) main.post { state(group).value = before; toast(app, "The Hue Bridge didn't answer") }
                // (Read back once the fade is over: 400 ms of transition and a little more.)
                Thread.sleep(700)
                refresh(app, group)
            }
        }, wait.coerceAtLeast(0L))
    }
    // (Main thread only.)
    private val queued = HashMap<String, Triple<org.json.JSONObject, Lamp?, Boolean?>>()
    private val waiting = HashSet<String>()
    private val lastSent = HashMap<String, Long>()
    fun toggle(app: GlassApp, group: String, label: String) {
        val now = state(group).value
        val on = !(now?.on ?: false)
        // (On again as the bridge last had it: the room's own brightness and colours.)
        send(app, group, org.json.JSONObject().put("on", on), Lamp(on, now?.bri ?: 254), hold = !on)
    }
    /**
     * The room's brightness. While its lights follow the screen's colours, the colours' own brightness (Settings → Hue
     * → brightness) is what changes, and they go on following (a level sent to the lights was painted over at once,
     * and the room left the colours for good: his report).
     */
    fun brightness(app: GlassApp, group: String, pct: Int) {
        val st = app.settings
        if (syncing(app, group)) {
            st.hueBri = pct.coerceIn(5, 100)
            state(group).value = Lamp(true, (st.hueBri * 254f / 100).roundToInt())
            // (Sent with the next picture, not only when the picture changes.)
            com.glasslauncher.tv.data.HueSync.nudge()
            return
        }
        send(app, group, org.json.JSONObject().put("on", true).put("bri", (pct * 254f / 100).roundToInt().coerceIn(1, 254)), Lamp(true, (pct * 254f / 100).roundToInt()), hold = null)
    }
    /** On at [pct], given back to the screen's colours (their brightness [pct] when the room is among their lights). */
    fun on(app: GlassApp, group: String, pct: Int) {
        val st = app.settings
        if (st.hueOn && inSync[group] == true) {
            st.hueBri = pct.coerceIn(5, 100)
            send(app, group, org.json.JSONObject().put("on", true), Lamp(true, (st.hueBri * 254f / 100).roundToInt()), hold = false)
            com.glasslauncher.tv.data.HueSync.nudge()
        } else send(app, group, org.json.JSONObject().put("on", true).put("bri", (pct * 254f / 100).roundToInt().coerceIn(1, 254)), Lamp(true, (pct * 254f / 100).roundToInt()), hold = false)
    }
    fun off(app: GlassApp, group: String) = send(app, group, org.json.JSONObject().put("on", false), Lamp(false, state(group).value?.bri ?: 254), hold = true)
    fun scene(app: GlassApp, group: String, id: String) = send(app, group, org.json.JSONObject().put("scene", id), Lamp(true, state(group).value?.bri ?: 254), hold = true)
    /** The room's scenes, then [then] on the main thread. */
    fun scenes(app: GlassApp, group: String, then: (List<Pair<String, String>>) -> Unit) {
        val st = app.settings
        com.glasslauncher.tv.data.Bg.io("glass-widget-hue") { val l = com.glasslauncher.tv.data.Hue.scenes(st.hueIp, st.hueUser, group); main.post { then(l) } }
    }
}

/** A Hue room's card: a bulb that lights up and goes dark (no box behind it), the room's name and its state. */
@Composable
private fun HueBody(app: GlassApp, w: Widget, s: Float, ink: Color, soft: Color) {
    val group = w.o("act", "").removePrefix("hue:")
    val lamp = HueLight.state(group).value
    val still = LocalWidgetHome.current
    // (Read from the bridge now; then the bridge's own news says when the lights change (the Hue app, a wall switch).
    // Without that stream, every 10 s as before; with it, once a minute just in case.)
    DisposableEffect(group, still) { if (!still) HueLight.watch(app, group, true); onDispose { if (!still) HueLight.watch(app, group, false) } }
    LaunchedEffect(group, still) { while (true) { HueLight.refresh(app, group); if (still) break; delay(if (HueLight.live) 60_000 else 10_000) } }
    val on = lamp?.on == true
    val adjusting = HueLight.editing.value == group
    val focusedHere = LocalWidgetFocused.current
    // (Leaving the card ends the adjusting.)
    LaunchedEffect(focusedHere) { if (!focusedHere && HueLight.editing.value == group) HueLight.editing.value = null }
    val glow by androidx.compose.animation.core.animateFloatAsState(if (on) 1f else 0f, androidx.compose.animation.core.tween(450), label = "hueGlow")
    val shownLevel by androidx.compose.animation.core.animateFloatAsState(if (on) ((lamp?.bri ?: 254) / 254f) else 0f, androidx.compose.animation.core.tween(200), label = "hueLevel")
    Box(Modifier.fillMaxSize()) {
    val level = ((lamp?.bri ?: 254) / 254f).coerceIn(0.15f, 1f)
    Fit(max = 1.6f) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Canvas(Modifier.size((40 * s).dp)) {
                val c = Offset(size.width / 2, size.height * 0.4f); val r = size.minDimension * 0.3f
                val warm = Color(0xFFFFD27A)
                // The light around it, growing as it comes on (and with the brightness).
                if (glow > 0.01f) drawCircle(Brush.radialGradient(listOf(warm.copy(alpha = 0.55f * glow * level), Color.Transparent), c, r * (1.6f + 0.9f * glow)), r * (1.6f + 0.9f * glow), c)
                drawCircle(androidx.compose.ui.graphics.lerp(ink.copy(alpha = 0.18f), warm, glow), r, c)
                drawCircle(androidx.compose.ui.graphics.lerp(ink.copy(alpha = 0.7f), warm, glow), r, c, style = Stroke(size.minDimension * 0.05f))
                // Its base.
                val bw = r * 0.95f; val top = c.y + r * 0.92f
                for (k in 0 until 3) drawRoundRect(ink.copy(alpha = 0.75f), Offset(c.x - bw / 2 + k * bw * 0.04f, top + k * r * 0.26f), Size(bw - k * bw * 0.08f, r * 0.18f), CornerRadius(r * 0.09f))
            }
            if (w.size != "t") {
                Spacer(Modifier.height((5 * s).dp))
                Plain(w.o("label", "—"), color = ink, fontSize = (11 * s).sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                // ("Sync" while the room follows the screen's colours: its percentage is theirs.)
                val tag = if (HueLight.syncing(app, group) && on) I18n.tr("Sync") else I18n.tr("On")
                Text(when { adjusting -> "▲ ▼  " + (if (on) "${(lamp!!.bri * 100f / 254).roundToInt().coerceAtLeast(1)}%" else I18n.tr("Off")); lamp == null -> "…"; on -> tag + " · " + (lamp.bri * 100f / 254).roundToInt().coerceAtLeast(1) + "%"; else -> "Off" },
                    color = if (adjusting) ink else soft, fontSize = (9 * s).sp)
            }
        }
    }
    // While adjusting: the level as a bar along the card's right side.
    if (adjusting) Box(Modifier.align(Alignment.CenterEnd).padding(end = (2 * s).dp).width((5 * s).dp).fillMaxHeight(0.8f).clip(RoundedCornerShape(50)).background(ink.copy(alpha = 0.2f))) {
        Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().fillMaxHeight(shownLevel).clip(RoundedCornerShape(50)).background(Color(0xFFFFD27A)))
    }
    }
}

/**
 * What a menu over the widgets' board reads as its glass (his ask: the side menu took the home page's picture, not the
 * board's): the board's own picture behind it, blurred.
 */
@Composable
internal fun WidgetsBoardGlass(on: Boolean, content: @Composable () -> Unit) {
    val bd = WidgetsUi.backdrop.value
    if (!on || bd == null) { content(); return }
    val env = LocalGlassEnv.current
    val boardEnv = remember(bd, env.rootW, env.rootH, env.tint, env.refractionDp) {
        GlassEnv(bd.second, bd.first, bd.second, env.rootW, env.rootH, env.tint, env.refractionDp, ignoreVideo = true)
    }
    // (Both: the glass surfaces read the picture through the ref; giving only LocalGlassEnv left the menu on the home
    // page's picture, his report.)
    val ref = androidx.compose.runtime.rememberUpdatedState(boardEnv)
    androidx.compose.runtime.CompositionLocalProvider(LocalGlassEnv provides boardEnv, LocalGlassEnvRef provides ref, content = content)
}

/** The weather pinned on the home screen: the temperature large on one side, the city and the sky on the other. */
@Composable
private fun MiniWeather(app: GlassApp, s: Float, ink: Color) {
    val wx by app.weather.now.collectAsState()
    val x = wx
    Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
        Plain(x?.temp(app.settings.weatherF) ?: "–", color = ink, fontSize = (26 * s).sp, fontWeight = FontWeight.Light, maxLines = 1)
        Spacer(Modifier.width((7 * s).dp))
        Column(Modifier.weight(1f)) {
            Plain(x?.city.orEmpty(), color = ink, fontSize = (10.5f * s).sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Plain(x?.condition.orEmpty(), color = ink.copy(alpha = 0.75f), fontSize = (9 * s).sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

/** TV info pinned on the home screen: its lines (processor, memory, storage) as on the board, the numbers small. */
@Composable
private fun MiniSystem(app: GlassApp, s: Float, ink: Color) {
    val snap by produceState(com.glasslauncher.tv.data.SystemInfo.latest) {
        while (true) { value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { com.glasslauncher.tv.data.SystemInfo.read(app, com.glasslauncher.tv.data.LocalShell.worked(app)) }; delay(60_000) }
    }
    val y = snap
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.SpaceEvenly) {
        @Composable fun line(name: String, used: Long, total: Long) {
            val f = if (total > 0) (used.toFloat() / total).coerceIn(0f, 1f) else 0f
            Row(verticalAlignment = Alignment.CenterVertically) {
                Plain(name, color = ink.copy(alpha = 0.8f), fontSize = (7.5f * s).sp, fontWeight = FontWeight.SemiBold, maxLines = 1, modifier = Modifier.width((40 * s).dp))
                Box(Modifier.weight(1f).height((3 * s).dp).clip(RoundedCornerShape(50)).background(ink.copy(alpha = 0.2f))) {
                    Box(Modifier.fillMaxHeight().fillMaxWidth(f).clip(RoundedCornerShape(50)).background(ink))
                }
                Plain("${(f * 100).toInt()}%", color = ink, fontSize = (7.5f * s).sp, fontWeight = FontWeight.Medium, maxLines = 1, modifier = Modifier.padding(start = (4 * s).dp).width((22 * s).dp))
            }
        }
        if (y != null) {
            if (y.cpu >= 0) line(I18n.tr("Processor"), y.cpu.toLong(), 100)
            line("RAM", y.ramUsed, y.ramTotal)
            line(I18n.tr("Storage"), y.storeUsed, y.storeTotal)
        }
    }
}

/** The weather's days in the reading order of the language: right to left in Arabic and Persian. */
@Composable
private fun DaysRow(content: @Composable () -> Unit) {
    if (!com.glasslauncher.tv.data.I18n.rtl) content() else androidx.compose.runtime.CompositionLocalProvider(androidx.compose.ui.platform.LocalLayoutDirection provides androidx.compose.ui.unit.LayoutDirection.Rtl, content = content)
}
