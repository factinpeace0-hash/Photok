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

package dev.leonlatsch.photok.uicomponnets.base

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Rect
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.LayerDrawable
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.view.PixelCopy
import android.view.View
import android.view.Window
import android.view.WindowManager
import androidx.core.view.doOnLayout
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

internal fun Context.createGlassPopupBackground(
    topCornersOnly: Boolean = false,
): GradientDrawable {
    val density = resources.displayMetrics.density
    val isDark = resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK ==
        Configuration.UI_MODE_NIGHT_YES
    val radius = 36f * density
    val radii = if (topCornersOnly) {
        floatArrayOf(radius, radius, radius, radius, 0f, 0f, 0f, 0f)
    } else {
        FloatArray(8) { radius }
    }

    return GradientDrawable(
        GradientDrawable.Orientation.TL_BR,
        if (isDark) {
            intArrayOf(
                Color.argb(112, 255, 255, 255),
                Color.argb(78, 255, 255, 255),
                Color.argb(92, 22, 27, 36),
            )
        } else {
            intArrayOf(
                Color.argb(118, 255, 255, 255),
                Color.argb(82, 255, 255, 255),
                Color.argb(92, 220, 228, 240),
            )
        },
    ).apply {
        shape = GradientDrawable.RECTANGLE
        cornerRadii = radii
        setStroke(
            max(1, density.roundToInt()),
            if (isDark) Color.argb(112, 255, 255, 255)
            else Color.argb(150, 255, 255, 255),
        )
    }
}

internal tailrec fun Context.findActivityOrNull(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivityOrNull()
    else -> null
}

/**
 * Capture only the pixels underneath a popup. The source bitmap is cropped to the popup's
 * actual screen bounds before it is downsampled and blurred, so no full-screen image is
 * stretched into the popup. PixelCopy and the blur run asynchronously.
 */
internal fun captureGlassBackdrop(
    activity: Activity,
    target: View,
    onReady: (Bitmap) -> Unit,
) {
    target.doOnLayout {
        if (!target.isAttachedToWindow) return@doOnLayout

        // Respect MainActivity's screenshot-protection setting. When FLAG_SECURE is active,
        // retain the glass gradient fallback instead of copying protected pixels.
        if (activity.window.attributes.flags and WindowManager.LayoutParams.FLAG_SECURE != 0) {
            return@doOnLayout
        }

        val decor = activity.window.decorView
        val sourceWidth = decor.width
        val sourceHeight = decor.height
        if (sourceWidth <= 0 || sourceHeight <= 0) return@doOnLayout

        val targetLocation = IntArray(2)
        val decorLocation = IntArray(2)
        target.getLocationOnScreen(targetLocation)
        decor.getLocationOnScreen(decorLocation)

        val left = (targetLocation[0] - decorLocation[0]).coerceIn(0, sourceWidth - 1)
        val top = (targetLocation[1] - decorLocation[1]).coerceIn(0, sourceHeight - 1)
        val cropWidth = min(target.width, sourceWidth - left)
        val cropHeight = min(target.height, sourceHeight - top)
        if (cropWidth <= 0 || cropHeight <= 0) return@doOnLayout

        // PixelCopy can capture just the target's window rectangle, avoiding a full-screen
        // temporary bitmap and a second crop allocation for every dialog.
        val sourceRect = Rect(left, top, left + cropWidth, top + cropHeight)
        val captured = runCatching {
            Bitmap.createBitmap(cropWidth, cropHeight, Bitmap.Config.ARGB_8888)
        }.getOrNull() ?: return@doOnLayout

        try {
            PixelCopy.request(
                activity.window,
                sourceRect,
                captured,
                { result ->
                    if (result != PixelCopy.SUCCESS) {
                        if (!captured.isRecycled) captured.recycle()
                        return@request
                    }

                    val reducedWidth = (cropWidth / 2).coerceAtLeast(1)
                    val reducedHeight = (cropHeight / 2).coerceAtLeast(1)
                    val reduced = Bitmap.createScaledBitmap(
                        captured,
                        reducedWidth,
                        reducedHeight,
                        true,
                    )
                    if (reduced !== captured) captured.recycle()

                    Thread(
                        {
                            val blurred = runCatching {
                                fastBoxBlur(reduced, radius = 12)
                            }.getOrElse {
                                reduced
                            }
                            Handler(Looper.getMainLooper()).post {
                                if (target.isAttachedToWindow) {
                                    onReady(blurred)
                                } else if (!blurred.isRecycled) {
                                    blurred.recycle()
                                }
                            }
                        },
                        "moment-popup-backdrop",
                    ).start()
                },
                Handler(Looper.getMainLooper()),
            )
        } catch (_: RuntimeException) {
            if (!captured.isRecycled) captured.recycle()
        }
    }
}

/** Attach the cropped backdrop beneath the popup's translucent glass gradient. */
internal fun View.applyGlassPopupBackdrop(
    activity: Activity,
    overlay: Drawable,
) {
    captureGlassBackdrop(activity, this) { blurred ->
        if (!isAttachedToWindow) {
            if (!blurred.isRecycled) blurred.recycle()
            return@captureGlassBackdrop
        }

        background = LayerDrawable(
            arrayOf(
                BitmapDrawable(resources, blurred),
                overlay,
            ),
        )
        addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
            override fun onViewAttachedToWindow(view: View) = Unit

            override fun onViewDetachedFromWindow(view: View) {
                val currentLayer = view.background as? LayerDrawable
                val currentBitmap = currentLayer?.getDrawable(0) as? BitmapDrawable
                if (currentBitmap?.bitmap?.isRecycled == false) {
                    currentBitmap.bitmap.recycle()
                }
                view.background = overlay
                view.removeOnAttachStateChangeListener(this)
            }
        })
    }
}

/**
 * Sliding-window separable box blur. It is O(width * height), unlike the old per-pixel
 * radius scan, and runs on the capture worker thread so dialog display stays responsive.
 */
private fun fastBoxBlur(bitmap: Bitmap, radius: Int): Bitmap {
    val width = bitmap.width
    val height = bitmap.height
    if (width <= 0 || height <= 0) return bitmap

    val safeRadius = radius.coerceAtLeast(1)
    val windowSize = safeRadius * 2 + 1
    val source = IntArray(width * height)
    val horizontal = IntArray(width * height)
    val output = IntArray(width * height)
    bitmap.getPixels(source, 0, width, 0, 0, width, height)

    for (y in 0 until height) {
        val rowStart = y * width
        var alpha = 0
        var red = 0
        var green = 0
        var blue = 0
        for (offset in -safeRadius..safeRadius) {
            val color = source[rowStart + offset.coerceIn(0, width - 1)]
            alpha += color ushr 24
            red += (color shr 16) and 0xFF
            green += (color shr 8) and 0xFF
            blue += color and 0xFF
        }

        for (x in 0 until width) {
            horizontal[rowStart + x] =
                ((alpha / windowSize) shl 24) or
                ((red / windowSize) shl 16) or
                ((green / windowSize) shl 8) or
                (blue / windowSize)

            if (x < width - 1) {
                val removeColor = source[rowStart + (x - safeRadius).coerceIn(0, width - 1)]
                val addColor = source[rowStart + (x + safeRadius + 1).coerceIn(0, width - 1)]
                alpha += (addColor ushr 24) - (removeColor ushr 24)
                red += ((addColor shr 16) and 0xFF) - ((removeColor shr 16) and 0xFF)
                green += ((addColor shr 8) and 0xFF) - ((removeColor shr 8) and 0xFF)
                blue += (addColor and 0xFF) - (removeColor and 0xFF)
            }
        }
    }

    for (x in 0 until width) {
        var alpha = 0
        var red = 0
        var green = 0
        var blue = 0
        for (offset in -safeRadius..safeRadius) {
            val color = horizontal[offset.coerceIn(0, height - 1) * width + x]
            alpha += color ushr 24
            red += (color shr 16) and 0xFF
            green += (color shr 8) and 0xFF
            blue += color and 0xFF
        }

        for (y in 0 until height) {
            output[y * width + x] =
                ((alpha / windowSize) shl 24) or
                ((red / windowSize) shl 16) or
                ((green / windowSize) shl 8) or
                (blue / windowSize)

            if (y < height - 1) {
                val removeColor = horizontal[(y - safeRadius).coerceIn(0, height - 1) * width + x]
                val addColor = horizontal[(y + safeRadius + 1).coerceIn(0, height - 1) * width + x]
                alpha += (addColor ushr 24) - (removeColor ushr 24)
                red += ((addColor shr 16) and 0xFF) - ((removeColor shr 16) and 0xFF)
                green += ((addColor shr 8) and 0xFF) - ((removeColor shr 8) and 0xFF)
                blue += (addColor and 0xFF) - (removeColor and 0xFF)
            }
        }
    }

    val blurred = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
    blurred.setPixels(output, 0, width, 0, 0, width, height)
    bitmap.recycle()
    return blurred
}

/**
 * Blur only the floating popup window's own translucent background. Unlike BLUR_BEHIND,
 * this never blurs the full display outside the popup's rounded bounds.
 *
 * Cross-window blur is optional and may be disabled by the OS/OEM. Keep the glass drawable
 * and a readable dim as a fallback when the platform cannot render background blur.
 */
internal fun Window.applyGlassPopupWindowBlur(
    blurRadiusPx: Int,
    dimAmount: Float,
) {
    val blurEnabled = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        runCatching {
            (context.getSystemService(Context.WINDOW_SERVICE) as? WindowManager)
                ?.isCrossWindowBlurEnabled == true
        }.getOrDefault(false)
    } else {
        false
    }

    val attributes = attributes
    attributes.flags =
        (attributes.flags or WindowManager.LayoutParams.FLAG_DIM_BEHIND) and
            WindowManager.LayoutParams.FLAG_BLUR_BEHIND.inv()
    attributes.dimAmount = if (blurEnabled) {
        dimAmount.coerceIn(0f, 1f)
    } else {
        max(dimAmount, 0.38f).coerceIn(0f, 1f)
    }
    this.attributes = attributes

    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        runCatching {
            setBackgroundBlurRadius(if (blurEnabled) blurRadiusPx.coerceAtLeast(0) else 0)
        }
    }
}
