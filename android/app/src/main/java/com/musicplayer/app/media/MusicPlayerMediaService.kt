package com.musicplayer.app.media

import android.app.PendingIntent
import android.content.Intent
import android.util.Log
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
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
class MusicPlayerMediaService : MediaLibraryService() {

    private var player: ExoPlayer? = null
    private var session: MediaLibrarySession? = null
    private var realEq: RealEqEffect? = null

    /** Scope for the EqBus collector — cancelled in [onDestroy]. */
    private val eqScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    override fun onCreate() {
        super.onCreate()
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
                val root = MediaItem.Builder()
                    .setMediaId(MediaLibraryTree.ROOT_ID)
                    .setMediaMetadata(
                        MediaMetadata.Builder()
                            .setTitle("MusicPlayer")
                            .setIsBrowsable(true)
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
                val all = MediaLibraryTree.itemsForParent(
                    SharedLibraryState,
                    parentId,
                    SharedLibraryState.playlists.value,
                )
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
                )
                return if (item != null) {
                    Futures.immediateFuture(LibraryResult.ofItem(item, null))
                } else {
                    Futures.immediateFuture(
                        LibraryResult.ofError(LibraryResult.RESULT_ERROR_BAD_VALUE)
                    )
                }
            }
        }

        session = MediaLibrarySession.Builder(this, player!!, callback)
            .setSessionActivity(sessionActivityIntent)
            .build()
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        player?.let { p ->
            if (!p.playWhenReady || p.mediaItemCount == 0) {
                stopSelf()
            }
        }
    }

    override fun onDestroy() {
        eqScope.cancel()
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
