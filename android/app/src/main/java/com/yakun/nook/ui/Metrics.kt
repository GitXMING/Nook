package com.yakun.nook.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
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
import com.yakun.nook.Direction
import com.yakun.nook.R
import com.yakun.nook.Sample
import java.util.Locale
import kotlin.math.roundToInt

internal enum class Metric(val title: String, val icon: Int) {
    CPU("CPU", R.drawable.ic_processor),
    MEMORY("内存", R.drawable.ic_memory),
    NETWORK("网络", R.drawable.ic_network),
}

@Composable
internal fun Metrics(history: List<Sample>, modifier: Modifier) {
    val style = LocalStyle.current
    Column(modifier) {
        Metric.entries.forEach { metric ->
            if (style.showGuides && metric != Metric.CPU) HorizontalDivider(color = style.colors.outline)
            MetricRow(metric, history, Modifier.weight(1f).fillMaxWidth())
        }
    }
}

@Composable
internal fun MetricRow(
    metric: Metric,
    history: List<Sample>,
    modifier: Modifier,
    direction: Direction = Direction.Both,
) {
    val style = LocalStyle.current
    BoxWithConstraints(modifier) {
        val scale = LocalDensity.current.fontScale.coerceAtLeast(1f)
        val height = maxHeight / scale
        val width = maxWidth / scale
        val compact = height < 135.dp || width < 365.dp
        val short = height < 86.dp
        val stacked = width < 290.dp && height >= 145.dp
        val title = when (direction) {
            Direction.Both -> metric.title
            Direction.Down -> "下载"
            Direction.Up -> "上传"
        }
        val readingWidth = when {
            short || width < 290.dp -> 140.dp
            compact -> 158.dp
            style.showGuides -> 196.dp
            else -> 168.dp
        } * scale
        val last = history.lastOrNull()
        if (stacked) {
            Column(Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
                MetricReading(metric, last, direction, title, compact, short)
                Spacer(Modifier.height(8.dp))
                Chart(metric, history, direction)
            }
        } else if (width < 225.dp) {
            Column(Modifier.fillMaxHeight(), verticalArrangement = Arrangement.Center) {
                MetricReading(metric, last, direction, title, compact, short)
            }
        } else {
            Row(Modifier.fillMaxWidth().fillMaxHeight(), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.width(readingWidth)) {
                    MetricReading(metric, last, direction, title.takeUnless { short }, compact, short)
                }
                Column(Modifier.weight(1f).fillMaxHeight(if (compact) 0.85f else 0.72f)) {
                    if (short) {
                        Label(title, 15, weight = FontWeight.Bold)
                    } else {
                        Label("最近 60 秒", 14, color = style.colors.onSurfaceVariant)
                    }
                    Spacer(Modifier.height(if (short) 3.dp else 6.dp))
                    Chart(metric, history, direction)
                }
            }
        }
    }
}

@Composable
private fun MetricReading(
    metric: Metric,
    last: Sample?,
    direction: Direction,
    title: String?,
    compact: Boolean,
    short: Boolean,
) {
    val style = LocalStyle.current
    if (title != null) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (style.showGuides) {
                Symbol(metric.icon, if (compact) 18.dp else 26.dp)
                Spacer(Modifier.width(if (compact) 8.dp else 14.dp))
            }
            Label(title, if (short) 14 else if (compact) 16 else 22, weight = FontWeight.Bold)
        }
        Spacer(Modifier.height(if (compact) 3.dp else if (style.showGuides) 12.dp else 6.dp))
    }
    when {
        last == null -> Label("—", 32)
        metric == Metric.MEMORY -> Memory(last, compact)
        metric == Metric.CPU && last.cpu != null ->
            Label("${last.cpu.roundToInt()}%", if (compact) 36 else 51, weight = FontWeight.Bold)
        metric == Metric.NETWORK -> {
            val size = when {
                short -> 17
                compact -> 20
                style.showGuides -> 30
                else -> 26
            }
            val down = last.down.takeUnless { direction == Direction.Up }
            val up = last.up.takeUnless { direction == Direction.Down }
            if (down == null && up == null) {
                Label("采集中", 20, color = style.colors.onSurfaceVariant)
            } else {
                if (down != null) Speed(down, style.download, size, upload = false)
                if (up != null) Speed(up, style.upload, size, upload = true)
            }
        }
        else -> Label("采集中", 20, color = style.colors.onSurfaceVariant)
    }
}

@Composable
private fun Memory(sample: Sample, small: Boolean) {
    val bytesPerGiB = 1_073_741_824.0
    val total = (sample.memoryTotal / bytesPerGiB).roundToInt()
    val used = decimal(sample.memoryUsed / bytesPerGiB)
    val compact = total >= 100 || (!LocalStyle.current.showGuides && used.length > 3)
    val number = when {
        small && total >= 100 -> 19
        small -> 25
        compact -> 31
        else -> 40
    }
    Text(
        text = buildAnnotatedString {
            withStyle(SpanStyle(fontSize = number.sp, fontWeight = FontWeight.Bold)) {
                append(used)
            }
            withStyle(SpanStyle(fontSize = if (small) 15.sp else if (compact) 19.sp else 25.sp, fontWeight = FontWeight.Medium)) {
                append(" / $total")
            }
            append(" GB")
        },
        color = MaterialTheme.colorScheme.onSurface,
        fontSize = if (small) 14.sp else if (compact) 17.sp else 21.sp,
        style = numberStyle,
        maxLines = 1,
    )
}

@Composable
private fun Speed(bytesPerSecond: Long, color: Color, numberSize: Int, upload: Boolean) {
    val (value, unit) = when {
        bytesPerSecond >= 1_000_000_000 -> bytesPerSecond / 1e9 to "GB/s"
        bytesPerSecond >= 1_000_000 -> bytesPerSecond / 1e6 to "MB/s"
        bytesPerSecond >= 1_000 -> bytesPerSecond / 1e3 to "KB/s"
        else -> bytesPerSecond.toDouble() to "B/s"
    }
    val style = LocalStyle.current
    val formatted = if (bytesPerSecond < 1000) bytesPerSecond.toString() else decimal(value)
    val compact = numberSize <= 20
    Row(horizontalArrangement = Arrangement.spacedBy(if (compact) 3.dp else 5.dp), verticalAlignment = Alignment.CenterVertically) {
        Symbol(
            R.drawable.ic_down, if (compact) 16.dp else 22.dp, Modifier.rotate(if (upload) 180f else 0f),
            color = color, description = if (upload) "上传" else "下载",
        )
        val foreground = if (style.showGuides) style.colors.onSurface else color
        Label(
            formatted,
            if (formatted.length > 4 && !compact) numberSize - 4 else numberSize,
            weight = FontWeight.Bold,
            color = foreground,
        )
        Label(unit, if (compact) 14 else if (style.showGuides) 21 else 18, weight = FontWeight.Medium, color = foreground)
    }
}

private fun decimal(value: Double) = String.format(Locale.US, "%.1f", value)

private class Trace(val color: Color) {
    val fill = Brush.verticalGradient(listOf(color.copy(alpha = 0.38f), color.copy(alpha = 0.04f)))
    val path = Path()
}

@Composable
private fun Chart(metric: Metric, history: List<Sample>, direction: Direction) {
    val style = LocalStyle.current
    val width = with(LocalDensity.current) { 1.9.dp.toPx() }
    val pen = remember(width) { Stroke(width, cap = StrokeCap.Round, join = StrokeJoin.Round) }
    val primary = when {
        metric != Metric.NETWORK -> style.line
        direction == Direction.Up -> style.upload
        else -> style.download
    }
    val line = remember(primary) { Trace(primary) }
    val upload = if (metric == Metric.NETWORK && direction == Direction.Both) {
        remember(style.upload) { Trace(style.upload) }
    } else null
    Canvas(Modifier.fillMaxWidth().fillMaxHeight()) {
        if (style.showGuides) {
            for (i in 0..4) {
                val y = size.height * i / 4
                drawLine(style.colors.outline, Offset(0f, y), Offset(size.width, y), 1f)
            }
        }
        if (history.isEmpty()) return@Canvas
        if (metric == Metric.NETWORK) {
            // 只按可见方向定标，双向曲线共享刻度。
            val peak = history.fold(1L) { max, sample ->
                when (direction) {
                    Direction.Up -> maxOf(max, sample.up ?: max)
                    Direction.Down -> maxOf(max, sample.down ?: max)
                    Direction.Both -> maxOf(max, sample.up ?: max, sample.down ?: max)
                }
            } * 1.12
            series(history, line, pen) { (if (direction == Direction.Up) it.up else it.down)?.div(peak) }
            if (upload != null) series(history, upload, pen) { it.up?.div(peak) }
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
