package com.yakun.nook

import android.app.KeyguardManager
import android.app.admin.DevicePolicyManager
import android.content.ComponentName
import android.content.Intent
import android.os.Bundle
import android.os.PowerManager
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.compose.runtime.getValue
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import com.yakun.nook.ui.NookApp
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    private val dashboard by viewModels<DashboardViewModel>()

    private val policies by lazy { requireNotNull(getSystemService(DevicePolicyManager::class.java)) }
    private val screenAdmin by lazy { ComponentName(this, ScreenAdmin::class.java) }
    private var wakeRequested = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        // On Android 8.1 SystemUI can restore the navigation bar without resuming the Activity.
        ViewCompat.setOnApplyWindowInsetsListener(window.decorView) { view, insets ->
            if (view.hasWindowFocus() && insets.isVisible(WindowInsetsCompat.Type.navigationBars())) {
                hideSystemBars()
            }
            insets
        }
        // The Activity stays alive when the display sleeps. Only live, selected-host events
        // may wake it. Never interpret an exported launcher intent as a wake request.
        lifecycleScope.launch {
            dashboard.screenEvents.collect { applyScreenEvent(it.awake) }
        }
        setContent {
            val state by dashboard.state.collectAsStateWithLifecycle()
            state?.let {
                NookApp(
                    state = it,
                    onSelect = dashboard::select,
                    onSelectAi = dashboard::selectAi,
                    onTheme = dashboard::changeTheme,
                    onFollow = ::changeScreenPermission,
                    onPair = dashboard.connections::pair,
                    onCancelPairing = dashboard.connections::cancelPairing,
                    onForget = dashboard.connections::forget
                )
            }
        }
    }

    override fun onResume() {
        super.onResume()
        dashboard.setScreenPermission(policies.isAdminActive(screenAdmin))
        if (wakeRequested) {
            wakeRequested = false
            val keyguard = requireNotNull(getSystemService(KeyguardManager::class.java))
            if (!keyguard.isDeviceSecure) keyguard.requestDismissKeyguard(this, null)
        }
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) hideSystemBars()
    }

    private fun hideSystemBars() {
        WindowCompat.getInsetsController(window, window.decorView).apply {
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            hide(WindowInsetsCompat.Type.systemBars())
        }
    }

    override fun onPause() {
        setTurnScreenOn(false)
        super.onPause()
    }

    private fun applyScreenEvent(awake: Boolean) {
        if (!policies.isAdminActive(screenAdmin)) {
            dashboard.setScreenPermission(false)
            return
        }
        if (requireNotNull(getSystemService(PowerManager::class.java)).isInteractive == awake) return
        if (awake) {
            wakeRequested = true
            setTurnScreenOn(true)
            startActivity(Intent(this, MainActivity::class.java))
        } else {
            policies.lockNow()
        }
    }

    private fun changeScreenPermission(enable: Boolean) {
        if (enable) {
            startActivity(Intent(DevicePolicyManager.ACTION_ADD_DEVICE_ADMIN).apply {
                putExtra(DevicePolicyManager.EXTRA_DEVICE_ADMIN, screenAdmin)
                putExtra(DevicePolicyManager.EXTRA_ADD_EXPLANATION, getString(R.string.screen_admin_reason))
            })
        } else {
            dashboard.setScreenPermission(false)
            policies.removeActiveAdmin(screenAdmin)
        }
    }
}
