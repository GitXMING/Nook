package com.yakun.nook.ui

import androidx.annotation.DrawableRes
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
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
import com.yakun.nook.AiChoice
import com.yakun.nook.AiSummary
import com.yakun.nook.BoardTemplate
import com.yakun.nook.DashboardState
import com.yakun.nook.Direction
import com.yakun.nook.Host
import com.yakun.nook.R
import com.yakun.nook.Sample
import com.yakun.nook.Tile
import com.yakun.nook.TileKind
import java.util.Locale

@get:DrawableRes
internal val TileKind.icon: Int
    get() = when (this) {
        TileKind.Cpu -> R.drawable.ic_processor
        TileKind.Memory -> R.drawable.ic_memory
        TileKind.Network -> R.drawable.ic_network
        TileKind.Quota -> R.drawable.ic_quota
        TileKind.Tokens -> R.drawable.ic_tokens
        TileKind.Calls -> R.drawable.ic_calls
        TileKind.Clock -> R.drawable.ic_clock
        TileKind.Battery -> R.drawable.ic_battery
    }

@Composable
internal fun TileContent(
    tile: Tile,
    host: Host,
    state: DashboardState,
    history: State<List<Sample>>,
    now: Long,
    modifier: Modifier,
    onDetails: () -> Unit,
    onSelectAi: (AiChoice) -> Unit,
) {
    when (tile.kind) {
        TileKind.Cpu -> MetricRow(Metric.CPU, history, modifier)
        TileKind.Memory -> MetricRow(Metric.MEMORY, history, modifier)
        TileKind.Network -> MetricRow(Metric.NETWORK, history, modifier, tile.direction)
        else -> BoxWithConstraints(modifier, contentAlignment = Alignment.CenterStart) {
            val scale = LocalDensity.current.fontScale.coerceAtLeast(1f)
            val height = maxHeight / scale
            val width = maxWidth / scale
            val wide = width >= 300.dp
            val size = if (wide && height >= 110.dp) 48 else 32
            val ai = host.ai
            val roomForPicker = width >= 350.dp || width >= 235.dp && height >= 96.dp
            if (tile.kind == TileKind.Quota && tile.provider == null) {
                if (ai == null && state.layout.base == BoardTemplate.Usage) {
                    NoUsage(host)
                    return@BoxWithConstraints
                }
                if (ai != null && roomForPicker) {
                    val choice = state.aiChoices[host.id] ?: AiChoice()
                    QuotaPanel(ai, now, choice, onSelectAi, onDetails, Modifier.fillMaxSize())
                    return@BoxWithConstraints
                }
            }
            if (tile.kind == TileKind.Tokens && tile.provider == null && ai?.total != null && width >= 235.dp) {
                Today(ai.total, width, height)
                return@BoxWithConstraints
            }
            Column(Modifier.fillMaxWidth()) {
                when {
                    tile.kind == TileKind.Clock -> {
                        Label("本机时间", 15, weight = FontWeight.Bold)
                        Label(clock(now), size, Modifier.pixelShift(), FontWeight.Bold)
                    }
                    tile.kind == TileKind.Battery -> {
                        val status = state.batteryIndicator.label
                        val title = when {
                            status.isEmpty() -> "本机电量"
                            width < 180.dp -> status
                            else -> "本机电量 · $status"
                        }
                        Label(title, 15, weight = FontWeight.Bold)
                        val percent = state.batteryPercent
                        if (percent == null) Label("—", size, weight = FontWeight.Bold)
                        else Label("$percent%", size, Modifier.pixelShift(), FontWeight.Bold)
                    }
                    ai == null -> {
                        Label(tile.kind.title, 15, weight = FontWeight.Bold)
                        Label(if (host.waitingForSample) "等待数据" else "未开启共享", 17)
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
    Label(account.displayName, 15, weight = FontWeight.Bold)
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
    val value = when {
        tokens -> totalTokens(usage.totalTokens)
        wide && usage.calls < 1_000_000_000_000L -> String.format(Locale.US, "%,d", usage.calls)
        else -> compactCount(usage.calls)
    }
    Label(value, if (value.length > 10 || (!wide && value.length > 7)) 26 else 32, Modifier.pixelShift(), FontWeight.Bold)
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
    NookDialog(
        title = tile.kind.title,
        icon = tile.kind.icon,
        onDismiss = onDismiss,
        actions = {
            NookAction("移除组件", ActionStyle.Danger, R.drawable.ic_trash, onClick = onRemove)
            Spacer(Modifier.weight(1f))
            if (configurable) {
                NookAction("取消", ActionStyle.Quiet, onClick = onDismiss)
                NookAction("应用", ActionStyle.Primary) { onApply(draft) }
            } else {
                NookAction("关闭", onClick = onDismiss)
            }
        },
    ) {
        when (tile.kind) {
            TileKind.Network -> Picker(Direction.entries, draft.direction, Modifier.fillMaxWidth(), {
                when (it) {
                    Direction.Both -> "下载和上传"
                    Direction.Down -> "仅下载"
                    Direction.Up -> "仅上传"
                }
            }, R.drawable.ic_network, "网速方向") { draft = draft.copy(direction = it) }
            TileKind.Tokens, TileKind.Calls -> {
                val providers = host.ai?.providers.orEmpty().map { it.provider }
                Option("服务商", R.drawable.ic_usage, providers, draft.provider, "全部 · 跟随当前电脑") {
                    draft = draft.copy(provider = it)
                }
            }
            TileKind.Quota -> {
                val accounts = host.ai?.accounts.orEmpty()
                Option("服务商", R.drawable.ic_usage, accounts.map { it.provider }, draft.provider, "自动 · 跟随当前电脑") {
                    draft = draft.copy(provider = it, accountId = null, window = null)
                }
                if (draft.provider != null) {
                    val subscriptions = accounts.filter { it.provider == draft.provider }
                    Option("订阅账号", R.drawable.ic_account, subscriptions.map { it.id }, draft.accountId) {
                        draft = draft.copy(accountId = it, window = null)
                    }
                    if (draft.accountId != null) {
                        val account = subscriptions.find { it.id == draft.accountId }
                        Option("额度窗口", R.drawable.ic_quota, account?.windows.orEmpty().map { it.name }, draft.window) {
                            draft = draft.copy(window = it)
                        }
                    }
                }
            }
            else -> Unit
        }
    }
}

@Composable
private fun Option(
    caption: String,
    @DrawableRes icon: Int,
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
    }, icon, caption) { if (it != selected) onSelect(it) }
}
