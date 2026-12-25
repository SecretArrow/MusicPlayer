package com.musicplayer.app.data

import android.content.Context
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
 * Privacy-first user library: the ONLY source of tracks is the user's own
 * SAF imports (folders chosen with ACTION_OPEN_DOCUMENT_TREE and individual
 * audio documents). Nothing is ever scanned from the device — MediaStore is
 * deliberately not queried, so audio the user never added can never appear
 * in (or be played from) the library.
 *
 * Three persisted stores live in the `library_prefs` DataStore:
 *  - the imported track list (JSON, hand-written like Persistence.kt);
 *  - the whitelist of imported folder tree URIs;
 *  - the whitelist of imported single-file document URIs.
 * The URI whitelists let PlayerViewModel re-walk exactly these sources on
 * launch (and on rescan) so the library mirrors the user's own folders.
 */
class LibraryRepository(private val context: Context) {

    private val appContext: Context get() = context.applicationContext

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

    // ---- Import-source whitelist -----------------------------------------

    /** Persisted folder tree URIs (the user's imported folders). */
    suspend fun readImportFolders(): List<String> =
        appContext.libraryStore.data.first()[KEY_IMPORT_FOLDERS]?.let(::parseStringList)
            ?: emptyList()

    suspend fun saveImportFolders(uris: List<String>) {
        appContext.libraryStore.edit { prefs ->
            prefs[KEY_IMPORT_FOLDERS] = writeStringList(uris)
        }
    }

    /** Persisted single-file document URIs (the user's imported files). */
    suspend fun readImportFiles(): List<String> =
        appContext.libraryStore.data.first()[KEY_IMPORT_FILES]?.let(::parseStringList)
            ?: emptyList()

    suspend fun saveImportFiles(uris: List<String>) {
        appContext.libraryStore.edit { prefs ->
            prefs[KEY_IMPORT_FILES] = writeStringList(uris)
        }
    }

    companion object {
        private val KEY_LIBRARY_TRACKS = stringPreferencesKey("library_tracks_v1")
        private val KEY_IMPORT_FOLDERS = stringPreferencesKey("import_folders_v1")
        private val KEY_IMPORT_FILES = stringPreferencesKey("import_files_v1")

        @Volatile
        private var instance: LibraryRepository? = null

        fun get(context: Context): LibraryRepository =
            instance ?: synchronized(this) {
                instance ?: LibraryRepository(context.applicationContext).also { instance = it }
            }
    }
}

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

// ---- URI list (de)serialization ------------------------------------------

/** JSON string array -> List<String>. */
private fun parseStringList(json: String): List<String> =
    runCatching {
        val array = JSONArray(json)
        (0 until array.length()).mapNotNull { idx -> array.optString(idx).takeIf { it.isNotEmpty() } }
    }.getOrDefault(emptyList())

/** List<String> -> JSON string array. */
private fun writeStringList(values: List<String>): String =
    JSONArray().apply { values.forEach { put(it) } }.toString()
