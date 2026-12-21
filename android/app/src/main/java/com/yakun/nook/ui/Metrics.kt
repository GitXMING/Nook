package com.yakun.nook.ui

import android.graphics.Bitmap
import android.graphics.Paint
import android.graphics.Typeface
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFontFamilyResolver
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.text
import androidx.compose.ui.text.AnnotatedString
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
import kotlin.math.ceil
import kotlin.math.roundToInt

internal enum class Metric(val title: String, val icon: Int) {
    CPU("CPU", R.drawable.ic_processor),
    MEMORY("内存", R.drawable.ic_memory),
    NETWORK("网络", R.drawable.ic_network),
}

@Composable
internal fun MetricRow(
    metric: Metric,
    history: State<List<Sample>>,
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
        if (stacked) {
            Column(Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
                MetricReading(metric, history, direction, title, compact, short)
                Spacer(Modifier.height(8.dp))
                Chart(metric, history, direction)
            }
        } else if (width < 225.dp) {
            Column(Modifier.fillMaxHeight(), verticalArrangement = Arrangement.Center) {
                MetricReading(metric, history, direction, title, compact, short)
            }
        } else {
            Row(Modifier.fillMaxWidth().fillMaxHeight(), verticalAlignment = Alignment.CenterVertically) {
                Column(
                    Modifier.width(readingWidth).fillMaxHeight().graphicsLayer(),
                    verticalArrangement = Arrangement.Center,
                ) {
                    MetricReading(metric, history, direction, title.takeUnless { short }, compact, short)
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
    history: State<List<Sample>>,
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
    val empty by remember(history) { derivedStateOf { history.value.isEmpty() } }
    if (empty) {
        Label("—", 32)
        return
    }
    when (metric) {
        Metric.MEMORY -> Memory(history, compact)
        Metric.CPU -> {
            val cpu = remember(history) {
                derivedStateOf { history.value.last().cpu?.let { Reading("${it.roundToInt()}%") } }
            }
            val ready by remember(cpu) { derivedStateOf { cpu.value != null } }
            if (ready) LiveNumber(cpu, if (compact) 36 else 51)
            else Label("采集中", 20, color = style.colors.onSurfaceVariant)
        }
        Metric.NETWORK -> {
            val size = when {
                short -> 17
                compact -> 20
                style.showGuides -> 30
                else -> 26
            }
            val down = remember(history, direction) {
                derivedStateOf { if (direction == Direction.Up) null else history.value.last().down?.let(::speedReading) }
            }
            val up = remember(history, direction) {
                derivedStateOf { if (direction == Direction.Down) null else history.value.last().up?.let(::speedReading) }
            }
            val hasDown by remember(down) { derivedStateOf { down.value != null } }
            val hasUp by remember(up) { derivedStateOf { up.value != null } }
            if (hasDown) LiveNumber(down, size, style.download)
            if (hasUp) LiveNumber(up, size, style.upload, upload = true)
            if (!hasDown && !hasUp) Label("采集中", 20, color = style.colors.onSurfaceVariant)
        }
    }
}

@Composable
private fun Memory(history: State<List<Sample>>, small: Boolean) {
    val reading by remember(history) {
        derivedStateOf {
            val sample = history.value.last()
            val bytesPerGiB = 1_073_741_824.0
            decimal(sample.memoryUsed / bytesPerGiB) to (sample.memoryTotal / bytesPerGiB).roundToInt()
        }
    }
    val (used, total) = reading
    val compact = total >= 100 || (!LocalStyle.current.showGuides && used.length > 3)
    val number = when {
        small && total >= 100 -> 19
        small -> 25
        compact -> 31
        else -> 40
    }
    Text(
        modifier = Modifier.pixelShift(),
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

private data class Reading(val number: String, val unit: String? = null)

private fun speedReading(bytesPerSecond: Long): Reading {
    val (value, unit) = when {
        bytesPerSecond >= 1_000_000_000 -> bytesPerSecond / 1e9 to "GB/s"
        bytesPerSecond >= 1_000_000 -> bytesPerSecond / 1e6 to "MB/s"
        bytesPerSecond >= 1_000 -> bytesPerSecond / 1e3 to "KB/s"
        else -> bytesPerSecond.toDouble() to "B/s"
    }
    return Reading(if (bytesPerSecond < 1000) bytesPerSecond.toString() else decimal(value), unit)
}

@Composable
private fun numberPaint(size: Int, color: Color, weight: FontWeight): Paint {
    val density = LocalDensity.current
    val face by LocalFontFamilyResolver.current.resolve(fontWeight = weight)
    return remember(size, color, density, face) {
        Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply {
            this.color = color.toArgb()
            typeface = face as Typeface
            textSize = with(density) { size.sp.toPx() }
            fontFeatureSettings = numberStyle.fontFeatureSettings
        }
    }
}

// Keep the row height fixed. A new value or unit only invalidates the drawing and semantics.
@Composable
private fun LiveNumber(reading: State<Reading?>, size: Int, arrowColor: Color? = null, upload: Boolean = false) {
    val style = LocalStyle.current
    val compact = size <= 20
    val arrowSize = if (compact) 16.dp else 22.dp
    val color = if (style.showGuides || arrowColor == null) style.colors.onSurface else arrowColor
    val normal = numberPaint(size, color, FontWeight.Bold)
    val small = if (arrowColor != null && !compact) numberPaint(size - 4, color, FontWeight.Bold) else normal
    val unit = if (arrowColor != null) {
        numberPaint(if (compact) 14 else if (style.showGuides) 21 else 18, color, FontWeight.Medium)
    } else null
    val metrics = remember(normal) { normal.fontMetricsInt }
    val height = with(LocalDensity.current) { (metrics.descent - metrics.ascent).toDp() }
    val offset = rememberPixelShift()
    Box(
        Modifier.fillMaxWidth().height(height).clipToBounds().semantics {
            reading.value?.let { text = AnnotatedString(if (it.unit == null) it.number else "${it.number} ${it.unit}") }
        }.drawWithContent {
            val value = reading.value ?: return@drawWithContent
            val paint = if (value.number.length > 4) small else normal
            val gap = (if (compact) 3.dp else 5.dp).roundToPx()
            val start = if (arrowColor == null) 0f else (arrowSize.roundToPx() + gap).toFloat()
            val end = start + ceil(paint.measureText(value.number))
            val width = if (unit != null && value.unit != null) end + gap + ceil(unit.measureText(value.unit)) else end
            // 箭头和文字共用这次测量，换单位时不会错开一帧。
            translate(left = offset(this.size.width.toInt() - width.toInt()).toFloat()) {
                this@drawWithContent.drawContent()
                val canvas = drawContext.canvas.nativeCanvas
                fun baseline(font: Paint) = center.y - (font.descent() + font.ascent()) / 2
                canvas.drawText(value.number, start, baseline(paint), paint)
                if (unit != null && value.unit != null) {
                    canvas.drawText(value.unit, end + gap, baseline(unit), unit)
                }
            }
        },
        contentAlignment = Alignment.CenterStart,
    ) {
        if (arrowColor != null) {
            Symbol(
                R.drawable.ic_down, arrowSize, Modifier.rotate(if (upload) 180f else 0f),
                color = arrowColor, description = if (upload) "上传" else "下载",
            )
        }
    }
}

private fun decimal(value: Double) = String.format(Locale.US, "%.1f", value)

// A white texel lets drawBitmapMesh interpolate the vertex colors on API 27.
private val whitePixel = Bitmap.createBitmap(intArrayOf(Color.White.toArgb()), 1, 1, Bitmap.Config.ARGB_8888)

private class Trace(val color: Color, width: Float) {
    val pen = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        this.color = this@Trace.color.toArgb()
        strokeWidth = width
        strokeCap = Paint.Cap.ROUND
    }
    val bottom = color.copy(alpha = 0.04f).toArgb()
    var segments = FloatArray(0)
    var vertices = FloatArray(0)
    var colors = IntArray(0)

    fun reserve(points: Int) {
        if (points * 4 <= vertices.size) return
        val capacity = maxOf(points * 4, vertices.size * 2)
        segments = FloatArray(capacity)
        vertices = FloatArray(capacity)
        colors = IntArray(capacity / 2)
    }
}

@Composable
private fun Chart(metric: Metric, samples: State<List<Sample>>, direction: Direction) {
    val style = LocalStyle.current
    val width = with(LocalDensity.current) { 1.9.dp.toPx() }
    val primary = when {
        metric != Metric.NETWORK -> style.line
        direction == Direction.Up -> style.upload
        else -> style.download
    }
    val line = remember(primary, width) { Trace(primary, width) }
    val upload = if (metric == Metric.NETWORK && direction == Direction.Both) {
        remember(style.upload, width) { Trace(style.upload, width) }
    } else null
    Canvas(Modifier.fillMaxWidth().fillMaxHeight().graphicsLayer()) {
        if (style.showGuides) {
            for (i in 0..4) {
                val y = size.height * i / 4
                drawLine(style.colors.outline, Offset(0f, y), Offset(size.width, y), 1f)
            }
        }
        val history = samples.value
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
            series(history, line) { (if (direction == Direction.Up) it.up else it.down)?.div(peak) }
            if (upload != null) series(history, upload) { it.up?.div(peak) }
        } else if (metric == Metric.CPU) {
            series(history, line) { it.cpu?.div(100.0) }
        } else {
            series(history, line) { it.memoryUsed.toDouble() / it.memoryTotal }
        }
    }
}

private fun DrawScope.series(history: List<Sample>, line: Trace, fraction: (Sample) -> Double?) {
    val radius = 3.5.dp.toPx()
    val canvas = drawContext.canvas.nativeCanvas
    line.reserve(history.size)
    var count = 0
    var previousTime = 0L

    fun finishSegment() {
        if (count > 1) {
            canvas.drawLines(line.segments, 0, (count - 1) * 4, line.pen)
            canvas.drawBitmapMesh(whitePixel, 1, count - 1, line.vertices, 0, line.colors, 0, null)
        }
        count = 0
    }

    // 画真实时间间隔，跨过断线和差分重新采样的空档时另起一段。
    val latest = history.last().at
    for (sample in history) {
        val value = fraction(sample)
        if (value == null || sample.at - previousTime > 2_500) finishSegment()
        if (value == null) continue
        val x = (size.width - radius) * (1f - (latest - sample.at) / 60_000f)
        val y = (size.height - radius) - (size.height - 2 * radius) * value.toFloat()
        // One mesh row per reading, from the line to the bottom. Alpha follows screen Y.
        val i = count * 4
        if (count > 0) {
            line.segments[i - 4] = line.vertices[i - 4]
            line.segments[i - 3] = line.vertices[i - 3]
            line.segments[i - 2] = x
            line.segments[i - 1] = y
        }
        line.vertices[i] = x
        line.vertices[i + 1] = y
        line.vertices[i + 2] = x
        line.vertices[i + 3] = size.height
        line.colors[count * 2] = line.color.copy(alpha = 0.38f - 0.34f * y / size.height).toArgb()
        line.colors[count * 2 + 1] = line.bottom
        count++
        previousTime = sample.at
    }
    val last = (count - 1) * 4
    finishSegment()
    if (last >= 0) drawCircle(line.color, radius, Offset(line.vertices[last], line.vertices[last + 1]))
}
