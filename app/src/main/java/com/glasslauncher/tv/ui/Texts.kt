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
    androidx.compose.material3.Text(I18n.tr(text), modifier = modifier, color = color, fontSize = size, fontWeight = solidWeight(fontWeight, size, style), fontFamily = fontFamily,
    letterSpacing = tracked(letterSpacing, size), textAlign = textAlign, lineHeight = grownLine(lineHeight, given, size, style), overflow = overflow, maxLines = maxLines, style = solidStyle(figures(style, size)))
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
internal fun solidStyle(style: TextStyle): TextStyle =
    if (!LocalWidgetSolid.current || style.shadow != null) style else style.copy(shadow = SolidShadow)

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
) = androidx.compose.material3.Text(text, modifier = modifier, color = color, fontSize = grown(sizeOf(fontSize, style)), fontWeight = solidWeight(fontWeight, grown(sizeOf(fontSize, style)), style), fontFamily = fontFamily,
    letterSpacing = letterSpacing, textAlign = textAlign, lineHeight = grownLine(lineHeight, sizeOf(fontSize, style), grown(sizeOf(fontSize, style)), style), overflow = overflow, maxLines = maxLines, style = solidStyle(style))

/** A name that isn't Glassio's own word: never translated. */
@Composable
fun Plain(
    text: String, modifier: Modifier = Modifier, color: Color = Color.Unspecified, fontSize: TextUnit = TextUnit.Unspecified,
    fontWeight: FontWeight? = null, fontFamily: FontFamily? = null, letterSpacing: TextUnit = TextUnit.Unspecified,
    textAlign: TextAlign? = null, lineHeight: TextUnit = TextUnit.Unspecified, overflow: TextOverflow = TextOverflow.Clip,
    maxLines: Int = Int.MAX_VALUE, style: TextStyle = LocalTextStyle.current, softWrap: Boolean = true,
    onTextLayout: ((androidx.compose.ui.text.TextLayoutResult) -> Unit)? = null,
) {
    val given = sizeOf(fontSize, style); val size = grown(given)
    androidx.compose.material3.Text(text, modifier = modifier, color = color, fontSize = size, fontWeight = solidWeight(fontWeight, size, style), fontFamily = fontFamily,
    letterSpacing = tracked(letterSpacing, size), textAlign = textAlign, lineHeight = grownLine(lineHeight, given, size, style), overflow = overflow, maxLines = maxLines, style = solidStyle(figures(style, size)),
    softWrap = softWrap, onTextLayout = onTextLayout)
}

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
