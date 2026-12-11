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
import android.graphics.Color as AndroidColor
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.View
import android.view.WindowManager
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
import androidx.compose.foundation.Image
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.PressInteraction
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
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import androidx.compose.ui.window.PopupProperties
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import io.github.itshedimisawi.vitro.glassEffect
import io.github.itshedimisawi.vitro.rememberGlassEffectState
import kotlinx.coroutines.delay
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume
import kotlinx.coroutines.launch

private const val DIALOG_EXIT_MS = 170L

val LocalGlassPopupDismissRequest = compositionLocalOf<(() -> Unit)?> { null }

val LocalGlassPopupNativeStyle = compositionLocalOf { false }

val GlassPopupShape: CornerBasedShape = RoundedCornerShape(36.dp)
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
    nativeStyle: Boolean = false,
    blurRadius: Dp = 14.dp,
    interactive: Boolean = true,
    interactionSource: MutableInteractionSource? = null,
    preventParentGesturesOnDrag: Boolean = false,
    content: @Composable BoxScope.() -> Unit,
) {
    val backdrop = LocalPhotokGlassBackdrop.current
    val surfaceInteractionSource = interactionSource ?: remember { MutableInteractionSource() }
    val glassState = if (GLASS_ENABLED && !nativeStyle && backdrop != null) {
        rememberGlassEffectState()
    } else {
        null
    }
    val glassShape = shape as? CornerBasedShape ?: RoundedCornerShape(28.dp)
    val fallbackColor = containerColor ?: glassPopupContainerColor()
    val glassMaterial = remember(blurRadius, interactive) {
        // Popup glass deliberately uses reduced refraction and dispersion: bright edges
        // stay clean while the stronger backdrop blur remains visible within the surface.
        photokPopupGlassMaterial(blurRadius = blurRadius, interactive = interactive)
    }
    val surfacePressed by surfaceInteractionSource.collectIsPressedAsState()
    // A small spring-driven squash/stretch gives the surface a physical response while
    // leaving its content and popup layout bounds unchanged.
    val surfaceScaleX by animateFloatAsState(
        targetValue = if (surfacePressed && interactive) 0.988f else 1f,
        animationSpec = spring(dampingRatio = 0.58f, stiffness = 560f),
        label = "glass-popup-fluid-scale-x",
    )
    val surfaceScaleY by animateFloatAsState(
        targetValue = if (surfacePressed && interactive) 1.012f else 1f,
        animationSpec = spring(dampingRatio = 0.58f, stiffness = 560f),
        label = "glass-popup-fluid-scale-y",
    )

    val materialModifier = if (!GLASS_ENABLED) {
        Modifier
            .shadow(22.dp, shape, clip = false)
            .background(fallbackColor, shape)
    } else if (nativeStyle) {
        Modifier.background(containerColor ?: MaterialTheme.colorScheme.surfaceContainerHigh, shape)
    } else if (backdrop != null && glassState != null) {
        Modifier.glassEffect(
            backdrop = backdrop,
            glass = glassMaterial,
            shape = glassShape,
            state = glassState,
            interactionSource = surfaceInteractionSource,
        )
    } else {
        Modifier
            .shadow(22.dp, shape, clip = false)
            .background(fallbackColor, shape)
    }

    val touchInteractionModifier = if (
        interactive && (interactionSource == null || preventParentGesturesOnDrag)
    ) {
        Modifier.pointerInput(surfaceInteractionSource, preventParentGesturesOnDrag) {
            awaitEachGesture {
                val down = awaitFirstDown(
                    requireUnconsumed = false,
                    pass = PointerEventPass.Initial,
                )
                val drivesGlassInteraction = interactionSource == null
                val press = PressInteraction.Press(down.position)
                if (drivesGlassInteraction) surfaceInteractionSource.tryEmit(press)
                var released = false
                try {
                    while (true) {
                        val event = awaitPointerEvent(PointerEventPass.Initial)
                        val change = event.changes.firstOrNull { it.id == down.id } ?: break
                        if (!change.pressed) {
                            released = true
                            break
                        }
                        if (
                            preventParentGesturesOnDrag &&
                            (change.position - down.position).getDistance() > viewConfiguration.touchSlop
                        ) {
                            // A drag that starts on a glass control belongs to that control,
                            // not to the viewer pager or the swipe-to-dismiss parent.
                            change.consume()
                        }
                    }
                } finally {
                    if (drivesGlassInteraction) {
                        surfaceInteractionSource.tryEmit(
                            if (released) PressInteraction.Release(press) else PressInteraction.Cancel(press),
                        )
                    }
                }
            }
        }
    } else {
        Modifier
    }

    Box(
        modifier = modifier
            .graphicsLayer {
                scaleX = surfaceScaleX
                scaleY = surfaceScaleY
            }
            .then(materialModifier)
            .clip(shape)
            .then(touchInteractionModifier)
            .then(
                when {
                    nativeStyle -> Modifier.border(
                        BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.22f)),
                        shape,
                    )
                    GLASS_ENABLED && backdrop != null && glassState != null -> Modifier
                    else -> Modifier.border(glassPopupBorder(), shape)
                },
            ),
    ) {
        CompositionLocalProvider(
            LocalGlassPopupNativeStyle provides nativeStyle,
            LocalContentColor provides if (GLASS_ENABLED && backdrop != null && !nativeStyle) {
                glassState?.contentColor ?: MaterialTheme.colorScheme.onSurface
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
    nativeStyle: Boolean = false,
    content: @Composable BoxScope.() -> Unit,
) {
    var dialogMounted by remember { mutableStateOf(visible) }

    LaunchedEffect(visible) {
        if (visible) {
            dialogMounted = true
        } else if (dialogMounted) {
            delay(DIALOG_EXIT_MS)
            dialogMounted = false
        }
    }

    if (dialogMounted) {
        Dialog(
            onDismissRequest = onDismissRequest,
            // Let the dialog window wrap the popup itself. Background blur is then clipped
            // by the rounded window background instead of blurring the whole display.
            properties = DialogProperties(
                usePlatformDefaultWidth = true,
                dismissOnClickOutside = true,
                dismissOnBackPress = true,
            ),
        ) {
            if (!nativeStyle) {
                GlassPopupWindowBlurEffect(blurRadius = 32.dp)
            }
            CompositionLocalProvider(LocalPhotokGlassBackdrop provides null) {
                AnimatedVisibility(
                    visible = visible,
                    enter = fadeIn(tween(170)) + scaleIn(
                        initialScale = 0.90f,
                        animationSpec = spring(dampingRatio = 0.72f, stiffness = 430f),
                    ),
                    exit = fadeOut(tween(130)) + scaleOut(
                        targetScale = 0.95f,
                        animationSpec = spring(dampingRatio = 0.86f, stiffness = 520f),
                    ),
                ) {
                    GlassPopupSurface(
                        modifier = modifier
                            .fillMaxWidth()
                            .padding(horizontal = 24.dp)
                            .widthIn(max = 400.dp)
                            .wrapContentHeight(),
                        containerColor = if (nativeStyle) null else Color.White.copy(alpha = 0.13f),
                        nativeStyle = nativeStyle,
                        content = content,
                    )
                }
            }
        }
    }
}

/**
 * A window-level Liquid Glass sheet that stays above app navigation and system UI overlays.
 */
@Composable
fun GlassPopupSheet(
    visible: Boolean,
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier,
    canDismiss: () -> Boolean = { true },
    onDismissBlocked: () -> Unit = {},
    nativeStyle: Boolean = false,
    content: @Composable ColumnScope.() -> Unit,
) {
    val view = LocalView.current
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val dismissThresholdPx = with(density) { 96.dp.toPx() }
    val maxSheetHeight = LocalConfiguration.current.screenHeightDp.dp * 0.90f
    val dragOffset = remember { Animatable(0f) }
    // Track pointer movement directly in Compose state. Do not launch one coroutine per
    // pointer event; only the final spring settle needs a coroutine.
    var dragGestureOffset by remember { mutableFloatStateOf(0f) }
    var sheetMounted by remember { mutableStateOf(visible) }
    var sheetVisible by remember { mutableStateOf(visible) }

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
            dragGestureOffset = 0f
            dragOffset.snapTo(0f)
            view.performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK)
        } else if (sheetMounted) {
            sheetVisible = false
            delay(230L)
            sheetMounted = false
        }
    }

    if (sheetMounted) {
        Dialog(
            onDismissRequest = { requestDismiss() },
            properties = DialogProperties(
                usePlatformDefaultWidth = false,
                dismissOnClickOutside = true,
                dismissOnBackPress = true,
            ),
        ) {
            if (!nativeStyle) GlassPopupWindowBlurEffect(blurRadius = 32.dp, topCornersOnly = true)
            CompositionLocalProvider(LocalPhotokGlassBackdrop provides null) {
                Box(
                    modifier = Modifier.fillMaxWidth().wrapContentHeight(),
                    contentAlignment = Alignment.BottomCenter,
                ) {
                    AnimatedVisibility(
                        visible = sheetVisible,
                        modifier = Modifier.fillMaxWidth(),
                        enter = fadeIn(tween(170)) + slideInVertically(
                            initialOffsetY = { it },
                            animationSpec = spring(dampingRatio = 0.82f, stiffness = 360f),
                        ),
                        exit = fadeOut(tween(150)) + slideOutVertically(
                            targetOffsetY = { it },
                            animationSpec = spring(dampingRatio = 0.88f, stiffness = 520f),
                        ),
                    ) {
                        GlassPopupSurface(
                            modifier = modifier
                                .fillMaxWidth()
                                .heightIn(max = maxSheetHeight)
                                .graphicsLayer { translationY = dragOffset.value + dragGestureOffset },
                            shape = GlassSheetShape,
                            containerColor = if (nativeStyle) null else Color.White.copy(alpha = 0.13f),
                            nativeStyle = nativeStyle,
                        ) {
                            Column(modifier = Modifier.fillMaxWidth()) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(36.dp)
                                        .pointerInput(visible) {
                                            detectVerticalDragGestures(
                                                onDragStart = {
                                                    dragGestureOffset = 0f
                                                    val dragHaptic = if (Build.VERSION.SDK_INT >= 34) {
                                                        HapticFeedbackConstants.DRAG_START
                                                    } else {
                                                        HapticFeedbackConstants.LONG_PRESS
                                                    }
                                                    view.performHapticFeedback(dragHaptic)
                                                },
                                                onVerticalDrag = { change, dragAmount ->
                                                    change.consume()
                                                    dragGestureOffset =
                                                        (dragGestureOffset + dragAmount).coerceAtLeast(0f)
                                                },
                                                onDragEnd = {
                                                    val releaseOffset = dragOffset.value + dragGestureOffset
                                                    if (releaseOffset >= dismissThresholdPx) {
                                                        dragGestureOffset = 0f
                                                        requestDismiss()
                                                    } else {
                                                        scope.launch {
                                                            dragOffset.snapTo(releaseOffset)
                                                            dragGestureOffset = 0f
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
                                                    val releaseOffset = dragOffset.value + dragGestureOffset
                                                    scope.launch {
                                                        dragOffset.snapTo(releaseOffset)
                                                        dragGestureOffset = 0f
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
    val nativeStyle = LocalGlassPopupNativeStyle.current
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed && enabled) 0.96f else 1f,
        animationSpec = spring(dampingRatio = 0.72f, stiffness = 620f),
        label = "glass-popup-button-scale",
    )

    val baseColor = if (nativeStyle) {
        if (primary) MaterialTheme.colorScheme.surfaceContainerHighest
        else MaterialTheme.colorScheme.surfaceContainerLow
    } else if (primary) {
        MaterialTheme.colorScheme.primary
    } else {
        Color.White.copy(alpha = if (pressed) 0.15f else 0.07f)
    }
    val pressedColor = if (nativeStyle) {
        MaterialTheme.colorScheme.surfaceVariant
    } else if (primary) {
        MaterialTheme.colorScheme.primary.copy(alpha = 0.86f)
    } else {
        Color.White.copy(alpha = 0.16f)
    }
    val containerColor by animateColorAsState(
        targetValue = if (!enabled) baseColor.copy(alpha = 0.38f) else if (pressed) pressedColor else baseColor,
        animationSpec = spring(dampingRatio = 1f, stiffness = 650f),
        label = "glass-popup-button-background",
    )
    val contentColor = if (nativeStyle) {
        MaterialTheme.colorScheme.onSurface
    } else if (primary) {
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
fun GlassPopupWindowBlurEffect(
    blurRadius: Dp = 32.dp,
    topCornersOnly: Boolean = false,
) {
    val view = LocalView.current
    val context = LocalContext.current
    val density = LocalDensity.current
    val blurRadiusPx = with(density) { blurRadius.roundToPx() }
    val cornerRadiusPx = with(density) { (if (topCornersOnly) 30.dp else 36.dp).toPx() }
    val dialogWindow = remember(view) {
        (view.parent as? DialogWindowProvider)?.window
    }

    DisposableEffect(dialogWindow, blurRadiusPx, cornerRadiusPx, topCornersOnly) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S || dialogWindow == null) {
            onDispose { }
        } else {
            val oldBackground = dialogWindow.decorView.background
            val oldGravity = dialogWindow.attributes.gravity
            val windowManager = context.getSystemService(Context.WINDOW_SERVICE) as? WindowManager
            val blurEnabled = runCatching {
                windowManager?.isCrossWindowBlurEnabled == true
            }.getOrDefault(false)

            runCatching {
                val radii = if (topCornersOnly) {
                    floatArrayOf(
                        cornerRadiusPx, cornerRadiusPx,
                        cornerRadiusPx, cornerRadiusPx,
                        0f, 0f, 0f, 0f,
                    )
                } else {
                    FloatArray(8) { cornerRadiusPx }
                }
                // The window drawable defines the exact blur mask, including its rounded edge.
                dialogWindow.setBackgroundDrawable(
                    GradientDrawable().apply {
                        setColor(AndroidColor.argb(34, 255, 255, 255))
                        cornerRadii = radii
                    },
                )
                val attributes = dialogWindow.attributes
                attributes.flags = attributes.flags and WindowManager.LayoutParams.FLAG_BLUR_BEHIND.inv()
                if (topCornersOnly) attributes.gravity = Gravity.BOTTOM
                dialogWindow.attributes = attributes
                dialogWindow.setBackgroundBlurRadius(if (blurEnabled) blurRadiusPx else 0)
            }

            onDispose {
                runCatching {
                    dialogWindow.setBackgroundBlurRadius(0)
                    dialogWindow.setBackgroundDrawable(oldBackground)
                    val attributes = dialogWindow.attributes
                    attributes.gravity = oldGravity
                    dialogWindow.attributes = attributes
                }
            }
        }
    }
}
