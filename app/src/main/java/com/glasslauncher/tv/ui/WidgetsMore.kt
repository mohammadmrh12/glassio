package com.glasslauncher.tv.ui

import kotlinx.coroutines.async
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.offset
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.focusGroup
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.background
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.glasslauncher.tv.GlassApp
import com.glasslauncher.tv.Notice
import com.glasslauncher.tv.data.Daily
import com.glasslauncher.tv.data.I18n
import com.glasslauncher.tv.data.Matches
import com.glasslauncher.tv.data.Prayer
import com.glasslauncher.tv.data.Settings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

// The prayer times, the matches and the words of the day (#72).

/** The prayer widget's day: the six times of today and tomorrow's Fajr, for the weather's city. */
internal class PrayerDay(val times: List<Double?>, val tomorrowFajr: Double?) {
    /** The next prayer (its index in [Prayer.NAMES], 6 = tomorrow's Fajr) and the minutes to it, from [nowMin]. */
    fun next(nowMin: Double): Pair<Int, Double>? {
        for (i in Prayer.PRAYERS.sorted()) times[i]?.let { if (it > nowMin) return i to it - nowMin }
        return tomorrowFajr?.let { 6 to it + 24 * 60 - nowMin }
    }
}

internal fun prayerDay(lat: Double, lng: Double, w: Widget): PrayerDay {
    val m = w.o("method", "auto"); val h = w.o("asr", "std") == "hanafi"
    val today = java.time.LocalDate.now()
    return PrayerDay(Prayer.today(lat, lng, m, h, today), Prayer.today(lat, lng, m, h, today.plusDays(1))[0])
}

/** The menu's line (st.menuPrayer): the next prayer, its time and the time left to it, by the first prayer widget's options (its method
 *  and Asr), else the automatic ones; null while the city's place isn't known. */
internal fun nextPrayerLine(st: Settings, lat: Double, lng: Double): String? {
    val w = Widgets.list(st).firstOrNull { it.kind == "prayer" } ?: Widget("menu", "prayer", "m", emptyMap())
    val day = prayerDay(lat, lng, w)
    val nx = day.next(nowMinutes()) ?: return null
    val h24 = when (w.o("h24", "")) { "1" -> true; "0" -> false; else -> st.clock24h }
    val name = I18n.tr(Prayer.NAMES[if (nx.first == 6) 0 else nx.first])
    val at = Prayer.clock(if (nx.first == 6) day.tomorrowFajr else day.times[nx.first], h24)
    return "$name $at · ${left(nx.second)}"
}

private fun nowMinutes(): Double { val c = java.util.Calendar.getInstance(); return c.get(java.util.Calendar.HOUR_OF_DAY) * 60.0 + c.get(java.util.Calendar.MINUTE) + c.get(java.util.Calendar.SECOND) / 60.0 }

// (The whole "in 1 h 20 min" goes through the translation as one sentence, numbers taken out: "in" alone was a word no
// language had, and the hours and minutes stayed English, a Reddit report.)
private fun left(min: Double): String {
    val m = kotlin.math.ceil(min).toInt()
    val t = if (m >= 60) I18n.tr("in {n} h {n} min") else I18n.tr("in {n} min")
    val v = if (m >= 60) listOf(m / 60, m % 60) else listOf(m)
    return v.fold(t) { acc, n -> acc.replaceFirst("{n}", n.toString()) }
}

@Composable
internal fun PrayerBody(app: GlassApp, w: Widget, s: Float, ink: Color, soft: Color, accent: Color, now: Long) {
    val st = app.settings
    // (Asked again a minute later while it can't be found: no network at the start.)
    val place by produceState<Pair<Double, Double>?>(null, st.weatherPlace) {
        while (value == null) { value = withContext(Dispatchers.IO) { runCatching { app.weather.coords() }.getOrNull() }; if (value == null) kotlinx.coroutines.delay(60_000) }
    }
    val sh = if (ink == Color.White) InkShadow else null
    // (The place as the weather card names it: "Dhī Qār", not what was typed.)
    val wx by app.weather.now.collectAsState()
    val city = wx?.city?.takeIf { it.isNotBlank() } ?: st.weatherPlace
    val p = place
    val h24 = when (w.o("h24", "")) { "1" -> true; "0" -> false; else -> st.clock24h }
    val day = p?.let { (la, lo) -> remember3(la, lo, w.opts, java.time.LocalDate.now()) { prayerDay(la, lo, w) } }
    // (Composed again with [now], every 15 s.)
    val nm = now.let { nowMinutes() }
    val nx = day?.next(nm)
    val name: (Int) -> String = { i -> I18n.tr(Prayer.NAMES[if (i == 6) 0 else i]) }
    val time: (Int) -> String = { i -> Prayer.clock(if (i == 6) day?.tomorrowFajr else day?.times?.get(i), h24) }
    if (day == null) Fit { Column { Head(I18n.tr("Prayer times"), accent, s); Text(if (st.weatherPlace.isBlank()) "Choose a city for the weather" else "Finding the city…", color = soft, fontSize = (10 * s).sp) } }
    else when (w.size) {
        "t" -> Fit { Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Plain(nx?.let { name(it.first) } ?: "", color = accent, fontSize = (10 * s).sp, fontWeight = FontWeight.Bold)
            Plain(nx?.let { time(it.first) } ?: "—", color = ink, fontSize = (20 * s).sp, fontWeight = FontWeight.Light, style = TextStyle(shadow = sh))
        } }
        "s" -> Fit { Column {
            Head(I18n.tr("Next prayer"), accent, s)
            Plain(nx?.let { name(it.first) } ?: "", color = ink, fontSize = (17 * s).sp, fontWeight = FontWeight.SemiBold)
            Plain(nx?.let { time(it.first) } ?: "—", color = ink, fontSize = (30 * s).sp, fontWeight = FontWeight.Light, style = TextStyle(shadow = sh))
            Plain(nx?.let { left(it.second) } ?: "", color = soft, fontSize = (10 * s).sp, fontWeight = FontWeight.SemiBold)
        } }
        else -> {
            val list = @Composable { big: Float ->
                Column(verticalArrangement = Arrangement.spacedBy((3 * s * big).dp)) {
                    for (i in 0..5) {
                        val isNext = nx?.first == i
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Plain(name(i), color = if (isNext) accent else if (i == 1) soft else ink, fontSize = (11 * s * big).sp, fontWeight = if (isNext) FontWeight.Bold else FontWeight.Medium, modifier = Modifier.weight(1f))
                            Plain(time(i), color = if (isNext) accent else if (i == 1) soft else ink, fontSize = (11 * s * big).sp, fontWeight = if (isNext) FontWeight.Bold else FontWeight.Medium)
                        }
                    }
                }
            }
            // (Each half shrinks by itself when the card is shorter than it (a smaller row, larger writing, #115): the six
            // times never cut, and the next prayer keeps its size when only the list is too tall.)
            if (w.size == "m") Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.weight(1f)) { FitDown { Column {
                    Head(city.ifBlank { I18n.tr("Prayer times") }, accent, s)
                    Spacer(Modifier.height((4 * s).dp))
                    Plain(nx?.let { name(it.first) } ?: "", color = ink, fontSize = (15 * s).sp, fontWeight = FontWeight.SemiBold)
                    Plain(nx?.let { time(it.first) } ?: "—", color = ink, fontSize = (28 * s).sp, fontWeight = FontWeight.Light, style = TextStyle(shadow = sh))
                    Plain(nx?.let { left(it.second) } ?: "", color = soft, fontSize = (10 * s).sp, fontWeight = FontWeight.SemiBold)
                } } }
                Spacer(Modifier.width((12 * s).dp))
                Box(Modifier.weight(1f)) { FitDown { list(1f) } }
            } else FitDown { Column(Modifier.fillMaxSize()) {
                Head(city.ifBlank { I18n.tr("Prayer times") }, accent, s)
                Spacer(Modifier.height((6 * s).dp))
                Row(verticalAlignment = Alignment.Bottom) {
                    Plain(nx?.let { name(it.first) } ?: "", color = ink, fontSize = (18 * s).sp, fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.width((8 * s).dp))
                    Plain(nx?.let { time(it.first) } ?: "—", color = ink, fontSize = (18 * s).sp, fontWeight = FontWeight.Light)
                }
                Plain(nx?.let { left(it.second) } ?: "", color = soft, fontSize = (11 * s).sp, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height((12 * s).dp))
                list(1.35f)
            } }
        }
    }
}

/** remember with three keys and the date (a new day works the times out again). */
@Composable
private fun <T> remember3(a: Any?, b: Any?, c: Any?, d: Any?, calc: () -> T): T = androidx.compose.runtime.remember(a, b, c, d) { calc() }

// ---- Matches ----

@Composable
internal fun MatchesBody(app: GlassApp, w: Widget, s: Float, ink: Color, soft: Color, accent: Color) {
    // (Shown: read now when the last reading is over half a minute old.)
    androidx.compose.runtime.LaunchedEffect(Unit) { if (System.currentTimeMillis() - Matches.readAt > 30_000) Matches.wake() }
    @Suppress("UNUSED_VARIABLE") val r = Matches.rev.intValue
    val all = Matches.shown.value
    val show = when (w.size) { "s", "t" -> 1; "m" -> 2; "l" -> 4; else -> 6 }
    val list = all.take(show)
    val sh = if (ink == Color.White) InkShadow else null
    val h24 = app.settings.clock24h
    Column(Modifier.fillMaxSize()) {
        if (w.size != "s" && w.size != "t") Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.weight(1f)) { Head(I18n.tr("Matches"), accent, s) }
            if (all.any { it.live }) Plain("● " + I18n.tr("LIVE"), color = Color(0xFFFF453A), fontSize = (8.5f * s).sp, fontWeight = FontWeight.Bold)
        }
        if (list.isEmpty()) {
            Spacer(Modifier.height((6 * s).dp))
            Text(Matches.problem.value.ifBlank { "No matches today or in the next days" }, color = soft, fontSize = (10 * s).sp)
        } else {
            // (Each game a tile: the badges large on top with the score or the time between them, the names under the
            // badges (his ask). Side by side: one, two, a two by two or three by two grid by the widget's size.)
            val cols = when (w.size) { "s", "t" -> 1; "xl" -> 3; else -> 2 }
            Column(Modifier.weight(1f).padding(top = (4 * s).dp), verticalArrangement = Arrangement.spacedBy((6 * s).dp)) {
                for (row in list.chunked(cols)) Row(Modifier.fillMaxWidth().weight(1f), horizontalArrangement = Arrangement.spacedBy((8 * s).dp)) {
                    row.forEachIndexed { i, m ->
                        if (i > 0) Box(Modifier.width(1.dp).fillMaxHeight(0.7f).align(Alignment.CenterVertically).background(soft.copy(alpha = 0.25f)))
                        MatchTile(m, s, ink, soft, h24, Modifier.weight(1f).fillMaxHeight())
                    }
                    repeat(cols - row.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
        if ((w.size == "l" || w.size == "xl") && Matches.source.value.isNotBlank())
            Plain(I18n.tr("From") + " " + Matches.source.value, color = soft.copy(alpha = 0.6f), fontSize = (7.5f * s).sp, maxLines = 1)
    }
}

private fun startTime(m: Matches.Match, h24: Boolean): String {
    val c = java.util.Calendar.getInstance().apply { timeInMillis = m.start }
    return if (h24) "%02d:%02d".format(c.get(java.util.Calendar.HOUR_OF_DAY), c.get(java.util.Calendar.MINUTE)) else java.text.SimpleDateFormat("h:mm a", I18n.dateLocale).format(c.time)
}
private fun startDay(m: Matches.Match): String {
    val d = java.time.Instant.ofEpochMilli(m.start).atZone(java.time.ZoneId.systemDefault()).toLocalDate()
    return when (java.time.temporal.ChronoUnit.DAYS.between(java.time.LocalDate.now(), d)) { 0L -> I18n.tr("Today"); 1L -> I18n.tr("Tomorrow")
        else -> java.text.SimpleDateFormat("EEE d", I18n.dateLocale).format(java.util.Date(m.start)) }
}

private fun stateText(m: Matches.Match, h24: Boolean): String = when (m.state) {
    "in" -> m.clock.ifBlank { I18n.tr("LIVE") }
    "half" -> I18n.tr("HT")
    "post" -> I18n.tr("FT")
    "off" -> I18n.tr("Postponed")
    else -> {
        val c = java.util.Calendar.getInstance().apply { timeInMillis = m.start }
        val t = if (h24) "%02d:%02d".format(c.get(java.util.Calendar.HOUR_OF_DAY), c.get(java.util.Calendar.MINUTE))
            else java.text.SimpleDateFormat("h:mm a", I18n.dateLocale).format(c.time)
        val days = java.time.temporal.ChronoUnit.DAYS.between(java.time.LocalDate.now(), java.time.Instant.ofEpochMilli(m.start).atZone(java.time.ZoneId.systemDefault()).toLocalDate())
        when (days) { 0L -> t; 1L -> I18n.tr("Tomorrow") + " " + t; else -> java.text.SimpleDateFormat("EEE", I18n.dateLocale).format(c.time) + " " + t }
    }
}

@Composable
private fun Badge(url: String, size: Float) {
    if (url.isNotBlank()) coil3.compose.AsyncImage(model = url, contentDescription = null, modifier = Modifier.size(size.dp))
    else Box(Modifier.size(size.dp))
}

/**
 * One game: the two badges large on top with the score (or the start time) between them, each team's name under its
 * badge, the minute / HT / FT (or the day) under the score. The badges as big as the tile allows.
 */
@Composable
internal fun MatchTile(m: Matches.Match, s: Float, ink: Color, soft: Color, h24: Boolean, modifier: Modifier, big: Float = 1f) {
    androidx.compose.foundation.layout.BoxWithConstraints(modifier) {
        // (Two games side by side leave each tile narrow: the time between the badges then crowded them and cut the
        // names to "Al…" (his photo). There the badges and names stand on top and the time under them.)
        if (maxWidth.value < maxHeight.value * 2.3f) {
            val badge = minOf(maxHeight.value * 0.36f, maxWidth.value * 0.3f, 60f * s).coerceAtLeast(14f)
            val name = (badge * 0.24f).coerceIn(7f * s, 10.5f * s)
            val pre = m.state == "pre" || m.state == "off"
            Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
                    for (t in listOf(m.home, m.away)) Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                        Badge(t.logo, badge)
                        Spacer(Modifier.height((3 * s).dp))
                        Plain(t.short.ifBlank { t.name }, color = ink, fontSize = name.sp, fontWeight = FontWeight.SemiBold, maxLines = 1,
                            overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
                    }
                }
                Spacer(Modifier.height((4 * s).dp))
                Plain(if (pre) startTime(m, h24) else m.score(), color = ink, fontSize = ((if (pre || m.hsText != null) 0.36f else 0.46f) * badge * big).coerceAtLeast(9f * s).sp,
                    fontWeight = FontWeight.Bold, maxLines = 1, textAlign = TextAlign.Center)
                Plain(if (m.state == "pre") startDay(m) else stateText(m, h24), color = if (m.live) Color(0xFFFF453A) else soft, fontSize = (name * 0.9f).sp,
                    fontWeight = FontWeight.Medium, maxLines = 1, textAlign = TextAlign.Center)
            }
        } else {
        // (As big as the tile lets them be, his ask: the names go under them.)
        val badge = minOf(maxHeight.value * 0.6f, maxWidth.value * 0.34f, 72f * s).coerceAtLeast(14f)
        // (Small enough for "Coventry" or "Nottingham" under its badge in the widget's wide size.)
        val name = (badge * 0.19f).coerceIn(6.5f * s, 10f * s)
        Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
            @Composable fun side(t: Matches.Team, mod: Modifier) = Column(mod, horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                Badge(t.logo, badge)
                Spacer(Modifier.height((3 * s).dp))
                Plain(t.short.ifBlank { t.name }, color = ink, fontSize = name.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
            }
            side(m.home, Modifier.weight(1f))
            Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(horizontal = (2 * s).dp)) {
                val pre = m.state == "pre" || m.state == "off"
                Plain(if (pre) startTime(m, h24) else m.score(), color = ink, fontSize = ((if (pre || m.hsText != null) 0.32f else 0.42f) * badge * big).coerceAtLeast(9f * s).sp, fontWeight = FontWeight.Bold, maxLines = 1)
                Plain(if (m.state == "pre") startDay(m) else stateText(m, h24), color = if (m.live) Color(0xFFFF453A) else soft, fontSize = (name * 0.9f * big.coerceAtMost(1.3f)).sp, fontWeight = FontWeight.Bold, maxLines = 1)
            }
            side(m.away, Modifier.weight(1f))
        }
        }
    }
}

// ---- The words of the day ----

@Composable
internal fun DailyBody(app: GlassApp, w: Widget, s: Float, ink: Color, soft: Color, accent: Color) {
    val lang = I18n.lang
    val kind = w.o("show", "verse")
    // (Asked again a minute later when it didn't come, and again after midnight for the new day.)
    // (OK shows the next one: a quote, a verse, a hadith; back to the day's own the next day.)
    val skip = if (w.o("skipDay", "") == java.time.LocalDate.now().toString()) w.o("skip", "0").toIntOrNull() ?: 0 else 0
    val words by produceState<Daily.Words?>(null, kind, lang, skip) {
        while (true) {
            val got = withContext(Dispatchers.IO) { Daily.load(app.http, kind, lang, skip) }
            if (got != null) value = got
            val toMidnight = java.time.Duration.between(java.time.LocalDateTime.now(), java.time.LocalDate.now().plusDays(1).atStartOfDay()).toMillis() + 5_000
            kotlinx.coroutines.delay(if (got == null) 60_000 else toMidnight)
        }
    }
    val wd = words
    val sh = if (ink == Color.White) InkShadow else null
    val big = when (w.o("big", "m")) { "s" -> 0.85f; "l" -> 1.2f; else -> 1f } * (when (w.size) { "xl" -> 1.45f; "l" -> 1.3f; else -> 1f })
    Column(Modifier.fillMaxSize()) {
        Head(I18n.tr(when (Daily.today(kind)) { "verse" -> "Verse of the day"; "hadith" -> "Hadith of the day"; else -> "Quote of the day" }), accent, s)
        Spacer(Modifier.height((6 * s).dp))
        if (wd == null) Text("Loading…", color = soft, fontSize = (10 * s).sp)
        else {
            val withTr = wd.translation.isNotBlank() && w.on("tr", true)
            // (Its size by its length: a short verse large, a long hadith smaller, so it fits the card.)
            val n = wd.text.length + if (withTr) wd.translation.length else 0
            val k = (when { n < 120 -> 1.25f; n < 220 -> 1.05f; n < 360 -> 0.9f; n < 520 -> 0.78f; else -> 0.68f }) * big
            Column(Modifier.weight(1f)) {
                Plain(wd.text, color = ink, fontSize = (14 * s * k).sp, lineHeight = (20 * s * k).sp, overflow = TextOverflow.Ellipsis,
                    maxLines = if (withTr) 5 else 9, style = TextStyle(shadow = sh, textDirection = TextDirection.Content), modifier = Modifier.fillMaxWidth())
                if (withTr) {
                    Spacer(Modifier.height((5 * s).dp))
                    Plain(wd.translation, color = soft, fontSize = (10.5f * s * k).sp, lineHeight = (14.5f * s * k).sp, overflow = TextOverflow.Ellipsis, maxLines = 5,
                        style = TextStyle(textDirection = TextDirection.Content), modifier = Modifier.fillMaxWidth())
                }
            }
            Plain(wd.from, color = accent, fontSize = (8.5f * s).sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
        }
    }
}

// ---- Options, OK, and the watcher ----

/** The new kinds' rows in a widget's options. */
internal fun moreOptions(app: GlassApp, w0: Widget, cur: () -> Widget, set: (String, String) -> Unit, show: (DialogState?) -> Unit): List<PickRow> {
    val st = app.settings
    fun <T> next(l: List<T>, v: T) = l[(l.indexOf(v).coerceAtLeast(0) + 1).mod(l.size)]
    fun cycle(k: String, keys: List<String>, def: String) = set(k, next(keys, cur().o(k, def)))
    fun flip(k: String, def: Boolean) = set(k, if (cur().on(k, def)) "0" else "1")
    fun yes(k: String, def: Boolean) = { if (cur().on(k, def)) "On" else "Off" }
    fun list(k: String) = cur().o(k, "").split('|').filter { it.isNotBlank() }
    return when (w0.kind) {
        "prayer" -> listOf(
            PickRow("Method", "How Fajr and Isha are worked out", { cur().o("method", "auto").let { m -> if (m == "auto") "Automatic · " + Prayer.method("auto").name else Prayer.method(m).name } }) {
                show(PickDialog("Method", "", (listOf("auto" to "Automatic · " + Prayer.method("auto").name) + Prayer.METHODS.map { it.key to it.name }).map { (k, n) ->
                    PickRow(n, "", { if (cur().o("method", "auto") == k) "✓" else "" }) { set("method", k); WidgetWatch.again() } }, st.menuStyle))
            },
            PickRow("Asr", "", { if (cur().o("asr", "std") == "hanafi") "Hanafi" else "Standard" }) { cycle("asr", listOf("std", "hanafi"), "std"); WidgetWatch.again() },
            PickRow("Alert", "A note in the corner, over any app", { when (cur().o("alert", "off")) { "off" -> "Off"; "at" -> "At the time"; else -> cur().o("alert", "off") + " min before" } }) {
                cycle("alert", listOf("off", "at", "5", "10", "15"), "off") },
            PickRow("Alert sound", "", yes("sound", false)) { flip("sound", false) },
            PickRow("Hours", "", { when (cur().o("h24", "")) { "1" -> "24 hours"; "0" -> "12 hours"; else -> "As Glassio" } }) { cycle("h24", listOf("", "1", "0"), "") },
            PickRow("City", "The weather's city (Look, menu & widgets → Weather)", { st.weatherPlace.ifBlank { "—" } }) {},
        )
        "matches" -> listOf(
            PickRow("Leagues", "", { "${list("leagues").ifEmpty { Matches.defaults() }.size} ›" }) {
                show(PickDialog("Leagues", "OK adds or takes away", Matches.LEAGUES.map { l ->
                    PickRow(l.name, if (l.espn == null) "Needs an API-Football key" else "", { if (l.key in list("leagues").ifEmpty { Matches.defaults() }) "✓" else "" }) {
                        val now = list("leagues").ifEmpty { Matches.defaults() }
                        set("leagues", (if (l.key in now) now - l.key else now + l.key).joinToString("|")); Matches.again()
                    } }, st.menuStyle))
            },
            PickRow("Favourite teams", "Only their games, and their alerts", { list("teams").size.let { if (it == 0) "All" else "$it ›" } }) {
                // (Every team of the chosen leagues, not only the favourites' games already shown.)
                val teams = (Matches.teams.value + list("teams")).distinct().sorted()
                if (teams.isEmpty()) toast(app, "No teams yet: the leagues' matches are still coming")
                else show(PickDialog("Favourite teams", "From the matches of your leagues · OK adds or takes away", teams.map { t ->
                    PickRow(t, "", { if (t in list("teams")) "✓" else "" }) {
                        val now = list("teams"); set("teams", (if (t in now) now - t else now + t).joinToString("|")); Matches.again()
                    } }, st.menuStyle))
            },
            PickRow("Days ahead", "", { cur().o("days", "3") }) { cycle("days", listOf("1", "3", "7"), "3"); Matches.again() },
            PickRow("Alerts for", "A note in the corner, over any app", { when (cur().o("alerts", "off")) { "off" -> "Off"; "all" -> "Every match shown"; else -> "Favourite teams" } }) {
                cycle("alerts", listOf("off", "teams", "all"), "off") },
            PickRow("Goals", "", yes("goals", true)) { flip("goals", true) },
            PickRow("Kick-off, half-time, full-time", "", yes("startend", true)) { flip("startend", true) },
            PickRow("Red cards", "", yes("reds", true)) { flip("reds", true) },
            PickRow("Alert sound", "", yes("sound", false)) { flip("sound", false) },
            PickRow("Open matches in", "OK on the widget or on an alert opens this app (on its own page: few apps take a match from outside)", {
                cur().o("player", "").let { p -> if (p.isBlank()) "None" else app.apps.ordered().firstOrNull { it.pkg == p }?.label ?: p } }) {
                val all = app.apps.ordered().filter { it.pkg.contains('.') && !com.glasslauncher.tv.data.Inputs.isInput(it.pkg) }
                show(PickDialog("Open matches in", "", listOf(PickRow("None", "", { if (cur().o("player", "").isBlank()) "✓" else "" }) { set("player", ""); show(null) }) +
                    all.map { e -> PickRow(e.label, "", { if (cur().o("player", "") == e.pkg) "✓" else "" }) { set("player", e.pkg); show(null) } }, st.menuStyle))
            },
            PickRow("Source", "Where the matches come from first (the others when it doesn't answer)", { when (cur().o("order", "espn")) { "fd" -> "football-data.org"; "af" -> "API-Football"; else -> "ESPN" } }) {
                cycle("order", listOf("espn", "fd", "af"), "espn"); Matches.again() },
            PickRow("football-data.org key", "Optional · free: 12 competitions, scores a little late", { if (st.footballDataKey.isBlank()) "—" else "Set" }) {
                show(TextEntry("football-data.org key", st.footballDataKey, "Your key", "https://www.football-data.org/client/register") { st.footballDataKey = it; Matches.again() })
            },
            PickRow("API-Football key", "Optional · free: 100 requests a day · also the Iraqi, Egyptian, Emirati, Qatari and Moroccan leagues", { if (st.apiFootballKey.isBlank()) "—" else "Set" }) {
                show(TextEntry("API-Football key", st.apiFootballKey, "Your key", "https://dashboard.api-football.com/register") { st.apiFootballKey = it; Matches.again() })
            },
        )
        "stocks" -> listOf(
            PickRow("Symbols", "The market's symbols, with commas: AAPL, MSFT, ^GSPC, 2222.SR (the first is the graph's)", { cur().o("symbols", "AAPL, MSFT, NVDA, TSLA").take(24) }) {
                show(TextEntry("Stocks · symbols", cur().o("symbols", "AAPL, MSFT, NVDA, TSLA"), "AAPL, MSFT, NVDA, TSLA") { t ->
                    val l = com.glasslauncher.tv.data.Stocks.symbols(t); if (l.isEmpty()) toast(app, "Write symbols such as AAPL, MSFT") else set("symbols", l.joinToString(", ")) })
            },
        )
        "news" -> listOf(
            PickRow("Topic", "Google News, in Glassio's language and the TV's country", { com.glasslauncher.tv.data.News.TOPICS.firstOrNull { it.first == cur().o("topic", "top") }?.second ?: "" }) {
                cycle("topic", com.glasslauncher.tv.data.News.TOPICS.map { it.first }, "top"); set("skip", "0") },
            PickRow("Your own feed", "Any news site's RSS address instead (empty: Google News)", { if (cur().o("feed", "").isBlank()) "—" else "Set" }) {
                show(TextEntry("News · your own feed", cur().o("feed", ""), "https://… (RSS)") { t ->
                    val u = t.trim(); if (u.isNotBlank() && !u.startsWith("http")) toast(app, "Write the feed's address, https://…") else { set("feed", u); set("skip", "0") } })
            },
            PickRow("Sources", "Each headline's site under it", yes("src", true)) { flip("src", true) },
        )
        "photos" -> listOf(
            PickRow("Pictures from", "", { if (cur().o("from", "mine") == "favs") "Favourite photos" else "My pictures" }) { cycle("from", listOf("mine", "favs"), "mine"); set("skip", "0") },
            PickRow("Next one every", "", { when (val e = cur().o("every", "30")) { "0" -> "Only on OK"; "300" -> "5 min"; else -> "$e s" } }) { cycle("every", listOf("10", "30", "60", "300", "0"), "30") },
            PickRow("Order", "", { if (cur().on("shuffle", true)) "Shuffled" else "By name" }) { flip("shuffle", true) },
            PickRow("Send pictures from the phone", "Manage from phone → Background & screensaver → Saved on the TV (they go into My pictures)", { "" }) {},
        )
        "daily" -> listOf(
            PickRow("Shows", "", { Daily.KINDS.firstOrNull { it.first == cur().o("show", "verse") }?.second ?: "" }) { cycle("show", Daily.KINDS.map { it.first }, "verse") },
            PickRow("Translation", "Under the Arabic, in Glassio's language", yes("tr", true)) { flip("tr", true) },
            PickRow("Letters", "", { when (cur().o("big", "m")) { "s" -> "Small"; "l" -> "Large"; else -> "Medium" } }) { cycle("big", listOf("s", "m", "l"), "m") },
        )
        else -> emptyList()
    }
}

/** The live alerts, on and off from the side menu (his ask): off by default; on = the last choice, else the usual one. */
internal object LiveAlerts {
    fun matchesOn(st: Settings) = Widgets.list(st).firstOrNull { it.kind == "matches" }?.let { it.o("alerts", "off") != "off" }
    fun prayerOn(st: Settings) = Widgets.list(st).firstOrNull { it.kind == "prayer" }?.let { it.o("alert", "off") != "off" }
    fun flipMatches(st: Settings) = Widgets.list(st).filter { it.kind == "matches" }.forEach { w ->
        val on = w.o("alerts", "off") != "off"
        Widgets.update(st, if (on) w.with("alertsWas", w.o("alerts", "off")).with("alerts", "off")
            else w.with("alerts", w.o("alertsWas", "").takeIf { it.isNotBlank() && it != "off" } ?: if (w.o("teams", "").isBlank()) "all" else "teams"))
    }
    fun flipPrayer(st: Settings) = Widgets.list(st).filter { it.kind == "prayer" }.forEach { w ->
        val on = w.o("alert", "off") != "off"
        Widgets.update(st, if (on) w.with("alertWas", w.o("alert", "off")).with("alert", "off")
            else w.with("alert", w.o("alertWas", "").takeIf { it.isNotBlank() && it != "off" } ?: "at"))
    }

    // ---- The same choices from Settings and the menu (his ask: always there; with no such widget, choosing adds one) ----
    private fun first(st: Settings, kind: String): Widget? = Widgets.list(st).firstOrNull { it.kind == kind }
    private fun ensure(app: GlassApp, kind: String): Widget? = first(app.settings, kind) ?: Widgets.add(app.settings, kind).also {
        toast(app, if (it != null) I18n.tr(Widgets.kind(kind).name) + " · " + I18n.tr("added") else "The board is full: remove one or make one smaller") }
    fun get(st: Settings, kind: String, k: String, def: String) = first(st, kind)?.o(k, def) ?: def
    // (Every widget of the kind, not the first alone: with a second Matches widget (the board's and the row's) Off
    // left the other one's alerts on, #146.)
    fun set(app: GlassApp, kind: String, k: String, v: String) {
        ensure(app, kind)
        Widgets.list(app.settings).filter { it.kind == kind }.forEach { w -> Widgets.update(app.settings, w.with(k, v)) }
        WidgetWatch.again()
    }
    val MATCH_MODES = listOf("off" to "Off", "teams" to "Favourite teams", "all" to "Every match shown")
    val PRAYER_MODES = listOf("off" to "Off", "at" to "At the time", "5" to "5 min before", "10" to "10 min before", "15" to "15 min before")
    fun matchMode(st: Settings) = get(st, "matches", "alerts", "off")
    fun prayerMode(st: Settings) = get(st, "prayer", "alert", "off")
    fun nextMatchMode(app: GlassApp) { val l = MATCH_MODES.map { it.first }; set(app, "matches", "alerts", l[(l.indexOf(matchMode(app.settings)) + 1).mod(l.size)]) }
    fun nextPrayerMode(app: GlassApp) { val l = PRAYER_MODES.map { it.first }; set(app, "prayer", "alert", l[(l.indexOf(prayerMode(app.settings)) + 1).mod(l.size)]) }
    fun matchModeName(st: Settings) = MATCH_MODES.firstOrNull { it.first == matchMode(st) }?.second ?: "Off"
    fun prayerModeName(st: Settings) = PRAYER_MODES.firstOrNull { it.first == prayerMode(st) }?.second ?: "Off"
    /** How long an alert stays on screen (his ask), per kind: seconds. */
    val SECS = listOf(5, 10, 15, 20, 30, 60)
    fun secsName(st: Settings, kind: String) = "${secs(st, kind)} s"
    fun nextSecs(app: GlassApp, kind: String) { val now = secs(app.settings, kind); set(app, kind, "secs", (SECS.firstOrNull { it > now } ?: SECS.first()).toString()) }

    // ---- The camera pinned on the home screen: which one (his ask; it was always the first) ----
    fun pinnedCam(st: Settings) = Widgets.list(st).firstOrNull { it.kind == "camera" && Widgets.pinned(it) }
    fun pinnedCamName(st: Settings) = pinnedCam(st)?.let { camOf(st, it)?.name } ?: "—"
    /** The next of the cameras (Settings → Smart home → Cameras) for the pinned camera. */
    fun nextPinnedCam(app: GlassApp) {
        val st = app.settings
        val w = pinnedCam(st) ?: return
        val all = st.cameras.mapNotNull { Cam.parse(it) }
        if (all.isEmpty()) { toast(app, "Add a camera first: Settings → Smart home → Cameras"); return }
        val now = all.indexOfFirst { it.url == camOf(st, w)?.url }
        Widgets.update(st, w.with("cam", all[(now + 1).mod(all.size)].url))
    }

    /** A sample of each alert, as it would come (his ask): a goal (a game shown now, else a made-up one) and a prayer. */
    fun testMatch(app: GlassApp) {
        val m = Matches.shown.value.firstOrNull { it.league.let { l -> Matches.league(l)?.sport == "soccer" } }
            ?: Matches.Match("test", "esp.1", Matches.Team("Real Madrid", "RMA", "https://a.espncdn.com/i/teamlogos/soccer/500/86.png"),
                Matches.Team("Barcelona", "BAR", "https://a.espncdn.com/i/teamlogos/soccer/500/83.png"), 1, 0, "in", "67'", System.currentTimeMillis(), emptyList(), "test")
        val g = Matches.Match(m.id, m.league, m.home, m.away, (m.hs ?: 0) + 1, m.aws ?: 0, "in", "67'", m.start, m.events, m.source)
        Notice.show(app, Notice.Card(Matches.league(g.league)?.name ?: I18n.tr("Matches"), "Goal! " + g.home.name, "A test alert · 67'", listOf(g.home.logo, g.away.logo), secs(app.settings, "matches"), null, g),
            get(app.settings, "matches", "sound", "0") == "1")
    }
    fun testPrayer(app: GlassApp) {
        val st = app.settings
        Notice.show(app, Notice.Card(I18n.tr("Prayer times"), I18n.tr("Time for") + " " + I18n.tr("Maghrib"), "A test alert · " + st.weatherPlace, emptyList(), secs(st, "prayer"), null),
            get(st, "prayer", "sound", "0") == "1")
    }
}

/** OK on a Matches widget: the chosen app (the live game's, else the next one's); true when it was one of these kinds. */
internal fun moreOk(app: GlassApp, w: Widget, close: () -> Unit): Boolean {
    if (w.kind == "news" || w.kind == "photos") { Widgets.update(app.settings, w.with("skip", "${(w.o("skip", "0").toIntOrNull() ?: 0) + 1}")); return true }
    if (w.kind == "daily") {
        val today = java.time.LocalDate.now().toString()
        val skip = if (w.o("skipDay", "") == today) w.o("skip", "0").toIntOrNull() ?: 0 else 0
        Widgets.update(app.settings, w.with("skip", "${skip + 1}").with("skipDay", today))
        return true
    }
    if (w.kind != "matches") return w.kind == "prayer" || w.kind == "stocks"
    val p = w.o("player", "")
    if (p.isBlank()) { toast(app, "Hold OK → Open matches in: choose the app for matches"); return true }
    close()
    if (!com.glasslauncher.tv.data.NuvioLaunch.openApp(app, p)) toast(app, "That app isn't installed any more")
    return true
}

/**
 * Keeps the matches coming and the alerts going while a Matches or a Prayer times widget is on the board (also with the
 * board closed: the alerts are the point). Started with Glassio, it looks again whenever the widgets change.
 */
internal object WidgetWatch {
    @Volatile private var started = false
    private val main = android.os.Handler(android.os.Looper.getMainLooper())
    /** Prayer alerts already given ("date|index"). */
    private val told = java.util.Collections.synchronizedSet(HashSet<String>())
    @Volatile private var poke = 0
    fun again() { poke++; Matches.wake() }

    fun start(app: GlassApp) {
        if (started) return
        started = true
        val st = app.settings
        Matches.onAlert = { title, line, pics, m ->
            val w = Widgets.list(st).firstOrNull { it.kind == "matches" }
            val p = w?.o("player", "").orEmpty()
            val head = Matches.league(m.league)?.name ?: I18n.tr("Matches")
            fun post(l: String) = Notice.show(app, Notice.Card(head, title, l, pics, secs(st, "matches"),
                if (p.isNotBlank()) ({ com.glasslauncher.tv.data.NuvioLaunch.openApp(app, p); Unit }) else null, m), w?.on("sound", false) == true)
            // At full time, Gemini's one line on the game (GitHub build, a key; 6 s at most, else the alert as it was).
            // (Only the final whistle's own alert: a goal told in the same reading as the whistle keeps its own line.)
            if (m.state == "post" && title == "Full-time" && st.matchesAi && com.glasslauncher.tv.data.AiMore.on(st) && !com.glasslauncher.tv.data.Store.PLAY)
                com.glasslauncher.tv.data.Bg.io("glass-match-line") {
                    // (Asked on its own thread and waited for six seconds, not more: a wait inside the asking itself
                    // only ended with the request, up to a minute and a half later.)
                    val asking = com.glasslauncher.tv.data.Bg.scope.async(kotlinx.coroutines.Dispatchers.IO) {
                        runCatching { com.glasslauncher.tv.data.AiMore.matchLine(st, m, head) }.getOrNull() }
                    val got = kotlinx.coroutines.withTimeoutOrNull(6_000) { asking.await() }
                    main.post { post(got ?: line) }
                }
            else post(line)
        }
        // (The row's own widgets, once, here at the start: never while the home screen is drawn.)
        Widgets.initRow(st)
        com.glasslauncher.tv.data.Bg.io("glass-widget-watch") {
            var place: Pair<Double, Double>? = null; var placeOf = ""
            while (true) {
                val ws = if (st.widgetsOn) Widgets.list(st) else emptyList()
                // Matches: the first Matches widget's choices.
                val mw = ws.firstOrNull { it.kind == "matches" }
                if (mw != null) {
                    Matches.want = {
                        Widgets.list(st).firstOrNull { it.kind == "matches" && st.widgetsOn }?.let { w ->
                            Matches.Want(w.o("leagues", "").split('|').filter { it.isNotBlank() }.ifEmpty { Matches.defaults() },
                                w.o("teams", "").split('|').filter { it.isNotBlank() }, w.o("days", "3").toIntOrNull() ?: 3, w.o("order", "espn"))
                        }
                    }
                    Matches.alerts = mw.o("alerts", "off").takeIf { it != "off" }?.let { a ->
                        Matches.AlertWant(mw.o("teams", "").split('|').filter { it.isNotBlank() }, a == "all", mw.on("goals", true), mw.on("startend", true), mw.on("reds", true), mw.on("sound", false), mw.o("player", ""))
                    }
                    Matches.watch(st)
                }
                // Prayer: an alert at the time (or minutes before) of each of the five prayers.
                val pw = ws.firstOrNull { it.kind == "prayer" && it.o("alert", "off") != "off" }
                if (pw != null) {
                    if (placeOf != st.weatherPlace) { place = runCatching { app.weather.coords() }.getOrNull(); placeOf = st.weatherPlace.takeIf { place != null }.orEmpty() }
                    place?.let { (la, lo) ->
                        val d = prayerDay(la, lo, pw)
                        val before = pw.o("alert", "off").toIntOrNull() ?: 0
                        val nm = nowMinutes(); val date = java.time.LocalDate.now().toString()
                        for (i in Prayer.PRAYERS) {
                            val t = d.times[i] ?: continue
                            // (Minutes before a prayer just after midnight fall on the day before: counted round the clock.)
                            val since = ((nm - (t - before)) % 1440 + 1440) % 1440
                            if (since < 1.0 && told.add("$date|$i")) {
                                val h24 = when (pw.o("h24", "")) { "1" -> true; "0" -> false; else -> st.clock24h }
                                val title = if (before == 0) I18n.tr("Time for") + " " + I18n.tr(Prayer.NAMES[i]) else I18n.tr(Prayer.NAMES[i]) + " " + I18n.tr("in") + " $before min"
                                main.post { Notice.show(app, Notice.Card(I18n.tr("Prayer times"), title, Prayer.clock(t, h24) + " · " + st.weatherPlace, emptyList(), secs(st, "prayer"), null), pw.on("sound", false)) }
                            }
                        }
                    }
                }
                // (Every 5 s: a prayer alert is at most that late, his ask. Sooner after a change of options.)
                val p = poke; var waited = 0
                while (waited < 5 && poke == p) { kotlinx.coroutines.delay(1000); waited++ }
            }
        }
    }
}

// ---- Stocks (#73) ----

@Composable
internal fun StocksBody(app: GlassApp, w: Widget, s: Float, ink: Color, soft: Color, accent: Color) {
    val syms = com.glasslauncher.tv.data.Stocks.symbols(w.o("symbols", "AAPL, MSFT, NVDA, TSLA"))
    val still = LocalWidgetHome.current
    // (Read again every minute while it is on the board; once on the home screen's small copy.)
    val quotes by produceState<List<com.glasslauncher.tv.data.Stocks.Quote>>(emptyList(), syms, still) {
        while (true) {
            value = withContext(Dispatchers.IO) { syms.mapNotNull { com.glasslauncher.tv.data.Stocks.quote(it) } }
            if (still) break
            kotlinx.coroutines.delay(60_000)
        }
    }
    val up = Color(0xFF30D158); val down = Color(0xFFFF453A)
    fun price(q: com.glasslauncher.tv.data.Stocks.Quote) = if (q.price >= 1000) "%,.0f".format(q.price) else "%,.2f".format(q.price)
    fun pct(q: com.glasslauncher.tv.data.Stocks.Quote) = (if (q.up) "+" else "") + "%.2f".format(q.pct) + "%"
    val first = quotes.firstOrNull()
    Column(Modifier.fillMaxSize()) {
        if (w.size != "t") Head(I18n.tr("Stocks"), accent, s)
        if (quotes.isEmpty()) { Spacer(Modifier.height((6 * s).dp)); Text(if (syms.isEmpty()) "Hold OK → Symbols" else "Loading…", color = soft, fontSize = (10 * s).sp) }
        else when (w.size) {
            "t", "s" -> Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.Center) {
                val q = first!!
                Plain(q.symbol, color = ink, fontSize = (13 * s).sp, fontWeight = FontWeight.Bold, maxLines = 1)
                Plain(price(q), color = ink, fontSize = ((if (w.size == "t") 13 else 22) * s).sp, fontWeight = FontWeight.Light, maxLines = 1)
                Plain(pct(q), color = if (q.up) up else down, fontSize = (10 * s).sp, fontWeight = FontWeight.Bold)
                if (w.size == "s") Spark(q, Modifier.fillMaxWidth().height((26 * s).dp).padding(top = (4 * s).dp), if (q.up) up else down)
            }
            else -> {
                val big = w.size == "l" || w.size == "xl"
                // The big ones: the first symbol's day as a graph above the list (his mockup).
                if (big) {
                    val q = first!!
                    Row(Modifier.fillMaxWidth().padding(top = (4 * s).dp), verticalAlignment = Alignment.Bottom) {
                        WidgetName(q.name, ink, (12 * s).sp, Modifier.weight(1f))
                        Plain(price(q) + " " + q.currency, color = ink, fontSize = (12 * s).sp, fontWeight = FontWeight.SemiBold)
                        Spacer(Modifier.width((6 * s).dp))
                        Plain(pct(q), color = if (q.up) up else down, fontSize = (11 * s).sp, fontWeight = FontWeight.Bold)
                    }
                    Spark(q, Modifier.fillMaxWidth().weight(1f).padding(vertical = (6 * s).dp), if (q.up) up else down, fill = true)
                }
                Column(if (big) Modifier else Modifier.weight(1f), verticalArrangement = Arrangement.SpaceEvenly) {
                    for (q in quotes.drop(if (big) 1 else 0).take(if (w.size == "m") 3 else 4)) Row(Modifier.fillMaxWidth().padding(vertical = (2 * s).dp), verticalAlignment = Alignment.CenterVertically) {
                        Plain(q.symbol, color = ink, fontSize = (11 * s).sp, fontWeight = FontWeight.Bold, maxLines = 1, modifier = Modifier.width((62 * s).dp))
                        Spark(q, Modifier.weight(1f).height((16 * s).dp).padding(horizontal = (6 * s).dp), if (q.up) up else down)
                        Plain(price(q), color = ink, fontSize = (11 * s).sp, fontWeight = FontWeight.Medium, maxLines = 1)
                        Spacer(Modifier.width((6 * s).dp))
                        // (The change on a small chip in green or red, as on Apple's.)
                        Box(Modifier.width((58 * s).dp).background(if (q.up) up else down, androidx.compose.foundation.shape.RoundedCornerShape((5 * s).dp)).padding(vertical = (2 * s).dp), contentAlignment = Alignment.Center) {
                            Plain(pct(q), color = Color.White, fontSize = (9.5f * s).sp, fontWeight = FontWeight.Bold, maxLines = 1)
                        }
                    }
                }
            }
        }
    }
}

/** The day's line of a quote, the previous close as a faint dashed line; [fill] shades under it. */
@Composable
private fun Spark(q: com.glasslauncher.tv.data.Stocks.Quote, modifier: Modifier, c: Color, fill: Boolean = false) {
    androidx.compose.foundation.Canvas(modifier) {
        val p = q.points; if (p.size < 2) return@Canvas
        val lo = minOf(p.min(), q.prev); val hi = maxOf(p.max(), q.prev); val span = (hi - lo).takeIf { it > 0 } ?: 1.0
        fun y(v: Double) = (size.height * (1 - (v - lo) / span)).toFloat()
        val path = androidx.compose.ui.graphics.Path()
        p.forEachIndexed { i, v -> val x = size.width * i / (p.size - 1); if (i == 0) path.moveTo(x, y(v)) else path.lineTo(x, y(v)) }
        if (fill) {
            val area = androidx.compose.ui.graphics.Path().apply { addPath(path); lineTo(size.width, size.height); lineTo(0f, size.height); close() }
            drawPath(area, androidx.compose.ui.graphics.Brush.verticalGradient(listOf(c.copy(alpha = 0.35f), c.copy(alpha = 0f))))
        }
        drawLine(Color.White.copy(alpha = 0.25f), androidx.compose.ui.geometry.Offset(0f, y(q.prev)), androidx.compose.ui.geometry.Offset(size.width, y(q.prev)), 1.dp.toPx(),
            pathEffect = androidx.compose.ui.graphics.PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 4.dp.toPx())))
        drawPath(path, c, style = androidx.compose.ui.graphics.drawscope.Stroke(if (fill) 2.dp.toPx() else 1.4.dp.toPx(), cap = androidx.compose.ui.graphics.StrokeCap.Round))
    }
}

// ---- The Widgets icon's row above the dock (#73) ----

/**
 * The widgets in one row above the dock while the Widgets icon is selected (like an app's rows; his "hover"): each at
 * its small or wide size, two cells high, on the dock's glass (the theme). ◀ ▶ along it (never out of it at its ends),
 * ▼ the icon again, ▲ the menu. OK: a shortcut, a Hue room, the song, the background, a match does its job here; the
 * rest (games, notes…) open the board on that widget. Hold OK: pick it up, ◀ ▶ move it, OK puts it down. The ＋ at
 * the end: the widget store.
 */
@OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class, androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
internal fun WidgetsRowStage(app: GlassApp, s: Float, bottom: Float, sideMargin: Float, onDown: () -> Unit, onUp: () -> Unit) {
    val st = app.settings
    val ctx = androidx.compose.ui.platform.LocalContext.current
    // (Its own widgets: added here they never go on the board, his ask.)
    val list = Widgets.rowList(st)
    // (Smooth like the Library's rows: one spring that follows the selection, never a new animation per step.)
    val rowState = androidx.compose.foundation.rememberScrollState()
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    val glide = androidx.compose.runtime.remember(rowState) { Glide(rowState, scope) }
    val marginPx = with(androidx.compose.ui.platform.LocalDensity.current) { (sideMargin + 8).dp.toPx() }
    // The board's clock for what moves (the game previews, the weather's sky): the row stood still without it.
    val clock = produceState(0f) { val t0 = System.nanoTime(); while (true) { value = (System.nanoTime() - t0) / 1e9f; kotlinx.coroutines.delay(66) } }
    // (The row's own size, apart from the board's: his ask.)
    val g = Widgets.grid(st, st.widgetsRowScale)
    val ks = s * st.widgetsRowScale
    val reqs = androidx.compose.runtime.remember { HashMap<String, androidx.compose.ui.focus.FocusRequester>() }
    fun req(id: String) = reqs.getOrPut(id) { androidx.compose.ui.focus.FocusRequester() }
    var dialog by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf<DialogState?>(null) }
    DialogHost(dialog) { dialog = null }
    // The widget picked up to move (held OK), and the OK whose release must not put it down at once.
    val moving = androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf<String?>(null) }
    // ▲ on a picked-up widget: its ✕ shows; OK then takes it out of the row (his ask), ▼ or Back cancels.
    val armed = androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(false) }
    // The widget to select once the row is drawn again (after adding or taking one out: the selection was lost).
    val focusNext = androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf<String?>(null) }
    androidx.compose.runtime.LaunchedEffect(focusNext.value, list.size) {
        val id = focusNext.value ?: return@LaunchedEffect
        repeat(10) { if (runCatching { (if (id == (entryIdOf(list) ?: "add")) WidgetsUi.rowEntry else req(id)).requestFocus() }.getOrDefault(false)) { focusNext.value = null; return@LaunchedEffect }; kotlinx.coroutines.delay(50) }
        focusNext.value = null
    }
    val okFlags = androidx.compose.runtime.remember { booleanArrayOf(false, false) }
    // (Two cells high whatever it is on the board: a big one shows as its wide size, a tiny one as its small size.)
    fun rowSize(w: Widget): String { val k = Widgets.kind(w.kind); return when (w.size) { "t", "s" -> if ("s" in k.sizes) "s" else w.size; else -> if ("m" in k.sizes) "m" else if ("s" in k.sizes) "s" else w.size } }
    val here = setOf("shortcut", "background", "matches", "daily", "news", "photos", "ai")
    // (A game starts as it opens: OK on it in the row opened the board only, his report.)
    fun open(w: Widget) { WidgetsUi.after.value = w.id; WidgetsUi.open(ctx, 0); if (w.kind in Widgets.GAMES) WidgetsUi.game.value = w.id }
    // ([eat]: the release of the held OK that picked it up; from the menu there is none, the menu's row took it.)
    fun pickUp(id: String, eat: Boolean = true) { moving.value = id; armed.value = false; okFlags[0] = eat; okFlags[1] = false; toast(ctx, "◀ ▶ move it · ▲ take it out · OK puts it down") }
    // (Added to the row only, not the board; the new one is selected when the store closes.)
    fun store() { val ha = haStoreRow(app, { dialog = it }) { a, name -> dialog = null; Widgets.add(st, "shortcut", mapOf("board" to "0", "row" to "1", "act" to a, "label" to name))?.let { focusNext.value = it.id } }
        dialog = PickDialog("Add to the row", "OK adds it", Widgets.KINDS.flatMap { k -> listOfNotNull(PickRow(k.name, k.what, { "＋" }) {
        // (A shortcut asks for its job first: added bare it was a dead tile, the review.)
        if (k.key == "ai") { dialog = AiMaking.studio(app, { dialog = it }) { t -> dialog = null
            Widgets.add(st, "ai", mapOf("board" to "0", "row" to "1", "ask" to t))?.let { focusNext.value = it.id; AiMaking.make(app, it.id, t) } }; return@PickRow }
        if (k.key == "shortcut") { dialog = shortcutPicker(app, { dialog = it }) { a, name -> dialog = null; Widgets.add(st, "shortcut", mapOf("board" to "0", "row" to "1", "act" to a, "label" to name))?.let { focusNext.value = it.id } }; return@PickRow }
        Widgets.add(st, k.key, mapOf("board" to "0", "row" to "1"))?.let { focusNext.value = it.id }; dialog = null
        toast(ctx, I18n.tr(k.name) + " · " + I18n.tr("added")) }, ha?.takeIf { k.key == "shortcut" }) }, st.menuStyle) }
    // (The entry: the first widget that takes the selection itself; Apps and Now playing have theirs inside.)
    // (With none that takes the selection itself, the ＋: Up from the icon went nowhere, the review.)
    val entryId = entryIdOf(list) ?: "add"
    // The dock's own glass, as the Continue Watching cards have it (his ask: over photos and your picture it was
    // thinner than the dock's); bending only off over a video, where fifteen bending panels cost the row its frames.
    val look = themeLook(st)
    // (Not on a weak TV either (Lite / Performance): measured on the TCL, the cards' bending glass held frames of 47 ms.)
    val bend = st.bgMode != "aerial" && st.bgMode != "video" && !st.lean
    // On a weak TV the row is built a card a frame (the TCL: one frame of 100 ms, composing and drawing every card at once;
    // the same way an app's rows are built), the cards not built yet keeping their room. Each card waits for its own
    // turn (a counter for the row made the whole row again in every frame: 74 heavy frames).
    val lean = st.lean
    // (Dark writing on a light glass: Black on white, or a light colour; it was white on white, the theme check.)
    val rowLook = TileSkin.forPanels()?.let { if (TileSkin.light(TileSkin.panel(it, false))) "clearDark" else "clear" } ?: if (look == "bow") "clearDark" else "clear"
    val radius = (10 * s).dp
    // (A room being adjusted never outlives the row.)
    DisposableEffect(Unit) { onDispose { HueLight.editing.value = null; HaCard.editing.value = null } }
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.BottomStart) {
      androidx.compose.runtime.CompositionLocalProvider(androidx.compose.foundation.gestures.LocalBringIntoViewSpec provides androidx.compose.runtime.remember(marginPx) { RowScroll(marginPx, glide) },
          LocalBoardClock provides clock) {
        Row(Modifier.padding(bottom = bottom.dp).fillMaxWidth().horizontalScroll(rowState)
            .padding(horizontal = sideMargin.dp)
            .onFocusChanged { WidgetsUi.rowFocused = it.hasFocus }
            // (◀ ▶ at the row's ends stay in it: only ▼ leaves, his ask.)
            .focusProperties { exit = { d -> if (d == androidx.compose.ui.focus.FocusDirection.Left || d == androidx.compose.ui.focus.FocusDirection.Right) androidx.compose.ui.focus.FocusRequester.Cancel else androidx.compose.ui.focus.FocusRequester.Default } }
            .focusGroup()
            .onPreviewKeyEvent { e ->
                val down = e.type == androidx.compose.ui.input.key.KeyEventType.KeyDown
                val K = androidx.compose.ui.input.key.Key
                val isOk = e.key == K.DirectionCenter || e.key == K.Enter || e.key == K.NumPadEnter
                val mv = moving.value
                when {
                    // A Hue room being adjusted takes the arrows and OK first.
                    HueLight.key(app, e) -> true
                    HaCard.key(app, e) -> true
                    mv != null && isOk -> {
                        if (down) { if (!okFlags[0]) okFlags[1] = true }
                        else if (okFlags[0]) okFlags[0] = false
                        else if (okFlags[1]) {
                            okFlags[1] = false
                            if (armed.value) {
                                // Out of the row: the one beside it takes the selection.
                                val l = Widgets.rowList(st); val i = l.indexOfFirst { it.id == mv }
                                focusNext.value = (l.getOrNull(i + 1) ?: l.getOrNull(i - 1))?.id ?: "add"
                                Widgets.leave(st, mv, "row"); toast(ctx, "Taken out of the row")
                            }
                            armed.value = false; moving.value = null
                        }
                        true }
                    mv != null && (e.key == K.Back) -> { if (!down) { if (armed.value) armed.value = false else moving.value = null }; true }
                    mv != null && e.key == K.DirectionUp -> { if (down) armed.value = true; true }
                    mv != null && e.key == K.DirectionDown -> { if (down) armed.value = false; true }
                    mv != null && (e.key == K.DirectionLeft || e.key == K.DirectionRight) -> {
                        // (Among the row's own widgets; the whole list holds the board's and the pinned ones too.)
                        if (down && !armed.value) { val r = Widgets.rowList(st); val i = r.indexOfFirst { it.id == mv }
                            val t = r.getOrNull(i + if (e.key == K.DirectionLeft) -1 else 1)
                            // (The row's own order: the board's stays as it is, the review.)
                            if (t != null) Widgets.moveInRow(st, mv, if (e.key == K.DirectionLeft) -1 else 1) }
                        true }
                    !down -> false
                    e.key == K.DirectionDown -> { onDown(); true }
                    e.key == K.DirectionUp -> { onUp(); true }
                    else -> false
                }
            }, horizontalArrangement = Arrangement.spacedBy((g.gap * s).dp), verticalAlignment = Alignment.Bottom) {
            // (Sized as on the board: the grid holds *Widget size* already; it was applied twice, the content too big.)
            val h = ((2 * g.cell + g.gap) * s).dp
            list.forEach { w0 ->
                androidx.compose.runtime.key(w0.id) {
                    val w = w0.copy(size = rowSize(w0)).with("look", rowLook)
                    val sz = Widgets.SIZES.first { it.key == w.size }
                    val size = Modifier.size(((sz.w * g.cell + (sz.w - 1) * g.gap) * s).dp, h)
                    val r = if (w0.id == entryId) WidgetsUi.rowEntry else req(w0.id)
                    // Hold OK: move it, its options, or take it out of the row (its options can only be reached here).
                    val held: () -> Unit = { dialog = PickDialog(Widgets.kind(w0.kind).name, "", listOf(
                        PickRow("Move", "◀ ▶ move it, OK puts it down", { "✥" }) { dialog = null; pickUp(w0.id, eat = false) },
                        PickRow("Options", "", { "›" }) { dialog = widgetOptions(app, w0, { dialog = it }, place = "row") },
                        PickRow("Take it out of the row", "", { "" }) {
                            dialog = null; val l = Widgets.rowList(st); val i = l.indexOfFirst { it.id == w0.id }
                            focusNext.value = (l.getOrNull(i + 1) ?: l.getOrNull(i - 1))?.id ?: "add"; Widgets.leave(st, w0.id, "row") },
                    ), st.menuStyle) }
                    val lifted = moving.value == w0.id
                    // (Moved along, it stays in sight: the row follows it, his video (it went off the screen).)
                    val bring = androidx.compose.runtime.remember { androidx.compose.foundation.relocation.BringIntoViewRequester() }
                    val at = list.indexOfFirst { it.id == w0.id }
                    androidx.compose.runtime.LaunchedEffect(lifted, at) { if (lifted) runCatching { bring.bringIntoView() } }
                    // (Not built yet on a weak TV: its room only; the entry card at once, so Up always has it.)
                    val ready by androidx.compose.runtime.produceState(!lean || at <= 0 || w0.id == entryId) {
                        if (value) return@produceState
                        repeat(at) { androidx.compose.runtime.withFrameNanos { } }
                        value = true
                    }
                    if (!ready) Box(size) else
                    Box(size.bringIntoViewRequester(bring).graphicsLayer { val k = if (lifted) 1.08f else 1f; scaleX = k; scaleY = k }) {
                        // (No bending on these: fifteen bending panels over a video cost the row its frames.)
                        SkinPanel(Modifier.matchParentSize(), radius = radius, style = look, darken = 0f, darkInk = look == "bow", refract = bend) {}
                        when (w0.kind) {
                            // (Hold OK inside them picks the whole card up, as on the others: it opened the board, his video.)
                            "apps" -> WidgetCell(st, ks, w, null, Modifier.matchParentSize(), onFocus = {}, onClick = {}, onLong = {}) {
                                AppsBody(app, w, ks, reqs, onOptions = held, onFocus = {}, close = {}) }
                            "music" -> WidgetCell(st, ks, w, null, Modifier.matchParentSize(), onFocus = {}, onClick = {}, onLong = {}) {
                                MusicBody(app, w, ks, reqs, onOptions = held, onFocus = {}) }
                            "camera" -> WidgetCell(st, ks, w, r, Modifier.matchParentSize(), onFocus = {}, onClick = { com.glasslauncher.tv.MultiHost.toggle(bottom = false, full = true) },
                                onLong = held) { CameraBody(app, w, ks, liveOnlySelected = true) }
                            else -> WidgetCell(st, ks, w, r, Modifier.matchParentSize(), onFocus = {},
                                onClick = { if (moving.value == null) { if (w0.kind in here || Widgets.opensApp(w0)) widgetOk(app, w0, { dialog = it }, {}) else open(w0) } },
                                onLong = held) { WidgetBody(app, w, ks) }
                        }
                        // Its ✕ above it while armed (▲ on a picked-up widget): OK takes it out.
                        if (lifted && armed.value) Box(Modifier.align(Alignment.TopCenter).offset(y = (-14 * ks).dp).size((28 * ks).dp)
                            .background(Color(0xFFFF453A), androidx.compose.foundation.shape.CircleShape), contentAlignment = Alignment.Center) {
                            Plain("✕", color = Color.White, fontSize = (14 * ks).sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
            // ＋: more widgets (the store).
            Box(Modifier.size(h, h)) {
                SkinPanel(Modifier.matchParentSize(), radius = radius, style = look, darken = 0f, darkInk = look == "bow", refract = bend) {}
                WidgetCell(st, ks, Widget("add", "shortcut", "s", mapOf("look" to rowLook)), if (entryId == "add") WidgetsUi.rowEntry else req("add"), Modifier.matchParentSize(), onFocus = {}, onClick = { store() }, onLong = { store() }) {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { Plain("＋", color = if (rowLook == "clearDark") Color(0xFF111114) else Color.White, fontSize = (34 * ks).sp, fontWeight = FontWeight.Light) }
                }
            }
        }
      }
    }
}


/**
 * The list *On the home screen* (the menu and Settings): every kind that can be pinned, ticked when one is. Pinning adds
 * a widget of its own for the home screen, never put on the board (his ask); unpinning takes it away. Two at most.
 */
internal fun pinRows(app: GlassApp): List<PickRow> {
    val st = app.settings
    fun pinnedOf(kind: String) = Widgets.list(st).firstOrNull { it.kind == kind && Widgets.pinned(it) }
    return Widgets.KINDS.filter { it.mini }.map { k -> PickRow(k.name, "", { if (pinnedOf(k.key) != null) "✓" else "" }) {
        val p = pinnedOf(k.key)
        when {
            p != null -> Widgets.leave(st, p.id, "home")
            Widgets.list(st).count { Widgets.pinned(it) } >= 2 -> toast(app, "Two at most on the home screen: unpin one first")
            else -> Widgets.add(st, k.key, mapOf("board" to "0", "home" to "1"))
        }
    } }
}

/** The row's entry: its first widget that takes the selection itself (Apps and Now playing have theirs inside). */
private fun entryIdOf(l: List<Widget>): String? = l.firstOrNull { it.kind != "apps" && it.kind != "music" }?.id


/** The News widget (EB, #73): headlines, a few at a time by its size; OK shows the next ones. */
@Composable
internal fun NewsBody(app: GlassApp, w: Widget, s: Float, ink: Color, soft: Color, accent: Color) {
    val st = app.settings
    val topic = w.o("topic", "top"); val feed = w.o("feed", "")
    @Suppress("UNUSED_VARIABLE") val langRev = I18n.rev.intValue
    val url = com.glasslauncher.tv.data.News.url(topic, feed, I18n.lang.ifBlank { "en" }, com.glasslauncher.tv.data.Region.of(st))
    val still = LocalWidgetHome.current
    val items by produceState<List<com.glasslauncher.tv.data.News.Item>?>(null, url, still) {
        while (true) {
            val got = withContext(Dispatchers.IO) { com.glasslauncher.tv.data.News.load(app.http, url) }
            if (got != null) value = got
            if (still) break
            kotlinx.coroutines.delay(if (got == null) 60_000 else 15 * 60_000L)
        }
    }
    val per = when (w.size) { "m" -> 2; "l" -> 5; else -> 6 }
    val skip = w.o("skip", "0").toIntOrNull() ?: 0
    Column(Modifier.fillMaxSize()) {
        Head(if (feed.isNotBlank()) I18n.tr("News") else I18n.tr(com.glasslauncher.tv.data.News.TOPICS.firstOrNull { it.first == topic }?.second ?: "News"), accent, s)
        Spacer(Modifier.height((5 * s).dp))
        val l = items
        if (l == null) Text("Loading…", color = soft, fontSize = (10 * s).sp)
        else if (l.isEmpty()) Text("No headlines", color = soft, fontSize = (10 * s).sp)
        else {
            val pages = ((l.size + per - 1) / per).coerceAtLeast(1)
            val page = l.drop((skip % pages) * per).take(per)
            page.forEachIndexed { i, it ->
                if (i > 0) Spacer(Modifier.height((7 * s).dp))
                Plain(it.title, color = ink, fontSize = ((if (w.size == "m") 11.5f else 11f) * s).sp, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                val ago = if (it.at > 0) android.text.format.DateUtils.getRelativeTimeSpanString(it.at, System.currentTimeMillis(), android.text.format.DateUtils.MINUTE_IN_MILLIS).toString() else ""
                val line = listOfNotNull(it.source.takeIf { s0 -> s0.isNotBlank() && w.on("src", true) }, ago.takeIf { a -> a.isNotBlank() }).joinToString(" · ")
                if (line.isNotBlank()) Plain(line, color = soft, fontSize = (8.5f * s).sp, maxLines = 1)
            }
        }
    }
}

/** The Photo frame (EB, #73): My pictures or the favourite photos, one after another, filling the card. */
@Composable
internal fun PhotoFrameBody(app: GlassApp, w: Widget, s: Float, ink: Color, soft: Color) {
    val from = w.o("from", "mine")
    val every = (w.o("every", "30").toIntOrNull() ?: 30)
    val shuffle = w.on("shuffle", true)
    val still = LocalWidgetHome.current || LocalWidgetStill.current
    val files by produceState<List<String>>(emptyList(), from, shuffle) {
      while (true) {
        value = withContext(Dispatchers.IO) {
            val l = if (from == "favs") com.glasslauncher.tv.data.Photos.favourites(app).map { it.url }
                else CustomBackground.files(app, false).map { "file://" + it.absolutePath }
            if (shuffle) l.shuffled(kotlin.random.Random(java.time.LocalDate.now().toEpochDay())) else l
        }
        if (still) break
        kotlinx.coroutines.delay(5 * 60_000L)
      }
    }
    val skip = w.o("skip", "0").toIntOrNull() ?: 0
    // (The next one every so often while it is seen; never on the home screen's still copy.)
    val tick by produceState(0, every, still) { if (every <= 0 || still) return@produceState; while (true) { kotlinx.coroutines.delay(every * 1000L); value++ } }
    val l = files
    if (l.isEmpty()) Column(Modifier.fillMaxSize().padding((13 * s).dp)) {
        Head(I18n.tr("Photo frame"), Color.White, s)
        Spacer(Modifier.height((4 * s).dp))
        Text(if (from == "favs") "No favourite photos yet: ♡ a photo in the menu's Background page" else "No pictures yet: send some from your phone (Manage from phone → Saved on the TV)", color = soft, fontSize = (9.5f * s).sp)
    }
    else androidx.compose.animation.Crossfade(l[(skip + tick).mod(l.size)], androidx.compose.ui.Modifier.fillMaxSize(), androidx.compose.animation.core.tween(600), label = "frame") { u ->
        coil3.compose.AsyncImage(model = u, contentDescription = null, contentScale = androidx.compose.ui.layout.ContentScale.Crop, modifier = Modifier.fillMaxSize())
    }
}

/** Seconds an alert of [kind] ("matches", "prayer") stays on screen: 10 for a game, 12 for a prayer unless set. */
internal fun secs(st: Settings, kind: String): Int = LiveAlerts.get(st, kind, "secs", if (kind == "prayer") "12" else "10").toIntOrNull()?.coerceIn(3, 120) ?: 10
