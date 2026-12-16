/*
 * SPDX-FileCopyrightText: 2026 Gustyx-Power
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lineageos.setupwizard.henshin

import android.app.Activity
import android.content.Intent
import org.lineageos.setupwizard.EXTRA_WIZARD_BUNDLE
import org.lineageos.setupwizard.util.SetupWizardUtils

/**
 * Walks through the pages without a setup wizard, for looking at them on a phone that is already
 * set up. Without the bundle of a wizard manager there is no script to ask for the next screen.
 */
internal object HenshinPreview {
    private val pages =
        listOf(HenshinWelcomeActivity::class.java, HenshinAppearanceActivity::class.java)

    /** False when a wizard runs, which then decides. */
    fun next(activity: Activity): Boolean {
        if (activity.intent.hasExtra(EXTRA_WIZARD_BUNDLE)) return false
        val page = pages.getOrNull(pages.indexOfFirst { it.isInstance(activity) } + 1)
        if (page != null) {
            activity.startActivity(Intent(activity, page))
        } else {
            SetupWizardUtils.enableStatusBar()
            HenshinPageActivity.reached = 0f
            activity.finishAffinity()
        }
        return true
    }
}
