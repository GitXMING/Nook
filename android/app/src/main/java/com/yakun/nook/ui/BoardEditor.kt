package com.yakun.nook.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitTouchSlopOrCancellation
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.yakun.nook.AiChoice
import com.yakun.nook.BoardLayout
import com.yakun.nook.BoardTemplate
import com.yakun.nook.DashboardState
import com.yakun.nook.Host
import com.yakun.nook.R
import com.yakun.nook.Tile
import com.yakun.nook.TileKind
import kotlin.math.roundToInt

private fun gridColumns(width: Dp, scale: Float) = (width / scale / 170.dp).toInt().coerceAtLeast(1)
private fun gridRows(height: Dp, scale: Float) = (height / scale / 86.dp).toInt().coerceAtLeast(1)

@Composable
internal fun BoardScreen(
    state: DashboardState,
    host: Host,
    now: Long,
    anchor: IntOffset,
    onPage: (IntOffset) -> Unit,
    onDetails: () -> Unit,
    onSelectAi: (AiChoice) -> Unit,
    onFinish: ((BoardLayout?) -> Unit)? = null,
) {
    val editing = onFinish != null
    val entryPage = remember { anchor }
    fun cancel() {
        onPage(entryPage)
        onFinish?.invoke(null)
    }
    if (editing) BackHandler(onBack = ::cancel)
    // Freeze the template composition during editing, but continue displaying live readings.
    val sharedTotal = if (editing) remember { host.ai?.shareTotal } else host.ai?.shareTotal
    val layout = if (state.layout.template == BoardTemplate.Overview && sharedTotal == null) {
        BoardLayout(BoardTemplate.System)
    } else state.layout
    var options by remember { mutableStateOf<Int?>(null) }
    var library by remember { mutableStateOf(false) }
    var full by remember { mutableStateOf(false) }
    var conflict by remember { mutableStateOf(false) }
    val style = LocalStyle.current
    val colors = style.colors
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val density = LocalDensity.current
        val scale = density.fontScale.coerceAtLeast(1f)
        val bar = if (editing) headerHeight(maxHeight) else 0.dp
        val bodyHeight = with(density) { (constraints.maxHeight - bar.roundToPx()).toDp() }
        val minColumns = if (layout.base == BoardTemplate.Overview) 2 else 1
        val minRows = if (layout.base == BoardTemplate.Custom) 1 else 3
        val columns = gridColumns(maxWidth - 16.dp, scale).coerceAtLeast(minColumns)
        val rows = gridRows(bodyHeight - 4.dp, scale).coerceAtLeast(minRows)
        val initial = remember(layout, columns, rows, sharedTotal) {
            layout.arrange(columns, rows, sharedTotal == true)
        }
        var draft by remember(state.layout) { mutableStateOf<BoardLayout?>(null) }
        val board = draft ?: initial

        // Page the original grid. Hiding an empty page must not resize the others.
        val paged = board.rows > rows || board.columns > columns
        val pageRows = if (paged) gridRows(bodyHeight - 52.dp, scale) else board.rows
        fun origin(x: Int, y: Int) = IntOffset(x - x % columns, y - y % pageRows)
        val pages = remember(board, columns, pageRows) {
            board.tiles.map { origin(it.x, it.y) }.distinct().sortedWith(compareBy({ it.y }, { it.x }))
        }
        val page = pages.indexOfLast { it.y < anchor.y || it.y == anchor.y && it.x <= anchor.x }.coerceAtLeast(0)
        val start = pages.getOrNull(page) ?: IntOffset.Zero
        val viewport = IntRect(
            start.x, start.y, minOf(board.columns, start.x + columns), minOf(board.rows, start.y + pageRows),
        )

        fun change(next: BoardLayout) {
            full = false
            options = null
            if (next != board) draft = next
        }

        Column {
            if (onFinish != null) {
                Row(
                    Modifier.fillMaxWidth().height(bar).padding(horizontal = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    NookAction("取消", ActionStyle.Quiet, onClick = ::cancel)
                    val title = when {
                        conflict -> "位置冲突"
                        full -> "空间不足，请缩小或移除组件"
                        else -> "编辑布局"
                    }
                    Label(title, 16, Modifier.weight(1f).padding(start = 8.dp), FontWeight.Bold,
                        if (conflict || full) colors.error else colors.onSurface)
                    Box(Modifier.padding(end = 8.dp)) {
                        NookAction("添加组件", icon = R.drawable.ic_add) { library = true }
                        NookMenu(library, { library = false }, width = 336.dp) {
                            TileKind.entries.chunked(2).forEach { pair ->
                                Row(Modifier.fillMaxWidth()) {
                                    pair.forEach { kind ->
                                        MenuChoice(kind.title, kind.icon, Modifier.weight(1f)) {
                                            library = false
                                            val next = board.add(kind)
                                            if (next == null) full = true else {
                                                change(next)
                                                val added = next.tiles.last()
                                                onPage(origin(added.x, added.y))
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                    NookAction("完成", ActionStyle.Primary, enabled = board.tiles.isNotEmpty()) {
                        onPage(start)
                        onFinish(draft?.takeUnless { it.tiles.toSet() == initial.tiles.toSet() })
                    }
                }
            }
            val short = bodyHeight / scale < 460.dp
            val narrow = this@BoxWithConstraints.maxWidth / scale < 760.dp
            val margin = if (narrow) 12.dp else 27.dp
            val gap = if (narrow) 8.dp else if (short) 14.dp else 23.dp
            val fraction = if (style.wallpaper == null || board.base == BoardTemplate.Custom) 1f
                else (460.dp * scale / bodyHeight).coerceIn(0.7f, 1f)
            val frame = when (board.base) {
                BoardTemplate.Custom -> Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                BoardTemplate.Usage -> Modifier.padding(horizontal = margin, vertical = 8.dp)
                else -> Modifier.padding(horizontal = margin)
                    .padding(top = if (short) 2.dp else 14.dp, bottom = if (short) 6.dp else if (style.showGuides) 28.dp else 0.dp)
            }
            Box(Modifier.fillMaxWidth().weight(1f)) {
                TileGrid(
                    board, state, host, now, Modifier.fillMaxWidth().fillMaxHeight(fraction).then(frame),
                    gap, viewport, onDetails, onSelectAi,
                    onChange = if (editing) ::change else null,
                    onOptions = { options = it },
                    onConflict = { conflict = it },
                )
            }
            if (paged) {
                Box(Modifier.fillMaxWidth().height(48.dp), contentAlignment = Alignment.Center) {
                    if (pages.size > 1) {
                        NookAction("${page + 1} / ${pages.size}   下一页") { onPage(pages[(page + 1) % pages.size]) }
                    }
                }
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

private data class Preview(val index: Int, val tile: Tile, val valid: Boolean)

@Composable
private fun TileGrid(
    board: BoardLayout,
    state: DashboardState,
    host: Host,
    now: Long,
    modifier: Modifier,
    gap: Dp,
    viewport: IntRect,
    onDetails: () -> Unit,
    onSelectAi: (AiChoice) -> Unit,
    onChange: ((BoardLayout) -> Unit)?,
    onOptions: (Int) -> Unit,
    onConflict: (Boolean) -> Unit,
) {
    val style = LocalStyle.current
    val colors = style.colors
    val shape = RoundedCornerShape(10.dp)
    BoxWithConstraints(modifier.clipToBounds()) {
        val scale = LocalDensity.current.fontScale.coerceAtLeast(1f)
        val width = maxWidth
        val height = maxHeight / viewport.height
        val split = board.split?.takeIf { viewport.width == board.columns }
        val gutter = if (split == null) 0.dp else gap + if (style.showGuides) 0.5.dp else 0.dp
        val available = width - gutter * 2
        val right = (available * 0.38f).coerceAtLeast(238.dp * scale).coerceAtMost(available * 0.5f)
        val seam = width - right - gutter
        fun x(column: Int) = when {
            split == null -> width * (column - viewport.left) / viewport.width
            column <= split -> seam * column / split
            else -> seam + (width - seam) * (column - split) / (board.columns - split)
        }
        fun y(row: Int) = height * (row - viewport.top)
        fun place(tile: Tile): Modifier {
            val rightEdge = minOf(tile.x + tile.w, viewport.right)
            val bottomEdge = minOf(tile.y + tile.h, viewport.bottom)
            return Modifier.offset(x(tile.x), y(tile.y)).size(
                (x(rightEdge) - x(tile.x)).coerceAtLeast(0.dp),
                (y(bottomEdge) - y(tile.y)).coerceAtLeast(0.dp),
            )
        }
        fun insets(tile: Tile) = if (board.base == BoardTemplate.Custom) {
            Modifier.padding(horizontal = 9.dp, vertical = 6.dp)
        } else Modifier.padding(
            start = if (tile.x == split) gutter else 0.dp,
            end = if (tile.x + tile.w == split) gutter else 0.dp,
        )

        var preview by remember(board, width, height, viewport) { mutableStateOf<Preview?>(null) }
        val visible = remember(board, viewport) {
            board.tiles.indices.filter { index ->
                val tile = board.tiles[index]
                viewport.contains(IntOffset(tile.x, tile.y))
            }
        }
        fun displayed(index: Int) = preview?.takeIf { it.valid && it.index == index }?.tile ?: board.tiles[index]
        if (style.showGuides && board.base != BoardTemplate.Custom) {
            Canvas(Modifier.fillMaxSize()) {
                for (index in visible) {
                    val tile = displayed(index)
                    if (tile.y > viewport.top) {
                        val top = y(tile.y).toPx()
                        val start = x(tile.x) + if (tile.x == split) gutter else 0.dp
                        val end = x(tile.x + tile.w) - if (tile.x + tile.w == split) gutter else 0.dp
                        drawLine(colors.outline, Offset(start.toPx(), top), Offset(end.toPx(), top), 1.dp.toPx())
                    }
                    if (tile.x == split) {
                        drawLine(colors.outline, Offset(seam.toPx(), y(tile.y).toPx()),
                            Offset(seam.toPx(), y(tile.y + tile.h).toPx()), 1.dp.toPx())
                    }
                }
            }
        }
        val history = host.history.collectAsStateWithLifecycle()
        for (index in visible) {
            val tile = displayed(index)
            key(index, tile.kind) {
                Box(place(tile).clipToBounds().then(insets(tile))) {
                    TileContent(tile, host, state, history, now, Modifier.fillMaxSize(), onDetails, onSelectAi)
                }
            }
        }
        if (onChange == null) return@BoxWithConstraints
        Canvas(Modifier.fillMaxSize()) {
            // A tile starting on another page can still occupy part of this page.
            if (viewport.width < board.columns || viewport.height < board.rows) {
                for ((index, tile) in board.tiles.withIndex()) {
                    if (index in visible) continue
                    val left = x(tile.x).toPx()
                    val top = y(tile.y).toPx()
                    drawRect(
                        colors.outlineVariant.copy(alpha = 0.2f), Offset(left, top),
                        Size(x(tile.x + tile.w).toPx() - left, height.toPx() * tile.h),
                    )
                }
            }
            for (i in viewport.left..viewport.right) for (j in viewport.top..viewport.bottom) {
                drawCircle(colors.primary.copy(alpha = 0.6f), 2.dp.toPx(), Offset(x(i).toPx(), y(j).toPx()))
            }
        }
        // Keep gesture targets at the original bounds while the preview moves underneath.
        for (index in visible) {
            val tile = board.tiles[index]
            val edit = Modifier.pointerInput(board, width, height, viewport) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    val first = awaitTouchSlopOrCancellation(down.id) { change, _ -> change.consume() }
                        ?: return@awaitEachGesture
                    // Choose the handle at touch down, before the finger moves past the edge.
                    val edgeX = size.width - down.position.x
                    val edgeY = size.height - down.position.y
                    val corner = edgeX <= 48.dp.toPx() && edgeY <= 48.dp.toPx()
                    val resizeX = corner || edgeX <= 18.dp.toPx()
                    val resizeY = corner || edgeY <= 18.dp.toPx()
                    val edge = if (resizeX) minOf(tile.x + tile.w, viewport.right) else tile.x
                    fun update(position: Offset) {
                        val distance = position - down.position
                        val targetX = x(edge).toPx() + distance.x
                        val column = (viewport.left - 1..viewport.right + 1).minBy {
                            kotlin.math.abs(x(it).toPx() - targetX)
                        }
                        val dy = (distance.y / height.toPx()).roundToInt()
                        val next = if (resizeX || resizeY) tile.copy(
                            w = if (resizeX && column != edge) (column - tile.x).coerceAtLeast(1) else tile.w,
                            h = if (resizeY && dy != 0) {
                                (minOf(tile.h, viewport.bottom - tile.y) + dy).coerceAtLeast(1)
                            } else tile.h,
                        ) else tile.copy(x = column, y = tile.y + dy)
                        val valid = next.x >= viewport.left && next.y >= viewport.top &&
                            next.x + next.w <= maxOf(viewport.right, tile.x + tile.w) &&
                            next.y + next.h <= maxOf(viewport.bottom, tile.y + tile.h) && board.fits(next, index)
                        preview = Preview(index, next, valid)
                        onConflict(!valid)
                    }
                    try {
                        update(first.position)
                        val released = drag(first.id) { change ->
                            change.consume()
                            update(change.position)
                        }
                        val target = preview
                        if (released && target != null && target.valid) onChange(board.replace(index, target.tile))
                    } finally {
                        preview = null
                        onConflict(false)
                    }
                }
            }.clickable(onClickLabel = "配置${tile.kind.title}") { onOptions(index) }
            Box(place(tile).then(edit))
            val shown = preview?.takeIf { it.index == index } ?: Preview(index, tile, true)
            val tint = when {
                !shown.valid -> colors.error
                preview?.index == index -> colors.primary
                else -> colors.outlineVariant
            }
            Box(place(shown.tile).border(1.dp, tint, shape)) {
                Canvas(Modifier.align(Alignment.BottomEnd).size(20.dp)) {
                    val radius = 9.dp.toPx()
                    val stroke = 2.dp.toPx()
                    val corner = Offset(size.width - radius - stroke / 2, size.height - radius - stroke / 2)
                    drawArc(
                        if (shown.valid) colors.primary else colors.error, 0f, 90f, false,
                        corner - Offset(radius, radius), Size(radius * 2, radius * 2),
                        style = Stroke(stroke, cap = StrokeCap.Round),
                    )
                }
            }
        }
    }
}
