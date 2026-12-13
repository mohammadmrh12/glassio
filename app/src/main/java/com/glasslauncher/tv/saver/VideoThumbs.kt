package com.glasslauncher.tv.saver

import com.glasslauncher.tv.data.Bg
import android.content.Context
import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import java.io.File
import java.security.MessageDigest

/**
 * Small pictures of your screensaver video links (shown next to their names). Made once in the background
 * from a frame a few seconds in, then kept as a JPEG. Videos in the backgrounds folder are pictured directly.
 */
object VideoThumbs {
    private val working = java.util.Collections.synchronizedSet(HashSet<String>())

    private fun dir(ctx: Context) = File(ctx.cacheDir, "video-thumbs").apply { mkdirs() }
    private fun key(url: String) = MessageDigest.getInstance("SHA-1").digest(url.toByteArray()).joinToString("") { "%02x".format(it) }.take(20)

    fun file(ctx: Context, url: String): File = File(dir(ctx), key(url) + ".jpg")

    /**
     * A YouTube video's own picture (YouTube's still, 320 x 180), or null for any other link. A YouTube link is its
     * page, not a video file: no frame can be read from it (#22: every playlist video had an empty picture).
     */
    fun youtube(url: String): String? = AerialSource.youtubeId(url)?.let { "https://i.ytimg.com/vi/$it/mqdefault.jpg" }

    /** The picture's path if it's made; otherwise starts making it and returns null. */
    fun pathOrMake(ctx: Context, url: String): String? {
        val f = file(ctx, url)
        if (f.isFile && f.length() > 0) return f.absolutePath
        if (working.add(url)) Bg.io("glass-thumb") { try { make(ctx, url, f) } finally { working.remove(url) } }
        return null
    }

    /** Blocking: makes the picture now (used when a list with these videos is opened). */
    fun get(ctx: Context, url: String): String? {
        val f = file(ctx, url)
        if (!(f.isFile && f.length() > 0)) make(ctx, url, f)
        return f.takeIf { it.isFile && it.length() > 0 }?.absolutePath
    }

    private val oneAtATime = Any()

    // One at a time, and never while a player is opening its decoder (DecodeGate): each picture in a list started
    // its own decode, several at once beside the playing background video (#31: two hardware decoders at once).
    private fun make(ctx: Context, url: String, out: File) = synchronized(oneAtATime) { makeNow(ctx, url, out) }

    private fun makeNow(ctx: Context, url: String, out: File) = runCatching {
        com.glasslauncher.tv.ui.DecodeGate.waitClear()
        val r = MediaMetadataRetriever()
        try {
            if (url.startsWith("http")) (ctx.applicationContext as? com.glasslauncher.tv.GlassApp).let { ga -> val (u, h) = if (ga != null && com.glasslauncher.tv.net.NetFolders.owns(ga.settings, url)) com.glasslauncher.tv.net.NetFolders.forPlay(ga, url) else url to emptyMap(); r.setDataSource(u, HashMap(h)) } else if ("://" in url && !url.startsWith("file://")) r.setDataSource(ctx, android.net.Uri.parse(url)) else r.setDataSource(url.removePrefix("file://"))
            val b = (if (android.os.Build.VERSION.SDK_INT >= 27) r.getScaledFrameAtTime(4_000_000, MediaMetadataRetriever.OPTION_CLOSEST_SYNC, 320, 180) else null)
                ?: r.getFrameAtTime(4_000_000, MediaMetadataRetriever.OPTION_CLOSEST_SYNC) ?: return@runCatching
            val small = if (b.width > 360) Bitmap.createScaledBitmap(b, 320, (320f * b.height / b.width).toInt().coerceAtLeast(1), true) else b
            val tmp = File(out.parentFile, out.name + ".part")
            tmp.outputStream().use { small.compress(Bitmap.CompressFormat.JPEG, 82, it) }
            tmp.renameTo(out)
        } finally { runCatching { r.release() } }
    }
}
