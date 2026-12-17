/*
 * SPDX-FileCopyrightText: 2026 Gustyx-Power
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lineageos.setupwizard.henshin

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.os.SystemClock
import android.util.AttributeSet
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.ViewConfiguration
import android.widget.CompoundButton
import android.widget.Switch
import androidx.core.graphics.ColorUtils
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * The glass switch of Settings in the colors of a page: a capsule of 64 x 28 dp and a thumb that
 * turns into glass while it is held or moves.
 */
class HenshinSwitch(context: Context, attrs: AttributeSet? = null) :
    CompoundButton(context, attrs) {
    // CompoundButton calls setChecked() from its constructor, before anything below exists.
    private var ready = false

    private val density = resources.displayMetrics.density
    private val slop = ViewConfiguration.get(context).scaledTouchSlop
    private val travel = 20 * density
    private val track = RectF()
    private val thumb = RectF()
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val white =
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            setShadowLayer(3 * density, 0f, density, 0x26000000)
        }
    private val edge =
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = density
        }
    private val glass = HenshinGlassThumb(context, trackScale = .75f, heightDp = 5f, amountDp = 10f)
    private val place = HenshinSpring(1f, 1000f, .001f)
    private val press = HenshinSpring(1f, 1000f, .001f)
    private val swell = HenshinSpring(.6f, 250f, .001f)
    private var lastFrame = 0L
    private var downX = 0f
    private var start = 0f
    private var held = false
    private var dragging = false
    /** Keeps the thumb made of glass until it has arrived. */
    private var sliding = false
    private var on = 0
    private var off = 0

    init {
        buttonDrawable = null
        background = null
        ready = true
        settle()
    }

    internal fun paint(palette: HenshinPalette) {
        on = palette.accent
        off = palette.track
        glass.ground = palette.card
        invalidate()
    }

    override fun getAccessibilityClassName(): CharSequence = Switch::class.java.name

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        // Room around the capsule, because the thumb grows over its edges.
        setMeasuredDimension((76 * density).roundToInt(), (48 * density).roundToInt())
    }

    override fun setChecked(checked: Boolean) {
        val changed = checked != isChecked
        super.setChecked(checked)
        if (!ready || !changed) return
        if (!isLaidOut || !ValueAnimator.areAnimatorsEnabled()) settle()
        else if (!held) {
            sliding = true
            invalidate()
        }
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (!isEnabled) return false
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                held = true
                dragging = false
                downX = event.x
                start = place.value
                invalidate()
            }
            MotionEvent.ACTION_MOVE -> {
                val x = event.x - downX
                if (!dragging && abs(x) > slop) {
                    dragging = true
                    parent.requestDisallowInterceptTouchEvent(true)
                }
                if (dragging) {
                    val way = if (layoutDirection == LAYOUT_DIRECTION_RTL) -x else x
                    place.target = (start + way / travel).coerceIn(0f, 1f)
                    invalidate()
                }
            }
            MotionEvent.ACTION_UP -> {
                val next = if (dragging) place.target > .5f else !isChecked
                held = false
                dragging = false
                sliding = true
                invalidate()
                if (next != isChecked) {
                    performHapticFeedback(
                        if (next) HapticFeedbackConstants.TOGGLE_ON
                        else HapticFeedbackConstants.TOGGLE_OFF
                    )
                    performClick()
                }
            }
            MotionEvent.ACTION_CANCEL -> {
                held = false
                dragging = false
                sliding = true
                invalidate()
            }
        }
        return true
    }

    override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()
        settle()
        glass.release()
    }

    private fun settle() {
        held = false
        dragging = false
        sliding = false
        place.snap(if (isChecked) 1f else 0f)
        press.snap(0f)
        swell.snap(0f)
        lastFrame = 0L
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        val now = SystemClock.uptimeMillis()
        val seconds = if (lastFrame == 0L) 0f else (now - lastFrame) / 1000f
        if (!dragging) place.target = if (isChecked) 1f else 0f
        if (sliding && abs(place.value - place.target) < .025f) sliding = false
        val target = if (held || sliding) 1f else 0f
        press.target = target
        swell.target = target
        val moving = place.step(seconds) or press.step(seconds) or swell.step(seconds)
        lastFrame = if (moving) now else 0L
        if (moving) postInvalidateOnAnimation()

        val fraction = place.value.coerceIn(0f, 1f)
        val x = width / 2f
        val y = height / 2f
        track.set(x - 32 * density, y - 14 * density, x + 32 * density, y + 14 * density)
        paint.color = ColorUtils.blendARGB(off, on, fraction)
        if (!isEnabled) paint.alpha = 96
        drawTrack(canvas)

        val side = if (layoutDirection == LAYOUT_DIRECTION_RTL) 1f - fraction else fraction
        val middle = track.left + 22 * density + travel * side
        val grown = 1f + .5f * swell.value
        thumb.set(
            middle - 20 * density * grown,
            y - 12 * density * grown,
            middle + 20 * density * grown,
            y + 12 * density * grown,
        )
        val round = thumb.height() / 2
        val amount = press.value.coerceIn(0f, 1f)
        val refracted = amount > .001f && glass.draw(canvas, thumb, amount) { drawTrack(it) }
        white.alpha = if (refracted) (255 * (1f - amount)).roundToInt() else 255
        canvas.drawRoundRect(thumb, round, round, white)
        if (refracted) {
            edge.color = Color.argb((140 * amount).roundToInt(), 255, 255, 255)
            canvas.drawRoundRect(thumb, round, round, edge)
        }
    }

    private fun drawTrack(canvas: Canvas) =
        canvas.drawRoundRect(track, 14 * density, 14 * density, paint)
}
