package com.yakun.nook

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.system.ErrnoException
import android.system.Os
import android.system.OsConstants
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File
import java.io.IOException
import kotlin.math.roundToInt

// Keep the reply small enough to wait for exit before reading. A failing dumpsys
// must not yield a valid-looking partial reply through grep.
private const val READ_DISPLAY = "set -o pipefail; /system/bin/dumpsys -t 2 display | " +
    "/system/bin/grep -E '^[[:space:]]*(mScreenState|mScreenBrightness|mActualBacklight|" +
    "mPendingBacklight|mBacklightChangeInProgress|mCachedBrightnessInfo[.](brightnessMin|brightnessMax|hbmMode)|" +
    "mScreenBrightnessRampAnimator[.]isAnimating[(][)])='"

internal suspend fun dimmedBrightness(context: Context, fraction: Float): Float? = withContext(Dispatchers.IO) {
    try {
        withTimeoutOrNull(3_000L) {
            val pad = Build.DEVICE == "phhgsi_arm64_a" && Build.VERSION.SDK_INT == 27 && Build.BOARD == "k55v1_64" &&
                Build.HARDWARE == "mt6755" && Build.VERSION.INCREMENTAL == "190728"
            val su = when {
                pad -> {
                    // Magisk 31.1 denies ungranted UIDs without prompting. Verify the daemon, not just the APK.
                    if (File("/sbin/su").canonicalPath != "/sbin/magisk" ||
                        output("/sbin/magisk", "-v")?.singleOrNull() != "31.1:MAGISK:R"
                    ) return@withTimeoutOrNull null
                    "/sbin/su"
                }
                Build.DEVICE == "houji" && Build.VERSION.SDK_INT == 36 &&
                    Build.VERSION.INCREMENTAL == "OS3.0.307.0.WNCCNXM" -> {
                    val manager = context.packageManager.getPackageInfo(
                        RootManager.KernelSuNext.packageName, PackageManager.PackageInfoFlags.of(0)
                    )
                    if (manager.versionName != "v3.4.2" || !hasVirtualSu()) return@withTimeoutOrNull null
                    "/system/bin/su"
                }
                else -> return@withTimeoutOrNull null
            }
            val display = output(su, "-c", READ_DISPLAY) ?: return@withTimeoutOrNull null
            windowTarget(display, fraction, pad)
        }
    } catch (_: PackageManager.NameNotFoundException) {
        null
    } catch (_: IOException) {
        null
    } catch (_: SecurityException) {
        null
    }
}

// KernelSU Next maps this exact path only for an allowed UID. The same lookup
// with a dot segment must report no real file, ruling out a different su binary.
private fun hasVirtualSu(): Boolean {
    if (!File("/system/bin/su").canExecute()) return false
    return try {
        Os.stat("/system/bin/./su")
        false
    } catch (error: ErrnoException) {
        error.errno == OsConstants.ENOENT
    }
}

private suspend fun output(vararg command: String): List<String>? {
    currentCoroutineContext().ensureActive()
    val process = ProcessBuilder(*command).redirectError(File("/dev/null")).start()
    try {
        process.outputStream.close()
        return process.inputStream.bufferedReader().use { reader ->
            if (runInterruptible { process.waitFor() } == 0) reader.readLines().map { it.trim() } else null
        }
    } finally {
        if (process.isAlive) process.destroyForcibly()
    }
}

private fun windowTarget(lines: List<String>, fraction: Float, pad: Boolean): Float? {
    fun field(name: String) = lines.singleOrNull { it.startsWith("$name=") }?.substringAfter('=')
    if (field("mScreenState") != "ON" || field("mBacklightChangeInProgress") != "false") return null
    if (field("mScreenBrightnessRampAnimator.isAnimating()") != "false") return null
    val actual = field("mActualBacklight")?.toFloatOrNull() ?: return null
    if (actual != field("mPendingBacklight")?.toFloatOrNull() ||
        actual != field("mScreenBrightness")?.toFloatOrNull()
    ) return null
    if (pad) {
        // Android 8.1 truncates to whole steps. PowerManager clamps at 10 even though display reports 1.
        if (actual !in 10f..255f) return null
        val request = actual / 255f * (1f - fraction)
        val output = (request * 255f).toInt()
        return request.takeIf { output >= 10 && output < actual }
    }
    val minimum = field("mCachedBrightnessInfo.brightnessMin")?.toFloatOrNull() ?: return null
    val maximum = field("mCachedBrightnessInfo.brightnessMax")?.toFloatOrNull() ?: return null
    if (minimum != 8.54597E-4f || maximum != 0.499938f || field("mCachedBrightnessInfo.hbmMode") != "0" ||
        actual !in minimum..maximum
    ) return null
    val target = actual * (1f - fraction)
    if (target < minimum || (target * 4095).roundToInt() >= (actual * 4095).roundToInt()) return null
    // This Xiaomi build remaps [minimum, 1] to [minimum, maximum] before setting the panel.
    return minimum + (target - minimum) / (maximum - minimum) * (1f - minimum)
}
