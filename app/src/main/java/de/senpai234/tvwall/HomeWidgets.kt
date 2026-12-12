package de.senpai234.tvwall

import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.graphics.luminance
import android.widget.FrameLayout
import android.widget.EditText
import android.view.inputmethod.EditorInfo
import android.view.WindowManager
import android.text.InputType
import android.content.Context
import android.app.AlertDialog
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Button
import androidx.tv.material3.ButtonDefaults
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

/**
 * A choice that can be selected (list, tab). Always the same button with other colours:
 * swapping between two button types on OK would destroy the focused button, and the focus
 * would fall back to the side menu.
 */
@Composable
fun SelectButton(text: String, selected: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val c = MaterialTheme.colorScheme
    Button(
        onClick = onClick,
        modifier = modifier,
        colors = ButtonDefaults.colors(
            containerColor = if (selected) c.primary else c.surfaceVariant,
            contentColor = if (selected) c.onPrimary else c.onSurface,
        ),
    ) { OneLine(if (selected) "✓  $text" else text) }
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
 * Text input for the remote: a button that opens a small system dialog with a text field and
 * the on-screen keyboard. The dialog is a classic Android view in its own window, so the focus
 * on this screen never moves while typing (a Compose text field lost the focus to the side
 * menu on Fire TV). The keyboard's search/go key or OK in the dialog calls [onSubmit].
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
    val context = LocalContext.current
    val dark = MaterialTheme.colorScheme.surface.luminance() < 0.5f
    OutlinedButton(
        onClick = {
            showTextDialog(context, dark, value, placeholder, keyboardType == KeyboardType.Uri, imeAction) {
                onValueChange(it)
                onSubmit()
            }
        },
        modifier = modifier,
    ) {
        OneLine("✎  " + value.ifBlank { placeholder })
    }
}

private fun showTextDialog(
    context: Context,
    dark: Boolean,
    value: String,
    title: String,
    url: Boolean,
    imeAction: ImeAction,
    onDone: (String) -> Unit,
) {
    val pad = (20 * context.resources.displayMetrics.density).toInt()
    val input = EditText(context).apply {
        setText(value)
        setSelection(value.length)
        setSingleLine(true)
        inputType = InputType.TYPE_CLASS_TEXT or
            if (url) InputType.TYPE_TEXT_VARIATION_URI else InputType.TYPE_TEXT_FLAG_AUTO_CORRECT
        imeOptions = when (imeAction) {
            ImeAction.Go -> EditorInfo.IME_ACTION_GO
            ImeAction.Done -> EditorInfo.IME_ACTION_DONE
            else -> EditorInfo.IME_ACTION_SEARCH
        }
    }
    val box = FrameLayout(context).apply {
        setPadding(pad, pad / 2, pad, 0)
        addView(input)
    }
    val dialog = AlertDialog.Builder(
        context,
        if (dark) android.R.style.Theme_DeviceDefault_Dialog_Alert else android.R.style.Theme_DeviceDefault_Light_Dialog_Alert,
    )
        .setTitle(title)
        .setView(box)
        .setPositiveButton(android.R.string.ok) { _, _ -> onDone(input.text.toString()) }
        .setNegativeButton(android.R.string.cancel, null)
        .create()
    input.setOnEditorActionListener { _, _, _ ->
        onDone(input.text.toString())
        dialog.dismiss()
        true
    }
    dialog.window?.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_VISIBLE)
    dialog.show()
    input.requestFocus()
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
