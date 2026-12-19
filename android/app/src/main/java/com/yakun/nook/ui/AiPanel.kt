package com.yakun.nook.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.yakun.nook.Account
import com.yakun.nook.AiChoice
import com.yakun.nook.AiSummary
import com.yakun.nook.Host
import com.yakun.nook.QuotaWindow
import com.yakun.nook.R
import com.yakun.nook.Usage
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.roundToInt

@Composable
internal fun NoUsage(host: Host) {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Label(if (host.waitingForSample) "等待电脑数据" else "这台电脑未共享 AI 用量", 20)
    }
}

@Composable
internal fun QuotaPanel(
    ai: AiSummary,
    now: Long,
    choice: AiChoice,
    onSelect: (AiChoice) -> Unit,
    onDetails: () -> Unit,
    modifier: Modifier,
) {
    BoxWithConstraints(modifier) {
        val scale = LocalDensity.current.fontScale.coerceAtLeast(1f)
        if (!ai.accounts.isNullOrEmpty()) {
            Quotas(ai.accounts, now, maxWidth / scale >= 400.dp, choice, onSelect, Modifier.fillMaxSize())
        } else {
            val title = when {
                ai.checkedAt == null -> "采集中"
                ai.shareQuotas -> if (ai.accounts == null) "额度暂不可用" else "暂无订阅"
                ai.shareTotal -> updateLabel(ai.checkedAt, now)
                ai.providers == null -> "服务商分项暂不可用"
                ai.providers.isEmpty() -> "暂无服务商分项"
                else -> "仅共享服务商分项"
            }
            Box(
                Modifier.fillMaxSize().padding(end = 64.dp),
                contentAlignment = Alignment.CenterStart,
            ) {
                Label(title, 16, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        Box(Modifier.align(Alignment.TopEnd)) {
            NookAction("明细", onClick = onDetails)
        }
    }
}

@Composable
private fun Quotas(
    accounts: List<Account>,
    now: Long,
    wide: Boolean,
    choice: AiChoice,
    onSelect: (AiChoice) -> Unit,
    modifier: Modifier,
) {
    val first = accounts.find { it.id == choice.accountId } ?: accounts.first()
    val second = if (wide && accounts.size > 1) {
        accounts.find { it.id == choice.secondId && it != first } ?: accounts.first { it != first }
    } else null
    // Selecting the other visible subscription swaps columns instead of duplicating it.
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(20.dp)) {
        val column = Modifier.weight(1f).fillMaxHeight()
        Subscription(accounts, first, now, column, reserveDetailsSpace = second == null) { picked ->
            val other = second?.id ?: choice.secondId
            onSelect(choice.copy(accountId = picked.id, secondId = if (picked.id == other) first.id else other))
        }
        if (second != null) {
            Subscription(accounts, second, now, column, reserveDetailsSpace = true) { picked ->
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
    reserveDetailsSpace: Boolean,
    onSelect: (Account) -> Unit,
) {
    val windows = account.windows
    BoxWithConstraints(modifier) {
        val scale = LocalDensity.current.fontScale.coerceAtLeast(1f)
        val height = (maxHeight - 48.dp) / scale
        val large = maxWidth / scale >= 305.dp && height >= 220.dp
        val inline = height < 48.dp
        val showAge = height >= 115.dp && account.readAt != null
        val available = if (showAge) height - 22.dp else height
        val capacity = (available / 48.dp).toInt().coerceAtLeast(1)
        Column(Modifier.fillMaxSize()) {
            Row(
                Modifier.padding(end = if (reserveDetailsSpace) 64.dp else 0.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Picker(
                    accounts, account, Modifier.weight(1f), { it.displayName }, R.drawable.ic_account,
                    titleSize = if (large) 35 else if (inline) 16 else 23,
                    menuLabel = { item ->
                        if (accounts.count { it.provider == item.provider } > 1) "${item.displayName} · ${item.id}"
                        else item.displayName
                    },
                    onSelect = onSelect,
                )
                if (inline) {
                    val window = windows?.firstOrNull()
                    if (window == null) {
                        Label(quotaStatus(windows), 14)
                    } else {
                        Column(Modifier.width(IntrinsicSize.Max), horizontalAlignment = Alignment.End) {
                            Label(window.name, 13, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Label("剩余 ${percentage(window.remaining)}", 16, Modifier.pixelShift(fromEnd = true), FontWeight.Bold)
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
                    windows.size == 1 && available >= 130.dp -> MainWindow(windows.single(), large && available >= 200.dp)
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

internal val Account.displayName: String
    get() = provider.replaceFirstChar { it.uppercaseChar() }

@Composable
private fun MainWindow(window: QuotaWindow, large: Boolean) {
    val style = LocalStyle.current
    Row(verticalAlignment = Alignment.CenterVertically) {
        Label("${window.name}额度", if (large) 21 else 16, weight = FontWeight.Bold)
        Label("剩余", if (large) 16 else 14, Modifier.padding(start = 14.dp), color = style.colors.onSurfaceVariant)
    }
    Label(
        percentage(window.remaining),
        if (!large) 51 else if (style.showGuides) 87 else 63,
        Modifier.pixelShift(),
        color = style.quotaText,
        weight = FontWeight.Bold,
    )
    Column(verticalArrangement = Arrangement.spacedBy(if (large) 9.dp else 5.dp)) {
        QuotaBar(window.remaining, if (!style.segmentedBar) 10 else if (large) 20 else 12)
        window.resetsAt?.let { Label(resetLabel(it), if (large) 16 else 14, color = style.colors.onSurfaceVariant) }
    }
}

@Composable
internal fun CompactWindow(window: QuotaWindow, showReset: Boolean) {
    val offset = rememberPixelShift()
    Column {
        Layout(content = {
            Label(window.name, 16, weight = FontWeight.Medium)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Label("剩余", 14, Modifier.padding(end = 6.dp))
                Label(percentage(window.remaining), 26, weight = FontWeight.Bold)
            }
        }) { (title, reading), constraints ->
            // 先给右侧整组读数留足宽度，再从标题与读数之间的空白向左移动。
            val group = reading.measure(constraints)
            val end = constraints.maxWidth - group.width
            val name = title.measure(constraints.copy(maxWidth = end))
            val height = maxOf(group.height, name.height)
            layout(constraints.maxWidth, height) {
                name.placeRelative(0, (height - name.height) / 2)
                val shift = offset(end - name.width - 6.dp.roundToPx())
                group.placeRelative(end - shift, (height - group.height) / 2)
            }
        }
        QuotaBar(window.remaining, 8)
        if (showReset && window.resetsAt != null) {
            Label(resetLabel(window.resetsAt), 14, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
internal fun QuotaBar(percent: Double, height: Int) {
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

internal fun totalTokens(count: Long): String = when {
    count >= 100_000_000 -> String.format(Locale.US, "%.2f 亿", count / 1e8)
    count >= 10_000 -> String.format(Locale.US, "%.2f 万", count / 1e4)
    else -> count.toString()
}

@Composable
internal fun Today(today: Usage, width: Dp, height: Dp) {
    val secondary = MaterialTheme.colorScheme.onSurfaceVariant
    val total = totalTokens(today.totalTokens)
    if (height < 108.dp) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Label("今日用量", 14, Modifier.weight(1f))
            Label(total, 18, weight = FontWeight.Bold)
            Label("Token", 13, Modifier.padding(start = 4.dp), color = secondary)
            if (width >= 350.dp) Label("${compactCount(today.calls)} 次调用", 14, Modifier.padding(start = 12.dp))
        }
        return
    }
    val spacious = height >= 140.dp && width >= 305.dp
    val tall = spacious && height >= 165.dp
    Column(
        Modifier.fillMaxSize().padding(top = if (tall) 16.dp else 5.dp, bottom = if (tall) 6.dp else 0.dp),
        verticalArrangement = Arrangement.SpaceBetween,
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Label("今日总用量", if (spacious) 21 else 16, Modifier.weight(1f), FontWeight.Bold)
            Label("${compactCount(today.calls)} 次调用", if (spacious) 16 else 14, color = secondary)
        }
        Row(Modifier.pixelShift()) {
            val size = if (spacious) 40 else 29
            Label(total, if (total.length > 9) size - 8 else size, Modifier.alignByBaseline(), FontWeight.Bold)
            Label("Token", if (spacious) 18 else 14, Modifier.alignByBaseline().padding(start = 8.dp), color = secondary)
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            UsageCount("输入", today.input, spacious)
            UsageCount("输出", today.output, spacious)
            UsageCount("缓存", today.cached, spacious)
        }
    }
}

@Composable
private fun UsageCount(label: String, count: Long, spacious: Boolean) {
    Column(verticalArrangement = Arrangement.spacedBy(if (spacious) 4.dp else 1.dp)) {
        Label(label, if (spacious) 16 else 13, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Label(compactCount(count), if (spacious) 24 else 18, weight = FontWeight.Bold)
    }
}

internal fun compactCount(value: Long): String = when {
    value >= 1_000_000_000L -> String.format(Locale.US, "%.1fB", value / 1e9)
    value >= 1_000_000L -> String.format(Locale.US, "%.1fM", value / 1e6)
    value >= 10_000L -> String.format(Locale.US, "%.1fk", value / 1e3)
    else -> value.toString()
}

internal fun percentage(remaining: Double): String = when {
    remaining > 0 && remaining < 1 -> "<1%"
    remaining > 99 && remaining < 100 -> ">99%"
    else -> "${remaining.roundToInt()}%"
}

private val dayTime = DateTimeFormatter.ofPattern("E HH:mm", Locale.SIMPLIFIED_CHINESE)

internal fun resetLabel(millis: Long) = dayTime.format(Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault())) + " 重置"

internal fun updateLabel(millis: Long, now: Long): String {
    val minutes = (now - millis) / 60_000
    return when {
        minutes < 1 -> "刚刚更新"
        minutes < 60 -> "$minutes 分钟前更新"
        minutes < 1_440 -> "${minutes / 60} 小时前更新"
        else -> "${minutes / 1_440} 天前更新"
    }
}
