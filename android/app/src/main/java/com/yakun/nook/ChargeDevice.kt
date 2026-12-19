package com.yakun.nook

import android.content.Context
import android.content.res.Resources
import android.os.Build
import java.io.IOException
import java.util.UUID

internal enum class ChargeRetry { None, Deferred, Limited }

internal class ChargeException(
    message: String,
    val retry: ChargeRetry = ChargeRetry.None,
    val rootFailure: RootStatus? = null,
    val processExited: Boolean = false,
    cause: Throwable? = null,
) : IOException(message, cause)

// The service keeps this descriptor, never an idle privileged shell.
internal class ChargeDevice private constructor(private val resources: Resources, val bootId: String) {
    companion object {
        suspend fun check(context: Context, recovering: Boolean = false): ChargeDevice {
            // Reject other devices before starting a charging session. The guard also verifies
            // the vendor firmware, kernel and actual driver state for every operation.
            val supported = when (Build.DEVICE) {
                "phhgsi_arm64_a" -> Build.VERSION.SDK_INT == 27 && Build.BOARD == "k55v1_64" &&
                    Build.HARDWARE == "mt6755" && Build.VERSION.INCREMENTAL == "190728"
                "houji" -> Build.VERSION.SDK_INT == 36 && Build.VERSION.INCREMENTAL == "OS3.0.307.0.WNCCNXM"
                else -> false
            }
            if (!supported) throw ChargeException("这台设备或当前系统版本尚未适配充电管理")
            val resources = context.resources
            return ChargeDevice(resources, ChargeGuard.checkDevice(resources, recovering))
        }
    }

    suspend fun prepare() = ChargeGuard.prepare(resources, bootId, UUID.randomUUID().toString())

    suspend fun recover(bootId: String, token: String) = ChargeGuard.recover(resources, bootId, token)
}
