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

import android.content.Context
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.view.Window
import android.content.Context
import android.view.WindowManager
import kotlin.math.max
import kotlin.math.roundToInt

internal fun Context.createGlassPopupBackground(
    topCornersOnly: Boolean = false,
): GradientDrawable {
    val density = resources.displayMetrics.density
    val isDark = resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK ==
        Configuration.UI_MODE_NIGHT_YES
    val radius = 28f * density
    val radii = if (topCornersOnly) {
        floatArrayOf(radius, radius, radius, radius, 0f, 0f, 0f, 0f)
    } else {
        FloatArray(8) { radius }
    }

    val blurAvailable = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
        runCatching {
            (getSystemService(Context.WINDOW_SERVICE) as WindowManager).isCrossWindowBlurEnabled
        }.getOrDefault(false)

    return GradientDrawable(
        GradientDrawable.Orientation.TL_BR,
        if (blurAvailable) {
            if (isDark) {
                intArrayOf(Color.argb(36, 255, 255, 255), Color.argb(18, 255, 255, 255), Color.argb(28, 16, 20, 28))
            } else {
                intArrayOf(Color.argb(56, 255, 255, 255), Color.argb(28, 255, 255, 255), Color.argb(30, 220, 228, 240))
            }
        } else {
            if (isDark) {
                intArrayOf(Color.rgb(28, 32, 40), Color.rgb(28, 32, 40))
            } else {
                intArrayOf(Color.rgb(246, 248, 252), Color.rgb(246, 248, 252))
            }
        },
    ).apply {
        shape = GradientDrawable.RECTANGLE
        cornerRadii = radii
        setStroke(
            max(1, density.roundToInt()),
            if (isDark) Color.argb(112, 255, 255, 255)
            else Color.argb(150, 255, 255, 255)
        )
    }
}

internal fun Window.applyGlassBlurBehind(
    blurRadiusPx: Int,
    dimAmount: Float,
) {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return

    val attributes = attributes
    val blurEnabled = runCatching {
        (this.context.getSystemService(Context.WINDOW_SERVICE) as WindowManager).isCrossWindowBlurEnabled
    }.getOrDefault(false)

    attributes.flags = attributes.flags or WindowManager.LayoutParams.FLAG_DIM_BEHIND
    if (blurEnabled) {
        attributes.flags = attributes.flags or WindowManager.LayoutParams.FLAG_BLUR_BEHIND
        attributes.setBlurBehindRadius(blurRadiusPx.coerceAtLeast(0))
        attributes.dimAmount = dimAmount.coerceIn(0f, 1f)
    } else {
        attributes.flags = attributes.flags and WindowManager.LayoutParams.FLAG_BLUR_BEHIND.inv()
        attributes.setBlurBehindRadius(0)
        attributes.dimAmount = max(dimAmount, 0.38f).coerceIn(0f, 1f)
    }
    this.attributes = attributes
}
