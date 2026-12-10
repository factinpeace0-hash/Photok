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

import android.text.Html

import android.view.HapticFeedbackConstants

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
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
    title: String? = null,
    confirmLabel: String? = null,
    dismissLabel: String? = null,
) {
    val hapticView = LocalView.current
    val readableText = remember(text) { Html.fromHtml(text, Html.FROM_HTML_MODE_LEGACY).toString() }
    GlassPopupDialog(
        visible = show,
        onDismissRequest = onDismissRequest,
        modifier = modifier,
        nativeStyle = nativeStyle,
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(18.dp),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp, vertical = 25.dp),
        ) {
            if (title != null) {
                Text(
                    text = title,
                    fontSize = 23.sp,
                    fontWeight = FontWeight.SemiBold,
                )
            }

            Text(text = readableText)

            Column(
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                GlassPopupActionButton(
                    onClick = {
                        hapticView.performHapticFeedback(HapticFeedbackConstants.CONFIRM)
                        onConfirm()
                        onDismissRequest()
                    },
                    modifier = Modifier.fillMaxWidth(),
                    primary = true,
                ) {
                    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                        Text(text = confirmLabel ?: stringResource(R.string.common_yes))
                    }
                }
                GlassPopupActionButton(
                    onClick = {
                        hapticView.performHapticFeedback(HapticFeedbackConstants.REJECT)
                        onDismissRequest()
                    },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                        Text(text = dismissLabel ?: stringResource(R.string.common_no))
                    }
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
