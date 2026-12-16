package com.yakun.nook.ui

import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.yakun.nook.AiSummary
import com.yakun.nook.DashboardState
import com.yakun.nook.Direction
import com.yakun.nook.Host
import com.yakun.nook.Tile
import com.yakun.nook.TileKind
import java.util.Locale

@Composable
internal fun TileContent(tile: Tile, host: Host, state: DashboardState, now: Long, modifier: Modifier) {
    when (tile.kind) {
        TileKind.Cpu -> MetricRow(Metric.CPU, host.history, modifier)
        TileKind.Memory -> MetricRow(Metric.MEMORY, host.history, modifier)
        TileKind.Network -> MetricRow(Metric.NETWORK, host.history, modifier, tile.direction)
        else -> BoxWithConstraints(modifier, contentAlignment = Alignment.CenterStart) {
            val scale = LocalDensity.current.fontScale.coerceAtLeast(1f)
            val height = maxHeight / scale
            val wide = maxWidth / scale >= 300.dp
            val size = if (wide && height >= 110.dp) 48 else 32
            val ai = host.ai
            Column(Modifier.fillMaxWidth()) {
                when {
                    tile.kind == TileKind.Clock -> {
                        Label("本机时间", 15, weight = FontWeight.Bold)
                        Label(clock(now), size, weight = FontWeight.Bold)
                    }
                    tile.kind == TileKind.Battery -> {
                        val title = when {
                            state.charging -> "本机电量 · 充电中"
                            state.plugged -> "本机电量 · 已接电源"
                            else -> "本机电量"
                        }
                        Label(title, 15, weight = FontWeight.Bold)
                        Label(state.batteryPercent?.let { "$it%" } ?: "—", size, weight = FontWeight.Bold)
                    }
                    ai == null -> {
                        Label(tile.kind.title, 15, weight = FontWeight.Bold)
                        Label(if (host.history.isEmpty()) "等待数据" else "未开启共享", 17)
                    }
                    tile.kind == TileKind.Quota ->
                        QuotaTile(tile, ai, state.aiChoices[host.id]?.accountId, now, height)
                    else -> UsageTile(tile, ai, now, height, wide)
                }
            }
        }
    }
}

@Composable
private fun QuotaTile(tile: Tile, ai: AiSummary, preferred: String?, now: Long, height: Dp) {
    val accounts = ai.accounts?.filter { tile.provider == null || it.provider == tile.provider }
    val account = if (tile.accountId != null) {
        accounts?.find { it.id == tile.accountId }
    } else {
        accounts?.find { it.id == preferred } ?: accounts?.firstOrNull()
    }
    if (account == null) {
        Label(tile.kind.title, 15, weight = FontWeight.Bold)
        val status = when {
            !ai.shareQuotas -> "未开启额度共享"
            ai.checkedAt == null -> "采集中"
            ai.accounts == null -> "额度暂不可用"
            tile.provider != null -> "所选订阅不可用"
            else -> "暂无订阅"
        }
        Label(status, 17)
        return
    }
    Label("${account.provider} · ${account.id.take(6)}", 14, weight = FontWeight.Bold)
    val windows = account.windows
    if (windows.isNullOrEmpty()) {
        Label(quotaStatus(windows), 17)
        return
    }
    val selected = if (tile.window == null) windows else windows.filter { it.name == tile.window }
    if (selected.isEmpty()) {
        Label("所选窗口不可用", 17)
        return
    }
    val showAge = height >= 115.dp && account.readAt != null
    val available = height - if (showAge) 44.dp else 22.dp
    val count = minOf(selected.size, (available / 48.dp).toInt().coerceAtLeast(1))
    repeat(count) { CompactWindow(selected[it], showReset = available >= 70.dp * count) }
    if (showAge) {
        Label(updateLabel(account.readAt, now), 14, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun UsageTile(tile: Tile, ai: AiSummary, now: Long, height: Dp, wide: Boolean) {
    val tokens = tile.kind == TileKind.Tokens
    val title = if (tokens) "今日 Token" else "今日调用"
    Label("$title · ${tile.provider ?: "全部"}", 15, weight = FontWeight.Bold)
    val usage = if (tile.provider == null) ai.total else ai.providers?.find { it.provider == tile.provider }?.usage
    if (usage == null) {
        val status = when {
            tile.provider == null && !ai.shareTotal -> "未开启总量共享"
            tile.provider != null && !ai.shareProviders -> "未开启分项共享"
            ai.checkedAt == null -> "采集中"
            tile.provider != null && ai.providers != null -> "所选分项不可用"
            else -> "暂不可用"
        }
        Label(status, 17)
        return
    }
    val count = if (tokens) usage.totalTokens else usage.calls
    val value = if (wide && count < 1_000_000_000_000L) String.format(Locale.US, "%,d", count) else compactCount(count)
    Label(value, if (value.length > 10) 28 else 32, weight = FontWeight.Bold)
    if (height >= 95.dp && ai.checkedAt != null) {
        Label(updateLabel(ai.checkedAt, now), 14, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
internal fun TileOptions(
    tile: Tile,
    host: Host,
    onApply: (Tile) -> Unit,
    onRemove: () -> Unit,
    onDismiss: () -> Unit,
) {
    var draft by remember(tile, host.id) { mutableStateOf(tile) }
    val configurable = when (tile.kind) {
        TileKind.Network, TileKind.Quota, TileKind.Tokens, TileKind.Calls -> true
        else -> false
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Label(tile.kind.title, 21, weight = FontWeight.Bold) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                when (tile.kind) {
                    TileKind.Network -> Picker(Direction.entries, draft.direction, Modifier.fillMaxWidth(), {
                        when (it) {
                            Direction.Both -> "下载和上传"
                            Direction.Down -> "仅下载"
                            Direction.Up -> "仅上传"
                        }
                    }, "网速方向") { draft = draft.copy(direction = it) }
                    TileKind.Tokens, TileKind.Calls -> {
                        val providers = host.ai?.providers.orEmpty().map { it.provider }
                        Option("服务商", providers, draft.provider, "全部 · 跟随当前电脑") {
                            draft = draft.copy(provider = it)
                        }
                    }
                    TileKind.Quota -> {
                        val accounts = host.ai?.accounts.orEmpty()
                        Option("服务商", accounts.map { it.provider }, draft.provider, "自动 · 跟随当前电脑") {
                            draft = draft.copy(provider = it, accountId = null, window = null)
                        }
                        if (draft.provider != null) {
                            val subscriptions = accounts.filter { it.provider == draft.provider }
                            Option("订阅账号", subscriptions.map { it.id }, draft.accountId) {
                                draft = draft.copy(accountId = it, window = null)
                            }
                            if (draft.accountId != null) {
                                val account = subscriptions.find { it.id == draft.accountId }
                                Option("额度窗口", account?.windows.orEmpty().map { it.name }, draft.window) {
                                    draft = draft.copy(window = it)
                                }
                            }
                        }
                    }
                    else -> Unit
                }
            }
        },
        dismissButton = {
            Row {
                TextButton(onClick = onRemove) { Text("移除组件", color = MaterialTheme.colorScheme.error) }
                if (configurable) TextButton(onClick = onDismiss) { Text("取消") }
            }
        },
        confirmButton = {
            if (configurable) TextButton(onClick = { onApply(draft) }) { Text("应用") }
            else TextButton(onClick = onDismiss) { Text("关闭") }
        },
    )
}

@Composable
private fun Option(
    caption: String,
    items: List<String>,
    selected: String?,
    automatic: String = "自动",
    onSelect: (String?) -> Unit,
) {
    // Keep a missing choice editable even when this computer has no matching data.
    val choices = (listOf(null) + items + selected).distinct()
    Picker(choices, selected, Modifier.fillMaxWidth(), {
        when (it) {
            null -> automatic
            in items -> it
            else -> "所选项不可用"
        }
    }, caption) { if (it != selected) onSelect(it) }
}
