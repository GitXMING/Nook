package com.yakun.nook.ui

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.layout

// 每组只在排版或绘制时按当前留白推进。读数刷新可以收回越界的偏移，不能多走一步。
private class PixelShift(private var tick: Int) {
    private var position = 0
    private var direction = 1

    fun offset(nextTick: Int, space: Int): Int {
        position = when {
            nextTick == 0 || space <= 0 -> 0
            position > space -> space
            nextTick != tick -> minOf(position + direction, space)
            else -> position
        }
        tick = nextTick
        if (position == 0) direction = 1
        else if (position == space) direction = -1
        return position
    }
}

@Composable
internal fun rememberPixelShift(): (Int) -> Int {
    val tick = LocalPixelShift.current
    val shift = remember { PixelShift(tick) }
    return { space -> shift.offset(tick, space) }
}

@Composable
internal fun Modifier.pixelShift(fromEnd: Boolean = false): Modifier {
    val offset = rememberPixelShift()
    return fillMaxWidth().layout { measurable, constraints ->
        val content = measurable.measure(constraints.copy(minWidth = 0))
        val width = maxOf(constraints.minWidth, content.width)
        val space = width - content.width
        layout(width, content.height) {
            val x = offset(space)
            content.placeRelative(if (fromEnd) space - x else x, 0)
        }
    }
}
