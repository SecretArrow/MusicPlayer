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
import androidx.compose.material.icons.filled.UploadFile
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
import androidx.compose.ui.unit.sp
import com.musicplayer.app.data.Playlist
import com.musicplayer.app.data.Track
import com.musicplayer.app.ui.navigation.dockOverlayHeightDp
import com.musicplayer.app.ui.theme.ThemeManager
import com.musicplayer.app.ui.theme.cardCornerRadius
import com.musicplayer.app.ui.theme.glassContainerColor
import com.musicplayer.app.ui.theme.glassRim
import com.musicplayer.app.viewmodel.PlayerViewModel
import java.util.Calendar

/**
 * Home — big quiet greeting, "Recently played" album cards, "Your
 * playlists" and the library track list. All sections are backed by the
 * user-imported library (SAF whitelist); an empty state offers a folder or
 * file import. Extra bottom padding keeps the last rows clear of the
 * floating dock.
 */
@Composable
fun HomeScreen(
    viewModel: PlayerViewModel,
    onOpenPlayer: () -> Unit,
) {
    val context = LocalContext.current
    val library by viewModel.library.collectAsState()
    val playlists by viewModel.playlists.collectAsState()
    val recentPlayed by viewModel.recentPlayed.collectAsState()
    val currentTrackId by viewModel.currentTrackId.collectAsState()
    val isPlaying by viewModel.isPlaying.collectAsState()
    val likedIds by viewModel.likedIds.collectAsState()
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
    val importFilesLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenMultipleDocuments(),
    ) { uris: List<Uri> ->
        if (uris.isNotEmpty()) viewModel.importFiles(uris)
    }

    // Bottom padding clears the measured dock overlay (mini player + dock)
    // plus breathing room, so the last rows never slide under it.
    val dockClearance = dockOverlayHeightDp() + 24f
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(
            start = 20.dp, end = 20.dp, top = 16.dp,
            bottom = dockClearance.dp,
        ),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        // Greeting header — large, light, quiet
        item {
            Column {
                Text(
                    text = "Welcome back",
                    style = MaterialTheme.typography.labelMedium,
                    letterSpacing = 1.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = greeting(),
                    style = MaterialTheme.typography.displaySmall,
                    fontWeight = FontWeight.Light,
                    color = MaterialTheme.colorScheme.onBackground,
                )
            }
        }

        // Import progress card (indeterminate during enumeration, then a
        // real fraction with the current file name).
        item {
            ImportStatusBar(progress = scanProgress)
        }

        // Empty library — privacy model: only user-imported sources exist,
        // so guide the user to add a folder or files.
        if (library.isEmpty()) {
            item {
                EmptyLibraryCard(
                    onImportFolder = { importFolderLauncher.launch(null) },
                    onImportFiles = {
                        importFilesLauncher.launch(arrayOf("audio/*"))
                    },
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

/**
 * Empty-library state for the privacy-first model: nothing is scanned, the
 * user builds the library by importing folders/files (SAF whitelists).
 * Large radius card with a hairline border and pill action buttons.
 */
@Composable
private fun EmptyLibraryCard(
    onImportFolder: () -> Unit,
    onImportFiles: () -> Unit,
) {
    val corner = ThemeManager.currentTheme.layout.cardCornerRadius().coerceAtLeast(20.dp)
    val shape = RoundedCornerShape(corner)
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = shape,
        color = glassContainerColor(MaterialTheme.colorScheme.surfaceContainerLow),
        border = androidx.compose.foundation.BorderStroke(1.dp, glassRim()),
    ) {
        Column(
            modifier = Modifier.padding(28.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(56.dp)
                    .clip(RoundedCornerShape(18.dp))
                    .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Filled.MusicNote,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(26.dp),
                )
            }
            Text(
                text = "Your library is empty",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = "Only the folders or files you add are shown — " +
                    "nothing on your device is scanned. Import a music folder " +
                    "or pick individual audio files to start listening.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Button(
                    onClick = onImportFolder,
                    shape = RoundedCornerShape(999.dp),
                ) {
                    Icon(
                        imageVector = Icons.Filled.FolderOpen,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(Modifier.width(6.dp))
                    Text("Add folder")
                }
                OutlinedButton(
                    onClick = onImportFiles,
                    shape = RoundedCornerShape(999.dp),
                ) {
                    Icon(
                        imageVector = Icons.Filled.UploadFile,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(Modifier.width(6.dp))
                    Text("Add files")
                }
            }
        }
    }
}

/** Round gradient album card — plays the album on tap. */
@Composable
private fun AlbumCard(track: Track, onClick: () -> Unit) {
    val themeCardRadius = ThemeManager.currentTheme.layout.cardCornerRadius().coerceAtLeast(18.dp)
    Column(
        modifier = Modifier
            .width(148.dp)
            .clip(RoundedCornerShape(themeCardRadius))
            .clickable(onClick = onClick),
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
    val themeCardRadius = ThemeManager.currentTheme.layout.cardCornerRadius().coerceAtLeast(18.dp)
    Column(
        modifier = Modifier
            .width(148.dp)
            .clip(RoundedCornerShape(themeCardRadius))
            .clickable(onClick = onClick),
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
