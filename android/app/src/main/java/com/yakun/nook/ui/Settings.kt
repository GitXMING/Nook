package com.yakun.nook.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.yakun.nook.Candidate
import com.yakun.nook.BoardTemplate
import com.yakun.nook.DashboardState
import com.yakun.nook.Host
import com.yakun.nook.Pairing
import com.yakun.nook.R

@Composable
internal fun Settings(
    state: DashboardState,
    onTheme: (String) -> Unit,
    onFollow: (Boolean) -> Unit,
    onForget: (String) -> Unit,
    onTemplate: (BoardTemplate) -> Unit,
    onEdit: () -> Unit,
    onAdd: () -> Unit,
    onSelect: (String) -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    var removal by remember { mutableStateOf<Host?>(null) }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val scale = LocalDensity.current.fontScale.coerceAtLeast(1f)
        val compact = maxHeight / scale < 390.dp || maxWidth / scale < 900.dp
        val page = Modifier.fillMaxSize().padding(
            horizontal = if (compact) 16.dp else 40.dp,
            vertical = if (compact) 8.dp else 24.dp,
        )
        val heading = if (compact) 20 else 24
        val gap = if (compact) 12.dp else 18.dp
        val previewWidth = (maxHeight - 124.dp).coerceIn(76.dp, 160.dp) * 1.6f
        val appearance: @Composable ColumnScope.() -> Unit = {
            if (!compact) {
                Label("外观", heading, weight = FontWeight.Bold)
                Spacer(Modifier.height(10.dp))
                Label("主题", 16, color = colors.onSurfaceVariant)
            } else {
                Label("主题", heading, weight = FontWeight.Bold)
            }
            Spacer(Modifier.height(if (compact) 8.dp else 12.dp))
            Row(
                if (compact) Modifier.widthIn(max = previewWidth * 2 + gap) else Modifier,
                horizontalArrangement = Arrangement.spacedBy(gap),
            ) {
                themes.forEach { theme ->
                    ThemeOption(theme, theme.id == state.theme, compact, Modifier.weight(1f)) { onTheme(theme.id) }
                }
            }
            if (state.hosts.isNotEmpty()) {
                HorizontalDivider(color = colors.outline)
                LayoutSelection(state.layout.template, onTemplate, onEdit)
            }
        }
        val computers: @Composable ColumnScope.() -> Unit = {
            Label("电脑", heading, weight = FontWeight.Bold)
            Spacer(Modifier.height(if (compact) 6.dp else 14.dp))
            state.hosts.forEach { host ->
                Row(Modifier.fillMaxWidth().heightIn(min = if (compact) 48.dp else 58.dp), verticalAlignment = Alignment.CenterVertically) {
                    Row(
                        Modifier.weight(1f).heightIn(min = if (compact) 48.dp else 56.dp).clickable { onSelect(host.id) },
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(11.dp),
                    ) {
                        Symbol(R.drawable.ic_monitor)
                        Label(host.name, 18, Modifier.weight(1f, fill = false))
                        if (host.id == state.selectedId) Symbol(R.drawable.ic_check, color = colors.primary)
                    }
                    TextButton(onClick = { removal = host }) { Label("移除", 15, color = colors.onSurfaceVariant) }
                }
                HorizontalDivider(color = colors.outline)
            }
            Row(
                Modifier.fillMaxWidth().heightIn(min = if (compact) 48.dp else 56.dp).clickable(onClick = onAdd),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(11.dp),
            ) {
                Symbol(R.drawable.ic_add, color = colors.primary)
                Label("添加电脑", 18, color = colors.primary)
            }
            Spacer(Modifier.height(if (compact) 8.dp else 24.dp))
            Row(
                Modifier.fillMaxWidth().heightIn(min = 56.dp)
                    .toggleable(state.follow, role = Role.Switch, onValueChange = onFollow),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f).padding(end = 8.dp)) {
                    Text(
                        "跟随选中的电脑亮灭屏", color = colors.onSurface,
                        fontSize = 18.sp, fontWeight = FontWeight.Bold, style = numberStyle,
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "开启需授予系统锁屏权限，关闭会撤销权限",
                        fontSize = 14.sp, color = colors.onSurfaceVariant, style = numberStyle,
                    )
                }
                Switch(checked = state.follow, onCheckedChange = null)
            }
        }
        if (maxWidth / scale >= 680.dp) {
            Row(page, horizontalArrangement = Arrangement.spacedBy(if (compact) 28.dp else 54.dp)) {
                Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), content = appearance)
                Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), content = computers)
            }
        } else {
            Column(page.verticalScroll(rememberScrollState())) {
                appearance()
                Spacer(Modifier.height(16.dp))
                computers()
            }
        }
    }
    removal?.let { host ->
        AlertDialog(
            onDismissRequest = { removal = null },
            title = { Text("移除电脑？") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(host.name, fontWeight = FontWeight.Bold)
                    Text("此设备会删除这台电脑的配对信息，再次连接需要重新配对。")
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    onForget(host.id)
                    removal = null
                }) { Text("移除", color = colors.error) }
            },
            dismissButton = { TextButton(onClick = { removal = null }) { Text("取消") } },
        )
    }
}

@Composable
private fun LayoutSelection(template: BoardTemplate, onTemplate: (BoardTemplate) -> Unit, onEdit: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    var open by remember { mutableStateOf(false) }
    var replace by remember { mutableStateOf<BoardTemplate?>(null) }
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.weight(1f)) {
            Row(
                Modifier.fillMaxWidth().heightIn(min = 52.dp).clickable { open = true },
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Label("看板", 17, weight = FontWeight.Bold)
                Label(template.title, 16, Modifier.weight(1f, fill = false), color = colors.onSurfaceVariant)
                Symbol(R.drawable.ic_expand, 18.dp)
            }
            DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
                BoardTemplate.entries.filter { it != BoardTemplate.Custom }.forEach { item ->
                    DropdownMenuItem(
                        text = { Label(item.title, 16) },
                        trailingIcon = { if (item == template) Symbol(R.drawable.ic_check) },
                        onClick = {
                            open = false
                            if (template == BoardTemplate.Custom) replace = item else onTemplate(item)
                        },
                    )
                }
            }
        }
        TextButton(onClick = onEdit) { Label("编辑布局", 16, color = colors.primary) }
    }
    replace?.let { item ->
        AlertDialog(
            onDismissRequest = { replace = null },
            title = { Text("切换到「${item.title}」？") },
            text = { Text("此屏幕上的自定义布局将被替换。") },
            confirmButton = { TextButton(onClick = { onTemplate(item) }) { Text("替换") } },
            dismissButton = { TextButton(onClick = { replace = null }) { Text("取消") } },
        )
    }
}

@Composable
private fun ThemeOption(style: NookStyle, selected: Boolean, compact: Boolean, modifier: Modifier, onChoose: () -> Unit) {
    val shape = RoundedCornerShape(12.dp)
    val colors = MaterialTheme.colorScheme
    Column(modifier.selectable(selected, role = Role.RadioButton, onClick = onChoose)) {
        Backdrop(
            style,
            Modifier.fillMaxWidth().aspectRatio(1.6f)
                .border(if (selected) 2.dp else 1.dp, if (selected) colors.primary else colors.outline, shape)
                .clip(shape),
        ) {
            Column(Modifier.padding(if (compact) 8.dp else 16.dp)) {
                Label("Nook", if (compact) 16 else 20, weight = FontWeight.Black, color = style.colors.onSurface)
                Spacer(Modifier.height(if (compact) 6.dp else 14.dp))
                Canvas(Modifier.fillMaxWidth().height(if (compact) 10.dp else 14.dp)) {
                    listOf(style.line, style.upload).forEachIndexed { index, color ->
                        val y = size.height * index
                        drawLine(color, Offset(0f, y), Offset(size.width * (0.84f - index * 0.32f), y),
                            4.dp.toPx(), StrokeCap.Round)
                    }
                }
            }
        }
        Row(Modifier.fillMaxWidth().heightIn(min = 50.dp), verticalAlignment = Alignment.CenterVertically) {
            Label(style.name, 18, Modifier.weight(1f), FontWeight.Medium)
            if (selected) Symbol(R.drawable.ic_check, color = colors.primary)
        }
    }
}

@Composable
internal fun PairingScreen(
    candidates: List<Candidate>,
    pending: Pairing?,
    onPair: (String) -> Unit,
    onCancelPairing: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    BoxWithConstraints(Modifier.fillMaxSize().padding(horizontal = 16.dp), contentAlignment = Alignment.Center) {
        val density = LocalDensity.current
        val scale = density.fontScale.coerceAtLeast(1f)
        val compact = maxHeight / scale < 360.dp || maxWidth / scale < 500.dp
        val width = minOf(maxWidth, 500.dp * scale)
        // Eight monospace glyphs plus tracking fit in six em.
        val codeSize = with(density) { minOf((if (compact) 42.sp else 50.sp).toDp(), width / 6f).toSp() }
        // The candidate list may be scrolled when a pairing begins.
        key(pending?.id) {
            Column(
                Modifier.width(width).padding(bottom = if (compact) 0.dp else 74.dp)
                    .verticalScroll(rememberScrollState()).padding(vertical = 8.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                if (pending == null) {
                    Label("连接你的电脑", if (compact) 24 else 32, weight = FontWeight.Bold)
                    Spacer(Modifier.height(if (compact) 8.dp else 12.dp))
                    Text(
                        "在电脑上打开 Nook，通过 USB 连接或接入同一局域网",
                        color = colors.onSurfaceVariant, fontSize = 16.sp, textAlign = TextAlign.Center, style = numberStyle,
                    )
                    Spacer(Modifier.height(if (compact) 12.dp else 28.dp))
                    if (candidates.isEmpty()) {
                        Row(Modifier.heightIn(min = if (compact) 48.dp else 64.dp), verticalAlignment = Alignment.CenterVertically) {
                            CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                            Spacer(Modifier.width(12.dp))
                            Label("正在查找电脑…", 16)
                        }
                    } else {
                        candidates.forEach { candidate ->
                            Surface(
                                onClick = { onPair(candidate.id) },
                                modifier = Modifier.fillMaxWidth().padding(vertical = 5.dp),
                                shape = RoundedCornerShape(14.dp),
                                color = colors.surface,
                            ) {
                                Row(
                                    Modifier.padding(horizontal = if (compact) 12.dp else 20.dp)
                                        .heightIn(min = if (compact) 56.dp else 70.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(if (compact) 8.dp else 13.dp),
                                ) {
                                    Symbol(R.drawable.ic_monitor, 24.dp)
                                    Label(candidate.name, 19, Modifier.weight(1f), FontWeight.Medium)
                                    Label(candidate.transport.label, 15, color = colors.onSurfaceVariant)
                                    Label("配对", 17, color = colors.primary)
                                }
                            }
                        }
                    }
                } else {
                    Text(
                        "与 ${pending.name} 配对", color = colors.onSurface,
                        fontSize = if (compact) 22.sp else 28.sp, fontWeight = FontWeight.Bold,
                        textAlign = TextAlign.Center, style = numberStyle,
                    )
                    Spacer(Modifier.height(if (compact) 8.dp else 20.dp))
                    Text(
                        pending.code, color = colors.primary, fontSize = codeSize, letterSpacing = 0.1.em,
                        fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace, maxLines = 1, softWrap = false,
                    )
                    Spacer(Modifier.height(if (compact) 8.dp else 16.dp))
                    Text(
                        "在电脑的 Nook 菜单或终端核对配对码，确认一致后再配对",
                        color = colors.onSurfaceVariant, fontSize = 16.sp, textAlign = TextAlign.Center, style = numberStyle,
                    )
                    Spacer(Modifier.height(if (compact) 6.dp else 18.dp))
                    TextButton(onClick = onCancelPairing) { Label("取消配对", 16) }
                }
            }
        }
    }
}
