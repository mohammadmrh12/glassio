package com.glasslauncher.tv.data

import com.glasslauncher.tv.GlassApp
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/**
 * Background "Photos": 4K pictures that change by themselves, with where each was taken and who took it.
 *  - Bing: the photo of the day (UHD, 3840 px) from several countries. No account.
 *  - Windows Spotlight: Windows' lock-screen pictures (4K). No account.
 *  - Wikimedia: Wikimedia Commons' featured pictures (chosen by its community) on a subject. No account.
 *  - Paintings: the Cleveland Museum of Art's public-domain paintings. No account.
 *  - Unsplash, Pexels: photographers' pictures on a subject. Each needs its free key.
 *  (Subreddit wallpapers were here until 4.7.3: Reddit lets no app in without an id of its own any more.)
 *  - Mine: the pictures in Glassio's backgrounds folder.
 * Each photo is downloaded before it is shown (the next one is fetched while this one is on screen), and kept on
 * the TV up to a size you choose, so it changes at once and comes back without downloading.
 */
object Photos {
    /** [action] and [link]: from a wallpaper plugin: what it opens for this picture, and the title's page (TMDB). */
    data class Photo(val url: String, val title: String, val credit: String, val action: String = "", val link: String = "")
    private fun line(p: Photo) = listOf(p.url, p.title, p.credit, p.action, p.link).joinToString("\t") { it.replace('\t', ' ') }

    val SOURCES = listOf("bing" to "Bing photo of the day", "spotlight" to "Windows Spotlight (4K)", "commons" to "Wikimedia (featured, 4K)",
        "art" to "Paintings (museum)", "unsplash" to "Unsplash", "pexels" to "Pexels", "pixabay" to "Pixabay", "net" to "Network folders", "mine" to "My pictures", "favs" to "Favourite photos")
    val TOPICS = listOf("nature", "mountains", "forest", "waterfalls", "ocean", "beach", "desert", "snow", "sunset", "night sky", "space", "city", "architecture",
        "aerial", "animals", "flowers", "cars", "gaming", "technology", "neon", "abstract", "minimal")
    /** The subjects Wikimedia has a set of featured pictures for (any other word gave its landscapes): the only ones offered with it. */
    val COMMONS_TOPICS = listOf("nature", "mountains", "forest", "waterfalls", "city", "architecture", "space")
    /** A subject as the lists show it. (Forest is also a colour's name.) */
    fun topicName(w: String): String = w.replaceFirstChar { it.uppercase() }.let { if (it == "Forest") I18n.tr("A forest", it) else I18n.tr(it) }
    /** The sources there are on this TV: the fixed ones and each installed Projectivy wallpaper plugin ([PjPlugins]). */
    fun sources(ctx: android.content.Context): List<Pair<String, String>> = SOURCES.dropLast(2).filter { it.first != "net" || (ctx.applicationContext as GlassApp).settings.netFolders.isNotEmpty() } + PjPlugins.list(ctx).filter { PjPlugins.givesPhotos(ctx, it.key) }.map { it.key to nameOf(ctx, it.key) } + SOURCES.takeLast(2)
    /** A source's name. An app's own wallpapers say so: an icon pack that has some stood here by its name alone (his "why is it here?"). */
    fun nameOf(ctx: android.content.Context, key: String): String = SOURCES.firstOrNull { it.first == key }?.second ?: PjPlugins.nameOf(ctx, key)?.let { I18n.say("{n} (wallpaper plugin)", it) } ?: key
    fun topicsFor(source: String) = if (source == "commons") COMMONS_TOPICS else TOPICS
    /** The source needs a key that isn't set (its name, to say so), or null. */
    fun missingKey(st: com.glasslauncher.tv.data.Settings, source: String): String? = when (source) {
        "unsplash" -> "Unsplash".takeIf { st.unsplashKey.isBlank() }; "pexels" -> "Pexels".takeIf { st.pexelsKey.isBlank() }; "pixabay" -> "Pixabay".takeIf { st.pixabayKey.isBlank() }; else -> null }
    private const val UA = "Glassio/2.0 (Google TV launcher; https://github.com/mohammadmrh12/glassio)"

    /** The photo on screen now: [Photo.url] is the copy on the TV (file://). */
    val current = androidx.compose.runtime.mutableStateOf<Photo?>(null)
    @Volatile var status: String = ""; private set
    @Volatile private var skip = false
    @Volatile private var started = false

    /** ▶: the next photo now. */
    fun next() { skip = true }
    /** ◀: the photo before, now. */
    fun back() { goBack = true; skip = true }
    @Volatile private var goBack = false

    private fun dir(ctx: android.content.Context) = File(ctx.filesDir, "photo-cache").apply { mkdirs() }

    // ── Favourite photos: each a copy of its own (the cache drops old photos, and a source's links change), listed in
    // Settings.photoFavs; *Favourite photos* as the source plays only them.
    private fun favDir(ctx: android.content.Context) = File(ctx.filesDir, "photo-favs").apply { mkdirs() }
    /** The favourites, as photos on the TV (a line whose file is gone is left out). */
    fun favourites(app: GlassApp, prune: Boolean = false): List<Photo> = synchronized(this) {
        val st = app.settings
        val lines = st.photoFavs
        val ok = lines.filter { File(favDir(app), it.substringBefore('\t')).isFile }
        // (A line whose file is gone, a backup restored on another TV, say: dropped, so the list and the files agree;
        // only from the photo thread, never while a screen is drawn. None left while only they play: the source before.)
        if (prune && ok.size != lines.size) { st.photoFavs = ok; if (ok.isEmpty() && st.photoSource == "favs") onlyFavs(st, false) }
        return ok.map { line -> val p = line.split('\t'); Photo("file://" + File(favDir(app), p[0]).absolutePath, p.getOrElse(1) { "" }, p.getOrElse(2) { "" }) }
    }
    /** The favourites there really are (their files on the TV). */
    fun favCount(app: GlassApp): Int = favourites(app).size
    // (A plugin's picture is copied anew under "<address>-<when>": its favourite is known by the address alone.)
    private fun favName(file: File) = file.name.substringBeforeLast('.').replace(Regex("^([0-9a-f]{40})-\\d+$"), "$1") + ".jpg"
    /** [p] (a photo on the TV, file://) is a favourite: one from the cache by its file name, one of the favourites itself. */
    fun isFav(app: GlassApp, p: Photo?): Boolean {
        val f = p?.url?.removePrefix("file://")?.let { File(it) } ?: return false
        return app.settings.photoFavs.any { it.substringBefore('\t') == favName(f) }
    }
    /** [toggleFav] off the main thread (the copy of a 4K photo), [done] on it with the new state. */
    fun toggleFavAsync(app: GlassApp, p: Photo? = current.value, done: (Boolean?) -> Unit) {
        Bg.io("glass-photo-fav") { val r = toggleFav(app, p); android.os.Handler(android.os.Looper.getMainLooper()).post { done(r) } }
    }
    /** The photo on screen becomes a favourite, or stops being one. Returns the new state (null: nothing to keep). Blocking. */
    fun toggleFav(app: GlassApp, p: Photo? = current.value): Boolean? = synchronized(this) { toggleFavLocked(app, p) }
    // (One at a time: two quick presses both copied the photo and listed it twice.)
    private fun toggleFavLocked(app: GlassApp, p: Photo?): Boolean? {
        val src = p?.url?.removePrefix("file://")?.let { File(it) }?.takeIf { it.isFile } ?: return null
        val name = favName(src)
        val st = app.settings
        if (st.photoFavs.any { it.substringBefore('\t') == name }) { removeFav(app, name); return false }
        val to = File(favDir(app), name)
        if (to.absolutePath != src.absolutePath && !runCatching { src.copyTo(to, overwrite = true) }.onFailure { Glog.w("Favourite photo", it) }.isSuccess) return null
        st.photoFavs = st.photoFavs + listOf(name, p.title, p.credit).joinToString("\t") { it.replace('\t', ' ') }
        Glog.i("Photos: favourite added (${st.photoFavs.size})")
        return true
    }
    /** Takes [name] (a favourite's file name) out of the favourites and deletes its copy. */
    fun removeFav(app: GlassApp, name: String) = synchronized(this) { removeFavLocked(app, name) }
    private fun removeFavLocked(app: GlassApp, name: String) {
        val st = app.settings
        st.photoFavs = st.photoFavs.filter { it.substringBefore('\t') != name }
        runCatching { File(favDir(app), name).delete() }
        // (The last one gone while only they play: back to the source before, not an empty background.)
        if (st.photoFavs.isEmpty() && st.photoSource == "favs") onlyFavs(st, false)
        Glog.i("Photos: favourite removed (${app.settings.photoFavs.size})")
    }
    /** The favourite's file name, from its file:// url. */
    fun favNameOf(p: Photo): String = File(p.url.removePrefix("file://")).name
    /** Shows [p] now (a favourite picked from the list). */
    fun showNow(app: GlassApp, p: Photo) {
        current.value = p
        app.settings.photoLast = line(p)
    }
    /** *Only favourites*: the source becomes Favourite photos (on), or the one before it (off). */
    fun onlyFavs(st: Settings, on: Boolean) {
        if (on) { if (st.photoSource != "favs") st.photoSourceWas = st.photoSource; st.photoSource = "favs"; st.bgMode = "photos" }
        else st.photoSource = st.photoSourceWas.takeIf { it.isNotBlank() && it != "favs" } ?: "bing"
    }
    fun cacheUsedMb(ctx: android.content.Context): Long = (dir(ctx).listFiles().orEmpty().sumOf { it.length() } / 1048576)

    fun start(app: GlassApp) {
        if (started) return
        started = true
        // The last photo comes back straight away after a restart (the list is fetched again behind it).
        app.settings.photoLast.split('\t').takeIf { it.size >= 3 && it[0].isNotBlank() }?.let { p ->
            if (!p[0].startsWith("file://") || File(p[0].removePrefix("file://")).isFile) current.value = Photo(p[0], p[1], p[2], p.getOrElse(3) { "" }, p.getOrElse(4) { "" })
        }
        Bg.io("glass-photos") { loop(app) }
    }

    private fun loop(app: GlassApp) {
        var list: List<Photo> = emptyList()
        var order: List<Int> = emptyList()
        var pos = -1
        var listKey = ""
        var listAt = 0L
        var changedAt = System.currentTimeMillis()
        // A source that keeps refusing (HTTP 403 every half minute for hours, #34) is asked less and less often:
        // 30 s, 1, 2, 4 … 30 min. A changed choice asks at once.
        var failWait = 30_000L
        while (true) {
            val st = app.settings
            if (st.bgMode != "photos") { Thread.sleep(2_000); continue }
            val key = keyOf(st)
            val now = System.currentTimeMillis()
            // A setting changed (not just the first list after Glassio started): a photo from the new choice now.
            val changed = key != listKey && listKey.isNotEmpty()
            if (key != listKey || list.isEmpty() || now - listAt > 6 * 3600_000L) {
                status = ""
                val fresh = runCatching { fetch(app) }.onFailure { Glog.w("Photos", it); status = it.message ?: "Couldn't get the photos" }.getOrDefault(emptyList())
                listAt = now
                if (fresh.isEmpty()) {
                    if (status.isBlank()) status = "No photos found"; listKey = key
                    val until = System.currentTimeMillis() + failWait; failWait = (failWait * 2).coerceAtMost(30 * 60_000L)
                    while (System.currentTimeMillis() < until) {
                        Thread.sleep(2_000)
                        val s2 = app.settings
                        if (keyOf(s2) != key) { failWait = 30_000L; break }
                    }
                    continue
                }
                failWait = 30_000L
                list = fresh
                order = if (st.photoShuffle) list.indices.shuffled() else list.indices.toList()
                pos = -1
                listKey = key
                status = "${list.size} photos"
                Glog.i("Photos: ${list.size} from ${st.photoSource}")
            }
            val due = st.photoEvery > 0 && now - changedAt >= st.photoEvery * 1000L
            if (due || skip || changed || current.value == null) {
                skip = false
                val backwards = goBack; goBack = false
                // The next one that is on the TV already, or downloads (a broken link is skipped).
                var shown = false
                for (attempt in 0 until 4) {
                    if (backwards) pos = (pos - 1).mod(order.size.coerceAtLeast(1))
                    else { pos++
                    if (pos >= order.size) { pos = 0; if (st.photoShuffle) order = list.indices.shuffled() } }
                    val p = list[order[pos]]
                    val f = runCatching { local(app, p.url) }.onFailure { Glog.w("Photo download ${com.glasslauncher.tv.net.NetFolders.logName(st, p.url)}", if (com.glasslauncher.tv.net.NetFolders.owns(st, p.url)) Exception(it.javaClass.simpleName) else it) }.getOrNull() ?: continue
                    val onTv = p.copy(url = "file://" + f.absolutePath)
                    current.value = onTv
                    st.photoLast = line(onTv)
                    Glog.i("Photos: ${if (st.photoSource == "net") "a network folder's picture" else p.title.ifBlank { p.url }}")
                    shown = true
                    break
                }
                changedAt = now
                if (shown) {
                    // The following photo is fetched now, so the next change is instant.
                    val following = list[order[(pos + 1) % order.size]]
                    runCatching { local(app, following.url) }.onFailure { Glog.w("Photos: saving the next photo", it) }
                    trim(app)
                }
            }
            Thread.sleep(1_000)
        }
    }

    /** What the list is made from: a change asks for it again (the favourites' count too, while they are the source). */
    private fun keyOf(st: Settings) = listOf(st.photoSource, st.photoTopic, st.unsplashKey.isNotBlank(), st.photoShuffle, st.pexelsKey.isNotBlank(), st.pixabayKey.isNotBlank(),
        if (st.photoSource == "favs") st.photoFavs.size else 0, if (st.photoSource.startsWith(PjPlugins.PREFIX)) PjPlugins.rev.get() else 0, if (st.photoSource == "net") com.glasslauncher.tv.net.NetFolders.rev.get().toString() + st.netFolders.hashCode() else 0).joinToString("|")

    /** The sources whose pictures follow the Subject. */
    val WITH_SUBJECT = setOf("commons", "unsplash", "pexels", "pixabay")
    val SAVER_SECS = listOf(5, 10, 15, 30, 60, 120, 300, 600)
    /** The sources the screensaver can show now: those needing a key or favourites only when there are some. */
    fun forSaverSources(app: GlassApp): List<String> = sources(app).map { it.first }.filter { missingKey(app.settings, it) == null && (it != "favs" || favCount(app) > 0) }
    /** A source whose pictures are files or folders of a TV, with none on this one. */
    fun noneHere(app: GlassApp, source: Any?): Boolean = when (source) {
        "favs" -> favCount(app) == 0; "net" -> app.settings.netFolders.isEmpty()
        "mine" -> com.glasslauncher.tv.ui.CustomBackground.files(app, false).isEmpty(); else -> false
    }
    /** Where the photo screensaver's photos come from: its own choice, else the background's. */
    fun saverSource(st: Settings) = st.saverPhotoSource.ifBlank { st.photoSource }
    /** The photo screensaver's list. Blocking. */
    fun forSaver(app: GlassApp): List<Photo> {
        val src = saverSource(app.settings)
        // (The name of a file of one's own says nothing about the place.)
        val l = fetch(app, src).let { l -> if (src == "mine" || src == "net") l.map { it.copy(title = "") } else l }
        return if (app.settings.photoShuffle) l.shuffled() else l
    }
    /** [p] with its copy on the TV (downloaded when it isn't there yet), for the screensaver. Blocking. */
    fun onTv(app: GlassApp, p: Photo): Photo = p.copy(url = "file://" + local(app, p.url).absolutePath).also { trim(app) }

    /**
     * The screensaver's first photo, on the TV before it starts: the one it got ready last and never showed. (Reading the list and
     * downloading a 4K picture first left the screen black for seconds, his report.) It counts for the source it came from only.
     */
    private fun firstSp(app: GlassApp) = app.getSharedPreferences("photo_saver", android.content.Context.MODE_PRIVATE)
    fun saverFirst(app: GlassApp): Photo? = firstSp(app).let { sp -> if (sp.getString("src", "") != saverSource(app.settings)) null else sp.getString("photo", "").orEmpty().split('\t') }
        ?.takeIf { it.size >= 5 && File(it[0].removePrefix("file://")).isFile }?.let { Photo(it[0], it[1], it[2], it[3], it[4]) }
    fun keepFirst(app: GlassApp, src: String, p: Photo) { firstSp(app).edit().putString("src", src).putString("photo", line(p)).apply() }
    @Volatile private var firstTried = ""; @Volatile private var firstAgain = Long.MAX_VALUE
    /** Called now and then while Glassio is idle: with the photo screensaver on and no first photo yet (or of another source), one is got. None to get, or no internet: again in ten minutes. */
    fun readyFirst(app: GlassApp) {
        val src = saverSource(app.settings)
        if (app.settings.saverMode != "photos" || firstTried == src && android.os.SystemClock.elapsedRealtime() < firstAgain) return
        firstTried = src; firstAgain = Long.MAX_VALUE
        Bg.io("saver-first") { runCatching { if (saverFirst(app) == null) keepFirst(app, src, onTv(app, forSaver(app).first())) }
            // (Only what kind of error: its words can name a network folder's server.)
            .onFailure { firstAgain = android.os.SystemClock.elapsedRealtime() + 600_000; Glog.i("Photo screensaver: no first photo yet (${it.javaClass.simpleName})") } }
    }
    /** [here] is the TV's copy of [p] (its name is made from the address it came from). */
    fun isCopy(here: Photo, p: Photo): Boolean = here.url == p.url || File(here.url).name.startsWith(nameOf(p.url))
    private fun nameOf(url: String) = java.security.MessageDigest.getInstance("SHA-1").digest(url.toByteArray()).joinToString("") { "%02x".format(it) }

    private val files = Any()
    /** The photo as a file on the TV: kept ones at once, others downloaded first (whole, then shown). One at a time: the
     *  background and the screensaver may want the same one. */
    private fun local(app: GlassApp, url: String): File = if (url.startsWith("file://")) download(app, url) else synchronized(files) { download(app, url) }
    private fun download(app: GlassApp, url: String): File {
        if (url.startsWith("file://")) return File(url.removePrefix("file://")).also { check(it.isFile) { "missing" } }
        val name = nameOf(url) + ".jpg"
        val http = File(dir(app), name)
        // (A plugin's own address may stand for another picture later, "the current one": its copy is used for ten minutes.)
        // (A plugin's plain colour: a small picture of it, made once.)
        if (url.startsWith("color:")) {
            if (http.length() > 0) return http
            val c = runCatching { android.graphics.Color.parseColor(url.removePrefix("color:").let { t -> if (t.matches(Regex("[0-9a-fA-F]{6,8}"))) "#$t" else t }) }
                .getOrElse { url.removePrefix("color:").toLongOrNull()?.toInt() ?: error("not a colour") }
            val b = android.graphics.Bitmap.createBitmap(64, 36, android.graphics.Bitmap.Config.ARGB_8888)
            try { b.eraseColor(c or 0xFF000000.toInt()); http.outputStream().use { b.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) } } finally { b.recycle() }
            return http
        }
        val plugin = !url.startsWith("http")
        if (!plugin && http.length() > 0) { http.setLastModified(System.currentTimeMillis()); return http }
        // (Each copy of a plugin's picture has a name of its own, "<address>-<when>": the same name with another picture in
        // it would never show, the page and its glass are kept by the file's name.)
        val stem = name.removeSuffix(".jpg")
        val copies = if (!plugin) emptyList() else dir(app).listFiles { x -> x.name.startsWith("$stem-") && x.name.endsWith(".jpg") }?.sortedByDescending { it.lastModified() }.orEmpty()
        if (plugin) copies.firstOrNull()?.let { if (it.length() > 0 && System.currentTimeMillis() - it.lastModified() < 600_000) return it }
        val f = if (plugin) File(dir(app), "$stem-${System.currentTimeMillis() / 1000}.jpg") else http
        val part = File(f.path + ".part")
        // (A plugin's picture: a file it serves itself, or one of its own drawables. Another app's file: 40 MB and 30
        // seconds at most, so one that never ends can't fill the TV or hold the photos up.)
        if (plugin) {
            try {
                PjPlugins.timed(30) {
                    val inp = app.contentResolver.openInputStream(android.net.Uri.parse(url)) ?: error("the plugin gave no file")
                    inp.use { i -> part.outputStream().use { o ->
                        val buf = ByteArray(1 shl 16); var all = 0L
                        while (true) { val n = i.read(buf); if (n < 0) break; all += n; check(all <= 40L * 1024 * 1024) { "too large" }; o.write(buf, 0, n); if (Thread.interrupted()) error("stopped") }
                    } }
                }
            } catch (e: Throwable) { part.delete(); copies.firstOrNull()?.let { if (it.length() > 0) return it }; throw e }
            check(part.length() > 2_000) { part.delete(); "not a picture" }
            // (The copies before this one go, but for the newest: it may be the picture on screen now.)
            copies.drop(1).forEach { it.delete() }
            check(part.renameTo(f)) { "couldn't save it" }
            return f
        }
        // (A network folder's picture: Home Assistant's signed address asked for now, a WebDAV folder's name and password sent
        // to its own host only.)
        val net = com.glasslauncher.tv.net.NetFolders.headers(app.settings, url)
        var u = URL(com.glasslauncher.tv.net.NetFolders.resolve(app, url)); val first = Triple(u.protocol, u.host, u.port)
        repeat(5) {
            val c = u.openConnection() as HttpURLConnection
            c.instanceFollowRedirects = false; c.connectTimeout = 10_000; c.readTimeout = 30_000
            c.setRequestProperty("User-Agent", UA)
            if (Triple(u.protocol, u.host, u.port) == first) net.forEach { (k, v) -> c.setRequestProperty(k, v) }
            try {
                val code = c.responseCode
                if (code in 300..399) { u = URL(u, c.getHeaderField("Location")); return@repeat }
                check(code == 200) { "HTTP $code" }
                c.inputStream.use { inp -> part.outputStream().use { inp.copyTo(it, 1 shl 16) } }
            } finally { c.disconnect() }
            check(part.length() > 10_000) { "not a picture" }
            check(part.renameTo(f)) { "couldn't save it" }
            return f
        }
        error("too many redirects")
    }

    /** The oldest photos go once the chosen size is passed (the one on screen and the next one stay). */
    private fun trim(app: GlassApp) {
        val max = app.settings.photoCacheMb * 1048576L
        val keep = setOfNotNull(current.value?.url?.removePrefix("file://"))
        val files = dir(app).listFiles().orEmpty().filter { it.isFile }.sortedBy { it.lastModified() }
        var total = files.sumOf { it.length() }
        for (f in files) {
            if (total <= max) break
            if (f.absolutePath in keep) continue
            total -= f.length(); f.delete()
        }
    }

    private fun enc(s: String) = URLEncoder.encode(s, "UTF-8")

    private fun get(url: String): String {
        val c = URL(url).openConnection() as HttpURLConnection
        c.connectTimeout = 10_000; c.readTimeout = 20_000
        c.setRequestProperty("User-Agent", UA); c.setRequestProperty("Accept", "application/json")
        try {
            check(c.responseCode in 200..299) { "HTTP ${c.responseCode}" }
            return c.inputStream.bufferedReader().use { it.readText() }
        } finally { c.disconnect() }
    }

    private fun fetch(app: GlassApp, source: String = app.settings.photoSource): List<Photo> {
        val st = app.settings
        return when (source) {
            "net" -> com.glasslauncher.tv.net.NetFolders.photos(app)
            "mine" -> com.glasslauncher.tv.ui.CustomBackground.files(app, false)
                .map { Photo("file://" + it.absolutePath, it.nameWithoutExtension.replace('_', ' ').replace('-', ' '), "") }
                .also { if (it.isEmpty()) error("No pictures in the backgrounds folder yet") }
            "favs" -> favourites(app, prune = true).also { if (it.isEmpty()) error("No favourite photos yet: while a photo shows, ♥ it from the menu's Background page") }
            "commons", "wallhaven" -> commons(st.photoTopic)
            "unsplash" -> unsplash(app, st.photoTopic, st.unsplashKey)
            "spotlight" -> spotlight()
            "art" -> paintings(app)
            "pexels" -> pexels(app, st.photoTopic, st.pexelsKey)
            "pixabay" -> pixabay(app, st.photoTopic, st.pixabayKey)
            // (A plugin that isn't on this TV, its key come by a sync or a backup: Bing's pictures, the setting left as it is.)
            else -> if (source.startsWith(PjPlugins.PREFIX) && PjPlugins.byKey(app, source) != null) PjPlugins.photos(app, source) else bing(app)
        }
    }

    /** Bing's photo of the day for the last week, from several countries (each has its own), in 4K. */
    private fun bing(app: GlassApp): List<Photo> {
        val out = LinkedHashMap<String, Photo>()
        for (mkt in listOf("en-US", "en-GB", "de-DE", "fr-FR", "ja-JP", "en-AU", "en-CA", "it-IT", "es-ES", "zh-CN")) for (idx in listOf(0, 7)) runCatching {
            val j = app.http.json("https://www.bing.com/HPImageArchive.aspx?format=js&idx=$idx&n=8&mkt=$mkt", 6 * 3600_000L)
            val arr = j.optJSONArray("images") ?: JSONArray()
            for (k in 0 until arr.length()) {
                val o = arr.optJSONObject(k) ?: continue
                val base = o.optString("urlbase").takeIf { it.isNotBlank() } ?: continue
                // The same photo has a different name per country (OHR.Name_EN-US…): one of each.
                val id = base.substringAfter("OHR.").substringBefore('_')
                if (id in out) continue
                val copy = o.optString("copyright")
                val place = copy.substringBefore(" (©").trim().ifBlank { o.optString("title") }
                val by = copy.substringAfter("(©", "").substringBeforeLast(')').trim()
                out[id] = Photo("https://www.bing.com${base}_UHD.jpg", place, if (by.isNotBlank()) "© $by" else "Bing")
            }
        }
        if (out.isEmpty()) error("Bing didn't answer")
        return out.values.toList()
    }

    /** Wikimedia Commons' featured pictures on [topic], landscape and at least 2400 px wide, at 3840 px. */
    private fun commons(topic: String): List<Photo> {
        val cat = when (topic) {
            "mountains" -> "Featured_pictures_of_mountains"; "forest" -> "Featured_pictures_of_forests"
            "waterfalls" -> "Featured_pictures_of_waterfalls"; "city" -> "Featured_pictures_of_cityscapes"
            "architecture" -> "Featured_pictures_of_architecture"; "space" -> "Featured_pictures_of_astronomy"
            else -> "Featured_pictures_of_landscapes"
        }
        val out = ArrayList<Photo>()
        var cont = ""
        for (page in 0 until 4) {
            val j = JSONObject(get("https://commons.wikimedia.org/w/api.php?action=query&format=json&generator=categorymembers&gcmtitle=Category:$cat" +
                "&gcmtype=file&gcmlimit=50&prop=imageinfo&iiprop=url%7Csize%7Cextmetadata&iiurlwidth=3840&iiextmetadatafilter=ObjectName%7CArtist" + cont))
            val pages = j.optJSONObject("query")?.optJSONObject("pages") ?: break
            for (k in pages.keys()) {
                val ii = pages.optJSONObject(k)?.optJSONArray("imageinfo")?.optJSONObject(0) ?: continue
                val w = ii.optInt("width"); val h = ii.optInt("height")
                if (w < 2400 || w < h * 1.3f) continue
                val url = ii.optString("thumburl").takeIf { it.startsWith("http") && w > 3840 } ?: ii.optString("url").takeIf { it.startsWith("http") } ?: continue
                val meta = ii.optJSONObject("extmetadata")
                fun m(n: String) = meta?.optJSONObject(n)?.optString("value").orEmpty().replace(Regex("<[^>]*>"), "").replace("&amp;", "&").trim()
                val title = m("ObjectName").ifBlank { pages.optJSONObject(k)?.optString("title").orEmpty().removePrefix("File:").substringBeforeLast('.') }
                val who = m("Artist").lines().firstOrNull().orEmpty().take(60)
                out += Photo(url, title.replace('_', ' ').take(90), if (who.isNotBlank()) "© $who · Wikimedia Commons" else "Wikimedia Commons")
            }
            cont = j.optJSONObject("continue")?.optString("gcmcontinue")?.takeIf { it.isNotBlank() }?.let { "&gcmcontinue=" + enc(it) } ?: break
        }
        if (out.isEmpty()) error("Wikimedia found nothing for \"$topic\"")
        return out
    }

    /**
     * Windows Spotlight: the lock-screen pictures of Windows (landscapes and wildlife from around the world, 3840×2160),
     * a few from each of several countries. No account. Each comes with its title and who took it.
     */
    private fun spotlight(): List<Photo> {
        val out = LinkedHashMap<String, Photo>()
        // (Each call gives four at random: twice per country, the same picture once.)
        for ((country, locale) in listOf("US" to "en-US", "GB" to "en-GB", "DE" to "de-DE", "FR" to "fr-FR", "JP" to "ja-JP", "AU" to "en-AU", "CA" to "en-CA", "IN" to "en-IN")) repeat(2) {
            runCatching {
                val items = JSONObject(get("https://fd.api.iris.microsoft.com/v4/api/selection?placement=88000820&bcnt=4&country=$country&locale=$locale&fmt=json"))
                    .optJSONObject("batchrsp")?.optJSONArray("items") ?: JSONArray()
                for (k in 0 until items.length()) {
                    val ad = JSONObject(items.optJSONObject(k)?.optString("item").orEmpty()).optJSONObject("ad") ?: continue
                    val url = ad.optJSONObject("landscapeImage")?.optString("asset")?.takeIf { it.startsWith("https://") } ?: continue
                    if (url in out) continue
                    out[url] = Photo(url, ad.optString("title").take(90), ad.optString("copyright").trim().take(80).ifBlank { "Windows Spotlight" })
                }
            }
        }
        if (out.isEmpty()) error("Windows Spotlight didn't answer")
        return out.values.toList()
    }

    /**
     * Paintings: the Cleveland Museum of Art's open-access collection (public domain, CC0), the landscape-shaped ones,
     * at 3400 px. No account. Each with its title, its painter and its year.
     */
    private fun paintings(app: GlassApp): List<Photo> {
        val out = ArrayList<Photo>()
        for (skip in listOf(0, 200, 400, 600, 800)) runCatching {
            val data = app.http.json("https://openaccess-api.clevelandart.org/api/artworks/?cc0=1&has_image=1&type=Painting&limit=200&skip=$skip" +
                "&fields=title,creators,creation_date,images", 7L * 24 * 3600_000L).optJSONArray("data") ?: JSONArray()
            for (k in 0 until data.length()) {
                val o = data.optJSONObject(k) ?: continue
                val pic = o.optJSONObject("images")?.optJSONObject("print") ?: continue
                val w = pic.optString("width").toIntOrNull() ?: pic.optInt("width"); val h = pic.optString("height").toIntOrNull() ?: pic.optInt("height")
                if (w < 2400 || w < h * 1.25f) continue
                val url = pic.optString("url").takeIf { it.startsWith("https://") } ?: continue
                // "Robert S. Duncanson (American, 1821–1872)" → the name.
                val who = o.optJSONArray("creators")?.optJSONObject(0)?.optString("description").orEmpty().substringBefore(" (").trim()
                val year = o.optString("creation_date").takeIf { it.isNotBlank() && it != "null" }.orEmpty()
                out += Photo(url, o.optString("title").take(90), listOf(who, year).filter { it.isNotBlank() }.joinToString(", ").ifBlank { "Painting" }.take(70) + " · Cleveland Museum of Art")
            }
        }.onFailure { Glog.w("Paintings (from $skip)", it) }
        if (out.isEmpty()) error("The museum didn't answer")
        return out
    }

    /**
     * Pixabay: landscape photos on [topic] with your own Pixabay key (the same one as its videos), the editors' picks
     * first. Its API gives an ordinary key pictures of 1280 px at most (the larger ones only to an approved account):
     * softer than the other sources on a 4K screen, said so where it is chosen.
     */
    private fun pixabay(app: GlassApp, topic: String, key: String): List<Photo> {
        require(key.isNotBlank()) { "Pixabay needs a free key (pixabay.com/api/docs): add it in Settings" }
        val arr = runCatching { app.http.json("https://pixabay.com/api/?key=${enc(key)}&q=${enc(topic)}&image_type=photo&orientation=horizontal&min_width=1920&safesearch=true&order=popular&per_page=150", 24 * 3600_000L) }
            // (Never the error's own words: they could carry the address asked, and the key is in it.)
            .getOrElse { error("Pixabay didn't answer") }.optJSONArray("hits") ?: JSONArray()
        val out = ArrayList<Photo>()
        for (k in 0 until arr.length()) {
            val o = arr.optJSONObject(k) ?: continue
            if (o.optInt("imageWidth") < o.optInt("imageHeight") * 1.25f) continue
            val src = (o.optString("fullHDURL").takeIf { it.startsWith("https://") } ?: o.optString("largeImageURL").takeIf { it.startsWith("https://") }) ?: continue
            val who = o.optString("user")
            out += Photo(src, o.optString("tags").split(',').map { it.trim() }.filter { it.isNotBlank() }.take(2).joinToString(", ").ifBlank { topic }.replaceFirstChar { it.uppercase() }.take(80),
                if (who.isNotBlank()) "Photo: $who · Pixabay" else "Pixabay")
        }
        if (out.isEmpty()) error("Pixabay found nothing for \"$topic\"")
        return out
    }

    /** Pexels: 80 landscape photos on [topic] at 4K, with your own Pexels key (the same one as its videos). */
    private fun pexels(app: GlassApp, topic: String, key: String): List<Photo> {
        require(key.isNotBlank()) { "Pexels needs a free key (pexels.com/api): add it in Settings" }
        val arr = app.http.json("https://api.pexels.com/v1/search?query=${enc(topic)}&orientation=landscape&size=large&per_page=80", 6 * 3600_000L, key = key).optJSONArray("photos") ?: JSONArray()
        val out = ArrayList<Photo>()
        for (k in 0 until arr.length()) {
            val o = arr.optJSONObject(k) ?: continue
            if (o.optInt("width") < 2400 || o.optInt("width") < o.optInt("height") * 1.25f) continue
            val src = o.optJSONObject("src")?.optString("original")?.takeIf { it.startsWith("https://") } ?: continue
            val who = o.optString("photographer")
            out += Photo("$src?auto=compress&cs=tinysrgb&w=3840", o.optString("alt").ifBlank { topic }.replaceFirstChar { it.uppercase() }.take(80),
                if (who.isNotBlank()) "Photo: $who · Pexels" else "Pexels")
        }
        if (out.isEmpty()) error("Pexels found nothing for \"$topic\"")
        return out
    }

    /** Unsplash: 30 landscape photos on [topic] at 4K, with the place and the photographer. */
    private fun unsplash(app: GlassApp, topic: String, key: String): List<Photo> {
        require(key.isNotBlank()) { "Unsplash needs a free Access Key (unsplash.com/developers): add it in Settings" }
        val arr = JSONArray(app.http.text("https://api.unsplash.com/photos/random?count=30&orientation=landscape&content_filter=high&query=${enc(topic)}&client_id=${enc(key)}", 3 * 3600_000L))
        val out = ArrayList<Photo>()
        for (k in 0 until arr.length()) {
            val o = arr.optJSONObject(k) ?: continue
            val raw = o.optJSONObject("urls")?.optString("raw")?.takeIf { it.startsWith("http") } ?: continue
            val place = o.optJSONObject("location")?.let { l -> l.optString("name").takeIf { it.isNotBlank() && it != "null" } }
            val what = o.optString("description").takeIf { it.isNotBlank() && it != "null" } ?: o.optString("alt_description").takeIf { it.isNotBlank() && it != "null" }
            val who = o.optJSONObject("user")?.optString("name").orEmpty()
            out += Photo("$raw&w=3840&fm=jpg&q=82", (place ?: what ?: topic).replaceFirstChar { it.uppercase() }.take(80),
                if (who.isNotBlank()) "Photo: $who · Unsplash" else "Unsplash")
        }
        if (out.isEmpty()) error("Unsplash found nothing for \"$topic\"")
        return out
    }
}
