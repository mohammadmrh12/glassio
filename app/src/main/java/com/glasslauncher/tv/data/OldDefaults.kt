package com.glasslauncher.tv.data

/**
 * What each setting was when never set, before 6.3 made the owner's own setup the defaults (his ask, 2026-12-15: every
 * setting but the weather, the city, the language and what is personal). A new install starts with the new ones. These stand
 * for what an older Glassio left out: on a TV that had it before ([Settings.keepBefore]: an update changes nothing on its
 * screen), in a theme code and in what a main TV sends.
 */
object OldDefaults {
    val ALL: Map<String, Any> = mapOf(
        // The carousel
        "appCatalogsOn" to false, "artChoice" to "best", "badgeKinds" to "res,hdr,rel,audio,size,addon", "badgePlace" to "facts", "badgeStyle" to "outline", "comfyImdb" to false, "comfyPos" to "cl",
        "continueJump" to true, "continueMode" to "first", "dotsMode" to "liquid", "dotsScale" to 0.8f, "heroButtonLook" to "theme", "heroButtons" to "apple", "heroLayout" to "compact", "heroPlus" to false,
        "homeFirstSlide" to true, "playAtOnce" to false, "shadeStrength" to 100, "shadeTint" to false, "srcBadges" to false, "synopsisScale" to 1f, "titleScale" to 0.6f, "trailerVolume" to 50,
        // The dock and the look
        "dockStrip" to true, "folderPos" to -1, "blurRadius" to 8, "boldText" to false, "focusColor" to false, "fontFace" to "inter", "glow" to "color", "glowSize" to 1.6f, "refraction" to 10,
        "skinAlpha" to 0.4f, "skinColor" to "none", "skinPlain" to true, "textSize" to 100, "tileZoom" to "tile", "tilesEverywhere" to false, "tilesFill" to true, "tilesGap" to 17, "tilesGlowAmount" to 1f,
        "tilesPanel" to false, "tilesShape" to "square", "tilesSheenAmount" to 1f, "tilesSize" to 1f,
        // The menu
        "menuAsk" to true, "menuHello" to false, "menuPhone" to true, "menuScale" to 0.95f, "menuSearch" to true, "menuSleep" to false, "menuTrailer" to true, "menuRowOrder" to "",
        "menuOrder" to "profile\ninputs\nlibrary\napps\nsearch\nwidgets\ncamera\nsliders\nphone\nsleep\nrecents\ngear\nwifi\nbluetooth\nsaver\ntrailer\ntheme\nbackground\nvpn\nclean\nask",
        // Widgets
        "widgetsColor" to "", "widgetsDim" to 0.72f, "widgetsEdgeExit" to true, "widgetsLook" to "theme", "widgetsMotion" to "all", "widgetsScale" to 0.82f,
        // The background and the screensaver
        "bgButtons" to false, "bgClock" to true, "bgClockGlass" to 20, "bgClockOffset" to -0.06f, "bgClockStyle" to "theme", "bgImageShuffle" to true, "bgInfoSec" to 10, "bgShuffle" to false,
        "photoTopic" to "architecture", "pluginSettingsBtn" to true, "saverDownWidgets" to false, "saverLock" to true, "saverMusicVolume" to 50, "saverPhotoSec" to 15, "saverPhotoSource" to "",
        "saverSameVideo" to true, "saverSound" to 0,
        // The Library, the search, the apps' rows, music, the remote
        "catalogsNuvio" to false, "channelsBlurBri" to 110, "channelsGlowSize" to 1.4f, "channelsOn" to false, "homeLong" to "off", "libraryPlatformRows" to 1, "lyricsOn" to false, "posterBadgeSize" to 100,
        "posterBadgeStyle" to "light", "posterGenre" to true, "posterKinds" to "res,hdr", "posterYear" to true, "searchNuvioPlay" to false, "searchOrder" to "services", "searchShape" to "card",
    )

    /** The settings the one colour and *Selected icon* replaced (Settings.mergeColours makes the new ones from them). */
    val COLOUR = setOf("glassColor", "glassColorAmount", "tilesColor", "tilesGlassTint", "tilesAlpha")
    val FOCUS = setOf("focusPlate", "tilesFocus", "tilesRimIcon")

    /** The ones an older Glassio with [set] saved never set. (Its colour is left to the merge where it still has the old settings.) */
    fun missing(set: Set<String>): Map<String, Any> = ALL.filterKeys { it !in set && !(it == "skinColor" && COLOUR.any { k -> k in set }) }
}
