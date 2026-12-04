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

package dev.leonlatsch.photok.ui.components

import android.content.Context
import android.os.Build
import android.view.WindowManager
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.foundation.border
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import androidx.compose.ui.window.PopupProperties
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.LocalContentColor
import kotlinx.coroutines.delay
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sign
import kotlin.math.sin

private const val DIALOG_EXIT_MS = 140L
private const val SUPERELLIPSE_STEPS = 16

val GlassPopupShape: Shape = SuperellipseShape(26.dp)
val GlassSheetShape: Shape = RoundedCornerShape(topStart = 30.dp, topEnd = 30.dp)

@Composable
fun glassPopupContainerColor(): Color {
    val dark = MaterialTheme.colorScheme.surface.luminance() < 0.5f
    return if (dark) Color(0xC91D2026) else Color(0xDDF6F8FC)
}

@Composable
fun glassPopupBorder(): BorderStroke {
    val dark = MaterialTheme.colorScheme.surface.luminance() < 0.5f
    return BorderStroke(
        width = 0.8.dp,
        brush = Brush.verticalGradient(
            colors = if (dark) {
                listOf(Color.White.copy(alpha = 0.34f), Color.White.copy(alpha = 0.08f))
            } else {
                listOf(Color.White.copy(alpha = 0.92f), Color.White.copy(alpha = 0.38f))
            }
        )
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

fun glassSheetScrimColor(): Color = Color.Black.copy(alpha = 0.38f)

@Composable
fun GlassSheetDragHandle() {
    val dark = MaterialTheme.colorScheme.surface.luminance() < 0.5f
    Box(
        modifier = Modifier
            .padding(top = 12.dp, bottom = 12.dp)
            .size(width = 36.dp, height = 4.dp)
            .clip(CircleShape)
            .background(
                if (dark) Color.White.copy(alpha = 0.46f)
                else Color.Black.copy(alpha = 0.22f)
            )
    )
}

@Composable
fun GlassPopupSurface(
    modifier: Modifier = Modifier,
    shape: Shape = GlassPopupShape,
    containerColor: Color? = null,
    content: @Composable BoxScope.() -> Unit,
) {
    val resolvedContainerColor = containerColor ?: glassPopupContainerColor()
    val border = glassPopupBorder()

    Box(
        modifier = modifier
            .shadow(
                elevation = 30.dp,
                shape = shape,
                clip = false,
                ambientColor = Color.Black.copy(alpha = 0.30f),
                spotColor = Color.Black.copy(alpha = 0.34f),
            )
            .shadow(
                elevation = 9.dp,
                shape = shape,
                clip = false,
                ambientColor = Color.Black.copy(alpha = 0.18f),
                spotColor = Color.Black.copy(alpha = 0.20f),
            )
            .clip(shape)
            .background(resolvedContainerColor)
            .border(border, shape),
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    brush = Brush.verticalGradient(
                        colors = listOf(
                            Color.White.copy(alpha = 0.13f),
                            Color.White.copy(alpha = 0.025f),
                            Color.Transparent,
                            Color.Black.copy(alpha = 0.035f),
                        )
                    ),
                    shape = shape,
                )
        )
        Box(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .height(0.75.dp)
                .background(Color.White.copy(alpha = 0.24f))
        )
        content()
    }
}

@Composable
fun GlassPopupDialog(
    visible: Boolean,
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier,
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
            properties = glassDialogProperties(),
        ) {
            GlassPopupWindowBlurEffect(24.dp)
            AnimatedVisibility(
                visible = visible,
                enter = fadeIn(
                    animationSpec = spring(dampingRatio = 1f, stiffness = 520f)
                ) + scaleIn(
                    initialScale = 0.90f,
                    animationSpec = spring(dampingRatio = 0.78f, stiffness = 420f),
                ),
                exit = fadeOut(animationSpec = tween(120)) +
                    scaleOut(targetScale = 0.96f, animationSpec = tween(120)),
            ) {
                GlassPopupSurface(
                    modifier = modifier.fillMaxWidth(),
                    content = content,
                )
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
        Color.White.copy(alpha = if (pressed) 0.17f else 0.085f)
    }
    val pressedColor = if (primary) {
        MaterialTheme.colorScheme.primary.copy(alpha = 0.86f)
    } else {
        Color.White.copy(alpha = 0.17f)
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
            // DropdownMenu is hosted in a PopupWindow rather than a Dialog.
            // Update only that popup's window attributes; unsupported devices fall
            // back to the translucent glass tint and layered elevation.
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

private class SuperellipseShape(
    private val cornerRadius: Dp,
) : Shape {
    override fun createOutline(
        size: Size,
        layoutDirection: LayoutDirection,
        density: Density,
    ): Outline {
        val radius = with(density) {
            cornerRadius.toPx()
        }.coerceAtMost(minOf(size.width, size.height) / 2f)

        val path = Path()
        if (radius <= 0f) {
            path.addRect(androidx.compose.ui.geometry.Rect(0f, 0f, size.width, size.height))
            return Outline.Generic(path)
        }

        fun addCorner(centerX: Float, centerY: Float, start: Float, end: Float) {
            for (step in 1..SUPERELLIPSE_STEPS) {
                val angle = start + (end - start) * step / SUPERELLIPSE_STEPS
                val radians = angle * (PI / 180.0)
                val x = cos(radians).toFloat()
                val y = sin(radians).toFloat()
                path.lineTo(
                    centerX + sign(x) * abs(x).pow(0.5f) * radius,
                    centerY + sign(y) * abs(y).pow(0.5f) * radius,
                )
            }
        }

        path.moveTo(radius, 0f)
        path.lineTo(size.width - radius, 0f)
        addCorner(size.width - radius, radius, -90f, 0f)
        path.lineTo(size.width, size.height - radius)
        addCorner(size.width - radius, size.height - radius, 0f, 90f)
        path.lineTo(radius, size.height)
        addCorner(radius, size.height - radius, 90f, 180f)
        path.lineTo(0f, radius)
        addCorner(radius, radius, 180f, 270f)
        path.close()
        return Outline.Generic(path)
    }
}
