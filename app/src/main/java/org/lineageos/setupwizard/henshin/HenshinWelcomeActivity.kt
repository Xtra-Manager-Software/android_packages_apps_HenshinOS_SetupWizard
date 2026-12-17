/*
 * SPDX-FileCopyrightText: 2026 Gustyx-Power
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lineageos.setupwizard.henshin

import android.animation.ValueAnimator
import android.app.admin.DevicePolicyManager
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.util.Log
import android.view.View
import android.view.animation.LinearInterpolator
import android.view.animation.PathInterpolator
import android.widget.TextView
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.ActivityResult
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.updatePadding
import java.util.Locale
import kotlin.math.PI
import kotlin.math.sin
import org.lineageos.setupwizard.ACTION_EMERGENCY_DIAL
import org.lineageos.setupwizard.R
import org.lineageos.setupwizard.base.SubBaseActivity
import org.lineageos.setupwizard.system.DeviceInfoActivity
import org.lineageos.setupwizard.util.SetupWizardUtils

/**
 * The opening screen. The parts of the letter come together over a dark planet, a greeting melts
 * from one language into the next, and a swipe lifts the planet until its rim is where the next
 * page has it.
 */
class HenshinWelcomeActivity : SubBaseActivity() {
    private class Greeting(val tag: String, val hello: String, val hint: String) {
        val language = if (tag == "zh") "zh-Hans" else Locale(tag).toLanguageTag()
    }

    private val handler = Handler(Looper.getMainLooper())
    private val pull by lazy { requireViewById<HenshinPullLayout>(R.id.henshin_pull) }
    private val sky by lazy { requireViewById<HenshinSkyView>(R.id.henshin_sky) }
    private val mark by lazy { requireViewById<HenshinMarkView>(R.id.henshin_mark) }
    private val wordmark by lazy { requireViewById<HenshinWordmarkView>(R.id.henshin_wordmark) }
    private val greeting by lazy { requireViewById<HenshinGreetingView>(R.id.henshin_greeting) }
    private val lift by lazy { requireViewById<HenshinLiftButton>(R.id.henshin_lift) }
    private val hint by lazy { requireViewById<TextView>(R.id.henshin_hint) }
    private val chips by lazy { requireViewById<View>(R.id.henshin_chips) }

    private lateinit var greetings: List<Greeting>
    private var current = 0
    private var left = 0
    private var top = 0
    private var entrance: ValueAnimator? = null
    private var swaying: ValueAnimator? = null
    private var taps = 0
    private var toast: Toast? = null
    private var leaving = false

    private val nextGreeting = Runnable { greetNext() }
    private val forgetTaps = Runnable { taps = 0 }

    override val layoutResId = R.layout.henshin_welcome
    override val titleResId = -1

    override fun onStartSubactivity() = Unit

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // A phone of an organization, also one whose setup was interrupted, needs the screen that
        // knows about it.
        if (isManagedSetup()) {
            finishAction(RESULT_MANAGED_SETUP)
            return
        }
        onSetupStart()
        title = getString(R.string.henshin_welcome_title)
        HenshinPageActivity.reached = 0f
        onBackPressedDispatcher.addCallback(
            this,
            object : OnBackPressedCallback(true) {
                override fun handleOnBackPressed() = pull.reset(animate = true)
            },
        )
        greetings = greetings()
        window.isNavigationBarContrastEnforced = false
        WindowCompat.getInsetsController(window, window.decorView).apply {
            isAppearanceLightStatusBars = false
            isAppearanceLightNavigationBars = false
        }
        ViewCompat.setOnApplyWindowInsetsListener(requireViewById(R.id.henshin_frame)) { view, all
            ->
            val bars =
                all.getInsets(
                    WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout()
                )
            view.updatePadding(bars.left, bars.top, bars.right, bars.bottom)
            top = bars.top
            WindowInsetsCompat.CONSUMED
        }

        requireViewById<View>(R.id.henshin_emergency).apply {
            visibility =
                if (SetupWizardUtils.hasTelephony(this@HenshinWelcomeActivity)) View.VISIBLE
                else View.INVISIBLE
            setOnClickListener { startSubactivity(Intent(ACTION_EMERGENCY_DIAL)) }
        }
        requireViewById<View>(R.id.henshin_accessibility).setOnClickListener {
            startSubactivity(Intent(ACTION_ACCESSIBILITY_SETTINGS))
        }
        requireViewById<View>(R.id.henshin_info).setOnClickListener {
            startActivity(Intent(this, DeviceInfoActivity::class.java))
        }
        mark.setOnClickListener { countTap() }
        lift.setOnClickListener { pull.complete() }
        greeting.text = greetings[0].hello
        hint.text = greetings[0].hint
        hint.useWideFont(weight = 420, width = 106)
        pull.onPull = ::follow
        pull.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> follow(pull.pull) }
        pull.onComplete = ::leave
        pull.onTouch = ::wake

        if (savedInstanceState == null && ValueAnimator.areAnimatorsEnabled()) appear()
    }

    override fun onResume() {
        super.onResume()
        if (isFinishing) return
        if (leaving) {
            // Back from the next page: the planet sinks again.
            leaving = false
            pull.reset(animate = true)
        }
        wake()
    }

    override fun onPause() {
        super.onPause()
        rest()
    }

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        entrance?.cancel()
        super.onDestroy()
    }

    /** Coming back from the emergency dialer or the accessibility settings changes nothing here. */
    override fun onSubactivityResult(activityResult: ActivityResult) = Unit

    private fun appear() {
        val parts = listOf(chips, greeting, lift, hint)
        parts.forEach { it.alpha = 0f }
        entrance =
            ValueAnimator.ofFloat(0f, 1f).apply {
                duration = ENTRANCE_MS
                interpolator = LinearInterpolator()
                addUpdateListener { animator ->
                    val at = animator.animatedValue as Float
                    fun part(from: Float, to: Float) =
                        EASE.getInterpolation(((at - from) / (to - from)).coerceIn(0f, 1f))
                    sky.glow = part(0f, .45f)
                    sky.stars = part(.1f, .7f)
                    mark.formed = ((at - .08f) / .56f).coerceIn(0f, 1f)
                    wordmark.written = part(.54f, .88f)
                    if (pull.pull == 0f) parts.forEach { it.alpha = part(.74f, 1f) }
                }
                start()
            }
        sky.glow = 0f
        sky.stars = 0f
        mark.formed = 0f
        wordmark.written = 0f
    }

    /** Everything that moves by itself, for a while. Then the screen comes to rest. */
    private fun wake() {
        left = greetings.size * ROUNDS
        mark.circle(true)
        lift.invite(true)
        if (swaying == null && ValueAnimator.areAnimatorsEnabled()) {
            swaying =
                ValueAnimator.ofFloat(0f, 1f).apply {
                    duration = SWAY_MS
                    repeatCount = ValueAnimator.INFINITE
                    interpolator = LinearInterpolator()
                    addUpdateListener {
                        // The sky is the largest surface, so it moves at half the frame rate.
                        if (skip()) return@addUpdateListener
                        val turn = (it.animatedValue as Float) * 2 * PI
                        sky.focus = .5f + .17f * sin(turn).toFloat()
                    }
                    start()
                }
        }
        handler.removeCallbacks(nextGreeting)
        handler.postDelayed(nextGreeting, if (entrance?.isRunning == true) FIRST_MS else HOLD_MS)
    }

    private var odd = false

    private fun skip(): Boolean {
        odd = !odd
        return odd
    }

    private fun rest() {
        handler.removeCallbacks(nextGreeting)
        mark.circle(false)
        lift.invite(false)
        swaying?.cancel()
        swaying = null
    }

    private fun greetNext() {
        if (pull.pull > 0f) {
            handler.postDelayed(nextGreeting, HOLD_MS)
            return
        }
        if (--left <= 0 && current == 0) {
            rest()
            return
        }
        current = (current + 1) % greetings.size
        val next = greetings[current]
        greeting.morphTo(next.hello)
        if (ValueAnimator.areAnimatorsEnabled()) {
            hint
                .animate()
                .alpha(0f)
                .setDuration(260)
                .withEndAction {
                    hint.text = next.hint
                    if (pull.pull == 0f) hint.animate().alpha(1f).setDuration(360).start()
                }
                .start()
        } else {
            hint.text = next.hint
        }
        handler.postDelayed(nextGreeting, HOLD_MS)
    }

    /** [value] is how far the planet has been lifted. */
    private fun follow(value: Float) {
        if (sky.height == 0) return
        if (value > 0f) {
            entrance?.end()
            hint.animate().cancel()
            hint.text = greetings[current].hint
        }
        val rise = value * value * (3 - 2 * value)
        val end = HenshinPageActivity.restingHorizon(sky, top)
        sky.horizon = HORIZON + (end - HORIZON) * rise
        sky.stars = 1f - value

        // The mark shrinks into the place it has in the bar of the pages.
        val bar = requireViewById<View>(R.id.henshin_mark_target)
        val scale = 1f + (bar.width.toFloat() / mark.width - 1f) * rise
        mark.scaleX = scale
        mark.scaleY = scale
        val home = wordmark.top - MARK_OVER_DP * resources.displayMetrics.density
        val goal = bar.top + bar.height / 2f - mark.top - mark.height / 2f
        mark.translationY = home + (goal - home) * rise
        mark.wide = 1f + .5f * rise

        val up = -value * 90 * resources.displayMetrics.density
        wordmark.translationY = up
        greeting.translationY = up
        lift.translationY = up * 2.2f
        if (entrance?.isRunning == true) return
        val fade = (1f - value * 2.6f).coerceIn(0f, 1f)
        listOf(wordmark, greeting, chips, hint).forEach { it.alpha = fade }
        lift.alpha = (1f - value * 1.5f).coerceIn(0f, 1f)
    }

    private fun leave() {
        if (leaving) return
        leaving = true
        rest()
        // Whoever begins at a greeting probably understands it.
        HenshinLocaleActivity.heard = greetings[current].language
        onNextPressed()
    }

    override fun onNextPressed() {
        if (!HenshinPreview.next(this)) nextAction(RESULT_OK)
    }

    /** Six taps on the mark read the code of an organization, as on the screen this replaces. */
    private fun countTap() {
        taps++
        handler.removeCallbacks(forgetTaps)
        handler.postDelayed(forgetTaps, TAP_MS)
        val missing = TAPS - taps
        toast?.cancel()
        when {
            missing <= 0 -> {
                taps = 0
                if (!HenshinPreview.next(this)) nextAction(RESULT_START_QR)
            }
            taps >= TAPS / 2 ->
                toast =
                    Toast.makeText(
                            this,
                            resources.getQuantityString(
                                R.plurals.henshin_qr_taps,
                                missing,
                                missing,
                            ),
                            Toast.LENGTH_SHORT,
                        )
                        .also { it.show() }
        }
    }

    private fun isManagedSetup(): Boolean {
        if (Settings.Secure.getInt(contentResolver, DPC_DOWNLOADED, 0) == 1) return true
        return runCatching {
                getSystemService(DevicePolicyManager::class.java).userProvisioningState !=
                    DevicePolicyManager.STATE_USER_UNMANAGED
            }
            .onFailure { Log.w(TAG, "Could not read the provisioning state", it) }
            .getOrDefault(false)
    }

    /** The language of the system comes first and is the one the screen rests on. */
    private fun greetings(): List<Greeting> {
        val own =
            Greeting(
                resources.configuration.locales[0].language,
                getString(R.string.henshin_hello),
                getString(R.string.henshin_lift_hint),
            )
        return listOf(own) + WORLD.filter { it.tag != own.tag && it.hello != own.hello }
    }

    override fun applyForwardTransition() = fade(OVERRIDE_TRANSITION_OPEN)

    private companion object {
        const val TAG = "HenshinWelcome"
        const val ACTION_ACCESSIBILITY_SETTINGS = "android.settings.ACCESSIBILITY_SETTINGS_FOR_SUW"

        /** Results of the welcome action in wizard_script.xml. */
        const val RESULT_START_QR = 101
        const val RESULT_MANAGED_SETUP = 130
        const val DPC_DOWNLOADED = "managed_provisioning_dpc_downloaded"

        const val HORIZON = .775f
        /** The room for the mark over the wordmark, as in the layout. */
        const val MARK_OVER_DP = 186f
        const val ENTRANCE_MS = 3600L
        const val FIRST_MS = 5600L
        const val HOLD_MS = 2700L
        const val SWAY_MS = 14000L
        const val ROUNDS = 3
        const val TAPS = 6
        const val TAP_MS = 1500L
        val EASE = PathInterpolator(.2f, .8f, .2f, 1f)

        val WORLD =
            listOf(
                Greeting("in", "Halo", "Geser ke atas untuk mulai"),
                Greeting("en", "Hello", "Swipe up to begin"),
                Greeting("ja", "こんにちは", "上にスワイプして開始"),
                Greeting("es", "Hola", "Desliza hacia arriba para empezar"),
                Greeting("ar", "مرحبًا", "مرّر سريعًا للأعلى للبدء"),
                Greeting("ko", "안녕하세요", "위로 스와이프하여 시작"),
                Greeting("fr", "Bonjour", "Balayez vers le haut pour commencer"),
                Greeting("hi", "नमस्ते", "शुरू करने के लिए ऊपर स्वाइप करें"),
                Greeting("zh", "你好", "向上滑动即可开始"),
                Greeting("pt", "Olá", "Deslize para cima para começar"),
                Greeting("ru", "Привет", "Проведите вверх, чтобы начать"),
                Greeting("vi", "Xin chào", "Vuốt lên để bắt đầu"),
            )
    }
}
