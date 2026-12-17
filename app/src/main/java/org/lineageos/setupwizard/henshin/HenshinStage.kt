/*
 * SPDX-FileCopyrightText: 2026 Gustyx-Power
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lineageos.setupwizard.henshin

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.RenderEffect
import android.graphics.RenderNode
import android.graphics.Shader
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.View
import android.view.animation.PathInterpolator
import android.widget.FrameLayout
import android.widget.RadioButton
import androidx.core.graphics.ColorUtils
import androidx.dynamicanimation.animation.DynamicAnimation
import androidx.dynamicanimation.animation.SpringAnimation
import androidx.dynamicanimation.animation.SpringForce
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

/**
 * A wallpaper with a pane of glass on it, which a finger can move around. The pane is the only
 * child. Its surface is that of the glass fields in Settings, with the same numbers.
 */
class HenshinStageLayout(context: Context, attrs: AttributeSet? = null) :
    FrameLayout(context, attrs) {
    private val density = resources.displayMetrics.density
    private val paint = Paint(Paint.FILTER_BITMAP_FLAG)
    private val rim = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val surface = Paint(Paint.ANTI_ALIAS_FLAG)
    private val shadow =
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.BLACK
            setShadowLayer(20 * density, 0f, 8 * density, 0x66000000)
        }
    private val hole = Path()
    private val shape = Path()
    private val box = RectF()
    private val node = RenderNode("HenshinPane")
    private var shown: Bitmap? = null
    private var coming: Bitmap? = null
    private var opening = 0f
    private var openingX = 0f
    private var opener: ValueAnimator? = null
    private var downX = 0f
    private var downY = 0f
    private var held = false

    private val pane: View
        get() = getChildAt(0)

    private val homeX by lazy { spring(DynamicAnimation.TRANSLATION_X) }
    private val homeY by lazy { spring(DynamicAnimation.TRANSLATION_Y) }

    /** From 0, clear, to 100. */
    var intensity = 50
        set(value) {
            field = value
            invalidate()
        }

    var day = 0f
        set(value) {
            field = value
            invalidate()
        }

    init {
        setWillNotDraw(false)
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
    }

    /** The new sky opens like a planet that rises at [x], in parts of the width. */
    fun show(sky: Bitmap, x: Float, animate: Boolean) {
        opener?.cancel()
        coming?.let { shown = it }
        if (!animate || shown == null || !ValueAnimator.areAnimatorsEnabled()) {
            shown = sky
            coming = null
            invalidate()
            return
        }
        coming = sky
        openingX = x
        opener =
            ValueAnimator.ofFloat(0f, 1f).apply {
                duration = OPEN_MS
                interpolator = PathInterpolator(.3f, 0f, .15f, 1f)
                addUpdateListener {
                    opening = it.animatedValue as Float
                    invalidate()
                }
                addListener(
                    object : AnimatorListenerAdapter() {
                        override fun onAnimationEnd(animation: Animator) {
                            shown = coming ?: shown
                            coming = null
                            invalidate()
                        }
                    }
                )
                start()
            }
    }

    override fun onDetachedFromWindow() {
        opener?.cancel()
        node.discardDisplayList()
        super.onDetachedFromWindow()
    }

    override fun onDraw(canvas: Canvas) {
        drawSky(canvas, light = true)
        drawGlass(canvas)
    }

    private fun drawSky(canvas: Canvas, light: Boolean) {
        shown?.let { canvas.drawBitmap(it, 0f, 0f, paint) } ?: canvas.drawColor(NIGHT)
        val next = coming ?: return
        val x = openingX * width
        val y = height.toFloat()
        val r = hypot(maxOf(x, width - x), y) * opening
        if (r <= 0f) return
        hole.rewind()
        hole.addCircle(x, y, r, Path.Direction.CW)
        val saved = canvas.save()
        canvas.clipPath(hole)
        canvas.drawBitmap(next, 0f, 0f, paint)
        canvas.restoreToCount(saved)
        if (!light) return
        for (step in 0..2) {
            rim.shader = null
            rim.strokeWidth = (1.6f + step * 5f) * density
            rim.color =
                ColorUtils.setAlphaComponent(
                    0xFFCFE6FF.toInt(),
                    ((if (step == 0) 235 else 60 / step) * (1f - opening)).toInt(),
                )
            canvas.drawCircle(x, y, r, rim)
        }
    }

    private fun drawGlass(canvas: Canvas) {
        val view = pane
        if (view.width == 0 || !canvas.isHardwareAccelerated) return
        val scale = view.scaleX
        val middleX = view.x + view.width / 2f
        val middleY = view.y + view.height / 2f
        val halfWidth = view.width * scale / 2
        val halfHeight = view.height * scale / 2
        box.set(
            middleX - halfWidth,
            middleY - halfHeight,
            middleX + halfWidth,
            middleY + halfHeight,
        )
        val round = PANE_RADIUS_DP * density * scale
        canvas.drawRoundRect(box, round, round, shadow)

        node.setPosition(0, 0, ceil(box.width()).toInt(), ceil(box.height()).toInt())
        val recording = node.beginRecording()
        recording.translate(-box.left, -box.top)
        drawSky(recording, light = false)
        node.endRecording()
        node.setRenderEffect(glass(box.width(), box.height(), round))
        val saved = canvas.save()
        shape.rewind()
        shape.addRoundRect(box, round, round, Path.Direction.CW)
        canvas.clipPath(shape)
        canvas.translate(box.left, box.top)
        canvas.drawRenderNode(node)
        canvas.restoreToCount(saved)

        surface.color = ColorUtils.setAlphaComponent(tone(), (255 * fill()).toInt())
        canvas.drawRoundRect(box, round, round, surface)
        rim.strokeWidth = 1.2f * density
        rim.color = Color.BLACK
        rim.shader =
            LinearGradient(
                box.left,
                box.top,
                box.right,
                box.bottom,
                intArrayOf(0x99FFFFFF.toInt(), 0x1FFFFFFF, 0x14FFFFFF, 0x73FFFFFF),
                floatArrayOf(0f, .34f, .66f, 1f),
                Shader.TileMode.CLAMP,
            )
        box.inset(rim.strokeWidth / 2, rim.strokeWidth / 2)
        canvas.drawRoundRect(box, round, round, rim)
    }

    /** The color of the cards in Settings. */
    private fun tone() = ColorUtils.blendARGB(0xFF1C1C1E.toInt(), Color.WHITE, day)

    /** As IosGlassIntensity.opacity() for the fields of Settings. */
    private fun fill(): Float {
        val delta = (intensity - 50) / 50f
        return .6f + delta * (if (delta < 0) .6f - .42f else .88f - .6f)
    }

    /** Whether the pane is bright over [sky], for the texts on it. */
    fun isPaneBright(sky: Float): Boolean {
        val tone = ColorUtils.calculateLuminance(tone()).toFloat()
        return sky * (1f - fill()) + tone * fill() > .42f
    }

    private fun glass(width: Float, height: Float, round: Float): RenderEffect {
        val vivid = ColorMatrix().apply { setSaturation(1.5f) }
        val blur = 12 * density
        val soft =
            RenderEffect.createBlurEffect(
                blur,
                blur,
                RenderEffect.createColorFilterEffect(ColorMatrixColorFilter(vivid)),
                Shader.TileMode.CLAMP,
            )
        val lens = HenshinGlassShader.lens() ?: return soft
        lens.setFloatUniform("size", width, height)
        lens.setFloatUniform("offset", 0f, 0f)
        lens.setFloatUniform("cornerRadii", round, round, round, round)
        lens.setFloatUniform("refractionHeight", 16 * density)
        lens.setFloatUniform("refractionAmount", -32 * density)
        lens.setFloatUniform("depthEffect", 0f)
        lens.setFloatUniform("chromaticAberration", 0f)
        return RenderEffect.createChainEffect(
            RenderEffect.createRuntimeShaderEffect(lens, "content"),
            soft,
        )
    }

    override fun onInterceptTouchEvent(event: MotionEvent) = true

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean {
        val view = pane
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                val room = 14 * density
                held =
                    event.x in view.x - room..view.x + view.width + room &&
                        event.y in view.y - room..view.y + view.height + room
                // Elsewhere the page scrolls.
                if (!held) return false
                parent.requestDisallowInterceptTouchEvent(true)
                homeX.cancel()
                homeY.cancel()
                downX = event.x - view.translationX
                downY = event.y - view.translationY
                lift(1.05f)
            }
            MotionEvent.ACTION_MOVE ->
                if (held) {
                    view.translationX = event.x - downX
                    view.translationY = event.y - downY
                    invalidate()
                }
            MotionEvent.ACTION_UP,
            MotionEvent.ACTION_CANCEL ->
                if (held) {
                    held = false
                    lift(1f)
                    settle()
                }
        }
        return held || event.actionMasked == MotionEvent.ACTION_UP
    }

    private fun lift(scale: Float) {
        pane
            .animate()
            .scaleX(scale)
            .scaleY(scale)
            .setDuration(if (ValueAnimator.areAnimatorsEnabled()) 220 else 0)
            .setUpdateListener { invalidate() }
            .start()
    }

    /** It stays where it was let go, unless that is over the edge. */
    private fun settle() {
        val view = pane
        val room = 14 * density
        val x = view.x.coerceIn(room, width - view.width - room) - view.left
        val y = view.y.coerceIn(room, height - view.height - room) - view.top
        if (!ValueAnimator.areAnimatorsEnabled()) {
            view.translationX = x
            view.translationY = y
            invalidate()
            return
        }
        homeX.animateToFinalPosition(x)
        homeY.animateToFinalPosition(y)
    }

    private fun spring(property: DynamicAnimation.ViewProperty) =
        SpringAnimation(pane, property).apply {
            spring = SpringForce().setDampingRatio(.62f).setStiffness(320f)
            addUpdateListener { _, _, _ -> invalidate() }
        }

    private companion object {
        const val NIGHT = 0xFF06070A.toInt()
        const val PANE_RADIUS_DP = 26f
        const val OPEN_MS = 820L
    }
}

/** A wallpaper as a small planet. The chosen one has an orbit. */
class HenshinPlanetButton(context: Context, attrs: AttributeSet? = null) :
    RadioButton(context, attrs) {
    // CompoundButton calls setChecked() from its constructor, before anything below exists.
    private var ready = false

    private val density = resources.displayMetrics.density
    private val ball = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val shade = Paint(Paint.ANTI_ALIAS_FLAG)
    private val line =
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND
        }
    private val orbit = RectF()
    private var sky: Bitmap? = null
    private var chosen = 0f
    private var turn = 0f
    private var animator: ValueAnimator? = null
    private var palette = HenshinPalette(0f)

    init {
        buttonDrawable = null
        background = null
        minWidth = 0
        minHeight = 0
        ready = true
    }

    /** The side of the picture it shows, in pixels. */
    val ballSize: Int
        get() = (BALL_DP * 2 * density).toInt()

    fun show(bitmap: Bitmap) {
        sky = bitmap
        ball.shader = BitmapShader(bitmap, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
        place()
        invalidate()
    }

    internal fun paint(colors: HenshinPalette) {
        palette = colors
        invalidate()
    }

    override fun setChecked(checked: Boolean) {
        val changed = checked != isChecked
        super.setChecked(checked)
        if (!ready || !changed) return
        val target = if (checked) 1f else 0f
        animator?.cancel()
        if (!isLaidOut || !ValueAnimator.areAnimatorsEnabled()) {
            chosen = target
            turn = 0f
            invalidate()
            return
        }
        val from = chosen
        animator =
            ValueAnimator.ofFloat(0f, 1f).apply {
                duration = if (checked) 900 else 260
                interpolator = PathInterpolator(.2f, .7f, .2f, 1f)
                addUpdateListener {
                    val part = it.animatedValue as Float
                    chosen = from + (target - from) * minOf(1f, part * 1.8f)
                    turn = if (checked) (part - 1f) * 300f else 0f
                    invalidate()
                }
                start()
            }
    }

    override fun onSizeChanged(w: Int, h: Int, oldWidth: Int, oldHeight: Int) {
        super.onSizeChanged(w, h, oldWidth, oldHeight)
        place()
        val r = BALL_DP * density
        val x = w / 2f
        val y = h / 2f
        shade.shader =
            LinearGradient(
                x + r * .7f,
                y - r * .8f,
                x - r * .7f,
                y + r * .8f,
                intArrayOf(0x2EFFFFFF, 0x00000000, 0x73000000),
                floatArrayOf(0f, .42f, 1f),
                Shader.TileMode.CLAMP,
            )
    }

    private fun place() {
        val picture = sky ?: return
        ball.shader?.setLocalMatrix(
            Matrix().apply {
                setTranslate((width - picture.width) / 2f, (height - picture.height) / 2f)
            }
        )
    }

    override fun onDraw(canvas: Canvas) {
        val x = width / 2f
        val y = height / 2f
        val r = BALL_DP * density * (1f - .14f * chosen)
        val half = 1.36f * BALL_DP * density * (.8f + .2f * chosen)
        orbit.set(x - half, y - half * .30f, x + half, y + half * .30f)
        if (chosen > 0f) drawOrbit(canvas, x, y, front = false)
        if (sky != null) canvas.drawCircle(x, y, r, ball)
        canvas.drawCircle(x, y, r, shade)
        line.strokeWidth = density
        line.color = if (palette.isBright) 0x290B1220 else 0x4DFFFFFF
        canvas.drawCircle(x, y, r - density / 2, line)
        if (chosen > 0f) drawOrbit(canvas, x, y, front = true)
        if (isFocused) {
            line.strokeWidth = 2 * density
            line.color = palette.accent
            canvas.drawCircle(x, y, half + 2 * density, line)
        }
    }

    /** Tilted like the one of the mark, and the upper half passes in front as well. */
    private fun drawOrbit(canvas: Canvas, x: Float, y: Float, front: Boolean) {
        canvas.save()
        canvas.rotate(-19.5f, x, y)
        line.strokeWidth = (if (front) 2.4f else 1.6f) * density
        line.color = ColorUtils.setAlphaComponent(palette.accent, (255 * chosen).toInt())
        canvas.drawArc(orbit, if (front) 180f else 0f, 180f, false, line)
        val angle = Math.toRadians((LIGHT + turn).toDouble())
        if (sin(angle) < 0 == front) {
            line.style = Paint.Style.FILL
            line.color = if (palette.isBright) palette.accent else Color.WHITE
            line.alpha = (255 * chosen).toInt()
            canvas.drawCircle(
                x + cos(angle).toFloat() * orbit.width() / 2,
                y + sin(angle).toFloat() * orbit.height() / 2,
                3.2f * density,
                line,
            )
            line.style = Paint.Style.STROKE
        }
        canvas.restore()
    }

    private companion object {
        const val BALL_DP = 23f
        const val LIGHT = 318f
    }
}
