package com.glasslauncher.tv.ui

import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.layout.layout
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.ui.Alignment
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.key
import androidx.compose.foundation.focusable
import android.content.Context
import android.os.Handler
import android.os.Looper
import androidx.compose.foundation.background
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.launch

fun toast(ctx: Context, msg: String) {
    Handler(Looper.getMainLooper()).post { com.glasslauncher.tv.Notice.toast(ctx, com.glasslauncher.tv.data.I18n.tr(msg)) }
}

sealed interface DialogState
class TextEntry(val title: String, val initial: String, val hint: String,
    /** Where this key is got (a service's API page): shown as a QR code to open on the phone (his ask). */
    val getUrl: String? = null, val onDone: (String) -> Unit) : DialogState
class MenuDialog(val title: String, val options: List<Pair<String, () -> Unit>>) : DialogState
/** A list with a small picture next to each choice (pictures, videos, screensaver videos). */
class ThumbDialog(val title: String, val items: List<ThumbItem>) : DialogState
/** "Press the button you want": the next key (not the arrows, OK or Back) goes to [onKey]. */
class KeyCaptureDialog(val title: String, val onKey: (Int) -> Unit) : DialogState
class ThumbItem(val label: String, val sub: String, val thumb: Any?, val checked: Boolean = false, val onClick: () -> Unit)
/** A sign-in code with a QR code of the page to enter it on; closes by itself when [code] turns null. */
/** Put a list in order: OK picks a row up, ▲ ▼ carry it, OK puts it down. [onDone] gets the keys in the new order. */
class ReorderDialog(val title: String, val items: List<Pair<String, String>>, val onDone: (List<String>) -> Unit) : DialogState
class QrCodeDialog(val title: String, val url: String, val code: kotlinx.coroutines.flow.StateFlow<String?>, val note: String,
    /** Only the code as a picture, large (a long text such as a theme code: nothing to open, nothing to type). */
    val alone: Boolean = false,
    /** [code] is no code to type but what is happening now, in words (linking Home Assistant): shown as a line; the address isn't written out. */
    val progress: Boolean = false,
    /** Called when the window goes (closed by hand or by itself). */
    val onGone: (() -> Unit)? = null) : DialogState
/** The Wi-Fi widget's code for guests, large (OK on the widget): [text] is what a phone's camera reads; only the name is written out. */
class WifiQrDialog(val name: String, val text: String) : DialogState
/**
 * "Support me": a gift card code and an optional note in one window, sent from there. [clean] gives the code in its
 * proper form or null; [send] (blocking, called off the main thread) says whether it arrived.
 */
/** A list that stays open while its rows are pressed: each shows its value now ([value]) and changes it on OK. */
class PickRow(val label: String, val sub: String = "", val value: () -> String,
    /** A dot of this colour before the name (a list of colours). */
    val swatch: Color? = null,
    /** How the choice looks, on a dark plate at the row's end (the badges' looks): at most 15 dp tall. */
    val sample: (@Composable () -> Unit)? = null, val onClick: () -> Unit)
/** [style]: the menus' look (Settings → Menu & themes → Look), so it is the same glass as the dock's menus and the side menu. */
class PickDialog(val title: String, val note: String, val rows: List<PickRow>, val style: String = "liquid",
    /** [note] is something to read (Gemini's words): wider, larger and whole, not one faint line. */
    val reading: Boolean = false,
    /** Its glass on Glassio's own lights (frosted, white writing), whatever the theme and the page behind (Ask Glassio). */
    val lights: Boolean = false) : DialogState

/** One app's catalogs and what stands in the carousel's place for it (the dock's menu → Catalogs, and Settings → Catalogs). */
fun appCatalogsDialog(app: com.glasslauncher.tv.GlassApp, pkg: String, label: String): DialogState {
    val A = com.glasslauncher.tv.data.AppCatalogs
    val st = app.settings
    val all = app.catalogs.catalogs.value
    val hasRows = st.channelsOn && com.glasslauncher.tv.data.Channels.allFor(st, pkg).isNotEmpty()
    val modes = listOfNotNull("", if (hasRows) A.ROWS else null, A.CATALOGS, A.NONE)
    fun name(m: String) = when (m) { A.ROWS -> "Its rows"; A.CATALOGS -> "Its catalogs"; A.NONE -> "Nothing"
        else -> "Automatic · " + when (A.effective("", hasRows, A.keysFor(st, all, pkg).isNotEmpty())) { A.ROWS -> "rows"; A.CATALOGS -> "catalogs"; else -> "nothing" } }
    val rows = ArrayList<PickRow>()
    rows += PickRow("In the carousel's place", "", { name(A.stage(st, pkg)) }) {
        A.setStage(st, pkg, modes[(modes.indexOf(A.stage(st, pkg)).coerceAtLeast(0) + 1) % modes.size])
    }
    // The ticked ones on top, then the ones named after this app, then the rest as Settings → Catalogs lists them.
    // (The order is the one at opening: a row doesn't jump away from under the selection when it is ticked.)
    val ticked = A.keysFor(st, all, pkg).toSet()
    val mine = A.suggested(all, pkg).toSet()
    all.sortedBy { c -> if (c.key in ticked) 0 else if (c.key in mine) 1 else 2 }.forEach { c ->
        rows += PickRow(c.name, "${c.addonName} · ${c.type}", { if (c.key in A.keysFor(st, all, pkg)) "✓" else "" }) { A.toggle(st, all, pkg, c.key) }
    }
    return PickDialog("$label · Catalogs", if (all.isEmpty()) "No catalogs yet: add an add-on in Settings → Catalogs & add-ons" else "Shown while $label is selected in the dock",
        rows, st.menuStyle)
}

/** Whose rows an app shows in the carousel's place: its own, or another app's (the dock's menu → Rows from…). */
fun rowsFromDialog(app: com.glasslauncher.tv.GlassApp, pkg: String, label: String): DialogState {
    val C = com.glasslauncher.tv.data.Channels
    val st = app.settings
    val rows = ArrayList<PickRow>()
    rows += PickRow("Its own rows", if (C.all.value.none { it.pkg == pkg }) "It has none now" else "", { if (C.sourceOf(st, pkg) == pkg) "✓" else "" }) { C.setSource(st, pkg, pkg) }
    C.apps().filter { it != pkg }.forEach { other ->
        val name = runCatching { app.packageManager.getApplicationLabel(app.packageManager.getApplicationInfo(other, 0)).toString() }.getOrDefault(other)
        val n = C.all.value.count { it.pkg == other }
        rows += PickRow(name, if (n == 1) "1 row" else "$n rows", { if (C.sourceOf(st, pkg) == other) "✓" else "" }) { C.setSource(st, pkg, other) }
    }
    return PickDialog("$label · Rows from", "Shown while $label is selected in the dock", rows, st.menuStyle)
}

/** A menu of choices on the menus' glass: a choice closes it and acts. The choice named [ticked] shows a tick. */
internal fun glassMenu(title: String, note: String, opts: List<Pair<String, () -> Unit>>, style: String, ticked: String = "", close: () -> Unit) =
    PickDialog(title, note, opts.map { (label, act) -> PickRow(label, "", { if (label == ticked) "✓" else "" }) { close(); act() } }, style)

/** Blocking. What is known of a title for sure (year, genres, length, age rating, cast, the scores read from their own services), for Gemini to build on. */
private fun knownOf(app: com.glasslauncher.tv.GlassApp, item: com.glasslauncher.tv.data.HeroItem): String {
    val TX = com.glasslauncher.tv.data.TitleExtras
    runCatching { TX.loadCard(app, item, SCORES.keys.toList(), SCORES.size) }
    val x = runCatching { TX.load(app, item) }.getOrNull(); val c = TX.cardOf(item)
    return listOfNotNull(item.year.ifBlank { c?.year.orEmpty() }.takeIf { it.isNotBlank() }?.let { "year " + it },
        item.genres.ifEmpty { x?.genres.orEmpty() }.takeIf { it.isNotEmpty() }?.let { "genres " + it.joinToString(", ") },
        x?.takeIf { it.seasons > 0 }?.let { it.seasons.toString() + " seasons" }, x?.takeIf { it.minutes > 0 }?.let { it.minutes.toString() + " minutes" },
        x?.cert?.takeIf { it.isNotBlank() }?.let { "certificate " + it }, x?.cast?.takeIf { it.isNotEmpty() }?.let { l -> "cast " + l.joinToString(", ") { it.name } },
        x?.score?.takeIf { it.isNotBlank() }?.let { "TMDB " + it },
        c?.scores?.filterValues { it.isNotBlank() }?.takeIf { it.isNotEmpty() }?.let { m -> m.entries.joinToString(", ") { (SCORES[it.key] ?: it.key) + " " + it.value } }).joinToString("; ")
}

/**
 * A title's *About this movie / series ✦* row (Gemini: GitHub build, a key; else null), for any list of a title: what it is, who
 * made it and is in it, and what the critics gave it (his ask). What Glassio knows for sure goes with the question.
 */
internal fun aboutTitle(app: com.glasslauncher.tv.GlassApp, item: com.glasslauncher.tv.data.HeroItem, show: (DialogState?) -> Unit): Pair<String, () -> Unit>? =
    if (!AskUi.available(app)) null else (if (item.type == "series") "About this series  ✦" else "About this movie  ✦") to {
        AskUi.answer(app, item.name, show) { com.glasslauncher.tv.data.AiMore.about(app.settings, item.name, item.year, item.type == "series", knownOf(app, app.catalogs.enrichedItems.value[item.key] ?: item)) } }

/**
 * Watched: the person's own mark on a title, kept in this profile (pressed again, it comes off), and told to the accounts signed in
 * (Seen, `watchedEverywhere`): taken off, only what the mark added there goes.
 * Marking one in progress also takes it out of Continue Watching, as its card's Remove does (his decision); taking the mark off
 * brings nothing back.
 */
internal fun markWatched(app: com.glasslauncher.tv.GlassApp, ctx: Context, item: com.glasslauncher.tv.data.HeroItem, on: Boolean) {
    val st = app.settings
    st.setWatched(item.key, on); st.setWatchedName(item, on)
    val main = android.os.Handler(android.os.Looper.getMainLooper())
    com.glasslauncher.tv.data.Bg.io("glass-watched") {
        // (The search's titles carry TMDB's number, the lists and the accounts know them by IMDb's.)
        val real = runCatching { com.glasslauncher.tv.data.Search.resolve(app.http, st, item) }.getOrNull() ?: return@io
        main.post {
            if (real.key != item.key) { if (st.watched(item.key) != on) return@post; st.setWatched(item.key, false); st.setWatched(real.key, on) }
            if (st.watchedEverywhere || !on) com.glasslauncher.tv.data.Seen.tell(app, real, on) { ok, failed ->
                val I = com.glasslauncher.tv.data.I18n
                val words = listOfNotNull(ok.takeIf { it.isNotEmpty() }?.let { I.say(if (on) "Watched on {n}" else "Taken back on {n}", it.joinToString(", ")) },
                    failed.takeIf { it.isNotEmpty() }?.let { I.say("{n} didn't take it", it.joinToString(", ")) })
                if (words.isNotEmpty()) main.post { toast(app, words.joinToString(" · ")) } }
        }
    }
    if (on) {
        com.glasslauncher.tv.data.Channels.inProgress(st).filter { it.item.key == item.key }.forEach { com.glasslauncher.tv.data.Channels.takeOff(st, it) }
        if (app.cw.items.value.any { it.key == item.key }) app.cw.remove(item.key)
    }
    toast(ctx, (if (on) "Watched" else "Watched mark removed") + " · ${item.name}")
}

/**
 * A title's menu, the same wherever a title stands (the Library's posters and cards, the carousel's three dots): the apps it opens
 * in, its sources, trailer, Gemini's rows, Remove / Save. [show] puts a window up where the caller shows its own (null closes it);
 * [remove] is given where the title can be taken out of the list it stands in; [trailer] plays it the caller's way.
 */
internal fun titleMenu(app: com.glasslauncher.tv.GlassApp, ctx: Context, item: com.glasslauncher.tv.data.HeroItem, show: (DialogState?) -> Unit,
                       remove: (() -> Unit)? = null, trailer: (() -> Unit)? = null): DialogState {
    val NuvioLaunch = com.glasslauncher.tv.data.NuvioLaunch
    val opts = mutableListOf<Pair<String, () -> Unit>>()
    // (A title only its own app knows has no number another one could open it by.)
    if (item.id.isNotBlank()) NuvioLaunch.installedTargets(ctx).forEach { (t, n) -> opts += com.glasslauncher.tv.data.I18n.say("Open in {n}", n) to { NuvioLaunch.openIn(ctx, t, item) } }
    val enriched = app.catalogs.enrichedItems.value[item.key] ?: item
    NuvioLaunch.platformApp(ctx, enriched.platform)?.let { pkg ->
        val label = runCatching { ctx.packageManager.getApplicationLabel(ctx.packageManager.getApplicationInfo(pkg, 0)).toString() }.getOrDefault(enriched.platform)
        // The title's own page there when its link is known or found; the app's home page otherwise.
        opts += com.glasslauncher.tv.data.I18n.say("Open in {n}", label) to { com.glasslauncher.tv.data.PlatformLinks.openOr(ctx, app.settings, enriched) { NuvioLaunch.openApp(ctx, pkg) } }
    }
    // Its sources, to choose one by hand (Stremio or Stremio Origin plays it).
    if (com.glasslauncher.tv.data.BestSource.canChoose(ctx)) com.glasslauncher.tv.data.Search.startId(item)?.let { id -> opts += "Sources" to { show(SourcesDialog(item, id)) } }
    // Its trailer (the Library: over the whole screen; the carousel: in its own player).
    if (trailer != null && !com.glasslauncher.tv.data.Store.PLAY && item.id.startsWith("tt")) opts += "Trailer" to trailer
    // Gemini (GitHub build, a key): what happened before the episode in progress, and why a pick was picked.
    if (AskUi.available(app) && item.type == "series" && item.sub.contains("E"))
        opts += "Previously on  ✦" to { AskUi.answer(app, item.name + " · " + item.sub, show) {
            com.glasslauncher.tv.data.AiMore.recap(app.settings, item.name, item.year, item.sub) } }
    aboutTitle(app, item, show)?.let { opts += it }
    if (item.overview.isNotBlank() && AskUi.available(app) && item.key in AskUi.picked)
        opts += "Why this one  ✦" to { show(AskUi.say(item.name, item.overview, app.settings.menuStyle, show)) }
    val seen = app.settings.watched(item)
    opts += "Watched" to { markWatched(app, ctx, item, !seen) }
    // A title of a platform row isn't in the Library yet: it can be saved from here.
    if (remove != null) opts += "Remove" to remove
    else if (!app.library.has(item.key)) opts += "Save to the Library" to { app.library.toggle(item); toast(ctx, "Saved · ${item.name}") }
    // On the menus' own glass, which reads the posters behind it (his ask; it was the plain grey window).
    return glassMenu(item.name, listOf(item.year, com.glasslauncher.tv.data.I18n.tr(if (item.type == "series") "Series" else "Film")).filter { it.isNotBlank() }.joinToString("  ·  "), opts, app.settings.menuStyle, if (seen) "Watched" else "") { show(null) }
}

/** A problem report before it goes: what will be sent, Send, and a QR code for the phone when it can't be sent from here. */
class ReportDialog(val data: com.glasslauncher.tv.data.Report.Data, val title: String = "Report a problem",
    /** A problem Glassio found itself: *Always* (send such reports by themselves) and *Never* beside Send. */
    val always: (() -> Unit)? = null, val never: (() -> Unit)? = null,
    val send: (com.glasslauncher.tv.data.Report.Data) -> com.glasslauncher.tv.data.Report.Sent) : DialogState
/**
 * What a right is used for, read before it is asked for (Google Play: the accessibility service needs the person's
 * agreement first). [onAgree] runs on the first button; the second, or Back, changes nothing.
 */
/** Ask Glassio (or Describe a look): one window where the words are typed and the answer comes under them. */
class AskDialog(val lookOnly: Boolean, val initial: String = "", val auto: Boolean = false) : DialogState
class ConsentDialog(val title: String, val text: String, val agree: String, val onAgree: () -> Unit) : DialogState
class SupportDialog(val clean: (String) -> String?, val send: (String, String) -> Boolean) : DialogState

@Composable
fun DialogHost(state: DialogState?, onDismiss: () -> Unit) {
    // The screensaver on the home screen: pop-ups wait (they are windows above it, and stayed over the video).
    // (One condition around it all, never an early return: the board draws its head right after this.)
    if (state != null && com.glasslauncher.tv.saver.HomeSaver.state.value == 0) {
    // (A list of pictures is the same window when its pictures arrive (a new ThumbDialog with the same title): made
    // anew, its selection went back to the first row while the person was on another, and OK chose that one (#22).)
    androidx.compose.runtime.key(if (state is ThumbDialog) "thumbs:" + state.title else state) { OverSettings {
        when (state) {
            is TextEntry -> TextEntryDialog(state, onDismiss)
            is MenuDialog -> MenuDialogView(state, onDismiss)
            is ConsentDialog -> ConsentDialogView(state, onDismiss)
            is QrCodeDialog -> QrCodeDialogView(state, onDismiss)
            is WifiQrDialog -> WifiQrDialogView(state, onDismiss)
            is ThumbDialog -> ThumbDialogView(state, onDismiss)
            is ReorderDialog -> ReorderDialogView(state, onDismiss)
            is KeyCaptureDialog -> KeyCaptureView(state, onDismiss)
            is SupportDialog -> if (!com.glasslauncher.tv.data.Store.PLAY) SupportDialogView(state, onDismiss)
            is ReportDialog -> ReportDialogView(state, onDismiss)
            is PickDialog -> PickDialogView(state, onDismiss)
            is AskDialog -> if (!com.glasslauncher.tv.data.Store.PLAY) AskDialogView(state, onDismiss)
            is StoreDialog -> if (!com.glasslauncher.tv.data.Store.PLAY) StoreDialogView(onDismiss)
            is SourcesDialog -> if (!com.glasslauncher.tv.data.Store.PLAY) SourcesSheet(state, onDismiss)
        }
    } }
    }
}

@Composable
private fun DialogSurface(width: Int = 420, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    // A lighter window on a screen that is dimmed less (his ask, 2026-11-21): near-black on the system's own dim
    // (0.6) it read as a black box over Settings and the setup.
    val dv = androidx.compose.ui.platform.LocalView.current
    LaunchedEffect(Unit) { (dv.parent as? androidx.compose.ui.window.DialogWindowProvider)?.window?.setDimAmount(0.28f) }
    Column(
        modifier.width(width.dp).clip(RoundedCornerShape(16.dp)).background(Color(0xEB3A3A46))
            .border(0.8.dp, Color.White.copy(alpha = 0.3f), RoundedCornerShape(16.dp)).padding(14.dp),
    ) { content() }
}

@Composable
private fun ConsentDialogView(d: ConsentDialog, onDismiss: () -> Unit) {
    val fr = remember { FocusRequester() }
    GlassDialog(onDismissRequest = onDismiss) {
        DialogSurface(width = 520) {
            Text(d.title, color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(start = 4.dp, bottom = 8.dp))
            Text(d.text, color = Color.White.copy(alpha = 0.82f), fontSize = 12.5.sp, lineHeight = 18.sp, modifier = Modifier.padding(start = 4.dp, end = 4.dp, bottom = 12.dp))
            // "Not now" is where the selection starts: agreeing is a choice, never a slip of the OK button.
            DialogButton("Not now", Modifier.fillMaxWidth().padding(bottom = 3.dp).focusRequester(fr)) { onDismiss() }
            DialogButton(d.agree, Modifier.fillMaxWidth()) { onDismiss(); d.onAgree() }
        }
        LaunchedEffect(Unit) { runCatching { fr.requestFocus() } }
    }
}

/** The play build's words about the accessibility service (shown before the TV's Accessibility settings open). */
const val A11Y_TITLE = "Glassio uses the AccessibilityService API"
const val A11Y_TEXT = "Glassio uses Android's Accessibility API for two things: to notice the buttons of your remote, and to know which app is in front (its name only). " +
    "That is how the Home button opens Glassio instead of the TV's own home screen, the remote buttons you choose do what you set, Recent apps lists the apps you used, " +
    "Glassio comes back when you leave an app it opened, it waits while the TV asks you to allow USB debugging, and a camera, the doorbell, your widgets or an alert can show over another app.\n\n" +
    "The service does not read what is on the screen, does not read what you type, and collects or shares nothing: what it notices stays on this TV. " +
    "It only works after you turn it on yourself in the TV's Accessibility settings, and you can turn it off there at any time."

@Composable
private fun DialogButton(text: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    Text(
        text, color = if (focused) Color.Black else Color.White, fontSize = 13.sp,
        fontWeight = if (focused) FontWeight.SemiBold else FontWeight.Normal,
        modifier = modifier.clip(RoundedCornerShape(9.dp))
            .background(if (focused) Color.White.copy(alpha = 0.92f) else Color.White.copy(alpha = 0.06f))
            .onFocusChanged { focused = it.isFocused }
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 7.dp),
    )
}

// (Closed first, then the answer: a window the answer opens (a name after an address, a password after an email) was
// closed with this one, and nothing was saved, #158.)
@Composable
private fun TextEntryDialog(d: TextEntry, onDismiss: () -> Unit) {
    val st = (androidx.compose.ui.platform.LocalContext.current.applicationContext as com.glasslauncher.tv.GlassApp).settings
    var text by remember { mutableStateOf(d.initial) }
    val fr = remember { FocusRequester() }
    // Opened with a mouse's click: Glassio's keyboard (the TV's takes only the remote). Back hides it (the field keeps
    // the words; OK or a click on it brings it again), a second Back closes the window as before.
    var glass by remember { mutableStateOf(st.mouseKeyboard && Touch.justClicked()) }
    var kbUp by remember { mutableStateOf(true) }
    val fieldFocus = remember { booleanArrayOf(false) }
    var chosenTv by remember { mutableStateOf(false) }
    val kbTarget = remember { GlassKeys.Target(text = { text }, set = { text = it }, action = "Save",
        onAction = { onDismiss(); d.onDone(text) }, onClose = { kbUp = false }, onTv = { chosenTv = true; glass = false }) }
    GlassKeys.MouseBrings(!glass && !chosenTv && st.mouseKeyboard) { glass = true; kbUp = true }
    GlassDialog(onDismissRequest = onDismiss) {
        // (Glassio's keyboard is at the bottom of the screen: the window goes up to the top while it shows.)
        val dv = androidx.compose.ui.platform.LocalView.current
        val high = glass && kbUp
        LaunchedEffect(high) { (dv.parent as? androidx.compose.ui.window.DialogWindowProvider)?.window?.let { w ->
            w.setGravity(if (high) android.view.Gravity.TOP or android.view.Gravity.CENTER_HORIZONTAL else android.view.Gravity.CENTER)
            w.attributes = w.attributes.apply { y = if (high) (24 * dv.resources.displayMetrics.density).toInt() else 0 } } }
        if (high) GlassKeys.Board(kbTarget)
        DialogSurface {
            Text(d.title, color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.Medium)
            Spacer(Modifier.height(4.dp))
            Text(d.hint, color = Color.White.copy(alpha = 0.6f), fontSize = 11.sp)
            // Where to get this key: a QR code that opens the service's page for it on the phone.
            d.getUrl?.let { u ->
                val qr = remember(u) { runCatching { com.glasslauncher.tv.net.Net.qr(u, 240).asImageBitmap() }.getOrNull() }
                if (qr != null) {
                    Spacer(Modifier.height(10.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        androidx.compose.foundation.Image(qr, null, Modifier.size(86.dp).clip(RoundedCornerShape(8.dp)).background(Color.White).padding(4.dp))
                        Spacer(Modifier.width(12.dp))
                        Column {
                            Text("Get the key", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                            Text("Scan with your phone: it opens the page where the key is made", color = Color.White.copy(alpha = 0.6f), fontSize = 10.5f.sp)
                            Plain(u.removePrefix("https://").removePrefix("www."), color = Color.White.copy(alpha = 0.45f), fontSize = 10.sp, maxLines = 1)
                        }
                    }
                }
            }
            Spacer(Modifier.height(10.dp))
            if (glass) androidx.compose.foundation.layout.Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp))
                .background(Color.White.copy(alpha = if (kbUp) 0.16f else 0.10f))
                .border(1.dp, if (kbUp) Color.White.copy(alpha = 0.6f) else Color.Transparent, RoundedCornerShape(12.dp))
                .focusRequester(fr)
                // (The selection gone to Save or Cancel: the keyboard goes too, as in the other three places; it stayed up
                // and took no keys there: a reviewer's find.)
                .onFocusChanged { val was = fieldFocus[0]; fieldFocus[0] = it.isFocused; if (was && !it.isFocused) kbUp = false }
                .onPreviewKeyEvent { ev ->
                    when {
                        kbUp -> GlassKeys.key(ev, kbTarget, st)
                        // (Hidden: OK brings it again; the arrows and Back go on as in any window; a real keyboard still types.)
                        ev.isSelect -> { if (ev.type == androidx.compose.ui.input.key.KeyEventType.KeyUp) kbUp = true; true }
                        ev.key == androidx.compose.ui.input.key.Key.Back || ev.key == androidx.compose.ui.input.key.Key.DirectionUp || ev.key == androidx.compose.ui.input.key.Key.DirectionDown ||
                            ev.key == androidx.compose.ui.input.key.Key.DirectionLeft || ev.key == androidx.compose.ui.input.key.Key.DirectionRight -> false
                        else -> GlassKeys.key(ev, kbTarget, st)
                    }
                }
                .then(Modifier.pointerInput(Unit) { detectTapGestures(onTap = { kbUp = true }) })
                .focusable().padding(10.dp)) { TypedText(text, Color.White, 14.sp, Modifier.fillMaxWidth()) }
            else BasicTextField(
                value = text, onValueChange = { text = it }, singleLine = true,
                textStyle = androidx.compose.material3.LocalTextStyle.current.merge(TextStyle(color = Color.White, fontSize = grown(14.sp))), cursorBrush = SolidColor(Color.White),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { onDismiss(); d.onDone(text) }),
                modifier = with(GlassKeys) { Modifier.mouseTakes({ !glass && st.mouseKeyboard }) { glass = true; kbUp = true } }
                    .fillMaxWidth().clip(RoundedCornerShape(12.dp))
                    .background(Color.White.copy(alpha = 0.10f)).padding(10.dp).focusRequester(fr),
            )
            Spacer(Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                DialogButton("Save") { onDismiss(); d.onDone(text) }
                DialogButton("Cancel", onClick = onDismiss)
            }
        }
    }
    LaunchedEffect(glass) { runCatching { fr.requestFocus() } }
}

@Composable
private fun MenuDialogView(d: MenuDialog, onDismiss: () -> Unit) {
    val fr = remember { FocusRequester() }
    // The menu opens while OK is still held (long press). Ignore that OK until it is released
    // and pressed again, otherwise the release would trigger the first option.
    var armed by remember { mutableStateOf(false) }
    GlassDialog(onDismissRequest = onDismiss) {
        DialogSurface(
            width = if (d.options.any { it.first.length > 30 }) 400 else 230,
            modifier = Modifier.onPreviewKeyEvent { ev ->
                if (!ev.isSelect || armed) false
                else if (ev.type == KeyEventType.KeyDown && ev.nativeKeyEvent.repeatCount == 0) { armed = true; false }
                else true
            },
        ) {
            Text(d.title, color = Color.White.copy(alpha = 0.75f), fontSize = 12.sp, fontWeight = FontWeight.Medium,
                maxLines = 1, modifier = Modifier.padding(start = 4.dp, bottom = 8.dp))
            // Long lists (Home Assistant sensors, cameras…) scroll with the focus instead of running off the screen.
            Column(Modifier.wholeRows(380.dp, d.options.size).verticalScroll(rememberScrollState())) {
                d.options.forEachIndexed { i, (label, action) ->
                    DialogButton(label, Modifier.fillMaxWidth().padding(bottom = 3.dp).let { if (i == 0) it.focusRequester(fr) else it }) { onDismiss(); action() }
                }
            }
        }
    }
    LaunchedEffect(Unit) { runCatching { fr.requestFocus() } }
}

@Composable
private fun KeyCaptureView(d: KeyCaptureDialog, onDismiss: () -> Unit) {
    val fr = remember { FocusRequester() }
    var hint by remember { mutableStateOf("Press the button on the remote you want to use (Back cancels)") }
    // The OK that opened this is still being released: ignored.
    var armed by remember { mutableStateOf(false) }
    GlassDialog(onDismissRequest = onDismiss) {
        DialogSurface(width = 330, modifier = Modifier.focusRequester(fr).onPreviewKeyEvent { ev ->
            val code = com.glasslauncher.tv.KeyHub.idOf(ev.nativeKeyEvent)
            // (A key that reached this window is no raw button: without the Home button service it never passes
            // KeyHub, and an arrow pressed here was learnt as one.)
            com.glasslauncher.tv.KeyHub.captureKeyAt = android.os.SystemClock.uptimeMillis()
            if (ev.type != KeyEventType.KeyDown) return@onPreviewKeyEvent true
            // (A button with neither a key code nor a scan code can't be told from any other: left alone.)
            if (code == 0) { hint = "This button sends nothing Glassio can tell apart: pick another button"; return@onPreviewKeyEvent true }
            when (code) {
                android.view.KeyEvent.KEYCODE_BACK -> onDismiss()
                android.view.KeyEvent.KEYCODE_DPAD_CENTER, android.view.KeyEvent.KEYCODE_ENTER, android.view.KeyEvent.KEYCODE_DPAD_UP,
                android.view.KeyEvent.KEYCODE_DPAD_DOWN, android.view.KeyEvent.KEYCODE_DPAD_LEFT, android.view.KeyEvent.KEYCODE_DPAD_RIGHT ->
                    if (armed) hint = "The arrows and OK move around Glassio: pick another button" else armed = true
                else -> { onDismiss(); d.onKey(code) }
            }
            true
        }.tapFocusable()) {
            Text(d.title, color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Medium, modifier = Modifier.padding(start = 4.dp))
            Text(hint, color = Color.White.copy(alpha = 0.6f), fontSize = 11.sp, modifier = Modifier.padding(start = 4.dp, top = 6.dp, bottom = 4.dp))
        }
    }
    LaunchedEffect(Unit) { kotlinx.coroutines.delay(400); armed = true; runCatching { fr.requestFocus() } }
    // Buttons the system keeps from apps (YouTube, Netflix, the star…) are caught by the Home button service.
    // (And what the TV itself sees of the remote meanwhile, in the log: for a button that never arrives here, #45.)
    val probeCtx = androidx.compose.ui.platform.LocalContext.current
    LaunchedEffect(Unit) { com.glasslauncher.tv.data.KeyProbe.start(probeCtx) }
    androidx.compose.runtime.DisposableEffect(Unit) {
        com.glasslauncher.tv.KeyHub.capture = { code -> onDismiss(); d.onKey(code) }
        onDispose { com.glasslauncher.tv.KeyHub.capture = null }
    }
}

/** A remote button's name for Settings ("Red", "Play/Pause"…). */
fun keyName(code: Int): String = when (code) {
    0 -> "Not set"
    // (A button the TV keeps for itself, read through TV access: see RawKeys.)
    in Int.MIN_VALUE..-com.glasslauncher.tv.data.RawKeys.BASE -> com.glasslauncher.tv.data.I18n.say("Button {n}", "%06X".format(com.glasslauncher.tv.data.RawKeys.usageOf(code)))
    // (A button known by its scan code only: see KeyHub.idOf.)
    in Int.MIN_VALUE..-1 -> com.glasslauncher.tv.data.I18n.say("Button {n}", "${-code}")
    else -> android.view.KeyEvent.keyCodeToString(code).removePrefix("KEYCODE_").split('_')
        .joinToString(" ") { w -> w.lowercase().replaceFirstChar { it.uppercase() } }
}

@Composable
private fun ReorderDialogView(d: ReorderDialog, onDismiss: () -> Unit) {
    val order = remember { androidx.compose.runtime.mutableStateListOf<String>().apply { addAll(d.items.map { it.first }) } }
    val names = remember { d.items.toMap() }
    var held by remember { mutableStateOf<String?>(null) }
    val frs = remember { HashMap<String, FocusRequester>() }
    // (The rows scroll, and the one carried stays in view: with 15 menu items the list ran off the screen and the item
    // moved down went out of sight, his video.)
    val views = remember { HashMap<String, androidx.compose.foundation.relocation.BringIntoViewRequester>() }
    var armed by remember { mutableStateOf(false) }
    GlassDialog(onDismissRequest = { d.onDone(order.toList()); onDismiss() }) {
        DialogSurface(width = 300) {
            Text(d.title, color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Medium, modifier = Modifier.padding(start = 4.dp))
            Text(if (held == null) "OK picks a row up · Back saves" else "▲ ▼ move it · OK puts it down", color = Color.White.copy(alpha = 0.55f), fontSize = 10.5f.sp,
                modifier = Modifier.padding(start = 4.dp, top = 2.dp, bottom = 10.dp))
            Column(Modifier.wholeRows(380.dp, order.size).verticalScroll(rememberScrollState())) {
            order.forEachIndexed { i, k ->
                val fr = frs.requester(k)
                var f by remember { mutableStateOf(false) }
                val lifted = held == k
                val view = remember(k) { views.getOrPut(k) { androidx.compose.foundation.relocation.BringIntoViewRequester() } }
                Row(
                    Modifier.fillMaxWidth().padding(bottom = 3.dp).bringIntoViewRequester(view).focusRequester(fr).onFocusChanged { f = it.isFocused }
                        .clip(RoundedCornerShape(9.dp))
                        .background(when { lifted -> editAccent(); f -> Color.White.copy(alpha = 0.92f); else -> Color.White.copy(alpha = 0.06f) })
                        .onPreviewKeyEvent { ev ->
                            if (ev.isSelect) {
                                if (ev.type == KeyEventType.KeyDown) armed = true
                                else if (armed) { held = if (held == k) null else k }
                                return@onPreviewKeyEvent true
                            }
                            if (held == k && ev.type == KeyEventType.KeyDown && (ev.key == Key.DirectionUp || ev.key == Key.DirectionDown)) {
                                val j = (i + if (ev.key == Key.DirectionUp) -1 else 1).coerceIn(0, order.lastIndex)
                                if (j != i) { order.removeAt(i); order.add(j, k) }
                                true
                            } else false
                        }
                        .tapFocusable()
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("${i + 1}", color = (if (f && !lifted) Color.Black else Color.White).copy(alpha = 0.5f), fontSize = 12.sp, modifier = Modifier.width(22.dp))
                    Text(names[k] ?: k, color = if (f && !lifted) Color.Black else Color.White, fontSize = 13.sp, modifier = Modifier.weight(1f))
                    if (lifted) Text("↕", color = Color.White, fontSize = 13.sp)
                }
            }
            }
        }
    }
    // The row that's carried keeps the focus as it moves, and stays in view.
    LaunchedEffect(order.toList(), held) { held?.let { runCatching { frs[it]?.requestFocus() }; androidx.compose.runtime.withFrameNanos { }; runCatching { views[it]?.bringIntoView() } } }
    LaunchedEffect(Unit) { runCatching { frs[order.first()]?.requestFocus() } }
}

@Composable
private fun QrCodeDialogView(d: QrCodeDialog, onDismiss: () -> Unit) {
    val code by d.code.collectAsState()
    var seen by remember { mutableStateOf(false) }
    LaunchedEffect(code) { if (code != null) seen = true else if (seen) onDismiss() }
    val qr = remember(d.url) { com.glasslauncher.tv.net.Net.qr(d.url, if (d.alone) 900 else 360).asImageBitmap() }
    androidx.compose.runtime.DisposableEffect(Unit) { onDispose { d.onGone?.invoke() } }
    val fr = remember { FocusRequester() }
    GlassDialog(onDismissRequest = onDismiss) {
        DialogSurface(width = 460) {
            Text(d.title, color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.Medium)
            Spacer(Modifier.height(10.dp))
            if (d.alone) {
                // The code written out large, in its groups of five, to read off the screen (asked for in #55, and his
                // ask from another launcher's code), with its picture beside it for a phone.
                Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                    androidx.compose.foundation.Image(qr, null, Modifier.width(150.dp).height(150.dp).clip(RoundedCornerShape(10.dp)), filterQuality = androidx.compose.ui.graphics.FilterQuality.None)
                    Spacer(Modifier.width(14.dp))
                    // (Whole groups on each line, five a line: wrapped by itself a group was cut in two.)
                    val lines = remember(d.url) { if (d.url.count { it == '-' } > 3) d.url.split('-').chunked(5).joinToString("\n") { it.joinToString("-") } else d.url }
                    Plain(lines, color = Color(0xFF8FC2FF), fontSize = if (d.url.length > 260) 10.sp else 12.5.sp, lineHeight = if (d.url.length > 260) 13.5.sp else 17.sp, fontWeight = FontWeight.Medium,
                        fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace, letterSpacing = 0.6.sp, textAlign = androidx.compose.ui.text.style.TextAlign.Center, modifier = Modifier.weight(1f))
                }
                Spacer(Modifier.height(8.dp))
                Text(d.note, color = Color.White.copy(alpha = 0.6f), fontSize = 10.sp)
            } else Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                androidx.compose.foundation.Image(qr, null, Modifier.width(150.dp).height(150.dp).clip(RoundedCornerShape(10.dp)))
                Spacer(Modifier.width(16.dp))
                Column {
                    if (d.progress) {
                        Text("Scan with your phone", color = Color.White.copy(alpha = 0.6f), fontSize = 11.sp)
                        Spacer(Modifier.height(6.dp))
                        Text(code.orEmpty(), color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                    } else {
                    Text("Scan with your phone, or open", color = Color.White.copy(alpha = 0.6f), fontSize = 11.sp)
                    // (long links wrap)
                    Text(d.url.removePrefix("https://"), color = Color.White, fontSize = 13.sp)
                    }
                    Spacer(Modifier.height(10.dp))
                    // An empty code: the link itself signs in (Nuvio), nothing to type.
                    if (code != "" && !d.progress) {
                        Text("and enter", color = Color.White.copy(alpha = 0.6f), fontSize = 11.sp)
                        Text(code ?: "…", color = Color.White, fontSize = 26.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 2.sp)
                    }
                    Spacer(Modifier.height(8.dp))
                    Text(d.note, color = Color.White.copy(alpha = 0.5f), fontSize = 10.sp)
                }
            }
            Spacer(Modifier.height(12.dp))
            DialogButton("Close", Modifier.focusRequester(fr), onClick = onDismiss)
        }
    }
    LaunchedEffect(Unit) { runCatching { fr.requestFocus() } }
}

@Composable
private fun WifiQrDialogView(d: WifiQrDialog, onDismiss: () -> Unit) {
    val qr = remember(d.text) { com.glasslauncher.tv.net.Net.qr(d.text, 900).asImageBitmap() }
    val fr = remember { FocusRequester() }
    GlassDialog(onDismissRequest = onDismiss) {
        DialogSurface(width = 320) {
            Column(Modifier.fillMaxWidth(), horizontalAlignment = androidx.compose.ui.Alignment.CenterHorizontally) {
                Text("Wi-Fi for guests", color = Color.White.copy(alpha = 0.6f), fontSize = 11.sp)
                Plain(d.name, color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                Spacer(Modifier.height(10.dp))
                // (Sharp squares: a smoothed code is harder for a camera across the room.)
                androidx.compose.foundation.Image(qr, null, Modifier.width(270.dp).height(270.dp).clip(RoundedCornerShape(12.dp)), filterQuality = androidx.compose.ui.graphics.FilterQuality.None)
                Spacer(Modifier.height(8.dp))
                Text("Scan with a phone's camera to join", color = Color.White.copy(alpha = 0.6f), fontSize = 11.sp)
            }
            Spacer(Modifier.height(12.dp))
            DialogButton("Close", Modifier.focusRequester(fr), onClick = onDismiss)
        }
    }
    LaunchedEffect(Unit) { runCatching { fr.requestFocus() } }
}

@Composable
private fun ThumbDialogView(d: ThumbDialog, onDismiss: () -> Unit) {
    val fr = remember { FocusRequester() }
    GlassDialog(onDismissRequest = onDismiss) {
        DialogSurface(width = 520) {
            Text(d.title, color = Color.White.copy(alpha = 0.75f), fontSize = 12.sp, fontWeight = FontWeight.Medium,
                maxLines = 1, modifier = Modifier.padding(start = 4.dp, bottom = 8.dp))
            androidx.compose.foundation.lazy.LazyColumn(Modifier.height(380.dp)) {
                items(d.items.size) { i ->
                    val it = d.items[i]
                    var focused by remember { mutableStateOf(false) }
                    Row(
                        Modifier.fillMaxWidth().padding(bottom = 4.dp).clip(RoundedCornerShape(10.dp))
                            .background(if (focused) Color.White.copy(alpha = 0.92f) else Color.White.copy(alpha = 0.05f))
                            .let { m -> if (i == 0) m.focusRequester(fr) else m }
                            .onFocusChanged { f -> focused = f.isFocused }
                            .clickable { onDismiss(); it.onClick() }
                            .padding(6.dp),
                        verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
                    ) {
                        androidx.compose.foundation.layout.Box(Modifier.width(96.dp).height(54.dp).clip(RoundedCornerShape(7.dp)).background(Color.White.copy(alpha = 0.08f))) {
                            if (it.thumb is androidx.compose.ui.graphics.ImageBitmap) androidx.compose.foundation.Image(it.thumb, null,
                                contentScale = androidx.compose.ui.layout.ContentScale.Crop, modifier = Modifier.fillMaxWidth().height(54.dp))
                            else if (it.thumb != null) coil3.compose.AsyncImage(model = it.thumb, contentDescription = null,
                                contentScale = androidx.compose.ui.layout.ContentScale.Crop, modifier = Modifier.fillMaxWidth().height(54.dp))
                        }
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(it.label, color = if (focused) Color.Black else Color.White, fontSize = 13.sp, fontWeight = FontWeight.Medium, maxLines = 1)
                            if (it.sub.isNotBlank()) Text(it.sub, color = (if (focused) Color.Black else Color.White).copy(alpha = 0.55f), fontSize = 10.sp, maxLines = 1)
                        }
                        if (it.checked) Text("✓", color = if (focused) Color.Black else Color.White, fontSize = 15.sp, modifier = Modifier.padding(end = 8.dp))
                    }
                }
            }
        }
    }
    LaunchedEffect(Unit) { delay100(); runCatching { fr.requestFocus() } }
}

private suspend fun delay100() = kotlinx.coroutines.delay(100)

/**
 * One window for a gift card: what it is for, the code, an optional note, Send. The window sits at the top of the
 * screen so the TV's keyboard (bottom half) never covers it, and the keyboard opens only when OK is pressed on a
 * field (opening by itself, it jumped over the window the moment it appeared). It stays open while sending and says
 * how it went.
 */
/**
 * A scrolling list of [rows] equal rows, at most [max] tall: as tall as the whole rows that fit, so it always stands at a
 * row's edge. (Scrolled to its end and back, the first row in view stood cut in half under the title: his photo.)
 */
private fun Modifier.wholeRows(max: androidx.compose.ui.unit.Dp, rows: Int) = layout { m, c ->
    val most = minOf(max.roundToPx(), c.maxHeight)
    val row = m.maxIntrinsicHeight(c.maxWidth) / rows.coerceAtLeast(1)
    val p = m.measure(c.copy(minHeight = 0, maxHeight = if (row in 1..most) most / row * row else most))
    layout(p.width, p.height) { p.place(0, 0) }
}

@Composable
private fun PickDialogView(d: PickDialog, onDismiss: () -> Unit) {
    val s = LocalScale.current
    val light = d.style == "bow" && !d.lights
    val ink = if (light) Color(0xFF111114) else Color.White
    val fr = remember { FocusRequester() }
    val noteFr = remember { FocusRequester() }
    var noteLong by remember { mutableStateOf(false) }
    // (Opened while OK is still held on a menu: that OK is not a press here.)
    var armed by remember { mutableStateOf(false) }
    var rev by remember { mutableStateOf(0) }
    // Its glass reads a copy of the screen behind it (the posters and the video together), taken as it opens
    // (see ScreenGlass); over Settings, Settings' own picture.
    val act = androidx.compose.ui.platform.LocalContext.current.let { c -> var x = c; while (x is android.content.ContextWrapper && x !is android.app.Activity) x = x.baseContext; x as? android.app.Activity }
    val st = (androidx.compose.ui.platform.LocalContext.current.applicationContext as com.glasslauncher.tv.GlassApp).settings
    var behind by remember { mutableStateOf<GlassEnv?>(null) }
    val overSettingsOuter = LocalOverSettings.current != null
    val lightsEnv = if (d.lights) lightsEnv(st) else null
    LaunchedEffect(Unit) { if (!d.lights && !overSettingsOuter && act != null) ScreenGlass.capture(act, st) { behind = it } }
    // A light pop-up list on the menus' own glass (the menu's look, so also Black AMOLED and Black on white). Its
    // window covers the screen and dims nothing: the glass then sits over the page where it is drawn, as a menu's does.
    GlassDialog(onDismissRequest = onDismiss, properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false)) {
        val dv = androidx.compose.ui.platform.LocalView.current
        val overSettings = LocalOverSettings.current != null
        LaunchedEffect(overSettings) { (dv.parent as? androidx.compose.ui.window.DialogWindowProvider)?.window?.setDimAmount(if (overSettings) SettingsGlass.DIM else 0.18f) }
        val envBehind = lightsEnv ?: behind
        val envRef = androidx.compose.runtime.rememberUpdatedState(envBehind ?: LocalGlassEnv.current)
        androidx.compose.runtime.CompositionLocalProvider(LocalGlassEnv provides (envBehind ?: LocalGlassEnv.current), LocalGlassEnvRef provides envRef) {
        androidx.compose.foundation.layout.Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            GlassPanel(Modifier.width(((if (d.reading) 520 else 300) * s).dp).onPreviewKeyEvent { ev ->
                if (!ev.isSelect || armed) false
                else if (ev.type == KeyEventType.KeyDown && ev.nativeKeyEvent.repeatCount == 0) { armed = true; false }
                else true
            }, radius = (20 * s).dp, style = if (d.lights) "liquid" else d.style, darken = if (d.lights) 0.1f else if (behind != null) 0.42f else 0.3f) {
                Column(Modifier.fillMaxWidth().padding((8 * s).dp)) {
                    Text(d.title, color = ink.copy(alpha = 0.75f), fontSize = (10.5f * s).sp, fontWeight = FontWeight.Medium, maxLines = 1,
                        overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis, modifier = Modifier.padding(start = (10 * s).dp, end = (10 * s).dp, top = (4 * s).dp))
                    if (d.note.isNotBlank() && d.reading) ReadingText(d.note, ink.copy(alpha = 0.92f), s, (300 * s).dp,
                        Modifier.padding(start = (10 * s).dp, end = (10 * s).dp, top = (4 * s).dp), noteFr) { noteLong = it }
                    else if (d.note.isNotBlank()) Text(d.note, color = ink.copy(alpha = 0.45f), fontSize = (8 * s).sp, maxLines = 1,
                        overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis, modifier = Modifier.padding(start = (10 * s).dp, end = (10 * s).dp, top = (1 * s).dp))
                    Spacer(Modifier.height((6 * s).dp))
                    Column(Modifier.wholeRows((236 * s).dp, d.rows.size).verticalScroll(rememberScrollState())) {
                        val samples = d.rows.any { it.sample != null }
                        // (A long list of looks opens on the one in use.)
                        val start = remember { if (samples) d.rows.indexOfFirst { it.value() == "✓" }.coerceAtLeast(0) else 0 }
                        d.rows.forEachIndexed { i, r ->
                            var focused by remember { mutableStateOf(false) }
                            val value = remember(rev) { r.value() }
                            val on = if (focused) (if (light) Color.White else Color(0xFF111114)) else ink
                            Row(Modifier.fillMaxWidth().padding(vertical = (1 * s).dp).clip(RoundedCornerShape((11 * s).dp))
                                .background(if (focused) (if (light) Color(0xFF111114) else Color.White).copy(alpha = 0.94f) else Color.Transparent)
                                .let { if (i == start) it.focusRequester(fr) else it }
                                .onFocusChanged { focused = it.isFocused }
                                .clickable { r.onClick(); rev++ }
                                .then(if (samples) Modifier.height((30 * s).dp) else Modifier)
                                .padding(horizontal = (11 * s).dp, vertical = (if (samples) 0f else 6 * s).dp), verticalAlignment = Alignment.CenterVertically) {
                                r.swatch?.let { c ->
                                    androidx.compose.foundation.layout.Box(Modifier.padding(end = (9 * s).dp).size((13 * s).dp).clip(androidx.compose.foundation.shape.CircleShape)
                                        .background(c).border((0.8f * s).dp, on.copy(alpha = 0.45f), androidx.compose.foundation.shape.CircleShape))
                                }
                                val bold = if (value == "✓" || focused) FontWeight.SemiBold else FontWeight.Normal
                                val label: @Composable (Modifier) -> Unit = { WidgetName(com.glasslauncher.tv.data.I18n.tr(r.label), on, (11.5f * s).sp, it, weight = bold, selected = focused, own = true) }
                                val shown: @Composable () -> Unit = { if (value.isNotBlank()) WidgetName(com.glasslauncher.tv.data.I18n.tr(value), on.copy(alpha = if (value == "✓") 1f else 0.6f),
                                    ((if (value == "✓") 13f else 9.5f) * s).sp, weight = if (value == "✓") FontWeight.Bold else FontWeight.Normal, selected = focused, own = true) }
                                // The name, and what it is from in small faint letters beside it: one short line a row.
                                if (r.sub.isBlank()) NameAndValue(Modifier.weight(1f), (8 * s).dp, { label(Modifier) }, shown)
                                else {
                                    label(Modifier.widthIn(max = (170 * s).dp))
                                    Text(r.sub, color = on.copy(alpha = 0.45f), fontSize = (8 * s).sp, maxLines = 1,
                                        overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis, modifier = Modifier.padding(horizontal = (7 * s).dp).weight(1f))
                                    shown()
                                }
                                r.sample?.let { look ->
                                    androidx.compose.foundation.layout.Box(Modifier.padding(start = (8 * s).dp).clip(RoundedCornerShape((6 * s).dp)).background(Color(0xFF1C1C22)).padding(horizontal = (6 * s).dp, vertical = (3 * s).dp)) { look() }
                                }
                            }
                        }
                    }
                }
            }
        }
        }
    }
    // (Gemini's words longer than their box are selected first: read from the top, ▼ down through them to OK.)
    // (requestFocus' own answer counts, not only that it didn't throw; and the first row isn't settled on before the words
    // have been measured, ~120 ms: a slow first frame left the long words unselected.)
    LaunchedEffect(Unit) {
        repeat(10) { i ->
            kotlinx.coroutines.delay(40)
            val ok = runCatching { (if (noteLong) noteFr else fr).requestFocus() }.getOrDefault(false)
            if (ok && (noteLong || i >= 3)) return@LaunchedEffect
        }
    }
}

@Composable
private fun ReportDialogView(d: ReportDialog, onDismiss: () -> Unit) {
    val R = com.glasslauncher.tv.data.Report
    val text = remember { R.preview(d.data) }
    var busy by remember { mutableStateOf(false) }
    var sent by remember { mutableStateOf<com.glasslauncher.tv.data.Report.Sent?>(null) }
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    val scroll = androidx.compose.foundation.rememberScrollState()
    val sendBtn = remember { FocusRequester() }
    var boxFocused by remember { mutableStateOf(false) }
    // No relay in this build, or it didn't take the report: the phone opens a new issue with the short summary.
    val phone = !R.relay || sent?.ok == false
    val link = remember { R.issueLink(d.data) }
    GlassDialog(onDismissRequest = onDismiss, properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false)) {
        DialogSurface(width = 640) {
            Text(if (sent?.ok == true) "Report sent" else d.title, color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(4.dp))
            Text(when {
                sent?.ok == true -> (sent?.note?.takeIf { it.isNotBlank() }?.plus(" · ") ?: "") + "Thank you!" + (if ((sent?.number ?: 0) > 0) " · GitHub #${sent?.number}" else "")
                phone && R.relay -> "It couldn't be sent from the TV (${sent?.note}). Scan the code: it opens a new issue on GitHub with a short summary, no log"
                phone -> "Scan the code with your phone: it opens a new issue on GitHub with a short summary (this build can't send from the TV)"
                else -> "This is everything that will be sent. It becomes a public issue on GitHub: addresses, keys, emails and names were removed"
            }, color = Color.White.copy(alpha = 0.65f), fontSize = 11.sp)
            Spacer(Modifier.height(10.dp))
            if (phone) {
                val qr = remember(link) { com.glasslauncher.tv.net.Net.qr(link, 420).asImageBitmap() }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    androidx.compose.foundation.Image(qr, null, Modifier.width(170.dp).height(170.dp).clip(RoundedCornerShape(10.dp)))
                    Spacer(Modifier.width(16.dp))
                    Text(d.data.description + "\n\nGlassio " + d.data.version + "\n" + d.data.device, color = Color.White.copy(alpha = 0.8f), fontSize = 12.sp)
                }
            } else if (sent?.ok != true) {
                Text(text, color = Color.White.copy(alpha = 0.86f), fontSize = 10.sp, lineHeight = 13.sp, fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace,
                    modifier = Modifier.fillMaxWidth().height(250.dp).clip(RoundedCornerShape(10.dp)).background(Color.Black.copy(alpha = 0.35f))
                        .border(1.dp, Color.White.copy(alpha = if (boxFocused) 0.7f else 0.12f), RoundedCornerShape(10.dp))
                        .onFocusChanged { boxFocused = it.isFocused }
                        // (Down from it is Send, not whichever button is nearest.)
                        .focusProperties { down = sendBtn }
                        // Up and Down read through it; at its end Down goes on to the buttons.
                        .onPreviewKeyEvent { e ->
                            val down = e.key == androidx.compose.ui.input.key.Key.DirectionDown; val up = e.key == androidx.compose.ui.input.key.Key.DirectionUp
                            if (!(down && scroll.value < scroll.maxValue) && !(up && scroll.value > 0)) false
                            else { if (e.type == androidx.compose.ui.input.key.KeyEventType.KeyDown) scope.launch { scroll.animateScrollTo((scroll.value + if (down) 170 else -170).coerceIn(0, scroll.maxValue)) }; true }
                        }
                        .tapFocusable().verticalScroll(scroll).padding(10.dp))
            }
            Spacer(Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                if (!phone && sent?.ok != true) DialogButton(if (busy) "Sending…" else "Send", Modifier.focusRequester(sendBtn)) {
                    if (busy) return@DialogButton
                    busy = true
                    scope.launch {
                        sent = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { d.send(d.data) }
                        busy = false
                        kotlinx.coroutines.delay(80); runCatching { sendBtn.requestFocus() }
                    }
                }
                // (A problem found by Glassio: Always sends this one and every later one by itself; Never stops asking.)
                if (!phone && sent?.ok != true && d.always != null) DialogButton("Always") {
                    if (busy) return@DialogButton
                    d.always.invoke(); busy = true
                    scope.launch { sent = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { d.send(d.data) }; busy = false; kotlinx.coroutines.delay(80); runCatching { sendBtn.requestFocus() } }
                }
                if (!phone && sent?.ok != true && d.never != null) DialogButton("Never") { d.never.invoke(); onDismiss() }
                DialogButton(if (phone || sent?.ok == true) "Close" else if (d.always != null) "Not now" else "Cancel", if (phone || sent?.ok == true) Modifier.focusRequester(sendBtn) else Modifier, onClick = onDismiss)
                if (!phone && sent?.ok != true) Text("Up: read it all", color = Color.White.copy(alpha = 0.4f), fontSize = 10.sp)
            }
        }
    }
    LaunchedEffect(phone) { kotlinx.coroutines.delay(80); runCatching { sendBtn.requestFocus() } }
}

@Composable
private fun SupportDialogView(d: SupportDialog, onDismiss: () -> Unit) {
    var code by remember { mutableStateOf("") }
    var note by remember { mutableStateOf("") }
    var editing by remember { mutableStateOf(0) }  // 0 none, 1 code, 2 note
    var status by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var sent by remember { mutableStateOf(false) }
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    val codeRow = remember { FocusRequester() }
    val noteRow = remember { FocusRequester() }
    val sendBtn = remember { FocusRequester() }
    val field = remember { FocusRequester() }
    val ok = d.clean(code)
    // On Glassio's keyboard (typing started with a mouse's click: the TV's takes only the remote), or the TV's chosen.
    val st = (androidx.compose.ui.platform.LocalContext.current.applicationContext as com.glasslauncher.tv.GlassApp).settings
    var glass by remember { mutableStateOf(false) }
    var chosenTv by remember { mutableStateOf(false) }
    fun after(which: Int) {
        editing = 0
        scope.launch { kotlinx.coroutines.delay(60); runCatching { (if (which == 1 && d.clean(code) != null) noteRow else if (which == 2) sendBtn else if (which == 1) codeRow else noteRow).requestFocus() } }
    }
    val kbTarget = remember { GlassKeys.Target(text = { if (editing == 1) code else note },
        set = { v -> if (editing == 1) { code = v.uppercase().take(16); status = "" } else note = v.take(140) }, action = "Done",
        onAction = { after(editing) }, onClose = { editing = 0 }, onTv = { chosenTv = true; glass = false }) }
    GlassKeys.MouseBrings(editing != 0 && !glass && !chosenTv && st.mouseKeyboard) { glass = true }
    // (Glassio's keyboard types through the field's row: it has the selection.)
    LaunchedEffect(editing, glass) { if (editing != 0 && glass) { kotlinx.coroutines.delay(30); runCatching { (if (editing == 1) codeRow else noteRow).requestFocus() } } }
    GlassDialog(onDismissRequest = onDismiss, properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false)) {
        if (editing != 0 && glass) GlassKeys.Board(kbTarget)
        // At the top of the screen: the TV's keyboard takes the bottom half.
        val dv = androidx.compose.ui.platform.LocalView.current
        LaunchedEffect(Unit) { (dv.parent as? androidx.compose.ui.window.DialogWindowProvider)?.window?.setGravity(android.view.Gravity.TOP or android.view.Gravity.CENTER_HORIZONTAL) }
        androidx.compose.foundation.layout.Box(Modifier.padding(top = 24.dp),
            contentAlignment = Alignment.TopCenter) {
            DialogSurface(width = 460) {
                Text("Support Glassio", color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(4.dp))
                Text("With a PlayStation gift card (PSN, US store). Type its 12-character code: it goes straight to me, nobody else sees it. Thank you!",
                    color = Color.White.copy(alpha = 0.65f), fontSize = 11.sp)
                Spacer(Modifier.height(12.dp))
                @Composable fun FieldRow(label: String, value: String, placeholder: String, which: Int, req: FocusRequester, upper: Boolean, onValue: (String) -> Unit) {
                    var focused by remember { mutableStateOf(false) }
                    Text(label, color = Color.White.copy(alpha = 0.75f), fontSize = 11.sp, modifier = Modifier.padding(start = 2.dp, bottom = 4.dp))
                    if (editing == which && !glass) {
                        BasicTextField(
                            value = value, onValueChange = { onValue(if (upper) it.uppercase().take(16) else it.take(140)) }, singleLine = true,
                            textStyle = androidx.compose.material3.LocalTextStyle.current.merge(TextStyle(color = Color.White, fontSize = grown(15.sp))), cursorBrush = SolidColor(Color.White),
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done,
                                capitalization = if (upper) androidx.compose.ui.text.input.KeyboardCapitalization.Characters else androidx.compose.ui.text.input.KeyboardCapitalization.Sentences),
                            keyboardActions = KeyboardActions(onDone = {
                                editing = 0
                                scope.launch { kotlinx.coroutines.delay(60); runCatching { (if (which == 1 && d.clean(code) != null) noteRow else if (which == 2) sendBtn else req).requestFocus() } }
                            }),
                            modifier = with(GlassKeys) { Modifier.mouseTakes({ editing == which && !glass && st.mouseKeyboard }) { glass = true } }
                                .fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Color.White.copy(alpha = 0.16f))
                                .border(1.dp, Color.White.copy(alpha = 0.6f), RoundedCornerShape(12.dp)).padding(11.dp).focusRequester(field),
                        )
                        LaunchedEffect(Unit) { runCatching { field.requestFocus() } }
                    } else {
                        // Typed on Glassio's keyboard: the words with their caret, in the field's own look; the keys come through here.
                        val here = editing == which && glass
                        // (One row in both looks: made anew as typing began, the old one lost the selection and that ended the typing.)
                        val row = Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp))
                            .background(if (here) Color.White.copy(alpha = 0.16f) else if (focused) Color.White.copy(alpha = 0.92f) else Color.White.copy(alpha = 0.10f))
                            .border(1.dp, if (here) Color.White.copy(alpha = 0.6f) else Color.Transparent, RoundedCornerShape(12.dp))
                            .focusRequester(req).onFocusChanged { val was = focused; focused = it.isFocused; if (was && !it.isFocused && editing == which && glass) editing = 0 }
                            .onPreviewKeyEvent { if (editing == which && glass) GlassKeys.key(it, kbTarget, st) else false }
                            // (Selectable in touch mode too, as Ask Glassio's field: a click on Glassio's keyboard ended the typing.)
                            .tvPress { if (!busy && !sent) { glass = st.mouseKeyboard && Touch.justClicked(); chosenTv = false; editing = which } }
                            .padding(11.dp)
                        androidx.compose.foundation.layout.Box(row) {
                            if (here) TypedText(value, Color.White, 15.sp, Modifier.fillMaxWidth())
                            else Text(value.ifBlank { placeholder }, color = if (focused) Color(0xFF111114) else Color.White.copy(alpha = if (value.isBlank()) 0.45f else 1f), fontSize = 15.sp)
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                }
                FieldRow("Gift card code", code, "Press OK to type it (XXXX-XXXX-XXXX)", 1, codeRow, true) { code = it; status = "" }
                FieldRow("Your name or a message (optional)", note, "Press OK to type", 2, noteRow, false) { note = it }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    DialogButton(if (sent) "Close" else if (busy) "Sending…" else "Send", Modifier.focusRequester(sendBtn)) {
                        if (sent) { onDismiss(); return@DialogButton }
                        if (busy) return@DialogButton
                        val c = d.clean(code)
                        if (c == null) { status = if (code.isBlank()) "Type the code first" else "That isn't a PSN code: 12 letters and digits"; return@DialogButton }
                        busy = true; status = "Sending…"
                        scope.launch {
                            val done = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { d.send(c, note) }
                            busy = false
                            if (done) { sent = true; status = "Sent. Thank you so much for your support!" }
                            else status = "Couldn't send it. Check the internet and try again"
                        }
                    }
                    if (!sent) DialogButton("Cancel", onClick = onDismiss)
                }
                if (status.isNotBlank()) {
                    Spacer(Modifier.height(8.dp))
                    Text(status, color = if (sent) Color(0xFF7BE495) else Color.White.copy(alpha = 0.75f), fontSize = 12.sp)
                } else if (code.isNotBlank() && ok == null) {
                    Spacer(Modifier.height(8.dp))
                    Text("${code.count { it.isLetterOrDigit() }} of 12 characters", color = Color.White.copy(alpha = 0.5f), fontSize = 11.sp)
                }
            }
        }
    }
    LaunchedEffect(Unit) { kotlinx.coroutines.delay(80); runCatching { codeRow.requestFocus() } }
}



/**
 * A pop-up window of Glassio's. Its keys go to its own window, not the home screen's, so Glassio took nobody to be at the
 * remote while one was in use: the screensaver started under the menu's order being arranged (his video). Every key
 * here counts as someone there ([GlassApp.touch]).
 */
@Composable
internal fun GlassDialog(onDismissRequest: () -> Unit, properties: DialogProperties = DialogProperties(), content: @Composable () -> Unit) {
    val app = androidx.compose.ui.platform.LocalContext.current.applicationContext as com.glasslauncher.tv.GlassApp
    Dialog(onDismissRequest = onDismissRequest, properties = properties) {
        // (A mouse's right button is Back here too: this is a window of its own.)
        androidx.compose.foundation.layout.Box(Modifier.mouseRoot().onPreviewKeyEvent {
            // (A key here is a key for the pointer too: a move just after one isn't someone taking the mouse.)
            if (it.nativeKeyEvent.action == android.view.KeyEvent.ACTION_DOWN) com.glasslauncher.tv.data.Health.keyAt = android.os.SystemClock.uptimeMillis()
            app.touch(); Touch.mouseKey(it.nativeKeyEvent) }) { content() }
    }
}


/** Glassio's own lights (the setup's and the tour's) as the glass's picture: the same over any page, video or theme. */
@Composable
internal fun lightsEnv(st: com.glasslauncher.tv.data.Settings): GlassEnv {
    val m = androidx.compose.ui.platform.LocalContext.current.resources.displayMetrics
    return remember(m.widthPixels, m.heightPixels, st.blurRadius, st.glassTint, st.refraction) {
        val pic = orbsPicture(480, 270, bright = true).asImageBitmap()
        GlassEnv(pic, pic, pic, m.widthPixels, m.heightPixels, st.glassTint, st.refraction, blurDp = st.blurRadius * 0.45f, ignoreVideo = true)
    }
}

@Composable
private fun LightsButton(label: String, s: Float, modifier: Modifier = Modifier, enabled: Boolean = true, onClick: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    Text(label, color = if (focused) Color(0xFF111114) else Color.White.copy(alpha = if (enabled) 1f else 0.45f), fontSize = (11 * s).sp, fontWeight = FontWeight.Medium,
        modifier = modifier.clip(RoundedCornerShape(50)).background(if (focused) Color.White.copy(alpha = 0.94f) else Color.White.copy(alpha = 0.14f))
            .onFocusChanged { focused = it.isFocused }.clickable { if (enabled) onClick() }.padding(horizontal = (16 * s).dp, vertical = (7 * s).dp))
}


/**
 * Words to read from the sofa (#142: Gemini's answers were too small for a TV, and a long one was cut at the end of
 * its box with no way to the rest). When the words are longer than the box, it can be selected and moves with ▲ ▼
 * (a bar on its side says where); ▼ at its end goes on to what is under it, ▲ at its top to what is above.
 * [onLong] says whether it is longer than the box (a window may then give it the selection first).
 */
@Composable
internal fun ReadingText(text: String, color: Color, s: Float, maxHeight: androidx.compose.ui.unit.Dp, modifier: Modifier = Modifier,
                         fr: FocusRequester? = null, onLong: (Boolean) -> Unit = {}) {
    val scroll = rememberScrollState()
    val long = scroll.maxValue > 0
    androidx.compose.runtime.SideEffect { onLong(long) }
    var focused by remember { mutableStateOf(false) }
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    val step = with(androidx.compose.ui.platform.LocalDensity.current) { (90 * s).dp.toPx() }.toInt()
    androidx.compose.foundation.layout.Box(modifier.fillMaxWidth().heightIn(max = maxHeight)) {
        androidx.compose.foundation.layout.Box(Modifier.fillMaxWidth()
            .let { if (fr != null) it.focusRequester(fr) else it }
            .onFocusChanged { focused = it.isFocused }
            .onPreviewKeyEvent { ev ->
                if (ev.type != KeyEventType.KeyDown) false
                else when (ev.key) {
                    Key.DirectionDown -> if (scroll.value < scroll.maxValue) {
                        scope.launch { scroll.animateScrollTo((scroll.value + step).coerceAtMost(scroll.maxValue)) }; true } else false
                    Key.DirectionUp -> if (scroll.value > 0) {
                        scope.launch { scroll.animateScrollTo((scroll.value - step).coerceAtLeast(0)) }; true } else false
                    else -> false
                }
            }
            .focusable(enabled = long)
            .verticalScroll(scroll)
            .padding(end = if (long) (12 * s).dp else 0.dp)) {
            Plain(text, color = color, fontSize = (13 * s).sp, lineHeight = (19 * s).sp,
                style = androidx.compose.material3.LocalTextStyle.current.copy(textDirection = androidx.compose.ui.text.style.TextDirection.Content))
        }
        if (long) androidx.compose.foundation.Canvas(Modifier.matchParentSize()) {
            val bw = 3 * s * density
            val view = size.height
            val thumb = (view * view / (view + scroll.maxValue)).coerceAtLeast(bw * 4)
            val top = (view - thumb) * scroll.value / scroll.maxValue.coerceAtLeast(1)
            val r = androidx.compose.ui.geometry.CornerRadius(bw / 2)
            drawRoundRect(Color.White.copy(alpha = 0.14f), androidx.compose.ui.geometry.Offset(size.width - bw, 0f), androidx.compose.ui.geometry.Size(bw, view), r)
            drawRoundRect(Color.White.copy(alpha = if (focused) 0.9f else 0.45f), androidx.compose.ui.geometry.Offset(size.width - bw, top), androidx.compose.ui.geometry.Size(bw, thumb), r)
        }
    }
}

/**
 * Ask Glassio's one window, on Glassio's lights at the top of the screen (the keyboard, only with OK on the field,
 * comes under it): the words, then "Gemini is on it…", then the answer under the field with what changed, *Undo*,
 * *New question* and *Close*. A search Gemini opens closes it (the search is behind).
 */
@Composable
private fun AskDialogView(d: AskDialog, onDismiss: () -> Unit) {
    val s = LocalScale.current
    val app = androidx.compose.ui.platform.LocalContext.current.applicationContext as com.glasslauncher.tv.GlassApp
    val st = app.settings
    var text by remember { mutableStateOf(d.initial) }
    var editing by remember { mutableStateOf(false) }
    // On Glassio's keyboard (typing started with a mouse's click: the TV's takes only the remote), or the TV's chosen.
    var glass by remember { mutableStateOf(false) }
    var chosenTv by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var out by remember { mutableStateOf<AskUi.Outcome?>(null) }
    var undone by remember { mutableStateOf(false) }
    // (The questions and answers of this window: "smaller still", "put it back" then mean something.)
    val turns = remember { mutableListOf<Pair<String, String>>() }
    val fieldRow = remember { FocusRequester() }
    val field = remember { FocusRequester() }
    val firstBtn = remember { FocusRequester() }
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    fun send() {
        if (text.isBlank() || busy) return
        editing = false
        busy = true; out = null; undone = false
        scope.launch {
            val asked = text
            val o = AskUi.work(app, asked, d.lookOnly, turns.toList())
            busy = false
            // (What it opened is on screen, with nothing left here to read or undo: the window goes.)
            // (Its words go with it as a note: "where is…" is answered by the way there and by opening the place.)
            if (o.leaves && o.error == null) {
                onDismiss()
                if (o.say.isNotBlank()) com.glasslauncher.tv.Notice.toast(app, o.say.take(220))
                return@launch
            }
            if (o.error == null) { turns += asked to (o.say + (if (o.lines.isNotEmpty()) " [" + o.lines.joinToString("; ") + "]" else "")); if (turns.size > 4) turns.removeAt(0) }
            out = o
            kotlinx.coroutines.delay(80); runCatching { firstBtn.requestFocus() }
        }
    }
    val kbTarget = remember { GlassKeys.Target(text = { text }, set = { text = it.take(300) }, action = "Send",
        onAction = { editing = false; if (text.isNotBlank()) send() }, onClose = { editing = false }, onTv = { chosenTv = true; glass = false }) }
    GlassKeys.MouseBrings(editing && !glass && !chosenTv && st.mouseKeyboard) { glass = true }
    // (Glassio's keyboard types through the row: it has the selection.)
    LaunchedEffect(editing, glass) { if (editing && glass) { kotlinx.coroutines.delay(30); runCatching { fieldRow.requestFocus() } } }
    GlassDialog(onDismissRequest = onDismiss, properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false)) {
        val dv = androidx.compose.ui.platform.LocalView.current
        LaunchedEffect(Unit) { (dv.parent as? androidx.compose.ui.window.DialogWindowProvider)?.window?.let { w ->
            w.setDimAmount(0.2f); w.setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_ADJUST_NOTHING) } }
        if (editing && glass) GlassKeys.Board(kbTarget)
        val env = lightsEnv(st)
        val envRef = androidx.compose.runtime.rememberUpdatedState(env)
        androidx.compose.runtime.CompositionLocalProvider(LocalGlassEnv provides env, LocalGlassEnvRef provides envRef) {
        androidx.compose.foundation.layout.Box(Modifier.fillMaxSize().padding(top = (26 * s).dp), contentAlignment = Alignment.TopCenter) {
            GlassPanel(Modifier.width((540 * s).dp), radius = (22 * s).dp, style = "liquid", darken = 0.1f) {
                Column(Modifier.fillMaxWidth().animateContentSize().padding(horizontal = (18 * s).dp, vertical = (14 * s).dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(if (d.lookOnly) "Describe a look" else "Ask Glassio", color = Color.White, fontSize = (15 * s).sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                        Plain("✦", color = Color.White.copy(alpha = 0.8f), fontSize = (13 * s).sp)
                    }
                    Spacer(Modifier.height((3 * s).dp))
                    Text(if (d.lookOnly) "e.g. calm autumn colours with a big white clock" else "e.g. a smaller dock and red glass · living room lights at 30 % · a heist film in space",
                        color = Color.White.copy(alpha = 0.7f), fontSize = (10.5f * s).sp, lineHeight = (14.5f * s).sp)
                    Spacer(Modifier.height((10 * s).dp))
                    if (editing && !glass) {
                        BasicTextField(value = text, onValueChange = { text = it.take(300) }, singleLine = true,
                            textStyle = androidx.compose.material3.LocalTextStyle.current.merge(TextStyle(color = Color.White, fontSize = grown((13 * s).sp), textDirection = androidx.compose.ui.text.style.TextDirection.Content)),
                            cursorBrush = SolidColor(Color.White),
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send, capitalization = androidx.compose.ui.text.input.KeyboardCapitalization.Sentences),
                            keyboardActions = KeyboardActions(onSend = { editing = false; if (text.isNotBlank()) send() else scope.launch { kotlinx.coroutines.delay(60); runCatching { fieldRow.requestFocus() } } },
                                onDone = { editing = false; if (text.isNotBlank()) send() }),
                            modifier = with(GlassKeys) { Modifier.mouseTakes({ editing && !glass && st.mouseKeyboard }) { glass = true } }
                                .fillMaxWidth().clip(RoundedCornerShape((13 * s).dp)).background(Color.White.copy(alpha = 0.16f))
                                .border((1 * s).dp, Color.White.copy(alpha = 0.6f), RoundedCornerShape((13 * s).dp)).padding(horizontal = (12 * s).dp, vertical = (9 * s).dp).focusRequester(field))
                        LaunchedEffect(Unit) { runCatching { field.requestFocus() } }
                    } else {
                        var focused by remember { mutableStateOf(false) }
                        // Typed on Glassio's keyboard: the words with their caret, in the field's own look; the keys come through here.
                        val here = editing && glass
                        // (One row in both looks: made anew as typing began, the old one lost the selection and that ended the typing.)
                        val row = Modifier.fillMaxWidth().clip(RoundedCornerShape((13 * s).dp))
                            .background(if (here) Color.White.copy(alpha = 0.16f) else if (focused) Color.White.copy(alpha = 0.94f) else Color.White.copy(alpha = 0.12f))
                            .border((1 * s).dp, if (here) Color.White.copy(alpha = 0.6f) else Color.Transparent, RoundedCornerShape((13 * s).dp))
                            .focusRequester(fieldRow).onFocusChanged { val was = focused; focused = it.isFocused; if (was && !it.isFocused && editing && glass) editing = false }
                            .onPreviewKeyEvent { if (editing && glass) GlassKeys.key(it, kbTarget, st) else false }
                            // (Selectable in Android's touch mode too: a click on Glassio's keyboard (its own window) puts this one in
                            // touch mode for a moment, and a `clickable` loses the selection there, which ended the typing; seen.)
                            .tvPress { if (!busy) { glass = st.mouseKeyboard && Touch.justClicked(); chosenTv = false; editing = true } }
                            .padding(horizontal = (12 * s).dp, vertical = (9 * s).dp)
                        androidx.compose.foundation.layout.Box(row) {
                            if (here) TypedText(text, Color.White, (13 * s).sp, Modifier.fillMaxWidth())
                            else Plain(text.ifBlank { com.glasslauncher.tv.data.I18n.tr("Type or speak… (OK)") }, color = if (focused) Color(0xFF111114) else Color.White.copy(alpha = if (text.isBlank()) 0.5f else 1f),
                                fontSize = (13 * s).sp, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                                style = androidx.compose.material3.LocalTextStyle.current.copy(textDirection = androidx.compose.ui.text.style.TextDirection.Content))
                        }
                    }
                    // The answer, under the words.
                    val o = out
                    if (busy) {
                        Spacer(Modifier.height((10 * s).dp))
                        Text("Gemini is on it…", color = Color.White.copy(alpha = 0.8f), fontSize = (12.5f * s).sp)
                    } else if (o != null) {
                        Spacer(Modifier.height((10 * s).dp))
                        androidx.compose.foundation.layout.Box(Modifier.fillMaxWidth().height((1 * s).dp).background(Color.White.copy(alpha = 0.18f)))
                        Spacer(Modifier.height((9 * s).dp))
                        val words = if (o.error != null) o.error else (if (undone) com.glasslauncher.tv.data.I18n.tr("Put back") else (listOf(o.say) + o.lines.map { "· $it" }).filter { it.isNotBlank() }.joinToString("\n").ifBlank { "Done" })
                        ReadingText(if (o.error != null) com.glasslauncher.tv.data.I18n.tr(words) else words, Color.White.copy(alpha = 0.94f), s, (260 * s).dp)
                    }
                    Spacer(Modifier.height((11 * s).dp))
                    Row(horizontalArrangement = Arrangement.spacedBy((8 * s).dp)) {
                        if (o == null) {
                            LightsButton(if (d.lookOnly) "Make it" else "Send", s, enabled = text.isNotBlank() && !busy) { send() }
                            LightsButton("Cancel", s) { onDismiss() }
                        } else {
                            if (o.undo && !undone) LightsButton("Undo", s, Modifier.focusRequester(firstBtn)) {
                                com.glasslauncher.tv.data.AiMore.undoLast(app); undone = true
                                turns.lastOrNull()?.let { t -> turns[turns.lastIndex] = t.first to (t.second + " [the person then undid this]") }
                                // (The Undo button goes: the selection to New question, never left to fall on the field.)
                                scope.launch { kotlinx.coroutines.delay(60); runCatching { firstBtn.requestFocus() } } }
                            LightsButton("New question", s, if (!o.undo || undone) Modifier.focusRequester(firstBtn) else Modifier) {
                                text = ""; out = null; scope.launch { kotlinx.coroutines.delay(60); runCatching { fieldRow.requestFocus() } } }
                            LightsButton("Close", s) { onDismiss() }
                        }
                    }
                }
            }
        }
        }
    }
    LaunchedEffect(Unit) { kotlinx.coroutines.delay(80); runCatching { fieldRow.requestFocus() }; if (d.auto) send() }
}
