package com.glasslauncher.tv.net

import android.content.Context
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.PlaybackState
import com.glasslauncher.tv.GlassApp
import com.glasslauncher.tv.data.Bg
import com.glasslauncher.tv.data.Glog
import com.glasslauncher.tv.data.Store
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit

/**
 * Glassio as a device inside Home Assistant, with nothing to install there (his ask: "I link it and it is in Home
 * Assistant itself"). It registers through Home Assistant's own `mobile_app` integration, the way its phone apps do:
 * a device named after the TV with sensors (what the TV shows, the app in front, what plays and whether it plays),
 * and a `notify.mobile_app_<tv>` action whose notifications arrive on the WebSocket Glassio already holds (Home
 * Assistant's "local push": no Google service in between).
 *
 * A notification is a card on the TV (title, message; `data.camera`: the camera pop-up; `data.actions`: OK on the
 * card sends the first one back as the event `mobile_app_notification_action`). A `message` that starts with
 * `command_` does something instead, with the names Home Assistant's Android app uses where it has them:
 * `command_media` (`media_command`: play, pause, play_pause, next, previous, stop), `command_launch_app`
 * (`package_name`), `command_screen_on`, and Glassio's own `command_tv_off`, `command_screensaver`, `command_job`
 * (`job`: one of the remote buttons' jobs). Commands only with *Home Assistant runs Glassio* on.
 *
 * The other way: what plays on the TV as a live notification on the phones chosen (Home Assistant's "Live
 * Activities" on iOS, "Live Updates" on Android: `live_update` with a `tag`), with Play / Pause, Next and TV off
 * buttons that come back as `mobile_app_notification_action` events.
 */
object HaDevice {
    private val JSON = "application/json".toMediaType()
    private val http by lazy { Net.ok.newBuilder().connectTimeout(6, TimeUnit.SECONDS).readTimeout(10, TimeUnit.SECONDS).build() }
    private val main = android.os.Handler(android.os.Looper.getMainLooper())
    /** Kept apart from the settings (never in a backup, a sync or a report): the registration is this TV's with this Home Assistant. */
    private fun sp(ctx: Context) = ctx.getSharedPreferences("ha_device", Context.MODE_PRIVATE)
    private fun deviceId(ctx: Context) = sp(ctx).getString("id", null) ?: java.util.UUID.randomUUID().toString().also { sp(ctx).edit().putString("id", it).apply() }

    /** The webhook of the registration with the Home Assistant in use, or null when there is none. */
    fun webhook(app: GlassApp): String? = sp(app).let { p -> p.getString("webhook", null)?.takeIf { it.isNotBlank() && p.getString("at", "") == HaHome.url(app) } }
    @Volatile var status = "Not registered"; private set

    /** What plays on the TV now, from any app's media session (a film in a streaming app as much as a song). */
    class Media(val pkg: String, val app: String, val title: String, val artist: String, val playing: Boolean, val durationS: Long, val positionS: Long, val ctl: MediaController?,
                /** Its picture: an address the app gives (a film's poster, a video's still), else the picture itself. */
                val artUrl: String? = null, val art: android.graphics.Bitmap? = null)
    @Volatile private var labels = HashMap<String, String>()
    private fun label(ctx: Context, pkg: String) = labels[pkg] ?: runCatching { ctx.packageManager.getApplicationLabel(ctx.packageManager.getApplicationInfo(pkg, 0)).toString() }.getOrDefault(pkg).also {
        labels = HashMap(labels).apply { put(pkg, it) } }
    private const val LEGACY = com.glasslauncher.tv.data.NuvioLaunch.LEGACY_PKG
    private class Named(val key: String, val name: String, val poster: String, val art: android.graphics.Bitmap?, val at: Long)
    @Volatile private var named: Named? = null
    @Volatile private var watchAt = 0L
    /** Nuvio Legacy's title as the notification shows any other: its name and poster by its IMDb number (looked up once, again a minute later when that failed). */
    private fun legacy(ctx: Context, n: com.glasslauncher.tv.data.NuvioWatch.Now): Media {
        val series = n.season > 0 || n.episode > 0
        val key = (if (series) "series:" else "movie:") + n.imdb
        val now = android.os.SystemClock.uptimeMillis()
        var k = named?.takeIf { it.key == key && (it.name.isNotBlank() || now - it.at < 60_000) }
        // (Never from the main thread: this is also read for a line of the log.)
        if (k == null && android.os.Looper.myLooper() != android.os.Looper.getMainLooper()) {
            val meta = runCatching { (ctx.applicationContext as GlassApp).http.json("https://v3-cinemeta.strem.io/meta/" + (if (series) "series" else "movie") + "/" + n.imdb + ".json", 7L * 24 * 3600_000).optJSONObject("meta") }.getOrNull()
            val poster = meta?.optString("poster").orEmpty().takeIf { it.startsWith("https://") }.orEmpty()
            val art = if (poster.isBlank()) null else runCatching { http.newCall(Request.Builder().url(poster).build()).execute().use { r -> r.body?.byteStream()?.let { android.graphics.BitmapFactory.decodeStream(it) } } }.getOrNull()
            k = Named(key, meta?.optString("name").orEmpty().trim(), poster, art, now); named = k
        }
        val app = label(ctx, LEGACY)
        return Media(LEGACY, app, k?.name.orEmpty().ifBlank { app }, if (series) "S" + n.season + " · E" + n.episode else "", n.playing, n.durationS, n.positionS, null, k?.poster.orEmpty().ifBlank { null }, k?.art)
    }
    fun media(ctx: Context): Media? = runCatching {
        val all = com.glasslauncher.tv.data.NowPlaying.sessions(ctx).filter { it.packageName != ctx.packageName }
        fun st(c: MediaController) = c.playbackState?.state
        fun plays(c: MediaController) = st(c) == PlaybackState.STATE_PLAYING || st(c) == PlaybackState.STATE_BUFFERING
        // (Nuvio Legacy has no media session: what plays in it is read from its own log. It comes before a session only paused; the GitHub build's.)
        val nv = if (Store.PLAY) null else com.glasslauncher.tv.data.NuvioWatch.now()
        val c = all.firstOrNull { plays(it) && (nv == null || it.packageName != LEGACY) } ?: nv?.let { return legacy(ctx, it) } ?: all.firstOrNull { st(it) == PlaybackState.STATE_PAUSED }
            // (No session to read (no notification access): the song Glassio's own player shows, when it has one.)
            ?: return com.glasslauncher.tv.data.NowPlaying.track.value?.let { t -> Media(t.pkg, label(ctx, t.pkg), t.title, t.artist, t.playing, t.duration / 1000, t.positionNow() / 1000, null, art = t.art) }
        val m = c.metadata
        val title = (m?.getString(MediaMetadata.METADATA_KEY_DISPLAY_TITLE) ?: m?.getString(MediaMetadata.METADATA_KEY_TITLE)).orEmpty().trim()
        val artist = (m?.getString(MediaMetadata.METADATA_KEY_ARTIST) ?: m?.getString(MediaMetadata.METADATA_KEY_DISPLAY_SUBTITLE)).orEmpty().trim()
        val dur = (m?.getLong(MediaMetadata.METADATA_KEY_DURATION) ?: 0L).coerceAtLeast(0L) / 1000
        val ps = c.playbackState
        val playing = st(c) == PlaybackState.STATE_PLAYING || st(c) == PlaybackState.STATE_BUFFERING
        val pos = ((ps?.position ?: 0L) + (if (playing && ps != null) ((android.os.SystemClock.elapsedRealtime() - ps.lastPositionUpdateTime) * ps.playbackSpeed).toLong() else 0L)).coerceAtLeast(0L) / 1000
        val artUrl = listOf(MediaMetadata.METADATA_KEY_ART_URI, MediaMetadata.METADATA_KEY_ALBUM_ART_URI, MediaMetadata.METADATA_KEY_DISPLAY_ICON_URI)
            .firstNotNullOfOrNull { k -> m?.getString(k)?.takeIf { it.startsWith("https://") } }
        val art = listOf(MediaMetadata.METADATA_KEY_ART, MediaMetadata.METADATA_KEY_ALBUM_ART, MediaMetadata.METADATA_KEY_DISPLAY_ICON).firstNotNullOfOrNull { k -> m?.getBitmap(k) }
            ?: com.glasslauncher.tv.data.NowPlaying.track.value?.takeIf { it.pkg == c.packageName }?.art
        Media(c.packageName, label(ctx, c.packageName), title, artist, playing, dur, pos, c, artUrl, art)
    }.getOrNull()

    // ---- The registration and its sensors

    private fun postJson(url: String, body: JSONObject, token: String? = null): Pair<Int, String> {
        val b = Request.Builder().url(url).post(body.toString().toRequestBody(JSON))
        if (token != null) b.header("Authorization", "Bearer $token")
        return http.newCall(b.build()).execute().use { r -> r.code to r.body?.string().orEmpty() }
    }

    /** Blocking. Registers this TV (once per Home Assistant; again when Home Assistant forgot it). True when it stands. */
    @Synchronized fun register(app: GlassApp, again: Boolean = false): Boolean {
        if (!HaHome.ready(app)) { status = "Not linked"; return false }
        if (!again && webhook(app) != null) return true
        val name = nameFor(app)
        val body = JSONObject().put("app_id", app.packageName).put("app_name", "Glassio").put("app_version", com.glasslauncher.tv.BuildConfig.VERSION_NAME)
            .put("device_name", name).put("manufacturer", android.os.Build.MANUFACTURER).put("model", android.os.Build.MODEL)
            .put("os_name", "Android TV").put("os_version", android.os.Build.VERSION.RELEASE).put("device_id", deviceId(app))
            .put("supports_encryption", false).put("app_data", JSONObject().put("push_websocket_channel", true))
        val (code, text) = runCatching { postJson(HaHome.url(app) + "/api/mobile_app/registrations", body, HaHome.token(app)) }.getOrElse { status = "Home Assistant didn't answer"; return false }
        if (code == 404) { status = "Home Assistant's Mobile App integration is off"; Glog.w("Home Assistant: no mobile_app integration (HTTP 404)"); return false }
        val hook = runCatching { JSONObject(text).optString("webhook_id") }.getOrDefault("")
        if (code !in 200..299 || hook.isBlank()) { status = "Home Assistant refused the registration (HTTP $code)"; Glog.w("Home Assistant: registration refused (HTTP $code)"); return false }
        sp(app).edit().putString("webhook", hook).putString("at", HaHome.url(app)).putString("name", name).putBoolean("sensors", false).apply()
        lastSent = ""
        status = com.glasslauncher.tv.data.I18n.say("In Home Assistant as {n}", name)
        Glog.i("Home Assistant: this TV is registered as a device")
        return true
    }
    /** Forgets the registration here (the device stays in Home Assistant until it is deleted there). */
    fun forget(app: GlassApp) { sp(app).edit().remove("webhook").remove("at").remove("sensors").apply(); status = "Not registered"; lastSent = "" }

    private fun hook(app: GlassApp, type: String, data: Any): Pair<Int, String>? {
        val id = webhook(app) ?: return null
        return runCatching { postJson(HaHome.url(app) + "/api/webhook/" + id, JSONObject().put("type", type).put("data", data)) }
            .onFailure { Glog.w("Home Assistant: the device's webhook (${it.javaClass.simpleName})") }.getOrNull()
    }

    private class Sensor(val id: String, val name: String, val binary: Boolean, val icon: String, val state: Any, val attrs: JSONObject = JSONObject())
    private fun sensors(app: GlassApp): List<Sensor> {
        val saver = com.glasslauncher.tv.saver.HomeSaver.state.value == 1 || com.glasslauncher.tv.saver.GlassDreamService.current != null || com.glasslauncher.tv.saver.SaverControl.inSaver
        val awake = runCatching { app.getSystemService(android.os.PowerManager::class.java)?.isInteractive != false }.getOrDefault(true)
        val home = com.glasslauncher.tv.KeyHub.glassioInFront
        // (The Play build says only "an app": its accessibility declaration lists what the app in front is used for.)
        val pkg = if (Store.PLAY || home) null else com.glasslauncher.tv.KeyHub.frontPackage
        val m = media(app)
        val screen = if (!awake) "off" else if (saver) "screensaver" else if (home) "home" else "app"
        return listOf(
            Sensor("screen", "Screen", false, when (screen) { "off" -> "mdi:television-off"; "screensaver" -> "mdi:television-ambient-light"; "home" -> "mdi:television-guide"; else -> "mdi:television-play" }, screen),
            Sensor("app", "App", false, "mdi:apps", if (!awake) "" else if (home) "Glassio" else pkg?.let { label(app, it) }.orEmpty(), JSONObject().put("package", if (home) app.packageName else pkg.orEmpty())),
            Sensor("media", "Media", false, "mdi:play-box-outline", m?.title.orEmpty().take(250), JSONObject().put("artist", m?.artist.orEmpty()).put("app", m?.app.orEmpty())
                .put("package", m?.pkg.orEmpty()).put("duration", m?.durationS ?: 0)),
            Sensor("playing", "Playing", true, if (m?.playing == true) "mdi:play" else "mdi:pause", m?.playing == true),
        )
    }

    @Volatile private var lastSent = ""
    @Volatile private var lastAt = 0L
    @Volatile private var busy = false

    /**
     * Called every second while the devices' connection is up: registers when asked for, sends the sensors when one
     * changed (and every five minutes), keeps the phones' live notification in step. Off the caller's thread.
     */
    fun tick(app: GlassApp) {
        val st = app.settings
        if ((!st.haDevice && !st.haLive) || busy) return
        busy = true
        Bg.io("glass-ha-device") {
            try {
                if (st.haDevice) {
                    if (webhook(app) == null) {
                        val t = android.os.SystemClock.uptimeMillis()
                        if (t < regAfter) return@io
                        if (!register(app)) { regAfter = t + regWait; regWait = (regWait * 2).coerceAtMost(1_800_000L); return@io }
                        regWait = 30_000L; regAfter = 0L
                    }
                    val p = sp(app)
                    val list = sensors(app)
                    if (!p.getBoolean("sensors", false)) {
                        var ok = true
                        list.forEach { s ->
                            val r = hook(app, "register_sensor", JSONObject().put("type", if (s.binary) "binary_sensor" else "sensor").put("unique_id", s.id).put("name", s.name)
                                .put("state", s.state).put("icon", s.icon).put("attributes", s.attrs))
                            if (r == null || r.first !in 200..299) ok = false
                            if (r?.first == 410) { forget(app); return@io }
                        }
                        if (ok) p.edit().putBoolean("sensors", true).apply()
                    }
                    val sig = list.joinToString("|") { it.id + "=" + it.state + it.attrs }
                    val now = android.os.SystemClock.uptimeMillis()
                    if (sig != lastSent || now - lastAt > 300_000) {
                        val arr = JSONArray(); list.forEach { s -> arr.put(JSONObject().put("type", if (s.binary) "binary_sensor" else "sensor").put("unique_id", s.id).put("state", s.state).put("icon", s.icon).put("attributes", s.attrs)) }
                        val r = hook(app, "update_sensor_states", arr)
                        // (Deleted in Home Assistant: registered again at the next tick.)
                        if (r?.first == 410) { forget(app); Glog.i("Home Assistant: the device was removed there, registering again") }
                        else if (r != null && r.first in 200..299) { lastSent = sig; lastAt = now; status = com.glasslauncher.tv.data.I18n.say("In Home Assistant as {n}", HaHome.tvName(app)) }
                    }
                }
                if (st.haLive) live(app)
                // (The remote's dashboard in Home Assistant: made once, written again when the TV's address changes.)
                // (On its own thread: a Home Assistant that doesn't answer it must not hold the sensors and the notification.)
                android.os.SystemClock.uptimeMillis().let { n -> if (dashAt == 0L || n - dashAt > 300_000 || dashFor != HaHome.url(app)) { dashAt = n; dashFor = HaHome.url(app)
                    Bg.io("glass-ha-dash") { runCatching { HaDash.ensure(app) }.onFailure { Glog.w("Home Assistant: the remote's dashboard (${it.javaClass.simpleName})") } } } }
            } finally { busy = false }
        }
    }

    // ---- From Home Assistant: its notifications for this TV

    /** A notification from `notify.mobile_app_<tv>` (main thread free: called on the socket's thread). */
    fun pushed(app: GlassApp, ev: JSONObject) {
        val msg = ev.optString("message").trim(); val title = ev.optString("title").trim()
        val data = ev.optJSONObject("data") ?: JSONObject()
        // (Another TV's "what plays" notification, sent to every phone of Home Assistant: this TV is one of them there.)
        if (data.optBoolean("live_update") || data.optString("tag").startsWith("glassio_")) return
        if (msg == "clear_notification") { main.post { runCatching { com.glasslauncher.tv.Notice.close() } }; return }
        if (msg.startsWith("command_")) {
            if (!app.settings.haCommands) { Glog.i("Home Assistant: a command came, but running Glassio from it is off"); return }
            command(app, msg.removePrefix("command_"), data); return
        }
        if (!app.settings.haNotify || (msg.isBlank() && title.isBlank())) return
        if (data.optString("camera").isNotBlank() || data.optString("video_url").isNotBlank()) {
            val d = JSONObject(data.toString()).put("title", title).put("message", msg)
            if (data.has("seconds") && !data.has("duration")) d.put("duration", data.optInt("seconds"))
            if (runCatching { NotifyServer.show(app, d) }.isSuccess) return
        }
        // (OK on the card: its first action goes back to Home Assistant, as a tap on a phone's notification button does.)
        val first = data.optJSONArray("actions")?.optJSONObject(0)
        val onOk: (() -> Unit)? = first?.optString("action")?.takeIf { it.isNotBlank() }?.let { a -> { Bg.io("glass-ha-action") {
            hook(app, "fire_event", JSONObject().put("event_type", "mobile_app_notification_action").put("event_data", JSONObject().put("action", a).put("tag", data.optString("tag")))) } } }
        val secs = (data.optInt("duration", 0).takeIf { it > 0 } ?: data.optInt("seconds", 0)).takeIf { it in 3..120 } ?: app.settings.haAlertSec
        Glog.i("Home Assistant: a notification for this TV")
        val (sound, chime) = HaHome.soundAsked(app, data)
        HaHome.show(app, data, chime) { p -> com.glasslauncher.tv.Notice.Card("Home Assistant", (title.ifBlank { msg }).take(80), (if (title.isBlank()) "" else msg).take(200), emptyList(), secs, onOk, sound = sound, photo = p) }
    }

    /** One of the commands above; [what] without its "command_". Also the phones' buttons and Home Assistant's event. */
    fun command(app: GlassApp, what: String, data: JSONObject) {
        Glog.i("Home Assistant: command $what")
        when (what) {
            "media" -> Bg.io("glass-ha-media") {
                val m = media(app) ?: return@io
                val NP = com.glasslauncher.tv.data.NowPlaying
                // (Nuvio Legacy takes no media key: its own checked key press.)
                if (m.ctl == null && m.pkg == LEGACY) {
                    when (data.optString("media_command").ifBlank { data.optString("command") }) { "play" -> NuvioControl.play(app, true); "pause" -> NuvioControl.play(app, false); "play_pause" -> NuvioControl.play(app, null) }
                    lastAt = 0L; liveSig = ""; return@io }
                val t = m.ctl?.transportControls ?: run {
                    when (data.optString("media_command").ifBlank { data.optString("command") }) { "play", "pause", "play_pause" -> main.post { NP.playPause() }; "next" -> NP.next(); "previous" -> NP.previous(); "stop" -> NP.stop() }
                    lastAt = 0L; return@io }
                runCatching { when (data.optString("media_command").ifBlank { data.optString("command") }) {
                    "play" -> t.play(); "pause" -> t.pause(); "play_pause" -> if (m.playing) t.pause() else t.play()
                    "next" -> t.skipToNext(); "previous" -> t.skipToPrevious(); "stop" -> t.stop()
                    "fast_forward" -> t.fastForward(); "rewind" -> t.rewind() } }.onFailure { Glog.w("Home Assistant: the media command", it) }
                lastAt = 0L
            }
            "launch_app" -> data.optString("package_name").takeIf { it.isNotBlank() }?.let { p -> main.post { com.glasslauncher.tv.data.RemoteMap.run(app, com.glasslauncher.tv.data.RemoteMap.Map(0, "app:$p", p)) } }
            "tv_off", "screen_off" -> com.glasslauncher.tv.data.SleepTimer.sleepNow(app)
            // (A sleeping TV is only woken where TV access has worked: nothing else may wake the screen.)
            "tv_on", "screen_on" -> Bg.io("glass-ha-wake") { if (com.glasslauncher.tv.data.LocalShell.worked(app)) com.glasslauncher.tv.data.LocalShell.run(app, "input keyevent 224") }
            "screensaver" -> main.post { app.startActivity(android.content.Intent(app, com.glasslauncher.tv.MainActivity::class.java).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK).putExtra("start_saver", true)) }
            // (A button of the remote's dashboard in Home Assistant.)
            "key" -> { TvRemote.key(app, data.optString("key")); lastAt = 0L }
            "job" -> HaHome.job(app, data.optString("job"), data.optString("label"))
        }
    }

    // ---- To the phones: what plays, as a live notification

    /**
     * The name this TV registers under: its own when that is in Latin letters, else Glassio and the model (Home Assistant
     * makes the notify action's name from it in its own way for other writing, which Glassio can't follow).
     */
    private fun nameFor(app: GlassApp): String = HaHome.tvName(app).takeIf { n -> n.isNotBlank() && n.all { it.code in 32..126 } && HaHome.slug(n).isNotBlank() }
        ?: ("Glassio " + android.os.Build.MODEL.filter { it.code in 32..126 }).trim()
    /** Its name as Home Assistant has it: the one it was registered with (a later rename of the TV doesn't change it there). */
    fun slug(app: GlassApp) = HaHome.slug(sp(app).getString("name", null)?.takeIf { it.isNotBlank() } ?: nameFor(app)).ifBlank { "tv" }
    private fun tag(app: GlassApp) = "glassio_" + slug(app)
    /** The prefix of this TV's buttons on the phones' notification. */
    fun actionPrefix(app: GlassApp) = "GLASSIO_" + slug(app).uppercase() + "_"

    // The picture of what plays, for the phone: one at a time, under a name nobody can guess (the phone's app fetches
    // it from the TV's own page server, which answers that one name without the page's code).
    @Volatile private var artName = ""
    @Volatile private var artBytes: ByteArray? = null
    @Volatile private var artKey = ""
    /** The picture kept under [name] ("<random>.jpg"), for the page server. */
    fun artFor(name: String): ByteArray? = artBytes?.takeIf { name.isNotBlank() && name == artName }
    /** The address of this title's picture for a phone, or null: the app's own https address, else the picture served by the TV. */
    private fun artAddress(app: GlassApp, m: Media): String? {
        m.artUrl?.let { return it }
        val b = m.art?.takeIf { !it.isRecycled } ?: return null
        // (Kept by what plays, not by the picture object: a session gives a new object at every reading, so the picture
        // was made again and the notification sent again every two seconds.)
        val key = m.pkg + "|" + m.title + "|" + b.width + "x" + b.height
        if (key != artKey || artBytes == null) {
            val out = java.io.ByteArrayOutputStream()
            val k = 640f / maxOf(b.width, b.height)
            val small = runCatching { if (k < 1f) android.graphics.Bitmap.createScaledBitmap(b, (b.width * k).toInt().coerceAtLeast(1), (b.height * k).toInt().coerceAtLeast(1), true) else b }.getOrNull() ?: return null
            // (A hardware picture can't be compressed as it is.)
            val soft = if (small.config == android.graphics.Bitmap.Config.HARDWARE) small.copy(android.graphics.Bitmap.Config.ARGB_8888, false) ?: return null else small
            if (!runCatching { soft.compress(android.graphics.Bitmap.CompressFormat.JPEG, 82, out) }.getOrDefault(false)) return null
            artBytes = out.toByteArray(); artKey = key; artName = Net.token() + ".jpg"
        }
        // (The address alone: asked every second, `start` would also hold the phone page's own closing time off for ever.)
        val page = PhoneHost.base(app) ?: return null
        return "$page/ha/art/$artName"
    }

    @Volatile private var liveSig = ""
    @Volatile private var dashAt = 0L
    @Volatile private var dashFor = ""
    @Volatile private var phonesFor = ""
    @Volatile private var liveUp = false
    @Volatile private var liveGoneAt = 0L
    @Volatile private var liveSentAt = 0L

    /** Blocking. The `notify.mobile_app_…` actions of Home Assistant's phones (not this TV's own): (service, name). */
    fun phones(app: GlassApp): List<Pair<String, String>> {
        val req = Request.Builder().url(HaHome.url(app) + "/api/services").header("Authorization", "Bearer ${HaHome.token(app)}").build()
        val text = http.newCall(req).execute().use { r -> check(r.isSuccessful) { "Home Assistant answered HTTP ${r.code}" }; r.body?.string().orEmpty() }
        val arr = JSONArray(text)
        val mine = "mobile_app_" + slug(app)
        for (k in 0 until arr.length()) {
            val o = arr.optJSONObject(k) ?: continue
            if (o.optString("domain") != "notify") continue
            val sv = o.optJSONObject("services") ?: continue
            return sv.keys().asSequence().filter { it.startsWith("mobile_app_") && it != mine }.map { it to it.removePrefix("mobile_app_").replace('_', ' ').replaceFirstChar { c -> c.uppercase() } }.sortedBy { it.second }.toList()
        }
        return emptyList()
    }

    // (What the last notification got back: a refusal was silent, so a notification that never came said nothing why.)
    @Volatile var lastNotify = ""
    private val notifyWarned = java.util.Collections.synchronizedSet(HashSet<String>())
    private fun notify(app: GlassApp, service: String, body: JSONObject) = runCatching {
        val code = postJson(HaHome.url(app) + "/api/services/notify/$service", body, HaHome.token(app)).first
        lastNotify = "HTTP $code"
        if (code !in 200..299 && notifyWarned.add("$service $code")) Glog.w("Home Assistant: the phone's notification answered HTTP $code (notify.$service)")
        code in 200..299 }
        .onFailure { lastNotify = it.javaClass.simpleName; Glog.w("Home Assistant: the phone's notification (${it.javaClass.simpleName})") }.getOrDefault(false)
    /** For a check: what the live notification is doing now, in one line (no address, no token). */
    fun liveState(app: GlassApp): String {
        val st = app.settings
        val m = runCatching { media(app) }.getOrNull()
        return "device=${st.haDevice} live=${st.haLive} what=${st.haLiveWhat} chosenPhones=${st.haPhones.size} phones=${runCatching { livePhones(app).size }.getOrDefault(-1)} " +
            "registered=${webhook(app) != null} media=${m?.let { (if (it.playing) "playing" else "paused") + " dur=" + it.durationS + " pkg=" + it.pkg } ?: "none"} up=$liveUp last=$lastNotify"
    }

    @Volatile private var liveTitle = ""
    @Volatile private var liveAgainAt = 0L
    @Volatile private var pausedAt = 0L
    @Volatile private var phonesAt = 0L
    @Volatile private var phonesAll: List<String> = emptyList()
    /** The phones the notification goes to: the ones chosen, else every phone with Home Assistant's app (read every 10 minutes). */
    private fun livePhones(app: GlassApp): List<String> {
        app.settings.haPhones.takeIf { it.isNotEmpty() }?.let { return it }
        val now = android.os.SystemClock.uptimeMillis()
        if (phonesAt == 0L || phonesFor != HaHome.url(app) || now - phonesAt > 600_000 || (phonesAll.isEmpty() && now - phonesAt > 30_000)) {
            phonesAt = now; if (phonesFor != HaHome.url(app)) { phonesFor = HaHome.url(app); phonesAll = emptyList() }
            runCatching { phones(app).map { it.first } }.onSuccess { phonesAll = it }.onFailure { Glog.w("Home Assistant: its phones couldn't be read (${it.javaClass.simpleName})") }
        }
        return phonesAll
    }
    private fun endLive(app: GlassApp, phones: List<String>) {
        // (Not taken away from any phone, Home Assistant restarting just then: it stays "up" here and is asked again at the
        // next look, five times at most, else the phones would keep it with its timer running.)
        val gone = phones.map { notify(app, it, JSONObject().put("message", "clear_notification").put("data", JSONObject().put("tag", tag(app)))) }
        if (gone.isNotEmpty() && gone.none { it } && ++endTries < 5) return
        endTries = 0
        liveUp = false; liveTitle = ""
        sp(app).edit().putBoolean("liveUp", false).apply()
    }
    @Volatile private var liveChecked = false
    @Volatile private var endTries = 0
    // A registration Home Assistant refused is asked again later, not every second (30 s, doubling to half an hour).
    @Volatile private var regAfter = 0L
    @Volatile private var regWait = 30_000L
    /** An icon for what plays, by its app (Home Assistant's phones draw only an icon in a live notification, never a picture). */
    private fun liveIcon(m: Media): String {
        val p = m.pkg.lowercase()
        return when {
            "youtube" in p || "smarttube" in p || "electriceel" in p || "tizentube" in p -> "mdi:youtube"
            "netflix" in p -> "mdi:netflix"
            "spotify" in p -> "mdi:spotify"
            "soundcloud" in p -> "mdi:soundcloud"
            "apple" in p && "music" in p -> "mdi:music"
            "plex" in p -> "mdi:plex"
            "jellyfin" in p -> "mdi:jellyfish"
            com.glasslauncher.tv.data.NowPlaying.track.value?.pkg == m.pkg -> "mdi:music"
            else -> "mdi:movie-open-play"
        }
    }
    // The picture's own colour, for the live notification's ground and bar (kept per picture).
    @Volatile private var tintKey = ""
    @Volatile private var tint: Pair<String, String>? = null
    private fun liveTint(m: Media): Pair<String, String>? {
        val b = m.art?.takeIf { !it.isRecycled } ?: return null
        val key = m.pkg + "|" + m.title + "|" + b.width + "x" + b.height
        if (key == tintKey) return tint
        tintKey = key
        tint = runCatching {
            val soft = if (b.config == android.graphics.Bitmap.Config.HARDWARE) b.copy(android.graphics.Bitmap.Config.ARGB_8888, false) else b
            val one = android.graphics.Bitmap.createScaledBitmap(soft, 1, 1, true)
            val hsv = FloatArray(3); android.graphics.Color.colorToHSV(one.getPixel(0, 0), hsv)
            fun hex(c: Int) = String.format("#%06X", c and 0xFFFFFF)
            // (A dark ground of the picture's colour, so white writing reads on it; a bright bar of the same colour.)
            val ground = android.graphics.Color.HSVToColor(floatArrayOf(hsv[0], (hsv[1] * 1.1f).coerceAtMost(0.75f), 0.24f))
            val bar = android.graphics.Color.HSVToColor(floatArrayOf(hsv[0], (hsv[1] * 0.9f).coerceIn(0.25f, 0.7f), 0.96f))
            hex(ground) to hex(bar)
        }.getOrNull()
        return tint
    }

    /**
     * The live notification. What Home Assistant's apps do with it (their documents, 2026-12): on an iPhone the title is
     * set when the activity starts and can't change, a running timer takes the message's line, the bar takes the short
     * text's corner, and no picture is drawn (an icon and colours only); the same tag updates it, `clear_notification`
     * ends it; a tap opens `url` (a path inside Home Assistant opens in its app, a web address in the browser). So: the
     * title is the film's or the song's own name (another title starts another activity), a paused one has no timer and
     * says Paused, the timer counts to a fixed moment (a relative one starts again at every update), and it ends when
     * nothing plays, after a pause of 5 minutes, and when the TV goes off.
     */
    private fun live(app: GlassApp) {
        val st = app.settings
        // (Nuvio Legacy's log is followed once the notification or the device is on, from wherever it was switched on.)
        android.os.SystemClock.uptimeMillis().let { if (it - watchAt > 60_000) { watchAt = it; com.glasslauncher.tv.data.NuvioWatch.start(app) } }
        val phones = livePhones(app)
        if (phones.isEmpty()) { if (notifyWarned.add("nophones")) Glog.w("Home Assistant: no phone with Home Assistant's app found for the live notification"); return }
        // (Glassio ended with a notification up (an update, a power cut): the phones still show it with its timer running.
        // It is taken away once at the start; what plays now brings a new one.)
        if (!liveChecked) { liveChecked = true; if (sp(app).getBoolean("liveUp", false)) endLive(app, phones) }
        val awake = runCatching { app.getSystemService(android.os.PowerManager::class.java)?.isInteractive != false }.getOrDefault(true)
        val m = if (!awake) null else media(app)?.takeIf { it.title.isNotBlank() && (st.haLiveWhat == "all" || com.glasslauncher.tv.data.NowPlaying.track.value?.pkg == it.pkg || it.durationS > 0 || (it.ctl == null && it.pkg == LEGACY)) }
        val now = android.os.SystemClock.uptimeMillis()
        if (m == null) {
            pausedAt = 0L
            if (liveUp) {
                if (liveGoneAt == 0L) liveGoneAt = now
                if (!awake || now - liveGoneAt > 6_000) { endLive(app, phones); liveSig = ""; liveGoneAt = 0L }
            }
            return
        }
        liveGoneAt = 0L
        if (m.playing) pausedAt = 0L else if (pausedAt == 0L) pausedAt = now
        // (Left paused: the notification goes, and comes back when it plays again or another title comes.)
        if (!m.playing && now - pausedAt > 300_000) {
            if (liveUp) { endLive(app, phones); liveSig = "ended|" + m.pkg + "|" + m.title }
            if (liveSig == "ended|" + m.pkg + "|" + m.title) return
        }
        // (A notification starts with something playing. A song left paused, yesterday's, only updates one already up.)
        if (!m.playing && !liveUp) return
        val art = if (st.haLiveArt) runCatching { artAddress(app, m) }.getOrNull() else null
        val colours = if (st.haLiveColor) liveTint(m) else null
        val link = if (!st.haLiveRemote) null else HaDash.link(app) ?: TvRemote.address(app)
        // (A seek counts as a change: where the title ends, to 5 seconds.)
        val endsAt = if (m.playing && m.durationS > 0) System.currentTimeMillis() / 1000 + (m.durationS - m.positionS).coerceAtLeast(0) else 0L
        val sig = m.pkg + "|" + m.title + "|" + m.artist + "|" + m.playing + "|" + m.durationS + "|" + (art ?: "") + "|" + (link ?: "") + "|" + (colours?.first ?: "") + "|" + endsAt / 5
        // (While it plays the bar is sent again every minute; an iPhone drops updates that come more often.)
        // (And once more 8 seconds after a change: a phone may drop an update that follows another closely, which left
        // the notification on Paused after the title played again.)
        val due = (m.playing && now - liveSentAt > 60_000) || (liveAgainAt != 0L && now >= liveAgainAt)
        val same = sig.substringBeforeLast('|') == liveSig.substringBeforeLast('|') && kotlin.math.abs(endsAt / 5 - (liveSig.substringAfterLast('|').toLongOrNull() ?: 0L)) <= 1
        if ((same && !due) || now - liveSentAt < 2_000) return
        // (An iPhone keeps the title an activity started with: another title ends it first.)
        if (liveUp && liveTitle != m.title) endLive(app, phones)
        liveAgainAt = if (same) 0L else now + 8_000
        if (!liveUp) sp(app).edit().putBoolean("liveUp", true).apply()
        liveSig = sig; liveSentAt = now; liveUp = true; liveTitle = m.title
        val pre = actionPrefix(app)
        val data = JSONObject().put("tag", tag(app)).put("live_update", true).put("silent", true).put("alert_once", true).put("sticky", true)
            .put("notification_icon", if (m.playing) liveIcon(m) else "mdi:pause-circle")
            .put("critical_text", if (m.playing) "Playing" else "Paused")
            // (Nuvio Legacy has no Next.)
            .put("actions", JSONArray().put(JSONObject().put("action", pre + "PLAYPAUSE").put("title", if (m.playing) "Pause" else "Play"))
                .apply { if (m.ctl != null || m.pkg != LEGACY) put(JSONObject().put("action", pre + "NEXT").put("title", "Next")) }.put(JSONObject().put("action", pre + "OFF").put("title", "TV off")))
        if (m.durationS > 0) {
            data.put("progress", m.positionS.coerceAtMost(m.durationS)).put("progress_max", m.durationS)
            if (m.playing) data.put("chronometer", true).put("when", endsAt).put("when_relative", false)
        }
        if (colours != null) data.put("background_color", colours.first).put("text_color", "#FFFFFF").put("progress_bar_color", colours.second).put("notification_icon_color", colours.second).put("color", colours.second)
        // (`image`: the notification's picture where the phone draws one; `icon_url`: Android's large icon beside the words.)
        if (art != null) data.put("image", art).put("icon_url", art)
        if (link != null) data.put("url", link).put("clickAction", link)
        val where = listOf(m.artist, m.app, HaHome.tvName(app)).filter { it.isNotBlank() }.distinct().joinToString(" · ")
        val body = JSONObject().put("title", m.title.take(120)).put("message", if (m.playing) where else "Paused · " + where).put("data", data)
        phones.forEach { notify(app, it, body) }
    }
    fun clearLive(app: GlassApp, phones: List<String>? = null) = Bg.io("glass-ha-live") { endLive(app, phones ?: livePhones(app)); liveSig = "" }
    /** The TV's screen went off: the phones' notification goes at once. */
    fun screenOff(app: GlassApp) { if (liveUp && app.settings.haLive) clearLive(app) }

    /** A button of a phone's notification was tapped (the event `mobile_app_notification_action`). */
    fun phoneAction(app: GlassApp, action: String) {
        val pre = actionPrefix(app)
        if (!app.settings.haLive || !action.startsWith(pre)) return
        when (action.removePrefix(pre)) {
            "PLAYPAUSE" -> command(app, "media", JSONObject().put("media_command", "play_pause"))
            "NEXT" -> command(app, "media", JSONObject().put("media_command", "next"))
            "OFF" -> command(app, "tv_off", JSONObject())
        }
        liveSig = ""
    }
}
