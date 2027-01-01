package io.github.asterlywin.navora.player.api

import io.github.asterlywin.navora.core.dspmath.DspSettings
import io.github.asterlywin.navora.core.dspmath.LevelReading
import io.github.asterlywin.navora.core.model.Track
import io.github.asterlywin.navora.core.settingsschema.ButtonAction
import io.github.asterlywin.navora.core.settingsschema.NavoraSettings
import io.github.asterlywin.navora.core.settingsschema.StartAction
import io.github.asterlywin.navora.core.settingsschema.effectiveStartAction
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
    /**
     * SystemClock.uptimeMillis() when [positionMs] was sampled from
     * the player. UI interpolation anchors HERE, not at receipt time,
     * so publish/recompose latency does not make the shown position
     * (seekbar, lyrics highlight) systematically lag. 0 = unknown
     * (restored/default state): anchor at receipt as before.
     */
    val positionSampledAtUptimeMs: Long = 0L,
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
    /** A-B part repeat points (W3, the reference player partRepeat); null = not set. */
    val abRepeatStartMs: Long? = null,
    val abRepeatEndMs: Long? = null,
    val errorMessage: String? = null,
    /** Live ICY stream title (radio), null for files. */
    val streamTitle: String? = null,
    /** True while a dropped stream is being reconnected (phase 6). */
    val reconnecting: Boolean = false,
    /**
     * True until the persisted queue restore has settled. The initial
     * state is empty-but-unknown, not genuinely empty: UI must show a
     * loading state instead of the empty player during app start
     * (a restored-open player sheet otherwise flashes "nothing is
     * playing" before the queue lands). Publishers that know the
     * queue is final set this false.
     */
    val restorePending: Boolean = true,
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

    /** Reference-player "Add to queue beginning". Default: play-next order reversed is wrong,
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

    // Phase 5 extended control commands (the reference player-breadth remote control).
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
    /** Bookmark the current track at the current position. */
    fun addBookmarkCurrent() {}
    /** Stop playback and clear the queue (the "exit" command). */
    fun stopAndClear() {}
    /**
     * A rating was just persisted for [trackId]; refresh any queued copy so
     * now-playing/queue surfaces show it without rebuilding the queue.
     */
    fun onTrackRated(trackId: Long, rating: Int) {}

    /**
     * ReplayGain analysis finished for [trackId] and was persisted;
     * refresh queued copies and apply the gain live when it is the
     * current track, instead of waiting for the next queue load.
     */
    fun onAnalyzedReplayGain(trackId: Long, gainDb: Float, peak: Float) {}

    /**
     * A favorite toggle was persisted elsewhere (now-playing heart,
     * library, gesture); refresh queued copies so the heart, overflow
     * menu, widget and notification all show it immediately instead
     * of the stale queue snapshot.
     */
    fun onTrackFavoriteChanged(trackId: Long, favorite: Boolean) {}

    /**
     * Tag metadata was edited and persisted for [track]; refresh any
     * queued copy and the live media item's metadata so now-playing,
     * mini-player, notification, widget and queue rows show the new
     * title/artist/album immediately, without touching playback
     * position or queue index.
     */
    fun onTrackMetadataChanged(track: Track) {}

    /**
     * The file behind [trackId] is about to be rewritten in place
     * (tag/lyrics edit). When it is the current track, the player
     * guards it: a read error from the truncation must not auto-skip,
     * and [onTrackFileRewriteFinished] reopens it at the same
     * position with the same play/pause state.
     */
    fun onTrackFileRewriteStarted(trackId: Long) {}

    /**
     * The rewrite attempt ended. [fileRewritten] false means no bytes
     * were touched (consent denied/refused): playback is left alone
     * unless the guard had to swallow an error.
     */
    fun onTrackFileRewriteFinished(trackId: Long, fileRewritten: Boolean) {}
}

/**
 * Where playback resumes after the current file was rewritten under
 * the player and it errored mid-rewrite: the captured position plus
 * the wall-clock elapsed while it was playing, clamped to the track.
 * Paused playback resumes exactly where it was captured.
 */
fun rewriteRestorePositionMs(
    capturedMs: Long,
    elapsedMs: Long,
    wasPlaying: Boolean,
    durationMs: Long,
): Long {
    val target = capturedMs.coerceAtLeast(0L) +
        if (wasPlaying) elapsedMs.coerceAtLeast(0L) else 0L
    return if (durationMs > 0L) target.coerceAtMost(durationMs) else target
}

/** Every extended command a remote surface (widget, Tile, Auto, headset,
 *  shortcut, custom session command) can ask for, by stable name. */
enum class ControlCommand {
    PLAY, PAUSE, TOGGLE, NEXT, PREVIOUS, STOP, STOP_AND_CLEAR,
    SEEK_FORWARD, SEEK_BACKWARD, TOGGLE_SHUFFLE, CYCLE_REPEAT,
    NEXT_ALBUM, PREVIOUS_ALBUM, TOGGLE_FAVORITE,
    /** Bookmark the current track at the current position (remote). */
    ADD_BOOKMARK,
}

/**
 * Same-process playback mirror for surfaces outside the UI (widget, Tile).
 * The service publishes every state change here; surfaces read the latest
 * snapshot without binding. Empty queue / no track is a normal value.
 */
object PlaybackBus {
    val state = MutableStateFlow(PlaybackState())

    /**
     * Foreground UI surfaces currently showing playback (the Activity
     * between ON_START and ON_STOP). The service publishes the position
     * at full rate only while this is non-zero; background playback
     * publishes slowly (see [TickerPolicy]) instead of waking every
     * collector 2x/s for a screen nobody sees. A refcount, not a flag,
     * so overlapping surfaces/activities cannot clear each other.
     */
    val uiSubscriberCount = MutableStateFlow(0)

    fun acquireUiSubscriber() {
        synchronized(uiSubscriberCount) {
            uiSubscriberCount.value += 1
        }
    }

    fun releaseUiSubscriber() {
        synchronized(uiSubscriberCount) {
            uiSubscriberCount.value =
                (uiSubscriberCount.value - 1).coerceAtLeast(0)
        }
    }
}

/**
 * Background-playback cost policy (pure, unit-tested): how often the
 * service ticker may publish state and write to the database while
 * playing. Explicit actions (pause/seek/transition/close) always
 * publish and persist immediately; these gates only bound the
 * periodic work.
 */
object TickerPolicy {
    /** Position publish cadence while a UI surface is visible. */
    const val UI_PUBLISH_MS = 500L

    /** Position publish cadence with no UI subscriber. */
    const val BACKGROUND_PUBLISH_MS = 5_000L

    /**
     * Periodic queue-meta persist cadence while playing. Pause,
     * transition and close persist immediately, so a process death
     * loses at most this much position — the old 5s cadence bought
     * 15s of position for ~720 database writes an hour.
     */
    const val PERSIST_INTERVAL_MS = 20_000L

    /** Auto-bookmark rewrites only after the position moved this far. */
    const val AUTO_BOOKMARK_MIN_MOVE_MS = 10_000L

    /**
     * Whether the ticker may publish a position-only state now.
     * [msSinceLastPublish] is measured from the last ticker publish;
     * a visible UI always gets the full rate.
     */
    fun shouldPublishPosition(
        hasUiSubscriber: Boolean,
        msSinceLastPublish: Long,
    ): Boolean = hasUiSubscriber ||
        msSinceLastPublish >= BACKGROUND_PUBLISH_MS

    /** Whether the periodic (not event-driven) persist is due. */
    fun shouldPersistPeriodically(msSinceLastPersist: Long): Boolean =
        msSinceLastPersist >= PERSIST_INTERVAL_MS

    /**
     * Whether an auto-bookmark write is worth its delete+insert:
     * forced writes (pause/close), a different track, or a position
     * that moved at least [AUTO_BOOKMARK_MIN_MOVE_MS] since the last
     * saved one. A null [lastTrackId] means nothing saved yet.
     */
    fun shouldSaveAutoBookmark(
        lastTrackId: Long?,
        lastPositionMs: Long,
        trackId: Long,
        positionMs: Long,
        force: Boolean,
    ): Boolean = force || lastTrackId != trackId ||
        kotlin.math.abs(positionMs - lastPositionMs) >=
        AUTO_BOOKMARK_MIN_MOVE_MS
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
    // Cold-start batch: these used to reach the service only through
    // the Activity (autoBookmark/smartShuffle) or not at all (shake).
    // They ride the same mirror now, so a service started by the
    // widget/headset/Android Auto behaves like one started by the UI.
    /** Automatic resume bookmarks on/off (NavoraSettings.autoBookmark). */
    val autoBookmarkEnabled: Boolean = true,
    /** Anti-repeat shuffle preference (NavoraSettings.smartShuffle). */
    val smartShuffle: Boolean = true,
    /** Shake-for-next, service-level (NavoraSettings.shakeEnabled). */
    val shakeEnabled: Boolean = false,
    /** Shake sensitivity 1..10 (NavoraSettings.shakeSensitivity). */
    val shakeSensitivity: Int = 5,
    /** Effective cold-start action (see StartAction). */
    val startAction: StartAction = StartAction.PAUSE,
    /** Manual-skip crossfade on/off + its own length (audit item 12). */
    val manualCrossfadeEnabled: Boolean = false,
    val manualCrossfadeMs: Long = 3_000L,
    /** Silence between tracks on natural advance, ms; 0 = gapless. */
    val pauseBetweenTracksMs: Int = 0,
    /** Previous-button restart threshold, seconds (see schema). */
    val previousRestartThresholdSeconds: Int = 3,
) {
    fun sanitized(): ControlSettings = copy(
        playPauseFadeMs = playPauseFadeMs.coerceIn(0, PlayPauseFade.MAX_FADE_MS),
        seekStepSeconds = seekStepSeconds.coerceIn(5, 60),
        autoBookmarkThresholdSeconds = autoBookmarkThresholdSeconds.coerceIn(0, 24 * 60 * 60),
        autoCloseIdleMinutes = autoCloseIdleMinutes.coerceIn(0, 24 * 60),
        sleepTimerMinutes = sleepTimerMinutes.coerceIn(0, 24 * 60),
        shakeSensitivity = shakeSensitivity.coerceIn(1, 10),
        manualCrossfadeMs = manualCrossfadeMs.coerceIn(0L, 12_000L),
        pauseBetweenTracksMs = pauseBetweenTracksMs.coerceIn(0, 30_000),
        previousRestartThresholdSeconds =
            previousRestartThresholdSeconds.coerceIn(0, 30),
    )
}

/**
 * The one settings -> service mirror. Both writers use it: the app's
 * SettingsStore on every live change, and the service's own persisted
 * load on a cold start (widget/headset/Auto before any Activity).
 * Keeping a single mapping is what makes cold and warm behaviour
 * identical by construction instead of by two lists staying in sync.
 */
fun NavoraSettings.toControlSettings(): ControlSettings = ControlSettings(
    resumeOnHeadsetConnect = resumeOnHeadsetConnect,
    pauseOnHeadsetDisconnect = pauseOnHeadsetDisconnect,
    resumeOnBluetoothConnect = resumeOnBluetoothConnect,
    pauseOnBluetoothDisconnect = pauseOnBluetoothDisconnect,
    headsetDoublePressNext = headsetDoublePressNext,
    seekStepSeconds = seekStepSeconds,
    pauseOnMute = pauseOnMute,
    playOnUnmute = playOnUnmute,
    headsetTriplePressPrev = headsetTriplePressPrev,
    jumpBackAfterLongPause = jumpBackAfterLongPause,
    autoBookmarkThresholdSeconds = autoBookmarkThresholdSeconds,
    autoCloseIdleMinutes = autoCloseIdleMinutes,
    showLibraryInAuto = showLibraryInAuto,
    showFavoritesInAuto = showFavoritesInAuto,
    showFoldersInAuto = showFoldersInAuto,
    resumeOnStart = resumeOnStart,
    sleepTimerMinutes = sleepTimerMinutes,
    playPauseFadeMs = playPauseFadeMs,
    headsetSinglePress = headsetSinglePress,
    headsetDoublePress = headsetDoublePress,
    headsetTriplePress = headsetTriplePress,
    autoBookmarkEnabled = autoBookmark,
    smartShuffle = smartShuffle,
    shakeEnabled = shakeEnabled,
    shakeSensitivity = shakeSensitivity,
    startAction = effectiveStartAction(resumeOnStart, startAction),
    manualCrossfadeEnabled = manualCrossfadeEnabled,
    manualCrossfadeMs = manualCrossfadeMs,
    pauseBetweenTracksMs = pauseBetweenTracksMs,
    previousRestartThresholdSeconds = previousRestartThresholdSeconds,
).sanitized()

/** The stream half of the same mirror (see [toControlSettings]). */
fun NavoraSettings.toStreamSettings(): StreamSettings = StreamSettings(
    bufferSeconds = streamBufferSeconds,
    reconnect = streamReconnect,
    reconnectAttempts = streamReconnectAttempts,
    networkTimeoutSeconds = networkTimeoutSeconds,
    userAgent = userAgent.headerValue(),
).sanitized()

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

    /**
     * The player's real audio session id (MusicFX panel target),
     * published by the service; 0 = no player yet (global panel).
     */
    val audioSessionId = MutableStateFlow(0)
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

/**
 * Where a rewrite restore must land. The index is the one CAPTURED at
 * rewrite start — never re-read from the queue/player at finish time:
 * during the rewrite the player can transiently report index 0
 * (error on the truncated file, media-item replacement), and trusting
 * that synced the queue to the first track (Aster, 0.7.0: embedding
 * lyrics jumped playback to the first song of the list).
 * [playerIndex] is the timeline index to seek (0 while trimmed to a
 * single item, else the queue index); [queueIndex] is restored into
 * the QueueManager so the queue position display stays correct.
 */
data class RewriteRestorePlan(
    val queueIndex: Int,
    val playerIndex: Int,
    val positionMs: Long,
    val playWhenReady: Boolean,
)

fun rewriteRestorePlan(
    capturedQueueIndex: Int,
    queueSize: Int,
    playerTrimmed: Boolean,
    capturedPositionMs: Long,
    elapsedMs: Long,
    wasPlaying: Boolean,
    errored: Boolean,
    livePositionMs: Long,
    durationMs: Long,
): RewriteRestorePlan {
    val queueIndex = if (queueSize > 0) {
        capturedQueueIndex.coerceIn(0, queueSize - 1)
    } else {
        0
    }
    val position = if (errored) {
        rewriteRestorePositionMs(
            capturedPositionMs, elapsedMs, wasPlaying, durationMs,
        )
    } else {
        livePositionMs.coerceAtLeast(0L)
    }
    return RewriteRestorePlan(
        queueIndex = queueIndex,
        playerIndex = if (playerTrimmed) 0 else queueIndex,
        positionMs = position,
        playWhenReady = wasPlaying,
    )
}


/** A-B repeat points; both null = off, end null = A set, both = looping. */
data class AbRepeatState(val startMs: Long? = null, val endMs: Long? = null) {
    val isActive: Boolean get() = startMs != null && endMs != null
}

/**
 * One A-B button tap. Root cause of Aster's stuck button: the old
 * guard required position > A + 500ms to set B and silently
 * re-set A otherwise — paused at A (or tapping quickly) every tap
 * re-set A with no visible reaction, forever, until app restart
 * cleared the state. Now every tap visibly advances the cycle:
 * off -> A at position; A set -> B at position when ahead of A,
 * or a default loop window ahead of A when the position has not
 * passed A (paused/quick tap), capped by duration; active -> off.
 */
fun nextAbRepeat(
    current: AbRepeatState,
    positionMs: Long,
    durationMs: Long,
): AbRepeatState {
    val position = positionMs.coerceAtLeast(0L)
    val start = current.startMs
    return when {
        start == null -> AbRepeatState(startMs = position)
        current.endMs != null -> AbRepeatState()
        position > start -> AbRepeatState(start, position)
        else -> {
            val cap = if (durationMs > 0) durationMs else Long.MAX_VALUE
            val end = minOf(start + AB_DEFAULT_LOOP_MS, cap)
            if (end > start) {
                AbRepeatState(start, end)
            } else {
                // A sits at the very end: nothing to loop, clear
                // instead of sticking.
                AbRepeatState()
            }
        }
    }
}

/** Loop window used when B is tapped before passing A. */
const val AB_DEFAULT_LOOP_MS: Long = 5_000L
