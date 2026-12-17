/*
 * SPDX-FileCopyrightText: 2026 Gustyx-Power
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lineageos.setupwizard.henshin

import android.content.Context
import android.os.UserHandle
import android.util.Log
import android.view.WindowManagerPolicyConstants.NAV_BAR_MODE_3BUTTON_OVERLAY
import android.view.WindowManagerPolicyConstants.NAV_BAR_MODE_GESTURAL_OVERLAY
import lineageos.hardware.LineageHardwareManager
import lineageos.providers.LineageSettings
import org.lineageos.internal.util.DeviceKeysConstants.KEY_MASK_APP_SWITCH
import org.lineageos.setupwizard.DISABLE_NAV_KEYS
import org.lineageos.setupwizard.NAVIGATION_OPTION_KEY
import org.lineageos.setupwizard.SetupWizardApp
import org.lineageos.setupwizard.util.SetupWizardUtils

/** The ways to get around that this device has, as on the pages of LineageOS. */
internal object HenshinNavigation {
    const val GESTURES = NAV_BAR_MODE_GESTURAL_OVERLAY
    const val BUTTONS = NAV_BAR_MODE_3BUTTON_OVERLAY
    private const val TAG = "HenshinNavigation"

    /** More than one only if there is something to choose. */
    fun offered(context: Context): List<String> {
        val bar = SetupWizardApp.settingsBundle.getBoolean(DISABLE_NAV_KEYS, isBarForced(context))
        if (hasKeys(context) && !bar) return listOf(BUTTONS)
        return listOf(GESTURES, BUTTONS)
            .filter { SetupWizardUtils.isPackageInstalled(context, it) }
            .ifEmpty { listOf(BUTTONS) }
    }

    fun suggested(context: Context) =
        SetupWizardApp.settingsBundle.getString(NAVIGATION_OPTION_KEY)?.takeIf {
            it in offered(context)
        } ?: offered(context).first()

    /** Keys below the display that can be turned off for a bar on it. */
    fun canReplaceKeys(context: Context) =
        runCatching {
                LineageHardwareManager.getInstance(context)
                    .isSupported(LineageHardwareManager.FEATURE_KEY_DISABLE)
            }
            .onFailure { Log.w(TAG, "Could not ask for the keys", it) }
            .getOrDefault(false)

    private fun hasKeys(context: Context): Boolean {
        val keys =
            context.resources.getInteger(
                org.lineageos.platform.internal.R.integer.config_deviceHardwareKeys
            )
        return keys and KEY_MASK_APP_SWITCH != 0
    }

    fun isBarForced(context: Context) =
        LineageSettings.System.getIntForUser(
            context.contentResolver,
            LineageSettings.System.FORCE_SHOW_NAVBAR,
            0,
            UserHandle.USER_CURRENT,
        ) != 0

    fun showsHint(context: Context) =
        LineageSettings.System.getIntForUser(
            context.contentResolver,
            LineageSettings.System.NAVIGATION_BAR_HINT,
            1,
            UserHandle.USER_CURRENT,
        ) != 0

    /** The mode itself changes at the end of the setup, see SetupWizardUtils. */
    fun save(context: Context, mode: String, showsHint: Boolean) {
        SetupWizardApp.settingsBundle.putString(NAVIGATION_OPTION_KEY, mode)
        LineageSettings.System.putIntForUser(
            context.contentResolver,
            LineageSettings.System.NAVIGATION_BAR_HINT,
            if (showsHint) 1 else 0,
            UserHandle.USER_CURRENT,
        )
    }
}
