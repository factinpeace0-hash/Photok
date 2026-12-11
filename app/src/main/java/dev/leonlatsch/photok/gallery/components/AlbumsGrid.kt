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

import androidx.compose.foundation.Image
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
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.item
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.res.colorResource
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

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun AlbumsGrid(
    albums: List<AlbumItem>,
    onAlbumClicked: (String) -> Unit,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(),
    gridState: LazyGridState = rememberLazyGridState(),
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
    LazyVerticalGrid(
        columns = GridCells.Fixed(3),
        modifier = modifier.fillMaxWidth(),
        state = gridState,
        contentPadding = contentPadding,
    ) {
        itemsIndexed(
            items = albums,
            key = { _, album -> album.id },
            contentType = { _, _ -> "album_tile" },
        ) { index, album ->
            FirstLaunchStaggeredItem(index = index, enabled = animateInitialItems) {
                AlbumTile(
                    album = album,
                    onAlbumClicked = onAlbumClicked,
                    modifier = Modifier.animateItem(),
                    multiSelectionState = multiSelectionState,
                    gridState = gridState,
                    reorderableAlbumIds = reorderableIds,
                    onAlbumMove = onAlbumMove,
                )
            }
        }

        if (moreAlbums.isNotEmpty()) {
            item(
                key = "more_albums_header",
                span = { GridItemSpan(maxLineSpan) },
                contentType = "section_header",
            ) {
                MoreAlbumsHeader()
            }

            itemsIndexed(
                items = moreAlbums,
                key = { _, album -> album.id },
                contentType = { _, _ -> "album_tile" },
            ) { index, album ->
                FirstLaunchStaggeredItem(
                    index = albums.size + index,
                    enabled = animateInitialItems,
                ) {
                    AlbumTile(
                        album = album,
                        onAlbumClicked = onAlbumClicked,
                        modifier = Modifier.animateItem(),
                        multiSelectionState = multiSelectionState,
                        gridState = gridState,
                        reorderableAlbumIds = reorderableIds,
                        onAlbumMove = onAlbumMove,
                    )
                }
            }
        }

        if (showOthersCollection) {
            item(
                key = "others_collection",
                contentType = "album_collection",
            ) {
                OthersCollectionGridTile(
                    albumCount = othersAlbums.size,
                    previewCovers = othersPreviewCovers,
                    onClick = onOpenOthers,
                )
            }
        }
    }
}

@Composable
private fun MoreAlbumsHeader() {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(9.dp),
    ) {
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        Text(
            text = stringResource(R.string.gallery_albums_more),
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
            letterSpacing = 0.35.dp.value.sp,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.padding(horizontal = 2.dp),
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun AlbumTile(
    album: AlbumItem,
    onAlbumClicked: (String) -> Unit,
    modifier: Modifier = Modifier,
    multiSelectionState: MultiSelectionState? = null,
    gridState: LazyGridState? = null,
    reorderableAlbumIds: Set<String> = emptySet(),
    onAlbumMove: ((String, String) -> Unit)? = null,
) {
    val isSelected = multiSelectionState?.selectedItems?.contains(album.id) == true
    Card(
        modifier = modifier
            .padding(12.dp)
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
        Box {
            val contentModifier = Modifier
                .fillMaxSize()
                .aspectRatio(1f)

            AlbumCoverPreview(
                cover = album.albumCover,
                contentDescription = album.name,
                modifier = contentModifier,
            )

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(32.dp)
                    .align(Alignment.BottomCenter)
                    .background(
                        Brush.verticalGradient(
                            listOf(Color.Transparent, colorResource(R.color.black_semi_transparent))
                        )
                    )
            )

            if (onAlbumMove != null &&
                gridState != null &&
                album.id != SpecialAlbums.FAVOURITES_UUID
            ) {
                AlbumGridDragHandle(
                    albumId = album.id,
                    gridState = gridState,
                    reorderableAlbumIds = reorderableAlbumIds,
                    onAlbumMove = onAlbumMove,
                    modifier = Modifier.align(Alignment.TopStart).padding(7.dp),
                )
            }

            if (isSelected) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(9.dp)
                        .size(25.dp)
                        .background(MaterialTheme.colorScheme.primary, CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    Text("✓", color = Color.White, fontWeight = FontWeight.Bold)
                }
            }

            Text(
                text = album.name,
                color = Color.White,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.Bold,
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(8.dp)
            )

            Text(
                text = album.itemCount.toString(),
                color = Color.White,
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(8.dp)
            )
        }
    }
}

@Composable
private fun AlbumGridDragHandle(
    albumId: String,
    gridState: LazyGridState,
    reorderableAlbumIds: Set<String>,
    onAlbumMove: (String, String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val onMove by rememberUpdatedState(onAlbumMove)
    Box(
        modifier = modifier
            .size(29.dp)
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.78f))
            .pointerInput(albumId, reorderableAlbumIds) {
                var dragPosition = Offset.Zero
                var lastTargetId: String? = null

                detectDragGesturesAfterLongPress(
                    onDragStart = { start ->
                        val item = gridState.layoutInfo.visibleItemsInfo
                            .firstOrNull { it.key == albumId }
                        dragPosition = item?.let {
                            Offset(it.offset.x + start.x, it.offset.y + start.y)
                        } ?: start
                        lastTargetId = null
                    },
                    onDrag = { change, dragAmount ->
                        dragPosition += dragAmount
                        val targetId = gridState.layoutInfo.visibleItemsInfo
                            .firstOrNull { item ->
                                val id = item.key as? String
                                id in reorderableAlbumIds &&
                                    dragPosition.x >= item.offset.x &&
                                    dragPosition.x < item.offset.x + item.size.width &&
                                    dragPosition.y >= item.offset.y &&
                                    dragPosition.y < item.offset.y + item.size.height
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
internal fun AlbumCoverPreview(
    cover: AlbumCover?,
    contentDescription: String?,
    modifier: Modifier = Modifier,
) {
    if (cover == null || LocalInspectionMode.current) {
        Box(
            modifier = modifier.background(MaterialTheme.colorScheme.surfaceVariant),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                painter = painterResource(R.drawable.ic_folder),
                contentDescription = contentDescription,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(38.dp),
            )
        }
    } else {
        val requestData = remember(cover) {
            EncryptedImageRequestData.Thumbnail(
                uuid = cover.uuid,
                type = cover.type,
            )
        }
        val sizeResolver = rememberEncryptedImageSizeResolver()
        Image(
            painter = rememberEncryptedImagePainter(
                data = requestData,
                sizeResolver = sizeResolver,
            ),
            contentDescription = contentDescription,
            modifier = modifier.then(sizeResolver),
            contentScale = ContentScale.Crop,
        )
    }
}

@Composable
private fun OthersCollectionGridTile(
    albumCount: Int,
    previewCovers: List<AlbumCover>,
    onClick: () -> Unit,
) {
    Card(
        modifier = Modifier
            .padding(12.dp)
            .clickable(onClick = onClick),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(1f)
                .padding(8.dp),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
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
                                        .clip(RoundedCornerShape(6.dp)),
                                )
                            }
                        }
                    }
                }
            }
            Text(
                text = stringResource(R.string.gallery_albums_others),
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
            )
            Text(
                text = stringResource(R.string.gallery_albums_others_count, albumCount),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
            )
        }
    }
}

@Preview(showBackground = true)
@Composable
private fun AlbumsContentPreview() {
    AppTheme {
        AlbumsGrid(
            albums = listOf(
                AlbumItem(id = "1", name = "Album 1", itemCount = 10),
                AlbumItem(id = "2", name = "Album 2", itemCount = 20),
                AlbumItem(id = "3", name = "Album 3", itemCount = 30),
                AlbumItem(id = "4", name = "Album 4", itemCount = 40),
                AlbumItem(id = "5", name = "Album 5", itemCount = 50),
                AlbumItem(id = "6", name = "Album 6", itemCount = 60),
            ),
            onAlbumClicked = {},
        )
    }
}
