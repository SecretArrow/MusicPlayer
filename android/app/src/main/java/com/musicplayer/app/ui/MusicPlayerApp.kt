package com.musicplayer.app.ui

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.lifecycle.viewmodel.compose.viewModel
import com.musicplayer.app.ui.navigation.MusicPlayerNav
import com.musicplayer.app.ui.theme.AmbientBackground
import com.musicplayer.app.ui.theme.AmbientManager
import com.musicplayer.app.ui.theme.AmbientStyle
import com.musicplayer.app.ui.theme.ThemeManager
import com.musicplayer.app.viewmodel.PlayerViewModel

/**
 * Permissions requested in one shot: audio-read (granular media permission on
 * Android 13+ / legacy broad storage below) plus POST_NOTIFICATIONS on 13+ so
 * the media notification (playback controls) is actually visible — without it
 * the foreground session runs but the user cannot see or use the controls.
 */
private val audioPermissions: Array<String> =
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        arrayOf(
            Manifest.permission.READ_MEDIA_AUDIO,
            Manifest.permission.POST_NOTIFICATIONS,
        )
    } else {
        arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE)
    }

/**
 * Top-level app composable.
 *
 * Wraps the navigation host in [ThemeManager.applyTheme] using the currently
 * selected theme (defaults to Midnight, restored from DataStore by
 * [PlayerViewModel]). Every screen reads `MaterialTheme.colorScheme`, so a
 * theme switch re-skins the whole player instantly.
 *
 * Library bootstrap: on first composition a device scan runs only when the
 * audio-read permission is already granted; otherwise the user is shown a
 * "Grant music access" card and the request itself is delegated to the
 * screens (Home / Library / Settings) that need library data, via
 * [MusicPlayerNav].
 */
@Composable
fun MusicPlayerApp(viewModel: PlayerViewModel = viewModel()) {
    val theme = ThemeManager.currentTheme
    val context = LocalContext.current
    val permissionNeeded by viewModel.permissionNeeded.collectAsState()

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions(),
    ) { grants ->
        // Refresh the permission-driven UI state for BOTH outcomes: when the
        // user granted access (card must disappear + first scan starts) and
        // when they denied it (card stays, no scan). Without this, the
        // "Grant music access" card never cleared — the launcher callback
        // only kicked off a scan and left `_permissionNeeded` true forever.
        viewModel.refreshPermissionState()
        if (grants.values.any { it }) {
            viewModel.scanDeviceMusic()
        }
    }

    // Scan the device library as soon as the permission is granted. Before
    // setContent the ViewModel cannot be referenced, so this bootstrap lives
    // here; hasAudioPermission() is re-evaluated on every recomposition start.
    LaunchedEffect(Unit) {
        if (viewModel.hasAudioPermission()) {
            viewModel.scanDeviceMusic()
        }
    }

    ThemeManager.applyTheme(theme) {
        // Ambient animated background (optional, off by default): sits behind
        // every screen; the surfaces above turn translucent while it is on so
        // the art shows through. Reading AmbientManager.current here
        // subscribes this composition to style changes.
        val ambient = AmbientManager.current
        Box(modifier = Modifier.fillMaxSize()) {
            if (ambient != AmbientStyle.OFF) {
                AmbientBackground(modifier = Modifier.fillMaxSize())
            }
            Surface(
                modifier = Modifier.fillMaxSize(),
                color = if (ambient != AmbientStyle.OFF) Color.Transparent
                else MaterialTheme.colorScheme.background,
            ) {
                Column(modifier = Modifier.fillMaxSize()) {
                    if (permissionNeeded) {
                        PermissionRequestCard(
                            onRequest = { permissionLauncher.launch(audioPermissions) },
                            onOpenSettings = {
                                runCatching {
                                    context.startActivity(
                                        Intent(
                                            Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                            Uri.fromParts("package", context.packageName, null),
                                        ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                                    )
                                }
                            },
                        )
                    }
                    MusicPlayerNav(
                        viewModel = viewModel,
                        onRequestPermission = { permissionLauncher.launch(audioPermissions) },
                    )
                }
            }
        }
    }
}

/**
 * Card shown while the audio-read permission is missing: explains why access
 * is needed and offers either the system permission dialog or a jump to the
 * app settings page (for a permanently-denied state).
 */
@Composable
private fun PermissionRequestCard(
    onRequest: () -> Unit,
    onOpenSettings: () -> Unit,
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 8.dp),
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        tonalElevation = 3.dp,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = Icons.Filled.MusicNote,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(22.dp),
            )
            Spacer(Modifier.width(10.dp))
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = "Grant music access",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = "MusicPlayer needs access to your audio files to scan your device library.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = onRequest) { Text("Allow access") }
                    OutlinedButton(onClick = onOpenSettings) { Text("Settings") }
                }
            }
        }
    }
}
