/*
 * SPDX-FileCopyrightText: 2026 Gustyx-Power
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lineageos.setupwizard.henshin

import android.content.Context
import android.os.Bundle
import android.text.InputType
import android.util.TypedValue
import android.view.View
import android.view.WindowManager
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.TextView
import androidx.core.view.updatePadding
import androidx.core.widget.doAfterTextChanged
import org.lineageos.setupwizard.R

/**
 * Asks for the password of a network, and for its name if [network] is null. [error] says why it is
 * asked again.
 */
internal class HenshinWifiSheet(
    context: Context,
    palette: HenshinPalette,
    private val network: HenshinNetwork?,
    private val error: CharSequence?,
    private val onJoin: (name: String, password: String) -> Unit,
) :
    HenshinRiseDialog(
        context,
        palette,
        network?.name ?: context.getString(R.string.henshin_wifi_other),
        R.layout.henshin_wifi,
    ) {
    private val name by lazy { requireViewById<EditText>(R.id.henshin_wifi_name) }
    private val password by lazy { requireViewById<EditText>(R.id.henshin_wifi_password) }
    private val reveal by lazy { requireViewById<HenshinRow>(R.id.henshin_wifi_reveal) }
    private val card by lazy { requireViewById<HenshinCard>(R.id.henshin_wifi_card) }
    private val note by lazy { requireViewById<TextView>(R.id.henshin_wifi_note) }
    private val join by lazy { requireViewById<HenshinButton>(R.id.henshin_wifi_join) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Nobody should find the password in a picture of the display.
        window?.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        field(name).visibility = if (network == null) View.VISIBLE else View.GONE
        field(password)
        name.doAfterTextChanged { check() }
        password.doAfterTextChanged {
            if (note.text.isNotEmpty() && it?.isNotEmpty() == true) note.text = ""
            check()
        }
        password.setOnEditorActionListener { _, action, _ ->
            if (action == EditorInfo.IME_ACTION_DONE && join.isEnabled) submit()
            true
        }
        card.paint(palette)
        reveal.asSwitch()
        reveal.set(context.getString(R.string.henshin_wifi_reveal))
        reveal.paint(palette)
        reveal.onSwitch = { shown ->
            val end = password.selectionEnd
            password.inputType =
                InputType.TYPE_CLASS_TEXT or
                    if (shown) InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD
                    else InputType.TYPE_TEXT_VARIATION_PASSWORD
            password.setSelection(end)
        }
        note.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
        note.setTextColor(if (palette.isBright) 0xFFC5221F.toInt() else 0xFFFF8A80.toInt())
        note.text = error
        join.setText(R.string.henshin_wifi_join)
        join.setOnClickListener { submit() }
        check()
        val first = if (network == null) name else password
        first.requestFocus()
        first.postDelayed({ keyboard()?.showSoftInput(first, 0) }, KEYBOARD_MS)
    }

    private fun keyboard() = context.getSystemService(InputMethodManager::class.java)

    private fun check() {
        val length = password.length()
        join.isEnabled =
            if (network == null) name.text.isNotBlank() && (length == 0 || length >= SHORTEST)
            // Old networks have shorter ones.
            else length >= SHORTEST || length in OLD
    }

    private fun submit() {
        if (leaving) return
        onJoin(name.text.toString(), password.text.toString())
        leave()
    }

    override fun onRoom(bottom: Int) =
        requireViewById<View>(R.id.henshin_wifi_form)
            .updatePadding(
                bottom = bottom + (16 * context.resources.displayMetrics.density).toInt()
            )

    private companion object {
        const val SHORTEST = 8
        val OLD = setOf(5)
        const val KEYBOARD_MS = 320L
    }
}
