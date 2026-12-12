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
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.ui.text.style.TextAlign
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
                    darkMode = settings.darkMode,
                    items = items,
                    portal = portal,
                    thumbnail = { app.library.thumbnail(it) },
                    onPlayAll = { shuffle -> startActivity(PlayerActivity.playAll(this, shuffle)) },
                    onPlayOne = { startActivity(PlayerActivity.playOne(this, it.name)) },
                    onPlaySample = { startActivity(PlayerActivity.playSample(this)) },
                    onToggleTheme = { app.settings.update { it.copy(darkMode = !it.darkMode) } },
                    onSettings = { startActivity(Intent(this, SettingsActivity::class.java)) },
                    onScreensaver = { startActivity(Intent(this, ScreensaverActivity::class.java)) },
                )
            }
        }
    }
}

@Composable
private fun HomeScreen(
    version: String,
    darkMode: Boolean,
    items: List<MediaFile>,
    portal: TvWallApp.PortalState,
    thumbnail: (String) -> File?,
    onPlayAll: (shuffle: Boolean) -> Unit,
    onPlayOne: (MediaFile) -> Unit,
    onPlaySample: () -> Unit,
    onToggleTheme: () -> Unit,
    onSettings: () -> Unit,
    onScreensaver: () -> Unit,
) {
    val firstFocus = remember { FocusRequester() }
    val hasItems = items.isNotEmpty()

    Surface(modifier = Modifier.fillMaxSize()) {
        // TV overscan safe area: keep content away from the screen edges.
        Column(modifier = Modifier.padding(horizontal = 58.dp, vertical = 32.dp)) {
            // Header: name on the left, quick buttons for theme and settings on the right.
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(stringResource(R.string.app_name), style = MaterialTheme.typography.headlineLarge)
                    Text(
                        stringResource(R.string.home_subtitle, version),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    OutlinedButton(onClick = onToggleTheme) {
                        OneLine(stringResource(if (darkMode) R.string.home_theme_to_light else R.string.home_theme_to_dark))
                    }
                    OutlinedButton(onClick = onScreensaver) {
                        OneLine(stringResource(R.string.home_screensaver))
                    }
                    OutlinedButton(onClick = onSettings) {
                        OneLine("⚙  " + stringResource(R.string.home_settings))
                    }
                }
            }
            Spacer(Modifier.height(24.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(32.dp)) {
                // Left: play buttons and the library.
                Column(modifier = Modifier.weight(1f)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        if (hasItems) {
                            Button(onClick = { onPlayAll(false) }, modifier = Modifier.focusRequester(firstFocus)) {
                                OneLine("▶  " + stringResource(R.string.home_play_all))
                            }
                            Button(onClick = { onPlayAll(true) }) {
                                OneLine(stringResource(R.string.home_play_shuffle))
                            }
                            OutlinedButton(onClick = onPlaySample) {
                                OneLine(stringResource(R.string.home_play_sample))
                            }
                        } else {
                            Button(onClick = onPlaySample, modifier = Modifier.focusRequester(firstFocus)) {
                                OneLine("▶  " + stringResource(R.string.home_play_sample))
                            }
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
                            columns = GridCells.Adaptive(minSize = 170.dp),
                            horizontalArrangement = Arrangement.spacedBy(16.dp),
                            verticalArrangement = Arrangement.spacedBy(16.dp),
                            contentPadding = PaddingValues(bottom = 16.dp),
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
                // Right: the upload portal in its own panel.
                PortalPanel(portal, modifier = Modifier.width(240.dp))
            }
        }
    }

    // Re-run when the buttons change (first upload), so focus never gets lost.
    LaunchedEffect(hasItems) { firstFocus.requestFocus() }
}

/** Button label that never wraps, whatever the language. */
@Composable
private fun OneLine(text: String) = Text(text, maxLines = 1, softWrap = false)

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
    Column(
        modifier = modifier
            .background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(16.dp))
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(stringResource(R.string.portal_title), style = MaterialTheme.typography.titleLarge)
        when (portal) {
            is TvWallApp.PortalState.Ready -> {
                Text(stringResource(R.string.portal_hint), style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center)
                Text(portal.url, style = MaterialTheme.typography.titleSmall, maxLines = 1, color = MaterialTheme.colorScheme.primary)
                val qr = remember(portal.url) { qrBitmap(portal.url).asImageBitmap() }
                Image(
                    bitmap = qr,
                    contentDescription = stringResource(R.string.portal_qr),
                    filterQuality = FilterQuality.None, // keep the modules sharp when scaled up
                    modifier = Modifier
                        .size(150.dp)
                        .background(Color.White, RoundedCornerShape(8.dp))
                        .padding(4.dp),
                )
                Text(
                    stringResource(R.string.portal_same_network),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
            }
            TvWallApp.PortalState.NoNetwork ->
                Text(stringResource(R.string.portal_no_network), style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center)
            TvWallApp.PortalState.Failed ->
                Text(stringResource(R.string.portal_failed), style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center)
            TvWallApp.PortalState.Starting ->
                Text(stringResource(R.string.portal_starting), style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center)
        }
    }
}
