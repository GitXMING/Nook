package com.yakun.nook

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.os.BatteryManager
import android.os.Build
import android.os.SystemClock
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import java.io.IOException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

class ChargeControlService : Service() {
    companion object {
        const val OPEN_SETTINGS = "com.yakun.nook.CHARGING_SETTINGS"
        private const val CHECK_ROOT = "check_root"
        private const val RECHECK = "recheck"
        private const val VERIFY = "verify"
        private const val RECOVER = "recover"
        private const val ENABLE = "enable"
        private const val DISABLE = "disable"
        private const val RESUME = "resume"
        private const val LIMITS = "limits"
        private const val EXTRA_START_PERCENT = "start"
        private const val EXTRA_STOP_PERCENT = "stop"
        private const val CHANNEL = "charge"
        private const val NOTIFICATION = 2
        private const val HEARTBEAT_MILLIS = 30_000L
        private const val RECHARGE_MILLIS = 15_000L
        private const val MAX_RETRIES = 2

        // Process-local results survive Activity and Service recreation. Only an active
        // service owns a device, a guard or a pipe to root.
        private val snapshot = MutableStateFlow(ChargeState())
        private val reading = MutableStateFlow<Battery?>(null)
        internal val state = snapshot.asStateFlow()
        internal val battery = reading.asStateFlow()
        private var pending: ChargeRestore? = null
        private var dispatchedCommand: String? = null

        internal fun load(saved: Preferences) {
            if (state.value.phase != ChargePhase.Unchecked) return
            try {
                pending = saved.chargeRestore()
                val enabled = saved[chargeControlEnabled] == true
                val root = if (saved[chargeRootVerified] == true) RootStatus.Previous else RootStatus.Unchecked
                val verified = saved.driverId(chargeVerifiedDriver)
                val resume = pending != null || enabled && verified != null
                snapshot.value = ChargeState(
                    phase = if (resume) ChargePhase.Starting else ChargePhase.Off,
                    status = when {
                        resume -> "正在读取充电状态"
                        enabled -> "需要重新检查并验证充电接口"
                        else -> "由系统控制充电"
                    },
                    enabled = enabled, root = root, limits = saved.chargeLimits(),
                    verifiedDriverId = verified, restorePending = pending != null,
                )
            } catch (error: IllegalArgumentException) {
                invalidSettings(requireNotNull(error.message))
            } catch (_: ClassCastException) {
                invalidSettings("充电设置格式无效")
            }
        }

        private fun invalidSettings(message: String) {
            // A valid restore record still takes precedence over a malformed threshold.
            val phase = if (pending == null) ChargePhase.Failed else ChargePhase.Starting
            snapshot.value = ChargeState(phase = phase, status = message, restorePending = pending != null)
        }

        // DataStore and the first visible Activity can arrive in either order.
        // Re-entering the Activity must not disturb an existing pause or recheck root.
        internal fun onVisible(context: Context, fromRootManager: Boolean) {
            if (state.value.phase == ChargePhase.Starting) dispatch(context, RESUME)
            else if (fromRootManager) dispatch(context, CHECK_ROOT)
        }

        fun notificationsVisible(context: Context): Boolean {
            val manager = requireNotNull(context.getSystemService(NotificationManager::class.java))
            return manager.areNotificationsEnabled() &&
                manager.getNotificationChannel(CHANNEL)?.importance != NotificationManager.IMPORTANCE_NONE
        }

        private fun accepts(command: String): Boolean {
            val current = state.value
            return when (command) {
                CHECK_ROOT -> current.canCheckRoot
                RECHECK -> current.statusAction == ChargeAction.Recheck
                VERIFY -> current.statusAction == ChargeAction.Verify
                RECOVER -> current.statusAction == ChargeAction.Recover
                ENABLE -> current.canEnable
                RESUME -> current.phase == ChargePhase.Starting
                LIMITS -> current.canEditLimits
                DISABLE -> current.canDisable
                else -> false
            }
        }

        internal fun request(context: Context, action: ChargeAction) {
            when (action) {
                ChargeAction.CheckRoot -> dispatch(context, CHECK_ROOT)
                ChargeAction.Recheck -> dispatch(context, RECHECK)
                ChargeAction.Verify -> dispatch(context, VERIFY)
                ChargeAction.Recover -> dispatch(context, RECOVER)
                ChargeAction.Enable -> dispatch(context, ENABLE)
                ChargeAction.Disable -> dispatch(context, DISABLE)
                is ChargeAction.Limits -> dispatch(context, LIMITS, action.limits)
            }
        }

        private fun dispatch(context: Context, command: String, limits: ChargeLimits? = null) {
            if (!accepts(command) || dispatchedCommand == command) return
            if (dispatchedCommand != null && command != DISABLE) return
            val intent = Intent(context, ChargeControlService::class.java).setAction(command)
            if (limits != null) {
                intent.putExtra(EXTRA_START_PERCENT, limits.start)
                intent.putExtra(EXTRA_STOP_PERCENT, limits.stop)
            }
            try {
                context.startService(intent)
                if (command != LIMITS) dispatchedCommand = command
            } catch (_: IllegalStateException) {
                snapshot.value = state.value.copy(status = "充电服务需要在应用前台启动")
            } catch (_: SecurityException) {
                snapshot.value = state.value.copy(status = "系统禁止启动充电服务")
            }
        }
    }

    private val scope = CoroutineScope(Dispatchers.Main.immediate + Job())
    private val control = Mutex()
    private var device: ChargeDevice? = null
    private var guard: ChargeGuard? = null
    private var observer: Job? = null
    private var watch: Job? = null
    private var recheck: Job? = null
    private var verificationSource = 0
    private var waitingForInput = false
    private var waitCount = 0
    private var recoveryRetries = 0
    private var lastHeartbeatMillis = 0L
    private var closing = false
    private val closeRequested get() = closing || dispatchedCommand == DISABLE
    private var foreground = false
    private var lastStartId = 0
    private var queuedOperations = 0
    private val notifications by lazy { requireNotNull(getSystemService(NotificationManager::class.java)) }
    private val limits get() = checkNotNull(state.value.limits)
    private val unverified get() = state.value.verifiedDriverId == null
    private val wake = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            serial {
                if (observer != null && !closing) evaluate(waking = true)
            }
        }
    }

    override fun onBind(intent: Intent) = null

    override fun onStartCommand(intent: Intent, flags: Int, startId: Int): Int {
        lastStartId = startId
        val command = requireNotNull(intent.action)
        val requested = command == dispatchedCommand
        if (requested || command == DISABLE) dispatchedCommand = null
        when (command) {
            CHECK_ROOT, RECHECK, VERIFY, RECOVER, ENABLE, RESUME -> if (requested && accepts(command) && !closing) {
                val needsControl = command == ENABLE || command == VERIFY || pending != null ||
                    command != RECHECK && state.value.enabled && !unverified
                if (!needsControl || enterForeground()) serial { start(command) }
            }
            DISABLE -> if (!closing) {
                // Invalidate a pause before waiting for the in-flight operation.
                closing = true
                serial { disable() }
            }
            LIMITS -> serial {
                if (foreground && state.value.canEditLimits && !closing) {
                    val next = ChargeLimits(
                        start = intent.getIntExtra(EXTRA_START_PERCENT, -1),
                        stop = intent.getIntExtra(EXTRA_STOP_PERCENT, -1),
                    )
                    dashboardPreferences.edit {
                        it[chargeStartPercent] = next.start
                        it[chargeStopPercent] = next.stop
                    }
                    val oldStart = limits.start
                    snapshot.value = state.value.copy(limits = next)
                    evaluate(previousStart = oldStart)
                }
            }
        }
        stopIfIdle()
        return START_NOT_STICKY
    }

    private fun stopIfIdle() {
        if (queuedOperations == 0 && observer == null && recheck == null && stopSelfResult(lastStartId)) {
            if (foreground) stopForeground(STOP_FOREGROUND_REMOVE)
            foreground = false
        }
    }

    private fun serial(block: suspend () -> Unit) {
        queuedOperations++
        scope.launch {
            control.withLock {
                try {
                    block()
                } catch (error: IOException) {
                    fail(error)
                }
                queuedOperations--
                stopIfIdle()
            }
        }
    }

    private suspend fun recordRoot(result: RootStatus) {
        val manager = if (result == RootStatus.Granted) null else RootManager.entries.firstOrNull {
            try {
                packageManager.getApplicationInfo(it.packageName, 0).enabled
            } catch (_: PackageManager.NameNotFoundException) {
                false
            }
        }
        val status = if (result == RootStatus.Unavailable && manager != null) RootStatus.Manager else result
        snapshot.value = state.value.copy(root = status, manager = manager)
        // With a pending pause, save the verified grant in clearPending. Disk
        // failure must never prevent the driver from being released first.
        if (status == RootStatus.Granted && pending != null) return
        dashboardPreferences.edit {
            if (status == RootStatus.Granted) it[chargeRootVerified] = true else it.remove(chargeRootVerified)
        }
    }

    private suspend fun start(command: String) {
        publish(ChargePhase.Checking, "正在读取充电状态")
        if (command == ENABLE) {
            dashboardPreferences.edit { it[chargeControlEnabled] = true }
            snapshot.value = state.value.copy(enabled = true, offNotSaved = false)
        }
        if (closeRequested) return
        if (state.value.root != RootStatus.Granted) {
            snapshot.value = state.value.copy(root = RootStatus.Checking)
            recordRoot(ChargeGuard.checkRoot())
        }
        if (closeRequested) return
        if (state.value.root != RootStatus.Granted) {
            reportFailure("需要 Root 授权")
            return
        }
        if (state.value.limits != null && pending == null && (command == RECHECK || command == CHECK_ROOT && unverified)) {
            val candidate = ChargeDevice.check(this)
            if (closeRequested) return
            if (!unverified) dashboardPreferences.edit { it.remove(chargeVerifiedDriver) }
            snapshot.value = state.value.copy(verifiedDriverId = null, candidateId = candidate.driverId)
            publish(ChargePhase.Off, "已识别充电接口，等待验证")
            return
        }
        // Only a deliberate start may turn an announced candidate into a live session.
        if (unverified && (command == ENABLE || command == VERIFY)) {
            device = ChargeDevice.check(this, checkNotNull(state.value.candidateId))
        }
        evaluate()
    }

    private suspend fun recoverPending() {
        val record = pending ?: return
        publish(ChargePhase.Restoring, "正在恢复系统充电")
        ChargeDevice.recover(this, record)
        clearPending()
    }

    private suspend fun saveOff() {
        val failed = try {
            dashboardPreferences.edit { it[chargeControlEnabled] = false }
            false
        } catch (_: IOException) {
            true
        }
        snapshot.value = state.value.copy(offNotSaved = failed)
    }

    private suspend fun disable() {
        try {
            if (state.value.phase == ChargePhase.Unchecked) load(dashboardPreferences.data.first())
            snapshot.value = state.value.copy(enabled = false)
            publish(ChargePhase.Closing, "正在关闭自动控制")
            stopMonitoring()
            // A notification can cold-start the service, or DISABLE can replace
            // RESUME before delivery. Only outstanding recovery needs foreground.
            if (pending != null && !foreground) enterForeground()
            saveOff()
            // Releasing the live guard takes priority over retrying the disk write.
            try {
                if (guard != null) {
                    release()
                } else if (pending != null) {
                    // The user can switch off before Android delivers RESUME.
                    if (state.value.root == RootStatus.Unchecked || state.value.root == RootStatus.Previous) {
                        recordRoot(ChargeGuard.checkRoot())
                    }
                    if (state.value.root == RootStatus.Granted) recoverPending()
                }
            } finally {
                if (state.value.offNotSaved) saveOff()
            }
            inactive()
        } finally {
            closing = false
        }
    }

    private fun inactive() {
        when {
            pending != null -> reportFailure("恢复系统充电需要 Root 授权")
            state.value.limits == null -> reportFailure("充电设置无效")
            state.value.enabled && unverified -> publish(ChargePhase.Off, "需要重新检查并验证充电接口")
            else -> publish(ChargePhase.Off, "由系统控制充电")
        }
    }

    private fun listen() {
        if (observer != null) return
        registerReceiver(wake, IntentFilter(Intent.ACTION_SCREEN_ON))
        observer = scope.launch {
            batteryChanges().distinctUntilChanged().collect { sample ->
                if (sample != reading.value) serial {
                    if (observer != null && !closing) evaluate(change = sample)
                }
            }
        }
    }

    private fun stopMonitoring() {
        recheck?.cancel()
        recheck = null
        if (observer != null) unregisterReceiver(wake)
        observer?.cancel()
        observer = null
        device = null
        reading.value = null
    }

    private fun monitoring(sample: Battery?) {
        waitCount = 0
        val message = when {
            sample?.percent == null -> "正在等待有效电量"
            sample.health != BatteryManager.BATTERY_HEALTH_GOOD -> "等待电池健康状态正常"
            !sample.wired -> "等待接入有线电源"
            unverified && (!sample.charging || sample.percent == 100) -> "等待正常充电后验证"
            unverified && device?.driverId == MTK_DRIVER -> "等待充至 ${limits.stop}% 时验证"
            unverified -> "等待电量高于 ${limits.start}% 后验证"
            else -> "监控中，充至 ${limits.stop}% 时暂停"
        }
        publish(ChargePhase.Monitoring, message)
    }

    private fun publishPaused() {
        publish(ChargePhase.Paused, "已暂停充电，降至 ${limits.start}% 时恢复")
    }

    private fun shouldPause(sample: Battery?): Boolean {
        if (closeRequested || sample?.charging != true || sample.percent == null ||
            sample.health != BatteryManager.BATTERY_HEALTH_GOOD
        ) return false
        if (unverified) {
            if (sample.percent == 100) return false
            if (device?.driverId != MTK_DRIVER) return sample.percent > limits.start
        }
        return sample.percent >= limits.stop
    }

    private suspend fun evaluate(waking: Boolean = false, previousStart: Int? = null, change: Battery? = null) {
        if (closeRequested) return
        if (state.value.phase == ChargePhase.Verifying) {
            // Keep the actual broadcast. A sticky read can already show a reconnected cable.
            val sample = change ?: currentBattery()
            reading.value = sample
            if (!sameSupply(sample) || sample?.percent == null || guard != null && sample.percent <= limits.start) {
                if (guard != null) finishEarly() else interruptVerification("充电条件变化，本次未完成验证")
            }
            return
        }
        recheck?.cancel()
        recheck = null
        val active = guard
        if (active == null && pending != null) recoverPending()
        if (closeRequested) return
        if (!state.value.enabled || state.value.limits == null || device == null && unverified) {
            stopMonitoring()
            inactive()
            return
        }
        if (device == null) device = ChargeDevice.check(this, checkNotNull(state.value.verifiedDriverId))
        if (closeRequested) return
        val sample = currentBattery()
        reading.value = sample
        listen()
        if (active != null) {
            if (sample?.percent == null || sample.percent <= limits.start || unverified && !sample.wired) {
                release()
                if (closeRequested) return
                // Raising the lower limit must release immediately, but it cannot
                // stand in for a natural discharge to that limit.
                if (!unverified) monitoring(sample)
                else if (sample?.percent != null && sample.wired && sample.percent <= (previousStart ?: limits.start)) {
                    observeRecharge(checkNotNull(device))
                } else interruptVerification("首次充放电周期已中断")
            } else {
                if (waking || SystemClock.elapsedRealtime() - lastHeartbeatMillis >= HEARTBEAT_MILLIS) {
                    heartbeat(active)
                }
                if (guard === active) publishPaused()
            }
            return
        }
        if (!shouldPause(sample)) {
            monitoring(sample)
            return
        }
        pauseCharging(checkNotNull(device))
    }

    private suspend fun pauseCharging(authorized: ChargeDevice) {
        publish(ChargePhase.Preparing, "正在准备暂停充电")
        val prepared = authorized.prepare()
        guard = prepared
        if (!closeRequested) {
            val record = ChargeRestore(authorized.bootId, prepared.token, authorized.driverId)
            dashboardPreferences.edit {
                it[chargeRestorePending] = true
                it[chargeRestoreBoot] = record.bootId
                it[chargeRestoreToken] = record.token
                it[chargeRestoreDriver] = authorized.driverId
            }
            pending = record
            snapshot.value = state.value.copy(restorePending = true)
        }
        // Re-read the sticky broadcast after root startup and durable storage, both of
        // which can outlive the battery event that originally triggered this decision.
        val sample = currentBattery()
        reading.value = sample
        if (!shouldPause(sample)) {
            release()
            if (!closeRequested) monitoring(sample)
            return
        }
        if (unverified) {
            verificationSource = checkNotNull(sample).source
            waitingForInput = authorized.suspendsInput
            publish(ChargePhase.Verifying, "正在验证暂停充电")
        }
        if (unverified && authorized.driverId != MTK_DRIVER) {
            val paused = prepared.verify(limits.start)
            release()
            if (closeRequested) return
            if (paused) observeRecharge(authorized) else interruptVerification("充电条件变化，本次未完成验证")
            return
        }
        if (!prepared.pause(limits.stop, first = unverified)) {
            finishEarly()
            return
        }
        waitCount = 0
        if (closeRequested) return
        watchGuard(prepared)
    }

    private fun interruptVerification(message: String) {
        stopMonitoring()
        reportFailure(message)
    }

    // Only input suspension may initially hide power. Once it returns, both
    // broadcasts and active samples must agree with the original wired source.
    private fun sameSupply(sample: Battery?): Boolean {
        if (sample == null) return false
        if (waitingForInput && !sample.plugged) return true
        waitingForInput = false
        return sample.source == verificationSource
    }

    // The guard has already exited and its receipt is cleared. Keep the mutex
    // free for shutdown and accept evidence only for this exact live session.
    private fun observeRecharge(authorized: ChargeDevice) {
        publish(ChargePhase.Verifying, "已解除限制，正在确认恢复充电")
        recheck = scope.launch {
            val manager = requireNotNull(getSystemService(BatteryManager::class.java))
            val deadline = SystemClock.elapsedRealtime() + RECHARGE_MILLIS
            var charging = 0
            var driverResolved = authorized.driverId != MTK_DRIVER
            var verificationFailure: String? = null
            var verificationError: ChargeException? = null
            while (SystemClock.elapsedRealtime() < deadline && charging < 2) {
                delay(1_000L)
                val status = withContext(Dispatchers.IO) {
                    manager.getIntProperty(BatteryManager.BATTERY_PROPERTY_STATUS)
                }
                val sample = currentBattery()
                reading.value = sample
                if (!sameSupply(sample) || sample?.percent == null) break
                if (sample.health != BatteryManager.BATTERY_HEALTH_GOOD) {
                    verificationFailure = "等待电池健康状态正常"
                    break
                }
                if (SystemClock.elapsedRealtime() > deadline) break
                charging = if (sample.charging && status == BatteryManager.BATTERY_STATUS_CHARGING) {
                    charging + 1
                } else 0
            }
            while (authorized.driverId == MTK_DRIVER && charging >= 2 &&
                !driverResolved && verificationFailure == null &&
                SystemClock.elapsedRealtime() < deadline
            ) {
                if (closeRequested) return@launch
                val sample = currentBattery()
                reading.value = sample
                if (!sameSupply(sample) || sample?.percent == null) {
                    verificationFailure = "充电条件变化，本次未完成验证"
                    break
                }
                if (sample.health != BatteryManager.BATTERY_HEALTH_GOOD) {
                    verificationFailure = "等待电池健康状态正常"
                    break
                }
                try {
                    ChargeDevice.check(this@ChargeControlService, MTK_DRIVER)
                    val after = currentBattery()
                    reading.value = after
                    if (!sameSupply(after) || after?.percent == null) {
                        verificationFailure = "充电条件变化，本次未完成验证"
                    } else if (after.health != BatteryManager.BATTERY_HEALTH_GOOD) {
                        verificationFailure = "等待电池健康状态正常"
                    } else {
                        driverResolved = true
                    }
                } catch (error: ChargeException) {
                    if (error.retry != ChargeRetry.Deferred) {
                        verificationError = error
                        break
                    }
                }
                if (!driverResolved && verificationFailure == null) delay(1_000L)
            }
            serial {
                if (closeRequested || device !== authorized) return@serial
                recheck = null
                verificationError?.let { throw it }
                if (charging < 2 || !driverResolved || verificationFailure != null) {
                    interruptVerification(verificationFailure ?: "已解除限制，未能确认恢复充电")
                    return@serial
                }
                if (closeRequested) return@serial
                dashboardPreferences.edit { it[chargeVerifiedDriver] = authorized.driverId }
                snapshot.value = state.value.copy(
                    phase = ChargePhase.Monitoring, verifiedDriverId = authorized.driverId, candidateId = null,
                )
                evaluate()
            }
        }
    }

    private fun watchGuard(prepared: ChargeGuard) {
        if (!unverified) publishPaused()
        watch = scope.launch {
            // The first natural cycle has a receipt but is not yet proven to
            // have stopped charging. Leave the control mutex free for release.
            if (unverified) {
                val paused = try {
                    prepared.awaitPause()
                } catch (error: IOException) {
                    serial { if (guard === prepared && !closeRequested) throw error }
                    return@launch
                }
                serial {
                    if (guard !== prepared || closeRequested) return@serial
                    if (paused) publishPaused() else finishEarly()
                }
                if (!paused) return@launch
            }
            lastHeartbeatMillis = SystemClock.elapsedRealtime()
            launch {
                prepared.waitForDeath()
                serial {
                    if (guard === prepared) finishEarly()
                }
            }
            while (isActive) {
                delay(HEARTBEAT_MILLIS)
                serial {
                    if (guard === prepared && !closing) heartbeat(prepared)
                }
            }
        }
    }

    private suspend fun heartbeat(active: ChargeGuard) {
        if (active.heartbeat()) lastHeartbeatMillis = SystemClock.elapsedRealtime() else finishEarly()
    }

    private suspend fun finishEarly() {
        release()
        if (closeRequested) return
        if (unverified) interruptVerification("首次充放电周期已中断")
        else waitForChange("等待充电状态更新")
    }

    private fun waitForChange(message: String) {
        // Only the timer may retry unresolved recovery. Battery broadcasts must
        // not multiply recovery attempts.
        val phase = if (pending != null) {
            stopMonitoring()
            ChargePhase.Restoring
        } else {
            reading.value = currentBattery()
            listen()
            ChargePhase.Waiting
        }
        publish(phase, message)
        // The tablet can stay in the releasing state for several seconds. External
        // charging policies can also clear without a battery broadcast.
        val delayMillis = when (waitCount) {
            0 -> 2_000L
            1 -> 10_000L
            else -> HEARTBEAT_MILLIS
        }
        waitCount++
        recheck?.cancel()
        recheck = scope.launch {
            delay(delayMillis)
            serial {
                if (state.value.phase == phase && !closing) evaluate()
            }
        }
    }

    private suspend fun clearPending() {
        val current = state.value
        val saveDisabled = !current.enabled && current.offNotSaved
        dashboardPreferences.edit {
            if (current.root == RootStatus.Granted) it[chargeRootVerified] = true
            if (saveDisabled) it[chargeControlEnabled] = false
            it.remove(chargeRestorePending)
            it.remove(chargeRestoreBoot)
            it.remove(chargeRestoreToken)
            it.remove(chargeRestoreDriver)
        }
        snapshot.value = state.value.copy(restorePending = false, offNotSaved = current.offNotSaved && !saveDisabled)
        pending = null
        recoveryRetries = 0
    }

    private suspend fun release() {
        val active = guard ?: return
        // awaitPause and awaitExit consume the same pipe. End the first read
        // before asking the guard to release or draining its final reply.
        watch?.cancelAndJoin()
        watch = null
        guard = null
        publish(ChargePhase.Restoring, "正在恢复系统充电")
        var replyFailure: IOException? = null
        try {
            active.restore()
        } catch (error: IOException) {
            replyFailure = error
        } finally {
            try {
                active.close()
            } catch (error: IOException) {
                replyFailure = error
            }
        }
        // A lost reply does not imply a failed restoration. The final acknowledgement
        // and exit are both required before removing this guard's durable claim.
        try {
            active.awaitExit()
        } catch (error: ChargeException) {
            val record = pending
            if (!error.processExited || record == null) throw error
            // No acknowledgement, but the old process is confirmed dead. The single
            // recovery command rechecks the exclusive lock, boot and root receipt.
            ChargeDevice.recover(this, record)
            replyFailure = error
        }
        if (pending != null) clearPending()
        if (replyFailure != null && !closing) throw replyFailure
    }

    private suspend fun fail(error: IOException) {
        val issue = try {
            release()
            error
        } catch (recovery: IOException) {
            recovery
        }
        val problem = issue as? ChargeException
        val rootFailure = problem?.rootFailure
        if (rootFailure != null) {
            try {
                recordRoot(rootFailure)
            } catch (_: IOException) {
                stopMonitoring()
                reportFailure("需要 Root 授权，无法保存权限状态")
                return
            }
        }
        val current = state.value
        val message = when {
            rootFailure != null -> "需要 Root 授权"
            problem != null -> requireNotNull(problem.message)
            current.root == RootStatus.Denied || current.root == RootStatus.Unavailable ||
                current.root == RootStatus.Manager -> "需要 Root 授权，无法保存权限状态"
            else -> "无法保存充电设置"
        }
        if (!closeRequested && foreground && current.root == RootStatus.Granted &&
            (pending != null || current.enabled && !unverified)
        ) {
            // A storage error has no guard retry policy. Retry it only if a
            // pending pause still needs recovery or its record needs clearing.
            val retry = when {
                pending != null && (problem == null || problem.retry != ChargeRetry.None) &&
                    recoveryRetries < MAX_RETRIES -> {
                    recoveryRetries++
                    true
                }
                pending == null && problem?.retry == ChargeRetry.Deferred -> true
                else -> pending == null && problem?.retry == ChargeRetry.Limited && waitCount < MAX_RETRIES
            }
            if (retry) {
                waitForChange(message)
                return
            }
        }
        stopMonitoring()
        snapshot.value = state.value.copy(candidateId = null)
        reportFailure(message)
    }

    private fun reportFailure(message: String) {
        val alarm = state.value.enabled || pending != null || state.value.limits == null
        snapshot.value = state.value.copy(phase = if (alarm) ChargePhase.Failed else ChargePhase.Rejected, status = message)
    }

    private fun publish(phase: ChargePhase, message: String) {
        snapshot.value = state.value.copy(phase = phase, status = message)
        if (foreground && notifications.areNotificationsEnabled()) {
            notifications.notify(NOTIFICATION, notification())
        }
    }

    private fun enterForeground(): Boolean {
        val channel = NotificationChannel(CHANNEL, "充电管理", NotificationManager.IMPORTANCE_LOW)
        notifications.createNotificationChannel(channel)
        return try {
            startForeground(NOTIFICATION, notification())
            foreground = true
            true
        } catch (_: IllegalStateException) {
            reportFailure("请在应用前台启动充电管理")
            false
        } catch (_: SecurityException) {
            reportFailure("系统禁止启动充电服务，请检查权限")
            false
        }
    }

    private fun notification(): Notification {
        val open = PendingIntent.getActivity(
            this, NOTIFICATION, Intent(this, MainActivity::class.java).setAction(OPEN_SETTINGS), PendingIntent.FLAG_IMMUTABLE,
        )
        val disable = PendingIntent.getService(
            this, NOTIFICATION, Intent(this, ChargeControlService::class.java).setAction(DISABLE), PendingIntent.FLAG_IMMUTABLE,
        )
        val percent = reading.value?.percent?.let { " · $it%" }.orEmpty()
        val builder = Notification.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_nook)
            .setContentTitle("充电管理$percent")
            .setContentText(state.value.message)
            .setContentIntent(open)
            .setOnlyAlertOnce(true)
            .setOngoing(true)
            .addAction(Notification.Action.Builder(null, "关闭充电管理", disable).build())
        if (Build.VERSION.SDK_INT >= 31) builder.setForegroundServiceBehavior(Notification.FOREGROUND_SERVICE_IMMEDIATE)
        return builder.build()
    }

    override fun onDestroy() {
        scope.cancel()
        if (state.value.root == RootStatus.Checking) snapshot.value = state.value.copy(root = RootStatus.Unchecked)
        val interruption = try {
            guard?.close()
            "充电管理已中断"
        } catch (_: IOException) {
            "充电守护连接已断开"
        }
        if (observer != null || device != null || state.value.phase.busy) {
            stopMonitoring()
            reportFailure(interruption)
        }
        super.onDestroy()
    }
}
