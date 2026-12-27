package io.github.asterlywin.navora.core.settingsschema

/**
 * The difference between two flat settings maps: keys to write and
 * keys to delete.
 *
 * Deletions are explicit because nullable settings
 * ([NavoraSettings.eqUserPresetName], [NavoraSettings.activeFileThemeId],
 * [NavoraSettings.dayFileThemeId], [NavoraSettings.nightFileThemeId])
 * are simply absent from [NavoraSettings.toMap] when cleared. A
 * writes-only diff never removed the persisted key, so the cleared
 * value resurrected on the next launch.
 */
data class SettingsChanges(
    val writes: Map<String, String>,
    val deletions: Set<String>,
) {
    /** True when nothing needs persisting — a clear-only change is not empty. */
    val isEmpty: Boolean get() = writes.isEmpty() && deletions.isEmpty()

    /** Every key this change touches, written or deleted. */
    val keys: Set<String> get() = writes.keys + deletions
}

/** Diff [previous] (persisted) against [next] (current), deletions included. */
fun diffSettings(
    previous: Map<String, String>,
    next: Map<String, String>,
): SettingsChanges = SettingsChanges(
    writes = next.filter { (key, value) -> previous[key] != value },
    deletions = previous.keys - next.keys,
)
