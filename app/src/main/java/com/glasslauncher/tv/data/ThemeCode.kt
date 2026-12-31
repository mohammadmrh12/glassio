package com.glasslauncher.tv.data

/**
 * A look as one piece of text, to hand from one person to another (his ask; no server: the code holds the settings
 * themselves, so it is long: it travels as a QR code or through *Manage from phone*, copied and pasted).
 *
 * Only how Glassio looks: the theme and glass, colours, the dock's shape and the floating icons, the island's and the
 * large clock's look. Never an account, a key, an address, a list of apps or anything a person typed.
 * "GL1-" + the settings as JSON, deflated, in URL-safe base64; "GL2-" and "GL3-": the short ones, see below.
 */
object ThemeCode {
    const val PREFIX = "GL1-"
    private val NOT = setOf("dockOrder", "lang", "settingsIcon", "settingsIconNuvio")
    private val DOCK = setOf("dockStrip", "dockTiles", "dockGlassOff", "dockColumns", "dockScale", "dockFit", "dockPos", "dockHide", "dockStyle")
    private val MORE = setOf("videoGlass", "heroDots", "islandStyle", "islandScale", "islandOffset", "islandAttached", "islandBars", "islandArt", "islandTitle",
        "islandProgress", "islandMarquee", "islandOpenInfo", "islandOpenMarquee", "skinColor", "skinAlpha", "skinPlain", "focusLook", "focusInk")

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

    // ---- The short code (his ask, from another launcher's: a code a person can read off the TV and type). ----
    // The same settings, packed: each one a number from [TABLE] instead of its name, its value in one to three bytes
    // (a text value as a number from [WORDS]), then letters and digits in groups of five. About 130 characters for a
    // look with forty settings set, against ~900 for the long one. Still no server: the code is the look itself.
    // A code leaves out what is the default anyway. "GL2-": the defaults of before 6.3 (with the long code, all there was),
    // "GL3-": today's. So an old code still gives the look it was made from, and an older Glassio refuses a new one
    // in place of showing another look.
    const val SHORT = "GL2-"
    const val NEW = "GL3-"
    /** Settings the one colour replaced: a new code leaves them out (an old code may still carry them). */
    private val OLD = setOf("tilesColor", "tilesGlassTint", "tilesAlpha", "tilesFocus", "tilesRimIcon", "focusPlate", "glassColor", "glassColorAmount", "bgClockDateWhite")
    /** **Only ever added to at the end**: a setting's place here is its number in every code made so far. */
    internal val TABLE = listOf(
        "theme", "glass", "glassTint", "blurRadius", "tileStyle", "tileBacking", "tileLift", "tileZoom", "dockStyle", "menuStyle", "panelStyle",
        "focusColor", "focusLook", "skinColor", "skinAlpha", "skinPlain", "heroButtonLook", "carouselShade", "stagePageBg", "glow", "glowSize",
        "cornerRadius", "squareCorners", "boldText", "settingsAccent", "settingsFrame", "logoWhite", "edgeBounce", "iconPack",
        "dockStrip", "dockTiles", "dockGlassOff", "dockColumns", "dockScale", "dockFit", "dockPos", "dockHide",
        "videoGlass", "heroDots", "islandStyle", "islandScale", "islandOffset", "islandAttached", "islandBars", "islandArt", "islandTitle",
        "islandProgress", "islandMarquee", "islandOpenInfo", "islandOpenMarquee",
        "tilesClock", "tilesEverywhere", "tilesFill", "tilesFillRow", "tilesGap", "tilesGlowAmount", "tilesLogoGlow", "tilesShape", "tilesSheen",
        "tilesSheenAmount", "tilesSide", "tilesSize", "tilesTopBar", "tilesUp",
        "bgClock", "bgClockGlass", "bgClockOffset", "bgClockSize", "bgClockStyle", "bgClockTall",
        // (Old ones, so a long code can be read out as a short one too.)
        "tilesColor", "tilesGlassTint", "tilesAlpha", "tilesFocus", "tilesRimIcon", "focusPlate", "glassColor", "glassColorAmount",
        "focusInk", "bgClockAnalog", "bgClockAnalogPos",
        "waterBlur", "iconRefract", "glassSheen", "tilesPanel",
        "shadeStrength", "shadeTint", "heroLayout", "comfyStyle", "comfyPos", "comfySynopsis", "heroCast", "heroCastPhotos", "heroServices",
        "fontFace", "textSize",
        "badgeStyle", "badgeCorners", "badgeSize", "badgeKinds", "posterInfo", "posterBadgeStyle", "posterBadgeSize", "posterKinds", "posterScores", "badgePlace",
        "posterInk",
        "libraryGlow", "libraryGlowSize", "libraryFocus", "libraryBorder",
    )
    /** **Only ever added to at the end**, like [TABLE]: the text values a look usually has. */
    internal val WORDS = listOf(
        "", "none", "auto", "theme", "on", "off", "liquid", "water", "water_still", "clear", "amoled", "bow", "glass", "light", "dark", "deepen", "rim", "rimIcon",
        "square", "round", "wide", "logo", "bottom", "center", "left", "right", "still", "white", "tile", "icon", "color", "art", "bent", "carousel", "glassio", "grey",
        "circle", "burgundy", "green", "purple", "black", "charcoal", "cream", "red", "rose", "pink", "orange", "brown", "gold", "yellow", "lime", "forest", "teal",
        "petrol", "sky", "blue", "navy", "indigo", "picture", "sliders", "hello", "dots", "line", "pill", "numbers",
        "compact", "comfortable", "full", "backdrop", "tl", "cl", "bl", "tr", "cr", "br", "rotate", "grouped", "each", "2", "4", "8",
        "inter", "manrope", "dmsans", "outfit", "figtree", "readex",
        "outline", "colour", "text", "scores", "facts", "play", "services", "comfortaa",
        "lift", "border",
    )
    private const val ALPHABET = "0123456789ABCDEFGHJKMNPQRSTVWXYZ"

    private fun java.io.ByteArrayOutputStream.num(v: Int) { var n = (v shl 1) xor (v shr 31); while (n and 0x7F.inv() != 0) { write((n and 0x7F) or 0x80); n = n ushr 7 }; write(n) }
    private fun java.io.ByteArrayOutputStream.text(s: String) { val b = s.toByteArray(Charsets.UTF_8); write(b.size.coerceAtMost(200)); write(b, 0, b.size.coerceAtMost(200)) }

    /** [values] as a short code: "GL2-XXXXX-XXXXX-…". */
    fun encodeShort(values: Map<String, Any>, prefix: String = SHORT): String {
        val out = java.io.ByteArrayOutputStream()
        values.entries.sortedWith(compareBy({ e -> TABLE.indexOf(e.key).let { n -> if (n < 0) Int.MAX_VALUE else n } }, { e -> e.key })).forEach { (k, v) ->
            val kind = when (v) { is Boolean -> if (v) 1 else 0; is Int -> 2; is Float -> 3; is String -> 4; else -> return@forEach }
            // (A text too long for its length byte is left out whole, never cut.)
            if ((v is String && v.toByteArray(Charsets.UTF_8).size > 200) || k.toByteArray(Charsets.UTF_8).size > 200) return@forEach
            val at = TABLE.indexOf(k)
            // One byte a setting: its kind in the top three bits; its number in the rest (31: its name follows).
            out.write((kind shl 5) or (if (at in 0..30) at else 31))
            if (at > 30) out.write(at - 31) else if (at < 0) { out.write(255); out.text(k) }
            when (v) {
                is Int -> out.num(v)
                is Float -> out.num(Math.round(v * 100f))
                is String -> { val w = WORDS.indexOf(v); if (w >= 0) out.write(w) else { out.write(255); out.text(v) } }
                else -> {}
            }
        }
        val raw = out.toByteArray()
        // A check byte at the end: a mistyped character is "not a theme code", never another look.
        val all = raw + (raw.fold(7) { a, b -> (a * 31 + (b.toInt() and 0xFF)) and 0xFF }).toByte()
        val sb = StringBuilder(); var acc = 0; var bits = 0
        for (b in all) { acc = (acc shl 8) or (b.toInt() and 0xFF); bits += 8; while (bits >= 5) { bits -= 5; sb.append(ALPHABET[(acc shr bits) and 31]) }; acc = acc and ((1 shl bits) - 1) }
        if (bits > 0) sb.append(ALPHABET[(acc shl (5 - bits)) and 31])
        return prefix + sb.chunked(5).joinToString("-")
    }

    /** A short code's settings; null when it isn't one (or a character is wrong). Typed loosely: small letters, O for 0, I or L for 1, spaces and dashes anywhere. */
    fun decodeShort(code: String): Map<String, Any>? = runCatching {
        val c = code.trim().uppercase()
        if (c.take(3) != "GL2" && c.take(3) != "GL3") return null
        val body = c.substring(3).filter { it.isLetterOrDigit() }.map { when (it) { 'O' -> '0'; 'I', 'L' -> '1'; 'U' -> 'V'; else -> it } }
        if (body.isEmpty() || body.size > 4000) return null
        val bytes = java.io.ByteArrayOutputStream(); var acc = 0; var bits = 0
        for (ch in body) { val v = ALPHABET.indexOf(ch); if (v < 0) return null; acc = (acc shl 5) or v; bits += 5; if (bits >= 8) { bits -= 8; bytes.write((acc shr bits) and 0xFF); acc = acc and ((1 shl bits) - 1) } }
        val all = bytes.toByteArray(); if (all.size < 2) return null
        val raw = all.copyOf(all.size - 1)
        if ((raw.fold(7) { a, b -> (a * 31 + (b.toInt() and 0xFF)) and 0xFF }).toByte() != all.last()) return null
        var i = 0
        fun byte() = raw[i++].toInt() and 0xFF
        fun num(): Int { var n = 0; var s = 0; while (true) { val b = byte(); n = n or ((b and 0x7F) shl s); if (b and 0x80 == 0) break; s += 7 }; return (n ushr 1) xor -(n and 1) }
        fun text(): String { val n = byte(); val s = String(raw, i, n, Charsets.UTF_8); i += n; return s }
        val out = HashMap<String, Any>()
        while (i < raw.size) {
            val head = byte(); val kind = head shr 5; val at = head and 31
            val key = if (at < 31) TABLE.getOrNull(at) else { val x = byte(); if (x == 255) text() else TABLE.getOrNull(x + 31) }
            val v: Any = when (kind) { 0 -> false; 1 -> true; 2 -> num(); 3 -> num() / 100f; 4 -> { val w = byte(); if (w == 255) text() else WORDS.getOrNull(w) ?: Unit }; else -> return null }
            // (A setting or a word this Glassio doesn't know, from a newer one: passed over.)
            if (key != null && v != Unit && carries(key)) out[key] = v
        }
        out.takeIf { it.isNotEmpty() }
    }.getOrNull()

    /** This TV's (this profile's) look as a code: the short one. */
    // (Without the saved values that are the default again: whoever takes the code gets the default for what it leaves out.)
    fun make(st: Settings): String = make(st.savedOf { carries(it) && it !in OLD } + ("skinColor" to st.skinColor), st::defaultOf)
    /** [saved]: the look's settings as they are kept; [now]: today's default of one, null when it isn't known. */
    internal fun make(saved: Map<String, Any>, now: (String) -> Any?): String {
        // (A TV from before 6.3 has every setting saved whose default changed then: told against the defaults of before, its code stays short.)
        val was = OldDefaults.ALL.filterKeys(::carries)
        val old = saved.keys.containsAll(was.keys)
        return encodeShort(saved.filter { (k, v) ->
            // (The colour always: a code without it reads as one from before the one colour, and is merged from old settings.)
            if (k == "skinColor") return@filter true
            val d = (if (old) was[k] else null) ?: now(k) ?: return@filter true
            if (v is Float && d is Float) kotlin.math.abs(v - d) > 0.004f else v != d
        }, if (old) SHORT else NEW)
    }
    /** The same look as the long code of before (a Glassio older than the short one only takes that). */
    fun makeLong(st: Settings): String = encode(st.savedOf(::carries))

    /** [code]'s whole look: its settings, and what a code from before 6.3 left out as the default was then. */
    fun read(code: String): Map<String, Any>? {
        val put = decodeShort(code) ?: decode(code) ?: return null
        return if (code.trim().startsWith("GL3", true)) put else OldDefaults.missing(put.keys).filterKeys(::carries) + put
    }
    /** Takes [code]'s look: its settings set, every other look setting back to its default (as the sender has it). False: not a code. */
    fun use(st: Settings, code: String): Boolean {
        val put = read(code) ?: return false
        val remove = st.savedOf(::carries).keys - put.keys
        st.applyRemote(put, remove)
        com.glasslauncher.tv.ui.GlassTint.apply(st)
        return true
    }
}
