package com.glasslauncher.tv.data

import android.os.SystemClock
import com.glasslauncher.tv.GlassApp

/**
 * Signs an app in with the account Glassio is signed in to (GitHub build, TV access): a Nuvio app (the official one, its
 * forks, Nuvio Legacy) with the Nuvio account, a Stremio app (Stremio, Stremio Origin) with the Stremio account. The app
 * is opened, the person goes to its sign-in page, Glassio reads the QR code that page shows from a picture of the
 * screen (the TV's own shell, `screencap`) and approves its code with the account, as the service's own page does on a
 * phone. Glassio's own service still never reads other apps' screens.
 *
 * (A picture, not `uiautomator dump`: that one suspends every accessibility service of the TV while it reads, Glassio's
 * Home button service too, and an app drawn with GL (Nuvio Legacy) has no text in it anyway.)
 */
object AppSignIn {
    enum class Service { NUVIO, STREMIO }
    /** The Stremio apps that sign in with a link.stremio.com code. */
    val STREMIO_APPS = listOf(NuvioLaunch.STREMIO_PKG, NuvioLaunch.ORIGIN_PKG)
    fun serviceOf(pkg: String) = if (pkg in STREMIO_APPS) Service.STREMIO else Service.NUVIO

    /** Nuvio's short codes: six of these. */
    private const val ALPHABET = "23456789ABCDEFGHJKMNPQRSTUVWXYZ"
    private val LONG = Regex("^[0-9a-f]{32}$")

    /**
     * The code in a sign-in page's QR address, for this account's own sign-in [site] only: (code, short).
     * `…/link?code=ABC123` is the short code (`approve_device_login_session`), `…/tv-login?code=<32 hex>` the older one.
     */
    internal fun codeOfLink(link: String, site: String): Pair<String, Boolean>? {
        val u = runCatching { java.net.URI(link.trim()) }.getOrNull() ?: return null
        if (u.scheme?.lowercase() != "https") return null
        val host = u.host?.lowercase()?.removePrefix("www.") ?: return null
        if (host != site) return null
        val code = u.rawQuery.orEmpty().split('&').firstNotNullOfOrNull { kv -> kv.split('=', limit = 2).takeIf { it.size == 2 && it[0] == "code" }?.get(1) }
            ?.let { java.net.URLDecoder.decode(it, "UTF-8") }?.trim() ?: return null
        val path = u.path.orEmpty().trimEnd('/')
        return when {
            path.endsWith("/link") -> code.uppercase().filter { it.isLetterOrDigit() }.takeIf { c -> c.length == 6 && c.all { it in ALPHABET } }?.let { it to true }
            path.endsWith("/tv-login") -> code.lowercase().takeIf { LONG.matches(it) }?.let { it to false }
            else -> null
        }
    }

    /** A Stremio app's QR: `https://link.stremio.com/<code>` (letters and digits, four today). */
    internal fun stremioCodeOf(link: String): String? {
        val u = runCatching { java.net.URI(link.trim()) }.getOrNull() ?: return null
        if (u.scheme?.lowercase() != "https" || u.host?.lowercase() != "link.stremio.com") return null
        val code = u.path.orEmpty().trim('/').ifBlank {
            u.rawQuery.orEmpty().split('&').firstNotNullOfOrNull { kv -> kv.split('=', limit = 2).takeIf { it.size == 2 && it[0] == "code" }?.get(1) }.orEmpty()
        }
        return code.uppercase().takeIf { Regex("^[A-Z0-9]{4,8}$").matches(it) }
    }

    private val running = java.util.concurrent.atomic.AtomicBoolean(false)
    val busy get() = running.get()

    /** A Nuvio or Stremio app just installed by Glassio (not an update): signed in at once when this TV has the account and TV access. */
    fun afterInstall(app: GlassApp, pkg: String, name: String, fresh: Boolean, say: (String) -> Unit) {
        if (!fresh || (pkg !in STREMIO_APPS && pkg !in NuvioLaunch.TARGETS.values)) return
        // (A long download outlives Settings: the app is never opened over something the person went on to watch.)
        if (!com.glasslauncher.tv.KeyHub.glassioInFront) return
        if (!signedIn(app, serviceOf(pkg)) || !LocalShell.worked(app)) return
        start(app, pkg, name, say)
    }

    private fun signedIn(app: GlassApp, s: Service) = if (s == Service.STREMIO) app.cw.stremio.connected else app.library.nuvio.connected

    /** Off the main thread. [say] shows a line to the person (a toast). */
    fun start(app: GlassApp, pkg: String, name: String, say: (String) -> Unit) {
        if (Store.PLAY) return
        if (busy) { say(I18n.tr("Already signing an app in")); return }
        val service = serviceOf(pkg)
        if (!signedIn(app, service)) {
            say(I18n.tr(if (service == Service.STREMIO) "Sign in to Stremio here first (Accounts & profiles)" else "Sign in to Nuvio here first (Accounts & profiles)")); return
        }
        if (!LocalShell.worked(app)) { say(I18n.tr("Needs TV access (ADB): System → TV access (ADB).")); return }
        val open = app.packageManager.getLeanbackLaunchIntentForPackage(pkg) ?: app.packageManager.getLaunchIntentForPackage(pkg)
            ?: run { say(I18n.tr("Not installed")); return }
        if (!running.compareAndSet(false, true)) { say(I18n.tr("Already signing an app in")); return }
        Bg.io("glass-nuvio-signin") {
            try {
                android.os.Handler(android.os.Looper.getMainLooper()).post { runCatching { app.startActivity(open.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)) } }
                say(I18n.tr(if (service == Service.STREMIO) "Open its sign-in page: Glassio approves the code with your Stremio account"
                    else "Open its sign-in page: Glassio approves the code with your Nuvio account"))
                watch(app, pkg, name, service, say)
            } finally { running.set(false) }
        }
    }

    /** The QR code in a picture of the screen, as text, or null. */
    private fun qrOf(png: java.io.File): String? = runCatching {
        val bmp = android.graphics.BitmapFactory.decodeFile(png.path) ?: return null
        try {
            val px = IntArray(bmp.width * bmp.height).also { bmp.getPixels(it, 0, bmp.width, 0, 0, bmp.width, bmp.height) }
            val src = com.google.zxing.RGBLuminanceSource(bmp.width, bmp.height, px)
            val hints = mapOf(com.google.zxing.DecodeHintType.TRY_HARDER to true,
                com.google.zxing.DecodeHintType.POSSIBLE_FORMATS to listOf(com.google.zxing.BarcodeFormat.QR_CODE))
            com.google.zxing.qrcode.QRCodeReader().decode(com.google.zxing.BinaryBitmap(com.google.zxing.common.HybridBinarizer(src)), hints).text
        } finally { bmp.recycle() }
    }.getOrNull()

    private fun watch(app: GlassApp, pkg: String, name: String, service: Service, say: (String) -> Unit) {
        val nuvio = app.library.nuvio
        // (Only a code for this account's own sign-in site: nuvio.tv, or the server's own; link.stremio.com for Stremio.
        // An address another app or an add-on's picture puts on screen is never approved, nor a key sent anywhere else.)
        val site = if (service == Service.STREMIO) "link.stremio.com"
            else runCatching { java.net.URL(nuvio.loginPage).host.lowercase().removePrefix("www.") }.getOrNull()?.takeIf { it.isNotBlank() }
            ?: run { say("$name: " + I18n.tr("no sign-in code seen; open its sign-in page and try again")); return }
        val remote = "/data/local/tmp/glassio-screen.png"
        val local = java.io.File(app.cacheDir, "signin-screen.png")
        val end = SystemClock.uptimeMillis() + 150_000
        var looks = 0
        try {
            while (SystemClock.uptimeMillis() < end) {
                Thread.sleep(2_500)
                // (A picture only while that app is in front, taken and checked in one command.)
                val took = LocalShell.run(app, "dumpsys window | grep -E 'mCurrentFocus' | grep -q '$pkg/' && screencap -p $remote && echo took; true").getOrNull().orEmpty()
                if (!took.contains("took")) continue
                looks++
                runCatching { LocalShell.pull(app, remote, local) }.onFailure { Glog.w("App sign-in: the screen's picture", it) }.getOrNull() ?: continue
                val link = qrOf(local) ?: continue
                val r: Pair<Boolean, String>?
                if (service == Service.STREMIO) {
                    val code = stremioCodeOf(link) ?: continue
                    Glog.i("Stremio sign-in: a code in $name's QR")
                    r = app.cw.stremio.approveLink(code)
                } else {
                    val (code, short) = codeOfLink(link, site) ?: continue
                    Glog.i("Nuvio sign-in: ${if (short) "a short" else "a long"} code in $name's QR")
                    r = nuvio.approveDevice(code, short)
                }
                val stremio = service == Service.STREMIO
                when {
                    r == null -> say(I18n.tr(if (stremio) "Stremio couldn't be reached" else "Nuvio couldn't be reached"))
                    r.first -> say("$name: " + I18n.tr(if (stremio) "signed in with your Stremio account" else "signed in with your Nuvio account"))
                    else -> say("$name: " + r.second)
                }
                Glog.i("${if (stremio) "Stremio" else "Nuvio"} sign-in of $name: " + (r?.let { if (it.first) "approved" else "refused (${it.second})" } ?: "not asked"))
                return
            }
            say("$name: " + I18n.tr("no sign-in code seen; open its sign-in page and try again"))
            Glog.i("Sign-in of $name: no code seen ($looks pictures)")
        } finally {
            local.delete()
            LocalShell.run(app, "rm -f $remote")
        }
    }
}
