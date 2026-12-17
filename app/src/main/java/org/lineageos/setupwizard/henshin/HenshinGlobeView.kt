/*
 * SPDX-FileCopyrightText: 2026 Gustyx-Power
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lineageos.setupwizard.henshin

import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.content.Context
import android.graphics.BitmapFactory
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RuntimeShader
import android.graphics.Shader
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.VelocityTracker
import android.view.View
import android.view.ViewConfiguration
import android.view.animation.DecelerateInterpolator
import android.view.animation.LinearInterpolator
import android.view.animation.PathInterpolator
import androidx.core.animation.doOnEnd
import androidx.core.graphics.ColorUtils
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.asin
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import org.lineageos.setupwizard.R

/**
 * The land of the planet as points of light. It lies over a [HenshinSkyView] with the same
 * [horizon] and [radius]. The planet turns to the place that is shown while a light flies there. A
 * finger can turn it further, then it comes back by itself.
 */
class HenshinGlobeView(context: Context, attrs: AttributeSet? = null) : View(context, attrs) {
    /** A direction from the middle of the planet. */
    private class Direction(val x: Float, val y: Float, val z: Float)

    private val density = resources.displayMetrics.density
    private val slop = ViewConfiguration.get(context).scaledTouchSlop
    private val shader = RuntimeShader(LAND)
    private val ground = Paint().also { it.shader = shader }
    private val light = Paint(Paint.ANTI_ALIAS_FLAG)

    /** The top of the planet in parts of the height, as in [HenshinSkyView]. */
    var horizon = .24f
        set(value) {
            field = value
            invalidate()
        }

    /** In parts of the width. */
    var radius = .56f
        set(value) {
            field = value
            invalidate()
        }

    var day = 0f
        set(value) {
            if (field == value) return
            field = value
            invalidate()
        }

    /** What faces the viewer, in degrees. */
    private var longitude = 0f
    private var latitude = 0f
    private var from: Direction? = null
    private var place: HenshinPlaces.Place? = null
    private var way = 1f
    private var ripple = 1f
    private var turning: ValueAnimator? = null
    private var rippling: ValueAnimator? = null
    private var tracker: VelocityTracker? = null
    private var downX = 0f
    private var downY = 0f
    private var lastX = 0f
    private var lastY = 0f
    private var dragging = false
    private val goHome = Runnable { turnHome(RETURN_MS) }

    init {
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
        val options = BitmapFactory.Options().apply { inScaled = false }
        val land = BitmapFactory.decodeResource(resources, R.drawable.henshin_land, options)
        shader.setInputShader(
            "land",
            BitmapShader(land, Shader.TileMode.REPEAT, Shader.TileMode.CLAMP),
        )
    }

    /** Turns to [next]. Without a place the light goes out and the planet stays where it is. */
    internal fun show(next: HenshinPlaces.Place?, animate: Boolean) {
        removeCallbacks(goHome)
        val last = place
        if (next === last) return
        place = next
        if (next == null) {
            from = null
            invalidate()
            return
        }
        if (!animate || !ValueAnimator.areAnimatorsEnabled()) {
            turning?.cancel()
            from = null
            way = 1f
            ripple = 1f
            longitude = next.longitude
            latitude = latitudeFor(next)
            invalidate()
            return
        }
        from = last?.let(::direction)
        way = if (from == null) 1f else 0f
        turnHome(if (last == null) RETURN_MS else FLIGHT_MS)
    }

    private fun latitudeFor(place: HenshinPlaces.Place) =
        (place.latitude - ELEVATION).coerceAtLeast(-LOWEST)

    private fun turnHome(time: Long) {
        val goal = place ?: return
        turnTo(goal.longitude, latitudeFor(goal), time, FLIGHT, flying = way < 1f) { ring() }
    }

    private fun turnTo(
        toLongitude: Float,
        toLatitude: Float,
        time: Long,
        curve: android.view.animation.Interpolator,
        flying: Boolean,
        then: () -> Unit,
    ) {
        turning?.cancel()
        rippling?.cancel()
        ripple = 1f
        val startLongitude = longitude
        val startLatitude = latitude
        // The short way around.
        val across = ((toLongitude - startLongitude) % 360f + 540f) % 360f - 180f
        turning =
            ValueAnimator.ofFloat(0f, 1f).apply {
                duration = time
                interpolator = LinearInterpolator()
                addUpdateListener {
                    val part = it.animatedFraction
                    val eased = curve.getInterpolation(part)
                    longitude = startLongitude + across * eased
                    latitude = startLatitude + (toLatitude - startLatitude) * eased
                    // The light arrives before the planet has come to rest.
                    if (flying) way = LIGHT.getInterpolation((part / .82f).coerceAtMost(1f))
                    invalidate()
                }
                var canceled = false
                addListener(
                    object : android.animation.AnimatorListenerAdapter() {
                        override fun onAnimationCancel(animation: android.animation.Animator) {
                            canceled = true
                        }

                        override fun onAnimationEnd(animation: android.animation.Animator) {
                            if (canceled) return
                            turning = null
                            then()
                        }
                    }
                )
                start()
            }
    }

    /** Rings that spread from the place, a few times. Then the planet comes to rest. */
    private fun ring() {
        from = null
        rippling?.cancel()
        rippling =
            ValueAnimator.ofFloat(0f, 1f).apply {
                duration = RIPPLE_MS
                repeatCount = RIPPLES
                interpolator = LinearInterpolator()
                addUpdateListener {
                    ripple = it.animatedValue as Float
                    invalidate()
                }
                doOnEnd {
                    ripple = 1f
                    invalidate()
                }
                start()
            }
    }

    override fun onDetachedFromWindow() {
        turning?.cancel()
        rippling?.cancel()
        removeCallbacks(goHome)
        super.onDetachedFromWindow()
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = event.x
                downY = event.y
                dragging = false
                tracker?.recycle()
                tracker = VelocityTracker.obtain()
            }
            MotionEvent.ACTION_MOVE -> {
                val x = event.x - downX
                if (!dragging && abs(x) > slop && abs(x) > abs(event.y - downY)) {
                    dragging = true
                    lastX = event.x
                    lastY = event.y
                    from = null
                    way = 1f
                    turning?.cancel()
                    removeCallbacks(goHome)
                    parent.requestDisallowInterceptTouchEvent(true)
                }
                if (dragging) {
                    turnBy(event.x - lastX, event.y - lastY)
                    lastX = event.x
                    lastY = event.y
                }
            }
            MotionEvent.ACTION_UP,
            MotionEvent.ACTION_CANCEL -> {
                if (dragging) {
                    tracker?.addMovement(event)
                    tracker?.computeCurrentVelocity(1000)
                    letGo(tracker?.xVelocity ?: 0f)
                }
                dragging = false
                tracker?.recycle()
                tracker = null
            }
        }
        tracker?.addMovement(event)
        return true
    }

    /** A point under the finger stays under it, near the middle of the planet. */
    private fun turnBy(x: Float, y: Float) {
        val size = radius * width
        longitude -= x / size * DEGREES
        latitude = (latitude + y / size * DEGREES).coerceIn(-LOWEST - 20f, 70f)
        invalidate()
    }

    private fun letGo(speed: Float) {
        if (!ValueAnimator.areAnimatorsEnabled()) {
            show(place.also { place = null }, animate = false)
            return
        }
        val further = speed * .28f / (radius * width) * DEGREES
        turnTo(
            longitude - further.coerceIn(-170f, 170f),
            latitude,
            SPIN_MS,
            DecelerateInterpolator(1.8f),
            flying = false,
        ) {
            postDelayed(goHome, REST_MS)
        }
    }

    override fun onDraw(canvas: Canvas) {
        val size = radius * width
        val x = width / 2f
        val y = horizon * height + size
        shader.setFloatUniform("center", x, y)
        shader.setFloatUniform("radius", size)
        shader.setFloatUniform("turn", longitude / DEGREES, latitude / DEGREES)
        shader.setFloatUniform("day", day)
        val goal = place?.let(::direction)
        val at = goal?.let { seen(it) }
        // The points around the place light up when the light gets there.
        val near = ((way - .7f) / .3f).coerceIn(0f, 1f)
        shader.setFloatUniform("spot", at?.x ?: 0f, at?.y ?: 0f, at?.z ?: -1f)
        shader.setFloatUniform("near", if (at == null) 0f else near)
        canvas.drawPaint(ground)
        if (goal == null || at == null) return

        val glow = ColorUtils.blendARGB(0xFF5AA5FF.toInt(), 0xFF1E6FE0.toInt(), day)
        val core = ColorUtils.blendARGB(Color.WHITE, 0xFF0F57C4.toInt(), day)
        val start = from
        if (start != null && way < 1f) {
            drawFlight(canvas, start, goal, x, y, size, glow, core)
            return
        }
        if (at.z <= 0f) return
        val spotX = x + at.x * size
        val spotY = y - at.y * size
        if (ripple < 1f) {
            light.style = Paint.Style.STROKE
            for (ring in 0..1) {
                val part = ripple - ring * .34f
                if (part <= 0f) continue
                light.strokeWidth = (1.8f - part) * density
                light.color = ColorUtils.setAlphaComponent(glow, (210 * (1f - part)).toInt())
                canvas.drawCircle(spotX, spotY, (6f + 26f * part) * density, light)
            }
            light.style = Paint.Style.FILL
        }
        drawLight(canvas, spotX, spotY, 1f, glow, core)
    }

    private fun drawFlight(
        canvas: Canvas,
        start: Direction,
        goal: Direction,
        x: Float,
        y: Float,
        size: Float,
        glow: Int,
        core: Int,
    ) {
        for (step in TAIL downTo 0) {
            val part = way - step * .016f
            if (part < 0f) continue
            val between = between(start, goal, part)
            val seen = seen(between)
            if (seen.z < -.05f) continue
            // It rises over the ground and comes down again.
            val high = size * (1f + .16f * sin(part * PI).toFloat())
            val fade = 1f - step / (TAIL + 1f)
            val px = x + seen.x * high
            val py = y - seen.y * high
            if (step == 0) {
                drawLight(canvas, px, py, 1f, glow, core)
            } else {
                light.color = ColorUtils.setAlphaComponent(glow, (200 * fade * fade).toInt())
                canvas.drawCircle(px, py, (.6f + 2.4f * fade) * density, light)
            }
        }
    }

    private fun drawLight(canvas: Canvas, x: Float, y: Float, scale: Float, glow: Int, core: Int) {
        for (ring in 3 downTo 1) {
            light.color = ColorUtils.setAlphaComponent(glow, 34 + (3 - ring) * 22)
            canvas.drawCircle(x, y, (3f + ring * 3.4f) * scale * density, light)
        }
        light.color = core
        canvas.drawCircle(x, y, 4.2f * scale * density, light)
    }

    private fun direction(place: HenshinPlaces.Place): Direction {
        val lat = place.latitude / DEGREES
        val lon = place.longitude / DEGREES
        return Direction(cos(lat) * sin(lon), sin(lat), cos(lat) * cos(lon))
    }

    /** The same direction as the viewer sees it: to the right, upwards, and towards them. */
    private fun seen(it: Direction): Direction {
        val turn = atan2(it.x, it.z) - longitude / DEGREES
        val flat = cos(asin(it.y.coerceIn(-1f, 1f)))
        val z = flat * cos(turn)
        val tilt = latitude / DEGREES
        return Direction(
            flat * sin(turn),
            it.y * cos(tilt) - z * sin(tilt),
            it.y * sin(tilt) + z * cos(tilt),
        )
    }

    /** A point on the shortest way over the ground. */
    private fun between(a: Direction, b: Direction, part: Float): Direction {
        val angle = acos((a.x * b.x + a.y * b.y + a.z * b.z).coerceIn(-1f, 1f))
        if (angle < .001f) return b
        val first = sin((1f - part) * angle) / sin(angle)
        val second = sin(part * angle) / sin(angle)
        return Direction(
            a.x * first + b.x * second,
            a.y * first + b.y * second,
            a.z * first + b.z * second,
        )
    }

    private companion object {
        const val DEGREES = (180 / PI).toFloat()
        /** How far above the middle of the planet the place is, where the card still shows it. */
        const val ELEVATION = 38f
        const val LOWEST = 58f
        const val FLIGHT_MS = 1500L
        const val RETURN_MS = 1100L
        const val SPIN_MS = 900L
        const val REST_MS = 700L
        const val RIPPLE_MS = 1700L
        const val RIPPLES = 2
        const val TAIL = 22
        val FLIGHT = PathInterpolator(.45f, 0f, .12f, 1f)
        val LIGHT = PathInterpolator(.4f, 0f, .3f, 1f)

        const val LAND =
            """
uniform shader land;
uniform float2 center;
uniform float radius;
uniform float2 turn;
uniform float day;
uniform float3 spot;
uniform float near;

const float PI = 3.14159265;
const float ROWS = 100.0;

half4 main(float2 p) {
    float2 q = (p - center) / radius;
    q.y = -q.y;
    float r2 = dot(q, q);
    if (r2 >= 0.998) return half4(0.0);
    float z = sqrt(1.0 - r2);

    // Back to where this point is on the map.
    float up = q.y * cos(turn.y) + z * sin(turn.y);
    float front = z * cos(turn.y) - q.y * sin(turn.y);
    float lat = asin(clamp(up, -1.0, 1.0));
    float across = fract((atan(q.x, front) + turn.x) / (2.0 * PI) + 0.5);

    // The points lie in rows, fewer of them towards the poles.
    float row = floor((lat / PI + 0.5) * ROWS);
    float rowLat = ((row + 0.5) / ROWS - 0.5) * PI;
    float count = max(1.0, floor(cos(rowLat) * ROWS * 2.0 + 0.5));
    float column = floor(across * count);
    float2 at = float2((column + 0.5) / count, 1.0 - (row + 0.5) / ROWS);
    if (land.eval(floor(at * float2(400.0, 200.0)) + 0.5).r < 0.5) return half4(0.0);

    float2 off = float2(
        (across * count - column - 0.5) / count * 2.0 * ROWS * cos(rowLat),
        (lat - rowLat) / PI * ROWS);
    float soft = ROWS / (PI * radius * max(z, 0.2));
    float point = 1.0 - smoothstep(0.31 - soft, 0.31 + soft, length(off));

    float away = acos(clamp(dot(float3(q, z), spot), -1.0, 1.0));
    float lit = exp(-away * away * 22.0) * near;
    // The light comes from behind the rim, so the land is brightest there.
    float shine = 0.30 + 0.60 * smoothstep(-0.1, 1.0, q.y);
    float3 night = mix(float3(0.35, 0.60, 1.0), float3(0.86, 0.94, 1.0), lit);
    float3 noon = mix(float3(0.36, 0.53, 0.84), float3(0.06, 0.32, 0.78), lit);
    float strength = mix(shine, mix(0.62, 0.50, q.y), day);
    float alpha = point * clamp(strength + lit * 0.8, 0.0, 1.0) * smoothstep(0.0, 0.22, z);
    return half4(half3(mix(night, noon, day) * alpha), alpha);
}
"""
    }
}
