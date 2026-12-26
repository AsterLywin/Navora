package io.github.asterlywin.navora.player.api

import io.github.asterlywin.navora.core.dspmath.DspSettings
import io.github.asterlywin.navora.core.dspmath.LevelReading
import io.github.asterlywin.navora.core.model.Track
import io.github.asterlywin.navora.core.settingsschema.ButtonAction
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

enum class RepeatMode { OFF, ALL, ONE }

/** Immutable snapshot of playback, as the UI sees it. */
data class PlaybackState(
    val queue: List<Track> = emptyList(),
    val currentIndex: Int = -1,
    val isPlaying: Boolean = false,
    /** User intent: true while playing OR buffering/reconnecting towards play.
     *  Toggle decisions must use this, not [isPlaying] (false while buffering). */
    val playWhenReady: Boolean = false,
    /** True while the player is buffering (playWhenReady but not yet audible). */
    val isBuffering: Boolean = false,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val shuffle: Boolean = false,
    val repeat: RepeatMode = RepeatMode.OFF,
    /** Anti-repeat shuffle preference (applies when shuffle is on). */
    val smartShuffle: Boolean = true,
    val sleepTimerEndsAtMs: Long? = null,
    /** W7: full sleep-timer state (event, remaining, waiting); null = off. */
    val sleepTimer: SleepTimerState? = null,
    /** W7: queue suspended (audit §3-8) — does not advance/consume. */
    val queueSuspended: Boolean = false,
    /** A-B part repeat points (W3, AIMP partRepeat); null = not set. */
    val abRepeatStartMs: Long? = null,
    val abRepeatEndMs: Long? = null,
    val errorMessage: String? = null,
    /** Live ICY stream title (radio), null for files. */
    val streamTitle: String? = null,
    /** True while a dropped stream is being reconnected (phase 6). */
    val reconnecting: Boolean = false,
) {
    val currentTrack: Track? get() = queue.getOrNull(currentIndex)
    val hasNext: Boolean
        get() = queue.isNotEmpty() && (repeat == RepeatMode.ALL || currentIndex < queue.lastIndex)
    val hasPrevious: Boolean get() = queue.isNotEmpty() && currentIndex > 0
}

/**
 * The playback contract the UI talks to. The Android implementation lives in
 * player:service (Media3); the future Windows engine implements the same contract.
 * The contract/implementation split is Podium's best architectural lesson (GPL-3.0,
 * credited in NOTICE); this contract is written for Navora's classic-player scope.
 */
interface PlaybackController {
    val state: StateFlow<PlaybackState>

    /** Replace the queue and start at [startIndex]. */
    fun playQueue(tracks: List<Track>, startIndex: Int = 0, startPositionMs: Long = 0L)

    /**
     * Replace the queue, optionally shuffled from the start: the track at
     * [startIndex] plays first, the rest is shuffled, and the original order
     * is preserved so unshuffling restores it. Default delegates to the plain
     * [playQueue] (shuffle ignored) so existing implementations keep working;
     * the Android service overrides it. No defaults here: defaulted overloads
     * would make plain `playQueue(tracks, index)` calls ambiguous.
     */
    fun playQueue(
        tracks: List<Track>,
        startIndex: Int,
        startPositionMs: Long,
        shuffle: Boolean,
    ) {
        playQueue(tracks, startIndex, startPositionMs)
    }

    /** Insert after the current track (or start playing when the queue is empty). */
    fun playNext(track: Track)

    /** Append to the end of the queue. */
    fun addToQueue(track: Track)

    /** AIMP "Add to queue beginning". Default: play-next order reversed is wrong,
     * so implementations with a real queue override this. */
    fun addToQueueBeginning(tracks: List<Track>) {
        tracks.forEach { addToQueue(it) }
    }

    fun addAllToQueue(tracks: List<Track>) {
        tracks.forEach { addToQueue(it) }
    }

    fun playNextAll(tracks: List<Track>) {
        tracks.asReversed().forEach { playNext(it) }
    }

    fun removeFromQueue(index: Int)
    fun moveInQueue(fromIndex: Int, toIndex: Int)
    fun clearQueue()

    fun play()
    fun pause()
    fun togglePlayPause()
    fun next()
    fun previous()

    /**
     * The previous track itself, never [previous]'s restart-if-deep
     * behaviour. Button actions (headset/volume PREVIOUS) mean a track
     * change, so they use this; the default keeps old implementations
     * working by delegating to [previous].
     */
    fun previousTrack() {
        previous()
    }
    fun seekTo(positionMs: Long)
    fun seekToIndex(index: Int)
    fun setShuffle(enabled: Boolean)
    fun setSmartShuffle(enabled: Boolean)
    fun setRepeat(mode: RepeatMode)

    /** Sleep timer: pause after [minutes]; 0 cancels. */
    fun setSleepTimer(minutes: Int)

    /** W7 sleep timer with a full event plan (audit §4-4); null cancels. */
    fun setSleepTimerPlan(plan: SleepTimerPlan?) {
        if (plan == null) {
            setSleepTimer(0)
        } else if (plan.event == SleepEvent.ELAPSED) {
            setSleepTimer(plan.sanitized().minutes)
        }
    }

    /** W7: suspend/resume the queue (audit §3-8). */
    fun setQueueSuspended(suspended: Boolean) {}

    /** A-B part repeat cycle: set A at position -> set B -> clear (W3). */
    fun cycleAbRepeat() {}

    fun stop()

    // Phase 5 extended control commands (AIMP-breadth remote control).
    /** Jump forward by the configured seek step. */
    fun seekForward() {}
    /** Jump back by the configured seek step. */
    fun seekBackward() {}
    /** Toggle shuffle on/off. */
    fun toggleShuffle() {}
    /** Cycle repeat off -> all -> one -> off. */
    fun cycleRepeat() {}
    /** Play the next album in the queue (first track of it), if any. */
    fun nextAlbum() {}
    /** Play the previous album in the queue, if any. */
    fun previousAlbum() {}
    /** Toggle favorite on the current track. */
    fun toggleFavoriteCurrent() {}
    /** Stop playback and clear the queue (the "exit" command). */
    fun stopAndClear() {}
    /**
     * A rating was just persisted for [trackId]; refresh any queued copy so
     * now-playing/queue surfaces show it without rebuilding the queue.
     */
    fun onTrackRated(trackId: Long, rating: Int) {}
}

/** Every extended command a remote surface (widget, Tile, Auto, headset,
 *  shortcut, custom session command) can ask for, by stable name. */
enum class ControlCommand {
    PLAY, PAUSE, TOGGLE, NEXT, PREVIOUS, STOP, STOP_AND_CLEAR,
    SEEK_FORWARD, SEEK_BACKWARD, TOGGLE_SHUFFLE, CYCLE_REPEAT,
    NEXT_ALBUM, PREVIOUS_ALBUM, TOGGLE_FAVORITE,
}

/**
 * Same-process playback mirror for surfaces outside the UI (widget, Tile).
 * The service publishes every state change here; surfaces read the latest
 * snapshot without binding. Empty queue / no track is a normal value.
 */
object PlaybackBus {
    val state = MutableStateFlow(PlaybackState())
}

/** Phase 5 control behaviour, mirrored from settings into the service. */
data class ControlSettings(
    val resumeOnHeadsetConnect: Boolean = false,
    val pauseOnHeadsetDisconnect: Boolean = true,
    val resumeOnBluetoothConnect: Boolean = false,
    val pauseOnBluetoothDisconnect: Boolean = true,
    val headsetDoublePressNext: Boolean = true,
    val seekStepSeconds: Int = 15,
    // W5 control behaviour; defaults match NavoraSettings (mirrored by SettingsStore).
    val pauseOnMute: Boolean = false,
    val playOnUnmute: Boolean = false,
    val headsetTriplePressPrev: Boolean = true,
    val jumpBackAfterLongPause: Boolean = false,
    /** Auto-bookmark only tracks longer than this; 0 = every track. */
    val autoBookmarkThresholdSeconds: Int = 0,
    /** Stop the service after this many paused minutes; 0 = never. */
    val autoCloseIdleMinutes: Int = 0,
    /** Start playing the restored queue when the service (re)starts. Mirrored
     *  from NavoraSettings.resumeOnStart by SettingsStore; default off here so
     *  an unmirrored bus never autoplays. */
    val resumeOnStart: Boolean = false,
    /** Arm the sleep timer for this many minutes when playback first starts
     *  after a restore; 0 = off. Mirrored from NavoraSettings.sleepTimerMinutes. */
    val sleepTimerMinutes: Int = 0,
    val showLibraryInAuto: Boolean = true,
    val showFavoritesInAuto: Boolean = true,
    val showFoldersInAuto: Boolean = true,
    /** Play/pause fade duration ms, 0..3000; 0 = instant. Mirrored from
     *  NavoraSettings.playPauseFadeMs by SettingsStore. */
    val playPauseFadeMs: Int = 300,
    /** Selectable headset press actions, mirrored from NavoraSettings.
     *  Defaults reproduce the old fixed behaviour (single = play/pause,
     *  double = next, triple = previous track); the legacy
     *  [headsetDoublePressNext]/[headsetTriplePressPrev] booleans above
     *  are kept harmless for old backups and no longer drive behaviour. */
    val headsetSinglePress: ButtonAction = ButtonAction.PLAY_PAUSE,
    val headsetDoublePress: ButtonAction = ButtonAction.NEXT,
    val headsetTriplePress: ButtonAction = ButtonAction.PREVIOUS,
) {
    fun sanitized(): ControlSettings = copy(
        playPauseFadeMs = playPauseFadeMs.coerceIn(0, PlayPauseFade.MAX_FADE_MS),
        seekStepSeconds = seekStepSeconds.coerceIn(5, 60),
        autoBookmarkThresholdSeconds = autoBookmarkThresholdSeconds.coerceIn(0, 24 * 60 * 60),
        autoCloseIdleMinutes = autoCloseIdleMinutes.coerceIn(0, 24 * 60),
        sleepTimerMinutes = sleepTimerMinutes.coerceIn(0, 24 * 60),
    )
}

object ControlBus {
    val settings = MutableStateFlow(ControlSettings())
}

/**
 * Same-process DSP channel between the UI and the playback service.
 * The service observes [settings] and reshapes the audio chain live;
 * [level] and [output] flow back for the DSP manager page.
 */
object DspBus {
    val settings = MutableStateFlow(DspSettings())
    val level = MutableStateFlow(LevelReading())
    val output = MutableStateFlow(OutputReport())
}

/** Why bit-perfect is or is not engaged right now. */
enum class BitPerfectState {
    /** Not requested. */
    OFF,

    /** Requested, but this Android version has no bit-perfect mixer (pre-14). */
    UNSUPPORTED_ANDROID,

    /** Requested, but no USB audio device is attached. */
    NO_USB_DEVICE,

    /** Requested and a USB device is there, but it offers no bit-perfect mode. */
    DEVICE_UNSUPPORTED,

    /** The system mixer is in bit-perfect mode and DSP is bypassed. */
    ACTIVE,
}

/**
 * What the sound is really doing: the output device and the current file's
 * format, as reported by the player and the system. Nulls mean "not known
 * yet" (nothing loaded), never a guess.
 */
data class OutputReport(
    val deviceName: String? = null,
    val deviceType: String? = null,
    val isUsb: Boolean = false,
    val sampleRateHz: Int? = null,
    val channelCount: Int? = null,
    val codec: String? = null,
    val bitrateKbps: Int? = null,
    val bitPerfect: BitPerfectState = BitPerfectState.OFF,
)


/** Phase 6 stream behaviour, mirrored from settings into the service. */
data class StreamSettings(
    val bufferSeconds: Int = 15,
    val reconnect: Boolean = true,
    val reconnectAttempts: Int = 5,
    val networkTimeoutSeconds: Int = 15,
    /**
     * User-Agent header for HTTP stream playback (radio + network HTTP),
     * mirrored from the settings choice by SettingsStore. Read at every
     * stream open, so a change applies to the next stream/reconnect
     * without restarting the service.
     */
    val userAgent: String = DEFAULT_USER_AGENT,
) {
    fun sanitized(): StreamSettings = copy(
        bufferSeconds = bufferSeconds.coerceIn(2, 120),
        reconnectAttempts = reconnectAttempts.coerceIn(0, 10),
        networkTimeoutSeconds = networkTimeoutSeconds.coerceIn(3, 60),
        // A header value must never carry CR/LF (request splitting).
        userAgent = userAgent.filter { it >= ' ' && it != '\u007F' }
            .trim().take(256).ifBlank { DEFAULT_USER_AGENT },
    )

    companion object {
        const val DEFAULT_USER_AGENT = "Navora"
    }
}

object StreamBus {
    val settings = MutableStateFlow(StreamSettings())
}

/**
 * Bounded auto-skip after a local (non-stream) playback error: a corrupt file
 * must not stop the queue, but a queue where everything is corrupt must not
 * spin forever. Pure so the bound is unit-tested; the service owns the
 * consecutive-skip counter and resets it when playback reaches READY.
 */
object PlaybackErrorPolicy {
    /** At most this many consecutive error skips, however large the queue. */
    const val MAX_CONSECUTIVE_SKIPS = 10

    fun maxConsecutiveSkips(queueSize: Int): Int =
        minOf(queueSize.coerceAtLeast(0), MAX_CONSECUTIVE_SKIPS)

    /**
     * True when another skip is allowed: there is a next item to try and the
     * consecutive-skip budget for this queue is not exhausted yet.
     * [consecutiveSkips] is how many skips have already happened since the
     * last successful READY.
     */
    fun shouldAutoSkip(consecutiveSkips: Int, queueSize: Int, hasNext: Boolean): Boolean =
        hasNext && consecutiveSkips < maxConsecutiveSkips(queueSize)
}
