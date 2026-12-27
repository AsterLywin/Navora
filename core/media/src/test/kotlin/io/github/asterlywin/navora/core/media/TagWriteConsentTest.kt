package io.github.asterlywin.navora.core.media

import android.content.IntentSender
import android.net.Uri
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * MediaStore write-consent routing + retry (Aster: embed lyrics while
 * playing failed ReadOnly; the reference player asks consent and edits fine).
 */
@RunWith(RobolectricTestRunner::class)
class TagWriteConsentTest {

    private val mediaUri: Uri =
        Uri.parse("content://media/external/audio/media/43")
    private val safUri: Uri = Uri.parse(
        "content://com.android.externalstorage.documents/document/" +
            "primary%3AMusic%2Fsong.mp3",
    )
    private val sender: IntentSender =
        android.app.PendingIntent.getActivity(
            org.robolectric.RuntimeEnvironment.getApplication(),
            0,
            android.content.Intent("consent"),
            android.app.PendingIntent.FLAG_IMMUTABLE,
        ).intentSender

    @Test
    fun `route by uri kind and api level`() {
        assertEquals(
            TagConsentRoute.CREATE_WRITE_REQUEST,
            tagConsentRoute("content", "media", 30),
        )
        assertEquals(
            TagConsentRoute.CREATE_WRITE_REQUEST,
            tagConsentRoute("content", "media", 36),
        )
        assertEquals(
            TagConsentRoute.RECOVERABLE,
            tagConsentRoute("content", "media", 29),
        )
        // SAF documents: persisted grant only, no consent dialog.
        assertEquals(
            TagConsentRoute.NONE,
            tagConsentRoute(
                "content",
                "com.android.externalstorage.documents",
                36,
            ),
        )
        assertEquals(TagConsentRoute.NONE, tagConsentRoute("file", null, 36))
        assertEquals(TagConsentRoute.NONE, tagConsentRoute("https", "x", 36))
        assertEquals(TagConsentRoute.NONE, tagConsentRoute(null, null, 36))
    }

    @Test
    fun `read only mediastore asks consent then retries once`() = runTest {
        var edits = 0
        var launches = 0
        val outcome = editTagsWithConsent(
            uri = mediaUri,
            sdkInt = 36,
            edit = {
                edits++
                if (edits == 1) {
                    TagEditOutcome.ReadOnly
                } else {
                    TagEditOutcome.Success(AudioTags())
                }
            },
            createWriteRequest = { sender },
            launchConsent = { launches++; true },
        )
        assertTrue(outcome is TagEditOutcome.Success)
        assertEquals(2, edits)
        assertEquals(1, launches)
    }

    @Test
    fun `denied consent does not retry and says so`() = runTest {
        var edits = 0
        val outcome = editTagsWithConsent(
            uri = mediaUri,
            sdkInt = 36,
            edit = { edits++; TagEditOutcome.ReadOnly },
            createWriteRequest = { sender },
            launchConsent = { false },
        )
        assertEquals(TagEditOutcome.ConsentDenied, outcome)
        assertEquals(1, edits)
    }

    @Test
    fun `api29 needs consent sender is launched then retried`() = runTest {
        var edits = 0
        val outcome = editTagsWithConsent(
            uri = mediaUri,
            sdkInt = 29,
            edit = {
                edits++
                if (edits == 1) {
                    TagEditOutcome.NeedsConsent(sender)
                } else {
                    TagEditOutcome.Success(AudioTags())
                }
            },
            createWriteRequest = { null },
            launchConsent = { true },
        )
        assertTrue(outcome is TagEditOutcome.Success)
        assertEquals(2, edits)
    }

    @Test
    fun `saf read only stays read only without consent dialog`() = runTest {
        var launches = 0
        val outcome = editTagsWithConsent(
            uri = safUri,
            sdkInt = 36,
            edit = { TagEditOutcome.ReadOnly },
            createWriteRequest = { sender },
            launchConsent = { launches++; true },
        )
        assertEquals(TagEditOutcome.ReadOnly, outcome)
        assertEquals(0, launches)
    }

    @Test
    fun `success first try never asks consent`() = runTest {
        var launches = 0
        val outcome = editTagsWithConsent(
            uri = mediaUri,
            sdkInt = 36,
            edit = { TagEditOutcome.Success(AudioTags()) },
            createWriteRequest = { sender },
            launchConsent = { launches++; true },
        )
        assertTrue(outcome is TagEditOutcome.Success)
        assertEquals(0, launches)
    }
}
