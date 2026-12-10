package com.musicplayer.app.data

data class Track(
    val id: String,
    val title: String,
    val artist: String,
    val album: String,
    val genre: String,
    val year: Int,
    val durationSecs: Int,
    val cover: List<Pair<String, String>>,
    val uri: String = "",
    val hasArtwork: Boolean = false,
    val trackNumber: Int = 0,
)

data class Playlist(
    val id: String,
    val title: String,
    val description: String,
    val trackIds: List<String>,
    val cover: Pair<String, String>,
    val curator: String = "Editorial Team",
)

data class EqSettings(
    val enabled: Boolean = false,
    val preset: String = "flat",
    val preamp: Int = 0,
    val bands: List<Int> = List(10) { 0 },
)

object EqPresets {
    val BAND_LABELS: List<String> =
        listOf("32", "64", "125", "250", "500", "1K", "2K", "4K", "8K", "16K")
    const val MIN_DB = -12
    const val MAX_DB = 12
}
