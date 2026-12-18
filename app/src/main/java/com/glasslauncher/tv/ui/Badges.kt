package com.glasslauncher.tv.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LocalTextStyle
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.glasslauncher.tv.GlassApp
import com.glasslauncher.tv.data.BadgePack
import com.glasslauncher.tv.data.BestSource
import com.glasslauncher.tv.data.Bg
import com.glasslauncher.tv.data.HeroItem
import com.glasslauncher.tv.data.NetState
import com.glasslauncher.tv.data.Search
import com.glasslauncher.tv.data.Settings
import com.glasslauncher.tv.data.SourceFacts
import com.glasslauncher.tv.data.TitleExtras
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.withContext

/** A badge's looks and corners (his ask 2026-12-15: several shapes to choose from, one with no plate at all), and what there can be a badge of. */
internal val BADGE_STYLES = linkedMapOf("outline" to "Outline", "light" to "White", "dark" to "Black", "glass" to "Glass", "smoke" to "Smoked glass", "clear" to "See-through", "colour" to "Colours", "text" to "Plain text")
internal val NO_PLATE = setOf("clear", "text")
/** A look's name: one of Glassio's own, or a pack's (a pack is its link, see [BadgePack]). */
internal fun badgeLookName(look: String) = if (BadgePack.isPack(look)) BadgePack.nameOf(look) else BADGE_STYLES[look] ?: "Outline"
internal val BADGE_LOOK = if (com.glasslauncher.tv.data.Store.PLAY) "See-through has no plate behind the words" else "Glassio's own (See-through has no plate behind the words), the packs people made for Nuvio, or any pack by its link"
internal fun hasCorners(look: String) = look !in NO_PLATE && !BadgePack.isPack(look)
/** What Play does (`Settings.playDoes`), in Settings and in the menu. */
internal val PLAY_DOES = linkedMapOf("page" to "Opens its page", "best" to "Starts the best source", "app" to "Starts the app's own pick", "choose" to "You choose the source")
internal val BADGE_PLACES = linkedMapOf("facts" to "Under the year and genre", "play" to "Right above Play", "services" to "Beside the platforms")
internal val BADGE_CORNERS = linkedMapOf("round" to "Rounded", "square" to "Square", "pill" to "Capsule")
internal val BADGE_KINDS: Map<String, String> = if (com.glasslauncher.tv.data.Store.PLAY) emptyMap() else linkedMapOf("res" to "Resolution", "hdr" to "HDR and Dolby Vision", "rel" to "Release (REMUX, BluRay, WEB)", "audio" to "Sound (Atmos, DTS:X)",
    "codec" to "Codec (HEVC, AV1)", "size" to "Size", "addon" to "Add-on")
/** Whose scores a poster can carry, in their order (IMDb's: the GitHub build only, see comfyImdb). */
internal val SCORES = listOf("imdb" to "IMDb", "rt" to "Rotten Tomatoes", "mc" to "Metacritic", "trakt" to "Trakt", "tmdb" to "TMDB").filter { it.first != "imdb" || !com.glasslauncher.tv.data.Store.PLAY }.toMap()

private val Night = Color(0xFF14141A)
/** Under the grey writing of a poster's line: tight, where InkShadow's halo is as wide as such small letters' strokes and washes their edges. */
private val LineShadow = androidx.compose.ui.graphics.Shadow(Color.Black.copy(alpha = 0.9f), Offset(0f, 1.5f), 3f)
private fun colourOf(kind: String, text: String): Pair<Color, Color> = when (kind) {
    "res" -> (if (text == "4K") Color(0xFFF2C14E) else Color(0xFF9CC3FF)) to Night
    "hdr" -> if (text == "Dolby Vision") Color(0xFF6C5CE7) to Color.White else Color(0xFFFF9F45) to Night
    "rel" -> if (text == "CAM") Color(0xFFE5484D) to Color.White else Color(0xFF4CC38A) to Night
    "audio" -> Color(0xFF3B82F6) to Color.White
    "addon" -> Color(0xFFC75BA8) to Color.White
    "imdb" -> Color(0xFFF5C518) to Night; "rt" -> Color(0xFFFA320A) to Color.White; "trakt" -> Color(0xFFED1C24) to Color.White; "tmdb" -> Color(0xFF01B4E4) to Night
    "mc" -> (text.toIntOrNull() ?: 0).let { if (it >= 61) Color(0xFF54A72A) else if (it >= 40) Color(0xFFC98A00) else Color(0xFFE5484D) } to Color.White
    else -> Color(0xFF3F4552) to Color.White
}

/** What a badge stands on: its plate and its line, by its look ("clear", "text": nothing). Gives the writing's colour. */
private fun Modifier.plate(kind: String, text: String, style: String, shape: RoundedCornerShape, u: Float): Pair<Modifier, Color> {
    val (fill, ink) = when (style) {
        "light" -> Color.White.copy(alpha = 0.94f) to Night
        "dark" -> Color.Black.copy(alpha = 0.66f) to Color.White
        "glass" -> Color.White.copy(alpha = 0.2f) to Color.White
        // (His ask for the posters: Glass with a deeper line, less see-through and leaning to grey.)
        "smoke" -> Color(0xFF50525A).copy(alpha = 0.78f) to Color(0xFFECECF0)
        "colour" -> colourOf(kind, text)
        else -> Color.Transparent to Color.White
    }
    val edge = when (style) { "outline" -> 0.85f; "glass" -> 0.32f; "smoke" -> 0.6f; "dark" -> 0.16f; else -> 0f }
    return then(if (fill.alpha > 0f) Modifier.background(fill, shape) else Modifier)
        .then(if (edge > 0f) Modifier.border(((if (style == "smoke") 1.3f else 0.9f) * u).dp.coerceAtLeast(1.dp), (if (style == "smoke") Color(0xFFC4C6CE) else Color.White).copy(alpha = edge), shape) else Modifier) to ink
}
/** (Writing with no plate under it carries a soft shadow, the rest none.) */
@Composable private fun inkStyle(style: String) = LocalTextStyle.current.copy(shadow = if (style == "outline" || style in NO_PLATE) InkShadow else null)

/** One badge, [u] times its usual size. */
@Composable
private fun BadgeBox(kind: String, text: String, style: String, corners: String, u: Float) {
    if (BadgePack.isPack(style)) Row(horizontalArrangement = Arrangement.spacedBy((5 * u).dp), verticalAlignment = Alignment.CenterVertically) {
        // ("TrueHD 7.1" has two pictures, the sound's and its channels'.)
        text.split(CHANNELS).forEach { w -> PackBadge(kind, w, BadgePack.looks[style]?.get(w), u) }
    } else OwnBadge(kind, text, style, corners, u)
}
private val CHANNELS = Regex(" (?=[57]\\.1$)")

/** A word in a pack's look: its picture. What the pack has none for, or one that can't be read, is written with nothing behind it. */
@Composable
private fun PackBadge(kind: String, word: String, p: BadgePack.Pic?, u: Float) {
    // (-1: it can't be read; 0: not here yet, its place is kept; 1: here.)
    var has by remember(p?.url, NetState.rev.intValue) { mutableIntStateOf(if (p == null) -1 else 0) }
    if (p == null || has < 0) OwnBadge(kind, word, "clear", "round", u * 1.2f)
    else {
        val plate = p.fill ushr 24 != 0 || p.edge ushr 24 != 0; val shape = RoundedCornerShape((4 * u).dp)
        Box(Modifier.height((PACK_H * u).dp).then(if (plate) Modifier.background(Color(p.fill), shape).border(1.dp, Color(p.edge), shape).padding(horizontal = (3 * u).dp, vertical = (2 * u).dp) else Modifier)) {
            AsyncImage(model = imgReq(LocalContext.current, p.url, 420, 72), contentDescription = word, contentScale = ContentScale.Fit, onSuccess = { has = 1 }, onError = { has = -1; NetState.failed() },
                modifier = Modifier.fillMaxHeight().widthIn(max = ((if (has == 0) 40 else 110) * u).dp).graphicsLayer { alpha = if (has == 0) 0f else 1f })
        }
    }
}
/** A pack's picture is this tall: it has its own room round the words. */
private const val PACK_H = 18f

/** The pack a look names is read while badges in it are on screen. */
@Composable
private fun PackReader(app: GlassApp, look: String) { if (BadgePack.isPack(look)) LaunchedEffect(look, NetState.rev.intValue) { withContext(Dispatchers.IO) { BadgePack.load(app, look) } } }

/**
 * The badges' looks to choose from, each shown as it looks: Glassio's own, the ready packs, a pack in use that isn't one of them, and
 * one by its link. [writing]: plain text is among them (the carousel). [show] opens the window for the link.
 */
internal fun badgeLooks(app: GlassApp, now: () -> String, writing: Boolean, show: (DialogState) -> Unit, set: (String) -> Unit): PickDialog {
    val st = app.settings
    fun row(look: String, by: String, sample: @Composable () -> Unit) = PickRow(badgeLookName(look), by, { if (now() == look) "✓" else "" }, sample = sample) {
        set(look)
        if (BadgePack.isPack(look)) Bg.io("badge pack") { if (!BadgePack.load(app, look, now = true)) toast(app, "The pack couldn't be read") }
    }
    val typed = listOf(st.badgeStyle, st.posterBadgeStyle).filter { BadgePack.isPack(it) && it !in BadgePack.READY }.distinct()
    val own = BADGE_STYLES.keys.filter { writing || it != "text" }.map { k -> row(k, "") { if (k == "text") BadgeRow(listOf("res" to "4K"), k, "round", LocalScale.current) else BadgeBox("res", "4K", k, st.badgeCorners, LocalScale.current) } }
    val packs = if (com.glasslauncher.tv.data.Store.PLAY) emptyList() else BadgePack.READY.map { (link, r) -> row(link, r.by) { PackBadge("res", "4K", BadgePack.Pic(r.sample, 0, 0), LocalScale.current) } } + typed.map { link -> row(link, "") { BadgeBox("res", "4K", link, "round", LocalScale.current) } }
    return PickDialog("Badge look", "", own + packs + (if (com.glasslauncher.tv.data.Store.PLAY) emptyList() else listOf(PickRow("From a link…", "", { "" }) {
        show(TextEntry("Badge pack's link", "", "https://…/badges.json") { v ->
            val link = v.trim()
            if (!BadgePack.isPack(link)) toast(app, "Use an https:// link")
            else Bg.io("badge pack") { if (BadgePack.load(app, link, now = true)) withContext(Dispatchers.Main) { set(link); toast(app, "The badges have this pack's look now") } else toast(app, "No badges could be read from this link") }
        })
    })), st.menuStyle)
}

@Composable
private fun OwnBadge(kind: String, text: String, style: String, corners: String, u: Float) {
    val shape = RoundedCornerShape((when (corners) { "square" -> 1f; "pill" -> 8f; else -> 3.5f } * u).dp)
    val type = inkStyle(style)
    val (box, ink) = Modifier.defaultMinSize(minHeight = (15 * u).dp).plate(kind, text, style, shape, u)
    Box(box.padding(horizontal = ((if (style in NO_PLATE) 1.5f else if (corners == "pill") 6.5f else 5f) * u).dp), contentAlignment = Alignment.Center) {
        // ("Dolby" over "VISION" / "ATMOS", as the films' own boxes have it.)
        if (text.startsWith("Dolby ")) Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Plain("Dolby", color = ink, fontSize = (5.8f * u).sp, lineHeight = (6f * u).sp, fontWeight = FontWeight.Bold, style = type)
            Plain(text.removePrefix("Dolby ").uppercase(), color = ink, fontSize = (4.4f * u).sp, lineHeight = (5f * u).sp, letterSpacing = (0.7f * u).sp, fontWeight = FontWeight.Bold, style = type)
        } else Plain(text, color = ink, fontSize = (8.8f * u).sp, fontWeight = FontWeight.Bold, maxLines = 1, style = type)
    }
}

/** A tick on a green disc: before the plain-text badges, and on a title marked watched. */
@Composable
internal fun Tick(size: androidx.compose.ui.unit.Dp, modifier: Modifier = Modifier) = Canvas(modifier.size(size)) {
    drawCircle(Color(0xFF35C77B))
    val w = this.size.width
    drawPath(Path().apply { moveTo(w * 0.28f, w * 0.52f); lineTo(w * 0.44f, w * 0.67f); lineTo(w * 0.73f, w * 0.35f) }, Color.White, style = Stroke(w * 0.11f, cap = StrokeCap.Round, join = StrokeJoin.Round))
}

/** The carousel's badges ([badges]: kind to words) in a row; one that doesn't fit is left out whole. As plain text: one line with a tick before it. */
@Composable
private fun BadgeRow(badges: List<Pair<String, String>>, style: String, corners: String, u: Float) {
    if (style != "text") FlowRow(horizontalArrangement = Arrangement.spacedBy(((if (style == "clear") 8 else 5) * u).dp), itemVerticalAlignment = Alignment.CenterVertically, maxLines = 1) { badges.forEach { (k, t) -> BadgeBox(k, t, style, corners, u) } }
    else Row(horizontalArrangement = Arrangement.spacedBy((5 * u).dp), verticalAlignment = Alignment.CenterVertically) {
        Tick((11 * u).dp)
        Plain(badges.joinToString("  ·  ") { it.second }, color = Color.White, fontSize = (10.5f * u).sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** What a source says, in the sheet where one is chosen: in the carousel's look, every kind but the size and the add-on, which stand beside it. */
@Composable
internal fun RowBadges(app: GlassApp, says: Map<String, String>, u: Float) {
    val look = app.settings.badgeStyle
    PackReader(app, look)
    BadgeRow(says.filterKeys { it != "size" && it != "addon" }.toList(), if (look == "text") "clear" else look, app.settings.badgeCorners, u)
}

/** The badges of [id]'s best source that [kinds] asks for, in their order. */
private fun badgesOf(id: String?, kinds: Set<String>): List<Pair<String, String>> {
    val f = id?.takeIf { !com.glasslauncher.tv.data.Store.PLAY }?.let { SourceFacts.of(it) } ?: return emptyList()
    return BADGE_KINDS.keys.filter { it in kinds }.mapNotNull { k -> f.of[k]?.let { k to it } }
}

/** Under a title in the carousel: what its best source is. Its line is there from the start, so nothing moves when they come. */
@Composable
internal fun SourceBadges(st: Settings, item: HeroItem, s: Float) {
    val app = LocalContext.current.applicationContext as GlassApp
    val cw by app.cw.items.collectAsState()
    val id = remember(item.key, item.sub, cw) { Search.startId(item) }
    val l by remember(id) { derivedStateOf { badgesOf(id, st.badgeKinds) } }
    val u = s * st.badgeSize / 100f
    val a by animateFloatAsState(if (l.isEmpty()) 0f else 1f, tween(260), label = "badges")
    PackReader(app, st.badgeStyle)
    Box(Modifier.defaultMinSize(minHeight = ((if (BadgePack.isPack(st.badgeStyle)) PACK_H else 15f) * u).dp).graphicsLayer { alpha = a }, contentAlignment = Alignment.CenterStart) {
        if (l.isNotEmpty()) BadgeRow(l, st.badgeStyle, st.badgeCorners, u)
    }
}

/** The Library's posters carry details: the app, how wide a poster is there (dp), and whether the Library is on screen (it is kept built while it isn't). Null: none ([Settings.posterInfo]). */
internal class PosterLook(val app: GlassApp, val width: Float, val shown: State<Boolean>)
/** [ask], [wait] ms after the poster came on screen; stopped as it goes, and again the next time the Library opens. */
private suspend fun PosterLook.whileShown(wait: Long, ask: suspend () -> Unit) = snapshotFlow { shown.value }.collectLatest { if (it) { delay(wait); ask() } }
internal val LocalPosterLook = androidx.compose.runtime.staticCompositionLocalOf<PosterLook?> { null }
/** The keys of the titles marked watched, for the Library's posters and cards (empty with the switch off). */
internal val LocalWatched = androidx.compose.runtime.staticCompositionLocalOf<Set<String>> { emptySet() }

private val ScoreWork = Dispatchers.IO.limitedParallelism(2)

/**
 * On a poster of the Library (his photos 2026-12-15, two arrangements): the source's badges at the top right, and at the bottom
 * one line (genre, year, rating: `posterInfo` "line") or the critics' scores side by side with the year at the top left
 * ("scores"). Each of them can be left out by itself. What isn't known yet is asked for while the poster is on screen; one that
 * only passes by asks nothing.
 */
@Composable
internal fun BoxScope.PosterInfo(look: PosterLook, item: HeroItem, seen: Boolean) {
    val st = look.app.settings
    val u = look.width / 140f; val ub = u * st.posterBadgeSize / 100f
    val scores = st.posterInfo == "scores"
    val cw by look.app.cw.items.collectAsState()
    val id = remember(item.key, item.sub, cw) { Search.startId(item) }
    val kinds = st.posterKinds
    // (A cinema recording has no resolution worth saying: it says what it is.)
    val facts by remember(id, kinds) { derivedStateOf { badgesOf(id, kinds).ifEmpty { if ("res" in kinds) badgesOf(id, setOf("rel")).filter { it.second == "CAM" } else emptyList() } } }
    if (!com.glasslauncher.tv.data.Store.PLAY && kinds.any { it in BADGE_KINDS }) LaunchedEffect(id) { look.whileShown(700) { BestSource.facts(look.app, item, poster = true) } }
    // What the list it came from doesn't say, and the critics' scores, are read from elsewhere.
    val whose = if (scores) SCORES.keys.filter { it in st.posterScores } else if (st.posterRating && item.rating.isBlank()) SCORES.keys.filter { it == "imdb" || it == "tmdb" } else emptyList()
    val c by remember(item.key) { derivedStateOf { TitleExtras.cardOf(item) } }
    if (whose.isNotEmpty() || st.posterYear && item.year.isBlank() || !scores && st.posterGenre && item.genres.isEmpty()) LaunchedEffect(item.key, whose) {
        look.whileShown(400) { runInterruptible(ScoreWork) { runCatching { TitleExtras.loadCard(look.app, item, whose, if (scores) 3 else 1, genre = !scores && st.posterGenre && item.genres.isEmpty()) } } }
    }
    val style = st.posterBadgeStyle; val corners = st.badgeCorners
    // (A pack has no pictures of the critics' names: those are written.)
    val own = if (BadgePack.isPack(style)) "clear" else style
    PackReader(look.app, style)
    val year = if (st.posterYear) item.year.take(4).ifBlank { c?.year.orEmpty() } else ""
    val topLeft = if (scores) year else ""
    // (A badge without a plate of its own reads over a soft shade.)
    if ((facts.isNotEmpty() || topLeft.isNotBlank()) && (own in NO_PLATE || own == "outline" || own == "glass"))
        Image(CwShade.get(), null, Modifier.align(Alignment.TopCenter).fillMaxWidth().fillMaxHeight(0.26f).graphicsLayer { scaleY = -1f }, contentScale = ContentScale.FillBounds)
    if (facts.isNotEmpty() || topLeft.isNotBlank() || seen) Row(Modifier.align(Alignment.TopCenter).fillMaxWidth().padding((6 * u).dp), horizontalArrangement = Arrangement.spacedBy((4 * u).dp)) {
        // (Marked as watched: the tick first, on its own disc.)
        if (seen) Tick((14 * ub).dp)
        if (topLeft.isNotBlank()) BadgeBox("year", topLeft, style, corners, ub)
        // (From the right corner inwards, the first one in the corner; more than a line holds go under it.)
        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
            FlowRow(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(((if (own in NO_PLATE) 6 else 4) * ub).dp), verticalArrangement = Arrangement.spacedBy((4 * ub).dp), itemVerticalAlignment = Alignment.CenterVertically) {
                facts.forEach { (k, t) -> CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) { BadgeBox(k, t, style, corners, ub) } }
            }
        }
    }
    // (Grey: softer and heavier, as the lines some add-ons draw into their posters.)
    val grey = st.posterInk == "grey"; val ink = if (grey) Color(0xFFC4C6CE) else Color.White
    val line = if (scores) "" else listOf(if (st.posterGenre) TitleExtras.mainGenre(item.genres).ifBlank { c?.genre.orEmpty() }.let { if (it.isBlank()) "" else genreWord(it) } else "", year,
        if (st.posterRating) item.rating.ifBlank { whose.firstNotNullOfOrNull { w -> c?.scores?.get(w)?.takeIf { it.isNotBlank() } }.orEmpty() }.let { if (it.isBlank()) "" else "★ $it" } else "").filter { it.isNotBlank() }.joinToString(" · ")
    val marks = if (scores) whose.mapNotNull { w -> c?.scores?.get(w)?.takeIf { it.isNotBlank() }?.let { w to it } }.take(3) else emptyList()
    if (line.isNotBlank() || marks.isNotEmpty()) Image(CwShade.get(), null, Modifier.align(Alignment.BottomCenter).fillMaxWidth().fillMaxHeight(0.4f), contentScale = ContentScale.FillBounds)
    if (line.isNotBlank()) Box(Modifier.align(Alignment.BottomCenter).padding(horizontal = (6 * u).dp, vertical = (8 * u).dp)) { FitText(line, ink, 10.5f * ub, 6.5f * u, if (grey) FontWeight.ExtraBold else FontWeight.SemiBold, 1, if (grey) LineShadow else InkShadow, center = true) }
    if (marks.isNotEmpty()) Row(Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(horizontal = (7 * u).dp, vertical = (9 * u).dp),
        // (Three of them fill the poster's width at their usual size: larger only while there is room.)
        horizontalArrangement = if (marks.size == 3) Arrangement.SpaceBetween else Arrangement.spacedBy((14 * u).dp, Alignment.CenterHorizontally), verticalAlignment = Alignment.CenterVertically) {
        val um = if (marks.size == 3) u * (st.posterBadgeSize / 100f).coerceAtMost(1f) else ub
        marks.forEach { (w, how) -> Row(verticalAlignment = Alignment.CenterVertically) {
            ScoreMark(w, how, own, um); Spacer(Modifier.width((3.5f * um).dp))
            Plain(how, color = ink, fontSize = (10 * um).sp, fontWeight = if (grey) FontWeight.ExtraBold else FontWeight.Bold, maxLines = 1, style = if (grey) LocalTextStyle.current.copy(shadow = LineShadow) else inkStyle("clear"))
        } }
    }
}

/** Whose score it is: the service's short name, on the plate the badges have (round for the two of one or two letters). */
@Composable
private fun ScoreMark(whose: String, how: String, style: String, u: Float) {
    val round = whose == "rt" || whose == "mc"; val bare = style in NO_PLATE
    val (box, ink) = Modifier.defaultMinSize(minWidth = (if (bare) 0f else 13 * u).dp, minHeight = (13 * u).dp).plate(whose, how, style, RoundedCornerShape(((if (round) 7f else 3f) * u).dp), u)
    Box(box.padding(horizontal = ((if (bare) 0f else if (round) 1.5f else 3f) * u).dp), contentAlignment = Alignment.Center) {
        Plain(when (whose) { "imdb" -> "IMDb"; "rt" -> "RT"; "mc" -> "m"; "trakt" -> "trakt"; else -> "TMDB" }, color = ink, fontSize = ((if (whose == "mc") 9f else if (bare) 7.4f else if (round) 6.4f else 5.8f) * u).sp, lineHeight = (9 * u).sp,
            fontWeight = FontWeight.Black, maxLines = 1, style = inkStyle(style))
    }
}
