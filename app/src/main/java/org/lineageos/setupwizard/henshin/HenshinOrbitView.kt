/*
 * SPDX-FileCopyrightText: 2026 Gustyx-Power
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lineageos.setupwizard.henshin

import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.Shader
import android.util.AttributeSet
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.VelocityTracker
import android.view.View
import android.view.ViewConfiguration
import androidx.core.graphics.ColorUtils
import androidx.dynamicanimation.animation.FloatValueHolder
import androidx.dynamicanimation.animation.SpringAnimation
import androidx.dynamicanimation.animation.SpringForce
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.cos
import kotlin.math.sin

/**
 * The mark as a control: the light on the orbit is a moon at the low end and a sun at the high one.
 * It can be dragged along the ring or sent to the other end with a tap. The buttons below it do the
 * same, so it stays out of the way of TalkBack.
 */
class HenshinOrbitView(context: Context, attrs: AttributeSet? = null) : View(context, attrs) {
    private val painter = HenshinMarkPainter()
    private val density = resources.displayMetrics.density
    private val slop = ViewConfiguration.get(context).scaledTouchSlop
    private val disc = Path()
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val holder = FloatValueHolder(0f)
    private val spring =
        SpringAnimation(holder).apply {
            minimumVisibleChange = .001f
            spring = SpringForce().setDampingRatio(.78f).setStiffness(150f)
            addUpdateListener { _, value, _ -> move(value) }
        }
    private var tracker: VelocityTracker? = null
    private var downX = 0f
    private var dragging = false
    private var scale = 1f
    private var offsetX = 0f
    private var offsetY = 0f
    private var bright = false

    /** 0 is the moon, 1 the sun. */
    var position = 0f
        private set

    /** Every step of the way, for everything else that changes with the light. */
    var onMove: ((Float) -> Unit)? = null
    /** The finger or a tap has decided: true for the sun. */
    var onChoose: ((Boolean) -> Unit)? = null

    init {
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
    }

    /** The middle of the light in parts of the width. */
    val lightX: Float
        get() =
            if (width == 0) .5f else (offsetX + HenshinMarkPainter.pointX(angle) * scale) / width

    private val angle: Float
        get() = 180f + START + position * (180f - START - END)

    fun set(day: Boolean, animate: Boolean) {
        val target = if (day) 1f else 0f
        bright = day
        spring.cancel()
        if (!animate || !ValueAnimator.areAnimatorsEnabled()) {
            move(target)
            return
        }
        holder.value = position
        spring.setStartVelocity(0f)
        spring.animateToFinalPosition(target)
    }

    override fun onSizeChanged(w: Int, h: Int, oldWidth: Int, oldHeight: Int) {
        val margin = MARGIN_DP * density
        scale =
            minOf(
                (w - margin * 2) / HenshinMarkPainter.WIDTH,
                (h - margin * 2) / HenshinMarkPainter.HEIGHT,
            )
        offsetX = (w - HenshinMarkPainter.WIDTH * scale) / 2
        offsetY = (h - HenshinMarkPainter.HEIGHT * scale) / 2 - LIFT_DP * density
        post { onMove?.invoke(position) }
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = event.x
                dragging = false
                tracker?.recycle()
                tracker = VelocityTracker.obtain()
            }
            MotionEvent.ACTION_MOVE -> {
                if (!dragging && abs(event.x - downX) > slop) {
                    dragging = true
                    spring.cancel()
                    parent.requestDisallowInterceptTouchEvent(true)
                }
                if (dragging) {
                    move(positionAt(event.x, event.y))
                    if (position > .5f != bright) {
                        bright = !bright
                        performHapticFeedback(HapticFeedbackConstants.SEGMENT_TICK)
                    }
                }
            }
            MotionEvent.ACTION_UP -> {
                tracker?.addMovement(event)
                tracker?.computeCurrentVelocity(1000)
                val speed = tracker?.xVelocity ?: 0f
                val day =
                    when {
                        !dragging -> !bright
                        abs(speed) > FLING_DP * density -> speed > 0
                        else -> position > .5f
                    }
                if (!dragging) performHapticFeedback(HapticFeedbackConstants.SEGMENT_TICK)
                set(day, animate = true)
                onChoose?.invoke(day)
                release()
            }
            MotionEvent.ACTION_CANCEL -> {
                set(bright, animate = true)
                release()
            }
        }
        tracker?.addMovement(event)
        return true
    }

    private fun release() {
        dragging = false
        tracker?.recycle()
        tracker = null
    }

    private fun positionAt(x: Float, y: Float): Float {
        val along = HenshinMarkPainter.alongRing((x - offsetX) / scale, (y - offsetY) / scale)
        val turn = acos(-along.coerceIn(-1f, 1f)) / PI.toFloat() * 180f
        return ((turn - START) / (180f - START - END)).coerceIn(0f, 1f)
    }

    private fun move(value: Float) {
        position = value
        painter.day = value.coerceIn(0f, 1f)
        invalidate()
        onMove?.invoke(value.coerceIn(0f, 1f))
    }

    override fun onDraw(canvas: Canvas) {
        canvas.save()
        canvas.translate(offsetX, offsetY)
        canvas.scale(scale, scale)
        painter.drawRing(canvas, front = false)
        painter.drawLetter(canvas, HenshinMarkPainter.sheenAt(angle))
        painter.drawRing(canvas, front = true)
        canvas.restore()
        val x = offsetX + HenshinMarkPainter.pointX(angle) * scale
        val y = offsetY + HenshinMarkPainter.pointY(angle) * scale
        drawBody(canvas, x, y, RADIUS_DP * density, position.coerceIn(0f, 1f))
    }

    private fun drawBody(canvas: Canvas, x: Float, y: Float, r: Float, day: Float) {
        val halo = ColorUtils.blendARGB(0xFF6FB1FF.toInt(), 0xFFFFB84D.toInt(), day)
        paint.color = Color.BLACK
        paint.shader =
            RadialGradient(
                x,
                y,
                r * 2.7f,
                intArrayOf(
                    ColorUtils.setAlphaComponent(halo, 150),
                    ColorUtils.setAlphaComponent(halo, 46),
                    ColorUtils.setAlphaComponent(halo, 0),
                ),
                floatArrayOf(.30f, .58f, 1f),
                Shader.TileMode.CLAMP,
            )
        canvas.drawCircle(x, y, r * 2.7f, paint)
        paint.shader = null

        // The rays come out with the day.
        val out = ((day - .45f) / .55f).coerceIn(0f, 1f)
        if (out > 0f) {
            paint.color = ColorUtils.setAlphaComponent(0xFFFFB02E.toInt(), (255 * out).toInt())
            paint.strokeWidth = r * .13f
            paint.strokeCap = Paint.Cap.ROUND
            for (ray in 0 until RAYS) {
                val turn = (ray * 2 * PI / RAYS + (1 - out) * .8).toFloat()
                val from = r * 1.32f
                val to = r * (1.32f + .30f * out)
                canvas.drawLine(
                    x + cos(turn) * from,
                    y + sin(turn) * from,
                    x + cos(turn) * to,
                    y + sin(turn) * to,
                    paint,
                )
            }
        }

        canvas.save()
        disc.rewind()
        disc.addCircle(x, y, r, Path.Direction.CW)
        canvas.clipPath(disc)
        paint.color = Color.BLACK
        paint.shader =
            RadialGradient(
                x + r * .35f,
                y - r * .4f,
                r * 1.8f,
                ColorUtils.blendARGB(0xFFFAFCFF.toInt(), 0xFFFFF6D8.toInt(), day),
                ColorUtils.blendARGB(0xFF7E8CA8.toInt(), 0xFFFF9F1C.toInt(), day),
                Shader.TileMode.CLAMP,
            )
        canvas.drawCircle(x, y, r, paint)
        paint.shader = null
        paint.color = 0xFF66748F.toInt()
        paint.alpha = (80 * (1f - day)).toInt()
        canvas.drawCircle(x + r * .34f, y - r * .30f, r * .20f, paint)
        canvas.drawCircle(x + r * .50f, y + r * .30f, r * .13f, paint)
        canvas.drawCircle(x + r * .06f, y + r * .52f, r * .16f, paint)
        // The shadow leaves the moon to the left while it climbs.
        paint.color = 0xFF0A0E17.toInt()
        paint.alpha = (225 * (1f - day)).toInt()
        val away = r * (.62f + 1.7f * day)
        canvas.drawCircle(x - away, y - away * .12f, r * 1.02f, paint)
        canvas.restore()
    }

    private companion object {
        /** The light stops short of the ends of the ring, where the two halves meet. */
        const val START = 14f
        const val END = 16f
        const val RADIUS_DP = 19f
        const val MARGIN_DP = 26f
        const val LIFT_DP = 8f
        const val FLING_DP = 500f
        const val RAYS = 10
    }
}
