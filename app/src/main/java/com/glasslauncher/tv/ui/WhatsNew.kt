package com.glasslauncher.tv.ui

import androidx.compose.ui.draw.clipToBounds
import android.view.KeyEvent
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.glasslauncher.tv.GlassApp

/**
 * What's new: a short tour shown once after an update (never after a fresh install, where the setup explains
 * things), page by page: what each new thing does and where to switch it off or change it. Settings → About opens
 * it again. The remote goes to it while it shows (MainActivity hands it the keys), so the focus underneath stays
 * where it was.
 */
object WhatsNew {
    /** Bumped when the tour has new pages: everyone who updates sees it once. */
    const val ID = 79

    class Page(val title: String, val points: List<String>, val where: String, val qr: String? = null)

    const val GITHUB = "https://github.com/mohammadmrh12/glassio"

    /** Where Glassio lives (a QR code to its GitHub page). */
    private val GITHUB_PAGE = Page("Glassio on GitHub", listOf(
        "Glassio is free and open source. Scan the code to see every version, report a problem or ask for a feature.",
        "A ⭐ on GitHub and sharing Glassio with friends keeps it going.",
    ), "github.com/mohammadmrh12/glassio", qr = GITHUB)

    // Short (his ask): a welcome, what this version brought, one page of what else is in Glassio 5, then GitHub.
    // No support page and no pages of older versions: a new release replaces the middle pages with its own.
    val PAGES = listOfNotNull(
        Page("Welcome to Glassio 5", listOf(
            "What's new in this version, page by page. Your setup stays as it is: each new thing is a choice.",
            "Something wrong? Settings → About → Report a problem.",
            "Press ▶ to see what's new.",
        ), "Settings → About → What's new"),
        // (The GitHub build's own: Gemini's helpers, with the person's key.)
        if (com.glasslauncher.tv.data.Store.PLAY) null else Page("Ask Glassio", listOf(
            "Say what you want in your own words, typed or spoken: \"a smaller dock in red\", \"open Netflix\", \"sleep in 45 minutes\", \"where are the screensaver's videos?\"",
            "It changes settings, opens apps and screens, plays music, dims the lights and finds a film from a description. Then it says what it did, with Undo.",
            "It works with your own free Gemini key from Google. Without a key nothing is sent anywhere.",
        ), "Menu → Ask Glassio · Settings → Look, menu & widgets → Gemini key"),
        if (com.glasslauncher.tv.data.Store.PLAY) null else Page("More with your Gemini key", listOf(
            "Your own widget: describe it in a few words (\"the dollar in dinars\", \"films in cinemas\") and it is made for you.",
            "A song's lyrics translated under each line, in your language.",
            "Search by a description, a row of titles picked for you in the Library, and a series' story so far.",
        ), "Widgets → ✨ · Settings → Music & app rows → Lyrics · Continue Watching & Library"),
        Page("Clean, VPN and the menu", listOf(
            "Clean and speed up: clears every app's cache and closes what runs in the background, never what is playing.",
            "VPN on and off from the menu, with the country it puts you in.",
            "Add more, the menu's last row: every row of the menu and every line of its top, each on or off.",
            "New widgets: Wi-Fi, Bluetooth, VPN and Clean. Over your own background the widgets' row can stand above every app.",
        ), "Menu → Add more · Settings → System · Settings → Look, menu & widgets"),
        Page("Glass", listOf(
            "Blur on clear glass: Still and Dynamic Glass frosted as much as you like.",
            "Sheen: a soft light along the top of the dock and its icons, with any dock.",
            "Every icon can bend the picture at its own edges.",
        ), "Settings → Look, menu & widgets · Menu → Themes"),
        Page("Thirteen languages", listOf(
            "Italian, Japanese, Hindi and Malay are new, and the other languages were read through and corrected.",
            "Manage from phone is in your language too, right to left in Arabic and Persian.",
        ), "Settings → System → Language"),
        Page("Also in Glassio 5", listOf(
            "A board of widgets over the home screen, or as the home screen itself: clock, weather with a moving sky, calendar, now playing, a live camera, Hue rooms, TV info, notes, games and more.",
            "The dock as one row of icons standing on their own, with no dock behind them: square, round, wide, or the logo alone.",
            "Your whole look as one short code: read it off the TV, scan it, or copy it from Manage from phone.",
            "The TV goes to sleep after 15 minutes to 2 hours, whatever is on screen, with a note a minute before.",
        ), "Dock → Widgets · Settings → Dock & icons · Settings → Look, menu & widgets · Settings → System"),
        GITHUB_PAGE,
    )

    val open = mutableStateOf(false)
    val page = mutableIntStateOf(0)

    fun show() { page.intValue = 0; open.value = true }

    /** The remote while the tour shows (true = used). */
    fun onKey(app: GlassApp, code: Int, down: Boolean): Boolean {
        if (!open.value) return false
        if (code == KeyEvent.KEYCODE_HOME) return false
        if (!down) return true
        when (code) {
            // ▶ only turns the page: on the last one it does nothing, so the tour isn't closed by accident; OK closes it.
            KeyEvent.KEYCODE_DPAD_RIGHT -> if (page.intValue < PAGES.lastIndex) page.intValue++
            KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER -> if (page.intValue < PAGES.lastIndex) page.intValue++ else close(app)
            KeyEvent.KEYCODE_DPAD_LEFT -> if (page.intValue > 0) page.intValue--
            KeyEvent.KEYCODE_BACK -> close(app)
        }
        return true
    }

    fun close(app: GlassApp) { open.value = false; app.settings.tourSeen = ID }
}

@Composable
fun WhatsNewHost(app: GlassApp, s: Float, bottom: Float = 0f) {
    if (!WhatsNew.open.value) return
    val st = app.settings
    // Its own look whatever the theme (his ask): frosted glass on Glassio's lights, white writing.
    val light = false
    val ink = if (light) Color(0xFF111114) else Color.White
    // The home screen as it is behind it (no dimming: his ask); the window itself is Glassio's own lights (the setup's and the
    // profile chooser's): its glass reads those lights, not the page or the video behind, so it looks the same
    // over any background.
    androidx.compose.foundation.layout.BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
    val w = constraints.maxWidth; val h = constraints.maxHeight
    val env = androidx.compose.runtime.remember(w, h, st.blurRadius, st.glassTint, st.refraction) {
        val pic = orbsPicture(480, 270, bright = true).asImageBitmap()
        GlassEnv(pic, pic, pic, w, h, st.glassTint, st.refraction, blurDp = st.blurRadius * 0.45f, ignoreVideo = true)
    }
    val envRef = androidx.compose.runtime.rememberUpdatedState(env)
    androidx.compose.runtime.CompositionLocalProvider(LocalGlassEnv provides env, LocalGlassEnvRef provides envRef) {
    // In the middle of the screen, moved up only as far as it must to end above the dock ([bottom], the room the dock
    // takes, in dp): a page with more lines grew from the middle both ways and came down over the dock's icons.
    val room = with(androidx.compose.ui.platform.LocalDensity.current) { bottom.dp.roundToPx() }
    androidx.compose.ui.layout.Layout(modifier = Modifier.fillMaxSize(), content = {
        // Frosted glass over its own lights, the same with every theme (it reads nothing of the page behind).
        GlassPanel(Modifier.width((560 * s).dp), radius = (26 * s).dp, style = "liquid", darken = 0.08f) {
            Column(Modifier.fillMaxWidth().padding(horizontal = (30 * s).dp, vertical = (26 * s).dp)) {
                val i = WhatsNew.page.intValue
                AnimatedContent(i, transitionSpec = { fadeIn(tween(220)) togetherWith fadeOut(tween(160)) }, label = "tour") { n ->
                    val p = WhatsNew.PAGES[n]
                    Column {
                        Text(if (n == 0) "Glassio ${com.glasslauncher.tv.BuildConfig.VERSION_NAME}" else "${n + 1} / ${WhatsNew.PAGES.size}", color = ink.copy(alpha = 0.55f),
                            fontSize = (9 * s).sp, fontWeight = FontWeight.SemiBold, letterSpacing = (0.8f * s).sp)
                        Spacer(Modifier.height((4 * s).dp))
                        Text(p.title, color = ink, fontSize = (22 * s).sp, fontWeight = FontWeight.SemiBold)
                        Spacer(Modifier.height((14 * s).dp))
                        p.points.forEach { line ->
                            Row(Modifier.padding(bottom = (7 * s).dp)) {
                                Box(Modifier.padding(top = (6 * s).dp, end = (10 * s).dp).size((5 * s).dp).clip(CircleShape).background(ink.copy(alpha = 0.7f)))
                                // (Each line read in its own direction: Arabic words with English names in them came out of order.)
                                Text(line, color = ink.copy(alpha = 0.88f), fontSize = (11.5f * s).sp, lineHeight = (16 * s).sp,
                                    style = androidx.compose.material3.LocalTextStyle.current.copy(textDirection = androidx.compose.ui.text.style.TextDirection.Content))
                            }
                        }
                        p.qr?.let { url ->
                            val qr = androidx.compose.runtime.remember(url) { com.glasslauncher.tv.net.Net.qr(url, 360) }
                            Spacer(Modifier.height((4 * s).dp))
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                androidx.compose.foundation.Image(qr.asImageBitmap(), null,
                                    Modifier.size((120 * s).dp).clip(RoundedCornerShape((12 * s).dp)).background(Color.White).padding((6 * s).dp))
                                Spacer(Modifier.width((16 * s).dp))
                                Column {
                                    Text("Scan with your phone", color = ink.copy(alpha = 0.6f), fontSize = (10 * s).sp)
                                    Text(url.removePrefix("https://"), color = ink, fontSize = (13 * s).sp, fontWeight = FontWeight.SemiBold)
                                }
                            }
                        }
                        Spacer(Modifier.height((8 * s).dp))
                        Box(Modifier.fillMaxWidth().clip(RoundedCornerShape((12 * s).dp)).background(ink.copy(alpha = 0.08f))
                            .padding(horizontal = (12 * s).dp, vertical = (9 * s).dp)) {
                            Text(p.where, color = ink.copy(alpha = 0.75f), fontSize = (10 * s).sp, lineHeight = (14 * s).sp,
                                style = androidx.compose.material3.LocalTextStyle.current.copy(textDirection = androidx.compose.ui.text.style.TextDirection.Content))
                        }
                    }
                }
                Spacer(Modifier.height((18 * s).dp))
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    // (The dots take only the room the button leaves. Closer and smaller with many pages.)
                    val many = WhatsNew.PAGES.size > 20
                    Row(Modifier.weight(1f).clipToBounds(), horizontalArrangement = Arrangement.spacedBy(((if (many) 4 else 6) * s).dp)) {
                        WhatsNew.PAGES.indices.forEach { d ->
                            val dot = (if (many) 5 else 6) * s
                            Box(Modifier.size(if (d == i) (dot * 2.6f).dp else dot.dp, dot.dp).clip(CircleShape)
                                .background(ink.copy(alpha = if (d == i) 0.9f else 0.3f)))
                        }
                    }
                    Spacer(Modifier.width((10 * s).dp))
                    TourPill(if (i == WhatsNew.PAGES.lastIndex) "OK  Done" else "OK  Next  ▶", true, ink, light, s)
                }
            }
        }
    }) { ms, c ->
        val p = ms.first().measure(c.copy(minWidth = 0, minHeight = 0))
        val y = minOf((c.maxHeight - p.height) / 2, c.maxHeight - room - p.height).coerceAtLeast(0)
        layout(c.maxWidth, c.maxHeight) { p.place((c.maxWidth - p.width) / 2, y) }
    }
    }
    }
}

@Composable
private fun TourPill(text: String, on: Boolean, ink: Color, light: Boolean, s: Float) {
    Text(text, color = if (on) (if (light) Color.White else Color.Black) else ink.copy(alpha = 0.8f),
        fontSize = (10.5f * s).sp, fontWeight = FontWeight.SemiBold, maxLines = 1,
        modifier = Modifier.clip(RoundedCornerShape(50)).background(ink.copy(alpha = if (on) 0.92f else 0.12f))
            .padding(horizontal = (14 * s).dp, vertical = (6 * s).dp))
}
