package de.senpai234.tvwall

import android.os.Bundle
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.annotation.OptIn
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.RawResourceDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView

/**
 * Fullscreen loop player. Plays the bundled sample muted and loops it with REPEAT_MODE_ONE,
 * which ExoPlayer handles gaplessly. Back (default behaviour) closes the activity.
 */
@OptIn(UnstableApi::class)
class PlayerActivity : ComponentActivity() {

    private lateinit var playerView: PlayerView
    private var player: ExoPlayer? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        WindowInsetsControllerCompat(window, window.decorView).apply {
            hide(WindowInsetsCompat.Type.systemBars())
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        }
        WindowCompat.setDecorFitsSystemWindows(window, false)

        playerView = PlayerView(this).apply {
            useController = false
            resizeMode = AspectRatioFrameLayout.RESIZE_MODE_ZOOM
            setShutterBackgroundColor(android.graphics.Color.BLACK)
            keepScreenOn = true
        }
        setContentView(playerView)
    }

    // Create the player in onStart and release it in onStop: frees the decoder as soon as
    // the app is in the background, which matters on the memory-limited Fire TV Cube.
    override fun onStart() {
        super.onStart()
        val exo = ExoPlayer.Builder(this).build().apply {
            repeatMode = Player.REPEAT_MODE_ONE
            volume = 0f // default: muted
            addListener(object : Player.Listener {
                override fun onPlayerError(error: PlaybackException) = showErrorAndClose(error)
            })
            setMediaItem(MediaItem.fromUri(RawResourceDataSource.buildRawResourceUri(R.raw.sample_loop)))
            playWhenReady = true
            prepare()
        }
        playerView.player = exo
        player = exo
    }

    override fun onStop() {
        playerView.player = null
        player?.release()
        player = null
        super.onStop()
    }

    private fun showErrorAndClose(error: PlaybackException) {
        Toast.makeText(
            this,
            getString(R.string.player_error, error.errorCodeName),
            Toast.LENGTH_LONG,
        ).show()
        finish()
    }
}
