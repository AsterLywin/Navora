package io.github.asterlywin.navora.player.service

import io.github.asterlywin.navora.core.model.Track

/**
 * Cold-start restore arbitration, pure so the command races are
 * unit-testable without a player.
 *
 * While a persisted-queue restore is in flight the queue is still
 * empty, so commands arriving then cannot act on it yet. They fall
 * into three kinds:
 *
 * - Playback actions (play intent, next/previous after-actions):
 *   an explicit pause/stop during the restore cancels them, and the
 *   start-action autoplay is suppressed too — a pause pressed on a
 *   cold widget must not be overridden when the queue lands.
 * - State commands (shuffle/repeat/favorite/seek/...): deferred in
 *   arrival order and applied to the restored queue. A pause does
 *   not cancel them (shuffle-then-pause still shuffles).
 * - Superseding commands (clear, a fresh queue): the restore is
 *   abandoned entirely; its load and actions must never resurrect
 *   or yank the queue the user just replaced.
 *
 * Settled callbacks (widget foreground handover) always run at
 * [finish], even when superseded, so the handover never waits for
 * the safety timeout.
 *
 * Main-thread only, like the service that owns it.
 */
internal class RestoreGate {

    /** What [finish] hands back to the restore job. */
    class Finish(
        /** Deferred actions to run, in arrival order. */
        val actions: List<() -> Unit>,
        /** Handover callbacks; run even when [superseded]. */
        val settled: List<() -> Unit>,
        val playIntent: Boolean,
        val autoplaySuppressed: Boolean,
        val stopRequested: Boolean,
        val superseded: Boolean,
    )

    private var nextGeneration = 0
    private var begunGeneration: Int? = null
    private var superseded = false

    /** Deferred actions with their playback flag (see class doc). */
    private val actions = mutableListOf<Pair<Boolean, () -> Unit>>()
    private val settled = mutableListOf<() -> Unit>()

    /** Explicit play pressed before/during the restore. */
    var playIntent: Boolean = false
        private set

    /** Explicit pause/stop during the restore: no autoplay on land. */
    var autoplaySuppressed: Boolean = false
        private set

    /** Explicit stop during the restore: land stopped, not paused. */
    var stopRequested: Boolean = false
        private set

    /** A restore is in flight and still owns the queue. */
    val isActive: Boolean get() = begunGeneration != null && !superseded

    /** A restore job is running, superseded or not. */
    val isRestoring: Boolean get() = begunGeneration != null

    /**
     * Start a restore; returns its generation. [playIntent] recorded
     * before the restore started (play() on an empty queue) survives.
     */
    fun begin(): Int {
        val generation = ++nextGeneration
        begunGeneration = generation
        superseded = false
        actions.clear()
        settled.clear()
        autoplaySuppressed = false
        stopRequested = false
        return generation
    }

    /** True while [generation] is the live, non-superseded restore. */
    fun isCurrent(generation: Int): Boolean =
        begunGeneration == generation && !superseded

    /** Explicit play: wins over an earlier pause/stop suppression. */
    fun requestPlay() {
        playIntent = true
        autoplaySuppressed = false
        stopRequested = false
    }

    /**
     * Explicit pause ([stop] false) or stop during the restore:
     * cancel the play intent and queued playback actions, keep
     * deferred state commands. No-op when no restore is live, so a
     * plain pause never poisons the next restore.
     */
    fun suppressAutoplay(stop: Boolean) {
        if (!isActive) return
        autoplaySuppressed = true
        if (stop) stopRequested = true
        playIntent = false
        actions.removeAll { it.first }
    }

    /**
     * Clear / fresh queue during the restore: abandon it. The job
     * still calls [finish] for the settled callbacks, but must not
     * load the persisted queue or run deferred actions.
     */
    fun supersede() {
        if (begunGeneration == null) return
        superseded = true
        playIntent = false
        actions.clear()
    }

    /**
     * Queue [action] to run when the restore lands. [playback]
     * actions are dropped by [suppressAutoplay]. Returns false when
     * no live restore exists — the caller runs the action now.
     */
    fun defer(playback: Boolean = false, action: () -> Unit): Boolean {
        if (!isActive) return false
        actions += playback to action
        return true
    }

    /**
     * Queue a handover callback for [finish]. Accepted even after
     * [supersede] (the job is still running); false when no restore
     * job exists — the caller runs it now.
     */
    fun deferSettled(callback: () -> Unit): Boolean {
        if (begunGeneration == null) return false
        settled += callback
        return true
    }

    /**
     * Close the restore [generation] started. Null when it is not
     * the begun generation (already finished / never started).
     */
    fun finish(generation: Int): Finish? {
        if (begunGeneration != generation) return null
        val result = Finish(
            actions = if (superseded) {
                emptyList()
            } else {
                actions.map { it.second }
            },
            settled = settled.toList(),
            playIntent = playIntent && !superseded,
            autoplaySuppressed = autoplaySuppressed,
            stopRequested = stopRequested,
            superseded = superseded,
        )
        begunGeneration = null
        superseded = false
        actions.clear()
        settled.clear()
        playIntent = false
        autoplaySuppressed = false
        stopRequested = false
        return result
    }
}

/**
 * Queue-identity hash for surface signatures, cached by list
 * identity. QueueManager replaces its order list on every structural
 * change (set/restore/add/remove/move/shuffle/favorite/rating
 * refresh) and never mutates it in place, so an identical reference
 * means identical ids in identical order — the O(n) fold then runs
 * once per queue change instead of on every 2 Hz publish. Surface
 * fields that can change without a queue change (title, favorite,
 * index, ...) ride in the signature itself, not this hash.
 */
internal class QueueHashCache {
    private var cachedQueue: List<Track>? = null
    private var cachedHash: Long = 0L

    fun hash(queue: List<Track>): Long {
        if (queue === cachedQueue) return cachedHash
        val hash = queue.fold(0L) { acc, track -> acc * 31 + track.id }
        cachedQueue = queue
        cachedHash = hash
        return hash
    }
}
