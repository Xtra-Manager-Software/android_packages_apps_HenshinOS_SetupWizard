/*
 * SPDX-FileCopyrightText: 2026 Gustyx-Power
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lineageos.setupwizard.henshin

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.os.SystemClock
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.View
import android.widget.SeekBar
import kotlin.math.roundToInt

/**
 * The glass slider of Settings in the colors of a page. Keys, accessibility and touch stay those of
 * [SeekBar].
 */
class HenshinSlider(context: Context, attrs: AttributeSet?) : SeekBar(context, attrs) {
    private val painter = SliderPainter(this)

    init {
        val inset = (20 * resources.displayMetrics.density).roundToInt()
        setPadding(inset, 0, inset, 0)
        background = null
        splitTrack = false
    }

    internal fun paint(palette: HenshinPalette) {
        painter.paint(palette)
        invalidate()
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        super.onMeasure(widthMeasureSpec, heightMeasureSpec)
        val target = (48 * resources.displayMetrics.density).roundToInt()
        setMeasuredDimension(
            measuredWidth,
            resolveSize(maxOf(measuredHeight, target), heightMeasureSpec),
        )
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        val handled = super.onTouchEvent(event)
        painter.touch(event, handled)
        return handled
    }

    override fun onDraw(canvas: Canvas) {
        painter.draw(
            canvas,
            paddingLeft,
            width - paddingRight,
            (progress - min).toFloat(),
            (max - min).toFloat(),
            max - min,
        )
    }

    override fun onDetachedFromWindow() {
        painter.reset()
        super.onDetachedFromWindow()
    }
}

/** View rendering of the Backdrop catalog's LiquidSlider (1.0.6), sharing the toggle's lens. */
private class SliderPainter(private val view: View) {
    private val dp = view.resources.displayMetrics.density
    private var tint = 0
    private var neutral = 0
    private var tickColor = 0
    private var line = 0
    private val glass =
        HenshinGlassThumb(view.context, trackScale = 1f, heightDp = 10f, amountDp = 14f)
    private val track = RectF()
    private val fill = RectF()
    private val knob = RectF()
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val white =
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            setShadowLayer(4 * dp, 0f, dp, 0x33000000)
        }
    private val edge =
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = dp
        }
    private val press = HenshinSpring(1f, 1000f, .001f)
    private val scaleX = HenshinSpring(.6f, 250f, .001f)
    private val scaleY = HenshinSpring(.7f, 250f, .001f)
    private val position = HenshinSpring(1f, 1000f, .001f)
    private var lastFrame = 0L
    private var tracking = false
    private var tickSteps = 0

    fun paint(palette: HenshinPalette) {
        tint = palette.accent
        neutral = palette.track
        tickColor = palette.tick
        line = palette.line
        glass.ground = palette.card
    }

    fun reset() {
        tracking = false
        lastFrame = 0L
        press.snap(0f)
        scaleX.snap(0f)
        scaleY.snap(0f)
        glass.release()
    }

    fun touch(event: MotionEvent, handled: Boolean) {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> tracking = handled && view.isEnabled
            MotionEvent.ACTION_CANCEL,
            MotionEvent.ACTION_UP -> tracking = false
            else -> return
        }
        view.invalidate()
    }

    fun draw(canvas: Canvas, left: Int, right: Int, value: Float, range: Float, steps: Int) {
        if (left >= right) return
        val fraction = if (range > 0) (value / range).coerceIn(0f, 1f) else 0f
        val rtl = view.layoutDirection == View.LAYOUT_DIRECTION_RTL
        val now = SystemClock.uptimeMillis()
        val elapsed = if (lastFrame == 0L) 0f else (now - lastFrame) * .001f
        val target = if (tracking && view.isEnabled) 1f else 0f
        press.target = target
        scaleX.target = target
        scaleY.target = target
        // Do not animate a recycled slider from the value of the previous row.
        if (press.value == 0f) position.snap(fraction) else position.target = fraction
        val moving =
            press.step(elapsed) or
                scaleX.step(elapsed) or
                scaleY.step(elapsed) or
                position.step(elapsed)
        // After a long hold, start the release spring on a fresh frame.
        lastFrame = if (moving) now else 0L
        if (moving) view.postInvalidateOnAnimation()

        val y = (view.height + view.paddingTop - view.paddingBottom) * .5f
        val progress = position.value.coerceIn(0f, 1f)
        val x = left + (right - left) * if (rtl) 1 - progress else progress
        track.set(left.toFloat(), y - 3 * dp, right.toFloat(), y + 3 * dp)
        tickSteps = if (steps > 1 && track.width() / steps >= 8 * dp) steps else 0
        fill.set(track)
        if (rtl) fill.left = x else fill.right = x
        drawTrack(canvas)

        val velocity = position.velocity / 10f
        val halfWidth =
            20 * dp * (1f + scaleX.value * .5f) / (1f - (.75f * velocity).coerceIn(-.2f, .2f))
        val halfHeight =
            12 * dp * (1f + scaleY.value * .5f) * (1f - (.25f * velocity).coerceIn(-.2f, .2f))
        val inset = minOf(halfWidth + dp, view.width / 2f)
        val center = x.coerceIn(inset, view.width - inset)
        knob.set(center - halfWidth, y - halfHeight, center + halfWidth, y + halfHeight)
        val amount = press.value.coerceIn(0f, 1f)
        val refracted = amount > .001f && glass.draw(canvas, knob, amount) { drawTrack(it) }
        white.alpha =
            when {
                !view.isEnabled -> 124
                refracted -> (255 * (1 - amount)).roundToInt()
                else -> 255
            }
        canvas.drawRoundRect(knob, halfHeight, halfHeight, white)
        edge.color =
            when {
                refracted -> Color.argb((165 * amount).roundToInt(), 255, 255, 255)
                view.isFocused -> tint
                // White on the white card of the day needs an outline.
                else -> line
            }
        canvas.drawRoundRect(knob, halfHeight, halfHeight, edge)
    }

    private fun drawTrack(canvas: Canvas) {
        paint.color = neutral
        canvas.drawRoundRect(track, 3 * dp, 3 * dp, paint)
        paint.color = tint
        if (!view.isEnabled) paint.alpha = 96
        canvas.drawRoundRect(fill, 3 * dp, 3 * dp, paint)
        if (tickSteps == 0) return
        for (i in 0..tickSteps) {
            val x = track.left + track.width() * i / tickSteps
            paint.color = if (x >= fill.left && x <= fill.right) Color.WHITE else tickColor
            if (!view.isEnabled) paint.alpha = 96
            canvas.drawCircle(x, track.centerY(), 2 * dp, paint)
        }
    }
}
