package com.musicplayer.app.ui.screens

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Surface
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.musicplayer.app.data.Track
import com.musicplayer.app.viewmodel.ImportPhase
import com.musicplayer.app.viewmodel.ImportProgress
import com.musicplayer.app.ui.theme.ThemeManager
import com.musicplayer.app.ui.theme.cardCornerRadius
import com.musicplayer.app.ui.theme.coverShape
import com.musicplayer.app.ui.theme.glassContainerColor
import com.musicplayer.app.ui.theme.glassRim
import com.musicplayer.app.ui.theme.GlassManager
import com.musicplayer.app.ui.theme.GlassStrength

/** Formats seconds as `m:ss` for the progress and duration labels. */
internal fun formatSeconds(seconds: Float): String {
    if (!seconds.isFinite() || seconds < 0f) return "0:00"
    val total = seconds.toInt()
    val mins = total / 60
    val secs = (total % 60).toString().padStart(2, '0')
    return "$mins:$secs"
}

/**
 * Hairline (1dp) border — the signature of the flat-panel look: opaque
 * surfaces get their edge definition from a crisp border, never from drop
 * shadows. Glass mode swaps this for the brighter [glassRim] via the glass
 * components.
 */
@Composable
internal fun Modifier.hairlineBorder(shape: RoundedCornerShape): Modifier =
    border(width = 1.dp, color = MaterialTheme.colorScheme.outlineVariant, shape = shape)

/**
 * Segmented pill tab row — the modern take on tab strips: a rounded track
 * with equally rounded segments; the selected segment fills with the
 * accent and its label switches to `onPrimary`. Used for the Library tabs.
 */
@Composable
internal fun PillTabRow(
    titles: List<String>,
    selectedIndex: Int,
    modifier: Modifier = Modifier,
    onSelect: (Int) -> Unit,
) {
    val accent = MaterialTheme.colorScheme.primary
    val onAccent = MaterialTheme.colorScheme.onPrimary
    val track = glassContainerColor(MaterialTheme.colorScheme.surfaceContainerLow)
    val segment = MaterialTheme.colorScheme.surfaceContainerHigh

    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(999.dp))
            .background(track)
            .hairlineGlassBorder(RoundedCornerShape(999.dp))
            .padding(4.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        titles.forEachIndexed { index, title ->
            val selected = index == selectedIndex
            val labelColor by animateColorAsState(
                targetValue = if (selected) onAccent else MaterialTheme.colorScheme.onSurfaceVariant,
                animationSpec = tween(200),
                label = "tabLabel",
            )
            Row(
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(999.dp))
                    .background(
                        if (selected) accent
                        else glassContainerColor(segment).copy(
                            alpha = if (GlassManager.current == GlassStrength.OFF) 0.55f else 0.75f,
                        ),
                    )
                    .clickable { onSelect(index) }
                    .padding(vertical = 8.dp),
                horizontalArrangement = Arrangement.Center,
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                    color = labelColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

/** Glass-aware hairline: bright glass rim while glass mode is on. */
@Composable
internal fun Modifier.hairlineGlassBorder(shape: RoundedCornerShape): Modifier =
    border(width = 1.dp, color = glassRim(), shape = shape)

/**
 * Round icon button used in headers and toolbars: 36dp circle on the card
 * surface with a hairline ring, quiet by default, accent when active.
 */
@Composable
internal fun PillIconButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    active: Boolean = false,
) {
    val accent = MaterialTheme.colorScheme.primary
    val bg by animateColorAsState(
        targetValue = if (active) accent.copy(alpha = 0.16f)
        else glassContainerColor(MaterialTheme.colorScheme.surfaceContainerLow),
        animationSpec = tween(180),
        label = "pillBg",
    )
    val tint = if (active) accent else MaterialTheme.colorScheme.onSurfaceVariant
    Box(
        modifier = modifier
            .size(38.dp)
            .clip(RoundedCornerShape(999.dp))
            .background(bg)
            .hairlineGlassBorder(RoundedCornerShape(999.dp))
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = tint,
            modifier = Modifier.size(19.dp),
        )
    }
}

/**
 * Gradient album/playlist cover used everywhere. The cover shape follows the
 * active theme layout ([ThemeLayout.coverShape]) so covers are circles on
 * Vinyl, capsules on Glass, near-squares on Cyber and so on — themes differ
 * in form, not only in color.
 */
@Composable
internal fun GradientCover(
    colors: List<Color>,
    size: Dp,
    modifier: Modifier = Modifier,
    cornerRadius: Dp = 8.dp,
) {
    val shape = ThemeManager.currentTheme.layout.coverShape()
    Box(
        modifier = modifier
            .size(size)
            .clip(shape)
            .background(
                if (colors.size >= 2) {
                    Brush.linearGradient(colors)
                } else {
                    Brush.linearGradient(listOf(Color(0xFF3F3F46), Color(0xFF18181B)))
                },
            ),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = Icons.Filled.MusicNote,
            contentDescription = null,
            tint = Color.White.copy(alpha = 0.8f),
            modifier = Modifier.size(size / 3),
        )
    }
}

/**
 * Section title: small, letter-spaced label in the muted tone — headers are
 * quiet markers, content stays the hero. Optional trailing accent action.
 */
@Composable
internal fun SectionHeader(
    title: String,
    modifier: Modifier = Modifier,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(top = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(
            text = title.uppercase(),
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.SemiBold,
            letterSpacing = 1.2.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (actionLabel != null && onAction != null) {
            TextButton(onClick = onAction) {
                Text(
                    actionLabel,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
        }
    }
}

/**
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
        color = glassContainerColor(MaterialTheme.colorScheme.surfaceContainerLow),
        border = BorderStroke(1.dp, glassRim()),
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
 * One track row used across Home / Queue (Library has its own variant with
 * long-press actions): gradient cover, title, artist, duration and a like
 * button. The current track is marked by a 2dp accent bar on the row's
 * leading edge instead of a background wash — quieter and unmistakable.
 * In VIVID glass mode each row also gets a faint frosted chip so the list
 * reads as glass over the backdrop.
 */
@Composable
internal fun TrackRowItem(
    track: Track,
    isCurrent: Boolean,
    isLiked: Boolean,
    onClick: () -> Unit,
    onToggleLike: () -> Unit,
    modifier: Modifier = Modifier,
    coverSize: Dp = 56.dp,
    trailingContent: (@Composable RowScope.() -> Unit)? = null,
) {
    val accent = MaterialTheme.colorScheme.primary
    val vividGlass = GlassManager.current == GlassStrength.VIVID
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .then(
                if (vividGlass) {
                    Modifier.background(
                        MaterialTheme.colorScheme.surface.copy(alpha = 0.22f),
                        RoundedCornerShape(14.dp),
                    )
                } else {
                    Modifier
                },
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // Leading accent bar marks the playing track.
        Box(
            modifier = Modifier
                .size(3.dp, coverSize)
                .background(
                    if (isCurrent) accent else Color.Transparent,
                    RoundedCornerShape(999.dp),
                ),
        )
        Spacer(Modifier.width(10.dp))
        GradientCover(colors = track.gradientColors, size = coverSize, cornerRadius = 10.dp)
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
        if (trailingContent != null) trailingContent()
    }
}
