/*
 * SPDX-FileCopyrightText: 2026 Gustyx-Power
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lineageos.setupwizard.henshin

import android.content.Intent
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Bundle
import android.os.SystemProperties
import android.provider.Settings
import android.service.persistentdata.PersistentDataBlockManager
import android.telephony.TelephonyManager
import android.util.Log
import android.view.HapticFeedbackConstants
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import androidx.activity.result.contract.ActivityResultContracts.StartActivityForResult
import com.google.android.setupcompat.util.WizardManagerHelper
import org.lineageos.setupwizard.R
import org.lineageos.setupwizard.util.SetupWizardUtils

/**
 * The way into the internet. It comes before the page of Google, which goes on by itself when there
 * is a connection. The sky shows what is in the air, the list below has the names.
 */
class HenshinNetworkActivity : HenshinPageActivity() {
    private val scene by lazy { requireViewById<HenshinSkyView>(R.id.henshin_scene) }
    private val signal by lazy { requireViewById<HenshinSignalView>(R.id.henshin_signal) }
    private val state by lazy { requireViewById<TextView>(R.id.henshin_wifi_state) }
    private val card by lazy { requireViewById<HenshinCard>(R.id.henshin_networks) }
    private val more by lazy { requireViewById<HenshinCard>(R.id.henshin_wifi_more) }
    private val all by lazy { requireViewById<HenshinRow>(R.id.henshin_wifi_all) }
    private val other by lazy { requireViewById<HenshinRow>(R.id.henshin_wifi_hidden) }
    private val scan by lazy { requireViewById<HenshinRow>(R.id.henshin_wifi_scan) }
    private val mobile by lazy { requireViewById<HenshinRow>(R.id.henshin_wifi_mobile) }
    private val note by lazy { requireViewById<TextView>(R.id.henshin_wifi_offline) }

    private var networks: HenshinNetworks? = null
    private val bars = mutableListOf<HenshinBarsView>()
    private var isThere = false
    /** What went wrong, until it has been read or something else is tried. */
    private var trouble: CharSequence? = null
    private val calm = Runnable {
        trouble = null
        show()
    }
    private var sheet: HenshinRiseDialog? = null

    /** Forms of Settings. The tracker sees what comes of them. */
    private val form = registerForActivityResult(StartActivityForResult()) {}

    override val titleResId = R.string.henshin_wifi_title
    override val summaryResId = R.string.henshin_wifi_summary
    override val contentResId = R.layout.henshin_network
    override val step = .22f

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (!HenshinPreview.isActive(this) && !isNeeded()) {
            finishAction(RESULT_OK)
            return
        }
        roundScene(R.id.henshin_scene_frame)
        scene.horizon = HORIZON
        scene.radius = 1.35f
        signal.horizon = HORIZON
        ink(state, 15f)
        state.useWideFont(weight = 600, width = 112)
        state.accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
        soft(note, 13.5f)
        register(card)
        register(more)
        all.asLink(null)
        all.set(getString(R.string.henshin_wifi_all))
        all.setOnClickListener { openAll() }
        other.asLink(null)
        other.set(getString(R.string.henshin_wifi_other))
        other.setOnClickListener { ask(null, null) }
        scan.asLink(null)
        scan.set(getString(R.string.henshin_wifi_scan))
        val scanner = Intent(ACTION_SCAN)
        scan.visibility =
            if (scanner.resolveActivity(packageManager) != null) View.VISIBLE else View.GONE
        scan.setOnClickListener { open(scanner) }
        mobile.asLink(null)
        mobile.set(getString(R.string.henshin_wifi_mobile))
        mobile.visibility =
            if (SetupWizardUtils.hasGMS(this) && hasSim()) View.VISIBLE else View.GONE
        mobile.setOnClickListener { super.onNextPressed() }
        networks = HenshinNetworks(this, lifecycle, ::show).also { it.turnOn() }
        show()
    }

    override fun onDestroy() {
        sheet?.dismiss()
        state.removeCallbacks(calm)
        networks?.close()
        super.onDestroy()
    }

    /**
     * Not without Wi-Fi. And a phone that waits for the account of its owner, or that has to have a
     * network, is none of our business: only the page of Google knows who may go on without one.
     */
    private fun isNeeded(): Boolean {
        if (!SetupWizardUtils.hasWifi(this)) return false
        if (!SetupWizardUtils.hasGMS(this)) return true
        val isProvisioned =
            Settings.Global.getInt(contentResolver, Settings.Global.DEVICE_PROVISIONED, 0) != 0
        return !isRequired(isProvisioned) && (isProvisioned || !isProtected())
    }

    private fun isRequired(isProvisioned: Boolean) =
        SystemProperties.get(
            if (isProvisioned) "ro.setupwizard.user_req_network"
            else "ro.setupwizard.require_network"
        ) in setOf("wifi", "any")

    /** In doubt it is. */
    private fun isProtected(): Boolean =
        runCatching {
                val block = getSystemService(PersistentDataBlockManager::class.java) ?: return false
                block.isFactoryResetProtectionActive || block.dataBlockSize > 0
            }
            .onFailure { Log.w(TAG, "Could not ask for the factory reset protection", it) }
            .getOrDefault(true)

    private fun hasSim(): Boolean {
        val phone = getSystemService(TelephonyManager::class.java) ?: return false
        return phone.isDataCapable && phone.simState == TelephonyManager.SIM_STATE_READY
    }

    private fun hasCable(): Boolean {
        val manager = getSystemService(ConnectivityManager::class.java)
        return manager
            .getNetworkCapabilities(manager.activeNetwork)
            ?.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) == true
    }

    private fun show() {
        val networks = networks ?: return
        val found = networks.all
        val joined = networks.connected
        val joining = networks.joining ?: found.firstOrNull { it.isConnecting }?.name
        if (joining != null || joined != null) trouble = null
        signal.show(found)
        val text =
            when {
                joined != null -> getString(R.string.henshin_wifi_joined, joined.name)
                joining != null -> getString(R.string.henshin_wifi_joining, joining)
                trouble != null -> trouble
                !networks.isOn -> getString(R.string.henshin_wifi_waking)
                found.isEmpty() -> getString(R.string.henshin_wifi_looking)
                else ->
                    resources.getQuantityString(
                        R.plurals.henshin_wifi_found,
                        found.size,
                        found.size,
                    )
            }
        if (state.text.toString() != text.toString()) state.text = text
        showRows(found)
        all.visibility = if (found.size > SHOWN) View.VISIBLE else View.GONE
        val there = joined != null || hasCable()
        if (there && !isThere && state.isLaidOut) {
            state.performHapticFeedback(HapticFeedbackConstants.CONFIRM)
        }
        isThere = there
        note.visibility = if (there) View.GONE else View.VISIBLE
        showNext()
    }

    private fun showNext() {
        next.setText(if (isThere) R.string.next else R.string.henshin_wifi_skip)
        next.calm(palette.takeIf { !isThere })
    }

    private fun showRows(found: List<HenshinNetwork>) {
        val shown = found.take(SHOWN)
        while (card.childCount - 1 < shown.size) addRow()
        for (i in 0 until card.childCount - 1) {
            val row = card.getChildAt(i) as HenshinRow
            val network = shown.getOrNull(i)
            row.visibility = if (network == null) View.GONE else View.VISIBLE
            if (network == null) continue
            row.set(network.name, noteOf(network))
            row.isMarked = network.isConnected
            bars[i].set(network.level, network.lock != HenshinNetworkLock.OPEN)
            row.setOnClickListener { pick(network) }
        }
        // The rows are painted with the page, and some have just been added.
        card.paint(palette)
        bars.forEach { it.paint(palette) }
        card.visibility = if (found.isEmpty()) View.GONE else View.VISIBLE
    }

    private fun addRow() {
        val view = HenshinBarsView(this)
        bars += view
        val row = HenshinRow(this)
        row.asButton()
        row.addView(
            view,
            LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                )
                .apply { marginStart = (12 * resources.displayMetrics.density).toInt() },
        )
        card.addView(row, card.childCount - 1)
    }

    private fun noteOf(network: HenshinNetwork): String =
        when {
            network.isConnected -> getString(R.string.henshin_wifi_connected)
            network.isConnecting -> getString(R.string.henshin_wifi_connecting)
            network.isSaved -> getString(R.string.henshin_wifi_saved)
            network.lock == HenshinNetworkLock.OPEN -> getString(R.string.henshin_wifi_open)
            network.lock == HenshinNetworkLock.OFFICE -> getString(R.string.henshin_wifi_office)
            else -> getString(R.string.henshin_wifi_locked)
        }

    private fun openAll() {
        val networks = networks ?: return
        if (sheet?.isShowing == true) return
        val found = networks.all
        sheet =
            HenshinSheet(
                    this,
                    palette,
                    getString(R.string.henshin_wifi_all),
                    found.map { HenshinSheet.Entry(it.key, it.name, noteOf(it), null) },
                    networks.connected?.key,
                ) { entry ->
                    // After the list has gone, because there may be another sheet.
                    found
                        .firstOrNull { it.key == entry.id }
                        ?.let { card.postDelayed({ pick(it) }, SHEET_MS) }
                }
                .also { it.show() }
    }

    private fun pick(network: HenshinNetwork) {
        if (isFinishing || network.isConnected || network.isConnecting) return
        card.performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK)
        when {
            network.isSaved || network.lock == HenshinNetworkLock.OPEN ->
                networks?.connect(network) { tell(network, network.name, it) }
            network.lock == HenshinNetworkLock.PASSWORD -> ask(network, null)
            else -> open(Intent(ACTION_FORM).putExtra(FORM_KEY, network.key))
        }
    }

    private fun ask(network: HenshinNetwork?, error: CharSequence?) {
        if (isFinishing || sheet?.isShowing == true) return
        sheet =
            HenshinWifiSheet(this, palette, network, error) { name, password ->
                    if (network == null) {
                        networks?.connectHidden(name.trim(), password) {
                            tell(null, name.trim(), it)
                        }
                    } else {
                        networks?.connect(network, password) { tell(network, network.name, it) }
                    }
                }
                .also { it.show() }
    }

    private fun tell(network: HenshinNetwork?, name: String, error: HenshinNetworkError) {
        if (isFinishing || isDestroyed) return
        state.performHapticFeedback(HapticFeedbackConstants.REJECT)
        if (error == HenshinNetworkError.PASSWORD && network != null) {
            ask(network, getString(R.string.henshin_wifi_wrong))
            return
        }
        trouble = getString(R.string.henshin_wifi_failed, name)
        show()
        state.removeCallbacks(calm)
        state.postDelayed(calm, TROUBLE_MS)
    }

    private fun open(intent: Intent) {
        WizardManagerHelper.copyWizardManagerExtras(getIntent(), intent)
        runCatching { form.launch(intent) }
            .onFailure { Log.e(TAG, "Could not open ${intent.action}", it) }
    }

    override fun onPaint(colors: HenshinPalette) {
        scene.day = colors.day
        signal.paint(colors)
        bars.forEach { it.paint(colors) }
        if (networks != null) showNext()
    }

    override fun onNextPressed() {
        if (isThere || HenshinPreview.isActive(this)) super.onNextPressed()
        else nextAction(RESULT_OFFLINE)
    }

    private companion object {
        const val TAG = "HenshinNetwork"
        const val HORIZON = .84f
        const val SHOWN = 4
        const val SHEET_MS = 300L
        const val TROUBLE_MS = 8000L

        /** Skip, as the pages of Google say it as well. */
        const val RESULT_OFFLINE = 1
        const val ACTION_SCAN = "android.settings.WIFI_DPP_ENROLLEE_QR_CODE_SCANNER"
        const val ACTION_FORM = "com.android.settings.WIFI_DIALOG"
        const val FORM_KEY = "key_chosen_wifientry_key"
    }
}
