package dev.leonlatsch.photok.gallery.components

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MultiSelectionStateTest {

    @Test
    fun toggleItems_selectsEveryItemInTheDateGroup() {
        val state = MultiSelectionState(listOf("photo-1", "photo-2", "photo-3"))
        state.startSelection()

        state.toggleItems(listOf("photo-1", "photo-2"))

        assertEquals(setOf("photo-1", "photo-2"), state.selectedItems.toSet())
        assertTrue(state.isActive.value)
    }

    @Test
    fun toggleItems_deselectsASelectedDateWithoutLeavingSelectionMode() {
        val state = MultiSelectionState(listOf("photo-1", "photo-2", "photo-3"))
        state.startSelection()
        state.toggleItems(listOf("photo-1", "photo-2"))

        state.toggleItems(listOf("photo-1", "photo-2"))

        assertTrue(state.selectedItems.isEmpty())
        assertTrue(state.isActive.value)
    }

    @Test
    fun toggleItems_completesPartiallySelectedDateAndIgnoresUnknownItems() {
        val state = MultiSelectionState(listOf("photo-1", "photo-2", "photo-3"))
        state.selectItem("photo-1")

        state.toggleItems(listOf("photo-1", "photo-2", "missing-photo"))

        assertEquals(setOf("photo-1", "photo-2"), state.selectedItems.toSet())
        assertTrue(state.isActive.value)
    }
}
