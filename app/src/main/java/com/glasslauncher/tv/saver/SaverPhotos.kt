package com.glasslauncher.tv.saver

import android.graphics.Bitmap
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.request.allowHardware
import coil3.toBitmap
import com.glasslauncher.tv.GlassApp
import com.glasslauncher.tv.data.Glog
import com.glasslauncher.tv.data.HueSync
import com.glasslauncher.tv.data.Photos
import com.glasslauncher.tv.net.NetFolders
import com.glasslauncher.tv.ui.Text
import com.glasslauncher.tv.ui.toast
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/** A photo ready to show: [veil] (a tiny soft copy of it) fills the screen behind one shown [whole]. */
private class Shot(val photo: Photos.Photo, val image: ImageBitmap, val whole: Boolean, val upright: Boolean, val veil: ImageBitmap?, val small: Bitmap, val soft: ImageBitmap) {
    /** The slow zoom: the page's, and the glass's over it. */
    val zoom = Animatable(1f)
    /** How long it takes to come: shorter out of the black the screensaver starts with. */
    var fade = 1400
}

/** An upright (or square) photo shown whole instead of cut to the screen's shape; anything wider fills the screen. */
internal fun showsWhole(w: Int, h: Int, wanted: Boolean): Boolean = wanted && w * 4 < h * 5

/**
 * The photo screensaver ("Photos", asked for on Reddit: one's own pictures, as Google TV shows Google Photos'): the
 * photos of `saverPhotoSource` (see [Photos]) one after another. The next one is got ready while this one shows.
 * The first one is on the TV already ([Photos.saverFirst]): it shows at once, and the list is read meanwhile.
 * With none to show (no pictures yet, no internet) the posters stand in and it looks again every minute.
 * [onPhoto]: the one that just came, for its place and credit (null: none shows any more).
 */
@Composable
internal fun SaverPhotos(app: GlassApp, onPhoto: (Photos.Photo?) -> Unit) {
    val ctx = LocalContext.current
    val st = app.settings
    var shot by remember { mutableStateOf<Shot?>(null) }
    // Why there is none to show ("" while there are some).
    var why by remember { mutableStateOf("") }
    val tell by rememberUpdatedState(onPhoto)
    val mine = remember { arrayOfNulls<Still>(1) }
    LaunchedEffect(Unit) {
        val m = ctx.resources.displayMetrics
        SaverControl.step = 0
        // (A source that keeps refusing is asked less and less often: 1, 2, 4 … 30 minutes.)
        var wait = 60_000L
        var since = 0L
        suspend fun show(s: Shot) {
            if (shot == null) s.fade = 500
            shot = s; since = android.os.SystemClock.uptimeMillis()
            mine[0] = SaverFrames.show(s.small, s.soft, s.zoom.asState())
            SaverControl.videoRev.intValue++
            tell(s.photo)
            if (st.hueSaver && HueSync.ready(st)) withContext(Dispatchers.Default) { HueSync.showPicture(st, s.small) }
        }
        /** The photo on screen stays its time, or until ◀ ▶: which way to go on. */
        suspend fun stay(): Int {
            while (true) {
                // (First: a press from before its time was up, while the list was read, is this photo's, not the next one's.)
                if (SaverControl.step != 0) return SaverControl.step.also { SaverControl.step = 0 }
                if (android.os.SystemClock.uptimeMillis() >= since + st.saverPhotoSec * 1000L) return 1
                delay(100)
            }
        }
        var first = withContext(Dispatchers.IO) { Photos.saverFirst(app)?.let { ready(app, it, m.widthPixels, m.heightPixels) } }?.also { show(it) }
        while (true) {
            var reason = ""; val src = Photos.saverSource(st)
            val list = withContext(Dispatchers.IO) { runCatching { Photos.forSaver(app) }.onFailure { Glog.w("Photo screensaver", it) }.getOrElse { reason = it.message.orEmpty(); emptyList() } }
            Glog.i("Photo screensaver: ${list.size} photos from ${Photos.saverSource(st).substringBefore(':')}")
            var i = 0; var dir = 1; var bad = 0
            var ahead: Deferred<Shot?>? = null; var aheadAt = -1
            /** The next photo, got ready while this one shows; the last one so got and not shown opens the next screensaver. */
            fun prepare(k: Int) { ahead?.cancel(); aheadAt = k; ahead = async(Dispatchers.IO) { ready(app, list[k], m.widthPixels, m.heightPixels)?.also { Photos.keepFirst(app, src, it.photo) } } }
            first?.let { f ->
                first = null
                // (It may be the list's own first one.)
                val at = if (list.size > 1 && Photos.isCopy(f.photo, list[0])) 1 else 0
                if (list.isNotEmpty()) prepare(at)
                i = if (stay() < 0) -1 else at
            }
            while (list.isNotEmpty() && bad < list.size.coerceAtMost(8)) {
                val k = i.mod(list.size)
                val s = if (aheadAt == k) ahead?.await() else withContext(Dispatchers.IO) { ready(app, list[k], m.widthPixels, m.heightPixels) }
                if (s == null) { bad++; i += dir; continue }
                bad = 0; why = ""; wait = 60_000L
                show(s)
                prepare((i + 1).mod(list.size))
                dir = stay()
                i += dir
            }
            why = reason.ifBlank { "No photos found" }
            SaverFrames.clear(mine[0]); tell(null)
            delay(wait); wait = (wait * 2).coerceAtMost(30 * 60_000L)
        }
    }
    DisposableEffect(Unit) { onDispose { SaverFrames.clear(mine[0]) } }
    if (why.isBlank()) Stage(app, shot)
    else {
        val titles by app.catalogs.items.collectAsState()
        if (titles.isNotEmpty()) Slideshow(app)
        // (No posters either: the reason, not a black screen.)
        else Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text(why, color = Color.White.copy(alpha = 0.7f), fontSize = 16.sp, textAlign = TextAlign.Center, modifier = Modifier.padding(horizontal = 120.dp))
        }
    }
}

@Composable
private fun Stage(app: GlassApp, shot: Shot?) {
    val ctx = LocalContext.current
    val st = app.settings
    // Held OK: the photo becomes a favourite, or stops being one (as on the buttons over a photo background).
    val now by rememberUpdatedState(shot)
    DisposableEffect(Unit) {
        SaverControl.onLong = { now?.let { s -> Photos.toggleFavAsync(app, s.photo) { r ->
            toast(ctx, when (r) { true -> "Added to your favourite photos"; false -> "Taken out of your favourite photos"; null -> "No photo on screen yet" }) } } }
        onDispose { SaverControl.onLong = null }
    }
    // (The glass over it fades from one photo to the next with the page.)
    LaunchedEffect(shot) { SaverFrames.still.value?.mix?.animateTo(1f, tween(shot?.fade ?: 1400)) }
    Crossfade(shot, animationSpec = tween(shot?.fade ?: 1400), label = "saverPhoto") { s ->
        Box(Modifier.fillMaxSize().background(Color.Black).clipToBounds()) {
            if (s != null && s.whole) {
                s.veil?.let { Image(it, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop, filterQuality = FilterQuality.Low) }
                Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.35f)))
                Image(s.image, null, Modifier.fillMaxSize(), contentScale = ContentScale.Fit)
            } else if (s != null) {
                val z = s.zoom
                LaunchedEffect(Unit) { if (st.saverPhotoZoom) z.animateTo(1.08f, tween(st.saverPhotoSec * 1000 + 1600, easing = LinearEasing)) }
                // (An upright one cut to the screen keeps more of its top: that's where the faces are.)
                Image(s.image, null, Modifier.fillMaxSize().graphicsLayer { scaleX = z.value; scaleY = z.value },
                    contentScale = ContentScale.Crop, alignment = BiasAlignment(0f, if (s.upright) -0.4f else 0f))
            }
        }
    }
}

/** Blocking work in a coroutine (Dispatchers.IO): the photo on the TV, read at the screen's size. Null: it can't be shown. */
private suspend fun ready(app: GlassApp, p: Photos.Photo, w: Int, h: Int): Shot? = runCatching {
    val here = Photos.onTv(app, p)
    val r = coil3.SingletonImageLoader.get(app).execute(coil3.request.ImageRequest.Builder(app).data(java.io.File(here.url.removePrefix("file://")))
        .size(w, h).scale(coil3.size.Scale.FILL).memoryCachePolicy(coil3.request.CachePolicy.DISABLED).allowHardware(false).build())
    val b = (r as? coil3.request.SuccessResult)?.image?.toBitmap() ?: throw ((r as? coil3.request.ErrorResult)?.throwable ?: IllegalStateException(r.toString().take(80)))
    val whole = showsWhole(b.width, b.height, app.settings.saverPhotoWhole); val upright = b.height > b.width
    val veil = if (whole) cut(b, 64, 36).also { softBlur(it) } else null
    val small = cut(b, 720, 405, veil, if (upright) -0.4f else 0f)
    // (Into graphics memory here, not on the first frame that draws it.)
    val shown = if (whole && b.height > h) Bitmap.createScaledBitmap(b, (b.width.toLong() * h / b.height).toInt().coerceAtLeast(1), h, true) else b
    Shot(here, (runCatching { shown.copy(Bitmap.Config.HARDWARE, false) }.getOrNull() ?: shown).asImageBitmap(), whole, upright, veil?.asImageBitmap(), small, com.glasslauncher.tv.ui.blurredBackdrop(small, app.settings.blurRadius))
}.onFailure {
    if (it is kotlinx.coroutines.CancellationException) throw it
    // (A network folder's server never goes into the log, nor so into a report.)
    Glog.w("Photo screensaver: a photo", if (NetFolders.owns(app.settings, p.url)) Exception(it.javaClass.simpleName) else it)
}.getOrNull()

/** [b] as it stands on the screen, [w] x [h]: filling it ([up]: how far above the middle, 0 to -1), or whole over [veil]. */
internal fun cut(b: Bitmap, w: Int, h: Int, veil: Bitmap? = null, up: Float = 0f): Bitmap {
    val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
    val c = android.graphics.Canvas(out); val paint = android.graphics.Paint(android.graphics.Paint.FILTER_BITMAP_FLAG)
    if (veil != null) c.drawBitmap(veil, null, android.graphics.Rect(0, 0, w, h), paint)
    val k = if (veil != null) minOf(w / b.width.toFloat(), h / b.height.toFloat()) else maxOf(w / b.width.toFloat(), h / b.height.toFloat())
    val bw = b.width * k; val bh = b.height * k
    val top = (h - bh) / 2 * (1 + if (veil == null) up else 0f)
    c.drawBitmap(b, null, android.graphics.RectF((w - bw) / 2, top, (w + bw) / 2, top + bh), paint)
    return out
}
