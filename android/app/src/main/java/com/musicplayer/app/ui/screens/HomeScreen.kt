package com.musicplayer.app.ui.screens

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.musicplayer.app.data.Playlist
import com.musicplayer.app.data.Track
import com.musicplayer.app.ui.theme.ThemeManager
import com.musicplayer.app.ui.theme.cardCornerRadius
import com.musicplayer.app.viewmodel.PlayerViewModel
import java.util.Calendar

/**
 * Home — greeting header, "Recently played" album cards, "Your playlists"
 * and the library track list. All sections are backed by the real library
 * scanned from the device (or imported via SAF); an empty state offers a
 * device scan or a folder import when no music has been found yet.
 */
@Composable
fun HomeScreen(
    viewModel: PlayerViewModel,
    onOpenPlayer: () -> Unit,
    onRequestPermission: () -> Unit = {},
) {
    val context = LocalContext.current
    val library by viewModel.library.collectAsState()
    val playlists by viewModel.playlists.collectAsState()
    val recentPlayed by viewModel.recentPlayed.collectAsState()
    val currentTrackId by viewModel.currentTrackId.collectAsState()
    val isPlaying by viewModel.isPlaying.collectAsState()
    val likedIds by viewModel.likedIds.collectAsState()
    val permissionNeeded by viewModel.permissionNeeded.collectAsState()
    val scanProgress by viewModel.scanProgress.collectAsState()

    val libraryIds = remember(library) { library.map { it.id } }
    val recentTracks = remember(recentPlayed, library) {
        recentPlayed.mapNotNull { id -> viewModel.trackById(id) }
    }
    val recentlyAdded = remember(library) {
        library.sortedByDescending { it.addedAtSecs }.take(8)
    }

    // SAF folder import — the tree URI is persisted before handing it to the
    // ViewModel so the grant survives reboots (try/catch: not every picker
    // result offers a persistable grant).
    val importFolderLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocumentTree(),
    ) { uri: Uri? ->
        if (uri != null) {
            runCatching {
                context.contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION,
                )
            }
            viewModel.importFromFolder(uri)
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        // Greeting header
        item {
            Column {
                Text(
                    text = "Welcome back",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    text = greeting(),
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onBackground,
                )
            }
        }

        // Scan progress indicator
        if (scanProgress != null) {
            item {
                Text(
                    text = scanProgress ?: "",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
        }

        // Permission still missing — nothing can be scanned yet.
        if (permissionNeeded && library.isEmpty()) {
            item { PermissionHintCard(onRequestPermission) }
        }

        // Empty library — real empty state with scan / import actions.
        if (!permissionNeeded && library.isEmpty()) {
            item {
                EmptyLibraryCard(
                    onScanDevice = { viewModel.scanDeviceMusic() },
                    onImportFolder = { importFolderLauncher.launch(null) },
                )
            }
        }

        if (library.isNotEmpty()) {
            // Recently played — horizontal album cards with gradient covers
            item { SectionHeader("Recently played") }
            if (recentTracks.isEmpty()) {
                item {
                    Text(
                        text = "Tracks you play will show up here.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            } else {
                item {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        items(recentTracks, key = { it.id }) { track ->
                            AlbumCard(track = track, onClick = {
                                viewModel.playTrack(track.id, libraryIds)
                                onOpenPlayer()
                            })
                        }
                    }
                }
            }

            // Your playlists (real, user-created playlists)
            item { SectionHeader("Your playlists") }
            if (playlists.isEmpty()) {
                item {
                    Text(
                        text = "No playlists yet — create one from the Library tab.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            } else {
                item {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        items(playlists, key = { it.id }) { playlist ->
                            PlaylistCard(playlist = playlist, onClick = {
                                playlist.trackIds.firstOrNull()?.let {
                                    viewModel.playTrack(it, playlist.trackIds)
                                }
                            })
                        }
                    }
                }
            }

            // Recently added — sorted by import/scan time
            item { SectionHeader("Recently added") }
            if (recentlyAdded.isNotEmpty()) {
                item {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        items(recentlyAdded, key = { it.id }) { track ->
                            AlbumCard(track = track, onClick = {
                                viewModel.playTrack(track.id, libraryIds)
                                onOpenPlayer()
                            })
                        }
                    }
                }
            }

            // Full track list
            item {
                SectionHeader(
                    title = "All tracks",
                    actionLabel = "Play all",
                    onAction = {
                        libraryIds.firstOrNull()?.let { viewModel.playTrack(it, libraryIds) }
                    },
                )
            }
            items(library, key = { it.id }) { track ->
                TrackRowItem(
                    track = track,
                    isCurrent = track.id == currentTrackId,
                    isLiked = track.id in likedIds,
                    onClick = { viewModel.playTrack(track.id, libraryIds) },
                    onToggleLike = { viewModel.toggleLike(track.id) },
                    trailingContent = {
                        if (track.id == currentTrackId && isPlaying) {
                            Text(
                                text = "Playing",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary,
                            )
                        }
                    },
                )
            }
        }
    }
}

private fun greeting(): String {
    val hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
    return when (hour) {
        in 5..11 -> "Good morning"
        in 12..17 -> "Good afternoon"
        else -> "Good evening"
    }
}

/** Shown when the audio-read permission is missing: offers the request flow. */
@Composable
private fun PermissionHintCard(onRequestPermission: () -> Unit) {
    val themeCardRadius = ThemeManager.currentTheme.layout.cardCornerRadius()
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(themeCardRadius),
        color = MaterialTheme.colorScheme.surfaceContainer,
        tonalElevation = 3.dp,
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Filled.MusicNote,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(20.dp),
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = "Music access needed",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                )
            }
            Text(
                text = "Grant audio access to scan your device for music files.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Button(onClick = onRequestPermission) { Text("Grant music access") }
        }
    }
}

/** Empty-library state — scan the device or import a folder via SAF. */
@Composable
private fun EmptyLibraryCard(
    onScanDevice: () -> Unit,
    onImportFolder: () -> Unit,
) {
    val themeCardRadius = ThemeManager.currentTheme.layout.cardCornerRadius()
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(themeCardRadius),
        color = MaterialTheme.colorScheme.surfaceContainer,
        tonalElevation = 3.dp,
    ) {
        Column(
            modifier = Modifier.padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Icon(
                imageVector = Icons.Filled.MusicNote,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(32.dp),
            )
            Text(
                text = "No music found",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = "Scan your device or import files to start listening.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Button(onClick = onScanDevice) {
                    Icon(
                        imageVector = Icons.Filled.Refresh,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(Modifier.width(6.dp))
                    Text("Scan device")
                }
                OutlinedButton(onClick = onImportFolder) {
                    Icon(
                        imageVector = Icons.Filled.FolderOpen,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(Modifier.width(6.dp))
                    Text("Import folder")
                }
            }
        }
    }
}

/** Square gradient album card for recently played / recently added tracks. */
@Composable
private fun AlbumCard(track: Track, onClick: () -> Unit) {
    val themeCardRadius = ThemeManager.currentTheme.layout.cardCornerRadius()
    Column(
        modifier = Modifier
            .width(132.dp)
            .clip(RoundedCornerShape(themeCardRadius))
            .clickable(onClick = onClick)
            .padding(4.dp),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(1f)
                .clip(RoundedCornerShape(themeCardRadius))
                .background(Brush.linearGradient(track.gradientColors)),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = track.album,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Bold,
                color = Color.White.copy(alpha = 0.9f),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(10.dp),
            )
        }
        Spacer(Modifier.height(6.dp))
        Text(
            text = track.title,
            style = MaterialTheme.typography.bodySmall,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onBackground,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            text = track.artist,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** Square gradient playlist card — plays the playlist on tap. */
@Composable
private fun PlaylistCard(playlist: Playlist, onClick: () -> Unit) {
    val themeCardRadius = ThemeManager.currentTheme.layout.cardCornerRadius()
    Column(
        modifier = Modifier
            .width(132.dp)
            .clip(RoundedCornerShape(themeCardRadius))
            .clickable(onClick = onClick)
            .padding(4.dp),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(1f)
                .clip(RoundedCornerShape(themeCardRadius))
                .background(Brush.linearGradient(playlist.gradientColors)),
            contentAlignment = Alignment.BottomStart,
        ) {
            Text(
                text = "${playlist.trackCount} songs",
                style = MaterialTheme.typography.labelSmall,
                color = Color.White.copy(alpha = 0.9f),
                modifier = Modifier.padding(8.dp),
            )
        }
        Spacer(Modifier.height(6.dp))
        Text(
            text = playlist.title,
            style = MaterialTheme.typography.bodySmall,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onBackground,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            text = playlist.description,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
