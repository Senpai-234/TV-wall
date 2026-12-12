package de.senpai234.tvwall

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.tv.material3.ListItem
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Surface
import androidx.tv.material3.Text

/**
 * Settings screen: Up/Down picks a setting, Left/Right or OK changes it, Back closes.
 * Each group has an on/off switch; while it is off its values are greyed out and skipped.
 */
class SettingsActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val app = application as TvWallApp
        val store = app.settings
        setContent {
            val s by store.values.collectAsState()
            val lists by app.playlists.lists.collectAsState()
            TvWallTheme(dark = s.darkMode) {
                SettingsScreen(s, lists, store::update)
            }
        }
    }
}

@Composable
private fun SettingsScreen(s: Settings, lists: List<Playlist>, update: ((Settings) -> Settings) -> Unit) {
    val res = LocalContext.current.resources
    val first = remember { FocusRequester() }
    fun duration(sec: Int) =
        if (sec < 60) res.getQuantityString(R.plurals.duration_seconds, sec, sec)
        else res.getQuantityString(R.plurals.duration_minutes, sec / 60, sec / 60)
    fun fade(ms: Int) = when {
        ms == 0 -> res.getString(R.string.settings_fade_none)
        ms < 1000 -> res.getString(R.string.settings_fade_half)
        else -> duration(ms / 1000)
    }
    fun percent(p: Int) = "$p %"
    fun extraDim(p: Int) = if (p == 0) res.getString(R.string.settings_off) else percent(p)
    val playlistIds = listOf(PlaylistStore.ALL) + lists.map { it.id }
    fun playlistName(id: String) =
        lists.firstOrNull { it.id == id }?.name ?: res.getString(R.string.settings_all_media)

    Surface(modifier = Modifier.fillMaxSize()) {
        Column(modifier = Modifier.padding(horizontal = 58.dp, vertical = 32.dp)) {
            Text(stringResource(R.string.settings_title), style = MaterialTheme.typography.headlineLarge)
            Text(
                stringResource(R.string.settings_hint),
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(16.dp))
            LazyColumn(
                verticalArrangement = Arrangement.spacedBy(6.dp),
                contentPadding = PaddingValues(bottom = 24.dp),
            ) {
                item {
                    // Moved here from the start screen, which now only has the side menu.
                    val context = LocalContext.current
                    ListItem(
                        selected = false,
                        onClick = { context.startActivity(Intent(context, ScreensaverActivity::class.java)) },
                        headlineContent = { Text(stringResource(R.string.settings_screensaver)) },
                        supportingContent = { Text(stringResource(R.string.settings_screensaver_desc)) },
                        trailingContent = { Text("›", style = MaterialTheme.typography.titleMedium) },
                    )
                }
                group(
                    title = R.string.settings_theme,
                    description = R.string.settings_theme_desc,
                    on = s.darkMode,
                    onLabel = R.string.settings_theme_dark,
                    offLabel = R.string.settings_theme_light,
                    toggle = { update { it.copy(darkMode = !it.darkMode) } },
                    modifier = Modifier.focusRequester(first),
                )
                group(
                    title = R.string.settings_slideshow,
                    description = R.string.settings_slideshow_desc,
                    on = s.slideshow,
                    toggle = { update { it.copy(slideshow = !it.slideshow) } },
                ) {
                    item {
                        StepRow(
                            stringResource(R.string.settings_image_duration), s.slideshow,
                            Settings.IMAGE_SECONDS, s.imageSeconds, ::duration,
                        ) { v -> update { it.copy(imageSeconds = v) } }
                    }
                    item {
                        StepRow(
                            stringResource(R.string.settings_fade), s.slideshow,
                            Settings.FADE_MS, s.fadeMs, ::fade,
                        ) { v -> update { it.copy(fadeMs = v) } }
                    }
                }
                group(
                    title = R.string.settings_loop,
                    description = R.string.settings_loop_desc,
                    on = s.loopVideos,
                    toggle = { update { it.copy(loopVideos = !it.loopVideos) } },
                ) {
                    item {
                        StepRow(
                            stringResource(R.string.settings_min_video), s.loopVideos,
                            Settings.MIN_VIDEO_SECONDS, s.minVideoSeconds, ::duration,
                        ) { v -> update { it.copy(minVideoSeconds = v) } }
                    }
                }
                group(
                    title = R.string.settings_sound,
                    description = R.string.settings_sound_desc,
                    on = s.sound,
                    toggle = { update { it.copy(sound = !it.sound) } },
                ) {
                    item {
                        StepRow(
                            stringResource(R.string.settings_volume), s.sound,
                            Settings.VOLUME_PERCENT, s.volumePercent, ::percent,
                        ) { v -> update { it.copy(volumePercent = v) } }
                    }
                }
                group(
                    title = R.string.settings_dim,
                    description = R.string.settings_dim_desc,
                    on = s.dim,
                    toggle = { update { it.copy(dim = !it.dim) } },
                ) {
                    item {
                        StepRow(
                            stringResource(R.string.settings_strength), s.dim,
                            Settings.DIM_PERCENT, s.dimPercent, ::percent,
                        ) { v -> update { it.copy(dimPercent = v) } }
                    }
                }
                group(
                    title = R.string.settings_warmth,
                    description = R.string.settings_warmth_desc,
                    on = s.warm,
                    toggle = { update { it.copy(warm = !it.warm) } },
                ) {
                    item {
                        StepRow(
                            stringResource(R.string.settings_strength), s.warm,
                            Settings.WARMTH_PERCENT, s.warmthPercent, ::percent,
                        ) { v -> update { it.copy(warmthPercent = v) } }
                    }
                }
                group(
                    title = R.string.settings_evening,
                    description = R.string.settings_evening_desc,
                    on = s.evening,
                    toggle = { update { it.copy(evening = !it.evening) } },
                ) {
                    item {
                        StepRow(
                            stringResource(R.string.settings_from), s.evening,
                            Settings.TIMES, s.eveningFrom, Schedule::label,
                        ) { v -> update { it.copy(eveningFrom = v) } }
                    }
                    item {
                        StepRow(
                            stringResource(R.string.settings_to), s.evening,
                            Settings.TIMES, s.eveningTo, Schedule::label,
                        ) { v -> update { it.copy(eveningTo = v) } }
                    }
                    item {
                        StepRow(
                            stringResource(R.string.settings_evening_playlist), s.evening,
                            playlistIds, s.eveningPlaylist, ::playlistName,
                        ) { v -> update { it.copy(eveningPlaylist = v) } }
                    }
                    item {
                        StepRow(
                            stringResource(R.string.settings_evening_dim), s.evening,
                            Settings.EVENING_DIM_PERCENT, s.eveningDimPercent, ::extraDim,
                        ) { v -> update { it.copy(eveningDimPercent = v) } }
                    }
                }
                group(
                    title = R.string.settings_night,
                    description = R.string.settings_night_desc,
                    on = s.night,
                    toggle = { update { it.copy(night = !it.night) } },
                ) {
                    item {
                        StepRow(
                            stringResource(R.string.settings_from), s.night,
                            Settings.TIMES, s.nightFrom, Schedule::label,
                        ) { v -> update { it.copy(nightFrom = v) } }
                    }
                    item {
                        StepRow(
                            stringResource(R.string.settings_to), s.night,
                            Settings.TIMES, s.nightTo, Schedule::label,
                        ) { v -> update { it.copy(nightTo = v) } }
                    }
                }
            }
        }
    }
    LaunchedEffect(Unit) { first.requestFocus() }
}

/** A group: its on/off row, followed by the rows that depend on it. */
internal fun LazyListScope.group(
    title: Int,
    description: Int,
    on: Boolean,
    toggle: () -> Unit,
    onLabel: Int = R.string.settings_on,
    offLabel: Int = R.string.settings_off,
    modifier: Modifier = Modifier,
    children: LazyListScope.() -> Unit = {},
) {
    item {
        SettingRow(
            title = stringResource(title),
            description = stringResource(description),
            value = stringResource(if (on) onLabel else offLabel),
            highlight = on,
            enabled = true,
            onLeft = toggle, onRight = toggle, onOk = toggle,
            modifier = modifier.padding(top = 10.dp),
        )
    }
    children()
}

/** A value of a group: Left/Right step without wrapping, OK cycles around. */
@Composable
internal fun <T> StepRow(
    title: String,
    enabled: Boolean,
    options: List<T>,
    current: T,
    label: (T) -> String,
    onChange: (T) -> Unit,
) {
    // A stored value that is not in the list (e.g. after an update) counts as the first one.
    val i = options.indexOf(current).coerceAtLeast(0)
    SettingRow(
        title = title,
        description = null,
        value = label(options[i]),
        highlight = false,
        enabled = enabled,
        onLeft = { if (i > 0) onChange(options[i - 1]) },
        onRight = { if (i < options.lastIndex) onChange(options[i + 1]) },
        onOk = { onChange(options[(i + 1) % options.size]) },
        // Indented under its switch.
        modifier = Modifier.padding(start = 40.dp),
    )
}

@Composable
internal fun SettingRow(
    title: String,
    description: String?,
    value: String,
    highlight: Boolean,
    enabled: Boolean,
    onLeft: () -> Unit,
    onRight: () -> Unit,
    onOk: () -> Unit,
    modifier: Modifier = Modifier,
) {
    ListItem(
        selected = false,
        enabled = enabled,
        onClick = { if (enabled) onOk() },
        headlineContent = { Text(title) },
        supportingContent = description?.let { { Text(it) } },
        trailingContent = {
            Text(
                "‹  $value  ›",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = if (highlight) FontWeight.Bold else FontWeight.Normal,
            )
        },
        modifier = modifier
            // Greyed out and skipped by the D-pad while its group is switched off.
            .alpha(if (enabled) 1f else 0.4f)
            .focusProperties { canFocus = enabled }
            // Left/Right change the value instead of moving the focus out of the list.
            .onPreviewKeyEvent { e ->
                when (e.key) {
                    Key.DirectionLeft -> { if (enabled && e.type == KeyEventType.KeyDown) onLeft(); true }
                    Key.DirectionRight -> { if (enabled && e.type == KeyEventType.KeyDown) onRight(); true }
                    else -> false
                }
            },
    )
}
