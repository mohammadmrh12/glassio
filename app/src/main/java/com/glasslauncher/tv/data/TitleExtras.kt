package com.glasslauncher.tv.data

import com.glasslauncher.tv.GlassApp

/**
 * What the carousel's *Comfortable* layout shows besides a title's own fields (his ask 2026-12-12, after a wallpaper
 * plugin's pictures): its age rating, its length (seasons or running time), the first of its cast with their pictures and
 * the services it can be watched on in the country, with their logos. From TMDB with the person's own token, one request
 * a title, kept a week; without a token there is none and the layout shows what the title itself carries.
 */
object TitleExtras {
    class Person(val name: String, val photo: String)
    class Service(val name: String, val logo: String)
    class Extra(val cert: String, val length: String, val seasons: Int, val minutes: Int, val cast: List<Person>, val services: List<Service>,
        /** TMDB's own score ("7.2", or "") and the day it comes out or its next episode airs ("2026-12-25", or ""). */
        val score: String = "", val release: String = "", val imdbId: String = "",
        /** The language it was made in ("en"; TMDB has one of its own for Cantonese). */
        val tongue: String = "",
        /** Its genres in English, for a title that came without any (the search's). */
        val genres: List<String> = emptyList())
    /** IMDb's score ("8.2") and Trakt's ("82%") for a title, "" while not known. Asked only when their switches are on. */
    class Scores(val imdb: String, val trakt: String)
    /** By service and title: the score and when it was asked. ("": a title it has none for isn't asked about again for an hour, its slide comes round every minute; one that didn't answer, for five minutes.) */
    private val scores = java.util.concurrent.ConcurrentHashMap<String, Pair<String, Long>>()
    private fun score(key: String, ask: () -> String): String {
        scores[key]?.let { (v, at) -> if (v.isNotBlank() || System.currentTimeMillis() - at < 3600_000) return v }
        val got = runCatching(ask)
        // (Stopped, the poster went away: it says nothing about the service.)
        got.onFailure { if (it is InterruptedException || it is java.io.InterruptedIOException && it !is java.net.SocketTimeoutException) throw it }
        return got.getOrDefault("").also { scores[key] = it to System.currentTimeMillis() - (if (got.isSuccess) 0L else 3300_000L) }
    }
    fun scoresOf(item: HeroItem): Scores? = (item.type + "|" + item.id).let { k -> val a = scores["imdb|$k"]?.first; val b = scores["trakt|$k"]?.first; if (a == null && b == null) null else Scores(a.orEmpty(), b.orEmpty()) }
    /** Blocking. IMDb's score from Cinemeta (no key), Trakt's from Trakt with Glassio's own app id. */
    fun loadScores(app: GlassApp, item: HeroItem, imdb: Boolean, trakt: Boolean): Scores? {
        val key = item.type + "|" + item.id
        val tt = item.id.takeIf { it.startsWith("tt") } ?: kept[keyOf(item)]?.imdbId?.takeIf { it.startsWith("tt") } ?: return null
        val isTv = item.type.equals("series", true) || item.type.equals("tv", true)
        val day = 24L * 3600_000
        if (imdb) score("imdb|$key") { app.http.json("https://v3-cinemeta.strem.io/meta/${if (isTv) "series" else "movie"}/$tt.json", 3 * day).optJSONObject("meta")?.optString("imdbRating")?.takeIf { it.toFloatOrNull() != null }.orEmpty() }
        val id = com.glasslauncher.tv.BuildConfig.TRAKT_CLIENT_ID
        if (trakt && id.isNotBlank()) score("trakt|$key") {
            val c = java.net.URL("https://api.trakt.tv/${if (isTv) "shows" else "movies"}/$tt/ratings").openConnection() as java.net.HttpURLConnection
            c.connectTimeout = 8000; c.readTimeout = 10000
            c.setRequestProperty("trakt-api-version", "2"); c.setRequestProperty("trakt-api-key", id); c.setRequestProperty("User-Agent", "Glassio/1.0")
            try { if (c.responseCode == 404) "" else if (c.responseCode != 200) error("HTTP ${c.responseCode}") else org.json.JSONObject(c.inputStream.bufferedReader().use { it.readText() }).optDouble("rating", 0.0).takeIf { it > 0 }?.let { "${Math.round(it * 10)}%" }.orEmpty() } finally { c.disconnect() }
        }
        return scoresOf(item)
    }

    /** What a poster of the Library says of its title, as far as it is known. [scores]: whose ("imdb", "rt", "mc", "trakt", "tmdb") is how much; "" where there is none. */
    class Card(val year: String, val genre: String, val scores: Map<String, String>,
        /** Its genre is TMDB's, or TMDB can't be asked: one that isn't is asked for again the next time its poster shows. */
        val sure: Boolean = false)
    private val cards = androidx.compose.runtime.mutableStateMapOf<String, Card>()
    fun cardOf(item: HeroItem): Card? = cards[item.type + "|" + item.id]
    /** Blocking. The year, genre and IMDb's score (Cinemeta), then the scores of [whose] in their order, until [enough] of them are there. */
    /** With [genre], the one genre is TMDB's first where the person has a token: TMDB lists them by weight, IMDb (Cinemeta's) by the alphabet. */
    fun loadCard(app: GlassApp, item: HeroItem, whose: List<String>, enough: Int, genre: Boolean = false) {
        val key = item.type + "|" + item.id
        val tt = item.id.takeIf { it.startsWith("tt") } ?: return
        val isTv = item.type.equals("series", true) || item.type.equals("tv", true)
        val had = cards[key]
        var c: Card = if (had != null && (!genre || had.sure)) had else {
            val m = app.http.json("https://v3-cinemeta.strem.io/meta/${if (isTv) "series" else "movie"}/$tt.json", 3 * 24L * 3600_000).optJSONObject("meta")
            // (IMDb's score is the GitHub build's only, see comfyImdb.)
            val imdb = if (Store.PLAY) "" else m?.optString("imdbRating")?.takeIf { it.toFloatOrNull() != null }.orEmpty()
            val listed = m?.optJSONArray("genres")?.let { a -> (0 until a.length()).map { a.optString(it) } }.orEmpty()
            // (TMDB is asked before the card is first written: a poster doesn't say one genre and then turn into another.)
            val token = app.settings.tmdbToken.isNotBlank()
            val tmdb = if (genre && token) load(app, item)?.genres?.firstOrNull { it.isNotBlank() } else null
            val next = Card(m?.optString("releaseInfo").orEmpty().take(4), tmdb ?: mainGenre(listed), had?.scores ?: mapOf("imdb" to imdb), tmdb != null || !token)
            if (had == null || had.genre != next.genre || had.sure != next.sure) cards[key] = next
            next
        }
        for (w in whose) {
            if (whose.count { !c.scores[it].isNullOrBlank() } >= enough) break
            if (w in c.scores) continue
            // (One that has none or didn't answer isn't noted here: the next time the poster shows it is asked as often as its own reader allows.)
            val got = runCatching { when (w) {
                "rt", "mc" -> critics(app.http, tt)
                else -> (if (w == "trakt") loadScores(app, item, false, true)?.trakt else load(app, item)?.score)?.takeIf { it.isNotBlank() }?.let { mapOf(w to it) }
            } }.onFailure { Glog.w("Critics' scores", it) }.getOrNull() ?: continue
            c = Card(c.year, c.genre, c.scores + got, c.sure); cards[key] = c
        }
    }

    @Volatile private var criticsRest = 0L
    /** Blocking, one title at a time. Rotten Tomatoes' ("93%") and Metacritic's ("84") scores, as Wikidata has them (open data, no key), kept for a month. Refused, it is left alone for a minute. */
    @Synchronized private fun critics(http: Http, imdb: String): Map<String, String>? {
        if (System.currentTimeMillis() < criticsRest) return null
        fun get(q: String, keep: Long) = http.json("https://www.wikidata.org/w/api.php?format=json&$q", keep, agent = "Glassio/1.0 (Android TV home screen)")
        // (Its own errors come as an ordinary answer, and were kept with the rest: asked again then.)
        fun ask(q: String) = try { get(q, 30 * 24L * 3600_000).let { if (it.has("error")) get(q, 0) else it }.also { check(!it.has("error")) { "Wikidata: an error" } } }
            catch (e: IllegalStateException) { criticsRest = System.currentTimeMillis() + 60_000; throw e }
        val q = ask("action=query&list=search&srlimit=1&srprop=&srsearch=haswbstatement:P345=$imdb").optJSONObject("query")?.optJSONArray("search")?.optJSONObject(0)?.optString("title").orEmpty()
        val l = if (q.isBlank()) null else ask("action=wbgetclaims&entity=$q&property=P444").optJSONObject("claims")?.optJSONArray("P444")
        return criticsOf(l)
    }
    /** (Each score says whose it is: Rotten Tomatoes is Q105584, its critics' share the one in percent; Metacritic Q150248.) */
    internal fun criticsOf(l: org.json.JSONArray?): Map<String, String> {
        fun of(who: String, right: Regex): String = (0 until (l?.length() ?: 0)).map { l!!.getJSONObject(it) }.filter { c ->
            c.optJSONObject("qualifiers")?.optJSONArray("P447")?.let { b -> (0 until b.length()).any { b.optJSONObject(it)?.optJSONObject("datavalue")?.optJSONObject("value")?.optString("id") == who } } == true }
            .sortedBy { if (it.optString("rank") == "preferred") 0 else 1 }.map { it.optJSONObject("mainsnak")?.optJSONObject("datavalue")?.optString("value").orEmpty().trim() }.firstOrNull { it.matches(right) }.orEmpty()
        return mapOf("rt" to of("Q105584", Regex("\\d{1,3} ?%")).replace(" ", ""), "mc" to of("Q150248", Regex("\\d{1,3}(/100)?")).removeSuffix("/100"))
    }

    private val kept = java.util.concurrent.ConcurrentHashMap<String, Extra>()
    private val none = java.util.concurrent.ConcurrentHashMap<String, Long>()
    // (The age rating and the services are a country's: kept with it, so a change of *Country* shows at once.)
    @Volatile private var region = ""
    /** The service behind one of its plans (Standard with Ads, Essential, Premium Plus …): its name without the plan's. */
    internal fun serviceOf(name: String): String = name.replace(Regex("(?i)\\s*\\b(free with ads|with ads?|ads?[- ]supported|with showtime)\\b"), "")
        .replace(Regex("(?i)(\\s+(standard|basic|premium|essential|kids)(\\s+plus)?)+$"), "").replace("Amazon ", "").trim().lowercase()

    /** The genres from the most telling to the most general: for a list that came by the alphabet (IMDb's, through Cinemeta), where the first says little ("Action" of Action, Horror, Mystery). */
    private val TELLING = listOf("Horror", "Science Fiction", "Sci-Fi", "Sci-Fi & Fantasy", "Fantasy", "Animation", "Documentary", "Western", "War", "War & Politics", "Musical", "Music", "Mystery", "Romance", "Thriller",
        "Crime", "Biography", "History", "Sport", "Family", "Kids", "Reality", "Talk", "News", "Soap", "Comedy", "Adventure", "Action & Adventure", "Action", "Drama", "TV Movie")
    /** The one genre to say of a title. A list in an order of its own (TMDB's, by weight) keeps its first; one in the alphabet's order (IMDb puts Animation before it) gives its most telling. */
    internal fun mainGenre(genres: List<String>): String {
        val l = genres.map { it.trim() }.filter { it.isNotBlank() }
        val byAlphabet = l.size > 1 && l.drop(if (l[0] == "Animation") 1 else 0).let { it == it.sortedBy(String::lowercase) }
        return if (!byAlphabet) l.firstOrNull().orEmpty() else l.minByOrNull { g -> TELLING.indexOf(g).let { if (it < 0) TELLING.size else it } }.orEmpty()
    }

    private fun keyOf(item: HeroItem) = item.type + "|" + item.id + "|" + region
    fun of(item: HeroItem): Extra? = kept[keyOf(item)]

    /** Blocking. Null: no token, the title isn't known to TMDB, or TMDB didn't answer (asked again ten minutes later). */
    fun load(app: GlassApp, item: HeroItem): Extra? {
        region = Region.of(app.settings)
        val key = keyOf(item)
        kept[key]?.let { return it }
        val token = app.settings.tmdbToken
        if (token.isBlank()) return null
        if ((none[key] ?: 0L) > System.currentTimeMillis() - 600_000) return null
        val isTv = item.type.equals("series", true) || item.type.equals("tv", true)
        val kind = if (isTv) "tv" else "movie"
        val week = 7L * 24 * 3600_000
        return runCatching {
            val id = when {
                item.id.startsWith("tmdb:") -> item.id.removePrefix("tmdb:").toIntOrNull() ?: 0
                item.id.matches(Regex("tt\\d{7,10}")) -> app.http.json("https://api.themoviedb.org/3/find/${item.id}?external_source=imdb_id", week, token)
                    .optJSONArray(if (isTv) "tv_results" else "movie_results")?.optJSONObject(0)?.optInt("id", 0) ?: 0
                else -> 0
            }
            check(id != 0) { "not on TMDB" }
            val region = Region.of(app.settings)
            val d = app.http.json("https://api.themoviedb.org/3/$kind/$id?append_to_response=credits,${if (isTv) "content_ratings,external_ids" else "release_dates"},watch/providers", week, token)
            var cert = ""
            if (isTv) {
                val l = d.optJSONObject("content_ratings")?.optJSONArray("results")
                if (l != null) for (pass in listOf(region, "US")) { if (cert.isNotBlank()) break
                    for (i in 0 until l.length()) { val o = l.optJSONObject(i) ?: continue; if (o.optString("iso_3166_1") == pass) cert = o.optString("rating") } }
            } else {
                val l = d.optJSONObject("release_dates")?.optJSONArray("results")
                if (l != null) for (pass in listOf(region, "US")) { if (cert.isNotBlank()) break
                    for (i in 0 until l.length()) { val o = l.optJSONObject(i) ?: continue; if (o.optString("iso_3166_1") != pass) continue
                        val rd = o.optJSONArray("release_dates") ?: continue
                        for (j in 0 until rd.length()) { val c = rd.optJSONObject(j)?.optString("certification").orEmpty(); if (c.isNotBlank()) { cert = c; break } } } }
            }
            val seasons = if (isTv) d.optInt("number_of_seasons", 0) else 0
            val minutes = if (isTv) 0 else d.optInt("runtime", 0)
            val cast = ArrayList<Person>()
            d.optJSONObject("credits")?.optJSONArray("cast")?.let { l ->
                for (i in 0 until minOf(l.length(), 3)) { val o = l.optJSONObject(i) ?: continue
                    val n = o.optString("name"); if (n.isBlank()) continue
                    cast += Person(n, o.optString("profile_path").takeIf { it.startsWith("/") }?.let { "https://image.tmdb.org/t/p/w185$it" }.orEmpty()) }
            }
            val services = ArrayList<Service>(); val seen = HashSet<String>()
            d.optJSONObject("watch/providers")?.optJSONObject("results")?.optJSONObject(region)?.let { r ->
                for (cat in listOf("flatrate", "free", "ads")) { val l = r.optJSONArray(cat) ?: continue
                    for (i in 0 until l.length()) { val o = l.optJSONObject(i) ?: continue
                        val n = o.optString("provider_name"); val logo = o.optString("logo_path")
                        // (TMDB lists a service once for each of its plans and for each shop that resells it: "Netflix" and
                        // "Netflix Standard with Ads", "Paramount Plus Apple TV Channel"…: one each, the resold ones left out.)
                        if (n.isBlank() || !logo.startsWith("/") || services.size >= 8 || Regex("(?i) channel\\b|\\broku\\b").containsMatchIn(n)) continue
                        val base = serviceOf(n)
                        if (base.isBlank() || !seen.add(base)) continue
                        services += Service(n, "https://image.tmdb.org/t/p/w92$logo") } }
            }
            val score = d.optDouble("vote_average", 0.0).takeIf { it > 0 && d.optInt("vote_count", 0) >= 5 }?.let { "%.1f".format(java.util.Locale.US, it) }.orEmpty()
            val release = if (isTv) d.optJSONObject("next_episode_to_air")?.optString("air_date").orEmpty() else d.optString("release_date")
            Extra(cert.trim(), "", seasons, minutes, cast, services, score, release.takeIf { it.matches(Regex("\\d{4}-\\d{2}-\\d{2}")) }.orEmpty(), d.optString("imdb_id").ifBlank { d.optJSONObject("external_ids")?.optString("imdb_id").orEmpty() }, d.optString("original_language").replace("cn", "zh"),
                d.optJSONArray("genres")?.let { l -> (0 until minOf(l.length(), 2)).mapNotNull { l.optJSONObject(it)?.optString("name")?.takeIf { n -> n.isNotBlank() } } }.orEmpty()).also { kept[key] = it }
        }.onFailure { if (it is java.io.IOException) NetState.failed() else none[key] = System.currentTimeMillis(); if (it.message != "not on TMDB") Glog.w("Title details for the carousel (${it.javaClass.simpleName})") }.getOrNull()
    }
}
