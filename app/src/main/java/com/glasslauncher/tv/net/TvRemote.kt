package com.glasslauncher.tv.net

import android.accessibilityservice.AccessibilityService
import android.content.Context
import android.media.AudioManager
import android.view.KeyEvent
import com.glasslauncher.tv.GlassApp
import com.glasslauncher.tv.HomeKeyService
import com.glasslauncher.tv.data.Bg
import com.glasslauncher.tv.data.Glog
import com.glasslauncher.tv.data.LocalShell
import com.glasslauncher.tv.data.Store
import org.json.JSONObject

/**
 * A remote for the whole TV on a phone (his ask 2026-12-12: a tap on the phone's live notification opens it, for
 * everyone who links Home Assistant, with nothing to set up there). The page ([PAGE]) is served by the TV's own page
 * server under a code of its own ([code]: it opens the remote and nothing else, so it can travel in a notification);
 * its buttons come back as `/api/remote?key=…` and are done here, in any app:
 *  - the arrows and OK through the Home button service (Android 13+: its D-pad actions), else through TV access
 *    where that has worked before, else not at all (the page says so);
 *  - Back through the service; Home the way the remote's own Home goes (Glassio);
 *  - play / pause as the TV's media key; the volume as the remote's own keys through TV access (so a TV that hands
 *    its volume to a soundbar or the TV set still does), else the TV's own volume;
 *  - power: asleep → woken (TV access), awake → put to sleep.
 */
object TvRemote {
    private val main = android.os.Handler(android.os.Looper.getMainLooper())
    private fun sp(ctx: Context) = ctx.getSharedPreferences("ha_device", Context.MODE_PRIVATE)
    /** The remote's own code (kept apart from the settings: never in a backup, a sync or a report). */
    fun code(ctx: Context): String = sp(ctx).getString("remote", null)?.takeIf { it.isNotBlank() } ?: Net.token().also { sp(ctx).edit().putString("remote", it).apply() }
    /** The remote's address for a phone on the home network, or null with no network. */
    fun address(app: GlassApp): String? = PhoneHost.base(app)?.let { "$it/remote?k=" + code(app) }

    // (Not in the Play build: what its accessibility service is declared for doesn't include pressing keys for a
    // remote. There the arrows and Back go through TV access.)
    private fun service(a: GlassApp) = if (Store.PLAY) null else HomeKeyService.instance
    // Keys that go through TV access run one after another, in the order they came (each on a job of its own they could
    // arrive swapped, and a held button piled up shell commands): one thread, and nothing more is taken while three wait.
    private val keys by lazy { java.util.concurrent.Executors.newSingleThreadExecutor { r -> Thread(r, "glass-remote-key").apply { isDaemon = true } } }
    private val waiting = java.util.concurrent.atomic.AtomicInteger()
    private fun shell(a: GlassApp, code: Int): Boolean {
        if (!LocalShell.worked(a)) return false
        if (waiting.get() >= 3) return true
        waiting.incrementAndGet()
        keys.execute { try { LocalShell.run(a, "input keyevent $code").onFailure { Glog.w("Phone remote: key $code (${it.javaClass.simpleName})") } } finally { waiting.decrementAndGet() } }
        return true
    }
    /**
     * Words typed on the phone, into whatever field is selected on the TV (through TV access, in the keys' own order, never
     * dropped: letters must not go missing). Plain Latin text is typed as keys; anything else (Arabic, accents, emoji) is put
     * on the TV's clipboard and pasted, the only way the TV's shell takes it. Never logged.
     */
    private fun type(a: GlassApp, text: String): Boolean {
        if (!LocalShell.worked(a) || text.isEmpty()) return false
        val t = text.take(300).filter { !it.isISOControl() }
        keys.execute {
            runCatching {
                if (t.all { it in ' '..'~' }) LocalShell.run(a, "input text '" + t.replace("'", "'\\''").replace(" ", "%s") + "'")
                else {
                    val done = java.util.concurrent.CountDownLatch(1)
                    main.post { runCatching { a.getSystemService(android.content.ClipboardManager::class.java)?.setPrimaryClip(android.content.ClipData.newPlainText("", t)) }; done.countDown() }
                    done.await(2, java.util.concurrent.TimeUnit.SECONDS)
                    LocalShell.run(a, "input keyevent 279")
                }
            }.onFailure { Glog.w("Phone remote: typing (${it.javaClass.simpleName})") }
        }
        return true
    }
    /** A new code for the remote: every saved page, QR code and the dashboard's page stop working until they get the new one. */
    fun newCode(app: GlassApp) { sp(app).edit().remove("remote").apply(); Bg.io("glass-ha-dash") { runCatching { HaDash.ensure(app, force = true) } } }
    private fun global(a: GlassApp, action: Int): Boolean = service(a)?.let { svc -> runCatching { svc.performGlobalAction(action) }.getOrDefault(false) } ?: false

    /** One button of the phone's remote. The answer says whether it could be done, and why not. */
    fun key(app: GlassApp, key: String, text: String = ""): JSONObject {
        app.touch()
        val ok = when (key) {
            "text" -> type(app, text)
            "del" -> shell(app, 67)
            "enter" -> shell(app, 66)
            // (GLOBAL_ACTION_DPAD_UP … CENTER are 16-20, Android 13.)
            "up", "down", "left", "right", "ok" -> {
                val i = listOf("up", "down", "left", "right", "ok").indexOf(key)
                (android.os.Build.VERSION.SDK_INT >= 33 && global(app, 16 + i)) || shell(app, listOf(19, 20, 21, 22, 23)[i])
            }
            "back" -> global(app, AccessibilityService.GLOBAL_ACTION_BACK) || shell(app, 4)
            "home" -> {
                main.post {
                    HomeKeyService.instance?.takeIf { !Store.PLAY || app.settings.a11yConsent }?.openAfterPrompt() ?: runCatching { app.startActivity(android.content.Intent(app, com.glasslauncher.tv.MainActivity::class.java)
                        .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)) }
                }
                true
            }
            "play" -> {
                val am = app.getSystemService(AudioManager::class.java)
                runCatching {
                    am.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE))
                    am.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE))
                }.isSuccess
            }
            "next", "previous", "stop" -> {
                val code = when (key) { "next" -> KeyEvent.KEYCODE_MEDIA_NEXT; "previous" -> KeyEvent.KEYCODE_MEDIA_PREVIOUS; else -> KeyEvent.KEYCODE_MEDIA_STOP }
                val am = app.getSystemService(AudioManager::class.java)
                runCatching { am.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, code)); am.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_UP, code)) }.isSuccess
            }
            "volup", "voldown", "mute" -> {
                val i = listOf("volup", "voldown", "mute").indexOf(key)
                shell(app, listOf(24, 25, 164)[i]) || runCatching {
                    app.getSystemService(AudioManager::class.java).adjustSuggestedStreamVolume(
                        listOf(AudioManager.ADJUST_RAISE, AudioManager.ADJUST_LOWER, AudioManager.ADJUST_TOGGLE_MUTE)[i], AudioManager.STREAM_MUSIC, AudioManager.FLAG_SHOW_UI)
                }.isSuccess
            }
            "power" -> {
                val awake = runCatching { app.getSystemService(android.os.PowerManager::class.java)?.isInteractive != false }.getOrDefault(true)
                if (awake) { com.glasslauncher.tv.data.SleepTimer.sleepNow(app); true } else shell(app, 224)
            }
            else -> false
        }
        val out = JSONObject().put("ok", ok)
        if (!ok) out.put("why", com.glasslauncher.tv.data.I18n.tr(when (key) {
            "up", "down", "left", "right", "ok", "back" -> if (Store.PLAY) "The arrows need TV access" else "The arrows need Glassio's Home button service on Android 13 or newer, or TV access"
            "power" -> "Waking the TV needs TV access"
            "text", "del", "enter" -> "Typing needs TV access (Settings → System on the TV)"
            else -> "The TV could not do that"
        }))
        return out
    }

    /** The page, with its code, the TV's name and its one line of words filled in. */
    fun page(app: GlassApp): String {
        val lang = com.glasslauncher.tv.data.I18n.lang
        fun esc(s: String) = s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;")
        return PAGE.replace("__K__", code(app)).replace("__LANG__", lang).replace("__DIR__", if (lang == "ar" || lang == "fa") "rtl" else "ltr")
            .replace("__NAME__", esc(HaHome.tvName(app) + " " + android.os.Build.MODEL))
            .replace("__AWAY__", esc(com.glasslauncher.tv.data.I18n.tr("The TV doesn't answer")).replace("\\", ""))
            .replace("__TYPE__", esc(com.glasslauncher.tv.data.I18n.tr("Type on the TV…")))
            .replace("__HINT__", esc(com.glasslauncher.tv.data.I18n.tr("Swipe to move · tap to select")))
    }

    // (A Kotlin string: no dollar sign before a name or a brace in its script, and old-style functions.)
    private val PAGE = """<!doctype html>
<html lang="__LANG__"><head><meta charset="utf-8">
<meta name="viewport" content="width=device-width,initial-scale=1,maximum-scale=1,user-scalable=no,viewport-fit=cover">
<meta name="apple-mobile-web-app-capable" content="yes"><meta name="mobile-web-app-capable" content="yes">
<meta name="apple-mobile-web-app-status-bar-style" content="black-translucent"><meta name="theme-color" content="#1b2229">
<title>__NAME__</title>
<style>
*{box-sizing:border-box;-webkit-tap-highlight-color:transparent;-webkit-user-select:none;user-select:none;-webkit-touch-callout:none}
html,body{margin:0;height:100%;background:#1b2229;color:#fff;font:600 17px -apple-system,BlinkMacSystemFont,"Segoe UI",Roboto,sans-serif;overscroll-behavior:none;touch-action:none}
body{display:flex;flex-direction:column;gap:14px;height:100dvh;
  padding:calc(env(safe-area-inset-top) + 14px) calc(env(safe-area-inset-right) + 16px) calc(env(safe-area-inset-bottom) + 22px) calc(env(safe-area-inset-left) + 16px)}
button{border:0;margin:0;padding:0;color:#fff;background:#2c333b;font:inherit;display:flex;align-items:center;justify-content:center;cursor:pointer;transition:background .12s,transform .12s}
button:active,button.on{background:#4a545f;transform:scale(.94)}
svg{width:26px;height:26px;fill:none;stroke:currentColor;stroke-width:2;stroke-linecap:round;stroke-linejoin:round}
.top{display:flex;gap:16px;align-items:center;direction:ltr}
.round{width:56px;height:56px;border-radius:50%;flex:none}
.name{flex:1;min-width:0;height:56px;border-radius:28px;gap:10px;padding:0 18px}
.name span{overflow:hidden;white-space:nowrap;text-overflow:ellipsis;font-size:19px}
.name svg{width:18px;height:18px;flex:none;opacity:.75}
.name svg.go{opacity:.4}
#pad{flex:1;min-height:120px;border-radius:44px;background:#2c333b;position:relative;touch-action:none;transition:background .12s}
#pad.on{background:#333b44}
#pad p{position:absolute;left:0;right:0;bottom:18px;margin:0;text-align:center;font-weight:500;font-size:14px;color:rgba(255,255,255,.3);pointer-events:none}
#pad{overflow:hidden}
#dot{position:absolute;width:54px;height:54px;margin:-27px 0 0 -27px;border-radius:50%;background:rgba(255,255,255,.13);pointer-events:none;opacity:0;transition:opacity .18s}
.ring{position:absolute;width:60px;height:60px;margin:-30px 0 0 -30px;border-radius:50%;border:2px solid rgba(255,255,255,.55);pointer-events:none;animation:ring .45s ease-out forwards}
@keyframes ring{from{transform:scale(.5);opacity:1}to{transform:scale(2.6);opacity:0}}
#arr{position:absolute;left:50%;top:50%;width:64px;height:64px;margin:-32px 0 0 -32px;pointer-events:none;opacity:0;color:#ff453a}
#pad{cursor:pointer}
.ring{border-color:rgba(255,69,58,.8) !important}
.name{background:#2c333b;display:flex;align-items:center;justify-content:center;cursor:pointer;transition:background .12s}
.name input{flex:1;min-width:0;height:100%;border:0;outline:0;background:transparent;color:#fff;font:inherit;font-size:18px;-webkit-user-select:text;user-select:text;display:none}
.name.typing input{display:block}
.name.typing span,.name.typing .go{display:none}
.name.typing{background:#3d4650;transform:none}
#arr svg{width:64px;height:64px;stroke-width:2.4}
#arr.go{animation:arr .32s ease-out}
@keyframes arr{from{opacity:.9;transform:rotate(var(--r)) translateY(0)}to{opacity:0;transform:rotate(var(--r)) translateY(-34px)}}
@media (prefers-reduced-motion:reduce){.ring,#arr.go{animation-duration:.01s}}
.vol{display:flex;gap:10px;direction:ltr}
.vol button{height:44px;border-radius:22px}
.vol .wide{flex:1}
.vol .mid{width:44px;flex:none}
.vol svg{width:22px;height:22px}
.low{display:flex;justify-content:space-between;align-items:center;direction:ltr;padding-top:10px}
.low .side{width:84px;height:84px;border-radius:50%}
.low .big{width:110px;height:110px;border-radius:50%}
.low .big svg{width:40px;height:40px;stroke-width:2.2}
.low svg{width:32px;height:32px}
#say{position:fixed;left:16px;right:16px;top:calc(env(safe-area-inset-top) + 82px);padding:12px 16px;border-radius:16px;background:#3d4650;font-weight:500;font-size:14px;text-align:center;opacity:0;pointer-events:none;transition:opacity .2s}
#say.on{opacity:1}
/* Inside Home Assistant's dashboard (a frame): an iPhone gives a frame the screen's own safe-area insets, which left
   wide empty bands above and below. The frame is already clear of the notch, so no insets; and no close button. */
html.framed body{padding:10px 12px 12px;gap:12px}
html.framed #close{display:none}
html.framed #say{top:74px}
</style></head>
<body dir="__DIR__">
<script>try { if (window.self !== window.top) document.documentElement.className = "framed"; } catch (e) { document.documentElement.className = "framed"; }</script>
<div class="top">
  <button class="round" id="close" aria-label="Close"><svg viewBox="0 0 24 24"><path d="M15 5l-7 7 7 7"/></svg></button>
  <div class="name" id="name" role="button" tabindex="0"><svg viewBox="0 0 24 24"><rect x="3" y="5" width="18" height="12" rx="2"/><path d="M8 21h8"/></svg><span>__NAME__</span><input id="type" type="text" enterkeyhint="send" autocapitalize="off" autocorrect="off" autocomplete="off" spellcheck="false" placeholder="__TYPE__" aria-label="__TYPE__"><svg class="go" viewBox="0 0 24 24"><path d="M3 7h18v10H3zM7 11h.01M11 11h.01M15 11h.01M8 14h8"/></svg></div>
  <button class="round" data-k="power" aria-label="Power"><svg viewBox="0 0 24 24"><path d="M12 3v9"/><path d="M6.3 7.2a8 8 0 1 0 11.4 0"/></svg></button>
</div>
<div id="pad"><div id="dot"></div><div id="arr"><svg viewBox="0 0 24 24"><path d="M6 14l6-6 6 6"/></svg></div><p>__HINT__</p></div>
<div class="vol">
  <button class="wide" data-k="voldown" data-hold="1" aria-label="Volume down"><svg viewBox="0 0 24 24"><path d="M4 9v6h4l5 4V5L8 9z" fill="currentColor" stroke="none"/><path d="M16 12h5"/></svg></button>
  <button class="mid" data-k="mute" aria-label="Mute"><svg viewBox="0 0 24 24"><path d="M4 9v6h4l5 4V5L8 9z" fill="currentColor" stroke="none"/><path d="M4 4l16 16"/></svg></button>
  <button class="wide" data-k="volup" data-hold="1" aria-label="Volume up"><svg viewBox="0 0 24 24"><path d="M4 9v6h4l5 4V5L8 9z" fill="currentColor" stroke="none"/><path d="M16 12h5M18.5 9.5v5"/></svg></button>
</div>
<div class="low">
  <button class="side" data-k="play" aria-label="Play or pause"><svg viewBox="0 0 24 24"><path d="M4 6l8 6-8 6z"/><path d="M16 6v12M20 6v12"/></svg></button>
  <button class="big" data-k="back" aria-label="Back"><svg viewBox="0 0 24 24"><path d="M15 5l-7 7 7 7"/></svg></button>
  <button class="side" data-k="home" aria-label="Home"><svg viewBox="0 0 24 24"><rect x="3" y="5" width="18" height="12" rx="2"/><path d="M8 21h8"/></svg></button>
</div>
<div id="say"></div>
<script>
(function () {
  var K = "__K__", sayT = 0, busy = 0, waiting = [], quietAt = 0;
  // A tick under the finger: the phone's vibration where the browser has it (Android); on an iPhone, which has none for
  // pages, the tick of a switch control being flipped (iOS 18 and later; nothing on older ones).
  var tick = null;
  try {
    if (!navigator.vibrate) {
      tick = document.createElement("label"); tick.setAttribute("aria-hidden", "true"); tick.style.display = "none";
      var sw = document.createElement("input"); sw.type = "checkbox"; sw.setAttribute("switch", ""); tick.appendChild(sw);
      document.head.appendChild(tick);
    }
  } catch (e) { tick = null; }
  function buzz(n) { try { if (navigator.vibrate) navigator.vibrate(n || 8); else if (tick) tick.click(); } catch (e) {} }
  function say(t) { var s = document.getElementById("say"); s.textContent = t; s.className = "on"; clearTimeout(sayT); sayT = setTimeout(function () { s.className = ""; }, 2600); }
  // One request at a time, in order: a quick swipe's arrows must arrive as they were made.
  // (A key that waited more than a second and a half is dropped, and a request is given up after three seconds: a TV
  // that was away for a minute must not then get every key pressed meanwhile, OK and power among them.)
  function pump() {
    if (busy || !waiting.length) return;
    var w = waiting.shift();
    if (!w.keep && Date.now() - w.at > 1500) { pump(); return; }
    busy = 1;
    var k = w.k, opt = { cache: "no-store" }, stopT = 0;
    try { var ac = new AbortController(); opt.signal = ac.signal; stopT = setTimeout(function () { ac.abort(); }, 3000); } catch (e) {}
    fetch("/api/remote?k=" + encodeURIComponent(K) + "&key=" + k + (w.t ? "&t=" + encodeURIComponent(w.t) : ""), opt)
      .then(function (r) { return r.json(); })
      .then(function (j) { if (j && !j.ok && j.why) say(j.why); })
      .catch(function () { if (Date.now() - quietAt > 5000) { quietAt = Date.now(); say("__AWAY__"); } })
      .then(function () { clearTimeout(stopT); busy = 0; pump(); });
  }
  function send(k) { if (waiting.length < 12) waiting.push({ k: k, at: Date.now() }); pump(); }
  // (What is typed is never dropped, and waits its turn: letters must arrive, and in order.)
  function sendText(k, t) { if (waiting.length < 80) waiting.push({ k: k, t: t, at: Date.now(), keep: 1 }); pump(); }

  // The TV's name is where words are typed: a tap opens the phone's keyboard there, and what is typed goes to the field
  // selected on the TV as it is typed (added letters as text, removed ones as Delete), the keyboard's own key as Enter.
  var nameB = document.getElementById("name"), box = document.getElementById("type"), typed = "";
  nameB.addEventListener("click", function () { if (nameB.className.indexOf("typing") < 0) { nameB.className = "name typing"; typed = ""; box.value = ""; } box.focus(); });
  function sync() {
    var v = box.value, n = 0, max = Math.min(v.length, typed.length);
    while (n < max && v.charCodeAt(n) === typed.charCodeAt(n)) n++;
    for (var i = Math.min(typed.length - n, 40); i > 0; i--) sendText("del");
    if (v.length > n) sendText("text", v.slice(n));
    typed = v;
  }
  box.addEventListener("input", function (e) { if (!e.isComposing) sync(); });
  box.addEventListener("compositionend", sync);
  box.addEventListener("keydown", function (e) { e.stopPropagation(); if (e.key === "Enter") { e.preventDefault(); sync(); sendText("enter"); typed = ""; box.value = ""; } });
  box.addEventListener("blur", function () { nameB.className = "name"; });
  box.addEventListener("pointerdown", function (e) { e.stopPropagation(); });

  // (Everything held is let go when the page is left or hidden: a second finger, or a switch to another app, must not
  // leave a button repeating.)
  var stops = [];
  function letGo() { for (var i = 0; i < stops.length; i++) stops[i](); }
  document.addEventListener("visibilitychange", function () { if (document.hidden) letGo(); });
  window.addEventListener("blur", letGo); window.addEventListener("pagehide", letGo);
  var buttons = document.querySelectorAll("button[data-k]");
  Array.prototype.forEach.call(buttons, function (b) {
    var timer = 0, rep = 0;
    function stop(e) { clearTimeout(timer); clearInterval(rep); b.classList.remove("on"); if (e && e.type === "pointerup" && tick) buzz(); }
    stops.push(stop);
    b.addEventListener("pointerdown", function (e) {
      e.preventDefault(); stop(); b.classList.add("on"); buzz(); send(b.getAttribute("data-k"));
      if (b.getAttribute("data-hold")) timer = setTimeout(function () { rep = setInterval(function () { send(b.getAttribute("data-k")); buzz(4); }, 160); }, 420);
    });
    b.addEventListener("pointerup", stop); b.addEventListener("pointercancel", stop); b.addEventListener("pointerleave", stop);
  });
  document.getElementById("close").addEventListener("click", function () { if (history.length > 1) history.back(); else window.close(); });

  // The pad: a swipe is arrows (one for every stretch of the finger's way), a tap is OK.
  var pad = document.getElementById("pad"), dot = document.getElementById("dot");
  // A finger that stays down after a swipe keeps that arrow going (as holding a remote's arrow); a finger held still from
  // the start does nothing, so a resting thumb never presses OK.
  var STEP = 46, id = null, ox = 0, oy = 0, moved = 0, at = 0, last = "", holdT = 0, holdR = 0, arr = document.getElementById("arr");
  var TURN = { up: "0deg", right: "90deg", down: "180deg", left: "270deg" };
  function show(k) { arr.style.setProperty("--r", TURN[k]); arr.className = ""; void arr.offsetWidth; arr.className = "go"; }
  function ring(e) { var r = pad.getBoundingClientRect(), d = document.createElement("div"); d.className = "ring"; d.style.left = (e.clientX - r.left) + "px"; d.style.top = (e.clientY - r.top) + "px";
    pad.appendChild(d); setTimeout(function () { if (d.parentNode) d.parentNode.removeChild(d); }, 500); }
  function unhold() { clearTimeout(holdT); clearInterval(holdR); holdT = 0; holdR = 0; }
  function hold() { unhold(); holdT = setTimeout(function () { holdR = setInterval(function () { if (last) { send(last); show(last); } }, 170); }, 480); }
  function place(e) { var r = pad.getBoundingClientRect(); dot.style.left = (e.clientX - r.left) + "px"; dot.style.top = (e.clientY - r.top) + "px"; }
  pad.addEventListener("pointerdown", function (e) {
    e.preventDefault(); try { if (document.activeElement && document.activeElement.blur) document.activeElement.blur(); } catch (x) {}
    id = e.pointerId; ox = e.clientX; oy = e.clientY; moved = 0; at = Date.now();
    try { pad.setPointerCapture(id); } catch (x) {}
    pad.className = "on"; dot.style.opacity = 1; place(e);
  });
  pad.addEventListener("pointermove", function (e) {
    if (e.pointerId !== id) return;
    place(e);
    var dx = e.clientX - ox, dy = e.clientY - oy, n = 0;
    while ((Math.abs(dx) >= STEP || Math.abs(dy) >= STEP) && n++ < 6) {
      if (Math.abs(dx) >= Math.abs(dy)) { last = dx > 0 ? "right" : "left"; ox += dx > 0 ? STEP : -STEP; oy = e.clientY; }
      else { last = dy > 0 ? "down" : "up"; oy += dy > 0 ? STEP : -STEP; ox = e.clientX; }
      send(last); show(last); moved = 1; hold();
      dx = e.clientX - ox; dy = e.clientY - oy;
    }
  });
  function lift(e) {
    if (e.pointerId !== id) return;
    id = null; pad.className = ""; dot.style.opacity = 0; unhold(); last = "";
    if (e.type === "pointerup" && !moved && Date.now() - at < 600) { send("ok"); ring(e); }
  }
  pad.addEventListener("pointerup", lift); pad.addEventListener("pointercancel", lift);
  // (No tick on the pad, his choice: the buttons tick, the pad shows its ring and arrow.)
  stops.push(function () { id = null; pad.className = ""; dot.style.opacity = 0; unhold(); last = ""; });
  // A keyboard's arrows, for a computer.
  document.addEventListener("keydown", function (e) {
    var m = { ArrowUp: "up", ArrowDown: "down", ArrowLeft: "left", ArrowRight: "right", Enter: "ok", Backspace: "back", Escape: "back", " ": "play" }[e.key];
    if (m) { e.preventDefault(); send(m); }
  });
  document.addEventListener("contextmenu", function (e) { e.preventDefault(); });
})();
</script>
</body></html>
"""
}
