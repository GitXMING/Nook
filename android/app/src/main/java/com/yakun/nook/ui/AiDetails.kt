package com.yakun.nook.ui

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.yakun.nook.Account
import com.yakun.nook.AiSummary
import com.yakun.nook.Host
import com.yakun.nook.Usage
import java.util.Locale

@Composable
internal fun AiDetails(host: Host, now: Long) {
    val ai = host.ai
    if (ai == null) {
        NoUsage(host)
        return
    }
    val colors = MaterialTheme.colorScheme
    BoxWithConstraints(Modifier.fillMaxSize()) {
        if (ai.checkedAt == null) {
            Label("采集中", 19, Modifier.align(Alignment.Center))
            return@BoxWithConstraints
        }
        val scale = LocalDensity.current.fontScale.coerceAtLeast(1f)
        val compact = maxHeight / scale < 440.dp
        val margin = if (compact) 16.dp else 28.dp
        val columns = if ((maxWidth - margin * 2) / scale >= 640.dp) 2 else 1
        val gap = if (compact) 10.dp else 20.dp
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState())
                .padding(horizontal = margin, vertical = gap),
            verticalArrangement = Arrangement.spacedBy(gap),
        ) {
            if (ai.shareQuotas) {
                val accounts = ai.accounts
                if (accounts.isNullOrEmpty()) {
                    Label(if (accounts == null) "额度暂不可用" else "暂无订阅", 17)
                } else {
                    accounts.chunked(columns).forEach { group ->
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(margin)) {
                            group.forEach { account ->
                                AccountDetails(account, now, compact, Modifier.weight(1f))
                            }
                        }
                    }
                }
                HorizontalDivider(color = colors.outline)
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                val title = if (ai.shareTotal || ai.shareProviders) "今日用量" else "数据来源"
                Label(title, if (compact) 18 else 23, Modifier.weight(1f), FontWeight.Bold)
                Label("${ai.source} · ${updateLabel(ai.checkedAt, now)}", 14, color = colors.onSurfaceVariant)
            }
            if (ai.shareTotal || ai.shareProviders) UsageTable(ai, compact)
        }
    }
}

@Composable
private fun AccountDetails(account: Account, now: Long, compact: Boolean, modifier: Modifier) {
    val colors = MaterialTheme.colorScheme
    Column(modifier, verticalArrangement = Arrangement.spacedBy(if (compact) 6.dp else 14.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Label(account.displayName, if (compact) 19 else 25, weight = FontWeight.Bold)
            Label(account.id, 12, Modifier.weight(1f).padding(horizontal = 10.dp), color = colors.onSurfaceVariant)
            account.readAt?.let { Label(updateLabel(it, now), 13, color = colors.onSurfaceVariant) }
        }
        val windows = account.windows
        if (windows.isNullOrEmpty()) {
            Label(quotaStatus(windows), 16)
        } else {
            windows.forEach { window ->
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Label(window.name, if (compact) 15 else 17, Modifier.weight(1f))
                        window.resetsAt?.let { Label(resetLabel(it), 13, color = colors.onSurfaceVariant) }
                        Label("剩余", 13, Modifier.padding(start = 12.dp, end = 5.dp), color = colors.onSurfaceVariant)
                        Label(percentage(window.remaining), if (compact) 20 else 26, weight = FontWeight.Bold)
                    }
                    QuotaBar(window.remaining, if (compact) 6 else 9)
                }
            }
        }
    }
}

@Composable
private fun UsageTable(ai: AiSummary, compact: Boolean) {
    val colors = MaterialTheme.colorScheme
    val scale = LocalDensity.current.fontScale.coerceAtLeast(1f)
    val rows = buildList {
        if (ai.shareTotal && ai.total != null) add("全部" to ai.total)
        ai.providers?.forEach { add(it.provider to it.usage) }
    }
    if (rows.isNotEmpty()) {
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val width = maxWidth
            Row(
                Modifier.horizontalScroll(rememberScrollState()).widthIn(min = width),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                val line = (if (compact) 33.dp else 46.dp) * scale
                @Composable
                fun Field(title: String, value: ((Usage) -> Long)? = null) {
                    val align = if (value == null) Alignment.CenterStart else Alignment.CenterEnd
                    Column(Modifier.width(IntrinsicSize.Max).padding(horizontal = 4.dp)) {
                        Box(Modifier.fillMaxWidth().heightIn(min = line), contentAlignment = align) {
                            Label(title, 14, color = colors.onSurfaceVariant)
                        }
                        rows.forEachIndexed { index, (label, usage) ->
                            val total = ai.total != null && index == 0
                            val text = if (value == null) label else String.format(Locale.US, "%,d", value(usage))
                            Box(Modifier.fillMaxWidth().heightIn(min = line), contentAlignment = align) {
                                Label(
                                    text, if (compact) 15 else 18,
                                    weight = if (total) FontWeight.Bold else FontWeight.Normal,
                                    color = if (total) colors.primary else colors.onSurface)
                            }
                        }
                    }
                }
                Field("服务商")
                Field("Token") { it.totalTokens }
                Field("输入") { it.input }
                Field("输出") { it.output }
                Field("缓存") { it.cached }
                Field("调用次数") { it.calls }
            }
        }
    }
    if (ai.shareTotal && ai.total == null) Label("今日总用量暂不可用", 16)
    if (ai.shareProviders && ai.providers.isNullOrEmpty()) {
        Label(if (ai.providers == null) "服务商分项暂不可用" else "暂无服务商分项", 16)
    }
}
