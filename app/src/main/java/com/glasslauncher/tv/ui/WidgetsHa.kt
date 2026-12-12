package com.glasslauncher.tv.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.glasslauncher.tv.GlassApp
import com.glasslauncher.tv.data.Bg
import com.glasslauncher.tv.data.I18n
import com.glasslauncher.tv.net.HaHome

/**
 * A Home Assistant device as a widget (a shortcut whose job is "ha:<entity id>"): its picture, name and what it is
 * doing now, kept live by Home Assistant's own news. OK does its main thing (on / off, run, open / close, play /
 * pause); where ▲ ▼ change something (a light's brightness, a thermostat's degrees, a blind's place, a player's
 * volume) OK selects the card for adjusting first, as the Hue rooms' cards do.
 */
internal object HaCard {
    /** The entity being adjusted with the arrows, or null. */
    val editing = mutableStateOf<String?>(null)

    fun idOf(act: String) = act.removePrefix("ha:")

    /** OK on the card (from the board, the row, the window over apps). */
    fun ok(app: GlassApp, id: String) {
        val e = HaHome.state(id).value
        if (HaHome.adjusts(e)) editing.value = if (editing.value == id) null else id
        else HaHome.primary(app, id)
    }

    /** The keys while an entity is being adjusted (the board hands them here first). */
    fun key(app: GlassApp, e: androidx.compose.ui.input.key.KeyEvent): Boolean {
        val id = editing.value ?: return false
        val down = e.type == KeyEventType.KeyDown
        when (e.key) {
            Key.DirectionUp -> if (down) HaHome.step(app, id, true)
            Key.DirectionDown -> if (down) HaHome.step(app, id, false)
            Key.DirectionCenter, Key.Enter, Key.NumPadEnter -> if (down && e.nativeKeyEvent.repeatCount == 0) HaHome.primary(app, id)
            Key.DirectionLeft, Key.DirectionRight, Key.Back -> { if (!down) editing.value = null; return e.key == Key.Back || !down }
            else -> return false
        }
        return true
    }
}

private val Warm = Color(0xFFFFD27A)
private val Cool = Color(0xFF7CC4FF)
private val Hot = Color(0xFFFF8A5B)
private val Green = Color(0xFF6EE7A0)

/** The colour a device shows while it is "on": warm for lights, by what it does for the rest. */
private fun litColor(e: HaHome.Ent?): Color = when (e?.domain) {
    "climate", "water_heater" -> when (e.attrs.optString("hvac_action").ifBlank { e.state }) { "cooling", "cool" -> Cool; "heating", "heat" -> Hot; else -> Green }
    "lock" -> Hot
    "cover", "valve", "fan", "media_player", "vacuum", "humidifier" -> Cool
    "binary_sensor", "alarm_control_panel", "siren" -> Hot
    "person", "device_tracker" -> Green
    else -> Warm
}

/** One picture per kind of device, drawn in lines like the menu's own; [k] 0 → 1 as it comes on. */
private fun DrawScope.haGlyph(domain: String, cls: String, ink: Color, lit: Color, k: Float) {
    val w = size.minDimension; val c = Offset(size.width / 2, size.height / 2)
    val col = androidx.compose.ui.graphics.lerp(ink.copy(alpha = 0.78f), lit, k)
    val st = Stroke(w * 0.07f, cap = StrokeCap.Round)
    if (k > 0.01f && domain != "sensor") drawCircle(Brush.radialGradient(listOf(lit.copy(alpha = 0.42f * k), Color.Transparent), c, w * 0.62f), w * 0.62f, c)
    when (domain) {
        "light" -> {
            val b = Offset(c.x, c.y - w * 0.08f); val r = w * 0.24f
            drawCircle(androidx.compose.ui.graphics.lerp(ink.copy(alpha = 0.16f), lit, k), r, b); drawCircle(col, r, b, style = st)
            for (i in 0 until 2) drawRoundRect(ink.copy(alpha = 0.75f), Offset(c.x - r * 0.5f + i * r * 0.06f, b.y + r * 1.05f + i * r * 0.32f), Size(r - i * r * 0.12f, r * 0.2f), CornerRadius(r * 0.1f))
        }
        "climate", "water_heater", "humidifier" -> {
            // A thermometer: its stem fills as it works.
            val x = c.x; val top = c.y - w * 0.3f; val bot = c.y + w * 0.14f
            drawLine(col, Offset(x, top), Offset(x, bot), w * 0.13f, StrokeCap.Round)
            drawLine(ink.copy(alpha = 0.25f), Offset(x, top), Offset(x, bot), w * 0.06f, StrokeCap.Round)
            drawCircle(col, w * 0.13f, Offset(x, bot + w * 0.1f))
            for (i in 0..2) drawLine(col, Offset(x + w * 0.14f, top + i * w * 0.12f), Offset(x + w * 0.22f, top + i * w * 0.12f), w * 0.04f, StrokeCap.Round)
        }
        "cover", "valve" -> {
            // A window with its blind: more slats the more it is closed.
            val l = c.x - w * 0.27f; val t = c.y - w * 0.28f; val s = w * 0.54f
            drawRoundRect(col, Offset(l, t), Size(s, s), CornerRadius(w * 0.05f), style = st)
            val slats = if (k > 0.5f) 1 else 4
            for (i in 1..slats) drawLine(col, Offset(l + w * 0.06f, t + i * s / 5f), Offset(l + s - w * 0.06f, t + i * s / 5f), w * 0.05f, StrokeCap.Round)
        }
        "lock" -> {
            val bw = w * 0.42f; val bh = w * 0.32f; val l = c.x - bw / 2; val t = c.y - w * 0.02f
            drawRoundRect(col, Offset(l, t), Size(bw, bh), CornerRadius(w * 0.06f), style = st)
            // (The shackle swings aside when it is unlocked.)
            val sx = if (k > 0.5f) w * 0.12f else 0f
            drawArc(col, 180f, 180f, false, Offset(c.x - w * 0.13f + sx, t - w * 0.24f), Size(w * 0.26f, w * 0.3f), style = st)
            if (k <= 0.5f) drawLine(col, Offset(c.x + w * 0.13f, t - w * 0.09f), Offset(c.x + w * 0.13f, t), w * 0.07f, StrokeCap.Round)
            drawLine(col, Offset(c.x - w * 0.13f + sx, t - w * 0.09f), Offset(c.x - w * 0.13f + sx, t), w * 0.07f, StrokeCap.Round)
            drawCircle(col, w * 0.035f, Offset(c.x, t + bh / 2))
        }
        "media_player" -> {
            drawCircle(col, w * 0.3f, c, style = st)
            val p = Path().apply { moveTo(c.x - w * 0.08f, c.y - w * 0.13f); lineTo(c.x + w * 0.15f, c.y); lineTo(c.x - w * 0.08f, c.y + w * 0.13f); close() }
            drawPath(p, col)
        }
        "fan" -> {
            drawCircle(col, w * 0.05f, c)
            for (i in 0 until 3) { val a = Math.toRadians(i * 120.0 - 90); val e = Offset(c.x + (w * 0.26f * Math.cos(a)).toFloat(), c.y + (w * 0.26f * Math.sin(a)).toFloat()); drawLine(col, c, e, w * 0.13f, StrokeCap.Round) }
        }
        "scene", "script", "automation", "button", "input_button" -> {
            // A spark: something that runs.
            val p = Path().apply {
                moveTo(c.x + w * 0.06f, c.y - w * 0.32f); lineTo(c.x - w * 0.16f, c.y + w * 0.04f); lineTo(c.x, c.y + w * 0.04f)
                lineTo(c.x - w * 0.06f, c.y + w * 0.32f); lineTo(c.x + w * 0.16f, c.y - w * 0.04f); lineTo(c.x, c.y - w * 0.04f); close()
            }
            drawPath(p, col)
        }
        "binary_sensor" -> if (cls == "door" || cls == "garage_door" || cls == "window" || cls == "opening") {
            val l = c.x - w * 0.2f; val t = c.y - w * 0.3f
            drawRoundRect(col, Offset(l, t), Size(w * 0.4f, w * 0.6f), CornerRadius(w * 0.03f), style = st)
            if (k > 0.5f) drawLine(col, Offset(l + w * 0.4f, t), Offset(l + w * 0.24f, t + w * 0.6f), w * 0.07f, StrokeCap.Round)
            else drawCircle(col, w * 0.035f, Offset(l + w * 0.3f, c.y))
        } else {
            drawCircle(col, w * 0.07f, c)
            for (i in 1..2) drawArc(col.copy(alpha = if (k > 0.5f) 1f else 0.45f), -50f, 100f, false, Offset(c.x - w * 0.14f * i, c.y - w * 0.14f * i), Size(w * 0.28f * i, w * 0.28f * i), style = st)
            for (i in 1..2) drawArc(col.copy(alpha = if (k > 0.5f) 1f else 0.45f), 130f, 100f, false, Offset(c.x - w * 0.14f * i, c.y - w * 0.14f * i), Size(w * 0.28f * i, w * 0.28f * i), style = st)
        }
        "person", "device_tracker" -> {
            drawCircle(col, w * 0.11f, Offset(c.x, c.y - w * 0.14f), style = st)
            drawArc(col, 180f, 180f, false, Offset(c.x - w * 0.22f, c.y + w * 0.04f), Size(w * 0.44f, w * 0.4f), style = st)
        }
        "vacuum", "lawn_mower" -> {
            drawCircle(col, w * 0.28f, c, style = st); drawCircle(col, w * 0.06f, Offset(c.x, c.y - w * 0.1f))
            drawArc(col, 20f, 140f, false, Offset(c.x - w * 0.16f, c.y - w * 0.16f), Size(w * 0.32f, w * 0.32f), style = st)
        }
        "sensor", "input_number", "number", "weather", "sun" -> {
            // A gauge.
            drawArc(col, 150f, 240f, false, Offset(c.x - w * 0.28f, c.y - w * 0.24f), Size(w * 0.56f, w * 0.56f), style = st)
            drawLine(col, Offset(c.x, c.y + w * 0.04f), Offset(c.x + w * 0.12f, c.y - w * 0.12f), w * 0.06f, StrokeCap.Round)
            drawCircle(col, w * 0.045f, Offset(c.x, c.y + w * 0.04f))
        }
        else -> {
            // A power sign: switches and anything else that is on or off.
            drawArc(col, -60f, 300f, false, Offset(c.x - w * 0.26f, c.y - w * 0.22f), Size(w * 0.52f, w * 0.52f), style = st)
            drawLine(col, Offset(c.x, c.y - w * 0.32f), Offset(c.x, c.y - w * 0.02f), w * 0.07f, StrokeCap.Round)
        }
    }
}

/** A Home Assistant device's card. */
@Composable
internal fun HaBody(app: GlassApp, w: Widget, s: Float, ink: Color, soft: Color) {
    val id = HaCard.idOf(w.o("act", ""))
    val e = HaHome.state(id).value
    val still = LocalWidgetHome.current
    // (Followed live while the card shows; read once at once, so it isn't empty until the first news.)
    DisposableEffect(id, still) { if (!still) HaHome.watch(app, id, true); onDispose { if (!still) HaHome.watch(app, id, false) } }
    LaunchedEffect(id) { HaHome.refresh(app, id) }
    // (A card that goes while it is being adjusted lets its keys go: the row and the window over apps too.)
    DisposableEffect(id) { onDispose { if (HaCard.editing.value == id) HaCard.editing.value = null } }
    val on = e?.on == true && e.gone.not()
    val adjusting = HaCard.editing.value == id
    val focusedHere = LocalWidgetFocused.current
    LaunchedEffect(focusedHere) { if (!focusedHere && HaCard.editing.value == id) HaCard.editing.value = null }
    val glow by androidx.compose.animation.core.animateFloatAsState(if (on) 1f else 0f, androidx.compose.animation.core.tween(400), label = "haGlow")
    val lit = litColor(e)
    val domain = id.substringBefore('.')
    // A plain sensor is its number, large: nothing to light up.
    val number = (domain == "sensor" || domain == "input_number" || domain == "number") && e != null && !e.gone
    val level = when (e?.domain) {
        "climate", "water_heater" -> { val a = e.attrs; val lo = a.optDouble("min_temp", 7.0); val hi = a.optDouble("max_temp", 35.0)
            val t = a.optDouble("temperature", Double.NaN); if (t.isNaN() || hi <= lo) -1f else ((t - lo) / (hi - lo)).toFloat().coerceIn(0f, 1f) }
        "input_number", "number" -> { val a = e.attrs; val lo = a.optDouble("min", 0.0); val hi = a.optDouble("max", 100.0)
            val v = e.state.toDoubleOrNull(); if (v == null || hi <= lo) -1f else ((v - lo) / (hi - lo)).toFloat().coerceIn(0f, 1f) }
        else -> (e?.level ?: -1).let { if (it < 0) (if (on) 1f else 0f) else it / 100f }
    }
    val shownLevel by androidx.compose.animation.core.animateFloatAsState(level.coerceAtLeast(0f), androidx.compose.animation.core.tween(200), label = "haLevel")
    Box(Modifier.fillMaxSize()) {
        Fit(max = 1.6f) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                if (number) {
                    Plain(e!!.state.let { v -> v.toDoubleOrNull()?.let { d -> if (d == d.toLong().toDouble()) d.toLong().toString() else ((d * 10).toLong() / 10.0).toString() } ?: v },
                        color = ink, fontSize = (22 * s).sp, fontWeight = FontWeight.Light, maxLines = 1)
                    if (w.size != "t") Plain(e.attrs.optString("unit_of_measurement"), color = soft, fontSize = (9 * s).sp, maxLines = 1)
                } else Canvas(Modifier.size((40 * s).dp)) { haGlyph(domain, e?.attrs?.optString("device_class").orEmpty(), ink, lit, glow) }
                if (w.size != "t") {
                    Spacer(Modifier.height((4 * s).dp))
                    Plain(w.o("label", "").ifBlank { e?.name ?: "—" }, color = ink, fontSize = (11 * s).sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    if (!number) Plain((if (adjusting) "▲ ▼  " else "") + HaHome.words(e), color = if (adjusting) ink else soft, fontSize = (9 * s).sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    else if (adjusting) Plain("▲ ▼", color = ink, fontSize = (9 * s).sp, maxLines = 1)
                }
            }
        }
        // While adjusting: the level as a bar along the card's right side.
        if (adjusting && level >= 0f) Box(Modifier.align(Alignment.CenterEnd).padding(end = (2 * s).dp).width((5 * s).dp).fillMaxHeight(0.8f).clip(RoundedCornerShape(50)).background(ink.copy(alpha = 0.2f))) {
            Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().fillMaxHeight(shownLevel).clip(RoundedCornerShape(50)).background(lit))
        }
    }
}

/**
 * Home Assistant's devices to choose from: first by kind (Lights, Switches, Climate…), then the devices of that kind
 * with their room and what they do now. Read from Home Assistant when it opens. [only]: just the kinds OK does
 * something for (a remote button's job). [picked] gets the entity; [ticked] marks ones already chosen (the list then
 * stays open, for ticking several).
 */
internal fun haPicker(app: GlassApp, title: String, show: (DialogState?) -> Unit, only: Boolean = false,
                      ticked: (() -> Set<String>)? = null, picked: (HaHome.Ent) -> Unit) {
    val st = app.settings
    val main = android.os.Handler(android.os.Looper.getMainLooper())
    if (!HaHome.ready(app)) { toast(app, HaHome.NOT_SET); return }
    toast(app, "Asking Home Assistant…")
    Bg.io("glass-ha-list") {
        val res = runCatching { HaHome.all(app, fresh = true) }
        main.post {
            val all = res.getOrElse { toast(app, it.message ?: "Can't reach Home Assistant"); return@post }.filter { !only || HaHome.acts(it.id) }
            if (all.isEmpty()) { toast(app, "Home Assistant has no devices to show"); return@post }
            val byKind = all.groupBy { HaHome.DOMAINS[it.domain] ?: "Other" }
            val order = HaHome.DOMAINS.values.distinct().filter { it in byKind }
            lateinit var kinds: PickDialog
            fun open(kind: String) {
                val rows = byKind.getValue(kind).map { e ->
                    PickRow(HaHome.raw(e.name), listOf(HaHome.area(e.id), HaHome.words(e)).filter { it.isNotBlank() }.joinToString(" · "),
                        { if (ticked != null) (if (e.id in ticked()) "✓" else "") else "＋" }) { picked(e) }
                }
                show(PickDialog(I18n.tr(kind), "${rows.size}", listOf(PickRow("‹ " + I18n.tr("Back"), "", { "" }) { show(kinds) }) + rows, st.menuStyle))
            }
            kinds = PickDialog(title, "Home Assistant", order.map { k -> PickRow(k, "", { "${byKind.getValue(k).size}  ›" }) { open(k) } }, st.menuStyle)
            show(kinds)
        }
    }
}

/**
 * What can be done with a device, as a list that stays open (a widget's options, the menu's Home page): on / off,
 * brighter and dimmer, warmer and cooler, a thermostat's modes, open / stop / close, a player's keys, unlock.
 */
internal fun haActions(app: GlassApp, id: String, show: (DialogState?) -> Unit): PickDialog {
    val st = app.settings
    fun e() = HaHome.state(id).value
    val dom = id.substringBefore('.')
    val rows = ArrayList<PickRow>()
    fun act(label: String, sub: String = "", value: () -> String = { "" }, run: () -> Unit) { rows += PickRow(label, sub, value, onClick = run) }
    val first = e()
    when (dom) {
        "lock" -> {
            act("Lock", "", { HaHome.words(e()) }) { if (e()?.on == true) HaHome.primary(app, id) }
            act("Unlock", "Opens the lock now") { if (e()?.on != true) HaHome.primary(app, id, unlock = true) }
        }
        "cover" -> {
            act("Open", "", { HaHome.words(e()) }) { HaHome.send(app, id, "open_cover") }
            act("Stop") { HaHome.send(app, id, "stop_cover") }
            act("Close") { HaHome.send(app, id, "close_cover") }
        }
        "media_player" -> {
            act("Play / pause", "", { HaHome.words(e()) }) { HaHome.primary(app, id) }
            act("Next") { HaHome.send(app, id, "media_next_track") }
            act("Previous") { HaHome.send(app, id, "media_previous_track") }
            act("Louder", "", { e()?.level?.takeIf { it >= 0 }?.let { "$it%" }.orEmpty() }) { HaHome.step(app, id, true) }
            act("Quieter") { HaHome.step(app, id, false) }
            act("Turn off") { HaHome.send(app, id, "turn_off") }
        }
        else -> {
            if (HaHome.acts(id)) act(if (dom == "scene" || dom == "script" || dom.endsWith("button")) "Run it" else "On / off", "", { HaHome.words(e()) }) { HaHome.primary(app, id) }
        }
    }
    if (dom != "cover" && dom != "media_player" && HaHome.adjusts(first)) {
        val (up, down) = when (dom) { "light" -> "Brighter" to "Dimmer"; "climate", "water_heater" -> "Warmer" to "Cooler"; "fan" -> "Faster" to "Slower"; else -> "More" to "Less" }
        act(up, "", { HaHome.words(e()) }) { HaHome.step(app, id, true) }
        act(down) { HaHome.step(app, id, false) }
    }
    if (dom == "climate") {
        val modes = first?.attrs?.optJSONArray("hvac_modes")
        if (modes != null && modes.length() > 1) act("Mode", "", { I18n.tr((e()?.state ?: "").replace('_', ' ').replaceFirstChar { it.uppercase() }) }) {
            val l = (0 until modes.length()).map { modes.optString(it) }
            val next = l[(l.indexOf(e()?.state).coerceAtLeast(0) + 1).mod(l.size)]
            HaHome.send(app, id, "set_hvac_mode", org.json.JSONObject().put("hvac_mode", next), e()?.let { HaHome.Ent(id, next, it.attrs) })
        }
    }
    if (dom == "light") {
        // A light's own colours, the simple ones: warm to cool white where it has them.
        val kMin = first?.attrs?.optInt("min_color_temp_kelvin", 0) ?: 0; val kMax = first?.attrs?.optInt("max_color_temp_kelvin", 0) ?: 0
        if (kMin in 1 until kMax) act("White", "From warm to cool", { e()?.attrs?.optInt("color_temp_kelvin", 0)?.takeIf { it > 0 }?.let { "$it K" }.orEmpty() }) {
            val steps = listOf(kMin, (kMin * 2 + kMax) / 3, (kMin + kMax * 2) / 3, kMax)
            val now = e()?.attrs?.optInt("color_temp_kelvin", 0) ?: 0
            HaHome.send(app, id, "turn_on", org.json.JSONObject().put("color_temp_kelvin", steps.firstOrNull { it > now + 50 } ?: steps.first()))
        }
    }
    if (rows.isEmpty()) act(HaHome.words(first), "This one only shows something") { }
    return PickDialog(HaHome.raw(first?.name ?: HaHome.nameOf(id)), "Home Assistant", rows, st.menuStyle)
}

/** [haActions] once the device was read now: opened on a state not read yet, the list missed its levels and modes for good. */
internal fun haControls(app: GlassApp, id: String, show: (DialogState?) -> Unit) {
    if (!HaHome.ready(app)) { toast(app, HaHome.NOT_SET); return }
    Bg.io("glass-ha-controls") {
        val e = HaHome.readNow(app, id)
        android.os.Handler(android.os.Looper.getMainLooper()).post { if (e == null) toast(app, "Home Assistant didn't answer") else show(haActions(app, id, show)) }
    }
}
