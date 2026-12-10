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
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RenderEffect
import android.graphics.Shader
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.LayerDrawable
import android.os.Build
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
                val blurred = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
                val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                        setRenderEffect(RenderEffect.createBlurEffect(26f, 26f, Shader.TileMode.CLAMP))
                    }
                }
                Canvas(blurred).drawBitmap(source, 0f, 0f, paint)
                source.recycle()
                onReady(blurred)
            },
            Handler(Looper.getMainLooper()),
        )
    }.onFailure {
        source.recycle()
    }
}
