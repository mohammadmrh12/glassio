package com.glasslauncher.tv.ui

import android.content.Context
import android.content.Intent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.background
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.GraphicsLayerScope
import com.glasslauncher.tv.data.Glog
import com.glasslauncher.tv.data.Settings

/**
 * An animation as an app opens from Glassio (#57, EB: "retro, CRT TV, 3D flips"): `launchFx` (none by default),
 * `launchFxMs`. Glassio plays it over (or with) its own page, then starts the app with no animation of the system's,
 * so the app comes in right where it ended. Back in Glassio everything is as it was at once.
 *
 * Zoom and 3D flip move the home page itself ([page], read in its layer while drawing: nothing is composed again);
 * Fade, Old TV and Retro pixels draw over it ([LaunchFxLayer]).
 */
object LaunchFx {
    val STYLES = listOf("none" to "None", "zoom" to "Zoom in", "fade" to "Fade", "crt" to "Old TV", "flip" to "3D flip",
        "retro" to "Retro pixels", "mac" to "Like a Mac's dock", "slide" to "Like the carousel's slide", "random" to "A different one each time")
    private val REAL = listOf("zoom", "fade", "crt", "flip", "retro", "mac", "slide")

    /** Where each dock icon is on the screen (its app's package → its bounds in the window), noted by DockTile. */
    val tileAt = java.util.concurrent.ConcurrentHashMap<String, androidx.compose.ui.geometry.Rect>()
    /** Like a Mac: how high the opening app's icon jumps now, in px (read by its DockTile while drawing). */
    val bounce = mutableFloatStateOf(0f)
    val SPEEDS = listOf(300 to "Quick", 450 to "Normal", 700 to "Slow")

    fun label(style: String) = STYLES.firstOrNull { it.first == style }?.second ?: "None"

    /** [pkg], [icon], [label], [color]: the app opening (Like a Mac's dock, Like the carousel's slide show it). */
    class Run(val style: String, val ms: Int, val intent: Intent, val ctx: Context, val seed: Long,
        val pkg: String = "", val icon: androidx.compose.ui.graphics.ImageBitmap? = null, val label: String = "", val color: Color = Color(0xFF1C1C22)) { @Volatile var launched = false }
    val run = mutableStateOf<Run?>(null)
    /** How far the animation is (0..1), read while drawing. */
    val progress = mutableFloatStateOf(0f)

    /** Opens [intent] with the animation chosen in [st] (or at once when none). */
    fun open(ctx: Context, st: Settings, intent: Intent, pkg: String = "", icon: androidx.compose.ui.graphics.ImageBitmap? = null, label: String = "") {
        val style = st.launchFx.let { if (it == "random") REAL.random() else it }
        // One opening at a time: a second one while an animation plays is dropped. (A mouse's double click started the
        // app at once, and the first animation, left waiting, opened it again on the way back to Glassio.)
        // Another app asked meanwhile (a remote button's job, Ask Glassio, an alert's OK): that one wins, at once, and the
        // waiting one is dropped (it was dropped silently, and the other app never opened: a reviewer's find).
        run.value?.takeIf { it.launched == false }?.let { r ->
            if (pkg.isEmpty() || pkg == r.pkg || intent.component?.packageName == r.intent.component?.packageName) return
            clear(); runCatching { ctx.startActivity(intent) }.onFailure { Glog.w("Opening an app", it) }; return
        }
        if (style == "none" || style !in REAL || run.value != null || ctx !is android.app.Activity) {
            runCatching { ctx.startActivity(intent) }.onFailure { Glog.w("Opening an app", it) }
            return
        }
        progress.floatValue = 0f
        // (The icon's own colour behind it: a dark shade of it.)
        val c = icon?.let { TileColors.ofPicture(it) }?.let { androidx.compose.ui.graphics.lerp(it, Color.Black, 0.55f) } ?: Color(0xFF1C1C22)
        // Like the carousel's slide: as long as the carousel's own slide (Settings → Carousel), at most a second.
        val ms = when (style) { "slide" -> st.transitionMs.coerceIn(400, 1000); "mac" -> st.launchFxMs.coerceIn(200, 1000) + 560; else -> st.launchFxMs.coerceIn(200, 1000) }
        run.value = Run(style, ms, intent, ctx, System.nanoTime(), pkg, icon, label, c)
    }

    /** The animation ended: the app, with no system animation (it comes in where this ended). */
    internal fun finish(r: Run) {
        r.launched = true
        val ok = runCatching {
            r.ctx.startActivity(r.intent, android.app.ActivityOptions.makeCustomAnimation(r.ctx, 0, 0).toBundle())
        }.onFailure { Glog.w("Opening an app", it) }.isSuccess
        if (!ok) clear()
    }

    /**
     * Back in Glassio (or the app never came): the page as it was. From [onResume] only once the app was started: an
     * app opened by an intent to Glassio (a remote button from another app, a hook) resumes Glassio right as its
     * animation starts, and clearing it then dropped the app.
     */
    fun clear(onResume: Boolean = false) { val r = run.value ?: return; if (onResume && !r.launched) return; run.value = null; progress.floatValue = 0f; bounce.floatValue = 0f }

    /** Glassio left before the app was started (another app came in front, the TV's screensaver): it isn't started later. */
    fun dropPending() { if (run.value?.launched == false) clear() }

    /** Keys wait while it plays (an arrow then moved the dock under it). */
    fun busy() = run.value != null

    /** The home page's own part (Zoom, 3D flip), in its layer. */
    fun page(scope: GraphicsLayerScope) {
        val r = run.value ?: return
        val p = progress.floatValue
        when (r.style) {
            "zoom" -> { val k = 1f + 0.55f * p * p; scope.scaleX = k; scope.scaleY = k; scope.alpha = 1f - p * p }
            // The carousel's slide: the page moves off to the left a little as the app comes in over it.
            "slide" -> scope.translationX = -scope.size.width * 0.3f * easeSlide(p)
            "flip" -> { scope.cameraDistance = 14f; scope.rotationY = -90f * p; scope.alpha = if (p > 0.9f) (1f - p) * 10f else 1f }
        }
    }
}

/** Over the whole of MainActivity while an app opens: plays the animation, then opens the app. */
@Composable
internal fun LaunchFxLayer() {
    val r = LaunchFx.run.value ?: return
    if (r.style == "mac" || r.style == "slide") { RichLaunch(r); return }
    val anim = remember(r) { Animatable(0f) }
    LaunchedEffect(r) {
        LaunchFx.progress.floatValue = 0f
        anim.animateTo(1f, tween(r.ms, easing = if (r.style == "retro") LinearEasing else FastOutSlowInEasing)) { LaunchFx.progress.floatValue = value }
        LaunchFx.finish(r)
        // The app never came in front (it closed at once, or a window over Glassio): the page comes back.
        kotlinx.coroutines.delay(3_000)
        LaunchFx.clear()
    }
    // (Each block of Retro pixels goes black at its own moment, the same ones for the whole run.)
    val order = remember(r) { val rnd = java.util.Random(r.seed); FloatArray(32 * 18) { rnd.nextFloat() } }
    Canvas(Modifier.fillMaxSize()) {
        val p = LaunchFx.progress.floatValue
        val w = size.width; val h = size.height
        when (r.style) {
            "zoom", "flip" -> drawRect(Color.Black, alpha = (p * p).coerceIn(0f, 1f) * if (r.style == "flip") 0.6f else 1f)
            "fade" -> drawRect(Color.Black, alpha = p)
            "crt" -> {
                // An old TV switched off: the picture folds into a bright line in the middle, the line into a dot.
                if (p < 0.55f) {
                    val q = p / 0.55f
                    val band = (h * (1f - q)).coerceAtLeast(3f)
                    val top = (h - band) / 2f
                    drawRect(Color.Black, Offset.Zero, Size(w, top))
                    drawRect(Color.Black, Offset(0f, top + band), Size(w, h - top - band))
                    drawRect(Color.White, Offset(0f, top), Size(w, band), alpha = 0.85f * q)
                } else {
                    drawRect(Color.Black)
                    val q = (p - 0.55f) / 0.45f
                    val lw = (w * (1f - q)).coerceAtLeast(6f)
                    val lh = 3f + 4f * q
                    drawRect(Color.White, Offset((w - lw) / 2f, (h - lh) / 2f), Size(lw, lh), alpha = 1f - q * q)
                    drawCircle(Color.White.copy(alpha = 0.35f * (1f - q)), radius = 18f * (1f - q) + 4f, center = Offset(w / 2f, h / 2f))
                }
            }
            "retro" -> {
                // Blocks go black one by one, over scan lines.
                val cols = 32; val rows = 18
                val bw = w / cols; val bh = h / rows
                for (i in 0 until cols * rows) if (order[i] < p * 1.08f) drawRect(Color.Black, Offset((i % cols) * bw, (i / cols) * bh), Size(bw + 1f, bh + 1f))
                var y = 0f
                while (y < h) { drawRect(Color.Black, Offset(0f, y), Size(w, 2f), alpha = 0.35f * p); y += 6f }
            }
        }
    }
}

/** The carousel's slide curve (slow in, quick, slow out). */
internal fun easeSlide(p: Float) = androidx.compose.animation.core.CubicBezierEasing(0.65f, 0f, 0.25f, 1f).transform(p.coerceIn(0f, 1f))

/**
 * The two that show the app itself. Like a Mac's dock: its icon jumps twice in the dock, then its window grows out of
 * the icon to the whole screen. Like the carousel's slide: the app comes in from the right where a film's picture
 * would, its icon large on its colour with its name, the page moving off to the left, on the carousel's own curve.
 */
@Composable
private fun RichLaunch(r: LaunchFx.Run) {
    val anim = remember(r) { Animatable(0f) }
    LaunchedEffect(r) {
        LaunchFx.progress.floatValue = 0f
        anim.animateTo(1f, tween(r.ms, easing = LinearEasing)) {
            LaunchFx.progress.floatValue = value
            if (r.style == "mac") {
                // Two jumps, the second lower, in the first part (560 ms).
                val t = value * r.ms / 560f
                LaunchFx.bounce.floatValue = if (t < 1f) kotlin.math.abs(kotlin.math.sin(t * 2 * Math.PI)).toFloat() * (if (t < 0.5f) 1f else 0.55f) else 0f
            }
        }
        LaunchFx.bounce.floatValue = 0f
        LaunchFx.finish(r)
        kotlinx.coroutines.delay(3_000)
        LaunchFx.clear()
    }
    androidx.compose.foundation.layout.BoxWithConstraints(Modifier.fillMaxSize()) {
        val w = constraints.maxWidth.toFloat(); val h = constraints.maxHeight.toFloat()
        val density = androidx.compose.ui.platform.LocalDensity.current
        when (r.style) {
            "mac" -> {
                // (Its window changes size each frame: read here, in this branch only.)
                val p = LaunchFx.progress.floatValue
                val jump = 560f / r.ms
                if (p > jump) {
                    // The window, from the icon to the whole screen.
                    val q = FastOutSlowInEasing.transform(((p - jump) / (1f - jump)).coerceIn(0f, 1f))
                    val from = LaunchFx.tileAt[r.pkg] ?: androidx.compose.ui.geometry.Rect(w * 0.45f, h * 0.85f, w * 0.55f, h * 0.95f)
                    val l = from.left + (0f - from.left) * q; val t = from.top + (0f - from.top) * q
                    val rr = from.right + (w - from.right) * q; val b = from.bottom + (h - from.bottom) * q
                    with(density) {
                        androidx.compose.foundation.layout.Box(Modifier.offset(l.toDp(), t.toDp()).size((rr - l).toDp(), (b - t).toDp())
                            .graphicsLayer { shape = androidx.compose.foundation.shape.RoundedCornerShape((28f * (1f - q)).dp); clip = true; alpha = (q * 3f).coerceIn(0.4f, 1f) }
                            .background(r.color), contentAlignment = androidx.compose.ui.Alignment.Center) {
                            AppFace(r, (0.22f + 0.1f * (1f - q)), big = q > 0.5f)
                        }
                    }
                }
            }
            "slide" -> {
                // (The place read while drawing only: composing the slide and its icon again in every frame of each
                // app opening cost the main thread.)
                androidx.compose.foundation.layout.Box(Modifier.fillMaxSize().graphicsLayer { translationX = w * (1f - easeSlide(LaunchFx.progress.floatValue)) }
                    .background(androidx.compose.ui.graphics.Brush.linearGradient(listOf(r.color, androidx.compose.ui.graphics.lerp(r.color, Color.Black, 0.6f)), Offset.Zero, Offset(w, h))),
                    contentAlignment = androidx.compose.ui.Alignment.Center) {
                    AppFace(r, 0.30f, big = true)
                }
            }
        }
    }
}

/** The app's icon, large, with its name under it. */
@Composable
private fun AppFace(r: LaunchFx.Run, share: Float, big: Boolean) {
    androidx.compose.foundation.layout.BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = androidx.compose.ui.Alignment.Center) {
        val iw = maxWidth * share
        val fs = (maxWidth.value / 40f).coerceAtLeast(12f).sp
        androidx.compose.foundation.layout.Column(horizontalAlignment = androidx.compose.ui.Alignment.CenterHorizontally) {
            val icon = r.icon
            if (icon != null) androidx.compose.foundation.Image(icon, null, Modifier.size(iw, iw * (icon.height.toFloat() / icon.width.coerceAtLeast(1))).graphicsLayer {
                shape = androidx.compose.foundation.shape.RoundedCornerShape(18.dp); clip = true })
            if (big && r.label.isNotBlank()) Plain(r.label, color = Color.White.copy(alpha = 0.9f), fontSize = fs,
                fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold, modifier = Modifier.padding(top = 18.dp))
        }
    }
}
