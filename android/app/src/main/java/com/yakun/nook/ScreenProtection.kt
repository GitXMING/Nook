package com.yakun.nook

import android.database.ContentObserver
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.provider.Settings
import android.view.WindowManager
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

// Owned by one Activity. Input and window callbacks cancel work before dispatching
// the event, even when Compose will not draw another frame until the screen wakes.
internal class ScreenProtection(private val activity: MainActivity) {
    private val power = requireNotNull(activity.getSystemService(PowerManager::class.java))
    private val resolver = activity.contentResolver
    private val modeUri = Settings.System.getUriFor(Settings.System.SCREEN_BRIGHTNESS_MODE)
    private val brightnessUri = Settings.System.getUriFor(Settings.System.SCREEN_BRIGHTNESS)
    private val manualBrightness get() = Settings.System.getString(resolver, Settings.System.SCREEN_BRIGHTNESS_MODE) ==
        Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL.toString()
    private val brightnessChanges = object : ContentObserver(Handler(Looper.getMainLooper())) {
        override fun onChange(selfChange: Boolean, uri: Uri?) {
            if (uri == modeUri || manualBrightness) restartDim()
        }
    }

    var step by mutableIntStateOf(0)
        private set
    var shade by mutableFloatStateOf(0f)
        private set
    var board: ProtectionSettings? = null
        set(value) {
            field = value
            updateWindow()
        }
    var resumed = false
        set(value) {
            field = value
            updateWindow()
        }
    var scrolling = false
        set(value) {
            field = value
            onInput()
        }

    private var active: ProtectionSettings? = null
    private var touching = false
    private val idle get() = !touching && !scrolling
    private var shift: Job? = null
    private var dim: Job? = null
    private var windowDimmed = false

    fun updateWindow() {
        val visible = board?.takeIf { resumed && power.isInteractive }
        // A focusable menu pauses motion at its current position.
        if (visible?.pixelShiftEnabled != true) step = 0
        if (active?.idleDimEnabled == true) resolver.unregisterContentObserver(brightnessChanges)
        active = visible?.takeIf { activity.hasWindowFocus() }
        if (active?.idleDimEnabled == true) {
            resolver.registerContentObserver(modeUri, false, brightnessChanges)
            resolver.registerContentObserver(brightnessUri, false, brightnessChanges)
        }
        onInput(touching = false)
    }

    fun onInput(touching: Boolean = this.touching) {
        this.touching = touching
        shift?.cancel()
        if (idle && active?.pixelShiftEnabled == true) {
            shift = activity.lifecycleScope.launch {
                while (isActive) {
                    delay(30_000L)
                    step++
                }
            }
        }
        restartDim()
    }

    private fun restartDim() {
        dim?.cancel()
        shade = 0f
        if (windowDimmed) {
            setBrightness(WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE)
            windowDimmed = false
        }
        val settings = active ?: return
        if (!idle || !settings.idleDimEnabled) return
        val deadline = SystemClock.elapsedRealtime() + settings.idleDimMinutes * 60_000L
        dim = activity.lifecycleScope.launch {
            delay(deadline - SystemClock.elapsedRealtime())
            val fraction = settings.idleDimPercent / 100f
            val target = if (manualBrightness) dimmedBrightness(activity, fraction) else null
            if (target == null) {
                shade = fraction
            } else {
                setBrightness(target)
                windowDimmed = true
            }
        }
    }

    private fun setBrightness(value: Float) {
        val window = activity.window
        window.attributes = window.attributes.apply { screenBrightness = value }
    }
}
