package androidx.media3.exoplayer

import androidx.media3.common.Player

interface ExoPlayer : Player {
    val audioSessionId: Int
    val playWhenReady: Boolean
    val mediaItemCount: Int

    class Builder(context: android.content.Context) {
        fun setAudioAttributes(
            attributes: androidx.media3.common.AudioAttributes,
            handleAudioFocus: Boolean,
        ): Builder = this

        fun setHandleAudioBecomingNoisy(handle: Boolean): Builder = this
        fun build(): ExoPlayer = TODO()
    }
}
