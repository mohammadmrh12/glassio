package com.glasslauncher.tv.ui

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import coil3.compose.AsyncImage
import com.glasslauncher.tv.GlassApp
import com.glasslauncher.tv.data.AppSignIn
import com.glasslauncher.tv.data.AppSources
import com.glasslauncher.tv.data.Bg
import com.glasslauncher.tv.data.I18n
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/** The Store icon in the dock (GitHub build): the apps of Settings → *Get apps* as cards with their own pictures. */
object StoreUi {
    const val DOCK_PKG = "store:all"

    /** What a source's row or card says: installed or not, the newest release ([rels] null: still being asked). */
    fun state(ctx: Context, src: AppSources.Source, rels: Map<String, AppSources.Release?>?): String {
        val have = AppSources.version(ctx, src.pkg)
        val rel = rels?.get(src.pkg)
        return when {
            have == null && src.alt.any { AppSources.version(ctx, it) != null } -> "Installed from Google Play"
            rel == null -> if (have != null) "Installed" else if (rels == null) "" else "Not found"
            have == null -> "Install " + rel.version
            AppSources.same(have, rel.version) -> "Up to date"
            else -> "Update to " + rel.version
        }
    }

    /** Installs or updates [src]; goes on when the page it was asked from is closed. */
    fun install(app: GlassApp, src: AppSources.Source) = Bg.io("glass-store") {
        val have = AppSources.version(app, src.pkg)
        AppSources.install(app, src) { f -> app.updater.installWithPackageInstaller(f, own = false) }
        app.apps.reload()
        if (AppSources.version(app, src.pkg) != have) {
            toast(app, I18n.say("{n} is on the TV now", src.name))
            // (A Nuvio or Stremio app new on the TV: signed in with this TV's account right away.)
            AppSignIn.afterInstall(app, src.pkg, src.name, have == null) { line -> toast(app, line) }
        }
    }

    /** OK while [src] is being got: it stops. */
    fun cancel(ctx: Context, src: AppSources.Source) { if (!AppSources.cancel(ctx, src)) toast(ctx, "Too late to cancel: the update is being installed") }

    /** A shopping bag, drawn like the Search icon. */
    fun dockIcon(): android.graphics.Bitmap {
        val w = 640; val h = 360
        val b = android.graphics.Bitmap.createBitmap(w / 2, h / 2, android.graphics.Bitmap.Config.ARGB_8888)
        val c = android.graphics.Canvas(b).apply { scale(0.5f, 0.5f) }
        val p = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFFFFFFF.toInt(); style = android.graphics.Paint.Style.STROKE
            strokeWidth = 15f; strokeCap = android.graphics.Paint.Cap.ROUND; strokeJoin = android.graphics.Paint.Join.ROUND }
        val x = w / 2f; val top = h * 0.37f; val low = h * 0.76f
        c.drawPath(android.graphics.Path().apply { moveTo(x - h * 0.19f, top); lineTo(x + h * 0.19f, top); lineTo(x + h * 0.225f, low); lineTo(x - h * 0.225f, low); close() }, p)
        c.drawArc(x - h * 0.095f, top - h * 0.13f, x + h * 0.095f, top + h * 0.13f, 180f, 180f, false, p)
        return b
    }
}

/** The Store's window (OK on its icon). */
class StoreDialog : DialogState

@Composable
internal fun StoreDialogView(onDismiss: () -> Unit) {
    val s = LocalScale.current
    val ctx = LocalContext.current
    val app = ctx.applicationContext as GlassApp
    val doing by AppSources.status.collectAsState()
    // (Read so the cards follow an app installed or removed meanwhile.)
    val apps by app.apps.apps.collectAsState()
    val rels by produceState<Map<String, AppSources.Release?>?>(null) { value = withContext(Dispatchers.IO) { AppSources.releaseAll(ctx) } }
    // (Back from Android's own installer: an update changes no app of the list.)
    val front by inFront()
    val first = remember { FocusRequester() }
    GlassDialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        val dv = LocalView.current
        LaunchedEffect(Unit) { (dv.parent as? DialogWindowProvider)?.window?.setDimAmount(0.2f) }
        val env = lightsEnv(app.settings)
        CompositionLocalProvider(LocalGlassEnv provides env, LocalGlassEnvRef provides rememberUpdatedState(env)) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                GlassPanel(Modifier.width((676 * s).dp), radius = (22 * s).dp, style = "liquid", darken = 0.1f) {
                    Column(Modifier.fillMaxWidth().padding((16 * s).dp)) {
                        Row(verticalAlignment = Alignment.Bottom, modifier = Modifier.padding(start = (6 * s).dp)) {
                            Text("Store", color = Color.White, fontSize = (16 * s).sp, fontWeight = FontWeight.SemiBold)
                            Spacer(Modifier.width((10 * s).dp))
                            Text(if (doing.any { !it.value.startsWith("Failed") }) "OK again cancels" else "From their makers' own pages", color = Color.White.copy(alpha = 0.7f), fontSize = (10.5f * s).sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        Spacer(Modifier.height((8 * s).dp))
                        Column(Modifier.heightIn(max = (420 * s).dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy((4 * s).dp)) {
                            AppSources.SOURCES.chunked(4).forEachIndexed { r, line ->
                                Row(horizontalArrangement = Arrangement.spacedBy((4 * s).dp)) {
                                    line.forEachIndexed { i, src ->
                                        val now = doing[src.pkg]
                                        val state = remember(apps, rels, now, front) { StoreUi.state(ctx, src, rels) }
                                        StoreCard(src, now ?: state, state, s, Modifier.weight(1f).let { if (r == 0 && i == 0) it.focusRequester(first) else it }) {
                                            if (now != null && !now.startsWith("Failed")) { if (now != "Cancelling…") StoreUi.cancel(ctx, src); return@StoreCard }
                                            // (Nothing to get: opened, like an app of the dock.)
                                            val here = apps.firstOrNull { it.pkg == src.pkg || it.pkg in src.alt }
                                            if (here == null || state.startsWith("Update ")) StoreUi.install(app, src)
                                            else { onDismiss(); AppLock.open(app, ctx, here) }
                                        }
                                    }
                                    repeat(4 - line.size) { Spacer(Modifier.weight(1f)) }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
    LaunchedEffect(Unit) { repeat(10) { delay(40); if (runCatching { first.requestFocus() }.getOrDefault(false)) return@LaunchedEffect } }
}

@Composable
private fun StoreCard(src: AppSources.Source, line: String, state: String, s: Float, modifier: Modifier, onClick: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    var icon by remember { mutableStateOf(false) }
    var there by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape((14 * s).dp)
    Column(modifier.clip(shape).background(Color.White.copy(alpha = if (focused) 0.2f else 0f))
        .border((1.4f * s).dp, Color.White.copy(alpha = if (focused) 0.9f else 0f), shape)
        .onFocusChanged { focused = it.isFocused }.tvPress(onClick = onClick).padding((7 * s).dp)) {
        Box(Modifier.fillMaxWidth().aspectRatio(16f / 9).clip(RoundedCornerShape((9 * s).dp)).background(Color(0xFF12151D)), contentAlignment = Alignment.Center) {
            // (Until its picture is there, or when its maker moved it: the name.)
            if (!there) Plain(src.name, color = Color.White, fontSize = (13 * s).sp, fontWeight = FontWeight.SemiBold)
            // (A banner fills the plate; a square icon stands in its middle.)
            AsyncImage(model = src.art, contentDescription = null, contentScale = ContentScale.Fit,
                onSuccess = { there = true; icon = it.result.image.let { m -> m.width < m.height * 1.5f } },
                modifier = Modifier.fillMaxSize().padding(if (icon) (14 * s).dp else 0.dp))
        }
        Plain(src.name, color = Color.White, fontSize = (12 * s).sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(start = (3 * s).dp, top = (5 * s).dp))
        Text(line.ifBlank { "…" }, color = when {
            line.startsWith("Failed") -> Color(0xFFFF9A8F)
            state.startsWith("Update ") -> Color(0xFF8FD0FF)
            else -> Color.White.copy(alpha = if (state.startsWith("Install ")) 0.95f else 0.65f)
        }, fontSize = (10 * s).sp, fontWeight = FontWeight.Medium, maxLines = if (line.startsWith("Failed")) 2 else 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(start = (3 * s).dp))
    }
}
