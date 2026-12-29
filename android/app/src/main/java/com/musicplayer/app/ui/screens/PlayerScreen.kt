package com.musicplayer.app.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material.icons.filled.RepeatOne
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.filled.VolumeDown
import androidx.compose.material.icons.filled.VolumeOff
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.musicplayer.app.data.Track
import com.musicplayer.app.ui.theme.ThemeCoverArt
import com.musicplayer.app.ui.theme.backdropActive
import com.musicplayer.app.ui.theme.glassContainerColor
import com.musicplayer.app.ui.theme.glassRim
import com.musicplayer.app.ui.navigation.dockOverlayHeightDp
import com.musicplayer.app.ui.theme.ThemeManager
import com.musicplayer.app.ui.theme.ThemeLayout
import com.musicplayer.app.ui.theme.fontFamily
import com.musicplayer.app.viewmodel.PlayerViewModel
import com.musicplayer.app.viewmodel.RepeatMode

/**
 * Full-screen Now Playing, driven by [PlayerViewModel.currentTrack] from the
 * scanned library. The whole screen is layout-aware: every [ThemeLayout]
 * renders its own cover art ([ThemeCoverArt]), its own arrangement of the
 * meta / progress / transport blocks (see [NowPlayingBody]) and its own
 * volume treatment. The volume slider starts hidden behind a speaker icon —
 * tap the icon to reveal the slider, tap again to collapse it.
 */
@Composable
fun PlayerScreen(viewModel: PlayerViewModel, onClose: () -> Unit) {
    val track by viewModel.currentTrack.collectAsState()
    val isPlaying by viewModel.isPlaying.collectAsState()
    val position by viewModel.position.collectAsState()
    val duration by viewModel.duration.collectAsState()
    val shuffle by viewModel.shuffle.collectAsState()
    val repeatMode by viewModel.repeat.collectAsState()
    val volume by viewModel.volume.collectAsState()
    val likedIds by viewModel.likedIds.collectAsState()
    val layout = ThemeManager.currentTheme.layout

    // While any backdrop layer runs (ambient art or glass), the screen lets
    // it through instead of painting an opaque theme background.
    val backdropOn = backdropActive()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(
                if (backdropOn) Color.Transparent
                else MaterialTheme.colorScheme.background,
            )
            .padding(horizontal = 24.dp)
            // Keep the bottom controls clear of the floating dock; the
            // layouts distribute leftover space via weight() so this just
            // shrinks the flexible gaps instead of clipping anything.
            .padding(bottom = dockOverlayHeightDp().dp + 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        // Header — the Cyber layout swaps the caption for terminal chrome.
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(RoundedCornerShape(999.dp))
                    .background(glassContainerColor(MaterialTheme.colorScheme.surfaceContainerLow))
                    .border(
                        width = 1.dp,
                        color = glassRim(),
                        shape = RoundedCornerShape(999.dp),
                    )
                    .clickable(onClick = onClose),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Filled.KeyboardArrowDown,
                    contentDescription = "Close now playing",
                    tint = MaterialTheme.colorScheme.onBackground,
                    modifier = Modifier.size(22.dp),
                )
            }
            Column(
                modifier = Modifier.weight(1f),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(
                    text = if (layout == ThemeLayout.Cyber) "USR://NOW_PLAYING" else "NOW PLAYING",
                    style = MaterialTheme.typography.labelSmall,
                    fontFamily = layout.fontFamily(),
                    letterSpacing = 1.4.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    text = track?.album ?: "—",
                    style = MaterialTheme.typography.labelLarge,
                    fontFamily = layout.fontFamily(),
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onBackground,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(Modifier.width(48.dp))
        }

        val current = track
        if (current == null) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = "Nothing playing yet — pick a track from Home or Library",
                    style = MaterialTheme.typography.bodyMedium,
                    textAlign = TextAlign.Center,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        } else {
            NowPlayingBody(
                track = current,
                isPlaying = isPlaying,
                position = position,
                duration = duration,
                shuffle = shuffle,
                repeatMode = repeatMode,
                volume = volume,
                layout = layout,
                isLiked = current.id in likedIds,
                onTogglePlay = viewModel::togglePlayPause,
                onNext = viewModel::next,
                onPrev = viewModel::prev,
                onSeek = viewModel::seek,
                onToggleShuffle = viewModel::toggleShuffle,
                onCycleRepeat = viewModel::cycleRepeat,
                onSetVolume = viewModel::setVolume,
                onToggleLike = { viewModel.toggleLike(current.id) },
            )
        }
    }
}

@Composable
private fun ColumnScope.NowPlayingBody(
    track: Track,
    isPlaying: Boolean,
    position: Float,
    duration: Float,
    shuffle: Boolean,
    repeatMode: RepeatMode,
    volume: Float,
    layout: ThemeLayout,
    isLiked: Boolean,
    onTogglePlay: () -> Unit,
    onNext: () -> Unit,
    onPrev: () -> Unit,
    onSeek: (Float) -> Unit,
    onToggleShuffle: () -> Unit,
    onCycleRepeat: () -> Unit,
    onSetVolume: (Float) -> Unit,
    onToggleLike: () -> Unit,
) {
    when (layout) {
        ThemeLayout.Classic,
        ThemeLayout.Glass,
        ThemeLayout.Vinyl,
        ThemeLayout.Cassette,
        ThemeLayout.Cyber,
        -> ClassicNowPlayingBody(
            track, isPlaying, position, duration, shuffle, repeatMode,
            volume, layout, isLiked, onTogglePlay, onNext, onPrev, onSeek,
            onToggleShuffle, onCycleRepeat, onSetVolume, onToggleLike,
        )

        ThemeLayout.Focus -> FocusNowPlayingBody(
            track, isPlaying, position, duration, shuffle, repeatMode,
            volume, layout, isLiked, onTogglePlay, onNext, onPrev, onSeek,
            onToggleShuffle, onCycleRepeat, onSetVolume, onToggleLike,
        )

        ThemeLayout.Mosaic -> MosaicNowPlayingBody(
            track, isPlaying, position, duration, shuffle, repeatMode,
            volume, layout, isLiked, onTogglePlay, onNext, onPrev, onSeek,
            onToggleShuffle, onCycleRepeat, onSetVolume, onToggleLike,
        )

        ThemeLayout.Broadcast -> BroadcastNowPlayingBody(
            track, isPlaying, position, duration, shuffle, repeatMode,
            volume, layout, isLiked, onTogglePlay, onNext, onPrev, onSeek,
            onToggleShuffle, onCycleRepeat, onSetVolume, onToggleLike,
        )
    }
}

/**
 * Shared vertical stack — used by Classic / Glass / Vinyl / Cassette / Cyber.
 * The cover is centered; meta, progress and transport sit below it. Each of
 * those layouts still looks distinct via [ThemeCoverArt] and per-theme fonts
 * and radii.
 */
@Composable
private fun ColumnScope.ClassicNowPlayingBody(
    track: Track,
    isPlaying: Boolean,
    position: Float,
    duration: Float,
    shuffle: Boolean,
    repeatMode: RepeatMode,
    volume: Float,
    layout: ThemeLayout,
    isLiked: Boolean,
    onTogglePlay: () -> Unit,
    onNext: () -> Unit,
    onPrev: () -> Unit,
    onSeek: (Float) -> Unit,
    onToggleShuffle: () -> Unit,
    onCycleRepeat: () -> Unit,
    onSetVolume: (Float) -> Unit,
    onToggleLike: () -> Unit,
) {
    Spacer(Modifier.weight(0.6f))
    ThemeCoverArt(
        layout = layout,
        track = track,
        isPlaying = isPlaying,
        modifier = Modifier
            .fillMaxWidth(0.62f)
            .aspectRatio(1f),
    )
    Spacer(Modifier.weight(0.6f))

    TrackMetaRow(
        track = track,
        layout = layout,
        isLiked = isLiked,
        onToggleLike = onToggleLike,
    )

    Spacer(Modifier.height(8.dp))

    ProgressBlock(
        track = track,
        position = position,
        duration = duration,
        layout = layout,
        onSeek = onSeek,
    )

    TransportRow(
        isPlaying = isPlaying,
        shuffle = shuffle,
        repeatMode = repeatMode,
        layout = layout,
        onTogglePlay = onTogglePlay,
        onNext = onNext,
        onPrev = onPrev,
        onToggleShuffle = onToggleShuffle,
        onCycleRepeat = onCycleRepeat,
    )

    VolumeToggleRow(
        volume = volume,
        layout = layout,
        onSetVolume = onSetVolume,
    )

    Spacer(Modifier.height(16.dp))
}

/** Focus — immersive stage: big art on top, docked controls at the bottom. */
@Composable
private fun ColumnScope.FocusNowPlayingBody(
    track: Track,
    isPlaying: Boolean,
    position: Float,
    duration: Float,
    shuffle: Boolean,
    repeatMode: RepeatMode,
    volume: Float,
    layout: ThemeLayout,
    isLiked: Boolean,
    onTogglePlay: () -> Unit,
    onNext: () -> Unit,
    onPrev: () -> Unit,
    onSeek: (Float) -> Unit,
    onToggleShuffle: () -> Unit,
    onCycleRepeat: () -> Unit,
    onSetVolume: (Float) -> Unit,
    onToggleLike: () -> Unit,
) {
    ThemeCoverArt(
        layout = layout,
        track = track,
        isPlaying = isPlaying,
        modifier = Modifier
            .fillMaxWidth()
            .aspectRatio(1f),
    )
    Spacer(Modifier.weight(1f))

    TrackMetaRow(
        track = track,
        layout = layout,
        isLiked = isLiked,
        onToggleLike = onToggleLike,
    )

    ProgressBlock(
        track = track,
        position = position,
        duration = duration,
        layout = layout,
        onSeek = onSeek,
    )

    TransportRow(
        isPlaying = isPlaying,
        shuffle = shuffle,
        repeatMode = repeatMode,
        layout = layout,
        onTogglePlay = onTogglePlay,
        onNext = onNext,
        onPrev = onPrev,
        onToggleShuffle = onToggleShuffle,
        onCycleRepeat = onCycleRepeat,
    )

    VolumeToggleRow(
        volume = volume,
        layout = layout,
        onSetVolume = onSetVolume,
    )

    Spacer(Modifier.height(16.dp))
}

/** Mosaic — bento arrangement: art and meta side-by-side. */
@Composable
private fun ColumnScope.MosaicNowPlayingBody(
    track: Track,
    isPlaying: Boolean,
    position: Float,
    duration: Float,
    shuffle: Boolean,
    repeatMode: RepeatMode,
    volume: Float,
    layout: ThemeLayout,
    isLiked: Boolean,
    onTogglePlay: () -> Unit,
    onNext: () -> Unit,
    onPrev: () -> Unit,
    onSeek: (Float) -> Unit,
    onToggleShuffle: () -> Unit,
    onCycleRepeat: () -> Unit,
    onSetVolume: (Float) -> Unit,
    onToggleLike: () -> Unit,
) {
    Spacer(Modifier.weight(0.5f))
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .aspectRatio(1.6f),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Box(
            modifier = Modifier
                .weight(1.1f)
                .aspectRatio(1f)
                .align(Alignment.Top),
        ) {
            ThemeCoverArt(
                layout = layout,
                track = track,
                isPlaying = isPlaying,
                modifier = Modifier.fillMaxSize(),
            )
        }
        Column(
            modifier = Modifier
                .weight(0.9f)
                .fillMaxWidth()
                .align(Alignment.Top),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = track.title,
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onBackground,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = track.artist,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            LikeButton(
                isLiked = isLiked,
                onToggleLike = onToggleLike,
                alignStart = true,
            )
        }
    }
    Spacer(Modifier.weight(0.5f))

    ProgressBlock(
        track = track,
        position = position,
        duration = duration,
        layout = layout,
        onSeek = onSeek,
    )

    TransportRow(
        isPlaying = isPlaying,
        shuffle = shuffle,
        repeatMode = repeatMode,
        layout = layout,
        onTogglePlay = onTogglePlay,
        onNext = onNext,
        onPrev = onPrev,
        onToggleShuffle = onToggleShuffle,
        onCycleRepeat = onCycleRepeat,
    )

    VolumeToggleRow(
        volume = volume,
        layout = layout,
        onSetVolume = onSetVolume,
    )

    Spacer(Modifier.height(16.dp))
}

/** Broadcast — console deck: meta right, controls centered. */
@Composable
private fun ColumnScope.BroadcastNowPlayingBody(
    track: Track,
    isPlaying: Boolean,
    position: Float,
    duration: Float,
    shuffle: Boolean,
    repeatMode: RepeatMode,
    volume: Float,
    layout: ThemeLayout,
    isLiked: Boolean,
    onTogglePlay: () -> Unit,
    onNext: () -> Unit,
    onPrev: () -> Unit,
    onSeek: (Float) -> Unit,
    onToggleShuffle: () -> Unit,
    onCycleRepeat: () -> Unit,
    onSetVolume: (Float) -> Unit,
    onToggleLike: () -> Unit,
) {
    Spacer(Modifier.weight(0.5f))
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Box(modifier = Modifier.weight(1.2f)) {
            ThemeCoverArt(
                layout = layout,
                track = track,
                isPlaying = isPlaying,
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(1f),
            )
        }
        Column(
            modifier = Modifier
                .weight(0.8f)
                .align(Alignment.CenterVertically),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = track.title,
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onBackground,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = track.artist,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            LikeButton(
                isLiked = isLiked,
                onToggleLike = onToggleLike,
                alignStart = true,
            )
        }
    }
    Spacer(Modifier.weight(0.5f))

    ProgressBlock(
        track = track,
        position = position,
        duration = duration,
        layout = layout,
        onSeek = onSeek,
    )

    TransportRow(
        isPlaying = isPlaying,
        shuffle = shuffle,
        repeatMode = repeatMode,
        layout = layout,
        onTogglePlay = onTogglePlay,
        onNext = onNext,
        onPrev = onPrev,
        onToggleShuffle = onToggleShuffle,
        onCycleRepeat = onCycleRepeat,
    )

    VolumeToggleRow(
        volume = volume,
        layout = layout,
        onSetVolume = onSetVolume,
    )

    Spacer(Modifier.height(16.dp))
}

// ------------------------------------------------------------- blocks

/** Title / artist / like — one row for compact layouts. */
@Composable
private fun TrackMetaRow(
    track: Track,
    layout: ThemeLayout,
    isLiked: Boolean,
    onToggleLike: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = track.title,
                style = MaterialTheme.typography.titleLarge,
                fontFamily = layout.fontFamily(),
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onBackground,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = track.artist,
                style = MaterialTheme.typography.bodyMedium,
                fontFamily = layout.fontFamily(),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        LikeButton(isLiked = isLiked, onToggleLike = onToggleLike, alignStart = false)
    }
}

/** Like button — inline end for rows, start-aligned inside columns. */
@Composable
private fun LikeButton(isLiked: Boolean, onToggleLike: () -> Unit, alignStart: Boolean) {
    val accent = MaterialTheme.colorScheme.primary
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    Box(modifier = if (alignStart) Modifier else Modifier) {
        IconButton(onClick = onToggleLike) {
            Icon(
                imageVector = if (isLiked) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder,
                contentDescription = if (isLiked) "Remove from liked" else "Add to liked",
                tint = if (isLiked) accent else muted,
            )
        }
    }
}

/** Progress slider + elapsed/total time labels. */
@Composable
private fun ProgressBlock(
    track: Track,
    position: Float,
    duration: Float,
    layout: ThemeLayout,
    onSeek: (Float) -> Unit,
) {
    val accent = MaterialTheme.colorScheme.primary
    val totalDuration = if (duration > 0f) duration else track.durationSecs.toFloat()
    var scrubPosition by remember(track.id) { mutableStateOf<Float?>(null) }
    val sliderValue = (scrubPosition ?: position).coerceIn(0f, totalDuration.coerceAtLeast(1f))

    Slider(
        value = sliderValue,
        onValueChange = { scrubPosition = it },
        onValueChangeFinished = {
            scrubPosition?.let(onSeek)
            scrubPosition = null
        },
        valueRange = 0f..totalDuration.coerceAtLeast(1f),
        colors = SliderDefaults.colors(
            activeTrackColor = accent,
            thumbColor = accent,
        ),
    )
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(
            text = formatSeconds(sliderValue),
            style = MaterialTheme.typography.labelSmall,
            fontFamily = layout.fontFamily(),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            text = formatSeconds(totalDuration),
            style = MaterialTheme.typography.labelSmall,
            fontFamily = layout.fontFamily(),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/** Transport controls: shuffle · prev · play/pause · next · repeat. */
@Composable
private fun TransportRow(
    isPlaying: Boolean,
    shuffle: Boolean,
    repeatMode: RepeatMode,
    layout: ThemeLayout,
    onTogglePlay: () -> Unit,
    onNext: () -> Unit,
    onPrev: () -> Unit,
    onToggleShuffle: () -> Unit,
    onCycleRepeat: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceEvenly,
    ) {
        ToggleIconButton(
            icon = Icons.Filled.Shuffle,
            contentDescription = "Shuffle",
            active = shuffle,
            onClick = onToggleShuffle,
        )
        IconButton(onClick = onPrev) {
            Icon(
                imageVector = Icons.Filled.SkipPrevious,
                contentDescription = "Previous track",
                tint = MaterialTheme.colorScheme.onBackground,
                modifier = Modifier.size(36.dp),
            )
        }
        Box(
            modifier = Modifier
                .size(76.dp)
                .clip(
                    if (layout == ThemeLayout.Cyber) RoundedCornerShape(4.dp)
                    else if (layout == ThemeLayout.Cassette) RoundedCornerShape(12.dp)
                    else CircleShape,
                )
                .background(MaterialTheme.colorScheme.primary)
                .clickable(onClick = onTogglePlay),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = if (isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                contentDescription = if (isPlaying) "Pause" else "Play",
                tint = MaterialTheme.colorScheme.onPrimary,
                modifier = Modifier.size(36.dp),
            )
        }
        IconButton(onClick = onNext) {
            Icon(
                imageVector = Icons.Filled.SkipNext,
                contentDescription = "Next track",
                tint = MaterialTheme.colorScheme.onBackground,
                modifier = Modifier.size(36.dp),
            )
        }
        ToggleIconButton(
            icon = if (repeatMode == RepeatMode.ONE) Icons.Filled.RepeatOne else Icons.Filled.Repeat,
            contentDescription = "Repeat",
            active = repeatMode != RepeatMode.OFF,
            onClick = onCycleRepeat,
        )
    }
}

/**
 * Volume control, collapsed behind the speaker icon by default: tap the icon
 * to expand the slider underneath, tap again to collapse. The icon reflects
 * the current level (off / down / up).
 */
@Composable
private fun VolumeToggleRow(
    volume: Float,
    layout: ThemeLayout,
    onSetVolume: (Float) -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    val accent = MaterialTheme.colorScheme.primary
    val muted = MaterialTheme.colorScheme.onSurfaceVariant

    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        IconButton(
            onClick = { expanded = !expanded },
            modifier = Modifier.size(40.dp),
        ) {
            Icon(
                imageVector = when {
                    volume <= 0.02f -> Icons.Filled.VolumeOff
                    volume < 0.5f -> Icons.Filled.VolumeDown
                    else -> Icons.Filled.VolumeUp
                },
                contentDescription = if (expanded) "Hide volume" else "Show volume",
                tint = if (expanded) accent else muted,
                modifier = Modifier.size(24.dp),
            )
        }
        AnimatedVisibility(
            visible = expanded,
            enter = fadeIn() + expandVertically(),
            exit = fadeOut() + shrinkVertically(),
        ) {
            Slider(
                value = volume,
                onValueChange = onSetVolume,
                valueRange = 0f..1f,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp),
                colors = SliderDefaults.colors(
                    activeTrackColor = accent,
                    thumbColor = accent,
                ),
            )
        }
    }
}

/**
 * Small toggle icon in a hairline circle: quiet by default, accent border +
 * accent icon when active (shuffle / repeat).
 */
@Composable
private fun ToggleIconButton(
    icon: ImageVector,
    contentDescription: String,
    active: Boolean,
    onClick: () -> Unit,
) {
    val accent = MaterialTheme.colorScheme.primary
    Box(
        modifier = Modifier
            .size(42.dp)
            .clip(CircleShape)
            .background(
                if (active) accent.copy(alpha = 0.14f)
                else glassContainerColor(MaterialTheme.colorScheme.surfaceContainerLow),
            )
            .border(
                width = 1.dp,
                color = if (active) accent else glassRim(),
                shape = CircleShape,
            )
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = if (active) accent else MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(20.dp),
        )
    }
}
