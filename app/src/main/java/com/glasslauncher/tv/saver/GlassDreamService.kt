package com.glasslauncher.tv.saver

import android.service.dreams.DreamService
import androidx.compose.ui.platform.ComposeView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.savedstate.SavedStateRegistry
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import com.glasslauncher.tv.GlassApp

/**
 * Glassio as the TV's own screensaver (Settings > Screensaver > "Glassio is the TV screensaver"): the TV starts it
 * when idle in any app, not only on the home screen. It shows exactly what Glassio's screensaver shows.
 */
class GlassDreamService : DreamService(), LifecycleOwner, SavedStateRegistryOwner {
    companion object {
        /**
         * The screensaver the TV is showing now (Glassio's). Home is taken by the Home button service before it
         * reaches the screensaver: Glassio then opened under it and nothing seemed to happen (in Stremio, 2026-11-25).
         * The service ends it first ([HomeKeyService]).
         */
        @Volatile var current: GlassDreamService? = null
    }

    private val registry = LifecycleRegistry(this)
    private val saved = SavedStateRegistryController.create(this)
    override val lifecycle: Lifecycle get() = registry
    override val savedStateRegistry: SavedStateRegistry get() = saved.savedStateRegistry

    override fun onCreate() {
        super.onCreate()
        saved.performRestore(null)
        registry.currentState = Lifecycle.State.CREATED
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        // Interactive: ◀ ▶ change the video and OK shows / hides the info; any other key wakes the TV.
        isInteractive = true
        isFullscreen = true
        isScreenBright = true
        val app = application as GlassApp
        val view = ComposeView(this).apply {
            setViewTreeLifecycleOwner(this@GlassDreamService)
            setViewTreeSavedStateRegistryOwner(this@GlassDreamService)
            setContent { com.glasslauncher.tv.ui.GlassType { SaverContent(app) } }
        }
        window?.decorView?.let { it.setViewTreeLifecycleOwner(this); it.setViewTreeSavedStateRegistryOwner(this) }
        setContentView(view)
    }

    override fun onDetachedFromWindow() { if (current === this) current = null; super.onDetachedFromWindow() }

    override fun dispatchKeyEvent(event: android.view.KeyEvent): Boolean {
        val k = event.keyCode
        if (SaverControl.popOpen.value) return super.dispatchKeyEvent(event)
        SaverControl.afterOpen = { runCatching { wakeUp() } }
        if (SaverControl.onKey(event, (application as com.glasslauncher.tv.GlassApp).settings)) return true
        if (event.action == android.view.KeyEvent.ACTION_DOWN) wakeUp()
        return true
    }
    // A mouse: a press, the wheel or the pointer really moved wakes the TV (an air mouse trembles; the pointer comes in after
    // a click). A press is a touch event here (the screensaver takes keys: its window gets them).
    @Volatile private var dreamAt = 0L
    private val wake by lazy { com.glasslauncher.tv.ui.PointerWake(40 * resources.displayMetrics.density) { dreamAt } }
    override fun dispatchGenericMotionEvent(event: android.view.MotionEvent): Boolean { if (wake.wakes(event)) wakeUp(); return true }
    override fun dispatchTouchEvent(event: android.view.MotionEvent): Boolean {
        if (com.glasslauncher.tv.ui.Touch.on) return super.dispatchTouchEvent(event)
        if (event.actionMasked == android.view.MotionEvent.ACTION_DOWN) wakeUp()
        return true
    }

    override fun onDreamingStarted() { super.onDreamingStarted(); current = this; dreamAt = android.os.SystemClock.uptimeMillis(); wake.reset(); if (registry.currentState.isAtLeast(Lifecycle.State.CREATED)) registry.currentState = Lifecycle.State.RESUMED }
    // (Android calls onDreamingStopped from onDestroy too, after the state is DESTROYED: moving back to CREATED then
    // threw and Glassio closed, #36.)
    override fun onDreamingStopped() {
        if (current === this) current = null
        if (registry.currentState.isAtLeast(Lifecycle.State.CREATED)) registry.currentState = Lifecycle.State.CREATED
        super.onDreamingStopped()
    }
    override fun onDestroy() { registry.currentState = Lifecycle.State.DESTROYED; super.onDestroy() }
}
