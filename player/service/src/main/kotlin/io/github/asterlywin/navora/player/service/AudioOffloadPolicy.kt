package io.github.asterlywin.navora.player.service

import androidx.media3.common.PlaybackException
import io.github.asterlywin.navora.core.dspmath.DspSettings

/**
 * Pure decision for hardware audio offload (playback-stability item 1).
 *
 * Offload hands the still-compressed stream to the device's audio DSP:
 * the app process can sleep between buffers instead of decoding every
 * sample. That only works when nothing needs the decoded samples, so
 * the player built for offload carries no DSP processors at all and
 * any sample-altering setting (EQ, ReplayGain, limiter, normalizer,
 * balance, mono, speed/pitch, either crossfade) keeps the regular
 * DSP-chain player. The service rebuilds the player when this
 * decision flips; see PlaybackService.reconcilePlayerMode.
 */
internal object AudioOffloadPolicy {

    /**
     * True when playback may run on the offload player: every DSP
     * stage off or flat, speed 1, pitch 0, both crossfades off.
     *
     * [DspSettings.altersSamples] already covers EQ-audible (an
     * enabled but flat EQ does not alter samples), ReplayGain mode,
     * limiter, normalizer, balance, mono, speed, pitch and the
     * automatic crossfade. On top of it:
     * - manual-skip crossfade needs the helper player, so it blocks;
     * - bit-perfect keeps its existing bypassed-DSP player: offload
     *   routing to a USB DAC is not the mixer behaviour bit-perfect
     *   asked for, so the two never combine;
     * - EQ-auto-by-genre can switch the EQ on at the next track
     *   change, so it blocks instead of rebuilding mid-transition;
     * - [fallbackLatched] is set after an offload scheduling failure
     *   and cleared when the user changes DSP away and back, so a
     *   broken offload path is retried once per settings change,
     *   never in a loop.
     */
    fun isEligible(
        dsp: DspSettings,
        manualCrossfadeEnabled: Boolean,
        manualCrossfadeMs: Long,
        fallbackLatched: Boolean,
    ): Boolean {
        if (fallbackLatched) return false
        val safe = dsp.sanitized()
        if (safe.altersSamples) return false
        if (safe.bitPerfect || safe.eqAutoByGenre) return false
        if (manualCrossfadeEnabled && manualCrossfadeMs > 0L) return false
        return true
    }

    /**
     * True when a player error means offload scheduling itself failed
     * (the compressed stream could not be handed to / written by the
     * audio DSP), as opposed to an ordinary decode/IO error that the
     * regular error paths (auto-skip, stream reconnect) own. An
     * incompatible format is not an error at all: with offload mode
     * ENABLED (not REQUIRED) Media3 decodes it in the same player.
     */
    fun shouldFallback(errorCode: Int): Boolean =
        errorCode == PlaybackException.ERROR_CODE_AUDIO_TRACK_OFFLOAD_INIT_FAILED ||
            errorCode == PlaybackException.ERROR_CODE_AUDIO_TRACK_OFFLOAD_WRITE_FAILED
}
