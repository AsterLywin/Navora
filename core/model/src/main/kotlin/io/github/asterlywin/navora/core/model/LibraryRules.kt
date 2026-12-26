package io.github.asterlywin.navora.core.model

/**
 * Folder exclusion keys (settings `excludedFolders`).
 *
 * Legacy entries are plain MediaStore relative paths ("Music/Trash") and
 * keep meaning exactly that. SAF folders are keyed
 * `saf:<treeUri>#<relativePath>` so a SAF relative path can never collide
 * with a MediaStore path of the same name (the old exact-`folderPath`
 * filter hid SAF tracks whenever a MediaStore folder shared the name).
 * The tree URI contains no raw '#', so the first '#' separates root from
 * relative path even when the path itself contains one.
 *
 * Matching is exact-folder, as before: excluding a parent does not hide
 * its children (the settings list names every folder, so each can be
 * toggled on its own).
 */
object FolderExclusions {

    private const val SAF_PREFIX = "saf:"

    /** The exclusion key for [track]'s folder, or null when not excludable. */
    fun keyFor(track: Track): String? = when (track.source) {
        TrackSource.MEDIASTORE -> track.folderPath
        TrackSource.SAF ->
            if (track.sourceRoot.isBlank()) null
            else safKey(track.sourceRoot, track.folderPath)
        // External/network/radio tracks were added one by one or by an
        // explicit network scan; folder exclusion is a library-scan rule.
        TrackSource.EXTERNAL, TrackSource.NETWORK, TrackSource.RADIO -> null
    }

    fun safKey(rootUri: String, relativePath: String): String =
        SAF_PREFIX + rootUri + "#" + relativePath

    fun isSafKey(key: String): Boolean = key.startsWith(SAF_PREFIX)

    fun isExcluded(track: Track, excluded: Set<String>): Boolean {
        if (excluded.isEmpty()) return false
        val key = keyFor(track) ?: return false
        return key in excluded
    }

    fun filterVisible(tracks: List<Track>, excluded: Set<String>): List<Track> =
        if (excluded.isEmpty()) tracks
        else tracks.filterNot { isExcluded(it, excluded) }

    /**
     * Human label for a key in the settings folder list: MediaStore paths
     * as-is, SAF keys as "<root name>/<relative path>" with the tree URI
     * percent-decoded and shortened to its last segment.
     */
    fun displayName(key: String): String {
        if (!isSafKey(key)) return key
        val body = key.removePrefix(SAF_PREFIX)
        val root = body.substringBefore('#')
        val relative = body.substringAfter('#', "")
        val rootName = percentDecode(root)
            .trimEnd('/')
            .substringAfterLast('/')
            .substringAfterLast(':')
            .ifBlank { root }
        return if (relative.isBlank()) rootName else "$rootName/$relative"
    }

    private fun percentDecode(raw: String): String {
        if (!raw.contains('%')) return raw
        val bytes = ArrayList<Byte>(raw.length)
        var i = 0
        while (i < raw.length) {
            val c = raw[i]
            if (c == '%' && i + 2 < raw.length) {
                val value = raw.substring(i + 1, i + 3).toIntOrNull(16)
                if (value != null) {
                    bytes.add(value.toByte())
                    i += 3
                    continue
                }
            }
            c.toString().encodeToByteArray().forEach { bytes.add(it) }
            i++
        }
        return runCatching {
            ByteArray(bytes.size) { bytes[it] }
                .decodeToString(throwOnInvalidSequence = false)
        }.getOrDefault(raw)
    }
}

/**
 * Hidden-folder and skip-short rules shared by every scan (MediaStore,
 * SAF, network) so the settings mean the same thing everywhere.
 */
object ScanRules {

    /** A dot-prefixed path segment (".hidden", ".nomedia" folder, …). */
    fun isHiddenName(name: String): Boolean =
        name.startsWith(".") && name != "." && name != ".."

    /** True when any segment of a '/'-separated relative path is hidden. */
    fun isHiddenPath(relativePath: String): Boolean =
        relativePath.split('/').any { isHiddenName(it.trim()) }

    /**
     * Whether a scanned track survives the hidden + skip-short settings.
     * Unknown duration (0) is always kept: only a known-short track is
     * skipped, so sources without durations (network) lose nothing.
     */
    fun keepScanned(
        track: Track,
        showHiddenFolders: Boolean,
        skipShortTracksSeconds: Int,
    ): Boolean {
        if (!showHiddenFolders &&
            (isHiddenPath(track.folderPath) || isHiddenName(track.fileName))
        ) {
            return false
        }
        val skipMs = skipShortTracksSeconds.coerceAtLeast(0) * 1_000L
        if (skipMs > 0 && track.durationMs in 1 until skipMs) return false
        return true
    }

    fun filterScanned(
        tracks: List<Track>,
        showHiddenFolders: Boolean,
        skipShortTracksSeconds: Int,
    ): List<Track> = tracks.filter {
        keepScanned(it, showHiddenFolders, skipShortTracksSeconds)
    }
}
