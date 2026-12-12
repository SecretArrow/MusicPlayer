package com.musicplayer.app.media

import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.exoplayer.ExoPlayer
import com.musicplayer.app.viewmodel.CrossfadeBus
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * Real crossfade engine for the media service.
 *
 * A single ExoPlayer cannot overlap two MediaItems — a crossfade needs two
 * simultaneous decoders. This engine keeps a SECOND ExoPlayer alongside the
 * session's main one. Nearing the end of the current track (while
 * [CrossfadeBus.enabled] is true) it:
 *
 *  1. prepares the NEXT media item on the secondary player (volume 0),
 *  2. ramps the secondary player's volume 0 → target while ramping the main
 *     player's target → 0 over [FADE_MS],
 *  3. swaps the players: the now-faded-in player becomes the session player
 *     and the faded-out one is reset for the next transition.
 *
 * The engine never touches the queue itself — Media3 still advances the
 * window; the swap keeps the session player aligned with the queue position.
 * When crossfade is off mid-fade, the ramp completes as fast as possible so
 * audio never stops abruptly.
 */
class CrossfadeEngine(
    private val service: MusicPlayerMediaService,
    /** Called when the engine swaps players; the service re-binds session+EQ. */
    private val onPlayerSwapped: (ExoPlayer) -> Unit,
) {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var fadeJob: Job? = null
    private var ticker: Job? = null

    /** The player the MediaSession currently plays on. */
    var mainPlayer: ExoPlayer? = null
        private set

    /** The idle player used to pre-buffer the next track. */
    private var fadePlayer: ExoPlayer? = null

    /** True while a fade is in flight (used to avoid double triggers). */
    private var fading = false

    private val audioAttributes = AudioAttributes.Builder()
        .setUsage(C.USAGE_MEDIA)
        .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
        .build()

    fun bind(main: ExoPlayer) {
        mainPlayer = main
        // CrossfadeBus.enabled is read at fade time in onTick/runFade — a
        // collector isn't needed (disabling mid-track simply stops future
        // fades, and an in-flight fade completes quickly; see runFade).
        if (ticker == null) {
            ticker = scope.launch {
                // ExoPlayer emits no "position changed" events during normal
                // playback, so poll to detect the fade window.
                while (isActive) {
                    onTick()
                    delay(TICK_MS)
                }
            }
        }
    }

    /** Call from the service's Player.Listener on every position/state change. */
    fun onTick() {
        if (!CrossfadeBus.enabled.value) return
        val main = mainPlayer ?: return
        if (fading || fadePlayer != null) return
        if (!main.playWhenReady || !main.isPlaying) return
        val duration = main.duration
        if (duration <= 0 || duration == androidx.media3.common.C.TIME_UNSET) return
        val remaining = duration - main.currentPosition
        if (remaining in 1..FADE_MS) {
            maybeStartFade()
        }
    }

    /**
     * Starts a fade if there is a next media item in the MAIN player's queue.
     * The secondary player gets the next [MediaItem] so both tracks sound
     * simultaneously during the ramp.
     */
    private fun maybeStartFade() {
        val main = mainPlayer ?: return
        val nextIndex = main.nextMediaItemIndex
        if (nextIndex < 0 || nextIndex >= main.mediaItemCount) {
            return
        }
        val nextItem = main.getMediaItemAt(nextIndex) ?: return
        val fade = service.buildFadePlayer(audioAttributes)
        fade.volume = 0f
        fade.setMediaItem(nextItem)
        fade.prepare()
        fade.play()
        fadePlayer = fade
        fading = true
        fadeJob = scope.launch { runFade(main, fade) }
    }

    private suspend fun runFade(main: ExoPlayer, fade: ExoPlayer) {
        // The main player's current volume is the fade-in target (the user's
        // volume, typically 1.0; the VM keeps controller.volume in sync).
        val target = main.volume.coerceIn(0f, 1f).takeIf { it > 0f } ?: 1f
        val steps = (FADE_MS / TICK_MS).toInt()
        try {
            var i = 0
            while (isActive && i < steps) {
                // If the user disabled crossfade mid-fade, finish the swap
                // quickly instead of abandoning it (audio must not stall).
                val fast = !CrossfadeBus.enabled.value
                val done = fast || i == steps - 1
                val frac = ((i + 1).toFloat() / steps)
                fade.volume = frac * target
                main.volume = (1f - frac) * target
                if (done) {
                    swapPlayers(main, fade)
                    return
                }
                i++
                delay(TICK_MS)
            }
        } finally {
            fading = false
        }
    }

    /**
     * After the ramp: the faded-in player becomes the session's player; the
     * old one is released. The queue position on the new player must match
     * where Media3 would have advanced — the fade player already holds the
     * next item and is mid-playback.
     */
    private fun swapPlayers(main: ExoPlayer, fade: ExoPlayer) {
        fadePlayer = null
        main.release()
        mainPlayer = fade
        fading = false
        onPlayerSwapped(fade)
    }

    /** Release both players and the scope. Call from service onDestroy. */
    fun release() {
        fadeJob?.cancel()
        ticker?.cancel()
        scope.cancel()
        fadePlayer?.release()
        fadePlayer = null
        // mainPlayer is released by the service itself (it owns the session).
        mainPlayer = null
    }

    companion object {
        /** Fade duration & ramp tick. 3000 ms total, 100 ms steps. */
        private const val FADE_MS = 3_000L
        private const val TICK_MS = 100L
    }
}
