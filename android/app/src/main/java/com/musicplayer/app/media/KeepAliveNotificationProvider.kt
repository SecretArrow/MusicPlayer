package com.musicplayer.app.media

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.os.Build
import androidx.annotation.OptIn
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.DefaultMediaNotificationProvider
import androidx.media3.session.MediaNotification
import androidx.media3.session.MediaSession

/**
 * Notification provider that fixes the swipe-to-stop footgun of Media3's
 * stock [DefaultMediaNotificationProvider].
 *
 * Stock behavior (verified against the Media3 1.5.1 artifact): the media
 * notification is always `setOngoing(false)` — swipeable even mid-song — and
 * its delete intent is hard-wired to `Player.COMMAND_STOP`. Swiping the
 * notification therefore runs `player.stop()` → STATE_IDLE → audio dies and
 * cannot be resumed from the app (the play button only calls `play()`, never
 * `prepare()`).
 *
 * This provider instead:
 *  - routes the swipe to a PAUSE command so the music keeps its place in the
 *    queue and can be resumed by tapping play in the app;
 *  - marks the notification `setOngoing(true)` while the player is actually
 *    playing, so the system blocks the swipe/dismiss entirely mid-song;
 *  - posts on the app's own "musicplayer_playback" channel instead of
 *    Media3's internal default channel (importance controlled by the app).
 *
 * The Media3 default provider is built via its public [Builder] (channel id
 * wired through), so the notification layout, media style, compact action
 * row and seekbar behavior stay exactly Media3's.
 */
@OptIn(UnstableApi::class)
class KeepAliveNotificationProvider private constructor(
    context: Context,
) : MediaNotification.Provider {

    private val delegate: DefaultMediaNotificationProvider =
        DefaultMediaNotificationProvider.Builder(context)
            .setChannelId(CHANNEL_ID)
            .build()

    override fun createNotification(
        mediaSession: MediaSession,
        customLayout: com.google.common.collect.ImmutableList<androidx.media3.session.CommandButton>,
        actionFactory: MediaNotification.ActionFactory,
        onNotificationChangedCallback: MediaNotification.Provider.Callback,
    ): MediaNotification {
        val base = delegate.createNotification(
            mediaSession,
            customLayout,
            actionFactory,
            onNotificationChangedCallback,
        )

        val player = mediaSession.player
        val isActuallyPlaying = player.playWhenReady && player.playbackState == Player.STATE_READY

        val rebuilt = base.notification
            .apply {
                // Swipe while playing → pause (resumable), never stop.
                // Command code 1 maps to KEYCODE_MEDIA_PLAY_PAUSE in
                // Media3's DefaultActionFactory.toKeyCode — a swipe toggles
                // play/pause instead of killing the player.
                deleteIntent = actionFactory.createMediaActionPendingIntent(
                    mediaSession,
                    Player.COMMAND_PLAY_PAUSE.toLong(),
                )
                // Block dismissal mid-song (system rejects swipes while
                // FLAG_ONGOING_EVENT is set).
                if (isActuallyPlaying) {
                    flags = flags or android.app.Notification.FLAG_ONGOING_EVENT
                }
            }

        return MediaNotification(base.notificationId, rebuilt)
    }

    override fun handleCustomCommand(
        mediaSession: MediaSession,
        action: String,
        extras: android.os.Bundle,
    ): Boolean = delegate.handleCustomCommand(mediaSession, action, extras)

    companion object {
        const val CHANNEL_ID = "musicplayer_playback"

        /** Creates the provider and registers the playback channel once. */
        fun create(context: Context): KeepAliveNotificationProvider {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val channel = NotificationChannel(
                    CHANNEL_ID,
                    context.getString(com.musicplayer.app.R.string.notification_channel_name),
                    NotificationManager.IMPORTANCE_LOW,
                ).apply {
                    description = "Media playback controls"
                    setShowBadge(false)
                }
                context.getSystemService(NotificationManager::class.java)
                    .createNotificationChannel(channel)
            }
            return KeepAliveNotificationProvider(context)
        }
    }
}
