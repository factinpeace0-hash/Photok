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

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import dev.leonlatsch.photok.R
import dev.leonlatsch.photok.gallery.components.MultiSelectionState
import dev.leonlatsch.photok.ui.components.GlassPopupSurface
import dev.leonlatsch.photok.ui.theme.AppTheme

@Composable
fun GlassCircleButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    highlighted: Boolean = false,
    content: @Composable BoxScope.() -> Unit,
) {
    val interactionSource = remember { MutableInteractionSource() }
    GlassPopupSurface(
        modifier = modifier
            .size(40.dp)
            .clip(CircleShape)
            .clickable(
                role = Role.Button,
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick,
            ),
        shape = CircleShape,
        interactionSource = interactionSource,
    ) {
        Box(
            modifier = Modifier.fillMaxSize(),
            contentAlignment = Alignment.Center,
        ) {
            if (highlighted) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.5f),
                            CircleShape,
                        )
                )
            }
            Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center,
                content = content,
            )
        }
    }
}

@Composable
fun MultiSelectionMenu(
    multiSelectionState: MultiSelectionState,
    modifier: Modifier = Modifier,
    actions: @Composable (ColumnScope.() -> Unit),
) {
    val interactionSource = remember { MutableInteractionSource() }
    AnimatedVisibility(
        modifier = modifier,
        visible = multiSelectionState.isActive.value,
        enter = slideInVertically { it },
        exit = slideOutVertically { it },
    ) {
        GlassPopupSurface(
            shape = CircleShape,
            blurRadius = 18.dp,
            modifier = Modifier.padding(horizontal = 24.dp, vertical = 12.dp),
            interactionSource = interactionSource,
        ) {
            Box {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    IconButton(
                        onClick = { multiSelectionState.cancelSelection() },
                        interactionSource = interactionSource,
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.ic_close),
                            contentDescription = stringResource(R.string.process_close),
                            tint = MaterialTheme.colorScheme.onSurface
                        )
                    }
                    Text(
                        text = stringResource(
                            R.string.menu_ms_info,
                            multiSelectionState.selectedItems.size
                        ),
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                    )
                    IconButton(
                        onClick = { multiSelectionState.showMore() },
                        interactionSource = interactionSource,
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.ic_more_vert),
                            contentDescription = stringResource(R.string.common_more),
                            tint = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }

                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .matchParentSize()
                ) {
                    RoundedDropdownMenu(
                        expanded = multiSelectionState.showMore.value,
                        onDismissRequest = {
                            multiSelectionState.dismissMore()
                        },
                        content = {
                            actions()
                        }
                    )
                }
            }
        }
    }
}

@Composable
fun SelectionModePill(
    multiSelectionState: MultiSelectionState,
    modifier: Modifier = Modifier,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val active = multiSelectionState.isActive.value
    val selectedCount = multiSelectionState.selectedItems.size
    val label = when {
        !active -> "Select"
        selectedCount == 0 -> "Select all"
        else -> stringResource(R.string.common_cancel)
    }

    // The capsule follows its content width and settles with a soft, spring-driven morph.
    val pressScaleX by animateFloatAsState(
        targetValue = if (pressed) 0.93f else 1f,
        animationSpec = spring(dampingRatio = 0.42f, stiffness = 620f),
        label = "selection-pill-press-scale-x",
    )
    val pressScaleY by animateFloatAsState(
        targetValue = if (pressed) 0.88f else 1f,
        animationSpec = spring(dampingRatio = 0.44f, stiffness = 620f),
        label = "selection-pill-press-scale-y",
    )

    GlassPopupSurface(
        modifier = modifier
            .padding(end = 8.dp)
            // Reserve a small outer safety inset so the pressed glass capsule is not
            // clipped by the top-app-bar action slot. The spring scales stay unchanged.
            .padding(vertical = 4.dp)
            .animateContentSize(
                animationSpec = spring(dampingRatio = 0.55f, stiffness = 430f),
            )
            .graphicsLayer {
                clip = false
                scaleX = pressScaleX
                scaleY = pressScaleY
            }
            .clip(CircleShape)
            .clickable(
                role = Role.Button,
                interactionSource = interactionSource,
                indication = null,
            ) {
                when {
                    !multiSelectionState.isActive.value -> multiSelectionState.startSelection()
                    multiSelectionState.selectedItems.isEmpty() -> multiSelectionState.selectAll()
                    else -> multiSelectionState.cancelSelection()
                }
            },
        shape = CircleShape,
        interactionSource = interactionSource,
    ) {
        AnimatedContent(
            targetState = label,
            transitionSpec = {
                (fadeIn(tween(150)) + scaleIn(initialScale = 0.84f) + slideInVertically { it / 5 }) togetherWith
                    (fadeOut(tween(100)) + androidx.compose.animation.scaleOut(targetScale = 0.92f) +
                        slideOutVertically { -it / 5 })
            },
            label = "selection-pill-label",
        ) { currentLabel ->
            Text(
                text = currentLabel,
                color = MaterialTheme.colorScheme.onSurface,
                style = MaterialTheme.typography.labelLarge,
                maxLines = 1,
                modifier = Modifier.padding(horizontal = 13.dp, vertical = 6.dp),
            )
        }
    }
}

@Preview
@Composable
private fun MultiSelectionMenuPreview() {
    AppTheme {
        MultiSelectionMenu(
            multiSelectionState = MultiSelectionState(emptyList()).apply {
                isActive.value = true
                selectedItems.addAll(listOf("", ""))
                showMore.value = false
            },
            actions = {},
        )
    }
}
@Preview
@Composable
private fun MultiSelectionMenuPreviewOptions() {
    AppTheme {
        MultiSelectionMenu(
            multiSelectionState = MultiSelectionState(emptyList()).apply {
                isActive.value = true
                selectedItems.addAll(listOf("", ""))
                showMore.value = true
            },
            actions = {},
        )
    }
}
