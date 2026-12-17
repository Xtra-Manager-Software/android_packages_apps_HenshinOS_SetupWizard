/*
 * SPDX-FileCopyrightText: 2026 Gustyx-Power
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lineageos.setupwizard.henshin

import android.app.WallpaperManager
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Picture
import android.graphics.Point
import android.graphics.RuntimeShader
import android.util.Log
import android.view.WindowManager
import org.lineageos.setupwizard.R

/**
 * The wallpapers of HenshinOS. They are shaders and not images, so they fit every display without a
 * loss and take no room. [focus] is the height of what matters most in them, and [light] is how
 * bright they are around it.
 */
internal enum class HenshinWallpaper(
    val title: Int,
    val focus: Float,
    val light: Float,
    private val code: String,
) {
    HORIZON(R.string.henshin_wallpaper_horizon, .66f, .02f, HORIZON_CODE),
    DAWN(R.string.henshin_wallpaper_dawn, .62f, .16f, DAWN_CODE),
    ORBIT(R.string.henshin_wallpaper_orbit, .48f, .02f, ORBIT_CODE),
    FLOW(R.string.henshin_wallpaper_flow, .47f, .05f, FLOW_CODE),
    NOON(R.string.henshin_wallpaper_noon, .60f, .78f, NOON_CODE);

    /** A new one every time, because a picture only refers to it and may be drawn later. */
    private fun paint(size: Point) =
        Paint().also {
            it.shader =
                RuntimeShader(TOOLS + code).apply {
                    setFloatUniform("size", size.x.toFloat(), size.y.toFloat())
                }
        }

    /** The whole wallpaper for a display of this [size]. */
    fun render(size: Point): Bitmap = picture(size.x, size.y) { it.drawPaint(paint(size)) }

    /**
     * [width] x [height] of the wallpaper around its [focus]. [share] is the part of the width of
     * the [display] that is seen.
     */
    fun detail(display: Point, width: Int, height: Int, share: Float): Bitmap {
        val scale = width / (display.x * share)
        val top = (display.y * focus - height / scale / 2).coerceIn(0f, display.y - height / scale)
        return picture(width, height) {
            it.scale(scale, scale)
            it.translate(-display.x * (1f - share) / 2, -top)
            it.drawPaint(paint(display))
        }
    }

    /** The shaders need the GPU, and a picture is the way to it outside of a view. */
    private fun picture(width: Int, height: Int, draw: (Canvas) -> Unit): Bitmap {
        val picture = Picture()
        draw(picture.beginRecording(width, height))
        picture.endRecording()
        return Bitmap.createBitmap(picture, width, height, Bitmap.Config.HARDWARE)
    }

    companion object {
        private const val TAG = "HenshinWallpaper"

        fun displaySize(context: Context): Point {
            val bounds = context.getSystemService(WindowManager::class.java).maximumWindowMetrics
            return Point(bounds.bounds.width(), bounds.bounds.height())
        }

        /** Somebody has brought a wallpaper along, with a backup for example. */
        fun isChosen(context: Context): Boolean {
            val manager = WallpaperManager.getInstance(context)
            if (manager.wallpaperInfo != null) return true
            return runCatching {
                    manager.getWallpaperFile(WallpaperManager.FLAG_SYSTEM)?.use { true } ?: false
                }
                .onFailure { Log.w(TAG, "Could not look at the wallpaper", it) }
                .getOrDefault(false)
        }
    }

    /**
     * Sets it for the home and the lock screen. Takes about a second, so not on the main thread.
     */
    fun apply(context: Context) {
        runCatching {
                val picture = render(displaySize(context)).copy(Bitmap.Config.ARGB_8888, false)
                WallpaperManager.getInstance(context)
                    .setBitmap(
                        picture,
                        null,
                        /* allowBackup= */ true,
                        WallpaperManager.FLAG_SYSTEM or WallpaperManager.FLAG_LOCK,
                    )
            }
            .onFailure { Log.e(TAG, "Could not set the wallpaper", it) }
    }
}

/** In all of them u is one for the width of the display, and y runs downwards. */
private const val TOOLS =
    """
uniform float2 size;

float permute(float x) {
    return mod((x * 34.0 + 1.0) * x, 289.0);
}

// For whole numbers. Every step is exact, so two cells agree on the corner they share.
float hash(float2 p) {
    p = mod(p, 289.0);
    return fract(permute(permute(p.x) + p.y) / 41.0);
}

float noise(float2 p) {
    float2 cell = floor(p);
    float2 f = fract(p);
    f = f * f * (3.0 - 2.0 * f);
    return mix(
        mix(hash(cell), hash(cell + float2(1.0, 0.0)), f.x),
        mix(hash(cell + float2(0.0, 1.0)), hash(cell + 1.0), f.x),
        f.y);
}

float clouds(float2 p) {
    float sum = 0.0;
    float part = 0.5;
    for (int i = 0; i < 5; i++) {
        sum += part * noise(p);
        p = float2(0.8 * p.x - 0.6 * p.y, 0.6 * p.x + 0.8 * p.y) * 2.03 + 7.1;
        part *= 0.5;
    }
    return sum;
}

// Points of different size. One cell of the grid holds one of them at most.
float stars(float2 u, float grid, float share) {
    float2 p = u * grid;
    float2 cell = floor(p);
    float seed = hash(cell + grid);
    if (seed > share) return 0.0;
    float2 at = (float2(hash(cell + 57.0), hash(cell + 113.0)) - 0.5) * 0.7;
    float r = length(fract(p) - 0.5 - at) / grid * size.x;
    float big = hash(cell + 171.0);
    float wide = size.x / 1080.0 * mix(0.9, 2.6, big * big * big);
    return exp(-r * r / (wide * wide)) * mix(0.25, 1.0, big);
}

half4 done(float3 color, float2 p) {
    // Interleaved gradient noise, against bands in the dark parts.
    color += (fract(52.9829 * fract(dot(p, float2(0.06711, 0.00584)))) - 0.5) / 255.0;
    return half4(half3(clamp(color, 0.0, 1.0)), 1.0);
}
"""

/** The planet of the setup, by night. */
private const val HORIZON_CODE =
    """
half4 main(float2 p) {
    float2 u = p / size.x;
    float tall = size.y / size.x;
    float2 center = float2(0.5, tall * 0.72 + 1.5);
    float d = length(u - center) - 1.5;
    float side = (u.x - 0.64) / 0.46;
    float lit = exp(-side * side);
    float3 blue = float3(0.20, 0.52, 1.0);
    float3 color;
    if (d > 0.0) {
        float h = clamp(u.y / (tall * 0.72), 0.0, 1.0);
        color = mix(float3(0.010, 0.013, 0.024), float3(0.016, 0.032, 0.072), h * h);
        float band = clouds(u * 2.1 + float2(3.0, 1.0));
        float veil = smoothstep(0.42, 0.85, band) * exp(-pow((u.y - u.x * 0.55 - tall * 0.16) * 2.1, 2.0));
        color += mix(float3(0.07, 0.10, 0.24), float3(0.03, 0.13, 0.22), band) * veil * 0.85;
        float shown = 1.0 - exp(-d * 9.0);
        color += float3(0.82, 0.90, 1.0) * stars(u, 13.0, 0.42) * shown;
        color += float3(0.70, 0.82, 1.0) * stars(u + 0.37, 29.0, 0.30) * 0.65 * shown;
        color += blue * (exp(-d * 34.0) * 0.55 + exp(-d * 7.0) * 0.36) * lit;
        color += float3(0.30, 0.42, 1.0) * exp(-d * 2.6) * 0.10;
    } else {
        float ground = clouds(float2(u.x * 5.0, d * 22.0) + 4.0);
        color = float3(0.008, 0.011, 0.020);
        color += blue * exp(d * 42.0) * 0.46 * lit * mix(0.7, 1.3, ground);
        color += blue * exp(d * 9.0) * 0.17 * lit * mix(0.5, 1.5, ground);
    }
    float edge = abs(d) * size.x / 1080.0 * 392.0;
    float rim = exp(-edge * edge * 1.1) * 0.95 + exp(-edge * 0.42) * 0.30;
    color = mix(color, float3(0.84, 0.93, 1.0), clamp(rim * (lit * 1.02 + 0.05), 0.0, 1.0));
    // The glint where the light breaks over the rim.
    float2 spot = u - float2(0.64, center.y - sqrt(2.25 - 0.0196));
    float glint = exp(-abs(spot.y) * 150.0) * exp(-abs(spot.x) * 6.5);
    color += float3(0.62, 0.82, 1.0) * (glint * 0.55 + exp(-dot(spot, spot) * 420.0) * 0.55);
    return done(color, p);
}
"""

/** The same planet when the sun comes over the rim. */
private const val DAWN_CODE =
    """
half4 main(float2 p) {
    float2 u = p / size.x;
    float tall = size.y / size.x;
    float2 center = float2(0.5, tall * 0.72 + 1.5);
    float d = length(u - center) - 1.5;
    float2 sun = float2(0.36, center.y - sqrt(2.25 - 0.0196) - 0.010);
    float away = length(u - sun);
    float3 color;
    if (d > 0.0) {
        float h = clamp(u.y / (tall * 0.72), 0.0, 1.0);
        color = mix(float3(0.030, 0.045, 0.135), float3(0.135, 0.125, 0.330), smoothstep(0.0, 0.55, h));
        color = mix(color, float3(0.480, 0.265, 0.430), smoothstep(0.42, 0.86, h));
        color = mix(color, float3(0.985, 0.560, 0.330), smoothstep(0.74, 1.04, h) * 0.86);
        float band = clouds(float2(u.x * 1.5, u.y * 4.6) + 2.0);
        float veil = smoothstep(0.46, 0.80, band) * smoothstep(0.28, 0.75, h);
        color = mix(color, color * 1.28 + float3(0.10, 0.035, 0.03), veil * 0.55);
        color += float3(0.86, 0.90, 1.0) * stars(u, 15.0, 0.34) * (1.0 - smoothstep(0.18, 0.52, h));
        color += float3(1.0, 0.62, 0.34) * exp(-away * 3.4) * 0.55;
        color += float3(1.0, 0.80, 0.56) * exp(-away * 13.0) * 0.60;
        float disc = 1.0 - smoothstep(0.047, 0.050, away);
        color = mix(color, float3(1.0, 0.955, 0.86), disc);
    } else {
        float ground = clouds(float2(u.x * 5.0, d * 20.0) + 9.0);
        color = mix(float3(0.040, 0.034, 0.085), float3(0.016, 0.016, 0.042), clamp(-d * 2.4, 0.0, 1.0));
        float lit = exp(-pow((u.x - sun.x) / 0.44, 2.0));
        color += float3(0.95, 0.42, 0.26) * exp(d * 26.0) * 0.46 * (lit + 0.14) * mix(0.7, 1.3, ground);
        color += float3(0.60, 0.26, 0.42) * exp(d * 7.0) * 0.15 * mix(0.5, 1.5, ground);
    }
    float edge = abs(d) * size.x / 1080.0 * 392.0;
    float rim = exp(-edge * edge * 1.1) * 0.9 + exp(-edge * 0.42) * 0.30;
    float near = exp(-pow((u.x - sun.x) / 0.52, 2.0));
    color = mix(color, float3(1.0, 0.90, 0.78), clamp(rim * (near + 0.12), 0.0, 1.0));
    float2 spot = u - sun;
    color += float3(1.0, 0.72, 0.46) * exp(-abs(spot.y) * 120.0) * exp(-abs(spot.x) * 4.6) * 0.34;
    return done(color, p);
}
"""

/** Midday, for anyone who likes it bright. */
private const val NOON_CODE =
    """
half4 main(float2 p) {
    float2 u = p / size.x;
    float tall = size.y / size.x;
    float2 center = float2(0.5, tall * 0.72 + 1.5);
    float d = length(u - center) - 1.5;
    float2 sun = float2(0.70, tall * 0.17);
    float3 color;
    if (d > 0.0) {
        float h = clamp(u.y / (tall * 0.72), 0.0, 1.0);
        color = mix(float3(0.36, 0.63, 0.975), float3(0.67, 0.835, 0.995), smoothstep(0.0, 0.72, h));
        color = mix(color, float3(0.945, 0.975, 1.0), smoothstep(0.55, 1.0, h));
        float band = clouds(float2(u.x * 1.7, u.y * 3.1) + 5.0);
        float veil = smoothstep(0.42, 0.74, band) * smoothstep(0.05, 0.5, h);
        color = mix(color, float3(1.0), veil * 0.72);
        float away = length(u - sun);
        color = mix(color, float3(1.0), exp(-away * 4.2) * 0.62);
        color = mix(color, float3(1.0), 1.0 - smoothstep(0.052, 0.058, away));
        color = mix(color, float3(1.0), exp(-d * 24.0) * 0.8);
    } else {
        float ground = clouds(float2(u.x * 4.0, d * 12.0) + 1.0);
        color = mix(float3(0.90, 0.945, 0.995), float3(0.70, 0.815, 0.965), clamp(-d * 1.35, 0.0, 1.0));
        color = mix(color, float3(0.45, 0.66, 0.96), exp(d * 20.0) * 0.40 * mix(0.6, 1.4, ground));
    }
    float edge = abs(d) * size.x / 1080.0 * 392.0;
    float rim = exp(-edge * edge * 0.9) * 0.95 + exp(-edge * 0.34) * 0.4;
    color = mix(color, float3(1.0), clamp(rim, 0.0, 1.0));
    return done(color, p);
}
"""

/** The orbit of the mark around a dark planet. */
private const val ORBIT_CODE =
    """
half4 main(float2 p) {
    float2 u = p / size.x;
    float tall = size.y / size.x;
    float2 q = u - float2(0.5, tall * 0.49);
    float r = length(q);
    float3 color = mix(float3(0.022, 0.042, 0.100), float3(0.005, 0.007, 0.014), smoothstep(0.05, 1.05, r));
    float band = clouds(u * 2.4 + float2(8.0, 2.0));
    color += float3(0.03, 0.09, 0.22) * smoothstep(0.42, 0.85, band) * exp(-r * 1.5);
    color += float3(0.80, 0.89, 1.0) * stars(u, 14.0, 0.36) * 0.9;
    color += float3(0.70, 0.82, 1.0) * stars(u + 0.61, 31.0, 0.26) * 0.5;

    // The planet, lit from the upper right.
    float wide = 0.300;
    float body = r - wide;
    float3 n = float3(q / wide, sqrt(max(0.0, 1.0 - r * r / (wide * wide))));
    float3 from = normalize(float3(0.64, -0.66, 0.24));
    float shade = max(dot(n, from), 0.0);
    float rim = pow(1.0 - n.z, 3.2);
    float facing = dot(normalize(q + 0.0001), normalize(from.xy));
    float grain = clouds(float2(n.x * 2.0 + n.y * 0.7, n.y * 5.2 - n.x * 1.8) + 6.0);
    float3 planet = float3(0.009, 0.014, 0.030);
    planet += mix(float3(0.06, 0.20, 0.58), float3(0.22, 0.50, 0.96), grain) * pow(shade, 1.7) * 0.85;
    planet += float3(0.50, 0.77, 1.0) * rim * (0.05 + 1.15 * smoothstep(0.0, 1.0, facing));
    color += float3(0.22, 0.52, 1.0) * exp(-max(body, 0.0) * 15.0) * 0.42 * smoothstep(-0.6, 1.0, facing);

    // The orbit is tilted as in the mark. Its upper half passes in front.
    float2 t = float2(0.94264 * q.x - 0.33381 * q.y, 0.33381 * q.x + 0.94264 * q.y);
    float2 axes = float2(0.565, 0.135);
    float l = length(t / axes);
    float away = abs(l - 1.0) * l / max(length(t / (axes * axes)), 0.0001);
    float turn = atan(t.y / axes.y, t.x / axes.x) / 6.2831853 + 0.5;
    // The light comes from the left over the top and is on its way to the right end.
    float behind = fract(0.385 - turn);
    float ahead = fract(turn - 0.385);
    float tail = max(exp(-behind * 5.2), exp(-ahead * 70.0));
    float px = away * 1080.0;
    float core = exp(-px * px / mix(3.0, 11.0, tail));
    float glow = exp(-px * 0.115) * 0.34 + exp(-px * 0.028) * 0.12;
    float3 line = mix(float3(0.17, 0.40, 0.84), float3(0.93, 0.975, 1.0), tail) * core * (0.42 + 0.75 * tail);
    line += float3(0.25, 0.56, 1.0) * glow * tail * 1.25;
    float front = 1.0 - smoothstep(-0.004, 0.004, t.y);
    color += line * (1.0 - front);
    color = mix(planet, color, smoothstep(-0.0009, 0.0009, body));
    color += line * front;
    float2 head = float2(0.7501, -0.6613) * axes;
    float2 spot = t - head;
    color += float3(0.72, 0.88, 1.0) * (exp(-dot(spot, spot) * 5200.0) + exp(-length(spot) * 26.0) * 0.34);
    return done(color, p);
}
"""

/** Waves of glass, each with the lit rim of the planet, tilted like the orbit. */
private const val FLOW_CODE =
    """
half4 main(float2 p) {
    float2 u = p / size.x;
    float tall = size.y / size.x;
    float2 c = u - float2(0.5, tall * 0.5);
    float2 q = float2(0.94264 * c.x - 0.33381 * c.y, 0.33381 * c.x + 0.94264 * c.y);
    float far = clouds(u * 1.6 + 3.0);
    float3 color = mix(float3(0.006, 0.010, 0.026), float3(0.012, 0.040, 0.120), smoothstep(-1.2, 0.3, q.y) * 0.6 + far * 0.5);
    color += float3(0.80, 0.89, 1.0) * stars(u, 15.0, 0.30) * 0.55 * (1.0 - smoothstep(-0.9, -0.35, q.y));
    for (int i = 0; i < 7; i++) {
        float n = float(i);
        float rise = 0.115 - n * 0.006;
        float line = -0.62 + n * 0.205
            + rise * sin(q.x * (2.5 - n * 0.13) + n * 1.32 + 0.4)
            + 0.035 * sin(q.x * 5.1 - n * 2.1);
        float lean = rise * (2.5 - n * 0.13) * cos(q.x * (2.5 - n * 0.13) + n * 1.32 + 0.4)
            + 0.1785 * cos(q.x * 5.1 - n * 2.1);
        // Across the wave and not just downwards, so the rim keeps its width.
        float d = (q.y - line) / sqrt(1.0 + lean * lean);
        // Where the wave turns to the light.
        float lit = pow(0.5 + 0.5 * sin(q.x * 1.9 + n * 1.75 + 0.6), 1.6);
        color *= 1.0 - 0.62 * exp(-max(-d, 0.0) * 17.0);
        float3 deep = mix(float3(0.010, 0.030, 0.095), float3(0.016, 0.085, 0.300), n / 6.0);
        float3 glass = deep * exp(-max(d, 0.0) * 2.4);
        glass += mix(float3(0.060, 0.260, 0.820), float3(0.120, 0.440, 1.0), lit) * exp(-max(d, 0.0) * 10.0) * (0.22 + 0.62 * lit);
        glass += float3(0.30, 0.64, 1.0) * exp(-max(d, 0.0) * 46.0) * 0.34 * lit;
        // A little of what is behind shines through.
        glass += color * 0.10;
        color = mix(color, glass, smoothstep(-0.0009, 0.0009, d));
        float px = d * 1080.0;
        float rim = exp(-px * px * 0.16) * 0.92 + exp(-abs(px) * 0.17) * 0.26;
        color = mix(color, float3(0.82, 0.92, 1.0), clamp(rim * (0.10 + 0.95 * lit), 0.0, 1.0));
    }
    color *= 1.0 - 0.45 * smoothstep(tall * 0.72, tall, u.y);
    return done(color, p);
}
"""
