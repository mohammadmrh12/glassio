package com.glasslauncher.tv.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.draw.clip
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.glasslauncher.tv.Notice

/**
 * The alert over Glassio's other screens (Settings, the Library, the setup): the same card as on the home screen, its
 * glass frosted from the Settings page as every pop-up over Settings is.
 */
@Composable
fun NoticeHost() {
    val s = androidx.compose.ui.platform.LocalConfiguration.current.screenWidthDp / 960f
    val app = androidx.compose.ui.platform.LocalContext.current.applicationContext as com.glasslauncher.tv.GlassApp
    Box(Modifier.fillMaxSize()) { OverSettings { NoticeCard(app, s, Modifier.align(Alignment.TopEnd)) } }
}

/**
 * The alert on the home screen: the side menu's own panel ([SkinPanel] in the menu's look, darkened as the menu is),
 * reading the page behind it as the menu does, in the top right corner where the menu opens; the top bar under it fades.
 */
@Composable
internal fun NoticeCard(app: com.glasslauncher.tv.GlassApp, s: Float, modifier: Modifier) {
    val c0 = Notice.inApp.value
    val st = app.settings
    val light = st.menuStyle == "bow"
    val skin = TileSkin.forPanels()?.let { TileSkin.panel(it, light) }
    val ink = if (skin != null) TileSkin.ink(skin) else if (light) Color(0xFF111114) else Color.White
    val soft = ink.copy(alpha = 0.7f)
    // (No early exit among composables: nothing drawn while there is no alert.)
    // (It comes in as the menu does: from the right, growing a little from the top right corner, 260 ms.)
    val enter = androidx.compose.runtime.remember { androidx.compose.animation.core.Animatable(0f) }
    androidx.compose.runtime.LaunchedEffect(c0) { if (c0 != null) { enter.snapTo(0f); enter.animateTo(1f, androidx.compose.animation.core.tween(260, easing = androidx.compose.animation.core.FastOutSlowInEasing)) } }
    if (c0 != null) Box(modifier.padding(top = (14 * s).dp, end = (22 * s).dp).widthIn(max = (330 * s).dp)
        .graphicsLayer {
            alpha = enter.value
            translationX = (1f - enter.value) * 40 * s * density
            val k = 0.96f + 0.04f * enter.value; scaleX = k; scaleY = k
            transformOrigin = androidx.compose.ui.graphics.TransformOrigin(1f, 0f)
        }) {
        val c = c0
        // The side menu's own glass, corners and darkening (his photo): only as big as the alert.
        SkinPanel(Modifier, radius = (16 * s).dp, style = st.menuStyle, darken = 0.25f, darkInk = light) {
            // A game: as the Matches widget shows it, the title above, the scorer under.
            // (Smaller, his ask.)
            if (c.match != null) Column(Modifier.padding(horizontal = (9 * s).dp, vertical = (6 * s).dp).width((236 * s).dp)) {
                Text(c.head.uppercase(), color = soft, fontSize = (8.5f * s).sp, fontWeight = FontWeight.Bold, maxLines = 1)
                Plain(c.title, color = ink, fontSize = (12.5f * s).sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                MatchTile(c.match, s, ink, soft, st.clock24h, Modifier.fillMaxWidth().height((62 * s).dp).padding(vertical = (2 * s).dp), big = 1.6f)
                if (c.line.isNotBlank()) Plain(c.line, color = soft, fontSize = (9 * s).sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (c.alarm) Text("OK stops it", color = soft, fontSize = (7.5f * s).sp) else if (c.onOk != null) Text("OK opens it", color = soft, fontSize = (7.5f * s).sp)
            } else Column {
            c.photoSize?.let { (w, h) ->
                val p = androidx.compose.runtime.remember(c) { c.photo!!.asImageBitmap() }
                androidx.compose.foundation.Image(p, null, Modifier.align(Alignment.CenterHorizontally).padding(start = (6 * s).dp, top = (6 * s).dp, end = (6 * s).dp).size((w * s).dp, (h * s).dp).clip(androidx.compose.foundation.shape.RoundedCornerShape((10 * s).dp)),
                    contentScale = androidx.compose.ui.layout.ContentScale.FillBounds)
            }
            Row(Modifier.padding(horizontal = (9 * s).dp, vertical = (6 * s).dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy((7 * s).dp)) {
                for (p in c.pictures.filter { it.isNotBlank() }.take(2)) coil3.compose.AsyncImage(model = p, contentDescription = null, modifier = Modifier.size((24 * s).dp))
                Column {
                    Text(c.head.uppercase(), color = soft, fontSize = (8.5f * s).sp, fontWeight = FontWeight.Bold, maxLines = 1)
                    Plain(c.title, color = ink, fontSize = (12.5f * s).sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    if (c.line.isNotBlank()) Plain(c.line, color = soft, fontSize = (9 * s).sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    if (c.alarm) Text("OK stops it", color = soft, fontSize = (7.5f * s).sp) else if (c.onOk != null) Text("OK opens it", color = soft, fontSize = (7.5f * s).sp)
                }
            }
            }
        }
    }
}
