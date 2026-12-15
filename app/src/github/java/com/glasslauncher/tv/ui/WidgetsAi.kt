package com.glasslauncher.tv.ui

import kotlinx.coroutines.flow.first
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.background
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.glasslauncher.tv.GlassApp
import com.glasslauncher.tv.data.AiWidget
import com.glasslauncher.tv.data.Bg
import com.glasslauncher.tv.data.I18n
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/** *Your own widget* (GitHub build): being made, and what went wrong, per widget; OK reads it again. */
object AiMaking {
    val busy = mutableStateMapOf<String, Boolean>()
    val error = mutableStateMapOf<String, String>()
    val reread = mutableStateMapOf<String, Int>()

    /** Asks Gemini for [id]'s design from [words] and keeps it in the widget. */
    fun make(app: GlassApp, id: String, words: String) {
        if (busy[id] == true) return
        busy[id] = true; error.remove(id)
        Bg.io("glass-ai-widget") {
            val size = Widgets.list(app.settings).firstOrNull { it.id == id }?.size
            AiWidget.photoKeys(app.settings.pexelsKey, app.settings.pixabayKey, app.settings.unsplashKey)
            val r = AiWidget.make(app.settings.geminiKey, words, I18n.lang, size == "l", app.settings.tmdbToken)
            withContext(Dispatchers.Main) {
                busy.remove(id)
                val w = Widgets.list(app.settings).firstOrNull { it.id == id }
                r.onSuccess { spec -> if (w != null) Widgets.update(app.settings, w.with("ask", words.take(400)).with("spec", spec.json())) }
                    .onFailure { e -> error[id] = e.message ?: "Gemini didn't answer"; toast(app, error[id]!!) }
            }
        }
    }

    /** Ready examples: one press, no typing (his ask, from the mockup). */
    val EXAMPLES = listOf("Films in cinemas now", "Trending series this week", "Bitcoin in dollars, its change and the day's graph",
        "The dollar in Iraqi dinars and euros", "The top stories on Hacker News", "Tomorrow's weather in London")

    /**
     * The window for making one (the board's ✨ and the store): describe it (the TV keyboard's microphone works too),
     * an example, from the phone, the key.
     */
    fun studio(app: GlassApp, show: (DialogState?) -> Unit, onWords: (String) -> Unit): DialogState {
        val st = app.settings
        fun go(t: String) { show(null); if (st.geminiKey.isBlank()) ask(app, t, show, onWords) else onWords(t) }
        return PickDialog("Your own widget · AI beta", "Describe it in a few words: Gemini designs it, then the TV keeps it up to date itself",
            listOf(PickRow("Describe it…", "Type it, or speak with the keyboard's microphone", { "✦" }) { ask(app, "", show, onWords) }) +
            EXAMPLES.map { e -> PickRow(e, "", { "＋" }) { go(I18n.tr(e)) } } +
            listOf(PickRow("From your phone", "Scan the code: Look, menu & widgets → New widget", { "›" }) { fromPhone(app, show) },
                PickRow("Gemini key", "Your own key, kept on this TV only", { if (st.geminiKey.isBlank()) "Not set" else "Saved" }) {
                    show(TextEntry("Gemini key", st.geminiKey, "API key", getUrl = AiWidget.KEY_PAGE) { k -> st.geminiKey = k }) }), st.menuStyle)
    }

    /** The phone page's widgets section as a QR code (the page is let go after 15 minutes, unless it is always on). */
    private fun fromPhone(app: GlassApp, show: (DialogState?) -> Unit) {
        Bg.io("glass-ai-phone") {
            val base = com.glasslauncher.tv.net.PhoneHost.start(app)
            withContext(Dispatchers.Main) {
                if (base == null) toast(app, "The TV is not on a network")
                else show(QrCodeDialog("Your own widget", "$base#look", kotlinx.coroutines.flow.MutableStateFlow<String?>(""),
                    "Scan with your phone: Look, menu & widgets → New widget. It comes on the board in a few seconds."))
            }
            if (base != null) { delay(15 * 60_000L); com.glasslauncher.tv.net.PhoneHost.leave(app) }
        }
    }

    /** The words that describe it (and the key first, when there is none). */
    fun ask(app: GlassApp, initial: String, show: (DialogState?) -> Unit, onWords: (String) -> Unit) {
        val st = app.settings
        val words = TextEntry("Your own widget · describe it", initial, "e.g. Bitcoin in dollars and its change today") { t ->
            if (t.isNotBlank()) onWords(t.trim().take(400)) }
        if (st.geminiKey.isNotBlank()) show(words)
        else show(TextEntry("Gemini key", "", "Free at aistudio.google.com: sign in, Get API key, then copy it. Kept on this TV only", getUrl = AiWidget.KEY_PAGE) { k ->
            if (k.isBlank()) return@TextEntry
            st.geminiKey = k
            // (After this window closes: the next one opens on its own.)
            android.os.Handler(android.os.Looper.getMainLooper()).postDelayed({ show(words) }, 350)
        })
    }
}

internal fun aiOptions(app: GlassApp, w0: Widget, cur: () -> Widget, show: (DialogState?) -> Unit): List<PickRow> = listOf(
    PickRow("Describe it", "Gemini designs it again from these words", { cur().o("ask", "").take(22).ifBlank { "—" } }) {
        AiMaking.ask(app, cur().o("ask", ""), show) { t -> show(null); AiMaking.make(app, w0.id, t) }
    },
    PickRow("Make it again", "The same words, a new design", { if (AiMaking.busy[w0.id] == true) "…" else "↻" }) {
        cur().o("ask", "").takeIf { it.isNotBlank() }?.let { show(null); AiMaking.make(app, w0.id, it) }
    },
    PickRow("Gemini key", "Your own key, kept on this TV only", { if (app.settings.geminiKey.isBlank()) "Not set" else "Saved" }) {
        show(TextEntry("Gemini key", app.settings.geminiKey, "API key", getUrl = AiWidget.KEY_PAGE) { k -> app.settings.geminiKey = k })
    },
) + (if (AiWidget.parse(w0.o("spec", ""))?.list?.image.isNullOrBlank()) emptyList() else listOf(
    // One picture or poster at a time, changing by itself (his ask); photos do from the start, posters when turned on.
    PickRow("Turns by itself", "", { if (aiOne(cur())) "On" else "Off" }) { Widgets.update(app.settings, cur().with("one", if (aiOne(cur())) "0" else "1")) },
    PickRow("Every", "", { cur().o("turn", "8") + " s" }) { val l = listOf("5", "8", "12", "20", "60"); Widgets.update(app.settings, cur().with("turn", l[(l.indexOf(cur().o("turn", "8")) + 1).mod(l.size)])) },
))

/** One item at a time, turning by itself: any list with pictures (photos, films, series) unless turned off (his ask). */
internal fun aiOne(w: Widget): Boolean = w.kind == "ai" && w.o("one", "1") == "1" &&
    Regex(""""image"\s*:\s*"[^"]""").containsMatchIn(w.o("spec", ""))

/** The small "AI" mark beside the title, in Gemini's colours (from his mockup). */
@Composable
private fun AiMark(s: Float) {
    androidx.compose.foundation.layout.Box(Modifier.padding(start = (5 * s).dp).clip(androidx.compose.foundation.shape.RoundedCornerShape(50))
        .background(androidx.compose.ui.graphics.Brush.horizontalGradient(listOf(Color(0xFF8E7CFF), Color(0xFF4FA3FF), Color(0xFFFF7AB6))))
        .padding(horizontal = (5 * s).dp, vertical = (1 * s).dp)) {
        Plain("✦ AI", color = Color.White, fontSize = (7 * s).sp, fontWeight = FontWeight.Bold, maxLines = 1)
    }
}

/** A line graph of [pts], green when it ended up, red when down, filled softly under it. */
@Composable
private fun AiGraph(pts: List<Double>, modifier: Modifier) {
    val c = if (pts.size > 1 && pts.last() >= pts.first()) Color(0xFF30D158) else Color(0xFFFF453A)
    androidx.compose.foundation.Canvas(modifier) {
        if (pts.size < 2) return@Canvas
        val lo = pts.min(); val hi = pts.max(); val span = (hi - lo).takeIf { it > 0 } ?: 1.0
        fun pt(i: Int) = androidx.compose.ui.geometry.Offset(size.width * i / (pts.size - 1), (size.height * (1 - (pts[i] - lo) / span)).toFloat() * 0.9f + size.height * 0.05f)
        val line = androidx.compose.ui.graphics.Path().apply { moveTo(pt(0).x, pt(0).y); for (i in 1 until pts.size) lineTo(pt(i).x, pt(i).y) }
        val fill = androidx.compose.ui.graphics.Path().apply { addPath(line); lineTo(size.width, size.height); lineTo(0f, size.height); close() }
        drawPath(fill, androidx.compose.ui.graphics.Brush.verticalGradient(listOf(c.copy(alpha = 0.35f), c.copy(alpha = 0f))))
        drawPath(line, c, style = androidx.compose.ui.graphics.drawscope.Stroke(width = 2.2f * density / 2f + 1.5f, cap = androidx.compose.ui.graphics.StrokeCap.Round,
            join = androidx.compose.ui.graphics.StrokeJoin.Round))
        drawCircle(c, 3.2f * density / 2f + 2f, pt(pts.size - 1))
    }
}

/** A list as posters: Small the first with its name beside it, Wide one row, Large two rows (his ask: from TMDB). */
@Composable
private fun AiList(spec: AiWidget.Spec, l: AiWidget.Items, root: Any?, failed: Boolean, whyNot: String, w: Widget, s: Float, ink: Color, soft: Color, accent: Color) {
    val all = remember(root, l, spec.url) { AiWidget.items(root, l, spec.url) }
    // (Which one shows, when one at a time: the next every few seconds, standing still where widgets don't move.)
    val one = aiOne(w) && all.any { it.second != null }
    val still = LocalWidgetStill.current
    var at by remember { androidx.compose.runtime.mutableIntStateOf(0) }
    val turn = w.o("turn", "8").toIntOrNull()?.coerceIn(3, 600) ?: 8
    androidx.compose.runtime.LaunchedEffect(one, still, all.size, turn) {
        if (!one || still || all.size < 2) return@LaunchedEffect
        while (true) { kotlinx.coroutines.delay(turn * 1000L); at = (at + 1) % all.size }
    }
    // (One at a time: the picture alone on the whole card, no title, no icon, no words (his ask). Two branches, never an early return.)
    if (one) AiOne(spec, l, root, at, w.id, s) else Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
                androidx.compose.foundation.layout.Box(Modifier.weight(1f, fill = false)) { Head(spec.title.ifBlank { I18n.tr("Your own widget") }, accent, s) }
                if (w.size != "s") AiMark(s)
            }
            Plain(AiWidget.EMOJI[spec.icon] ?: "✦", fontSize = (13 * s).sp)
        }
        Spacer(Modifier.height((5 * s).dp))
        when {
            all.isEmpty() -> Text(if (failed) whyNot else "Loading…", color = soft, fontSize = (10 * s).sp)
            // Items with no pictures (headlines, games, earthquakes): lines of writing, each with its second value.
            all.none { it.second != null } -> Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy((3 * s).dp)) {
                val n = when (w.size) { "s" -> 2; "m" -> 3; else -> 7 }
                for ((name, _, sub) in all.take(n)) Row(Modifier.fillMaxWidth().weight(1f, fill = false), verticalAlignment = Alignment.CenterVertically) {
                    Plain(name, color = ink, fontSize = (10 * s).sp, fontWeight = FontWeight.Medium, maxLines = if (w.size == "s" || sub.isNotBlank() && w.size == "m") 1 else 2,
                        overflow = TextOverflow.Ellipsis, lineHeight = (12.5f * s).sp, modifier = Modifier.weight(1f))
                    if (sub.isNotBlank() && w.size != "s") { Spacer(Modifier.width((6 * s).dp)); Plain(sub, color = soft, fontSize = (8.5f * s).sp, maxLines = 1) }
                }
            }
            // One at a time, turning by itself (his ask: photos always, posters as an option). A poster in a Wide card
            // stands whole at the left with its name beside it; anywhere else the picture fills the card.
            one && w.size == "m" && !l.wide -> androidx.compose.animation.Crossfade(at, animationSpec = androidx.compose.animation.core.tween(600), label = "ai-one") { i ->
                val (name, pic, sub) = all[i.mod(all.size)]
                Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
                    Poster(pic, Modifier.fillMaxHeight().aspectRatio(0.667f, matchHeightConstraintsFirst = true), s)
                    Spacer(Modifier.width((9 * s).dp))
                    Column(Modifier.weight(1f)) {
                        Plain(name, color = ink, fontSize = (13 * s).sp, fontWeight = FontWeight.SemiBold, maxLines = 3, overflow = TextOverflow.Ellipsis, lineHeight = (15.5f * s).sp)
                        if (sub.isNotBlank()) Plain(sub, color = soft, fontSize = (9.5f * s).sp, maxLines = 1, modifier = Modifier.padding(top = (3 * s).dp))
                    }
                }
            }
            // Small (and one at a time in any size): the picture fills the card, its name on a shade at the bottom (a name
            // beside a poster broke inside its words there).
            w.size == "s" || one -> androidx.compose.animation.Crossfade(if (one) at else 0, animationSpec = androidx.compose.animation.core.tween(600), label = "ai-pic") { i ->
              androidx.compose.foundation.layout.Box(Modifier.fillMaxSize().clip(androidx.compose.foundation.shape.RoundedCornerShape((8 * s).dp))) {
                val (name, pic, sub) = all[i.mod(all.size)]
                Poster(pic, Modifier.fillMaxSize(), s)
                Column(Modifier.align(Alignment.BottomStart).fillMaxWidth()
                    .background(androidx.compose.ui.graphics.Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.75f))))
                    .padding(start = (6 * s).dp, end = (6 * s).dp, top = (14 * s).dp, bottom = (5 * s).dp)) {
                    Plain(name, color = Color.White, fontSize = (10 * s).sp, fontWeight = FontWeight.SemiBold, maxLines = if (l.wide) 1 else 2, overflow = TextOverflow.Ellipsis, style = TextStyle(shadow = InkShadow))
                    if (sub.isNotBlank()) Plain(sub, color = Color.White.copy(alpha = 0.8f), fontSize = (8 * s).sp, maxLines = 1)
                }
              }
            }
            else -> {
                val rows = if (w.size == "l") 2 else 1
                // (Landscape photos: fewer and wider, so they aren't cut down to posters.)
                val per = if (l.wide) (if (w.size == "l") 2 else 3) else if (w.size == "l") 4 else 5
                Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy((6 * s).dp)) {
                    for (r in 0 until rows) Row(Modifier.fillMaxWidth().weight(1f), horizontalArrangement = Arrangement.spacedBy((6 * s).dp)) {
                        for (i in 0 until per) {
                            val it = all.getOrNull(r * per + i)
                            Column(Modifier.weight(1f).fillMaxHeight()) {
                                if (it != null) {
                                    Poster(it.second, Modifier.fillMaxWidth().weight(1f), s)
                                    Plain(it.first, color = ink, fontSize = (8 * s).sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.padding(top = (2 * s).dp))
                                    if (it.third.isNotBlank() && w.size == "l") Plain(it.third, color = soft, fontSize = (7 * s).sp, maxLines = 1)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

/** What each one-at-a-time widget shows now: OK opens that title (films and series). */
private val aiShown = java.util.concurrent.ConcurrentHashMap<String, com.glasslauncher.tv.data.HeroItem>()

/** One item at a time on the whole card: a photo, or a film's or series' landscape picture; nothing written on it. */
@Composable
private fun AiOne(spec: AiWidget.Spec, l: AiWidget.Items, root: Any?, at: Int, id: String, s: Float) {
    val all = remember(root, l, spec.url) { AiWidget.entries(root, l, spec.url).filter { it.wide != null } }
    if (all.isNotEmpty()) {
        val e = all[at.mod(all.size)]
        androidx.compose.runtime.SideEffect { e.title?.let { aiShown[id] = it } ?: aiShown.remove(id) }
    }
    androidx.compose.animation.Crossfade(if (all.isEmpty()) -1 else at.mod(all.size), animationSpec = androidx.compose.animation.core.tween(700), label = "ai-one") { i ->
        androidx.compose.foundation.layout.Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.2f))) {
            all.getOrNull(i)?.wide?.let { u -> coil3.compose.AsyncImage(model = u, contentDescription = all[i].name, contentScale = androidx.compose.ui.layout.ContentScale.Crop, modifier = Modifier.fillMaxSize()) }
            // A film or a series: its name, year and rating, small at the bottom on a soft shade (photos stay bare, his ask).
            all.getOrNull(i)?.title?.let { t ->
                Row(Modifier.align(Alignment.BottomStart).fillMaxWidth()
                    .background(androidx.compose.ui.graphics.Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.72f))))
                    .padding(start = (9 * s).dp, end = (9 * s).dp, top = (16 * s).dp, bottom = (6 * s).dp), verticalAlignment = Alignment.CenterVertically) {
                    Plain(t.name, color = Color.White, fontSize = (10.5f * s).sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis,
                        style = TextStyle(shadow = InkShadow), modifier = Modifier.weight(1f, fill = false))
                    val more = listOf(t.year, t.rating.takeIf { it.isNotBlank() }?.let { "★ $it" }.orEmpty()).filter { it.isNotBlank() }.joinToString("  ·  ")
                    if (more.isNotBlank()) Plain("  " + more, color = Color.White.copy(alpha = 0.78f), fontSize = (8.5f * s).sp, fontWeight = FontWeight.Medium, maxLines = 1, style = TextStyle(shadow = InkShadow))
                }
            }
        }
    }
}

/** OK on a one-at-a-time widget of films or series: the title shown, in the app chosen for titles (as the carousel's Play). */
internal fun aiOpen(app: GlassApp, w: Widget, close: () -> Unit): Boolean {
    if (!aiOne(w)) return false
    val t = aiShown[w.id] ?: return false
    close()
    Bg.io("glass-ai-open") {
        val item = runCatching { com.glasslauncher.tv.data.Search.resolve(app.http, app.settings, t) }.getOrNull()
        android.os.Handler(android.os.Looper.getMainLooper()).post {
            if (item == null) toast(app, com.glasslauncher.tv.data.I18n.say("{n} can't be opened: it has no IMDb number", t.name))
            else com.glasslauncher.tv.data.NuvioLaunch.open(app, app.settings, app.http, item)
        }
    }
    return true
}

/** One picture of the list, cut to its place, a soft grey while it loads. */
@Composable
private fun Poster(url: String?, modifier: Modifier, s: Float) {
    androidx.compose.foundation.layout.Box(modifier.clip(androidx.compose.foundation.shape.RoundedCornerShape((6 * s).dp)).background(Color.White.copy(alpha = 0.08f))) {
        if (url != null) coil3.compose.AsyncImage(model = url, contentDescription = null, contentScale = androidx.compose.ui.layout.ContentScale.Crop, modifier = Modifier.fillMaxSize())
    }
}

/**
 * The card, in every size (his ask): Tiny the icon and the main value; Small the title, the value and its change;
 * Wide the lines beside; Large and Big the day's graph under the value and "Updated … ago".
 */
@Composable
internal fun AiBody(app: GlassApp, w: Widget, s: Float, ink: Color, soft: Color, accent: Color) {
    val spec = remember(w.o("spec", "")) { AiWidget.parse(w.o("spec", "")) }
    val still = LocalWidgetHome.current
    val again = AiMaking.reread[w.id] ?: 0
    // (Only while Glassio is on screen: behind another app a pinned card went on asking its source day and night.)
    val life = androidx.lifecycle.compose.LocalLifecycleOwner.current.lifecycle
    suspend fun shown() { life.currentStateFlow.first { it.isAtLeast(androidx.lifecycle.Lifecycle.State.STARTED) } }
    // (Its address read every few minutes as Gemini said, at least a minute apart; once on the home screen's copy.)
    val data by produceState<Pair<Result<Any>, Long>?>(null, spec?.url, again, still) {
        val u = spec?.url.orEmpty()
        if (u.isBlank()) return@produceState
        var fails = 0
        while (true) {
            shown()
            AiWidget.photoKeys(app.settings.pexelsKey, app.settings.pixabayKey, app.settings.unsplashKey)
            val r = withContext(Dispatchers.IO) { AiWidget.fetch(u, app.settings.tmdbToken) }
            // (The time the answer was really read: an older one stands in while the source refuses, and said "just now".)
            value = r to (AiWidget.readAt(u).takeIf { it > 0 } ?: System.currentTimeMillis())
            if (still && r.isSuccess) break
            fails = if (r.isFailure || System.currentTimeMillis() - AiWidget.readAt(u) > 120_000) fails + 1 else 0
            // (A source that didn't answer is tried again sooner: a free one refuses quick readings for a moment. One
            // that stays down is left longer each time, up to an hour: it was asked every 90 s for ever.)
            delay(if (fails > 0) (90_000L shl (fails - 1).coerceAtMost(6)).coerceAtMost(3_600_000L) else (spec?.every ?: 600).coerceAtLeast(60) * 1000L)
        }
    }
    val big = w.size == "l" || w.size == "xl"
    // (The graph only where there is room for it, read as often as the values.)
    val pts by produceState(emptyList<Double>(), spec?.graph, again, still, big || w.size == "m") {
        val g = spec?.graph.orEmpty()
        if (g.isBlank() || w.size == "s") return@produceState
        while (true) {
            shown()
            val got = withContext(Dispatchers.IO) { AiWidget.points(AiWidget.fetch(g, app.settings.tmdbToken).getOrNull(), spec?.graphPath.orEmpty()) }
            if (got.size >= 2) value = got
            if (still && got.size >= 2) break
            delay(if (got.size < 2) 90_000L else (spec?.every ?: 600).coerceAtLeast(120) * 1000L)
        }
    }
    // ("Updated … ago" moves on twice a minute.)
    val now by produceState(System.currentTimeMillis(), big) { while (big) { delay(30_000); value = System.currentTimeMillis() } }
    val root = data?.first?.getOrNull()
    val failed = data?.first?.isFailure == true && root == null
    // (Glassio's own reason, when it has one ("Add your TMDB key first"), rather than "its source didn't answer".)
    val whyNot = (data?.first?.exceptionOrNull() as? AiWidget.AiError)?.message ?: "Its source didn't answer"
    // (One of three, never an early return out of the card: the pattern behind the board's crash.)
    when {
        spec == null || spec.list == null && spec.rows.isEmpty() -> AiEmpty(w, s, soft, accent)
        // A list (films, series, people from TMDB): pictures with names.
        spec.list != null -> AiList(spec, spec.list, root, failed, whyNot, w, s, ink, soft, accent)
        else -> AiRows(spec, root, failed, whyNot, data?.second, now, pts, big, w, s, ink, soft, accent)
    }
}

/** Not made yet: being designed, what went wrong, or what to do. */
@Composable
private fun AiEmpty(w: Widget, s: Float, soft: Color, accent: Color) {
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.Center) {
        Row(verticalAlignment = Alignment.CenterVertically) { Head(I18n.tr("Your own widget"), accent, s); AiMark(s) }
        Spacer(Modifier.height((6 * s).dp))
        // (What it was asked to show: a card that failed says which one it is.)
        w.o("ask", "").takeIf { it.isNotBlank() }?.let { Plain("\u201C" + it + "\u201D", color = soft.copy(alpha = 0.9f), fontSize = (10 * s).sp, maxLines = 2, overflow = TextOverflow.Ellipsis); Spacer(Modifier.height((3 * s).dp)) }
        Text(when { AiMaking.busy[w.id] == true -> "Gemini is designing it…"; AiMaking.error[w.id] != null -> AiMaking.error[w.id]!!
            w.o("ask", "").isNotBlank() -> "OK: try again"; else -> "Hold OK → Describe it" },
            color = soft, fontSize = (11 * s).sp)
        if (AiMaking.busy[w.id] != true && AiMaking.error[w.id] != null && w.o("ask", "").isNotBlank()) {
            Spacer(Modifier.height((3 * s).dp)); Text("OK: try again", color = soft.copy(alpha = 0.75f), fontSize = (9 * s).sp) }
    }
}

/** Values: the main one with its change beside it, the day's graph from Wide up, the other lines, when it was read. */
@Composable
private fun AiRows(spec: AiWidget.Spec, root: Any?, failed: Boolean, whyNot: String, readAt: Long?, now: Long, pts: List<Double>, big: Boolean,
                   w: Widget, s: Float, ink: Color, soft: Color, accent: Color) {
    val sh = if (ink == Color.White) InkShadow else null
    val up = Color(0xFF30D158); val down = Color(0xFFFF453A)
    val main = spec.rows.firstOrNull { it.big } ?: spec.rows.first()
    // (A change that can go up or down sits beside the main value, as in his mockup.)
    val change = spec.rows.firstOrNull { it !== main && it.sign }
    val rest = spec.rows.filter { it !== main && it !== change }
    fun text(r: AiWidget.Row) = if (root == null && r.path.isNotBlank()) "…" else AiWidget.shown(r, AiWidget.at(root, r.path))
    fun colour(r: AiWidget.Row): Color {
        if (!r.sign) return ink
        val v = AiWidget.at(root, r.path)
        val d = (v as? Number)?.toDouble() ?: (v as? String)?.toDoubleOrNull() ?: return ink
        return if (d >= 0) up else down
    }
    val emoji = AiWidget.EMOJI[spec.icon] ?: "✦"
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
                androidx.compose.foundation.layout.Box(Modifier.weight(1f, fill = false)) { Head(spec.title.ifBlank { I18n.tr("Your own widget") }, accent, s) }
                if (w.size != "s") AiMark(s)
            }
            Plain(emoji, fontSize = ((if (big) 16 else 13) * s).sp)
        }
        if (failed) { Spacer(Modifier.height((4 * s).dp)); Text(whyNot, color = soft, fontSize = (10 * s).sp) }
        Spacer(Modifier.height(((if (big) 6 else 3) * s).dp))
        // The main value, its label above it from Wide up, its change beside it.
        if (w.size != "s" && main.label.isNotBlank()) Plain(main.label, color = soft, fontSize = (10 * s).sp, fontWeight = FontWeight.Medium, maxLines = 1)
        Row(verticalAlignment = Alignment.Bottom) {
            // (Shrinks to its room, on two lines when it is words: "Falcon 9 Block 5 | Starlink" was cut after a few letters.)
            val top = (when (w.size) { "s" -> 20; "m" -> 26; else -> 30 }) * s
            val wordy = text(main).let { t -> t.length > 12 && t.count { it.isLetter() } > t.length / 2 }
            androidx.compose.foundation.text.BasicText(written(text(main)), Modifier.weight(1f, fill = false),
                style = androidx.compose.material3.LocalTextStyle.current.merge(TextStyle(color = colour(main), fontWeight = FontWeight.Light, shadow = sh)),
                maxLines = if (wordy) 2 else 1, overflow = TextOverflow.Ellipsis,
                autoSize = androidx.compose.foundation.text.TextAutoSize.StepBased((top * (if (wordy) 0.42f else 0.5f)).sp, (if (wordy) top * 0.7f else top).sp, 0.5.sp))
            if (change != null && w.size != "s") { Spacer(Modifier.width((6 * s).dp))
                Plain(text(change), color = colour(change), fontSize = (12 * s).sp, fontWeight = FontWeight.Bold, maxLines = 1, modifier = Modifier.padding(bottom = (4 * s).dp)) }
        }
        if (change != null && w.size == "s") Plain(text(change), color = colour(change), fontSize = (11 * s).sp, fontWeight = FontWeight.Bold, maxLines = 1)
        // The graph: Wide beside nothing (under the value, short), Large and Big taller.
        if (pts.size >= 2) AiGraph(pts, Modifier.fillMaxWidth().weight(1f).padding(vertical = (4 * s).dp))
        else Spacer(Modifier.weight(1f))
        val lines = rest.take(when (w.size) { "s" -> 1; "m" -> if (pts.size >= 2) 1 else 2; "l" -> 3; else -> 5 })
        for (r in lines) Row(Modifier.fillMaxWidth().padding(top = (2 * s).dp), verticalAlignment = Alignment.CenterVertically) {
            if (w.size != "s" && r.label.isNotBlank()) { Plain(r.label, color = soft, fontSize = (10 * s).sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f)); Spacer(Modifier.width((6 * s).dp)) }
            Plain(text(r), color = colour(r), fontSize = (11 * s).sp, fontWeight = FontWeight.SemiBold, maxLines = if (w.size == "xl") 2 else 1, overflow = TextOverflow.Ellipsis,
                modifier = if (w.size == "s" || r.label.isBlank()) Modifier.weight(1f) else Modifier)
        }
        // When it was last read (Large and Big).
        if (big && readAt != null) {
            val mins = ((now - readAt) / 60_000).coerceAtLeast(0)
            Spacer(Modifier.height((3 * s).dp))
            Text(if (mins < 1) "Updated just now" else "Updated {n} min ago".replace("{n}", "$mins"), color = soft.copy(alpha = 0.8f), fontSize = (8 * s).sp)
        }
    }
}
