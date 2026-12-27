package com.musicplayer.app.ui.theme

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.musicplayer.app.data.Track
import kotlin.math.abs

/**
 * Per-theme layout geometry — the shape half of the theme system declared in
 * Themes.kt. Themes differ beyond color: each [ThemeLayout] resolves its own
 * cover shape, card corner radius, Now Playing art and type treatment here,
 * so switching a theme restyles form and placement too.
 */

/** Shape of small covers/cells (library rows, home cards) per layout. */
fun ThemeLayout.coverShape(): Shape = when (this) {
    ThemeLayout.Classic -> RoundedCornerShape(16.dp)
    ThemeLayout.Glass -> RoundedCornerShape(24.dp)
    ThemeLayout.Vinyl -> CircleShape
    ThemeLayout.Cassette -> RoundedCornerShape(8.dp)
    ThemeLayout.Cyber -> RoundedCornerShape(4.dp)
    ThemeLayout.Focus -> RoundedCornerShape(28.dp)
    ThemeLayout.Mosaic -> RoundedCornerShape(12.dp)
    ThemeLayout.Broadcast -> RoundedCornerShape(14.dp)
}

/** Corner radius for cards and section containers per layout. */
fun ThemeLayout.cardCornerRadius(): Dp = when (this) {
    ThemeLayout.Classic -> 20.dp
    ThemeLayout.Glass -> 24.dp
    ThemeLayout.Vinyl -> 28.dp
    ThemeLayout.Cassette -> 14.dp
    ThemeLayout.Cyber -> 8.dp
    ThemeLayout.Focus -> 32.dp
    ThemeLayout.Mosaic -> 14.dp
    ThemeLayout.Broadcast -> 18.dp
}

/** Monospace terminal identity for Cyber; every other layout keeps default. */
fun ThemeLayout?.fontFamily(): FontFamily? =
    if (this == ThemeLayout.Cyber) FontFamily.Monospace else null

/**
 * Now Playing cover art, one distinct form per theme layout. The caller
 * (PlayerScreen) sizes the art per layout: square layouts get square bounds,
 * Cassette / Mosaic / Broadcast get wide bounds, Focus gets a full-width
 * stage.
 */
@Composable
fun ThemeCoverArt(
    layout: ThemeLayout,
    track: Track,
    isPlaying: Boolean,
    modifier: Modifier = Modifier,
) {
    when (layout) {
        ThemeLayout.Classic -> ClassicCoverArt(track, modifier)
        ThemeLayout.Glass -> GlassCoverArt(track, modifier)
        ThemeLayout.Vinyl -> VinylCoverArt(track, isPlaying, modifier)
        ThemeLayout.Cassette -> CassetteCoverArt(track, modifier)
        ThemeLayout.Cyber -> CyberCoverArt(track, modifier)
        ThemeLayout.Focus -> FocusCoverArt(track, modifier)
        ThemeLayout.Mosaic -> MosaicCoverArt(track, modifier)
        ThemeLayout.Broadcast -> BroadcastCoverArt(track, modifier)
    }
}

/** Album label used inside square-ish covers. */
@Composable
private fun CoverLabel(album: String) {
    Text(
        text = album,
        style = MaterialTheme.typography.titleMedium,
        fontWeight = FontWeight.Bold,
        color = Color.White.copy(alpha = 0.9f),
        maxLines = 2,
        overflow = TextOverflow.Ellipsis,
        textAlign = TextAlign.Center,
        modifier = Modifier.padding(16.dp),
    )
}

// Classic — framed square with a soft accent shadow.
@Composable
private fun ClassicCoverArt(track: Track, modifier: Modifier) {
    val accent = MaterialTheme.colorScheme.primary
    Box(
        modifier = modifier
            .shadow(
                elevation = 24.dp,
                shape = RoundedCornerShape(24.dp),
                ambientColor = accent.copy(alpha = 0.4f),
                spotColor = accent.copy(alpha = 0.5f),
            )
            .clip(RoundedCornerShape(24.dp))
            .background(Brush.linearGradient(track.gradientColors)),
        contentAlignment = Alignment.Center,
    ) { CoverLabel(track.album) }
}

// Glass — capsule over a radial accent halo, frosted surface fill.
@Composable
private fun GlassCoverArt(track: Track, modifier: Modifier) {
    val accent = MaterialTheme.colorScheme.primary
    Box(
        modifier = modifier
            .drawBehind {
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(accent.copy(alpha = 0.30f), Color.Transparent),
                        radius = size.minDimension * 1.1f,
                    ),
                )
            }
            .shadow(
                elevation = 30.dp,
                shape = CircleShape,
                ambientColor = accent.copy(alpha = 0.3f),
                spotColor = accent.copy(alpha = 0.4f),
            )
            .clip(CircleShape)
            .background(
                Brush.verticalGradient(
                    listOf(
                        MaterialTheme.colorScheme.surface,
                        MaterialTheme.colorScheme.surface.copy(alpha = 0.55f),
                    ),
                ),
            ),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Icon(
                imageVector = Icons.Filled.MusicNote,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(44.dp),
            )
            Text(
                text = track.title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = track.album,
                style = MaterialTheme.typography.labelSmall,
                fontFamily = FontFamily.Monospace,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

// Vinyl — black disc with grooves; the album gradient is the spinning label.
@Composable
private fun VinylCoverArt(track: Track, isPlaying: Boolean, modifier: Modifier) {
    val accent = MaterialTheme.colorScheme.primary
    val spin = rememberInfiniteTransition(label = "vinyl")
    val angle by spin.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(animation = tween(durationMillis = 2400, easing = LinearEasing)),
        label = "angle",
    )
    Box(modifier = modifier, contentAlignment = Alignment.Center) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .shadow(
                    elevation = 20.dp,
                    shape = CircleShape,
                    ambientColor = accent.copy(alpha = 0.4f),
                    spotColor = accent.copy(alpha = 0.5f),
                )
                .clip(CircleShape)
                .background(Color(0xFF050505))
                .drawBehind {
                    for (i in 1..4) {
                        drawCircle(
                            color = Color.White.copy(alpha = 0.06f),
                            radius = (size.minDimension / 2f) * (1f - i * 0.09f),
                            style = Stroke(width = 2.dp.toPx()),
                        )
                    }
                },
            contentAlignment = Alignment.Center,
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize(0.55f)
                    .graphicsLayer { rotationZ = if (isPlaying) angle else 0f }
                    .clip(CircleShape)
                    .background(Brush.linearGradient(track.gradientColors)),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = track.album,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = Color.White.copy(alpha = 0.9f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(8.dp),
                )
            }
            Box(
                modifier = Modifier
                    .size(12.dp)
                    .clip(CircleShape)
                    .background(accent),
            )
        }
    }
}

// Cassette — shell with a tape window and two reels.
@Composable
private fun CassetteCoverArt(track: Track, modifier: Modifier) {
    val accent = MaterialTheme.colorScheme.primary
    Column(
        modifier = modifier
            .shadow(
                elevation = 18.dp,
                shape = RoundedCornerShape(10.dp),
                ambientColor = accent.copy(alpha = 0.3f),
                spotColor = accent.copy(alpha = 0.4f),
            )
            .clip(RoundedCornerShape(10.dp))
            .background(
                Brush.verticalGradient(
                    listOf(
                        MaterialTheme.colorScheme.surface,
                        MaterialTheme.colorScheme.surfaceVariant,
                    ),
                ),
            )
            .border(
                width = 1.dp,
                color = MaterialTheme.colorScheme.outline,
                shape = RoundedCornerShape(10.dp),
            )
            .padding(horizontal = 18.dp, vertical = 14.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text(
            text = "COMPACT CASSETTE",
            style = MaterialTheme.typography.labelSmall,
            fontFamily = FontFamily.Monospace,
            color = accent,
        )
        Text(
            text = track.album,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(84.dp)
                .clip(RoundedCornerShape(6.dp))
                .background(Color(0xFF14100C)),
            contentAlignment = Alignment.Center,
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(30.dp)) {
                CassetteReel()
                CassetteReel()
            }
        }
        Text(
            text = "SIDE A · ${track.title}",
            style = MaterialTheme.typography.labelSmall,
            fontFamily = FontFamily.Monospace,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** One cassette reel: dark hub, accent spokes, center pin. */
@Composable
private fun CassetteReel() {
    val accent = MaterialTheme.colorScheme.primary
    Box(
        modifier = Modifier
            .size(58.dp)
            .clip(CircleShape)
            .background(Color(0xFF1E1611)),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            modifier = Modifier.size(40.dp),
            verticalArrangement = Arrangement.SpaceEvenly,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Box(
                Modifier
                    .width(34.dp)
                    .height(2.dp)
                    .background(accent.copy(alpha = 0.75f)),
            )
            Box(
                Modifier
                    .width(34.dp)
                    .height(2.dp)
                    .background(accent.copy(alpha = 0.75f)),
            )
            Box(
                Modifier
                    .width(34.dp)
                    .height(2.dp)
                    .background(accent.copy(alpha = 0.75f)),
            )
        }
        Box(
            modifier = Modifier
                .size(10.dp)
                .clip(CircleShape)
                .background(accent),
        )
    }
}

// Cyber — terminal HUD frame with scanlines and corner brackets.
@Composable
private fun CyberCoverArt(track: Track, modifier: Modifier) {
    val accent = MaterialTheme.colorScheme.primary
    Box(
        modifier = modifier
            .shadow(
                elevation = 16.dp,
                shape = RoundedCornerShape(2.dp),
                ambientColor = accent.copy(alpha = 0.3f),
                spotColor = accent.copy(alpha = 0.4f),
            )
            .clip(RoundedCornerShape(2.dp))
            .background(Color(0xFF0A0A12))
            .drawBehind {
                // Scanlines.
                val step = 16.dp.toPx()
                var y = step
                while (y < size.height) {
                    drawLine(
                        color = accent.copy(alpha = 0.08f),
                        start = Offset(0f, y),
                        end = Offset(size.width, y),
                        strokeWidth = 1.dp.toPx(),
                    )
                    y += step
                }
                // Corner brackets on all four corners.
                val c = 22.dp.toPx()
                val w = size.width
                val h = size.height
                val br = accent.copy(alpha = 0.9f)
                val sw = 2.dp.toPx()
                drawLine(br, Offset(0f, 0f), Offset(c, 0f), sw)
                drawLine(br, Offset(0f, 0f), Offset(0f, c), sw)
                drawLine(br, Offset(w, 0f), Offset(w - c, 0f), sw)
                drawLine(br, Offset(w, 0f), Offset(w, c), sw)
                drawLine(br, Offset(0f, h), Offset(c, h), sw)
                drawLine(br, Offset(0f, h), Offset(0f, h - c), sw)
                drawLine(br, Offset(w, h), Offset(w - c, h), sw)
                drawLine(br, Offset(w, h), Offset(w, h - c), sw)
            },
        contentAlignment = Alignment.Center,
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.padding(20.dp),
        ) {
            Text(
                text = "// NOW PLAYING",
                style = MaterialTheme.typography.labelSmall,
                fontFamily = FontFamily.Monospace,
                color = accent,
            )
            Text(
                text = track.title,
                style = MaterialTheme.typography.titleLarge,
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center,
            )
            Text(
                text = "> ${track.artist}",
                style = MaterialTheme.typography.bodySmall,
                fontFamily = FontFamily.Monospace,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

// Focus — full-bleed stage; text sits on a bottom scrim.
@Composable
private fun FocusCoverArt(track: Track, modifier: Modifier) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(28.dp))
            .background(Brush.linearGradient(track.gradientColors)),
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .drawBehind {
                    drawRect(
                        brush = Brush.verticalGradient(
                            0.60f to Color.Black.copy(alpha = 0f),
                            1f to Color.Black.copy(alpha = 0.75f),
                        ),
                    )
                },
        )
        Column(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .padding(20.dp),
        ) {
            Text(
                text = track.title,
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                color = Color.White,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = track.artist,
                style = MaterialTheme.typography.bodyMedium,
                color = Color.White.copy(alpha = 0.85f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = "WAVE STAGE",
                style = MaterialTheme.typography.labelSmall,
                fontFamily = FontFamily.Monospace,
                color = Color.White.copy(alpha = 0.7f),
            )
        }
    }
}

// Mosaic — bento grid from the track palette plus an accent tile.
@Composable
private fun MosaicCoverArt(track: Track, modifier: Modifier) {
    val accent = MaterialTheme.colorScheme.primary
    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Box(
            modifier = Modifier
                .weight(1.3f)
                .fillMaxHeight()
                .clip(RoundedCornerShape(8.dp))
                .background(track.gradientColors.firstOrNull() ?: accent),
            contentAlignment = Alignment.Center,
        ) { CoverLabel(track.album) }
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(8.dp))
                    .background(track.gradientColors.getOrNull(1) ?: accent),
            )
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(8.dp))
                    .background(accent.copy(alpha = 0.6f)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Filled.MusicNote,
                    contentDescription = null,
                    tint = Color.White.copy(alpha = 0.85f),
                    modifier = Modifier.size(22.dp),
                )
            }
        }
    }
}

// Broadcast — radio console with a tuning dial and needle.
@Composable
private fun BroadcastCoverArt(track: Track, modifier: Modifier) {
    val accent = MaterialTheme.colorScheme.primary
    Column(
        modifier = modifier
            .shadow(
                elevation = 16.dp,
                shape = RoundedCornerShape(12.dp),
                ambientColor = accent.copy(alpha = 0.3f),
                spotColor = accent.copy(alpha = 0.4f),
            )
            .clip(RoundedCornerShape(12.dp))
            .background(
                Brush.verticalGradient(
                    listOf(
                        MaterialTheme.colorScheme.surface,
                        MaterialTheme.colorScheme.surfaceVariant,
                    ),
                ),
            )
            .padding(horizontal = 16.dp, vertical = 14.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text(
            text = "STUDIO MONITOR",
            style = MaterialTheme.typography.labelSmall,
            fontFamily = FontFamily.Monospace,
            color = accent,
        )
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(64.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(Color(0xFF171310)),
            contentAlignment = Alignment.Center,
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp),
                horizontalArrangement = Arrangement.SpaceEvenly,
            ) {
                repeat(9) { i ->
                    Box(
                        modifier = Modifier
                            .width(2.dp)
                            .height(if (i % 3 == 0) 22.dp else 12.dp)
                            .background(Color(0xFFF5DEB3).copy(alpha = 0.75f)),
                    )
                }
            }
            Box(
                modifier = Modifier
                    .width(2.dp)
                    .height(52.dp)
                    .background(accent),
            )
        }
        Text(
            text = "FM %.1f".format(88.0 + (abs(track.title.hashCode()) % 200) / 10f),
            style = MaterialTheme.typography.titleMedium,
            fontFamily = FontFamily.Monospace,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Text(
            text = track.album,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
