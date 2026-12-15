package com.glasslauncher.tv.ui

import androidx.compose.material3.LocalTextStyle
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import com.glasslauncher.tv.R

/**
 * Inter: the open typeface closest to Apple's SF Pro (SF itself may only ship on Apple devices).
 * Letters it lacks, such as Arabic, fall back to the system font automatically.
 */
val Inter = FontFamily(
    Font(R.font.inter_light, FontWeight.Light),
    Font(R.font.inter_regular, FontWeight.Normal),
    Font(R.font.inter_medium, FontWeight.Medium),
    Font(R.font.inter_semibold, FontWeight.SemiBold),
    Font(R.font.inter_bold, FontWeight.Bold),
)

/** Bold text (Settings → Menu & themes): every weight one step heavier, everywhere in Glassio. */
val BoldInter = FontFamily(
    Font(R.font.inter_medium, FontWeight.Light),
    Font(R.font.inter_semibold, FontWeight.Normal),
    Font(R.font.inter_semibold, FontWeight.Medium),
    Font(R.font.inter_bold, FontWeight.SemiBold),
    Font(R.font.inter_bold, FontWeight.Bold),
)

/**
 * The large clock's Glass style (Apple's lock screen look): Oswald, a tall narrow open font (SIL OFL 1.1, licence in
 * assets/licenses), a variable font set to the weight asked for.
 */
@OptIn(androidx.compose.ui.text.ExperimentalTextApi::class)
val ClockTall = FontFamily(
    Font(R.font.oswald, FontWeight.Medium, variationSettings = androidx.compose.ui.text.font.FontVariation.Settings(androidx.compose.ui.text.font.FontVariation.weight(500))),
    Font(R.font.oswald, FontWeight.SemiBold, variationSettings = androidx.compose.ui.text.font.FontVariation.Settings(androidx.compose.ui.text.font.FontVariation.weight(600))),
)

object TextLook { val bold = androidx.compose.runtime.mutableStateOf<Boolean?>(null) }

/**
 * What every text of the `ui` package ([Text], [Plain]) takes from the root ([GlassType]): *Text size* as a factor, and
 * whether it asks for a weight a step heavier. The latter is *Bold text* with the person's own font: there is no heavier
 * file of it (Inter's), and a font of one weight has no axis to turn (the built-in ones'), so the step is asked of the
 * text itself; the Arabic the TV's font draws then follows too. A variable font turns its axis a step (100). A font of
 * one weight gets two steps: Android makes a font bolder only when asked for 600 or more and 200 over its own weight
 * (minikin's fake bold), so one step left Regular and Medium writing as they were (seen with Almarai on the Streamer).
 */
data class TextLookNow(val size: Float = 1f, val heavier: Int = 0)
val LocalTextLook = androidx.compose.runtime.compositionLocalOf { TextLookNow() }

/**
 * The faces Glassio's writing can have (Settings → Look, menu & widgets → *Font*), each an open font (SIL OFL 1.1,
 * licences in assets/licenses). Inter is the default; Readex Pro also draws Arabic itself. The others are variable
 * fonts, set to each weight asked for (a step heavier with *Bold text*).
 */
object Faces {
    val NAMES = listOf("inter" to "Inter", "manrope" to "Manrope", "dmsans" to "DM Sans", "outfit" to "Outfit", "figtree" to "Figtree", "readex" to "Readex Pro", "comfortaa" to "Comfortaa")
    private val RES = mapOf("manrope" to R.font.font_manrope, "dmsans" to R.font.font_dmsans, "outfit" to R.font.font_outfit,
        "figtree" to R.font.font_figtree, "readex" to R.font.font_readex, "comfortaa" to R.font.font_comfortaa)
    /** The person's own font ([com.glasslauncher.tv.data.OwnFont]): listed once it is on the TV. */
    const val OWN = "own"
    /** Its file (set as the app starts). */
    @Volatile var own: java.io.File? = null
    /** Bumped when it is saved or removed, so the writing takes the new one. */
    val rev = androidx.compose.runtime.mutableIntStateOf(0)
    fun changed() { rev.intValue++; synchronized(views) { views.clear() } }
    private val views = HashMap<String, android.graphics.Typeface>()
    /**
     * The face in use for Android's own views and drawings (an alert card over another app, the cameras' names, an
     * input's dock icon): the writing Compose draws takes [family] through GlassType, these took the TV's own font.
     */
    fun typeface(ctx: android.content.Context, bold: Boolean): android.graphics.Typeface {
        val face = (ctx.applicationContext as? com.glasslauncher.tv.GlassApp)?.settings?.fontFace ?: "inter"
        val file = if (face == OWN) own?.takeIf { it.isFile } else null
        val res = if (file == null) RES[face] else null
        val key = "$face$bold${file?.lastModified() ?: 0}"
        synchronized(views) { views[key]?.let { return it } }
        // (A variable font's file opens at its own default weight: Outfit's is 100, Manrope's 200, Figtree's 300, so the
        // views' writing came out hairline. Its weight is set as the writing Compose draws has it: Medium, Bold for bold.)
        val w = if (bold) 700 else 500
        val inter = { androidx.core.content.res.ResourcesCompat.getFont(ctx, if (bold) R.font.inter_semibold else R.font.inter_medium) }
        val t = runCatching {
            when {
                file != null -> android.graphics.Typeface.Builder(file).setFontVariationSettings("'wght' $w").build()?.let { tf ->
                    // (One weight only: Android's own bold for bold.)
                    if (bold && !com.glasslauncher.tv.data.OwnFont.variable(file)) android.graphics.Typeface.create(tf, android.graphics.Typeface.BOLD) else tf }
                res != null && android.os.Build.VERSION.SDK_INT >= 29 -> {
                    val f = android.graphics.fonts.Font.Builder(ctx.resources, res).setFontVariationSettings("'wght' $w").setWeight(w).build()
                    android.graphics.Typeface.CustomFallbackBuilder(android.graphics.fonts.FontFamily.Builder(f).build()).setSystemFallback("sans-serif").build()
                }
                // (Inter, and the others below Android 10, which has no way to set a resource font's weight.)
                else -> inter()
            }
        }.getOrNull() ?: runCatching { inter() }.getOrNull() ?: return if (bold) android.graphics.Typeface.DEFAULT_BOLD else android.graphics.Typeface.DEFAULT
        synchronized(views) { views[key] = t }
        return t
    }
    private val kept = HashMap<String, FontFamily>()
    private fun names() = if (own?.isFile == true) NAMES + (OWN to "Your font") else NAMES
    fun name(face: String) = names().firstOrNull { it.first == face }?.second ?: "Inter"
    fun next(face: String) = names().let { n -> n[(n.indexOfFirst { it.first == face } + 1).mod(n.size)].first }
    @OptIn(androidx.compose.ui.text.ExperimentalTextApi::class)
    fun family(face: String, bold: Boolean): FontFamily {
        val file = if (face == OWN) own?.takeIf { it.isFile } else null
        val res = RES[face]
        if (file == null && res == null) return if (bold) BoldInter else Inter
        // (Kept by the file's time too: a new font in its place is read again.)
        return synchronized(kept) { kept.getOrPut("$face$bold${file?.lastModified() ?: 0}") {
            // (A font of one weight is given as that weight alone: Compose then makes Semi-bold and Bold heavier itself.)
            if (file != null && !com.glasslauncher.tv.data.OwnFont.variable(file)) FontFamily(Font(file))
            else FontFamily(listOf(FontWeight.Light, FontWeight.Normal, FontWeight.Medium, FontWeight.SemiBold, FontWeight.Bold, FontWeight.ExtraBold).map { w ->
                val v = androidx.compose.ui.text.font.FontVariation.Settings(
                    androidx.compose.ui.text.font.FontVariation.weight((w.weight + if (bold) 100 else 0).coerceAtMost(800)))
                if (file != null) Font(file, w, variationSettings = v) else Font(res!!, w, variationSettings = v)
            })
        } }
    }
}

/** Apple TV's secondary text (synopsis, metadata): soft grey rather than white. */
val AppleSecondary = androidx.compose.ui.graphics.Color(0xFFB3B3B8)

@Composable
fun GlassType(content: @Composable () -> Unit) {
    val app = androidx.compose.ui.platform.LocalContext.current.applicationContext as? com.glasslauncher.tv.GlassApp
    val bold = TextLook.bold.value ?: (app?.settings?.boldText == true).also { TextLook.bold.value = it }
    val face = app?.settings?.fontFace ?: "inter"
    val base = LocalTextStyle.current
    val fontRev = Faces.rev.intValue
    // (The own font's Bold is the texts' heavier weight, never its axis too: see TextLookNow.)
    val own = face == Faces.OWN && Faces.own?.isFile == true
    val look = androidx.compose.runtime.remember(bold, own, app?.settings?.textSize, fontRev) {
        TextLookNow((app?.settings?.textSize ?: 100) / 100f, if (!bold || !own) 0 else if (com.glasslauncher.tv.data.OwnFont.variable(Faces.own!!)) 100 else 200) }
    // (Kept as one style while neither changes: a new one at every settings write would redraw all the writing.)
    val style = androidx.compose.runtime.remember(bold, face, base, fontRev) { base.copy(
            fontFamily = Faces.family(face, bold && !own),
            // The TV draws apps at 1080p and scales them up to 4K: Regular strokes go soft, Medium stays crisp.
            fontWeight = FontWeight.Medium,
            platformStyle = PlatformTextStyle(includeFontPadding = false),
            lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None),
        ) }
    CompositionLocalProvider(
        LocalTextStyle provides style,
        LocalTextLook provides look,
        content = content,
    )
}
