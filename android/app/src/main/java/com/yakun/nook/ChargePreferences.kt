package com.yakun.nook

import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import java.util.UUID

internal val chargeControlEnabled = booleanPreferencesKey("charge_control_enabled")
internal val chargeRootVerified = booleanPreferencesKey("charge_root_verified")
internal val chargeStartPercent = intPreferencesKey("charge_start_percent")
internal val chargeStopPercent = intPreferencesKey("charge_stop_percent")
internal val chargeVerifiedDriver = stringPreferencesKey("charge_verified_driver")
internal val chargeRestorePending = booleanPreferencesKey("charge_restore_pending")
internal val chargeRestoreBoot = stringPreferencesKey("charge_restore_boot")
internal val chargeRestoreToken = stringPreferencesKey("charge_restore_token")
internal val chargeRestoreDriver = stringPreferencesKey("charge_restore_driver")

internal const val MTK_DRIVER = "mtk"

// Only an existing two-field receipt from the previous release has no driver.
internal data class ChargeRestore(val bootId: String, val token: String, val driverId: String?)

internal fun Preferences.driverId(key: Preferences.Key<String>) = this[key]?.also {
    require(it.isChargeDriverId()) { "充电接口记录无效，请检查系统充电状态" }
}

internal fun String.canonicalId(): Boolean = try {
    UUID.fromString(this).toString() == this
} catch (_: IllegalArgumentException) {
    false
}

internal fun Preferences.chargeLimits(): ChargeLimits {
    val start = this[chargeStartPercent]
    val stop = this[chargeStopPercent]
    if (start == null && stop == null) return ChargeLimits()
    require(start != null && stop != null) { "充电范围记录不完整" }
    return ChargeLimits(start, stop)
}

internal fun Preferences.chargeRestore(): ChargeRestore? {
    val bootId = this[chargeRestoreBoot]
    val token = this[chargeRestoreToken]
    val driverId = driverId(chargeRestoreDriver)
    val pending = this[chargeRestorePending] == true
    if (!pending && bootId == null && token == null && driverId == null) return null
    require(pending && bootId != null && token != null && bootId.canonicalId() && token.canonicalId()) {
        "充电恢复记录无效，请检查系统充电状态"
    }
    return ChargeRestore(bootId, token, driverId)
}
