package de.senpai234.tvwall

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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Button
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.OutlinedButton
import androidx.tv.material3.Surface
import androidx.tv.material3.Text

/**
 * What the screensaver shows: all media, one playlist, or files picked one by one.
 * The grid previews exactly those files; OK on a preview plays it (or, in "own selection",
 * ticks it on and off). The order (shuffled or as listed) is switched here too.
 */
class ScreensaverPickActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val app = application as TvWallApp
        setContent {
            val s by app.settings.values.collectAsState()
            TvWallTheme(dark = s.darkMode) { PickScreen(app, s) }
        }
    }
}

@Composable
private fun PickScreen(app: TvWallApp, s: Settings) {
    val context = LocalContext.current
    val items by app.library.items.collectAsState()
    val lists by app.playlists.lists.collectAsState()
    val first = remember { FocusRequester() }
    val picked = s.dreamPlaylist == Settings.DREAM_PICKED
    // A deleted playlist counts as "all media", as in the screensaver itself.
    val source = if (picked || lists.any { it.id == s.dreamPlaylist }) s.dreamPlaylist else PlaylistStore.ALL
    fun choose(id: String) = app.settings.update { it.copy(dreamPlaylist = id) }

    val preview: List<MediaFile> = when (source) {
        PlaylistStore.ALL -> items
        Settings.DREAM_PICKED -> items
        else -> lists.first { it.id == source }.items.mapNotNull { n -> items.firstOrNull { it.name == n } }
    }

    Surface(modifier = Modifier.fillMaxSize()) {
        Column(modifier = Modifier.padding(horizontal = 58.dp, vertical = 32.dp)) {
            Text(stringResource(R.string.ssp_title), style = MaterialTheme.typography.headlineMedium)
            Spacer(Modifier.height(12.dp))
            LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp), contentPadding = PaddingValues(vertical = 4.dp)) {
                item {
                    Choice(stringResource(R.string.pl_all, items.size), source == PlaylistStore.ALL, Modifier.focusRequester(first)) {
                        choose(PlaylistStore.ALL)
                    }
                }
                items(lists, key = { it.id }) { p ->
                    Choice(p.name, source == p.id) { choose(p.id) }
                }
                item {
                    val n = s.dreamFiles.count { name -> items.any { it.name == name } }
                    Choice(stringResource(R.string.ssp_picked, n), picked) { choose(Settings.DREAM_PICKED) }
                }
            }
            Spacer(Modifier.height(8.dp))
            LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp), contentPadding = PaddingValues(vertical = 4.dp)) {
                item {
                    OutlinedButton(onClick = { app.settings.update { it.copy(dreamShuffle = !it.dreamShuffle) } }) {
                        OneLine(stringResource(R.string.ss_order) + ": " +
                            stringResource(if (s.dreamShuffle) R.string.ss_order_shuffle else R.string.ss_order_list))
                    }
                }
                item {
                    Button(onClick = { context.startActivity(PlayerActivity.playScreensaver(context)) }) {
                        OneLine(stringResource(R.string.ss_test))
                    }
                }
            }
            Spacer(Modifier.height(10.dp))
            Hint(
                stringResource(
                    when {
                        items.isEmpty() -> R.string.ssp_empty_library
                        picked -> R.string.ssp_hint_picked
                        preview.isEmpty() -> R.string.ssp_empty_list
                        else -> R.string.ssp_hint
                    },
                ),
            )
            Spacer(Modifier.height(10.dp))
            LazyVerticalGrid(
                columns = GridCells.Adaptive(minSize = 180.dp),
                horizontalArrangement = Arrangement.spacedBy(16.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
                contentPadding = PaddingValues(bottom = 16.dp),
            ) {
                items(preview, key = { it.name }) { item ->
                    if (picked) {
                        val pos = s.dreamFiles.indexOf(item.name)
                        MediaCard(
                            item, app.library::thumbnail,
                            onClick = {
                                app.settings.update {
                                    it.copy(dreamFiles = if (item.name in it.dreamFiles) it.dreamFiles - item.name else it.dreamFiles + item.name)
                                }
                            },
                            // Number = position when played in order.
                            badge = if (pos >= 0) "✓ ${pos + 1}" else null,
                            faded = pos < 0,
                        )
                    } else {
                        MediaCard(item, app.library::thumbnail, onClick = {
                            context.startActivity(PlayerActivity.playOne(context, item.name))
                        })
                    }
                }
            }
        }
    }
    LaunchedEffect(Unit) { runCatching { first.requestFocus() } }
}

/** A selectable option: filled when selected. */
@Composable
private fun Choice(text: String, selected: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    if (selected) Button(onClick = onClick, modifier = modifier) { OneLine("✓  $text") }
    else OutlinedButton(onClick = onClick, modifier = modifier) {
        Text(text, maxLines = 1, softWrap = false, color = MaterialTheme.colorScheme.onSurface)
    }
}
