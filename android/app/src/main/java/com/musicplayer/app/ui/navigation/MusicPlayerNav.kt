package com.musicplayer.app.ui.navigation

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.material.icons.filled.PlayCircle
import androidx.compose.material.icons.filled.QueueMusic
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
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
import com.musicplayer.app.ui.screens.AutoSettingsScreen
import com.musicplayer.app.ui.screens.EqualizerSettingsScreen
import com.musicplayer.app.ui.screens.HomeScreen
import com.musicplayer.app.ui.screens.LibraryScreen
import com.musicplayer.app.ui.screens.LibrarySettingsScreen
import com.musicplayer.app.ui.screens.PlaybackSettingsScreen
import com.musicplayer.app.ui.screens.PlayerScreen
import com.musicplayer.app.ui.screens.QueueScreen
import com.musicplayer.app.ui.screens.SettingsScreen
import com.musicplayer.app.ui.theme.backdropActive
import com.musicplayer.app.ui.theme.glassPanel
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
    const val SETTINGS_AUTO = "settings/auto"
    const val SETTINGS_ABOUT = "settings/about"
}

private data class BottomDestination(
    val route: String,
    val label: String,
    val icon: ImageVector,
)

/**
 * Height (px) of the floating dock column (mini player + dock, WITHOUT the
 * system navigation bar — that is handled by navigationBarsPadding on the
 * same column). Measured live in [MusicPlayerNav] and read by screens so
 * their scrollable content can pad past the overlay exactly, instead of a
 * hardcoded guess that let the last rows slide under the dock.
 */
object OverlayMetrics {
    // Compose state so screens reading the value recompose when the dock
    // is first measured (or its height changes with the mini player).
    var dockColumnHeightPx by mutableStateOf(0)
        private set

    fun update(px: Int) {
        dockColumnHeightPx = px
    }
}

/**
 * Convenience: current dock-column height in dp (0 before first measure).
 * Screens read this INSIDE composition so a dock-size change recomposes them.
 */
@Composable
fun dockOverlayHeightDp(): Float {
    val px = OverlayMetrics.dockColumnHeightPx  // observe via recomposition reads
    val density = LocalDensity.current
    return with(density) { px.toDp().value }
}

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
 */
@Composable
fun MusicPlayerNav(
    viewModel: PlayerViewModel,
) {
    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route

    // While any backdrop layer runs (ambient art or glass), the scaffold
    // turns translucent so it shows through from the root layer beneath.
    val ambientOn = backdropActive()

    // Floating dock: content fills the whole screen; the dock (and the mini
    // player above it) overlays it with generous margins. The dock column's
    // measured height is published to [OverlayMetrics]; screens turn it into
    // bottom content padding so their last rows clear the overlay.
    Scaffold(
        containerColor = if (ambientOn) Color.Transparent
        else MaterialTheme.colorScheme.background,
        bottomBar = {},
    ) { _ ->
        Box(modifier = Modifier.fillMaxSize()) {
            Box(modifier = Modifier.fillMaxSize()) {
                NavHost(
                    navController = navController,
                    startDestination = Routes.HOME,
                    modifier = Modifier.fillMaxSize(),
                ) {
                    composable(Routes.HOME) {
                        HomeScreen(
                            viewModel = viewModel,
                            onOpenPlayer = { navController.navigateSingleTop(Routes.PLAYER) },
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
                        )
                    }
                    composable(Routes.QUEUE) {
                        QueueScreen(viewModel = viewModel)
                    }
                    composable(Routes.SETTINGS) {
                        SettingsScreen(
                            viewModel = viewModel,
                            onOpenSection = { title ->
                                val route = when (title) {
                                    "Appearance" -> Routes.SETTINGS_APPEARANCE
                                    "Library" -> Routes.SETTINGS_LIBRARY
                                    "Equalizer" -> Routes.SETTINGS_EQUALIZER
                                    "Playback" -> Routes.SETTINGS_PLAYBACK
                                    "Android Auto" -> Routes.SETTINGS_AUTO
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
                    composable(Routes.SETTINGS_AUTO) {
                        AutoSettingsScreen(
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

            // Dock column: mini player + icon dock, floating above content.
            // onSizeChanged publishes the real overlay height (mini player
            // + dock + gaps + margins) so scrollable screens can pad past
            // it exactly; navigationBarsPadding keeps it above the gesture
            // bar, so the measured height already includes that clearance.
            Column(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .onSizeChanged { size -> OverlayMetrics.update(size.height) }
                    .navigationBarsPadding()
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (currentRoute != Routes.PLAYER) {
                    MiniPlayerBar(
                        viewModel = viewModel,
                        onOpenPlayer = { navController.navigateSingleTop(Routes.PLAYER) },
                    )
                }
                FloatingDock(
                    currentRoute = currentRoute,
                    onSelect = { route -> navController.navigateSingleTop(route) },
                )
            }
        }
    }
}

/**
 * The floating navigation dock: a wide rounded panel with hairline border
 * riding above the content. Icons only — the active destination fills its
 * slot with an accent pill, keeping the dock calm and unmistakable.
 */
@Composable
private fun FloatingDock(
    currentRoute: String?,
    onSelect: (String) -> Unit,
) {
    // Glass pane when glass mode is on; the solid flat panel otherwise.
    // glassPanel adds the full treatment: top-lit fill, sheen, bright rim and
    // a soft shadow lifting the pane off the backdrop. opaque = true keeps
    // that styling but pins the fill to full alpha — scrolled titles must
    // never bleed through the dock (user-visible glitch in frosted mode).
    val dockShape = RoundedCornerShape(999.dp)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .glassPanel(
                shape = dockShape,
                fill = MaterialTheme.colorScheme.surfaceContainerHigh,
                elevation = 14.dp,
                opaque = true,
            )
            .padding(horizontal = 10.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.SpaceEvenly,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        bottomDestinations.forEach { destination ->
            DockItem(
                icon = destination.icon,
                label = destination.label,
                selected = currentRoute == destination.route,
                onClick = { onSelect(destination.route) },
            )
        }
    }
}

/** One dock slot: circular icon button; selected = filled accent pill. */
@Composable
private fun DockItem(
    icon: ImageVector,
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val accent = MaterialTheme.colorScheme.primary
    val bg by animateColorAsState(
        targetValue = if (selected) accent else Color.Transparent,
        animationSpec = tween(220),
        label = "dockBg",
    )
    val tint by animateColorAsState(
        targetValue = if (selected) MaterialTheme.colorScheme.onPrimary
        else MaterialTheme.colorScheme.onSurfaceVariant,
        animationSpec = tween(220),
        label = "dockTint",
    )
    Box(
        modifier = Modifier
            .size(width = 56.dp, height = 40.dp)
            .clip(RoundedCornerShape(999.dp))
            .background(bg)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = tint,
            modifier = Modifier.size(22.dp),
        )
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

/** Compact persistent player above the bottom bar — always solid. */
@Composable
private fun MiniPlayerBar(viewModel: PlayerViewModel, onOpenPlayer: () -> Unit) {
    val track by viewModel.currentTrack.collectAsState()
    val isPlaying by viewModel.isPlaying.collectAsState()
    val current = track ?: return

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .glassPanel(
                shape = RoundedCornerShape(20.dp),
                fill = MaterialTheme.colorScheme.surfaceContainerHigh,
                elevation = 10.dp,
                // Opaque fill on purpose (same rule as the dock): titles
                // scrolling underneath must never show through the mini
                // player, in any glass mode.
                opaque = true,
            ),
    ) {
        Row(
            modifier = Modifier
                .clickable(onClick = onOpenPlayer)
                .padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(42.dp)
                    .clip(RoundedCornerShape(12.dp))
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
                filled = true,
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
    filled: Boolean = false,
) {
    if (filled) {
        Box(
            modifier = Modifier
                .size(38.dp)
                .clip(RoundedCornerShape(999.dp))
                .background(MaterialTheme.colorScheme.primary)
                .clickable(onClick = onClick),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = contentDescription,
                tint = MaterialTheme.colorScheme.onPrimary,
                modifier = Modifier.size(20.dp),
            )
        }
    } else {
        IconButton(onClick = onClick) {
            Icon(
                imageVector = icon,
                contentDescription = contentDescription,
                tint = MaterialTheme.colorScheme.onSurface,
            )
        }
    }
}
