// The words of the interface in the chosen language.
package com.glasslauncher.tv.ui

import androidx.compose.material3.LocalTextStyle
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.em
import com.glasslauncher.tv.data.I18n

/**
 * Every text on Glassio's screens: shown in the chosen language when the language's table has these exact words
 * (Settings → System → Language), as written otherwise. It stands in for Material's Text in this package, so a
 * new screen is translated without doing anything: only its words have to be in the tables (`assets/i18n`).
 *
 * A name that isn't Glassio's own (a film's title, a song, a profile's name) is drawn with [Plain]: a film called
 * Home (the film) must not turn into the word for the Home button.
 */
@Composable
fun Text(
    text: String, modifier: Modifier = Modifier, color: Color = Color.Unspecified, fontSize: TextUnit = TextUnit.Unspecified,
    fontWeight: FontWeight? = null, fontFamily: FontFamily? = null, letterSpacing: TextUnit = TextUnit.Unspecified,
    textAlign: TextAlign? = null, lineHeight: TextUnit = TextUnit.Unspecified, overflow: TextOverflow = TextOverflow.Clip,
    maxLines: Int = Int.MAX_VALUE, style: TextStyle = LocalTextStyle.current,
) {
    // (Read here: with the same words given again nothing would draw this text anew when the language changes.)
    I18n.rev.intValue
    val given = sizeOf(fontSize, style); val size = grown(given)
    // (One that has a direction of its own, as the tour's lines: that does it.)
    val words = I18n.tr(text).let { if (style.textDirection == TextDirection.Unspecified) written(it, own = true) else it }
    val (way, side) = way(words, true, style, textAlign)
    androidx.compose.material3.Text(words, modifier = modifier, color = color, fontSize = size, fontWeight = solidWeight(fontWeight, size, style), fontFamily = fontFamily,
    letterSpacing = tracked(letterSpacing, size), textAlign = side, lineHeight = grownLine(lineHeight, given, size, style), overflow = overflow, maxLines = maxLines, style = solidStyle(figures(way, size)))
}

/**
 * The direction of a text's lines and the side they stand on. One whose style goes by its words ([TextDirection.Content]): the
 * way they are read, not by their first letter (an Arabic line that opens with a Latin name began from the left). One read from
 * the right from end to end ([shown], as [written] gives it) is a paragraph of that direction, on the side it would stand on
 * anyway: inside one from the left, a line cut with "…" was measured wrong and lost its beginning.
 */
@Composable
private fun way(shown: String, own: Boolean, style: TextStyle, align: TextAlign?): Pair<TextStyle, TextAlign?> {
    val left = androidx.compose.ui.platform.LocalLayoutDirection.current == androidx.compose.ui.unit.LayoutDirection.Ltr
    return when {
        style.textDirection == TextDirection.Content -> style.copy(textDirection = if (fromRight(shown, own)) TextDirection.Rtl else TextDirection.Ltr) to align
        style.textDirection == TextDirection.Unspecified && shown.startsWith('\u2067') && shown.split('\n').all { it.startsWith('\u2067') && it.endsWith('\u2069') } ->
            style.copy(textDirection = TextDirection.Rtl) to when (align ?: style.textAlign) {
                TextAlign.Center, TextAlign.Left, TextAlign.Right -> align
                TextAlign.End -> if (left) TextAlign.Right else TextAlign.Left
                else -> if (left) TextAlign.Left else TextAlign.Right
            }
        else -> style to align
    }
}

/** Arabic, Persian and Hebrew letters. */
private fun isRtl(c: Char) = (c in '\u0590'..'\u08FF' || c in '\uFB1D'..'\uFEFC') && c.isLetter()

/** [t] is read from the right: any words of Glassio's [own] in Arabic or Persian, else what begins with such a letter or is
 *  mostly of them (not its own: an English sentence stays one round a long Arabic name). */
internal fun fromRight(t: String, own: Boolean = false): Boolean = t.any(::isRtl) &&
    (own && I18n.rtl || isRtl(t.first { it.isLetter() }) || !own && t.count(::isRtl) * 2 >= t.count { it.isLetter() })

/**
 * Arabic and Persian writing in the order it is read, on pages that are laid out from the left. Drawn as it came, every
 * name in Latin letters cut a sentence in two and the halves stood the wrong way round, and the day of a date went to the
 * other end of its line. Each part between two dots stays whole; what stands at a line's edges (a row's dot, a value's
 * chevrons or arrows) stays there.
 */
internal fun written(t: String, own: Boolean = false): String = if (t.none(::isRtl)) t else t.split('\n').joinToString("\n") { line ->
    val pair = line.startsWith('◀') && line.endsWith('▶')
    var a = 0; var b = line.length
    while (a < b && (line[a] in " ·‹" || pair && line[a] == '◀')) a++
    while (b > a && (line[b - 1] in " ›" || pair && line[b - 1] == '▶')) b--
    // (A degree or a percent sign stays at its number's right: after Arabic letters it went to the other side.)
    val words = line.substring(a, b).replace(SIGNED) { '\u2066' + it.value + '\u2069' }
    // (Two marks round what is inside: its direction, which nothing outside it changes, and its end.)
    fun whole(w: String, inside: String = w) = (if (fromRight(w, own)) '\u2067' else '\u2066') + inside + '\u2069'
    if (words.none(::isRtl)) line
    else line.substring(0, a) + whole(words, if (" · " in words) words.split(" · ").joinToString(" · ") { whole(it) } else words) + line.substring(b)
}

private val SIGNED = Regex("[-−]?\\d[\\d.,]*[°%]")

/** A name that slides by goes the way it is read: one read from the right starts at its right end and moves to the right ([to] 1, else -1). */
@Composable
internal fun Sliding(name: String, own: Boolean = false, content: @Composable (to: Int) -> Unit) {
    val right = fromRight(name, own)
    androidx.compose.runtime.CompositionLocalProvider(androidx.compose.ui.platform.LocalLayoutDirection provides
        if (right) androidx.compose.ui.unit.LayoutDirection.Rtl else androidx.compose.ui.unit.LayoutDirection.Ltr) { content(if (right) 1 else -1) }
}

/**
 * Inside a widget (his ask: better writing in the widgets): Inter's own spacing by size, its dynamic metrics (tighter
 * as the letters grow, a little looser when small, as Apple's widgets set theirs), unless a spacing was given.
 */
val LocalWidgetType = androidx.compose.runtime.compositionLocalOf { false }

/**
 * Inside a widget: how much larger its small writing is drawn (*Widget writing*; his ask: the small lines were too small
 * to read on the TV). Only writing under 18 sp grows: the big numbers (a clock, a temperature) keep their size.
 */
val LocalWidgetText = androidx.compose.runtime.compositionLocalOf { 1f }

/**
 * Inside a widget with *Solid writing* on (his ask): the small writing is never thin (Medium at least) and every line has
 * a light shadow just under it, so it stands out on glass, on a picture or on a video.
 */
val LocalWidgetSolid = androidx.compose.runtime.compositionLocalOf { false }
private val SolidShadow = androidx.compose.ui.graphics.Shadow(Color.Black.copy(alpha = 0.42f), androidx.compose.ui.geometry.Offset(0f, 1.6f), 3.2f)

@Composable
internal fun solidWeight(given: FontWeight?, size: TextUnit, style: TextStyle = LocalTextStyle.current): FontWeight? {
    // (*Bold text* with the person's own font: a step heavier asked of the text itself, see TextLookNow.)
    val step = LocalTextLook.current.heavier
    val w = if (step == 0) given else FontWeight(((given ?: style.fontWeight ?: FontWeight.Normal).weight + step).coerceAtMost(900))
    return if (!LocalWidgetSolid.current || !size.isSp || size.value >= 24f) w
    else if (w == null || w.weight < FontWeight.Medium.weight) FontWeight.Medium else w
}

@Composable
internal fun solidStyle(style: TextStyle): TextStyle {
    // (A style made for its shadow alone names no font: those texts, the top bar's clock and the widgets' numbers, stood in the TV's own, whatever *Font* said.)
    val st = if (style.fontFamily != null) style else LocalTextStyle.current.fontFamily?.let { style.copy(fontFamily = it) } ?: style
    return if (!LocalWidgetSolid.current || st.shadow != null) st else st.copy(shadow = SolidShadow)
}

/** A line height in sp (the text's own, else its style's) grown as much as the size was: lines of a grown text met. */
internal fun grownLine(given: TextUnit, from: TextUnit, to: TextUnit, style: TextStyle): TextUnit {
    val lh = if (given.isSp) given else style.lineHeight
    return if (!lh.isSp || !from.isSp || from.value <= 0f || from == to) given
        else androidx.compose.ui.unit.TextUnit(lh.value * to.value / from.value, androidx.compose.ui.unit.TextUnitType.Sp)
}

/** A text's own size, else its style's, else Android's 14 sp: one size every text has, for *Text size* to work on. */
internal fun sizeOf(given: TextUnit, style: TextStyle): TextUnit =
    if (given.isSp) given else if (style.fontSize.isSp) style.fontSize else androidx.compose.ui.unit.TextUnit(14f, androidx.compose.ui.unit.TextUnitType.Sp)

@Composable
internal fun grown(size: TextUnit): TextUnit {
    val k = LocalWidgetText.current
    val w = if (k == 1f || !size.isSp || size.value >= 18f) size else (size.value * k).coerceAtMost(18f).let { androidx.compose.ui.unit.TextUnit(it, androidx.compose.ui.unit.TextUnitType.Sp) }
    // (*Text size*, for all the writing.)
    val t = LocalTextLook.current.size
    return if (t == 1f || !w.isSp) w else androidx.compose.ui.unit.TextUnit(w.value * t, androidx.compose.ui.unit.TextUnitType.Sp)
}

@Composable
internal fun tracked(given: TextUnit, size: TextUnit): TextUnit =
    if (!LocalWidgetType.current || given != TextUnit.Unspecified || !size.isSp) given
    // (A little tighter still for the big numbers (a clock, a temperature), as a display face sets them.)
    else (-0.0223f + 0.185f * kotlin.math.exp(-0.1745f * size.value) - (if (size.value >= 28f) 0.012f else 0f)).em

/** Figures of one width for the small ones in a widget (a score, a price, a percentage never shift); the big ones have
 *  their own widths (a "1" of full width left a gap in "1:20"). */
@Composable
internal fun figures(style: TextStyle, size: TextUnit): TextStyle =
    if (!LocalWidgetType.current || style.fontFeatureSettings != null) style
    // (Inter's own digits are of one width: the big ones get their own widths, "1:20" without a gap after the 1.)
    else style.copy(fontFeatureSettings = if (size.isSp && size.value >= 24f) "pnum" else "tnum")

/** Words in more than one style (a row's name with its title): as they are. */
@Composable
fun Text(
    text: AnnotatedString, modifier: Modifier = Modifier, color: Color = Color.Unspecified, fontSize: TextUnit = TextUnit.Unspecified,
    fontWeight: FontWeight? = null, fontFamily: FontFamily? = null, letterSpacing: TextUnit = TextUnit.Unspecified,
    textAlign: TextAlign? = null, lineHeight: TextUnit = TextUnit.Unspecified, overflow: TextOverflow = TextOverflow.Clip,
    maxLines: Int = Int.MAX_VALUE, style: TextStyle = LocalTextStyle.current,
) {
    val given = sizeOf(fontSize, style); val size = grown(given)
    val words = if (style.textDirection == TextDirection.Unspecified && fromRight(text.text)) AnnotatedString("\u2067") + text + AnnotatedString("\u2069") else text
    val (way, side) = way(words.text, false, style, textAlign)
    androidx.compose.material3.Text(words, modifier = modifier, color = color, fontSize = size, fontWeight = solidWeight(fontWeight, size, style), fontFamily = fontFamily,
    letterSpacing = letterSpacing, textAlign = side, lineHeight = grownLine(lineHeight, given, size, style), overflow = overflow, maxLines = maxLines, style = solidStyle(way))
}

/** A name that isn't Glassio's own word: never translated. */
@Composable
fun Plain(
    text: String, modifier: Modifier = Modifier, color: Color = Color.Unspecified, fontSize: TextUnit = TextUnit.Unspecified,
    fontWeight: FontWeight? = null, fontFamily: FontFamily? = null, letterSpacing: TextUnit = TextUnit.Unspecified,
    textAlign: TextAlign? = null, lineHeight: TextUnit = TextUnit.Unspecified, overflow: TextOverflow = TextOverflow.Clip,
    maxLines: Int = Int.MAX_VALUE, style: TextStyle = LocalTextStyle.current, softWrap: Boolean = true,
    /** Glassio's own words, translated already. */
    own: Boolean = false,
    onTextLayout: ((androidx.compose.ui.text.TextLayoutResult) -> Unit)? = null,
) {
    val given = sizeOf(fontSize, style); val size = grown(given)
    val words = if (style.textDirection == TextDirection.Unspecified) written(text, own) else text
    val (way, side) = way(words, own, style, textAlign)
    androidx.compose.material3.Text(words, modifier = modifier, color = color, fontSize = size, fontWeight = solidWeight(fontWeight, size, style), fontFamily = fontFamily,
    letterSpacing = tracked(letterSpacing, size), textAlign = side, lineHeight = grownLine(lineHeight, given, size, style), overflow = overflow, maxLines = maxLines, style = solidStyle(figures(way, size)),
    softWrap = softWrap, onTextLayout = onTextLayout)
}

/**
 * A text of several lines, cut where its room ends. One read from the right is cut after a whole word: cut inside one, its last
 * letter takes another, wider form, and the line lost its first letter at the other edge (seen on his TV: "لى التعامل").
 */
@Composable
internal fun Story(text: String, color: Color, fontSize: TextUnit, lineHeight: TextUnit, maxLines: Int, modifier: Modifier) {
    val shown = androidx.compose.runtime.remember(text, maxLines, modifier) { androidx.compose.runtime.mutableStateOf(text) }
    Plain(shown.value, modifier, color, fontSize, FontWeight.Medium, lineHeight = lineHeight, maxLines = maxLines, overflow = TextOverflow.Ellipsis, onTextLayout = { r ->
        if (r.hasVisualOverflow && fromRight(text)) cutWords(r.layoutInput.text.text.substring(0, r.getLineEnd(r.lineCount - 1, visibleEnd = true))).let { if (it.length > 2 && it.length < shown.value.length) shown.value = it }
    })
}
/** What is seen of a text, without its last word: the cut may have gone through it. */
internal fun cutWords(seen: String): String = seen.filter { it !in '\u2066'..'\u2069' }.trimEnd(' ', '…').substringBeforeLast(' ', "").trimEnd(' ', '،', ',', '.') + "…"

/**
 * Writing that stands straight on a picture or a video (the island, the headings over an app's rows): one tight dark
 * shadow under the letters, the same everywhere, so it reads on fire, snow or a white wall alike. Only for light
 * writing: [inkShadow] gives none for a dark ink (the island in Black on white).
 */
val InkShadow = androidx.compose.ui.graphics.Shadow(androidx.compose.ui.graphics.Color.Black.copy(alpha = 0.85f), androidx.compose.ui.geometry.Offset(0f, 2f), 6f)
fun inkShadow(ink: androidx.compose.ui.graphics.Color): androidx.compose.ui.graphics.Shadow? =
    if (0.299f * ink.red + 0.587f * ink.green + 0.114f * ink.blue > 0.5f) InkShadow else null

/** [c] made light enough to read as writing on a picture (an app's own colour can be a dark blue): mixed towards white. */
fun readableInk(c: androidx.compose.ui.graphics.Color): androidx.compose.ui.graphics.Color {
    val l = 0.299f * c.red + 0.587f * c.green + 0.114f * c.blue
    if (l >= 0.62f) return c
    val t = ((0.62f - l) / (1f - l)).coerceIn(0f, 1f)
    return androidx.compose.ui.graphics.Color(c.red + (1f - c.red) * t, c.green + (1f - c.green) * t, c.blue + (1f - c.blue) * t, c.alpha)
}
