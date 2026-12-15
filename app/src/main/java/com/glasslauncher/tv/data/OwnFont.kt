package com.glasslauncher.tv.data

import android.content.Context
import com.glasslauncher.tv.GlassApp
import com.glasslauncher.tv.ui.Faces
import java.io.File
import java.io.InputStream

/**
 * A font of the person's own (Settings → Look, menu & widgets → *Your font*): one .ttf / .otf at a time, kept in
 * files/fonts/own. Sent from the phone page, or copied from the TV's storage (Download, Fonts, a USB drive) through TV
 * access: Glassio can't read those folders itself (Android 11+), and Google TV has no file picker (OPEN_DOCUMENT goes
 * to a stub there, seen on the Streamer). Not in backups, like the other files: elsewhere *Your font* reads as Inter.
 */
object OwnFont {
    private const val MAX = 30L * 1024 * 1024

    fun file(ctx: Context) = File(ctx.filesDir, "fonts/own")

    /** Saves a font read from [input] ([len] bytes) and puts it in use. Blocking; says what happened. */
    fun save(app: GlassApp, input: InputStream, len: Long): String {
        require(len > 0) { "Empty file" }
        require(len <= MAX) { "Fonts up to 30 MB" }
        val f = file(app); f.parentFile?.mkdirs()
        val part = File(f.parentFile, "own.part")
        try {
            var left = len
            part.outputStream().buffered(64 * 1024).use { o ->
                val buf = ByteArray(64 * 1024)
                while (left > 0) { val n = input.read(buf, 0, minOf(buf.size.toLong(), left).toInt()); if (n < 0) break; o.write(buf, 0, n); left -= n }
            }
            if (left > 0) error("The upload stopped before the end")
            if (!isFont(part)) error("Not a font: use a .ttf or .otf file")
            f.delete(); check(part.renameTo(f)) { "Couldn't save the font" }
        } finally { part.delete() }
        android.os.Handler(android.os.Looper.getMainLooper()).post { Faces.changed(); app.settings.fontFace = Faces.OWN }
        return "Your font is saved and in use"
    }

    /** A TrueType / OpenType file (by its first four bytes) that Android loads. */
    fun isFont(f: File): Boolean {
        val tag = runCatching { f.inputStream().use { val b = ByteArray(4); if (it.read(b) == 4) String(b, Charsets.ISO_8859_1) else "" } }.getOrDefault("")
        if (tag != "\u0000\u0001\u0000\u0000" && tag != "true" && tag != "OTTO" && tag != "ttcf") return false
        return runCatching { android.graphics.Typeface.Builder(f).build() != null }.getOrDefault(false)
    }

    /** A variable font (it has a weight axis table, `fvar`), read from its table list. A collection (.ttc) counts as not. */
    fun variable(f: File): Boolean = runCatching {
        java.io.RandomAccessFile(f, "r").use { r ->
            r.seek(4); val n = r.readUnsignedShort().coerceAtMost(200); r.seek(12)
            val tag = ByteArray(4)
            (0 until n).any { r.readFully(tag); r.skipBytes(12); String(tag, Charsets.ISO_8859_1) == "fvar" }
        }
    }.getOrDefault(false)

    /** The font files on the TV's storage (Download, Fonts, Documents, USB drives), read through TV access. */
    fun onTv(app: GlassApp): Result<List<String>> = LocalShell.run(app,
        "for d in /sdcard/Download /sdcard/Fonts /sdcard/Documents /storage/*-*; do [ -d \"\$d\" ] && " +
            "find \"\$d\" -maxdepth 4 -type f \\( -iname '*.ttf' -o -iname '*.otf' \\) 2>/dev/null; done | head -60")
        .map { out -> out.lines().map { it.trim() }.filter { it.startsWith("/") }.sortedBy { it.substringAfterLast('/').lowercase() } }

    /** Copies one of [onTv]'s files into Glassio (the shell puts it in Glassio's own folder) and puts it in use. */
    fun fromTv(app: GlassApp, path: String): String {
        val drop = File(app.getExternalFilesDir(null) ?: error("The TV's storage isn't ready"), "font-in")
        drop.delete()
        fun q(s: String) = "'" + s.replace("'", "'\\''") + "'"
        LocalShell.run(app, "cp ${q(path)} ${q(drop.absolutePath)} && chmod 666 ${q(drop.absolutePath)}").getOrElse {
            error("TV access is needed to read the TV's storage: send the font from the phone page instead")
        }
        check(drop.isFile) { "Couldn't copy the font" }
        return try { drop.inputStream().use { save(app, it, drop.length()) } } finally { drop.delete() }
    }

    fun remove(app: GlassApp) {
        file(app).delete(); Faces.changed()
        if (app.settings.fontFace == Faces.OWN) app.settings.fontFace = "inter"
    }
}
