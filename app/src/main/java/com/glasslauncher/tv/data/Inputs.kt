package com.glasslauncher.tv.data

import android.content.Context
import android.content.Intent
import kotlinx.coroutines.flow.MutableStateFlow

/**
 * The TV's inputs (HDMI) and what is plugged into them, found on their own.
 *
 * - On a TV (Android TV built into the screen, e.g. TCL): the TV's own list of inputs. A device that answers on
 *   HDMI-CEC shows with its own name (PlayStation 5, Apple TV…) in place of "HDMI 2". Opening one switches the
 *   screen to it; Home on the remote comes back to Glassio.
 * - On a box plugged into a TV (Google TV Streamer): the devices on the HDMI-CEC bus, read from the box's CEC
 *   service. Opening one asks the TV to switch to it (CEC "routing change"); Home brings the TV back to the box.
 *   Not every TV follows a switch asked for by another device (some LG TVs don't).
 *
 * Inputs can also sit in the dock as icons (pkg "input:…"), moved, hidden and given their own icon like apps.
 */
object Inputs {
    data class Input(val id: String, val label: String, val port: Int)

    const val PREFIX = "input:"
    val list = MutableStateFlow<List<Input>>(emptyList())
    /** When Glassio last switched the TV away (the box then brings it back on Home). */
    @Volatile var awayAt = 0L

    fun isInput(pkg: String) = pkg.startsWith(PREFIX)
    /** The dock's Inputs icon (Settings → Menu & themes → TV inputs). */
    const val DOCK_PKG = "inputs:all"

    /** The Inputs icon's page: shown inputs in your order (hidden ones left out unless [withHidden]). */
    fun forPage(st: com.glasslauncher.tv.data.Settings, withHidden: Boolean = false): List<Input> {
        val order = st.inputsOrder
        val hidden = st.inputsHidden.toSet()
        return list.value.filter { withHidden || (PREFIX + it.id) !in hidden }
            .sortedBy { order.indexOf(PREFIX + it.id).let { i -> if (i < 0) 999 else i } }
    }

    /** The Inputs icon's picture: a screen with a plug going into it. */
    fun dockIcon(): android.graphics.Bitmap {
        val w = 640; val h = 360
        // (Drawn at half size: a tile is ~230 px wide, and a 640 px picture shrunk to a third had stepped edges.)
        val b = android.graphics.Bitmap.createBitmap(w / 2, h / 2, android.graphics.Bitmap.Config.ARGB_8888)
        val c = android.graphics.Canvas(b).apply { scale(0.5f, 0.5f) }
        val p = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFFFFFFF.toInt(); style = android.graphics.Paint.Style.STROKE
            strokeWidth = 13f; strokeJoin = android.graphics.Paint.Join.ROUND; strokeCap = android.graphics.Paint.Cap.ROUND }
        c.drawRoundRect(w * 0.30f, h * 0.18f, w * 0.70f, h * 0.62f, 18f, 18f, p)
        c.drawLine(w * 0.42f, h * 0.76f, w * 0.58f, h * 0.76f, p)
        c.drawLine(w * 0.50f, h * 0.62f, w * 0.50f, h * 0.76f, p)
        // An arrow going in.
        c.drawLine(w * 0.40f, h * 0.40f, w * 0.56f, h * 0.40f, p)
        c.drawLine(w * 0.50f, h * 0.32f, w * 0.57f, h * 0.40f, p)
        c.drawLine(w * 0.50f, h * 0.48f, w * 0.57f, h * 0.40f, p)
        return b
    }

    /** Blocking. Reads the inputs again (TV list, else CEC devices through the TV's debugging connection). */
    /**
     * The inputs found last time, straight away (kept on the TV): after the TV was off, its CEC list is empty for a
     * while and the PlayStation icon left the dock until it was read again.
     */
    fun load(ctx: Context) {
        if (list.value.isNotEmpty()) return
        val saved = ctx.getSharedPreferences("glass_inputs", Context.MODE_PRIVATE).getString("list", "").orEmpty()
        val l = saved.lines().mapNotNull { ln -> ln.split('\t').takeIf { it.size == 3 }?.let { Input(it[0], it[1], it[2].toIntOrNull() ?: 0) } }
        if (l.isNotEmpty()) list.value = l
    }

    private fun save(ctx: Context, l: List<Input>) =
        ctx.getSharedPreferences("glass_inputs", Context.MODE_PRIVATE).edit().putString("list", l.joinToString("\n") { "${it.id}\t${it.label}\t${it.port}" }).apply()

    fun refresh(ctx: Context): List<Input> {
        load(ctx)
        val found = runCatching { tvInputs(ctx) }.getOrDefault(emptyList()).ifEmpty { runCatching { cecDevices(ctx) }.getOrDefault(emptyList()) }
        // Nothing answering just now (the TV or the device waking up): the ones known stay.
        val l = found.ifEmpty { list.value }
        if (l != list.value) { list.value = l; save(ctx, l) } else if (found.isNotEmpty()) save(ctx, l)
        // Devices switched through the TV's shell: its quick connection is kept open, so a switch goes out at once.
        if (l.any { it.id.startsWith("cec:") }) LocalShell.warm(ctx)
        return l
    }

    private fun tvInputs(ctx: Context): List<Input> {
        val tm = ctx.getSystemService(Context.TV_INPUT_SERVICE) as? android.media.tv.TvInputManager ?: return emptyList()
        val all = tm.tvInputList
        val hdmi = all.filter { it.type == android.media.tv.TvInputInfo.TYPE_HDMI }
        val out = mutableListOf<Input>()
        val ports = hdmi.filter { it.parentId == null }
        ports.forEachIndexed { i, p ->
            val name = runCatching { p.loadCustomLabel(ctx)?.toString() }.getOrNull()?.takeIf { it.isNotBlank() }
                ?: runCatching { p.loadLabel(ctx).toString() }.getOrDefault("HDMI ${i + 1}")
            // The device answering on that port (CEC), by its own name; else the port itself.
            val child = hdmi.firstOrNull { it.parentId == p.id }
            if (child != null) {
                val dev = runCatching { child.loadLabel(ctx).toString() }.getOrDefault(name).ifBlank { name }
                out += Input("tv:${child.id}", dev, i + 1)
            } else out += Input("tv:${p.id}", name, i + 1)
        }
        return out
    }

    private val devRe = Regex("""logical_address:\s*0x([0-9a-fA-F]+)\s+device_type:\s*(\d+).*?display_name:\s*(.*?)\s+power_status:.*?physical_address:\s*0x([0-9a-fA-F]+)""")

    private fun cecDevices(ctx: Context): List<Input> {
        val out = LocalShell.run(ctx, "dumpsys hdmi_control").getOrNull() ?: return emptyList()
        // This box's own address (its "mDeviceInfo" line) and the TV (address 0) are left out.
        val own = Regex("""mDeviceInfo:.*?logical_address:\s*0x([0-9a-fA-F]+)""").find(out)?.groupValues?.get(1)?.toIntOrNull(16)
        val section = out.substringAfter("mDeviceInfos:", "").substringBefore("\n  m", "")
        return devRe.findAll(section.ifBlank { out }).mapNotNull { m ->
            val la = m.groupValues[1].toInt(16)
            val pa = m.groupValues[4].toInt(16)
            if (la == 0 || la == own || la == 15) return@mapNotNull null
            val port = (pa shr 12) and 0xF
            val name = m.groupValues[3].trim().ifBlank { "HDMI $port" }
            Input("cec:$la:$pa", name, port)
        }.distinctBy { it.id }.sortedBy { it.port }.toList()
    }

    /** Switches the screen to [id]. True when it was asked. */
    fun open(ctx: Context, id: String): Boolean {
        val raw = id.removePrefix(PREFIX)
        awayAt = System.currentTimeMillis()
        return if (raw.startsWith("tv:")) {
            val inputId = raw.removePrefix("tv:")
            val uri = android.media.tv.TvContract.buildChannelUriForPassthroughInput(inputId)
            val view = Intent(Intent.ACTION_VIEW, uri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            val mode = (ctx.applicationContext as? com.glasslauncher.tv.GlassApp)?.settings?.inputPlayer ?: "auto"
            // The TV's own app shows the input (Android TV / Google TV). TVs on plain Android (AOSP boards with their
            // own UI, no Live TV app) have nothing that takes it, and the input didn't open: Glassio shows it itself.
            val tvApp = mode != "glassio" && runCatching { ctx.packageManager.resolveActivity(view, 0) != null }.getOrDefault(false)
            if (tvApp && runCatching { ctx.startActivity(view) }.onFailure { Glog.w("Input $raw", it) }.isSuccess) return true
            if (mode == "tv") { Glog.w("Input $raw: no TV app opens inputs"); return false }
            runCatching {
                ctx.startActivity(Intent(ctx, com.glasslauncher.tv.InputActivity::class.java)
                    .putExtra(com.glasslauncher.tv.InputActivity.EXTRA_INPUT, inputId).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            }.onFailure { Glog.w("Input $raw: own player", it) }.isSuccess
        }
        else {
            val la = raw.removePrefix("cec:").substringBefore(':')
            // At once on screen, while the TV switches (the device itself takes a moment to answer).
            list.value.firstOrNull { it.id == raw }?.let { i ->
                android.os.Handler(android.os.Looper.getMainLooper()).post { android.widget.Toast.makeText(ctx, com.glasslauncher.tv.data.I18n.tr("Switching to ${i.label}…"), android.widget.Toast.LENGTH_SHORT).show() }
            }
            LocalShell.quick(ctx, "cmd hdmi_control deviceselect $la")
            true
        }
    }

    /** Home pressed after Glassio switched the TV away (box only): the TV comes back to this box. */
    fun comeBack(ctx: Context) {
        if (awayAt == 0L) return
        awayAt = 0L
        if (list.value.any { it.id.startsWith("cec:") }) LocalShell.quick(ctx, "cmd hdmi_control otp")
    }

    /** A simple icon for an input: its name with an HDMI mark, see-through like the apps' glyph icons (the icon can be changed like any app's). */
    fun icon(label: String): android.graphics.Bitmap {
        val w = 640; val h = 360
        // (Half size, as the dock icons above: shrunk to a third its thin lines had stepped edges.)
        val b = android.graphics.Bitmap.createBitmap(w / 2, h / 2, android.graphics.Bitmap.Config.ARGB_8888)
        val c = android.graphics.Canvas(b).apply { scale(0.5f, 0.5f) }
        val p = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
        // HDMI plug outline.
        p.style = android.graphics.Paint.Style.STROKE; p.strokeWidth = 10f; p.color = 0xFFFFFFFF.toInt(); p.strokeJoin = android.graphics.Paint.Join.ROUND
        val path = android.graphics.Path().apply {
            moveTo(w * 0.40f, h * 0.20f); lineTo(w * 0.60f, h * 0.20f); lineTo(w * 0.60f, h * 0.30f); lineTo(w * 0.57f, h * 0.38f)
            lineTo(w * 0.43f, h * 0.38f); lineTo(w * 0.40f, h * 0.30f); close()
        }
        c.drawPath(path, p)
        p.style = android.graphics.Paint.Style.FILL; p.textAlign = android.graphics.Paint.Align.CENTER
        p.typeface = android.graphics.Typeface.create("sans-serif-medium", android.graphics.Typeface.NORMAL)
        var size = 64f
        p.textSize = size
        while (p.measureText(label) > w * 0.86f && size > 30f) { size -= 4f; p.textSize = size }
        c.drawText(label, w / 2f, h * 0.70f, p)
        return b
    }
}
