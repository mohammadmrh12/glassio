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
    const val ID = 78

    /** [support]: the page ends with "Send a gift card" and "Done" instead of "Next". */
    class Page(val title: String, val points: List<String>, val where: String, val qr: String? = null, val support: Boolean = false)

    const val GITHUB = "https://github.com/mohammadmrh12/glassio"

    /** Where Glassio lives (a QR code to its GitHub page). */
    private val GITHUB_PAGE = Page("Glassio on GitHub", listOf(
        "Glassio is free and open source. Scan the code to see every version, report a problem or ask for a feature.",
        "A ⭐ on GitHub and sharing Glassio with friends keeps it going.",
    ), "github.com/mohammadmrh12/glassio", qr = GITHUB)

    /** Always the last page when this build can send support: a PSN gift card, typed and sent from here. */
    private val SUPPORT_PAGE get() = if (com.glasslauncher.tv.data.Store.PLAY) null else Page("Support Glassio", listOf(
        "Glassio is free, with no ads, made in my spare time.",
        "If you enjoy it, a PlayStation gift card (PSN, USA) helps a lot. Maybe for GTA VI 😉",
        "Press OK, type the code and press Send: it comes straight to me. Thank you!",
    ), "Also in Settings → About → PlayStation gift card", support = true)

    // A welcome first, then everything new since 4.0.0, newest last, then GitHub and support.
    val PAGES = listOfNotNull(
        Page("Welcome to Glassio 5", listOf(
            // (His ask: an apology for the many updates, and why.)
            "Sorry for so many updates lately. Each one is to make Glassio better to use, and to build for what comes next. Thank you for your patience.",
            "Everything new since Glassio 4.0, page by page, the newest first. Your setup stays as it is: each new thing is a choice.",
            "Something wrong? Settings → About → Report a problem.",
            "Press ▶ to see what's new.",
        ), "Settings → About → What's new"),
        // (New in 5.4.)
        Page("New in 5.4", listOf(
            "▼ on the screensaver can bring up your widgets over it: use them with the remote, play a game right there, OK on a camera shows them all.",
            "New widgets: Ping pong, Blocks, News and a Photo frame; the weather shows the next five days; ▶ past the dock's last app opens the board.",
            "Clearer widgets: bolder, larger writing with a light shadow; the board and the row each have their own size.",
            "▲ on the screensaver always opens the island, and Play there starts your music where it left off. Tablets can use Glassio by touch.",
        ), "Settings → Look, menu & widgets · Settings → Background & screensaver"),
        // (New in 5.3.)
        Page("Widgets everywhere", listOf(
            "Your widgets in a row above the dock when the Widgets icon is selected, with their own order: hold OK to move one, take it out or set it up; ＋ adds more.",
            "Two small widgets pinned at the top of the home screen (or chosen for you every few minutes), and the Widgets remote button shows them over any app or screensaver.",
            "New widgets: prayer times, football and other sports with live scores, stocks, and a verse, hadith or quote of the day.",
            "Live alerts for goals and prayer times, off until you turn them on: menu → Widgets.",
        ), "Menu → Widgets · Settings → Look, menu & widgets"),
        // (New in 5.2.)
        Page("Widgets", listOf(
            "A board of widgets over the home screen, or as the home screen itself: clock, weather with a moving sky, calendar, now playing, a live camera, Hue rooms, TV info, notes, games and more.",
            "Your own picture behind them from the phone, or a ready one; one look and colour for all of them.",
            "Glassio watches itself (Health) and offers a short report when something goes wrong; apps can open with an animation.",
        ), "Dock → Widgets · Settings → Look, menu & widgets → Widgets"),
        // (New in 5.1.)
        Page("New in 5.1", listOf(
            "Favourite photos: ♥ the photo on screen from the menu's Background page; Only favourites plays just them.",
            "Loop this video: hold OK on a video of the screensaver; it plays again and again until ◀ ▶.",
            "The menu's Background and Screensaver pages in order, with one Videos page for both; Settings → Background & screensaver in short pages.",
            "A profile's PIN can be asked only when changing to it, not every time the TV starts.",
        ), "Menu → Background · Settings → Background & screensaver"),
        // (New in 5.0.)
        Page("Floating icons", listOf(
            "The dock as one row of icons standing on their own, with no dock behind them: square, round, wide, or the logo alone.",
            "Their size and the room between them, plates in the theme's glass or plain, a sheen, a small move up or sideways.",
            "The selected icon deepens, gets an outline, or with Colour on focus a plate behind it.",
        ), "Settings → Dock & icons → Floating icons, no dock"),
        Page("One colour for the look", listOf(
            "One colour through all the glass, with any dock: from a list of 23, or the colour of the picture, title or video behind.",
            "Same colours everywhere decides whether the menus, the island and the buttons take it too, or only the dock.",
            "The large clock and the top bar can take it as well.",
        ), "Settings → Look, menu & widgets → Colour"),
        Page("Share your look", listOf(
            "Your whole look as one short code: read it off the TV, scan it, or copy it from Manage from phone.",
            "Type or paste someone else's code and your look becomes theirs. Only the look: never accounts or apps.",
        ), "Settings → Look, menu & widgets → Share this look"),
        Page("Clocks", listOf(
            "Clock style, one row for the screensaver and one for the background: the large clock, an analog one, Apple's or Netflix's small one, or none.",
            "The analog clock stands in the middle or at a side; on the screensaver it moves with each video.",
            "Tall digits for every look of the large clock, and it keeps clear of the music island.",
        ), "Menu → Screensaver / Background → Clock style"),
        Page("Sleep timer", listOf(
            "The TV goes to sleep after 15 minutes to 2 hours, whatever is on screen, with a note a minute before.",
            "Set it from the menu, from a remote button, or from Settings.",
        ), "Settings → System → Sleep timer"),
        Page("More in the menu", listOf(
            "Themes, Background and Screensaver in the menu have many more choices, and each change shows at once behind the menu.",
            "Photos: their source and subject. Videos: collections, Pixabay with your own free key, search words, Lock & release.",
            "The open music island shows the time, the date and the weather.",
        ), "Menu → Themes / Background / Screensaver"),
        // (New in 4.8.)
        Page("A PIN for a profile", listOf(
            "A profile can ask for its four-digit PIN: when the TV starts, when it wakes after a while, and when you change to that profile.",
            "A profile with a PIN in Nuvio uses that one, checked by Nuvio. Any other profile can get a PIN made here, kept on this TV only.",
            "Ask for the PIN → Automatic: this TV goes in without it.",
        ), "Settings → Accounts & profiles → PIN"),
        if (com.glasslauncher.tv.data.Store.PLAY) null else Page("Lyrics", listOf(
            "A song's words beside the player, in time with the song: the line being sung is bright and lights word by word.",
            "Over the video screensaver too, while a song plays.",
            "The lyrics button of the player and of the open island turns them on and off. Off until you turn it on: the song's name and artist go to the lyrics sources.",
        ), "Settings → Music & app rows → Lyrics"),
        Page("The music player", listOf(
            "The shuffle button has a second press: the song playing starts again each time it ends. A third press turns both off.",
            "It shows the shuffle you set in the music app itself.",
            "OK on a music app's card plays in that app, without opening it.",
        ), "Music icon in the dock · Settings → Music & app rows"),
        Page("Photos, the Apps folder, cameras", listOf(
            "Photos as your background: Windows Spotlight, museum paintings and Pexels photos are new sources.",
            "The Apps folder shows three whole rows and grows as you go down, like the dock. It opens and closes faster.",
            "Over a video background Glassio keeps its full frame rate. Changing profile starts Glassio once.",
            "A TV that can't play HEVC videos gets only the videos it can play. Home Assistant cameras fall back to their live picture, and Reolink cameras turn with the remote.",
        ), "Settings → Background & screensaver · Smart home"),
        // (New in 4.7.)
        Page("Continue Watching cards", listOf(
            "Over your own background, what you're watching as small glass cards right above the dock: the picture stays whole.",
            "An app with its own Continue watching row (Netflix, Stremio…) shows it as cards too while it is selected.",
            "Up from the dock goes to them, OK opens the title. Off by default.",
        ), "Settings → Background & screensaver → Continue Watching cards"),
        Page("Screensaver and clock", listOf(
            "One player starts on the home screen just before the TV's own screensaver, which stays for other apps; the TV still sleeps on time.",
            "Home over the TV's screensaver now takes you straight to Glassio.",
            "The large clock's Still Glass style looks like the lock screen: tall digits of thick glass under the date.",
            "A paused song leaves the music island and stays gone (Island → A paused song goes).",
        ), "Settings → Background & screensaver · Music & app rows → Island"),
        // (New in 4.5.)
        Page("A tidier menu", listOf(
            "Themes, Background and Screensaver show their choices across one row, each theme as a small sample of itself.",
            "Glass over the video and the video quality are in the menu too.",
            "Page behind the player: your own video or picture can stay behind the music player.",
        ), "Menu → Themes, Background, Screensaver · Settings → Music & app rows"),
        // (New in 4.4.)
        Page("Cameras", listOf(
            "Multi-view never goes past the screen: four cameras two by two, as big as the screen allows.",
            "The cameras page: your cameras over the whole screen; the arrows choose one, OK turns its sound on.",
            "Hold OK on a camera that turns (PTZ): move and zoom it with the remote.",
            "Every camera plays, also with a video behind it: the video waits and gives its decoder back.",
        ), "Settings → Smart home → Multi-view"),
        Page("Lighter", listOfNotNull(
            "Performance → Lite: the same look, lighter on memory and on the processor.",
            "Away in another app for a while, Glassio lets its pictures go and brings them back when you return.",
            if (com.glasslauncher.tv.data.Store.PLAY) null else "Unneeded apps: turn off the TV's apps that only send reports, show ads or install other apps (Settings → System).",
        ), "Settings → System → Performance"),
        Page("Profiles", listOf(
            "One Glassio per profile of your Nuvio account: its own look, dock, catalogs, Library and Continue Watching.",
            "Who is watching? at start or from the menu, with Nuvio's profile pictures and a greeting at the top of the menu.",
        ), "Settings → Accounts & profiles"),
        Page("Your streaming apps", listOf(
            "Catalogs for apps: with Netflix, Apple TV or Prime Video selected in the dock, the carousel shows that app's titles.",
            "Play opens the streaming app: the title's own page in Netflix, Apple TV, Prime Video or Disney+.",
            "Rows per service in the Library (On Netflix, On Apple TV…), for your country.",
        ), "Settings → Catalogs & add-ons"),
        Page("New Settings", listOf(
            "11 sections in groups, every setting in one place, long lists on their own pages.",
            "New: what this version added. Changed: every setting you changed, with Back to default.",
            "The search finds any setting, also inside those pages.",
        ), "Glassio settings"),
        Page("Search", listOfNotNull(
            "Find a film or a series and open it where it can be watched: your streaming apps, Nuvio or Stremio.",
            if (com.glasslauncher.tv.data.Store.PLAY) null else "YouTube videos and songs under the titles; a song plays while you stay in Glassio.",
            "Its icon is in the dock. Turn Search off in Settings if you don't want it.",
        ), "Settings → Continue Watching & Library → Search"),
        Page("Nine languages", listOf(
            "Every screen of Glassio in your language, changed at once.",
            "The translations were made by machine: tell us where the wording is wrong.",
        ), "Settings → System → Language"),
        Page("Jellyfin", listOf(
            "Connect your Jellyfin server with a code (Quick Connect), nothing to type.",
            "Its libraries in the carousel, what you are watching, your favourites in the Library, its titles first in the search.",
            "A title on your server opens on its page in the Jellyfin app.",
        ), "Settings → Accounts & profiles → Connect Jellyfin"),
        Page("Screensaver", listOfNotNull(
            "One player: the screensaver on the home screen itself. With the screensaver's videos as background it goes on with the same video, and you are back at once.",
            "Hold OK on a video: keep it, or never show it again.",
            if (com.glasslauncher.tv.data.Store.PLAY) "Pexels videos for the words you choose, with your own free key." else "Pexels videos, and YouTube videos and playlists among My videos, each one on or off.",
            "In the menu: Screensaver → Collections and One player.",
        ), "Settings → Background & screensaver"),
        Page("Remote buttons", listOf(
            "Each button can do three things: a press, a double press and a hold.",
            "New job: close the app in front and come back to Glassio.",
            "Buttons that send no key code (some remotes' Netflix button) can be given a job too.",
            "A TV inputs button: your inputs over any app.",
        ), "Settings → System → Remote buttons"),
        Page("Manage from phone", listOf(
            "Its QR code is in the menu and in Settings' search, ready to scan.",
            "The page stays on with one code for this TV: save it to your phone's home screen and it keeps working.",
            "Change the theme, language, screensaver and more from your phone.",
        ), "Menu → Manage from phone"),
        Page("And more", listOf(
            "The Library scrolls in one smooth movement, also with a button held down.",
            "Rows above the dock: an app's row sits right above the dock, so the clock stays in view.",
            "Report a problem from the TV or the phone, cleaned of anything private before it goes.",
            "Recommended for this TV: the right settings for a weaker TV in one press (Settings → System → Performance).",
            "With Nuvio connected, the settings button becomes your Nuvio profile's picture.",
        ), "Settings → About → Report a problem"),
        GITHUB_PAGE,
        SUPPORT_PAGE?.takeIf { com.glasslauncher.tv.data.Support.ready },
    )

    val open = mutableStateOf(false)
    val page = mutableIntStateOf(0)
    /** On a support page: 0 = Send a gift card, 1 = Done. */
    val choice = mutableIntStateOf(0)
    /** Set when "Send a gift card" is picked: the home screen opens the support window. */
    val support = mutableStateOf(false)

    fun show() { page.intValue = 0; choice.intValue = 0; open.value = true }

    /** The remote while the tour shows (true = used). */
    fun onKey(app: GlassApp, code: Int, down: Boolean): Boolean {
        if (!open.value) return false
        if (code == KeyEvent.KEYCODE_HOME) return false
        if (!down) return true
        val p = PAGES[page.intValue]
        when (code) {
            // ▶ only turns the page: on the last one it does nothing (or moves to Done on the support page), so the
            // tour isn't closed by accident; OK closes it.
            KeyEvent.KEYCODE_DPAD_RIGHT -> when {
                p.support && choice.intValue == 0 -> choice.intValue = 1
                page.intValue < PAGES.lastIndex -> { page.intValue++; choice.intValue = 0 }
            }
            KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER -> when {
                p.support && choice.intValue == 0 -> { close(app); support.value = true }
                page.intValue < PAGES.lastIndex -> { page.intValue++; choice.intValue = 0 }
                else -> close(app)
            }
            KeyEvent.KEYCODE_DPAD_LEFT -> when {
                p.support && choice.intValue == 1 -> choice.intValue = 0
                page.intValue > 0 -> { page.intValue--; choice.intValue = 0 }
            }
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
                                Text(line, color = ink.copy(alpha = 0.88f), fontSize = (11.5f * s).sp, lineHeight = (16 * s).sp)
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
                            Text(p.where, color = ink.copy(alpha = 0.75f), fontSize = (10 * s).sp, lineHeight = (14 * s).sp)
                        }
                    }
                }
                Spacer(Modifier.height((18 * s).dp))
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    // (The dots take only the room the buttons leave: with 28 pages they pushed the two buttons of the
                    // last page together, and Done was squeezed into one letter a line. Closer and smaller with many pages.)
                    val many = WhatsNew.PAGES.size > 20
                    Row(Modifier.weight(1f).clipToBounds(), horizontalArrangement = Arrangement.spacedBy(((if (many) 4 else 6) * s).dp)) {
                        WhatsNew.PAGES.indices.forEach { d ->
                            val dot = (if (many) 5 else 6) * s
                            Box(Modifier.size(if (d == i) (dot * 2.6f).dp else dot.dp, dot.dp).clip(CircleShape)
                                .background(ink.copy(alpha = if (d == i) 0.9f else 0.3f)))
                        }
                    }
                    Spacer(Modifier.width((10 * s).dp))
                    if (!com.glasslauncher.tv.data.Store.PLAY && WhatsNew.PAGES[i].support) {
                        val c = WhatsNew.choice.intValue
                        Row(horizontalArrangement = Arrangement.spacedBy((8 * s).dp)) {
                            TourPill("🎁  Send a gift card", c == 0, ink, light, s)
                            TourPill("Done", c == 1, ink, light, s)
                        }
                    } else TourPill(if (i == WhatsNew.PAGES.lastIndex) "OK  Done" else "OK  Next  ▶", true, ink, light, s)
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
