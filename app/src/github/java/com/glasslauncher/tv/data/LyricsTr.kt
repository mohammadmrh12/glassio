package com.glasslauncher.tv.data

import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * The lyrics' translation (his ask; the GitHub build only): each line of a song's words in another language, under
 * it, as Apple Music shows it. Gemini translates the whole song once, with the person's own key; the translation is
 * kept on the TV (`files/lyrics-tr`, 300 songs), so a song is never asked for twice. A song already in that language
 * gets none.
 */
object LyricsTr {
    /** A song's translation by [keyOf]: one entry per line ("" for a pause or a line it left as it is). */
    val got = androidx.compose.runtime.mutableStateMapOf<String, List<String>>()
    private val asking = java.util.concurrent.ConcurrentHashMap.newKeySet<String>()
    /** Songs that failed, and when: asked again ten minutes later (a moment offline, Gemini busy), or at once with another key. */
    private val failed = java.util.concurrent.ConcurrentHashMap<String, Long>()
    @Volatile private var failedWith = 0

    /** The language the lines are put into: the one chosen, else Glassio's. */
    fun target(st: Settings) = st.lyricsTranslateTo.ifBlank { I18n.lang }

    /** The last song's key: the page asks at every drawing, and hashing a whole song each time was work for nothing. */
    @Volatile private var lastKey: Triple<Lyrics.Song, String, String>? = null
    fun keyOf(song: Lyrics.Song, lang: String): String {
        lastKey?.takeIf { it.first === song && it.second == lang }?.let { return it.third }
        return java.security.MessageDigest.getInstance("SHA-1").digest((song.lines.joinToString("\n") { it.text } + "|" + lang).toByteArray())
            .joinToString("") { "%02x".format(it) }.also { lastKey = Triple(song, lang, it) }
    }

    /** This song's translation for the screen, or null (off, not ready, none). */
    fun of(st: Settings, song: Lyrics.Song): List<String>? {
        if (!st.lyricsTranslate || st.geminiKey.isBlank() || song.lines.isEmpty()) return null
        return got[keyOf(song, target(st))]?.takeIf { l -> l.any { it.isNotBlank() } }
    }

    private fun file(app: com.glasslauncher.tv.GlassApp, key: String) = File(File(app.filesDir, "lyrics-tr").apply { mkdirs() }, "$key.txt")

    /**
     * The song is plainly in [lang] already, told by its writing alone (Arabic, Russian, Japanese, Hindi): nothing to
     * ask Gemini. Persian and Arabic share their letters, so Persian is never told this way, and an Arabic target
     * only when the song has none of Persian's own letters.
     */
    private fun alreadyIn(song: Lyrics.Song, lang: String): Boolean {
        val range = when (lang) { "ar" -> 0x600..0x6FF; "ru" -> 0x400..0x4FF; "hi" -> 0x900..0x97F; "ja" -> 0x3040..0x30FF; else -> return false }
        val letters = song.lines.flatMap { l -> l.text.filter { it.isLetter() }.toList() }
        if (letters.size < 20) return false
        if (lang == "ar" && letters.any { it in "پچژگ" }) return false
        // (Japanese: its own syllables among the Chinese signs are enough.)
        return letters.count { it.code in range } >= letters.size * (if (lang == "ja") 0.3 else 0.6)
    }

    /** Asks for [song]'s translation when it is wanted and not known yet (off the main thread). */
    fun want(app: com.glasslauncher.tv.GlassApp, song: Lyrics.Song) {
        val st = app.settings
        if (!st.lyricsTranslate || st.geminiKey.isBlank() || song.lines.none { it.text.isNotBlank() }) return
        val lang = target(st); val key = keyOf(song, lang)
        // (Another key: what failed with the last one is asked again.)
        st.geminiKey.hashCode().let { if (it != failedWith) { failedWith = it; failed.clear() } }
        if (got.containsKey(key) || (failed[key] ?: 0L) > System.currentTimeMillis() || !asking.add(key)) return
        Bg.io("glass-lyrics-tr") {
            try {
                val f = file(app, key)
                val kept = if (f.exists()) runCatching { JSONArray(f.readText()).let { a -> (0 until a.length()).map { a.optString(it) } } }.getOrNull() else null
                val out = kept ?: (if (alreadyIn(song, lang)) List(song.lines.size) { "" }.also { Glog.i("Lyrics: already in that language (by its writing)") } else null)
                    ?: (if (AiWidget.ready(st.geminiKey) && AiWidget.roomToday()) translate(st.geminiKey, song, lang) else null)?.also { l ->
                        runCatching { f.writeText(JSONArray(l).toString()) }
                        // (The 300 newest songs only.)
                        f.parentFile?.listFiles()?.sortedByDescending { it.lastModified() }?.drop(300)?.forEach { it.delete() }
                    }
                if (out == null) { failed[key] = System.currentTimeMillis() + 10 * 60_000L; return@io }
                kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) { got[key] = out }
            } finally { asking -= key }
        }
    }

    /** The lines in [lang], one per line of the song; all "" when it already is in that language. Null on failure. */
    private fun translate(key: String, song: Lyrics.Song, lang: String): List<String>? {
        val idx = song.lines.indices.filter { song.lines[it].text.isNotBlank() }
        val name = java.util.Locale(lang).getDisplayLanguage(java.util.Locale.ENGLISH).ifBlank { "English" }
        val out = MutableList(song.lines.size) { "" }
        var same = false
        /** One part of the song ([part]: places in [idx]). False when Gemini stopped for the words being a published song's. */
        fun part(part: List<Int>): Boolean {
            val numbered = part.joinToString("\n") { n -> "${n + 1}. ${song.lines[idx[n]].text.trim()}" }
            val prompt = """
                Translate these numbered lines of a song into $name, for subtitles under each line on a TV. Keep the meaning
                and the feeling, natural and short, never longer than needed; keep names as they are. Answer with one
                item for each line: "n" its number and "text" its translation only, never the line itself. If the lines
                are already in $name, set "same" to true and give no items. A line that is only sounds ("oh", "la la")
                gets an empty "text".

                $numbered
            """.trimIndent()
            val schema = JSONObject("""{"type":"OBJECT","properties":{"same":{"type":"BOOLEAN"},"lines":{"type":"ARRAY","items":{"type":"OBJECT",
                "properties":{"n":{"type":"INTEGER"},"text":{"type":"STRING"}},"required":["n","text"]}}},"required":["same","lines"]}""")
            val j = try { JSONObject(AiWidget.generate(key, prompt, schema)) } catch (e: AiWidget.AiError) { if (e.why == "recitation") return false else throw e }
            if (j.optBoolean("same")) { same = true; return true }
            val a = j.optJSONArray("lines") ?: JSONArray()
            // (Each line by its own number: one merged or left out no longer shifts every line after it.)
            for (x in 0 until a.length()) { val o = a.optJSONObject(x) ?: continue; val n = o.optInt("n", 0) - 1
                if (n in idx.indices && n in part) out[idx[n]] = o.optString("text").trim().take(200) }
            return true
        }
        return try {
            val all = idx.indices.toList()
            // (Stopped for being a published song's words: once more, then in two halves, which often pass.)
            if (!part(all) && !part(all)) {
                val half = all.size / 2
                val a = part(all.take(half)); val b = part(all.drop(half))
                if (!a && !b) { Glog.i("Lyrics: Gemini won't translate this song (its words are published ones)"); return null }
            }
            // (A line given back as it was is no translation.)
            idx.forEach { i -> if (out[i].equals(song.lines[i].text.trim(), ignoreCase = true)) out[i] = "" }
            Glog.i("Lyrics: translated into $name (${if (same) "already in it" else "${out.count { it.isNotBlank() }} of ${idx.size} lines"})")
            if (same) MutableList(song.lines.size) { "" } else out
        } catch (e: AiWidget.AiError) { Glog.w("Lyrics: translation didn't come (${e.message})"); null }
        catch (e: Exception) { Glog.w("Lyrics: translation didn't come (${e.javaClass.simpleName})"); null }
    }
}
