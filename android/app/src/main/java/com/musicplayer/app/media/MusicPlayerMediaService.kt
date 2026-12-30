package com.musicplayer.app.media

import android.app.PendingIntent
import androidx.annotation.OptIn
import android.content.Intent
import android.util.Log
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.LibraryResult
import androidx.media3.session.MediaLibraryService
import androidx.media3.session.MediaSession
import com.google.common.collect.ImmutableList
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import com.musicplayer.app.MainActivity
import com.musicplayer.app.viewmodel.EqBus
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking

/**
 * MediaLibraryService — required for Android Auto browsing & playback.
 *
 * Implements:
 * - MediaSession for lock-screen / notification / BT controls.
 * - A real browsable content tree built from [SharedLibraryState]:
 *   root → albums / artists / genres / tracks / playlists → real tracks.
 * - Foreground media playback service.
 *
 * The tree lives in [MediaLibraryTree]; this service only routes parent ids
 * to children and resolves single media ids. Reading the state flows with
 * `.value` is non-blocking (same process as the loader/ViewModel), so it is
 * safe to call directly inside the library-session callbacks.
 */
@OptIn(UnstableApi::class)
class MusicPlayerMediaService : MediaLibraryService() {

    private var player: ExoPlayer? = null
    private var session: MediaLibrarySession? = null
    private var realEq: RealEqEffect? = null
    private var crossfade: CrossfadeEngine? = null

    /** Scope for the EqBus collector — cancelled in [onDestroy]. */
    private val eqScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    /**
     * Last search results per query, shared by the two-phase Auto search
     * flow ([onSearch] fills it, [onGetSearchResult] pages it). Tiny by
     * design — one entry per active query, capped by the search limit.
     */
    private val searchCache = LinkedHashMap<String, List<MediaItem>>()

    /**
     * Runs a car/voice query against the real library through the settings
     * gates: master switch off or voice search off → no results, so the head
     * unit and the assistant fall through instead of playing something
     * arbitrary.
     */
    private fun runCarSearch(query: String): List<MediaItem> {
        val settings = AutoSettingsManager.current
        if (!settings.enabled || !settings.voiceSearch) return emptyList()
        return MediaLibraryTree.search(SharedLibraryState, query, settings = settings)
    }

    /** Builds the audio-attributes-matched player used for crossfades. */
    fun buildFadePlayer(audioAttributes: AudioAttributes): ExoPlayer =
        ExoPlayer.Builder(this)
            .setAudioAttributes(audioAttributes, /* handleAudioFocus = */ false)
            .setHandleAudioBecomingNoisy(true)
            .build()

    override fun onCreate() {
        super.onCreate()

        // Android Auto can start this service directly — with no Activity
        // ever created, the ViewModel's restore pass never ran, so the Auto
        // preferences must be loaded HERE, before the first browse callback
        // can arrive. The read is a tiny DataStore file; doing it
        // synchronously in onCreate (alongside the ExoPlayer build below)
        // guarantees [AutoSettingsManager.current] is ready from the very
        // first onGetLibraryRoot call.
        runBlocking { AutoSettingsManager.load(applicationContext) }

        // Keep-alive notification: swiping the media notification must pause
        // (resumable), not run Player.stop() → STATE_IDLE like Media3's stock
        // delete intent does. Must be set before the session is created and
        // before onCreate returns.
        setMediaNotificationProvider(KeepAliveNotificationProvider.create(this))

        val audioAttributes = AudioAttributes.Builder()
            .setUsage(C.USAGE_MEDIA)
            .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
            .build()

        player = ExoPlayer.Builder(this)
            .setAudioAttributes(audioAttributes, /* handleAudioFocus = */ true)
            .setHandleAudioBecomingNoisy(true)
            .build().apply {
                addListener(object : Player.Listener {
                    override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                        // The queue VM mirrors transitions; nothing to do here.
                    }

                    // Crossfade check: every position/state change is a chance
                    // to detect "N ms remaining" and start the fade.
                    override fun onPositionDiscontinuity(
                        oldPosition: Player.PositionInfo,
                        newPosition: Player.PositionInfo,
                        reason: Int,
                    ) {
                        crossfade?.onTick()
                    }

                    override fun onPlaybackStateChanged(playbackState: Int) {
                        crossfade?.onTick()
                    }
                })
            }

        // Attach the platform 10-band equalizer to this service's ExoPlayer
        // and keep it in sync with every EQ change the ViewModel publishes
        // on EqBus. The VM cannot attach it itself — it only holds a
        // MediaController, never the ExoPlayer instance.
        val eq = RealEqEffect()
        if (eq.attach(player!!)) {
            realEq = eq
            // Null = "no snapshot published yet": skip (a later collect
            // fires as soon as the VM restores/publishes the EQ state).
            EqBus.current.value?.let { eq.apply(it) }
            eqScope.launch {
                EqBus.current.collect { settings ->
                    settings?.let { realEq?.apply(it) }
                }
            }
        } else {
            Log.w(TAG, "Platform equalizer unavailable — EQ changes won't affect audio")
        }

        // Real crossfade engine: owns a second ExoPlayer and swaps it into the
        // session when a track nears its end (only when the user preference
        // is on). On swap the session + EQ re-bind to the new player.
        crossfade = CrossfadeEngine(this) { newPlayer ->
            // Re-bind the session to the swapped player via setPlayer — NOT
            // session.release() + rebuild. Releasing a MediaSession
            // disconnects every connected controller (including the app's
            // MediaController in PlayerViewModel), which used to freeze all
            // UI controls after the first crossfade. setPlayer keeps the
            // same session/notification identity and just swaps the
            // underlying Player the session dispatches to.
            realEq?.release()
            realEq = null
            session?.setPlayer(newPlayer)
            player = newPlayer
            // Re-attach the platform equalizer to the new player.
            val eq = RealEqEffect()
            if (eq.attach(newPlayer)) {
                realEq = eq
                EqBus.current.value?.let { eq.apply(it) }
            } else {
                Log.w(TAG, "Platform equalizer unavailable after crossfade swap")
            }
            // Re-bind the engine's main-player pointer (the field is set by
            // now; referencing a local `engine` val here would be an
            // unresolved reference during construction).
            crossfade?.bind(newPlayer)
        }
        crossfade?.bind(player!!)

        session = buildSession(player!!)
    }

    /**
     * Builds the MediaLibrarySession bound to [p]. Called once at onCreate
     * and again after every crossfade player swap — the new (already
     * faded-in) player takes over the session.
     */
    private fun buildSession(p: ExoPlayer): MediaLibrarySession {
        val sessionActivityIntent = Intent(this, MainActivity::class.java).let { intent ->
            PendingIntent.getActivity(
                this, 0, intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
        }

        val callback = object : MediaLibrarySession.Callback {
            override fun onGetLibraryRoot(
                session: MediaLibrarySession,
                browser: MediaSession.ControllerInfo,
                params: LibraryParams?,
            ): ListenableFuture<LibraryResult<MediaItem>> {
                // Master switch: a non-browsable root tells Android Auto the
                // app has no car content, so it is skipped in the car's app
                // list. Phone playback and the media notification are
                // unaffected — only the car browse tree is gated.
                val settings = AutoSettingsManager.current
                val root = MediaItem.Builder()
                    .setMediaId(MediaLibraryTree.ROOT_ID)
                    .setMediaMetadata(
                        MediaMetadata.Builder()
                            .setTitle("MusicPlayer")
                            .setIsBrowsable(settings.enabled)
                            .setIsPlayable(false)
                            .setMediaType(MediaMetadata.MEDIA_TYPE_FOLDER_MIXED)
                            .build()
                    )
                    .build()
                return Futures.immediateFuture(LibraryResult.ofItem(root, params))
            }

            override fun onGetChildren(
                session: MediaLibrarySession,
                browser: MediaSession.ControllerInfo,
                parentId: String,
                page: Int,
                pageSize: Int,
                params: LibraryParams?,
            ): ListenableFuture<LibraryResult<ImmutableList<MediaItem>>> {
                // Reading the manager (not a cached copy) means a settings
                // change while browsing is reflected on the next expansion.
                val settings = AutoSettingsManager.current
                val all = if (settings.enabled) {
                    MediaLibraryTree.itemsForParent(
                        SharedLibraryState,
                        parentId,
                        SharedLibraryState.playlists.value,
                        settings,
                    )
                } else {
                    emptyList()
                }
                val items = applyPaging(all, page, pageSize)
                Log.d(
                    TAG,
                    "onGetChildren parent=$parentId page=$page size=${items.size} " +
                        "of ${all.size} (tracks=${SharedLibraryState.tracks.value.size})",
                )
                return Futures.immediateFuture(
                    LibraryResult.ofItemList(ImmutableList.copyOf(items), params)
                )
            }

            override fun onGetItem(
                session: MediaLibrarySession,
                browser: MediaSession.ControllerInfo,
                mediaId: String,
            ): ListenableFuture<LibraryResult<MediaItem>> {
                val item = MediaLibraryTree.itemForId(
                    SharedLibraryState,
                    mediaId,
                    SharedLibraryState.playlists.value,
                    AutoSettingsManager.current,
                )
                return if (item != null) {
                    Futures.immediateFuture(LibraryResult.ofItem(item, null))
                } else {
                    Futures.immediateFuture(
                        LibraryResult.ofError(LibraryResult.RESULT_ERROR_BAD_VALUE)
                    )
                }
            }

            /**
             * Android Auto search flow, phase 1 — the car's search box (and
             * assistant result lists) open with browser.search(query). We run
             * the match eagerly, cache it and notify the result count; the
             * head unit then pages through onGetSearchResult. Honors the
             * master switch and the voice-search toggle.
             */
            override fun onSearch(
                session: MediaLibrarySession,
                browser: MediaSession.ControllerInfo,
                query: String,
                params: LibraryParams?,
            ): ListenableFuture<LibraryResult<Void>> {
                val results = runCarSearch(query)
                if (results.isEmpty()) {
                    searchCache.remove(query)
                } else {
                    searchCache[query] = results
                }
                Log.d(TAG, "onSearch query=\"$query\" results=${results.size}")
                session.notifySearchResultChanged(browser, query, results.size, params)
                return Futures.immediateFuture(LibraryResult.ofVoid())
            }

            /** Search flow, phase 2 — serve one page of the cached results. */
            override fun onGetSearchResult(
                session: MediaLibrarySession,
                browser: MediaSession.ControllerInfo,
                query: String,
                page: Int,
                pageSize: Int,
                params: LibraryParams?,
            ): ListenableFuture<LibraryResult<ImmutableList<MediaItem>>> {
                val cached = searchCache[query] ?: emptyList()
                val pageItems = applyPaging(cached, page, pageSize)
                return Futures.immediateFuture(
                    LibraryResult.ofItemList(ImmutableList.copyOf(pageItems), params)
                )
            }

            /**
             * Hands-free voice commands ("Hey Google, play <query>…") arrive
             * as setMediaItems whose single mediaId is the RAW QUERY (or with
             * the query in requestMetadata.searchQuery) when the assistant
             * has no item to send — the UAMP pattern. Detect that, resolve it
             * through the same search engine and play the matches; anything
             * else keeps the default behavior untouched.
             */
            override fun onSetMediaItems(
                mediaSession: MediaSession,
                controller: MediaSession.ControllerInfo,
                mediaItems: MutableList<MediaItem>,
                startIndex: Int,
                startPositionMs: Long,
            ): ListenableFuture<MediaSession.MediaItemsWithStartPosition> {
                val first = mediaItems.firstOrNull()
                val looksLikeQuery = mediaItems.size == 1 && first != null && (
                    !first.requestMetadata.searchQuery.isNullOrEmpty() ||
                        SharedLibraryState.tracks.value.none { it.id == first.mediaId }
                    )
                if (looksLikeQuery) {
                    val query = first.requestMetadata.searchQuery ?: first.mediaId
                    val results = runCarSearch(query)
                    if (results.isNotEmpty()) {
                        Log.d(TAG, "onSetMediaItems voice query=\"$query\" → ${results.size} tracks")
                        return Futures.immediateFuture(
                            MediaSession.MediaItemsWithStartPosition(results, 0, C.TIME_UNSET)
                        )
                    }
                    // No match: fall through so the default path reports the
                    // failure to the assistant instead of playing nothing.
                }
                return super.onSetMediaItems(mediaSession, controller, mediaItems, startIndex, startPositionMs)
            }
        }

        return MediaLibrarySession.Builder(this, p, callback)
            .setSessionActivity(sessionActivityIntent)
            .build()
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        // Hardened: also treat STATE_IDLE as "not playing" so an idle zombie
        // service (e.g. after any stop) is stopped when the task is removed;
        // previously a loaded-but-idle queue kept the service alive forever.
        val p = player
        if (p == null || !p.playWhenReady || p.mediaItemCount == 0 ||
            p.playbackState == Player.STATE_IDLE
        ) {
            stopSelf()
        }
    }

    override fun onDestroy() {
        eqScope.cancel()
        crossfade?.release()
        crossfade = null
        realEq?.release()
        realEq = null
        session?.release()
        player?.release()
        session = null
        player = null
        super.onDestroy()
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaLibrarySession? =
        session

    /**
     * Media3 callbacks receive `page` (0-based, from 0) and `pageSize` (>0)
     * from the browser (e.g. Android Auto paginates large folders). A
     * non-positive pageSize or negative page means "no pagination": all
     * children are returned. Out-of-range pages return an empty list,
     * which Media3 treats as "no children on this page".
     */
    private fun applyPaging(items: List<MediaItem>, page: Int, pageSize: Int): List<MediaItem> {
        if (items.isEmpty()) return items
        if (pageSize <= 0) return items
        if (page < 0) return items
        val fromIndex = page * pageSize
        if (fromIndex >= items.size) return emptyList()
        val toIndex = minOf(fromIndex + pageSize, items.size)
        return items.subList(fromIndex, toIndex)
    }

    companion object {
        private const val TAG = "MusicPlayerMediaService"
    }
}
