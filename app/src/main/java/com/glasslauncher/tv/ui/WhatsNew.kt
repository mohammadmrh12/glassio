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
    const val ID = 85

    class Page(val title: String, val points: List<String>, val where: String, val qr: String? = null)

    const val GITHUB = "https://github.com/mohammadmrh12/glassio"

    /** Where Glassio lives (a QR code to its GitHub page). */
    private val GITHUB_PAGE = Page("Glassio on GitHub", listOf(
        "Glassio is free and open source. Scan the code to see every version, report a problem or ask for a feature.",
        "A ⭐ on GitHub and sharing Glassio with friends keeps it going.",
    ), "github.com/mohammadmrh12/glassio", qr = GITHUB)

    // A welcome, what each version since Glassio 6 brought, the newest first (his ask, 2026-12-15), then GitHub. No support
    // page. A new release puts its own pages after the welcome.
    val PAGES = listOfNotNull(
        Page("Welcome to Glassio 6.3", listOf(
            "Everything new since Glassio 6, the newest first. Your setup stays as it is: each new thing is a choice.",
            // (The code of the look as every default has it: DefaultsTest.)
            "A new install now starts with a new look. The same here: Settings → Look, menu & widgets → Use a theme code → GL3-HM15R",
            "Something wrong? Settings → About → Report a problem.",
            "Press ▶ to see what's new.",
        ), "Settings → About → What's new"),
        // 6.3
        Page("Your photos on the screensaver", listOf(
            "The screensaver can show photos: your own, sent from your phone as many at a time as you like, a network folder, your favourites, or a collection.",
            "Upright photos are shown whole. ◀ ▶ change the photo, and holding OK makes it a favourite.",
        ), "Settings → Background & screensaver → Type → Photos"),
        if (com.glasslauncher.tv.data.Store.PLAY) null else Page("Badges for every title", listOf(
            "Under each title in the carousel: what its best source is (4K, Dolby Vision, REMUX, size, add-on), found by itself while the title shows.",
            "The Library's posters can carry them too, with the year, the genre and the critics' scores. Each badge on or off, in Glassio's seven looks or a pack people made for Nuvio.",
            "Under the year and genre, right above Play, or beside the platforms.",
        ), "Settings → Carousel → Source badges · Continue Watching & Library → Details on posters"),
        if (com.glasslauncher.tv.data.Store.PLAY) null else Page("The right source for your TV", listOf(
            "Glassio knows your screen and measures your internet: a source that is too heavy, one your service still has to download, or another episode's file comes last.",
            "What Play does is your choice: the title's page, the best source at once, what the app itself picks, or a list where you choose. Stremio and Stremio Origin play the one you choose.",
            "Any time: hold OK on Play → Sources.",
        ), "Settings → Accounts & profiles → Play and sources"),
        Page("Continue Watching from your apps", listOf(
            "An app that keeps its own list of what you are watching (Stremio Origin, Netflix and others) can be in the Library's Continue Watching, each by its own switch.",
            "OK on a card goes on in its app, right where you stopped.",
        ), "Settings → Continue Watching & Library → Sources"),
        Page("Set up with your phone", listOf(
            "Scan one code, and your phone shows every step of the setup: each gets its tick by itself as soon as the TV has it.",
            "Copy add-ons between Nuvio, Stremio and your profiles: you see what is new there and choose. Nothing there is changed or taken out.",
        ), "Menu → Manage from phone · Settings → Catalogs & add-ons → Copy add-ons"),
        Page("An account for each person", listOf(
            "Each profile signs in to its own Trakt, Simkl and Stremio: likes, lists and signing out stay with that person.",
            "The accounts you were signed in to stay with the main profile. In the others, sign in once.",
            "Keeping accounts in sync is safer: a list that comes back empty or half-read never removes your titles.",
        ), "Settings → Accounts & profiles"),
        // 6.2
        Page("More from Home Assistant", listOf(
            "New cards: a room (its lights, warmth, an open door), a player with its artwork, low batteries, and your scenes in a row.",
            "Alerts when a number goes above or below a limit, or a door stays open; a sound for each kind, its volume, quiet hours, and the alert read aloud.",
        ), "Widget store → Home Assistant · Settings → Smart home → Alerts and cards"),
        Page("Your font, your size", listOf(
            "Six fonts to choose from, or your own font from the TV's storage or sent from your phone.",
            "Text size makes all of Glassio's writing bigger or smaller, and Bold text works with your font too.",
        ), "Settings → Look, menu & widgets → Font"),
        if (com.glasslauncher.tv.data.Store.PLAY) null else Page("Get your apps", listOf(
            "Nuvio and its forks, Stremio, Stremio Origin, SmartTube, Electric Eel and TizenTube, installed and updated straight from their makers' pages.",
            "A Nuvio or Stremio app is signed in with your account in Glassio: no typing. Icon packs install from Change icon too.",
        ), "Settings → System → Get apps · Accounts & profiles"),
        Page("Also in Glassio 6.2", listOf(
            "A name or a line cut with dots slides by on the selected widget and Settings row.",
            "Stremio Origin can open your titles, and Recent apps shows the apps you used when none are open (#151).",
        ), "Settings → Accounts & profiles → Open titles in"),
        // 6.1
        Page("Your network folders", listOf(
            "Photos and videos straight from a folder on your NAS, PC or home server (WebDAV), or from Home Assistant's media library: nothing to copy to the TV.",
            "Their pictures as the background, their videos with your own videos for the background and the screensaver.",
        ), "Settings → Background & screensaver → Network folders"),
        Page("Buttons over your background", listOf(
            "A settings button and an arrow above the dock, over your photos, your videos and a wallpaper plugin's pictures, in your theme's look. Each one on or off.",
            "Hold OK on them to keep the photo among your favourites.",
        ), "Menu → Background · Settings → Background & screensaver"),
        Page("Also in Glassio 6.1", listOf(
            "A stronger shade gathers under the carousel's writing, in the picture's own colour if you like.",
            "Portrait doorbell cameras keep their shape, and any Nuvio fork opens your titles.",
            "Smoother slides: the glass does less work while the carousel moves.",
        ), "Settings → Carousel · Settings → Accounts & profiles → Open titles in"),
        // 6.0
        Page("Home Assistant", listOf(
            "Link it by scanning a code with your phone: nothing to type. Your lights, switches, thermostat, blinds and sensors become widgets, remote buttons and a Home page in the menu.",
            "A card on the TV when a door opens or someone is at home, and cards your automations send.",
            "The TV shows up in Home Assistant as a device, with a remote for it there, and what plays appears on your phone with Play, Pause and TV off.",
        ), "Settings → Smart home → Link Home Assistant"),
        Page("A remote on your phone", listOf(
            "A page from the TV itself: swipe to move, tap to select, volume, Play, Back, Home and power, for the whole TV.",
            "Tap the TV's name at the top to type on the TV with your phone's keyboard.",
        ), "Settings → Smart home → This TV in Home Assistant → Remote on your phone"),
        Page("The carousel, comfortable", listOf(
            "A second layout for the carousel: a larger logo, one line with the rating, year, age rating and length, the synopsis, the cast with their pictures and where to watch.",
            "Choose what it shows and where it stands, how dark the shades are, and find the carousel's choices in the menu's Background page.",
            "Wallpaper plugins made for Projectivy work here too, with Play, Library and Trailer buttons over a title's picture.",
        ), "Settings → Carousel → Layout · Settings → Background & screensaver → Wallpaper plugins"),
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
    // (The mouse stops here: the home screen shows behind it, and a click on it opened the dock's app under the tour.)
    androidx.compose.foundation.layout.BoxWithConstraints(Modifier.fillMaxSize().pointerBlock(), contentAlignment = Alignment.Center) {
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
