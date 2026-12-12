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
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import dev.leonlatsch.photok.R
import dev.leonlatsch.photok.gallery.albums.ui.compose.AlbumItem
import dev.leonlatsch.photok.main.ui.navigation.FirstLaunchStaggeredItem
import dev.leonlatsch.photok.transcoding.compose.model.EncryptedImageRequestData
import dev.leonlatsch.photok.transcoding.compose.rememberEncryptedImagePainter
import dev.leonlatsch.photok.transcoding.compose.rememberEncryptedImageSizeResolver
import dev.leonlatsch.photok.ui.theme.AppTheme
import kotlinx.coroutines.launch

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun AlbumsGrid(
    albums: List<AlbumItem>,
    onAlbumClicked: (String) -> Unit,
    onAlbumOrderChanged: (List<String>) -> Unit = {},
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(),
    gridState: LazyGridState = rememberLazyGridState(),
    animateInitialItems: Boolean = false,
    multiSelectionState: MultiSelectionState? = null,
) {
    val orderedAlbums = remember(albums) { mutableStateListOf<AlbumItem>().apply { addAll(albums) } }
    val scope = rememberCoroutineScope()
    var draggedAlbumId by remember { mutableStateOf<String?>(null) }
    val topAlbums = orderedAlbums.take(4)
    val moreAlbums = orderedAlbums.drop(4)

    LazyVerticalGrid(
        columns = GridCells.Fixed(3),
        modifier = modifier
            .fillMaxWidth()
            .pointerInput(orderedAlbums, multiSelectionState?.isActive?.value) {
                detectDragGesturesAfterLongPress(
                    onDragStart = { position ->
                        val item = gridState.layoutInfo.visibleItemsInfo.firstOrNull { info ->
                            val left = info.offset.x
                            val top = info.offset.y
                            position.x >= left && position.x <= left + info.size.width &&
                                position.y >= top && position.y <= top + info.size.height &&
                                info.key is String
                        }
                        draggedAlbumId = item?.key as? String
                    },
                    onDrag = { change, _ ->
                        when {
                            change.position.y < 72f -> scope.launch { gridState.scroll { scrollBy(-20f) } }
                            change.position.y > size.height - 72f -> scope.launch { gridState.scroll { scrollBy(20f) } }
                        }
                        val sourceId = draggedAlbumId ?: return@detectDragGesturesAfterLongPress
                        val target = gridState.layoutInfo.visibleItemsInfo.firstOrNull { info ->
                            val left = info.offset.x
                            val top = info.offset.y
                            change.position.x >= left && change.position.x <= left + info.size.width &&
                                change.position.y >= top && change.position.y <= top + info.size.height &&
                                info.key is String
                        } ?: return@detectDragGesturesAfterLongPress
                        val targetId = target.key as String
                        val from = orderedAlbums.indexOfFirst { it.id == sourceId }
                        val to = orderedAlbums.indexOfFirst { it.id == targetId }
                        if (from >= 0 && to >= 0 && from != to) {
                            val moving = orderedAlbums.removeAt(from)
                            orderedAlbums.add(to, moving)
                            change.consume()
                        }
                    },
                    onDragEnd = {
                        draggedAlbumId = null
                        onAlbumOrderChanged(orderedAlbums.map { it.id })
                    },
                    onDragCancel = { draggedAlbumId = null },
                )
            },
        state = gridState,
        contentPadding = contentPadding,
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        items(
            items = topAlbums,
            key = { it.id },
            contentType = { "album_tile" },
        ) { album ->
            val index = orderedAlbums.indexOfFirst { it.id == album.id }
            FirstLaunchStaggeredItem(index = index, enabled = animateInitialItems) {
                AlbumTile(
                    album = album,
                    onAlbumClicked = onAlbumClicked,
                    multiSelectionState = multiSelectionState,
                    modifier = Modifier.animateItem(),
                )
            }
        }

        if (moreAlbums.isNotEmpty()) {
            item(
                key = "more_albums_header",
                span = { GridItemSpan(maxLineSpan) },
                contentType = "album_section_header",
            ) {
                Text(
                    text = "More Albums",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 12.dp, top = 18.dp, bottom = 4.dp),
                )
            }
            items(
                items = moreAlbums,
                key = { it.id },
                contentType = { "album_tile" },
            ) { album ->
                val index = orderedAlbums.indexOfFirst { it.id == album.id }
                FirstLaunchStaggeredItem(index = index, enabled = animateInitialItems) {
                    AlbumTile(
                        album = album,
                        onAlbumClicked = onAlbumClicked,
                        multiSelectionState = multiSelectionState,
                        modifier = Modifier.animateItem(),
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun AlbumTile(
    album: AlbumItem,
    onAlbumClicked: (String) -> Unit,
    modifier: Modifier = Modifier,
    multiSelectionState: MultiSelectionState? = null,
) {
    val isSelected = multiSelectionState?.selectedItems?.contains(album.id) == true
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp, vertical = 8.dp)
            .combinedClickable(
                onClick = {
                    if (multiSelectionState?.isActive?.value == true) {
                        if (isSelected) multiSelectionState.deselectItem(album.id)
                        else multiSelectionState.selectItem(album.id)
                    } else onAlbumClicked(album.id)
                },
                onLongClick = {
                    multiSelectionState?.let { state ->
                        if (!state.isActive.value) state.startSelection()
                        if (album.id in state.selectedItems) state.deselectItem(album.id)
                        else state.selectItem(album.id)
                    }
                },
            ),
        verticalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(1.2f)
                .clip(MaterialTheme.shapes.medium),
        ) {
            val contentModifier = Modifier.fillMaxSize()
            if (album.albumCover == null || LocalInspectionMode.current) {
                Box(
                    modifier = contentModifier.background(MaterialTheme.colorScheme.surfaceVariant),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_folder),
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(42.dp),
                    )
                }
            } else {
                val requestData = remember(album) {
                    EncryptedImageRequestData.Thumbnail(
                        uuid = album.albumCover.uuid,
                        type = album.albumCover.type,
                    )
                }
                val sizeResolver = rememberEncryptedImageSizeResolver()
                Image(
                    painter = rememberEncryptedImagePainter(
                        data = requestData,
                        sizeResolver = sizeResolver,
                    ),
                    contentDescription = album.name,
                    modifier = contentModifier.then(sizeResolver),
                    contentScale = ContentScale.Crop,
                )
            }
            if (isSelected) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(7.dp)
                        .size(24.dp)
                        .background(MaterialTheme.colorScheme.primary, CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    Text("✓", color = Color.White, fontWeight = FontWeight.Bold)
                }
            }
        }
        Text(
            text = album.name,
            color = MaterialTheme.colorScheme.onSurface,
            style = MaterialTheme.typography.bodyMedium,
            maxLines = 2,
        )
        Text(
            text = album.itemCount.toString().ifEmpty { stringResource(R.string.common_empty) },
            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.72f),
            style = MaterialTheme.typography.bodySmall,
        )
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
            ),
            onAlbumClicked = {},
        )
    }
}
