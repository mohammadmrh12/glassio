package com.glasslauncher.tv.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * Gemini's other helpers (his ask: "all of them"; the GitHub build only, with the person's own key), beside Your own
 * widget ([AiWidget]) and the lyrics' translation ([LyricsTr]):
 * 1. a search by description ("a heist film in space from the 90s"), 2. *Picked for you* in the Library,
 * 3. *Ask Glassio*: settings, a look, the lights or a search in plain words, 4. a look from a few words,
 * 5. *Previously on* for a series in progress, 6. what a song is about, 7. the lights by words (in 3),
 * 8. a full-time line for a match alert, 9. Health's state explained.
 * Each answer that can be kept is kept on the TV (`files/ai-cache`), so the same question is never asked twice.
 * Everything here blocks: call it off the main thread.
 */
object AiMore {
    fun on(st: Settings) = st.geminiKey.isNotBlank()

    private val INSTANT = java.util.concurrent.TimeUnit.DAYS
    private var dir: File? = null
    fun init(app: android.content.Context) { if (dir == null) dir = File(app.filesDir, "ai-cache").apply { mkdirs() }; AiWidget.init(app) }

    /** Whether a helper that works by itself may ask now: a key, not refused or over its limit, and room left in the day for the person's own asks. */
    private fun free(st: Settings) = AiWidget.ready(st.geminiKey) && AiWidget.roomToday()

    /** Why the last answer the person asked for didn't come (Gemini's refusal in plain words), or null. */
    @Volatile var why: String? = null; private set
    /** [f]'s answer for something the person asked for: a refusal's words are kept in [why]. */
    private fun <T> own(what: String, f: () -> T?): T? = try { why = null; f() }
        catch (e: AiWidget.AiError) { why = e.message; null }
        catch (e: Exception) { Glog.w("Ask Gemini: $what (${e.javaClass.simpleName})"); null }
    /** The same for a helper that works by itself: nothing is said (a stop is told once, by [AiWidget.generate]). */
    private fun <T> quiet(what: String, f: () -> T?): T? = try { f() }
        catch (e: AiWidget.AiError) { null }
        catch (e: Exception) { Glog.w("Ask Gemini: $what (${e.javaClass.simpleName})"); null }

    private fun sha(s: String) = java.security.MessageDigest.getInstance("SHA-1").digest(s.toByteArray()).joinToString("") { "%02x".format(it) }

    /** [make]'s answer, kept [days] under [key]: the same question isn't asked of Gemini again in that time. */
    private fun kept(key: String, days: Long, make: () -> String?): String? {
        val f = dir?.let { File(it, sha(key) + ".txt") }
        if (f != null && f.exists() && System.currentTimeMillis() - f.lastModified() < INSTANT.toMillis(days)) runCatching { return f.readText() }
        val v = make() ?: return null
        if (f != null) runCatching {
            f.writeText(v)
            f.parentFile?.listFiles()?.sortedByDescending { it.lastModified() }?.drop(500)?.forEach { it.delete() }
        }
        return v
    }

    private fun langName(st: Settings) = java.util.Locale(I18n.lang).getDisplayLanguage(java.util.Locale.ENGLISH).ifBlank { "English" }
    private fun obj(props: String, req: String) = JSONObject("""{"type":"OBJECT","properties":{$props},"required":[$req]}""")
    private fun ask(st: Settings, prompt: String, schema: JSONObject, own: Boolean = false): JSONObject = JSONObject(AiWidget.generate(st.geminiKey, prompt, schema, own))
    private val TEXT = obj(""""text":{"type":"STRING"}""", """"text"""")

    // ---- 1. Search by description ----

    /** Whether [q] reads as a description rather than a title: three words or more. */
    fun describes(q: String) = q.trim().split(Regex("\\s+")).size >= 3

    /** Titles that fit the words, found on TMDB (a token) or Cinemeta; marked ✦ in their faint line. Null: no answer. */
    fun searchTitles(http: Http, st: Settings, q: String): List<HeroItem>? {
        val raw = kept("search|" + q.trim().lowercase() + "|" + st.searchMovies + st.searchSeries, 14) {
            if (!free(st)) return@kept null
            quiet("search") {
                val kinds = listOfNotNull("movie".takeIf { st.searchMovies }, "series".takeIf { st.searchSeries }).joinToString(" or ")
                ask(st, """
                    Someone on a TV searches for films and series with these words: "${q.trim()}".
                    If the words name one title, give that title first. Otherwise give up to 8 real, well-known titles that fit
                    the description best ($kinds only), the best first. Use each title's original or best-known English name and
                    its first year. Never make a title up.
                """.trimIndent(), obj(""""titles":{"type":"ARRAY","items":{"type":"OBJECT","properties":{"name":{"type":"STRING"},"year":{"type":"INTEGER"},"type":{"type":"STRING","enum":["movie","series"]}},"required":["name","year","type"]}}""",
                    """"titles"""")).toString()
            }
        } ?: return null
        val a = JSONObject(raw).optJSONArray("titles") ?: return null
        val ideas = (0 until a.length()).mapNotNull { a.optJSONObject(it) }.take(8)
        return runBlocking(Dispatchers.IO) {
            ideas.map { o -> async { find(http, st, o.optString("name"), o.optInt("year"), o.optString("type")) } }.awaitAll()
        }.filterNotNull().distinctBy { it.id }.also { Glog.i("Ask Gemini: search found ${it.size} of ${ideas.size}") }
    }

    /** The title [name] of [year] (±1) and [type] as the search's own card. */
    private fun find(http: Http, st: Settings, name: String, year: Int, type: String): HeroItem? {
        if (name.isBlank()) return null
        val got = runCatching { Search.titles(http, st, name) }.getOrNull().orEmpty()
        fun y(h: HeroItem) = h.year.take(4).toIntOrNull() ?: 0
        val best = got.firstOrNull { it.type == type && (year == 0 || kotlin.math.abs(y(it) - year) <= 1) }
            ?: got.firstOrNull { it.type == type && Search.nameKey(type, it.name) == Search.nameKey(type, name) } ?: return null
        return best.copy(sub = "✦")
    }

    // ---- 2. Picked for you ----

    /** Up to 12 titles for someone who watches [seeds] (names with their kind), with why; kept a day. */
    fun picks(http: Http, st: Settings, seeds: List<String>): List<HeroItem>? {
        if (seeds.size < 2) return null
        val raw = kept("picks|" + seeds.sorted().joinToString("|") + "|" + I18n.lang, 1) {
            if (!free(st)) return@kept null
            quiet("picks") {
                ask(st, """
                    Someone watches these on their TV (titles they saved or are watching): ${seeds.joinToString("; ")}.
                    Suggest 12 other real films and series they would most likely enjoy, not in that list, a good mix, well known
                    enough to be found. For each: its best-known English name, first year, kind, and why in ${langName(st)}, at most
                    10 words (e.g. "Because you watch Severance").
                """.trimIndent(), obj(""""titles":{"type":"ARRAY","items":{"type":"OBJECT","properties":{"name":{"type":"STRING"},"year":{"type":"INTEGER"},"type":{"type":"STRING","enum":["movie","series"]},"why":{"type":"STRING"}},"required":["name","year","type","why"]}}""",
                    """"titles"""")).toString()
            }
        } ?: return null
        val a = JSONObject(raw).optJSONArray("titles") ?: return null
        val ideas = (0 until a.length()).mapNotNull { a.optJSONObject(it) }.take(12)
        return runBlocking(Dispatchers.IO) {
            ideas.map { o -> async {
                // (One title that can't be looked up leaves the others: it took the whole row with it.)
                runCatching { find(http, st, o.optString("name"), o.optInt("year"), o.optString("type"))?.let { Search.resolve(http, st, it) } }.getOrNull()
                    ?.takeIf { it.id.startsWith("tt") }
                    ?.copy(overview = o.optString("why").take(80), sub = "")
            } }.awaitAll()
        }.filterNotNull().distinctBy { it.id }.also { Glog.i("Ask Gemini: ${it.size} picks") }
    }

    // ---- 5. Previously on ----

    /** What happened up to [sub] ("S2 · E4") of [name], with nothing after it; kept 60 days. */
    fun recap(st: Settings, name: String, year: String, sub: String): String? = kept("recap|$name|$year|$sub|${I18n.lang}", 60) {
        own("recap") {
            ask(st, """
                Write a short "previously on" for the series "$name" ($year) for someone who stopped at $sub (season and episode).
                In ${langName(st)}, 4 to 6 short sentences, only what happened up to the end of the episode before that one, the
                main story and where the main characters stand. Never tell anything that happens in that episode or later.
                If you don't know the series well enough, say so in one sentence.
            """.trimIndent(), TEXT, own = true).optString("text").trim().ifBlank { null }
        }
    }

    /** A title at a glance (the Library's menu → About this movie / series). [known]: what Glassio read from the services themselves. */
    fun about(st: Settings, name: String, year: String, series: Boolean, known: String): String? = kept("about|$series|$name|$year|${I18n.lang}", 30) {
        own("about") {
            ask(st, """
                Tell about the ${if (series) "series" else "film"} "$name"${if (year.isNotBlank()) " ($year)" else ""} for someone deciding whether to watch it. In ${langName(st)},
                plain text with no markdown, each part on a line of its own that starts with its name and a colon, in this order:
                what it is about in two or three sentences with no spoilers; ${if (series) "who created it" else "the director"}; the main cast, four to six
                names each with the role; year, genres, ${if (series) "seasons and whether it has ended" else "length"}, country and language; the ratings: IMDb,
                Rotten Tomatoes (critics and audience), Metacritic, TMDB, Trakt, Letterboxd, each with its own scale; awards or what it is
                known for, in one line. Known for sure, use these as they are: ${known.ifBlank { "nothing" }}. A rating or a fact you aren't sure of is
                left out, never guessed. If you don't know the title, say so in one sentence.
            """.trimIndent(), TEXT, own = true).optString("text").trim().ifBlank { null }
        }
    }

    // ---- 6. What a song is about ----

    fun songAbout(st: Settings, title: String, artist: String, words: String): String? = kept("song|$title|$artist|${I18n.lang}", 180) {
        own("song") {
            ask(st, """
                In ${langName(st)}, in 3 to 5 short sentences: what is the song "$title" by $artist about, its feeling, and anything
                known about it worth a line. Don't quote the lyrics.${if (words.isNotBlank()) " Its words, for you only:\n" + words.take(2500) else ""}
            """.trimIndent(), TEXT, own = true).optString("text").trim().ifBlank { null }
        }
    }

    // ---- 8. A match at full time ----

    fun matchLine(st: Settings, m: Matches.Match, league: String): String? = kept("match|${m.id}|${I18n.lang}", 30) {
        if (!free(st)) return@kept null
        quiet("match") {
            val ev = m.events.joinToString("; ") { "${it.kind} ${if (it.home) m.home.name else m.away.name} ${it.who} ${it.minute}" }
            ask(st, """
                One sentence, at most 16 words, in ${langName(st)}: the story of this finished game for a TV alert.
                $league: ${m.home.name} ${m.score()} ${m.away.name}. Events: ${ev.ifBlank { "none known" }}.
                Only these facts, nothing made up.
            """.trimIndent(), TEXT).optString("text").trim().take(140).ifBlank { null }
        }
    }

    // ---- 9. Health explained ----

    fun health(st: Settings, facts: String): String? = own("health") {
        ask(st, """
            You help someone with Glassio, a home screen for their Android TV. In ${langName(st)}, in plain words for someone
            who isn't technical: is the TV OK, what (if anything) slows it or goes wrong, and the 2 or 3 things they could do,
            each a short line, naming Glassio's settings as they are named below. No more than 120 words.
            What Glassio measured:
            ${facts.take(6000)}
        """.trimIndent(), TEXT, own = true).optString("text").trim().ifBlank { null }
    }

    // ---- 3, 4 and 7: Ask Glassio ----

    /**
     * A setting Ask Glassio may change: its key, what it is, its choices (value to name), its range or free words.
     * [needs]: what it only shows with (told to Gemini). [heavy]: more work for the graphics chip (not offered on a
     * light TV). [also]: other settings its own setter writes, put back with it by *Undo*.
     */
    class Knob(val key: String, val what: String, val choices: Map<String, String>? = null, val range: IntRange? = null, val unit: String = "",
               val get: (Settings) -> String, val set: (Settings, String) -> Unit, val look: Boolean = true, val needs: String = "",
               val heavy: Boolean = false, val free: Boolean = false, val also: List<String> = emptyList())

    private val ON_OFF = mapOf("true" to "on", "false" to "off")
    private fun flag(what: String, p: kotlin.reflect.KMutableProperty1<Settings, Boolean>, look: Boolean = false, needs: String = "", heavy: Boolean = false, also: List<String> = emptyList()) =
        Knob(p.name, what, ON_OFF, get = { p.get(it).toString() }, set = { st, v -> p.set(st, v == "true") }, look = look, needs = needs, heavy = heavy, also = also)
    private fun pick(what: String, p: kotlin.reflect.KMutableProperty1<Settings, String>, c: Map<String, String>, look: Boolean = false, needs: String = "") =
        Knob(p.name, what, c, get = { p.get(it) }, set = { st, v -> p.set(st, v) }, look = look, needs = needs)
    private fun whole(what: String, p: kotlin.reflect.KMutableProperty1<Settings, Int>, r: IntRange, unit: String = "", look: Boolean = false, needs: String = "", heavy: Boolean = false, own: Boolean = false) =
        Knob(p.name, what, range = r, unit = unit, get = { p.get(it).toString() }, set = { st, v -> v.toIntOrNull()?.let { p.set(st, it.coerceIn(r)); if (own) st.ownPerf(p.name) } },
            look = look, needs = needs, heavy = heavy)
    private fun part(what: String, p: kotlin.reflect.KMutableProperty1<Settings, Float>, r: IntRange, look: Boolean = true, needs: String = "") =
        Knob(p.name, what, range = r, unit = "%", get = { Math.round(p.get(it) * 100).toString() }, set = { st, v -> v.toIntOrNull()?.let { p.set(st, it.coerceIn(r) / 100f) } }, look = look, needs = needs)
    private fun c(vararg p: Pair<String, String>) = linkedMapOf(*p)

    private const val OWN_BG = "your own background (bgMode photos or aerial)"
    private const val FLOAT = "floating icons (dockTiles on)"
    /** Whether what a setting only shows with ([Knob.needs]) is there now. */
    private fun shows(st: Settings, needs: String) = when (needs) {
        "" -> true
        OWN_BG -> st.bgMode != "carousel"
        FLOAT -> st.dockTiles
        "bgMode photos" -> st.bgMode == "photos"
        "a video background" -> st.bgMode == "aerial" || st.bgMode == "video"
        "Still or Dynamic Glass" -> st.waterLook
        "a Hue Bridge" -> st.hueIp.isNotBlank()
        else -> true
    }
    /** [needs] in a person's words. */
    private fun needWords(needs: String) = when (needs) {
        OWN_BG -> "your own background (photos or videos)"; FLOAT -> "the floating icons"; "bgMode photos" -> "photos as the background"; else -> needs }

    val KNOBS: List<Knob> by lazy { listOf(
        // The look.
        Knob("theme", "the look of the dock, icons and menus", c("water_still" to "Still Glass (clear liquid glass)", "water" to "Dynamic Glass (moving liquid glass)",
            "liquid" to "Frosted Glass", "clear" to "Clear", "amoled" to "Black AMOLED", "bow" to "Black on white"), get = { it.theme }, set = { st, v -> st.applyTheme(v) },
            also = listOf("dockStyle", "tileStyle", "menuStyle")),
        Knob("skinColor", "one colour on the glass and icons", c("none" to "no colour", "auto" to "follows the picture behind") + com.glasslauncher.tv.ui.TileColors.NAMES,
            get = { it.skinColor }, set = { st, v -> st.skinColor = v; com.glasslauncher.tv.ui.GlassTint.apply(st) }),
        Knob("skinAlpha", "how strong that colour is", range = 10..100, unit = "%", get = { Math.round(it.skinAlpha * 100).toString() },
            set = { st, v -> v.toIntOrNull()?.let { st.skinAlpha = it.coerceIn(10, 100) / 100f; com.glasslauncher.tv.ui.GlassTint.apply(st) } }),
        flag("the colour also on the island, menu and buttons", Settings::tilesEverywhere, look = true),
        whole("glass blur", Settings::blurRadius, 0..80, look = true, heavy = true),
        whole("how much the glass edges bend", Settings::refraction, 0..40, "dp", look = true, heavy = true, own = true),
        flag("blur on the clear glass", Settings::waterBlur, look = true, needs = "Still or Dynamic Glass", heavy = true),
        flag("every icon bends the picture at its edges", Settings::iconRefract, look = true, heavy = true),
        part("a light along the top of the glass", Settings::glassSheen, 0..200),
        flag("bold writing", Settings::boldText, look = true),
        whole("how round the corners are", Settings::cornerRadius, 0..40, "dp", look = true),
        flag("square corners", Settings::squareCorners, look = true),
        pick("the glass over a video background", Settings::videoGlass, c("bent" to "bends the video", "clear" to "see-through"), look = true, needs = "a video background"),
        // The dock and its icons.
        pick("where the dock is", Settings::dockPos, c("bottom" to "at the bottom", "center" to "in the middle", "left" to "a column on the left"), look = true, needs = OWN_BG),
        part("the dock's size", Settings::dockScale, 60..100),
        whole("apps in a row of the dock", Settings::dockColumns, 4..10, look = true),
        flag("the dock as one strip that slides (off: rows that open)", Settings::dockStrip, look = true),
        flag("floating icons with no dock behind", Settings::dockTiles, look = true),
        pick("the floating icons' shape", Settings::tilesShape, c("square" to "square", "round" to "round", "wide" to "wide", "logo" to "the logo alone"), look = true, needs = FLOAT),
        part("the floating icons' size", Settings::tilesSize, 50..100, needs = FLOAT),
        flag("hide the dock until it is needed", Settings::dockHide, look = true),
        flag("colour on focus: icons white until selected", Settings::focusColor, look = true),
        pick("the selected icon's look", Settings::focusLook, c("glass" to "the theme's glass", "deepen" to "its plate deepens", "rim" to "a line round it", "rimIcon" to "a line in the icon's colour",
            "light" to "a light plate", "dark" to "a dark plate", "amoled" to "a black plate"), look = true),
        pick("what grows when an icon is selected", Settings::tileZoom, c("tile" to "the whole icon", "icon" to "the picture inside", "off" to "nothing"), look = true),
        pick("the glow round the selected icon", Settings::glow, c("off" to "none", "color" to "its own colour", "white" to "white"), look = true),
        pick("how an app opens", Settings::launchFx, c("none" to "at once", "slide" to "like the carousel's slide", "zoom" to "zoom", "fade" to "fade", "crt" to "old TV",
            "flip" to "3D flip", "retro" to "retro pixels", "mac" to "like a Mac's dock", "random" to "another each time"), look = true),
        // The background and the large clock.
        Knob("bgMode", "the background", c("carousel" to "the titles' pictures (carousel)", "photos" to "photos", "aerial" to "videos"),
            get = { it.bgMode }, set = { st, v -> st.bgMode = v }),
        pick("where the photos come from", Settings::photoSource, com.glasslauncher.tv.data.Photos.SOURCES.filter { it.first !in setOf("unsplash", "pexels", "pixabay", "mine", "favs") }.toMap(),
            look = true, needs = "bgMode photos"),
        flag("the large clock", Settings::bgClock, look = true, needs = OWN_BG),
        pick("the large clock's look", Settings::bgClockStyle, c("theme" to "with the theme", "still" to "Still Glass", "white" to "white"), look = true, needs = OWN_BG),
        flag("the large clock with hands (analog)", Settings::bgClockAnalog, look = true, needs = OWN_BG),
        flag("tall digits", Settings::bgClockTall, look = true, needs = OWN_BG),
        part("the large clock's size", Settings::bgClockSize, 60..160, needs = OWN_BG),
        flag("the large clock in the look's colour", Settings::tilesClock, look = true, needs = OWN_BG),
        flag("Continue Watching cards above the dock", Settings::bgContinue, needs = OWN_BG),
        flag("the widgets' row above every app", Settings::widgetsRowAlways, look = true, needs = OWN_BG),
        // The top of the home screen.
        flag("a small clock at the top", Settings::showClock, look = true),
        flag("the date beside it", Settings::showDate, look = true),
        pick("the top clock's side", Settings::clockPos, c("left" to "left", "right" to "right"), look = true),
        flag("24-hour time", Settings::clock24h, look = true),
        pick("weather at the top", Settings::weatherMode, c("off" to "off", "temp" to "the temperature", "condition" to "the sky", "city" to "the city", "all" to "all of it")),
        flag("Fahrenheit", Settings::weatherF),
        Knob("weatherCity", "the weather's city (a city's name; empty = by the TV's time zone)", get = { it.weatherCity }, set = { st, v -> st.weatherCity = v.take(40) }, look = false, free = true),
        // The carousel.
        flag("the carousel's slides change by themselves", Settings::heroAutoplay),
        flag("the Home button goes back to the carousel's first title", Settings::homeFirstSlide),
        flag("Play starts the title at once (the best source, in Stremio, Stremio Origin or Nuvio) in place of opening its page", Settings::playAtOnce),
        flag("with Play starting the title: the person chooses the source from a list, and Stremio or Stremio Origin plays it", Settings::playChoose),
        flag("with Play starting the title: the app it opens in picks the source itself, by its own settings", Settings::playApp),
        pick("which source is the best one", Settings::srcFirst, c("best" to "the best picture", "small" to "a smaller file, sooner there", "addon" to "the add-ons' own order")),
        flag("badges under the carousel's title: what its best source is (4K, Dolby Vision, REMUX, size, add-on)", Settings::srcBadges),
        pick("those badges' place", Settings::badgePlace, c("facts" to "under the year and genre", "play" to "right above Play", "services" to "beside the platforms"), look = true),
        pick("those badges' look", Settings::badgeStyle, c("outline" to "outlined", "light" to "white", "dark" to "black", "glass" to "glass", "clear" to "see-through, no plate", "colour" to "in colours", "text" to "plain writing"), look = true),
        pick("details on the Library's posters", Settings::posterInfo, c("off" to "none", "line" to "genre, year and rating in one line", "scores" to "critics' scores side by side"), look = true),
        pick("the look of the posters' badges", Settings::posterBadgeStyle, c("light" to "white", "dark" to "black", "glass" to "glass", "outline" to "outlined", "clear" to "see-through, no plate", "colour" to "in colours"), look = true),
        pick("where they change by themselves", Settings::heroAutoplayWhere, c("always" to "always", "carousel" to "only while the carousel is selected")),
        whole("seconds a slide stays", Settings::heroIntervalSec, 4..60, "s"),
        whole("how long a slide's change takes", Settings::transitionMs, 100..2000, "ms", look = true, own = true),
        pick("the slide's animation", Settings::slideAnim, c("apple" to "Apple TV's", "slide" to "push", "fade" to "fade"), look = true),
        pick("a title's name", Settings::titleMode, c("logo" to "its logo", "text" to "writing", "hidden" to "hidden"), look = true),
        flag("the year, rating and service under the title", Settings::showMeta, look = true),
        flag("the genres under the title", Settings::showGenres, look = true),
        flag("the story under the title", Settings::showSynopsis, look = true),
        pick("the carousel's dots", Settings::dotsMode, c("liquid" to "glass drops", "window" to "dots on a pill", "progress" to "a progress line", "hidden" to "hidden"), look = true),
        pick("the carousel's buttons", Settings::heroButtonLook, c("dark" to "dark, like Apple TV", "theme" to "in the theme's look"), look = true),
        pick("the carousel's dark shades", Settings::carouselShade, c("on" to "on", "off" to "off"), look = true),
        flag("shuffle the carousel's titles", Settings::shuffle),
        flag("new titles first", Settings::newFirst),
        // Music.
        flag("the music island at the top", Settings::musicIsland, look = true),
        part("the island's size", Settings::islandScale, 50..130),
        flag("the island joined to the top edge", Settings::islandAttached, look = true),
        flag("the player above the dock while a song plays (Music mode)", Settings::musicMode),
        flag("a song's words beside the player (lyrics)", Settings::lyricsOn),
        flag("the lyrics' translation under each line", Settings::lyricsTranslate),
        flag("lyrics on the video screensaver", Settings::lyricsSaver),
        // Widgets.
        flag("widgets", Settings::widgetsOn),
        flag("Widget home: the widgets' board as the home screen", Settings::widgetsHomeMode),
        pick("what the Widgets icon in the dock shows", Settings::widgetsDockPage, c("row" to "a row above the dock", "board" to "the board")),
        part("the widgets' size on the board", Settings::widgetsScale, 60..110, look = false),
        flag("widgets over other apps (the Widgets button)", Settings::widgetsOverApps),
        flag("the widgets' row on the screensaver", Settings::widgetsOnSaver),
        // The menu's rows.
        flag("Search in the menu", Settings::menuSearch), flag("Sleep timer in the menu", Settings::menuSleep), flag("VPN in the menu", Settings::menuVpn),
        flag("Clean and speed up in the menu", Settings::menuClean), flag("Widgets in the menu", Settings::menuWidgets), flag("Camera in the menu", Settings::menuCamera),
        flag("Manage from phone in the menu", Settings::menuPhone), flag("TV info in the menu", Settings::menuSys), flag("the greeting in the menu", Settings::menuHello),
        flag("Library in the menu", Settings::menuLibrary), flag("Recent apps in the menu", Settings::menuRecents), flag("Inputs in the menu", Settings::menuInputs),
        flag("Bluetooth in the menu", Settings::menuBluetooth), flag("Themes in the menu", Settings::menuThemes), flag("Background in the menu", Settings::menuBackground),
        flag("Screensaver in the menu", Settings::menuSaver), flag("Ask Glassio in the menu", Settings::menuAsk),
        // Search and the Library.
        flag("the search", Settings::searchOn),
        flag("search by description with Gemini", Settings::searchAi),
        flag("YouTube videos in the search", Settings::searchYoutube),
        flag("music in the search", Settings::searchMusic),
        flag("Popular this week in the empty search", Settings::searchTrending),
        flag("only titles on my services in the search", Settings::searchMine),
        pick("a title's card in the search", Settings::searchShape, c("card" to "wide", "poster" to "tall")),
        flag("Picked for you in the Library (Gemini)", Settings::libraryAi),
        flag("Continue Watching in the Library", Settings::libraryCw),
        whole("posters in a row of the Library", Settings::libraryColumns, 3..8),
        pick("Continue Watching in the carousel", Settings::continueMode, c("first" to "first", "off" to "off")),
        flag("an app's own rows above the dock (channels)", Settings::channelsOn),
        flag("an app's catalogs in the carousel while it is selected", Settings::appCatalogsOn),
        // The screensaver.
        Knob("saverMode", "what the screensaver shows", c("aerial" to "videos", "photos" to "photos", "slideshow" to "the titles' posters", "trailer" to "trailers", "system" to "the TV's own"),
            get = { it.saverMode }, set = { st, v -> st.saverMode = v }, look = false),
        Knob("idleSeconds", "the screensaver starts after", c("0" to "never", "30" to "30 s", "60" to "1 min", "120" to "2 min", "300" to "5 min",
            "600" to "10 min", "900" to "15 min", "1800" to "30 min"), get = { it.idleSeconds.toString() }, set = { st, v -> v.toIntOrNull()?.let { st.idleSeconds = it } }, look = false),
        flag("One player: the screensaver plays on the home screen itself", Settings::saverInHome, also = listOf("saverMode")),
        flag("the large clock on the screensaver", Settings::saverBigClock),
        flag("its clock with hands (analog)", Settings::saverClockAnalog),
        flag("the small clock on the screensaver", Settings::saverClock),
        pick("the small clock's style there", Settings::saverStyle, c("apple" to "Apple's, in a corner", "netflix" to "Netflix's lines")),
        flag("the date on the screensaver", Settings::saverDate), flag("the weather on the screensaver", Settings::saverWeather),
        flag("shuffle the screensaver's videos", Settings::saverShuffle), flag("a fade between its videos", Settings::saverFade),
        whole("the screensaver videos' own sound", Settings::saverSound, 0..100, "%"),
        flag("your music on the screensaver", Settings::saverMusic),
        flag("▼ on the screensaver opens the widgets", Settings::saverDownWidgets),
        // The rest.
        flag("the Hue lights follow the screen's colours", Settings::hueOn, needs = "a Hue Bridge"),
        whole("those colours' brightness", Settings::hueBri, 5..100, "%", needs = "a Hue Bridge"),
        Knob("perfMode", "the performance mode", c("auto" to "Auto (Glassio chooses for this TV)", "lite" to "Lite (the same look, less work)", "performance" to "Performance (the lightest)",
            "balanced" to "Balanced", "quality" to "Quality (the heaviest)"), get = { it.perfMode }, set = { st, v -> st.applyMode(v) }, look = false,
            also = listOf("imageQuality", "prefetchDepth", "transitionMs", "refraction", "heroGallery", "galleryShots", "glassRes", "pageScale", "slideAnim", "memTier", "saverQuality",
                "cacheMb", "heroAutoplayWhere")),
        Knob("lang", "Glassio's language", c("auto" to "the TV's") + I18n.LANGS, get = { it.lang }, set = { st, v -> st.lang = v }, look = false),
    ) }

    /** The settings each of the last asks touched, with their earlier stored forms, newest last: *Undo*, one ask at a time. */
    private val undos = ArrayList<List<Pair<String, String>>>()

    fun undoLast(app: com.glasslauncher.tv.GlassApp): Boolean {
        val u = synchronized(undos) { if (undos.isEmpty()) return false else undos.removeAt(undos.lastIndex) }
        val st = app.settings
        u.forEach { (k, raw) -> st.restoreRaw(k, raw) }
        com.glasslauncher.tv.ui.GlassTint.apply(st)
        // (Put back past their setters: what a setter does besides saving is done here.)
        if (u.any { it.first == "lang" }) I18n.lang = st.langNow
        if (u.any { it.first == "idleSeconds" }) SystemSetup.matchTvSaver(app)
        return true
    }

    /** One thing to do now: [what] and its [arg]. */
    class Act(val what: String, val arg: String)

    /** What Ask Glassio understood: settings, lights, a search, things to do, what to say, and what it asked for that isn't offered. */
    class Plan(val say: String, val settings: List<Pair<Knob, String>>, val lights: List<JSONObject>, val search: String, val acts: List<Act>, val dropped: List<String>)

    private val ACTS = listOf("open_app", "open", "find_setting", "music", "music_app", "sleep_timer", "clean", "vpn", "next_background", "next_slide",
        "shuffle_carousel", "continue", "input", "widget", "home", "undo")
    private val SCREENS = listOf("library", "menu", "widgets", "search", "apps folder", "recent apps", "inputs", "cameras", "multi-view", "corner camera", "screensaver",
        "profiles", "what's new")

    /** What Glassio is and where things are, for questions ("how do I…", "where is…"). */
    private val GUIDE = """
        You are Glassio's own assistant. Glassio is an Apple TV style home screen (launcher) for Android TV and Google TV.
        On its home screen: the carousel of films and series from the person's catalogs (or their own background: a
        picture, photos or videos), the dock of apps at the bottom, the side menu at the top right, the Library below
        the dock (Continue Watching, saved titles, services' rows), the widgets' board and row, the music player and
        its island at the top, and Glassio's own screensaver.
        The remote: OK opens; hold OK on an app, a title or a widget for its options; Back goes back; ▲ from the dock
        goes to the carousel, or to the menu with your own background; ▼ from the dock opens the Library; ▲ on the
        screensaver opens the island; hold OK on the screensaver for its video's options.
        Glassio settings (the round button at the top right, or the menu's row) has these sections:
        - Accounts & profiles: Nuvio, Stremio, Trakt, Simkl, Jellyfin sign-ins; profiles, their PIN.
        - Catalogs & add-ons: which catalogs fill the carousel, add-ons, catalogs for apps, Play opens the streaming app, country.
        - Continue Watching & Library: the search, Continue Watching's sources, the Library's rows, Picked for you.
        - Carousel: slides, titles' look, buttons, trailers, shade.
        - Dock & icons: the dock's style, size and place, floating icons, icon packs, the selected icon, arranging apps, the Apps folder.
        - Look, menu & widgets: themes, colour, glass, the menu's items, widgets and live alerts, the Gemini key, Ask Glassio, language.
        - Background & screensaver: the background (titles, a picture, photos, videos), the large clock, the screensaver's type, start time, videos and sound.
        - Music & app rows: Music mode, the island, lyrics and their translation, apps' own rows (channels).
        - Smart home: Hue lights, cameras, multi-view, the doorbell, Home Assistant.
        - System: remote buttons, Manage from phone, the Home button and start, TV access (ADB), performance and Health, sleep timer, clean and speed up, the VPN app, backup and restore, sync between TVs, unneeded apps.
        - About: updates, report a problem.
        Where the things people ask for most are:
        - the screensaver's videos, collections, quality, sound: Background & screensaver → Videos;
        - the wallpaper (photos, videos, a picture): Background & screensaver → Background; its clock: → Large clock;
        - hide or arrange apps: Dock & icons → Arrange apps (or hold OK on an app in the dock);
        - colours and themes: Look, menu & widgets → Theme and Colour; a look shared as a code: → Share this look;
        - what the side menu shows: Look, menu & widgets → Menu items;
        - widgets and alerts for matches and prayer times: Look, menu & widgets → Widgets, Live alerts;
        - remote buttons' jobs (press, double press, hold): System → Remote buttons;
        - a slow TV: System → Performance (Mode, Recommended for this TV), Health, Clean and speed up;
        - profiles and a PIN: Accounts & profiles; catalogs in the carousel: Catalogs & add-ons;
        - lyrics and the music player: Music & app rows; lights and cameras: Smart home.
        What you can do yourself, here and now: change the settings listed for you (look, dock, carousel, clock,
        widgets, menu rows, search, screensaver, performance mode, language), switch the Hue lights, open any app or
        any of Glassio's screens, find a film or series by its name or by a description, play / pause / skip the music or
        start a music app, set a sleep timer, clean the TV, switch the VPN, change the background or the carousel's
        title, continue something from Continue Watching, switch a TV input, and make a new widget from a few words.
        When someone asks what you can do, name six to eight of these as short examples they could say.
        Glassio plays nothing itself: a title opens in an app (Nuvio, Stremio, Netflix, Jellyfin …). It can't install
        apps, change the TV's volume or Wi-Fi, or read what other apps show. You have no live data (news, scores,
        prices) beyond what is listed for you.
    """.trimIndent()

    /** What is on this TV now, for the question (names only: never an address, a key or an account's name). */
    private fun context(app: com.glasslauncher.tv.GlassApp): String {
        val st = app.settings
        val l = ArrayList<String>()
        fun add(k: String, v: String) { if (v.isNotBlank()) l += "- $k: $v" }
        runCatching {
            add("Now", java.time.format.DateTimeFormatter.ofPattern("EEEE d MMMM yyyy, HH:mm", java.util.Locale.ENGLISH).format(java.time.ZonedDateTime.now()))
            add("The TV", android.os.Build.MANUFACTURER + " " + android.os.Build.MODEL + ", Android " + android.os.Build.VERSION.RELEASE + ", Glassio " + com.glasslauncher.tv.BuildConfig.VERSION_NAME)
            add("Apps (open_app takes one of these names)", app.apps.ordered(includeHidden = true).filter { !it.pkg.contains(":") }.take(70).joinToString(", ") { it.label })
            add("Music apps (music_app)", com.glasslauncher.tv.ui.installedMusicApps(app).joinToString(", ") { it.second })
            add("The song", NowPlaying.track.value?.let { t -> (if (t.playing) "playing: " else "paused: ") + t.title + (if (t.artist.isNotBlank()) " by " + t.artist else "") + " in " + NowPlaying.appLabel(t.pkg) } ?: "none")
            com.glasslauncher.tv.ui.HeroNow.item.value?.let { add("The title on the carousel now", it.name + (if (it.year.isNotBlank()) " (" + it.year + ")" else "")) }
            add("Continue Watching (continue takes one of these names)", app.cw.items.value.take(12).joinToString("; ") { it.name + (if (it.sub.isNotBlank()) " " + it.sub else "") })
            add("TV inputs (input)", Inputs.list.value.joinToString(", ") { it.label })
            // (Only the Home Assistant devices chosen in Glassio: the Home page's, the widgets', the alerts'.)
            if (com.glasslauncher.tv.net.HaHome.ready(app)) add("Home Assistant devices (home takes one of these names)",
                com.glasslauncher.tv.net.HaHome.known(app).take(40).joinToString("; ") { (id, n) -> n + " [" + id.substringBefore('.') + ", " + (com.glasslauncher.tv.net.HaHome.state(id).value?.state ?: "?") + "]" })
            add("Widgets on the board", com.glasslauncher.tv.ui.Widgets.list(st).map { it.kind }.distinct().joinToString(", "))
            add("Signed in", listOfNotNull("Nuvio".takeIf { app.library.nuvio.connected }, "Trakt".takeIf { app.cw.trakt.connected }, "Stremio".takeIf { app.cw.stremio.connected },
                "Simkl".takeIf { app.cw.simkl.connected }).joinToString(", ").ifBlank { "nothing" })
            add("Cameras", if (st.cameras.isEmpty()) "none" else "${st.cameras.size}")
            add("VPN", if (Vpn.active(app)) "on" else "off")
            add("Sleep timer", SleepTimer.label())
            add("A TMDB key", if (st.tmdbToken.isBlank()) "not set" else "set")
        }.onFailure { Glog.w("Ask Glassio: context (${it.javaClass.simpleName})") }
        return l.joinToString("\n")
    }

    /** The bridge's rooms and each one's scenes (id to name), kept five minutes: asked once, not at every question. */
    @Volatile private var hueKept: Triple<Long, List<Hue.Group>, Map<String, List<Pair<String, String>>>>? = null
    private fun hue(st: Settings): Pair<List<Hue.Group>, Map<String, List<Pair<String, String>>>> {
        if (st.hueIp.isBlank() || st.hueUser.isBlank()) return emptyList<Hue.Group>() to emptyMap()
        hueKept?.takeIf { System.currentTimeMillis() - it.first < 300_000 }?.let { return it.second to it.third }
        val rooms = runCatching { Hue.groups(st.hueIp, st.hueUser) }.getOrDefault(emptyList()).take(8)
        val scenes = rooms.associate { g -> g.id to runCatching { Hue.scenes(st.hueIp, st.hueUser, g.id) }.getOrDefault(emptyList()).take(12) }
        if (rooms.isNotEmpty()) hueKept = Triple(System.currentTimeMillis(), rooms, scenes)
        return rooms to scenes
    }

    /** Gemini's [v0] as [k] takes it: a choice by its key or its name, whatever the case; a number with or without its unit, kept in range. Null: not one of them. */
    private fun fit(k: Knob, v0: String): String? {
        val v = v0.trim()
        if (k.free) return v.take(60)
        k.choices?.let { c ->
            c.keys.firstOrNull { it == v }?.let { return it }
            c.keys.firstOrNull { it.equals(v, true) }?.let { return it }
            c.entries.firstOrNull { it.value.equals(v, true) || it.value.startsWith("$v ", true) || it.value.substringBefore(" (").equals(v, true) }?.let { return it.key }
            if (c === ON_OFF) return when (v.lowercase()) { "on", "yes", "1", "enabled", "enable" -> "true"; "off", "no", "0", "disabled", "disable" -> "false"; else -> null }
            return null
        }
        val r = k.range ?: return null
        val d = v.replace(',', '.').filter { it.isDigit() || it == '.' || it == '-' }.toDoubleOrNull() ?: return null
        // ("0.5" for a percent is a half.)
        val n = if (k.unit == "%" && '.' in v && d <= 1.0 && r.last >= 50) d * 100 else d
        return Math.round(n).toInt().coerceIn(r.first, r.last).toString()
    }

    /**
     * [words] as a plan (blocking: Gemini, and the bridge's rooms). [lookOnly]: only the look's settings (Describe a
     * look). [history]: the questions and answers before it in the same window. Null with the reason on failure.
     */
    fun plan(app: com.glasslauncher.tv.GlassApp, words: String, lookOnly: Boolean, history: List<Pair<String, String>> = emptyList()): Pair<Plan?, String?> {
        val st = app.settings
        // (Answered in the words' own language when they aren't in Latin letters: Arabic words get Arabic.)
        val talk = if (words.any { it.code > 0x24F && it.isLetter() }) "the same language as their words" else langName(st)
        val knobs = KNOBS.filter { (!lookOnly || it.look) && !(it.heavy && st.lean) }
        val list = knobs.joinToString("\n") { k ->
            "- ${k.key}: ${k.what}; now ${k.get(st).let { if (it.startsWith("https://")) "(a look made by others)" else it }.ifBlank { "(empty)" }}; " + (when {
                k.free -> "any short words"
                k.choices === ON_OFF -> "true or false"
                k.choices != null -> k.choices.entries.joinToString(", ", "one of ") { "${it.key} (${it.value})" }
                else -> "a whole number ${k.range!!.first}-${k.range.last}${k.unit}"
            }) + (if (k.needs.isNotBlank()) "; shows only with ${k.needs}" else "")
        }
        val (rooms, scenes) = if (lookOnly) emptyList<Hue.Group>() to emptyMap() else hue(st)
        val before = history.takeLast(3).joinToString("\n") { (q, a) -> "They asked: \"${q.take(200)}\"\nYou answered: \"${a.take(300)}\"" }
        val prompt = if (lookOnly) """
            Someone describes how they want their TV's home screen (Glassio) to look: "$words".
            ${if (before.isNotBlank()) "Earlier in this conversation:\n$before\n" else ""}
            Choose the settings below that make that look, a few that matter (usually 3 to 8), with values from their
            choices. A setting that only shows with something else: set that too.
            "say": one short sentence in $talk on the look made. "lights" and "actions" empty, "search" "".
            Settings:
            $list
        """.flat() else """
            Someone asks their TV, in their own words: "$words".
            ${if (before.isNotBlank()) "Earlier in this conversation (\"it\", \"more\", \"again\", \"put it back\" refer to this; what stands in square brackets is what Glassio did then, not words of yours: never write such brackets):\n$before\n" else ""}
            What is on this TV now:
            ${context(app)}

            Do what they ask with the five things below, and nothing they didn't ask for.
            1. "settings": change Glassio's settings: only keys from the list at the end, each with a value from its
               choices or its range. A setting that only shows with another setting that is off: set that one too
               (a floating icons' shape: dockTiles true; the analog clock: bgClock true). The kind of background
               (bgMode) is the person's own choice: change it only when they ask for another background, and when what
               they asked for needs it, set the rest and say in "say" what it shows with. Use only the keys written in the list, spelled as they are; a wish that
               takes several settings gets all of them (round floating icons, smaller: dockTiles, tilesShape and
               tilesSize). "A bit" bigger or smaller is one step of about a tenth of its range.
               A TV that feels slow or heavy: perfMode lite (performance when they want the lightest), with the
               clean action.
            2. "lights": ${if (rooms.isEmpty()) "no Hue lights here: always empty." else "the Hue lights. Rooms: " + rooms.joinToString("; ") { g -> g.name + (scenes[g.id]?.takeIf { it.isNotEmpty() }?.joinToString(", ", " (scenes: ", ")") { it.second } ?: "") } +
                ". For each room asked for: \"power\" on / off / same, \"brightness\" 1-100 or -1 to keep it, \"scene\" one of its scenes or \"\"."}
            3. "search": words to search films and series with, when they want to find or watch something: a title, or
               a description of three words or more (Glassio then finds the titles that fit it: for a mood or a kind
               write such a description, "calm feel-good nature documentary", never one word). "" otherwise. The
               search opens by itself: no "open" action for it. "Play something" with no film or series meant is
               music: the music action alone, with "search" left "" (never both for one wish).
            4. "actions": things to do now, in order, each {"do", "arg"}:
               open_app (arg: an app's name from the list above), open (arg: one of ${SCREENS.joinToString()}; or
               "settings: " and a section's name), find_setting (arg: one or two words of a setting's name: opens
               Glassio settings searching for them; use it when they ask to be taken to a setting; for "where is" or
               "how do I" questions say the way in "say" and open that section with open),  music (arg: play, pause, next,
               previous or stop), music_app (arg: a music app's name: plays in it), sleep_timer (arg: minutes; 0 turns
               it off), clean (clears apps' caches and closes background apps), vpn (arg: on or off),
               next_background (the next photo or video behind), next_slide (the carousel's next title),
               shuffle_carousel, continue (arg: a name from Continue Watching: opens it where it was left),
               input (arg: a TV input's name), home (arg: "<a Home Assistant device's name from the list above>: <what>",
               what being on, off, toggle, run (a scene or script), open, close, stop, lock, a level like 40% (a
               light's brightness, a blind's place, a volume) or degrees like 22 (a thermostat); one action a
               device; a lock is never unlocked from here: say so), widget (arg: what a new widget should show, in a few words: Glassio
               makes it and puts it on the board), undo (puts back the settings your last answer changed: for "undo",
               "put it back", "I liked it before"; never set them back by hand).
            5. "say", in $talk:
               - they asked for something done: one short sentence on what you did; when nothing here does it, say so
                 plainly and name the nearest thing Glassio can do;
               - they asked a question about Glassio (how, where, what can you do): answer it in up to 70 words from
                 what you know of Glassio, naming its settings' sections as they are named;
               - any other question: a short answer from what you know, and say when you aren't sure.
               Never say you did something that isn't in your "settings", "lights", "search" or "actions".
            Settings:
            $list
        """.flat()
        val schema = obj(""""say":{"type":"STRING"},"settings":{"type":"ARRAY","items":{"type":"OBJECT","properties":{"key":{"type":"STRING"},"value":{"type":"STRING"}},"required":["key","value"]}},
            "lights":{"type":"ARRAY","items":{"type":"OBJECT","properties":{"room":{"type":"STRING"},"power":{"type":"STRING","enum":["on","off","same"]},"brightness":{"type":"INTEGER"},"scene":{"type":"STRING"}},"required":["room","power","brightness","scene"]}},
            "search":{"type":"STRING"},
            "actions":{"type":"ARRAY","items":{"type":"OBJECT","properties":{"do":{"type":"STRING","enum":${JSONArray(ACTS)}},"arg":{"type":"STRING"}},"required":["do","arg"]}}""",
            """"say","settings","lights","search","actions"""")
        return try {
            val t0 = System.currentTimeMillis()
            val j = JSONObject(AiWidget.generate(st.geminiKey, prompt, schema, own = true, system = GUIDE, think = true))
            val took = (System.currentTimeMillis() - t0) / 100 / 10.0
            val sets = j.optJSONArray("settings") ?: JSONArray()
            val dropped = ArrayList<String>()
            val chosen = (0 until sets.length()).mapNotNull { sets.optJSONObject(it) }.mapNotNull { o ->
                val name = o.optString("key").trim()
                val k = knobs.firstOrNull { it.key == name } ?: knobs.firstOrNull { it.key.equals(name, true) } ?: run { dropped += name; return@mapNotNull null }
                val v = fit(k, o.optString("value")) ?: run { dropped += k.what; return@mapNotNull null }
                if (v != k.get(st)) k to v else null
            }.distinctBy { it.first.key }
            val l = j.optJSONArray("lights") ?: JSONArray()
            val lights = (0 until l.length()).mapNotNull { l.optJSONObject(it) }.mapNotNull { o ->
                val g = rooms.firstOrNull { it.name.equals(o.optString("room").trim(), true) } ?: return@mapNotNull null
                val scene = o.optString("scene").trim()
                o.put("id", g.id).put("sceneId", scenes[g.id]?.firstOrNull { it.second.equals(scene, true) }?.first.orEmpty())
            }
            val a = j.optJSONArray("actions") ?: JSONArray()
            val acts = if (lookOnly) emptyList() else (0 until a.length()).mapNotNull { a.optJSONObject(it) }.map { Act(it.optString("do"), it.optString("arg").trim().take(200)) }
                .filter { it.what in ACTS }.take(4)
            val search = if (lookOnly) "" else j.optString("search").trim().take(120)
            Glog.i("Ask Glassio: ${chosen.size} settings${if (dropped.isNotEmpty()) " (${dropped.size} not taken)" else ""}, ${lights.size} rooms, ${acts.size} actions${if (search.isNotBlank()) ", a search" else ""} (Gemini $took s, ${prompt.length} letters asked)")
            Plan(j.optString("say").trim(), chosen, lights, search, acts, dropped) to null
        } catch (e: AiWidget.AiError) { null to e.message }
        catch (e: Exception) { Glog.w("Ask Glassio (${e.javaClass.simpleName})"); null to "Gemini didn't answer" }
    }

    /** QA (`ask_plan`): what Gemini would have Glassio do for [words], in the log, with nothing done. */
    fun qaPlan(app: com.glasslauncher.tv.GlassApp, words: String): String {
        val (p, err) = plan(app, words, false)
        if (p == null) return "failed: $err"
        return "say=\"${p.say}\" settings=[${p.settings.joinToString { it.first.key + "=" + it.second }}] lights=[${p.lights.joinToString { it.optString("room") + ":" + it.optString("power") + ":" + it.optInt("brightness") + ":" + it.optString("scene") }}] " +
            "acts=[${p.acts.joinToString { it.what + ":" + it.arg }}] search=\"${p.search}\" dropped=${p.dropped}"
    }

    /** The plan's settings, on the main thread; what they were is kept for *Undo*. */
    private fun applySettings(app: com.glasslauncher.tv.GlassApp, p: Plan) {
        if (p.settings.isEmpty()) return
        val st = app.settings
        synchronized(undos) {
            undos += p.settings.flatMap { (k, _) -> listOf(k.key) + k.also }.distinct().map { it to st.rawOf(it) }
            while (undos.size > 8) undos.removeAt(0)
        }
        p.settings.forEach { (k, v) -> runCatching { k.set(st, v) }.onFailure { Glog.w("Ask Glassio: ${k.key}", it) } }
        if (p.settings.any { it.first.key == "idleSeconds" }) SystemSetup.matchTvSaver(app)
    }

    /**
     * The plan's lights, on the main thread, the way the Hue card does them: one command a second a room, a room that
     * follows the screen's colours keeps following them (its brightness is the colours' own), off or a scene takes
     * it out of them until it is on again.
     */
    private fun applyLights(app: com.glasslauncher.tv.GlassApp, p: Plan): List<String> = p.lights.mapNotNull { o ->
        val id = o.optString("id"); val H = com.glasslauncher.tv.ui.HueLight
        val b = o.optInt("brightness", -1)
        val room = o.optString("room")
        when {
            o.optString("sceneId").isNotBlank() -> { H.scene(app, id, o.optString("sceneId")); "$room: ${o.optString("scene")}" }
            o.optString("power") == "off" -> { H.off(app, id); "$room: off" }
            b in 1..100 && (o.optString("power") == "on" || H.state(id).value?.on != true) -> { H.on(app, id, b); "$room: $b%" }
            b in 1..100 -> { H.brightness(app, id, b); "$room: $b%" }
            o.optString("power") == "on" -> { if (H.state(id).value?.on != true) H.toggle(app, id, room); "$room: on" }
            else -> null
        }
    }

    private fun same(a: String, b: String) = a.trim().equals(b.trim(), true)
    private fun <T> named(all: List<T>, arg: String, name: (T) -> String): T? =
        all.firstOrNull { same(name(it), arg) } ?: all.firstOrNull { name(it).contains(arg.trim(), true) } ?: all.firstOrNull { arg.contains(name(it), true) && name(it).length > 2 }

    /** A prompt written indented in the code, as it is sent: each line from its first letter (the parts put into it start at the margin, so trimIndent leaves the rest as it is). */
    private fun String.flat() = lines().joinToString("\n") { it.trim() }.trim()

    /** Does one thing (main thread). The line that says so, or null when it couldn't; [leaves]: the Ask window goes for what it opened. */
    private fun act(app: com.glasslauncher.tv.GlassApp, a: Act, leaves: () -> Unit): String? {
        val st = app.settings
        fun job(action: String, label: String = "") = RemoteMap.run(app, RemoteMap.Map(0, action, label))
        fun settingsAt(i: Int) { app.requestSettings.intValue = i; app.requestSettingsRev.intValue++ }
        return when (a.what) {
            "open_app" -> named(app.apps.ordered(includeHidden = true).filter { !it.pkg.contains(":") }, a.arg) { it.label }?.let { e -> leaves(); job("app:" + e.pkg, e.label); "Opened ${e.label}" }
            "open" -> {
                val w = a.arg.lowercase()
                when {
                    w.startsWith("settings") -> {
                        val sec = w.substringAfter(':', "").trim()
                        val i = com.glasslauncher.tv.ui.CATEGORY_ORDER.indexOfFirst { it.equals(sec, true) || (sec.length > 3 && it.contains(sec, true)) }
                        leaves(); settingsAt(if (i >= 0) i else st.settingsLastCat.coerceIn(0, com.glasslauncher.tv.ui.CATEGORY_ORDER.size - 1)); "Opened Glassio settings"
                    }
                    w == "library" -> { leaves(); settingsAt(101); "Opened the Library" }
                    w == "menu" -> { leaves(); settingsAt(100); "Opened the menu" }
                    w == "widgets" -> { leaves(); com.glasslauncher.tv.ui.WidgetsUi.open(app); "Opened the widgets" }
                    w == "search" -> { leaves(); com.glasslauncher.tv.ui.SearchUi.open(st); "Opened the search" }
                    w == "apps folder" -> { leaves(); app.requestFolder.value = true; "Opened the Apps folder" }
                    w == "recent apps" -> { leaves(); job("recents"); "Opened the recent apps" }
                    w == "inputs" -> { leaves(); job("inputs"); "Opened the TV's inputs" }
                    w == "cameras" -> { leaves(); job("cameras"); "Showed the cameras" }
                    w == "multi-view" -> { leaves(); job("multiview"); "Showed multi-view" }
                    w == "corner camera" -> { leaves(); job("corner"); "Showed the corner camera" }
                    w == "screensaver" -> { leaves(); app.startActivity(android.content.Intent(app, com.glasslauncher.tv.MainActivity::class.java)
                        .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK).putExtra("start_saver", true)); "Started the screensaver" }
                    w == "profiles" -> { leaves(); com.glasslauncher.tv.ui.ProfilesUi.show(app); "Opened the profiles" }
                    w == "what's new" -> { leaves(); com.glasslauncher.tv.ui.WhatsNew.show(); "Opened What's new" }
                    else -> null
                }
            }
            "home" -> {
                val net = com.glasslauncher.tv.net.HaHome
                val name = a.arg.substringBeforeLast(':').trim(); val what = a.arg.substringAfterLast(':', "toggle").trim()
                named(net.known(app), name) { it.second }?.let { (id, _) -> net.tell(app, id, what) }
            }
            "find_setting" -> a.arg.takeIf { it.isNotBlank() }?.let { q ->
                leaves(); com.glasslauncher.tv.ui.SettingsAskSearch.value = q.take(40); settingsAt(0); "Opened Glassio settings on \"$q\"" }
            "music" -> when (a.arg.lowercase()) {
                "pause" -> { if (NowPlaying.track.value?.playing == true) NowPlaying.playPause(); "Paused" }
                "stop" -> { NowPlaying.stop(); "Stopped" }
                "next" -> { NowPlaying.next(); "Next song" }
                "previous" -> { NowPlaying.previous(); "Previous song" }
                "play" -> {
                    if (NowPlaying.track.value != null) { if (NowPlaying.track.value?.playing != true) NowPlaying.play(); "Playing" }
                    else { Bg.io("glass-ask-play") { com.glasslauncher.tv.ui.MusicUi.lastMusicApp(app)?.let { p -> kotlinx.coroutines.withContext(Dispatchers.Main) { com.glasslauncher.tv.ui.MusicUi.startIn(app, p) } } }; "Playing where it stopped" }
                }
                else -> null
            }
            "music_app" -> named(com.glasslauncher.tv.ui.installedMusicApps(app), a.arg) { it.second }?.let { (pkg, label) -> com.glasslauncher.tv.ui.MusicUi.startIn(app, pkg); "Playing in $label" }
            "sleep_timer" -> a.arg.filter { it.isDigit() }.toIntOrNull()?.let { m -> SleepTimer.set(app, m.coerceIn(0, 600)); if (m <= 0) "Sleep timer: off" else "Sleep timer: $m min" }
            "clean" -> { Cleaner.runAndSay(app); "Cleaning" }
            "vpn" -> { val want = a.arg.lowercase() != "off"
                if (Vpn.appOf(app, st) == null && want) null else { if (Vpn.active(app) != want) Vpn.toggle(app, st); "VPN: " + (if (want) "on" else "off") } }
            "next_background" -> if (st.bgMode == "carousel") null else { com.glasslauncher.tv.ui.CustomBackground.nextNow(st); "The next background" }
            "next_slide" -> { com.glasslauncher.tv.ui.HeroSwipe.step(1); "The next title" }
            "shuffle_carousel" -> { app.shuffleRev.intValue++; "Shuffled the carousel" }
            "continue" -> named(app.cw.items.value, a.arg) { it.name }?.let { h -> leaves(); NuvioLaunch.open(app, st, app.http, h); "Opened ${h.name}" }
            "input" -> named(Inputs.list.value, a.arg) { it.label }?.let { i -> leaves(); Inputs.open(app, i.id); "Switched to ${i.label}" }
            "widget" -> a.arg.takeIf { it.isNotBlank() }?.let { t ->
                com.glasslauncher.tv.ui.Widgets.add(st, "ai", mapOf("ask" to t.take(400)))?.let { w -> com.glasslauncher.tv.ui.AiMaking.make(app, w.id, t); "A new widget is being made: it comes on the board" }
                    ?: "The board is full: take a widget off first" }
            "undo" -> if (undoLast(app)) "Put the last change back" else null
            else -> null
        }
    }

    /**
     * Asks Gemini and does what it says: the question off the main thread, then everything else on it, so a window
     * closed while Gemini was thinking does nothing at all (the lights changed alone before).
     */
    suspend fun work(app: com.glasslauncher.tv.GlassApp, words: String, lookOnly: Boolean, history: List<Pair<String, String>>): com.glasslauncher.tv.ui.AskUi.Outcome {
        val (p, err) = kotlinx.coroutines.withContext(Dispatchers.IO) { plan(app, words.trim().take(300), lookOnly, history) }
        if (p == null) return com.glasslauncher.tv.ui.AskUi.Outcome("", emptyList(), false, err ?: "Gemini didn't answer", false)
        val st = app.settings
        applySettings(app, p)
        val lines = ArrayList<String>()
        p.settings.forEach { (k, v) -> lines += k.what.replaceFirstChar { it.uppercase() } + ": " + (k.choices?.get(v) ?: (v + k.unit)) +
            // (Changed, but nothing to see yet: said, so "done" isn't taken for "it shows".)
            (if (!shows(st, k.needs)) " (shows only with " + needWords(k.needs) + ")" else "") }
        lines += applyLights(app, p)
        var leaves = false
        var failed = 0
        p.acts.forEach { a -> runCatching { act(app, a) { leaves = true } }.onFailure { Glog.w("Ask Glassio: ${a.what} (${it.javaClass.simpleName})") }.getOrNull()?.let { lines += it } ?: failed++ }
        if (p.search.isNotBlank() && st.searchOn) { com.glasslauncher.tv.ui.SearchUi.query.value = p.search; com.glasslauncher.tv.ui.SearchUi.open(st); leaves = true; lines += "Searching for \"${p.search}\"" }
        // (Gemini's sentence stands only when what it asked for was done: else Glassio says what wasn't.)
        val missed = p.dropped.size + failed + (if (p.search.isNotBlank() && !st.searchOn) 1 else 0)
        val say = when {
            missed > 0 && lines.isEmpty() -> I18n.tr("Glassio couldn't do that")
            missed > 0 -> I18n.tr("Done in part:")
            else -> p.say
        }
        // (The window stays for what can be undone or read; it goes only when something was opened and nothing else was done.)
        val goes = leaves && p.settings.isEmpty()
        return com.glasslauncher.tv.ui.AskUi.Outcome(say, lines, goes, null, p.settings.isNotEmpty())
    }
}
