@file:OptIn(UnstableApi::class)

package io.github.asterlywin.navora.player.service

import androidx.annotation.OptIn
import androidx.media3.common.Timeline
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.LoadControl
import androidx.media3.exoplayer.analytics.PlayerId
import androidx.media3.exoplayer.source.MediaSource
import androidx.media3.exoplayer.source.TrackGroupArray
import androidx.media3.exoplayer.trackselection.ExoTrackSelection
import androidx.media3.exoplayer.upstream.Allocator

/**
 * A [LoadControl] whose buffer durations can change while the player
 * lives (audit item 12: the stream-buffer setting used to apply only
 * at player construction, i.e. after a service restart).
 *
 * Decisions delegate to a [DefaultLoadControl] rebuilt on every
 * [updateBufferSeconds]; ExoPlayer asks [shouldContinueLoading] /
 * [shouldStartPlayback] continuously, so the new target governs the
 * next loading decision without rebuilding the player or dropping
 * the stream. Lifecycle calls fan out to every delegate ever built:
 * the allocator ExoPlayer actually captured belongs to the first
 * one, and its reset must not be skipped because a newer delegate
 * exists. With time-over-size prioritisation the buffer-time
 * thresholds are the governing ones, which is exactly the setting.
 */
internal class LiveLoadControl(initialBufferSeconds: Int) : LoadControl {

    @Volatile
    private var delegate: DefaultLoadControl = build(initialBufferSeconds)

    private val delegates = mutableListOf(delegate)

    @Volatile
    var bufferSeconds: Int = initialBufferSeconds
        private set

    /** Apply a new buffer target; no-op when unchanged. */
    @Synchronized
    fun updateBufferSeconds(seconds: Int) {
        val safe = seconds.coerceIn(2, 120)
        if (safe == bufferSeconds) return
        bufferSeconds = safe
        delegate = build(safe)
        delegates += delegate
    }

    private fun build(seconds: Int): DefaultLoadControl {
        val bufferMs = seconds.coerceIn(2, 120) * 1000
        return DefaultLoadControl.Builder()
            .setBufferDurationsMs(
                /* minBufferMs = */ bufferMs,
                // Capped: bufferSeconds=120 used to mean a 240 s max
                // buffer (tens of MB of decoded-ahead lossless audio).
                /* maxBufferMs = */ (bufferMs * 2).coerceIn(bufferMs, 90_000),
                /* bufferForPlaybackMs = */ minOf(2_500, bufferMs),
                /* bufferForPlaybackAfterRebufferMs = */ minOf(5_000, bufferMs),
            )
            .setPrioritizeTimeOverSizeThresholds(true)
            .build()
    }

    override fun onPrepared(playerId: PlayerId) {
        synchronized(this) { delegates.forEach { it.onPrepared(playerId) } }
    }

    override fun onTracksSelected(
        parameters: LoadControl.Parameters,
        trackGroups: TrackGroupArray,
        trackSelections: Array<out ExoTrackSelection?>,
    ) {
        @Suppress("UNCHECKED_CAST")
        delegate.onTracksSelected(
            parameters,
            trackGroups,
            trackSelections as Array<ExoTrackSelection?>,
        )
    }

    override fun onStopped(playerId: PlayerId) {
        synchronized(this) { delegates.forEach { it.onStopped(playerId) } }
    }

    override fun onReleased(playerId: PlayerId) {
        synchronized(this) { delegates.forEach { it.onReleased(playerId) } }
    }

    override fun getAllocator(playerId: PlayerId): Allocator =
        delegate.getAllocator(playerId)

    override fun getBackBufferDurationUs(playerId: PlayerId): Long =
        delegate.getBackBufferDurationUs(playerId)

    override fun retainBackBufferFromKeyframe(playerId: PlayerId): Boolean =
        delegate.retainBackBufferFromKeyframe(playerId)

    override fun shouldContinueLoading(
        parameters: LoadControl.Parameters,
    ): Boolean = delegate.shouldContinueLoading(parameters)

    override fun shouldContinuePreloading(
        playerId: PlayerId,
        timeline: Timeline,
        mediaPeriodId: MediaSource.MediaPeriodId,
        bufferedDurationUs: Long,
    ): Boolean = delegate.shouldContinuePreloading(
        playerId, timeline, mediaPeriodId, bufferedDurationUs,
    )

    override fun shouldStartPlayback(
        parameters: LoadControl.Parameters,
    ): Boolean = delegate.shouldStartPlayback(parameters)
}
