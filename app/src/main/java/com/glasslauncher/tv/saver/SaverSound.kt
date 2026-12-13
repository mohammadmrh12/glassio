package com.glasslauncher.tv.saver

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.platform.LocalContext
import com.glasslauncher.tv.GlassApp
import com.glasslauncher.tv.data.Glog
import java.io.File

/**
 * Sound on the screensaver (#63): the videos' own sound at a volume (`saverSound`, 0 = none, as before) and music of
 * your own under them (`saverMusic`, `saverMusicVolume`): the audio files in Glassio's music folder (sent from the
 * phone page) and, once Glassio may read them, the TV's own music (its Music folder, a USB drive: what Android lists
 * as music).
 *
 * Neither plays over a song another app is playing (the island's song): that one is what is being listened to.
 * Neither asks the TV for audio focus, so nothing else is paused by the screensaver.
 */
object SaverSound {
    val EXTS = setOf("mp3", "m4a", "aac", "ogg", "opus", "flac", "wav")

    fun folder(ctx: Context): File = (ctx.getExternalFilesDir("music") ?: File(ctx.filesDir, "music")).apply { mkdirs() }

    fun files(ctx: Context): List<File> =
        folder(ctx).listFiles().orEmpty().filter { it.isFile && it.extension.lowercase() in EXTS }.sortedBy { it.name.lowercase() }

    /** The permission that lets Glassio read the TV's own music. */
    val READ_PERM: String = if (android.os.Build.VERSION.SDK_INT >= 33) "android.permission.READ_MEDIA_AUDIO" else android.Manifest.permission.READ_EXTERNAL_STORAGE

    fun mayReadTv(ctx: Context) = ctx.checkSelfPermission(READ_PERM) == android.content.pm.PackageManager.PERMISSION_GRANTED

    /** The TV's own music (Android's list of music files), when Glassio may read it. Blocking. */
    fun tvMusic(ctx: Context): List<android.net.Uri> {
        if (!mayReadTv(ctx)) return emptyList()
        val out = ArrayList<android.net.Uri>()
        val base = android.provider.MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
        runCatching {
            ctx.contentResolver.query(base, arrayOf(android.provider.MediaStore.Audio.Media._ID),
                "${android.provider.MediaStore.Audio.Media.IS_MUSIC} != 0", null, android.provider.MediaStore.Audio.Media.TITLE)?.use { c ->
                while (c.moveToNext() && out.size < 2000) out += android.content.ContentUris.withAppendedId(base, c.getLong(0))
            }
        }.onFailure { Glog.w("Screensaver music: the TV's music", it) }
        return out
    }

    /** Everything it can play, shuffled. Blocking. */
    fun tracks(ctx: Context): List<android.net.Uri> =
        (files(ctx).map { android.net.Uri.fromFile(it) } + tvMusic(ctx)).shuffled()

    /** Another app is playing a song now. */
    fun songElsewhere(): Boolean = com.glasslauncher.tv.data.NowPlaying.track.value?.playing == true

    /** The held-OK menu's *Sound*: off, or back on at the volume it had. */
    fun toggleVideo(st: com.glasslauncher.tv.data.Settings) {
        if (st.saverSound > 0) { st.saverSoundWas = st.saverSound; st.saverSound = 0 } else st.saverSound = st.saverSoundWas
        Glog.i("Screensaver sound: " + if (st.saverSound > 0) "${st.saverSound} %" else "off")
    }
    fun soundLabel(st: com.glasslauncher.tv.data.Settings) = if (st.saverSound > 0) "On · ${st.saverSound} %" else "Off"

    /** The videos' own volume now (0..1): none while a song plays elsewhere. */
    fun videoVolume(st: com.glasslauncher.tv.data.Settings): Float =
        if (songElsewhere()) 0f else st.saverSound.coerceIn(0, 100) / 100f
}

/**
 * The screensaver's music while it shows (put in each of its forms: its own screen, the TV's screensaver, One player).
 * Stops with it, and fades out when a song starts elsewhere.
 */
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
@Composable
internal fun SaverMusic(app: GlassApp) {
    val st = app.settings
    if (!st.saverMusic) return
    val ctx = LocalContext.current
    val player = androidx.compose.runtime.remember {
        androidx.media3.exoplayer.ExoPlayer.Builder(ctx).setMediaSourceFactory(VideoCache.safe(ctx)).build().apply {
            volume = 0f
            repeatMode = androidx.media3.common.Player.REPEAT_MODE_ALL
            addListener(object : androidx.media3.common.Player.Listener {
                // Files that failed one after another: once every file has, it stops (it went round them for as long as
                // the screensaver showed when none could play).
                var failed = 0
                override fun onPlayerError(e: androidx.media3.common.PlaybackException) {
                    com.glasslauncher.tv.data.MediaLog.error("Screensaver music", this@apply, e)
                    failed++
                    if (mediaItemCount > 1 && failed < mediaItemCount) { seekToNextMediaItem(); prepare() }
                    else Glog.w("Screensaver music: none of the files plays")
                }
                override fun onIsPlayingChanged(isPlaying: Boolean) { if (isPlaying) failed = 0 }
            })
        }
    }
    DisposableEffect(Unit) { onDispose { runCatching { player.release() } } }
    LaunchedEffect(Unit) {
        val list = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { SaverSound.tracks(ctx) }
        if (list.isEmpty()) { Glog.i("Screensaver music: no music files"); return@LaunchedEffect }
        Glog.i("Screensaver music: ${list.size} tracks")
        player.setMediaItems(list.map { androidx.media3.common.MediaItem.fromUri(it) })
        player.prepare()
        var vol = 0f
        while (true) {
            // (Fades in at the start, out under a song played elsewhere, in again after it.)
            val want = if (SaverSound.songElsewhere()) 0f else st.saverMusicVolume.coerceIn(0, 100) / 100f
            vol += (want - vol).coerceIn(-0.05f, 0.05f)
            player.volume = vol
            player.playWhenReady = vol > 0f || want > 0f
            kotlinx.coroutines.delay(100)
        }
    }
}
