package de.senpai234.tvwall

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** User settings. Defaults: dark UI, 10 s per image, videos loop, muted, no filters. */
data class Settings(
    val darkMode: Boolean = true,
    val imageSeconds: Int = 10,
    val loopVideos: Boolean = true,
    /** In a playlist a looping video repeats until this much time has passed. */
    val minVideoSeconds: Int = 60,
    val volumePercent: Int = 0,
    val dimPercent: Int = 0,
    val warmthPercent: Int = 0,
) {
    companion object {
        // The values each setting can take; the settings screen steps through them.
        val IMAGE_SECONDS = listOf(5, 10, 15, 30, 60, 120, 300, 600)
        val MIN_VIDEO_SECONDS = listOf(30, 60, 120, 300, 600, 1800)
        val VOLUME_PERCENT = (0..100 step 10).toList()
        val DIM_PERCENT = (0..80 step 10).toList()
        val WARMTH_PERCENT = (0..100 step 10).toList()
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
            .putInt(IMAGE, s.imageSeconds)
            .putBoolean(LOOP, s.loopVideos)
            .putInt(MIN_VIDEO, s.minVideoSeconds)
            .putInt(VOLUME, s.volumePercent)
            .putInt(DIM, s.dimPercent)
            .putInt(WARMTH, s.warmthPercent)
            .apply()
        _values.value = s
    }

    private fun load(): Settings {
        val d = Settings()
        return Settings(
            darkMode = prefs.getBoolean(DARK, d.darkMode),
            imageSeconds = prefs.getInt(IMAGE, d.imageSeconds),
            loopVideos = prefs.getBoolean(LOOP, d.loopVideos),
            minVideoSeconds = prefs.getInt(MIN_VIDEO, d.minVideoSeconds),
            volumePercent = prefs.getInt(VOLUME, d.volumePercent),
            dimPercent = prefs.getInt(DIM, d.dimPercent),
            warmthPercent = prefs.getInt(WARMTH, d.warmthPercent),
        )
    }

    private companion object {
        const val DARK = "dark_mode"
        const val IMAGE = "image_seconds"
        const val LOOP = "loop_videos"
        const val MIN_VIDEO = "min_video_seconds"
        const val VOLUME = "volume_percent"
        const val DIM = "dim_percent"
        const val WARMTH = "warmth_percent"
    }
}
