package com.musicplayer.app.data

import android.content.ContentUris
import android.content.Context
import android.provider.MediaStore
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import org.json.JSONArray

private val Context.libraryStore by preferencesDataStore(name = "library_prefs")

/**
 * Real on-device library backed by MediaStore (source of truth for on-disk
 * audio) and DataStore Preferences (persisted user library).
 *
 * minSdk is 24, so only MediaStore columns available since API 24 are used
 * (`_ID`, `TITLE`, `ARTIST`, `ALBUM`, `YEAR`, `DURATION`, `TRACK`,
 * `DATE_ADDED`, `IS_MUSIC`); the unstable `GENRE` column is deliberately not
 * queried — genre is resolved from per-file metadata later and falls back
 * to `"Music"` until then.
 *
 * Serialization is hand-written JSON (no kotlinx-serialization dependency);
 * parsing uses the platform `org.json` classes that Persistence.kt already
 * relies on.
 */
class LibraryRepository(private val context: Context) {

    private val appContext: Context get() = context.applicationContext

    /** Single read permission is assumed to be granted by the caller. */
    suspend fun loadDeviceMusic(): List<Track> = withContext(Dispatchers.IO) {
        queryDeviceMusic()
    }

    /**
     * Observable stream of the persisted library — emits a fresh list on
     * every save/add/remove so ViewModels can expose it as StateFlow.
     */
    fun observeLibrary(): Flow<List<Track>> =
        appContext.libraryStore.data.map { prefs ->
            prefs[KEY_LIBRARY_TRACKS]?.let(::parseTracks) ?: emptyList()
        }

    suspend fun saveLibrary(context: Context, tracks: List<Track>) {
        context.applicationContext.libraryStore.edit { prefs ->
            prefs[KEY_LIBRARY_TRACKS] = writeTracks(tracks)
        }
    }

    suspend fun readLibrary(context: Context): List<Track> {
        val json = context.applicationContext.libraryStore.data.first()[KEY_LIBRARY_TRACKS]
            ?: return emptyList()
        return parseTracks(json)
    }

    /** Upsert: replaces tracks with the same id, appends the rest in order. */
    suspend fun addToLibrary(context: Context, tracks: List<Track>) {
        context.applicationContext.libraryStore.edit { prefs ->
            val existing = prefs[KEY_LIBRARY_TRACKS]?.let(::parseTracks) ?: emptyList()
            val merged = existing.filter { old -> tracks.none { it.id == old.id } } + tracks
            prefs[KEY_LIBRARY_TRACKS] = writeTracks(merged)
        }
    }

    suspend fun removeFromLibrary(context: Context, id: String) {
        context.applicationContext.libraryStore.edit { prefs ->
            val existing = prefs[KEY_LIBRARY_TRACKS]?.let(::parseTracks) ?: emptyList()
            prefs[KEY_LIBRARY_TRACKS] = writeTracks(existing.filterNot { it.id == id })
        }
    }

    companion object {
        private val KEY_LIBRARY_TRACKS = stringPreferencesKey("library_tracks_v1")

        @Volatile
        private var instance: LibraryRepository? = null

        fun get(context: Context): LibraryRepository =
            instance ?: synchronized(this) {
                instance ?: LibraryRepository(context.applicationContext).also { instance = it }
            }
    }

    // ---- MediaStore query -------------------------------------------------

    private fun queryDeviceMusic(): List<Track> {
        val projection = arrayOf(
            MediaStore.Audio.Media._ID,
            MediaStore.Audio.Media.TITLE,
            MediaStore.Audio.Media.ARTIST,
            MediaStore.Audio.Media.ALBUM,
            MediaStore.Audio.Media.YEAR,
            MediaStore.Audio.Media.DURATION,
            MediaStore.Audio.Media.TRACK,
            MediaStore.Audio.Media.DATE_ADDED,
            MediaStore.Audio.Media.SIZE,
        )

        val tracks = mutableListOf<Track>()
        runCatching {
            appContext.contentResolver.query(
                MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
                projection,
                "${MediaStore.Audio.Media.IS_MUSIC} != 0",
                null,
                MediaStore.Audio.Media.DEFAULT_SORT_ORDER,
            )
        }.getOrNull()?.use { cursor ->
            while (cursor.moveToNext()) {
                tracks += mediaStoreTrack(cursor)
            }
        }
        return tracks
    }

    private fun mediaStoreTrack(cursor: android.database.Cursor): Track {
        val id = cursor.getLong(cursor.getColumnIndexOrThrow(MediaStore.Audio.Media._ID))
        val title = clean(cursor.getString(cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.TITLE)))
        val artist = clean(cursor.getString(cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.ARTIST)))
        val album = clean(cursor.getString(cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.ALBUM)))
        val year = cursor.getInt(cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.YEAR))
        val durationMs = cursor.getLong(cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.DURATION))
        val trackNumber = cursor.getInt(cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.TRACK))
        val addedAtSecs = cursor.getLong(cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.DATE_ADDED))
        val sizeBytes = cursor.getLong(cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.SIZE))

        val uri = ContentUris.withAppendedId(
            MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, id
        ).toString()

        return Track(
            id = id.toString(),
            title = title,
            // MediaStore reports "<unknown>" sentinels; map them to honest labels.
            artist = artist.ifBlank { TrackDefaults.UNKNOWN_ARTIST },
            album = album.ifBlank { TrackDefaults.UNKNOWN_ALBUM },
            // Genre column is unstable across OEMs — filled from per-file
            // metadata later; "Music" until then.
            genre = "Music",
            year = if (year > 0) year else TrackDefaults.UNKNOWN_YEAR,
            durationSecs = (durationMs / 1000L).toInt(),
            uri = uri,
            trackNumber = trackNumber,
            addedAtSecs = addedAtSecs,
            sizeInBytes = sizeBytes.takeIf { it > 0 },
        )
    }

    private fun clean(value: String?): String = value?.trim()?.takeIf {
        it.isNotEmpty() && it != UNKNOWN_MEDIASTORE_SENTINEL
    } ?: ""
}

private const val UNKNOWN_MEDIASTORE_SENTINEL = "<unknown>"

// ---- Hand-written JSON ---------------------------------------------------

private fun escapeJson(value: String): String {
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

private fun writeTracks(tracks: List<Track>): String {
    val sb = StringBuilder().append('[')
    tracks.forEachIndexed { index, track ->
        if (index > 0) sb.append(',')
        sb.append(writeTrack(track))
    }
    return sb.append(']').toString()
}

private fun writeTrack(track: Track): String = StringBuilder().apply {
    append("{\"id\":\"").append(escapeJson(track.id))
    append("\",\"title\":\"").append(escapeJson(track.title))
    append("\",\"artist\":\"").append(escapeJson(track.artist))
    append("\",\"album\":\"").append(escapeJson(track.album))
    append("\",\"genre\":\"").append(escapeJson(track.genre))
    append("\",\"year\":").append(track.year)
    append(",\"durationSecs\":").append(track.durationSecs)
    append(",\"cover\":[")
    track.cover.forEachIndexed { index, pair ->
        if (index > 0) append(',')
        append('[').append('\"').append(escapeJson(pair.first)).append('\"')
        append(',')
        append('\"').append(escapeJson(pair.second)).append('\"')
        append(']')
    }
    append("]")
    append(",\"uri\":\"").append(escapeJson(track.uri))
    append("\",\"hasArtwork\":").append(track.hasArtwork)
    append(",\"trackNumber\":").append(track.trackNumber)
    append(",\"bitrateKbps\":").append(track.bitrateKbps)
    append(",\"sampleRate\":").append(track.sampleRate)
    append(",\"addedAtSecs\":").append(track.addedAtSecs)
    append(",\"sizeInBytes\":").append(track.sizeInBytes ?: 0L)
    append('}')
}.toString()

private fun parseTracks(json: String): List<Track> {
    val array = runCatching { JSONArray(json) }.getOrNull() ?: return emptyList()
    val tracks = mutableListOf<Track>()
    for (i in 0 until array.length()) {
        val obj = array.optJSONObject(i) ?: continue
        val id = obj.optString("id")
        if (id.isBlank()) continue
        tracks += Track(
            id = id,
            title = obj.optString("title"),
            artist = obj.optString("artist", TrackDefaults.UNKNOWN_ARTIST),
            album = obj.optString("album", TrackDefaults.UNKNOWN_ALBUM),
            genre = obj.optString("genre", "Music"),
            year = obj.optInt("year", TrackDefaults.UNKNOWN_YEAR),
            durationSecs = obj.optInt("durationSecs", 0),
            cover = parseCover(obj.optJSONArray("cover")),
            uri = obj.optString("uri"),
            hasArtwork = obj.optBoolean("hasArtwork", false),
            trackNumber = obj.optInt("trackNumber", 0),
            bitrateKbps = obj.optInt("bitrateKbps", 0),
            sampleRate = obj.optInt("sampleRate", 0),
            addedAtSecs = obj.optLong("addedAtSecs", 0L),
            sizeInBytes = obj.optLong("sizeInBytes", 0L).takeIf { it > 0 },
        )
    }
    return tracks
}

private fun parseCover(array: JSONArray?): List<Pair<String, String>> {
    if (array == null) return TrackDefaults.FALLBACK_GRADIENT
    val cover = mutableListOf<Pair<String, String>>()
    for (i in 0 until array.length()) {
        val pair = array.optJSONArray(i) ?: continue
        val start = pair.optString(0)
        val end = pair.optString(1)
        if (start.isNotBlank() && end.isNotBlank()) cover += start to end
    }
    return cover.ifEmpty { TrackDefaults.FALLBACK_GRADIENT }
}
