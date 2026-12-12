package de.senpai234.tvwall

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Button
import androidx.tv.material3.Card
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.OutlinedButton
import androidx.tv.material3.Text
import coil3.compose.AsyncImage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Web search: type a word (e.g. "Mercedes"), get videos or photos that fit a 16:9 TV.
 * OK on a result downloads it into the library; once it is there, OK plays it.
 */
@Composable
fun SearchPane(app: TvWallApp) {
    val context = LocalContext.current
    val hasKey by app.webSearch.hasKey.collectAsState()
    val portal by app.portal.collectAsState()
    val library by app.library.items.collectAsState()
    val downloads by app.downloader.states.collectAsState()
    val scope = rememberCoroutineScope()

    var query by rememberSaveable { mutableStateOf("") }
    var kind by rememberSaveable { mutableStateOf(WebSearch.Kind.VIDEOS) }
    val results = remember { mutableStateListOf<SearchResult>() }
    var page by remember { mutableStateOf(0) }
    var hasMore by remember { mutableStateOf(false) }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<WebSearch.Reason?>(null) }
    var searched by remember { mutableStateOf("") }

    fun load(next: Boolean) {
        val q = query.trim()
        if (q.isEmpty() || loading) return
        val p = if (next) page + 1 else 1
        loading = true
        error = null
        scope.launch {
            try {
                val r = withContext(Dispatchers.IO) { app.webSearch.search(q, kind, p) }
                if (!next) results.clear()
                // Pages can overlap when Pixabay's ranking changes in between.
                results.addAll(r.results.filter { new -> results.none { it.id == new.id && it.isVideo == new.isVideo } })
                page = p
                hasMore = r.hasMore
                searched = q
            } catch (e: WebSearch.SearchException) {
                error = e.reason
            } finally {
                loading = false
            }
        }
    }

    if (!hasKey) {
        KeyHelp(portal)
        return
    }

    Column {
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
            TextEntry(
                value = query,
                onValueChange = { query = it },
                placeholder = stringResource(R.string.search_placeholder),
                onSubmit = { load(false) },
                modifier = Modifier.widthIn(min = 260.dp, max = 420.dp),
            )
            Button(onClick = { load(false) }, enabled = query.isNotBlank()) { OneLine(stringResource(R.string.search_go)) }
            Spacer(Modifier.width(12.dp))
            KindButton(stringResource(R.string.search_videos), kind == WebSearch.Kind.VIDEOS) {
                if (kind != WebSearch.Kind.VIDEOS) { kind = WebSearch.Kind.VIDEOS; load(false) }
            }
            KindButton(stringResource(R.string.search_images), kind == WebSearch.Kind.IMAGES) {
                if (kind != WebSearch.Kind.IMAGES) { kind = WebSearch.Kind.IMAGES; load(false) }
            }
        }
        Spacer(Modifier.height(8.dp))
        // Pixabay asks to show where the results come from.
        Hint(stringResource(R.string.search_source))
        Spacer(Modifier.height(10.dp))

        when {
            error != null -> Hint(stringResource(searchErrorRes(error!!)))
            loading && results.isEmpty() -> Hint(stringResource(R.string.search_loading))
            searched.isEmpty() -> Hint(stringResource(R.string.search_intro))
            results.isEmpty() -> Hint(stringResource(R.string.search_nothing, searched))
        }

        LazyVerticalGrid(
            columns = GridCells.Adaptive(minSize = 200.dp),
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
            contentPadding = PaddingValues(bottom = 16.dp),
        ) {
            items(results, key = { (if (it.isVideo) "v" else "i") + it.id }) { r ->
                val inLibrary = library.any { it.name == r.fileName }
                ResultCard(r, inLibrary, downloads[r.downloadUrl]) {
                    if (inLibrary) context.startActivity(PlayerActivity.playOne(context, r.fileName))
                    else app.downloader.start(r.downloadUrl, r.fileName)
                }
            }
            if (hasMore && results.isNotEmpty()) {
                item(span = { GridItemSpan(maxLineSpan) }) {
                    Box(contentAlignment = Alignment.Center) {
                        OutlinedButton(onClick = { load(true) }, enabled = !loading) {
                            OneLine(stringResource(if (loading) R.string.search_loading else R.string.search_more))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun KindButton(text: String, selected: Boolean, onClick: () -> Unit) {
    if (selected) Button(onClick = onClick) { OneLine(text) }
    else OutlinedButton(onClick = onClick) { OneLine(text) }
}

@Composable
private fun ResultCard(r: SearchResult, inLibrary: Boolean, state: Downloader.State?, onClick: () -> Unit) {
    val badge = when {
        inLibrary -> stringResource(R.string.search_in_library)
        state is Downloader.State.Running ->
            if (state.total > 0) "${state.bytes * 100 / state.total} %" else stringResource(R.string.search_downloading)
        state is Downloader.State.Failed -> stringResource(R.string.search_failed)
        else -> null
    }
    Card(onClick = onClick) {
        Box(
            modifier = Modifier.fillMaxWidth().aspectRatio(16f / 9f).background(MaterialTheme.colorScheme.surfaceVariant),
        ) {
            AsyncImage(
                model = r.previewUrl,
                contentDescription = r.tags,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
            if (r.isVideo) Badge("▶ " + duration(r.seconds), Modifier.align(Alignment.BottomStart))
            if (badge != null) Badge(badge, Modifier.align(Alignment.TopEnd))
        }
        Text(
            listOfNotNull(
                r.tags.split(',').firstOrNull()?.trim()?.takeIf { it.isNotEmpty() },
                r.bytes.takeIf { it > 0 }?.let { formatBytes(it) },
                r.user.takeIf { it.isNotBlank() },
            ).joinToString(" · "),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            style = MaterialTheme.typography.labelMedium,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
        )
    }
}

private fun duration(s: Int) = "%d:%02d".format(s / 60, s % 60)

/** No API key yet: explain in simple steps how to get one and where to enter it. */
@Composable
private fun KeyHelp(portal: TvWallApp.PortalState) {
    Row(horizontalArrangement = Arrangement.spacedBy(32.dp)) {
        Column(
            modifier = Modifier.weight(1f)
                .background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(16.dp))
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(stringResource(R.string.search_key_title), style = MaterialTheme.typography.titleLarge)
            Text(stringResource(R.string.search_key_intro), style = MaterialTheme.typography.bodyMedium)
            listOf(R.string.search_key_step1, R.string.search_key_step2, R.string.search_key_step3, R.string.search_key_step4)
                .forEachIndexed { i, res ->
                    Text("${i + 1}.  " + stringResource(res), style = MaterialTheme.typography.bodyMedium)
                }
            Hint(stringResource(R.string.search_key_note))
            // Something focusable, so the D-pad can enter this section at all.
            Button(onClick = {}) { OneLine(stringResource(R.string.search_key_waiting)) }
        }
        PortalPanel(portal, modifier = Modifier.width(260.dp))
    }
}

private fun searchErrorRes(r: WebSearch.Reason) = when (r) {
    WebSearch.Reason.NO_KEY, WebSearch.Reason.BAD_KEY -> R.string.search_err_key
    WebSearch.Reason.NO_NETWORK -> R.string.search_err_network
    WebSearch.Reason.LIMIT -> R.string.search_err_limit
    WebSearch.Reason.FAILED -> R.string.search_err_failed
}
