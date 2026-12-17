/*
 * SPDX-FileCopyrightText: 2026 Gustyx-Power
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lineageos.setupwizard.henshin

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.HapticFeedbackConstants
import android.widget.TextView
import android.widget.Toast
import com.android.internal.R as InternalR
import com.android.internal.app.LocalePicker
import com.android.internal.telephony.TelephonyIntents
import java.util.Locale
import java.util.concurrent.Executors
import org.lineageos.setupwizard.R
import org.lineageos.setupwizard.SetupWizardApp

/**
 * The language and the region. Both apply as soon as they are tapped: the texts melt into the new
 * language while the planet turns to the place. Every text on this page comes from the system or
 * from LineageOS, so it is there in all languages.
 */
class HenshinLocaleActivity : HenshinPageActivity() {
    private val app by lazy { application as SetupWizardApp }
    private val locales by lazy { HenshinLocales(this) }
    private val worker = Executors.newSingleThreadExecutor()
    private val handler = Handler(Looper.getMainLooper())
    private val scene by lazy { requireViewById<HenshinSkyView>(R.id.henshin_scene) }
    private val globe by lazy { requireViewById<HenshinGlobeView>(R.id.henshin_globe) }
    private val placeName by lazy { requireViewById<TextView>(R.id.henshin_place) }
    private val card by lazy { requireViewById<HenshinCard>(R.id.henshin_languages) }
    private val all by lazy { requireViewById<HenshinRow>(R.id.henshin_all_languages) }
    private val region by lazy { requireViewById<HenshinRow>(R.id.henshin_region) }
    private val melt = HenshinMelt { pageTexts + card.rows.flatMap { it.texts } + region.texts }
    /** The system has the new language, or it will not get it any more. */
    private val arrive = Runnable {
        melt.back()
        globe.show(HenshinPlaces.of(locale.country), animate = true)
    }

    private lateinit var current: HenshinLocales.Language
    private lateinit var offered: List<HenshinLocales.Language>
    private var locale = Locale.getDefault()
    /** Both stay null until the store has answered. */
    private var languages: List<HenshinLocales.Language>? = null
    private var regions: List<Locale>? = null
    private var picked: String? = null
    private var sheet: HenshinSheet? = null

    private val cardReceiver =
        object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) = followCard()
        }

    override val titleResId = R.string.setup_locale
    override val contentResId = R.layout.henshin_locale
    override val step = .12f

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        roundScene(R.id.henshin_scene_frame)
        scene.horizon = HORIZON
        scene.radius = RADIUS
        globe.horizon = HORIZON
        globe.radius = RADIUS
        placeName.useWideFont(weight = 600, width = 116)
        ink(placeName, 15f)
        register(card)
        register(requireViewById(R.id.henshin_region_card))

        locale = resources.configuration.locales[0]
        picked = savedInstanceState?.getString(PICKED)
        current = HenshinLocales.Language(HenshinLocales.plain(locale))
        offer(locales.suggested(current, heard, OFFERED))
        all.setOnClickListener { chooseLanguage() }
        region.setOnClickListener { chooseRegion() }
        globe.show(HenshinPlaces.of(locale.country), animate = false)
        showTexts()
        load()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putString(PICKED, picked)
    }

    override fun onResume() {
        super.onResume()
        registerReceiver(
            cardReceiver,
            IntentFilter(TelephonyIntents.ACTION_SIM_STATE_CHANGED),
            RECEIVER_EXPORTED,
        )
        followCard()
    }

    override fun onPause() {
        unregisterReceiver(cardReceiver)
        super.onPause()
    }

    override fun onDestroy() {
        sheet?.dismiss()
        melt.cancel()
        handler.removeCallbacksAndMessages(null)
        worker.shutdownNow()
        super.onDestroy()
    }

    /** The store takes its time, so it is asked before anybody opens a list. */
    private fun load() {
        val language = current
        worker.execute {
            val found = languages ?: locales.languages()
            val places = locales.regions(language)
            handler.post {
                languages = found
                if (language.id != current.id) return@post
                regions = places
                showRegion()
            }
        }
    }

    private fun offer(list: List<HenshinLocales.Language>) {
        offered = list
        while (card.rows.size <= list.size) {
            card.addView(HenshinRow(this).apply { asChoice() }, 0)
        }
        showTexts()
    }

    private fun showTexts() {
        val rows = card.rows
        offered.forEachIndexed { index, language ->
            rows[index].apply {
                set(language.name, noteOf(language))
                isChosen = language.id == current.id
                setOnClickListener { choose(language) }
            }
        }
        all.set(getString(InternalR.string.language_picker_section_all))
        all.asLink(null)
        showRegion()
    }

    /** What it is called here. The current language says that with its own name. */
    private fun noteOf(language: HenshinLocales.Language) =
        language.translated().takeIf { language.id != current.id && it != language.name }

    private fun showRegion() {
        val name = locales.nameOf(locale)
        placeName.text = name
        region.set(getString(InternalR.string.country_selection_title))
        region.asLink(name)
        region.isEnabled = (regions?.size ?: 2) > 1
    }

    private fun chooseLanguage() {
        val found = languages ?: return
        val near = getString(InternalR.string.language_picker_section_suggested)
        val rest = getString(InternalR.string.language_picker_section_all)
        fun entry(language: HenshinLocales.Language, section: String) =
            HenshinSheet.Entry(
                language.id,
                language.name,
                noteOf(language),
                section,
                language.locale.getDisplayName(Locale.ENGLISH) + " " + language.id,
            )
        val first = offered.map { it.id }.toSet()
        open(
            rest,
            offered.map { entry(it, near) } +
                found.filter { it.id !in first }.map { entry(it, rest) },
            current.id,
        ) { picked ->
            found.find { it.id == picked.id }?.let(::choose)
        }
    }

    private fun chooseRegion() {
        val found = regions ?: return
        open(
            getString(InternalR.string.region_picker_section_all),
            found.map {
                HenshinSheet.Entry(
                    it.country,
                    locales.nameOf(it),
                    null,
                    null,
                    it.getDisplayCountry(Locale.ENGLISH) + " " + it.country,
                )
            },
            locale.country,
        ) { entry ->
            picked = entry.id
            found.find { it.country == entry.id }?.let(::apply)
        }
    }

    private fun open(
        title: String,
        entries: List<HenshinSheet.Entry>,
        chosen: String,
        onPick: (HenshinSheet.Entry) -> Unit,
    ) {
        if (sheet?.isShowing == true) return
        sheet = HenshinSheet(this, palette, title, entries, chosen, onPick).also { it.show() }
    }

    private fun choose(language: HenshinLocales.Language) {
        if (language.id == current.id) return
        card.performHapticFeedback(HapticFeedbackConstants.SEGMENT_TICK)
        current = language
        if (offered.none { it.id == language.id }) {
            offer((listOf(language) + offered).take(OFFERED))
        } else {
            showTexts()
        }
        worker.execute {
            val places = locales.regions(language)
            val next = locales.regionFor(language, picked)
            handler.post {
                if (language.id != current.id) return@post
                regions = places
                apply(next)
            }
        }
    }

    private fun apply(next: Locale) {
        app.ignoreSimLocale = true
        locale = next
        handler.removeCallbacks(arrive)
        if (next == resources.configuration.locales[0]) {
            showTexts()
            arrive.run()
            return
        }
        melt.away()
        handler.postDelayed(arrive, PATIENCE_MS)
        // This halts the system for a moment, so it must not be the one that draws.
        worker.execute {
            runCatching { LocalePicker.updateLocale(next) }
                .onFailure { Log.e(TAG, "Could not change the language", it) }
        }
    }

    override fun onTranslated() {
        showTexts()
        handler.removeCallbacks(arrive)
        arrive.run()
    }

    /** Until somebody chooses, the language follows the card, as it does in LineageOS. */
    private fun followCard() {
        if (app.ignoreSimLocale) return
        worker.execute {
            val found = locales.ofCard() ?: return@execute
            handler.post {
                if (app.ignoreSimLocale || isFinishing || found == Locale.getDefault()) return@post
                Toast.makeText(
                        this,
                        getString(R.string.sim_locale_changed, found.displayName),
                        Toast.LENGTH_SHORT,
                    )
                    .show()
                current = HenshinLocales.Language(HenshinLocales.plain(found))
                offer(locales.suggested(current, heard, OFFERED))
                load()
                apply(found)
            }
        }
    }

    override fun onPaint(colors: HenshinPalette) {
        scene.day = colors.day
        globe.day = colors.day
    }

    internal companion object {
        private const val TAG = "HenshinLocale"
        private const val PICKED = "picked"
        private const val OFFERED = 3
        private const val HORIZON = .27f
        private const val RADIUS = .54f
        private const val PATIENCE_MS = 1800L

        /** The language of the greeting that was on the display when the setup began. */
        var heard: String? = null
    }
}
