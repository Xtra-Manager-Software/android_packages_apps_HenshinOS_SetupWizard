/*
 * SPDX-FileCopyrightText: 2026 Gustyx-Power
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lineageos.setupwizard.henshin

import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.app.Dialog
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.Shader
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.util.AttributeSet
import android.util.TypedValue
import android.view.MotionEvent
import android.view.VelocityTracker
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.view.animation.AccelerateInterpolator
import android.view.animation.PathInterpolator
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.graphics.ColorUtils
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.doOnLayout
import androidx.core.view.updateLayoutParams
import androidx.core.view.updatePadding
import androidx.core.widget.doAfterTextChanged
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import java.text.Normalizer
import org.lineageos.setupwizard.R

/**
 * Something that rises over a page like the rim of another planet, and goes down again when its
 * head is pulled, or with back. The layout has the views of henshin_sheet.xml that are used here.
 */
internal abstract class HenshinRiseDialog(
    context: Context,
    protected val palette: HenshinPalette,
    private val title: CharSequence,
    private val contentId: Int,
) : Dialog(context, R.style.Theme_Setup_Henshin_Sheet) {
    private val sheet by lazy { requireViewById<HenshinRiseLayout>(R.id.henshin_sheet) }
    private val scrim by lazy { requireViewById<View>(R.id.henshin_sheet_scrim) }

    protected var leaving = false
        private set

    /** [bottom] is what the keyboard or the bar of the system covers. */
    protected abstract fun onRoom(bottom: Int)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(contentId)
        setTitle(title)
        window?.apply {
            setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
            setSoftInputMode(
                WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN or
                    WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE
            )
            WindowCompat.setDecorFitsSystemWindows(this, false)
            isNavigationBarContrastEnforced = false
            WindowCompat.getInsetsController(this, decorView).apply {
                isAppearanceLightStatusBars = palette.isBright
                isAppearanceLightNavigationBars = palette.isBright
            }
        }
        sheet.paint(palette)
        requireViewById<TextView>(R.id.henshin_sheet_title).apply {
            text = title
            useWideFont(weight = 620, width = 114)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 21f)
            setTextColor(palette.ink)
            ViewCompat.setAccessibilityHeading(this, true)
        }
        ViewCompat.setOnApplyWindowInsetsListener(requireViewById(R.id.henshin_sheet_root)) { _, all
            ->
            val bars =
                all.getInsets(
                    WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout()
                )
            val keyboard = all.getInsets(WindowInsetsCompat.Type.ime())
            sheet.updatePadding(left = bars.left, right = bars.right)
            // Its rim comes to lie exactly on the one of the page.
            sheet.updateLayoutParams<ViewGroup.MarginLayoutParams> {
                topMargin =
                    bars.top +
                        ((HenshinPageActivity.BAR_DP - HenshinRiseLayout.ROOM_DP) *
                                sheet.resources.displayMetrics.density)
                            .toInt()
            }
            onRoom(maxOf(bars.bottom, keyboard.bottom))
            WindowInsetsCompat.CONSUMED
        }
        scrim.setOnClickListener { leave() }
        followFinger(requireViewById(R.id.henshin_sheet_head))
        sheet.doOnLayout { enter() }
    }

    protected fun field(view: EditText) =
        view.apply {
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
            setTextColor(palette.ink)
            setHintTextColor(palette.inkSoft)
            compoundDrawableTintList = ColorStateList.valueOf(palette.inkSoft)
            highlightColor = palette.accentSoft
            // Drawables of the theme, which has another color.
            textCursorDrawable?.mutate()?.let { textCursorDrawable = it.tinted() }
            textSelectHandle?.mutate()?.let { setTextSelectHandle(it.tinted()) }
            textSelectHandleLeft?.mutate()?.let { setTextSelectHandleLeft(it.tinted()) }
            textSelectHandleRight?.mutate()?.let { setTextSelectHandleRight(it.tinted()) }
            background =
                GradientDrawable().apply {
                    cornerRadius = 26 * resources.displayMetrics.density
                    setColor(palette.track)
                }
        }

    private fun Drawable.tinted() = apply { setTint(palette.accent) }

    private fun enter() {
        if (!ValueAnimator.areAnimatorsEnabled()) return
        sheet.translationY = sheet.height.toFloat()
        scrim.alpha = 0f
        scrim.animate().alpha(1f).setDuration(260).start()
        sheet
            .animate()
            .translationY(0f)
            .setDuration(520)
            .setInterpolator(PathInterpolator(.16f, 1f, .3f, 1f))
            .start()
    }

    @Deprecated("Deprecated in Java") override fun onBackPressed() = leave()

    protected fun leave() {
        if (leaving) return
        leaving = true
        context
            .getSystemService(InputMethodManager::class.java)
            ?.hideSoftInputFromWindow(sheet.windowToken, 0)
        if (!ValueAnimator.areAnimatorsEnabled()) {
            dismiss()
            return
        }
        scrim.animate().alpha(0f).setDuration(240).start()
        sheet
            .animate()
            .translationY(sheet.height.toFloat())
            .setDuration(260)
            .setInterpolator(AccelerateInterpolator(1.3f))
            .withEndAction(::dismiss)
            .start()
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun followFinger(head: View) {
        var start = 0f
        var tracker: VelocityTracker? = null
        head.setOnTouchListener { _, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    sheet.animate().cancel()
                    start = event.rawY - sheet.translationY
                    tracker = VelocityTracker.obtain()
                }
                MotionEvent.ACTION_MOVE ->
                    sheet.translationY = (event.rawY - start).coerceAtLeast(0f)
                MotionEvent.ACTION_UP,
                MotionEvent.ACTION_CANCEL -> {
                    tracker?.computeCurrentVelocity(1000)
                    val down = tracker?.yVelocity ?: 0f
                    tracker?.recycle()
                    tracker = null
                    val fast = 900 * sheet.resources.displayMetrics.density
                    if (down > fast || sheet.translationY > sheet.height * .24f && down > -fast) {
                        leave()
                    } else {
                        sheet
                            .animate()
                            .translationY(0f)
                            .setDuration(320)
                            .setInterpolator(PathInterpolator(.16f, 1f, .3f, 1f))
                            .start()
                    }
                }
            }
            // The view moves with the finger, so only the position on the display counts.
            MotionEvent.obtain(event).let {
                it.setLocation(event.rawX, event.rawY)
                tracker?.addMovement(it)
                it.recycle()
            }
            true
        }
    }
}

/** A long list with a search. It goes after a choice. */
internal class HenshinSheet(
    context: Context,
    palette: HenshinPalette,
    title: CharSequence,
    private val entries: List<Entry>,
    private val chosen: String?,
    private val onPick: (Entry) -> Unit,
) : HenshinRiseDialog(context, palette, title, R.layout.henshin_sheet) {
    /** [terms] is what a search finds besides the two texts. */
    class Entry(
        val id: String,
        val name: String,
        val note: String?,
        val section: CharSequence?,
        terms: String = "",
    ) {
        val found = simple("$name ${note.orEmpty()} $terms")
    }

    private val list by lazy { requireViewById<RecyclerView>(R.id.henshin_sheet_list) }
    private val search by lazy { requireViewById<EditText>(R.id.henshin_sheet_search) }
    private val adapter = Rows()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        field(search).apply {
            visibility = if (entries.size > FEW) View.VISIBLE else View.GONE
            doAfterTextChanged { adapter.filter(it?.toString().orEmpty()) }
        }
        list.layoutManager = LinearLayoutManager(context)
        list.adapter = adapter
        list.itemAnimator = null
        adapter.filter("")
        adapter.position(chosen)?.let { row ->
            (list.layoutManager as LinearLayoutManager).scrollToPositionWithOffset(
                row,
                (96 * list.resources.displayMetrics.density).toInt(),
            )
        }
    }

    override fun onRoom(bottom: Int) =
        list.updatePadding(bottom = bottom + (16 * list.resources.displayMetrics.density).toInt())

    private inner class Rows : RecyclerView.Adapter<RecyclerView.ViewHolder>() {
        /** Entries, and the sections before them. */
        private var shown = emptyList<Any>()

        fun filter(text: String) {
            val wanted = simple(text.trim())
            val found = if (wanted.isEmpty()) entries else entries.filter { wanted in it.found }
            shown = buildList {
                var section: CharSequence? = null
                found.forEach {
                    if (wanted.isEmpty() && it.section != section) {
                        section = it.section
                        section?.let(::add)
                    }
                    add(it)
                }
            }
            @SuppressLint("NotifyDataSetChanged") notifyDataSetChanged()
            if (wanted.isNotEmpty()) list.scrollToPosition(0)
        }

        fun position(id: String?) =
            shown.indexOfFirst { it is Entry && it.id == id }.takeIf { it >= 0 }

        override fun getItemCount() = shown.size

        override fun getItemViewType(position: Int) = if (shown[position] is Entry) 0 else 1

        override fun onCreateViewHolder(parent: ViewGroup, type: Int): RecyclerView.ViewHolder {
            val density = parent.resources.displayMetrics.density
            val view =
                if (type == 0) HenshinRow(parent.context).apply { asChoice() }
                else
                    TextView(parent.context).apply {
                        setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f)
                        val side = (20 * density).toInt()
                        setPadding(side, side, side, (6 * density).toInt())
                        ViewCompat.setAccessibilityHeading(this, true)
                    }
            view.layoutParams =
                RecyclerView.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                )
            return object : RecyclerView.ViewHolder(view) {}
        }

        override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
            val item = shown[position]
            if (item !is Entry) {
                (holder.itemView as TextView).apply {
                    text = item as CharSequence
                    setTextColor(palette.accent)
                }
                return
            }
            (holder.itemView as HenshinRow).apply {
                set(item.name, item.note)
                isChosen = item.id == chosen
                paint(palette)
                setOnClickListener {
                    if (leaving) return@setOnClickListener
                    onPick(item)
                    leave()
                }
            }
        }
    }

    private companion object {
        /** A search only helps with more than this. */
        const val FEW = 12
        val MARKS = Regex("\\p{Mn}+")

        fun simple(text: String) =
            Normalizer.normalize(text, Normalizer.Form.NFD).replace(MARKS, "").uppercase()
    }
}

/** The ground of a sheet: the rim of a planet, lit like the one at the top of the pages. */
internal class HenshinRiseLayout(context: Context, attrs: AttributeSet? = null) :
    LinearLayout(context, attrs) {
    private val density = resources.displayMetrics.density
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val inner = Paint(Paint.ANTI_ALIAS_FLAG)
    private val outer = Paint(Paint.ANTI_ALIAS_FLAG)
    private val rim =
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 1.6f * density
        }
    private var palette = HenshinPalette(0f)

    init {
        orientation = VERTICAL
        setWillNotDraw(false)
    }

    fun paint(colors: HenshinPalette) {
        palette = colors
        fill.color = colors.ground
        light()
        invalidate()
    }

    override fun onSizeChanged(w: Int, h: Int, oldWidth: Int, oldHeight: Int) {
        super.onSizeChanged(w, h, oldWidth, oldHeight)
        light()
    }

    private val size
        get() = width * 1.5f

    private fun light() {
        if (width == 0) return
        val x = width / 2f
        val top = ROOM_DP * density
        val middle = top + size
        val blue = if (palette.isBright) 0xFF6CAEFF.toInt() else 0xFF2F86F6.toInt()
        fun of(alpha: Float) = ColorUtils.setAlphaComponent(blue, (255 * alpha).toInt())
        inner.shader =
            RadialGradient(
                x,
                middle,
                size,
                intArrayOf(of(0f), of(.10f), of(.34f)),
                floatArrayOf(1f - 92 * density / size, 1f - 24 * density / size, 1f),
                Shader.TileMode.CLAMP,
            )
        val wide = size + top
        outer.shader =
            RadialGradient(
                x,
                middle,
                wide,
                intArrayOf(of(0f), of(.42f), of(.12f), of(0f)),
                floatArrayOf((size - 1) / wide, size / wide, (size + top * .4f) / wide, 1f),
                Shader.TileMode.CLAMP,
            )
        val bright = if (palette.isBright) Color.WHITE else 0xFFCFE6FF.toInt()
        rim.shader =
            LinearGradient(
                0f,
                0f,
                width.toFloat(),
                0f,
                intArrayOf(
                    ColorUtils.setAlphaComponent(bright, 30),
                    bright,
                    ColorUtils.setAlphaComponent(bright, 30),
                ),
                null,
                Shader.TileMode.CLAMP,
            )
    }

    override fun onDraw(canvas: Canvas) {
        val x = width / 2f
        val top = ROOM_DP * density
        val middle = top + size
        canvas.drawCircle(x, middle, size + top, outer)
        canvas.drawCircle(x, middle, size, fill)
        // The planet goes on below the display.
        canvas.drawCircle(x, middle, size, inner)
        canvas.drawCircle(x, middle, size, rim)
    }

    companion object {
        /** Room for the light over the rim. */
        const val ROOM_DP = 44f
    }
}
