/*
 * SPDX-FileCopyrightText: 2026 Gustyx-Power
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lineageos.setupwizard.henshin

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.content.pm.ActivityInfo
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.HapticFeedbackConstants
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.animation.AccelerateInterpolator
import android.view.animation.LinearInterpolator
import android.view.animation.PathInterpolator
import android.widget.Button
import android.widget.TextView
import androidx.activity.OnBackPressedCallback
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.doOnLayout
import androidx.core.view.updatePadding
import kotlin.math.hypot
import kotlin.math.sin
import org.lineageos.setupwizard.R
import org.lineageos.setupwizard.base.BaseSetupWizardActivity
import org.lineageos.setupwizard.util.SetupWizardUtils

/**
 * The transformation that HenshinOS is named after. The planet sinks back to where the opening
 * screen had it. While a finger rests on the page the orbit closes, the letter trembles and the day
 * begins, and then the home screen breaks through.
 */
class HenshinFinishActivity : BaseSetupWizardActivity() {
    private val reveal by lazy { requireViewById<HenshinRevealLayout>(R.id.henshin_reveal) }
    private val sky by lazy { requireViewById<HenshinSkyView>(R.id.henshin_sky) }
    private val mark by lazy { requireViewById<HenshinMarkView>(R.id.henshin_mark) }
    private val word by lazy { requireViewById<TextView>(R.id.henshin_word) }
    private val heading by lazy { requireViewById<TextView>(R.id.henshin_title) }
    private val hint by lazy { requireViewById<TextView>(R.id.henshin_hint) }
    private val enter by lazy { requireViewById<Button>(R.id.henshin_enter) }
    private val arrived by lazy { requireViewById<TextView>(R.id.henshin_arrived) }
    private val handler = Handler(Looper.getMainLooper())

    private var top = 0
    /** 1 is the place of the page before, 0 is at rest. */
    private var arrival = 0f
    private var dayBefore = 0f
    private var entrance: ValueAnimator? = null
    private var charge = 0f
    private var charging: ValueAnimator? = null
    private var ticks = 0
    private var touchX = 0f
    private var touchY = 0f
    private var leaving = false

    private val finishNow = Runnable { complete() }

    override val layoutResId = R.layout.henshin_finish
    override val titleResId = R.string.henshin_finish_title
    override val installFooterBar = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (isDone) {
            // Started again after the end of the setup.
            Log.w(TAG, "The setup is over already")
            finish()
            return
        }
        title = getText(titleResId)
        onBackPressedDispatcher.addCallback(this, stay)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        window.isNavigationBarContrastEnforced = false
        ViewCompat.setAccessibilityHeading(heading, true)
        heading.useWideFont(weight = 640, width = 114)
        hint.useWideFont(weight = 420, width = 106)
        enter.useWideFont(weight = 560, width = 106)
        arrived.useWideFont(weight = 640, width = 116)
        ViewCompat.setOnApplyWindowInsetsListener(requireViewById(R.id.henshin_frame)) { view, all
            ->
            val bars =
                all.getInsets(
                    WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout()
                )
            view.updatePadding(bars.left, bars.top, bars.right, bars.bottom)
            top = bars.top
            WindowInsetsCompat.CONSUMED
        }
        enter.setOnClickListener { complete() }
        reveal.setOnTouchListener(::touch)
        reveal.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> arrange(arrival) }

        dayBefore = HenshinPalette.dayOf(this)
        mark.show(HenshinPageActivity.reached)
        if (savedInstanceState == null && ValueAnimator.areAnimatorsEnabled()) {
            arrival = 1f
            reveal.doOnLayout { arrive() }
        } else {
            mark.show(0f)
        }
        arrange(arrival)
    }

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        entrance?.cancel()
        charging?.cancel()
        super.onDestroy()
    }

    override fun onPause() {
        super.onPause()
        if (!leaving) discharge()
    }

    /** The way of the opening screen, backwards. */
    private fun arrive() {
        val filled = HenshinPageActivity.reached
        entrance =
            ValueAnimator.ofFloat(1f, 0f).apply {
                duration = ARRIVE_MS
                startDelay = 160
                interpolator = LinearInterpolator()
                addUpdateListener {
                    val left = it.animatedValue as Float
                    arrange(left)
                    // The orbit opens once more, to be closed by hand.
                    mark.show(filled * left * left)
                }
                start()
            }
    }

    private fun settle() {
        // An animator that is over would play its end once more.
        entrance?.takeIf { it.isStarted }?.end()
    }

    private fun arrange(value: Float) {
        arrival = value
        if (sky.height == 0 || leaving) return
        val rise = value * value * (3 - 2 * value)
        val bar = HenshinPageActivity.restingHorizon(sky, top)
        sky.horizon = HORIZON + (bar - HORIZON) * rise
        sky.day = dayBefore * rise
        sky.stars = 1f - value
        val target = requireViewById<View>(R.id.henshin_mark_target)
        val scale = 1f + (target.width.toFloat() / mark.width - 1f) * rise
        mark.scaleX = scale
        mark.scaleY = scale
        val home = word.top - MARK_OVER_DP * resources.displayMetrics.density
        val goal = target.top + target.height / 2f - mark.top - mark.height / 2f
        mark.translationY = home + (goal - home) * rise
        mark.wide = 1f + .5f * rise
        mark.day = sky.day
        WindowCompat.getInsetsController(window, window.decorView).apply {
            isAppearanceLightStatusBars = sky.day > .67f
            isAppearanceLightNavigationBars = sky.day > .67f
        }
        val shown = ((.45f - value) / .45f).coerceIn(0f, 1f)
        val down = (1f - shown) * 24 * resources.displayMetrics.density
        listOf(word, heading, hint, enter).forEach {
            it.alpha = shown
            it.translationY = down
        }
    }

    // Holding

    @SuppressLint("ClickableViewAccessibility")
    private fun touch(@Suppress("UNUSED_PARAMETER") view: View, event: MotionEvent): Boolean {
        if (leaving) return true
        touchX = event.x
        touchY = event.y
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                settle()
                load()
            }
            MotionEvent.ACTION_UP,
            MotionEvent.ACTION_CANCEL -> discharge()
        }
        return true
    }

    private fun load() {
        ticks = (charge * TICKS).toInt()
        if (!ValueAnimator.areAnimatorsEnabled()) {
            // Still a hold, so nobody ends the setup with a stray touch.
            handler.postDelayed(finishNow, STILL_HOLD_MS)
            return
        }
        run(1f, ((1f - charge) * HOLD_MS).toLong()) { complete() }
    }

    private fun discharge() {
        handler.removeCallbacks(finishNow)
        if (leaving || charge == 0f) return
        run(0f, (charge * LOSE_MS).toLong()) {}
    }

    private fun run(goal: Float, time: Long, then: () -> Unit) {
        charging?.cancel()
        charging =
            ValueAnimator.ofFloat(charge, goal).apply {
                duration = time
                interpolator = LinearInterpolator()
                addUpdateListener { charge(it.animatedValue as Float) }
                addListener(
                    object : AnimatorListenerAdapter() {
                        private var cancelled = false

                        override fun onAnimationCancel(animation: Animator) {
                            cancelled = true
                        }

                        override fun onAnimationEnd(animation: Animator) {
                            if (!cancelled) then()
                        }
                    }
                )
                start()
            }
    }

    /** Everything that grows with the time the finger has been down. */
    private fun charge(value: Float) {
        val grows = value > charge
        charge = value
        mark.show(value)
        mark.spark = (value * 8f).coerceAtMost(1f)
        val strength = value * value
        sky.day = DAWN * strength
        sky.glow = 1f + .8f * strength
        sky.horizon = HORIZON - .05f * strength
        mark.day = 0f
        val density = resources.displayMetrics.density
        val time = value * HOLD_MS
        mark.translationX = sin(time * .11f) * 3.2f * density * strength
        mark.rotation = sin(time * .083f) * 1.3f * strength
        val scale = 1f + .07f * strength
        mark.scaleX = scale
        mark.scaleY = scale
        hint.alpha = 1f - .6f * value
        enter.alpha = 1f - value
        reveal.gather(touchX, touchY, value)
        // The clicks come closer together and get stronger.
        val step = (value.toDouble().let { it * it * .6 + it * .4 } * TICKS).toInt()
        if (grows && step > ticks) {
            mark.performHapticFeedback(
                when {
                    value < .4f -> HapticFeedbackConstants.SEGMENT_FREQUENT_TICK
                    value < .75f -> HapticFeedbackConstants.SEGMENT_TICK
                    else -> HapticFeedbackConstants.CONTEXT_CLICK
                }
            )
        }
        ticks = step
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent): Boolean {
        // A key on the button belongs to the button.
        if (keyCode !in KEYS || leaving) return super.onKeyDown(keyCode, event)
        if (event.repeatCount == 0) complete()
        return true
    }

    // The end

    private val stay =
        object : OnBackPressedCallback(false) {
            override fun handleOnBackPressed() = Unit
        }

    private fun complete() {
        if (leaving) return
        leaving = true
        stay.isEnabled = true
        settle()
        charging?.cancel()
        handler.removeCallbacks(finishNow)
        requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_LOCKED
        enter.isEnabled = false
        mark.performHapticFeedback(HapticFeedbackConstants.CONFIRM)
        arrived.visibility = View.VISIBLE
        arrived.announceForAccessibility(arrived.text)
        if (!ValueAnimator.areAnimatorsEnabled()) {
            reveal.visibility = View.INVISIBLE
            handler.postDelayed({ goHome() }, WELCOME_MS)
            return
        }
        breakThrough()
    }

    private fun breakThrough() {
        reveal.centerX = reveal.width / 2f
        reveal.centerY =
            requireViewById<View>(R.id.henshin_frame).paddingTop +
                mark.top +
                mark.translationY +
                mark.height / 2f
        val far =
            hypot(reveal.width / 2f, maxOf(reveal.centerY, reveal.height - reveal.centerY)) * 1.04f
        val start = charge
        val opening = AccelerateInterpolator(1.5f)
        val letters = PathInterpolator(.2f, .8f, .2f, 1f)
        arrived.alpha = 0f
        val rise = 18 * resources.displayMetrics.density
        ValueAnimator.ofFloat(0f, 1f).apply {
            duration = REVEAL_MS
            interpolator = LinearInterpolator()
            addUpdateListener {
                val at = it.animatedValue as Float
                val wide = opening.getInterpolation(at)
                reveal.radius = far * wide
                reveal.shine = 1f - wide * .6f
                val gone = (1f - at * 3.2f).coerceIn(0f, 1f)
                listOf(word, heading).forEach { view -> view.alpha = gone }
                hint.alpha = minOf(hint.alpha, gone)
                enter.alpha = minOf(enter.alpha, gone)
                val scale = 1f + .07f * start * start + .5f * wide
                mark.scaleX = scale
                mark.scaleY = scale
                mark.alpha = gone
                val shown = letters.getInterpolation(((at - .42f) / .58f).coerceIn(0f, 1f))
                arrived.alpha = shown
                arrived.translationY = (1f - shown) * rise
            }
            addListener(
                object : AnimatorListenerAdapter() {
                    override fun onAnimationEnd(animation: Animator) {
                        reveal.visibility = View.INVISIBLE
                        arrived
                            .animate()
                            .alpha(0f)
                            .setStartDelay(WELCOME_MS)
                            .setDuration(FADE_MS)
                            .withEndAction { goHome() }
                            .start()
                    }
                }
            )
            start()
        }
    }

    private fun goHome() {
        // The wallpaper is there already, so the icons only have to appear on it.
        overrideActivityTransition(OVERRIDE_TRANSITION_CLOSE, 0, 0)
        HenshinPageActivity.reached = 0f
        if (HenshinPreview.next(this)) return
        isDone = true
        SetupWizardUtils.finishSetupWizard(this)
    }

    override fun onNextPressed() = complete()

    override fun applyForwardTransition() = fade(OVERRIDE_TRANSITION_OPEN)

    override fun applyBackwardTransition() = fade(OVERRIDE_TRANSITION_CLOSE)

    private companion object {
        const val TAG = "HenshinFinish"

        /** Both as on the opening screen. */
        const val HORIZON = .775f
        const val MARK_OVER_DP = 186f

        const val ARRIVE_MS = 1100L
        const val HOLD_MS = 1800L
        const val LOSE_MS = 700L
        const val STILL_HOLD_MS = 700L
        const val REVEAL_MS = 1050L
        const val WELCOME_MS = 650L
        const val FADE_MS = 240L
        const val DAWN = .42f
        const val TICKS = 22
        val KEYS =
            setOf(
                KeyEvent.KEYCODE_DPAD_CENTER,
                KeyEvent.KEYCODE_ENTER,
                KeyEvent.KEYCODE_NUMPAD_ENTER,
                KeyEvent.KEYCODE_BUTTON_A,
            )

        /** The wizard may start this page again while it closes. */
        @Volatile private var isDone = false
    }
}
