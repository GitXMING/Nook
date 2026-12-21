package com.yakun.nook.ui

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.yakun.nook.BatteryIndicator
import com.yakun.nook.ChargeAction
import com.yakun.nook.ChargeState
import com.yakun.nook.DashboardState
import com.yakun.nook.MTK_DRIVER
import com.yakun.nook.R
import com.yakun.nook.RootManager
import com.yakun.nook.RootStatus

@Composable
internal fun ChargingSettings(
    state: DashboardState,
    notificationsVisible: Boolean,
    onCharge: (ChargeAction) -> Unit,
    onOpenManager: (RootManager) -> Boolean,
) {
    val colors = MaterialTheme.colorScheme
    val charge = state.charge
    val limits = charge.limits
    RootPermission(charge, onOpenManager) { onCharge(ChargeAction.CheckRoot) }
    HorizontalDivider(color = colors.outline)
    val description = when {
        charge.candidateId == MTK_DRIVER -> "首次验证随正常充放电周期进行。"
        charge.candidateId != null -> "首次验证会短暂停充，随后恢复充电。"
        charge.verifiedDriverId != null -> "按电量控制充电，重开 Nook 时自动继续。"
        else -> "本机支持时，可按电量暂停和恢复充电。"
    }
    SettingToggle(
        "自动控制充电", description, charge.enabled,
        enabled = charge.canEnable || charge.canDisable,
    ) { enable ->
        onCharge(if (enable) ChargeAction.Enable else ChargeAction.Disable)
    }
    if (limits != null) {
        HorizontalDivider(color = colors.outline)
        SettingRow("开始充电", "电量降至下限时恢复系统充电。") {
            PercentPicker(limits.start, limits.startOptions, charge.canEditLimits) { start ->
                onCharge(ChargeAction.Limits(limits.copy(start = start)))
            }
        }
        HorizontalDivider(color = colors.outline)
        SettingRow("停止充电", "电量达到上限时暂停充电。") {
            PercentPicker(limits.stop, limits.stopOptions, charge.canEditLimits) { stop ->
                onCharge(ChargeAction.Limits(limits.copy(stop = stop)))
            }
        }
    }
    HorizontalDivider(color = colors.outline)
    Row(
        Modifier.fillMaxWidth().padding(vertical = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val indicator = state.batteryIndicator
        Battery(state.batteryPercent, indicator)
        VerticalDivider(Modifier.padding(horizontal = 12.dp).height(18.dp), color = colors.outlineVariant)
        val status = when (indicator) {
            BatteryIndicator.Charging, BatteryIndicator.Full, BatteryIndicator.Plugged -> "${indicator.label} · ${charge.message}"
            else -> charge.message
        }
        Text(
            status, Modifier.weight(1f).padding(end = 8.dp), fontSize = 16.sp, style = numberStyle,
            color = if (indicator == BatteryIndicator.Error) colors.error else colors.onSurfaceVariant,
        )
        charge.statusAction?.let { action ->
            NookAction(action.label) { onCharge(action) }
        }
    }
    if (charge.enabled && !notificationsVisible) {
        Text("通知已关闭，可在此关闭充电管理", fontSize = 15.sp, color = colors.onSurfaceVariant)
    }
}

@Composable
private fun RootPermission(charge: ChargeState, onOpenManager: (RootManager) -> Boolean, onCheck: () -> Unit) {
    val status = charge.root
    val manager = charge.manager?.takeIf { status == RootStatus.Manager || status == RootStatus.Denied }
    var openManagerOnResult by remember { mutableStateOf(false) }
    var launchFailed by remember(manager) { mutableStateOf(false) }
    // Consume the tap before launch so the automatic check on return cannot reopen the manager.
    if (openManagerOnResult && status != RootStatus.Unchecked && status != RootStatus.Checking) {
        LaunchedEffect(status) {
            openManagerOnResult = false
            if (status == RootStatus.Manager && manager != null) launchFailed = !onOpenManager(manager)
        }
    }
    val description = when (status) {
        RootStatus.Unchecked -> "${status.label}。授权后检查兼容性。"
        RootStatus.Checking -> status.label
        RootStatus.Previous -> "${status.label}。检查或开启时会核实权限。"
        RootStatus.Granted -> "${status.label}。请勿同时使用其他限充工具。"
        RootStatus.Unavailable -> "${status.label}。请确认本机已启用 Root。"
        RootStatus.Manager, RootStatus.Denied -> {
            val name = when (manager) {
                RootManager.KernelSuNext -> "KernelSU Next"
                RootManager.Magisk -> "Magisk"
                null -> "Root 管理器"
            }
            val reason = if (launchFailed) "无法自动打开，请手动进入 $name" else "${status.label}。进入 $name"
            "$reason 的「超级用户」，允许 Nook 后返回。"
        }
    }
    SettingRow("Root 权限", description) {
        if (charge.canCheckRoot && status != RootStatus.Previous) {
            if (manager != null && !launchFailed) {
                NookAction("打开管理器") { launchFailed = !onOpenManager(manager) }
            } else {
                NookAction("申请授权") {
                    openManagerOnResult = status == RootStatus.Unchecked
                    launchFailed = false
                    onCheck()
                }
            }
        }
    }
}

@Composable
private fun PercentPicker(percent: Int, options: IntProgression, editable: Boolean, onSelect: (Int) -> Unit) {
    if (!editable) {
        Label("$percent%", 17, color = MaterialTheme.colorScheme.onSurfaceVariant)
        return
    }
    Picker(
        options.toList(), percent, Modifier.width(72.dp * LocalDensity.current.fontScale.coerceAtLeast(1f)),
        label = { "$it%" }, icon = R.drawable.ic_battery, titleSize = 17,
    ) { if (it != percent) onSelect(it) }
}
