package com.glasslauncher.tv.ui

import android.graphics.Bitmap
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.foundation.layout.size
import androidx.compose.ui.text.drawText
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.asAndroidColorFilter
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.sp
import com.glasslauncher.tv.data.Glog
import com.glasslauncher.tv.data.Settings
import kotlinx.coroutines.delay
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Where the large clock sits, as parts of the screen (the depth effect checks what covers this). Its bottom stays
 * put when you make it smaller (it gets lower, not higher), so what stands up in the photo still reaches it.
 */
private const val CLOCK_BASE = 0.355f
/** [off]: the Large clock position setting (up is negative), as a part of the screen's height. */
private fun clockTop(scale: Float, off: Float = 0f) = (CLOCK_BASE - 0.27f * scale + off).coerceIn(0.02f, 0.75f)
private fun clockBottom(scale: Float, off: Float = 0f) = clockTop(scale, off) + 0.27f * scale
/** Where the large clock ends, as a part of the screen's height (what is put under it starts below). */
internal fun clockEnds(st: Settings) = clockBottom(st.bgClockSize, st.bgClockOffset)
private fun clockSide(scale: Float) = (0.5f - 0.2f * scale).coerceAtLeast(0.05f)

/**
 * Depth effect, like a phone's lock screen: what stands in front in the photo (a mountain, a tower, a bridge, a
 * branch) is cut out and drawn again over the large clock, so the clock sits behind it.
 *
 * Worked out on the TV, once per photo, with a small depth model (MiDaS small, MIT licence, 33 MB, downloaded the
 * first time the effect is used): it tells near from far. What is clearly nearer than the far part at the top of
 * the picture (the sky) is the foreground; its outline is then sharpened against the sky's colours. A photo with no
 * open sky at the top (a close-up, a forest) leaves the clock in front.
 */
object Depth {
    /** The cut-out over the clock: the picture's pixels in front, and where they go (parts of the screen). */
    class Cut(val img: ImageBitmap, val left: Float, val right: Float, val bottom: Float)

    /** The cut-out for the picture on screen, or null (none yet, nothing in front of the clock, or turned off). */
    val fg = mutableStateOf<Cut?>(null)
    // The last few pictures only (each cut-out is a few MB).
    private val made = object : LinkedHashMap<String, Cut?>(8, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Cut?>?) = size > 3
    }
    /** What the depth effect is doing (Settings shows it). */
    @Volatile var status = ""; private set
    /** When the model last ran (Health's memory parts: it takes ~33 MB while it runs). */
    @Volatile var lastRunAt = 0L

    private const val MODEL_URL = "https://huggingface.co/litert-community/MiDaS-small/resolve/main/midas_small_256_fp16.tflite"
    private const val MODEL_SIZE = 33_507_904L
    private fun modelFile(ctx: android.content.Context) = java.io.File(ctx.filesDir, "models/midas_small_256_fp16.tflite")

    /** Turned off or another background: nothing kept in memory. */
    fun clear() { synchronized(made) { made.clear() }; fg.value = null }

    /** Blocking (a few seconds; the first time also the model download). [page] is the picture as the page shows it. */
    fun cutout(ctx: android.content.Context, page: ImageBitmap, clockScale: Float, off: Float = 0f): Cut? {
        val key = "${System.identityHashCode(page)}|$clockScale|$off"
        synchronized(made) { if (made.containsKey(key)) return made[key] }
        val model = runCatching { model(ctx) }.onFailure { Glog.w("Depth model", it); status = "Couldn't download the depth model (${it.message})" }.getOrNull()
            ?: return null
        val out = runCatching { make(model, page, clockScale, off) }.onFailure { Glog.w("Depth effect", it); status = "Depth effect failed: ${it.message}" }.getOrNull()
        synchronized(made) { made[key] = out }
        return out
    }

    @Synchronized private fun model(ctx: android.content.Context): java.io.File {
        val f = modelFile(ctx)
        if (f.length() == MODEL_SIZE) return f
        f.parentFile?.mkdirs()
        status = "Downloading the depth model (33 MB)…"
        Glog.i("Depth: downloading the model")
        val part = java.io.File(f.path + ".part")
        var url = java.net.URL(MODEL_URL)
        repeat(5) {
            val c = url.openConnection() as java.net.HttpURLConnection
            c.instanceFollowRedirects = false; c.connectTimeout = 10_000; c.readTimeout = 30_000
            try {
                val code = c.responseCode
                if (code in 300..399) { url = java.net.URL(url, c.getHeaderField("Location")); return@repeat }
                check(code == 200) { "HTTP $code" }
                c.inputStream.use { inp -> part.outputStream().use { inp.copyTo(it, 1 shl 16) } }
            } finally { c.disconnect() }
            check(part.length() == MODEL_SIZE) { "incomplete download (${part.length()} bytes)" }
            check(part.renameTo(f)) { "couldn't save it" }
            status = ""
            Glog.i("Depth: model ready")
            return f
        }
        error("too many redirects")
    }

    private fun make(model: java.io.File, page: ImageBitmap, clockScale: Float, off: Float): Cut? {
        val t0 = android.os.SystemClock.uptimeMillis()
        var src = page.asAndroidBitmap()
        if (src.config != Bitmap.Config.ARGB_8888) src = src.copy(Bitmap.Config.ARGB_8888, false)
        // 1. Depth: the picture squeezed to 256 × 256 for the model (near = large values).
        val n = 256
        val sq = Bitmap.createScaledBitmap(src, n, n, true)
        val sp = IntArray(n * n); sq.getPixels(sp, 0, n, 0, 0, n, n); sq.recycle()
        val input = java.nio.ByteBuffer.allocateDirect(n * n * 3 * 4).order(java.nio.ByteOrder.nativeOrder())
        for (c in sp) {
            input.putFloat((((c shr 16) and 255) / 255f - 0.485f) / 0.229f)
            input.putFloat((((c shr 8) and 255) / 255f - 0.456f) / 0.224f)
            input.putFloat(((c and 255) / 255f - 0.406f) / 0.225f)
        }
        input.rewind()
        val raw = Array(1) { Array(n) { FloatArray(n) } }
        // Loaded for this one picture and closed again straight after (it takes ~70 MB while it runs).
        lastRunAt = System.currentTimeMillis()
        org.tensorflow.lite.Interpreter(model, org.tensorflow.lite.Interpreter.Options().setNumThreads(2)).use { it.run(input, raw) }
        // 2. To the working size (the photo's shape), 0..1 between the 2nd and 98th percentile.
        val w = 384; val h = (w * src.height / src.width.coerceAtLeast(1)).coerceAtLeast(8)
        val d = FloatArray(w * h)
        for (y in 0 until h) for (x in 0 until w) {
            val fx = (x + 0.5f) * n / w - 0.5f; val fy = (y + 0.5f) * n / h - 0.5f
            val x0 = fx.toInt().coerceIn(0, n - 1); val y0 = fy.toInt().coerceIn(0, n - 1)
            val x1 = (x0 + 1).coerceAtMost(n - 1); val y1 = (y0 + 1).coerceAtMost(n - 1)
            val ax = (fx - x0).coerceIn(0f, 1f); val ay = (fy - y0).coerceIn(0f, 1f)
            val r0 = raw[0][y0]; val r1 = raw[0][y1]
            d[y * w + x] = (r0[x0] * (1 - ax) + r0[x1] * ax) * (1 - ay) + (r1[x0] * (1 - ax) + r1[x1] * ax) * ay
        }
        val sorted = d.copyOf().also { it.sort() }
        val lo = sorted[(sorted.size * 0.02f).toInt()]; val hi = sorted[(sorted.size * 0.98f).toInt()]
        for (i in d.indices) d[i] = ((d[i] - lo) / (hi - lo).coerceAtLeast(1e-6f)).coerceIn(0f, 1f)
        // 3. The far part at the top: the depth that the top of the picture mostly has.
        val topRows = (h / 20).coerceAtLeast(2)
        val top = FloatArray(topRows * w) { d[it] }.also { it.sort() }
        val far = top[(top.size * 0.6f).toInt()]
        val near = BooleanArray(w * h) { d[it] > far + 0.1f }
        // 4. The outline sharpened: the sky grown from the top over smooth colour, as far as depth allows.
        val small = Bitmap.createScaledBitmap(src, w, h, true)
        val px = IntArray(w * h); small.getPixels(px, 0, w, 0, 0, w, h); small.recycle()
        val r = FloatArray(w * h); val g = FloatArray(w * h); val b = FloatArray(w * h)
        for (i in px.indices) { val c = px[i]; r[i] = ((c shr 16) and 255).toFloat(); g[i] = ((c shr 8) and 255).toFloat(); b[i] = (c and 255).toFloat() }
        repeat(2) { box3(r, w, h); box3(g, w, h); box3(b, w, h) }
        fun diff(i: Int, j: Int) = maxOf(kotlin.math.abs(r[i] - r[j]), kotlin.math.abs(g[i] - g[j]), kotlin.math.abs(b[i] - b[j]))
        val sky = BooleanArray(w * h)
        val queue = IntArray(w * h); var head = 0; var tail = 0
        for (x in 0 until w) if (!near[x]) { sky[x] = true; queue[tail++] = x }
        while (head < tail) {
            val i = queue[head++]; val x = i % w; val y = i / w
            fun visit(j: Int) { if (!sky[j] && d[j] < far + 0.15f && diff(i, j) < 4.5f) { sky[j] = true; queue[tail++] = j } }
            if (x > 0) visit(i - 1); if (x < w - 1) visit(i + 1); if (y > 0) visit(i - w); if (y < h - 1) visit(i + w)
        }
        val fgm = BooleanArray(w * h) { near[it] && !sky[it] }
        // 5. Worth it? Open sky at the top, and the foreground covering the clock's lower part but not all of it.
        val x0 = (clockSide(clockScale) * w).toInt(); val x1 = w - x0
        val y0 = (clockTop(clockScale, off) * h).toInt(); val y1 = (clockBottom(clockScale, off) * h).toInt().coerceAtMost(h)
        val band = y0 + (y1 - y0) * 35 / 100
        var inClock = 0; var clockPx = 0; var inBand = 0; var bandPx = 0; var topNear = 0
        for (y in y0 until y1) for (x in x0 until x1) {
            clockPx++; if (fgm[y * w + x]) inClock++
            if (y < band) { bandPx++; if (fgm[y * w + x]) inBand++ }
        }
        for (i in 0 until topRows * w) if (fgm[i]) topNear++
        // Open sky: far and smooth (a sky changes colour slowly; leaves, rock and fabric don't).
        var skyTop = 0
        for (x in 1 until w - 1) if (sky[x] && diff(x, x - 1) < 4.5f && diff(x, x + 1) < 4.5f && diff(x, x + w) < 4.5f) skyTop++
        val share = if (clockPx == 0) 0f else inClock.toFloat() / clockPx
        val bandShare = if (bandPx == 0) 0f else inBand.toFloat() / bandPx
        val topShare = topNear.toFloat() / (topRows * w)
        val open = skyTop.toFloat() / w
        Glog.i("Depth effect: far ${"%.2f".format(far)}, open sky ${"%.0f".format(open * 100)}%, top ${"%.0f".format(topShare * 100)}% near, " +
            "${"%.0f".format(share * 100)}% of the clock behind (${android.os.SystemClock.uptimeMillis() - t0} ms)")
        if (far > 0.12f || open < 0.5f || topShare > 0.4f || share < 0.015f || share > 0.45f || bandShare > 0.35f) return null
        // 6. The cut-out, only the part around the clock (not a whole screen kept in memory), with a soft edge.
        val a = FloatArray(w * h) { if (fgm[it]) 1f else 0f }
        box3(a, w, h)
        val m = IntArray(w * h) { (((a[it] * a[it] * (3 - 2 * a[it])) * 255).toInt() shl 24) or 0xFFFFFF }
        val mask = Bitmap.createBitmap(m, w, h, Bitmap.Config.ARGB_8888)
        val left = clockSide(clockScale) * 0.8f; val right = 1f - left; val bottom = (clockBottom(clockScale, off) + 0.20f).coerceAtMost(1f)  // (Room for the clock moved down under the music island.)
        val l = (left * src.width).toInt(); val rr = (right * src.width).toInt(); val bt = (bottom * src.height).toInt()
        val out = Bitmap.createBitmap(rr - l, bt, Bitmap.Config.ARGB_8888)
        val cv = android.graphics.Canvas(out)
        cv.drawBitmap(src, android.graphics.Rect(l, 0, rr, bt), android.graphics.Rect(0, 0, rr - l, bt), null)
        val ml = left * w; val mr = right * w; val mb = bottom * h
        cv.drawBitmap(mask, android.graphics.Rect(ml.toInt(), 0, mr.roundToInt().coerceAtMost(w), mb.roundToInt().coerceAtMost(h)), android.graphics.Rect(0, 0, rr - l, bt),
            android.graphics.Paint(android.graphics.Paint.FILTER_BITMAP_FLAG).apply { xfermode = android.graphics.PorterDuffXfermode(android.graphics.PorterDuff.Mode.DST_IN) })
        mask.recycle()
        if (src !== page.asAndroidBitmap()) src.recycle()
        val img = out.copy(Bitmap.Config.ARGB_8888, false).also { out.recycle(); it.prepareToDraw() }.asImageBitmap()
        return Cut(img, left, right, bottom)
    }

    private fun box3(a: FloatArray, w: Int, h: Int) {
        val t = FloatArray(a.size)
        for (y in 0 until h) for (x in 0 until w) {
            val i = y * w + x
            t[i] = (a[i] + a[if (x > 0) i - 1 else i] + a[if (x < w - 1) i + 1 else i]) / 3f
        }
        for (y in 0 until h) for (x in 0 until w) {
            val i = y * w + x
            a[i] = (t[i] + t[if (y > 0) i - w else i] + t[if (y < h - 1) i + w else i]) / 3f
        }
    }
}

/** How far the large clock's digits are moved up under the date (dp at size 1): the tall font's, and the usual one's. */
private const val CLOCK_UP_TALL = 46f
private const val CLOCK_UP = 20f

/** How the large clock is drawn: plain white, or exactly as the dock's own glass / plate is drawn. */
internal fun clockLook(st: Settings): String =
    // With the theme: the digits look like the dock in every theme (black on Black AMOLED, white on Black on white).
    if (st.bgClockStyle == "white") "white"
    // Still Glass whatever the theme (and no blur).
    else if (st.bgClockStyle == "still") "water_still" else themeLook(st)

/** The theme's look for things drawn like the dock's glass: Black AMOLED and Black on white keep the dock itself
 *  clear (matte), but the clock and the island take the theme's black or white (they followed the clear dock). */
internal fun themeLook(st: Settings): String = if (st.theme == "amoled" || st.theme == "bow") st.theme else st.dockStyle

/** The large clock over your own background (date above, time below), with the depth cut-out drawn over it. */
@Composable
fun BigClock(st: Settings, s: Float, inSaver: Boolean = false,
    /** Hands and hour marks in place of the digits (*Clock style* → Analog): the screensaver's own choice when it draws it. */
    analog: Boolean = st.bgClockAnalog,
    /** Drawn by a screensaver (either kind): only there the analog clock may move with the videos. The home page's own
     *  clock stays composed under the screensaver on the home screen, and went to a side with it. */
    onSaver: Boolean = inSaver) {
    val k = st.bgClockSize
    val off = st.bgClockOffset
    // Like a phone's lock screen: no AM / PM (it made the clock much wider).
    fun now() = clockText(st.clock24h).replace(Regex("\\s*[AaPp]\\.?[Mm]\\.?$"), "")
    val time by produceState(now(), st.clock24h) { while (true) { value = now(); delay(5_000) } }
    val date by produceState(bigDate(), Unit) { while (true) { value = bigDate(); delay(60_000) } }
    // (*Large clock in this colour*, the floating icons: plain digits and date in their plate's colour, solid enough to read.)
    // (Glass digits, With the theme or Still Glass, keep their glass and take the colour as a tint on it: his "why solid".)
    val own = clockLook(st)
    val glassDigits = own == "liquid" || own == "clear" || own.startsWith("water")
    // (Strong: his "the Still Glass clock isn't taking the colour". It is laid over the glass at its own strength, apart
    // from *Glass opacity*: inside the picture's layer it faded with it, to a tenth at his 10 %.)
    val wash = TileSkin.clock.value?.takeIf { glassDigits }?.let { it.copy(alpha = (it.alpha * 1.8f).coerceIn(0.5f, 0.9f)) }
    val skin = TileSkin.clock.value?.takeIf { !glassDigits }?.let { it.copy(alpha = (0.35f + 0.65f * it.alpha).coerceAtMost(1f)) }
    val look = if (skin != null) "white" else own
    val shade = TextStyle(shadow = Shadow(Color.Black.copy(alpha = 0.28f), blurRadius = 18f))
    // The music island at the top (the screensaver's, or the home screen's over your own background): the date and
    // time move down below it while a song plays, so the two never overlap (further while it is open).
    val song by com.glasslauncher.tv.data.NowPlaying.track.collectAsState()
    val island = st.musicOn && st.musicIsland && (song != null || MusicUi.islandOpen.value) && (inSaver || com.glasslauncher.tv.saver.HomeSaver.state.value == 1 || (st.islandHome && MusicUi.dockApp.value == null))
    val tall = if (MusicUi.islandOpen.value) 118f else 40f
    // Where the island ends (dp): its place from the top, and its height at its size (open: as it says it is, with or
    // without the line of time and weather above the song).
    val islandEnd = if (!island) 0f else ((if (st.islandAttached) 0f else 14f) + st.islandOffset) * s + (if (MusicUi.islandOpen.value) MusicUi.islandTall.value else 46f) * st.islandScale * s
    // (Only the date and time move: the depth cut-out is the photo itself, and it slid down with the clock.)
    androidx.compose.foundation.layout.BoxWithConstraints(Modifier.fillMaxSize()) {
        val h = maxHeight
        // (Never under the island: a clock moved up, a bigger island or the open one reached into the date and the
        // digits (his report). The clock goes down by what it takes to clear it, or by its usual step when that is more.)
        val clear = if (island) (islandEnd + 8f * s - (h * clockTop(k, off)).value).coerceAtLeast(0f) else 0f
        val drop by androidx.compose.animation.core.animateFloatAsState(if (island) maxOf((st.islandOffset + tall * st.islandScale) * s, clear) else 0f,
            androidx.compose.animation.core.spring(0.78f, 260f), label = "clockDrop")
        // Its own layer: drawn again only when it changes (the time, or the picture in glass digits), not with
        // every frame of the page around it. White digits are kept as a ready texture (their soft shadow is costly).
        // The analog clock (his ask): hands and hour marks with nothing behind them, in the middle like the digits or
        // at a side, at the same height (*Clock place* moves it up and down). It keeps clear of the island only in
        // the middle: at a side nothing is above it.
        if (analog) {
            // (*Moves*, the default: on the screensaver another place with each video, like Apple's clock there, which
            // also spares the screen; over the background, which is no screensaver, it stays in the middle.)
            // (Netflix's style writes its lines at the top left: the clock keeps out of that corner while any of them shows.
            // And it only moves with videos and photos: posters and trailers give no such beat, there it is the middle.)
            val lines = if (onSaver) st.saverStyle == "netflix" && (st.saverClock || st.saverDate || st.saverWeather || st.saverPlace)
                else st.bgInfoStyle == "netflix" && (st.bgMode == "photos" || st.bgMode == "aerial") && (st.bgInfo || st.bgInfoClock || st.bgInfoDate || st.bgInfoWeather)
            val kept = remember { arrayOf("middle") }
            val asked = st.bgClockAnalogPos
            val place = (if (asked != "move") asked else if (!onSaver || st.saverMode !in setOf("aerial", "photos")) "middle"
                else remember(com.glasslauncher.tv.saver.SaverControl.videoRev.intValue, lines) { ((if (lines) listOf("middle", "right") else listOf("left", "middle", "right")) - kept[0]).random().also { kept[0] = it } })
                .let { if (it == "left" && lines) "right" else it }
            val ink = TileSkin.clock.value?.copy(alpha = 1f) ?: Color.White
            androidx.compose.animation.Crossfade(place, animationSpec = tween(900), label = "analogPlace") { side ->
                Column(Modifier.fillMaxWidth().padding(top = h * clockTop(k, off), start = androidx.compose.ui.unit.Dp(56 * s), end = androidx.compose.ui.unit.Dp(56 * s))
                    .graphicsLayer { if (side == "middle") translationY = drop * density; compositingStrategy = CompositingStrategy.Offscreen },
                    horizontalAlignment = when (side) { "left" -> Alignment.Start; "right" -> Alignment.End; else -> Alignment.CenterHorizontally }) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        AnalogClock(androidx.compose.ui.unit.Dp(150 * s * k), ink)
                        androidx.compose.foundation.layout.Box(Modifier.size(androidx.compose.ui.unit.Dp(9 * s * k)))
                        Text(date, color = ink.copy(alpha = 0.97f), style = TextStyle(fontSize = (13 * s * k).sp, fontWeight = FontWeight.Bold,
                            shadow = Shadow(Color.Black.copy(alpha = 0.7f), offset = Offset(0f, 2f * s), blurRadius = 5f * s)))
                    }
                }
            }
        }
        else Column(Modifier.fillMaxWidth().padding(top = h * clockTop(k, off))
            .graphicsLayer { translationY = drop * density; if (look == "white") compositingStrategy = CompositingStrategy.Offscreen },
            horizontalAlignment = Alignment.CenterHorizontally) {
            // The Glass style (Still Glass) looks like Apple's lock screen: tall narrow digits of thick glass, the date in
            // the picture's own colour.
            val apple = st.bgClockStyle == "still"
            // Its tall narrow digits in every look (*Tall digits*, on: his ask; off: the wide ones the other looks had).
            val tallFont = apple || st.bgClockTall
            val small = if (tallFont) TextStyle(fontSize = (14 * s * k).sp, fontWeight = FontWeight.SemiBold)
                else TextStyle(fontSize = (12 * s * k).sp, fontWeight = FontWeight.SemiBold)
            // (Narrowed a little more than the font itself: Apple's digits are tall and close together.)
            // (Its line trimmed to the digits themselves: Oswald's tall line put a gap under the date (his photo).)
            val big = if (tallFont) TextStyle(fontFamily = ClockTall, fontSize = (132 * s * k).sp, lineHeight = (118 * s * k).sp, fontWeight = FontWeight.Medium, letterSpacing = (0.5f * s * k).sp,
                    textGeometricTransform = androidx.compose.ui.text.style.TextGeometricTransform(scaleX = 0.84f),
                    lineHeightStyle = androidx.compose.ui.text.style.LineHeightStyle(androidx.compose.ui.text.style.LineHeightStyle.Alignment.Center, androidx.compose.ui.text.style.LineHeightStyle.Trim.Both))
                else TextStyle(fontSize = (118 * s * k).sp, lineHeight = (118 * s * k).sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-2 * s * k).sp,
                    lineHeightStyle = androidx.compose.ui.text.style.LineHeightStyle(androidx.compose.ui.text.style.LineHeightStyle.Alignment.Center, androidx.compose.ui.text.style.LineHeightStyle.Trim.Both))
            // The date in the same style as the time.
            // Frosted is the blurred glass; Still, Dynamic and Clear stay sharp (all of them were blurred, and the
            // theme's clock looked the same in every theme).
            val blurOn = st.blurRadius > 0 && look == "liquid"
            // The date is always white, with a clear shadow just under its letters (the wide soft one left it unreadable
            // over a bright sky). (Its own switch, *White date*, was removed: his ask.)
            val dateColor = skin ?: if (apple) pictureTint() else Color.White.copy(alpha = 0.95f)
            Text(date, color = dateColor, style = small.merge(TextStyle(shadow =
                Shadow(Color.Black.copy(alpha = if (apple) 0.35f else 0.6f), offset = Offset(0f, (if (apple) 1.5f else 2f) * s), blurRadius = (if (apple) 6f else 5f) * s))))
            // The digits right under the date, the same small gap in every look (his ask: it was wider with plain digits
            // than with glass ones, and wider again in a colour). Both fonts leave room above their digits in the line:
            // each is moved up by its own share ([CLOCK_UP]) so the tops of the digits end at the same place.
            val up = Modifier.offset(y = androidx.compose.ui.unit.Dp(-(if (tallFont) CLOCK_UP_TALL else CLOCK_UP) * s * k))
            if (look == "white") Text(time, color = skin ?: Color.White.copy(alpha = 0.94f), style = big.merge(shade), modifier = up)
            else Box(up) {
                ThemedNumerals(time, big, look, blurOn = blurOn, saver = inSaver, blurDp = st.blurRadius * 0.45f, opacity = st.bgClockGlass / 100f, apple = apple, wash = wash)
            }
        }
        // Depth: the subject drawn again over the clock, only where the clock is.
        val cut = if (inSaver) null else Depth.fg.value
        val a by animateFloatAsState(if (cut != null) 1f else 0f, tween(450), label = "depth")
        val last = remember { arrayOfNulls<Depth.Cut>(1) }
        if (cut != null) last[0] = cut
        val c = last[0]
        // With the Slide animation the page's side shade is drawn over the picture (not baked in): the cut-out gets
        // the same shade, only on itself (its own layer), so it matches the photo under it exactly.
        val sideOnTop = st.slideAnim != "fade"
        if (c != null && a > 0.01f) Canvas(Modifier.fillMaxSize().graphicsLayer {
            alpha = a; if (sideOnTop) compositingStrategy = CompositingStrategy.Offscreen
        }) {
            val l = c.left * size.width; val r = c.right * size.width; val b = c.bottom * size.height
            drawImage(c.img, dstOffset = IntOffset(l.roundToInt(), 0), dstSize = IntSize((r - l).roundToInt(), b.roundToInt()), filterQuality = FilterQuality.Low)
            if (sideOnTop) drawImage(Scrims.side, dstSize = IntSize(size.width.toInt(), size.height.toInt()), filterQuality = FilterQuality.Low, blendMode = BlendMode.SrcAtop)
        }
    }
}

/**
 * A plain analog clock: twelve marks (the quarters longer and bolder), an hour and a minute hand with round ends and
 * a small hub, each with a soft shadow just under it so they read on any picture. Nothing behind them, no numbers, no
 * second hand: it is drawn again twice a minute, not every second (a second hand would redraw the screen for nothing).
 */
@Composable
private fun AnalogClock(size: androidx.compose.ui.unit.Dp, ink: Color) {
    val now by produceState(java.util.Calendar.getInstance(), Unit) { while (true) { value = java.util.Calendar.getInstance(); delay(30_000 - System.currentTimeMillis() % 30_000 + 50) } }
    Canvas(Modifier.size(size)) {
        val r = this.size.minDimension / 2f; val c = Offset(this.size.width / 2f, this.size.height / 2f)
        val minute = now.get(java.util.Calendar.MINUTE) + now.get(java.util.Calendar.SECOND) / 60f
        val hour = now.get(java.util.Calendar.HOUR) + minute / 60f
        fun at(turn: Float, len: Float) = Offset(c.x + kotlin.math.sin(turn * 2 * Math.PI).toFloat() * len, c.y - kotlin.math.cos(turn * 2 * Math.PI).toFloat() * len)
        // Everything twice: a dark copy a little lower first (the shadow), then the ink.
        for (pass in 0..1) {
            // (Bolder and with a deeper shadow than at first: his "a little clearer".)
            val col = if (pass == 0) Color.Black.copy(alpha = 0.5f) else ink
            val d = if (pass == 0) Offset(0f, r * 0.03f) else Offset.Zero
            for (i in 0 until 12) {
                val q = i % 3 == 0
                drawLine(col.copy(alpha = col.alpha * (if (q) 1f else 0.8f)), at(i / 12f, r * (if (q) 0.80f else 0.87f)) + d, at(i / 12f, r * 0.96f) + d,
                    strokeWidth = r * (if (q) 0.05f else 0.03f), cap = androidx.compose.ui.graphics.StrokeCap.Round)
            }
            drawLine(col, c + d, at(hour / 12f, r * 0.5f) + d, strokeWidth = r * 0.095f, cap = androidx.compose.ui.graphics.StrokeCap.Round)
            drawLine(col, c + d, at(minute / 60f, r * 0.76f) + d, strokeWidth = r * 0.065f, cap = androidx.compose.ui.graphics.StrokeCap.Round)
            drawCircle(col, r * 0.075f, c + d)
        }
        drawCircle(Color.Black.copy(alpha = 0.45f), r * 0.022f, c)
    }
}

/**
 * The large clock's painted digits (their shape, rim, shade and the glass's height map), kept between visits to the
 * page. They were painted again every time the clock was made: on the way back from the Library, from an app's rows or
 * from the screensaver that was 40 ms (With the theme) to 70 ms (Still Glass) of one frame on the main thread, the
 * heaviest frame of those returns over your own background. Only the last two (this minute's, and the one before or the
 * screensaver's): a set is a few megabytes.
 */
internal object ClockArt {
    private val made = object : LinkedHashMap<String, Art>(4, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Art>?) = size > 2
    }
    @Synchronized fun get(key: String, make: () -> Art): Art = made[key] ?: make().also { made[key] = it }
    @Synchronized fun clear() = made.clear()
}

/**
 * The digits made the way the dock is drawn in each theme:
 *  - Frosted Glass: the blurred picture behind, darkened by the dock's own tint;
 *  - Clear: the blurred picture with the clear theme's light veil;
 *  - Still / Dynamic Glass: the sharp picture, slightly magnified like the dock's glass bends it, no tint;
 *  - Black AMOLED: the dock's black; Black on white: the dock's soft off-white.
 * A bright edge along the top of every stroke and a faint dark one underneath give the glass its rim (from the
 * filled digits themselves, so no inner outlines show where the font's strokes overlap).
 */
@Composable
private fun ThemedNumerals(text: String, style: TextStyle, look: String, blurOn: Boolean, rim: Boolean = true, saver: Boolean = false, blurDp: Float = 0f, opacity: Float = 1f, apple: Boolean = false,
    /** A colour laid on the glass digits (the floating icons' *Large clock in this colour*). */
    wash: Color? = null) {
    val env = LocalGlassEnv.current
    // The screen's size (the screensaver has no home page around it to give it).
    val rootView = androidx.compose.ui.platform.LocalView.current.rootView
    val tm = androidx.compose.ui.text.rememberTextMeasurer()
    val density = androidx.compose.ui.platform.LocalDensity.current
    // The digits' shape and their rim are painted once (when the time changes), not on every frame. Each frame
    // then draws the picture through that shape in one pass (a shader, no extra layer, no blur pass): cheap enough
    // to follow every new copy of a video, in step with the dock's glass.
    // (Kept between visits, see ClockArt: the clock is made again whenever the page comes back, and painting its digits
    // took 40-70 ms of that frame.)
    val art = remember(text, style, rim, apple) { ClockArt.get("$text|${style.hashCode()}|$rim|$apple|${density.density}|${density.fontScale}") {
        val layout = tm.measure(text, style)
        val w = layout.size.width.coerceAtLeast(1); val h = layout.size.height.coerceAtLeast(1)
        // (Thick glass: a wider, brighter rim.)
        val edge = (if (apple) 2f else 1.6f) * density.density
        fun paint(block: androidx.compose.ui.graphics.drawscope.DrawScope.() -> Unit): ImageBitmap =
            ImageBitmap(w, h).also { img ->
                androidx.compose.ui.graphics.drawscope.CanvasDrawScope().draw(density, androidx.compose.ui.unit.LayoutDirection.Ltr,
                    androidx.compose.ui.graphics.Canvas(img), androidx.compose.ui.geometry.Size(w.toFloat(), h.toFloat()), block)
                img.prepareToDraw()
            }
        val mask = paint { drawText(layout, color = Color.White) }
        // The rim: light along the top of each stroke, a little shadow along the bottom (like the Still Glass rim),
        // painted at twice the size (drawn down to the digits' size, see below).
        // (Only the sizes the style sets: an unset one (the date has no line height) can't be doubled, and doubling it
        // threw "Cannot perform operation for Unspecified type" and closed Glassio.)
        fun twice(u: androidx.compose.ui.unit.TextUnit) = if (u != androidx.compose.ui.unit.TextUnit.Unspecified) u * 2 else u
        val big = style.copy(fontSize = twice(style.fontSize), lineHeight = twice(style.lineHeight), letterSpacing = twice(style.letterSpacing))
        val layout2 = tm.measure(text, big)
        fun paint2(block: androidx.compose.ui.graphics.drawscope.DrawScope.() -> Unit): ImageBitmap =
            ImageBitmap(w * 2, h * 2).also { img ->
                androidx.compose.ui.graphics.drawscope.CanvasDrawScope().draw(density, androidx.compose.ui.unit.LayoutDirection.Ltr,
                    androidx.compose.ui.graphics.Canvas(img), androidx.compose.ui.geometry.Size(w * 2f, h * 2f), block)
                img.prepareToDraw()
            }
        // Each edge fades from the digit's outline inwards (a copy shifted a little further each step takes away a part
        // more), like a light on glass: a flat band of one brightness ended in a hard cut on its inner side, which
        // showed as steps along every slope and square ends (his photo, still "pixelated" after the 2x paint).
        fun androidx.compose.ui.graphics.drawscope.DrawScope.fadingEdge(color: Color, dir: Float) {
            drawText(layout2, color = color)
            val steps = floatArrayOf(0.35f, 0.40f, 0.50f, 0.60f, 1f)
            steps.forEachIndexed { i, cut ->
                drawText(layout2, color = Color.Black.copy(alpha = cut), topLeft = Offset(0f, dir * edge * 2 * (i + 1) / steps.size * 1.5f), blendMode = BlendMode.DstOut)
            }
        }
        val rimImg = if (rim) paint2 {
            fadingEdge(Color.White.copy(alpha = if (apple) 0.7f else 0.85f), 1f)
            // (Thick glass: only a faint line round each digit; the edge's light is the picture's own, see CLOCK_LENS_SKSL.)
            if (apple) drawText(layout2, color = Color.White.copy(alpha = 0.3f), drawStyle = androidx.compose.ui.graphics.drawscope.Stroke(width = 1.2f * density.density * 2))
        } else null
        val shadeImg = if (rim) paint2 { fadingEdge(Color.Black.copy(alpha = if (apple) 0.42f else 0.26f), -1f) } else null
        // The glass's shape as a height map for the refraction: the digits blurred (made small and drawn back up),
        // flat inside and sloping at the edges like a rounded slab.
        // (A real blur, three box passes: a map only made small and drawn back up sloped in straight pieces, and the
        // picture bent in visible steps.)
        val height = if (apple) android.graphics.Bitmap.createBitmap(w, h, android.graphics.Bitmap.Config.ARGB_8888).also { hb ->
            // (A narrow slope: all the bending is in a band along the edges, the middle stays flat.)
            val soft = preBlurred(mask, 8f * density.density).asAndroidBitmap()
            android.graphics.Canvas(hb).drawBitmap(soft, null, android.graphics.Rect(0, 0, w, h), android.graphics.Paint(android.graphics.Paint.FILTER_BITMAP_FLAG))
        } else null
        Art(mask, rimImg, shadeImg, height)
    } }
    val (mask, rimImg, shadeImg) = art
    // Refraction (Android 13+): the picture inside the digits bends along their edges like light through thick glass.
    val lens = remember(art.height) {
        if (art.height == null || android.os.Build.VERSION.SDK_INT < 33) null
        else runCatching { android.graphics.RuntimeShader(CLOCK_LENS_SKSL) to android.graphics.BitmapShader(art.height, android.graphics.Shader.TileMode.CLAMP, android.graphics.Shader.TileMode.CLAMP)
            .also { it.filterMode = android.graphics.BitmapShader.FILTER_MODE_LINEAR } }.getOrNull()
    }
    val lensPaint = remember { android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG) }
    // A state, so the picture in the digits follows them when the page moves (down to the Library and back):
    // it stayed where it was until the next picture came.
    val posS = remember { androidx.compose.runtime.mutableStateOf(Offset.Zero) }
    val size = with(density) { androidx.compose.ui.unit.DpSize(mask.width.toDp(), mask.height.toDp()) }
    val glass = look == "liquid" || look == "clear" || look.startsWith("water")
    // The dock's own tint for this theme, as a colour filter on the same pass.
    val tint = remember(look) {
        when (look) {
            // Frosted: milky, like the frosted dock (blurred, a white veil through it).
            "liquid" -> android.graphics.ColorMatrixColorFilter(floatArrayOf(0.72f, 0f, 0f, 0f, 58f, 0f, 0.72f, 0f, 0f, 58f, 0f, 0f, 0.72f, 0f, 58f, 0f, 0f, 0f, 1f, 0f))
            // Clear: sharp, with the clear theme's light veil.
            "clear" -> android.graphics.ColorMatrixColorFilter(floatArrayOf(0.88f, 0f, 0f, 0f, 28f, 0f, 0.88f, 0f, 0f, 28f, 0f, 0f, 0.88f, 0f, 28f, 0f, 0f, 0f, 1f, 0f))
            else -> null
        }
    }
    val m = remember { android.graphics.Matrix() }
    val paint = remember { android.graphics.Paint(android.graphics.Paint.FILTER_BITMAP_FLAG or android.graphics.Paint.ANTI_ALIAS_FLAG or android.graphics.Paint.DITHER_FLAG) }
    // Glass blur (Settings): the same blur as the glass, made on the GPU from the sharp picture (the small blurred
    // copies, scaled up this much, came out in blocks).
    // (The screensaver has no glass environment of its own: the setting itself.)
    val blurPx = if (blurOn && glass) (if (env.blurDp > 0f) env.blurDp else blurDp) * density.density else 0f
    val blur = remember(blurPx) {
        if (blurPx < 0.5f || android.os.Build.VERSION.SDK_INT < 31) null
        else android.graphics.RenderEffect.createBlurEffect(blurPx, blurPx, android.graphics.Shader.TileMode.CLAMP).asComposeRenderEffect()
    }
    // A still picture (not a video): blurred once, in the background, and drawn as it is. Blurred live on the
    // graphics chip, the blur was done again in every frame anything else on screen moved (the island's scrolling
    // name, a progress bar): ~12 ms more per frame, and the home screen over a photo felt heavy.
    val stillPic = if (!saver && blur != null && !VideoFrames.showing.value) env.sharp ?: env.bmp else null
    val pre by androidx.compose.runtime.produceState<ImageBitmap?>(null, stillPic, blurPx) {
        value = null
        val src = stillPic ?: return@produceState
        value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) { runCatching { preBlurred(src, blurPx) }.getOrNull() }
    }
    val liveBlur = if (pre != null) null else blur
    val fill = if (look == "bow") Color(0xF2E8E4DC) else Color.Black.copy(alpha = 0.94f)
    // Drawn like the Still Glass: the full-size sharp picture behind (the page's own, or the video's copy), a little
    // magnified like the glass bends it, then cut to the digits; the theme's tint on top of it.
    Box(Modifier.size(size).onGloballyPositioned { posS.value = it.positionInRoot() }
        .graphicsLayer { if (glass) compositingStrategy = CompositingStrategy.Offscreen }) {
        // Opacity (Settings): the picture in the digits fades, the rim stays: clearer glass.
        // (The opacity goes into each draw itself, not into a layer of its own: below 100 % that layer was one more
        // off-screen picture made at every redraw of the digits, and the island opening over the clock was slow with it:
        // his report, and his eyes on the build with this change. Only the live blur still needs the layer.)
        val layered = liveBlur != null
        if (glass) Canvas(Modifier.matchParentSize().then(if (layered) Modifier.graphicsLayer { renderEffect = liveBlur; alpha = opacity } else Modifier)) {
            val oa = if (layered) 1f else opacity
            val pos = arrayOf(posS.value)
            val video = VideoFrames.showing.value
            // On the screensaver: live copies of its own video (com.glasslauncher.tv.saver.SaverFrames).
            val pic = if (saver) com.glasslauncher.tv.saver.SaverFrames.sharp.value
                else if (video && VideoFrames.tooSlow.value) null else (if (video) VideoFrames.sharp.value ?: VideoFrames.soft.value else null) ?: pre ?: env.sharp ?: env.bmp
            val rootW = if (env.rootW > 0) env.rootW else rootView.width
            val rootH = if (env.rootH > 0) env.rootH else rootView.height
            // No picture to show through (the screensaver's own videos): see-through glass, the video behind it
            // seen through a light tint of the theme.
            if (pic == null || rootW <= 0) drawRect(Color.White.copy(alpha = oa * when (look) { "liquid" -> 0.55f; "clear" -> 0.45f; else -> 0.36f }))
            if (pic != null && rootW > 0) {
                val mag = 1.06f
                val sc0 = max(rootW / pic.width.toFloat(), rootH / pic.height.toFloat()) * (if (saver) com.glasslauncher.tv.saver.SaverFrames.still.value?.zoom?.value ?: 1f else 1f)
                val cx = pos[0].x + this.size.width / 2f; val cy = pos[0].y + this.size.height / 2f
                val pan = if (saver) (com.glasslauncher.tv.saver.SaverFrames.still.value?.pan?.value ?: 0f) * rootW else 0f
                val ox = cx + ((rootW - pic.width * sc0) / 2f + pan - cx) * mag - pos[0].x
                val oy = cy + ((rootH - pic.height * sc0) / 2f - cy) * mag - pos[0].y
                m.reset(); m.setScale(sc0 * mag, sc0 * mag); m.postTranslate(ox, oy)
                paint.colorFilter = tint
                paint.alpha = (oa * 255).roundToInt(); lensPaint.alpha = paint.alpha
                val bent = lens != null && android.os.Build.VERSION.SDK_INT >= 33 && runCatching {
                    val (rs, hs) = lens
                    // (Smooth sampling: a shader's picture is read pixel by pixel otherwise, and the small video copy,
                    // enlarged, showed in squares.)
                    val bg = android.graphics.BitmapShader(pic.asAndroidBitmap(), android.graphics.Shader.TileMode.CLAMP, android.graphics.Shader.TileMode.CLAMP)
                        .also { it.setLocalMatrix(m); it.filterMode = android.graphics.BitmapShader.FILTER_MODE_LINEAR }
                    rs.setInputShader("bg", bg); rs.setInputShader("hmap", hs)
                    rs.setFloatUniform("k", 26f * density.density)
                    lensPaint.shader = rs
                    drawIntoCanvas { it.nativeCanvas.drawRect(0f, 0f, this.size.width, this.size.height, lensPaint) }
                }.isSuccess
                if (!bent) drawIntoCanvas { it.nativeCanvas.drawBitmap(pic.asAndroidBitmap(), m, paint) }
                // Thick glass is lighter than what is behind it (Apple's digits look milky against the picture).
                if (apple) drawRect(Color.White.copy(alpha = 0.1f * oa))
                // Between two videos the background fades through black: the digits darken with it.
                val d = if (saver) com.glasslauncher.tv.saver.SaverFrames.dim.floatValue else VideoFrames.dim.floatValue
                if (d > 0.003f) drawRect(Color.Black.copy(alpha = d * oa))
            }
        }
        if (glass && wash != null) Canvas(Modifier.matchParentSize()) { drawRect(wash) }
        Canvas(Modifier.matchParentSize()) {
            if (glass) drawImage(mask, blendMode = BlendMode.DstIn)
            else drawImage(mask, colorFilter = androidx.compose.ui.graphics.ColorFilter.tint(fill, BlendMode.SrcIn))
        }
        // The rim's light and dark edges, painted at twice the size and drawn down with high-quality filtering: at
        // their own size (1-2 px slivers) they came out in steps along every curve and slope ("the clock's edges are
        // pixelated"); blurred they went soft and faded (his next photo).
        if (rimImg != null || shadeImg != null) Canvas(Modifier.matchParentSize()) {
            val d = IntSize(this.size.width.roundToInt(), this.size.height.roundToInt())
            rimImg?.let { drawImage(it, dstSize = d, filterQuality = FilterQuality.High) }
            shadeImg?.let { drawImage(it, dstSize = d, filterQuality = FilterQuality.High) }
        }
    }
}

internal class Art(val mask: ImageBitmap, val rim: ImageBitmap?, val shade: ImageBitmap?, val height: android.graphics.Bitmap?) {
    operator fun component1() = mask; operator fun component2() = rim; operator fun component3() = shade
}

/**
 * The clock's lens: the picture moved along the slope of the glass's height map, so all round each digit its edge
 * shows the picture bent and caught brighter (a reflection of what is behind, not a white line), the flat middle as
 * it is. The light falls from the top left: edges facing it are brighter than those facing away.
 */
private const val CLOCK_LENS_SKSL = """
uniform shader bg;
uniform shader hmap;
uniform float k;
half4 main(float2 p) {
    float hx = hmap.eval(p + float2(3.0, 0.0)).a - hmap.eval(p - float2(3.0, 0.0)).a;
    float hy = hmap.eval(p + float2(0.0, 3.0)).a - hmap.eval(p - float2(0.0, 3.0)).a;
    float2 g = float2(hx, hy);
    half4 c = bg.eval(p - g * k);
    float slope = clamp(length(g) * 3.5, 0.0, 1.0);
    float lit = clamp(0.5 + dot(normalize(g + float2(0.0001, 0.0001)), float2(0.6, 0.8)) * 0.5, 0.0, 1.0);
    half3 shine = min(c.rgb * 1.7 + 0.16, half3(1.0));
    c.rgb = mix(c.rgb, shine, slope * lit);
    // The side away from the light a little darker: the glass's thickness.
    c.rgb *= 1.0 - slope * (1.0 - lit) * 0.35;
    return c;
}
"""

/** A light colour taken from the picture behind (its middle top, where the clock is), for the Glass clock's date. */
@Composable
private fun pictureTint(): Color {
    val env = LocalGlassEnv.current
    val src = env.bmp ?: env.sharp
    return remember(src) {
        val b = src?.asAndroidBitmap()
        if (b == null || b.config == android.graphics.Bitmap.Config.HARDWARE) return@remember Color(0xFFF2EADF)
        runCatching {
            var r = 0L; var g = 0L; var bl = 0L; var n = 0
            val x0 = b.width / 3; val x1 = b.width * 2 / 3; val y1 = (b.height * 0.35f).toInt().coerceAtLeast(1)
            for (y in 0 until y1 step (y1 / 12).coerceAtLeast(1)) for (x in x0 until x1 step ((x1 - x0) / 16).coerceAtLeast(1)) {
                val c = b.getPixel(x, y); r += (c shr 16) and 255; g += (c shr 8) and 255; bl += c and 255; n++
            }
            // Its colour, lifted towards white so it reads (Apple's date is a pale tint of the wallpaper).
            val c = Color(r / n / 255f, g / n / 255f, bl / n / 255f)
            androidx.compose.ui.graphics.lerp(c, Color.White, 0.72f)
        }.getOrDefault(Color(0xFFF2EADF))
    }
}

private fun bigDate(): String = com.glasslauncher.tv.data.I18n.date("EEEE d MMMM")

/**
 * [src] blurred like a GPU blur of [radiusPx] (Skia's sigma = 0.577 × radius), at half size (scaled back up when
 * drawn: at that blur the half size can't be seen). Three box passes approximate the Gaussian.
 */
private fun preBlurred(src: ImageBitmap, radiusPx: Float): ImageBitmap {
    val a0 = src.asAndroidBitmap()
    val a = if (a0.config == android.graphics.Bitmap.Config.HARDWARE) a0.copy(android.graphics.Bitmap.Config.ARGB_8888, false) else a0
    val w = (a.width / 2).coerceAtLeast(8); val h = (a.height / 2).coerceAtLeast(8)
    val small = android.graphics.Bitmap.createScaledBitmap(a, w, h, true).copy(android.graphics.Bitmap.Config.ARGB_8888, true)
    val sigma = (radiusPx * 0.57735f + 0.5f) / 2f
    val r = sigma.roundToIntSafe().coerceIn(1, 40)
    val px = IntArray(w * h); small.getPixels(px, 0, w, 0, 0, w, h)
    val tmp = IntArray(w * h)
    repeat(3) { boxPass(px, tmp, w, h, r, false); boxPass(tmp, px, w, h, r, true) }
    small.setPixels(px, 0, w, 0, 0, w, h)
    val out = small.copy(android.graphics.Bitmap.Config.ARGB_8888, false).also { small.recycle(); it.prepareToDraw() }
    return out.asImageBitmap()
}

private fun Float.roundToIntSafe(): Int = kotlin.math.round(this).toInt()

private fun boxPass(src: IntArray, dst: IntArray, w: Int, h: Int, r: Int, vertical: Boolean) {
    val len = if (vertical) h else w
    val lines = if (vertical) w else h
    val div = 2 * r + 1
    for (line in 0 until lines) {
        var sr = 0; var sg = 0; var sb = 0
        fun idx(i: Int) = if (vertical) i.coerceIn(0, len - 1) * w + line else line * w + i.coerceIn(0, len - 1)
        for (i in -r..r) { val c = src[idx(i)]; sr += (c shr 16) and 255; sg += (c shr 8) and 255; sb += c and 255 }
        for (i in 0 until len) {
            dst[idx(i)] = (0xFF shl 24) or ((sr / div) shl 16) or ((sg / div) shl 8) or (sb / div)
            val o = src[idx(i - r)]; val n = src[idx(i + r + 1)]
            sr += ((n shr 16) and 255) - ((o shr 16) and 255); sg += ((n shr 8) and 255) - ((o shr 8) and 255); sb += (n and 255) - (o and 255)
        }
    }
}

