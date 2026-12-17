/*
 * SPDX-FileCopyrightText: 2026 Gustyx-Power
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lineageos.setupwizard.henshin

import android.content.Context
import android.icu.text.Collator
import android.icu.util.ULocale
import android.os.LocaleList
import android.telephony.SubscriptionManager
import android.telephony.TelephonyManager
import com.android.internal.app.LocaleHelper
import com.android.internal.app.LocaleStore
import com.android.internal.telephony.util.LocaleUtils
import java.util.Locale

/**
 * Languages and regions, kept apart. [LocaleStore] is not safe for several threads, so everything
 * that asks it runs on the one worker of the page. The first answer takes a while.
 */
internal class HenshinLocales(private val context: Context) {
    /** [locale] has a script where the language needs one, and no region. */
    class Language(val locale: Locale) {
        val id: String = locale.toLanguageTag()

        /** In the language itself. */
        val name: String =
            OWN_NAMES[locale.language] ?: LocaleHelper.getDisplayName(locale, locale, true)

        /** In the language of the system, which may have changed since the last call. */
        fun translated(): String = LocaleHelper.getDisplayName(locale, true)
    }

    /** The few for the page itself, without [LocaleStore]: the current one always comes first. */
    fun suggested(current: Language, heard: String?, count: Int): List<Language> =
        (listOfNotNull(heard) + nearby().map(::spokenIn) + WORLD)
            .map { Language(Locale.forLanguageTag(it)) }
            .filter { it.id != current.id }
            .distinctBy { it.id }
            .take(count - 1)
            .let { listOf(current) + it }

    fun languages(): List<Language> =
        LocaleStore.getLevelLocales(context, emptySet(), null, /* translatedOnly= */ true)
            .filterNot { LocaleList.isPseudoLocale(it.locale) }
            // What is spoken nearby comes with its region.
            .map { if (it.locale.country.isEmpty()) it.locale else it.parent }
            .distinct()
            .map(::Language)
            .let { all ->
                val order = Collator.getInstance(Locale.getDefault())
                all.sortedWith { a, b -> order.compare(a.name, b.name) }
            }

    /** In the order of their names in the language itself. */
    fun regions(language: Language): List<Locale> {
        val order = Collator.getInstance(language.locale)
        return LocaleStore.getLevelLocales(
                context,
                emptySet(),
                LocaleStore.getLocaleInfo(language.locale),
                /* translatedOnly= */ true,
            )
            .filterNot { LocaleList.isPseudoLocale(it.locale) }
            .map { it.locale }
            .distinctBy { it.country }
            .sortedWith { a, b -> order.compare(nameOf(a), nameOf(b)) }
    }

    /**
     * The region to begin with: one that was chosen before, the one of the card or the network, and
     * otherwise the one with most of the speakers.
     */
    fun regionFor(language: Language, picked: String?): Locale {
        val regions = regions(language)
        val wanted = listOfNotNull(picked) + nearby() + likely(language.locale).country
        return wanted.firstNotNullOfOrNull { country -> regions.find { it.country == country } }
            ?: regions.firstOrNull()
            ?: language.locale
    }

    fun nameOf(region: Locale): String = LocaleHelper.getDisplayCountry(region, region)

    /** What the card asks for, as in LocaleActivity. */
    fun ofCard(): Locale? {
        val telephony = context.getSystemService(TelephonyManager::class.java) ?: return null
        when (telephony.simState) {
            TelephonyManager.SIM_STATE_PIN_REQUIRED,
            TelephonyManager.SIM_STATE_PUK_REQUIRED -> return null
        }
        val card =
            context
                .getSystemService(SubscriptionManager::class.java)
                ?.activeSubscriptionInfoList
                ?.firstOrNull() ?: return null
        return card.mccString?.toIntOrNull()?.let {
            LocaleUtils.getLocaleFromMccMnc(context, it, null, null)
        } ?: telephony.simLocale
    }

    private fun nearby(): List<String> {
        val telephony = context.getSystemService(TelephonyManager::class.java) ?: return emptyList()
        return listOf(telephony.simCountryIso, telephony.networkCountryIso)
            .filter { !it.isNullOrEmpty() }
            .map { it.uppercase(Locale.ROOT) }
            .distinct()
    }

    private fun spokenIn(country: String) =
        plain(ULocale.addLikelySubtags(ULocale("und", country)).toLocale()).toLanguageTag()

    companion object {
        /** Names that say more than those of ICU, which only has "Indonesia" and "Melayu". */
        private val OWN_NAMES =
            mapOf("in" to "Bahasa Indonesia", "id" to "Bahasa Indonesia", "ms" to "Bahasa Melayu")
        private val WORLD = listOf("id", "en", "zh-Hans", "es", "ar", "hi", "pt", "fr", "ru", "ja")
        /** Languages that the store always names together with their script. */
        private val SCRIPTS =
            setOf("az", "bs", "ff", "kok", "ks", "ku", "kxv", "pa", "sd", "sr", "uz", "yue", "zh")

        private fun likely(locale: Locale): Locale = LocaleHelper.addLikelySubtags(locale)

        /** Without the region, in the way the store names it. */
        fun plain(locale: Locale): Locale {
            val language = Locale.Builder().setLanguage(locale.language).build()
            val script =
                when {
                    locale.language in SCRIPTS -> locale.script.ifEmpty { likely(locale).script }
                    locale.script == likely(language).script -> ""
                    else -> locale.script
                }
            return Locale.Builder().setLocale(language).setScript(script).build()
        }
    }
}
