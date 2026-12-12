package de.senpai234.tvwall

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.KeyEvent
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import java.io.File

/**
 * Fullscreen player for the sample, a single file, a playlist or the screensaver's selection.
 * Playback itself is in [WallEngine]. Back closes the player, D-pad right skips to the next item.
 * Schedule: evening dimming (and the evening playlist in screensaver mode) switch in and out
 * while it plays; when the night rest begins the player closes. Started at night, it plays.
 */
class PlayerActivity : ComponentActivity() {

    private var engine by mutableStateOf<WallEngine?>(null)
    private var files: List<File> = emptyList()
    private var screensaverMode = false
    private var phase = Schedule.Phase.DAY
    private var started = false
    private val handler = Handler(Looper.getMainLooper())
    private val checkSchedule = object : Runnable {
        override fun run() {
            val now = Schedule.phase((application as TvWallApp).settings.values.value)
            if (now != phase) {
                if (now == Schedule.Phase.NIGHT) { finish(); return }
                engine?.stop()
                engine = newEngine(now)
                if (started) engine?.start()
            }
            handler.postDelayed(this, Schedule.CHECK_MS)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        WindowInsetsControllerCompat(window, window.decorView).apply {
            hide(WindowInsetsCompat.Type.systemBars())
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        }

        val app = application as TvWallApp
        val library = app.library
        val playlist: List<File> = when (intent.getStringExtra(EXTRA_MODE)) {
            MODE_ONE -> listOfNotNull(intent.getStringExtra(EXTRA_NAME)?.let { library.find(it)?.file })
            MODE_LIST -> app.playlists.files(intent.getStringExtra(EXTRA_LIST) ?: PlaylistStore.ALL)
                .let { if (intent.getBooleanExtra(EXTRA_SHUFFLE, false)) it.shuffled() else it }
            MODE_SCREENSAVER -> app.screensaverFiles()
            else -> emptyList() // sample loop
        }
        val mode = intent.getStringExtra(EXTRA_MODE)
        if (mode != null && mode != MODE_SCREENSAVER && playlist.isEmpty()) {
            Toast.makeText(this, R.string.player_nothing, Toast.LENGTH_LONG).show()
            finish()
            return
        }

        files = playlist
        screensaverMode = mode == MODE_SCREENSAVER
        engine = newEngine(Schedule.phase(app.settings.values.value))
        // A new engine (evening starts or ends) replaces the old picture.
        setContent { engine?.let { e -> key(e) { e.Content() } } }
    }

    private fun newEngine(now: Schedule.Phase): WallEngine {
        phase = now
        val app = application as TvWallApp
        val playlist = if (screensaverMode) app.screensaverFiles(now) else files
        val settings = Schedule.effective(app.settings.values.value, now)
        return WallEngine(this, settings, playlist, endless = false, onDone = ::finish)
    }

    override fun onStart() {
        super.onStart()
        if (isFinishing) return
        started = true
        engine?.start()
        handler.postDelayed(checkSchedule, Schedule.CHECK_MS)
    }

    override fun onStop() {
        started = false
        handler.removeCallbacks(checkSchedule)
        engine?.stop()
        super.onStop()
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean {
        val e = engine
        if (keyCode == KeyEvent.KEYCODE_DPAD_RIGHT && e != null && e.canSkip) {
            e.next()
            return true
        }
        return super.onKeyDown(keyCode, event)
    }

    companion object {
        private const val EXTRA_MODE = "mode"
        private const val EXTRA_NAME = "name"
        private const val EXTRA_LIST = "list"
        private const val EXTRA_SHUFFLE = "shuffle"
        private const val MODE_ONE = "one"
        private const val MODE_LIST = "list"
        private const val MODE_SCREENSAVER = "screensaver"

        fun playSample(context: Context) = Intent(context, PlayerActivity::class.java)

        fun playOne(context: Context, name: String) = Intent(context, PlayerActivity::class.java)
            .putExtra(EXTRA_MODE, MODE_ONE).putExtra(EXTRA_NAME, name)

        /** [listId] [PlaylistStore.ALL] plays the whole library. */
        fun playList(context: Context, listId: String, shuffle: Boolean) = Intent(context, PlayerActivity::class.java)
            .putExtra(EXTRA_MODE, MODE_LIST).putExtra(EXTRA_LIST, listId).putExtra(EXTRA_SHUFFLE, shuffle)

        /** Exactly what the screensaver would show (sample loop if there is nothing). */
        fun playScreensaver(context: Context) = Intent(context, PlayerActivity::class.java)
            .putExtra(EXTRA_MODE, MODE_SCREENSAVER)
    }
}
