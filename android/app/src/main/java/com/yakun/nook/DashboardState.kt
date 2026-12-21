package com.yakun.nook

import android.os.BatteryManager
import kotlinx.coroutines.flow.StateFlow

data class DashboardState(
    val hosts: List<Host> = emptyList(),
    val selectedId: String? = null,
    val aiChoices: Map<String, AiChoice> = emptyMap(),
    val theme: String = "midnight",
    val layout: BoardLayout = BoardLayout(),
    val protection: ProtectionSettings = ProtectionSettings(),
    val follow: Boolean = false,
    val batteryPercent: Int? = null,
    val plugged: Boolean = false,
    val batteryStatus: Int = BatteryManager.BATTERY_STATUS_UNKNOWN,
    val charge: ChargeState = ChargeState(),
    val candidates: List<Candidate> = emptyList(),
    val pairing: Pairing? = null,
    val error: String? = null
) {
    val batteryIndicator: BatteryIndicator
        get() = when {
            charge.phase == ChargePhase.Failed || charge.offNotSaved -> BatteryIndicator.Error
            charge.phase == ChargePhase.Restoring -> BatteryIndicator.Restoring
            charge.phase == ChargePhase.Paused -> BatteryIndicator.Paused
            batteryStatus == BatteryManager.BATTERY_STATUS_CHARGING -> BatteryIndicator.Charging
            batteryStatus == BatteryManager.BATTERY_STATUS_FULL -> BatteryIndicator.Full
            plugged -> BatteryIndicator.Plugged
            else -> BatteryIndicator.Battery
        }
}

enum class Transport { USB, WIFI }

data class Candidate(val id: String, val name: String, val transport: Transport)
data class Pairing(val id: String, val name: String, val code: String)

data class Host(
    val id: String,
    val name: String,
    val history: StateFlow<List<Sample>>,
    val transport: Transport? = null,
    val ai: AiSummary? = null,
    val asleep: Boolean = false,
    val offlineLastAt: Long? = null,
) {
    val waitingForSample get() = transport == null && offlineLastAt == null
}

data class Sample(
    val at: Long,
    val cpu: Double?,
    val memoryUsed: Long,
    val memoryTotal: Long,
    val down: Long?,
    val up: Long?
)

data class AiChoice(
    val accountId: String? = null,
    val secondId: String? = null
)

data class AiSummary(
    val source: String,
    val checkedAt: Long?,
    val shareTotal: Boolean,
    val shareProviders: Boolean,
    val shareQuotas: Boolean,
    val total: Usage?,
    val providers: List<ProviderUsage>?,
    val accounts: List<Account>?
)

data class ProviderUsage(val provider: String, val usage: Usage)
data class Account(val id: String, val provider: String, val readAt: Long?, val windows: List<QuotaWindow>?)
data class QuotaWindow(val name: String, val remaining: Double, val resetsAt: Long?)
data class Usage(val totalTokens: Long, val input: Long, val output: Long, val cached: Long, val calls: Long)
