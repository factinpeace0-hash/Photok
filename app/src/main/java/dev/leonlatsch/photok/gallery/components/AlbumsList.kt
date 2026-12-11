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

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.item
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import dev.leonlatsch.photok.R
import dev.leonlatsch.photok.gallery.albums.domain.model.SpecialAlbums
import dev.leonlatsch.photok.gallery.albums.ui.compose.AlbumCover
import dev.leonlatsch.photok.gallery.albums.ui.compose.AlbumItem
import dev.leonlatsch.photok.main.ui.navigation.FirstLaunchStaggeredItem
import dev.leonlatsch.photok.transcoding.compose.model.EncryptedImageRequestData
import dev.leonlatsch.photok.transcoding.compose.rememberEncryptedImagePainter
import dev.leonlatsch.photok.transcoding.compose.rememberEncryptedImageSizeResolver
import dev.leonlatsch.photok.ui.theme.AppTheme
import dev.leonlatsch.photok.ui.theme.Dimens

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun AlbumsList(
    albums: List<AlbumItem>,
    onAlbumClicked: (String) -> Unit,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(),
    listState: LazyListState = rememberLazyListState(),
    animateInitialItems: Boolean = false,
    multiSelectionState: MultiSelectionState? = null,
    moreAlbums: List<AlbumItem> = emptyList(),
    othersAlbums: List<AlbumItem> = emptyList(),
    othersPreviewCovers: List<AlbumCover> = emptyList(),
    showOthersCollection: Boolean = true,
    onOpenOthers: () -> Unit = {},
    onAlbumMove: ((String, String) -> Unit)? = null,
) {
    val reorderableIds = remember(albums, moreAlbums) {
        (albums + moreAlbums).mapTo(mutableSetOf()) { it.id }
    }
    LazyColumn(
        state = listState,
        contentPadding = contentPadding,
        verticalArrangement = Arrangement.spacedBy(Dimens.spacingSmall),
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = Dimens.spacingLarge),
    ) {
        itemsIndexed(
            items = albums,
            key = { _, album -> album.id },
            contentType = { _, _ -> "album_list_item" },
        ) { index, album ->
            FirstLaunchStaggeredItem(index = index, enabled = animateInitialItems) {
                AlbumListItem(
                    album = album,
                    onAlbumClicked = onAlbumClicked,
                    modifier = Modifier.animateItem(),
                    multiSelectionState = multiSelectionState,
                    listState = listState,
                    reorderableAlbumIds = reorderableIds,
                    onAlbumMove = onAlbumMove,
                )
            }
        }

        if (moreAlbums.isNotEmpty()) {
            item(key = "more_albums_header", contentType = "section_header") {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(9.dp),
                ) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    Text(
                        text = stringResource(R.string.gallery_albums_more),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        letterSpacing = 0.35.dp.value.sp,
                        modifier = Modifier.padding(horizontal = 2.dp),
                    )
                }
            }
            itemsIndexed(
                items = moreAlbums,
                key = { _, album -> album.id },
                contentType = { _, _ -> "album_list_item" },
            ) { index, album ->
                FirstLaunchStaggeredItem(
                    index = albums.size + index,
                    enabled = animateInitialItems,
                ) {
                    AlbumListItem(
                        album = album,
                        onAlbumClicked = onAlbumClicked,
                        modifier = Modifier.animateItem(),
                        multiSelectionState = multiSelectionState,
                        listState = listState,
                        reorderableAlbumIds = reorderableIds,
                        onAlbumMove = onAlbumMove,
                    )
                }
            }
        }

        if (showOthersCollection) {
            item(key = "others_collection", contentType = "album_collection") {
                OthersCollectionListItem(
                    albumCount = othersAlbums.size,
                    previewCovers = othersPreviewCovers,
                    onClick = onOpenOthers,
                )
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun AlbumListItem(
    album: AlbumItem,
    onAlbumClicked: (String) -> Unit,
    modifier: Modifier = Modifier,
    multiSelectionState: MultiSelectionState? = null,
    listState: LazyListState? = null,
    reorderableAlbumIds: Set<String> = emptySet(),
    onAlbumMove: ((String, String) -> Unit)? = null,
) {
    val isSelected = multiSelectionState?.selectedItems?.contains(album.id) == true
    val cornerRadius = 18.dp
    val contentPadding = Dimens.spacingSmall
    val imageCornerRadius = cornerRadius - contentPadding
    val shape = RoundedCornerShape(cornerRadius)

    Surface(
        tonalElevation = 6.dp,
        shape = shape,
        modifier = modifier
            .clip(shape)
            .combinedClickable(
                onClick = {
                    if (multiSelectionState?.isActive?.value == true) {
                        if (isSelected) multiSelectionState.deselectItem(album.id)
                        else multiSelectionState.selectItem(album.id)
                    } else {
                        onAlbumClicked(album.id)
                    }
                },
                onLongClick = {
                    multiSelectionState?.let { state ->
                        if (!state.isActive.value) state.startSelection()
                        if (album.id in state.selectedItems) state.deselectItem(album.id)
                        else state.selectItem(album.id)
                    }
                },
            )
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(contentPadding),
            modifier = Modifier.padding(contentPadding),
        ) {
            val contentModifier = Modifier
                .width(80.dp)
                .aspectRatio(1f)
                .clip(RoundedCornerShape(imageCornerRadius))

            AlbumCoverPreview(
                cover = album.albumCover,
                contentDescription = album.name,
                modifier = contentModifier,
            )

            Column(modifier = Modifier.weight(1f)) {
                Text(text = album.name)
                val subtitle = if (album.itemCount == 0) {
                    stringResource(R.string.gallery_albums_empty_album)
                } else {
                    album.itemCount.toString()
                }
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.outline,
                )
            }

            if (isSelected) {
                Text(
                    text = "✓",
                    color = MaterialTheme.colorScheme.primary,
                    style = MaterialTheme.typography.titleLarge,
                )
            }

            if (onAlbumMove != null &&
                listState != null &&
                album.id != SpecialAlbums.FAVOURITES_UUID
            ) {
                AlbumListDragHandle(
                    albumId = album.id,
                    listState = listState,
                    reorderableAlbumIds = reorderableAlbumIds,
                    onAlbumMove = onAlbumMove,
                )
            }
        }
    }
}

@Composable
private fun AlbumListDragHandle(
    albumId: String,
    listState: LazyListState,
    reorderableAlbumIds: Set<String>,
    onAlbumMove: (String, String) -> Unit,
) {
    val onMove by rememberUpdatedState(onAlbumMove)
    Box(
        modifier = Modifier
            .size(34.dp)
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.8f))
            .pointerInput(albumId, reorderableAlbumIds) {
                var dragPosition = Offset.Zero
                var lastTargetId: String? = null

                detectDragGesturesAfterLongPress(
                    onDragStart = { start ->
                        val item = listState.layoutInfo.visibleItemsInfo
                            .firstOrNull { it.key == albumId }
                        dragPosition = item?.let {
                            Offset(start.x, it.offset + start.y)
                        } ?: start
                        lastTargetId = null
                    },
                    onDrag = { change, dragAmount ->
                        dragPosition += dragAmount
                        val targetId = listState.layoutInfo.visibleItemsInfo
                            .firstOrNull { item ->
                                val id = item.key as? String
                                id in reorderableAlbumIds &&
                                    dragPosition.y >= item.offset &&
                                    dragPosition.y < item.offset + item.size
                            }
                            ?.key as? String

                        if (targetId != null && targetId != albumId && targetId != lastTargetId) {
                            onMove(albumId, targetId)
                            lastTargetId = targetId
                        }
                        change.consume()
                    },
                    onDragEnd = { lastTargetId = null },
                    onDragCancel = { lastTargetId = null },
                )
            },
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = "⠿",
            color = MaterialTheme.colorScheme.onSurface,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
        )
    }
}

@Composable
private fun OthersCollectionListItem(
    albumCount: Int,
    previewCovers: List<AlbumCover>,
    onClick: () -> Unit,
) {
    Surface(
        tonalElevation = 6.dp,
        shape = RoundedCornerShape(18.dp),
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Dimens.spacingSmall),
            modifier = Modifier.padding(Dimens.spacingSmall),
        ) {
            Box(
                modifier = Modifier
                    .size(80.dp)
                    .clip(RoundedCornerShape(12.dp)),
            ) {
                Column(
                    modifier = Modifier.fillMaxSize(),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    repeat(2) { row ->
                        Row(
                            modifier = Modifier.weight(1f),
                            horizontalArrangement = Arrangement.spacedBy(2.dp),
                        ) {
                            repeat(2) { column ->
                                val index = row * 2 + column
                                AlbumCoverPreview(
                                    cover = previewCovers.getOrNull(index),
                                    contentDescription = null,
                                    modifier = Modifier
                                        .weight(1f)
                                        .fillMaxSize()
                                        .clip(RoundedCornerShape(5.dp)),
                                )
                            }
                        }
                    }
                }
            }

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(R.string.gallery_albums_others),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    text = stringResource(R.string.gallery_albums_others_count, albumCount),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.outline,
                )
            }
            Icon(
                painter = painterResource(R.drawable.ic_folder),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(22.dp),
            )
        }
    }
}

@Preview(showBackground = true)
@Composable
private fun AlbumsContentPreviewList() {
    AppTheme {
        AlbumsList(
            albums = listOf(
                AlbumItem(id = "1", name = "Album 1", itemCount = 10),
                AlbumItem(id = "2", name = "Album 2", itemCount = 20),
                AlbumItem(id = "3", name = "Album 3", itemCount = 30),
                AlbumItem(id = "4", name = "Album 4", itemCount = 40),
                AlbumItem(id = "5", name = "Album 5", itemCount = 50),
            ),
            onAlbumClicked = {},
        )
    }
}
