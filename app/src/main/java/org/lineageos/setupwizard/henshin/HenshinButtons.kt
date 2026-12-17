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
import android.graphics.RectF
import android.graphics.Shader
import android.util.AttributeSet
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.animation.DecelerateInterpolator
import android.view.animation.OvershootInterpolator
import android.widget.Button
import android.widget.RadioButton
import androidx.core.graphics.ColorUtils

/** Sinks a little under the finger. */
internal fun View.sink(pressed: Boolean) {
    val target = if (pressed) .965f else 1f
    if (!ValueAnimator.areAnimatorsEnabled()) return
    animate()
        .scaleX(target)
        .scaleY(target)
        .setDuration(if (pressed) 110 else 320)
        .setInterpolator(if (pressed) DecelerateInterpolator() else OvershootInterpolator(2.4f))
        .start()
}

/** The main button: a blue capsule with a lit rim, along which a light runs when it is pressed. */
class HenshinButton(context: Context, attrs: AttributeSet? = null) : Button(context, attrs) {
    private val density = resources.displayMetrics.density
    private val box = RectF()
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val plain = Paint(Paint.ANTI_ALIAS_FLAG)
    private val rim =
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 1.2f * density
        }
    private val spark =
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 2.2f * density
        }
    private var sparkShader: LinearGradient? = null
    private val shift = Matrix()
    private var run = 1f
    private var runner: ValueAnimator? = null
    private var calm: HenshinPalette? = null

    init {
        background = null
        stateListAnimator = null
        isAllCaps = false
        gravity = Gravity.CENTER
        minHeight = (56 * density).toInt()
        minimumHeight = minHeight
        val side = (24 * density).toInt()
        val top = (14 * density).toInt()
        setPadding(side, top, side, top)
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 17f)
        setTextColor(0xFFFFFFFF.toInt())
        useWideFont(weight = 640, width = 108)
    }

    /** With a palette it is only an outline, for a way that is there but not the usual one. */
    internal fun calm(palette: HenshinPalette?) {
        calm = palette
        setTextColor(palette?.ink ?: 0xFFFFFFFF.toInt())
        invalidate()
    }

    override fun setPressed(pressed: Boolean) {
        val changed = pressed != isPressed
        super.setPressed(pressed)
        if (!changed) return
        sink(pressed)
        if (pressed && calm == null) spark()
    }

    override fun setEnabled(enabled: Boolean) {
        super.setEnabled(enabled)
        alpha = if (enabled) 1f else .42f
    }

    private fun spark() {
        if (runner?.isRunning == true || !ValueAnimator.areAnimatorsEnabled()) return
        runner =
            ValueAnimator.ofFloat(0f, 1f).apply {
                duration = 620
                interpolator = DecelerateInterpolator()
                addUpdateListener {
                    run = it.animatedValue as Float
                    invalidate()
                }
                start()
            }
    }

    override fun onSizeChanged(w: Int, h: Int, oldWidth: Int, oldHeight: Int) {
        super.onSizeChanged(w, h, oldWidth, oldHeight)
        fill.shader =
            LinearGradient(
                0f,
                h.toFloat(),
                w.toFloat(),
                0f,
                intArrayOf(0xFF1450B4.toInt(), 0xFF1F69DC.toInt(), 0xFF2E7FEF.toInt()),
                floatArrayOf(0f, .55f, 1f),
                Shader.TileMode.CLAMP,
            )
        rim.shader =
            LinearGradient(
                0f,
                0f,
                0f,
                h.toFloat(),
                intArrayOf(0xB3D5E8FF.toInt(), 0x1FFFFFFF, 0x00FFFFFF),
                floatArrayOf(0f, .4f, 1f),
                Shader.TileMode.CLAMP,
            )
        val reach = w * .26f
        sparkShader =
            LinearGradient(
                -reach,
                0f,
                reach,
                0f,
                intArrayOf(0x00FFFFFF, 0xFFFFFFFF.toInt(), 0x00FFFFFF),
                null,
                Shader.TileMode.CLAMP,
            )
    }

    override fun onDraw(canvas: Canvas) {
        val radius = minOf(height / 2f, 30 * density)
        box.set(0f, 0f, width.toFloat(), height.toFloat())
        calm?.let {
            plain.style = Paint.Style.FILL
            plain.color = it.card
            canvas.drawRoundRect(box, radius, radius, plain)
            box.inset(density / 2, density / 2)
            plain.style = Paint.Style.STROKE
            plain.strokeWidth = if (isFocused) 2 * density else density
            plain.color = if (isFocused) it.accent else it.line
            canvas.drawRoundRect(box, radius, radius, plain)
            super.onDraw(canvas)
            return
        }
        canvas.drawRoundRect(box, radius, radius, fill)
        val half = rim.strokeWidth / 2
        box.inset(half, half)
        canvas.drawRoundRect(box, radius - half, radius - half, rim)
        if (run < 1f) {
            shift.setTranslate(width * (run * 1.5f - .25f), 0f)
            sparkShader?.setLocalMatrix(shift)
            spark.shader = sparkShader
            spark.alpha = (255 * (1f - run)).toInt()
            canvas.drawRoundRect(box, radius - half, radius - half, spark)
        }
        super.onDraw(canvas)
    }
}

/** One of a few answers. The chosen one lights up from within. */
class HenshinChoice(context: Context, attrs: AttributeSet? = null) : RadioButton(context, attrs) {
    // CompoundButton calls setChecked() from its constructor, before anything below exists.
    private var ready = false

    private val density = resources.displayMetrics.density
    private val box = RectF()
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private var palette = HenshinPalette(0f)
    private var chosen = 0f
    private var animator: ValueAnimator? = null

    init {
        buttonDrawable = null
        background = null
        stateListAnimator = null
        gravity = Gravity.CENTER
        textAlignment = TEXT_ALIGNMENT_GRAVITY
        minHeight = (48 * density).toInt()
        minimumHeight = minHeight
        val side = (10 * density).toInt()
        val top = (10 * density).toInt()
        setPadding(side, top, side, top)
        useWideFont(weight = 560, width = 104)
        ready = true
    }

    internal fun paint(colors: HenshinPalette) {
        palette = colors
        setTextColor(ColorUtils.blendARGB(colors.inkSoft, colors.ink, chosen))
        invalidate()
    }

    override fun setChecked(checked: Boolean) {
        val changed = checked != isChecked
        super.setChecked(checked)
        if (!changed || !ready) return
        val target = if (checked) 1f else 0f
        animator?.cancel()
        if (!isLaidOut || !ValueAnimator.areAnimatorsEnabled()) {
            chosen = target
            paint(palette)
            return
        }
        animator =
            ValueAnimator.ofFloat(chosen, target).apply {
                duration = 260
                addUpdateListener {
                    chosen = it.animatedValue as Float
                    paint(palette)
                }
                start()
            }
    }

    override fun setPressed(pressed: Boolean) {
        val changed = pressed != isPressed
        super.setPressed(pressed)
        if (changed) sink(pressed)
    }

    override fun onDraw(canvas: Canvas) {
        val radius = minOf(height / 2f, 26 * density)
        val edge = density * (1f + .6f * chosen)
        box.set(0f, 0f, width.toFloat(), height.toFloat())
        box.inset(edge / 2, edge / 2)
        paint.style = Paint.Style.FILL
        paint.color =
            ColorUtils.compositeColors(
                ColorUtils.setAlphaComponent(
                    palette.accentSoft,
                    ((palette.accentSoft ushr 24) * chosen).toInt(),
                ),
                palette.card,
            )
        canvas.drawRoundRect(box, radius, radius, paint)
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = edge
        paint.color = ColorUtils.blendARGB(palette.line, palette.accent, chosen)
        canvas.drawRoundRect(box, radius, radius, paint)
        super.onDraw(canvas)
    }
}

/** A ring with an arrow that points up, the button next to the swipe. */
class HenshinLiftButton(context: Context, attrs: AttributeSet? = null) : View(context, attrs) {
    private val density = resources.displayMetrics.density
    private val paint =
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
        }
    private var bob = 0f
    private var bobbing: ValueAnimator? = null

    init {
        isClickable = true
        isFocusable = true
    }

    /** Two arrows that chase each other upwards. */
    fun invite(run: Boolean) {
        if (run == (bobbing != null)) return
        bobbing?.cancel()
        bobbing = null
        bob = 0f
        invalidate()
        if (!run || !ValueAnimator.areAnimatorsEnabled()) return
        bobbing =
            ValueAnimator.ofFloat(0f, 1f).apply {
                duration = 1900
                repeatCount = ValueAnimator.INFINITE
                addUpdateListener {
                    bob = it.animatedValue as Float
                    invalidate()
                }
                start()
            }
    }

    override fun onDetachedFromWindow() {
        invite(false)
        super.onDetachedFromWindow()
    }

    override fun getAccessibilityClassName(): CharSequence = Button::class.java.name

    override fun setPressed(pressed: Boolean) {
        val changed = pressed != isPressed
        super.setPressed(pressed)
        if (changed) sink(pressed)
    }

    override fun onDraw(canvas: Canvas) {
        val x = width / 2f
        val y = height / 2f
        val r = minOf(width, height) / 2f - 2 * density
        paint.style = Paint.Style.FILL
        paint.color = 0x1F9CCBFF
        canvas.drawCircle(x, y, r, paint)
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = 1.2f * density
        paint.color = if (isFocused) 0xFFFFFFFF.toInt() else 0x8C9CCBFF.toInt()
        canvas.drawCircle(x, y, r, paint)
        paint.strokeWidth = 2.6f * density
        for (arrow in 0..1) {
            val part = (bob + arrow * .5f) % 1f
            // At rest there is one arrow in the middle.
            if (bobbing == null && arrow == 1) break
            val rise = if (bobbing == null) 0f else (.5f - part) * r * .9f
            val fade = if (bobbing == null) 1f else 1f - kotlin.math.abs(part - .5f) * 2f
            paint.color = ColorUtils.setAlphaComponent(0xFFE4F0FF.toInt(), (255 * fade).toInt())
            val wing = r * .30f
            canvas.drawLine(x - wing, y + rise + wing * .5f, x, y + rise - wing * .5f, paint)
            canvas.drawLine(x, y + rise - wing * .5f, x + wing, y + rise + wing * .5f, paint)
        }
    }
}
