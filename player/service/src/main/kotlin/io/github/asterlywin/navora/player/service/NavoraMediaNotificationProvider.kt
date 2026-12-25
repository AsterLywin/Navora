@file:OptIn(UnstableApi::class)

package io.github.asterlywin.navora.player.service

import android.app.Notification
import android.app.PendingIntent
import android.content.Context
import android.graphics.Bitmap
import android.media.session.MediaSession
import android.os.Bundle
import androidx.annotation.OptIn
import androidx.core.app.NotificationCompat
import android.support.v4.media.session.MediaSessionCompat
import androidx.media.app.NotificationCompat.MediaStyle
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.CommandButton
import androidx.media3.session.DefaultMediaNotificationProvider
import androidx.media3.session.MediaSession as Media3Session
import androidx.media3.session.SessionCommand
import com.google.common.collect.ImmutableList
import io.github.asterlywin.navora.player.api.ControlCommand

/**
 * Navora's media notification: Media3's default provider (cover, chronometer,
 * compact prev/play/next) with our identity and two extra actions.
 *
 * - Same notification ID and channel as the service's own foreground
 *   notification, so Media3 replaces that one in place instead of stacking
 *   a second notification next to it.
 * - Favorite (state-aware heart) and stop ride the existing custom session
 *   commands ([PlaybackService.COMMAND_PREFIX] + [ControlCommand] name),
 *   which `onCustomCommand` already runs.
 * - Content text is "artist — album", not the default artist-only line.
 */
internal class NavoraMediaNotificationProvider(
    context: Context,
    notificationId: Int,
    channelId: String,
    private val isCurrentFavorite: () -> Boolean,
) : DefaultMediaNotificationProvider(
    context,
    { notificationId },
    channelId,
    R.string.notification_channel_playback,
) {
    private val appContext: Context = context.applicationContext

    init {
        setSmallIcon(R.drawable.ic_stat_navora)
    }

    override fun getMediaButtons(
        session: Media3Session,
        playerCommands: Player.Commands,
        mediaButtonPreferences: ImmutableList<CommandButton>,
        showPauseButton: Boolean,
    ): ImmutableList<CommandButton> {
        val favorite = isCurrentFavorite()
        return ImmutableList.copyOf(
            navoraMediaButtons(
                base = super.getMediaButtons(
                    session,
                    playerCommands,
                    mediaButtonPreferences,
                    showPauseButton,
                ),
                favorite = favorite,
                favoriteLabel = appContext.getString(
                    if (favorite) {
                        R.string.notification_favorite_remove
                    } else {
                        R.string.notification_favorite_add
                    },
                ),
                stopLabel = appContext.getString(R.string.notification_stop),
            ),
        )
    }

    override fun getNotificationContentTitle(metadata: MediaMetadata): CharSequence =
        notificationContentTitle(
            metadata.title?.toString(),
            appContext.getString(R.string.auto_app_name),
        )

    override fun getNotificationContentText(metadata: MediaMetadata): CharSequence =
        notificationContentText(
            metadata.artist?.toString(),
            metadata.albumTitle?.toString(),
        )
}

/**
 * Favorite + the default prev/play/next + stop. The default buttons keep
 * their BACK/CENTRAL/FORWARD slots, which is what Media3 uses to pick the
 * compact-view actions, so compact stays prev/play/next; favorite/stop sit
 * in the secondary slots and only show in the expanded notification.
 */
internal fun navoraMediaButtons(
    base: List<CommandButton>,
    favorite: Boolean,
    favoriteLabel: String,
    stopLabel: String,
): List<CommandButton> {
    val favoriteButton = CommandButton.Builder(
        if (favorite) {
            CommandButton.ICON_HEART_FILLED
        } else {
            CommandButton.ICON_HEART_UNFILLED
        },
    )
        .setSessionCommand(
            SessionCommand(
                PlaybackService.COMMAND_PREFIX + ControlCommand.TOGGLE_FAVORITE.name,
                Bundle.EMPTY,
            ),
        )
        .setDisplayName(favoriteLabel)
        .setSlots(CommandButton.SLOT_BACK_SECONDARY)
        .build()
    val stopButton = CommandButton.Builder(CommandButton.ICON_STOP)
        .setSessionCommand(
            SessionCommand(
                PlaybackService.COMMAND_PREFIX + ControlCommand.STOP.name,
                Bundle.EMPTY,
            ),
        )
        .setDisplayName(stopLabel)
        .setSlots(CommandButton.SLOT_FORWARD_SECONDARY)
        .build()
    return listOf(favoriteButton) + base + stopButton
}

/** Notification title: the track title, or the app name when untitled. */
internal fun notificationContentTitle(title: String?, appName: String): String =
    title?.takeIf { it.isNotBlank() } ?: appName

/** Notification text: "artist — album", skipping whichever part is missing. */
internal fun notificationContentText(artist: String?, album: String?): String =
    listOf(artist, album)
        .mapNotNull { it?.takeIf { part -> part.isNotBlank() } }
        .joinToString(" — ")

/**
 * The service's own foreground notification, rebuilt as a full media-style
 * notification (cover, prev/play-pause/next, session token) so the brief
 * window before Media3 takes over — and any paused state Media3 leaves to
 * us — looks like the real thing instead of a plain placeholder.
 *
 * Actions are service [PendingIntent]s carrying [PlaybackService.ACTION_COMMAND]
 * (built by the caller); [deleteIntent] is the STOP command, reachable when
 * paused because the notification is only ongoing while playing.
 */
internal fun buildOwnMediaNotification(
    context: Context,
    channelId: String,
    title: String,
    text: String,
    largeIcon: Bitmap?,
    isPlaying: Boolean,
    sessionToken: MediaSession.Token?,
    contentIntent: PendingIntent?,
    deleteIntent: PendingIntent?,
    previousIntent: PendingIntent,
    toggleIntent: PendingIntent,
    nextIntent: PendingIntent,
): Notification {
    val style = MediaStyle()
        .setShowActionsInCompactView(0, 1, 2)
    if (sessionToken != null) {
        style.setMediaSession(MediaSessionCompat.Token.fromToken(sessionToken))
    }
    return NotificationCompat.Builder(context, channelId)
        .setSmallIcon(R.drawable.ic_stat_navora)
        .setContentTitle(title)
        .setContentText(text)
        .apply { largeIcon?.let { setLargeIcon(it) } }
        .setContentIntent(contentIntent)
        .setDeleteIntent(deleteIntent)
        .setOnlyAlertOnce(true)
        .setShowWhen(false)
        .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
        // Dismissible (delete intent = STOP) when paused; pinned while
        // playing so a swipe cannot kill the foreground notification.
        .setOngoing(isPlaying)
        .addAction(
            R.drawable.ic_notif_previous,
            context.getString(R.string.notification_previous),
            previousIntent,
        )
        .addAction(
            if (isPlaying) R.drawable.ic_notif_pause else R.drawable.ic_notif_play,
            context.getString(
                if (isPlaying) {
                    R.string.notification_pause
                } else {
                    R.string.notification_play
                },
            ),
            toggleIntent,
        )
        .addAction(
            R.drawable.ic_notif_next,
            context.getString(R.string.notification_next),
            nextIntent,
        )
        .setStyle(style)
        .build()
}
