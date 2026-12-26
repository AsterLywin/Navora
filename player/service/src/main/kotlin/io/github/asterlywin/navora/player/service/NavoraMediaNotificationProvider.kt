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
import androidx.media3.session.MediaNotification
import androidx.media3.session.MediaSession as Media3Session
import androidx.media3.session.SessionCommand
import com.google.common.collect.ImmutableList
import io.github.asterlywin.navora.core.settingsschema.AppearanceLogic
import io.github.asterlywin.navora.core.settingsschema.NotificationButton
import io.github.asterlywin.navora.player.api.ControlCommand
import io.github.asterlywin.navora.player.api.RepeatMode

/**
 * Navora's media notification: Media3's default provider (cover, chronometer,
 * compact prev/play/next) with our identity and two extra actions.
 *
 * - Same notification ID and channel as the service's own foreground
 *   notification, so Media3 replaces that one in place instead of stacking
 *   a second notification next to it.
 * - The extra actions are the user's notification-button set
 *   (settings, batch E): favorite (state-aware heart), stop, shuffle
 *   and repeat ride the existing custom session commands
 *   ([PlaybackService.COMMAND_PREFIX] + [ControlCommand] name), which
 *   `onCustomCommand` already runs. The set reaches the service
 *   through [PersistedSettings], so a cold start honours it too.
 * - The notification color is the theme accent mirrored into the
 *   `navora_widget` prefs by Theme.kt (`theme_accent_argb`).
 * - Content text is "artist — album", not the default artist-only line.
 */
internal class NavoraMediaNotificationProvider(
    context: Context,
    notificationId: Int,
    channelId: String,
    private val isCurrentFavorite: () -> Boolean,
    private val notificationButtons: () -> Set<NotificationButton> = {
        PersistedSettings.settings.value?.notificationButtons
            ?: AppearanceLogic.DEFAULT_NOTIFICATION_BUTTONS
    },
    private val isShuffleOn: () -> Boolean = { false },
    private val repeatMode: () -> RepeatMode = { RepeatMode.OFF },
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
                buttons = notificationButtons(),
                shuffleOn = isShuffleOn(),
                repeat = repeatMode(),
                shuffleLabel = appContext.getString(
                    R.string.notification_shuffle,
                ),
                repeatLabel = appContext.getString(
                    R.string.notification_repeat,
                ),
            ),
        )
    }

    // createNotification is final in the default provider; this is
    // the builder hook it calls while assembling the notification.
    override fun addNotificationActions(
        session: Media3Session,
        mediaButtons: ImmutableList<CommandButton>,
        builder: NotificationCompat.Builder,
        actionFactory: MediaNotification.ActionFactory,
    ): IntArray {
        // Theme accent (mirrored by Theme.kt); 0 = never mirrored,
        // leave the system default color then.
        val accent = mirroredAccentArgb(appContext)
        if (accent != 0) builder.setColor(accent)
        return super.addNotificationActions(
            session, mediaButtons, builder, actionFactory,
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
 * The selected extra buttons around the default prev/play/next.
 * Favorite/shuffle sit before the transport, stop/repeat after it,
 * each group in [AppearanceLogic.orderedNotificationButtons] order —
 * so the default set (favorite + stop) keeps its old positions. The
 * default buttons keep their BACK/CENTRAL/FORWARD slots, which is
 * what Media3 uses to pick the compact-view actions, so compact
 * stays prev/play/next; extras sit in the secondary slots and only
 * show in the expanded notification.
 */
internal fun navoraMediaButtons(
    base: List<CommandButton>,
    favorite: Boolean,
    favoriteLabel: String,
    stopLabel: String,
    buttons: Set<NotificationButton> =
        AppearanceLogic.DEFAULT_NOTIFICATION_BUTTONS,
    shuffleOn: Boolean = false,
    repeat: RepeatMode = RepeatMode.OFF,
    shuffleLabel: String = "",
    repeatLabel: String = "",
): List<CommandButton> {
    fun extra(button: NotificationButton): CommandButton {
        val (icon, command, label, slot) = when (button) {
            NotificationButton.FAVORITE -> ExtraSpec(
                if (favorite) {
                    CommandButton.ICON_HEART_FILLED
                } else {
                    CommandButton.ICON_HEART_UNFILLED
                },
                ControlCommand.TOGGLE_FAVORITE,
                favoriteLabel,
                CommandButton.SLOT_BACK_SECONDARY,
            )
            NotificationButton.SHUFFLE -> ExtraSpec(
                if (shuffleOn) {
                    CommandButton.ICON_SHUFFLE_ON
                } else {
                    CommandButton.ICON_SHUFFLE_OFF
                },
                ControlCommand.TOGGLE_SHUFFLE,
                shuffleLabel,
                CommandButton.SLOT_BACK_SECONDARY,
            )
            NotificationButton.STOP -> ExtraSpec(
                CommandButton.ICON_STOP,
                ControlCommand.STOP,
                stopLabel,
                CommandButton.SLOT_FORWARD_SECONDARY,
            )
            NotificationButton.REPEAT -> ExtraSpec(
                when (repeat) {
                    RepeatMode.OFF -> CommandButton.ICON_REPEAT_OFF
                    RepeatMode.ALL -> CommandButton.ICON_REPEAT_ALL
                    RepeatMode.ONE -> CommandButton.ICON_REPEAT_ONE
                },
                ControlCommand.CYCLE_REPEAT,
                repeatLabel,
                CommandButton.SLOT_FORWARD_SECONDARY,
            )
        }
        return CommandButton.Builder(icon)
            .setSessionCommand(
                SessionCommand(
                    PlaybackService.COMMAND_PREFIX + command.name,
                    Bundle.EMPTY,
                ),
            )
            .setDisplayName(label)
            .setSlots(slot)
            .build()
    }
    val ordered = AppearanceLogic.orderedNotificationButtons(buttons)
    val before = ordered.filter {
        it == NotificationButton.FAVORITE || it == NotificationButton.SHUFFLE
    }.map(::extra)
    val after = ordered.filter {
        it == NotificationButton.STOP || it == NotificationButton.REPEAT
    }.map(::extra)
    return before + base + after
}

private data class ExtraSpec(
    val icon: Int,
    val command: ControlCommand,
    val label: String,
    val slot: Int,
)

/**
 * Theme accent mirrored by Theme.kt into the widget prefs (the same
 * value Surfaces.kt paints the widget from); 0 when never mirrored.
 */
internal fun mirroredAccentArgb(context: Context): Int =
    context.getSharedPreferences("navora_widget", Context.MODE_PRIVATE)
        .getInt("theme_accent_argb", 0)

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
        .apply {
            val accent = mirroredAccentArgb(context)
            if (accent != 0) setColor(accent)
        }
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
