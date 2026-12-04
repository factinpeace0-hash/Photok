/*
 * Copyright 2020-2026 Leon Latsch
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

package dev.leonlatsch.photok.ui.components

import android.content.Context
import android.os.Build
import android.view.HapticFeedbackConstants
import android.view.View
import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.CornerBasedShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import androidx.compose.ui.window.PopupProperties
import androidx.compose.ui.zIndex
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import io.github.itshedimisawi.vitro.Glass
import io.github.itshedimisawi.vitro.glassEffect
import io.github.itshedimisawi.vitro.rememberGlassEffectState
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private const val DIALOG_EXIT_MS = 170L
private const val DIALOG_SCRIM_ALPHA = 0.42f

val LocalGlassPopupDismissRequest = compositionLocalOf<(() -> Unit)?> { null }

val GlassPopupShape: CornerBasedShape = RoundedCornerShape(28.dp)
val GlassSheetShape: CornerBasedShape = RoundedCornerShape(topStart = 30.dp, topEnd = 30.dp)

@Composable
fun glassPopupContainerColor(): Color {
    val context = LocalContext.current
    val blurEnabled = remember(context) {
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
            runCatching {
                (context.getSystemService(Context.WINDOW_SERVICE) as WindowManager)
                    .isCrossWindowBlurEnabled
            }.getOrDefault(false)
    }
    val dark = MaterialTheme.colorScheme.surface.luminance() < 0.5f

    // Keep the material genuinely translucent only when the platform can blur what is behind it.
    // A legible opaque fallback is used when cross-window blur is disabled by the device.
    return when {
        blurEnabled && dark -> Color(0x26191D25)
        blurEnabled -> Color(0x24FFFFFF)
        dark -> Color(0xF21C2028)
        else -> Color(0xF4F6F8FC)
    }
}

@Composable
fun glassPopupBorder(): BorderStroke {
    val dark = MaterialTheme.colorScheme.surface.luminance() < 0.5f
    return BorderStroke(
        width = 1.dp,
        brush = Brush.linearGradient(
            colors = if (dark) {
                listOf(
                    Color.White.copy(alpha = 0.52f),
                    Color.White.copy(alpha = 0.18f),
                    Color.White.copy(alpha = 0.07f),
                )
            } else {
                listOf(
                    Color.White.copy(alpha = 0.96f),
                    Color.White.copy(alpha = 0.42f),
                    Color(0xFF8B96A8).copy(alpha = 0.16f),
                )
            },
        ),
    )
}

fun glassDialogProperties() = DialogProperties(
    usePlatformDefaultWidth = true,
)

fun glassPopupMenuProperties() = PopupProperties(
    focusable = true,
    dismissOnBackPress = true,
    dismissOnClickOutside = true,
)

@Composable
fun glassSheetContainerColor(): Color = glassPopupContainerColor()

fun glassSheetScrimColor(): Color = Color.Black.copy(alpha = 0.54f)

@Composable
fun GlassSheetDragHandle() {
    val dark = MaterialTheme.colorScheme.surface.luminance() < 0.5f
    Box(
        modifier = Modifier
            .padding(top = 12.dp, bottom = 12.dp)
            .size(width = 36.dp, height = 4.dp)
            .clip(CircleShape)
            .background(
                if (dark) Color.White.copy(alpha = 0.58f)
                else Color.Black.copy(alpha = 0.24f),
            ),
    )
}

/**
 * A single floating Liquid Glass surface. In the main navigation host it samples the live
 * Photok backdrop using Vitro's refractive material. Dialog windows without a shared backdrop
 * retain a conservative native-blur fallback.
 */
@Composable
fun GlassPopupSurface(
    modifier: Modifier = Modifier,
    shape: Shape = GlassPopupShape,
    containerColor: Color? = null,
    content: @Composable BoxScope.() -> Unit,
) {
    val backdrop = LocalPhotokGlassBackdrop.current
    val glassState = rememberGlassEffectState()
    val glassShape = shape as? CornerBasedShape ?: RoundedCornerShape(28.dp)
    val fallbackColor = containerColor ?: glassPopupContainerColor()

    val materialModifier = if (backdrop != null) {
        Modifier.glassEffect(
            backdrop = backdrop,
            glass = Glass.Regular.copy(
                blurRadius = 3.dp,
                refractionHeight = 15.dp,
                refractionAmount = 25.dp,
                dispersion = 0.025f,
                magnification = 1.012f,
                saturation = 1.14f,
                brightness = 0.34f,
                highlightIntensity = 0.88f,
                lightAngle = -45f,
                shadowRadius = 20.dp,
                shadowOffset = 6.dp,
                shadowOpacity = 0.22f,
            ),
            shape = glassShape,
            state = glassState,
        )
    } else {
        Modifier
            .shadow(22.dp, shape, clip = false)
            .background(fallbackColor, shape)
    }

    Box(
        modifier = modifier
            .then(materialModifier)
            .clip(shape)
            .border(glassPopupBorder(), shape),
    ) {
        CompositionLocalProvider(
            LocalContentColor provides if (backdrop != null) {
                glassState.contentColor
            } else {
                MaterialTheme.colorScheme.onSurface
            },
            content = { content() },
        )
    }
}

@Composable
fun GlassPopupDialog(
    visible: Boolean,
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit,
) {
    val backdrop = LocalPhotokGlassBackdrop.current
    var dialogMounted by remember { mutableStateOf(visible) }
    val scrimAlpha by animateFloatAsState(
        targetValue = if (visible && backdrop != null) DIALOG_SCRIM_ALPHA else 0f,
        animationSpec = tween(durationMillis = if (visible) 190 else 150),
        label = "glass-popup-scrim",
    )

    LaunchedEffect(visible) {
        if (visible) {
            dialogMounted = true
        } else if (dialogMounted) {
            delay(DIALOG_EXIT_MS)
            dialogMounted = false
        }
    }

    BackHandler(enabled = backdrop != null && visible) {
        onDismissRequest()
    }

    if (backdrop != null) {
        if (dialogMounted) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .zIndex(1000f),
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color.Black.copy(alpha = scrimAlpha))
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = onDismissRequest,
                        ),
                )

                AnimatedVisibility(
                    visible = visible,
                    modifier = Modifier.align(Alignment.Center),
                    enter = fadeIn(tween(170)) + scaleIn(
                        initialScale = 0.88f,
                        animationSpec = spring(dampingRatio = 0.68f, stiffness = 430f),
                    ),
                    exit = fadeOut(tween(130)) + scaleOut(
                        targetScale = 0.95f,
                        animationSpec = tween(130),
                    ),
                ) {
                    GlassPopupSurface(
                        modifier = modifier
                            .fillMaxWidth()
                            .padding(horizontal = 24.dp)
                            .widthIn(max = 400.dp)
                            .wrapContentHeight()
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                                onClick = {},
                            ),
                        content = content,
                    )
                }
            }
        }
    } else if (dialogMounted) {
        Dialog(
            onDismissRequest = onDismissRequest,
            properties = glassDialogProperties(),
        ) {
            GlassPopupWindowBlurEffect(28.dp)
            AnimatedVisibility(
                visible = visible,
                enter = fadeIn(tween(170)) + scaleIn(
                    initialScale = 0.90f,
                    animationSpec = spring(dampingRatio = 0.72f, stiffness = 430f),
                ),
                exit = fadeOut(tween(130)) + scaleOut(targetScale = 0.95f, animationSpec = tween(130)),
            ) {
                GlassPopupSurface(
                    modifier = modifier.fillMaxWidth(),
                    content = content,
                )
            }
        }
    }
}


/**
 * An in-window Liquid Glass sheet. Keeping it in the host Compose window lets Vitro sample and
 * refract the live screen behind it instead of presenting an opaque second-window card.
 */
@Composable
fun GlassPopupSheet(
    visible: Boolean,
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier,
    canDismiss: () -> Boolean = { true },
    onDismissBlocked: () -> Unit = {},
    content: @Composable ColumnScope.() -> Unit,
) {
    val backdrop = LocalPhotokGlassBackdrop.current
    val view = LocalView.current
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val dismissThresholdPx = with(density) { 96.dp.toPx() }
    val maxSheetHeight = LocalConfiguration.current.screenHeightDp.dp * 0.90f
    val dragOffset = remember { Animatable(0f) }
    var sheetMounted by remember { mutableStateOf(visible) }
    var sheetVisible by remember { mutableStateOf(visible) }
    val scrimAlpha by animateFloatAsState(
        targetValue = if (sheetVisible && backdrop != null) 0.48f else 0f,
        animationSpec = tween(durationMillis = if (sheetVisible) 190 else 150),
        label = "glass-sheet-scrim",
    )

    fun requestDismiss() {
        if (!canDismiss()) {
            onDismissBlocked()
            return
        }
        if (!sheetVisible) return
        sheetVisible = false
        scope.launch {
            delay(220L)
            onDismissRequest()
        }
    }

    LaunchedEffect(visible) {
        if (visible) {
            sheetMounted = true
            sheetVisible = true
            dragOffset.snapTo(0f)
            view.performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK)
        } else if (sheetMounted) {
            sheetVisible = false
            delay(230L)
            sheetMounted = false
        }
    }

    BackHandler(enabled = backdrop != null && sheetVisible) {
        requestDismiss()
    }

    if (backdrop != null) {
        if (sheetMounted) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .zIndex(1000f),
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color.Black.copy(alpha = scrimAlpha))
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = { requestDismiss() },
                        ),
                )

                AnimatedVisibility(
                    visible = sheetVisible,
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth(),
                    enter = fadeIn(tween(170)) + slideInVertically(
                        initialOffsetY = { it },
                        animationSpec = spring(dampingRatio = 0.82f, stiffness = 360f),
                    ),
                    exit = fadeOut(tween(150)) + slideOutVertically(
                        targetOffsetY = { it },
                        animationSpec = tween(180),
                    ),
                ) {
                    GlassPopupSurface(
                        modifier = modifier
                            .fillMaxWidth()
                            .heightIn(max = maxSheetHeight)
                            .graphicsLayer { translationY = dragOffset.value },
                        shape = GlassSheetShape,
                    ) {
                        Column(modifier = Modifier.fillMaxWidth()) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(36.dp)
                                    .pointerInput(visible) {
                                        detectVerticalDragGestures(
                                            onDragStart = {
                                                val dragHaptic = if (Build.VERSION.SDK_INT >= 34) {
                                                    HapticFeedbackConstants.DRAG_START
                                                } else {
                                                    HapticFeedbackConstants.LONG_PRESS
                                                }
                                                view.performHapticFeedback(dragHaptic)
                                            },
                                            onVerticalDrag = { change, dragAmount ->
                                                change.consume()
                                                scope.launch {
                                                    dragOffset.snapTo(
                                                        (dragOffset.value + dragAmount).coerceAtLeast(0f)
                                                    )
                                                }
                                            },
                                            onDragEnd = {
                                                if (dragOffset.value >= dismissThresholdPx) {
                                                    requestDismiss()
                                                } else {
                                                    scope.launch {
                                                        dragOffset.animateTo(
                                                            targetValue = 0f,
                                                            animationSpec = spring(
                                                                dampingRatio = 0.78f,
                                                                stiffness = 520f,
                                                            ),
                                                        )
                                                    }
                                                }
                                            },
                                            onDragCancel = {
                                                scope.launch {
                                                    dragOffset.animateTo(
                                                        targetValue = 0f,
                                                        animationSpec = spring(
                                                            dampingRatio = 0.78f,
                                                            stiffness = 520f,
                                                        ),
                                                    )
                                                }
                                            },
                                        )
                                    },
                                contentAlignment = Alignment.Center,
                            ) {
                                GlassSheetDragHandle()
                            }
                            CompositionLocalProvider(
                                LocalGlassPopupDismissRequest provides ::requestDismiss,
                            ) {
                                content()
                            }
                        }
                    }
                }
            }
        }
    } else if (sheetMounted) {
        Dialog(
            onDismissRequest = { requestDismiss() },
            properties = glassDialogProperties(),
        ) {
            GlassPopupWindowBlurEffect(32.dp)
            AnimatedVisibility(
                visible = sheetVisible,
                enter = fadeIn(tween(170)) + slideInVertically(
                    initialOffsetY = { it },
                    animationSpec = spring(dampingRatio = 0.82f, stiffness = 360f),
                ),
                exit = fadeOut(tween(150)) + slideOutVertically(
                    targetOffsetY = { it },
                    animationSpec = tween(180),
                ),
            ) {
                GlassPopupSurface(
                    modifier = modifier
                        .fillMaxWidth()
                        .heightIn(max = maxSheetHeight),
                    shape = GlassSheetShape,
                ) {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        GlassSheetDragHandle()
                        CompositionLocalProvider(
                            LocalGlassPopupDismissRequest provides ::requestDismiss,
                        ) {
                            content()
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun GlassPopupActionButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    primary: Boolean = false,
    content: @Composable RowScope.() -> Unit,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed && enabled) 0.96f else 1f,
        animationSpec = spring(dampingRatio = 0.72f, stiffness = 620f),
        label = "glass-popup-button-scale",
    )

    val baseColor = if (primary) {
        MaterialTheme.colorScheme.primary
    } else {
        Color.White.copy(alpha = if (pressed) 0.15f else 0.07f)
    }
    val pressedColor = if (primary) {
        MaterialTheme.colorScheme.primary.copy(alpha = 0.86f)
    } else {
        Color.White.copy(alpha = 0.16f)
    }
    val containerColor by animateColorAsState(
        targetValue = if (!enabled) baseColor.copy(alpha = 0.38f) else if (pressed) pressedColor else baseColor,
        animationSpec = spring(dampingRatio = 1f, stiffness = 650f),
        label = "glass-popup-button-background",
    )
    val contentColor = if (primary) {
        MaterialTheme.colorScheme.onPrimary
    } else {
        MaterialTheme.colorScheme.onSurface
    }

    Row(
        modifier = modifier
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clip(RoundedCornerShape(16.dp))
            .background(containerColor)
            .clickable(
                enabled = enabled,
                role = androidx.compose.ui.semantics.Role.Button,
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick,
            )
            .padding(horizontal = 18.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
        content = {
            CompositionLocalProvider(
                LocalContentColor provides contentColor.copy(alpha = if (enabled) 1f else 0.5f),
                content = { content() },
            )
        },
    )
}

@Composable
fun GlassPopupWindowBlurEffect(blurRadius: Dp = 18.dp) {
    val view = LocalView.current
    val context = LocalContext.current
    val density = LocalDensity.current
    val blurRadiusPx = with(density) { blurRadius.roundToPx() }
    val dialogWindow = remember(view) {
        (view.parent as? DialogWindowProvider)?.window
    }
    val popupRootView = remember(view) { view.rootView }

    DisposableEffect(dialogWindow, popupRootView, blurRadiusPx) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) {
            onDispose { }
        } else if (dialogWindow != null) {
            val originalAttributes = dialogWindow.attributes
            val oldFlags = originalAttributes.flags
            val oldRadius = originalAttributes.blurBehindRadius
            val updatedAttributes = WindowManager.LayoutParams().apply {
                copyFrom(originalAttributes)
                flags = oldFlags or WindowManager.LayoutParams.FLAG_BLUR_BEHIND
                setBlurBehindRadius(blurRadiusPx)
            }
            dialogWindow.attributes = updatedAttributes

            onDispose {
                val restoredAttributes = WindowManager.LayoutParams().apply {
                    copyFrom(dialogWindow.attributes)
                    flags = oldFlags
                    setBlurBehindRadius(oldRadius)
                }
                dialogWindow.attributes = restoredAttributes
            }
        } else {
            // Compose DropdownMenu uses its own popup window. Apply blur behind to that window only.
            val windowManager = context.getSystemService(Context.WINDOW_SERVICE) as WindowManager
            val params = popupRootView.layoutParams as? WindowManager.LayoutParams
            if (params == null) {
                onDispose { }
            } else {
                val oldFlags = params.flags
                val oldRadius = params.blurBehindRadius
                val updated = WindowManager.LayoutParams().apply {
                    copyFrom(params)
                    flags = oldFlags or WindowManager.LayoutParams.FLAG_BLUR_BEHIND
                    blurBehindRadius = blurRadiusPx
                }
                val applied = runCatching {
                    windowManager.updateViewLayout(popupRootView, updated)
                }.isSuccess

                onDispose {
                    if (applied) {
                        val restored = WindowManager.LayoutParams().apply {
                            copyFrom(updated)
                            flags = oldFlags
                            blurBehindRadius = oldRadius
                        }
                        runCatching {
                            windowManager.updateViewLayout(popupRootView, restored)
                        }
                    }
                }
            }
        }
    }
}

