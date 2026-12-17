/*
 * SPDX-FileCopyrightText: 2026 Gustyx-Power
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lineageos.setupwizard.henshin

import android.animation.ValueAnimator
import android.graphics.RenderEffect
import android.graphics.Shader
import android.view.View
import android.view.animation.DecelerateInterpolator

/**
 * Dissolves texts and lets them come back as something else. The system halts for a moment while it
 * changes its language, and this is what happens in the meantime.
 */
internal class HenshinMelt(private val views: () -> List<View>) {
    private var amount = 0f
    private var animator: ValueAnimator? = null

    fun away() = run(1f, AWAY_MS)

    fun back() = run(0f, BACK_MS)

    fun cancel() {
        animator?.cancel()
    }

    private fun run(target: Float, time: Long) {
        animator?.cancel()
        if (!ValueAnimator.areAnimatorsEnabled()) {
            show(0f)
            return
        }
        views().forEach { it.animate().cancel() }
        animator =
            ValueAnimator.ofFloat(amount, target).apply {
                duration = time
                interpolator = DecelerateInterpolator(1.4f)
                addUpdateListener { show(it.animatedValue as Float) }
                start()
            }
    }

    private fun show(value: Float) {
        amount = value
        views().forEach {
            it.alpha = 1f - value
            it.translationY = 0f
            val blur = value * BLUR_DP * it.resources.displayMetrics.density
            it.setRenderEffect(
                if (blur < .5f) null
                else RenderEffect.createBlurEffect(blur, blur, Shader.TileMode.DECAL)
            )
        }
    }

    private companion object {
        const val AWAY_MS = 190L
        const val BACK_MS = 480L
        const val BLUR_DP = 12f
    }
}
