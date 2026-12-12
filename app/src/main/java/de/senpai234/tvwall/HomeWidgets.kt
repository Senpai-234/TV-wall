package de.senpai234.tvwall

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Card
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.OutlinedButton
import androidx.tv.material3.Text
import coil3.compose.AsyncImage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/** Button label that never wraps, whatever the language. */
@Composable
fun OneLine(text: String) = Text(text, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)

/** A file of the library as a 16:9 card. [badge] is shown in the top right corner (e.g. ✓). */
@Composable
fun MediaCard(
    item: MediaFile,
    thumbnail: (String) -> File?,
    onClick: () -> Unit,
    badge: String? = null,
    faded: Boolean = false,
) {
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
                    alpha = if (faded) 0.35f else 1f,
                    modifier = Modifier.fillMaxSize(),
                )
            } else {
                Text(
                    stringResource(if (item.isVideo) R.string.home_type_video else R.string.home_type_image),
                    style = MaterialTheme.typography.labelMedium,
                )
            }
            if (badge != null) Badge(badge, Modifier.align(Alignment.TopEnd))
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

/** Small label on top of a picture, readable on bright and dark images. */
@Composable
fun Badge(text: String, modifier: Modifier = Modifier) {
    Text(
        text,
        style = MaterialTheme.typography.labelLarge,
        color = Color.White,
        maxLines = 1,
        modifier = modifier
            .padding(6.dp)
            .background(Color.Black.copy(alpha = 0.7f), RoundedCornerShape(8.dp))
            .padding(horizontal = 8.dp, vertical = 3.dp),
    )
}

/** Hint or message text in the secondary colour. */
@Composable
fun Hint(text: String, modifier: Modifier = Modifier) = Text(
    text,
    style = MaterialTheme.typography.bodyMedium,
    color = MaterialTheme.colorScheme.onSurfaceVariant,
    modifier = modifier,
)

/**
 * Text input for the remote. Shown as a button; OK opens the on-screen keyboard, the keyboard's
 * search/go key calls [onSubmit]. This way moving the focus over it never pops up the keyboard.
 */
@Composable
fun TextEntry(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    onSubmit: () -> Unit,
    modifier: Modifier = Modifier,
    keyboardType: KeyboardType = KeyboardType.Text,
    imeAction: ImeAction = ImeAction.Search,
) {
    var editing by remember { mutableStateOf(false) }
    var wasEditing by remember { mutableStateOf(false) }
    var fieldFocused by remember { mutableStateOf(false) }
    val buttonFocus = remember { FocusRequester() }
    val fieldFocus = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current

    var returnFocus by remember { mutableStateOf(false) }

    fun stop(focusButton: Boolean = true) {
        returnFocus = focusButton
        editing = false
        fieldFocused = false
        keyboard?.hide()
    }

    BackHandler(enabled = editing) { stop() }

    if (editing) {
        BasicTextField(
            value = value,
            onValueChange = onValueChange,
            singleLine = true,
            textStyle = MaterialTheme.typography.titleMedium.copy(color = MaterialTheme.colorScheme.onSurface),
            cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
            keyboardOptions = KeyboardOptions(keyboardType = keyboardType, imeAction = imeAction),
            keyboardActions = KeyboardActions(
                onSearch = { stop(); onSubmit() },
                onGo = { stop(); onSubmit() },
                onDone = { stop(); onSubmit() },
            ),
            modifier = modifier
                .focusRequester(fieldFocus)
                .onFocusChanged {
                    if (it.isFocused) fieldFocused = true
                    else if (fieldFocused) stop(focusButton = false) // focus moved away with the D-pad
                }
                .border(2.dp, MaterialTheme.colorScheme.primary, RoundedCornerShape(24.dp))
                .padding(horizontal = 18.dp, vertical = 12.dp),
        )
    } else {
        OutlinedButton(
            onClick = { editing = true },
            modifier = modifier.focusRequester(buttonFocus),
        ) {
            OneLine("✎  " + value.ifBlank { placeholder })
        }
    }

    LaunchedEffect(editing) {
        if (editing) {
            wasEditing = true
            fieldFocus.requestFocus()
            keyboard?.show()
        } else if (wasEditing && returnFocus) {
            // Back on the button, so the D-pad continues from where the user was.
            runCatching { buttonFocus.requestFocus() }
        }
    }
}

/** Tells the user where to upload: address in big letters plus a QR code for the phone. */
@Composable
fun PortalPanel(portal: TvWallApp.PortalState, modifier: Modifier = Modifier, qrSize: Dp = 150.dp) {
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
                        .size(qrSize)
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

/** Short German/English message for a failed download. */
fun downloadErrorRes(r: Downloader.Reason) = when (r) {
    Downloader.Reason.BAD_URL -> R.string.dl_bad_url
    Downloader.Reason.NO_NETWORK -> R.string.dl_no_network
    Downloader.Reason.NOT_FOUND -> R.string.dl_not_found
    Downloader.Reason.UNSUPPORTED -> R.string.dl_unsupported
    Downloader.Reason.NO_SPACE -> R.string.dl_no_space
    Downloader.Reason.FAILED -> R.string.dl_failed
}

/** "12,3 MB" style sizes. */
fun formatBytes(b: Long): String = when {
    b >= 1_000_000_000 -> String.format("%.1f GB", b / 1e9)
    b >= 1_000_000 -> String.format("%.1f MB", b / 1e6)
    else -> "${maxOf(1, b / 1000)} KB"
}
