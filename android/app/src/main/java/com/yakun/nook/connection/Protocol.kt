package com.yakun.nook.connection

import com.yakun.nook.Account
import com.yakun.nook.AiSummary
import com.yakun.nook.ProviderUsage
import com.yakun.nook.QuotaWindow
import com.yakun.nook.Sample
import com.yakun.nook.Usage
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

internal const val PORT = 48231
internal const val PROTOCOL_VERSION = 4

internal fun request(type: String, token: String, model: String): String = JSONObject()
    .put("v", PROTOCOL_VERSION)
    .put("type", type)
    .put("token", token)
    .put("model", model)
    .toString()

internal data class HostIdentity(val id: String, val name: String)

internal fun JSONObject.readHello(fingerprint: String): HostIdentity {
    if (getString("hostId") != fingerprint) throw JSONException("Host identity mismatch")
    return HostIdentity(fingerprint, label("name"))
}

internal data class Snapshot(val seq: Long, val name: String, val sample: Sample, val ai: AiSummary?)

internal fun JSONObject.readState(type: String, previous: Snapshot?): Snapshot {
    val seq = count("seq")
    if (previous != null && seq != previous.seq + 1) throw JSONException("State sequence gap")
    if (type == "snapshot") {
        return Snapshot(seq, label("name"), getJSONObject("sample").readSample(), readSummary())
    }
    if (previous == null) throw JSONException("Missing snapshot")
    return when (type) {
        "metrics" -> previous.copy(seq = seq, sample = readSample())
        "sharing" -> previous.copy(seq = seq, ai = readSummary())
        "ai" -> previous.copy(seq = seq, ai = readChanges(previous.ai ?: throw JSONException("AI disabled")))
        else -> throw JSONException("Unknown update")
    }
}

private fun JSONObject.readSample(): Sample {
    val total = count("memoryTotal")
    val used = count("memoryUsed")
    if (total == 0L || used > total) throw JSONException("Invalid memory sample")
    return Sample(
        at = count("at"),
        cpu = nullable("cpu") { percent("cpu") },
        memoryUsed = used,
        memoryTotal = total,
        down = nullable("down") { count("down") },
        up = nullable("up") { count("up") }
    )
}

private val accountId = Regex("[0-9a-f]{16}")

private fun JSONObject.readSummary(): AiSummary? = nullable("ai") { getJSONObject("ai").readAi() }

private fun JSONObject.readAi(): AiSummary {
    val source = label("source")
    val checkedAt = nullable("checkedAt") { count("checkedAt") }
    val shareTotal = flag("shareTotal")
    val shareProviders = flag("shareProviders")
    val shareQuotas = flag("shareQuotas")
    if (!shareTotal && !shareProviders && !shareQuotas) throw JSONException("Empty AI scope")

    return AiSummary(
        source, checkedAt, shareTotal, shareProviders, shareQuotas,
        readTotal(shareTotal && checkedAt != null),
        readProviders(shareProviders && checkedAt != null),
        readAccounts(shareQuotas && checkedAt != null)
    )
}

private fun JSONObject.readChanges(previous: AiSummary): AiSummary {
    // A null group retains its value. A null field inside a replacement clears it.
    val ledger = nullable("ledger") { getJSONObject("ledger") }
    val quotas = nullable("quotas") { getJSONObject("quotas") }
    if (ledger != null && !previous.shareTotal && !previous.shareProviders) throw JSONException("Unexpected ledger")
    if (quotas != null && !previous.shareQuotas) throw JSONException("Unexpected quotas")
    return previous.copy(
        checkedAt = count("checkedAt"),
        total = if (ledger == null) previous.total else ledger.readTotal(previous.shareTotal),
        providers = if (ledger == null) previous.providers else ledger.readProviders(previous.shareProviders),
        accounts = if (quotas == null) previous.accounts else quotas.readAccounts(true)
    )
}

private fun JSONObject.readTotal(allowed: Boolean): Usage? =
    nullable("total") {
        if (!allowed) throw JSONException("Unexpected total")
        getJSONObject("total").readUsage()
    }

private fun JSONObject.readProviders(allowed: Boolean): List<ProviderUsage>? =
    nullable("providers") {
        if (!allowed) throw JSONException("Unexpected providers")
        val names = mutableSetOf<String>()
        getJSONArray("providers").objects {
            val name = it.label("provider")
            if (!names.add(name)) throw JSONException("Duplicate provider")
            ProviderUsage(name, it.getJSONObject("usage").readUsage())
        }
    }

private fun JSONObject.readAccounts(allowed: Boolean): List<Account>? =
    nullable("accounts") {
        if (!allowed) throw JSONException("Unexpected accounts")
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
