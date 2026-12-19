package com.yakun.nook

import android.Manifest
import android.app.KeyguardManager
import android.app.admin.DevicePolicyManager
import android.content.ActivityNotFoundException
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.view.MotionEvent
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import com.yakun.nook.connection.ScreenEvent
import com.yakun.nook.ui.NookApp
import kotlinx.coroutines.launch

private const val ROOT_MANAGER_RETURN = "root_manager_return"

class MainActivity : ComponentActivity() {
    private val dashboard by viewModels<DashboardViewModel>()
    private val protection by lazy { ScreenProtection(this) }

    private var chargeSettingsRequestId by mutableIntStateOf(0)
    private var notificationsVisible by mutableStateOf(false)
    private var returningFromRootManager = false
    private val notificationPermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) {
        // Denying notifications does not prevent local control or the required foreground service.
        notificationsVisible = ChargeControlService.notificationsVisible(this)
        dashboard.changeCharge(ChargeAction.Enable)
    }

    private val policies by lazy { requireNotNull(getSystemService(DevicePolicyManager::class.java)) }
    private val screenAdmin by lazy { ComponentName(this, ScreenAdmin::class.java) }
    private var wakeRequested = false
    private val screenChanges = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            // A manual wake can stop at the keyguard without resuming this activity.
            if (intent.action == Intent.ACTION_SCREEN_ON) dashboard.clearLinkedSleep()
            protection.updateWindow()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        returningFromRootManager = savedInstanceState?.getBoolean(ROOT_MANAGER_RETURN) == true
        chargeSettingsRequestId = savedInstanceState?.getInt(ChargeControlService.OPEN_SETTINGS)
            ?: if (intent.action == ChargeControlService.OPEN_SETTINGS) 1 else 0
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
        registerReceiver(screenChanges, IntentFilter(Intent.ACTION_SCREEN_ON).apply {
            addAction(Intent.ACTION_SCREEN_OFF)
        })
        lifecycleScope.launch { dashboard.screenEvents.collect(::applyScreenEvent) }
        setContent {
            val state by dashboard.state.collectAsStateWithLifecycle()
            state?.let {
                NookApp(
                    state = it,
                    protection = protection,
                    onProtection = dashboard::changeProtection,
                    onSelect = dashboard::select,
                    onSelectAi = dashboard::selectAi,
                    onLayout = dashboard::saveLayout,
                    onTheme = dashboard::changeTheme,
                    onFollow = ::changeScreenPermission,
                    chargeSettingsRequestId = chargeSettingsRequestId,
                    notificationsVisible = notificationsVisible,
                    onCharge = ::changeCharge,
                    onOpenManager = ::openRootManager,
                    onPair = dashboard.connections::pair,
                    onCancelPairing = dashboard.connections::cancelPairing,
                    onForget = dashboard.connections::forget
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        // This exported entry point accepts navigation only. Never read control arguments.
        if (intent.action == ChargeControlService.OPEN_SETTINGS) chargeSettingsRequestId++
    }

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putInt(ChargeControlService.OPEN_SETTINGS, chargeSettingsRequestId)
        outState.putBoolean(ROOT_MANAGER_RETURN, returningFromRootManager)
        super.onSaveInstanceState(outState)
    }

    override fun onResume() {
        super.onResume()
        protection.resumed = true
        notificationsVisible = ChargeControlService.notificationsVisible(this)
        dashboard.setScreenPermission(policies.isAdminActive(screenAdmin))
        // Managers can open in a separate task and do not return a permission result.
        dashboard.setForeground(true, fromRootManager = returningFromRootManager)
        returningFromRootManager = false
        if (wakeRequested) {
            wakeRequested = false
            val keyguard = requireNotNull(getSystemService(KeyguardManager::class.java))
            if (!keyguard.isDeviceSecure) keyguard.requestDismissKeyguard(this, null)
        }
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        protection.updateWindow()
        if (hasFocus) hideSystemBars()
    }

    override fun dispatchTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> protection.onInput(touching = true)
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> protection.onInput(touching = false)
        }
        return super.dispatchTouchEvent(event)
    }

    override fun onUserInteraction() {
        // Android calls this before dispatching key presses and mouse events.
        protection.onInput()
        super.onUserInteraction()
    }

    private fun hideSystemBars() {
        WindowCompat.getInsetsController(window, window.decorView).apply {
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            hide(WindowInsetsCompat.Type.systemBars())
        }
    }

    override fun onPause() {
        protection.resumed = false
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
        unregisterReceiver(screenChanges)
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

    private fun changeCharge(action: ChargeAction) {
        if (action == ChargeAction.Enable && Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            dashboard.changeCharge(action)
        }
    }

    private fun openRootManager(manager: RootManager): Boolean {
        if (manager == RootManager.KernelSuNext) {
            // Android can reject the manager's own shortcut from another app.
            val shortcut = Intent("ACTION_SUPERUSER")
                .setClassName(manager.packageName, "com.rifsxd.ksunext.ui.MainActivity")
            if (launchManager(shortcut)) return true
        }
        val launcher = packageManager.getLaunchIntentForPackage(manager.packageName) ?: return false
        return launchManager(launcher)
    }

    private fun launchManager(intent: Intent) = try {
        startActivity(intent)
        returningFromRootManager = true
        true
    } catch (_: ActivityNotFoundException) {
        false
    } catch (_: SecurityException) {
        false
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
