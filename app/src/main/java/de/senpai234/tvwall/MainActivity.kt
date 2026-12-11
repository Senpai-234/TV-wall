package de.senpai234.tvwall

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Button
import androidx.tv.material3.Card
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.OutlinedButton
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import coil3.compose.AsyncImage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/** Start screen: play buttons, the media library and the address of the upload portal. */
class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val app = application as TvWallApp
        val version = packageManager.getPackageInfo(packageName, 0).versionName ?: "?"
        setContent {
            val settings by app.settings.values.collectAsState()
            TvWallTheme(dark = settings.darkMode) {
                val items by app.library.items.collectAsState()
                val portal by app.portal.collectAsState()
                HomeScreen(
                    version = version,
                    items = items,
                    portal = portal,
                    thumbnail = { app.library.thumbnail(it) },
                    onPlayAll = { shuffle -> startActivity(PlayerActivity.playAll(this, shuffle)) },
                    onPlayOne = { startActivity(PlayerActivity.playOne(this, it.name)) },
                    onPlaySample = { startActivity(PlayerActivity.playSample(this)) },
                    onSettings = { startActivity(Intent(this, SettingsActivity::class.java)) },
                )
            }
        }
    }
}

@Composable
private fun HomeScreen(
    version: String,
    items: List<MediaFile>,
    portal: TvWallApp.PortalState,
    thumbnail: (String) -> File?,
    onPlayAll: (shuffle: Boolean) -> Unit,
    onPlayOne: (MediaFile) -> Unit,
    onPlaySample: () -> Unit,
    onSettings: () -> Unit,
) {
    val firstFocus = remember { FocusRequester() }
    val hasItems = items.isNotEmpty()

    Surface(modifier = Modifier.fillMaxSize()) {
        // TV overscan safe area: keep content away from the screen edges.
        Row(
            modifier = Modifier.padding(horizontal = 58.dp, vertical = 40.dp),
            horizontalArrangement = Arrangement.spacedBy(40.dp),
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(stringResource(R.string.app_name), style = MaterialTheme.typography.displaySmall)
                Text(
                    stringResource(R.string.home_subtitle, version),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(24.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    if (hasItems) {
                        Button(onClick = { onPlayAll(false) }, modifier = Modifier.focusRequester(firstFocus)) {
                            Text(stringResource(R.string.home_play_all))
                        }
                        Button(onClick = { onPlayAll(true) }) {
                            Text(stringResource(R.string.home_play_shuffle))
                        }
                        OutlinedButton(onClick = onPlaySample) {
                            Text(stringResource(R.string.home_play_sample))
                        }
                    } else {
                        Button(onClick = onPlaySample, modifier = Modifier.focusRequester(firstFocus)) {
                            Text(stringResource(R.string.home_play_sample))
                        }
                    }
                    OutlinedButton(onClick = onSettings) {
                        Text(stringResource(R.string.home_settings))
                    }
                }
                Spacer(Modifier.height(24.dp))
                if (hasItems) {
                    Text(
                        stringResource(R.string.home_library_title, items.size),
                        style = MaterialTheme.typography.titleMedium,
                    )
                    Spacer(Modifier.height(12.dp))
                    LazyVerticalGrid(
                        columns = GridCells.Fixed(4),
                        horizontalArrangement = Arrangement.spacedBy(16.dp),
                        verticalArrangement = Arrangement.spacedBy(16.dp),
                    ) {
                        items(items, key = { it.name }) { item ->
                            MediaCard(item, thumbnail, onClick = { onPlayOne(item) })
                        }
                    }
                } else {
                    Text(
                        stringResource(R.string.home_library_empty),
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            PortalPanel(portal, modifier = Modifier.width(260.dp))
        }
    }

    // Re-run when the buttons change (first upload), so focus never gets lost.
    LaunchedEffect(hasItems) { firstFocus.requestFocus() }
}

@Composable
private fun MediaCard(item: MediaFile, thumbnail: (String) -> File?, onClick: () -> Unit) {
    // Previews are built on demand in the background (video frame or downscaled image).
    val thumb by produceState<File?>(null, item.name, item.file.lastModified()) {
        value = withContext(Dispatchers.IO) { thumbnail(item.name) }
    }
    Card(onClick = onClick) {
        Box(
            modifier = Modifier.fillMaxWidth().aspectRatio(16f / 9f)
                .background(MaterialTheme.colorScheme.surfaceVariant),
            contentAlignment = Alignment.Center,
        ) {
            if (thumb != null) {
                AsyncImage(
                    model = thumb,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            } else {
                Text(
                    stringResource(if (item.isVideo) R.string.home_type_video else R.string.home_type_image),
                    style = MaterialTheme.typography.labelMedium,
                )
            }
        }
        Text(
            item.name,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            style = MaterialTheme.typography.labelMedium,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
        )
    }
}

/** Tells the user where to upload: address in big letters plus a QR code for the phone. */
@Composable
private fun PortalPanel(portal: TvWallApp.PortalState, modifier: Modifier = Modifier) {
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(stringResource(R.string.portal_title), style = MaterialTheme.typography.titleLarge)
        when (portal) {
            is TvWallApp.PortalState.Ready -> {
                Text(stringResource(R.string.portal_hint), style = MaterialTheme.typography.bodyMedium)
                Text(portal.url, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
                val qr = remember(portal.url) { qrBitmap(portal.url).asImageBitmap() }
                Image(
                    bitmap = qr,
                    contentDescription = stringResource(R.string.portal_qr),
                    filterQuality = FilterQuality.None, // keep the modules sharp when scaled up
                    modifier = Modifier
                        .size(200.dp)
                        .background(Color.White, RoundedCornerShape(8.dp))
                        .padding(4.dp),
                )
                Text(
                    stringResource(R.string.portal_same_network),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            TvWallApp.PortalState.NoNetwork ->
                Text(stringResource(R.string.portal_no_network), style = MaterialTheme.typography.bodyMedium)
            TvWallApp.PortalState.Failed ->
                Text(stringResource(R.string.portal_failed), style = MaterialTheme.typography.bodyMedium)
            TvWallApp.PortalState.Starting ->
                Text(stringResource(R.string.portal_starting), style = MaterialTheme.typography.bodyMedium)
        }
    }
}
