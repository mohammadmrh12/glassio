package com.glasslauncher.tv.ui

import androidx.compose.ui.layout.layout

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.togetherWith
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.graphicsLayer
import kotlin.math.roundToInt
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.glasslauncher.tv.GlassApp
import com.glasslauncher.tv.data.NowPlaying
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** The music player's shared bits: what opens the menu on its music page (the dock's Music icon). */
object MusicUi {
    /** The island opened with no song: what it shows ("Nothing playing"; its buttons find no session and do nothing). */
    val NOTHING = NowPlaying.Track("", "Nothing playing", "", "", null, 0L, 0L, 0L, 0f, false)
    /**
     * Music mode takes the page only over the carousel: with your own picture, photos, video or the screensaver's
     * videos as the background, that background stays and the island shows the music instead.
     */
    fun stageAllowed(st: com.glasslauncher.tv.data.Settings): Boolean =
        when (st.bgMode) { "image" -> st.bgImage.isBlank(); "video" -> st.bgVideo.isBlank(); "aerial", "photos" -> false; else -> true }

    /** The music page's background for one song: the artwork blurred (the page) and its small copy for the glass. */
    class StagePics(val back: androidx.compose.ui.graphics.ImageBitmap, val glass: androidx.compose.ui.graphics.ImageBitmap?, val page: Boolean = false,
        /** A page's own blurred copy for the glass (the rows'): the dock's glass went lighter for a moment with the page itself. */
        val blur: androidx.compose.ui.graphics.ImageBitmap? = null)
    /** The song's pictures now, the last song's while the new one fades in over it, and that fade (0..1). */
    val stageCur = mutableStateOf<StagePics?>(null)
    val stagePrev = mutableStateOf<StagePics?>(null)
    val stageMix = androidx.compose.animation.core.Animatable(1f)
    private var stageKey: String? = null
    /** Bumped each time Glassio comes back on screen (YouTube's playing counts again only after 3 s from then). */
    val resumedRev = androidx.compose.runtime.mutableIntStateOf(0)
    /** Paused: the music page (and the glass over it) dims; 0..0.6, the same scale as the open-dock veil. */
    val pauseDim = androidx.compose.animation.core.Animatable(0f)
    /** Whether the selection was in the music player (it goes back to the carousel or the dock when the player goes). */
    var stageFocused = false

    /**
     * The same artwork comes as a new picture with every update from the music app (each position change): a few
     * of its pixels tell whether it is really another one.
     */
    fun artKey(b: android.graphics.Bitmap?): String? = b?.let {
        runCatching {
            var h = it.width * 31 + it.height
            for (y in 1..5) for (x in 1..5) h = h * 31 + it.getPixel(it.width * x / 6, it.height * y / 6)
            "${it.width}x${it.height}:$h"
        }.getOrNull()
    }

    /**
     * A new song's background: worked out off the main thread (it stuttered when blurred while drawing), then faded
     * in over the last one (both stay fully drawn under it, so the page never dips to black), the glass with it.
     */
    /**
     * The song for the music page: the playing one, or the last one for a moment after it went (between two songs,
     * or while an app changes its session, there is often a moment with no song: the page and the dock's glass
     * flashed the carousel picture). Stop from Glassio takes it away at once.
     */
    private val ytOkPkg = androidx.compose.runtime.mutableStateOf<String?>(null)
    private var ytOkRev = -1

    @Composable
    fun heldTrack(): NowPlaying.Track? {
        val t by NowPlaying.track.collectAsState()
        var last by remember { androidx.compose.runtime.mutableStateOf<NowPlaying.Track?>(null) }
        // YouTube plays videos too: leaving it with a video on, its session stayed "playing" for a second or two
        // before it stopped, and the music page flashed up and went (taking the selection with it). It counts as
        // music only once it has played on for 3 seconds.
        val yt = t?.pkg?.let { NowPlaying.sometimesMusic(it) } == true
        // TizenTube, SmartTube: a "song" is each video, and between two of them the session is empty a moment.
        val client = t?.pkg?.let { it in NowPlaying.YOUTUBE_CLIENTS } == true
        // (Once the app counts, its next songs and a pause keep it: each new video started the 3 seconds again, and
        // "Nothing playing" came up in between. Coming back to Glassio asks for them again.)
        // (Kept once for the whole screen: each player made again — the dock's, after another app was selected — asked
        // for the 3 seconds again, and showed "Nothing playing" meanwhile.)
        var okPkg by ytOkPkg
        // (Only YouTube's own app: TizenTube and SmartTube kept playing music behind the screensaver, and their player
        // went when it ended.)
        LaunchedEffect(resumedRev.intValue) { if (ytOkRev != resumedRev.intValue) { ytOkRev = resumedRev.intValue; if (okPkg !in NowPlaying.YOUTUBE_CLIENTS) okPkg = null } }
        LaunchedEffect(t?.pkg, t?.playing, yt) {
            val p = t?.pkg
            if (yt && t?.playing == true && p != null && okPkg != p) { delay(3000); okPkg = p }
        }
        val ytOk = yt && t?.pkg?.let { it == okPkg } == true
        // Until then the music app under it (Spotify, paused by the video) stays the page.
        val alt by NowPlaying.alt.collectAsState()
        val usable = if (yt && !ytOk) alt else t
        var lastClient by remember { androidx.compose.runtime.mutableStateOf(false) }
        LaunchedEffect(usable) {
            if (usable != null) { last = usable; lastClient = usable.pkg in NowPlaying.YOUTUBE_CLIENTS }
            else if (android.os.SystemClock.uptimeMillis() - NowPlaying.stoppedAt < 3000 || (yt && !client && !lastClient)) last = null
            else { delay(if (lastClient) 6000 else 1500); last = null }
        }
        return usable ?: last?.takeIf { android.os.SystemClock.uptimeMillis() - NowPlaying.stoppedAt > 3000 }
    }

    suspend fun stageTo(art: android.graphics.Bitmap?) {
        if (art == null) { stageKey = null; stageCur.value = null; stagePrev.value = null; stageMix.snapTo(1f); return }
        val key = artKey(art)
        if (key == stageKey && stageCur.value != null) return
        stageKey = key
        val pics = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
            runCatching { val b = blurredBackdrop(art, 70); StagePics(b, stagePicture(art, b)) }.getOrNull()
        } ?: return
        val old = stageCur.value
        if (old == null) { stageCur.value = pics; return }
        stageMix.snapTo(0f)
        stagePrev.value = old; stageCur.value = pics
        try { stageMix.animateTo(1f, androidx.compose.animation.core.tween(900)) }
        finally { kotlinx.coroutines.withContext(kotlinx.coroutines.NonCancellable) { stageMix.snapTo(1f); stagePrev.value = null } }
    }

    /** The music page coming back over another page (the channels' background): faded in, the glass with it. */
    suspend fun fadeFrom(page: androidx.compose.ui.graphics.ImageBitmap, blur: androidx.compose.ui.graphics.ImageBitmap? = null) {
        if (stageCur.value == null) return
        stageMix.snapTo(0f)
        stagePrev.value = StagePics(page, page, page = true, blur = blur)
        try { stageMix.animateTo(1f, androidx.compose.animation.core.tween(240)) }
        finally { kotlinx.coroutines.withContext(kotlinx.coroutines.NonCancellable) { stageMix.snapTo(1f); stagePrev.value = null } }
    }

    val openInMenu = mutableStateOf(false)
    const val DOCK_PKG = "music:player"
    /** The player with a song is drawn (see MusicStage). */
    val songPageUp = mutableStateOf(false)
    /** The dock's Music icon: the music page shows (even with Music mode off) until Back or the music stops. */
    val forced = mutableStateOf(false)
    /** Bumped to put the selection on the music page's Play button. */
    val focusRev = androidx.compose.runtime.mutableIntStateOf(0)
    /** A music app selected in the dock (its player shows in the carousel's place, also with nothing playing). */
    val dockApp = mutableStateOf<String?>(null)
    /** The dock's Music icon is selected: the music apps stand in the carousel's place. */
    val appsOn = mutableStateOf(false)
    @Volatile var appsFocused = false
    val appsEntry = FocusRequester()
    val appsShowing get() = appsOn.value && !forced.value
    /** Nuvio / Stremio selected in the dock: the carousel stays, also while music plays (the island shows it). */
    val carouselApp = mutableStateOf(false)
    /** The music apps are on screen now (not while a song plays: the player then). */
    val appsVisible = mutableStateOf(false)
    /** The idle player's app kept while its page fades out. */
    @Volatile var idleKept: String? = null
    /** The song for the player now: a music app selected in the dock shows only its own (another app's: its idle player). */
    fun songFor(t: NowPlaying.Track?): NowPlaying.Track? { val d = dockApp.value ?: idleKept; return t?.takeIf { forced.value || d == null || it.pkg == d } }
    /** Their grey page is on (also behind the open dock). */
    val appsPage = mutableStateOf(false)
    /** A music app (its player, not rows, unless chosen in Settings → Music / Channels). YouTube isn't one here. */
    fun isMusicApp(ctx: android.content.Context, pkg: String) = pkg in NowPlaying.MUSIC_APPS || (!NowPlaying.sometimesMusic(pkg) && NowPlaying.audioApp(ctx, pkg))
    fun idleOn(st: com.glasslauncher.tv.data.Settings, pkg: String) = st.musicIdleOn && pkg !in st.musicIdleOffApps
    fun playerFor(ctx: android.content.Context, st: com.glasslauncher.tv.data.Settings, pkg: String) =
        // (Its rows chosen instead, but none to show (hidden from its menu, or empty): its player, not the carousel.)
        // (Its rows chosen, but its own song is on: its player while it is (playing or paused); the rows once it stopped.)
        st.musicOn && (pkg !in st.channelsMusicRowApps || com.glasslauncher.tv.data.Channels.rowsFor(st, pkg).isEmpty() || NowPlaying.track.value?.pkg == pkg) &&
        // (Its idle player switched off (Settings → Channels): only while its own song is on.)
        (idleOn(st, pkg) || NowPlaying.track.value?.pkg == pkg || NowPlaying.hadSong(pkg)) && (isMusicApp(ctx, pkg) ||
            // TizenTube, SmartTube…: their player while their song is on (playing or paused), else their rows (when they
            // publish some), else their player.
            pkg in NowPlaying.YOUTUBE_CLIENTS && (NowPlaying.track.value?.pkg == pkg || NowPlaying.hadSong(pkg) || com.glasslauncher.tv.data.Channels.rowsFor(st, pkg).isEmpty()))
    /** The dock's tile for an app (set by the home screen). */
    @Volatile var tileFor: (String) -> FocusRequester? = { null }
    /** Down from the player: back to the tile it came from (the Music icon, or the music app), else the first app. */
    fun downTo(first: FocusRequester): FocusRequester = when {
        forced.value || appsOn.value -> tileFor(DOCK_PKG)
        dockApp.value != null -> tileFor(dockApp.value!!)
        else -> null
    } ?: first
    /** Its player with nothing playing is on screen (the page under it is the grey one). */
    val idleOn = mutableStateOf(false)
    /**
     * Starts [pkg] playing from where it was, without opening it. Play goes to that app and no other: to its own media
     * session when it has one (asked again until it plays: just woken, Spotify turns Play down for a few seconds);
     * without one, the TV's Play key when the TV says the key is this app's (it may then start in the background), else
     * the key to the app's own receiver. No session after 4.5 s, or one that still doesn't play after 9: the app is
     * opened, and Play is still asked of it for a moment, so it plays there.
     * (It sent the TV's Play key whenever [pkg] was the app that played last here: the TV hands that key to the app
     * whose session it used last, so OK on Spotify's card started SoundCloud, seen in the system's log.)
     */
    // (Its own scope: the idle player or the music apps it was pressed on go away as soon as the app answers, and
    // with them a scope of theirs, which stopped the Play retries.)
    private val startScope = kotlinx.coroutines.MainScope()
    private var startJob: kotlinx.coroutines.Job? = null
    /** The music app played last here, else the first music app installed; null with none. */
    // (One that can take Play where it left off first: a session it still has (Spotify, SoundCloud keep theirs). The
    // last one played here was a YouTube app with no session: Play opened it on its home page, seen on the Streamer.)
    fun lastMusicApp(ctx: android.content.Context): String? {
        val app = ctx.applicationContext as? com.glasslauncher.tv.GlassApp ?: return null
        val installed = installedMusicApps(app).map { it.first }
        val last = app.settings.musicLastPkg.takeIf { it in installed }
        val keyApp = NowPlaying.mediaKeyApp(app)?.takeIf { it in installed }
        // (Best a session with a song still in it: paused, or stopped with its place kept. An empty session ("none", no
        // place, no song: Spotify once stopped) is passed over: asked to play it did nothing, seen on the Streamer. An app
        // with no session listed takes Play through its own receiver: SoundCloud played on it.)
        val order = (listOfNotNull(last, keyApp) + installed).distinct()
        // (One reading of the sessions for all of it, off the main thread: the review.)
        val sessions = com.glasslauncher.tv.data.NowPlaying.sessions(app).associateBy { it.packageName }
        fun state(p: String) = sessions[p]?.let { it.playbackState to it.metadata }
        order.firstOrNull { state(it)?.first?.state == android.media.session.PlaybackState.STATE_PAUSED }?.let { return it }
        order.firstOrNull { (state(it)?.first?.position ?: -1L) > 0L }?.let { return it }
        fun empty(p: String) = state(p)?.let { (ps, md) -> md == null && (ps == null || ps.state == android.media.session.PlaybackState.STATE_NONE) } == true
        // None: the music app played last, else the first one; a YouTube app only when there is nothing else.
        val music = installed.filter { it !in NowPlaying.YOUTUBE_CLIENTS }
        return (last?.takeIf { it in music && !empty(it) } ?: music.firstOrNull { !empty(it) } ?: music.firstOrNull() ?: last ?: installed.firstOrNull())
    }
    fun startIn(ctx: android.content.Context, pkg: String) {
        val app = ctx.applicationContext
        val name = NowPlaying.appLabel(pkg)
        startJob?.cancel()
        startJob = startScope.launch {
            if (NowPlaying.playIn(app, pkg)) com.glasslauncher.tv.data.Glog.i("Music: Play asked of $name's session")
            else {
                val keyApp = NowPlaying.mediaKeyApp(app)
                com.glasslauncher.tv.data.Glog.i("Music: $name has no session, Play key " + if (keyApp == pkg) "through the TV (it is $name's)" else "to its own receiver")
                val am = app.getSystemService(android.content.Context.AUDIO_SERVICE) as android.media.AudioManager
                for (a in listOf(android.view.KeyEvent.ACTION_DOWN, android.view.KeyEvent.ACTION_UP)) runCatching {
                    val ev = android.view.KeyEvent(a, android.view.KeyEvent.KEYCODE_MEDIA_PLAY)
                    if (keyApp == pkg) am.dispatchMediaKeyEvent(ev)
                    else app.sendBroadcast(android.content.Intent(android.content.Intent.ACTION_MEDIA_BUTTON).setPackage(pkg).putExtra(android.content.Intent.EXTRA_KEY_EVENT, ev))
                }
            }
            val t0 = android.os.SystemClock.uptimeMillis()
            var opened = false
            while (true) {
                delay(800)
                val waited = android.os.SystemClock.uptimeMillis() - t0
                if (NowPlaying.playingIn(app, pkg)) { com.glasslauncher.tv.data.Glog.i("Music: $name plays (${waited / 100 / 10f} s)"); return@launch }
                val has = NowPlaying.playIn(app, pkg)
                if (!opened && waited > (if (has) 9_000 else 4_500)) {
                    opened = true
                    com.glasslauncher.tv.data.Glog.i("Music: $name " + (if (has) "doesn't play" else "has no session") + " after ${waited / 1000} s: opened")
                    openMusicApp(app, pkg)
                }
                if (waited > 15_000) { com.glasslauncher.tv.data.Glog.i("Music: $name never played"); return@launch }
            }
        }
    }
    /** Whether the music page takes the home screen now. */
    fun stageOn(st: com.glasslauncher.tv.data.Settings, song: NowPlaying.Track?): Boolean {
        if (song == null) return false
        // (The Music icon selected while a song is on: its player, on the song's page; the music apps once it stopped.)
        if (forced.value || dockApp.value != null || appsOn.value) return true
        // Only a song that played while Glassio runs: a music app left paused from before (Spotify keeps its paused
        // session) put the music page up the moment Glassio started, after an update or a restart.
        val key = song.pkg + "|" + song.title + "|" + song.artist
        if (song.playing) playedHere.add(key)
        return st.musicOn && st.musicMode && stageAllowed(st) && key in playedHere
    }
    /** Songs that played since Glassio started (paused afterwards they keep the music page, as before). */
    private val playedHere = java.util.Collections.newSetFromMap(java.util.concurrent.ConcurrentHashMap<String, Boolean>())
    /** The dock's Music icon: the music page if something plays, else the menu's music page (the apps). */
    fun openFromDock(app: com.glasslauncher.tv.GlassApp) {
        if (NowPlaying.track.value != null) { forced.value = true; focusRev.intValue++ }
        else { openInMenu.value = true; app.requestSettings.intValue = 100; app.requestSettingsRev.intValue++ }
    }

    /** The island opened up (▲ on the screensaver) with its buttons; [islandSel] is the button selected. */
    val islandOpen = mutableStateOf(false)
    /** How tall the open island is (dp at size 1): what stands under it keeps clear of it (the large clock). */
    val islandTall = mutableStateOf(144f)
    val islandSel = androidx.compose.runtime.mutableIntStateOf(2)
    /** The paused song the island went away from (it isn't shown again until something plays). */
    @Volatile var awayKey: String? = null
    /** The island shows (where there is one): open, or a song that hasn't gone from it. */
    fun islandUp() = islandOpen.value || NowPlaying.track.value?.let { it.playing || awayKey != it.key } == true
    /** Shuffle as the playing app last reported it (the island's shuffle button). */
    val shuffled = NowPlaying.shuffled

    /**
     * A key while the island is open (the screensaver passes them here): ◀ ▶ choose a button, OK presses it,
     * ▼ or Back close it. True when used.
     */
    /** The open island's buttons: shuffle, previous, play, next, stop, lyrics (not in the play build), the app. */
    val islandButtons get() = if (com.glasslauncher.tv.data.Store.PLAY) 6 else 7
    fun islandKey(ctx: android.content.Context, code: Int): Boolean {
        // (Without the lyrics button the app's button takes its place.)
        val lyrics = if (islandButtons == 7) 5 else -1
        when (code) {
            android.view.KeyEvent.KEYCODE_DPAD_LEFT -> islandSel.intValue = (islandSel.intValue - 1).coerceAtLeast(0)
            android.view.KeyEvent.KEYCODE_DPAD_RIGHT -> islandSel.intValue = (islandSel.intValue + 1).coerceAtMost(islandButtons - 1)
            android.view.KeyEvent.KEYCODE_DPAD_CENTER, android.view.KeyEvent.KEYCODE_ENTER -> when (islandSel.intValue) {
                0 -> NowPlaying.cycle(ctx, (ctx.applicationContext as? GlassApp)?.settings?.shuffleRepeat != false)
                1 -> NowPlaying.previous()
                // (Nothing playing: Play starts the music app played last here, where it left off (his ask: it did nothing).)
                2 -> if (NowPlaying.track.value == null) com.glasslauncher.tv.data.Bg.io("glass-music-last") { lastMusicApp(ctx)?.let { startIn(ctx, it) } } else NowPlaying.playPause()
                3 -> NowPlaying.next()
                4 -> { islandOpen.value = false; NowPlaying.stop() }
                // Lyrics on / off: the words beside the player, and over the video screensaver.
                lyrics -> (ctx.applicationContext as? GlassApp)?.settings?.let { it.lyricsOn = !it.lyricsOn }
                // The list: the playing app itself (its queue and playlists).
                else -> NowPlaying.track.value?.pkg?.let { islandOpen.value = false; openMusicApp(ctx, it) }
                    ?: com.glasslauncher.tv.data.Bg.io("glass-music-last") { lastMusicApp(ctx)?.let { p ->
                        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) { islandOpen.value = false; openMusicApp(ctx, p) } } }
            }
            android.view.KeyEvent.KEYCODE_DPAD_DOWN, android.view.KeyEvent.KEYCODE_BACK -> islandOpen.value = false
            android.view.KeyEvent.KEYCODE_DPAD_UP -> {}
            else -> return false
        }
        return true
    }

    /**
     * The music mode's background as a small picture (the artwork blurred and darkened, as the stage draws it), so
     * the glass of the dock and menus shows the music page instead of the carousel picture under it.
     */
    fun stagePicture(art: android.graphics.Bitmap, blurred: androidx.compose.ui.graphics.ImageBitmap? = null): androidx.compose.ui.graphics.ImageBitmap? = runCatching {
        val w = 480; val h = 270
        val out = android.graphics.Bitmap.createBitmap(w, h, android.graphics.Bitmap.Config.ARGB_8888)
        val c = android.graphics.Canvas(out)
        c.drawColor(android.graphics.Color.BLACK)
        val blur = (blurred ?: blurredBackdrop(art, 70)).asAndroidBitmap()
        val sc = maxOf(w.toFloat() / blur.width, h.toFloat() / blur.height)
        val dw = blur.width * sc; val dh = blur.height * sc
        c.drawBitmap(blur, null, android.graphics.RectF((w - dw) / 2, (h - dh) / 2, (w + dw) / 2, (h + dh) / 2),
            android.graphics.Paint(android.graphics.Paint.FILTER_BITMAP_FLAG).apply { alpha = (0.85f * 255).toInt() })
        c.drawColor(android.graphics.Color.argb((0.35f * 255).toInt(), 0, 0, 0))
        out.asImageBitmap()
    }.getOrNull()

    /** The artwork's main colour (for the island's bars), or white. */
    fun tint(b: android.graphics.Bitmap?): Color {
        if (b == null) return Color.White
        return runCatching {
            val s = android.graphics.Bitmap.createScaledBitmap(b, 16, 16, true)
            var best = 0; var bestSat = -1f
            val hsv = FloatArray(3)
            for (y in 0 until 16) for (x in 0 until 16) {
                val p = s.getPixel(x, y)
                android.graphics.Color.colorToHSV(p, hsv)
                val score = hsv[1] * hsv[2]
                if (score > bestSat) { bestSat = score; best = p }
            }
            android.graphics.Color.colorToHSV(best, hsv)
            hsv[2] = hsv[2].coerceAtLeast(0.75f); hsv[1] = hsv[1].coerceAtMost(0.85f)
            Color(android.graphics.Color.HSVToColor(hsv))
        }.getOrDefault(Color.White)
    }

    /** A Music icon for the dock (a note, see-through like the apps' glyph icons). */
    fun dockIcon(): android.graphics.Bitmap {
        val w = 640; val h = 360
        // (Drawn at half size: a tile is ~230 px wide, and a 640 px picture shrunk to a third had stepped edges.)
        val b = android.graphics.Bitmap.createBitmap(w / 2, h / 2, android.graphics.Bitmap.Config.ARGB_8888)
        val c = android.graphics.Canvas(b).apply { scale(0.5f, 0.5f) }
        val p = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFFFFFFF.toInt() }
        c.drawOval(w * 0.33f, h * 0.56f, w * 0.45f, h * 0.76f, p)
        c.drawOval(w * 0.55f, h * 0.48f, w * 0.67f, h * 0.68f, p)
        p.strokeWidth = 14f; p.style = android.graphics.Paint.Style.STROKE; p.strokeCap = android.graphics.Paint.Cap.ROUND
        c.drawLine(w * 0.445f, h * 0.66f, w * 0.445f, h * 0.24f, p)
        c.drawLine(w * 0.665f, h * 0.58f, w * 0.665f, h * 0.16f, p)
        p.strokeWidth = 26f; c.drawLine(w * 0.445f, h * 0.27f, w * 0.665f, h * 0.19f, p)
        return b
    }
}

/** Song progress, moving on by itself. */
@Composable
private fun progressOf(t: NowPlaying.Track): Float {
    val glassApp = androidx.compose.ui.platform.LocalContext.current.applicationContext as GlassApp
    val v by produceState(0f, t) {
        // (Once a second on a weak TV: each step draws the island again.)
        val step = if (glassApp.settings.lean) 1000L else 500L
        while (true) { value = if (t.duration > 0) (t.positionNow().toFloat() / t.duration).coerceIn(0f, 1f) else 0f; delay(step) }
    }
    return v
}

/** A few bars rising and falling while the music plays (in the artwork's colour or white). */
@Composable
fun MusicBars(playing: Boolean, color: Color, modifier: Modifier) {
    val glassApp = androidx.compose.ui.platform.LocalContext.current.applicationContext as GlassApp
    // About 12 steps a second, and none while paused: at the screen's 60 a second these few bars made the whole
    // home screen draw again all the time (the TV's GPU was always busy, the Library scrolled slower).
    val t by produceState(0f, playing) {
        if (!playing) return@produceState
        // (About 6 a second on a weak TV, memory tier 0.)
        val step = if (glassApp.settings.lean) 160L else 80L
        while (true) { value = (android.os.SystemClock.uptimeMillis() % 1400L) / 1400f * 6.2832f; delay(step) }
    }
    val on by animateFloatAsState(if (playing) 1f else 0.15f, tween(300), label = "on")
    Canvas(modifier) {
        val n = 4
        val gap = size.width / (n * 2f - 1f)
        for (i in 0 until n) {
            val ph = t + i * 1.7f
            val hgt = size.height * (0.25f + on * 0.75f * (0.5f + 0.5f * kotlin.math.sin(ph * (1f + i * 0.35f))))
            drawRoundRect(color, Offset(i * gap * 2f, (size.height - hgt) / 2f), Size(gap, hgt), CornerRadius(gap / 2f))
        }
    }
}

/** The island's opening and closing: how long its shape takes, and its curve (quick at first, easing onto its size, never past it). */
private const val ISLAND_GROW_MS = 240
private val IslandEase = androidx.compose.animation.core.CubicBezierEasing(0.2f, 0f, 0f, 1f)

/**
 * The island at the top of the screensaver while music plays (like the iPhone's): artwork, song, progress and the
 * bars. Black or glass, floating a little below the top or joined to it (like a MacBook's notch).
 */
@Composable
fun MusicIsland(app: GlassApp, s: Float, standIn: Boolean = false) {
    val st = app.settings
    val real by NowPlaying.track.collectAsState()
    // Opened with no song (▲ on the screensaver, his ask): a stand-in, so the open island shows the time, the date and
    // the weather with "Nothing playing"; closed, it goes.
    // (Only on the screensaver ([standIn]): elsewhere an island open with no song closes, as before (the review: left
    // open by the screensaver it stood on the home screen with nothing to close it).)
    val t = real ?: if (standIn && MusicUi.islandOpen.value) MusicUi.NOTHING else null
    if (t == null) { androidx.compose.runtime.SideEffect { if (MusicUi.islandOpen.value && !standIn) MusicUi.islandOpen.value = false }; return }
    val tr = t
    val k = s * st.islandScale
    // Its look, as the dock's panel is drawn: with the theme (Black AMOLED black, Black on white white, Frosted
    // frosted, Clear clear, Still Glass still glass), or chosen.
    val look = when (st.islandStyle) { "none" -> "none"; "black" -> "amoled"; "glass" -> "water_still"; else -> themeLook(st) }
    // (*Same colours everywhere*: the floating icons' plate instead of the glass, unless the island has no background.)
    val skin = TileSkin.forPanels()?.takeIf { look != "none" }?.let { TileSkin.panel(it, TileSkin.light(it)) }
    val ink = if (skin != null) TileSkin.ink(skin) else if (look == "bow") Color(0xFF111114) else Color.White
    val inkOn = if (ink == Color.White) Color.Black else Color.White
    // No background at all: the song and buttons float over the picture (with a soft shadow to stay readable).
    val bare = look == "none"
    val attached = st.islandAttached
    val open = MusicUi.islandOpen.value
    val ctx = androidx.compose.ui.platform.LocalContext.current
    LaunchedEffect(open) { if (open) { MusicUi.islandSel.intValue = 2 } }
    // Paused for a while (*A paused song goes*, 20 s by default): the island goes away (back as soon as it plays, or
    // when opened). The song that went is remembered (MusicUi.awayKey): the island made again (back to the home screen,
    // another page) showed the paused song for its whole wait again each time (#49: "still shows with no song playing").
    var away by remember(tr.key) { mutableStateOf(!tr.playing && MusicUi.awayKey == tr.key) }
    LaunchedEffect(tr.playing, open, tr.key) {
        if (tr.playing || open) { away = false; if (MusicUi.awayKey == tr.key) MusicUi.awayKey = null }
        else if (!away) {
            val sec = st.islandPausedSec
            if (sec < 0) return@LaunchedEffect
            kotlinx.coroutines.delay(sec * 1000L); away = true; MusicUi.awayKey = tr.key
        }
    }
    val shown by animateFloatAsState(if (away) 0f else 1f, tween(600), label = "islandShown")
    // (It fades out but stays composed: leaving the composition from here while its animations were still
    // being drawn crashed the home screen once — "a state created after the snapshot was taken".)
    val color = remember(tr.art) { if (st.islandBars == "white") ink else MusicUi.tint(tr.art) }
    val enter = remember { Animatable(0f) }
    LaunchedEffect(Unit) { enter.animateTo(1f, tween(240, easing = IslandEase)) }
    val img = remember(tr.art) { tr.art?.asImageBitmap() }
    // One shape that grows from its middle in one even movement, its corners rounding out a little: what is in it
    // fades away first, and the new content fades in once the shape is nearly there. No spring (his ask, from a
    // recording of another launcher's island read frame by frame: empty within ~70 ms, grown within ~200, never past
    // its size, the content in over the next ~130). It was springy: the shape went past its size and came back, which
    // read as a shake.
    val morph = tween<androidx.compose.ui.unit.IntSize>(ISLAND_GROW_MS, easing = IslandEase)
    val grow by animateFloatAsState(if (open) 1f else 0f, tween(ISLAND_GROW_MS, easing = IslandEase), label = "island")
    val r = (22 * k + 6 * k * grow).dp
    val shape = if (attached) RoundedCornerShape(bottomStart = r, bottomEnd = r) else RoundedCornerShape(r)
    Box(Modifier.fillMaxWidth().padding(top = if (attached) 0.dp else (14 * s + st.islandOffset * s).dp), contentAlignment = Alignment.TopCenter) {
      // The panel is its own layer under the content and takes its size every frame (as the background of the
      // morphing content itself it vanished while the island opened and closed).
      Box(Modifier.graphicsLayer { scaleX = 0.6f + 0.4f * enter.value; scaleY = scaleX; alpha = enter.value * shown; translationY = (attached).let { if (it) (st.islandOffset * s) * density else 0f } }) {
        // Kept in its own cached texture while it isn't changing size: re-bent on every frame, its glass cost the graphics
        // chip a lot while only the name scrolled inside it.
        val settled = grow < 0.002f || grow > 0.998f
        // Joined to the top: the panel reaches above the screen by its own corner's size, so its top corners (and the
        // rim along its top) are off the screen and the island meets the edge flat, like a notch.
        val up = if (attached) Modifier.layout { m, c ->
            val extra = r.roundToPx()
            val p = m.measure(androidx.compose.ui.unit.Constraints.fixed(c.maxWidth, c.maxHeight + extra))
            layout(c.maxWidth, c.maxHeight) { p.place(0, -extra) }
        } else Modifier
        if (skin != null) Box(Modifier.matchParentSize().then(up).clip(RoundedCornerShape(r)).background(skin))
        // (A narrow bending rim: the corners' size reached across the open island and stretched the video into lines.)
        else if (!bare) GlassPanel(Modifier.matchParentSize().then(up), radius = r, style = look, refract = look.startsWith("water") || look == "liquid", cache = settled, rim = (10 * k).dp) {}
        androidx.compose.animation.AnimatedContent(
            targetState = open,
            transitionSpec = {
                (androidx.compose.animation.fadeIn(tween(140, delayMillis = ISLAND_GROW_MS - 60)) togetherWith androidx.compose.animation.fadeOut(tween(80)))
                    .using(androidx.compose.animation.SizeTransform(clip = true) { _, _ -> morph })
            },
            contentAlignment = Alignment.TopCenter,
            label = "islandMorph",
            modifier = Modifier.clip(shape),
        ) { isOpen ->
          androidx.compose.runtime.CompositionLocalProvider(androidx.compose.material3.LocalTextStyle provides androidx.compose.ui.text.TextStyle(
              // (See-through glass over a video: the same soft shadow, so the writing reads over a bright video.)
              // A short shadow just under the letters (it was a wide blur behind the whole line, which made the
              // writing look soft: his ask).
              // (Always now, on any glass and any background (his ask): on clear glass over a bright picture the
              // writing was as thin as without glass. Dark writing, the island in Black on white, has none.)
              shadow = inkShadow(ink))) {
            if (!isOpen) Row(Modifier.padding(start = (8 * k).dp, end = (14 * k).dp, top = ((if (attached) 10 else 7) * k).dp, bottom = (7 * k).dp).widthIn(max = (360 * k).dp),
                verticalAlignment = Alignment.CenterVertically) {
                if (st.islandArt) {
                    Box(Modifier.size((30 * k).dp).clip(RoundedCornerShape((7 * k).dp)).background(Color.White.copy(alpha = 0.1f))) {
                        if (img != null) Image(img, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                    }
                    Spacer(Modifier.width((9 * k).dp))
                }
                Column(Modifier.weight(1f, fill = false)) {
                    if (st.islandTitle) {
                        // A long name: shortened with "…", or scrolling by (Settings → Music → Island → Scroll long names).
                        // Scrolls a few times when the song starts (or comes back), then rests at its start. Only while
                        // it plays and the island shows: scrolling for ever (also paused, also faded away) kept the
                        // whole home screen redrawing 60 times a second, about half of one processor core.
                        if (st.islandMarquee && tr.playing && !away) androidx.compose.runtime.key(tr.title) {
                            // (Kept to the island's own small width, about its progress line: the whole name laid out
                            // in one line made the island as wide as it could get.)
                            IslandName(tr.title, ink, k, (160 * k).dp)
                        }
                        else Plain(tr.title, color = ink, fontSize = (11 * k).sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis,
                            modifier = if (st.islandMarquee) Modifier.widthIn(max = (160 * k).dp) else Modifier)
                        if (tr.artist.isNotBlank()) Plain(tr.artist, color = ink.copy(alpha = 0.88f), fontSize = (9.5f * k).sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis,
                            modifier = if (st.islandMarquee) Modifier.widthIn(max = (160 * k).dp) else Modifier)
                    }
                    if (st.islandProgress) {
                        val p = progressOf(tr)
                        Spacer(Modifier.height((5 * k).dp))
                        Box(Modifier.width((150 * k).dp).height((2.5f * k).dp).clip(RoundedCornerShape(50)).background(ink.copy(alpha = 0.22f))) {
                            Box(Modifier.fillMaxWidth(p).height((2.5f * k).dp).background(ink))
                        }
                    }
                }
                Spacer(Modifier.width((12 * k).dp))
                MusicBars(tr.playing, color, Modifier.size((20 * k).dp, (16 * k).dp))
            } else Column(Modifier.padding(start = (18 * k).dp, end = (18 * k).dp, top = ((if (attached) 18 else 15) * k).dp, bottom = (16 * k).dp)) {
                // Open: the artwork, the song, its progress and the buttons (shuffle, ◀◀, play / pause, ▶▶, stop, the app's list).
                // The time, the date and the weather (*Time, date and weather when open*, on): beside the bars when the
                // song's name leaves them room; a long name gets the whole line, scrolling by like the small island's
                // (*Scroll long names when open*, on), and they go above it.
                val time by androidx.compose.runtime.produceState(clockText(st.clock24h), st.clock24h) { while (true) { value = clockText(st.clock24h); kotlinx.coroutines.delay(5_000) } }
                val wx by app.weather.now.collectAsState()
                val info = st.islandOpenInfo
                val day = remember(time) { com.glasslauncher.tv.data.I18n.date("EEE d MMM") }
                val sky = wx?.let { w -> w.temp(st.weatherF) + (if (w.condition.isNotBlank()) " " + w.condition else "") }
                val under = listOfNotNull(day, sky).joinToString("  ·  ")
                val measure = androidx.compose.ui.text.rememberTextMeasurer()
                val density = androidx.compose.ui.platform.LocalDensity.current
                val nameStyle = androidx.compose.ui.text.TextStyle(fontSize = (13 * k).sp, fontWeight = FontWeight.SemiBold)
                val roomPx = with(density) { (262 * k).dp.toPx() }
                val nameW = remember(tr.title, k) { measure.measure(tr.title, nameStyle, maxLines = 1, softWrap = false).size.width }
                val infoW = remember(time, under, k) { maxOf(
                    measure.measure(time, androidx.compose.ui.text.TextStyle(fontSize = (15 * k).sp, fontWeight = FontWeight.Bold), maxLines = 1, softWrap = false).size.width,
                    measure.measure(under, androidx.compose.ui.text.TextStyle(fontSize = (11 * k).sp, fontWeight = FontWeight.Medium), maxLines = 1, softWrap = false).size.width) }
                val beside = info && nameW + infoW + with(density) { (12 * k).dp.toPx() } <= roomPx
                androidx.compose.runtime.SideEffect { val h = if (info && !beside) 168f else 144f; if (MusicUi.islandTall.value != h) MusicUi.islandTall.value = h }
                if (info && !beside) {
                    Plain(time + "  ·  " + under, color = ink.copy(alpha = 0.92f), fontSize = (12 * k).sp, fontWeight = FontWeight.SemiBold, maxLines = 1, textAlign = androidx.compose.ui.text.style.TextAlign.End,
                        modifier = Modifier.width((358 * k).dp))
                    Spacer(Modifier.height((7 * k).dp))
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size((52 * k).dp).clip(RoundedCornerShape((10 * k).dp)).background(Color.White.copy(alpha = 0.1f))) {
                        if (img != null) Image(img, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                    }
                    Spacer(Modifier.width((12 * k).dp))
                    Row(Modifier.width((262 * k).dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            // (Scrolling only while it plays, as in the small island: it redraws the screen while it moves.)
                            if (st.islandOpenMarquee && tr.playing && nameW > roomPx) androidx.compose.runtime.key(tr.title) { IslandName(tr.title, ink, k, (262 * k).dp, 13f, FontWeight.SemiBold) }
                            else Plain(tr.title, color = ink, fontSize = (13 * k).sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            if (tr.artist.isNotBlank()) Plain(tr.artist, color = ink.copy(alpha = 0.88f), fontSize = (11 * k).sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        if (beside) Column(Modifier.padding(start = (12 * k).dp), horizontalAlignment = Alignment.End) {
                            Text(clockAnnotated(time, 0.62f), color = ink, fontSize = (15 * k).sp, fontWeight = FontWeight.Bold, maxLines = 1)
                            Plain(under, color = ink.copy(alpha = 0.9f), fontSize = (11 * k).sp, fontWeight = FontWeight.Medium, maxLines = 1)
                        }
                    }
                    Spacer(Modifier.width((10 * k).dp))
                    MusicBars(tr.playing, color, Modifier.size((22 * k).dp, (18 * k).dp))
                }
                Spacer(Modifier.height((10 * k).dp))
                val p = progressOf(tr)
                Box(Modifier.width((358 * k).dp).height((3 * k).dp).clip(RoundedCornerShape(50)).background(ink.copy(alpha = 0.22f))) {
                    Box(Modifier.fillMaxWidth(p).height((3 * k).dp).background(ink))
                }
                Spacer(Modifier.height((10 * k).dp))
                val sel = MusicUi.islandSel.intValue
                Row(Modifier.width((358 * k).dp), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
                    val buttons = MusicUi.islandButtons
                    val lyricsOn = st.lyricsOn
                    for (b in 0 until buttons) {
                        val on = sel == b
                        val size = (if (b == 2) 36 else 30) * k
                        val sc by animateFloatAsState(if (on) 1.12f else 1f, androidx.compose.animation.core.spring(0.7f, 700f), label = "ib$b")
                        Box(Modifier.graphicsLayer { scaleX = sc; scaleY = sc }.size(size.dp).clip(CircleShape)
                            .background(if (on) ink else ink.copy(alpha = 0.14f)), contentAlignment = Alignment.Center) {
                            val fg = if (on) inkOn else ink
                            val shuffleOn = modeLit(st.shuffleRepeat)
                            val again = modeRepeats(st.shuffleRepeat)
                            Canvas(Modifier.size((size * 0.42f).dp)) {
                                when (b) {
                                    0 -> modeGlyph(if (shuffleOn) fg else fg.copy(alpha = 0.4f), again)
                                    1 -> skipGlyph(fg, false)
                                    2 -> playGlyph(fg, tr.playing)
                                    3 -> skipGlyph(fg, true)
                                    4 -> stopGlyph(fg)
                                    5 -> if (buttons == 7) lyricsGlyph(if (lyricsOn) fg else fg.copy(alpha = 0.4f)) else listGlyph(fg)
                                    else -> listGlyph(fg)
                                }
                            }
                            if ((b == 0 && shuffleOn) || (b == 5 && buttons == 7 && lyricsOn)) Box(Modifier.align(Alignment.BottomCenter).padding(bottom = (size * 0.1f).dp).size((size * 0.09f).dp).clip(CircleShape).background(fg))
                        }
                    }
                }
            }
          }
        }
      }
    }
}

/** A round player button: in the theme's look, white or black, the other way round when selected (like Play). */
@Composable
private fun MusicButton(size: Dp, look: String, light: Boolean, modifier: Modifier = Modifier, active: Boolean = false, onOff: Boolean = false, onClick: () -> Unit, glyph: DrawScope.(Color) -> Unit) {
    val back = androidx.activity.compose.LocalOnBackPressedDispatcherOwner.current
    var f by remember { mutableStateOf(false) }
    val sc by animateFloatAsState(if (f) 1.12f else 1f, androidx.compose.animation.core.spring(0.7f, 700f), label = "mb")
    val skin = TileSkin.plate.value
    // (Selected: white with a dark mark whatever the colour, his ask: in a colour, a deeper shade of it couldn't be seen
    // on the glass (Still Glass with red).)
    val (bg, fg) = if (skin != null) (if (f) Color.White.copy(alpha = 0.95f) to Color(0xFF111114) else skin to TileSkin.ink(skin)) else when (look) {
        "white" -> if (f) Color.Black to Color.White else Color.White.copy(alpha = 0.92f) to Color.Black
        "black" -> if (f) Color.White to Color.Black else Color.Black.copy(alpha = 0.7f) to Color.White
        else -> if (f) (if (light) Color(0xFF111114) else Color.White.copy(alpha = 0.95f)) to (if (light) Color.White else Color.Black)
                else (if (light) Color.Black.copy(alpha = 0.08f) else Color.White.copy(alpha = 0.14f)) to (if (light) Color(0xFF111114) else Color.White)
    }
    Box(
        modifier.graphicsLayer { scaleX = sc; scaleY = sc }.size(size).clip(CircleShape).background(bg)

            .onFocusChanged { f = it.isFocused }
            // Back: always to the home screen's own Back (unhandled here, the first press only moved the selection
            // off the button and nothing happened).
            .tvPress(onKey = { ev -> if (ev.key == Key.Back) { if (ev.type == KeyEventType.KeyUp) back?.onBackPressedDispatcher?.onBackPressed(); true } else false }, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.size(size * 0.42f)) { glyph(if (active || !onOff) fg else fg.copy(alpha = 0.4f)) }
        // On (shuffle): a dot under the mark, so it shows clearly in every button look.
        if (active) Box(Modifier.align(Alignment.BottomCenter).padding(bottom = size * 0.1f).size(size * 0.09f).clip(CircleShape).background(fg))
    }
}

private fun DrawScope.playGlyph(c: Color, playing: Boolean) {
    val w = size.width
    if (playing) { drawRoundRect(c, Offset(w * 0.18f, 0f), Size(w * 0.22f, w), CornerRadius(w * 0.06f)); drawRoundRect(c, Offset(w * 0.60f, 0f), Size(w * 0.22f, w), CornerRadius(w * 0.06f)) }
    else drawPath(Path().apply { moveTo(w * 0.2f, 0f); lineTo(w, w / 2f); lineTo(w * 0.2f, w); close() }, c)
}
private fun DrawScope.skipGlyph(c: Color, forward: Boolean) {
    val w = size.width
    val p = Path().apply {
        if (forward) { moveTo(0f, w * 0.1f); lineTo(w * 0.5f, w * 0.5f); lineTo(0f, w * 0.9f); close(); moveTo(w * 0.42f, w * 0.1f); lineTo(w * 0.92f, w * 0.5f); lineTo(w * 0.42f, w * 0.9f); close() }
        else { moveTo(w, w * 0.1f); lineTo(w * 0.5f, w * 0.5f); lineTo(w, w * 0.9f); close(); moveTo(w * 0.58f, w * 0.1f); lineTo(w * 0.08f, w * 0.5f); lineTo(w * 0.58f, w * 0.9f); close() }
    }
    drawPath(p, c)
}
private fun DrawScope.stopGlyph(c: Color) { val w = size.width; drawRoundRect(c, Offset(w * 0.1f, w * 0.1f), Size(w * 0.8f, w * 0.8f), CornerRadius(w * 0.12f)) }
private fun DrawScope.shuffleGlyph(c: Color) {
    val w = size.width
    val st = androidx.compose.ui.graphics.drawscope.Stroke(w * 0.11f, cap = StrokeCap.Round)
    drawPath(Path().apply { moveTo(0f, w * 0.25f); cubicTo(w * 0.45f, w * 0.25f, w * 0.45f, w * 0.75f, w * 0.85f, w * 0.75f) }, c, style = st)
    drawPath(Path().apply { moveTo(0f, w * 0.75f); cubicTo(w * 0.45f, w * 0.75f, w * 0.45f, w * 0.25f, w * 0.85f, w * 0.25f) }, c, style = st)
    drawPath(Path().apply { moveTo(w * 0.72f, w * 0.12f); lineTo(w * 0.95f, w * 0.25f); lineTo(w * 0.72f, w * 0.38f) }, c, style = st)
    drawPath(Path().apply { moveTo(w * 0.72f, w * 0.62f); lineTo(w * 0.95f, w * 0.75f); lineTo(w * 0.72f, w * 0.88f) }, c, style = st)
}
/** "This song again": a loop of two arrows with a 1 in it. */
private fun DrawScope.repeatOneGlyph(c: Color) {
    val w = size.width
    val st = androidx.compose.ui.graphics.drawscope.Stroke(w * 0.1f, cap = StrokeCap.Round, join = androidx.compose.ui.graphics.StrokeJoin.Round)
    drawPath(Path().apply { moveTo(w * 0.05f, w * 0.5f); lineTo(w * 0.05f, w * 0.44f); quadraticTo(w * 0.05f, w * 0.22f, w * 0.27f, w * 0.22f); lineTo(w * 0.86f, w * 0.22f) }, c, style = st)
    drawPath(Path().apply { moveTo(w * 0.7f, w * 0.06f); lineTo(w * 0.88f, w * 0.22f); lineTo(w * 0.7f, w * 0.38f) }, c, style = st)
    drawPath(Path().apply { moveTo(w * 0.95f, w * 0.5f); lineTo(w * 0.95f, w * 0.56f); quadraticTo(w * 0.95f, w * 0.78f, w * 0.73f, w * 0.78f); lineTo(w * 0.14f, w * 0.78f) }, c, style = st)
    drawPath(Path().apply { moveTo(w * 0.3f, w * 0.62f); lineTo(w * 0.12f, w * 0.78f); lineTo(w * 0.3f, w * 0.94f) }, c, style = st)
    drawPath(Path().apply { moveTo(w * 0.44f, w * 0.44f); lineTo(w * 0.52f, w * 0.38f); lineTo(w * 0.52f, w * 0.62f) }, c, style = androidx.compose.ui.graphics.drawscope.Stroke(w * 0.085f, cap = StrokeCap.Round, join = androidx.compose.ui.graphics.StrokeJoin.Round))
}
// The shuffle button in its three places (the player, the open island, the menu's player): lit while shuffle or
// "this song again" is on, and which of the two marks it shows (the loop also while off, for an app that takes
// no shuffle but whose song can be played again).
// (With *Shuffle button repeats a song* off it is the shuffle button only, whatever the app's repeat is.)
private fun modeLit(withRepeat: Boolean) = NowPlaying.shuffled.value || (withRepeat && NowPlaying.repeating.value)
private fun modeRepeats(withRepeat: Boolean) = withRepeat && (NowPlaying.repeating.value || (!NowPlaying.shuffled.value && !NowPlaying.canShuffle.value && NowPlaying.canRepeat.value))
private fun DrawScope.modeGlyph(c: Color, again: Boolean) = if (again) repeatOneGlyph(c) else shuffleGlyph(c)
/** Lyrics: a speech bubble with two lines of words in it. */
private fun DrawScope.lyricsGlyph(c: Color) {
    val w = size.width; val t = w * 0.09f
    drawRoundRect(c, Offset(w * 0.06f, w * 0.12f), Size(w * 0.88f, w * 0.62f), CornerRadius(w * 0.2f), style = androidx.compose.ui.graphics.drawscope.Stroke(t))
    drawLine(c, Offset(w * 0.28f, w * 0.74f), Offset(w * 0.2f, w * 0.94f), t, androidx.compose.ui.graphics.StrokeCap.Round)
    drawLine(c, Offset(w * 0.2f, w * 0.94f), Offset(w * 0.46f, w * 0.74f), t, androidx.compose.ui.graphics.StrokeCap.Round)
    drawLine(c, Offset(w * 0.27f, w * 0.34f), Offset(w * 0.73f, w * 0.34f), t, androidx.compose.ui.graphics.StrokeCap.Round)
    drawLine(c, Offset(w * 0.27f, w * 0.53f), Offset(w * 0.58f, w * 0.53f), t, androidx.compose.ui.graphics.StrokeCap.Round)
}
private fun DrawScope.listGlyph(c: Color) {
    val w = size.width
    for (i in 0..2) drawLine(c, Offset(w * 0.08f, w * (0.2f + i * 0.3f)), Offset(w * 0.92f, w * (0.2f + i * 0.3f)), w * 0.11f, StrokeCap.Round)
}

/** The music apps on the TV (the ones Glassio knows), as package → name. */
private var musicAppsCache: Pair<Long, List<Pair<String, String>>>? = null
fun installedMusicApps(ctx: android.content.Context): List<Pair<String, String>> {
    musicAppsCache?.let { (at, l) -> if (android.os.SystemClock.uptimeMillis() - at < 30_000) return l }
    return findMusicApps(ctx).also { musicAppsCache = android.os.SystemClock.uptimeMillis() to it }
}
private fun findMusicApps(ctx: android.content.Context): List<Pair<String, String>> {
    val pm = ctx.packageManager
    val known = (NowPlaying.MUSIC_APPS.entries.map { it.key to it.value } + listOf("com.google.android.youtube.tv" to "YouTube", "com.google.android.youtube.googletv" to "YouTube") +
        NowPlaying.YOUTUBE_CLIENTS.entries.map { it.key to it.value })
        .filter { (pkg, _) -> runCatching { pm.getPackageInfo(pkg, 0) }.isSuccess }
    // Any other app that calls itself an audio app (and can be opened from the TV's home).
    val others = runCatching {
        pm.queryIntentActivities(android.content.Intent(android.content.Intent.ACTION_MAIN).addCategory(android.content.Intent.CATEGORY_LEANBACK_LAUNCHER), 0)
            .map { it.activityInfo.applicationInfo }
            .filter { it.category == android.content.pm.ApplicationInfo.CATEGORY_AUDIO && it.packageName != ctx.packageName }
            .map { it.packageName to pm.getApplicationLabel(it).toString() }
    }.getOrDefault(emptyList())
    // (One YouTube of its two packages; two other apps of one name both stay: the official Apple Music and the unofficial
    // TV client are both "Apple Music", and one was dropped.)
    return (known + others).distinctBy { it.first }.distinctBy { if (it.second == "YouTube") it.second else it.first }
}

/** Opens a music app (the chosen platform), to pick something to play. */
fun openMusicApp(ctx: android.content.Context, pkg: String) {
    val pm = ctx.packageManager
    (pm.getLeanbackLaunchIntentForPackage(pkg) ?: pm.getLaunchIntentForPackage(pkg))?.let { runCatching { ctx.startActivity(com.glasslauncher.tv.data.Channels.account(com.glasslauncher.tv.data.Settings(ctx), pkg, it.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK))) } }
}

/**
 * Music as the background (like YouTube Music on TV): the artwork large on its own blurred colours, the song,
 * its progress and the buttons under it (◀◀  ▶ / ❚❚  ▶▶  ■, shuffle and the music apps). Stop ends the music and
 * your own background comes back.
 */
@Composable
fun MusicStage(app: GlassApp, s: Float, heroFocus: FocusRequester, firstTile: FocusRequester, onApps: () -> Unit) {
    val st = app.settings
    val held = MusicUi.songFor(MusicUi.heldTrack())
    if (held == null) { (MusicUi.dockApp.value ?: MusicUi.idleKept)?.let { MusicIdle(app, s, it, heroFocus, firstTile, onApps) }; return }
    val tr = held
    // (The player with a song is on screen: over a video the glass takes its artwork from now, with the page.)
    androidx.compose.runtime.DisposableEffect(Unit) { MusicUi.songPageUp.value = true; onDispose { MusicUi.songPageUp.value = false } }
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val k = s * st.musicStageScale
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    // A new song fades in over the last one (its background, artwork and names), like Apple Music on TV. The
    // background is the one the glass shows (MusicUi.stageTo): the new picture fades in over the old one, still
    // fully drawn, so nothing dips to black in between.
    val cur = MusicUi.stageCur.value
    val prev = MusicUi.stagePrev.value
    // The artwork by its look, not by the picture object (the app sends a new one with every update).
    val artKey = remember(tr.art) { MusicUi.artKey(tr.art) }
    val artImg = remember(artKey) { tr.art?.asImageBitmap() }
    // *Page behind the player: Your background*: no artwork page, your video or picture stays, under a light shade.
    val ownPage = st.musicKeepsOwnBg
    Box(Modifier.fillMaxSize().then(if (ownPage) Modifier.background(Color.Black.copy(alpha = 0.32f)) else Modifier.background(Color.Black))) {
        // The page faded from (another page as it is, or the last song's darkened like this one), and this song's
        // picture darkened, fading in over it as one layer (darkening both together dimmed the page faded from).
        if (!ownPage && prev != null) { Image(prev.back, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
            if (!prev.page) Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.45f))) }
        if (!ownPage) Box(Modifier.fillMaxSize().graphicsLayer { alpha = if (prev != null) MusicUi.stageMix.value else 1f }) {
            if (cur != null) Image(cur.back, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
            Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.45f)))
        }
        // More dimmed while paused (the glass over it dims the same way: its veil).
        Box(Modifier.fillMaxSize().graphicsLayer { alpha = MusicUi.pauseDim.value * VEIL_DIM }.background(Color.Black))
        // Lyrics (see data/Lyrics.kt): asked for when the song changes, only with Lyrics on. With words to show the
        // player moves to the left and they take the right half; without, the player stays in the middle.
        val lyricsOn = st.lyricsOn && !com.glasslauncher.tv.data.Store.PLAY
        LaunchedEffect(lyricsOn, tr.lookTitle, tr.lookArtist, com.glasslauncher.tv.data.Lyrics.lengthKey(tr.duration), st.lyricsSourcesOff) { if (lyricsOn) com.glasslauncher.tv.data.Lyrics.want(ctx, tr.lookTitle, tr.lookArtist, tr.duration) }
        val lyrics = if (lyricsOn) com.glasslauncher.tv.data.Lyrics.shown.value?.takeIf { it.first == com.glasslauncher.tv.data.Lyrics.keyOf(tr.lookTitle, tr.lookArtist) } else null
        val words = lyrics?.second?.takeIf { it.lines.isNotEmpty() }
        val aside by androidx.compose.animation.core.animateFloatAsState(if (words != null) 1f else 0f, tween(520, easing = androidx.compose.animation.core.FastOutSlowInEasing), label = "lyricsAside")
        if (words != null) LyricsPane(tr, words, k, soft = !st.lean, modifier = Modifier.align(Alignment.CenterEnd).fillMaxHeight().fillMaxWidth(0.5f)
            .padding(end = (54 * s).dp, top = (30 * s).dp, bottom = (140 * s).dp).graphicsLayer { alpha = aside })
        Column(Modifier.align(androidx.compose.ui.BiasAlignment(-0.56f * aside, 0f)).offset(y = (-34 * s).dp).onFocusChanged { MusicUi.stageFocused = it.hasFocus },
            horizontalAlignment = Alignment.CenterHorizontally) {
            // A soft shadow under the artwork, as if it floats over the page.
            Box(Modifier.size(((190 - 26 * aside) * k).dp).shadow((22 * k).dp, RoundedCornerShape((14 * k).dp), ambientColor = Color.Black, spotColor = Color.Black)
                .clip(RoundedCornerShape((14 * k).dp)).background(Color.White.copy(alpha = 0.08f))) {
                androidx.compose.animation.Crossfade(artImg, animationSpec = tween(700), label = "art") { img ->
                    if (img != null) Image(img, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                }
            }
          androidx.compose.animation.Crossfade(tr.title to tr.artist, animationSpec = tween(600), label = "song") { (title, artist) ->
           // One fixed width for both names while they cross-fade (each was laid out from the left: the new name
           // jumped to the left of the old one, then back to the middle).
           // (Narrower beside the words, so the two never meet.)
           Column(Modifier.width(((560 - 190 * aside) * k).dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Spacer(Modifier.height((16 * k).dp))
            Plain(title, color = Color.White, fontSize = (19 * k).sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.widthIn(max = ((520 - 180 * aside) * k).dp))
            if (artist.isNotBlank()) Plain(artist, color = Color.White.copy(alpha = 0.7f), fontSize = (13 * k).sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
           }
          }
            Spacer(Modifier.height((12 * k).dp))
            val p = progressOf(tr)
            // As wide as the row of buttons under it (one big, the rest small, 14 between them): with the lyrics
            // button the row grew and the bar ended short of it on both sides (his photo).
            val smalls = if (com.glasslauncher.tv.data.Store.PLAY) 5 else 6
            Box(Modifier.width(((40 + smalls * 32 + smalls * 14) * k).dp).height((3 * k).dp).clip(RoundedCornerShape(50)).background(Color.White.copy(alpha = 0.25f))) {
                Box(Modifier.fillMaxWidth(p).height((3 * k).dp).background(Color.White))
            }
            Spacer(Modifier.height((16 * k).dp))
            val look = st.musicButtons
            val light = st.dockStyle == "bow" && look == "theme"
            val big = (40 * k).dp; val small = (32 * k).dp
            val again = modeRepeats(st.shuffleRepeat)
            Row(horizontalArrangement = Arrangement.spacedBy((14 * k).dp), verticalAlignment = Alignment.CenterVertically) {
                // (The first button: Left stays on it. With nothing to its left the selection went down to the dock's
                // first app, and the next Left went on round the dock.)
                MusicButton(small, look, light, Modifier.focusProperties { down = MusicUi.downTo(firstTile); left = FocusRequester.Cancel }, active = modeLit(st.shuffleRepeat), onOff = true,
                    onClick = { NowPlaying.cycle(ctx, st.shuffleRepeat) }) { modeGlyph(it, again) }
                MusicButton(small, look, light, Modifier.focusProperties { down = MusicUi.downTo(firstTile) }, onClick = { NowPlaying.previous() }) { skipGlyph(it, false) }
                MusicButton(big, look, light, Modifier.focusRequester(heroFocus).focusProperties { down = MusicUi.downTo(firstTile) }, onClick = { NowPlaying.playPause() }) { playGlyph(it, tr.playing) }
                MusicButton(small, look, light, Modifier.focusProperties { down = MusicUi.downTo(firstTile) }, onClick = { NowPlaying.next() }) { skipGlyph(it, true) }
                // Stop: the player goes away, so the selection moves to the dock (it was left nowhere).
                MusicButton(small, look, light, Modifier.focusProperties { down = MusicUi.downTo(firstTile) }, onClick = {
                    runCatching { MusicUi.downTo(firstTile).requestFocus() }
                    NowPlaying.stop()
                    // (Opened from the Music icon: back to it, not the first app.)
                    val back = MusicUi.downTo(firstTile)
                    scope.launch { delay(120); runCatching { back.requestFocus() } }
                }) { stopGlyph(it) }
                // Lyrics on / off (lit while on), like the lyrics button of Apple Music.
                if (!com.glasslauncher.tv.data.Store.PLAY) MusicButton(small, look, light, Modifier.focusProperties { down = MusicUi.downTo(firstTile) }, active = st.lyricsOn, onOff = true,
                    onClick = { st.lyricsOn = !st.lyricsOn }) { lyricsGlyph(it) }
                // (The last button: Right stays on it, it went on to the menu.)
                MusicButton(small, look, light, Modifier.focusProperties { down = MusicUi.downTo(firstTile); right = FocusRequester.Cancel }, onClick = onApps) { listGlyph(it) }
            }
            Spacer(Modifier.height((8 * k).dp))
            // (With Lyrics on and no words to show: why, in the app's line.)
            Plain(NowPlaying.appLabel(tr.pkg) + when { !lyricsOn || words != null -> ""; lyrics == null || lyrics.second == null -> "  ·  " + com.glasslauncher.tv.data.I18n.tr("Looking for the lyrics…"); else -> "  ·  " + com.glasslauncher.tv.data.I18n.tr("No lyrics for this song") },
                color = Color.White.copy(alpha = 0.45f), fontSize = (9 * k).sp)
        }
    }
}

/**
 * A music app's player with nothing playing (the app selected in the dock): its logo where the artwork goes, its
 * name, and Play (it carries on from where it was) and Open. On the grey page (drawn behind, the glass shows it).
 */
@Composable
private fun MusicIdle(app: GlassApp, s: Float, pkg: String, heroFocus: FocusRequester, firstTile: FocusRequester, onApps: () -> Unit) {
    val st = app.settings
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val k = s * st.musicStageScale
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    val label = NowPlaying.appLabel(pkg)
    // The app's TV banner (its own frame, 16:9), or its icon in the artwork's square.
    val logo = remember(pkg) {
        runCatching {
            val pm = ctx.packageManager
            val banner = pm.getApplicationBanner(pkg)
            val d = banner ?: pm.getApplicationIcon(pkg)
            val w = if (banner != null) 640 else 192; val h = if (banner != null) 360 else 192
            val b = android.graphics.Bitmap.createBitmap(w, h, android.graphics.Bitmap.Config.ARGB_8888)
            d.setBounds(0, 0, w, h); d.draw(android.graphics.Canvas(b))
            (banner != null) to b.asImageBitmap()
        }.getOrNull()
    }
    Box(Modifier.fillMaxSize()) {
        Column(Modifier.align(Alignment.Center).offset(y = (-34 * s).dp).onFocusChanged { MusicUi.stageFocused = it.hasFocus },
            horizontalAlignment = Alignment.CenterHorizontally) {
            if (logo?.first == true) Box(Modifier.width((300 * k).dp).height((169 * k).dp).padding(top = (10 * k).dp, bottom = (11 * k).dp)
                .clip(RoundedCornerShape((14 * k).dp))) {
                Image(logo.second, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
            } else Box(Modifier.size((190 * k).dp).clip(RoundedCornerShape((14 * k).dp)).background(Color.White.copy(alpha = 0.08f)), contentAlignment = Alignment.Center) {
                if (logo != null) Image(logo.second, null, Modifier.fillMaxSize().padding((30 * k).dp), contentScale = ContentScale.Fit)
            }
            Column(Modifier.width((560 * k).dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Spacer(Modifier.height((16 * k).dp))
                Text(label, color = Color.White, fontSize = (19 * k).sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                Text("Nothing playing", color = Color.White.copy(alpha = 0.7f), fontSize = (13 * k).sp, maxLines = 1)
            }
            // (Where the progress bar is on a song's page: the buttons stay in the same place.)
            Spacer(Modifier.height((12 * k + 3 * k + 16 * k).dp))
            val look = st.musicButtons
            val light = st.dockStyle == "bow" && look == "theme"
            Row(horizontalArrangement = Arrangement.spacedBy((14 * k).dp), verticalAlignment = Alignment.CenterVertically) {
                MusicButton((40 * k).dp, look, light, Modifier.focusRequester(heroFocus).focusProperties { down = MusicUi.downTo(firstTile); left = FocusRequester.Cancel },
                    onClick = { MusicUi.startIn(ctx, pkg); MusicUi.focusRev.intValue++ }) { playGlyph(it, false) }
                MusicButton((32 * k).dp, look, light, Modifier.focusProperties { down = MusicUi.downTo(firstTile); right = FocusRequester.Cancel }, onClick = onApps) { listGlyph(it) }
            }
            Spacer(Modifier.height((8 * k).dp))
            Text("Play carries on where $label left off  ·  ≡ music apps", color = Color.White.copy(alpha = 0.45f), fontSize = (9 * k).sp)
        }
    }
}

/** The menu's music page (▶ from the menu, or the dock's Music icon): a small player like Apple's. */
@Composable
fun MusicMenuPage(app: GlassApp, s: Float, light: Boolean, first: FocusRequester, onBack: () -> Unit, onApps: () -> Unit) {
    val t by NowPlaying.track.collectAsState()
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val ink = if (light) Color(0xFF111114) else Color.White
    val tr = t
    Column(Modifier.fillMaxWidth().padding(horizontal = (10 * s).dp, vertical = (4 * s).dp)
        .onKeyEvent { ev -> if (ev.type == KeyEventType.KeyDown && ev.key == Key.DirectionLeft) false else false }) {
        Text("Music", color = ink.copy(alpha = 0.6f), fontSize = (9 * s).sp, fontWeight = FontWeight.SemiBold, letterSpacing = (0.8f * s).sp,
            modifier = Modifier.padding(bottom = (8 * s).dp))
        if (tr == null) {
            Text("Nothing is playing. Pick a music app to start something.", color = ink.copy(alpha = 0.7f), fontSize = (10 * s).sp)
            Spacer(Modifier.height((10 * s).dp))
            val apps = installedMusicApps(ctx)
            if (apps.isEmpty()) Text("No music app on this TV (Spotify, YouTube Music, Apple Music…)", color = ink.copy(alpha = 0.5f), fontSize = (9 * s).sp)
            apps.forEachIndexed { i, (pkg, name) ->
                Box(Modifier.fillMaxWidth().padding(bottom = (6 * s).dp).clip(RoundedCornerShape((10 * s).dp))
                    .then(if (i == 0) Modifier.focusRequester(first) else Modifier)
                    .menuLit(light).tvPress(onKey = { ev -> if (ev.type == KeyEventType.KeyDown && ev.key == Key.DirectionLeft) { onBack(); true } else false },
                        onClick = { openMusicApp(ctx, pkg) })
                    .padding(horizontal = (10 * s).dp, vertical = (8 * s).dp)) {
                    Text(name, color = ink, fontSize = (11 * s).sp, fontWeight = FontWeight.Medium)
                }
            }
            if (apps.isEmpty()) Box(Modifier.size(1.dp).focusRequester(first).tapFocusable())
            return@Column
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            val img = remember(tr.art) { tr.art?.asImageBitmap() }
            Box(Modifier.size((58 * s).dp).clip(RoundedCornerShape((8 * s).dp)).background(ink.copy(alpha = 0.08f))) {
                if (img != null) Image(img, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
            }
            Spacer(Modifier.width((10 * s).dp))
            Column(Modifier.weight(1f)) {
                Plain(tr.title, color = ink, fontSize = (11.5f * s).sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Plain(tr.artist, color = ink.copy(alpha = 0.6f), fontSize = (9.5f * s).sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(NowPlaying.appLabel(tr.pkg), color = ink.copy(alpha = 0.4f), fontSize = (8 * s).sp, maxLines = 1)
            }
        }
        Spacer(Modifier.height((9 * s).dp))
        val p = progressOf(tr)
        Box(Modifier.fillMaxWidth().height((3 * s).dp).clip(RoundedCornerShape(50)).background(ink.copy(alpha = 0.2f))) {
            Box(Modifier.fillMaxWidth(p).height((3 * s).dp).background(ink))
        }
        Spacer(Modifier.height((10 * s).dp))
        val again = modeRepeats(app.settings.shuffleRepeat)
        val look = app.settings.musicButtons
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
            val left = Modifier.onKeyEvent { ev -> if (ev.type == KeyEventType.KeyDown && ev.key == Key.DirectionLeft) { onBack(); true } else false }
            MusicButton((26 * s).dp, look, light, left, active = modeLit(app.settings.shuffleRepeat), onOff = true, onClick = { NowPlaying.cycle(ctx, app.settings.shuffleRepeat) }) { modeGlyph(it, again) }
            MusicButton((26 * s).dp, look, light, onClick = { NowPlaying.previous() }) { skipGlyph(it, false) }
            MusicButton((34 * s).dp, look, light, Modifier.focusRequester(first), onClick = { NowPlaying.playPause() }) { playGlyph(it, tr.playing) }
            MusicButton((26 * s).dp, look, light, onClick = { NowPlaying.next() }) { skipGlyph(it, true) }
            MusicButton((26 * s).dp, look, light, onClick = { NowPlaying.stop() }) { stopGlyph(it) }
            MusicButton((26 * s).dp, look, light, onClick = onApps) { listGlyph(it) }
        }
    }
}

/** A light background on the focused row (the menu's own look). */
@Composable
private fun Modifier.menuLit(light: Boolean): Modifier {
    var f by remember { mutableStateOf(false) }
    return this.onFocusChanged { f = it.isFocused }.background((if (light) Color(0xFF111114) else Color.White).copy(alpha = if (f) 0.18f else 0.05f))
}

/**
 * The song's name in the island, scrolling by when it is too long: three passes, then it rests at its start.
 * Its own movement instead of `basicMarquee` (his video: "the letters dance while the name moves"): the marquee moved
 * the line by fractions of a pixel in every frame, so each letter was drawn a little differently each time. Here it
 * moves by whole pixels, one step every second frame (an even 30 a second), the same as a search card's name.
 */
@Composable
private fun IslandName(name: String, ink: Color, k: Float, maxW: androidx.compose.ui.unit.Dp, size: Float = 11f, weight: FontWeight = FontWeight.Bold) {
    val density = androidx.compose.ui.platform.LocalDensity.current
    var textW by remember(name) { androidx.compose.runtime.mutableIntStateOf(0) }
    var boxW by remember { androidx.compose.runtime.mutableIntStateOf(0) }
    val x = remember(name) { androidx.compose.runtime.mutableIntStateOf(0) }
    val gap = with(density) { (28 * k).dp.roundToPx() }
    val step = with(density) { ((28 * k).dp.toPx() / 30f).roundToInt().coerceAtLeast(1) }
    val long = textW > boxW && boxW > 0
    LaunchedEffect(name, long) {
        if (!long) return@LaunchedEffect
        repeat(3) { pass ->
            x.intValue = 0
            kotlinx.coroutines.delay(if (pass == 0) 1500L else 2500L)
            while (x.intValue + step < textW + gap) {
                androidx.compose.runtime.withFrameNanos { }; androidx.compose.runtime.withFrameNanos { }
                x.intValue += step
            }
            x.intValue = 0
        }
    }
    // (Material's Text with softWrap off: the name, a song's own words, is never translated.)
    @Composable fun words(m: Modifier = Modifier) = androidx.compose.material3.Text(written(name), color = ink, fontSize = (size * k).sp, fontWeight = weight,
        maxLines = 1, softWrap = false, modifier = m)
    Sliding(name) { to ->
        Box(Modifier.widthIn(max = maxW).onSizeChanged { boxW = it.width }.clipToBounds()) {
            Row(Modifier.wrapContentWidth(Alignment.Start, unbounded = true).graphicsLayer { translationX = to * x.intValue.toFloat() }) {
                words(Modifier.onSizeChanged { textW = it.width })
                if (long) { Spacer(Modifier.width(with(density) { gap.toDp() })); words() }
            }
        }
    }
}
