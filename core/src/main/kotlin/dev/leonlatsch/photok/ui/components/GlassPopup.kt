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

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.graphics.Bitmap
import android.os.Handler
import android.os.Looper
import android.view.PixelCopy
import android.os.Build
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
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.ImageBitmap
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
import io.github.itshedimisawi.vitro.Glass
import io.github.itshedimisawi.vitro.GlassBackdrop
import io.github.itshedimisawi.vitro.glassBackdrop
import io.github.itshedimisawi.vitro.glassEffect
import io.github.itshedimisawi.vitro.rememberGlassBackdrop
import io.github.itshedimisawi.vitro.rememberGlassEffectState
import kotlinx.coroutines.delay
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume
import kotlinx.coroutines.launch
import kotlinx.coroutines.isActive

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
    blurRadius: Dp = 10.dp,
    materialOverride: Glass? = null,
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
    val glassMaterial = remember(blurRadius, interactive, materialOverride) {
        materialOverride ?: photokPopupGlassMaterial(blurRadius = blurRadius, interactive = interactive)
    }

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

private data class PopupBackdropState(
    val image: ImageBitmap?,
    val backdrop: GlassBackdrop,
)

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

/**
 * A Dialog owns a separate window, so it cannot sample the activity's live Compose backdrop.
 * Capture the underlying activity once when the popup appears, then let Vitro sample that
 * snapshot inside the popup's own shape. The snapshot is released with this composition.
 */
@Composable
private fun secureGlassFallbackColor(): Color {
    val dark = MaterialTheme.colorScheme.surface.luminance() < 0.5f
    return if (dark) Color(0xE91C2028) else Color(0xEDF6F8FC)
}

@Composable
private fun rememberPopupBackdrop(visible: Boolean): PopupBackdropState {
    val context = LocalContext.current
    val activity = remember(context) { context.findActivity() }
    var snapshotBitmap by remember(activity) { mutableStateOf<Bitmap?>(null) }

    LaunchedEffect(visible, activity) {
        snapshotBitmap = null
        if (!visible || activity == null) return@LaunchedEffect

        // Never capture a window while the user's screenshot-protection setting is active.
        if (activity.window.attributes.flags and WindowManager.LayoutParams.FLAG_SECURE != 0) {
            return@LaunchedEffect
        }

        // Wait until the activity has submitted a frame before copying its surface.
        withFrameNanos { }
        val decorView = activity.window.decorView
        val width = decorView.width
        val height = decorView.height
        if (width <= 0 || height <= 0) return@LaunchedEffect

        val target = runCatching {
            Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        }.getOrNull() ?: return@LaunchedEffect

        val result = suspendCancellableCoroutine<Int> { continuation ->
            try {
                PixelCopy.request(
                    activity.window,
                    target,
                    { copyResult ->
                        if (continuation.isActive) {
                            continuation.resume(copyResult)
                        } else if (!target.isRecycled) {
                            target.recycle()
                        }
                    },
                    Handler(Looper.getMainLooper()),
                )
            } catch (_: RuntimeException) {
                if (continuation.isActive) {
                    continuation.resume(PixelCopy.ERROR_UNKNOWN)
                } else if (!target.isRecycled) {
                    target.recycle()
                }
            }
        }

        if (result == PixelCopy.SUCCESS && visible) {
            snapshotBitmap = target
        } else if (!target.isRecycled) {
            target.recycle()
        }
    }

    DisposableEffect(snapshotBitmap) {
        val ownedBitmap = snapshotBitmap
        onDispose {
            if (ownedBitmap != null && !ownedBitmap.isRecycled) {
                ownedBitmap.recycle()
            }
        }
    }

    val image = remember(snapshotBitmap) { snapshotBitmap?.asImageBitmap() }
    return PopupBackdropState(
        image = image,
        backdrop = rememberGlassBackdrop(),
    )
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
    val popupBackdrop = rememberPopupBackdrop(dialogMounted && !nativeStyle)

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
            properties = DialogProperties(usePlatformDefaultWidth = false),
        ) {
            CompositionLocalProvider(
                LocalPhotokGlassBackdrop provides popupBackdrop.backdrop.takeIf {
                    !nativeStyle && popupBackdrop.image != null
                },
            ) {
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center,
                ) {
                    if (!nativeStyle) {
                        popupBackdrop.image?.let { backdropImage ->
                            Box(modifier = Modifier.fillMaxSize()) {
                                Image(
                                    bitmap = backdropImage,
                                    contentDescription = null,
                                    contentScale = ContentScale.FillBounds,
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .glassBackdrop(popupBackdrop.backdrop),
                                )
                                Box(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .background(Color.Black.copy(alpha = 0.20f)),
                                )
                            }
                        }
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .clickable(
                                    interactionSource = remember { MutableInteractionSource() },
                                    indication = null,
                                    onClick = onDismissRequest,
                                ),
                        )
                    }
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
                            containerColor = if (!nativeStyle && popupBackdrop.image == null) {
                                secureGlassFallbackColor()
                            } else {
                                null
                            },
                            blurRadius = 16.dp,
                            materialOverride = photokPopupGlassMaterial(blurRadius = 16.dp),
                            nativeStyle = nativeStyle,
                            content = content,
                        )
                    }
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
    var dragGestureOffset by remember { mutableFloatStateOf(0f) }
    var sheetMounted by remember { mutableStateOf(visible) }
    var sheetVisible by remember { mutableStateOf(visible) }
    val popupBackdrop = rememberPopupBackdrop(sheetMounted && !nativeStyle)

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
            properties = DialogProperties(usePlatformDefaultWidth = false),
        ) {
            CompositionLocalProvider(
                LocalPhotokGlassBackdrop provides popupBackdrop.backdrop.takeIf {
                    !nativeStyle && popupBackdrop.image != null
                },
            ) {
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.BottomCenter,
                ) {
                    if (!nativeStyle) {
                        popupBackdrop.image?.let { backdropImage ->
                            Box(modifier = Modifier.fillMaxSize()) {
                                Image(
                                    bitmap = backdropImage,
                                    contentDescription = null,
                                    contentScale = ContentScale.FillBounds,
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .glassBackdrop(popupBackdrop.backdrop),
                                )
                            }
                        }
                    }
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                                onClick = { requestDismiss() },
                            ),
                    )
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
                            containerColor = if (!nativeStyle && popupBackdrop.image == null) {
                                secureGlassFallbackColor()
                            } else {
                                null
                            },
                            blurRadius = 16.dp,
                            materialOverride = photokPopupGlassMaterial(blurRadius = 16.dp),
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
        // Window blur is an optional visual enhancement. Some OEM window managers reject
        // FLAG_BLUR_BEHIND updates while a Compose Dialog is being attached/detached.
        // Never let that platform-specific failure take down the whole app.
        val restoreWindow: (() -> Unit)? = runCatching {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) {
                null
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
                val restoreAction: () -> Unit = {
                    runCatching {
                        val restoredAttributes = WindowManager.LayoutParams().apply {
                            copyFrom(dialogWindow.attributes)
                            flags = oldFlags
                            setBlurBehindRadius(oldRadius)
                        }
                        dialogWindow.attributes = restoredAttributes
                    }
                }
                restoreAction
            } else {
                val windowManager = context.getSystemService(Context.WINDOW_SERVICE) as? WindowManager
                    ?: return@runCatching null
                val params = popupRootView.layoutParams as? WindowManager.LayoutParams
                    ?: return@runCatching null
                val oldFlags = params.flags
                val oldRadius = params.blurBehindRadius
                val updated = WindowManager.LayoutParams().apply {
                    copyFrom(params)
                    flags = oldFlags or WindowManager.LayoutParams.FLAG_BLUR_BEHIND
                    blurBehindRadius = blurRadiusPx
                }
                windowManager.updateViewLayout(popupRootView, updated)
                val restoreAction: () -> Unit = {
                    runCatching {
                        val restored = WindowManager.LayoutParams().apply {
                            copyFrom(updated)
                            flags = oldFlags
                            blurBehindRadius = oldRadius
                        }
                        windowManager.updateViewLayout(popupRootView, restored)
                    }
                }
                restoreAction
            }
        }.getOrNull()

        onDispose {
            runCatching { restoreWindow?.invoke() }
        }
    }
}
