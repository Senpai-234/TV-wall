package de.senpai234.tvwall

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Button
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.OutlinedButton
import androidx.tv.material3.Text

/**
 * Add own files: via the upload portal (QR code for the phone) or by typing a web address
 * that points directly to a video or picture. The list shows running and finished downloads.
 */
@Composable
fun AddPane(app: TvWallApp) {
    val portal by app.portal.collectAsState()
    val downloads by app.downloader.states.collectAsState()
    var url by rememberSaveable { mutableStateOf("") }
    val urlFocus = remember { FocusRequester() }

    fun start() {
        if (url.isBlank()) return
        val u = url.trim().let { if (it.contains("://")) it else "https://$it" }
        app.downloader.start(u)
        url = ""
    }

    Row(horizontalArrangement = Arrangement.spacedBy(32.dp)) {
        PortalPanel(portal, modifier = Modifier.width(300.dp), qrSize = 200.dp)
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(stringResource(R.string.add_url_title), style = MaterialTheme.typography.titleLarge)
            Hint(stringResource(R.string.add_url_hint))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                TextEntry(
                    value = url,
                    onValueChange = { url = it },
                    placeholder = stringResource(R.string.add_url_placeholder),
                    onSubmit = ::start,
                    keyboardType = KeyboardType.Uri,
                    imeAction = ImeAction.Go,
                    modifier = Modifier.weight(1f).focusRequester(urlFocus),
                )
                Button(onClick = ::start) { OneLine(stringResource(R.string.add_url_go)) }
            }
            Hint(stringResource(R.string.add_url_phone))

            if (downloads.isNotEmpty()) {
                Spacer(Modifier.height(8.dp))
                Row {
                    Text(stringResource(R.string.add_downloads), style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                    if (downloads.values.any { it !is Downloader.State.Running }) {
                        OutlinedButton(onClick = {
                            app.downloader.clearFinished()
                            // The button may disappear with the list: keep the focus on this screen.
                            runCatching { urlFocus.requestFocus() }
                        }) { OneLine(stringResource(R.string.add_clear)) }
                    }
                }
                LazyColumn(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(downloads.entries.reversed().toList(), key = { it.key }) { (_, st) -> DownloadRow(st) }
                }
            }
        }
    }
}

@Composable
private fun DownloadRow(st: Downloader.State) {
    val text = when (st) {
        is Downloader.State.Running -> st.label + " · " +
            if (st.total > 0) stringResource(R.string.add_progress, (st.bytes * 100 / st.total).toInt(), formatBytes(st.total))
            else stringResource(R.string.search_downloading) + " " + formatBytes(st.bytes.coerceAtLeast(1))
        is Downloader.State.Done -> "✓  " + stringResource(R.string.add_done, st.name)
        is Downloader.State.Failed -> "✗  " + st.label + ": " + stringResource(downloadErrorRes(st.reason))
    }
    Text(
        text,
        maxLines = 2,
        overflow = TextOverflow.Ellipsis,
        style = MaterialTheme.typography.bodyMedium,
        color = if (st is Downloader.State.Failed) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
        modifier = Modifier.fillMaxWidth(),
    )
}
