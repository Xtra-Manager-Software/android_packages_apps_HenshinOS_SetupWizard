/*
 * SPDX-FileCopyrightText: 2026 Gustyx-Power
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lineageos.setupwizard.henshin

import android.content.Context
import android.graphics.Canvas
import android.graphics.Path
import android.graphics.RectF
import android.graphics.RenderEffect
import android.graphics.RenderNode
import android.graphics.Shader
import kotlin.math.ceil

/** Only record the small area under the moving thumb, never the entire preference or list. */
internal class HenshinGlassThumb(
    context: Context,
    private val trackScale: Float,
    private val heightDp: Float,
    private val amountDp: Float,
) {
    /** What lies behind the track. */
    var ground = 0

    private val density = context.resources.displayMetrics.density
    private val clip = Path()
    private var glassNode: RenderNode? = null

    fun release() {
        glassNode?.discardDisplayList()
        glassNode = null
    }

    inline fun draw(
        canvas: Canvas,
        bounds: RectF,
        progress: Float,
        drawTrack: (Canvas) -> Unit,
    ): Boolean {
        if (!canvas.isHardwareAccelerated) return false
        val shader = HenshinGlassShader.lens() ?: return false
        val width = bounds.width()
        val height = bounds.height()
        val node = glassNode ?: RenderNode("HenshinGlassThumb").also { glassNode = it }
        node.setPosition(0, 0, ceil(width).toInt(), ceil(height).toInt())
        val recording = node.beginRecording()
        recording.translate(-bounds.left, -bounds.top)
        recording.drawColor(ground)
        recording.scale(
            2f / 3f + (trackScale - 2f / 3f) * progress,
            trackScale * progress,
            bounds.centerX(),
            bounds.centerY(),
        )
        drawTrack(recording)
        node.endRecording()

        var effect: RenderEffect? = null
        val blur = 8 * density * (1f - progress)
        if (blur >= .5f) {
            effect = RenderEffect.createBlurEffect(blur, blur, Shader.TileMode.CLAMP)
        }
        val refractionHeight = heightDp * density * progress
        if (refractionHeight >= .5f) {
            val radius = height / 2
            shader.setFloatUniform("size", width, height)
            shader.setFloatUniform("offset", 0f, 0f)
            shader.setFloatUniform("cornerRadii", radius, radius, radius, radius)
            shader.setFloatUniform("refractionHeight", refractionHeight)
            shader.setFloatUniform("refractionAmount", -amountDp * density * progress)
            shader.setFloatUniform("depthEffect", 0f)
            shader.setFloatUniform("chromaticAberration", 1f)
            val lens = RenderEffect.createRuntimeShaderEffect(shader, "content")
            effect = if (effect != null) RenderEffect.createChainEffect(lens, effect) else lens
        }
        node.setRenderEffect(effect)
        canvas.save()
        canvas.translate(bounds.left, bounds.top)
        clip.reset()
        clip.addRoundRect(0f, 0f, width, height, height / 2, height / 2, Path.Direction.CW)
        canvas.clipPath(clip)
        canvas.drawRenderNode(node)
        canvas.restore()
        return true
    }
}
