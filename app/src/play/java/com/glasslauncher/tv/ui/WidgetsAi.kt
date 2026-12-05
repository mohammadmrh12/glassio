package com.glasslauncher.tv.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.ui.graphics.Color
import com.glasslauncher.tv.GlassApp

/** No *Your own widget* in the Play build: nothing makes one, and its kind isn't offered. */
object AiMaking {
    val reread = mutableStateMapOf<String, Int>()
    fun make(app: GlassApp, id: String, words: String) {}
    fun ask(app: GlassApp, initial: String, show: (DialogState?) -> Unit, onWords: (String) -> Unit) {}
    fun studio(app: GlassApp, show: (DialogState?) -> Unit, onWords: (String) -> Unit): DialogState? = null
}

internal fun aiOne(w: Widget): Boolean = false
internal fun aiOpen(app: GlassApp, w: Widget, close: () -> Unit): Boolean = false

internal fun aiOptions(app: GlassApp, w0: Widget, cur: () -> Widget, show: (DialogState?) -> Unit): List<PickRow> = emptyList()

@Composable
internal fun AiBody(app: GlassApp, w: Widget, s: Float, ink: Color, soft: Color, accent: Color) {}
