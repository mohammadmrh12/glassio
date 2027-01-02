package com.glasslauncher.tv

import com.glasslauncher.tv.data.Bg
import android.app.Application
import com.glasslauncher.tv.data.AppRepository
import com.glasslauncher.tv.data.CatalogRepository
import com.glasslauncher.tv.data.Http
import com.glasslauncher.tv.data.IconPacks
import com.glasslauncher.tv.data.IconStore
import com.glasslauncher.tv.data.Settings
import androidx.compose.runtime.mutableLongStateOf
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class GlassApp : Application(), coil3.SingletonImageLoader.Factory {
    /** Bigger caches than Coil's defaults: backdrops and logos come back instantly when you browse back. */
    override fun newImageLoader(context: coil3.PlatformContext): coil3.ImageLoader =
        coil3.ImageLoader.Builder(context)
            // Thumbnails of your videos (backgrounds folder, screensaver).
            .components {
                add(coil3.video.VideoFrameDecoder.Factory())
                // An app's row pictures handed through its own content provider with the real address inside
                // (`?src=https://…`, the Jellyfin app's ImageProvider): fetched from that address directly. Through the
                // provider, the Jellyfin app downloaded and compressed each one on its main thread and waited there until
                // Glassio read it: opened while its rows were loading, the Jellyfin app froze ("no focused window").
                add(coil3.map.Mapper<String, String> { data, _ ->
                    if (!data.startsWith("content://")) null
                    else runCatching { android.net.Uri.parse(data).getQueryParameter("src") }.getOrNull()?.takeIf { it.startsWith("https://") || it.startsWith("http://") }
                })
                // More downloads at once from one picture site (OkHttp allows 5): logos no longer wait behind backdrops.
                add(coil3.network.okhttp.OkHttpNetworkFetcherFactory(callFactory = {
                    com.glasslauncher.tv.net.Net.ok.newBuilder().dispatcher(okhttp3.Dispatcher().apply { maxRequests = 32; maxRequestsPerHost = 12 })
                        // (QA only, set with the dev key: downloads fail for a few seconds. One time check, no cost otherwise.)
                        .addInterceptor { ch ->
                            if (System.currentTimeMillis() < com.glasslauncher.tv.data.NetState.failUntil) throw java.io.IOException("QA: no network")
                            ch.proceed(ch.request())
                        }.build()
                }))
            }
            // Pictures decoded two at a time: decoding on every core at once (the titles around, their glass copies,
            // the logos, the Library) took the whole processor for seconds after start-up, and the home screen
            // stuttered meanwhile. The one on screen still comes first (the others wait behind it).
            // (One at a time on the lightest memory tier: a weak TV's few cores are the home screen's too.)
            .decoderCoroutineContext(kotlinx.coroutines.Dispatchers.Default.limitedParallelism(if (settings.memTier == 0) 1 else 2))
            // A fixed size by memory tier: a percentage of the (large) heap gave Coil over 100 MB on 2 GB TVs,
            // and Android then closed Glassio while you browsed.
            .memoryCache { coil3.memory.MemoryCache.Builder().maxSizeBytes(when (settings.memTier) { 0 -> 40L; 2 -> 120L; else -> 72L } * 1024 * 1024).build() }
            .diskCache {
                coil3.disk.DiskCache.Builder()
                    .directory(java.io.File(cacheDir, "images").absolutePath.let { okio.Path.Companion.run { it.toPath() } })
                    .maxSizeBytes(com.glasslauncher.tv.data.Storage.pictureCacheLimit(java.io.File(cacheDir, "images"), settings.cacheMb.toLong() * 1024 * 1024))
                    .build()
            }
            .build()

    /**
     * The TV is short of memory: drop pictures that can be made again, so Android doesn't have to close Glassio
     * (coming back to a closed launcher rebuilds the whole page).
     * Only when memory is really short: "UI hidden" (level 20) just means another app is in front, and clearing
     * everything then made every return to the home screen decode its pictures again.
     */
    /** Activities of Glassio on screen; when 0 another app is in front. */
    @Volatile private var shown = 0
    /** Glassio is on screen (one of its screens is started). */
    fun foreground() = shown > 0
    /** When the TV last turned its screen off (the lights then follow "When the TV turns off", not "When you leave"). */
    @Volatile private var screenOffAt = -60_000L
    @Volatile private var hiddenAt = 0L
    private val smallTv by lazy {
        val mi = android.app.ActivityManager.MemoryInfo().also { (getSystemService(ACTIVITY_SERVICE) as android.app.ActivityManager).getMemoryInfo(it) }
        mi.totalMem < 3L * 1024 * 1024 * 1024
    }
    private fun releasePictures(why: String) {
        com.glasslauncher.tv.data.Glog.w("Freeing picture caches ($why)")
        runCatching { coil3.SingletonImageLoader.get(this).memoryCache?.clear() }
        com.glasslauncher.tv.ui.trimAllPages()
        // A picture's memory goes back to the TV only when its Java object is collected, and with nothing else
        // happening in the background that could take a long time.
        System.gc()
    }

    /**
     * Glassio's screens all gone (an app or a film in front): its pictures go after a while away, 1 minute on a small
     * TV, 3 on the others; a quick trip out and back keeps them. Started here and not from onTrimMemory: Android
     * never sent TRIM_MEMORY_UI_HIDDEN (the Home button service keeps the process important), so it never happened
     * (on the Streamer ~350 MB of pictures stayed under a film, on the TCL too).
     */
    private fun awayFor() {
        val at = android.os.SystemClock.uptimeMillis().also { hiddenAt = it }
        val wait = if (settings.lean || smallTv) 60_000L else 180_000L
        scope.launch {
            kotlinx.coroutines.delay(wait)
            if (shown == 0 && hiddenAt == at) releasePictures("away from Glassio")
        }
    }

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        @Suppress("DEPRECATION") when {
            // In the background and Android is looking for memory: everything that can be made again goes.
            level >= android.content.ComponentCallbacks2.TRIM_MEMORY_BACKGROUND -> {
                releasePictures("low memory in the background, level $level")
            }
            // Another app in front. Glassio's home-key service keeps it running, so Android never asks it for
            // memory the way it asks a closed app: on a small TV (2 GB) its pictures stayed while you watched, and the
            // TV swapped and stuttered. There they go after a minute away (a quick trip out and back keeps them).
            // Every TV now (after 3 minutes on the larger ones): on the Streamer Glassio kept ~600 MB of pictures
            // under a film for hours. The slide on screen stays (the page holds it); the others load from disk again.
            // (Also started from the screens themselves, see awayFor: this one rarely comes.)
            level == android.content.ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN -> if (shown == 0 && hiddenAt == 0L) awayFor()
            // In front and memory is getting short (older Android): half the decoded pictures, the screen stays.
            level >= android.content.ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW -> {
                com.glasslauncher.tv.data.Glog.w("Low memory (level $level): halving the picture cache")
                runCatching { coil3.SingletonImageLoader.get(this).memoryCache?.let { it.trimToSize(it.maxSize / 2) } }
            }
        }
    }

    /** Bumped when Home is pressed while Glass is already in front: the carousel goes back to its start. */
    val homeRev = androidx.compose.runtime.mutableIntStateOf(0)
    /** Bumped by the shuffle button: the carousel's catalog titles in a new random order. */
    val shuffleRev = androidx.compose.runtime.mutableIntStateOf(0)
    /** Last Left/Right in the carousel: while browsing, slides switch at once and fades are short. */
    @Volatile var navAt = 0L
    fun browsing() = System.currentTimeMillis() - navAt < 1200

    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    lateinit var settings: Settings; private set
    lateinit var http: Http; private set
    lateinit var icons: IconStore; private set
    lateinit var packs: IconPacks; private set
    lateinit var apps: AppRepository; private set
    /** Bumped on user input (throttled) so the clock / settings button can auto-hide. */
    val interaction = mutableLongStateOf(0L)
    /** Set by `am start ... --ez open_folder true`: opens the Apps folder (testing without the remote). */
    val requestFolder = androidx.compose.runtime.mutableStateOf(false)
    /** A remote button set to the Apps folder, pressed on the home screen: opens it, or closes it when open. */
    val folderToggle = androidx.compose.runtime.mutableIntStateOf(0)
    /** Set by `am start ... --ei open_settings <tab>`: opens Settings on that tab. */
    val requestSettings = androidx.compose.runtime.mutableIntStateOf(-1)
    /** Bumped with every request, so asking for the same tab twice (or while the screen was asleep) still works. */
    val requestSettingsRev = androidx.compose.runtime.mutableIntStateOf(0)
    /** Bumped to show the first-run setup again (System → Run setup again). */
    val requestSetup = androidx.compose.runtime.mutableIntStateOf(0)
    fun touch() {
        val n = android.os.SystemClock.elapsedRealtime()
        if (n - interaction.longValue > 400) interaction.longValue = n
    }
    lateinit var catalogs: CatalogRepository; private set
    lateinit var cw: com.glasslauncher.tv.data.ContinueWatching; private set
    lateinit var weather: com.glasslauncher.tv.data.Weather; private set
    lateinit var updater: com.glasslauncher.tv.data.Updater; private set
    lateinit var library: com.glasslauncher.tv.data.Library; private set
    lateinit var platformRows: com.glasslauncher.tv.data.PlatformRows; private set
    lateinit var sync: com.glasslauncher.tv.data.Sync; private set

    /**
     * Numbers are written in English digits on a TV in any language, as they are in Glassio's own (his ask). Android puts the TV's own
     * way of writing them back as each screen opens and when its language changes: set again there.
     */
    private fun englishDigits() {
        val f = java.util.Locale.Category.FORMAT; val now = java.util.Locale.getDefault(f)
        if (now.getUnicodeLocaleType("nu") != "latn") java.util.Locale.setDefault(f, java.util.Locale.Builder().setLocale(now).setUnicodeLocaleKeyword("nu", "latn").build())
    }

    override fun onConfigurationChanged(newConfig: android.content.res.Configuration) {
        super.onConfigurationChanged(newConfig)
        englishDigits()
    }

    override fun onCreate() {
        super.onCreate()
        englishDigits()
        // (Every state kept outside a screen, made before anything is drawn: see warmStates, #39.)
        com.glasslauncher.tv.ui.warmStates()
        com.glasslauncher.tv.ui.Faces.own = com.glasslauncher.tv.data.OwnFont.file(this)
        com.glasslauncher.tv.data.AiMore.init(this)
        com.glasslauncher.tv.data.NetState.watch(this)
        // A launcher must never vanish silently: keep the last crash for Settings → About.
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { t, e ->
            // (Android itself went down and takes every app with it: nothing of Glassio's to report, or to start in safe mode for, #157.)
            if (generateSequence(e) { it.cause }.take(8).any { it is android.os.DeadSystemException }) { previous?.uncaughtException(t, e); return@setDefaultUncaughtExceptionHandler }
            val f = java.io.File(filesDir, "last-crash.txt")
            runCatching { f.writeText(java.text.SimpleDateFormat("yyyy-MM-dd HH:mm", java.util.Locale.US).format(java.util.Date()) + "\n" + e.stackTraceToString().take(2400)) }
            // (The stack says where it ended, never why: "pthread_create failed" came with the log of the start after it and nothing else, #156.
            // Apart from the stack, so that is never lost to these.)
            runCatching {
                f.appendText("\n\nWhen it closed: " + com.glasslauncher.tv.data.DeviceFacts.processFacts(this) +
                    "\nThe minute before: " + com.glasslauncher.tv.data.Health.lastParts(this).take(400).ifBlank { "not known" } +
                    "\n\nThe log before it:\n" + com.glasslauncher.tv.data.Glog.recent(6).joinToString("\n") { it.take(140) })
            }
            // (Two crashes right after starting: the next start is in safe mode, Health.)
            runCatching { com.glasslauncher.tv.data.Health.crashed(this) }
            previous?.uncaughtException(t, e)
        }
        settings = Settings(this)
        // (Before anything reads or writes a setting: what tells a new install from an updated one.)
        runCatching { settings.keepBefore() }.onFailure { com.glasslauncher.tv.data.Glog.w("Defaults: keeping the ones of before", it) }
        // (After the settings are read: called above them since 4.3.0, it threw at every start and never merged.)
        runCatching { settings.fixAutoplayWhere() }.onFailure { com.glasslauncher.tv.data.Glog.w("Carousel: Where", it) }
        runCatching { settings.mergeVideos() }.onFailure { com.glasslauncher.tv.data.Glog.w("Videos: merging the old choice", it) }
        runCatching { settings.mergeColours() }.onFailure { com.glasslauncher.tv.data.Glog.w("Colours: merging the old choices", it) }
        runCatching { settings.splitGlow() }.onFailure { com.glasslauncher.tv.data.Glog.w("The Library's light: its own from now on", it) }
        com.glasslauncher.tv.ui.GlassTint.apply(settings)
        // Watching itself (Health): safe mode first (before anything reads the background), then the watches.
        runCatching { com.glasslauncher.tv.data.Health.startCheck(this) }.onFailure { com.glasslauncher.tv.data.Glog.w("Health: safe mode check", it) }
        com.glasslauncher.tv.data.Health.start(this)
        registerActivityLifecycleCallbacks(object : ActivityLifecycleCallbacks {
            override fun onActivityStarted(a: android.app.Activity) { if (shown++ == 0) { hiddenAt = 0L; com.glasslauncher.tv.data.HueSync.resume() } }
            override fun onActivityStopped(a: android.app.Activity) {
                shown = (shown - 1).coerceAtLeast(0)
                if (shown == 0) awayFor()
                // Glassio left for an app or a film: the Hue lights go back as they were (or as chosen).
                if (shown == 0 && android.os.SystemClock.uptimeMillis() - screenOffAt > 5000) com.glasslauncher.tv.data.HueSync.leave(settings, settings.hueLeave)
            }
            override fun onActivityCreated(a: android.app.Activity, b: android.os.Bundle?) = englishDigits()
            override fun onActivityResumed(a: android.app.Activity) = englishDigits()
            override fun onActivityPaused(a: android.app.Activity) {}
            override fun onActivitySaveInstanceState(a: android.app.Activity, b: android.os.Bundle) {}
            override fun onActivityDestroyed(a: android.app.Activity) {}
        })
        com.glasslauncher.tv.data.I18n.assets = assets
        // Glassio's fonts read at once, off the main thread, into Compose's shared cache: read the first time a screen
        // drew with them, they held the main thread for 5 s at the start on a slow TV (#70: Typeface from its file).
        com.glasslauncher.tv.data.Bg.io("glass-fonts") {
            val r = androidx.compose.ui.text.font.createFontFamilyResolver(this@GlassApp)
            listOf(com.glasslauncher.tv.ui.Faces.family(settings.fontFace, settings.boldText), com.glasslauncher.tv.ui.Inter, com.glasslauncher.tv.ui.BoldInter, com.glasslauncher.tv.ui.ClockTall).forEach { f ->
                runCatching { r.preload(f) }.onFailure { com.glasslauncher.tv.data.Glog.w("Fonts read ahead", it) }
            }
        }
        com.glasslauncher.tv.ui.PictureMemory.ctx = this
        com.glasslauncher.tv.data.I18n.lang = settings.langNow
        // The date and number formats read ahead too: the first time a clock wrote the time, Android loaded the language's
        // number data (ICU) on the screen's own thread: 22 s on a Fire TV short of memory (#94).
        com.glasslauncher.tv.data.Bg.io("glass-formats") {
            runCatching {
                val now = java.util.Date()
                for (l in listOf(java.util.Locale.US, java.util.Locale.getDefault(), com.glasslauncher.tv.data.I18n.dateLocale)) {
                    java.text.SimpleDateFormat("EEEE d MMMM yyyy h:mm a", l).format(now)
                    java.text.NumberFormat.getInstance(l).format(1234.5)
                    java.time.format.DateTimeFormatter.ofPattern("EEE d MMM HH:mm", l).format(java.time.LocalDateTime.now())
                }
                com.glasslauncher.tv.data.I18n.date("EEEE, d MMMM")
            }.onFailure { com.glasslauncher.tv.data.Glog.w("Formats read ahead", it) }
        }
        settings.firstRun()
        com.glasslauncher.tv.data.Search.progressOf = { id -> if (!this::cw.isInitialized) "" else cw.items.value.firstOrNull { it.id == id }?.sub.orEmpty()
            .ifBlank { cw.stremioSeen.value[id]?.second.orEmpty() }.ifBlank { com.glasslauncher.tv.data.Channels.standing(id)?.episode.orEmpty() } }
        com.glasslauncher.tv.data.NuvioWatch.start(this)
        com.glasslauncher.tv.net.NuvioControl.start(this)
        // The TV turning off: the Hue lights go back as they were (or as chosen).
        runCatching {
            val f = android.content.IntentFilter(android.content.Intent.ACTION_SCREEN_OFF)
            // (And turning on again after a long sleep: who is watching, or the automatic profile.)
            f.addAction(android.content.Intent.ACTION_SCREEN_ON)
            var offSince = 0L
            val r = object : android.content.BroadcastReceiver() {
                override fun onReceive(c: android.content.Context, i: android.content.Intent) {
                    // (A sleep timer still running has nothing left to do, and must not go off at the next wake.)
                    if (i.action == android.content.Intent.ACTION_SCREEN_OFF) android.os.Handler(android.os.Looper.getMainLooper()).post { com.glasslauncher.tv.ui.WidgetsOverlay.close() }
                    if (i.action == android.content.Intent.ACTION_SCREEN_OFF) com.glasslauncher.tv.data.SleepTimer.screenOff()
                    if (i.action == android.content.Intent.ACTION_SCREEN_OFF) com.glasslauncher.tv.net.HaDevice.screenOff(this@GlassApp)
                    if (i.action == android.content.Intent.ACTION_SCREEN_ON) {
                        val slept = if (offSince > 0L) android.os.SystemClock.elapsedRealtime() - offSince else 0L
                        offSince = 0L
                        com.glasslauncher.tv.data.RawKeys.screenOn(this@GlassApp)
                        if (slept > 5 * 60_000L && settings.setupDone) com.glasslauncher.tv.ui.ProfilesUi.wake(this@GlassApp)
                        return
                    }
                    offSince = android.os.SystemClock.elapsedRealtime()
                    screenOffAt = android.os.SystemClock.uptimeMillis()
                    com.glasslauncher.tv.data.HueSync.leave(settings, settings.hueOff)
                }
            }
            if (android.os.Build.VERSION.SDK_INT >= 33) registerReceiver(r, f, android.content.Context.RECEIVER_EXPORTED)
            else @Suppress("UnspecifiedRegisterReceiverFlag") registerReceiver(r, f)
            // Wallpaper plugins: one says its wallpapers changed (sent by another app, so exported).
            val pr = object : android.content.BroadcastReceiver() {
                override fun onReceive(c: android.content.Context?, i: android.content.Intent?) { if (i != null) runCatching { com.glasslauncher.tv.data.PjPlugins.updated(this@GlassApp, i) } }
            }
            val pf = android.content.IntentFilter(com.glasslauncher.tv.data.PjPlugins.UPDATED)
            if (android.os.Build.VERSION.SDK_INT >= 33) registerReceiver(pr, pf, android.content.Context.RECEIVER_EXPORTED)
            else @Suppress("UnspecifiedRegisterReceiverFlag") registerReceiver(pr, pf)
        }
        Bg.io("glass-start") { runCatching { DevHooks.key(this) } }
        if (!com.glasslauncher.tv.data.Store.PLAY) Bg.io("glass-start") { com.glasslauncher.tv.data.SourceFacts.load(this) }
        // Wallpaper plugins never asked yet (a new install): what each gives (pictures, videos) is learnt once, a little after
        // the start, so the lists offer it in the right place. Also asked again whenever the plugins' page lists them.
        android.os.Handler(android.os.Looper.getMainLooper()).postDelayed({ runCatching { com.glasslauncher.tv.data.PjPlugins.learn(this) } }, 9000)
        // QA broadcasts (dev key checked inside): hooks that keep the screensaver up.
        run {
            val r = object : android.content.BroadcastReceiver() { override fun onReceive(c: android.content.Context, i: android.content.Intent) { DevHooks.broadcast(this@GlassApp, i) } }
            val f = android.content.IntentFilter("com.glasslauncher.tv.QA")
            if (android.os.Build.VERSION.SDK_INT >= 33) registerReceiver(r, f, android.content.Context.RECEIVER_EXPORTED)
            else @Suppress("UnspecifiedRegisterReceiverFlag") registerReceiver(r, f)
        }
        // Remote buttons the TV keeps for itself, read through TV access (waits while none is mapped).
        com.glasslauncher.tv.data.RawKeys.start(this)
        // Manage from phone set to Always: the page is there whenever Glassio runs (the network may come a moment later).
        if (settings.phoneAlways) Bg.io("glass-phone") {
            repeat(12) { if (com.glasslauncher.tv.net.PhoneHost.start(this@GlassApp) != null) return@io; kotlinx.coroutines.delay(5000L) }
        }
        com.glasslauncher.tv.ui.Glow.amount = settings.glowSize
        // The menu's TV numbers are ready before it first opens.
        if (settings.menuSys) Bg.io("glass-start") { runCatching { com.glasslauncher.tv.data.SystemInfo.read(this, settings.sysCpu || settings.sysGpu) }.onFailure { com.glasslauncher.tv.data.Glog.w("System info", it) } }
        if (settings.perfMode == "auto") settings.applyMode("auto")
        com.glasslauncher.tv.ui.GlassCache.res = settings.glassRes
        http = Http(this)
        // Settings made for this kind of TV (built in, and a small file read once a day): late, never at the start.
        com.glasslauncher.tv.data.RemoteRules.start(this)
        icons = IconStore(this)
        packs = IconPacks(this)
        // The TV's inputs known from last time, before the dock is built (so an input's icon is there at once).
        if (settings.menuInputs || settings.inputsDock) com.glasslauncher.tv.data.Inputs.load(this)
        apps = AppRepository(this, settings, packs, icons).also { it.start() }
        catalogs = CatalogRepository(this, settings, http).also { it.start(scope) }
        cw = com.glasslauncher.tv.data.ContinueWatching(this, settings, http, scope).also { it.start() }
        com.glasslauncher.tv.data.NuvioLaunch.cwSource = { k -> cw.entries.value.firstOrNull { it.key == k }?.app }
        // Jellyfin (#27): one account for the carousel, Continue Watching, the Library, the search and Play.
        com.glasslauncher.tv.data.NuvioLaunch.jellyfin = cw.jellyfin
        com.glasslauncher.tv.data.NuvioLaunch.jellyfinCw = { k -> cw.jellyfinRef(k) }
        com.glasslauncher.tv.ui.SaverPlan.start(this)
        weather = com.glasslauncher.tv.data.Weather(settings, http, scope).also { it.start() }
        // The matches and the prayer alerts (#72), while such a widget is on the board.
        com.glasslauncher.tv.ui.WidgetWatch.start(this)
        library = com.glasslauncher.tv.data.Library(this, settings, http, cw.trakt, scope, cw.simkl)
        platformRows = com.glasslauncher.tv.data.PlatformRows(this, settings, http)
        // The profiles' names and pictures as they are in Nuvio now (a little after the start, off the main thread).
        com.glasslauncher.tv.data.Bg.io("glass-profiles") {
            kotlinx.coroutines.delay(6_000)
            runCatching { com.glasslauncher.tv.data.NuvioAvatars.refresh(this, library.nuvio) }.onFailure { com.glasslauncher.tv.data.Glog.w("Nuvio profiles at start", it) }
        }
        cw.nuvio = library.nuvio
        sync = com.glasslauncher.tv.data.Sync(this, settings, library, cw, scope).also { it.start() }
        com.glasslauncher.tv.net.NotifyServer.start(this)
        com.glasslauncher.tv.net.HaWatch.start(this)
        com.glasslauncher.tv.net.HaHome.start(this)
        com.glasslauncher.tv.data.Photos.start(this)
        // Music: follows what any music app plays (its listener is switched on when Music is turned on).
        if (com.glasslauncher.tv.data.Channels.wanted(this, settings)) com.glasslauncher.tv.data.Channels.start(this)
        // Settings → Sync: the main TV's server, or following the main TV.
        com.glasslauncher.tv.data.PeerSync.start(this)
        if (settings.musicOn) Bg.io("glass-start") { runCatching { com.glasslauncher.tv.data.NowPlaying.grant(this); com.glasslauncher.tv.data.NowPlaying.start(this) }.onFailure { com.glasslauncher.tv.data.Glog.w("Music: following other apps", it) } }
        // The TV's inputs (HDMI, CEC devices): read now and every few minutes.
        scope.launch {
            while (true) {
                if (settings.menuInputs || settings.inputsDock) {
                    val before = com.glasslauncher.tv.data.Inputs.list.value
                    val now = runCatching { com.glasslauncher.tv.data.Inputs.refresh(this@GlassApp) }.getOrDefault(before)
                    if (now != before && settings.inputsDock) apps.reload()
                }
                kotlinx.coroutines.delay(if (com.glasslauncher.tv.data.Inputs.list.value.isEmpty()) 20_000 else 180_000)
            }
        }
        // Add-ons from the accounts that are on (Nuvio, Stremio), as one list (each add-on once, see CatalogRepository).
        catalogs.jellyfin = cw.jellyfin
        library.jellyfin = cw.jellyfin
        catalogs.account = {
            val n = if (settings.catalogsNuvio && library.nuvio.connected) library.nuvio.addons() else emptyList()
            val s = if (settings.catalogsStremio && cw.stremio.connected) cw.stremio.addons() else emptyList()
            if (n == null && s == null) null else (n.orEmpty() + s.orEmpty())
        }
        updater = com.glasslauncher.tv.data.Updater(this, scope) { settings.updateChannel == "beta" }.also { it.start() }
        // If Glass was closed while the TV screensaver was being started, put the screen timeout back.
        Bg.io("glass-start") { com.glasslauncher.tv.saver.SystemDream.restoreIfPending(this) }
        com.glasslauncher.tv.data.SystemSetup.saverFollowsType(this)
        // After an install or an update Android runs the app's code in its interpreter until it gets round to
        // compiling it (days, on a TV that is rarely idle and plugged in the way it wants): every page change then
        // has frames of 100-240 ms. The TV's own shell is asked to compile it now, from the profile shipped in the
        // APK (baseline-prof.txt) and what has run so far: once per installed build, a minute after the start.
        // (Not in the play build: Google Play does this at install.)
        if (!com.glasslauncher.tv.data.Store.PLAY) Bg.io("glass-compile") {
            runCatching {
                val pi = packageManager.getPackageInfo(packageName, 0)
                val key = "${BuildConfig.VERSION_CODE}:${pi.lastUpdateTime}"
                val sp = getSharedPreferences("compile_done", MODE_PRIVATE)
                if (sp.getString("build", "") == key) return@runCatching
                kotlinx.coroutines.delay(60_000)
                // (On its own connection: the shared one would hold every other TV command for the tens of seconds the
                // compile takes, Recent apps and Continue Watching from Nuvio Legacy among them.)
                val sb = StringBuilder()
                com.glasslauncher.tv.data.LocalShell.stream(this@GlassApp, "cmd package compile -m speed-profile -f $packageName") { sb.appendLine(it) }
                val out = sb.toString()
                if (out.contains("Success")) { sp.edit().putString("build", key).apply(); com.glasslauncher.tv.data.Glog.i("Compiled after the update") }
                else com.glasslauncher.tv.data.Glog.i("Compiling after the update: ${out.trim().take(80)}")
            }.onFailure { com.glasslauncher.tv.data.Glog.w("Compiling after the update", it) }
        }
        icons.importDropFolder(apps.apps.value.map { it.pkg })
        com.glasslauncher.tv.data.Hue.pins = settings
        ensureHomeService()
        // Decode dock artwork once, off the main thread, so the first frames are instant.
        scope.launch { apps.apps.value.forEach { runCatching { apps.artwork(it) } } }
    }

    /**
     * Android drops a sideloaded app from the enabled accessibility services whenever it is updated.
     * With WRITE_SECURE_SETTINGS (granted once over adb) Glass puts its Home-button service back.
     */
    fun ensureHomeService() {
        if (com.glasslauncher.tv.data.Store.PLAY || !settings.interceptHome) return
        if (checkSelfPermission(android.Manifest.permission.WRITE_SECURE_SETTINGS) != android.content.pm.PackageManager.PERMISSION_GRANTED) {
            com.glasslauncher.tv.data.Bg.io("home-service") { serviceBack() }
            return
        }
        runCatching {
            val me = "$packageName/${HomeKeyService::class.java.name}"
            val cr = contentResolver
            val cur = android.provider.Settings.Secure.getString(cr, android.provider.Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES).orEmpty()
            val parts = cur.split(':').filter { it.isNotBlank() }
            val mine = parts.any { it == me || it == "$packageName/.HomeKeyService" }
            if (!mine) android.provider.Settings.Secure.putString(cr, android.provider.Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES, (parts + me).joinToString(":"))
            android.provider.Settings.Secure.putString(cr, android.provider.Settings.Secure.ACCESSIBILITY_ENABLED, "1")
            // Listed but not running: Android 11 marks the service "crashed" when an update ends the process and never
            // binds it again (seen on the TCL after an install: Bound services {}, the Home button and the widgets over
            // apps gone until it was turned off and on by hand). Still not up 8 s after the start: off, then on again.
            if (mine) android.os.Handler(android.os.Looper.getMainLooper()).postDelayed({
                if (HomeKeyService.instance != null) return@postDelayed
                runCatching {
                    val now = android.provider.Settings.Secure.getString(cr, android.provider.Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES).orEmpty().split(':').filter { it.isNotBlank() }
                    val others = now.filter { it != me && it != "$packageName/.HomeKeyService" }
                    android.provider.Settings.Secure.putString(cr, android.provider.Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES, others.joinToString(":"))
                    android.os.Handler(android.os.Looper.getMainLooper()).postDelayed({
                        runCatching { android.provider.Settings.Secure.putString(cr, android.provider.Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES, (others + me).joinToString(":")) }
                        com.glasslauncher.tv.data.Glog.i("Home button service: not running after the start, turned off and on again")
                    }, 600)
                }.onFailure { com.glasslauncher.tv.data.Glog.w("Home button service restart", it) }
            }, 8_000)
        }
    }

    /**
     * The same where the service was turned on by hand, so Glassio never got that right: holding Home, the remote's own buttons and the alerts over apps were gone without a word (#154). On again
     * through the TV's access, which gives the right too; where there is none, it is said, once a version.
     */
    private suspend fun serviceBack() {
        val sp = getSharedPreferences("glass_home_key", MODE_PRIVATE); val sys = com.glasslauncher.tv.data.SystemSetup
        if (!sp.getBoolean("keys", false) || sys.homeKeyOn(this)) return
        if (com.glasslauncher.tv.data.LocalShell.worked(this) && sys.enableHomeKey(this)) { com.glasslauncher.tv.data.Glog.i("Home button service: it was off, on again through the TV's access"); return }
        if (sp.getInt("told", 0) == BuildConfig.VERSION_CODE) return
        // (Once the home screen itself has been there for a while: after an update the tour stands over it, and at the TV's start Glassio may run long before anybody looks.)
        var there = 0
        while (there < 3) { kotlinx.coroutines.delay(2_000); there = if (KeyHub.homeInFront && !com.glasslauncher.tv.ui.WhatsNew.open.value && !com.glasslauncher.tv.ui.ProfilesUi.open.value) there + 1 else 0 }
        if (sys.homeKeyOn(this)) return
        sp.edit().putInt("told", BuildConfig.VERSION_CODE).apply()
        val tr = com.glasslauncher.tv.data.I18n
        Notice.show(this, Notice.Card("Glassio", tr.tr("The Home button service is off"), tr.tr("Holding Home needs it. Turn it on again in Settings → System"), emptyList(), 15, {
            requestSettings.intValue = com.glasslauncher.tv.ui.CATEGORY_ORDER.indexOf("System"); requestSettingsRev.intValue++
        }), chime = false)
    }
}
