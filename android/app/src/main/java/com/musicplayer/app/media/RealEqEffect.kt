package com.musicplayer.app.media

import android.media.audiofx.Equalizer
import android.util.Log
import androidx.media3.exoplayer.ExoPlayer
import com.musicplayer.app.data.EqPresets
import com.musicplayer.app.data.EqSettings as AppEqSettings

/**
 * Real 10-band equalizer on the ExoPlayer audio path, using the platform
 * [android.media.audiofx.Equalizer] bound to the ExoPlayer audio session.
 *
 * The app's [AppEqSettings] use whole dB (-12…+12 per band, 10 bands
 * labelled 32 Hz…16 kHz, see [EqPresets.BAND_LABELS]). The platform
 * Equalizer uses millibel "short" band levels; the conversion is
 * `bandLevelRaw = (db * 100)` clamped into `Equalizer.getBandLevelRange()`.
 *
 * Equalizer band frequencies vary per device (commonly 5 bands: 60/230/910/
 * 3600/14000 Hz). Each app band (32, 64, 125, 250, 500, 1K, 2K, 4K, 8K,
 * 16K) is mapped to the device band whose center frequency is closest, so
 * multiple app bands may share one device band (its level is then the mean
 * of the dB values mapped onto it).
 *
 * When the platform Equalizer cannot be created (unsupported device, or a
 * bad audio session id), [attach] returns false and the VM surfaces
 * "EQ unavailable on this device" — no androidx.media3 experimental
 * Equalizer is used.
 */
class RealEqEffect {

    private var equalizer: Equalizer? = null

    /** Device band center frequencies (Hz) and level range, read after attach. */
    private var bandFrequencies: IntArray = IntArray(0)
    private var bandLevels: ShortArray = ShortArray(0)
    private var bandLevelRange: Pair<Short, Short> = Short.MIN_VALUE to Short.MAX_VALUE

    private val bandCount: Int get() = bandFrequencies.size

    /** True while an equalizer is attached to a live audio session. */
    val isAttached: Boolean get() = equalizer != null

    /**
     * Binds the equalizer to [player]'s audio session. Must be called from
     * the same (main) thread the player is accessed from, because
     * [ExoPlayer.getAudioSessionId] must be queried on the application
     * thread. Returns true when the platform equalizer is live; false means
     * "EQ unavailable on this device" — callers must not call [apply].
     */
    fun attach(player: ExoPlayer): Boolean {
        release()
        val sessionId: Int = try {
            player.audioSessionId
        } catch (t: Throwable) {
            Log.w(TAG, "Unable to query ExoPlayer audio session id", t)
            return false
        }
        if (sessionId <= 0) {
            // AudioManager.AUDIO_SESSION_ID_GENERATE (and any unset/failed id) is <= 0.
            // A session id must be positive to be usable by an effect.
            Log.w(TAG, "ExoPlayer has no audio session id yet — EQ unavailable")
            return false
        }
        return try {
            val eq = Equalizer(0, sessionId)
            eq.enabled = true
            equalizer = eq

            val count = eq.numberOfBands.toInt()
            bandFrequencies = IntArray(count) { i ->
                // getBandFreqRange returns [center - half bandwidth, center + half],
                // so the center is the mean of the returned pair.
                val range = eq.getBandFreqRange(i.toShort())
                (range[0] + range[1]) / 2
            }
            val range = eq.bandLevelRange
            bandLevelRange = range[0] to range[1]
            bandLevels = ShortArray(count)

            Log.i(
                TAG,
                "Equalizer attached to session $sessionId: bands=$count " +
                    "freqHz=${bandFrequencies.toList()} levelRange=${range[0]}..${range[1]}",
            )
            true
        } catch (t: Throwable) {
            // UnsupportedOperationException / RuntimeException from the audio stack.
            Log.w(TAG, "Platform equalizer unavailable on this device", t)
            release()
            false
        }
    }

    /**
     * Pushes the app's EQ snapshot into the live equalizer. Silently
     * no-ops when no equalizer is attached (or when disabled in settings,
     * in which case all mapped bands are reset to 0 dB).
     */
    fun apply(settings: AppEqSettings) {
        val eq = equalizer ?: return
        try {
            val gainPerDeviceBand = mapBandsToDevices(settings)

            for (deviceBand in 0 until bandCount) {
                val db = gainPerDeviceBand[deviceBand]
                val raw = if (db != null) {
                    (db * 100).toInt().coerceIn(bandLevelRange.first.toInt(), bandLevelRange.second.toInt())
                } else {
                    0
                }
                val level = raw.toShort()
                if (bandLevels[deviceBand] != level) {
                    eq.setBandLevel(deviceBand.toShort(), level)
                    bandLevels[deviceBand] = level
                }
            }
            eq.enabled = settings.enabled && bandCount > 0
        } catch (t: Throwable) {
            Log.w(TAG, "Applying EQ failed", t)
        }
    }

    /** Releases the platform equalizer. Safe to call multiple times. */
    fun release() {
        equalizer?.let { eq ->
            try {
                eq.enabled = false
                eq.release()
            } catch (t: Throwable) {
                Log.w(TAG, "Releasing equalizer failed", t)
            }
        }
        equalizer = null
        bandFrequencies = IntArray(0)
        bandLevels = ShortArray(0)
        bandLevelRange = Short.MIN_VALUE to Short.MAX_VALUE
    }

    // -------------------------------------------------------------- mapping

    /**
     * App band index → dB gain, then each app band is assigned to the device
     * band with the closest center frequency. Multiple app bands mapped onto
     * the same device band are averaged. Device bands with no app band
     * mapped are 0 dB (flat).
     *
     * Returns a dB value per device band (null = leave/return to flat).
     */
    private fun mapBandsToDevices(settings: AppEqSettings): Array<Int?> {
        val result = arrayOfNulls<Int?>(bandCount)
        if (bandCount == 0) return result

        val bands = settings.bands
        val sums = IntArray(bandCount)
        val counts = IntArray(bandCount)

        for (appIndex in bands.indices) {
            val db = bands[appIndex].coerceIn(EqPresets.MIN_DB, EqPresets.MAX_DB)
            val targetHz = APP_BAND_HZ.getOrNull(appIndex) ?: continue
            val deviceBand = nearestBand(targetHz)
            sums[deviceBand] += db
            counts[deviceBand]++
        }
        for (deviceBand in 0 until bandCount) {
            if (counts[deviceBand] > 0) {
                result[deviceBand] = sums[deviceBand] / counts[deviceBand]
            }
        }
        return result
    }

    /** Index of the device band whose center frequency is nearest [hz]. */
    private fun nearestBand(hz: Int): Int {
        var best = 0
        var bestDistance = Int.MAX_VALUE
        for (i in 0 until bandCount) {
            val distance = kotlin.math.abs(bandFrequencies[i] - hz)
            if (distance < bestDistance) {
                bestDistance = distance
                best = i
            }
        }
        return best
    }

    companion object {
        private const val TAG = "RealEqEffect"

        /**
         * Center frequencies (Hz) of the app's 10 bands, matching
         * [EqPresets.BAND_LABELS] ("32"…Hz through "16K").
         */
        private val APP_BAND_HZ = intArrayOf(32, 64, 125, 250, 500, 1000, 2000, 4000, 8000, 16000)
    }
}
