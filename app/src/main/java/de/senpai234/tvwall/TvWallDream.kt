package de.senpai234.tvwall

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

/**
 * The screensaver: plays the whole library (or the sample loop if it is empty) with the
 * same engine and settings as the player. Any key on the remote ends it (non-interactive).
 *
 * A DreamService is no Activity, so it provides the lifecycle that Compose needs itself.
 */
class TvWallDream : DreamService(), LifecycleOwner, SavedStateRegistryOwner {

    private val lifecycleRegistry = LifecycleRegistry(this)
    private val savedState = SavedStateRegistryController.create(this)
    override val lifecycle: Lifecycle get() = lifecycleRegistry
    override val savedStateRegistry: SavedStateRegistry get() = savedState.savedStateRegistry

    private var engine: WallEngine? = null
    private var shown = false

    override fun onCreate() {
        super.onCreate()
        savedState.performRestore(null)
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_CREATE)
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        isInteractive = false
        isFullscreen = true
        isScreenBright = true

        val app = application as TvWallApp
        val settings = app.settings.values.value
        val files = app.library.items.value.map { it.file }
        val playlist = if (settings.dreamShuffle) files.shuffled() else files
        // Nothing playable: end the screensaver, the system then continues as usual.
        val e = WallEngine(this, settings, playlist, endless = true, onDone = ::finish)
        engine = e

        val view = ComposeView(this).apply {
            setViewTreeLifecycleOwner(this@TvWallDream)
            setViewTreeSavedStateRegistryOwner(this@TvWallDream)
            setContent { e.Content() }
        }
        setContentView(view)
    }

    override fun onDreamingStarted() {
        super.onDreamingStarted()
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_RESUME)
        engine?.start()
        // Upload portal stays reachable while the screensaver runs.
        if (!shown) {
            shown = true
            (application as TvWallApp).screenShown()
        }
    }

    override fun onDreamingStopped() {
        engine?.stop()
        if (lifecycleRegistry.currentState.isAtLeast(Lifecycle.State.RESUMED)) {
            lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_PAUSE)
        }
        if (shown) {
            shown = false
            (application as TvWallApp).screenHidden()
        }
        super.onDreamingStopped()
    }

    override fun onDetachedFromWindow() {
        engine?.stop()
        engine = null
        super.onDetachedFromWindow()
    }

    override fun onDestroy() {
        if (shown) {
            shown = false
            (application as TvWallApp).screenHidden()
        }
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_DESTROY)
        super.onDestroy()
    }
}
