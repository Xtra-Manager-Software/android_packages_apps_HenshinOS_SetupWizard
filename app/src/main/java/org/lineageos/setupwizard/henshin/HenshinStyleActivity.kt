/*
 * SPDX-FileCopyrightText: 2026 Gustyx-Power
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lineageos.setupwizard.henshin

import android.app.WallpaperManager
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Picture
import android.graphics.drawable.Drawable
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.util.TypedValue
import android.view.HapticFeedbackConstants
import android.view.View
import android.view.ViewGroup
import android.widget.RadioGroup
import android.widget.SeekBar
import android.widget.TextView
import androidx.core.view.doOnLayout
import java.text.NumberFormat
import java.util.concurrent.Executors
import org.lineageos.setupwizard.R

/**
 * The wallpaper, and how clear the glass in Settings is. The pane shows both at once: it bends the
 * wallpaper while it is moved.
 */
class HenshinStyleActivity : HenshinPageActivity() {
    private val stage by lazy { requireViewById<HenshinStageLayout>(R.id.henshin_stage) }
    private val skyName by lazy { requireViewById<TextView>(R.id.henshin_sky_name) }
    private val paneName by lazy { requireViewById<TextView>(R.id.henshin_pane_name) }
    private val paneNote by lazy { requireViewById<TextView>(R.id.henshin_pane_note) }
    private val paneMark by lazy { requireViewById<HenshinMarkView>(R.id.henshin_pane_mark) }
    private val planets by lazy { requireViewById<RadioGroup>(R.id.henshin_planets) }
    private val slider by lazy { requireViewById<HenshinSlider>(R.id.henshin_glass) }
    private val percent by lazy { requireViewById<TextView>(R.id.henshin_glass_value) }
    private val painter = Executors.newSingleThreadExecutor()
    private val handler = Handler(Looper.getMainLooper())
    private val display by lazy { HenshinWallpaper.displaySize(this) }

    /** A choice of the page. Without a [style] it is the wallpaper that is there already. */
    private class Sky(val style: HenshinWallpaper?, val name: Int, val light: Float)

    private lateinit var skies: List<Sky>
    private var chosen = 0

    override val titleResId = R.string.henshin_style_title
    override val summaryResId = R.string.henshin_style_summary
    override val contentResId = R.layout.henshin_style
    override val step = .84f

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        roundScene(R.id.henshin_stage_frame)
        skyName.useWideFont(weight = 600, width = 116)
        skyName.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
        paneName.useWideFont(weight = 600, width = 108)
        intensity = readGlass(applicationContext)

        val card = requireViewById<View>(R.id.henshin_glass_card)
        card(card)
        ink(requireViewById(R.id.henshin_glass_label), 16f)
        accent(percent, 15f)
        soft(requireViewById(R.id.henshin_glass_clear), 13.5f)
        soft(requireViewById(R.id.henshin_glass_solid), 13.5f)

        skies = offer()
        addPlanets()
        slider.max = 100
        slider.progress = intensity
        slider.setOnSeekBarChangeListener(
            object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(bar: SeekBar, value: Int, fromUser: Boolean) {
                    intensity = value
                    showIntensity()
                    // The middle is what Settings starts with.
                    if (fromUser && value == 50) {
                        bar.performHapticFeedback(HapticFeedbackConstants.SEGMENT_TICK)
                    }
                }

                override fun onStartTrackingTouch(bar: SeekBar) = Unit

                override fun onStopTrackingTouch(bar: SeekBar) = Unit
            }
        )
        sizePane()
        showIntensity()
        chosen = skies.indexOfFirst { it.style == style }.coerceAtLeast(0)
        planets.check(planets.getChildAt(chosen).id)
        planets.setOnCheckedChangeListener { group, id ->
            val index = group.indexOfChild(group.findViewById(id))
            if (index < 0 || index == chosen) return@setOnCheckedChangeListener
            group.performHapticFeedback(HapticFeedbackConstants.SEGMENT_TICK)
            chosen = index
            style = skies[index].style
            showSky(animate = true)
        }
        stage.doOnLayout { showSky(animate = false) }
    }

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        painter.shutdownNow()
        super.onDestroy()
    }

    private fun offer(): List<Sky> {
        val own =
            if (!HenshinWallpaper.isChosen(this)) emptyList()
            else listOf(Sky(null, R.string.henshin_wallpaper_current, lightOfWallpaper()))
        // Whoever brought a wallpaper along keeps it, unless they choose another one here.
        if (own.isEmpty() && style == null) style = HenshinWallpaper.HORIZON
        return own + HenshinWallpaper.entries.map { Sky(it, it.title, it.light) }
    }

    private fun lightOfWallpaper(): Float =
        runCatching {
                WallpaperManager.getInstance(this)
                    .getWallpaperColors(WallpaperManager.FLAG_SYSTEM)
                    ?.primaryColor
                    ?.luminance()
            }
            .getOrNull() ?: .2f

    private fun addPlanets() {
        skies.forEach { sky ->
            val planet =
                HenshinPlanetButton(this).apply {
                    id = View.generateViewId()
                    contentDescription = getString(sky.name)
                }
            planets.addView(
                planet,
                RadioGroup.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f),
            )
            paint({ picture(sky, planet.ballSize, planet.ballSize, PLANET_SHARE) }, planet::show)
        }
    }

    private fun showSky(animate: Boolean) {
        val index = chosen
        val sky = skies[index]
        val width = stage.width
        val height = stage.height
        val planet = planets.getChildAt(index)
        val x = (planet.left + planet.width / 2f) / planets.width.coerceAtLeast(1)
        paint({ picture(sky, width, height, 1f) }) {
            if (index != chosen) return@paint
            stage.show(it, x, animate)
            skyName.text = getString(sky.name)
            colorStage()
        }
    }

    private fun picture(sky: Sky, width: Int, height: Int, share: Float): Bitmap =
        sky.style?.detail(display, width, height, share) ?: ownPicture(this, width, height)

    /** Shaders that fill a card take a few frames, so that happens next to the page. */
    private fun paint(make: () -> Bitmap, use: (Bitmap) -> Unit) {
        painter.execute {
            val made =
                runCatching(make)
                    .onFailure { Log.e(TAG, "Could not draw a wallpaper", it) }
                    .getOrNull() ?: return@execute
            handler.post { use(made) }
        }
    }

    private fun showIntensity() {
        val text = NumberFormat.getPercentInstance().format(intensity / 100.0)
        percent.text = text
        paneNote.text = getString(R.string.henshin_pane_note, text)
        slider.stateDescription = text
        stage.intensity = intensity
        colorStage()
    }

    private fun colorStage() {
        val light = skies[chosen].light
        val pane = if (stage.isPaneBright(light)) INK else Color.WHITE
        paneName.setTextColor(pane)
        paneNote.setTextColor(pane)
        paneNote.alpha = .72f
        paneMark.day = if (pane == INK) 1f else 0f
        skyName.setTextColor(if (light > .4f) INK else Color.WHITE)
    }

    private fun sizePane() {
        paneName.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
        paneNote.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
        skyName.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
    }

    override fun onConfigured() {
        super.onConfigured()
        sizePane()
    }

    override fun onPaint(colors: HenshinPalette) {
        stage.day = colors.day
        slider.paint(colors)
        for (i in 0 until planets.childCount) {
            (planets.getChildAt(i) as? HenshinPlanetButton)?.paint(colors)
        }
        if (::skies.isInitialized) colorStage()
    }

    override fun onNextPressed() {
        if (!HenshinPreview.isActive(this)) save(applicationContext)
        super.onNextPressed()
    }

    internal companion object {
        private const val TAG = "HenshinStyle"
        private const val PLANET_SHARE = .72f
        private const val INK = 0xFF0B1220.toInt()

        /** The same preference Settings keeps, see IosGlassIntensity there. */
        private const val SETTINGS_PACKAGE = "com.android.settings"
        private const val GLASS_PREFS = "ios_appearance"
        private const val GLASS = "glass_intensity"

        /** Both outlive the page, for somebody who comes back to it. */
        private var style: HenshinWallpaper? = null
        private var intensity = 50

        private val saver = Executors.newSingleThreadExecutor()

        private fun settingsGlass(context: Context) =
            context
                .createPackageContext(SETTINGS_PACKAGE, Context.CONTEXT_IGNORE_SECURITY)
                .createDeviceProtectedStorageContext()
                .getSharedPreferences(GLASS_PREFS, Context.MODE_PRIVATE)

        private fun readGlass(context: Context): Int =
            runCatching { settingsGlass(context).getInt(GLASS, 50) }
                .onFailure { Log.w(TAG, "Could not read the glass of Settings", it) }
                .getOrDefault(50)
                .coerceIn(0, 100)

        private fun saveGlass(context: Context, value: Int) {
            runCatching {
                    settingsGlass(context).edit().putInt(GLASS, value.coerceIn(0, 100)).commit()
                }
                .onFailure { Log.e(TAG, "Could not save the glass of Settings", it) }
        }

        private fun save(context: Context) {
            val picture = style
            val glass = intensity
            saver.execute {
                saveGlass(context, glass)
                picture?.apply(context)
            }
        }

        /** The wallpaper there will be, for the pages that follow. Not on the main thread. */
        fun chosenPicture(context: Context, width: Int, height: Int): Bitmap =
            (style ?: HenshinWallpaper.HORIZON.takeIf { !HenshinWallpaper.isChosen(context) })
                ?.detail(HenshinWallpaper.displaySize(context), width, height, 1f)
                ?: ownPicture(context, width, height)

        /** The wallpaper that is there, cut like the others. */
        private fun ownPicture(context: Context, width: Int, height: Int): Bitmap {
            val picture = Picture()
            val canvas = picture.beginRecording(width, height)
            canvas.drawColor(Color.BLACK)
            WallpaperManager.getInstance(context).drawable?.let { cover(it, canvas, width, height) }
            picture.endRecording()
            return Bitmap.createBitmap(picture, width, height, Bitmap.Config.HARDWARE)
        }

        private fun cover(image: Drawable, canvas: Canvas, width: Int, height: Int) {
            val wide = image.intrinsicWidth.coerceAtLeast(1)
            val high = image.intrinsicHeight.coerceAtLeast(1)
            val scale = maxOf(width / wide.toFloat(), height / high.toFloat())
            val halfWidth = (wide * scale / 2).toInt()
            val halfHeight = (high * scale / 2).toInt()
            image.setBounds(
                width / 2 - halfWidth,
                height / 2 - halfHeight,
                width / 2 + halfWidth,
                height / 2 + halfHeight,
            )
            image.draw(canvas)
        }

        /** What somebody gets who does not want to choose: our sky, unless there is another one. */
        fun saveSuggested(context: Context) {
            saver.execute {
                saveGlass(context, 50)
                if (!HenshinWallpaper.isChosen(context)) HenshinWallpaper.HORIZON.apply(context)
            }
        }
    }
}
