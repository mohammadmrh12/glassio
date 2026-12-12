package com.glasslauncher.tv.ui

import com.glasslauncher.tv.GlassApp
import com.glasslauncher.tv.data.PjPlugins

/**
 * A wallpaper plugin's picture is behind the home screen and it is of something to open (a title's TMDB page, or an
 * action of the plugin's own): the carousel's buttons show over it ([PluginHeroButtons] in Hero.kt).
 */
internal fun pluginButtonsOn(app: GlassApp): Boolean {
    val st = app.settings
    if (!st.pluginButtons || st.bgMode != "photos" || !st.photoSource.startsWith(PjPlugins.PREFIX)) return false
    // (Also over a picture that is of no title: the arrow and the plugin's settings stay, so the buttons never go from
    // under the selection as the pictures change.)
    return com.glasslauncher.tv.data.Photos.current.value != null
}
