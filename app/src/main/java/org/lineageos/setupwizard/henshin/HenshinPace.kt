/*
 * SPDX-FileCopyrightText: 2026 Gustyx-Power
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lineageos.setupwizard.henshin

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.text.TextUtils
import android.util.AttributeSet
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.accessibility.AccessibilityNodeInfo
import android.view.animation.LinearInterpolator
import android.widget.LinearLayout
import android.widget.RadioButton
import android.widget.TextView
import androidx.core.graphics.ColorUtils
import kotlin.math.PI
import kotlin.math.sin

/** One of the two ways through the rest of the setup, with a picture of what it feels like. */
class HenshinPaceCard(context: Context, attrs: AttributeSet? = null) :
    LinearLayout(context, attrs) {
    private val density = resources.displayMetrics.density
    private val picture = HenshinPaceMarkView(context)
    private val name = TextView(context)
    private val note = TextView(context)
    private val check = HenshinCheck(context)
    private val box = RectF()
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private var palette = HenshinPalette(0f)
    private var chosen = 0f
    private var animator: ValueAnimator? = null

    var isFast: Boolean by picture::isFast

    var isChosen = false
        set(value) {
            if (field == value) return
            field = value
            check.set(value, isLaidOut)
            picture.run(value)
            animator?.cancel()
            val target = if (value) 1f else 0f
            if (!isLaidOut || !ValueAnimator.areAnimatorsEnabled()) {
                chosen = target
                paint(palette)
                return
            }
            animator =
                ValueAnimator.ofFloat(chosen, target).apply {
                    duration = 280
                    addUpdateListener {
                        chosen = it.animatedValue as Float
                        paint(palette)
                    }
                    start()
                }
        }

    init {
        orientation = VERTICAL
        setWillNotDraw(false)
        isClickable = true
        isFocusable = true
        val side = (16 * density).toInt()
        setPadding(side, side, side, side)
        val top =
            LinearLayout(context).apply {
                orientation = HORIZONTAL
                gravity = Gravity.TOP
                addView(picture, LayoutParams(0, (72 * density).toInt(), 1f))
                addView(check, LayoutParams((24 * density).toInt(), (24 * density).toInt()))
            }
        addView(top, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
        name.useWideFont(weight = 620, width = 110)
        name.maxLines = 2
        name.ellipsize = TextUtils.TruncateAt.END
        addView(
            name,
            LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT).apply {
                topMargin = (12 * density).toInt()
            },
        )
        addView(
            note,
            LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT).apply {
                topMargin = (3 * density).toInt()
            },
        )
        resize()
    }

    fun set(title: Int, below: Int) {
        name.setText(title)
        note.setText(below)
    }

    fun resize() {
        name.setTextSize(TypedValue.COMPLEX_UNIT_SP, 17.5f)
        note.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f)
    }

    internal fun paint(colors: HenshinPalette) {
        palette = colors
        name.setTextColor(ColorUtils.blendARGB(colors.ink, colors.accent, chosen))
        note.setTextColor(colors.inkSoft)
        check.paint(colors)
        picture.paint(colors, chosen)
        invalidate()
    }

    override fun setPressed(pressed: Boolean) {
        val changed = pressed != isPressed
        super.setPressed(pressed)
        if (changed) sink(pressed)
    }

    override fun onDraw(canvas: Canvas) {
        val radius = HenshinPageActivity.CARD_RADIUS_DP * density
        val edge = density * (1f + .8f * chosen)
        box.set(0f, 0f, width.toFloat(), height.toFloat())
        box.inset(edge / 2, edge / 2)
        paint.style = Paint.Style.FILL
        paint.color =
            ColorUtils.compositeColors(
                ColorUtils.setAlphaComponent(
                    palette.accentSoft,
                    ((palette.accentSoft ushr 24) * .6f * chosen).toInt(),
                ),
                palette.card,
            )
        canvas.drawRoundRect(box, radius, radius, paint)
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = edge
        paint.color =
            if (isFocused) palette.accent
            else ColorUtils.blendARGB(palette.line, palette.accent, chosen)
        canvas.drawRoundRect(box, radius, radius, paint)
    }

    override fun getAccessibilityClassName(): CharSequence = RadioButton::class.java.name

    override fun onInitializeAccessibilityNodeInfo(info: AccessibilityNodeInfo) {
        super.onInitializeAccessibilityNodeInfo(info)
        info.isCheckable = true
        @Suppress("DEPRECATION")
        info.isChecked = isChosen
    }
}

/** A light that shoots around its orbit, or three controls that look for their place. */
internal class HenshinPaceMarkView(context: Context) : View(context) {
    private val density = resources.displayMetrics.density
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { strokeCap = Paint.Cap.ROUND }
    private val orbit = RectF()
    private var palette = HenshinPalette(0f)
    private var chosen = 0f
    private var time = 0f
    private var running: ValueAnimator? = null
    private var wanted = false

    var isFast = true
        set(value) {
            field = value
            invalidate()
        }

    init {
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
    }

    fun run(on: Boolean) {
        wanted = on
        if (!on || !isAttachedToWindow || !ValueAnimator.areAnimatorsEnabled()) return
        running?.cancel()
        // It shows what it means and comes to rest, so nothing keeps moving next to the texts.
        running =
            ValueAnimator.ofFloat(0f, ROUNDS).apply {
                duration = if (isFast) 2600 else 4200
                interpolator = LinearInterpolator()
                addUpdateListener {
                    time = it.animatedValue as Float
                    invalidate()
                }
                start()
            }
    }

    fun paint(colors: HenshinPalette, chosen: Float) {
        palette = colors
        this.chosen = chosen
        invalidate()
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        if (wanted) run(true)
    }

    override fun onDetachedFromWindow() {
        running?.cancel()
        super.onDetachedFromWindow()
    }

    override fun onDraw(canvas: Canvas) {
        if (layoutDirection == LAYOUT_DIRECTION_RTL) canvas.scale(-1f, 1f, width / 2f, 0f)
        if (isFast) drawComet(canvas) else drawControls(canvas)
    }

    private fun tone() = ColorUtils.blendARGB(palette.tick, palette.accent, chosen)

    private fun drawComet(canvas: Canvas) {
        val high = height.toFloat()
        val wide = minOf(width.toFloat(), high * 1.5f)
        orbit.set(3 * density, high * .28f, wide - 3 * density, high * .74f)
        canvas.save()
        canvas.rotate(-19.5f, orbit.centerX(), orbit.centerY())
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = 1.6f * density
        paint.color = palette.track
        canvas.drawArc(orbit, 0f, 180f, false, paint)
        canvas.restore()

        paint.style = Paint.Style.FILL
        val ball = high * .23f
        paint.shader =
            LinearGradient(
                orbit.centerX() + ball,
                orbit.centerY() - ball,
                orbit.centerX() - ball,
                orbit.centerY() + ball,
                ColorUtils.blendARGB(palette.tick, 0xFF6DB3FF.toInt(), chosen),
                ColorUtils.blendARGB(palette.track, 0xFF12438F.toInt(), chosen),
                Shader.TileMode.CLAMP,
            )
        canvas.drawCircle(orbit.centerX(), orbit.centerY(), ball, paint)
        paint.shader = null

        canvas.save()
        canvas.rotate(-19.5f, orbit.centerX(), orbit.centerY())
        paint.style = Paint.Style.STROKE
        paint.color = palette.track
        canvas.drawArc(orbit, 180f, 180f, false, paint)
        // Slow at the ends of the run, so the comet comes to rest where it began.
        val part = time / ROUNDS
        val head = REST + part * part * (3 - 2 * part) * 360f * ROUNDS
        paint.color = tone()
        for (step in TAIL downTo 0) {
            val at = ((head - step * 6f) % 360f + 360f) % 360f
            // The planet hides the light behind it.
            if (at in 52f..128f) continue
            val fade = 1f - step / (TAIL + 1f)
            paint.alpha = (255 * fade * fade).toInt()
            paint.strokeWidth = (1.4f + 3f * fade) * density
            canvas.drawArc(orbit, at, 6f, false, paint)
        }
        canvas.restore()
    }

    private fun drawControls(canvas: Canvas) {
        val wide = minOf(width.toFloat(), height * 1.5f) - 10 * density
        val left = 5 * density
        for (i in 0..2) {
            val y = height * (.2f + .3f * i)
            val calm = 1f - time / ROUNDS
            val sway = if (running == null) 0f else sin(time * 2 * PI + i * 2.1).toFloat() * calm
            val x = left + wide * (PLACES[i] + .2f * sway).coerceIn(.08f, .92f)
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = 4f * density
            paint.color = palette.track
            canvas.drawLine(left, y, left + wide, y, paint)
            paint.color = tone()
            canvas.drawLine(left, y, x, y, paint)
            paint.style = Paint.Style.FILL
            canvas.drawCircle(x, y, 7 * density, paint)
            paint.color = palette.card
            canvas.drawCircle(x, y, 3.4f * density, paint)
        }
    }

    private companion object {
        const val ROUNDS = 2f
        const val TAIL = 13
        const val REST = 318f
        val PLACES = floatArrayOf(.68f, .34f, .56f)
    }
}
