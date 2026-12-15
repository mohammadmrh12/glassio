package com.glasslauncher.tv.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.glasslauncher.tv.GlassApp
import com.glasslauncher.tv.data.I18n
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/*
 * Four widgets about the TV's connections and upkeep (his ask): Wi-Fi (or the cable), the Bluetooth devices connected,
 * the VPN, and Clean and speed up. Each shows its state in the card; OK does what the menu's row does.
 */

/** The kinds kept in this file. */
internal val NET_KINDS = setOf("wifi", "bluetooth", "vpn", "clean")

/** The network: its kind and name, the address, and for Wi-Fi the signal and the link's speed. */
private data class NetNow(val kind: String, val name: String, val ip: String, val bars: Int, val mbps: Int)

/** The Wi-Fi name last read (OK on the widget is no composable: it reads this). */
@Volatile private var lastSsid = ""

/** What a phone's camera reads to join the Wi-Fi, when the widget shows the code and it has what it needs; else null. */
private fun guestCode(app: GlassApp, w: Widget, ssid: String): Pair<String, String>? {
    val st = app.settings
    if (!w.on("qr", true)) return null
    val name = st.wifiQrName.ifBlank { ssid }
    return com.glasslauncher.tv.data.WifiQr.text(name, st.wifiQrPass, st.wifiQrSec)?.let { name to it }
}

private fun readNet(app: GlassApp): NetNow {
    val snap = runCatching { com.glasslauncher.tv.data.SystemInfo.read(app, false) }.getOrNull()
    val cm = app.getSystemService(android.net.ConnectivityManager::class.java)
    val c = runCatching { cm.getNetworkCapabilities(cm.activeNetwork) }.getOrNull()
    val kind = when {
        c == null -> "Offline"
        c.hasTransport(android.net.NetworkCapabilities.TRANSPORT_ETHERNET) -> "Ethernet"
        c.hasTransport(android.net.NetworkCapabilities.TRANSPORT_WIFI) -> "Wi-Fi"
        else -> "Online"
    }
    var bars = -1; var mbps = -1
    if (kind == "Wi-Fi") runCatching {
        @Suppress("DEPRECATION") val wi = app.applicationContext.getSystemService(android.net.wifi.WifiManager::class.java).connectionInfo
        @Suppress("DEPRECATION") val level = android.net.wifi.WifiManager.calculateSignalLevel(wi.rssi, 5)
        bars = level
        mbps = wi.linkSpeed
    }
    // (The menu's own reading of the name: "Wi-Fi · <name>" or "Ethernet"; only the name is kept here.)
    val name = snap?.net.orEmpty().substringAfter(" · ", "").ifBlank { "" }
    lastSsid = if (kind == "Wi-Fi") name else ""
    return NetNow(kind, name, snap?.ip.orEmpty(), bars, mbps)
}

@Composable
internal fun NetBody(app: GlassApp, w: Widget, s: Float, ink: Color, soft: Color, accent: Color) {
    when (w.kind) {
        "wifi" -> WifiBody(app, w, s, ink, soft, accent)
        "bluetooth" -> BtBody(app, w, s, ink, soft, accent)
        "vpn" -> VpnBody(app, w, s, ink, soft, accent)
        else -> CleanBody(app, w, s, ink, soft, accent)
    }
}

/**
 * The four cards' one layout, as Apple's widgets are laid out (his photo: they were not in order): the heading top left and the
 * icon top right, the main value big at the bottom left and its details under it, each on one line. Tiny: the icon
 * and the value, centred.
 */
@Composable
private fun NetCard(w: Widget, s: Float, ink: Color, soft: Color, accent: Color, head: String, glyph: String, glyphInk: Color,
                    main: String, mainInk: Color, lines: List<String>) {
    val sh = if (ink == Color.White) InkShadow else null
    val big = w.size == "m" || w.size == "l"
    if (w.size == "t") Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
        Canvas(Modifier.size((26 * s).dp)) { menuGlyph(glyph, glyphInk) }
        Spacer(Modifier.height((5 * s).dp))
        FitText(main, mainInk, 11f * s, 7f * s, FontWeight.SemiBold, 1, null, center = true)
    } else Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.SpaceBetween) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
            Box(Modifier.weight(1f)) { Head(head, accent, s) }
            Canvas(Modifier.size((if (big) 22 else 20).let { it * s }.dp)) { menuGlyph(glyph, glyphInk) }
        }
        Column {
            // (Shrunk to its card, never cut: "Connect…", "Nothing …" in a Small card, his photo. A long main value takes two
            // lines in a Small card before it gets smaller.)
            FitText(main, mainInk, (if (big) 22f else 18f) * s, 11f * s, FontWeight.SemiBold, if (!big && ' ' in main.trim()) 2 else 1, sh)
            lines.filter { it.isNotBlank() }.take(2).forEach { FitText(it, soft, 10f * s, 7f * s, FontWeight.Medium, 1, null) }
        }
    }
}

/** One line (or [lines]) of a card's writing: as big as [max] sp, smaller down to [min] when it doesn't fit, then cut. */
@Composable
internal fun FitText(text: String, color: Color, max: Float, min: Float, weight: FontWeight, lines: Int, shadow: androidx.compose.ui.graphics.Shadow?, center: Boolean = false) {
    val big = grown(max.sp).value; val small = grown(min.sp).value.coerceAtMost(big)
    androidx.compose.foundation.text.BasicText(written(text), Modifier.fillMaxWidth(),
        style = solidStyle(figures(androidx.compose.material3.LocalTextStyle.current, big.sp)).merge(TextStyle(color = color, fontWeight = solidWeight(weight, big.sp), shadow = shadow,
            textAlign = if (center) androidx.compose.ui.text.style.TextAlign.Center else androidx.compose.ui.text.style.TextAlign.Start)),
        maxLines = lines, overflow = TextOverflow.Ellipsis,
        autoSize = androidx.compose.foundation.text.TextAutoSize.StepBased(small.sp, big.sp, 0.5.sp))
}

@Composable
private fun WifiBody(app: GlassApp, w: Widget, s: Float, ink: Color, soft: Color, accent: Color) {
    val still = LocalWidgetHome.current
    val n by produceState<NetNow?>(null, still) {
        while (true) { value = withContext(Dispatchers.IO) { readNet(app) }; delay(if (still) 60_000 else 10_000) }
    }
    val x = n
    val main = x?.name?.ifBlank { null } ?: I18n.tr(if (x == null) "Reading…" else if (x.kind == "Offline") "Offline" else "Connected")
    val signal = if (x != null && x.bars >= 0) I18n.tr("Signal") + " ${x.bars + 1}/5" + (if (x.mbps > 0) " · ${x.mbps} Mbps" else "") else ""
    // (The code for guests, EB's ask: in the card from Small up; Tiny shows it large on OK.)
    val code = if (w.size == "t") null else guestCode(app, w, x?.name.orEmpty())
    if (code != null) WifiQrCard(w, s, ink, soft, accent, code.first, code.second)
    else NetCard(w, s, ink, soft, accent, I18n.tr(if (x?.kind == "Ethernet") "Ethernet" else "Wi-Fi"), "wifi", ink, main, ink,
        listOf(x?.ip.orEmpty(), signal))
}

/** The Wi-Fi card with its code for guests: the code as large as the card allows, the network's name beside or under it. */
@Composable
private fun WifiQrCard(w: Widget, s: Float, ink: Color, soft: Color, accent: Color, name: String, code: String) {
    val qr = androidx.compose.runtime.remember(code) { com.glasslauncher.tv.net.Net.qr(code, 480).asImageBitmap() }
    val sh = if (ink == Color.White) InkShadow else null
    val hint = I18n.tr("Scan with a phone's camera to join")
    if (w.size == "m") Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f).fillMaxHeight(), verticalArrangement = Arrangement.SpaceBetween) {
            Head(I18n.tr("Wi-Fi for guests"), accent, s)
            Column {
                FitText(name, ink, 20f * s, 10f * s, FontWeight.SemiBold, 2, sh)
                FitText(hint, soft, 10f * s, 7f * s, FontWeight.Medium, 2, null)
            }
        }
        Spacer(Modifier.width((8 * s).dp))
        QrPic(qr, Modifier.fillMaxHeight(), s)
    } else Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
        if (w.size == "l") Box(Modifier.fillMaxWidth().padding(bottom = (5 * s).dp)) { Head(I18n.tr("Wi-Fi for guests"), accent, s) }
        Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) { QrPic(qr, Modifier.fillMaxHeight(), s) }
        Spacer(Modifier.height((3 * s).dp))
        FitText(name, ink, (if (w.size == "l") 16f else 10f) * s, 7f * s, FontWeight.SemiBold, 1, sh, center = true)
        if (w.size == "l") FitText(hint, soft, 10f * s, 7f * s, FontWeight.Medium, 1, null, center = true)
    }
}

/** A QR code as a square as tall as its room, its squares sharp. */
@Composable
private fun QrPic(qr: androidx.compose.ui.graphics.ImageBitmap, modifier: Modifier, s: Float) =
    androidx.compose.foundation.Image(qr, null, modifier.aspectRatio(1f, matchHeightConstraintsFirst = true).clip(androidx.compose.foundation.shape.RoundedCornerShape((6 * s).dp)),
        filterQuality = androidx.compose.ui.graphics.FilterQuality.None)

@Composable
private fun BtBody(app: GlassApp, w: Widget, s: Float, ink: Color, soft: Color, accent: Color) {
    val list by com.glasslauncher.tv.data.Bluetooth.list.collectAsState()
    val still = LocalWidgetHome.current
    val worked = com.glasslauncher.tv.data.LocalShell.worked(app)
    // (Read through TV access, only where it has worked: every 30 s while the card shows.)
    LaunchedEffect(worked, still) {
        if (!worked) return@LaunchedEffect
        while (true) { withContext(Dispatchers.IO) { com.glasslauncher.tv.data.Bluetooth.refresh(app) }; delay(if (still) 120_000 else 30_000) }
    }
    // (The remote and the TV's own peripherals left out, as in the menu.)
    val devs = list.filter { it.connected && !it.remote && (it.kind and 0x1F00) != 0x0500 }
    val names = devs.map { it.name + if (it.battery >= 0) " · ${it.battery}%" else "" }
    val main = when { !worked -> I18n.tr("Needs TV access (ADB)"); devs.isEmpty() -> I18n.tr("Nothing connected"); else -> names.first() }
    NetCard(w, s, ink, soft, accent, I18n.tr("Bluetooth"), "bluetooth", ink, main, if (devs.isEmpty()) soft else ink, names.drop(1))
}

@Composable
private fun VpnBody(app: GlassApp, w: Widget, s: Float, ink: Color, soft: Color, accent: Color) {
    val on by com.glasslauncher.tv.data.Vpn.on.collectAsState()
    val country by com.glasslauncher.tv.data.Vpn.country.collectAsState()
    val busy by com.glasslauncher.tv.data.Vpn.busy.collectAsState()
    val still = LocalWidgetHome.current
    LaunchedEffect(still) {
        while (true) { withContext(Dispatchers.IO) { com.glasslauncher.tv.data.Vpn.refresh(app, true) }; delay(if (still) 60_000 else 5_000) }
    }
    val appName = androidx.compose.runtime.remember { com.glasslauncher.tv.data.Vpn.appOf(app, app.settings)?.let { p -> com.glasslauncher.tv.data.Vpn.apps(app).firstOrNull { it.first == p }?.second } }
    val green = Color(0xFF34C759)
    NetCard(w, s, ink, soft, accent, "VPN", "vpn", if (on) green else ink, if (busy) "…" else I18n.tr(if (on) "On" else "Off"), if (on) green else ink,
        listOf(com.glasslauncher.tv.data.Vpn.countryName(country), appName ?: I18n.tr("No VPN app on this TV")))
}

@Composable
private fun CleanBody(app: GlassApp, w: Widget, s: Float, ink: Color, soft: Color, accent: Color) {
    val still = LocalWidgetHome.current
    val snap by produceState(com.glasslauncher.tv.data.SystemInfo.latest, still) {
        while (true) { value = withContext(Dispatchers.IO) { com.glasslauncher.tv.data.SystemInfo.read(app, false) }; delay(if (still) 60_000 else 10_000) }
    }
    val y = snap
    val gb = com.glasslauncher.tv.data.SystemInfo::gb
    val mem = if (y != null && y.ramTotal > 0) gb(y.ramTotal - y.ramUsed) else "—"
    // (Shorter in a Small card: "11.9 GB storage free" shrank there until it could hardly be read.)
    val store = if (y == null || y.storeTotal <= 0) "" else if (w.size == "m") gb(y.storeTotal - y.storeUsed) + " " + I18n.tr("storage free")
        else I18n.tr("Storage") + " " + gb(y.storeTotal - y.storeUsed)
    NetCard(w, s, ink, soft, accent, I18n.tr(if (w.size == "m") "Clean and speed up" else "Clean"), "clean", ink, mem, ink,
        listOf(I18n.tr("memory free"), store))
}

/** OK on one of these: the TV's Wi-Fi or Bluetooth page, the VPN switched, the clean run. True when it was one of them. */
internal fun netOk(app: GlassApp, w: Widget, onEdit: (DialogState) -> Unit, close: () -> Unit): Boolean = when (w.kind) {
    // (With the code for guests set up: the code large, for a phone across the room; the network page is in its options.)
    "wifi" -> { val code = guestCode(app, w, lastSsid)
        if (code != null) onEdit(WifiQrDialog(code.first, code.second)) else { close(); com.glasslauncher.tv.data.SystemSetup.openTvSettings(app, android.provider.Settings.ACTION_WIFI_SETTINGS) }
        true }
    // (Glassio's own Bluetooth page in the menu: the devices, connect and disconnect. Google TV has no Bluetooth page an
    // app may open: the TV refused it and the board had closed, back on the home screen, his report.)
    "bluetooth" -> { close(); MenuAsk.page.value = "bluetooth"; app.requestSettings.intValue = 100; app.requestSettingsRev.intValue++; true }
    "vpn" -> { com.glasslauncher.tv.data.Vpn.toggle(app, app.settings); true }
    "clean" -> { com.glasslauncher.tv.data.Cleaner.runAndSay(app); true }
    else -> false
}
