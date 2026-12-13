package com.glasslauncher.tv.ui

import com.glasslauncher.tv.GlassApp
import com.glasslauncher.tv.data.PjPlugins

/**
 * A wallpaper plugin's picture is behind the home screen and it is of something to open (a title's TMDB page, or an
 * action of the plugin's own): the carousel's buttons show over it ([PluginHeroButtons] in Hero.kt).
 */
internal fun pluginButtonsOn(app: GlassApp): Boolean {
    val st = app.settings
    // (The other backgrounds of your own, with their own switch: the settings button, which opens the menu's Background
    // page there, and the arrow to the next picture or video.)
    if (st.bgMode == "aerial" || (st.bgMode == "photos" && !st.photoSource.startsWith(PjPlugins.PREFIX)))
        return st.bgButtons && (st.pluginSettingsBtn || st.pluginNextBtn)
    if (!st.pluginButtons || st.bgMode != "photos") return false
    // (Also over a picture that is of no title: the arrow and the plugin's settings stay, so the buttons never go from
    // under the selection as the pictures change.)
    val p = com.glasslauncher.tv.data.Photos.current.value ?: return false
    // (With both of those switched off there are buttons only over a picture of something to open.)
    return st.pluginSettingsBtn || st.pluginNextBtn || p.action.isNotBlank() || (PjPlugins.tmdbOf(p.link) != null && st.tmdbToken.isNotBlank())
}
