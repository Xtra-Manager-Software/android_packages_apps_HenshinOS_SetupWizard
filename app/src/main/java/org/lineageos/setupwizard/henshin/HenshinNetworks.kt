/*
 * SPDX-FileCopyrightText: 2026 Gustyx-Power
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lineageos.setupwizard.henshin

import android.content.Context
import android.net.ConnectivityManager
import android.net.wifi.WifiConfiguration
import android.net.wifi.WifiManager
import android.os.Handler
import android.os.HandlerThread
import android.os.Looper
import android.os.Process
import android.os.SystemClock
import android.util.Log
import androidx.lifecycle.Lifecycle
import com.android.wifitrackerlib.WifiEntry
import com.android.wifitrackerlib.WifiPickerTracker
import java.time.Clock
import java.time.ZoneOffset

/** What a network needs before it can be joined. */
internal enum class HenshinNetworkLock {
    OPEN,
    PASSWORD,

    /** Names, certificates and so on, which the form in Settings knows. */
    OFFICE,
}

/** One network in the air. [level] goes from 0 to 4. */
internal class HenshinNetwork(
    val key: String,
    val name: String,
    val note: String?,
    val level: Int,
    val lock: HenshinNetworkLock,
    val isSaved: Boolean,
    val isConnecting: Boolean,
    val isConnected: Boolean,
)

internal enum class HenshinNetworkError {
    PASSWORD,
    OTHER,
}

/** The networks around, from the library that Settings uses, and the way into one of them. */
internal class HenshinNetworks(
    context: Context,
    lifecycle: Lifecycle,
    private val onChange: () -> Unit,
) : WifiPickerTracker.WifiPickerTrackerCallback {
    private val manager = context.getSystemService(WifiManager::class.java)
    private val handler = Handler(Looper.getMainLooper())
    private val thread =
        HandlerThread("HenshinNetworks", Process.THREAD_PRIORITY_BACKGROUND).apply { start() }
    private val tracker =
        WifiPickerTracker(
            lifecycle,
            context,
            manager,
            context.getSystemService(ConnectivityManager::class.java),
            handler,
            thread.threadHandler,
            object : Clock() {
                override fun getZone() = ZoneOffset.UTC

                override fun withZone(zone: java.time.ZoneId?) = this

                override fun instant() = java.time.Instant.ofEpochMilli(millis())

                override fun millis() = SystemClock.elapsedRealtime()
            },
            MAX_AGE_MS,
            SCAN_MS,
            this,
        )

    private var pending: String? = null

    /** The network that is being joined. One that hides is not in [all] until it answers. */
    var joining: String? = null
        private set

    private var isNew = false
    private var hasStarted = false
    private var onFailure: ((HenshinNetworkError) -> Unit)? = null
    private val giveUp = Runnable { fail(HenshinNetworkError.OTHER) }

    val isOn
        get() = tracker.wifiState == WifiManager.WIFI_STATE_ENABLED

    private val entries
        get() = listOfNotNull(tracker.connectedWifiEntry) + tracker.wifiEntries

    /** The one in use first, the rest as Settings sorts them. */
    val all: List<HenshinNetwork>
        get() = entries.distinctBy { it.key }.map(::describe)

    val connected: HenshinNetwork?
        get() =
            tracker.connectedWifiEntry
                ?.takeIf { it.connectedState == WifiEntry.CONNECTED_STATE_CONNECTED }
                ?.let(::describe)

    private fun describe(entry: WifiEntry) =
        HenshinNetwork(
            key = entry.key,
            name = entry.title,
            note = entry.getSummary(false)?.takeIf { it.isNotBlank() },
            level = entry.level.coerceIn(0, WifiEntry.WIFI_LEVEL_MAX),
            lock = lockOf(entry),
            isSaved = entry.isSaved && !entry.shouldEditBeforeConnect(),
            isConnecting =
                entry.connectedState == WifiEntry.CONNECTED_STATE_CONNECTING ||
                    entry.key == pending &&
                        entry.connectedState != WifiEntry.CONNECTED_STATE_CONNECTED,
            isConnected = entry.connectedState == WifiEntry.CONNECTED_STATE_CONNECTED,
        )

    private fun lockOf(entry: WifiEntry) =
        when (entry.security) {
            WifiEntry.SECURITY_NONE,
            WifiEntry.SECURITY_OWE -> HenshinNetworkLock.OPEN
            WifiEntry.SECURITY_WEP,
            WifiEntry.SECURITY_PSK,
            WifiEntry.SECURITY_SAE -> HenshinNetworkLock.PASSWORD
            else -> HenshinNetworkLock.OFFICE
        }

    fun turnOn() {
        if (!manager.isWifiEnabled) manager.isWifiEnabled = true
    }

    /** A network that is open or already known. */
    fun connect(network: HenshinNetwork, failed: (HenshinNetworkError) -> Unit) {
        val entry = entries.firstOrNull { it.key == network.key } ?: return
        begin(network.key, network.name, isNew = !entry.isSaved, failed)
        entry.connect { status ->
            if (status != WifiEntry.ConnectCallback.CONNECT_STATUS_SUCCESS) {
                fail(HenshinNetworkError.OTHER)
            }
        }
    }

    fun connect(network: HenshinNetwork, password: String, failed: (HenshinNetworkError) -> Unit) {
        val entry = entries.firstOrNull { it.key == network.key } ?: return
        val type =
            when (entry.security) {
                WifiEntry.SECURITY_WEP -> WifiConfiguration.SECURITY_TYPE_WEP
                WifiEntry.SECURITY_SAE -> WifiConfiguration.SECURITY_TYPE_SAE
                else -> WifiConfiguration.SECURITY_TYPE_PSK
            }
        begin(network.key, network.name, isNew = !entry.isSaved, failed)
        save(configure(entry.wifiConfiguration, entry.ssid ?: entry.title, type, password))
    }

    /** A network that does not tell its name. An empty [password] means that it is open. */
    fun connectHidden(name: String, password: String, failed: (HenshinNetworkError) -> Unit) {
        val type =
            if (password.isEmpty()) WifiConfiguration.SECURITY_TYPE_OPEN
            else WifiConfiguration.SECURITY_TYPE_PSK
        begin(HIDDEN, name, isNew = known(name).isEmpty(), failed)
        save(configure(null, name, type, password).apply { hiddenSSID = true })
    }

    private fun configure(known: WifiConfiguration?, name: String, type: Int, password: String) =
        (known?.let(::WifiConfiguration) ?: WifiConfiguration()).apply {
            if (known == null) {
                SSID = "\"$name\""
                setSecurityParams(type)
            }
            if (type == WifiConfiguration.SECURITY_TYPE_WEP) {
                val isHex = password.length in WEP_HEX && password.matches(HEX)
                wepKeys[0] = if (isHex) password else "\"$password\""
                wepTxKeyIndex = 0
            } else if (password.isNotEmpty()) {
                val isKey =
                    type == WifiConfiguration.SECURITY_TYPE_PSK &&
                        password.length == KEY_LENGTH &&
                        password.matches(HEX)
                preSharedKey = if (isKey) password else "\"$password\""
            }
        }

    private fun save(config: WifiConfiguration) =
        manager.connect(
            config,
            object : WifiManager.ActionListener {
                override fun onSuccess() = Unit

                override fun onFailure(reason: Int) {
                    Log.w(TAG, "Could not connect, reason $reason")
                    fail(HenshinNetworkError.OTHER)
                }
            },
        )

    private fun known(name: String): List<WifiConfiguration> =
        runCatching { manager.configuredNetworks.filter { it.SSID == "\"$name\"" } }
            .onFailure { Log.w(TAG, "Could not read the known networks", it) }
            .getOrDefault(emptyList())

    private fun begin(
        key: String,
        name: String,
        isNew: Boolean,
        failed: (HenshinNetworkError) -> Unit,
    ) {
        pending = key
        joining = name
        this.isNew = isNew
        hasStarted = false
        onFailure = failed
        handler.removeCallbacks(giveUp)
        handler.postDelayed(giveUp, PATIENCE_MS)
        onChange()
    }

    private fun end() {
        pending = null
        joining = null
        onFailure = null
        handler.removeCallbacks(giveUp)
    }

    private fun fail(error: HenshinNetworkError) {
        val tell = onFailure ?: return
        // A network with a wrong password would stay in the list of the known ones.
        if (isNew && pending == HIDDEN) {
            joining?.let(::known)?.forEach { manager.forget(it.networkId, null) }
        } else if (isNew) {
            entries.firstOrNull { it.key == pending && it.canForget() }?.forget(null)
        }
        end()
        onChange()
        tell(error)
    }

    /** The attempt is over when the network is there, or when the system turns it off. */
    private fun follow() {
        val key = pending ?: return
        val active = tracker.connectedWifiEntry
        val isThere = active?.connectedState == WifiEntry.CONNECTED_STATE_CONNECTED
        if (isThere && (active?.key == key || key == HIDDEN && active?.ssid == joining)) {
            end()
            return
        }
        val entry =
            entries.firstOrNull { if (key == HIDDEN) it.ssid == joining else it.key == key }
                ?: return
        if (entry.connectedState == WifiEntry.CONNECTED_STATE_CONNECTING) hasStarted = true
        val reason = entry.wifiConfiguration?.networkSelectionStatus?.networkSelectionDisableReason
        if (hasStarted && reason in WRONG_PASSWORD && entry.connectedState == DISCONNECTED) {
            fail(HenshinNetworkError.PASSWORD)
        }
    }

    override fun onWifiStateChanged() = onChange()

    override fun onWifiEntriesChanged() {
        follow()
        onChange()
    }

    override fun onNumSavedNetworksChanged() = Unit

    override fun onNumSavedSubscriptionsChanged() = Unit

    fun close() {
        handler.removeCallbacksAndMessages(null)
        onFailure = null
        thread.quitSafely()
    }

    private companion object {
        const val TAG = "HenshinNetworks"
        const val MAX_AGE_MS = 15_000L
        const val SCAN_MS = 10_000L
        const val PATIENCE_MS = 30_000L
        const val HIDDEN = "hidden"
        const val KEY_LENGTH = 64
        const val DISCONNECTED = WifiEntry.CONNECTED_STATE_DISCONNECTED
        val HEX = Regex("[0-9A-Fa-f]*")
        val WEP_HEX = setOf(10, 26, 58)
        val WRONG_PASSWORD =
            setOf(
                WifiConfiguration.NetworkSelectionStatus.DISABLED_BY_WRONG_PASSWORD,
                WifiConfiguration.NetworkSelectionStatus.DISABLED_AUTHENTICATION_FAILURE,
            )
    }
}
