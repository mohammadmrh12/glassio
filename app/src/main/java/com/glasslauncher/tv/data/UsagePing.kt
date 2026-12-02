package com.glasslauncher.tv.data

import android.content.Context
import com.glasslauncher.tv.GlassApp

/**
 * How many TVs use Glassio (his ask; the GitHub build only, on by default, Settings → System → *Count this TV*): once a
 * day, in the background, the relay is told this TV is here, with Glassio's version and the TV's maker and model. The
 * random install number goes, made for this install only (the one problem reports use), and the relay keeps only a hash
 * of it; it keeps no address, and Cloudflare gives it only the country. Nothing about what is watched or opened.
 * One request a day, never while the screen draws.
 */
object UsagePing {
    fun start(app: GlassApp) {
        if (Store.PLAY || !Report.relay) return
        Bg.io("glass-usage") {
            // (Late after the start; then checked every few hours, sent once a calendar day.)
            kotlinx.coroutines.delay(5 * 60_000L)
            while (true) {
                runCatching { if (app.settings.usageCount) sendToday(app) }.onFailure { Glog.i("Usage count: not sent (${it.javaClass.simpleName})") }
                kotlinx.coroutines.delay(4 * 3_600_000L)
            }
        }
    }

    private fun sendToday(ctx: Context) {
        val p = ctx.getSharedPreferences("usage", Context.MODE_PRIVATE)
        val today = java.time.LocalDate.now(java.time.ZoneOffset.UTC).toString()
        if (p.getString("day", "") == today) return
        val body = org.json.JSONObject()
            .put("install", Report.installId(ctx))
            .put("version", com.glasslauncher.tv.BuildConfig.VERSION_NAME)
            .put("build", "github")
            .put("maker", android.os.Build.MANUFACTURER.orEmpty().take(30))
            .put("model", android.os.Build.MODEL.orEmpty().take(40))
            .put("sdk", android.os.Build.VERSION.SDK_INT)
            .toString().toByteArray()
        val c = java.net.URL(com.glasslauncher.tv.BuildConfig.REPORT_URL.trimEnd('/') + "/ping").openConnection() as java.net.HttpURLConnection
        c.connectTimeout = 8000; c.readTimeout = 15000; c.requestMethod = "POST"; c.doOutput = true
        c.setRequestProperty("Content-Type", "application/json")
        c.setRequestProperty("User-Agent", "Glassio/${com.glasslauncher.tv.BuildConfig.VERSION_NAME}")
        try {
            c.outputStream.use { it.write(body) }
            if (c.responseCode in 200..299) p.edit().putString("day", today).apply()
        } finally { c.disconnect() }
    }
}
