package com.yakun.nook.connection

import com.yakun.nook.Account
import com.yakun.nook.Codex
import com.yakun.nook.Host
import com.yakun.nook.QuotaWindow
import com.yakun.nook.Sample
import com.yakun.nook.Usage
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

internal const val PORT = 48231
internal const val PROTOCOL_VERSION = 2

internal fun request(type: String, token: String, model: String): String = JSONObject()
    .put("v", PROTOCOL_VERSION)
    .put("type", type)
    .put("token", token)
    .put("model", model)
    .toString()

internal fun JSONObject.readHello(fingerprint: String): Host {
    if (getString("hostId") != fingerprint) throw JSONException("Host identity mismatch")
    val mini = when (getString("kind")) {
        "mini" -> true
        "mac", "host" -> false
        else -> throw JSONException("Unknown host kind")
    }
    return Host(fingerprint, label("name"), mini)
}

internal class Snapshot(val sample: Sample, val codex: Codex?)

internal fun JSONObject.readSnapshot(isMini: Boolean): Snapshot {
    val total = count("memoryTotal")
    val used = count("memoryUsed")
    if (total == 0L || used > total) throw JSONException("Invalid memory sample")
    val sample = Sample(
        at = count("at"),
        cpu = nullable("cpu") { percent("cpu") },
        memoryUsed = used,
        memoryTotal = total,
        down = nullable("down") { count("down") },
        up = nullable("up") { count("up") }
    )
    return Snapshot(sample, if (isMini) getJSONObject("codex").readCodex() else null)
}

private fun JSONObject.readCodex(): Codex = Codex(
    accounts = nullable("accounts") {
        getJSONArray("accounts").objects { account ->
            Account(
                name = account.label("name"),
                readAt = account.count("readAt"),
                windows = account.getJSONArray("windows").objects { window ->
                    QuotaWindow(
                        name = window.label("name"),
                        remaining = window.percent("remaining"),
                        resetsAt = window.nullable("resetsAt") { window.count("resetsAt") }
                    )
                }
            )
        }
    },
    today = nullable("today") {
        val today = getJSONObject("today")
        Usage(
            today.count("totalTokens"), today.count("input"), today.count("output"),
            today.count("cached"), today.count("calls")
        )
    }
)

// Null means unavailable. A missing snapshot field is a protocol error.
private inline fun <T> JSONObject.nullable(key: String, read: () -> T): T? =
    if (get(key) === JSONObject.NULL) null else read()

internal inline fun <T> JSONArray.objects(read: (JSONObject) -> T): List<T> =
    List(length()) { read(getJSONObject(it)) }

private fun JSONObject.label(key: String): String =
    (get(key) as? String)?.takeIf { it.isNotBlank() } ?: throw JSONException("Invalid label")

private fun JSONObject.count(key: String): Long {
    val value = get(key)
    if (value !is Long && value !is Int) throw JSONException("Expected integer: $key")
    return (value as Number).toLong().also {
        if (it < 0) throw JSONException("Negative count: $key")
    }
}

private fun JSONObject.percent(key: String): Double =
    (get(key) as? Number)?.toDouble()?.takeIf { it in 0.0..100.0 }
        ?: throw JSONException("Invalid percentage: $key")
