package androidx.media3.session

import androidx.media3.common.MediaItem

open class MediaSession {
    class ControllerInfo
}

// Mirrors androidx.media3.session.MediaLibraryService:
// - MediaLibrarySession is a nested class of MediaLibraryService
// - LibraryParams is a nested class of MediaLibraryService
// - LibraryResult is top-level in androidx.media3.session
abstract class MediaLibraryService : android.app.Service() {

    class LibraryParams

    class MediaLibrarySession {
        interface Callback {
            fun onGetLibraryRoot(
                session: MediaLibrarySession,
                browser: MediaSession.ControllerInfo,
                params: LibraryParams?,
            ): com.google.common.util.concurrent.ListenableFuture<LibraryResult<MediaItem>>

            fun onGetChildren(
                session: MediaLibrarySession,
                browser: MediaSession.ControllerInfo,
                parentId: String,
                page: Int,
                pageSize: Int,
                params: LibraryParams?,
            ): com.google.common.util.concurrent.ListenableFuture<LibraryResult<com.google.common.collect.ImmutableList<MediaItem>>>

            fun onGetItem(
                session: MediaLibrarySession,
                browser: MediaSession.ControllerInfo,
                mediaId: String,
            ): com.google.common.util.concurrent.ListenableFuture<LibraryResult<MediaItem>>
        }

        class Builder(
            service: android.app.Service,
            player: androidx.media3.exoplayer.ExoPlayer,
            callback: Callback,
        ) {
            fun setSessionActivity(pendingIntent: android.app.PendingIntent): Builder = this
            fun build(): MediaLibrarySession = TODO()
        }

        fun release() {}
    }

    override fun onCreate() {}
    override fun onDestroy() {}
    override fun onTaskRemoved(rootIntent: android.content.Intent?) {}
    abstract fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaLibrarySession?
}

class LibraryResult<T> {
    companion object {
        const val RESULT_SUCCESS = 0
        const val RESULT_ERROR_BAD_VALUE = -3
        const val RESULT_ERROR_NOT_SUPPORTED = -6

        fun <T> ofItem(item: MediaItem, params: MediaLibraryService.LibraryParams?): LibraryResult<T> = TODO()
        fun <T> ofItemList(items: com.google.common.collect.ImmutableList<MediaItem>, params: MediaLibraryService.LibraryParams?): LibraryResult<T> = TODO()
        fun <T> ofError(errorCode: Int): LibraryResult<T> = TODO()
    }
}
