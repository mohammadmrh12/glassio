package com.glasslauncher.tv.ui

import com.glasslauncher.tv.data.why
import android.view.KeyEvent as AKeyEvent
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.*
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.*
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.glasslauncher.tv.GlassApp
import com.glasslauncher.tv.R
import com.glasslauncher.tv.data.Backup
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** A sign-in shown inside the setup: the QR code of the page to open on the phone, and the code to enter. */
private class SignIn(val title: String, val url: String, val code: String, val note: String)

/**
 * First run: a quiet liquid-glass welcome, in the logo's colours. Hello → look → connect → done,
 * with Restore and Later on the first page. Accounts sign in right here with a QR code (no trip to Settings),
 * and each one gets a ✓ once it's connected. Shown once (System → "Run setup again" brings it back).
 */
@Composable
fun SetupScreen(app: GlassApp, onDone: () -> Unit) {
    val st = app.settings
    // -1: the language first (like the Apple TV's own setup); 5: the free keys some features need.
    var page by remember { mutableIntStateOf(-1) }
    // The play build says what its accessibility service is for right after the language is chosen, before any step
    // asks for anything (Google Play's prominent disclosure): once, here or on the home screen.
    var firstWords by remember { mutableStateOf<DialogState?>(null) }
    DialogHost(firstWords) { firstWords = null }
    LaunchedEffect(page >= 0) {
        if (page < 0 || !com.glasslauncher.tv.data.Store.PLAY || st.a11yConsent || st.a11yAsked) return@LaunchedEffect
        kotlinx.coroutines.delay(500)
        st.a11yAsked = true
        firstWords = ConsentDialog(A11Y_TITLE, A11Y_TEXT, "Agree and open the TV's Accessibility settings") {
            st.a11yConsent = true
            com.glasslauncher.tv.data.SystemSetup.openTvSettings(app, android.provider.Settings.ACTION_ACCESSIBILITY_SETTINGS)
        }
    }
    var note by remember { mutableStateOf("") }
    var sign by remember { mutableStateOf<SignIn?>(null) }
    var signMsg by remember { mutableStateOf("") }
    var job by remember { mutableStateOf<kotlinx.coroutines.Job?>(null) }
    var rev by remember { mutableIntStateOf(0) }
    val scope = rememberCoroutineScope()
    // The phone did it all ([PhoneSetup]): what is left here is who is watching, when the account has several profiles.
    var fromPhone by remember { mutableStateOf(false) }

    fun stop() { com.glasslauncher.tv.net.PhoneSetup.waiting = false; job?.cancel(); job = null; sign = null; signMsg = ""; rev++ }

    /** Starts a sign-in: [begin] returns what to show, [done] is checked every second, [wait] runs the account's own wait. */
    fun start(begin: suspend () -> SignIn?, done: () -> Boolean, wait: (suspend (cancelled: () -> Boolean) -> Unit)? = null) {
        job?.cancel()
        signMsg = ""
        job = scope.launch {
            val s = runCatching { withContext(Dispatchers.IO) { begin() } }.getOrElse { signMsg = it.why ?: "Couldn't start"; null } ?: return@launch
            sign = s
            if (wait != null) launch(Dispatchers.IO) { runCatching { wait { sign !== s } } }
            var n = 0; val phone = com.glasslauncher.tv.net.PhoneSetup
            while (!done() && n++ < 900) {
                delay(1000)
                if (s.title == "Phone") { if (phone.here()) n = 0; signMsg = phone.busy.ifBlank { if (phone.here()) "✓ Your phone is here. Go on there" else "" } }
            }
            val ok = done()
            if (ok) { signMsg = "✓ Connected"; rev++; delay(1300) }
            if (s.title == "Phone") phone.waiting = false
            if (sign === s) { sign = null; signMsg = ""; rev++; if (ok && s.title == "Phone") fromPhone = true }
        }
    }

    val nuvio = app.library.nuvio
    // Who is watching: asked after the sign-in when the Nuvio account has more than one profile. The choice is applied
    // at the end (Glassio then opens as that profile, with the look chosen here).
    val P = com.glasslauncher.tv.data.Profiles
    var profs by remember { mutableStateOf<List<com.glasslauncher.tv.data.Profiles.Info>>(emptyList()) }
    var who by remember { mutableIntStateOf(P.active(app)) }
    var askWho by remember { mutableStateOf(P.startMode(app) == "ask") }
    var pinGiven by remember { mutableStateOf(false) }
    // The accounts signed in before this setup ran: those stay with the profile they are in (a first setup has none).
    // (*Run setup again* clears setupDone before this shows: the tour seen tells it from a first one.)
    fun signedIn() = listOf("glass_trakt" to app.cw.trakt.connected, "glass_simkl" to app.cw.simkl.connected, "glass_stremio" to app.cw.stremio.connected).filter { it.second }.map { it.first }
    val hadAccounts = remember { if (st.setupDone || st.tourSeen > 0) signedIn() else emptyList() }
    LaunchedEffect(rev, page) {
        if (!nuvio.connected) { profs = emptyList(); return@LaunchedEffect }
        val l = if (ProfilesUi.keepList) P.known(app) else withContext(Dispatchers.IO) { nuvio.profileInfos() }?.also { if (it.isNotEmpty()) P.remember(app, it) } ?: P.known(app)
        profs = if (l.size > 1) l else emptyList()
    }
    fun finish() {
        // A profile with a PIN (Nuvio's): asked before Glassio opens as it.
        val locked = profs.firstOrNull { it.id == who }?.takeIf { profs.size > 1 && it.id != P.active(app) && com.glasslauncher.tv.data.ProfilePin.asks(app, it.id) && !pinGiven }
        if (locked != null) {
            PinUi.show(PinUi.Ask("Enter the PIN", "This profile's PIN in Nuvio", locked, check = { com.glasslauncher.tv.data.ProfilePin.check(app, locked.id, it) }) { pinGiven = true; finish() })
            return
        }
        if (profs.size > 1) {
            P.setStartMode(app, if (askWho) "ask" else "auto"); P.setAutoId(app, who)
            profs.firstOrNull { it.id == who }?.let { p ->
                if (P.choose(app, p.id)) {
                    (signedIn() - hadAccounts.toSet()).forEach { P.moveAccount(app, it, p.id) }
                    st.setupDone = true; st.tourSeen = WhatsNew.ID
                    com.glasslauncher.tv.data.Bg.io("glass-restart") { delay(300); Backup.restart(app) }
                    return
                }
            }
        }
        onDone()
    }
    LaunchedEffect(fromPhone) {
        if (!fromPhone) return@LaunchedEffect
        // (The account may have been signed in to a moment ago: its profiles are read before anyone is asked, or not.)
        if (nuvio.connected && profs.isEmpty() && !ProfilesUi.keepList) withContext(Dispatchers.IO) { nuvio.profileInfos() }?.let { l -> if (l.isNotEmpty()) P.remember(app, l); if (l.size > 1) profs = l }
        when { profs.size > 1 -> page = 3; com.glasslauncher.tv.data.Store.PLAY -> page = 4; else -> finish() }
    }
    val trakt = app.cw.trakt
    val stremio = app.cw.stremio
    val simkl = app.cw.simkl
    fun withPhone() { fromPhone = false; start({
        com.glasslauncher.tv.net.PhoneSetup.begin()
        com.glasslauncher.tv.net.PhoneHost.start(app)?.let { SignIn("Phone", "$it#setup", "", "Scan with your phone, on the same Wi-Fi, and go on there: the Home button, your accounts and the look") }
            .also { note = if (it == null) "The TV isn't on your home network" else "" }
    }, { com.glasslauncher.tv.net.PhoneSetup.finished }) }
    fun connectNuvio() = start({
        app.library.connectNuvio { }
        var n = 0
        while (app.library.nuvioUrl.value == null && n++ < 80) delay(100)
        app.library.nuvioUrl.value?.let { SignIn("Nuvio", it, "", "Scan with your phone and approve on nuvio.tv") }
    }, { nuvio.connected })
    fun connectTrakt() = start({
        app.cw.connectTrakt { }
        var n = 0
        while (app.cw.traktCode.value == null && n++ < 80) delay(100)
        app.cw.traktCode.value?.let { SignIn("Trakt", app.cw.traktUrl, it, "Scan, then enter the code on trakt.tv") }
    }, { trakt.connected.also { if (it) st.cwTrakt = true } })
    fun connectStremio() {
        var link: com.glasslauncher.tv.data.Stremio.Link? = null
        start({ stremio.startLink().also { link = it }.let { SignIn("Stremio", it.url, it.code, "Scan and approve, signed in to Stremio on your phone") } },
            { stremio.connected.also { if (it) { st.cwStremio = true; app.cw.pollNow() } } },
            wait = { c -> link?.let { stremio.waitLink(it, c) } })
    }
    fun connectSimkl() {
        var pin: com.glasslauncher.tv.data.Simkl.Pin? = null
        if (!simkl.available) {
            // Simkl needs its app id first: pasted on the phone page (Accounts); the sign-in follows here.
            start({ com.glasslauncher.tv.net.PhoneHost.start(app)?.let { SignIn("Simkl", it, "", "Scan and paste the Client ID from simkl.com/settings/developer under Accounts. The sign-in follows here.") } },
                { simkl.available })
            scope.launch { while (!simkl.available) delay(1000); delay(1600); if (!simkl.connected) connectSimkl() }
            return
        }
        start({ simkl.startPin().also { pin = it }.let { SignIn("Simkl", it.qr, it.code, "Scan and approve on simkl.com (the code is filled in)") } },
            { simkl.connected.also { if (it) { st.cwSimkl = true; app.cw.pollNow() } } },
            wait = { c -> pin?.let { simkl.waitPin(it, c) } })
    }
    fun catalogs() = start({ com.glasslauncher.tv.net.PhoneHost.start(app)?.let { SignIn("Catalogs", it, "", "Scan with your phone (same Wi-Fi) and add your add-ons with a real keyboard") } },
        { false })

    Box(
        Modifier.fillMaxSize().background(Color(0xFF05060B))
            .onPreviewKeyEvent {
                if (it.type == KeyEventType.KeyUp && it.key == Key.Back) {
                    when { sign != null -> stop(); page == 4 && profs.isEmpty() -> page = 2; page >= 0 -> page--; else -> onDone() }; true
                } else false
            },
    ) {
        Orbs()
        val pane = RoundedCornerShape(40.dp)
        Box(
            // (A little above the middle: the tallest page stood on the dots.)
            Modifier.align(Alignment.Center).padding(bottom = 24.dp).widthIn(max = 980.dp).fillMaxWidth(0.72f).heightIn(min = 460.dp)
                .clip(pane)
                .background(Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.10f), Color.White.copy(alpha = 0.035f))))
                .border(1.dp, Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.34f), Color.White.copy(alpha = 0.06f))), pane)
                .padding(horizontal = 64.dp, vertical = 52.dp),
            contentAlignment = Alignment.Center,
        ) {
            val key = if (sign != null) 10 + page else page
            AnimatedContent(key, transitionSpec = { fadeIn(tween(260, delayMillis = 60)) togetherWith fadeOut(tween(140)) }, label = "page") { k ->
                Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
                    val sg = sign
                    if (k >= 10 && sg != null) SignInPane(sg, signMsg) { stop() }
                    else when (k % 10) {
                        -1 -> LanguagePage(app) { page = 0 }
                        5 -> KeysPage(app) { page = 6 }
                        0 -> {
                            Image(painterResource(R.drawable.ic_launcher_glass), null, Modifier.size(92.dp).clip(RoundedCornerShape(24.dp)))
                            Spacer(Modifier.height(26.dp))
                            Text(com.glasslauncher.tv.data.I18n.tr("Hello"), color = Color.White, fontSize = 72.sp, fontWeight = FontWeight.Thin)
                            Spacer(Modifier.height(6.dp))
                            Text(com.glasslauncher.tv.data.I18n.tr("Let's connect and customise your Glassio"), color = Color.White.copy(alpha = 0.66f), fontSize = 19.sp)
                            Spacer(Modifier.height(40.dp))
                            Buttons(listOf(
                                "Set up with your phone" to { withPhone() },
                                "Set up here" to { fromPhone = false; page = 1 },
                                "Restore a backup" to {
                                    note = "Looking for a backup…"
                                    scope.launch {
                                        val j = withContext(Dispatchers.IO) { Backup.latestOnTv(app) }
                                        if (j == null) note = "No backup on the TV. Restore from your phone: Settings → System → Manage from phone"
                                        else {
                                            val n = withContext(Dispatchers.IO) { runCatching { Backup.restore(app, j) }.getOrDefault(0) }
                                            st.setupDone = true
                                            note = "Restored ($n). Glassio restarts…"; delay(1200); Backup.restart(app)
                                        }
                                    }
                                },
                                "Later" to onDone,
                            ))
                            if (note.isNotBlank()) {
                                Spacer(Modifier.height(18.dp))
                                Text(note, color = Color.White.copy(alpha = 0.7f), fontSize = 14.sp, textAlign = TextAlign.Center)
                            }
                        }
                        1 -> {
                            Title("Choose a look", "You can change it any time from the menu")
                            val themes = listOf("water_still" to "Still Glass", "water" to "Dynamic Glass", "liquid" to "Frosted Glass",
                                "clear" to "Clear", "amoled" to "Black AMOLED", "bow" to "Black on white")
                            var cur by remember { mutableStateOf(st.theme) }
                            Buttons(themes.map { (k2, l) -> (if (cur == k2) "✓ $l" else l) to { st.applyTheme(k2); cur = k2 } }, wrap = true)
                            Spacer(Modifier.height(22.dp))
                            Buttons(listOf("Next" to { page = 2 }), focusFirst = false)
                        }
                        2 -> {
                            Title("Connect", "Your catalogs, Continue Watching and Library. Sign in with your phone")
                            @Suppress("UNUSED_EXPRESSION") rev
                            fun tick(on: Boolean, l: String) = if (on) "✓ $l" else l
                            Buttons(listOf(
                                tick(nuvio.connected, "Nuvio") to { connectNuvio() },
                                tick(stremio.connected, "Stremio") to { connectStremio() },
                                tick(trakt.connected, "Trakt") to { connectTrakt() },
                                tick(simkl.connected, "Simkl") to { connectSimkl() },
                                tick(app.catalogs.addons.isNotEmpty(), "Catalogs") to { catalogs() },
                            ), wrap = true)
                            if (signMsg.isNotBlank()) { Spacer(Modifier.height(12.dp)); Text(signMsg, color = Color(0xFFFF8F9B), fontSize = 14.sp) }
                            Spacer(Modifier.height(22.dp))
                            Buttons(listOf("Next" to { page = if (profs.size > 1) 3 else 4 }), focusFirst = false)
                        }
                        3 -> {
                            Title("Who is watching?", "Each profile of your Nuvio account has its own Glassio. Pick the one this TV opens, or have it ask every time")
                            Buttons(profs.map { p -> com.glasslauncher.tv.net.HaHome.raw(p.name).let { if (!askWho && who == p.id) "✓ $it" else it } to { who = p.id; askWho = false } } +
                                listOf((if (askWho) "✓ Ask every time" else "Ask every time") to { askWho = !askWho }), wrap = true,
                                // Each profile with its picture, as in "Who is watching?".
                                faces = profs.map<com.glasslauncher.tv.data.Profiles.Info, (@Composable () -> Unit)?> { p -> @Composable { Face(app, p, Modifier.size(34.dp), letter = 16.sp) } })
                            Spacer(Modifier.height(22.dp))
                            Buttons(listOf("Next" to { if (fromPhone && !com.glasslauncher.tv.data.Store.PLAY) finish() else page = 4 }), focusFirst = false)
                        }
                        4 -> {
                            Title("System", if (com.glasslauncher.tv.data.Store.PLAY) "Home button, home app, screensaver and starting with the TV. Each opens the TV's own settings; the screensaver needs TV access (ADB)"
                                else "Home button, home app, screensaver and starting with the TV. Uses the TV's debugging connection (ADB)")
                            @Suppress("UNUSED_EXPRESSION") rev
                            var state by remember { mutableStateOf<Map<String, Boolean>>(emptyMap()) }
                            var busy by remember { mutableStateOf("") }
                            fun refresh() = scope.launch {
                                state = withContext(Dispatchers.IO) {
                                    val sys = com.glasslauncher.tv.data.SystemSetup
                                    mapOf("adb" to sys.adb(app, ask = false), "key" to sys.homeKeyOn(app), "home" to sys.isHomeApp(app),
                                        "saver" to sys.isScreensaver(app), "boot" to st.bootStart)
                                }
                            }
                            LaunchedEffect(Unit) { refresh() }
                            fun run(label: String, f: () -> Boolean) {
                                busy = "$label…"
                                scope.launch {
                                    val sys = com.glasslauncher.tv.data.SystemSetup
                                    // TV access first: without it nothing else can be set from here.
                                    val ok = withContext(Dispatchers.IO) {
                                        if (!sys.adb(app)) false else runCatching { f() }.getOrDefault(false)
                                    }
                                    busy = if (ok) "" else if (!sys.developerOn(app)) "Turn on Developer options and USB debugging first (TV access below)"
                                        else "Allow USB debugging for Glassio when the TV asks (Always allow), then try again"
                                    refresh()
                                }
                            }
                            fun tick(k: String, l: String) = if (state[k] == true) "✓ $l" else l
                            val sys = com.glasslauncher.tv.data.SystemSetup
                            // The play build: the Home button service is turned on by the person, in the TV's own
                            // Accessibility settings, after reading what it is for and agreeing.
                            var consent by remember { mutableStateOf<DialogState?>(null) }
                            DialogHost(consent) { consent = null }
                            fun openA11y() { if (!sys.openTvSettings(app, android.provider.Settings.ACTION_ACCESSIBILITY_SETTINGS)) busy = "Open the TV's settings → Accessibility and turn Glassio on" }
                            if (com.glasslauncher.tv.data.Store.PLAY) Buttons(listOf(
                                tick("key", "Home button") to {
                                    if (st.a11yConsent) openA11y()
                                    else consent = ConsentDialog(A11Y_TITLE, A11Y_TEXT, "Agree and open the TV's Accessibility settings") { st.a11yConsent = true; openA11y() }
                                },
                                tick("home", "Default home app") to { runCatching { app.startActivity(android.content.Intent(android.provider.Settings.ACTION_HOME_SETTINGS).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)) }
                                    .onFailure { busy = "Open the TV's settings → Apps → Default apps → Home app" }; Unit },
                                tick("saver", "Default screensaver") to { run("Making Glassio the screensaver") { sys.makeScreensaver(app) } },
                                tick("boot", "Start with the TV") to {
                                    st.bootStart = true
                                    // The right to open over other apps: the TV's own page for it.
                                    if (!android.provider.Settings.canDrawOverlays(app)) runCatching {
                                        app.startActivity(android.content.Intent(android.provider.Settings.ACTION_MANAGE_OVERLAY_PERMISSION, android.net.Uri.parse("package:" + app.packageName)).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK))
                                    }.onFailure { busy = "Allow \"Display over other apps\" for Glassio: TV settings → Apps → Special app access" }
                                    refresh(); Unit
                                },
                            ), wrap = true)
                            else Buttons(listOf(
                                "Set up everything" to { run("Setting up") { listOf(sys.enableHomeKey(app), sys.makeHomeApp(app), sys.makeScreensaver(app), sys.startWithTv(app, st)).all { it } } },
                                tick("adb", "TV access (ADB)") to {
                                    if (!sys.developerOn(app)) { if (!sys.openTvSettings(app, android.provider.Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS))
                                        busy = "Open Settings → About and press OK on the build number 7 times, then turn on USB debugging" }
                                    else run("Asking the TV") { true }
                                },
                                tick("key", "Home button") to { run("Turning on the Home button service") { sys.enableHomeKey(app) } },
                                tick("home", "Default home app") to { run("Making Glassio the home app") { sys.makeHomeApp(app) } },
                                tick("saver", "Default screensaver") to { run("Making Glassio the screensaver") { sys.makeScreensaver(app) } },
                                tick("boot", "Start with the TV") to { run("Starting with the TV") { sys.startWithTv(app, st) } },
                            ), wrap = true)
                            if (busy.isNotBlank()) { Spacer(Modifier.height(12.dp)); Text(busy, color = Color.White.copy(alpha = 0.7f), fontSize = 14.sp, textAlign = TextAlign.Center) }
                            Spacer(Modifier.height(22.dp))
                            Buttons(listOf("Next" to { page = 5 }), focusFirst = false)
                        }
                        else -> {
                            Title("You're all set", "▲ opens the menu  ·  ▼ from the dock opens the Library  ·  Hold OK on an app for options")
                            Buttons(listOf("Start" to { finish() }))
                        }
                    }
                }
            }
        }
        Row(Modifier.align(Alignment.BottomCenter).padding(bottom = 26.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            // (The profile page has its dot only when it is shown.)
            val pages = if (profs.size > 1) listOf(-1, 0, 1, 2, 3, 4, 5, 6) else listOf(-1, 0, 1, 2, 4, 5, 6)
            pages.forEach { i ->
                val w by animateDpAsState(if (i == page) 26.dp else 8.dp, tween(260), label = "dot")
                Box(Modifier.size(w, 8.dp).clip(CircleShape).background(Color.White.copy(alpha = if (i == page) 0.9f else 0.28f)))
            }
        }
    }
}

@Composable
private fun SignInPane(s: SignIn, msg: String, onBack: () -> Unit) {
    val qr = remember(s.url) { com.glasslauncher.tv.net.Net.qr(s.url, 420).asImageBitmap() }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(44.dp)) {
        Image(qr, "QR code", Modifier.size(250.dp).clip(RoundedCornerShape(22.dp)))
        Column(Modifier.widthIn(max = 380.dp)) {
            Text(if (s.title == "Catalogs") "Add your catalogs" else if (s.title == "Phone") "Set up with your phone" else com.glasslauncher.tv.data.I18n.say("Connect {n}", s.title), color = Color.White, fontSize = 34.sp, fontWeight = FontWeight.Light)
            Spacer(Modifier.height(10.dp))
            Text(s.note, color = Color.White.copy(alpha = 0.62f), fontSize = 15.sp)
            if (s.code.isNotBlank()) {
                Spacer(Modifier.height(18.dp))
                Text(s.code, color = Color.White, fontSize = 40.sp, fontWeight = FontWeight.Medium, letterSpacing = 6.sp)
            }
            Spacer(Modifier.height(18.dp))
            Text(msg.ifBlank { if (s.title == "Catalogs") "Press Done when you're finished" else "Waiting for your phone…" },
                color = if (msg.startsWith("✓")) Color(0xFF7EE2A8) else Color.White.copy(alpha = 0.5f), fontSize = 15.sp, fontWeight = FontWeight.Medium)
            Spacer(Modifier.height(22.dp))
            Buttons(listOf((if (s.title == "Catalogs") "Done" else "Back") to onBack))
        }
    }
}

@Composable
private fun Title(t: String, sub: String) {
    Text(com.glasslauncher.tv.data.I18n.tr(t), color = Color.White, fontSize = 44.sp, fontWeight = FontWeight.Light)
    Spacer(Modifier.height(8.dp))
    Text(sub, color = Color.White.copy(alpha = 0.6f), fontSize = 16.sp, textAlign = TextAlign.Center)
    Spacer(Modifier.height(34.dp))
}

@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun Buttons(items: List<Pair<String, () -> Unit>>, wrap: Boolean = false, focusFirst: Boolean = true, faces: List<(@Composable () -> Unit)?> = emptyList()) {
    val first = remember { FocusRequester() }
    LaunchedEffect(Unit) { if (focusFirst) for (d in listOf(80L, 300L)) { delay(d); runCatching { first.requestFocus() } } }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(14.dp, Alignment.CenterHorizontally), verticalArrangement = Arrangement.spacedBy(14.dp),
        maxItemsInEachRow = if (wrap) 3 else Int.MAX_VALUE) {
        items.forEachIndexed { i, (label, on) -> Pill(label, primary = i == 0 && !wrap, modifier = if (i == 0) Modifier.focusRequester(first) else Modifier, face = faces.getOrNull(i), onClick = on) }
    }
}

/** A glass pill. Focus grows it on the GPU only (no new layout), so moving between them stays smooth. */
@Composable
private fun Pill(label: String, primary: Boolean, modifier: Modifier, face: (@Composable () -> Unit)? = null, onFocus: (() -> Unit)? = null, plain: Boolean = false,
                 small: Boolean = false, onClick: () -> Unit) {
    var f by remember { mutableStateOf(false) }
    val t = animateFloatAsState(if (f) 1f else 0f, spring(stiffness = Spring.StiffnessMediumLow), label = "f")
    val shape = RoundedCornerShape(50)
    Box(
        modifier.graphicsLayer { val sc = 1f + 0.07f * t.value; scaleX = sc; scaleY = sc }
            .onFocusChanged { f = it.isFocused; if (it.isFocused) onFocus?.invoke() }
            .onKeyEvent {
                if (it.type == KeyEventType.KeyUp && (it.nativeKeyEvent.keyCode == AKeyEvent.KEYCODE_DPAD_CENTER || it.nativeKeyEvent.keyCode == AKeyEvent.KEYCODE_ENTER)) { onClick(); true } else false
            }
            .tapFocusable()
            .clip(shape)
            .background(if (f) Color(0xFFF2F2F5) else Color.White.copy(alpha = if (primary) 0.16f else 0.08f))
            .border(1.dp, Color.White.copy(alpha = if (f) 0f else 0.22f), shape)
            .padding(start = if (face != null) 10.dp else if (small) 22.dp else 30.dp, end = if (small) 22.dp else 30.dp,
                top = if (face != null) 8.dp else if (small) 10.dp else 14.dp, bottom = if (face != null) 8.dp else if (small) 10.dp else 14.dp),
    ) {
        val shown = if (plain) label else if (label.startsWith("✓ ")) "✓ " + com.glasslauncher.tv.data.I18n.tr(label.removePrefix("✓ ")) else com.glasslauncher.tv.data.I18n.tr(label)
        androidx.compose.foundation.layout.Row(verticalAlignment = Alignment.CenterVertically) {
            if (face != null) { face(); Spacer(Modifier.width(12.dp)) }
            Text(shown, color = if (f) Color(0xFF0B0B10) else Color.White, fontSize = if (small) 15.sp else 17.sp, fontWeight = FontWeight.Medium)
        }
    }
}

/** The soft lights as a picture ([shade]: darkened by that much, as under the profiles). */
internal fun orbsPicture(w: Int, h: Int, shade: Float = 0f, bright: Boolean = false): android.graphics.Bitmap {
    val b = android.graphics.Bitmap.createBitmap(w, h, android.graphics.Bitmap.Config.ARGB_8888)
    val c = android.graphics.Canvas(b)
    // (Bright: the same lights on a lighter ground and stronger, for a window that must read light, the tour's.)
    c.drawColor(if (bright) 0xFF3A3550.toInt() else 0xFF05060B.toInt())
    fun orb(col: Int, x: Float, y: Float, r: Float) {
        val a = if (bright) 0xE6 else 0x8C
        val p = android.graphics.Paint(android.graphics.Paint.DITHER_FLAG).apply {
            shader = android.graphics.RadialGradient(x, y, r, intArrayOf(col and 0x00FFFFFF or (a shl 24), col and 0x00FFFFFF), null, android.graphics.Shader.TileMode.CLAMP)
        }
        c.drawCircle(x, y, r, p)
    }
    orb(0xFF7B61FF.toInt(), w * 0.28f, h * 0.34f, w * 0.42f)
    orb(0xFF3FA9F5.toInt(), w * 0.74f, h * 0.62f, w * 0.38f)
    orb(0xFFFF6FA8.toInt(), w * 0.55f, h * 0.18f, w * 0.26f)
    if (shade > 0f) c.drawColor(android.graphics.Color.argb((shade * 255).toInt(), 0, 0, 0))
    return b
}

/**
 * Three soft coloured lights behind the glass (purple, blue, rose — the logo's colours), painted once into one
 * small picture that drifts slowly: a single layer moves, nothing is redrawn while you go between the buttons.
 */
@Composable
internal fun Orbs() {
    val pic = remember { orbsPicture(480, 270).asImageBitmap().also { it.prepareToDraw() } }
    val tr = rememberInfiniteTransition(label = "orbs")
    val t = tr.animateFloat(0f, 6.2832f, infiniteRepeatable(tween(30000, easing = LinearEasing)), label = "t")
    Image(pic, null, contentScale = androidx.compose.ui.layout.ContentScale.FillBounds, modifier = Modifier.fillMaxSize().graphicsLayer {
        val sc = 1.12f + 0.04f * kotlin.math.sin(t.value)
        scaleX = sc; scaleY = sc
        translationX = 0.03f * size.width * kotlin.math.cos(t.value); translationY = 0.03f * size.height * kotlin.math.sin(t.value)
    })
}


/** "Hello" in each of Glassio's languages, for the first page. */
private val HELLO = linkedMapOf("en" to "Hello", "ar" to "مرحباً", "fr" to "Bonjour", "es" to "Hola", "de" to "Hallo", "it" to "Ciao", "pt" to "Olá",
    "ru" to "Привет", "tr" to "Merhaba", "fa" to "سلام", "ja" to "こんにちは", "hi" to "नमस्ते", "ms" to "Helo", "sv" to "Hej", "nl" to "Hallo")

/**
 * The first page, like the Apple TV's own setup: a large "Hello" that goes round Glassio's languages until a language
 * is selected, then says it in that one; OK chooses it (the pages after it are in it at once).
 */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun LanguagePage(app: GlassApp, onNext: () -> Unit) {
    val st = app.settings
    val I = com.glasslauncher.tv.data.I18n
    var shown by remember { mutableStateOf("en") }
    var picked by remember { mutableStateOf<String?>(null) }
    var moves by remember { mutableIntStateOf(0) }
    // Round the languages, one every 1.6 s, until the remote moves among them.
    LaunchedEffect(moves > 1) {
        if (moves > 1) return@LaunchedEffect
        val all = HELLO.keys.toList()
        var i = 0
        while (true) { shown = all[i % all.size]; i++; delay(1600) }
    }
    val word = HELLO[picked ?: shown] ?: "Hello"
    AnimatedContent(word, transitionSpec = { (fadeIn(tween(520)) + androidx.compose.animation.scaleIn(tween(520), initialScale = 0.96f)) togetherWith fadeOut(tween(360)) using androidx.compose.animation.SizeTransform(clip = false) }, label = "hello") { w ->
        Plain(w, color = Color.White, fontSize = 64.sp, fontWeight = FontWeight.Thin, maxLines = 1)
    }
    Spacer(Modifier.height(4.dp))
    Text("Choose a language", color = Color.White.copy(alpha = 0.6f), fontSize = 15.sp)
    Spacer(Modifier.height(20.dp))
    val first = remember { FocusRequester() }
    LaunchedEffect(Unit) { for (d in listOf(80L, 300L)) { delay(d); runCatching { first.requestFocus() } } }
    val dev = I.deviceLang()
    val langs = listOf("auto" to (I.LANGS[dev] ?: "English")) + I.LANGS.toList().filter { it.first != dev }
    // (Smaller pills, five a row: the page keeps clear of the pane's edges.)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally), verticalArrangement = Arrangement.spacedBy(10.dp), maxItemsInEachRow = 5) {
        langs.forEachIndexed { i, (code, name) ->
            val real = if (code == "auto") dev else code
            Pill((if (st.lang == code) "✓ " else "") + name, primary = false, modifier = if (i == 0) Modifier.focusRequester(first) else Modifier, plain = true, small = true,
                onFocus = { moves++; if (moves > 1) picked = real }) { st.lang = code; onNext() }
        }
    }
}

/**
 * The free keys some of Glassio's features need, each with where it is made (a QR code in its window) and what it
 * gives; or all of them typed on the phone (the phone page's QR code). Nothing here is needed: Next goes on.
 */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun KeysPage(app: GlassApp, onNext: () -> Unit) {
    val st = app.settings
    var dialog by remember { mutableStateOf<DialogState?>(null) }
    var rev by remember { mutableIntStateOf(0) }
    class K(val name: String, val what: String, val url: String, val get: () -> String, val set: (String) -> Unit, val hint: String = "API key")
    val keys = buildList {
        add(K("TMDB", if (com.glasslauncher.tv.data.Store.PLAY) "Search, posters and pictures, platform rows. Free: an account, then Settings → API"
            else "Search, posters and pictures, platform rows, Picked for you. Free: an account, then Settings → API", KeyPages.TMDB,
            { st.tmdbToken }, { st.tmdbToken = it; app.catalogs.clearEnrichment() }, "The long token starting eyJ… (API Read Access Token)"))
        if (!com.glasslauncher.tv.data.Store.PLAY) add(K("Gemini", "Your own widget, Ask Glassio, lyrics' translation and more. Free: sign in, Get API key",
            com.glasslauncher.tv.data.AiWidget.KEY_PAGE, { st.geminiKey }, { st.geminiKey = it }))
        add(K("Unsplash", "Photos as the background. Free: a developer account, New application, the Access Key", KeyPages.UNSPLASH, { st.unsplashKey }, { st.unsplashKey = it }, "Access Key"))
        add(K("Pexels", "Photos, and videos for the background and screensaver. Free: an account, then Your API key", KeyPages.PEXELS, { st.pexelsKey }, { st.pexelsKey = it }))
        add(K("Pixabay", "Photos, and videos for the background and screensaver. Free: an account, the key is on the API page", KeyPages.PIXABAY, { st.pixabayKey }, { st.pixabayKey = it }))
    }
    var focus by remember { mutableIntStateOf(0) }
    val phone by produceState<String?>(null) { value = withContext(Dispatchers.IO) { com.glasslauncher.tv.net.PhoneHost.start(app) } }
    // (Lower than the other pages' titles: the page holds a code, five keys and their words, and must fit a 1080p screen.)
    Text(com.glasslauncher.tv.data.I18n.tr("Keys"), color = Color.White, fontSize = 36.sp, fontWeight = FontWeight.Light)
    Spacer(Modifier.height(4.dp))
    Text("Free keys for more of Glassio, and your smart home. All optional: you can add them later in Settings", color = Color.White.copy(alpha = 0.6f), fontSize = 14.sp, textAlign = TextAlign.Center)
    Spacer(Modifier.height(20.dp))
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(36.dp)) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.width(160.dp)) {
            val p = phone
            val qr = remember(p) { p?.let { com.glasslauncher.tv.net.Net.qr(it, 320).asImageBitmap() } }
            if (qr != null) Image(qr, "QR code", Modifier.size(132.dp).clip(RoundedCornerShape(16.dp)))
            else Box(Modifier.size(132.dp).clip(RoundedCornerShape(16.dp)).background(Color.White.copy(alpha = 0.06f)))
            Spacer(Modifier.height(8.dp))
            Text("Or type them on your phone: Manage from phone", color = Color.White.copy(alpha = 0.6f), fontSize = 11.sp, textAlign = TextAlign.Center)
        }
        Column(Modifier.widthIn(max = 460.dp)) {
            @Suppress("UNUSED_EXPRESSION") rev
            val first = remember { FocusRequester() }
            LaunchedEffect(Unit) { for (d in listOf(80L, 300L)) { delay(d); runCatching { first.requestFocus() } } }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp), maxItemsInEachRow = 3) {
                keys.forEachIndexed { i, k ->
                    Pill((if (k.get().isNotBlank()) "✓ " else "") + k.name, primary = false, modifier = if (i == 0) Modifier.focusRequester(first) else Modifier, plain = true, small = true,
                        onFocus = { focus = i }) {
                        dialog = TextEntry(com.glasslauncher.tv.data.I18n.say("{n} key", k.name), k.get(), k.hint, getUrl = k.url) { v -> k.set(v.trim()); rev++ }
                    }
                }
                // Home Assistant, linked as in Settings → Smart home: a code for the phone, its own sign-in page, no typing.
                Pill((if (com.glasslauncher.tv.net.HaHome.ready(app)) "✓ " else "") + "Home Assistant", primary = false, modifier = Modifier, plain = true, small = true, onFocus = { focus = keys.size }) {
                    val link = com.glasslauncher.tv.net.HaLink
                    val u = link.begin(app)
                    if (u == null) toast(app, "The TV has no network address")
                    else dialog = QrCodeDialog("Link Home Assistant", u, link.status, "Your phone opens Home Assistant's own sign-in page. This closes by itself.", progress = true,
                        onGone = { link.end(app); rev++ })
                }
            }
            Spacer(Modifier.height(12.dp))
            val k = keys.getOrNull(focus)
            if (k != null) {
                Text(k.what, color = Color.White.copy(alpha = 0.7f), fontSize = 12.sp, lineHeight = 16.sp)
                Spacer(Modifier.height(3.dp))
                Text(if (k.get().isNotBlank()) "Saved on this TV" else "OK: where to get it (a QR code) and where to type it", color = Color.White.copy(alpha = 0.45f), fontSize = 11.sp)
            } else if (focus == keys.size) {
                Text("Your home's devices as widgets and remote buttons, alerts, this TV inside Home Assistant, and what plays on your phone with a remote", color = Color.White.copy(alpha = 0.7f), fontSize = 12.sp, lineHeight = 16.sp)
                Spacer(Modifier.height(3.dp))
                Text(if (com.glasslauncher.tv.net.HaHome.ready(app)) "Linked" else "OK: scan a code with your phone and sign in. Nothing to type", color = Color.White.copy(alpha = 0.45f), fontSize = 11.sp)
            }
        }
    }
    Spacer(Modifier.height(18.dp))
    Buttons(listOf("Next" to onNext), focusFirst = false)
    DialogHost(dialog) { dialog = null }
}
