package com.yakun.nook.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.yakun.nook.BoardLayout
import com.yakun.nook.DashboardState
import com.yakun.nook.Host
import com.yakun.nook.R
import com.yakun.nook.Tile
import com.yakun.nook.TileKind
import kotlin.math.roundToInt

private val gridPadding = Modifier.fillMaxSize().padding(horizontal = 8.dp, vertical = 2.dp)
private fun gridColumns(width: Dp, scale: Float) = (width / scale / 170.dp).toInt().coerceAtLeast(1)
private fun gridRows(height: Dp, scale: Float) = (height / scale / 86.dp).toInt().coerceAtLeast(1)

@Composable
internal fun CustomBoard(state: DashboardState, host: Host, now: Long) {
    BoxWithConstraints(gridPadding) {
        val scale = LocalDensity.current.fontScale.coerceAtLeast(1f)
        val columns = gridColumns(maxWidth, scale)
        val rows = gridRows(maxHeight, scale)
        val layout = state.layout
        val arranged = remember(layout, columns, rows) { layout.arrange(columns, rows, false) }
        if (arranged != null) {
            TileGrid(arranged, state, host, now, Modifier.fillMaxSize())
        } else {
            // A smaller window may have fewer cells than saved tiles. Keep the original intact.
            val pageRows = gridRows(maxHeight - 48.dp, scale)
            val capacity = columns * pageRows
            val pages = (layout.tiles.size + capacity - 1) / capacity
            var index by remember(layout, capacity) { mutableIntStateOf(0) }
            val page = remember(layout, columns, pageRows, index) {
                val slice = layout.tiles.drop(index * capacity).take(capacity)
                layout.copy(columns = columns, rows = pageRows, tiles = slice.mapIndexed { i, tile ->
                    tile.copy(x = i % columns, y = i / columns, w = 1, h = 1)
                })
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                TileGrid(page, state, host, now, Modifier.fillMaxWidth().weight(1f))
                TextButton(onClick = { index = (index + 1) % pages }) {
                    Text("${index + 1} / $pages   下一页")
                }
            }
        }
    }
}

@Composable
internal fun BoardEditor(
    state: DashboardState,
    host: Host,
    now: Long,
    onSave: (BoardLayout) -> Unit,
    onCancel: () -> Unit,
) {
    BackHandler(onBack = onCancel)
    var draft by remember { mutableStateOf(state.layout) }
    val showAi = remember { host.ai != null }
    var options by remember { mutableStateOf<Int?>(null) }
    var library by remember { mutableStateOf(false) }
    var full by remember { mutableStateOf(false) }
    var conflict by remember { mutableStateOf(false) }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val scale = LocalDensity.current.fontScale.coerceAtLeast(1f)
        val bar = if (maxHeight < 480.dp) 48.dp else 58.dp
        val available = maxHeight - bar - 4.dp
        val columns = gridColumns(maxWidth - 16.dp, scale)
        val rows = gridRows(available, scale)
        val board = remember(draft, columns, rows) {
            draft.arrange(columns, rows, showAi)
                ?: checkNotNull(draft.arrange(columns, (draft.tiles.size + columns - 1) / columns, showAi))
        }
        val colors = MaterialTheme.colorScheme
        fun change(next: BoardLayout) {
            full = false
            draft = next
            options = null
        }
        Column {
            Row(
                Modifier.fillMaxWidth().height(bar).padding(horizontal = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TextButton(onClick = onCancel) { Text("取消") }
                val title = when {
                    conflict -> "位置冲突"
                    full -> "空间不足，请缩小或移除组件"
                    else -> "编辑布局"
                }
                Label(title, 16, Modifier.weight(1f).padding(start = 8.dp), FontWeight.Bold,
                    if (conflict || full) colors.error else colors.onSurface)
                Box {
                    TextButton(onClick = { library = true }) {
                        Symbol(R.drawable.ic_add, 18.dp, color = colors.primary)
                        Text("添加组件")
                    }
                    DropdownMenu(expanded = library, onDismissRequest = { library = false }) {
                        TileKind.entries.forEach { kind ->
                            DropdownMenuItem(
                                text = { Label(kind.title, 16) },
                                onClick = {
                                    library = false
                                    val next = board.add(kind)
                                    if (next == null) full = true else change(next)
                                },
                            )
                        }
                    }
                }
                TextButton(onClick = { onSave(board) }, enabled = board.tiles.isNotEmpty()) {
                    Text("完成", fontWeight = FontWeight.Bold)
                }
            }
            Box(gridPadding) {
                val size = if (board.rows <= rows) Modifier.fillMaxSize() else
                    Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).height(86.dp * scale * board.rows)
                TileGrid(board, state, host, now, size, onChange = ::change,
                    onOptions = { options = it }, onConflict = { conflict = it })
            }
        }
        options?.let { index ->
            TileOptions(
                tile = board.tiles[index],
                host = host,
                onApply = { change(board.replace(index, it)) },
                onRemove = { change(board.copy(tiles = board.tiles.filterIndexed { i, _ -> i != index })) },
                onDismiss = { options = null },
            )
        }
    }
}

private fun BoardLayout.replace(index: Int, tile: Tile) = copy(tiles = tiles.toMutableList().also { it[index] = tile })

private data class Preview(val tile: Tile, val valid: Boolean)

@Composable
private fun TileGrid(
    board: BoardLayout,
    state: DashboardState,
    host: Host,
    now: Long,
    modifier: Modifier,
    onChange: ((BoardLayout) -> Unit)? = null,
    onOptions: ((Int) -> Unit)? = null,
    onConflict: ((Boolean) -> Unit)? = null,
) {
    val colors = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(10.dp)
    BoxWithConstraints(modifier.clipToBounds()) {
        val width = maxWidth / board.columns
        val height = maxHeight / board.rows
        var preview by remember(board, width, height) { mutableStateOf<Preview?>(null) }
        fun place(tile: Tile) = Modifier.offset(width * tile.x, height * tile.y)
            .size(width * tile.w, height * tile.h).padding(3.dp)
        if (onChange != null) {
            Canvas(Modifier.fillMaxSize()) {
                val dx = size.width / board.columns
                val dy = size.height / board.rows
                for (x in 0..board.columns) for (y in 0..board.rows) {
                    drawCircle(colors.primary.copy(alpha = 0.6f), 2.dp.toPx(), Offset(x * dx, y * dy))
                }
            }
        }
        board.tiles.forEachIndexed { index, tile ->
            key(index, tile.kind) {
                val position = place(tile)
                val edit = if (onChange == null) Modifier else Modifier
                    .background(colors.surface.copy(alpha = 0.78f), shape)
                    .border(1.dp, colors.outline, shape)
                    .pointerInput(board, width, height) {
                        var distance = Offset.Zero
                        var right = false
                        var bottom = false
                        fun reset() {
                            preview = null
                            onConflict?.invoke(false)
                        }
                        detectDragGestures(
                            onDragStart = { start ->
                                distance = Offset.Zero
                                val edgeX = size.width - start.x
                                val edgeY = size.height - start.y
                                val corner = edgeX <= 48.dp.toPx() && edgeY <= 48.dp.toPx()
                                right = corner || edgeX <= 18.dp.toPx()
                                bottom = corner || edgeY <= 18.dp.toPx()
                            },
                            onDragCancel = ::reset,
                            onDragEnd = {
                                val target = preview
                                if (target != null && target.valid) onChange(board.replace(index, target.tile))
                                reset()
                            },
                        ) { change, delta ->
                            change.consume()
                            distance += delta
                            val dx = (distance.x / width.toPx()).roundToInt()
                            val dy = (distance.y / height.toPx()).roundToInt()
                            val next = if (right || bottom) tile.copy(
                                w = if (right) (tile.w + dx).coerceAtLeast(1) else tile.w,
                                h = if (bottom) (tile.h + dy).coerceAtLeast(1) else tile.h,
                            ) else tile.copy(x = tile.x + dx, y = tile.y + dy)
                            val valid = board.fits(next, index)
                            preview = Preview(next, valid)
                            onConflict?.invoke(!valid)
                        }
                    }
                    .clickable(onClickLabel = "配置${tile.kind.title}") { onOptions?.invoke(index) }
                Box(position.then(edit).clipToBounds()) {
                    TileContent(tile, host, state, now, Modifier.fillMaxSize().padding(horizontal = 6.dp, vertical = 3.dp))
                    if (onChange != null) {
                        Canvas(Modifier.align(Alignment.BottomEnd).size(22.dp)) {
                            val corner = Offset(size.width - 6.dp.toPx(), size.height - 6.dp.toPx())
                            val length = 10.dp.toPx()
                            val stroke = 2.dp.toPx()
                            drawLine(colors.primary, corner, corner - Offset(length, 0f), stroke, StrokeCap.Round)
                            drawLine(colors.primary, corner, corner - Offset(0f, length), stroke, StrokeCap.Round)
                        }
                    }
                }
            }
        }
        preview?.let {
            val tint = if (it.valid) colors.primary else colors.error
            Box(place(it.tile).background(tint.copy(alpha = 0.20f), shape).border(2.dp, tint, shape))
        }
    }
}
