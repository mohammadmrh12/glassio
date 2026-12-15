package com.glasslauncher.tv.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.glasslauncher.tv.GlassApp
import com.glasslauncher.tv.data.BadgePack
import com.glasslauncher.tv.data.BestSource
import com.glasslauncher.tv.data.HeroItem
import com.glasslauncher.tv.data.I18n
import com.glasslauncher.tv.data.NuvioLaunch
import com.glasslauncher.tv.data.Search
import com.glasslauncher.tv.data.SourceRank
import kotlinx.coroutines.delay

/** Every source of a title ([id]: the film, or the episode), to choose one by hand: [to] plays it ("stremio", "origin"; null: the one titles open in). */
class SourcesDialog(val item: HeroItem, val id: String, val to: String? = null) : DialogState

/** A line of the sheet: a heading with how many are under it, or a source ([best]: the one alone at the top). */
private class Line(val head: String = "", val count: Int = 0, val src: Search.Source? = null, val best: Boolean = false) {
    val key = if (src == null) "h:$head" else if (best) "best" else "s:${src.no}"
}

/** The sources under their headings, each heading's best first. What can't simply be played comes at the end under its own. */
private fun linesOf(l: List<Search.Source>): List<Line> {
    val under = l.groupBy { x ->
        val v = x.verdict
        when {
            v == null || v.other -> "Another episode or film, by its name"
            !v.ready -> "Your service has to download it first"
            v.quality >= 2160 -> if (x.hdr) "4K · HDR" else "4K"
            v.quality >= 1080 -> "${v.quality}p"
            v.quality > 0 -> "Less than 1080p"
            else -> "Resolution not said"
        }
    }
    fun place(h: String) = when { h.startsWith("4K · ") -> 0; h == "4K" -> 1; h == "1440p" -> 2; h == "1080p" -> 3; h.startsWith("Less") -> 4; h.startsWith("Resolution") -> 5; h.startsWith("Your") -> 6; else -> 7 }
    val best = l.firstOrNull { it.verdict?.plays == true }?.let { listOf(Line("Best for this TV"), Line(src = it, best = true)) }.orEmpty()
    return best + under.entries.sortedBy { place(it.key) }.flatMap { (h, of) -> listOf(Line(h, of.size)) + of.map { Line(src = it) } }
}

private val Good = Color(0xFF4CC38A); private val Fair = Color(0xFFFFB547); private val Poor = Color(0xFFFF6B6B)
/** What to know before it is chosen, short for its row ("": nothing) and whole for the selected one. */
private fun noteOf(x: Search.Source, v: SourceRank.Verdict, measured: Boolean): Triple<Color, String, String> {
    val n = (v.kbps / 1000.0).let { if (it < 10) "%.1f".format(java.util.Locale.US, it) else "${it.toInt()}" }
    return when {
        v.other -> Triple(Poor, "", "By its name this is another episode or film")
        !v.ready -> Triple(Fair, "", "Your service doesn't have it yet: it downloads it first")
        !v.shown -> Triple(Fair, "Not for this TV", "This TV may not play it, or show its colours wrong")
        v.tongue == 2 -> Triple(Fair, "Other language", "By its name the sound is in another language")
        x.p2p -> Triple(Fair, "P2P", "A torrent: the official Stremio plays it only where its streaming server runs")
        v.load == 2 -> Triple(Poor, "Too heavy", if (v.kbps == 0) "It usually needs more than your internet gives" else I18n.say("Needs {n} Mbit/s, more than your internet gives", n))
        v.load == 1 -> Triple(Fair, "May pause", if (v.kbps == 0) "It may pause now and then on your internet" else I18n.say("Needs {n} Mbit/s: it may pause now and then", n))
        v.kbps == 0 -> Triple(Color.Transparent, "", "")
        measured -> Triple(Good, "", I18n.say("Needs {n} Mbit/s: your internet carries it", n))
        else -> Triple(Color.White.copy(alpha = 0.5f), "", I18n.say("Needs {n} Mbit/s", n))
    }
}

/**
 * The sheet on the right (his ask 2026-12-15, after Nuvio Legacy's): an add-on a tab (◀ ▶), the best one for this TV alone at the
 * top, the rest by resolution; what the selected one is called and whether the line carries it stands under the list. It fills
 * as the add-ons answer, and the selection stays on its source. One element has the selection throughout, so nothing that comes
 * or goes in the list can take it away.
 */
@Composable
internal fun SourcesSheet(d: SourcesDialog, onDismiss: () -> Unit) {
    val ctx = LocalContext.current; val app = ctx.applicationContext as GlassApp; val st = app.settings; val s = LocalScale.current
    val act = remember { var x: android.content.Context = ctx; while (x is android.content.ContextWrapper && x !is android.app.Activity) x = x.baseContext; x as? android.app.Activity }
    var behind by remember { mutableStateOf<GlassEnv?>(null) }
    var state by remember { mutableStateOf("Asking the add-ons…") }
    LaunchedEffect(Unit) { if (act != null) ScreenGlass.capture(act, st) { behind = it } }
    LaunchedEffect(d) { state = BestSource.all(app, d.item, d.id) }
    androidx.compose.runtime.DisposableEffect(d) { onDispose { if (BestSource.sheet.value.first == d.id) BestSource.sheet.value = "" to emptyList() } }

    val all = BestSource.sheet.value.let { if (it.first == d.id) it.second else emptyList() }
    val urls = remember { app.catalogs.allAddons() }
    // (In the order the person has their add-ons.)
    val tabs = remember(all) { listOf<Pair<String, String>>("" to "All") + all.map { it.addon to it.addonName.lines().first().trim() }.distinctBy { it.first }.sortedBy { urls.indexOf(it.first) } }
    var tab by remember { mutableStateOf("") }
    var sel by remember { mutableStateOf<Search.Source?>(null) }
    val lines = remember(all, tab) { linesOf(if (tab.isEmpty()) all else all.filter { it.addon == tab }) }
    val rows = remember(lines) { lines.indices.filter { lines[it].src != null } }
    // (The one at the top until another is chosen: what is best may change while the add-ons answer.)
    // (Asked for again, the same source comes as another object: told by its add-on and words then.)
    val at = (rows.indexOfFirst { i -> lines[i].let { if (sel == null) it.best else !it.best && it.src === sel } }.takeIf { it >= 0 }
        ?: rows.indexOfFirst { i -> lines[i].let { !it.best && it.src?.addon == sel?.addon && it.src?.text == sel?.text } }).coerceAtLeast(0)
    val now = rows.getOrNull(at)?.let { lines[it].src }
    fun play(x: Search.Source?) {
        if (x == null) return
        onDismiss(); val to = d.to ?: NuvioLaunch.taker(app, st) ?: "stremio"
        // (Chosen by hand it can start only there: the code is asked for again, also after a Back on it.)
        if (to == "origin") com.glasslauncher.tv.data.OriginLink.askAgain(app)
        Search.playInStremio(app, x, d.item, d.id, to); NuvioLaunch.launched(st, app.http, d.item, NuvioLaunch.TARGETS.getValue(to))
    }
    fun step(n: Int) { rows.getOrNull(at + n)?.let { i -> sel = lines[i].let { if (it.best) null else it.src } } }
    fun turn(n: Int) { tabs.getOrNull(tabs.indexOfFirst { it.first == tab } + n)?.let { tab = it.first; sel = null } }

    val rowH = 42f * s; val headH = 25f * s; val dens = LocalDensity.current.density
    val list = rememberLazyListState(); val tabRow = rememberLazyListState()
    val scope = rememberCoroutineScope(); val glide = remember(list) { Glide(list, scope) }
    val held = remember { longArrayOf(0, 0, 200) }  // is the key held, when the last step came, how long between two
    val seen = remember { arrayOfNulls<Any>(1) }
    LaunchedEffect(lines, at) {
        // (The list changed under the selection: it is laid out first.)
        if (seen[0] !== lines) { seen[0] = lines; withFrameNanos { } }
        fun top(i: Int) = (0 until i).sumOf { (if (lines[it].src == null) headH else rowH).toDouble() }.toFloat() * dens
        val room = list.layoutInfo.viewportEndOffset.toFloat()
        val want = (top(rows.getOrElse(at) { 0 }) - room * 0.38f).coerceIn(0f, (top(lines.size) - room).coerceAtLeast(0f))
        glide.aim(want - top(list.firstVisibleItemIndex.coerceAtMost(lines.size)) - list.firstVisibleItemScrollOffset, held[0] == 1L, held[2])
    }
    LaunchedEffect(tab, tabs.size) { tabRow.animateScrollToItem((tabs.indexOfFirst { it.first == tab } - 1).coerceAtLeast(0)) }

    val fr = remember { FocusRequester() }
    GlassDialog(onDismissRequest = onDismiss, properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false)) {
        val dv = androidx.compose.ui.platform.LocalView.current
        LaunchedEffect(Unit) { (dv.parent as? androidx.compose.ui.window.DialogWindowProvider)?.window?.setDimAmount(0.3f) }
        val envRef = rememberUpdatedState(behind ?: LocalGlassEnv.current)
        // (OK counts once it was pressed here: the one that opened the sheet may still be held.)
        val pressed = remember { booleanArrayOf(false) }
        CompositionLocalProvider(LocalGlassEnv provides (behind ?: LocalGlassEnv.current), LocalGlassEnvRef provides envRef) {
            Box(Modifier.fillMaxSize().padding((20 * s).dp), contentAlignment = Alignment.CenterEnd) {
                // (Dark in every look: the badges are made for a dark ground.)
                GlassPanel(Modifier.width((410 * s).dp).fillMaxHeight().focusRequester(fr).onKeyEvent { ev ->
                    val down = ev.type == KeyEventType.KeyDown
                    if (ev.isSelect) {
                        if (down && ev.nativeKeyEvent.repeatCount == 0) pressed[0] = true
                        else if (!down && pressed[0]) { pressed[0] = false; play(now) }
                        return@onKeyEvent true
                    }
                    val go: () -> Unit = when (ev.key) { Key.DirectionUp -> { { step(-1) } }; Key.DirectionDown -> { { step(1) } }; Key.DirectionLeft -> { { turn(-1) } }; Key.DirectionRight -> { { turn(1) } }; else -> return@onKeyEvent false }
                    if (down) {
                        val t = android.os.SystemClock.uptimeMillis()
                        held[0] = if (ev.nativeKeyEvent.repeatCount > 0) 1 else 0; held[2] = (t - held[1]).coerceIn(40, 400); held[1] = t
                        go()
                    } else { held[0] = 0; glide.release() }
                    true
                }.focusable(), radius = (22 * s).dp, style = if (st.menuStyle == "bow") "amoled" else st.menuStyle, darken = 0.55f) {
                    Column(Modifier.fillMaxSize().padding(vertical = (14 * s).dp)) {
                        Row(Modifier.padding(horizontal = (18 * s).dp), verticalAlignment = Alignment.CenterVertically) {
                            Text("Sources", color = Color.White, fontSize = (15 * s).sp, fontWeight = FontWeight.SemiBold)
                            Spacer(Modifier.width((10 * s).dp))
                            val episode = d.id.split(':').takeIf { it.size == 3 }?.let { "  ·  S" + it[1] + " · E" + it[2] }.orEmpty()
                            Plain(d.item.name + episode, color = Color.White.copy(alpha = 0.62f), fontSize = (10.5f * s).sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                            if (all.isNotEmpty() && state.isNotEmpty()) Text(state, color = Color.White.copy(alpha = 0.5f), fontSize = (8.5f * s).sp)
                        }
                        LazyRow(Modifier.padding(top = (9 * s).dp, bottom = (5 * s).dp), state = tabRow, horizontalArrangement = Arrangement.spacedBy((5 * s).dp), contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = (16 * s).dp)) {
                            items(tabs, key = { it.first }) { (url, name) ->
                                val on = url == tab
                                Row(Modifier.height((21 * s).dp).background(Color.White.copy(alpha = if (on) 0.94f else 0.1f), RoundedCornerShape(50)).tap { tab = url; sel = null }.padding(horizontal = (10 * s).dp),
                                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy((5 * s).dp)) {
                                    val ink = if (on) Color(0xFF111114) else Color.White
                                    if (url.isEmpty()) Text(name, color = ink, fontSize = (9.5f * s).sp, fontWeight = FontWeight.SemiBold) else Plain(name.take(22), color = ink, fontSize = (9.5f * s).sp, fontWeight = FontWeight.Medium)
                                    Plain("${if (url.isEmpty()) all.size else all.count { it.addon == url }}", color = ink.copy(alpha = 0.55f), fontSize = (8.5f * s).sp)
                                }
                            }
                        }
                        if (lines.isEmpty()) Box(Modifier.weight(1f).fillMaxWidth().padding((24 * s).dp), contentAlignment = Alignment.Center) {
                            Text(state, color = Color.White.copy(alpha = 0.7f), fontSize = (11 * s).sp, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                        } else LazyColumn(Modifier.weight(1f).fillMaxWidth().padding(horizontal = (10 * s).dp).graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }.drawWithContent {
                            drawContent()
                            // (A row half past an edge fades out there instead of being cut.)
                            val h = 26 * s * density
                            if (list.canScrollBackward) drawRect(Brush.verticalGradient(listOf(Color.Transparent, Color.Black), 0f, h), size = size.copy(height = h), blendMode = BlendMode.DstIn)
                            if (list.canScrollForward) drawRect(Brush.verticalGradient(listOf(Color.Black, Color.Transparent), size.height - h, size.height), Offset(0f, size.height - h), size.copy(height = h), blendMode = BlendMode.DstIn)
                        }, state = list, userScrollEnabled = Touch.taps) {
                            itemsIndexed(lines, key = { _, l -> l.key }, contentType = { _, l -> l.src == null }) { i, l ->
                                if (l.src == null) Row(Modifier.fillMaxWidth().height(headH.dp).padding(horizontal = (9 * s).dp).padding(bottom = (4 * s).dp), verticalAlignment = Alignment.Bottom) {
                                    Text(l.head, color = Color.White.copy(alpha = 0.6f), fontSize = (9 * s).sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                                    if (l.count > 0) Plain("${l.count}", color = Color.White.copy(alpha = 0.4f), fontSize = (8.5f * s).sp)
                                } else SourceRow(app, l.src, i == rows.getOrNull(at), s, Modifier.height(rowH.dp).tap { play(l.src) })
                            }
                        }
                        // What the selected one is called, and whether it plays through.
                        Column(Modifier.fillMaxWidth().padding(horizontal = (18 * s).dp).height((58 * s).dp), verticalArrangement = Arrangement.Bottom) {
                            val v = now?.verdict
                            if (v != null) {
                                val (tone, _, words) = noteOf(now, v, st.srcFit && st.lineMbps > 0)
                                Plain(now.file, color = Color.White.copy(alpha = 0.72f), fontSize = (8.5f * s).sp, lineHeight = (11 * s).sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                Row(Modifier.padding(top = (5 * s).dp), verticalAlignment = Alignment.CenterVertically) {
                                    if (words.isNotEmpty()) { Box(Modifier.size((6 * s).dp).background(tone, RoundedCornerShape(50))); Spacer(Modifier.width((7 * s).dp)) }
                                    Text(words, color = Color.White, fontSize = (9.5f * s).sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                            }
                        }
                    }
                }
            }
        }
        LaunchedEffect(Unit) { repeat(10) { if (runCatching { fr.requestFocus() }.getOrDefault(false)) return@LaunchedEffect; delay(40) } }
    }
}

/** A mouse's click, or a finger. */
@Composable
private fun Modifier.tap(go: () -> Unit): Modifier {
    val act by rememberUpdatedState(go)
    return if (Touch.taps) pointerInput(Unit) { detectTapGestures { act() } } else this
}

/** One source: what it is as badges in the person's own look, its size, its add-on and the file. */
@Composable
private fun SourceRow(app: GlassApp, x: Search.Source, on: Boolean, s: Float, modifier: Modifier) {
    val v = x.verdict ?: return; val st = app.settings; val shape = RoundedCornerShape((11 * s).dp)
    Column(modifier.fillMaxWidth().padding(vertical = (1 * s).dp).background(Color.White.copy(alpha = if (on) 0.17f else 0f), shape)
        .then(if (on) Modifier.border((1.2f * s).dp, Color.White.copy(alpha = 0.9f), shape) else Modifier).padding(horizontal = (9 * s).dp), verticalArrangement = Arrangement.Center) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.weight(1f)) { RowBadges(app, v.says, (if (BadgePack.isPack(st.badgeStyle)) 0.76f else 0.9f) * s) }
            if (x.bytes > 0) Plain(Search.sizeText(x.bytes), color = Color.White, fontSize = (10.5f * s).sp, fontWeight = FontWeight.SemiBold)
        }
        Spacer(Modifier.height((3 * s).dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Plain(x.addonName.lines().first().trim().take(24), color = Color.White.copy(alpha = 0.8f), fontSize = (8.5f * s).sp, fontWeight = FontWeight.Medium, maxLines = 1)
            Plain("  ·  " + x.file, color = Color.White.copy(alpha = 0.48f), fontSize = (8.5f * s).sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
            val (tone, short, _) = noteOf(x, v, false)
            if (short.isNotEmpty()) Text(short, color = tone, fontSize = (8.5f * s).sp, fontWeight = FontWeight.Medium, modifier = Modifier.padding(start = (8 * s).dp))
        }
    }
}
