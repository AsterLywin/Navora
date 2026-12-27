package io.github.asterlywin.navora.core.media

import android.content.IntentSender
import android.net.Uri
import android.provider.MediaStore

/**
 * How a tag edit that Android refused for consent can still proceed.
 *
 * MediaStore audio the app does not own is not writable by probe alone:
 * API 29 throws RecoverableSecurityException carrying a consent
 * sender, API 30+ wants MediaStore.createWriteRequest. That consent
 * flow was never implemented, so every embed/tag edit on a MediaStore
 * track failed ReadOnly (Aster phone report) while the reference player — which does
 * run createWriteRequest and retries — edits the same file fine.
 * SAF documents use their persisted grant instead (no system consent
 * dialog exists for them), and file:// uris are plain filesystem
 * permission: both stay NONE and keep the honest ReadOnly message.
 */
enum class TagConsentRoute {
    /** API 30+ MediaStore: MediaStore.createWriteRequest + retry. */
    CREATE_WRITE_REQUEST,

    /** API 29 MediaStore: the edit itself surfaces NeedsConsent. */
    RECOVERABLE,

    /** SAF / file / anything else: no consent dialog; honest failure. */
    NONE,
}

/** Pure route decision, unit-tested across uri kinds and API levels. */
fun tagConsentRoute(scheme: String?, authority: String?, sdkInt: Int): TagConsentRoute {
    if (scheme != "content" || authority != MediaStore.AUTHORITY) {
        return TagConsentRoute.NONE
    }
    return when {
        sdkInt >= 30 -> TagConsentRoute.CREATE_WRITE_REQUEST
        sdkInt == 29 -> TagConsentRoute.RECOVERABLE
        else -> TagConsentRoute.NONE
    }
}

/**
 * Run [edit]; when Android demands write consent, launch it through
 * [launchConsent] and retry the SAME edit once on grant, so the user
 * never taps save twice. Denial is [TagEditOutcome.ConsentDenied].
 *
 * [createWriteRequest] builds the API 30+ sender for [uri] (null when
 * the platform refuses, e.g. a non-media uri: the original outcome
 * stands). An API 29 [TagEditOutcome.NeedsConsent] carries its own
 * sender. Exactly one consent launch and one retry — never a loop.
 */
suspend fun editTagsWithConsent(
    uri: Uri,
    sdkInt: Int,
    edit: suspend () -> TagEditOutcome,
    createWriteRequest: (Uri) -> IntentSender?,
    launchConsent: suspend (IntentSender) -> Boolean,
): TagEditOutcome {
    val first = edit()
    val sender = when {
        first is TagEditOutcome.NeedsConsent -> first.intentSender
        (first is TagEditOutcome.ReadOnly ||
            first is TagEditOutcome.PermissionLost) &&
            tagConsentRoute(uri.scheme, uri.authority, sdkInt) ==
            TagConsentRoute.CREATE_WRITE_REQUEST ->
            createWriteRequest(uri) ?: return first
        else -> return first
    }
    if (!launchConsent(sender)) return TagEditOutcome.ConsentDenied
    val second = edit()
    // Granted on paper but still demanding consent: report the denial
    // honestly instead of looping the system dialog.
    return if (second is TagEditOutcome.NeedsConsent) {
        TagEditOutcome.ConsentDenied
    } else {
        second
    }
}
