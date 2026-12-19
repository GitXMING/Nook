package com.yakun.nook.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextGeometricTransform
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.yakun.nook.BatteryIndicator
import com.yakun.nook.DashboardState
import com.yakun.nook.Host
import com.yakun.nook.R
import com.yakun.nook.Transport
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

private val timeFormat = DateTimeFormatter.ofPattern("HH:mm")
internal fun clock(millis: Long) = timeFormat.format(Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault()))

internal fun headerHeight(height: Dp) = if (height < 480.dp) 48.dp else 58.dp

@Composable
internal fun Header(
    state: DashboardState,
    page: Page,
    now: Long,
    onSelect: (String) -> Unit,
    onSettings: () -> Unit,
    onAdd: () -> Unit,
    onClose: () -> Unit,
) {
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val scale = LocalDensity.current.fontScale.coerceAtLeast(1f)
        val width = maxWidth / scale
        val height = headerHeight(maxHeight)
        val compact = width < 900.dp
        val showClock = width >= 420.dp
        Row(
            Modifier.fillMaxWidth().height(height)
                .padding(start = if (compact) 16.dp else 28.dp, end = if (compact) 4.dp else 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (width >= 720.dp && height / scale >= 34.dp) {
                Brand()
                Rule(if (compact) 14 else 24)
            }
            if (page == Page.Dashboard) {
                val active = state.hosts.first { it.id == state.selectedId }
                Row(
                    Modifier.weight(1f).padding(end = if (showClock) 12.dp else 0.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    HostMenu(state.hosts, active, onSelect, onAdd, Modifier.weight(1f, fill = false))
                    val dotsWidth = 24.dp + 8.dp * (state.hosts.size * 2 - 1)
                    if (state.hosts.size > 1 && width >= 900.dp + dotsWidth) {
                        Spacer(Modifier.width(24.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            state.hosts.forEach {
                                val alpha = if (it.id == active.id) 1f else 0.24f
                                Spacer(Modifier.size(8.dp).background(Color.White.copy(alpha), CircleShape))
                            }
                        }
                    }
                    Rule(if (compact) 10 else 22)
                    Connection(active, compact, width < 340.dp)
                }
            } else if (page == Page.Details) {
                val active = state.hosts.single { it.id == state.selectedId }
                Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
                    Label("用量明细", 19, weight = FontWeight.Bold)
                    Rule(if (compact) 10 else 20)
                    Label(active.name, 17, Modifier.weight(1f, fill = false).padding(end = 12.dp))
                    Connection(active, compact, width < 520.dp)
                }
            } else {
                Label("添加电脑", 19, Modifier.weight(1f), FontWeight.Medium)
            }
            if (showClock) {
                Label(remember(now) { clock(now) }, if (compact) 18 else 21, weight = FontWeight.Bold)
                Rule(if (compact) 8 else 17)
            }
            if (width >= 560.dp) {
                Battery(state.batteryPercent, state.batteryIndicator)
                Rule(if (compact) 8 else 10)
            }
            val settings = page == Page.Dashboard || (page == Page.Pair && state.hosts.isEmpty() && state.pairing == null)
            Box(
                Modifier.size(48.dp).clip(RoundedCornerShape(12.dp))
                    .clickable(onClick = if (settings) onSettings else onClose),
                contentAlignment = Alignment.Center,
            ) {
                if (settings) Symbol(R.drawable.ic_settings, 25.dp, description = "设置")
                else Symbol(R.drawable.ic_close, 22.dp, description = "关闭")
            }
        }
    }
}

@Composable
private fun Brand() {
    val style = LocalStyle.current
    Row {
        Text(
            "Nook",
            style = numberStyle.copy(textGeometricTransform = TextGeometricTransform(scaleX = 1.14f)),
            color = style.colors.onSurface,
            fontWeight = FontWeight.Black,
            fontSize = 28.sp,
            letterSpacing = (-0.6).sp,
        )
        if (style.wallpaper != null) Symbol(R.drawable.ic_moon, 16.dp, Modifier.offset(y = (-2).dp), style.quota)
    }
}

@Composable
private fun Rule(padding: Int) {
    VerticalDivider(
        modifier = Modifier.padding(horizontal = padding.dp).height(20.dp),
        color = MaterialTheme.colorScheme.outline,
    )
}

@Composable
private fun HostMenu(hosts: List<Host>, active: Host, onSelect: (String) -> Unit, onAdd: () -> Unit, modifier: Modifier) {
    var open by remember { mutableStateOf(false) }
    Box(modifier) {
        Row(
            Modifier.height(48.dp).clip(RoundedCornerShape(10.dp)).clickable { open = true },
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(9.dp),
        ) {
            Symbol(R.drawable.ic_monitor, 21.dp)
            Label(active.name, 18, Modifier.weight(1f, fill = false).widthIn(max = 164.dp), FontWeight.Medium)
            ExpandIcon(open)
        }
        NookMenu(open, { open = false }, width = 260.dp) {
            hosts.forEach { host ->
                MenuChoice(host.name, R.drawable.ic_monitor, selected = host.id == active.id) {
                    open = false
                    onSelect(host.id)
                }
            }
            HorizontalDivider(Modifier.padding(horizontal = 16.dp, vertical = 5.dp), color = MaterialTheme.colorScheme.outlineVariant)
            MenuChoice("添加电脑", R.drawable.ic_add) {
                open = false
                onAdd()
            }
        }
    }
}

internal val Transport.label: String get() = when (this) {
    Transport.USB -> "USB"
    Transport.WIFI -> "Wi-Fi"
}

@Composable
private fun Connection(host: Host, compact: Boolean, statusOnly: Boolean) {
    val (color, text) = when {
        host.transport == null -> {
            val last = host.offlineLastAt
            MaterialTheme.colorScheme.error to when {
                last == null || statusOnly -> "离线"
                compact -> "离线 · ${clock(last)}"
                else -> "离线 · 最后更新 ${clock(last)}"
            }
        }
        host.asleep -> Color(0xFFFFCF97) to if (statusOnly) "已休眠" else "${host.transport.label} · 已休眠"
        else -> Color(0xFF64F8A2) to if (statusOnly) "已连接" else "${host.transport.label} 已连接"
    }
    Spacer(Modifier.size(9.dp).background(color, CircleShape))
    Spacer(Modifier.width(if (compact) 6.dp else 10.dp))
    Label(text, if (compact) 15 else 17)
}

@Composable
internal fun Battery(percent: Int?, indicator: BatteryIndicator) {
    val foreground = MaterialTheme.colorScheme.onSurface
    val fill = when (indicator) {
        BatteryIndicator.Error -> MaterialTheme.colorScheme.error
        BatteryIndicator.Plugged, BatteryIndicator.Battery -> foreground
        else -> LocalStyle.current.line
    }
    Canvas(Modifier.size(27.dp, 13.dp)) {
        val body = Size(size.width - 3.dp.toPx(), size.height)
        val inset = 3.dp.toPx()
        drawRoundRect(foreground, size = body, cornerRadius = CornerRadius(inset), style = Stroke(1.5.dp.toPx()))
        drawRoundRect(foreground, Offset(size.width - 1.dp.toPx(), size.height / 3),
            Size(1.5.dp.toPx(), size.height / 3), CornerRadius(1.dp.toPx()))
        if (percent != null) {
            drawRoundRect(fill, Offset(inset, inset),
                Size((body.width - 2 * inset) * percent / 100, body.height - 2 * inset), CornerRadius(1.dp.toPx()))
        }
    }
    Spacer(Modifier.width(5.dp))
    val icon = when (indicator) {
        BatteryIndicator.Error -> R.drawable.ic_warning
        BatteryIndicator.Restoring -> R.drawable.ic_restore
        BatteryIndicator.Paused -> R.drawable.ic_pause
        BatteryIndicator.Charging -> R.drawable.ic_bolt
        BatteryIndicator.Full -> R.drawable.ic_check
        BatteryIndicator.Plugged -> R.drawable.ic_plug
        BatteryIndicator.Battery -> null
    }
    if (icon != null) {
        Symbol(icon, 16.dp, color = fill, description = indicator.label)
        Spacer(Modifier.width(5.dp))
    }
    Label(if (percent == null) "—" else "$percent%", 17, weight = FontWeight.Medium)
}
