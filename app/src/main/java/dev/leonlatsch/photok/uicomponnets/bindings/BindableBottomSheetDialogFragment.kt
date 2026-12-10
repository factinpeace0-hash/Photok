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

package dev.leonlatsch.photok.uicomponnets.bindings

import android.app.Activity
import android.graphics.Bitmap
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.LayerDrawable
import android.os.Handler
import android.os.Looper
import android.view.PixelCopy
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.view.ViewOutlineProvider
import androidx.annotation.LayoutRes
import androidx.databinding.DataBindingUtil
import androidx.databinding.ViewDataBinding
import com.google.android.material.bottomsheet.BottomSheetDialogFragment
import dev.leonlatsch.photok.uicomponnets.base.createGlassPopupBackground

/**
 * Base for all BottomSheetDialogs that use data binding.
 *
 * @param BindingType The type of the generated binding
 * @param layout The layout resource id
 *
 * @since 1.0.0
 * @author Leon Latsch
 */
abstract class BindableBottomSheetDialogFragment<BindingType : ViewDataBinding>(
    @LayoutRes private val layout: Int
) : BottomSheetDialogFragment(), Bindable<BindingType> {

    final override lateinit var binding: BindingType

    override fun onStart() {
        super.onStart()

        dialog?.window?.apply {
            setBackgroundDrawable(ColorDrawable(android.graphics.Color.TRANSPARENT))
            addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
            setDimAmount(0.34f)
        }

        dialog?.findViewById<View>(com.google.android.material.R.id.design_bottom_sheet)?.let { sheet ->
            sheet.background = requireContext().createGlassPopupBackground(topCornersOnly = true)
            sheet.clipToOutline = true
            sheet.outlineProvider = ViewOutlineProvider.BACKGROUND
            captureStaticGlassBackdrop(requireActivity()) { bitmap ->
                if (isAdded && sheet.isAttachedToWindow) {
                    sheet.background = LayerDrawable(
                        arrayOf(
                            BitmapDrawable(resources, bitmap),
                            requireContext().createGlassPopupBackground(topCornersOnly = true),
                        ),
                    )
                    sheet.clipToOutline = true
                    sheet.invalidate()
                } else {
                    bitmap.recycle()
                }
            }
        }
    }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View? {
        binding = DataBindingUtil.inflate(inflater, layout, container, false)
        bind(binding)
        return binding.root
    }

    override fun bind(binding: BindingType) {
        binding.lifecycleOwner = viewLifecycleOwner
    }
}

private fun captureStaticGlassBackdrop(activity: Activity, onReady: (Bitmap) -> Unit) {
    val decor = activity.window.decorView
    val width = decor.width
    val height = decor.height
    if (width <= 0 || height <= 0) return

    val source = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
    runCatching {
        PixelCopy.request(
            activity.window,
            source,
            { result ->
                if (result != PixelCopy.SUCCESS) {
                    source.recycle()
                    return@request
                }
                val scaled = Bitmap.createScaledBitmap(
                    source,
                    (width / 3).coerceAtLeast(1),
                    (height / 3).coerceAtLeast(1),
                    true,
                )
                source.recycle()
                Thread(
                    {
                        val blurred = boxBlur(scaled, radius = 10)
                        Handler(Looper.getMainLooper()).post { onReady(blurred) }
                    },
                    "moment-static-glass-blur",
                ).start()
            },
            Handler(Looper.getMainLooper()),
        )
    }.onFailure {
        source.recycle()
    }
}


private fun boxBlur(bitmap: Bitmap, radius: Int): Bitmap {
    val width = bitmap.width
    val height = bitmap.height
    val source = IntArray(width * height)
    val horizontal = IntArray(width * height)
    val output = IntArray(width * height)
    bitmap.getPixels(source, 0, width, 0, 0, width, height)
    val windowSize = radius * 2 + 1

    for (y in 0 until height) {
        for (x in 0 until width) {
            var alpha = 0
            var red = 0
            var green = 0
            var blue = 0
            for (offset in -radius..radius) {
                val color = source[y * width + (x + offset).coerceIn(0, width - 1)]
                alpha += color ushr 24
                red += (color shr 16) and 0xFF
                green += (color shr 8) and 0xFF
                blue += color and 0xFF
            }
            horizontal[y * width + x] =
                ((alpha / windowSize) shl 24) or
                ((red / windowSize) shl 16) or
                ((green / windowSize) shl 8) or
                (blue / windowSize)
        }
    }

    for (y in 0 until height) {
        for (x in 0 until width) {
            var alpha = 0
            var red = 0
            var green = 0
            var blue = 0
            for (offset in -radius..radius) {
                val color = horizontal[(y + offset).coerceIn(0, height - 1) * width + x]
                alpha += color ushr 24
                red += (color shr 16) and 0xFF
                green += (color shr 8) and 0xFF
                blue += color and 0xFF
            }
            output[y * width + x] =
                ((alpha / windowSize) shl 24) or
                ((red / windowSize) shl 16) or
                ((green / windowSize) shl 8) or
                (blue / windowSize)
        }
    }

    val blurred = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
    blurred.setPixels(output, 0, width, 0, 0, width, height)
    bitmap.recycle()
    return blurred
}
