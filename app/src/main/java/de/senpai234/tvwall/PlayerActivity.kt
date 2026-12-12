package de.senpai234.tvwall

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.view.KeyEvent
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import java.io.File

/**
 * Fullscreen player for the sample, a single file or the whole library as a playlist.
 * Playback itself is in [WallEngine]. Back closes the player, D-pad right skips to the next item.
 */
class PlayerActivity : ComponentActivity() {

    private var engine: WallEngine? = null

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
            MODE_ALL -> library.items.value.map { it.file }
                .let { if (intent.getBooleanExtra(EXTRA_SHUFFLE, false)) it.shuffled() else it }
            else -> emptyList() // sample loop
        }
        if (intent.getStringExtra(EXTRA_MODE) != null && playlist.isEmpty()) {
            Toast.makeText(this, R.string.player_nothing, Toast.LENGTH_LONG).show()
            finish()
            return
        }

        val e = WallEngine(this, app.settings.values.value, playlist, endless = false, onDone = ::finish)
        engine = e
        setContent { e.Content() }
    }

    override fun onStart() {
        super.onStart()
        if (!isFinishing) engine?.start()
    }

    override fun onStop() {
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
        private const val EXTRA_SHUFFLE = "shuffle"
        private const val MODE_ONE = "one"
        private const val MODE_ALL = "all"

        fun playSample(context: Context) = Intent(context, PlayerActivity::class.java)

        fun playOne(context: Context, name: String) = Intent(context, PlayerActivity::class.java)
            .putExtra(EXTRA_MODE, MODE_ONE).putExtra(EXTRA_NAME, name)

        fun playAll(context: Context, shuffle: Boolean) = Intent(context, PlayerActivity::class.java)
            .putExtra(EXTRA_MODE, MODE_ALL).putExtra(EXTRA_SHUFFLE, shuffle)
    }
}
