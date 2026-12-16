/*
 * SPDX-FileCopyrightText: 2026 Gustyx-Power
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lineageos.setupwizard.henshin

import android.animation.ValueAnimator
import android.content.Context
import android.util.AttributeSet
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.VelocityTracker
import android.view.ViewConfiguration
import android.widget.FrameLayout
import androidx.dynamicanimation.animation.FloatValueHolder
import androidx.dynamicanimation.animation.SpringAnimation
import androidx.dynamicanimation.animation.SpringForce
import kotlin.math.abs

/**
 * Follows a finger that moves up anywhere on it, also when the finger started on a button. [pull]
 * goes from 0 to 1. Letting go far enough or fast enough completes it, otherwise it springs back.
 */
class HenshinPullLayout(context: Context, attrs: AttributeSet? = null) :
    FrameLayout(context, attrs) {
    private val slop = ViewConfiguration.get(context).scaledTouchSlop
    private val fling = 900 * resources.displayMetrics.density
    private val holder = FloatValueHolder(0f)
    private val spring =
        SpringAnimation(holder).apply {
            minimumVisibleChange = .001f
            spring = SpringForce().setDampingRatio(1f).setStiffness(SETTLE)
            addUpdateListener { _, value, _ -> move(value) }
            addEndListener { _, canceled, value, _ ->
                if (!canceled && value > .5f) onComplete?.invoke()
            }
        }
    private var tracker: VelocityTracker? = null
    private var downX = 0f
    private var downY = 0f
    private var dragging = false
    private var armed = false

    var pull = 0f
        private set

    var onPull: ((Float) -> Unit)? = null
    var onComplete: (() -> Unit)? = null
    var onTouch: (() -> Unit)? = null

    /** The same as the gesture, for the button and for anyone who cannot swipe. */
    fun complete() = settle(1f, 0f)

    fun reset(animate: Boolean) {
        if (animate) settle(0f, 0f)
        else {
            spring.cancel()
            move(0f)
        }
    }

    override fun onInterceptTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                onTouch?.invoke()
                downX = event.x
                downY = event.y
                dragging = false
                tracker?.recycle()
                tracker = VelocityTracker.obtain().also { it.addMovement(event) }
            }
            MotionEvent.ACTION_MOVE -> {
                tracker?.addMovement(event)
                if (startsDrag(event)) return true
            }
        }
        return false
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        tracker?.addMovement(event)
        when (event.actionMasked) {
            MotionEvent.ACTION_MOVE -> {
                if (!dragging && !startsDrag(event)) return true
                move(((downY - event.y) / (height * REACH)).coerceIn(0f, 1f))
                if (pull >= COMMIT != armed) {
                    armed = !armed
                    performHapticFeedback(
                        if (armed) HapticFeedbackConstants.GESTURE_THRESHOLD_ACTIVATE
                        else HapticFeedbackConstants.GESTURE_THRESHOLD_DEACTIVATE
                    )
                }
            }
            MotionEvent.ACTION_UP,
            MotionEvent.ACTION_CANCEL -> {
                if (dragging) {
                    tracker?.computeCurrentVelocity(1000)
                    val up = -(tracker?.yVelocity ?: 0f)
                    val go =
                        event.actionMasked == MotionEvent.ACTION_UP &&
                            (up > fling || pull >= COMMIT && up > -fling)
                    settle(if (go) 1f else 0f, up / (height * REACH))
                }
                dragging = false
                tracker?.recycle()
                tracker = null
            }
        }
        return true
    }

    private fun startsDrag(event: MotionEvent): Boolean {
        val up = downY - event.y
        if (dragging || pull == 1f) return dragging
        if (up < slop || up < abs(event.x - downX)) return false
        spring.cancel()
        // The finger keeps its place on the page from here on.
        downY = event.y + pull * height * REACH
        armed = pull >= COMMIT
        dragging = true
        return true
    }

    private fun settle(target: Float, velocity: Float) {
        if (!ValueAnimator.areAnimatorsEnabled()) {
            spring.cancel()
            move(target)
            if (target == 1f) onComplete?.invoke()
            return
        }
        spring.cancel()
        holder.value = pull
        spring.setStartVelocity(velocity)
        spring.animateToFinalPosition(target)
    }

    private fun move(value: Float) {
        pull = value.coerceIn(0f, 1f)
        onPull?.invoke(pull)
    }

    private companion object {
        /** How much of the height the finger travels for the whole way. */
        const val REACH = .5f
        const val COMMIT = .34f
        const val SETTLE = 130f
    }
}
