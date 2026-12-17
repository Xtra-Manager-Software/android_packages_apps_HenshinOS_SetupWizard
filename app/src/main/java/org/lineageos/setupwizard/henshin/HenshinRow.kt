/*
 * SPDX-FileCopyrightText: 2026 Gustyx-Power
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lineageos.setupwizard.henshin

import android.animation.ValueAnimator
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.text.TextUtils
import android.util.AttributeSet
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.Button
import android.widget.LinearLayout
import android.widget.RadioButton
import android.widget.Switch
import android.widget.TextView
import androidx.core.graphics.ColorUtils
import androidx.core.view.children

/** Rows in a card, with a fine line between them. */
class HenshinCard(context: Context, attrs: AttributeSet? = null) : LinearLayout(context, attrs) {
    private val density = resources.displayMetrics.density
    private val ground = GradientDrawable()
    private val divider = GradientDrawable()

    init {
        orientation = VERTICAL
        ground.cornerRadius = HenshinPageActivity.CARD_RADIUS_DP * density
        background = ground
        clipToOutline = true
        divider.setSize(0, density.toInt().coerceAtLeast(1))
        showDividers = SHOW_DIVIDER_MIDDLE
        dividerDrawable = divider
        dividerPadding = (20 * density).toInt()
    }

    val rows: List<HenshinRow>
        get() = children.filterIsInstance<HenshinRow>().toList()

    internal fun paint(palette: HenshinPalette) {
        ground.setColor(palette.card)
        ground.setStroke(density.toInt().coerceAtLeast(1), palette.line)
        divider.setColor(palette.line)
        rows.forEach { it.paint(palette) }
        invalidate()
    }
}

/**
 * A row: a name, a note below it, and at its end a check, a switch, or a value that opens
 * something. The whole row is one target for the finger and for TalkBack.
 */
class HenshinRow(context: Context, attrs: AttributeSet? = null) : LinearLayout(context, attrs) {
    private enum class Kind {
        PLAIN,
        CHOICE,
        SWITCH,
        LINK,
        BUTTON,
    }

    private val density = resources.displayMetrics.density
    private val name = TextView(context)
    private val note = TextView(context)
    private val value = TextView(context)
    private val check = HenshinCheck(context)
    private val arrow = HenshinArrow(context)
    private val switch = HenshinSwitch(context)
    private var kind = Kind.PLAIN
    private var palette = HenshinPalette(0f)

    /** Only for a row with a switch. */
    var onSwitch: ((Boolean) -> Unit)? = null

    /** The texts, for [HenshinMelt]. */
    val texts: List<View>
        get() = listOf(name, note, value).filter { it.visibility == VISIBLE }

    var isChosen: Boolean
        get() = if (kind == Kind.SWITCH) switch.isChecked else check.isOn
        set(chosen) {
            if (kind == Kind.SWITCH) switch.isChecked = chosen else check.set(chosen, isLaidOut)
            color()
        }

    init {
        orientation = HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        minimumHeight = (60 * density).toInt()
        val side = (20 * density).toInt()
        val top = (10 * density).toInt()
        setPaddingRelative(side, top, side, top)
        background = RippleDrawable(ColorStateList.valueOf(0), null, ColorDrawable(Color.WHITE))

        val column = LinearLayout(context).apply { orientation = VERTICAL }
        name.useWideFont(weight = 520, width = 104)
        name.textAlignment = TEXT_ALIGNMENT_VIEW_START
        // The name of a language keeps the side of the others, whichever way it is written.
        name.textDirection = TEXT_DIRECTION_LOCALE
        note.textAlignment = TEXT_ALIGNMENT_VIEW_START
        note.visibility = GONE
        column.addView(name)
        column.addView(note)
        addView(column, LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f))
        value.visibility = GONE
        value.maxLines = 2
        value.ellipsize = TextUtils.TruncateAt.END
        value.textAlignment = TEXT_ALIGNMENT_VIEW_END
        addView(
            value,
            LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT).apply {
                marginStart = (12 * density).toInt()
            },
        )
        listOf(check to 24, arrow to 16).forEach { (view, size) ->
            view.visibility = GONE
            val box = (size * density).toInt()
            addView(view, LayoutParams(box, box).apply { marginStart = (12 * density).toInt() })
        }
        switch.visibility = GONE
        switch.isFocusable = false
        switch.importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
        switch.setOnCheckedChangeListener { _, on ->
            color()
            onSwitch?.invoke(on)
        }
        addView(
            switch,
            LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT).apply {
                marginStart = (6 * density).toInt()
                // The thumb may grow into this room.
                marginEnd = -(6 * density).toInt()
            },
        )
        resize()
    }

    fun set(title: CharSequence, below: CharSequence? = null) {
        name.text = title
        note.text = below
        note.visibility = if (below.isNullOrEmpty()) GONE else VISIBLE
    }

    fun asChoice() {
        kind = Kind.CHOICE
        check.visibility = VISIBLE
    }

    /** Does something. What its end shows is up to the page. */
    fun asButton() {
        kind = Kind.BUTTON
    }

    /** In the color of what is chosen, without a check. */
    var isMarked = false
        set(marked) {
            field = marked
            color()
        }

    fun asSwitch() {
        kind = Kind.SWITCH
        switch.visibility = VISIBLE
        setOnClickListener { switch.performClick() }
    }

    fun asLink(text: CharSequence?) {
        kind = Kind.LINK
        arrow.visibility = VISIBLE
        value.text = text
        value.visibility = if (text.isNullOrEmpty()) GONE else VISIBLE
        // Room for both, however long the name of a region is.
        value.maxWidth = (190 * density).toInt()
    }

    /** After a change of the text size. */
    fun resize() {
        name.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16.5f)
        note.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f)
        value.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15.5f)
    }

    internal fun paint(colors: HenshinPalette) {
        palette = colors
        (background as RippleDrawable).setColor(
            ColorStateList.valueOf(ColorUtils.setAlphaComponent(colors.accent, 46))
        )
        switch.paint(colors)
        color()
    }

    private fun color() {
        name.setTextColor(
            if (isMarked || kind == Kind.CHOICE && check.isOn) palette.accent else palette.ink
        )
        note.setTextColor(palette.inkSoft)
        value.setTextColor(palette.inkSoft)
        check.paint(palette)
        arrow.tint = palette.inkSoft
    }

    override fun setEnabled(enabled: Boolean) {
        super.setEnabled(enabled)
        switch.isEnabled = enabled
        name.alpha = if (enabled) 1f else .5f
        note.alpha = name.alpha
    }

    override fun getAccessibilityClassName(): CharSequence =
        when (kind) {
            Kind.PLAIN -> LinearLayout::class.java.name
            Kind.CHOICE -> RadioButton::class.java.name
            Kind.SWITCH -> Switch::class.java.name
            Kind.LINK,
            Kind.BUTTON -> Button::class.java.name
        }

    override fun onInitializeAccessibilityNodeInfo(info: AccessibilityNodeInfo) {
        super.onInitializeAccessibilityNodeInfo(info)
        if (kind != Kind.CHOICE && kind != Kind.SWITCH) return
        info.isCheckable = true
        @Suppress("DEPRECATION")
        info.isChecked = isChosen
    }
}

/** An orbit that closes around a light when the row is chosen. */
internal class HenshinCheck(context: Context) : View(context) {
    private val density = resources.displayMetrics.density
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val tick = Path()
    private var amount = 0f
    private var animator: ValueAnimator? = null
    private var palette = HenshinPalette(0f)

    var isOn = false
        private set

    init {
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
    }

    fun set(on: Boolean, animate: Boolean) {
        if (on == isOn) return
        isOn = on
        val target = if (on) 1f else 0f
        animator?.cancel()
        if (!animate || !ValueAnimator.areAnimatorsEnabled()) {
            amount = target
            invalidate()
            return
        }
        animator =
            ValueAnimator.ofFloat(amount, target).apply {
                duration = 280
                addUpdateListener {
                    amount = it.animatedValue as Float
                    invalidate()
                }
                start()
            }
    }

    fun paint(colors: HenshinPalette) {
        palette = colors
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        val x = width / 2f
        val y = height / 2f
        val r = minOf(width, height) / 2f - density
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = 1.5f * density
        paint.color = palette.tick
        paint.alpha = (150 * (1f - amount)).toInt()
        canvas.drawCircle(x, y, r, paint)
        if (amount <= 0f) return
        paint.style = Paint.Style.FILL
        paint.color = palette.accent
        paint.alpha = (255 * amount).toInt()
        canvas.drawCircle(x, y, r * (.55f + .45f * amount), paint)
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = 2.1f * density
        paint.strokeCap = Paint.Cap.ROUND
        paint.strokeJoin = Paint.Join.ROUND
        paint.color = if (palette.isBright) Color.WHITE else 0xFF06121F.toInt()
        paint.alpha = (255 * amount).toInt()
        tick.rewind()
        tick.moveTo(x - r * .42f, y + r * .04f)
        tick.lineTo(x - r * .10f, y + r * .36f)
        tick.lineTo(x + r * .44f, y - r * .30f)
        canvas.drawPath(tick, paint)
    }
}

/** Points to where a row leads. */
internal class HenshinArrow(context: Context) : View(context) {
    private val paint =
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 2f * resources.displayMetrics.density
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
        }

    var tint = 0
        set(value) {
            field = value
            invalidate()
        }

    init {
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
    }

    override fun onDraw(canvas: Canvas) {
        paint.color = tint
        val wing = width * .26f
        val way = if (layoutDirection == LAYOUT_DIRECTION_RTL) -1f else 1f
        val x = width / 2f
        val y = height / 2f
        canvas.drawLine(x - wing * .5f * way, y - wing, x + wing * .5f * way, y, paint)
        canvas.drawLine(x + wing * .5f * way, y, x - wing * .5f * way, y + wing, paint)
    }
}
