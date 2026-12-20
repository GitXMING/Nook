package com.yakun.nook

import android.os.BatteryManager

data class ChargeLimits(val start: Int = 40, val stop: Int = 80) {
    private companion object {
        const val MIN_PERCENT = 10
        const val MAX_PERCENT = 95
        const val STEP = 5
        const val MIN_GAP = 10
    }

    init {
        require(
            start in MIN_PERCENT..MAX_PERCENT && stop in MIN_PERCENT..MAX_PERCENT &&
                start % STEP == 0 && stop % STEP == 0 && stop - start >= MIN_GAP
        ) { "充电范围无效，请核对开始和停止电量" }
    }

    val startOptions get() = MIN_PERCENT..(stop - MIN_GAP) step STEP
    val stopOptions get() = (start + MIN_GAP)..MAX_PERCENT step STEP
}

sealed interface ChargeAction {
    data object CheckRoot : ChargeAction
    data object Enable : ChargeAction
    data object Disable : ChargeAction
    data class Limits(val limits: ChargeLimits) : ChargeAction

    sealed class Status(val label: String) : ChargeAction
    data object Recheck : Status("重新检查")
    data object Verify : Status("继续验证")
    data object Recover : Status("重试恢复")
}

enum class RootStatus(val label: String) {
    Unchecked("未检查"), Previous("上次已授权"), Checking("正在检查"), Granted("已授权"),
    Manager("请在管理器中授权"), Denied("未获授权"), Unavailable("Root 不可用")
}

enum class RootManager(val packageName: String) {
    KernelSuNext("com.rifsxd.ksunext"), Magisk("com.topjohnwu.magisk")
}

enum class ChargePhase(val busy: Boolean = false) {
    Unchecked(busy = true), Starting(busy = true), Off, Checking(busy = true), Monitoring,
    Preparing(busy = true), Verifying(busy = true), Paused, Restoring(busy = true), Closing(busy = true),
    Waiting, Rejected, Failed
}

data class ChargeState(
    val phase: ChargePhase = ChargePhase.Unchecked,
    val limits: ChargeLimits? = null,
    internal val status: String = "正在检查充电设置",
    val enabled: Boolean = false,
    val root: RootStatus = RootStatus.Unchecked,
    val manager: RootManager? = null,
    internal val offNotSaved: Boolean = false,
    internal val verifiedDriverId: String? = null,
    internal val candidateId: String? = null,
    internal val restorePending: Boolean = false,
) {
    val message get() = if (offNotSaved) "$status。关闭设置未保存，下次打开可能重新启用" else status
    private val ready get() = (phase == ChargePhase.Off || phase == ChargePhase.Rejected || phase == ChargePhase.Failed) &&
        (root == RootStatus.Granted || root == RootStatus.Previous)
    val canCheckRoot get() = !phase.busy && root != RootStatus.Checking && root != RootStatus.Granted
    val canEnable get() = !enabled && ready && limits != null && !restorePending &&
        (candidateId != null || phase == ChargePhase.Off && verifiedDriverId != null)
    val canDisable get() = enabled
    val canEditLimits get() = enabled && limits != null &&
        (phase == ChargePhase.Monitoring || phase == ChargePhase.Paused || phase == ChargePhase.Waiting && !restorePending)

    internal val statusAction: ChargeAction.Status?
        get() = when {
            !ready -> null
            restorePending -> ChargeAction.Recover
            limits == null || canEnable -> null
            candidateId != null -> ChargeAction.Verify
            else -> ChargeAction.Recheck
        }
}

enum class BatteryIndicator(val label: String) {
    Error("充电管理异常"), Restoring("正在恢复系统充电"), Paused("已暂停充电"), Charging("充电中"),
    Full("已充满"), Plugged("已接电源"), Battery("")
}

internal data class Battery(val percent: Int?, val source: Int, val status: Int, val health: Int) {
    val plugged get() = source > 0
    val wired get() = source == BatteryManager.BATTERY_PLUGGED_USB || source == BatteryManager.BATTERY_PLUGGED_AC
    val charging get() = wired && status == BatteryManager.BATTERY_STATUS_CHARGING
}
