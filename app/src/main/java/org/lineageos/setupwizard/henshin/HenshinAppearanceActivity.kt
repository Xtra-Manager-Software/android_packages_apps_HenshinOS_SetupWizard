/*
 * SPDX-FileCopyrightText: 2026 Gustyx-Power
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lineageos.setupwizard.henshin

import android.animation.ValueAnimator
import android.app.UiModeManager
import android.graphics.Outline
import android.graphics.Rect
import android.os.Bundle
import android.provider.Settings
import android.util.TypedValue
import android.view.HapticFeedbackConstants
import android.view.View
import android.view.ViewOutlineProvider
import android.widget.RadioGroup
import android.widget.SeekBar
import android.widget.TextView
import androidx.core.view.doOnNextLayout
import java.text.NumberFormat
import kotlin.math.abs
import lineageos.providers.LineageSettings
import org.lineageos.setupwizard.R

/**
 * Dark or light, and the size of the text. The light on the orbit is dragged from the moon to the
 * sun, and the whole page turns with it. The text below grows while the slider moves.
 */
class HenshinAppearanceActivity : HenshinPageActivity() {
    private val modes by lazy { getSystemService(UiModeManager::class.java) }
    private val orbit by lazy { requireViewById<HenshinOrbitView>(R.id.henshin_orbit) }
    private val scene by lazy { requireViewById<HenshinSkyView>(R.id.henshin_scene) }
    private val choices by lazy { requireViewById<RadioGroup>(R.id.henshin_modes) }
    private val slider by lazy { requireViewById<HenshinSlider>(R.id.henshin_size) }
    private val sampleTitle by lazy { requireViewById<TextView>(R.id.henshin_sample_title) }
    private val sampleText by lazy { requireViewById<TextView>(R.id.henshin_sample_text) }
    private val percent by lazy { requireViewById<TextView>(R.id.henshin_size_value) }

    private var black = false
    private var blackness = 0f
    private var darkening: ValueAnimator? = null
    /** The choice changes the buttons and the buttons make a choice. */
    private var syncing = false

    override val titleResId = R.string.henshin_appearance_title
    override val summaryResId = R.string.henshin_appearance_summary
    override val contentResId = R.layout.henshin_appearance
    override val step = .78f

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        listOf(R.id.henshin_mode_black, R.id.henshin_mode_dark, R.id.henshin_mode_light).forEach {
            requireViewById<HenshinChoice>(it).setTextSize(TypedValue.COMPLEX_UNIT_SP, CHOICE_SP)
        }
        black =
            LineageSettings.Secure.getInt(
                contentResolver,
                LineageSettings.Secure.BERRY_BLACK_THEME,
                0,
            ) != 0
        blackness = if (black) 1f else 0f
        roundScene()

        orbit.onMove = { day ->
            paint(day)
            scene.focus = orbit.lightX
        }
        orbit.onChoose = { day -> choose(day, black) }
        choices.setOnCheckedChangeListener { _, id ->
            if (syncing) return@setOnCheckedChangeListener
            val day = id == R.id.henshin_mode_light
            orbit.set(day, animate = true)
            choose(day, if (day) black else id == R.id.henshin_mode_black)
        }
        val day = !HenshinPalette.isNight(this)
        orbit.set(day, animate = false)
        check(day)

        val size = requireViewById<View>(R.id.henshin_size_card)
        card(size)
        ink(requireViewById(R.id.henshin_size_label), 16f)
        accent(percent, 15f)
        ink(sampleTitle, SAMPLE_TITLE_SP)
        soft(sampleText, SAMPLE_TEXT_SP)
        soft(requireViewById(R.id.henshin_size_small), 14f)
        soft(requireViewById(R.id.henshin_size_large), 14f)
        fixSize(requireViewById(R.id.henshin_size_small), 14f)
        fixSize(requireViewById(R.id.henshin_size_large), 24f)
        slider.max = SIZES.size - 1
        slider.progress = nearest(resources.configuration.fontScale)
        slider.setOnSeekBarChangeListener(
            object : SeekBar.OnSeekBarChangeListener {
                private var touching = false

                override fun onProgressChanged(bar: SeekBar, value: Int, fromUser: Boolean) {
                    if (!fromUser) return
                    bar.performHapticFeedback(HapticFeedbackConstants.SEGMENT_TICK)
                    sample(SIZES[value])
                    // Keys and TalkBack have no end of a touch.
                    if (!touching) save(SIZES[value])
                }

                override fun onStartTrackingTouch(bar: SeekBar) {
                    touching = true
                }

                override fun onStopTrackingTouch(bar: SeekBar) {
                    touching = false
                    save(SIZES[bar.progress])
                }
            }
        )
        sample(SIZES[slider.progress])
    }

    private fun roundScene() {
        val radius = CARD_RADIUS_DP * resources.displayMetrics.density
        val frame = requireViewById<View>(R.id.henshin_scene_frame)
        frame.outlineProvider =
            object : ViewOutlineProvider() {
                override fun getOutline(view: View, outline: Outline) =
                    outline.setRoundRect(0, 0, view.width, view.height, radius)
            }
        frame.clipToOutline = true
        scene.horizon = .86f
        scene.radius = 1.15f
    }

    private fun check(day: Boolean) {
        syncing = true
        choices.check(
            when {
                day -> R.id.henshin_mode_light
                black -> R.id.henshin_mode_black
                else -> R.id.henshin_mode_dark
            }
        )
        syncing = false
    }

    private fun choose(day: Boolean, pureBlack: Boolean) {
        if (pureBlack != black) {
            black = pureBlack
            LineageSettings.Secure.putInt(
                contentResolver,
                LineageSettings.Secure.BERRY_BLACK_THEME,
                if (black) 1 else 0,
            )
            darken()
        }
        check(day)
        if (day == HenshinPalette.isNight(this)) modes.setNightModeActivated(!day)
    }

    /** Pure black puts out the stars and most of the light. */
    private fun darken() {
        val target = if (black) 1f else 0f
        darkening?.cancel()
        if (!ValueAnimator.areAnimatorsEnabled()) {
            blackness = target
            onPaint(palette)
            return
        }
        darkening =
            ValueAnimator.ofFloat(blackness, target).apply {
                duration = 420
                addUpdateListener {
                    blackness = it.animatedValue as Float
                    onPaint(palette)
                }
                start()
            }
    }

    override fun onPaint(colors: HenshinPalette) {
        scene.day = colors.day
        val dim = blackness * (1f - colors.day)
        scene.stars = 1f - dim
        scene.glow = 1f - .72f * dim
        for (i in 0 until choices.childCount) {
            (choices.getChildAt(i) as? HenshinChoice)?.paint(colors)
        }
        slider.paint(colors)
    }

    override fun onConfigured() {
        val day = !HenshinPalette.isNight(this)
        // The change often is our own, and the light is still on its way.
        if (choices.checkedRadioButtonId == R.id.henshin_mode_light != day) {
            check(day)
            orbit.set(day, animate = true)
        }
        for (i in 0 until choices.childCount) {
            (choices.getChildAt(i) as? HenshinChoice)?.setTextSize(
                TypedValue.COMPLEX_UNIT_SP,
                CHOICE_SP,
            )
        }
        fixSize(requireViewById(R.id.henshin_size_small), 14f)
        fixSize(requireViewById(R.id.henshin_size_large), 24f)
        sample(SIZES[slider.progress])
        // Larger texts above push the slider away from the finger that moved it.
        slider.doOnNextLayout { slider.post { showSize() } }
    }

    private fun showSize() {
        val card = requireViewById<View>(R.id.henshin_size_card)
        card.requestRectangleOnScreen(Rect(0, card.height - slider.height * 2, 1, card.height))
    }

    override fun onStart() {
        super.onStart()
        paint(orbit.position.coerceIn(0f, 1f))
    }

    /** The two letters at the ends of the slider are a scale, not a text. */
    private fun fixSize(view: TextView, dp: Float) =
        view.setTextSize(TypedValue.COMPLEX_UNIT_DIP, dp)

    private fun sample(scale: Float) {
        // With the metrics of that size, since large texts grow less than small ones.
        val metrics =
            createConfigurationContext(
                    android.content.res.Configuration(resources.configuration).apply {
                        fontScale = scale
                    }
                )
                .resources
                .displayMetrics
        fun TextView.size(sp: Float) =
            setTextSize(
                TypedValue.COMPLEX_UNIT_PX,
                TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, sp, metrics),
            )
        sampleTitle.size(SAMPLE_TITLE_SP)
        sampleText.size(SAMPLE_TEXT_SP)
        val text = NumberFormat.getPercentInstance().format(scale.toDouble())
        percent.text = text
        slider.stateDescription = text
    }

    private fun save(scale: Float) {
        if (abs(resources.configuration.fontScale - scale) < .001f) return
        Settings.System.putFloat(contentResolver, Settings.System.FONT_SCALE, scale)
    }

    private fun nearest(scale: Float) = SIZES.indices.minBy { abs(SIZES[it] - scale) }

    private companion object {
        /** The steps of the text size page in Settings. */
        val SIZES = floatArrayOf(.85f, 1f, 1.15f, 1.3f, 1.5f, 1.8f, 2f)
        const val SAMPLE_TITLE_SP = 16f
        const val SAMPLE_TEXT_SP = 14.5f
        const val CHOICE_SP = 14.5f
    }
}
