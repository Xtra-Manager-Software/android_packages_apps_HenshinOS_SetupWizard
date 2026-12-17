/*
 * SPDX-FileCopyrightText: 2026 Gustyx-Power
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lineageos.setupwizard.henshin

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PathMeasure
import android.graphics.RectF
import android.graphics.Shader
import android.util.AttributeSet
import android.view.View
import android.view.animation.DecelerateInterpolator
import android.view.animation.LinearInterpolator
import androidx.core.graphics.ColorUtils
import androidx.core.graphics.PathParser
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

/**
 * The metal H and its tilted orbit, on a canvas of 400 x 220. The same geometry is used by
 * IosHenshinMark in Settings. Angles on the ring start at its right end and run clockwise, so the
 * upper half, which passes in front of the letter, goes from 180 at the left to 360 at the right.
 */
internal class HenshinMarkPainter {
    private class Piece(data: String, val x: Float, val y: Float, val turn: Float) {
        val path: Path = PathParser.createPathFromPathData(data)
        val box = RectF().also { path.computeBounds(it, true) }
    }

    /** The three parts of the letter, and where each of them comes from. */
    private val pieces =
        listOf(
            Piece(
                "M123,122Q176,82 239,66Q270,58 301,52V129Q301,143 290,152L253,182V109Q253,95 239,96Q213,97 194,104Q170,112 170,132Q170,146 160,157L123,199Z",
                0f,
                86f,
                26f,
            ),
            Piece("M171,3V56Q171,67 185,68Q153,77 123,94V48Q123,34 134,25Z", -118f, -34f, -70f),
            Piece("M301,1V32Q274,37 248,47Q257,41 257,31Q257,22 265,16Z", 122f, -48f, 84f),
        )
    private val ring =
        RectF(
            RING_X - RING_WIDTH / 2,
            RING_Y - RING_HEIGHT / 2,
            RING_X + RING_WIDTH / 2,
            RING_Y + RING_HEIGHT / 2,
        )
    private val metal = Paint(Paint.ANTI_ALIAS_FLAG)
    private val sheen = Paint(Paint.ANTI_ALIAS_FLAG)
    private val shift = Matrix()
    private val orbit =
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND
            shader =
                LinearGradient(
                    ring.left,
                    0f,
                    ring.right,
                    0f,
                    intArrayOf(
                        0xFF6DB3FF.toInt(),
                        0xFF23508F.toInt(),
                        0xFF4C9BFF.toInt(),
                        0xFF9CCBFF.toInt(),
                    ),
                    floatArrayOf(0f, .3f, .7f, 1f),
                    Shader.TileMode.CLAMP,
                )
        }
    private val light = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val sheenShader =
        LinearGradient(
            -SHEEN_WIDTH,
            0f,
            SHEEN_WIDTH,
            30f,
            intArrayOf(0x00FFFFFF, 0xCCE4F0FF.toInt(), 0x00FFFFFF),
            null,
            Shader.TileMode.CLAMP,
        )

    /** Silver at night, dark steel on a bright page. */
    var day = -1f
        set(value) {
            if (field == value) return
            field = value
            metal.shader =
                LinearGradient(
                    LETTER_LEFT,
                    0f,
                    LETTER_LEFT + 62f,
                    LETTER_BOTTOM,
                    IntArray(SILVER.size) { ColorUtils.blendARGB(SILVER[it], STEEL[it], value) },
                    floatArrayOf(0f, .34f, .58f, 1f),
                    Shader.TileMode.CLAMP,
                )
        }

    /** From 0, with the parts out in space, to 1, when they have become the letter. */
    var formed = 1f

    init {
        sheen.shader = sheenShader
        day = 0f
    }

    /** Scales [canvas] to the coordinates of the mark. Returns the scale. */
    fun fit(canvas: Canvas, width: Float, height: Float): Float {
        val scale = min(width / WIDTH, height / HEIGHT)
        canvas.translate((width - WIDTH * scale) / 2, (height - HEIGHT * scale) / 2)
        canvas.scale(scale, scale)
        return scale
    }

    /** [sheenX] is where a bright band crosses the metal, if any. */
    fun drawLetter(canvas: Canvas, sheenX: Float?) {
        pieces.forEachIndexed { index, piece ->
            val part = (formed * (1f + STAGGER * 2) - index * STAGGER).coerceIn(0f, 1f)
            val left = 1f - part * part * (3f - 2f * part)
            if (part == 0f) return@forEachIndexed
            val saved = canvas.save()
            if (left > 0f) {
                canvas.translate(piece.x * left, piece.y * left)
                canvas.rotate(piece.turn * left, piece.box.centerX(), piece.box.centerY())
                val scale = 1f + .7f * left
                canvas.scale(scale, scale, piece.box.centerX(), piece.box.centerY())
            }
            metal.alpha = (255 * min(1f, part * 1.6f)).toInt()
            canvas.drawPath(piece.path, metal)
            if (sheenX != null) {
                shift.setTranslate(sheenX, 0f)
                sheenShader.setLocalMatrix(shift)
                sheen.alpha = metal.alpha
                canvas.drawPath(piece.path, sheen)
            }
            canvas.restoreToCount(saved)
        }
    }

    /** One half of the ring. With [filled], only that part of the whole ring is bright. */
    fun drawRing(canvas: Canvas, front: Boolean, filled: Float? = null, wide: Float = 1f) {
        val saved = canvas.save()
        canvas.rotate(TILT, RING_X, RING_Y)
        val start = if (front) 180f else 0f
        orbit.alpha = ((if (front) 255 else 130) * (if (filled != null) .34f else 1f)).toInt()
        orbit.strokeWidth = (if (front) 2.8f else 2.2f) * wide
        canvas.drawArc(ring, start, 180f * min(1f, formed * 1.3f), false, orbit)
        if (filled != null) {
            // The ring fills from its left end, so the first half of it is the one in front.
            val sweep = if (front) min(filled * 360f, 180f) else filled * 360f - 180f
            if (sweep > 0f) {
                light.color = glowColor()
                light.strokeWidth = 5.4f * wide
                light.strokeCap = Paint.Cap.ROUND
                canvas.drawArc(ring, start, sweep, false, light)
                light.strokeCap = Paint.Cap.BUTT
            }
        }
        canvas.restoreToCount(saved)
    }

    /** The light at [angle] with the tail behind it, as far as it lies in this half. */
    fun drawLight(
        canvas: Canvas,
        front: Boolean,
        angle: Float,
        strength: Float = 1f,
        wide: Float = 1f,
    ) {
        if (strength <= 0f) return
        val saved = canvas.save()
        canvas.rotate(TILT, RING_X, RING_Y)
        val head = ColorUtils.blendARGB(0xFFFFFFFF.toInt(), glowColor(), day)
        for (step in TAIL_STEPS downTo 0) {
            val at = (((angle - step * TAIL_DEGREES) % 360f) + 360f) % 360f
            if (at >= 180f != front) continue
            val fade = (1f - step / (TAIL_STEPS + 1f)) * strength
            light.color = glowColor()
            light.alpha = (46 * fade).toInt()
            light.strokeWidth = 11f * fade * wide
            canvas.drawArc(ring, at, TAIL_DEGREES, false, light)
            light.color = head
            light.alpha = (235 * fade * fade).toInt()
            light.strokeWidth = (1.4f + 2.2f * fade) * wide
            canvas.drawArc(ring, at, TAIL_DEGREES, false, light)
        }
        canvas.restoreToCount(saved)
    }

    private fun glowColor() = ColorUtils.blendARGB(0xFF4C9BFF.toInt(), 0xFF1E6FE0.toInt(), day)

    companion object {
        const val WIDTH = 400f
        const val HEIGHT = 220f
        private const val RING_X = 200f
        private const val RING_Y = 112f
        private const val RING_WIDTH = 392f
        private const val RING_HEIGHT = 88f
        private const val TILT = -19.5f
        private const val LETTER_LEFT = 123f
        private const val LETTER_BOTTOM = 199f
        private const val SHEEN_WIDTH = 46f
        private const val SHEEN_TRAVEL = 270f
        private const val STAGGER = .22f
        private const val TAIL_STEPS = 22
        private const val TAIL_DEGREES = 3.2f
        private val SILVER =
            intArrayOf(
                0xFFF7F9FC.toInt(),
                0xFFA3ACBD.toInt(),
                0xFFEEF1F6.toInt(),
                0xFF7F899C.toInt(),
            )
        private val STEEL =
            intArrayOf(
                0xFF56627C.toInt(),
                0xFF222B3D.toInt(),
                0xFF66748F.toInt(),
                0xFF161C2A.toInt(),
            )
        private val COS = cos(Math.toRadians(TILT.toDouble())).toFloat()
        private val SIN = sin(Math.toRadians(TILT.toDouble())).toFloat()

        /** Where [angle] is on the canvas of the mark. */
        fun pointX(angle: Float) = RING_X + along(angle) * COS - across(angle) * SIN

        fun pointY(angle: Float) = RING_Y + along(angle) * SIN + across(angle) * COS

        private fun along(angle: Float) =
            cos(Math.toRadians(angle.toDouble())).toFloat() * RING_WIDTH / 2

        private fun across(angle: Float) =
            sin(Math.toRadians(angle.toDouble())).toFloat() * RING_HEIGHT / 2

        /** How far a point lies along the ring: -1 at the left end, 1 at the right one. */
        fun alongRing(x: Float, y: Float) =
            ((x - RING_X) * COS + (y - RING_Y) * SIN) / (RING_WIDTH / 2)

        /** The band follows a light at [angle] through the upper half of the orbit. */
        fun sheenAt(angle: Float): Float? {
            val turn = ((angle % 360f) + 360f) % 360f
            if (turn <= 180f) return null
            return LETTER_LEFT - SHEEN_WIDTH + (turn - 180f) / 180f * SHEEN_TRAVEL
        }
    }
}

/** The mark of a page. It shows how far the setup has come, or it lets the light circle. */
class HenshinMarkView(context: Context, attrs: AttributeSet? = null) : View(context, attrs) {
    private val painter = HenshinMarkPainter()
    private var angle = REST
    private var circling: ValueAnimator? = null
    private var filling: ValueAnimator? = null

    var day: Float
        get() = painter.day
        set(value) {
            painter.day = value
            invalidate()
        }

    var formed: Float
        get() = painter.formed
        set(value) {
            painter.formed = value
            invalidate()
        }

    /** From 0 to 1, or null when the ring is not a progress. */
    var progress: Float? = null
        private set

    /** The light at the end of the [progress], while it follows a finger. */
    var spark = 0f
        set(value) {
            field = value
            invalidate()
        }

    fun show(progress: Float) {
        filling?.cancel()
        this.progress = progress
        invalidate()
    }

    /** The lines get thinner with the mark. A small one needs stronger ones. */
    var wide = 1f

    init {
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
    }

    fun fill(from: Float, to: Float) {
        filling?.cancel()
        if (from == to || !ValueAnimator.areAnimatorsEnabled()) {
            progress = to
            invalidate()
            return
        }
        progress = from
        filling =
            ValueAnimator.ofFloat(from, to).apply {
                duration = FILL_MS
                startDelay = FILL_DELAY_MS
                interpolator = DecelerateInterpolator(1.8f)
                addUpdateListener {
                    progress = it.animatedValue as Float
                    invalidate()
                }
                start()
            }
    }

    fun circle(run: Boolean) {
        if (run == (circling != null)) return
        circling?.cancel()
        circling = null
        if (!run || !ValueAnimator.areAnimatorsEnabled()) return
        circling =
            ValueAnimator.ofFloat(angle, angle + 360f).apply {
                duration = CIRCLE_MS
                interpolator = LinearInterpolator()
                repeatCount = ValueAnimator.INFINITE
                addUpdateListener {
                    angle = it.animatedValue as Float
                    invalidate()
                }
                start()
            }
    }

    override fun onDetachedFromWindow() {
        circling?.cancel()
        circling = null
        filling?.cancel()
        super.onDetachedFromWindow()
    }

    override fun onDraw(canvas: Canvas) {
        painter.fit(canvas, width.toFloat(), height.toFloat())
        val done = progress
        val at = if (done != null) RING_START + done * 360f else angle
        val strength = if (done != null) spark else ((formed - .55f) / .45f).coerceIn(0f, 1f)
        painter.drawRing(canvas, front = false, filled = done, wide = wide)
        painter.drawLight(canvas, front = false, at, strength, wide)
        painter.drawLetter(canvas, if (done == null) HenshinMarkPainter.sheenAt(at) else null)
        painter.drawRing(canvas, front = true, filled = done, wide = wide)
        painter.drawLight(canvas, front = true, at, strength, wide)
    }

    private companion object {
        const val REST = 292f
        const val RING_START = 180f
        const val CIRCLE_MS = 5200L
        const val FILL_MS = 1100L
        const val FILL_DELAY_MS = 260L
    }
}

/** "HENSHINOS" in the wide letters of the logo, as large as the view allows. */
class HenshinWordmarkView(context: Context, attrs: AttributeSet? = null) : View(context, attrs) {
    private class Letter(val width: Float, data: String) {
        val path: Path = PathParser.createPathFromPathData(data)
        val length =
            PathMeasure(path, false).run {
                var total = 0f
                do {
                    total += length
                } while (nextContour())
                total
            }
    }

    private val paint =
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = STROKE
            strokeJoin = Paint.Join.ROUND
        }
    private val letters =
        mapOf(
                'H' to Letter(34f, "M0,0V28M34,0V28M0,14H34"),
                'E' to Letter(32f, "M32,0H0V28H32M0,14H29"),
                'N' to Letter(34f, "M0,28V0L34,28V0"),
                'I' to Letter(0f, "M0,0V28"),
                'S' to Letter(34f, "M34,0H7Q0,0 0,7Q0,14 7,14H27Q34,14 34,21Q34,28 27,28H0"),
                'O' to Letter(34f, "M7,0H27Q34,0 34,7V21Q34,28 27,28H7Q0,28 0,21V7Q0,0 7,0Z"),
            )
            .let { all -> NAME.map(all::getValue) }
    private val total = letters.sumOf { it.width.toDouble() }.toFloat() + GAP * (NAME.length - 1)
    private val part = Path()

    /** The letters are written one after the other. */
    var written = 1f
        set(value) {
            field = value
            invalidate()
        }

    var ink = 0xFFF2F4F8.toInt()
        set(value) {
            field = value
            invalidate()
        }

    init {
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
    }

    override fun onDraw(canvas: Canvas) {
        val scale = min(width / (total + STROKE), height / (LETTER_HEIGHT + STROKE))
        canvas.translate((width - total * scale) / 2, (height - LETTER_HEIGHT * scale) / 2)
        canvas.scale(scale, scale)
        letters.forEachIndexed { index, letter ->
            paint.color = if (index < SYSTEM_START) ink else BLUE
            val done = (written * (NAME.length + SPREAD) - index) / SPREAD
            if (done >= 1f) canvas.drawPath(letter.path, paint)
            else if (done > 0f) drawPart(canvas, letter, done)
            canvas.translate(letter.width + GAP, 0f)
        }
    }

    private fun drawPart(canvas: Canvas, letter: Letter, done: Float) {
        var left = letter.length * done
        val measure = PathMeasure(letter.path, false)
        part.rewind()
        do {
            measure.getSegment(0f, min(left, measure.length), part, true)
            left -= measure.length
        } while (left > 0f && measure.nextContour())
        canvas.drawPath(part, paint)
    }

    private companion object {
        const val NAME = "HENSHINOS"
        const val SYSTEM_START = 7
        const val LETTER_HEIGHT = 28f
        const val STROKE = 4.4f
        const val GAP = 24f
        const val SPREAD = 4f
        const val BLUE = 0xFF4C9BFF.toInt()
    }
}
