/*
 * SPDX-FileCopyrightText: 2026 Gustyx-Power
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lineageos.setupwizard.henshin

import android.content.Context
import android.graphics.BlendMode
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.Shader
import android.util.AttributeSet
import android.widget.FrameLayout
import androidx.core.graphics.ColorUtils

/**
 * The last page, through which the home screen breaks: a hole with a lit rim grows from a point
 * until nothing of the page is left. Before that a light gathers under the finger.
 */
class HenshinRevealLayout(context: Context, attrs: AttributeSet? = null) :
    FrameLayout(context, attrs) {
    private val density = resources.displayMetrics.density
    private val hole = Paint(Paint.ANTI_ALIAS_FLAG).apply { blendMode = BlendMode.CLEAR }
    private val rim = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val light = Paint(Paint.ANTI_ALIAS_FLAG)

    var centerX = 0f
    var centerY = 0f

    /** The radius of the hole. */
    var radius = 0f
        set(value) {
            field = value
            invalidate()
        }

    /** How bright the rim of the hole is. */
    var shine = 1f

    private var touchX = 0f
    private var touchY = 0f
    private var touched = 0f

    /** The light under the finger, from 0 to 1. */
    fun gather(x: Float, y: Float, amount: Float) {
        touchX = x
        touchY = y
        touched = amount
        invalidate()
    }

    override fun dispatchDraw(canvas: Canvas) {
        if (radius <= 0f) {
            super.dispatchDraw(canvas)
            if (touched > 0f) glow(canvas, touchX, touchY, (36 + 70 * touched) * density, touched)
            return
        }
        val layer = canvas.saveLayer(0f, 0f, width.toFloat(), height.toFloat(), null)
        super.dispatchDraw(canvas)
        canvas.drawCircle(centerX, centerY, radius, hole)
        canvas.restoreToCount(layer)
        for ((wide, alpha) in RIMS) {
            rim.strokeWidth = wide * density
            rim.color = ColorUtils.setAlphaComponent(RIM_COLOR, (alpha * shine).toInt())
            canvas.drawCircle(centerX, centerY, radius, rim)
        }
    }

    private fun glow(canvas: Canvas, x: Float, y: Float, reach: Float, strength: Float) {
        light.shader =
            RadialGradient(
                x,
                y,
                reach,
                intArrayOf(
                    ColorUtils.setAlphaComponent(RIM_COLOR, (120 * strength).toInt()),
                    ColorUtils.setAlphaComponent(BLUE, (70 * strength).toInt()),
                    ColorUtils.setAlphaComponent(BLUE, 0),
                ),
                floatArrayOf(0f, .35f, 1f),
                Shader.TileMode.CLAMP,
            )
        canvas.drawCircle(x, y, reach, light)
    }

    private companion object {
        const val RIM_COLOR = 0xFFDCEBFF.toInt()
        const val BLUE = 0xFF3F8CFF.toInt()
        /** Widths in dp and their strength, from the halo to the line. */
        val RIMS = listOf(46f to 16f, 26f to 26f, 12f to 54f, 3f to 255f)
    }
}
