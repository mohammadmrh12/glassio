// Ask Glassio and Gemini's other windows (the GitHub build, with the person's Gemini key; see data/AiMore.kt).
package com.glasslauncher.tv.ui

import com.glasslauncher.tv.GlassApp
import com.glasslauncher.tv.data.AiMore
import com.glasslauncher.tv.data.Bg
import com.glasslauncher.tv.data.Store
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * *Ask Glassio* (the menu's row, a remote button): a few words, typed or spoken with the keyboard's microphone, and
 * Gemini does them with what Glassio can do: settings (a chosen list only), the Hue lights, a search. Then a window
 * says what was done, with *Undo* for the settings. *Describe a look* is the same with the look's settings only.
 */
object AskUi {
    /** A window asked for from outside a screen with its own (the menu, a remote button): the home screen shows it. */
    val dialog = androidx.compose.runtime.mutableStateOf<DialogState?>(null)
    /** The home screen's own window, while it is up: shown and closed there directly. */
    @Volatile var host: ((DialogState?) -> Unit)? = null
    fun home(d: DialogState?) { host?.invoke(d) ?: run { dialog.value = d } }

    /** Titles shown in *Picked for you* (their menu says why). */
    val picked: MutableSet<String> = java.util.concurrent.ConcurrentHashMap.newKeySet()

    fun available(app: GlassApp) = !Store.PLAY && AiMore.on(app.settings)

    fun start(app: GlassApp, lookOnly: Boolean = false, show: (DialogState?) -> Unit = ::home) {
        if (Store.PLAY) return
        if (!AiMore.on(app.settings)) { toast(app, "Add your Gemini key first: Look, menu & widgets → Gemini key"); return }
        show(AskDialog(lookOnly))
    }

    /** QA (`ask_test`): the window with [words] typed and sent. */
    internal fun run(app: GlassApp, words: String, lookOnly: Boolean, show: (DialogState?) -> Unit = ::home) {
        if (Store.PLAY || !AiMore.on(app.settings)) return
        show(AskDialog(lookOnly, words, auto = true))
    }

    /**
     * What came of a question: Gemini's sentence, what was done (in words), whether the window goes ([leaves]: something
     * was opened and nothing is left to read or undo), why not ([error]), and whether settings changed ([undo]).
     */
    class Outcome(val say: String, val lines: List<String>, val leaves: Boolean, val error: String?, val undo: Boolean)

    /** Asks Gemini and does what it says. [history]: the questions and answers before it in the same window. */
    suspend fun work(app: GlassApp, words: String, lookOnly: Boolean, history: List<Pair<String, String>> = emptyList()): Outcome =
        if (Store.PLAY) Outcome("", emptyList(), false, "Gemini didn't answer", false) else AiMore.work(app, words, lookOnly, history)

    /** A window with Gemini's words and OK. */
    fun say(title: String, text: String, style: String, show: (DialogState?) -> Unit): DialogState =
        PickDialog(title, text, listOf(PickRow("OK", "", { "" }) { show(null) }), style, reading = true, lights = true)

    /**
     * Gemini's answer for [title] in a window: "Asking Gemini…" first, then the words (or why not). [make] blocks.
     */
    fun answer(app: GlassApp, title: String, show: (DialogState?) -> Unit, make: () -> String?) {
        if (Store.PLAY || !available(app)) return
        // (One at a time: three presses were three requests and three windows.)
        if (asking) return
        asking = true
        toast(app, "Asking Gemini…")
        Bg.io("glass-ask") {
            val t = runCatching { make() }.getOrNull()
            val words = t ?: AiMore.why ?: "Gemini didn't answer: try again in a moment"
            withContext(Dispatchers.Main) {
                asking = false
                // (Not over a window opened meanwhile (a menu, something being typed): told in a note instead.)
                if (busyElsewhere()) toast(app, if (t == null) words else "Gemini's answer is ready: ask again to read it") else show(say(title, words, app.settings.menuStyle, show))
            }
        }
    }
    @Volatile private var asking = false
    /** A window of the home screen's that isn't ours is up (set by the home screen). */
    @Volatile var windowUp: () -> Boolean = { false }
    private fun busyElsewhere() = runCatching { windowUp() }.getOrDefault(false)
}

/** The player's list: *About this song* first (Gemini, GitHub build, a key) while a song is known. */
internal fun aboutSong(app: GlassApp): List<PopOption> {
    val tr = com.glasslauncher.tv.data.NowPlaying.track.value ?: return emptyList()
    if (!AskUi.available(app) || tr.title.isBlank()) return emptyList()
    return listOf(PopOption("About this song  ✦") {
        val words = com.glasslauncher.tv.data.Lyrics.shown.value?.takeIf { it.first == com.glasslauncher.tv.data.Lyrics.keyOf(tr.lookTitle, tr.lookArtist) }
            ?.second?.lines?.joinToString("\n") { it.text }.orEmpty()
        AskUi.answer(app, tr.title + (if (tr.artist.isNotBlank()) " · " + tr.artist else ""), AskUi::home) {
            com.glasslauncher.tv.data.AiMore.songAbout(app.settings, tr.title, tr.artist, words) }
    })
}
