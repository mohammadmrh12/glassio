package com.glasslauncher.tv.ui

/**
 * Makes every Compose state Glassio keeps outside a screen (in an `object`, or a value at the top of a file) as the
 * app starts, before anything is drawn.
 *
 * Such a holder is made the first time it is touched. Touched first while a screen was being drawn, its states
 * belonged to that drawing until it ended; another window drawing for the first time at that moment (the TV's
 * screensaver, the cameras' window, Recent apps) read them and Glassio closed: "Reading a state that was created
 * after the snapshot was taken or in a snapshot that has not yet been applied" (#39: a Fire TV on 4.4.2, a Xiaomi
 * MiTV on 4.6.1). Made here, they belong to no drawing. A new holder of states goes in this list.
 */
internal fun warmStates() {
    val all: List<Any> = listOf(
        // (Lyrics: not in the play build, so nothing of it is kept there.)
        PinUi, FolderQa, HeroNow, WidgetsUi, HueLight, HaCard, LaunchFx, WidgetsOverlay, com.glasslauncher.tv.data.OriginLink, SaverWidgets, com.glasslauncher.tv.Notice, com.glasslauncher.tv.data.Health, if (com.glasslauncher.tv.data.Store.PLAY) Unit else LyricsQa, if (com.glasslauncher.tv.data.Store.PLAY) Unit else com.glasslauncher.tv.data.Lyrics,
        com.glasslauncher.tv.data.AppCatalogs, com.glasslauncher.tv.data.Channels, com.glasslauncher.tv.data.I18n,
        com.glasslauncher.tv.data.NetState, com.glasslauncher.tv.data.NowPlaying, com.glasslauncher.tv.data.NuvioAvatars,
        com.glasslauncher.tv.data.PeerSync, com.glasslauncher.tv.data.Photos,
        com.glasslauncher.tv.saver.HomeSaver, com.glasslauncher.tv.saver.SaverControl, com.glasslauncher.tv.saver.SaverFrames,
        com.glasslauncher.tv.saver.TrailerSaver,
        AppLock, ChannelsUi, CustomBackground, Depth, GlassCache, GlassShape, GlassLook, GlassTint, InputsUi, LibTrace, MusicUi,
        PageGlass, PopAnchors, ProfilesUi, SaverGate, SaverTest, Scrims, SearchUi, SettingsGlass, Trailers, VideoFrames,
        VideoGlass, WhatsNew, com.glasslauncher.tv.MultiCamOverlay.open,
        // (Gemini's: Ask Glassio's window, Your own widget's making, the lyrics' translations.)
        AskUi, AiMaking, com.glasslauncher.tv.data.LyricsTr, Faces, com.glasslauncher.tv.data.BestSource, com.glasslauncher.tv.data.TitleExtras, com.glasslauncher.tv.data.SystemSetup, if (com.glasslauncher.tv.data.Store.PLAY) Unit else com.glasslauncher.tv.data.SourceFacts, if (com.glasslauncher.tv.data.Store.PLAY) Unit else com.glasslauncher.tv.data.BadgePack,
        // (Values at the top of a file: touching one makes them all for that file.)
        DebugHide, SettingsAskSearch, SettingsCovers, SettingsLoseFocus, topBarStates(), settingsStates(),
    )
    android.util.Log.d("Glassio", "States made at start: ${all.size}")
}
