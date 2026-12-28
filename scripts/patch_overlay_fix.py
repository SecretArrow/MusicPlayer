#!/usr/bin/env python3
"""Fix overlapping UI: measured dock overlay + status bar icon contrast.

1. Status bar icons follow the APP theme (dark theme -> white icons), not the
   system dark/light mode. enableEdgeToEdge() defaulted to the system's
   appearance, so on a light-mode system the status bar icons rendered dark
   gray on the app's near-black background — nearly invisible.
2. The floating dock + mini player overlay content; every lazy list padded a
   hardcoded 148dp which is too small (miniplayer ~62dp + dock ~56dp + gaps +
   gesture nav). The dock column is now measured with onSizeChanged and the
   real height is shared so lists can pad past it exactly.
"""
import re

fails = []

def patch(path, reps):
    src = open(path).read()
    for old, new in reps:
        if old not in src:
            fails.append(f"{path.split('/')[-1]}: {old[:72]!r}")
            continue
        src = src.replace(old, new, 1)
    open(path, 'w').write(src)

NAV = '/home/z/my-project/android/app/src/main/java/com/musicplayer/app/ui/navigation/MusicPlayerNav.kt'
APP = '/home/z/my-project/android/app/src/main/java/com/musicplayer/app/ui/MusicPlayerApp.kt'
HOME = '/home/z/my-project/android/app/src/main/java/com/musicplayer/app/ui/screens/HomeScreen.kt'
LIB = '/home/z/my-project/android/app/src/main/java/com/musicplayer/app/ui/screens/LibraryScreen.kt'
QUEUE = '/home/z/my-project/android/app/src/main/java/com/musicplayer/app/ui/screens/QueueScreen.kt'
SET = '/home/z/my-project/android/app/src/main/java/com/musicplayer/app/ui/screens/SettingsScreen.kt'
PLAYER = '/home/z/my-project/android/app/src/main/java/com/musicplayer/app/ui/screens/PlayerScreen.kt'

# ------------------------------------------------------------------
# 1. MusicPlayerApp: status bar / nav bar icon appearance from theme
# ------------------------------------------------------------------
patch(APP, [
    (
"""import android.Manifest
import android.os.Build""",
"""import android.Manifest
import android.os.Build
import android.view.View""",
    ),
    (
"""import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color""",
"""import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsControllerCompat""",
    ),
    (
"""@Composable
fun MusicPlayerApp(viewModel: PlayerViewModel = viewModel()) {
    val theme = ThemeManager.currentTheme
""",
"""@Composable
fun MusicPlayerApp(viewModel: PlayerViewModel = viewModel()) {
    val theme = ThemeManager.currentTheme

    // Status/nav bar icon contrast follows the APP theme, not the system
    // dark/light setting: a dark player theme gets white system-bar icons
    // even on a light-mode device (the inverse for light themes). Without
    // this, enableEdgeToEdge() kept the system's light-mode dark-gray icons,
    // which vanished over the app's near-black background.
    val view = LocalView.current
    if (!view.isInEditMode) {
        val window = (view.context as? android.app.Activity)?.window ?: run {
            // Contexts that are not an Activity (e.g. previews) have no window.
            null
        }
        window?.let { w ->
            val controller = WindowCompat.getInsetsController(w, view)
            controller.isAppearanceLightStatusBars = !theme.dark
            controller.isAppearanceLightNavigationBars = !theme.dark
        }
    }
""",
    ),
])

# ------------------------------------------------------------------
# 2. MusicPlayerNav: measure the dock overlay, share it, use it
# ------------------------------------------------------------------
patch(NAV, [
    (
"""import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue""",
"""import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember""",
    ),
    (
"""import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip""",
"""import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity""",
    ),
    (
"""private data class BottomDestination(
    val route: String,
    val label: String,
    val icon: ImageVector,
)""",
"""private data class BottomDestination(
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
    var dockColumnHeightPx: Int = 0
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
}""",
    ),
    (
"""    // Floating dock: content fills the whole screen; the dock (and the mini
    // player above it) overlays it with generous margins. Inner padding is
    // passed through so lazy lists can scroll their last items out from
    // under the dock.
    Scaffold(
        containerColor = if (ambientOn) Color.Transparent
        else MaterialTheme.colorScheme.background,
        bottomBar = {},
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(bottom = innerPadding.calculateBottomPadding() * 0f),
        ) {""",
"""    // Floating dock: content fills the whole screen; the dock (and the mini
    // player above it) overlays it with generous margins. The dock column's
    // measured height is published to [OverlayMetrics]; screens turn it into
    // bottom content padding so their last rows clear the overlay.
    Scaffold(
        containerColor = if (ambientOn) Color.Transparent
        else MaterialTheme.colorScheme.background,
        bottomBar = {},
    ) { _ ->
        val density = LocalDensity.current
        var dockHeightPx by remember { mutableStateOf(0) }
        Box(modifier = Modifier.fillMaxSize()) {""",
    ),
    (
"""            // Dock column: mini player + icon dock, floating above content.
            Column(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {""",
"""            // Dock column: mini player + icon dock, floating above content.
            // onSizeChanged publishes the real overlay height (mini player
            // + dock + gaps + margins) so scrollable screens can pad past
            // it exactly; navigationBarsPadding keeps it above the gesture
            // bar, so the measured height already includes that clearance.
            Column(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .onSizeChanged { size ->
                        dockHeightPx = size.height
                        OverlayMetrics.update(size.height)
                    }
                    .navigationBarsPadding()
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {""",
    ),
])

# ------------------------------------------------------------------
# 3. Screens: replace hardcoded 148dp with measured overlay + margin
# ------------------------------------------------------------------

# --- HomeScreen: LazyColumn contentPadding ---
patch(HOME, [
    (
"""import com.musicplayer.app.ui.theme.ThemeManager""",
"""import com.musicplayer.app.ui.navigation.dockOverlayHeightDp
import com.musicplayer.app.ui.theme.ThemeManager""",
    ),
    (
"""    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(
            start = 20.dp, end = 20.dp, top = 16.dp, bottom = 148.dp,
        ),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {""",
"""    // Bottom padding clears the measured dock overlay (mini player + dock)
    // plus breathing room, so the last rows never slide under it.
    val dockClearance = dockOverlayHeightDp() + 24f
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(
            start = 20.dp, end = 20.dp, top = 16.dp,
            bottom = dockClearance.dp,
        ),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {""",
    ),
])

# --- QueueScreen ---
patch(QUEUE, [
    (
"""import com.musicplayer.app.viewmodel.PlayerViewModel""",
"""import com.musicplayer.app.ui.navigation.dockOverlayHeightDp
import com.musicplayer.app.viewmodel.PlayerViewModel""",
    ),
    (
"""            contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 4.dp, bottom = 148.dp),""",
"""            contentPadding = PaddingValues(
                start = 12.dp, end = 12.dp, top = 4.dp,
                bottom = (dockOverlayHeightDp() + 24f).dp,
            ),""",
    ),
])

# --- LibraryScreen: 6 LazyColumns ---
patch(LIB, [
    (
"""import com.musicplayer.app.data.Playlist
import com.musicplayer.app.data.Track
import com.musicplayer.app.viewmodel.PlayerViewModel""",
"""import com.musicplayer.app.data.Playlist
import com.musicplayer.app.data.Track
import com.musicplayer.app.ui.navigation.dockOverlayHeightDp
import com.musicplayer.app.viewmodel.PlayerViewModel""",
    ),
    (
"""            contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 8.dp, bottom = 148.dp),""",
"""            contentPadding = PaddingValues(
                start = 12.dp, end = 12.dp, top = 8.dp,
                bottom = (dockOverlayHeightDp() + 24f).dp,
            ),""",
    ),
])
# the remaining ones are indented differently (8 spaces)
src = open(LIB).read()
old = "        contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 8.dp, bottom = 148.dp),"
new = """        contentPadding = PaddingValues(
            start = 12.dp, end = 12.dp, top = 8.dp,
            bottom = (dockOverlayHeightDp() + 24f).dp,
        ),"""
count = src.count(old)
if count == 0:
    fails.append(f"LibraryScreen.kt: {old[:60]!r} (x0)")
src = src.replace(old, new)
open(LIB, 'w').write(src)

# --- SettingsScreen: hub 132dp spacer + sub-screen 148dp ---
patch(SET, [
    (
"""import com.musicplayer.app.ui.theme.AmbientStyle""",
"""import com.musicplayer.app.ui.navigation.dockOverlayHeightDp
import com.musicplayer.app.ui.theme.AmbientStyle""",
    ),
    (
"""        Spacer(Modifier.height(132.dp))""",
"""        Spacer(Modifier.height(dockOverlayHeightDp().dp + 24.dp))""",
    ),
    (
"""            .verticalScroll(rememberScrollState())
            .padding(start = 20.dp, end = 20.dp, top = 16.dp, bottom = 148.dp),""",
"""            .verticalScroll(rememberScrollState())
            .padding(
                start = 20.dp, end = 20.dp, top = 16.dp,
                bottom = dockOverlayHeightDp().dp + 24.dp,
            ),""",
    ),
])

# --- PlayerScreen: keep controls above the dock overlay ---
patch(PLAYER, [
    (
"""import com.musicplayer.app.ui.theme.ThemeManager""",
"""import com.musicplayer.app.ui.navigation.dockOverlayHeightDp
import com.musicplayer.app.ui.theme.ThemeManager""",
    ),
    (
"""    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(
                if (ambientOn) Color.Transparent
                else MaterialTheme.colorScheme.background,
            )
            .padding(horizontal = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {""",
"""    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(
                if (ambientOn) Color.Transparent
                else MaterialTheme.colorScheme.background,
            )
            .padding(horizontal = 24.dp)
            // Keep the bottom controls clear of the floating dock; the
            // layouts distribute leftover space via weight() so this just
            // shrinks the flexible gaps instead of clipping anything.
            .padding(bottom = dockOverlayHeightDp().dp + 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {""",
    ),
])

if fails:
    print("MISSED PATTERNS:")
    for f in fails:
        print("  -", f)
    raise SystemExit(1)
print("all overlay fixes applied")
