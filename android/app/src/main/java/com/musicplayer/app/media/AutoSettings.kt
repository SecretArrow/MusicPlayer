package com.musicplayer.app.media

import android.content.Context
import androidx.compose.runtime.mutableStateOf
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.preferencesDataStore
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.flow.first

/**
 * Android Auto preferences — everything the user can tune about the car
 * integration on the Settings > Android Auto screen.
 *
 *  [enabled]        — master switch: off hides the browse tree and voice
 *                     search results from car head units (the phone app and
 *                     its media notification are unaffected).
 *  [showAlbums] … [showPlaylists] — which folders appear at the root of the
 *                     car's browse screen.
 *  [contentStyle]   — list/grid hint sent to the head unit for both browsable
 *                     folders and playable tracks.
 *  [voiceSearch]    — whether "play <query>" voice searches match this
 *                     library's tracks.
 */
data class AutoSettings(
    val enabled: Boolean = true,
    val showAlbums: Boolean = true,
    val showArtists: Boolean = true,
    val showGenres: Boolean = true,
    val showTracks: Boolean = true,
    val showPlaylists: Boolean = true,
    val contentStyle: AutoContentStyle = AutoContentStyle.DEFAULT,
    val voiceSearch: Boolean = true,
)

/**
 * Content layout hint for Android Auto. DEFAULT lets the head unit decide;
 * LIST and GRID are sent as content-style extras on every browsable and
 * playable item (some head units ignore them — that is expected).
 */
enum class AutoContentStyle(val label: String) {
    DEFAULT("Head unit default"),
    LIST("List"),
    GRID("Grid"),
}

/** Parses a persisted content-style key; unknown values fall back to DEFAULT. */
fun autoContentStyleByKey(key: String?): AutoContentStyle =
    AutoContentStyle.entries.firstOrNull { it.name == key } ?: AutoContentStyle.DEFAULT

/**
 * Platform content-style extras contract (frozen public API, originally
 * `android.support.v4.media.utils.MediaConstants`). Media3 forwards
 * `MediaMetadata.extras` to Android Auto, which uses these keys to decide
 * list vs grid layouts. Declared locally so the app does not depend on
 * Media3's unstable `MediaConstants` surface.
 */
object AutoContentStyleExtras {
    const val KEY_BROWSABLE = "android.media.browse.CONTENT_STYLE_BROWSABLE_HINT"
    const val KEY_PLAYABLE = "android.media.browse.CONTENT_STYLE_PLAYABLE_HINT"
    const val HINT_LIST = 1
    const val HINT_GRID = 2

    /** The hint value to write for a given [AutoContentStyle] (or null for DEFAULT). */
    fun hintFor(style: AutoContentStyle): Int? = when (style) {
        AutoContentStyle.DEFAULT -> null
        AutoContentStyle.LIST -> HINT_LIST
        AutoContentStyle.GRID -> HINT_GRID
    }
}

private val Context.autoPrefs by preferencesDataStore(name = "player_auto_prefs")

/**
 * Holder for the Android Auto preferences — same pattern as
 * [com.musicplayer.app.ui.theme.AmbientManager]: an object with Compose
 * snapshot state so any process-side reader sees live changes. Two entry
 * points keep it initialized:
 *
 *  - the UI path: [com.musicplayer.app.viewmodel.PlayerViewModel] loads the
 *    persisted values in its restore pass and writes changes back through
 *    [persist];
 *  - the Android Auto path: [MusicPlayerMediaService.onCreate] loads the
 *    values synchronously, because Auto can start the service directly with
 *    no Activity/ViewModel in the process at all.
 */
object AutoSettingsManager {

    private val state = mutableStateOf(AutoSettings())

    /** Currently active Android Auto settings. */
    val current: AutoSettings
        get() = state.value

    fun set(settings: AutoSettings) {
        state.value = settings
    }

    /** Reads the persisted settings once and applies them to [current]. */
    suspend fun load(context: Context) {
        val prefs = context.autoPrefs.data.first()
        state.value = AutoSettings(
            enabled = prefs[KEY_ENABLED] ?: true,
            showAlbums = prefs[KEY_ALBUMS] ?: true,
            showArtists = prefs[KEY_ARTISTS] ?: true,
            showGenres = prefs[KEY_GENRES] ?: true,
            showTracks = prefs[KEY_TRACKS] ?: true,
            showPlaylists = prefs[KEY_PLAYLISTS] ?: true,
            contentStyle = autoContentStyleByKey(prefs[KEY_CONTENT_STYLE]),
            voiceSearch = prefs[KEY_VOICE_SEARCH] ?: true,
        )
    }

    /** Persists [settings] (the caller also updates [current] via [set]). */
    suspend fun persist(context: Context, settings: AutoSettings) {
        context.autoPrefs.edit { prefs ->
            prefs[KEY_ENABLED] = settings.enabled
            prefs[KEY_ALBUMS] = settings.showAlbums
            prefs[KEY_ARTISTS] = settings.showArtists
            prefs[KEY_GENRES] = settings.showGenres
            prefs[KEY_TRACKS] = settings.showTracks
            prefs[KEY_PLAYLISTS] = settings.showPlaylists
            prefs[KEY_CONTENT_STYLE] = settings.contentStyle.name
            prefs[KEY_VOICE_SEARCH] = settings.voiceSearch
        }
    }

    private val KEY_ENABLED = booleanPreferencesKey("auto_enabled")
    private val KEY_ALBUMS = booleanPreferencesKey("auto_show_albums")
    private val KEY_ARTISTS = booleanPreferencesKey("auto_show_artists")
    private val KEY_GENRES = booleanPreferencesKey("auto_show_genres")
    private val KEY_TRACKS = booleanPreferencesKey("auto_show_tracks")
    private val KEY_PLAYLISTS = booleanPreferencesKey("auto_show_playlists")
    private val KEY_CONTENT_STYLE = stringPreferencesKey("auto_content_style")
    private val KEY_VOICE_SEARCH = booleanPreferencesKey("auto_voice_search")
}
