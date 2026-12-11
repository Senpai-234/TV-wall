package de.senpai234.tvwall

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Button
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.OutlinedButton
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import androidx.tv.material3.darkColorScheme

/** Start screen. Remote-only: every element is focusable and focus starts on the main action. */
class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val version = packageManager.getPackageInfo(packageName, 0).versionName ?: "?"
        setContent {
            MaterialTheme(colorScheme = darkColorScheme()) {
                HomeScreen(
                    version = version,
                    onPlaySample = { startActivity(Intent(this, PlayerActivity::class.java)) },
                )
            }
        }
    }
}

@Composable
private fun HomeScreen(version: String, onPlaySample: () -> Unit) {
    val playFocus = remember { FocusRequester() }
    var showAbout by rememberSaveable { mutableStateOf(false) }

    Surface(modifier = Modifier.fillMaxSize()) {
        // TV overscan safe area: keep content away from the screen edges.
        Column(
            modifier = Modifier.padding(horizontal = 58.dp, vertical = 48.dp),
            verticalArrangement = Arrangement.Center,
        ) {
            Text(stringResource(R.string.app_name), style = MaterialTheme.typography.displayMedium)
            Text(
                stringResource(R.string.home_subtitle),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(32.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                Button(onClick = onPlaySample, modifier = Modifier.focusRequester(playFocus)) {
                    Text(stringResource(R.string.home_play_sample))
                }
                OutlinedButton(onClick = { showAbout = !showAbout }) {
                    Text(stringResource(R.string.home_about))
                }
            }
            Spacer(Modifier.height(24.dp))
            Text(
                if (showAbout) stringResource(R.string.home_about_text, version)
                else stringResource(R.string.home_hint),
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }

    LaunchedEffect(Unit) { playFocus.requestFocus() }
}
