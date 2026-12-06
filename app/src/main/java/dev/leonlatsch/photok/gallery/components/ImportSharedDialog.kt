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

import android.net.Uri
import androidx.activity.compose.LocalActivity
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.res.stringResource
import androidx.fragment.app.FragmentActivity
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.leonlatsch.photok.R
import dev.leonlatsch.photok.gallery.ui.importing.ImportViewModel
import dev.leonlatsch.photok.gallery.ui.importing.SharedUrisStore
import dev.leonlatsch.photok.model.repositories.ImportSource
import dev.leonlatsch.photok.ui.components.ConfirmationDialog
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import javax.inject.Inject

data class ImportSharedUiState(
    val sharedUris: List<Uri> = emptyList(),
)

sealed interface ImportSharedUiEvent {
    data object ClearSharedUris : ImportSharedUiEvent
}

@HiltViewModel
class ImportSharedViewModel @Inject constructor(
    private val sharedUrisStore: SharedUrisStore
) : ViewModel() {

    val uiState = sharedUrisStore.observeSharedUris().map { uris ->
        ImportSharedUiState(
            sharedUris = uris,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(), ImportSharedUiState())

    fun handleUiEvent(event: ImportSharedUiEvent) {
        when (event) {
            is ImportSharedUiEvent.ClearSharedUris -> sharedUrisStore.reset()
        }
    }
}

@Composable
fun ImportSharedDialog() {
    val viewModel = hiltViewModel<ImportSharedViewModel>()

    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val handleUiEvent = viewModel::handleUiEvent

    val fragmentActivity = LocalActivity.current as? FragmentActivity ?: return
    val importViewModel = hiltViewModel<ImportViewModel>(viewModelStoreOwner = fragmentActivity)
    val importProgress by importViewModel.importProgress.collectAsStateWithLifecycle()

    ConfirmationDialog(
        show = uiState.sharedUris.isNotEmpty() && !importProgress.isRunning,
        text = stringResource(R.string.import_sharted_question, uiState.sharedUris.size),
        onDismissRequest = { handleUiEvent(ImportSharedUiEvent.ClearSharedUris) },
        onConfirm = {
            importViewModel.startImport(
                uris = uiState.sharedUris,
                albumUUID = null,
                importSource = ImportSource.Share,
            )
            handleUiEvent(ImportSharedUiEvent.ClearSharedUris)
        }
    )
}