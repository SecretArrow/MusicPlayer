package com.musicplayer.app.ui.screens

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DirectionsCar
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.PlayCircle
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.UploadFile
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.musicplayer.app.BuildConfig
import com.musicplayer.app.data.EqPresets
import com.musicplayer.app.media.AutoContentStyle
import com.musicplayer.app.ui.navigation.dockOverlayHeightDp
import com.musicplayer.app.ui.theme.AmbientStyle
import com.musicplayer.app.ui.theme.BuiltInThemes
import com.musicplayer.app.ui.theme.GlassStrength
import com.musicplayer.app.ui.theme.PlayerTheme
import com.musicplayer.app.ui.theme.ThemeManager
import com.musicplayer.app.ui.theme.ambientStyleByKey
import com.musicplayer.app.ui.theme.glassContainerColor
import com.musicplayer.app.ui.theme.glassRim
import com.musicplayer.app.ui.theme.glassStrengthByKey
import com.musicplayer.app.ui.theme.cardCornerRadius
import com.musicplayer.app.ui.theme.coverShape
import com.musicplayer.app.viewmodel.PlayerViewModel
import kotlin.math.abs
import kotlin.math.roundToInt

private val PLAYBACK_RATES = listOf(0.5f, 0.75f, 1f, 1.25f, 1.5f, 2f)

private val QUALITY_LABELS = mapOf(
    PlayerViewModel.QUALITY_LOW to "Low (96 kbps)",
    PlayerViewModel.QUALITY_HIGH to "High (320 kbps)",
    PlayerViewModel.QUALITY_LOSSLESS to "Lossless (FLAC 24-bit)",
)

private fun snapRate(value: Float): Float =
    PLAYBACK_RATES.minByOrNull { abs(it - value) } ?: 1f

private fun formatDb(v: Int): String = if (v > 0) "+$v" else "$v"

/** One hub row: icon + title + description + chevron. */
private data class SettingsEntry(
    val icon: androidx.compose.ui.graphics.vector.ImageVector,
    val title: String,
    val description: String,
)

private val settingsEntries = listOf(
    SettingsEntry(Icons.Filled.Palette, "Appearance", "10 themes — each restyles colors, shapes and layout"),
    SettingsEntry(Icons.Filled.MusicNote, "Library", "Rescan device, import folders and files"),
    SettingsEntry(Icons.Filled.GraphicEq, "Equalizer", "10 bands, -12…+12 dB, presets"),
    SettingsEntry(Icons.Filled.Tune, "Playback", "Speed, fade transitions, audio quality"),
    SettingsEntry(Icons.Filled.DirectionsCar, "Android Auto", "Car browsing, sections, layout, voice search"),
    SettingsEntry(Icons.Filled.Info, "About", "Version and app info"),
)

/**
 * Settings hub — a clear list of sections; each row opens its own full-screen
 * page (an activity-equivalent route: Appearance / Library / Equalizer /
 * Playback / About) so every setting gets room and the parent stays clean.
 */
@Composable
fun SettingsScreen(
    viewModel: PlayerViewModel,
    onOpenSection: (String) -> Unit = {},
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 16.dp),
    ) {
        Spacer(Modifier.height(10.dp))
        Text(
            text = "Settings",
            style = MaterialTheme.typography.displaySmall,
            fontWeight = FontWeight.Light,
            color = MaterialTheme.colorScheme.onBackground,
        )
        Spacer(Modifier.height(4.dp))
        Text(
            text = "Each section opens its own screen",
            style = MaterialTheme.typography.labelMedium,
            letterSpacing = 0.8.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(16.dp))
        settingsEntries.forEach { entry ->
            SettingsEntryRow(entry = entry, onClick = { onOpenSection(entry.title) })
            Spacer(Modifier.height(10.dp))
        }
        Spacer(Modifier.height(dockOverlayHeightDp().dp + 24.dp))
    }
}

@Composable
private fun SettingsEntryRow(entry: SettingsEntry, onClick: () -> Unit) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(18.dp),
        color = glassContainerColor(MaterialTheme.colorScheme.surfaceContainerLow),
        border = BorderStroke(1.dp, glassRim()),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(42.dp)
                    .clip(RoundedCornerShape(13.dp))
                    .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = entry.icon,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(20.dp),
                )
            }
            Spacer(Modifier.width(14.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = entry.title,
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = entry.description,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Icon(
                imageVector = Icons.Filled.ChevronRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/** Shared full-screen scaffold for every settings sub-page. */
@Composable
private fun SettingsSubScreen(
    title: String,
    onBack: () -> Unit,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(
                start = 20.dp, end = 20.dp, top = 16.dp,
                bottom = dockOverlayHeightDp().dp + 24.dp,
            ),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            PillIconButton(
                icon = Icons.AutoMirrored.Filled.ArrowBack,
                contentDescription = "Back to settings",
                onClick = onBack,
            )
            Spacer(Modifier.width(12.dp))
            Text(
                text = title,
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.Light,
                color = MaterialTheme.colorScheme.onBackground,
            )
        }
        Spacer(Modifier.height(10.dp))
        content()
    }
}

// ------------------------------------------------------------ pages

/** Appearance page — full theme picker with per-layout notes. */
@Composable
fun AppearanceSettingsScreen(viewModel: PlayerViewModel, onBack: () -> Unit) {
    val selectedTheme = ThemeManager.currentTheme
    val ambient by viewModel.ambientStyle.collectAsState()
    val ambientStyle = ambientStyleByKey(ambient)
    SettingsSubScreen(title = "Appearance", onBack = onBack) {
        Text(
            text = "Each theme restyles the whole player — colors, cover shapes and the Now Playing layout.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(10.dp))
        BuiltInThemes.chunked(2).forEach { rowThemes ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                rowThemes.forEach { theme ->
                    Box(modifier = Modifier.weight(1f)) {
                        ThemeCard(
                            theme = theme,
                            selected = theme.key == selectedTheme.key,
                            onSelect = { viewModel.selectTheme(theme.key) },
                        )
                    }
                }
            }
            Spacer(Modifier.height(10.dp))
        }
        Spacer(Modifier.height(6.dp))
        Text(
            text = "Glass & transparency",
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onBackground,
        )
        Spacer(Modifier.height(4.dp))
        Text(
            text = "Frosted translucent panels — the floating dock, mini player, " +
                "cards and controls let the backdrop glow through. Vivid goes " +
                "clearer and tints the panes with the theme accent.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(8.dp))
        val glass by viewModel.glassStrength.collectAsState()
        SettingDropdown(
            options = GlassStrength.entries,
            selected = glassStrengthByKey(glass),
            label = { it.label },
            onSelect = { viewModel.setGlassStrength(it) },
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(6.dp))
        Text(
            text = "Animated background",
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onBackground,
        )
        Spacer(Modifier.height(4.dp))
        Text(
            text = "Optional animated art behind every screen — flowing particles, " +
                "aurora, starfield and more. Off saves battery.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(8.dp))
        SettingDropdown(
            options = AmbientStyle.entries,
            selected = ambientStyle,
            label = { it.label },
            onSelect = { viewModel.setAmbientStyle(it) },
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

/** Library page — track count, rescan, folder/file import. */
@Composable
fun LibrarySettingsScreen(viewModel: PlayerViewModel, onBack: () -> Unit) {
    val context = LocalContext.current
    val library by viewModel.library.collectAsState()
    val scanProgress by viewModel.scanProgress.collectAsState()
    val importFolders by viewModel.importFolders.collectAsState()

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

    SettingsSubScreen(title = "Library", onBack = onBack) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "${library.size} ${if (library.size == 1) "track" else "tracks"} in your library",
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onBackground,
                )
                Text(
                    text = scanProgress?.label
                        ?: "Imported sources only — the device is never scanned",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.primary.takeIf { scanProgress != null }
                        ?: MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            IconButton(onClick = { viewModel.rescanImported() }) {
                Icon(
                    imageVector = Icons.Filled.Refresh,
                    contentDescription = "Refresh imported folders and files",
                    tint = MaterialTheme.colorScheme.primary,
                )
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TextButton(onClick = { importFolderLauncher.launch(null) }) {
                Icon(
                    imageVector = Icons.Filled.FolderOpen,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(Modifier.width(6.dp))
                Text("Import folder")
            }
            TextButton(onClick = { importFilesLauncher.launch(arrayOf("audio/*")) }) {
                Icon(
                    imageVector = Icons.Filled.UploadFile,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(Modifier.width(6.dp))
                Text("Import files")
            }
        }
        Spacer(Modifier.height(16.dp))
        Text(
            text = "Privacy: only your imported folders and files appear in " +
                "the library — nothing else on this device is ever scanned.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(8.dp))
        Text(
            text = "Imported folders",
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onBackground,
        )
        if (importFolders.isEmpty()) {
            Text(
                text = "No folders imported yet.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else {
            importFolders.forEach { folder ->
                Row(
                    modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        imageVector = Icons.Filled.FolderOpen,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = folder.label,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onBackground,
                        modifier = Modifier.weight(1f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    IconButton(onClick = { viewModel.removeImportFolder(folder.uriKey) }) {
                        Icon(
                            imageVector = Icons.Filled.Delete,
                            contentDescription = "Remove folder from library",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }
            }
        }
    }
}

/** Equalizer page — enable switch, preset dropdown, 10 vertical faders. */
@Composable
fun EqualizerSettingsScreen(viewModel: PlayerViewModel, onBack: () -> Unit) {
    val eq by viewModel.eq.collectAsState()

    SettingsSubScreen(title = "Equalizer", onBack = onBack) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                imageVector = Icons.Filled.GraphicEq,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(18.dp),
            )
            Spacer(Modifier.width(8.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Enable equalizer",
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onBackground,
                )
                Text(
                    text = "10 bands, -12…+12 dB",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Switch(
                checked = eq.enabled,
                onCheckedChange = { viewModel.setEqEnabled(it) },
            )
        }

        Spacer(Modifier.height(8.dp))
        SettingDropdown(
            options = EqPresets.PRESETS.keys.toList(),
            selected = eq.preset,
            label = { it.replaceFirstChar { c -> c.uppercase() } },
            onSelect = { viewModel.applyEqPresetAndEnable(it) },
            modifier = Modifier.width(220.dp),
        )

        Spacer(Modifier.height(12.dp))
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(180.dp)
                .alpha(if (eq.enabled) 1f else 0.5f),
        ) {
            eq.bands.forEachIndexed { index, band ->
                Column(
                    modifier = Modifier.weight(1f),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    VerticalSlider(
                        value = band.toFloat(),
                        onValueChange = { viewModel.setEqBand(index, it.roundToInt()) },
                        modifier = Modifier.weight(1f),
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = formatDb(band),
                        style = MaterialTheme.typography.labelSmall,
                        color = if (band != 0) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                    )
                    Text(
                        text = EqPresets.BAND_LABELS.getOrElse(index) { "" },
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

/** Playback page — speed slider, crossfade toggle, quality dropdown. */
@Composable
fun PlaybackSettingsScreen(viewModel: PlayerViewModel, onBack: () -> Unit) {
    val playbackSpeed by viewModel.playbackSpeed.collectAsState()
    val crossfade by viewModel.crossfade.collectAsState()
    val audioQuality by viewModel.audioQuality.collectAsState()

    SettingsSubScreen(title = "Playback", onBack = onBack) {
        Column(modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
            Text(
                text = "Playback speed",
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onBackground,
            )
            Text(
                text = "%.2fx".format(playbackSpeed),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.primary,
            )
            Slider(
                value = snapRate(playbackSpeed),
                onValueChange = { viewModel.setPlaybackSpeed(snapRate(it)) },
                valueRange = 0.5f..2f,
                colors = SliderDefaults.colors(
                    activeTrackColor = MaterialTheme.colorScheme.primary,
                    thumbColor = MaterialTheme.colorScheme.primary,
                ),
            )
        }

        ToggleRow(
            label = "Fade transitions",
            description = "Smooth fade in/out on play, pause and track change",
            checked = crossfade,
            onCheckedChange = { viewModel.setCrossfade(it) },
        )

        Row(
            modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Audio quality",
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onBackground,
                )
                Text(
                    text = "Preferred bitrate for local playback",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            SettingDropdown(
                options = QUALITY_LABELS.keys.toList(),
                selected = audioQuality,
                label = { QUALITY_LABELS[it] ?: it },
                onSelect = { viewModel.setAudioQuality(it) },
                modifier = Modifier.width(190.dp),
            )
        }
    }
}

/** Android Auto page — car browse tree shape, layout hints and voice search. */
@Composable
fun AutoSettingsScreen(viewModel: PlayerViewModel, onBack: () -> Unit) {
    val auto by viewModel.autoSettings.collectAsState()

    SettingsSubScreen(title = "Android Auto", onBack = onBack) {
        Text(
            text = "MusicPlayer appears on Android Auto head units through its " +
                "media library service — the same real library, playlists and " +
                "playback as on the phone. These settings shape the car screen " +
                "only; playback from the phone notification is unaffected.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        ToggleRow(
            label = "Android Auto",
            description = "Show the library and playback controls on the car screen",
            checked = auto.enabled,
            onCheckedChange = { viewModel.setAutoSettings(auto.copy(enabled = it)) },
        )

        Spacer(Modifier.height(6.dp))
        Text(
            text = "Browse sections",
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onBackground,
        )
        Text(
            text = "Choose which folders appear at the root of the car's browse screen. " +
                "Playlists also need at least one playlist to exist.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        ToggleRow(
            label = "Albums",
            description = "Browse the library album by album",
            checked = auto.showAlbums,
            onCheckedChange = { viewModel.setAutoSettings(auto.copy(showAlbums = it)) },
        )
        ToggleRow(
            label = "Artists",
            description = "Browse tracks grouped by artist",
            checked = auto.showArtists,
            onCheckedChange = { viewModel.setAutoSettings(auto.copy(showArtists = it)) },
        )
        ToggleRow(
            label = "Genres",
            description = "Browse tracks grouped by genre",
            checked = auto.showGenres,
            onCheckedChange = { viewModel.setAutoSettings(auto.copy(showGenres = it)) },
        )
        ToggleRow(
            label = "Tracks",
            description = "One flat list of every track",
            checked = auto.showTracks,
            onCheckedChange = { viewModel.setAutoSettings(auto.copy(showTracks = it)) },
        )
        ToggleRow(
            label = "Playlists",
            description = "Your playlists, when any exist",
            checked = auto.showPlaylists,
            onCheckedChange = { viewModel.setAutoSettings(auto.copy(showPlaylists = it)) },
        )

        Spacer(Modifier.height(6.dp))
        Text(
            text = "Layout",
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onBackground,
        )
        Row(
            modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Content style",
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onBackground,
                )
                Text(
                    text = "Grid shows cover tiles; list is compact. Some head units ignore this hint.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            SettingDropdown(
                options = AutoContentStyle.entries,
                selected = auto.contentStyle,
                label = { it.label },
                onSelect = { viewModel.setAutoSettings(auto.copy(contentStyle = it)) },
                modifier = Modifier.width(190.dp),
            )
        }

        Spacer(Modifier.height(6.dp))
        Text(
            text = "Voice",
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onBackground,
        )
        ToggleRow(
            label = "Voice search",
            description = "\"Hey Google, play …\" searches this library's tracks by title, artist or album",
            checked = auto.voiceSearch,
            onCheckedChange = { viewModel.setAutoSettings(auto.copy(voiceSearch = it)) },
        )
    }
}

/** About page — logo, version, description, recently played. */
@Composable
fun AboutSettingsScreen(viewModel: PlayerViewModel, onBack: () -> Unit) {
    val library by viewModel.library.collectAsState()
    val recentPlayed by viewModel.recentPlayed.collectAsState()
    val recentTitles = remember(recentPlayed, library) {
        recentPlayed.take(3).mapNotNull { id ->
            viewModel.trackById(id)?.title
        }
    }

    SettingsSubScreen(title = "About", onBack = onBack) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(MaterialTheme.colorScheme.surface)
                .border(
                    BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                    RoundedCornerShape(14.dp),
                )
                .padding(20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.15f)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Filled.MusicNote,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(24.dp),
                )
            }
            Spacer(Modifier.height(10.dp))
            Text(
                text = "Aurora Player",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = "Version ${BuildConfig.VERSION_NAME}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(8.dp))
            Text(
                text = "Plays the audio files stored on your device. " +
                    "The library is built by scanning local storage or importing " +
                    "folders and files. Cover art is rendered with gradients. " +
                    "Built with Jetpack Compose and Material 3.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(8.dp))
            Text(
                text = "Recently played: " +
                    recentTitles.joinToString(", ").ifEmpty { "—" },
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

// ------------------------------------------------------------- helpers

@Composable
private fun ToggleRow(
    label: String,
    description: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = label,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onBackground,
            )
            Text(
                text = description,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

/**
 * Theme swatch card — the preview now renders the theme's own layout form:
 * a circle on Vinyl, a near-square on Cyber, a tile grid hint on Mosaic,
 * etc. (colors from the palette, shape from [PlayerTheme.layout]).
 */
@Composable
private fun ThemeCard(theme: PlayerTheme, selected: Boolean, onSelect: () -> Unit) {
    val borderColor =
        if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(glassContainerColor(MaterialTheme.colorScheme.surface))
            .border(
                BorderStroke(if (selected) 2.dp else 1.dp, borderColor),
                RoundedCornerShape(14.dp),
            )
            .clickable(onClick = onSelect)
            .padding(10.dp),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(56.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(Brush.linearGradient(listOf(theme.background, theme.surface))),
        ) {
            // Per-layout preview artifact: the cover shape the theme uses.
            Box(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(8.dp)
                    .size(30.dp)
                    .clip(theme.layout.coverShape())
                    .background(theme.accent),
            )
            if (selected) {
                Icon(
                    imageVector = Icons.Filled.Check,
                    contentDescription = "Selected theme",
                    tint = theme.accent,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(6.dp)
                        .size(16.dp),
                )
            }
        }
        Spacer(Modifier.height(6.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .size(10.dp)
                    .clip(CircleShape)
                    .background(theme.accent),
            )
            Spacer(Modifier.width(6.dp))
            Text(
                text = theme.label,
                style = MaterialTheme.typography.bodySmall,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onBackground,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Text(
            text = theme.description,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** Read-only dropdown built from stable M3 APIs (DropdownMenu + custom trigger). */
@Composable
private fun <T> SettingDropdown(
    options: List<T>,
    selected: T,
    label: (T) -> String,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier,
) {
    var expanded by remember { mutableStateOf(false) }
    Box(modifier = modifier) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(10.dp))
                .background(glassContainerColor(MaterialTheme.colorScheme.surface))
                .border(
                    BorderStroke(1.dp, glassRim()),
                    RoundedCornerShape(10.dp),
                )
                .clickable { expanded = true }
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = label(selected),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Icon(
                imageVector = Icons.Filled.ExpandMore,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(18.dp),
            )
        }
        DropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false },
        ) {
            options.forEach { option ->
                DropdownMenuItem(
                    text = {
                        Text(
                            text = label(option),
                            color = if (option == selected) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.onSurface
                            },
                        )
                    },
                    onClick = {
                        onSelect(option)
                        expanded = false
                    },
                )
            }
        }
    }
}

/**
 * Vertical fader for the EQ — a horizontal [Slider] rotated 270° so the max
 * value (+12 dB) points up. The layout modifier swaps the measured size so
 * the rotated control fits its box exactly.
 */
@Composable
private fun VerticalSlider(
    value: Float,
    onValueChange: (Float) -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(modifier = modifier, contentAlignment = Alignment.Center) {
        Slider(
            value = value,
            onValueChange = onValueChange,
            valueRange = EqPresets.MIN_DB.toFloat()..EqPresets.MAX_DB.toFloat(),
            steps = 23, // 25 discrete stops: -12 … +12 dB in 1 dB steps
            modifier = Modifier
                .graphicsLayer {
                    rotationZ = 270f
                    transformOrigin = TransformOrigin.Center
                }
                .layout { measurable, constraints ->
                    val placeable = measurable.measure(
                        Constraints.fixed(
                            width = constraints.maxHeight,
                            height = constraints.maxWidth,
                        ),
                    )
                    layout(placeable.width, placeable.height) {
                        placeable.place(
                            x = -(placeable.height - constraints.maxWidth) / 2,
                            y = -(placeable.width - constraints.maxHeight) / 2,
                        )
                    }
                },
        )
    }
}
