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

package dev.leonlatsch.photok.gallery.albums.ui

import dev.leonlatsch.photok.gallery.albums.domain.DisplayMode
import dev.leonlatsch.photok.gallery.albums.domain.model.Album
import dev.leonlatsch.photok.gallery.albums.domain.model.SpecialAlbums
import dev.leonlatsch.photok.gallery.albums.ui.compose.AlbumsUiState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AlbumUiStateFactoryTest {

    private val factory = AlbumUiStateFactory()

    @Test
    fun `favorites plus five albums are featured and the remaining albums are grouped`() {
        val albums = listOf(
            album(SpecialAlbums.FAVOURITES_UUID, "Favourite", 0),
            album("a1", "Album 1", 100),
            album("a2", "Album 2", 200),
            album("a3", "Album 3", 300),
            album("a4", "Album 4", 400),
            album("a5", "Album 5", 500),
            album("a6", "Album 6", 600),
            album("a7", "Album 7", 700),
            album("a8", "Album 8", 800),
        )

        val state = factory.create(
            albums = albums,
            showCreateDialog = false,
            displayMode = DisplayMode.Grid,
            albumOrder = listOf("a2", "a1", "a3", "a4", "a5", "a6", "a7", "a8"),
            otherAlbumIds = setOf("a7"),
        ) as AlbumsUiState.Content

        assertEquals(
            listOf(SpecialAlbums.FAVOURITES_UUID, "a2", "a1", "a3", "a4", "a5"),
            state.featuredAlbums.map { it.id },
        )
        assertEquals(listOf("a6", "a8"), state.moreAlbums.map { it.id })
        assertEquals(listOf("a7"), state.othersAlbums.map { it.id })
        assertEquals(
            listOf("a2", "a1", "a3", "a4", "a5", "a6", "a7", "a8"),
            state.allRegularAlbums.map { it.id },
        )
        assertEquals(6, state.featuredAlbums.size)
        assertEquals("Favourite", state.featuredAlbums.first().name)
    }

    @Test
    fun `favorite cannot be hidden inside Others even if a stale preference contains it`() {
        val state = factory.create(
            albums = listOf(
                album(SpecialAlbums.FAVOURITES_UUID, "Favourite", 0),
                album("a1", "Album 1", 1),
            ),
            showCreateDialog = false,
            displayMode = DisplayMode.Grid,
            otherAlbumIds = setOf(SpecialAlbums.FAVOURITES_UUID),
        ) as AlbumsUiState.Content

        assertEquals(SpecialAlbums.FAVOURITES_UUID, state.featuredAlbums.first().id)
        assertTrue(state.othersAlbums.isEmpty())
    }

    private fun album(uuid: String, name: String, modifiedAt: Long) = Album(
        uuid = uuid,
        name = name,
        modifiedAt = modifiedAt,
        files = emptyList(),
    )
}
