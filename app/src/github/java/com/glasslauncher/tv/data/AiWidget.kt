package com.glasslauncher.tv.data

import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit

/**
 * "Your own widget" (EB's ask, #110; the GitHub build only, his choice): a few words describing a widget become its
 * design through Google's Gemini, with the person's own key (`geminiKey`, kept on this TV only).
 *
 * Gemini is asked once, for a design and never for code: a title, an icon, a public JSON address that needs no key,
 * and where each value is inside its answer ([Spec]). Glassio draws it in its own glass and reads the address itself
 * every few minutes: nothing goes to Gemini after the design is made. The design is tried before it is kept: when a
 * value isn't where Gemini said, Gemini is told what the answer holds and asked again, once.
 */
object AiWidget {
    /** One line of the widget: a value read from the answer ([path]) or written by Gemini ([text]). */
    class Row(val label: String, val path: String, val text: String, val prefix: String, val suffix: String,
              val decimals: Int, val big: Boolean, val sign: Boolean, val field: String,
              /** What to show for each value the source can give ("0=☀️ Clear|3=☁️ Cloudy|*=🌡️"): a code as an emoji or a word (EB: the weather in emojis showed nothing). */
              val map: String = "")
    /** [graph] / [graphPath]: an optional second address whose list of numbers is drawn as a line (the day's price). */
    /** [list]: a list in the answer shown as pictures with names (films, series, people): where, and each item's fields. */
    /** [wide]: the pictures are landscape photos, shown fewer and wider (EB: Bing's daily photos). */
    class Items(val path: String, val name: String, val image: String, val sub: String, val wide: Boolean = false)
    class Spec(val title: String, val icon: String, val url: String, val every: Int, val rows: List<Row>, val graph: String = "", val graphPath: String = "",
               val list: Items? = null) {
        fun json(): String = JSONObject().put("title", title).put("icon", icon).put("url", url).put("every", every).put("graph_url", graph).put("graph_path", graphPath)
            .put("list", list?.let { JSONObject().put("path", it.path).put("name", it.name).put("image", it.image).put("sub", it.sub).put("wide", it.wide) } ?: JSONObject.NULL).put("rows", JSONArray().apply {
            rows.forEach { r -> put(JSONObject().put("label", r.label).put("path", r.path).put("text", r.text).put("prefix", r.prefix).put("suffix", r.suffix)
                .put("decimals", r.decimals).put("big", r.big).put("sign", r.sign).put("field", r.field).put("map", r.map)) }
        }).toString()
    }

    /** The icons Gemini may choose from, each drawn as its emoji. */
    val ICONS = listOf("chart", "coin", "cloud", "sun", "star", "bolt", "heart", "info", "clock", "news", "sport", "music", "film", "globe", "home", "rocket")

    val EMOJI = mapOf("chart" to "📈", "coin" to "🪙", "cloud" to "☁️", "sun" to "☀️", "star" to "⭐", "bolt" to "⚡", "heart" to "❤️", "info" to "ℹ️",
        "clock" to "🕒", "news" to "📰", "sport" to "⚽", "music" to "🎵", "film" to "🎬", "globe" to "🌍", "home" to "🏠", "rocket" to "🚀")

    const val KEY_PAGE = "https://aistudio.google.com/apikey"
    private const val HOST = "https://generativelanguage.googleapis.com/v1beta/models/"
    /** The model asked: Gemini's fast, cheap one. When Google retires it, the newest of its kind is looked up. */
    private const val MODEL = "gemini-3.5-flash-lite"
    /** Asked when that one is busy or its free limit is reached: each model has its own. */
    private const val SECOND = "gemini-3.1-flash-lite"
    @Volatile private var model: String? = null
    /** The request's older shape (`responseSchema`), once Google refused the newer one (`responseFormat`). */
    @Volatile private var oldShape = false
    @Volatile private var app: android.content.Context? = null
    private val prefs get() = app?.getSharedPreferences("ai", android.content.Context.MODE_PRIVATE)

    /** At start: the model found for a retired one is remembered, so it isn't looked up at every start. */
    fun init(ctx: android.content.Context) { app = ctx.applicationContext; model = prefs?.getString("model", null)?.takeIf { it.isNotBlank() } }

    /** A failure the person reads (its words are translated where it shows). [why]: "recitation" when Gemini stopped for that. */
    class AiError(m: String, val why: String = "") : IllegalStateException(m)
    private fun fail(m: String, why: String = ""): Nothing = throw AiError(m, why)

    /** A key as a header can carry it: printable ASCII only (a pasted key can hold an unseen character or a line break). */
    fun cleanKey(k: String) = k.filter { it in '!'..'~' }

    // ---- When Gemini isn't to be asked for now ----

    /** The key's mark (never the key), until when, and why in words. */
    @Volatile private var held: Triple<Int, Long, String>? = null

    /** Why Gemini isn't asked with [key] for now (a refused key until it changes, the free limit until its time), or null. */
    fun heldFor(key: String): String? = held?.takeIf { it.first == cleanKey(key).hashCode() && System.currentTimeMillis() < it.second }?.third
    /** Whether a helper that works by itself (search, picks, a match's line, a song's translation) may ask now. */
    fun ready(key: String) = cleanKey(key).isNotBlank() && heldFor(key) == null

    /** Stops the asking until [until]; said once on screen when a helper working by itself met it ([own] false). */
    private fun hold(key: String, until: Long, words: String, own: Boolean): Nothing {
        val fresh = heldFor(key) == null
        held = Triple(key.hashCode(), until, words)
        Glog.w("Gemini: $words")
        if (fresh && !own) app?.let { a -> android.os.Handler(android.os.Looper.getMainLooper()).post {
            runCatching { android.widget.Toast.makeText(a, I18n.tr(words), android.widget.Toast.LENGTH_LONG).show() } } }
        fail(words)
    }

    /** The next midnight where Google counts the day (Pacific time): the free daily limit starts again then. */
    private fun nextDay(): Long = runCatching {
        java.time.ZonedDateTime.now(java.time.ZoneId.of("America/Los_Angeles")).toLocalDate().plusDays(1)
            .atStartOfDay(java.time.ZoneId.of("America/Los_Angeles")).toInstant().toEpochMilli() + 60_000
    }.getOrDefault(System.currentTimeMillis() + 6 * 3_600_000L)

    /** Addresses on the home network, the TV itself, or a provider's shared range: never read, whatever name led there. */
    private fun privateAddr(a: java.net.InetAddress): Boolean {
        if (a.isLoopbackAddress || a.isSiteLocalAddress || a.isLinkLocalAddress || a.isAnyLocalAddress || a.isMulticastAddress) return true
        val b = a.address
        if (a is java.net.Inet6Address) return (b[0].toInt() and 0xFE) == 0xFC
        // (100.64.0.0/10, the range providers share behind their own NAT.)
        return b.size == 4 && (b[0].toInt() and 0xFF) == 100 && (b[1].toInt() and 0xC0) == 64
    }

    // (Never from https to plain http on a redirect: the rule is https only. Every name is checked as it is looked up,
    // a redirect's too, so a name that points at the home network is refused at each step.)
    private val http by lazy { com.glasslauncher.tv.net.Net.ok.newBuilder().callTimeout(30, TimeUnit.SECONDS).followSslRedirects(false)
        .dns(object : okhttp3.Dns {
            override fun lookup(hostname: String): List<java.net.InetAddress> = okhttp3.Dns.SYSTEM.lookup(hostname).also {
                if (it.any(::privateAddr)) throw java.net.UnknownHostException("not on the internet")
            }
        }).build() }

    fun parse(s: String): Spec? = runCatching {
        val j = JSONObject(s)
        val rows = j.optJSONArray("rows") ?: JSONArray()
        Spec(j.optString("title").take(40), j.optString("icon", "info").takeIf { it in ICONS } ?: "info",
            https(j.optString("url")),
            j.optInt("every", 600).coerceIn(60, 86_400),
            (0 until rows.length()).mapNotNull { rows.optJSONObject(it) }.take(6).map { r ->
                Row(r.optString("label").take(30), r.optString("path").take(120), r.optString("text").take(200), r.optString("prefix").take(6),
                    r.optString("suffix").take(10), r.optInt("decimals", -1).coerceIn(-1, 6), r.optBoolean("big"), r.optBoolean("sign"), r.optString("field").take(40), r.optString("map").take(900))
            // (A line with neither a place to read nor words of its own shows nothing: left out.)
            }.filter { it.path.isNotBlank() || it.text.isNotBlank() }, https(j.optString("graph_url")), j.optString("graph_path").take(120),
            j.optJSONObject("list")?.let { l -> Items(l.optString("path").take(120), l.optString("name").take(40), l.optString("image").take(40), l.optString("sub").take(40), l.optBoolean("wide")) }
                ?.takeIf { it.path.isNotBlank() })
    }.getOrNull()

    /** An address as https: one written without its scheme ("api.coingecko.com/…") gets it; http or anything else is none. */
    private fun https(u0: String): String {
        val u = u0.trim()
        return when {
            u.startsWith("https://") -> u
            u.isBlank() || "://" in u || ' ' in u || !u.substringBefore('/').contains('.') -> ""
            else -> "https://$u"
        }
    }

    /**
     * The value at [path] ("a.b[0].c", "data.0.price") in a JSON answer, or null. "$" is the answer itself (a list at
     * the top); in a list "-1" or "last" is its last item.
     */
    fun at(root: Any?, path: String): Any? {
        var v: Any? = root
        for (p in path.replace("[", ".").replace("]", "").split('.').filter { it.isNotBlank() && it != "$" }) {
            v = when (v) {
                is JSONObject -> if (v.has(p)) v.get(p) else null
                is JSONArray -> (if (p == "last") -1 else p.toIntOrNull())?.let { i0 -> val i = if (i0 < 0) v.length() + i0 else i0; if (i in 0 until v.length()) v.get(i) else null }
                else -> null
            } ?: return null
            if (v == JSONObject.NULL) return null
        }
        return v
    }

    /** Whether [v] is something to show: a number or words, or a list (of items with [Row.field]); never a whole group. */
    private fun shows(v: Any?, r: Row): Boolean = when (v) {
        null, is JSONObject -> false
        is JSONArray -> v.length() > 0 && (r.field.isBlank() || (v.opt(0) as? JSONObject)?.has(r.field) == true || v.opt(0) !is JSONObject)
        else -> true
    }

    /**
     * An item's picture: a full https address as it is; TMDB's paths ("/abc.jpg") become its picture address; any other
     * source's path ("/th?id=…" at Bing: its daily photos showed as empty cards, EB) is read from that source's own
     * site ([from]: the design's address).
     */
    fun picture(v: String, wide: Boolean = false, from: String = ""): String? {
        val host = runCatching { java.net.URI(from).host }.getOrNull().orEmpty()
        return when {
            v.startsWith("https://") -> v
            v.startsWith("//") && v.length > 6 -> "https:$v"
            v.startsWith("/") && v.length > 4 && (host.isBlank() || host.endsWith("themoviedb.org")) -> "https://image.tmdb.org/t/p/" + (if (wide) "w500" else "w342") + v
            v.startsWith("/") && v.length > 4 -> "https://$host$v"
            else -> null
        }
    }

    /**
     * A moment written as sources write it, as people read it, in the TV's own time: "2026-12-04T12:55:00Z" → "Fri 4 Dec,
     * 15:55"; a day alone → "4 Dec 2026"; a count of seconds or milliseconds since 1970 when [name] says it is a time.
     */
    internal fun whenOf(v: Any?, name: String): String? = runCatching {
        val zone = java.time.ZoneId.systemDefault()
        fun say(i: java.time.Instant): String {
            val z = i.atZone(zone)
            val f = if (z.year == java.time.LocalDate.now().year) "EEE d MMM, HH:mm" else "d MMM yyyy, HH:mm"
            return java.time.format.DateTimeFormatter.ofPattern(f, I18n.dateLocale).format(z)
        }
        when (v) {
            is String -> {
                val t = v.trim()
                if (t.length < 10 || t[4] != '-' || t[7] != '-' || !t[0].isDigit()) return null
                if (t.length == 10) java.time.format.DateTimeFormatter.ofPattern("d MMM yyyy", I18n.dateLocale).format(java.time.LocalDate.parse(t))
                else runCatching { say(java.time.OffsetDateTime.parse(t.replace(' ', 'T')).toInstant()) }
                    .getOrElse { say(java.time.LocalDateTime.parse(t.replace(' ', 'T').take(19)).atZone(zone).toInstant()) }
            }
            is Number -> {
                val n = v.toLong()
                val named = Regex("(?i)time|date|_at$|At$|epoch|timestamp|sunrise|sunset|updated").containsMatchIn(name)
                when {
                    !named -> null
                    n in 1_000_000_000L..4_000_000_000L -> say(java.time.Instant.ofEpochSecond(n))
                    n in 1_000_000_000_000L..4_000_000_000_000L -> say(java.time.Instant.ofEpochMilli(n))
                    else -> null
                }
            }
            else -> null
        }
    }.getOrNull()

    /** A JSON text field, "" when it is missing or null (Android's own gives the word "null" for a null). */
    private fun str(o: JSONObject, k: String) = if (k.isBlank() || o.isNull(k)) "" else o.optString(k)

    /** The line under a picture, short enough for it: a date as "21 Nov" ("Mar 2024" in another year), a rating with a star. */
    private fun subOf(field: String, v: Any): String {
        val t = v.toString()
        if (t.length > 10) whenOf(v, field)?.let { return it }
        runCatching { java.time.LocalDate.parse(t.take(10)) }.getOrNull()?.let { d ->
            val f = if (d.year == java.time.LocalDate.now().year) "d MMM" else "MMM yyyy"
            return java.time.format.DateTimeFormatter.ofPattern(f, I18n.dateLocale).format(d)
        }
        val n = (v as? Number)?.toDouble() ?: t.toDoubleOrNull()
        if (n != null) return if (field.contains("vote") || field.contains("rating")) "★ " + String.format(java.util.Locale.US, "%.1f", n) else num(n, -1)
        return t.take(30)
    }

    /**
     * One item of the list, one at a time on the whole card: its landscape picture ([wide]: a film's or a series' backdrop
     * on TMDB, else the picture itself) and, on TMDB, the title to open in the app chosen for titles ([title]).
     */
    class Entry(val name: String, val wide: String?, val title: com.glasslauncher.tv.data.HeroItem?)
    fun entries(root: Any?, l: Items, from: String = ""): List<Entry> {
        val a = (if (l.path.isBlank()) root else at(root, l.path)) as? JSONArray ?: return emptyList()
        val tmdb = isTmdb(from)
        // (What kind the address is about when its items don't say: /movie/…, /discover/tv…)
        val kindOf = when { Regex("/(movie)(/|\\?|$)").containsMatchIn(from) -> "movie"; Regex("/(tv)(/|\\?|$)").containsMatchIn(from) -> "series"; else -> "" }
        return (0 until minOf(a.length(), 20)).mapNotNull { a.optJSONObject(it) }.mapNotNull { o ->
            val name = (at(o, l.name) as? String ?: at(o, l.name)?.takeIf { it !is JSONObject && it !is JSONArray }?.toString()).orEmpty()
                .ifBlank { str(o, "title").ifBlank { str(o, "name") } }
            if (name.isBlank()) return@mapNotNull null
            val pic = picture(if (l.image.isBlank()) "" else at(o, l.image)?.toString().orEmpty(), l.wide, from)
            if (!tmdb) return@mapNotNull Entry(name, pic, null)
            val back = o.optString("backdrop_path").takeIf { it.startsWith("/") }?.let { "https://image.tmdb.org/t/p/w1280$it" }
            val type = when (o.optString("media_type")) { "movie" -> "movie"; "tv" -> "series"; "person" -> ""; else -> kindOf }
            val id = o.optInt("id", 0)
            val title = if (type.isNotBlank() && id > 0) com.glasslauncher.tv.data.HeroItem("search:$type:tmdb:$id", "tmdb:$id", type, name,
                pic.orEmpty(), back.orEmpty(), "", o.optString("overview"),
                o.optDouble("vote_average", 0.0).takeIf { it > 0 && o.optInt("vote_count", 0) >= 5 }?.let { String.format(java.util.Locale.US, "%.1f", it) }.orEmpty(), (o.optString("release_date").ifBlank { o.optString("first_air_date") }).take(4), emptyList(), "") else null
            Entry(name, back ?: pic, title)
        }
    }

    /** The list's items: name, picture, the line under it. */
    fun items(root: Any?, l: Items, from: String = ""): List<Triple<String, String?, String>> {
        val a = (if (l.path.isBlank()) root else at(root, l.path)) as? JSONArray ?: return emptyList()
        return (0 until minOf(a.length(), 20)).mapNotNull { a.optJSONObject(it) }.map { o ->
            // (The name may sit deeper in the item: "properties.title" in a GeoJSON feed.)
            val name = (at(o, l.name) as? String ?: at(o, l.name)?.takeIf { it !is JSONObject && it !is JSONArray }?.toString()).orEmpty()
                .ifBlank { str(o, "title").ifBlank { str(o, "name") } }
            val sub = if (l.sub.isBlank()) "" else at(o, l.sub)?.let { v -> subOf(l.sub, v) }.orEmpty()
            Triple(name, picture(if (l.image.isBlank()) "" else at(o, l.image)?.toString().orEmpty(), l.wide, from), sub)
        }.filter { it.first.isNotBlank() }
    }

    /** A graph's points at [path]: numbers, or pairs whose last value is the number ([time, price]); 200 at most. */
    fun points(root: Any?, path: String): List<Double> {
        val a = (if (path.isBlank()) root else at(root, path)) as? JSONArray ?: return emptyList()
        val all = (0 until a.length()).mapNotNull { i ->
            when (val e = a.opt(i)) {
                is Number -> e.toDouble()
                is String -> e.toDoubleOrNull()
                is JSONArray -> if (e.length() > 0) (e.opt(e.length() - 1) as? Number)?.toDouble() ?: e.optString(e.length() - 1).toDoubleOrNull() else null
                else -> null
            }
        }
        if (all.size <= 200) return all
        val step = all.size / 200.0
        return (0 until 200).map { all[(it * step).toInt()] } + all.last()
    }

    /** [map] ("0=☀️|1,2=⛅|*=…") looked up for [v]: a whole number without its ".0", words without their case; "*" is any other value. */
    fun mapped(map: String, v: Any?): String? {
        if (map.isBlank() || v == null || v is JSONObject || v is JSONArray) return null
        val key = ((v as? Number)?.toDouble() ?: (v as? String)?.trim()?.toDoubleOrNull())?.let { d -> if (d == Math.floor(d) && Math.abs(d) < 1e12) d.toLong().toString() else d.toString() } ?: v.toString().trim()
        var other: String? = null
        for (part in map.split('|')) {
            val i = part.indexOf('='); if (i <= 0) continue
            val out = part.substring(i + 1).trim()
            for (k in part.substring(0, i).split(',')) { val kk = k.trim(); if (kk == "*") other = out else if (kk.equals(key, ignoreCase = true)) return out }
        }
        return other
    }

    /** A value as it shows: numbers with their decimals and thousands, a list as its first items. */
    fun shown(r: Row, v: Any?): String {
        if (r.path.isBlank()) return r.text
        // (A code the source gives, shown as what the design says for it: an emoji, a word.)
        mapped(r.map, v)?.let { return r.prefix + it + r.suffix }
        // (A moment reads as one, in the TV's own time; nothing is added to it.)
        whenOf(v, r.path.substringAfterLast('.') + " " + r.label)?.let { return it }
        val body = when (v) {
            null -> "—"
            is Number -> num(v.toDouble(), r.decimals)
            // (A number sent as words ("97123.45000000") shows as a number.)
            is String -> v.trim().takeIf { it.length <= 24 }?.toDoubleOrNull()?.let { num(it, r.decimals) } ?: v
            is JSONArray -> (0 until minOf(v.length(), 3)).joinToString(" · ") { i -> v.opt(i).let { e -> if (e is JSONObject && r.field.isNotBlank()) e.optString(r.field) else e.toString() } }
            else -> v.toString()
        }
        val plus = if (r.sign && (v as? Number ?: (v as? String)?.toDoubleOrNull())?.toDouble()?.let { it > 0 } == true) "+" else ""
        return r.prefix + plus + body + r.suffix
    }

    private fun num(d: Double, dec: Int): String {
        // (A whole number of four digits is a year or a small count: "2024", never "2,024".)
        if (dec <= 0 && d == Math.floor(d) && kotlin.math.abs(d) in 1000.0..9999.0) return String.format(java.util.Locale.US, "%.0f", d)
        if (dec >= 0) return String.format(java.util.Locale.US, "%,.${dec}f", d)
        // (Glassio's choice: no decimals from a thousand up, else at most two (four under one), without trailing zeros: "6.3", not "6.30".)
        val n = if (kotlin.math.abs(d) >= 1000) 0 else if (kotlin.math.abs(d) >= 1) 2 else 4
        val t = String.format(java.util.Locale.US, "%,.${n}f", d)
        return if ('.' in t) t.trimEnd('0').trimEnd('.') else t
    }

    /** Answers kept a little: several widgets (and the try before keeping a design) share one reading of an address. */
    private val kept = java.util.concurrent.ConcurrentHashMap<String, Pair<Long, Any>>()

    /**
     * Reads the widget's address (off the main thread): its JSON, or the reason it didn't come. A free source that
     * refuses for a moment (CoinGecko answers 429 to several quick readings, seen) gives its last answer instead.
     */
    fun fetch(url: String, tmdb: String = ""): Result<Any> {
        val now = System.currentTimeMillis()
        kept[url]?.takeIf { now - it.first < 50_000 }?.let { return Result.success(it.second) }
        val r = read(url, tmdb)
        r.onSuccess {
            kept[url] = now to it
            // (The 12 newest addresses only: each answer can be half a megabyte.)
            if (kept.size > 12) kept.entries.sortedBy { it.value.first }.take(kept.size - 12).forEach { e -> kept.remove(e.key) }
        }
        // (The last answer stands in for a refusal of the moment, not for a source gone for good: six hours at most.)
        return if (r.isFailure) kept[url]?.takeIf { now - it.first < 6 * 3_600_000L }?.let { Result.success(it.second) } ?: r else r
    }

    /** When [url]'s answer in hand was really read (an older one stands in while the source refuses). 0: never. */
    fun readAt(url: String): Long = kept[url]?.first ?: 0L

    /** Hosts on the TV's own network (or the TV itself): never read for a widget, nor sent on to Gemini. */
    private fun local(u: okhttp3.HttpUrl): Boolean {
        val h = u.host.lowercase(java.util.Locale.ROOT)
        if (h == "localhost" || h.endsWith(".local") || h.endsWith(".lan") || h.endsWith(".home") || h.endsWith(".internal") || (!h.contains('.') && !h.contains(':'))) return true
        // (An address written as numbers is checked here; a name is checked as it is looked up, see [http].)
        val literal = h.all { it.isDigit() || it == '.' } || h.contains(':')
        return literal && runCatching { java.net.InetAddress.getAllByName(h).any(::privateAddr) }.getOrDefault(true)
    }

    /** TMDB's own host: Glassio adds the person's TMDB token there itself; it never is in a design. */
    fun isTmdb(url: String) = url.startsWith("https://api.themoviedb.org/")
    /** Pexels' and Pixabay's photo searches (his ask): the person's own keys for them, added here too, never in a design. */
    fun isPexels(url: String) = url.startsWith("https://api.pexels.com/")
    fun isPixabay(url: String) = url.startsWith("https://pixabay.com/api/")
    fun isUnsplash(url: String) = url.startsWith("https://api.unsplash.com/")
    @Volatile var pexelsKey = ""
    @Volatile var pixabayKey = ""
    @Volatile var unsplashKey = ""
    fun photoKeys(pexels: String, pixabay: String, unsplash: String = unsplashKey) { pexelsKey = pexels.trim(); pixabayKey = pixabay.trim(); unsplashKey = unsplash.trim() }

    private fun read(url: String, tmdb: String = ""): Result<Any> = runCatching {
        require(url.startsWith("https://")) { "Only https addresses" }
        val b = okhttp3.Request.Builder().url(url).header("User-Agent", "Mozilla/5.0 (Glassio)").header("Accept", "application/json")
        if (isTmdb(url)) {
            if (tmdb.isBlank()) fail("Add your TMDB key first")
            // (Any key Gemini wrote into the address (a stand-in such as YOUR_API_KEY) is taken out: the token goes in the header.)
            b.url(url.replace(Regex("""([?&])api_key=[^&]*&?"""), "$1").trimEnd('&', '?'))
            b.header("Authorization", "Bearer $tmdb")
        }
        if (isPexels(url)) { if (pexelsKey.isBlank()) fail("Add your Pexels key first"); b.header("Authorization", pexelsKey) }
        if (isUnsplash(url)) {
            if (unsplashKey.isBlank()) fail("Add your Unsplash key first")
            b.url(url.replace(Regex("""([?&])client_id=[^&]*&?"""), "$1").trimEnd('&', '?'))
            b.header("Authorization", "Client-ID $unsplashKey").header("Accept-Version", "v1")
        }
        if (isPixabay(url)) {
            if (pixabayKey.isBlank()) fail("Add your Pixabay key first")
            // (The key goes in the address there; whatever Gemini wrote for it is taken out first. Never logged: errors name the host only.)
            val bare = url.replace(Regex("""([?&])key=[^&]*&?"""), "$1").trimEnd('&', '?')
            b.url(bare + (if ('?' in bare) "&" else "?") + "key=" + java.net.URLEncoder.encode(pixabayKey, "UTF-8"))
        }
        val req = b.build()
        if (local(req.url)) fail("Only addresses on the internet")
        http.newCall(req).execute().use { r ->
            if (!r.isSuccessful) throw IllegalStateException("HTTP ${r.code}")
            // (A redirect to the home network is refused too: its name was checked as it was looked up, this is the net.)
            if (r.request.url.host != req.url.host && local(r.request.url)) fail("Only addresses on the internet")
            val src = r.body?.source() ?: fail("No answer")
            // (Half a megabyte at most: a widget's numbers, never a page.)
            src.request(512 * 1024L)
            val body = src.buffer.readUtf8(minOf(src.buffer.size, 512 * 1024L)).trim()
            if (body.startsWith("[")) JSONArray(body) else JSONObject(body)
        }
    }.onFailure { e ->
        // (Which source, and why, once in ten minutes each: a report then shows what a card's "didn't answer" was.)
        val host = runCatching { java.net.URI(url).host }.getOrNull() ?: "?"
        val now = System.currentTimeMillis()
        if (now - (saidFail[host] ?: 0L) > 600_000) { saidFail[host] = now
            Glog.w("Your own widget: $host didn't answer (${(e as? AiError)?.message ?: e.message?.takeIf { it.startsWith("HTTP ") } ?: e.javaClass.simpleName})") }
    }
    private val saidFail = java.util.concurrent.ConcurrentHashMap<String, Long>()

    private fun ask(key: String, prompt: String): String = generate(key, prompt, null, own = true)

    /** The widget's design, as Gemini is to answer it. Every field is required: an optional one is often left out. */
    private val DESIGN by lazy { JSONObject("""{"type":"OBJECT","properties":{
        "title":{"type":"STRING"},"icon":{"type":"STRING","enum":${JSONArray(ICONS)}},
        "url":{"type":"STRING"},"every":{"type":"INTEGER"},"graph_url":{"type":"STRING"},"graph_path":{"type":"STRING"},
        "list":{"type":"OBJECT","properties":{"path":{"type":"STRING"},"name":{"type":"STRING"},"image":{"type":"STRING"},"sub":{"type":"STRING"},"wide":{"type":"BOOLEAN"}},"required":["path","name","image","sub","wide"]},
        "rows":{"type":"ARRAY","items":{"type":"OBJECT","properties":{"label":{"type":"STRING"},"path":{"type":"STRING"},"text":{"type":"STRING"},
          "prefix":{"type":"STRING"},"suffix":{"type":"STRING"},"decimals":{"type":"INTEGER"},"big":{"type":"BOOLEAN"},"sign":{"type":"BOOLEAN"},
          "field":{"type":"STRING"},"map":{"type":"STRING"}},"required":["label","path","text","prefix","suffix","decimals","big","sign","field","map"]}}},
        "required":["title","icon","url","every","rows","list","graph_url","graph_path"]}""") }

    /** A schema written with the older type names ("OBJECT") as JSON Schema's own ("object"), all the way down. */
    private fun lower(o: Any?): Any? = when (o) {
        is JSONObject -> JSONObject().also { n -> o.keys().forEach { k -> n.put(k, if (k == "type" && o.opt(k) is String) o.optString(k).lowercase(java.util.Locale.ROOT) else lower(o.opt(k))) } }
        is JSONArray -> JSONArray().also { n -> for (x in 0 until o.length()) n.put(lower(o.opt(x))) }
        else -> o
    }

    /** A model left alone until a time: its free limit was reached (each model has its own). */
    private val skip = java.util.concurrent.ConcurrentHashMap<String, Long>()

    /** Requests today (Google's day), so the helpers that work by themselves leave room for what the person asks. */
    private var day = 0L; private var asked = 0
    @Synchronized private fun counted(): Int {
        val d = nextDay()
        if (d != day) { day = d; asked = prefs?.takeIf { it.getLong("day", 0L) == d }?.getInt("asked", 0) ?: 0 }
        return asked
    }
    @Synchronized private fun count() { counted(); asked++; if (asked % 5 == 0) prefs?.edit()?.putLong("day", day)?.putInt("asked", asked)?.apply() }
    /** Whether a helper that works by itself may still ask today (the free limit is about 500 a day a model). */
    fun roomToday() = counted() < 300

    /**
     * One answer from Gemini as JSON in [schema0]'s shape (the widget's design when null), shared by every helper.
     * [own]: the person asked for this themselves (a refusal is shown where they asked, not as a note on screen).
     * Busy (5xx) or over its free limit: once more, then the second model; a retired model: the newest of its kind;
     * a refused key or a used-up day stops every helper until the key changes or the day turns ([heldFor]).
     * Every failure is an [AiError] in plain words; the key is never in one.
     */
    fun generate(key0: String, prompt: String, schema0: JSONObject?, own: Boolean = false, system: String = "", think: Boolean = false): String {
        val key = cleanKey(key0)
        if (key.isBlank()) fail("Add your Gemini key first")
        heldFor(key)?.let { fail(it) }
        val schema = schema0 ?: DESIGN
        fun body(old: Boolean): String {
            val cfg = if (old) JSONObject().put("responseMimeType", "application/json").put("responseSchema", schema)
                else JSONObject().put("responseFormat", JSONObject().put("text", JSONObject().put("mimeType", "APPLICATION_JSON").put("schema", lower(schema))))
            val b = JSONObject().put("contents", JSONArray().put(JSONObject().put("role", "user").put("parts", JSONArray().put(JSONObject().put("text", prompt)))))
                .put("generationConfig", cfg)
            // (A little thinking first, for a request with many parts to weigh (Ask Glassio's plan): about a second more.
            // Left out of the older shape, the one sent after Google refused the first.)
            if (think && !old) cfg.put("thinkingConfig", JSONObject().put("thinkingLevel", "low"))
            if (system.isNotBlank()) b.put("system_instruction", JSONObject().put("parts", JSONArray().put(JSONObject().put("text", system))))
            return b.toString()
        }
        fun call(m: String, old: Boolean = oldShape): Pair<Int, String> {
            count()
            val req = okhttp3.Request.Builder().url(HOST + m + ":generateContent").header("x-goog-api-key", key)
                .post(body(old).toRequestBody("application/json".toMediaType())).build()
            return http.newCall(req).execute().use { it.code to (it.body?.string() ?: "") }
        }
        val now = System.currentTimeMillis()
        val first = model ?: MODEL
        var m = if ((skip[first] ?: 0L) > now && first != SECOND) SECOND else first
        var (code, text) = call(m)
        // (The newer way to ask for JSON refused: the older one, kept from then on when it is what works.)
        if (code == 400 && !oldShape && !text.contains("API_KEY_INVALID") && !text.contains("FAILED_PRECONDITION")) call(m, old = true).let {
            if (it.first in 200..299) { oldShape = true; Glog.i("Gemini: the older request shape is used") }
            if (it.first != 400) { code = it.first; text = it.second }
        }
        // (The model retired or not offered to this key: the newest fast one it has, remembered.)
        if (code == 404) newest(key)?.let { n -> model = n; prefs?.edit()?.putString("model", n)?.apply(); m = n; call(n).let { code = it.first; text = it.second } }
        // (Busy for a moment (503, seen often): once more a little later, then the second model, which is rarely busy too.)
        if (code >= 500) { Thread.sleep(1200); call(m).let { code = it.first; text = it.second } }
        if (code >= 500 && m != SECOND) call(SECOND).let { code = it.first; text = it.second }
        if (code >= 500) { Thread.sleep(3000); call(m).let { code = it.first; text = it.second } }
        // (The free limit: each model has its own, so the second one is asked; the first is left alone for a while.)
        if (code == 429) {
            val daily = text.contains("PerDay")
            if (m != SECOND) {
                skip[m] = if (daily) nextDay() else now + 60_000
                call(SECOND).let { code = it.first; text = it.second }
            }
            if (code == 429) {
                if (daily && text.contains("PerDay")) hold(key, nextDay(), "Today's free Gemini limit is used up: it starts again tomorrow", own)
                val wait = Regex(""""retryDelay"\s*:\s*"(\d+)""").find(text)?.groupValues?.get(1)?.toLongOrNull()?.coerceIn(20, 300) ?: 60
                hold(key, now + wait * 1000, "Gemini's free limit was reached: try again in a minute", own)
            }
        }
        if (code == 400 && text.contains("FAILED_PRECONDITION")) hold(key, Long.MAX_VALUE, "Gemini's free use isn't offered in this country", own)
        if (code == 401 || code == 403 || (code == 400 && (text.contains("API_KEY_INVALID") || text.contains("API key", true))))
            hold(key, Long.MAX_VALUE, if (text.contains("leaked", true)) "Google blocked this Gemini key: make a new one" else "The Gemini key was refused: check it", own)
        if (code == 400) fail("Gemini refused the request")
        if (code >= 500) { Glog.w("Gemini: busy (HTTP $code)"); fail("Gemini is busy: try again in a moment") }
        if (code !in 200..299) { Glog.w("Gemini: HTTP $code"); fail("Gemini didn't answer") }
        // (A refused prompt has no candidates; a stopped answer says why: each told in plain words, never JSON's.)
        val j = runCatching { JSONObject(text) }.getOrNull() ?: fail("Gemini didn't answer")
        if (j.optJSONObject("promptFeedback")?.optString("blockReason").orEmpty().isNotBlank()) fail("Gemini refused this request")
        val c = j.optJSONArray("candidates")?.optJSONObject(0)
        when (c?.optString("finishReason").orEmpty()) {
            "RECITATION" -> fail("Gemini stopped: these words are too close to published ones", "recitation")
            "MAX_TOKENS" -> fail("Gemini's answer was too long: ask for less")
            "SAFETY", "PROHIBITED_CONTENT", "BLOCKLIST", "SPII", "IMAGE_SAFETY" -> fail("Gemini refused this content")
            "LANGUAGE" -> fail("Gemini doesn't support this language")
        }
        val parts = c?.optJSONObject("content")?.optJSONArray("parts") ?: fail("Gemini refused the request")
        return (0 until parts.length()).joinToString("") { parts.optJSONObject(it)?.takeIf { p -> !p.optBoolean("thought") }?.let { p -> str(p, "text") }.orEmpty() }
            .ifBlank { fail("Gemini refused the request") }
    }

    /** The key was saved again: asked afresh (a key refused before may have been put right at Google's). */
    fun keySaved() { held = null; skip.clear() }

    /** The newest stable "…-flash-lite" model the key may use (never a speech or picture one: the name is matched whole). */
    private fun newest(key: String): String? = runCatching {
        val req = okhttp3.Request.Builder().url(HOST.removeSuffix("/") + "?pageSize=200").header("x-goog-api-key", key).build()
        val j = http.newCall(req).execute().use { JSONObject(it.body?.string() ?: "{}") }
        val ms = j.optJSONArray("models") ?: return null
        (0 until ms.length()).map { ms.getJSONObject(it) }
            .filter { m -> (0 until (m.optJSONArray("supportedGenerationMethods")?.length() ?: 0)).any { m.getJSONArray("supportedGenerationMethods").optString(it) == "generateContent" } }
            .map { it.optString("name").removePrefix("models/") }
            .filter { Regex("""gemini-[\d.]+-flash-lite""").matches(it) }
            .maxByOrNull { n -> n.removePrefix("gemini-").substringBefore("-flash").split('.').map { it.toIntOrNull() ?: 0 }.let { it.getOrElse(0) { 0 } * 1000 + it.getOrElse(1) { 0 } } }
    }.getOrNull()

    private fun prompt(words: String, lang: String, tmdb: Boolean, tmdbLang: String) = """
        You design one small widget for a TV home screen, from what the person wrote: "${words.take(400)}".
        Today is ${java.time.LocalDate.now()}. Answer only with the design. Rules:
        - "url": one public HTTPS address, written whole with "https://", that answers JSON to a plain GET with no key, no sign-in and no cookie.
          Put everything the address needs in it. Leave it empty only when the widget needs no live data.
          Sources known to work today with no key:
          weather api.open-meteo.com/v1/forecast?latitude=..&longitude=..&current=temperature_2m,weather_code (air quality: air-quality-api.open-meteo.com/v1/air-quality);
          currencies open.er-api.com/v6/latest/USD (every currency, the Iraqi dinar too), api.frankfurter.dev/v1/latest?base=USD;
          crypto api.coingecko.com/api/v3/simple/price?ids=bitcoin&vs_currencies=usd&include_24hr_change=true, api.coinbase.com/v2/prices/BTC-USD/spot;
          gold and silver api.gold-api.com/price/XAU; a stock query1.finance.yahoo.com/v8/finance/chart/AAPL?range=1d&interval=5m;
          scores site.api.espn.com/apis/site/v2/sports/soccer/eng.1/scoreboard (basketball/nba, football/nfl …), league tables
          site.api.espn.com/apis/v2/sports/soccer/eng.1/standings, Formula 1 api.jolpi.ca/ergast/f1/current/driverStandings.json;
          news hn.algolia.com/api/v1/search?tags=front_page, api.spaceflightnewsapi.net/v4/articles/?limit=5;
          space api.wheretheiss.at/v1/satellites/25544, the next launches ll.thespacedevs.com/2.3.0/launches/upcoming/?limit=3&mode=list;
          earthquakes earthquake.usgs.gov/earthquakes/feed/v1.0/summary/4.5_day.geojson (a list at "features", each name at "properties.title");
          sunrise api.sunrise-sunset.org/json?lat=..&lng=..&formatted=0; public holidays date.nager.at/api/v3/NextPublicHolidays/DE;
          prayer times api.aladhan.com/v1/timingsByCity?city=..&country=..; the Quran api.alquran.cloud; a quote zenquotes.io/api/today;
          time timeapi.io/api/v1/time/current/zone?timeZone=Europe/London; TV schedule api.tvmaze.com/schedule; music charts api.deezer.com/chart;
          GitHub api.github.com; Wikipedia en.wikipedia.org/api/rest_v1.
          Never these (shut down, or they need a key now): restcountries.com, api.coincap.io, api.exchangerate.host, openaq, balldontlie,
          football-data.org, reddit.com, ergast.com, numbersapi.com, worldtimeapi.org, api.spacexdata.com, api.quotable.io, api.coindesk.com,
          api.open-notify.org, lldev.thespacedevs.com, NASA's DEMO_KEY.
        - Every value shown must already be in that one answer: never an address that only lists ids or links that
          need more requests (Hacker News' topstories.json is ids only; its titles are in hn.algolia.com's search).
        - "Next", "upcoming", "today": choose an address whose answer is already about that time and in order, and
          put today's date in it when the address takes one. Never an old or test copy of a source.
        - Films, series, actors, what is new or popular to watch: use TMDB, api.themoviedb.org/3 (for example
          /trending/movie/day, /trending/tv/week, /movie/now_playing, /movie/upcoming, /tv/on_the_air,
          /discover/movie?with_genres=27, /search/movie?query=…, /movie/{id}, /person/popular), adding
          "language=$tmdbLang" and, when a country matters, "region=XX". TMDB_STATE
        - A list of things (films, people, headlines, games, earthquakes) goes in "list": "path" to the list in the
          answer ("results"; "$" when the answer itself is the list), "name" where each item's name is inside the item
          (a dotted path is fine: "properties.title"), "image" where its picture address is ("poster_path" /
          "profile_path" on TMDB; empty when the items have no picture: they then show as lines of writing), "sub" a
          second short value (a date, a rating, a score) or empty. "rows" may then be empty. With no list, every
          field of "list" is an empty string and "wide" is false. "wide": true when the pictures are landscape photos
          (wallpapers, photos of the day, news pictures), false for posters and faces. A picture's address may be a
          path on the source's own site ("/th?id=…"): Glassio completes it. Bing's daily photos:
          www.bing.com/HPImageArchive.aspx?format=js&idx=0&n=8&mkt=en-US (list "images", name "title", image "url", sub "startdate").
          Photos of a subject the person names (mountains, cars, space): PHOTO_STATE
        - "rows": 0 to 5 lines (an empty list when "list" shows everything). Fields not used are empty strings. "path" is where the value is in that JSON answer, with dots ("bitcoin.usd",
          "rates.EUR", "data.0.name"; "-1" or "last" is a list's last item); leave it empty and fill "text" for words that don't change. "field" names the
          part to show of each item when the path is a list of objects.
        - "map" (else empty): when the value is a code or a fixed word and the person wants it as an emoji, an
          icon or other words, write what to show for every value the source can give, as "value=shown|value=shown",
          several values with commas, "*" for any other: Open-Meteo's weather_code as emojis is
          "0=☀️|1=🌤️|2=⛅|3=☁️|45,48=🌫️|51,53,55,56,57=🌦️|61,63,65,66,67,80,81,82=🌧️|71,73,75,77,85,86=❄️|95,96,99=⛈️|*=🌡️"
          (add a word after the emoji when there is room). Emojis may also be written in "text", "prefix" and "suffix".
        - One row is "big": the main value, a number or a few words (a long sentence goes in an ordinary row).
          "sign": true only for a change or difference that can go up or down (a percent, a gain or loss), shown green
          or red; never for a temperature, a coordinate, a position or a score.
          "decimals" for numbers (-1 lets Glassio choose; 0 for counts and years); "prefix" / "suffix" such as "$" or "%".
        - Dates and times: point at them as they are ("2026-12-04T12:55:00Z", or seconds since 1970): Glassio shows
          them in the TV's own time and language. No prefix or suffix on them.
        - Use the free source the person named, if any; else the best known one for that country or subject.
        - "graph_url" / "graph_path" (optional, when a line graph helps, such as a price over the day): a second public
          HTTPS JSON address with no key and where its list of points is (each point a number, or a pair whose last
          value is the number), e.g. api.coingecko.com/api/v3/coins/bitcoin/market_chart?vs_currency=usd&days=1 with
          path "prices". Leave both empty otherwise.
        - "every": seconds between readings (60 to 86400), as often as the value really changes.
        - "title" and "label"s short, written in $lang.
    """.trimIndent()

    /**
     * Makes the design for [words] and tries it (off the main thread). Gemini is asked once more when a value isn't
     * where it said, told what the answer holds.
     */
    fun make(key: String, words: String, lang0: String, room: Boolean = false, tmdb: String = ""): Result<Spec> = runCatching {
        // (A graph asked for in the words, or a Large / Big card with room for one: Gemini left it out when optional.)
        val graphWanted = room || Regex("(?i)graph|chart|trend|curve|رسم|مخطط|منحنى").containsMatchIn(words)
        // (The words' own language when they aren't in Latin letters (Arabic, Persian, Russian…), else the TV's: Gemini
        // wrote English words' labels in Spanish once.)
        val lang = if (words.any { it.isLetter() && it.code > 0x24F }) "the same language as the person's words"
            else java.util.Locale(lang0).getDisplayLanguage(java.util.Locale.ENGLISH).ifBlank { "English" }
        if (cleanKey(key).isBlank()) fail("Add your Gemini key first")
        val tmdbLang = lang0.ifBlank { "en" }
        val ask0 = prompt(words, lang, tmdb.isNotBlank(), tmdbLang).replace("TMDB_STATE",
            if (tmdb.isNotBlank()) "Glassio adds the person's TMDB key itself: never put a key in the address." else "This person has no TMDB key: only if nothing else can do it.") + if (graphWanted) "\n- A line graph is wanted: fill graph_url and graph_path whenever the value has a history (a price, a rate)." else ""
        var spec = parse(ask(key, ask0.replace("PHOTO_STATE", listOfNotNull(
            "Pexels api.pexels.com/v1/search?query=WORDS&orientation=landscape&per_page=20 (list \"photos\", name \"alt\", image \"src.large\", sub \"photographer\"; api.pexels.com/v1/curated?per_page=20 for the day's picks)".takeIf { pexelsKey.isNotBlank() },
            "Pixabay pixabay.com/api/?q=WORDS&image_type=photo&orientation=horizontal&safesearch=true&per_page=20 (list \"hits\", name \"tags\", image \"webformatURL\", sub \"user\")".takeIf { pixabayKey.isNotBlank() },
            "Unsplash api.unsplash.com/search/photos?query=WORDS&orientation=landscape&per_page=20 (list \"results\", name \"alt_description\", image \"urls.regular\", sub \"user.name\"; api.unsplash.com/photos/random?count=20&orientation=landscape&query=WORDS with list \"$\")".takeIf { unsplashKey.isNotBlank() })
            .joinToString("; ").ifBlank { "this person has no Pexels, Pixabay or Unsplash key: use another free source with no key" }
            .let { if (pexelsKey.isNotBlank() || pixabayKey.isNotBlank() || unsplashKey.isNotBlank()) "$it. Glassio adds the person's key itself: never put a key in the address; \"wide\" is true, \"every\" 3600 or more." else it }))) ?: fail("Gemini's answer couldn't be read")
        // (TMDB with no key here: said at once, never a second question to Gemini that can't help.)
        if (isTmdb(spec.url) && tmdb.isBlank()) fail("Films and series need your TMDB key: add it first")
        if (isPexels(spec.url) && pexelsKey.isBlank()) fail("Add your Pexels key first")
        if (isPixabay(spec.url) && pixabayKey.isBlank()) fail("Add your Pixabay key first")
        if (isUnsplash(spec.url) && unsplashKey.isBlank()) fail("Add your Unsplash key first")
        // (What the design says isn't in the answer: its paths, and its list when that has no item.)
        fun lacking(sp: Spec, got: Result<Any>): List<String> =
            sp.rows.filter { it.path.isNotBlank() && (got.isFailure || !shows(at(got.getOrNull(), it.path), it)) }.map { it.path } +
                listOfNotNull(sp.list?.takeIf { got.isFailure || items(got.getOrNull(), it).isEmpty() }?.let { "list " + it.path })
        // (Values to read with no address to read them from: asked again like a value not found.)
        if (spec.url.isBlank() && (spec.list != null || spec.rows.any { it.path.isNotBlank() }))
            spec = parse(ask(key, ask0 + "\n\nYour last design had values to read but no https address: give the address.")) ?: spec
        if (spec.url.isBlank() && (spec.list != null || spec.rows.any { it.path.isNotBlank() })) fail("Gemini found no working source for this: try other words")
        if (spec.url.isNotBlank()) {
            val got = fetch(spec.url, tmdb)
            val missing = lacking(spec, got)
            if (missing.isNotEmpty()) {
                val seen = got.fold({ it.toString().take(1500) }, { "the address failed: ${it.message}" })
                Glog.i("Your own widget: asked again (${missing.size} of its values not found in the source's answer)")
                spec = parse(ask(key, ask0 + "\n\nYour last design used ${spec.url} and these paths found nothing: " +
                    missing.joinToString() + ". What that address answers (the start): $seen\nFix the address or the paths.")) ?: spec
                // (Still nothing where it says, or no address this time: not kept, the person is told, rather than a
                // card of dashes.)
                val again = if (spec.url.isBlank()) null else fetch(spec.url, tmdb)
                if ((again == null && (spec.list != null || spec.rows.any { it.path.isNotBlank() })) || (again != null && lacking(spec, again).isNotEmpty()))
                    fail("Gemini found no working source for this: try other words")
            }
        }
        if (spec.rows.isEmpty() && spec.list == null) fail("Gemini gave no lines")
        // (A graph that doesn't come is left out, the widget kept: it is extra.)
        // (Only when it answered without points: a refusal of the moment (429) keeps it, the card asks again later.)
        val g = if (spec.graph.isBlank()) null else fetch(spec.graph, tmdb)
        if (g != null && g.isSuccess && points(g.getOrNull(), spec.graphPath).size < 2) {
            Glog.i("Your own widget: its graph had no points, left out")
            spec = Spec(spec.title, spec.icon, spec.url, spec.every, spec.rows, list = spec.list)
        }
        Glog.i("Your own widget: made (${spec.rows.size} lines${if (spec.graph.isNotBlank()) ", a graph" else ""}${if (spec.list != null) ", a list" else ""}, ${if (spec.url.isBlank()) "no address" else spec.url.substringAfter("://").substringBefore('/')}, every ${spec.every} s)")
        spec
    }.recoverCatching { e ->
        // (Only Glassio's own words reach the screen and the log: the network's ("Unable to resolve host …") and a
        // library's (which can quote the request) never do.)
        if (e is AiError) throw e
        Glog.w("Your own widget: ${e.javaClass.simpleName}"); fail("Gemini didn't answer")
    }.onFailure { Glog.w("Your own widget: ${it.message}") }
}
