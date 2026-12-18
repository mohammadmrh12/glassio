package com.glasslauncher.tv.data

import android.content.ComponentName
import android.content.Context
import android.graphics.Bitmap
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import kotlinx.coroutines.flow.MutableStateFlow

/**
 * What music is playing on the TV, from any app (Spotify, YouTube Music, Apple Music, Anghami, Deezer…), and its
 * controls. Android hands out the other apps' media sessions only to a notification listener ([MusicListener]):
 * Glassio switches that on for itself through the TV's debugging connection (or its secure-settings right).
 * Video apps (Nuvio, Stremio, Netflix…) are left out: only music counts.
 */
object NowPlaying {
    data class Track(
        val pkg: String, val title: String, val artist: String, val album: String, val art: Bitmap?,
        val duration: Long, val position: Long, val at: Long, val speed: Float, val playing: Boolean,
        /** What its lyrics are found by: a YouTube video's own title and channel, also when [title] / [artist] show it as
         *  the song (#140). Found by the tidied names, another recording's words came (NetEase's "Blinding Lights" for its
         *  4:22 video, not in time with it); by the video's title they were the ones in time, as before. */
        val lookTitle: String = title, val lookArtist: String = artist,
    ) {
        /** The position now (it moves on by itself while playing). */
        fun positionNow(): Long = if (!playing) position else (position + ((android.os.SystemClock.elapsedRealtime() - at) * speed).toLong()).coerceAtMost(if (duration > 0) duration else Long.MAX_VALUE)
        val key get() = "$pkg|$title|$artist"
    }

    val track = MutableStateFlow<Track?>(null)
    /**
     * While YouTube is the session followed (a video playing), the music app under it (Spotify paused by it):
     * the music page shows that one until YouTube has really played on as music, rather than going and coming back.
     */
    val alt = MutableStateFlow<Track?>(null)
    /** Shuffle in the playing app: one state for every player (menu, music mode, island). */
    val shuffled = androidx.compose.runtime.mutableStateOf(false)
    /** The song playing starts again when it ends (the shuffle button's second press), in the same way one state for every player. */
    val repeating = androidx.compose.runtime.mutableStateOf(false)
    /** The playing app takes shuffle from outside, and the song can be played again (by the app, or by Glassio going back to its start). */
    val canShuffle = androidx.compose.runtime.mutableStateOf(true)
    val canRepeat = androidx.compose.runtime.mutableStateOf(true)
    /** What the app last said, and what was set here (kept until the app says something else). */
    private var reported: Boolean? = null
    private var userShuffle: Boolean? = null
    private var reportedRepeat: Boolean? = null
    private var userRepeat: Boolean? = null
    /** Glassio itself starts the song again just before it ends (the app has no "repeat one" to set from outside, or didn't take it). */
    @Volatile private var ownRepeat = false
    /** The app's own repeat mode before "this song again" was set in it (put back when it is turned off). */
    @Volatile private var repeatBefore = 0
    @Volatile private var shuffleAskedAt = 0L
    @Volatile private var shuffleAsking = false
    /**
     * The followed session through the support library, kept for as long as it is followed: shuffle and repeat are
     * only readable there, and only once the session has handed over its "extra binder", which it is asked for when
     * this is made and answers a moment later. (Made anew for every reading, as it was, the answer was never there
     * yet: shuffle always read as "unknown", and the button never showed a shuffle turned on in the app itself.)
     */
    @Volatile private var compatCtl: android.support.v4.media.session.MediaControllerCompat? = null
    private val compatCb = object : android.support.v4.media.session.MediaControllerCompat.Callback() {
        override fun onSessionReady() { askModes() }
        override fun onShuffleModeChanged(shuffleMode: Int) { modesAre(shuffleMode, -1) }
        override fun onRepeatModeChanged(repeatMode: Int) { modesAre(-1, repeatMode) }
    }
    @Volatile private var controller: MediaController? = null
    @Volatile private var started = false

    /** The music apps Glassio knows (for the dock icon's "platform" and to tell music from video). */
    val MUSIC_APPS = linkedMapOf(
        "com.spotify.tv.android" to "Spotify", "com.spotify.music" to "Spotify", "com.google.android.youtube.tvmusic" to "YouTube Music",
        "com.google.android.apps.youtube.music" to "YouTube Music", "com.apple.android.music" to "Apple Music", "com.anghami" to "Anghami",
        // An unofficial Apple Music client for TVs (lavande16/Apple-Music-For-Android-TV, discussion #145).
        "com.applemusic.lavande" to "Apple Music",
        "deezer.android.tv" to "Deezer", "deezer.android.app" to "Deezer", "com.aspiro.tidal" to "TIDAL", "com.soundcloud.android" to "SoundCloud",
        "com.amazon.mp3" to "Amazon Music", "com.amazon.music.tv" to "Amazon Music", "com.pandora.android.atv" to "Pandora", "com.pandora.android" to "Pandora",
        "com.clearchannel.iheartradio.controller" to "iHeart", "com.clearchannel.iheartradio.tv" to "iHeart", "com.soundcloud.android.tv" to "SoundCloud",
        "tunein.player" to "TuneIn", "radiotime.player" to "TuneIn", "com.sirius" to "SiriusXM", "com.siriusxm.androidtv" to "SiriusXM",
        "com.qobuz.music" to "Qobuz", "com.napster.android" to "Napster", "com.audiomack" to "Audiomack", "com.plexapp.plexamp" to "Plexamp",
        "com.jio.media.jiobeats" to "JioSaavn", "com.gaana" to "Gaana", "com.tencent.ibg.joox" to "JOOX", "com.skysoft.kkbox.android" to "KKBOX",
        "ru.yandex.music" to "Yandex Music", "com.zvooq.openplay" to "Zvuk", "com.vk.music" to "VK Music", "com.bandcamp.android" to "Bandcamp",
        "com.idagio.app" to "IDAGIO", "com.primephonic.android" to "Apple Classical", "com.boomplay.music" to "Boomplay", "com.audials" to "Audials",
        "com.maxmpz.audioplayer" to "Poweramp", "org.videolan.vlc.music" to "VLC", "com.foobar2000.foobar2000" to "foobar2000",
        "com.radio.garden" to "Radio Garden", "com.radio.fmradio" to "Radio FM", "com.spotify.lite" to "Spotify Lite",
        "com.google.android.apps.podcasts" to "Podcasts", "au.com.shiftyjelly.pocketcasts" to "Pocket Casts", "com.audible.application" to "Audible",
    )
    private val VIDEO_APPS = setOf(
        "space.nuvio.nativelegacy", "casa.nuviofy.tv", "com.nuvio.tv", "com.nuvio.app", "com.nuvio.tv.test", "com.nuvioreshaped.tv", "com.stremio.one", "com.netflix.ninja",
        "com.apple.atve.androidtv.appletv", "com.amazon.amazonvideo.livingroom", "com.disney.disneyplus",
        "org.videolan.vlc", "org.xbmc.kodi", "net.mbc.shahidTV", "com.glasslauncher.tv", "com.glasslauncher.tv.play",
        // TizenTube Cobalt: no playing on in the background (its sound stops when it leaves the screen), so it is no music
        // app: its idle player with its icon stood in its rows' place after a video (his report). It shows its rows.
        "io.gh.reisxd.tizentube.cobalt",
    )

    private fun listener(ctx: Context) = ComponentName(ctx, MusicListener::class.java)

    fun hasAccess(ctx: Context): Boolean = runCatching {
        android.provider.Settings.Secure.getString(ctx.contentResolver, "enabled_notification_listeners").orEmpty().contains(listener(ctx).flattenToString())
    }.getOrDefault(false)

    /** Blocking. Lets Glassio read the media sessions (its notification listener on). */
    fun grant(ctx: Context): Boolean {
        val comp = listener(ctx).flattenToString()
        if (hasAccess(ctx)) return true
        // The play build never gives itself a right: the person turns it on in the TV's settings (Notification access).
        if (Store.PLAY) return false
        LocalShell.run(ctx, "cmd notification allow_listener $comp")
        if (!hasAccess(ctx)) runCatching {
            val cur = android.provider.Settings.Secure.getString(ctx.contentResolver, "enabled_notification_listeners").orEmpty()
            android.provider.Settings.Secure.putString(ctx.contentResolver, "enabled_notification_listeners", if (cur.isBlank()) comp else "$cur:$comp")
        }
        return hasAccess(ctx)
    }

    private val callback = object : MediaController.Callback() {
        override fun onPlaybackStateChanged(state: PlaybackState?) { publish() }
        override fun onMetadataChanged(metadata: MediaMetadata?) { publish() }
        override fun onSessionDestroyed() { controller = null; dropModes(); pick(lastCtx ?: return) }
    }
    @Volatile private var lastCtx: Context? = null
    private var msm: MediaSessionManager? = null
    private val sessionsListener = MediaSessionManager.OnActiveSessionsChangedListener { lastCtx?.let { pick(it) } }
    private val watched = HashMap<android.media.session.MediaSession.Token, MediaController>()
    private val watchCb = object : MediaController.Callback() {
        override fun onPlaybackStateChanged(state: PlaybackState?) {
            val s = state?.state
            if (s == PlaybackState.STATE_PLAYING || s == PlaybackState.STATE_BUFFERING || s == PlaybackState.STATE_CONNECTING) lastCtx?.let { pick(it) }
        }
    }

    /** Starts following the media sessions (once access is there). Safe to call again. */
    fun start(ctx: Context) {
        val app = ctx.applicationContext
        lastCtx = app
        if (started || !hasAccess(app)) { if (started) pick(app); return }
        runCatching {
            val m = app.getSystemService(MediaSessionManager::class.java) ?: return
            msm = m
            m.addOnActiveSessionsChangedListener(sessionsListener, listener(app), android.os.Handler(android.os.Looper.getMainLooper()))
            started = true
            pick(app)
        }.onFailure { Glog.w("Now playing", it) }
    }

    /** Other YouTube apps for the TV, each with its name (they play music and video, like YouTube). */
    val YOUTUBE_CLIENTS = linkedMapOf(
"org.smarttube.stable" to "SmartTube", "org.smarttube.beta" to "SmartTube Beta",
        "com.teamsmart.videomanager.tv" to "SmartTube", "com.liskovsoft.smarttubetv" to "SmartTube", "com.liskovsoft.smarttubetv.beta" to "SmartTube Beta",
        // (Electric Eel, a SmartTube fork (#51): followed for music and background playing like SmartTube.)
        "org.cygnusx1.electriceel.stable" to "Electric Eel", "org.cygnusx1.electriceel.beta" to "Electric Eel Beta",
    )
    /** Apps that play music as well as video: followed while they play (music left playing in YouTube). */
    private val SOMETIMES_MUSIC = setOf("com.google.android.youtube.tv", "com.google.android.youtube.googletv", "com.google.android.youtube") + YOUTUBE_CLIENTS.keys

    private fun isMusic(c: MediaController): Boolean {
        val pkg = c.packageName
        if (pkg in MUSIC_APPS) return true
        if (pkg in SOMETIMES_MUSIC) return c.playbackState?.state.let { it == PlaybackState.STATE_PLAYING || it == PlaybackState.STATE_BUFFERING || it == PlaybackState.STATE_PAUSED && c.sessionToken == controller?.sessionToken }
        if (pkg in VIDEO_APPS) return false
        // Any other app: music when it says so (its sound is music, or it is an audio app), or its song has an artist.
        val attrs = runCatching { c.playbackInfo?.audioAttributes }.getOrNull()
        if (attrs?.contentType == android.media.AudioAttributes.CONTENT_TYPE_MOVIE) return false
        if (attrs?.contentType == android.media.AudioAttributes.CONTENT_TYPE_MUSIC) return true
        if (lastCtx?.let { audioApp(it, pkg) } == true) return true
        val md = c.metadata ?: return false
        return !md.getString(MediaMetadata.METADATA_KEY_ARTIST).isNullOrBlank()
    }

    private val audioCache = java.util.concurrent.ConcurrentHashMap<String, Boolean>()
    /** The app calls itself an audio app (Android's app category). */
    fun audioApp(ctx: Context, pkg: String): Boolean = audioCache.getOrPut(pkg) {
        runCatching { ctx.packageManager.getApplicationInfo(pkg, 0).category == android.content.pm.ApplicationInfo.CATEGORY_AUDIO }.getOrDefault(false)
    }

    /**
     * The TV's media sessions, each with its app's name. Every reading of the sessions goes through here: a TV can list
     * a session whose app has no name (a VS KM7 on Android 11, #144), and that name went on into code that needs one:
     * Glassio closed as soon as such a session reported its state.
     */
    fun sessions(ctx: Context): List<MediaController> = runCatching {
        (msm ?: ctx.getSystemService(MediaSessionManager::class.java))?.getActiveSessions(listener(ctx))
    }.getOrNull().orEmpty().filter { it.packageName != null }

    /** The music session to follow: the one playing, else the last one that has a song. */
    private fun pick(ctx: Context) {
        val all = sessions(ctx)
        val list = all.filter { isMusic(it) }
        // The one playing; else the one followed so far, while it is still there (stopped from Glassio too: its
        // player goes, and another app's paused song from before didn't come up under it); else the last to play.
        // (Starting counts: Spotify paused as SoundCloud was still loading, and the player stayed with Spotify.)
        val best = list.firstOrNull { it.playbackState?.state == PlaybackState.STATE_PLAYING }
            ?: list.firstOrNull { it.sessionToken != controller?.sessionToken && it.playbackState?.state.let { s -> s == PlaybackState.STATE_BUFFERING || s == PlaybackState.STATE_CONNECTING } }
            ?: list.firstOrNull { it.sessionToken == controller?.sessionToken }
            // (Not after Stop here: the song stopped went, and another app's paused song came up in its place.)
            ?: list.maxByOrNull { lastPlayed[it.packageName] ?: 0L }?.takeIf { !afterStop && (lastPlayed[it.packageName] ?: 0L) > 0L }
            ?: list.firstOrNull().takeIf { controller == null && !afterStop }
        if (list.any { it.playbackState?.state == PlaybackState.STATE_PLAYING }) afterStop = false
        list.forEach { if (it.playbackState?.state == PlaybackState.STATE_PLAYING) lastPlayed[it.packageName] = android.os.SystemClock.uptimeMillis() }
        // Every music app is listened to (not only the one followed): one that starts playing takes over at once.
        // (YouTube, SmartTube, TizenTube too while they don't play yet: their session often comes before their song, and
        // unwatched, their starting to play went unnoticed and the player stayed with a paused Spotify.)
        val musicTokens = list.map { it.sessionToken }.toSet()
        val heard = all.filter { it.sessionToken in musicTokens || it.packageName in SOMETIMES_MUSIC }
        val tokens = heard.map { it.sessionToken }.toSet()
        watched.keys.filter { it !in tokens }.forEach { t -> runCatching { watched.remove(t)?.unregisterCallback(watchCb) } }
        heard.forEach { c -> if (c.sessionToken !in watched) runCatching { c.registerCallback(watchCb, android.os.Handler(android.os.Looper.getMainLooper())); watched[c.sessionToken] = c } }
        if (best?.sessionToken != controller?.sessionToken) {
            runCatching { controller?.unregisterCallback(callback) }
            controller = best
            best?.registerCallback(callback, android.os.Handler(android.os.Looper.getMainLooper()))
            dropModes()
            compatCtl = best?.let { b ->
                runCatching { compat(ctx, b).also { it.registerCallback(compatCb, mainHandler) } }.onFailure { Glog.w("Shuffle state of ${b.packageName}", it) }.getOrNull()
            }
        }
        alt.value = if (best != null && best.packageName in SOMETIMES_MUSIC)
            list.filter { it.packageName !in SOMETIMES_MUSIC && it.sessionToken != best.sessionToken }.firstNotNullOfOrNull { trackOf(it) }
        else null
        publish()
    }

    private fun publish() {
        // The app's shuffle and repeat are asked for off the main thread, at most once a second (a call into the
        // music app: made on the main thread at every update of the song's state, it held the home screen for as
        // long as that app took to answer, frames of 200-300 ms on the way back from the screensaver with a song).
        val now = android.os.SystemClock.uptimeMillis()
        if (now - shuffleAskedAt > 1000) { shuffleAskedAt = now; askModes() }
        controller?.let { c ->
            // (Glassio's own repeating needs a jump in the song and the song's length: not a radio.)
            val cs = can(c, SHUFFLE_BITS); val cr = can(c, REPEAT_BIT) || (can(c, SEEK_BIT) && (c.metadata?.getLong(MediaMetadata.METADATA_KEY_DURATION) ?: 0L) > 0L)
            if (canShuffle.value != cs) canShuffle.value = cs
            if (canRepeat.value != cr) canRepeat.value = cr
        }
        artWaiting = false
        val t = controller?.let { trackOf(it) }
        t?.let { seenAt[it.pkg] = android.os.SystemClock.uptimeMillis() }
        // A new song whose artwork is still coming from its link (SoundCloud and others): the last song stays a moment
        // (up to 1.5 s) and the new one comes with its picture, all at once like Spotify's, not first with Glassio's
        // stand-in picture and then again with its own.
        val old = track.value
        if (t != null && artWaiting && old != null && old.pkg == t.pkg && old.title != t.title) {
            val now = android.os.SystemClock.uptimeMillis()
            if (waitFor != t.title) { waitFor = t.title; waitUntil = now + 1500 }
            if (now < waitUntil) { mainHandler.removeCallbacks(waitDone); mainHandler.postDelayed(waitDone, waitUntil - now); return }
        }
        waitFor = null
        // Play / Pause pressed here: an update still saying the old state (it often comes first) doesn't undo it.
        val want = pendingPlaying
        track.value = if (t != null && want != null && android.os.SystemClock.uptimeMillis() < pendingUntil && t.playing != want) t.copy(playing = want)
            else { if (t?.playing == want) pendingPlaying = null; t }
        repeatPlan()
    }
    /** For testing: every media session and the fields of its song (log "GlassMedia"). */
    fun dumpSessions(ctx: Context) {
        android.util.Log.i("GlassMedia", "media key app=" + runCatching { if (android.os.Build.VERSION.SDK_INT >= 33) ctx.getSystemService(MediaSessionManager::class.java)?.mediaKeyEventSessionPackageName else "n/a" }.fold({ it.toString() }, { it.javaClass.simpleName + " " + it.message }))
        sessions(ctx).forEach { c ->
            val md = c.metadata
            val keys = md?.keySet().orEmpty().joinToString(", ") { k -> k.removePrefix("android.media.metadata.") + "=" + (runCatching { md?.getString(k) }.getOrNull()?.take(40) ?: "…") }
            val compat = compatCtl?.takeIf { c.sessionToken == controller?.sessionToken }
            android.util.Log.i("GlassMedia", "${c.packageName} state=${c.playbackState?.state} music=${isMusic(c)} followed=${c.sessionToken == controller?.sessionToken} " +
                "pos=${c.playbackState?.position} dur=${md?.getLong(MediaMetadata.METADATA_KEY_DURATION)} actions=${c.playbackState?.actions} canShuffle=${can(c, SHUFFLE_BITS)} canRepeat=${can(c, REPEAT_BIT)} canSeek=${can(c, SEEK_BIT)} " +
                "ready=${runCatching { compat?.isSessionReady }.getOrNull()} shuffleMode=${runCatching { compat?.shuffleMode }.getOrNull()} repeatMode=${runCatching { compat?.repeatMode }.getOrNull()} " +
                "glassio: shuffled=${shuffled.value} repeating=${repeating.value} ownRepeat=$ownRepeat | $keys")
        }
    }
    /** A YouTube video's title, channel and picture, by its id (asked once, in the background). */
    private val ytCache = java.util.concurrent.ConcurrentHashMap<String, Triple<String, String, Bitmap?>>()
    private val ytAsked = java.util.Collections.newSetFromMap(java.util.concurrent.ConcurrentHashMap<String, Boolean>())
    private fun ytInfo(id: String): Triple<String, String, Bitmap?>? {
        ytCache[id]?.let { return it }
        if (ytAsked.add(id)) Bg.io("glass-ytinfo") {
            runCatching {
                val c = java.net.URL("https://www.youtube.com/oembed?format=json&url=" + java.net.URLEncoder.encode("https://www.youtube.com/watch?v=$id", "UTF-8"))
                    .openConnection() as java.net.HttpURLConnection
                c.connectTimeout = 5000; c.readTimeout = 6000
                val o = try { org.json.JSONObject(c.inputStream.bufferedReader().use { it.readText() }) } finally { c.disconnect() }
                val pic = runCatching {
                    val p = java.net.URL("https://i.ytimg.com/vi/$id/hqdefault.jpg").openConnection() as java.net.HttpURLConnection
                    p.connectTimeout = 5000; p.readTimeout = 6000
                    try { p.inputStream.use { android.graphics.BitmapFactory.decodeStream(it) } } finally { p.disconnect() }
                }.getOrNull()?.let { b ->
                    // The 4:3 picture has black bars: its 16:9 middle, made square around the centre like an album cover.
                    val h = b.width * 9 / 16; val y = (b.height - h) / 2; val side = minOf(b.width, h); val x = (b.width - side) / 2
                    Bitmap.createBitmap(b, x, y.coerceAtLeast(0), side, side)
                }
                ytCache[id] = Triple(o.optString("title"), o.optString("author_name"), pic)
                android.os.Handler(android.os.Looper.getMainLooper()).post { publish() }
            }.onFailure { Glog.w("YouTube info $id", it) }
        }
        return null
    }

    /** The song whose artwork is awaited, and until when (see publish). */
    @Volatile private var artWaiting = false
    @Volatile private var waitFor: String? = null
    @Volatile private var waitUntil = 0L
    private val mainHandler by lazy { android.os.Handler(android.os.Looper.getMainLooper()) }
    private val waitDone = Runnable { publish() }

    private val seenAt = java.util.concurrent.ConcurrentHashMap<String, Long>()
    /** [pkg] had a song a moment ago (between two videos an app's session is empty for a second or two). */
    fun hadSong(pkg: String, withinMs: Long = 6000) = android.os.SystemClock.uptimeMillis() - (seenAt[pkg] ?: -withinMs * 2) < withinMs
    @Volatile private var pendingPlaying: Boolean? = null
    @Volatile private var pendingUntil = 0L

    /** The song of one session, or nothing (no title, stopped, or stopped from Glassio). */
    /** Words in brackets that only say what kind of video it is (any of them makes the brackets go). */
    private val VIDEO_WORDS = setOf("official", "oficial", "officiel", "ufficiale", "offiziell", "offizielles", "video", "vídeo", "videoclip",
        "videoclipe", "clip", "clipe", "audio", "áudio", "lyric", "lyrics", "letra", "paroles", "visualizer", "visualiser", "mv", "hd", "hq",
        "4k", "8k", "vevo", "كليب", "فيديو", "حصريا", "حصري", "اوديو", "أوديو")
    /**
     * Of those, the ones that say the video is music (brackets of HD / 4K / Video alone only go: "Minecraft - Episode 5 (HD)"
     * was split into a song). "Official" counts with video, audio, music or clip beside it, never with one of [NOT_MUSIC].
     */
    private val MUSIC_WORDS = setOf("videoclip", "videoclipe", "clipe", "audio", "áudio", "lyric", "lyrics", "letra", "paroles",
        "visualizer", "visualiser", "mv", "vevo", "كليب", "حصريا", "حصري", "اوديو", "أوديو")
    private val OFFICIAL = setOf("official", "oficial", "officiel", "ufficiale", "offiziell", "offizielles")
    private val WITH_OFFICIAL = setOf("video", "vídeo", "audio", "áudio", "music", "musik", "musique", "musical", "clip")
    private val NOT_MUSIC = setOf("trailer", "teaser", "gameplay", "walkthrough", "review", "episode", "ep", "reaction", "tutorial",
        "podcast", "interview", "vlog", "highlights", "documentary", "تريلر", "إعلان", "اعلان", "حلقة", "الحلقة")
    private val WORDS_SPLIT = Regex("""[^\p{L}\p{N}]+""")
    private val BRACKETS = Regex("""\s*[(\[]([^)\]]*)[)\]]""")
    private val AFTER_BAR = Regex("""\s+\|\s+(.*)$""")
    private val TAIL_KIND = Regex("""(?i)\s+(M/V|MV|Official (Music )?Video)$""")
    private val SPACES = Regex("""\s\s+""")
    private val VEVO_END = Regex("""(?i)\s*VEVO$""")
    private val NOT_LETTERS = Regex("""[^\p{L}\p{N}]""")
    private val QUOTED = Regex("""^(.+?)\s*["“「『](.+?)["”」』]\s*$""")
    private val DASH = Regex("""\s+[-–—‒―]\s+""")
    private val CHANNEL_TAIL = Regex("""(official|oficial|officiel|music|musica|musique|tv|channel|band)+$""")

    /**
     * A YouTube app's song as a song (#140): the video's title "The Weeknd - Blinding Lights (Official Video)" and its
     * channel "TheWeekndVEVO" become "Blinding Lights" by "The Weeknd". Brackets go only when they say what kind of video
     * it is ([VIDEO_WORDS]), so "(Live at Wembley)" or "(feat. …)" stay, and so does what follows a " | " only when it is
     * one of those words. The title's two halves around " - " are the artist and the song, the other way round when the
     * second half is the channel. No " - ": the title as it is, and the channel without its "VEVO" / " - Topic".
     */
    private val TOPIC = Regex("""\s+-\s+(Topic|Tema|Тема|Thema|Thème|Temat|Téma|Tópico|Konu|Topik|Chủ đề|Onderwerp|주제|トピック|主題|主题|الموضوع|موضوع|נושא|Θέμα|หัวข้อ|विषय)$""")

    fun songOfVideo(title: String, channel: String): Pair<String, String> {
        // (Kept ready: it runs at every report of a YouTube app's playback.)
        fun words(s: String) = s.lowercase().replace("m/v", "mv").split(WORDS_SPLIT).filter { it.isNotEmpty() }
        fun kindOnly(s: String) = words(s).any { it in VIDEO_WORDS }
        fun music(s: String) = words(s).let { w -> w.none { it in NOT_MUSIC } && (w.any { it in MUSIC_WORDS } || (w.any { it in OFFICIAL } && w.any { it in WITH_OFFICIAL })) }
        var said = false
        var t = BRACKETS.replace(title) { m -> if (kindOnly(m.groupValues[1])) { if (music(m.groupValues[1])) said = true; "" } else m.value }
        t = AFTER_BAR.replace(t) { m -> if (kindOnly(m.groupValues[1])) { if (music(m.groupValues[1])) said = true; "" } else m.value }
        // ("M/V", "MV" or "Official Video" at the very end with no brackets: K-pop's and others' way.)
        t = TAIL_KIND.replace(t) { said = true; "" }
        t = t.replace(SPACES, " ").trim().ifBlank { title.trim() }
        val c0 = channel.trim()
        // YouTube Music's own channels: the title is the song's whole name ("Let It Be - Remastered 2009"), the channel
        // the artist. Split, its "- Remastered 2009" became the song (a reviewer's find).
        // ("Topic" in the language YouTube shows the channel in, as Web Scrobbler's YouTube connector lists them.)
        TOPIC.find(c0)?.let { m -> return t to c0.substring(0, m.range.first).trim() }
        val vevo = VEVO_END.containsMatchIn(c0)
        val chan = c0.replace(VEVO_END, "").trim()
        fun norm(s: String) = s.lowercase().replace(NOT_LETTERS, "")
        // Artist "Song" / Artist「Song」 (no dash): the words in quotes are the song.
        if (vevo || said) QUOTED.find(t)?.let { m -> return m.groupValues[2].trim() to m.groupValues[1].trim() }
        val halves = DASH.split(t, 2).map { it.trim() }
        if (halves.size == 2 && halves[0].isNotBlank() && halves[1].isNotBlank()) {
            // (An artist's own channel often carries a word after the name: "Artist Official", "Artist Music", "ArtistTV".)
            val c = norm(chan).replace(CHANNEL_TAIL, "").ifEmpty { norm(chan) }
            if (c.isNotEmpty() && norm(halves[1]) == c && norm(halves[0]) != c) return halves[0] to halves[1]
            // Only a video that says it is music is split: an artist's VEVO channel, the artist's name as the first half,
            // or brackets that said "Official Video", "Lyrics"... ("Minecraft - Episode 5" stays as it is).
            if (vevo || said || (c.isNotEmpty() && norm(halves[0]) == c)) return halves[1] to halves[0]
            return title.trim() to c0
        }
        return if (vevo || said) t to chan else title.trim() to c0
    }

    private fun trackOf(c: MediaController): Track? {
        val md = c.metadata ?: return null
        val ps = c.playbackState
        // SmartTube playing in the background sends its song with every field empty but the video's id: its title,
        // channel and picture come from YouTube by that id (until then, the app's name).
        val vid = md.getString(MediaMetadata.METADATA_KEY_MEDIA_ID)?.takeIf { c.packageName in YOUTUBE_CLIENTS && Regex("[A-Za-z0-9_-]{11}").matches(it) }
        val own = (md.getString(MediaMetadata.METADATA_KEY_TITLE) ?: md.getString(MediaMetadata.METADATA_KEY_DISPLAY_TITLE))?.takeIf { it.isNotBlank() }
        val yt = if (own == null && vid != null) ytInfo(vid) else null
        val title0 = own ?: yt?.first ?: vid?.let { appLabel(c.packageName) }
        if (title0.isNullOrBlank()) return null
        val artist0 = md.getString(MediaMetadata.METADATA_KEY_ARTIST)?.takeIf { it.isNotBlank() } ?: md.getString(MediaMetadata.METADATA_KEY_DISPLAY_SUBTITLE)?.takeIf { it.isNotBlank() } ?: yt?.second ?: ""
        // A YouTube app's video as the song and its artist (*YouTube songs by name*; the app's name alone stays as it is).
        val asSong = c.packageName in SOMETIMES_MUSIC && (own != null || yt != null) &&
            (lastCtx?.applicationContext as? com.glasslauncher.tv.GlassApp)?.settings?.ytSongNames != false
        val (title, artist) = if (asSong) songOfVideo(title0, artist0) else title0 to artist0
        val art = if (own == null && yt?.third != null) yt.third else artOf(c, md, title0)
        val state = ps?.state ?: PlaybackState.STATE_NONE
        if (stoppedToken != null && c.sessionToken == stoppedToken) {
            if (state == PlaybackState.STATE_PLAYING) stoppedToken = null else return null
        }
        if (state == PlaybackState.STATE_STOPPED || state == PlaybackState.STATE_NONE || state == PlaybackState.STATE_ERROR) return null
        return Track(
            c.packageName, title, artist,
            md.getString(MediaMetadata.METADATA_KEY_ALBUM) ?: "", art, md.getLong(MediaMetadata.METADATA_KEY_DURATION),
            ps?.position ?: 0L, ps?.lastPositionUpdateTime ?: android.os.SystemClock.elapsedRealtime(), ps?.playbackSpeed?.takeIf { it > 0f } ?: 1f,
            state == PlaybackState.STATE_PLAYING || state == PlaybackState.STATE_BUFFERING,
            lookTitle = title0, lookArtist = artist0,
        )
    }

    /**
     * The song's artwork: the picture the app hands over, else the one at the link it gives (SoundCloud and others send
     * only a link: the player showed an empty grey square), loaded once in the background; until then, or when there
     * is none at all, Glassio's own artwork ([PlaceholderArt]).
     */
    private fun artOf(c: MediaController, md: MediaMetadata, title: String): Bitmap? {
        md.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART)?.let { return it }
        md.getBitmap(MediaMetadata.METADATA_KEY_ART)?.let { return it }
        md.getBitmap(MediaMetadata.METADATA_KEY_DISPLAY_ICON)?.let { return it }
        md.description?.iconBitmap?.let { return it }
        val uri = listOf(MediaMetadata.METADATA_KEY_ALBUM_ART_URI, MediaMetadata.METADATA_KEY_ART_URI, MediaMetadata.METADATA_KEY_DISPLAY_ICON_URI)
            .firstNotNullOfOrNull { k -> md.getString(k)?.takeIf { it.isNotBlank() } } ?: md.description?.iconUri?.toString()
        if (uri != null) {
            linkArt[uri]?.let { return it }
            loadArt(c.packageName, uri)
            if (uri !in artFailed && c.sessionToken == controller?.sessionToken) artWaiting = true
        }
        return PlaceholderArt.of(title)
    }

    private val linkArt = object : LinkedHashMap<String, Bitmap>(16, 0.75f, true) {
        override fun removeEldestEntry(e: MutableMap.MutableEntry<String, Bitmap>?) = size > 24
    }.let { java.util.Collections.synchronizedMap(it) }
    private val artLoading: MutableSet<String> = java.util.concurrent.ConcurrentHashMap.newKeySet()
    private val artFailed: MutableSet<String> = java.util.concurrent.ConcurrentHashMap.newKeySet()

    private fun loadArt(pkg: String, uri: String) {
        if (uri in artFailed || !artLoading.add(uri)) return
        val ctx = lastCtx ?: return
        Bg.io("glass-art") {
            val b = runCatching {
                val u = android.net.Uri.parse(uri)
                val bytes = when (u.scheme?.lowercase()) {
                    "http", "https" -> (java.net.URL(uri).openConnection() as java.net.HttpURLConnection).run {
                        connectTimeout = 5000; readTimeout = 8000; instanceFollowRedirects = true
                        try { inputStream.use { it.readBytes() } } finally { disconnect() }
                    }
                    else -> ctx.contentResolver.openInputStream(u)?.use { it.readBytes() }
                } ?: error("no data")
                // Not bigger than the player shows it (some apps link a 3000 px cover).
                val o = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
                android.graphics.BitmapFactory.decodeByteArray(bytes, 0, bytes.size, o)
                var sample = 1
                while (maxOf(o.outWidth, o.outHeight) / (sample * 2) >= 600) sample *= 2
                android.graphics.BitmapFactory.decodeByteArray(bytes, 0, bytes.size, android.graphics.BitmapFactory.Options().apply { inSampleSize = sample })
                    ?: error("not a picture")
            }.onFailure { Glog.w("Artwork of $pkg: ${it.javaClass.simpleName} ${it.message}") }.getOrNull()
            artLoading.remove(uri)
            if (b != null) linkArt[uri] = b else artFailed += uri
            if (b != null) android.os.Handler(android.os.Looper.getMainLooper()).post { publish() }
        }
    }

    /** For testing: what each media session hands over (log "GlassMedia"). */
    fun dump() {
        val ctx = lastCtx ?: return
        sessions(ctx).forEach { c ->
            val md = c.metadata
            android.util.Log.i("GlassMedia", "${c.packageName} state=${c.playbackState?.state} keys=${md?.keySet()?.sorted()} " +
                "bitmap=${md?.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART) != null || md?.getBitmap(MediaMetadata.METADATA_KEY_ART) != null || md?.getBitmap(MediaMetadata.METADATA_KEY_DISPLAY_ICON) != null} " +
                "uri=${(md?.getString(MediaMetadata.METADATA_KEY_ALBUM_ART_URI) ?: md?.getString(MediaMetadata.METADATA_KEY_ART_URI) ?: md?.getString(MediaMetadata.METADATA_KEY_DISPLAY_ICON_URI))?.substringBefore('?')?.take(60)} " +
                "descIcon=${md?.description?.iconBitmap != null}/${md?.description?.iconUri?.scheme}")
        }
    }

    fun playPause() {
        val c = controller ?: return
        val playing = c.playbackState?.state == PlaybackState.STATE_PLAYING
        // Shown at once (the button, the page's dim, the dock's glass): the app's own report came a moment later.
        pendingPlaying = !playing; pendingUntil = android.os.SystemClock.uptimeMillis() + 1500
        track.value?.let { t -> track.value = t.copy(playing = !playing, position = t.positionNow(), at = android.os.SystemClock.elapsedRealtime()) }
        // Sent off the main thread: Play waits on the system (it lets the app start in the background first) and
        // held the screen still for a moment on every resume.
        Bg.io("glass-play") { runCatching { if (playing) c.transportControls.pause() else c.transportControls.play() } }
    }
    /** Play (never pause): for an app just woken, which may not take it at first. */
    fun play() { val c = controller ?: return; Bg.io("glass-play") { runCatching { c.transportControls.play() } } }
    /** [pkg]'s media session, null when it has none or Glassio may not read the sessions. */
    fun sessionOf(ctx: Context, pkg: String): MediaController? = runCatching {
        sessions(ctx).firstOrNull { it.packageName == pkg }
    }.getOrNull()
    /** Play in [pkg]'s own session, whichever session is followed (false: it has none). */
    fun playIn(ctx: Context, pkg: String): Boolean {
        val c = sessionOf(ctx, pkg) ?: return false
        Bg.io("glass-play") { runCatching { c.transportControls.play() }.onFailure { Glog.w("Play in $pkg", it) } }
        return true
    }
    /** [pkg]'s own session says it plays. */
    fun playingIn(ctx: Context, pkg: String): Boolean = sessionOf(ctx, pkg)?.playbackState?.state.let { it == PlaybackState.STATE_PLAYING || it == PlaybackState.STATE_BUFFERING }
    /** The app the TV's own Play key would go to now (Android 13+, where the TV tells Glassio), else null. */
    fun mediaKeyApp(ctx: Context): String? =
        if (android.os.Build.VERSION.SDK_INT < 33) null
        else runCatching { ctx.getSystemService(MediaSessionManager::class.java)?.mediaKeyEventSessionPackageName }.getOrNull()?.takeIf { it.isNotEmpty() }
    /** What the app itself reports now (not what Glassio shows ahead of it). */
    fun reallyPlaying(): Boolean = controller?.playbackState?.state == PlaybackState.STATE_PLAYING
    fun next() { controller?.transportControls?.skipToNext() }
    fun previous() { controller?.transportControls?.skipToPrevious() }
    /** Stops the music (and the player view goes away). */
    fun stop() {
        val c = controller ?: run { track.value = null; return }
        // Paused first (Spotify and others ignore "stop" and played on), then stopped; the player stays away until
        // something plays again.
        stoppedToken = c.sessionToken
        afterStop = true
        stoppedAt = android.os.SystemClock.uptimeMillis()
        runCatching { c.transportControls.pause() }
        runCatching { c.transportControls.stop() }
        track.value = null
    }
    /** Stopped here, and nothing has played since: no other app's paused song takes its place. */
    @Volatile private var afterStop = false
    /** When Stop was pressed here (the player then goes at once, not after the short hold of MusicUi.heldTrack). */
    @Volatile var stoppedAt = 0L
    /** When each app last played (which one comes back when the one followed goes away). */
    private val lastPlayed = java.util.concurrent.ConcurrentHashMap<String, Long>()
    /** Stopped from Glassio: this session shows nothing until it plays again. */
    @Volatile private var stoppedToken: android.media.session.MediaSession.Token? = null
    // What a session says it takes from outside (PlaybackStateCompat's action bits: the platform's PlaybackState has no names for these).
    private const val SHUFFLE_BITS = (1L shl 21) or (1L shl 19)
    private const val REPEAT_BIT = 1L shl 18
    private const val SEEK_BIT = 1L shl 8
    private fun can(c: MediaController, bits: Long) = ((c.playbackState?.actions ?: 0L) and bits) != 0L
    private fun compat(ctx: Context, c: MediaController) =
        android.support.v4.media.session.MediaControllerCompat(ctx, android.support.v4.media.session.MediaSessionCompat.Token.fromToken(c.sessionToken))

    /**
     * Shuffle on / off in the playing app. Lit here only for an app that says it takes shuffle from outside (Spotify
     * does; SoundCloud doesn't): for the others it is still sent, and the button follows what the app reports, so it
     * never shows a shuffle that isn't there.
     */
    fun shuffle(ctx: Context, on: Boolean) {
        val c = controller
        if (c == null || can(c, SHUFFLE_BITS)) { userShuffle = on; shuffled.value = on }
        c ?: return
        Glog.i("Shuffle ${if (on) "on" else "off"} in ${c.packageName}" + if (can(c, SHUFFLE_BITS)) "" else " (it doesn't say it takes it)")
        Bg.io("glass-shuffle-set") {
            runCatching {
                val m = compatCtl ?: compat(ctx, c)
                m.transportControls.setShuffleMode(if (on) android.support.v4.media.session.PlaybackStateCompat.SHUFFLE_MODE_ALL else android.support.v4.media.session.PlaybackStateCompat.SHUFFLE_MODE_NONE)
                // What the app says a moment later counts (one that says it takes shuffle and stays as it was).
                kotlinx.coroutines.delay(1500)
                val now = m.shuffleMode
                if (now >= 0) mainHandler.post { if (userShuffle == on && controller?.sessionToken == c.sessionToken) { userShuffle = null; modesAre(now, -1) } }
            }.onFailure { Glog.w("Shuffle", it) }
        }
    }
    /** The session followed is another one, or gone: nothing of its shuffle and repeat stays (the button, Glassio's own repeating, the app's earlier mode). */
    private fun dropModes() {
        runCatching { compatCtl?.unregisterCallback(compatCb) }
        compatCtl = null
        reported = null; userShuffle = null; reportedRepeat = null; userRepeat = null; ownRepeat = false; repeatBefore = 0; soughtAt = -1L
        mainHandler.removeCallbacks(repeatTick)
        if (shuffled.value) shuffled.value = false
        if (repeating.value) repeating.value = false
    }
    /** Asks the app for its shuffle and repeat modes (off the main thread), once it can tell. */
    private fun askModes() {
        val m = compatCtl ?: return
        if (shuffleAsking) return
        shuffleAsking = true
        Bg.io("glass-shuffle") {
            val ready = runCatching { m.isSessionReady }.getOrDefault(false)
            val sh = if (ready) runCatching { m.shuffleMode }.getOrDefault(-1) else -1
            val rp = if (ready) runCatching { m.repeatMode }.getOrDefault(-1) else -1
            mainHandler.post { shuffleAsking = false; if (m === compatCtl) modesAre(sh, rp) }
        }
    }
    /**
     * What the app says its shuffle and repeat modes are (-1: it doesn't say). On the main thread. What was set here
     * shows until the app says something else than it said before (changed in the app itself: the app's word counts).
     */
    private fun modesAre(sh: Int, rp: Int) {
        if (sh >= 0) {
            val r = sh == android.support.v4.media.session.PlaybackStateCompat.SHUFFLE_MODE_ALL || sh == android.support.v4.media.session.PlaybackStateCompat.SHUFFLE_MODE_GROUP
            if (reported != null && r != reported) userShuffle = null
            reported = r
        }
        (userShuffle ?: reported ?: false).let { if (shuffled.value != it) shuffled.value = it }
        if (rp >= 0) {
            val r = rp == android.support.v4.media.session.PlaybackStateCompat.REPEAT_MODE_ONE
            // (Glassio's own repeating ends with it too.)
            if (reportedRepeat != null && r != reportedRepeat) { userRepeat = null; ownRepeat = false; repeatPlan() }
            reportedRepeat = r
        }
        (userRepeat ?: reportedRepeat ?: false).let { if (repeating.value != it) repeating.value = it }
    }

    /**
     * "This song again" on / off. An app that takes a repeat mode from outside is asked for "repeat one" (and gets
     * its earlier mode back when this is turned off); one that doesn't, or doesn't keep it, has its song started
     * again by Glassio a second before it ends ([repeatPlan]), which needs the app to take a jump in the song.
     */
    fun repeatOne(ctx: Context, on: Boolean) {
        userRepeat = on; repeating.value = on
        val c = controller ?: return
        val byApp = can(c, REPEAT_BIT)
        ownRepeat = on && !byApp
        Glog.i("This song again ${if (on) "on" else "off"} in ${c.packageName}" + if (byApp) " (the app's repeat)" else " (by Glassio)")
        repeatPlan()
        if (byApp) Bg.io("glass-repeat-set") {
            runCatching {
                val m = compatCtl ?: compat(ctx, c)
                if (on) {
                    repeatBefore = m.repeatMode.takeIf { it == android.support.v4.media.session.PlaybackStateCompat.REPEAT_MODE_ALL || it == android.support.v4.media.session.PlaybackStateCompat.REPEAT_MODE_GROUP }
                        ?: android.support.v4.media.session.PlaybackStateCompat.REPEAT_MODE_NONE
                    m.transportControls.setRepeatMode(android.support.v4.media.session.PlaybackStateCompat.REPEAT_MODE_ONE)
                    // Not kept by the app (it says it takes it, and stays as it was): Glassio does it.
                    kotlinx.coroutines.delay(1500)
                    if (m.repeatMode.let { it >= 0 && it != android.support.v4.media.session.PlaybackStateCompat.REPEAT_MODE_ONE }) mainHandler.post {
                        if (userRepeat == true && controller?.sessionToken == c.sessionToken) { ownRepeat = true; Glog.i("${c.packageName} didn't keep its repeat: Glassio starts the song again"); repeatPlan() }
                    }
                } else m.transportControls.setRepeatMode(repeatBefore)
            }.onFailure { Glog.w("Repeat", it) }
        }
    }

    /**
     * The shuffle button's press. With [withRepeat] (Settings → Music & app rows → *Shuffle button repeats a song*):
     * off → shuffle → this song again → off, leaving out a step the playing app can't do. Without: shuffle on / off.
     */
    fun cycle(ctx: Context, withRepeat: Boolean) {
        when {
            !withRepeat -> shuffle(ctx, !shuffled.value)
            repeating.value -> repeatOne(ctx, false)
            !canRepeat.value -> shuffle(ctx, !shuffled.value)
            shuffled.value -> { shuffle(ctx, false); repeatOne(ctx, true) }
            canShuffle.value -> shuffle(ctx, true)
            else -> repeatOne(ctx, true)
        }
    }

    /** QA (dev key, `--ei song_end N`): the song playing jumps to [seconds] before its end. */
    fun qaNearEnd(seconds: Int) {
        val c = controller ?: return
        val d = track.value?.duration?.takeIf { it > 0 } ?: return
        Bg.io("glass-qa-seek") { runCatching { c.transportControls.seekTo((d - seconds * 1000L).coerceAtLeast(0)) } }
    }

    // ---- Glassio's own "this song again": back to the song's start a second before it ends
    private const val REPEAT_LEAD = 1000L
    /**
     * The report of the app (its time stamp) on which the song was sent back to its start: never twice on one report.
     * (The song's state is also published again for other reasons, a picture that arrived for one: the place in the
     * song is then still the old one, near the end.)
     */
    @Volatile private var soughtAt = -1L
    private val repeatTick = Runnable { repeatCheck() }
    private fun repeatPlan() {
        mainHandler.removeCallbacks(repeatTick)
        if (!ownRepeat) return
        val t = track.value ?: return
        if (!t.playing || t.duration <= 0 || t.at == soughtAt) return
        mainHandler.postDelayed(repeatTick, (((t.duration - t.positionNow()) / t.speed).toLong() - REPEAT_LEAD).coerceAtLeast(0))
    }
    private fun repeatCheck() {
        if (!ownRepeat) return
        val c = controller ?: return
        val t = track.value ?: return
        if (!t.playing || t.duration <= 0 || t.at == soughtAt) return
        if (t.duration - t.positionNow() > REPEAT_LEAD + 300) { repeatPlan(); return }
        soughtAt = t.at
        Glog.i("This song again: ${c.packageName} back to its start")
        Bg.io("glass-repeat") { runCatching { c.transportControls.seekTo(0) }.onFailure { Glog.w("Repeat", it) } }
    }
    /** Apps that play video as well as music (YouTube): their playing counts as music only once it goes on. */
    fun sometimesMusic(pkg: String) = pkg in SOMETIMES_MUSIC
    fun appLabel(pkg: String): String = MUSIC_APPS[pkg] ?: YOUTUBE_CLIENTS[pkg] ?: if (pkg in SOMETIMES_MUSIC) "YouTube" else
        lastCtx?.let { c -> runCatching { c.packageManager.getApplicationLabel(c.packageManager.getApplicationInfo(pkg, 0)).toString() }.getOrNull() } ?: pkg.substringAfterLast('.')
}

/** Glassio's notification listener: only there so Android lets it read the media sessions (no notifications are used). */
class MusicListener : android.service.notification.NotificationListenerService() {
    override fun onListenerConnected() { super.onListenerConnected(); NowPlaying.start(this) }
}
