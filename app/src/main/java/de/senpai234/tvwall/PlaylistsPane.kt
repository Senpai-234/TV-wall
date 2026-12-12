package de.senpai234.tvwall

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Button
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.OutlinedButton
import androidx.tv.material3.Text

/**
 * Playlists: "All media" plus the user's own lists. A list can be played, shuffled, set as the
 * screensaver's list, renamed, deleted, and filled by ticking files ("Medien auswählen").
 */
@Composable
fun PlaylistsPane(app: TvWallApp, settings: Settings, focusOnStart: Boolean, onStartFocused: () -> Unit) {
    val context = LocalContext.current
    val items by app.library.items.collectAsState()
    val lists by app.playlists.lists.collectAsState()
    var selectedId by rememberSaveable { mutableStateOf(PlaylistStore.ALL) }
    var picking by rememberSaveable { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    val playFocus = remember { FocusRequester() }
    val allFocus = remember { FocusRequester() }
    var refocusAll by remember { mutableIntStateOf(0) }
    LaunchedEffect(refocusAll) { if (refocusAll > 0) runCatching { allFocus.requestFocus() } }

    // The selected list was deleted (e.g. in another screen): fall back to all media.
    val selected = lists.firstOrNull { it.id == selectedId }
    if (selectedId != PlaylistStore.ALL && selected == null) {
        selectedId = PlaylistStore.ALL
        picking = false
    }
    val isAll = selectedId == PlaylistStore.ALL
    val members = selected?.items.orEmpty()
    // Files of the list in its own order; deleted files are left out.
    val shown = if (isAll) items else members.mapNotNull { name -> items.firstOrNull { it.name == name } }
    val isDream = settings.dreamPlaylist == selectedId
    var name by remember(selectedId, selected?.name) { mutableStateOf(selected?.name.orEmpty()) }

    fun play(shuffle: Boolean) = context.startActivity(PlayerActivity.playList(context, selectedId, shuffle))

    Column {
        // The lists, side by side. Every item has a key: when items before it come or go, the
        // focused button stays the same object and keeps the focus.
        LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp), contentPadding = PaddingValues(vertical = 4.dp)) {
            item(key = "all") {
                Chip(stringResource(R.string.pl_all, items.size), selected = isAll, Modifier.focusRequester(allFocus)) {
                    selectedId = PlaylistStore.ALL; picking = false; confirmDelete = false
                }
            }
            items(lists, key = { it.id }) { p ->
                Chip("${p.name} (${p.items.count { n -> items.any { it.name == n } }})", selected = p.id == selectedId) {
                    selectedId = p.id; picking = false; confirmDelete = false
                }
            }
            item(key = "new") {
                OutlinedButton(onClick = {
                    selectedId = app.playlists.create(context.getString(R.string.pl_default_name))
                    // A new list starts empty: go straight to picking its files.
                    picking = true
                    confirmDelete = false
                }) { OneLine("+  " + stringResource(R.string.pl_new)) }
            }
        }
        Spacer(Modifier.height(12.dp))

        // What can be done with the selected list. Buttons that change with OK (choose media /
        // done, delete / really delete) stay the same button with another label.
        LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp), contentPadding = PaddingValues(vertical = 4.dp)) {
            if (!picking) {
                item(key = "play") {
                    Button(
                        onClick = {
                            when {
                                items.isEmpty() -> context.startActivity(PlayerActivity.playSample(context))
                                shown.isNotEmpty() -> play(false)
                            }
                        },
                        modifier = Modifier.focusRequester(playFocus),
                    ) {
                        OneLine("▶  " + stringResource(if (items.isEmpty()) R.string.home_play_sample else R.string.pl_play))
                    }
                }
                if (shown.size > 1) {
                    item(key = "shuffle") { Button(onClick = { play(true) }) { OneLine(stringResource(R.string.home_play_shuffle)) } }
                }
                if (items.isNotEmpty() && (isAll || shown.isNotEmpty())) {
                    item(key = "dream") {
                        OutlinedButton(onClick = { app.settings.update { it.copy(dreamPlaylist = selectedId) } }) {
                            OneLine(stringResource(if (isDream) R.string.pl_is_dream else R.string.pl_set_dream))
                        }
                    }
                }
            }
            if (!isAll) {
                item(key = "pick") {
                    SelectButton(stringResource(if (picking) R.string.pl_done else R.string.pl_pick), picking, onClick = { picking = !picking })
                }
                item(key = "rename") {
                    TextEntry(
                        value = name,
                        onValueChange = { name = it },
                        placeholder = stringResource(R.string.pl_rename),
                        onSubmit = { app.playlists.rename(selectedId, name) },
                        imeAction = ImeAction.Done,
                        modifier = Modifier.widthIn(min = 160.dp, max = 320.dp),
                    )
                }
                item(key = "delete") {
                    OutlinedButton(onClick = {
                        if (confirmDelete) {
                            app.playlists.delete(selectedId)
                            if (isDream) app.settings.update { it.copy(dreamPlaylist = PlaylistStore.ALL) }
                            selectedId = PlaylistStore.ALL
                            confirmDelete = false
                            // This button disappears with the list: continue on "All media".
                            refocusAll++
                        } else {
                            confirmDelete = true
                        }
                    }) { OneLine(stringResource(if (confirmDelete) R.string.pl_delete_confirm else R.string.pl_delete)) }
                }
            }
        }
        Spacer(Modifier.height(12.dp))

        when {
            items.isEmpty() -> Hint(stringResource(R.string.pl_library_empty))
            picking -> {
                Hint(stringResource(R.string.pl_pick_hint))
                Spacer(Modifier.height(8.dp))
                MediaGrid(items) { item ->
                    val inList = item.name in members
                    MediaCard(
                        item, app.library::thumbnail,
                        onClick = { app.playlists.toggle(selectedId, item.name) },
                        badge = if (inList) "✓" else null,
                        faded = !inList,
                    )
                }
            }
            shown.isEmpty() -> Hint(stringResource(R.string.pl_list_empty))
            else -> MediaGrid(shown) { item ->
                MediaCard(item, app.library::thumbnail, onClick = {
                    context.startActivity(PlayerActivity.playOne(context, item.name))
                })
            }
        }
    }

    // When the app opens: start on the play button, so OK right away starts the wallpaper.
    // Not when coming back via the side menu, the focus stays there.
    LaunchedEffect(Unit) {
        if (focusOnStart) {
            runCatching { playFocus.requestFocus() }
            onStartFocused()
        }
    }
}

@Composable
private fun MediaGrid(files: List<MediaFile>, card: @Composable (MediaFile) -> Unit) {
    LazyVerticalGrid(
        columns = GridCells.Adaptive(minSize = 180.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
        contentPadding = PaddingValues(bottom = 16.dp),
    ) {
        items(files, key = { it.name }) { card(it) }
    }
}

/** A selectable list name: filled when selected. */
@Composable
private fun Chip(text: String, selected: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) =
    SelectButton(text, selected, onClick, modifier)
