package com.musicplayer.app.viewmodel

import android.app.Application
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.OpenableColumns
import android.util.Log
import androidx.core.content.ContextCompat
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.google.common.util.concurrent.ListenableFuture
import com.musicplayer.app.data.EqPresets
import com.musicplayer.app.data.EqSettings
import com.musicplayer.app.data.LibraryRepository
import com.musicplayer.app.data.Persistence
import com.musicplayer.app.data.Playlist
import com.musicplayer.app.data.PlaylistRepository
import com.musicplayer.app.data.Track
import com.musicplayer.app.media.AutoSettings
import com.musicplayer.app.media.AutoSettingsManager
import com.musicplayer.app.media.MusicPlayerMediaService
import com.musicplayer.app.media.NativeEngine
import com.musicplayer.app.media.NativeEqMapper
import com.musicplayer.app.media.SharedLibraryState
import com.musicplayer.app.ui.theme.AmbientManager
import com.musicplayer.app.ui.theme.AmbientStyle
import com.musicplayer.app.ui.theme.GlassManager
import com.musicplayer.app.ui.theme.GlassStrength
import com.musicplayer.app.ui.theme.ThemeManager
import com.musicplayer.app.ui.theme.ambientStyleByKey
import com.musicplayer.app.ui.theme.glassStrengthByKey
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Repeat modes: "off" | "all" | "one" (one value per user-facing repeat button state). */
enum class RepeatMode { OFF, ALL, ONE }

/** Queue snapshot: ordered track ids + the index of the currently playing item. */
data class QueueState(
    val ids: List<String> = emptyList(),
    val currentIndex: Int = -1,
) {
    val currentId: String? get() = ids.getOrNull(currentIndex)
    val isEmpty: Boolean get() = ids.isEmpty()
}

/**
 * Process-wide bus carrying the current equalizer snapshot from
 * [PlayerViewModel] to [com.musicplayer.app.media.MusicPlayerMediaService].
 *
 * The ViewModel only owns a [MediaController] — it never sees the service's
 * ExoPlayer instance — so it cannot attach a [com.musicplayer.app.media.RealEqEffect]
 * itself. Instead it publishes every EQ change here; the media service collects
 * `EqBus.current` and applies it to its own RealEqEffect (which is attached to
 * the service-side ExoPlayer). This keeps a single source of truth for EQ
 * state while leaving the audio-side wiring to the service.
 */
object EqBus {
    val current: MutableStateFlow<EqSettings?> = MutableStateFlow(null)
}

/**
 * Crossfade on/off flag published to the media service, which owns the audio
 * path. The VM only stores the preference; the actual fade is performed by
 * [com.musicplayer.app.media.CrossfadeEngine] on the service's players, so
 * the preference genuinely changes the audio, not just app state.
 */
object CrossfadeBus {
    val enabled: MutableStateFlow<Boolean> = MutableStateFlow(false)
}

/**
 * Playback preferences (volume / speed / crossfade / audio quality) persisted
 * in a dedicated DataStore owned by this file, so no other file has to change
 * to support them. Theme, EQ, likes, history and last-played remain in
 * [Persistence] (the main "musicplayer_prefs" store).
 */
/** A user-imported (whitelisted) folder shown in Library settings. */
data class ImportFolderRef(val uriKey: String, val label: String)

/** Phase of an import/refresh operation — drives the progress card UI. */
enum class ImportPhase { WORKING, NOTICE }

/**
 * Live status of a library import or refresh, surfaced by the progress card
 * on Home and Library. `total == 0` while sources are still being enumerated
 * (bar runs indeterminate); once known, `processed` counts files whose
 * metadata has been read and `currentFile` names the one being read now.
 */
data class ImportProgress(
    val phase: ImportPhase,
    val label: String,
    val processed: Int = 0,
    val total: Int = 0,
    val currentFile: String? = null,
)

private data class PlaybackPrefs(
    val volume: Float = 0.8f,
    val playbackSpeed: Float = 1f,
    val crossfade: Boolean = false,
    val audioQuality: String = "high",
    val ambientStyle: String = "OFF",
    val glassStrength: String = "SUBTLE",
)

private val Context.playbackPrefs by preferencesDataStore(name = "player_playback_prefs")

private object PlaybackPrefsStore {
    private val KEY_VOLUME = floatPreferencesKey("volume")
    private val KEY_SPEED = floatPreferencesKey("playback_speed")
    private val KEY_CROSSFADE = booleanPreferencesKey("crossfade_enabled")
    private val KEY_QUALITY = stringPreferencesKey("audio_quality")
    private val KEY_AMBIENT = stringPreferencesKey("ambient_style")
    private val KEY_GLASS = stringPreferencesKey("glass_strength")

    suspend fun read(context: Context): PlaybackPrefs {
        val prefs = context.playbackPrefs.data.first()
        return PlaybackPrefs(
            volume = (prefs[KEY_VOLUME] ?: 0.8f).coerceIn(0f, 1f),
            playbackSpeed = (prefs[KEY_SPEED] ?: 1f).coerceIn(0.5f, 2f),
            crossfade = prefs[KEY_CROSSFADE] ?: false,
            audioQuality = prefs[KEY_QUALITY] ?: "high",
            ambientStyle = prefs[KEY_AMBIENT] ?: "OFF",
            glassStrength = prefs[KEY_GLASS] ?: "SUBTLE",
        )
    }

    suspend fun saveVolume(context: Context, volume: Float) {
        context.playbackPrefs.edit { it[KEY_VOLUME] = volume }
    }

    suspend fun savePlaybackSpeed(context: Context, speed: Float) {
        context.playbackPrefs.edit { it[KEY_SPEED] = speed }
    }

    suspend fun saveCrossfade(context: Context, enabled: Boolean) {
        context.playbackPrefs.edit { it[KEY_CROSSFADE] = enabled }
    }

    suspend fun saveAudioQuality(context: Context, quality: String) {
        context.playbackPrefs.edit { it[KEY_QUALITY] = quality }
    }

    suspend fun saveAmbientStyle(context: Context, style: String) {
        context.playbackPrefs.edit { it[KEY_AMBIENT] = style }
    }

    suspend fun saveGlassStrength(context: Context, strength: String) {
        context.playbackPrefs.edit { it[KEY_GLASS] = strength }
    }
}

/** Default gradient pair for tracks imported through SAF (no known artwork). */
private val DEFAULT_TRACK_COVER = listOf("#7C3AED" to "#DB2777")

/** File extensions treated as audio when the provider gives no "audio/something" mime type. */
private val AUDIO_EXTENSIONS = setOf(
    "mp3", "m4a", "flac", "ogg", "oga", "wav", "aac", "opus", "wma", "aiff", "mid", "midi",
)

/**
 * Single source of truth for app state — playback, library, playlists,
 * permissions and user preferences.
 *
 * Playback is driven by [MusicPlayerMediaService] through a Media3
 * [MediaController]; every action is forwarded to the controller when it is
 * connected. The library is real device content: tracks come either from the
 * persisted DataStore library ([LibraryRepository.readLibrary]) or from live
 * MediaStore scans / SAF imports, and playback uses each track's real
 * content [Track.uri]. All state is exposed as [StateFlow]s consumed via
 * `collectAsState()`.
 */
class PlayerViewModel(application: Application) : AndroidViewModel(application) {

    private val appContext = application.applicationContext

    // ---------------------------------------------------------------- state

    private val _queue = MutableStateFlow(QueueState())
    val queue: StateFlow<QueueState> = _queue.asStateFlow()

    private val _isPlaying = MutableStateFlow(false)
    val isPlaying: StateFlow<Boolean> = _isPlaying.asStateFlow()

    private val _position = MutableStateFlow(0f) // seconds
    val position: StateFlow<Float> = _position.asStateFlow()

    private val _duration = MutableStateFlow(0f) // seconds
    val duration: StateFlow<Float> = _duration.asStateFlow()

    private val _shuffle = MutableStateFlow(false)
    val shuffle: StateFlow<Boolean> = _shuffle.asStateFlow()

    private val _repeat = MutableStateFlow(RepeatMode.OFF)
    val repeat: StateFlow<RepeatMode> = _repeat.asStateFlow()

    private val _volume = MutableStateFlow(0.8f)
    val volume: StateFlow<Float> = _volume.asStateFlow()

    private val _playbackSpeed = MutableStateFlow(1f)
    val playbackSpeed: StateFlow<Float> = _playbackSpeed.asStateFlow()

    private val _eq = MutableStateFlow(EqSettings())
    val eq: StateFlow<EqSettings> = _eq.asStateFlow()

    private val _crossfade = MutableStateFlow(false)
    val crossfade: StateFlow<Boolean> = _crossfade.asStateFlow()

    private val _audioQuality = MutableStateFlow(QUALITY_HIGH)
    val audioQuality: StateFlow<String> = _audioQuality.asStateFlow()

    /** Ambient background style key (see AmbientManager); OFF = disabled. */
    private val _ambientStyle = MutableStateFlow(AmbientStyle.OFF.name)
    val ambientStyle: StateFlow<String> = _ambientStyle.asStateFlow()

    /** Glass panel strength key (see GlassManager); OFF = flat opaque panels. */
    private val _glassStrength = MutableStateFlow(GlassStrength.SUBTLE.name)
    val glassStrength: StateFlow<String> = _glassStrength.asStateFlow()

    /** Android Auto settings (see AutoSettingsManager) — car browse tree shape. */
    private val _autoSettings = MutableStateFlow(AutoSettings())
    val autoSettings: StateFlow<AutoSettings> = _autoSettings.asStateFlow()

    /** One whitelisted import folder: persisted URI key + display label. */
    private val _importFolders = MutableStateFlow<List<ImportFolderRef>>(emptyList())
    val importFolders: StateFlow<List<ImportFolderRef>> = _importFolders.asStateFlow()

    private val _likedIds = MutableStateFlow<Set<String>>(emptySet())
    val likedIds: StateFlow<Set<String>> = _likedIds.asStateFlow()

    private val _playCounts = MutableStateFlow<Map<String, Int>>(emptyMap())
    val playCounts: StateFlow<Map<String, Int>> = _playCounts.asStateFlow()

    private val _recentPlayed = MutableStateFlow<List<String>>(emptyList())
    val recentPlayed: StateFlow<List<String>> = _recentPlayed.asStateFlow()

    private val _controllerConnected = MutableStateFlow(false)
    val controllerConnected: StateFlow<Boolean> = _controllerConnected.asStateFlow()

    // -------------------------------------------------- real library state

    /** The real track library (persisted + scanned/imported device content). */
    private val _library = MutableStateFlow<List<Track>>(emptyList())
    val library: StateFlow<List<Track>> = _library.asStateFlow()

    private val _playlists = MutableStateFlow<List<Playlist>>(emptyList())
    val playlists: StateFlow<List<Playlist>> = _playlists.asStateFlow()

    /** Human-readable scan status; null when no scan/import is in flight. */
    private val _scanProgress = MutableStateFlow<ImportProgress?>(null)
    val scanProgress: StateFlow<ImportProgress?> = _scanProgress.asStateFlow()

    /** Publishes a structured progress snapshot for the progress card. */
    private fun setImportProgress(
        label: String,
        processed: Int = 0,
        total: Int = 0,
        currentFile: String? = null,
        phase: ImportPhase = ImportPhase.WORKING,
    ) {
        _scanProgress.value = ImportProgress(phase, label, processed, total, currentFile)
    }

    /** True while the audio-read permission has not been granted. */

    /** Track resolved for the current queue position (or null when queue is empty). */
    val currentTrack: StateFlow<Track?> = combine(_queue, _library) { state, lib ->
        state.currentId?.let { id -> lib.firstOrNull { it.id == id } }
    }.stateIn(viewModelScope, SharingStarted.Eagerly, null)

    val currentTrackId: StateFlow<String?> = _queue
        .map { it.currentId }
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    /** Resolves a track from the current library (used by screens and playback). */
    fun trackById(id: String): Track? = _library.value.firstOrNull { it.id == id }

    // ------------------------------------------------------------ media link

    private var mediaController: MediaController? = null
    private var controllerFuture: ListenableFuture<MediaController>? = null
    private var pendingStartPositionMs: Long = 0L
    private var scanJob: Job? = null

    private val controllerListener = object : MediaController.Listener,
        Player.Listener {
        override fun onDisconnected(controller: MediaController) {
            // The service died (system kill, or the session was torn down).
            // Drop the stale controller and rebind: previously
            // _controllerConnected stayed true forever and every transport
            // control silently no-oped on the dead controller.
            Log.w(TAG, "MediaController disconnected — rebinding to the media service")
            _controllerConnected.value = false
            if (mediaController === controller) {
                mediaController = null
                viewModelScope.launch { reconnectController() }
            }
        }

        override fun onIsPlayingChanged(isPlaying: Boolean) {
            _isPlaying.value = isPlaying
        }

        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
            val id = mediaItem?.mediaId ?: return
            val state = _queue.value
            val index = state.ids.indexOf(id)
            if (index >= 0 && index != state.currentIndex) {
                _queue.value = state.copy(currentIndex = index)
            }
            _position.value = 0f
            // Record a play for every transition except playlist reshuffles.
            if (reason != Player.MEDIA_ITEM_TRANSITION_REASON_PLAYLIST_CHANGED) {
                recordPlay(id)
            }
        }

        override fun onPlaybackStateChanged(playbackState: Int) {
            if (playbackState == Player.STATE_READY) {
                // Prefer the real duration reported by the decoder once ready.
                mediaController?.duration?.takeIf { it > 0 }?.let {
                    _duration.value = it / 1000f
                }
            }
        }

        override fun onShuffleModeEnabledChanged(enabled: Boolean) {
            _shuffle.value = enabled
        }

        override fun onRepeatModeChanged(repeatMode: Int) {
            _repeat.value = when (repeatMode) {
                Player.REPEAT_MODE_ALL -> RepeatMode.ALL
                Player.REPEAT_MODE_ONE -> RepeatMode.ONE
                else -> RepeatMode.OFF
            }
        }
    }

    init {
        // Load the Rust audio-core cdylib. ExoPlayer remains the transport; EQ
        // and volume changes are mirrored to the Rust engine so the biquad
        // math matches desktop, and EQ is additionally published on EqBus for
        // the media service's RealEqEffect.
        NativeEngine.ensureInitialised()
        viewModelScope.launch {
            restorePersistedState()
            // The persisted library is the source of truth: it was saved on
            // every import/rescan, so restoring it from disk is instant and
            // the app opens WITHOUT re-walking the SAF sources (that refresh
            // was disruptive on every launch). Re-walk only on explicit user
            // action — the refresh button (Library/Settings) or removing a
            // folder — via [rescanImported].
            refreshImportFolderRefs()
            connectController()
        }
        viewModelScope.launch { positionPoller() }
    }

    /**
     * Streams position/duration from the connected controller and persists the
     * playback position every ~5 seconds. Without a controller nothing is
     * reported — there is no local clock fallback.
     */
    private suspend fun positionPoller() {
        var tick = 0
        while (true) {
            val controller = mediaController
            if (controller != null) {
                _position.value = controller.currentPosition / 1000f
                val d = controller.duration
                if (d > 0) _duration.value = d / 1000f
                tick++
                if (tick % 20 == 0) {
                    currentTrack.value?.let {
                        Persistence.saveLastPlayed(appContext, it.id, _position.value)
                    }
                }
            }
            delay(250)
        }
    }

    private fun connectController() {
        try {
            val token = SessionToken(
                appContext,
                ComponentName(appContext, MusicPlayerMediaService::class.java),
            )
            val future = MediaController.Builder(appContext, token).buildAsync()
            controllerFuture = future
            future.addListener({
                try {
                    val controller = future.get()
                    controller.addListener(controllerListener)
                    mediaController = controller
                    _controllerConnected.value = true
                    // Mirror the restored queue + resume position into the session.
                    syncQueueToController(pendingStartPositionMs)
                    // Apply the persisted volume/speed to the real session.
                    controller.volume = _volume.value
                    controller.setPlaybackSpeed(_playbackSpeed.value)
                } catch (t: Throwable) {
                    Log.w(TAG, "MediaController connection failed — playback controls unavailable", t)
                }
            }, ContextCompat.getMainExecutor(appContext))
        } catch (t: Throwable) {
            Log.w(TAG, "Unable to create session token", t)
        }
    }

    /**
     * Rebuilds the controller after a service death. The controller's
     * [MediaController.Listener.onDisconnected] fires, the stale instance is
     * dropped and this re-creates the session token: the service restarts on
     * demand (it is a started foreground service while playing), the queue
     * is re-synced from the ViewModel's local state and playback can resume.
     */
    private fun reconnectController() {
        if (mediaController != null) return
        connectController()
    }

    private fun syncQueueToController(startPositionMs: Long = 0L) {
        val controller = mediaController ?: return
        val state = _queue.value
        if (state.ids.isEmpty() || state.currentIndex < 0) return
        controller.setMediaItems(
            state.ids.map(::mediaItemFor),
            state.currentIndex.coerceIn(0, state.ids.size - 1),
            startPositionMs,
        )
    }

    /**
     * Builds a [MediaItem] from a real library track. The URI is the track's
     * actual content URI (MediaStore or SAF document) so ExoPlayer streams the
     * real audio; MediaMetadata carries title/artist/album/genre for the
     * notification and Android Auto display.
     */
    private fun mediaItemFor(trackId: String): MediaItem {
        val track = trackById(trackId)
        val metadata = MediaMetadata.Builder()
            .setTitle(track?.title ?: trackId)
            .setArtist(track?.artist)
            .setAlbumTitle(track?.album)
            .setGenre(track?.genre)
            .build()
        return MediaItem.Builder()
            .setMediaId(trackId)
            .setUri(track?.uri)
            .setMediaMetadata(metadata)
            .build()
    }

    // ------------------------------------------------------------- actions

    /**
     * Starts a track. [queueIds] defines the queue; when omitted the full
     * library is used. Requires the media controller to be connected; until
     * then the call only updates local state.
     */
    fun playTrack(trackId: String, queueIds: List<String>? = null) {
        val ids = queueIds ?: _library.value.map { it.id }
        if (ids.isEmpty()) return
        val index = ids.indexOf(trackId).let { if (it >= 0) it else 0 }
        _queue.value = QueueState(ids, index)
        _position.value = 0f
        trackById(trackId)?.durationSecs?.toFloat()?.takeIf { it > 0f }?.let {
            _duration.value = it
        }

        val controller = mediaController
        if (controller != null) {
            controller.setMediaItems(ids.map(::mediaItemFor), index, 0L)
            controller.prepare()
            controller.play()
        }
        recordPlay(trackId)
    }

    fun togglePlayPause() {
        val controller = mediaController ?: return
        if (controller.isPlaying) {
            controller.pause()
        } else {
            // After a stop (e.g. a dismissed notification in older Media3
            // semantics) the player sits in STATE_IDLE and play() alone
            // cannot revive it — prepare() transitions out of IDLE first.
            if (controller.playbackState == Player.STATE_IDLE &&
                controller.mediaItemCount > 0
            ) {
                controller.prepare()
            }
            controller.play()
        }
    }

    fun next() {
        val state = _queue.value
        if (state.ids.isEmpty()) return
        if (_repeat.value == RepeatMode.ONE) {
            seekToIndex(state.currentIndex, restart = true)
            return
        }
        var index = state.currentIndex + 1
        if (index >= state.ids.size) {
            if (_repeat.value == RepeatMode.ALL) {
                index = 0
            } else {
                stopAtEnd()
                return
            }
        }
        seekToIndex(index)
    }

    fun prev() {
        val state = _queue.value
        if (state.ids.isEmpty()) return
        if (_position.value > RESTART_THRESHOLD_SEC) {
            seek(0f)
            return
        }
        var index = state.currentIndex - 1
        if (index < 0) index = state.ids.size - 1
        seekToIndex(index)
    }

    private fun stopAtEnd() {
        val controller = mediaController
        _position.value = 0f
        if (controller != null) {
            controller.pause()
            controller.seekTo(0L)
        } else {
            _isPlaying.value = false
        }
    }

    private fun seekToIndex(index: Int, restart: Boolean = false) {
        val state = _queue.value
        if (state.ids.isEmpty()) return
        val clamped = index.coerceIn(0, state.ids.size - 1)
        _queue.value = state.copy(currentIndex = clamped)
        _position.value = 0f
        trackById(state.ids[clamped])?.durationSecs?.toFloat()?.takeIf { it > 0f }?.let {
            _duration.value = it
        }

        val controller = mediaController
        if (controller != null) {
            controller.seekTo(clamped, 0L)
            if (controller.playbackState == Player.STATE_IDLE && controller.mediaItemCount > 0) {
                controller.prepare()
            }
            if (restart || !controller.isPlaying) controller.play()
        }
    }

    fun seek(seconds: Float) {
        val clamped = seconds.coerceAtLeast(0f)
        _position.value = clamped
        mediaController?.seekTo((clamped * 1000).toLong())
    }

    fun setShuffle(enabled: Boolean) {
        _shuffle.value = enabled
        mediaController?.shuffleModeEnabled = enabled
    }

    fun toggleShuffle() = setShuffle(!_shuffle.value)

    fun setRepeat(mode: RepeatMode) {
        _repeat.value = mode
        mediaController?.repeatMode = when (mode) {
            RepeatMode.OFF -> Player.REPEAT_MODE_OFF
            RepeatMode.ALL -> Player.REPEAT_MODE_ALL
            RepeatMode.ONE -> Player.REPEAT_MODE_ONE
        }
    }

    /** off → all → one → off. */
    fun cycleRepeat() {
        setRepeat(
            when (_repeat.value) {
                RepeatMode.OFF -> RepeatMode.ALL
                RepeatMode.ALL -> RepeatMode.ONE
                RepeatMode.ONE -> RepeatMode.OFF
            },
        )
    }

    fun setVolume(value: Float) {
        val clamped = value.coerceIn(0f, 1f)
        _volume.value = clamped
        mediaController?.volume = clamped
        // Mirror to the Rust engine so the EQ chain's pre-amp scales accordingly.
        NativeEngine.player()?.setVolume(clamped)
        viewModelScope.launch { PlaybackPrefsStore.saveVolume(appContext, clamped) }
    }

    fun setPlaybackSpeed(rate: Float) {
        val clamped = rate.coerceIn(0.5f, 2f)
        _playbackSpeed.value = clamped
        mediaController?.setPlaybackSpeed(clamped)
        viewModelScope.launch { PlaybackPrefsStore.savePlaybackSpeed(appContext, clamped) }
    }

    /**
     * Enables/disables real audio crossfade. The preference is persisted AND
     * published on [CrossfadeBus] — the media service's [CrossfadeEngine]
     * collects it and performs an actual fade-out/fade-in between the last
     * seconds of a track and the first seconds of the next one, using a
     * second ExoPlayer instance.
     */
    fun setCrossfade(enabled: Boolean) {
        _crossfade.value = enabled
        CrossfadeBus.enabled.value = enabled
        viewModelScope.launch { PlaybackPrefsStore.saveCrossfade(appContext, enabled) }
    }

    /**
     * Audio quality is persisted as a preference. All local files are decoded
     * from their native format — there is no separate lower-quality decode
     * pipeline to switch to, so this is a stored choice, not a runtime switch.
     */
    fun setAudioQuality(quality: String) {
        if (quality !in QUALITIES) return
        _audioQuality.value = quality
        viewModelScope.launch { PlaybackPrefsStore.saveAudioQuality(appContext, quality) }
    }

    /**
     * Switches the ambient background style (OFF disables it). Applies to
     * [AmbientManager] immediately — same pattern as [selectTheme] — and
     * persists the key so the choice survives restarts.
     */
    fun setAmbientStyle(style: AmbientStyle) {
        _ambientStyle.value = style.name
        AmbientManager.set(style)
        viewModelScope.launch { PlaybackPrefsStore.saveAmbientStyle(appContext, style.name) }
    }

    /**
     * Switches the glass panel strength (OFF disables it). Applies to
     * [GlassManager] immediately — same pattern as [setAmbientStyle] — and
     * persists the key so the choice survives restarts.
     */
    fun setGlassStrength(strength: GlassStrength) {
        _glassStrength.value = strength.name
        GlassManager.set(strength)
        viewModelScope.launch { PlaybackPrefsStore.saveGlassStrength(appContext, strength.name) }
    }

    /**
     * Applies new Android Auto settings: updates the state flow for the
     * Settings UI, the [AutoSettingsManager] the media service reads live,
     * and the persisted store so the choice survives restarts (and is
     * already loaded when Auto cold-starts the service).
     */
    fun setAutoSettings(settings: AutoSettings) {
        _autoSettings.value = settings
        AutoSettingsManager.set(settings)
        viewModelScope.launch { AutoSettingsManager.persist(appContext, settings) }
    }

    // ---------------------------------------------------------- equalizer

    fun setEqEnabled(enabled: Boolean) {
        _eq.value = _eq.value.copy(enabled = enabled)
        pushEqToNative()
        persistEq()
    }

    fun toggleEq() = setEqEnabled(!_eq.value.enabled)

    fun setEqBand(index: Int, value: Int) {
        val current = _eq.value
        if (index !in current.bands.indices) return
        val bands = current.bands.toMutableList().also {
            it[index] = value.coerceIn(EqPresets.MIN_DB, EqPresets.MAX_DB)
        }
        _eq.value = current.copy(bands = bands, preset = "custom")
        pushEqToNative()
        persistEq()
    }

    fun applyEqPreset(preset: String) {
        val bands = EqPresets.PRESETS[preset] ?: return
        _eq.value = _eq.value.copy(preset = preset, bands = bands)
        pushEqToNative()
        persistEq()
    }

    /** Convenience used by the settings UI: picking a preset implies EQ on. */
    fun applyEqPresetAndEnable(preset: String) {
        applyEqPreset(preset)
        if (!_eq.value.enabled) setEqEnabled(true)
    }

    /**
     * Publishes the EQ snapshot on two real paths:
     * 1. [EqBus] — the media service collects it and applies it to its
     *    RealEqEffect, which is attached to the service's ExoPlayer (the VM
     *    only holds a MediaController and cannot attach the effect itself).
     * 2. The Rust audio-core engine — the desktop-parity/debug path, so the
     *    same biquad math runs when the Rust engine is active.
     */
    private fun pushEqToNative() {
        EqBus.current.value = _eq.value
        val player = NativeEngine.player() ?: return
        val rustEq = NativeEqMapper.toRust(_eq.value)
        runCatching { player.setEq(rustEq) }
            .onFailure { Log.w(TAG, "Rust setEq failed", it) }
    }

    private fun persistEq() {
        val snapshot = _eq.value
        viewModelScope.launch { Persistence.saveEq(appContext, snapshot) }
    }

    // ------------------------------------------------------ permissions

    /** Permission required to read device audio for this OS version. */
    // ------------------------------------------------------ scan / import

    /**
     * Imports audio from a folder chosen with ACTION_OPEN_DOCUMENT_TREE.
     * The tree is walked manually via [DocumentsContract] (no extra
     * dependency): every document is checked for an audio mime type or a
     * known audio extension, directories are traversed recursively, and each
     * audio file's metadata is read with [MediaMetadataRetriever] before being
     * added to the persisted library.
     */
    fun importFromFolder(uri: Uri) {
        viewModelScope.launch {
            setImportProgress("Importing folder…")
            try {
                val repo = LibraryRepository.get(appContext)
                // Whitelist the folder so future launches/rescans re-walk
                // exactly this source (and nothing else).
                val folders = repo.readImportFolders()
                val key = uri.toString()
                if (key !in folders) {
                    repo.saveImportFolders(folders + key)
                }
                refreshImportFolderRefs()
                val imported = withContext(Dispatchers.IO) { importTree(uri) }
                mergeImported(imported)
            } catch (t: Throwable) {
                Log.w(TAG, "Folder import failed", t)
                _scanProgress.value = null
            }
        }
    }

    /** Imports explicit audio documents chosen with ACTION_OPEN_DOCUMENT. */
    fun importFiles(uris: List<Uri>) {
        if (uris.isEmpty()) return
        viewModelScope.launch {
            setImportProgress("Importing files…")
            try {
                val repo = LibraryRepository.get(appContext)
                val files = repo.readImportFiles().toMutableList()
                uris.forEach { uri ->
                    // Whitelist each picked document so rescans re-verify and
                    // rebuild its metadata.
                    val key = uri.toString()
                    if (key !in files) files += key
                }
                repo.saveImportFiles(files)
                val imported = withContext(Dispatchers.IO) {
                    val total = uris.size
                    val tracks = mutableListOf<Track>()
                    uris.forEachIndexed { index, uri ->
                        val name = queryDisplayName(uri)
                        val mime = appContext.contentResolver.getType(uri)
                        if (isAudioDocument(name, mime)) tracks.add(buildTrackFromUri(uri, name))
                        setImportProgress("Importing files…", index + 1, total, name)
                    }
                    tracks
                }
                mergeImported(imported)
            } catch (t: Throwable) {
                Log.w(TAG, "File import failed", t)
                _scanProgress.value = null
            }
        }
    }

    /**
     * Rebuilds the library from the import whitelist ONLY (persisted folders
     * + files). This is the privacy contract: the device is never scanned —
     * audio outside the user's chosen sources can never appear in the
     * library. Only runs on explicit user action (the refresh button in
     * Library/Settings, or removing a folder) — startup loads the persisted
     * library from disk instead, so opening the app never re-walks sources.
     * Tracks whose source files disappeared are pruned.
     */
    fun rescanImported() {
        if (scanJob?.isActive == true) return
        scanJob = viewModelScope.launch {
            setImportProgress("Refreshing imported sources…")
            try {
                val tracks = withContext(Dispatchers.IO) { collectWhitelistedTracks() }
                val repo = LibraryRepository.get(appContext)
                withContext(Dispatchers.IO) { repo.saveLibrary(appContext, tracks) }
                _library.value = tracks
                SharedLibraryState.tracks.value = tracks
                SharedLibraryState.initialized.value = true
                _scanProgress.value = null
            } catch (t: Throwable) {
                Log.w(TAG, "Rescan of imported sources failed", t)
                _scanProgress.value = null
            }
        }
    }

    /** Removes a folder from the import whitelist and rebuilds the library. */
    fun removeImportFolder(uriKey: String) {
        viewModelScope.launch {
            try {
                val repo = LibraryRepository.get(appContext)
                repo.saveImportFolders(repo.readImportFolders().filterNot { it == uriKey })
                refreshImportFolderRefs()
                // Release the persistable grant best-effort so the SAF grant
                // table does not accumulate dead entries.
                runCatching {
                    appContext.contentResolver.releasePersistableUriPermission(
                        Uri.parse(uriKey),
                        Intent.FLAG_GRANT_READ_URI_PERMISSION,
                    )
                }
                rescanImported()
            } catch (t: Throwable) {
                Log.w(TAG, "removeImportFolder failed", t)
            }
        }
    }

    /** Reloads the whitelisted-folder list (with friendly labels) for the UI. */
    private suspend fun refreshImportFolderRefs() {
        val repo = LibraryRepository.get(appContext)
        _importFolders.value = withContext(Dispatchers.IO) {
            repo.readImportFolders().map { key ->
                ImportFolderRef(
                    uriKey = key,
                    label = runCatching { treeDisplayName(Uri.parse(key)) }
                        .getOrDefault(key.substringAfterLast(':', key)),
                )
            }
        }
    }

    /** Display name of the root document of a SAF tree (folder label). */
    private fun treeDisplayName(treeUri: Uri): String {
        val docUri = DocumentsContract.buildDocumentUriUsingTree(
            treeUri,
            DocumentsContract.getTreeDocumentId(treeUri),
        )
        appContext.contentResolver.query(
            docUri,
            arrayOf(OpenableColumns.DISPLAY_NAME),
            null, null, null,
        )?.use { c ->
            if (c.moveToFirst()) {
                val idx = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (idx >= 0) c.getString(idx)?.let { return it }
            }
        }
        return treeUri.lastPathSegment ?: "Folder"
    }

    /**
     * Walks every whitelisted folder + verifies every whitelisted file and
     * returns the fresh track list. Sources that have become unreadable
     * (deleted/moved/revoked grant) are skipped silently — the library then
     * no longer contains them.
     */
    private suspend fun collectWhitelistedTracks(): List<Track> = withContext(Dispatchers.IO) {
        val repo = LibraryRepository.get(appContext)
        val label = "Refreshing imported sources…"
        // Pass 1 — discover every whitelisted source's audio documents up
        // front so the progress bar is determinate from the first file.
        val docs = mutableListOf<Pair<Uri, String>>()
        repo.readImportFolders().forEach { key ->
            runCatching { discoverAudioDocs(Uri.parse(key)) }
                .getOrDefault(emptyList()).forEach { docs.add(it) }
        }
        repo.readImportFiles().forEach { key ->
            val uri = Uri.parse(key)
            // Reachability probe: display name query fails if the document
            // is gone or the grant was revoked.
            val name = runCatching { queryDisplayName(uri) }.getOrNull() ?: return@forEach
            if (isAudioDocument(name, appContext.contentResolver.getType(uri))) {
                docs.add(uri to name)
            }
        }
        // Pass 2 — read metadata with live progress; unreadable files are
        // skipped so one bad document cannot drop the whole source.
        val tracks = LinkedHashMap<String, Track>()
        val total = docs.size
        setImportProgress(label, 0, total, null)
        docs.forEachIndexed { index, (uri, name) ->
            runCatching { buildTrackFromUri(uri, name) }.getOrNull()?.let { t ->
                tracks[t.id] = t
            }
            setImportProgress(label, index + 1, total, name)
        }
        tracks.values.toList()
    }

    /** Removes a track from the persisted library, state flows and session queue. */
    fun removeTrack(id: String) {
        viewModelScope.launch {
            try {
                val repo = LibraryRepository.get(appContext)
                withContext(Dispatchers.IO) { repo.removeFromLibrary(appContext, id) }
                val updated = withContext(Dispatchers.IO) { repo.readLibrary(appContext) }
                _library.value = updated
                SharedLibraryState.tracks.value = updated

                val state = _queue.value
                if (id in state.ids) {
                    val oldIndex = state.ids.indexOf(id)
                    val wasCurrent = oldIndex == state.currentIndex
                    val newIds = state.ids.toMutableList().also { it.removeAt(oldIndex) }
                    val newIndex = when {
                        !wasCurrent && oldIndex < state.currentIndex -> state.currentIndex - 1
                        !wasCurrent -> state.currentIndex
                        newIds.isEmpty() -> -1
                        else -> oldIndex.coerceAtMost(newIds.size - 1)
                    }
                    _queue.value = QueueState(newIds, newIndex)
                    // Re-sync the session playlist without the removed item.
                    val controller = mediaController
                    if (controller != null) {
                        if (newIds.isEmpty()) {
                            controller.clearMediaItems()
                        } else {
                            controller.setMediaItems(newIds.map(::mediaItemFor), newIndex.coerceAtLeast(0), 0L)
                        }
                    }
                }
            } catch (t: Throwable) {
                Log.w(TAG, "removeTrack failed", t)
            }
        }
    }

    /** Adds imported tracks to the persisted library and refreshes every flow. */
    private suspend fun mergeImported(imported: List<Track>) {
        if (imported.isEmpty()) {
            setImportProgress(
                "No audio files found in selection",
                phase = ImportPhase.NOTICE,
            )
            // Notices are transient: clear automatically if nothing replaces.
            delay(4000)
            if (_scanProgress.value?.label == "No audio files found in selection") {
                _scanProgress.value = null
            }
            return
        }
        val repo = LibraryRepository.get(appContext)
        withContext(Dispatchers.IO) { repo.addToLibrary(appContext, imported) }
        val merged = withContext(Dispatchers.IO) { repo.readLibrary(appContext) }
        _library.value = merged
        SharedLibraryState.tracks.value = merged
        SharedLibraryState.initialized.value = true
        _scanProgress.value = null
    }

    /**
     * Two-pass import of one SAF folder (subfolders included): enumerate the
     * audio documents first — cheap cursor walk — then read each file's
     * metadata while reporting live progress, so the progress card shows a
     * real fraction instead of a stuck spinner. Guards ([MAX_IMPORT_ENTRIES],
     * [MAX_IMPORT_TRACKS]) keep runaway trees from blocking the import.
     */
    private fun importTree(treeUri: Uri): List<Track> =
        buildTracksWithProgress("Importing folder…", discoverAudioDocs(treeUri))

    /**
     * Breadth-first walk of a SAF document tree collecting audio
     * (document, name) pairs. Metadata is deliberately NOT read here — this
     * pass only counts what will be imported.
     */
    private fun discoverAudioDocs(treeUri: Uri): List<Pair<Uri, String>> {
        val resolver = appContext.contentResolver
        val rootDocId: String = DocumentsContract.getTreeDocumentId(treeUri)
        val docs = mutableListOf<Pair<Uri, String>>()
        val pending = ArrayDeque<String>()
        pending.addLast(rootDocId)
        var visited = 0

        while (pending.isNotEmpty() && docs.size < MAX_IMPORT_TRACKS) {
            val parentDocId = pending.removeFirst()
            val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, parentDocId)
                ?: continue
            val cursor = resolver.query(childrenUri, null, null, null, null) ?: continue
            cursor.use { c ->
                val idCol = c.getColumnIndex(DocumentsContract.Document.COLUMN_DOCUMENT_ID)
                val nameCol = c.getColumnIndex(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
                val mimeCol = c.getColumnIndex(DocumentsContract.Document.COLUMN_MIME_TYPE)
                if (idCol < 0) return docs
                while (c.moveToNext() && docs.size < MAX_IMPORT_TRACKS) {
                    if (++visited > MAX_IMPORT_ENTRIES) return docs
                    val docId = c.getString(idCol) ?: continue
                    val name = if (nameCol >= 0) c.getString(nameCol) else null
                    val mime = if (mimeCol >= 0) c.getString(mimeCol) else null
                    if (mime == DocumentsContract.Document.MIME_TYPE_DIR) {
                        pending.addLast(docId)
                    } else if (name != null && isAudioDocument(name, mime)) {
                        val docUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, docId)
                        docs.add(docUri to name)
                    }
                }
            }
        }
        return docs
    }

    /**
     * Reads metadata for every discovered document while publishing live
     * progress — `processed / total` plus the file name being read now.
     */
    private fun buildTracksWithProgress(
        label: String,
        docs: List<Pair<Uri, String>>,
    ): List<Track> {
        val total = docs.size
        setImportProgress(label, 0, total, null)
        val tracks = mutableListOf<Track>()
        docs.forEachIndexed { index, (uri, name) ->
            runCatching { buildTrackFromUri(uri, name) }.getOrNull()?.let { tracks.add(it) }
            setImportProgress(label, index + 1, total, name)
        }
        return tracks
    }

    /** Audio if the provider's mime type starts with "audio/" or the extension is a known audio type. */
    private fun isAudioDocument(displayName: String?, mimeType: String?): Boolean {
        if (mimeType != null && mimeType.startsWith("audio/")) return true
        if (displayName == null) return false
        val ext = displayName.substringAfterLast('.', "").lowercase(Locale.US)
        return ext in AUDIO_EXTENSIONS
    }

    /** Display name via ContentResolver (OpenableColumns), or null. */
    private fun queryDisplayName(uri: Uri): String? {
        runCatching {
            appContext.contentResolver.query(
                uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null,
            )?.use { c ->
                if (c.moveToFirst()) {
                    val idx = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (idx >= 0) return c.getString(idx)
                }
            }
        }
        return null
    }

    /** Document size in bytes via ContentResolver (OpenableColumns.SIZE), or null. */
    private fun queryDocumentSize(uri: Uri): Long? {
        runCatching {
            appContext.contentResolver.query(
                uri, arrayOf(OpenableColumns.SIZE), null, null, null,
            )?.use { c ->
                if (c.moveToFirst()) {
                    val idx = c.getColumnIndex(OpenableColumns.SIZE)
                    if (idx >= 0 && !c.isNull(idx)) return c.getLong(idx)
                }
            }
        }
        return null
    }

    /**
     * Builds a [Track] from a real content URI. Metadata (title/artist/album/
     * genre/year/duration/bitrate) comes from [MediaMetadataRetriever]; the
     * SAF display name is the title fallback. The document URI doubles as the
     * stable id so re-imports dedupe naturally.
     */
    private fun buildTrackFromUri(uri: Uri, displayName: String?): Track {
        var title: String? = null
        var artist: String? = null
        var album: String? = null
        var genre: String? = null
        var year = 0
        var durationMs = 0L
        var bitrateKbps = 0
        runCatching {
            val retriever = MediaMetadataRetriever()
            try {
                retriever.setDataSource(appContext, uri)
                title = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_TITLE)
                artist = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ARTIST)
                album = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ALBUM)
                genre = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_GENRE)
                year = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_YEAR)
                    ?.toIntOrNull() ?: 0
                durationMs = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                    ?.toLongOrNull() ?: 0L
                bitrateKbps = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_BITRATE)
                    ?.toLongOrNull()?.div(1000L)?.toInt() ?: 0
            } finally {
                retriever.release()
            }
        }
        val fallbackTitle = displayName?.substringBeforeLast('.')?.takeIf { it.isNotBlank() }
        // Real document size from the SAF provider (OpenableColumns.SIZE);
        // the old code never queried it, leaving imports without a size.
        val sizeBytes = queryDocumentSize(uri)
        return Track(
            id = uri.toString(),
            title = title ?: fallbackTitle ?: "Unknown Title",
            artist = artist ?: "Unknown Artist",
            album = album ?: "Unknown Album",
            genre = genre ?: "",
            year = year,
            durationSecs = (durationMs / 1000L).toInt(),
            uri = uri.toString(),
            hasArtwork = false,
            trackNumber = 0,
            bitrateKbps = bitrateKbps,
            sampleRate = 0,
            addedAtSecs = System.currentTimeMillis() / 1000L,
            sizeInBytes = sizeBytes,
            cover = DEFAULT_TRACK_COVER,
        )
    }

    // ------------------------------------------------------------ playlists

    fun createPlaylist(title: String, description: String, firstTrackIds: List<String> = emptyList()) {
        viewModelScope.launch {
            runCatching {
                withContext(Dispatchers.IO) {
                    PlaylistRepository.get(appContext)
                        .createPlaylist(title, description, firstTrackIds)
                }
                refreshPlaylists()
            }.onFailure { Log.w(TAG, "createPlaylist failed", it) }
        }
    }

    fun renamePlaylist(playlistId: String, newTitle: String) {
        viewModelScope.launch {
            runCatching {
                withContext(Dispatchers.IO) {
                    PlaylistRepository.get(appContext).renamePlaylist(playlistId, newTitle)
                }
                refreshPlaylists()
            }.onFailure { Log.w(TAG, "renamePlaylist failed", it) }
        }
    }

    fun deletePlaylist(playlistId: String) {
        viewModelScope.launch {
            runCatching {
                withContext(Dispatchers.IO) {
                    PlaylistRepository.get(appContext).deletePlaylist(playlistId)
                }
                refreshPlaylists()
            }.onFailure { Log.w(TAG, "deletePlaylist failed", it) }
        }
    }

    fun addTrackToPlaylist(playlistId: String, trackId: String) {
        viewModelScope.launch {
            runCatching {
                withContext(Dispatchers.IO) {
                    PlaylistRepository.get(appContext).addTrackToPlaylist(playlistId, trackId)
                }
                refreshPlaylists()
            }.onFailure { Log.w(TAG, "addTrackToPlaylist failed", it) }
        }
    }

    fun removeTrackFromPlaylist(playlistId: String, trackId: String) {
        viewModelScope.launch {
            runCatching {
                withContext(Dispatchers.IO) {
                    PlaylistRepository.get(appContext).removeTrackFromPlaylist(playlistId, trackId)
                }
                refreshPlaylists()
            }.onFailure { Log.w(TAG, "removeTrackFromPlaylist failed", it) }
        }
    }

    fun reorderPlaylist(playlistId: String, newOrder: List<String>) {
        viewModelScope.launch {
            runCatching {
                withContext(Dispatchers.IO) {
                    PlaylistRepository.get(appContext).reorder(playlistId, newOrder)
                }
                refreshPlaylists()
            }.onFailure { Log.w(TAG, "reorderPlaylist failed", it) }
        }
    }

    fun playlistById(id: String): Playlist? = _playlists.value.firstOrNull { it.id == id }

    /** Reloads playlists from the repository into state + SharedLibraryState. */
    private suspend fun refreshPlaylists() {
        val latest = withContext(Dispatchers.IO) { PlaylistRepository.get(appContext).playlists() }
        _playlists.value = latest
        SharedLibraryState.playlists.value = latest
    }

    // ------------------------------------------------------------- library

    fun toggleLike(trackId: String) {
        val updated = _likedIds.value.toMutableSet()
        if (trackId in updated) updated.remove(trackId) else updated.add(trackId)
        _likedIds.value = updated
        viewModelScope.launch { Persistence.saveLiked(appContext, updated) }
    }

    /** Reorder queue entries (up/down buttons). Moving the current item is a no-op. */
    fun moveQueueItem(from: Int, to: Int) {
        val state = _queue.value
        if (from !in state.ids.indices || to !in state.ids.indices) return
        if (from == to) return
        if (from == state.currentIndex || to == state.currentIndex) return
        val newIds = state.ids.toMutableList().also {
            val moved = it.removeAt(from)
            it.add(to, moved)
        }
        _queue.value = state.copy(ids = newIds)
        mediaController?.moveMediaItem(from, to)
    }

    // --------------------------------------------------------------- theme

    /** Switches the global theme and persists the choice. */
    fun selectTheme(key: String) {
        ThemeManager.setTheme(key)
        viewModelScope.launch { Persistence.saveTheme(appContext, key) }
    }

    // ---------------------------------------------------- playback history

    private fun recordPlay(trackId: String) {
        val recent = (listOf(trackId) + _recentPlayed.value.filterNot { it == trackId }).take(20)
        _recentPlayed.value = recent

        val counts = _playCounts.value.toMutableMap()
        counts[trackId] = (counts[trackId] ?: 0) + 1
        _playCounts.value = counts

        viewModelScope.launch {
            Persistence.saveHistory(appContext, recent, counts)
            Persistence.saveLastPlayed(appContext, trackId, 0f)
        }
    }

    // ------------------------------------------------------------- restore

    /**
     * Restores everything the user previously chose: theme, EQ, likes and
     * history from the main store; volume/speed/crossfade/quality from the
     * playback store; the persisted track library; and the saved queue
     * position (queue + resume offset) when the last-played track still
     * exists. The library itself is loaded from the persisted disk copy —
     * no import re-walk happens at startup (see [rescanImported] for the
     * manual refresh path).
     */
    private suspend fun restorePersistedState() {
        val snapshot = Persistence.read(appContext)

        ThemeManager.setTheme(snapshot.themeKey)
        _eq.value = snapshot.eq
        _likedIds.value = snapshot.likedIds
        _playCounts.value = snapshot.playCounts
        _recentPlayed.value = snapshot.recentIds

        val prefs = PlaybackPrefsStore.read(appContext)
        _volume.value = prefs.volume
        _playbackSpeed.value = prefs.playbackSpeed
        _crossfade.value = prefs.crossfade
        _audioQuality.value = prefs.audioQuality
        _ambientStyle.value = prefs.ambientStyle
        AmbientManager.set(ambientStyleByKey(prefs.ambientStyle))
        _glassStrength.value = prefs.glassStrength
        GlassManager.set(glassStrengthByKey(prefs.glassStrength))

        // Android Auto settings: the service loads them on its own cold
        // start too; loading here keeps the Settings UI in sync after a
        // normal app launch (same values, same store).
        AutoSettingsManager.load(appContext)
        _autoSettings.value = AutoSettingsManager.current

        // Push the restored EQ + volume + crossfade: EqBus feeds the
        // service's RealEqEffect, CrossfadeBus the service's CrossfadeEngine,
        // and the Rust engine mirror keeps desktop-parity biquads in sync.
        pushEqToNative()
        CrossfadeBus.enabled.value = prefs.crossfade
        NativeEngine.player()?.setVolume(_volume.value)

        // Real library: persisted device content. Empty simply means the user
        // has not scanned/imported yet — no auto-scan happens here.
        val persisted = withContext(Dispatchers.IO) {
            runCatching { LibraryRepository.get(appContext).readLibrary(appContext) }
                .getOrDefault(emptyList())
        }
        _library.value = persisted
        SharedLibraryState.tracks.value = persisted
        SharedLibraryState.initialized.value = persisted.isNotEmpty()
        refreshPlaylists()

        // Restore the queue only when the last-played track still exists.
        val libraryIds = persisted.map { it.id }
        val restoredIndex = snapshot.lastTrackId
            ?.let { libraryIds.indexOf(it) }
            ?.takeIf { it >= 0 }
        if (restoredIndex != null) {
            _queue.value = QueueState(libraryIds, restoredIndex)
            _position.value = snapshot.lastPositionSec
            _duration.value = persisted[restoredIndex].durationSecs.toFloat()
            pendingStartPositionMs = (snapshot.lastPositionSec * 1000).toLong()
        } else {
            _queue.value = QueueState()
        }
    }

    override fun onCleared() {
        mediaController?.removeListener(controllerListener)
        controllerFuture?.let { MediaController.releaseFuture(it) }
        mediaController = null
        controllerFuture = null
        super.onCleared()
    }

    companion object {
        private const val TAG = "PlayerViewModel"
        private const val RESTART_THRESHOLD_SEC = 3f
        private const val MAX_IMPORT_TRACKS = 2000
        private const val MAX_IMPORT_ENTRIES = 20_000
        const val QUALITY_LOW = "low"
        const val QUALITY_HIGH = "high"
        const val QUALITY_LOSSLESS = "lossless"
        private val QUALITIES = setOf(QUALITY_LOW, QUALITY_HIGH, QUALITY_LOSSLESS)
    }
}
