package com.yakun.nook

import android.app.KeyguardManager
import android.app.admin.DevicePolicyManager
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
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
import com.yakun.nook.connection.ScreenEvent
import com.yakun.nook.ui.NookApp
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    private val dashboard by viewModels<DashboardViewModel>()

    private val policies by lazy { requireNotNull(getSystemService(DevicePolicyManager::class.java)) }
    private val screenAdmin by lazy { ComponentName(this, ScreenAdmin::class.java) }
    private var wakeRequested = false
    private val screenOn = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            // A manual wake can stop at the keyguard without resuming this activity.
            dashboard.clearLinkedSleep()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        // Theme-level FLAG_FULLSCREEN prevents adjustResize from reporting IME changes.
        hideSystemBars()
        ViewCompat.setOnApplyWindowInsetsListener(window.decorView) { view, insets ->
            if (insets.isVisible(WindowInsetsCompat.Type.navigationBars())) {
                // Android 8.1 updates visible insets after dispatching this callback.
                view.post {
                    val current = ViewCompat.getRootWindowInsets(view) ?: return@post
                    if (view.hasWindowFocus() && !current.isVisible(WindowInsetsCompat.Type.ime())) {
                        hideSystemBars()
                    }
                }
            }
            insets
        }
        // The Activity stays alive when the display sleeps. Only live, selected-host events
        // may wake it. Never interpret an exported launcher intent as a wake request.
        registerReceiver(screenOn, IntentFilter(Intent.ACTION_SCREEN_ON))
        lifecycleScope.launch { dashboard.screenEvents.collect(::applyScreenEvent) }
        setContent {
            val state by dashboard.state.collectAsStateWithLifecycle()
            state?.let {
                NookApp(
                    state = it,
                    onSelect = dashboard::select,
                    onSelectAi = dashboard::selectAi,
                    onLayout = dashboard::saveLayout,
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
        dashboard.setForeground(true)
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
        dashboard.setForeground(false)
        setTurnScreenOn(false)
        super.onPause()
    }

    override fun onUserLeaveHint() {
        dashboard.clearLinkedSleep()
        wakeRequested = false
        super.onUserLeaveHint()
    }

    override fun onDestroy() {
        unregisterReceiver(screenOn)
        super.onDestroy()
    }

    private fun applyScreenEvent(event: ScreenEvent) {
        if (!policies.isAdminActive(screenAdmin)) {
            dashboard.setScreenPermission(false)
            return
        }
        if (requireNotNull(getSystemService(PowerManager::class.java)).isInteractive == event.awake) return
        if (event.awake) {
            if (wakeRequested) return
            wakeRequested = true
            setTurnScreenOn(true)
            startActivity(Intent(this, MainActivity::class.java))
        } else if (hasWindowFocus()) {
            policies.lockNow()
            dashboard.recordLinkedSleep(event.id)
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
