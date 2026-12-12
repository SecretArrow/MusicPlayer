package com.musicplayer.app.data

import androidx.compose.ui.graphics.Color

/**
 * Fallback presentation constants for the data layer. Every consumer that
 * has no real metadata uses these so the UI never renders blank strings,
 * while real covers (embedded artwork) replace them once metadata
 * extraction runs.
 */
object TrackDefaults {
    /** Gradient used when a track exposes no embedded artwork. */
    val FALLBACK_GRADIENT: List<Pair<String, String>> =
        listOf("#6366f1" to "#8b5cf6", "#8b5cf6" to "#d946ef")

    const val UNKNOWN_ARTIST = "Unknown artist"
    const val UNKNOWN_ALBUM = "Unknown album"
    const val UNKNOWN_GENRE = "Genre: —"
    const val UNKNOWN_YEAR = 0
}

/**
 * A real audio track resolvable through [uri] (SAF/content URI string from
 * MediaStore or the document picker). Presentation fields are derived from
 * real metadata where available and fall back to [TrackDefaults] otherwise.
 */
data class Track(
    val id: String,
    val title: String,
    val artist: String,
    val album: String,
    val genre: String,
    val year: Int,
    val durationSecs: Int,
    val cover: List<Pair<String, String>> = TrackDefaults.FALLBACK_GRADIENT,
    /** SAF/content URI string the player resolves to open this track. */
    val uri: String = "",
    val hasArtwork: Boolean = false,
    val trackNumber: Int = 0,
    val bitrateKbps: Int = 0,
    val sampleRate: Int = 0,
    val addedAtSecs: Long = 0L,
    /** Real file size from MediaStore/SAF provider, null when unknown. */
    val sizeInBytes: Long? = null,
) {
    val durationLabel: String
        get() = "${durationSecs / 60}:${(durationSecs % 60).toString().padStart(2, '0')}"

    /** Gradient [start, end] colors parsed from the CSS hex pairs. */
    val gradientColors: List<Color>
        get() = cover.flatMap { (start, end) ->
            listOf(
                Color(android.graphics.Color.parseColor(start)),
                Color(android.graphics.Color.parseColor(end)),
            )
        }

    /** First gradient color — the track's accent. */
    val accentColor: Color
        get() = gradientColors.first()
}
