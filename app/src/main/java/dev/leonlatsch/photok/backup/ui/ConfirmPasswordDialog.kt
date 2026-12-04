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

package dev.leonlatsch.photok.backup.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.tooling.preview.PreviewLightDark
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.leonlatsch.photok.R
import dev.leonlatsch.photok.ui.components.DialogViewModelStoreOwner
import dev.leonlatsch.photok.ui.components.GlassPopupActionButton
import dev.leonlatsch.photok.ui.components.GlassPopupDialog
import dev.leonlatsch.photok.ui.components.PasswordField
import dev.leonlatsch.photok.ui.theme.AppTheme

@Composable
fun ConfirmPasswordDialog(
    visible: Boolean,
    subtitle: String? = null,
    onSuccess: () -> Unit,
    onDismissRequest: () -> Unit,
    nativeStyle: Boolean = false,
) {
    if (visible) {
        DialogViewModelStoreOwner {
            val viewModel = hiltViewModel<ConfirmpasswordViewModel>()
            val uiState by viewModel.uiState.collectAsStateWithLifecycle()

            LaunchedEffect(uiState.success) {
                if (uiState.success) {
                    onSuccess()
                    onDismissRequest()
                }
            }

            Content(
                uiState = uiState,
                subtitle = subtitle,
                handleUiEvent = viewModel::handleUiEvent,
                onDismissRequest = onDismissRequest,
                nativeStyle = nativeStyle,
            )
        }
    }
}

@Composable
private fun Content(
    uiState: ConfirmPasswordUiState,
    subtitle: String? = null,
    handleUiEvent: (ConfirmPasswordUiEvent) -> Unit,
    onDismissRequest: () -> Unit,
    nativeStyle: Boolean,
) {
    GlassPopupDialog(
        visible = true,
        onDismissRequest = onDismissRequest,
        nativeStyle = nativeStyle,
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier
                .fillMaxWidth()
                .padding(22.dp),
        ) {
            Text(
                text = stringResource(R.string.setup_confirm_password),
                style = MaterialTheme.typography.titleLarge,
            )

            Column(
                verticalArrangement = Arrangement.spacedBy(12.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                if (subtitle != null) {
                    Text(text = subtitle)
                }

                PasswordField(
                    value = uiState.password,
                    onValueChange = { handleUiEvent(ConfirmPasswordUiEvent.PasswordValueChange(it)) },
                    label = stringResource(R.string.common_password),
                    error = uiState.error,
                    imeAction = ImeAction.Done,
                    onDone = { handleUiEvent(ConfirmPasswordUiEvent.ConfirmPassword) },
                )
            }

            Row(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth(),
            ) {
                GlassPopupActionButton(
                    onClick = onDismissRequest,
                    enabled = !uiState.loading,
                    modifier = Modifier.weight(1f),
                ) {
                    Text(stringResource(R.string.common_cancel))
                }
                GlassPopupActionButton(
                    onClick = { handleUiEvent(ConfirmPasswordUiEvent.ConfirmPassword) },
                    enabled = uiState.password.isNotEmpty() && !uiState.loading,
                    primary = true,
                    modifier = Modifier.weight(1f),
                ) {
                    Text(stringResource(R.string.common_ok))
                }
            }
        }
    }
}
@PreviewLightDark
@Composable
private fun Preview() {
    AppTheme {
        Content(
            uiState = ConfirmPasswordUiState(password = "asd"),
            subtitle = "Subtitle",
            handleUiEvent = {},
            onDismissRequest = {},
            nativeStyle = false,
        )
    }
}
