package com.yakun.nook.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.yakun.nook.Account
import com.yakun.nook.AiChoice
import com.yakun.nook.AiSummary
import com.yakun.nook.ProviderUsage
import com.yakun.nook.QuotaWindow
import com.yakun.nook.R
import com.yakun.nook.Usage
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.roundToInt

@Composable
internal fun AiPanel(
    ai: AiSummary,
    now: Long,
    choice: AiChoice,
    onSelect: (AiChoice) -> Unit,
    modifier: Modifier,
    usageOnly: Boolean = false,
) {
    val style = LocalStyle.current
    if (ai.checkedAt == null) {
        Box(modifier, contentAlignment = Alignment.CenterStart) {
            Label("${ai.source} · 采集中", 19, color = style.colors.onSurfaceVariant)
        }
        return
    }
    var details by remember { mutableStateOf(false) }
    BoxWithConstraints(modifier) {
        val scale = LocalDensity.current.fontScale
        val wide = maxWidth / scale >= 400.dp
        val spacious = maxHeight / scale >= 410.dp && maxWidth / scale >= 305.dp
        Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.SpaceEvenly) {
            Row(
                Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable { details = true },
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Label(ai.source, if (spacious) 32 else 20, weight = FontWeight.Bold)
                Label(updateLabel(ai.checkedAt, now), 14, Modifier.weight(1f), color = style.colors.onSurfaceVariant)
                Label("明细", 15, color = style.colors.primary)
            }
            if (ai.shareQuotas) {
                Quotas(ai.accounts, now, wide, choice, onSelect, Modifier.weight(1f).fillMaxWidth())
                if (style.showGuides && (ai.shareTotal || ai.shareProviders)) {
                    HorizontalDivider(color = style.colors.outline)
                }
            }
            if (ai.shareTotal) {
                if (ai.total != null && spacious) {
                    Today(ai.total)
                } else {
                    Row(
                        Modifier.fillMaxWidth().heightIn(min = if (spacious) 56.dp else 28.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Label("今日总用量", 15, Modifier.weight(1f), FontWeight.Bold)
                        TokenCount(ai.total)
                        if (usageOnly && ai.total != null) {
                            Label("${compactCount(ai.total.calls)} 次调用", 15, Modifier.padding(start = 12.dp))
                        }
                    }
                }
            }
            if (ai.shareProviders) {
                ProviderRow(ai.providers, choice.provider) { onSelect(choice.copy(provider = it)) }
            }
        }
    }
    if (details) AiDetails(ai, now) { details = false }
}

@Composable
private fun Quotas(
    accounts: List<Account>?,
    now: Long,
    wide: Boolean,
    choice: AiChoice,
    onSelect: (AiChoice) -> Unit,
    modifier: Modifier,
) {
    if (accounts.isNullOrEmpty()) {
        Box(modifier, contentAlignment = Alignment.CenterStart) {
            Label(if (accounts == null) "额度暂不可用" else "暂无订阅", 17)
        }
        return
    }

    val first = accounts.find { it.id == choice.accountId } ?: accounts.first()
    val second = if (wide && accounts.size > 1) {
        accounts.find { it.id == choice.secondId && it != first } ?: accounts.first { it != first }
    } else null
    // Selecting the other visible subscription swaps columns instead of duplicating it.
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(20.dp)) {
        val column = Modifier.weight(1f).fillMaxHeight()
        Subscription(accounts, first, now, column) { picked ->
            val other = second?.id ?: choice.secondId
            onSelect(choice.copy(accountId = picked.id, secondId = if (picked.id == other) first.id else other))
        }
        if (second != null) {
            Subscription(accounts, second, now, column) { picked ->
                val other = if (picked == first) second.id else first.id
                onSelect(choice.copy(accountId = other, secondId = picked.id))
            }
        }
    }
}

@Composable
private fun Subscription(
    accounts: List<Account>,
    account: Account,
    now: Long,
    modifier: Modifier,
    onSelect: (Account) -> Unit,
) {
    val windows = account.windows
    BoxWithConstraints(modifier) {
        val scale = LocalDensity.current.fontScale
        val height = (maxHeight - 48.dp) / scale
        val narrow = maxWidth / scale < 310.dp
        val inline = height < 48.dp
        val showAge = height >= 115.dp && account.readAt != null
        val available = if (showAge) height - 22.dp else height
        val capacity = (available / 48.dp).toInt().coerceAtLeast(1)
        Column(Modifier.fillMaxSize()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Picker(accounts, account, Modifier.weight(1f), { "${it.provider} · ${it.id.take(6)}" }, onSelect = onSelect)
                if (inline) {
                    val window = windows?.firstOrNull()
                    if (window == null) {
                        Label(quotaStatus(windows), 14)
                    } else {
                        Column(horizontalAlignment = Alignment.End) {
                            Label(window.name, 13, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Label("剩余 ${percentage(window.remaining)}", 16, weight = FontWeight.Bold)
                        }
                    }
                } else if (windows != null && windows.size > capacity) {
                    Label("共 ${windows.size} 个窗口", 13, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            if (showAge) {
                Label(updateLabel(account.readAt, now), 14, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.SpaceEvenly) {
                when {
                    inline -> windows?.firstOrNull()?.let { QuotaBar(it.remaining, 8) }
                    windows.isNullOrEmpty() -> Label(quotaStatus(windows), 16)
                    windows.size == 1 && available >= 240.dp -> MainWindow(windows.single(), narrow)
                    else -> {
                        val resets = available >= 72.dp * windows.size
                        repeat(minOf(capacity, windows.size)) { CompactWindow(windows[it], resets) }
                    }
                }
            }
        }
    }
}

internal fun quotaStatus(windows: List<QuotaWindow>?) = if (windows == null) "额度暂不可用" else "暂无额度窗口"

@Composable
private fun ProviderRow(providers: List<ProviderUsage>?, selected: String?, onSelect: (String) -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 48.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (providers.isNullOrEmpty()) {
            Label(if (providers == null) "服务商分项暂不可用" else "暂无服务商分项", 15)
        } else {
            val current = providers.find { it.provider == selected } ?: providers.first()
            Picker(providers, current, Modifier.weight(1f), { it.provider }, "服务商分项") { onSelect(it.provider) }
            TokenCount(current.usage)
        }
    }
}

@Composable
private fun TokenCount(usage: Usage?) {
    if (usage == null) {
        Label("暂不可用", 15)
    } else {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Label(compactCount(usage.totalTokens), 19, weight = FontWeight.Bold)
            Label("Token", 14, Modifier.padding(start = 4.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
internal fun <T> Picker(
    items: List<T>,
    selected: T,
    modifier: Modifier,
    label: (T) -> String,
    caption: String? = null,
    onSelect: (T) -> Unit,
) {
    var open by remember { mutableStateOf(false) }
    Box(modifier) {
        Row(
            Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable(enabled = items.size > 1) { open = true },
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f, fill = false)) {
                if (caption != null) Label(caption, 13, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Label(label(selected), 16, weight = FontWeight.Medium)
            }
            if (items.size > 1) Symbol(R.drawable.ic_expand, 18.dp)
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            items.forEach { item ->
                DropdownMenuItem(
                    text = { Label(label(item), 16) },
                    trailingIcon = { if (item == selected) Symbol(R.drawable.ic_check) },
                    onClick = {
                        open = false
                        onSelect(item)
                    },
                )
            }
        }
    }
}

@Composable
private fun MainWindow(window: QuotaWindow, narrow: Boolean) {
    val style = LocalStyle.current
    Label("${window.name}额度", 21, weight = FontWeight.Bold)
    if (style.showGuides || narrow) Label("剩余", 18, color = style.colors.onSurfaceVariant)
    Row(verticalAlignment = Alignment.CenterVertically) {
        if (!style.showGuides && !narrow) Label("剩余", 18, Modifier.padding(end = 13.dp))
        Label(
            percentage(window.remaining),
            if (narrow) 51 else if (style.showGuides) 87 else 63,
            color = style.quotaText,
            weight = FontWeight.Bold,
        )
    }
    QuotaBar(window.remaining, if (style.segmentedBar) 20 else 10)
    window.resetsAt?.let { Label(resetLabel(it), 16, color = style.colors.onSurfaceVariant) }
}

@Composable
internal fun CompactWindow(window: QuotaWindow, showReset: Boolean) {
    Column {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Label(window.name, 16, Modifier.weight(1f), FontWeight.Medium)
            Label("剩余", 14, Modifier.padding(end = 6.dp))
            Label(percentage(window.remaining), 26, weight = FontWeight.Bold)
        }
        QuotaBar(window.remaining, 8)
        if (showReset && window.resetsAt != null) {
            Label(resetLabel(window.resetsAt), 14, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun QuotaBar(percent: Double, height: Int) {
    val style = LocalStyle.current
    Canvas(Modifier.fillMaxWidth().height(height.dp)) {
        val fraction = percent.toFloat() / 100f
        val track = Color.White.copy(alpha = 0.16f)
        if (style.segmentedBar) {
            val step = size.width / 50
            val segment = Size(step * 0.6f, size.height)
            val filled = (fraction * 50).roundToInt()
            repeat(50) { index ->
                val left = index * step
                val color = if (index < filled) style.quota else track
                drawRect(color, Offset(left, 0f), segment)
            }
        } else {
            val radius = size.height / 2
            val start = Offset(radius, radius)
            val end = Offset(size.width - radius, radius)
            drawLine(track, start, end, size.height, StrokeCap.Round)
            if (fraction > 0f) {
                drawLine(style.quota, start, start + (end - start) * fraction, size.height, StrokeCap.Round)
            }
        }
    }
}

@Composable
private fun Today(today: Usage) {
    val style = LocalStyle.current
    val total = if (today.totalTokens >= 100_000_000) {
        String.format(Locale.US, "%.2f 亿", today.totalTokens / 1e8)
    } else {
        String.format(Locale.US, "%,d", today.totalTokens)
    }
    Column(Modifier.padding(vertical = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Label("今日总用量", 21, weight = FontWeight.Bold)
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Label(total, if (total.length > 8) 28 else 36, Modifier.alignByBaseline(), FontWeight.Bold)
            Label("Token", 15, Modifier.alignByBaseline().padding(start = 7.dp), color = style.colors.onSurfaceVariant)
            Label("${compactCount(today.calls)} 次调用", 15, Modifier.alignByBaseline().padding(start = 12.dp))
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            UsageCount("输入", today.input)
            UsageCount("输出", today.output)
            UsageCount("缓存", today.cached)
        }
    }
}

@Composable
private fun UsageCount(label: String, count: Long) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Label(label, 14, color = LocalStyle.current.colors.onSurfaceVariant)
        Label(compactCount(count), 15, Modifier.padding(start = 4.dp), FontWeight.Medium)
    }
}

@Composable
private fun AiDetails(ai: AiSummary, now: Long, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Label("${ai.source} · 明细", 21, weight = FontWeight.Bold) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                if (ai.shareQuotas) {
                    Label("订阅额度", 18, weight = FontWeight.Bold)
                    if (ai.accounts.isNullOrEmpty()) {
                        Label(if (ai.accounts == null) "额度暂不可用" else "暂无订阅", 16)
                    } else {
                        ai.accounts.forEach { account ->
                            Column {
                                Label("${account.provider} · ${account.id}", 16, weight = FontWeight.Medium)
                                account.readAt?.let { Label(updateLabel(it, now), 14, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                            }
                            if (account.windows.isNullOrEmpty()) {
                                Label(quotaStatus(account.windows), 16)
                            } else {
                                account.windows.forEach { CompactWindow(it, showReset = true) }
                            }
                        }
                    }
                }
                if (ai.shareTotal) {
                    if (ai.total == null) Label("今日总用量暂不可用", 16) else UsageDetails("今日总用量", ai.total)
                }
                if (ai.shareProviders) {
                    if (ai.providers.isNullOrEmpty()) {
                        Label(if (ai.providers == null) "服务商分项暂不可用" else "暂无服务商分项", 16)
                    } else {
                        ai.providers.forEach { UsageDetails("今日分项 · ${it.provider}", it.usage) }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Label("关闭", 16, color = MaterialTheme.colorScheme.primary) }
        },
    )
}

@Composable
private fun UsageDetails(title: String, usage: Usage) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Label(title, 18, weight = FontWeight.Bold)
        DetailCount("Token", usage.totalTokens)
        DetailCount("输入", usage.input)
        DetailCount("输出", usage.output)
        DetailCount("缓存", usage.cached)
        DetailCount("调用次数", usage.calls)
    }
}

@Composable
private fun DetailCount(name: String, value: Long) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Label(name, 15, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Label(String.format(Locale.US, "%,d", value), 16, weight = FontWeight.Medium)
    }
}

internal fun compactCount(value: Long): String = when {
    value >= 1_000_000_000L -> String.format(Locale.US, "%.1fB", value / 1e9)
    value >= 1_000_000L -> String.format(Locale.US, "%.1fM", value / 1e6)
    value >= 10_000L -> String.format(Locale.US, "%.1fk", value / 1e3)
    else -> value.toString()
}

private fun percentage(remaining: Double): String = when {
    remaining > 0 && remaining < 1 -> "<1%"
    remaining > 99 && remaining < 100 -> ">99%"
    else -> "${remaining.roundToInt()}%"
}

private val dayTime = DateTimeFormatter.ofPattern("E HH:mm", Locale.SIMPLIFIED_CHINESE)

private fun resetLabel(millis: Long) = dayTime.format(Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault())) + " 重置"

internal fun updateLabel(millis: Long, now: Long): String {
    val minutes = (now - millis) / 60_000
    return when {
        minutes < 1 -> "刚刚更新"
        minutes < 60 -> "$minutes 分钟前更新"
        minutes < 1_440 -> "${minutes / 60} 小时前更新"
        else -> "${minutes / 1_440} 天前更新"
    }
}
