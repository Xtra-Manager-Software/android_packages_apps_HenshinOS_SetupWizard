/*
 * SPDX-FileCopyrightText: 2026 Gustyx-Power
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lineageos.setupwizard.henshin

import android.animation.ValueAnimator
import android.content.res.ColorStateList
import android.content.res.Configuration
import android.graphics.Outline
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.os.Bundle
import android.os.LocaleList
import android.util.TypedValue
import android.view.View
import android.view.ViewGroup
import android.view.ViewOutlineProvider
import android.view.animation.PathInterpolator
import android.widget.ImageButton
import android.widget.TextView
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.children
import androidx.core.view.updatePadding
import org.lineageos.setupwizard.R
import org.lineageos.setupwizard.base.BaseSetupWizardActivity

/**
 * A page on the planet: the lit rim at the top, the mark with the progress on it, a title, the
 * content and one main button. Subclasses add the content and color it in [onPaint].
 */
abstract class HenshinPageActivity : BaseSetupWizardActivity() {
    private enum class Role {
        INK,
        SOFT,
        ACCENT,
    }

    private class Text(val view: TextView, val sp: Float, val role: Role)

    private val texts = mutableListOf<Text>()
    private val cards = mutableListOf<View>()
    private val rowCards = mutableListOf<HenshinCard>()

    protected abstract val contentResId: Int

    /** How far the setup is when this page is done, from 0 to 1. */
    protected abstract val step: Float

    protected open val summaryResId = 0

    private val sky by lazy { requireViewById<HenshinSkyView>(R.id.henshin_sky) }
    private val mark by lazy { requireViewById<HenshinMarkView>(R.id.henshin_mark) }
    private val back by lazy { requireViewById<ImageButton>(R.id.henshin_back) }
    protected val next by lazy { requireViewById<HenshinButton>(R.id.henshin_next) }
    private val heading by lazy { requireViewById<TextView>(R.id.henshin_title) }
    private val summary by lazy { requireViewById<TextView>(R.id.henshin_summary) }
    protected val scroller: View by lazy { requireViewById(R.id.henshin_scroll) }

    /** The texts outside of the content. */
    protected val pageTexts: List<View>
        get() = listOf(heading, summary, next)

    internal var palette = HenshinPalette(0f)
        private set

    private var side = 0f
    private var sideGoal = 0f
    private var turning: ValueAnimator? = null

    override val layoutResId = R.layout.henshin_page
    override val installFooterBar = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val content = requireViewById<ViewGroup>(R.id.henshin_content)
        layoutInflater.inflate(contentResId, content, true)
        heading.useWideFont(weight = 640, width = 116)
        ViewCompat.setAccessibilityHeading(heading, true)
        ink(heading, 29f)
        summary.visibility = if (summaryResId == 0) View.GONE else View.VISIBLE
        soft(summary, 15.5f)
        label()
        languages = resources.configuration.locales
        next.setOnClickListener { onNextPressed() }
        back.setOnClickListener { onBackPressedDispatcher.onBackPressed() }

        mark.wide = 1.5f
        mark.fill(reached, step)
        reached = step
        window.isNavigationBarContrastEnforced = false
        fitInsets()
        if (savedInstanceState == null) enter(content)
    }

    private var languages: LocaleList? = null

    private fun label() {
        title = getText(titleResId)
        heading.setText(titleResId)
        if (summaryResId != 0) summary.setText(summaryResId)
        next.setText(R.string.next)
        back.contentDescription = getText(R.string.henshin_back)
    }

    /** The rim stays where the opening screen leaves it, whatever the size of the display. */
    private fun fitInsets() {
        val frame = requireViewById<View>(R.id.henshin_frame)
        ViewCompat.setOnApplyWindowInsetsListener(frame) { view, insets ->
            val bars =
                insets.getInsets(
                    WindowInsetsCompat.Type.systemBars() or
                        WindowInsetsCompat.Type.displayCutout() or
                        WindowInsetsCompat.Type.ime()
                )
            view.updatePadding(bars.left, bars.top, bars.right, bars.bottom)
            horizonTop = bars.top
            view.post { placeHorizon() }
            WindowInsetsCompat.CONSUMED
        }
    }

    private var horizonTop = 0

    private fun placeHorizon() {
        if (sky.height == 0) return
        sky.horizon = restingHorizon(sky, horizonTop)
    }

    private fun enter(content: ViewGroup) {
        if (!ValueAnimator.areAnimatorsEnabled()) return
        val inner = content.getChildAt(0) as? ViewGroup
        val parts =
            listOf<View>(heading, summary) + (inner?.children?.toList() ?: emptyList()) + next
        val rise = 26 * resources.displayMetrics.density
        parts.forEachIndexed { index, view ->
            view.alpha = 0f
            view.translationY = rise
            view
                .animate()
                .alpha(1f)
                .translationY(0f)
                .setStartDelay(90L + index * 55L)
                .setDuration(520)
                .setInterpolator(PathInterpolator(.16f, 1f, .3f, 1f))
                .start()
        }
    }

    override fun onStart() {
        super.onStart()
        paint(HenshinPalette.dayOf(this))
    }

    override fun onDestroy() {
        turning?.cancel()
        super.onDestroy()
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        // The size and the theme change in place, so the page does not blink.
        texts.forEach { it.view.setTextSize(TypedValue.COMPLEX_UNIT_SP, it.sp) }
        rowCards.forEach { card -> card.rows.forEach { it.resize() } }
        next.setTextSize(TypedValue.COMPLEX_UNIT_SP, 17f)
        if (languages != newConfig.locales) {
            languages = newConfig.locales
            label()
            onTranslated()
        }
        onConfigured()
    }

    protected open fun onConfigured() = paint(HenshinPalette.dayOf(this))

    /** The language has changed while the page stayed open. Its content needs new texts. */
    protected open fun onTranslated() = Unit

    protected fun ink(view: TextView, sp: Float) = add(view, sp, Role.INK)

    protected fun soft(view: TextView, sp: Float) = add(view, sp, Role.SOFT)

    protected fun accent(view: TextView, sp: Float) = add(view, sp, Role.ACCENT)

    private fun add(view: TextView, sp: Float, role: Role) {
        texts += Text(view, sp, role)
        view.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp)
    }

    protected fun card(view: View) {
        cards += view
        view.background =
            GradientDrawable().apply {
                cornerRadius = CARD_RADIUS_DP * resources.displayMetrics.density
            }
    }

    internal fun register(card: HenshinCard) {
        rowCards += card
    }

    /** Cuts a picture of the content to the shape of the cards. */
    protected fun roundScene(id: Int) {
        val radius = CARD_RADIUS_DP * resources.displayMetrics.density
        requireViewById<View>(id).apply {
            outlineProvider =
                object : ViewOutlineProvider() {
                    override fun getOutline(view: View, outline: Outline) =
                        outline.setRoundRect(0, 0, view.width, view.height, radius)
                }
            clipToOutline = true
        }
    }

    /**
     * Colors the page for a point between night and day. The texts change sides by themselves once
     * that point is passed, so they can be read even if the finger stops right there.
     */
    protected fun paint(day: Float) {
        val goal = HenshinPalette.side(day)
        if (goal != sideGoal) {
            sideGoal = goal
            turning?.cancel()
            if (sky.isLaidOut && ValueAnimator.areAnimatorsEnabled()) {
                turning =
                    ValueAnimator.ofFloat(side, goal).apply {
                        duration = TURN_MS
                        addUpdateListener {
                            side = it.animatedValue as Float
                            color(HenshinPalette(palette.day, side))
                        }
                        start()
                    }
            } else {
                side = goal
            }
        }
        color(HenshinPalette(day, side))
    }

    private fun color(colors: HenshinPalette) {
        palette = colors
        sky.day = colors.day
        mark.day = colors.day
        texts.forEach {
            it.view.setTextColor(
                when (it.role) {
                    Role.INK -> colors.ink
                    Role.SOFT -> colors.inkSoft
                    Role.ACCENT -> colors.accent
                }
            )
        }
        val line = resources.displayMetrics.density.toInt().coerceAtLeast(1)
        cards.forEach {
            (it.background as GradientDrawable).apply {
                setColor(colors.card)
                setStroke(line, colors.line)
            }
        }
        rowCards.forEach { it.paint(colors) }
        back.imageTintList = ColorStateList.valueOf(colors.ink)
        (back.background as? RippleDrawable)?.apply {
            (getDrawable(0) as? GradientDrawable)?.apply {
                setColor(colors.card)
                setStroke(line, colors.line)
            }
        }
        WindowCompat.getInsetsController(window, window.decorView).apply {
            isAppearanceLightStatusBars = colors.isBright
            isAppearanceLightNavigationBars = colors.isBright
        }
        onPaint(colors)
    }

    internal open fun onPaint(colors: HenshinPalette) = Unit

    override fun onNextPressed() {
        if (!HenshinPreview.next(this)) super.onNextPressed()
    }

    override fun applyForwardTransition() = fade(OVERRIDE_TRANSITION_OPEN)

    override fun applyBackwardTransition() = fade(OVERRIDE_TRANSITION_CLOSE)

    companion object {
        const val CARD_RADIUS_DP = 28f
        private const val TURN_MS = 170L

        /** What the ring of the last page showed, so the next one goes on from there. */
        internal var reached = 0f

        /** The height of the bar with the mark, below which the planet begins. */
        internal const val BAR_DP = 74f

        internal fun restingHorizon(sky: View, top: Int) =
            (top + BAR_DP * sky.resources.displayMetrics.density) / sky.height
    }
}

/** All pages have the same ground, so only what lies on it has to change. */
internal fun BaseSetupWizardActivity.fade(type: Int) =
    overrideActivityTransition(type, R.anim.henshin_enter, R.anim.henshin_exit)
