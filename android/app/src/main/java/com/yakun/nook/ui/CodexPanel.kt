package com.yakun.nook.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.yakun.nook.Account
import com.yakun.nook.Codex
import com.yakun.nook.QuotaWindow
import com.yakun.nook.R
import com.yakun.nook.Usage
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.roundToInt

@Composable
internal fun CodexPanel(codex: Codex?, now: Long, modifier: Modifier) {
    val style = LocalStyle.current
    val accounts = codex?.accounts
    var selection by rememberSaveable { mutableStateOf<String?>(null) }
    val account = accounts?.find { it.name == selection } ?: accounts?.firstOrNull()
    val multiple = accounts != null && accounts.size > 1
    var lastRead by rememberSaveable { mutableStateOf<Long?>(null) }
    LaunchedEffect(account) {
        if (account != null) lastRead = account.readAt
    }
    val age = (account?.readAt ?: lastRead)?.let { updateLabel(it, now) }

    val panel = if (style.showGuides) modifier.padding(top = 4.dp) else modifier.padding(bottom = 13.dp)
    Column(panel) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Label("Codex", 35, weight = FontWeight.Bold)
            Spacer(Modifier.weight(1f))
            if (multiple && account != null) {
                AccountMenu(accounts, account.name) { selection = it.name }
            } else if (!style.showGuides && age != null) {
                Label(age, 16, color = style.colors.onSurfaceVariant)
            }
        }
        if (age != null && (style.showGuides || multiple)) {
            Label(age, 16, color = style.colors.onSurfaceVariant)
        }

        val windowSpacing = when {
            account?.windows?.size != 1 -> Modifier
            style.showGuides -> Modifier.padding(vertical = 16.dp)
            else -> Modifier.padding(bottom = 14.dp)
        }
        Column(Modifier.weight(1f).fillMaxWidth().then(windowSpacing), verticalArrangement = Arrangement.SpaceEvenly) {
            when {
                codex == null -> Label("暂无数据", 19, color = style.colors.onSurfaceVariant)
                accounts == null -> Label("额度暂不可用", 19, color = style.colors.onSurfaceVariant)
                account == null || account.windows.isEmpty() -> Label("暂无额度数据", 19, color = style.colors.onSurfaceVariant)
                account.windows.size == 1 -> MainWindow(account.windows.single())
                else -> account.windows.forEach { CompactWindow(it) }
            }
        }
        if (style.showGuides) HorizontalDivider(color = style.colors.outline)
        Column(
            Modifier.fillMaxHeight(if (style.showGuides) 0.415f else 0.40f),
            verticalArrangement = Arrangement.SpaceEvenly,
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Label("今日总用量", 21, weight = FontWeight.Bold)
                Spacer(Modifier.weight(1f))
                Label("Magpie", 15, color = style.colors.onSurfaceVariant)
            }
            if (codex?.today == null) {
                Label(if (codex == null) "暂无数据" else "用量暂不可用", 18, color = style.colors.onSurfaceVariant)
            } else {
                Today(codex.today)
            }
        }
    }
}

@Composable
private fun AccountMenu(accounts: List<Account>, selectedName: String, onSelect: (Account) -> Unit) {
    var open by rememberSaveable { mutableStateOf(false) }
    Box {
        Row(
            Modifier.heightIn(min = 48.dp).clickable { open = true },
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Label(selectedName, 17, Modifier.weight(1f, fill = false))
            Symbol(R.drawable.ic_expand, 18.dp)
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            accounts.forEach { account ->
                DropdownMenuItem(
                    text = { Label(account.name, 16) },
                    trailingIcon = { if (account.name == selectedName) Symbol(R.drawable.ic_check) },
                    onClick = {
                        open = false
                        onSelect(account)
                    },
                )
            }
        }
    }
}

@Composable
private fun MainWindow(window: QuotaWindow) {
    val style = LocalStyle.current
    Label("${window.name}额度", 21, weight = FontWeight.Bold)
    if (style.showGuides) Label("剩余", 18, color = style.colors.onSurfaceVariant)
    Row(verticalAlignment = Alignment.CenterVertically) {
        if (!style.showGuides) Label("剩余", 18, Modifier.padding(end = 13.dp))
        Label(
            percentage(window.remaining),
            if (style.showGuides) 87 else 63,
            color = style.quotaText,
            weight = FontWeight.Bold,
        )
    }
    QuotaBar(window.remaining, if (style.segmentedBar) 20 else 10)
    window.resetsAt?.let { Label(resetLabel(it), 16, color = style.colors.onSurfaceVariant) }
}

@Composable
private fun CompactWindow(window: QuotaWindow) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Label("${window.name}额度", 18, Modifier.weight(1f), FontWeight.Bold)
        Label("剩余", 14, Modifier.padding(end = 6.dp))
        Label(percentage(window.remaining), 26, weight = FontWeight.Bold)
    }
    QuotaBar(window.remaining, 8)
    window.resetsAt?.let { Label(resetLabel(it), 14, color = MaterialTheme.colorScheme.onSurfaceVariant) }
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
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Label(total, if (total.length > 8) 28 else 36, Modifier.alignByBaseline(), FontWeight.Bold)
        Label("Token", 15, Modifier.alignByBaseline().padding(start = 7.dp), color = style.colors.onSurfaceVariant)
        Spacer(Modifier.weight(1f))
        Label("${compactCount(today.calls)} 次调用", 15, Modifier.alignByBaseline())
    }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        UsageCount("输入", today.input)
        UsageCount("输出", today.output)
        UsageCount("缓存", today.cached)
    }
}

@Composable
private fun UsageCount(label: String, count: Long) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Label(label, 14, color = LocalStyle.current.colors.onSurfaceVariant)
        Label(compactCount(count), 15, Modifier.padding(start = 4.dp), FontWeight.Medium)
    }
}

private fun compactCount(value: Long): String = when {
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

private fun updateLabel(millis: Long, now: Long): String {
    val minutes = (now - millis) / 60_000
    return when {
        minutes < 1 -> "刚刚更新"
        minutes < 60 -> "$minutes 分钟前更新"
        minutes < 1_440 -> "${minutes / 60} 小时前更新"
        else -> "${minutes / 1_440} 天前更新"
    }
}
