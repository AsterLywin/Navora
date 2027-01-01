package io.github.asterlywin.navora.feature.files

import android.graphics.Bitmap
import android.util.Log
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Album
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.People
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Tag
import androidx.compose.material.icons.filled.TextFields
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.produceState
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.asterlywin.navora.core.media.AudioTags
import io.github.asterlywin.navora.core.media.TagChanges
import io.github.asterlywin.navora.core.media.TagEditOutcome
import io.github.asterlywin.navora.core.media.TagEditor
import io.github.asterlywin.navora.core.media.MusicBrainz
import io.github.asterlywin.navora.core.media.MusicBrainzClient
import io.github.asterlywin.navora.core.media.MusicBrainzResult
import io.github.asterlywin.navora.core.media.TagField
import io.github.asterlywin.navora.core.media.TagSuggestion
import io.github.asterlywin.navora.core.media.YoutubeThumbnail
import io.github.asterlywin.navora.core.model.Track
import io.github.asterlywin.navora.core.ui.Artwork
import io.github.asterlywin.navora.core.ui.ArtworkPlaceholder
import io.github.asterlywin.navora.core.ui.formatDuration
import io.github.asterlywin.navora.core.ui.rememberTagEditWithConsent
import io.github.asterlywin.navora.player.api.PlaybackController
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.io.ByteArrayOutputStream
import kotlinx.coroutines.withContext

/**
 * Track information page (the reference player layout): cover + stream facts, icon rows
 * for the tags, file path at the bottom; the pencil switches the rows
 * to outlined labeled fields and the save icon writes them through
 * [TagEditor]. Only fields the user actually changed are written;
 * existing title/artist are never touched unless edited here. The
 * extra tag fields the old tabbed dialog had (composer, lyricist,
 * disc, lyrics, cover actions) stay reachable in edit mode.
 */
@Composable
fun FileInfoDialog(
    track: Track,
    tagEditor: TagEditor,
    onDismiss: () -> Unit,
    /** Guards playback when the edited file is the playing track. */
    controller: PlaybackController? = null,
    onEdited: (AudioTags, Boolean) -> Unit = { _, _ -> },
    /**
     * Custom album/artist thumbnail (audit 18): (forArtist, imageUri)
     * with null uri resetting to the scanned cover. Null hides the
     * buttons (host without a repository).
     */
    onSetGroupArtwork: ((Boolean, String?) -> Unit)? = null,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var tags by remember(track.uri) { mutableStateOf<AudioTags?>(null) }
    var loadFailed by remember(track.uri) { mutableStateOf(false) }
    var editing by rememberSaveable(track.uri, key = "navora.files.FilesInfoDialog.editing:${track.uri}") { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    // Online lookup for empty fields: explicit tap only, suggestions
    // fill the editor fields; nothing is written until save().
    var onlineSearching by remember(track.uri) { mutableStateOf(false) }
    var onlineSuggestions by remember(track.uri) {
        mutableStateOf<List<TagSuggestion>>(emptyList())
    }
    var onlineAlternatives by remember(track.uri) {
        mutableStateOf<List<TagSuggestion>>(emptyList())
    }

    var title by remember(track.uri) { mutableStateOf(track.title) }
    var artist by remember(track.uri) { mutableStateOf(track.artist) }
    var album by remember(track.uri) { mutableStateOf(track.album) }
    var albumArtist by remember(track.uri) { mutableStateOf(track.albumArtist) }
    var genre by remember(track.uri) { mutableStateOf(track.genre.orEmpty()) }
    var composer by remember(track.uri) { mutableStateOf("") }
    var lyricist by remember(track.uri) { mutableStateOf("") }
    var year by remember(track.uri) {
        mutableStateOf(if (track.year > 0) track.year.toString() else "")
    }
    var trackNumber by remember(track.uri) {
        mutableStateOf(
            if (track.trackNumber > 0) track.trackNumber.toString() else "",
        )
    }
    var discNumber by remember(track.uri) {
        mutableStateOf(
            if (track.discNumber > 0) track.discNumber.toString() else "",
        )
    }
    var lyrics by remember(track.uri) { mutableStateOf("") }
    var newArtwork by remember(track.uri) { mutableStateOf<ByteArray?>(null) }
    var newArtworkMime by remember(track.uri) { mutableStateOf<String?>(null) }
    var removeArtwork by remember(track.uri) { mutableStateOf(false) }

    val savedText = stringResource(R.string.info_saved)
    val unsupportedText = stringResource(R.string.info_unsupported)
    val readOnlyText = stringResource(R.string.info_read_only)
    val tooLargeText = stringResource(R.string.info_too_large)
    val permissionText = stringResource(R.string.info_permission_lost)
    val consentDeniedText = stringResource(R.string.info_consent_denied)
    val failedText = stringResource(R.string.info_save_failed)
    val invalidNumberText = stringResource(R.string.info_invalid_number)
    // Tag saves go through the MediaStore write-consent flow (system
    // dialog + automatic retry) instead of failing ReadOnly.
    val consentEditor = rememberTagEditWithConsent(tagEditor)

    LaunchedEffect(track.uri) {
        val loaded = tagEditor.readTags(Uri.parse(track.uri))
        if (loaded == null) {
            loadFailed = true
        } else {
            tags = loaded
            title = loaded.title
            artist = loaded.artist
            album = loaded.album
            albumArtist = loaded.albumArtist
            genre = loaded.genre
            composer = loaded.composer
            lyricist = loaded.lyricist
            year = if (loaded.year > 0) loaded.year.toString() else ""
            trackNumber = if (loaded.trackNumber > 0) loaded.trackNumber.toString() else ""
            discNumber = if (loaded.discNumber > 0) loaded.discNumber.toString() else ""
            lyrics = loaded.lyrics
        }
    }

    val coverTooLargeText = stringResource(R.string.tag_cover_too_large)
    val coverFailedText = stringResource(R.string.tag_cover_failed)
    val coverLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.GetContent(),
    ) { uri ->
        if (uri != null) {
            scope.launch {
                // Stream with a hard cap: abort as soon as the image passes
                // 8 MB instead of reading a huge file whole into memory.
                val result = withContext(Dispatchers.IO) {
                    runCatching {
                        context.contentResolver.openInputStream(uri)?.use { input ->
                            val output = ByteArrayOutputStream()
                            val buffer = ByteArray(64 * 1024)
                            var total = 0
                            while (true) {
                                val read = input.read(buffer)
                                if (read < 0) break
                                total += read
                                if (total > MAX_COVER_BYTES) {
                                    error("cover too large")
                                }
                                output.write(buffer, 0, read)
                            }
                            output.toByteArray()
                        } ?: error("cover unreadable")
                    }
                }
                result.onSuccess { bytes ->
                    newArtwork = bytes
                    newArtworkMime = runCatching {
                        context.contentResolver.getType(uri)
                    }.onFailure {
                        Log.e(TAG, "Cover mime lookup failed", it)
                    }.getOrNull() ?: "image/jpeg"
                    removeArtwork = false
                }.onFailure { error ->
                    Log.e(TAG, "Cover pick failed", error)
                    message = if (error.message == "cover too large") {
                        coverTooLargeText
                    } else {
                        coverFailedText
                    }
                }
            }
        }
    }

    fun save() {
        val original = tags ?: return
        // A non-blank invalid year/track/disc aborts the whole save:
        // it used to fall through as "unchanged" and report success
        // while silently dropping the edit (and saving the rest).
        if (!isValidTagNumber(year) || !isValidTagNumber(trackNumber) ||
            !isValidTagNumber(discNumber)
        ) {
            message = invalidNumberText
            return
        }
        // Only changed fields go into TagChanges; null = leave untouched.
        fun changed(new: String, old: String): String? =
            new.trim().takeIf { it != old }
        val changes = TagChanges(
            title = changed(title, original.title),
            artist = changed(artist, original.artist),
            album = changed(album, original.album),
            albumArtist = changed(albumArtist, original.albumArtist),
            genre = changed(genre, original.genre),
            composer = changed(composer, original.composer),
            lyricist = changed(lyricist, original.lyricist),
            year = tagNumberChange(year, original.year),
            trackNumber = tagNumberChange(trackNumber, original.trackNumber),
            discNumber = tagNumberChange(discNumber, original.discNumber),
            lyrics = lyrics.takeIf { it != original.lyrics },
            artwork = newArtwork,
            artworkMimeType = newArtworkMime,
            removeArtwork = removeArtwork,
        )
        saving = true
        message = null
        scope.launch {
            when (
                val outcome = consentEditor.edit(
                    Uri.parse(track.uri),
                    changes,
                    onRewriteStarted = {
                        controller?.onTrackFileRewriteStarted(track.id)
                    },
                    onRewriteFinished = { rewritten ->
                        controller?.onTrackFileRewriteFinished(track.id, rewritten)
                    },
                )
            ) {
                is TagEditOutcome.Success -> {
                    val artworkChanged = newArtwork != null || removeArtwork
                    tags = outcome.tags
                    newArtwork = null
                    removeArtwork = false
                    message = savedText
                    editing = false
                    onEdited(outcome.tags, artworkChanged)
                }
                is TagEditOutcome.Unsupported -> message = unsupportedText
                TagEditOutcome.ReadOnly -> message = readOnlyText
                TagEditOutcome.TooLarge -> message = tooLargeText
                TagEditOutcome.PermissionLost -> message = permissionText
                TagEditOutcome.ConsentDenied -> message = consentDeniedText
                is TagEditOutcome.NeedsConsent -> message = consentDeniedText
                is TagEditOutcome.Failed -> {
                    Log.e(TAG, "Tag edit failed: ${outcome.reason}")
                    message = failedText
                }
            }
            saving = false
        }
    }

    val locale = LocalConfiguration.current.locales[0]
    val fileName = track.fileName.ifBlank {
        Uri.decode(track.uri).substringAfterLast('/')
    }
    val filePath = when {
        track.folderPath.isNotBlank() && track.fileName.isNotBlank() ->
            track.folderPath.trimEnd('/') + "/" + track.fileName
        else -> Uri.decode(track.uri)
    }
    val formatName = track.fileName.substringAfterLast('.', "")
        .takeIf { it.isNotBlank() }?.uppercase()
        ?: tags?.format?.name?.substringBefore('_')
        ?: track.mimeType?.substringAfter('/')?.uppercase().orEmpty()
    val streamLine = listOfNotNull(
        (tags?.sampleRateHz ?: 0).takeIf { it > 0 }?.let { hz ->
            if (hz % 1000 == 0) "${hz / 1000} kHz"
            else "%.1f kHz".format(java.util.Locale.US, hz / 1000.0)
        },
        (tags?.bitrateKbps ?: 0).takeIf { it > 0 }?.let { "$it kbps" },
        when (tags?.channels ?: 0) {
            1 -> stringResource(R.string.info_mono)
            2 -> stringResource(R.string.info_stereo)
            in 3..Int.MAX_VALUE -> stringResource(
                R.string.info_channels_value, tags?.channels ?: 0,
            )
            else -> null
        },
        (tags?.bitDepth ?: 0).takeIf { it > 0 }?.let {
            stringResource(R.string.file_bit_depth_value, it)
        },
    )
    val streamLineText = trackStreamLine(streamLine, locale.language)
    val lastPlayedText = if (track.lastPlayedAtMs > 0) {
        stringResource(
            R.string.info_last_played,
            java.text.DateFormat.getDateTimeInstance(
                java.text.DateFormat.MEDIUM,
                java.text.DateFormat.SHORT,
                locale,
            ).format(java.util.Date(track.lastPlayedAtMs)),
        )
    } else {
        stringResource(R.string.info_never_played)
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(
            Modifier.fillMaxSize(),
            color = MaterialTheme.colorScheme.background,
        ) {
            Column(
                Modifier.fillMaxSize()
                    .statusBarsPadding()
                    .navigationBarsPadding(),
            ) {
                // Top bar, physical order like the reference: back at
                // the left, title + file name, pencil/save at the right.
                CompositionLocalProvider(
                    LocalLayoutDirection provides LayoutDirection.Ltr,
                ) {
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    IconButton(onClick = onDismiss) {
                        Icon(
                            Icons.Filled.ArrowBack,
                            contentDescription = stringResource(R.string.files_back),
                        )
                    }
                    Column(Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.info_track_title),
                            style = MaterialTheme.typography.titleLarge,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = fileName,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    if (editing) {
                        IconButton(
                            onClick = { save() },
                            enabled = tags?.editable == true && !saving,
                        ) {
                            if (saving) {
                                CircularProgressIndicator(Modifier.size(22.dp))
                            } else {
                                Icon(
                                    Icons.Filled.Save,
                                    contentDescription = stringResource(
                                        R.string.info_save,
                                    ),
                                )
                            }
                        }
                    } else {
                        IconButton(
                            onClick = { editing = true },
                            enabled = tags?.editable == true,
                        ) {
                            Icon(
                                Icons.Filled.Edit,
                                contentDescription = stringResource(
                                    R.string.info_edit,
                                ),
                                tint = if (tags?.editable == true) {
                                    MaterialTheme.colorScheme.onSurface
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                        .copy(alpha = 0.4f)
                                },
                            )
                        }
                    }
                }
                }
                Column(
                    Modifier.weight(1f)
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 16.dp),
                ) {
                    // Cover + facts.
                    Row(Modifier.fillMaxWidth()) {
                        val coverBytes = newArtwork
                            ?: if (removeArtwork) null else tags?.artwork
                        // Sampled (<=512px) decode off the main thread:
                        // a full-size embedded cover decoded in
                        // composition janked opening this sheet.
                        val coverBitmap by produceState<Bitmap?>(
                            initialValue = null,
                            coverBytes,
                        ) {
                            value = coverBytes?.let { bytes ->
                                withContext(Dispatchers.IO) {
                                    runCatching {
                                        decodeSampledArtwork(bytes, 512)
                                    }.getOrNull()
                                }
                            }
                        }
                        val shownCover = coverBitmap
                        if (shownCover != null) {
                            Image(
                                bitmap = shownCover.asImageBitmap(),
                                contentDescription = stringResource(R.string.tag_cover),
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .fillMaxWidth(0.38f)
                                    .aspectRatio(1f)
                                    .border(
                                        1.dp,
                                        MaterialTheme.colorScheme.outline,
                                    ),
                            )
                        } else {
                            Artwork(
                                artworkUri = if (removeArtwork) {
                                    null
                                } else {
                                    track.artworkUri
                                },
                                contentDescription = stringResource(R.string.tag_cover),
                                modifier = Modifier
                                    .fillMaxWidth(0.38f)
                                    .aspectRatio(1f),
                                placeholder = ArtworkPlaceholder.MaskDisc,
                                requestSizePx = 512,
                            )
                        }
                        Spacer(Modifier.width(16.dp))
                        Column(Modifier.weight(1f)) {
                            Text(
                                text = localizeInfoDigits(
                                    formatDuration(
                                        track.durationMs.takeIf { it > 0 }
                                            ?: tags?.durationMs ?: 0L,
                                    ),
                                    locale.language,
                                ),
                                fontSize = 24.sp,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            if (streamLineText.isNotBlank()) {
                                Text(
                                    text = streamLineText,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme
                                        .onSurfaceVariant,
                                )
                            }
                            if (track.sizeBytes > 0) {
                                Text(
                                    text = formatSize(track.sizeBytes),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme
                                        .onSurfaceVariant,
                                )
                            }
                            if (formatName.isNotBlank()) {
                                Text(
                                    text = formatName,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme
                                        .onSurfaceVariant,
                                )
                            }
                            Spacer(Modifier.height(10.dp))
                            Text(
                                text = stringResource(
                                    R.string.info_play_count,
                                    java.text.NumberFormat
                                        .getInstance(locale)
                                        .format(track.playCount),
                                ),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Text(
                                text = lastPlayedText,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    Spacer(Modifier.height(18.dp))
                    if (loadFailed) {
                        Text(
                            text = stringResource(R.string.info_read_failed),
                            color = MaterialTheme.colorScheme.error,
                        )
                        Spacer(Modifier.height(12.dp))
                    } else if (tags == null) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            CircularProgressIndicator(Modifier.size(20.dp))
                            Spacer(Modifier.width(12.dp))
                            Text(stringResource(R.string.info_loading))
                        }
                        Spacer(Modifier.height(12.dp))
                    }
                    if (track.cueStartMs > 0 || track.cueEndMs > 0) {
                        Text(
                            text = stringResource(R.string.tag_cue_note),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Spacer(Modifier.height(8.dp))
                    }
                    // Icon rows (view) / outlined labeled fields (edit),
                    // physical LTR like the reference: icon at the left.
                    CompositionLocalProvider(
                        LocalLayoutDirection provides LayoutDirection.Ltr,
                    ) {
                    Column(
                        verticalArrangement = Arrangement.spacedBy(
                            if (editing) 14.dp else 4.dp,
                        ),
                    ) {
                        TrackInfoField(
                            icon = Icons.Filled.TextFields,
                            labelRes = R.string.tag_title,
                            value = title,
                            editing = editing,
                        ) { title = it }
                        TrackInfoField(
                            icon = Icons.Filled.Person,
                            labelRes = R.string.tag_artist,
                            value = artist,
                            editing = editing,
                        ) { artist = it }
                        TrackInfoField(
                            icon = Icons.Filled.Album,
                            labelRes = R.string.tag_album,
                            value = album,
                            editing = editing,
                        ) { album = it }
                        TrackInfoField(
                            icon = Icons.Filled.People,
                            labelRes = R.string.tag_album_artist,
                            value = albumArtist,
                            editing = editing,
                        ) { albumArtist = it }
                        TrackInfoField(
                            icon = Icons.Filled.MusicNote,
                            labelRes = R.string.tag_genre,
                            value = genre,
                            editing = editing,
                        ) { genre = it }
                        TrackInfoField(
                            icon = Icons.Filled.CalendarMonth,
                            labelRes = R.string.tag_year,
                            value = year,
                            editing = editing,
                            numeric = true,
                            errorText = if (editing && !isValidTagNumber(year)) {
                                stringResource(R.string.info_invalid_number_field)
                            } else {
                                null
                            },
                        ) { year = it }
                        TrackInfoField(
                            icon = Icons.Filled.Tag,
                            labelRes = R.string.tag_track,
                            value = trackNumber,
                            editing = editing,
                            numeric = true,
                            errorText = if (editing &&
                                !isValidTagNumber(trackNumber)
                            ) {
                                stringResource(R.string.info_invalid_number_field)
                            } else {
                                null
                            },
                        ) { trackNumber = it }
                        // Extra fields from the old tabbed dialog stay
                        // reachable: shown in edit mode, and in view
                        // mode whenever they carry a value.
                        if (editing || composer.isNotBlank()) {
                            TrackInfoField(
                                icon = Icons.Filled.Person,
                                labelRes = R.string.tag_composer,
                                value = composer,
                                editing = editing,
                            ) { composer = it }
                        }
                        if (editing || lyricist.isNotBlank()) {
                            TrackInfoField(
                                icon = Icons.Filled.TextFields,
                                labelRes = R.string.tag_lyricist,
                                value = lyricist,
                                editing = editing,
                            ) { lyricist = it }
                        }
                        if (editing || discNumber.isNotBlank()) {
                            TrackInfoField(
                                icon = Icons.Filled.Album,
                                labelRes = R.string.tag_disc,
                                value = discNumber,
                                editing = editing,
                                numeric = true,
                                errorText = if (editing &&
                                    !isValidTagNumber(discNumber)
                                ) {
                                    stringResource(
                                        R.string.info_invalid_number_field,
                                    )
                                } else {
                                    null
                                },
                            ) { discNumber = it }
                        }
                    }
                    }
                    // Online lookup sits by the (empty) rows: offered
                    // only when a target field is empty and title +
                    // artist are known. Tap-only network.
                    val emptyTagFields = buildSet {
                        if (album.isBlank()) add(TagField.ALBUM)
                        if (albumArtist.isBlank()) add(TagField.ALBUM_ARTIST)
                        if (genre.isBlank()) add(TagField.GENRE)
                        if (year.isBlank()) add(TagField.YEAR)
                        if (trackNumber.isBlank()) add(TagField.TRACK_NUMBER)
                        if (discNumber.isBlank()) add(TagField.DISC_NUMBER)
                    }
                    if (tags?.editable == true &&
                        emptyTagFields.isNotEmpty() &&
                        title.isNotBlank() && artist.isNotBlank()
                    ) {
                        val noMatchText = stringResource(
                            R.string.info_online_no_match,
                        )
                        val offlineText = stringResource(
                            R.string.info_online_offline,
                        )
                        val rateText = stringResource(
                            R.string.info_online_rate_limited,
                        )
                        val failedOnlineText = stringResource(
                            R.string.info_online_failed,
                        )
                        val appliedText = stringResource(
                            R.string.info_online_applied,
                        )
                        fun applySuggestions(
                            accepted: List<TagSuggestion>,
                        ) {
                            val updated = MusicBrainz.applyAccepted(
                                mapOf(
                                    TagField.ALBUM to album,
                                    TagField.ALBUM_ARTIST to albumArtist,
                                    TagField.GENRE to genre,
                                    TagField.YEAR to year,
                                    TagField.TRACK_NUMBER to trackNumber,
                                    TagField.DISC_NUMBER to discNumber,
                                ),
                                accepted,
                            )
                            album = updated[TagField.ALBUM].orEmpty()
                            albumArtist =
                                updated[TagField.ALBUM_ARTIST].orEmpty()
                            genre = updated[TagField.GENRE].orEmpty()
                            year = updated[TagField.YEAR].orEmpty()
                            trackNumber =
                                updated[TagField.TRACK_NUMBER].orEmpty()
                            discNumber =
                                updated[TagField.DISC_NUMBER].orEmpty()
                            onlineSuggestions = onlineSuggestions.filter {
                                it !in accepted
                            }
                            if (accepted.any {
                                    it.field == TagField.ALBUM
                                }
                            ) {
                                onlineAlternatives = emptyList()
                            }
                            editing = true
                            message = appliedText
                        }
                        Spacer(Modifier.height(12.dp))
                        if (onlineSearching) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                CircularProgressIndicator(
                                    Modifier.size(20.dp),
                                )
                                Spacer(Modifier.width(12.dp))
                                Text(
                                    stringResource(
                                        R.string.info_online_searching,
                                    ),
                                )
                            }
                        } else if (onlineSuggestions.isEmpty() &&
                            onlineAlternatives.isEmpty()
                        ) {
                            OutlinedButton(onClick = {
                                onlineSearching = true
                                message = null
                                val version = runCatching {
                                    context.packageManager
                                        .getPackageInfo(
                                            context.packageName, 0,
                                        ).versionName
                                }.getOrNull() ?: "0"
                                scope.launch {
                                    val result = MusicBrainzClient(version)
                                        .search(title, artist)
                                    onlineSearching = false
                                    when (result) {
                                        is MusicBrainzResult.Found -> {
                                            onlineSuggestions =
                                                MusicBrainz.suggestions(
                                                    emptyTagFields,
                                                    result.recordings,
                                                )
                                            onlineAlternatives =
                                                if (TagField.ALBUM in
                                                    emptyTagFields
                                                ) {
                                                    MusicBrainz
                                                        .alternativeAlbums(
                                                            result.recordings,
                                                        )
                                                } else {
                                                    emptyList()
                                                }
                                            if (onlineSuggestions.isEmpty()) {
                                                message = noMatchText
                                            }
                                        }
                                        MusicBrainzResult.NoMatch ->
                                            message = noMatchText
                                        MusicBrainzResult.Offline ->
                                            message = offlineText
                                        MusicBrainzResult.RateLimited ->
                                            message = rateText
                                        else -> message = failedOnlineText
                                    }
                                }
                            }) {
                                Text(
                                    stringResource(
                                        R.string.info_online_search,
                                    ),
                                )
                            }
                        }
                        if (onlineSuggestions.isNotEmpty() ||
                            onlineAlternatives.isNotEmpty()
                        ) {
                            Text(
                                text = stringResource(
                                    R.string.info_online_suggestions,
                                ),
                                style = MaterialTheme.typography.titleSmall,
                            )
                            onlineSuggestions.forEach { suggestion ->
                                OnlineSuggestionRow(
                                    suggestion = suggestion,
                                    onAccept = {
                                        applySuggestions(listOf(suggestion))
                                    },
                                )
                            }
                            if (onlineAlternatives.isNotEmpty()) {
                                Text(
                                    text = stringResource(
                                        R.string.info_online_alternatives,
                                    ),
                                    style =
                                        MaterialTheme.typography.titleSmall,
                                )
                                onlineAlternatives.forEach { suggestion ->
                                    OnlineSuggestionRow(
                                        suggestion = suggestion,
                                        onAccept = {
                                            applySuggestions(
                                                listOf(suggestion),
                                            )
                                        },
                                    )
                                }
                            }
                            Row {
                                if (onlineSuggestions.size > 1) {
                                    TextButton(onClick = {
                                        applySuggestions(onlineSuggestions)
                                    }) {
                                        Text(
                                            stringResource(
                                                R.string.info_online_accept_all,
                                            ),
                                        )
                                    }
                                }
                                TextButton(onClick = {
                                    onlineSuggestions = emptyList()
                                    onlineAlternatives = emptyList()
                                }) {
                                    Text(
                                        stringResource(
                                            R.string.info_online_dismiss,
                                        ),
                                    )
                                }
                            }
                        }
                    }
                    if (editing) {
                        Spacer(Modifier.height(16.dp))
                        CoverEditor(
                            artwork = newArtwork
                                ?: if (removeArtwork) null else tags?.artwork,
                            artworkMimeType = newArtworkMime
                                ?: tags?.artworkMimeType,
                            onChange = { coverLauncher.launch("image/*") },
                            onRemove = {
                                removeArtwork = true
                                newArtwork = null
                            },
                            onMessage = { message = it },
                            onSetGroupArtwork = onSetGroupArtwork,
                            youtubeVideoId = YoutubeThumbnail.videoIdIn(
                                tags?.comment,
                            ),
                            coverSearchTitle = title,
                            coverSearchArtist = artist,
                            onFetchedCover = { bytes, mime ->
                                newArtwork = bytes
                                newArtworkMime = mime
                                removeArtwork = false
                            },
                        )
                        Spacer(Modifier.height(12.dp))
                        OutlinedTextField(
                            value = lyrics,
                            onValueChange = { lyrics = it },
                            label = {
                                Text(stringResource(R.string.tag_lyrics_hint))
                            },
                            shape = RectangleShape,
                            modifier = Modifier.fillMaxWidth()
                                .heightIn(min = 160.dp, max = 320.dp),
                        )
                    }
                    if (tags != null && tags?.editable != true) {
                        Spacer(Modifier.height(12.dp))
                        Text(
                            text = stringResource(R.string.info_not_editable),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.error,
                        )
                    }
                    message?.let {
                        Spacer(Modifier.height(12.dp))
                        Text(
                            text = it,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                    Spacer(Modifier.height(24.dp))
                }
                // File path pinned at the bottom, like the reference.
                Text(
                    text = filePath,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                )
            }
        }
    }
}

/** Persian/Arabic digits + decimal separator for the info page. */
internal fun localizeInfoDigits(text: String, language: String): String {
    val zero = when (language) {
        "fa" -> '\u06F0'
        "ar" -> '\u0660'
        else -> return text
    }
    return buildString(text.length) {
        for (ch in text) {
            append(
                when {
                    ch in '0'..'9' -> zero + (ch - '0')
                    ch == '.' -> if (language == "fa") '\u066B' else '\u066B'
                    else -> ch
                },
            )
        }
    }
}

/**
 * Technical line (sample rate, bitrate, channels, bit depth) with
 * each part bidi-isolated so mixed Latin units and Persian words
 * keep their order in RTL (Aster screenshot: parts scrambled and
 * "16 بیت" split across lines).
 */
internal fun trackStreamLine(parts: List<String>, language: String): String {
    val separator = if (language == "fa" || language == "ar") {
        "\u060C "
    } else {
        ", "
    }
    return parts.joinToString(separator) { part ->
        "\u2066" + localizeInfoDigits(part, language) + "\u2069"
    }
}

/** One MusicBrainz suggestion: field, value, source, accept. */
@Composable
internal fun OnlineSuggestionRow(
    suggestion: TagSuggestion,
    onAccept: () -> Unit,
) {
    val labelRes = when (suggestion.field) {
        TagField.ALBUM -> R.string.tag_album
        TagField.ALBUM_ARTIST -> R.string.tag_album_artist
        TagField.GENRE -> R.string.tag_genre
        TagField.YEAR -> R.string.tag_year
        TagField.TRACK_NUMBER -> R.string.tag_track
        TagField.DISC_NUMBER -> R.string.tag_disc
    }
    Row(
        Modifier.fillMaxWidth().padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                text = stringResource(labelRes) + ": " + suggestion.value,
                style = MaterialTheme.typography.bodyLarge,
            )
            Text(
                text = stringResource(
                    R.string.info_online_source,
                    suggestion.sourceRelease,
                    suggestion.sourceYear?.let { " · $it" }.orEmpty(),
                    suggestion.score,
                ),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        TextButton(onClick = onAccept) {
            Text(stringResource(R.string.info_online_accept))
        }
    }
}

/**
 * One tag row on the info page: icon + value in view mode; an outlined
 * field with the label cut into its top edge (label side follows the
 * app direction, icon stays at the physical left) in edit mode.
 */
@Composable
internal fun TrackInfoField(
    icon: ImageVector,
    labelRes: Int,
    value: String,
    editing: Boolean,
    numeric: Boolean = false,
    /** Shown under the field (error border/label) while editing. */
    errorText: String? = null,
    onChange: (String) -> Unit,
) {
    val label = stringResource(labelRes)
    if (!editing) {
        Row(
            Modifier.fillMaxWidth().padding(vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                icon,
                contentDescription = label,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(26.dp),
            )
            Spacer(Modifier.width(16.dp))
            Text(
                text = value.ifBlank { stringResource(R.string.info_empty) },
                fontSize = 17.sp,
                color = if (value.isBlank()) {
                    MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f)
                } else {
                    MaterialTheme.colorScheme.onSurface
                },
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
        return
    }
    // The rows are composed LTR (icon left); the label side is the
    // app locale's: end (right) for fa, start (left) otherwise.
    val labelAtEnd = LocalConfiguration.current.locales[0]?.language == "fa"
    Column(Modifier.fillMaxWidth().padding(top = 8.dp)) {
        Box(Modifier.fillMaxWidth()) {
            Row(
                Modifier.fillMaxWidth()
                    .border(
                        1.dp,
                        if (errorText != null) {
                            MaterialTheme.colorScheme.error
                        } else {
                            MaterialTheme.colorScheme.outline
                        },
                    )
                    .padding(horizontal = 12.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    icon,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(26.dp),
                )
                Spacer(Modifier.width(14.dp))
                BasicTextField(
                    value = value,
                    onValueChange = onChange,
                    singleLine = true,
                    textStyle = TextStyle(
                        color = MaterialTheme.colorScheme.onSurface,
                        fontSize = 17.sp,
                    ),
                    cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                    keyboardOptions = KeyboardOptions(
                        keyboardType = if (numeric) {
                            KeyboardType.Number
                        } else {
                            KeyboardType.Text
                        },
                    ),
                    modifier = Modifier.weight(1f).semantics {
                        contentDescription = label
                    },
                )
            }
            Text(
                text = "$label:",
                style = MaterialTheme.typography.bodySmall,
                color = if (errorText != null) {
                    MaterialTheme.colorScheme.error
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
                modifier = Modifier
                    .align(
                        if (labelAtEnd) Alignment.TopEnd else Alignment.TopStart,
                    )
                    .padding(horizontal = 12.dp)
                    .background(MaterialTheme.colorScheme.background)
                    .padding(horizontal = 4.dp),
            )
        }
        if (errorText != null) {
            Text(
                text = errorText,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier.padding(top = 4.dp),
            )
        }
    }
}

internal const val MAX_COVER_BYTES = 8 * 1024 * 1024
