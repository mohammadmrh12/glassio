package com.glasslauncher.tv.data

import android.content.Context
import android.content.Intent
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import kotlinx.coroutines.flow.MutableStateFlow

/**
 * A VPN app's connection, for the menu (his ask): on or off, and the country the TV is seen from.
 *
 * Android lets no app switch another app's VPN: off = the app stopped through the TV's own shell (TV access); on = its
 * own connect button pressed with the remote's keys (see [toggle]). The country is
 * Cloudflare's answer about where the TV's address is (`/cdn-cgi/trace`, no key), asked only while it is shown.
 */
object Vpn {
    /** On / off, the country ("" not known), and whether a switch is under way. */
    val on = MutableStateFlow(false)
    val country = MutableStateFlow("")
    val busy = MutableStateFlow(false)
    @Volatile private var countryAt = 0L
    @Volatile private var countryOn: Boolean? = null
    @Volatile private var countryFailed = false

    fun active(ctx: Context): Boolean = runCatching {
        val cm = ctx.getSystemService(ConnectivityManager::class.java)
        @Suppress("DEPRECATION") cm.allNetworks.any { cm.getNetworkCapabilities(it)?.hasTransport(NetworkCapabilities.TRANSPORT_VPN) == true }
    }.getOrDefault(false)

    /** The installed VPN apps: package to name. */
    fun apps(ctx: Context): List<Pair<String, String>> = runCatching {
        val pm = ctx.packageManager
        pm.queryIntentServices(Intent("android.net.VpnService"), 0).map { it.serviceInfo.packageName }.distinct()
            .filter { it != ctx.packageName }.map { p -> p to (runCatching { pm.getApplicationLabel(pm.getApplicationInfo(p, 0)).toString() }.getOrNull() ?: p) }
            .sortedBy { it.second.lowercase() }
    }.getOrDefault(emptyList())

    /** The app to switch: the one chosen, else the only one installed. */
    fun appOf(ctx: Context, st: Settings): String? = st.vpnApp.takeIf { it.isNotBlank() && runCatching { ctx.packageManager.getPackageInfo(it, 0) }.isSuccess }
        ?: apps(ctx).singleOrNull()?.first

    /** Blocking: reads on / off, and the country when it is wanted and older than a minute (or the VPN changed). */
    fun refresh(ctx: Context, withCountry: Boolean) {
        val a = active(ctx); on.value = a
        if (!withCountry) return
        if (countryOn == a && System.currentTimeMillis() - countryAt < 60_000 && country.value.isNotBlank()) return
        runCatching {
            com.glasslauncher.tv.net.Net.ok.newCall(okhttp3.Request.Builder().url("https://www.cloudflare.com/cdn-cgi/trace").build()).execute().use { r ->
                (r.body?.string() ?: "").lines().firstOrNull { it.startsWith("loc=") }?.substringAfter('=')?.trim().orEmpty()
            }
        }.onSuccess { country.value = it; countryAt = System.currentTimeMillis(); countryOn = a; countryFailed = false }
            // (Offline it fails every 5 s while the menu is open: written once.)
            .onFailure { if (!countryFailed) Glog.w("VPN: country", it); countryFailed = true }
    }

    /** A country's name in the language in use ("IQ" → "Iraq"). */
    fun countryName(code: String): String = if (code.length != 2) code else
        runCatching { java.util.Locale("", code).getDisplayCountry(I18n.dateLocale) }.getOrNull()?.ifBlank { code } ?: code

    /** The words of a VPN app's own connect button (its first screen), lower case. */
    private val CONNECT = listOf("quick connect", "connect", "connect now", "tap to connect", "connect to vpn", "اتصال", "اتصال سريع", "اتصل")

    private class Box(val l: Int, val t: Int, val r: Int, val b: Int) {
        val cx get() = (l + r) / 2; val cy get() = (t + b) / 2
        fun has(x: Int, y: Int) = x in l..r && y in t..b
        val area get() = (r - l).toLong() * (b - t)
    }
    private val BOUNDS = Regex("""\[(\d+),(\d+)\]\[(\d+),(\d+)\]""")
    private fun boxOf(node: String): Box? = Regex("""bounds="([^"]+)"""").find(node)?.groupValues?.get(1)?.let { BOUNDS.find(it) }
        ?.groupValues?.drop(1)?.map { it.toInt() }?.let { Box(it[0], it[1], it[2], it[3]) }
    private fun attr(node: String, a: String) = Regex("""$a="([^"]*)"""").find(node)?.groupValues?.get(1).orEmpty()

    /**
     * Its connect button pressed with the remote's own keys, through TV access: the app's screen read as the TV's own
     * shell sees it (`uiautomator dump`), the selection moved towards the button with the arrows, then OK. A TV app's
     * buttons answer the remote, not taps; Glassio's own service doesn't read other apps' screens (its promise).
     */
    private fun pressConnect(ctx: Context, pkg: String): Boolean {
        val file = "/data/local/tmp/glassio-ui.xml"
        // (A key goes only while that app's own window has the focus, checked in the same command: never into Android's
        // VPN permission window, a screensaver or anything else that came up since the screen was read.)
        val key = { k: Int -> LocalShell.run(ctx, "dumpsys window | grep -E 'mCurrentFocus' | grep -q '$pkg/' && input keyevent $k && echo sent; true")
            .getOrNull().orEmpty().contains("sent") }
        // (Each reading of the screen briefly lets the TV's accessibility services go (uiautomator's way): six at most.)
        repeat(6) {
            val xml = LocalShell.run(ctx, "uiautomator dump $file >/dev/null 2>&1; cat $file; rm -f $file")
                .onFailure { Glog.w("VPN: reading the app's screen", it) }.getOrNull() ?: return false
            val nodes = Regex("<node [^>]*>").findAll(xml).map { it.value }.toList()
            if (nodes.none { attr(it, "package") == pkg }) { Thread.sleep(700); return@repeat }
            val label = nodes.firstOrNull { n -> val t = (attr(n, "text").ifBlank { attr(n, "content-desc") }).replace(Regex("\\s+"), " ").trim().lowercase(java.util.Locale.ROOT); t in CONNECT }
                ?: return false.also { Glog.i("VPN: no connect button among ${nodes.size} parts of its screen (${xml.length} characters)") }
            val words = boxOf(label) ?: return false
            // (The screen's size from the dump's own first part, not a fixed 1080p.)
            val big = (nodes.firstNotNullOfOrNull(::boxOf)?.area ?: (1920L * 1080)) / 3
            // (Words that can't be selected are a row's name, as ProtonVPN's "Quick connect" over its Recommended card:
            // the nearest part that can be selected in that same row is what OK presses.)
            val target = if (attr(label, "focusable") == "true" || attr(label, "clickable") == "true") words else
                nodes.filter { attr(it, "focusable") == "true" }.mapNotNull(::boxOf).filter { it.area < big && it.t < words.b && it.b > words.t }
                    .minByOrNull { kotlin.math.abs(it.cx - words.cx) } ?: words
            val focused = nodes.lastOrNull { attr(it, "focused") == "true" }?.let(::boxOf)
            Glog.i("VPN: connect button at ${target.cx},${target.cy}, the selection at ${focused?.cx},${focused?.cy}")
            // The selection on the button (or on the card holding it): OK. Else one step towards it.
            if (focused != null && (focused.has(target.cx, target.cy) || target.has(focused.cx, focused.cy)) && focused.area < big) {
                return key(23)
            }
            val step = if (focused == null) 22 else {
                val dx = target.cx - focused.cx; val dy = target.cy - focused.cy
                if (kotlin.math.abs(dx) > kotlin.math.abs(dy)) (if (dx > 0) 22 else 21) else (if (dy > 0) 20 else 19)
            }
            if (!key(step)) return false
            Thread.sleep(300)
        }
        return false
    }

    /**
     * On ↔ off. Off the main thread.
     * Off: the app stopped through TV access (its VPN ends with it). On: Android lets no app start another app's VPN
     * (the always-on setting needs a permission the TV's shell doesn't have, and the quick tile has no panel to answer on
     * a TV: both tried), so the app is opened, its connect button pressed with the remote's keys ([pressConnect]), and
     * Glassio comes back once the VPN is up. An app with no such button on its first screen stays open, to switch there.
     */
    fun toggle(ctx: Context, st: Settings) {
        val app = ctx.applicationContext
        val pkg = appOf(app, st)
        val say = { m: String -> android.os.Handler(android.os.Looper.getMainLooper()).post { android.widget.Toast.makeText(app, I18n.tr(m), android.widget.Toast.LENGTH_LONG).show() } }
        if (pkg == null) { say("No VPN app on this TV"); return }
        if (busy.value) return
        busy.value = true
        Bg.io("glass-vpn") {
            try {
                val was = active(app)
                // (A TV app's own entry first: a VPN made for TVs may have no phone one.)
                val launch = app.packageManager.getLeanbackLaunchIntentForPackage(pkg) ?: app.packageManager.getLaunchIntentForPackage(pkg)
                val open = { launch?.let { runCatching { app.startActivity(Intent(it).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } } }
                if (was) {
                    // (A VPN the person set as Always-on in Android's settings is left to its app: stopping it could leave the
                    // TV with no connection at all when "Block connections without VPN" is on; that setting is never touched.)
                    val always = LocalShell.run(app, "settings get secure always_on_vpn_app").getOrNull()?.trim().orEmpty()
                    if (always.isNotBlank() && always != "null") { open(); say("Turn the VPN off in its app"); return@io }
                    if (LocalShell.run(app, "am force-stop $pkg; true").isFailure) { open(); say("Turn the VPN off in its app"); return@io }
                    repeat(16) { if (!active(app)) return@repeat; Thread.sleep(500) }
                } else {
                    if (launch == null) { say("Turn the VPN on in its app"); return@io }
                    open()
                    if (!LocalShell.worked(app)) { say("Turn the VPN on in its app"); return@io }
                    Thread.sleep(1500)
                    val pressed = pressConnect(app, pkg)
                    var up = false
                    if (pressed) for (i in 0 until 30) { Thread.sleep(500); if (active(app)) { up = true; break } }
                    Glog.i("VPN: on asked of $pkg, connect ${if (pressed) "pressed" else "not found"}, ${if (up) "on" else "not on"}")
                    if (up) {
                        // Glassio back in front, as it was.
                        // (Through the TV's shell: Android can refuse an app's own start from the background.)
                        if (LocalShell.run(app, "am start -n ${app.packageName}/com.glasslauncher.tv.MainActivity").isFailure)
                            runCatching { app.startActivity(Intent(app, com.glasslauncher.tv.MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_REORDER_TO_FRONT)) }
                    } else say("Turn the VPN on in its app")
                }
                Glog.i("VPN: ${if (was) "off" else "on"} asked of $pkg, now ${if (active(app)) "on" else "off"}")
                countryAt = 0
                refresh(app, true)
            } finally { busy.value = false }
        }
    }
}
