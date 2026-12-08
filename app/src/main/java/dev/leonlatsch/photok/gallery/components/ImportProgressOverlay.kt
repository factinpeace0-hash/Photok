/*
 * Copyright 2020–2026 Leon Latsch
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package dev.leonlatsch.photok.gallery.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import dev.leonlatsch.photok.R
import dev.leonlatsch.photok.core.R as CoreR
import dev.leonlatsch.photok.gallery.ui.importing.ImportProgressUiState
import dev.leonlatsch.photok.ui.components.GLASS_ENABLED
import dev.leonlatsch.photok.ui.components.GlassPopupSurface
import dev.leonlatsch.photok.ui.components.glassPopupBorder
import dev.leonlatsch.photok.ui.components.glassPopupContainerColor
import dev.leonlatsch.photok.ui.components.photokNavigationIndicatorGlass
import io.github.itshedimisawi.vitro.GlassBackdrop
import io.github.itshedimisawi.vitro.glassEffect
import io.github.itshedimisawi.vitro.rememberGlassEffectState
import kotlinx.coroutines.delay

@Composable
fun ImportProgressOverlay(
    state: ImportProgressUiState,
    backdrop: GlassBackdrop?,
    onMinimize: () -> Unit,
    onRestore: () -> Unit,
    onCancel: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    waitingForUnlock: Boolean = false,
    password: String = "",
    biometricAvailable: Boolean = false,
    passwordError: Boolean = false,
    onPasswordChanged: (String) -> Unit = {},
    onPasswordSubmit: () -> Unit = {},
    onBiometricUnlock: () -> Unit = {},
) {
    LaunchedEffect(state.isCompleted, state.isAborted, state.totalCount) {
        if (state.isCompleted || state.isAborted) {
            delay(1_700L)
            onDismiss()
        }
    }

    Box(modifier, contentAlignment = Alignment.Center) {
        AnimatedVisibility(
            visible = state.isMinimized,
            enter = fadeIn(tween(150)) + scaleIn(
                initialScale = 0.72f,
                animationSpec = spring(dampingRatio = 0.78f, stiffness = 430f),
            ),
            exit = fadeOut(tween(120)) + scaleOut(
                targetScale = 0.78f,
                animationSpec = tween(130),
            ),
        ) {
            val interactionSource = remember { MutableInteractionSource() }
            val glassState = if (GLASS_ENABLED && backdrop != null) rememberGlassEffectState() else null
            val indicatorTint = MaterialTheme.colorScheme.primary
            val glassMaterial = remember(indicatorTint) {
                photokNavigationIndicatorGlass(indicatorTint)
            }
            val surfaceModifier = if (GLASS_ENABLED && backdrop != null && glassState != null) {
                Modifier.glassEffect(
                    backdrop = backdrop,
                    glass = glassMaterial,
                    shape = CircleShape,
                    state = glassState,
                    interactionSource = interactionSource,
                )
            } else {
                Modifier
                    .background(glassPopupContainerColor(), CircleShape)
                    .border(glassPopupBorder(), CircleShape)
            }

            Box(
                modifier = Modifier
                    .size(58.dp)
                    .then(surfaceModifier)
                    .clip(CircleShape)
                    .clickable(
                        interactionSource = interactionSource,
                        indication = null,
                        onClick = onRestore,
                    ),
                contentAlignment = Alignment.Center,
            ) {
                Canvas(Modifier.fillMaxSize().padding(5.dp)) {
                    drawArc(
                        color = Color.White.copy(alpha = 0.20f),
                        startAngle = -90f,
                        sweepAngle = 360f,
                        useCenter = false,
                        style = Stroke(width = 2.5.dp.toPx(), cap = StrokeCap.Round),
                    )
                    drawArc(
                        color = Color(0xFFFF77A0),
                        startAngle = -90f,
                        sweepAngle = 360f * state.progress,
                        useCenter = false,
                        style = Stroke(width = 2.5.dp.toPx(), cap = StrokeCap.Round),
                    )
                }
                Icon(
                    painter = painterResource(R.drawable.ic_add),
                    contentDescription = stringResource(R.string.import_importing),
                    modifier = Modifier.size(22.dp),
                    tint = glassState?.contentColor ?: MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = "${state.importedCount}/${state.totalCount}",
                    modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 5.dp),
                    fontSize = 8.sp,
                    fontWeight = FontWeight.Bold,
                    color = glassState?.contentColor ?: MaterialTheme.colorScheme.onSurface,
                )
            }
        }

        AnimatedVisibility(
            visible = !state.isMinimized,
            enter = fadeIn(tween(180)) + scaleIn(
                initialScale = 0.90f,
                animationSpec = spring(dampingRatio = 0.72f, stiffness = 430f),
            ),
            exit = fadeOut(tween(130)) + scaleOut(
                targetScale = 0.95f,
                animationSpec = tween(130),
            ),
        ) {
            Box {
                GlassPopupSurface(
                    modifier = Modifier.width(208.dp).height(if (waitingForUnlock) 292.dp else 248.dp),
                    shape = RoundedCornerShape(25.dp),
                    blurRadius = 30.dp,
                ) {
                    Column(
                        modifier = Modifier.fillMaxSize().padding(top = 10.dp, bottom = 8.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        if (waitingForUnlock) {
                            SharePasswordComposer(
                                password = password,
                                biometricAvailable = biometricAvailable,
                                onPasswordChanged = onPasswordChanged,
                                onPasswordSubmit = onPasswordSubmit,
                                onBiometricUnlock = onBiometricUnlock,
                            )
                            if (passwordError) {
                                Text(
                                    text = "Incorrect password",
                                    color = MaterialTheme.colorScheme.error,
                                    fontSize = 10.sp,
                                    modifier = Modifier.padding(top = 3.dp),
                                )
                            }
                            Spacer(Modifier.height(9.dp))
                        }
                        AsyncImage(
                            model = state.currentUri,
                            contentDescription = null,
                            modifier = Modifier
                                .size(width = if (waitingForUnlock) 66.dp else 76.dp, height = if (waitingForUnlock) 86.dp else 132.dp)
                                .clip(RoundedCornerShape(25.dp))
                                .background(Color.Black.copy(alpha = 0.28f)),
                            contentScale = ContentScale.Crop,
                        )
                        Spacer(Modifier.height(9.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(7.dp)
                                    .clip(CircleShape)
                                    .background(
                                        when {
                                            state.isAborted || state.failuresCount > 0 -> MaterialTheme.colorScheme.error
                                            state.isCompleted -> Color(0xFF55D99A)
                                            else -> Color(0xFFFFB35C)
                                        },
                                    ),
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = when {
                                    waitingForUnlock -> stringResource(CoreR.string.share_waiting_for_unlock)
                                    state.isAborted -> stringResource(R.string.process_aborted)
                                    state.isRunning -> stringResource(R.string.import_importing)
                                    state.failuresCount > 0 -> stringResource(CoreR.string.common_error)
                                    state.isCompleted -> stringResource(CoreR.string.common_done)
                                    else -> stringResource(R.string.import_importing)
                                },
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                            )
                            Spacer(Modifier.weight(1f))
                            Text(
                                text = "${state.importedCount}/${state.totalCount}",
                                fontSize = 11.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Spacer(Modifier.height(8.dp))
                        LiquidProgressBar(
                            progress = state.progress,
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                        )
                        Spacer(Modifier.weight(1f))
                        if (state.isRunning) {
                            TextButton(
                                onClick = onCancel,
                                modifier = Modifier.align(Alignment.End).padding(end = 10.dp),
                            ) {
                                Text(stringResource(CoreR.string.common_cancel))
                            }
                        }
                    }
                }

                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(7.dp)
                        .size(28.dp)
                        .clip(CircleShape)
                        .background(Color.White.copy(alpha = 0.16f))
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = onMinimize,
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = "−",
                        fontSize = 19.sp,
                        color = MaterialTheme.colorScheme.onSurface,
                        lineHeight = 20.sp,
                    )
                }
            }
        }
    }
}
