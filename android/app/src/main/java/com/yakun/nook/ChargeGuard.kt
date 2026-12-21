package com.yakun.nook

import android.content.res.Resources
import android.os.SystemClock
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.withContext
import java.io.Closeable
import java.io.File
import java.io.IOException
import java.util.concurrent.TimeUnit

private const val OPERATION_TIMEOUT_MILLIS = 8_000L
private const val FIRST_PAUSE_TIMEOUT_MILLIS = 15_000L + OPERATION_TIMEOUT_MILLIS
private const val AUTHORIZATION_TIMEOUT_MILLIS = 30_000L
private const val REPLY_POLL_MILLIS = 25L

private suspend fun <T> chargeIo(block: suspend () -> T): T = withContext(Dispatchers.IO) {
    try {
        block()
    } catch (error: ChargeException) {
        throw error
    } catch (error: IOException) {
        throw ChargeException("与充电守护的连接已断开", ChargeRetry.Limited, cause = error)
    }
}

// One process, one writer and one request at a time. Closing only the writer
// also lets an in-flight command finish reconciling before we inspect its exit.
internal class ChargeGuard private constructor(private val process: Process, val token: String) : Closeable {
    private val replies = process.inputStream.buffered()
    // Closing can cancel awaitPause between bytes. Let awaitExit finish that line.
    private val partial = StringBuilder()
    private var finished = false
    private var failure: ChargeException? = null

    companion object {
        private fun startRoot(command: String): Process = try {
            ProcessBuilder("su", "-c", command).redirectError(File("/dev/null")).start()
        } catch (error: IOException) {
            throw ChargeException("Root 权限不可用", rootFailure = RootStatus.Unavailable, cause = error)
        } catch (error: SecurityException) {
            throw ChargeException("系统未允许使用 Root", rootFailure = RootStatus.Denied, cause = error)
        }

        // This command runs as Nook, independently of the device adapter and the
        // charging script. An installed manager does not prove that su was granted.
        suspend fun checkRoot(): RootStatus = withContext(Dispatchers.IO) {
            val process = try {
                startRoot("/system/bin/id -u")
            } catch (error: ChargeException) {
                return@withContext checkNotNull(error.rootFailure)
            }
            try {
                process.outputStream.close()
                process.inputStream.use { output ->
                    val exited = runInterruptible { process.waitFor(AUTHORIZATION_TIMEOUT_MILLIS, TimeUnit.MILLISECONDS) }
                    val granted = exited && process.exitValue() == 0 && output.available() == 2 &&
                        output.read() == '0'.code && output.read() == '\n'.code
                    if (granted) RootStatus.Granted else RootStatus.Denied
                }
            } catch (_: IOException) {
                RootStatus.Denied
            } finally {
                if (process.isAlive) process.destroyForcibly()
            }
        }

        suspend fun checkDevice(resources: Resources, driverId: String?): Pair<String, String> =
            open(resources, "check ${driverId ?: "auto"}").use { guard ->
                val (boot, driver) = chargeIo { guard.receive() to guard.receive() }
                if (!boot.canonicalId()) throw ChargeException("无法确认本次开机标识")
                if (!driver.isChargeDriverId() || driverId != null && driverId != driver) {
                    throw ChargeException("充电接口已变化，请重新检查")
                }
                guard.awaitExit()
                boot to driver
            }

        suspend fun recover(resources: Resources, record: ChargeRestore) {
            val driver = record.driverId ?: "legacy"
            open(resources, "recover $driver ${record.bootId} ${record.token}").use { it.awaitExit() }
        }

        suspend fun prepare(resources: Resources, driver: String, boot: String, token: String): ChargeGuard =
            open(resources, "prepare $driver $boot $token", token)

        private suspend fun open(
            resources: Resources,
            request: String,
            token: String = "",
        ): ChargeGuard {
            var guard: ChargeGuard? = null
            try {
                return chargeIo {
                    val script = resources.openRawResource(R.raw.charge_guard).bufferedReader().use { it.readText() }
                    val process = startRoot(script)
                    val session = ChargeGuard(process, token)
                    guard = session
                    if (session.readReply() != "root") {
                        throw ChargeException("Root 权限未通过检查", rootFailure = RootStatus.Denied)
                    }
                    session.send(request)
                    if (token.isNotEmpty() && session.receive() != "ready") {
                        throw ChargeException("充电守护尚未就绪")
                    }
                    session
                }
            } catch (error: Throwable) {
                try {
                    guard?.close()
                } catch (closing: IOException) {
                    error.addSuppressed(closing)
                }
                throw error
            }
        }
    }

    suspend fun pause(stop: Int, first: Boolean = false) =
        if (first) request("first $stop", "verifying") else request("pause $stop", "paused")

    suspend fun awaitPause() = chargeIo { response("paused", FIRST_PAUSE_TIMEOUT_MILLIS) }

    // The short check always releases before reporting its evidence. The service
    // still waits for exit and observes real charging before saving the binding.
    suspend fun verify(start: Int) = request("verify $start", "verified")

    suspend fun heartbeat() = request("ping", "alive")

    // The charging conditions can change before a pause, or the driver can
    // release it independently. Both are clean exits, subject to awaitExit().
    private suspend fun request(command: String, expected: String): Boolean = chargeIo {
        send(command)
        response(expected)
    }

    private suspend fun response(expected: String, timeoutMillis: Long = OPERATION_TIMEOUT_MILLIS): Boolean =
        when (receive(timeoutMillis = timeoutMillis)) {
            expected -> true
            "done" -> false
            "not_applied" -> throw ChargeException("充电驱动未执行暂停")
            else -> throw ChargeException("充电守护回复无效", ChargeRetry.Limited)
        }

    suspend fun restore() = chargeIo {
        // A rejected pause or an interrupted heartbeat can already have consumed
        // the terminal reply. awaitExit is the single authority for the result.
        if (!finished && failure == null && process.isAlive) send("release")
    }

    suspend fun waitForDeath() {
        runInterruptible(Dispatchers.IO) { process.waitFor() }
    }

    suspend fun awaitExit() = chargeIo {
        if (!process.waitFor(OPERATION_TIMEOUT_MILLIS, TimeUnit.MILLISECONDS)) {
            throw ChargeException("正在等待上次控制结束", ChargeRetry.Limited)
        }
        replies.use {
            // Read the finite set of queued replies only after the bounded exit wait.
            // A late pause or heartbeat response is not a restoration failure.
            failure?.let { throw it }
            while (!finished) {
                when (receive(processExited = true)) {
                    "verifying", "paused", "alive", "verified", "done", "not_applied" -> Unit
                    else -> throw ChargeException("充电守护回复无效", ChargeRetry.Limited, processExited = true)
                }
            }
            if (process.exitValue() != 0) throw ChargeException("充电守护异常退出", ChargeRetry.Limited)
        }
    }

    override fun close() = process.outputStream.close()

    private fun send(request: String) {
        process.outputStream.apply {
            write("$request\n".toByteArray())
            flush()
        }
    }

    private suspend fun receive(processExited: Boolean = false, timeoutMillis: Long = OPERATION_TIMEOUT_MILLIS): String {
        val error = when (val reply = readReply(timeoutMillis)) {
            "done", "verified", "not_applied" -> return reply.also { finished = true }
            "busy" -> ChargeException("正在等待上次控制结束", ChargeRetry.Deferred)
            "releasing" -> ChargeException("正在等待系统恢复充电", ChargeRetry.Deferred)
            "blocked" -> ChargeException("正在等待系统解除充电限制", ChargeRetry.Deferred)
            "unsupported" -> ChargeException("未找到支持的充电控制接口")
            "unreadable" -> ChargeException("无法读取充电接口，请检查访问权限")
            "lock" -> ChargeException("无法取得充电控制锁，请检查系统工具和权限")
            "unknown" -> ChargeException("无法确认停充来源", ChargeRetry.Limited)
            "failed" -> ChargeException("未能恢复系统充电", ChargeRetry.Limited)
            null -> throw ChargeException("充电守护未及时回复", ChargeRetry.Limited, processExited = processExited)
            else -> return reply
        }
        failure = error
        throw error
    }

    // Process pipe reads are not interruptible. Only consume bytes already
    // available, leaving the guard alive to handle EOF if the deadline expires.
    private suspend fun readReply(timeoutMillis: Long = OPERATION_TIMEOUT_MILLIS): String? {
        val deadlineMillis = SystemClock.elapsedRealtime() + timeoutMillis
        while (SystemClock.elapsedRealtime() < deadlineMillis) {
            if (replies.available() == 0) {
                if (!process.isAlive && replies.available() == 0) return null
                delay(REPLY_POLL_MILLIS)
                continue
            }
            when (val byte = replies.read()) {
                -1 -> return null
                10 -> return partial.toString().also { partial.setLength(0) }
                else -> partial.append(byte.toChar())
            }
        }
        return null
    }
}
