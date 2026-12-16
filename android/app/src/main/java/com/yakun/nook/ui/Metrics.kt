package com.yakun.nook.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.width
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.yakun.nook.R
import com.yakun.nook.Sample
import java.util.Locale
import kotlin.math.roundToInt

private enum class Metric(val title: String, val icon: Int) {
    CPU("CPU", R.drawable.ic_processor),
    MEMORY("内存", R.drawable.ic_memory),
    NETWORK("网络", R.drawable.ic_network),
}

@Composable
internal fun Metrics(history: List<Sample>, modifier: Modifier) {
    val style = LocalStyle.current
    Column(modifier) {
        MetricRow(Metric.CPU, history)
        if (style.showGuides) HorizontalDivider(color = style.colors.outline)
        MetricRow(Metric.MEMORY, history)
        if (style.showGuides) HorizontalDivider(color = style.colors.outline)
        MetricRow(Metric.NETWORK, history)
    }
}

@Composable
private fun ColumnScope.MetricRow(metric: Metric, history: List<Sample>) {
    val style = LocalStyle.current
    Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.width(if (style.showGuides) 185.dp else 155.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (style.showGuides) {
                    Symbol(metric.icon, 26.dp)
                    Spacer(Modifier.width(14.dp))
                }
                Label(metric.title, 22, weight = FontWeight.Bold)
            }
            Spacer(Modifier.height(if (style.showGuides) 12.dp else 6.dp))
            val last = history.lastOrNull()
            when {
                last == null -> Label("—", 32)
                metric == Metric.MEMORY -> Memory(last)
                metric == Metric.CPU && last.cpu != null -> Label("${last.cpu.roundToInt()}%", 51, weight = FontWeight.Bold)
                metric == Metric.NETWORK && last.down != null && last.up != null -> {
                    Speed(last.down, style.download, upload = false)
                    Speed(last.up, style.upload, upload = true)
                }
                else -> Label("采集中", 20, color = style.colors.onSurfaceVariant)
            }
        }
        Column(Modifier.fillMaxHeight(if (style.showGuides) 0.70f else 0.78f).offset(y = 7.dp)) {
            Label("最近 60 秒", 14, color = style.colors.onSurfaceVariant)
            Spacer(Modifier.height(6.dp))
            Chart(metric, history)
        }
    }
}

@Composable
private fun Memory(sample: Sample) {
    val bytesPerGiB = 1_073_741_824.0
    val total = (sample.memoryTotal / bytesPerGiB).roundToInt()
    val used = decimal(sample.memoryUsed / bytesPerGiB)
    val compact = total >= 100 || (!LocalStyle.current.showGuides && used.length > 3)
    Text(
        text = buildAnnotatedString {
            withStyle(SpanStyle(fontSize = if (compact) 31.sp else 40.sp, fontWeight = FontWeight.Bold)) {
                append(used)
            }
            withStyle(SpanStyle(fontSize = if (compact) 19.sp else 25.sp, fontWeight = FontWeight.Medium)) {
                append(" / $total")
            }
            append(" GB")
        },
        color = MaterialTheme.colorScheme.onSurface,
        fontSize = if (compact) 17.sp else 21.sp,
        style = numberStyle,
        maxLines = 1,
    )
}

@Composable
private fun Speed(bytesPerSecond: Long, color: Color, upload: Boolean) {
    val (value, unit) = when {
        bytesPerSecond >= 1_000_000_000 -> bytesPerSecond / 1e9 to "GB/s"
        bytesPerSecond >= 1_000_000 -> bytesPerSecond / 1e6 to "MB/s"
        bytesPerSecond >= 1_000 -> bytesPerSecond / 1e3 to "KB/s"
        else -> bytesPerSecond.toDouble() to "B/s"
    }
    val style = LocalStyle.current
    val formatted = if (bytesPerSecond < 1000) bytesPerSecond.toString() else decimal(value)
    val numberSize = if (style.showGuides) 30 else 26
    Row(horizontalArrangement = Arrangement.spacedBy(5.dp), verticalAlignment = Alignment.CenterVertically) {
        Symbol(
            R.drawable.ic_down, 22.dp, Modifier.rotate(if (upload) 180f else 0f),
            color = color, description = if (upload) "上传" else "下载",
        )
        val foreground = if (style.showGuides) style.colors.onSurface else color
        Label(
            formatted,
            if (formatted.length > 4) numberSize - 4 else numberSize,
            weight = FontWeight.Bold,
            color = foreground,
        )
        Label(unit, if (style.showGuides) 21 else 18, weight = FontWeight.Medium, color = foreground)
    }
}

private fun decimal(value: Double) = String.format(Locale.US, "%.1f", value)

private class Trace(val color: Color) {
    val fill = Brush.verticalGradient(listOf(color.copy(alpha = 0.38f), color.copy(alpha = 0.04f)))
    val path = Path()
}

@Composable
private fun Chart(metric: Metric, history: List<Sample>) {
    val style = LocalStyle.current
    val width = with(LocalDensity.current) { 1.9.dp.toPx() }
    val pen = remember(width) { Stroke(width, cap = StrokeCap.Round, join = StrokeJoin.Round) }
    val primary = if (metric == Metric.NETWORK) style.download else style.line
    val line = remember(primary) { Trace(primary) }
    val upload = if (metric == Metric.NETWORK) remember(style.upload) { Trace(style.upload) } else null
    Canvas(Modifier.fillMaxWidth().fillMaxHeight()) {
        if (style.showGuides) {
            for (i in 0..4) {
                val y = size.height * i / 4
                drawLine(style.colors.outline, Offset(0f, y), Offset(size.width, y), 1f)
            }
        }
        if (history.isEmpty()) return@Canvas
        if (upload != null) {
            // 两条线使用同一刻度，上下行为空的采样不参与定标。
            val peak = history.fold(1L) { max, sample ->
                maxOf(max, sample.up ?: max, sample.down ?: max)
            } * 1.12
            series(history, line, pen) { it.down?.div(peak) }
            series(history, upload, pen) { it.up?.div(peak) }
        } else if (metric == Metric.CPU) {
            series(history, line, pen) { it.cpu?.div(100.0) }
        } else {
            series(history, line, pen) { it.memoryUsed.toDouble() / it.memoryTotal }
        }
    }
}

private fun DrawScope.series(history: List<Sample>, line: Trace, pen: Stroke, fraction: (Sample) -> Double?) {
    val radius = 3.5.dp.toPx()
    val trace = line.path
    var start = 0f
    var tail: Offset? = null
    var previousTime = 0L

    fun finishSegment() {
        val end = tail ?: return
        drawPath(trace, line.color, style = pen)
        trace.lineTo(end.x, size.height)
        trace.lineTo(start, size.height)
        trace.close()
        drawPath(trace, line.fill)
        trace.reset()
        tail = null
    }

    // 画真实时间间隔，跨过断线和差分重新采样的空档时另起一段。
    val latest = history.last().at
    for (sample in history) {
        val value = fraction(sample)
        if (value == null || sample.at - previousTime > 2_500) finishSegment()
        if (value == null) continue
        val x = (size.width - radius) * (1f - (latest - sample.at) / 60_000f)
        val y = (size.height - radius) - (size.height - 2 * radius) * value.toFloat()
        if (tail == null) {
            start = x
            trace.moveTo(x, y)
        } else {
            trace.lineTo(x, y)
        }
        tail = Offset(x, y)
        previousTime = sample.at
    }
    val latestPoint = tail
    finishSegment()
    latestPoint?.let { drawCircle(line.color, radius, it) }
}
