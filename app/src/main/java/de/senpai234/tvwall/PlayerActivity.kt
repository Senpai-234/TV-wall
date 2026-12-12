package de.senpai234.tvwall

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.SystemClock
import android.view.KeyEvent
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.annotation.OptIn
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.viewinterop.AndroidView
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
import coil3.compose.AsyncImage
import kotlinx.coroutines.delay
import java.io.File

/**
 * Fullscreen player for the sample, a single file or the whole library as a playlist.
 *
 * - Videos loop gaplessly (REPEAT_MODE_ONE). In a playlist a video repeats until at least
 *   the configured minimum time has passed and then moves on at the end of a pass, so short
 *   loops do not flicker by, and long videos play once. With loop off every video plays once.
 * - Images are shown for the configured time and cross-faded; with the slideshow off they
 *   only change with D-pad right.
 * - Sound, dimming and warm filter come from [Settings].
 * - Back closes the player, D-pad right skips to the next item.
 * - Files that cannot be played are skipped with a message; if nothing works the player closes.
 */
@OptIn(UnstableApi::class)
class PlayerActivity : ComponentActivity() {

    private lateinit var playerView: PlayerView
    private var player: ExoPlayer? = null

    private var playlist: List<File> = emptyList()
    private var index = 0
    private var sample = false
    private var itemStartedAt = 0L
    private var failuresInARow = 0
    private lateinit var settings: Settings

    /** The image currently shown, or null while a video plays. Drives the Compose layer. */
    private var currentImage by mutableStateOf<File?>(null)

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
        settings = app.settings.values.value
        when (intent.getStringExtra(EXTRA_MODE)) {
            MODE_ONE -> playlist = listOfNotNull(intent.getStringExtra(EXTRA_NAME)?.let { library.find(it)?.file })
            MODE_ALL -> {
                playlist = library.items.value.map { it.file }
                if (intent.getBooleanExtra(EXTRA_SHUFFLE, false)) playlist = playlist.shuffled()
            }
            else -> sample = true
        }
        if (!sample && playlist.isEmpty()) {
            Toast.makeText(this, R.string.player_nothing, Toast.LENGTH_LONG).show()
            finish()
            return
        }

        playerView = PlayerView(this).apply {
            useController = false
            resizeMode = AspectRatioFrameLayout.RESIZE_MODE_ZOOM
            setShutterBackgroundColor(android.graphics.Color.BLACK)
        }

        setContent {
            Box(Modifier.fillMaxSize().background(Color.Black)) {
                AndroidView(factory = { playerView }, modifier = Modifier.fillMaxSize())
                // Images lie above the video layer and fade into each other.
                Crossfade(targetState = currentImage, animationSpec = tween(settings.fadeMs), label = "image") { image ->
                    if (image != null) {
                        AsyncImage(
                            model = image,
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize().background(Color.Black),
                            onSuccess = { failuresInARow = 0 },
                            onError = { onItemFailed(image.name) },
                        )
                    }
                }
                // Filters lie above everything: warm tint first, then darkening.
                if (settings.warm) {
                    Box(Modifier.fillMaxSize().background(WARM.copy(alpha = settings.warmthPercent / 100f * MAX_WARM_ALPHA)))
                }
                if (settings.dim) {
                    Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = settings.dimPercent / 100f)))
                }
            }
            // Slideshow timer: restarts whenever the shown image changes.
            LaunchedEffect(currentImage) {
                if (settings.slideshow && currentImage != null && playlist.size > 1) {
                    delay(settings.imageSeconds * 1000L)
                    next()
                }
            }
        }
    }

    // Create the player in onStart and release it in onStop: frees the decoder as soon as
    // the app is in the background, which matters on the memory-limited Fire TV Cube.
    override fun onStart() {
        super.onStart()
        if (isFinishing) return
        val exo = ExoPlayer.Builder(this).build().apply {
            repeatMode = if (settings.loopVideos) Player.REPEAT_MODE_ONE else Player.REPEAT_MODE_OFF
            volume = if (settings.sound) settings.volumePercent / 100f else 0f
            addListener(object : Player.Listener {
                override fun onPlayerError(error: PlaybackException) {
                    onItemFailed(playlist.getOrNull(index)?.name, error.errorCodeName)
                }

                override fun onPositionDiscontinuity(
                    oldPosition: Player.PositionInfo,
                    newPosition: Player.PositionInfo,
                    reason: Int,
                ) {
                    // Fired when the loop wraps around: the right moment for a seamless switch.
                    if (reason == Player.DISCONTINUITY_REASON_AUTO_TRANSITION) {
                        failuresInARow = 0
                        if (playlist.size > 1 && SystemClock.elapsedRealtime() - itemStartedAt >= settings.minVideoSeconds * 1000L) next()
                    }
                }

                override fun onPlaybackStateChanged(state: Int) {
                    // Only reached with loop off: next item, or back to the menu for a single video.
                    if (state == Player.STATE_ENDED) {
                        failuresInARow = 0
                        if (playlist.size > 1) next() else finish()
                    }
                }

                override fun onRenderedFirstFrame() {
                    failuresInARow = 0
                }
            })
        }
        playerView.player = exo
        player = exo
        showCurrent()
    }

    override fun onStop() {
        if (::playerView.isInitialized) playerView.player = null
        player?.release()
        player = null
        super.onStop()
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean {
        if (keyCode == KeyEvent.KEYCODE_DPAD_RIGHT && playlist.size > 1) {
            next()
            return true
        }
        return super.onKeyDown(keyCode, event)
    }

    private fun next() {
        if (playlist.isEmpty()) return
        index = (index + 1) % playlist.size
        showCurrent()
    }

    private fun showCurrent() {
        val exo = player ?: return
        itemStartedAt = SystemClock.elapsedRealtime()
        if (sample) {
            play(exo, MediaItem.fromUri(RawResourceDataSource.buildRawResourceUri(R.raw.sample_loop)))
            return
        }
        val file = playlist[index]
        if (MediaLibrary.typeOf(file.name) == MediaLibrary.Type.VIDEO) {
            currentImage = null
            play(exo, MediaItem.fromUri(android.net.Uri.fromFile(file)))
        } else {
            exo.stop()
            exo.clearMediaItems()
            currentImage = file
        }
    }

    private fun play(exo: ExoPlayer, item: MediaItem) {
        exo.setMediaItem(item)
        exo.playWhenReady = true
        exo.prepare()
    }

    /** Broken or deleted file: tell the user, then skip it, or close if nothing is playable. */
    private fun onItemFailed(name: String?, detail: String? = null) {
        if (isFinishing) return
        val label = name ?: getString(R.string.player_sample)
        val text = if (detail != null) getString(R.string.player_error_detail, label, detail)
        else getString(R.string.player_error, label)
        Toast.makeText(this, text, Toast.LENGTH_LONG).show()
        failuresInARow++
        if (sample || playlist.size <= 1 || failuresInARow >= playlist.size) finish() else next()
    }

    companion object {
        private const val EXTRA_MODE = "mode"
        private const val EXTRA_NAME = "name"
        private const val EXTRA_SHUFFLE = "shuffle"
        private const val MODE_ONE = "one"
        private const val MODE_ALL = "all"

        private val WARM = Color(0xFFFF8A1E)
        /** Warm filter at 100 %: strong enough to cut blue light, video stays recognisable. */
        private const val MAX_WARM_ALPHA = 0.35f

        fun playSample(context: Context) = Intent(context, PlayerActivity::class.java)

        fun playOne(context: Context, name: String) = Intent(context, PlayerActivity::class.java)
            .putExtra(EXTRA_MODE, MODE_ONE).putExtra(EXTRA_NAME, name)

        fun playAll(context: Context, shuffle: Boolean) = Intent(context, PlayerActivity::class.java)
            .putExtra(EXTRA_MODE, MODE_ALL).putExtra(EXTRA_SHUFFLE, shuffle)
    }
}
