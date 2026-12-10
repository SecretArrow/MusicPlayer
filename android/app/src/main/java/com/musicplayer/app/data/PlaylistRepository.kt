package com.musicplayer.app.data

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import org.json.JSONArray
import java.util.UUID

private val Context.playlistStore by preferencesDataStore(name = "playlist_prefs")

/**
 * DataStore-backed playlist persistence. All state lives under the
 * "playlists_v1" preferences key as hand-written JSON (no
 * kotlinx-serialization dependency); parsing uses the platform `org.json`
 * classes.
 */
class PlaylistRepository(private val context: Context) {

    private val appContext: Context get() = context.applicationContext

    /** Observable stream of all playlists, ordered by creation. */
    fun observePlaylists(): Flow<List<Playlist>> =
        appContext.playlistStore.data.map { prefs ->
            prefs[KEY_PLAYLISTS]?.let(::parsePlaylists) ?: emptyList()
        }

    suspend fun playlists(): List<Playlist> {
        val json = appContext.playlistStore.data.first()[KEY_PLAYLISTS] ?: return emptyList()
        return parsePlaylists(json)
    }

    suspend fun playlistById(id: String): Playlist? =
        playlists().firstOrNull { it.id == id }

    suspend fun createPlaylist(
        title: String,
        description: String,
        firstTrackIds: List<String> = emptyList(),
    ): Playlist {
        val now = System.currentTimeMillis()
        val playlist = Playlist(
            id = UUID.randomUUID().toString(),
            title = title.ifBlank { PlaylistDefaults.NEW_PLAYLIST_TITLE },
            description = description,
            trackIds = firstTrackIds.distinct(),
            cover = TrackDefaults.FALLBACK_GRADIENT.first(),
            createdBy = CREATED_BY_YOU,
            createdAt = now,
            updatedAt = now,
        )
        mutate { current -> current + playlist }
        return playlist
    }

    suspend fun renamePlaylist(
        id: String,
        newTitle: String,
        newDescription: String? = null,
    ) {
        mutate { current ->
            current.map {
                if (it.id != id) it else {
                    it.copy(
                        title = newTitle.ifBlank { it.title },
                        description = newDescription ?: it.description,
                        updatedAt = System.currentTimeMillis(),
                    )
                }
            }
        }
    }

    suspend fun deletePlaylist(id: String) {
        mutate { current -> current.filterNot { it.id == id } }
    }

    suspend fun addTrackToPlaylist(playlistId: String, trackId: String) {
        mutate { current ->
            current.map {
                if (it.id != playlistId || it.trackIds.contains(trackId)) it else {
                    it.copy(
                        trackIds = it.trackIds + trackId,
                        updatedAt = System.currentTimeMillis(),
                    )
                }
            }
        }
    }

    suspend fun removeTrackFromPlaylist(playlistId: String, trackId: String) {
        mutate { current ->
            current.map {
                if (it.id != playlistId) it else {
                    it.copy(
                        trackIds = it.trackIds.filterNot { it == trackId },
                        updatedAt = System.currentTimeMillis(),
                    )
                }
            }
        }
    }

    /** Replaces the playlist's track order wholesale (drag-and-drop reorder). */
    suspend fun reorder(playlistId: String, newOrder: List<String>) {
        mutate { current ->
            current.map {
                if (it.id != playlistId) it else {
                    it.copy(
                        trackIds = newOrder.distinct(),
                        updatedAt = System.currentTimeMillis(),
                    )
                }
            }
        }
    }

    companion object {
        private val KEY_PLAYLISTS = stringPreferencesKey("playlists_v1")
        private const val CREATED_BY_YOU = "You"

        @Volatile
        private var instance: PlaylistRepository? = null

        fun get(context: Context): PlaylistRepository =
            instance ?: synchronized(this) {
                instance ?: PlaylistRepository(context.applicationContext).also { instance = it }
            }
    }

    private suspend fun mutate(
        transform: (List<Playlist>) -> List<Playlist>,
    ) {
        appContext.playlistStore.edit { prefs ->
            val current = prefs[KEY_PLAYLISTS]?.let(::parsePlaylists) ?: emptyList()
            prefs[KEY_PLAYLISTS] = writePlaylists(transform(current))
        }
    }
}

// ---- Hand-written JSON ---------------------------------------------------

private fun escapePlaylistJson(value: String): String {
    val sb = StringBuilder(value.length + 8)
    for (c in value) {
        when (c) {
            '\\' -> sb.append("\\\\")
            '"' -> sb.append("\\\"")
            '\n' -> sb.append("\\n")
            '\r' -> sb.append("\\r")
            '\t' -> sb.append("\\t")
            '\b' -> sb.append("\\b")
            '\u000C' -> sb.append("\\f")
            else -> if (c < ' ') sb.append("\\u%04x".format(c.code)) else sb.append(c)
        }
    }
    return sb.toString()
}

private fun writePlaylists(playlists: List<Playlist>): String {
    val sb = StringBuilder().append('[')
    playlists.forEachIndexed { index, playlist ->
        if (index > 0) sb.append(',')
        sb.append(writePlaylist(playlist))
    }
    return sb.append(']').toString()
}

private fun writePlaylist(playlist: Playlist): String = StringBuilder().apply {
    append("{\"id\":\"").append(escapePlaylistJson(playlist.id))
    append("\",\"title\":\"").append(escapePlaylistJson(playlist.title))
    append("\",\"description\":\"").append(escapePlaylistJson(playlist.description))
    append("\",\"trackIds\":[")
    playlist.trackIds.forEachIndexed { index, trackId ->
        if (index > 0) append(',')
        append('\"').append(escapePlaylistJson(trackId)).append('\"')
    }
    append("]")
    append(",\"coverStart\":\"").append(escapePlaylistJson(playlist.cover.first))
    append("\",\"coverEnd\":\"").append(escapePlaylistJson(playlist.cover.second))
    append("\",\"createdBy\":\"").append(escapePlaylistJson(playlist.createdBy))
    append("\",\"createdAt\":").append(playlist.createdAt)
    append(",\"updatedAt\":").append(playlist.updatedAt)
    append('}')
}.toString()

private fun parsePlaylists(json: String): List<Playlist> {
    val array = runCatching { JSONArray(json) }.getOrNull() ?: return emptyList()
    val playlists = mutableListOf<Playlist>()
    for (i in 0 until array.length()) {
        val obj = array.optJSONObject(i) ?: continue
        val id = obj.optString("id")
        if (id.isBlank()) continue
        playlists += Playlist(
            id = id,
            title = obj.optString("title", PlaylistDefaults.NEW_PLAYLIST_TITLE),
            description = obj.optString("description"),
            trackIds = parseTrackIds(obj.optJSONArray("trackIds")),
            cover = obj.optString("coverStart") to obj.optString("coverEnd"),
            createdBy = obj.optString("createdBy", "You"),
            createdAt = obj.optLong("createdAt", 0L),
            updatedAt = obj.optLong("updatedAt", 0L),
        )
    }
    return playlists
}

private fun parseTrackIds(array: JSONArray?): List<String> {
    if (array == null) return emptyList()
    val ids = mutableListOf<String>()
    for (i in 0 until array.length()) {
        val id = array.optString(i)
        if (id.isNotBlank()) ids += id
    }
    return ids
}
