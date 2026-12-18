package com.glasslauncher.tv

import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.Looper
import android.util.TypedValue
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import coil3.asDrawable
import androidx.compose.ui.graphics.toArgb

/**
 * A short alert in the top corner (a goal, a prayer time; #72): a small glass-dark card with a heading, a line and up
 * to two pictures, gone by itself after a few seconds. Over any app through the Home button service's window (like
 * the doorbell); without the service, only while Glassio is on screen ([inApp], drawn by MainActivity).
 * OK while it shows does its job (opens the match in the chosen app); Back closes it; other keys go on as usual.
 */
object Notice {
    /** The card's colours by the theme, as the island draws its panel (his ask: always with the theme). */
    class Look(val top: Int, val bottom: Int, val rim: Int, val ink: Int, val soft: Int)
    fun look(st: com.glasslauncher.tv.data.Settings): Look {
        fun argb(c: androidx.compose.ui.graphics.Color) = c.toArgb()
        val skin = com.glasslauncher.tv.ui.TileSkin.forPanels()?.let { com.glasslauncher.tv.ui.TileSkin.panel(it, com.glasslauncher.tv.ui.TileSkin.light(it)) }
        if (skin != null) {
            val ink = com.glasslauncher.tv.ui.TileSkin.ink(skin)
            val solid = skin.copy(alpha = skin.alpha.coerceAtLeast(0.9f))
            return Look(argb(solid), argb(androidx.compose.ui.graphics.lerp(solid, androidx.compose.ui.graphics.Color.Black, 0.18f)), argb(ink.copy(alpha = 0.3f)), argb(ink), argb(ink.copy(alpha = 0.75f)))
        }
        val tint = com.glasslauncher.tv.ui.GlassTint.color.value
        return when (st.menuStyle) {
            "bow" -> Look(0xF5F4F4F6.toInt(), 0xF5E6E6EA.toInt(), 0x33000000, 0xFF111114.toInt(), 0xB3111114.toInt())
            "amoled" -> Look(0xF5000000.toInt(), 0xF5000000.toInt(), 0x40FFFFFF, 0xFFFFFFFF.toInt(), 0xCCFFFFFF.toInt())
            else -> {
                // Glass: dark see-through, with the look's colour laid on it (Still Glass with red: a red-dark card).
                val base = androidx.compose.ui.graphics.Color(0xEE2A2A30)
                val top = if (tint.alpha > 0.01f) androidx.compose.ui.graphics.lerp(base, tint.copy(alpha = 1f), (tint.alpha * 1.3f).coerceIn(0.25f, 0.6f)).copy(alpha = 0.93f) else base
                Look(argb(top), argb(androidx.compose.ui.graphics.lerp(top, androidx.compose.ui.graphics.Color.Black, 0.3f)), 0x40FFFFFF, 0xFFFFFFFF.toInt(), 0xCCFFFFFF.toInt())
            }
        }
    }

    class Card(val head: String, val title: String, val line: String, val pictures: List<String>, val seconds: Int, val onOk: (() -> Unit)?,
               /** A game's alert: shown as the Matches widget shows it (the badges, the names, the score). */
               val match: com.glasslauncher.tv.data.Matches.Match? = null,
               /** Its sound ([Chime]'s kinds); an alarm rings again until OK or Back. */
               val sound: String = Chime.NOTIFY,
               /** A picture of its own above the words: what a doorbell saw (Home Assistant's "image"). */
               val photo: android.graphics.Bitmap? = null) {
        val alarm get() = sound == Chime.ALARM
        /** The picture's width and height on the card (in 1/960 of the screen's width), in its own shape. */
        val photoSize get() = photo?.let { p -> minOf(264f / p.width, 240f / p.height).let { k -> p.width * k to p.height * k } }
    }

    private val h = Handler(Looper.getMainLooper())
    private var root: View? = null
    private var wm: WindowManager? = null
    private var card: Card? = null
    private val closeLater = Runnable { close() }
    /** An alarm's sound again every few seconds while its card shows (two minutes at most, as its card). */
    private val ringAgain = object : Runnable { override fun run() { val a = appRef ?: return; if (card?.alarm == true || inApp.value?.alarm == true) { Chime.play(a, Chime.ALARM); h.postDelayed(this, 3_000) } } }
    /** The card drawn inside Glassio when the service isn't there. */
    val inApp = androidx.compose.runtime.mutableStateOf<Card?>(null)

    val showing get() = root != null || dialog != null || inApp.value != null
    /** Glassio's own window is in front (set by MainActivity): the card is then drawn in it. */
    @Volatile var glassioFront = false
    private var dialog: android.app.Dialog? = null

    /** Alerts waiting for the one on screen to go (several at once: a goal and half-time, three kick-offs). */
    private val queue = ArrayDeque<Pair<Card, Boolean>>()
    private var appRef: GlassApp? = null

    fun show(app: GlassApp, c: Card, chime: Boolean) = h.post {
        appRef = app
        if (showing) { if (queue.size < 6) queue.addLast(c to chime); return@post }
        open(app, c, chime)
    }

    private fun open(app: GlassApp, c: Card, chime: Boolean) {
        if (chime) Chime.play(app, c.sound)
        Chime.say(app, listOf(c.title, c.line).filter { it.isNotBlank() }.joinToString(". "))
        card = c; downKey = -1
        // (Over other apps through the Home button service's window; in the play build only once the person agreed to
        // the service, else inside Glassio.)
        // (Glassio on screen: drawn by Glassio itself, on the menu's own glass, reading the page behind it like the menu.)
        val svc = HomeKeyService.instance?.takeIf { !com.glasslauncher.tv.data.Store.PLAY || app.settings.a11yConsent }?.takeIf { !glassioFront }
        val over = svc != null && runCatching { build(svc, c) }.getOrDefault(false)
        if (!over) inApp.value = c
        // (An alarm rings again only where its card shows and OK can stop it: over another app with no window of
        // Glassio's, it sounded once only, else 2 minutes of beeps nobody could silence.)
        if (chime && c.alarm && (over || glassioFront)) h.postDelayed(ringAgain, 3_000)
        h.postDelayed(closeLater, (if (c.alarm) maxOf(c.seconds, 120) else c.seconds) * 1000L)
        com.glasslauncher.tv.data.Glog.i("Alert: ${c.head} · ${c.title}")
    }

    private fun dp(v: View, x: Float) = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, x, v.resources.displayMetrics)

    private fun build(svc: HomeKeyService, c: Card): Boolean {
        val st = (svc.application as GlassApp).settings
        val lk = look(st)
        val dm = svc.resources.displayMetrics
        val s = dm.widthPixels / 960f / dm.density
        fun d(x: Float) = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, x * s, dm)
        val row = LinearLayout(svc).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
            setPadding(d(9f).toInt(), d(6f).toInt(), d(9f).toInt(), d(6f).toInt())
        }
        fun badge(url: String, size: Float) = ImageView(svc).apply {
            scaleType = ImageView.ScaleType.FIT_CENTER
            if (url.isNotBlank()) coil3.SingletonImageLoader.get(svc).enqueue(coil3.request.ImageRequest.Builder(svc).data(url).target(onSuccess = { img -> setImageDrawable(img.asDrawable(svc.resources)) }).build())
        }.also { it.layoutParams = LinearLayout.LayoutParams(d(size).toInt(), d(size).toInt()) }
        // (A game: as the Matches widget shows it: the badges large on top, the score between them, the names under.)
        val m = c.match
        // The pictures (the two teams' badges), loaded as they come.
        if (m == null) for (url in c.pictures.filter { it.isNotBlank() }.take(2)) {
            val iv = ImageView(svc).apply { scaleType = ImageView.ScaleType.FIT_CENTER }
            row.addView(iv, LinearLayout.LayoutParams(d(24f).toInt(), d(24f).toInt()).apply { marginEnd = d(6f).toInt() })
            val req = coil3.request.ImageRequest.Builder(svc).data(url).target(onSuccess = { img -> iv.setImageDrawable(img.asDrawable(svc.resources)) }).build()
            coil3.SingletonImageLoader.get(svc).enqueue(req)
        }
        val col = LinearLayout(svc).apply { orientation = LinearLayout.VERTICAL; setPadding(if (m == null && c.pictures.any { it.isNotBlank() }) d(6f).toInt() else 0, 0, 0, 0) }
        fun tv(t: String, sp: Float, color: Int, bold: Boolean) = TextView(svc).apply {
            text = t; setTextColor(color); setTextSize(TypedValue.COMPLEX_UNIT_PX, d(sp) * dm.scaledDensity / dm.density)
            typeface = com.glasslauncher.tv.ui.Faces.typeface(svc, bold)
            maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.END; maxWidth = d(360f).toInt()
        }
        col.addView(tv(c.head.uppercase(), 8f, lk.soft, true))
        col.addView(tv(c.title, 12.5f, lk.ink, true))
        if (m != null) {
            val tile = LinearLayout(svc).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setPadding(0, d(6f).toInt(), 0, d(4f).toInt()) }
            fun side(t: com.glasslauncher.tv.data.Matches.Team) = LinearLayout(svc).apply {
                orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL
                addView(badge(t.logo, 36f))
                addView(tv(t.short.ifBlank { t.name }, 8.5f, lk.ink, true).apply { maxWidth = d(84f).toInt(); gravity = Gravity.CENTER })
            }
            tile.addView(side(m.home), LinearLayout.LayoutParams(d(84f).toInt(), -2))
            val mid = LinearLayout(svc).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL }
            val pre = m.state == "pre" || m.state == "off"
            mid.addView(tv(if (pre) java.text.SimpleDateFormat("HH:mm", java.util.Locale.US).format(java.util.Date(m.start)) else m.score(), 22f, lk.ink, true))
            mid.addView(tv(when (m.state) { "in" -> m.clock; "half" -> "HT"; "post" -> "FT"; else -> "" }, 11f, if (m.live) 0xFFFF453A.toInt() else lk.soft, true))
            tile.addView(mid, LinearLayout.LayoutParams(d(76f).toInt(), -2))
            tile.addView(side(m.away), LinearLayout.LayoutParams(d(84f).toInt(), -2))
            col.addView(tile)
        }
        if (c.line.isNotBlank()) col.addView(tv(c.line, 9f, lk.soft, false).apply { if (m == null) maxLines = 2 })
        if (c.alarm) col.addView(tv(com.glasslauncher.tv.data.I18n.tr("OK stops it"), 9f, lk.soft, false))
        else if (c.onOk != null) col.addView(tv(com.glasslauncher.tv.data.I18n.tr("OK opens it"), 9f, lk.soft, false))
        row.addView(col)
        val size = c.photoSize
        val body: View = if (size == null) row else LinearLayout(svc).apply {
            orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL
            addView(ImageView(svc).apply {
                setImageBitmap(c.photo); scaleType = ImageView.ScaleType.FIT_XY; clipToOutline = true
                outlineProvider = object : android.view.ViewOutlineProvider() { override fun getOutline(v: View, o: android.graphics.Outline) = o.setRoundRect(0, 0, v.width, v.height, d(10f)) }
            }, LinearLayout.LayoutParams(d(size.first).toInt(), d(size.second).toInt()).apply { d(6f).toInt().let { setMargins(it, it, it, 0) } })
            addView(row, LinearLayout.LayoutParams(-2, -2).apply { gravity = Gravity.START })
        }
        // Over another app: a small window of its own with the TV's blur of what is behind it (Android 12+, where the TV
        // allows it), in the menu's colours: the menu's glass as near as a window over another app can be. Without the
        // blur, the card is a little darker so it reads.
        val wm0 = svc.getSystemService(WindowManager::class.java) ?: return false
        val blur = android.os.Build.VERSION.SDK_INT >= 31 && wm0.isCrossWindowBlurEnabled
        val fill = if (blur) intArrayOf(glassy(lk.top, 0.62f), glassy(lk.bottom, 0.70f)) else intArrayOf(lk.top, lk.bottom)
        val dlg = android.app.Dialog(svc, android.R.style.Theme_DeviceDefault_Dialog_NoActionBar)
        dlg.requestWindowFeature(android.view.Window.FEATURE_NO_TITLE)
        dlg.setContentView(body)
        val w = dlg.window ?: return false
        w.setType(WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY)
        w.addFlags(WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED)
        w.clearFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
        // (The side menu's corners and darkening: his photo.)
        w.setBackgroundDrawable(GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, fill).apply { cornerRadius = d(16f) })
        w.decorView.setPadding(0, 0, 0, 0)
        if (blur) w.setBackgroundBlurRadius(d(if (st.menuStyle == "amoled" || st.menuStyle == "bow") 0f else 22f).toInt())
        w.setLayout(WindowManager.LayoutParams.WRAP_CONTENT, WindowManager.LayoutParams.WRAP_CONTENT)
        w.attributes = w.attributes.apply { gravity = Gravity.TOP or Gravity.END; x = d(22f).toInt(); y = d(14f).toInt(); windowAnimations = android.R.style.Animation_Toast; dimAmount = 0f }
        runCatching { dlg.show() }.onFailure { return false }
        dialog = dlg
        return true
    }

    private var said: View? = null
    private val unsay = Runnable { said?.let { v -> runCatching { v.context.getSystemService(WindowManager::class.java)?.removeView(v) } }; said = null }

    /**
     * A short message, gone by itself, that takes no key: the TV's own (a toast), or one line in the Home button service's window while another app is in front.
     * From Android 13 on the TV holds back the toasts of an app that isn't in front and may send no notifications (seen in his log), and Glassio
     * never asks for that: what a remote button did, or that the TV goes to sleep in a minute, was never seen over an app.
     */
    fun toast(ctx: android.content.Context, text: CharSequence, long: Boolean = true) {
        if (Looper.myLooper() != Looper.getMainLooper()) { h.post { toast(ctx, text, long) }; return }
        if (android.os.Build.VERSION.SDK_INT < 33 || glassioFront || !say(text, if (long) 3_500L else 2_000L))
            runCatching { android.widget.Toast.makeText(ctx, text, if (long) android.widget.Toast.LENGTH_LONG else android.widget.Toast.LENGTH_SHORT).show() }
    }

    private fun say(text: CharSequence, ms: Long): Boolean {
        val svc = HomeKeyService.instance ?: return false
        val st = (svc.application as GlassApp).settings
        if (com.glasslauncher.tv.data.Store.PLAY && !st.a11yConsent) return false
        h.removeCallbacks(unsay); unsay.run()
        val lk = look(st); val dm = svc.resources.displayMetrics; val u = dm.widthPixels / 960f
        val v = TextView(svc).apply {
            this.text = text; setTextColor(lk.ink); setTextSize(TypedValue.COMPLEX_UNIT_PX, 13f * u * dm.scaledDensity / dm.density)
            typeface = com.glasslauncher.tv.ui.Faces.typeface(svc, false); gravity = Gravity.CENTER; maxWidth = (560 * u).toInt()
            setPadding((18 * u).toInt(), (10 * u).toInt(), (18 * u).toInt(), (10 * u).toInt())
            background = GradientDrawable().apply { cornerRadius = 20 * u; setColor(lk.top) }
        }
        val lp = WindowManager.LayoutParams(-2, -2, WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY, WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
            WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED, PixelFormat.TRANSLUCENT)
            .apply { gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL; y = (36 * u).toInt(); windowAnimations = android.R.style.Animation_Toast }
        return runCatching { svc.getSystemService(WindowManager::class.java).addView(v, lp); said = v; h.postDelayed(unsay, ms) }.isSuccess
    }

    /** A colour made see-through to [a] (the blur behind does the rest, as the menu's glass). */
    private fun glassy(c: Int, a: Float) = (c and 0x00FFFFFF) or ((a * 255).toInt() shl 24)

    fun close() {
        h.removeCallbacks(closeLater); h.removeCallbacks(ringAgain)
        root?.let { v -> runCatching { wm?.removeView(v) } }
        dialog?.let { runCatching { it.dismiss() } }
        root = null; wm = null; card = null; dialog = null
        inApp.value = null
        // The next one waiting, a moment later.
        val a = appRef
        if (a != null && queue.isNotEmpty()) h.postDelayed({ if (!showing) queue.removeFirstOrNull()?.let { (c, ch) -> open(a, c, ch) } }, 400)
    }

    /** A key while it shows (from the Home button service or MainActivity): true when it was the card's. */
    /** The key whose press the card took (its release is the card's too; a release whose press went to the app is left). */
    private var downKey = -1

    fun key(e: KeyEvent): Boolean {
        val c = card ?: inApp.value ?: return false
        val ok = e.keyCode == KeyEvent.KEYCODE_DPAD_CENTER || e.keyCode == KeyEvent.KEYCODE_ENTER || e.keyCode == KeyEvent.KEYCODE_NUMPAD_ENTER
        val mine = (ok && (c.onOk != null || c.alarm)) || e.keyCode == KeyEvent.KEYCODE_BACK
        if (!mine) return false
        if (e.action == KeyEvent.ACTION_DOWN) { downKey = e.keyCode; return true }
        if (downKey != e.keyCode) return false
        downKey = -1
        close()
        if (ok) c.onOk?.invoke()
        return true
    }
}
