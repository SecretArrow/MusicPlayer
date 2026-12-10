package com.musicplayer.app.data

import androidx.compose.ui.graphics.Color

/**
 * A user-owned playlist persisted through [PlaylistRepository].
 */
data class Playlist(
    val id: String,
    val title: String,
    val description: String,
    val trackIds: List<String>,
    /** [startColor, endColor] hex pair used for the gradient cover. */
    val cover: Pair<String, String>,
    val createdBy: String = "You",
    /** Epoch milliseconds when the playlist was created. */
    val createdAt: Long = 0L,
    /** Epoch milliseconds when the playlist was last modified. */
    val updatedAt: Long = 0L,
) {
    val gradientColors: List<Color>
        get() = listOf(
            Color(android.graphics.Color.parseColor(cover.first)),
            Color(android.graphics.Color.parseColor(cover.second)),
        )

    val trackCount: Int get() = trackIds.size
}

/** Playlist UI copy and defaults — no hardcoded demo playlists. */
object PlaylistDefaults {
    const val NEW_PLAYLIST_TITLE = "New Playlist"
    const val EMPTY_HINT = "Playlist is empty — add tracks from Library"
}
