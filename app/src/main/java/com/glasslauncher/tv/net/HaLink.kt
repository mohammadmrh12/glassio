package com.glasslauncher.tv.net

import com.glasslauncher.tv.data.why
import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import com.glasslauncher.tv.GlassApp
import com.glasslauncher.tv.data.Bg
import com.glasslauncher.tv.data.Glog
import kotlinx.coroutines.flow.MutableStateFlow
import okhttp3.FormBody
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import org.json.JSONObject
import java.net.URLEncoder
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/**
 * Linking Home Assistant without typing its address or a token (his ask: "easier, by QR code"). The TV finds Home
 * Assistant on the network by itself (its own `_home-assistant._tcp` announcement) and shows a QR code; the phone
 * that scans it lands on Home Assistant's own sign-in page (its OAuth flow for apps: `/auth/authorize` with this TV's
 * page as the client), and Home Assistant sends the phone back to the TV's page with a one-time code. The TV trades
 * that for a session, makes itself a long-lived token over the WebSocket (`auth/long_lived_access_token`) and keeps
 * only that. Nothing is typed, and the password never passes through Glassio.
 *
 * The two addresses the phone opens here (`/ha/link`, `/ha/callback`) are answered without the phone page's own code:
 * they carry a secret of their own ([Pending.state]) that lives ten minutes and works once.
 */
object HaLink {
    class Pending(val state: String, val base: String, @Volatile var ha: String, val at: Long)
    @Volatile private var pending: Pending? = null
    /** What the linking window shows under its code; null once linked (the window closes itself). */
    val status = MutableStateFlow<String?>("")
    /** Home Assistant as found on the network: its address and its name there. */
    @Volatile var found: Pair<String, String>? = null; private set

    private fun enc(s: String) = URLEncoder.encode(s, "UTF-8")
    private fun clean(u: String): String {
        var s = u.trim().trimEnd('/')
        if (s.isNotEmpty() && !s.startsWith("http")) s = "http://$s"
        // (An address with no port and no https: Home Assistant's own port.)
        if (s.startsWith("http://") && s.removePrefix("http://").let { ':' !in it && '/' !in it }) s += ":8123"
        return s
    }

    /**
     * Starts a linking: the phone page (it answers the two addresses), a look for Home Assistant on the network, and
     * the address for the QR code. Null when the TV has no network address.
     */
    fun begin(app: GlassApp): String? {
        val page = PhoneHost.start(app) ?: return null
        val base = page.substringBefore("?").trimEnd('/') + "/"
        val p = Pending(Net.token(), base, HaHome.url(app).takeIf { it.startsWith("http") }.orEmpty(), System.currentTimeMillis())
        pending = p
        status.value = if (p.ha.isBlank()) "Looking for Home Assistant on your network…" else "Scan the code with your phone and sign in to Home Assistant"
        if (p.ha.isBlank()) Bg.io("glass-ha-find") {
            val f = runCatching { discover(app, 7_000) }.onFailure { Glog.w("Home Assistant: looking on the network", it) }.getOrNull()
            if (pending === p && status.value != null) {
                if (f != null) { p.ha = f.first; found = f; status.value = com.glasslauncher.tv.data.I18n.say("Found {n}: scan the code with your phone and sign in", f.second.ifBlank { "Home Assistant" }) }
                else status.value = "Scan the code with your phone: it will ask for Home Assistant's address, then to sign in"
            }
        }
        return base + "ha/link?s=" + p.state
    }
    /** The linking window closed. */
    fun end(app: GlassApp) { pending = null; PhoneHost.leave(app) }

    private fun live(state: String): Pending? = pending?.takeIf { it.state == state && state.isNotBlank() && System.currentTimeMillis() - it.at < 600_000 }

    /** Blocking. Home Assistant on this network: (address, name), from its own announcement. */
    fun discover(ctx: Context, waitMs: Long): Pair<String, String>? {
        val nsd = ctx.getSystemService(NsdManager::class.java) ?: return null
        val done = CountDownLatch(1)
        var out: Pair<String, String>? = null
        fun text(i: NsdServiceInfo, k: String) = i.attributes[k]?.toString(Charsets.UTF_8)?.trim().orEmpty()
        val resolving = java.util.concurrent.atomic.AtomicBoolean(false)
        val listener = object : NsdManager.DiscoveryListener {
            override fun onDiscoveryStarted(t: String) {}
            override fun onDiscoveryStopped(t: String) {}
            override fun onStartDiscoveryFailed(t: String, e: Int) { done.countDown() }
            override fun onStopDiscoveryFailed(t: String, e: Int) {}
            override fun onServiceLost(i: NsdServiceInfo) {}
            override fun onServiceFound(i: NsdServiceInfo) {
                // (One resolve at a time: Android refuses a second while one runs.)
                if (!resolving.compareAndSet(false, true)) return
                @Suppress("DEPRECATION")
                nsd.resolveService(i, object : NsdManager.ResolveListener {
                    override fun onResolveFailed(s: NsdServiceInfo, e: Int) { resolving.set(false) }
                    override fun onServiceResolved(s: NsdServiceInfo) {
                        // Its own address on the home network when it says one, else where the announcement came from.
                        @Suppress("DEPRECATION")
                        val host = s.host?.hostAddress?.let { if (':' in it) "[$it]" else it }
                        val url = text(s, "internal_url").ifBlank { text(s, "base_url") }.takeIf { it.startsWith("http") && !it.contains("nabu.casa") }
                            ?: host?.let { "http://$it:${s.port}" }
                        if (url != null) { out = url.trimEnd('/') to text(s, "location_name"); done.countDown() } else resolving.set(false)
                    }
                })
            }
        }
        runCatching { nsd.discoverServices("_home-assistant._tcp", NsdManager.PROTOCOL_DNS_SD, listener) }.onFailure { return null }
        done.await(waitMs, TimeUnit.MILLISECONDS)
        runCatching { nsd.stopServiceDiscovery(listener) }
        return out
    }

    private fun html(title: String, body: String) = """<!doctype html><html><head><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1">
<title>Glassio</title><style>body{margin:0;min-height:100vh;display:flex;align-items:center;justify-content:center;background:#17131f;color:#fff;font:16px -apple-system,system-ui,sans-serif}
.c{max-width:420px;margin:24px;padding:26px;border-radius:22px;background:rgba(255,255,255,.08);border:1px solid rgba(255,255,255,.14)}h1{font-size:20px;margin:0 0 10px}p{opacity:.8;line-height:1.5;margin:0 0 14px}
input{width:100%;box-sizing:border-box;padding:13px;border-radius:12px;border:1px solid rgba(255,255,255,.2);background:rgba(0,0,0,.25);color:#fff;font-size:16px;margin-bottom:12px}
button{width:100%;padding:13px;border:0;border-radius:12px;background:#8c1c3a;color:#fff;font-size:16px;font-weight:600}</style></head><body><div class="c"><h1>$title</h1>$body</div></body></html>"""
    private fun esc(s: String) = s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;")

    /** What the phone server answers for a path: (status, content type, body, extra header), or null when it isn't one of these. */
    class Answer(val code: Int, val type: String, val body: String, val extra: String = "")

    /** `/ha/link?s=<state>[&u=<Home Assistant's address>]`: on to Home Assistant's sign-in, or first a page that asks its address. */
    fun link(app: GlassApp, state: String, typed: String): Answer {
        val p = live(state) ?: return Answer(403, "text/html", html("This code has expired", "<p>Open Link Home Assistant on the TV again and scan the new code.</p>"))
        // (A typed address goes into the answer's own header: nothing but an address's characters.)
        if (typed.isNotBlank() && typed.none { it.isISOControl() || it.isWhitespace() } && typed.length < 200) p.ha = clean(typed)
        if (p.ha.isBlank()) return Answer(200, "text/html", html("Where is Home Assistant?",
            "<p>The TV didn't find it by itself. Its address, as you open it at home:</p><form method=\"get\" action=\"/ha/link\"><input type=\"hidden\" name=\"s\" value=\"${esc(state)}\">" +
                "<input name=\"u\" inputmode=\"url\" autocapitalize=\"off\" autocorrect=\"off\" placeholder=\"http://homeassistant.local:8123\" value=\"http://homeassistant.local:8123\"><button>Continue</button></form>"))
        status.value = "Sign in to Home Assistant on your phone…"
        val to = p.ha + "/auth/authorize?client_id=" + enc(p.base) + "&redirect_uri=" + enc(p.base + "ha/callback") + "&state=" + enc(state)
        return Answer(302, "text/plain", "", "Location: $to\r\n")
    }

    /** `/ha/callback?code=…&state=…`: Home Assistant sent the phone back; the TV makes its token. */
    fun callback(app: GlassApp, state: String, code: String): Answer {
        val p = live(state) ?: return Answer(403, "text/html", html("This code has expired", "<p>Open Link Home Assistant on the TV again and scan the new code.</p>"))
        if (code.isBlank()) return Answer(400, "text/html", html("Not linked", "<p>Home Assistant sent no code. Scan the TV's code again.</p>"))
        status.value = "Linking…"
        val res = runCatching { finish(app, p, code) }
        return res.fold({
            pending = null
            status.value = null
            Answer(200, "text/html", html("Glassio is linked", "<p>The TV is connected to Home Assistant. You can close this page.</p>"))
        }, { e ->
            Glog.w("Home Assistant: linking", e)
            status.value = com.glasslauncher.tv.data.I18n.tr("Not linked") + " · " + com.glasslauncher.tv.data.I18n.tr(e.why ?: "Home Assistant didn't answer") + " · " + com.glasslauncher.tv.data.I18n.tr("Scan the TV's code again")
            Answer(200, "text/html", html("Not linked", "<p>${esc(e.why ?: "Home Assistant didn't answer")}.</p><p>Scan the TV's code again.</p>"))
        })
    }

    private val http by lazy { Net.ok.newBuilder().connectTimeout(8, TimeUnit.SECONDS).readTimeout(12, TimeUnit.SECONDS).build() }

    /** The one-time code → a session → a long-lived token of this TV's own; saved, and both connections start again with it. */
    private fun finish(app: GlassApp, p: Pending, code: String) {
        val body = FormBody.Builder().add("grant_type", "authorization_code").add("code", code).add("client_id", p.base).build()
        val access = http.newCall(Request.Builder().url(p.ha + "/auth/token").post(body).build()).execute().use { r ->
            val t = r.body?.string().orEmpty()
            check(r.isSuccessful) { "Home Assistant refused: HTTP ${r.code}" }
            JSONObject(t).optString("access_token").also { check(it.isNotBlank()) { "Home Assistant gave no session" } }
        }
        val token = longLived(p.ha, access, "Glassio · " + HaHome.tvName(app))
        val st = app.settings
        // (QA against a pretend server: kept in memory only, his own link and token untouched.)
        if (com.glasslauncher.tv.CamPlayer.haTestUrl != null) { com.glasslauncher.tv.CamPlayer.haTestUrl = p.ha; com.glasslauncher.tv.CamPlayer.haTestToken = token }
        else { st.haUrl = p.ha; st.haToken = token }
        // (Linked this way, the TV shows in Home Assistant by itself: its ask.)
        st.haDevice = true
        // (His ask: linked, all of it works by itself: what plays on the phones (every phone, until some are chosen),
        // Home Assistant's commands (the remote's buttons there are commands) and the remote's dashboard.)
        st.haLive = true; st.haCommands = true
        Bg.io("glass-ha-register") { HaDevice.register(app, again = true); runCatching { HaDash.ensure(app, force = true) } }
        Glog.i("Home Assistant: linked by the phone's sign-in")
        HaWatch.restart(); HaHome.restart(); HaHome.start(app)
    }

    /** Blocking. A long-lived token named [name] (a name already taken: the time is added), asked over the WebSocket. */
    private fun longLived(ha: String, access: String, name: String): String {
        val done = CountDownLatch(1)
        var token = ""; var problem = "Home Assistant didn't answer"
        var tries = 0
        val ws = http.newBuilder().readTimeout(0, TimeUnit.MILLISECONDS).build().newWebSocket(
            Request.Builder().url(ha.replaceFirst(Regex("^http"), "ws") + "/api/websocket").build(), object : WebSocketListener() {
                fun ask(s: WebSocket, n: String) = s.send(JSONObject().put("id", ++tries).put("type", "auth/long_lived_access_token").put("client_name", n).put("lifespan", 3650).toString())
                override fun onMessage(webSocket: WebSocket, text: String) {
                    val j = runCatching { JSONObject(text) }.getOrNull() ?: return
                    when (j.optString("type")) {
                        "auth_required" -> webSocket.send(JSONObject().put("type", "auth").put("access_token", access).toString())
                        "auth_invalid" -> { problem = "Home Assistant refused the session"; done.countDown() }
                        "auth_ok" -> ask(webSocket, name)
                        "result" -> if (j.optBoolean("success")) { token = j.optString("result"); done.countDown() }
                            // (A token of that name is there from an earlier linking: one more try under another name.)
                            else if (tries < 2) ask(webSocket, name + " " + java.text.SimpleDateFormat("MMdd-HHmm", java.util.Locale.US).format(java.util.Date()))
                            else { problem = j.optJSONObject("error")?.optString("message").orEmpty().ifBlank { "Home Assistant refused to make a token" }; done.countDown() }
                    }
                }
                override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) { done.countDown() }
            })
        done.await(15, TimeUnit.SECONDS)
        ws.close(1000, null)
        check(token.isNotBlank()) { problem }
        return token
    }
}
