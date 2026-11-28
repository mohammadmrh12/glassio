package com.glasslauncher.tv.data

/**
 * A look as one piece of text, to hand from one person to another (his ask; no server: the code holds the settings
 * themselves, so it is long: it travels as a QR code or through *Manage from phone*, copied and pasted).
 *
 * Only how Glassio looks: the theme and glass, colours, the dock's shape and the floating icons, the island's and the
 * large clock's look. Never an account, a key, an address, a list of apps or anything a person typed.
 * "GL1-" + the settings as JSON, deflated, in URL-safe base64.
 */
object ThemeCode {
    const val PREFIX = "GL1-"
    private val NOT = setOf("dockOrder", "lang", "settingsIcon", "settingsIconNuvio")
    private val DOCK = setOf("dockStrip", "dockTiles", "dockGlassOff", "dockColumns", "dockScale", "dockFit", "dockPos", "dockHide", "dockStyle")
    private val MORE = setOf("videoGlass", "heroDots", "islandStyle", "islandScale", "islandOffset", "islandAttached", "islandBars", "islandArt", "islandTitle",
        "islandProgress", "islandMarquee", "islandOpenInfo", "islandOpenMarquee")

    /** A setting a code may carry. */
    fun carries(k: String): Boolean = k !in NOT && (PeerSync.groupOf(k) == "look" || k in DOCK || k in MORE ||
        (k.startsWith("tiles") && k.length > 5 && k[5].isUpperCase()) || (k.startsWith("bgClock") && (k.length == 7 || k[7].isUpperCase())))

    // (Each value under its kind, "b" / "i" / "f" / "s": JSON writes 1.0 as 1, and a whole number put where a setting
    // keeps a decimal one closed Glassio when it was read.)
    fun encode(values: Map<String, Any>): String {
        val kinds = mapOf("b" to org.json.JSONObject(), "i" to org.json.JSONObject(), "f" to org.json.JSONObject(), "s" to org.json.JSONObject())
        values.toSortedMap().forEach { (k, v) -> when (v) { is Boolean -> kinds.getValue("b").put(k, v); is Int -> kinds.getValue("i").put(k, v)
            is Float -> kinds.getValue("f").put(k, v.toDouble()); is String -> kinds.getValue("s").put(k, v) } }
        val j = org.json.JSONObject(); kinds.forEach { (n, o) -> if (o.length() > 0) j.put(n, o) }
        val raw = j.toString().toByteArray(Charsets.UTF_8)
        val out = java.io.ByteArrayOutputStream()
        java.util.zip.DeflaterOutputStream(out, java.util.zip.Deflater(9, true)).use { it.write(raw) }
        return PREFIX + java.util.Base64.getUrlEncoder().withoutPadding().encodeToString(out.toByteArray())
    }

    /** The settings in [code], only the ones a code may carry, each in its own kind; null when it isn't a code. */
    fun decode(code: String): Map<String, Any>? = runCatching {
        val c = code.trim().filterNot { it.isWhitespace() }
        if (!c.startsWith(PREFIX) || c.length > 20_000) return null
        val bytes = java.util.Base64.getUrlDecoder().decode(c.removePrefix(PREFIX))
        val raw = java.util.zip.InflaterInputStream(bytes.inputStream(), java.util.zip.Inflater(true)).use { s ->
            val buf = java.io.ByteArrayOutputStream(); val b = ByteArray(4096)
            while (true) { val n = s.read(b); if (n < 0) break; buf.write(b, 0, n); if (buf.size() > 200_000) return null }
            buf.toByteArray()
        }
        val j = org.json.JSONObject(String(raw, Charsets.UTF_8))
        val out = HashMap<String, Any>()
        fun each(kind: String, take: (org.json.JSONObject, String) -> Any?) {
            val o = j.optJSONObject(kind) ?: return
            for (k in o.keys()) if (carries(k)) runCatching { take(o, k) }.getOrNull()?.let { out[k] = it }
        }
        each("b") { o, k -> o.getBoolean(k) }
        each("i") { o, k -> o.getInt(k) }
        each("f") { o, k -> o.getDouble(k).toFloat() }
        each("s") { o, k -> o.getString(k).takeIf { it.length <= 200 } }
        out.takeIf { it.isNotEmpty() }
    }.getOrNull()

    /** This TV's (this profile's) look as a code. */
    fun make(st: Settings): String = encode(st.savedOf(::carries))

    /** Takes [code]'s look: its settings set, every other look setting back to its default (as the sender has it). How many it set, or -1. */
    fun use(st: Settings, code: String): Int {
        val put = decode(code) ?: return -1
        val remove = st.savedOf(::carries).keys - put.keys
        st.applyRemote(put, remove)
        com.glasslauncher.tv.ui.GlassTint.apply(st)
        return put.size
    }
}
