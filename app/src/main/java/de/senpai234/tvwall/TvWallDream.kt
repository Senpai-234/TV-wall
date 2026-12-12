package de.senpai234.tvwall

import android.os.Handler
import android.os.Looper
import android.service.dreams.DreamService
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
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
 * The screensaver: plays the chosen playlist (or all media, or the sample loop) with the
 * same engine and settings as the player. Any key on the remote ends it (non-interactive).
 *
 * The schedule is checked while it runs: at night it ends (the system then goes on as usual,
 * normally to standby), and when the evening starts or ends it switches the playlist.
 *
 * A DreamService is no Activity, so it provides the lifecycle that Compose needs itself.
 */
class TvWallDream : DreamService(), LifecycleOwner, SavedStateRegistryOwner {

    private val lifecycleRegistry = LifecycleRegistry(this)
    private val savedState = SavedStateRegistryController.create(this)
    override val lifecycle: Lifecycle get() = lifecycleRegistry
    override val savedStateRegistry: SavedStateRegistry get() = savedState.savedStateRegistry

    private var engine by mutableStateOf<WallEngine?>(null)
    private var phase = Schedule.Phase.DAY
    private var dreaming = false
    private var shown = false
    private val handler = Handler(Looper.getMainLooper())
    private val checkSchedule = object : Runnable {
        override fun run() {
            val now = Schedule.phase((application as TvWallApp).settings.values.value)
            if (now != phase) {
                if (now == Schedule.Phase.NIGHT) { finish(); return }
                engine?.stop()
                engine = newEngine(now)
                if (dreaming) engine?.start()
            }
            handler.postDelayed(this, Schedule.CHECK_MS)
        }
    }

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

        val now = Schedule.phase((application as TvWallApp).settings.values.value)
        // Night rest: do not start at all.
        if (now == Schedule.Phase.NIGHT) { finish(); return }
        engine = newEngine(now)

        val view = ComposeView(this).apply {
            setViewTreeLifecycleOwner(this@TvWallDream)
            setViewTreeSavedStateRegistryOwner(this@TvWallDream)
            // A new engine (evening starts or ends) replaces the old picture.
            setContent { engine?.let { e -> key(e) { e.Content() } } }
        }
        setContentView(view)
        handler.postDelayed(checkSchedule, Schedule.CHECK_MS)
    }

    private fun newEngine(now: Schedule.Phase): WallEngine {
        phase = now
        val app = application as TvWallApp
        val settings = Schedule.effective(app.settings.values.value, now)
        // Nothing playable: end the screensaver, the system then continues as usual.
        return WallEngine(this, settings, app.screensaverFiles(now), endless = true, onDone = ::finish)
    }

    override fun onDreamingStarted() {
        super.onDreamingStarted()
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_RESUME)
        dreaming = true
        engine?.start()
        // Upload portal stays reachable while the screensaver runs.
        if (!shown) {
            shown = true
            (application as TvWallApp).screenShown()
        }
    }

    override fun onDreamingStopped() {
        dreaming = false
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
        handler.removeCallbacks(checkSchedule)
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
