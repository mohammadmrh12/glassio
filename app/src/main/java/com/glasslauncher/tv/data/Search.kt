package com.glasslauncher.tv.data

import android.content.Context
import com.glasslauncher.tv.GlassApp
import android.content.Intent
import android.net.Uri
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/**
 * Search (Settings → Continue Watching & Library → Search, off by default): films and series by name, and for the
 * one chosen the places it can be opened in: the streaming services' apps that have it (JustWatch), the Nuvio apps
 * and Stremio.
 *
 * Glassio plays nothing itself. A Nuvio app opens the title (or starts it, where the app can) and picks its source
 * by its own settings. Stremio is the one app that takes one exact source from outside, so for it Glassio can read
 * the add-ons' sources, sort them by the rules set here and hand the chosen one over.
 */
object Search {
    private const val CINEMETA = "https://v3-cinemeta.strem.io"
    const val CINEMETA_MANIFEST = "$CINEMETA/manifest.json"

    private fun enc(s: String) = URLEncoder.encode(s, "UTF-8").replace("+", "%20")

    // ---- Titles ----

    /**
     * Films and series called something like [query]. Blocking.
     * With a TMDB token: TMDB's search (the better one: it finds a title by part of its name, in any language, the
     * best known first); its titles carry TMDB's number until one is opened ([resolve]). Without a token, or when
     * TMDB doesn't answer: Cinemeta (no key, IMDb ids at once), films and series in turn.
     */
    fun titles(http: Http, s: Settings, query: String, page: Int = 1): List<HeroItem> {
        val q = query.trim()
        if (q.length < 2) return emptyList()
        // (Every source failing is said so, by an error: "nothing found" is for a search that was answered.)
        var lastError: Throwable? = null
        var answered = false
        if (s.tmdbToken.isNotBlank()) runCatching { tmdb(http, s, q, page) }.onFailure { lastError = it; Glog.w("Search: TMDB", it) }.onSuccess { answered = true }
            .getOrNull()?.takeIf { it.isNotEmpty() }?.let { return withPictures(it) }
        // (Cinemeta's search has one page: nothing more after it.)
        if (page > 1) return emptyList()
        fun of(type: String): List<HeroItem> {
            val metas = http.json("$CINEMETA/catalog/$type/top/search=${enc(q)}.json", 6L * 3600 * 1000).optJSONArray("metas") ?: return emptyList()
            return (0 until metas.length()).mapNotNull { i ->
                val m = metas.optJSONObject(i) ?: return@mapNotNull null
                val id = m.optString("imdb_id").ifBlank { m.optString("id") }
                if (!id.startsWith("tt") || m.optString("name").isBlank()) return@mapNotNull null
                HeroItem("$type:$id", id, type, m.optString("name"), m.optString("poster"), m.optString("background"), m.optString("logo"),
                    "", m.optString("imdbRating").takeIf { r -> r.toDoubleOrNull()?.let { it > 0 } == true }.orEmpty(), m.optString("releaseInfo").ifBlank { m.optString("year") }, emptyList(), "")
            }
        }
        val movies = if (s.searchMovies) runCatching { of("movie") }.onFailure { lastError = it; Glog.w("Search: films", it) }.onSuccess { answered = true }.getOrDefault(emptyList()) else emptyList()
        val series = if (s.searchSeries) runCatching { of("series") }.onFailure { lastError = it; Glog.w("Search: series", it) }.onSuccess { answered = true }.getOrDefault(emptyList()) else emptyList()
        if (!answered) lastError?.let { throw it }
        return withPictures(mix(movies, series))
    }

    /**
     * Only titles that have a poster, as long as some do: one without is nearly always a title nobody can open
     * anywhere (a short, a title only announced), and it showed as a grey card with its name. When none has one, all stay.
     */
    fun withPictures(all: List<HeroItem>): List<HeroItem> = all.filter { it.poster.isNotBlank() }.ifEmpty { all }

    /** What is popular this week (TMDB, so only with a token), for the page before anything is typed. Blocking. */
    fun trending(http: Http, s: Settings, page: Int = 1): List<HeroItem> = if (s.tmdbToken.isBlank()) emptyList() else
        withPictures(tmdb(http, s, null, page))

    private fun tmdb(http: Http, s: Settings, q: String?, page: Int = 1): List<HeroItem> {
        val url = if (q == null) "https://api.themoviedb.org/3/trending/all/week?page=$page" else "https://api.themoviedb.org/3/search/multi?query=${enc(q)}&include_adult=false&page=$page"
        val res = http.json(url, 6L * 3600 * 1000, s.tmdbToken).optJSONArray("results")
            ?: return emptyList()
        return (0 until res.length()).mapNotNull { i ->
            val m = res.optJSONObject(i) ?: return@mapNotNull null
            val type = when (m.optString("media_type")) { "movie" -> "movie"; "tv" -> "series"; else -> return@mapNotNull null }
            if ((type == "movie" && !s.searchMovies) || (type == "series" && !s.searchSeries)) return@mapNotNull null
            val name = m.optString("title").ifBlank { m.optString("name") }
            val id = m.optInt("id", 0)
            if (name.isBlank() || id == 0) return@mapNotNull null
            fun pic(k: String, size: String) = m.optString(k).takeIf { it.startsWith("/") }?.let { "https://image.tmdb.org/t/p/$size$it" }.orEmpty()
            HeroItem("$type:tmdb:$id", "tmdb:$id", type, name, pic("poster_path", "w342"), pic("backdrop_path", "w1280"), "",
                "", m.optDouble("vote_average", 0.0).takeIf { it > 0 && m.optInt("vote_count", 0) >= 5 }?.let { "%.1f".format(java.util.Locale.US, it) }.orEmpty(), m.optString("release_date").ifBlank { m.optString("first_air_date") }.take(4), emptyList(), "")
        }
    }

    /**
     * The title with its IMDb id (the apps and the add-ons go by it): a title found by TMDB carries TMDB's number
     * until now. Blocking. Null: TMDB has no IMDb id for it; an error: TMDB didn't answer.
     */
    fun resolve(http: Http, s: Settings, item: HeroItem): HeroItem? {
        if (!item.id.startsWith("tmdb:")) return item
        val kind = if (item.type == "movie") "movie" else "tv"
        val imdb = runCatching { http.json("https://api.themoviedb.org/3/$kind/${item.id.removePrefix("tmdb:")}/external_ids", 90L * 24 * 3600 * 1000, s.tmdbToken).optString("imdb_id") }
            .onFailure { Glog.w("Search: the title's IMDb id", it) }.getOrThrow()
        return if (imdb.startsWith("tt")) item.copy(key = "${item.type}:$imdb", id = imdb) else null
    }

    /** One from each list in turn: the best match of either kind comes first. */
    fun <T> mix(a: List<T>, b: List<T>): List<T> {
        val out = ArrayList<T>(a.size + b.size)
        for (i in 0 until maxOf(a.size, b.size)) { a.getOrNull(i)?.let(out::add); b.getOrNull(i)?.let(out::add) }
        return out
    }

    // ---- The words searched before ----

    fun remember(s: Settings, query: String) {
        val q = query.trim()
        if (!s.searchRecent || q.length < 2) return
        s.searchHistory = (listOf(q) + s.searchHistory.filterNot { it.equals(q, true) }).take(8)
    }

    // ---- Where a title can be opened ----

    /** [key]: a service's package, or NuvioLaunch's key of a Nuvio app / Stremio. [sources]: Stremio, and it lists its sources here. */
    class Place(val key: String, val label: String, val service: Boolean, val sources: Boolean = false, val open: () -> Unit)

    /** The Nuvio apps and Stremio that are installed and not left out, in NuvioLaunch's order. */
    fun players(ctx: Context, s: Settings): List<Pair<String, String>> =
        if (!s.searchPlayers) emptyList() else NuvioLaunch.installedTargets(ctx).filter { it.first !in s.searchPlayersOff }

    /** The services' apps a title can be asked for: installed and not left out. */
    fun services(ctx: Context, s: Settings): Set<String> =
        if (!s.searchServices) emptySet() else PlatformLinks.installed(ctx) - s.searchServicesOff.toSet()

    /**
     * The places for [item], services first (they are where it is really on), then the Nuvio apps, then Stremio.
     * Blocking: the services are asked for (JustWatch), a second or two at most. [onSources]: in which of the Stremio apps.
     */
    fun places(ctx: Context, s: Settings, item: HeroItem, onSources: (HeroItem, String) -> Unit): List<Place> {
        val out = ArrayList<Place>()
        // Your Jellyfin server when it has the title (#27): its page in the Jellyfin app, always first (the file
        // is yours, whatever the order of the others).
        val mine = NuvioLaunch.jellyfin?.takeIf { s.searchJellyfin && it.connected && Jellyfin.installed(ctx) }?.let { jf ->
            val id = if (item.id.startsWith("jf:")) item.id.removePrefix("jf:") else runCatching { jf.find(item.id)?.id }.getOrNull()
            id?.let { Place("jellyfin", "Jellyfin", service = true) { Jellyfin.open(ctx, it) } }
        }
        val apps = services(ctx, s)
        if (apps.isNotEmpty()) for (l in PlatformLinks.offers(ctx, s, item)) {
            if (l.pkg !in apps) continue
            out += Place(l.pkg, appLabel(ctx, l.pkg), service = true) {
                runCatching { ctx.startActivity(PlatformLinks.intent(l).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.onFailure { Glog.w("Search: open ${l.pkg}", it) }
            }
        }
        val served = out.size
        for ((t, name) in players(ctx, s)) {
            // (Not in the Play build: there Stremio only opens its own page for the title.)
            val listed = (t == "stremio" || t == "origin") && !Store.PLAY && s.stremioSources != "page" && item.type.equals("movie", true)
            out += Place(t, name, service = false, sources = listed && s.stremioSources == "list") {
                if (listed) onSources(item, t) else if (t != "stremio" && (t != "origin" || Store.PLAY) && s.searchNuvioPlay) NuvioLaunch.play(ctx, t, item) else NuvioLaunch.openIn(ctx, t, item)
            }
        }
        // (Settings → Search → Order: the Nuvio apps and Stremio before the services.)
        return listOfNotNull(mine) + (if (s.searchOrder == "players") out.drop(served) + out.take(served) else out)
    }

    fun appLabel(ctx: Context, pkg: String): String = runCatching {
        ctx.packageManager.getApplicationLabel(ctx.packageManager.getApplicationInfo(pkg, 0)).toString()
    }.getOrDefault(pkg)

    // ---- Which of the services' apps on this TV have a title (*Only on my services*) ----

    private val onMem = java.util.concurrent.ConcurrentHashMap<String, List<String>>()

    /** What is already known for [item] (null: not asked yet). */
    fun watchOnKnown(s: Settings, item: HeroItem): List<String>? = onMem[Region.of(s) + ":" + item.key]

    /**
     * The services' apps on this TV that have [item] now, in the country: TMDB's own list for a title found by
     * TMDB (one request, kept a month), else JustWatch's offers. Blocking. Empty: none, or nothing answered.
     */
    fun watchOn(ctx: Context, http: Http, s: Settings, item: HeroItem): List<String> {
        val apps = services(ctx, s)
        if (apps.isEmpty()) return emptyList()
        val key = Region.of(s) + ":" + item.key
        onMem[key]?.let { return it }
        val got: List<String>? = if (item.id.startsWith("tmdb:") && s.tmdbToken.isNotBlank()) runCatching {
            val kind = if (item.type == "movie") "movie" else "tv"
            val r = http.json("https://api.themoviedb.org/3/$kind/${item.id.removePrefix("tmdb:")}/watch/providers", 30L * 24 * 3600 * 1000, s.tmdbToken)
                .optJSONObject("results")?.optJSONObject(Region.of(s).uppercase())
            val names = ArrayList<String>()
            for (k in listOf("flatrate", "free", "ads")) r?.optJSONArray(k)?.let { a -> for (i in 0 until a.length()) a.optJSONObject(i)?.optString("provider_name")?.let(names::add) }
            names.mapNotNull { NuvioLaunch.platformPackage(it) }.distinct().filter { it in apps }
        }.onFailure { Glog.w("Search: where a title is", it) }.getOrNull()
        // (Only a real answer is kept: JustWatch off, resting or failing is "not known", not "on nothing".)
        else if (item.id.startsWith("tt")) PlatformLinks.offersOrNull(ctx, s, item)?.map { it.pkg }?.distinct()?.filter { it in apps }
        else null
        return (got ?: emptyList()).also { if (got != null) onMem[key] = it }
    }

    /** A title's key for telling two lists' titles apart by name: its kind and its name without signs or case. */
    fun nameKey(type: String, name: String) = (if (type.equals("movie", true)) "m:" else "s:") + name.lowercase().filter { it.isLetterOrDigit() }

    // ---- Videos and songs ----

    /** SmartTube's builds and YouTube's own TV app, in the order "auto" tries them. */
    val YOUTUBE_APPS = listOf("org.smarttube.stable", "org.smarttube.beta", "com.teamsmart.videomanager.tv", "com.liskovsoft.smarttubetv.beta", "org.cygnusx1.electriceel.stable", "org.cygnusx1.electriceel.beta", "com.google.android.youtube.tv")
    const val SPOTIFY = "com.spotify.tv.android"
    const val SOUNDCLOUD = "com.soundcloud.android"

    /** The app a YouTube video opens in: the one chosen when it is installed, else the first of [youtubeApps]. */
    fun youtubeApp(ctx: Context, s: Settings): String? =
        s.searchYoutubeApp.takeIf { it != "auto" && NuvioLaunch.installed(ctx, it) } ?: youtubeApps(ctx).firstOrNull()

    /**
     * The installed apps a YouTube video can open in: the known ones first ([YOUTUBE_APPS]), then any other app that
     * opens YouTube's links itself (a SmartTube fork like Electric Eel, #51), browsers left out (they open any link).
     */
    fun youtubeApps(ctx: Context): List<String> {
        val pm = ctx.packageManager
        fun handlers(url: String) = runCatching { pm.queryIntentActivities(Intent(Intent.ACTION_VIEW, Uri.parse(url)), 0).map { it.activityInfo.packageName } }.getOrDefault(emptyList()).toSet()
        val browsers = handlers("https://example.com/")
        val others = (handlers("https://www.youtube.com/watch?v=dQw4w9WgXcQ") + handlers("https://youtu.be/dQw4w9WgXcQ"))
            .filter { it !in browsers && it != ctx.packageName }
        return (YOUTUBE_APPS.filter { NuvioLaunch.installed(ctx, it) } + others.sorted()).distinct()
    }

    fun musicApp(ctx: Context, s: Settings, key: String, pkg: String) = s.searchMusic && key !in s.searchMusicOff && NuvioLaunch.installed(ctx, pkg)

    /**
     * Opens a video's or a song's own page in [pkg] (YouTube's apps and SoundCloud start it at once).
     * Each press is its own request (the identifier): a link equal to the one the app's task was first opened
     * with only brought that task to the front, the app never got the link and the song did not start (seen with
     * SoundCloud: the second press on a song showed its player on another, paused). Android 10 and later.
     */
    fun openClip(ctx: Context, pkg: String, url: String): Boolean = runCatching {
        val i = Intent(Intent.ACTION_VIEW, Uri.parse(url)).setPackage(pkg).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (android.os.Build.VERSION.SDK_INT >= 29) i.identifier = "glassio-" + android.os.SystemClock.uptimeMillis()
        ctx.startActivity(Channels.account(Settings(ctx), pkg, i))
    }.onFailure { Glog.w("Search: open in $pkg", it) }.isSuccess

    /**
     * A song: its link starts it in [pkg], and with [stay] Glassio comes back to the front as soon as the app
     * reports it playing, so the song plays under the search. Seen on the Streamer with SoundCloud:
     * - Glassio can't return any sooner: brought back at once, the app never got to its own screen and nothing played.
     * - A link to the song the app already holds paused opens its player and leaves it paused: it is told to play.
     * - Over a song that is playing the app shows the new song's page and goes on playing the old one: that one is
     *   paused before the link is sent.
     * - A song already playing there must not count as the new one: the title must be the one asked for, or have
     *   changed since the press. (Told to play after a wait whatever its title, it played the old song over a
     *   link the app was still working out: that takes it from one to more than six seconds.)
     * When the app never plays within twelve seconds (a sign-in page, an offer) it is left in front.
     */
    fun playSong(ctx: Context, pkg: String, url: String, name: String, stay: Boolean): Boolean {
        val app = ctx.applicationContext
        val access = NowPlaying.hasAccess(app)
        fun title(c: android.media.session.MediaController?) = c?.metadata?.getString(android.media.MediaMetadata.METADATA_KEY_TITLE).orEmpty().trim()
        val was = if (access) NowPlaying.sessionOf(app, pkg) else null
        val before = title(was)
        // Another song playing there is paused first: over a playing song the app only showed the new song's page.
        if (was?.playbackState?.state == android.media.session.PlaybackState.STATE_PLAYING && !before.equals(name.trim(), ignoreCase = true))
            runCatching { was.transportControls.pause() }
        if (!openClip(ctx, pkg, url)) return false
        if (!access) return true
        Bg.io("glass-song") {
            val t0 = android.os.SystemClock.uptimeMillis()
            var told = false
            kotlinx.coroutines.delay(1200)
            while (android.os.SystemClock.uptimeMillis() - t0 < 12_000) {
                val c = NowPlaying.sessionOf(app, pkg)
                val now = title(c)
                val same = now.isNotEmpty() && now.equals(name.trim(), ignoreCase = true)
                val playing = c?.playbackState?.state == android.media.session.PlaybackState.STATE_PLAYING
                if (playing && (same || now != before)) {
                    if (!stay) return@io
                    kotlinx.coroutines.delay(350)
                    back(app)
                    return@io
                }
                if (!playing && !told && c != null && same) {
                    told = true
                    runCatching { c.transportControls.play() }.onFailure { Glog.w("Search: play in $pkg", it) }
                }
                kotlinx.coroutines.delay(250)
            }
        }
        return true
    }

    /**
     * Glassio in front again, where it was: its own task is moved there as it is. Started with an intent from behind another app,
     * Android built the home screen anew (the selection went to the first app and the search closed).
     */
    fun back(app: Context) {
        runCatching {
            val main = com.glasslauncher.tv.MainActivity::class.java.name
            val task = app.getSystemService(android.app.ActivityManager::class.java)?.appTasks
                ?.firstOrNull { it.taskInfo?.baseIntent?.component?.className == main }
            if (task != null) task.moveToFront()
            else app.startActivity(Intent(app, com.glasslauncher.tv.MainActivity::class.java).setAction(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
                .putExtra("keep_place", true).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_REORDER_TO_FRONT or Intent.FLAG_ACTIVITY_SINGLE_TOP))
        }.onFailure { Glog.w("Back to Glassio", it) }
    }

    /** A row grew (log only; kept out of ui/, whose words are collected for translation). */
    fun logMore(row: String, now: Int, end: Boolean) = Glog.i("Search: more $row, now $now" + if (end) " (the end)" else "")

    /** Spotify's own search with the words already in it (spotify:search:…: seen on the Streamer). */
    fun openSpotify(ctx: Context, query: String): Boolean = runCatching {
        ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("spotify:search:" + enc(query.trim()))).setPackage(SPOTIFY).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }.onFailure { Glog.w("Search: Spotify", it) }.isSuccess

    /** "3:07", "1:02:45"; "" when the length isn't known. */
    fun clock(seconds: Long): String = if (seconds <= 0) "" else if (seconds >= 3600) "%d:%02d:%02d".format(seconds / 3600, seconds % 3600 / 60, seconds % 60) else "%d:%02d".format(seconds / 60, seconds % 60)

    // ---- Stremio's sources ----

    /**
     * One source as an add-on gives it. [json] is the add-on's own object, handed to Stremio untouched; the rest is
     * read from it for sorting and for the line shown.
     */
    private val made = java.util.concurrent.atomic.AtomicInteger()
    class Source(val addon: String, val addonName: String, val json: JSONObject, val text: String, val quality: Int, val bytes: Long, val hdr: Boolean, val cam: Boolean,
        /** A torrent (an info hash, no address): Stremio plays it through its own streaming server, where it has one. */
        val p2p: Boolean = false) {
        /** "1080p · 2.1 GB · HDR · Torrentio". */
        val line: String get() = listOfNotNull(
            when { quality >= 2160 -> "4K"; quality > 0 -> "${quality}p"; else -> null },
            bytes.takeIf { it > 0 }?.let { sizeText(it) }, "HDR".takeIf { hdr }, "CAM".takeIf { cam }, "P2P".takeIf { p2p }, addonName.takeIf { it.isNotBlank() },
        ).joinToString("  ·  ")
        /** Its own number, to tell it from the others in a list. */
        val no = made.incrementAndGet()
        /** What [SourceRank] says of it, for the title and the TV it was found for. */
        internal var verdict: SourceRank.Verdict? = null
        /** The file's name, as far as the add-on gives one, else what it says most words in. */
        val file: String get() = text.lines().map { it.trim() }.filter { l -> l.count(Char::isLetter) >= 6 }.maxByOrNull { (if (SourceFacts.isRelease(it) || qualityOf(it) > 0) 1000 else 0) + it.length }.orEmpty()
    }

    fun sizeText(bytes: Long): String = if (bytes >= 1L shl 30) "%.1f GB".format(java.util.Locale.US, bytes / 1073741824.0) else "${bytes / 1048576} MB"

    private val Q4K = Regex("(?i)(?<![a-z0-9])(4k|uhd)(?![a-z0-9])")
    private val QP = Regex("(?i)(?<![a-z0-9])(2160|1440|1080|720|576|480|360)p(?![a-z0-9])")
    private val HDR = Regex("(?i)(?<![a-z0-9])(hdr10\\+?|hdr|dv|dovi|dolby\\s*vision)(?![a-z0-9])")
    private val CAM = Regex("(?i)(?<![a-z0-9])(cam|camrip|hdcam|telesync|hdts|telecine|hdtc|screener|scr)(?![a-z0-9])")
    private val SIZE = Regex("(?i)(\\d+(?:[.,]\\d+)?)\\s*(gb|gib|mb|mib)(?![a-z])")

    /** (Lines written out come first: "1080p.UHD.BluRay" is a 1080p file made from a 4K disc.) */
    fun qualityOf(text: String): Int = QP.find(text)?.groupValues?.get(1)?.toIntOrNull() ?: if (Q4K.containsMatchIn(text)) 2160 else 0

    /** The file's size from the words of a source ("💾 2.1 GB"); 0 when none is written. */
    fun sizeOf(text: String): Long {
        val m = SIZE.find(text) ?: return 0
        val n = m.groupValues[1].replace(',', '.').toDoubleOrNull() ?: return 0
        return (n * if (m.groupValues[2].lowercase().startsWith("g")) 1073741824.0 else 1048576.0).toLong()
    }

    private val DV = Regex("(?i)(?<![a-z0-9])(dv|dovi|dolby\\s*vision)(?![a-z0-9])")
    private val HDR10 = Regex("(?i)(?<![a-z0-9])(hdr10\\+?|hdr)(?![a-z0-9])")
    private val AV1 = Regex("(?i)(?<![a-z0-9])av1(?![a-z0-9])")

    // (3D in capitals only: an add-on that says how old a file is writes 3d for three days. And SBS by itself is a broadcaster.)
    private val THREE_D = Regex("(?<![A-Za-z0-9])(?:3D|(?i:(?:h|half|full)-?(?:sbs|ou)))(?![A-Za-z0-9])")

    /** What this TV's screen and decoders take, and what its line carries, in kbit/s: [optimal] plays through, up to [most] it may pause now and then (0: not measured). */
    class Fit(val k4: Boolean, val hdr: Boolean, val dv: Boolean, val av1: Boolean, val hdr10p: Boolean = hdr, val optimal: Int = 0, val most: Int = 0) {
        /** [name]: the title's own (Piranha 3D). */
        fun takes(x: Source, name: String = "") = (k4 || x.quality < 2160) && (av1 || !AV1.containsMatchIn(x.text)) && (!THREE_D.containsMatchIn(x.text) || THREE_D.containsMatchIn(name)) &&
            // (Dolby Vision alone, with no HDR10 in the file, comes out green and purple on a screen without it.)
            (if (DV.containsMatchIn(x.text) && !HDR10.containsMatchIn(x.text)) dv else hdr || !x.hdr)
    }
    /** [Fit] of this TV; null when it isn't to be looked at (*Suited to this TV* off), or nothing is known of its screen. */
    fun fit(ctx: Context, s: Settings): Fit? = if (!s.srcFit) null else DeviceFacts.plays(ctx).takeIf { it.isNotBlank() }?.let { p ->
        val (optimal, most) = DeviceFacts.lineFor(s)
        Fit("4K" in p, "HDR10" in p, "Dolby Vision" in p, "AV1" in p, "HDR10+" in p, optimal * 1000, most * 1000)
    }

    private val EPISODE = Regex("""S(\d+) · E(\d+)""")
    /** Where Continue Watching has a series ("S2 · E4"; "": it hasn't), by its id. Set as the app starts. */
    @Volatile var progressOf: (String) -> String = { "" }
    /** The film, or the episode a title in progress is at ("S2 · E4" → "tt…:2:4"), as add-ons name it; null for a series with none. */
    fun videoId(item: HeroItem): String? = if (!item.id.startsWith("tt")) null else if (item.type.equals("movie", true)) item.id
        else (EPISODE.find(item.sub) ?: EPISODE.find(progressOf(item.id)))?.let { "${item.id}:${it.groupValues[1]}:${it.groupValues[2]}" }
    /** What *Play starts it at once* starts, and what a title's badges say: the film, the episode in progress, or a series' first one. */
    fun startId(item: HeroItem): String? = videoId(item) ?: item.id.takeIf { it.startsWith("tt") }?.let { "$it:1:1" }
    /** What decides which source is the best one: the add-ons asked, the rules and the app it is for. Another choice of any, and what was found before counts no more. */
    fun rules(s: Settings, urls: List<String>, taker: String?): Int = listOf(taker == "origin", urls.filter { it !in s.stremioAddonsOff }, s.stremioQuality, s.stremioMaxGb, s.stremioHdr, s.stremioNoCam, s.stremioP2p, s.srcFirst, s.srcTongue,
        // (In steps: the line is measured again and again, and a little more or less of it is no other rule.)
        if (s.srcFit) DeviceFacts.lineFor(s).first.let { m -> listOf(100, 60, 40, 25, 15, 10, 5).firstOrNull { m >= it } ?: m.coerceAtMost(1) } else -1).hashCode()
    private fun asked(s: Settings) = SourceRank.Rules(s.stremioQuality, s.stremioMaxGb, s.stremioHdr, s.stremioNoCam, s.stremioP2p, s.srcFirst, s.srcTongue)
    /** What a source is held against: the film's year or the episode, how long it runs and its own language. Blocking (kept by [Http]). */
    private fun wanted(ctx: Context, http: Http, item: HeroItem, id: String): SourceRank.Title {
        val p = id.split(':'); val film = p.size < 3
        // (TMDB has the title's own language. Where it doesn't answer, the sources don't wait for it.)
        val known = TitleExtras.of(item) ?: runCatching { java.util.concurrent.CompletableFuture.supplyAsync { TitleExtras.load(ctx.applicationContext as GlassApp, item) }.get(3, java.util.concurrent.TimeUnit.SECONDS) }.getOrNull()
        val long = known?.minutes?.takeIf { it > 0 }
            ?: runCatching { minutesOf(http.json("https://v3-cinemeta.strem.io/meta/${if (film) "movie" else "series"}/${p[0]}.json", 7L * 24 * 3600_000).optJSONObject("meta")?.optString("runtime").orEmpty()) }.getOrDefault(0).takeIf { it > 0 }
        return if (film) SourceRank.Title(year = item.year.take(4).toIntOrNull() ?: 0, minutes = long ?: 110, name = item.name, tongue = known?.tongue.orEmpty())
            else SourceRank.Title(season = p[1].toIntOrNull() ?: 0, episode = p[2].toIntOrNull() ?: 0, minutes = long ?: 45, name = item.name, tongue = known?.tongue.orEmpty())
    }
    /** "49 min", "2h 37min" → minutes; 0: it doesn't say. */
    internal fun minutesOf(said: String): Int = (Regex("(\\d+) ?h").find(said)?.groupValues?.get(1)?.toInt() ?: 0) * 60 + (Regex("(\\d+) ?m").find(said)?.groupValues?.get(1)?.toInt() ?: 0)
    /** Add-ons that refused or didn't answer: how often in a row, and until when they aren't asked by itself (for badges) again. */
    private val resting = java.util.concurrent.ConcurrentHashMap<String, Pair<Int, Long>>()
    /** (Counted once for each rest: one that fails while it rests, asked by the person, isn't worse for it.) */
    private fun rest(addon: String) { val r = resting[addon]; if (r == null || r.second < System.currentTimeMillis()) { val n = (r?.first ?: 0) + 1; resting[addon] = n to System.currentTimeMillis() + (600_000L shl (n - 1).coerceAtMost(5)) } }

    /** Reads one add-on's answer to /stream/…json. Sources Stremio can't play from here (nothing to play) are left out. */
    fun parseSources(addon: String, addonName: String, body: JSONObject): List<Source> {
        val arr = body.optJSONArray("streams") ?: return emptyList()
        return (0 until arr.length()).mapNotNull { i ->
            val o = arr.optJSONObject(i) ?: return@mapNotNull null
            if (listOf("url", "infoHash", "ytId", "externalUrl").none { o.optString(it).isNotBlank() }) return@mapNotNull null
            val hints = o.optJSONObject("behaviorHints")
            val text = listOf(o.optString("name"), o.optString("title"), o.optString("description"), hints?.optString("filename").orEmpty()).filter { it.isNotBlank() }.joinToString("\n")
            Source(addon, addonName, o, text, qualityOf(text), hints?.optLong("videoSize", 0L)?.takeIf { it > 0 } ?: sizeOf(text), HDR.containsMatchIn(text), CAM.containsMatchIn(text),
                p2p = o.optString("url").isBlank() && o.optString("infoHash").isNotBlank())
        }
    }

    private fun get(url: String, open: MutableCollection<HttpURLConnection>): String {
        val c = URL(url).openConnection() as HttpURLConnection
        open += c
        c.connectTimeout = 6000; c.readTimeout = 12000
        c.setRequestProperty("Accept", "application/json")
        c.setRequestProperty("User-Agent", "GlassLauncher/1.0")
        try {
            if (c.responseCode !in 200..299) error("HTTP ${c.responseCode}")
            return c.inputStream.bufferedReader().use { it.readText() }
        } finally { c.disconnect() }
    }

    /** The add-ons that give sources for [type] (their manifest says so), by manifest address → name. Blocking. */
    fun streamAddons(http: Http, s: Settings, urls: List<String>, type: String): List<Pair<String, String>> = urls.filter { it !in s.stremioAddonsOff }.mapNotNull { u ->
        val m = runCatching { http.json(u, 24L * 3600 * 1000) }.getOrNull() ?: return@mapNotNull null
        val res = m.optJSONArray("resources") ?: return@mapNotNull null
        val gives = (0 until res.length()).any { i ->
            val r = res.opt(i)
            if (r is JSONObject) r.optString("name") == "stream" && (r.optJSONArray("types")?.let { t -> (0 until t.length()).any { t.optString(it) == type } } ?: true)
            else r == "stream"
        }
        if (gives) u to m.optString("name").ifBlank { u.substringAfter("://").substringBefore('/').substringAfterLast('@') } else null
    }

    /**
     * Every add-on's sources for [id] (a film, an episode), the best first ([SourceRank]). Asked together, each given 12 s at most. Never
     * kept on the TV: a source's address can carry the person's own key of a service. An error when none of them answered.
     * [byItself]: asked for badges, not by the person: an add-on that just refused is left alone for ten minutes, then for longer.
     * [whole]: told whether all of them answered, but for one that has been dead for long: what one missing has may be better.
     * [part]: called as each of them answers, on its own thread, with a way to what is there so far.
     */
    fun sources(ctx: Context, http: Http, s: Settings, urls: List<String>, item: HeroItem, id: String = videoId(item) ?: item.id, byItself: Boolean = false, whole: (Boolean) -> Unit = {}, part: (() -> List<Source>) -> Unit = {}): List<Source> {
        if (Store.PLAY) return emptyList()
        val able = streamAddons(http, s, urls, item.type).ifEmpty { return emptyList() }
        val addons = able.filter { !byItself || (resting[it.first]?.second ?: 0L) < System.currentTimeMillis() }
        val found = java.util.Collections.synchronizedList(ArrayList<Pair<Int, List<Source>>>())
        val answered = java.util.concurrent.ConcurrentHashMap.newKeySet<String>(); val unknown = java.util.concurrent.ConcurrentHashMap.newKeySet<String>()
        val open = java.util.concurrent.ConcurrentLinkedQueue<HttpURLConnection>()
        // (Named, low-priority threads; and one deadline for all of them: waited one after another, 13 s each
        // added up with more than six add-ons.)
        val pool = java.util.concurrent.Executors.newFixedThreadPool(addons.size.coerceIn(1, 6) + 1) { r ->
            Thread(r, "glass-sources").apply { isDaemon = true; priority = Thread.MIN_PRIORITY + 1 }
        }
        val rules = asked(s); val tv = fit(ctx, s); val what by lazy { wanted(ctx, http, item, id) }
        // (What Stremio Origin can't be handed isn't offered for it.)
        val origin = NuvioLaunch.taker(ctx, s) == "origin"
        fun sorted() = SourceRank.sort(synchronized(found) { found.sortedBy { it.first } }.flatMap { it.second }.filter { !origin || OriginLink.address(it) != null }, rules, tv, what)
        val until = System.currentTimeMillis() + 13_000
        // (The title was left: what fails from then on says nothing about an add-on.)
        val left = java.util.concurrent.atomic.AtomicBoolean()
        try {
            pool.submit { what }
            addons.mapIndexed { i, (u, name) ->
                pool.submit {
                    runCatching {
                        val base = u.removeSuffix("/manifest.json").trimEnd('/')
                        found += i to parseSources(u, name, JSONObject(get("$base/stream/${item.type}/${enc(id)}.json", open)))
                        answered += u; resting.remove(u)
                        part(::sorted)
                    }.onFailure {
                        // (404: it has none of this title. Anything else: it didn't answer.)
                        if (it.message == "HTTP 404") { answered += u; found += i to emptyList() }
                        else if (!left.get()) { if (it is java.net.UnknownHostException) unknown += u else rest(u); Glog.w("Search: sources of $name: " + (it.message?.takeIf { m -> m.startsWith("HTTP ") } ?: it.javaClass.simpleName)) }
                    }
                }
            // (Interrupted, the title was left: no waiting for the rest.)
            }.forEach { f -> try { f.get((until - System.currentTimeMillis()).coerceAtLeast(1), java.util.concurrent.TimeUnit.MILLISECONDS) } catch (e: InterruptedException) { left.set(true); throw e } catch (_: Exception) {} }
        // (What is still under way ends here: a thread waiting for an answer doesn't hear an interrupt.)
        } finally { left.set(true); pool.shutdownNow(); open.forEach { c -> runCatching { c.disconnect() } } }
        // (Not answering in time is refusing, too.)
        addons.forEach { (u, _) -> if (u !in answered && u !in unknown) rest(u) }
        if (found.isEmpty()) throw java.io.IOException("no add-on answered")
        // (Its address isn't known while others answer: the add-on is gone, not the network.)
        unknown.forEach(::rest)
        whole(able.all { it.first in answered || (resting[it.first]?.first ?: 0) >= 4 })
        return sorted()
    }

    /**
     * Stremio's own link for playing one exact source (its app registers stremio:///player/…): the add-on's stream
     * object as JSON, zlib-compressed, in standard base64 (Stream::encode in Stremio/stremio-core), then the add-on
     * it came from, the add-on its page comes from, and the title.
     */
    fun stremioPlayer(src: Source, item: HeroItem, id: String): Intent {
        val raw = src.json.toString().toByteArray()
        val z = java.io.ByteArrayOutputStream()
        java.util.zip.DeflaterOutputStream(z).use { it.write(raw) }
        val packed = android.util.Base64.encodeToString(z.toByteArray(), android.util.Base64.NO_WRAP)
        val uri = "stremio:///player/${enc(packed)}/${enc(src.addon)}/${enc(CINEMETA_MANIFEST)}/${item.type}/${enc(item.id)}/${enc(id)}"
        return Intent(Intent.ACTION_VIEW, Uri.parse(uri)).setPackage(NuvioLaunch.STREMIO_PKG)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
    }

    private var sentAt = -10_000L
    /**
     * Hands [src] to Stremio. Stremio is opened first and the source follows a moment later: started from nothing
     * with a player link, Stremio stops ("RUNTIME not initialized": its core isn't up yet when the link arrives;
     * seen on the Streamer). Running already, it only comes to the front first. [to] "origin": Stremio Origin, by its own way ([OriginLink]).
     */
    fun playInStremio(ctx: Context, src: Source, item: HeroItem, id: String, to: String) {
        if (Store.PLAY) { NuvioLaunch.openIn(ctx, "stremio", item); return }
        // (OK pressed twice, before Stremio was in front: the second one started the film over.)
        val now = android.os.SystemClock.elapsedRealtime(); if (now - sentAt < 2_500) return; sentAt = now
        if (to == "origin") { OriginLink.play(ctx, item, id, src); return }
        val player = stremioPlayer(src, item, id)
        val first = ctx.packageManager.getLeanbackLaunchIntentForPackage(NuvioLaunch.STREMIO_PKG) ?: ctx.packageManager.getLaunchIntentForPackage(NuvioLaunch.STREMIO_PKG)
        val opened = first != null && runCatching { ctx.startActivity(first.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.isSuccess
        android.os.Handler(android.os.Looper.getMainLooper()).postDelayed({
            runCatching { ctx.startActivity(player) }.onFailure { Glog.w("Search: the source to Stremio", it); NuvioLaunch.openIn(ctx, "stremio", item) }
        }, if (opened) 1600L else 0L)
    }
}
