package com.glasslauncher.tv.ui

import com.glasslauncher.tv.data.why
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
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
import kotlinx.coroutines.delay
import kotlin.math.roundToLong

/**
 * A Home Assistant device as a widget (a shortcut whose job is "ha:<entity id>"): its picture, name and what it is
 * doing now, kept live by Home Assistant's own news. OK does its main thing (on / off, run, open / close, play /
 * pause); where ▲ ▼ change something (a light's brightness, a thermostat's degrees, a blind's place, a player's
 * volume) OK selects the card for adjusting first, as the Hue rooms' cards do.
 */
internal object HaCard {
    /** The entity being adjusted with the arrows, or null; a scenes card's own act ("hascenes:…") while one is picked. */
    val editing = mutableStateOf<String?>(null)
    /** The scene picked on a scenes card while it is being used (◀ ▶). */
    val pick = androidx.compose.runtime.mutableIntStateOf(0)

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
        val ok = e.key == Key.DirectionCenter || e.key == Key.Enter || e.key == Key.NumPadEnter
        // A scenes card: ◀ ▶ along its scenes, OK runs the one picked, ▲ ▼ or Back leave.
        if (id.startsWith("hascenes:")) {
            val ids = id.removePrefix("hascenes:").split(',').filter { it.isNotBlank() }
            when {
                e.key == Key.DirectionLeft -> if (down) pick.intValue = (pick.intValue - 1).coerceAtLeast(0)
                e.key == Key.DirectionRight -> if (down) pick.intValue = (pick.intValue + 1).coerceAtMost((ids.size - 1).coerceAtLeast(0))
                ok -> if (down && e.nativeKeyEvent.repeatCount == 0) ids.getOrNull(pick.intValue)?.let { HaHome.primary(app, it) }
                e.key == Key.DirectionUp || e.key == Key.DirectionDown || e.key == Key.Back -> { if (!down) editing.value = null; return e.key == Key.Back || !down }
                else -> return false
            }
            return true
        }
        // A player: ◀ ▶ the tracks (it stays selected; Back leaves).
        if (id.substringBefore('.') == "media_player" && (e.key == Key.DirectionLeft || e.key == Key.DirectionRight)) {
            if (down && e.nativeKeyEvent.repeatCount == 0) HaHome.send(app, id, if (e.key == Key.DirectionRight) "media_next_track" else "media_previous_track")
            return true
        }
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

/** Things that only run and have no state of their own. */
internal fun haOneShot(id: String) = id.substringBefore('.') in setOf("scene", "script", "button", "input_button")

/** A door, a window, a garage door: open for long, its card turns red. */
private val OPENINGS = setOf("door", "garage_door", "window", "opening")
private val Warn = Color(0xFFFF5A5A)

/** How long ago [t] was, short: "Just now", "5 min", "2 h", "3 d"; "" unknown. */
internal fun since(t: Long, now: Long): String {
    if (t <= 0L) return ""
    val m = ((now - t) / 60_000L).coerceAtLeast(0L)
    return when { m < 1 -> I18n.tr("Just now"); m < 60 -> I18n.tr("$m min"); m < 1440 -> I18n.tr("${m / 60} h"); else -> I18n.tr("${m / 1440} d") }
}

/** A number as a card shows it: whole, or with one decimal. */
private fun shown(v: String): String = v.toDoubleOrNull()?.let { d -> if (d == d.toLong().toDouble()) d.toLong().toString() else ((d * 10).roundToLong() / 10.0).toString() } ?: v

/** A Home Assistant device's card: laid out by its size, so a long name is cut with "…" and the card never shrinks for it. */
@Composable
internal fun HaBody(app: GlassApp, w: Widget, s: Float, ink: Color, soft: Color) {
    val id = HaCard.idOf(w.o("act", ""))
    val e = HaHome.state(id).value
    val still = LocalWidgetHome.current
    // (Followed live while the card shows; read once at once, so it isn't empty until the first news.)
    DisposableEffect(id, still) { if (!still) HaHome.watch(app, id, true); onDispose { if (!still) HaHome.watch(app, id, false) } }
    LaunchedEffect(id) { HaHome.refresh(app, id); HaHome.roomsSoon(app) }
    // (A card that goes while it is being adjusted lets its keys go: the row and the window over apps too.)
    DisposableEffect(id) { onDispose { if (HaCard.editing.value == id) HaCard.editing.value = null } }
    // (The "5 min" and the history move on with the clock.)
    val now by androidx.compose.runtime.produceState(System.currentTimeMillis(), still) { while (!still) { delay(30_000); value = System.currentTimeMillis() } }
    val on = e?.on == true && e.gone.not()
    val adjusting = HaCard.editing.value == id
    val focusedHere = LocalWidgetFocused.current
    LaunchedEffect(focusedHere) { if (!focusedHere && HaCard.editing.value == id) HaCard.editing.value = null }
    val glow by androidx.compose.animation.core.animateFloatAsState(if (on) 1f else 0f, androidx.compose.animation.core.tween(400), label = "haGlow")
    val domain = id.substringBefore('.')
    val cls = e?.attrs?.optString("device_class").orEmpty()
    val warn = domain == "binary_sensor" && cls in OPENINGS && on && e!!.changed > 0 && now - e.changed > 10 * 60_000L
    val lit = if (warn) Warn else litColor(e)
    // A plain sensor is its number, large: nothing to light up.
    val number = (domain == "sensor" || domain == "input_number" || domain == "number") && e != null && !e.gone && e.state.toDoubleOrNull() != null
    // Its last day as a line (numbers only, from Small up).
    var histRev by androidx.compose.runtime.remember { androidx.compose.runtime.mutableIntStateOf(0) }
    if (number && w.size != "t" && !still) LaunchedEffect(id, now / 600_000L) { HaHome.historySoon(app, id) { histRev++ } }
    val hist = if (number) { histRev; HaHome.history[id]?.takeIf { it.values.size > 1 } } else null
    val level = when (e?.domain) {
        "climate", "water_heater" -> { val a = e.attrs; val lo = a.optDouble("min_temp", 7.0); val hi = a.optDouble("max_temp", 35.0)
            val t = a.optDouble("temperature", Double.NaN); if (t.isNaN() || hi <= lo) -1f else ((t - lo) / (hi - lo)).toFloat().coerceIn(0f, 1f) }
        "input_number", "number" -> { val a = e.attrs; val lo = a.optDouble("min", 0.0); val hi = a.optDouble("max", 100.0)
            val v = e.state.toDoubleOrNull(); if (v == null || hi <= lo) -1f else ((v - lo) / (hi - lo)).toFloat().coerceIn(0f, 1f) }
        else -> (e?.level ?: -1).let { if (it < 0) (if (on) 1f else 0f) else it / 100f }
    }
    val shownLevel by androidx.compose.animation.core.animateFloatAsState(level.coerceAtLeast(0f), androidx.compose.animation.core.tween(200), label = "haLevel")
    val name = w.o("label", "").ifBlank { e?.name ?: "—" }
    val unit = e?.attrs?.optString("unit_of_measurement").orEmpty()
    // What it does now, and since when ("Open · 12 min"); a number's trend over the last hour instead.
    val words = if (adjusting) "▲ ▼  " + HaHome.words(e)
        else if (haOneShot(id) && w.o("line", "1") == "0" && e?.gone != true) ""
        else if (number) hist?.let { h -> trend(h, e!!.state.toFloat(), now) }.orEmpty()
        else listOf(HaHome.words(e), since(e?.changed ?: 0L, now).takeIf { e?.gone == false }.orEmpty()).filter { it.isNotBlank() }.joinToString(" · ")
    @Composable fun Picture() {
        if (number) Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Plain(shown(e!!.state), color = ink, fontSize = (22 * s).sp, fontWeight = FontWeight.Light, maxLines = 1)
            if (unit.isNotBlank()) Plain(unit, color = soft, fontSize = (9 * s).sp, maxLines = 1)
        } else Canvas(Modifier.size((40 * s).dp)) { haGlyph(domain, cls, ink, lit, glow) }
    }
    Box(Modifier.fillMaxSize().drawBehind {
        // (Open for long: a soft red light across the card.)
        if (warn) drawRect(Brush.radialGradient(listOf(Warn.copy(alpha = 0.3f), Color.Transparent), Offset(size.width / 2, size.height * 0.4f), size.maxDimension * 0.75f))
    }) {
        androidx.compose.foundation.layout.BoxWithConstraints(Modifier.fillMaxSize().alpha(if (e?.gone == true) 0.45f else 1f)) {
            // (One scale from the card's height, as a short name gets it: the words at a steady size whatever their length.)
            val boxH = maxHeight
            val k = (boxH.value / (69f * s)).coerceIn(0.75f, 1.6f)
            // (A long name takes two lines a little smaller, as Apple's Home tiles have it, the picture giving way.)
            val nameSize = (10 * s * k).sp; val wordSize = (8.5f * s * k).sp
            if (domain == "media_player" && w.size != "t") HaMedia(app, w, s, ink, soft, e, adjusting, boxH, k)
            else when (w.size) {
                "t" -> Fit(max = 1.6f) { Picture() }
                "m" -> Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.fillMaxHeight().width(boxH)) { Fit(max = 1.6f) { Picture() } }
                    Spacer(Modifier.width((10 * s).dp))
                    Column(Modifier.weight(1f).fillMaxHeight(), verticalArrangement = androidx.compose.foundation.layout.Arrangement.Center) {
                        WidgetName(name, ink, nameSize, lines = if (hist != null) 1 else 2)
                        if (words.isNotBlank()) WidgetName(words, if (adjusting) ink else soft, wordSize, weight = FontWeight.Medium, own = true)
                        if (hist != null) {
                            // (The day's line takes the room left, its lowest and highest under it.)
                            Spark(hist, e!!.state.toFloat(), lit, ink, Modifier.fillMaxWidth().weight(1f, fill = false).height(boxH * 0.3f).padding(vertical = (3 * s).dp))
                            Plain("↓ ${shown(hist.values.min().toString())}   ↑ ${shown(hist.values.max().toString())}" + unit.takeIf { it.isNotBlank() }?.let { " $it" }.orEmpty(),
                                color = soft, fontSize = wordSize * 0.9f, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        } else HaHome.area(id).takeIf { it.isNotBlank() }?.let { Plain(it, color = soft.copy(alpha = soft.alpha * 0.8f), fontSize = wordSize, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                    }
                }
                else -> Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
                    Box(Modifier.weight(1f).fillMaxWidth()) { Fit(max = 1.6f) { Picture() } }
                    WidgetName(name, ink, nameSize, lines = 2, align = androidx.compose.ui.text.style.TextAlign.Center, lineHeight = nameSize * 1.1f)
                    if (hist != null && !adjusting) Spark(hist, e!!.state.toFloat(), lit, ink, Modifier.fillMaxWidth(0.8f).height((10 * s * k).dp))
                    else if (words.isNotBlank()) WidgetName(words, if (adjusting) ink else soft, wordSize, weight = FontWeight.Medium, own = true)
                }
            }
        }
        // While adjusting: the level as a bar along the card's right side.
        if (adjusting && level >= 0f) Box(Modifier.align(Alignment.CenterEnd).padding(end = (2 * s).dp).width((5 * s).dp).fillMaxHeight(0.8f).clip(RoundedCornerShape(50)).background(ink.copy(alpha = 0.2f))) {
            Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().fillMaxHeight(shownLevel).clip(RoundedCornerShape(50)).background(lit))
        }
    }
}

/** The number now against an hour ago (an arrow and how much); empty when the day holds nothing that old. */
private fun trend(h: HaHome.Hist, v: Float, now: Long): String {
    val i = h.times.indexOfLast { it <= now - 3_600_000L }.takeIf { it >= 0 } ?: return ""
    val d = v - h.values[i]
    val arrow = when { d > 0.05f -> "↑"; d < -0.05f -> "↓"; else -> "→" }
    return if (arrow == "→") arrow else arrow + " " + shown(kotlin.math.abs(d).toString())
}

/** A number's last day as a line, oldest at the left, ending on the number now (a dot). */
@Composable
private fun Spark(h: HaHome.Hist, v: Float, lit: Color, ink: Color, modifier: Modifier) {
    Canvas(modifier) {
        val t0 = h.times.first().toFloat(); val t1 = maxOf(System.currentTimeMillis().toFloat(), t0 + 1f)
        val lo = minOf(h.values.min(), v); val hi = maxOf(h.values.max(), v)
        val span = (hi - lo).takeIf { it > 1e-6f } ?: 1f
        fun at(t: Float, y: Float) = Offset((t - t0) / (t1 - t0) * size.width, size.height - (y - lo) / span * size.height)
        val p = Path().apply {
            moveTo(at(t0, h.values.first()).x, at(t0, h.values.first()).y)
            // (Steps: a sensor's value holds until it changes.)
            for (k in 1 until h.values.size) { val x = at(h.times[k].toFloat(), 0f).x; lineTo(x, at(0f, h.values[k - 1]).y); lineTo(x, at(0f, h.values[k]).y) }
            lineTo(size.width, at(0f, v).y)
        }
        drawPath(p, ink.copy(alpha = 0.55f), style = Stroke(size.height * 0.08f + 1f, cap = StrokeCap.Round, join = androidx.compose.ui.graphics.StrokeJoin.Round))
        drawCircle(lit, size.height * 0.12f + 1.5f, Offset(size.width, at(0f, v).y))
    }
}

/** The stores' own Home Assistant row (his ask: not inside Shortcut): a device, then its card. Null without Home Assistant. */
internal fun haStoreRow(app: GlassApp, show: (DialogState?) -> Unit, add: (String, String) -> Unit): PickRow? =
    if (!HaHome.ready(app)) null else PickRow("Home Assistant", "A device, a room, a player, the batteries, your scenes… live on their cards", { "›" }) { haCards(app, show, add = add) }

/** The Home Assistant cards to add: one device, a room, a player with its artwork, the low batteries, a row of scenes. */
internal fun haCards(app: GlassApp, show: (DialogState?) -> Unit, only: String? = null, add: (String, String) -> Unit) {
    val st = app.settings
    val main = android.os.Handler(android.os.Looper.getMainLooper())
    lateinit var top: PickDialog
    fun back() = PickRow("‹ " + I18n.tr("Back"), "", { "" }) { show(top) }
    fun listed(name: String, read: (List<HaHome.Ent>) -> Unit) {
        toast(app, "Asking Home Assistant…")
        Bg.io(name) { val r = runCatching { HaHome.all(app, fresh = true) }; main.post { r.onSuccess(read).onFailure { toast(app, it.why ?: "Can't reach Home Assistant") } } }
    }
    fun roomsList() {
            toast(app, "Asking Home Assistant…")
            Bg.io("glass-ha-rooms-list") {
                val r = runCatching { HaHome.roomNames(app) }
                main.post {
                    val l = r.getOrElse { toast(app, it.why ?: "Can't reach Home Assistant"); return@post }
                    if (l.isEmpty()) toast(app, "Home Assistant has no rooms: give your devices an area there")
                    else show(PickDialog("A room", "${l.size}", (if (only == null) listOf(back()) else emptyList()) + l.map { n -> PickRow(HaHome.raw(n), "", { "＋" }) { show(null); add("haroom:$n", n) } }, st.menuStyle))
                }
            }
    }
    fun scenesList() = listed("glass-ha-scenes") { all ->
                val l = all.filter { it.domain == "scene" || it.domain == "script" }
                if (l.isEmpty()) { toast(app, "Home Assistant has no scenes"); return@listed }
                val chosen = ArrayList<String>()
                show(PickDialog("Scenes", "Tick them, then add the card", (if (only == null) listOf(back()) else emptyList()) + listOf(
                    PickRow(if (only == null) "Add the card" else "Use them", "", { if (chosen.isEmpty()) "" else "${chosen.size}  ＋" }) {
                        if (chosen.isEmpty()) toast(app, "Tick a scene first") else { show(null); add("hascenes:" + chosen.joinToString(","), I18n.tr("Scenes")) } }) +
                    l.map { e -> PickRow(HaHome.raw(e.name), HaHome.DOMAINS[e.domain].orEmpty(), { if (e.id in chosen) "✓" else "" }) { if (!chosen.remove(e.id)) chosen += e.id } }, st.menuStyle))
    }
    if (only == "room") { roomsList(); return }
    if (only == "scenes") { scenesList(); return }
    top = PickDialog("Home Assistant", "Cards", listOf(
        PickRow("A device", "A light, a switch, the thermostat, a sensor…", { "›" }) { haPicker(app, "Home Assistant", show) { e -> show(null); add("ha:" + e.id, e.name) } },
        PickRow("A room", "How many lights are on, the warmth and humidity, a door left open; OK turns its lights off or on", { "›" }) { roomsList() },
        PickRow("A player", "What plays, with its picture; OK plays or pauses, then ◀ ▶ the tracks and ▲ ▼ the volume", { "›" }) {
            listed("glass-ha-players") { all ->
                val l = all.filter { it.domain == "media_player" }
                if (l.isEmpty()) toast(app, "Home Assistant has no media players")
                else show(PickDialog("A player", "${l.size}", listOf(back()) + l.map { e -> PickRow(HaHome.raw(e.name), HaHome.words(e), { "＋" }) { show(null); add("ha:" + e.id, e.name) } }, st.menuStyle))
            }
        },
        PickRow("Low batteries", "The devices whose battery is low, the lowest first", { "＋" }) { show(null); add("habatt:", I18n.tr("Batteries")) },
        PickRow("Scenes", "Your scenes as a row of buttons on one card: OK, then ◀ ▶ to one and OK", { "›" }) { scenesList() },
    ), st.menuStyle)
    show(top)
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
            val all = res.getOrElse { toast(app, it.why ?: "Can't reach Home Assistant"); return@post }.filter { !only || HaHome.acts(it.id) }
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
        if (modes != null && modes.length() > 1) act("Mode", "", { deviceWord(e()?.state.orEmpty()) }) {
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

/** A writing scale from the card's height, as a device's card has it (words at a steady size whatever their length). */
private fun haScale(h: androidx.compose.ui.unit.Dp, s: Float) = (h.value / (69f * s)).coerceIn(0.75f, 1.6f)

/**
 * A room (a shortcut "haroom:<area>"): how many of its lights are on, its warmth and humidity, a door or window
 * left open (red after 10 minutes, as a door's own card). OK turns its lights off when any is on, else all on.
 */
@Composable
internal fun HaRoomBody(app: GlassApp, w: Widget, s: Float, ink: Color, soft: Color) {
    val room = w.o("act", "").removePrefix("haroom:")
    val still = LocalWidgetHome.current
    // (Its parts read now and again every 10 minutes; their states live while it shows.)
    val parts by androidx.compose.runtime.produceState(HaHome.roomKept(room), room) {
        while (true) {
            value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { runCatching { HaHome.room(app, room) }.getOrNull() } ?: value
            delay(600_000)
        }
    }
    val p = parts
    DisposableEffect(p, still) {
        val ids = p?.all.orEmpty(); if (!still) ids.forEach { HaHome.watch(app, it, true) }
        onDispose { if (!still) ids.forEach { HaHome.watch(app, it, false) } }
    }
    LaunchedEffect(p) { p?.all?.forEach { if (HaHome.state(it).value == null) HaHome.refresh(app, it) } }
    val now by androidx.compose.runtime.produceState(System.currentTimeMillis(), still) { while (!still) { delay(30_000); value = System.currentTimeMillis() } }
    val lights = p?.lights.orEmpty().map { HaHome.state(it).value }
    val on = lights.count { it?.on == true }
    val temp = p?.temp?.let { HaHome.state(it).value }?.takeIf { !it.gone && it.state.toDoubleOrNull() != null }
    val humid = p?.humid?.let { HaHome.state(it).value }?.takeIf { !it.gone && it.state.toDoubleOrNull() != null }
    val open = p?.openings.orEmpty().mapNotNull { HaHome.state(it).value }.filter { it.on && !it.gone }
    val warn = open.any { it.changed > 0 && now - it.changed > 10 * 60_000L }
    val glow by androidx.compose.animation.core.animateFloatAsState(if (on > 0) 1f else 0f, androidx.compose.animation.core.tween(400), label = "roomGlow")
    val name = w.o("label", "").ifBlank { room }
    val climate = listOfNotNull(temp?.let { shown(it.state) + "°" }, humid?.let { shown(it.state) + "%" }).joinToString("   ")
    val opened = if (open.isEmpty()) "" else if (open.size == 1) HaHome.raw(open[0].name) + " · " + HaHome.words(open[0]) else I18n.tr("${open.size} are open")
    Box(Modifier.fillMaxSize().drawBehind {
        if (warn) drawRect(Brush.radialGradient(listOf(Warn.copy(alpha = 0.3f), Color.Transparent), Offset(size.width / 2, size.height * 0.4f), size.maxDimension * 0.75f))
    }) {
        androidx.compose.foundation.layout.BoxWithConstraints(Modifier.fillMaxSize()) {
            val boxH = maxHeight; val k = haScale(boxH, s)
            @Composable fun Bulb(m: Modifier) = Canvas(m) { haGlyph("light", "", ink, Warm, glow) }
            val count = if (p == null) "…" else if (p.lights.isEmpty()) "" else "$on/${p.lights.size}"
            when (w.size) {
                "t" -> Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = androidx.compose.foundation.layout.Arrangement.Center) {
                    Bulb(Modifier.size((30 * s).dp)); Plain(count, color = ink, fontSize = (11 * s).sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                }
                "m" -> Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.fillMaxHeight().width(boxH), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = androidx.compose.foundation.layout.Arrangement.Center) {
                        Bulb(Modifier.size((40 * s * k).dp))
                        Plain(count, color = ink, fontSize = (13 * s * k).sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                    }
                    Spacer(Modifier.width((10 * s).dp))
                    Column(Modifier.weight(1f).fillMaxHeight(), verticalArrangement = androidx.compose.foundation.layout.Arrangement.Center) {
                        WidgetName(HaHome.raw(name), ink, (10 * s * k).sp)
                        if (climate.isNotBlank()) Plain(climate, color = ink, fontSize = (13 * s * k).sp, fontWeight = FontWeight.Light, maxLines = 1)
                        Plain(if (opened.isNotBlank()) opened else if (p?.lights?.isNotEmpty() == true) (if (on > 0) I18n.tr("OK: lights off") else I18n.tr("OK: lights on")) else "",
                            color = if (opened.isNotBlank()) Warn else soft, fontSize = (8.5f * s * k).sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
                else -> Column(Modifier.fillMaxSize()) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Bulb(Modifier.size((30 * s * k).dp)); Spacer(Modifier.width((6 * s).dp))
                        Plain(count, color = ink, fontSize = (14 * s * k).sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                    }
                    Spacer(Modifier.weight(1f))
                    WidgetName(HaHome.raw(name), ink, (10 * s * k).sp)
                    if (climate.isNotBlank()) Plain(climate, color = soft, fontSize = (8.5f * s * k).sp, maxLines = 1)
                    if (opened.isNotBlank()) Plain(opened, color = Warn, fontSize = (8.5f * s * k).sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}

/** Low batteries (a shortcut "habatt:"): how many are under the card's limit (20 % unless set), the lowest by name. */
@Composable
internal fun HaBattBody(app: GlassApp, w: Widget, s: Float, ink: Color, soft: Color) {
    val still = LocalWidgetHome.current
    val limit = w.o("under", "20").toIntOrNull() ?: 20
    val list by androidx.compose.runtime.produceState(HaHome.battKept, still) {
        while (true) {
            value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { runCatching { HaHome.batteries(app) }.getOrNull() } ?: value
            delay(if (still) 1_800_000 else 600_000)
        }
    }
    val low = list.orEmpty().filter { it.level < limit }
    androidx.compose.foundation.layout.BoxWithConstraints(Modifier.fillMaxSize()) {
        val k = haScale(maxHeight, s)
        val big = if (list == null) "…" else if (low.isEmpty()) "✓" else "${low.size}"
        val col = if (list != null && low.isEmpty()) Green else if (low.isNotEmpty()) Warn else ink
        @Composable fun Lines(n: Int) = low.take(n).forEach { b ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Plain(HaHome.raw(b.name), color = ink, fontSize = (8.5f * s * k).sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                Plain(if (b.level < 0) I18n.tr("Low") else "${b.level}%", color = Warn, fontSize = (8.5f * s * k).sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
            }
        }
        FitDown { Column(Modifier.fillMaxSize()) {
            Plain(I18n.tr("Batteries").uppercase(), color = soft, fontSize = (7.5f * s * k).sp, fontWeight = FontWeight.Bold, maxLines = 1)
            Row(verticalAlignment = Alignment.Bottom) {
                Plain(big, color = col, fontSize = (24 * s * k).sp, fontWeight = FontWeight.Light, maxLines = 1)
                Spacer(Modifier.width((5 * s).dp))
                Plain(if (list != null && low.isEmpty()) I18n.tr("All above $limit%") else if (low.isNotEmpty()) I18n.tr("under $limit%") else "",
                    color = soft, fontSize = (8.5f * s * k).sp, maxLines = 1, modifier = Modifier.padding(bottom = (4 * s).dp))
            }
            Spacer(Modifier.height((2 * s).dp))
            if (w.size != "t") Lines(if (w.size == "m") 3 else 2)
        } }
    }
}

/** OK on the batteries' card: every battery, the lowest first. */
internal fun haBattDialog(app: GlassApp, w: Widget): DialogState {
    val limit = w.o("under", "20").toIntOrNull() ?: 20
    val l = HaHome.battKept.orEmpty()
    return PickDialog("Batteries", if (l.isEmpty()) "Home Assistant has no batteries to show" else "${l.count { it.level < limit }} under $limit%",
        l.map { b -> PickRow(HaHome.raw(b.name), "", { if (b.level < 0) I18n.tr("Low") else "${b.level}%" }) { } }, app.settings.menuStyle)
}

/** Scenes (a shortcut "hascenes:<ids>"): a row of buttons; OK on the card, then ◀ ▶ to one and OK runs it. */
@Composable
internal fun HaScenesBody(app: GlassApp, w: Widget, s: Float, ink: Color, soft: Color) {
    val act = w.o("act", "")
    val ids = act.removePrefix("hascenes:").split(',').filter { it.isNotBlank() }
    LaunchedEffect(act) { ids.forEach { if (HaHome.state(it).value == null) HaHome.refresh(app, it) } }
    val picking = HaCard.editing.value == act
    val focusedHere = LocalWidgetFocused.current
    LaunchedEffect(focusedHere) { if (!focusedHere && HaCard.editing.value == act) HaCard.editing.value = null }
    DisposableEffect(act) { onDispose { if (HaCard.editing.value == act) HaCard.editing.value = null } }
    androidx.compose.foundation.layout.BoxWithConstraints(Modifier.fillMaxSize()) {
        val k = haScale(maxHeight, s)
        Column(Modifier.fillMaxSize()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Canvas(Modifier.size((14 * s * k).dp)) { haGlyph("scene", "", ink, Warm, if (picking) 1f else 0f) }
                Spacer(Modifier.width((4 * s).dp))
                Plain(w.o("label", "").ifBlank { I18n.tr("Scenes") }, color = ink, fontSize = (9 * s * k).sp, fontWeight = FontWeight.SemiBold, maxLines = 1, modifier = Modifier.weight(1f))
                Plain(if (picking) "◀ ▶ · OK" else "OK", color = soft, fontSize = (7.5f * s * k).sp, maxLines = 1)
            }
            Spacer(Modifier.height((6 * s).dp))
            androidx.compose.foundation.layout.FlowRow(Modifier.fillMaxWidth().weight(1f),
                horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy((5 * s).dp),
                verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy((5 * s).dp)) {
                ids.forEachIndexed { i, id ->
                    val sel = picking && HaCard.pick.intValue == i
                    Box(Modifier.clip(RoundedCornerShape(50)).background(if (sel) Color.White else ink.copy(alpha = 0.14f)).padding(horizontal = (9 * s).dp, vertical = (4 * s).dp)) {
                        Plain(HaHome.raw(HaHome.state(id).value?.name ?: HaHome.nameOf(id)), color = if (sel) Color(0xFF111111) else ink,
                            fontSize = (8.5f * s * k).sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
    }
}

/** A player's card (a device card of a media player, from Small up): its picture, what plays, and the keys while it is used. */
@Composable
private fun HaMedia(app: GlassApp, w: Widget, s: Float, ink: Color, soft: Color, e: HaHome.Ent?, adjusting: Boolean, boxH: androidx.compose.ui.unit.Dp, k: Float) {
    val pic = e?.attrs?.optString("entity_picture").orEmpty().let { if (it.startsWith("/")) HaHome.url(app) + it else it }
    val title = e?.attrs?.optString("media_title").orEmpty().ifBlank { HaHome.words(e) }
    val artist = e?.attrs?.optString("media_artist").orEmpty().ifBlank { e?.attrs?.optString("app_name").orEmpty() }
    val name = w.o("label", "").ifBlank { e?.name ?: "—" }
    val line = if (adjusting) "◀ ▶  ·  ▲ ▼  " + (e?.level?.takeIf { it >= 0 }?.let { "$it%" }.orEmpty())
        else (if (e?.state == "playing") "▶  " else "❚❚  ") + name
    @Composable fun Art(m: Modifier) = Box(m.clip(RoundedCornerShape((8 * s).dp)).background(ink.copy(alpha = 0.1f)), contentAlignment = Alignment.Center) {
        if (pic.isNotBlank()) coil3.compose.AsyncImage(model = pic, contentDescription = null, contentScale = androidx.compose.ui.layout.ContentScale.Crop, modifier = Modifier.fillMaxSize())
        else Canvas(Modifier.size((34 * s).dp)) { haGlyph("media_player", "", ink, Cool, if (e?.on == true) 1f else 0f) }
    }
    if (w.size == "m") Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
        Art(Modifier.fillMaxHeight().width(boxH))
        Spacer(Modifier.width((10 * s).dp))
        Column(Modifier.weight(1f).fillMaxHeight(), verticalArrangement = androidx.compose.foundation.layout.Arrangement.Center) {
            WidgetName(HaHome.raw(title), ink, (10.5f * s * k).sp, lines = 2)
            if (artist.isNotBlank()) Plain(HaHome.raw(artist), color = soft, fontSize = (8.5f * s * k).sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.height((4 * s).dp))
            Plain(HaHome.raw(line), color = if (adjusting) ink else soft, fontSize = (7.5f * s * k).sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    } else Box(Modifier.fillMaxSize()) {
        Art(Modifier.fillMaxSize())
        Box(Modifier.fillMaxSize().clip(RoundedCornerShape((8 * s).dp)).background(Brush.verticalGradient(0.45f to Color.Transparent, 1f to Color.Black.copy(alpha = 0.75f))))
        Column(Modifier.align(Alignment.BottomStart).padding((6 * s).dp)) {
            WidgetName(HaHome.raw(title), Color.White, (9.5f * s * k).sp)
            Plain(HaHome.raw(if (adjusting) line else artist.ifBlank { line }), color = Color.White.copy(alpha = 0.8f), fontSize = (7.5f * s * k).sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

/**
 * When each alert's device alerts (Settings → Smart home → Alerts and cards → *When*): a number above or below a value
 * (a battery below 20 % unless set), a door, window or lock open for some minutes, anything else when it changes.
 */
internal fun haAlertRules(app: GlassApp, show: (DialogState?) -> Unit) {
    val st = app.settings
    val main = android.os.Handler(android.os.Looper.getMainLooper())
    val list = HaHome.alerts(app)
    if (list.isEmpty()) { toast(app, "Choose the devices first"); return }
    lateinit var top: PickDialog
    fun open(al: HaHome.Alert) = Bg.io("glass-ha-rule") {
        val e = HaHome.readNow(app, al.id) ?: HaHome.state(al.id).value
        main.post {
            val dom = al.id.substringBefore('.')
            val cls = e?.attrs?.optString("device_class").orEmpty()
            val number = dom in setOf("sensor", "number", "input_number") && e?.state?.toDoubleOrNull() != null
            val opening = dom in setOf("cover", "lock", "valve") || (dom == "binary_sensor" && cls in HaHome.OPENING_CLASSES)
            if (!number && !opening) { toast(app, "This one alerts when it changes"); return@post }
            fun set(rule: String) { HaHome.setRule(app, al.id, rule); show(top) }
            val now = HaHome.ruleOf(HaHome.alerts(app).firstOrNull { it.id == al.id } ?: al, e)
            fun mark(r: String) = if (now == r) "✓" else ""
            val unit = e?.attrs?.optString("unit_of_measurement").orEmpty()
            val rows = ArrayList<PickRow>()
            rows += PickRow(if (opening) "When it opens" else "When it changes", "", { mark("") }) { set("any") }
            if (number) {
                rows += PickRow("Above a number", "Once each time it goes over it", { if (now.startsWith(">")) now.drop(1) + " " + unit else "" }) {
                    show(TextEntry("Above", now.takeIf { it.startsWith(">") }?.drop(1).orEmpty(), if (unit.isNotBlank()) com.glasslauncher.tv.data.I18n.say("A number ({n})", unit) else "A number") { t ->
                        t.trim().replace(',', '.').toDoubleOrNull()?.let { set(">" + shownNumber(it)) } ?: toast(app, "A number, please") }) }
                rows += PickRow("Below a number", "Once each time it goes under it", { if (now.startsWith("<")) now.drop(1) + " " + unit else "" }) {
                    show(TextEntry("Below", now.takeIf { it.startsWith("<") }?.drop(1).orEmpty(), if (unit.isNotBlank()) com.glasslauncher.tv.data.I18n.say("A number ({n})", unit) else "A number") { t ->
                        t.trim().replace(',', '.').toDoubleOrNull()?.let { set("<" + shownNumber(it)) } ?: toast(app, "A number, please") }) }
            }
            if (opening) for (m in listOf(5, 10, 30, 60)) rows += PickRow(I18n.tr("Open for $m min"), "", { mark("open:$m") }) { set("open:$m") }
            show(PickDialog(HaHome.raw(al.name.ifBlank { e?.name ?: HaHome.nameOf(al.id) }), HaHome.words(e), rows, st.menuStyle))
        }
    }
    top = PickDialog("When each one alerts", "Home Assistant", list.map { al ->
        PickRow(HaHome.raw(al.name.ifBlank { HaHome.nameOf(al.id) }), "", { HaHome.ruleWords(HaHome.ruleOf(HaHome.alerts(app).firstOrNull { it.id == al.id } ?: al, HaHome.state(al.id).value)) + "  ›" }) { open(al) }
    }, st.menuStyle)
    show(top)
}

/** 30 for 30.0, 22.5 for 22.5: a limit as it is written. */
private fun shownNumber(d: Double): String = if (d == d.toLong().toDouble()) d.toLong().toString() else d.toString()
