package de.senpai234.tvwall

import android.net.Uri
import android.content.Intent
import android.os.Bundle
import android.widget.Toast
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
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.tv.material3.ListItem
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import kotlinx.coroutines.delay

/**
 * Guided screensaver setup: shows whether TVWall is the screensaver, lets the user test it,
 * and explains how to set it: system menu (Android TV) or the one-time ADB unlock (Fire TV).
 * Also opened by the gear icon next to TVWall in the system's screensaver list.
 */
class ScreensaverActivity : ComponentActivity() {

    /** Bumped when the user comes back, e.g. from the system settings: re-read the status. */
    private var refresh by mutableIntStateOf(0)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val app = application as TvWallApp
        setContent {
            val s by app.settings.values.collectAsState()
            val portal by app.portal.collectAsState()
            TvWallTheme(dark = s.darkMode) {
                ScreensaverScreen(
                    refresh = refresh,
                    settings = s,
                    portal = portal,
                    onRefresh = { refresh++ },
                    onTest = { startActivity(PlayerActivity.playScreensaver(this)) },
                )
            }
        }
    }

    override fun onResume() {
        super.onResume()
        refresh++
    }
}

@Composable
private fun ScreensaverScreen(
    refresh: Int,
    settings: Settings,
    portal: TvWallApp.PortalState,
    onRefresh: () -> Unit,
    onTest: () -> Unit,
) {
    val context = LocalContext.current
    val res = context.resources
    val first = remember { FocusRequester() }
    val fire = remember { ScreensaverSetup.isFireTv(context) }
    var canWrite by remember { mutableStateOf(ScreensaverSetup.canWrite(context)) }
    val status = remember(refresh, canWrite) { ScreensaverSetup.status(context) }
    val delayMs = remember(refresh) { ScreensaverSetup.delayMs(context) }
    val previous = remember(refresh) { ScreensaverSetup.previous(context) }
    val portalUrl = (portal as? TvWallApp.PortalState.Ready)?.url
    val ip = portalUrl?.let { Uri.parse(it).host }

    fun minutes(m: Int) =
        if (m < 60) res.getQuantityString(R.plurals.duration_minutes, m, m)
        else res.getQuantityString(R.plurals.duration_hours, m / 60, m / 60)
    fun toast(id: Int) = Toast.makeText(context, id, Toast.LENGTH_LONG).show()

    LaunchedEffect(refresh) { canWrite = ScreensaverSetup.canWrite(context) }
    // The unlock happens on the PC while this screen is open: notice it without a key press.
    LaunchedEffect(canWrite) {
        while (!canWrite) {
            delay(2000)
            canWrite = ScreensaverSetup.canWrite(context)
        }
    }

    Surface(modifier = Modifier.fillMaxSize()) {
        Column(modifier = Modifier.padding(horizontal = 58.dp, vertical = 32.dp)) {
            Text(stringResource(R.string.ss_title), style = MaterialTheme.typography.headlineLarge)
            Text(
                stringResource(R.string.ss_intro),
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(16.dp))
            LazyColumn(
                verticalArrangement = Arrangement.spacedBy(6.dp),
                contentPadding = PaddingValues(bottom = 24.dp),
            ) {
                item {
                    val delayText = delayMs?.let { stringResource(R.string.ss_delay, minutes(maxOf(1, it / 60_000))) }
                        ?: stringResource(R.string.ss_delay_unknown)
                    InfoItem(
                        title = stringResource(
                            when (status) {
                                ScreensaverSetup.Status.Ours -> R.string.ss_status_ours
                                ScreensaverSetup.Status.Other -> R.string.ss_status_other
                                ScreensaverSetup.Status.Unknown -> R.string.ss_status_unknown
                            },
                        ),
                        text = if (status == ScreensaverSetup.Status.Unknown) {
                            delayText + " " + stringResource(R.string.ss_status_unknown_desc)
                        } else delayText,
                        onClick = onRefresh,
                        modifier = Modifier.focusRequester(first),
                    )
                }
                item { InfoItem(stringResource(R.string.ss_test), stringResource(R.string.ss_test_desc), onClick = onTest) }
                item {
                    val app = context.applicationContext as TvWallApp
                    val lists by app.playlists.lists.collectAsState()
                    val what = when (settings.dreamPlaylist) {
                        Settings.DREAM_PICKED -> stringResource(R.string.ssp_picked, settings.dreamFiles.size)
                        else -> lists.firstOrNull { it.id == settings.dreamPlaylist }?.name
                            ?: stringResource(R.string.pl_all, app.library.items.value.size)
                    }
                    val order = stringResource(if (settings.dreamShuffle) R.string.ss_order_shuffle else R.string.ss_order_list)
                    InfoItem(
                        stringResource(R.string.ss_content, what),
                        stringResource(R.string.ss_content_desc, order),
                        onClick = { context.startActivity(Intent(context, ScreensaverPickActivity::class.java)) },
                    )
                }

                heading(R.string.ss_setup)
                if (canWrite) {
                    item {
                        InfoItem(
                            title = stringResource(
                                if (status == ScreensaverSetup.Status.Ours) R.string.ss_activate_again else R.string.ss_activate,
                            ),
                            text = stringResource(R.string.ss_unlocked),
                            onClick = {
                                toast(if (ScreensaverSetup.activate(context)) R.string.ss_activate_done else R.string.ss_write_failed)
                                onRefresh()
                            },
                        )
                    }
                    item {
                        val current = (delayMs ?: 300_000) / 60_000
                        // Keep a value set elsewhere (e.g. 20 min) selectable.
                        val options = (ScreensaverSetup.DELAY_MINUTES + maxOf(1, current)).distinct().sorted()
                        StepRow(
                            stringResource(R.string.ss_start_after), true, options, maxOf(1, current), ::minutes,
                        ) { m ->
                            if (!ScreensaverSetup.setDelayMinutes(context, m)) toast(R.string.ss_write_failed)
                            onRefresh()
                        }
                    }
                    if (previous != null) {
                        item {
                            InfoItem(stringResource(R.string.ss_restore), stringResource(R.string.ss_restore_desc), onClick = {
                                toast(if (ScreensaverSetup.restore(context)) R.string.ss_restore_done else R.string.ss_write_failed)
                                onRefresh()
                            })
                        }
                    }
                } else {
                    if (!fire) {
                        item {
                            InfoItem(stringResource(R.string.ss_system), stringResource(R.string.ss_system_desc), onClick = {
                                if (!ScreensaverSetup.openSystemSettings(context)) toast(R.string.ss_system_failed)
                            })
                        }
                    }
                    item {
                        InfoItem(
                            stringResource(R.string.ss_start_after) + ": " +
                                (delayMs?.let { minutes(maxOf(1, it / 60_000)) } ?: "?"),
                            stringResource(if (fire) R.string.ss_delay_where_fire else R.string.ss_delay_where_tv),
                        )
                    }
                }

                // The guide stays visible after the unlock, for a later reinstall.
                heading(R.string.ss_guide)
                item {
                    Text(
                        stringResource(if (fire) R.string.ss_guide_fire else R.string.ss_guide_tv),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                val ipText = ip ?: res.getString(R.string.ss_ip_unknown)
                val steps = listOf(
                    R.string.ss_step1 to res.getString(if (fire) R.string.ss_step1_fire else R.string.ss_step1_tv),
                    R.string.ss_step2 to res.getString(if (fire) R.string.ss_step2_fire else R.string.ss_step2_tv),
                    R.string.ss_step3 to res.getString(R.string.ss_step3_text),
                    R.string.ss_step4 to res.getString(R.string.ss_step4_text, ipText) +
                        (if (ip == null) "\n" + res.getString(R.string.ss_ip_where) else ""),
                    R.string.ss_step5 to res.getString(R.string.ss_step5_text, context.packageName),
                    R.string.ss_step6 to res.getString(R.string.ss_step6_text),
                )
                steps.forEachIndexed { i, (title, text) ->
                    // Focusable, so the D-pad scrolls through the guide step by step.
                    item { InfoItem(res.getString(R.string.ss_step, i + 1, res.getString(title)), text) }
                }
                if (portalUrl != null) {
                    item { InfoItem(res.getString(R.string.ss_tip_portal, portalUrl), null) }
                }
            }
        }
    }
    LaunchedEffect(Unit) { first.requestFocus() }
}

private fun LazyListScope.heading(title: Int) = item {
    Text(
        stringResource(title),
        style = MaterialTheme.typography.titleLarge,
        modifier = Modifier.padding(top = 20.dp, bottom = 4.dp),
    )
}

/** A focusable row with a title and an explanation; OK runs [onClick], if any. */
@Composable
private fun InfoItem(title: String, text: String?, onClick: () -> Unit = {}, modifier: Modifier = Modifier) {
    ListItem(
        selected = false,
        onClick = onClick,
        headlineContent = { Text(title) },
        supportingContent = text?.let { { Text(it) } },
        modifier = modifier,
    )
}
