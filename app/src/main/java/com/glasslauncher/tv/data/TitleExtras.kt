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
        val score: String = "", val release: String = "", val imdbId: String = "")
    /** IMDb's score ("8.2") and Trakt's ("82%") for a title, "" while not known. Asked only when their switches are on. */
    class Scores(val imdb: String, val trakt: String, val at: Long = System.currentTimeMillis())
    private val scores = java.util.concurrent.ConcurrentHashMap<String, Scores>()
    fun scoresOf(item: HeroItem): Scores? = scores[item.type + "|" + item.id]
    /** Blocking. IMDb's score from Cinemeta (no key), Trakt's from Trakt with Glassio's own app id. */
    fun loadScores(app: GlassApp, item: HeroItem, imdb: Boolean, trakt: Boolean): Scores? {
        val key = item.type + "|" + item.id
        // (A title a service has no score for isn't asked about again for an hour: its slide comes round every minute.)
        scores[key]?.let { if (((!imdb || it.imdb.isNotBlank()) && (!trakt || it.trakt.isNotBlank())) || System.currentTimeMillis() - it.at < 3600_000) return it }
        val tt = item.id.takeIf { it.startsWith("tt") } ?: kept[keyOf(item)]?.imdbId?.takeIf { it.startsWith("tt") } ?: return null
        val isTv = item.type.equals("series", true) || item.type.equals("tv", true)
        val day = 24L * 3600_000
        val a = if (!imdb) "" else runCatching { app.http.json("https://v3-cinemeta.strem.io/meta/${if (isTv) "series" else "movie"}/$tt.json", 3 * day).optJSONObject("meta")?.optString("imdbRating").orEmpty() }.getOrDefault("")
        val id = com.glasslauncher.tv.BuildConfig.TRAKT_CLIENT_ID
        val b = if (!trakt || id.isBlank()) "" else runCatching {
            val c = java.net.URL("https://api.trakt.tv/${if (isTv) "shows" else "movies"}/$tt/ratings").openConnection() as java.net.HttpURLConnection
            c.connectTimeout = 8000; c.readTimeout = 10000
            c.setRequestProperty("trakt-api-version", "2"); c.setRequestProperty("trakt-api-key", id); c.setRequestProperty("User-Agent", "Glassio/1.0")
            try { if (c.responseCode != 200) "" else org.json.JSONObject(c.inputStream.bufferedReader().use { it.readText() }).optDouble("rating", 0.0).takeIf { it > 0 }?.let { "${Math.round(it * 10)}%" }.orEmpty() } finally { c.disconnect() }
        }.getOrDefault("")
        return Scores(a.takeIf { it.toFloatOrNull() != null }.orEmpty(), b).also { scores[key] = it }
    }

    private val kept = java.util.concurrent.ConcurrentHashMap<String, Extra>()
    private val none = java.util.concurrent.ConcurrentHashMap<String, Long>()
    // (The age rating and the services are a country's: kept with it, so a change of *Country* shows at once.)
    @Volatile private var region = ""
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
                        val base = n.replace(Regex("(?i)\\b(standard|basic|premium|essential|kids)?\\s*(with ads?|ads?[- ]supported|free with ads)\\b"), "").replace("Amazon ", "").trim().lowercase()
                        if (base.isBlank() || !seen.add(base)) continue
                        services += Service(n, "https://image.tmdb.org/t/p/w92$logo") } }
            }
            val score = d.optDouble("vote_average", 0.0).takeIf { it > 0 && d.optInt("vote_count", 0) >= 5 }?.let { "%.1f".format(java.util.Locale.US, it) }.orEmpty()
            val release = if (isTv) d.optJSONObject("next_episode_to_air")?.optString("air_date").orEmpty() else d.optString("release_date")
            Extra(cert.trim(), "", seasons, minutes, cast, services, score, release.takeIf { it.matches(Regex("\\d{4}-\\d{2}-\\d{2}")) }.orEmpty(), d.optString("imdb_id").ifBlank { d.optJSONObject("external_ids")?.optString("imdb_id").orEmpty() }).also { kept[key] = it }
        }.onFailure { none[key] = System.currentTimeMillis(); if (it.message != "not on TMDB") Glog.w("Title details for the carousel (${it.javaClass.simpleName})") }.getOrNull()
    }
}
