package com.yakun.nook

import android.content.Context
import android.content.res.Resources
import java.io.IOException
import java.util.UUID

internal enum class ChargeRetry { None, Deferred, Limited }

internal fun String.isChargeDriverId() = when (this) {
    MTK_DRIVER, "qcom", "behaviour", "battery_enabled", "input_suspend" -> true
    else -> false
}

internal class ChargeException(
    message: String,
    val retry: ChargeRetry = ChargeRetry.None,
    val rootFailure: RootStatus? = null,
    val processExited: Boolean = false,
    cause: Throwable? = null,
) : IOException(message, cause)

// The service keeps this descriptor, never an idle privileged shell.
internal class ChargeDevice private constructor(
    private val resources: Resources,
    val bootId: String,
    val driverId: String,
) {
    companion object {
        suspend fun check(context: Context, driverId: String? = null): ChargeDevice {
            val resources = context.resources
            val (boot, driver) = ChargeGuard.checkDevice(resources, driverId)
            return ChargeDevice(resources, boot, driver)
        }

        // Recovery must not run discovery or require that a new pause is allowed.
        suspend fun recover(context: Context, record: ChargeRestore) = ChargeGuard.recover(context.resources, record)
    }

    val suspendsInput get() = driverId == "qcom" || driverId == "input_suspend"

    suspend fun prepare() = ChargeGuard.prepare(resources, driverId, bootId, UUID.randomUUID().toString())
}
