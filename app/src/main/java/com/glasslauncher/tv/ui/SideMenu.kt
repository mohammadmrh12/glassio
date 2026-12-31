package com.glasslauncher.tv.ui

import com.glasslauncher.tv.data.Bg
import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import kotlinx.coroutines.launch
import androidx.compose.foundation.Image
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onPlaced
import androidx.compose.foundation.focusGroup
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.glasslauncher.tv.GlassApp
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

private val EASE = CubicBezierEasing(0.22f, 0f, 0f, 1f)

private val THEMES = listOf(
    "bow" to "Black on white", "amoled" to "Black AMOLED", "liquid" to "Frosted Glass",
    "clear" to "Clear", "water_still" to "Still Glass", "water" to "Dynamic Glass",
)

/** A page the menu opens on, asked from outside it ("bluetooth"). */
object MenuAsk { val page = androidx.compose.runtime.mutableStateOf<String?>(null) }

/**
 * The menu at the settings button, like the Apple TV Control Center: time, date and weather on top,
 * then Library, Glassio settings, Android settings, Wi-Fi and Themes. ◀ or Back closes it.
 */
@Composable
fun SideMenu(app: GlassApp, s0: Float, onClose: () -> Unit, onLibrary: () -> Unit, onSettings: () -> Unit, modifier: Modifier = Modifier, bottom: Float = 0f) {
    val st = app.settings
    val s = s0 * st.menuScale
    val ctx = LocalContext.current
    val style = st.menuStyle
    val light = style == "bow"
    val ink = if (light) Color(0xFF111114) else Color.White
    val soft = ink.copy(alpha = if (light) 0.55f else 0.62f)
    var themes by remember { mutableStateOf(false) }
    // A list opened from a row of the menu (the colours).
    var pickList by remember { mutableStateOf<DialogState?>(null) }
    // The Themes row pressed last, by its name.
    var pressed by remember { mutableStateOf<String?>(null) }
    DialogHost(pickList) { pickList = null }
    var bgPage by remember { mutableStateOf(false) }
    var camPage by remember { mutableStateOf(false) }
    var saverPage by remember { mutableStateOf(false) }
    var trailerPage by remember { mutableStateOf(false) }
    // *Add more* (his ask): every row the menu can have and every line of its top, each on or off, from here.
    var morePage by remember { mutableStateOf(false) }
    var moreRow by remember { mutableIntStateOf(0) }
    // (Back from the page: the main list sets the selection on Add more once it is built again, its place counted then:
    // rows turned on or off there moved it.)
    var backFromMore by remember { mutableStateOf(false) }
    var trailerRow by remember { mutableIntStateOf(0) }
    var inputsPage by remember { mutableStateOf(false) }
    var btPage by remember { mutableStateOf(false) }
    var haPage by remember { mutableStateOf(false) }
    var haRow by remember { mutableIntStateOf(0) }
    // (Opened on a page from outside: the Bluetooth widget's OK.)
    LaunchedEffect(MenuAsk.page.value) { when (MenuAsk.page.value) { "bluetooth" -> { btPage = true; MenuAsk.page.value = null }; "background" -> { bgPage = true; MenuAsk.page.value = null } } }
    var widgetsPage by remember { mutableStateOf(false) }
    var widgetsRow by remember { mutableIntStateOf(0) }
    // Manage from phone: its QR code right in the menu, with how long the page stays on.
    var phonePage by remember { mutableStateOf(false) }
    var phoneRow by remember { mutableIntStateOf(0) }
    var btRow by remember { mutableIntStateOf(0) }
    // The music player (▶ in the menu, or the dock's Music icon).
    var musicPage by remember { mutableStateOf(MusicUi.openInMenu.value.also { MusicUi.openInMenu.value = false } && st.musicOn) }
    var inputsRow by remember { mutableIntStateOf(0) }
    var saverRow by remember { mutableIntStateOf(0) }
    // Inside the screensaver page: "" its rows, "col" the collections, "yt" the YouTube links (as in Settings).
    var saverSub by remember { mutableStateOf("") }
    var saverSubRow by remember { mutableIntStateOf(0) }
    // The video library's own page (shared by the Background and Screensaver pages): open, and the row it came from.
    var libPage by remember { mutableStateOf(false) }
    var libFrom by remember { mutableStateOf("") }
    var libRow by remember { mutableIntStateOf(0) }
    var camRow by remember { mutableIntStateOf(0) }
    val cams = remember(st.cameras) { st.cameras.mapNotNull { Cam.parse(it) } }
    var camIndex by remember { mutableIntStateOf(0) }
    // One requester per row: after a choice (the menu redraws in the new theme) focus comes back to the same row.
    // (As many as the longest page has rows: the Background page with Title backdrops and the Comfortable layout has 42.)
    val reqs = remember { List(56) { FocusRequester() } }
    var target by remember { mutableIntStateOf(0) }
    var current by remember { mutableIntStateOf(0) }
    // A row being moved (OK held on it): "page<TAB>row". ▲ ▼ move it there and then, saved at once (his ask: like
    // Settings' *Menu order*, from anywhere in the menu).
    var moving by remember { mutableStateOf<String?>(null) }
    var moveRev by remember { mutableIntStateOf(0) }
    // (After the move is laid out: two frames, so the requester is already on the moved row.)
    LaunchedEffect(moveRev) { if (moveRev > 0) { androidx.compose.runtime.withFrameNanos { }; androidx.compose.runtime.withFrameNanos { }; runCatching { reqs[target.coerceIn(0, reqs.lastIndex)].requestFocus() } } }
    fun <T> ordered(page: String, rows: List<T>, name: (T) -> String): List<T> = MenuOrder.apply(rows, MenuOrder.of(st.menuRowOrder, page), name)
    // (save: where the new order goes; at: the row's place in the menu's requesters now.)
    fun rowOrder(page: String, names: List<String>, label: String, at: Int,
                 save: (List<String>) -> Unit = { st.menuRowOrder = MenuOrder.with(st.menuRowOrder, page, it) }) =
        RowOrder(moving == page + "\t" + label,
            pick = { moving = page + "\t" + label; toast(ctx, "▲ ▼ move it · OK puts it down") },
            move = { by ->
                val m = MenuOrder.moved(names, names.indexOf(label), by)
                if (m !== names) { save(m); target = (at + by).coerceIn(0, reqs.lastIndex); current = target; moveRev++ }
            },
            drop = { moving = null }, at = at)
    val enter = remember { Animatable(0f) }
    LaunchedEffect(Unit) { enter.animateTo(1f, tween(260, easing = EASE)) }
    var inside by remember { mutableStateOf(false) }
    // Take focus from the settings button (or wherever it is): retry until a row has it.
    // (The row asked for, else the page's first row: a page that uses fewer rows than the one before left the row
    // number pointing at nothing (Music after Themes or Background: nothing selected, his report).)
    LaunchedEffect(themes, bgPage, camPage, saverPage, saverSub, libPage, trailerPage, inputsPage, btPage, haPage, musicPage, phonePage, widgetsPage, morePage, style, st.dockTiles) { inside = false; moving = null; repeat(16) { delay(25); if (inside) return@LaunchedEffect
        if (!runCatching { reqs[target.coerceIn(0, reqs.lastIndex)].requestFocus() }.getOrDefault(false)) runCatching { reqs[0].requestFocus() } } }
    var themesRow by remember { mutableIntStateOf(0) }
    var bgRow by remember { mutableIntStateOf(0) }
    BackHandler { if (moving != null) moving = null else if (libPage) { target = libRow; libPage = false } else if (themes) { target = themesRow; themes = false } else if (bgPage) { target = bgRow; bgPage = false } else if (camPage) { target = camRow; camPage = false } else if (saverPage && saverSub != "") { target = saverSubRow; saverSub = "" } else if (saverPage) { target = saverRow; saverPage = false } else if (trailerPage) { target = trailerRow; trailerPage = false } else if (morePage) { backFromMore = true; morePage = false } else if (inputsPage) { target = inputsRow; inputsPage = false } else if (btPage) { target = btRow; btPage = false } else if (haPage) { target = haRow; haPage = false } else if (phonePage) { target = phoneRow; phonePage = false } else if (widgetsPage) { target = widgetsRow; widgetsPage = false } else if (musicPage) { musicPage = false } else onClose() }

    val time by produceState(clockText(st.clock24h), st.clock24h) { while (true) { value = clockText(st.clock24h); delay(5_000) } }
    val date by produceState(longDate(), Unit) { while (true) { value = longDate(); delay(60_000) } }
    val wx by app.weather.now.collectAsState()
    // The next prayer (st.menuPrayer): the weather city's place found once (off the main thread), the line every 20 s.
    val prayerLine by produceState<String?>(null, st.menuPrayer, st.weatherPlace, st.clock24h) {
        if (!st.menuPrayer) { value = null; return@produceState }
        var at: Pair<Double, Double>? = null
        while (true) {
            if (at == null) at = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { runCatching { app.weather.coords() }.getOrNull() }
            value = at?.let { (la, lo) -> runCatching { nextPrayerLine(st, la, lo) }.getOrNull() }
            delay(if (at == null) 30_000 else 20_000)
        }
    }
    // The VPN (the menu's row and the TV info): on / off at once, its country through the network, again every 5 s.
    val vpnOn by com.glasslauncher.tv.data.Vpn.on.collectAsState()
    val vpnCountry by com.glasslauncher.tv.data.Vpn.country.collectAsState()
    val vpnBusy by com.glasslauncher.tv.data.Vpn.busy.collectAsState()
    androidx.compose.runtime.LaunchedEffect(st.menuVpn, st.menuSys && st.sysVpn) {
        if (!st.menuVpn && !(st.menuSys && st.sysVpn)) return@LaunchedEffect
        while (true) { kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { com.glasslauncher.tv.data.Vpn.refresh(app, true) }; delay(5_000) }
    }
    // The Bluetooth devices connected (TV info), the remote left out: read through TV access while the menu is open.
    val btList by com.glasslauncher.tv.data.Bluetooth.list.collectAsState()
    androidx.compose.runtime.LaunchedEffect(st.menuSys && st.sysBt) {
        if (!(st.menuSys && st.sysBt)) return@LaunchedEffect
        // (Only where TV access has worked: it would otherwise ask the TV for it; every 30 s, each reading starts a program.)
        while (true) { if (com.glasslauncher.tv.data.LocalShell.worked(app)) kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { com.glasslauncher.tv.data.Bluetooth.refresh(app) }; delay(30_000) }
    }
    // The TV's numbers, every few seconds while the menu is open.
    // The last numbers show with the menu at once; the quick ones (RAM, storage, IP) are read straight away,
    // CPU and GPU (through ADB, about a second) follow.
    val sys by produceState(if (st.menuSys) com.glasslauncher.tv.data.SystemInfo.latest else null, st.menuSys) {
        if (!st.menuSys) { value = null; return@produceState }
        value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { com.glasslauncher.tv.data.SystemInfo.read(app, false) }
        while (true) {
            value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                com.glasslauncher.tv.data.SystemInfo.read(app, st.sysCpu || st.sysGpu)
            }
            delay(3_000)
        }
    }

    Box(
        modifier
            .onFocusChanged { inside = it.hasFocus }
            // (Never down over the dock or the cards above it: with many rows on (or a large menu size) it ran off the
            // screen's bottom, the last rows out of reach, and the dock showed through it. Its rows scroll instead.)
            .padding(top = (14 * s).dp, end = (22 * s).dp, bottom = maxOf(14 * s, bottom).dp)
            .width((272 * s).dp)
            .graphicsLayer {
                alpha = enter.value
                translationX = (1f - enter.value) * 40 * s * density
                val k = 0.96f + 0.04f * enter.value; scaleX = k; scaleY = k
                transformOrigin = androidx.compose.ui.graphics.TransformOrigin(1f, 0f)
            },
    ) {
        SkinPanel(Modifier.fillMaxWidth(), radius = (24 * s).dp, style = style, darken = 0.25f, darkInk = light) {
            Column(Modifier.fillMaxWidth().padding((14 * s).dp)) {
                // A greeting for the profile in use, with its picture (Settings → Menu & themes → Greeting). It goes with
                // the settings button just above and never says the same thing twice: a button that already reads
                // "Hello" leaves the name only, and a button that is the profile's picture leaves the words only.
                val who = remember { com.glasslauncher.tv.data.Profiles.let { P -> P.known(ctx).firstOrNull { it.id == P.active(ctx) } } }
                val greet = if (st.menuHello && who != null && who.name.isNotBlank()) menuGreeting(st.settingsIcon, com.glasslauncher.tv.data.I18n.tr("Hello, {n}"), who.name) else null
                if (greet != null && who != null) {
                    Row(Modifier.fillMaxWidth().padding(start = (6 * s).dp, end = (6 * s).dp, top = (2 * s).dp, bottom = (10 * s).dp), verticalAlignment = Alignment.CenterVertically) {
                        if (greet.second) { Face(app, who, Modifier.size((26 * s).dp), letter = (12 * s).sp); Spacer(Modifier.width((9 * s).dp)) }
                        Plain(greet.first, color = ink, fontSize = (15 * s).sp, fontWeight = FontWeight.SemiBold, maxLines = 1,
                            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis, own = true)
                    }
                }
                // Header: time and date, weather on the right.
                if (st.menuClock || st.menuDate || st.menuWeather) Row(Modifier.fillMaxWidth().padding(start = (6 * s).dp, end = (6 * s).dp, top = (2 * s).dp), verticalAlignment = Alignment.Top) {
                    Column(Modifier.weight(1f)) {
                        if (st.menuClock) Text(clockAnnotated(time, 0.5f), color = ink, fontSize = (30 * s).sp, fontWeight = FontWeight.Light, letterSpacing = (-0.5f * s).sp)
                        if (st.menuDate) Text(date, color = soft, fontSize = (10 * s).sp, fontWeight = FontWeight.Medium)
                    }
                    val w = wx
                    if (st.menuWeather && w != null) Column(horizontalAlignment = Alignment.End) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            WeatherIcon(w.icon, Modifier.size((18 * s).dp), ink)
                            Spacer(Modifier.width((5 * s).dp))
                            Text(w.temp(st.weatherF), color = ink, fontSize = (22 * s).sp, fontWeight = FontWeight.Light)
                        }
                        if (w.condition.isNotBlank()) Text(w.condition, color = soft, fontSize = (9.5f * s).sp, fontWeight = FontWeight.Medium)
                    }
                }
                val w = wx
                if (st.menuWeather && w != null) {
                    fun t(c: Double) = if (c.isNaN()) "–" else ((if (st.weatherF) c * 9 / 5 + 32 else c).roundToInt().toString() + "°")
                    val bits = buildList {
                        if (st.menuCity) add(w.city)
                        if (!w.hiC.isNaN()) add(highLow(t(w.hiC), t(w.loC), " "))
                        if (!w.feelsC.isNaN()) add(com.glasslauncher.tv.data.I18n.say("Feels {n}", t(w.feelsC)))
                        if (w.humidity >= 0) add("${w.humidity}%")
                        if (!w.windKmh.isNaN()) add("${w.windKmh.roundToInt()} km/h")
                    }
                    if (bits.isNotEmpty()) Text(bits.joinToString("  ·  "), color = soft, fontSize = (8.5f * s).sp, fontWeight = FontWeight.Medium,
                        modifier = Modifier.padding(start = (6 * s).dp, end = (6 * s).dp, top = (6 * s).dp), maxLines = 2)
                } else if (st.menuCity && st.menuWeather) Text(st.weatherPlace, color = soft, fontSize = (8.5f * s).sp, modifier = Modifier.padding(start = (6 * s).dp, top = (6 * s).dp))
                // (One line under the time and the weather: the name and time are the app's own words, the rest translated.)
                prayerLine?.let { Plain(it, color = soft, fontSize = (8.5f * s).sp, fontWeight = FontWeight.Medium, maxLines = 1,
                    modifier = Modifier.padding(start = (6 * s).dp, end = (6 * s).dp, top = (5 * s).dp)) }
                sys?.let { y ->
                    val bits = buildList {
                        if (st.sysIp && y.ip.isNotBlank()) add("IP" to y.ip)
                        if (st.sysCpu && y.cpu >= 0) add("CPU" to ("${y.cpu}%" + if (y.tempC > 0) " · ${y.tempC}°" else ""))
                        if (st.sysGpu && y.gpu.isNotBlank()) add("GPU" to y.gpu)
                        if (st.sysRam && y.ramTotal > 0) add("RAM" to "${com.glasslauncher.tv.data.SystemInfo.gb(y.ramUsed)} / ${com.glasslauncher.tv.data.SystemInfo.gb(y.ramTotal)}")
                        if (st.sysStorage && y.storeTotal > 0) add("Storage" to "${com.glasslauncher.tv.data.SystemInfo.gb(y.storeUsed)} / ${com.glasslauncher.tv.data.SystemInfo.gb(y.storeTotal)}")
                        if (st.sysNet && y.net.isNotBlank()) add("Network" to y.net)
                        if (st.sysVpn) add("VPN" to vpnText(vpnOn, vpnCountry))
                        if (st.sysBt) btList.filter { it.connected && !it.remote && (it.kind and 0x1F00) != 0x0500 }.map { it.name }.takeIf { it.isNotEmpty() }
                            ?.let { add("BT" to it.joinToString(", ")) }
                    }
                    if (bits.isNotEmpty()) Column(Modifier.padding(start = (6 * s).dp, end = (6 * s).dp, top = (8 * s).dp)) {
                        bits.chunked(2).forEach { pair ->
                            Row(Modifier.fillMaxWidth().padding(vertical = (1.5f * s).dp)) {
                                pair.forEach { (k, v) ->
                                    Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
                                        Text(k, color = soft, fontSize = (8 * s).sp, fontWeight = FontWeight.SemiBold, letterSpacing = (0.6f * s).sp)
                                        Box(Modifier.padding(horizontal = (5 * s).dp).width(0.8.dp).height((9 * s).dp).background(ink.copy(alpha = 0.3f)))
                                        Text(v, color = ink, fontSize = (8.5f * s).sp, fontWeight = FontWeight.Medium, maxLines = 1)
                                    }
                                }
                                if (pair.size == 1) Spacer(Modifier.weight(1f))
                            }
                        }
                    }
                }
                if (st.menuClock || st.menuDate || st.menuWeather || sys != null) {
                    Spacer(Modifier.height((12 * s).dp))
                    Box(Modifier.fillMaxWidth().padding(horizontal = (6 * s).dp).height(0.6.dp).background(ink.copy(alpha = 0.14f)))
                    Spacer(Modifier.height((8 * s).dp))
                }

                // (Only the page's rows scroll: the clock, the weather and the TV's numbers stay at the top. With the whole
                // menu scrolling, going down and back up left the clock cut off at the top, his photo. Each page starts
                // at its top.)
                val pageScroll = remember(themes, bgPage, camPage, saverPage, saverSub, libPage, trailerPage, inputsPage, btPage, haPage, musicPage, phonePage, widgetsPage, morePage) { androidx.compose.foundation.ScrollState(0) }
                // (Never a row cut in half at the bottom, his photo: the rows' part is as tall as the whole rows that fit,
                // the bottom of each row known from where it was placed (MenuEdges); the rest scrolls.)
                val edges = remember(pageScroll) { androidx.compose.runtime.mutableStateMapOf<String, Float>() }
                val content = remember(pageScroll) { arrayOfNulls<androidx.compose.ui.layout.LayoutCoordinates>(1) }
                Column(Modifier.fillMaxWidth().weight(1f, fill = false)
                    .layout { m, c ->
                        val all = edges.values.maxOrNull() ?: 0f
                        val fit = if (c.hasBoundedHeight && all > c.maxHeight) edges.values.filter { it <= c.maxHeight }.maxOrNull() else null
                        val p = m.measure(if (fit != null) c.copy(maxHeight = fit.toInt().coerceAtLeast(c.minHeight)) else c)
                        layout(p.width, p.height) { p.place(0, 0) }
                    }
                    .verticalScroll(pageScroll)
                    .onPlaced { content[0] = it }) {
                androidx.compose.runtime.CompositionLocalProvider(LocalMenuEdges provides MenuEdges(edges, content)) {
                if (musicPage) {
                    MusicMenuPage(app, s, light, reqs[0], onBack = { musicPage = false }, onApps = {
                        val apps = installedMusicApps(ctx)
                        if (apps.isEmpty()) toast(ctx, "No music app on this TV") else { onClose(); openMusicApp(ctx, apps.first().first) }
                    })
                } else if (btPage) {
                    // The paired devices: OK connects or disconnects one (through the TV's own shell).
                    val devs by com.glasslauncher.tv.data.Bluetooth.list.collectAsState()
                    val problem by com.glasslauncher.tv.data.Bluetooth.problem.collectAsState()
                    val busy by com.glasslauncher.tv.data.Bluetooth.busy.collectAsState()
                    val scope = androidx.compose.runtime.rememberCoroutineScope()
                    // Disconnecting asks for a second OK: one press by mistake on the speakers the sound goes through
                    // left the TV without sound and stuck (Reddit).
                    var confirm by remember { mutableStateOf<String?>(null) }
                    LaunchedEffect(confirm) { if (confirm != null) { delay(4000); confirm = null } }
                    LaunchedEffect(Unit) { while (true) { kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { com.glasslauncher.tv.data.Bluetooth.refresh(app) }; delay(4000) } }
                    Text("Bluetooth", color = soft, fontSize = (9 * s).sp, fontWeight = FontWeight.SemiBold, letterSpacing = (0.8f * s).sp,
                        modifier = Modifier.padding(start = (10 * s).dp, bottom = (4 * s).dp))
                    val back = { target = btRow; btPage = false }
                    val opts = buildList<Triple<String, String, () -> Unit>> {
                        devs.forEach { d ->
                            val state = when {
                                busy == d.address -> if (d.connected) "Disconnecting…" else "Connecting…"
                                confirm == d.address -> "OK again to disconnect"
                                d.connected -> "Connected" + (if (d.battery in 0..100) " · ${d.battery} %" else "")
                                else -> "Off"
                            }
                            add(Triple(d.name, state) {
                                if (busy != null) Unit
                                else if (d.connected && d.remote) toast(ctx, "The remote stays connected")
                                else if (d.connected && confirm != d.address) confirm = d.address
                                else { confirm = null; scope.launch(kotlinx.coroutines.Dispatchers.IO) { com.glasslauncher.tv.data.Bluetooth.toggle(app, d) } }
                            })
                        }
                        add(Triple("Pair a new device", "") {
                            onClose()
                            // The TV's own pairing page (only the TV's shell may open it), else its settings.
                            Bg.io("glass-bt-pair") {
                                if (com.glasslauncher.tv.data.LocalShell.run(app, "am start -a com.google.android.intent.action.CONNECT_INPUT").isFailure)
                                    android.os.Handler(android.os.Looper.getMainLooper()).post { open(ctx, android.provider.Settings.ACTION_BLUETOOTH_SETTINGS) }
                            }
                        })
                    }
                    problem?.let { Text(it, color = soft, fontSize = (8.5f * s).sp, modifier = Modifier.padding(horizontal = (10 * s).dp, vertical = (4 * s).dp)) }
                    opts.forEachIndexed { i, (label, value, act) ->
                        MenuRow(s, light, label, value, modifier = Modifier.focusRequester(reqs[i]), onFocused = { current = i },
                            first = i == 0, last = i == opts.lastIndex, onLeft = back,
                            glyph = { c -> glyph(if (i == opts.lastIndex) "bluetooth" else if (value.startsWith("Connected")) "dotOn" else "dotOff", c) },
                            onClick = { target = i; act() })
                    }
                } else if (haPage) {
                    // Home Assistant's devices chosen for this page: what each does now, OK does its main thing (a list of
                    // its controls where it has more than one).
                    val net = com.glasslauncher.tv.net.HaHome
                    val favs = st.haFavs.take(34)
                    androidx.compose.runtime.DisposableEffect(favs) { favs.forEach { net.watch(app, it, true); net.refresh(app, it) }; onDispose { favs.forEach { net.watch(app, it, false) } } }
                    Text("Home", color = soft, fontSize = (9 * s).sp, fontWeight = FontWeight.SemiBold, letterSpacing = (0.8f * s).sp,
                        modifier = Modifier.padding(start = (10 * s).dp, bottom = (4 * s).dp))
                    val back = { target = haRow; haPage = false }
                    if (!net.ready(app)) Text("Not linked yet: OK below shows a code to scan with your phone", color = soft, fontSize = (8.5f * s).sp, modifier = Modifier.padding(horizontal = (10 * s).dp, vertical = (4 * s).dp))
                    else if (favs.isEmpty()) Text("No devices here yet: choose some below", color = soft, fontSize = (8.5f * s).sp, modifier = Modifier.padding(horizontal = (10 * s).dp, vertical = (4 * s).dp))
                    val n = favs.size
                    favs.forEachIndexed { i, id -> androidx.compose.runtime.key(id) {
                        val e = net.state(id).value
                        val dom = id.substringBefore('.')
                        // (OK: its main thing; ▶: everything it can do. A lock's OK opens the list: unlocking is a choice there.)
                        val many = net.adjusts(e) || dom == "lock" || dom == "cover" || dom == "media_player" || dom == "climate"
                        val controls = { target = i; haControls(app, id) { pickList = it } }
                        MenuRow(s, light, net.raw(e?.name ?: net.nameOf(id)), net.words(e), chevron = many, modifier = Modifier.focusRequester(reqs[i]), onFocused = { current = i },
                            first = i == 0, last = false, onLeft = back,
                            glyph = { c -> glyph(if (e?.on == true && !e.gone) "dotOn" else "dotOff", c) },
                            onClick = { target = i; if (dom == "lock") controls() else if (net.acts(id)) net.primary(app, id) },
                            onRight = if (many) controls else null)
                    } }
                    // (Not linked: the same row links it, by the phone's sign-in.)
                    if (!net.ready(app)) MenuRow(s, light, "Link Home Assistant", "", chevron = true, modifier = Modifier.focusRequester(reqs[0]), onFocused = { current = 0 },
                        first = true, last = true, onLeft = back, glyph = { c -> glyph("ha", c) },
                        onClick = { target = 0
                            val link = com.glasslauncher.tv.net.HaLink
                            val u = link.begin(app)
                            if (u == null) toast(ctx, "The TV has no network address")
                            else pickList = QrCodeDialog("Link Home Assistant", u, link.status, "Your phone opens Home Assistant's own sign-in page. This closes by itself.", progress = true, onGone = { link.end(app) }) })
                    else MenuRow(s, light, "Choose devices", "$n", chevron = true, modifier = Modifier.focusRequester(reqs[n]), onFocused = { current = n },
                        first = n == 0, last = true, onLeft = back, glyph = { c -> glyph("plus", c) },
                        onClick = { target = n; haPicker(app, "On the Home page", { pickList = it }, ticked = { st.haFavs.toSet() }) { e ->
                            val l = st.haFavs; st.haFavs = if (e.id in l) l - e.id else l + e.id } })
                } else if (inputsPage) {
                    // The TV's inputs as tiles like the dock's icons (their dock icon when one was chosen).
                    val inputs by com.glasslauncher.tv.data.Inputs.list.collectAsState()
                    LaunchedEffect(Unit) { kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { com.glasslauncher.tv.data.Inputs.refresh(app) } }
                    Text("Inputs", color = soft, fontSize = (9 * s).sp, fontWeight = FontWeight.SemiBold, letterSpacing = (0.8f * s).sp,
                        modifier = Modifier.padding(start = (10 * s).dp, bottom = (6 * s).dp))
                    if (inputs.isEmpty()) {
                        Text("No inputs found. On a TV they come from its own list; on a box like the Google TV Streamer from HDMI-CEC (allow TV access: Glassio settings → System).",
                            color = soft, fontSize = (9 * s).sp, modifier = Modifier.padding(horizontal = (10 * s).dp, vertical = (6 * s).dp)
                                .focusRequester(reqs[0]).tvPress(onKey = { ev -> if (ev.type == KeyEventType.KeyDown && ev.key == Key.DirectionLeft) { target = inputsRow; inputsPage = false; true } else false }, onClick = {}))
                    }
                    inputs.take(16).chunked(2).forEachIndexed { r, pair ->
                        Row(Modifier.fillMaxWidth().padding(bottom = (8 * s).dp), horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy((8 * s).dp)) {
                            pair.forEachIndexed { c, input ->
                                val idx = r * 2 + c
                                InputTile(app, input, s, light, Modifier.weight(1f).focusRequester(reqs[idx]),
                                    onLeft = if (c == 0) ({ target = inputsRow; inputsPage = false }) else null) {
                                    onClose(); com.glasslauncher.tv.data.Inputs.open(ctx, input.id)
                                }
                            }
                            if (pair.size == 1) Spacer(Modifier.weight(1f))
                        }
                    }
                } else if (widgetsPage) {
                    Text("Widgets", color = soft, fontSize = (9 * s).sp, fontWeight = FontWeight.SemiBold, letterSpacing = (0.8f * s).sp,
                        modifier = Modifier.padding(start = (10 * s).dp, bottom = (6 * s).dp))
                    val back = { target = widgetsRow; widgetsPage = false }
                    // Controls only (his ask): the board, the store, Widget home.
                    // (In order, his ask: the board and the store; the home screen; the icon and its row; the look; the alerts.)
                    val pinNames = listOf(0 to "Off", 5 to "Every 5 min", 15 to "Every 15 min", 30 to "Every 30 min", 60 to "Every hour")
                    val opts = listOf<Triple<String, String, () -> Unit>>(
                        Triple("All widgets", "${Widgets.boardList(st).size}") { onClose(); WidgetsUi.open(ctx as? android.app.Activity, 350) },
                        Triple("Widget store", "${Widgets.KINDS.size} ›") {
                            pickList = PickDialog("Widget store", "OK adds it to the board", Widgets.KINDS.map { k -> PickRow(k.name, k.what, { "＋" }) { Widgets.add(st, k.key); toast(ctx, com.glasslauncher.tv.data.I18n.tr(k.name) + " · " + com.glasslauncher.tv.data.I18n.tr("added")) } }, st.menuStyle)
                        },
                        Triple("Widget home", if (st.widgetsHomeMode) "On" else "Off") { st.widgetsHomeMode = !st.widgetsHomeMode; if (st.widgetsHomeMode) onClose() },
                        // The home screen: what is pinned there, and whether it changes by itself.
                        Triple("On the home screen", "${Widgets.list(st).count { Widgets.kind(it.kind).mini && Widgets.pinned(it) }} ›") {
                            pickList = PickDialog("On the home screen", "Small at the top left, two at most · OK pins or unpins", pinRows(app), st.menuStyle)
                        },
                        // (Only while a camera is pinned: which camera it shows.)
                    ) + listOfNotNull(
                        LiveAlerts.pinnedCam(st)?.let { Triple<String, String, () -> Unit>("Pinned camera", LiveAlerts.pinnedCamName(st)) { LiveAlerts.nextPinnedCam(app) } },
                    ) + listOf<Triple<String, String, () -> Unit>>(
                        Triple("Change them by themselves", pinNames.firstOrNull { it.first == st.widgetsPinShuffle }?.second ?: "Off") {
                            val l = pinNames.map { it.first }; st.widgetsPinShuffle = l[(l.indexOf(st.widgetsPinShuffle) + 1).mod(l.size)] },
                        // The dock's icon and its row.
                        Triple("Icon in the dock", if (st.widgetsDock) "On" else "Off") { st.widgetsDock = !st.widgetsDock; if (st.widgetsDock) app.apps.placeNearFront(WidgetsUi.DOCK_PKG); app.apps.reload() },
                        Triple("The icon shows", if (st.widgetsDockPage == "row") "A row above the dock" else "The board on OK") { st.widgetsDockPage = if (st.widgetsDockPage == "row") "board" else "row" },
                        // The look.
                        Triple("Look of the widgets", Widgets.LOOKS.firstOrNull { it.first == st.widgetsLook }?.second ?: "") {
                            val keys = Widgets.LOOKS.map { it.first }; st.widgetsLook = keys[(keys.indexOf(st.widgetsLook) + 1).mod(keys.size)] },
                        // (The board's and the row's sizes apart, his ask: one size for both moved the row with the board.)
                        Triple("Board size", sizeName(st.widgetsScale)) {
                            st.widgetsScale = when { st.widgetsScale > 0.9f -> 0.82f; st.widgetsScale > 0.75f -> 0.68f; else -> 1f } },
                        Triple("Row size", sizeName(st.widgetsRowScale)) {
                            st.widgetsRowScale = when { st.widgetsRowScale > 0.9f -> 0.82f; st.widgetsRowScale > 0.75f -> 0.68f; else -> 1f } },
                        Triple("Writing size", textName(st.widgetsText)) {
                            st.widgetsText = when { st.widgetsText < 1.1f -> 1.25f; st.widgetsText < 1.35f -> 1.45f; else -> 1f } },
                        Triple("Solid writing", if (st.widgetsSolid) "On" else "Off") { st.widgetsSolid = !st.widgetsSolid },
                        Triple("▼ on the screensaver", downName(st)) { nextDown(st) },
                        Triple("Moving widgets", motionName(st.widgetsMotion)) { st.widgetsMotion = when (st.widgetsMotion) { "all" -> "selected"; "selected" -> "off"; else -> "all" } },
                        Triple("Page behind the board", "${(st.widgetsDim * 100).roundToInt()} %") { st.widgetsDim = (((st.widgetsDim * 20).roundToInt() + 2) % 20) / 20f },
                        Triple("Widgets on the screensaver", if (st.widgetsOnSaver) "On" else "Off") { st.widgetsOnSaver = !st.widgetsOnSaver },
                        Triple("Row above every app", if (st.widgetsRowAlways) "On" else "Off") { st.widgetsRowAlways = !st.widgetsRowAlways },
                        Triple("▶ at the dock's end opens the board", if (st.widgetsEdgeEnter) "On" else "Off") { st.widgetsEdgeEnter = !st.widgetsEdgeEnter },
                        Triple("◀ at the dock's start opens the board", if (st.widgetsEdgeEnterLeft) "On" else "Off") { st.widgetsEdgeEnterLeft = !st.widgetsEdgeEnterLeft },
                        Triple("▶ at the edge leaves the board", if (st.widgetsEdgeExit) "On" else "Off") { st.widgetsEdgeExit = !st.widgetsEdgeExit },
                        Triple("Over other apps", if (st.widgetsOverApps) "On" else "Off") { st.widgetsOverApps = !st.widgetsOverApps },
                        // The live alerts (#72; always here: choosing one with no such widget adds it).
                        Triple("Match alerts", LiveAlerts.matchModeName(st)) { LiveAlerts.nextMatchMode(app) },
                        Triple("Prayer alerts", LiveAlerts.prayerModeName(st)) { LiveAlerts.nextPrayerMode(app) },
                        Triple("Match alert on screen", LiveAlerts.secsName(st, "matches")) { LiveAlerts.nextSecs(app, "matches") },
                        Triple("Prayer alert on screen", LiveAlerts.secsName(st, "prayer")) { LiveAlerts.nextSecs(app, "prayer") },
                        Triple("Test an alert", "Goal · Prayer") { LiveAlerts.testMatch(app); LiveAlerts.testPrayer(app) },
                    )
                    opts.forEachIndexed { i, (label, value, act) ->
                        MenuRow(s, light, label, value, modifier = Modifier.focusRequester(reqs[i]), onFocused = { current = i },
                            first = i == 0, last = i == opts.lastIndex, onLeft = back,
                            glyph = { c -> glyph(if (i == 0) "widgets" else if (value == "On") "dotOn" else if (value == "Off") "dotOff" else "more", c) }, onClick = { target = i; act() })
                    }
                } else if (phonePage) {
                    Text("Manage from phone", color = soft, fontSize = (9 * s).sp, fontWeight = FontWeight.SemiBold, letterSpacing = (0.8f * s).sp,
                        modifier = Modifier.padding(start = (10 * s).dp, bottom = (6 * s).dp))
                    val back = { target = phoneRow; phonePage = false }
                    var qr by remember { mutableStateOf<androidx.compose.ui.graphics.ImageBitmap?>(null) }
                    var failed by remember { mutableStateOf(false) }
                    var keep by remember { mutableIntStateOf(com.glasslauncher.tv.net.PhoneHost.keepNow(app)) }
                    fun show(u: String?) { qr = u?.let { com.glasslauncher.tv.net.Net.qr(it, 360).asImageBitmap() }; failed = u == null }
                    DisposableEffect(Unit) {
                        val job = app.scope.launch(kotlinx.coroutines.Dispatchers.IO) { val u = com.glasslauncher.tv.net.PhoneHost.start(app); kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) { show(u) } }
                        onDispose { job.cancel(); com.glasslauncher.tv.net.PhoneHost.leave(app) }
                    }
                    Box(Modifier.fillMaxWidth().padding(vertical = (4 * s).dp), contentAlignment = Alignment.Center) {
                        val code = qr
                        if (code != null) Image(code, "QR code", Modifier.size((132 * s).dp).clip(RoundedCornerShape((10 * s).dp)))
                        else if (failed) Text("The TV is not on a network, so the phone page can't start.", color = soft, fontSize = (9 * s).sp)
                        else Spacer(Modifier.size((132 * s).dp))
                    }
                    Text("Scan with your phone (same Wi-Fi) and change any setting there", color = soft, fontSize = (8.5f * s).sp,
                        modifier = Modifier.padding(start = (10 * s).dp, end = (10 * s).dp, bottom = (6 * s).dp))
                    // How long the page stays on after the menu closes; OK goes to the next choice (Always last).
                    MenuRow(s, light, "Keep the page on", com.glasslauncher.tv.net.PhoneHost.keepLabel(keep),
                        modifier = Modifier.focusRequester(reqs[0]), onFocused = { current = 0 },
                        first = true, last = true, onLeft = back,
                        glyph = { c -> glyph(if (keep < 0) "dotOn" else "dotOff", c) },
                        onClick = {
                            target = 0
                            val K = com.glasslauncher.tv.net.PhoneHost.KEEP
                            val next = K[(K.indexOf(keep).coerceAtLeast(0) + 1).mod(K.size)]
                            keep = next
                            app.scope.launch(kotlinx.coroutines.Dispatchers.IO) { val u = com.glasslauncher.tv.net.PhoneHost.setKeep(app, next); kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) { show(u) } }
                        })
                } else if (camPage) {
                    val cam = cams.getOrNull(camIndex.mod(cams.size.coerceAtLeast(1)))
                    Text("Camera" + (if (cams.size > 1) "  ·  ◀ ▶" else "") + "  ·  OK: multi-view", color = soft, fontSize = (9 * s).sp, fontWeight = FontWeight.SemiBold, letterSpacing = (0.8f * s).sp,
                        modifier = Modifier.padding(start = (10 * s).dp, bottom = (6 * s).dp))
                    // The card itself takes focus: ◀ ▶ switch cameras, Back returns.
                    Box(Modifier.fillMaxWidth().aspectRatio(16f / 9f).focusRequester(reqs[0]).onFocusChanged { }
                        .tvPress(onKey = { ev ->
                            when {
                                ev.type != KeyEventType.KeyDown -> false
                                ev.key == Key.DirectionRight -> { camIndex++; true }
                                ev.key == Key.DirectionLeft -> { if (cams.size > 1) camIndex-- else { target = camRow; camPage = false }; true }
                                ev.key == Key.DirectionDown -> { runCatching { reqs[1].requestFocus() }; true }
                                ev.key == Key.DirectionUp -> true
                                else -> false
                            }
                        }, onClick = {
                            // OK again: multi-view in the middle of the screen (up to four cameras).
                            onClose(); com.glasslauncher.tv.MultiHost.toggle(bottom = false)
                        })) {
                        if (cam != null) androidx.compose.runtime.key(cam.url) { CameraView(cam, s, Modifier.fillMaxSize()) }
                    }
                    Spacer(Modifier.height((6 * s).dp))
                    // The cameras page (#30): the multi-view cameras filling the screen, until Back.
                    // (Not "first": Up goes back to the camera's card above it.)
                    MenuRow(s, light, "Whole screen", "", modifier = Modifier.focusRequester(reqs[1]),
                        first = false, last = true, onLeft = { target = camRow; camPage = false },
                        glyph = { c -> glyph("camera", c) }, onClick = {
                            onClose(); com.glasslauncher.tv.MultiHost.toggle(bottom = false, full = true)
                        })
                } else if (libPage) {
                    // The video library: one for the screensaver and a video background (as Settings → Videos). Opened from
                    // either page; Back goes back to it.
                    // (A row's height: scrolled to the bottom, a shorter heading left the top row cut in half.)
                    Box(Modifier.height((34 * s).dp), contentAlignment = Alignment.BottomStart) {
                        Text("Sources", color = soft, fontSize = (9 * s).sp, fontWeight = FontWeight.SemiBold, letterSpacing = (0.8f * s).sp,
                            modifier = Modifier.padding(start = (10 * s).dp, bottom = (4 * s).dp))
                    }
                    val back = { target = libRow; libPage = false }
                    val VS = com.glasslauncher.tv.saver.AerialSource
                    val keyed = listOfNotNull((VS.PEXELS to "Pexels").takeIf { st.pexelsKey.isNotBlank() }, (VS.PIXABAY to "Pixabay").takeIf { st.pixabayKey.isNotBlank() })
                    val all = VS.SOURCES.map { it.key to it.name } + keyed +
                        com.glasslauncher.tv.data.PjPlugins.let { PJ -> PJ.list(app).filter { PJ.givesVideos(app, it.key) }.map { it.key to it.name } }
                    val yts = st.aerialUrls.filter { VS.isYoutube(it) }
                    val lib = buildList<Triple<String, String, () -> Unit>> {
                        // Where they come from.
                        add(Triple("Collections", "${all.count { it.first in st.saverSources }} / ${all.size} ›") {
                            pickList = PickDialog("Collections", "The screensaver and the background play the same ones", all.map { (k, name) -> PickRow(name, "", { if (k in st.saverSources) "✓" else "" }) {
                                st.saverSources = if (k in st.saverSources) st.saverSources - k else (st.saverSources + k).distinct(); st.saverPick = "" } }, st.menuStyle) })
                        if (keyed.any { it.first in st.saverSources }) add(Triple("Video words", com.glasslauncher.tv.data.Photos.topicName(st.pexelsQuery) + " ›") {
                            pickList = PickDialog("Video words", keyed.joinToString(" · ") { it.second }, VS.WORDS.map { w -> PickRow(com.glasslauncher.tv.data.Photos.topicName(w), "", { if (st.pexelsQuery == w) "✓" else "" }) { st.pexelsQuery = w; st.saverPick = "" } }, st.menuStyle) })
                        add(Triple("My videos", if (st.saverMine) "On" else "Off") { st.saverMine = !st.saverMine; st.saverPick = "" })
                        if (!com.glasslauncher.tv.data.Store.PLAY && yts.isNotEmpty()) add(Triple("YouTube lists", "${yts.count { it !in st.saverYtOff }} / ${yts.size} ›") {
                            pickList = PickDialog("YouTube lists", "", yts.map { u -> PickRow(com.glasslauncher.tv.ui.videoName(u), "", { if (u !in st.saverYtOff) "✓" else "" }) {
                                st.saverYtOff = if (u in st.saverYtOff) st.saverYtOff - u else (st.saverYtOff + u).distinct(); st.saverPick = "" } }, st.menuStyle) })
                        // How they play.
                        add(Triple("Shuffle", if (st.saverShuffle) "On" else "Off") { st.saverShuffle = !st.saverShuffle })
                        add(Triple("Fade between videos", if (st.saverFade) "On" else "Off") { st.saverFade = !st.saverFade })
                        add(Triple("Quality", VS.QUALITIES.firstOrNull { it.first == st.saverQuality }?.second?.substringBefore(" (") ?: st.saverQuality) {
                            val q = VS.QUALITIES.map { it.first }
                            st.saverQuality = q[(q.indexOf(st.saverQuality).coerceAtLeast(0) + 1).mod(q.size)]; st.ownPerf("saverQuality")
                        })
                        // The ones you keep.
                        add(Triple("Lock & release", if (st.saverLock) "On" else "Off") { st.saverLock = !st.saverLock })
                        if (st.saverLock) add(Triple("Only locked videos", if (st.saverLockedOnly) "On" else "Off · ${st.saverLocked.size}") { st.saverLockedOnly = !st.saverLockedOnly })
                    }.let { l -> ordered("lib", l) { it.first } }
                    val libNames = lib.map { it.first }
                    lib.forEachIndexed { j, (label, value, act) ->
                        val at = (0 + j).coerceAtMost(reqs.lastIndex)
                        androidx.compose.runtime.key(label) {
                            MenuRow(s, light, label, value, modifier = Modifier.focusRequester(reqs[at]), onFocused = { current = at },
                                first = 0 + j == 0, last = j == lib.lastIndex, onLeft = back,
                                glyph = { c -> glyph(if (value == "On" || value.startsWith("On ·") || value == "✓" || value == "♥") "dotOn" else if (value == "Off" || value.startsWith("Off ·") || value.isEmpty() || value == "♡") "dotOff" else "more", c) },
                                onClick = { target = at; act() }, order = rowOrder("lib", libNames, label, at))
                        }
                    }
                } else if (bgPage) {
                    Text("Background", color = soft, fontSize = (9 * s).sp, fontWeight = FontWeight.SemiBold, letterSpacing = (0.8f * s).sp,
                        modifier = Modifier.padding(start = (10 * s).dp, bottom = (4 * s).dp))
                    val back = { target = bgRow; bgPage = false }
                    // The kinds of background side by side; what goes with the one in use under them, in groups: where it
                    // comes from, the clock, what shows over it.
                    val bgGlyph = mapOf("carousel" to "library", "image" to "background", "photos" to "saver", "aerial" to "trailer")
                    MenuChips(s, light, BG_MODES.map { (key, label) -> Chip(if (key == "carousel") "Titles" else label, bgKey(st.bgMode) == key) { c -> glyph(bgGlyph[key] ?: "dotOff", c) } }, reqs, back,
                        onFocused = { current = it }, onClick = { i ->
                            target = i
                            val key = BG_MODES[i].first
                            when {
                                key == "image" && st.bgImage.isBlank() -> toast(ctx, "Choose a picture first: Glassio settings → Background & screensaver → My pictures & videos")
                                key == "aerial" && st.bgMode == "video" -> {}
                                else -> st.bgMode = key
                            }
                        })
                    val n = BG_MODES.size
                    val P = com.glasslauncher.tv.data.Photos
                    val plays = st.bgMode == "aerial" || st.bgMode == "video"
                    val infoBg = st.bgMode == "photos" || st.bgMode == "aerial"
                    val small = infoBg && st.bgInfoClock
                    // Title backdrops: the carousel's own choices (his ask: its settings here, where it is chosen).
                    val titleRows = carouselMenuRows(app) { pickList = it }
                    val rows = (if (st.bgMode == "carousel") titleRows else buildList<Triple<String, String, () -> Unit>> {
                        // ── Where it comes from.
                        when (st.bgMode) {
                            "photos" -> {
                                add(Triple("Photos from", P.nameOf(app, st.photoSource).substringBefore(" (") + " ›") {
                                    pickList = PickDialog("Photos from", "", P.sources(app).map { (k, name) -> PickRow(name, when (k) { "unsplash" -> if (st.unsplashKey.isBlank()) "Needs its key (Settings)" else ""; "pexels" -> if (st.pexelsKey.isBlank()) "Needs its key (Settings)" else ""; "pixabay" -> if (st.pixabayKey.isBlank()) "Needs its key (Settings)" else "1280 px pictures"; "favs" -> "${st.photoFavs.size}"; else -> "" },
                                        { if (st.photoSource == k) "✓" else "" }) {
                                            // (A source without its key showed nothing new and said nothing: not taken, with the reason.)
                                            val need = P.missingKey(st, k)
                                            if (need != null) toast(ctx, com.glasslauncher.tv.data.I18n.say("{n} needs its free key first: Glassio settings → Background & screensaver → Photos, or Manage from phone", need))
                                            else if (k == "favs" && P.favCount(app) == 0) toast(ctx, "No favourite photos yet: ♥ one first")
                                            else { if (k == "favs" && st.photoSource != "favs") st.photoSourceWas = st.photoSource; st.photoSource = k } } }, st.menuStyle) })
                                if (st.photoSource in setOf("commons", "unsplash", "pexels", "pixabay")) add(Triple("Subject", P.topicName(st.photoTopic) + " ›") {
                                    pickList = PickDialog("Subject", "", P.topicsFor(st.photoSource).map { w -> PickRow(P.topicName(w), "", { if (st.photoTopic == w) "✓" else "" }) { st.photoTopic = w } }, st.menuStyle) })
                                add(Triple("Next photo", "") { CustomBackground.nextNow(st) })
                                // A wallpaper plugin's pictures: the buttons over them, and two of them each on or off (his ask).
                                // (Any other source has the last two, with a switch of its own that starts off.)
                                run {
                                    val pj = st.photoSource.startsWith(com.glasslauncher.tv.data.PjPlugins.PREFIX)
                                    val on = if (pj) st.pluginButtons else st.bgButtons
                                    add(Triple("Buttons over the picture", if (on) "On" else "Off") { if (pj) st.pluginButtons = !st.pluginButtons else st.bgButtons = !st.bgButtons })
                                    if (on) {
                                        add(Triple(if (pj) "Plugin's settings button" else "Settings button", if (st.pluginSettingsBtn) "On" else "Off") { st.pluginSettingsBtn = !st.pluginSettingsBtn })
                                        add(Triple("Next picture arrow", if (st.pluginNextBtn) "On" else "Off") { st.pluginNextBtn = !st.pluginNextBtn })
                                    }
                                }
                                // Favourite photos: ♥ the one on screen; *Only favourites* plays just them.
                                add(Triple("Favourite this photo", if (P.isFav(app, P.current.value)) "♥" else "♡") {
                                    P.toggleFavAsync(app) { r -> when (r) { true -> toast(ctx, "Added to your favourite photos (${st.photoFavs.size})"); false -> toast(ctx, "Taken out of your favourite photos"); null -> toast(ctx, "No photo on screen yet") } }
                                })
                                add(Triple("Only favourites", if (st.photoSource == "favs") "On · ${st.photoFavs.size}" else "Off") {
                                    if (st.photoSource != "favs" && P.favCount(app) == 0) toast(ctx, "No favourite photos yet: ♥ one first") else P.onlyFavs(st, st.photoSource != "favs")
                                })
                                add(Triple("Shuffle photos", if (st.photoShuffle) "On" else "Off") { st.photoShuffle = !st.photoShuffle })
                                add(Triple("New photo every", when (val e = st.photoEvery) { 0 -> "Never"; in 1..59 -> "$e s"; in 60..3599 -> "${e / 60} min"; else -> "${e / 3600} h" }) {
                                    val o = listOf(60, 300, 600, 1800, 3600, 21600, 0); st.photoEvery = o[(o.indexOf(st.photoEvery).coerceAtLeast(0) + 1).mod(o.size)] })
                            }
                            "image" -> {
                                add(Triple("Next picture", "") { CustomBackground.nextNow(st) })
                                add(Triple("Shuffle my pictures", if (st.bgImageShuffle) "On" else "Off") { st.bgImageShuffle = !st.bgImageShuffle })
                            }
                            else -> {
                                // Videos: what it plays (all, mine, one) in turn, the next one now, the library.
                                if (st.bgMode != "video") add(Triple("Sources", "›") { libFrom = "bg"; libRow = current; target = 0; libPage = true })
                                add(Triple("Plays", if (st.bgMode == "video") "One video" else if (st.saverPick.isNotBlank()) "The chosen video" else if (st.bgVideos == "mine") "My videos" else "All the videos") {
                                    // A video chosen with *Play one video only* made every choice here play that one (#55): the
                                    // first press only lets it go.
                                    if (st.saverPick.isNotBlank() && st.bgMode == "aerial") { st.saverPick = ""; return@Triple }
                                    st.saverPick = ""
                                    when (if (st.bgMode == "video") "one" else st.bgVideos) {
                                        "all" -> st.bgVideos = "mine"
                                        "mine" -> if (st.bgVideo.isNotBlank()) { st.bgVideoShuffle = false; st.bgMode = "video" } else st.bgVideos = "all"
                                        else -> { st.bgVideos = "all"; st.bgMode = "aerial" }
                                    }
                                })
                                add(Triple("Next video", "") { CustomBackground.nextNow(st) })
                                // (The settings button and the arrow over the video, above the dock: off until switched on.)
                                if (st.bgMode != "video") {
                                    add(Triple("Buttons over the video", if (st.bgButtons) "On" else "Off") { st.bgButtons = !st.bgButtons })
                                    if (st.bgButtons) {
                                        add(Triple("Settings button", if (st.pluginSettingsBtn) "On" else "Off") { st.pluginSettingsBtn = !st.pluginSettingsBtn })
                                        add(Triple("Next arrow", if (st.pluginNextBtn) "On" else "Off") { st.pluginNextBtn = !st.pluginNextBtn })
                                    }
                                }
                                if (st.bgMode == "aerial") {
                                    // (Right under Next video: it sat far down the page, and EB didn't find it, #55. Off, the
                                    // video on screen plays again and again.)
                                    add(Triple("Next video when one ends", if (st.bgShuffle) "On" else "Off") { st.bgShuffle = !st.bgShuffle })
                                    // The one on screen again and again, until ◀ ▶ or Next video (also from the screensaver's
                                    // held-OK menu, and it goes on after the screensaver, #55).
                                    add(Triple("Loop this video", if (CustomBackground.looping(st)) "On" else "Off") {
                                        if (CustomBackground.nowItem == null) toast(ctx, "No video on screen yet") else CustomBackground.toggleLoop(st) })
                                    // The video behind the menu now: kept (locked), or never again. (Always listed: while the list
                                    // is made again there is no video for a moment, and the rows went from under the selection,
                                    // which jumped to the kinds at the top.)
                                    val id = CustomBackground.nowId()
                                    if (st.saverLock) { val kept = id != null && id in st.saverLocked; add(Triple("Keep this video", if (kept) "On" else "Off") {
                                        if (id == null) toast(ctx, "No video on screen yet") else st.saverLocked = if (kept) st.saverLocked - id else (st.saverLocked + id).distinct() }) }
                                    add(Triple("Don't show this video again", "") {
                                        if (id == null) toast(ctx, "No video on screen yet") else {
                                            val item = CustomBackground.nowItem.orEmpty()
                                            val title = CustomBackground.aerialTitles[item]?.takeIf { it.isNotBlank() } ?: com.glasslauncher.tv.ui.videoName(item)
                                            st.saverHidden = (st.saverHidden.filter { it.substringBefore('\t') != id } + "$id\t${title.replace('\t', ' ')}"); st.saverLocked = st.saverLocked - id
                                            CustomBackground.nextNow(st)
                                            toast(ctx, "Won't show again · Settings → Background & screensaver → Videos → Hidden videos brings it back")
                                        } })
                                    add(Triple("Same video as the screensaver", if (st.saverSameVideo) "On" else "Off") { st.saverSameVideo = !st.saverSameVideo })
                                }
                                // The videos' quality behind the glass: 1080p (the lightest) or the screensaver's (as in Settings).
                                add(Triple("Quality behind the glass", if (st.bgAerialQuality == "saver") "Screensaver's" else "1080p") { st.bgAerialQuality = if (st.bgAerialQuality == "saver") "1080" else "saver" })
                                add(Triple("Glass over the video", if (st.videoGlass == "clear") "See-through" else "Bent") { st.videoGlass = if (st.videoGlass == "clear") "bent" else "clear" })
                            }
                        }
                        // ── The clock over it, one choice (his ask, as on the screensaver): the large one, the small one in
                        // Apple's or Netflix's style (the info over the background, with its clock), or none. (The small
                        // clock is a line of the info over photos and videos: over one picture or one video the choice is the
                        // large clock or none.)
                        add(Triple("Clock style", if (st.bgClock) (if (st.bgClockAnalog) "Analog" else "Large clock") else if (!small) "Off" else if (st.bgInfoStyle == "netflix") "Netflix" else "Apple") {
                            // (As a clock it stays: the info otherwise goes a few seconds after each new photo or video. How long
                            // it showed before is kept, and put back when the small clock goes.)
                            fun smallOn(style: String) { st.bgClock = false; st.bgInfoClock = true; st.bgInfoStyle = style; if (st.bgInfoSec != 0) { st.bgInfoSecWas = st.bgInfoSec; st.bgInfoSec = 0 } }
                            fun smallOff() { st.bgInfoClock = false; if (st.bgInfoSecWas > 0) { st.bgInfoSec = st.bgInfoSecWas; st.bgInfoSecWas = 0 } }
                            when (if (st.bgClock) (if (st.bgClockAnalog) "analog" else "large") else if (!small) "off" else st.bgInfoStyle) {
                                "large" -> st.bgClockAnalog = true
                                "analog" -> { st.bgClockAnalog = false; if (infoBg) smallOn("apple") else st.bgClock = false }
                                "apple" -> smallOn("netflix")
                                "netflix" -> { st.bgClock = false; smallOff() }
                                else -> { st.bgClock = true; st.bgClockAnalog = false; if (infoBg) smallOff() }
                            }
                        })
                        if (st.bgClock && st.bgClockAnalog) add(Triple("Analog clock's place", when (st.bgClockAnalogPos) { "left" -> "Left"; "right" -> "Right"; "middle" -> "Middle"; else -> "Moves (screensaver)" }) {
                            val o = listOf("move", "middle", "left", "right"); st.bgClockAnalogPos = o[(o.indexOf(st.bgClockAnalogPos).coerceAtLeast(0) + 1).mod(o.size)] })
                        if (st.bgClock && !st.bgClockAnalog) {
                            val looks = listOf("theme" to "With the theme", "still" to "Still Glass", "white" to "White")
                            add(Triple("Large clock's look", looks.firstOrNull { it.first == st.bgClockStyle }?.second ?: "With the theme") { st.bgClockStyle = looks[(looks.indexOfFirst { it.first == st.bgClockStyle } + 1).mod(looks.size)].first })
                            if (st.bgClockStyle != "still") add(Triple("Tall digits", if (st.bgClockTall) "On" else "Off") { st.bgClockTall = !st.bgClockTall })
                            add(Triple("Clock size", "${(st.bgClockSize * 100).roundToInt()}%") { val o = listOf(0.6f, 0.8f, 1f, 1.2f, 1.4f); st.bgClockSize = o[(o.indexOfFirst { kotlin.math.abs(it - st.bgClockSize) < 0.05f }.coerceAtLeast(0) + 1).mod(o.size)] })
                            add(Triple("Clock place", (st.bgClockOffset * 100).roundToInt().let { v -> if (v == 0) "Middle" else if (v < 0) "Up ${-v}" else "Down $v" }) {
                                val o = listOf(-0.1f, -0.06f, 0f, 0.1f, 0.2f); st.bgClockOffset = o[(o.indexOfFirst { kotlin.math.abs(it - st.bgClockOffset) < 0.015f }.coerceAtLeast(0) + 1).mod(o.size)] })
                            add(Triple("Depth effect", if (st.lean) "Off · light mode" else if (st.bgDepth) "On" else "Off") { st.bgDepth = !st.bgDepth })
                            add(Triple("Clock in the colour", if (st.tilesClock) "On" else "Off") { st.tilesClock = !st.tilesClock })
                        }
                        // ── What shows over it: the info's other lines (photos and videos), the shade, the cards.
                        if (infoBg) {
                            add(Triple("Date", if (st.bgInfoDate) "On" else "Off") { st.bgInfoDate = !st.bgInfoDate })
                            add(Triple("Weather", if (st.bgInfoWeather) "On" else "Off") { st.bgInfoWeather = !st.bgInfoWeather; app.weather.reload() })
                            add(Triple("Place and credit", if (st.bgInfo) "On" else "Off") { st.bgInfo = !st.bgInfo })
                        }
                        add(Triple("Left shade", if (st.sideShadeOff) "Off" else "On") { st.sideShadeOff = !st.sideShadeOff })
                        // (Continue Watching cards: only above a dock at the bottom.)
                        if (st.dockPos == "bottom") add(Triple("Continue Watching cards", if (st.bgContinue) "On" else "Off") { st.bgContinue = !st.bgContinue })
                    }).let { l -> ordered("bg", l) { it.first } }
                    val bgNames = rows.map { it.first }
                    rows.forEachIndexed { j, (label, value, act) ->
                        val at = (n + j).coerceAtMost(reqs.lastIndex)
                        androidx.compose.runtime.key(label) {
                            MenuRow(s, light, label, value, modifier = Modifier.focusRequester(reqs[at]), onFocused = { current = at },
                                first = n + j == 0, last = j == rows.lastIndex, onLeft = back,
                                glyph = { c -> glyph(if (value == "On" || value.startsWith("On ·") || value == "✓" || value == "♥") "dotOn" else if (value == "Off" || value.startsWith("Off ·") || value.isEmpty() || value == "♡") "dotOff" else "more", c) },
                                onClick = { target = at; act() }, order = rowOrder("bg", bgNames, label, at))
                        }
                    }
                } else if (morePage) {
                    Text("Add more", color = soft, fontSize = (9 * s).sp, fontWeight = FontWeight.SemiBold, letterSpacing = (0.8f * s).sp,
                        modifier = Modifier.padding(start = (10 * s).dp, bottom = (4 * s).dp))
                    val back = { backFromMore = true; morePage = false }
                    // (The rows in the menu's own order names, then what shows at its top: the same switches as Settings →
                    // Look, menu & widgets → Menu items and TV info.)
                    fun sw(label: String, on: Boolean, set: (Boolean) -> Unit) = Triple(label, if (on) "On" else "Off") { set(!on) }
                    val opts = buildList<Triple<String, String, () -> Unit>> {
                        add(sw("Profile", st.menuProfile) { st.menuProfile = it })
                        add(sw("Library", st.menuLibrary) { st.menuLibrary = it })
                        if (st.searchOn) add(sw("Search", st.menuSearch) { st.menuSearch = it })
                        if (st.widgetsOn) add(sw("Widgets", st.menuWidgets) { st.menuWidgets = it })
                        add(sw("Manage from phone", st.menuPhone) { st.menuPhone = it })
                        add(sw("Sleep timer", st.menuSleep) { st.menuSleep = it })
                        add(sw("All apps", st.menuApps) { st.menuApps = it })
                        add(sw("VPN", st.menuVpn) { st.menuVpn = it })
                        add(sw("Clean and speed up", st.menuClean) { st.menuClean = it })
                        if (AskUi.available(app)) add(sw("Ask Glassio", st.menuAsk) { st.menuAsk = it })
                        add(sw("Android settings", st.menuAndroid) { st.menuAndroid = it })
                        add(sw("Wi-Fi", st.menuWifi) { st.menuWifi = it })
                        add(sw("Bluetooth", st.menuBluetooth) { st.menuBluetooth = it })
                        add(sw("Home", st.menuHa) { st.menuHa = it })
                        add(sw("Inputs", st.menuInputs) { st.menuInputs = it })
                        add(sw("Recent apps", st.menuRecents) { st.menuRecents = it })
                        add(sw("Themes", st.menuThemes) { st.menuThemes = it })
                        add(sw("Camera", st.menuCamera) { st.menuCamera = it })
                        add(sw("Screensaver", st.menuSaver) { st.menuSaver = it })
                        if (!com.glasslauncher.tv.data.Store.PLAY) add(sw("Trailer", st.menuTrailer) { st.menuTrailer = it })
                        add(sw("Background", st.menuBackground) { st.menuBackground = it })
                        // What shows at the top. (A TV info line turned on turns the TV info on with it.)
                        add(sw("Greeting", st.menuHello) { st.menuHello = it })
                        add(sw("Clock", st.menuClock) { st.menuClock = it })
                        add(sw("Date", st.menuDate) { st.menuDate = it })
                        add(sw("Weather", st.menuWeather) { st.menuWeather = it })
                        if (st.menuWeather) add(sw("City", st.menuCity) { st.menuCity = it })
                        add(sw("Next prayer", st.menuPrayer) { st.menuPrayer = it })
                        fun info(label: String, on: Boolean, set: (Boolean) -> Unit) = sw(label, st.menuSys && on) { v -> set(v); if (v) st.menuSys = true }
                        add(info("IP address", st.sysIp) { st.sysIp = it })
                        add(info("CPU", st.sysCpu) { st.sysCpu = it })
                        add(info("GPU", st.sysGpu) { st.sysGpu = it })
                        add(info("RAM", st.sysRam) { st.sysRam = it })
                        add(info("Storage", st.sysStorage) { st.sysStorage = it })
                        add(info("Network", st.sysNet) { st.sysNet = it })
                        add(info("VPN on top", st.sysVpn) { st.sysVpn = it })
                        add(info("Bluetooth devices", st.sysBt) { st.sysBt = it })
                    }.take(reqs.size)
                    opts.forEachIndexed { i, (label, value, act) -> androidx.compose.runtime.key(label) {
                        MenuRow(s, light, label, value, modifier = Modifier.focusRequester(reqs[i]), onFocused = { current = i },
                            first = i == 0, last = i == opts.lastIndex, onLeft = back,
                            glyph = { c -> glyph(if (value == "On") "dotOn" else "dotOff", c) },
                            onClick = { target = i; act() })
                    } }
                } else if (trailerPage) {
                    // (A row's height: scrolled to the bottom, a shorter heading left the top row cut in half.)
                    Box(Modifier.height((34 * s).dp), contentAlignment = Alignment.BottomStart) {
                        Text("Trailer", color = soft, fontSize = (9 * s).sp, fontWeight = FontWeight.SemiBold, letterSpacing = (0.8f * s).sp,
                            modifier = Modifier.padding(start = (10 * s).dp, bottom = (4 * s).dp))
                    }
                    val back = { target = trailerRow; trailerPage = false }
                    val on = Trailers.playing.value != null
                    val opts = buildList<Triple<String, String, () -> Unit>> {
                        // Play: the menu closes and the home screen starts the trailer of the title on screen.
                        add(Triple(if (on) "Stop trailer" else "Play trailer", "") {
                            if (on) Trailers.stop() else { onClose(); Trailers.request.intValue++ }
                        })
                        add(Triple("Starts by itself", if (st.trailerAutoSec == 0) "Off" else "On · ${st.trailerAutoSec} s") {
                            val o = listOf(0, 3, 5, 8, 10, 15, 20, 30)
                            st.trailerAutoSec = o[(o.indexOf(st.trailerAutoSec).coerceAtLeast(0) + 1).mod(o.size)]
                        })
                        add(Triple("Size", when (st.trailerSize) { "original" -> "Original"; "popup" -> "Window"; else -> "Cinematic" }) {
                            val o = listOf("cinema", "original", "popup")
                            st.trailerSize = o[(o.indexOf(st.trailerSize).coerceAtLeast(0) + 1).mod(o.size)]
                        })
                        add(Triple("Hide everything", if (st.trailerHideAll) "On" else "Off") { st.trailerHideAll = !st.trailerHideAll })
                        add(Triple("Subtitles", if (st.trailerSubs) "On" else "Off") { st.trailerSubs = !st.trailerSubs })
                        if (st.trailerSubs) add(Triple("Language", java.util.Locale(st.trailerSubLang).getDisplayLanguage(com.glasslauncher.tv.data.I18n.dateLocale)) {
                            val o = com.glasslauncher.tv.data.TrailerSubs.LANGS
                            st.trailerSubLang = o[(o.indexOf(st.trailerSubLang).coerceAtLeast(0) + 1).mod(o.size)]
                        })
                        add(Triple("Sound", if (st.trailerMute) "Off" else "On") { st.trailerMute = !st.trailerMute })
                        if (!st.trailerMute) add(Triple("Volume", "${st.trailerVolume} %") { st.trailerVolume = if (st.trailerVolume >= 100) 10 else st.trailerVolume + 10 })
                    }.let { l -> ordered("trailer", l) { trailerName(it.first) } }
                    val trNames = opts.map { trailerName(it.first) }
                    opts.forEachIndexed { i, (label, value, act) -> androidx.compose.runtime.key(trailerName(label)) {
                        MenuRow(s, light, label, value, modifier = Modifier.focusRequester(reqs[i]), onFocused = { current = i },
                            first = i == 0, last = i == opts.lastIndex, onLeft = back,
                            glyph = { c -> glyph(if (label.endsWith(" trailer")) (if (on) "stop" else "play") else if (value.startsWith("On")) "dotOn" else "dotOff", c) },
                            onClick = { target = i; act() }, order = rowOrder("trailer", trNames, trailerName(label), i))
                    } }
                } else if (saverPage) {
                    Text("Screensaver", color = soft, fontSize = (9 * s).sp, fontWeight = FontWeight.SemiBold, letterSpacing = (0.8f * s).sp,
                        modifier = Modifier.padding(start = (10 * s).dp, bottom = (4 * s).dp))
                    val back = { target = saverRow; saverPage = false }
                    // The screensaver's own things; the video library (shared with a video background) is its own page.
                    val opts = buildList<Triple<String, String, () -> Unit>> {
                        if (st.saverMode == "aerial") add(Triple("Sources", "›") { libFrom = "saver"; libRow = current; target = 0; libPage = true })
                        if (st.saverMode == "photos" || st.saverMode == "slideshow") addAll(saverPhotoMenuRows(app) { pickList = it })
                        // The screensaver on the home screen itself (one player, back at once).
                        // (Always here: with the TV's screensaver app as the type it reads Off, and On makes the type Videos, #40.)
                        add(Triple("One player", if (st.saverInHome && st.saverMode != "system") "On" else "Off") { st.saverInHome = !(st.saverInHome && st.saverMode != "system") })
                        // Its clock, one choice (his ask): the large one in the middle, the small one in Apple's style (in a
                        // corner with the place) or Netflix's (lines one by one, top left), or none.
                        add(Triple("Clock style", if (st.saverBigClock) (if (st.saverClockAnalog) "Analog" else "Large clock") else if (!st.saverClock) "Off" else if (st.saverStyle == "netflix") "Netflix" else "Apple") {
                            when (if (st.saverBigClock) (if (st.saverClockAnalog) "analog" else "large") else if (!st.saverClock) "off" else st.saverStyle) {
                                "large" -> st.saverClockAnalog = true
                                "analog" -> { st.saverBigClock = false; st.saverClockAnalog = false; st.saverClock = true; st.saverStyle = "apple" }
                                "apple" -> { st.saverBigClock = false; st.saverClock = true; st.saverStyle = "netflix" }
                                "netflix" -> { st.saverBigClock = false; st.saverClock = false }
                                else -> { st.saverBigClock = true; st.saverClockAnalog = false; st.saverClock = false }
                            }
                        })
                        // (Every clock's hours: it could only be set with the top clock on, his report.)
                        if (st.saverClock || st.saverBigClock) add(Triple("24-hour clock", if (st.clock24h) "On" else "Off") { st.clock24h = !st.clock24h })
                        if (st.saverBigClock && st.saverClockAnalog) add(Triple("Analog clock's place", when (st.bgClockAnalogPos) { "left" -> "Left"; "right" -> "Right"; "middle" -> "Middle"; else -> "Moves with each video" }) {
                            val o = listOf("move", "middle", "left", "right"); st.bgClockAnalogPos = o[(o.indexOf(st.bgClockAnalogPos).coerceAtLeast(0) + 1).mod(o.size)] })
                        // What shows on it (the small clock's lines too).
                        add(Triple("Date", if (st.saverDate) "On" else "Off") { st.saverDate = !st.saverDate })
                        add(Triple("Weather", if (st.saverWeather) "On" else "Off") { st.saverWeather = !st.saverWeather; app.weather.reload() })
                        if (st.saverMode == "aerial" || st.saverMode == "photos") add(Triple("Place name", if (st.saverPlace) "On" else "Off") { st.saverPlace = !st.saverPlace })
                        // Also on it.
                        if (st.musicOn && st.musicIsland) add(Triple("Island look", when (st.islandStyle) { "glass" -> "Glass"; "black" -> "Black"; "none" -> "No background"; else -> "With the theme" }) {
                            val o = listOf("theme", "glass", "black", "none"); st.islandStyle = o[(o.indexOf(st.islandStyle).coerceAtLeast(0) + 1).mod(o.size)] })
                        // (Only over videos: the words never show over the posters or a trailer.)
                        if (!com.glasslauncher.tv.data.Store.PLAY && st.lyricsOn && st.saverMode == "aerial") add(Triple("Lyrics on it", if (st.lyricsSaver) "On" else "Off") { st.lyricsSaver = !st.lyricsSaver })
                        // ▼ on it: the cameras, the widgets' row (his ask) or nothing.
                        if (st.cameras.isNotEmpty() || st.widgetsOn) add(Triple("▼ on the screensaver", downName(st)) { nextDown(st) })
                        // Sound (#63): the videos' own, and your music under it (OK goes up a step, round to Off).
                        if (st.saverMode == "aerial") add(Triple("Video sound", if (st.saverSound == 0) "Off" else "${st.saverSound} %") { st.saverSound = if (st.saverSound >= 100) 0 else st.saverSound + 10 })
                        if (st.saverMode in setOf("aerial", "photos", "slideshow")) {
                            add(Triple("Your music", if (st.saverMusic) "On · ${com.glasslauncher.tv.saver.SaverSound.files(ctx).size}" else "Off") {
                                st.saverMusic = !st.saverMusic
                                if (st.saverMusic && com.glasslauncher.tv.saver.SaverSound.files(ctx).isEmpty() && !com.glasslauncher.tv.saver.SaverSound.mayReadTv(ctx))
                                    toast(ctx, "No music files yet: send them from Manage from phone → Background & screensaver → Music")
                            })
                            if (st.saverMusic) add(Triple("Music volume", "${st.saverMusicVolume} %") { st.saverMusicVolume = if (st.saverMusicVolume >= 100) 10 else st.saverMusicVolume + 10 })
                        }
                        // When.
                        add(Triple("Starts after", st.idleSeconds.let { v -> if (v == 0) "Off" else if (v < 60) "$v s" else "${v / 60} min" }) {
                            // (The same times as Settings: one set there (15 or 30 min) couldn't be reached again from here.)
                            val o = listOf(0, 10, 30, 60, 120, 180, 300, 600, 900, 1800)
                            st.idleSeconds = o[(o.indexOf(st.idleSeconds).coerceAtLeast(0) + 1).mod(o.size)]
                            com.glasslauncher.tv.data.SystemSetup.matchTvSaver(app)
                        })
                        // See it now: the menu closes and the screensaver starts.
                        add(Triple("Preview now", "▶") { onClose(); (ctx as? android.app.Activity)?.let { a -> com.glasslauncher.tv.saver.HomeSaver.begin(a) } })
                    }.let { l -> ordered("saver", l) { it.first } }
                    val saverNames = opts.map { it.first }
                    // The screensaver's kinds side by side on its first page (Videos, Posters, Trailers); the rest down it.
                    val kinds = listOfNotNull("aerial" to "Videos", "photos" to "Photos", "slideshow" to "Posters", ("trailer" to "Trailers").takeIf { !com.glasslauncher.tv.data.Store.PLAY })
                    val m = kinds.size
                    MenuChips(s, light, kinds.map { (key, label) -> Chip(label, st.saverMode == key) { c -> glyph(when (key) { "aerial" -> "trailer"; "photos" -> "saver"; "slideshow" -> "library"; else -> "play" }, c) } },
                        reqs, back, onFocused = { current = it }, onClick = { i -> target = i; st.saverMode = kinds[i].first; st.saverPick = "" })
                    opts.forEachIndexed { j, (label, value, act) ->
                        val at = (m + j).coerceAtMost(reqs.lastIndex)
                        androidx.compose.runtime.key(label) {
                            MenuRow(s, light, label, value, modifier = Modifier.focusRequester(reqs[at]), onFocused = { current = at },
                                first = m + j == 0, last = j == opts.lastIndex, onLeft = back,
                                glyph = { c -> glyph(if (value == "On" || value.startsWith("On ·") || value == "✓" || value == "♥") "dotOn" else if (value == "Off" || value.startsWith("Off ·") || value.isEmpty() || value == "♡") "dotOff" else "more", c) },
                                onClick = { target = at; act() }, order = rowOrder("saver", saverNames, label, at))
                        }
                    }
                } else if (!themes) {
                    val rows = buildList<Triple<String, String, () -> Unit>> {
                        if (st.menuProfile && com.glasslauncher.tv.data.Profiles.known(ctx).size > 1) add(Triple("profile", "Profile") { onClose(); ProfilesUi.show(app) })
                        if (st.menuLibrary) add(Triple("library", "Library") { onLibrary() })
                        // All apps: the Apps folder (every app on the TV), opened by the home screen, which closes the menu.
                        if (st.menuApps) add(Triple("apps", "All apps") { app.requestFolder.value = true })
                        if (st.searchOn && st.menuSearch) add(Triple("search", "Search") { SearchUi.open(st); onClose() })
                        // Widgets (#56): a page of them here, with the board and the store.
                        if (st.widgetsOn && st.menuWidgets) add(Triple("widgets", "Widgets") { target = 0; widgetsPage = true })
                        add(Triple("sliders", "Glassio settings") { onSettings() })
                        if (st.menuPhone) add(Triple("phone", "Manage from phone") { target = 0; phonePage = true })
                        // Sleep timer: OK goes to the next time, then off (the row shows what is left).
                        if (st.menuSleep) add(Triple("sleep", "Sleep timer") { com.glasslauncher.tv.data.SleepTimer.next(app) })
                        // VPN: OK switches it on or off (the row shows which, and the country); Clean: caches and closed apps.
                        if (st.menuVpn) add(Triple("vpn", "VPN") { com.glasslauncher.tv.data.Vpn.toggle(app, st) })
                        if (st.menuClean) add(Triple("clean", "Clean and speed up") { com.glasslauncher.tv.data.Cleaner.runAndSay(app) })
                        // Ask Glassio: settings, the lights or a search in a few words (Gemini, with the person's key).
                        if (st.menuAsk && AskUi.available(app)) add(Triple("ask", "Ask Glassio") { onClose(); AskUi.start(app) })
                        if (st.menuAndroid) add(Triple("gear", "Android settings") { open(ctx, android.provider.Settings.ACTION_SETTINGS) })
                        if (st.menuWifi) add(Triple("wifi", "Wi-Fi") { open(ctx, android.provider.Settings.ACTION_WIFI_SETTINGS) })
                        if (st.menuBluetooth) add(Triple("bluetooth", "Bluetooth") { target = 0; btPage = true })
                        if (st.menuHa) add(Triple("ha", "Home") { target = 0; haPage = true })
                        if (st.menuInputs) add(Triple("inputs", "Inputs") { target = 0; inputsPage = true })
                        if (st.menuRecents) add(Triple("recents", "Recent apps") { onClose(); runCatching { ctx.startActivity(Intent(ctx, com.glasslauncher.tv.RecentsActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } })
                        if (st.menuThemes) add(Triple("theme", "Themes") { target = 0; themes = true })
                        if (st.menuCamera && cams.isNotEmpty()) add(Triple("camera", "Camera") {
                            // (Settings → Smart home: the menu's Camera can open the cameras page straight away.)
                            if (st.cameraMenuFull) { onClose(); com.glasslauncher.tv.MultiHost.toggle(bottom = false, full = true) } else { target = 0; camPage = true }
                        })
                        if (st.menuSaver) add(Triple("saver", "Screensaver") { target = 0; saverPage = true })
                        if (st.menuTrailer) add(Triple("trailer", "Trailer") { target = 0; trailerPage = true })
                        if (st.menuBackground) add(Triple("background", "Background") { target = BG_MODES.indexOfFirst { it.first == bgKey(st.bgMode) }.coerceAtLeast(0); bgPage = true })
                    }.sortedBy { r -> st.menuOrder.indexOf(r.first).let { if (it < 0) 99 else it } }
                        // (Always last, never moved: the page that turns the others on and off.)
                        .plus(Triple("plus", "Add more") { target = 0; morePage = true })
                    val mainNames = rows.map { it.first }.filter { it != "plus" }
                    bgRow = rows.indexOfFirst { it.first == "background" }.coerceAtLeast(0)
                    phoneRow = rows.indexOfFirst { it.first == "phone" }.coerceAtLeast(0)
                    widgetsRow = rows.indexOfFirst { it.first == "widgets" }.coerceAtLeast(0)
                    camRow = rows.indexOfFirst { it.first == "camera" }.coerceAtLeast(0)
                    saverRow = rows.indexOfFirst { it.first == "saver" }.coerceAtLeast(0)
                    btRow = rows.indexOfFirst { it.first == "bluetooth" }.coerceAtLeast(0)
                    haRow = rows.indexOfFirst { it.first == "ha" }.coerceAtLeast(0)
                    trailerRow = rows.indexOfFirst { it.first == "trailer" }.coerceAtLeast(0)
                    themesRow = rows.indexOfFirst { it.first == "theme" }.coerceAtLeast(0)
                    moreRow = rows.lastIndex
                    if (backFromMore) androidx.compose.runtime.SideEffect { target = rows.lastIndex; backFromMore = false }
                    rows.forEachIndexed { i, (icon, label, act) -> androidx.compose.runtime.key(icon) {
                        MenuRow(s, light, label, when (icon) { "theme" -> themeLabel(st.theme); "background" -> BG_MODES.firstOrNull { it.first == bgKey(st.bgMode) }?.second.orEmpty()
                            // What the screensaver plays, like the theme and the background beside theirs.
                            "saver" -> when (st.saverMode) { "aerial" -> "Videos"; "photos" -> "Photos"; "slideshow" -> "Posters"; "trailer" -> "Trailers"; "system" -> "TV screensaver"; else -> "" }
                            "sleep" -> com.glasslauncher.tv.data.SleepTimer.label()
                            "vpn" -> if (vpnBusy) "…" else vpnText(vpnOn, vpnCountry)
                            else -> "" },
                            chevron = icon == "theme" || icon == "background" || icon == "saver" || icon == "ha",
                            modifier = Modifier.focusRequester(reqs[i]), onFocused = { current = i },
                            first = i == 0, last = i == rows.lastIndex, onLeft = onClose, glyph = { c -> glyph(icon, c) }, onClick = act,
                            // ▶: the menu turns into the music player.
                            onRight = if (st.musicOn && st.musicMenu) ({ target = 0; musicPage = true }) else null,
                            order = if (icon == "plus") null else rowOrder("main", mainNames, icon, i) { st.menuOrder = MenuOrder.mainOrder(st.menuOrder, it) })
                    } }
                } else {
                    Text("Themes", color = soft, fontSize = (9 * s).sp, fontWeight = FontWeight.SemiBold, letterSpacing = (0.8f * s).sp,
                        modifier = Modifier.padding(start = (10 * s).dp, bottom = (4 * s).dp))
                    val back = { target = themesRow; themes = false }
                    // The themes side by side (their colours), the name of the selected one under them.
                    MenuChips(s, light, THEMES.map { (key, label) -> Chip(label, st.theme == key) { _ -> themeTile(key, light) } }, reqs, back,
                        onFocused = { current = it }, onClick = { i -> target = i; st.applyTheme(THEMES[i].first) })
                    Box(Modifier.fillMaxWidth().padding(horizontal = (6 * s).dp).height(0.6.dp).background(ink.copy(alpha = 0.14f)))
                    Spacer(Modifier.height((6 * s).dp))
                    val n = THEMES.size
                    // The look's rows, one under the other; OK on one goes to its next choice. (One colour and one
                    // selected-icon row: it was Glass colour, Plate colour and Colour on the glass, and Focus plate
                    // apart from the floating icons' own: his "tidy this mess".)
                    val videoBg = st.bgMode == "video" || st.bgMode == "aerial"
                    val clockRow = st.bgClock && st.bgMode != "carousel"
                    val logo = st.tilesOn && st.tilesShape == "logo"
                    val hasColour = st.skinColor == TileColors.AUTO || TileColors.solid(st.skinColor) != null
                    class Line(val label: String, val value: String, val glyph: DrawScope.(Color) -> Unit, val act: () -> Unit)
                    fun dot(on: Boolean): DrawScope.(Color) -> Unit = { c -> glyph(if (on) "dotOn" else "dotOff", c) }
                    val lines = buildList {
                        val cols = listOf("none", TileColors.AUTO) + TileColors.NAMES.keys
                        // (OK opens the list of colours, each with its dot, as in Settings: his ask; it went to the next one,
                        // twenty-five presses round.)
                        add(Line("Colour", if (st.skinColor == TileColors.AUTO) "With the picture" else if (!hasColour) "None" else TileColors.label(st.skinColor),
                            { c -> drawCircle(TileColors.solid(st.skinColor) ?: c.copy(alpha = 0.25f), radius = size.minDimension * 0.32f) }) {
                            fun pick(k: String, name: String, c: Color?) = PickRow(name, "", { if (st.skinColor == k || (k == "none" && !(st.skinColor == TileColors.AUTO || TileColors.solid(st.skinColor) != null))) "✓" else "" }, c) { st.skinColor = k; GlassTint.apply(st) }
                            pickList = PickDialog("Colour", "", listOf(pick("none", "None", null), pick(TileColors.AUTO, "With the picture behind", null)) + TileColors.NAMES.map { (k, n) -> pick(k, n, TileColors.solid(k)) }, st.menuStyle)
                        })
                        // (How strong it is: OK goes up a step, round to the lightest again.)
                        if (hasColour || (st.tilesOn && st.skinPlain)) add(Line("Colour strength", "${(st.skinAlpha * 100).roundToInt()}%", { c -> drawCircle(c.copy(alpha = st.skinAlpha.coerceIn(0.2f, 1f)), radius = size.minDimension * 0.32f) })
                            { val n = (st.skinAlpha * 10).roundToInt() + 1; st.skinAlpha = (if (n > 10) 1 else n) / 10f; GlassTint.apply(st) })
                        if (hasColour || (st.tilesOn && st.skinPlain)) add(Line("Same colours everywhere", if (st.tilesEverywhere) "On" else "Off", dot(st.tilesEverywhere)) { st.tilesEverywhere = !st.tilesEverywhere })
                        // (Off, then on with the icons white, black, or in the look's colour until selected.)
                        add(Line("Colour on focus", if (!st.focusColor) "Off" else when (st.focusInk) { "black" -> "Black icons"; "colour" -> "Icons in the colour"; else -> "White icons" }, dot(st.focusColor)) {
                            val steps = listOf("off", "white", "black") + (if (hasColour) listOf("colour") else emptyList())
                            val next = steps[(steps.indexOf(if (!st.focusColor) "off" else st.focusInk.takeIf { it in steps } ?: "white") + 1).mod(steps.size)]
                            if (next == "off") st.focusColor = false else { st.focusInk = next; st.focusColor = true }
                        })
                        if (!logo) add(Line("Selected icon", FOCUS_NAMES[focusLookNow(st)] ?: "As the theme", { c -> glyph("more", c) })
                            { val l = focusLooks(st); st.focusLook = l[(l.indexOf(focusLookNow(st)) + 1).mod(l.size)] })
                        // Glass over a video background: bent (copies of the video) or see-through (as in Settings → Background).
                        if (videoBg) add(Line("Glass over the video", if (st.videoGlass == "clear") "See-through" else "Bent", dot(st.videoGlass == "clear")) { st.videoGlass = if (st.videoGlass == "clear") "bent" else "clear" })
                        // The dock as floating icons (Settings → Dock & icons → Floating icons), and its main choices while it is on.
                        add(Line("Floating icons", if (st.dockTiles) "On" else "Off", dot(st.dockTiles)) { st.dockTiles = !st.dockTiles })
                        // The dock as one strip from edge to edge, or the usual one (not with the floating icons or the column).
                        if (!st.dockTiles && !(st.bgMode != "carousel" && st.dockPos == "left")) add(Line("Dock from edge to edge", if (st.dockStrip) "On" else "Off", dot(st.dockStrip)) { st.dockStrip = !st.dockStrip })
                        if (st.dockTiles) {
                            val shapes = listOf("square" to "Square", "round" to "Round", "wide" to "Wide", "logo" to "Logo only")
                            add(Line("Icon shape", shapes.firstOrNull { it.first == st.tilesShape }?.second ?: "Square", { c -> glyph("more", c) })
                                { st.tilesShape = shapes[(shapes.indexOfFirst { it.first == st.tilesShape } + 1).mod(shapes.size)].first })
                            if (!logo) add(Line("Plates", if (st.skinPlain) "Plain" else "With the theme", dot(st.skinPlain)) { st.skinPlain = !st.skinPlain })
                            if (!st.dockGlassOff) add(Line("Dock glass behind them", if (st.tilesPanel) "On" else "Off", dot(st.tilesPanel)) { st.tilesPanel = !st.tilesPanel })
                        }
                        // More of the look, each seen at once behind the menu (asked for in #55: in Settings a change can't
                        // be seen until you leave). OK goes to the next choice.
                        fun <T> nextOf(l: List<T>, v: T) = l[(l.indexOf(v).coerceAtLeast(0) + 1).mod(l.size)]
                        if (st.dockTiles && !logo) add(Line("Icon size", "${(st.tilesSize * 100).roundToInt()}%", { c -> glyph("more", c) }) { st.tilesSize = nextOf(listOf(0.6f, 0.7f, 0.8f, 0.9f, 1f), (st.tilesSize * 10).roundToInt() / 10f) })
                        add(Line("Dock size", "${(st.dockScale * 100).roundToInt()}%", { c -> glyph("more", c) }) { st.dockScale = nextOf(listOf(0.7f, 0.8f, 0.9f, 1f), (st.dockScale * 10).roundToInt() / 10f) })
                        if (!st.dockStrip || st.dockTiles) add(Line("Apps in a row", "${st.dockColumns}", { c -> glyph("more", c) }) { st.dockColumns = if (st.dockColumns >= 10) 4 else st.dockColumns + 1 })
                        add(Line("Corners", if (st.squareCorners) com.glasslauncher.tv.data.I18n.tr("Sharp corners", "Sharp") else "${st.cornerRadius}", { c -> glyph("more", c) }) {
                            // (Sharp, then rounder step by step.)
                            val steps = listOf(-1, 8, 16, 24, 32)
                            val n = nextOf(steps, if (st.squareCorners) -1 else steps.minBy { kotlin.math.abs(it - st.cornerRadius) })
                            if (n < 0) st.squareCorners = true else { st.squareCorners = false; st.cornerRadius = n }
                        })
                        add(Line("Glass blur", if (st.blurRadius == 0) "Off" else "${st.blurRadius}", { c -> glyph("more", c) }) { st.blurRadius = nextOf(listOf(0, 4, 8, 16, 24, 40), listOf(0, 4, 8, 16, 24, 40).minBy { kotlin.math.abs(it - st.blurRadius) }) })
                        if (st.waterLook) add(Line("Blur on clear glass", if (st.waterBlur) "On" else "Off", dot(st.waterBlur)) { st.waterBlur = !st.waterBlur })
                        add(Line("Glass refraction", if (st.refraction == 0) "Flat" else "${st.refraction}", { c -> glyph("more", c) }) {
                            val o = listOf(0, 4, 10, 16, 24, 32); st.refraction = nextOf(o, o.minBy { kotlin.math.abs(it - st.refraction) }); st.ownPerf("refraction") })
                        if (android.os.Build.VERSION.SDK_INT >= 33 && !st.lean) add(Line("Every icon bends at its edges", if (st.iconRefract) "On" else "Off", dot(st.iconRefract)) { st.iconRefract = !st.iconRefract })
                        run {
                            // (One row for both: the floating icons' own sheen, else the dock's.)
                            val o = SHEEN_STEPS
                            val now = if (st.tilesOn) (if (st.tilesSheen) st.tilesSheenAmount else 0f) else st.glassSheen
                            add(Line("Sheen", if (now <= 0f) "Off" else "${(now * 100).toInt()}%", { c -> glyph("more", c) }) {
                                val v = nextOf(o, o.minBy { kotlin.math.abs(it - now) })
                                if (st.tilesOn) { st.tilesSheenAmount = v; st.tilesSheen = v > 0f } else st.glassSheen = v
                            })
                        }
                        add(Line("Selected icon's glow", when (st.glow) { "off" -> "Off"; "white" -> "White"; else -> "Icon's colour" }, dot(st.glow != "off")) { st.glow = nextOf(listOf("off", "color", "white"), st.glow) })
                        if (!logo) add(Line("Icon zoom", when (st.tileZoom) { "icon" -> "Inside the glass"; "off" -> "None"; else -> "Whole tile" }, { c -> glyph("more", c) }) { st.tileZoom = nextOf(listOf("tile", "icon", "off"), st.tileZoom) })
                        add(Line("Carousel buttons", if (st.heroButtonLook == "theme") "With the theme" else "Dark", { c -> glyph("more", c) }) { st.heroButtonLook = if (st.heroButtonLook == "theme") "dark" else "theme" })
                        add(Line("Carousel shade", if (st.carouselShade == "off") "Off" else "On", dot(st.carouselShade != "off")) { st.carouselShade = if (st.carouselShade == "off") "on" else "off" })
                        if (st.musicOn && st.musicIsland) add(Line("Island look", when (st.islandStyle) { "glass" -> "Glass"; "black" -> "Black"; "none" -> "No background"; else -> "With the theme" }, { c -> glyph("more", c) })
                            { st.islandStyle = nextOf(listOf("theme", "glass", "black", "none"), st.islandStyle) })
                        add(Line("Clock at the top", if (st.showClock) "On" else "Off", dot(st.showClock)) { st.showClock = !st.showClock })
                        add(Line("Network at the top", if (st.topNet) "On" else "Off", dot(st.topNet)) { st.topNet = !st.topNet })
                        add(Line("VPN at the top", if (st.topVpn) "On" else "Off", dot(st.topVpn)) { st.topVpn = !st.topVpn })
                        add(Line("Headphones at the top", if (st.topBt) "On" else "Off", dot(st.topBt)) { st.topBt = !st.topBt })
                        // An animation as an app opens (#57).
                        add(Line("Opening an app", LaunchFx.label(st.launchFx), dot(st.launchFx != "none")) { st.launchFx = nextOf(LaunchFx.STYLES.map { it.first }, st.launchFx) })
                        add(Line("Bold text", if (st.boldText) "On" else "Off", dot(st.boldText)) { st.boldText = !st.boldText; TextLook.bold.value = st.boldText })
                        add(Line("Font", Faces.name(st.fontFace), { c ->
                            // (A letter A: two strokes and its bar.)
                            val w = size.minDimension; val st2 = androidx.compose.ui.graphics.drawscope.Stroke(w * 0.11f, cap = androidx.compose.ui.graphics.StrokeCap.Round)
                            val p = androidx.compose.ui.graphics.Path().apply { moveTo(w * 0.2f, w * 0.85f); lineTo(w * 0.5f, w * 0.15f); lineTo(w * 0.8f, w * 0.85f) }
                            drawPath(p, c, style = st2); drawLine(c, androidx.compose.ui.geometry.Offset(w * 0.32f, w * 0.6f), androidx.compose.ui.geometry.Offset(w * 0.68f, w * 0.6f), w * 0.1f)
                        }) { st.fontFace = Faces.next(st.fontFace) })
                        add(Line("Text size", "${st.textSize}%", { c ->
                            // (A small A and a large one.)
                            val w = size.minDimension; val k = androidx.compose.ui.graphics.drawscope.Stroke(w * 0.09f, cap = androidx.compose.ui.graphics.StrokeCap.Round)
                            fun a(x: Float, h: Float) = androidx.compose.ui.graphics.Path().apply { moveTo(x - h * 0.4f, w * 0.85f); lineTo(x, w * 0.85f - h); lineTo(x + h * 0.4f, w * 0.85f) }
                            drawPath(a(w * 0.27f, w * 0.4f), c, style = k); drawPath(a(w * 0.66f, w * 0.7f), c, style = k)
                        }) { st.textSize = if (st.textSize >= 130) 90 else st.textSize + 10 })
                        // The large clock's own look (as in Settings → Background), while it shows.
                        if (clockRow) {
                            val looks = listOf("theme" to "With the theme", "still" to "Still Glass", "white" to "White")
                            add(Line("Large clock", looks.firstOrNull { it.first == st.bgClockStyle }?.second ?: "With the theme", { c -> glyph("more", c) })
                                { st.bgClockStyle = looks[(looks.indexOfFirst { it.first == st.bgClockStyle } + 1).mod(looks.size)].first })
                        }
                    }.let { l -> ordered("themes", l) { it.label } }
                    val lineNames = lines.map { it.label }
                    lines.forEachIndexed { i, l ->
                        // (Each row keeps its own place in the composition by its name: a row coming or going above it
                        // must not hand its selection to another.)
                        androidx.compose.runtime.key(l.label) {
                            val at = (n + i).coerceAtMost(reqs.lastIndex)
                            // (The row pressed keeps the selection also when its press brings rows in above it or takes
                            // them away: its place then is another, and the old number was a different row.)
                            if (pressed == l.label && target != at) androidx.compose.runtime.SideEffect { target = at }
                            MenuRow(s, light, l.label, l.value, modifier = Modifier.focusRequester(reqs[at]), onFocused = { current = at; if (pressed != null && pressed != l.label) pressed = null },
                                first = false, last = i == lines.lastIndex, onLeft = back, glyph = l.glyph, onClick = { pressed = l.label; target = at; l.act() },
                                order = rowOrder("themes", lineNames, l.label, at))
                        }
                    }
                }
            }
            }
                }
        }
    }
}

/**
 * What the menu's greeting says under a settings button showing [icon], and whether the profile's picture goes with
 * it: "Hello, name" with the picture; the name alone under a button that already reads Hello; no picture under a
 * button that is the picture.
 */
internal fun menuGreeting(icon: String, hello: String, name: String): Pair<String, Boolean> =
    (if (icon == "hello" || icon == "helloScript") name.trim() else hello.replace("{n}", name.trim())) to (icon != "picture")

/** Where each row of a menu page ends (its bottom, in the page's own coordinates): the page shows whole rows only. */
internal class MenuEdges(val map: MutableMap<String, Float>, val content: Array<androidx.compose.ui.layout.LayoutCoordinates?>) {
    fun note(key: String, c: androidx.compose.ui.layout.LayoutCoordinates) {
        val root = content[0] ?: return
        if (!root.isAttached || !c.isAttached) return
        val y = root.localPositionOf(c, androidx.compose.ui.geometry.Offset.Zero).y + c.size.height
        if (map[key] != y) map[key] = y
    }
}
internal val LocalMenuEdges = androidx.compose.runtime.compositionLocalOf<MenuEdges?> { null }

@Composable
private fun MenuRow(
    s: Float, light: Boolean, label: String, value: String, chevron: Boolean = false, modifier: Modifier = Modifier,
    first: Boolean, last: Boolean, onLeft: () -> Unit, glyph: DrawScope.(Color) -> Unit, onClick: () -> Unit,
    onFocused: () -> Unit = {}, onRight: (() -> Unit)? = null,
    order: RowOrder? = null,
) {
    var focused by remember { mutableStateOf(false) }
    // Being moved (held OK): ▲ ▼ move it, OK (or ◀ ▶) puts it down.
    val moving = order?.moving == true
    // (The row's order comes new at every composition of the menu: read through one remembered holder, and the
    // effects below are always there, keyed by what they need. A widget's head chip with a parameter that changed at
    // each composition and effects that came and went broke Compose's slots once; the same shape is avoided here.)
    val ord by androidx.compose.runtime.rememberUpdatedState(order)
    // (Kept in view as it moves: moved up past the page's top it went out of sight under the clock, his video.)
    val seeIt = remember { androidx.compose.foundation.relocation.BringIntoViewRequester() }
    LaunchedEffect(moving, order?.at) { if (moving) { androidx.compose.runtime.withFrameNanos { }; androidx.compose.runtime.withFrameNanos { }; runCatching { seeIt.bringIntoView() } } }
    // (QA: the selected row, logged again when the same place shows another row.)
    LaunchedEffect(focused, label, value) { if (focused) android.util.Log.d("GlassMenuRow", "row|$label|$value|$chevron") }
    val pickNow = remember { { ord?.pick(); Unit } }
    val lit by animateFloatAsState(if (focused) 1f else 0f, tween(120), label = "rowLit")
    val ink = if (light) Color(0xFF111114) else Color.White
    val hi = if (light) Color(0xFF111114) else Color.White
    val fg = androidx.compose.ui.graphics.lerp(ink, if (light) Color.White else Color(0xFF111114), lit)
    val edges = LocalMenuEdges.current
    Row(
        modifier
            .fillMaxWidth()
            .height((34 * s).dp)
            .then(if (edges != null) Modifier.onPlaced { edges.note("row:" + label, it) } else Modifier)
            .bringIntoViewRequester(seeIt)
            .clip(RoundedCornerShape((12 * s).dp))
            .background(hi.copy(alpha = 0.95f * lit))
            .onFocusChanged { focused = it.isFocused; if (it.isFocused) onFocused() }
            .tvPress(onLong = if (order != null) pickNow else null, onKey = { ev ->
                val o = ord
                val mv = o?.moving == true
                when {
                    mv && ev.isSelect -> { if (ev.type == KeyEventType.KeyDown && ev.nativeKeyEvent.repeatCount == 0) o?.drop(); true }
                    mv && ev.type == KeyEventType.KeyDown -> {
                        when (ev.key) {
                            Key.DirectionUp -> o?.move(-1)
                            Key.DirectionDown -> o?.move(1)
                            // (Back too: taken here, it never reached the menu's own Back, and the row stayed picked up.)
                            Key.DirectionLeft, Key.DirectionRight, Key.Back -> o?.drop()
                            else -> {}
                        }
                        true
                    }
                    ev.type != KeyEventType.KeyDown -> false
                    ev.key == Key.DirectionLeft -> { onLeft(); true }
                    ev.key == Key.DirectionRight -> { onRight?.invoke(); true }
                    ev.key == Key.DirectionUp && first -> true
                    ev.key == Key.DirectionDown && last -> true
                    else -> false
                }
            }, onClick = onClick)
            .padding(horizontal = (10 * s).dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Canvas(Modifier.size((15 * s).dp)) { if (moving) moveGlyph(fg) else glyph(fg) }
        Spacer(Modifier.width((11 * s).dp))
        NameAndValue(Modifier.weight(1f), (8 * s).dp, { WidgetName(com.glasslauncher.tv.data.I18n.tr(label), fg, (12 * s).sp, weight = FontWeight.Medium, selected = focused, own = true) }) {
            if (moving) Text("▲ ▼", color = fg.copy(alpha = 0.75f), fontSize = (10 * s).sp, fontWeight = FontWeight.SemiBold)
            else if (value.isNotBlank()) WidgetName(com.glasslauncher.tv.data.I18n.tr(value), fg.copy(alpha = 0.6f), (10 * s).sp, weight = FontWeight.Medium, selected = focused, own = true)
        }
        if (chevron && !moving) {
            Spacer(Modifier.width((6 * s).dp))
            Canvas(Modifier.size((8 * s).dp)) {
                val p = Path().apply { moveTo(size.width * 0.32f, size.height * 0.15f); lineTo(size.width * 0.70f, size.height * 0.5f); lineTo(size.width * 0.32f, size.height * 0.85f) }
                drawPath(p, fg.copy(alpha = 0.6f), style = Stroke(size.width * 0.16f, cap = StrokeCap.Round))
            }
        }
    }
}

/** A row that can be moved within its page: [pick] (held OK) starts, [move] goes up (-1) or down (1), [drop] ends. */
internal class RowOrder(val moving: Boolean, val pick: () -> Unit, val move: (Int) -> Unit, val drop: () -> Unit, val at: Int = 0)

/** The trailer page's first row by one name, whether it says Play or Stop. */
private fun trailerName(label: String) = if (label == "Stop trailer") "Play trailer" else label

/** Two arrows, up and down: the row is being moved. */
private fun DrawScope.moveGlyph(c: Color) {
    val w = size.width; val h = size.height
    val up = Path().apply { moveTo(w * 0.5f, h * 0.06f); lineTo(w * 0.86f, h * 0.42f); lineTo(w * 0.14f, h * 0.42f); close() }
    val down = Path().apply { moveTo(w * 0.5f, h * 0.94f); lineTo(w * 0.86f, h * 0.58f); lineTo(w * 0.14f, h * 0.58f); close() }
    drawPath(up, c); drawPath(down, c)
}

/** One choice of a [MenuChips] row: its name, whether it is the one in use, its picture. */
private class Chip(val label: String, val on: Boolean, val glyph: DrawScope.(Color) -> Unit)

/**
 * A page's choices side by side in one row (his ask: the modes across, the other settings down the page): Left and
 * Right move between them (Left on the first goes back), Down to the settings under it. With more than four the
 * boxes show only their picture and the name of the one selected (or in use) is written under the row.
 */
@OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
@Composable
private fun MenuChips(
    s: Float, light: Boolean, chips: List<Chip>, reqs: List<FocusRequester>, onLeft: () -> Unit,
    onFocused: (Int) -> Unit, onClick: (Int) -> Unit,
) {
    val ink = if (light) Color(0xFF111114) else Color.White
    val hi = if (light) Color(0xFF111114) else Color.White
    val named = chips.size <= 4
    var at by remember { mutableStateOf(-1) }
    Column(Modifier.fillMaxWidth()) {
        // (Coming into the row from below or above: the one in use, not the one nearest by place (Posters, in the
        // middle, was selected on the way up from Collections, his photo: one OK from changing the screensaver).)
        val inUse = chips.indexOfFirst { it.on }
        val edges = LocalMenuEdges.current
        Row(Modifier.fillMaxWidth().focusProperties { enter = { reqs.getOrNull(inUse) ?: FocusRequester.Default } }.focusGroup()
            .then(if (edges != null) Modifier.onPlaced { edges.note("chips", it) } else Modifier),
            horizontalArrangement = Arrangement.spacedBy((5 * s).dp)) {
            chips.forEachIndexed { i, c ->
                var focused by remember { mutableStateOf(false) }
                val lit by animateFloatAsState(if (focused) 1f else 0f, tween(120), label = "chipLit")
                val fg = androidx.compose.ui.graphics.lerp(ink, if (light) Color.White else Color(0xFF111114), lit)
                // Without names (the themes) each box is a sample of what it chooses: never filled when selected
                // (a white box hid the light swatches: his photo), a bright ring and a little growth instead.
                if (!named) {
                    val grow by animateFloatAsState(if (focused) 1.1f else 1f, tween(140), label = "chipGrow")
                    val shape = RoundedCornerShape((10 * s).dp)
                    Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                        Box(
                            Modifier.fillMaxWidth().aspectRatio(1f).graphicsLayer { scaleX = grow; scaleY = grow }
                                .clip(shape)
                                .then(Modifier.border(((if (focused) 2f else 0.8f) * s).dp, ink.copy(alpha = if (focused) 0.95f else 0.22f), shape))
                                .focusRequester(reqs[i])
                                .onFocusChanged { focused = it.isFocused; if (it.isFocused) { at = i; onFocused(i); android.util.Log.d("GlassMenuRow", "chip|$i|${c.label}|${c.on}") } else if (at == i) at = -1 }
                                .tvPress(onKey = { ev ->
                                    when {
                                        ev.type != KeyEventType.KeyDown -> false
                                        ev.key == Key.DirectionLeft && i == 0 -> { onLeft(); true }
                                        ev.key == Key.DirectionRight && i == chips.lastIndex -> true
                                        ev.key == Key.DirectionUp -> true
                                        else -> false
                                    }
                                }, onClick = { onClick(i) }),
                        ) { Canvas(Modifier.matchParentSize()) { c.glyph(this, ink) } }
                        // The one in use: a small dot under its box.
                        Spacer(Modifier.height((5 * s).dp))
                        Box(Modifier.size((4 * s).dp).clip(androidx.compose.foundation.shape.CircleShape).background(ink.copy(alpha = if (c.on) 0.9f else 0f)))
                    }
                    return@forEachIndexed
                }
                Column(
                    Modifier.weight(1f).height((52 * s).dp)
                        .clip(RoundedCornerShape((11 * s).dp))
                        .background(hi.copy(alpha = 0.95f * lit + (if (c.on) 0.10f else 0.04f) * (1f - lit)))
                        .focusRequester(reqs[i])
                        .onFocusChanged { focused = it.isFocused; if (it.isFocused) { at = i; onFocused(i); android.util.Log.d("GlassMenuRow", "chip|$i|${c.label}|${c.on}") } else if (at == i) at = -1 }
                        .tvPress(onKey = { ev ->
                            when {
                                ev.type != KeyEventType.KeyDown -> false
                                ev.key == Key.DirectionLeft && i == 0 -> { onLeft(); true }
                                ev.key == Key.DirectionRight && i == chips.lastIndex -> true
                                ev.key == Key.DirectionUp -> true
                                else -> false
                            }
                        }, onClick = { onClick(i) }),
                    horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center,
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Canvas(Modifier.size((17 * s).dp)) { c.glyph(this, fg) }
                        // The one in use: a ring round its picture.
                        if (c.on) Canvas(Modifier.size((25 * s).dp)) { drawCircle(fg.copy(alpha = 0.85f), radius = size.minDimension / 2 - 1.5f, style = Stroke(1.6f * density)) }
                    }
                    if (named) {
                        Spacer(Modifier.height((3 * s).dp))
                        Text(com.glasslauncher.tv.data.I18n.tr(c.label), color = fg.copy(alpha = if (c.on || focused) 1f else 0.75f), fontSize = (8.5f * s).sp,
                            fontWeight = FontWeight.Medium, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                    }
                }
            }
        }
        if (!named) {
            val name = chips.getOrNull(at)?.label ?: chips.firstOrNull { it.on }?.label.orEmpty()
            Text(com.glasslauncher.tv.data.I18n.tr(name), color = ink.copy(alpha = 0.7f), fontSize = (9 * s).sp, fontWeight = FontWeight.Medium,
                modifier = Modifier.fillMaxWidth().padding(top = (5 * s).dp), textAlign = androidx.compose.ui.text.style.TextAlign.Center)
        }
        Spacer(Modifier.height((6 * s).dp))
    }
}

/** Plates behind the selected icon with "Colour on focus". */
/** *Selected icon*: its choices as they are named, the ones that count in the mode in use, and the one in use among them. */
val FOCUS_NAMES = mapOf("glass" to "As the theme", "deepen" to "Deepens", "rim" to "Outline", "rimIcon" to "Outline, icon's colour", "light" to "White plate", "dark" to "Dark plate", "amoled" to "Black plate")
fun focusLooks(st: com.glasslauncher.tv.data.Settings): List<String> {
    // (Plain plates have no theme's plate to fall back to; a plate behind the icon only shows with Colour on focus.)
    val plain = st.tilesOn && st.skinPlain
    return (if (plain) emptyList() else listOf("glass")) + listOf("deepen", "rim", "rimIcon") + (if (!plain && st.focusColor) listOf("light", "dark", "amoled") else emptyList())
}
fun focusLookNow(st: com.glasslauncher.tv.data.Settings): String = focusLooks(st).let { l -> st.focusLook.takeIf { it in l } ?: l.first() }
val PLATES = listOf("light", "dark", "glass", "amoled")
val PLATE_NAMES = mapOf("light" to "White", "dark" to "Dark", "glass" to "Glass", "amoled" to "Black AMOLED")

private fun DrawScope.plateGlyph(p: String, c: Color) {
    val r = androidx.compose.ui.geometry.CornerRadius(size.width * 0.26f)
    val fill = when (p) { "light" -> Color(0xFFE4E4EA); "dark" -> Color(0xFF2A2A2E); "amoled" -> Color.Black; else -> Color.White.copy(alpha = 0.28f) }
    drawRoundRect(fill, cornerRadius = r)
    drawRoundRect(c, cornerRadius = r, style = Stroke(size.width * 0.1f))
}

private val BG_MODES = listOf("carousel" to "Title backdrops", "image" to "My picture", "photos" to "Photos", "aerial" to "Videos")
/** The menu's background choice for a mode: "One video" (mode "video") is one of Videos' choices. */
private fun bgKey(mode: String) = if (mode == "video") "aerial" else mode

private fun themeLabel(t: String) = THEMES.firstOrNull { it.first == t }?.second ?: "Custom"

private fun open(ctx: android.content.Context, action: String) {
    for (a in listOf(action, android.provider.Settings.ACTION_SETTINGS)) {
        if (com.glasslauncher.tv.data.SystemSetup.openTvSettings(ctx, a)) return
    }
    toast(ctx, "This screen is not available on this device")
}

private fun longDate(): String =
    com.glasslauncher.tv.data.I18n.date("EEEE, d MMMM")

/** Thin line glyphs, drawn in the row's colour. */
/** The menu's line icons (also the widgets' shortcuts). */
internal fun DrawScope.menuGlyph(kind: String, c: Color) = glyph(kind, c)
/** On or Off, then the country the TV is seen from, either way (with the VPN off it is the TV's own). */
private fun vpnText(on: Boolean, country: String): String =
    listOf(com.glasslauncher.tv.data.I18n.tr(if (on) "On" else "Off"), com.glasslauncher.tv.data.Vpn.countryName(country)).filter { it.isNotBlank() }.joinToString(" · ")

private fun DrawScope.glyph(kind: String, c: Color) {
    val w = size.width
    val st = Stroke(w * 0.09f, cap = StrokeCap.Round)
    when (kind) {
        "library" -> {
            drawRoundRect(c, Offset(w * 0.10f, w * 0.18f), Size(w * 0.16f, w * 0.68f), CornerRadius(w * 0.04f), style = st)
            drawRoundRect(c, Offset(w * 0.36f, w * 0.10f), Size(w * 0.16f, w * 0.76f), CornerRadius(w * 0.04f), style = st)
            val p = Path().apply { moveTo(w * 0.62f, w * 0.24f); lineTo(w * 0.76f, w * 0.19f); lineTo(w * 0.94f, w * 0.80f); lineTo(w * 0.80f, w * 0.85f); close() }
            drawPath(p, c, style = st)
        }
        "sliders" -> for ((i, x) in listOf(0.3f, 0.7f, 0.45f).withIndex()) {
            val y = w * (0.22f + i * 0.28f)
            drawLine(c, Offset(w * 0.08f, y), Offset(w * 0.92f, y), w * 0.08f, StrokeCap.Round)
            drawCircle(c, w * 0.10f, Offset(w * x, y))
        }
        "gear" -> {
            val o = Offset(w / 2, w / 2)
            for (i in 0 until 8) {
                val a = Math.toRadians(i * 45.0)
                drawLine(c, Offset(o.x + (w * 0.30f * Math.cos(a)).toFloat(), o.y + (w * 0.30f * Math.sin(a)).toFloat()),
                    Offset(o.x + (w * 0.46f * Math.cos(a)).toFloat(), o.y + (w * 0.46f * Math.sin(a)).toFloat()), w * 0.13f, StrokeCap.Round)
            }
            drawCircle(c, w * 0.30f, o, style = st)
            drawCircle(c, w * 0.10f, o, style = st)
        }
        "wifi" -> {
            val o = Offset(w / 2, w * 0.84f)
            for (r in listOf(0.30f, 0.56f, 0.82f)) drawArc(c, -135f, 90f, false, Offset(o.x - w * r, o.y - w * r), Size(w * r * 2, w * r * 2), style = st)
            drawCircle(c, w * 0.07f, o)
        }
        "ethernet" -> {
            // A socket with its cable.
            drawRoundRect(c, Offset(w * 0.12f, w * 0.12f), Size(w * 0.76f, w * 0.56f), CornerRadius(w * 0.10f), style = st)
            for (x in listOf(0.34f, 0.5f, 0.66f)) drawLine(c, Offset(w * x, w * 0.28f), Offset(w * x, w * 0.44f), w * 0.08f, StrokeCap.Round)
            drawLine(c, Offset(w * 0.5f, w * 0.70f), Offset(w * 0.5f, w * 0.92f), w * 0.09f, StrokeCap.Round)
        }
        "headphones" -> {
            drawArc(c, 180f, 180f, false, Offset(w * 0.12f, w * 0.12f), Size(w * 0.76f, w * 0.76f), style = st)
            for (x in listOf(0.08f, 0.72f)) drawRoundRect(c, Offset(w * x, w * 0.52f), Size(w * 0.20f, w * 0.34f), CornerRadius(w * 0.08f))
        }
        "ha" -> {
            // A house.
            val p = Path().apply { moveTo(w * 0.14f, w * 0.5f); lineTo(w * 0.5f, w * 0.16f); lineTo(w * 0.86f, w * 0.5f) }
            drawPath(p, c, style = st)
            drawRoundRect(c, Offset(w * 0.24f, w * 0.46f), Size(w * 0.52f, w * 0.38f), androidx.compose.ui.geometry.CornerRadius(w * 0.04f), style = st)
        }
        "bluetooth" -> {
            // The Bluetooth rune.
            val p = Path().apply { moveTo(w * 0.28f, w * 0.32f); lineTo(w * 0.70f, w * 0.68f); lineTo(w * 0.50f, w * 0.88f); lineTo(w * 0.50f, w * 0.12f)
                lineTo(w * 0.70f, w * 0.32f); lineTo(w * 0.28f, w * 0.68f) }
            drawPath(p, c, style = st)
        }
        "background" -> {
            drawRoundRect(c, Offset(w * 0.06f, w * 0.16f), Size(w * 0.88f, w * 0.68f), CornerRadius(w * 0.12f), style = st)
            val p = Path().apply { moveTo(w * 0.18f, w * 0.72f); lineTo(w * 0.42f, w * 0.44f); lineTo(w * 0.58f, w * 0.60f); lineTo(w * 0.68f, w * 0.50f); lineTo(w * 0.84f, w * 0.72f) }
            drawPath(p, c, style = st)
            drawCircle(c, w * 0.07f, Offset(w * 0.70f, w * 0.32f))
        }
        "saver" -> {
            drawRoundRect(c, Offset(w * 0.06f, w * 0.18f), Size(w * 0.88f, w * 0.60f), CornerRadius(w * 0.10f), style = st)
            drawLine(c, Offset(w * 0.32f, w * 0.90f), Offset(w * 0.68f, w * 0.90f), w * 0.09f, StrokeCap.Round)
            val p = Path().apply { moveTo(w * 0.18f, w * 0.64f); quadraticTo(w * 0.40f, w * 0.36f, w * 0.56f, w * 0.52f); quadraticTo(w * 0.70f, w * 0.62f, w * 0.82f, w * 0.40f) }
            drawPath(p, c, style = st)
        }
        "trailer" -> {
            // A film strip with a play mark.
            drawRoundRect(c, Offset(w * 0.06f, w * 0.18f), Size(w * 0.88f, w * 0.64f), CornerRadius(w * 0.10f), style = st)
            for (x in listOf(0.18f, 0.82f)) for (y in listOf(0.32f, 0.50f, 0.68f)) drawCircle(c, w * 0.035f, Offset(w * x, w * y))
            val p = Path().apply { moveTo(w * 0.42f, w * 0.36f); lineTo(w * 0.64f, w * 0.50f); lineTo(w * 0.42f, w * 0.64f); close() }
            drawPath(p, c)
        }
        "stop" -> drawRoundRect(c, Offset(w * 0.22f, w * 0.22f), Size(w * 0.56f, w * 0.56f), CornerRadius(w * 0.08f), style = st)
        "play" -> {
            val p = Path().apply { moveTo(w * 0.28f, w * 0.16f); lineTo(w * 0.84f, w * 0.50f); lineTo(w * 0.28f, w * 0.84f); close() }
            drawPath(p, c, style = st)
        }
        "camera" -> {
            drawRoundRect(c, Offset(w * 0.06f, w * 0.26f), Size(w * 0.62f, w * 0.50f), CornerRadius(w * 0.12f), style = st)
            val p = Path().apply { moveTo(w * 0.70f, w * 0.44f); lineTo(w * 0.94f, w * 0.30f); lineTo(w * 0.94f, w * 0.72f); lineTo(w * 0.70f, w * 0.58f) }
            drawPath(p, c, style = st)
        }
        "recents" -> {
            // Two cards one behind the other, like an app switcher.
            drawRoundRect(c, Offset(w * 0.24f, w * 0.10f), Size(w * 0.62f, w * 0.52f), CornerRadius(w * 0.10f), style = st)
            drawRoundRect(c, Offset(w * 0.10f, w * 0.34f), Size(w * 0.62f, w * 0.52f), CornerRadius(w * 0.10f), style = st)
        }
        "inputs" -> {
            // A screen with an arrow going into it.
            drawRoundRect(c, Offset(w * 0.06f, w * 0.14f), Size(w * 0.88f, w * 0.58f), CornerRadius(w * 0.10f), style = st)
            drawLine(c, Offset(w * 0.30f, w * 0.88f), Offset(w * 0.70f, w * 0.88f), w * 0.09f, StrokeCap.Round)
            drawLine(c, Offset(w * 0.22f, w * 0.43f), Offset(w * 0.62f, w * 0.43f), w * 0.09f, StrokeCap.Round)
            val p = Path().apply { moveTo(w * 0.50f, w * 0.31f); lineTo(w * 0.64f, w * 0.43f); lineTo(w * 0.50f, w * 0.55f) }
            drawPath(p, c, style = st)
        }
        "plus" -> {
            drawLine(c, Offset(w * 0.5f, w * 0.16f), Offset(w * 0.5f, w * 0.84f), w * 0.09f, StrokeCap.Round)
            drawLine(c, Offset(w * 0.16f, w * 0.5f), Offset(w * 0.84f, w * 0.5f), w * 0.09f, StrokeCap.Round)
        }
        "vpn" -> {
            // A shield.
            val p = Path().apply { moveTo(w * 0.5f, w * 0.06f); lineTo(w * 0.86f, w * 0.20f); quadraticTo(w * 0.86f, w * 0.72f, w * 0.5f, w * 0.94f)
                quadraticTo(w * 0.14f, w * 0.72f, w * 0.14f, w * 0.20f); close() }
            drawPath(p, c, style = st)
            drawLine(c, Offset(w * 0.36f, w * 0.50f), Offset(w * 0.47f, w * 0.62f), w * 0.08f, StrokeCap.Round)
            drawLine(c, Offset(w * 0.47f, w * 0.62f), Offset(w * 0.66f, w * 0.38f), w * 0.08f, StrokeCap.Round)
        }
        "clean" -> {
            // Two sparkles.
            fun star(cx: Float, cy: Float, r: Float) = drawPath(Path().apply {
                moveTo(cx, cy - r); quadraticTo(cx, cy, cx + r, cy); quadraticTo(cx, cy, cx, cy + r); quadraticTo(cx, cy, cx - r, cy); quadraticTo(cx, cy, cx, cy - r); close() }, c)
            star(w * 0.42f, w * 0.56f, w * 0.36f); star(w * 0.80f, w * 0.20f, w * 0.17f)
        }
        "ask" -> {
            // A large sparkle and a small one: Gemini's mark.
            fun star(cx: Float, cy: Float, r: Float) = drawPath(Path().apply {
                moveTo(cx, cy - r); quadraticTo(cx, cy, cx + r, cy); quadraticTo(cx, cy, cx, cy + r); quadraticTo(cx, cy, cx - r, cy); quadraticTo(cx, cy, cx, cy - r); close() }, c, style = st)
            star(w * 0.44f, w * 0.54f, w * 0.38f); star(w * 0.82f, w * 0.18f, w * 0.15f)
        }
        "apps" -> {
            // Nine small squares: every app.
            for (i in 0..2) for (j in 0..2) drawRoundRect(c, Offset(w * (0.10f + i * 0.30f), w * (0.10f + j * 0.30f)), Size(w * 0.20f, w * 0.20f), CornerRadius(w * 0.05f))
        }
        "sleep" -> {
            // A crescent moon.
            val moon = Path().apply { addOval(androidx.compose.ui.geometry.Rect(Offset(w * 0.5f, w * 0.5f), w * 0.34f)) }
            val bite = Path().apply { addOval(androidx.compose.ui.geometry.Rect(Offset(w * 0.66f, w * 0.38f), w * 0.30f)) }
            drawPath(Path().apply { op(moon, bite, androidx.compose.ui.graphics.PathOperation.Difference) }, c)
        }
        "phone" -> {
            // A phone with its home bar.
            drawRoundRect(c, Offset(w * 0.28f, w * 0.06f), Size(w * 0.44f, w * 0.88f), CornerRadius(w * 0.10f), style = st)
            drawLine(c, Offset(w * 0.42f, w * 0.80f), Offset(w * 0.58f, w * 0.80f), w * 0.08f, StrokeCap.Round)
        }
        "widgets" -> {
            // Four rounded squares, one filled.
            val q = w * 0.36f; val g = w * 0.08f; val o = (w - 2 * q - g) / 2f
            drawRoundRect(c, Offset(o, o), Size(q, q), CornerRadius(q * 0.28f))
            drawRoundRect(c, Offset(o + q + g, o), Size(q, q), CornerRadius(q * 0.28f), style = st)
            drawRoundRect(c, Offset(o, o + q + g), Size(q, q), CornerRadius(q * 0.28f), style = st)
            drawRoundRect(c, Offset(o + q + g, o + q + g), Size(q, q), CornerRadius(q * 0.28f), style = st)
        }
        "search" -> {
            // A magnifying glass.
            drawCircle(c, w * 0.27f, Offset(w * 0.42f, w * 0.42f), style = st)
            drawLine(c, Offset(w * 0.62f, w * 0.62f), Offset(w * 0.88f, w * 0.88f), w * 0.09f, StrokeCap.Round)
        }
        "profile" -> {
            // A head and shoulders.
            drawCircle(c, w * 0.17f, Offset(w / 2, w * 0.32f), style = st)
            drawArc(c, 180f, 180f, false, Offset(w * 0.16f, w * 0.58f), Size(w * 0.68f, w * 0.60f), style = st)
        }
        "dotOn" -> { drawCircle(c, w * 0.42f, Offset(w / 2, w / 2), style = st); drawCircle(c, w * 0.24f, Offset(w / 2, w / 2)) }
        "dotOff" -> drawCircle(c, w * 0.42f, Offset(w / 2, w / 2), style = st)
        // A page inside (›).
        "more" -> { drawLine(c, Offset(w * 0.38f, w * 0.22f), Offset(w * 0.66f, w * 0.5f), w * 0.09f, StrokeCap.Round); drawLine(c, Offset(w * 0.66f, w * 0.5f), Offset(w * 0.38f, w * 0.78f), w * 0.09f, StrokeCap.Round) }
        "theme" -> {
            drawCircle(c, w * 0.42f, Offset(w / 2, w / 2), style = st)
            drawArc(c, 90f, 180f, true, Offset(w * 0.08f, w * 0.08f), Size(w * 0.84f, w * 0.84f))
        }
    }
}

/** Small preview of a theme: the plate colour it gives the icons. */
private fun DrawScope.swatch(key: String, light: Boolean) {
    val w = size.width
    val (fill, edge) = when (key) {
        "bow" -> Color(0xFFF2EFE8) to Color(0xFF111114)
        "amoled" -> Color.Black to Color.White.copy(alpha = 0.5f)
        "clear" -> Color.White.copy(alpha = 0.14f) to Color.White.copy(alpha = 0.35f)
        "liquid" -> Color.White.copy(alpha = 0.32f) to Color.White.copy(alpha = 0.7f)
        else -> Color.White.copy(alpha = 0.06f) to Color.White.copy(alpha = 0.9f)
    }.let { (f, e) -> if (light && key != "bow" && key != "amoled") Color(0x22000000) to Color(0x66000000) else f to e }
    drawRoundRect(fill, cornerRadius = CornerRadius(w * 0.28f))
    drawRoundRect(edge, cornerRadius = CornerRadius(w * 0.28f), style = Stroke(w * 0.07f))
    if (key == "bow") drawCircle(Color(0xFF111114), w * 0.16f, Offset(w / 2, w / 2))
}

/** A theme as a whole box (the menu's theme row): its own surface, the same size and shape for every theme. */
private fun DrawScope.themeTile(key: String, light: Boolean) {
    val w = size.width; val h = size.height
    val ink = if (light) Color(0xFF111114) else Color.White
    when (key) {
        "bow" -> { drawRect(Color(0xFFF2EFE8)); drawCircle(Color(0xFF111114), w * 0.12f, Offset(w / 2, h / 2)) }
        "amoled" -> { drawRect(Color.Black); drawCircle(Color.White.copy(alpha = 0.85f), w * 0.12f, Offset(w / 2, h / 2)) }
        else -> {
            // The glass themes: how much of the page shows through, darkest to lightest, and a light top edge.
            val a = when (key) { "clear" -> 0.10f; "water_still" -> 0.18f; "water" -> 0.26f; else -> 0.40f }
            drawRect(ink.copy(alpha = a))
            drawRect(androidx.compose.ui.graphics.Brush.verticalGradient(listOf(ink.copy(alpha = 0.35f), Color.Transparent), endY = h * 0.45f))
            // Dynamic Glass: two waves, like water (his ask: not a circle).
            if (key == "water") for (row in 0..1) {
                val y0 = h * (0.50f + row * 0.17f); val amp = h * 0.055f
                val path = Path().apply {
                    moveTo(w * 0.20f, y0)
                    var x = w * 0.20f
                    while (x < w * 0.80f) {
                        val nx = x + w * 0.15f
                        quadraticTo(x + w * 0.075f, y0 + (if (((x - w * 0.20f) / (w * 0.15f)).toInt() % 2 == 0) -amp else amp), nx, y0)
                        x = nx
                    }
                }
                drawPath(path, ink.copy(alpha = 0.6f), style = Stroke(w * 0.045f, cap = StrokeCap.Round))
            }
            if (key == "water_still") drawLine(ink.copy(alpha = 0.55f), Offset(w * 0.28f, h * 0.66f), Offset(w * 0.72f, h * 0.66f), w * 0.05f, cap = StrokeCap.Round)
            if (key == "liquid") drawCircle(ink.copy(alpha = 0.6f), w * 0.10f, Offset(w / 2, h / 2))
        }
    }
}


/** One input in the menu, drawn like a dock icon: its picture on a glass plate that grows when selected. */
@Composable
private fun InputTile(app: GlassApp, input: com.glasslauncher.tv.data.Inputs.Input, s: Float, light: Boolean, modifier: Modifier,
                      onLeft: (() -> Unit)?, onClick: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    val k by animateFloatAsState(if (focused) 1.06f else 1f, tween(140), label = "inputTile")
    val entry = remember(input.id, input.label) {
        com.glasslauncher.tv.data.AppEntry(com.glasslauncher.tv.data.Inputs.PREFIX + input.id, input.label, android.content.ComponentName(app.packageName, "input"), true)
    }
    val art by produceState(app.apps.cachedArtwork(entry), entry, app.icons.rev.intValue) { value = app.apps.artwork(entry) }
    val shape = RoundedCornerShape((10 * s).dp)
    Box(
        modifier.aspectRatio(16f / 9f).graphicsLayer { scaleX = k; scaleY = k }
            .clip(shape).background(if (light) Color(0x14000000) else Color.White.copy(alpha = 0.06f))
            .then(androidx.compose.ui.Modifier.border(if (focused) (1.4f * s).dp else (0.6f * s).dp, (if (light) Color.Black else Color.White).copy(alpha = if (focused) 0.8f else 0.2f), shape))
            .onFocusChanged { focused = it.isFocused }
            .tvPress(onKey = { ev -> if (ev.type == KeyEventType.KeyDown && ev.key == Key.DirectionLeft && onLeft != null) { onLeft(); true } else false }, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        art?.let { androidx.compose.foundation.Image(it.bmp, input.label, Modifier.fillMaxSize(), contentScale = androidx.compose.ui.layout.ContentScale.Crop) }
    }
}

internal val POSTER_MOVES = listOf("slide", "zoom", "off")
internal fun posterMove(st: com.glasslauncher.tv.data.Settings) = when (st.saverPosterMove) { "zoom" -> "Zoom"; "off" -> "Off"; else -> "Slide" }

/** The menu's Screensaver page with *Photos* or *Posters* chosen: that kind's own rows. (A function of its own: the menu's is at the JVM's limit.) */
private fun saverPhotoMenuRows(app: GlassApp, pick: (PickDialog) -> Unit): List<Triple<String, String, () -> Unit>> = buildList {
    val st = app.settings; val P = com.glasslauncher.tv.data.Photos; val src = P.saverSource(st)
    if (st.saverMode == "slideshow") { add(Triple("Posters move", posterMove(st)) { st.saverPosterMove = POSTER_MOVES[(POSTER_MOVES.indexOf(st.saverPosterMove) + 1).mod(POSTER_MOVES.size)] }); return@buildList }
    add(Triple("Show photos from", P.nameOf(app, src).substringBefore(" (") + " ›") {
        pick(PickDialog("Show photos from", "", P.forSaverSources(app).map { k -> PickRow(P.nameOf(app, k), "", { if (P.saverSource(st) == k) "✓" else "" }) { st.saverPhotoSource = k } }, st.menuStyle)) })
    if (src in P.WITH_SUBJECT) add(Triple("Subject", P.topicName(st.photoTopic) + " ›") {
        pick(PickDialog("Subject", "", P.topicsFor(src).map { w -> PickRow(P.topicName(w), "", { if (st.photoTopic == w) "✓" else "" }) { st.photoTopic = w } }, st.menuStyle)) })
    add(Triple("New photo after", st.saverPhotoSec.let { v -> if (v < 60) "$v s" else "${v / 60} min" }) {
        st.saverPhotoSec = P.SAVER_SECS[(P.SAVER_SECS.indexOf(st.saverPhotoSec) + 1).mod(P.SAVER_SECS.size)] })
    add(Triple("Upright photos whole", if (st.saverPhotoWhole) "On" else "Off") { st.saverPhotoWhole = !st.saverPhotoWhole })
    add(Triple("Slow zoom", if (st.saverPhotoZoom) "On" else "Off") { st.saverPhotoZoom = !st.saverPhotoZoom })
    add(Triple("Shuffle photos", if (st.photoShuffle) "On" else "Off") { st.photoShuffle = !st.photoShuffle })
}

/** The menu's Background page with Title backdrops chosen: the carousel's own choices (out of the menu itself: it had grown past what one function may hold). */
private fun carouselMenuRows(app: com.glasslauncher.tv.GlassApp, pick: (DialogState) -> Unit): List<Triple<String, String, () -> Unit>> = buildList {
    val st = app.settings
    add(Triple("Next slide", "") { HeroSwipe.step(1) })
                        fun onOff(b: Boolean) = if (b) "On" else "Off"
                        add(Triple("Layout", if (st.heroLayout == "comfortable") "Comfortable" else "Compact") { st.heroLayout = if (st.heroLayout == "comfortable") "compact" else "comfortable" })
                        if (!com.glasslauncher.tv.data.Store.PLAY) {
                            add(Triple("What Play does", PLAY_DOES.getValue(st.playDoes)) { val o = PLAY_DOES.keys.toList(); st.playDoes = o[(o.indexOf(st.playDoes) + 1).mod(o.size)] })
                            add(Triple("Source badges", onOff(st.srcBadges)) { st.srcBadges = !st.srcBadges })
                            if (st.srcBadges) add(Triple("Badges' place", BADGE_PLACES[st.badgePlace] ?: "Under the year and genre") { val o = BADGE_PLACES.keys.toList(); st.badgePlace = o[(o.indexOf(st.badgePlace) + 1).mod(o.size)] })
                            if (st.srcBadges) add(Triple("Badge look", com.glasslauncher.tv.data.I18n.tr(badgeLookName(st.badgeStyle)) + " ›") { pick(badgeLooks(app, { st.badgeStyle }, true, pick) { st.badgeStyle = it }) })
                            if (st.srcBadges && hasCorners(st.badgeStyle)) add(Triple("Badge corners", BADGE_CORNERS[st.badgeCorners] ?: "Rounded") { val o = BADGE_CORNERS.keys.toList(); st.badgeCorners = o[(o.indexOf(st.badgeCorners) + 1).mod(o.size)] })
                        }
                        if (st.heroLayout != "comfortable") add(Triple("Buttons", when (st.heroButtons) { "apple" -> "Play + Next"; "play" -> "Play only"; else -> "Hidden" }) {
                            val o = listOf("apple", "play", "hidden"); st.heroButtons = o[(o.indexOf(st.heroButtons).coerceAtLeast(0) + 1).mod(o.size)] })
                        add(Triple("+ button", onOff(st.heroPlus)) { st.heroPlus = !st.heroPlus })
                        if (!com.glasslauncher.tv.data.Store.PLAY) add(Triple("Trailer button", onOff(st.trailerButton)) { st.trailerButton = !st.trailerButton })
                        add(Triple("More button", onOff(st.heroMoreBtn)) { st.heroMoreBtn = !st.heroMoreBtn })
                        add(Triple("Button look", if (st.heroButtonLook == "theme") "With the theme" else "Dark") { st.heroButtonLook = if (st.heroButtonLook == "theme") "dark" else "theme" })
                        add(Triple("Carousel shade", if (st.carouselShade == "off") "Off" else "On") { st.carouselShade = if (st.carouselShade == "off") "on" else "off" })
                        if (st.carouselShade != "off") {
                            add(Triple("Shade strength", "${st.shadeStrength}%") { val o = listOf(50, 75, 100, 125, 150); st.shadeStrength = o[(o.indexOf(st.shadeStrength).coerceAtLeast(0) + 1).mod(o.size)] })
                            add(Triple("Shade colour", if (st.shadeTint) "The picture's colour" else "Black") { st.shadeTint = !st.shadeTint })
                        }
                        add(Triple("Animation", when (st.slideAnim) { "apple" -> "Apple TV"; "slide" -> "Slide"; else -> "Fade" }) { val o = listOf("apple", "slide", "fade"); st.slideAnim = o[(o.indexOf(st.slideAnim).coerceAtLeast(0) + 1).mod(o.size)]; st.ownPerf("slideAnim") })
                        add(Triple("Dots", when (st.dotsMode) { "window" -> "Dots"; "liquid" -> "Liquid glass dots"; "progress" -> "Progress bar"; else -> "Hidden" }) {
                            val o = listOf("window", "liquid", "progress", "hidden"); st.dotsMode = o[(o.indexOf(st.dotsMode).coerceAtLeast(0) + 1).mod(o.size)] })
                        add(Triple("Picture quality", when (st.imageQuality) { "high" -> "High (1280 px)"; "hd" -> "1280 enhanced"; else -> "Maximum (original)" }) {
                            val o = listOf("high", "hd", "max"); st.imageQuality = o[(o.indexOf(st.imageQuality).coerceAtLeast(0) + 1).mod(o.size)]; st.ownPerf("imageQuality") })
                        add(Triple("Details and synopsis language", com.glasslauncher.tv.data.LANG_NAMES[st.descLang] ?: "English") {
                            val o = com.glasslauncher.tv.data.TMDB_LANGS.keys.toList(); st.descLang = o[(o.indexOf(st.descLang).coerceAtLeast(0) + 1).mod(o.size)]; app.catalogs.clearEnrichment() })
                        add(Triple("Slides change on their own", onOff(st.heroAutoplay)) { st.heroAutoplay = !st.heroAutoplay })
                        if (st.heroAutoplay) add(Triple("Every", "${st.heroIntervalSec} s") { val o = listOf(5, 7, 9, 12, 15, 20, 30); st.heroIntervalSec = o[(o.indexOf(st.heroIntervalSec).coerceAtLeast(0) + 1).mod(o.size)] })
                        add(Triple("Backdrop gallery", if (st.heroGallery) "${st.galleryShots} pictures" else "Off") {
                            if (!st.heroGallery) { st.heroGallery = true; st.galleryShots = 2 } else if (st.galleryShots >= 6) st.heroGallery = false else st.galleryShots = st.galleryShots + 1
                            st.ownPerf("heroGallery"); st.ownPerf("galleryShots") })
                        fun <T> next(o: List<T>, v: T) = o[(o.indexOf(v).coerceAtLeast(0) + 1).mod(o.size)]
                        if (st.heroLayout == "comfortable") {
                            // Comfortable's own choices, in the order they stand on screen.
                            val posNames = mapOf("tl" to "Top left", "cl" to "Centre left", "bl" to "Bottom left", "tr" to "Top right", "cr" to "Centre right", "br" to "Bottom right", "rotate" to "Rotating")
                            add(Triple("Style", when (st.comfyStyle) { "logo" -> "Logo only"; "backdrop" -> "Backdrop only"; else -> "Complete" }) { st.comfyStyle = next(listOf("full", "logo", "backdrop"), st.comfyStyle) })
                            add(Triple("Position", posNames[st.comfyPos] ?: "Centre left") { st.comfyPos = next(posNames.keys.toList(), st.comfyPos) })
                            if (st.comfyStyle == "full") {
                                add(Triple("TMDB rating", onOff(st.comfyRating)) { st.comfyRating = !st.comfyRating })
                                if (!com.glasslauncher.tv.data.Store.PLAY) add(Triple("IMDb rating", onOff(st.comfyImdb)) { st.comfyImdb = !st.comfyImdb })
                                add(Triple("Trakt rating", onOff(st.comfyTrakt)) { st.comfyTrakt = !st.comfyTrakt })
                                add(Triple("Year", onOff(st.comfyYear)) { st.comfyYear = !st.comfyYear })
                                add(Triple("Age rating", onOff(st.comfyCert)) { st.comfyCert = !st.comfyCert })
                                add(Triple("Release date", onOff(st.comfyRelease)) { st.comfyRelease = !st.comfyRelease })
                                add(Triple("Runtime or seasons", onOff(st.comfyRuntime)) { st.comfyRuntime = !st.comfyRuntime })
                                add(Triple("Genres", onOff(st.comfyGenres)) { st.comfyGenres = !st.comfyGenres })
                                add(Triple("Watched badge", onOff(st.comfyWatched)) { st.comfyWatched = !st.comfyWatched })
                                add(Triple("Synopsis", when (st.comfySynopsis) { "2" -> "Short (2 lines)"; "8" -> "Long (as many as fit)"; "off" -> "Hidden"; else -> "Normal (4 lines)" }) { st.comfySynopsis = next(listOf("4", "2", "8", "off"), st.comfySynopsis) })
                                add(Triple("Cast", onOff(st.heroCast)) { st.heroCast = !st.heroCast })
                                if (st.heroCast) add(Triple("Cast photos", when (st.heroCastPhotos) { "each" -> "Each one next to its name"; "none" -> "Names only"; else -> "Together, before the names" }) {
                                    st.heroCastPhotos = next(listOf("grouped", "each", "none"), st.heroCastPhotos) })
                                add(Triple("Streaming services", onOff(st.heroServices)) { st.heroServices = !st.heroServices })
                                if (st.heroServices) add(Triple("Only my platforms", onOff(st.heroServicesMine)) { st.heroServicesMine = !st.heroServicesMine })
                            }
                            add(Triple("Text size", "${(st.synopsisScale * 100).toInt()}%") { st.synopsisScale = next(listOf(0.8f, 0.9f, 1.0f, 1.1f, 1.25f), listOf(0.8f, 0.9f, 1.0f, 1.1f, 1.25f).minByOrNull { kotlin.math.abs(it - st.synopsisScale) }!!) })
                        } else {
                        add(Triple("Synopsis", if (st.showSynopsis) "${st.synopsisLines} lines" else "Off") {
                            if (!st.showSynopsis) { st.showSynopsis = true; st.synopsisLines = 2 } else if (st.synopsisLines >= 6) st.showSynopsis = false else st.synopsisLines = st.synopsisLines + 1 })
                        if (st.showSynopsis) add(Triple("Synopsis only when selected", onOff(st.synopsisOnFocus)) { st.synopsisOnFocus = !st.synopsisOnFocus })
                        add(Triple("Rating and year", onOff(st.showMeta)) { st.showMeta = !st.showMeta })
                        add(Triple("Genres", onOff(st.showGenres)) { st.showGenres = !st.showGenres })
                        }
                        add(Triple("Title as", when (st.titleMode) { "text" -> "Text"; "hidden" -> "Hidden"; else -> "Logo" }) { st.titleMode = next(listOf("logo", "text", "hidden"), st.titleMode) })
                        add(Triple("Where slides change", if (st.heroAutoplayWhere == "carousel") "Only on the carousel" else "Always") { st.heroAutoplayWhere = if (st.heroAutoplayWhere == "carousel") "always" else "carousel"; st.ownPerf("heroAutoplayWhere") })
                        add(Triple("Transition", "${st.transitionMs} ms") { st.transitionMs = next(listOf(300, 500, 700, 900, 1200, 1500), listOf(300, 500, 700, 900, 1200, 1500).minByOrNull { kotlin.math.abs(it - st.transitionMs) }!!); st.ownPerf("transitionMs") })
                        if (!com.glasslauncher.tv.data.Store.PLAY) add(Triple("Hide everything during trailers", onOff(st.trailerHideAll)) { st.trailerHideAll = !st.trailerHideAll })
                        val comfy = st.heroLayout == "comfortable"
                        add(Triple("Logo size", "${(st.titleScale * 100).toInt()}%") { val o = listOf(0.5f, 0.6f, 0.7f, 0.8f, 1.0f, 1.2f); st.titleScale = o[(o.indexOfFirst { kotlin.math.abs(it - st.titleScale) < 0.03f }.coerceAtLeast(0) + 1).mod(o.size)] })
                        add(Triple("Home goes to the first slide", onOff(st.homeFirstSlide)) { st.homeFirstSlide = !st.homeFirstSlide })
                    }
