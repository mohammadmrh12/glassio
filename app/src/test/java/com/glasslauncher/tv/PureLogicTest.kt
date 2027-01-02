package com.glasslauncher.tv

import com.glasslauncher.tv.data.Search
import com.glasslauncher.tv.data.SourceRank
import com.glasslauncher.tv.data.I18n
import com.glasslauncher.tv.data.why
import com.glasslauncher.tv.saver.AerialSource
import com.glasslauncher.tv.ui.Cam
import com.glasslauncher.tv.ui.cutWords
import com.glasslauncher.tv.ui.deviceWord
import com.glasslauncher.tv.ui.genreWord
import com.glasslauncher.tv.ui.weatherWord
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertNotEquals
import org.junit.Test

class PureLogicTest {
    @After fun english() { I18n.lang = "en" }

    // ---- Cameras are kept as "Name|url" lines
    @Test fun cameraLineRoundTrip() {
        val c = Cam("Garden", "rtsp://user:pass@cam.local:554/stream1")
        assertEquals(c, Cam.parse(c.line()))
    }
    @Test fun cameraWithoutNameUsesHost() = assertEquals("cam.local", Cam.parse("|rtsp://cam.local/live")?.name)
    @Test fun notACameraLink() = assertNull(Cam.parse("Garden|not a link"))

    // ---- Alerts' quiet hours: within a day, across midnight, the edges, off
    @Test fun quietHours() {
        assertTrue(Chime.quietAt("22-7", 23)); assertTrue(Chime.quietAt("22-7", 0)); assertTrue(Chime.quietAt("22-7", 6))
        assertFalse(Chime.quietAt("22-7", 7)); assertFalse(Chime.quietAt("22-7", 21)); assertTrue(Chime.quietAt("22-7", 22))
        assertTrue(Chime.quietAt("0-7", 0)); assertFalse(Chime.quietAt("0-7", 7)); assertFalse(Chime.quietAt("0-7", 23))
        assertFalse(Chime.quietAt("off", 3))
    }

    // ---- Languages
    @Test fun englishIsUnchanged() { I18n.lang = "en"; assertEquals("Settings", I18n.tr("Settings")) }
    @Test fun everyLanguageTranslatesTheSections() {
        for (l in I18n.LANGS.keys - "en") {
            I18n.lang = l
            // (The words come from the language's file, as on the TV; the hand table has no column for the newer ones.)
            I18n.useForTest(I18n.parse(java.io.File("src/main/assets/i18n/$l.tsv").readLines().asSequence()))
            for (w in listOf("Settings", "Connections", "Library", "Screensaver", "About", "Hello", "Later"))
                assertNotEquals("$l has no \"$w\"", w, I18n.tr(w))
        }
        I18n.useForTest(emptyMap())
    }
    @Test fun composedTextsAreTranslated() {
        I18n.lang = "es"
        I18n.useForTest(mapOf("{n} sec" to "{n} seg.", "{n} h {n} min" to "{n} h y {n} min", "On" to "Sí", "Sign out of {n}?" to "¿Salir de {n}?", "{n} videos" to "{n} vídeos"))
        // ("{n} min" is the hand table's now: a key of the language file's own.)
        assertEquals("30 seg.", I18n.tr("30 sec"))
        assertEquals("2 h y 5 min", I18n.tr("2 h 5 min"))
        assertEquals("Sí · 12 vídeos", I18n.tr("On · 12 videos")); assertEquals("Sí  ·  12 vídeos", I18n.tr("On  ·  12 videos"))
        assertEquals("¿Salir de Trakt?", I18n.tr("Sign out of Trakt?"))
        assertEquals("Dahua 4", I18n.tr("Dahua 4"))
        assertEquals("Stranger Things · 2016", I18n.tr("Stranger Things · 2016"))
        I18n.useForTest(mapOf("Update {n}" to "Actualizar {n}", "Remove “{n}”?" to "¿Quitar «{n}»?", "Home" to "Inicio"))
        assertEquals("Actualizar 5.6.0", I18n.tr("Update 5.6.0"))
        assertEquals("Update on the war", I18n.tr("Update on the war"))
        assertEquals("¿Quitar «Home»?", I18n.tr("Remove “Home”?"))
        // What follows a colon may be several words; a value given on its own may be anything.
        I18n.useForTest(mapOf("Sync failed: {n}" to "Error al sincronizar: {n}", "Opens {n}" to "Abre {n}"))
        assertEquals("Error al sincronizar: no answer from the server", I18n.tr("Sync failed: no answer from the server"))
        I18n.useForTest(mapOf("Nuvio: {n}. Try again" to "Nuvio: {n}. Otra vez", "The code expired" to "El código caducó", "{n} answered HTTP {n}" to "{n} respondió HTTP {n}", "Can't reach the server" to "Sin conexión con el servidor", "Living room" to "Salón", "Opens {n}" to "Abre {n}"))
        assertEquals("Nuvio: El código caducó. Otra vez", I18n.tr("Nuvio: The code expired. Try again")); assertEquals("Nuvio: Nuvio respondió HTTP 500. Otra vez", I18n.tr("Nuvio: Nuvio answered HTTP 500. Try again"))
        assertEquals("Nuvio: Living room. Otra vez", I18n.tr("Nuvio: Living room. Try again"))
        assertEquals("Trakt: Sin conexión con el servidor", I18n.tr("Trakt: Can't reach the server")); assertEquals("Trakt: Living room", I18n.tr("Trakt: Living room"))
        assertEquals("Can't reach the server", java.net.ConnectException("Failed to connect to api.example.com/192.0.2.1:443").why); assertEquals("No answer from the server", java.net.SocketTimeoutException("timeout").why)
        assertEquals("Wrong user name", IllegalStateException("Wrong user name").why)
        assertEquals("Opens Prime Video", I18n.tr("Opens Prime Video"))
        assertEquals("Abre Prime Video", I18n.say("Opens {n}", "Prime Video"))
        // Of two that fit, the one with more words of its own; only a value at an open end must be one word.
        I18n.useForTest(mapOf("Simkl: {n}" to "Simkl: {n}", "{n}: couldn't read ({n})" to "{n}: no se pudo leer ({n})"))
        assertEquals("Simkl: no se pudo leer (no answer)", I18n.tr("Simkl: couldn't read (no answer)"))
        I18n.useForTest(emptyMap()); I18n.lang = "en"
        assertEquals("Opens Prime Video", I18n.say("Opens {n}", "Prime Video"))
    }
    // One English word, two meanings: a door that is open and the button that opens, no clouds and emptying a line.
    @Test fun wordsWithTwoMeanings() {
        I18n.lang = "es"
        I18n.useForTest(mapOf("Open" to "Abrir", "It's open" to "Abierto", "Clear" to "Transparente", "Clear sky" to "Despejado", "Animation" to "Transición", "Animated film" to "Animación", "All clear" to "Todo bien", "Armed · Away" to "Armada · Fuera"))
        assertEquals("Abierto", deviceWord("open")); assertEquals("Despejado", deviceWord("clear-night")); assertEquals("Todo bien", deviceWord("all_clear")); assertEquals("Armada · Fuera", deviceWord("armed_away"))
        assertEquals("Despejado", weatherWord("Clear")); assertEquals("Animación", genreWord("Animation"))
        I18n.useForTest(emptyMap()); I18n.lang = "en"
        assertEquals("Open", deviceWord("open")); assertEquals("Clear", weatherWord("Clear")); assertEquals("Animation", genreWord("Animation")); assertEquals("Some new state", deviceWord("some_new_state"))
    }
    @Test fun untranslatedStaysEnglish() { I18n.lang = "ar"; assertEquals("Some new row", I18n.tr("Some new row")) }
    @Test fun indentedRowsKeepTheirDot() { I18n.lang = "ar"; assertEquals("  · " + I18n.tr("Glow"), I18n.tr("  · Glow")) }

    // ---- Screensaver video quality falls back to what a video has
    private val v = AerialSource.Video("a", "A", "amazon", mapOf("4K-SDR" to "u4k", "1080-SDR" to "u1080"), "")
    @Test fun qualityItHas() = assertEquals("u4k", v.url("4K-SDR"))
    @Test fun hdrFallsBackTo4k() = assertEquals("u4k", v.url("4K-HDR"))
    @Test fun h264FallsBackTo1080() = assertEquals("u1080", v.url("1080-H264"))

    // ---- Hue: the bridge's certificate is the one first seen
    @Test fun huePinIsLearntOnceThenHeld() {
        val hue = com.glasslauncher.tv.data.Hue
        val Learn = com.glasslauncher.tv.data.Hue.Pin.Learn; val Trust = com.glasslauncher.tv.data.Hue.Pin.Trust; val Refuse = com.glasslauncher.tv.data.Hue.Pin.Refuse
        assertEquals(Learn, hue.pinVerdict("", "192.0.2.5", "AAA"))
        assertEquals(Trust, hue.pinVerdict("192.0.2.5 AAA", "192.0.2.5", "AAA"))
        assertEquals(Refuse, hue.pinVerdict("192.0.2.5 AAA", "192.0.2.5", "BBB"))
        // Another address (the bridge was changed, or got a new address): learnt again.
        assertEquals(Learn, hue.pinVerdict("192.0.2.5 AAA", "192.0.2.9", "BBB"))
        // A damaged value never locks the bridge out.
        assertEquals(Learn, hue.pinVerdict("garbage", "192.0.2.5", "AAA"))
    }

    // ---- Profiles: which file, which setting belongs to the TV, what a new profile starts with
    @Test fun homeProfileKeepsTheOldFiles() {
        val p = com.glasslauncher.tv.data.Profiles
        assertEquals("glass", p.fileName("glass", 1, 1))
        assertEquals("glass_p2", p.fileName("glass", 2, 1))
        assertEquals("glass_catalogs_p2", p.fileName("glass_catalogs", 2, 1))
        // Another profile was in use before profiles existed: it keeps the files, the main one gets its own.
        assertEquals("glass", p.fileName("glass", 3, 3))
        assertEquals("glass_p1", p.fileName("glass", 1, 3))
    }

    @Test fun tvSettingsAreSharedLookIsNot() {
        val p = com.glasslauncher.tv.data.Profiles
        for (k in listOf("hueIp", "hueUser", "huePin", "cameras", "keyMaps", "updateChannel", "perfMode", "doorbellOn", "haToken", "lockCode", "inputsOrder", "channelsHue"))
            assertEquals(k, true, p.isDevice(k))
        for (k in listOf("theme", "dockOrder", "hiddenApps", "bgMode", "saverMode", "likes", "hiddenTitles", "settingsIcon", "heroAutoplay", "syncAll", "hasSomething", "happy"))
            assertEquals(k, false, p.isDevice(k))
    }

    /** Every key named as the TV's is a real setting (a typo there would quietly make it per profile). */
    @Test fun tvKeysExistInSettings() {
        val settings = java.io.File("src/main/java/com/glasslauncher/tv/data/Settings.kt").readText()
        val profiles = java.io.File("src/main/java/com/glasslauncher/tv/data/Profiles.kt").readText()
        val block = profiles.substringAfter("private val DEVICE = setOf(").substringBefore("\n    )")
        val keys = Regex("\"(\\w+)\"").findAll(block).map { it.groupValues[1] }.toList()
        assertEquals(true, keys.size > 40)
        for (k in keys) assertEquals("\"$k\" is not a key in Settings.kt", true, settings.contains("\"$k\""))
    }

    /** The carousel's badge: a mark by hand says Watched only where nothing is in progress. */
    @Test fun watchedBadgeWord() {
        fun w(on: Boolean, nextUp: Boolean, progress: Float, marked: Boolean) = com.glasslauncher.tv.ui.watchedWord(on, nextUp, progress, marked)
        assertEquals("", w(false, true, 0.95f, true))
        assertEquals("Next up", w(true, true, 0.4f, true))
        assertEquals("Watched", w(true, false, 0.95f, false))
        assertEquals("Watching", w(true, false, 0.4f, true))
        assertEquals("Watched", w(true, false, -1f, true))
        assertEquals("", w(true, false, -1f, false))
    }

    @Test fun aNewProfileStartsWithTheLookNotThePerson() {
        val seed = com.glasslauncher.tv.data.Profiles.seed(mapOf("theme" to "water", "dockOrder" to "a\nb", "likes" to "x", "watched" to "x", "hiddenTitles" to "y",
            "hueIp" to "192.0.2.5", "cwTrakt" to true, "syncAll" to true, "settingsIcon" to "photo", "dockScale" to 0.9f))
        assertEquals("water", seed["theme"]); assertEquals("a\nb", seed["dockOrder"]); assertEquals(0.9f, seed["dockScale"])
        assertEquals(false, seed.containsKey("likes")); assertEquals(false, seed.containsKey("watched")); assertEquals(false, seed.containsKey("hiddenTitles")); assertEquals(false, seed.containsKey("settingsIcon"))
        assertEquals(false, seed.containsKey("hueIp"))
        // Its own accounts' switches start at their defaults; the home's Jellyfin lists are off.
        assertEquals(false, seed.containsKey("cwTrakt")); assertEquals(false, seed.containsKey("syncAll")); assertEquals(false, seed["cwJellyfin"]); assertEquals(false, com.glasslauncher.tv.data.Profiles.seed(mapOf("likeSent_trakt" to "movie:tt1")).containsKey("likeSent_trakt"))
    }

    /** The Library's rows are whole ones, also with the watched titles left out; a title's year may be one apart. */
    @Test fun libraryRowsAreWhole() {
        val l = (1..14).toList(); val w = { n: Int, c: Int, r: Int -> com.glasslauncher.tv.ui.LibTabs.whole(l.take(n), c, r).size }
        assertEquals(10, w(14, 5, 3)); assertEquals(5, w(14, 5, 1)); assertEquals(3, w(3, 5, 2)); assertEquals(5, w(9, 5, 2)); assertEquals(0, w(0, 5, 2))
    }

    /** Recent apps: an app closed from Glassio isn't listed again until it is used again, though the TV keeps its task. */
    @Test fun recentAppsForgetWhatWasClosed() {
        val h = 3_600_000L; val now = 100 * h
        val tasks = listOf("a" to now - 60_000L, "b" to now - 2 * h, "old" to now - 30 * h, "a" to now - 5 * h)
        fun open(running: Set<String>, gone: Map<String, Long> = emptyMap(), all: Long = 0, kept: String = "") =
            com.glasslauncher.tv.data.AppHistory.open(tasks, running, now) { p -> maxOf(gone[p] ?: 0L, if (p == kept) 0L else all) }
        assertEquals(listOf("a", "b"), open(setOf("a", "b"))); assertEquals(listOf("a", "b"), open(emptySet()))
        assertEquals(listOf("b"), open(emptySet(), mapOf("a" to now - 30_000L)))
        assertEquals("started again by itself", listOf("b"), open(setOf("a", "b"), mapOf("a" to now - 30_000L)))
        assertEquals("used again since", listOf("a", "b"), open(setOf("a", "b"), mapOf("a" to now - 90_000L)))
        assertEquals("all closed", emptyList<String>(), open(emptySet(), all = now - 10_000L)); assertEquals("left running by a clean", listOf("b"), open(setOf("b"), all = now - 10_000L, kept = "b"))
        assertEquals("started by itself after a clean", emptyList<String>(), open(setOf("b"), all = now - 10_000L))
    }

    @Test fun bluetoothHeadphonesAmongTheOutputs() {
        val f = { l: List<Pair<Int, String>> -> com.glasslauncher.tv.ui.bluetoothSound(l) }
        assertEquals("AirPods", f(listOf(9 to "HDMI", 8 to "AirPods", 7 to "AirPods"))); assertEquals("", f(listOf(9 to "TV"))); assertEquals("Bluetooth", f(listOf(26 to " ")))
    }

    /** Trailers played lately come last, the longest ago first (#159). */
    @Test fun trailersNotPlayedLatelyComeFirst() {
        val got = com.glasslauncher.tv.ui.SaverPlayed.order(listOf("a", "b", "c", "d", "e"), listOf("d", "x", "a")) { it }
        assertEquals(setOf("b", "c", "e"), got.take(3).toSet()); assertEquals(listOf("d", "a"), got.drop(3))
    }

    /** The largest free piece and what fills the space, from /proc/self/maps (#162). */
    @Test fun addressSpaceIsRead() {
        val (n, s) = com.glasslauncher.tv.data.DeviceFacts.mapFacts(sequenceOf("00100000-00300000 rw-p 00000000 00:00 0          [anon:scudo:primary]", "00300000-00400000 r--p 00000000 fd:00 12 /system/lib/libc.so",
            "00c00000-00d00000 rw-s 00000000 00:01 9 /dev/mali0", "not a line", "01000000-01100000 rw-p 00000000 00:00 0"))
        assertEquals(4, n); assertTrue(s, s.startsWith("largest free piece 8 MB")); assertTrue(s, "scudo:primary 2" in s && "mali0 1" in s && "files 1" in s && "unnamed 1" in s)
    }

    /** SmartTube's account is a profile's own; a scene has no state of its own, a light has. */
    @Test fun profileTubeAccountAndOneShotCards() {
        val p = com.glasslauncher.tv.data.Profiles
        assertFalse(p.isDevice("tubeAccount")); assertFalse(p.seed(mapOf("tubeAccount" to "Me")).containsKey("tubeAccount")); assertTrue(p.isDevice("profileTell"))
        assertTrue(com.glasslauncher.tv.ui.haOneShot("scene.film")); assertFalse(com.glasslauncher.tv.ui.haOneShot("light.sofa"))
    }

    @Test fun alderProfileMappingBelongsToItsOwnProfileAndBackup() {
        val p = com.glasslauncher.tv.data.Profiles
        assertFalse(p.isDevice("alderProfileId"))
        assertFalse(p.seed(mapOf("alderProfileId" to "2", "theme" to "water")).containsKey("alderProfileId"))
        assertFalse(com.glasslauncher.tv.data.Backup.secret("glass_p2", "alderProfileId"))
        assertEquals("glass_p2", p.fileName("glass", 2, 1))
    }

    @Test fun alderProfileMappingStaysOnEachTvDuringPeerSync() {
        // Both incoming values and resets for absent main-TV values pass through groupOf.
        assertNull(com.glasslauncher.tv.data.PeerSync.groupOf("alderProfileId"))
    }

    @Test fun newIconKeepsTheOthersPlaces() {
        // "hid" is hidden, the input isn't known yet at the start: both keep their places, the new icon comes after the first that shows.
        assertEquals(listOf("hid", "a", "store:all", "input:HW1", "b", "c"), com.glasslauncher.tv.data.nearFront(listOf("hid", "a", "input:HW1", "b"), listOf("hid", "a", "b", "c"), "a", "store:all"))
        assertEquals(listOf("store:all"), com.glasslauncher.tv.data.nearFront(emptyList(), emptyList(), null, "store:all"))
    }

    @Test fun nuvioProfileGoesWithTheLink() {
        val n = com.glasslauncher.tv.data.NuvioLaunch
        assertEquals("nuvio-legacy://meta/series/tmdb:1396?profile=2", n.withProfile("nuvio-legacy://meta/series/tmdb:1396", 2))
        assertEquals("nuvio://meta?type=movie&id=tt0111161&profile=1", n.withProfile("nuvio://meta?type=movie&id=tt0111161", 1))
        assertTrue(n.isNuvio("casa.nuviofy.tv")); assertTrue(n.isNuvio("com.nuvio.app")); assertFalse(n.isNuvio("com.stremio.one")); assertFalse(n.isNuvio(null))
        assertFalse(com.glasslauncher.tv.data.Profiles.seed(mapOf("nuvioProfileId" to "2")).containsKey("nuvioProfileId"))
        assertNull(com.glasslauncher.tv.data.PeerSync.groupOf("nuvioProfileId"))
    }

    @Test fun alderDockWorksWithoutMappingAndConfiguredIdsKeepPickerFallback() {
        val launch = com.glasslauncher.tv.data.NuvioLaunch
        assertEquals(com.glasslauncher.tv.data.NuvioLaunch.AlderRequest(null, null, null), launch.alderRequest(" "))
        assertFalse(launch.alderRequest("").pick)
        val mapped = launch.alderRequest(" 2 ")
        assertEquals("2", mapped.profileId)
        assertTrue(mapped.pick)
        assertNull(mapped.id)
    }

    @Test fun alderTitlesRequireMappingAndKeepTypeAndId() {
        val launch = com.glasslauncher.tv.data.NuvioLaunch
        assertEquals(com.glasslauncher.tv.data.NuvioLaunch.AlderRequest("2", "movie", "tt0111161"), launch.alderRequest("2", "MOVIE", " tt0111161 "))
        assertEquals(com.glasslauncher.tv.data.NuvioLaunch.AlderRequest("2", "series", "tt0903747"), launch.alderRequest("2", "series", "tt0903747"))
        assertTrue(launch.alderRequest("2", "series", "tt0903747").pick)
        assertTrue(runCatching { launch.alderRequest("", "movie", "tt0111161") }.isFailure)
        for (profile in listOf("0", "-1", "not-a-number")) assertTrue(runCatching { launch.alderRequest(profile) }.isFailure)
        assertTrue(runCatching { launch.alderRequest("2", "movie", " ") }.isFailure)
    }

    @Test fun alderIsAnExplicitTarget() {
        val launch = com.glasslauncher.tv.data.NuvioLaunch
        assertEquals("dev.alder", launch.TARGETS["alder"])
        assertFalse("alder" in launch.automaticTargets())
        assertTrue("stremio" in launch.automaticTargets())
    }

    /** A profile's accounts are its own: no class may open the TV-wide file, and a backup without sign-ins leaves out every profile's. */
    @Test fun accountsBelongToAProfile() {
        val p = com.glasslauncher.tv.data.Profiles; val b = com.glasslauncher.tv.data.Backup
        assertEquals("glass_trakt", p.fileName("glass_trakt", 1, 1)); assertEquals("glass_trakt_p2", p.fileName("glass_trakt", 2, 1))
        val sources = java.io.File("src/main/java").walk().filter { it.extension == "kt" }.map { it.readText() }.toList()
        for (f in p.ACCOUNTS + "glass_sync") assertEquals(f, false, sources.any { it.contains("getSharedPreferences(\"$f\"") })
        assertEquals(true, b.secret("glass_trakt_p2", "refresh")); assertEquals(true, b.secret("glass_stremio", "authKey")); assertEquals(false, b.secret("glass_p2", "theme"))
    }

    /** A list is read to its end, and one that lost most of its titles at once isn't taken for a person's removals. */
    @Test fun listsAreReadWholeAndABadAnswerRemovesNothing() {
        val all = (1..620).toList()
        assertEquals(all, com.glasslauncher.tv.data.Trakt.allPages { n -> all.drop((n - 1) * 250).take(250) })
        assertEquals(true, runCatching { com.glasslauncher.tv.data.Trakt.allPages { n -> if (n == 2) error("HTTP 502") else all.take(250) } }.isFailure)
        val s = com.glasslauncher.tv.data.Sync; val ten = (1..10).map { "movie:tt$it" }.toSet()
        assertEquals(true, s.mostlyGone(ten, emptySet())); assertEquals(true, s.mostlyGone(ten, ten.take(4).toSet()))
        assertEquals(false, s.mostlyGone(ten, ten.take(5).toSet())); assertEquals(false, s.mostlyGone(setOf("movie:tt1"), emptySet()))
    }

    /** The photo screensaver: upright and square photos whole, anything as wide as a camera's own shape fills the screen. */
    @Test fun uprightPhotosAreShownWhole() {
        val f = { w: Int, h: Int, on: Boolean -> com.glasslauncher.tv.saver.showsWhole(w, h, on) }
        assertEquals(true, f(1080, 1920, true)); assertEquals(true, f(1000, 1000, true)); assertEquals(false, f(4000, 3000, true)); assertEquals(false, f(1080, 1920, false))
    }

    /** Arabic and Persian sentences stand in their reading order on pages laid out from the left; other writing is left alone. */
    @Test fun arabicIsDrawnAsItIsRead() {
        fun w(t: String, own: Boolean = false) = com.glasslauncher.tv.ui.written(t, own).replace('\u2067', '<').replace('\u2066', '[').replace('\u2069', ')')
        assertEquals("TMDB token · 2024", w("TMDB token · 2024"))
        assertEquals("<يتطلب رمز TMDB المميز.)", w("يتطلب رمز TMDB المميز."))
        // The parts of a line stay whole; a row's dot and a value's chevron or arrows stay at their edge.
        assertEquals(" · <<17 ديسمبر) · <موسم واحد) · [Crime))", w(" · 17 ديسمبر · موسم واحد · Crime"))
        assertEquals("<<Apple TV: تنفتح الصورة) · <تلاشي))", w("Apple TV: تنفتح الصورة · تلاشي"))
        assertEquals("  · <زر +)", w("  · زر +")); assertEquals("<الألمانية)  ›", w("الألمانية  ›")); assertEquals("◀ <الصوت) ▶", w("◀ الصوت ▶"))
        assertEquals("<سطر)\nline", w("سطر\nline"))
        assertEquals("<الإحساس [-15°))", w("الإحساس -15°")); assertEquals("15° · 20%", w("15° · 20%"))
        // A name in Latin letters with a word of Arabic stays a Latin name; a sentence of Glassio's that begins with one doesn't.
        assertEquals("[Blade Runner 2099 مترجم)", w("Blade Runner 2099 مترجم"))
        val was = com.glasslauncher.tv.data.I18n.lang
        try { com.glasslauncher.tv.data.I18n.lang = "ar"; assertEquals("<Nuvio وTrakt وSimkl)", w("Nuvio وTrakt وSimkl", own = true)) } finally { com.glasslauncher.tv.data.I18n.lang = was }
        // And an English one around an Arabic name stays an English one.
        assertEquals("[Remove “باب الحارة”?)", w("Remove “باب الحارة”?", own = true)); assertEquals("<شاهد VIP)", w("شاهد VIP", own = true))
    }

    /** The accounts' sync: what the person took out of Nuvio or Glassio goes from every list, and nothing else does. */
    @Test fun syncTakesOutOnlyWhatThePersonTookOut() {
        fun ids(s: String) = s.split(' ').filter { it.isNotBlank() }.map { "tt$it" }.toSet()
        fun nuvio(before: String?, now: String) = com.glasslauncher.tv.data.Sync.Side(before?.let { ids(it) }, ids(now), own = true)
        fun trakt(before: String?, now: String, left: String = "") = com.glasslauncher.tv.data.Sync.Side(before?.let { ids(it) }, ids(now), own = false, left = ids(left))
        fun plan(n: com.glasslauncher.tv.data.Sync.Side, t: com.glasslauncher.tv.data.Sync.Side, gone: String = "") = com.glasslauncher.tv.data.Sync.plan(listOf(n, t), ids(gone))
        // The first sync only puts the lists together.
        plan(nuvio(null, "1 2"), trakt(null, "2 3")).let { assertEquals(listOf(ids("3"), ids("1")), it.add); assertEquals(listOf(ids(""), ids("")), it.remove) }
        // Watched: Trakt lets go of it by itself. It stays in Nuvio, and isn't put back on Trakt, then or later.
        plan(nuvio("1 2", "1 2"), trakt("1 2", "1")).let { assertEquals(listOf(ids(""), ids("")), it.remove); assertEquals(listOf(ids(""), ids("")), it.add); assertEquals(ids("2"), it.left[1]); assertEquals(ids(""), it.gone) }
        plan(nuvio("1 2", "1 2"), trakt("1", "1", left = "2")).let { assertEquals(ids(""), it.add[1]); assertEquals(ids("2"), it.left[1]) }
        // Taken out of Nuvio by the person: out of Trakt too; tried again when that failed, and not brought back meanwhile.
        plan(nuvio("1 2", "1"), trakt("1 2", "1 2")).let { assertEquals(ids("2"), it.remove[1]); assertEquals(ids(""), it.add[0]); assertEquals(ids("2"), it.gone) }
        plan(nuvio("1", "1"), trakt("1 2", "1 2"), gone = "2").let { assertEquals(ids("2"), it.remove[1]); assertEquals(ids(""), it.add[0]) }
        // Saved again, in either: back in both, also one that had once left Trakt by itself.
        plan(nuvio("1", "1"), trakt("1", "1 2"), gone = "2").let { assertEquals(ids("2"), it.add[0]); assertEquals(ids(""), it.gone) }
        assertEquals(ids(""), plan(nuvio("1 2", "1"), trakt("1", "1", left = "2")).left[1])
        assertEquals(ids("2"), plan(nuvio("1", "1 2"), trakt("1", "1"), gone = "2").add[1])
        // One that left Trakt's list, or Simkl's as far as it can be seen, is asked for there when it is taken out.
        assertEquals(ids("2"), plan(nuvio("1 2", "1"), trakt("1", "1", left = "2")).remove[1])
        // Most of Nuvio's list gone (Sync.odd): what left it isn't put back there, nor taken out of the others.
        plan(com.glasslauncher.tv.data.Sync.Side(ids("1"), ids("1"), own = true, left = ids("2 3")), trakt("1 2 3", "1 2 3"))
            .let { assertEquals(listOf(ids(""), ids("")), it.add); assertEquals(listOf(ids(""), ids("")), it.remove); assertEquals(ids("2 3"), it.left[0]) }
        // An account signed in just now is never emptied by what was taken out before.
        plan(nuvio("1 2", "1"), trakt(null, "1 2")).let { assertEquals(listOf(ids(""), ids("")), it.remove) }
        // Only titles the others can know are sent.
        assertEquals(ids(""), com.glasslauncher.tv.data.Sync.plan(listOf(com.glasslauncher.tv.data.Sync.Side(null, setOf("kitsu:7"), true), trakt(null, "")), emptySet()).add[1])
    }

    /** Simkl's list: what can be taken out of "plan to watch", what has to be moved, and what stays for its rating. */
    @Test fun simklRows() {
        fun row(kind: String, imdb: String, list: String, rating: String = "null", seen: String = "null", of: String = "0/10", more: String = "") =
            """{"status":"$list","user_rating":$rating,"last_watched_at":$seen,"watched_episodes_count":${of.substringBefore('/')},"total_episodes_count":${of.substringAfter('/')},$more"$kind":{"title":"T","poster":null,"ids":{"simkl":7,"imdb":"$imdb"}}}"""
        val s = com.glasslauncher.tv.data.Simkl
        assertEquals(0, s.rowsIn("null").size); assertEquals(0, s.rowsIn("{}").size)
        val l = s.rowsIn("""{"movies":[${row("movie", "tt1", "plantowatch")},${row("movie", "tt2", "completed", "8")},${row("movie", "tt3", "completed")},${row("movie", "tt4", "plantowatch", "10")}],
            "shows":[${row("show", "tt5", "plantowatch", "9", "\"2026-05-15T00:13:09Z\"", "4/10")},${row("show", "tt6", "plantowatch", seen = "\"2026-05-15T00:13:09Z\"", of = "10/10")}],
            "anime":[${row("show", "", "plantowatch", more = "\"anime_type\":\"movie\",")}]}""")
        assertEquals(listOf("tt1", "tt2", "tt4", "tt5", "tt6", ""), l.map { it.imdb })
        assertEquals(listOf(false, false, true, false, false, false), l.map { it.stays })
        assertEquals(listOf("", "", "", "2026-05-15T00:13:09Z", "2026-05-15T00:13:09Z", ""), l.map { it.seen })
        assertEquals(listOf(false, true), l.subList(3, 5).map { it.whole })
        assertEquals("shows" to "movie", l.last().let { it.kind to it.type }); assertEquals("", l[0].poster)
    }

    /** A long list read page by page: whole, also when a title goes from it in between. */
    @Test fun pagesThatMove() {
        val n = com.glasslauncher.tv.data.NuvioAccount
        val list = (1..1200).map { "$it" }.toMutableList(); var asked = 0
        fun read(between: (Int) -> Unit = {}) = n.overlapped(500, { it: String -> it }) { offset -> asked++; list.drop(offset).take(500).also { between(asked) } }
        assertEquals(list, read()); assertEquals(3, asked)
        for (size in listOf(0, 1, 499, 500, 501, 998, 999, 1000)) assertEquals(size, n.overlapped(500, { it: String -> it }) { list.take(size).drop(it).take(500) }.size)
        // (The first title goes after the first page: without the check "501" was in neither page.)
        asked = 0; val got = read { if (it == 1) list.removeAt(0) }
        assertEquals(true, got.containsAll(list)); assertEquals(6, asked)
    }

    @Test fun atWakeAskOrGoToTheAutomaticProfile() {
        val p = com.glasslauncher.tv.data.Profiles
        // One profile, or not signed in: nothing to choose.
        assertEquals(0, p.onWake("ask", 1, 1, listOf(1), true))
        assertEquals(0, p.onWake("ask", 1, 1, listOf(1, 2), false))
        assertEquals(-1, p.onWake("ask", 1, 1, listOf(1, 2), true))
        // Automatic: stays when already there, goes back to it from another, never to one that is gone.
        assertEquals(0, p.onWake("auto", 1, 1, listOf(1, 2), true))
        assertEquals(1, p.onWake("auto", 2, 1, listOf(1, 2), true))
        assertEquals(0, p.onWake("auto", 2, 3, listOf(1, 2), true))
    }

    @Test fun titleLinks() {
        val l = com.glasslauncher.tv.data.PlatformLinks
        assertEquals("https://www.netflix.com/title/81446288", l.fromOffer("https://www.netflix.com/title/81446288", "", "FROM")!!.url)
        // An Apple TV show: the web link is an episode, the show's id comes from the TV link.
        val show = l.fromOffer("https://tv.apple.com/us/episode/good-news-about-hell/umc.cmc.s80mx1ic96pu6ewupz8pfasf?at=1",
            "intent://tv.apple.com/us/episode/x/umc.cmc.s80mx1ic96pu6ewupz8pfasf?showId=umc.cmc.1srk2goyh2q2zdxcx605w8vtx&playableId=tvs.sbd.4000", "Severance")!!
        assertEquals(l.APPLE, show.pkg)
        assertEquals("https://tv.apple.com/us/show/severance/umc.cmc.1srk2goyh2q2zdxcx605w8vtx", show.url)
        assertEquals("https://tv.apple.com/us/movie/the-gorge/umc.cmc.abc123", l.fromOffer("https://tv.apple.com/us/movie/the-gorge/umc.cmc.abc123?at=1", "", "The Gorge")!!.url)
        // An episode with no show id is not a title's page.
        assertEquals(null, l.fromOffer("https://tv.apple.com/us/episode/x/umc.cmc.abc", "", "X"))
        assertEquals("https://watch.amazon.com/detail?gti=amzn1.dv.gti.92c7e5ed-9cf4", l.fromOffer("https://watch.amazon.com/detail?gti=amzn1.dv.gti.92c7e5ed-9cf4", "", "X")!!.url)
        assertEquals(l.DISNEY, l.fromOffer("https://www.disneyplus.com/browse/entity-8744ec55-8d14", "", "X")!!.pkg)
        // A shop is not a place to watch.
        assertEquals(null, l.fromOffer("https://www.amazon.com/dp/B0DK99V19R?tag=x", "", "X"))
        assertEquals("ant-man-and-the-wasp-quantumania", l.slug("Ant-Man and the Wasp: Quantumania"))
        // The app the title is listed on first, then the usual order; never an app that isn't installed.
        val found = listOf(l.netflix("1"), l.primeAsin("B0"), l.apple("umc.cmc.a", true, "A"))
        assertEquals(l.PRIME, l.pick(found, setOf(l.NETFLIX, l.PRIME), l.PRIME)!!.pkg)
        assertEquals(l.NETFLIX, l.pick(found, setOf(l.NETFLIX, l.PRIME), l.DISNEY)!!.pkg)
        assertEquals(l.APPLE, l.pick(found, setOf(l.APPLE), null)!!.pkg)
        assertEquals(null, l.pick(found, setOf(l.DISNEY), null))
    }

    @Test fun watchCountry() {
        val r = com.glasslauncher.tv.data.Region
        assertEquals("IQ", r.pick("iq", "US"))       // chosen in Settings
        assertEquals("DE", r.pick("", "de"))         // the TV's own
        assertEquals("US", r.pick("", ""))           // a TV with no country
        assertEquals("US", r.pick("", "419"))        // a region that isn't a country (es-419)
        assertEquals("GB", r.pick("x", "GB"))
        // An Apple TV link keeps the storefront the title was found in.
        val l = com.glasslauncher.tv.data.PlatformLinks
        assertEquals("https://tv.apple.com/gb/movie/the-gorge/umc.cmc.abc123", l.fromOffer("https://tv.apple.com/gb/movie/the-gorge/umc.cmc.abc123", "", "The Gorge")!!.url)
        assertEquals("https://tv.apple.com/us/show/x/umc.cmc.a", l.apple("umc.cmc.a", false, "X", "nonsense").url)
    }

    @Test fun platformRows() {
        val p = com.glasslauncher.tv.data.PlatformRows
        val l = com.glasslauncher.tv.data.PlatformLinks
        assertEquals(listOf("netflix", "apple"), p.wanted(p.AUTO) { it == l.NETFLIX || it == l.APPLE }.map { it.key })
        assertEquals(emptyList<String>(), p.wanted(p.OFF) { true }.map { it.key })
        // Chosen ones show whether or not their app is installed, in the usual order.
        assertEquals(listOf("prime", "shahid"), p.wanted("shahid, prime") { false }.map { it.key })
        assertEquals(p.SERVICES.size, p.SERVICES.map { it.key }.toSet().size)
        // A service's numbers come from the country's own list; one sold inside another service isn't it.
        val all = mapOf(8 to "Netflix", 1796 to "Netflix Standard with Ads", 119 to "Amazon Prime Video", 582 to "Paramount+ Amazon Channel",
            531 to "Paramount Plus", 2 to "Apple TV Store", 350 to "Apple TV", 1899 to "Max", 1825 to "Max Amazon Channel", 9999 to "Maxdome")
        fun ids(k: String) = p.idsIn(p.SERVICES.first { it.key == k }, all)
        assertEquals(listOf(8, 1796), ids("netflix"))
        assertEquals(listOf(119), ids("prime"))
        assertEquals(listOf(350), ids("apple"))    // the shop ("Apple TV Store") is not the service
        assertEquals(listOf(531), ids("paramount"))
        assertEquals(listOf(1899), ids("max"))
        assertEquals(listOf(337), ids("disney"))   // not in the list: its usual number
        fun item(k: String) = com.glasslauncher.tv.data.HeroItem(k, k, "movie", k, "", "", "", "", "", "", emptyList(), "")
        assertEquals(listOf("s1", "m1", "s2", "m2", "m3"), p.mix(listOf(item("m1"), item("m2"), item("m3")), listOf(item("s1"), item("s2")), 5).map { it.key })
        assertEquals(listOf("a", "b"), p.mix(listOf(item("a"), item("b")), listOf(item("a")), 9).map { it.key })
    }

    @Test fun menuGreeting() {
        fun g(icon: String, hello: String, name: String) = com.glasslauncher.tv.ui.menuGreeting(icon, hello, name)
        assertEquals("Hello, mohammad" to true, g("sliders", "Hello, {n}", "mohammad"))
        // The button already says Hello: the name finishes it.
        assertEquals("mohammad" to true, g("hello", "Hello, {n}", " mohammad "))
        assertEquals("Sara" to true, g("helloScript", "Hello, {n}", "Sara"))
        // The button is the profile's picture: it isn't shown a second time.
        assertEquals("Hello, mohammad" to false, g("picture", "Hello, {n}", "mohammad"))
    }

    /** The short theme code: what goes in comes out, typed loosely too; a wrong character is no code at all. */
    /** A video's copies for the glass (#173): slower only when it keeps losing frames, and as before when they weren't the cause. */
    @Test fun copyPace() {
        val p = com.glasslauncher.tv.ui.CopyPace()
        fun twice(shown: Int, lost: Int) { p.window(shown, lost); p.window(shown, lost) }
        twice(75, 3); assertEquals(0, p.step)
        p.window(40, 30); p.window(75, 0); p.window(40, 30); assertEquals(0, p.step) // busy moments
        twice(5, 5); assertEquals(0, p.step) // too few frames to tell
        twice(30, 45); assertEquals(200L, p.wait)
        twice(40, 30); assertTrue(p.last)
        twice(75, 0); assertTrue(p.last)
        twice(30, 45); assertEquals(0, p.step) // lost without copies too
        twice(30, 45); assertEquals(0, p.step)
    }

    @Test fun shortThemeCode() {
        val T = com.glasslauncher.tv.data.ThemeCode
        val look = mapOf<String, Any>("theme" to "water", "skinColor" to "gold", "skinAlpha" to 0.15f, "skinPlain" to false, "dockTiles" to true, "tilesShape" to "wide",
            "tilesSide" to -120, "tilesUp" to 30, "bgClockOffset" to -0.1f, "islandScale" to 0.7f, "iconPack" to "com.example.pack", "focusLook" to "rimIcon", "cornerRadius" to 14)
        val code = T.encodeShort(look)
        assertTrue(code, code.startsWith("GL2-") && code.length < 110)
        val back = T.decodeShort(code)!!
        assertEquals(look.keys, back.keys)
        look.forEach { (k, v) -> if (v is Float) assertEquals(k, v, back[k] as Float, 0.006f) else assertEquals(k, v, back[k]) }
        // Typed by hand: small letters, no dashes, O for 0 and L for 1.
        val loose = code.lowercase().replace("-", " ").replace('0', 'o').replace('1', 'l')
        assertEquals(back, T.decodeShort(loose))
        // One character changed: refused.
        val i = code.length - 3; val wrong = code.substring(0, i) + (if (code[i] == 'A') 'B' else 'A') + code.substring(i + 1)
        assertNull(T.decodeShort(wrong))
        assertNull(T.decodeShort("GL2-"))
        // A text longer than its length byte allows is left out, the rest of the look still comes through.
        val long = T.decodeShort(T.encodeShort(mapOf("theme" to "water", "iconPack" to "x".repeat(300))))!!
        assertEquals(mapOf<String, Any>("theme" to "water"), long)
        // The tables only grow at their ends: these places are in codes people already hold.
        assertEquals("theme", T.TABLE[0]); assertEquals("skinColor", T.TABLE[13]); assertEquals("", T.WORDS[0]); assertEquals("gold", T.WORDS[48])
        assertEquals(T.TABLE.size, T.TABLE.toSet().size); assertEquals(T.WORDS.size, T.WORDS.toSet().size)
    }

    @Test fun reportScrubbing() {
        val r = com.glasslauncher.tv.data.Report
        fun gone(private: String, text: String) { val out = r.scrub(text); assertTrue("\"$private\" is still in: $out", !out.contains(private)) }
        // Camera links whole: address, port, path, name and password.
        gone("s3cret", "Camera rtsp://admin:s3cret@198.51.100.50:554/stream1 failed")
        gone("198.51.100.50", "Camera rtsp://admin:s3cret@198.51.100.50:554/stream1 failed")
        gone("stream1", "Camera rtsps://198.51.100.50/stream1 failed")
        // A name and password in any link.
        gone("hunter2", "GET https://bob:hunter2@example.com/x")
        gone("bob", "GET https://bob:hunter2@example.com/x")
        // Addresses: the home network's, a public one, IPv6, with a port.
        for (a in listOf("203.0.113.12", "10.20.30.40", "172.16.4.9", "8.8.4.4", "100.64.1.2"))  gone(a, "Sync with $a:8765 failed")
        gone("fe80::1c2d:3eff:fe4a:5b6c", "bound to fe80::1c2d:3eff:fe4a:5b6c%wlan0")
        gone("2001:db8:85a3:0:0:8a2e:370:7334", "peer 2001:db8:85a3:0:0:8a2e:370:7334 gone")
        gone("livingroom-tv", "Hue bridge at livingroom-tv.local")
        // Hardware addresses.
        gone("AA:BB:CC:11:22:33", "Bluetooth AA:BB:CC:11:22:33 disconnected")
        gone("aa-bb-cc-11-22-33", "wlan0 aa-bb-cc-11-22-33")
        // Emails.
        gone("someone.name+tv@example.com", "Nuvio account connected (someone.name+tv@example.com)")
        // Tokens and keys, however they are written.
        gone("eyJ0eXAiOiJKV1QifQ.eyJzdWIiOiIxMjM0NTY3ODkwIn0.abcDEF123_-xyz", "auth failed for eyJ0eXAiOiJKV1QifQ.eyJzdWIiOiIxMjM0NTY3ODkwIn0.abcDEF123_-xyz")
        gone("abc123def", "Authorization: Bearer abc123def456")
        gone("tok_9f8e7d", "nuvioToken=tok_9f8e7d")
        gone("p4ss", "{\"password\": \"p4ss w0rd\", \"x\": 1}")
        gone("0123", "lockCode=0123")
        gone("sk_live_1", "api_key: sk_live_1")
        gone("abcdef0123456789abcdef0123456789", "tmdb abcdef0123456789abcdef0123456789 refused")
        gone("tok_0123456789abcdefghijABCDEFGHIJ012345", "git said tok_0123456789abcdefghijABCDEFGHIJ012345")
        // The network's name.
        gone("MyHomeWifi", "connected, SSID=\"MyHomeWifi\" rssi -50")
        gone("MyHomeWifi", "ssid: MyHomeWifi")
        // A person's folder.
        gone("alex", "/Users/alex/work/x.kt and /home/alex/x")
        // What a report is for stays readable.
        val keep = "11-19 17:40:12 W Title link from JustWatch: IllegalStateException: HTTP 503 at com.glasslauncher.tv.data.PlatformLinks.find(PlatformLinks.kt:120)"
        assertEquals(keep, r.scrub(keep))
        assertEquals("theme=water_still  dockStyle=strip  versionCode=68  memTier=2", r.scrub("theme=water_still  dockStyle=strip  versionCode=68  memTier=2"))
        assertEquals("Glassio 4.0.0-beta1 (68)", r.scrub("Glassio 4.0.0-beta1 (68)"))
        // Scrubbing what is already scrubbed changes nothing.
        val once = r.scrub("rtsp://a:b@10.0.0.2/x token=abc mail me@x.io")
        assertEquals(once, r.scrub(once))
    }

    @Test fun reportCrashSignature() {
        val r = com.glasslauncher.tv.data.Report
        val a = "2026-11-19 10:00\njava.lang.IllegalStateException: no item 7\n\tat kotlin.collections.X.get(X.kt:1)\n\tat com.glasslauncher.tv.ui.HeroKt.HeroSection(Hero.kt:320)\n"
        val b = "2026-11-20 22:15\njava.lang.IllegalStateException: no item 12\n\tat kotlin.collections.X.get(X.kt:1)\n\tat com.glasslauncher.tv.ui.HeroKt.HeroSection(Hero.kt:331)\n"
        val c = "2026-11-20 22:15\njava.lang.NullPointerException: x\n\tat com.glasslauncher.tv.ui.HeroKt.HeroSection(Hero.kt:331)\n"
        // The same crash on another day, with another message and line: one signature. Another exception: another one.
        assertEquals(r.signatureOf(a), r.signatureOf(b))
        assertTrue(r.signatureOf(a) != r.signatureOf(c))
        assertEquals(12, r.signatureOf(a).length)
        assertEquals("", r.signatureOf(""))
        // The phone's link: a new issue with the short summary, small enough for a QR code, never the log.
        val d = com.glasslauncher.tv.data.Report.Data("The dock froze\nafter the screensaver", "4.0.0-beta1 (68)", "Google Streamer", "Android 14", "profile 1 of 2", "theme=x", "LOGLINE", a, r.signatureOf(a))
        val link = r.issueLink(d)
        assertTrue(link.startsWith("https://github.com/mohammadmrh12/glassio/issues/new?labels=bug&title=The+dock+froze&body="))
        assertTrue(!link.contains("LOGLINE") && link.length < 900)
    }

    @Test fun appCatalogs() {
        val a = com.glasslauncher.tv.data.AppCatalogs
        val l = com.glasslauncher.tv.data.PlatformLinks
        fun c(name: String) = com.glasslauncher.tv.data.CatalogRef("https://x/manifest.json", "Catalogs", "movie", name.lowercase().replace(' ', '_'), name)
        val all = listOf(c("Netflix Movies"), c("Netflix Series"), c("Apple TV+ Series"), c("Popular"), c("Prime Video Movies"), c("Maximum Action"), c("Internetflixers"))
        // A catalog named after a service is its app's; a word that only contains the name is not.
        assertEquals(listOf("Netflix Movies", "Netflix Series"), a.suggested(all, l.NETFLIX).map { k -> all.first { it.key == k }.name })
        assertEquals(listOf("Apple TV+ Series"), a.suggested(all, l.APPLE).map { k -> all.first { it.key == k }.name })
        assertEquals(listOf("Prime Video Movies"), a.suggested(all, l.PRIME).map { k -> all.first { it.key == k }.name })
        assertEquals(emptyList<String>(), a.suggested(all, "com.wbd.stream"))
        assertEquals(emptyList<String>(), a.suggested(all, "some.other.app"))
        // Chosen by hand: exactly that, also when it is nothing; never chosen: null (the suggested ones are used).
        assertEquals(null, a.chosen(emptyList(), l.NETFLIX))
        val one = a.withChosen(emptyList(), l.NETFLIX, listOf("k1", "k2"))
        assertEquals(listOf("k1", "k2"), a.chosen(one, l.NETFLIX))
        assertEquals(null, a.chosen(one, l.APPLE))
        val none = a.withChosen(one, l.NETFLIX, emptyList())
        assertEquals(emptyList<String>(), a.chosen(none, l.NETFLIX))
        assertEquals(listOf("k9"), a.chosen(a.withChosen(none, l.APPLE, listOf("k9")), l.APPLE))
        // What stands in the carousel's place: rows stay unless catalogs are asked for; nothing changes without either.
        assertEquals(a.ROWS, a.effective("", true, true))
        assertEquals(a.CATALOGS, a.effective("", false, true))
        assertEquals(a.NONE, a.effective("", false, false))
        assertEquals(a.CATALOGS, a.effective(a.CATALOGS, true, true))
        assertEquals(a.ROWS, a.effective(a.CATALOGS, true, false))
        assertEquals(a.NONE, a.effective(a.NONE, true, true))
        assertEquals(a.CATALOGS, a.effective(a.ROWS, false, true))
    }

    @Test fun appContinueWatching() {
        val a = com.glasslauncher.tv.data.AppCatalogs
        val l = com.glasslauncher.tv.data.PlatformLinks
        fun item(k: String) = com.glasslauncher.tv.data.HeroItem(k, k, "movie", k, "", "", "", "", "", "", emptyList(), "")
        val nuvio = "com.nuvio.tv"
        val cw = listOf(item("onNetflix"), item("onApple"), item("unknown"), item("appleWatchedInNuvio"), item("onNetflix2"), item("onlyWatchedInNuvio"),
            item("oddServiceInNuvio"), item("hboWatchedInNuvio"), item("hboNowhere"))
        val platform = mapOf("onNetflix" to "Netflix", "onApple" to "Apple TV", "appleWatchedInNuvio" to "Apple TV", "onNetflix2" to "Netflix",
            "oddServiceInNuvio" to "Some Unknown Service", "hboWatchedInNuvio" to "HBO", "hboNowhere" to "HBO")
        val watched = mapOf("onNetflix" to nuvio, "appleWatchedInNuvio" to nuvio, "onlyWatchedInNuvio" to nuvio, "oddServiceInNuvio" to nuvio, "hboWatchedInNuvio" to nuvio)
        // On this TV: Netflix, Apple TV and Nuvio. No HBO app.
        val here = setOf(l.NETFLIX, l.APPLE, nuvio)
        fun of(pkg: String) = a.continueFor(pkg, cw, { platform[it.key].orEmpty() }, { watched[it.key] }, { it in here }).map { it.key }
        // The service a title is on comes before where it was watched; Continue Watching's own order is kept.
        assertEquals(listOf("onNetflix", "onNetflix2"), of(l.NETFLIX))
        assertEquals(listOf("onApple", "appleWatchedInNuvio"), of(l.APPLE))
        // Where it was watched counts when no service is known for it, or the service's app isn't on this TV.
        assertEquals(listOf("onlyWatchedInNuvio", "oddServiceInNuvio", "hboWatchedInNuvio"), of(nuvio))
        assertEquals(l.NETFLIX, a.appOf(nuvio, "Netflix") { true })
        assertEquals(nuvio, a.appOf(nuvio, "Netflix") { false })
        assertEquals(nuvio, a.appOf(nuvio, "") { true })
        // A title no app is known for is in no app's carousel.
        assertEquals(emptyList<String>(), of(l.PRIME))
        assertEquals(null, a.appOf(null, "") { true })
        assertEquals(null, a.appOf(null, "Some Unknown Service") { true })
        assertEquals(l.NETFLIX, a.appOf(null, "Netflix") { true })
        assertEquals(null, a.appOf(null, "HBO") { false })
    }

    @Test fun trailerScreensaverFallsBackToPosters() {
        fun f(p: Boolean, n: Boolean, t: Boolean, o: Boolean) = com.glasslauncher.tv.ui.saverShowsPosters(p, n, t, o)
        // A trailer playing: the trailer, whatever else is true.
        assertEquals(false, f(true, true, true, false))
        // Nothing to play: no titles, none of them with a trailer, or no internet: the posters.
        assertEquals(true, f(false, false, true, true))
        assertEquals(true, f(false, true, false, true))
        assertEquals(true, f(false, false, false, false))
        // Still looking for the first one: neither (the title's picture shows meanwhile).
        assertEquals(false, f(false, false, false, true))
    }

    /** The section Settings was left on before the sections were reordered opens the section that holds it now. */
    @Test fun lastSectionFollowsTheNewOrder() {
        val o = com.glasslauncher.tv.ui.CATEGORY_ORDER
        assertEquals(11, o.size)
        assertEquals("About", o.last())
        fun now(old: Int) = o[com.glasslauncher.tv.ui.sectionAfterReorder(old)]
        assertEquals("Accounts & profiles", now(0))               // Connections
        assertEquals("Continue Watching & Library", now(3))       // Library
        assertEquals("Music & app rows", now(6))                  // Channels
        assertEquals("Look, menu & widgets", now(7))                       // Menu & themes
        assertEquals("Background & screensaver", now(10))         // Screensaver
        assertEquals("Smart home", now(12))                       // Hue lights
        assertEquals("System", now(16))                           // Sync
        assertEquals("About", now(18))
        assertEquals("Accounts & profiles", now(40))              // not a section: the first one
        // Every new section name has its Arabic.
        I18n.lang = "ar"
        o.forEach { assertNotEquals(it, I18n.tr(it)) }
    }

    /** The search reads a source's quality and size from the words an add-on writes, whatever its style. */
    @Test fun searchReadsQualityAndSize() {
        val S = com.glasslauncher.tv.data.Search
        assertEquals(2160, S.qualityOf("Torrentio\n4k HDR"))
        assertEquals(2160, S.qualityOf("Some.Film.2160p.WEB-DL.x265"))
        assertEquals(1080, S.qualityOf("[TB+] Film 1080p BluRay"))
        assertEquals(1080, S.qualityOf("Film.1080p.UHD.BluRay.x265"))     // made from a 4K disc, not 4K
        assertEquals(720, S.qualityOf("Film.720p.HDTV"))
        assertEquals(0, S.qualityOf("Film HDRip"))
        assertEquals(0, S.qualityOf("x1080px"))                    // inside another word: not a quality
        assertEquals(2254857830L, S.sizeOf("👤 12 💾 2.1 GB ⚙️ site"))
        assertEquals(734003200L, S.sizeOf("700 MB"))
        assertEquals(1610612736L, S.sizeOf("1,5 GiB"))
        assertEquals(0L, S.sizeOf("no size here"))
        assertEquals("2.1 GB", S.sizeText(2254857830L))
        assertEquals("700 MB", S.sizeText(734003200L))
        // Films and series in turn, the longer list's rest at the end.
        assertEquals(listOf("a", "x", "b", "y", "c"), S.mix(listOf("a", "b", "c"), listOf("x", "y")))
    }

    /** Every language has its file of the screens' words, whole: one translation a line, none empty, no word twice. */
    @Test fun languageFilesAreWhole() {
        val dir = java.io.File("src/main/assets/i18n")
        for (code in I18n.LANGS.keys - "en") {
            val f = java.io.File(dir, "$code.tsv")
            assertTrue("$code.tsv is missing", f.exists())
            val lines = f.readLines().filter { it.isNotBlank() }
            assertTrue("$code.tsv has only ${lines.size} lines", lines.size > 1400)
            lines.forEach { l -> assertEquals("$code: one tab a line: $l", 1, l.count { it == '\t' }); assertTrue("$code: empty side: $l", l.substringBefore('\t').isNotBlank() && l.substringAfter('\t').isNotBlank()) }
            assertEquals("$code: a word twice", lines.size, I18n.parse(lines.asSequence()).size)
        }
        // A line break is written as \n in the file and read back as one.
        assertEquals(mapOf("a\nb" to "c\nd"), I18n.parse(sequenceOf("a\\nb\tc\\nd")))
    }

    /** The Wi-Fi widget's code for guests: the text a phone's camera reads, its marks escaped. */
    @Test fun wifiGuestCode() {
        val W = com.glasslauncher.tv.data.WifiQr
        assertEquals("WIFI:T:WPA;S:Home;P:secret123;;", W.text("Home", "secret123", "WPA"))
        assertEquals("WIFI:T:WEP;S:Home;P:abcde;;", W.text("Home", "abcde", "WEP"))
        assertEquals("WIFI:T:nopass;S:Cafe;;", W.text("Cafe", "", "nopass"))
        assertEquals("WIFI:T:WPA;S:My\\;Net\\:5G;P:a\\\\b\\\"c\\,d;;", W.text("My;Net:5G", "a\\b\"c,d", "WPA"))
        assertEquals(null, W.text("", "secret123", "WPA"))
        assertEquals(null, W.text("Home", "", "WPA"))
    }

    /** OK, the arrows, Back and Home are never raw buttons (#137: OK was learnt as one). */
    @Test fun navigationKeysAreNeverRawButtons() {
        val R = com.glasslauncher.tv.data.RawKeys
        assertTrue(R.isNav(0x0C0041)); assertTrue(R.isNav(0x0C0224)); assertTrue(R.isNav(0x0C0223)); assertTrue(R.isNav(0x070028))
        assertTrue(R.isNav(0x123456, "KEY_SELECT")); assertTrue(R.isNav(0x123456, "KEY_UP"))
        assertFalse(R.isNav(0x0C0078)); assertFalse(R.isNav(0x0C0078, "KEY_UNKNOWN")); assertFalse(R.isNav(0x070045, "KEY_F12"))
        assertEquals("KEY_SELECT", R.keyNameOf("[    5647.483788] /dev/input/event5: EV_KEY       KEY_SELECT           DOWN"))
        assertEquals("KEY_UNKNOWN", R.keyNameOf("/dev/input/event5: EV_KEY       KEY_UNKNOWN          UP  "))
    }

    /** A profile's PIN as it is kept (salted, hashed), and the wait after wrong tries. */
    @Test fun profilePin() {
        val P = com.glasslauncher.tv.data.ProfilePin
        val salt = ByteArray(16) { (it * 7 + 3).toByte() }
        val kept = P.kept("4821", salt)
        assertTrue(P.matches(kept, "4821"))
        assertTrue(!P.matches(kept, "4822"))
        assertTrue(!P.matches(kept, ""))
        // The digits themselves are nowhere in what is kept.
        assertTrue(!kept.contains("4821"))
        // Another salt: another value for the same PIN.
        assertTrue(kept != P.kept("4821", ByteArray(16) { it.toByte() }))
        // Broken or empty values never match.
        assertTrue(!P.matches("", "4821")); assertTrue(!P.matches("zz:zz", "4821")); assertTrue(!P.matches(":", "4821"))
        // Four wrong tries cost nothing; then 30 s, 1, 2 and 5 minutes.
        assertEquals(listOf(0, 0, 30, 60, 120, 300, 300), listOf(1, 4, 5, 6, 7, 8, 20).map { P.waitAfter(it) })
    }

    /** Lyrics: reading LRC, where the song is among the lines, the words lit, and the names tried for a video's title. */
    @Test fun lyrics() {
        val L = com.glasslauncher.tv.data.Lyrics
        val lines = L.parse("[00:33.03] first line\n[00:39.48]second\n[01:02.5]\n[ar: someone]\nno stamp\n[00:10.00][01:10.00] twice")
        assertEquals(listOf(10_000L, 33_030L, 39_480L, 62_500L, 70_000L), lines.map { it.at })
        assertEquals(listOf("twice", "first line", "second", "", "twice"), lines.map { it.text })
        // Before the first line; inside one; a line lasts until the next starts, 9 s at most.
        assertEquals(-1, L.at(lines, 5_000).first)
        assertEquals(1, L.at(lines, 34_000).first)
        assertEquals(1f, L.at(lines, 60_000).second)           // "second" ran out long before the pause at 62.5 s
        assertEquals(4, L.at(lines, 500_000).first)
        // Words light in turn by their length; all of them a little before the line ends.
        val w = listOf("one", "elephant", "is")
        assertEquals(0, L.wordsSung(w, 0f)); assertEquals(1, L.wordsSung(w, 0.1f)); assertEquals(3, L.wordsSung(w, 0.9f))
        assertEquals(0, L.wordsSung(emptyList(), 0.5f))
        // A video's title: as it is, without the brackets, then split at the dash both ways.
        assertEquals(listOf("Ludovico Einaudi - Experience (Official Video)" to "Chan", "Ludovico Einaudi - Experience" to "Chan", "Experience" to "Ludovico Einaudi", "Ludovico Einaudi" to "Experience"),
            L.candidates("Ludovico Einaudi - Experience (Official Video)", "Chan"))
        assertEquals(listOf("Time" to "Hans Zimmer"), L.candidates("Time", "Hans Zimmer - Topic"))
        // Plain words: spread over the song, in order.
        val sp = L.spread("a\n\nb\nc", 100_000)
        assertEquals(3, sp.size); assertTrue(sp[0].at < sp[1].at && sp[1].at < sp[2].at && sp[2].at < 100_000)
    }

    /**
     * LRCLIB's entries are written by people: one with the very times of an entry of a clearly other length is that
     * recording's lines under a wrong length. Tame Impala's "Loser": the album 223 s (singing at 0:12.56), the video
     * 268 s with 45 s before the singing; three entries of 268 s carry the album's times, one its own (0:57.86).
     */
    /** Synopses and subtitles in the TV's own language until one is chosen (they were Arabic for everyone). */
    @Test fun wordsFromOutsideFollowTheTv() {
        val all = com.glasslauncher.tv.data.TMDB_LANGS.keys; val subs = com.glasslauncher.tv.data.TrailerSubs.LANGS
        fun of(chosen: String, tag: String, among: Collection<String> = all) = com.glasslauncher.tv.data.I18n.textLang(chosen, among, java.util.Locale.forLanguageTag(tag))
        assertEquals(listOf("en", "ar", "pt-BR", "pt", "es", "es-MX", "es-MX", "zh-TW", "zh-TW", "zh", "he", "id", "nl", "en"),
            listOf("en-US", "ar-IQ", "pt-BR", "pt-PT", "es-ES", "es-AR", "es-US", "zh-TW", "zh-Hant-HK", "zh-CN", "he-IL", "id-ID", "nl-NL", "ms-MY").map { of("auto", it) })
        assertEquals(listOf("pt", "es", "zh", "en", "en"), listOf("pt-BR", "es-MX", "zh-TW", "sv-SE", "en-GB").map { of("auto", it, subs) })
        // (A language chosen for Glassio comes before the TV's; the TV's country still counts when it is the same one.)
        assertEquals(listOf("ar", "pt-BR", "pt", "en"), listOf(of("ar", "en-US"), of("pt", "pt-BR"), of("pt", "en-US"), of("en", "ar-IQ")))
    }

    /** A service is listed once, whatever its plans are called. */
    @Test fun serviceOncePerPlan() {
        val of = com.glasslauncher.tv.data.TitleExtras::serviceOf
        assertEquals(setOf("netflix"), setOf("Netflix", "Netflix Standard with Ads", "Netflix basic with Ads", "Netflix Kids").map(of).toSet())
        assertEquals(setOf("paramount plus"), setOf("Paramount Plus", "Paramount Plus Essential", "Paramount Plus Premium", "Paramount Plus with Showtime").map(of).toSet())
        assertEquals(setOf("peacock"), setOf("Peacock Premium", "Peacock Premium Plus").map(of).toSet())
        assertEquals(setOf("prime video"), setOf("Amazon Prime Video", "Amazon Prime Video with Ads").map(of).toSet())
        assertEquals(listOf("disney plus", "apple tv", "max", "hulu"), listOf("Disney Plus", "Apple TV", "Max", "Hulu").map(of))
    }

    @Test fun lyricsOffsetTag() {
        val l = com.glasslauncher.tv.data.Lyrics
        // (A positive offset brings the words sooner; none changes nothing; never before the start.)
        assertEquals(listOf(11_500L, 20_000L), l.parse("[offset:+500]\n[00:12.00]One\n[00:20.50]Two").map { it.at })
        assertEquals(listOf(12_300L), l.parse("[OFFSET: -300]\n[00:12.00]One").map { it.at })
        assertEquals(listOf(12_000L), l.parse("[00:12.00]One").map { it.at })
        assertEquals(listOf(0L), l.parse("[offset:5000]\n[00:02.00]One").map { it.at })
    }

    @Test fun lyricsOwnTimes() {
        val L = com.glasslauncher.tv.data.Lyrics
        fun lrc(start: Double) = listOf(0.0, 11.51, 17.2, 23.9, 30.4, 36.0).mapIndexed { i, d ->
            val t = start + d; "[%02d:%05.2f]line %d".format(java.util.Locale.ROOT, (t / 60).toInt(), t % 60, i) }.joinToString("\n")
        fun entry(length: Double, synced: String, plain: String) = com.glasslauncher.tv.data.Lyrics.LrclibEntry(length, synced, plain)
        val album = entry(223.0, lrc(12.56), "plain")
        val copy = entry(268.0, lrc(12.56), "plain")
        val own = entry(268.0, lrc(57.86), "plain")
        // The video: the entry with its own times, wherever it stands (LRCLIB's exact match was one of the copies).
        assertEquals(own.synced, L.lrclibChoice(listOf(copy, album, copy, own, album), 268)!!.text)
        // The album: its own times; the entries of the video's length are not near it.
        assertEquals(album.synced, L.lrclibChoice(listOf(copy, own, album), 223)!!.text)
        // The album beside another sync of about its length: the original (whose times the video's entries copied) is
        // no copy itself; it stays the nearest (it was set aside, and the other sync taken).
        val other = entry(224.0, lrc(13.4), "plain")
        assertEquals(album.synced, L.lrclibChoice(listOf(copy, other, album), 223)!!.text)
        // Only copies of the album's times at the video's length: they are all there is (as before).
        assertEquals(copy.synced, L.lrclibChoice(listOf(album, copy), 268)!!.text)
        // A sync of its own at the same length (times apart by more than a moment) is no copy.
        val resync = entry(268.0, lrc(12.96), "plain")
        assertEquals(resync.synced, L.lrclibChoice(listOf(copy, resync, album), 268)!!.text)
        // The length unknown: the first timed one, as LRCLIB lists them.
        assertEquals(copy.synced, L.lrclibChoice(listOf(copy, own, album), 0)!!.text)
        // Nothing timed near the length: plain words within 8 s; nothing within 8 s: none.
        val f = L.lrclibChoice(listOf(album, entry(266.0, "", "words only")), 268)!!
        assertEquals('P', f.kind); assertEquals("words only", f.text)
        assertNull(L.lrclibChoice(listOf(album), 300))
    }

    /** Lyrics from the other sources: word-by-word files, credits left out, which answer wins, which song is the same. */
    @Test fun lyricsSources() {
        val L = com.glasslauncher.tv.data.Lyrics
        // NetEase's word file without the space between some words: taken from the same song's plain line near that time.
        val glued = L.parseYrc("[32820,4800](32820,540,0)Maybe (33360,120,0)you (33900,330,0)me (34230,390,0)how(34620,120,0)to (34740,900,0)love(35640,30,0), (35670,1950,0)maybe\n[38430,2130](38430,240,0)I'm(38670,300,0)going (38970,180,0)through")
        val fixed = L.respace(glued, L.parse("[00:32.82]Maybe you me how to love, maybe\n[00:50.00]I'm going through"))
        assertEquals(listOf("Maybe you me how to love, maybe", "I'mgoing through"), fixed.map { it.text })
        assertEquals(listOf("Maybe ", "you ", "me ", "how ", "to ", "love", ", ", "maybe"), fixed[0].words!!.map { it.text })
        assertEquals(34620L, fixed[0].words!![4].at)
        // (A space sent as a word of its own doesn't double the space.)
        assertEquals(listOf("a ", "b"), L.respace(L.parseYrc("[1000,900](1000,300,0)a(1300,10,0) (1400,500,0)b\n[5000,900](5000,400,0)x (5400,500,0)y\n[9000,900](9000,400,0)x (9400,500,0)y"), L.parse("[00:01.00]a  b"))[0].words!!.map { it.text })
        // (Kept as one text: the word lines, then the plain lines.)
        assertEquals("how to", L.decode("Y netease\n[1000,900](1000,400,0)how(1400,500,0)to\n[2000,900](2000,400,0)a (2400,500,0)b\n[00:01.00]how to\n[00:02.00]a b", 0)!!.lines[0].text)
        // NetEase: each word's own moment; its header lines are no lines; a pause where the singing stops for 4 s.
        val yrc = "{\"t\":0,\"c\":[{\"tx\":\"x: \"},{\"tx\":\"y\"}]}\n[18940,3660](18940,270,0)We're (19210,180,0)no (19390,600,0)strangers\n[22810,1000](22810,330,0)You (23140,300,0)know\n[30000,900](30000,400,0)Never (30400,500,0)gonna"
        val y = L.parseYrc(yrc)
        assertEquals(listOf("We're no strangers", "You know", "", "Never gonna"), y.map { it.text })
        assertEquals(listOf(18940L, 22810L, 23810L, 30000L), y.map { it.at })
        assertEquals(listOf(18940L, 19210L, 19390L), y[0].words!!.map { it.at })
        assertEquals("We're ", y[0].words!![0].text)
        // KuGou: a word's moment counts from its line's start; and its file opens (four letters, then packed under a mask).
        val krcText = "[id:1]\r\n[1000,2000]<0,500,0>Tamally <500,700,0>maak\r\n[3200,900]<0,400,0>We <400,500,0>law"
        val k = L.parseKrc(krcText)
        assertEquals(listOf("Tamally maak", "We law"), k.map { it.text }); assertEquals(listOf(1000L, 1500L), k[0].words!!.map { it.at })
        val key = intArrayOf(64, 71, 97, 119, 94, 50, 116, 71, 81, 54, 49, 45, 206, 210, 110, 105)
        val zipped = java.io.ByteArrayOutputStream().also { o -> java.util.zip.DeflaterOutputStream(o).use { it.write(krcText.toByteArray()) } }.toByteArray()
        val file = "krc1".toByteArray() + ByteArray(zipped.size) { i -> (zipped[i].toInt() xor key[i % 16]).toByte() }
        assertEquals(krcText, L.unKrc(file)); assertNull(L.unKrc(byteArrayOf(1, 2)))
        // Credits and a "Name - Artist" first line are no words of the song; a dash later in the song stays.
        val raw = L.parse("[00:00.00]Some Song - Some Singer\n[00:01.00] 作词 : Somebody\n[00:02.00]Lyrics by：Somebody\n[00:10.00]first words\n[00:14.00]and more - of them\n[00:18.00]制作人 someone\n[00:20.00]the last")
        assertEquals(listOf("first words", "and more - of them", "the last"), L.clean(raw).map { it.text })
        // Which answer wins: word by word from NetEase, then LRCLIB's lines; the song's own writing before Latin letters.
        val ne = com.glasslauncher.tv.data.Lyrics.Found("netease", 'Y', "[1,2](1,2,0)hello (3,4,0)there"); val lr = com.glasslauncher.tv.data.Lyrics.Found("lrclib", 'S', "[00:01.00]hello there")
        val ku = com.glasslauncher.tv.data.Lyrics.Found("kugou", 'K', "[1,2]<0,2,0>Tamally <2,2,0>maak"); val ar = com.glasslauncher.tv.data.Lyrics.Found("lrclib", 'S', "[00:45.60]تملي معاك")
        val plain = com.glasslauncher.tv.data.Lyrics.Found("ovh", 'P', "hello there")
        org.junit.Assert.assertSame(ne, L.pick(listOf(plain, lr, ne))); org.junit.Assert.assertSame(lr, L.pick(listOf(plain, lr, ku)))
        org.junit.Assert.assertSame(ar, L.pick(listOf(ku, ar))); org.junit.Assert.assertSame(ar, L.pick(listOf(com.glasslauncher.tv.data.Lyrics.Found("netease", 'Y', "[1,2](1,2,0)Tamally (3,4,0)maak"), ar)))
        org.junit.Assert.assertSame(plain, L.pick(listOf(plain))); assertNull(L.pick(emptyList()))
        // The same song: the same name (or most of it), and the artist when both are known.
        assertTrue(L.sameSong("Never Gonna Give You Up", "Rick Astley", "Never Gonna Give You Up (Remastered)", listOf("Rick Astley")))
        assertTrue(L.sameSong("Hekm El Alb", "Wael Kfoury", "Hekm El Alb", emptyList()))
        org.junit.Assert.assertFalse(L.sameSong("Time", "Hans Zimmer", "Summertime Sadness", listOf("Lana Del Rey")))
        org.junit.Assert.assertFalse(L.sameSong("Bad Times", "Imael Angel", "Bad Times", listOf("Someone Else")))
        // What is kept reads back; an older file (no source named) is LRCLIB's.
        val kept = L.decode(ne.kept(), 0)!!
        assertTrue(kept.byWord && kept.synced); assertEquals("netease", kept.source)
        assertEquals("lrclib", L.decode("S\n[00:01.00]hello there", 0)!!.source); assertNull(L.decode("-", 0))
    }

    @Test fun menuRowOrder() {
        val O = com.glasslauncher.tv.ui.MenuOrder
        val lines = O.with(O.with(emptyList(), "bg", listOf("C", "A", "B")), "saver", listOf("X"))
        assertEquals(listOf("C", "A", "B"), O.of(lines, "bg")); assertEquals(listOf("X"), O.of(lines, "saver")); assertEquals(emptyList<String>(), O.of(lines, "lib"))
        // Replaced, not added twice.
        assertEquals(2, O.with(lines, "bg", listOf("A")).size)
        // A row not named goes after its neighbour above in the page's own order.
        assertEquals(listOf("C", "A", "N", "B"), O.apply(listOf("A", "N", "B", "C"), listOf("C", "A", "B")) { it })
        assertEquals(listOf("N", "C", "A"), O.apply(listOf("N", "A", "C"), listOf("C", "A")) { it })
        assertEquals(listOf("A", "B"), O.apply(listOf("A", "B"), emptyList()) { it })
        assertEquals(listOf("B", "A", "C"), O.moved(listOf("A", "B", "C"), 1, -1))
        val same = listOf("A", "B"); assertTrue(O.moved(same, 0, -1) === same); assertTrue(O.moved(same, 1, 1) === same)
        // The main list: the keys switched off keep their places.
        assertEquals(listOf("b", "x", "a", "y", "c"), O.mainOrder(listOf("a", "x", "b", "y", "c"), listOf("b", "a", "c")))
    }

    @Test fun widgetsGame2048AndGrid() {
        val K = androidx.compose.ui.input.key.Key
        val g = intArrayOf(2, 2, 4, 0,  0, 0, 0, 0,  2, 0, 2, 2,  0, 0, 0, 0)
        assertEquals(4 + 4, com.glasslauncher.tv.ui.slide(g, K.DirectionLeft))
        assertEquals(listOf(4, 4, 0, 0), g.slice(0..3)); assertEquals(listOf(4, 2, 0, 0), g.slice(8..11))
        assertEquals(-1, com.glasslauncher.tv.ui.slide(intArrayOf(2, 4, 8, 16, 4, 8, 16, 2, 8, 16, 2, 4, 16, 2, 4, 8), K.DirectionLeft))
        // Placing: a wide one, a large one, a small one on six columns.
        assertEquals(listOf(0 to 0, 2 to 0, 4 to 0, 0 to 1), com.glasslauncher.tv.ui.Widgets.place(listOf(2 to 1, 2 to 2, 1 to 1, 2 to 1), 6))
        val w = com.glasslauncher.tv.ui.Widget("a", "note", "m", mapOf("text" to "Hi; a=b\tc"))
        assertEquals(w, com.glasslauncher.tv.ui.Widget.parse(w.line()))
    }

    /** An ANR trace: the main thread's block, not another thread's `group="main"` that comes first (#69). */
    @Test fun systemOnlyStall() {
        fun f(c: String) = StackTraceElement(c, "m", "F.java", 1)
        assertTrue(com.glasslauncher.tv.data.Health.systemOnly(arrayOf(f("android.os.BinderProxy"), f("android.view.ViewRootImpl"), f("com.android.internal.os.ZygoteInit"))))
        assertFalse(com.glasslauncher.tv.data.Health.systemOnly(arrayOf(f("android.content.pm.PackageItemInfo"), f("pe"), f("android.os.Looper"))))
        assertFalse(com.glasslauncher.tv.data.Health.systemOnly(arrayOf(f("android.os.Looper"), f("androidx.compose.ui.platform.AndroidComposeView"))))
    }

    @Test fun anrMainThread() {
        val trace = "\"pool-3-thread-1\" prio=5 tid=21 Native\n  | group=\"main\" sCount=0\n  at okio.Okio.read(Okio.java:132)\n\n" +
            "\"main\" prio=5 tid=1 Blocked\n  | group=\"main\" sCount=1\n  at com.glasslauncher.tv.ui.HomeScreen.x(HomeScreen.kt:1)\n\n" +
            "\"RenderThread\" prio=10 tid=9 Native\n"
        val m = com.glasslauncher.tv.data.Health.mainThreadOf(trace)
        assertTrue(m.startsWith("\"main\" prio=5 tid=1"))
        assertTrue("HomeScreen" in m && "okio" !in m && "RenderThread" !in m)
        assertEquals("", com.glasslauncher.tv.data.Health.mainThreadOf("no threads here"))
    }

    /** A GPU hang (#81 #82) told apart from Glassio's own stuck code. */
    @Test fun gpuHang() {
        val H = com.glasslauncher.tv.data.Health
        assertTrue(H.isGpuHang("user request after error: App requested: Buffer processing hung up due to stuck fence. Indicates GPU hang"))
        assertTrue(H.isGpuHang("  at android.graphics.HardwareRenderer.nSyncAndDrawFrame(Native Method)"))
        assertTrue(!H.isGpuHang("  at android.graphics.Paint.nGetFontMetricsInt(Native Method)"))
        assertTrue(!H.isGpuHang("Input dispatching timed out"))
    }

    /** Nasiriyah, 1 December 2026, against aladhan.com's times for the same place and methods (within a minute). */
    @Test fun prayerTimes() {
        val P = com.glasslauncher.tv.data.Prayer
        val d = java.time.LocalDate.of(2026, 12, 1)
        fun check(method: String, hanafi: Boolean, want: List<String>) {
            val got = P.times(d, 31.04, 46.26, 3.0, P.method(method), hanafi).map { P.clock(it, true) }
            for (i in want.indices) {
                val (a, b) = listOf(want[i], got[i]).map { it.split(':').let { (h, m) -> h.toInt() * 60 + m.toInt() } }
                assertTrue("$method ${P.NAMES[i]}: $got against $want", kotlin.math.abs(a - b) <= 1)
            }
        }
        check("mwl", false, listOf("05:10", "06:35", "11:44", "14:34", "16:52", "18:13"))
        check("makkah", false, listOf("05:07", "06:35", "11:44", "14:34", "16:52", "18:22"))
        check("egypt", false, listOf("05:03", "06:35", "11:44", "14:34", "16:52", "18:15"))
        check("tehran", false, listOf("05:11", "06:35", "11:44", "14:34", "17:11", "17:58"))
        check("jafari", false, listOf("05:19", "06:35", "11:44", "14:34", "17:09", "17:58"))
        check("mwl", true, listOf("05:10", "06:35", "11:44", "15:16", "16:52", "18:13"))
        check("dubai", false, listOf("05:09", "06:35", "11:47", "14:34", "16:55", "18:19"))
        check("turkey", false, listOf("05:10", "06:28", "11:49", "14:38", "16:59", "18:13"))
        // (Umm al-Qura in Ramadan: Isha two hours after Maghrib; 20 February 2026 is in Ramadan 1447.)
        val r = P.times(java.time.LocalDate.of(2026, 2, 20), 31.04, 46.26, 3.0, P.method("makkah"), false)
        assertEquals("19:46", P.clock(r[5], true)); assertEquals(120.0, r[5]!! - r[4]!!, 0.01)
    }
}

class RemoteRulesTest {
    private val tv = com.glasslauncher.tv.data.RemoteRules.Tv("Amazon", "AFTHA001", 28, 1900, 103, "github")
    private fun w(s: String) = org.json.JSONObject(s)

    @org.junit.Test fun rulesMatchTheirTvsOnly() {
        val m = com.glasslauncher.tv.data.RemoteRules::matches
        org.junit.Assert.assertTrue(m(w("""{"maker": "amazon", "model": ["AFTHA", "AFTMM"]}"""), tv))
        org.junit.Assert.assertFalse(m(w("""{"maker": "Xiaomi"}"""), tv))
        org.junit.Assert.assertTrue(m(w("""{"ramMaxMb": 2048, "sdkMax": 28}"""), tv))
        org.junit.Assert.assertFalse(m(w("""{"ramMaxMb": 1200}"""), tv))
        org.junit.Assert.assertFalse(m(w("""{"build": "play"}"""), tv))
        // (A condition this Glassio doesn't know: the rule waits for a newer one.)
        org.junit.Assert.assertFalse(m(w("""{"somethingNew": 1}"""), tv))
        org.junit.Assert.assertTrue(m(w("{}"), tv))
    }

    @org.junit.Test fun rulesFileIsRead() {
        val l = com.glasslauncher.tv.data.RemoteRules.parse("""{"rules": [{"id": "a-b", "name": "x", "when": {"maker": "Amazon"}, "set": {"refraction": 0}}, {"id": "every-tv", "when": {}, "set": {"refraction": 0}}, {"id": "typo", "whne": {"maker": "x"}, "set": {"refraction": 0}}, {"id": "BAD ID", "set": {}}, {"id": "no-set"}]}""")
        org.junit.Assert.assertEquals(listOf("a-b"), l.map { it.id })
        org.junit.Assert.assertEquals(emptyList<Any>(), com.glasslauncher.tv.data.RemoteRules.parse("not json"))
        // (Only the allowed settings, with allowed values.)
        val ok = com.glasslauncher.tv.data.RemoteRules.ALLOWED
        org.junit.Assert.assertTrue(ok["refraction"]!!(0) && ok["videoGlass"]!!("clear") && ok["heroAutoplay"]!!(false))
        org.junit.Assert.assertFalse(ok["refraction"]!!(99) || ok["videoGlass"]!!("x") || ok.containsKey("autoReports") || ok.containsKey("crashAutoSend") || ok.containsKey("tmdbToken"))
        // (The repository's own file is read whole.)
        val f = java.io.File("../config/rules.json").takeIf { it.isFile } ?: java.io.File("config/rules.json")
        org.junit.Assert.assertTrue(com.glasslauncher.tv.data.RemoteRules.parse(f.readText()).isNotEmpty())
    }

    /** #140: a YouTube app's video shows as its song and artist. */
    @Test fun youtubeVideoAsSong() {
        fun s(t: String, c: String) = com.glasslauncher.tv.data.NowPlaying.songOfVideo(t, c)
        org.junit.Assert.assertEquals("Blinding Lights" to "The Weeknd", s("The Weeknd - Blinding Lights (Official Video)", "TheWeekndVEVO"))
        // The channel second: the halves the other way round.
        org.junit.Assert.assertEquals("Blinding Lights" to "The Weeknd", s("Blinding Lights - The Weeknd [Official Audio]", "TheWeekndVEVO"))
        // Brackets that are part of the song stay; several kinds of noise go.
        org.junit.Assert.assertEquals("Song (feat. Someone)" to "Artist", s("Artist - Song (feat. Someone) (Official Music Video) [4K]", "Artist"))
        org.junit.Assert.assertEquals("Song (Live at Wembley)" to "Artist", s("Artist - Song (Live at Wembley)", "Artist Official"))
        // No dash: the title as it is, the channel without " - Topic" / "VEVO".
        org.junit.Assert.assertEquals("Blinding Lights" to "The Weeknd", s("Blinding Lights", "The Weeknd - Topic"))
        org.junit.Assert.assertEquals("Ocean Eyes" to "BillieEilish", s("Ocean Eyes (Lyrics)", "BillieEilishVEVO"))
        // Other languages' kinds of video; " | " with one of them after it.
        org.junit.Assert.assertEquals("Canção" to "Cantor", s("Cantor - Canção (Clipe Oficial)", "Cantor"))
        org.junit.Assert.assertEquals("يتعلموا" to "عمرو دياب", s("عمرو دياب - يتعلموا (فيديو كليب حصري)", "Amr Diab"))
        org.junit.Assert.assertEquals("Song" to "Artist", s("Artist - Song | Official Video", "Artist"))
        org.junit.Assert.assertEquals("Song | Part 2" to "Artist", s("Artist - Song | Part 2", "Artist"))
        // YouTube Music's channels: the title whole.
        org.junit.Assert.assertEquals("Let It Be - Remastered 2009" to "The Beatles", s("Let It Be - Remastered 2009", "The Beatles - Topic"))
        // Not music: left as it is.
        org.junit.Assert.assertEquals("Minecraft - Episode 5" to "SomeGamer", s("Minecraft - Episode 5", "SomeGamer"))
        org.junit.Assert.assertEquals("Cooking pasta at home" to "Chef", s("Cooking pasta at home", "Chef"))
        // A lyrics channel's upload says it is music.
        org.junit.Assert.assertEquals("Blinding Lights" to "The Weeknd", s("The Weeknd - Blinding Lights (Lyrics)", "7clouds"))
        // Topic in another language; Artist "Song" M/V.
        org.junit.Assert.assertEquals("Despacito" to "Luis Fonsi", s("Despacito", "Luis Fonsi - Tema"))
        org.junit.Assert.assertEquals("FANCY" to "TWICE", s("TWICE \"FANCY\" M/V", "JYP Entertainment"))
        // Brackets that only say HD / 4K, or a trailer: not music.
        org.junit.Assert.assertEquals("Minecraft - Episode 5 (HD)" to "SomeGamer", s("Minecraft - Episode 5 (HD)", "SomeGamer"))
        org.junit.Assert.assertEquals("Tokyo - Shibuya Night Walk (4K HDR)" to "Walks", s("Tokyo - Shibuya Night Walk (4K HDR)", "Walks"))
        org.junit.Assert.assertEquals("Dune - Part Two (Official Trailer)" to "Warner Bros.", s("Dune - Part Two (Official Trailer)", "Warner Bros."))
    }

    @org.junit.Test fun getAppsVersions() {
        val s = com.glasslauncher.tv.data.AppSources
        org.junit.Assert.assertTrue(s.same("32.80", "32.80s"))
        org.junit.Assert.assertTrue(s.same("1.14.1", "1.10.4"))
        org.junit.Assert.assertFalse(s.same("32.80.9.1", "32.80.9.5"))
        org.junit.Assert.assertFalse(s.same("1.2.0-beta.5.7", "1.2.0-beta.5.8"))
        org.junit.Assert.assertTrue(s.same("2.0.8", "v2.0.8"))
        org.junit.Assert.assertFalse(s.same("1.2.0-beta.5.8", "1.2.0"))   // the final is out: the beta is behind it
        org.junit.Assert.assertTrue(s.same("1.2.0", "1.2.0-beta.5.8"))
        org.junit.Assert.assertTrue(s.same("1.2.0.1", "1.2.0"))
    }

    @org.junit.Test fun nuvioSignInCodes() {
        val c = com.glasslauncher.tv.data.AppSignIn
        org.junit.Assert.assertEquals("K7M3QX" to true, c.codeOfLink("https://nuvio.tv/link?code=K7M-3QX", "nuvio.tv"))
        org.junit.Assert.assertEquals(null, c.codeOfLink("https://evil.example/link?code=K7M3QX", "nuvio.tv"))   // another site
        org.junit.Assert.assertEquals(null, c.codeOfLink("http://nuvio.tv/link?code=K7M3QX", "nuvio.tv"))       // not https
        org.junit.Assert.assertEquals(null, c.codeOfLink("https://nuvio.tv/link?code=SIGNIN", "nuvio.tv"))      // I is never in Nuvio's codes
        val long = "0123456789abcdef0123456789abcdef"
        org.junit.Assert.assertEquals(long to false, c.codeOfLink("https://nuvio.tv/tv-login?code=$long", "nuvio.tv"))
        org.junit.Assert.assertEquals(null, c.codeOfLink("https://nuvio.tv/other?code=$long", "nuvio.tv"))
        org.junit.Assert.assertEquals("3MTE", c.stremioCodeOf("https://link.stremio.com/3MTE"))
        org.junit.Assert.assertEquals(null, c.stremioCodeOf("https://evil.example/3MTE"))
        org.junit.Assert.assertEquals(null, c.stremioCodeOf("http://link.stremio.com/3MTE"))
    }

    /** Copying add-ons: one address in all its forms is one add-on, and only what is missing goes over. */
    @Test fun addonsToCopy() {
        // An address can carry a password: what is shown of it never does.
        assertEquals("host.example:8443", com.glasslauncher.tv.data.AddonCopy.Addon("https://me:secret@host.example:8443/key/x?y=1", "", false, true).host)
        val c = com.glasslauncher.tv.data.AddonCopy
        fun a(url: String, plugin: Boolean = false) = com.glasslauncher.tv.data.AddonCopy.Addon(if (plugin) url else c.base(url), "x", plugin, true)
        assertEquals("https://a.example/Key", c.base(" stremio://a.example/Key/manifest.json "))
        assertEquals("https://a.example/c?k=1/2", c.base("https://a.example/c/manifest.json?k=1/2"))
        assertEquals("https://a.example/c/manifest.json?k=1/2", c.manifest(c.base("https://a.example/c/?k=1/2")))
        val have = listOf(a("https://a.example/manifest.json"), a("https://b.example/k/"), a("https://B.example/k"), a("http://127.0.0.1:11470/local-addon/manifest.json"), a("https://r.example/manifest.json", true))
        assertEquals(listOf("https://b.example/k", "https://r.example/manifest.json"), c.missing(have, listOf(a("https://A.example"))).map { it.base })
        // (A plugin's list and an add-on at one address are two things.)
        assertEquals(1, c.missing(listOf(a("https://a.example", true)), listOf(a("https://a.example"))).size)
        // Stremio's apps read no add-on at all when one's version isn't three numbers.
        assertTrue(c.fits("id", "1.2.3", "n", true, true) && c.fits("id", "0.0.1-beta.2", "n", true, true))
        assertFalse(c.fits("id", "1.2", "n", true, true) || c.fits("id", "v1.2.3", "n", true, true) || c.fits("id", "01.2.3", "n", true, true) || c.fits("id", "1.2.3", "n", true, false))
    }

    /** Whose score is how much, from Wikidata's answer about a title. */
    @Test fun criticsScores() {
        fun claim(v: String, by: String, rank: String = "normal") = """{"mainsnak":{"datavalue":{"value":"$v"}},"rank":"$rank","qualifiers":{"P447":[{"datavalue":{"value":{"id":"$by"}}}]}}"""
        val l = org.json.JSONArray("[" + listOf(claim("8.1/10", "Q105584"), claim("91 %", "Q105584"), claim("93%", "Q105584", "preferred"), claim("84/100", "Q150248"), claim("9.1/10", "Q37312"), """{"rank":"normal"}""").joinToString(",") + "]")
        assertEquals(mapOf("rt" to "93%", "mc" to "84"), com.glasslauncher.tv.data.TitleExtras.criticsOf(l))
        assertEquals(mapOf("rt" to "", "mc" to ""), com.glasslauncher.tv.data.TitleExtras.criticsOf(null))
    }

    /** The one genre a poster says: a list by the alphabet (IMDb's) gives its most telling, one in its own order (TMDB's) its first. */
    @Test fun mainGenre() {
        fun g(vararg l: String) = com.glasslauncher.tv.data.TitleExtras.mainGenre(l.toList())
        assertEquals("Horror", g("Action", "Horror", "Mystery")); assertEquals("Romance", g("Comedy", "Romance")); assertEquals("Horror", g("Drama", "Horror"))
        assertEquals("Sci-Fi", g("Action", "Sci-Fi")); assertEquals("Sci-Fi", g("Action", "Drama", "Sci-Fi")); assertEquals("Mystery", g("Crime", "Drama", "Mystery"))
        assertEquals("Crime", g("Crime", "Drama")); assertEquals("Adventure", g("Action", "Adventure", "Drama")); assertEquals("Animation", g("Animation", "Adventure", "Family"))
        assertEquals("Horror", g("Horror", "Science Fiction", "Action")); assertEquals("Mystery", g("Mystery", "Drama", "Sci-Fi & Fantasy")); assertEquals("Romance", g("Romance", "Comedy")); assertEquals("Drama", g("Drama", "Crime"))
        assertEquals("", g()); assertEquals("Horror", g("", " Horror ")); assertEquals("Horror", g("Horror")); assertEquals("Drama", g("Drama", "Zzz unknown")); assertEquals("Comedy", g("Comedy", "Comedy"))
    }

    /** A source's badges, from what add-ons write of it. */
    @Test fun sourceBadges() {
        fun r(text: String, q: Int = 2160, gb: Double = 0.0, cam: Boolean = false, dv: Boolean = true) =
            com.glasslauncher.tv.data.SourceFacts.read(text, q, (gb * 1073741824).toLong(), cam, "Torrentio\nRD", dv).values.joinToString("|")
        assertEquals("4K|Dolby Vision|REMUX|Dolby Atmos|HEVC|58.4 GB|Torrentio", r("Film.2014.2160p.UHD.BluRay.REMUX.DV.HDR10.HEVC.TrueHD.Atmos.7.1-X", gb = 58.4))
        // A TV without Dolby Vision: the HDR the same file has; with nothing else in it, Dolby Vision is still what it is.
        assertEquals("4K|HDR10+|WEB-DL|DD+ 5.1|H.264|Torrentio", r("Film 2160p WEB-DL Dolby.Vision HDR10+ DDP5.1 H.264", dv = false))
        assertEquals("4K|Dolby Vision|WEBRip|Torrentio", r("Film 2160p WEBRip DoVi", dv = false))
        assertEquals("1080p|BluRay|DTS-HD MA 5.1|H.264|7.1 GB|Torrentio", r("Film.1080p.BluRay.DTS-HD.MA.5.1.x264 💾 7.1 GB", 1080, 7.1))
        // Not a sound's channels, not DTS:X, not a web release.
        assertEquals("720p|DTS|H.264|Torrentio", r("The Dvorak Webster Story 720p DTS x264 · 5.1 GB", 720))
        assertEquals("CAM|Torrentio", r("Film 2026 HDCAM", 0, cam = true))
    }

    /** A badge pack (made for Nuvio: patterns that look for a release's words) gives the picture of each of Glassio's own words. */
    @Test fun badgePacks() {
        fun f(name: String, pattern: String) = com.glasslauncher.tv.data.BadgePack.Filter(pattern, com.glasslauncher.tv.data.BadgePack.Pic(name, 0, 0))
        val got = com.glasslauncher.tv.data.BadgePack.pictures(listOf(
            f("uhd", "(?i)^(?=.*(?:2160[pi]?|4k|uhd))(?!.*1080)"), f("sdr", "(?i)^(?!.*(?:hdr|dolby|dv))"), f("broken", "(?i)(remux"), f("remux", "(?i)\\bremux\\b"),
            f("hdr10plus", "(?i)\\bhdr10(?:\\+|plus)"), f("hdr", "(?i)\\bhdr\\b"), f("ddplus", "(?i)\\b(?:ddp|e-?ac-?3)"), f("dd", "(?i)\\b(?:dd5|ac-?3)\\b"), f("ma", "(?i)dts[\\s._-]?hd[\\s._-]?ma"),
            f("dts", "(?i)\\bdts\\b"), f("hevc", "(?i)\\b(?:hevc|x265)\\b"), f("other uhd", "(?i)2160p"))).mapValues { it.value.url }
        assertEquals("uhd", got["4K"]); assertEquals("remux", got["REMUX"]); assertEquals("hdr10plus", got["HDR10+"]); assertEquals("hdr", got["HDR"])
        assertEquals("ddplus", got["DD+"]); assertEquals("dd", got["DD"]); assertEquals("ma", got["DTS-HD MA"]); assertEquals("dts", got["DTS-HD"])
        // Whatever isn't called HDR is "SDR" there: not the picture of a codec or a release.
        assertEquals("hevc", got["HEVC"]); assertEquals(null, got["BluRay"]); assertEquals(null, got["1080p"])
    }

    private val gib = 1L shl 30
    private fun source(text: String, gb: Double = 0.0, p2p: Boolean = false, cam: Boolean = false) = Search.Source("a", "A", org.json.JSONObject(), text, Search.qualityOf(text), (gb * gib).toLong(), Regex("HDR|DV").containsMatchIn(text), cam, p2p)

    /** The best source for this TV: what its screen or its line can't take comes after everything it can. */
    @Test fun sourcesThatFitTheTv() {
        val words = listOf("Film.2024.2160p.BluRay.REMUX.DV.HDR10.HEVC" to 60.0, "Film.2024.2160p.WEB-DL.DV.HEVC" to 20.0, "Film.2024.2160p.WEB-DL.HDR10.HEVC" to 18.0, "Film.2024.2160p.WEB-DL.AV1" to 9.0, "Film.2024.1080p.WEB-DL" to 4.0)
        fun order(tv: Search.Fit?, r: SourceRank.Rules = SourceRank.Rules()) = words.map { (w, gb) -> source(w, gb) }.let { all -> SourceRank.sort(all, r, tv, SourceRank.Title(2024, minutes = 120)).map { all.indexOf(it) } }
        assertEquals(listOf(0, 1, 2, 3, 4), order(null))
        // No Dolby Vision here: the file with nothing else in it goes last. A line of 30 Mbit/s: so does the remux (72), but before that one.
        assertEquals(listOf(2, 3, 4, 0, 1), order(Search.Fit(true, true, false, true, optimal = 30_000, most = 40_000)))
        // A 1080p TV without HDR.
        assertEquals(4, order(Search.Fit(false, false, false, false))[0])
        // Three days old isn't 3D.
        val flat = Search.Fit(true, true, true, true); assertTrue(flat.takes(source("[TB ComeTorz \u00B7 3d] Film.2160p.HDR10"))); assertFalse(flat.takes(source("Film.2012.3D.1080p"))); assertFalse(flat.takes(source("Film.2012.1080p.Half-SBS")))
        // SBS is a broadcaster as well, and a film can have 3D in its name.
        assertTrue(flat.takes(source("Show.S01E01.1080p.SBS.WEB-DL"))); assertTrue(flat.takes(source("Piranha.3D.2010.1080p"), "Piranha 3D")); assertFalse(flat.takes(source("Piranha.3D.2010.1080p.H-SBS"), "Piranha"))
        // What comes first is the person's choice: a smaller file, the add-on's own order, 1080p; and HDR last.
        assertEquals(4, order(null, SourceRank.Rules(first = "small"))[0]); assertEquals(listOf(0, 1, 2, 3, 4), order(null, SourceRank.Rules(first = "addon")))
        assertEquals(4, order(null, SourceRank.Rules(quality = 1080))[0]); assertEquals(3, order(null, SourceRank.Rules(hdr = "avoid"))[0]); assertEquals(listOf(1, 2, 3, 4), order(null, SourceRank.Rules(maxGb = 30)))
        // The line, from quarter seconds: the first second gets up to speed; a fast one has only what there is.
        val D = com.glasslauncher.tv.data.DeviceFacts
        assertEquals(50 to 20, D.lineOf(listOf(1, 5, 12, 50, 20, 60, 55, 10, 50, 58, 49, 51).mapIndexed { i, v -> 250L * (i + 2) to v.toDouble() }))
        assertEquals(900 to 800, D.lineOf(listOf(250L to 800.0, 500L to 900.0, 750L to 950.0))); assertEquals(0 to 0, D.lineOf(emptyList()))
        assertEquals(157, Search.minutesOf("2h 37min")); assertEquals(49, Search.minutesOf("49 min")); assertEquals(0, Search.minutesOf(""))
    }

    /** Within a resolution: the HDR, the release, the bitrate, the sound; and what can't be what it says. */
    @Test fun theBestSource() {
        val tv = Search.Fit(true, true, true, true, optimal = 100_000, most = 150_000)
        fun best(t: SourceRank.Title, vararg l: Search.Source) = SourceRank.sort(l.toList(), SourceRank.Rules(), tv, t).first().text
        val film = SourceRank.Title(2026, minutes = 120, name = "Film")
        assertEquals("Film.2026.2160p.WEB-DL.DV.HDR10.HEVC.Atmos", best(film, source("Film.2026.2160p.WEB-DL.HEVC", 22.0), source("Film.2026.2160p.WEB-DL.DV.HDR10.HEVC.Atmos", 20.0), source("Film.2026.2160p.BluRay.HDR10.HEVC", 30.0)))
        assertEquals("Film.2026.2160p.BluRay.HEVC", best(film, source("Film.2026.2160p.WEBRip.HEVC", 20.0), source("Film.2026.2160p.BluRay.HEVC", 20.0)))
        // His film: 10 GB of it, not 3.8 GB that say 4K too (4.5 Mbit/s: blown up from less).
        assertEquals("Film 2026 2160p WEB-DL H265 A", best(film, source("Film 2026 2160p WEB-DL H265 B", 3.8), source("Film 2026 2160p WEB-DL H265 A", 10.0)))
        // Not at the person's service yet: after what is, however good; and Play never starts it.
        val late = source("[TB download] Film.2026.2160p.REMUX.DV", 70.0); assertEquals("[TB+] Film.2026.1080p.WEB-DL", best(film, late, source("[TB+] Film.2026.1080p.WEB-DL", 5.0))); assertFalse(late.verdict!!.plays)
        // An episode: its own file first, also out of a double one; another episode's never plays. A film: no episode's, no other year's, though a year can be its name.
        val e6 = SourceRank.Title(season = 1, episode = 6, minutes = 50)
        assertEquals("Show.S01E05-E06.720p", best(e6, source("Show.S01E01.2160p.DV", 12.0), source("Show.S01E05-E06.720p", 2.0)))
        fun other(text: String, t: SourceRank.Title) = SourceRank.another(text, t)
        assertTrue(other("Show 1x05 1080p", e6)); assertFalse(other("Show 1x06 DDP5.1x264", e6)); assertFalse(other("Show.Season.1.Complete.1080p", e6))
        assertTrue(other("Dutton.Ranch.S01E06.1080p.WEB", film)); assertTrue(other("Film.Season 2.1080p", film)); assertTrue(other("Film.1984.1080p.BluRay", film)); assertFalse(other("Film.2025.1080p.BluRay 1920x1080", film))
        // A film called so.
        assertFalse(other("Open.Season.2006.1080p.BluRay", SourceRank.Title(2006, name = "Open Season"))); assertFalse(other("Open.Season.2.2008.1080p", SourceRank.Title(2008, name = "Open Season 2"))); assertTrue(other("Film.Season.2.1080p", film))
        assertFalse(other("Film 1080p WEB\nadded 2021", film)); assertFalse(other("1917.2160p.BluRay", SourceRank.Title(2019, name = "1917"))); assertTrue(other("1917.1970.1080p.BluRay", SourceRank.Title(2019, name = "1917")))
        // Every one another episode's: they are counted another way there (anime), and the add-on knows which was meant.
        val anime = source("One.Piece.S21E1071.1080p", 1.4); SourceRank.sort(listOf(anime), SourceRank.Rules(), tv, SourceRank.Title(season = 22, episode = 5, minutes = 24)); assertTrue(anime.verdict!!.plays)
        // A whole season's size says nothing of one episode; the line's words do when there is no size.
        assertEquals(0, SourceRank.kbps("Show.S01.1080p", 1080, 200 * gib, 50)); assertEquals(18_500, SourceRank.kbps("2160p 18.5 Mbps", 2160, 0, 50)); assertEquals(0, SourceRank.kbps("12 MB/s", 2160, 0, 50))
    }

    /** The sound's language, from a release's name or an add-on's line; what is said of subtitles is not it. A dub comes after the rest. */
    @Test fun theSoundsLanguage() {
        val T = { w: String -> SourceRank.tongues(w).first }
        assertEquals(setOf("it", "en"), T("Film.2026.2160p.iTA-ENG.BluRay.x265")); assertEquals(emptySet<String>(), T("Film.2026.2160p.iT.WEB-DL.DDP5.1.Atmos-FLUX")); assertEquals(setOf("multi"), T("Film.2026.MULTi.1080p"))
        assertEquals(setOf("multi", "en", "ru"), T("Multi Audio / \uD83C\uDDEC\uD83C\uDDE7 / \uD83C\uDDF7\uD83C\uDDFA")); assertEquals(setOf("it"), T("Film iTA AC3 Subs ENG")); assertEquals(setOf("hi"), T("Film Hindi ENG Subs")); assertEquals(emptySet<String>(), T("Multi Subs / \uD83C\uDDEE\uD83C\uDDF9"))
        // (As AIOStreams writes them. And iT and NO of a release's name are no languages.)
        assertEquals(setOf("it", "ko"), T("\u3008\u2713 \u1D0B\u1D0F \u00B7 s\u1D1C\u0299 \u3009\nParasite.2019.2160p.BDRip.ITA.DTSHD")); assertEquals(emptySet<String>(), T("No.Film.NO.2026.DE.iT.KO")); assertEquals(setOf("fr", "en"), T("\u0493\u0280 \u00B7 \u1D07\u0274")); assertEquals(emptySet<String>(), T("\u3008\u2713 s\u1D1C\u0299 (\u1D00\u0280) \u3009"))
        // (Egypt then Brazil: no Britain in the middle.)
        assertEquals(setOf("ar", "pt"), T("\uD83C\uDDEA\uD83C\uDDEC\uD83C\uDDE7\uD83C\uDDF7"))
        val film = SourceRank.Title(2003, minutes = 110, name = "The Italian Job", tongue = "en"); val own = SourceRank.Rules(); val de = SourceRank.Rules(tongue = "de")
        fun at(w: String, r: SourceRank.Rules = own, t: SourceRank.Title = film) = SourceRank.tongue(w, r, t)
        assertEquals(listOf(0, 0, 0, 2), listOf("The.Italian.Job.2003.2160p", "The.Italian.Job.2003.MULTi", "The.Italian.Job.2003.FRENCH.ENG", "The.Italian.Job.2003.FRENCH").map { at(it) })
        // (The title's own word counts for nothing, once; the language right before SUB may be the sound's or the subtitles'.)
        val patient = SourceRank.Title(1996, name = "The English Patient", tongue = "en"); val paris = SourceRank.Title(2021, name = "The French Dispatch", tongue = "en")
        assertEquals(listOf(0, 2, 1, 2), listOf("The.English.Patient.1996.iTA-ENG", "The.English.Patient.1996.iTA", "The.English.Patient.1996.iTA.ENG.SUB.iTA.ENG", "English.Patient.1996.1080p\n🇮🇹 Italian").map { at(it, own, patient) })
        assertEquals(listOf(0, 2), listOf("French.Dispatch.2021.1080p", "French.Dispatch.2021.FRENCH.1080p").map { at(it, own, paris) })
        assertEquals(listOf(1, 1, 2, 0), listOf("Job.2003.2160p", "Job.2003.MULTi", "Job.2003.ENG", "Job.2003.GERMAN.DL").map { at(it, de) }); assertEquals(0, at("Job.FRENCH", own, SourceRank.Title(2003)))
        val l = listOf(source("Film.2026.FRENCH.2160p.REMUX.DV", 60.0), source("Film.2026.1080p.WEB-DL", 5.0)); fun first(r: SourceRank.Rules) = l.indexOf(SourceRank.sort(l.onEach { it.verdict = null }, r, null, SourceRank.Title(2026, minutes = 120, tongue = "en"))[0])
        assertEquals(1, first(own)); assertEquals(0, first(SourceRank.Rules(tongue = "fr"))); assertEquals(0, first(SourceRank.Rules(first = "addon")))
    }

    /** A story read from the right is cut after a whole word (the direction marks round it taken out). */
    @Test fun storiesAreCutAtAWord() {
        val cut = ::cutWords
        assertEquals("على التعامل مع طرقه…", cut("\u2067على التعامل مع طرقه، العني…")); assertEquals("على التعامل…", cut("\u2067على التعامل مع"))
    }

    /** What Play starts. */
    @Test fun whatPlayStarts() {
        val S = com.glasslauncher.tv.data.Search
        fun item(type: String, sub: String) = com.glasslauncher.tv.data.HeroItem("k", "tt1", type, "n", "", "", "", "", "", "", emptyList(), "", sub = sub)
        assertEquals("tt1", S.videoId(item("movie", ""))); assertEquals("tt1:2:14", S.videoId(item("series", "S2 · E14"))); assertEquals(null, S.videoId(item("series", "")))
        // What Play starts: a series not begun from its first episode, one Continue Watching knows from there.
        assertEquals("tt1:1:1", S.startId(item("series", ""))); assertEquals("tt1", S.startId(item("movie", "")))
        S.progressOf = { if (it == "tt1") "S3 · E2" else "" }
        try { assertEquals("tt1:3:2", S.startId(item("series", ""))); assertEquals("tt1:2:14", S.startId(item("series", "S2 · E14"))) } finally { S.progressOf = { "" } }
    }

    @Test fun legacyPlayLink() {
        val link = { type: String, video: String? -> com.glasslauncher.tv.data.NuvioLaunch.legacyLink(type, "tt1", video) }
        assertEquals("nuvio-legacy://play/movie/tt1", link("movie", "tt1"))
        assertEquals("nuviofy://play/series/tt1/2/4", com.glasslauncher.tv.data.NuvioLaunch.legacyLink("series", "tt1", "tt1:2:4", "nuviofy"))
        assertEquals("nuvio-legacy://play/series/tt1", link("series", null))
        assertEquals("nuvio-legacy://play/series/tt1/2/4", link("series", "tt1:2:4"))
        // A special (season 0) isn't taken by the app: the link without it, never one it would refuse whole.
        assertEquals("nuvio-legacy://play/series/tt1", link("series", "tt1:0:3"))
        // A series goes by TMDB's number (by IMDb's the app may open a film that has the same one), a film by IMDb's.
        val N = com.glasslauncher.tv.data.NuvioLaunch
        assertEquals("nuvio-legacy://play/series/tmdb:299167/1/6", N.legacyLink("series", N.legacyId("series", "tt34991493", 299167), "tt34991493:1:6"))
        assertEquals("tt34991493", N.legacyId("series", "tt34991493", 0)); assertEquals("tt1", N.legacyId("movie", "tt1", 603))
        // How long the app has run, as ps tells it.
        assertEquals(listOf(4, 1046, 7269, 273_906, 0, 0), listOf("  00:04\n", "17:26", "02:01:09", "3-04:05:06", "", "bad pid").map { N.age(it) })
    }

    /** A title the Nuvio account tells of opens in the Nuvio app that was chosen; a fork without a name here only when there is no other. */
    @Test fun whereNuvioWatched() {
        val N = com.glasslauncher.tv.data.NuvioLaunch; val here = setOf("legacy", "fork", "stremio")
        assertEquals("legacy", N.nuvioApp("legacy") { it in here }); assertEquals("legacy", N.nuvioApp("stremio") { it in here }); assertEquals("legacy", N.nuvioApp("auto") { it in here })
        assertEquals("fork", N.nuvioApp("fork") { it in here }); assertEquals("official", N.nuvioApp("arc") { it in here + "official" }); assertEquals(null, N.nuvioApp("legacy") { it == "stremio" })
    }

    /** What Stremio Origin is handed: an address, or a torrent as it writes one itself; nothing it couldn't play (a web page, headers of its own, longer than it keeps). */
    @Test fun originAddress() {
        fun a(url: String = "", hash: String = "", file: Int? = null, trackers: List<String> = emptyList(), headers: Boolean = false) = com.glasslauncher.tv.data.OriginLink.address(url, hash, file, trackers, headers)
        assertEquals("https://x.test/y.mkv", a("https://x.test/y.mkv")); assertEquals(null, a("https://x.test/y.mkv", headers = true))
        assertEquals(null, a("https://x.test/" + "a".repeat(4096))); assertEquals(null, a())
        assertEquals("p2p://abc/2?tr=udp%3A%2F%2Fx.test%3A80&tr=http%3A%2F%2Fy", a(hash = "abc", file = 2, trackers = listOf("udp://x.test:80", "http://y"))); assertEquals("p2p://abc/?", a(hash = "abc"))
    }

    /** Where the app's own pick starts: never at the beginning of a title that may be in progress (from there on that would be its place). */
    @Test fun originPlace() {
        fun p(id: String, sure: Boolean = true, account: Pair<String, Int>? = null, card: Pair<String, Int>? = null) = com.glasslauncher.tv.data.OriginLink.place(id, sure, account, card)
        // Neither the account nor the app's card says anything: not known, never 0.
        assertEquals(null, p("tt1")); assertEquals(null, p("tt1:2:4", card = "S2 · E3" to 900))
        assertEquals("tt1" to 0, p("tt1", account = "" to 0)); assertEquals("tt1" to 3000, p("tt1", account = "tt1" to 3000, card = "" to 40)); assertEquals("tt1" to 700, p("tt1", account = "" to 0, card = "" to 700))
        // A series: no episode known here, the account's; one known, that one, from its own place only.
        assertEquals("tt1:2:4" to 600, p("tt1:1:1", sure = false, account = "tt1:2:4" to 600)); assertEquals("tt1:1:1" to 0, p("tt1:1:1", sure = false, account = "" to 0))
        assertEquals("tt1:2:5" to 0, p("tt1:2:5", account = "tt1:2:4" to 600)); assertEquals("tt1:2:4" to 300, p("tt1:2:4", card = "S2 · E4" to 300))
    }

    /** A title taken off the Library's row stays off while its app rewrites the card, and is back once it was watched again. */
    @Test fun takenOffUntilWatchedAgain() {
        fun t(episode: String, secs: Int, at: Long) = com.glasslauncher.tv.data.Channels.Title(com.glasslauncher.tv.data.HeroItem("series:tt1", "tt1", "series", "A", "", "", "", "", "", "", emptyList(), ""), "app",
            com.glasslauncher.tv.data.Channels.Program(1, "A", "", "", "", true, 0.5f, episode = episode, at = at, secs = secs))
        val off = t("S1 · E2", 600, 10); fun left(now: com.glasslauncher.tv.data.Channels.Title, gone: List<String> = listOf("${off.key}\t${off.stand}")) = com.glasslauncher.tv.data.Channels.Title.left(gone, listOf(now)).size
        assertEquals(1, left(off, emptyList())); assertEquals(0, left(t("S1 · E2", 600, 99)))
        assertEquals(1, left(t("S1 · E2", 700, 10))); assertEquals(1, left(t("S1 · E3", 600, 10)))
    }

    /** A notification's picture: Home Assistant's token goes to Home Assistant alone, whatever address the notification names. */
    @Test fun haImageAddress() {
        fun a(at: String) = com.glasslauncher.tv.net.haImage("http://ha.test:8123", at)?.let { it.first.toString() to it.second }
        assertEquals("http://ha.test:8123/api/image_proxy/image.door" to true, a("/api/image_proxy/image.door")); assertEquals("http://ha.test:8123/local/a.jpg" to true, a("http://ha.test:8123/local/a.jpg"))
        for (other in listOf("https://ha.test:8123/a.jpg", "http://ha.test/a.jpg", "http://ha.test.example.com:8123/a.jpg", "http://ha.test:8123@example.com/a.jpg")) assertEquals(other, false, a(other)?.second)
        assertEquals(null, a("media-source://x/y")); assertEquals(null, a("a.jpg"))
    }

    /** A place on Trakt is the sync's own when it is what the sync sent: 79 stands for anything it sent above that. */
    @Test fun syncsOwnPausedPlace() {
        assertEquals(listOf("cw|trakt|tt1:0:0:15"), com.glasslauncher.tv.data.sentMarks("trakt", "tt1", 0, 0, 77))
        assertEquals(listOf(15, 16, 17, 18).map { "cw|simkl|tt1:2:4:$it" }, com.glasslauncher.tv.data.sentMarks("simkl", "tt1", 2, 4, 79))
    }

    /** A held volume button: Glassio steps only where the TV made one step and stopped (#155). */
    @Test fun heldVolumeSteps() {
        val R = com.glasslauncher.tv.data.RawKeys
        assertTrue(R.volumeStep(true, 12, 12, -1, 100, false, 600)); assertFalse(R.volumeStep(true, 15, 12, -1, 100, false, 600))
        assertTrue(R.volumeStep(false, 13, 12, 12, 100, false, 700)); assertFalse(R.volumeStep(false, 13, 12, 13, 100, false, 700))
        assertFalse(R.volumeStep(true, 100, 100, -1, 100, false, 600)); assertFalse(R.volumeStep(true, 12, 12, -1, 100, true, 600)); assertFalse(R.volumeStep(true, 12, 12, -1, 100, false, 9000))
    }

    /** The crash file's threads by kind: a thread named after a link never shows a piece of its address (#156). */
    @Test fun threadKindsOfACrash() {
        val F = com.glasslauncher.tv.data.DeviceFacts
        val names = listOf("DefaultDispatch", "DefaultDispatch", "DefaultDispatch", "OkHttp Dispatch", "OkHttp TaskRunn", "Thread-7", "Thread-12", "Binder:4321_2", "glass-prep", "pool-3-thread-1", "e.example/...", "0.20:8096/...")
        assertEquals("DefaultDispatch ×3, (address) ×2, OkHttp ×2 · 4 other kinds", F.threadKinds(names, top = 3))
        val all = F.threadKinds(names)
        assertTrue("example" !in all && "8096" !in all && "Binder ×1" in all && "pool ×1" in all && "glass-prep ×1" in all)
        assertEquals("", F.threadKinds(emptyList()))
    }

    /** The weather: asked again soon after a failure, and the other services' skies as the numbers used here. */
    @Test fun weatherSourcesAndRetry() {
        val W = com.glasslauncher.tv.data.Weather
        assertEquals(15 * 60_000L, W.retryMs(0)); assertEquals(20_000L, W.retryMs(1)); assertEquals(40_000L, W.retryMs(2)); assertEquals(15 * 60_000L, W.retryMs(30))
        assertEquals(0, W.metCode("clearsky_night")); assertEquals(80, W.metCode("lightrainshowers_day")); assertEquals(65, W.metCode("heavyrain"))
        assertEquals(95, W.metCode("rainandthunder")); assertEquals(67, W.metCode("lightsleet")); assertEquals(85, W.metCode("snowshowers_day")); assertEquals(3, W.metCode("cloudy"))
        assertEquals(0, W.wttrCode(113)); assertEquals(3, W.wttrCode(122)); assertEquals(63, W.wttrCode(302)); assertEquals(95, W.wttrCode(389)); assertEquals(3, W.wttrCode(-1))
    }
}
