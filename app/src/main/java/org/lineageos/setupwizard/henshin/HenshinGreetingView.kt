/*
 * SPDX-FileCopyrightText: 2026 Gustyx-Power
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lineageos.setupwizard.henshin

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.RenderEffect
import android.graphics.Shader
import android.util.AttributeSet
import android.util.TypedValue
import android.view.Gravity
import android.widget.FrameLayout
import android.widget.TextView
import androidx.core.animation.doOnEnd
import kotlin.math.PI
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin

/**
 * A text that melts into the next one. Both are blurred and drawn over each other, and the edge of
 * the mixture is sharpened again, so the letters flow from one word into the other.
 */
class HenshinGreetingView(context: Context, attrs: AttributeSet? = null) :
    FrameLayout(context, attrs) {
    private var shown = line()
    private var next = line()
    private var morph: ValueAnimator? = null
    private val blur = MAX_BLUR_DP * resources.displayMetrics.density

    var text: CharSequence
        get() = shown.text
        set(value) {
            morph?.cancel()
            shown.text = value
        }

    init {
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
        next.alpha = 0f
    }

    fun morphTo(value: CharSequence) {
        if (value == shown.text.toString()) return
        if (!ValueAnimator.areAnimatorsEnabled()) {
            text = value
            return
        }
        morph?.cancel()
        next.text = value
        morph =
            ValueAnimator.ofFloat(0f, 1f).apply {
                duration = MORPH_MS
                addUpdateListener { frame(it.animatedValue as Float) }
                doOnEnd {
                    shown = next.also { next = shown }
                    rest()
                    morph = null
                }
                start()
            }
    }

    override fun onDetachedFromWindow() {
        morph?.cancel()
        super.onDetachedFromWindow()
    }

    private fun frame(part: Float) {
        melt(next, part)
        melt(shown, 1f - part)
        // At both ends this is the identity, so the text does not change its weight at rest.
        val amount = sin(part * PI).toFloat()
        val matrix = ColorMatrix()
        matrix.array[18] = 1f + (CONTRAST - 1f) * amount
        matrix.array[19] = -CUT * CONTRAST * 255f * amount
        setRenderEffect(RenderEffect.createColorFilterEffect(ColorMatrixColorFilter(matrix)))
    }

    private fun melt(view: TextView, part: Float) {
        view.alpha = part.coerceIn(0f, 1f).pow(.45f)
        val radius = min(blur, (1f / max(part, .02f) - 1f) * blur * .16f)
        view.setRenderEffect(
            if (radius < .4f) null
            else RenderEffect.createBlurEffect(radius, radius, Shader.TileMode.DECAL)
        )
    }

    private fun rest() {
        setRenderEffect(null)
        shown.alpha = 1f
        shown.setRenderEffect(null)
        next.alpha = 0f
        next.setRenderEffect(null)
    }

    private fun line() =
        TextView(context).also {
            it.gravity = Gravity.CENTER
            it.maxLines = 1
            it.includeFontPadding = false
            it.setTextColor(0xFFF2F4F8.toInt())
            it.useWideFont(weight = 420, width = 124)
            it.setAutoSizeTextTypeUniformWithConfiguration(
                MIN_SP,
                MAX_SP,
                1,
                TypedValue.COMPLEX_UNIT_SP,
            )
            addView(it, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        }

    private companion object {
        const val MORPH_MS = 900L
        const val MAX_BLUR_DP = 14f
        const val CONTRAST = 14f
        const val CUT = .34f
        const val MIN_SP = 22
        const val MAX_SP = 46
    }
}
