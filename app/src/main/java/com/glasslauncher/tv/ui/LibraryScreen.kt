package com.glasslauncher.tv.ui

import com.glasslauncher.tv.data.Bg
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.focusable
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import kotlin.math.roundToInt
import androidx.compose.ui.layout.layout
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import com.glasslauncher.tv.GlassApp
import com.glasslauncher.tv.data.HeroItem
import com.glasslauncher.tv.data.NuvioLaunch
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/**
 * The Library, like the Apple TV app's: a calm grey page, posters five to a row with a soft shadow.
 * First what you saved with +, then your Trakt watchlist. OK opens the title, hold OK (or Menu) removes it.
 */
/** Asks before a title is removed (Settings: "Ask before removing"). */
private val LocalAsk = androidx.compose.runtime.staticCompositionLocalOf<(String, () -> Unit) -> Unit> { { _, f -> f() } }
internal val LocalGlow = androidx.compose.runtime.staticCompositionLocalOf { "off" }
/** How big the light is here (the dock's has its own size). */
internal val LocalGlowSize = androidx.compose.runtime.staticCompositionLocalOf { 0.8f }
/** The thin line round the selected poster: "" (none), "white" or "art" (the poster's own colour). */
internal val LocalThinLine = androidx.compose.runtime.staticCompositionLocalOf { "" }
/** Marked as watched, and the tick is on (an add-on's title may be known by TMDB's number: by its name then). */
@Composable
private fun isSeen(item: HeroItem): Boolean = item.key in LocalWatched.current ||
    item.id.startsWith("tmdb:") && (LocalContext.current.applicationContext as GlassApp).settings.let { it.posterWatched && it.watched(item) }
internal fun thinLine(st: com.glasslauncher.tv.data.Settings) = if (st.libraryFocus == "border") st.libraryBorder else ""
internal fun lineColour(line: String, art: Color?) = if (line == "art") art ?: Color.White else Color.White.copy(alpha = 0.9f)
/** The app, when the Hue lights follow the selected poster (else null). */
internal val LocalHuePosters = androidx.compose.runtime.staticCompositionLocalOf<com.glasslauncher.tv.GlassApp?> { null }
/** Hold OK on a title: its menu (open it in one of your apps, or remove it). */
internal val LocalItemMenu = androidx.compose.runtime.staticCompositionLocalOf<(HeroItem, (() -> Unit)?) -> Unit> { { _, remove -> remove?.invoke() } }

@Composable
fun LibraryScreen(app: GlassApp, onTopUp: (() -> Unit)? = null, active: Boolean = true, onClose: () -> Unit) {
    var ask by remember { mutableStateOf<DialogState?>(null) }
    val askFn: (String, () -> Unit) -> Unit = { name, f ->
        if (!app.settings.libraryConfirm) f()
        else ask = glassMenu("Remove “$name”?", "", listOf("Remove" to f, "Cancel" to {}), app.settings.menuStyle) { ask = null }
    }
    val ctx = LocalContext.current
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    // (The menu itself is the one every title has: titleMenu in Dialogs.kt.)
    val menuFn: (HeroItem, (() -> Unit)?) -> Unit = { item, remove ->
        ask = titleMenu(app, ctx, item, { ask = it }, remove) {
            // Its trailer, over the whole screen (Back stops it).
            scope.launch {
                val got = withContext(Trailers.background) { runCatching { Trailers.prepare(app, item.type, item.id, item.name, item.year) }.getOrNull() }
                if (got?.second == null) toast(ctx, com.glasslauncher.tv.data.I18n.say("No trailer for {n}", item.name))
                else Trailers.play("lib:" + item.key, got.first, got.second, overlay = true)
            }
        }
    }
    val overlay = Trailers.playing.value?.overlay == true
    androidx.compose.runtime.CompositionLocalProvider(LocalAsk provides askFn, LocalGlow provides app.settings.libraryGlow, LocalGlowSize provides app.settings.libraryGlowSize, LocalThinLine provides thinLine(app.settings), LocalItemMenu provides menuFn,
        LocalHuePosters provides (if (app.settings.huePosters && com.glasslauncher.tv.data.HueSync.ready(app.settings)) app else null)) {
        // While a trailer plays over the Library, the remote is its own: Back stops it, nothing else moves below.
        Box(Modifier.fillMaxSize().onPreviewKeyEvent { ev ->
            if (!overlay) false
            else { if (ev.key == Key.Back && ev.type == KeyEventType.KeyUp) Trailers.stop(); true }
        }) { LibraryPage(app, onTopUp, active, onClose) }
    }
    DialogHost(ask) { ask = null }
    BackHandler(enabled = overlay) { Trailers.stop() }
    LibraryTrailer(app, LocalScale.current)
    // Leaving the Library stops it.
    LaunchedEffect(active) { if (!active && Trailers.playing.value?.overlay == true) Trailers.stop() }
}

@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class, androidx.compose.ui.ExperimentalComposeUiApi::class)
@Composable
private fun LibraryPage(app: GlassApp, onTopUp: (() -> Unit)?, active: Boolean, onClose: () -> Unit) {
    val s = LocalScale.current
    val ctx = LocalContext.current
    val st = app.settings
    // The titles marked as watched are left out of every list of posters (`libraryHideWatched`), never out of Continue Watching:
    // one in progress again belongs there.
    val gone = if (st.libraryHideWatched) st.watchedKeys() else emptySet()
    fun List<HeroItem>.left(): List<HeroItem> = if (gone.isEmpty() || none { st.watched(it) }) this else filterNot { st.watched(it) }
    val savedRaw by app.library.saved.collectAsState()
    val watchRaw by app.library.watchlist.collectAsState()
    val savedAll = remember(savedRaw, gone) { savedRaw.left() }; val watch = remember(watchRaw, gone) { watchRaw.left() }
    val status by app.library.status.collectAsState()
    val first = remember { FocusRequester() }
    BackHandler(enabled = active) { onClose() }
    val nuvioRaw by app.library.nuvioList.collectAsState(); val nuvioAll = remember(nuvioRaw, gone) { nuvioRaw.left() }
    val nuvioStatus by app.library.nuvioStatus.collectAsState()
    val simklRaw by app.library.simklList.collectAsState(); val simklAll = remember(simklRaw, gone) { simklRaw.left() }
    val jfRaw by app.library.jellyfinList.collectAsState(); val jfAll = remember(jfRaw, gone) { jfRaw.left() }
    val cwItems by app.cw.items.collectAsState()
    val cwEntries by app.cw.entries.collectAsState()
    LaunchedEffect(active) { if (active) withContext(Dispatchers.IO) { app.library.refreshWatchlist(); app.library.refreshNuvio(); app.library.refreshSimkl(); app.library.refreshJellyfin() } }
    // Rows per streaming service (Settings → Library → Platform rows), after your own lists.
    val platAll by app.platformRows.rows.collectAsState()
    LaunchedEffect(active, st.libraryPlatforms, st.libraryPlatformRows, st.libraryColumns, st.watchCountry, st.tmdbToken) {
        if (active) withContext(Dispatchers.IO) { runCatching { app.platformRows.refresh() }.onFailure { com.glasslauncher.tv.data.Glog.w("Platform rows", it) } }
    }
    // *Picked for you* (Gemini, GitHub build, with a key): from what you saved and are watching; asked once a day.
    // (The watched ones too, hidden or not: they say what the person likes, and aren't to be picked.)
    val aiSeeds = remember(savedRaw, cwItems, nuvioRaw) { (cwItems + savedRaw + nuvioRaw).distinctBy { it.id }.take(25).map { it.name + (if (it.type == "movie") " (film)" else " (series)") } }
    val picks by androidx.compose.runtime.produceState<List<HeroItem>>(emptyList(), active, st.libraryAi, aiSeeds) {
        if (active && st.libraryAi && com.glasslauncher.tv.data.AiMore.on(st)) value = withContext(Dispatchers.IO) {
            runCatching { com.glasslauncher.tv.data.AiMore.picks(app.http, st, aiSeeds) }.getOrNull().orEmpty()
                .also { l -> com.glasslauncher.tv.ui.AskUi.picked.addAll(l.map { it.key }) } }
    }
    // (Gemini is told 25 of the names: what it picks may be in one of the lists already.)
    val ownKeys = remember(savedAll, nuvioAll, watch, simklAll) { (savedAll + nuvioAll + watch + simklAll).map { it.key }.toSet() }
    val pickRow = picks.filterNot { it.key in ownKeys }.let { if (it.isEmpty()) emptyList() else listOf(com.glasslauncher.tv.data.PlatformRows.Row(
        com.glasslauncher.tv.data.PlatformRows.Service("ai", "Picked for you", emptyList(), ""), it)) }
    // Catalogs of the add-ons as rows of their own (Settings → Library → Catalogs in the Library).
    val catAll by app.catalogs.libraryRows.collectAsState(); val catKnown by app.catalogs.catalogs.collectAsState()
    LaunchedEffect(active, st.libraryCatalogs, catKnown.size) { if (active || catAll.isEmpty()) runCatching { app.catalogs.loadLibrary() }.onFailure { if (it is kotlinx.coroutines.CancellationException) throw it; com.glasslauncher.tv.data.Glog.w("The Library's catalogs", it) } }
    val catRows = remember(catAll, st.libraryCatalogs, com.glasslauncher.tv.data.I18n.rev.intValue) { catAll.filter { it.first.key in st.libraryCatalogs }.map { (c, l) -> com.glasslauncher.tv.data.PlatformRows.Row(
        com.glasslauncher.tv.data.PlatformRows.Service("cat:" + c.key, c.name + (when (c.type) { "movie" -> "Movies"; "series" -> "Series"; else -> "" }).let { if (it.isEmpty()) "" else " · " + com.glasslauncher.tv.data.I18n.tr(it) }, emptyList(), ""), l) } }
    val platRows = remember(picks, ownKeys, catRows, platAll, st.libraryPlatforms, gone) { (pickRow + catRows + (if (st.libraryPlatforms == com.glasslauncher.tv.data.PlatformRows.OFF) emptyList() else platAll))
        .mapNotNull { r -> r.items.left().takeIf { it.isNotEmpty() }?.let { com.glasslauncher.tv.data.PlatformRows.Row(r.service, it) } } }
    // Its own setting: switching Continue Watching off in the carousel leaves it here.
    // (With the apps' own lists, of those chosen as sources: the one watched last first, a title in both from where it was watched last.)
    val rowsNow = com.glasslauncher.tv.data.Channels.all.value
    val appTitles = remember(rowsNow, st.cwApps, st.cwAppsGone, st.lockedApps) { com.glasslauncher.tv.data.Channels.inProgress(st) }
    // (Stremio's account knows better when a title was watched there than the app's card says: Origin writes many of them anew at once.)
    val seen by app.cw.stremioSeen.collectAsState()
    val cwAll = if (!st.libraryCw) emptyList() else remember(cwItems, cwEntries, appTitles, seen) {
        if (appTitles.isEmpty()) cwItems else (appTitles.map { it.item to (seen[it.item.id]?.first?.takeIf { _ -> "stremio" in it.pkg } ?: it.program.at) } + cwItems.map { it to app.cw.at(it.key) }).sortedByDescending { it.second }.map { it.first }.distinctBy { it.key }
    }
    val appNames = remember(appTitles) { appTitles.map { it.pkg }.distinct().associateWith { com.glasslauncher.tv.data.Search.appLabel(ctx, it) } }
    // The tabs under the heading (his ask): All, Movies, Series, then one for each list that has titles. Every list below is what
    // the tab chosen shows of it, so the first row, the selection's rules and the way to Continue Watching follow by themselves.
    val sections = buildList {
        if (cwAll.isNotEmpty()) add(LibTab("cw", "Continue Watching"))
        if (savedAll.isNotEmpty()) add(LibTab("saved", com.glasslauncher.tv.data.I18n.tr("Saved titles", "Saved"), false))
        if (st.libraryNuvio && app.library.nuvio.connected && nuvioAll.isNotEmpty()) add(LibTab("nuvio", "Nuvio", false))
        if (st.libraryTrakt && app.cw.trakt.connected && watch.isNotEmpty()) add(LibTab("trakt", "Trakt", false))
        if (st.librarySimkl && app.cw.simkl.connected && simklAll.isNotEmpty()) add(LibTab("simkl", "Simkl", false))
        if (st.libraryJellyfin && app.cw.jellyfin.connected && jfAll.isNotEmpty()) add(LibTab("jellyfin", "Jellyfin", false))
        platRows.forEach { add(if (it.service.key == "ai") LibTab("p:ai", "Picked for you  ✦") else LibTab("p:" + it.service.key, it.service.name, false)) }
    }
    // (What the Library has at all: its heading's words and its own selection are for a Library with nothing in it.)
    val anyAll = sections.isNotEmpty()
    val tabs = if (!st.libraryTabs || !anyAll) emptyList() else listOf(LibTab("all", "All"), LibTab("movie", "Movies"), LibTab("series", "Series")) + (if (sections.size > 1) sections else emptyList())
    val tabsOn = tabs.isNotEmpty()
    // (A remembered list that isn't there now, signed out or still loading, shows All and stays remembered.)
    val tab = LibTabs.pick(if (tabsOn) st.libraryTab else "all", tabs.map { it.key })
    val saved = LibTabs.of(tab, "saved", savedAll)
    val cw = LibTabs.of(tab, "cw", cwAll)
    // (Whole rows only, as the rows come; a service's own tab shows all it has.)
    // (As many rows of each as chosen, whole ones; its own tab has all of it.)
    val plat = if (tab == "all") platRows.map { r -> if (r.service.key == "ai") r else com.glasslauncher.tv.data.PlatformRows.Row(r.service,
        LibTabs.whole(r.items, st.libraryColumns, if (r.service.key.startsWith("cat:")) st.libraryCatalogRows else st.libraryPlatformRows)) } else platRows.mapNotNull { r ->
        LibTabs.of(tab, "p:" + r.service.key, r.items).let { l -> if (tab.startsWith("p:") || l.size < st.libraryColumns) l else l.take(l.size - l.size % st.libraryColumns) }
            .takeIf { it.isNotEmpty() }?.let { com.glasslauncher.tv.data.PlatformRows.Row(r.service, it) } }
    val savedKeys = remember(saved) { saved.map { it.key }.toSet() }
    // The same title in several lists shows once: saved here, then Nuvio, then Trakt.
    val nuvio = LibTabs.of(tab, "nuvio", if (st.libraryNuvio) nuvioAll.filterNot { it.key in savedKeys } else emptyList())
    val nuvioKeys = remember(nuvio) { nuvio.map { it.key }.toSet() }
    val trakt = LibTabs.of(tab, "trakt", if (st.libraryTrakt) watch.filterNot { it.key in savedKeys || it.key in nuvioKeys } else emptyList())
    val traktKeys = remember(trakt) { trakt.map { it.key }.toSet() }
    val simkl = LibTabs.of(tab, "simkl", if (st.librarySimkl) simklAll.filterNot { it.key in savedKeys || it.key in nuvioKeys || it.key in traktKeys } else emptyList())
    val simklKeys = remember(simkl) { simkl.map { it.key }.toSet() }
    // Jellyfin's favourites (#27), after the other lists.
    val jf = LibTabs.of(tab, "jellyfin", if (st.libraryJellyfin && app.cw.jellyfin.connected) jfAll.filterNot { it.key in savedKeys || it.key in nuvioKeys || it.key in traktKeys || it.key in simklKeys } else emptyList())
    // Posters loaded ahead (the Library is built a few seconds after the home screen): the first screens straight
    // into memory, so they're there the moment you go down; the rest only onto the TV's disk cache.
    val platItems = remember(plat) { plat.flatMap { it.items } }
    val preloadKeys = remember(saved, nuvio, trakt, simkl, jf, platItems) { (saved + nuvio + trakt + simkl + jf + platItems).map { it.key } }
    LaunchedEffect(preloadKeys) {
        delay(1_500)
        val loader = coil3.SingletonImageLoader.get(ctx)
        withContext(Dispatchers.IO) {
            (saved + nuvio + trakt + simkl + jf + platItems).forEachIndexed { i, it ->
                val r = posterRequest(ctx, it, s)
                runCatching { loader.execute(if (i < 40) r else r.newBuilder().memoryCachePolicy(coil3.request.CachePolicy.DISABLED).build()) }
            }
        }
    }
    val hasAny = saved.isNotEmpty() || trakt.isNotEmpty() || nuvio.isNotEmpty() || simkl.isNotEmpty() || jf.isNotEmpty() || cw.isNotEmpty() || plat.isNotEmpty()
    val ownEmpty = saved.isEmpty() && nuvio.isEmpty() && trakt.isEmpty() && simkl.isEmpty() && jf.isEmpty()
    // Opened with Down from the dock: Up from the top row goes back to the dock (like the Apple TV home page).
    val firstList = when { cw.isNotEmpty() -> "c"; saved.isNotEmpty() -> "s"; nuvio.isNotEmpty() -> "n"; trakt.isNotEmpty() -> "t"; simkl.isNotEmpty() -> "k"; jf.isNotEmpty() || plat.isEmpty() -> "j"; else -> "p0" }
    // Down from Continue Watching lands on the poster under the card's left edge (the first card → the first
    // poster). Left to the system it went by the card's centre, and a wide card over narrower posters (more in a
    // row) landed on the second one.
    val posterFirst = when { saved.isNotEmpty() -> "s"; nuvio.isNotEmpty() -> "n"; trakt.isNotEmpty() -> "t"; simkl.isNotEmpty() -> "k"; jf.isNotEmpty() || plat.isEmpty() -> "j"; else -> "p0" }
    val posterFirstSize = when (posterFirst) { "s" -> saved.size; "n" -> nuvio.size; "t" -> trakt.size; "k" -> simkl.size; "j" -> jf.size; else -> plat[0].items.size }
    @OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
    val grid = androidx.compose.foundation.lazy.grid.rememberLazyGridState(
        cacheWindow = androidx.compose.foundation.lazy.layout.LazyLayoutCacheWindow(aheadFraction = 1f, behindFraction = 0.5f))
    val cwRow = androidx.compose.foundation.lazy.rememberLazyListState()
    // (Test: the page's movement frame by frame, see LibTrace. A row seen in two frames in a row tells how far it moved.)
    if (LibTrace.on.value) LaunchedEffect(Unit) {
        var last = emptyMap<Any, Int>(); var t = 0L
        while (true) androidx.compose.runtime.withFrameNanos { now ->
            val cur = grid.layoutInfo.visibleItemsInfo.associate { it.key to it.offset.y }
            val dy = cur.firstNotNullOfOrNull { (k, y) -> last[k]?.let { it - y } } ?: 0
            if (t != 0L) LibTrace.add(dy, ((now - t) / 1_000_000).toInt())
            last = cur; t = now
        }
    }
    val topRow = remember { List(8) { FocusRequester() } }
    val topUpScope = rememberCoroutineScope()
    // Up from the first row of posters goes to the first Continue Watching card (the row back at its start).
    // Left to the system it picked a card half off the edge, and the whole row jumped sideways to show it
    // (while the page was also moving: the row seemed to shake).
    val cwReqs = remember(cw.size) { List(cw.size) { FocusRequester() } }
    // Back to the dock, also with Up held (through Continue Watching, without stopping on it): as soon as the rows
    // have finished gliding up (the page sliding home while they still moved, the Continue Watching row moved two
    // ways at once). A held Up is spent at the dock (it went on to the menu).
    val topUpAt = remember { longArrayOf(0L) }
    fun goHome() {
        val now = android.os.SystemClock.uptimeMillis()
        if (now - topUpAt[0] < 900) return
        topUpAt[0] = now
        LibPace.swallowUp = true
        topUpScope.launch {
            runCatching { kotlinx.coroutines.withTimeoutOrNull(120) { androidx.compose.runtime.snapshotFlow { grid.isScrollInProgress }.first { !it } } }
            onTopUp?.invoke()
        }
    }
    fun toCw(): Modifier = if (cw.isEmpty()) Modifier else Modifier
        .onPreviewKeyEvent { e ->
            if (e.key != androidx.compose.ui.input.key.Key.DirectionUp) return@onPreviewKeyEvent false
            if (e.type != androidx.compose.ui.input.key.KeyEventType.KeyDown) return@onPreviewKeyEvent true
            topUpScope.launch {
                runCatching { cwRow.scrollToItem(0) }
                // The row above the screen isn't placed yet (it can't take the focus): the page glides up to it first.
                if (runCatching { cwReqs[0].requestFocus() }.isFailure) {
                    val at = grid.layoutInfo.visibleItemsInfo.firstOrNull { it.key == "cw-row" }?.index ?: 2
                    runCatching { grid.animateScrollToItem((at - 1).coerceAtLeast(0)) }
                    runCatching { cwReqs[0].requestFocus() }
                }
            }
            true
        }
    // Where the selection was (the list and the place in it): a title removed while selected (Continue Watching's,
    // Saved, Nuvio's, Trakt's …) takes the selection with it, and it went back to the first title at the top of the
    // page. It goes to the one that took its place, or the one before it. Forgotten when the Library goes.
    val itemReqs = remember { HashMap<String, FocusRequester>() }
    val lastAt = remember { arrayOf<Any?>(null, 0) }
    fun keep(list: String, i: Int): Modifier = Modifier.focusRequester(itemReqs.getOrPut("$list:$i") { FocusRequester() })
        .onFocusChanged { if (it.isFocused) { lastAt[0] = list; lastAt[1] = i } }
    fun topReq(list: String, i: Int): Modifier = if (list == posterFirst && i < minOf(st.libraryColumns, 8)) Modifier.focusRequester(topRow[i]).then(toCw()) else Modifier
    // Up from the first row goes to the tabs, on the one chosen (his ask), and from there on as before. Never swallowed when
    // the tabs can't take the selection.
    val tabReqs = remember { HashMap<String, FocusRequester>() }
    val tabHas = remember { booleanArrayOf(false) }
    fun toTabs(): Boolean = tabsOn && runCatching { tabReqs[tab]?.requestFocus() ?: false }.getOrDefault(false)
    fun up(list: String, i: Int): Modifier = if ((tabsOn || onTopUp != null) && list == firstList && (list == "c" || i < st.libraryColumns))
        Modifier.onPreviewKeyEvent { e ->
            if (e.key != androidx.compose.ui.input.key.Key.DirectionUp) return@onPreviewKeyEvent false
            if (e.type == androidx.compose.ui.input.key.KeyEventType.KeyDown && !toTabs() && onTopUp != null) goHome()
            true
        } else Modifier
    // The page stays built between visits (ready for Down from the dock): each visit starts at the top again,
    // with the first title selected (selecting one that was scrolled away left the remote doing nothing).
    // Rows a screen ahead (and half a screen behind) are built before they scroll in: building a row of posters
    // in the middle of the glide stalled it for a few frames.
    // The Continue Watching row too: scrolled sideways, its first card wasn't built any more, so selecting it on
    // the next visit failed and the remote did nothing (the cards looked stuck).
    var libFocused by remember { mutableStateOf(false) }
    val lastMove = remember { longArrayOf(0L) }
    val scope = rememberCoroutineScope()
    // The page's and the Continue Watching row's movement: one glide each, kept going while its target moves.
    val pageGlide = remember(grid) { Glide(grid, scope) {
        val info = grid.layoutInfo
        info.visibleItemsInfo.lastOrNull()?.takeIf { it.index == info.totalItemsCount - 1 }
            ?.let { (it.offset.y + it.size.height + info.afterContentPadding - info.viewportEndOffset).toFloat() }
    } }
    val rowGlide = remember(cwRow) { Glide(cwRow, scope) }
    val tabScroll = androidx.compose.foundation.rememberScrollState()
    val tabGlide = remember(tabScroll) { Glide(tabScroll, scope) }
    // Back at the top once it has slid away (done at once, building the first rows again took ~100 ms right as the
    // home screen came back, and the slide caught).
    LaunchedEffect(active) { if (!active) { delay(900); runCatching { grid.scrollToItem(0); cwRow.scrollToItem(0) } } }
    // (Not while the selection is on the tabs: walking them changes the lists under it, and it would be pulled down onto a title.)
    LaunchedEffect(hasAny, active) { if (hasAny && active && !tabHas[0]) { runCatching { grid.scrollToItem(0); cwRow.scrollToItem(0) }; delay(30); runCatching { first.requestFocus() } } }
    // Open with nothing selected (the list had just changed, e.g. Continue Watching switched off, so the first
    // title wasn't there yet when it was asked for): the remote did nothing. Its first title is selected then.
    LaunchedEffect(active) { if (!active) lastAt[0] = null }
    LaunchedEffect(active, hasAny, libFocused, cw.isEmpty(), tabsOn) {
        if (!active || !(hasAny || tabsOn) || libFocused) return@LaunchedEffect
        repeat(10) {
            delay(60)
            if (libFocused) return@LaunchedEffect
            (lastAt[0] as? String)?.let { l -> val i = lastAt[1] as Int
                for (k in listOf(i, i - 1)) if (k >= 0 && runCatching { itemReqs["$l:$k"]?.requestFocus() ?: false }.getOrDefault(false)) return@LaunchedEffect }
            // (A tab with nothing in it: the selection stays on the tabs.)
            if (!hasAny) { if (toTabs()) return@LaunchedEffect } else runCatching { first.requestFocus() }.onFailure { runCatching { topRow[0].requestFocus() } }
        }
    }
    // An empty Library (every new install) had nothing to select: Down from the dock opened it and the remote did
    // nothing but Back (#33, seen on the Play build). Its heading takes the selection then, and Up leaves.
    val emptyReq = remember { FocusRequester() }
    LaunchedEffect(active, anyAll) {
        if (!active || anyAll) return@LaunchedEffect
        repeat(10) { delay(60); if (runCatching { emptyReq.requestFocus() }.isSuccess && libFocused) return@LaunchedEffect }
    }
    // Back from the screensaver (or another app) nothing had the focus here and the remote did nothing.
    val life = androidx.lifecycle.compose.LocalLifecycleOwner.current.lifecycle
    androidx.compose.runtime.DisposableEffect(life, active, hasAny, tabsOn) {
        val obs = androidx.lifecycle.LifecycleEventObserver { _, e ->
            // Only when nothing here is selected any more (a title you were on stays selected).
            if (e == androidx.lifecycle.Lifecycle.Event.ON_RESUME && active && (hasAny || tabsOn) && !libFocused) scope.launch {
                runCatching { grid.scrollToItem(0); cwRow.scrollToItem(0) }; delay(30); if (hasAny) runCatching { first.requestFocus() } else toTabs()
            }
        }
        life.addObserver(obs); onDispose { life.removeObserver(obs) }
    }

    androidx.compose.foundation.layout.BoxWithConstraints(Modifier.fillMaxSize()
        // Hidden (built ahead for Down from the dock) the remote must never move into it: moving around the dock
        // landed on its invisible cards, and nothing on screen was selected any more.
        .focusProperties { enter = { if (active) androidx.compose.ui.focus.FocusRequester.Default else androidx.compose.ui.focus.FocusRequester.Cancel } }
        .focusGroup()
        // Holding Down / Up (faster still with the TV's quick key repeat): one row at a time at a steady pace the
        // page can glide at. Every repeat moved a row, and two new rows of posters were built in the same frame
        // (55-75 ms frames, the glide stuttered); at this pace the rows ahead are ready before they come in.
        // Held: a quicker pace (it was 150 ms a row, slow through a long Library) and a faster glide to match.
        .onPreviewKeyEvent { ev ->
            val vertical = ev.key == Key.DirectionDown || ev.key == Key.DirectionUp
            val dpad = vertical || ev.key == Key.DirectionLeft || ev.key == Key.DirectionRight
            if (!dpad) return@onPreviewKeyEvent false
            val now = android.os.SystemClock.uptimeMillis()
            if (ev.type != KeyEventType.KeyDown) {
                // The finger is off: the page eases out onto the row the selection reached.
                LibPace.held = false; LibPace.run = 0
                pageGlide.release(); rowGlide.release(); tabGlide.release()
                return@onPreviewKeyEvent false
            }
            if (ev.nativeKeyEvent.repeatCount == 0) { LibPace.held = false; LibPace.run = 0; lastMove[0] = now; return@onPreviewKeyEvent false }
            // Held: the selection steps on at a steady beat (the TV repeats the key every 50 ms: most repeats are
            // dropped here), and the page moves under it at the speed of that beat, never stopping between steps.
            // Down / Up: about three rows a second like the Apple TV app, five once the hold has gone on a while (a
            // long Library). Left / Right: a card or poster every 150 ms. The beat lands on the TV's own repeats
            // (every 200 ms on the Google TV Streamer, so there: a row every 400 ms, then every 200).
            val beat = if (!vertical) 140L else if (LibPace.run < 5) 280L else 180L
            if (now - lastMove[0] < beat) return@onPreviewKeyEvent true
            LibPace.period = (now - lastMove[0]).coerceIn(100, 400)
            if (LibTrace.on.value) android.util.Log.i("GlassLibTrace", "step ${now - lastMove[0]} ms, repeat ${ev.nativeKeyEvent.repeatCount}")
            lastMove[0] = now; LibPace.held = true; LibPace.run++
            false
        }
        .onFocusChanged { libFocused = it.hasFocus }) {
        // (No flat colour under it: the grey picture covers the whole page, and on the TV GPU every full-screen
        // layer counts.)
        // The grey page is painted once into a picture with dithering: a gradient drawn live on the TV showed bands.
        val density = androidx.compose.ui.platform.LocalDensity.current
        val bw = with(density) { maxWidth.roundToPx() }; val bh = with(density) { maxHeight.roundToPx() }
        val bg = remember(bw, bh) { greyPage(bw, bh) }
        androidx.compose.foundation.Image(bg, null, Modifier.fillMaxSize(), contentScale = ContentScale.FillBounds)
        // TV scrolling: the selected row always sits at the same height. Moving left / right inside a row never
        // scrolls (the default "just bring it into view" nudged the page up and down with every poster).
        // (With the tabs the heading is taller: the first row's top is a little lower on the first screen, which must still stay put.)
        val tabsShown = rememberUpdatedState(tabsOn)
        val pivot = remember(grid) { PivotScroll(grid, pageGlide) { if (tabsShown.value) 0.52f else 0.42f } }
        // Settings → Library: posters in a row, their size (smaller ones leave more room at the sides) and spacing.
        val cols = st.libraryColumns
        val gap = (22 * s * st.librarySpacing).dp
        val full = maxWidth - (64 * s * 2).dp
        val side = (64 * s).dp + (full - gap * (cols - 1)) * ((1f - st.libraryPosterSize) / 2f)
        val posterW = (maxWidth - side * 2 - gap * (cols - 1)) / cols
        val sidePx = with(density) { side.toPx() }
        val pitchPx = with(density) { (posterW + gap).toPx() }
        val cardX = remember { mutableMapOf<Int, Float>() }
        val shown = rememberUpdatedState(active)
        val look = remember(st.posterInfo, posterW) { if (st.posterInfo == "off") null else PosterLook(app, posterW.value, shown) }
        androidx.compose.runtime.CompositionLocalProvider(androidx.compose.foundation.gestures.LocalBringIntoViewSpec provides pivot, LocalPosterLook provides look,
            LocalWatched provides (if (st.posterWatched) st.watchedKeys() else emptySet())) {
        LazyVerticalGrid(
            state = grid,
            columns = GridCells.Fixed(cols),
            contentPadding = PaddingValues(start = side, end = side, top = (34 * s).dp, bottom = (40 * s).dp),
            horizontalArrangement = Arrangement.spacedBy(gap),
            verticalArrangement = Arrangement.spacedBy((34 * s * st.librarySpacing).dp),
            modifier = Modifier.fillMaxSize(),
        ) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                Column(if (anyAll) Modifier else Modifier.focusRequester(emptyReq)
                    .onPreviewKeyEvent { e ->
                        if (e.key != androidx.compose.ui.input.key.Key.DirectionUp) return@onPreviewKeyEvent false
                        if (e.type == androidx.compose.ui.input.key.KeyEventType.KeyDown) goHome()
                        true
                    }.tapFocusable()) {
                    Text("Library", color = Color.White, fontSize = (26 * s).sp, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.height((4 * s).dp))
                    Text(
                        if (anyAll) (if (com.glasslauncher.tv.data.Store.PLAY) "OK opens · hold OK for more" else "OK opens · hold OK for its trailer and more") else "Nothing here yet. On the home screen, press + next to Play to save a title.",
                        color = Color.White.copy(alpha = 0.55f), fontSize = (10 * s).sp,
                    )
                    // (Inside the heading's own item: one of their own would shift every row's place and add a row's spacing.)
                    if (tabsOn) {
                        Spacer(Modifier.height((10 * s).dp))
                        LibraryTabs(tabs, tab, s, tabReqs, tabHas, tabScroll, tabGlide,
                            onPick = { k -> if (st.libraryTab != k) { lastAt[0] = null; st.libraryTab = k; android.util.Log.d("GlassLibrary", "tab|$k") } },
                            onUp = if (onTopUp != null) ({ goHome() }) else null,
                            onDown = { wait -> scope.launch { if (wait) androidx.compose.runtime.withFrameNanos { }
                                repeat(8) { if (runCatching { first.requestFocus() }.getOrDefault(false)) return@launch; androidx.compose.runtime.withFrameNanos { } } } })
                    }
                }
            }
            if (tabsOn && !hasAny) item(span = { GridItemSpan(maxLineSpan) }, key = "tab-empty") {
                Text("Nothing in this tab yet", color = Color.White.copy(alpha = 0.55f), fontSize = (10 * s).sp, modifier = Modifier.padding(top = (14 * s).dp)) }
            // Continue Watching: one row of cards with everything inside them (where it came from, episode, progress).
            if (cw.isNotEmpty()) {
                item(span = { GridItemSpan(maxLineSpan) }) { Section("Continue Watching", s) }
                item(span = { GridItemSpan(maxLineSpan) }, key = "cw-row") {
                    val wide = st.libraryCwShape != "poster"
                    val cardW = ((if (wide) 236f else 132f) * st.libraryCwSize * s).dp
                    // Edge to edge: the first card isn't cut at the page's margin when it grows on focus.
                    val bleed = (64 * s).dp
                    val bleedPx = with(androidx.compose.ui.platform.LocalDensity.current) { bleed.toPx() }
                    androidx.compose.runtime.CompositionLocalProvider(androidx.compose.foundation.gestures.LocalBringIntoViewSpec provides remember(bleedPx) { RowScroll(bleedPx, rowGlide) }) {
                    androidx.compose.foundation.lazy.LazyRow(state = cwRow, horizontalArrangement = Arrangement.spacedBy((18 * s).dp),
                        contentPadding = PaddingValues(horizontal = bleed, vertical = (10 * s).dp),
                        modifier = up("c", 0).layout { m, c ->
                            val extra = bleed.roundToPx() * 2
                            val p = m.measure(c.copy(minWidth = c.minWidth + extra, maxWidth = c.maxWidth + extra))
                            layout(c.maxWidth, p.height) { p.place(-extra / 2, 0) }
                        }) {
                        items(cw.size, key = { "c:" + cw[it].key }) { i ->
                            val it = cw[i]
                            val mine = appTitles.firstOrNull { t -> t.item === it }
                            val src = if (mine != null) appNames[mine.pkg].orEmpty() else cwEntries.firstOrNull { e -> e.key == it.key }?.app.orEmpty()
                            CwCard(it, src, s, wide, st.libraryCwSource, Modifier.width(cardW).then(if (i == 0) Modifier.focusRequester(first) else Modifier)
                                .then(if (i < cwReqs.size) Modifier.focusRequester(cwReqs[i]) else Modifier)
                                .then(keep("c", i))
                                .onGloballyPositioned { c -> cardX[i] = c.positionInRoot().x }
                                .onPreviewKeyEvent { e ->
                                    val n = minOf(cols, posterFirstSize, 8)
                                    if (e.key != androidx.compose.ui.input.key.Key.DirectionDown || n <= 0) return@onPreviewKeyEvent false
                                    if (e.type == androidx.compose.ui.input.key.KeyEventType.KeyDown) {
                                        val col = (((cardX[i] ?: sidePx) - sidePx) / pitchPx).roundToInt().coerceIn(0, n - 1)
                                        runCatching { topRow[col].requestFocus() }
                                    }
                                    true
                                },
                                // (An app's own card goes on in that app, right where it stands.)
                                onOpen = { if (mine != null) com.glasslauncher.tv.data.Channels.open(ctx, mine.pkg, mine.program) else NuvioLaunch.open(ctx, st, app.http, it) },
                                onRemove = { appTitles.filter { t -> t.item.key == it.key }.forEach { t -> com.glasslauncher.tv.data.Channels.takeOff(st, t) }; app.cw.remove(it.key); toast(ctx, (if (mine == null && src.isNotBlank() && src != "Nuvio Legacy") com.glasslauncher.tv.data.I18n.say("Removed from Continue Watching and {n}", src) else "Removed from Continue Watching") + " · ${it.name}") })
                        }
                    }
                    }
                }
            }
            if (saved.isNotEmpty()) {
                item(span = { GridItemSpan(maxLineSpan) }) { Section(com.glasslauncher.tv.data.I18n.tr("Saved titles", "Saved"), s) }
                itemsIndexed(saved, key = { _, it -> "s:" + it.key }) { i, it ->
                    Poster(it, s, st.libraryTitles, up("s", i).then(topReq("s", i)).then(keep("s", i)).then(if (i == 0 && cw.isEmpty()) Modifier.focusRequester(first) else Modifier),
                        onOpen = { NuvioLaunch.open(ctx, st, app.http, it) },
                        onRemove = { if (st.syncAll) app.library.removeEverywhere(it) else app.library.remove(it.key); toast(ctx, "Removed · ${it.name}") })
                }
            }
            if (st.libraryNuvio && app.library.nuvio.connected && LibTabs.shows(tab, "nuvio") && (nuvio.isNotEmpty() || nuvioStatus.isNotBlank())) {
                item(span = { GridItemSpan(maxLineSpan) }) { Section(if (nuvioStatus.isNotBlank()) "Nuvio library · $nuvioStatus" else "Nuvio library", s) }
                itemsIndexed(nuvio, key = { _, it -> "n:" + it.key }) { i, it ->
                    Poster(it, s, st.libraryTitles, up("n", i).then(topReq("n", i)).then(keep("n", i)).then(if (i == 0 && saved.isEmpty() && cw.isEmpty()) Modifier.focusRequester(first) else Modifier),
                        onOpen = { NuvioLaunch.open(ctx, st, app.http, it) },
                        onRemove = { app.library.removeFromNuvio(it) { ok -> toast(ctx.applicationContext, if (ok) "Removed from your Nuvio library · ${it.name}" else com.glasslauncher.tv.data.I18n.say("Nuvio: couldn't remove {n}", it.name)) } })
                }
            }
            if (st.libraryTrakt && app.cw.trakt.connected && LibTabs.shows(tab, "trakt") && (trakt.isNotEmpty() || status.isNotBlank())) {
                item(span = { GridItemSpan(maxLineSpan) }) { Section(if (status.isNotBlank()) "Trakt watchlist · $status" else "Trakt watchlist", s) }
                itemsIndexed(trakt, key = { _, it -> "t:" + it.key }) { i, it ->
                    Poster(it, s, st.libraryTitles, up("t", i).then(topReq("t", i)).then(keep("t", i)).then(if (i == 0 && saved.isEmpty() && nuvio.isEmpty() && cw.isEmpty()) Modifier.focusRequester(first) else Modifier),
                        onOpen = { NuvioLaunch.open(ctx, st, app.http, it) },
                        onRemove = { app.library.removeFromWatchlist(it); toast(ctx, "Removed from the Trakt watchlist · ${it.name}") })
                }
            }
            if (st.librarySimkl && app.cw.simkl.connected && simkl.isNotEmpty()) {
                item(span = { GridItemSpan(maxLineSpan) }) { Section("Simkl · Plan to watch", s) }
                itemsIndexed(simkl, key = { _, it -> "k:" + it.key }) { i, it ->
                    Poster(it, s, st.libraryTitles, up("k", i).then(topReq("k", i)).then(keep("k", i)).then(if (i == 0 && saved.isEmpty() && nuvio.isEmpty() && trakt.isEmpty() && cw.isEmpty()) Modifier.focusRequester(first) else Modifier),
                        onOpen = { NuvioLaunch.open(ctx, st, app.http, it) },
                        onRemove = { toast(ctx, if (app.library.removeFromSimkl(it)) "Removed from Simkl · ${it.name}" else "It stays on Simkl: its rating there would be deleted with it · ${it.name}") })
                }
            }
            if (jf.isNotEmpty()) {
                item(span = { GridItemSpan(maxLineSpan) }) { Section("Jellyfin · Favourites", s) }
                itemsIndexed(jf, key = { _, it -> "j:" + it.key }) { i, it ->
                    Poster(it, s, st.libraryTitles, up("j", i).then(topReq("j", i)).then(keep("j", i)).then(if (i == 0 && saved.isEmpty() && nuvio.isEmpty() && trakt.isEmpty() && simkl.isEmpty() && cw.isEmpty()) Modifier.focusRequester(first) else Modifier),
                        onOpen = { NuvioLaunch.open(ctx, st, app.http, it) },
                        onRemove = { app.library.removeFromJellyfin(it); toast(ctx, "Removed from Jellyfin's favourites · ${it.name}") })
                }
            }
            plat.forEachIndexed { r, row ->
                item(span = { GridItemSpan(maxLineSpan) }, key = "ph:" + row.service.key) { Section(if (row.service.key == "ai") "Picked for you  ✦" else if (row.service.key.startsWith("cat:")) row.service.name else com.glasslauncher.tv.data.I18n.say("On {n}", row.service.name), s) }
                itemsIndexed(row.items, key = { _, it -> "p:" + row.service.key + ":" + it.key }) { i, it ->
                    Poster(it, s, st.libraryTitles, up("p$r", i).then(topReq("p$r", i)).then(keep("p$r", i)).then(if (r == 0 && i == 0 && ownEmpty && cw.isEmpty()) Modifier.focusRequester(first) else Modifier),
                        onOpen = { NuvioLaunch.open(ctx, st, app.http, it) }, onRemove = null)
                }
            }
        }
        }
    }
}

/**
 * One movement of a list towards a place that may keep moving, like the Apple TV app's pages.
 *
 * Compose's own "bring into view" starts a new animation for every step of the selection: holding Down made the page
 * rush to each row and nearly stop on it before the next (its speed went from 117 px a frame down to 1 and up again
 * five times a second: that was the stutter). Here the page has one speed that only ever changes smoothly:
 * - [goal]: how far the list still has to go for the selection to rest in its place.
 * - [lead]: how far to a target that travels towards the goal. A single press puts it on the goal at once; while a
 *   key is held it moves at the steady speed of the key's beat, so it arrives as the next step comes and the page
 *   never slows between rows.
 * - The list follows the target like a weight on a damped spring (no bounce): it speeds up and slows down smoothly,
 *   and a new step only moves the target, it never restarts the movement.
 * Letting go ([release]) softens the spring: the page eases onto the row the selection reached.
 */
internal class Glide(
    private val list: androidx.compose.foundation.gestures.ScrollableState, private val scope: kotlinx.coroutines.CoroutineScope,
    /** How far the list can still go forward, once its end is in sight (else null): the page then eases into its end
     *  instead of running into it at full speed. */
    private val room: () -> Float? = { null },
) {
    private var goal = 0f
    private var lead = 0f
    private var rate = 0f
    private var speed = 0f
    private var stiff = SOFT
    private var job: kotlinx.coroutines.Job? = null

    /** The selection moved: the list should end [distance] px from where it is now. [held]: by a key held down, whose steps come every [periodMs]. */
    fun aim(distance: Float, held: Boolean, periodMs: Long) {
        goal = distance
        if (held) { rate = kotlin.math.abs(goal - lead) / (periodMs / 1000f); stiff = TIGHT }
        else { lead = goal; rate = 0f; if (job?.isActive != true) stiff = SOFT }
        if (kotlin.math.abs(goal) < 0.5f && job?.isActive != true) return
        if (job?.isActive != true) job = scope.launch { run() }
    }

    fun release() { stiff = SOFT }

    private suspend fun run() {
        try {
            list.scroll {
                var last = 0L
                while (true) {
                    val dt = androidx.compose.runtime.withFrameNanos { now ->
                        // (A frame that came late moves the page by the time that really passed, so it lands where it
                        // would have been: at most two frames' worth, a longer stall doesn't turn into a leap.)
                        (if (last == 0L) 0.0167f else ((now - last) / 1e9f).coerceIn(0.004f, 0.034f)).also { last = now }
                    }
                    if (rate > 0f) {
                        val gap = goal - lead; val step = rate * dt
                        lead = if (kotlin.math.abs(gap) <= step) goal else lead + kotlin.math.sign(gap) * step
                    } else lead = goal
                    room()?.let { r -> if (goal > r) { goal = r.coerceAtLeast(0f); if (lead > goal) lead = goal } }
                    // Critically damped: the quickest way there that never overshoots.
                    speed += (stiff * lead - 2f * kotlin.math.sqrt(stiff) * speed) * dt
                    val want = speed * dt
                    val moved = scrollBy(want)
                    goal -= moved; lead -= moved
                    // The end of the list: nothing more to do in that direction.
                    if (kotlin.math.abs(want - moved) > 0.5f) { goal = 0f; lead = 0f; speed = 0f }
                    // (The last pixel and a half in one go: creeping there took another third of a second of 0-1 px frames.)
                    if (kotlin.math.abs(goal) < 1.5f && kotlin.math.abs(lead) < 1.5f && kotlin.math.abs(speed) < 45f) { scrollBy(goal); break }
                }
            }
        } finally { goal = 0f; lead = 0f; rate = 0f; speed = 0f }
    }

    private companion object {
        /** A single press and the ease-out: about half a second, the top speed reached after 0.1 s (not in the first frame). */
        const val SOFT = 95f
        /** While held: close behind the moving target (a quarter of a row), so the selected row stays in view. */
        const val TIGHT = 210f
    }
}

@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
private class PivotScroll(private val grid: androidx.compose.foundation.lazy.grid.LazyGridState, private val glide: Glide, private val top: () -> Float = { 0.42f }) : androidx.compose.foundation.gestures.BringIntoViewSpec {
    private val soft = androidx.compose.animation.core.spring(dampingRatio = 1f, stiffness = 420f, visibilityThreshold = 0.5f)
    @Deprecated("still read by Compose 1.9 for bring-into-view scrolling")
    override val scrollAnimationSpec: androidx.compose.animation.core.AnimationSpec<Float> get() = soft
    /**
     * Where the selected row belongs is worked out here; the moving is the [Glide]'s (see there), so this answers
     * "nothing to scroll" and Compose's own animation never starts.
     */
    override fun calculateScrollDistance(offset: Float, size: Float, containerSize: Float): Float {
        glide.aim(distance(offset, size, containerSize), LibPace.held, LibPace.period)
        return 0f
    }
    private fun distance(offset: Float, size: Float, containerSize: Float): Float {
        // On the first screen the page stays at its very top, so the "Library" title is never cut (it was when the
        // first row was lifted to the pivot like the others).
        if (grid.firstVisibleItemIndex == 0) {
            val scrolled = grid.firstVisibleItemScrollOffset.toFloat()
            // (by the row's top: big posters reach below 72% of the page and the title was cut again)
            if (offset + scrolled <= containerSize * top()) return -scrolled
        }
        // Further down: the selected row high on the page like Apple TV, its section title just above it.
        val target = containerSize * 0.20f
        val d = if (size > containerSize) offset else offset - target
        // The glide goes all the way to the spot: it used to stop up to 24 px short, and then every left / right
        // press in that row nudged it the rest of the way (the row shook a little the first moves in it).
        return if (kotlin.math.abs(d) < 1f) 0f else d
    }
}

/** A remote key held down in the Library, and the beat its steps come at (see the page's key handling and [Glide]). */
internal object LibPace {
    @Volatile var held = false
    /** Milliseconds between the last two steps of a held key. */
    @Volatile var period = 300L
    /** Steps taken in this hold so far. */
    @Volatile var run = 0
    /** Up held all the way back to the dock: the rest of that hold is spent there (it went on to the menu). */
    @Volatile var swallowUp = false
}

/** The Continue Watching row: it moves only when the next card would go past the page's margin, by just enough. */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
internal class RowScroll(private val margin: Float, private val glide: Glide) : androidx.compose.foundation.gestures.BringIntoViewSpec {
    private val soft = androidx.compose.animation.core.spring(dampingRatio = 1f, stiffness = 300f, visibilityThreshold = 0.5f)
    @Deprecated("still read by Compose 1.9 for bring-into-view scrolling")
    override val scrollAnimationSpec: androidx.compose.animation.core.AnimationSpec<Float> get() = soft
    override fun calculateScrollDistance(offset: Float, size: Float, containerSize: Float): Float {
        glide.aim(when {
            offset < margin -> offset - margin
            offset + size > containerSize - margin -> offset + size - (containerSize - margin)
            else -> 0f
        }, LibPace.held, LibPace.period)
        return 0f
    }
}

/**
 * Test only (dev key: --ez lib_trace true, then false): how far the Library's page moved in every frame, and how
 * long each frame was, written to the log (tag GlassLibTrace) when it is switched off. A screen recording can't
 * show this: the TV's recorder drops most frames while the page moves.
 */
internal object LibTrace {
    val on = mutableStateOf(false)
    private val px = ArrayList<Int>(); private val ms = ArrayList<Int>()
    @Synchronized fun add(dy: Int, dt: Int) { if (px.size < 4000) { px.add(dy); ms.add(dt) } }
    @Synchronized fun dump() {
        // From the first frame that moved to the last one.
        val a = px.indexOfFirst { it != 0 }; val b = px.indexOfLast { it != 0 }
        if (a < 0) { android.util.Log.i("GlassLibTrace", "no movement"); px.clear(); ms.clear(); return }
        android.util.Log.i("GlassLibTrace", "frames=${b - a + 1}")
        (a..b).chunked(60).forEach { c -> android.util.Log.i("GlassLibTrace", "px " + c.joinToString(" ") { "${px[it]}" }) }
        (a..b).chunked(60).forEach { c -> android.util.Log.i("GlassLibTrace", "ms " + c.joinToString(" ") { "${ms[it]}" }) }
        px.clear(); ms.clear()
    }
}

/** A tab of the Library. [own]: Glassio's own word (translated); else a name. */
internal class LibTab(val key: String, val label: String, val own: Boolean = true)
internal object LibTabs {
    fun pick(saved: String, there: List<String>): String = if (saved in there) saved else "all"
    fun shows(tab: String, section: String): Boolean = tab == "all" || tab == "movie" || tab == "series" || tab == section
    /** [rows] rows of [cols] at most, whole ones; fewer than one row's worth stays as it is. */
    fun <T> whole(l: List<T>, cols: Int, rows: Int): List<T> = l.take(cols * rows).let { if (it.size < cols) it else it.take(it.size - it.size % cols) }
    /** What [tab] shows of the list [section] (the same titles, never copies: Continue Watching knows an app's card by itself). */
    fun of(tab: String, section: String, list: List<HeroItem>): List<HeroItem> = when (tab) {
        "all", section -> list; "movie" -> list.filter { it.type == "movie" }; "series" -> list.filter { it.type != "movie" }; else -> emptyList() }
}

/**
 * The Library's tabs: ◀ ▶ walk them and the one the selection rests on is shown (after a moment, so a walk builds the page once);
 * OK or a click shows it at once. The selection always comes in on the one chosen ([reqs]). ▼ goes to the first row.
 */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class, androidx.compose.ui.ExperimentalComposeUiApi::class)
@Composable
private fun LibraryTabs(tabs: List<LibTab>, chosen: String, s: Float, reqs: MutableMap<String, FocusRequester>, has: BooleanArray, scroll: androidx.compose.foundation.ScrollState, glide: Glide,
                        onPick: (String) -> Unit, onUp: (() -> Unit)?, onDown: (Boolean) -> Unit) {
    var want by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(want) { want?.let { delay(180); onPick(it); want = null } }
    val margin = with(androidx.compose.ui.platform.LocalDensity.current) { (16 * s).dp.toPx() }
    // (Its own rule for moving sideways, as the Continue Watching row has: the page's own would take a tab's place for a row's.)
    androidx.compose.runtime.CompositionLocalProvider(androidx.compose.foundation.gestures.LocalBringIntoViewSpec provides remember(margin, glide) { RowScroll(margin, glide) }) {
        Row(Modifier.fillMaxWidth().horizontalScroll(scroll).focusProperties { enter = { reqs[chosen] ?: FocusRequester.Default } }.focusGroup().onFocusChanged { has[0] = it.hasFocus },
            horizontalArrangement = Arrangement.spacedBy((6 * s).dp)) {
            tabs.forEachIndexed { i, t -> androidx.compose.runtime.key(t.key) {
                var f by remember { mutableStateOf(false) }
                val on = t.key == chosen
                val ink = if (f) Color(0xFF111114) else Color.White.copy(alpha = if (on) 1f else 0.8f)
                val weight = if (on || f) FontWeight.SemiBold else FontWeight.Medium
                Box(Modifier.clip(RoundedCornerShape(50)).background(Color.White.copy(alpha = if (f) 0.94f else if (on) 0.24f else 0.08f))
                    .focusRequester(reqs.requester(t.key)).onFocusChanged { f = it.isFocused }
                    .tvPress(onKey = { e ->
                        val down = e.type == KeyEventType.KeyDown
                        when (e.key) {
                            Key.DirectionLeft, Key.DirectionRight -> { if (down) tabs.getOrNull(if (e.key == Key.DirectionLeft) i - 1 else i + 1)?.let { n ->
                                if (runCatching { reqs[n.key]?.requestFocus() ?: false }.getOrDefault(false)) want = n.key }; true }
                            Key.DirectionDown -> { if (down) { val p = want; want = null; if (p != null) onPick(p); onDown(p != null) }; true }
                            Key.DirectionUp -> if (onUp == null) false else { if (down) onUp(); true }
                            else -> false
                        } }, onClick = { want = null; onPick(t.key) })
                    .padding(horizontal = (12 * s).dp, vertical = (5 * s).dp)) {
                    if (t.own) Text(t.label, color = ink, fontSize = (10.5f * s).sp, fontWeight = weight, maxLines = 1)
                    else Plain(t.label, color = ink, fontSize = (10.5f * s).sp, fontWeight = weight, maxLines = 1)
                }
            } }
        }
    }
}

@Composable
private fun Section(title: String, s: Float) {
    Text(title, color = Color.White.copy(alpha = 0.8f), fontSize = (13 * s).sp, fontWeight = FontWeight.SemiBold,
        modifier = Modifier.padding(top = (14 * s).dp))
}

@Composable
internal fun Poster(item: HeroItem, s: Float, titles: Boolean, modifier: Modifier, onOpen: () -> Unit, onRemove: (() -> Unit)?) {
    val ctx = LocalContext.current
    val removeNow = onRemove
    val itemMenu = LocalItemMenu.current
    @Suppress("NAME_SHADOWING") val onRemove = { itemMenu(item, removeNow) }
    var focused by remember { mutableStateOf(false) }
    val glow = LocalGlow.current; val glowSize = LocalGlowSize.current; val line = LocalThinLine.current
    var gc by remember(item.key) { mutableStateOf(Glow.cached("p:" + item.key)) }
    val hueApp = LocalHuePosters.current
    if (hueApp != null) HueFocus(hueApp, true, focused, gc, poster = true)
    var loaded by remember(item.key) { mutableStateOf(false) }
    val glowA by animateFloatAsState(if (focused && glow != "off") 1f else 0f, androidx.compose.animation.core.tween(220), label = "glow")
    // No overshoot: a bouncy grow made the posters wobble while you moved along a row.
    val k by animateFloatAsState(if (focused) 1.11f else 1f, androidx.compose.animation.core.tween(160, easing = androidx.compose.animation.core.FastOutSlowInEasing), label = "poster")
    val lift by animateFloatAsState(if (focused) 1f else 0f, androidx.compose.animation.core.tween(200), label = "lift")
    val shape = RoundedCornerShape((10 * s).dp)
    val req = remember(item.poster) { posterRequest(ctx, item, s) }
    val cornerPx = with(androidx.compose.ui.platform.LocalDensity.current) { (10 * s).dp.toPx() }
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            Modifier.fillMaxWidth().aspectRatio(2f / 3f)
                // The remote's focus sits outside the zoom: zoomed, the poster's bounds grew, the page "followed"
                // them and every move along a row shook it by a few pixels.
                .onFocusChanged { focused = it.isFocused }
                .tvPress(onLong = onRemove, onKey = { ev ->
                    if (ev.key == Key.Menu) { if (ev.type == KeyEventType.KeyDown) onRemove(); true } else false
                }, onClick = onOpen)
                .graphicsLayer { scaleX = k; scaleY = k }
                .drawBehind {
                    // Soft shadow from one pre-blurred picture (smooth on every TV; elevation shadows banded): light
                    // under every poster, deeper under the selected one as it lifts.
                    softShadow(PosterShadow.get(), PosterShadow.PAD, lift, cornerPx)
                    with(Glow) { glow(if (glow == "white") Color.White else gc ?: Color.White, glowA, tallShape = true, corner = cornerPx, amt = glowSize) }
                }
                .clip(shape)
                // The grey card and the name are only the stand-in until the picture is there (under it they were
                // two more layers for the TV GPU on every poster).
                .then(if (loaded) Modifier else Modifier.background(Color(0xFF4A4A50)))
                .then(if (focused && line != "") Modifier.border(1.dp, lineColour(line, gc), shape) else Modifier),
            contentAlignment = Alignment.Center,
        ) {
            if (!loaded) Plain(item.name, color = Color.White.copy(alpha = 0.6f), fontSize = (10 * s).sp, textAlign = TextAlign.Center,
                modifier = Modifier.padding((8 * s).dp))
            AsyncImage(req, item.name, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize(), onSuccess = { r ->
                loaded = true
                if ((glow == "color" || line == "art" || hueApp != null) && gc == null) { val b = r.result.image; Bg.io("glass-glow") { gc = Glow.colorOf("p:" + item.key, (b as? coil3.BitmapImage)?.bitmap) } }
            })
            // (The watched tick shows with the details off too.)
            val look = LocalPosterLook.current; val seen = isSeen(item)
            if (loaded) { if (look != null) PosterInfo(look, item, seen) else if (seen) Tick((15 * s).dp, Modifier.align(Alignment.TopStart).padding((6 * s).dp)) }
        }
        if (titles) Plain(item.name, color = Color.White.copy(alpha = if (focused) 0.95f else 0.6f), fontSize = (9.5f * s).sp,
            maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = (7 * s).dp))
    }
}

/** The colour of each source's dot, from its icon. */
fun sourceColor(app: String): Color = when (app) {
    "Trakt" -> Color(0xFFED2224)
    "Simkl" -> Color(0xFF1E90FF)
    "Jellyfin" -> Color(0xFFAA5CC3)
    "Stremio", "Stremio Origin" -> Color(0xFF8A5AAB)
    "Nuvio", "Nuvio Legacy" -> Color(0xFF5B7CFF)
    else -> Color.White
}

/** A Continue Watching card: the picture with, inside it, where it came from, the title, the episode and the progress. */
@Composable
private fun CwCard(item: HeroItem, source: String, s: Float, wide: Boolean, showSource: Boolean, modifier: Modifier, onOpen: () -> Unit, onRemove: () -> Unit) {
    val ctx = LocalContext.current
    val removeNow = onRemove
    val itemMenu = LocalItemMenu.current
    @Suppress("NAME_SHADOWING") val onRemove = { itemMenu(item, removeNow) }
    var focused by remember { mutableStateOf(false) }
    val glow = LocalGlow.current; val glowSize = LocalGlowSize.current; val line = LocalThinLine.current
    var gc by remember(item.key) { mutableStateOf(Glow.cached("c:" + item.key)) }
    val hueApp = LocalHuePosters.current
    if (hueApp != null) HueFocus(hueApp, true, focused, gc, poster = true)
    val glowA by animateFloatAsState(if (focused && glow != "off") 1f else 0f, androidx.compose.animation.core.tween(220), label = "glow")
    val k by animateFloatAsState(if (focused) 1.06f else 1f, androidx.compose.animation.core.tween(160, easing = androidx.compose.animation.core.FastOutSlowInEasing), label = "cw")
    val shape = RoundedCornerShape((12 * s).dp)
    val pic = if (wide) item.background.ifBlank { item.poster } else sharpPoster(item.poster).ifBlank { item.background }
    val req = remember(pic) { ImageRequest.Builder(ctx).data(pic).size((if (wide) 640 else 360) , (if (wide) 360 else 540)).build() }
    Box(
        modifier.aspectRatio(if (wide) 16f / 9f else 2f / 3f)
            // Focus outside the zoom (see Poster).
            .onFocusChanged { focused = it.isFocused }
            .tvPress(onLong = onRemove, onKey = { ev -> if (ev.key == Key.Menu) { if (ev.type == KeyEventType.KeyDown) onRemove(); true } else false }, onClick = onOpen)
            .graphicsLayer { scaleX = k; scaleY = k }
            .drawBehind { with(Glow) { glow(if (glow == "white") Color.White else gc ?: Color.White, glowA, tallShape = !wide, corner = (12 * s).dp.toPx(), amt = glowSize) } }
            .clip(shape).background(Color(0xFF4A4A50))
            .then(if (!focused) Modifier else if (line != "") Modifier.border(1.dp, lineColour(line, gc), shape) else Modifier.border(1.5.dp, Color.White.copy(alpha = 0.85f), shape)),
    ) {
        AsyncImage(req, item.name, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize(), onSuccess = { r ->
            if ((glow == "color" || line == "art" || hueApp != null) && gc == null) { val b = r.result.image; Bg.io("glass-glow") { gc = Glow.colorOf("c:" + item.key, (b as? coil3.BitmapImage)?.bitmap) } }
        })
        // Soft shade at the bottom for the text (a small picture, painted once).
        androidx.compose.foundation.Image(CwShade.get(), null, Modifier.fillMaxSize(), contentScale = ContentScale.FillBounds)
        if (showSource && source.isNotBlank()) Row(
            Modifier.align(Alignment.TopStart).padding((7 * s).dp).clip(RoundedCornerShape(50)).background(Color.Black.copy(alpha = 0.5f))
                .padding(horizontal = (7 * s).dp, vertical = (3 * s).dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(Modifier.size((6 * s).dp).clip(androidx.compose.foundation.shape.CircleShape).background(sourceColor(source)))
            Spacer(Modifier.width((5 * s).dp))
            Text(source, color = Color.White, fontSize = (8 * s).sp, fontWeight = FontWeight.SemiBold)
        }
        // (Marked as watched: the tick at the top right, the source's pill is at the left.)
        if (isSeen(item)) Tick((15 * s).dp, Modifier.align(Alignment.TopEnd).padding((7 * s).dp))
        Column(Modifier.align(Alignment.BottomStart).fillMaxWidth().padding(horizontal = (9 * s).dp, vertical = (8 * s).dp)) {
            Plain(item.name, color = Color.White, fontSize = (10.5f * s).sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            val pct = (item.progress * 100).toInt().coerceIn(0, 100)
            Text((if (item.nextUp) listOf("Next up", item.sub) else listOf(item.sub, if (pct > 0) "$pct%" else "")).filter { it.isNotBlank() }.joinToString("  ·  "),
                color = Color.White.copy(alpha = 0.75f), fontSize = (8.5f * s).sp)
            if (!item.nextUp) {
                Spacer(Modifier.height((5 * s).dp))
                Box(Modifier.fillMaxWidth().height((3 * s).dp).clip(RoundedCornerShape(50)).background(Color.White.copy(alpha = 0.25f))) {
                    Box(Modifier.fillMaxWidth(item.progress.coerceIn(0f, 1f)).height((3 * s).dp).clip(RoundedCornerShape(50)).background(Color.White))
                }
            }
        }
    }
}

internal object CwShade {
    private var img: ImageBitmap? = null
    fun get(): ImageBitmap = img ?: run {
        val b = android.graphics.Bitmap.createBitmap(8, 128, android.graphics.Bitmap.Config.ARGB_8888)
        val p = android.graphics.Paint(android.graphics.Paint.DITHER_FLAG)
        p.shader = android.graphics.LinearGradient(0f, 40f, 0f, 128f, 0, 0xE0000000.toInt(), android.graphics.Shader.TileMode.CLAMP)
        android.graphics.Canvas(b).drawRect(0f, 0f, 8f, 128f, p)
        b.asImageBitmap().also { img = it }
    }
}

/** The Library's grey page: a soft vertical gradient, dithered so the TV shows no steps. */
internal fun greyPage(w: Int, h: Int): ImageBitmap {
    val b = android.graphics.Bitmap.createBitmap(w.coerceAtLeast(1), h.coerceAtLeast(1), android.graphics.Bitmap.Config.ARGB_8888)
    val p = android.graphics.Paint(android.graphics.Paint.DITHER_FLAG)
    p.shader = android.graphics.LinearGradient(0f, 0f, w * 0.25f, h.toFloat(),
        intArrayOf(0xFF3B3B41.toInt(), 0xFF2B2B30.toInt(), 0xFF1E1E22.toInt()), floatArrayOf(0f, 0.55f, 1f), android.graphics.Shader.TileMode.CLAMP)
    android.graphics.Canvas(b).drawRect(0f, 0f, w.toFloat(), h.toFloat(), p)
    b.setHasAlpha(false)
    return b.copy(android.graphics.Bitmap.Config.ARGB_8888, false).also { b.recycle(); it.prepareToDraw() }.asImageBitmap()
}

/**
 * The soft shadow under a poster or a card, from one pre-blurred picture ([sh], its blur margin [padFrac] of the
 * width on each side): light at rest, deeper as the card lifts ([lift] 0..1). Used by the Library and the search.
 */
internal fun androidx.compose.ui.graphics.drawscope.DrawScope.softShadow(sh: ImageBitmap, padFrac: Float, lift: Float, cornerPx: Float) {
    // Only the ring around the poster is drawn (four strips): the middle is hidden under the
    // picture anyway, and filling it under every poster cost the TV GPU ~3 ms a frame.
    val pad = size.width * padFrac
    val dy = size.height * (0.03f + 0.02f * lift)
    val a = 0.3f + 0.5f * lift
    val sw = sh.width.toFloat(); val shh = sh.height.toFloat()
    val dw = size.width + 2 * pad; val dh = size.height + 2 * pad
    val kx = sw / dw; val ky = shh / dh
    fun strip(x: Float, y: Float, w: Float, h: Float) {
        if (w <= 0f || h <= 0f) return
        drawImage(sh, srcOffset = androidx.compose.ui.unit.IntOffset((x * kx).toInt(), (y * ky).toInt()),
            srcSize = androidx.compose.ui.unit.IntSize((w * kx).toInt().coerceAtLeast(1), (h * ky).toInt().coerceAtLeast(1)),
            dstOffset = androidx.compose.ui.unit.IntOffset((x - pad).toInt(), (y - pad + dy).toInt()),
            dstSize = androidx.compose.ui.unit.IntSize(w.toInt(), h.toInt()), alpha = a,
            filterQuality = androidx.compose.ui.graphics.FilterQuality.Low)
    }
    // In shadow-picture space (0…dw, 0…dh) the poster covers pad…pad+width, shifted down by dy.
    // The strips reach in under the poster's rounded corners: stopping at its square edge left the
    // corners without shadow, a light little frame around each one.
    val r = cornerPx * 1.2f
    val top = (pad - dy + r).coerceAtLeast(0f); val bottom = pad + size.height - dy - r
    strip(0f, 0f, dw, top)
    strip(0f, bottom, dw, dh - bottom)
    strip(0f, top, pad + r, bottom - top)
    strip(pad + size.width - r, top, pad + r, bottom - top)
}

/** One blurred rounded shape, drawn behind every poster (scaled), for a light, soft shadow. */
internal object PosterShadow {
    /** Blur margin on each side, as a fraction of the poster width. */
    const val PAD = 0.16f
    private var img: ImageBitmap? = null
    fun get(): ImageBitmap = img ?: run {
        val w = 160; val h = 240; val pad = (w * PAD).toInt()
        val b = android.graphics.Bitmap.createBitmap(w + 2 * pad, h + 2 * pad, android.graphics.Bitmap.Config.ARGB_8888)
        val p = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG or android.graphics.Paint.DITHER_FLAG).apply {
            color = android.graphics.Color.argb(170, 0, 0, 0)
            maskFilter = android.graphics.BlurMaskFilter(pad * 0.8f, android.graphics.BlurMaskFilter.Blur.NORMAL)
        }
        android.graphics.Canvas(b).drawRoundRect(pad + 4f, pad + 8f, pad + w - 4f, pad + h.toFloat(), 14f, 14f, p)
        b.copy(android.graphics.Bitmap.Config.ARGB_8888, false).also { b.recycle(); it.prepareToDraw() }.asImageBitmap().also { img = it }
    }
    /** The same for a wide card (16:9): its margin is [WIDE_PAD] of the width. */
    const val WIDE_PAD = 0.09f
    private var wideImg: ImageBitmap? = null
    fun wide(): ImageBitmap = wideImg ?: run {
        val w = 256; val h = 144; val pad = (w * WIDE_PAD).toInt()
        val b = android.graphics.Bitmap.createBitmap(w + 2 * pad, h + 2 * pad, android.graphics.Bitmap.Config.ARGB_8888)
        val p = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG or android.graphics.Paint.DITHER_FLAG).apply {
            color = android.graphics.Color.argb(170, 0, 0, 0)
            maskFilter = android.graphics.BlurMaskFilter(pad * 0.8f, android.graphics.BlurMaskFilter.Blur.NORMAL)
        }
        android.graphics.Canvas(b).drawRoundRect(pad + 4f, pad + 8f, pad + w - 4f, pad + h.toFloat(), 14f, 14f, p)
        b.copy(android.graphics.Bitmap.Config.ARGB_8888, false).also { b.recycle(); it.prepareToDraw() }.asImageBitmap().also { wideImg = it }
    }
}

/** One poster's picture request: the same everywhere, so pictures loaded ahead are found in the cache. */
private fun posterRequest(ctx: android.content.Context, item: HeroItem, s: Float): ImageRequest =
    ImageRequest.Builder(ctx).data(sharpPoster(item.poster).ifBlank { item.background }).size((180 * s * 2f).toInt(), (270 * s * 2f).toInt()).build()

/** A bigger copy of the poster when the site has one (catalog posters are often thumbnails: w185 / w342, "small"). */
private fun sharpPoster(u: String): String = when {
    u.isBlank() -> u
    "image.tmdb.org/t/p/" in u -> u.replace(Regex("/t/p/(w\\d+|original)/"), "/t/p/w780/")
    "images.metahub.space/poster/" in u -> u.replace(Regex("/poster/(small|medium)/"), "/poster/large/")
    else -> u
}
