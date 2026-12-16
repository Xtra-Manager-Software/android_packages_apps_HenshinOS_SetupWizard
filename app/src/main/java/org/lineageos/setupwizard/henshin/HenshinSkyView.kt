/*
 * SPDX-FileCopyrightText: 2026 Gustyx-Power
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lineageos.setupwizard.henshin

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RuntimeShader
import android.util.AttributeSet
import android.view.View

/**
 * The sky over a planet, of which only the lit rim shows. It is the ground of every page: the
 * opening screen looks at the horizon from above, a swipe lifts it, and the following pages lie on
 * the planet with the rim at their top.
 *
 * One shader draws all of it, which keeps the dark gradients free of bands. It only runs again when
 * one of the values changes.
 */
class HenshinSkyView(context: Context, attrs: AttributeSet? = null) : View(context, attrs) {
    private val shader = RuntimeShader(SKY)
    private val paint = Paint().also { it.shader = shader }
    private val density = resources.displayMetrics.density

    /** Night is 0, day is 1. */
    var day by value(0f)
    /** The top of the planet in parts of the height. */
    var horizon by value(.8f)
    /** Where the light meets the rim, in parts of the width. */
    var focus by value(.5f)
    var glow by value(1f)
    var stars by value(1f)
    /** The radius of the planet in parts of the width. */
    var radius by value(1.5f)

    init {
        // The page above animates far more often than the sky.
        setLayerType(LAYER_TYPE_HARDWARE, null)
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
    }

    override fun onDraw(canvas: Canvas) {
        shader.setFloatUniform("size", width.toFloat(), height.toFloat())
        shader.setFloatUniform("dp", density)
        shader.setFloatUniform("day", day)
        val ground = HenshinPalette(day).ground
        shader.setFloatUniform(
            "ground",
            Color.red(ground) / 255f,
            Color.green(ground) / 255f,
            Color.blue(ground) / 255f,
        )
        shader.setFloatUniform("horizon", horizon * height)
        shader.setFloatUniform("radius", radius * width)
        shader.setFloatUniform("focus", focus * width)
        shader.setFloatUniform("glow", glow)
        shader.setFloatUniform("stars", stars)
        canvas.drawPaint(paint)
    }

    private fun value(initial: Float) =
        object : kotlin.properties.ReadWriteProperty<View, Float> {
            private var current = initial

            override fun getValue(thisRef: View, property: kotlin.reflect.KProperty<*>) = current

            override fun setValue(
                thisRef: View,
                property: kotlin.reflect.KProperty<*>,
                value: Float,
            ) {
                if (current == value) return
                current = value
                invalidate()
            }
        }

    private companion object {
        const val SKY =
            """
uniform float2 size;
uniform float dp;
uniform float day;
uniform float3 ground;
uniform float horizon;
uniform float radius;
uniform float focus;
uniform float glow;
uniform float stars;

float hash(float2 p) {
    p = fract(p * float2(123.34, 456.21));
    p += dot(p, p + 45.32);
    return fract(p.x * p.y);
}

half4 main(float2 p) {
    // Distance from the rim in dp, positive in the sky.
    float2 center = float2(size.x * 0.5, horizon + radius);
    float d = (length(p - center) - radius) / dp;
    float side = (p.x - focus) / (size.x * 0.58);
    float lit = exp(-side * side) * glow;
    float dawn = 4.0 * day * (1.0 - day);
    float3 blue = mix(float3(0.23, 0.55, 1.0), float3(0.42, 0.68, 1.0), day);
    float3 color;

    if (d > 0.0) {
        float h = clamp(p.y / max(horizon, 1.0), 0.0, 1.0);
        float3 night = mix(float3(0.016, 0.020, 0.031), float3(0.026, 0.040, 0.072), h * h);
        float3 dusk = mix(float3(0.11, 0.14, 0.30), float3(0.42, 0.32, 0.46), h * h);
        float3 noon = mix(float3(0.70, 0.83, 0.995), float3(0.93, 0.965, 1.0), h);
        color = day < 0.5 ? mix(night, dusk, day * 2.0) : mix(dusk, noon, day * 2.0 - 1.0);
        float wide = exp(-d / 78.0);
        if (stars > 0.0 && day < 1.0) {
            float2 grid = p / (44.0 * dp);
            float2 cell = floor(grid);
            float seed = hash(cell);
            if (seed > 0.35) {
                float2 at = (float2(hash(cell + 7.0), hash(cell + 13.0)) - 0.5) * 0.8;
                float r = length(fract(grid) - 0.5 - at);
                float star = smoothstep(0.012 + 0.016 * seed, 0.004, r);
                color += star * (0.25 + 0.6 * seed) * stars * (1.0 - wide) * (1.0 - day);
            }
        }
        float halo = exp(-d / 13.0) * 0.50 + wide * 0.30;
        color += blue * halo * lit * (1.0 - day);
        color = mix(color, float3(1.0), halo * lit * day * 0.75);
        color += float3(0.85, 0.38, 0.16) * wide * lit * dawn * 0.50;
    } else {
        float inner = exp(d / 20.0) * 0.40 + exp(d / 95.0) * 0.17;
        color = ground + blue * inner * lit * (1.0 - day);
        color = mix(color, blue, inner * lit * day * 0.42);
    }
    if (abs(d) < 18.0) {
        float rim = exp(-d * d / 1.3) * 0.95 + exp(-abs(d) / 3.5) * 0.30;
        float3 edge = mix(float3(0.80, 0.91, 1.0), float3(1.0), day);
        color = mix(color, edge, clamp(rim * lit, 0.0, 1.0));
    }
    // Interleaved gradient noise, against bands in the dark parts.
    color += (fract(52.9829 * fract(dot(p, float2(0.06711, 0.00584)))) - 0.5) / 255.0;
    return half4(half3(clamp(color, 0.0, 1.0)), 1.0);
}
"""
    }
}
