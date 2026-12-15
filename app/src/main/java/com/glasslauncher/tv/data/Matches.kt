package com.glasslauncher.tv.data

import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/**
 * Football matches for the Matches widget (#72): the chosen leagues' games of today and the next days, live scores, and
 * alerts when something happens in a favourite team's game.
 *
 * Where they come from, in turn (the first that answers for a league is used):
 * 1. ESPN's public scoreboard (no key; not an official service: it may change without notice). Live, with the scorers.
 * 2. football-data.org with the person's own key (free: 12 competitions, scores a little late).
 * 3. API-Football with the person's own key (free: 100 requests a day), also for leagues ESPN doesn't carry (Iraq,
 *    Egypt, the Emirates, Qatar, Morocco): the league is found by its country through API-Football itself.
 * Nothing goes out but the league and the day asked for (and the key to its own service).
 */
object Matches {
    /** A league: its name, ESPN's code, football-data.org's code, API-Football's country (its league found there). */
    class League(val key: String, val name: String, val espn: String?, val fd: String?, val afCountry: String?, val afName: String? = null,
                 /** ESPN's sport ("soccer"; the others (#73) only from ESPN, and alerts only for their start and end). */
                 val sport: String = "soccer")
    val LEAGUES = listOf(
        League("eng.1", "Premier League", "eng.1", "PL", "England", "Premier League"),
        League("esp.1", "LaLiga", "esp.1", "PD", "Spain", "La Liga"),
        League("ita.1", "Serie A", "ita.1", "SA", "Italy", "Serie A"),
        League("ger.1", "Bundesliga", "ger.1", "BL1", "Germany", "Bundesliga"),
        League("fra.1", "Ligue 1", "fra.1", "FL1", "France", "Ligue 1"),
        League("uefa.champions", "Champions League", "uefa.champions", "CL", "World", "UEFA Champions League"),
        League("uefa.europa", "Europa League", "uefa.europa", null, "World", "UEFA Europa League"),
        League("ksa.1", "Saudi Pro League", "ksa.1", null, "Saudi-Arabia", "Pro League"),
        League("afc.champions", "AFC Champions League", "afc.champions", null, "World", "AFC Champions League"),
        League("fifa.world", "World Cup", "fifa.world", "WC", "World", "World Cup"),
        League("ned.1", "Eredivisie", "ned.1", "DED", "Netherlands", "Eredivisie"),
        League("por.1", "Primeira Liga", "por.1", "PPL", "Portugal", "Primeira Liga"),
        League("tur.1", "Süper Lig", "tur.1", null, "Turkey", "Süper Lig"),
        League("usa.1", "MLS", "usa.1", null, "USA", "Major League Soccer"),
        League("conmebol.libertadores", "Copa Libertadores", "conmebol.libertadores", "CLI", "World", "CONMEBOL Libertadores"),
        // (Not on ESPN: only with an API-Football key.)
        League("irq.1", "Iraq Stars League", null, null, "Iraq"),
        League("egy.1", "Egyptian Premier League", null, null, "Egypt"),
        League("uae.1", "UAE Pro League", null, null, "United-Arab-Emirates"),
        League("qat.1", "Qatar Stars League", null, null, "Qatar"),
        League("mar.1", "Botola Pro", null, null, "Morocco"),
        // Other sports (#73), ESPN only.
        League("nba", "NBA", "nba", null, null, sport = "basketball"),
        League("wnba", "WNBA", "wnba", null, null, sport = "basketball"),
        League("nfl", "NFL", "nfl", null, null, sport = "football"),
        League("nhl", "NHL", "nhl", null, null, sport = "hockey"),
        League("mlb", "MLB", "mlb", null, null, sport = "baseball"),
        League("ipl", "Indian Premier League (cricket)", "8048", null, null, sport = "cricket"),
    )
    fun league(key: String) = LEAGUES.firstOrNull { it.key == key }
    /** Chosen by default: the two biggest club competitions and the TV's own region's league. */
    fun defaults(): List<String> {
        val z = java.util.TimeZone.getDefault().id
        val home = when (z) { "Asia/Riyadh" -> "ksa.1"; "Asia/Baghdad" -> "irq.1"; "Africa/Cairo" -> "egy.1"; "Asia/Dubai" -> "uae.1"; "Asia/Qatar" -> "qat.1"
            "Africa/Casablanca" -> "mar.1"; "Europe/Istanbul" -> "tur.1"; "Europe/Madrid" -> "esp.1"; "Europe/Rome" -> "ita.1"; "Europe/Berlin" -> "ger.1"
            "Europe/Paris" -> "fra.1"; "Europe/Amsterdam" -> "ned.1"; "Europe/Lisbon" -> "por.1"; else -> if (z.startsWith("America/")) "usa.1" else "eng.1" }
        return listOf("uefa.champions", "eng.1", "esp.1", home).distinct()
    }

    class Team(val name: String, val short: String, val logo: String)
    /** A favourite team's name as another source writes it ("Al Hilal" / "Al-Hilal Saudi FC", "Real Madrid CF"). */
    private fun key(n: String) = java.text.Normalizer.normalize(n.lowercase(), java.text.Normalizer.Form.NFD).replace(Regex("\\p{M}"), "")
        .replace(Regex("\\b(fc|cf|sc|afc|ac|club|saudi|s\\.?c\\.?)\\b"), " ").replace(Regex("[^a-z0-9]"), "")
    fun same(a: String, b: String): Boolean { val x = key(a); val y = key(b); return x == y || (x.length >= 5 && y.length >= 5 && (x.contains(y) || y.contains(x))) }
    class Ev(val kind: String, val home: Boolean, val who: String, val minute: String)
    class Match(val id: String, val league: String, val home: Team, val away: Team, val hs: Int?, val aws: Int?,
                /** "pre", "in", "half", "post"; "off": postponed, stopped or called off (no alerts, never "Full-time") */
                val state: String, val clock: String, val start: Long, val events: List<Ev>, val source: String,
                /** The scores as the source writes them (cricket: "185/6"), when they aren't plain numbers. */
                val hsText: String? = null, val awsText: String? = null) {
        fun score() = if (hsText != null || awsText != null) "${hsText ?: hs ?: 0} - ${awsText ?: aws ?: 0}" else "${hs ?: 0} - ${aws ?: 0}"
        val live get() = state == "in" || state == "half"
        fun has(team: String) = same(team, home.name) || same(team, away.name)
    }

    /** What the widget shows: the matches of the leagues asked for, and where they came from. */
    val shown = androidx.compose.runtime.mutableStateOf<List<Match>>(emptyList())
    val source = androidx.compose.runtime.mutableStateOf("")
    val problem = androidx.compose.runtime.mutableStateOf("")
    /** Bumped when [shown] changes. */
    val rev = androidx.compose.runtime.mutableIntStateOf(0)
    /** When the matches were last read. */
    @Volatile var readAt = 0L
    /** Every team in the chosen leagues' matches (before the favourites' filter): the list to choose favourites from. */
    val teams = androidx.compose.runtime.mutableStateOf<List<String>>(emptyList())

    private val day = DateTimeFormatter.ofPattern("yyyyMMdd")

    /** API-Football answers its errors with HTTP 200 and an "errors" object (a wrong key, the day's requests used up). */
    private fun afGet(url: String, key: String): JSONObject {
        val j = JSONObject(get(url, "x-apisports-key" to key))
        val e = j.opt("errors")
        val msg = when (e) { is JSONObject -> e.keys().asSequence().map { e.optString(it) }.joinToString("; "); is JSONArray -> (0 until e.length()).joinToString("; ") { e.optString(it) }; else -> "" }
        if (msg.isNotBlank()) { afError = msg.take(120); throw IllegalStateException("API-Football: refused") }
        afError = ""
        return j
    }
    /** API-Football's own words when it refused (shown on the widget, never the key). */
    @Volatile var afError = ""

    private fun get(url: String, header: Pair<String, String>? = null): String {
        val c = URL(url).openConnection() as HttpURLConnection
        c.connectTimeout = 8000; c.readTimeout = 12000
        c.setRequestProperty("Accept", "application/json"); c.setRequestProperty("User-Agent", "Glassio")
        header?.let { c.setRequestProperty(it.first, it.second) }
        try {
            if (c.responseCode !in 200..299) throw IllegalStateException("HTTP ${c.responseCode}")
            return c.inputStream.bufferedReader().use { it.readText() }
        } finally { c.disconnect() }
    }

    // ---- ESPN ----
    private fun espn(sport: String, code: String, d: LocalDate): List<Match> {
        val j = JSONObject(get("https://site.api.espn.com/apis/site/v2/sports/$sport/$code/scoreboard?dates=${day.format(d)}"))
        val evs = j.optJSONArray("events") ?: return emptyList()
        return (0 until evs.length()).mapNotNull { i -> runCatching {
            val e = evs.getJSONObject(i); val c = e.getJSONArray("competitions").getJSONObject(0)
            val st = e.getJSONObject("status"); val type = st.getJSONObject("type")
            val teams = c.getJSONArray("competitors").let { a -> (0 until a.length()).map { a.getJSONObject(it) } }
            val h = teams.first { it.optString("homeAway") == "home" }; val a = teams.first { it.optString("homeAway") == "away" }
            // (Its short name as ESPN writes it ("Coventry", "Real Sociedad"): the tiles have room for it under the badge.)
            fun team(o: JSONObject) = o.getJSONObject("team").let { t -> Team(t.optString("displayName"), t.optString("shortDisplayName").ifBlank { t.optString("abbreviation") }, t.optString("logo")) }
            val nm = type.optString("name")
            val state = when {
                nm == "STATUS_HALFTIME" -> "half"
                listOf("POSTPONED", "CANCELED", "CANCELLED", "ABANDONED", "SUSPENDED", "DELAYED").any { it in nm } -> "off"
                type.optString("state") == "in" -> "in"
                type.optString("state") == "post" -> if (type.optBoolean("completed", true)) "post" else "off"
                else -> "pre" }
            val hid = h.getJSONObject("team").optString("id")
            val det = c.optJSONArray("details") ?: JSONArray()
            val events = (0 until det.length()).mapNotNull { k -> det.getJSONObject(k).let { x ->
                val kind = when { x.optBoolean("scoringPlay") -> "goal"; x.optBoolean("redCard") -> "red"; else -> null } ?: return@let null
                val who = x.optJSONArray("athletesInvolved")?.optJSONObject(0)?.optString("displayName").orEmpty()
                Ev(kind, x.optJSONObject("team")?.optString("id") == hid, who, x.optJSONObject("clock")?.optString("displayValue").orEmpty())
            } }
            val started = state != "pre"
            // (A score that isn't a plain number (cricket's "185/6"): its leading runs count for the changes, shown as written.)
            fun num(x: String) = x.toIntOrNull() ?: Regex("^\\d+").find(x)?.value?.toIntOrNull()
            val hsx = h.optString("score"); val asx = a.optString("score")
            Match("espn:" + e.getString("id"), code, team(h), team(a), if (started) num(hsx) else null,
                if (started) num(asx) else null, state, st.optString("displayClock"),
                java.time.OffsetDateTime.parse(e.getString("date").let { if (it.length == 17) it.dropLast(1) + ":00Z" else it }).toInstant().toEpochMilli(), events, "ESPN",
                hsx.takeIf { started && it.toIntOrNull() == null && it.isNotBlank() }, asx.takeIf { started && it.toIntOrNull() == null && it.isNotBlank() })
        }.getOrNull() }
    }

    // ---- football-data.org ----
    private fun footballData(code: String, from: LocalDate, to: LocalDate, key: String): List<Match> {
        val j = JSONObject(get("https://api.football-data.org/v4/competitions/$code/matches?dateFrom=$from&dateTo=$to", "X-Auth-Token" to key))
        val ms = j.optJSONArray("matches") ?: return emptyList()
        return (0 until ms.length()).mapNotNull { i -> runCatching {
            val m = ms.getJSONObject(i)
            fun team(o: JSONObject) = Team(o.optString("shortName").ifBlank { o.optString("name") }, o.optString("tla"), o.optString("crest"))
            val s = m.optString("status")
            val state = when (s) { "IN_PLAY", "LIVE" -> "in"; "PAUSED" -> "half"; "FINISHED", "AWARDED" -> "post"; "SUSPENDED", "POSTPONED", "CANCELLED" -> "off"; else -> "pre" }
            val ft = m.optJSONObject("score")?.optJSONObject("fullTime")
            fun sc(k: String) = ft?.takeIf { !it.isNull(k) }?.optInt(k)
            Match("fd:" + m.getLong("id"), "", team(m.getJSONObject("homeTeam")), team(m.getJSONObject("awayTeam")), sc("home"), sc("away"), state,
                m.optInt("minute", 0).takeIf { it > 0 }?.let { "$it'" }.orEmpty(), java.time.Instant.parse(m.getString("utcDate")).toEpochMilli(), emptyList(), "football-data.org")
        }.getOrNull() }
    }

    // ---- API-Football ----
    /** A league's number at API-Football, found by its country (kept for a month in [afIds]). */
    private val afIds = java.util.concurrent.ConcurrentHashMap<String, Pair<Int, Int>>()
    private fun afLeague(l: League, key: String): Pair<Int, Int>? {
        afIds[l.key]?.let { return it }
        val j = afGet("https://v3.football.api-sports.io/leagues?country=${java.net.URLEncoder.encode(l.afCountry, "UTF-8")}&current=true", key)
        val r = j.optJSONArray("response") ?: return null
        val all = (0 until r.length()).map { r.getJSONObject(it) }
        // (By its name where it is known (the cups too: API-Football calls them "Cup"); else the country's top league:
        // a league, not a cup, not a second division, youth or women's one, the lowest number, which is the oldest entry.)
        val lower = Regex("(?i)(women|femin|u\\d\\d|reserve|youth|\\b2\\b|ii\\b|second|1st division|division 1|cup|super cup)")
        val pick = (if (l.afName != null) all.firstOrNull { it.getJSONObject("league").optString("name").equals(l.afName, true) }
            else all.filter { it.getJSONObject("league").optString("type").equals("League", true) && !lower.containsMatchIn(it.getJSONObject("league").optString("name")) }
                .minByOrNull { it.getJSONObject("league").optInt("id") }) ?: return null
        val id = pick.getJSONObject("league").getInt("id")
        val season = pick.optJSONArray("seasons")?.let { s -> (0 until s.length()).map { s.getJSONObject(it) }.firstOrNull { it.optBoolean("current") }?.optInt("year") } ?: LocalDate.now().year
        Glog.i("Matches: ${l.name} is league $id at API-Football (season $season)")
        return (id to season).also { afIds[l.key] = it }
    }
    private fun apiFootball(l: League, from: LocalDate, to: LocalDate, key: String): List<Match> {
        val (id, season) = afLeague(l, key) ?: return emptyList()
        val j = afGet("https://v3.football.api-sports.io/fixtures?league=$id&season=$season&from=$from&to=$to", key)
        val r = j.optJSONArray("response") ?: return emptyList()
        return (0 until r.length()).mapNotNull { i -> runCatching {
            val o = r.getJSONObject(i); val f = o.getJSONObject("fixture"); val st = f.getJSONObject("status"); val t = o.getJSONObject("teams"); val g = o.getJSONObject("goals")
            fun team(x: JSONObject) = Team(x.optString("name"), x.optString("name").take(3).uppercase(), x.optString("logo"))
            val state = when (st.optString("short")) { "1H", "2H", "ET", "P", "LIVE", "BT" -> "in"; "HT" -> "half"; "FT", "AET", "PEN", "AWD", "WO" -> "post"
                "INT", "SUSP", "PST", "ABD", "CANC" -> "off"; else -> "pre" }
            Match("af:" + f.getLong("id"), "", team(t.getJSONObject("home")), team(t.getJSONObject("away")), g.takeIf { !it.isNull("home") }?.optInt("home"),
                g.takeIf { !it.isNull("away") }?.optInt("away"), state, st.optInt("elapsed", 0).takeIf { it > 0 }?.let { "$it'" }.orEmpty(),
                f.getLong("timestamp") * 1000, emptyList(), "API-Football")
        }.getOrNull() }
    }

    /**
     * One league's matches from [from] to [to], from the first source that answers, in the order asked ([order]:
     * "auto" = ESPN, football-data.org, API-Football; or one of them first).
     */
    private fun fetch(st: Settings, l: League, from: LocalDate, to: LocalDate, order: String): Pair<List<Match>, String>? {
        val srcs = buildList {
            if (l.espn != null) add("espn")
            if (l.fd != null && st.footballDataKey.isNotBlank()) add("fd")
            if (l.afCountry != null && st.apiFootballKey.isNotBlank()) add("af")
        }.sortedBy { if (it == order) 0 else 1 }
        for (s in srcs) {
            val r = runCatching {
                when (s) {
                    "espn" -> generateSequence(from) { it.plusDays(1) }.takeWhile { !it.isAfter(to) }.flatMap { espn(l.sport, l.espn!!, it) }.toList()
                    "fd" -> footballData(l.fd!!, from, to, st.footballDataKey)
                    else -> apiFootball(l, from, to, st.apiFootballKey)
                }
            }
            // (The key's error is never logged: only which source didn't answer and how.)
            r.onFailure { Glog.w("Matches: ${l.name} from ${name(s)} didn't answer (${it.javaClass.simpleName}${it.message?.takeIf { m -> m.startsWith("HTTP") }?.let { m -> " $m" }.orEmpty()})") }
            // (Each match carries the league it was asked for, whatever the source calls it.)
            r.getOrNull()?.let { ms -> return ms.map { Match(it.id, l.key, it.home, it.away, it.hs, it.aws, it.state, it.clock, it.start, it.events, it.source, it.hsText, it.awsText) } to name(s) }
        }
        return null
    }
    fun name(s: String) = when (s) { "espn" -> "ESPN"; "fd" -> "football-data.org"; else -> "API-Football" }

    /** Each league's days: kept for a while (today briefly while a game is on or near). */
    private class Kept(val at: Long, val list: List<Match>, val from: String)
    private val kept = java.util.concurrent.ConcurrentHashMap<String, Kept>()

    /** The options of the widget(s) asking: leagues, favourite teams, days ahead, source order. */
    class Want(val leagues: List<String>, val teams: List<String>, val days: Int, val order: String)

    /** Reads what [w] asks for now (main thread result in [shown]). */
    fun refresh(st: Settings, w: Want): Boolean {
        val today = LocalDate.now(); val to = today.plusDays(w.days.toLong())
        val now = System.currentTimeMillis()
        val all = ArrayList<Match>(); val froms = LinkedHashSet<String>(); var failed = 0
        for (k in w.leagues) {
            val l = league(k) ?: continue
            val c = kept[k + "|" + w.order + "|" + w.days]
            val soon = c?.list?.any { it.live || (it.state == "pre" && it.start - now in -10 * 60_000L..15 * 60_000L) } == true
            // (API-Football's free 100 requests a day: a live game is read again every 5 minutes there, not every minute.)
            // (Fast while a game is on, his ask: ESPN every 25 s; between games every 5 minutes.)
            val ttl = if (!soon) 5 * 60_000L else if (c?.from == "API-Football") 5 * 60_000L else 25_000L
            val full = kept[k + "|" + w.order + "|" + w.days + "|full"]
            val r = when {
                c != null && now - c.at < ttl -> c.list to c.from
                // (While a game is on: only yesterday and today asked again, the next days kept for 15 minutes.)
                soon && c != null && full != null && now - full.at < 15 * 60_000L -> fetch(st, l, today.minusDays(1), today, w.order)?.let { (fresh, from) ->
                    val ids = fresh.map { it.id }.toSet()
                    (fresh + c.list.filter { it.id !in ids && java.time.Instant.ofEpochMilli(it.start).atZone(ZoneId.systemDefault()).toLocalDate().isAfter(today) }) to from
                }?.also { kept[k + "|" + w.order + "|" + w.days] = Kept(now, it.first, it.second) }
                else -> fetch(st, l, today.minusDays(1), to, w.order)?.also { kept[k + "|" + w.order + "|" + w.days] = Kept(now, it.first, it.second); kept[k + "|" + w.order + "|" + w.days + "|full"] = Kept(now, it.first, it.second) }
            }
            if (r == null) { failed++; c?.let { all += it.list; froms += it.from }; continue }
            all += r.first; froms += r.second
        }
        val zone = ZoneId.systemDefault()
        // Today's and the coming days' games, yesterday's only if they ended in the last 6 hours.
        val recent = all.filter { m -> m.live || m.start >= today.atStartOfDay(zone).toInstant().toEpochMilli() || (m.state == "post" && now - m.start < 8 * 3600_000L) }
        val allTeams = all.flatMap { listOf(it.home.name, it.away.name) }.distinct().sorted()
        val keep = recent
            .filter { m -> w.teams.isEmpty() || w.teams.any { m.has(it) } }
            .distinctBy { it.id }
            .sortedWith(compareBy<Match>({ if (it.live) 0 else if (it.state == "pre" || it.state == "off") 1 else 2 }, { if (it.state == "post") -it.start else it.start }))
        notice(keep)
        readAt = System.currentTimeMillis()
        android.os.Handler(android.os.Looper.getMainLooper()).post {
            shown.value = keep; source.value = froms.joinToString(" · "); rev.intValue++; teams.value = allTeams
            problem.value = when {
                afError.isNotBlank() && w.leagues.mapNotNull { league(it) }.any { it.espn == null } -> "API-Football: $afError"
                w.leagues.isEmpty() -> "Choose leagues"
                failed == w.leagues.size && all.isEmpty() -> "The match services didn't answer"
                w.leagues.mapNotNull { league(it) }.any { it.espn == null && st.apiFootballKey.isBlank() } -> "Some leagues need an API-Football key"
                else -> ""
            }
        }
        return keep.any { it.live || (it.state == "pre" && it.start - now < 15 * 60_000L) }
    }

    // ---- Alerts ----
    /** The last state seen of each match, to tell what changed: score, red cards, state. */
    private val seen = java.util.concurrent.ConcurrentHashMap<String, Triple<String, Pair<Int, Int>, Int>>()
    /** What the alerts are for (from the widget: [AlertWant]). */
    @Volatile var alerts: AlertWant? = null
    class AlertWant(val teams: List<String>, val all: Boolean, val goals: Boolean, val startEnd: Boolean, val reds: Boolean, val chime: Boolean, val player: String)
    /** Set by the app: shows one alert (title, line, the two logos, the match). */
    @Volatile var onAlert: ((String, String, List<String>, Match) -> Unit)? = null

    private fun notice(list: List<Match>) {
        val a = alerts
        for (m in list) {
            val reds = m.events.count { it.kind == "red" }
            val now = Triple(m.state, (m.hs ?: 0) to (m.aws ?: 0), reds)
            val was = seen.put(m.id, now) ?: continue
            if (a == null) continue
            if (!(a.all || a.teams.any { m.has(it) })) continue
            val score = "${m.home.name} ${m.score()} ${m.away.name}"
            // (Other sports: their start and end only, a point or a run each time would never stop.)
            val soccer = league(m.league)?.sport.let { it == null || it == "soccer" }
            val logos = listOf(m.home.logo, m.away.logo)
            val say: (String, String) -> Unit = { t, l -> onAlert?.invoke(t, l, logos, m) }
            // (The alert shows the game as the widget does: badges, names and score; the line only adds the rest.)
            if (a.startEnd && was.first == "pre" && m.live) say("Kick-off", "")
            if (soccer && a.goals && (now.second.first > was.second.first || now.second.second > was.second.second)) {
                val home = now.second.first > was.second.first
                val g = m.events.lastOrNull { it.kind == "goal" && it.home == home }
                say(I18n.say("Goal! {n}", if (home) m.home.name else m.away.name), g?.let { "${it.who} ${it.minute}".trim() } ?: "")
            }
            if (soccer && a.reds && reds > was.third) m.events.lastOrNull { it.kind == "red" }?.let { r -> say("Red card · " + (if (r.home) m.home.name else m.away.name), listOf(r.who, r.minute).filter { it.isNotBlank() }.joinToString(" · ")) }
            if (a.startEnd && was.first != "half" && m.state == "half") say("Half-time", "")
            if (a.startEnd && (was.first == "in" || was.first == "half") && m.state == "post") say("Full-time", "")
        }
    }

    /** QA: the first match shown scores a goal for its home side (the alert as it would come). */
    fun fakeGoal() {
        val m = shown.value.firstOrNull() ?: return Glog.w("Matches: no match shown to score in")
        val g = Match(m.id, m.league, m.home, m.away, (m.hs ?: 0) + 1, m.aws ?: 0, "in", "67'", m.start, m.events + Ev("goal", true, "Test Player", "67'"), m.source)
        if (league(m.league)?.sport.let { it != null && it != "soccer" }) return Glog.w("Matches: the first match shown isn't football")
        seen[m.id] = Triple("in", (m.hs ?: 0) to (m.aws ?: 0), m.events.count { it.kind == "red" })
        val a = alerts; alerts = AlertWant(emptyList(), true, true, false, false, false, a?.player.orEmpty())
        notice(listOf(g)); alerts = a
    }

    // ---- The watcher ----
    @Volatile private var running = false
    /** What to read, asked again at every turn (null: nothing wants matches, the watcher stops). */
    @Volatile var want: (() -> Want?)? = null
    /** A change of options: read again now. */
    @Volatile private var poke = 0
    /** Options changed: read again now, nothing kept. */
    fun again() { poke++; kept.clear() }
    /** Any widget saved: only look again (the readings kept still count). */
    fun wake() { poke++ }

    /** Runs while a Matches widget is on a board: every 30 s while a game is on or near, else every 5 minutes. */
    fun watch(st: Settings) {
        if (running) return
        running = true
        Bg.io("glass-matches") {
            try {
                while (true) {
                    val w = want?.invoke() ?: break
                    val p = poke
                    val hot = runCatching { refresh(st, w) }.onFailure { Glog.w("Matches", it) }.getOrDefault(false)
                    val wait = if (hot) 30_000L else 5 * 60_000L
                    var waited = 0L
                    while (waited < wait && poke == p) { kotlinx.coroutines.delay(1000); waited += 1000 }
                }
            } finally { running = false }
        }
    }
}
