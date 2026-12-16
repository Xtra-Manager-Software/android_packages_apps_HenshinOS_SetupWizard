/*
 * SPDX-FileCopyrightText: 2026 Gustyx-Power
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lineageos.setupwizard.henshin

import kotlin.math.abs
import kotlin.math.sqrt

/**
 * A unit-mass spring with the parameters of Compose `spring(dampingRatio, stiffness)`, stepped by
 * elapsed frame time so a View can animate without an animator per property.
 */
internal class HenshinSpring(
    private val dampingRatio: Float,
    private val stiffness: Float,
    private val threshold: Float,
) {
    var value = 0f
        private set

    var velocity = 0f
        private set

    var target = 0f

    val isMoving: Boolean
        get() = value != target || velocity != 0f

    fun snap(to: Float) {
        value = to
        target = to
        velocity = 0f
    }

    /** Advances by [seconds] in small fixed steps; returns true while the spring still moves. */
    fun step(seconds: Float): Boolean {
        var remaining = seconds.coerceIn(0f, MAX_STEP_SECONDS)
        val damping = 2f * dampingRatio * sqrt(stiffness)
        while (remaining > 0f && isMoving) {
            val dt = remaining.coerceAtMost(SUBSTEP_SECONDS)
            velocity += (-stiffness * (value - target) - damping * velocity) * dt
            value += velocity * dt
            remaining -= dt
            if (abs(value - target) < threshold && abs(velocity) < threshold * REST_VELOCITY) {
                value = target
                velocity = 0f
            }
        }
        return isMoving
    }

    private companion object {
        const val SUBSTEP_SECONDS = 1f / 240f
        // A frame after a long pause (or the first one after attach) should not jump past the
        // target: the integration is capped and the spring then settles normally.
        const val MAX_STEP_SECONDS = 1f
        const val REST_VELOCITY = 50f
    }
}
