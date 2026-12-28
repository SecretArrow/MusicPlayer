#!/usr/bin/env python3
"""Patch UI: ImportStatusBar card + screen replacements + statusBarsPadding."""
import subprocess
fails = []

def patch(path, reps):
    src = open(path).read()
    for old, new in reps:
        if old not in src:
            fails.append(f"{path.split('/')[-1]}: {old[:70]!r}")
            continue
        src = src.replace(old, new, 1)
    open(path, 'w').write(src)

COMMON = '/home/z/my-project/android/app/src/main/java/com/musicplayer/app/ui/screens/Common.kt'
LIB = '/home/z/my-project/android/app/src/main/java/com/musicplayer/app/ui/screens/LibraryScreen.kt'
HOME = '/home/z/my-project/android/app/src/main/java/com/musicplayer/app/ui/screens/HomeScreen.kt'
SET = '/home/z/my-project/android/app/src/main/java/com/musicplayer/app/ui/screens/SettingsScreen.kt'
APP = '/home/z/my-project/android/app/src/main/java/com/musicplayer/app/ui/MusicPlayerApp.kt'

# ---------------- Common.kt: the shared progress card ----------------
patch(COMMON, [
    # imports
    (
"""import androidx.compose.foundation.background
import androidx.compose.foundation.border""",
"""import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.height""",
    ),
    (
"import androidx.compose.material3.IconButton\n",
"import androidx.compose.material3.IconButton\nimport androidx.compose.material3.LinearProgressIndicator\n",
    ),
    (
"import com.musicplayer.app.data.Track\n",
"""import com.musicplayer.app.data.Track
import com.musicplayer.app.viewmodel.ImportPhase
import com.musicplayer.app.viewmodel.ImportProgress
""",
    ),
    # the card itself, appended before TrackRowItem doc
    (
"""/**
 * One track row used across Home / Queue""",
"""/**
 * Live import/refresh progress card: phase label, a processed/total counter
 * and a thin rounded progress bar. The bar is indeterminate while sources
 * are still being enumerated and switches to a determinate fraction once
 * the total is known; the file currently being read is named underneath.
 * NOTICE phase renders as a plain caption card (no bar).
 */
@Composable
internal fun ImportStatusBar(
    progress: ImportProgress?,
    modifier: Modifier = Modifier,
) {
    if (progress == null) return
    val accent = MaterialTheme.colorScheme.primary
    val shape = RoundedCornerShape(16.dp)
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = shape,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = progress.label,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                if (progress.total > 0) {
                    Spacer(Modifier.width(10.dp))
                    Text(
                        text = "${progress.processed} / ${progress.total}",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = accent,
                    )
                }
            }
            if (progress.phase == ImportPhase.WORKING) {
                Spacer(Modifier.height(10.dp))
                if (progress.total > 0) {
                    LinearProgressIndicator(
                        progress = {
                            (progress.processed.toFloat() / progress.total).coerceIn(0f, 1f)
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(6.dp)
                            .clip(RoundedCornerShape(999.dp)),
                        color = accent,
                        trackColor = MaterialTheme.colorScheme.outlineVariant,
                    )
                } else {
                    LinearProgressIndicator(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(6.dp)
                            .clip(RoundedCornerShape(999.dp)),
                        color = accent,
                        trackColor = MaterialTheme.colorScheme.outlineVariant,
                    )
                }
                if (!progress.currentFile.isNullOrEmpty()) {
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = progress.currentFile ?: "",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

/**
 * One track row used across Home / Queue""",
    ),
])

# ---------------- LibraryScreen: replace plain text ----------------
patch(LIB, [
    (
"""        if (scanProgress != null) {
            Text(
                text = scanProgress ?: "",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(horizontal = 22.dp, vertical = 6.dp),
            )
        }""",
"""        ImportStatusBar(
            progress = scanProgress,
            modifier = Modifier.padding(horizontal = 20.dp, vertical = 6.dp),
        )""",
    ),
])

# ---------------- HomeScreen: replace plain text item ----------------
patch(HOME, [
    (
"""        // Scan progress indicator
        if (scanProgress != null) {
            item {
                Text(
                    text = scanProgress ?: "",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
        }""",
"""        // Import progress card (indeterminate during enumeration, then a
        // real fraction with the current file name).
        item {
            ImportStatusBar(progress = scanProgress)
        }""",
    ),
])

# ---------------- SettingsScreen: label fallback ----------------
patch(SET, [
    (
"""                Text(
                    text = scanProgress ?: "Imported sources only — the device is never scanned",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.primary.takeIf { scanProgress != null }
                        ?: MaterialTheme.colorScheme.onSurfaceVariant,
                )""",
"""                Text(
                    text = scanProgress?.label
                        ?: "Imported sources only — the device is never scanned",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.primary.takeIf { scanProgress != null }
                        ?: MaterialTheme.colorScheme.onSurfaceVariant,
                )""",
    ),
])

# ---------------- MusicPlayerApp: status bar safe area ----------------
patch(APP, [
    (
"""import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme""",
"""import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.MaterialTheme""",
    ),
    (
"""                Column(modifier = Modifier.fillMaxSize()) {
                    MusicPlayerNav(viewModel = viewModel)
                }""",
"""                // statusBarsPadding keeps every screen below the system
                // notification bar while the background stays full-bleed.
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .statusBarsPadding(),
                ) {
                    MusicPlayerNav(viewModel = viewModel)
                }""",
    ),
])

if fails:
    print("MISSED PATTERNS:")
    for f in fails:
        print("  -", f)
else:
    print("all UI patches applied")
