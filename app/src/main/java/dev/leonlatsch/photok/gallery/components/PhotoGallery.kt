/*
 *   Copyright 2020–2026 Leon Latsch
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

package dev.leonlatsch.photok.gallery.components

import android.content.res.Configuration
import android.net.Uri
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.dropShadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.asImageBitmap
import android.graphics.drawable.BitmapDrawable
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.graphics.shadow.Shadow
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import androidx.compose.runtime.snapshotFlow
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.leonlatsch.photok.R
import dev.leonlatsch.photok.model.database.entity.PhotoType
import dev.leonlatsch.photok.other.extensions.launchAndIgnoreTimer
import dev.leonlatsch.photok.pro.paywall.ui.components.ProGalleryBanner
import dev.leonlatsch.photok.main.ui.navigation.FirstLaunchStaggeredItem
import dev.leonlatsch.photok.main.ui.navigation.LocalImageViewerOverlayPhotoUuid
import dev.leonlatsch.photok.settings.ui.compose.LocalConfig
import coil.compose.AsyncImagePainter
import dev.leonlatsch.photok.transcoding.compose.model.EncryptedImageRequestData
import dev.leonlatsch.photok.transcoding.compose.model.EncryptedImageLoadPriority
import dev.leonlatsch.photok.transcoding.compose.rememberEncryptedImagePainter
import dev.leonlatsch.photok.transcoding.compose.rememberEncryptedImageSizeResolver
import dev.leonlatsch.photok.ui.components.ConfirmationDialog
import dev.leonlatsch.photok.ui.components.GlassPopupSurface
import dev.leonlatsch.photok.ui.components.MagicFab
import dev.leonlatsch.photok.ui.components.MultiSelectionMenu
import dev.leonlatsch.photok.ui.theme.AppTheme
import dev.leonlatsch.photok.ui.theme.Dimens
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

private const val PORTRAIT_COLUMN_COUNT = 3
private const val ALL_FILES_PORTRAIT_COLUMN_COUNT = 4
private const val LANDSCAPE_COLUMN_COUNT = 6
private const val PRO_BANNER_KEY = "pro_banner"

@Composable
fun PhotoGallery(
    photos: List<PhotoTile>,
    albumName: String?,
    multiSelectionState: MultiSelectionState,
    onOpenPhoto: (PhotoTile) -> Unit,
    onExport: (Uri?) -> Unit,
    onDelete: () -> Unit,
    onImportChoice: (ImportChoice) -> Unit,
    additionalMultiSelectionActions: @Composable (ColumnScope.() -> Unit),
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(),
    gridState: LazyGridState = rememberLazyGridState(),
    showImportButton: Boolean = true,
    animateInitialItems: Boolean = false,
    selectionAction: (@Composable (Int) -> Unit)? = null,
) {
    val activity = LocalActivity.current
    var importMenuBottomSheetVisible by remember { mutableStateOf(false) }
    var mediaImportPickerVisible by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    var previewPhoto by remember { mutableStateOf<PhotoTile?>(null) }
    var previewSourceBounds by remember { mutableStateOf<Rect?>(null) }

    // Hide magic fab menu when multi selection active
    LaunchedEffect(multiSelectionState.isActive.value) {
        if (multiSelectionState.isActive.value) {
            importMenuBottomSheetVisible = false
        }
    }

    Box(
        modifier = modifier.fillMaxSize(),
    ) {
        PhotoGrid(
            modifier = Modifier.fillMaxWidth(),
            photos = photos,
            multiSelectionState = multiSelectionState,
            openPhoto = onOpenPhoto,
            onPreviewPhoto = { tile, bounds ->
                previewPhoto = tile
                previewSourceBounds = bounds
            },
            contentPadding = contentPadding,
            gridState = gridState,
            allFiles = albumName == null,
            animateInitialItems = animateInitialItems,
        )

        if (showImportButton) {
            AnimatedVisibility(
                visible = multiSelectionState.isActive.value.not(),
                enter = slideInVertically { it },
                exit = slideOutVertically { it },
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(bottom = contentPadding.calculateBottomPadding())
            ) {
                MagicFab(
                    label = stringResource(R.string.import_menu_fab_label),
                    onClick = { importMenuBottomSheetVisible = true },
                )
            }

            ImportMenuBottomSheet(
                open = importMenuBottomSheetVisible,
                onDismissRequest = { importMenuBottomSheetVisible = false },
                onImportChoice = onImportChoice,
                onOpenMediaPicker = {
                    scope.launch {
                        delay(280L)
                        mediaImportPickerVisible = true
                    }
                },
                albumName = albumName,
            )

            MediaImportPickerSheet(
                open = mediaImportPickerVisible,
                onDismissRequest = { mediaImportPickerVisible = false },
                onImport = { uris ->
                    mediaImportPickerVisible = false
                    if (uris.isNotEmpty()) {
                        onImportChoice(ImportChoice.AddNewFiles(fileUris = uris))
                    }
                },
            )
        }

        var showDeleteConfirmationDialog by remember {
            mutableStateOf(false)
        }

        var showExportConfirmationDialog by remember {
            mutableStateOf(false)
        }

        var exportDirectoryUri by remember { mutableStateOf<Uri?>(null) }

        val pickExportTargetLauncher =
            rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { exportTarget ->
                exportTarget ?: return@rememberLauncherForActivityResult
                exportDirectoryUri = exportTarget
                showExportConfirmationDialog = true
            }

        ConfirmationDialog(
            show = showDeleteConfirmationDialog,
            onDismissRequest = { showDeleteConfirmationDialog = false },
            text = stringResource(
                R.string.delete_are_you_sure,
                multiSelectionState.selectedItems.size
            ),
            onConfirm = {
                onDelete()
                multiSelectionState.cancelSelection()
            }
        )

        ConfirmationDialog(
            show = showExportConfirmationDialog,
            onDismissRequest = { showExportConfirmationDialog = false },
            text = stringResource(
                if (LocalConfig.current?.deleteExportedFiles == true) {
                    R.string.export_and_delete_are_you_sure
                } else {
                    R.string.export_are_you_sure
                },
                multiSelectionState.selectedItems.size
            ),
            onConfirm = {
                onExport(exportDirectoryUri)
                multiSelectionState.cancelSelection()
            }
        )

        if (selectionAction == null) {
            MultiSelectionMenu(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(
                        bottom = (contentPadding.calculateBottomPadding() - 54.dp).coerceAtLeast(0.dp)
                    ),
                multiSelectionState = multiSelectionState,
            ) {
            DropdownMenuItem(
                leadingIcon = {
                    Icon(
                        painter = painterResource(R.drawable.ic_select_all),
                        contentDescription = null
                    )
                },
                text = { Text(stringResource(R.string.menu_ms_select_all)) },
                onClick = {
                    multiSelectionState.selectAll()
                    multiSelectionState.dismissMore()
                },
            )
            DropdownMenuItem(
                leadingIcon = {
                    Icon(
                        painter = painterResource(R.drawable.ic_delete),
                        contentDescription = null
                    )
                },
                text = { Text(stringResource(R.string.common_delete)) },
                onClick = {
                    showDeleteConfirmationDialog = true
                    multiSelectionState.dismissMore()
                },
            )
            DropdownMenuItem(
                leadingIcon = {
                    Icon(
                        painter = painterResource(R.drawable.ic_export),
                        contentDescription = null
                    )
                },
                text = { Text(stringResource(R.string.common_export)) },
                onClick = {
                    pickExportTargetLauncher.launchAndIgnoreTimer(
                        input = null,
                        activity = activity,
                    )
                    multiSelectionState.dismissMore()
                },
            )

                additionalMultiSelectionActions()
            }
        } else {
            AnimatedVisibility(
                visible = multiSelectionState.isActive.value && multiSelectionState.selectedItems.isNotEmpty(),
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = (contentPadding.calculateBottomPadding() - 54.dp).coerceAtLeast(0.dp)),
                enter = slideInVertically { it },
                exit = slideOutVertically { it },
            ) {
                selectionAction(multiSelectionState.selectedItems.size)
            }
        }

        previewPhoto?.let { tile ->
            PhotoQuickPreview(
                photoTile = tile,
                sourceBounds = previewSourceBounds,
                onDismiss = {
                    PhotoViewerTransitionBounds.clear(tile.uuid)
                    previewPhoto = null
                    previewSourceBounds = null
                },
                onOpenFullScreen = { selectedTile, source ->
                    source?.let { PhotoViewerTransitionBounds.capture(selectedTile.uuid, it) }
                    previewPhoto = null
                    previewSourceBounds = null
                    onOpenPhoto(selectedTile)
                },
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun PhotoGrid(
    photos: List<PhotoTile>,
    multiSelectionState: MultiSelectionState,
    openPhoto: (PhotoTile) -> Unit,
    onPreviewPhoto: (PhotoTile, Rect?) -> Unit,
    contentPadding: PaddingValues,
    gridState: LazyGridState,
    allFiles: Boolean,
    animateInitialItems: Boolean,
    modifier: Modifier = Modifier,
) {
    val isPreview = LocalInspectionMode.current

    val columnCount = when (LocalConfiguration.current.orientation) {
        Configuration.ORIENTATION_PORTRAIT -> {
            if (allFiles) ALL_FILES_PORTRAIT_COLUMN_COUNT else PORTRAIT_COLUMN_COUNT
        }
        Configuration.ORIENTATION_LANDSCAPE -> LANDSCAPE_COLUMN_COUNT
        else -> if (allFiles) ALL_FILES_PORTRAIT_COLUMN_COUNT else PORTRAIT_COLUMN_COUNT
    }

    val photoSections = remember(photos, allFiles) {
        if (allFiles) {
            photos.groupBy { photo ->
                Instant.ofEpochMilli(photo.importedAt)
                    .atZone(ZoneId.systemDefault())
                    .toLocalDate()
            }.entries
                .sortedByDescending { it.key }
                .map { it.key to it.value }
        } else {
            emptyList()
        }
    }

    val haptic = LocalHapticFeedback.current

    val proBannerViewModel: ProGalleryBannerViewModel? = if (isPreview) null else hiltViewModel()
    val thumbnailPrefetchViewModel: GalleryThumbnailPrefetchViewModel? =
        if (isPreview) null else hiltViewModel()
    val showProBanner = proBannerViewModel?.uiState?.collectAsStateWithLifecycle()?.value == true
    val displayedPhotos = remember(photos, photoSections, allFiles) {
        if (allFiles) photoSections.flatMap { it.second } else photos
    }
    val photoIndexByUuid = remember(displayedPhotos) {
        displayedPhotos.mapIndexed { index, photo -> photo.uuid to index }.toMap()
    }

    DisposableEffect(thumbnailPrefetchViewModel) {
        onDispose { thumbnailPrefetchViewModel?.cancelPrefetch() }
    }

    LaunchedEffect(gridState, photos, thumbnailPrefetchViewModel) {
        val prefetcher = thumbnailPrefetchViewModel ?: return@LaunchedEffect
        snapshotFlow {
            gridState.layoutInfo.visibleItemsInfo
                .mapNotNull { item -> (item.key as? String)?.let(photoIndexByUuid::get) }
                .lastOrNull()
        }
            .distinctUntilChanged()
            .collectLatest { lastVisibleIndex ->
                if (lastVisibleIndex == null) {
                    prefetcher.cancelPrefetch()
                } else {
                    prefetcher.prefetch(photos.drop(lastVisibleIndex + 1).take(4))
                }
            }
    }

    LaunchedEffect(showProBanner) {
        val wasAtTop = gridState.firstVisibleItemIndex <= 1 &&
                gridState.firstVisibleItemScrollOffset == 0

        if (showProBanner && wasAtTop) {
            gridState.requestScrollToItem(0)
        }
    }

    LazyVerticalGrid(
        columns = GridCells.Fixed(columnCount),
        modifier = modifier
            .fillMaxWidth()
            .pointerInput(displayedPhotos, gridState, multiSelectionState.isActive.value) {
                val edgeScrollScope = CoroutineScope(currentCoroutineContext())
                if (!multiSelectionState.isActive.value || displayedPhotos.isEmpty()) return@pointerInput

                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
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

                    fun photoIndexAt(position: Offset): Int? {
                        val item = gridState.layoutInfo.visibleItemsInfo.firstOrNull { info ->
                            position.x >= info.offset.x &&
                                position.x < info.offset.x + info.size.width &&
                                position.y >= info.offset.y &&
                                position.y < info.offset.y + info.size.height
                        } ?: return null
                        return (item.key as? String)?.let(photoIndexByUuid::get)
                    }

                    val anchorIndex = photoIndexAt(down.position) ?: return@awaitEachGesture
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    val initialSelection = multiSelectionState.selectedItems.toSet()
                    val shouldSelect = displayedPhotos[anchorIndex].uuid !in initialSelection
                    var lastIndex = -1

                    fun applyRange(position: Offset) {
                        val targetIndex = photoIndexAt(position) ?: return
                        if (targetIndex == lastIndex) return
                        lastIndex = targetIndex
                        val range = displayedPhotos.subList(
                            minOf(anchorIndex, targetIndex),
                            maxOf(anchorIndex, targetIndex) + 1,
                        ).map { it.uuid }.toSet()
                        val next = if (shouldSelect) initialSelection + range else initialSelection - range
                        multiSelectionState.setSelectedItems(next)
                    }

                    down.consume()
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
                                applyRange(dragPosition)
                            }
                        }
                    }
                    try {
                        applyRange(down.position)
                        while (true) {
                            val event = awaitPointerEvent(PointerEventPass.Initial)
                            val change = event.changes.firstOrNull { it.id == down.id } ?: break
                            if (!change.pressed) break
                            dragPosition = change.position
                            applyRange(dragPosition)
                            change.consume()
                        }
                    } finally {
                        edgeScrollJob.cancel()
                    }
                }
            },
        state = gridState,
        contentPadding = contentPadding,
    ) {
        if (isPreview || showProBanner) {
            item(
                key = PRO_BANNER_KEY,
                span = {
                    GridItemSpan(maxLineSpan)
                }
            ) {
                FirstLaunchStaggeredItem(index = 0, enabled = animateInitialItems) {
                    ProGalleryBanner(
                        onDismiss = {
                            proBannerViewModel?.handleUiEvent(ProGalleryBannerUiEvent.OnDismiss)
                        },
                        modifier = Modifier
                            .padding(10.dp)
                            .animateItem()
                    )
                }
            }
        }

        var firstAnimationIndex = if (isPreview || showProBanner) 1 else 0
        if (allFiles) {
            photoSections.forEach { (date, dayPhotos) ->
                val dateHeaderIndex = firstAnimationIndex
                item(
                    key = "date-header-" + date.toEpochDay().toString(),
                    span = { GridItemSpan(maxLineSpan) },
                    contentType = { "date_header" },
                ) {
                    FirstLaunchStaggeredItem(index = dateHeaderIndex, enabled = animateInitialItems) {
                        val dayPhotoIds = remember(dayPhotos) { dayPhotos.map { it.uuid } }
                        val selectedCount = dayPhotoIds.count { it in multiSelectionState.selectedItems }
                        GalleryDateHeader(
                            date = date,
                            selectionModeActive = multiSelectionState.isActive.value,
                            selectedCount = selectedCount,
                            totalCount = dayPhotoIds.size,
                            onToggleSelection = {
                                multiSelectionState.toggleItems(dayPhotoIds)
                                haptic.performHapticFeedback(HapticFeedbackType.ContextClick)
                            },
                        )
                    }
                }
                firstAnimationIndex++
                addGalleryPhotoItems(
                    photos = dayPhotos,
                    multiSelectionState = multiSelectionState,
                    openPhoto = openPhoto,
                    onPreviewPhoto = onPreviewPhoto,
                    haptic = haptic,
                    firstAnimationIndex = firstAnimationIndex,
                    animateInitialItems = animateInitialItems,
                )
                firstAnimationIndex += dayPhotos.size
            }
        } else {
            addGalleryPhotoItems(
                photos = photos,
                multiSelectionState = multiSelectionState,
                openPhoto = openPhoto,
                onPreviewPhoto = onPreviewPhoto,
                haptic = haptic,
                firstAnimationIndex = firstAnimationIndex,
                animateInitialItems = animateInitialItems,
            )
        }
    }
}


private fun LazyGridScope.addGalleryPhotoItems(
    photos: List<PhotoTile>,
    multiSelectionState: MultiSelectionState,
    openPhoto: (PhotoTile) -> Unit,
    onPreviewPhoto: (PhotoTile, Rect?) -> Unit,
    haptic: HapticFeedback,
    firstAnimationIndex: Int,
    animateInitialItems: Boolean,
) {
    itemsIndexed(
        items = photos,
        key = { _, photo -> photo.uuid },
        contentType = { _, _ -> "photo_tile" },
    ) { index, photoTile ->
        FirstLaunchStaggeredItem(
            index = firstAnimationIndex + index,
            enabled = animateInitialItems,
        ) {
            GalleryPhotoTile(
                photoTile = photoTile,
                multiSelectionActive = multiSelectionState.isActive.value,
                onClicked = {
                    if (multiSelectionState.selectedItems.contains(photoTile.uuid)) {
                        multiSelectionState.deselectItem(photoTile.uuid)
                    } else {
                        multiSelectionState.selectItem(photoTile.uuid)
                    }

                    haptic.performHapticFeedback(HapticFeedbackType.ContextClick)
                },
                selected = multiSelectionState.selectedItems.contains(photoTile.uuid),
                onOpenPhoto = { tile, _ ->
                    openPhoto(tile)
                },
                onLongPress = { bounds ->
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    onPreviewPhoto(photoTile, bounds)
                },
            )
        }
    }
}

@Composable
private fun GalleryDateHeader(
    date: LocalDate,
    selectionModeActive: Boolean,
    selectedCount: Int,
    totalCount: Int,
    onToggleSelection: () -> Unit,
) {
    val pattern = if (date.year == LocalDate.now().year) {
        "EEEE, d MMMM"
    } else {
        "EEEE, d MMMM yyyy"
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 8.dp, end = 8.dp, top = 14.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = date.format(DateTimeFormatter.ofPattern(pattern, Locale.getDefault())),
            color = MaterialTheme.colorScheme.onSurface,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold,
            modifier = Modifier.weight(1f),
        )

        Text(
            text = "($totalCount)",
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            style = MaterialTheme.typography.labelMedium,
        )

        if (selectionModeActive) {
            GalleryDateSelectionCheckbox(
                selectedCount = selectedCount,
                totalCount = totalCount,
                onClick = onToggleSelection,
            )
        }
    }
}

@Composable
private fun GalleryDateSelectionCheckbox(
    selectedCount: Int,
    totalCount: Int,
    onClick: () -> Unit,
) {
    val checked = totalCount > 0 && selectedCount == totalCount
    val partiallySelected = selectedCount > 0 && !checked
    val visualState = when {
        checked -> 2
        partiallySelected -> 1
        else -> 0
    }
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()

    val boxScale by animateFloatAsState(
        targetValue = when {
            pressed -> 0.88f
            checked -> 1.06f
            partiallySelected -> 1.02f
            else -> 1f
        },
        animationSpec = spring(dampingRatio = 0.46f, stiffness = 520f),
        label = "gallery-date-checkbox-scale",
    )
    val containerColor by animateColorAsState(
        targetValue = when {
            checked -> MaterialTheme.colorScheme.primary
            partiallySelected -> MaterialTheme.colorScheme.primary.copy(alpha = 0.58f)
            else -> Color.Transparent
        },
        animationSpec = tween(durationMillis = 180),
        label = "gallery-date-checkbox-fill",
    )
    val outlineColor by animateColorAsState(
        targetValue = if (checked || partiallySelected) {
            MaterialTheme.colorScheme.primary
        } else {
            MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.72f)
        },
        animationSpec = tween(durationMillis = 180),
        label = "gallery-date-checkbox-outline",
    )

    Box(
        modifier = Modifier
            .size(40.dp)
            .clip(CircleShape)
            .clickable(
                role = Role.Checkbox,
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick,
            )
            .semantics {
                stateDescription = when {
                    checked -> "All $totalCount items selected"
                    partiallySelected -> "$selectedCount of $totalCount items selected"
                    else -> "Select all $totalCount items"
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .size(22.dp)
                .graphicsLayer {
                    scaleX = boxScale
                    scaleY = boxScale
                }
                .clip(RoundedCornerShape(7.dp))
                .background(containerColor)
                .border(1.dp, outlineColor, RoundedCornerShape(7.dp)),
            contentAlignment = Alignment.Center,
        ) {
            AnimatedContent(
                targetState = visualState,
                transitionSpec = {
                    (fadeIn(tween(110)) + androidx.compose.animation.scaleIn(initialScale = 0.68f)) togetherWith
                        (fadeOut(tween(80)) + androidx.compose.animation.scaleOut(targetScale = 0.68f))
                },
                label = "gallery-date-checkbox-mark",
            ) { state ->
                when (state) {
                    2 -> Text(
                        text = "✓",
                        color = MaterialTheme.colorScheme.onPrimary,
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = androidx.compose.ui.text.font.FontWeight.Bold,
                    )
                    1 -> Text(
                        text = "−",
                        color = MaterialTheme.colorScheme.onPrimary,
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = androidx.compose.ui.text.font.FontWeight.Bold,
                    )
                }
            }
        }
    }
}

private class TileBoundsHolder {
    var bounds: Rect? = null
}

private val VideoIconSize = 20.dp

@Composable
fun Modifier.multiSelectionItem(selected: Boolean): Modifier = this

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun GalleryPhotoTile(
    modifier: Modifier = Modifier,
    photoTile: PhotoTile,
    multiSelectionActive: Boolean,
    selected: Boolean,
    onClicked: () -> Unit,
    onOpenPhoto: (PhotoTile, Rect?) -> Unit,
    onLongPress: (Rect?) -> Unit,
) {
    // Bounds are only needed when the user long-presses this tile. Keep them in a
    // non-snapshot holder so scroll/layout passes do not recompose every visible tile.
    val tileBounds = remember(photoTile.uuid) { TileBoundsHolder() }
    val viewerSourceHidden = LocalImageViewerOverlayPhotoUuid.current == photoTile.uuid
    val requestData = remember(photoTile) {
        EncryptedImageRequestData.Thumbnail(
            uuid = photoTile.uuid,
            type = photoTile.type,
        )
    }
    val sizeResolver = rememberEncryptedImageSizeResolver()
    val thumbnailPainter = rememberEncryptedImagePainter(
        data = requestData,
        sizeResolver = sizeResolver,
        priority = EncryptedImageLoadPriority.NORMAL,
        placeholder = R.color.gallery_thumbnail_placeholder,
    )
    // Read the latest painter result only on a tap/long-press. This avoids adding
    // a Compose state collector (and extra recompositions) to every visible grid cell.
    val thumbnailBitmap = {
        (thumbnailPainter.state as? AsyncImagePainter.State.Success)
            ?.result
            ?.drawable
            ?.let { (it as? BitmapDrawable)?.bitmap?.asImageBitmap() }
    }

    Box(
        modifier = modifier
            .padding(.5.dp)
            .alpha(if (viewerSourceHidden) 0f else 1f)
            .onGloballyPositioned { tileBounds.bounds = it.boundsInWindow() }
            .combinedClickable(
                role = Role.Image,
                onClick = {
                    if (multiSelectionActive) {
                        onClicked()
                    } else {
                        tileBounds.bounds?.let { bounds ->
                            PhotoViewerTransitionBounds.capture(photoTile.uuid, bounds, thumbnailBitmap())
                        }
                        onOpenPhoto(photoTile, tileBounds.bounds)
                    }
                },
                onLongClick = {
                    if (!multiSelectionActive) {
                        tileBounds.bounds?.let { bounds ->
                            PhotoViewerTransitionBounds.capture(photoTile.uuid, bounds, thumbnailBitmap())
                        }
                        onLongPress(tileBounds.bounds)
                    }
                },
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
            )
    ) {
        val contentModifier = Modifier
            .multiSelectionItem(selected)
            .fillMaxSize()
            .aspectRatio(1f)
            .alpha(if (selected) 0.65f else 1f)

        if (LocalInspectionMode.current) {
            Box(
                modifier = contentModifier.background(Color.DarkGray)
            )
        } else {
            Image(
                painter = thumbnailPainter,
                contentDescription = photoTile.fileName,
                modifier = contentModifier.then(sizeResolver),
                contentScale = ContentScale.Crop,
            )
        }

        val selectedOverlayColor by animateColorAsState(
            targetValue = if (selected) Color.Black.copy(alpha = 0.82f) else Color.Transparent,
            animationSpec = tween(durationMillis = 170),
            label = "gallery-selection-dim-overlay",
        )
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(selectedOverlayColor)
        )

        if (photoTile.type.isVideo && !selected) {
            GlassPopupSurface(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(Dimens.spacingXxSmall),
                shape = CircleShape,
                containerColor = Color(0x720B0D12),
                blurRadius = 6.dp,
                interactive = false,
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(4.dp),
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_videocam_filled),
                        contentDescription = "Video",
                        tint = Color.White,
                        modifier = Modifier.size(12.dp),
                    )
                    if (photoTile.durationMs > 0L) {
                        Text(
                            text = formatVideoDuration(photoTile.durationMs),
                            color = Color.White,
                            fontSize = 10.sp,
                            fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold,
                            maxLines = 1,
                        )
                    }
                }
            }
        }

        if (photoTile.isFavorite && !selected) {
            Icon(
                painter = painterResource(R.drawable.ic_favorite_filled),
                contentDescription = "Favourite",
                tint = Color.White,
                modifier = Modifier
                    .padding(Dimens.spacingXxSmall)
                    .size(17.dp)
                    .align(Alignment.TopEnd)
                    .dropShadow(
                        shape = RoundedCornerShape(12.dp),
                        shadow = Shadow(radius = 5.dp, alpha = 0.34f),
                    ),
            )
        }

        if (photoTile.pinned && !selected) {
            Icon(
                painter = painterResource(R.drawable.ic_pin),
                contentDescription = null,
                tint = Color.White,
                modifier = Modifier
                    .padding(
                        top = if (photoTile.isFavorite) 20.dp else Dimens.spacingXxSmall,
                        end = Dimens.spacingXxSmall,
                    )
                    .size(VideoIconSize)
                    .align(Alignment.TopEnd)
                    .dropShadow(
                        shape = RoundedCornerShape(12.dp),
                        shadow = Shadow(
                            radius = 6.dp,
                            alpha = 0.3f
                        )
                    )
            )
        }

        if (multiSelectionActive) {
            Box(
                modifier = Modifier
                    .padding(5.dp)
                    .size(18.dp)
                    .align(Alignment.TopStart)
                    .clip(CircleShape)
                    .background(
                        if (selected) Color(0xFF0A84FF) else Color.White.copy(alpha = 0.20f),
                        CircleShape,
                    )
                    .then(
                        if (selected) Modifier else Modifier.border(
                            1.dp,
                            Color.White.copy(alpha = 0.88f),
                            CircleShape,
                        )
                    ),
                contentAlignment = Alignment.Center,
            ) {
                if (selected) {
                    Icon(
                        painter = painterResource(R.drawable.ic_check),
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(12.dp),
                    )
                }
            }
        }
    }
}

@Preview
@Composable
private fun PhotoGridPreview() {
    AppTheme {
        Scaffold {
            PhotoGallery(
                modifier = Modifier.padding(it),
                photos = listOf(
                    PhotoTile("", PhotoType.JPEG, "1"),
                    PhotoTile("", PhotoType.MP4, "2"),
                    PhotoTile("", PhotoType.MP4, "3"),
                    PhotoTile("", PhotoType.JPEG, "4"),
                    PhotoTile("", PhotoType.JPEG, "5"),
                    PhotoTile("", PhotoType.MP4, "6"),
                ),
                albumName = null,
                multiSelectionState = MultiSelectionState(
                    allItems = listOf("1", "2", "3"),
                ),
                onOpenPhoto = {},
                onDelete = {},
                onExport = {},
                onImportChoice = {},
                additionalMultiSelectionActions = {},
            )
        }
    }
}

@Preview
@Composable
private fun PhotoGridPreviewWithSelection() {
    AppTheme {
        Scaffold {
            PhotoGallery(
                modifier = Modifier.padding(it),
                photos = listOf(
                    PhotoTile("", PhotoType.JPEG, "1"),
                    PhotoTile("", PhotoType.MP4, "2"),
                    PhotoTile("", PhotoType.MP4, "3"),
                    PhotoTile("", PhotoType.JPEG, "4"),
                    PhotoTile("", PhotoType.JPEG, "5"),
                    PhotoTile("", PhotoType.MP4, "6"),
                ),
                albumName = null,
                multiSelectionState = MultiSelectionState(
                    allItems = listOf("1", "2", "3"),
                ).apply {
                    selectItem("2")
                    selectItem("3")
                },
                onOpenPhoto = {},
                onDelete = {},
                onExport = {},
                onImportChoice = {},
                additionalMultiSelectionActions = {},
            )
        }
    }
}

private fun formatVideoDuration(durationMs: Long): String {
    val totalSeconds = (durationMs / 1000L).coerceAtLeast(0L)
    val seconds = totalSeconds % 60L
    val totalMinutes = totalSeconds / 60L
    val minutes = totalMinutes % 60L
    val hours = totalMinutes / 60L
    return if (hours > 0L) {
        "%02d:%02d:%02d".format(Locale.ROOT, hours, minutes, seconds)
    } else {
        "%02d:%02d".format(Locale.ROOT, totalMinutes, seconds)
    }
}
