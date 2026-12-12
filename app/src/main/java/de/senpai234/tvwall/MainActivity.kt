package de.senpai234.tvwall

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Icon
import androidx.tv.material3.IconButton
import androidx.tv.material3.IconButtonDefaults
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.OutlinedButton
import androidx.tv.material3.Surface
import androidx.tv.material3.Text

/**
 * Start screen: a slim icon menu on the left (playlists, web search, add files, settings)
 * and the chosen section next to it. Moving the focus onto an icon opens its section at once;
 * the settings icon opens the settings screen with OK.
 */
class MainActivity : ComponentActivity() {

    enum class Section { PLAYLISTS, SEARCH, ADD }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val app = application as TvWallApp
        val version = packageManager.getPackageInfo(packageName, 0).versionName ?: "?"
        setContent {
            val settings by app.settings.values.collectAsState()
            TvWallTheme(dark = settings.darkMode) {
                var section by rememberSaveable { mutableStateOf(Section.PLAYLISTS) }
                var startFocus by rememberSaveable { mutableStateOf(true) }
                // Back from another section returns to the playlists first, then closes the app.
                BackHandler(enabled = section != Section.PLAYLISTS) { section = Section.PLAYLISTS }
                Surface(modifier = Modifier.fillMaxSize()) {
                    Row(modifier = Modifier.fillMaxSize()) {
                        NavRail(
                            section = section,
                            onSection = { section = it },
                            onSettings = { startActivity(Intent(this@MainActivity, SettingsActivity::class.java)) },
                        )
                        // TV overscan safe area on the right, top and bottom.
                        Column(modifier = Modifier.weight(1f).padding(start = 24.dp, end = 48.dp, top = 28.dp, bottom = 20.dp)) {
                            Header(
                                title = stringResource(
                                    when (section) {
                                        Section.PLAYLISTS -> R.string.nav_playlists
                                        Section.SEARCH -> R.string.nav_search
                                        Section.ADD -> R.string.nav_add
                                    },
                                ),
                                version = version,
                                darkMode = settings.darkMode,
                                onToggleTheme = { app.settings.update { it.copy(darkMode = !it.darkMode) } },
                            )
                            Spacer(Modifier.height(16.dp))
                            when (section) {
                                Section.PLAYLISTS -> PlaylistsPane(app, settings, startFocus) { startFocus = false }
                                Section.SEARCH -> SearchPane(app)
                                Section.ADD -> AddPane(app)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun Header(title: String, version: String, darkMode: Boolean, onToggleTheme: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        Column(modifier = Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.headlineMedium)
            Text(
                stringResource(R.string.home_subtitle, version),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        // Quick light/dark switch, as before.
        OutlinedButton(onClick = onToggleTheme) {
            OneLine(stringResource(if (darkMode) R.string.home_theme_to_light else R.string.home_theme_to_dark))
        }
    }
}

/** Icons only, no text (as requested). The current section keeps a coloured background. */
@Composable
private fun NavRail(
    section: MainActivity.Section,
    onSection: (MainActivity.Section) -> Unit,
    onSettings: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxHeight()
            .width(88.dp)
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .padding(vertical = 28.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        RailIcon(Icons.AutoMirrored.Filled.List, R.string.nav_playlists, section == MainActivity.Section.PLAYLISTS,
            onFocus = { onSection(MainActivity.Section.PLAYLISTS) })
        RailIcon(Icons.Filled.Search, R.string.nav_search, section == MainActivity.Section.SEARCH,
            onFocus = { onSection(MainActivity.Section.SEARCH) })
        RailIcon(Icons.Filled.Add, R.string.nav_add, section == MainActivity.Section.ADD,
            onFocus = { onSection(MainActivity.Section.ADD) })
        Spacer(Modifier.weight(1f))
        RailIcon(Icons.Filled.Settings, R.string.home_settings, selected = false, onClick = onSettings)
    }
}

@Composable
private fun RailIcon(
    icon: ImageVector,
    label: Int,
    selected: Boolean,
    onFocus: () -> Unit = {},
    onClick: () -> Unit = onFocus,
) {
    Box(
        modifier = Modifier
            .size(60.dp)
            .background(
                if (selected) MaterialTheme.colorScheme.primary.copy(alpha = 0.25f) else Color.Transparent,
                RoundedCornerShape(16.dp),
            ),
        contentAlignment = Alignment.Center,
    ) {
        IconButton(
            onClick = onClick,
            modifier = Modifier.size(52.dp).onFocusChanged { if (it.isFocused) onFocus() },
            colors = IconButtonDefaults.colors(
                contentColor = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
            ),
        ) {
            // The label is only for screen readers; visible is just the icon.
            Icon(icon, contentDescription = stringResource(label), modifier = Modifier.size(30.dp))
        }
    }
}
