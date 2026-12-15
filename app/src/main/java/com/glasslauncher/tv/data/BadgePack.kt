package com.glasslauncher.tv.data

import android.content.Context
import android.os.SystemClock
import androidx.compose.runtime.mutableStateMapOf
import com.glasslauncher.tv.GlassApp
import org.json.JSONArray
import org.json.JSONObject

/**
 * Badge packs (his ask 2026-12-15: there are more shapes of them on the net): the looks people make for Nuvio's stream badges,
 * one JSON file of filters, each a pattern and a picture. Glassio asks a pack for the picture of each word its own badges can
 * say and keeps those few, so a pack is one more look: which badges show stays as chosen, and a word it has no picture for is
 * written. In the setting of a badge's look, a pack is its link.
 */
object BadgePack {
    /** A word's picture. [fill], [edge]: what the pack puts behind and round it (ARGB, 0: nothing). */
    class Pic(val url: String, val fill: Int, val edge: Int)
    internal class Filter(val pattern: String, val pic: Pic)
    /** A pack to choose without typing its link. [sample]: its 4K badge. */
    class Ready(val name: String, val by: String, val sample: String)

    private const val FR = "https://raw.githubusercontent.com/farizmohd70/FR-Badges/main/"
    private const val KIT = "https://raw.githubusercontent.com/jyotiprakash101/nuvio-badge-kit/main/"
    /** The look of a title's badges from the start (the owner's choice): one of [READY]. */
    const val GLOW_BAR = FR + "badges-glow-bar.json"
    /** By link. Both makers' packs are under the MIT licence; they are read from their own pages, nothing of them is in the app. */
    val READY: Map<String, Ready> = if (Store.PLAY) emptyMap() else
        listOf("Glass", "Glass Vibrant", "Frost", "Black & White", "White & Black", "Solid", "Minimal", "Pastel", "Light", "Icon Dark", "Icon Light", "Split", "Text White", "Text Black", "Neon", "Neon Icon", "Glow Bar", "Pixel")
            .associate { n -> val d = if (n == "Glass") "" else "-" + n.replace(" & ", " ").replace(' ', '-'); FR + "badges${d.lowercase()}.json" to Ready(n, "FR-Badges", FR + "Badges$d/4k.png") } +
        listOf("Liquid", "Cinema", "Obsidian", "Line", "Glyph", "Dot", "Enamel", "Keycap", "Prism", "Neon", "Glitch", "Pixel", "VHS").associate { n -> KIT + "${n.lowercase()}.json" to Ready(n, "Badge kit", KIT + "v2/$n/4k.webp") }

    fun isPack(look: String) = !Store.PLAY && look.startsWith("https://")
    fun nameOf(link: String) = READY[link]?.name ?: link.substringBefore('?').substringAfterLast('/').removeSuffix(".json").ifBlank { link.removePrefix("https://") }

    /** What a release's name says for a badge's word, where they differ. */
    private val SAY = mapOf("4K" to "2160p", "DTS:X" to "DTS-X", "DD+" to "DDP", "DD" to "AC3", "DVD" to "DVDRip", "CAM" to "HDCAM CAM")
    private val WORDS = listOf("4K", "1440p", "1080p", "720p", "576p", "480p", "360p", "Dolby Vision", "HDR10+", "HDR10", "HDR", "HLG", "CAM", "7.1", "5.1") + SourceFacts.words()

    /** For each word the first filter that finds it. One that finds any name at all (SDR: whatever isn't called HDR) says nothing about a word. */
    internal fun pictures(filters: List<Filter>): Map<String, Pic> {
        val l = filters.mapNotNull { f -> runCatching { Regex(f.pattern) }.getOrNull()?.takeIf { !it.containsMatchIn("Some Film 2026") }?.let { it to f.pic } }
        return WORDS.mapNotNull { w -> l.firstOrNull { it.first.containsMatchIn(SAY[w] ?: w) }?.let { w to it.second } }.toMap()
    }
    private fun colour(hex: String): Int = hex.trim().removePrefix("#").let { if (it.length == 6) "FF$it" else it }.toLongOrNull(16)?.toInt() ?: 0
    private fun filters(pack: JSONObject): List<Filter> = pack.getJSONArray("filters").let { a -> (0 until a.length()).mapNotNull { a.optJSONObject(it) } }
        .filter { it.optBoolean("isEnabled", true) && it.optString("imageURL").startsWith("https://") }.map { o ->
            val u = o.optString("imageURL")
            // (A drawing (SVG) comes as a picture through wsrv.nl: Android has no decoder for one.)
            val url = if (u.substringBefore('?').endsWith(".svg", true)) "https://wsrv.nl/?output=png&h=96&url=" + java.net.URLEncoder.encode(u, "UTF-8") else u
            Filter(o.optString("pattern"), Pic(url, if (o.optString("tagStyle").equals("filled", true)) colour(o.optString("tagColor")) else 0, colour(o.optString("borderColor"))))
        }

    /** The pictures by pack (its link), then by word. A state: the badges on screen follow. */
    val looks = mutableStateMapOf<String, Map<String, Pic>>()
    private val asked = java.util.concurrent.ConcurrentHashMap<String, Long>()

    /**
     * Blocking: the pack's pictures, from what is kept on the TV, else from its link (again after two weeks). Every badge on
     * screen asks: the link is read once, and after a failure not again for a minute unless the person chose it just [now].
     */
    fun load(app: GlassApp, link: String, now: Boolean = false): Boolean {
        if (looks[link] != null) return true
        val t = SystemClock.elapsedRealtime()
        if (!now && asked[link]?.let { t - it < 60_000 } == true) return false
        asked[link] = t
        val sp = app.getSharedPreferences("badge_packs", Context.MODE_PRIVATE)
        val kept = runCatching { JSONObject(sp.getString(link, null) ?: return@runCatching null) }.getOrNull()
        kept?.getJSONObject("of")?.let { o -> looks[link] = o.keys().asSequence().associateWith { w -> o.getJSONArray(w).let { Pic(it.getString(0), it.getInt(1), it.getInt(2)) } } }
        if (kept != null && System.currentTimeMillis() - kept.optLong("at") < 14 * 86_400_000L) return true
        runCatching { pictures(filters(app.http.json(link, 60_000L))) }.onFailure { Glog.w("Badge pack ${nameOf(link)}", it) }.getOrNull()?.takeIf { it.isNotEmpty() }?.let { l ->
            looks[link] = l
            sp.edit().putString(link, JSONObject().put("at", System.currentTimeMillis()).put("of", JSONObject().apply { l.forEach { (w, p) -> put(w, JSONArray().put(p.url).put(p.fill).put(p.edge)) } }).toString()).apply()
        }
        return looks[link] != null
    }
}
