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

package dev.leonlatsch.photok.gallery.ui.importing

import android.app.Activity
import android.content.DialogInterface
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.MediaStore
import android.content.ContentResolver
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.documentfile.provider.DocumentFile
import android.app.RecoverableSecurityException
import android.view.View
import androidx.fragment.app.setFragmentResult
import androidx.fragment.app.viewModels
import androidx.lifecycle.lifecycleScope
import dagger.hilt.android.AndroidEntryPoint
import dev.leonlatsch.photok.R
import dev.leonlatsch.photok.model.repositories.ImportSource
import dev.leonlatsch.photok.review.InAppReview
import dev.leonlatsch.photok.review.ReviewTrigger
import dev.leonlatsch.photok.uicomponnets.base.processdialogs.BaseProcessBottomSheetDialogFragment
import dev.leonlatsch.photok.uicomponnets.base.processdialogs.ProcessState
import kotlinx.coroutines.launch
import javax.inject.Inject


/**
 * Process Fragment to import photos.
 * Uses [ImportViewModel] for the process.
 *
 * @since 1.0.0
 * @author Leon Latsch
 */
@AndroidEntryPoint
class ImportBottomSheetDialogFragment : BaseProcessBottomSheetDialogFragment<Uri>() {

    override val processingLabelTextResource = R.string.import_importing
    override val canAbort = true
    override val itemSource: List<Uri> by lazy {
        @Suppress("DEPRECATION")
        requireArguments().getParcelableArrayList(ARG_URIS)!!
    }

    override val viewModel: ImportViewModel by viewModels()

    @Inject
    lateinit var inAppReview: InAppReview

    private var pendingNonMediaDeletionSucceeded = true
    private var legacyDeleteQueue: List<Uri>? = null
    private var legacyDeleteSucceeded = true

    private val sourceDeleteLauncher = registerForActivityResult(
        ActivityResultContracts.StartIntentSenderForResult(),
    ) { result ->
        val remainingLegacyUris = legacyDeleteQueue
        if (remainingLegacyUris != null) {
            legacyDeleteQueue = null
            if (result.resultCode != Activity.RESULT_OK) {
                legacyDeleteSucceeded = false
            }
            deleteLegacySourceUris(remainingLegacyUris)
        } else {
            viewModel.completeSourceDelete(
                result.resultCode == Activity.RESULT_OK && pendingNonMediaDeletionSucceeded,
            )
            pendingNonMediaDeletionSucceeded = true
        }
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        lifecycleScope.launch {
            viewModel.reviewTrigger.collect {
                inAppReview.requestInAppReview(requireActivity(), ReviewTrigger.Import)
            }
        }
        lifecycleScope.launch {
            viewModel.sourceDeleteRequests.collect(::requestSourceDeletion)
        }
    }

    private fun requestSourceDeletion(sourceUris: List<Uri>) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val mediaStoreUris = LinkedHashSet<Uri>()
            var otherUrisSucceeded = true

            sourceUris.distinct().forEach { sourceUri ->
                val mediaStoreUri = resolveMediaStoreUri(sourceUri)
                if (mediaStoreUri != null) {
                    mediaStoreUris += mediaStoreUri
                } else if (!deleteDocumentUri(sourceUri)) {
                    otherUrisSucceeded = false
                }
            }

            if (mediaStoreUris.isEmpty()) {
                viewModel.completeSourceDelete(otherUrisSucceeded)
                return
            }

            pendingNonMediaDeletionSucceeded = otherUrisSucceeded
            runCatching {
                MediaStore.createDeleteRequest(
                    requireContext().contentResolver,
                    mediaStoreUris.toList(),
                )
            }.onSuccess { request ->
                sourceDeleteLauncher.launch(
                    IntentSenderRequest.Builder(request.intentSender).build(),
                )
            }.onFailure {
                pendingNonMediaDeletionSucceeded = true
                viewModel.completeSourceDelete(false)
            }
        } else {
            legacyDeleteSucceeded = true
            deleteLegacySourceUris(sourceUris.distinct())
        }
    }

    private fun resolveMediaStoreUri(sourceUri: Uri): Uri? {
        if (sourceUri.scheme != "content") return null
        if (sourceUri.authority == MediaStore.AUTHORITY) return sourceUri
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return null

        return runCatching {
            MediaStore.getMediaUri(requireContext(), sourceUri)
        }.getOrNull()
    }

    private fun deleteLegacySourceUris(sourceUris: List<Uri>) {
        val resolver = requireContext().contentResolver
        sourceUris.forEachIndexed { index, sourceUri ->
            try {
                val deleted = if (sourceUri.authority == MediaStore.AUTHORITY) {
                    resolver.delete(sourceUri, null, null) > 0
                } else {
                    DocumentFile.fromSingleUri(requireContext(), sourceUri)?.delete() == true
                }
                if (!deleted) legacyDeleteSucceeded = false
            } catch (recoverable: RecoverableSecurityException) {
                // Android 10 exposes per-item user consent through RecoverableSecurityException.
                // Resume the remaining list after the system confirmation returns.
                legacyDeleteQueue = sourceUris.drop(index + 1)
                sourceDeleteLauncher.launch(
                    IntentSenderRequest.Builder(recoverable.userAction.actionIntent.intentSender).build(),
                )
                return
            } catch (_: Exception) {
                legacyDeleteSucceeded = false
            }
        }

        viewModel.completeSourceDelete(legacyDeleteSucceeded)
        legacyDeleteSucceeded = true
    }

    private fun deleteDocumentUri(sourceUri: Uri): Boolean = runCatching {
        if (sourceUri.authority == MediaStore.AUTHORITY) {
            requireContext().contentResolver.delete(sourceUri, null, null) > 0
        } else {
            DocumentFile.fromSingleUri(requireContext(), sourceUri)?.delete() == true
        }
    }.getOrDefault(false)

    override fun onDismiss(dialog: DialogInterface) {
        super.onDismiss(dialog)
        if (viewModel.processState == ProcessState.FINISHED && activity?.isChangingConfigurations != true) {
            setFragmentResult(REQUEST_KEY_IMPORT_FINISHED, Bundle())
        }
    }

    override fun prepareViewModel(items: List<Uri>?) {
        viewModel.albumUUID = requireArguments().getString(ARG_ALBUM_UUID)
        viewModel.importSource = ImportSource.valueOf(requireArguments().getString(ARG_IMPORT_SOURCE)!!)
        super.prepareViewModel(items?.reversed()) // Reverse list to keep order in system gallery
    }

    companion object {
        const val REQUEST_KEY_IMPORT_FINISHED = "import_finished"

        private const val ARG_URIS = "uris"
        private const val ARG_ALBUM_UUID = "album_uuid"
        private const val ARG_IMPORT_SOURCE = "import_source"

        fun newInstance(
            uris: List<Uri>,
            albumUUID: String? = null,
            importSource: ImportSource,
        ): ImportBottomSheetDialogFragment = ImportBottomSheetDialogFragment().apply {
            arguments = Bundle().apply {
                putParcelableArrayList(ARG_URIS, ArrayList(uris))
                putString(ARG_ALBUM_UUID, albumUUID)
                putString(ARG_IMPORT_SOURCE, importSource.name)
            }
        }
    }
}