package com.glasslauncher.tv.data

import android.content.Context
import android.content.Intent
import android.net.Uri
import org.json.JSONObject

/**
 * Opens a title inside a Nuvio app: Nuvio Legacy, the official Nuvio TV app, Nuvio Arc (fork), Nuvio Re-Shaped
 * , Nuvio One or Nuvio+IPTV (forks). "auto" (default) uses the first one installed, in that order.
 */
object NuvioLaunch {
    const val LEGACY_PKG = "space.nuvio.nativelegacy"
    const val OFFICIAL_PKG = "com.nuvio.tv"
    /** The official app from Google Play: the same app built as its "playstore" flavor (no plugins, no in-app
     *  updates), under its own package (#47: Glassio said Nuvio wasn't installed). */
    const val OFFICIAL_PLAY_PKG = "com.nuvio.app"
    const val ARC_PKG = "com.nuvio.tv.test"
    const val RESHAPED_PKG = "com.nuvioreshaped.tv"
    /** Nuvio One (zoga2o3-ops/Nuvio-One): a fork of Nuvio TV with its own package; it reads the same nuvio:// links. */
    const val ONE_PKG = "app.onetube.tv"
    /** Nuvio+IPTV (homelessbrian/NuvioPlusIPTV): a fork of Nuvio TV with live TV, its own package, the same nuvio:// links. */
    const val IPTV_PKG = "com.nuvio.livetv"
    /** Nuviofy (jyan1992/nuviofy): Nuvio Legacy under another name and package, with Legacy's links under its own scheme (nuviofy://meta/…, nuviofy://play/…; its manifest and src/deeplink.c). */
    const val NUVIOFY_PKG = "casa.nuviofy.tv"
    private fun legacyKind(target: String) = target == "legacy" || target == "nuviofy"
    private fun legacyScheme(target: String) = if (target == "nuviofy") "nuviofy" else "nuvio-legacy"
    const val STREMIO_PKG = "com.stremio.one"
    /** Stremio Origin (stremio-origin/androidtv): its own Stremio app; stremioorigin:///detail/… and stremioorigin://play/… (read in its source). */
    const val ORIGIN_PKG = "app.stremioorigin.tv"
    const val ALDER_PKG = "dev.alder"

    /** Setting value → package, in the "auto" priority order. */
    val TARGETS = linkedMapOf(
        "legacy" to LEGACY_PKG, "official" to OFFICIAL_PKG, "arc" to ARC_PKG, "reshaped" to RESHAPED_PKG, "one" to ONE_PKG, "iptv" to IPTV_PKG, "nuviofy" to NUVIOFY_PKG, "stremio" to STREMIO_PKG,
        "origin" to ORIGIN_PKG, "alder" to ALDER_PKG,
    )
    val NAMES = mapOf(
        "auto" to "Auto", "legacy" to "Nuvio Legacy", "official" to "Nuvio (official)",
        "arc" to "Nuvio Arc", "reshaped" to "Nuvio Re-Shaped", "one" to "Nuvio One", "iptv" to "Nuvio+IPTV", "nuviofy" to "Nuviofy", "stremio" to "Stremio",
        "origin" to "Stremio Origin", "alder" to "Alder", "fork" to "Nuvio",
    )
    internal fun automaticTargets() = TARGETS.keys.filter { it != "alder" }

    /**
     * A Nuvio fork Glassio has no name for: any other installed app that takes nuvio:// links (they all read
     * nuvio://meta?type=…&id=…). Target "fork". Without it Play said "Nuvio is not installed" beside a fork that
     * would have opened the title (a report from r/NuvioForks). Looked up every ten seconds at most.
     */
    @Volatile private var forkAt: Pair<Long, String?>? = null
    fun forkPkg(ctx: Context): String? {
        forkAt?.let { if (android.os.SystemClock.elapsedRealtime() - it.first < 10_000) return it.second }
        val known = TARGETS.values.toSet() + OFFICIAL_PLAY_PKG
        val found = runCatching {
            ctx.packageManager.queryIntentActivities(Intent(Intent.ACTION_VIEW, Uri.parse("nuvio://meta?type=movie&id=tt0111161")), 0)
                .map { it.activityInfo.packageName }.firstOrNull { it !in known && it != ctx.packageName }
        }.getOrNull()
        forkAt = android.os.SystemClock.elapsedRealtime() to found
        return found
    }
    fun forkName(ctx: Context): String = forkPkg(ctx)?.let { p -> runCatching { ctx.packageManager.getApplicationLabel(ctx.packageManager.getApplicationInfo(p, 0)).toString() }.getOrNull() } ?: "Nuvio"

    fun installed(ctx: Context, pkg: String) = runCatching { ctx.packageManager.getPackageInfo(pkg, 0) }.isSuccess

    /** A target's package on this TV: for the official app, its GitHub or its Google Play build, whichever is here. */
    fun pkgOf(ctx: Context, target: String): String {
        if (target == "fork") return forkPkg(ctx) ?: OFFICIAL_PKG
        val p = TARGETS.getValue(target)
        return if (p == OFFICIAL_PKG && !installed(ctx, p) && installed(ctx, OFFICIAL_PLAY_PKG)) OFFICIAL_PLAY_PKG else p
    }
    /** Is this target's app here (any build of it)? */
    fun has(ctx: Context, target: String) = installed(ctx, pkgOf(ctx, target))

    /** The target actually used: the chosen one, or for "auto" the first installed (Legacy if none). */
    fun resolve(ctx: Context, s: Settings): String {
        val t = s.nuvioTarget
        // (The chosen app, while it is on the TV; one that was removed, or Auto: the first one that is here, a fork
        // without a name of its own last. None at all: the chosen one, so the note names it.)
        if (t == "fork" && forkPkg(ctx) != null) return t
        if (t in TARGETS && has(ctx, t)) return t
        return automaticTargets().firstOrNull { has(ctx, it) } ?: (if (forkPkg(ctx) != null) "fork" else if (t in TARGETS) t else "legacy")
    }

    fun packageName(ctx: Context, s: Settings) = pkgOf(ctx, resolve(ctx, s))

    fun intent(ctx: Context, s: Settings, type: String, id: String): Intent = intentFor(ctx, resolve(ctx, s), type, id)

    /** Alder's picker is a safe fallback if a configured ID no longer exists. */
    internal data class AlderRequest(val profileId: String?, val type: String?, val id: String?) {
        val pick: Boolean get() = profileId != null
    }

    /** An unmapped dock launch is Alder's ordinary launcher entry; title launches need a mapping. */
    internal fun alderRequest(profileId: String, type: String? = null, id: String? = null): AlderRequest {
        val profile = profileId.trim().takeIf { it.isNotEmpty() }
        require(profile != null || id == null) { "Set the Alder profile ID in Accounts & profiles" }
        require(profile == null || profile.toIntOrNull()?.let { it > 0 } == true) { "Set a valid Alder profile ID in Accounts & profiles" }
        if (id == null) return AlderRequest(profile, null, null)
        val titleId = id.trim()
        require(titleId.isNotEmpty()) { "Alder needs a title ID" }
        return AlderRequest(profile, if (type.equals("movie", true)) "movie" else "series", titleId)
    }

    fun alderIntent(s: Settings, type: String? = null, id: String? = null): Intent {
        val request = alderRequest(s.alderProfileId, type, id)
        return Intent().setClassName(ALDER_PKG, "$ALDER_PKG.ProfilesActivity")
            .apply {
                request.profileId?.let { putExtra("signIn", it) }
                if (request.pick) putExtra("pick", true)
                request.id?.let { putExtra("type", request.type); putExtra("id", it) }
            }
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }

    private fun alderReady(ctx: Context, s: Settings, title: Boolean): Boolean {
        if (!installed(ctx, ALDER_PKG)) {
            com.glasslauncher.tv.Notice.toast(ctx, "Install Alder to open it")
            return false
        }
        if (title && s.alderProfileId.isBlank()) {
            com.glasslauncher.tv.Notice.toast(ctx, "Set the Alder profile ID in Accounts & profiles")
            return false
        }
        if (runCatching { alderRequest(s.alderProfileId) }.isFailure) {
            com.glasslauncher.tv.Notice.toast(ctx, "Set a valid Alder profile ID in Accounts & profiles")
            return false
        }
        return true
    }

    fun openAlderHome(ctx: Context, s: Settings): Boolean {
        if (!alderReady(ctx, s, title = false)) return false
        return runCatching { ctx.startActivity(alderIntent(s)) }
            .onFailure { com.glasslauncher.tv.Notice.toast(ctx, it.message ?: "Alder could not open") }.isSuccess
    }

    /** The app a source found here is handed to: Stremio and Stremio Origin ([OriginLink]) take one from outside, no Nuvio app does. The one titles open in first; null: neither is on the TV. */
    fun taker(ctx: Context, s: Settings): String? = listOf(s.nuvioTarget, "stremio", "origin").firstOrNull { (it == "stremio" || it == "origin") && has(ctx, it) }

    /** Stremio Origin's link for playing: the stream it played last, its best one with its own switch for that on, else the streams of the film or episode [video] ("tt…:2:4"). */
    fun originLink(item: HeroItem, video: String): Intent = Intent(Intent.ACTION_VIEW, Uri.parse("stremioorigin://play/${if (item.type.equals("movie", true)) "movie" else "series"}/${item.id.trim()}/$video"))
        .setPackage(ORIGIN_PKG).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)

    /** The installed apps a title can be opened in (Nuvio's versions and Stremio), as target → name. */
    fun installedTargets(ctx: Context): List<Pair<String, String>> =
        TARGETS.keys.filter { has(ctx, it) }.map { it to NAMES.getValue(it) } + (forkPkg(ctx)?.let { listOf("fork" to forkName(ctx)) } ?: emptyList())

    /** Opens the title in one particular app ([target] as in [TARGETS]). */
    fun openIn(ctx: Context, target: String, item: HeroItem): Boolean {
        if (target == "alder" && !alderReady(ctx, Settings(ctx), title = true)) return false
        return numbered(ctx, target, item.type, item.id) {
            runCatching { ctx.startActivity(intentFor(ctx, target, item.type, item.id)) }
                .onFailure { Glog.w("Open in $target", it); com.glasslauncher.tv.Notice.toast(ctx, I18n.say("{n} can't open this title", NAMES[target] ?: target)) }.isSuccess
        }
    }

    /** TMDB's numbers of series, by IMDb's (0: it has none). */
    private val tmdbNo = java.util.concurrent.ConcurrentHashMap<String, Int>()
    /**
     * What Nuvio Legacy is given to know a title by. It looks one it hasn't loaded up as a film first, whatever the link says
     * (desc_pedir_titulo in its descoberta.c drops the type), and Cinemeta gives a film for a series' IMDb number too: the one that
     * happens to have the series' TMDB number. Breaking Bad opened as a film of 1975 called Mirror, Dutton Ranch as another of that
     * year with every episode's sources mixed (his report 2026-12-15). With TMDB's number the type counts there, so a series goes by that one.
     */
    internal fun legacyId(type: String, id: String, number: Int): String = if (type != "movie" && number > 0) "tmdb:$number" else id
    private var legacyOpen: kotlinx.coroutines.Job? = null
    /** [go] opens the title: at once, or, a series on its way to Nuvio Legacy, once its number is known (a second and a half at most, then without it). */
    private fun numbered(ctx: Context, target: String, type: String, id: String, go: () -> Boolean): Boolean {
        legacyOpen?.cancel()
        val no = id.trim()
        if (!legacyKind(target) || type.equals("movie", true) || !no.startsWith("tt") || tmdbNo.containsKey(no) || !installed(ctx, pkgOf(ctx, target))) return go()
        val app = ctx.applicationContext as com.glasslauncher.tv.GlassApp
        val known = kotlinx.coroutines.CompletableDeferred<Unit>()
        Bg.io("tmdb-number") {
            runCatching {
                val day = 24L * 3600_000; val token = app.settings.tmdbToken
                val found = if (token.isBlank()) 0 else runCatching { app.http.json("https://api.themoviedb.org/3/find/$no?external_source=imdb_id", 30 * day, token).optJSONArray("tv_results")?.optJSONObject(0)?.optInt("id", 0) ?: 0 }.getOrDefault(0)
                tmdbNo[no] = if (found > 0) found else app.http.json("https://v3-cinemeta.strem.io/meta/series/$no.json", 7 * day).optJSONObject("meta")?.optInt("moviedb_id", 0) ?: 0
            }.onFailure { Glog.w("A series' TMDB number", it) }
            known.complete(Unit)
        }
        val here = com.glasslauncher.tv.KeyHub.glassioInFront
        legacyOpen = Bg.io("legacy-open") {
            kotlinx.coroutines.withTimeoutOrNull(1500) { known.await() }
            // (Another app opened meanwhile: nothing comes over it.)
            if (com.glasslauncher.tv.KeyHub.glassioInFront == here) kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) { runCatching { go() }.onFailure { Glog.w("Open $type $no in Nuvio Legacy", it) } }
        }
        return true
    }

    private var legacyPlay: kotlinx.coroutines.Job? = null
    /** [video]: "tt…:2:4", the episode in progress ([Search.videoId]); without one the app plays the series' next by its own account. It takes no season 0. */
    internal fun legacyLink(type: String, id: String, video: String?, scheme: String = "nuvio-legacy"): String =
        "$scheme://play/$type/$id" + video?.split(':')?.takeIf { v -> v.size == 3 && v.drop(1).all { (it.toIntOrNull() ?: 0) > 0 } }?.let { "/${it[1]}/${it[2]}" }.orEmpty()
    /** How long a process has run, in seconds, from ps ("17:26", "02:01:09", "3-04:05:06"); 0: not told. */
    internal fun age(etime: String): Int = etime.trim().split('-', ':').map { it.toIntOrNull() ?: return 0 }.let { l -> l.zip(listOf(86_400, 3600, 60, 1).takeLast(l.size)).sumOf { (n, s) -> n * s } }
    /** Was Nuvio Legacy running before the link it was just given? Blocking, through the TV's access; null: not known. */
    private fun legacyRan(ctx: Context, pkg: String): Boolean? = if (!LocalShell.worked(ctx)) null else LocalShell.run(ctx, "ps -o ETIME= -p $(pidof $pkg)").getOrNull()?.let { age(it) > 5 }
    /** Android 10 and later refuse a start from behind another app without one of these. */
    internal fun startsFromBehind(ctx: Context) = android.os.Build.VERSION.SDK_INT < 29 || com.glasslauncher.tv.HomeKeyService.instance != null || android.provider.Settings.canDrawOverlays(ctx)

    /**
     * Starts the title in a Nuvio app instead of showing its page, where the app has a way in for that; its page
     * otherwise. The app picks the source itself, by its own settings.
     * - Nuvio Legacy: [legacyLink]. It plays only a title it has loaded; any other it loads, opens and stops there (its
     *   docs/deeplink.md). So the title's page is asked for first and Play a moment later: that one waits in the app until the
     *   title is in. From a cold start it asks "Who's watching?" first, keeps only the newest link, and may stop at the page.
     *   A series' page is asked for by TMDB's number ([legacyId]), but the app keeps most of them by IMDb's alone: Play by the
     *   number found nothing and its page opened again (seen on his TV with one never opened there). So Play goes by IMDb's, unless
     *   the app was closed before: that link alone would look up a film.
     * - Nuvio and the forks built from it: its main screen with launchMode=stream opens the title's sources, where
     *   its own auto-play goes on (read in NuvioMedia/NuvioTV; a film only: an episode needs its own id).
     * - Stremio Origin: it picks and starts by itself when Glassio asks it as a phone does ([OriginLink]).
     */
    fun play(ctx: Context, target: String, item: HeroItem): Boolean {
        // Alder exposes a title page, not an external play intent.
        if (target == "alder") return openIn(ctx, target, item)
        if (target == "origin" && !Store.PLAY) Search.startId(item)?.let { OriginLink.play(ctx, item, it, null); return true }
        return numbered(ctx, target, item.type, item.id) { playNow(ctx, target, item) }
    }
    private fun playNow(ctx: Context, target: String, item: HeroItem): Boolean {
        val made = runCatching {
        val t = if (item.type.equals("movie", true)) "movie" else "series"
        val id = item.id.trim()
        val pkg = pkgOf(ctx, target)
        val i = when {
            target == "origin" -> Search.startId(item)?.let { originLink(item, it) }
            legacyKind(target) -> {
                fun play(by: String) = Intent(Intent.ACTION_VIEW, Uri.parse(legacyLink(t, by, Search.videoId(item), legacyScheme(target)))).setPackage(pkg).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP).let { onProfile(Settings(ctx), it) }
                val no = legacyId(t, id, tmdbNo[id] ?: 0)
                legacyPlay?.cancel()
                if (!startsFromBehind(ctx)) play(no).also { if (target == "legacy") NuvioWatch.opened(t, id) }
                else {
                    val app = ctx.applicationContext
                    legacyPlay = Bg.io("legacy-play") {
                        val ran = kotlinx.coroutines.CompletableDeferred<Boolean?>()
                        if (no != id) Bg.io("legacy-ran") { ran.complete(legacyRan(app, pkg)) } else ran.complete(null)
                        kotlinx.coroutines.delay(600)
                        val by = if (no != id && kotlinx.coroutines.withTimeoutOrNull(900) { ran.await() } == true) id else no
                        // (Home pressed meanwhile: it doesn't come back over it.)
                        if (!com.glasslauncher.tv.KeyHub.glassioInFront) runCatching { app.startActivity(play(by)) }.onFailure { Glog.w("Play in Nuvio Legacy", it) }
                    }
                    intentFor(ctx, target, t, id)
                }
            }
            target != "stremio" && t == "movie" -> (ctx.packageManager.getLeanbackLaunchIntentForPackage(pkg) ?: ctx.packageManager.getLaunchIntentForPackage(pkg))
                ?.putExtra("launchMode", "stream")?.putExtra("contentId", id)?.putExtra("contentType", t)?.putExtra("videoId", id)?.putExtra("name", item.name)
                ?.putExtra("poster", item.poster)?.putExtra("backdrop", item.background)?.putExtra("logo", item.logo)?.let { onProfile(Settings(ctx), it) }
            else -> null
        }
        i?.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        }.onFailure { Glog.w("Play ${item.type} ${item.id} in $target", it) }.getOrNull() ?: return openIn(ctx, target, item)
        return runCatching { ctx.startActivity(made) }.onFailure { Glog.w("Play ${item.type} ${item.id} in $target", it) }.isSuccess
    }

    /**
     * Streaming apps by the names TMDB gives the platform (network) a title is on: name keyword → package.
     * They are opened at their home page (they don't take a TMDB or IMDb id).
     */
    private val PLATFORMS = listOf(
        "netflix" to "com.netflix.ninja", "apple tv" to "com.apple.atve.androidtv.appletv", "prime" to "com.amazon.amazonvideo.livingroom",
        "amazon" to "com.amazon.amazonvideo.livingroom", "disney" to "com.disney.disneyplus", "hbo" to "com.wbd.stream", "max" to "com.wbd.stream",
        "hulu" to "com.hulu.livingroomplus", "paramount" to "com.cbs.ott", "peacock" to "com.peacocktv.peacockandroid",
        "shahid" to "net.mbc.shahidTV", "youtube" to "com.google.android.youtube.tv", "crunchyroll" to "com.crunchyroll.crunchyroid",
        "osn" to "com.osn.go", "starz" to "com.bydeluxe.d3.android.program.starz", "mubi" to "com.mubi",
        "jellyfin" to Jellyfin.PKG,
    )

    /** Each service's word and its app ("netflix" → Netflix's package), for telling which app a catalog's name means. */
    fun platformWords(): List<Pair<String, String>> = PLATFORMS

    /** The streaming app's package for [platform] (e.g. "Apple TV+"), installed or not; null if unknown. */
    fun platformPackage(platform: String): String? {
        val p = platform.lowercase()
        if (p.isBlank()) return null
        return PLATFORMS.firstOrNull { p.contains(it.first) }?.second
    }

    /** The installed streaming app for [platform], or null. */
    fun platformApp(ctx: Context, platform: String): String? = platformPackage(platform)?.takeIf { installed(ctx, it) }

    fun openApp(ctx: Context, pkg: String): Boolean = runCatching {
        val pm = ctx.packageManager
        val i = pm.getLeanbackLaunchIntentForPackage(pkg) ?: pm.getLaunchIntentForPackage(pkg) ?: error("no launch intent")
        ctx.startActivity(Channels.account(Settings(ctx), pkg, i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)))
    }.isSuccess

    private fun intentFor(ctx: Context, target: String, type: String, id: String): Intent {
        if (target == "legacy") NuvioWatch.opened(type, id.trim())
        // No CLEAR_TASK: a running Nuvio is brought forward and opens the title at once, without
        // restarting (no splash). If Nuvio is not running it starts normally.
        // Stremio is the exception: a running Stremio takes the link as a new intent and ignores it (it just came to
        // the front on its home page), so its task starts again and the title's page opens (still quick: warm start).
        val flags = if (target == "stremio") Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
            else Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
        val pkg = pkgOf(ctx, target)
        val t = if (type.equals("movie", true)) "movie" else "series"
        if (target == "alder") return alderIntent(Settings(ctx), type, id)
        val uri = if (target == "origin") {
            // Stremio Origin's own link: its page for the title (it reads it at a cold start and while running).
            Uri.parse("stremioorigin:///detail/$t/${id.trim()}")
        } else if (target == "stremio") {
            // Stremio's own link: stremio:///detail/movie/tt0111161 (its page for the title, with your add-ons' streams).
            Uri.parse("stremio:///detail/$t/${id.trim()}/${if (t == "movie") id.trim() else ""}".trimEnd('/'))
        } else if (legacyKind(target)) {
            // (As it is, not encoded: the app doesn't decode the colon of "tmdb:1396".)
            Uri.parse("${legacyScheme(target)}://meta/$t/${legacyId(t, id.trim(), tmdbNo[id.trim()] ?: 0)}")
        } else {
            // Official Nuvio TV, Nuvio Arc, Re-Shaped, Nuvio One and Nuvio+IPTV all read nuvio://meta?type=…&id=…
            Uri.Builder().scheme("nuvio").authority("meta")
                .appendQueryParameter("type", t).appendQueryParameter("id", id.trim()).build()
        }
        val i = Intent(Intent.ACTION_VIEW, uri).setPackage(pkg).addFlags(flags)
        return if (target in NUVIO) onProfile(Settings(ctx), i) else i
    }

    /** Where a title in Continue Watching was watched ("Nuvio Legacy", "Nuvio", "Stremio", "Trakt" …), by its key; set by the app. */
    @Volatile var cwSource: (String) -> String? = { null }

    /** The Nuvio apps, which all go with the Nuvio account: a fork without a name here last, it may only take the same links. */
    private val NUVIO = listOf("official", "arc", "reshaped", "one", "iptv", "legacy", "nuviofy", "fork")
    fun isNuvio(pkg: String?) = pkg != null && (pkg == OFFICIAL_PLAY_PKG || NUVIO.any { TARGETS[it] == pkg })

    /**
     * The Nuvio profile in use here goes along with everything a Nuvio app is opened with: `profile=N` in a link, the same as a
     * number extra. Asked of Nuvio's developers (2026-12-31); until an app reads it nothing changes (their link readers pass over it).
     */
    fun onProfile(s: Settings, i: Intent): Intent {
        val n = s.nuvioProfile ?: return i
        if (i.hasExtra("profile")) return i
        i.data?.let { i.data = Uri.parse(withProfile(it.toString(), n)) }
        return i.putExtra("profile", n)
    }
    internal fun withProfile(link: String, n: Int) = link + (if ('?' in link) "&" else "?") + "profile=$n"
    /** The account says a title was watched in one of them, not in which: the one chosen when it is one, else the first that is [here]. */
    internal fun nuvioApp(chosen: String, here: (String) -> Boolean): String? = (listOf(chosen) + NUVIO).firstOrNull { it in NUVIO && here(it) }

    /** The app a Continue Watching title opens in when it should open where it was watched ([chosen]: *Open titles in*); null: the usual one. */
    fun sourceTarget(ctx: Context, source: String?, chosen: String): String? = when (source) {
        "Nuvio Legacy" -> "legacy".takeIf { installed(ctx, LEGACY_PKG) }
        "Nuvio" -> nuvioApp(chosen) { has(ctx, it) }
        // (Stremio Origin syncs with the same Stremio account.)
        "Stremio" -> if (chosen == "alder" && installed(ctx, ALDER_PKG)) "alder" else
            "stremio".takeIf { installed(ctx, STREMIO_PKG) } ?: "origin".takeIf { installed(ctx, ORIGIN_PKG) }
        else -> null  // Trakt, Simkl: no app of their own
    }

    /** A Jellyfin server (#27), and the Jellyfin id of a title in progress there, by its key; set by the app. */
    @Volatile var jellyfin: Jellyfin? = null
    @Volatile var jellyfinCw: (String) -> String? = { null }

    fun open(ctx: Context, s: Settings, http: Http, item: HeroItem) {
        // Jellyfin: a title that comes from the server opens on its page in the Jellyfin app; with *Play opens
        // Jellyfin* any title the server has does too (found by its IMDb id). Otherwise as before.
        val jf = jellyfin?.takeIf { it.connected && Jellyfin.installed(ctx) }
        if (jf != null) {
            val direct = when {
                item.id.startsWith("jf:") -> item.id.removePrefix("jf:")
                s.cwOpenSource && cwSource(item.key) == "Jellyfin" -> jellyfinCw(item.key)
                else -> null
            }
            if (direct != null && Jellyfin.open(ctx, direct)) return
            // (What is known now: Play never waits for the server.)
            if (s.playJellyfin && item.id.startsWith("tt")) jf.peek(item.id)?.let { if (Jellyfin.open(ctx, it.id)) return }
        }
        // A title only a Jellyfin server knows can't open anywhere else.
        if (item.id.startsWith("jf:")) { com.glasslauncher.tv.Notice.toast(ctx, I18n.tr("Install the Jellyfin app and sign in to open this title")); return }
        openRest(ctx, s, http, item)
    }

    private fun openRest(ctx: Context, s: Settings, http: Http, item: HeroItem) {
        // Continue Watching (Settings → Continue Watching → Open where it was watched): that app.
        val own = if (s.cwOpenSource) sourceTarget(ctx, cwSource(item.key), s.nuvioTarget) else null
        // Settings → Carousel → Play opens the streaming app: the title's page in Netflix, Apple TV… when one of the
        // installed apps has it; anything else opens as before.
        if (own == null && s.playInApp) PlatformLinks.openOr(ctx, s, item) { openUsual(ctx, s, http, item, null) }
        else openUsual(ctx, s, http, item, own)
    }

    private fun openUsual(ctx: Context, s: Settings, http: Http, item: HeroItem, own: String?) {
        if (own == null && s.nuvioTarget == "alder" && !alderReady(ctx, s, title = true)) return
        val target = own ?: resolve(ctx, s)
        if (target == "alder" && own != null && !alderReady(ctx, s, title = true)) return
        try {
            val does = s.playDoes
            // (A title in progress in a Nuvio app goes on there.)
            if (does == "choose" && (own == null || own == "stremio" || own == "origin") && BestSource.choose(ctx, item)) return
            if (does == "page" || !(if (does == "app") play(ctx, target, item) else BestSource.start(ctx, s, item, target)))
                numbered(ctx, target, item.type, item.id) { ctx.startActivity(intentFor(ctx, target, item.type, item.id)); true }
        } catch (e: Exception) {
            Glog.w("Open ${item.type} ${item.id} in ${packageName(ctx, s)}", e)
            com.glasslauncher.tv.Notice.toast(ctx, I18n.say("{n} is not installed or can't open this title", NAMES[resolve(ctx, s)].orEmpty()) + " · " + I18n.tr("Settings → Accounts & profiles → Open titles in"))
            return
        }
        launched(s, http, item, pkgOf(ctx, target))
    }
    /** Home Assistant's webhook is told that a title was started, and in which app. */
    fun launched(s: Settings, http: Http, item: HeroItem, app: String) {
        if (s.haOnLaunch && s.haWebhook.startsWith("http")) {
            Bg.io("ha-hook") {
                runCatching {
                    http.post(s.haWebhook, JSONObject()
                        .put("event", "launch").put("title", item.name).put("type", item.type)
                        .put("id", item.id).put("app", app))
                }.onFailure { Glog.w("Home Assistant webhook", it) }
            }
        }
    }

    fun testWebhook(s: Settings, http: Http): String = try {
        if (!s.haWebhook.startsWith("http")) "Set the webhook URL first"
        else "Home Assistant answered HTTP " + http.post(s.haWebhook, JSONObject().put("event", "test").put("source", "glassio"))
    } catch (e: Exception) { "Failed: ${e.message}" }
}
