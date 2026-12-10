package androidx.media3.common

interface Player {
    interface Listener {
        fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {}
    }

    fun addListener(listener: Listener)
    fun removeListener(listener: Listener)
    fun release()
    fun prepare()
    fun play()
    fun pause()
    fun seekTo(positionMs: Long)
    val isPlaying: Boolean
    val duration: Long
    val currentPosition: Long
}
