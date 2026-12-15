package com.musicplayer.app.ui.navigation

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.PlayCircle
import androidx.compose.material.icons.filled.QueueMusic
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.musicplayer.app.ui.screens.AboutSettingsScreen
import com.musicplayer.app.ui.screens.AppearanceSettingsScreen
import com.musicplayer.app.ui.screens.EqualizerSettingsScreen
import com.musicplayer.app.ui.screens.HomeScreen
import com.musicplayer.app.ui.screens.LibraryScreen
import com.musicplayer.app.ui.screens.LibrarySettingsScreen
import com.musicplayer.app.ui.screens.PlaybackSettingsScreen
import com.musicplayer.app.ui.screens.PlayerScreen
import com.musicplayer.app.ui.screens.QueueScreen
import com.musicplayer.app.ui.screens.SettingsScreen
import com.musicplayer.app.ui.theme.AmbientManager
import com.musicplayer.app.ui.theme.AmbientStyle
import com.musicplayer.app.viewmodel.PlayerViewModel

/** Route names — home, player, library, queue, settings + settings sub-pages. */
object Routes {
    const val HOME = "home"
    const val PLAYER = "player"
    const val LIBRARY = "library"
    const val QUEUE = "queue"
    const val SETTINGS = "settings"
    const val SETTINGS_APPEARANCE = "settings/appearance"
    const val SETTINGS_LIBRARY = "settings/library"
    const val SETTINGS_EQUALIZER = "settings/equalizer"
    const val SETTINGS_PLAYBACK = "settings/playback"
    const val SETTINGS_ABOUT = "settings/about"
}

private data class BottomDestination(
    val route: String,
    val label: String,
    val icon: ImageVector,
)

// Tab order: Home → Library → Player → Queue → Settings. Library before
// Player because browsing/picking a track is the entry point to playback;
// placing Player first when nothing is loaded yet felt dead on cold start.
private val bottomDestinations = listOf(
    BottomDestination(Routes.HOME, "Home", Icons.Filled.Home),
    BottomDestination(Routes.LIBRARY, "Library", Icons.Filled.LibraryMusic),
    BottomDestination(Routes.PLAYER, "Player", Icons.Filled.PlayCircle),
    BottomDestination(Routes.QUEUE, "Queue", Icons.Filled.QueueMusic),
    BottomDestination(Routes.SETTINGS, "Settings", Icons.Filled.Settings),
)

/**
 * Navigation host — bottom [NavigationBar] + [NavHost] with the five routes,
 * plus a persistent mini player above the bar. All destinations share the
 * same [PlayerViewModel] instance so playback continues across screens.
 *
 * @param onRequestPermission launches the system audio-read permission
 * dialog; used by Home / Library / Settings when library data is needed but
 * access has not been granted yet.
 */
@Composable
fun MusicPlayerNav(
    viewModel: PlayerViewModel,
    onRequestPermission: () -> Unit = {},
) {
    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route

    // While the ambient background runs, the scaffold (and the nav bar)
    // turn translucent so the animated art shows through from the root layer
    // beneath everything.
    val ambientOn = AmbientManager.current != AmbientStyle.OFF

    Scaffold(
        containerColor = if (ambientOn) Color.Transparent
        else MaterialTheme.colorScheme.background,
        bottomBar = {
            Column {
                if (currentRoute != Routes.PLAYER) {
                    MiniPlayerBar(
                        viewModel = viewModel,
                        onOpenPlayer = { navController.navigateSingleTop(Routes.PLAYER) },
                    )
                }
                NavigationBar(
                    containerColor = if (ambientOn) {
                        MaterialTheme.colorScheme.surface.copy(alpha = 0.88f)
                    } else {
                        MaterialTheme.colorScheme.surface
                    },
                    contentColor = MaterialTheme.colorScheme.onSurface,
                ) {
                    bottomDestinations.forEach { destination ->
                        NavigationBarItem(
                            selected = currentRoute == destination.route,
                            onClick = { navController.navigateSingleTop(destination.route) },
                            icon = {
                                Icon(
                                    imageVector = destination.icon,
                                    contentDescription = destination.label,
                                )
                            },
                            label = { Text(destination.label) },
                        )
                    }
                }
            }
        },
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
        ) {
            NavHost(
                navController = navController,
                startDestination = Routes.HOME,
            ) {
                composable(Routes.HOME) {
                    HomeScreen(
                        viewModel = viewModel,
                        onOpenPlayer = { navController.navigateSingleTop(Routes.PLAYER) },
                        onRequestPermission = onRequestPermission,
                    )
                }
                composable(Routes.PLAYER) {
                    PlayerScreen(
                        viewModel = viewModel,
                        onClose = { navController.popBackStack() },
                    )
                }
                composable(Routes.LIBRARY) {
                    LibraryScreen(
                        viewModel = viewModel,
                        onRequestPermission = onRequestPermission,
                    )
                }
                composable(Routes.QUEUE) {
                    QueueScreen(viewModel = viewModel)
                }
                composable(Routes.SETTINGS) {
                    SettingsScreen(
                        viewModel = viewModel,
                        onRequestPermission = onRequestPermission,
                        onOpenSection = { title ->
                            val route = when (title) {
                                "Appearance" -> Routes.SETTINGS_APPEARANCE
                                "Library" -> Routes.SETTINGS_LIBRARY
                                "Equalizer" -> Routes.SETTINGS_EQUALIZER
                                "Playback" -> Routes.SETTINGS_PLAYBACK
                                "About" -> Routes.SETTINGS_ABOUT
                                else -> return@SettingsScreen
                            }
                            navController.navigate(route)
                        },
                    )
                }
                composable(Routes.SETTINGS_APPEARANCE) {
                    AppearanceSettingsScreen(
                        viewModel = viewModel,
                        onBack = { navController.popBackStack() },
                    )
                }
                composable(Routes.SETTINGS_LIBRARY) {
                    LibrarySettingsScreen(
                        viewModel = viewModel,
                        onBack = { navController.popBackStack() },
                    )
                }
                composable(Routes.SETTINGS_EQUALIZER) {
                    EqualizerSettingsScreen(
                        viewModel = viewModel,
                        onBack = { navController.popBackStack() },
                    )
                }
                composable(Routes.SETTINGS_PLAYBACK) {
                    PlaybackSettingsScreen(
                        viewModel = viewModel,
                        onBack = { navController.popBackStack() },
                    )
                }
                composable(Routes.SETTINGS_ABOUT) {
                    AboutSettingsScreen(
                        viewModel = viewModel,
                        onBack = { navController.popBackStack() },
                    )
                }
            }
        }
    }
}

/** Single-top navigation between top-level destinations (keeps scroll state). */
private fun NavHostController.navigateSingleTop(route: String) {
    navigate(route) {
        popUpTo(graph.findStartDestination().id) { saveState = true }
        launchSingleTop = true
        restoreState = true
    }
}

/** Compact persistent player above the bottom bar. */
@Composable
private fun MiniPlayerBar(viewModel: PlayerViewModel, onOpenPlayer: () -> Unit) {
    val track by viewModel.currentTrack.collectAsState()
    val isPlaying by viewModel.isPlaying.collectAsState()
    val current = track ?: return

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 6.dp),
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        tonalElevation = 3.dp,
    ) {
        Row(
            modifier = Modifier
                .clickable(onClick = onOpenPlayer)
                .padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(Brush.linearGradient(current.gradientColors)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Filled.MusicNote,
                    contentDescription = null,
                    tint = Color.White.copy(alpha = 0.85f),
                    modifier = Modifier.size(20.dp),
                )
            }
            Spacer(Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = current.title,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = current.artist,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            MiniPlayerIconButton(
                icon = if (isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                contentDescription = if (isPlaying) "Pause" else "Play",
                onClick = { viewModel.togglePlayPause() },
            )
            MiniPlayerIconButton(
                icon = Icons.Filled.SkipNext,
                contentDescription = "Next track",
                onClick = { viewModel.next() },
            )
        }
    }
}

@Composable
private fun MiniPlayerIconButton(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
) {
    IconButton(onClick = onClick) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = MaterialTheme.colorScheme.onSurface,
        )
    }
}
