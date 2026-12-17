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
        listOf(
            HenshinWelcomeActivity::class.java,
            HenshinLocaleActivity::class.java,
            HenshinNetworkActivity::class.java,
            HenshinPaceActivity::class.java,
            HenshinAppearanceActivity::class.java,
            HenshinStyleActivity::class.java,
            HenshinNavigationActivity::class.java,
            HenshinFinishActivity::class.java,
        )

    /** The phone belongs to somebody, so nothing is replaced that they could not get back. */
    fun isActive(activity: Activity) = !activity.intent.hasExtra(EXTRA_WIZARD_BUNDLE)

    /** False when a wizard runs, which then decides. [to] leaves out the pages before it. */
    fun next(activity: Activity, to: Class<out Activity>? = null): Boolean {
        if (!isActive(activity)) return false
        val page = to ?: pages.getOrNull(pages.indexOfFirst { it.isInstance(activity) } + 1)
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
