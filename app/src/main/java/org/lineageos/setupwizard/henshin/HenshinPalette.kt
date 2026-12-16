/*
 * SPDX-FileCopyrightText: 2026 Gustyx-Power
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lineageos.setupwizard.henshin

import android.content.Context
import android.content.res.Configuration
import android.graphics.Typeface
import android.widget.TextView
import androidx.core.graphics.ColorUtils
import kotlin.math.abs

/**
 * The colors of a page between night (0) and day (1). Pages draw with this instead of theme
 * attributes, because the appearance page moves through everything in between while the finger is
 * still down.
 *
 * The ground goes through a dusky blue. Everything on it is light on the one side of [TURN] and
 * dark on the other, where the ground is as far from white as from black. [turn] is between the two
 * only for a moment, see [HenshinPageActivity.paint].
 */
internal class HenshinPalette(val day: Float, private val turn: Float = side(day)) {
    val ground = through(NIGHT, 0xFF2B3554.toInt(), NOON)
    val card = through(0xFF11141B.toInt(), 0xFF364263.toInt(), 0xFFFFFFFF.toInt())
    val ink = flip(0xFFF2F4F8.toInt(), 0xFF0B1220.toInt())
    val inkSoft =
        ColorUtils.blendARGB(
            flip(0xFF9AA3B5.toInt(), 0xFF566076.toInt()),
            ink,
            // The soft ink needs more strength over the middle tones.
            (1f - abs(day * 2f - 1f)) * .75f,
        )
    val line = flip(0x24FFFFFF, 0x1A0B1220)
    val accent = flip(0xFF5AA5FF.toInt(), 0xFF1763CF.toInt())
    val accentSoft = flip(0x332F86F6, 0x1F2F86F6)
    val track = through(0xFF2A2F3B.toInt(), 0xFF56638A.toInt(), 0xFFDCE3EF.toInt())
    val tick = flip(0xFF6B7488.toInt(), 0xFF9AA5BA.toInt())

    /** The side of the light, for the icons of the status bar. */
    val isBright = turn > .5f

    private fun flip(night: Int, noon: Int) = ColorUtils.blendARGB(night, noon, turn)

    private fun through(night: Int, dusk: Int, noon: Int) =
        if (day < DUSK) ColorUtils.blendARGB(night, dusk, day / DUSK)
        else ColorUtils.blendARGB(dusk, noon, (day - DUSK) / (1f - DUSK))

    companion object {
        private const val NIGHT = 0xFF06070A.toInt()
        private const val NOON = 0xFFF4F7FC.toInt()
        private const val DUSK = .52f
        private const val TURN = .67f

        fun side(day: Float) = if (day > TURN) 1f else 0f

        fun isNight(context: Context) =
            context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK ==
                Configuration.UI_MODE_NIGHT_YES

        fun dayOf(context: Context) = if (isNight(context)) 0f else 1f
    }
}

/** The wide letters that belong to the HENSHINOS wordmark. Other scripts keep their own font. */
internal fun TextView.useWideFont(weight: Int, width: Int = 118) {
    typeface = Typeface.create("roboto-flex", Typeface.NORMAL)
    fontVariationSettings = "'wght' $weight, 'wdth' $width"
}
