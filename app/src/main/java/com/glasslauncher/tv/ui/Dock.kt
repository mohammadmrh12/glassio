// The dock and everything in it: the grid, the strip and the column, its glass, the icons' plates and frames, the
// Apps folder. (Split out of HomeScreen.kt, which puts the home screen together.)
package com.glasslauncher.tv.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.ui.layout.layout
import androidx.compose.animation.core.VectorConverter
import androidx.compose.foundation.layout.offset
import kotlinx.coroutines.async
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.requiredHeight
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.asAndroidBitmap
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.first
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.draw.drawBehind
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.clickable
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import coil3.request.allowHardware
import coil3.toBitmap
import com.glasslauncher.tv.GlassApp
import com.glasslauncher.tv.data.AppEntry
import com.glasslauncher.tv.data.Art
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.roundToInt
import kotlin.math.sqrt

const val DOCK_COLUMNS = 6

/** Called when an arrow leads out of a grid edge; true when it did something (no bounce then). */
private val LocalEdge = androidx.compose.runtime.compositionLocalOf<(androidx.compose.ui.focus.FocusDirection) -> Boolean> { { false } }

/** Pseudo package used by move mode for the Apps folder tile. */
internal const val FOLDER = "__apps_folder__"

/** Every dock measurement in dp, from the screen width and the "Dock size" setting (1.0 = full width). */
internal class DockMetrics(
    val s: Float, val screenW: Float, dockScale: Float, val cols: Int = DOCK_COLUMNS,
    /** Square icons with no dock (Settings.dockTiles): no panel's padding, their own gap, shape and size. */
    val tiles: Boolean = false,
    /** How far the dock stands above its place at the bottom (the square icons' *Up*), in dp at s = 1. */
    up: Float = 0f,
    /** The square icons: the room between two of them (dp at s = 1), their shape and their size (0.5 .. 1). */
    tileGap: Float = 17f, shape: String = "square", size: Float = 1f,
) {
    val padH = if (tiles) 0f else 18 * s * dockScale
    // (The square icons' gap is kept as it is set, whatever their size: his ask.)
    val gap = if (tiles) tileGap * s else 14 * s * dockScale
    /** A tile's width over its height. */
    val ratio = if (!tiles) 1.6f else when (shape) { "round" -> 1f; "wide" -> TILE_WIDE; else -> TILE_SQUARE }
    private val fullCellW = if (tiles) ((screenW - 2 * TILES_MARGIN * s - (cols - 1) * gap) / cols).coerceAtLeast(24 * s) else (screenW - 2 * 24 * s - 2 * 18 * s - (cols - 1) * 12 * s) / cols
    // (A round icon is as tall as a square one would be, so it is narrower.)
    val cellW = if (tiles) fullCellW * dockScale * size * (if (shape == "round") 1f / TILE_SQUARE else 1f) else fullCellW * dockScale
    val dockW = cols * cellW + (cols - 1) * gap + 2 * padH
    val sideMargin = (screenW - dockW) / 2f
    val tileH = cellW / ratio
    val cellH = tileH
    // The bottom padding is smaller than the row gap so the next row never peeks out of a collapsed dock.
    // (The square icons: only the room the selected one grows into.)
    val padTop = if (tiles) 6 * s else 12 * s * dockScale
    val padBottom = if (tiles) 6 * s else 10 * s * dockScale
    // (Everything that stands above the dock reads this, so it moves up with the icons.)
    val bottomMargin = 22 * s + up * s
    val collapsedH = padTop + cellH + padBottom
    // What isn't the dock's own icons keeps the dock's usual measures, whatever shape and size the square icons have:
    // the cards of the music apps' and the inputs' pages, and the edges the Continue Watching cards line up with.
    // (Found in a review: with small or round icons those cards shrank with them.)
    private val usualW = (screenW - 2 * 24 * s - 2 * 18 * s - (cols - 1) * 12 * s) / cols * dockScale
    val cardW = if (tiles) usualW else cellW
    val cardH = cardW / 1.6f
    val cardGap = 14 * s * dockScale
    val cardsSide = if (tiles) TILES_MARGIN * s else sideMargin
}

/** The square icons' shapes: a little wider than tall, and the wide one (more of a rectangle than the dock's 1.6). */
internal const val TILE_SQUARE = 1.235f
internal const val TILE_WIDE = 1.9f
/** The square icons' margin at the screen's sides (dp at s = 1), and the least room they keep from its edge when moved sideways. */
internal const val TILES_MARGIN = 48f
internal const val TILES_EDGE = 16f

/** The colours a square icon's plate can have (Settings → Dock & icons → Square icons → Plate colour). */
object TileColors {
    const val THEME = "theme"
    const val AUTO = "auto"
    val NAMES = linkedMapOf(
        "black" to "Black", "charcoal" to "Charcoal", "grey" to "Grey", "white" to "White", "cream" to "Cream",
        "red" to "Red", "burgundy" to "Burgundy", "rose" to "Rose", "pink" to "Pink", "orange" to "Orange", "brown" to "Brown",
        "gold" to "Gold", "yellow" to "Yellow", "lime" to "Lime", "green" to "Green", "forest" to "Forest", "teal" to "Teal",
        "petrol" to "Petrol", "sky" to "Sky", "blue" to "Blue", "navy" to "Navy", "indigo" to "Indigo", "purple" to "Purple",
    )
    private val RGB = mapOf(
        "black" to 0x000000, "charcoal" to 0x2B2B30, "grey" to 0x8E8E93, "white" to 0xFFFFFF, "cream" to 0xEDE6D6,
        "red" to 0xD9302B, "burgundy" to 0x8C1C3A, "rose" to 0xC4566E, "pink" to 0xE0558B, "orange" to 0xF2811D, "brown" to 0x6B4226,
        "gold" to 0xC9A227, "yellow" to 0xF5C518, "lime" to 0x9BCB3C, "green" to 0x2FA84F, "forest" to 0x1E5B3A, "teal" to 0x1AA6A6,
        "petrol" to 0x0B4650, "sky" to 0x4FB3E8, "blue" to 0x1F6FEB, "navy" to 0x14234B, "indigo" to 0x3F3D9E, "purple" to 0x7A3FD1,
    )
    /** "#RRGGBB" (the # may be left out) as a number, or null when it isn't one. */
    private fun hex(v: String): Int? = v.trim().removePrefix("#").takeIf { it.length == 6 }?.toIntOrNull(16)
    /** The colour itself, solid; null for the two that aren't one colour ([THEME], [AUTO]) or a value not known. */
    fun solid(name: String): Color? = (RGB[name] ?: hex(name))?.let { Color(0xFF000000.toInt() or it) }
    fun label(name: String): String = when (name) { THEME -> "With the theme"; AUTO -> "With the picture behind"; else -> NAMES[name] ?: name.takeIf { hex(it) != null } ?: "With the theme" }

    /**
     * The colour of a picture for a plate over it ([AUTO]): its average, a little richer and kept dark enough for
     * white icons to read on it. Null when the picture can't be read (let go meanwhile).
     */
    // (Kept per picture while the picture lives: asked for in composition at every slide, for the picture coming and
    // again for the one going, which was the one coming a moment before.)
    private val seen = java.util.Collections.synchronizedMap(java.util.WeakHashMap<android.graphics.Bitmap, Color>())
    fun ofPicture(img: androidx.compose.ui.graphics.ImageBitmap?): Color? {
        img ?: return null
        val key = runCatching { img.asAndroidBitmap() }.getOrNull() ?: return null
        // (A video's copies are the same few pictures written over: never kept.)
        seen[key]?.let { if (!key.isMutable) return it }
        return ofPictureNow(img)?.also { if (!key.isMutable) seen[key] = it }
    }
    private fun ofPictureNow(img: androidx.compose.ui.graphics.ImageBitmap): Color? {
        return runCatching {
            val src = img.asAndroidBitmap()
            if (src.isRecycled) return null
            val soft = if (src.config == android.graphics.Bitmap.Config.HARDWARE) src.copy(android.graphics.Bitmap.Config.ARGB_8888, false) else src
            val small = android.graphics.Bitmap.createScaledBitmap(soft, 6, 6, true)
            if (soft !== src) soft.recycle()
            var r = 0; var g = 0; var b = 0
            for (y in 0 until 6) for (x in 0 until 6) { val px = small.getPixel(x, y); r += android.graphics.Color.red(px); g += android.graphics.Color.green(px); b += android.graphics.Color.blue(px) }
            if (small !== soft) small.recycle()
            val hsv = FloatArray(3)
            android.graphics.Color.RGBToHSV(r / 36, g / 36, b / 36, hsv)
            hsv[1] = (hsv[1] * 1.35f).coerceAtMost(0.85f); hsv[2] = hsv[2].coerceIn(0.22f, 0.42f)
            Color(android.graphics.Color.HSVToColor(hsv))
        }.getOrNull()
    }
}

/**
 * *Same colours everywhere*: the floating icons' plate (its colour at its strength, also the one that follows the
 * picture) and their focus look, for what else stands on the home screen: the island, the menu, the player's and
 * the carousel's buttons, the music apps' and the inputs' cards. Set by the icons' row while it is the dock;
 * null: everything keeps its own look.
 */
object TileSkin {
    /** The look's colour at its strength as it is now (mid-fade too), or null with none: set by [SkinHost]. */
    val colour = mutableStateOf<Color?>(null)
    val plate = mutableStateOf<Color?>(null)
    /** *Colour on focus*: what an icon is drawn in until it is selected (null: white, dark on a light plate). */
    val restInk = mutableStateOf<Color?>(null)
    /** That icon gets a faint shadow under it (in the look's colour only). */
    val restShadow = mutableStateOf(false)
    /** The icons' colour where it rests (not each step of its fade), solid, with *Top bar in this colour*: the top bar's writing and the settings button's picture background. */
    val still = mutableStateOf<Color?>(null)
    /** The same colour for the large clock and its date (*Large clock in this colour*, its own switch); null: the clock's own look. */
    val clock = mutableStateOf<Color?>(null)
    /** The selected one deepens (false: a line round it); the line in the icon's colour. */
    @Volatile var deepen = true
    @Volatile var rimIcon = false
    fun light(c: Color) = c.luminance() > 0.6f && c.alpha >= 0.5f
    /** What is written or drawn on that plate. */
    fun ink(c: Color) = if (light(c)) Color(0xFF111114) else Color.White
    /** The plate of a selected button. */
    fun picked(c: Color) = if (deepen) androidx.compose.ui.graphics.lerp(c, Color.Black, 0.38f).copy(alpha = (c.alpha + 0.3f).coerceAtMost(1f)) else c
    /**
     * A panel with writing on it (the menu, the island): on the side its writing needs. As see-through as *Colour
     * strength* says, like everything else in the colour (his ask: it was held at 78 % at least, to read on, and the
     * strength then did nothing for the menu and the island).
     */
    fun panel(c: Color, darkInk: Boolean): Color {
        val k = c
        return if (darkInk == (c.luminance() > 0.6f)) k else androidx.compose.ui.graphics.lerp(k, if (darkInk) Color.White else Color.Black, 0.6f)
    }
    /** The look for a card that is drawn like a dock icon (the music apps', the inputs'), or null. */
    @Volatile var sheen = false
    @Volatile var sheenK = 1f
    /** The colour is on the theme's glass: panels and cards keep their glass, only buttons and the clock take [plate]. */
    @Volatile var glass = false
    /** The colour for a panel (the menu, the island, the dots), or null: its own glass. */
    fun forPanels(): Color? = plate.value?.takeIf { !glass }
    internal fun cards(): TileLook? = forPanels()?.let { TileLook(it, 1.6f, true, "square", null, deepen, rimIcon, sheen = sheen, sheenK = sheenK) }
}

/** A glass panel, or with *Same colours everywhere* a flat one in the icons' colour ([darkInk]: its writing is dark). */
@Composable
fun SkinPanel(modifier: Modifier, radius: Dp, style: String, darken: Float, darkInk: Boolean, refract: Boolean = true, content: @Composable BoxScope.() -> Unit) {
    val skin = TileSkin.forPanels()
    // (The content stays where it is whichever is behind it: swapped as a whole, the menu was built anew when the
    // colours went on or off, and the selection in it was lost: his report, from the menu's own Floating icons row.)
    Box(modifier) {
        if (skin == null) GlassPanel(Modifier.matchParentSize(), radius = radius, style = style, darken = darken, refract = refract) {}
        else Box(Modifier.matchParentSize().clip(RoundedCornerShape(radius)).background(TileSkin.panel(skin, darkInk)))
        content()
    }
}

/**
 * The light behind a selected logo (the floating icons as *Logo only*): the logo's own outline, softened a little,
 * so it hugs the logo (his ask; a round light spread far past it). Made once per icon: the icon drawn at 84 % in
 * the middle of a small picture, its see-through part blurred by a few pixels, in white (tinted when drawn).
 */
internal const val LOGO_GLOW_INSET = 0.84f
internal fun logoGlow(src: android.graphics.Bitmap): androidx.compose.ui.graphics.ImageBitmap? = runCatching {
    val soft = if (src.config == android.graphics.Bitmap.Config.HARDWARE) src.copy(android.graphics.Bitmap.Config.ARGB_8888, false) else src
    val w = 220; val h = (220f * soft.height / soft.width).roundToInt().coerceIn(8, 440)
    val k = LOGO_GLOW_INSET
    val pad = android.graphics.Bitmap.createBitmap(w, h, android.graphics.Bitmap.Config.ARGB_8888)
    android.graphics.Canvas(pad).drawBitmap(soft, null, android.graphics.RectF(w * (1 - k) / 2, h * (1 - k) / 2, w * (1 + k) / 2, h * (1 + k) / 2), android.graphics.Paint(android.graphics.Paint.FILTER_BITMAP_FLAG))
    if (soft !== src) soft.recycle()
    val off = IntArray(2)
    val mask = pad.extractAlpha(android.graphics.Paint().apply { maskFilter = android.graphics.BlurMaskFilter(w * 0.022f, android.graphics.BlurMaskFilter.Blur.NORMAL) }, off)
    pad.eraseColor(0)
    android.graphics.Canvas(pad).drawBitmap(mask, off[0].toFloat(), off[1].toFloat(), android.graphics.Paint().apply { color = android.graphics.Color.WHITE })
    mask.recycle()
    pad.asImageBitmap()
}.getOrNull()

/** How the dock's icons are drawn when they aren't the usual 16:10 tiles on the icons' style (the square icons). */
internal class TileLook(
    /** The plate's colour; null: the icons' own style (*With the theme*). */
    val plate: Color?,
    val ratio: Float, val fill: Boolean,
    /** "square", "round", "wide" or "logo" (no plate at all). */
    val shape: String,
    /** The tile's corner, when the shape sets it (round). */
    val corner: Dp?,
    /** The selected one grows and its plate deepens (false: a line round it). */
    val deepen: Boolean,
    /** That line in the icon's own colour. */
    val rimIcon: Boolean,
    /** The icons' size (0.5 .. 1): the room round a logo on its plate shrinks with it. */
    val scale: Float = 1f,
    /** A soft light over the top of the plate, and how strong (1 = as made). */
    val sheen: Boolean = false, val sheenK: Float = 1f,
    /** How strong the selected icon's glow is (1 = as made). */
    val glowK: Float = 1f,
) { val bare get() = shape == "logo" }

internal val LocalTileLook = androidx.compose.runtime.compositionLocalOf<TileLook?> { null }

/** Which tile of the (bottom) dock is selected: one in a lower row is out of sight while the dock is folded. */
internal object DockFocus {
    @Volatile var idx = -1
    /** The carousel (or what stands in for it) holds the selection. */
    @Volatile var hero = false
    /** The settings button at the top holds it. */
    @Volatile var top = false
    /** Something in the dock holds it. */
    @Volatile var dock = false
    fun on(i: Int, f: Boolean) { if (f) idx = i else if (idx == i) idx = -1 }
    /** Apps in one dock row (Settings → Dock & icons); the strip dock has one row. */
    @Volatile var cols = DOCK_COLUMNS
    val lowerRow get() = cols > 0 && idx >= cols
}

/** The dock's apps going by while a mouse's pointer rests at its left or right end ([PointerEdges]); set by the strip and the floating icons. */
internal object DockPointer {
    @Volatile var side: ((Int) -> Unit)? = null
    /** Its number of apps: the pointer resting there goes once round them, then the dock rests. */
    @Volatile var count = 0
}

@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
internal fun Dock(
    app: GlassApp, s: Float, metrics: DockMetrics, screenH: Float, radius: Int,
    expanded: Boolean, onExpanded: (Boolean) -> Unit,
    movingPkg: String?, onMoveKey: (KeyEvent) -> Boolean, firstTile: FocusRequester, heroFocus: FocusRequester,
    folderFocus: FocusRequester, tileFocus: HashMap<String, FocusRequester>, onMove: () -> Unit,
    onMenu: (AppEntry) -> Unit, onFolder: () -> Unit, onFolderMenu: () -> Unit, modifier: Modifier,
    onCover: (androidx.compose.ui.geometry.Rect) -> Unit = {},
    /** A column on the left (your own background only). */
    vertical: Boolean = false,
    /** In the middle of the screen (your own background only): no margin under it. */
    centered: Boolean = false,
    onLibrary: () -> Unit = {},
    /** The column on the left: Right opens the menu. */
    onRight: () -> Unit = {},
) {
    // (Everything in the dock is "the dock's glass": it keeps the look's colour with *Same colours everywhere* off.)
    if (!LocalDockGlass.current) {
        androidx.compose.runtime.CompositionLocalProvider(LocalDockGlass provides true) {
            Dock(app, s, metrics, screenH, radius, expanded, onExpanded, movingPkg, onMoveKey, firstTile, heroFocus, folderFocus, tileFocus, onMove,
                onMenu, onFolder, onFolderMenu, modifier, onCover, vertical, centered, onLibrary, onRight)
        }
        return
    }
    val ctx = LocalContext.current
    val settings = app.settings
    val allApps by app.apps.apps.collectAsState()
    val apps = remember(allApps, settings.dockOrder, settings.hiddenApps, settings.showMobileApps) { app.apps.ordered() }
    // null marks where the Apps folder sits.
    val showFolder = settings.showFolder
    val items: List<AppEntry?> = remember(apps, settings.folderPos, showFolder) {
        val p = settings.folderPos.let { if (it < 0 || it > apps.size) apps.size else it }
        apps.toMutableList<AppEntry?>().apply { if (showFolder) add(p, null) }
    }
    val perRow = metrics.cols
    val rows = remember(items, perRow) { items.chunked(perRow) }
    // Fewer apps than a full row: the dock wraps them (the tiles keep their size).
    val cols = if (settings.dockFit) items.size.coerceIn(1, perRow) else perRow
    val side = metrics.sideMargin + (perRow - cols) * (metrics.cellW + metrics.gap) / 2f
    // Down from the last row opens the Library.
    val edge: (androidx.compose.ui.focus.FocusDirection) -> Boolean = { d ->
        if (d == androidx.compose.ui.focus.FocusDirection.Down && settings.libraryDown) { onLibrary(); true }
        // ▶ past the dock's last app, ◀ past its first: the widgets' board, like a page to that side (EB, #73; each its
        // own switch, both off unless turned on, his word). The strip too (it goes round otherwise); not the column
        // (◀ ▶ are the page's and the menu's there).
        else if (d == androidx.compose.ui.focus.FocusDirection.Right && !vertical && settings.widgetsOn && settings.widgetsEdgeEnter && movingPkg == null) { WidgetsUi.backTo = ChannelsUi.lastPkg; WidgetsUi.open(app, side = "right"); true }
        else if (d == androidx.compose.ui.focus.FocusDirection.Left && !vertical && settings.widgetsOn && settings.widgetsEdgeEnterLeft && movingPkg == null) { WidgetsUi.backTo = ChannelsUi.lastPkg; WidgetsUi.open(app, side = "left"); true }
        else false
    }
    val tiles = settings.dockTiles && !vertical
    // The look's colour, for every shape of the dock (in its own scope: it follows the picture behind).
    SkinHost(settings, tiles)
    val strip = settings.dockStrip && !vertical && !tiles
    androidx.compose.runtime.SideEffect { DockFocus.cols = if (strip || vertical || tiles) 0 else perRow }
    if (vertical) {
        VerticalDock(app, s, metrics, screenH, radius, items, movingPkg, onMoveKey, firstTile, heroFocus, folderFocus, tileFocus, onMove,
            onMenu, onFolder, onFolderMenu, modifier.onPreviewKeyEvent { ev ->
                // Right from the column: the menu (nothing else is to its right).
                if (ev.key == Key.DirectionRight && movingPkg == null) { if (ev.type == KeyEventType.KeyDown) onRight(); true } else false
            }, edge, onExpanded)
        return
    }
    if (tiles) {
        TilesDock(app, s, metrics, radius, items, movingPkg, onMoveKey, firstTile, heroFocus, folderFocus, tileFocus, onMove,
            onMenu, onFolder, onFolderMenu,
            // (In the middle of the screen nothing reads the dock's place, so *Up* moves the row itself there.)
            modifier.padding(bottom = if (centered) 0.dp else metrics.bottomMargin.dp).offset(y = if (centered) (-settings.tilesUp * s).dp else 0.dp), edge, onExpanded, onCover)
        return
    }
    if (strip) {
        StripDock(app, s, metrics, radius, items, movingPkg, onMoveKey, firstTile, heroFocus, folderFocus, tileFocus, onMove,
            onMenu, onFolder, onFolderMenu, modifier.padding(bottom = if (centered) 0.dp else metrics.bottomMargin.dp), edge, onExpanded, onCover)
        return
    }
    // Move mode: a moved tile is laid out again in its new slot and loses focus, which then fell to the
    // carousel. Keep focus on the app being moved after every step.
    LaunchedEffect(items, movingPkg) {
        val p = movingPkg ?: return@LaunchedEffect
        delay(30)
        runCatching { (if (p == FOLDER) folderFocus else tileFocus[p])?.requestFocus() }
    }
    val fullH = metrics.padTop + rows.size * metrics.cellH + (rows.size - 1).coerceAtLeast(0) * metrics.gap + metrics.padBottom + 8 * s
    val expandedH = minOf(fullH, screenH * 0.72f).coerceAtLeast(metrics.collapsedH)
    val targetH = if (expanded) expandedH else metrics.collapsedH
    val hState = animateDpAsState(targetH.dp, tween(170, easing = androidx.compose.animation.core.CubicBezierEasing(0.2f, 0f, 0f, 1f)), label = "dockH")
    // While the dock grows or shrinks its glass is flat (no off-screen layer resized every frame).
    // The height is applied in the layout phase, so the dock is not recomposed on every animation frame.
    val still by remember(targetH) { androidx.compose.runtime.derivedStateOf { kotlin.math.abs(hState.value.value - targetH) < 0.5f } }
    val scroll = rememberScrollState()
    LaunchedEffect(expanded) { if (!expanded) scroll.animateScrollTo(0) }

    DockGlass(
        off = settings.dockGlassOff,
        modifier = modifier.padding(horizontal = side.dp).padding(bottom = if (centered) 0.dp else metrics.bottomMargin.dp).fillMaxWidth().pointerBlock().layout { m, c ->
            val px = hState.value.roundToPx()
            val p = m.measure(c.copy(minHeight = px, maxHeight = px))
            layout(p.width, px) { p.place(0, 0) }
        }.onGloballyPositioned { c -> onCover(if (still && expanded && settings.dockStyle != "amoled" && settings.dockStyle != "bow") c.boundsInRoot() else androidx.compose.ui.geometry.Rect.Zero) },
        radius = (radius * s).dp,
        style = settings.dockStyle,
        // The rims stay on while the dock opens: switching them off for the move made them blink.
        refract = true,
        cache = still || DebugHide.intValue and 131072 != 0,
    ) {
        // Plain rows instead of a lazy grid: about twenty apps, and focus moves in and out predictably.
        // When every row fits in the open dock nothing scrolls: scrolling to the second row while the dock was
        // still growing pushed the first row out and back (a jump at every open).
        val fits = fullH <= expandedH + 1f
        // Panes stay until the page has cleared again after closing: switching back to glass then happens once
        // everything has stopped moving (it made the first frame of the close slow).
        val genv = rememberGlassStatic()
        val veilUp by remember(genv.veil) { androidx.compose.runtime.derivedStateOf { (genv.veil?.value ?: 0f) > 0.02f } }
        androidx.compose.runtime.CompositionLocalProvider(
            androidx.compose.foundation.gestures.LocalBringIntoViewSpec provides (if (fits) NoScroll else androidx.compose.foundation.gestures.LocalBringIntoViewSpec.current),
            LocalDockOpen provides (expanded || veilUp),
        ) {
        // With no icon selected nothing in the row changes: it is kept as one ready picture. Drawn piece by piece in
        // every frame while the page behind moved (six icons, their plates and rims), the row cost the graphics chip
        // 4 ms of a slide's 21 ms a frame; the slide ran at 30 frames a second because of it.
        var rowFocused by remember { mutableStateOf(false) }
        Column(
            Modifier.fillMaxWidth().onFocusChanged { rowFocused = it.hasFocus }.graphicsLayer {
                alpha = if (DebugHide.intValue and 65536 != 0) 0f else 1f
                if (!rowFocused && still && movingPkg == null) compositingStrategy = androidx.compose.ui.graphics.CompositingStrategy.Offscreen
            }.verticalScroll(scroll)
                .padding(start = metrics.padH.dp, end = metrics.padH.dp, top = metrics.padTop.dp, bottom = metrics.padBottom.dp),
            verticalArrangement = Arrangement.spacedBy(metrics.gap.dp),
        ) {
            rows.forEachIndexed { r, row ->
                // (Every row: Down is an edge of the last row only (gridEdges); Right the end of any row (the board).)
                androidx.compose.runtime.CompositionLocalProvider(LocalEdge provides edge) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(metrics.gap.dp)) {
                    row.forEachIndexed { c, e ->
                        val idx = r * perRow + c
                        val edges = gridEdges(c, row.size, r, rows.size, allowUp = true)
                        val base = Modifier.weight(1f)
                            .then(if (idx == 0) Modifier.focusRequester(firstTile) else Modifier)
                            .then(if (r == 0) Modifier.focusProperties { up = if (ChannelsUi.showing) ChannelsUi.entry else if (MusicUi.appsVisible.value && e?.pkg == MusicUi.DOCK_PKG) MusicUi.appsEntry else if (InputsUi.page.value && e?.pkg == com.glasslauncher.tv.data.Inputs.DOCK_PKG) InputsUi.entry else if (WidgetsUi.rowPage.value && (e?.pkg == WidgetsUi.DOCK_PKG || WidgetsUi.always(settings, e?.pkg))) WidgetsUi.rowEntry else if (SearchUi.page.value && e?.pkg == SearchUi.DOCK_PKG) SearchUi.entry else heroFocus } else Modifier)
                        if (e == null) {
                            key(FOLDER) {
                                FolderTile(
                                    app, s, radius, moving = movingPkg == FOLDER,
                                    modifier = base.focusRequester(folderFocus).onGloballyPositioned { PopAnchors.tiles[FOLDER] = it.boundsInRoot() },
                                    onFocus = { f -> DockFocus.on(idx, f); if (f) { if (r > 0 || !Touch.byPointer()) onExpanded(r > 0); onMove(); ChannelsUi.lastPkg = FOLDER } },
                                    onMoveKey = onMoveKey, onClick = onFolder, onLong = onFolderMenu, edges = edges,
                                )
                            }
                        } else key(e.pkg) {
                            // A selected app taken off the dock (uninstalled): the selection leaves it (its player stayed).
                            androidx.compose.runtime.DisposableEffect(e.pkg) { onDispose { if (ChannelsUi.dockPkg.value == e.pkg) ChannelsUi.dockPkg.value = null } }
                            DockTile(
                                entry = e, app = app, s = s, radius = radius, moving = movingPkg == e.pkg,
                                modifier = base.focusRequester(tileFocus.requester(e.pkg))
                                    .onGloballyPositioned { PopAnchors.tiles[e.pkg] = it.boundsInRoot() },
                                onFocus = { f ->
                                    // (The pointer on the first row of the open dock leaves it open: folded, the row went from under it.)
                                    DockFocus.on(idx, f); if (f) { if (r > 0 || !Touch.byPointer()) onExpanded(r > 0); onMove(); ChannelsUi.back = null }
                                    // Channels: the app selected in the first row (its rows take the carousel's place).
                                    if (f) ChannelsUi.lastPkg = e.pkg
                                    if (f && r == 0) ChannelsUi.dockPkg.value = e.pkg else if (ChannelsUi.dockPkg.value == e.pkg) ChannelsUi.dockPkg.value = null
                                },
                                onMoveKey = onMoveKey,
                                onClick = { com.glasslauncher.tv.ui.AppLock.open(app, ctx, e) },
                                onLong = { onMenu(e) }, edges = edges,
                            )
                        }
                    }
                    repeat(cols - row.size) { Spacer(Modifier.weight(1f)) }
                }
                }
            }
        }
        }
    }
}

/** The dock as a column on the left of the screen (your own background only): every app, scrolling. */
@Composable
private fun VerticalDock(
    app: GlassApp, s: Float, metrics: DockMetrics, screenH: Float, radius: Int, items: List<AppEntry?>,
    movingPkg: String?, onMoveKey: (KeyEvent) -> Boolean, firstTile: FocusRequester, heroFocus: FocusRequester,
    folderFocus: FocusRequester, tileFocus: HashMap<String, FocusRequester>, onMove: () -> Unit,
    onMenu: (AppEntry) -> Unit, onFolder: () -> Unit, onFolderMenu: () -> Unit, modifier: Modifier,
    edge: (androidx.compose.ui.focus.FocusDirection) -> Boolean,
    onExpanded: (Boolean) -> Unit,
) {
    val ctx = LocalContext.current
    val cellW = metrics.cellW * 0.9f
    val cellH = cellW / 1.6f
    val fullH = metrics.padTop + items.size * cellH + (items.size - 1).coerceAtLeast(0) * metrics.gap + metrics.padBottom + 8 * s
    val h = minOf(fullH, screenH * 0.84f)
    DockGlass(
        off = app.settings.dockGlassOff,
        modifier = modifier.padding(start = (28 * s).dp).width((cellW + 2 * metrics.padH).dp).height(h.dp).pointerBlock(),
        radius = (radius * s).dp, style = app.settings.dockStyle, refract = true, cache = true,
    ) {
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState())
                .padding(start = metrics.padH.dp, end = metrics.padH.dp, top = metrics.padTop.dp, bottom = metrics.padBottom.dp),
            verticalArrangement = Arrangement.spacedBy(metrics.gap.dp),
        ) {
            items.forEachIndexed { i, e ->
                val last = i == items.lastIndex
                val edges = buildSet {
                    add(androidx.compose.ui.focus.FocusDirection.Left); add(androidx.compose.ui.focus.FocusDirection.Right)
                    if (last) add(androidx.compose.ui.focus.FocusDirection.Down)
                }
                val base = Modifier.fillMaxWidth()
                    .then(if (i == 0) Modifier.focusRequester(firstTile).focusProperties { up = heroFocus } else Modifier)
                androidx.compose.runtime.CompositionLocalProvider(LocalEdge provides (if (last) edge else { _ -> false })) {
                    if (e == null) key(FOLDER) {
                        FolderTile(app, s, radius, moving = movingPkg == FOLDER, modifier = base.focusRequester(folderFocus).onGloballyPositioned { PopAnchors.tiles[FOLDER] = it.boundsInRoot() },
                            onFocus = { f -> if (f) { onExpanded(false); onMove() } }, onMoveKey = onMoveKey, onClick = onFolder, onLong = onFolderMenu, edges = edges)
                    } else key(e.pkg) {
                        DockTile(entry = e, app = app, s = s, radius = radius, moving = movingPkg == e.pkg,
                            modifier = base.focusRequester(tileFocus.requester(e.pkg))
                                    .onGloballyPositioned { PopAnchors.tiles[e.pkg] = it.boundsInRoot() },
                            onFocus = { f -> if (f) { onExpanded(false); onMove() } }, onMoveKey = onMoveKey,
                            onClick = { com.glasslauncher.tv.ui.AppLock.open(app, ctx, e) },
                            onLong = { onMenu(e) }, edges = edges)
                    }
                }
            }
        }
    }
}

/** The dock's glass, or nothing behind the icons (Settings → Dock & icons → Dock glass off). */
@Composable
private fun DockGlass(off: Boolean, modifier: Modifier, radius: Dp, style: String, refract: Boolean, cache: Boolean, content: @Composable BoxScope.() -> Unit) {
    // What the icons sit on: clear glass (or the page itself) shows the same sharp picture a clear icon would.
    androidx.compose.runtime.CompositionLocalProvider(LocalClearBehind provides (off || style.startsWith("water"))) {
        if (off) Box(modifier, content = content)
        else GlassPanel(modifier = modifier, radius = radius, style = style, refract = refract, cache = cache, content = content)
    }
}

/**
 * The dock as one strip from edge to edge: every app in one row, the selected one stays in the middle and the strip
 * moves under it.
 */
@Composable
private fun StripDock(
    app: GlassApp, s: Float, metrics: DockMetrics, radius: Int, items: List<AppEntry?>,
    movingPkg: String?, onMoveKey: (KeyEvent) -> Boolean, firstTile: FocusRequester, heroFocus: FocusRequester,
    folderFocus: FocusRequester, tileFocus: HashMap<String, FocusRequester>, onMove: () -> Unit,
    onMenu: (AppEntry) -> Unit, onFolder: () -> Unit, onFolderMenu: () -> Unit, modifier: Modifier,
    edge: (androidx.compose.ui.focus.FocusDirection) -> Boolean,
    onExpanded: (Boolean) -> Unit,
    onCover: (androidx.compose.ui.geometry.Rect) -> Unit,
) {
    val ctx = LocalContext.current
    val settings = app.settings
    val n = items.size.coerceAtLeast(1)
    // The selected app always in the middle, the others on both sides, all the way round: past the last app comes
    // the first again (with the first selected the left side was empty).
    // [pos] counts every step (it doesn't wrap), so the strip always slides the short way.
    // The selection is kept as the app itself (its key), never as its place in the list: when the list changes
    // (an app hidden, shown, installed, removed, moved) its place is looked up again, so it stays in the middle. Kept
    // as a place, the strip went on centring whatever app now stood there, and its count of steps, taken round a
    // list of another length, pointed somewhere else again: the selected app ended up off to one side until the
    // dock was built again (the Apps folder opened and closed).
    val keys = remember(items) { items.map { it?.pkg ?: FOLDER } }
    var selKey by remember { mutableStateOf(keys.firstOrNull()) }
    // The app in the middle: the selected one, except for a mouse's pointer, which selects what it rests on while the
    // strip stays where it is (slid to the middle, the app pointed at went from under the pointer, another came under
    // it and was selected, and so on). The remote's next arrow brings the selection to the middle again.
    var midKey by remember { mutableStateOf(keys.firstOrNull()) }
    val lastSel = remember { intArrayOf(0, 0) }
    // (Its app gone from the list: the one that took its place.)
    val sel = keys.indexOf(selKey).let { if (it >= 0) it else lastSel[0].coerceIn(0, n - 1) }
    val mid = keys.indexOf(midKey).let { if (it >= 0) it else lastSel[1].coerceIn(0, n - 1) }
    lastSel[0] = sel; lastSel[1] = mid
    androidx.compose.runtime.SideEffect { if (selKey !in keys) selKey = keys.getOrNull(sel); if (midKey !in keys) midKey = keys.getOrNull(mid) }
    // [pos] counts every step and [shift] follows it: what is left between them is how far the strip still has to
    // slide. Places are counted from the app in the middle, so only that difference matters.
    var pos by remember { mutableIntStateOf(0) }
    val shift by animateFloatAsState(pos.toFloat(), spring(0.9f, 420f), label = "stripShift")
    val step = metrics.cellW + metrics.gap
    // Only whole apps on screen, as many on the left as on the right (an odd number that fits): the ones further
    // out fade as they slide past the edge (a sliver of an app showed at one side, and one side had one more).
    val fit = run {
        var k = ((metrics.screenW - 2 * 24 * s + metrics.gap) / step).toInt().coerceAtLeast(1)
        if (k % 2 == 0) k--
        k.coerceAtLeast(1)
    }
    val halfOn = if (n > fit) (fit - 1) / 2f else Float.MAX_VALUE
    val focus = remember(items) { items.map { e -> if (e == null) folderFocus else tileFocus.requester(e.pkg) } }
    val onSel: (Int) -> Unit = { i ->
        if (!Touch.byPointer() && (i != mid || keys.getOrNull(i) != midKey)) {
            // The shortest way round from the one in the middle.
            var d = (i - mid) % n; if (d > n / 2) d -= n; if (d < -(n - 1) / 2) d += n
            pos += d; midKey = keys.getOrNull(i)
        }
        selKey = keys.getOrNull(i)
    }
    // The pointer resting at the strip's left or right end: the strip moves on by one, and the app at that end (beside
    // the pointer) is the selected one. Only with more apps than the strip shows.
    val edgeStep by androidx.compose.runtime.rememberUpdatedState { dir: Int ->
        if (n > fit) {
            val m = ((mid + dir) % n + n) % n
            pos += dir; midKey = keys.getOrNull(m)
            val t = ((m + dir * ((fit - 1) / 2)) % n + n) % n
            Touch.pointerFocusAt = android.os.SystemClock.uptimeMillis()
            runCatching { focus[t].requestFocus() }
        }
    }
    androidx.compose.runtime.DisposableEffect(Unit) {
        val step: (Int) -> Unit = { d -> edgeStep(d) }
        DockPointer.side = step
        onDispose { if (DockPointer.side === step) { DockPointer.side = null; DockPointer.count = 0 } }
    }
    // (With more apps than it shows: else nothing moves at its ends.)
    androidx.compose.runtime.SideEffect { if (DockPointer.side != null) DockPointer.count = if (n > fit) n else 0 }
    LaunchedEffect(items, movingPkg) {
        val p = movingPkg ?: return@LaunchedEffect
        delay(30)
        runCatching { (if (p == FOLDER) folderFocus else tileFocus[p])?.requestFocus() }
    }
    LaunchedEffect(Unit) { onCover(androidx.compose.ui.geometry.Rect.Zero) }
    DockGlass(
        off = settings.dockGlassOff,
        modifier = modifier.fillMaxWidth().height(metrics.collapsedH.dp).pointerBlock(),
        // (The rims bend the picture like the other docks' do. It was off from the day the strip was made, with no
        // cost measured; a slide costs the same with it on.)
        radius = 0.dp, style = settings.dockStyle, refract = true, cache = true,
    ) {
        Box(Modifier.fillMaxSize().padding(top = metrics.padTop.dp, bottom = metrics.padBottom.dp)) {
            items.forEachIndexed { i, e ->
                // Where this app sits from the middle, in steps (between -n/2 and n/2: the far ones go round).
                fun place(): Float {
                    var d = (i - mid + (pos - shift)) % n
                    if (d < -n / 2f) d += n
                    if (d >= n / 2f) d -= n
                    return d
                }
                // (▶ on the last app and ◀ on the first open the widgets' board with their switches on (EB, #73: "from the
                // end of the dock on both sides"); the strip doesn't go round at that end then. Off, as from the start: round.)
                val edges = buildSet {
                    add(androidx.compose.ui.focus.FocusDirection.Down)
                    if (i == items.lastIndex && settings.widgetsOn && settings.widgetsEdgeEnter) add(androidx.compose.ui.focus.FocusDirection.Right)
                    if (i == 0 && settings.widgetsOn && settings.widgetsEdgeEnterLeft) add(androidx.compose.ui.focus.FocusDirection.Left)
                }
                val base = Modifier.width(metrics.cellW.dp).fillMaxHeight()
                    .offset { androidx.compose.ui.unit.IntOffset(((metrics.screenW / 2f - metrics.cellW / 2f + place() * step) * density).toInt(), 0) }
                    .graphicsLayer { alpha = (halfOn + 1f - kotlin.math.abs(place())).coerceIn(0f, 1f) }
                    // (Faded out past the screen's edge: the pointer goes past it.)
                    .pointerOff { kotlin.math.abs(place()) > halfOn + 0.5f }
                    .then(if (i == 0) Modifier.focusRequester(firstTile) else Modifier)
                    .focusProperties {
                        left = focus[(i - 1 + n) % n]; right = focus[(i + 1) % n]
                        up = if (ChannelsUi.showing) ChannelsUi.entry else if (MusicUi.appsVisible.value && e?.pkg == MusicUi.DOCK_PKG) MusicUi.appsEntry else if (InputsUi.page.value && e?.pkg == com.glasslauncher.tv.data.Inputs.DOCK_PKG) InputsUi.entry else if (WidgetsUi.rowPage.value && (e?.pkg == WidgetsUi.DOCK_PKG || WidgetsUi.always(settings, e?.pkg))) WidgetsUi.rowEntry else if (SearchUi.page.value && e?.pkg == SearchUi.DOCK_PKG) SearchUi.entry else heroFocus
                    }
                androidx.compose.runtime.CompositionLocalProvider(LocalEdge provides edge) {
                    if (e == null) key(FOLDER) {
                        FolderTile(app, s, radius, moving = movingPkg == FOLDER, modifier = base.focusRequester(folderFocus).onGloballyPositioned { PopAnchors.tiles[FOLDER] = it.boundsInRoot() },
                            onFocus = { f -> DockFocus.on(i, f); if (f) { onSel(i); onExpanded(false); onMove() } }, onMoveKey = onMoveKey, onClick = onFolder, onLong = onFolderMenu, edges = edges)
                    } else key(e.pkg) {
                        androidx.compose.runtime.DisposableEffect(e.pkg) { onDispose { if (ChannelsUi.dockPkg.value == e.pkg) ChannelsUi.dockPkg.value = null } }
                        DockTile(entry = e, app = app, s = s, radius = radius, moving = movingPkg == e.pkg,
                            modifier = base.focusRequester(focus[i])
                                .onGloballyPositioned { PopAnchors.tiles[e.pkg] = it.boundsInRoot() },
                            onFocus = { f ->
                                DockFocus.on(i, f); if (f) { onSel(i); onExpanded(false); onMove(); ChannelsUi.back = null }
                                if (f) ChannelsUi.lastPkg = e.pkg
                                if (f) ChannelsUi.dockPkg.value = e.pkg else if (ChannelsUi.dockPkg.value == e.pkg) ChannelsUi.dockPkg.value = null
                            },
                            onMoveKey = onMoveKey,
                            onClick = { com.glasslauncher.tv.ui.AppLock.open(app, ctx, e) },
                            onLong = { onMenu(e) }, edges = edges)
                    }
                }
            }
        }
    }
}

/**
 * The look's one colour, worked out in one place for every shape of the dock: the colour chosen, or the colour of what
 * is behind (the title's picture, your background, the video, a song's artwork on the player's page; a video's every
 * four seconds), fading from one to the next. It goes through all the glass ([GlassTint]); with *Same colours
 * everywhere*, *Large clock in this colour* and *Top bar in this colour* the buttons, the clock and the top bar take
 * it ([TileSkin]). It was the floating icons' own: with another dock none of it showed (EB's ask, #55).
 */
@Composable
private fun SkinHost(settings: com.glasslauncher.tv.data.Settings, tiles: Boolean) {
    val name = settings.skinColor
    val auto = name == TileColors.AUTO
    val behind = remember { mutableStateOf(Color(0xFF202024)) }
    // Following the picture behind: the colour goes from the last title's to the next one's **with the page's own
    // crossfade** (the same progress the glass reads, [GlassEnv.mix]), so it changes with the title, never after it,
    // and a quick run through the titles is one even change (his ask: it was worked out after each picture came and
    // then faded over 0.7 s on its own clock, late and restless).
    var paged: Color? = null
    if (auto) {
        // (The page's picture is only read here, with this choice: read always, this was composed again at every slide.)
        val env = LocalGlassEnv.current
        val still = env.ignoreVideo || !VideoFrames.showing.value
        // (While the screensaver shows on the home screen the colour stays as it was: it went from video to video
        // with it, the island and the clock changing colour all the while. His ask.)
        val saver = com.glasslauncher.tv.saver.HomeSaver.state.value != 0
        if (still && !saver) {
            val cur = remember(env.bmp) { TileColors.ofPicture(env.bmp) }
            val prev = remember(env.prevBmp) { TileColors.ofPicture(env.prevBmp) }
            // (On a weak TV (Lite / Performance) the colour changes once per slide, not with every frame of it: reading
            // the slide's progress here drew every icon again in each frame, #96 #97: a 1.4 GB TV whose drawing waited 5 s.)
            val m = if (settings.lean) 1f else env.mix?.value ?: 1f
            paged = if (cur == null) null else if (prev != null && m < 0.999f) androidx.compose.ui.graphics.lerp(prev, cur, m) else cur
            if (cur != null) androidx.compose.runtime.SideEffect { behind.value = cur }
        }
        LaunchedEffect(still, saver) {
            while (!still && !saver) {
                // (Whichever copy of the video is being made: with see-through glass only the small sharp one is.)
                val c = if (VideoFrames.showing.value) kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) { TileColors.ofPicture(VideoFrames.soft.value ?: VideoFrames.sharp.value) } else null
                // (Only a change that can be seen: each one repaints every plate for the length of its fade.)
                val o = behind.value
                if (c != null && kotlin.math.abs(c.red - o.red) + kotlin.math.abs(c.green - o.green) + kotlin.math.abs(c.blue - o.blue) > 0.06f) behind.value = c
                delay(if (c == null) 700 else 4000)
            }
        }
    }
    val chosen = TileColors.solid(name)
    val has = auto || chosen != null
    // (No 0.7 s fade on a weak TV: every icon drawn again in each frame of it.)
    val eased by androidx.compose.animation.animateColorAsState(if (auto) behind.value else chosen ?: Color.Black, if (settings.lean) androidx.compose.animation.core.snap() else tween(700), label = "skinColour")
    val base = paged ?: eased
    val a = settings.skinAlpha
    // (Plain plates: the panels and cards take the colour flat with *Same colours everywhere*; else they keep their glass,
    // which carries the colour already, and only the buttons and the clock take it.)
    val plain = tiles && settings.skinPlain
    val everywhere = settings.tilesEverywhere; val clock = settings.tilesClock; val bar = settings.tilesTopBar
    val fl = settings.focusLook
    val sheen = tiles && settings.tilesSheen && settings.tilesSheenAmount > 0f && settings.tilesShape != "logo"
    val sheenK = settings.tilesSheenAmount
    androidx.compose.runtime.SideEffect {
        GlassTint.hosted = true
        val gt = if (has) base.copy(alpha = a.coerceAtMost(0.8f)) else Color.Transparent
        if (GlassTint.color.value != gt) GlassTint.color.value = gt
        val c = if (has) base.copy(alpha = a) else null
        if (TileSkin.colour.value != c) TileSkin.colour.value = c
        TileSkin.deepen = fl != "rim" && fl != "rimIcon"; TileSkin.rimIcon = fl == "rimIcon"; TileSkin.sheen = sheen; TileSkin.sheenK = sheenK
        TileSkin.glass = !plain
        val wb = settings.waterBlur && settings.waterLook
        if (GlassLook.waterBlur.value != wb) GlassLook.waterBlur.value = wb
        // (Only where glass can bend at all, Android 13+, and not on a light TV: below 13 every icon drew a whole glass
        // surface for nothing; on a weak TV each one costs a slide's frame.)
        val ir = settings.iconRefract && android.os.Build.VERSION.SDK_INT >= 33 && !settings.lean
        if (GlassLook.iconRefract.value != ir) GlassLook.iconRefract.value = ir
        if (GlassTint.everywhere.value != everywhere) GlassTint.everywhere.value = everywhere
        val ink = when (settings.focusInk) { "black" -> Color(0xFF111114); 
            // (A little darker than the colour on the dock's glass, so the icon is seen on it.)
            // (A logo alone has no glass behind it to be darker than: there a dark colour is lifted instead, or the
            // logos were lost on the picture: seen on the Streamer with the colour following a dark video.)
            "colour" -> if (!has) null else if (tiles && settings.tilesShape == "logo") base.copy(alpha = 1f).let { c -> if (c.luminance() < 0.35f) androidx.compose.ui.graphics.lerp(c, Color.White, 0.6f) else c }
                else androidx.compose.ui.graphics.lerp(base.copy(alpha = 1f), Color.Black, 0.4f)
            else -> null }
        if (TileSkin.restInk.value != ink) TileSkin.restInk.value = ink
        val shadow = ink != null && settings.focusInk == "colour"
        if (TileSkin.restShadow.value != shadow) TileSkin.restShadow.value = shadow
        // (Plain plates with no colour are black: that black is the skin.)
        val skin = c ?: if (plain) Color.Black.copy(alpha = a) else null
        val p = skin.takeIf { everywhere }
        if (TileSkin.plate.value != p) TileSkin.plate.value = p
        val rest = (if (!bar) null else if (auto) behind.value else chosen ?: if (plain) Color.Black else null)?.copy(alpha = 1f)
        if (TileSkin.still.value != rest) TileSkin.still.value = rest
        val k = skin.takeIf { clock }
        if (TileSkin.clock.value != k) TileSkin.clock.value = k
    }
    androidx.compose.runtime.DisposableEffect(Unit) { onDispose { GlassTint.hosted = false; TileSkin.plate.value = null; TileSkin.clock.value = null; TileSkin.still.value = null } }
}

/**
 * The dock as square icons with no dock (*Square icons, no dock*; his ask, from another launcher's look): one row of
 * nearly square tiles, each on its own plate of a colour of his choice, nothing behind them. As many as *Apps in a
 * row* says stand whole between the side margins; with more apps the row moves a tile at a time when the selection
 * reaches its end, and a tile fades as it passes the edge (never half a tile at rest).
 */
@Composable
private fun TilesDock(
    app: GlassApp, s: Float, metrics: DockMetrics, radius: Int, items: List<AppEntry?>,
    movingPkg: String?, onMoveKey: (KeyEvent) -> Boolean, firstTile: FocusRequester, heroFocus: FocusRequester,
    folderFocus: FocusRequester, tileFocus: HashMap<String, FocusRequester>, onMove: () -> Unit,
    onMenu: (AppEntry) -> Unit, onFolder: () -> Unit, onFolderMenu: () -> Unit, modifier: Modifier,
    edge: (androidx.compose.ui.focus.FocusDirection) -> Boolean,
    onExpanded: (Boolean) -> Unit,
    onCover: (androidx.compose.ui.geometry.Rect) -> Unit,
) {
    val ctx = LocalContext.current
    val settings = app.settings
    val n = items.size.coerceAtLeast(1)
    // *As many as fit* (on): smaller or round icons leave room in the row, and it takes more of them, up to the margins.
    // When one more icon nearly fits, the room between the icons gives way for it (down to a sliver): his ask, the
    // row had room left at its ends that no whole icon filled.
    val wide = metrics.screenW - 2 * TILES_MARGIN * s
    val least = minOf(metrics.gap, 3 * s)
    val room = ((wide + metrics.gap) / (metrics.cellW + metrics.gap)).toInt().coerceAtLeast(1)
    val squeezed = ((wide + least) / (metrics.cellW + least)).toInt().coerceAtLeast(1)
    val most = minOf(n, if (settings.tilesFillRow) squeezed else minOf(metrics.cols, room))
    val gap = if (most > 1) minOf(metrics.gap, (wide - most * metrics.cellW) / (most - 1)).coerceAtLeast(0f) else metrics.gap
    val step = metrics.cellW + gap
    val rowW = most * metrics.cellW + (most - 1) * gap
    // Where the row starts: in the middle with *Dock fits its apps* (fewer apps than a row, or smaller icons), else from
    // the left margin; then *Sideways*. Never past the screen: the start stays on it, and only the icons that stand
    // whole on the screen from there count as in view, so the selection can't go where it isn't seen (moved to the
    // right, the row shows fewer icons and moves sooner).
    val edgeL = TILES_EDGE * s; val edgeR = metrics.screenW - TILES_EDGE * s
    val x0 = ((if (settings.dockFit) (metrics.screenW - rowW) / 2f else TILES_MARGIN * s) + settings.tilesSide * s).coerceIn(edgeL, (edgeR - metrics.cellW).coerceAtLeast(edgeL))
    val fit = minOf(most, ((edgeR - x0 + gap) / step).toInt()).coerceAtLeast(1)
    // The first tile in view. The selection is followed as the app itself, like the strip: after the list changes (an
    // app hidden, moved, removed) the row is where the selected app is, not where its old place was.
    val keys = remember(items) { items.map { it?.pkg ?: FOLDER } }
    var selKey by remember { mutableStateOf<String?>(null) }
    var first by remember { mutableIntStateOf(0) }
    val want = run {
        val i = keys.indexOf(selKey)
        (if (i < 0) first else if (i < first) i else if (i > first + fit - 1) i - fit + 1 else first).coerceIn(0, (n - fit).coerceAtLeast(0))
    }
    androidx.compose.runtime.SideEffect { if (first != want) first = want }
    val shift by animateFloatAsState(want.toFloat(), tween(220, easing = androidx.compose.animation.core.FastOutSlowInEasing), label = "tilesShift")
    val focus = remember(items) { items.map { e -> if (e == null) folderFocus else tileFocus.requester(e.pkg) } }
    // The pointer resting at the row's left or right end: the selection goes to the last icon in view on that side, then on
    // past it one at a time, the row moving with it.
    val edgeStep by androidx.compose.runtime.rememberUpdatedState { dir: Int ->
        val i = keys.indexOf(selKey)
        val end = if (dir > 0) first + fit - 1 else first
        val t = if (i < 0) end else if (dir > 0) (if (i < end) end else i + 1) else (if (i > end) end else i - 1)
        if (t in 0 until n) { Touch.pointerFocusAt = android.os.SystemClock.uptimeMillis(); runCatching { focus[t].requestFocus() } }
    }
    androidx.compose.runtime.DisposableEffect(Unit) {
        val step: (Int) -> Unit = { d -> edgeStep(d) }
        DockPointer.side = step
        onDispose { if (DockPointer.side === step) { DockPointer.side = null; DockPointer.count = 0 } }
    }
    // (With more apps than it shows: else nothing moves at its ends.)
    androidx.compose.runtime.SideEffect { if (DockPointer.side != null) DockPointer.count = if (n > fit) n else 0 }
    LaunchedEffect(items, movingPkg) {
        val p = movingPkg ?: return@LaunchedEffect
        delay(30)
        runCatching { (if (p == FOLDER) folderFocus else tileFocus[p])?.requestFocus() }
    }
    LaunchedEffect(Unit) { onCover(androidx.compose.ui.geometry.Rect.Zero) }
    // The plates: plain ones in the look's colour (black with none), or the theme's own with the colour through their glass.
    val colour = TileSkin.colour.value
    val plain = settings.skinPlain
    val plate = if (plain) colour ?: Color.Black.copy(alpha = settings.skinAlpha) else null
    val fl = settings.focusLook
    val look = remember(plate, metrics, settings.tilesFill, settings.tilesShape, fl, settings.tilesSize, settings.tilesSheen, settings.tilesSheenAmount, settings.tilesGlowAmount) {
        TileLook(plate, metrics.ratio, settings.tilesFill, settings.tilesShape, if (settings.tilesShape == "round") (metrics.tileH / 2f).dp else null,
            fl != "rim" && fl != "rimIcon", fl == "rimIcon", settings.tilesSize,
            settings.tilesSheen && settings.tilesSheenAmount > 0f && settings.tilesShape != "logo", settings.tilesSheenAmount, settings.tilesGlowAmount)
    }
    // *Dock glass behind them* (his ask): the dock's own glass, in its style and with the look's colour, as a band round the
    // icons in view; it stands still while the row moves under it (the icons past its ends fade, as without it).
    val panel = settings.tilesPanel && !settings.dockGlassOff
    // (The page itself is under the icons: a clear plate, *With the theme*, draws only its tint, as with Dock glass off.
    // On the band: what's under them is that glass, clear or frosted, as on the dock; and the band carries the colour.)
    androidx.compose.runtime.CompositionLocalProvider(LocalClearBehind provides (!panel || settings.dockStyle.startsWith("water")), LocalTileLook provides look,
        LocalOnGlass provides (panel && settings.dockStyle != "amoled" && settings.dockStyle != "bow")) {
        Box(modifier.fillMaxWidth().height(metrics.collapsedH.dp)) {
            if (panel) {
                val pad = 12 * s
                val shown = minOf(fit, n)
                val bandW = shown * metrics.cellW + (shown - 1) * gap + 2 * pad
                GlassPanel(
                    modifier = Modifier.offset { androidx.compose.ui.unit.IntOffset(((x0 - pad) * density).roundToInt(), 0) }.width(bandW.dp).fillMaxHeight().pointerBlock(),
                    // (Round icons: a capsule round them; others: their corners plus the band's margin, so the curves run together.)
                    radius = if (settings.squareCorners) 0.dp else if (settings.tilesShape == "round") (metrics.collapsedH / 2f).dp
                        else if (radius <= 0) 0.dp else ((radius + 12) * s).dp, style = settings.dockStyle, refract = true, cache = true,
                ) {}
            }
            Box(Modifier.fillMaxSize().pointerBlock().padding(top = metrics.padTop.dp, bottom = metrics.padBottom.dp)) {
                items.forEachIndexed { i, e ->
                    // How far outside the whole tiles in view this one is, in tiles (0: in view).
                    fun out(): Float { val d = i - shift; return maxOf(-d, d - (fit - 1), 0f) }
                    val edges = buildSet {
                        add(androidx.compose.ui.focus.FocusDirection.Down)
                        if (i == 0) add(androidx.compose.ui.focus.FocusDirection.Left)
                        if (i == items.lastIndex) add(androidx.compose.ui.focus.FocusDirection.Right)
                    }
                    val base = Modifier.width(metrics.cellW.dp)
                        .offset { androidx.compose.ui.unit.IntOffset(((x0 + (i - shift) * step) * density).roundToInt(), 0) }
                        // (Its opacity goes into each of its draws, with no picture of the tile made first: such a picture is as big as the
                        // tile, and the glow round a selected tile coming in from the edge was cut to a square until the row rested.)
                        .graphicsLayer { alpha = (1f - out()).coerceIn(0f, 1f); compositingStrategy = androidx.compose.ui.graphics.CompositingStrategy.ModulateAlpha }
                        .pointerOff { out() > 0.5f }
                        .then(if (i == 0) Modifier.focusRequester(firstTile) else Modifier)
                        .focusProperties {
                            left = if (i > 0) focus[i - 1] else FocusRequester.Cancel
                            right = if (i < items.lastIndex) focus[i + 1] else FocusRequester.Cancel
                            up = if (ChannelsUi.showing) ChannelsUi.entry else if (MusicUi.appsVisible.value && e?.pkg == MusicUi.DOCK_PKG) MusicUi.appsEntry else if (InputsUi.page.value && e?.pkg == com.glasslauncher.tv.data.Inputs.DOCK_PKG) InputsUi.entry else if (WidgetsUi.rowPage.value && (e?.pkg == WidgetsUi.DOCK_PKG || WidgetsUi.always(settings, e?.pkg))) WidgetsUi.rowEntry else if (SearchUi.page.value && e?.pkg == SearchUi.DOCK_PKG) SearchUi.entry else heroFocus
                        }
                    androidx.compose.runtime.CompositionLocalProvider(LocalEdge provides edge) {
                        if (e == null) key(FOLDER) {
                            FolderTile(app, s, radius, moving = movingPkg == FOLDER, modifier = base.focusRequester(folderFocus).onGloballyPositioned { PopAnchors.tiles[FOLDER] = it.boundsInRoot() },
                                onFocus = { f -> DockFocus.on(i, f); if (f) { selKey = FOLDER; onExpanded(false); onMove(); ChannelsUi.lastPkg = FOLDER } }, onMoveKey = onMoveKey, onClick = onFolder, onLong = onFolderMenu, edges = edges)
                        } else key(e.pkg) {
                            androidx.compose.runtime.DisposableEffect(e.pkg) { onDispose { if (ChannelsUi.dockPkg.value == e.pkg) ChannelsUi.dockPkg.value = null } }
                            DockTile(entry = e, app = app, s = s, radius = radius, moving = movingPkg == e.pkg,
                                modifier = base.focusRequester(focus[i])
                                    .onGloballyPositioned { PopAnchors.tiles[e.pkg] = it.boundsInRoot() },
                                onFocus = { f ->
                                    DockFocus.on(i, f); if (f) { selKey = e.pkg; onExpanded(false); onMove(); ChannelsUi.back = null }
                                    if (f) ChannelsUi.lastPkg = e.pkg
                                    if (f) ChannelsUi.dockPkg.value = e.pkg else if (ChannelsUi.dockPkg.value == e.pkg) ChannelsUi.dockPkg.value = null
                                },
                                onMoveKey = onMoveKey,
                                onClick = { com.glasslauncher.tv.ui.AppLock.open(app, ctx, e) },
                                onLong = { onMenu(e) }, edges = edges)
                        }
                    }
                }
            }
        }
    }
}

@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
private object NoScroll : androidx.compose.foundation.gestures.BringIntoViewSpec {
    override fun calculateScrollDistance(offset: Float, size: Float, containerSize: Float): Float = 0f
}

/** Which arrows lead out of a grid cell (left of the first column, right of the last, below the last row …). */
private fun gridEdges(col: Int, rowSize: Int, row: Int, rows: Int, allowUp: Boolean): Set<androidx.compose.ui.focus.FocusDirection> = buildSet {
    if (col == 0) add(androidx.compose.ui.focus.FocusDirection.Left)
    if (col == rowSize - 1) add(androidx.compose.ui.focus.FocusDirection.Right)
    if (row == rows - 1) add(androidx.compose.ui.focus.FocusDirection.Down)
    if (row == 0 && !allowUp) add(androidx.compose.ui.focus.FocusDirection.Up)
}

/** The plate behind an icon, in the chosen style. */
@Composable
private fun TilePlate(style: String, focused: Boolean, s: Float, radius: Dp, flat: Boolean = false, content: @Composable BoxScope.() -> Unit) {
    val env = rememberGlassStatic()
    // Dock opening or open (page blurred and darkened behind it), or inside the folder: the page behind is (about
    // to be) one blurred image, so a plain translucent pane looks the same and costs the GPU nothing extra. It
    // switches the moment the dock starts to open: glass in every icon while the second row slid in made the
    // opening stutter.
    val veiled by remember(env.veil) { androidx.compose.runtime.derivedStateOf { (env.veil?.value ?: 0f) > 0.95f } }
    val pane = (flat || veiled || LocalDockOpen.current) && (style == "liquid" || style == "clear" || style.startsWith("water"))
    val shape = RoundedCornerShape(if (GlassShape.square.value) 0.dp else radius)
    // The icon always sits in the same place: switching the plate under it no longer rebuilds every icon.
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        val fill = Modifier.matchParentSize()
        if (pane) {
            // A light glass pane over the blurred page: it reads as the theme's glass, not a grey card (issue #8).
            val clearGlass = style.startsWith("water")
            Box(fill.background(Color.White.copy(alpha = when { focused -> 0.22f; clearGlass -> 0.07f; else -> 0.11f }), shape)
                .border(if (focused) 1.2.dp else 0.7.dp, Color.White.copy(alpha = if (focused) 0.6f else if (clearGlass) 0.22f else 0.16f), shape))
        } else when (style) {
            // Clear glass that bends nothing (an icon that isn't selected) on a clear dock or on the page itself shows
            // exactly the picture already drawn under it: only its light tint is drawn. (It also lets the whole row of
            // icons be kept as one ready picture while the page moves: see the dock.)
            // (Selected too below Android 13: the glass can't bend there, so the plate would only draw the same picture
            // again, one more glass surface built at every move in the dock.)
            // (*Edges bend on every icon* and *Blur on clear glass*: then every plate draws its own glass.)
            "water", "water_still" -> if ((!focused || android.os.Build.VERSION.SDK_INT < 33) && LocalClearBehind.current && !GlassLook.iconRefract.value && !GlassLook.waterBlur.value) {
                // (The glass colour only where no dock glass is under the icon (Dock glass off): on the dock's glass it
                // is there already, and coloured twice the plates were darker than the dock and than the selected icon.)
                val gt = if (LocalOnGlass.current || !(GlassTint.everywhere.value || LocalDockGlass.current)) Color.Transparent else GlassTint.color.value
                Box(fill.clip(shape).background(Color.White.copy(alpha = if (focused) 0.05f else 0.02f)).then(if (gt.alpha > 0f) Modifier.background(gt) else Modifier)
                    .border(0.6.dp, Color.White.copy(alpha = if (focused) 0.30f else 0.16f), shape))
            } else {
                LiquidSurface(
                    fill, radius = radius, refraction = if (focused) (env.refractionDp * 1.2f).dp else if (GlassLook.iconRefract.value) (env.refractionDp * 0.9f).dp else 0.dp, bezel = (16 * s).dp,
                    tint = Color.White.copy(alpha = if (focused) 0.05f else 0.02f), sharp = !GlassLook.waterBlur.value, bendInSlide = GlassLook.waterBlur.value, wobble = if (focused && style == "water") env.wobble else 0f,
                )
                Box(fill.border(0.6.dp, Color.White.copy(alpha = if (focused) 0.30f else 0.16f), shape))
            }
            "amoled" -> Box(fill.background(Color.Black, shape).border(0.6.dp, Color.White.copy(alpha = if (focused) 0.5f else 0.10f), shape))
            // Like the iOS 26 light icons (Apple Music): a soft off-white that shades a little towards the bottom,
            // with a fine bright rim, not a flat paper white. Selected, it brightens.
            "bow" -> Box(fill.background(if (focused) BowFocused else BowRest, shape)
                .border(0.8.dp, Color.White.copy(alpha = if (focused) 0.9f else 0.55f), shape))
            // Clear (matte): the dock behind is already frosted glass, so the plate is just a light veil over it.
            "clear" -> Box(fill.background(Color.White.copy(alpha = if (focused) 0.18f else 0.10f), shape)
                .border(0.6.dp, Color.White.copy(alpha = if (focused) 0.32f else 0.14f), shape))
            // Only the selected icon bends light: no extra GPU layer per icon, fast dock and folder.
            else -> LiquidSurface(
                fill, radius = radius, refraction = if (focused) (env.refractionDp * 0.75f).dp else if (GlassLook.iconRefract.value) (env.refractionDp * 0.6f).dp else 0.dp, bezel = (14 * s).dp,
                tint = Color.White.copy(alpha = if (focused) 0.10f else 0.04f),
                // Slides inside like the clear glass, in step with the page.
            )
        }
        Box(fill.clip(shape), contentAlignment = Alignment.Center, content = content)
    }
}

/**
 * A square icon's plate in the colour chosen for it: flat, as see-through as its strength says. The selected one,
 * by [TileLook.deepen] (the default): its colour deepens and gets more solid while the tile grows, no line; or a
 * line round it ([rim]: the icon's own colour when asked, else white, dark on a light plate). Logo only: no plate
 * at rest, the same plate or line only while selected.
 */
@Composable
private fun ColourPlate(c: Color, focused: Boolean, radius: Dp, look: TileLook, rim: Color?, content: @Composable BoxScope.() -> Unit) {
    val shape = RoundedCornerShape(radius)
    val line = rim ?: if (c.luminance() > 0.6f) Color.Black else Color.White
    val on = animateFloatAsState(if (focused) 1f else 0f, tween(160), label = "platePick")
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Box(Modifier.matchParentSize().drawBehind {
            val r = androidx.compose.ui.geometry.CornerRadius(radius.toPx())
            val k = on.value
            // (Logo only: no plate and no line, ever. The selected logo grows, with a glow behind it when asked.)
            val fill = if (look.bare) Color.Transparent else if (look.deepen) androidx.compose.ui.graphics.lerp(c, Color.Black, 0.38f * k).copy(alpha = (c.alpha + 0.3f * k).coerceAtMost(1f)) else c
            if (fill.alpha > 0.004f) drawRoundRect(fill, cornerRadius = r)
            val a = if (look.bare) 0f else if (look.deepen) 0.12f else 0.12f + 0.78f * k
            if (a > 0.004f) {
                val w = (if (look.deepen) 0.6f else 0.6f + 1.2f * k).dp.toPx()
                drawRoundRect(line.copy(alpha = a), topLeft = androidx.compose.ui.geometry.Offset(w / 2, w / 2),
                    size = androidx.compose.ui.geometry.Size(size.width - w, size.height - w),
                    cornerRadius = androidx.compose.ui.geometry.CornerRadius((r.x - w / 2).coerceAtLeast(0f)), style = androidx.compose.ui.graphics.drawscope.Stroke(w))
            }
        })
        Box(Modifier.matchParentSize().clip(shape), contentAlignment = Alignment.Center) { if (look.sheen) Sheen(look.sheenK); content() }
    }
}

/**
 * The icon on a plate of the person's colour: a glyph (a see-through icon) in the middle with room round it, dark
 * on a light plate; a banner filling the plate, cut at its sides ([TileLook.fill]), or whole across it. Logo only:
 * the icon alone, a little larger.
 */
@Composable
private fun PlateArt(art: Art?, label: String, s: Float, plate: Color, look: TileLook, lit: androidx.compose.runtime.State<Float>? = null,
    /** The light behind the selected logo: its colour and how far it is on (0..1). */
    glow: Color? = null, glowOn: androidx.compose.runtime.State<Float>? = null) {
    val onLight = !look.bare && plate.luminance() > 0.6f && plate.alpha >= 0.5f
    if (art == null) {
        Text(label, color = if (onLight) Color.Black else Color.White, fontSize = (11 * s).sp, maxLines = 2, textAlign = TextAlign.Center)
        return
    }
    val bm = art.bmp
    val banner = bm.width > bm.height * 1.3f && !art.transparent
    val scale = if (banner && look.fill && !look.bare) ContentScale.Crop else ContentScale.Fit
    val mod = Modifier.fillMaxSize().padding(if (banner) (if (look.bare) (4 * s).dp else 0.dp) else ((if (look.bare) 6 else if (look.shape == "round") 8 else if (look.shape == "wide") 6 else 12) * s * look.scale).dp)
    val own = if (art.transparent && onLight) art.onLight else bm
    if (glow != null && glowOn != null) {
        // (Made the first time the icon is selected, not for every icon as the row is built.)
        val wanted = remember(art) { mutableStateOf(false) }
        if (!wanted.value) LaunchedEffect(art) { androidx.compose.runtime.snapshotFlow { glowOn.value > 0f }.collect { if (it) wanted.value = true } }
        val halo = if (wanted.value) remember(art) { logoGlow(bm.asAndroidBitmap()) } else null
        if (halo != null) Image(halo, null, colorFilter = ColorFilter.tint(glow, BlendMode.SrcIn), contentScale = scale,
            modifier = mod.graphicsLayer { scaleX = 1f / LOGO_GLOW_INSET; scaleY = scaleX; alpha = (glowOn.value * 0.7f * look.glowK).coerceAtMost(1f); compositingStrategy = androidx.compose.ui.graphics.CompositingStrategy.ModulateAlpha })
    }
    if (lit == null) { Image(own, label, filterQuality = androidx.compose.ui.graphics.FilterQuality.High, contentScale = scale, modifier = mod); return }
    // *Colour on focus*: white (dark on a light plate, grey for a banner) until selected, then its own colours.
    if (art.transparent) RestShadow(art, scale, mod) { 1f - lit.value }
    Image(bm, label, colorFilter = if (art.transparent) restGlyph(if (onLight) blackGlyph else whiteGlyph) else grayscale, contentScale = scale,
        filterQuality = androidx.compose.ui.graphics.FilterQuality.High,
        modifier = mod.graphicsLayer { alpha = (1f - lit.value) * if (art.transparent) 0.92f else 0.75f; compositingStrategy = androidx.compose.ui.graphics.CompositingStrategy.ModulateAlpha })
    Image(own, label, contentScale = scale, filterQuality = androidx.compose.ui.graphics.FilterQuality.High,
        modifier = mod.graphicsLayer { alpha = lit.value; compositingStrategy = androidx.compose.ui.graphics.CompositingStrategy.ModulateAlpha })
}

/**
 * The sheen on a plate (*Sheen*, on; from the look he showed): a soft light that is strongest along the top and
 * gone by the middle, with a faint darkening at the very bottom, as on a polished pane. Drawn inside the plate's shape.
 */
@Composable
private fun Sheen(k: Float = 1f) {
    Box(Modifier.fillMaxSize().drawBehind {
        drawRect(Brush.verticalGradient(0f to Color.White.copy(alpha = (0.20f * k).coerceAtMost(0.6f)), 0.22f to Color.White.copy(alpha = (0.08f * k).coerceAtMost(0.3f)), 0.55f to Color.Transparent,
            0.8f to Color.Transparent, 1f to Color.Black.copy(alpha = (0.10f * k).coerceAtMost(0.25f))))
    })
}

/** On the theme's plate, in any dock: the selected icon deeper, or a line round it (*Selected icon*: Deepens, Outline). */
@Composable
private fun ThemeFocus(deepen: Boolean, focused: Boolean, radius: Dp, rim: Color?) {
    val on = animateFloatAsState(if (focused) 1f else 0f, tween(160), label = "themePick")
    Box(Modifier.fillMaxSize().drawBehind {
        val k = on.value
        if (k < 0.01f) return@drawBehind
        if (deepen) drawRect(Color.Black.copy(alpha = 0.32f * k))
        else {
            val w = (1.8f * k).dp.toPx()
            drawRoundRect((rim ?: Color.White).copy(alpha = 0.9f * k), topLeft = androidx.compose.ui.geometry.Offset(w / 2, w / 2),
                size = androidx.compose.ui.geometry.Size(size.width - w, size.height - w),
                cornerRadius = androidx.compose.ui.geometry.CornerRadius((radius.toPx() - w / 2).coerceAtLeast(0f)), style = androidx.compose.ui.graphics.drawscope.Stroke(w))
        }
    })
}

/** The dock is opening or open: its icons use plain panes (see TilePlate). */
val LocalDockOpen = androidx.compose.runtime.compositionLocalOf { false }

/** The surface under the dock's icons is clear glass or the page itself (see [TilePlate]). */
val LocalClearBehind = androidx.compose.runtime.compositionLocalOf { false }

private val BowRest = Brush.verticalGradient(listOf(Color(0xFFE9E5DD), Color(0xFFD9D4CA)))

private val BowFocused = Brush.verticalGradient(listOf(Color(0xFFF3F0EA), Color(0xFFE5E1D8)))

private val grayscale = ColorFilter.colorMatrix(ColorMatrix().apply { setToSaturation(0f) })

private val whiteGlyph = ColorFilter.tint(Color.White, BlendMode.SrcIn)
/**
 * Under an icon drawn in the look's colour (*Icons at rest* → In the colour): the same shape in black, a little lower
 * and faint, so the icon stands off the glass with a crisp edge (his ask; a soft outline all round it, tried first,
 * he found wrong, most of all round black icons: those are plain again).
 */
@Composable
private fun RestShadow(art: Art, scale: ContentScale, mod: Modifier, shown: () -> Float) {
    if (!TileSkin.restShadow.value) return
    Image(art.bmp, null, colorFilter = blackGlyph, contentScale = scale, filterQuality = androidx.compose.ui.graphics.FilterQuality.High,
        modifier = mod.graphicsLayer { translationY = 1.6f * density; alpha = shown() * 0.38f; compositingStrategy = androidx.compose.ui.graphics.CompositingStrategy.ModulateAlpha })
}

/** *Colour on focus* → *Icons at rest*: black, or the look's colour, in place of [usual]. */
@Composable
private fun restGlyph(usual: ColorFilter): ColorFilter { val c = TileSkin.restInk.value ?: return usual; return remember(c) { ColorFilter.tint(c, BlendMode.SrcIn) } }

private val blackGlyph = ColorFilter.tint(Color(0xFF111114), BlendMode.SrcIn)

/**
 * tvOS focus colouring: at rest the icon is a white glyph (or a grey banner); selected, it shows its own
 * colours on a light plate. [lit] animates 0..1, both looks are drawn and cross-faded.
 */
@Composable
private fun FocusColorArt(art: Art?, label: String, s: Float, litState: androidx.compose.runtime.State<Float>, plate: String, restOnLight: Boolean = false) {
    if (art == null) {
        Text(label, color = androidx.compose.ui.graphics.lerp(Color.White, if (plate == "light") Color.Black else Color.White, litState.value), fontSize = (11 * s).sp, maxLines = 2, textAlign = TextAlign.Center)
        return
    }
    val bm = art.bmp
    val wide = bm.width > bm.height * 1.3f
    val crop = wide && !art.transparent
    val mod = Modifier.fillMaxSize().padding(if (crop) 0.dp else (8 * s).dp)
    val scale = if (crop) ContentScale.Crop else ContentScale.Fit
    // All three layers stay composed; only their alpha changes, read while drawing (no recomposition).
    Box(Modifier.fillMaxSize()) {
        // White: soft frosted white (not paper white). Dark: near-black glass. Glass: no plate at all, the tile
        // stays as it is and only the icon's colours come in. Black AMOLED: pure black.
        val light = plate == "light"
        // ModulateAlpha: each layer is one draw, so its opacity goes straight into the draw instead of an
        // off-screen pass per icon (eighteen of them every frame while the dock opened).
        if (plate != "glass") Box(Modifier.fillMaxSize().graphicsLayer { alpha = litState.value; compositingStrategy = androidx.compose.ui.graphics.CompositingStrategy.ModulateAlpha }
            .background(when (plate) { "light" -> Color(0xE6E4E4EA); "glass" -> Color.Transparent; "amoled" -> Color.Black; else -> Color(0xF0141416) }))
        if (art.transparent) RestShadow(art, scale, mod) { 1f - litState.value }
        Image(bm, label, colorFilter = if (art.transparent) restGlyph(if (restOnLight) blackGlyph else whiteGlyph) else grayscale, contentScale = scale,
            filterQuality = androidx.compose.ui.graphics.FilterQuality.High,
            modifier = mod.graphicsLayer { alpha = (1f - litState.value) * if (art.transparent) 0.92f else 0.75f; compositingStrategy = androidx.compose.ui.graphics.CompositingStrategy.ModulateAlpha })
        Image(if (light) art.onLight else bm, label, contentScale = scale, filterQuality = androidx.compose.ui.graphics.FilterQuality.High,
            modifier = mod.graphicsLayer { alpha = litState.value; compositingStrategy = androidx.compose.ui.graphics.CompositingStrategy.ModulateAlpha })
    }
}

/** The icon itself; in "black on white" glyph icons turn black and full banners turn grey. */
@Composable
private fun IconArt(art: Art?, label: String, style: String, s: Float) {
    if (art == null) {
        Text(label, color = if (style == "bow") Color.Black else Color.White, fontSize = (11 * s).sp, maxLines = 2, textAlign = TextAlign.Center)
        return
    }
    val bm = art.bmp
    val wide = bm.width > bm.height * 1.3f
    val filter = when {
        style == "bow" && art.transparent -> ColorFilter.tint(Color(0xFF0E0E10), BlendMode.SrcIn)
        style == "bow" -> grayscale
        else -> null
    }
    Image(
        bm, label, colorFilter = filter, filterQuality = androidx.compose.ui.graphics.FilterQuality.High,
        contentScale = if (wide && !art.transparent) ContentScale.Crop else ContentScale.Fit,
        modifier = Modifier.fillMaxSize().padding(if (wide && !art.transparent) 0.dp else (8 * s).dp),
    )
}

@Composable
private fun TileFrame(
    s: Float, radius: Int, moving: Boolean, label: String, alwaysLabel: Boolean, modifier: Modifier,
    onFocus: (Boolean) -> Unit, onMoveKey: (KeyEvent) -> Boolean, onClick: () -> Unit, onLong: () -> Unit,
    solid: Boolean = false,
    lift: Boolean = true,
    bounce: Boolean = true,
    /** Directions with no neighbour inside the grid: pressing them bounces instead of moving focus. */
    edges: Set<androidx.compose.ui.focus.FocusDirection> = emptySet(),
    zoom: String = "tile",
    glow: String = "off",
    glowColor: Color? = null,
    /** The tile's width over its height. */
    ratio: Float = 1.6f,
    /** The tile's corner, when its shape sets it (a round icon); else the usual one. */
    corner: Dp? = null,
    /** How much the selected tile grows, when its look says (a logo alone: clearly); else by [zoom]. */
    pick: Float? = null,
    /** The tile is cut to its shape (not a logo alone: its glow reaches past the square that isn't drawn). */
    cut: Boolean = true,
    /** The glow's strength (the floating icons' own setting). */
    glowK: Float = 1f,
    /** A mouse's pointer resting on it selects it while this says so. */
    hover: (() -> Boolean)? = null,
    plate: @Composable (focused: Boolean, radius: Dp) -> Unit,
) {
    var focused by remember { mutableStateOf(false) }
    val glowA = animateFloatAsState(if (focused && glow != "off" && !moving) 1f else 0f, tween(220), label = "glow")
    val gColor = if (glow == "white") Color.White else glowColor ?: Color.White
    // tvOS rubber band: at the edge, pressing further nudges the icon that way and it springs back.
    val focusManager = androidx.compose.ui.platform.LocalFocusManager.current
    val onEdge = LocalEdge.current
    val nudge = remember { androidx.compose.animation.core.Animatable(androidx.compose.ui.geometry.Offset.Zero, androidx.compose.ui.geometry.Offset.VectorConverter) }
    val tileScope = rememberCoroutineScope()
    val backOwner = androidx.activity.compose.LocalOnBackPressedDispatcherOwner.current
    val keys: (KeyEvent) -> Boolean = keys@{ ev ->
        if (onMoveKey(ev)) return@keys true
        if (ev.key == Key.Back) {
            if (ev.type == KeyEventType.KeyUp) backOwner?.onBackPressedDispatcher?.onBackPressed()
            return@keys true
        }
        val dir = when (ev.key) {
            Key.DirectionLeft -> androidx.compose.ui.focus.FocusDirection.Left
            Key.DirectionRight -> androidx.compose.ui.focus.FocusDirection.Right
            Key.DirectionDown -> androidx.compose.ui.focus.FocusDirection.Down
            Key.DirectionUp -> androidx.compose.ui.focus.FocusDirection.Up
            else -> return@keys false
        }
        // (The edges' own jobs first: Down to the Library worked only with *Bounce at the edges* on, #41. Bounce
        // only decides the nudge; with it off, key-ups and moves go through as before.)
        if (ev.type != KeyEventType.KeyDown) return@keys bounce
        if (dir in edges && onEdge(dir)) return@keys true
        if (!bounce) return@keys false
        if (dir in edges || !focusManager.moveFocus(dir)) {
            val d = 9f * s
            val push = when (dir) {
                androidx.compose.ui.focus.FocusDirection.Left -> androidx.compose.ui.geometry.Offset(-d, 0f)
                androidx.compose.ui.focus.FocusDirection.Right -> androidx.compose.ui.geometry.Offset(d, 0f)
                androidx.compose.ui.focus.FocusDirection.Down -> androidx.compose.ui.geometry.Offset(0f, d * 0.7f)
                else -> androidx.compose.ui.geometry.Offset(0f, -d * 0.7f)
            }
            tileScope.launch {
                nudge.animateTo(push, tween(90, easing = androidx.compose.animation.core.LinearOutSlowInEasing))
                nudge.animateTo(androidx.compose.ui.geometry.Offset.Zero, spring(0.45f, 380f))
            }
        }
        true
    }
    // tvOS: the selected icon rises. Done as a layout offset so the glass behind it follows the icon.
    val rise by animateDpAsState(if (focused && lift) (-7 * s).dp else 0.dp, spring(0.7f, 420f), label = "tileRise")
    // Apple TV style: no frame. The icon lifts, grows a little and casts a soft shadow.
    val scale by animateFloatAsState(if (focused) (if (moving) 1.14f else pick ?: if (zoom == "tile") 1.09f else 1f) else 1f, spring(0.72f, 520f), label = "tileScale")
    val shadow by animateDpAsState(if (focused && solid) (16 * s).dp else 0.dp, tween(180), label = "tileShadow")
    val r = corner ?: if (GlassShape.square.value) 0.dp else (radius * 0.75f * s).dp
    val shape = RoundedCornerShape(r)
    Column(
        modifier
            .fillMaxWidth()
            .zIndex(if (focused) 1f else 0f)
            .onFocusChanged { focused = it.isFocused; onFocus(it.isFocused) }
            .tvPress(onLong = onLong, onKey = keys, hover = hover, onClick = onClick),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            Modifier.fillMaxWidth().aspectRatio(ratio)
                .offset { androidx.compose.ui.unit.IntOffset((nudge.value.x * density).toInt(), rise.roundToPx() + (nudge.value.y * density).toInt()) }
                // (The glow's hole has the tile's own corners: with smaller tiles (more apps in a row) its corners were
                // sharper than the tile's, and a dark gap showed at each corner of the selected icon.)
                .drawBehind { with(Glow) { glow(gColor, (glowA.value * glowK).coerceAtMost(1f), grow = scale, corner = r.toPx()) } }
                .graphicsLayer {
                    scaleX = scale; scaleY = scale
                    shadowElevation = shadow.toPx()
                    this.shape = shape; clip = cut
                    ambientShadowColor = Color.Black; spotShadowColor = Color.Black
                },
        ) {
            plate(focused, r)
            if (moving) {
                Text(
                    "◀ ▶ ▲ ▼  ·  OK", color = Color.White, fontSize = (9 * s).sp,
                    modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = (4 * s).dp)
                        .clipR((6 * s).dp).background(Color.Black.copy(alpha = 0.6f)).padding(horizontal = (6 * s).dp, vertical = (2 * s).dp),
                )
            }
        }
        if (alwaysLabel) {
            Box(Modifier.fillMaxWidth().height((18 * s).dp), contentAlignment = Alignment.Center) {
                Text(
                    label, color = Color.White.copy(alpha = if (focused) 1f else 0.7f), fontSize = (10.5f * s).sp,
                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

/** Drawn inside the open Apps folder (its icons take the pointer then; the dock's under it don't). */
internal val LocalInFolder = androidx.compose.runtime.staticCompositionLocalOf { false }

/**
 * A mouse's pointer resting on a dock icon selects it (his ask, with an air mouse): on the home screen while nothing is
 * over it, in the Apps folder while it is open. *Pointer selects* (Settings → System) turns it off.
 */
@Composable
private fun hoverOn(app: GlassApp): () -> Boolean {
    val inFolder = LocalInFolder.current
    return remember(inFolder) { { app.settings.mouseHover && if (inFolder) com.glasslauncher.tv.saver.HomeSaver.folderOpen else Touch.homeFree() } }
}

@Composable
internal fun DockTile(
    entry: AppEntry, app: GlassApp, s: Float, radius: Int, moving: Boolean, modifier: Modifier,
    onFocus: (Boolean) -> Unit, onMoveKey: (KeyEvent) -> Boolean, onClick: () -> Unit, onLong: () -> Unit,
    alwaysLabel: Boolean = false, label: String = entry.label, flat: Boolean = false,
    edges: Set<androidx.compose.ui.focus.FocusDirection> = emptySet(),
) {
    val rev = app.icons.rev.intValue
    val pack = app.settings.iconPack
    val style = app.settings.tileStyle
    val art by produceState(app.apps.cachedArtwork(entry), entry.pkg, pack, rev) { value = app.apps.artwork(entry) }
    // The square icons: their own shape, and (unless *With the theme*) a plate of the person's colour.
    val look = LocalTileLook.current
    val own = look?.plate
    val solid = if (look?.bare == true) false else if (own != null) own.alpha > 0.95f else style == "amoled" || style == "bow"
    val bare = look?.bare == true
    // (The floating icons have their own sheen in their look; every other dock takes *Sheen* from the theme's settings.)
    val sheen = look?.sheen ?: (app.settings.glassSheen > 0f)
    val sheenK = look?.sheenK ?: app.settings.glassSheen
    val logoGlow = bare && app.settings.tilesLogoGlow
    val colorOnFocus = app.settings.focusColor
    // *Selected icon*, one choice for every dock: a plate behind it (with Colour on focus), or deeper / a line round it.
    val fl = app.settings.focusLook
    val rimIcon = fl == "rimIcon"
    val themeFocus = fl == "deepen" || fl == "rim" || rimIcon
    val focusPlate = if (themeFocus) "glass" else fl
    val zoom = app.settings.tileZoom
    val glow = app.settings.glow
    val hueApps = app.settings.hueApps && com.glasslauncher.tv.data.HueSync.ready(app.settings)
    val artColor = if (glow == "color" || hueApps || logoGlow || rimIcon) art?.let { a -> remember(a) { Glow.colorOf("app:" + entry.pkg + rev, a.bmp.asAndroidBitmap()) } } else null
    val glowColor = if (glow == "color") artColor else null
    // (A logo alone: no frame's glow round a square that isn't there; it grows clearly instead.)
    // (Where it is, and its jump while its app opens Like a Mac's dock: LaunchFx.)
    val dockPlace = modifier.onGloballyPositioned { LaunchFx.tileAt[entry.pkg] = it.boundsInWindow() }
        .graphicsLayer { if (LaunchFx.run.value?.pkg == entry.pkg) translationY = -LaunchFx.bounce.floatValue * size.height * 0.45f }
    TileFrame(s, radius, moving, label, alwaysLabel, dockPlace, onFocus, onMoveKey, onClick, onLong, solid, app.settings.tileLift, app.settings.edgeBounce, edges,
        zoom = zoom, glow = if (bare) "off" else glow, glowColor = glowColor, ratio = look?.ratio ?: 1.6f, corner = look?.corner, pick = if (bare) 1.3f else null, cut = !bare, glowK = look?.glowK ?: 1f, hover = hoverOn(app)) { focused, r ->
        HueFocus(app, hueApps, focused, artColor)
        // "Inside the glass": the tile stays put and only the icon grows in it.
        val iz by animateFloatAsState(if (focused && zoom == "icon") 1.12f else 1f, spring(0.72f, 520f), label = "iconZoom")
        if (look != null && (own != null || bare)) {
            val lit = animateFloatAsState(if (focused) 1f else 0f, tween(220), label = "lit")
            ColourPlate(own ?: Color.Transparent, focused, r, look, artColor.takeIf { look.rimIcon }) {
                Box(Modifier.fillMaxSize().graphicsLayer { scaleX = iz; scaleY = iz }) {
                    PlateArt(art, entry.label, s, own ?: Color.Transparent, look, lit.takeIf { colorOnFocus },
                        if (logoGlow) (artColor?.takeIf { it.luminance() > 0.12f } ?: Color.White) else null, lit)
                }
            }
        }
        else if (colorOnFocus) {
            val lit = animateFloatAsState(if (focused) 1f else 0f, tween(220), label = "lit")
            TilePlate(style, focused, s, r, flat) { if (sheen) Sheen(sheenK); if (themeFocus) ThemeFocus(fl == "deepen", focused, r, artColor.takeIf { rimIcon }); Box(Modifier.fillMaxSize().graphicsLayer { scaleX = iz; scaleY = iz }) { FocusColorArt(art, entry.label, s, lit, focusPlate, restOnLight = style == "bow") } }
        } else TilePlate(style, focused, s, r, flat) { if (sheen) Sheen(sheenK); if (themeFocus) ThemeFocus(fl == "deepen", focused, r, artColor.takeIf { rimIcon }); Box(Modifier.fillMaxSize().graphicsLayer { scaleX = iz; scaleY = iz }) { IconArt(art, entry.label, style, s) } }
    }
}

/** Apple-style folder: a 3x2 preview of the apps inside. */
@Composable
private fun FolderTile(
    app: GlassApp, s: Float, radius: Int, moving: Boolean, modifier: Modifier,
    onFocus: (Boolean) -> Unit, onMoveKey: (KeyEvent) -> Boolean, onClick: () -> Unit, onLong: () -> Unit,
    edges: Set<androidx.compose.ui.focus.FocusDirection> = emptySet(),
) {
    val style = app.settings.tileStyle
    val all by app.apps.apps.collectAsState()
    val preview = remember(all, app.settings.dockOrder) { app.apps.ordered(includeHidden = true).take(6) }
    val look = LocalTileLook.current
    val own = look?.plate
    val light = if (own != null) own.luminance() > 0.6f && own.alpha >= 0.5f else style == "bow"
    val inner: @Composable BoxScope.() -> Unit = {
            Column(Modifier.fillMaxSize().padding(((if (look?.shape == "round") 15 else 7) * s).dp), verticalArrangement = Arrangement.spacedBy((4 * s).dp)) {
                preview.chunked(3).forEach { row ->
                    Row(Modifier.weight(1f).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy((4 * s).dp)) {
                        row.forEach { e ->
                            val art by produceState(app.apps.cachedArtwork(e), e.pkg, app.settings.iconPack, app.icons.rev.intValue) { value = app.apps.artwork(e) }
                            Box(Modifier.weight(1f).fillMaxHeight().clipR((4 * s).dp)
                                .background(if (own != null) (if (light) Color.Black.copy(alpha = 0.08f) else Color.White.copy(alpha = 0.08f)) else if (style == "bow") Color(0xFFE8E4DC) else Color.White.copy(alpha = 0.06f))) {
                                IconArt(art, "", if (own != null) (if (light) "bow" else "") else style, s * 0.35f)
                            }
                        }
                        repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
                    }
                }
            }
    }
    TileFrame(s, radius, moving, "Apps", false, modifier, onFocus, onMoveKey, onClick, onLong, if (look?.bare == true) false else if (own != null) own.alpha > 0.95f else style == "amoled" || style == "bow", app.settings.tileLift, app.settings.edgeBounce, edges,
        ratio = look?.ratio ?: 1.6f, corner = look?.corner, hover = hoverOn(app)) { focused, r ->
        if (own != null) ColourPlate(own, focused, r, look, null, inner) else if (look?.bare == true) Box(Modifier.fillMaxSize(), content = inner) else TilePlate(style, focused, s, r) { if (look?.sheen == true) Sheen(look.sheenK); inner() }
    }
}

/** Every app, hidden ones included, in a glass folder like tvOS. */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
internal fun FolderOverlay(
    app: GlassApp, s: Float, metrics: DockMetrics, radius: Int, screenH: Float,
    moving: String?, onMoveDone: () -> Unit, blocked: Boolean,
    onMenu: (AppEntry) -> Unit, onClose: () -> Unit,
) {
    if (!LocalDockGlass.current) {
        androidx.compose.runtime.CompositionLocalProvider(LocalDockGlass provides true) { FolderOverlay(app, s, metrics, radius, screenH, moving, onMoveDone, blocked, onMenu, onClose) }
        return
    }
    val ctx = LocalContext.current
    val all by app.apps.apps.collectAsState()
    val list = remember(all, app.settings.dockOrder, app.settings.hiddenApps, app.settings.showMobileApps) { app.apps.ordered(includeHidden = true) }
    val hidden = app.settings.hiddenApps.toSet()
    val first = remember { FocusRequester() }
    val focusOf = remember { HashMap<String, FocusRequester>() }
    // While moving, the arrows carry the app through the grid and focus stays on it.
    LaunchedEffect(list, moving) { moving?.let { p -> delay(30); runCatching { focusOf[p]?.requestFocus() } } }
    val onMoveKey: (KeyEvent) -> Boolean = { ev ->
        val p = moving
        if (p == null) false
        else when {
            ev.isSelect -> { if (ev.type == KeyEventType.KeyUp) onMoveDone(); true }
            ev.key == Key.Back -> { if (ev.type == KeyEventType.KeyUp) onMoveDone(); true }
            ev.key == Key.DirectionLeft || ev.key == Key.DirectionRight || ev.key == Key.DirectionUp || ev.key == Key.DirectionDown -> {
                if (ev.type == KeyEventType.KeyDown) app.apps.move(p, when (ev.key) {
                    Key.DirectionLeft -> -1; Key.DirectionRight -> 1
                    Key.DirectionUp -> -DOCK_COLUMNS; else -> DOCK_COLUMNS
                })
                true
            }
            else -> false
        }
    }
    BackHandler(enabled = moving != null, onBack = onMoveDone)
    BackHandler(enabled = moving == null && !blocked, onBack = onClose)
    LaunchedEffect(Unit) { delay(60); runCatching { first.requestFocus() } }
    var shown by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { shown = true }

    val outer = LocalGlassEnv.current
    // (Its own picture, never the video's copies: the background video now waits under the folder instead of going.)
    val env = outer.copy(bmp = outer.heavy ?: outer.bmp, sharp = outer.heavy ?: outer.sharp, wobble = 0f, prevBmp = null, prevSharp = null, mix = null, veil = null, sharpIsPage = false, ignoreVideo = true)
    val envRef = androidx.compose.runtime.rememberUpdatedState(env)
    CompositionLocalProvider(LocalGlassEnv provides env, LocalGlassEnvRef provides envRef) {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        // Blurred page and its dimming in one pass.
        val bg = env.bmp
        if (bg != null) Image(bg, null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize(),
            colorFilter = ColorFilter.tint(Color.Black.copy(alpha = 0.45f), BlendMode.SrcAtop))
        else Box(Modifier.fillMaxSize().background(Color(0xFF101014)))
        // Whole rows only (his ask): with more apps than fit, the folder is as tall as the rows that fit whole and moves
        // a row at a time, so no icon is ever cut at its top or bottom edge. (It was 74 % of the screen whatever the
        // rows' height: the fourth row showed its top half, and after a step down the first row its bottom half.)
        val folderRows = list.chunked(DOCK_COLUMNS)
        val rowsCount = folderRows.size
        val density = androidx.compose.ui.platform.LocalDensity.current
        val scroll = rememberScrollState()
        val scope = androidx.compose.runtime.rememberCoroutineScope()
        var rowPx by remember { androidx.compose.runtime.mutableIntStateOf(0) }
        // (Inside the moving part the space above and below the rows is the gap between two rows: the row just out of
        // sight ends exactly at the edge. The rest of the panel's edge space is outside it.)
        val gap = (14 * s).dp; val outer = (6 * s).dp
        val gapPx = with(density) { gap.roundToPx() }
        // The room for the panel: the screen less the title and a margin above and below.
        val roomPx = with(density) { (screenH.dp - (66 * s).dp).roundToPx() }
        val fit = if (rowPx > 0) ((roomPx - 2 * with(density) { outer.roundToPx() } - gapPx) / (rowPx + gapPx)).coerceAtLeast(1).let { n -> FolderQa.fit.intValue.takeIf { it > 0 }?.coerceAtMost(n) ?: n } else 0
        // Like the dock (his ask): three rows at first; going down past the third the panel grows to as many rows as the
        // screen holds (four on 1080p), and past those the rows move, one at a time. Back on the first three rows with
        // nothing moved, it folds to three again.
        val base = FOLDER_ROWS.coerceAtMost(fit.coerceAtLeast(1))
        val folds = fit > 0 && rowsCount > base
        var grown by remember { mutableStateOf(false) }
        // (The rows in view now: all of them when they fit in three; else three, or the screen's when grown.)
        val inView = if (!folds) rowsCount else if (grown) fit.coerceAtMost(rowsCount) else base
        // (Tried and not kept: the rows built one a frame. The one frame of ~70 ms at the opening went, but the glass
        // panel was drawn again with every row: 27 frames over 33 ms instead of 3.)
        var firstRow by remember { androidx.compose.runtime.mutableIntStateOf(0) }
        fun toRow(r: Int) {
            if (!folds) { grown = false; if (firstRow != 0) { firstRow = 0; scope.launch { scroll.scrollTo(0) } }; return }
            val big = r >= base || firstRow > 0
            val w = if (big) fit.coerceAtMost(rowsCount) else base
            val k = when { r < firstRow -> r; r > firstRow + w - 1 -> r - w + 1; else -> firstRow }.coerceIn(0, rowsCount - w)
            // (Back at the top with the selection in the first three rows: three rows again.)
            grown = big && !(k == 0 && r < base)
            if (k == firstRow && scroll.value == k * (rowPx + gapPx)) return
            firstRow = k
            scope.launch { scroll.animateScrollTo(k * (rowPx + gapPx), tween(200)) }
        }
        // (The list changed (an app carried to another row, hidden, removed): the row with the selection stays in view.)
        LaunchedEffect(list, moving, fit) { moving?.let { p -> list.indexOfFirst { it.pkg == p }.takeIf { it >= 0 }?.let { toRow(it / DOCK_COLUMNS) } } ?: toRow(firstRow) }
        AnimatedVisibility(shown, enter = fadeIn(tween(160))) {
            Column(Modifier.fillMaxWidth(0.9f), horizontalAlignment = Alignment.CenterHorizontally) {
                Text("Apps", color = Color.White, fontSize = (26 * s).sp, fontWeight = FontWeight.Light, modifier = Modifier.padding(bottom = (10 * s).dp))
                // (Its height follows the rows in view, growing and folding like the dock; set at once the first time, as
                // the rows' height becomes known, so the folder doesn't open tall and shrink.)
                val wantH = if (folds) with(density) { (2 * outer.roundToPx() + 2 * gapPx + inView * rowPx + (inView - 1) * gapPx).toDp() } else null
                val settled = remember { booleanArrayOf(false) }
                val panelH = if (wantH != null) androidx.compose.animation.core.animateDpAsState(wantH,
                    if (settled[0]) tween(220, easing = androidx.compose.animation.core.FastOutSlowInEasing) else androidx.compose.animation.core.snap(), label = "folderH").value.also { settled[0] = true } else null
                GlassPanel(Modifier.fillMaxWidth().then(if (panelH != null) Modifier.height(panelH) else if (rowPx == 0 && rowsCount > FOLDER_ROWS)
                    // (Before the rows' height is known: no taller than three rows could be, guessed low; one frame.)
                    Modifier.heightIn(max = with(density) { roomPx.toDp() } * 0.72f) else Modifier.heightIn(max = with(density) { roomPx.toDp() })),
                    radius = (radius * 1.6f * s).dp, style = app.settings.dockStyle, refract = false, cache = true) {
                    // (The folder moves its rows itself, a whole row at a time: Compose's own "bring into view" stopped
                    // wherever the selected icon was just inside.)
                    CompositionLocalProvider(androidx.compose.foundation.gestures.LocalBringIntoViewSpec provides NoBringIntoView, LocalInFolder provides true) {
                    Column(
                        Modifier.fillMaxWidth().padding(vertical = outer).verticalScroll(scroll).padding(horizontal = (20 * s).dp, vertical = gap),
                        verticalArrangement = Arrangement.spacedBy(gap),
                    ) {
                        folderRows.forEachIndexed { r, row ->
                            Row(Modifier.fillMaxWidth().then(if (r == 0) Modifier.onSizeChanged { if (it.height != rowPx) rowPx = it.height } else Modifier),
                                horizontalArrangement = Arrangement.spacedBy(metrics.cardGap.dp)) {
                                row.forEachIndexed { c, e ->
                                    key(e.pkg) {
                                        val fr = focusOf.requester(e.pkg)
                                        val edges = gridEdges(c, row.size, r, rowsCount, allowUp = false)
                                        DockTile(
                                            entry = e, app = app, s = s, radius = radius, moving = moving == e.pkg,
                                            modifier = Modifier.weight(1f).focusProperties { canFocus = !blocked }.focusRequester(fr).then(if (r == 0 && c == 0) Modifier.focusRequester(first) else Modifier),
                                            onFocus = { f -> if (f) toRow(r) }, onMoveKey = onMoveKey,
                                            onClick = { com.glasslauncher.tv.ui.AppLock.open(app, ctx, e) },
                                            onLong = { onMenu(e) },
                                            alwaysLabel = true, flat = true,
                                            label = if (e.pkg in hidden) "${e.label} · hidden" else e.label, edges = edges,
                                        )
                                    }
                                }
                                repeat(DOCK_COLUMNS - row.size) { Spacer(Modifier.weight(1f)) }
                            }
                        }
                    }
                    }
                }
            }
        }
    }
}
}

/** The rows the Apps folder shows before it grows (see FolderOverlay). */
private const val FOLDER_ROWS = 3

/** QA (dev key, `--ei folder_fit N`): the Apps folder takes only N rows to fit (0: as many as the screen holds), to see it move by rows without 25 apps. */
internal object FolderQa { val fit = androidx.compose.runtime.mutableIntStateOf(0) }

/** No scrolling of its own when the selection moves (the Apps folder moves by whole rows itself). */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
private object NoBringIntoView : androidx.compose.foundation.gestures.BringIntoViewSpec {
    override fun calculateScrollDistance(offset: Float, size: Float, containerSize: Float): Float = 0f
}
