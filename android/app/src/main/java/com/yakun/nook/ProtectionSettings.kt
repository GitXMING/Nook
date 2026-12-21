package com.yakun.nook

import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey

private val pixelShift = booleanPreferencesKey("pixel_shift_enabled")
private val idleDim = booleanPreferencesKey("idle_dim_enabled")
private val dimMinutes = intPreferencesKey("idle_dim_minutes")
private val dimPercent = intPreferencesKey("idle_dim_percent")

data class ProtectionSettings(
    val pixelShiftEnabled: Boolean = true,
    val idleDimEnabled: Boolean = false,
    val idleDimMinutes: Int = 30,
    val idleDimPercent: Int = 30,
    val invalidPixelShift: Boolean = false,
    val invalidIdleDim: Boolean = false,
    val saveFailed: Boolean = false,
) {
    companion object {
        val minuteOptions = listOf(5, 15, 30, 60)
        val percentOptions = listOf(20, 30, 50, 70)
    }
}

sealed interface ProtectionChange {
    data class PixelShift(val enabled: Boolean) : ProtectionChange
    data class IdleDim(val enabled: Boolean) : ProtectionChange
    data class Minutes(val value: Int) : ProtectionChange
    data class Percent(val value: Int) : ProtectionChange
}

internal fun Preferences.protectionSettings(): ProtectionSettings {
    // Read untyped values to isolate a malformed field from the other switch.
    val values = asMap()
    val defaults = ProtectionSettings()
    val shift = values[pixelShift] ?: defaults.pixelShiftEnabled
    val dim = values[idleDim] ?: defaults.idleDimEnabled
    val minutes = values[dimMinutes] ?: defaults.idleDimMinutes
    val percent = values[dimPercent] ?: defaults.idleDimPercent
    val validMinutes = minutes is Int && minutes in ProtectionSettings.minuteOptions
    val validPercent = percent is Int && percent in ProtectionSettings.percentOptions
    val invalidDim = dim !is Boolean || !validMinutes || !validPercent
    return ProtectionSettings(
        pixelShiftEnabled = shift == true,
        idleDimEnabled = dim == true && !invalidDim,
        idleDimMinutes = if (validMinutes) minutes else defaults.idleDimMinutes,
        idleDimPercent = if (validPercent) percent else defaults.idleDimPercent,
        invalidPixelShift = shift !is Boolean,
        invalidIdleDim = invalidDim,
    )
}

internal fun MutablePreferences.changeProtection(change: ProtectionChange) {
    when (change) {
        is ProtectionChange.PixelShift -> this[pixelShift] = change.enabled
        is ProtectionChange.IdleDim -> {
            val current = protectionSettings()
            if (current.invalidIdleDim) {
                // Re-enabling confirms the replacement values shown in Settings.
                this[dimMinutes] = current.idleDimMinutes
                this[dimPercent] = current.idleDimPercent
            }
            this[idleDim] = change.enabled
        }
        is ProtectionChange.Minutes -> this[dimMinutes] = change.value
        is ProtectionChange.Percent -> this[dimPercent] = change.value
    }
}
