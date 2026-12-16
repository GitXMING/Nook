package com.yakun.nook.connection

import com.yakun.nook.Account
import com.yakun.nook.AiSummary
import com.yakun.nook.Host
import com.yakun.nook.ProviderUsage
import com.yakun.nook.QuotaWindow
import com.yakun.nook.Sample
import com.yakun.nook.Usage
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

internal const val PORT = 48231
internal const val PROTOCOL_VERSION = 3

internal fun request(type: String, token: String, model: String): String = JSONObject()
    .put("v", PROTOCOL_VERSION)
    .put("type", type)
    .put("token", token)
    .put("model", model)
    .toString()

internal fun JSONObject.readHello(fingerprint: String): Host {
    if (getString("hostId") != fingerprint) throw JSONException("Host identity mismatch")
    return Host(fingerprint, label("name"))
}

internal class Snapshot(val sample: Sample, val ai: AiSummary?)

internal fun JSONObject.readSnapshot(): Snapshot {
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
    return Snapshot(sample, nullable("ai") { getJSONObject("ai").readAi() })
}

private val accountId = Regex("[0-9a-f]{16}")

private fun JSONObject.readAi(): AiSummary {
    val source = label("source")
    val checkedAt = nullable("checkedAt") { count("checkedAt") }
    val shareTotal = flag("shareTotal")
    val shareProviders = flag("shareProviders")
    val shareQuotas = flag("shareQuotas")
    if (!shareTotal && !shareProviders && !shareQuotas) throw JSONException("Empty AI scope")

    val total = nullable("total") {
        if (!shareTotal || checkedAt == null) throw JSONException("Unexpected total")
        getJSONObject("total").readUsage()
    }
    val providers = nullable("providers") {
        if (!shareProviders || checkedAt == null) throw JSONException("Unexpected providers")
        val names = mutableSetOf<String>()
        getJSONArray("providers").objects {
            val name = it.label("provider")
            if (!names.add(name)) throw JSONException("Duplicate provider")
            ProviderUsage(name, it.getJSONObject("usage").readUsage())
        }
    }
    val accounts = nullable("accounts") {
        if (!shareQuotas || checkedAt == null) throw JSONException("Unexpected accounts")
        val ids = mutableSetOf<String>()
        getJSONArray("accounts").objects { account ->
            val id = account.label("id")
            if (!accountId.matches(id) || !ids.add(id)) throw JSONException("Invalid account ID")
            Account(
                id = id,
                provider = account.label("provider"),
                readAt = account.nullable("readAt") { account.count("readAt") },
                windows = account.nullable("windows") {
                    account.getJSONArray("windows").objects { window ->
                        QuotaWindow(
                            name = window.label("name"),
                            remaining = window.percent("remaining"),
                            resetsAt = window.nullable("resetsAt") { window.count("resetsAt") }
                        )
                    }
                }
            )
        }
    }
    return AiSummary(source, checkedAt, shareTotal, shareProviders, shareQuotas, total, providers, accounts)
}

private fun JSONObject.flag(key: String): Boolean =
    get(key) as? Boolean ?: throw JSONException("Expected boolean: $key")

private fun JSONObject.readUsage() = Usage(
    count("totalTokens"), count("input"), count("output"), count("cached"), count("calls")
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
