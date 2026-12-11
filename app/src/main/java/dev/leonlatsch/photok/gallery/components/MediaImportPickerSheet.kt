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
import android.content.ContentResolver
import android.content.ContentValues
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.database.ContentObserver
import android.net.Uri
import android.os.Build
import android.os.CancellationSignal
import android.os.Bundle
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import android.util.LruCache
import android.util.Size
import android.view.ViewGroup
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
import androidx.compose.animation.core.spring
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.unit.Velocity
import androidx.compose.runtime.mutableFloatStateOf
import kotlinx.coroutines.Job
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.scrollBy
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
import androidx.compose.foundation.layout.widthIn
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
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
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
import androidx.compose.ui.input.pointer.PointerEventPass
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
import kotlin.math.roundToInt
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.isActive
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import timber.log.Timber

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

private data class PickerAlbum(
    val id: String?,
    val name: String,
    val mediaCount: Int,
)

private enum class PickerMediaFilter(val label: String) {
    ALL_FILES("All files"),
    PHOTOS("Photos"),
    VIDEOS("Videos"),
}

private object DeviceMediaThumbnailCache {
    private val cachedKeys = mutableStateMapOf<String, Unit>()
    private val thumbnails = object : LruCache<String, Bitmap>(4 * 1024) {
        override fun sizeOf(key: String, value: Bitmap): Int =
            (value.byteCount / 1024).coerceAtLeast(1)

        override fun entryRemoved(
            evicted: Boolean,
            key: String,
            oldValue: Bitmap,
            newValue: Bitmap?,
        ) {
            if (evicted && newValue == null) cachedKeys.remove(key)
        }
    }

    @Volatile
    var latestSetWarmed = false
        private set

    fun get(uri: Uri): Bitmap? {
        val key = uri.toString()
        if (cachedKeys[key] == null) return null
        return thumbnails.get(key)?.takeUnless { it.isRecycled }
    }

    fun put(uri: Uri, bitmap: Bitmap) {
        if (bitmap.isRecycled) return
        val key = uri.toString()
        thumbnails.put(key, bitmap)
        if (thumbnails.get(key) === bitmap) {
            cachedKeys[key] = Unit
        } else {
            cachedKeys.remove(key)
        }
    }

    fun markLatestSetWarmed() {
        latestSetWarmed = true
    }

    fun clear() {
        thumbnails.evictAll()
        cachedKeys.clear()
        latestSetWarmed = false
    }
}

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
        DeviceMediaThumbnailCache.clear()
    }

    suspend fun loadLatest(context: Context, limit: Int): List<PickerMedia> =
        withContext(Dispatchers.IO) {
            cachedItems?.take(limit) ?: queryMedia(context, limit = limit)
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
        limit: Int? = null,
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
        val cursor = if (limit == null) {
            resolver.query(collection, projection, selection, args, order)
        } else {
            val queryArguments = Bundle().apply {
                putString(ContentResolver.QUERY_ARG_SQL_SELECTION, selection)
                putStringArray(ContentResolver.QUERY_ARG_SQL_SELECTION_ARGS, args)
                putString(ContentResolver.QUERY_ARG_SQL_SORT_ORDER, order)
                putInt(ContentResolver.QUERY_ARG_LIMIT, limit.coerceAtLeast(1))
            }
            resolver.query(collection, projection, queryArguments, null)
        }
        cursor?.use { cursor ->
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

private suspend fun loadDeviceMediaThumbnail(context: Context, item: PickerMedia): Bitmap? =
    withContext(Dispatchers.IO) {
        var thumbnail: Bitmap? = null
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                thumbnail = context.contentResolver.loadThumbnail(
                    item.uri,
                    Size(320, 320),
                    CancellationSignal(),
                )
            } else if (item.isVideo) {
                thumbnail = MediaStore.Video.Thumbnails.getThumbnail(
                    context.contentResolver,
                    item.id,
                    MediaStore.Video.Thumbnails.MINI_KIND,
                    null,
                )
            } else {
                thumbnail = MediaStore.Images.Thumbnails.getThumbnail(
                    context.contentResolver,
                    item.id,
                    MediaStore.Images.Thumbnails.MINI_KIND,
                    null,
                )
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            // Fall back to a decoded video frame when the media provider has no thumbnail.
        }

        if (thumbnail == null && item.isVideo) {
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

private val mediaPickerPrefetchMutex = Mutex()

suspend fun prefetchLatestMediaPickerThumbnails(context: Context) {
    if (!context.hasPhotokMediaAccess()) return

    mediaPickerPrefetchMutex.withLock {
        if (DeviceMediaThumbnailCache.latestSetWarmed) return@withLock

        val latestItems = try {
            DeviceMediaRepository.loadLatest(context, limit = 8)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            Timber.w(failure, "Unable to query the latest device media for thumbnail warm-up")
            return@withLock
        }

        var allThumbnailsHandled = true
        for (item in latestItems) {
            currentCoroutineContext().ensureActive()
            if (DeviceMediaThumbnailCache.get(item.uri) != null) continue

            try {
                val thumbnail = loadDeviceMediaThumbnail(context, item)
                if (thumbnail != null) {
                    DeviceMediaThumbnailCache.put(item.uri, thumbnail)
                } else {
                    allThumbnailsHandled = false
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                allThumbnailsHandled = false
                Timber.w(failure, "Unable to warm device media thumbnail for ${item.uri}")
            }
        }

        if (allThumbnailsHandled) {
            DeviceMediaThumbnailCache.markLatestSetWarmed()
        }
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
    var mediaFilter by remember { mutableStateOf(PickerMediaFilter.ALL_FILES) }
    var albumMenuExpanded by remember { mutableStateOf(false) }
    var showCamera by remember { mutableStateOf(false) }
    var cameraSessionRequested by remember { mutableStateOf(false) }

    // CameraX's Android View is expensive to construct. Defer it until the camera tile is actually opened.
    val cameraPreviewView = remember(context, cameraSessionRequested) {
        if (!cameraSessionRequested) {
            null
        } else {
            PreviewView(context).apply {
                implementationMode = PreviewView.ImplementationMode.COMPATIBLE
                scaleType = PreviewView.ScaleType.FILL_CENTER
            }
        }
    }
    val cameraMainExecutor = remember(context) { ContextCompat.getMainExecutor(context) }
    var cameraProvider by remember { mutableStateOf<ProcessCameraProvider?>(null) }
    var cameraImageCapture by remember { mutableStateOf<ImageCapture?>(null) }
    var cameraError by remember { mutableStateOf<String?>(null) }

    // One persistent CameraX session is shared by the tile and expanded capture view.
    DisposableEffect(context, lifecycleOwner, hasCameraAccess, cameraSessionRequested, cameraPreviewView) {
        val previewView = cameraPreviewView
        if (!hasCameraAccess || !cameraSessionRequested || previewView == null) {
            onDispose { }
        } else {
            var active = true
            var boundProvider: ProcessCameraProvider? = null
            var boundPreview: Preview? = null
            var boundCapture: ImageCapture? = null
            runCatching { ProcessCameraProvider.getInstance(context) }
                .onSuccess { future ->
                    future.addListener({
                        if (active) {
                            runCatching {
                                val provider = future.get()
                                val preview = Preview.Builder().build().also {
                                    it.setSurfaceProvider(previewView.surfaceProvider)
                                }
                                val capture = ImageCapture.Builder()
                                    .setCaptureMode(ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY)
                                    .build()
                                provider.bindToLifecycle(lifecycleOwner, CameraSelector.DEFAULT_BACK_CAMERA, preview, capture)
                                boundProvider = provider
                                boundPreview = preview
                                boundCapture = capture
                                cameraProvider = provider
                                cameraImageCapture = capture
                                cameraError = null
                            }.onFailure {
                                cameraImageCapture = null
                                cameraError = "Camera couldn't be started."
                            }
                        }
                    }, cameraMainExecutor)
                }
                .onFailure { cameraError = "Camera couldn't be opened." }
            onDispose {
                active = false
                val provider = boundProvider
                val preview = boundPreview
                val capture = boundCapture
                if (provider != null && preview != null && capture != null) runCatching { provider.unbind(preview, capture) }
                if (cameraProvider === provider) cameraProvider = null
                cameraImageCapture = null
            }
        }
    }
    var cameraTileBounds by remember { mutableStateOf<Rect?>(null) }
    var cameraSourceBounds by remember { mutableStateOf<Rect?>(null) }
    var previewMediaId by remember { mutableStateOf<Long?>(null) }
    var previewSourceBounds by remember { mutableStateOf<Rect?>(null) }
    var previewBackRequest by remember { mutableStateOf(0) }
    var gridBounds by remember { mutableStateOf(Rect.Zero) }
    var dragSelectTarget by remember { mutableStateOf(true) }
    var dragSelectionAnchorId by remember { mutableStateOf<Long?>(null) }
    var dragSelectionBaseline by remember { mutableStateOf<List<Uri>>(emptyList()) }
    var lastDraggedMediaId by remember { mutableStateOf<Long?>(null) }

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
            cameraSessionRequested = true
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
                    if (mediaItems.isEmpty()) {
                        mediaItems = DeviceMediaRepository.loadLatest(context, limit = 48)
                        kotlinx.coroutines.yield()
                        // Let the sheet finish its entrance and render the recent items
                        // before starting the more expensive complete MediaStore scan.
                        delay(280L)
                    }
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
                Timber.e(lastFailure, "MediaStore failed after automatic retries")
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

    val albums by produceState(
        initialValue = listOf(PickerAlbum(id = null, name = "All media", mediaCount = mediaItems.size)),
        mediaItems,
    ) {
        value = withContext(Dispatchers.Default) {
            val bucketAlbums = mediaItems
                .filter { !it.bucketId.isNullOrBlank() && !it.bucketName.isNullOrBlank() }
                .groupBy { it.bucketId!! }
                .map { (id, items) ->
                    PickerAlbum(
                        id = id,
                        name = items.first().bucketName!!.trim(),
                        mediaCount = items.size,
                    )
                }
                .sortedWith(
                    compareByDescending<PickerAlbum> { it.mediaCount }
                        .thenBy { it.name.lowercase(Locale.ROOT) },
                )
            listOf(PickerAlbum(id = null, name = "All media", mediaCount = mediaItems.size)) + bucketAlbums
        }
    }
    val visibleMedia by produceState(
        initialValue = emptyList<PickerMedia>(),
        mediaItems,
        selectedAlbumId,
        mediaFilter,
    ) {
        value = withContext(Dispatchers.Default) {
            mediaItems.filter { item ->
                val inAlbum = selectedAlbumId == null || item.bucketId == selectedAlbumId
                val inType = when (mediaFilter) {
                    PickerMediaFilter.ALL_FILES -> true
                    PickerMediaFilter.PHOTOS -> !item.isVideo
                    PickerMediaFilter.VIDEOS -> item.isVideo
                }
                inAlbum && inType
            }
        }
    }

    LaunchedEffect(selectedAlbumId, mediaFilter) {
        gridState.scrollToItem(0)
    }

    fun toggleSelection(item: PickerMedia) {
        if (selectedUris.contains(item.uri)) selectedUris.remove(item.uri)
        else selectedUris.add(item.uri)
    }

    fun applyRangeSelection(mediaId: Long) {
        val anchorIndex = visibleMedia.indexOfFirst { it.id == dragSelectionAnchorId }
        val targetIndex = visibleMedia.indexOfFirst { it.id == mediaId }
        if (anchorIndex < 0 || targetIndex < 0) return

        val range = visibleMedia.subList(
            minOf(anchorIndex, targetIndex),
            maxOf(anchorIndex, targetIndex) + 1,
        ).map { it.uri }
        val next = LinkedHashSet(dragSelectionBaseline)
        if (dragSelectTarget) next.addAll(range) else next.removeAll(range.toSet())
        selectedUris.clear()
        selectedUris.addAll(next)
    }

    val density = LocalDensity.current

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .clipToBounds(),
    ) {
        val containerHeightPx = with(LocalDensity.current) { maxHeight.toPx() }
        val partialOffsetPx = containerHeightPx * 0.35f
        val sheetOffset = remember(containerHeightPx) { Animatable(containerHeightPx) }
        val liveOffset = remember(containerHeightPx) { mutableFloatStateOf(containerHeightPx) }
        val settleJob = remember { mutableStateOf<Job?>(null) }
        val dismissing = remember { mutableStateOf(false) }

        fun cancelSettle() {
            settleJob.value?.cancel()
            settleJob.value = null
        }

        fun settleSheet(target: Float, onFinished: (() -> Unit)? = null) {
            cancelSettle()
            settleJob.value = scope.launch {
                sheetOffset.snapTo(liveOffset.floatValue)
                sheetOffset.animateTo(
                    targetValue = target.coerceIn(0f, containerHeightPx),
                    animationSpec = spring(dampingRatio = 0.84f, stiffness = 540f),
                ) {
                    liveOffset.floatValue = value
                }
                onFinished?.invoke()
            }
        }

        fun dismissPicker(afterDismiss: () -> Unit = onDismissRequest) {
            if (dismissing.value) return
            dismissing.value = true
            settleSheet(containerHeightPx) {
                afterDismiss()
            }
        }

        LaunchedEffect(containerHeightPx) {
            if (containerHeightPx > 0f) {
                liveOffset.floatValue = containerHeightPx
                sheetOffset.snapTo(containerHeightPx)
                sheetOffset.animateTo(
                    targetValue = partialOffsetPx,
                    animationSpec = spring(dampingRatio = 0.84f, stiffness = 540f),
                ) {
                    liveOffset.floatValue = value
                }
            }
        }

        val sheetScrollConnection = remember(containerHeightPx, partialOffsetPx) {
            object : NestedScrollConnection {
                override fun onPreScroll(
                    available: Offset,
                    source: NestedScrollSource,
                ): Offset {
                    val delta = available.y
                    val current = liveOffset.floatValue
                    if (delta >= 0f || current <= 0f) return Offset.Zero

                    cancelSettle()
                    val consumed = (-delta).coerceAtMost(current)
                    liveOffset.floatValue = (current - consumed).coerceAtLeast(0f)
                    return Offset(0f, -consumed)
                }

                override fun onPostScroll(
                    consumed: Offset,
                    available: Offset,
                    source: NestedScrollSource,
                ): Offset {
                    val delta = available.y
                    val current = liveOffset.floatValue
                    val maxDrag = containerHeightPx * 0.78f
                    if (delta <= 0f || current >= maxDrag) return Offset.Zero

                    cancelSettle()
                    val consumedY = delta.coerceAtMost(maxDrag - current)
                    liveOffset.floatValue = (current + consumedY).coerceAtMost(maxDrag)
                    return Offset(0f, consumedY)
                }

                override suspend fun onPostFling(
                    consumed: Velocity,
                    available: Velocity,
                ): Velocity {
                    val current = liveOffset.floatValue
                    val dismissThreshold = containerHeightPx * 0.72f
                    val target = when {
                        available.y < -850f -> 0f
                        current >= dismissThreshold -> containerHeightPx
                        available.y > 1_300f && current > partialOffsetPx * 1.10f -> containerHeightPx
                        current > partialOffsetPx * 0.85f -> partialOffsetPx
                        current < partialOffsetPx * 0.52f -> 0f
                        else -> partialOffsetPx
                    }
                    cancelSettle()
                    sheetOffset.snapTo(current)
                    sheetOffset.animateTo(
                        targetValue = target,
                        animationSpec = spring(dampingRatio = 0.84f, stiffness = 540f),
                    ) {
                        liveOffset.floatValue = value
                    }
                    if (target >= containerHeightPx * 0.98f) {
                        dismissing.value = true
                        onDismissRequest()
                    }
                    return Velocity.Zero
                }
            }
        }

        Box(Modifier.fillMaxSize()) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    // Keep the gallery visible at its original brightness behind the picker.
                    // This layer remains as a touch barrier, but no longer paints a black scrim.
                    .background(Color.Transparent)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = {},
                    ),
            )

            Column(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .fillMaxHeight()
                    .graphicsLayer { translationY = liveOffset.floatValue }
                    .clip(RoundedCornerShape(topStart = 26.dp, topEnd = 26.dp))
                    .background(Color(0xFF101116))
                    .border(
                        1.dp,
                        Color.White.copy(alpha = 0.075f),
                        RoundedCornerShape(topStart = 26.dp, topEnd = 26.dp),
                    ),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = {},
                        )
                        .nestedScroll(sheetScrollConnection),
                ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(38.dp)
                        .draggable(
                            orientation = androidx.compose.foundation.gestures.Orientation.Vertical,
                            state = rememberDraggableState { delta ->
                                cancelSettle()
                                liveOffset.floatValue =
                                    (liveOffset.floatValue + delta).coerceIn(0f, containerHeightPx * 0.78f)
                            },
                            onDragStopped = { velocity ->
                                val current = liveOffset.floatValue
                                val dismissThreshold = containerHeightPx * 0.72f
                                val target = when {
                                    velocity < -850f -> 0f
                                    current >= dismissThreshold -> containerHeightPx
                                    velocity > 1_300f && current > partialOffsetPx * 1.10f -> containerHeightPx
                                    current > partialOffsetPx * 0.85f -> partialOffsetPx
                                    current < partialOffsetPx * 0.52f -> 0f
                                    else -> partialOffsetPx
                                }
                                if (target >= containerHeightPx * 0.98f) {
                                    dismissPicker()
                                } else {
                                    settleSheet(target)
                                }
                            },
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    Box(
                        Modifier
                            .size(width = 36.dp, height = 4.dp)
                            .clip(CircleShape)
                            .background(Color.White.copy(alpha = 0.34f)),
                    )
                }

                PickerAlbumHeader(
                    albums = albums,
                    selectedAlbumId = selectedAlbumId,
                    onSelectAlbum = { selectedAlbumId = it },
                    onOpenAlbumMenu = { albumMenuExpanded = true },
                    onDismiss = { dismissPicker() },
                )

                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.fillMaxSize(),
                    ) {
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
                                .pointerInput(visibleMedia, gridBounds) {
                                    val edgeScrollScope = CoroutineScope(currentCoroutineContext())
                                    awaitEachGesture {
                                        val down = awaitFirstDown(
                                            requireUnconsumed = false,
                                            pass = PointerEventPass.Initial,
                                        )
                                        var cancelledBeforeLongPress = false
                                        withTimeoutOrNull(viewConfiguration.longPressTimeoutMillis) {
                                            while (true) {
                                                val event = awaitPointerEvent(PointerEventPass.Initial)
                                                val change = event.changes.firstOrNull { it.id == down.id }
                                                if (change == null || !change.pressed ||
                                                    (change.position - down.position).getDistance() > viewConfiguration.touchSlop
                                                ) {
                                                    cancelledBeforeLongPress = true
                                                    break
                                                }
                                            }
                                        }
                                        if (cancelledBeforeLongPress) return@awaitEachGesture

                                        fun hitMediaId(position: Offset): Long? {
                                            val absolute = Offset(
                                                x = gridBounds.left + position.x,
                                                y = gridBounds.top + position.y,
                                            )
                                            return tileBounds.entries.firstOrNull { it.value.contains(absolute) }?.key
                                        }

                                        val anchorId = hitMediaId(down.position) ?: return@awaitEachGesture
                                        val anchor = visibleMedia.firstOrNull { it.id == anchorId }
                                            ?: return@awaitEachGesture
                                        dragSelectionAnchorId = anchorId
                                        dragSelectionBaseline = selectedUris.toList()
                                        dragSelectTarget = anchor.uri !in dragSelectionBaseline
                                        lastDraggedMediaId = anchorId
                                        var dragPosition = down.position
                                        val edgeZonePx = viewConfiguration.touchSlop * 8f
                                        val maxScrollPerFrame = viewConfiguration.touchSlop * 0.75f
                                        val gestureHeight = size.height.toFloat()
                                        val edgeScrollJob = edgeScrollScope.launch {
                                            while (isActive) {
                                                delay(16L)
                                                val y = dragPosition.y
                                                val scrollDelta = when {
                                                    y < edgeZonePx ->
                                                        -maxScrollPerFrame * ((edgeZonePx - y) / edgeZonePx).coerceIn(0f, 1f)
                                                    y > gestureHeight - edgeZonePx ->
                                                        maxScrollPerFrame * ((y - (gestureHeight - edgeZonePx)) / edgeZonePx).coerceIn(0f, 1f)
                                                    else -> 0f
                                                }
                                                if (scrollDelta != 0f) {
                                                    gridState.scrollBy(scrollDelta)
                                                    val hit = hitMediaId(dragPosition)
                                                    if (hit != null && hit != lastDraggedMediaId) {
                                                        lastDraggedMediaId = hit
                                                        applyRangeSelection(hit)
                                                    }
                                                }
                                            }
                                        }
                                        try {
                                            applyRangeSelection(anchorId)
                                            while (true) {
                                                val event = awaitPointerEvent(PointerEventPass.Initial)
                                                val change = event.changes.firstOrNull { it.id == down.id } ?: break
                                                if (!change.pressed) break
                                                dragPosition = change.position
                                                val hit = hitMediaId(dragPosition)
                                                if (hit != null && hit != lastDraggedMediaId) {
                                                    lastDraggedMediaId = hit
                                                    applyRangeSelection(hit)
                                                }
                                                change.consume()
                                            }
                                        } finally {
                                            edgeScrollJob.cancel()
                                        }
                                        dragSelectionAnchorId = null
                                        dragSelectionBaseline = emptyList()
                                        lastDraggedMediaId = null
                                    }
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
                                    bottom = 124.dp,
                                ),
                                horizontalArrangement = Arrangement.spacedBy(2.dp),
                                verticalItemSpacing = 2.dp,
                            ) {
                                item(key = "photok-camera-tile") {
                                    CameraPreviewTile(
                                        hasCameraPermission = hasCameraAccess,
                                        previewActive = cameraSessionRequested && !showCamera,
                                        previewView = cameraPreviewView,
                                        onBoundsChanged = { cameraTileBounds = it },
                                        onClick = {
                                            cameraSourceBounds = cameraTileBounds
                                            if (hasCameraAccess) {
                                                cameraSessionRequested = true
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

                        }
                    }
                }
                    }

                    Column(
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .fillMaxWidth()
                            // The sheet is translated down while partially expanded. Counter that
                            // translation for the fixed footer so filter tabs and the import action
                            // remain attached to the visible bottom edge at the 65% detent.
                            .offset { IntOffset(x = 0, y = -liveOffset.floatValue.roundToInt()) }
                            .navigationBarsPadding()
                            .padding(horizontal = 16.dp)
                            .padding(bottom = 12.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        AnimatedVisibility(
                            visible = selectedUris.isNotEmpty(),
                            enter = fadeIn(tween(150)) + scaleIn(initialScale = 0.94f),
                            exit = fadeOut(tween(120)) + scaleOut(targetScale = 0.94f),
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                modifier = Modifier.padding(bottom = 9.dp),
                            ) {
                                PickerActionButton(
                                    onClick = { selectedUris.clear() },
                                    primary = false,
                                ) {
                                    Text("Clear")
                                }
                                PickerActionButton(
                                    onClick = {
                                        val importSelection = selectedUris.toList()
                                        dismissPicker { onImport(importSelection) }
                                    },
                                    primary = true,
                                ) {
                                    Text(
                                        "Import " + selectedUris.size.toString(),
                                        fontWeight = FontWeight.SemiBold,
                                    )
                                }
                            }
                        }

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .clip(CircleShape)
                                .background(Color(0xFF20232A))
                                .border(1.dp, Color.White.copy(alpha = 0.09f), CircleShape)
                                .padding(4.dp),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            PickerMediaFilter.values().forEach { filter ->
                                PickerMediaFilterPill(
                                    filter = filter,
                                    selected = mediaFilter == filter,
                                    onClick = { mediaFilter = filter },
                                    modifier = Modifier.weight(1f),
                                )
                            }
                        }
                    }
                }
            }
        }
    }
    }

    BackHandler(enabled = open && previewMediaId == null && !showCamera) {
        // The preview has its own BackHandler below and keeps priority while it is open.
        onDismissRequest()
    }

    PickerAlbumsDialog(
        visible = albumMenuExpanded,
        albums = albums,
        selectedAlbumId = selectedAlbumId,
        onSelectAlbum = { selectedAlbumId = it },
        onDismiss = { albumMenuExpanded = false },
    )

    BackHandler(enabled = previewMediaId != null) {
        previewBackRequest++
    }

    if (showCamera) {
        cameraPreviewView?.let { previewView ->
            CameraCaptureOverlay(
                sourceBounds = cameraSourceBounds,
                previewView = previewView,
                imageCapture = cameraImageCapture,
                cameraError = cameraError,
                onCameraError = { cameraError = it },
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
private fun PickerAlbumHeader(
    albums: List<PickerAlbum>,
    selectedAlbumId: String?,
    onSelectAlbum: (String?) -> Unit,
    onOpenAlbumMenu: () -> Unit,
    onDismiss: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(48.dp)
            .padding(start = 12.dp, end = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Box(
            modifier = Modifier
                .size(40.dp)
                .clip(CircleShape)
                .background(Color(0xFF252831))
                .border(1.dp, Color.White.copy(alpha = 0.10f), CircleShape)
                .clickable(onClick = onOpenAlbumMenu),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                painter = painterResource(R.drawable.ic_folder),
                contentDescription = "Browse albums",
                tint = Color.White,
                modifier = Modifier.size(19.dp),
            )
        }

        Box(
            modifier = Modifier
                .weight(1f)
                .height(40.dp),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(40.dp)
                    // Mask the viewport rather than the unbounded scroll content. This keeps
                    // the fade width stable regardless of how many albums are in the row.
                    .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                    .drawWithContent {
                        drawContent()
                        drawRect(
                            brush = Brush.horizontalGradient(
                                colorStops = arrayOf(
                                    0f to Color.Transparent,
                                    0.025f to Color.Transparent,
                                    0.06f to Color.White,
                                    1f to Color.White,
                                ),
                            ),
                            blendMode = BlendMode.DstIn,
                        )
                    }
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(7.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                albums.forEach { album ->
                    PickerAlbumPill(
                        album = album,
                        selected = selectedAlbumId == album.id,
                        onClick = { onSelectAlbum(album.id) },
                    )
                }
            }

            Box(
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .size(width = 46.dp, height = 40.dp)
                    .background(
                        Brush.horizontalGradient(
                            colorStops = arrayOf(
                                0f to Color(0x00101116),
                                0.16f to Color(0xFF101116),
                                1f to Color(0xFF101116),
                            ),
                        ),
                    ),
                contentAlignment = Alignment.CenterEnd,
            ) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(CircleShape)
                        .background(Color(0xFF252831))
                        .border(1.dp, Color.White.copy(alpha = 0.10f), CircleShape)
                        .clickable(onClick = onDismiss),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_close),
                        contentDescription = "Close media picker",
                        tint = Color.White,
                        modifier = Modifier.size(19.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun PickerAlbumPill(
    album: PickerAlbum,
    selected: Boolean,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .height(36.dp)
            .widthIn(min = 72.dp, max = 120.dp)
            .clip(CircleShape)
            .background(
                if (selected) Color(0xFF287BE8) else Color(0xFF252831),
            )
            .border(
                1.dp,
                if (selected) Color(0xFF83B7FF).copy(alpha = 0.55f)
                else Color.White.copy(alpha = 0.085f),
                CircleShape,
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        if (selected) {
            Box(
                modifier = Modifier
                    .size(15.dp)
                    .clip(CircleShape)
                    .background(Color.White),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = "✓",
                    color = Color(0xFF287BE8),
                    fontSize = 10.sp,
                    lineHeight = 10.sp,
                    fontWeight = FontWeight.Bold,
                )
            }
        }

        Box(
            modifier = Modifier
                .weight(1f)
                .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                .drawWithContent {
                    drawContent()
                    drawRect(
                        brush = Brush.horizontalGradient(
                            colorStops = arrayOf(
                                0f to Color.White,
                                0.90f to Color.White,
                                1f to Color.Transparent,
                            ),
                        ),
                        blendMode = BlendMode.DstIn,
                    )
                },
            contentAlignment = Alignment.CenterStart,
        ) {
            Text(
                text = album.name,
                color = Color.White,
                fontSize = 11.sp,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Clip,
            )
        }

        Box(
            modifier = Modifier
                .size(20.dp)
                .clip(CircleShape)
                .background(Color.Black.copy(alpha = 0.20f)),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = formatAlbumBadgeCount(album.mediaCount),
                color = Color.White,
                fontSize = 9.sp,
                lineHeight = 10.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
            )
        }
    }
}

private fun formatAlbumBadgeCount(count: Int): String =
    if (count > 999) "999+" else count.coerceAtLeast(0).toString()

@Composable
private fun PickerMediaFilterPill(
    filter: PickerMediaFilter,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .height(36.dp)
            .clip(CircleShape)
            .background(if (selected) Color(0xFF287BE8) else Color(0xFF292C34))
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = filter.label,
            color = Color.White.copy(alpha = if (selected) 1f else 0.82f),
            fontSize = 11.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
            maxLines = 1,
        )
    }
}

@Composable
private fun PickerActionButton(
    onClick: () -> Unit,
    primary: Boolean,
    content: @Composable () -> Unit,
) {
    Row(
        modifier = Modifier
            .height(44.dp)
            .clip(CircleShape)
            .background(if (primary) Color(0xFF287BE8) else Color(0xFF30333B))
            .border(
                1.dp,
                if (primary) Color(0xFF92BEFF).copy(alpha = 0.38f)
                else Color.White.copy(alpha = 0.10f),
                CircleShape,
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 18.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
        content = { content() },
    )
}

@Composable
private fun PickerAlbumsDialog(
    visible: Boolean,
    albums: List<PickerAlbum>,
    selectedAlbumId: String?,
    onSelectAlbum: (String?) -> Unit,
    onDismiss: () -> Unit,
) {
    if (!visible) return

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            dismissOnBackPress = true,
            dismissOnClickOutside = true,
        ),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 370.dp)
                .padding(horizontal = 18.dp)
                .clip(RoundedCornerShape(24.dp))
                .background(Color(0xFF191C23))
                .border(1.dp, Color.White.copy(alpha = 0.11f), RoundedCornerShape(24.dp))
                .padding(18.dp),
        ) {
            Text(
                text = "Choose album",
                color = Color.White,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
            )
            Spacer(Modifier.height(10.dp))
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 460.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                albums.forEach { album ->
                    val isSelected = selectedAlbumId == album.id
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(
                                if (isSelected) Color(0xFF287BE8).copy(alpha = 0.22f)
                                else Color.Transparent,
                            )
                            .clickable {
                                onSelectAlbum(album.id)
                                onDismiss()
                            }
                            .padding(horizontal = 12.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = album.name,
                            color = Color.White,
                            fontSize = 14.sp,
                            fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        Spacer(Modifier.width(12.dp))
                        Text(
                            text = album.mediaCount.toString(),
                            color = Color.White.copy(alpha = 0.68f),
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium,
                        )
                        if (isSelected) {
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = "✓",
                                color = Color(0xFF83B7FF),
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Bold,
                            )
                        }
                    }
                }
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
    previewView: PreviewView?,
    onBoundsChanged: (Rect) -> Unit,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .onGloballyPositioned { onBoundsChanged(it.boundsInWindow()) }
            .clip(RoundedCornerShape(4.dp))
            .background(Color(0xFF272930))
            .clickable(onClick = onClick),
    ) {
        if (hasCameraPermission && previewActive && previewView != null && !androidx.compose.ui.platform.LocalInspectionMode.current) {
            AndroidView(
                factory = {
                    (previewView.parent as? ViewGroup)?.removeView(previewView)
                    previewView
                },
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
    val cachedThumbnail = DeviceMediaThumbnailCache.get(item.uri)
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
        } else if (cachedThumbnail != null && !cachedThumbnail.isRecycled) {
            Image(
                bitmap = cachedThumbnail.asImageBitmap(),
                contentDescription = item.name,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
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
        // Keep the media picker fully opaque after its opening morph.
        val scrimAlpha = p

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
    val cachedThumbnail = DeviceMediaThumbnailCache.get(item.uri)
    val bitmap by produceState<Bitmap?>(
        initialValue = cachedThumbnail,
        item.uri,
        cachedThumbnail,
    ) {
        if (value == null) {
            value = loadDeviceMediaThumbnail(context, item)?.also { thumbnail ->
                DeviceMediaThumbnailCache.put(item.uri, thumbnail)
            }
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
    previewView: PreviewView,
    imageCapture: ImageCapture?,
    cameraError: String?,
    onCameraError: (String) -> Unit,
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
                    previewView = previewView,
                    imageCapture = imageCapture,
                    cameraError = cameraError,
                    onCameraError = onCameraError,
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
    previewView: PreviewView,
    imageCapture: ImageCapture?,
    cameraError: String?,
    onCameraError: (String) -> Unit,
    onClose: () -> Unit,
    onCaptured: (Uri) -> Unit,
) {
    val context = LocalContext.current
    val mainExecutor = remember(context) { ContextCompat.getMainExecutor(context) }
    var isCapturing by remember { mutableStateOf(false) }

    Box(modifier = modifier.fillMaxWidth()) {
        AndroidView(
            factory = {
                (previewView.parent as? ViewGroup)?.removeView(previewView)
                previewView
            },
            modifier = Modifier.fillMaxSize(),
        )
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
                                        onCameraError("The photo couldn't be saved.")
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
                                    onCameraError("Photo capture failed. Try again.")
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
