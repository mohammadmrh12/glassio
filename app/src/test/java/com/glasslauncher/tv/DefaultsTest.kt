package com.glasslauncher.tv

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * The look and behaviour a new install starts with: the owner's own setup on the Google TV Streamer (2026-11-20),
 * taken from its settings again on 2026-12-15 (6.3). Only general looks and behaviours are here, never what is personal or
 * needs something set up first (accounts, devices, apps, places, codes). Reads the defaults from Settings.kt itself.
 */
class DefaultsTest {
    private val src = File("src/main/java/com/glasslauncher/tv/data/Settings.kt").readText()

    private val expected = mapOf(
        "appCatalogsOn" to "true",
        "artChoice" to "main",
        "badgeKinds" to "res,hdr,rel,size",
        "badgePlace" to "services",
        "bgButtons" to "true",
        "bgClock" to "false",
        "bgClockGlass" to "10",
        "bgClockOffset" to "-0.1",
        "bgClockSize" to "0.8",
        "bgClockStyle" to "still",
        "bgImageShuffle" to "false",
        "bgInfoSec" to "0",
        "bgInfoWeather" to "false",
        "bgShuffle" to "true",
        "blurRadius" to "4",
        "boldText" to "true",
        "catalogsNuvio" to "true",
        "channelsBg" to "blur",
        "channelsBlurBri" to "150",
        "channelsCards" to "3",
        "channelsGlow" to "color",
        "channelsGlowSize" to "0.3",
        "channelsLabel" to "icon",
        "channelsLayout" to "single",
        "channelsOn" to "true",
        "comfyImdb" to "true",
        "comfyPos" to "tl",
        "continueJump" to "false",
        "continueMode" to "off",
        "cwNuvioOnly" to "false",
        "cwOpenSource" to "true",
        "dockColumns" to "7",
        "dockStrip" to "false",
        "dotsMax" to "7",
        "dotsMode" to "hidden",
        "dotsScale" to "0.7",
        "focusColor" to "true",
        "folderPos" to "6",
        "fontFace" to "comfortaa",
        "glassColorAmount" to "0.2",
        "glow" to "off",
        "glowSize" to "0.8",
        "heroButtonLook" to "dark",
        "heroButtons" to "play",
        "heroLayout" to "comfortable",
        "heroPlus" to "true",
        "homeFirstSlide" to "false",
        "homeLong" to "recents",
        "islandScale" to "0.7",
        "islandStyle" to "theme",
        "libraryPlatformRows" to "3",
        "lyricsOn" to "true",
        "menuAsk" to "false",
        "menuHello" to "true",
        "menuPhone" to "false",
        "menuScale" to "1",
        "menuSearch" to "false",
        "menuSleep" to "true",
        "menuTrailer" to "false",
        "newFirst" to "true",
        "photoTopic" to "mountains",
        "playAtOnce" to "true",
        "pluginSettingsBtn" to "false",
        "posterBadgeSize" to "80",
        "posterBadgeStyle" to "clear",
        "posterGenre" to "false",
        "posterKinds" to "hdr",
        "posterYear" to "false",
        "refraction" to "4",
        "saverBar" to "black",
        "saverClockShown" to "false",
        "saverDownWidgets" to "true",
        "saverLock" to "false",
        "saverMode" to "aerial",
        "saverMusicVolume" to "30",
        "saverPhotoSec" to "30",
        "saverPhotoSource" to "spotlight",
        "saverSameVideo" to "false",
        "saverSound" to "100",
        "saverTrailerInfoSec" to "30",
        "saverTrailerVolume" to "20",
        "searchNuvioPlay" to "true",
        "searchOrder" to "players",
        "searchShape" to "poster",
        "settingsFrame" to "circle",
        "shadeStrength" to "150",
        "shadeTint" to "true",
        "showDate" to "true",
        "shuffle" to "true",
        "sideShadeOff" to "true",
        "skinAlpha" to "0.1",
        "skinColor" to "auto",
        "skinPlain" to "false",
        "srcBadges" to "true",
        "stagePageBg" to "carousel",
        "synopsisScale" to "1.1",
        "sysCpu" to "false",
        "sysGpu" to "false",
        "sysRam" to "false",
        "sysStorage" to "false",
        "textSize" to "105",
        "tilesEverywhere" to "true",
        "tilesFill" to "false",
        "tilesGap" to "12",
        "tilesGlowAmount" to "0.1",
        "tilesPanel" to "true",
        "tilesShape" to "round",
        "tilesSheenAmount" to "0.1",
        "tilesSize" to "0.9",
        "tileZoom" to "icon",
        "titleScale" to "0.8",
        "topAutoHide" to "false",
        "trailerSubScale" to "1.3",
        "trailerVolume" to "20",
        "transitionMs" to "900",
        "widgetsColor" to "gold",
        "widgetsDim" to "0.9",
        "widgetsEdgeExit" to "false",
        "widgetsLook" to "dark",
        "widgetsMotion" to "selected",
        "widgetsScale" to "0.68",
    )

    private fun defaultOf(key: String): String {
        val m = Regex("""[bifs]\("$key",\s*([^)]*?)\)""").find(src) ?: error("no default for $key")
        return m.groupValues[1].trim().let { if (it.startsWith("\"")) it.removeSurrounding("\"") else it.removeSuffix("f") }
    }

    private fun isDefault(k: String, v: String): Boolean { val d = defaultOf(k)
        return d == v || (d.toDoubleOrNull() != null && v.toDoubleOrNull() != null && kotlin.math.abs(d.toDouble() - v.toDouble()) < 1e-6) }

    @Test fun newDefaultsAreHisSetup() {
        for ((k, v) in expected) assertTrue("$k: default ${defaultOf(k)}, his setup $v", isDefault(k, v))
    }

    /** (Music mode is off from the start since 2026-11-27, his decision: the player's page only on the Music icon.) The widgets show from the start (his word). */
    @Test fun featureSwitches() {
        assertEquals("false", defaultOf("musicMode"))
        for (k in listOf("widgetsOn", "widgetsDock", "menuWidgets")) assertEquals(k, "true", defaultOf(k))
        assertEquals("row", defaultOf("widgetsDockPage"))
        assertTrue("\"badgeStyle\", if (Store.PLAY) \"outline\" else BadgePack.GLOW_BAR" in src)
        assertTrue(com.glasslauncher.tv.data.Store.PLAY || com.glasslauncher.tv.data.BadgePack.GLOW_BAR in com.glasslauncher.tv.data.BadgePack.READY)
    }

    /** What an updated TV keeps ([com.glasslauncher.tv.data.OldDefaults]): each a setting that is still there, of its own kind, and not what the default is now. */
    @Test fun oldDefaultsAreOfTheirKind() {
        val old = com.glasslauncher.tv.data.OldDefaults.ALL
        for ((k, v) in old) {
            if (k == "menuOrder" || k == "menuRowOrder" || k == "badgeStyle") continue
            val kind = when (v) { is Boolean -> "b"; is Int -> "i"; is Float -> "f"; else -> "s" }
            assertTrue("$k isn't read as $v", Regex("""\b$kind\("$k",""").containsMatchIn(src))
            assertTrue("$k: the default is still $v", !isDefault(k, v.toString()))
        }
        // Every default that changed has its old one kept.
        assertTrue((expected.keys - old.keys).toString(), (expected.keys - old.keys).all { it in SINCE_LONG })
    }
    private val SINCE_LONG = setOf("bgClockSize", "bgInfoWeather", "channelsBg", "channelsCards", "channelsGlow", "channelsLabel", "channelsLayout", "cwNuvioOnly", "cwOpenSource", "dockColumns", "dotsMax", "glassColorAmount", "islandScale", "islandStyle", "newFirst", "saverBar", "saverClockShown", "saverMode", "saverTrailerInfoSec", "saverTrailerVolume", "settingsFrame", "showDate", "shuffle", "sideShadeOff", "stagePageBg", "sysCpu", "sysGpu", "sysRam", "sysStorage", "topAutoHide", "trailerSubScale", "transitionMs")

    /** An updated TV: only what was never set is written. Its old colour, where it has one, is left to the merge. */
    @Test fun whatAnUpdatedTvKeeps() {
        val O = com.glasslauncher.tv.data.OldDefaults
        val m = O.missing(setOf("dockStrip", "heroLayout"))
        assertEquals(O.ALL.size - 2, m.size); assertEquals("first", m["continueMode"]); assertEquals("none", m["skinColor"])
        assertTrue("skinColor" !in O.missing(setOf("glassColor")))
    }

    /** A theme code gives the look it was made from, whichever defaults stood behind it. */
    @Test fun themeCodesKeepTheirLook() {
        val T = com.glasslauncher.tv.data.ThemeCode; val O = com.glasslauncher.tv.data.OldDefaults
        // The look a new install starts with, as the tour and the changelog give it.
        assertEquals("GL3-HM15R", T.make(mapOf("skinColor" to "auto")) { null }); assertEquals(mapOf<String, Any>("skinColor" to "auto"), T.read("gl3 hm15r"))
        assertTrue(java.io.File("src/main/java/com/glasslauncher/tv/ui/WhatsNew.kt").readText().contains("GL3-HM15R"))
        // From before 6.3: what it leaves out is what the default was then.
        val old = T.read(T.encodeShort(mapOf("skinColor" to "gold", "textSize" to 110)))!!
        assertEquals("gold", old["skinColor"]); assertEquals(110, old["textSize"]); assertEquals("compact", old["heroLayout"]); assertEquals(true, old["dockStrip"])
        assertTrue("continueMode" !in old)
        // Made today on an updated TV (every old default saved): short, and the same look again, in an older Glassio too.
        val saved = O.ALL.filterKeys(T::carries) + mapOf("skinColor" to "gold", "textSize" to 110)
        val kept = T.make(saved) { null }
        assertTrue(kept, kept.startsWith("GL2-") && kept.length < 40)
        assertEquals(saved, T.read(kept)!!.filterKeys { it in saved })
        // Made on a new install: what it leaves out is today's default, so nothing is filled in.
        val fresh = T.make(mapOf("skinColor" to "gold", "textSize" to 105)) { k -> mapOf("textSize" to 105)[k] }
        assertTrue(fresh, fresh.startsWith("GL3-"))
        assertEquals(mapOf<String, Any>("skinColor" to "gold"), T.read(fresh))
    }
}
