package io.github.asterlywin.navora

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.swipeDown
import androidx.compose.ui.unit.dp
import io.github.asterlywin.navora.core.model.Track
import io.github.asterlywin.navora.core.settingsschema.AccentColor
import io.github.asterlywin.navora.core.settingsschema.ThemeMode
import io.github.asterlywin.navora.core.ui.ProfessionalTrackList
import io.github.asterlywin.navora.core.ui.SelectionActionBar
import io.github.asterlywin.navora.core.ui.SelectionHeader
import io.github.asterlywin.navora.core.ui.TrackListMode
import io.github.asterlywin.navora.core.ui.TrackMenuActions
import io.github.asterlywin.navora.core.ui.TrackSelection
import io.github.asterlywin.navora.player.api.QueueManager
import java.io.File
import java.io.FileOutputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

private fun w2Track(id: Long, title: String) = Track(
    id = id,
    title = title,
    artist = "Artist $id",
    album = "Album",
    durationMs = 200_000,
    uri = "content://media/$id",
)

private val w2Tracks = listOf(
    w2Track(1, "Alpha Song"),
    w2Track(2, "Beta Song"),
    w2Track(3, "Gamma Song"),
    w2Track(4, "Delta Song"),
)

/** W2 pure logic: selection set + queue batch operations (audit G2/G3). */
class W2LogicTest {
    @Test
    fun `selection toggle all invert retain`() {
        val selection = TrackSelection()
        selection.toggle(1)
        selection.toggle(2)
        selection.toggle(1)
        assertEquals(setOf(2L), selection.selectedIds)
        selection.selectAll(listOf(1, 2, 3))
        assertEquals(3, selection.count)
        selection.invert(listOf(1, 2, 3, 4))
        assertEquals(setOf(4L), selection.selectedIds)
        selection.retain(listOf(1, 2))
        assertTrue(selection.isEmpty)
    }

    @Test
    fun `queue beginning batch and play next batch keep current`() {
        val queue = QueueManager()
        queue.setQueue(listOf(w2Tracks[0], w2Tracks[1]), 1)
        queue.addToQueueBeginning(listOf(w2Tracks[2]))
        assertEquals(listOf(3L, 1L, 2L), queue.queue.map { it.id })
        assertEquals(2L, queue.current?.id)
        queue.playNextAll(listOf(w2Tracks[3]))
        assertEquals(listOf(3L, 1L, 2L, 4L), queue.queue.map { it.id })
        queue.addAllToQueue(listOf(w2Tracks[0]))
        assertEquals(1L, queue.queue.last().id)
    }
}

@Composable
private fun W2Harness(
    recorded: MutableList<String>,
    initialMode: TrackListMode = TrackListMode.NORMAL,
    onReorderEnd: (List<Track>) -> Unit = {},
) {
    var mode by remember { mutableStateOf(initialMode) }
    val selection = remember { TrackSelection() }
    var tracks by remember { mutableStateOf(w2Tracks) }
    NavoraTheme(ThemeMode.DARK, AccentColor.SILVER) {
        androidx.compose.material3.Surface(color = androidx.compose.material3.MaterialTheme.colorScheme.background, contentColor = androidx.compose.material3.MaterialTheme.colorScheme.onBackground) {
        Box(Modifier.fillMaxSize()) {
            Column(Modifier.fillMaxSize()) {
                IconButton(onClick = { mode = TrackListMode.SELECTION }) {
                    Icon(Icons.Filled.CheckBox, contentDescription = "Multiple selection mode")
                }
                if (mode == TrackListMode.SELECTION) {
                    val selected = tracks.filter { it.id in selection.selectedIds }
                    SelectionHeader(
                        count = selection.count,
                        durationMs = selected.sumOf { it.durationMs },
                        sizeBytes = selected.sumOf { it.sizeBytes },
                        onExit = { selection.clear(); mode = TrackListMode.NORMAL },
                        onHome = { selection.clear(); mode = TrackListMode.NORMAL },
                    )
                }
                ProfessionalTrackList(
                    tracks = tracks,
                    currentTrackId = 2,
                    mode = mode,
                    selection = selection,
                    onModeChange = { mode = it },
                    onPlay = { recorded += "play:$it" },
                    menuActions = { selected ->
                        TrackMenuActions(
                            play = { recorded += "menu-play" },
                            fileInfo = { recorded += "file-info" },
                            addBookmark = { recorded += "bookmark" },
                            addToQueue = { recorded += "add-queue" },
                            insertAfterPlaying = { recorded += "insert-after" },
                            queueManager = { recorded += "queue-manager" },
                            addToQueueBeginning = { recorded += "queue-beginning" },
                            removeFromQueue = { recorded += "remove-queue" },
                            clearQueue = { recorded += "clear-queue" },
                            share = { recorded += "share" },
                            copyTo = { recorded += "copy" },
                            moveTo = { recorded += "move" },
                            sendToPlaylists = { recorded += "send-playlists" },
                            setRingtone = { recorded += "ringtone" },
                            removeFromPlaylist = { recorded += "remove-playlist" },
                            removeFromDevice = { recorded += "remove-device" },
                            toggleFavorite = { recorded += "favorite" },
                            rating = 3,
                            onSetRating = { recorded += "rate:$it" },
                        )
                    },
                    onReorder = { tracks = it },
                    onReorderEnd = onReorderEnd,
                )
            }
            if (mode == TrackListMode.SELECTION) {
                SelectionActionBar(
                    count = selection.count,
                    totalCount = tracks.size,
                    onClose = {
                        selection.clear()
                        mode = TrackListMode.NORMAL
                    },
                    onSelectAll = { selection.selectAll(tracks.map { it.id }) },
                    onInvert = { selection.invert(tracks.map { it.id }) },
                    onAddToQueue = {
                        recorded += "batch-queue:" +
                            tracks.filter { it.id in selection.selectedIds }
                                .joinToString(",") { it.id.toString() }
                        selection.clear()
                        mode = TrackListMode.NORMAL
                    },
                    onSendToPlaylists = { recorded += "batch-playlists" },
                    onDelete = { recorded += "batch-delete" },
                    modifier = Modifier.align(Alignment.BottomCenter),
                )
            }
        }
        }
    }
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w800dp-h1200dp")
class W2FlowTest {

    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun `long press opens full menu and queue submenu works`() {
        val recorded = mutableListOf<String>()
        compose.setContent { W2Harness(recorded) }
        compose.onNodeWithText("Alpha Song").performTouchInput { longClick() }
        compose.waitForIdle()
        listOf(
            "Play", "File information…", "Add to bookmarks", "Add to queue",
            "Insert after playing", "Queue…", "Send to…", "Send to playlists…",
            "Set as ringtone", "Remove from playlist", "Remove from device",
        ).forEach { compose.onNodeWithText(it).assertExists() }
        compose.onNodeWithText("Queue…").performClick()
        compose.waitForIdle()
        listOf(
            "Queue manager", "Add to queue beginning", "Remove from queue", "Clear queue",
        ).forEach { compose.onNodeWithText(it).assertExists() }
        compose.onNodeWithText("Add to queue beginning").performClick()
        compose.waitForIdle()
        assertEquals(listOf("queue-beginning"), recorded)
    }

    @Test
    fun `selection select all invert batch and back exits selection`() {
        val recorded = mutableListOf<String>()
        compose.setContent { W2Harness(recorded) }
        compose.onNodeWithContentDescription("Multiple selection mode").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Alpha Song").performClick()
        compose.onNodeWithText("Beta Song").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Multi-select").assertExists()
        compose.onNodeWithText("2 /", substring = true).assertExists()
        compose.onNodeWithContentDescription("Select all").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("4 /", substring = true).assertExists()
        compose.onNodeWithContentDescription("Invert selection").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("0 / 0:00 / 0 B").assertExists()
        compose.onNodeWithText("Gamma Song").performClick()
        compose.waitForIdle()
        compose.onNodeWithContentDescription("Add to queue").performClick()
        compose.waitForIdle()
        assertEquals(listOf("batch-queue:3"), recorded)

        // Re-enter selection; system back exits selection, not the screen.
        compose.onNodeWithContentDescription("Multiple selection mode").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("0 / 0:00 / 0 B").assertExists()
        compose.activity.onBackPressedDispatcher.onBackPressed()
        compose.waitForIdle()
        compose.onNodeWithText("Multi-select").assertDoesNotExist()
        assertFalse(compose.activity.isFinishing)
    }

    @Test
    fun `drag handle reorders and persists order`() {
        val recorded = mutableListOf<String>()
        var persisted: List<Track> = emptyList()
        compose.setContent {
            W2Harness(recorded, TrackListMode.SORTING) { persisted = it }
        }
        compose.onAllNodesWithContentDescription("Drag to reorder")[0]
            .performTouchInput {
                down(androidx.compose.ui.geometry.Offset(width - 30f, centerY))
                moveBy(androidx.compose.ui.geometry.Offset(0f, 60f), 100)
                moveBy(androidx.compose.ui.geometry.Offset(0f, 80f), 100)
                moveBy(androidx.compose.ui.geometry.Offset(0f, 80f), 100)
                up()
            }
        compose.waitForIdle()
        assertTrue(
            "expected reorder, got ${persisted.map { it.id }}",
            persisted.isNotEmpty() && persisted.first().id != 1L,
        )
    }

    @Test
    fun `render w2 preview`() {
        val recorded = mutableListOf<String>()
        compose.setContent {
            NavoraTheme(ThemeMode.DARK, AccentColor.SILVER) {
                androidx.compose.material3.Surface(color = androidx.compose.material3.MaterialTheme.colorScheme.background) {
                Row(Modifier.fillMaxSize()) {
                    Box(Modifier.width(260.dp)) { W2Harness(recorded) }
                    Box(Modifier.width(260.dp)) {
                        W2Harness(recorded, TrackListMode.SELECTION)
                    }
                    Box(Modifier.width(260.dp)) {
                        W2Harness(recorded, TrackListMode.SORTING)
                    }
                }
                }
            }
        }
        compose.waitForIdle()
        // Open the track menu in the first panel for the preview.
        compose.onAllNodesWithTextPreview()
        val bitmap = compose.onRoot().captureToImage().asAndroidBitmap()
        val out = previewFile("navora-w2-preview.png")
        out.parentFile?.mkdirs()
        FileOutputStream(out).use {
            bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it)
        }
        assertTrue(out.length() > 0)
    }
}

private fun androidx.compose.ui.test.junit4.AndroidComposeTestRule<*, *>.onAllNodesWithTextPreview() {
    onAllNodesWithContentDescription("More options")[0].performClick()
    waitForIdle()
}
