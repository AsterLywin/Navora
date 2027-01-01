package io.github.asterlywin.navora.feature.files

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.Log
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.FileProvider
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.produceState
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.asterlywin.navora.core.media.MusicBrainzClient
import io.github.asterlywin.navora.core.media.MusicBrainzResult
import io.github.asterlywin.navora.core.media.CoverArtClient
import io.github.asterlywin.navora.core.media.CoverCandidate
import io.github.asterlywin.navora.core.media.CoverSearchResult
import io.github.asterlywin.navora.core.media.YoutubeThumbnail
import io.github.asterlywin.navora.core.ui.NavoraDialog
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.io.File
import java.io.FileOutputStream
import kotlinx.coroutines.withContext

@Composable
internal fun CoverEditor(
    artwork: ByteArray?,
    artworkMimeType: String?,
    onChange: () -> Unit,
    onRemove: () -> Unit,
    onMessage: (String) -> Unit,
    onSetGroupArtwork: ((Boolean, String?) -> Unit)?,
    /** Set when the comment tag carries a YouTube watch URL (rips
     *  whose only cover was Telegram's thumbnail): explicit-tap fetch,
     *  like online lyrics — never a silent network call. */
    youtubeVideoId: String? = null,
    /** Track title/artist for the explicit-tap internet cover
     *  search (MusicBrainz + Cover Art Archive); blank hides it. */
    coverSearchTitle: String = "",
    coverSearchArtist: String = "",
    onFetchedCover: (ByteArray, String) -> Unit = { _, _ -> },
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val savedMessage = stringResource(R.string.tag_cover_saved)
    val copiedMessage = stringResource(R.string.tag_cover_copied)
    val failedMessage = stringResource(R.string.tag_cover_save_failed)
    val saveLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("*/*"),
    ) { uri ->
        val bytes = artwork
        if (uri == null || bytes == null) return@rememberLauncherForActivityResult
        scope.launch {
            val ok = withContext(Dispatchers.IO) {
                runCatching {
                    context.contentResolver.openOutputStream(uri, "wt")
                        ?.use { it.write(bytes) } != null
                }.getOrDefault(false)
            }
            onMessage(if (ok) savedMessage else failedMessage)
        }
    }
    var groupForArtist by remember { mutableStateOf(false) }
    // Internet cover search (explicit tap only): picker state.
    var showCoverPicker by remember { mutableStateOf(false) }
    var coverSearching by remember { mutableStateOf(false) }
    var coverCandidates by remember {
        mutableStateOf<List<CoverCandidate>?>(null)
    }
    var coverSearchErrorRes by remember { mutableStateOf<Int?>(null) }
    var coverDownloading by remember { mutableStateOf(false) }
    val coverClient = remember {
        val version = runCatching {
            context.packageManager
                .getPackageInfo(context.packageName, 0).versionName
        }.getOrNull() ?: "0"
        CoverArtClient(version)
    }
    val coverDoneMessage = stringResource(R.string.tag_internet_cover_done)
    val coverDownloadFailedMessage = stringResource(
        R.string.tag_internet_cover_download_failed,
    )
    val groupLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.GetContent(),
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        runCatching {
            context.contentResolver.takePersistableUriPermission(
                uri, Intent.FLAG_GRANT_READ_URI_PERMISSION,
            )
        }
        onSetGroupArtwork?.invoke(groupForArtist, uri.toString())
    }
    Column {
        Text(
            text = stringResource(R.string.tag_cover),
            style = MaterialTheme.typography.labelLarge,
        )
        Spacer(Modifier.size(6.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            // Sampled (<=512px) decode off the main thread, as above.
            val bitmap by produceState<Bitmap?>(
                initialValue = null,
                artwork,
            ) {
                value = artwork?.let { bytes ->
                    withContext(Dispatchers.IO) {
                        runCatching {
                            decodeSampledArtwork(bytes, 512)
                        }.getOrNull()
                    }
                }
            }
            val shownBitmap = bitmap
            if (shownBitmap != null) {
                Image(
                    bitmap = shownBitmap.asImageBitmap(),
                    contentDescription = stringResource(R.string.tag_cover),
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .size(72.dp)
                        .clip(RoundedCornerShape(8.dp)),
                )
            } else {
                Box(
                    modifier = Modifier
                        .size(72.dp)
                        .background(
                            MaterialTheme.colorScheme.surfaceVariant,
                            RoundedCornerShape(8.dp),
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = stringResource(R.string.tag_no_cover),
                        style = MaterialTheme.typography.labelSmall,
                    )
                }
            }
            Spacer(Modifier.size(12.dp))
            Column {
                TextButton(onClick = onChange) {
                    Text(stringResource(R.string.tag_change_cover))
                }
                if (artwork != null) {
                    TextButton(onClick = onRemove) {
                        Text(stringResource(R.string.tag_remove_cover))
                    }
                }
                if (youtubeVideoId != null) {
                    val doneMessage = stringResource(
                        R.string.tag_fetch_youtube_cover_done,
                    )
                    val failedMessage = stringResource(
                        R.string.tag_fetch_youtube_cover_failed,
                    )
                    var fetching by remember { mutableStateOf(false) }
                    TextButton(
                        enabled = !fetching,
                        onClick = {
                            fetching = true
                            scope.launch {
                                val bytes = withContext(Dispatchers.IO) {
                                    YoutubeThumbnail.fetchSquareJpeg(
                                        youtubeVideoId,
                                    )
                                }
                                fetching = false
                                if (bytes != null) {
                                    onFetchedCover(bytes, "image/jpeg")
                                    onMessage(doneMessage)
                                } else {
                                    onMessage(failedMessage)
                                }
                            }
                        },
                    ) {
                        Text(stringResource(R.string.tag_fetch_youtube_cover))
                    }
                }
                if (coverSearchTitle.isNotBlank() &&
                    coverSearchArtist.isNotBlank()
                ) {
                    TextButton(
                        enabled = !coverSearching,
                        onClick = {
                            showCoverPicker = true
                            coverSearching = true
                            coverCandidates = null
                            coverSearchErrorRes = null
                            val version = runCatching {
                                context.packageManager
                                    .getPackageInfo(
                                        context.packageName, 0,
                                    ).versionName
                            }.getOrNull() ?: "0"
                            scope.launch {
                                val mb = MusicBrainzClient(version)
                                    .search(
                                        coverSearchTitle,
                                        coverSearchArtist,
                                    )
                                when (mb) {
                                    is MusicBrainzResult.Found -> {
                                        when (
                                            val result = coverClient
                                                .search(mb.recordings)
                                        ) {
                                            is CoverSearchResult.Found ->
                                                coverCandidates =
                                                    result.candidates
                                            CoverSearchResult.NoCover ->
                                                coverCandidates = emptyList()
                                            CoverSearchResult.Offline ->
                                                coverSearchErrorRes =
                                                    R.string
                                                        .tag_internet_cover_offline
                                            CoverSearchResult.Failed ->
                                                coverSearchErrorRes =
                                                    R.string
                                                        .tag_internet_cover_failed
                                        }
                                    }
                                    MusicBrainzResult.NoMatch ->
                                        coverCandidates = emptyList()
                                    MusicBrainzResult.Offline ->
                                        coverSearchErrorRes =
                                            R.string.tag_internet_cover_offline
                                    else -> coverSearchErrorRes =
                                        R.string.tag_internet_cover_failed
                                }
                                coverSearching = false
                            }
                        },
                    ) {
                        Text(
                            stringResource(
                                R.string.tag_search_internet_cover,
                            ),
                        )
                    }
                }
            }
        }
        if (showCoverPicker) {
            InternetCoverPickerDialog(
                searching = coverSearching,
                candidates = coverCandidates,
                errorRes = coverSearchErrorRes,
                downloading = coverDownloading,
                client = coverClient,
                onDismiss = { showCoverPicker = false },
                onPick = { candidate ->
                    coverDownloading = true
                    scope.launch {
                        val downloaded = coverClient.downloadCover(candidate)
                        coverDownloading = false
                        if (downloaded != null) {
                            onFetchedCover(downloaded.first, downloaded.second)
                            onMessage(coverDoneMessage)
                            showCoverPicker = false
                        } else {
                            onMessage(coverDownloadFailedMessage)
                        }
                    }
                },
            )
        }
        if (artwork != null) {
            // Save cover to a file / copy it to the clipboard (audit 18).
            Row {
                TextButton(onClick = {
                    val ext = when (artworkMimeType?.lowercase()) {
                        "image/png" -> "png"
                        "image/webp" -> "webp"
                        else -> "jpg"
                    }
                    saveLauncher.launch("cover.$ext")
                }) {
                    Text(stringResource(R.string.tag_save_cover))
                }
                TextButton(onClick = {
                    scope.launch {
                        val ok = withContext(Dispatchers.IO) {
                            runCatching {
                                val ext = when (artworkMimeType?.lowercase()) {
                                    "image/png" -> "png"
                                    "image/webp" -> "webp"
                                    else -> "jpg"
                                }
                                val dir = File(context.cacheDir, "covers")
                                    .apply { mkdirs() }
                                val file = File(
                                    dir,
                                    "cover-" + artwork.contentHashCode()
                                        .toString(16) + "." + ext,
                                )
                                file.writeBytes(artwork)
                                val uri = FileProvider.getUriForFile(
                                    context,
                                    context.packageName + ".fileprovider",
                                    file,
                                )
                                val clipboard = context.getSystemService(
                                    Context.CLIPBOARD_SERVICE,
                                ) as ClipboardManager
                                clipboard.setPrimaryClip(
                                    ClipData.newUri(
                                        context.contentResolver,
                                        "cover",
                                        uri,
                                    ),
                                )
                                true
                            }.getOrDefault(false)
                        }
                        onMessage(if (ok) copiedMessage else failedMessage)
                    }
                }) {
                    Text(stringResource(R.string.tag_copy_cover))
                }
            }
        }
        if (onSetGroupArtwork != null) {
            // Custom album/artist thumbnail (audit 18): applies to every
            // track of the album/artist and survives rescans.
            Row {
                TextButton(onClick = {
                    groupForArtist = false
                    groupLauncher.launch("image/*")
                }) {
                    Text(stringResource(R.string.tag_album_cover))
                }
                TextButton(onClick = {
                    groupForArtist = true
                    groupLauncher.launch("image/*")
                }) {
                    Text(stringResource(R.string.tag_artist_cover))
                }
            }
            TextButton(onClick = {
                onSetGroupArtwork(false, null)
                onSetGroupArtwork(true, null)
            }) {
                Text(stringResource(R.string.tag_reset_group_covers))
            }
        }
    }
}

/**
 * Internet cover picker: candidates from Cover Art Archive with
 * loading / empty / error states. Picking downloads the full cover;
 * nothing is written until the editor's normal save.
 */
@Composable
internal fun InternetCoverPickerDialog(
    searching: Boolean,
    candidates: List<CoverCandidate>?,
    errorRes: Int?,
    downloading: Boolean,
    client: CoverArtClient,
    onDismiss: () -> Unit,
    onPick: (CoverCandidate) -> Unit,
) {
    NavoraDialog(
    onDismiss = onDismiss,
    title = stringResource(R.string.tag_internet_cover_title),
    dismissText = stringResource(R.string.info_close),
    onDismissButton = onDismiss,
) {
Column(
                Modifier.fillMaxWidth()
                    .heightIn(max = 480.dp)
                    .verticalScroll(rememberScrollState()),
            ) {
                when {
                    searching || downloading -> Row(
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        CircularProgressIndicator(Modifier.size(20.dp))
                        Spacer(Modifier.width(12.dp))
                        Text(
                            stringResource(
                                R.string.tag_internet_cover_searching,
                            ),
                        )
                    }
                    errorRes != null -> Text(stringResource(errorRes))
                    candidates.isNullOrEmpty() -> Text(
                        stringResource(R.string.tag_internet_cover_empty),
                    )
                    else -> candidates.chunked(2).forEach { row ->
                        Row(Modifier.fillMaxWidth()) {
                            row.forEach { candidate ->
                                Column(
                                    Modifier.weight(1f)
                                        .padding(4.dp)
                                        .clickable { onPick(candidate) },
                                ) {
                                    val bitmap by produceState<Bitmap?>(
                                        initialValue = null,
                                        candidate.thumbnailUrl,
                                    ) {
                                        val bytes = client
                                            .downloadThumbnail(candidate)
                                        value = bytes?.let {
                                            withContext(Dispatchers.IO) {
                                                runCatching {
                                                    decodeSampledArtwork(
                                                        it, 512,
                                                    )
                                                }.getOrNull()
                                            }
                                        }
                                    }
                                    val shown = bitmap
                                    if (shown != null) {
                                        Image(
                                            bitmap = shown.asImageBitmap(),
                                            contentDescription =
                                                candidate.releaseTitle,
                                            contentScale = ContentScale.Crop,
                                            modifier = Modifier.fillMaxWidth()
                                                .aspectRatio(1f)
                                                .clip(
                                                    RoundedCornerShape(8.dp),
                                                ),
                                        )
                                    } else {
                                        Box(
                                            Modifier.fillMaxWidth()
                                                .aspectRatio(1f)
                                                .background(
                                                    MaterialTheme.colorScheme
                                                        .surfaceVariant,
                                                    RoundedCornerShape(8.dp),
                                                ),
                                            contentAlignment =
                                                Alignment.Center,
                                        ) {
                                            CircularProgressIndicator(
                                                Modifier.size(20.dp),
                                            )
                                        }
                                    }
                                    Text(
                                        text = stringResource(
                                            R.string
                                                .tag_internet_cover_source,
                                            candidate.releaseTitle,
                                            candidate.releaseYear
                                                ?.let { " · $it" }
                                                .orEmpty(),
                                            candidate.score,
                                        ),
                                        style = MaterialTheme.typography
                                            .bodySmall,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                            if (row.size == 1) Spacer(Modifier.weight(1f))
                        }
                    }
                }
            }
}
}

internal const val MAX_ARTWORK_PX = 1600

/**
 * Decodes [bytes] sampled so neither side exceeds [maxPx]
 * ([MAX_ARTWORK_PX] for the cache file, 512 for on-screen previews).
 */
internal fun decodeSampledArtwork(
    bytes: ByteArray,
    maxPx: Int = MAX_ARTWORK_PX,
): Bitmap? {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
    if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
    var sampleSize = 1
    while (maxOf(bounds.outWidth, bounds.outHeight) / sampleSize > maxPx) {
        sampleSize *= 2
    }
    val options = BitmapFactory.Options().apply { inSampleSize = sampleSize }
    return BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)
}

/**
 * Writes embedded artwork to a downsampled cache file and returns its file://
 * URI (Coil cannot load raw tag bytes). Call off the main thread.
 */
internal fun writeArtworkCacheFile(
    context: Context,
    bytes: ByteArray,
    keySeed: String,
): String? = runCatching {
    val dir = File(context.cacheDir, "artwork").apply { mkdirs() }
    val name = "cover-" + (keySeed.hashCode().toLong() and 0xFFFF_FFFFL) +
        "-" + bytes.size + "-" + bytes.contentHashCode() + "-1600.jpg"
    val file = File(dir, name)
    if (file.exists() && file.length() > 0) {
        return@runCatching Uri.fromFile(file).toString()
    }
    val bitmap = decodeSampledArtwork(bytes) ?: return@runCatching null
    FileOutputStream(file).use { out ->
        bitmap.compress(Bitmap.CompressFormat.JPEG, 92, out)
    }
    Uri.fromFile(file).toString()
}.onFailure { Log.e(TAG, "Artwork cache write failed", it) }.getOrNull()
