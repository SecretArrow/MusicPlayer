package com.musicplayer.app.ui.screens

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.UploadFile
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.musicplayer.app.data.Playlist
import com.musicplayer.app.data.Track
import com.musicplayer.app.ui.navigation.dockOverlayHeightDp
import com.musicplayer.app.ui.theme.GlassManager
import com.musicplayer.app.ui.theme.GlassStrength
import com.musicplayer.app.viewmodel.PlayerViewModel

private val LIBRARY_TABS = listOf("Tracks", "Albums", "Artists", "Genres", "Playlists")

/** Grouping containers derived from the scanned library. */
private data class AlbumGroup(
    val name: String,
    val artist: String,
    val year: Int,
    val tracks: List<Track>,
)

private data class ArtistGroup(val name: String, val tracks: List<Track>)

private data class GenreGroup(val name: String, val tracks: List<Track>)

/** New order for [list] after moving the item at [from] to [to]. */
private fun moved(list: List<String>, from: Int, to: Int): List<String> {
    if (from !in list.indices || to !in list.indices || from == to) return list
    val mutable = list.toMutableList()
    val item = mutable.removeAt(from)
    mutable.add(to, item)
    return mutable
}

/**
 * Library — Tracks / Albums / Artists / Genres / Playlists tabs, all grouped
 * from the real scanned library (`viewModel.library`). The app bar offers a
 * device rescan plus folder / file SAF imports; long-pressing a track opens
 * remove / add-to-playlist actions. Selecting a playlist opens its detail
 * view with per-track reorder, removal and playlist deletion.
 */
@Composable
fun LibraryScreen(
    viewModel: PlayerViewModel,
) {
    val context = LocalContext.current
    var selectedTab by rememberSaveable { mutableIntStateOf(0) }
    var openPlaylistId by rememberSaveable { mutableStateOf<String?>(null) }

    val library by viewModel.library.collectAsState()
    val playlists by viewModel.playlists.collectAsState()
    val scanProgress by viewModel.scanProgress.collectAsState()

    val albums = remember(library) {
        library.groupBy { it.album }.map { (album, tracks) ->
            AlbumGroup(album, tracks.first().artist, tracks.first().year, tracks)
        }
    }
    val artists = remember(library) {
        library.groupBy { it.artist }.map { (artist, tracks) -> ArtistGroup(artist, tracks) }
    }
    val genres = remember(library) {
        library.groupBy { it.genre }.map { (genre, tracks) -> GenreGroup(genre, tracks) }
    }

    // SAF launchers — persistable grant is taken here (best effort) so the
    // chosen tree/file stays readable after reboots.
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

    val openPlaylist = openPlaylistId?.let { id -> playlists.firstOrNull { it.id == id } }
    if (openPlaylist != null) {
        PlaylistDetailScreen(
            viewModel = viewModel,
            playlist = openPlaylist,
            onBack = { openPlaylistId = null },
        )
        return
    }

    Column(modifier = Modifier.fillMaxSize()) {
        // Header — large light title with a quiet count caption.
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 14.dp),
        ) {
            Text(
                text = "Library",
                style = MaterialTheme.typography.displaySmall,
                fontWeight = FontWeight.Light,
                color = MaterialTheme.colorScheme.onBackground,
            )
            Text(
                text = "${library.size} ${if (library.size == 1) "track" else "tracks"} · imported by you",
                style = MaterialTheme.typography.labelMedium,
                letterSpacing = 0.8.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        // Toolbar — pill icon buttons on one row under the title.
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            PillIconButton(
                icon = Icons.Filled.Refresh,
                contentDescription = "Refresh imported folders and files",
                onClick = { viewModel.rescanImported() },
            )
            PillIconButton(
                icon = Icons.Filled.FolderOpen,
                contentDescription = "Import a folder",
                onClick = { importFolderLauncher.launch(null) },
            )
            PillIconButton(
                icon = Icons.Filled.UploadFile,
                contentDescription = "Import audio files",
                onClick = { importFilesLauncher.launch(arrayOf("audio/*")) },
            )
        }

        ImportStatusBar(
            progress = scanProgress,
            modifier = Modifier.padding(horizontal = 20.dp, vertical = 6.dp),
        )

        // Segmented pill tabs.
        PillTabRow(
            titles = LIBRARY_TABS,
            selectedIndex = selectedTab,
            modifier = Modifier.padding(horizontal = 20.dp, vertical = 10.dp),
            onSelect = { selectedTab = it },
        )

        Box(modifier = Modifier.weight(1f)) {
            when (selectedTab) {
                0 -> TracksTab(
                    viewModel = viewModel,
                    library = library,
                    onImportFolder = { importFolderLauncher.launch(null) },
                    onImportFiles = { importFilesLauncher.launch(arrayOf("audio/*")) },
                )
                1 -> AlbumsTab(viewModel, albums)
                2 -> ArtistsTab(viewModel, artists)
                3 -> GenresTab(viewModel, genres)
                else -> PlaylistsTab(
                    viewModel = viewModel,
                    playlists = playlists,
                    onOpenPlaylist = { openPlaylistId = it },
                )
            }
        }
    }
}

// ----------------------------------------------------------------- Tracks

/** Track list with long-press actions: remove from library / add to playlist. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun TracksTab(
    viewModel: PlayerViewModel,
    library: List<Track>,
    onImportFolder: () -> Unit,
    onImportFiles: () -> Unit,
) {
    val currentTrackId by viewModel.currentTrackId.collectAsState()
    val likedIds by viewModel.likedIds.collectAsState()
    val playlists by viewModel.playlists.collectAsState()
    var menuForTrack by remember { mutableStateOf<Track?>(null) }
    var addToPlaylistFor by remember { mutableStateOf<Track?>(null) }

    val allIds = remember(library) { library.map { it.id } }

    if (library.isEmpty()) {
        EmptyTabState(
            onImportFolder = onImportFolder,
            onImportFiles = onImportFiles,
        )
        return
    }

    Box(modifier = Modifier.fillMaxSize()) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                start = 12.dp, end = 12.dp, top = 8.dp,
                bottom = (dockOverlayHeightDp() + 24f).dp,
            ),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            items(library, key = { it.id }) { track ->
                LibraryTrackRow(
                    track = track,
                    isCurrent = track.id == currentTrackId,
                    isLiked = track.id in likedIds,
                    onClick = { viewModel.playTrack(track.id, allIds) },
                    onToggleLike = { viewModel.toggleLike(track.id) },
                    onLongClick = { menuForTrack = track },
                )
            }
        }

        // Long-press dropdown: add to playlist / remove from library.
        menuForTrack?.let { track ->
            DropdownMenu(
                expanded = true,
                onDismissRequest = { menuForTrack = null },
            ) {
                DropdownMenuItem(
                    text = { Text("Add to playlist") },
                    onClick = {
                        addToPlaylistFor = track
                        menuForTrack = null
                    },
                )
                DropdownMenuItem(
                    text = {
                        Text(
                            "Remove from library",
                            color = MaterialTheme.colorScheme.error,
                        )
                    },
                    onClick = {
                        viewModel.removeTrack(track.id)
                        menuForTrack = null
                    },
                )
            }
        }
    }

    addToPlaylistFor?.let { track ->
        AddToPlaylistDialog(
            track = track,
            playlists = playlists,
            onDismiss = { addToPlaylistFor = null },
            onConfirm = { playlist ->
                viewModel.addTrackToPlaylist(playlist.id, track.id)
                addToPlaylistFor = null
            },
        )
    }
}

/** Track row with long-press support (Library-only variant of TrackRowItem). */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun LibraryTrackRow(
    track: Track,
    isCurrent: Boolean,
    isLiked: Boolean,
    onClick: () -> Unit,
    onToggleLike: () -> Unit,
    onLongClick: () -> Unit,
) {
    val accent = MaterialTheme.colorScheme.primary
    val vividGlass = GlassManager.current == GlassStrength.VIVID
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(
                when {
                    isCurrent -> accent.copy(alpha = 0.10f)
                    vividGlass -> MaterialTheme.colorScheme.surface.copy(alpha = 0.22f)
                    else -> Color.Transparent
                },
            )
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
            .padding(horizontal = 8.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        GradientCover(colors = track.gradientColors, size = 56.dp, cornerRadius = 10.dp)
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = track.title,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.SemiBold,
                color = if (isCurrent) accent else MaterialTheme.colorScheme.onBackground,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = track.artist,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Text(
            text = track.durationLabel,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.width(4.dp))
        IconButton(onClick = onToggleLike) {
            Icon(
                imageVector = if (isLiked) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder,
                contentDescription = if (isLiked) "Remove from liked" else "Add to liked",
                tint = if (isLiked) accent else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(20.dp),
            )
        }
    }
}

/** Choose which playlist to add [track] to. */
@Composable
private fun AddToPlaylistDialog(
    track: Track,
    playlists: List<Playlist>,
    onDismiss: () -> Unit,
    onConfirm: (Playlist) -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Add \"${track.title}\" to playlist") },
        text = {
            if (playlists.isEmpty()) {
                Text("No playlists yet — create one from the Playlists tab first.")
            } else {
                LazyColumn(modifier = Modifier.height(240.dp)) {
                    items(playlists, key = { it.id }) { playlist ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .clickable { onConfirm(playlist) }
                                .padding(horizontal = 8.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            GradientCover(
                                colors = playlist.gradientColors,
                                size = 40.dp,
                                cornerRadius = 8.dp,
                            )
                            Spacer(Modifier.width(10.dp))
                            Column {
                                Text(
                                    text = playlist.title,
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                                Text(
                                    text = "${playlist.trackCount} songs",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        },
    )
}

/** Shown inside a tab when the library has no tracks yet. */
@Composable
private fun EmptyTabState(
    onImportFolder: () -> Unit,
    onImportFiles: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = "No music in your library yet",
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Text(
            text = "Your library only contains what you import — folders or " +
                "files you add yourself. Nothing on this device is scanned.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            TextButton(onClick = onImportFolder) { Text("Add folder") }
            TextButton(onClick = onImportFiles) { Text("Add files") }
        }
    }
}

// ----------------------------------------------------------------- Albums

@Composable
private fun AlbumsTab(viewModel: PlayerViewModel, albums: List<AlbumGroup>) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(
            start = 12.dp, end = 12.dp, top = 8.dp,
            bottom = (dockOverlayHeightDp() + 24f).dp,
        ),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        items(albums, key = { it.name }) { album ->
            GroupRow(
                title = album.name,
                subtitle = "${album.artist} • ${album.tracks.size} tracks • ${album.year}",
                colors = album.tracks.first().gradientColors,
                isCircle = false,
                onClick = {
                    val ids = album.tracks.map { it.id }
                    viewModel.playTrack(ids.first(), ids)
                },
            )
        }
    }
}

// ---------------------------------------------------------------- Artists

@Composable
private fun ArtistsTab(viewModel: PlayerViewModel, artists: List<ArtistGroup>) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(
            start = 12.dp, end = 12.dp, top = 8.dp,
            bottom = (dockOverlayHeightDp() + 24f).dp,
        ),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        items(artists, key = { it.name }) { artist ->
            GroupRow(
                title = artist.name,
                subtitle = "${artist.tracks.size} ${if (artist.tracks.size == 1) "track" else "tracks"}",
                colors = artist.tracks.first().gradientColors,
                isCircle = true,
                onClick = {
                    val ids = artist.tracks.map { it.id }
                    viewModel.playTrack(ids.first(), ids)
                },
            )
        }
    }
}

// ----------------------------------------------------------------- Genres

@Composable
private fun GenresTab(viewModel: PlayerViewModel, genres: List<GenreGroup>) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(
            start = 12.dp, end = 12.dp, top = 8.dp,
            bottom = (dockOverlayHeightDp() + 24f).dp,
        ),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        items(genres, key = { it.name }) { genre ->
            GroupRow(
                title = genre.name,
                subtitle = "${genre.tracks.size} ${if (genre.tracks.size == 1) "track" else "tracks"}",
                colors = genre.tracks.first().gradientColors,
                isCircle = false,
                onClick = {
                    val ids = genre.tracks.map { it.id }
                    viewModel.playTrack(ids.first(), ids)
                },
            )
        }
    }
}

// -------------------------------------------------------------- Playlists

@Composable
private fun PlaylistsTab(
    viewModel: PlayerViewModel,
    playlists: List<Playlist>,
    onOpenPlaylist: (String) -> Unit,
) {
    var showCreateDialog by remember { mutableStateOf(false) }
    var newPlaylistTitle by remember { mutableStateOf("") }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(
            start = 12.dp, end = 12.dp, top = 8.dp,
            bottom = (dockOverlayHeightDp() + 24f).dp,
        ),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TextButton(onClick = { showCreateDialog = true }) {
                    Icon(
                        imageVector = Icons.Filled.Add,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(Modifier.width(6.dp))
                    Text("New playlist")
                }
            }
        }
        if (playlists.isEmpty()) {
            item {
                Text(
                    text = "No playlists yet — create one to organise your music.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 8.dp),
                )
            }
        }
        items(playlists, key = { it.id }) { playlist ->
            PlaylistRow(
                playlist = playlist,
                onOpen = { onOpenPlaylist(playlist.id) },
                onPlay = {
                    playlist.trackIds.firstOrNull()?.let {
                        viewModel.playTrack(it, playlist.trackIds)
                    }
                },
            )
        }
    }

    if (showCreateDialog) {
        AlertDialog(
            onDismissRequest = { showCreateDialog = false },
            title = { Text("New playlist") },
            text = {
                OutlinedTextField(
                    value = newPlaylistTitle,
                    onValueChange = { newPlaylistTitle = it },
                    label = { Text("Playlist title") },
                    singleLine = true,
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        val title = newPlaylistTitle.trim()
                        if (title.isNotEmpty()) {
                            viewModel.createPlaylist(title, "", emptyList())
                            newPlaylistTitle = ""
                            showCreateDialog = false
                        }
                    },
                ) { Text("Create") }
            },
            dismissButton = {
                TextButton(onClick = { showCreateDialog = false }) { Text("Cancel") }
            },
        )
    }
}

@Composable
private fun PlaylistRow(
    playlist: Playlist,
    onOpen: () -> Unit,
    onPlay: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onOpen)
            .padding(horizontal = 8.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        GradientCover(colors = playlist.gradientColors, size = 48.dp, cornerRadius = 10.dp)
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = playlist.title,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onBackground,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = "${playlist.trackCount} songs • ${playlist.createdBy}",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        IconButton(onClick = onPlay) {
            Icon(
                imageVector = Icons.Filled.PlayArrow,
                contentDescription = "Play ${playlist.title}",
                tint = MaterialTheme.colorScheme.primary,
            )
        }
    }
}

// ------------------------------------------------------ Playlist detail

/**
 * Playlist detail — tracks resolved from `playlist.trackIds` via
 * [PlayerViewModel.trackById], with per-track move up/down that reorders via
 * [PlayerViewModel.reorderPlaylist], remove-from-playlist, play and a
 * delete-playlist button in the header.
 */
@Composable
private fun PlaylistDetailScreen(
    viewModel: PlayerViewModel,
    playlist: Playlist,
    onBack: () -> Unit,
) {
    val currentTrackId by viewModel.currentTrackId.collectAsState()
    val playlistIds = playlist.trackIds
    val playlistTracks = playlistIds.mapNotNull { viewModel.trackById(it) }

    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onBack) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = "Back to library",
                    tint = MaterialTheme.colorScheme.onBackground,
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = playlist.title,
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onBackground,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = "${playlist.trackCount} songs • ${playlist.createdBy}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            IconButton(
                onClick = {
                    playlistIds.firstOrNull()?.let { viewModel.playTrack(it, playlistIds) }
                },
            ) {
                Icon(
                    imageVector = Icons.Filled.PlayArrow,
                    contentDescription = "Play playlist",
                    tint = MaterialTheme.colorScheme.primary,
                )
            }
            IconButton(onClick = {
                viewModel.deletePlaylist(playlist.id)
                onBack()
            }) {
                Icon(
                    imageVector = Icons.Filled.Delete,
                    contentDescription = "Delete playlist",
                    tint = MaterialTheme.colorScheme.error,
                )
            }
        }

        if (playlistTracks.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(24.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = "This playlist is empty — add tracks from the Tracks tab.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            return
        }

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 4.dp, bottom = 148.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            itemsIndexed(playlistIds, key = { _, id -> id }) { index, trackId ->
                val track = viewModel.trackById(trackId) ?: return@itemsIndexed
                val isCurrent = trackId == currentTrackId
                val vividGlass = GlassManager.current == GlassStrength.VIVID
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(
                            when {
                                isCurrent -> MaterialTheme.colorScheme.primary.copy(alpha = 0.10f)
                                vividGlass -> MaterialTheme.colorScheme.surface.copy(alpha = 0.22f)
                                else -> Color.Transparent
                            },
                        )
                        .clickable { viewModel.playTrack(trackId, playlistIds) }
                        .padding(horizontal = 8.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    GradientCover(colors = track.gradientColors, size = 44.dp, cornerRadius = 8.dp)
                    Spacer(Modifier.width(10.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = track.title,
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = if (isCurrent) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.onBackground
                            },
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = track.artist,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    IconButton(
                        onClick = {
                            viewModel.reorderPlaylist(
                                playlist.id,
                                moved(playlistIds, index, index - 1),
                            )
                        },
                        enabled = index > 0,
                    ) {
                        Icon(
                            imageVector = Icons.Filled.KeyboardArrowUp,
                            contentDescription = "Move track up",
                            tint = if (index > 0) {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.35f)
                            },
                            modifier = Modifier.size(20.dp),
                        )
                    }
                    IconButton(
                        onClick = {
                            viewModel.reorderPlaylist(
                                playlist.id,
                                moved(playlistIds, index, index + 1),
                            )
                        },
                        enabled = index < playlistIds.size - 1,
                    ) {
                        Icon(
                            imageVector = Icons.Filled.KeyboardArrowDown,
                            contentDescription = "Move track down",
                            tint = if (index < playlistIds.size - 1) {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.35f)
                            },
                            modifier = Modifier.size(20.dp),
                        )
                    }
                    IconButton(
                        onClick = { viewModel.removeTrackFromPlaylist(playlist.id, trackId) },
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Delete,
                            contentDescription = "Remove from playlist",
                            tint = MaterialTheme.colorScheme.error,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }
            }
        }
    }
}

/** Generic grouping row with gradient cover (album / artist / genre). */
@Composable
private fun GroupRow(
    title: String,
    subtitle: String,
    colors: List<Color>,
    isCircle: Boolean,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(48.dp)
                .clip(if (isCircle) CircleShape else RoundedCornerShape(14.dp))
                .background(Brush.linearGradient(colors)),
            contentAlignment = Alignment.Center,
        ) { }
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onBackground,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
