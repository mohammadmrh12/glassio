package com.glasslauncher.tv.data

import android.content.Context
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf

/**
 * What a title's best source is, as badges: its resolution, HDR, kind of release, sound, size and the add-on (his ask
 * 2026-12-15). Read from the source's own words when [BestSource] finds it and kept on the TV for two days, so a title's badges
 * are there at once the next time and its add-ons aren't asked again. Facts only, never the source's address: it can carry the
 * person's own key of a service.
 */
object SourceFacts {
    /** [of]: what it says, by kind (res, hdr, rel, audio, codec, size, addon, in this order); empty: no source fits. [rules]: what it was chosen by ([Search.rules]). */
    class Facts(val at: Long, val rules: Int, val of: Map<String, String>)
    private val kept = mutableStateMapOf<String, Facts>()
    /** The rules as they are now (0: not known yet, right after the start). Another profile's add-ons, or rules changed since: what was found by others isn't shown. */
    val now = mutableIntStateOf(0)
    private fun sp(ctx: Context) = ctx.getSharedPreferences("source_facts", Context.MODE_PRIVATE)

    private fun rx(p: String) = Regex("(?i)(?<![a-z0-9])(?:$p)(?![a-z0-9])")
    private val DV = rx("dv|dovi|dolby[ ._-]*vision")
    private val HDR10P = Regex("(?i)(?<![a-z0-9])hdr10(?:\\+|p(?:lus)?(?![a-z0-9]))")
    private val HDR10 = rx("hdr10"); private val HDR = rx("hdr"); private val HLG = rx("hlg")
    private val RELEASE = listOf("REMUX" to rx("(?:bd|uhd)?[ ._-]?remux"), "BluRay" to rx("blu-?ray|bdrip|brrip|bdmv"), "WEB-DL" to rx("web[ ._-]?dl"), "WEBRip" to rx("web[ ._-]?rip"),
        "WEB" to rx("web"), "HDTV" to rx("hdtv"), "DVD" to rx("dvd(?:rip)?"))
    private val AUDIO = listOf("Dolby Atmos" to rx("atmos"), "DTS:X" to rx("dts[-: ._]?x"), "TrueHD" to rx("true-?hd"), "DTS-HD MA" to rx("dts[ ._-]?hd[ ._-]*ma(?:ster)?"), "DTS-HD" to rx("dts[ ._-]?hd"),
        "DD+" to Regex("(?i)(?<![a-z0-9])(?:ddp|dd\\+|e-?ac-?3)"), "DTS" to rx("dts"), "DD" to Regex("(?i)(?<![a-z0-9])(?:dd(?=[ .]?[257]\\.[01])|ac-?3)"))
    private val CHANNELS = Regex("(?i)(?<![0-9])(?<![0-9]\\.)([57]\\.1)(?![0-9])(?!\\s*(?:gb|gib|mb|mib))")
    private val CODEC = listOf("AV1" to rx("av1"), "HEVC" to rx("hevc|[hx][ .]?265"), "H.264" to rx("avc|[hx][ .]?264"))

    /** Do these words name a kind of release ("…2014.1080p.BluRay…")? */
    internal fun isRelease(line: String) = RELEASE.any { it.second.containsMatchIn(line) }

    /** What a release, a sound and a codec are called here (a badge pack is asked for a picture of each). */
    internal fun words(): List<String> = (RELEASE + AUDIO + CODEC).map { it.first }

    /** The badges of a source, from its words. [dv]: this TV shows Dolby Vision (without it, what else the file has is said). */
    internal fun read(text: String, quality: Int, bytes: Long, cam: Boolean, addon: String, dv: Boolean): Map<String, String> {
        val out = LinkedHashMap<String, String>()
        if (quality > 0) out["res"] = if (quality >= 2160) "4K" else "${quality}p"
        val hdr = when { HDR10P.containsMatchIn(text) -> "HDR10+"; HDR10.containsMatchIn(text) -> "HDR10"; HDR.containsMatchIn(text) -> "HDR"; HLG.containsMatchIn(text) -> "HLG"; else -> "" }
        (if (DV.containsMatchIn(text) && (dv || hdr.isBlank())) "Dolby Vision" else hdr).let { if (it.isNotBlank()) out["hdr"] = it }
        (if (cam) "CAM" else RELEASE.firstOrNull { it.second.containsMatchIn(text) }?.first)?.let { out["rel"] = it }
        val sound = AUDIO.firstOrNull { it.second.containsMatchIn(text) }?.first.orEmpty()
        val ch = if (sound == "Dolby Atmos" || sound == "DTS:X") "" else CHANNELS.find(text)?.groupValues?.get(1).orEmpty()
        listOf(sound, ch).filter { it.isNotBlank() }.joinToString(" ").let { if (it.isNotBlank()) out["audio"] = it }
        CODEC.firstOrNull { it.second.containsMatchIn(text) }?.let { out["codec"] = it.first }
        if (bytes > 0) out["size"] = Search.sizeText(bytes)
        addon.lines().first().trim().take(24).let { if (it.isNotBlank()) out["addon"] = it }
        return out
    }

    /** Blocking: what was kept, read once as Glassio starts. */
    fun load(ctx: Context) {
        val all = sp(ctx).all.mapNotNull { (id, v) -> parse(v as? String ?: return@mapNotNull null)?.let { id to it } }
        // (A title whose sources were looked for long ago is only asked about again when it shows.)
        kept.putAll(all)
        if (all.size > 900) sp(ctx).edit().apply { all.sortedBy { it.second.at }.take(all.size - 600).forEach { (id, _) -> remove(id); kept.remove(id) } }.apply()
    }
    private fun parse(v: String): Facts? = v.split('\t').let { p -> p[0].toLongOrNull()?.let { at -> Facts(at, p.getOrNull(1)?.toIntOrNull() ?: 0, p.drop(1).filter { '=' in it }.associate { it.substringBefore('=') to it.substringAfter('=') }) } }

    /** [src] null: no source fits. [whole]: every add-on answered. With one missing it counts for half an hour, and never in place of what all of them gave. */
    internal fun put(ctx: Context, id: String, rules: Int, src: Search.Source?, whole: Boolean) {
        if (!whole && (src == null || kept[id]?.rules == rules)) return
        val f = Facts(System.currentTimeMillis() - (if (whole) 0L else KEEP - 1_800_000L), rules, src?.verdict?.says.orEmpty())
        kept[id] = f
        sp(ctx).edit().putString(id, (listOf("${f.at}", "$rules") + f.of.map { (k, v) -> "$k=${v.replace('\t', ' ')}" }).joinToString("\t")).apply()
    }

    private const val KEEP = 48 * 3600_000L
    fun of(id: String): Facts? = kept[id]?.takeIf { now.intValue == 0 || it.rules == now.intValue }
    /** Known by these [rules], and not old: two days, half a day for a cinema recording or none at all (a better one comes any day). */
    fun fresh(id: String, rules: Int): Boolean = kept[id]?.let { it.rules == rules && System.currentTimeMillis() - it.at < (if (it.of.isEmpty() || it.of["rel"] == "CAM") KEEP / 4 else KEEP) } == true
}
