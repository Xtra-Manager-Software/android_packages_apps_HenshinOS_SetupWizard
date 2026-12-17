/*
 * SPDX-FileCopyrightText: 2026 Gustyx-Power
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lineageos.setupwizard.henshin

import android.app.UiModeManager
import android.content.Intent
import android.os.Bundle
import android.util.Log
import android.view.HapticFeedbackConstants
import android.view.View
import android.widget.TextView
import androidx.activity.result.contract.ActivityResultContracts.StartActivityForResult
import org.lineageos.setupwizard.ACTION_RESTORE_FROM_BACKUP
import org.lineageos.setupwizard.KEY_SEND_METRICS
import org.lineageos.setupwizard.R
import org.lineageos.setupwizard.SetupWizardApp
import org.lineageos.setupwizard.util.SetupWizardUtils

/**
 * The rest of the setup in one step, or page by page. Whoever takes the short way sees right here
 * what they get.
 */
class HenshinPaceActivity : HenshinPageActivity() {
    private val fast by lazy { requireViewById<HenshinPaceCard>(R.id.henshin_pace_fast) }
    private val own by lazy { requireViewById<HenshinPaceCard>(R.id.henshin_pace_own) }
    private val look by lazy { requireViewById<HenshinRow>(R.id.henshin_pace_look) }
    private val sky by lazy { requireViewById<HenshinRow>(R.id.henshin_pace_sky) }
    private val ways by lazy { requireViewById<HenshinRow>(R.id.henshin_pace_navigation) }
    private val backup by lazy { requireViewById<HenshinRow>(R.id.henshin_pace_backup) }
    private val metrics by lazy { requireViewById<HenshinRow>(R.id.henshin_pace_metrics) }
    private val melt = HenshinMelt { listOf(look, sky, ways).flatMap { it.texts } }
    private val turn = Runnable {
        showParts()
        melt.back()
    }
    private var restored = false

    private val restore =
        registerForActivityResult(StartActivityForResult()) {
            if (it.resultCode == RESULT_CANCELED) return@registerForActivityResult
            restored = true
            showBackup()
            showParts()
        }

    override val titleResId = R.string.henshin_pace_title
    override val summaryResId = R.string.henshin_pace_summary
    override val contentResId = R.layout.henshin_pace
    override val step = .62f

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        restored = savedInstanceState?.getBoolean(RESTORED) ?: false
        fast.set(R.string.henshin_pace_fast, R.string.henshin_pace_fast_note)
        own.set(R.string.henshin_pace_own, R.string.henshin_pace_own_note)
        own.isFast = false
        fast.isChosen = isFast
        own.isChosen = !isFast
        fast.setOnClickListener { choose(true) }
        own.setOnClickListener { choose(false) }

        register(requireViewById(R.id.henshin_pace_parts))
        register(requireViewById(R.id.henshin_pace_more))
        soft(requireViewById<TextView>(R.id.henshin_pace_note), 13.5f)
        backup.setOnClickListener { openBackup() }
        metrics.asSwitch()
        metrics.set(
            getString(R.string.henshin_metrics),
            getString(R.string.henshin_metrics_note, getString(R.string.os_name)),
        )
        // Nothing is sent before somebody has said yes.
        metrics.isChosen = SetupWizardApp.settingsBundle.getBoolean(KEY_SEND_METRICS, false)
        metrics.visibility = if (SetupWizardUtils.isOwner()) View.VISIBLE else View.GONE
        showBackup()
        showParts()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putBoolean(RESTORED, restored)
    }

    override fun onDestroy() {
        look.removeCallbacks(turn)
        melt.cancel()
        super.onDestroy()
    }

    private fun choose(quick: Boolean) {
        if (isFast == quick) return
        isFast = quick
        fast.performHapticFeedback(HapticFeedbackConstants.SEGMENT_TICK)
        fast.isChosen = quick
        own.isChosen = !quick
        look.removeCallbacks(turn)
        melt.away()
        look.postDelayed(turn, MELT_MS)
    }

    /** The same three parts either way: what they will be, or where they are asked. */
    private fun showParts() {
        look.set(
            getString(R.string.henshin_pace_look),
            getString(
                when {
                    !isFast -> R.string.henshin_pace_look_own
                    restored -> R.string.henshin_pace_kept
                    else -> R.string.henshin_pace_look_fast
                }
            ),
        )
        val wallpaper =
            if (HenshinWallpaper.isChosen(this)) R.string.henshin_wallpaper_current
            else HenshinWallpaper.HORIZON.title
        sky.set(
            getString(R.string.henshin_style_title),
            if (isFast) getString(R.string.henshin_pace_sky_fast, getString(wallpaper))
            else getString(R.string.henshin_pace_sky_own),
        )
        ways.set(
            getString(R.string.henshin_navigation_title),
            getString(
                when {
                    !isFast -> R.string.henshin_pace_navigation_own
                    HenshinNavigation.suggested(this) == HenshinNavigation.GESTURES ->
                        R.string.henshin_gestures
                    else -> R.string.henshin_buttons
                }
            ),
        )
    }

    private fun showBackup() {
        val found = packageManager.resolveActivity(Intent(ACTION_RESTORE_FROM_BACKUP), 0) != null
        backup.visibility = if (found) View.VISIBLE else View.GONE
        backup.asLink(if (restored) getString(R.string.henshin_backup_done) else null)
        backup.set(getString(R.string.henshin_backup), getString(R.string.henshin_backup_note))
    }

    private fun openBackup() {
        runCatching { restore.launch(Intent(ACTION_RESTORE_FROM_BACKUP)) }
            .onFailure { Log.e(TAG, "Could not open the backup", it) }
    }

    override fun onPaint(colors: HenshinPalette) {
        fast.paint(colors)
        own.paint(colors)
    }

    override fun onConfigured() {
        super.onConfigured()
        fast.resize()
        own.resize()
    }

    override fun onNextPressed() {
        if (HenshinPreview.isActive(this)) {
            HenshinPreview.next(
                this,
                if (isFast) HenshinFinishActivity::class.java
                else HenshinAppearanceActivity::class.java,
            )
            return
        }
        if (SetupWizardUtils.isOwner()) {
            SetupWizardApp.settingsBundle.putBoolean(KEY_SEND_METRICS, metrics.isChosen)
        }
        if (!isFast) {
            super.onNextPressed()
            return
        }
        HenshinStyleActivity.saveSuggested(applicationContext)
        HenshinNavigation.save(this, HenshinNavigation.suggested(this), showsHint = true)
        nextAction(RESULT_FAST)
        // After the request for the next page, because the change of the theme reaches all of them.
        if (!restored && !HenshinPalette.isNight(this)) {
            getSystemService(UiModeManager::class.java).setNightModeActivated(true)
        }
    }

    private companion object {
        const val TAG = "HenshinPace"
        const val RESTORED = "restored"
        const val MELT_MS = 190L

        /** The result of the pace action in the wizard scripts that leads to the last page. */
        const val RESULT_FAST = 101

        /** Outlives the page, for somebody who comes back to it. */
        var isFast = true
    }
}
