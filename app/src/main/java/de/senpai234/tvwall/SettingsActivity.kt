package de.senpai234.tvwall

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.tv.material3.ListItem
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Surface
import androidx.tv.material3.Text

/** Settings screen: Up/Down picks a setting, Left/Right or OK changes it, Back closes. */
class SettingsActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val store = (application as TvWallApp).settings
        setContent {
            val s by store.values.collectAsState()
            TvWallTheme(dark = s.darkMode) {
                SettingsScreen(s, store::update)
            }
        }
    }
}

@Composable
private fun SettingsScreen(s: Settings, update: ((Settings) -> Settings) -> Unit) {
    val res = LocalContext.current.resources
    val first = remember { FocusRequester() }
    val on = stringResource(R.string.settings_on)
    val off = stringResource(R.string.settings_off)
    fun duration(sec: Int) =
        if (sec < 60) res.getQuantityString(R.plurals.duration_seconds, sec, sec)
        else res.getQuantityString(R.plurals.duration_minutes, sec / 60, sec / 60)
    fun percent(p: Int, zero: String) = if (p == 0) zero else "$p %"

    Surface(modifier = Modifier.fillMaxSize()) {
        Column(modifier = Modifier.padding(horizontal = 58.dp, vertical = 40.dp)) {
            Text(stringResource(R.string.settings_title), style = MaterialTheme.typography.displaySmall)
            Text(
                stringResource(R.string.settings_hint),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(20.dp))
            LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                item {
                    ToggleRow(
                        title = stringResource(R.string.settings_theme),
                        description = stringResource(R.string.settings_theme_desc),
                        value = stringResource(if (s.darkMode) R.string.settings_theme_dark else R.string.settings_theme_light),
                        onToggle = { update { it.copy(darkMode = !it.darkMode) } },
                        modifier = Modifier.focusRequester(first),
                    )
                }
                item {
                    StepRow(
                        title = stringResource(R.string.settings_image_duration),
                        description = stringResource(R.string.settings_image_duration_desc),
                        options = Settings.IMAGE_SECONDS, current = s.imageSeconds, label = ::duration,
                        onChange = { v -> update { it.copy(imageSeconds = v) } },
                    )
                }
                item {
                    ToggleRow(
                        title = stringResource(R.string.settings_loop),
                        description = stringResource(R.string.settings_loop_desc),
                        value = if (s.loopVideos) on else off,
                        onToggle = { update { it.copy(loopVideos = !it.loopVideos) } },
                    )
                }
                if (s.loopVideos) {
                    item {
                        StepRow(
                            title = stringResource(R.string.settings_min_video),
                            description = stringResource(R.string.settings_min_video_desc),
                            options = Settings.MIN_VIDEO_SECONDS, current = s.minVideoSeconds, label = ::duration,
                            onChange = { v -> update { it.copy(minVideoSeconds = v) } },
                        )
                    }
                }
                item {
                    val mute = stringResource(R.string.settings_volume_muted)
                    StepRow(
                        title = stringResource(R.string.settings_volume),
                        description = stringResource(R.string.settings_volume_desc),
                        options = Settings.VOLUME_PERCENT, current = s.volumePercent, label = { percent(it, mute) },
                        onChange = { v -> update { it.copy(volumePercent = v) } },
                    )
                }
                item {
                    StepRow(
                        title = stringResource(R.string.settings_dim),
                        description = stringResource(R.string.settings_dim_desc),
                        options = Settings.DIM_PERCENT, current = s.dimPercent, label = { percent(it, off) },
                        onChange = { v -> update { it.copy(dimPercent = v) } },
                    )
                }
                item {
                    StepRow(
                        title = stringResource(R.string.settings_warmth),
                        description = stringResource(R.string.settings_warmth_desc),
                        options = Settings.WARMTH_PERCENT, current = s.warmthPercent, label = { percent(it, off) },
                        onChange = { v -> update { it.copy(warmthPercent = v) } },
                    )
                }
            }
        }
    }
    LaunchedEffect(Unit) { first.requestFocus() }
}

/** A setting with a list of values: Left/Right step without wrapping, OK cycles around. */
@Composable
private fun StepRow(
    title: String,
    description: String,
    options: List<Int>,
    current: Int,
    label: (Int) -> String,
    onChange: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    // A stored value that is not in the list (e.g. after an update) counts as the first one.
    val i = options.indexOf(current).coerceAtLeast(0)
    SettingRow(
        title, description, label(options[i]),
        onLeft = { if (i > 0) onChange(options[i - 1]) },
        onRight = { if (i < options.lastIndex) onChange(options[i + 1]) },
        onOk = { onChange(options[(i + 1) % options.size]) },
        modifier = modifier,
    )
}

@Composable
private fun ToggleRow(
    title: String,
    description: String,
    value: String,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier,
) = SettingRow(title, description, value, onToggle, onToggle, onToggle, modifier)

@Composable
private fun SettingRow(
    title: String,
    description: String,
    value: String,
    onLeft: () -> Unit,
    onRight: () -> Unit,
    onOk: () -> Unit,
    modifier: Modifier = Modifier,
) {
    ListItem(
        selected = false,
        onClick = onOk,
        headlineContent = { Text(title) },
        supportingContent = { Text(description) },
        trailingContent = { Text("‹  $value  ›", style = MaterialTheme.typography.titleMedium) },
        // Left/Right change the value instead of moving the focus out of the list.
        modifier = modifier.onPreviewKeyEvent { e ->
            when (e.key) {
                Key.DirectionLeft -> { if (e.type == KeyEventType.KeyDown) onLeft(); true }
                Key.DirectionRight -> { if (e.type == KeyEventType.KeyDown) onRight(); true }
                else -> false
            }
        },
    )
}
