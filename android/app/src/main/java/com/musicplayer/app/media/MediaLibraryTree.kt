package com.musicplayer.app.media

import android.os.Bundle
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import com.musicplayer.app.data.Playlist
import com.musicplayer.app.data.Track
import kotlinx.coroutines.flow.MutableStateFlow

/**
 * Single source of truth for the real (non-demo) music library.
 *
 * The library loader (media scanner / repository) publishes scanned tracks
 * and playlists here once; the [MusicPlayerMediaService] (for Android Auto
 * and other Media3 browsers) and the UI ViewModel both read from these
 * flows, so both always see the same library.
 */
object SharedLibraryState {

    /** All real tracks on the device, published by the library loader. */
    val tracks = MutableStateFlow<List<Track>>(emptyList())

    /** All user playlists. */
    val playlists = MutableStateFlow<List<Playlist>>(emptyList())

    /** Flips to true after the library loader has published its first scan. */
    val initialized = MutableStateFlow(false)
}

/**
 * Builds the Media3 browse tree from the real tracks in [SharedLibraryState].
 *
 * IDs used by the tree (mirrored by [MusicPlayerMediaService.onGetChildren]):
 * - root:      [ROOT_ID] ("musicplayer")
 * - folders:   [ALBUMS], [ARTISTS], [GENRES], [TRACKS], [PLAYLISTS]
 * - leaves:    "album::<name>", "artist::<name>", "genre::<name>",
 *              "playlist::<id>" (browsable groups) and track ids (playable).
 */
object MediaLibraryTree {

    const val ROOT_ID = "musicplayer"
    const val ALBUMS = "albums"
    const val ARTISTS = "artists"
    const val GENRES = "genres"
    const val TRACKS = "tracks"
    const val PLAYLISTS = "playlists"

    /** Group-node id prefixes, e.g. "album::Back in Black". */
    const val PREFIX_ALBUM = "album::"
    const val PREFIX_ARTIST = "artist::"
    const val PREFIX_GENRE = "genre::"
    const val PREFIX_PLAYLIST = "playlist::"

    /** The real library as the UI/VM contract expects it. */
    fun currentLibrary(state: SharedLibraryState): List<Track> =
        state.tracks.value

    /** Tracks grouped by album name, sorted by album name. */
    fun albums(state: SharedLibraryState): Map<String, List<Track>> =
        groupByKey(state.tracks.value) { it.album }

    /** Tracks grouped by artist name, sorted by artist name. */
    fun artists(state: SharedLibraryState): Map<String, List<Track>> =
        groupByKey(state.tracks.value) { it.artist }

    /** Tracks grouped by genre name, sorted by genre name. */
    fun genres(state: SharedLibraryState): Map<String, List<Track>> =
        groupByKey(state.tracks.value) { it.genre }

    /**
     * All children of [parentId] as Media3 [MediaItem]s, shaped by the
     * Android Auto [settings]: the root lists only the enabled category
     * folders and every item carries the list/grid content-style hint.
     * Returns an empty list for unknown parents — callers (the service)
     * turn that into an empty children result instead of an error, per the
     * Media3 contract.
     */
    fun itemsForParent(
        state: SharedLibraryState,
        parentId: String,
        playlists: List<Playlist>,
        settings: AutoSettings = AutoSettings(),
    ): List<MediaItem> {
        val tracks = state.tracks.value
        return when {
            parentId == ROOT_ID -> rootChildren(state, playlists, settings)
            parentId == ALBUMS -> albums(state).keys.map { albumFolder(it, settings) }
            parentId == ARTISTS -> artists(state).keys.map { artistFolder(it, settings) }
            parentId == GENRES -> genres(state).keys.map { genreFolder(it, settings) }
            parentId == TRACKS -> tracks.map { trackItem(it, settings) }
            parentId == PLAYLISTS -> playlists.map { playlistItem(it, settings) }
            parentId.startsWith(PREFIX_ALBUM) ->
                albums(state)[parentId.removePrefix(PREFIX_ALBUM)].orEmpty().map { trackItem(it, settings) }
            parentId.startsWith(PREFIX_ARTIST) ->
                artists(state)[parentId.removePrefix(PREFIX_ARTIST)].orEmpty().map { trackItem(it, settings) }
            parentId.startsWith(PREFIX_GENRE) ->
                genres(state)[parentId.removePrefix(PREFIX_GENRE)].orEmpty().map { trackItem(it, settings) }
            parentId.startsWith(PREFIX_PLAYLIST) -> {
                val id = parentId.removePrefix(PREFIX_PLAYLIST)
                val playlist = playlists.firstOrNull { it.id == id }
                playlistTracks(playlist, tracks, settings)
            }
            else -> emptyList()
        }
    }

    /**
     * Voice-search results for a head-unit query: tracks whose title,
     * artist or album contains the query (case-insensitive), best matches
     * (title starts-with) first, capped so a broad query cannot flood the
     * car screen. Empty when nothing matches.
     */
    fun search(
        state: SharedLibraryState,
        query: String,
        limit: Int = 50,
        settings: AutoSettings = AutoSettings(),
    ): List<MediaItem> {
        val q = query.trim()
        if (q.isEmpty()) return emptyList()
        val needle = q.lowercase()
        data class Hit(val item: MediaItem, val rank: Int)
        val hits = state.tracks.value.mapNotNull { track ->
            val title = track.title.lowercase()
            val artist = track.artist.lowercase()
            val album = track.album.lowercase()
            val rank = when {
                title.startsWith(needle) -> 0
                artist.contains(needle) || album.contains(needle) -> 2
                title.contains(needle) -> 1
                else -> return@mapNotNull null
            }
            Hit(trackItem(track, settings), rank)
        }.sortedWith(compareBy({ it.rank }, { it.item.mediaMetadata.title?.toString() }))
        return hits.take(limit).map { it.item }
    }

    /**
     * Resolves a single media id to a [MediaItem]: the browsable category
     * nodes, the group nodes ("album::…") and real tracks by id. Returns
     * null when nothing matches, which the service maps to
     * [androidx.media3.session.LibraryResult.ofError].
     */
    fun itemForId(
        state: SharedLibraryState,
        mediaId: String,
        playlists: List<Playlist>,
        settings: AutoSettings = AutoSettings(),
    ): MediaItem? {
        return when {
            mediaId == ROOT_ID -> rootItem()
            mediaId == ALBUMS -> folder(ALBUMS, "Albums", MediaMetadata.MEDIA_TYPE_FOLDER_ALBUMS, settings)
            mediaId == ARTISTS -> folder(ARTISTS, "Artists", MediaMetadata.MEDIA_TYPE_FOLDER_ARTISTS, settings)
            mediaId == GENRES -> folder(GENRES, "Genres", MediaMetadata.MEDIA_TYPE_FOLDER_GENRES, settings)
            mediaId == TRACKS -> folder(TRACKS, "Tracks", MediaMetadata.MEDIA_TYPE_FOLDER_MIXED, settings)
            mediaId == PLAYLISTS ->
                folder(PLAYLISTS, "Playlists", MediaMetadata.MEDIA_TYPE_FOLDER_PLAYLISTS, settings)
            mediaId.startsWith(PREFIX_ALBUM) -> {
                val name = mediaId.removePrefix(PREFIX_ALBUM)
                albums(state)[name]?.let { albumFolder(name, settings) }
            }
            mediaId.startsWith(PREFIX_ARTIST) -> {
                val name = mediaId.removePrefix(PREFIX_ARTIST)
                artists(state)[name]?.let { artistFolder(name, settings) }
            }
            mediaId.startsWith(PREFIX_GENRE) -> {
                val name = mediaId.removePrefix(PREFIX_GENRE)
                genres(state)[name]?.let { genreFolder(name, settings) }
            }
            mediaId.startsWith(PREFIX_PLAYLIST) -> {
                val id = mediaId.removePrefix(PREFIX_PLAYLIST)
                playlists.firstOrNull { it.id == id }?.let { playlistItem(it, settings) }
            }
            else -> state.tracks.value.firstOrNull { it.id == mediaId }?.let { trackItem(it, settings) }
        }
    }

    // ------------------------------------------------------------- builders

    /**
     * Root folders, filtered to the sections enabled in the Android Auto
     * settings. Playlists additionally require at least one playlist to
     * exist (an empty folder on a car screen is noise).
     */
    private fun rootChildren(
        state: SharedLibraryState,
        playlists: List<Playlist>,
        settings: AutoSettings,
    ): List<MediaItem> = buildList {
        if (settings.showAlbums) {
            add(folder(ALBUMS, "Albums", MediaMetadata.MEDIA_TYPE_FOLDER_ALBUMS, settings))
        }
        if (settings.showArtists) {
            add(folder(ARTISTS, "Artists", MediaMetadata.MEDIA_TYPE_FOLDER_ARTISTS, settings))
        }
        if (settings.showGenres) {
            add(folder(GENRES, "Genres", MediaMetadata.MEDIA_TYPE_FOLDER_GENRES, settings))
        }
        if (settings.showTracks) {
            add(folder(TRACKS, "Tracks", MediaMetadata.MEDIA_TYPE_FOLDER_MIXED, settings))
        }
        if (settings.showPlaylists && playlists.isNotEmpty()) {
            add(folder(PLAYLISTS, "Playlists", MediaMetadata.MEDIA_TYPE_FOLDER_PLAYLISTS, settings))
        }
    }

    private fun playlistTracks(
        playlist: Playlist?,
        tracks: List<Track>,
        settings: AutoSettings,
    ): List<MediaItem> {
        if (playlist == null) return emptyList()
        val byId = tracks.associateBy { it.id }
        return playlist.trackIds.mapNotNull { byId[it] }.map { trackItem(it, settings) }
    }

    private fun rootItem(): MediaItem = MediaItem.Builder()
        .setMediaId(ROOT_ID)
        .setMediaMetadata(
            MediaMetadata.Builder()
                .setTitle("MusicPlayer")
                .setIsBrowsable(true)
                .setIsPlayable(false)
                .setMediaType(MediaMetadata.MEDIA_TYPE_FOLDER_MIXED)
                .build()
        )
        .build()

    /**
     * A browsable folder node. When the user picked a list/grid content
     * style, the item carries the platform content-style extra so the head
     * unit renders it accordingly (unsupported units simply ignore it).
     */
    private fun folder(
        id: String,
        title: String,
        mediaType: Int,
        settings: AutoSettings = AutoSettings(),
    ): MediaItem {
        val metadata = MediaMetadata.Builder()
            .setTitle(title)
            .setIsBrowsable(true)
            .setIsPlayable(false)
            .setMediaType(mediaType)
        AutoContentStyleExtras.hintFor(settings.contentStyle)?.let { hint ->
            metadata.setExtras(Bundle().apply { putInt(AutoContentStyleExtras.KEY_BROWSABLE, hint) })
        }
        return MediaItem.Builder()
            .setMediaId(id)
            .setMediaMetadata(metadata.build())
            .build()
    }

    private fun albumFolder(name: String, settings: AutoSettings = AutoSettings()): MediaItem = groupFolder(
        PREFIX_ALBUM + name, name, "Album", MediaMetadata.MEDIA_TYPE_ALBUM, settings,
    )

    private fun artistFolder(name: String, settings: AutoSettings = AutoSettings()): MediaItem = groupFolder(
        PREFIX_ARTIST + name, name, "Artist", MediaMetadata.MEDIA_TYPE_ARTIST, settings,
    )

    private fun genreFolder(name: String, settings: AutoSettings = AutoSettings()): MediaItem = groupFolder(
        PREFIX_GENRE + name, name, "Genre", MediaMetadata.MEDIA_TYPE_GENRE, settings,
    )

    private fun groupFolder(
        id: String,
        title: String,
        subtitle: String,
        mediaType: Int,
        settings: AutoSettings,
    ): MediaItem {
        val metadata = MediaMetadata.Builder()
            .setTitle(title)
            .setArtist(subtitle)
            .setIsBrowsable(true)
            .setIsPlayable(false)
            .setMediaType(mediaType)
        AutoContentStyleExtras.hintFor(settings.contentStyle)?.let { hint ->
            metadata.setExtras(Bundle().apply { putInt(AutoContentStyleExtras.KEY_BROWSABLE, hint) })
        }
        return MediaItem.Builder()
            .setMediaId(id)
            .setMediaMetadata(metadata.build())
            .build()
    }

    private fun playlistItem(playlist: Playlist, settings: AutoSettings = AutoSettings()): MediaItem {
        val metadata = MediaMetadata.Builder()
            .setTitle(playlist.title)
            .setArtist(playlist.createdBy)
            .setGenre(playlist.description)
            .setIsBrowsable(true)
            .setIsPlayable(false)
            .setMediaType(MediaMetadata.MEDIA_TYPE_PLAYLIST)
        AutoContentStyleExtras.hintFor(settings.contentStyle)?.let { hint ->
            metadata.setExtras(Bundle().apply { putInt(AutoContentStyleExtras.KEY_BROWSABLE, hint) })
        }
        return MediaItem.Builder()
            .setMediaId(PREFIX_PLAYLIST + playlist.id)
            .setMediaMetadata(metadata.build())
            .build()
    }

    /** A playable item built from a real [Track]: mediaId=id, uri=track.uri. */
    fun trackItem(track: Track, settings: AutoSettings = AutoSettings()): MediaItem {
        val metadata = MediaMetadata.Builder()
            .setTitle(track.title)
            .setArtist(track.artist)
            .setAlbumTitle(track.album)
            .setGenre(track.genre)
            .setIsBrowsable(false)
            .setIsPlayable(true)
            .setMediaType(MediaMetadata.MEDIA_TYPE_MUSIC)
            .setDurationMs(track.durationSecs * 1000L)
        if (track.year > 0) metadata.setRecordingYear(track.year)
        if (track.trackNumber > 0) metadata.setTrackNumber(track.trackNumber)
        // Grid hint on playable items: head units show cover-art tiles for
        // grids — this app renders gradient covers, which read great as tiles.
        AutoContentStyleExtras.hintFor(settings.contentStyle)?.let { hint ->
            metadata.setExtras(Bundle().apply { putInt(AutoContentStyleExtras.KEY_PLAYABLE, hint) })
        }
        return MediaItem.Builder()
            .setMediaId(track.id)
            .setUri(track.uri)
            .setMediaMetadata(metadata.build())
            .build()
    }

    // -------------------------------------------------------------- helpers

    private fun groupByKey(tracks: List<Track>, key: (Track) -> String): Map<String, List<Track>> =
        tracks
            .filter { key(it).isNotBlank() }
            .groupBy(key)
            .toSortedMap()
}
