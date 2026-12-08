package com.glasslauncher.tv.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.input.pointer.isPrimaryPressed
import androidx.compose.ui.input.pointer.isSecondaryPressed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.window.PopupProperties
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * Glassio's own keyboard, for a mouse (his ask, after the air mouse of #141): the TV's keyboard (Gboard for TV) takes
 * only the remote's keys. A click on its keys did nothing, nor did a touch or a mouse tap sent by the shell (seen on the
 * Streamer), and its window takes the whole bottom half, so nothing under it took the click either.
 * - It comes up in the TV keyboard's place when the typing starts with a click (*Glassio's keyboard*, System), and when a
 *   mouse is clicked or really moved while the TV's keyboard types (`toGlass`, from [mouseRoot]).
 * - The pointer resting on a key lights it, a click types it, ⌫ held repeats, the right button closes it (Back).
 * - The remote's arrows and OK work on it too, a real keyboard's keys type as always, Back closes it.
 * - Letters: Latin, Arabic, Persian, Russian (the key beside ?123 goes to the next one, remembered); numbers and signs;
 *   accented letters. The key with the small keyboard hands the typing to the TV's own keyboard (its voice key, the
 *   languages it has).
 * Words are only added at the end and taken from the end (no cursor to move), as Settings' own search does.
 */
object GlassKeys {
    /** Where the typing goes, and what the keys do there. */
    class Target(
        val text: () -> String,
        val set: (String) -> Unit,
        /** The action key's word ("Search", "Send", "Save"…). */
        val action: String,
        val onAction: () -> Unit,
        /** Back, or the right button: the keyboard goes. */
        val onClose: () -> Unit,
        /** The TV's own keyboard instead. */
        val onTv: () -> Unit,
    )

    internal const val CHAR = 0
    internal const val SHIFT = 1
    internal const val DEL = 2
    internal const val SPACE = 3
    internal const val ACTION = 4
    internal const val SYMBOLS = 5
    internal const val LETTERS = 6
    internal const val LANG = 7
    internal const val TV = 8
    internal const val ACCENTS = 9
    internal const val EXTRAS = 10

    internal class Key(val out: String, val kind: Int = CHAR, val w: Float = 1f, val label: String = out)

    /** The letters it has, in the order the language key goes through them. */
    internal val LAYOUTS = listOf("latin", "ar", "fa", "ru")
    private val NAMES = mapOf("latin" to "EN", "ar" to "ع", "fa" to "فا", "ru" to "РУ")
    private val ABC = mapOf("latin" to "ABC", "ar" to "ابج", "fa" to "ابپ", "ru" to "АБВ")

    val layout = mutableStateOf("latin")
    /** "letters", "symbols", "accents" (Latin), "extras" (Arabic and Persian: hamzas, their digits and signs). */
    val page = mutableStateOf("letters")
    /** 0 off, 1 the next letter in capitals, 2 capitals until pressed again. */
    val shift = mutableIntStateOf(0)
    /** The lit key: row and place in it (row -1: none yet). */
    val row = mutableIntStateOf(-1)
    val col = mutableIntStateOf(0)
    private var shiftAt = 0L
    private var up = 0
    /** A keyboard of Glassio's is on screen: the mouse's wheel leaves it alone. */
    val shown get() = up > 0
    /**
     * Set by a field while it types with the TV's keyboard: a mouse clicked or really moved in one of Glassio's windows
     * ([mouseRoot]) brings Glassio's keyboard in its place. Null otherwise.
     */
    @Volatile var toGlass: (() -> Unit)? = null
    private var ax = Float.NaN; private var ay = 0f; private var at = 0L

    /** While [on] (a field typing with the TV's keyboard), the mouse used in Glassio's windows runs [go] (Glassio's keyboard instead). */
    @Composable
    fun MouseBrings(on: Boolean, go: () -> Unit) {
        val now by androidx.compose.runtime.rememberUpdatedState(go)
        DisposableEffect(on) {
            val f: (() -> Unit)? = if (on) ({ now() }) else null
            if (f != null) toGlass = f
            onDispose { if (f != null && toGlass === f) toGlass = null }
        }
    }

    /**
     * A mouse's press on a field typing with the TV's keyboard, while [on] says so: [go] (Glassio's keyboard instead), and the
     * press goes no further (the text field took it to place its cursor, and the TV's keyboard stayed).
     */
    @Composable
    fun Modifier.mouseTakes(on: () -> Boolean, go: () -> Unit): Modifier {
        val onNow by androidx.compose.runtime.rememberUpdatedState(on)
        val goNow by androidx.compose.runtime.rememberUpdatedState(go)
        return this.pointerInput(Unit) {
            awaitPointerEventScope {
                while (true) {
                    val e = awaitPointerEvent(PointerEventPass.Initial)
                    if (e.type == PointerEventType.Press && e.changes.any { it.type == PointerType.Mouse } && onNow()) { e.changes.forEach { it.consume() }; goNow() }
                }
            }
        }
    }

    /** A real move of the pointer (40 dp within a second, not just after a remote key): someone took the mouse. */
    internal fun farMove(x: Float, y: Float, now: Long, density: Float): Boolean {
        if (ax.isNaN() || now - at > 1000) { ax = x; ay = y; at = now; return false }
        if (kotlin.math.hypot(x - ax, y - ay) < 40 * density) return false
        ax = Float.NaN
        return now - com.glasslauncher.tv.data.Health.keyAt > 1200
    }

    /** The letters to start with: the last ones used, else those of Glassio's language. */
    private fun begin(st: com.glasslauncher.tv.data.Settings) {
        layout.value = st.mouseKeyboardLayout.takeIf { it in LAYOUTS } ?: when (com.glasslauncher.tv.data.I18n.lang) { "ar" -> "ar"; "fa" -> "fa"; "ru" -> "ru"; else -> "latin" }
        page.value = "letters"; shift.intValue = 0; row.intValue = -1; col.intValue = 0
    }

    private fun next(l: String) = LAYOUTS[(LAYOUTS.indexOf(l) + 1).mod(LAYOUTS.size)]
    private fun chars(s: String) = s.split(' ').filter { it.isNotEmpty() }.map { Key(it) }

    internal fun rows(layout: String, page: String, upper: Boolean): List<List<Key>> {
        fun up(l: List<Key>) = if (!upper) l else l.map { if (it.kind == CHAR && it.out != "ß") Key(it.out.uppercase(), CHAR, it.w) else it }
        val shiftKey = Key("", SHIFT, 1.3f)
        val del = Key("", DEL, 1.3f, "⌫")
        val body = when (page) {
            "symbols" -> listOf(chars("1 2 3 4 5 6 7 8 9 0"), chars("@ # $ % & * - + ( )"),
                listOf(Key("", ACCENTS, 1.3f, "àé")) + chars(". , ! ' : ; / ? _") + del)
            "accents" -> listOf(up(chars("à á â ä ã å æ ç è é ê")), up(chars("ë ì í î ï ğ ı ñ ò ó ô")),
                listOf(shiftKey) + up(chars("ö õ ø œ ş ß ù ú û ü")) + del)
            "extras" -> if (layout == "fa") listOf(chars("آ أ ئ ؤ ء ة ۀ ـ « »"), chars("۱ ۲ ۳ ۴ ۵ ۶ ۷ ۸ ۹ ۰"),
                listOf(Key("", EXTRAS, 1.3f, "ابپ")) + chars("؟ ، ؛ ! : ( ) -") + del)
            else listOf(chars("أ إ آ ئ ؤ ء ى ة لا ـ"), chars("١ ٢ ٣ ٤ ٥ ٦ ٧ ٨ ٩ ٠"),
                listOf(Key("", EXTRAS, 1.3f, "ابت")) + chars("؟ ، ؛ ! : « » ( )") + del)
            else -> when (layout) {
                "ar" -> listOf(chars("ض ص ث ق ف غ ع ه خ ح ج"), chars("ش س ي ب ل ا ت ن م ك ط"),
                    listOf(Key("", EXTRAS, 1.3f, "أ١")) + chars("ذ ء ؤ ر ى ة و ز ظ د") + del)
                "fa" -> listOf(chars("ض ص ث ق ف غ ع ه خ ح ج چ"), chars("ش س ی ب ل ا ت ن م ک گ"),
                    listOf(Key("", EXTRAS, 1.3f, "آ۱")) + chars("ظ ط ژ ز ر ذ د پ و") + del)
                "ru" -> listOf(up(chars("й ц у к е н г ш щ з х ъ")), up(chars("ф ы в а п р о л д ж э")),
                    listOf(shiftKey) + up(chars("я ч с м и т ь б ю ё")) + del)
                else -> listOf(up(chars("q w e r t y u i o p")), up(chars("a s d f g h j k l ,")),
                    listOf(shiftKey) + up(chars("z x c v b n m .")) + del)
            }
        }
        val first = if (page == "letters" || page == "extras") Key("", SYMBOLS, 1.6f, "?123") else Key("", LETTERS, 1.6f, ABC[layout] ?: "ABC")
        return body + listOf(listOf(first, Key("", LANG, 1.2f, NAMES[next(layout)] ?: "EN"), Key("", TV, 1.2f), Key(" ", SPACE, 4.4f, ""), Key("", ACTION, 2.3f)))
    }

    private fun now() = rows(layout.value, page.value, shift.intValue > 0)

    private fun lit(): Key? {
        val rs = now(); val r = row.intValue
        if (r !in rs.indices) return null
        return rs[r][col.intValue.coerceIn(0, rs[r].lastIndex)]
    }

    internal fun light(r: Int, c: Int) { row.intValue = r; col.intValue = c }

    private fun centre(l: List<Key>, i: Int): Float {
        val all = l.sumOf { it.w.toDouble() }.toFloat()
        var x = 0f
        for (j in 0 until i) x += l[j].w
        return (x + l[i].w / 2f) / all
    }

    /** The remote's arrows: along a row, or to the key nearest above or below. */
    private fun move(dx: Int, dy: Int) {
        val rs = now()
        if (row.intValue !in rs.indices) { light(0, 0); return }
        var r = row.intValue; var c = col.intValue.coerceIn(0, rs[r].lastIndex)
        if (dx != 0) c = (c + dx).coerceIn(0, rs[r].lastIndex)
        if (dy != 0) {
            val nr = (r + dy).coerceIn(0, rs.lastIndex)
            if (nr != r) { val x = centre(rs[r], c); c = rs[nr].indices.minBy { kotlin.math.abs(centre(rs[nr], it) - x) }; r = nr }
        }
        light(r, c)
    }

    private fun add(t: Target, s: String) = t.set(t.text() + s)

    private fun delete(t: Target) {
        val x = t.text()
        if (x.isEmpty()) return
        // (A whole character: an emoji of several parts, a letter with its marks; one UTF-16 unit left half of them.)
        val bi = java.text.BreakIterator.getCharacterInstance(); bi.setText(x)
        val cut = bi.preceding(x.length).takeIf { it != java.text.BreakIterator.DONE } ?: (x.length - 1)
        t.set(x.substring(0, cut.coerceIn(0, x.length - 1)))
    }

    internal fun press(k: Key, t: Target, st: com.glasslauncher.tv.data.Settings) {
        when (k.kind) {
            CHAR -> {
                add(t, k.out)
                if (shift.intValue == 1) shift.intValue = 0
                // (An accent, a hamza: one, then the letters again. Digits stay: a number has several.)
                if (page.value == "accents" || (page.value == "extras" && !k.out.first().isDigit())) page.value = "letters"
            }
            SHIFT -> {
                val t0 = android.os.SystemClock.uptimeMillis()
                shift.intValue = when { shift.intValue == 0 -> 1; shift.intValue == 1 && t0 - shiftAt < 450 -> 2; else -> 0 }
                shiftAt = t0
            }
            DEL -> delete(t)
            SPACE -> add(t, " ")
            ACTION -> t.onAction()
            SYMBOLS -> page.value = "symbols"
            LETTERS -> page.value = "letters"
            ACCENTS -> page.value = "accents"
            EXTRAS -> page.value = if (page.value == "extras") "letters" else "extras"
            LANG -> { val n = next(layout.value); layout.value = n; page.value = "letters"; shift.intValue = 0; st.mouseKeyboardLayout = n }
            TV -> t.onTv()
        }
    }

    /**
     * A key from the remote or a real keyboard while Glassio's keyboard is up: the arrows and OK on its keys, Back closes
     * it, a real keyboard's letters, ⌫ and Enter as on any keyboard. Media keys, Home and the rest go on as always.
     */
    fun key(ev: androidx.compose.ui.input.key.KeyEvent, t: Target, st: com.glasslauncher.tv.data.Settings): Boolean {
        val n = ev.nativeKeyEvent
        val down = n.action == android.view.KeyEvent.ACTION_DOWN
        when (n.keyCode) {
            android.view.KeyEvent.KEYCODE_DPAD_UP -> { if (down) move(0, -1); return true }
            android.view.KeyEvent.KEYCODE_DPAD_DOWN -> { if (down) move(0, 1); return true }
            android.view.KeyEvent.KEYCODE_DPAD_LEFT -> { if (down) move(-1, 0); return true }
            android.view.KeyEvent.KEYCODE_DPAD_RIGHT -> { if (down) move(1, 0); return true }
            android.view.KeyEvent.KEYCODE_DPAD_CENTER, android.view.KeyEvent.KEYCODE_ENTER, android.view.KeyEvent.KEYCODE_NUMPAD_ENTER -> {
                // (A real keyboard's Enter is the action; the remote's OK presses the lit key, the first one lights one.)
                val board = n.keyCode != android.view.KeyEvent.KEYCODE_DPAD_CENTER && n.device?.keyboardType == android.view.InputDevice.KEYBOARD_TYPE_ALPHABETIC
                if (board) { if (!down) t.onAction(); return true }
                if (down) {
                    val k = lit()
                    if (k == null) light(0, 0) else if (n.repeatCount == 0 || k.kind == DEL) press(k, t, st)
                }
                return true
            }
            android.view.KeyEvent.KEYCODE_BACK, android.view.KeyEvent.KEYCODE_ESCAPE -> { if (!down) t.onClose(); return true }
            android.view.KeyEvent.KEYCODE_DEL -> { if (down) delete(t); return true }
            else -> {
                if (n.isCtrlPressed || n.isMetaPressed) return false
                val c = n.getUnicodeChar(n.metaState)
                if (c <= 0 || Character.isISOControl(c)) return false
                if (down) add(t, String(Character.toChars(c)))
                return true
            }
        }
    }

    /** At the bottom of the screen, in the middle, whatever window it belongs to (a pop-up's sits at its own place). */
    private class Bottom(val host: android.view.View) : PopupPositionProvider {
        override fun calculatePosition(anchorBounds: IntRect, windowSize: IntSize, layoutDirection: LayoutDirection, popupContentSize: IntSize): IntOffset {
            val loc = IntArray(2)
            runCatching { host.rootView.getLocationOnScreen(loc) }
            val m = host.resources.displayMetrics
            return IntOffset((m.widthPixels - popupContentSize.width) / 2 - loc[0], m.heightPixels - popupContentSize.height - loc[1])
        }
    }

    /**
     * The keyboard, at the bottom of the screen. A window of its own that never takes the selection (the field keeps it,
     * and the remote's keys come through [key]); as wide as the screen, so the pointer beside it doesn't reach the dock
     * under it (the TV's keyboard took the whole bottom half the same way).
     */
    @Composable
    fun Board(target: Target) {
        val t by androidx.compose.runtime.rememberUpdatedState(target)
        val app = androidx.compose.ui.platform.LocalContext.current.applicationContext as com.glasslauncher.tv.GlassApp
        val st = app.settings
        val s = LocalScale.current
        val host = androidx.compose.ui.platform.LocalView.current
        DisposableEffect(Unit) { begin(st); up++; onDispose { up-- } }
        // Where its window is on the screen, once it stands still. The keyboard is a window inside that one and goes where it
        // goes: the words window moves up as the keyboard comes, and took the keyboard up with it, off the bottom (seen).
        // So the keyboard shows once its window has stood still for a moment, and is put at the bottom again if it moves.
        var at by remember { mutableStateOf<IntOffset?>(null) }
        LaunchedEffect(host) {
            val loc = IntArray(2)
            var last: IntOffset? = null
            var same = 0
            while (true) {
                runCatching { host.rootView.getLocationOnScreen(loc) }
                val now = IntOffset(loc[0], loc[1])
                same = if (now == last) same + 1 else 0
                last = now
                if (same >= 2 && at != now) at = now
                delay(if (at == now) 250 else 40)
            }
        }
        // (Never over the screensaver on the home screen, "Who is watching?" or a PIN: their own windows are under it.)
        val covered = com.glasslauncher.tv.saver.HomeSaver.state.value != 0 || ProfilesUi.open.value || PinUi.ask.value != null
        val placed = at?.takeIf { !covered }
        val wide = with(androidx.compose.ui.platform.LocalDensity.current) { host.resources.displayMetrics.widthPixels.toDp() }
        if (placed != null) {
        val pos = remember(host, placed) { Bottom(host) }
        Popup(popupPositionProvider = pos, properties = PopupProperties(focusable = false, dismissOnBackPress = false, dismissOnClickOutside = false)) {
            val use = remember { longArrayOf(0L) }
            Box(Modifier.width(wide).padding(bottom = (14 * s).dp).pointerInput(Unit) {
                awaitPointerEventScope {
                    while (true) {
                        val e = awaitPointerEvent(PointerEventPass.Initial)
                        val t0 = android.os.SystemClock.uptimeMillis()
                        // (Someone there, as in Glassio's windows: the screensaver waits. Not each move: one a while.)
                        if (t0 - use[0] > 400) { use[0] = t0; app.touch() }
                        if (e.type == PointerEventType.Press) {
                            // (Its press left the window it was in in Android's touch mode: the field's window leaves it too.)
                            leaveTouchMode(host)
                            if (!e.buttons.isPrimaryPressed) {
                                e.changes.forEach { it.consume() }
                                // (Our Back, as mouseRoot's: a TV that makes the right button Back itself sends its own, which
                                // is then dropped. Two left the search page or closed the window: a reviewer's find.)
                                if (e.buttons.isSecondaryPressed) { Touch.ourBackAt = t0; t.onClose() }
                            }
                        }
                    }
                }
            }, contentAlignment = Alignment.BottomCenter) {
                Keys(t, st, s)
            }
        }
        }
    }

    @Composable
    private fun Keys(t: Target, st: com.glasslauncher.tv.data.Settings, s: Float) {
        val rs = rows(layout.value, page.value, shift.intValue > 0)
        val litRow = row.intValue; val litCol = col.intValue
        val shape = RoundedCornerShape((20 * s).dp)
        Column(Modifier.width((452 * s).dp).clip(shape).background(Color(0xFF26262C)).border((0.8f * s).dp, Color.White.copy(alpha = 0.16f), shape)
            .padding((9 * s).dp), verticalArrangement = Arrangement.spacedBy((5 * s).dp)) {
            rs.forEachIndexed { r, keys ->
                Row(Modifier.fillMaxWidth().height((34 * s).dp), horizontalArrangement = Arrangement.spacedBy((5 * s).dp)) {
                    keys.forEachIndexed { c, k ->
                        KeyView(k, r, c, r == litRow && c == litCol.coerceIn(0, keys.lastIndex), t, st, s, Modifier.weight(k.w).fillMaxHeight())
                    }
                }
            }
        }
    }

    @Composable
    private fun KeyView(k: Key, r: Int, c: Int, lit: Boolean, target: Target, st: com.glasslauncher.tv.data.Settings, s: Float, modifier: Modifier) {
        val t by androidx.compose.runtime.rememberUpdatedState(target)
        var down by remember { mutableStateOf(false) }
        val scope = rememberCoroutineScope()
        val special = k.kind != CHAR && k.kind != SPACE
        val on = (k.kind == SHIFT && shift.intValue > 0)
        val bg = when {
            lit -> Color.White.copy(alpha = 0.94f)
            down -> Color.White.copy(alpha = 0.32f)
            k.kind == ACTION || on -> Color.White.copy(alpha = 0.24f)
            special -> Color.White.copy(alpha = 0.13f)
            else -> Color.White.copy(alpha = 0.08f)
        }
        val ink = if (lit) Color(0xFF111114) else Color.White
        Box(modifier.clip(RoundedCornerShape((8 * s).dp)).background(bg).pointerInput(r, c, k.kind, k.out) {
            // (⌫'s repeat ends with this handler too: made again while held, the release never came and it went on.)
            var rep: kotlinx.coroutines.Job? = null
            try { awaitPointerEventScope {
                var pressed = false; var repeated = false
                while (true) {
                    val e = awaitPointerEvent()
                    val p = e.changes.firstOrNull() ?: continue
                    when (e.type) {
                        // The pointer on it lights it (a mouse's; Compose tells of it again when the keys change under it).
                        PointerEventType.Enter, PointerEventType.Move -> if (p.type == PointerType.Mouse && !pressed) light(r, c)
                        PointerEventType.Press -> if (e.buttons.isPrimaryPressed && !pressed) {
                            pressed = true; repeated = false; down = true
                            light(r, c)
                            e.changes.forEach { it.consume() }
                            // ⌫ held: on and on, as a phone's.
                            if (k.kind == DEL) rep = scope.launch { delay(450); repeated = true; while (isActive) { press(k, t, st); delay(60) } }
                        }
                        PointerEventType.Release -> if (pressed) {
                            pressed = false; down = false
                            rep?.cancel(); rep = null
                            e.changes.forEach { it.consume() }
                            // (Let go somewhere else: nothing, as any button.)
                            val inside = p.position.x in 0f..size.width.toFloat() && p.position.y in 0f..size.height.toFloat()
                            if (!repeated && inside) press(k, t, st)
                        }
                    }
                }
            } } finally { rep?.cancel() }
        }, contentAlignment = Alignment.Center) {
            when (k.kind) {
                SHIFT -> Canvas(Modifier.size((14 * s).dp)) {
                    val w = size.width; val h = size.height
                    val path = Path().apply {
                        moveTo(w * 0.5f, h * 0.06f); lineTo(w * 0.95f, h * 0.52f); lineTo(w * 0.70f, h * 0.52f); lineTo(w * 0.70f, h * 0.80f)
                        lineTo(w * 0.30f, h * 0.80f); lineTo(w * 0.30f, h * 0.52f); lineTo(w * 0.05f, h * 0.52f); close()
                    }
                    drawPath(path, ink, style = if (on) Fill else Stroke(1.4f * density))
                    if (shift.intValue == 2) drawRect(ink, Offset(w * 0.30f, h * 0.90f), Size(w * 0.40f, h * 0.10f))
                }
                TV -> Canvas(Modifier.size((17 * s).dp, (12 * s).dp)) {
                    // A small keyboard: the TV's own one.
                    val sw = 1.3f * density
                    drawRoundRect(ink, Offset(sw / 2, sw / 2), Size(size.width - sw, size.height - sw), CornerRadius(2.5f * density), style = Stroke(sw))
                    val cell = size.width / 7f; val dot = 1.6f * density
                    for (rr in 0..1) for (cc in 1..5) drawRect(ink, Offset(cell * cc + (cell - dot) / 2, size.height * (0.28f + rr * 0.22f)), Size(dot, dot))
                    drawRect(ink, Offset(size.width * 0.3f, size.height * 0.72f), Size(size.width * 0.4f, dot))
                }
                SPACE -> Canvas(Modifier.size((30 * s).dp, (8 * s).dp)) {
                    val sw = 1.4f * density
                    drawLine(ink.copy(alpha = 0.8f), Offset(0f, size.height * 0.3f), Offset(0f, size.height), sw)
                    drawLine(ink.copy(alpha = 0.8f), Offset(0f, size.height), Offset(size.width, size.height), sw)
                    drawLine(ink.copy(alpha = 0.8f), Offset(size.width, size.height * 0.3f), Offset(size.width, size.height), sw)
                }
                ACTION -> Text(t.action, color = ink, fontSize = (11.5f * s).sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                else -> Plain(k.label, color = ink, fontSize = (if (special) 11.5f else 15f).let { (it * s).sp },
                    fontWeight = if (special) FontWeight.Medium else FontWeight.Normal, maxLines = 1)
            }
        }
    }
}

/**
 * What is typed on Glassio's keyboard, with its caret blinking at the end (where the next letter goes, also in words
 * written right to left); a line too long for its place shows its end.
 */
@Composable
internal fun TypedText(text: String, color: Color, fontSize: TextUnit, modifier: Modifier = Modifier, fontWeight: FontWeight? = null) {
    var blink by remember { mutableStateOf(true) }
    LaunchedEffect(text) { blink = true; while (true) { delay(530); blink = !blink } }
    var layout by remember { mutableStateOf<TextLayoutResult?>(null) }
    val scroll = rememberScrollState()
    BoxWithConstraints(modifier) {
        val room = constraints.maxWidth
        Box(Modifier.fillMaxWidth().horizontalScroll(scroll, enabled = false)) {
            // (As wide as its place at least, the words at its start: on the right for words written right to left, as in
            // the TV keyboard's field, so they don't jump sides when the keyboards swap.)
            val minW = with(androidx.compose.ui.platform.LocalDensity.current) { (room.toDp() - 4.dp).coerceAtLeast(0.dp) }
            androidx.compose.foundation.text.BasicText(text, style = TextStyle(color = color, fontSize = fontSize, fontWeight = fontWeight,
                textDirection = TextDirection.Content, textAlign = androidx.compose.ui.text.style.TextAlign.Start),
                maxLines = 1, softWrap = false, onTextLayout = { layout = it },
                modifier = Modifier.padding(horizontal = 2.dp).widthIn(min = minW).drawWithContent {
                    drawContent()
                    val l = layout ?: return@drawWithContent
                    if (!blink) return@drawWithContent
                    val r = l.getCursorRect(text.length)
                    drawRect(color, Offset(r.left, r.top), Size(2.dp.toPx(), r.height))
                })
        }
        LaunchedEffect(layout, text, room) {
            val l = layout ?: return@LaunchedEffect
            val x = l.getCursorRect(text.length).left
            scroll.scrollTo((x - room + 24f).toInt().coerceIn(0, scroll.maxValue))
        }
    }
}
