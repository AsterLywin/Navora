package io.github.asterlywin.navora.feature.files

import android.net.Uri
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

/**
 * Recent copy/move destinations (the reference player §3-2): the last few SAF tree URIs
 * the user copied/moved to, newest first, so the common case skips the
 * system folder picker. Stored in settings (`recentDestinations`, max 5).
 *
 * Wiring note: the copy/move flow itself lives in the app module's
 * TrackActions, which must (1) show [RecentDestinationsDialog] instead
 * of launching the tree picker directly when the list is non-empty,
 * (2) take a persistable read/write grant for every newly picked tree
 * (otherwise the stored URI is not writable in a later session), and
 * (3) persist [updatedRecentDestinations] after a successful pick.
 */

/** Newest-first, de-duplicated, capped list after picking [pickedUri]. */
fun updatedRecentDestinations(
    current: List<String>,
    pickedUri: String,
    max: Int = MAX_RECENT_DESTINATIONS,
): List<String> {
    val picked = pickedUri.trim()
    if (picked.isEmpty()) return current.filter { it.isNotBlank() }.take(max)
    return (listOf(picked) + current.filter { it.isNotBlank() && it != picked })
        .take(max.coerceAtLeast(0))
}

const val MAX_RECENT_DESTINATIONS = 5

/**
 * Human label for a SAF tree URI: the folder part of the document id
 * ("primary:Music/Rock" -> "Music/Rock"), falling back to the decoded
 * last path segment, then the raw string. Pure string work so it is
 * unit-testable without Android's Uri.
 */
fun recentDestinationLabel(uriString: String): String {
    val decoded = runCatching {
        java.net.URLDecoder.decode(uriString, Charsets.UTF_8.name())
    }.getOrDefault(uriString)
    val documentId = decoded.substringAfterLast("/tree/", "")
        .ifEmpty { decoded.substringAfterLast("/document/", "") }
    val path = documentId.substringAfter(':', documentId)
        .trim('/')
    if (path.isNotEmpty()) return path
    return decoded.trimEnd('/').substringAfterLast('/').ifEmpty { uriString }
}

/**
 * Picker shown before the system tree picker: recent destinations first,
 * then "choose another folder". [onPick] receives the stored tree URI;
 * the caller must verify the persistable grant still holds and fall
 * back to [onPickNew] (with [R.string.files_recent_destination_gone])
 * when it does not.
 */
@Composable
fun RecentDestinationsDialog(
    destinations: List<String>,
    onPick: (String) -> Unit,
    onPickNew: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.files_recent_destinations)) },
        text = {
            Column {
                destinations.take(MAX_RECENT_DESTINATIONS).forEach { destination ->
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clickable { onPick(destination) }
                            .padding(vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            Icons.Filled.Folder,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Text(
                            text = recentDestinationLabel(destination),
                            style = MaterialTheme.typography.bodyLarge,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(start = 12.dp),
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onPickNew) {
                Text(stringResource(R.string.files_recent_choose_another))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.files_recent_cancel))
            }
        },
    )
}

/** True when [uriString] is a tree URI this app may still write to. */
fun isRecentDestinationUsable(
    uriString: String,
    persistedWriteUris: Collection<String>,
): Boolean = uriString.isNotBlank() && uriString in persistedWriteUris

/** Parses a stored destination back to a Uri, or null when malformed. */
fun recentDestinationUri(uriString: String): Uri? =
    runCatching { Uri.parse(uriString) }.getOrNull()
        ?.takeIf { it.scheme == "content" }
