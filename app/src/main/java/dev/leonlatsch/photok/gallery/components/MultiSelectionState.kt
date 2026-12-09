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

import androidx.activity.compose.BackHandler
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableStateSetOf
import androidx.compose.runtime.remember

@Composable
fun rememberMultiSelectionState(items: List<String>) = remember(items) {
    MultiSelectionState(items)
}

@Composable
fun MultiSelectionBackHandler(state: MultiSelectionState) {
    BackHandler(enabled = state.isActive.value) {
        state.cancelSelection()
    }
}

class MultiSelectionState(
    private val allItems: List<String>,
    private val keepActiveWhenEmpty: Boolean = false,
) {

    var isActive = mutableStateOf(false)
    val selectedItems = mutableStateSetOf<String>()
    val showMore = mutableStateOf(false)

    fun selectAll() {
        selectedItems.clear()
        selectedItems.addAll(allItems)
        isActive.value = selectedItems.isNotEmpty()
    }

    /**
     * Toggles a complete group of items. A partially selected group is completed;
     * an already fully selected group is cleared while selection mode stays active.
     */
    fun toggleItems(items: Collection<String>) {
        val validItems = items.filter { it in allItems }.toSet()
        if (validItems.isEmpty()) return

        if (validItems.all { it in selectedItems }) {
            selectedItems.removeAll(validItems)
        } else {
            selectedItems.addAll(validItems)
        }

        isActive.value = true
        showMore.value = false
    }

    fun setSelectedItems(items: Collection<String>) {
        selectedItems.clear()
        selectedItems.addAll(items.filter { it in allItems })
        isActive.value = true
    }

    fun clearSelectedItems() {
        selectedItems.clear()
        showMore.value = false
        isActive.value = true
    }

    fun startSelection() {
        isActive.value = allItems.isNotEmpty()
    }

    fun cancelSelection() {
        selectedItems.clear()
        showMore.value = false
        isActive.value = false
    }

    fun selectItem(uuid: String) {
        if (selectedItems.add(uuid)) {
            isActive.value = true
        }
    }

    fun deselectItem(uuid: String) {
        selectedItems.remove(uuid)
        if (selectedItems.isEmpty() && !keepActiveWhenEmpty) {
            isActive.value = false
        }
    }

    fun showMore() {
        showMore.value = true
    }

    fun dismissMore() {
        showMore.value = false
    }
}