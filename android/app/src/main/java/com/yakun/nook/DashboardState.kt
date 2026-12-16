package com.yakun.nook

data class DashboardState(
    val hosts: List<Host> = emptyList(),
    val selectedId: String? = null,
    val theme: String = "midnight",
    val follow: Boolean = false,
    val batteryPercent: Int? = null,
    val plugged: Boolean = false,
    val charging: Boolean = false,
    val candidates: List<Candidate> = emptyList(),
    val pairing: Pairing? = null,
    val error: String? = null
)

enum class Transport { USB, WIFI }

data class Candidate(val id: String, val name: String, val transport: Transport)
data class Pairing(val id: String, val name: String, val code: String)

data class Host(
    val id: String,
    val name: String,
    val isMini: Boolean,
    val transport: Transport? = null,
    val history: List<Sample> = emptyList(),
    val codex: Codex? = null,
    val asleep: Boolean = false
)

data class Sample(
    val at: Long,
    val cpu: Double?,
    val memoryUsed: Long,
    val memoryTotal: Long,
    val down: Long?,
    val up: Long?
)

data class Codex(val accounts: List<Account>?, val today: Usage?)
data class Account(val name: String, val readAt: Long, val windows: List<QuotaWindow>)
data class QuotaWindow(val name: String, val remaining: Double, val resetsAt: Long?)
data class Usage(val totalTokens: Long, val input: Long, val output: Long, val cached: Long, val calls: Long)
