package com.musicplayer.app.ui

import android.Manifest
import android.os.Build
import android.view.View
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.windowInsetsBottomHeight
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.viewmodel.compose.viewModel
import com.musicplayer.app.ui.navigation.MusicPlayerNav
import com.musicplayer.app.ui.theme.AmbientBackground
import com.musicplayer.app.ui.theme.AmbientManager
import com.musicplayer.app.ui.theme.AmbientStyle
import com.musicplayer.app.ui.theme.GlassBackdrop
import com.musicplayer.app.ui.theme.GlassManager
import com.musicplayer.app.ui.theme.GlassStrength
import com.musicplayer.app.ui.theme.ThemeManager
import com.musicplayer.app.ui.theme.backdropActive
import com.musicplayer.app.viewmodel.PlayerViewModel

/**
 * Notification permission only (Android 13+): the media notification carries
 * the playback controls, so without POST_NOTIFICATIONS the foreground session
 * runs invisibly. Deliberately NOT the audio-read permission — the library is
 * built exclusively from folders/files the user imports via SAF, which needs
 * no runtime permission at all and keeps the device library private.
 */
private val notificationPermissions: Array<String> =
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        arrayOf(Manifest.permission.POST_NOTIFICATIONS)
    } else {
        emptyArray()
    }

/**
 * Top-level app composable.
 *
 * Wraps the navigation host in [ThemeManager.applyTheme] using the currently
 * selected theme (defaults to Midnight, restored from DataStore by
 * [PlayerViewModel]). Every screen reads `MaterialTheme.colorScheme`, so a
 * theme switch re-skins the whole player instantly.
 *
 * Library bootstrap: the ViewModel loads the persisted track library (and
 * playlists) straight from disk — instant, with no import re-walk at launch.
 * The user-added folders/files are re-walked only when the user explicitly
 * refreshes ([PlayerViewModel.rescanImported]). No device-wide scan ever
 * runs — the library only ever contains what the user explicitly imported.
 */
@Composable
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

    // Best-effort notification permission on 13+. Non-gating: denying it
    // only hides the media notification; playback and the app are unaffected.
    val notificationLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions(),
    ) { /* user choice is final; nothing to refresh */ }

    LaunchedEffect(Unit) {
        if (notificationPermissions.isNotEmpty()) {
            notificationLauncher.launch(notificationPermissions)
        }
    }

    ThemeManager.applyTheme(theme) {
        // Backdrop layering. Two independent optional art layers sit behind
        // every screen: the animated ambient canvas and the static glass
        // backdrop. While EITHER is active, the root surfaces turn
        // translucent so the art shows through the glass panels. Reading
        // the managers' state here subscribes this composition to changes.
        val ambient = AmbientManager.current
        val glass = GlassManager.current
        Box(modifier = Modifier.fillMaxSize()) {
            // Static glass base first (background + soft blobs), then the
            // animated ambient canvas above it — combining both layers the
            // particles drift over the glass-tinted blobs.
            if (glass != GlassStrength.OFF) {
                GlassBackdrop(modifier = Modifier.fillMaxSize())
            }
            if (ambient != AmbientStyle.OFF) {
                AmbientBackground(modifier = Modifier.fillMaxSize())
            }
            Surface(
                modifier = Modifier.fillMaxSize(),
                color = if (backdropActive()) Color.Transparent
                else MaterialTheme.colorScheme.background,
            ) {
                // statusBarsPadding keeps every screen below the system
                // notification bar while the background stays full-bleed.
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .statusBarsPadding(),
                ) {
                    MusicPlayerNav(viewModel = viewModel)
                }
            }

            // Solid base behind the SYSTEM navigation bar. Edge-to-edge lets
            // the glass backdrop / ambient art (and scrolled content) run
            // behind the system back/home/recents buttons, which reads as a
            // "transparent" nav bar — text bleeding around the keys is
            // distracting. This strip pins the opaque theme background over
            // exactly that inset region on EVERY screen, glass and ambient
            // on or off. Works on API 23-35+: on Android 15+ the
            // window.navigationBarColor API is ignored, so an in-layout strip
            // is the only reliable way to keep the bar solid.
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .windowInsetsBottomHeight(WindowInsets.navigationBars)
                    .background(MaterialTheme.colorScheme.background),
            )
        }
    }
}
