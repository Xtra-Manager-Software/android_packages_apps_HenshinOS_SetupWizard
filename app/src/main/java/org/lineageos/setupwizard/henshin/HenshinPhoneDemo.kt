/*
 * SPDX-FileCopyrightText: 2026 Gustyx-Power
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lineageos.setupwizard.henshin

import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.os.Handler
import android.os.Looper
import android.text.TextUtils
import android.text.format.DateFormat
import android.util.AttributeSet
import android.util.TypedValue
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.animation.PathInterpolator
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.graphics.ColorUtils
import java.util.Date
import kotlin.math.hypot

/** What can be tried on the small phone. */
internal enum class HenshinNavTask {
    HOME,
    RECENTS,
    BACK,
}

/**
 * A small phone that really reacts: an app goes home with a swipe, a pause in it opens the recent
 * apps, and an edge goes back. With buttons the three keys do the same. Until somebody touches it,
 * a ghost finger uses exactly the same input to show how it is done.
 */
class HenshinPhoneDemoView(context: Context, attrs: AttributeSet? = null) : View(context, attrs) {
    private enum class Place {
        HOME,
        APP,
        RECENTS,
    }

    private enum class Touch {
        NONE,
        TAP,
        LIFT,
        EDGE,
        BUTTON,
    }

    /** Everything that is drawn and can be between two places. */
    private class Pose {
        val window = RectF()
        /** 0 is only the icon, 1 the open app. */
        var shown = 1f
        /** How much of the recent apps there is. */
        var recents = 0f

        fun set(other: Pose) {
            window.set(other.window)
            shown = other.shown
            recents = other.recents
        }

        fun between(a: Pose, b: Pose, part: Float) {
            fun mix(from: Float, to: Float) = from + (to - from) * part
            window.set(
                mix(a.window.left, b.window.left),
                mix(a.window.top, b.window.top),
                mix(a.window.right, b.window.right),
                mix(a.window.bottom, b.window.bottom),
            )
            shown = mix(a.shown, b.shown)
            recents = mix(a.recents, b.recents)
        }
    }

    private val density = resources.displayMetrics.density
    private val slop = ViewConfiguration.get(context).scaledTouchSlop * .6f
    private val handler = Handler(Looper.getMainLooper())
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val clock =
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            val text = TextView(context).apply { useWideFont(weight = 560, width = 112) }
            typeface = text.typeface
            fontVariationSettings = text.fontVariationSettings
            textAlign = Paint.Align.CENTER
        }
    private val screen = RectF()
    private val box = RectF()
    private val outline = Path()
    private val cut = Path()
    private var corner = 0f

    private val pose = Pose()
    private val from = Pose()
    private val goal = Pose()
    private var place = Place.APP
    private var app = 1
    private var moving: ValueAnimator? = null

    private var touch = Touch.NONE
    private var downX = 0f
    private var downY = 0f
    private var lastX = 0f
    private var lastY = 0f
    private var dragged = false
    private var paused = false
    /** The recent apps have come up already, while the finger is still down. */
    private var fromHome = false
    private var button = -1
    private var arrow = 0f
    private var arrowLeft = true
    private var arrowY = 0f

    private var palette = HenshinPalette(0f)
    private var wallpaper: Bitmap? = null

    private var ghosting: ValueAnimator? = null
    private var ghostX = 0f
    private var ghostY = 0f
    private var ghostShown = 0f
    /** The ghost is the one that touches. What it does is not counted. */
    private var haunted = false
    private var started = false

    /** Something has been done by the person themselves. */
    internal var onDone: ((HenshinNavTask) -> Unit)? = null
    /** What there is to try can depend on where the phone is. */
    internal var onMoved: (() -> Unit)? = null
    /** The next thing to show, or null when nothing is left. */
    internal var next: () -> HenshinNavTask? = { null }

    val isHome: Boolean
        get() = place == Place.HOME

    var hasButtons = false
        set(value) {
            if (field == value) return
            field = value
            release()
            go(Place.APP)
            restart(FIRST_MS)
        }

    var hasHint = true
        set(value) {
            field = value
            invalidate()
        }

    init {
        // The rows below say and do the same without it.
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
    }

    fun show(picture: Bitmap) {
        wallpaper = picture
        invalidate()
    }

    internal fun paint(colors: HenshinPalette) {
        palette = colors
        invalidate()
    }

    // Places

    override fun onSizeChanged(w: Int, h: Int, oldWidth: Int, oldHeight: Int) {
        super.onSizeChanged(w, h, oldWidth, oldHeight)
        val frame = FRAME_DP * density
        screen.set(frame, frame, w - frame, h - frame)
        corner = screen.width() * .13f
        outline.rewind()
        outline.addRoundRect(screen, corner, corner, Path.Direction.CW)
        moving?.cancel()
        aim(place, pose)
    }

    private fun aim(to: Place, into: Pose) {
        when (to) {
            Place.APP -> {
                into.window.set(screen)
                into.shown = 1f
                into.recents = 0f
            }
            Place.HOME -> {
                iconBox(app, into.window)
                into.shown = 0f
                into.recents = 0f
            }
            Place.RECENTS -> {
                cardBox(0, into.window)
                into.shown = 1f
                into.recents = 1f
            }
        }
    }

    private fun cardBox(offset: Int, into: RectF) {
        val wide = screen.width() * CARD
        val high = screen.height() * CARD
        val x = screen.centerX() + offset * (wide + 10 * density)
        val y = screen.top + screen.height() * .46f
        into.set(x - wide / 2, y - high / 2, x + wide / 2, y + high / 2)
    }

    /** Four in a row. The last row is the dock. */
    private fun iconBox(index: Int, into: RectF) {
        val cell = (screen.width() - 16 * density) / 4
        val size = cell * .68f
        val x = screen.left + 8 * density + cell * (index % 4 + .5f)
        val dock = screen.bottom - bottomRoom() - size * .5f - 10 * density
        val y = if (index >= 4) dock else dock - size * 1.75f
        into.set(x - size / 2, y - size / 2, x + size / 2, y + size / 2)
    }

    private fun bottomRoom() = (if (hasButtons) BAR_DP else 13f) * density

    private fun go(to: Place, time: Long = MOVE_MS) {
        val changed = place != to
        place = to
        moving?.cancel()
        if (screen.isEmpty) return
        aim(to, goal)
        if (!isLaidOut || !ValueAnimator.areAnimatorsEnabled()) {
            pose.set(goal)
            invalidate()
        } else {
            from.set(pose)
            moving =
                ValueAnimator.ofFloat(0f, 1f).apply {
                    duration = time
                    interpolator = EASE
                    addUpdateListener {
                        pose.between(from, goal, it.animatedValue as Float)
                        invalidate()
                    }
                    start()
                }
        }
        if (changed) onMoved?.invoke()
    }

    private fun open(index: Int) {
        app = index
        iconBox(index, pose.window)
        pose.shown = 0f
        go(Place.APP)
    }

    /** One of the cards next to the one in the middle comes forward. */
    private fun openNeighbor(offset: Int) {
        cardBox(offset, pose.window)
        app = neighbor(offset)
        go(Place.APP)
    }

    private fun neighbor(offset: Int) = (app + offset + APPS.size) % APPS.size

    private fun done(task: HenshinNavTask) {
        if (haunted) return
        performHapticFeedback(HapticFeedbackConstants.CONFIRM)
        onDone?.invoke(task)
    }

    private fun goHome() {
        go(Place.HOME)
        done(HenshinNavTask.HOME)
    }

    private fun goRecents() {
        go(Place.RECENTS)
        done(HenshinNavTask.RECENTS)
    }

    private fun goBack() {
        // There is nothing behind the home screen.
        if (place == Place.HOME) return
        go(Place.HOME)
        done(HenshinNavTask.BACK)
    }

    // Input, from a finger or from the ghost

    private val pause = Runnable {
        if (touch != Touch.LIFT || paused || downY - lastY < screen.height() * .12f) {
            return@Runnable
        }
        paused = true
        if (!haunted) performHapticFeedback(HapticFeedbackConstants.GESTURE_THRESHOLD_ACTIVATE)
        if (place == Place.HOME) {
            fromHome = true
            go(Place.RECENTS)
        } else if (place == Place.APP) {
            // The others look in from the sides.
            moving =
                ValueAnimator.ofFloat(0f, .7f).apply {
                    duration = MOVE_MS
                    interpolator = EASE
                    addUpdateListener {
                        pose.recents = it.animatedValue as Float
                        invalidate()
                    }
                    start()
                }
        }
        invalidate()
    }

    private fun down(x: Float, y: Float) {
        downX = x
        downY = y
        lastX = x
        lastY = y
        dragged = false
        paused = false
        fromHome = false
        val edge = EDGE_DP * density
        touch =
            when {
                hasButtons && y > screen.bottom - BAR_DP * density -> Touch.BUTTON
                hasButtons -> Touch.TAP
                y > screen.bottom - LIFT_DP * density -> Touch.LIFT
                x < screen.left + edge || x > screen.right - edge -> Touch.EDGE
                else -> Touch.TAP
            }
        when (touch) {
            Touch.BUTTON -> {
                button = ((x - screen.left) / screen.width() * 3).toInt().coerceIn(0, 2)
                if (!haunted) performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
                invalidate()
            }
            Touch.EDGE -> {
                arrowLeft = x < screen.centerX()
                arrowY = y
                arrow = 0f
            }
            else -> Unit
        }
    }

    private fun move(x: Float, y: Float) {
        if (!dragged && hypot(x - downX, y - downY) > slop) {
            dragged = true
            if (touch == Touch.LIFT || touch == Touch.EDGE) moving?.end()
        }
        if (!dragged) return
        val still = hypot(x - lastX, y - lastY) < density * .5f
        lastX = x
        lastY = y
        when (touch) {
            Touch.LIFT -> {
                follow(x, y)
                if (!still && !paused) {
                    handler.removeCallbacks(pause)
                    handler.postDelayed(pause, PAUSE_MS)
                }
            }
            Touch.EDGE -> {
                val inwards = if (arrowLeft) x - downX else downX - x
                val before = arrow
                arrow = (inwards / (BACK_DP * density)).coerceIn(0f, 1.25f)
                if (before < 1f && arrow >= 1f && !haunted) {
                    performHapticFeedback(HapticFeedbackConstants.GESTURE_THRESHOLD_ACTIVATE)
                }
                if (place != Place.HOME) peek()
            }
            else -> Unit
        }
        invalidate()
    }

    /** The window hangs on the finger by its lower edge. */
    private fun follow(x: Float, y: Float) {
        val up = ((downY - y) / screen.height()).coerceIn(0f, 1f)
        if (place == Place.HOME || fromHome) return
        aim(place, goal)
        val base = goal.window
        val scale = (1f - up * .85f).coerceAtLeast(.4f)
        val wide = base.width() * scale
        val high = base.height() * scale
        val middle = base.centerX() + (x - downX) * .6f
        val bottom = base.bottom - up * screen.height() * .62f
        pose.window.set(middle - wide / 2, bottom - high, middle + wide / 2, bottom)
    }

    /** The app makes room for what is behind it. */
    private fun peek() {
        aim(place, goal)
        pose.window.set(goal.window)
        val part = minOf(arrow, 1f)
        pose.window.inset(pose.window.width() * .06f * part, pose.window.height() * .06f * part)
        pose.window.offset((if (arrowLeft) 5f else -5f) * density * part, 0f)
    }

    private fun up(x: Float, y: Float) {
        handler.removeCallbacks(pause)
        val kind = touch
        touch = Touch.NONE
        when {
            kind == Touch.BUTTON -> {
                val inside = y > screen.bottom - (BAR_DP + 24) * density
                if (inside) press(button)
                button = -1
            }
            kind == Touch.LIFT && dragged -> {
                val far = downY - y > screen.height() * .09f
                when {
                    paused -> goRecents()
                    far && place != Place.HOME -> goHome()
                    else -> go(place)
                }
            }
            kind == Touch.EDGE && dragged -> {
                val goes = arrow >= 1f
                arrow = 0f
                if (goes && place != Place.HOME) goBack() else go(place)
            }
            !dragged -> tap(x, y)
        }
        paused = false
        invalidate()
    }

    private fun press(key: Int) {
        when (key) {
            0 -> goBack()
            1 -> goHome()
            else -> if (place == Place.RECENTS) go(Place.APP) else goRecents()
        }
    }

    private fun tap(x: Float, y: Float) {
        when (place) {
            Place.APP -> Unit
            Place.HOME ->
                for (i in APPS.indices) {
                    iconBox(i, box)
                    box.inset(-5 * density, -7 * density)
                    if (box.contains(x, y)) {
                        if (!haunted) performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK)
                        open(i)
                        return
                    }
                }
            Place.RECENTS -> {
                for (offset in -1..1) {
                    cardBox(offset, box)
                    if (!box.contains(x, y)) continue
                    if (offset == 0) go(Place.APP) else openNeighbor(offset)
                    return
                }
                go(Place.HOME)
            }
        }
    }

    private fun release() {
        handler.removeCallbacks(pause)
        touch = Touch.NONE
        dragged = false
        paused = false
        button = -1
        arrow = 0f
    }

    // Somebody tries it

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                if (!screen.contains(event.x, event.y)) return false
                banish()
                down(event.x, event.y)
                // A tap leaves the page free to scroll.
                if (touch != Touch.TAP) parent.requestDisallowInterceptTouchEvent(true)
            }
            MotionEvent.ACTION_MOVE -> move(event.x, event.y)
            MotionEvent.ACTION_UP -> {
                up(event.x, event.y)
                restart(IDLE_MS)
            }
            MotionEvent.ACTION_CANCEL -> {
                release()
                go(place)
                restart(IDLE_MS)
            }
        }
        return true
    }

    // The ghost

    private val haunt = Runnable { showNext() }

    /** Runs while the page is in front. */
    fun start() {
        started = true
        restart(FIRST_MS)
    }

    fun stop() {
        started = false
        banish()
    }

    private fun restart(wait: Long) {
        handler.removeCallbacks(haunt)
        if (started && ValueAnimator.areAnimatorsEnabled()) handler.postDelayed(haunt, wait)
    }

    private fun banish() {
        handler.removeCallbacks(haunt)
        ghosting?.cancel()
        ghosting = null
        ghostShown = 0f
        if (!haunted) return
        haunted = false
        release()
        go(place)
    }

    private fun showNext() {
        val task = next() ?: return
        val x = screen.centerX()
        val low = screen.bottom - 7 * density
        val high = screen.height()
        // Away from an app there has to be one first.
        if (place == Place.HOME) {
            iconBox((app + 1) % APPS.size, box)
            play(box.centerX(), box.centerY(), box.centerX(), box.centerY(), 260, 0)
            return
        }
        if (hasButtons) {
            val key =
                when (task) {
                    HenshinNavTask.BACK -> 0
                    HenshinNavTask.HOME -> 1
                    HenshinNavTask.RECENTS -> 2
                }
            val at = screen.left + screen.width() * (.5f + (key - 1) * KEY_SPREAD)
            val y = screen.bottom - BAR_DP * density / 2
            play(at, y, at, y, 260, 0)
            return
        }
        when (task) {
            HenshinNavTask.HOME -> play(x, low, x, low - high * .46f, 420, 0)
            HenshinNavTask.RECENTS ->
                if (place == Place.RECENTS) play(x, low, x, low - high * .46f, 420, 0)
                else play(x, low, x + 4 * density, low - high * .36f, 620, 820)
            HenshinNavTask.BACK -> {
                val y = screen.top + high * .52f
                play(
                    screen.left + 4 * density,
                    y,
                    screen.left + 76 * density,
                    y - density,
                    460,
                    260,
                )
            }
        }
    }

    /** One touch of the ghost, with [hold] at its end. */
    private fun play(x: Float, y: Float, toX: Float, toY: Float, time: Long, hold: Long) {
        val total = (APPEAR_MS + time + hold + VANISH_MS).toFloat()
        var pressed = false
        var lifted = false
        haunted = true
        ghosting =
            ValueAnimator.ofFloat(0f, total).apply {
                duration = total.toLong()
                interpolator = null
                addUpdateListener {
                    val now = it.animatedValue as Float - APPEAR_MS
                    val part = (now / time).coerceIn(0f, 1f)
                    val eased = part * part * (3 - 2 * part)
                    ghostX = x + (toX - x) * eased
                    ghostY = y + (toY - y) * eased
                    ghostShown =
                        when {
                            now < 0 -> 1f + now / APPEAR_MS
                            now < time + hold -> 1f
                            else -> 1f - (now - time - hold) / VANISH_MS
                        }
                    if (now >= 0 && !pressed) {
                        pressed = true
                        down(x, y)
                    }
                    if (pressed && !lifted) move(ghostX, ghostY)
                    if (now >= time + hold && !lifted) {
                        lifted = true
                        up(ghostX, ghostY)
                        haunted = false
                        restart(AGAIN_MS)
                    }
                    invalidate()
                }
                start()
            }
    }

    override fun onDetachedFromWindow() {
        stop()
        moving?.cancel()
        super.onDetachedFromWindow()
    }

    // Drawing

    override fun onDraw(canvas: Canvas) {
        if (screen.isEmpty) return
        val frame = FRAME_DP * density
        paint.style = Paint.Style.FILL
        paint.color = 0xFF05070B.toInt()
        box.set(0f, 0f, width.toFloat(), height.toFloat())
        canvas.drawRoundRect(box, corner + frame, corner + frame, paint)
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = 1.2f * density
        paint.color = ColorUtils.blendARGB(0xFF5C6A86.toInt(), 0xFFA9B6CC.toInt(), palette.day)
        box.inset(paint.strokeWidth / 2, paint.strokeWidth / 2)
        canvas.drawRoundRect(box, corner + frame, corner + frame, paint)

        canvas.save()
        canvas.clipPath(outline)
        drawHome(canvas)
        if (pose.recents > 0f) {
            paint.style = Paint.Style.FILL
            paint.color = Color.BLACK
            paint.alpha = (110 * pose.recents).toInt()
            canvas.drawRect(screen, paint)
            drawNeighbors(canvas)
        }
        drawWindow(canvas)
        drawNavigation(canvas)
        if (arrow > 0f) drawArrow(canvas)
        if (ghostShown > 0f) drawGhost(canvas)
        canvas.restore()
    }

    private fun drawHome(canvas: Canvas) {
        paint.style = Paint.Style.FILL
        val picture = wallpaper
        if (picture == null) {
            paint.color = 0xFF0B1530.toInt()
            canvas.drawRect(screen, paint)
        } else {
            canvas.drawBitmap(picture, null, screen, null)
        }
        // The home screen steps back while an app is open.
        val away = (if (place == Place.HOME) pose.shown else maxOf(pose.recents, covered()))
        val alpha = (1f - away).coerceIn(0f, 1f)
        if (alpha <= 0f) return
        canvas.save()
        val scale = 1f - .06f * away
        canvas.scale(scale, scale, screen.centerX(), screen.centerY())
        clock.textSize = screen.width() * .21f
        clock.color = Color.WHITE
        clock.alpha = (255 * alpha).toInt()
        clock.setShadowLayer(4 * density, 0f, density, 0x66000000)
        canvas.drawText(
            DateFormat.getTimeFormat(context).format(Date()).substringBefore(' '),
            screen.centerX(),
            screen.top + screen.height() * .2f,
            clock,
        )
        iconBox(4, box)
        val top = box.top - 6 * density
        val bottom = box.bottom + 6 * density
        box.set(screen.left + 5 * density, top, screen.right - 5 * density, bottom)
        paint.color = Color.WHITE
        paint.alpha = (46 * alpha).toInt()
        val round = box.height() * .36f
        canvas.drawRoundRect(box, round, round, paint)
        for (i in APPS.indices) {
            // The icon of the open app is where its window is.
            if (i == app && pose.shown > 0f) continue
            iconBox(i, box)
            drawIcon(canvas, i, box, alpha)
        }
        canvas.restore()
    }

    /** How much of the screen the window takes. */
    private fun covered() = ((pose.window.width() / screen.width() - .6f) / .4f).coerceIn(0f, 1f)

    private fun drawIcon(canvas: Canvas, index: Int, at: RectF, alpha: Float) {
        val size = at.width()
        val round = size * .3f
        paint.style = Paint.Style.FILL
        paint.color = APPS[index]
        paint.alpha = (255 * alpha).toInt()
        canvas.drawRoundRect(at, round, round, paint)
        paint.color = Color.WHITE
        paint.alpha = (240 * alpha).toInt()
        paint.strokeWidth = size * .085f
        paint.strokeCap = Paint.Cap.ROUND
        val x = at.centerX()
        val y = at.centerY()
        val r = size * .22f
        when (index % 4) {
            0 -> {
                paint.style = Paint.Style.STROKE
                canvas.drawCircle(x, y, r, paint)
            }
            1 -> {
                canvas.drawLine(x - r, y - r * .7f, x + r, y - r * .7f, paint)
                canvas.drawLine(x - r, y, x + r, y, paint)
                canvas.drawLine(x - r, y + r * .7f, x + r * .2f, y + r * .7f, paint)
            }
            2 -> {
                cut.rewind()
                cut.moveTo(x - r * .65f, y - r)
                cut.lineTo(x + r, y)
                cut.lineTo(x - r * .65f, y + r)
                cut.close()
                canvas.drawPath(cut, paint)
            }
            else ->
                for (i in 0..3) {
                    canvas.drawCircle(
                        x + (if (i % 2 == 0) -r else r) * .55f,
                        y + (if (i < 2) -r else r) * .55f,
                        r * .36f,
                        paint,
                    )
                }
        }
        paint.style = Paint.Style.FILL
    }

    private fun drawNeighbors(canvas: Canvas) {
        for (offset in intArrayOf(-1, 1)) {
            cardBox(offset, box)
            // They slide in from the sides.
            box.offset(offset * (1f - pose.recents) * screen.width() * .5f, 0f)
            drawApp(canvas, neighbor(offset), box, pose.recents)
        }
    }

    private fun drawWindow(canvas: Canvas) {
        if (pose.shown <= 0f) return
        if (pose.shown < 1f) drawIcon(canvas, app, pose.window, 1f)
        drawApp(canvas, app, pose.window, pose.shown)
    }

    private fun drawApp(canvas: Canvas, index: Int, at: RectF, alpha: Float) {
        if (alpha <= 0f || !at.intersects(screen.left, screen.top, screen.right, screen.bottom)) {
            return
        }
        val wide = screen.width()
        val scale = at.width() / wide
        val round = if (at == screen) corner else corner * (.55f + .45f * scale)
        cut.rewind()
        cut.addRoundRect(at, round, round, Path.Direction.CW)
        canvas.save()
        canvas.clipPath(cut)
        if (alpha < 1f) canvas.saveLayerAlpha(at, (255 * alpha).toInt())
        canvas.translate(at.left, at.top)
        canvas.scale(scale, scale)
        val high = at.height() / scale
        val color = APPS[index]
        val ground = ColorUtils.blendARGB(0xFF10141D.toInt(), 0xFFF4F7FC.toInt(), palette.day)
        val card = ColorUtils.blendARGB(0xFF1C222E.toInt(), 0xFFFFFFFF.toInt(), palette.day)
        val line = ColorUtils.blendARGB(0xFF3A4356.toInt(), 0xFFD5DDEA.toInt(), palette.day)
        paint.style = Paint.Style.FILL
        paint.color = ground
        canvas.drawRect(0f, 0f, wide, high, paint)
        val pad = 13 * density
        // A title, a picture and some entries, as most apps have them.
        bar(canvas, pad, 25 * density, wide * .46f, 9f, color)
        paint.color = color
        box2.set(pad, 44 * density, wide - pad, 44 * density + wide * .42f)
        canvas.drawRoundRect(box2, 12 * density, 12 * density, paint)
        paint.color = Color.WHITE
        paint.alpha = 70
        canvas.drawCircle(box2.right - 26 * density, box2.top + 24 * density, 13 * density, paint)
        paint.alpha = 40
        canvas.drawCircle(box2.left + 30 * density, box2.bottom, 26 * density, paint)
        var y = box2.bottom + 10 * density
        while (y < high) {
            paint.color = card
            box2.set(pad, y, wide - pad, y + 36 * density)
            canvas.drawRoundRect(box2, 11 * density, 11 * density, paint)
            paint.color = ColorUtils.setAlphaComponent(color, 150)
            canvas.drawCircle(pad + 18 * density, box2.centerY(), 8 * density, paint)
            bar(canvas, pad + 34 * density, box2.centerY() - 8 * density, wide * .4f, 5f, line)
            bar(canvas, pad + 34 * density, box2.centerY() + 3 * density, wide * .26f, 5f, line)
            y += 43 * density
        }
        if (alpha < 1f) canvas.restore()
        canvas.restore()
    }

    private val box2 = RectF()

    private fun bar(canvas: Canvas, x: Float, y: Float, wide: Float, high: Float, color: Int) {
        paint.color = color
        val r = high * density / 2
        canvas.drawRoundRect(x, y, x + wide, y + 2 * r, r, r, paint)
    }

    /** The line at the bottom or the three keys. They stand out from whatever is behind them. */
    private fun drawNavigation(canvas: Canvas) {
        val overApp = place != Place.HOME && pose.recents < .5f && covered() > .8f
        val ink = if (overApp && palette.day > .5f) 0xFF1B2333.toInt() else Color.WHITE
        paint.color = ink
        if (!hasButtons) {
            if (!hasHint) return
            paint.style = Paint.Style.FILL
            paint.alpha = 215
            val half = screen.width() * .17f
            val y = screen.bottom - 6 * density
            val r = 1.6f * density
            canvas.drawRoundRect(
                screen.centerX() - half,
                y - r,
                screen.centerX() + half,
                y + r,
                r,
                r,
                paint,
            )
            return
        }
        val y = screen.bottom - BAR_DP * density / 2
        for (key in 0..2) {
            val x = screen.left + screen.width() * (.5f + (key - 1) * KEY_SPREAD)
            if (key == button) {
                paint.style = Paint.Style.FILL
                paint.alpha = 60
                canvas.drawCircle(x, y, 15 * density, paint)
            }
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = 1.8f * density
            paint.strokeJoin = Paint.Join.ROUND
            paint.alpha = 235
            val r = 5.5f * density
            when (key) {
                0 -> {
                    cut.rewind()
                    cut.moveTo(x + r * .75f, y - r)
                    cut.lineTo(x - r * .95f, y)
                    cut.lineTo(x + r * .75f, y + r)
                    cut.close()
                    canvas.drawPath(cut, paint)
                }
                1 -> canvas.drawCircle(x, y, r, paint)
                else -> canvas.drawRoundRect(x - r, y - r, x + r, y + r, density, density, paint)
            }
        }
    }

    private fun drawArrow(canvas: Canvas) {
        val part = minOf(arrow, 1f)
        val r = 13 * density * (.6f + .4f * part)
        val away = 22 * density * part - r * (1 - part)
        val x = if (arrowLeft) screen.left + away else screen.right - away
        paint.style = Paint.Style.FILL
        paint.color = if (arrow >= 1f) BLUE else 0xE62B3554.toInt()
        canvas.drawCircle(x, arrowY, r, paint)
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = 2f * density
        paint.strokeCap = Paint.Cap.ROUND
        paint.color = Color.WHITE
        val wing = r * .38f
        canvas.drawLine(x + wing * .5f, arrowY - wing, x - wing * .5f, arrowY, paint)
        canvas.drawLine(x - wing * .5f, arrowY, x + wing * .5f, arrowY + wing, paint)
    }

    private fun drawGhost(canvas: Canvas) {
        val r = 13 * density * (1.5f - .5f * ghostShown)
        paint.style = Paint.Style.FILL
        paint.color = BLUE
        paint.alpha = (90 * ghostShown).toInt()
        canvas.drawCircle(ghostX, ghostY, r * 1.5f, paint)
        paint.color = Color.WHITE
        paint.alpha = (215 * ghostShown).toInt()
        canvas.drawCircle(ghostX, ghostY, r, paint)
        if (!paused) return
        // It waits, and the ring says so.
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = 2 * density
        paint.alpha = (230 * ghostShown).toInt()
        canvas.drawCircle(ghostX, ghostY, r * 1.85f, paint)
    }

    private companion object {
        const val FRAME_DP = 5f
        const val BAR_DP = 32f
        const val LIFT_DP = 38f
        const val EDGE_DP = 30f
        const val BACK_DP = 40f
        const val CARD = .62f
        const val KEY_SPREAD = .29f
        const val MOVE_MS = 380L
        const val PAUSE_MS = 170L
        const val FIRST_MS = 1300L
        const val AGAIN_MS = 1500L
        const val IDLE_MS = 6000L
        const val APPEAR_MS = 240L
        const val VANISH_MS = 260L
        const val BLUE = 0xFF2F86F6.toInt()
        val EASE = PathInterpolator(.2f, .9f, .25f, 1f)

        val APPS =
            intArrayOf(
                0xFFE0703C.toInt(),
                0xFF2F86F6.toInt(),
                0xFFC24B8A.toInt(),
                0xFF6A5AE0.toInt(),
                0xFF1E9E8A.toInt(),
                0xFF3C6FD8.toInt(),
                0xFFD8933A.toInt(),
                0xFF4A5670.toInt(),
            )
    }
}

/** What has been tried already. */
internal class HenshinNavTicksView(context: Context, attrs: AttributeSet? = null) :
    LinearLayout(context, attrs) {
    private val density = resources.displayMetrics.density
    private val checks = HenshinNavTask.entries.map { HenshinCheck(context) }
    private val names = HenshinNavTask.entries.map { TextView(context) }

    init {
        orientation = HORIZONTAL
        gravity = Gravity.CENTER
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
        checks.zip(names).forEachIndexed { index, (check, name) ->
            val size = (18 * density).toInt()
            addView(
                check,
                LayoutParams(size, size).apply {
                    marginStart = if (index == 0) 0 else (18 * density).toInt()
                },
            )
            name.maxLines = 1
            name.ellipsize = TextUtils.TruncateAt.END
            addView(
                name,
                LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT).apply {
                    marginStart = (6 * density).toInt()
                },
            )
        }
        resize()
    }

    fun set(labels: List<CharSequence>) =
        names.zip(labels).forEach { (view, text) -> view.text = text }

    fun set(done: Set<HenshinNavTask>) =
        HenshinNavTask.entries.forEach { checks[it.ordinal].set(it in done, isLaidOut) }

    fun resize() = names.forEach { it.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f) }

    internal fun paint(colors: HenshinPalette) {
        checks.forEach { it.paint(colors) }
        names.forEach { it.setTextColor(colors.inkSoft) }
    }
}
