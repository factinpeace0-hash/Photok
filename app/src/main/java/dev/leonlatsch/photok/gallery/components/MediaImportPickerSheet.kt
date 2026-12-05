/*
 *   Copyright 2020-2026 Leon Latsch
 *
 *   Licensed under the Apache License, Version 2.0 (the "License");
 *   you may not use this file except in compliance with the License.
 *   You may obtain a copy of the License at
 *
 *        http://www.apache.org/licenses/LICENSE-2.0
 *
 *   Unless required by applicable law or agreed to in writing, software
 *   distributed under the License is distributed on an "AS IS" BASIS,
 *   WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 *   See the License for the specific language governing permissions and
 *   limitations under the License.
 */

/*
 * Independent Photok gallery picker. Its interactions follow familiar Telegram-style
 * media-picker patterns without copying Telegram's GPL-licensed implementation.
 */
package dev.leonlatsch.photok.gallery.components

import android.Manifest
import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.database.ContentObserver
import android.net.Uri
import android.os.Build
import android.os.CancellationSignal
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import android.util.Log
import android.util.Size
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.Image
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.staggeredgrid.LazyVerticalStaggeredGrid
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridCells
import androidx.compose.foundation.lazy.staggeredgrid.items
import androidx.compose.foundation.lazy.staggeredgrid.rememberLazyStaggeredGridState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.media3.common.MediaItem
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import coil.compose.AsyncImage
import dev.leonlatsch.photok.R
import dev.leonlatsch.photok.model.database.entity.PhotoType
import java.io.File
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private data class PickerMedia(
    val id: Long,
    val uri: Uri,
    val name: String,
    val mimeType: String,
    val isVideo: Boolean,
    val bucketId: String?,
    val bucketName: String?,
    val dateAdded: Long,
    val durationMs: Long,
)

private object DeviceMediaRepository {
    private const val MEDIA_SELECTION =
        MediaStore.Files.FileColumns.MEDIA_TYPE + " IN (?, ?)"
    private val MEDIA_ARGS = arrayOf(
        MediaStore.Files.FileColumns.MEDIA_TYPE_IMAGE.toString(),
        MediaStore.Files.FileColumns.MEDIA_TYPE_VIDEO.toString(),
    )

    // One immutable in-memory snapshot is shared while the picker is open.
    @Volatile private var cachedItems: List<PickerMedia>? = null
    @Volatile private var databaseState: String? = null
    @Volatile private var generation: Long = 0L

    fun invalidate() {
        cachedItems = null
        databaseState = null
        generation = 0L
    }

    suspend fun load(context: Context): List<PickerMedia> =
        kotlinx.coroutines.withContext(Dispatchers.IO) {
            try {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    val volumeNames = runCatching { MediaStore.getExternalVolumeNames(context) }.getOrNull()
                    if (volumeNames?.size == 1) {
                        return@withContext loadSingleVolume(context, volumeNames.first())
                    }
                }

                // Multi-volume and older Android devices use a complete MediaStore scan.
                queryMedia(context).also {
                    cachedItems = it
                    databaseState = null
                    generation = 0L
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                // A generation/delta query can fail on vendor MediaStore providers even when read access is valid.
                // Drop the incremental snapshot and immediately retry with a clean full scan.
                invalidate()
                try {
                    queryMedia(context).also {
                        cachedItems = it
                        databaseState = null
                        generation = 0L
                    }
                } catch (fallbackFailure: Exception) {
                    if (fallbackFailure is CancellationException) throw fallbackFailure
                    fallbackFailure.addSuppressed(failure)
                    throw fallbackFailure
                }
            }
        }

    @androidx.annotation.RequiresApi(Build.VERSION_CODES.R)
    private fun loadSingleVolume(context: Context, volume: String): List<PickerMedia> {
        val nextDatabaseState = volume + ":" + MediaStore.getVersion(context, volume)
        val currentGeneration = MediaStore.getGeneration(context, volume)
        val previous = cachedItems
        if (previous == null || databaseState != nextDatabaseState || currentGeneration < generation) {
            // Take the generation before scanning: changes arriving during the scan are picked up next time.
            val snapshotGeneration = currentGeneration
            return queryMedia(context).also {
                cachedItems = it
                databaseState = nextDatabaseState
                generation = snapshotGeneration
            }
        }

        val currentKeys = queryKeys(context)
        val changed = queryMedia(
            context,
            additionalSelection = MediaStore.MediaColumns.GENERATION_MODIFIED + " > ?",
            extraArgs = arrayOf(generation.toString()),
        )
        val next = previous.associateByTo(LinkedHashMap()) { it.id }
        next.keys.retainAll(currentKeys)
        changed.forEach { next[it.id] = it }

        // If permission scope changed or a new row is not represented by the generation query,
        // do a safe full scan rather than publishing an incomplete gallery.
        val unresolvedNewRows = currentKeys.any { it !in next }
        val result = if (unresolvedNewRows || changed.size > currentKeys.size / 2) {
            queryMedia(context)
        } else {
            next.values.sortedWith(
                compareByDescending<PickerMedia> { it.dateAdded }.thenByDescending { it.id },
            )
        }

        cachedItems = result
        databaseState = nextDatabaseState
        generation = currentGeneration
        return result
    }

    private fun queryKeys(context: Context): Set<Long> {
        val keys = LinkedHashSet<Long>()
        val collection = MediaStore.Files.getContentUri("external")
        context.contentResolver.query(
            collection,
            arrayOf(MediaStore.MediaColumns._ID),
            MEDIA_SELECTION,
            MEDIA_ARGS,
            null,
        )?.use { cursor ->
            val idColumn = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns._ID)
            while (cursor.moveToNext()) keys.add(cursor.getLong(idColumn))
        }
        return keys
    }

    private fun queryMedia(
        context: Context,
        additionalSelection: String? = null,
        extraArgs: Array<String> = emptyArray(),
    ): List<PickerMedia> {
        val resolver = context.contentResolver
        val collection = MediaStore.Files.getContentUri("external")
        val projection = arrayOf(
            MediaStore.MediaColumns._ID,
            MediaStore.MediaColumns.DISPLAY_NAME,
            MediaStore.MediaColumns.MIME_TYPE,
            MediaStore.MediaColumns.DATE_ADDED,
            MediaStore.Files.FileColumns.MEDIA_TYPE,
            MediaStore.Images.ImageColumns.BUCKET_ID,
            MediaStore.Images.ImageColumns.BUCKET_DISPLAY_NAME,
            MediaStore.Video.VideoColumns.DURATION,
        )
        val selection = if (additionalSelection == null) {
            MEDIA_SELECTION
        } else {
            MEDIA_SELECTION + " AND " + additionalSelection
        }
        val args = MEDIA_ARGS + extraArgs
        val order = MediaStore.MediaColumns.DATE_ADDED + " DESC, " + MediaStore.MediaColumns._ID + " DESC"
        val result = ArrayList<PickerMedia>()
        resolver.query(collection, projection, selection, args, order)?.use { cursor ->
            val idCol = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns._ID)
            val nameCol = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.DISPLAY_NAME)
            val mimeCol = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.MIME_TYPE)
            val dateCol = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.DATE_ADDED)
            val typeCol = cursor.getColumnIndexOrThrow(MediaStore.Files.FileColumns.MEDIA_TYPE)
            val bucketCol = cursor.getColumnIndexOrThrow(MediaStore.Images.ImageColumns.BUCKET_ID)
            val bucketNameCol = cursor.getColumnIndexOrThrow(MediaStore.Images.ImageColumns.BUCKET_DISPLAY_NAME)
            val durationCol = cursor.getColumnIndexOrThrow(MediaStore.Video.VideoColumns.DURATION)
            while (cursor.moveToNext()) {
                val id = cursor.getLong(idCol)
                val isVideo = cursor.getInt(typeCol) == MediaStore.Files.FileColumns.MEDIA_TYPE_VIDEO
                val uri = ContentUris.withAppendedId(collection, id)
                val mime = cursor.getString(mimeCol).orEmpty().ifBlank { resolver.getType(uri).orEmpty() }
                if (PhotoType.fromMimeType(mime) == PhotoType.UNDEFINED) continue
                result.add(
                    PickerMedia(
                        id = id,
                        uri = uri,
                        name = cursor.getString(nameCol).orEmpty().ifBlank { "Media " + id },
                        mimeType = mime,
                        isVideo = isVideo,
                        bucketId = if (cursor.isNull(bucketCol)) null else cursor.getString(bucketCol),
                        bucketName = cursor.getString(bucketNameCol),
                        dateAdded = cursor.getLong(dateCol),
                        durationMs = if (isVideo && !cursor.isNull(durationCol)) cursor.getLong(durationCol) else 0L,
                    ),
                )
            }
        }
        return result
    }
}
private fun Context.hasPhotokMediaAccess(): Boolean {
    fun granted(permission: String) =
        ContextCompat.checkSelfPermission(this, permission) == PackageManager.PERMISSION_GRANTED

    return when {
        Build.VERSION.SDK_INT >= 34 ->
            granted(Manifest.permission.READ_MEDIA_IMAGES) ||
                granted(Manifest.permission.READ_MEDIA_VIDEO) ||
                granted(Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED)
        Build.VERSION.SDK_INT >= 33 ->
            granted(Manifest.permission.READ_MEDIA_IMAGES) || granted(Manifest.permission.READ_MEDIA_VIDEO)
        else -> granted(Manifest.permission.READ_EXTERNAL_STORAGE)
    }
}

private fun mediaPermissionsToRequest(): Array<String> = when {
    Build.VERSION.SDK_INT >= 34 -> arrayOf(
        Manifest.permission.READ_MEDIA_IMAGES,
        Manifest.permission.READ_MEDIA_VIDEO,
        Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED,
    )
    Build.VERSION.SDK_INT >= 33 -> arrayOf(
        Manifest.permission.READ_MEDIA_IMAGES,
        Manifest.permission.READ_MEDIA_VIDEO,
    )
    else -> arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE)
}

private fun Context.hasPhotokCameraAccess(): Boolean =
    ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED

private fun PickerMedia.displayDate(): String {
    val instant = Instant.ofEpochSecond(dateAdded.coerceAtLeast(0L))
    return DateTimeFormatter.ofPattern("d MMM yyyy", Locale.getDefault())
        .withZone(ZoneId.systemDefault())
        .format(instant)
}

private fun PickerMedia.displayMonthYear(): String {
    val instant = Instant.ofEpochSecond(dateAdded.coerceAtLeast(0L))
    return DateTimeFormatter.ofPattern("MMMM yyyy", Locale.getDefault())
        .withZone(ZoneId.systemDefault())
        .format(instant)
}

private fun formatDuration(durationMs: Long): String {
    val totalSeconds = (durationMs / 1000L).coerceAtLeast(0L)
    return "%d:%02d".format(Locale.ROOT, totalSeconds / 60L, totalSeconds % 60L)
}

@OptIn(ExperimentalFoundationApi::class, androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
fun MediaImportPickerSheet(
    open: Boolean,
    onDismissRequest: () -> Unit,
    onImport: (List<Uri>) -> Unit,
) {
    if (!open) return

    val context = LocalContext.current
    val resolver = context.contentResolver
    val lifecycleOwner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()
    val gridState = rememberLazyStaggeredGridState()
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = false)
    val selectedUris = remember { mutableStateListOf<Uri>() }
    // Keep layout coordinates outside snapshot state: scrolling must not recompose the picker on every frame.
    val tileBounds = remember { mutableMapOf<Long, Rect>() }

    var mediaItems by remember { mutableStateOf<List<PickerMedia>>(emptyList()) }
    var isLoading by remember { mutableStateOf(false) }
    var mediaError by remember { mutableStateOf(false) }
    var hasMediaAccess by remember { mutableStateOf(context.hasPhotokMediaAccess()) }
    var hasCameraAccess by remember { mutableStateOf(context.hasPhotokCameraAccess()) }
    var refreshVersion by remember { mutableStateOf(0) }
    var selectedAlbumId by remember { mutableStateOf<String?>(null) }
    var albumMenuExpanded by remember { mutableStateOf(false) }
    var showCamera by remember { mutableStateOf(false) }
    var cameraTileBounds by remember { mutableStateOf<Rect?>(null) }
    var cameraSourceBounds by remember { mutableStateOf<Rect?>(null) }
    var previewMediaId by remember { mutableStateOf<Long?>(null) }
    var previewSourceBounds by remember { mutableStateOf<Rect?>(null) }
    var previewBackRequest by remember { mutableStateOf(0) }
    var gridBounds by remember { mutableStateOf(Rect.Zero) }
    var dragSelectTarget by remember { mutableStateOf(true) }
    var lastDraggedMediaId by remember { mutableStateOf<Long?>(null) }
    var isFastScrollDragging by remember { mutableStateOf(false) }

    val mediaPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions(),
    ) {
        DeviceMediaRepository.invalidate()
        hasMediaAccess = context.hasPhotokMediaAccess()
        if (hasMediaAccess) refreshVersion++
    }

    val cameraPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) {
        hasCameraAccess = context.hasPhotokCameraAccess()
        if (hasCameraAccess) {
            cameraSourceBounds = cameraTileBounds
            showCamera = true
        }
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                val latestMediaAccess = context.hasPhotokMediaAccess()
                if (latestMediaAccess != hasMediaAccess) DeviceMediaRepository.invalidate()
                hasMediaAccess = latestMediaAccess
                hasCameraAccess = context.hasPhotokCameraAccess()
                refreshVersion++
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    LaunchedEffect(open, hasMediaAccess, refreshVersion) {
        if (!open || !hasMediaAccess) return@LaunchedEffect
        isLoading = true
        mediaError = false

        var loaded = false
        var lastFailure: Exception? = null
        try {
            for (attempt in 0..2) {
                try {
                    mediaItems = DeviceMediaRepository.load(context)
                    loaded = true
                    break
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (failure: SecurityException) {
                    lastFailure = failure
                    hasMediaAccess = context.hasPhotokMediaAccess()
                    if (!hasMediaAccess) break
                } catch (failure: Exception) {
                    lastFailure = failure
                }

                if (!loaded && attempt < 2) {
                    delay(120L * (attempt + 1))
                }
            }
            mediaError = !loaded
            if (!loaded) {
                Log.e("PhotokMediaPicker", "MediaStore failed after automatic retries", lastFailure)
            }
        } finally {
            isLoading = false
        }
    }

    DisposableEffect(open, hasMediaAccess) {
        if (!open || !hasMediaAccess) {
            onDispose { }
        } else {
            val handler = Handler(Looper.getMainLooper())
            val refreshRunnable = Runnable { refreshVersion++ }
            val observer = object : ContentObserver(handler) {
                override fun onChange(selfChange: Boolean) {
                    handler.removeCallbacks(refreshRunnable)
                    handler.postDelayed(refreshRunnable, 420L)
                }
            }
            resolver.registerContentObserver(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, true, observer)
            resolver.registerContentObserver(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, true, observer)
            onDispose {
                handler.removeCallbacks(refreshRunnable)
                runCatching { resolver.unregisterContentObserver(observer) }
            }
        }
    }

    val albums = remember(mediaItems) {
        mediaItems.mapNotNull { item ->
            val id = item.bucketId ?: return@mapNotNull null
            val name = item.bucketName?.takeIf(String::isNotBlank) ?: return@mapNotNull null
            id to name
        }.distinctBy { it.first }.sortedBy { it.second.lowercase(Locale.ROOT) }
    }
    val visibleMedia = remember(mediaItems, selectedAlbumId) {
        if (selectedAlbumId == null) mediaItems
        else mediaItems.filter { it.bucketId == selectedAlbumId }
    }

    fun toggleSelection(item: PickerMedia) {
        if (selectedUris.contains(item.uri)) selectedUris.remove(item.uri)
        else selectedUris.add(item.uri)
    }

    fun applyRangeSelection(mediaId: Long) {
        val item = visibleMedia.firstOrNull { it.id == mediaId } ?: return
        val isSelected = selectedUris.contains(item.uri)
        if (dragSelectTarget && !isSelected) selectedUris.add(item.uri)
        if (!dragSelectTarget && isSelected) selectedUris.remove(item.uri)
    }

    val density = LocalDensity.current

    ModalBottomSheet(
        onDismissRequest = onDismissRequest,
        sheetState = sheetState,
        containerColor = Color(0xFF08090D),
        contentColor = Color.White,
        scrimColor = Color.Black.copy(alpha = 0.56f),
        tonalElevation = 0.dp,
        shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
        dragHandle = {
            Box(
                Modifier
                    .padding(top = 10.dp, bottom = 8.dp)
                    .size(width = 34.dp, height = 4.dp)
                    .clip(CircleShape)
                    .background(Color.White.copy(alpha = 0.30f)),
            )
        },
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .fillMaxHeight(0.92f),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .padding(horizontal = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box {
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(20.dp))
                            .clickable { albumMenuExpanded = true }
                            .padding(horizontal = 9.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = albums.firstOrNull { it.first == selectedAlbumId }?.second ?: "Gallery",
                            color = Color.White,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 17.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text("  ▾", color = Color.White.copy(alpha = 0.72f), fontSize = 14.sp)
                    }
                    DropdownMenu(
                        expanded = albumMenuExpanded,
                        onDismissRequest = { albumMenuExpanded = false },
                    ) {
                        DropdownMenuItem(
                            text = { Text("All media") },
                            onClick = {
                                selectedAlbumId = null
                                albumMenuExpanded = false
                            },
                        )
                        albums.forEach { (id, name) ->
                            DropdownMenuItem(
                                text = { Text(name, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                                onClick = {
                                    selectedAlbumId = id
                                    albumMenuExpanded = false
                                },
                            )
                        }
                    }
                }

                Spacer(Modifier.weight(1f))

                if (selectedUris.isNotEmpty()) {
                    Text(
                        text = selectedUris.size.toString() + " selected",
                        color = Color.White.copy(alpha = 0.74f),
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium,
                    )
                    TextButton(onClick = { selectedUris.clear() }) {
                        Text("Clear", color = Color(0xFF83B9FF))
                    }
                }

                Text(
                    text = "×",
                    color = Color.White.copy(alpha = 0.9f),
                    fontSize = 28.sp,
                    modifier = Modifier
                        .clip(CircleShape)
                        .clickable(onClick = onDismissRequest)
                        .padding(start = 8.dp, end = 3.dp, top = 1.dp, bottom = 3.dp),
                )
            }

            Column(Modifier.weight(1f).fillMaxWidth()) {
                Column(Modifier.fillMaxSize()) {
                        when {
                    !hasMediaAccess -> PickerEmptyState(
                        title = "Allow photo access",
                        message = "Photok needs access to your photos and videos to show your device gallery here.",
                        action = "Allow access",
                        onAction = { mediaPermissionLauncher.launch(mediaPermissionsToRequest()) },
                        modifier = Modifier.weight(1f),
                    )
                    isLoading && mediaItems.isEmpty() -> Box(
                        modifier = Modifier.weight(1f).fillMaxWidth(),
                        contentAlignment = Alignment.Center,
                    ) {
                        CircularProgressIndicator(color = Color(0xFF78B7FF))
                    }
                    mediaError -> PickerEmptyState(
                        title = "Couldn't load media",
                        message = "Check media access and try again.",
                        action = "Retry",
                        onAction = { refreshVersion++ },
                        modifier = Modifier.weight(1f),
                    )
                    visibleMedia.isEmpty() -> PickerEmptyState(
                        title = "No media found",
                        message = "Photos and videos available to Photok will appear here.",
                        modifier = Modifier.weight(1f),
                    )
                    else -> {
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth()
                                .onGloballyPositioned { gridBounds = it.boundsInWindow() }
                                .pointerInput(visibleMedia) {
                                    detectDragGesturesAfterLongPress(
                                        onDragStart = { localPosition ->
                                            val absolute = Offset(
                                                x = gridBounds.left + localPosition.x,
                                                y = gridBounds.top + localPosition.y,
                                            )
                                            val hit = tileBounds.entries.firstOrNull { it.value.contains(absolute) }?.key
                                            if (hit != null) {
                                                val item = visibleMedia.firstOrNull { it.id == hit }
                                                if (item != null) {
                                                    dragSelectTarget = !selectedUris.contains(item.uri)
                                                    lastDraggedMediaId = hit
                                                    applyRangeSelection(hit)
                                                }
                                            }
                                        },
                                        onDrag = { change, _ ->
                                            val absolute = Offset(
                                                x = gridBounds.left + change.position.x,
                                                y = gridBounds.top + change.position.y,
                                            )
                                            val hit = tileBounds.entries.firstOrNull { it.value.contains(absolute) }?.key
                                            if (hit != null && hit != lastDraggedMediaId) {
                                                lastDraggedMediaId = hit
                                                applyRangeSelection(hit)
                                            }
                                            change.consume()
                                        },
                                        onDragEnd = { lastDraggedMediaId = null },
                                        onDragCancel = { lastDraggedMediaId = null },
                                    )
                                },
                        ) {
                            LazyVerticalStaggeredGrid(
                                columns = StaggeredGridCells.Fixed(
                                    if (LocalConfiguration.current.orientation == android.content.res.Configuration.ORIENTATION_LANDSCAPE) 5 else 3,
                                ),
                                state = gridState,
                                modifier = Modifier.fillMaxSize(),
                                contentPadding = androidx.compose.foundation.layout.PaddingValues(
                                    start = 2.dp,
                                    end = 2.dp,
                                    top = 2.dp,
                                    bottom = 10.dp,
                                ),
                                horizontalArrangement = Arrangement.spacedBy(2.dp),
                                verticalItemSpacing = 2.dp,
                            ) {
                                item(key = "photok-camera-tile") {
                                    CameraPreviewTile(
                                        hasCameraPermission = hasCameraAccess,
                                        previewActive = !showCamera,
                                        onBoundsChanged = { cameraTileBounds = it },
                                        onClick = {
                                            cameraSourceBounds = cameraTileBounds
                                            if (hasCameraAccess) {
                                                showCamera = true
                                            } else {
                                                cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
                                            }
                                        },
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .aspectRatio(0.52f),
                                    )
                                }
                                items(
                                    items = visibleMedia,
                                    key = { it.id },
                                    contentType = { if (it.isVideo) "video" else "photo" },
                                ) { item ->
                                    val selected = selectedUris.contains(item.uri)
                                    val order = selectedUris.indexOf(item.uri) + 1
                                    MediaGridTile(
                                        item = item,
                                        selected = selected,
                                        selectedOrder = order,
                                        onBoundsChanged = { id, bounds -> if (bounds == null) tileBounds.remove(id) else tileBounds[id] = bounds },
                                        onPreview = { bounds ->
                                            if (selectedUris.isNotEmpty()) {
                                                toggleSelection(item)
                                            } else {
                                                previewSourceBounds = bounds
                                                previewMediaId = item.id
                                            }
                                        },
                                        onToggleSelection = { toggleSelection(item) },
                                    )
                                }
                            }

                            TelegramDateFastScrollRail(
                                media = visibleMedia,
                                gridState = gridState,
                                isExpanded = sheetState.currentValue == androidx.compose.material3.SheetValue.Expanded,
                                isDragging = isFastScrollDragging,
                                onDraggingChanged = { isFastScrollDragging = it },
                                modifier = Modifier.align(Alignment.CenterEnd),
                            )
                        }
                    }
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(66.dp)
                        .padding(horizontal = 14.dp, vertical = 7.dp)
                        .clip(RoundedCornerShape(24.dp))
                        .background(Color(0xFF202126).copy(alpha = 0.97f))
                        .border(1.dp, Color.White.copy(alpha = 0.08f), RoundedCornerShape(24.dp))
                        .padding(horizontal = 18.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.ic_nav_photos),
                            contentDescription = "Gallery",
                            tint = Color(0xFF75A9FF),
                            modifier = Modifier.size(25.dp),
                        )
                        Text(
                            "Gallery",
                            color = Color(0xFF75A9FF),
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                    Spacer(Modifier.weight(1f))
                    AnimatedVisibility(
                        visible = selectedUris.isNotEmpty(),
                        enter = fadeIn(tween(150)) + scaleIn(initialScale = 0.94f),
                        exit = fadeOut(tween(120)) + scaleOut(targetScale = 0.94f),
                    ) {
                        Button(
                            onClick = { onImport(selectedUris.toList()) },
                            modifier = Modifier.height(46.dp),
                        ) {
                            Text(
                                "Import " + selectedUris.size.toString(),
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                    }
                }
                    }
            }
        }
    }

    BackHandler(enabled = previewMediaId != null) {
        previewBackRequest++
    }

    if (showCamera) {
        CameraCaptureOverlay(
            sourceBounds = cameraSourceBounds,
            onDismiss = {
                showCamera = false
                cameraSourceBounds = null
            },
            onCaptured = { uri ->
                if (!selectedUris.contains(uri)) selectedUris.add(uri)
                refreshVersion++
            },
        )
    }

    if (previewMediaId != null && !showCamera && visibleMedia.isNotEmpty()) {
        MediaPreviewOverlay(
            media = visibleMedia,
            initialMediaId = previewMediaId!!,
            sourceBounds = previewSourceBounds,
            selectedUris = selectedUris.toList(),
            tileBounds = tileBounds,
            backRequest = previewBackRequest,
            onToggleSelection = { item -> toggleSelection(item) },
            onImport = { onImport(it) },
            onDismiss = {
                previewMediaId = null
                previewSourceBounds = null
            },
        )
    }
}

@Composable
private fun TelegramDateFastScrollRail(
    media: List<PickerMedia>,
    gridState: androidx.compose.foundation.lazy.staggeredgrid.LazyStaggeredGridState,
    isExpanded: Boolean,
    isDragging: Boolean,
    onDraggingChanged: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    // Telegram exposes fast-scroll only for an expanded gallery with more than 30 entries.
    if (!isExpanded || media.size + 1 <= 30) return

    val scope = rememberCoroutineScope()
    var showDateBubble by remember { mutableStateOf(false) }
    var draggedDate by remember { mutableStateOf<String?>(null) }
    val firstMediaIndex = (gridState.firstVisibleItemIndex - 1).coerceIn(0, media.lastIndex)
    val currentDate = draggedDate ?: media[firstMediaIndex].displayMonthYear()
    val scrollProgress = if (media.size <= 1) 0f else {
        firstMediaIndex.toFloat() / (media.size - 1).toFloat()
    }

    LaunchedEffect(gridState.isScrollInProgress, isDragging) {
        if (gridState.isScrollInProgress || isDragging) {
            showDateBubble = true
        } else {
            delay(2_000L)
            showDateBubble = false
            draggedDate = null
        }
    }

    fun scrollToFraction(fraction: Float) {
        val mediaIndex = (fraction.coerceIn(0f, 1f) * media.lastIndex.toFloat())
            .roundToInt()
            .coerceIn(0, media.lastIndex)
        draggedDate = media[mediaIndex].displayMonthYear()
        scope.launch {
            // The camera tile is the first item in the grid.
            gridState.scrollToItem(mediaIndex + 1)
        }
    }

    BoxWithConstraints(
        modifier = modifier
            .width(60.dp)
            .fillMaxHeight(),
    ) {
        val thumbOffset = (maxHeight - 56.dp).coerceAtLeast(0.dp) * scrollProgress
        val currentThumbOffset = rememberUpdatedState(thumbOffset)
        val density = LocalDensity.current

        Box(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(media) {
                    var draggingThumb = false
                    detectDragGestures(
                        onDragStart = { offset ->
                            val thumbCenter = with(density) { currentThumbOffset.value.toPx() + 28.dp.toPx() }
                            draggingThumb = abs(offset.y - thumbCenter) <= with(density) { 36.dp.toPx() }
                            if (draggingThumb) {
                                onDraggingChanged(true)
                                scrollToFraction(offset.y / size.height.toFloat())
                            }
                        },
                        onDrag = { change, _ ->
                            if (draggingThumb) {
                                change.consume()
                                scrollToFraction(change.position.y / size.height.toFloat())
                            }
                        },
                        onDragEnd = {
                            if (draggingThumb) onDraggingChanged(false)
                            draggingThumb = false
                        },
                        onDragCancel = {
                            if (draggingThumb) onDraggingChanged(false)
                            draggingThumb = false
                        },
                    )
                },
        )

        Box(
            modifier = Modifier
                .align(Alignment.CenterEnd)
                .padding(end = 3.dp)
                .width(4.dp)
                .fillMaxHeight()
                .clip(CircleShape)
                .background(Color.White.copy(alpha = 0.16f)),
        )

        AnimatedVisibility(
            visible = showDateBubble || isDragging,
            enter = fadeIn(tween(120)) + scaleIn(initialScale = 0.94f, animationSpec = tween(150)),
            exit = fadeOut(tween(160)) + scaleOut(targetScale = 0.96f, animationSpec = tween(150)),
            modifier = Modifier
                .align(Alignment.TopStart)
                .offset(x = (-94).dp, y = thumbOffset + 4.dp),
        ) {
            Box(
                modifier = Modifier
                    .width(88.dp)
                    .height(48.dp)
                    .clip(RoundedCornerShape(15.dp))
                    .background(Color(0xD92A2D35))
                    .border(1.dp, Color.White.copy(alpha = 0.18f), RoundedCornerShape(15.dp)),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = currentDate,
                    color = Color.White,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                    maxLines = 2,
                )
            }
        }

        Box(
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(end = 0.dp)
                .offset(y = thumbOffset)
                .size(56.dp)
                .clip(CircleShape)
                .background(Color(0xD92A2D35))
                .border(1.dp, Color.White.copy(alpha = 0.24f), CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy((-7).dp),
            ) {
                Text(
                    text = "⌃",
                    color = Color.White.copy(alpha = 0.94f),
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Medium,
                )
                Text(
                    text = "⌄",
                    color = Color.White.copy(alpha = 0.94f),
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Medium,
                )
            }
        }
    }
}

@Composable
private fun PickerEmptyState(
    title: String,
    message: String,
    modifier: Modifier = Modifier,
    action: String? = null,
    onAction: (() -> Unit)? = null,
) {
    Column(
        modifier = modifier.fillMaxWidth().padding(horizontal = 28.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Text(title, style = MaterialTheme.typography.titleMedium, color = Color.White, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.height(8.dp))
        Text(
            text = message,
            style = MaterialTheme.typography.bodyMedium,
            color = Color.White.copy(alpha = 0.62f),
            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
        )
        if (action != null && onAction != null) {
            Spacer(Modifier.height(14.dp))
            Button(onClick = onAction) { Text(action) }
        }
    }
}

@Composable
private fun CameraPreviewTile(
    hasCameraPermission: Boolean,
    previewActive: Boolean,
    onBoundsChanged: (Rect) -> Unit,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val previewView = remember(context) {
        PreviewView(context).apply {
            implementationMode = PreviewView.ImplementationMode.COMPATIBLE
            scaleType = PreviewView.ScaleType.FILL_CENTER
        }
    }
    val mainExecutor = remember(context) { ContextCompat.getMainExecutor(context) }

    if (hasCameraPermission && previewActive && !androidx.compose.ui.platform.LocalInspectionMode.current) {
        DisposableEffect(lifecycleOwner, previewView, previewActive) {
            var active = true
            var provider: ProcessCameraProvider? = null
            var previewUseCase: Preview? = null
            val future = ProcessCameraProvider.getInstance(context)
            future.addListener(
                {
                    if (active) {
                        runCatching {
                            val cameraProvider = future.get()
                            val preview = Preview.Builder().build().also {
                                it.setSurfaceProvider(previewView.surfaceProvider)
                            }
                            cameraProvider.bindToLifecycle(
                                lifecycleOwner,
                                CameraSelector.DEFAULT_BACK_CAMERA,
                                preview,
                            )
                            provider = cameraProvider
                            previewUseCase = preview
                        }
                    }
                },
                mainExecutor,
            )
            onDispose {
                active = false
                previewUseCase?.let { useCase -> runCatching { provider?.unbind(useCase) } }
            }
        }
    }

    Box(
        modifier = modifier
            .onGloballyPositioned { onBoundsChanged(it.boundsInWindow()) }
            .clip(RoundedCornerShape(4.dp))
            .background(Color(0xFF272930))
            .clickable(onClick = onClick),
    ) {
        if (hasCameraPermission && previewActive && !androidx.compose.ui.platform.LocalInspectionMode.current) {
            AndroidView(
                factory = { previewView },
                modifier = Modifier.fillMaxSize(),
                update = { it.scaleType = PreviewView.ScaleType.FILL_CENTER },
            )
        } else {
            Icon(
                painter = painterResource(R.drawable.ic_camera),
                contentDescription = null,
                tint = Color.White.copy(alpha = 0.9f),
                modifier = Modifier.align(Alignment.Center).size(34.dp),
            )
        }
        Box(
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(9.dp)
                .size(32.dp)
                .clip(CircleShape)
                .background(Color.Black.copy(alpha = 0.48f)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                painter = painterResource(R.drawable.ic_camera),
                contentDescription = "Open camera",
                tint = Color.White,
                modifier = Modifier.size(20.dp),
            )
        }
    }
}

@Composable
private fun MediaGridTile(
    item: PickerMedia,
    selected: Boolean,
    selectedOrder: Int,
    onBoundsChanged: (Long, Rect?) -> Unit,
    onPreview: (Rect) -> Unit,
    onToggleSelection: () -> Unit,
) {
    var tileBounds by remember(item.id) { mutableStateOf(Rect.Zero) }
    DisposableEffect(item.id) {
        onDispose { onBoundsChanged(item.id, null) }
    }
    val scale by animateFloatAsState(
        targetValue = if (selected) 0.94f else 1f,
        animationSpec = tween(150),
        label = "picker-selection-scale",
    )
    val overlay by animateColorAsState(
        targetValue = if (selected) Color.Black.copy(alpha = 0.28f) else Color.Transparent,
        animationSpec = tween(150),
        label = "picker-selection-overlay",
    )
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .aspectRatio(1f)
            .onGloballyPositioned {
                tileBounds = it.boundsInWindow()
                onBoundsChanged(item.id, tileBounds)
            }
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clip(RoundedCornerShape(3.dp))
            .background(Color(0xFF191A1E))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
            ) {
                onPreview(tileBounds)
            },
    ) {
        if (item.isVideo) {
            VideoThumbnailImage(item = item, modifier = Modifier.fillMaxSize())
        } else {
            AsyncImage(
                model = item.uri,
                contentDescription = item.name,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        }
        Box(Modifier.fillMaxSize().background(overlay))
        if (item.isVideo) {
            Row(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(6.dp)
                    .clip(RoundedCornerShape(4.dp))
                    .background(Color.Black.copy(alpha = 0.60f))
                    .padding(horizontal = 5.dp, vertical = 3.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                Text("▶", color = Color.White, fontSize = 9.sp)
                Text(
                    formatDuration(item.durationMs),
                    color = Color.White,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.SemiBold,
                )
            }
        }
        Box(
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(6.dp)
                .size(26.dp)
                .clip(CircleShape)
                .background(if (selected) Color(0xFF3390EC) else Color.Black.copy(alpha = 0.30f))
                .then(
                    if (selected) Modifier
                    else Modifier.border(1.5.dp, Color.White.copy(alpha = 0.92f), CircleShape),
                )
                .clickable(onClick = onToggleSelection),
            contentAlignment = Alignment.Center,
        ) {
            if (selected) {
                Text(
                    selectedOrder.toString(),
                    color = Color.White,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                )
            }
        }
    }
}

@Composable
private fun MediaPreviewOverlay(
    media: List<PickerMedia>,
    initialMediaId: Long,
    sourceBounds: Rect?,
    selectedUris: List<Uri>,
    tileBounds: Map<Long, Rect>,
    backRequest: Int,
    onToggleSelection: (PickerMedia) -> Unit,
    onImport: (List<Uri>) -> Unit,
    onDismiss: () -> Unit,
) {
    if (media.isEmpty()) return
    val initialIndex = media.indexOfFirst { it.id == initialMediaId }.coerceAtLeast(0)
    val pagerState = rememberPagerState(
        initialPage = initialIndex.coerceIn(media.indices),
        pageCount = { media.size },
    )
    val progress = remember { Animatable(0f) }
    val dragOffset = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()
    var rootBounds by remember { mutableStateOf(Rect.Zero) }
    var dismissing by remember { mutableStateOf(false) }
    var handledBackRequest by remember { mutableStateOf(backRequest) }
    val density = LocalDensity.current
    val current = media.getOrNull(pagerState.currentPage) ?: media.first()
    val selected = selectedUris.contains(current.uri)
    val selectedOrder = selectedUris.indexOf(current.uri) + 1
    val activeSourceBounds = tileBounds[current.id] ?: sourceBounds

    LaunchedEffect(rootBounds) {
        if (!rootBounds.isEmpty && progress.value == 0f && !dismissing) {
            progress.animateTo(
                1f,
                animationSpec = tween(durationMillis = 270, easing = FastOutSlowInEasing),
            )
        }
    }

    fun closeAnimated() {
        if (dismissing) return
        dismissing = true
        scope.launch {
            progress.animateTo(
                0f,
                animationSpec = tween(durationMillis = 210, easing = FastOutSlowInEasing),
            )
            onDismiss()
        }
    }

    LaunchedEffect(backRequest) {
        if (backRequest != handledBackRequest) {
            handledBackRequest = backRequest
            closeAnimated()
        }
    }

    Dialog(
        onDismissRequest = { closeAnimated() },
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            dismissOnBackPress = true,
            dismissOnClickOutside = false,
            decorFitsSystemWindows = false,
        ),
    ) {
        val p = progress.value
        val safeSource = activeSourceBounds ?: Rect(
            left = rootBounds.center.x - 1f,
            top = rootBounds.center.y - 1f,
            right = rootBounds.center.x + 1f,
            bottom = rootBounds.center.y + 1f,
        )
        val startLeft = (safeSource.left - rootBounds.left).coerceIn(0f, rootBounds.width)
        val startTop = (safeSource.top - rootBounds.top).coerceIn(0f, rootBounds.height)
        val startWidth = safeSource.width.coerceAtLeast(1f).coerceAtMost(rootBounds.width.coerceAtLeast(1f))
        val startHeight = safeSource.height.coerceAtLeast(1f).coerceAtMost(rootBounds.height.coerceAtLeast(1f))
        val widthPx = startWidth + (rootBounds.width - startWidth) * p
        val heightPx = startHeight + (rootBounds.height - startHeight) * p
        val leftPx = startLeft * (1f - p)
        val topPx = startTop * (1f - p)
        val corner = (10f * (1f - p)).dp
        val scrimAlpha = p * 0.96f

        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = scrimAlpha))
                .onGloballyPositioned { rootBounds = it.boundsInWindow() }
                .pointerInput(rootBounds.height) {
                    detectVerticalDragGestures(
                        onDragStart = { scope.launch { dragOffset.snapTo(0f) } },
                        onVerticalDrag = { change, dragAmount ->
                            change.consume()
                            scope.launch {
                                dragOffset.snapTo((dragOffset.value + dragAmount).coerceAtLeast(0f))
                            }
                        },
                        onDragEnd = {
                            if (dragOffset.value > rootBounds.height * 0.12f) {
                                closeAnimated()
                            } else {
                                scope.launch { dragOffset.animateTo(0f, tween(180)) }
                            }
                        },
                        onDragCancel = { scope.launch { dragOffset.animateTo(0f, tween(180)) } },
                    )
                }
                .graphicsLayer {
                    translationY = dragOffset.value
                    val scale = 1f - (dragOffset.value / rootBounds.height.coerceAtLeast(1f)) * 0.12f
                    scaleX = scale
                    scaleY = scale
                },
        ) {
            Box(
                modifier = Modifier
                    .offset { IntOffset(leftPx.roundToInt(), topPx.roundToInt()) }
                    .width(with(density) { widthPx.toDp() })
                    .height(with(density) { heightPx.toDp() })
                    .clip(RoundedCornerShape(corner))
                    .background(Color.Black),
            ) {
                AsyncImage(
                    model = current.uri,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize().graphicsLayer { alpha = 1f - p },
                )
                Column(Modifier.fillMaxSize()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(58.dp)
                            .background(Color.Black.copy(alpha = 0.28f))
                            .graphicsLayer { alpha = p },
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            "‹",
                            color = Color.White,
                            fontSize = 34.sp,
                            modifier = Modifier
                                .clickable(onClick = { closeAnimated() })
                                .padding(horizontal = 17.dp, vertical = 4.dp),
                        )
                        Column(Modifier.weight(1f)) {
                            Text(
                                current.displayDate(),
                                color = Color.White,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 14.sp,
                            )
                            Text(
                                (pagerState.currentPage + 1).toString() + " / " + media.size.toString(),
                                color = Color.White.copy(alpha = 0.66f),
                                fontSize = 11.sp,
                            )
                        }
                        Box(
                            modifier = Modifier
                                .padding(end = 16.dp)
                                .size(30.dp)
                                .clip(CircleShape)
                                .background(if (selected) Color(0xFF3390EC) else Color.Black.copy(alpha = 0.32f))
                                .then(if (selected) Modifier else Modifier.border(1.5.dp, Color.White, CircleShape))
                                .clickable { onToggleSelection(current) },
                            contentAlignment = Alignment.Center,
                        ) {
                            if (selected) {
                                Text(
                                    selectedOrder.toString(),
                                    color = Color.White,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Bold,
                                )
                            }
                        }
                    }

                    HorizontalPager(
                        state = pagerState,
                        modifier = Modifier.weight(1f).fillMaxWidth(),
                        key = { page -> media[page].id },
                    ) { page ->
                        PreviewMediaPage(
                            item = media[page],
                            isActive = page == pagerState.currentPage,
                        )
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(72.dp)
                            .background(Color.Black.copy(alpha = 0.55f))
                            .padding(horizontal = 18.dp, vertical = 10.dp)
                            .graphicsLayer { alpha = p },
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            current.name,
                            modifier = Modifier.weight(1f),
                            color = Color.White.copy(alpha = 0.78f),
                            fontSize = 12.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        AnimatedVisibility(
                            visible = selectedUris.isNotEmpty(),
                            enter = fadeIn(tween(120)) + scaleIn(initialScale = 0.94f),
                            exit = fadeOut(tween(100)) + scaleOut(targetScale = 0.94f),
                        ) {
                            Button(
                                onClick = { onImport(selectedUris) },
                                modifier = Modifier.height(44.dp),
                            ) {
                                Text("Import " + selectedUris.size.toString())
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun VideoThumbnailImage(
    item: PickerMedia,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val bitmap by produceState<Bitmap?>(initialValue = null, item.uri) {
        value = withContext(Dispatchers.IO) {
            var thumbnail: Bitmap? = null
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                try {
                    thumbnail = context.contentResolver.loadThumbnail(
                        item.uri,
                        Size(640, 640),
                        CancellationSignal(),
                    )
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    // Fall through to a decoded frame if the media provider has no cached thumbnail.
                }
            } else {
                try {
                    thumbnail = MediaStore.Video.Thumbnails.getThumbnail(
                        context.contentResolver,
                        item.id,
                        MediaStore.Video.Thumbnails.MINI_KIND,
                        null,
                    )
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    // Use MediaMetadataRetriever below on providers without thumbnail rows.
                }
            }

            if (thumbnail == null) {
                val retriever = MediaMetadataRetriever()
                try {
                    retriever.setDataSource(context, item.uri)
                    thumbnail = retriever.getFrameAtTime(
                        1_000_000L,
                        MediaMetadataRetriever.OPTION_CLOSEST_SYNC,
                    )
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    thumbnail = null
                } finally {
                    runCatching { retriever.release() }
                }
            }
            thumbnail
        }
    }

    if (bitmap != null) {
        Image(
            bitmap = bitmap!!.asImageBitmap(),
            contentDescription = item.name,
            contentScale = ContentScale.Crop,
            modifier = modifier,
        )
    } else {
        Box(
            modifier = modifier.background(Color(0xFF25272D)),
            contentAlignment = Alignment.Center,
        ) {
            Text("▶", color = Color.White.copy(alpha = 0.9f), fontSize = 20.sp)
        }
    }
}

@Composable
private fun PreviewMediaPage(item: PickerMedia, isActive: Boolean) {
    val context = LocalContext.current
    if (item.isVideo) {
        val player = remember(item.uri) {
            ExoPlayer.Builder(context).build().apply {
                setMediaItem(MediaItem.fromUri(item.uri))
                prepare()
                playWhenReady = false
            }
        }
        LaunchedEffect(player, isActive) {
            player.playWhenReady = isActive
        }
        DisposableEffect(player) {
            onDispose { player.release() }
        }
        AndroidView(
            factory = { viewContext ->
                PlayerView(viewContext).apply {
                    useController = true
                    resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT
                    this.player = player
                }
            },
            modifier = Modifier.fillMaxSize().background(Color.Black),
            update = { view ->
                if (view.player !== player) view.player = player
            },
        )
    } else {
        AsyncImage(
            model = item.uri,
            contentDescription = item.name,
            contentScale = ContentScale.Fit,
            modifier = Modifier.fillMaxSize().background(Color.Black),
        )
    }
}

private val CameraMorphEasing = CubicBezierEasing(0.25f, 0.1f, 0.25f, 1f)

@Composable
private fun CameraCaptureOverlay(
    sourceBounds: Rect?,
    onDismiss: () -> Unit,
    onCaptured: (Uri) -> Unit,
) {
    val scope = rememberCoroutineScope()
    val progress = remember { Animatable(0f) }
    val density = LocalDensity.current
    var rootBounds by remember { mutableStateOf(Rect.Zero) }
    var closing by remember { mutableStateOf(false) }

    fun closeAnimated(afterClose: (() -> Unit)? = null) {
        if (closing) return
        closing = true
        scope.launch {
            progress.animateTo(
                0f,
                animationSpec = tween(220, easing = CameraMorphEasing),
            )
            afterClose?.invoke()
            onDismiss()
        }
    }

    LaunchedEffect(rootBounds) {
        if (!rootBounds.isEmpty && progress.value == 0f && !closing) {
            progress.animateTo(
                1f,
                animationSpec = tween(350, easing = CameraMorphEasing),
            )
        }
    }

    BackHandler(enabled = true) { closeAnimated() }

    Dialog(
        onDismissRequest = { closeAnimated() },
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            dismissOnBackPress = true,
            dismissOnClickOutside = false,
            decorFitsSystemWindows = false,
        ),
    ) {
        val p = progress.value
        val source = sourceBounds ?: Rect(
            left = rootBounds.center.x - 1f,
            top = rootBounds.center.y - 1f,
            right = rootBounds.center.x + 1f,
            bottom = rootBounds.center.y + 1f,
        )
        val startLeft = (source.left - rootBounds.left).coerceIn(0f, rootBounds.width)
        val startTop = (source.top - rootBounds.top).coerceIn(0f, rootBounds.height)
        val startWidth = source.width.coerceAtLeast(1f).coerceAtMost(rootBounds.width.coerceAtLeast(1f))
        val startHeight = source.height.coerceAtLeast(1f).coerceAtMost(rootBounds.height.coerceAtLeast(1f))
        val widthPx = startWidth + (rootBounds.width - startWidth) * p
        val heightPx = startHeight + (rootBounds.height - startHeight) * p
        val leftPx = startLeft * (1f - p)
        val topPx = startTop * (1f - p)
        val corner = (10f * (1f - p)).dp

        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = p))
                .onGloballyPositioned { rootBounds = it.boundsInWindow() },
        ) {
            Box(
                modifier = Modifier
                    .offset { IntOffset(leftPx.roundToInt(), topPx.roundToInt()) }
                    .width(with(density) { widthPx.toDp() })
                    .height(with(density) { heightPx.toDp() })
                    .clip(RoundedCornerShape(corner))
                    .background(Color.Black),
            ) {
                CameraCapturePanel(
                    modifier = Modifier.fillMaxSize(),
                    onClose = { closeAnimated() },
                    onCaptured = { uri ->
                        closeAnimated { onCaptured(uri) }
                    },
                )
            }
        }
    }
}

@Composable
private fun CameraCapturePanel(
    modifier: Modifier = Modifier,
    onClose: () -> Unit,
    onCaptured: (Uri) -> Unit,
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val mainExecutor = remember(context) { ContextCompat.getMainExecutor(context) }
    val previewView = remember(context) {
        PreviewView(context).apply {
            implementationMode = PreviewView.ImplementationMode.COMPATIBLE
            scaleType = PreviewView.ScaleType.FILL_CENTER
        }
    }

    var provider by remember { mutableStateOf<ProcessCameraProvider?>(null) }
    var imageCapture by remember { mutableStateOf<ImageCapture?>(null) }
    var isCapturing by remember { mutableStateOf(false) }
    var cameraError by remember { mutableStateOf<String?>(null) }
    var boundUseCases by remember { mutableStateOf<Pair<Preview, ImageCapture>?>(null) }

    DisposableEffect(context) {
        var active = true
        val future = ProcessCameraProvider.getInstance(context)
        future.addListener(
            {
                if (active) {
                    runCatching { future.get() }
                        .onSuccess { provider = it }
                        .onFailure { cameraError = "Camera couldn't be opened." }
                }
            },
            mainExecutor,
        )
        onDispose {
            active = false
            boundUseCases?.let { uses -> runCatching { provider?.unbind(uses.first, uses.second) } }
        }
    }

    LaunchedEffect(provider, previewView, lifecycleOwner) {
        val cameraProvider = provider ?: return@LaunchedEffect
        val preview = Preview.Builder().build().also { it.setSurfaceProvider(previewView.surfaceProvider) }
        val capture = ImageCapture.Builder()
            .setCaptureMode(ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY)
            .build()
        try {
            cameraProvider.bindToLifecycle(lifecycleOwner, CameraSelector.DEFAULT_BACK_CAMERA, preview, capture)
            boundUseCases = preview to capture
            imageCapture = capture
            cameraError = null
        } catch (_: Exception) {
            cameraError = "Camera couldn't be started."
        }
    }

    Box(modifier = modifier.fillMaxWidth()) {
        AndroidView(factory = { previewView }, modifier = Modifier.fillMaxSize())
        Text(
            text = "×",
            color = Color.White,
            fontSize = 28.sp,
            modifier = Modifier.align(Alignment.TopEnd)
                .padding(
                    top = WindowInsets.statusBars.asPaddingValues().calculateTopPadding() + 14.dp,
                    end = 14.dp,
                )
                .clip(CircleShape).background(Color.Black.copy(alpha = 0.5f))
                .clickable(onClick = onClose).padding(horizontal = 10.dp, vertical = 3.dp),
        )
        Column(
            modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth()
                .padding(bottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding())
                .background(Color.Black.copy(alpha = 0.45f)).padding(18.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            if (cameraError != null) {
                Text(cameraError.orEmpty(), color = Color.White, style = MaterialTheme.typography.bodyMedium)
                Spacer(Modifier.height(8.dp))
            }
            Box(
                modifier = Modifier.size(66.dp).clip(CircleShape)
                    .border(4.dp, Color.White, CircleShape)
                    .background(Color.White.copy(alpha = 0.16f))
                    .clickable(enabled = imageCapture != null && !isCapturing) {
                        val capture = imageCapture ?: return@clickable
                        isCapturing = true
                        val name = "Photok_${System.currentTimeMillis()}.jpg"
                        @Suppress("DEPRECATION")
                        val values = ContentValues().apply {
                            put(MediaStore.MediaColumns.DISPLAY_NAME, name)
                            put(MediaStore.MediaColumns.MIME_TYPE, "image/jpeg")
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                                put(MediaStore.MediaColumns.RELATIVE_PATH, "${Environment.DIRECTORY_PICTURES}/Photok")
                                put(MediaStore.MediaColumns.IS_PENDING, 1)
                            } else {
                                val directory = File(
                                    Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PICTURES),
                                    "Photok",
                                )
                                directory.mkdirs()
                                put(MediaStore.Images.Media.DATA, File(directory, name).absolutePath)
                            }
                        }
                        val options = ImageCapture.OutputFileOptions.Builder(
                            context.contentResolver,
                            MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
                            values,
                        ).build()
                        capture.takePicture(
                            options,
                            mainExecutor,
                            object : ImageCapture.OnImageSavedCallback {
                                override fun onImageSaved(output: ImageCapture.OutputFileResults) {
                                    val uri = output.savedUri
                                    if (uri == null) {
                                        isCapturing = false
                                        cameraError = "The photo couldn't be saved."
                                        return
                                    }
                                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                                        val ready = ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }
                                        runCatching { context.contentResolver.update(uri, ready, null, null) }
                                    }
                                    isCapturing = false
                                    onCaptured(uri)
                                }

                                override fun onError(exception: ImageCaptureException) {
                                    isCapturing = false
                                    cameraError = "Photo capture failed. Try again."
                                }
                            },
                        )
                    },
                contentAlignment = Alignment.Center,
            ) {
                if (isCapturing) {
                    CircularProgressIndicator(Modifier.size(32.dp), color = Color.White, strokeWidth = 3.dp)
                } else {
                    Box(Modifier.size(48.dp).clip(CircleShape).background(Color.White))
                }
            }
            Spacer(Modifier.height(6.dp))
            Text("Capture photo", color = Color.White, style = MaterialTheme.typography.labelMedium)
        }
    }
}
