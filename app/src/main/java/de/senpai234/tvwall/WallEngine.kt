package de.senpai234.tvwall

import android.content.Context
import android.net.Uri
import android.os.SystemClock
import android.widget.Toast
import androidx.annotation.OptIn
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.viewinterop.AndroidView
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
 * The playback engine shared by the player screen and the screensaver.
 *
 * - Videos loop gaplessly (REPEAT_MODE_ONE). In a playlist a video repeats until at least
 *   the configured minimum time has passed and then moves on at the end of a pass, so short
 *   loops do not flicker by, and long videos play once. With loop off every video plays once.
 * - Images are shown for the configured time and cross-faded; with the slideshow off they
 *   only change with [next].
 * - Sound, dimming and warm filter come from [Settings].
 * - Files that cannot be played are skipped with a message; if nothing works [onDone] is called.
 *
 * @param playlist files to show; empty plays the bundled sample loop.
 * @param endless the screensaver must never end by itself: a single item that ends starts again.
 * @param onDone called when playback is over (single video played once, or nothing playable).
 */
@OptIn(UnstableApi::class)
class WallEngine(
    private val context: Context,
    private val settings: Settings,
    private val playlist: List<File>,
    private val endless: Boolean,
    private val onDone: () -> Unit,
) {
    private val sample = playlist.isEmpty()
    private var index = 0
    private var itemStartedAt = 0L
    private var failuresInARow = 0
    private var done = false
    private var player: ExoPlayer? = null

    private val playerView = PlayerView(context).apply {
        useController = false
        resizeMode = AspectRatioFrameLayout.RESIZE_MODE_ZOOM
        setShutterBackgroundColor(android.graphics.Color.BLACK)
    }

    /** The image currently shown, or null while a video plays. Drives the Compose layer. */
    private var currentImage by mutableStateOf<File?>(null)

    val canSkip get() = playlist.size > 1

    /** Fullscreen picture: video layer, images above it, then the filters. */
    @Composable
    fun Content() {
        Box(Modifier.fillMaxSize().background(Color.Black)) {
            AndroidView(factory = { playerView }, modifier = Modifier.fillMaxSize())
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
            // Warm tint first, then darkening.
            if (settings.warm) {
                Box(Modifier.fillMaxSize().background(WARM.copy(alpha = settings.warmthPercent / 100f * MAX_WARM_ALPHA)))
            }
            if (settings.dim) {
                Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = settings.dimPercent / 100f)))
            }
        }
        // Slideshow timer: restarts whenever the shown image changes.
        LaunchedEffect(currentImage) {
            if (settings.slideshow && currentImage != null && canSkip) {
                delay(settings.imageSeconds * 1000L)
                next()
            }
        }
    }

    /**
     * Creates the decoder. Call when the picture becomes visible and [stop] when it is hidden:
     * that frees the decoder at once, which matters on the memory-limited Fire TV Cube.
     */
    fun start() {
        if (player != null || done) return
        val exo = ExoPlayer.Builder(context).build().apply {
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
                        if (canSkip && SystemClock.elapsedRealtime() - itemStartedAt >= settings.minVideoSeconds * 1000L) next()
                    }
                }

                override fun onPlaybackStateChanged(state: Int) {
                    // Only reached with loop off: next item, start over, or done.
                    if (state == Player.STATE_ENDED) {
                        failuresInARow = 0
                        when {
                            canSkip -> next()
                            endless -> showCurrent()
                            else -> finish()
                        }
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

    fun stop() {
        playerView.player = null
        player?.release()
        player = null
    }

    fun next() {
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
            play(exo, MediaItem.fromUri(Uri.fromFile(file)))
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

    /** Broken or deleted file: tell the user, then skip it, or give up if nothing is playable. */
    private fun onItemFailed(name: String?, detail: String? = null) {
        if (done) return
        val label = name ?: context.getString(R.string.player_sample)
        val text = if (detail != null) context.getString(R.string.player_error_detail, label, detail)
        else context.getString(R.string.player_error, label)
        Toast.makeText(context, text, Toast.LENGTH_LONG).show()
        failuresInARow++
        if (!canSkip || failuresInARow >= playlist.size) finish() else next()
    }

    private fun finish() {
        if (done) return
        done = true
        stop()
        onDone()
    }

    private companion object {
        val WARM = Color(0xFFFF8A1E)
        /** Warm filter at 100 %: strong enough to cut blue light, video stays recognisable. */
        const val MAX_WARM_ALPHA = 0.35f
    }
}
