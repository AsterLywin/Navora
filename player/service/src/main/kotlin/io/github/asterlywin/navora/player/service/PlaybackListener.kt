@file:OptIn(UnstableApi::class)

package io.github.asterlywin.navora.player.service

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.bluetooth.BluetoothDevice
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.database.ContentObserver
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.media.AudioManager
import android.net.Uri
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.PowerManager
import android.os.Looper
import android.provider.Settings
import android.util.Log
import android.view.KeyEvent
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.ForwardingPlayer
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Rating
import androidx.media3.common.Player
import androidx.media3.common.TrackSelectionParameters
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.source.MediaSource
import androidx.media3.extractor.metadata.icy.IcyInfo
import androidx.media3.extractor.metadata.id3.TextInformationFrame
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.DefaultAudioSink
import androidx.media3.session.CommandButton
import androidx.media3.session.LibraryResult
import androidx.media3.session.MediaLibraryService
import androidx.media3.session.MediaSession
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionCommands
import androidx.media3.session.SessionError
import androidx.media3.session.SessionResult
import com.google.common.collect.ImmutableList
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import io.github.asterlywin.navora.core.database.LibraryRepository
import io.github.asterlywin.navora.core.domain.PlaybackStatsPolicy
import io.github.asterlywin.navora.core.database.NavoraDatabase
import io.github.asterlywin.navora.core.dspmath.CrossfadeRules
import io.github.asterlywin.navora.core.dspmath.DspSettings
import io.github.asterlywin.navora.core.dspmath.ReplayGainMath
import io.github.asterlywin.navora.core.model.Track
import io.github.asterlywin.navora.core.settingsschema.AppearanceLogic
import io.github.asterlywin.navora.core.settingsschema.ButtonAction
import io.github.asterlywin.navora.core.settingsschema.NotificationButton
import io.github.asterlywin.navora.player.api.AbRepeatState
import io.github.asterlywin.navora.player.api.AutoCloseLogic
import io.github.asterlywin.navora.player.api.nextAbRepeat
import io.github.asterlywin.navora.player.api.BitPerfectState
import io.github.asterlywin.navora.player.api.ControlBus
import io.github.asterlywin.navora.player.api.ControlCommand
import io.github.asterlywin.navora.player.api.CrossfadeChoice
import io.github.asterlywin.navora.player.api.DspBus
import io.github.asterlywin.navora.player.api.HeadsetKeyLogic
import io.github.asterlywin.navora.player.api.HeadsetPressLogic
import io.github.asterlywin.navora.player.api.PauseBetweenLogic
import io.github.asterlywin.navora.player.api.PreviousLogic
import io.github.asterlywin.navora.player.api.ShakeDetector
import io.github.asterlywin.navora.player.api.ShakeGuard
import io.github.asterlywin.navora.player.api.StartActionLogic
import io.github.asterlywin.navora.player.api.headsetPressWindowMs
import io.github.asterlywin.navora.player.api.PlayPauseFade
import io.github.asterlywin.navora.player.api.PlaybackBus
import io.github.asterlywin.navora.player.api.PlaybackErrorPolicy
import io.github.asterlywin.navora.player.api.PlaybackState
import io.github.asterlywin.navora.player.api.QueueManager
import io.github.asterlywin.navora.player.api.rewriteRestorePlan
import io.github.asterlywin.navora.player.api.StreamBus
import io.github.asterlywin.navora.player.api.TickerPolicy
import io.github.asterlywin.navora.sources.network.CredentialStore
import io.github.asterlywin.navora.sources.network.HlsStream
import io.github.asterlywin.navora.sources.network.NetworkDataSource
import io.github.asterlywin.navora.sources.network.NetworkSourceStore
import io.github.asterlywin.navora.sources.network.ProxyStore
import io.github.asterlywin.navora.sources.network.StreamDataSourceFactory
import io.github.asterlywin.navora.sources.network.ReconnectPolicy
import io.github.asterlywin.navora.player.api.RepeatMode
import io.github.asterlywin.navora.player.api.SleepEvent
import io.github.asterlywin.navora.player.api.SleepTimerLogic
import io.github.asterlywin.navora.player.api.SleepTimerPlan
import io.github.asterlywin.navora.player.api.SleepTimerState
import java.time.ZoneId
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull


/** ExoPlayer listener: transitions, errors, reconnect and stats. Extracted from PlaybackService; behavior unchanged. */
internal fun PlaybackService.createPlayerListener(): Player.Listener = object : Player.Listener {
    override fun onAudioSessionIdChanged(audioSessionId: Int) {
        DspBus.audioSessionId.value = audioSessionId
    }

    override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
        // Focus-loss / becoming-noisy pauses happen inside
        // ExoPlayer and bypass pause(): they still cancel a
        // pending unmute-resume (audit item 13).
        if (!playWhenReady &&
            (reason == Player.PLAY_WHEN_READY_CHANGE_REASON_AUDIO_FOCUS_LOSS ||
                reason == Player.PLAY_WHEN_READY_CHANGE_REASON_AUDIO_BECOMING_NOISY)
        ) {
            wasPlayingBeforeMute = false
        }
        refreshShakeRegistration()
        // Our own fade completion pausing/stopping is not external.
        if (applyingFadeEndAction) return
        if (playWhenReady) {
            // External resume (notification/session/Bluetooth) after
            // a faded pause: gain is still 0 and no ramp is running,
            // so arm the fade-in here or it would play stuck silent.
            // Our own play() arms pendingFadeIn/the ramp itself.
            if (fadeGain < 1f && fadeJob?.isActive != true &&
                !pendingFadeIn && pendingFadeEndAction == null
            ) {
                if (playPauseFadeMs() > 0) {
                    pendingFadeIn = true
                    if (player.isPlaying) startPendingFadeIn()
                } else {
                    fadeGain = 1f
                    applyFadeGain()
                }
            }
        } else if (reason != Player.PLAY_WHEN_READY_CHANGE_REASON_AUDIO_FOCUS_LOSS) {
            // External pause/stop/becoming-noisy: audio already cut,
            // so cancel any ramp and restore exact full gain for
            // the next start. Audio-focus loss is transient and
            // ExoPlayer resumes by itself, so it must not cancel a
            // user's fade-out-to-pause intent.
            if (fadeJob?.isActive == true || pendingFadeIn) {
                cancelFadeRamp(restoreGain = 1f)
                pendingFadeIn = false
            }
        }
    }

    override fun onIsPlayingChanged(isPlaying: Boolean) {
        refreshShakeRegistration()
        if (isPlaying) {
            // The idle ticker polls slowly; do not count the gap.
            lastTickAtMs = System.currentTimeMillis()
            // Covers session/headset play that bypasses play() above;
            // play() already cleared pausedAtMs when it applied the jump.
            applyJumpBackIfNeeded()
            // Fade-in starts when audio is audible, not buffering.
            startPendingFadeIn()
        } else if (!player.playWhenReady &&
            player.playbackState != Player.STATE_ENDED
        ) {
            // A real pause, not buffering (playWhenReady stays true then).
            pausedAtMs = System.currentTimeMillis()
        }
        publishState()
        if (!isPlaying) {
            flushItemStats(completed = false)
            // Pause: exact resume point + position, ungated.
            saveAutoBookmark(force = true)
            persistQueueMeta()
        }
        refreshIdleCloseTimer()
    }

    override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
        // A seek/natural advance away from the rewrite-captured
        // track (raw session seeks included) ends the guard's
        // claim: finish must not yank playback back. Playlist
        // changes are covered by the queue generation instead.
        val guard = rewriteGuard
        if (guard != null && !playerTrimmed &&
            (reason == Player.MEDIA_ITEM_TRANSITION_REASON_SEEK ||
                reason == Player.MEDIA_ITEM_TRANSITION_REASON_AUTO) &&
            player.currentMediaItemIndex != guard.capturedQueueIndex
        ) {
            guard.userMoved = true
        }
        // A track change cancels a play/pause fade ramp. Exceptions:
        // a crossfade's own seek (the fade composes with it, both
        // songs keep fading) and playlist changes (loadQueueIntoPlayer
        // already made the fade decision for the new queue).
        if (crossfader?.isFading != true &&
            reason != Player.MEDIA_ITEM_TRANSITION_REASON_PLAYLIST_CHANGED
        ) {
            when {
                pendingFadeEndAction != null &&
                    reason == Player.MEDIA_ITEM_TRANSITION_REASON_SEEK -> {
                    // User picked another track mid fade-out: they
                    // want to hear it, so cancel pause/stop, ramp up.
                    startFadeRamp(
                        targetGain = 1f,
                        fullDurationMs = playPauseFadeMs(),
                        endAction = null,
                    )
                }
                pendingFadeEndAction != null -> {
                    // Natural advance/repeat mid fade-out: the
                    // pause/stop intent stands, apply it now instead
                    // of ramping on the new track.
                    fadeJob?.cancel()
                    fadeJob = null
                    fadeGain = 0f
                    applyFadeGain()
                    completeFadeEndAction()
                }
                pendingFadeIn ||
                    (fadeJob?.isActive == true && fadeTargetGain == 1f) -> {
                    cancelFadeRamp(restoreGain = 1f)
                    pendingFadeIn = false
                }
                // Faded pause (gain 0, no ramp) then a seek to
                // another track while paused: stay silent-paused;
                // play() will fade in. Nothing to cancel.
            }
        }
        pausedAtMs = 0L
        abRepeatStartMs = null
        abRepeatEndMs = null
        streamTitle = null
        reconnectAttempt = 0
        reconnecting = false
        reconnectJob?.cancel()
        // The queue still points at the item that just ended here;
        // publishState() below syncs it to the new item.
        flushItemStats(
            completed = reason == Player.MEDIA_ITEM_TRANSITION_REASON_AUTO,
        )
        // W7 sleep timer: a natural advance consumes one allowed track.
        val sleep = sleepState
        if (sleep != null &&
            reason == Player.MEDIA_ITEM_TRANSITION_REASON_AUTO
        ) {
            sleepState = SleepTimerLogic.onTrackAdvanced(
                sleep,
                queueSize = queueManager.queue.size,
                currentIndex = player.currentMediaItemIndex,
            )
            if (sleepState?.stopAtCurrentTrackEnd == true) {
                crossfader?.stop()
                refreshPlayerTrim()
            }
        }
        resetItemStats()
        applyReplayGain()
        val seedPeak = queueManager.queue
            .getOrNull(player.currentMediaItemIndex)
            ?.let { it.replayGainTrackPeak ?: it.replayGainAlbumPeak }
        mainChain.onTrackChanged(seedPeak)
        helperChain.onTrackChanged(seedPeak)
        publishOutput(force = true)
        updateWakeMode()
        publishState()
        persistQueueMeta()
        ensureArtworkCached(queueManager.current)
    }

    override fun onPlaybackStateChanged(playbackState: Int) {
        if (playbackState == Player.STATE_READY) {
            reconnectAttempt = 0
            reconnecting = false
            consecutiveErrorSkips = 0
            publishState(error = null)
            if (player.playWhenReady) maybeArmSleepTimerFromSettings()
        }
        if (playbackState == Player.STATE_BUFFERING ||
            playbackState == Player.STATE_IDLE
        ) {
            publishState()
        }
        if (playbackState == Player.STATE_ENDED) {
            flushItemStats(completed = true)
            // W7: stopping at this track's end was the timer's job; it
            // is done now. A suspended queue stays suspended.
            if (sleepState?.stopAtCurrentTrackEnd == true) {
                sleepState = null
                sleepJob?.cancel()
                sleepJob = null
                refreshPlayerTrim()
            }
            persistQueueMeta()
            publishState()
            refreshIdleCloseTimer()
            maybeAdvanceAfterPauseBetween()
        }
    }

    override fun onMetadata(metadata: androidx.media3.common.Metadata) {
        var icyTitle: String? = null
        var id3Title: String? = null
        var id3Artist: String? = null
        for (i in 0 until metadata.length()) {
            when (val entry = metadata.get(i)) {
                is IcyInfo -> icyTitle = entry.title
                is TextInformationFrame -> when (entry.id) {
                    "TIT2" -> id3Title = entry.value
                    "TPE1" -> id3Artist = entry.value
                }
            }
        }
        // ICY is the live title for progressive radio. HLS has no
        // ICY; its segments may carry ID3 (TIT2/TPE1), which is the
        // honest equivalent — used only for HLS tracks, so a local
        // file's tags never masquerade as a live stream title, and
        // a segment without ID3 keeps the previous title instead of
        // clearing it. No title is ever invented: with neither, the
        // station/track name stays.
        val current = queueManager.current
        val title = when {
            !icyTitle.isNullOrBlank() -> icyTitle.orEmpty()
            id3Title != null && current != null &&
                HlsStream.isHls(current.uri, current.mimeType) -> {
                val artist = id3Artist?.trim()?.takeIf { it.isNotEmpty() }
                val song = id3Title.trim()
                if (artist != null && !song.contains(artist, ignoreCase = true)) {
                    "$artist - $song"
                } else {
                    song
                }
            }
            else -> return
        }
        // Stream-controlled text: cap it before it reaches state,
        // the widget broadcast and the notification.
        val capped = title.trim().take(512).takeIf { it.isNotEmpty() }
        if (capped != streamTitle) {
            streamTitle = capped
            publishState()
        }
    }

    override fun onPlayerError(error: PlaybackException) {
        // Our own in-place rewrite truncated the playing file:
        // hold this track (no auto-skip, no error surface); the
        // rewrite-finish handler reopens it at the same position.
        val guard = rewriteGuard
        if (guard != null && !guard.userMoved &&
            guard.queueGeneration == queueGeneration &&
            queueManager.current?.id == guard.trackId
        ) {
            guard.errored = true
            Log.w(PlaybackService.TAG, "Player error during file rewrite; holding track", error)
            publishState(error = null)
            return
        }
        // Offload scheduling failed on this device/format: latch
        // offload off and rebuild with the DSP chain at the same
        // index/position instead of skipping or stopping. An
        // incompatible format never reaches here (offload mode
        // ENABLED decodes it in the same player).
        if (playerOffloadMode &&
            AudioOffloadPolicy.shouldFallback(error.errorCode)
        ) {
            Log.w(PlaybackService.TAG, "Offload failed; falling back to DSP player", error)
            offloadFallbackLatched = true
            swapPlayer(offload = false, forcePrepare = true)
            publishState(error = null)
            return
        }
        // Phase 6: a dropped radio/network stream reconnects with
        // bounded exponential backoff; local file errors do not.
        val track = queueManager.current
        val settings = StreamBus.settings.value.sanitized()
        val isStream = track != null && isNetworkTrack(track)
        val delayMs = if (isStream && settings.reconnect && player.playWhenReady) {
            ReconnectPolicy.delayForAttempt(
                reconnectAttempt + 1,
                settings.reconnectAttempts,
            )
        } else {
            null
        }
        if (delayMs == null) {
            reconnecting = false
            // Local file error: skip to the next item instead of
            // stopping the queue, bounded so an all-corrupt queue
            // cannot spin. The error surfaces only when there is no
            // playable next within the skip budget.
            if (!isStream && tryAutoSkipAfterError()) return
            publishState(error = error.errorCodeName)
            return
        }
        reconnectAttempt++
        reconnecting = true
        publishState(error = null)
        reconnectJob?.cancel()
        reconnectJob = scope.launch {
            delay(delayMs)
            if (!isPlayerInitialized()) return@launch
            // Only reconnect if the user still wants this stream.
            if (queueManager.current?.id == track?.id && player.playWhenReady) {
                runCatching {
                    player.prepare()
                    player.play()
                }.onFailure { Log.e(PlaybackService.TAG, "Stream reconnect failed", it) }
            }
            reconnecting = false
            publishState()
        }
    }
}

/**
 * Full-resolution cached cover for [trackUri], if the shared artwork
 * cache holds one. The directory listing is indexed once and reused
 * until the directory's mtime changes, so mapping a whole queue to
 * media items does not list the directory per track.
 */
