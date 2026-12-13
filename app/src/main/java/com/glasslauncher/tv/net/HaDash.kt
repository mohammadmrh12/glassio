package com.glasslauncher.tv.net

import android.content.Context
import com.glasslauncher.tv.GlassApp
import com.glasslauncher.tv.data.Glog
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/**
 * The TV's remote as a dashboard inside Home Assistant (his ask 2026-12-12: a tap on the phone's live notification must
 * open the remote in Home Assistant's own app, for everyone who links it, with nothing to build there). Glassio makes
 * the dashboard itself over Home Assistant's WebSocket (`lovelace/dashboards/create`, `lovelace/config/save`: an admin's
 * token, which the QR linking gives): "<TV's name>" in the sidebar, two views:
 *  - `touch`: the TV's own remote page ([TvRemote]) in a Webpage card, whole screen. A browser refuses a plain-http page
 *    inside an https Home Assistant, so this one is for a phone that reaches Home Assistant by http (at home).
 *  - `buttons`: Home Assistant's own buttons, each sending `notify.mobile_app_<tv>` the command `command_key`, which
 *    comes to the TV over Home Assistant itself: works over https and away from home.
 * A notification's `url` / `clickAction` is the dashboard's path, which Home Assistant's apps open in themselves.
 */
object HaDash {
    private val http by lazy { Net.ok.newBuilder().connectTimeout(6, TimeUnit.SECONDS).readTimeout(0, TimeUnit.MILLISECONDS).build() }
    private fun sp(ctx: Context) = ctx.getSharedPreferences("ha_device", Context.MODE_PRIVATE)
    /** The dashboard's address part: "glassio-<tv>" (Home Assistant asks for a hyphen in it). */
    fun path(app: GlassApp) = "glassio-" + HaDevice.slug(app).replace('_', '-')
    /** The dashboard is in Home Assistant (as far as this TV knows). */
    fun ready(app: GlassApp) = sp(app).getString("dash", "").orEmpty().startsWith(HaHome.url(app) + "|")
    /** Where a tap on a notification goes inside Home Assistant, or null while there is no dashboard. */
    // ("page": the tap opens the TV's own remote page, the whole screen with nothing of Home Assistant's round it: his ask.
    // At home only, as the page comes from the TV.)
    fun link(app: GlassApp): String? = if (!ready(app) || app.settings.haRemoteView == "page") null else "/" + path(app) + "/" + view(app)
    /** The view in use: the one chosen, else the touch pad by http and the buttons by https. */
    fun view(app: GlassApp) = when (app.settings.haRemoteView) { "touch" -> "touch"; "buttons" -> "buttons"; else -> if (HaHome.url(app).startsWith("https")) "buttons" else "touch" }
    @Volatile var status = ""; private set
    @Volatile private var refusedAt = 0L

    /** Blocking. WebSocket commands in order; each one's answer (`success`, `result` / `error`). Stops at a refused sign-in. */
    internal fun calls(base: String, token: String, cmds: List<JSONObject>): List<JSONObject> {
        val out = ArrayList<JSONObject>(); val done = CountDownLatch(1)
        val ws = http.newWebSocket(Request.Builder().url(base.replaceFirst(Regex("^http"), "ws") + "/api/websocket").build(), object : WebSocketListener() {
            fun next(s: WebSocket) { if (out.size >= cmds.size) done.countDown() else s.send(JSONObject(cmds[out.size].toString()).put("id", out.size + 1).toString()) }
            override fun onMessage(webSocket: WebSocket, text: String) {
                val j = runCatching { JSONObject(text) }.getOrNull() ?: return
                when (j.optString("type")) {
                    "auth_required" -> webSocket.send(JSONObject().put("type", "auth").put("access_token", token).toString())
                    "auth_invalid" -> done.countDown()
                    "auth_ok" -> next(webSocket)
                    "result" -> { synchronized(out) { out.add(j) }; next(webSocket) }
                }
            }
            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) { done.countDown() }
        })
        done.await(20, TimeUnit.SECONDS)
        ws.close(1000, null)
        return synchronized(out) { out.toList() }
    }

    private fun button(app: GlassApp, key: String, icon: String, name: String) = JSONObject().put("type", "button").put("icon", icon).put("name", name).put("show_name", false)
        .put("icon_height", "44px").put("tap_action", JSONObject().put("action", "perform-action").put("perform_action", "notify.mobile_app_" + HaDevice.slug(app))
            .put("data", JSONObject().put("message", "command_key").put("data", JSONObject().put("key", key))))

    /** The dashboard as Home Assistant keeps it. */
    private fun config(app: GlassApp, remote: String?): JSONObject {
        val keys = listOf(
            Triple("back", "mdi:arrow-left", "Back"), Triple("up", "mdi:chevron-up", "Up"), Triple("power", "mdi:power", "Power"),
            Triple("left", "mdi:chevron-left", "Left"), Triple("ok", "mdi:circle-slice-8", "OK"), Triple("right", "mdi:chevron-right", "Right"),
            Triple("home", "mdi:television", "Home"), Triple("down", "mdi:chevron-down", "Down"), Triple("play", "mdi:play-pause", "Play / Pause"),
            Triple("voldown", "mdi:volume-minus", "Volume down"), Triple("mute", "mdi:volume-mute", "Mute"), Triple("volup", "mdi:volume-plus", "Volume up"),
            Triple("previous", "mdi:skip-previous", "Previous"), Triple("stop", "mdi:stop", "Stop"), Triple("next", "mdi:skip-next", "Next"))
        val grid = JSONObject().put("type", "grid").put("columns", 3).put("square", true).put("cards", JSONArray().also { a -> keys.forEach { (k, i, n) -> a.put(button(app, k, i, n)) } })
        val views = JSONArray()
        if (remote != null) views.put(JSONObject().put("title", "Touch").put("path", "touch").put("icon", "mdi:gesture-swipe").put("panel", true)
            .put("cards", JSONArray().put(JSONObject().put("type", "iframe").put("url", remote).put("aspect_ratio", "185%"))))
        views.put(JSONObject().put("title", "Buttons").put("path", "buttons").put("icon", "mdi:remote-tv").put("cards", JSONArray().put(grid)))
        return JSONObject().put("title", HaHome.tvName(app)).put("views", views)
    }

    /**
     * Blocking. Makes the dashboard when it isn't there, and writes it again when it changed (the TV's address is in it).
     * Asked at linking and with the sensors every few minutes; nothing is sent while what Home Assistant has is the same.
     */
    @Synchronized fun ensure(app: GlassApp, force: Boolean = false) {
        val st = app.settings
        // (Its buttons are commands to this TV as a device there: without both it would be a page of dead buttons.)
        if (!st.haDash || !st.haDevice || !st.haCommands || !HaHome.ready(app) || HaDevice.webhook(app) == null) {
            // (Switched off after it was written: taken out of Home Assistant, not left there as a page of dead buttons.)
            if (HaHome.ready(app) && sp(app).getString("dash", "").orEmpty().isNotBlank()) runCatching { remove(app) }
            return
        }
        // (Refused (a token that isn't an administrator's): asked again after six hours, or when asked for by hand.)
        if (!force && refusedAt != 0L && android.os.SystemClock.uptimeMillis() - refusedAt < 6 * 3600_000L) return
        val base = HaHome.url(app); val p = path(app)
        val cfg = config(app, TvRemote.address(app))
        val mark = base + "|" + p + "|" + cfg.toString().hashCode()
        if (!force && sp(app).getString("dash", "") == mark) return
        val r = calls(base, HaHome.token(app), listOf(
            JSONObject().put("type", "lovelace/dashboards/create").put("url_path", p).put("title", HaHome.tvName(app)).put("icon", "mdi:remote-tv")
                .put("show_in_sidebar", true).put("require_admin", false).put("mode", "storage"),
            JSONObject().put("type", "lovelace/config/save").put("url_path", p).put("config", cfg)))
        // (The first is refused when the dashboard is there already: what counts is the second.)
        val saved = r.getOrNull(1)
        refusedAt = if (saved?.optBoolean("success") == true) 0L else android.os.SystemClock.uptimeMillis()
        if (saved?.optBoolean("success") == true) { sp(app).edit().putString("dash", mark).apply(); status = "In Home Assistant"; Glog.i("Home Assistant: the remote's dashboard is written (/$p)") }
        else {
            val why = (saved ?: r.firstOrNull())?.optJSONObject("error")?.optString("message").orEmpty()
            status = if (r.isEmpty()) "Home Assistant didn't answer" else "Home Assistant refused: " + why.ifBlank { "it needs an administrator's token" }.take(80)
            Glog.w("Home Assistant: the remote's dashboard wasn't written (${r.size} answers, ${(saved ?: r.firstOrNull())?.optJSONObject("error")?.optString("code")})")
        }
    }

    /** Blocking. Takes the dashboard out of Home Assistant (the switch turned off). */
    @Synchronized fun remove(app: GlassApp) {
        if (!HaHome.ready(app)) return
        val p = path(app)
        calls(HaHome.url(app), HaHome.token(app), listOf(JSONObject().put("type", "lovelace/config/delete").put("url_path", p),
            JSONObject().put("type", "lovelace/dashboards/delete").put("dashboard_id", p.replace('-', '_'))))
        sp(app).edit().remove("dash").apply(); status = ""
        Glog.i("Home Assistant: the remote's dashboard is taken out")
    }
}
