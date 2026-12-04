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

package dev.leonlatsch.photok.ui.components

import android.view.HapticFeedbackConstants

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import dev.leonlatsch.photok.core.R
import dev.leonlatsch.photok.ui.theme.AppTheme

@Composable
fun ConfirmationDialog(
    show: Boolean,
    onDismissRequest: () -> Unit,
    text: String,
    onConfirm: () -> Unit,
    modifier: Modifier = Modifier,
    nativeStyle: Boolean = false,
) {
    val hapticView = LocalView.current
    GlassPopupDialog(
        visible = show,
        onDismissRequest = onDismissRequest,
        modifier = modifier,
        nativeStyle = nativeStyle,
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(22.dp),
            modifier = Modifier
                .fillMaxWidth()
                .padding(22.dp),
        ) {
            Text(text = text)

            Row(
                horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.End),
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth(),
            ) {
                GlassPopupActionButton(onClick = {
                    hapticView.performHapticFeedback(HapticFeedbackConstants.REJECT)
                    onDismissRequest()
                }) {
                    Text(text = stringResource(R.string.common_no))
                }
                GlassPopupActionButton(
                    onClick = {
                        hapticView.performHapticFeedback(HapticFeedbackConstants.CONFIRM)
                        onConfirm()
                        onDismissRequest()
                    },
                    primary = true,
                ) {
                    Text(text = stringResource(R.string.common_yes))
                }
            }
        }
    }
}

@Preview
@Composable
private fun ConfirmationDialogPreview() {
    AppTheme {
        ConfirmationDialog(
            show = true,
            onDismissRequest = {},
            text = "This is a simple example",
            onConfirm = {}
        )
    }
}
