package de.senpai234.tvwall

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * User settings. Each group has an on/off switch; its values are kept while it is off, so
 * switching it on again restores them. Defaults: dark UI, slideshow 10 s, videos loop,
 * muted, no filters.
 */
data class Settings(
    val darkMode: Boolean = true,
    /** Off: images stay until the user presses ▶ on the remote. */
    val slideshow: Boolean = true,
    val imageSeconds: Int = 10,
    val fadeMs: Int = 1000,
    val loopVideos: Boolean = true,
    /** In a playlist a looping video repeats until this much time has passed. */
    val minVideoSeconds: Int = 60,
    val sound: Boolean = false,
    val volumePercent: Int = 50,
    val dim: Boolean = false,
    val dimPercent: Int = 30,
    val warm: Boolean = false,
    val warmthPercent: Int = 50,
    /** Screensaver plays the library in random order (off: in library order). */
    val dreamShuffle: Boolean = true,
    /** What the screensaver shows: [PlaylistStore.ALL], a playlist id, or [DREAM_PICKED]. */
    val dreamPlaylist: String = PlaylistStore.ALL,
    /** The files chosen one by one for the screensaver (used with [DREAM_PICKED]). */
    val dreamFiles: List<String> = emptyList(),
) {
    companion object {
        /** [dreamPlaylist] value: the screensaver shows [dreamFiles]. */
        const val DREAM_PICKED = "@picked"

        // The values each setting can take; the settings screen steps through them.
        val IMAGE_SECONDS = listOf(5, 10, 15, 30, 60, 120, 300, 600)
        val FADE_MS = listOf(0, 500, 1000, 2000, 3000)
        val MIN_VIDEO_SECONDS = listOf(30, 60, 120, 300, 600, 1800)
        val VOLUME_PERCENT = (10..100 step 10).toList()
        val DIM_PERCENT = (10..80 step 10).toList()
        val WARMTH_PERCENT = (10..100 step 10).toList()
    }
}

/** Keeps [Settings] in SharedPreferences and publishes changes, so open screens update at once. */
class SettingsStore(context: Context) {

    private val prefs = context.getSharedPreferences("settings", Context.MODE_PRIVATE)
    private val _values = MutableStateFlow(load())
    val values: StateFlow<Settings> = _values.asStateFlow()

    @Synchronized
    fun update(change: (Settings) -> Settings) {
        val s = change(_values.value)
        prefs.edit()
            .putBoolean(DARK, s.darkMode)
            .putBoolean(SLIDESHOW, s.slideshow)
            .putInt(IMAGE, s.imageSeconds)
            .putInt(FADE, s.fadeMs)
            .putBoolean(LOOP, s.loopVideos)
            .putInt(MIN_VIDEO, s.minVideoSeconds)
            .putBoolean(SOUND, s.sound)
            .putInt(VOLUME, s.volumePercent)
            .putBoolean(DIM_ON, s.dim)
            .putInt(DIM, s.dimPercent)
            .putBoolean(WARM_ON, s.warm)
            .putInt(WARMTH, s.warmthPercent)
            .putBoolean(DREAM_SHUFFLE, s.dreamShuffle)
            .putString(DREAM_PLAYLIST, s.dreamPlaylist)
            .putString(DREAM_FILES, s.dreamFiles.joinToString("\n"))
            .apply()
        _values.value = s
    }

    private fun load(): Settings {
        val d = Settings()
        // v0.3.0 had no on/off switches: there 0 % meant off.
        val volume = prefs.getInt(VOLUME, d.volumePercent)
        val dim = prefs.getInt(DIM, d.dimPercent)
        val warmth = prefs.getInt(WARMTH, d.warmthPercent)
        return Settings(
            darkMode = prefs.getBoolean(DARK, d.darkMode),
            slideshow = prefs.getBoolean(SLIDESHOW, d.slideshow),
            imageSeconds = prefs.getInt(IMAGE, d.imageSeconds),
            fadeMs = prefs.getInt(FADE, d.fadeMs),
            loopVideos = prefs.getBoolean(LOOP, d.loopVideos),
            minVideoSeconds = prefs.getInt(MIN_VIDEO, d.minVideoSeconds),
            sound = prefs.getBoolean(SOUND, volume > 0 && prefs.contains(VOLUME)),
            volumePercent = if (volume > 0) volume else d.volumePercent,
            dim = prefs.getBoolean(DIM_ON, dim > 0 && prefs.contains(DIM)),
            dimPercent = if (dim > 0) dim else d.dimPercent,
            warm = prefs.getBoolean(WARM_ON, warmth > 0 && prefs.contains(WARMTH)),
            warmthPercent = if (warmth > 0) warmth else d.warmthPercent,
            dreamShuffle = prefs.getBoolean(DREAM_SHUFFLE, d.dreamShuffle),
            dreamPlaylist = prefs.getString(DREAM_PLAYLIST, d.dreamPlaylist) ?: d.dreamPlaylist,
            dreamFiles = prefs.getString(DREAM_FILES, null).orEmpty().lines().filter { it.isNotBlank() },
        )
    }

    private companion object {
        const val DARK = "dark_mode"
        const val SLIDESHOW = "slideshow"
        const val IMAGE = "image_seconds"
        const val FADE = "fade_ms"
        const val LOOP = "loop_videos"
        const val MIN_VIDEO = "min_video_seconds"
        const val SOUND = "sound"
        const val VOLUME = "volume_percent"
        const val DIM_ON = "dim"
        const val DIM = "dim_percent"
        const val WARM_ON = "warm"
        const val WARMTH = "warmth_percent"
        const val DREAM_SHUFFLE = "dream_shuffle"
        const val DREAM_PLAYLIST = "dream_playlist"
        const val DREAM_FILES = "dream_files"
    }
}
