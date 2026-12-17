/*
 * SPDX-FileCopyrightText: 2026 Gustyx-Power
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lineageos.setupwizard.henshin

import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.HapticFeedbackConstants
import android.view.View
import android.widget.TextView
import androidx.core.view.doOnLayout
import java.util.concurrent.Executors
import org.lineageos.setupwizard.DISABLE_NAV_KEYS
import org.lineageos.setupwizard.R
import org.lineageos.setupwizard.SetupWizardApp

/** Gestures or three buttons, to be tried on a small phone before anybody decides. */
class HenshinNavigationActivity : HenshinPageActivity() {
    private val phone by lazy { requireViewById<HenshinPhoneDemoView>(R.id.henshin_phone) }
    private val task by lazy { requireViewById<TextView>(R.id.henshin_nav_task) }
    private val ticks by lazy { requireViewById<HenshinNavTicksView>(R.id.henshin_nav_ticks) }
    private val gestures by lazy { requireViewById<HenshinRow>(R.id.henshin_nav_gestures) }
    private val buttons by lazy { requireViewById<HenshinRow>(R.id.henshin_nav_buttons) }
    private val extras by lazy { requireViewById<HenshinCard>(R.id.henshin_nav_extras) }
    private val hint by lazy { requireViewById<HenshinRow>(R.id.henshin_nav_hint) }
    private val keys by lazy { requireViewById<HenshinRow>(R.id.henshin_nav_keys) }
    private val painter = Executors.newSingleThreadExecutor()
    private val handler = Handler(Looper.getMainLooper())

    /** What has been tried, for each of the two modes. */
    private val done = mapOf(true to mutableSetOf<HenshinNavTask>(), false to mutableSetOf())
    private var mode = HenshinNavigation.GESTURES

    override val titleResId = R.string.henshin_navigation_title
    override val summaryResId = R.string.henshin_navigation_summary
    override val contentResId = R.layout.henshin_navigation
    override val step = .90f

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val replacesKeys = HenshinNavigation.canReplaceKeys(this)
        if (!HenshinPreview.isActive(this) && !replacesKeys) {
            val offered = HenshinNavigation.offered(this)
            if (offered.size == 1) {
                // Nothing to ask.
                HenshinNavigation.save(this, offered[0], HenshinNavigation.showsHint(this))
                finishAction(RESULT_OK)
                return
            }
        }
        mode = savedInstanceState?.getString(MODE) ?: HenshinNavigation.suggested(this)
        ink(task, 15.5f)
        task.useWideFont(weight = 540, width = 106)
        register(requireViewById(R.id.henshin_nav_modes))
        register(extras)
        gestures.asChoice()
        gestures.set(
            getString(R.string.henshin_gestures),
            getString(R.string.henshin_gestures_note),
        )
        gestures.setOnClickListener { choose(HenshinNavigation.GESTURES) }
        buttons.asChoice()
        buttons.set(getString(R.string.henshin_buttons), getString(R.string.henshin_buttons_note))
        buttons.setOnClickListener { choose(HenshinNavigation.BUTTONS) }
        hint.asSwitch()
        hint.set(getString(R.string.henshin_nav_hint), getString(R.string.henshin_nav_hint_note))
        hint.isChosen = savedInstanceState?.getBoolean(HINT) ?: HenshinNavigation.showsHint(this)
        hint.onSwitch = { phone.hasHint = it }
        keys.asSwitch()
        keys.set(getString(R.string.henshin_nav_keys), getString(R.string.henshin_nav_keys_note))
        keys.visibility = if (replacesKeys) View.VISIBLE else View.GONE
        if (replacesKeys) {
            keys.isChosen =
                SetupWizardApp.settingsBundle.getBoolean(
                    DISABLE_NAV_KEYS,
                    HenshinNavigation.isBarForced(this),
                )
            keys.onSwitch = { on ->
                SetupWizardApp.settingsBundle.putBoolean(DISABLE_NAV_KEYS, on)
                showOffer()
            }
        }

        ticks.set(
            listOf(R.string.henshin_nav_home, R.string.henshin_nav_recents, R.string.henshin_back)
                .map(::getString)
        )
        phone.hasHint = hint.isChosen
        phone.next = ::nextTask
        phone.onDone = {
            done.getValue(phone.hasButtons) += it
            showTask()
        }
        phone.onMoved = ::showTask
        phone.doOnLayout { drawWallpaper() }
        showOffer()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putString(MODE, mode)
        outState.putBoolean(HINT, hint.isChosen)
    }

    override fun onResume() {
        super.onResume()
        phone.start()
    }

    override fun onPause() {
        phone.stop()
        super.onPause()
    }

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        painter.shutdownNow()
        super.onDestroy()
    }

    /** The phone shows the sky that was chosen on the page before. */
    private fun drawWallpaper() {
        val width = phone.width
        val height = phone.height
        painter.execute {
            runCatching { HenshinStyleActivity.chosenPicture(this, width, height) }
                .onSuccess { picture -> handler.post { phone.show(picture) } }
                .onFailure { Log.e(TAG, "Could not draw the wallpaper", it) }
        }
    }

    private fun showOffer() {
        val offered = HenshinNavigation.offered(this)
        if (mode !in offered) mode = offered[0]
        gestures.isEnabled = HenshinNavigation.GESTURES in offered
        buttons.isEnabled = HenshinNavigation.BUTTONS in offered
        showMode()
    }

    private fun choose(choice: String) {
        if (mode == choice) return
        mode = choice
        gestures.performHapticFeedback(HapticFeedbackConstants.SEGMENT_TICK)
        showMode()
    }

    private fun showMode() {
        val swipes = mode == HenshinNavigation.GESTURES
        gestures.isChosen = swipes
        buttons.isChosen = !swipes
        phone.hasButtons = !swipes
        hint.isEnabled = swipes
        hint.visibility = if (swipes) View.VISIBLE else View.GONE
        extras.visibility =
            if (hint.visibility == View.VISIBLE || keys.visibility == View.VISIBLE) View.VISIBLE
            else View.GONE
        showTask()
    }

    private fun nextTask() =
        HenshinNavTask.entries.firstOrNull { it !in done.getValue(phone.hasButtons) }

    private fun showTask() {
        val next = nextTask()
        ticks.set(done.getValue(phone.hasButtons))
        task.setText(
            when {
                next == null -> R.string.henshin_nav_all
                // The other two start from an app.
                phone.isHome && next != HenshinNavTask.RECENTS -> R.string.henshin_nav_open
                phone.hasButtons ->
                    when (next) {
                        HenshinNavTask.HOME -> R.string.henshin_nav_home_key
                        HenshinNavTask.RECENTS -> R.string.henshin_nav_recents_key
                        HenshinNavTask.BACK -> R.string.henshin_nav_back_key
                    }
                else ->
                    when (next) {
                        HenshinNavTask.HOME -> R.string.henshin_nav_home_swipe
                        HenshinNavTask.RECENTS -> R.string.henshin_nav_recents_swipe
                        HenshinNavTask.BACK -> R.string.henshin_nav_back_swipe
                    }
            }
        )
    }

    override fun onPaint(colors: HenshinPalette) {
        phone.paint(colors)
        ticks.paint(colors)
    }

    override fun onConfigured() {
        super.onConfigured()
        ticks.resize()
    }

    override fun onNextPressed() {
        if (!HenshinPreview.isActive(this)) HenshinNavigation.save(this, mode, hint.isChosen)
        super.onNextPressed()
    }

    private companion object {
        const val TAG = "HenshinNavigation"
        const val MODE = "mode"
        const val HINT = "hint"
    }
}
