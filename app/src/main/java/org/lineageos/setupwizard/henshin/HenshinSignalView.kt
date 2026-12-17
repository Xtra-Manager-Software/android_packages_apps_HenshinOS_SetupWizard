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
import android.graphics.Path
import android.graphics.PathMeasure
import android.util.AttributeSet
import android.view.View
import android.view.animation.DecelerateInterpolator
import android.view.animation.LinearInterpolator
import androidx.core.graphics.ColorUtils
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

/**
 * The networks as lights in the sky over the planet, the strong ones close to the ground. Waves
 * leave the ground while the phone looks for them. The network that is being joined sends its light
 * down, and once it is there a bright line stays.
 */
class HenshinSignalView(context: Context, attrs: AttributeSet? = null) : View(context, attrs) {
    private class Star(val key: String, var level: Float, val turn: Float) {
        var shown = 0f
    }

    private val density = resources.displayMetrics.density
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val way = Path()
    private val part = Path()
    private var palette = HenshinPalette(0f)
    private var stars = emptyList<Star>()
    private var active: String? = null
    private var isJoined = false
    private var time = 0f
    private var joined = 0f
    private var clock: ValueAnimator? = null
    private var joining: ValueAnimator? = null
    private var last = 0L
    private var waves = 0

    /** Where the ground is, in parts of the height, as in the [HenshinSkyView] below. */
    var horizon = .84f

    init {
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
    }

    internal fun paint(colors: HenshinPalette) {
        palette = colors
        invalidate()
    }

    internal fun show(networks: List<HenshinNetwork>) {
        val known = stars.associateBy { it.key }
        val shown = networks.take(MOST)
        val placed = shown.mapNotNullTo(mutableListOf()) { known[it.key] }
        stars =
            shown.map { network ->
                val level = network.level.toFloat()
                val star =
                    known[network.key]
                        ?: Star(network.key, level, turnOf(network.key, level, placed)).also {
                            placed += it
                        }
                star.level = level
                star
            }
        val now =
            networks.firstOrNull { it.isConnected } ?: networks.firstOrNull { it.isConnecting }
        val there = now?.isConnected == true
        if (now?.key != active || there != isJoined) {
            active = now?.key
            isJoined = there
            joining?.cancel()
            if (there && isLaidOut && ValueAnimator.areAnimatorsEnabled()) {
                joining =
                    ValueAnimator.ofFloat(0f, 1f).apply {
                        duration = 700
                        interpolator = DecelerateInterpolator(1.6f)
                        addUpdateListener {
                            joined = it.animatedValue as Float
                            invalidate()
                        }
                        start()
                    }
            } else {
                joined = if (there) 1f else 0f
            }
        }
        look()
        invalidate()
    }

    /** A place away from the edges and from the others. A network keeps it while it is there. */
    private fun turnOf(key: String, level: Float, others: List<Star>): Float {
        val seed = (key.hashCode() * 2654435761L ushr 7 and 0xFFFF) / 65535f
        return (0 until TRIES)
            .map { 22f + 136f * ((seed + it * .618f) % 1f) }
            .maxBy { turn ->
                // One level is as far away as some degrees.
                others.minOfOrNull { hypot(it.turn - turn, (it.level - level) * 16f) } ?: 0f
            }
    }

    /** Moves for a while after each change, so the display can rest on this page. */
    private fun look() {
        waves = if (active != null && !isJoined) BUSY else WAVES
        if (clock != null || !isAttachedToWindow || !ValueAnimator.areAnimatorsEnabled()) {
            if (clock == null) stars.forEach { it.shown = 1f }
            return
        }
        last = 0L
        clock =
            ValueAnimator.ofFloat(0f, 1f).apply {
                duration = WAVE_MS
                repeatCount = ValueAnimator.INFINITE
                interpolator = LinearInterpolator()
                addUpdateListener {
                    val now = it.currentPlayTime
                    val step = if (last == 0L) 0f else (now - last) / 1000f
                    last = now
                    val before = time
                    time = it.animatedValue as Float
                    if (time < before && --waves <= 0) rest()
                    stars.forEach { star -> star.shown = minOf(1f, star.shown + step * 2.2f) }
                    invalidate()
                }
                start()
            }
    }

    private fun rest() {
        post {
            clock?.cancel()
            clock = null
            time = 0f
            stars.forEach { it.shown = 1f }
            invalidate()
        }
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        look()
    }

    override fun onDetachedFromWindow() {
        clock?.cancel()
        clock = null
        joining?.cancel()
        super.onDetachedFromWindow()
    }

    private fun reach(level: Float) = height * (horizon - .16f) * (.96f - .17f * level)

    override fun onDraw(canvas: Canvas) {
        val x = width / 2f
        val y = height * horizon
        val bright = if (palette.day > .5f) 0xFF1763CF.toInt() else 0xFFCFE6FF.toInt()

        // Four distances, and the waves that run through them.
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = density
        for (level in 0..3) {
            paint.color = ColorUtils.setAlphaComponent(bright, 22)
            val r = reach(level.toFloat())
            canvas.drawArc(x - r, y - r, x + r, y + r, 180f, 180f, false, paint)
        }
        if (clock != null && !isJoined) {
            for (wave in 0..1) {
                val at = (time + wave * .5f) % 1f
                val r = reach(0f) * 1.1f * at
                paint.strokeWidth = (2.4f - 1.4f * at) * density
                paint.color = ColorUtils.setAlphaComponent(bright, (120 * (1f - at)).toInt())
                canvas.drawArc(x - r, y - r, x + r, y + r, 180f, 180f, false, paint)
            }
        }

        stars.forEach { star ->
            val angle = star.turn * PI / 180
            val r = reach(star.level)
            // The sky is wider than it is high.
            val sx = x - cos(angle).toFloat() * r * 1.22f
            val sy = y - sin(angle).toFloat() * r
            val isActive = star.key == active
            if (isActive) drawWay(canvas, sx, sy, x, y, bright)
            drawStar(canvas, sx, sy, star, isActive, bright)
        }
        drawPhone(canvas, x, y, bright)
    }

    private fun drawStar(
        canvas: Canvas,
        x: Float,
        y: Float,
        star: Star,
        isActive: Boolean,
        ink: Int,
    ) {
        val shown = star.shown
        val size = (2.4f + .55f * star.level + if (isActive) 2.2f else 0f) * density
        paint.style = Paint.Style.FILL
        paint.color = ColorUtils.setAlphaComponent(BLUE, (60 * shown).toInt())
        canvas.drawCircle(x, y, size * 2.6f * shown, paint)
        paint.color =
            ColorUtils.setAlphaComponent(
                if (isActive) BLUE else ink,
                (shown * (110 + 35 * star.level)).toInt().coerceAtMost(255),
            )
        canvas.drawCircle(x, y, size * shown, paint)
        if (isActive) {
            paint.color = Color.WHITE
            canvas.drawCircle(x, y, size * .45f, paint)
        }
    }

    /** A bow from the light down to the phone. */
    private fun drawWay(canvas: Canvas, x: Float, y: Float, toX: Float, toY: Float, ink: Int) {
        way.rewind()
        way.moveTo(x, y)
        way.quadTo(
            (x + toX) / 2 + (x - toX) * .22f,
            (y + toY) / 2 - 26 * density,
            toX,
            toY - 8 * density,
        )
        paint.style = Paint.Style.STROKE
        paint.strokeCap = Paint.Cap.ROUND
        paint.strokeWidth = 1.4f * density
        paint.color = ColorUtils.setAlphaComponent(ink, 70)
        canvas.drawPath(way, paint)
        val measure = PathMeasure(way, false)
        if (isJoined) {
            part.rewind()
            measure.getSegment(0f, measure.length * joined, part, true)
            paint.strokeWidth = 7 * density
            paint.color = ColorUtils.setAlphaComponent(BLUE, 70)
            canvas.drawPath(part, paint)
            paint.strokeWidth = 2.6f * density
            paint.color = BLUE
            canvas.drawPath(part, paint)
        } else if (clock != null) {
            for (i in 0..2) {
                val at = (time * 2 + i / 3f) % 1f
                part.rewind()
                val from = (at * 1.25f - .25f) * measure.length
                measure.getSegment(from, from + measure.length * .22f, part, true)
                paint.strokeWidth = 2.8f * density
                paint.color = BLUE
                canvas.drawPath(part, paint)
            }
        }
    }

    private fun drawPhone(canvas: Canvas, x: Float, y: Float, ink: Int) {
        val lit = if (isJoined) joined else 0f
        paint.style = Paint.Style.FILL
        paint.color = ColorUtils.setAlphaComponent(BLUE, (50 + 80 * lit).toInt())
        canvas.drawCircle(x, y - 3 * density, (13 + 7 * lit) * density, paint)
        val w = 6.5f * density
        val h = 12 * density
        paint.color = palette.card
        canvas.drawRoundRect(
            x - w,
            y - h - 3 * density,
            x + w,
            y + h - 3 * density,
            4 * density,
            4 * density,
            paint,
        )
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = 1.8f * density
        paint.color = ColorUtils.blendARGB(ink, BLUE, lit)
        canvas.drawRoundRect(
            x - w,
            y - h - 3 * density,
            x + w,
            y + h - 3 * density,
            4 * density,
            4 * density,
            paint,
        )
    }

    private companion object {
        const val MOST = 18
        const val TRIES = 9
        const val WAVE_MS = 2600L
        const val WAVES = 5
        /** Enough for the longest attempt. */
        const val BUSY = 20
        const val BLUE = 0xFF2F86F6.toInt()
    }
}

/** How strong a network is, and whether it has a lock. */
internal class HenshinBarsView(context: Context) : View(context) {
    private val density = resources.displayMetrics.density
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { strokeCap = Paint.Cap.ROUND }
    private var palette = HenshinPalette(0f)
    private var level = 0
    private var hasLock = false

    init {
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
    }

    fun set(level: Int, hasLock: Boolean) {
        this.level = level
        this.hasLock = hasLock
        invalidate()
    }

    fun paint(colors: HenshinPalette) {
        palette = colors
        invalidate()
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) =
        setMeasuredDimension((46 * density).toInt(), (22 * density).toInt())

    override fun onDraw(canvas: Canvas) {
        if (layoutDirection == LAYOUT_DIRECTION_RTL) canvas.scale(-1f, 1f, width / 2f, 0f)
        if (hasLock) {
            val x = 8 * density
            val y = height / 2f + 2.5f * density
            paint.style = Paint.Style.FILL
            paint.color = palette.inkSoft
            canvas.drawRoundRect(
                x - 5 * density,
                y - 3 * density,
                x + 5 * density,
                y + 5 * density,
                2 * density,
                2 * density,
                paint,
            )
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = 1.6f * density
            canvas.drawArc(
                x - 3.2f * density,
                y - 7.6f * density,
                x + 3.2f * density,
                y - 1.2f * density,
                180f,
                180f,
                false,
                paint,
            )
            for (side in intArrayOf(-1, 1)) {
                val leg = x + side * 3.2f * density
                canvas.drawLine(leg, y - 4.4f * density, leg, y - 2 * density, paint)
            }
        }
        // Three waves over a point, the way people know it.
        val x = width - 12 * density
        val y = height / 2f + 7 * density
        paint.style = Paint.Style.FILL
        paint.color = if (level > 0) palette.ink else palette.track
        canvas.drawCircle(x, y, 2 * density, paint)
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = 2.3f * density
        for (i in 1..3) {
            paint.color = if (level > i) palette.ink else palette.track
            val r = (1.6f + 4.1f * i) * density
            canvas.drawArc(x - r, y - r, x + r, y + r, 225f, 90f, false, paint)
        }
    }
}
