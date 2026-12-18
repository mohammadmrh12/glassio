package com.glasslauncher.tv.net

import androidx.compose.runtime.MutableState
import androidx.compose.runtime.mutableStateOf
import com.glasslauncher.tv.GlassApp
import com.glasslauncher.tv.data.Bg
import com.glasslauncher.tv.data.Glog
import com.glasslauncher.tv.data.I18n
import com.glasslauncher.tv.ui.deviceWord
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.math.roundToInt

/**
 * Home Assistant's devices in Glassio (his ask: "full support"): any entity as a widget, a remote button's job, a row
 * of the menu's Home page, an alert when it changes, and Ask Glassio's lights. Everything goes through Home
 * Assistant's own API with the link and long-lived token already set for the doorbell and the cameras:
 * `/api/states` for the list, `/api/services/<domain>/<service>` to act, and one WebSocket that follows only the
 * entities in use (`subscribe_entities` with their ids: a whole home's sensors would chatter all day on a TV).
 *
 * Besides the devices: Home Assistant can show a card on the TV (event `glassio_notify`), run one of the remote
 * buttons' jobs (event `glassio_command`, off unless turned on), and see what the TV shows (`sensor.glassio_tv`,
 * off unless turned on).
 */
object HaHome {
    /** One entity as Home Assistant has it now. */
    class Ent(val id: String, val state: String, val attrs: JSONObject, /** When its state last changed (ms), 0 unknown. */ val changed: Long = 0L) {
        val domain get() = id.substringBefore('.')
        val name: String get() = attrs.optString("friendly_name").ifBlank { id.substringAfter('.').replace('_', ' ') }
        val gone get() = state == "unavailable" || state == "unknown" || state.isEmpty()
        /** "On" in the widest sense: lit, open, unlocked, playing, heating. */
        val on: Boolean get() = when (domain) {
            "lock" -> state == "unlocked" || state == "unlocking" || state == "open"
            "cover", "valve" -> state == "open" || state == "opening"
            "climate", "water_heater" -> !gone && state != "off"
            "media_player" -> state == "playing" || state == "on" || state == "paused" || state == "buffering" || state == "idle"
            "vacuum", "lawn_mower" -> state == "cleaning" || state == "mowing" || state == "returning"
            "person", "device_tracker" -> state == "home"
            "alarm_control_panel" -> state.startsWith("armed") || state == "triggered"
            else -> state == "on"
        }
        /** 0-100 where the entity has a level (a light's brightness, a cover's position, a player's volume), else -1. */
        val level: Int get() = when (domain) {
            "light" -> if (state == "on" && attrs.has("brightness") && !attrs.isNull("brightness")) (attrs.optInt("brightness") * 100f / 255).roundToInt().coerceIn(1, 100) else -1
            "cover" -> if (attrs.has("current_position") && !attrs.isNull("current_position")) attrs.optInt("current_position") else -1
            "fan" -> if (state == "on" && attrs.has("percentage") && !attrs.isNull("percentage")) attrs.optInt("percentage") else -1
            "media_player" -> if (attrs.has("volume_level") && !attrs.isNull("volume_level")) (attrs.optDouble("volume_level") * 100).roundToInt() else -1
            else -> -1
        }
        /** A light that can be dimmed (its colour modes say more than on / off). */
        val dims: Boolean get() = domain == "light" && (attrs.optJSONArray("supported_color_modes")?.let { m -> (0 until m.length()).any { m.optString(it) != "onoff" } } ?: attrs.has("brightness"))
    }

    // ---- Which Home Assistant

    fun url(app: GlassApp) = (com.glasslauncher.tv.CamPlayer.haTestUrl ?: app.settings.haUrl).trimEnd('/')
    fun token(app: GlassApp) = com.glasslauncher.tv.CamPlayer.haTestToken ?: app.settings.haToken
    fun ready(app: GlassApp) = url(app).startsWith("http") && token(app).isNotBlank()
    const val NOT_SET = "Link Home Assistant first (Settings → Smart home)"

    /** What each kind of device is called, in the order the lists show them. */
    val DOMAINS = linkedMapOf(
        "light" to "Lights", "switch" to "Switches", "climate" to "Climate", "cover" to "Covers & blinds", "fan" to "Fans",
        "lock" to "Locks", "scene" to "Scenes", "script" to "Scripts", "automation" to "Automations", "media_player" to "Media players",
        "vacuum" to "Vacuums", "input_boolean" to "Toggles", "button" to "Buttons", "input_button" to "Buttons",
        "humidifier" to "Humidifiers", "water_heater" to "Water heaters", "valve" to "Valves", "siren" to "Sirens",
        "input_number" to "Numbers", "number" to "Numbers", "input_select" to "Choices", "select" to "Choices",
        "binary_sensor" to "Sensors (on / off)", "sensor" to "Sensors", "person" to "People", "weather" to "Weather",
        "alarm_control_panel" to "Alarms", "sun" to "Sun", "event" to "Events",
    )
    /** Kinds that only show something: OK on them does nothing. */
    private val READ_ONLY = setOf("sensor", "binary_sensor", "person", "device_tracker", "weather", "sun", "event", "alarm_control_panel", "zone")
    fun acts(id: String) = id.substringBefore('.') !in READ_ONLY

    private val http by lazy { Net.ok.newBuilder().connectTimeout(6, TimeUnit.SECONDS).readTimeout(12, TimeUnit.SECONDS).build() }
    private val socket by lazy {
        Net.ok.newBuilder().connectTimeout(8, TimeUnit.SECONDS).readTimeout(0, TimeUnit.MILLISECONDS).pingInterval(30, TimeUnit.SECONDS).build()
    }
    private val main = android.os.Handler(android.os.Looper.getMainLooper())
    private val JSON = "application/json".toMediaType()

    private fun get(app: GlassApp, path: String): String {
        val req = Request.Builder().url(url(app) + path).header("Authorization", "Bearer ${token(app)}").build()
        return http.newCall(req).execute().use { r ->
            check(r.code != 401) { "Wrong token" }
            check(r.isSuccessful) { "Home Assistant answered HTTP ${r.code}" }
            r.body?.string().orEmpty()
        }
    }
    private fun post(app: GlassApp, path: String, body: JSONObject): String {
        val req = Request.Builder().url(url(app) + path).header("Authorization", "Bearer ${token(app)}").post(body.toString().toRequestBody(JSON)).build()
        return http.newCall(req).execute().use { r ->
            check(r.code != 401) { "Wrong token" }
            check(r.isSuccessful) { "Home Assistant answered HTTP ${r.code}" }
            r.body?.string().orEmpty()
        }
    }

    // ---- The list (asked when a list of devices is shown, kept half a minute)

    @Volatile private var listed: Pair<Long, List<Ent>>? = null
    @Volatile private var areasOf: Map<String, String> = emptyMap()

    /** Blocking. Every entity of the kinds Glassio knows, by name. Throws with words to show when it can't be read. */
    fun all(app: GlassApp, fresh: Boolean = false): List<Ent> {
        check(ready(app)) { NOT_SET }
        listed?.takeIf { !fresh && android.os.SystemClock.uptimeMillis() - it.first < 30_000 }?.let { return it.second }
        val arr = JSONArray(get(app, "/api/states"))
        val l = (0 until arr.length()).mapNotNull { k ->
            val o = arr.optJSONObject(k) ?: return@mapNotNull null
            val id = o.optString("entity_id")
            if (id.substringBefore('.') !in DOMAINS) return@mapNotNull null
            Ent(id, o.optString("state"), o.optJSONObject("attributes") ?: JSONObject(), whenOf(o))
        }.sortedBy { it.name.lowercase() }
        listed = android.os.SystemClock.uptimeMillis() to l
        // (Their rooms, for the lists' second line: one template, asked with the list. A Home Assistant that refuses
        // it only leaves the rooms out.)
        if (areasOf.isEmpty() || fresh) rooms(app)
        main.post { l.forEach { e -> states[e.id]?.let { if (it.value == null || e.id !in live) it.value = e } } }
        return l
    }
    fun area(id: String) = areasOf[id].orEmpty()
    /** Blocking. Every entity's room, by one template; Home Assistant gives templates to admins only, so a token of
     *  another user reads the area, device and entity lists over the socket instead (an entity's own area, else its
     *  device's, as Home Assistant's own `area_name` does). */
    private fun rooms(app: GlassApp) {
        val byTemplate = runCatching {
            val t = "{% for s in states %}{% set a = area_name(s.entity_id) %}{% if a %}{{ s.entity_id }}|{{ a }}\n{% endif %}{% endfor %}"
            post(app, "/api/template", JSONObject().put("template", t)).lineSequence()
                .mapNotNull { ln -> ln.trim().takeIf { '|' in it }?.let { it.substringBefore('|') to it.substringAfter('|') } }.toMap()
        }
        byTemplate.getOrNull()?.let { areasOf = it; return }
        runCatching {
            val r = HaDash.calls(url(app), token(app), listOf("config/area_registry/list", "config/device_registry/list", "config/entity_registry/list")
                .map { JSONObject().put("type", it) })
            if (r.size < 3 || r.any { !it.optBoolean("success") }) error("the area lists were refused")
            fun list(k: Int) = r[k].optJSONArray("result") ?: JSONArray()
            val names = HashMap<String, String>(); list(0).let { a -> for (k in 0 until a.length()) a.optJSONObject(k)?.let { names[it.optString("area_id")] = it.optString("name") } }
            val devArea = HashMap<String, String>(); list(1).let { a -> for (k in 0 until a.length()) a.optJSONObject(k)?.let { d -> d.optString("area_id").takeIf { it.isNotBlank() && it != "null" }?.let { devArea[d.optString("id")] = it } } }
            val out = HashMap<String, String>()
            list(2).let { a -> for (k in 0 until a.length()) a.optJSONObject(k)?.let { e ->
                val area = e.optString("area_id").takeIf { it.isNotBlank() && it != "null" } ?: devArea[e.optString("device_id")]
                names[area ?: return@let]?.let { out[e.optString("entity_id")] = it }
            } }
            areasOf = out
        }.onFailure { Glog.w("Home Assistant: the rooms (template: ${byTemplate.exceptionOrNull()?.javaClass?.simpleName})", it) }
    }
    @Volatile private var roomsAsked = 0L
    /** The rooms for the cards, read once a while when no list was opened yet. */
    fun roomsSoon(app: GlassApp) {
        val t = android.os.SystemClock.uptimeMillis()
        if (areasOf.isNotEmpty() || !ready(app) || (roomsAsked != 0L && t - roomsAsked < 600_000)) return
        roomsAsked = t; Bg.io("glass-ha-rooms") { rooms(app) }
    }
    private fun whenOf(o: JSONObject): Long = runCatching { java.time.OffsetDateTime.parse(o.optString("last_changed")).toInstant().toEpochMilli() }.getOrDefault(0L)

    /** A room's parts for its card: the lights, a thermometer, a humidity sensor, the doors and windows. */
    class Room(val name: String, val lights: List<String>, val temp: String?, val humid: String?, val openings: List<String>) {
        val all get() = lights + listOfNotNull(temp, humid) + openings
    }
    private val roomsKept = ConcurrentHashMap<String, Room>()
    fun roomKept(name: String) = roomsKept[name]
    /** Blocking. The rooms Home Assistant has (its areas, as the entities have them), by name. */
    fun roomNames(app: GlassApp): List<String> { all(app); if (areasOf.isEmpty()) rooms(app); return areasOf.values.distinct().sortedBy { it.lowercase() } }
    /** Blocking. [name]'s parts, from the list and the rooms. */
    fun room(app: GlassApp, name: String): Room {
        val l = all(app)
        if (areasOf.isEmpty()) rooms(app)
        val es = l.filter { areasOf[it.id] == name }
        fun cls(e: Ent) = e.attrs.optString("device_class")
        return Room(name, es.filter { it.domain == "light" }.map { it.id },
            es.firstOrNull { it.domain == "sensor" && cls(it) == "temperature" }?.id,
            es.firstOrNull { it.domain == "sensor" && cls(it) == "humidity" }?.id,
            es.filter { it.domain == "binary_sensor" && cls(it) in OPENING_CLASSES }.map { it.id }).also { roomsKept[name] = it }
    }
    /** OK on a room's card, from the main thread: its lights off when any is on, else all on. */
    fun roomToggle(app: GlassApp, name: String) {
        val r = roomsKept[name] ?: run { say(app, "Still reading the room"); return }
        if (r.lights.isEmpty()) { say(app, "No lights in this room"); return }
        val anyOn = r.lights.any { state(it).value?.on == true }
        r.lights.forEach { id -> send(app, id, if (anyOn) "turn_off" else "turn_on", shown = with(state(id).value, id, if (anyOn) "off" else "on"), domain = "light") }
    }
    val OPENING_CLASSES = setOf("door", "garage_door", "window", "opening")

    /** A battery's level (0-100), or -1 for one that only says it is low. */
    class Batt(val id: String, val name: String, val level: Int)
    @Volatile var battKept: List<Batt>? = null; private set
    /** Blocking. Every battery Home Assistant knows, the lowest first. */
    fun batteries(app: GlassApp): List<Batt> = all(app).mapNotNull { e ->
        val c = e.attrs.optString("device_class")
        when {
            e.gone || c != "battery" -> null
            e.domain == "sensor" -> e.state.toDoubleOrNull()?.let { Batt(e.id, e.name, it.roundToInt()) }
            e.domain == "binary_sensor" -> Batt(e.id, e.name, if (e.state == "on") -1 else 100)
            else -> null
        }
    }.sortedBy { it.level }.also { battKept = it }

    /** A number's last day, oldest first (Home Assistant's own history): when it was read, its times (ms) and values. */
    class Hist(val at: Long, val times: LongArray, val values: FloatArray)
    val history = ConcurrentHashMap<String, Hist>()
    fun historySoon(app: GlassApp, id: String, done: () -> Unit) {
        val t = android.os.SystemClock.uptimeMillis()
        if (!ready(app) || history[id]?.let { t - it.at < 600_000 } == true) return
        history[id] = Hist(t, history[id]?.times ?: LongArray(0), history[id]?.values ?: FloatArray(0))
        Bg.io("glass-ha-history") {
            runCatching {
                val from = java.time.Instant.ofEpochMilli(System.currentTimeMillis() - 86_400_000L).toString()
                val arr = JSONArray(get(app, "/api/history/period/$from?filter_entity_id=$id&minimal_response&no_attributes")).optJSONArray(0) ?: JSONArray()
                val all = (0 until arr.length()).mapNotNull { k -> arr.optJSONObject(k)?.let { o -> o.optString("state").toFloatOrNull()?.let { whenOf(o) to it } } }
                // (A sensor reporting every few seconds has tens of thousands a day: the last of each ~10 minutes is kept.)
                val span = 86_400_000L / 150
                val pts = all.groupBy { it.first / span }.values.map { it.last() }.sortedBy { it.first }
                history[id] = Hist(t, LongArray(pts.size) { pts[it].first }, FloatArray(pts.size) { pts[it].second })
                main.post(done)
            }.onFailure { Glog.w("Home Assistant: a sensor's history", it) }
        }
    }
    /** The name to show for [id] before anything was read: the one kept with it, else its id's words. */
    fun nameOf(id: String) = states[id]?.value?.name ?: id.substringAfter('.').replace('_', ' ')
    /** A device's name as it is, for a text that would otherwise be translated (a lamp called "Home" stays "Home"): an unseen mark keeps it out of the words' table. */
    fun raw(name: String) = "\u2060" + name

    // ---- Live states

    private val states = ConcurrentHashMap<String, MutableState<Ent?>>()
    fun state(id: String): MutableState<Ent?> = states.getOrPut(id) { mutableStateOf(null) }
    /** Entities on screen now (how many cards show each). */
    private val shown = ConcurrentHashMap<String, Int>()
    /** Entities the socket is following and has answered for. */
    private val live: MutableSet<String> = ConcurrentHashMap.newKeySet()
    @Volatile var status = "Not connected"; private set
    @Volatile private var started = false
    @Volatile private var ws: WebSocket? = null
    @Volatile private var wantRev = 0

    /** A card of [id] came on screen ([on]) or went. */
    fun watch(app: GlassApp, id: String, on: Boolean) {
        if (id.isBlank()) return
        if (on) { if (shown.merge(id, 1, Int::plus) == 1) wantRev++ } else if (shown.computeIfPresent(id) { _, n -> (n - 1).takeIf { it > 0 } } == null) wantRev++
        if (on) start(app)
    }

    /** What the socket follows: the cards on screen and the alerts' entities. */
    private fun wanted(app: GlassApp): Set<String> = shown.keys.toSet() + alerts(app).map { it.id }
    /** Whether the socket has anything to do. */
    private fun needed(app: GlassApp) = ready(app) && (shown.isNotEmpty() || alerts(app).isNotEmpty() || app.settings.haCommands || app.settings.haDevice || app.settings.haLive)
    // (*Cards from Home Assistant* is on from the start, but alone it doesn't hold a connection open: someone who only has
    // the doorbell or cameras set up gets no second standing connection by an update. The cards come once anything above is in use.)

    /** Started with Glassio and whenever a card shows; the loop itself waits while nothing needs it. */
    fun start(app: GlassApp) {
        if (started) return
        started = true
        Bg.io("glass-ha-home") { loop(app) }
        // (Open for too long: nothing changes at that moment, so it is looked for twice a minute.)
        Bg.io("glass-ha-open") { while (true) { kotlinx.coroutines.delay(30_000); runCatching { openCheck(app) }.onFailure { Glog.w("Home Assistant: open for long", it) } } }
    }
    /** Settings changed (link, token, alerts): connect again with them. */
    fun restart() { wantRev++; ws?.cancel() }

    private fun loop(app: GlassApp) {
        var wait = 4_000L
        while (true) {
            if (!needed(app)) { status = if (ready(app)) "Idle" else "Not set up"; Thread.sleep(3_000); continue }
            val res = runCatching { connectOnce(app) }.getOrElse { Glog.w("Home Assistant (devices)", it); "Can't reach Home Assistant" }
            live.clear()
            if (res == "ok") { wait = 4_000L; status = "Connecting again…" } else status = res
            // (A wrong token isn't knocked with every few seconds, but a new one is tried at once.)
            if (res == "Wrong token") { val was = token(app); var n = 0; while (n++ < 60 && token(app) == was) Thread.sleep(1_000) } else Thread.sleep(wait)
            wait = (wait * 2).coerceAtMost(60_000L)
        }
    }

    private fun connectOnce(app: GlassApp): String {
        val st = app.settings
        val done = CountDownLatch(1)
        var result = "Can't reach Home Assistant"
        var authed = false
        val nextId = java.util.concurrent.atomic.AtomicInteger(10)
        var subId = 0
        // (This TV's notifications from Home Assistant, and the phones' buttons: asked for once the registration is there.)
        // (Home Assistant refuses a message whose id isn't higher than the one before: these two are asked later than the
        // entities, so they take the next id each, never a fixed one. Fixed ids 4 and 5 were refused on a real Home
        // Assistant as soon as a device was followed: no notification or command reached the TV, no phone button either.)
        var pushFor: String? = null
        var pushId = 0
        var actions = false
        var actionsId = 0
        var following: Set<String> = emptySet()
        val key = listOf(url(app), token(app))
        val wsUrl = url(app).replaceFirst(Regex("^http"), "ws") + "/api/websocket"
        // (An id is taken and its message sent in one step: two threads send here, and Home Assistant refuses an id lower
        // than the one before.)
        val idLock = Any()
        fun sendNew(s: WebSocket, o: JSONObject): Int = synchronized(idLock) { val id = nextId.getAndIncrement(); s.send(o.put("id", id).toString()); id }
        fun follow(s: WebSocket) {
            val want = wanted(app)
            if (want == following) return
            if (subId != 0) sendNew(s, JSONObject().put("type", "unsubscribe_events").put("subscription", subId))
            following = want; subId = 0
            live.retainAll(want)
            if (want.isEmpty()) return
            synchronized(idLock) { subId = nextId.getAndIncrement(); s.send(JSONObject().put("id", subId).put("type", "subscribe_entities").put("entity_ids", JSONArray(want.toList())).toString()) }
        }
        val sock = socket.newWebSocket(Request.Builder().url(wsUrl).build(), object : WebSocketListener() {
            override fun onMessage(webSocket: WebSocket, text: String) {
                val j = runCatching { JSONObject(text) }.getOrNull() ?: return
                when (j.optString("type")) {
                    "auth_required" -> webSocket.send(JSONObject().put("type", "auth").put("access_token", token(app)).toString())
                    "auth_invalid" -> { result = "Wrong token"; webSocket.close(1000, null) }
                    "auth_ok" -> {
                        result = "ok"; status = "Connected"; authed = true
                        Glog.i("Home Assistant: connected for the devices")
                        webSocket.send(JSONObject().put("id", 2).put("type", "subscribe_events").put("event_type", "glassio_notify").toString())
                        webSocket.send(JSONObject().put("id", 3).put("type", "subscribe_events").put("event_type", "glassio_command").toString())
                        // (What to follow is asked from the loop below, one thread only: asked from here too, both
                        // could take the same message id.)
                    }
                    // (A refused request is said once in the log, by its kind: a report then shows why nothing came.)
                    "result" -> if (!j.optBoolean("success", true)) Glog.w("Home Assistant: request ${j.optInt("id")}${if (j.optInt("id") == pushId) " (this TV's notifications)" else if (j.optInt("id") == actionsId) " (the phones' buttons)" else ""} was refused: ${j.optJSONObject("error")?.optString("code")}")
                    "event" -> {
                        val ev = j.optJSONObject("event") ?: return
                        when (val id = j.optInt("id")) {
                            2 -> if (st.haNotify) ev.optJSONObject("data")?.let { runCatching { notify(app, it) }.onFailure { e -> Glog.w("Home Assistant: a card", e) } }
                            3 -> ev.optJSONObject("data")?.let { runCatching { command(app, it) }.onFailure { e -> Glog.w("Home Assistant: a command", e) } }
                            pushId -> {
                                // (Confirmed first: unconfirmed for ten seconds, Home Assistant closes the channel.)
                                ev.optString("hass_confirm_id").takeIf { it.isNotBlank() }?.let { c -> pushFor?.let { hook ->
                                    sendNew(webSocket, JSONObject().put("type", "mobile_app/push_notification_confirm").put("webhook_id", hook).put("confirm_id", c)) } }
                                runCatching { HaDevice.pushed(app, ev) }.onFailure { e -> Glog.w("Home Assistant: a notification", e) }
                            }
                            actionsId -> ev.optJSONObject("data")?.optString("action")?.takeIf { it.isNotBlank() }?.let { a -> runCatching { HaDevice.phoneAction(app, a) } }
                            else -> if (id == subId) entities(app, ev)
                        }
                    }
                }
            }
            // (Home Assistant closing its side, as at its restart: answered, so the loop connects again at once.)
            override fun onClosing(webSocket: WebSocket, code: Int, reason: String) { webSocket.close(1000, null); done.countDown() }
            override fun onClosed(webSocket: WebSocket, code: Int, reason: String) { done.countDown() }
            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                if (result == "ok") Glog.w("Home Assistant: the devices' connection dropped (${t.javaClass.simpleName})")
                else if (response?.code == 404) result = "That isn't a Home Assistant link"
                done.countDown()
            }
        })
        ws = sock
        var rev = wantRev
        while (!done.await(1, TimeUnit.SECONDS)) {
            if (listOf(url(app), token(app)) != key || !needed(app)) { sock.cancel(); continue }
            if (!authed) continue
            // (Asked every second, not only when told: alerts that came by a sync or a restore are followed too.)
            rev = wantRev; follow(sock)
            // This TV as a device there, and the phones' live notification.
            HaDevice.tick(app)
            val hook = if (st.haDevice) HaDevice.webhook(app) else null
            if (hook != null && hook != pushFor) { pushFor = hook
                synchronized(idLock) { pushId = nextId.getAndIncrement(); sock.send(JSONObject().put("id", pushId).put("type", "mobile_app/push_notification_channel").put("webhook_id", hook).put("support_confirm", true).toString()) } }
            if ((st.haLive || st.haDash) && !actions) { actions = true; synchronized(idLock) { actionsId = nextId.getAndIncrement(); sock.send(JSONObject().put("id", actionsId).put("type", "subscribe_events").put("event_type", "mobile_app_notification_action").toString()) } }
        }
        ws = null
        return result
    }

    /** `subscribe_entities`: "a" = entities as they are, "c" = what changed ("+" new values, "-" attributes gone), "r" = removed. */
    private fun entities(app: GlassApp, ev: JSONObject) {
        val changed = ArrayList<Pair<Ent?, Ent>>()
        ev.optJSONObject("a")?.let { a ->
            a.keys().forEach { id ->
                val o = a.optJSONObject(id) ?: return@forEach
                val e = Ent(id, o.optString("s"), o.optJSONObject("a") ?: JSONObject(), (o.optDouble("lc", 0.0) * 1000).toLong())
                // (The first answer is how things are, never a change to tell of.)
                last[id] = e; live += id
                main.post { state(id).value = e }
            }
        }
        ev.optJSONObject("c")?.let { c ->
            c.keys().forEach { id ->
                val o = c.optJSONObject(id) ?: return@forEach
                val before = last[id]
                val attrs = JSONObject((before?.attrs ?: JSONObject()).toString())
                o.optJSONObject("-")?.optJSONArray("a")?.let { gone -> for (k in 0 until gone.length()) attrs.remove(gone.optString(k)) }
                val plus = o.optJSONObject("+")
                plus?.optJSONObject("a")?.let { add -> add.keys().forEach { k -> attrs.put(k, add.opt(k)) } }
                val e = Ent(id, plus?.optString("s")?.takeIf { plus.has("s") } ?: before?.state.orEmpty(), attrs,
                    plus?.takeIf { it.has("lc") }?.let { (it.optDouble("lc") * 1000).toLong() } ?: before?.changed ?: 0L)
                last[id] = e; live += id
                changed += before to e
                // (A newer state shown at once also drops an older one still parked: it was painted over the newer.)
                main.post { if (id !in sentAt || android.os.SystemClock.uptimeMillis() - (sentAt[id] ?: 0L) > 1_500) { pendingEcho.remove(id); state(id).value = e } else pendingEcho[id] = e }
            }
        }
        ev.optJSONArray("r")?.let { r -> for (k in 0 until r.length()) { val id = r.optString(k); last.remove(id); live -= id } }
        changed.forEach { (before, now) -> runCatching { alertFor(app, before, now) }.onFailure { Glog.w("Home Assistant: an alert", it) } }
    }
    private val last = ConcurrentHashMap<String, Ent>()

    // ---- Doing things

    /** Main thread only: when a command for an entity last went, and a state that arrived while it was on its way. */
    private val sentAt = HashMap<String, Long>()
    private val pendingEcho = HashMap<String, Ent>()
    private val queued = HashMap<String, Pair<String, Runnable>>()
    /** What a card showed before the first of a run of commands (a held ▲): what a failure goes back to. */
    private val firstBefore = HashMap<String, Ent?>()

    /** Blocking. One service call; false when Home Assistant refused or didn't answer. */
    fun service(app: GlassApp, domain: String, service: String, entity: String, data: JSONObject? = null): Boolean = runCatching {
        post(app, "/api/services/$domain/$service", (data ?: JSONObject()).put("entity_id", entity)); true
    }.onFailure { Glog.w("Home Assistant: $domain.$service", it) }.getOrDefault(false)

    /**
     * [service] for [id] from the main thread: the card shows [shown] at once, Home Assistant gets the call off the
     * main thread, and a call for the same entity that comes within 300 ms takes the earlier one's place (a held ▲:
     * only the last level goes).
     */
    fun send(app: GlassApp, id: String, service: String, data: JSONObject? = null, shown: Ent? = null, domain: String = id.substringBefore('.')) {
        if (!ready(app)) { say(app, NOT_SET); return }
        // (A waiting command of another kind goes now: only the same kind is replaced by its newer self. "On" then
        // "22 degrees" for one thermostat lost the "on".)
        queued.remove(id)?.let { (svc, run) -> main.removeCallbacks(run); if (svc != "$domain.$service") run.run() }
        if (id !in firstBefore) firstBefore[id] = state(id).value
        if (shown != null) state(id).value = shown
        sentAt[id] = android.os.SystemClock.uptimeMillis()
        val r = Runnable {
            queued.remove(id)
            val before = firstBefore.remove(id)
            Bg.io("glass-ha-do") {
                val ok = service(app, domain, service, id, data)
                main.post {
                    if (!ok) { if (id !in queued) state(id).value = before; say(app, "Home Assistant didn't answer") }
                    // (What Home Assistant said meanwhile: shown once the change has had time to arrive.)
                    main.postDelayed({ if (android.os.SystemClock.uptimeMillis() - (sentAt[id] ?: 0L) >= 1_400) pendingEcho.remove(id)?.let { state(id).value = it } }, 1_500)
                }
                if (ok && id !in live) { Thread.sleep(900); refresh(app, id) }
            }
        }
        queued[id] = "$domain.$service" to r; main.postDelayed(r, 300)
    }

    /** Blocking. [id] as Home Assistant has it now (a remote button's toggle needs to know), also given to its cards. */
    fun readNow(app: GlassApp, id: String): Ent? = runCatching {
        val o = JSONObject(get(app, "/api/states/$id"))
        Ent(id, o.optString("state"), o.optJSONObject("attributes") ?: JSONObject(), whenOf(o)).also { e -> val done = CountDownLatch(1); main.post { state(id).value = e; done.countDown() }; done.await(2, TimeUnit.SECONDS) }
    }.onFailure { Glog.w("Home Assistant: reading ${id.substringBefore('.')}", it) }.getOrNull()

    /** Blocking-free: reads [id] once (a card with no socket yet, or after a command). */
    fun refresh(app: GlassApp, id: String) {
        if (!ready(app) || id.isBlank()) return
        Bg.io("glass-ha-read") {
            runCatching {
                val o = JSONObject(get(app, "/api/states/$id"))
                val e = Ent(id, o.optString("state"), o.optJSONObject("attributes") ?: JSONObject(), whenOf(o))
                main.post { if (android.os.SystemClock.uptimeMillis() - (sentAt[id] ?: 0L) > 1_200) state(id).value = e }
            }.onFailure { Glog.w("Home Assistant: reading ${id.substringBefore('.')}", it) }
        }
    }

    private fun with(e: Ent?, id: String, state: String, vararg attrs: Pair<String, Any?>): Ent {
        val a = JSONObject((e?.attrs ?: JSONObject()).toString())
        attrs.forEach { (k, v) -> if (v == null) a.remove(k) else a.put(k, v) }
        // (A change sent from here: changed now, as Home Assistant will say a moment later.)
        return Ent(id, state, a, if (state != e?.state) System.currentTimeMillis() else e?.changed ?: 0L)
    }

    /**
     * OK on an entity: its own main thing. A light, switch or fan turns on or off; a scene, script or button runs;
     * a cover opens or closes; a player plays or pauses; a lock locks (unlocking only with [unlock]: a door isn't
     * opened by one press by mistake). Returns what was done in a few words, or null when OK does nothing for it.
     */
    fun primary(app: GlassApp, id: String, unlock: Boolean = false): String? {
        if (!ready(app)) { say(app, NOT_SET); return null }
        val e = state(id).value
        val name = e?.name ?: nameOf(id)
        fun onOff(dom: String = "homeassistant"): String {
            val to = !(e?.on ?: false)
            send(app, id, if (to) "turn_on" else "turn_off", shown = with(e, id, if (to) "on" else "off"), domain = dom)
            return name + " · " + I18n.tr(if (to) "On" else "Off")
        }
        return when (id.substringBefore('.')) {
            "light", "switch", "fan", "input_boolean", "humidifier", "siren", "automation" -> onOff()
            "climate", "water_heater" -> {
                val to = !(e?.on ?: false)
                // (On again in the mode it had: Home Assistant's own turn_on.)
                send(app, id, if (to) "turn_on" else "turn_off", shown = with(e, id, if (to) (e?.attrs?.optString("glassio_was")?.takeIf { it.isNotBlank() } ?: "auto") else "off", "glassio_was" to e?.state?.takeIf { it != "off" }))
                name + " · " + I18n.tr(if (to) "On" else "Off")
            }
            "scene" -> { send(app, id, "turn_on"); name }
            "script" -> { send(app, id, "turn_on"); name }
            "button", "input_button" -> { send(app, id, "press"); name }
            "cover", "valve" -> {
                val to = !(e?.on ?: false)
                send(app, id, if (id.startsWith("valve.")) (if (to) "open_valve" else "close_valve") else (if (to) "open_cover" else "close_cover"), shown = with(e, id, if (to) "opening" else "closing"))
                name + " · " + I18n.tr(if (to) "Opening" else "Closing")
            }
            "lock" -> if (e?.on == true) { send(app, id, "lock", shown = with(e, id, "locking")); name + " · " + I18n.tr("Locking") }
                else if (unlock) { send(app, id, "unlock", shown = with(e, id, "unlocking")); name + " · " + I18n.tr("Unlocking") }
                else { say(app, "Unlocking asks first: hold OK on its widget, or use its options"); null }
            "media_player" -> { send(app, id, "media_play_pause", shown = with(e, id, if (e?.state == "playing") "paused" else "playing")); name }
            "vacuum" -> { val to = !(e?.on ?: false); send(app, id, if (to) "start" else "return_to_base", shown = with(e, id, if (to) "cleaning" else "returning")); name + " · " + I18n.tr(if (to) "Started" else "Going back") }
            "lawn_mower" -> { val to = !(e?.on ?: false); send(app, id, if (to) "start_mowing" else "dock", shown = with(e, id, if (to) "mowing" else "returning")); name }
            "input_select", "select" -> {
                val opts = e?.attrs?.optJSONArray("options") ?: return null
                if (opts.length() == 0) return null
                val i = (0 until opts.length()).indexOfFirst { opts.optString(it) == e.state }
                val next = opts.optString((i + 1).mod(opts.length()))
                send(app, id, "select_option", JSONObject().put("option", next), with(e, id, next)); name + " · " + next
            }
            else -> null
        }
    }

    /** Whether ▲ ▼ change something on [e] (then OK on its card starts adjusting it). */
    fun adjusts(e: Ent?): Boolean = when (e?.domain) {
        "light" -> e.dims
        "climate", "water_heater" -> e.attrs.has("temperature") || e.attrs.has("min_temp")
        "cover" -> true
        "fan" -> e.attrs.has("percentage")
        "media_player" -> e.attrs.has("volume_level")
        "input_number", "number" -> true
        else -> false
    }

    /** ▲ ([up]) or ▼ on an entity being adjusted: brighter, warmer, further open, louder, a step more. */
    fun step(app: GlassApp, id: String, up: Boolean) {
        val e = state(id).value ?: return
        val a = e.attrs
        when (e.domain) {
            "light" -> {
                val now = e.level.takeIf { it >= 0 } ?: 0
                val pct = (now + if (up) 10 else -10).coerceIn(0, 100)
                if (pct == 0) send(app, id, "turn_off", shown = with(e, id, "off"))
                else send(app, id, "turn_on", JSONObject().put("brightness_pct", pct), with(e, id, "on", "brightness" to (pct * 255f / 100).roundToInt()))
            }
            "climate", "water_heater" -> {
                val stepBy = a.optDouble("target_temp_step", 0.5).takeIf { it > 0 } ?: 0.5
                val now = a.optDouble("temperature", Double.NaN).takeIf { !it.isNaN() } ?: a.optDouble("current_temperature", 21.0)
                val t = (now + if (up) stepBy else -stepBy).coerceIn(a.optDouble("min_temp", 7.0), a.optDouble("max_temp", 35.0))
                val r = (t * 10).roundToInt() / 10.0
                send(app, id, "set_temperature", JSONObject().put("temperature", r), with(e, id, e.state, "temperature" to r))
            }
            "cover" -> if (a.has("current_position") && !a.isNull("current_position")) {
                val p = (a.optInt("current_position") + if (up) 10 else -10).coerceIn(0, 100)
                send(app, id, "set_cover_position", JSONObject().put("position", p), with(e, id, if (p > 0) "open" else "closed", "current_position" to p))
            } else send(app, id, if (up) "open_cover" else "close_cover", shown = with(e, id, if (up) "opening" else "closing"))
            "fan" -> {
                val p = ((a.optInt("percentage", 0)) + if (up) 10 else -10).coerceIn(0, 100)
                send(app, id, "set_percentage", JSONObject().put("percentage", p), with(e, id, if (p > 0) "on" else "off", "percentage" to p))
            }
            "media_player" -> {
                val v = ((a.optDouble("volume_level", 0.3) * 100).roundToInt() + if (up) 5 else -5).coerceIn(0, 100)
                send(app, id, "volume_set", JSONObject().put("volume_level", v / 100.0), with(e, id, e.state, "volume_level" to v / 100.0))
            }
            "input_number", "number" -> {
                val by = a.optDouble("step", 1.0).takeIf { it > 0 } ?: 1.0
                val now = e.state.toDoubleOrNull() ?: a.optDouble("min", 0.0)
                val v = (now + if (up) by else -by).coerceIn(a.optDouble("min", 0.0), a.optDouble("max", 100.0))
                val r = (v * 1000).roundToInt() / 1000.0
                send(app, id, "set_value", JSONObject().put("value", r), with(e, id, if (r == r.toLong().toDouble()) r.toLong().toString() else r.toString()))
            }
        }
    }

    /** What [e] is doing now, in a few words (the card's second line, a list's value). */
    fun words(e: Ent?): String {
        if (e == null) return "…"
        if (e.gone) return I18n.tr("Not available")
        val a = e.attrs
        fun deg(v: Double) = (if (v == v.toLong().toDouble()) v.toLong().toString() else ((v * 10).roundToInt() / 10.0).toString()) + "°"
        return when (e.domain) {
            "light", "fan" -> if (e.state != "on") I18n.tr("Off") else e.level.takeIf { it >= 0 }?.let { I18n.tr("On") + " · $it%" } ?: I18n.tr("On")
            "climate", "water_heater" -> {
                val cur = a.optDouble("current_temperature", Double.NaN); val set = a.optDouble("temperature", Double.NaN)
                listOfNotNull(deviceWord(e.state),
                    set.takeIf { !it.isNaN() && e.state != "off" }?.let { "→ " + deg(it) }, cur.takeIf { !it.isNaN() }?.let { deg(it) }).joinToString(" · ")
            }
            "cover", "valve" -> e.level.takeIf { it in 1..99 }?.let { deviceWord("open") + " · $it%" } ?: deviceWord(e.state)
            "media_player" -> a.optString("media_title").takeIf { it.isNotBlank() && e.state == "playing" } ?: deviceWord(e.state)
            "scene", "script", "button", "input_button" -> I18n.tr("OK runs it")
            "binary_sensor" -> deviceWord(binaryState(a.optString("device_class"), e.state == "on"))
            "sensor", "input_number", "number" -> e.state + a.optString("unit_of_measurement").let { u -> if (u.isBlank()) "" else " $u" }
            "weather" -> deviceWord(e.state) + (a.optDouble("temperature", Double.NaN).takeIf { !it.isNaN() }?.let { " · " + deg(it) } ?: "")
            "person", "device_tracker" -> if (e.state == "home") I18n.tr("At home") else if (e.state == "not_home") I18n.tr("Away") else e.state
            "input_select", "select" -> e.state
            "sun" -> I18n.tr(if (e.state == "above_horizon") "Above the horizon" else "Below the horizon")
            "event" -> a.optString("event_type").ifBlank { "—" }
            else -> deviceWord(e.state)
        }
    }
    /** A yes / no sensor's two states, by what it senses, as [deviceWord] knows them. */
    fun binaryState(cls: String, on: Boolean): String = when (cls) {
        "door", "garage_door", "window", "opening" -> if (on) "open" else "closed"
        "motion", "occupancy", "presence" -> if (on) "motion" else "no_motion"
        "moisture" -> if (on) "is_wet" else "is_dry"
        "smoke", "gas", "carbon_monoxide", "problem", "safety", "tamper" -> if (on) "detected" else "all_clear"
        "lock" -> if (on) "unlocked" else "locked"
        "battery" -> if (on) "low" else "normal"
        "connectivity" -> if (on) "connected" else "disconnected"
        else -> if (on) "on" else "off"
    }

    /** The devices in use here (the Home page's, the widgets', the alerts'): id and the name shown. For Ask Glassio. */
    fun known(app: GlassApp): List<Pair<String, String>> {
        val st = app.settings
        val widgets = runCatching { com.glasslauncher.tv.ui.Widgets.list(st).filter { it.kind == "shortcut" && it.o("act", "").startsWith("ha:") }.map { it.o("act", "").removePrefix("ha:") to it.o("label", "") } }.getOrDefault(emptyList())
        val ids = (st.haFavs + widgets.map { it.first } + alerts(app).map { it.id }).distinct()
        val listedNow = listed?.second.orEmpty().associate { it.id to it.name }
        return ids.map { id -> id to (states[id]?.value?.name ?: listedNow[id] ?: widgets.firstOrNull { it.first == id }?.second?.takeIf { it.isNotBlank() } ?: alerts(app).firstOrNull { it.id == id }?.name?.takeIf { it.isNotBlank() } ?: nameOf(id)) }
    }

    /**
     * Words for a device, from Ask Glassio (main thread): "on", "off", "toggle", "run", "open", "close", "lock", a
     * level ("40%") or degrees ("22"). Returns what was done, or null when the words don't fit the device. Never unlocks.
     */
    fun tell(app: GlassApp, id: String, what: String): String? {
        val e = state(id).value
        val name = e?.name ?: known(app).firstOrNull { it.first == id }?.second ?: nameOf(id)
        val w = what.trim().lowercase()
        val dom = id.substringBefore('.')
        val num = Regex("-?\\d+(\\.\\d+)?").find(w)?.value?.toDoubleOrNull()
        fun done(t: String) = "$name: $t"
        return when {
            !acts(id) -> null
            dom == "lock" -> if (w == "lock" || w == "on") { send(app, id, "lock", shown = with(e, id, "locking")); done("locking") } else null
            num != null && (dom == "climate" || dom == "water_heater") -> { send(app, id, "set_temperature", JSONObject().put("temperature", num), with(e, id, e?.state ?: "auto", "temperature" to num)); done((if (num == num.toLong().toDouble()) num.toLong().toString() else num.toString()) + "°") }
            num != null && dom == "light" -> { val p = num.roundToInt().coerceIn(0, 100)
                if (p == 0) send(app, id, "turn_off", shown = with(e, id, "off")) else send(app, id, "turn_on", JSONObject().put("brightness_pct", p), with(e, id, "on", "brightness" to (p * 255f / 100).roundToInt())); done("$p%") }
            num != null && dom == "cover" -> { val p = num.roundToInt().coerceIn(0, 100); send(app, id, "set_cover_position", JSONObject().put("position", p), with(e, id, if (p > 0) "open" else "closed", "current_position" to p)); done("$p%") }
            num != null && dom == "fan" -> { val p = num.roundToInt().coerceIn(0, 100); send(app, id, "set_percentage", JSONObject().put("percentage", p), with(e, id, if (p > 0) "on" else "off", "percentage" to p)); done("$p%") }
            num != null && dom == "media_player" -> { val p = num.roundToInt().coerceIn(0, 100); send(app, id, "volume_set", JSONObject().put("volume_level", p / 100.0), with(e, id, e?.state ?: "on", "volume_level" to p / 100.0)); done("$p%") }
            dom == "cover" || dom == "valve" -> when (w) {
                "open", "on", "up" -> { send(app, id, if (dom == "valve") "open_valve" else "open_cover", shown = with(e, id, "opening")); done("opening") }
                "close", "off", "down" -> { send(app, id, if (dom == "valve") "close_valve" else "close_cover", shown = with(e, id, "closing")); done("closing") }
                "stop" -> { send(app, id, if (dom == "valve") "stop_valve" else "stop_cover"); done("stopped") }
                else -> primary(app, id)
            }
            dom == "vacuum" && (w == "on" || w == "off") -> { send(app, id, if (w == "on") "start" else "return_to_base", shown = with(e, id, if (w == "on") "cleaning" else "returning")); done(w) }
            dom == "lawn_mower" && (w == "on" || w == "off") -> { send(app, id, if (w == "on") "start_mowing" else "dock", shown = with(e, id, if (w == "on") "mowing" else "returning")); done(w) }
            (w == "on" || w == "off") && (dom == "select" || dom == "input_select" || dom == "number" || dom == "input_number") -> null
            w == "on" || w == "off" -> if (dom == "scene" || dom == "script" || dom.endsWith("button")) primary(app, id) else {
                send(app, id, if (w == "on") "turn_on" else "turn_off", shown = with(e, id, if (dom == "climate") (if (w == "on") "auto" else "off") else w), domain = if (dom == "climate" || dom == "media_player") dom else "homeassistant"); done(w) }
            // (A toggle of a device not followed now: its state here may be old, so Home Assistant toggles it itself.)
            id !in live && dom in setOf("light", "switch", "fan", "input_boolean", "siren", "humidifier", "automation") -> { send(app, id, "toggle", domain = "homeassistant"); refresh(app, id); done("toggled") }
            else -> primary(app, id)
        }
    }

    private fun say(app: GlassApp, text: String) = main.post { com.glasslauncher.tv.Notice.toast(app, I18n.tr(text), long = false) }

    // ---- Alerts: a card when an entity changes

    /** [rule]: "" (when it changes), ">30" / "<20" (crossing a number), "open:10" (open for so many minutes). */
    class Alert(val id: String, val name: String, val rule: String = "")
    @Volatile private var alertsParsed: Pair<List<String>, List<Alert>>? = null
    fun alerts(app: GlassApp): List<Alert> {
        val raw = app.settings.haAlerts
        alertsParsed?.takeIf { it.first == raw }?.let { return it.second }
        return raw.mapNotNull { l -> val p = l.split('\t'); p[0].takeIf { '.' in it }?.let { Alert(it, p.getOrNull(1).orEmpty(), p.getOrNull(2).orEmpty()) } }.also { alertsParsed = raw to it }
    }
    /** The rule in use: a battery's level alerts below 20 % unless told otherwise (each 1 % was an alert). */
    fun ruleOf(al: Alert, e: Ent?): String = if (al.rule == "any") "" else al.rule.ifBlank { if (e?.domain == "sensor" && e.attrs.optString("device_class") == "battery") "<20" else "" }
    /** A rule in a few words, for Settings. */
    fun ruleWords(rule: String): String = when {
        rule.startsWith(">") -> I18n.tr("Above ${rule.drop(1)}")
        rule.startsWith("<") -> I18n.tr("Below ${rule.drop(1)}")
        rule.startsWith("open:") -> I18n.tr("Open for ${rule.removePrefix("open:")} min")
        else -> I18n.tr("When it changes")
    }
    /** Sets [id]'s rule (Settings → Alerts → When). */
    fun setRule(app: GlassApp, id: String, rule: String) {
        app.settings.haAlerts = app.settings.haAlerts.map { l -> val p = l.split('\t'); if (p[0] == id) p[0] + "\t" + p.getOrElse(1) { "" } + (if (rule.isBlank()) "" else "\t" + rule) else l }
    }
    private val openAlerted = ConcurrentHashMap<String, Long>()
    /** Doors, windows, locks with "open:N": a card once each time one has stayed open N minutes. */
    private fun openCheck(app: GlassApp) {
        if (!app.settings.haAlertsOn) return
        val now = System.currentTimeMillis()
        for (al in alerts(app)) {
            val m = al.rule.takeIf { it.startsWith("open:") }?.removePrefix("open:")?.toIntOrNull() ?: continue
            // (Only from a state Home Assistant is telling of now: one kept from before a lost connection may be old.)
            if (al.id !in live) continue
            val e = states[al.id]?.value ?: continue
            if (e.gone || !e.on || e.changed <= 0L || now - e.changed < m * 60_000L || openAlerted[al.id] == e.changed) continue
            openAlerted[al.id] = e.changed
            Glog.i("Home Assistant: open for long (${e.domain})")
            main.post {
                com.glasslauncher.tv.Notice.show(app, com.glasslauncher.tv.Notice.Card("Home Assistant", al.name.ifBlank { e.name }, words(e) + " · " + I18n.tr("$m min"),
                    emptyList(), app.settings.haAlertSec, null, sound = com.glasslauncher.tv.Chime.DOOR), app.settings.haAlertChime)
            }
        }
    }
    private val alertedAt = ConcurrentHashMap<String, Long>()

    /** [now] came after [before]: a card when it is one of the alerts' entities and it turned "on" in its own sense. */
    private fun alertFor(app: GlassApp, before: Ent?, now: Ent) {
        val al = alerts(app).firstOrNull { it.id == now.id } ?: return
        if (!app.settings.haAlertsOn || before == null || now.gone || before.gone || before.state == now.state) return
        val rule = ruleOf(al, now)
        // (Open for long: the half-minute watch says it, not the change.)
        if (rule.startsWith("open:")) return
        val lim = rule.drop(1).toDoubleOrNull()
        val crossing = (rule.startsWith(">") || rule.startsWith("<")) && lim != null
        if (crossing) {
            val a = before.state.toDoubleOrNull(); val b = now.state.toDoubleOrNull()
            if (a == null || b == null || !(if (rule[0] == '>') a <= lim!! && b > lim else a >= lim!! && b < lim)) return
        }
        val fired = if (crossing) true else when (now.domain) {
            // (An event entity's state is when it last fired.)
            "event" -> true
            "sensor", "input_number", "number", "input_select", "select", "weather", "sun" -> true
            "person", "device_tracker" -> true
            // (Armed → triggered: both count as "on".)
            "alarm_control_panel" -> now.state == "triggered" || (now.on && !before.on)
            else -> now.on && !before.on
        }
        if (!fired) return
        val t = android.os.SystemClock.uptimeMillis()
        if (t - (alertedAt[now.id] ?: 0L) < 20_000) return
        alertedAt[now.id] = t
        val line = if (crossing) words(now) + " · " + ruleWords(rule) else words(now)
        Glog.i("Home Assistant: alert for a ${now.domain}")
        val sound = soundOf(now)
        com.glasslauncher.tv.Notice.show(app, com.glasslauncher.tv.Notice.Card("Home Assistant", al.name.ifBlank { now.name }, line, emptyList(), app.settings.haAlertSec, null, sound = sound),
            app.settings.haAlertChime || sound == com.glasslauncher.tv.Chime.ALARM)
    }

    /** The sound for a device's alert, by what it is: an alarm for smoke, gas, a leak or a siren, the door's notes, a tick for motion… */
    fun soundOf(e: Ent): String {
        val c = e.attrs.optString("device_class")
        return when {
            // (An alarm panel only rings when it goes off, a siren when it sounds: arming it at night is no alarm.)
            (e.domain == "alarm_control_panel" && e.state == "triggered") || (e.domain == "siren" && e.state == "on")
                || (e.domain == "binary_sensor" && c in setOf("smoke", "gas", "carbon_monoxide", "moisture", "safety", "heat")) -> com.glasslauncher.tv.Chime.ALARM
            e.domain == "event" && c == "doorbell" -> com.glasslauncher.tv.Chime.DOORBELL
            (e.domain == "person" || e.domain == "device_tracker") && e.state == "home" -> com.glasslauncher.tv.Chime.ARRIVE
            e.domain == "binary_sensor" && c in setOf("motion", "occupancy", "presence", "vibration", "moving") -> com.glasslauncher.tv.Chime.MOTION
            e.domain in setOf("lock", "cover", "valve") || (e.domain == "binary_sensor" && c in setOf("door", "garage_door", "window", "opening", "lock")) -> com.glasslauncher.tv.Chime.DOOR
            else -> com.glasslauncher.tv.Chime.NOTIFY
        }
    }
    /** A sound Home Assistant names in its card's data ("sound": doorbell, door, motion, arrive, alarm, notify, none); [chime]: the switch. */
    fun soundAsked(app: GlassApp, d: JSONObject): Pair<String, Boolean> {
        val s = d.optString("sound").trim().lowercase()
        return when {
            s == "none" -> com.glasslauncher.tv.Chime.NOTIFY to false
            s in com.glasslauncher.tv.Chime.KINDS -> s to true
            else -> com.glasslauncher.tv.Chime.NOTIFY to d.optBoolean("chime", app.settings.haAlertChime)
        }
    }

    /** Pretends [id] just changed (Settings → Test an alert). */
    fun testAlert(app: GlassApp) {
        val al = alerts(app).firstOrNull()
        com.glasslauncher.tv.Notice.show(app, com.glasslauncher.tv.Notice.Card("Home Assistant", al?.name?.ifBlank { nameOf(al.id) } ?: "Front door", deviceWord("open"), emptyList(), app.settings.haAlertSec, null, sound = com.glasslauncher.tv.Chime.DOOR), app.settings.haAlertChime)
    }

    // ---- From Home Assistant: a card, a command

    /** This TV's name in Home Assistant's events ("tv": only that TV acts; left out: every TV). */
    fun tvName(app: GlassApp): String = (android.provider.Settings.Global.getString(app.contentResolver, "device_name") ?: android.os.Build.MODEL).trim()
    private fun forMe(app: GlassApp, d: JSONObject): Boolean = d.optString("tv").let { it.isBlank() || it.equals(tvName(app), true) || (slug(it).isNotEmpty() && slug(it) == slug(tvName(app))) }
    fun slug(s: String) = s.lowercase().replace(Regex("[^a-z0-9]+"), "_").trim('_')

    /** [card]'s words with the picture [d] names ("image"), once it is here; alone when it names none, or when it doesn't come (#153). */
    fun show(app: GlassApp, d: JSONObject, chime: Boolean, card: (android.graphics.Bitmap?) -> com.glasslauncher.tv.Notice.Card) {
        val at = if (app.settings.haPicture) d.optString("image").trim() else ""
        if (at.isBlank()) com.glasslauncher.tv.Notice.show(app, card(null), chime)
        else Bg.io("glass-ha-image") { com.glasslauncher.tv.Notice.show(app, card(runCatching { picture(app, at) }.onFailure { Glog.w("Home Assistant: a notification's picture (${if (it is IllegalStateException) it.message else it.javaClass.simpleName})") }.getOrNull()), chime) }
    }

    /** The picture at [at] ([haImage]), small enough for a card. Blocking, five seconds at most. */
    private fun picture(app: GlassApp, at: String): android.graphics.Bitmap? {
        val (to, own) = haImage(url(app), at) ?: error("not an address")
        // (A redirect to another place goes on without the token: OkHttp takes it off.)
        val req = Request.Builder().url(to).apply { if (own) header("Authorization", "Bearer ${token(app)}") }.build()
        val b = http.newBuilder().callTimeout(5, TimeUnit.SECONDS).build().newCall(req).execute().use { r ->
            check(r.isSuccessful) { "HTTP ${r.code}" }
            (r.body ?: error("empty")).source().let { s -> check(!s.request(12L shl 20)) { "too large" }; s.readByteArray() }
        }
        val o = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
        android.graphics.BitmapFactory.decodeByteArray(b, 0, b.size, o)
        check(o.outWidth > 0) { "not a picture" }
        var k = 1; while (maxOf(o.outWidth, o.outHeight) / (k * 2) >= 700) k *= 2
        return android.graphics.BitmapFactory.decodeByteArray(b, 0, b.size, android.graphics.BitmapFactory.Options().apply { inSampleSize = k })
    }

    /** Event `glassio_notify` {title, message, seconds, image, camera, tv}: a card over whatever is on screen; with a camera, the pop-up. */
    private fun notify(app: GlassApp, d: JSONObject) {
        if (!forMe(app, d)) return
        if (d.optString("camera").isNotBlank() || d.optString("video_url").isNotBlank()) {
            // (The pop-up reads "duration"; with no camera saved or the Home button service off: the words as a card.)
            if (d.has("seconds") && !d.has("duration")) d.put("duration", d.optInt("seconds"))
            if (runCatching { NotifyServer.show(app, d) }.onFailure { Glog.w("Home Assistant: the camera pop-up", it) }.isSuccess) return
        }
        val title = d.optString("title").take(80); val msg = d.optString("message").take(200)
        if (title.isBlank() && msg.isBlank()) return
        Glog.i("Home Assistant: a card to show")
        val (sound, chime) = soundAsked(app, d)
        show(app, d, chime) { p -> com.glasslauncher.tv.Notice.Card("Home Assistant", title.ifBlank { msg }, if (title.isBlank()) "" else msg, emptyList(),
            d.optInt("seconds", 0).takeIf { it in 3..120 } ?: app.settings.haAlertSec, null, sound = sound, photo = p) }
    }

    /** The jobs Home Assistant may ask for: the remote buttons' own, never a key press or a shell command. */
    private val JOBS = setOf("glassio", "folder", "recents", "search", "widgets", "widgetshome", "closeapp", "sleep", "cameras", "multiview", "corner", "shuffle", "inputs")
    /** Event `glassio_command` {job, tv}: one of the remote buttons' jobs ("app:<package>", "input:<id>", "hue:<room>", "sleep"…), "screensaver", "tv_off". */
    private fun command(app: GlassApp, d: JSONObject) {
        if (!app.settings.haCommands || !forMe(app, d)) return
        job(app, d.optString("job").trim(), d.optString("label"))
    }
    /** One job from Home Assistant (its event, or a notification's `command_job`); the caller has checked the switch. */
    fun job(app: GlassApp, job: String, label: String) {
        val ok = job in JOBS || job.startsWith("app:") || job.startsWith("input:") || job.startsWith("hue:") || job == "screensaver" || job == "tv_off" || job == "tv_on"
            || job in setOf("play", "pause", "play_pause", "next", "previous", "stop")
        Glog.i("Home Assistant: job " + (if (ok) job.substringBefore(':') else "refused"))
        if (!ok) return
        when {
            job == "screensaver" || job == "tv_off" || job == "tv_on" -> HaDevice.command(app, job, JSONObject())
            job in setOf("play", "pause", "play_pause", "next", "previous", "stop") -> HaDevice.command(app, "media", JSONObject().put("media_command", job))
            else -> main.post { com.glasslauncher.tv.data.RemoteMap.run(app, com.glasslauncher.tv.data.RemoteMap.Map(0, job, label)) }
        }
    }
}

/**
 * Where a notification's picture is: a path of Home Assistant's ("/api/image_proxy/…", "/local/…") or a whole address, as its own phone app takes it; and whether that is Home Assistant
 * itself at [base], the only place its token goes to.
 */
internal fun haImage(base: String, at: String): Pair<okhttp3.HttpUrl, Boolean>? {
    val home = base.toHttpUrlOrNull()
    val to = (if (at.startsWith("/")) base.trimEnd('/') + at else at).toHttpUrlOrNull() ?: return null
    return to to (home != null && to.scheme == home.scheme && to.host == home.host && to.port == home.port)
}
