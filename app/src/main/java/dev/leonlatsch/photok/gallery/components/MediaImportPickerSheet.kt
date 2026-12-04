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
 * Photok in-app media import picker.
 * Background MediaStore snapshots and content-observer refreshes follow Telegram's architecture;
 * this is an independent Apache-licensed implementation, not copied Telegram GPL source.
 */
package dev.leonlatsch.photok.gallery.components

import android.Manifest
import android.database.ContentObserver
import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import android.webkit.MimeTypeMap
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
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.documentfile.provider.DocumentFile
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import coil.compose.AsyncImage
import dev.leonlatsch.photok.R
import dev.leonlatsch.photok.model.database.entity.PhotoType
import java.io.File
import java.util.Locale
import kotlinx.coroutines.launch

private enum class PickerTab { MEDIA, FILES }
private enum class PickerMediaFilter { ALL, PHOTOS, VIDEOS }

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
        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                val volumeNames = runCatching { MediaStore.getExternalVolumeNames(context) }.getOrNull()
                if (volumeNames?.size == 1) {
                    return@withContext loadSingleVolume(context, volumeNames.first())
                }
            }

            // Before generation tracking, and on multi-volume devices, fall back to a complete scan.
            queryMedia(context).also {
                cachedItems = it
                databaseState = null
                generation = 0L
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

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MediaImportPickerSheet(
    open: Boolean,
    onDismissRequest: () -> Unit,
    onImport: (List<Uri>) -> Unit,
) {
    if (!open) return

    val context = LocalContext.current
    val resolver = context.contentResolver
    val selectedUris = remember { mutableStateListOf<Uri>() }
    val coroutineScope = rememberCoroutineScope()
    val folderStack = remember { mutableStateListOf<DocumentFile>() }

    var selectedTab by remember { mutableStateOf(PickerTab.MEDIA) }
    var mediaItems by remember { mutableStateOf<List<PickerMedia>>(emptyList()) }
    var isLoading by remember { mutableStateOf(false) }
    var mediaError by remember { mutableStateOf(false) }
    var hasMediaAccess by remember { mutableStateOf(context.hasPhotokMediaAccess()) }
    var refreshVersion by remember { mutableStateOf(0) }
    var selectedAlbumId by remember { mutableStateOf<String?>(null) }
    var mediaFilter by remember { mutableStateOf(PickerMediaFilter.ALL) }
    var albumMenuExpanded by remember { mutableStateOf(false) }
    var showCamera by remember { mutableStateOf(false) }
    var previewMediaId by remember { mutableStateOf<Long?>(null) }
    var cameraPermissionDenied by remember { mutableStateOf(false) }

    val mediaPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions(),
    ) {
        DeviceMediaRepository.invalidate()
        hasMediaAccess = context.hasPhotokMediaAccess()
        if (hasMediaAccess) refreshVersion++
    }
    val cameraPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions(),
    ) {
        val cameraGranted = ContextCompat.checkSelfPermission(
            context, Manifest.permission.CAMERA,
        ) == PackageManager.PERMISSION_GRANTED
        val legacyWriteGranted = Build.VERSION.SDK_INT > 28 ||
            ContextCompat.checkSelfPermission(
                context, Manifest.permission.WRITE_EXTERNAL_STORAGE,
            ) == PackageManager.PERMISSION_GRANTED
        showCamera = cameraGranted && legacyWriteGranted
        cameraPermissionDenied = !showCamera
    }
    val folderPickerLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocumentTree(),
    ) { treeUri ->
        if (treeUri != null) {
            runCatching {
                resolver.takePersistableUriPermission(
                    treeUri,
                    android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION or
                        android.content.Intent.FLAG_GRANT_WRITE_URI_PERMISSION,
                )
            }
            DocumentFile.fromTreeUri(context, treeUri)?.let { root ->
                folderStack.clear()
                folderStack.add(root)
                selectedTab = PickerTab.FILES
            }
        }
    }

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                val latestMediaAccess = context.hasPhotokMediaAccess()
                if (latestMediaAccess != hasMediaAccess) DeviceMediaRepository.invalidate()
                hasMediaAccess = latestMediaAccess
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
        try {
            mediaItems = DeviceMediaRepository.load(context)
        } catch (_: SecurityException) {
            hasMediaAccess = context.hasPhotokMediaAccess()
            mediaError = true
        } catch (_: Exception) {
            mediaError = true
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

    BackHandler(enabled = open && showCamera) { showCamera = false }
    BackHandler(enabled = open && previewMediaId != null && !showCamera) { previewMediaId = null }
    BackHandler(enabled = open && selectedTab == PickerTab.FILES && folderStack.size > 1 && !showCamera) {
        folderStack.removeAt(folderStack.lastIndex)
    }

    val albums = remember(mediaItems) {
        mediaItems.mapNotNull { item ->
            val id = item.bucketId ?: return@mapNotNull null
            val name = item.bucketName?.takeIf(String::isNotBlank) ?: return@mapNotNull null
            id to name
        }.distinctBy { it.first }.sortedBy { it.second.lowercase(Locale.ROOT) }
    }
    val visibleMedia = remember(mediaItems, selectedAlbumId, mediaFilter) {
        mediaItems.filter { item ->
            val inAlbum = selectedAlbumId == null || item.bucketId == selectedAlbumId
            val inType = when (mediaFilter) {
                PickerMediaFilter.ALL -> true
                PickerMediaFilter.PHOTOS -> !item.isVideo
                PickerMediaFilter.VIDEOS -> item.isVideo
            }
            inAlbum && inType
        }
    }
    val currentFolder = folderStack.lastOrNull()
    var folderItems by remember { mutableStateOf<List<DocumentFile>>(emptyList()) }
    var isLoadingFolder by remember { mutableStateOf(false) }
    LaunchedEffect(currentFolder) {
        isLoadingFolder = currentFolder != null
        folderItems = if (currentFolder == null) {
            emptyList()
        } else {
            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                runCatching {
                    currentFolder.listFiles()
                        .filter { it.isDirectory || isSupportedVaultFile(it) }
                        .sortedWith(compareByDescending<DocumentFile> { it.isDirectory }.thenByDescending { it.lastModified() })
                }.getOrDefault(emptyList())
            }
        }
        isLoadingFolder = false
    }
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    ModalBottomSheet(
        onDismissRequest = onDismissRequest,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface,
        scrimColor = Color.Black.copy(alpha = 0.42f),
        tonalElevation = 0.dp,
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().fillMaxHeight(0.92f).padding(bottom = 12.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(start = 20.dp, end = 14.dp, top = 4.dp, bottom = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (selectedTab == PickerTab.FILES && folderStack.size > 1 && !showCamera) {
                    Text(
                        text = "‹",
                        fontSize = 30.sp,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.clickable { folderStack.removeAt(folderStack.lastIndex) }.padding(end = 12.dp),
                    )
                } else if (selectedTab == PickerTab.MEDIA && previewMediaId != null && !showCamera) {
                    Text(
                        text = "‹",
                        fontSize = 30.sp,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.clickable { previewMediaId = null }.padding(end = 12.dp),
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = when { showCamera -> "Camera"; previewMediaId != null -> "Preview"; else -> "Import media" },
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        text = if (selectedUris.isEmpty()) "Select photos, videos or supported files"
                        else "${selectedUris.size} selected",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Text(
                    text = "×",
                    fontSize = 28.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.clip(CircleShape).clickable(onClick = onDismissRequest).padding(horizontal = 10.dp, vertical = 2.dp),
                )
            }

            if (!showCamera && previewMediaId == null) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    PickerTabButton("Media", selectedTab == PickerTab.MEDIA, Modifier.weight(1f)) {
                        selectedTab = PickerTab.MEDIA
                    }
                    PickerTabButton("Files", selectedTab == PickerTab.FILES, Modifier.weight(1f)) {
                        selectedTab = PickerTab.FILES
                    }
                }
                Spacer(Modifier.height(10.dp))
            }

            if (showCamera) {
                CameraCapturePanel(
                    modifier = Modifier.weight(1f),
                    onClose = { showCamera = false },
                    onCaptured = { uri ->
                        if (!selectedUris.contains(uri)) selectedUris.add(uri)
                        showCamera = false
                        refreshVersion++
                    },
                )
            } else if (selectedTab == PickerTab.MEDIA && previewMediaId != null) {
                val previewIndex = visibleMedia.indexOfFirst { it.id == previewMediaId }.coerceAtLeast(0)
                MediaPreviewPager(
                    media = visibleMedia,
                    initialPage = previewIndex,
                    selectedUris = selectedUris,
                    onToggleSelection = { uri ->
                        if (selectedUris.contains(uri)) selectedUris.remove(uri) else selectedUris.add(uri)
                    },
                    onClose = { previewMediaId = null },
                    modifier = Modifier.weight(1f),
                )
            } else if (selectedTab == PickerTab.MEDIA) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box {
                        TextButton(onClick = { albumMenuExpanded = true }) {
                            Text(
                                text = albums.firstOrNull { it.first == selectedAlbumId }?.second ?: "All media",
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text("  ▾")
                        }
                        DropdownMenu(expanded = albumMenuExpanded, onDismissRequest = { albumMenuExpanded = false }) {
                            DropdownMenuItem(text = { Text("All media") }, onClick = {
                                selectedAlbumId = null
                                albumMenuExpanded = false
                            })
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
                    Text(
                        text = "${visibleMedia.size} items",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    PickerTabButton("All", mediaFilter == PickerMediaFilter.ALL, Modifier.weight(1f)) {
                        mediaFilter = PickerMediaFilter.ALL
                    }
                    PickerTabButton("Photos", mediaFilter == PickerMediaFilter.PHOTOS, Modifier.weight(1f)) {
                        mediaFilter = PickerMediaFilter.PHOTOS
                    }
                    PickerTabButton("Videos", mediaFilter == PickerMediaFilter.VIDEOS, Modifier.weight(1f)) {
                        mediaFilter = PickerMediaFilter.VIDEOS
                    }
                }
                Spacer(Modifier.height(6.dp))
                when {
                    !hasMediaAccess -> PickerEmptyState(
                        title = "Allow photo access",
                        message = "Photok needs access to the media you choose to show your device gallery here.",
                        action = "Allow access",
                        onAction = { mediaPermissionLauncher.launch(mediaPermissionsToRequest()) },
                        modifier = Modifier.weight(1f),
                    )
                    isLoading -> Box(
                        modifier = Modifier.weight(1f).fillMaxWidth(),
                        contentAlignment = Alignment.Center,
                    ) { CircularProgressIndicator() }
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
                    else -> LazyVerticalGrid(
                        columns = GridCells.Adaptive(minSize = 106.dp),
                        modifier = Modifier.weight(1f).fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                        horizontalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        item(key = "photok-camera-tile") {
                            CameraTile {
                                val missing = buildList {
                                    if (ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) {
                                        add(Manifest.permission.CAMERA)
                                    }
                                    if (Build.VERSION.SDK_INT <= 28 &&
                                        ContextCompat.checkSelfPermission(context, Manifest.permission.WRITE_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED
                                    ) {
                                        add(Manifest.permission.WRITE_EXTERNAL_STORAGE)
                                    }
                                }
                                if (missing.isEmpty()) {
                                    showCamera = true
                                } else {
                                    cameraPermissionLauncher.launch(missing.toTypedArray())
                                }
                            }
                        }
                        items(visibleMedia, key = { it.id }) { item ->
                            MediaGridTile(
                                item = item,
                                selected = selectedUris.contains(item.uri),
                                onPreview = { previewMediaId = item.id },
                                onToggleSelection = {
                                    if (selectedUris.contains(item.uri)) selectedUris.remove(item.uri)
                                    else selectedUris.add(item.uri)
                                },
                            )
                        }
                    }
                }
            } else {
                if (currentFolder == null) {
                    PickerEmptyState(
                        title = "Browse device files",
                        message = "Choose a folder to browse supported images and videos stored outside the main gallery.",
                        action = "Choose folder",
                        onAction = { folderPickerLauncher.launch(null) },
                        modifier = Modifier.weight(1f),
                    )
                } else {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = currentFolder.name ?: "Selected folder",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = "${folderItems.count { it.isDirectory }} folders · ${folderItems.count { !it.isDirectory }} supported files",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        TextButton(onClick = { folderPickerLauncher.launch(null) }) { Text("Change") }
                    }
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f))
                    if (isLoadingFolder) {
                        Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                            CircularProgressIndicator()
                        }
                    } else if (folderItems.isEmpty()) {
                        PickerEmptyState(
                            title = "No supported files",
                            message = "This folder has no image or video formats supported by the Photok vault.",
                            modifier = Modifier.weight(1f),
                        )
                    } else {
                        LazyColumn(
                            modifier = Modifier.weight(1f).fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(2.dp),
                        ) {
                            items(folderItems, key = { it.uri.toString() }) { document ->
                                DocumentPickerRow(
                                    document = document,
                                    selected = selectedUris.contains(document.uri),
                                    onClick = {
                                        if (document.isDirectory) {
                                            folderStack.add(document)
                                        } else if (selectedUris.contains(document.uri)) {
                                            selectedUris.remove(document.uri)
                                        } else {
                                            selectedUris.add(document.uri)
                                        }
                                    },
                                )
                            }
                        }
                    }
                }
            }

            AnimatedVisibility(
                visible = selectedUris.isNotEmpty() && !showCamera,
                enter = fadeIn(),
                exit = fadeOut(),
            ) {
                Column {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f))
                    Button(
                        onClick = {
                            val selected = selectedUris.toList()
                            coroutineScope.launch {
                                sheetState.hide()
                                onDismissRequest()
                                onImport(selected)
                            }
                        },
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 12.dp).height(50.dp),
                    ) {
                        Text("Import ${selectedUris.size} ${if (selectedUris.size == 1) "item" else "items"}")
                    }
                }
            }
            if (cameraPermissionDenied) {
                Text(
                    text = "Camera permission is needed to capture a photo.",
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.labelSmall,
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp),
                )
            }
        }
    }
}

@Composable
private fun PickerTabButton(
    label: String,
    selected: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    Box(
        modifier = modifier.height(40.dp).clip(CircleShape)
            .background(
                if (selected) MaterialTheme.colorScheme.secondaryContainer
                else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.52f),
            )
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            color = if (selected) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
        )
    }
}

@Composable
private fun CameraTile(onClick: () -> Unit) {
    Box(
        modifier = Modifier.fillMaxWidth().aspectRatio(1f)
            .clip(RoundedCornerShape(4.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(7.dp)) {
            androidx.compose.material3.Icon(
                painter = painterResource(R.drawable.ic_camera),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(30.dp),
            )
            Text("Camera", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun MediaGridTile(
    item: PickerMedia,
    selected: Boolean,
    onPreview: () -> Unit,
    onToggleSelection: () -> Unit,
) {
    Box(
        modifier = Modifier.fillMaxWidth().aspectRatio(1f)
            .clip(RoundedCornerShape(4.dp))
            .combinedClickable(onClick = onPreview, onLongClick = onToggleSelection),
    ) {
        AsyncImage(
            model = item.uri,
            contentDescription = item.name,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize(),
        )
        if (item.isVideo) {
            Text(
                text = formatDuration(item.durationMs),
                color = Color.White,
                fontSize = 10.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.align(Alignment.BottomEnd).padding(6.dp)
                    .clip(RoundedCornerShape(4.dp))
                    .background(Color.Black.copy(alpha = 0.68f))
                    .padding(horizontal = 5.dp, vertical = 3.dp),
            )
        }
        if (selected) {
            Box(
                modifier = Modifier.fillMaxSize()
                    .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.28f))
                    .border(2.dp, MaterialTheme.colorScheme.primary, RoundedCornerShape(4.dp)),
            )
        }
        Box(
            modifier = Modifier.align(Alignment.TopEnd).padding(7.dp).size(25.dp)
                .clip(CircleShape)
                .background(if (selected) MaterialTheme.colorScheme.primary else Color.Black.copy(alpha = 0.28f))
                .then(
                    if (selected) Modifier else Modifier.border(1.dp, Color.White.copy(alpha = 0.9f), CircleShape),
                )
                .clickable(onClick = onToggleSelection),
            contentAlignment = Alignment.Center,
        ) {
            if (selected) {
                Text("✓", color = MaterialTheme.colorScheme.onPrimary, fontSize = 15.sp, fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
private fun MediaPreviewPager(
    media: List<PickerMedia>,
    initialPage: Int,
    selectedUris: List<Uri>,
    onToggleSelection: (Uri) -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    if (media.isEmpty()) return
    val pagerState = rememberPagerState(
        initialPage = initialPage.coerceIn(media.indices),
        pageCount = { media.size },
    )
    val current = media.getOrNull(pagerState.currentPage) ?: media.first()
    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = current.name,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = (pagerState.currentPage + 1).toString() + " of " + media.size +
                        (if (current.isVideo) " · Video" else " · Photo"),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            TextButton(onClick = onClose) { Text("Done") }
        }
        HorizontalPager(
            state = pagerState,
            modifier = Modifier.weight(1f).fillMaxWidth(),
            key = { page -> media[page].id },
        ) { page ->
            val item = media[page]
            Box(
                modifier = Modifier.fillMaxSize().background(Color.Black),
                contentAlignment = Alignment.Center,
            ) {
                AsyncImage(
                    model = item.uri,
                    contentDescription = item.name,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.fillMaxSize(),
                )
                if (item.isVideo) {
                    Text(
                        text = "VIDEO  " + formatDuration(item.durationMs),
                        color = Color.White,
                        style = MaterialTheme.typography.labelMedium,
                        modifier = Modifier.align(Alignment.BottomStart).padding(16.dp)
                            .clip(RoundedCornerShape(6.dp))
                            .background(Color.Black.copy(alpha = 0.6f))
                            .padding(horizontal = 9.dp, vertical = 6.dp),
                    )
                }
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            val isSelected = selectedUris.contains(current.uri)
            Button(
                onClick = { onToggleSelection(current.uri) },
                modifier = Modifier.weight(1f).height(48.dp),
            ) {
                Text(if (isSelected) "Remove selection" else "Select this item")
            }
        }
    }
}
@Composable
private fun DocumentPickerRow(document: DocumentFile, selected: Boolean, onClick: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp))
            .background(
                if (selected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.62f)
                else Color.Transparent,
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 18.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier.size(42.dp).clip(RoundedCornerShape(12.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant),
            contentAlignment = Alignment.Center,
        ) {
            Text(if (document.isDirectory) "▰" else "FILE", fontSize = if (document.isDirectory) 20.sp else 9.sp, fontWeight = FontWeight.Bold)
        }
        Column(modifier = Modifier.weight(1f).padding(start = 12.dp)) {
            Text(
                text = document.name ?: "Unnamed",
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = if (document.isDirectory) "Folder" else "${formatBytes(document.length())} · ${document.type ?: "Media file"}",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (selected) {
            Text("✓", color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold, fontSize = 20.sp)
        } else if (document.isDirectory) {
            Text("›", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 24.sp)
        } else {
            Box(Modifier.size(22.dp).clip(CircleShape).border(1.dp, MaterialTheme.colorScheme.outline, CircleShape))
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
        Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.height(8.dp))
        Text(
            text = message,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
        )
        if (action != null && onAction != null) {
            Spacer(Modifier.height(14.dp))
            Button(onClick = onAction) { Text(action) }
        }
    }
}

private fun isSupportedVaultFile(document: DocumentFile): Boolean {
    val mime = document.type ?: run {
        val extension = document.name?.substringAfterLast('.', "")?.lowercase(Locale.ROOT).orEmpty()
        MimeTypeMap.getSingleton().getMimeTypeFromExtension(extension)
    }
    return PhotoType.fromMimeType(mime) != PhotoType.UNDEFINED
}

private fun formatDuration(durationMs: Long): String {
    val totalSeconds = (durationMs / 1000L).coerceAtLeast(0L)
    return "%d:%02d".format(Locale.ROOT, totalSeconds / 60L, totalSeconds % 60L)
}

private fun formatBytes(bytes: Long): String = when {
    bytes >= 1024L * 1024L -> "%.1f MB".format(Locale.ROOT, bytes / (1024f * 1024f))
    bytes >= 1024L -> "%.0f KB".format(Locale.ROOT, bytes / 1024f)
    else -> "$bytes B"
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
            modifier = Modifier.align(Alignment.TopEnd).padding(14.dp)
                .clip(CircleShape).background(Color.Black.copy(alpha = 0.5f))
                .clickable(onClick = onClose).padding(horizontal = 10.dp, vertical = 3.dp),
        )
        Column(
            modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth()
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
