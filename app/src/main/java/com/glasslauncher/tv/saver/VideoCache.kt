package com.glasslauncher.tv.saver

import android.content.Context
import androidx.media3.common.util.UnstableApi
import androidx.media3.database.StandaloneDatabaseProvider
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.datasource.cache.CacheDataSource
import androidx.media3.datasource.cache.SimpleCache
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.source.MediaSource
import java.io.File

/**
 * Screensaver videos are kept on the TV as they play (any link: Apple, Amazon, your own), so the next time they
 * start at once and don't use the internet. The oldest go first once the size you chose is reached.
 */
@androidx.annotation.OptIn(UnstableApi::class)
object VideoCache {
    @Volatile private var cache: SimpleCache? = null
    private fun dir(ctx: Context) = File(ctx.filesDir, "aerial-cache")

    @Synchronized fun get(ctx: Context, gb: Int): SimpleCache = cache ?: SimpleCache(
        dir(ctx), SpaceAwareEvictor(gb.toLong() * 1024 * 1024 * 1024, dir(ctx)), StandaloneDatabaseProvider(ctx.applicationContext),
    ).also { cache = it }

    /** [sound]: whether a YouTube video's sound stream is wanted (*Video sound* on); off, the picture alone, as before. */
    fun factory(ctx: Context, on: Boolean, gb: Int, sound: () -> Boolean = { true }): MediaSource.Factory {
        val http = DefaultHttpDataSource.Factory().setAllowCrossProtocolRedirects(true).setConnectTimeoutMs(10_000).setReadTimeoutMs(20_000)
        // (A YouTube video among your own videos: its picture stream answers a browser's user agent only, as the
        // trailers' player sends it. Every other address is asked as before.)
        val yt = androidx.media3.datasource.ResolvingDataSource.Factory(http) { spec ->
            val host = spec.uri.host.orEmpty()
            val ua = mapOf("User-Agent" to com.glasslauncher.tv.data.TrailerSource.UA)
            val nf = com.glasslauncher.tv.net.NetFolders; val gapp = ctx.applicationContext as? com.glasslauncher.tv.GlassApp
            when {
                // A network folder's video (a NAS over WebDAV: its name and password; Home Assistant's media: its signed
                // address, asked for now on the player's loading thread). The copy on the TV stays under the first address.
                gapp != null && nf.owns(gapp.settings, spec.uri.toString()) -> nf.forPlay(gapp, spec.uri.toString()).let { (u, h) ->
                    spec.buildUpon().setUri(u).setHttpRequestHeaders(spec.httpRequestHeaders + h).build() }
                com.glasslauncher.tv.data.Store.PLAY -> spec
                // A YouTube video's page (My videos, a playlist): its picture stream, looked up now (this runs on
                // the player's loading thread). The copy kept on the TV stays under the page's address.
                host.endsWith("youtube.com") || host == "youtu.be" -> {
                    val id = AerialSource.youtubeId(spec.uri.toString()) ?: return@Factory spec
                    val s = com.glasslauncher.tv.data.TrailerSource.resolve(id, 1080) ?: throw java.io.IOException("YouTube $id: no stream")
                    // (YouTube gives the picture and the sound as two streams: the page's address with #glassio-sound
                    // asks for the sound one, played beside the picture (see [factory]); it was left out, his report.)
                    val sound = spec.uri.fragment == SOUND
                    val u = if (sound) s.audio ?: throw java.io.IOException("YouTube $id: no sound stream") else s.video
                    spec.buildUpon().setUri(u).setHttpRequestHeaders(spec.httpRequestHeaders + ua).build()
                }
                host.endsWith("googlevideo.com") && com.glasslauncher.tv.data.TrailerSource.UA.isNotBlank() -> spec.withAdditionalHeaders(ua)
                else -> spec
            }
        }
        val upstream = DefaultDataSource.Factory(ctx, yt)
        val base: androidx.media3.datasource.DataSource.Factory = if (!on) upstream else CacheDataSource.Factory().setCache(get(ctx, gb)).setUpstreamDataSourceFactory(upstream)
            .setFlags(CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR)
        return WithSound(Safe(DefaultMediaSourceFactory(base), base), base, sound)
    }

    /** The players' own source factory, guarded (see [Safe]): for the players that don't use the videos' cache. */
    fun safe(ctx: Context): MediaSource.Factory = DefaultDataSource.Factory(ctx).let { Safe(DefaultMediaSourceFactory(it), it) }

    /**
     * A video in a format this build has no player for never closes Glassio. Media3 looks a format's module up by name
     * when the address says DASH or SmoothStreaming, and throws on the calling thread when it isn't there: the main
     * thread, while the home screen was being drawn (#149: a wallpaper plugin's .mpd video, on every start). Such a
     * video is handed on as a plain file instead: it fails to load, which every player here already answers by going
     * to the next one.
     */
    private class Safe(private val inner: MediaSource.Factory, private val ds: androidx.media3.datasource.DataSource.Factory) : MediaSource.Factory by inner {
        override fun createMediaSource(mediaItem: androidx.media3.common.MediaItem): MediaSource = try { inner.createMediaSource(mediaItem) }
        catch (e: RuntimeException) {
            val u = mediaItem.localConfiguration?.uri
            com.glasslauncher.tv.data.Glog.w("Video: no player for ${u?.host.orEmpty()}…${u?.lastPathSegment.orEmpty().substringAfterLast('.', "").take(8)} (${e.cause?.javaClass?.simpleName ?: e.javaClass.simpleName}); passed over")
            androidx.media3.exoplayer.source.ProgressiveMediaSource.Factory(ds).createMediaSource(mediaItem)
        }
    }

    /** The fragment that asks a YouTube page's address for its sound stream. */
    const val SOUND = "glassio-sound"

    /**
     * A YouTube video (My videos, a playlist): its picture and its sound together (a picture stream and a sound
     * stream, merged). Without the sound one the video was silent, also with the screensaver's *Video sound* on.
     * Any other video as before.
     */
    private class WithSound(private val inner: MediaSource.Factory, private val ds: androidx.media3.datasource.DataSource.Factory, private val sound: () -> Boolean) : MediaSource.Factory by inner {
        override fun createMediaSource(mediaItem: androidx.media3.common.MediaItem): MediaSource {
            val uri = mediaItem.localConfiguration?.uri ?: return inner.createMediaSource(mediaItem)
            if (com.glasslauncher.tv.data.Store.PLAY || AerialSource.youtubeId(uri.toString()) == null || !sound()) return inner.createMediaSource(mediaItem)
            val prog = androidx.media3.exoplayer.source.ProgressiveMediaSource.Factory(ds)
            val picture = prog.createMediaSource(mediaItem)
            val sound = prog.createMediaSource(androidx.media3.common.MediaItem.Builder().setUri(uri.buildUpon().fragment(SOUND).build()).setMediaId(mediaItem.mediaId + "#s").build())
            return androidx.media3.exoplayer.source.MergingMediaSource(true, picture, sound)
        }
    }

    /** The whole video is on the TV already (plays at once, no download). */
    fun fullyCached(ctx: Context, gb: Int, url: String): Boolean = runCatching {
        val c = get(ctx, gb)
        val len = androidx.media3.datasource.cache.ContentMetadata.getContentLength(c.getContentMetadata(url))
        len > 0 && c.getCachedBytes(url, 0, len) >= len
    }.getOrDefault(false)

    /** Bytes kept on the TV. */
    fun used(ctx: Context): Long = runCatching { cache?.cacheSpace ?: dir(ctx).walkTopDown().filter { it.isFile }.sumOf { it.length() } }.getOrDefault(0)

    /** Goes up when the saved videos are deleted: the background's player (made on the cache let go) is made again. */
    val gen = androidx.compose.runtime.mutableIntStateOf(0)

    @Synchronized fun clear(ctx: Context) {
        runCatching { cache?.release() }; cache = null
        gen.intValue++
        runCatching { dir(ctx).deleteRecursively() }
    }
}

/**
 * Oldest videos go first once the chosen size is reached, like Media3's LeastRecentlyUsedCacheEvictor, and also
 * whenever the TV's free space would drop under [com.glasslauncher.tv.data.Storage.RESERVE] (the chosen size can
 * be more than the TV has free, and other apps fill it too).
 */
@androidx.annotation.OptIn(UnstableApi::class)
private class SpaceAwareEvictor(private val maxBytes: Long, private val dir: File) : androidx.media3.datasource.cache.CacheEvictor {
    private val spans = java.util.TreeSet<androidx.media3.datasource.cache.CacheSpan> { a, b ->
        val t = a.lastTouchTimestamp.compareTo(b.lastTouchTimestamp); if (t != 0) t else a.compareTo(b)
    }
    private var size = 0L
    // Free space is read at most every few seconds (it's a system call; spans arrive many times a second).
    private var freeAt = 0L
    private var free = Long.MAX_VALUE

    override fun requiresCacheSpanTouches() = true
    override fun onCacheInitialized() {}
    override fun onStartFile(cache: androidx.media3.datasource.cache.Cache, key: String, position: Long, length: Long) {
        if (length != androidx.media3.common.C.LENGTH_UNSET.toLong()) evict(cache, length)
    }
    override fun onSpanAdded(cache: androidx.media3.datasource.cache.Cache, span: androidx.media3.datasource.cache.CacheSpan) {
        spans.add(span); size += span.length; evict(cache, 0)
    }
    override fun onSpanRemoved(cache: androidx.media3.datasource.cache.Cache, span: androidx.media3.datasource.cache.CacheSpan) {
        spans.remove(span); size -= span.length
    }
    override fun onSpanTouched(cache: androidx.media3.datasource.cache.Cache, oldSpan: androidx.media3.datasource.cache.CacheSpan, newSpan: androidx.media3.datasource.cache.CacheSpan) {
        onSpanRemoved(cache, oldSpan); onSpanAdded(cache, newSpan)
    }

    private fun limit(): Long {
        val now = android.os.SystemClock.uptimeMillis()
        if (now - freeAt > 5_000) { free = com.glasslauncher.tv.data.Storage.free(dir); freeAt = now }
        // What the videos hold now plus what's free, minus the space always left for the TV.
        return minOf(maxBytes, size + free - com.glasslauncher.tv.data.Storage.RESERVE).coerceAtLeast(0L)
    }

    private fun evict(cache: androidx.media3.datasource.cache.Cache, required: Long) {
        val max = limit()
        while (size + required > max && spans.isNotEmpty()) {
            val oldest = spans.first()
            runCatching { cache.removeSpan(oldest) }.onFailure { spans.remove(oldest); size -= oldest.length }
            // Freed space shows on the next reading.
            freeAt = 0L
        }
    }
}

