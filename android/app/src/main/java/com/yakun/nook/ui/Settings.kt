package com.yakun.nook.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.yakun.nook.Candidate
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
    onAdd: () -> Unit,
    onSelect: (String) -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    var removal by remember { mutableStateOf<Host?>(null) }
    Row(
        Modifier.fillMaxSize().padding(horizontal = 40.dp, vertical = 24.dp),
        horizontalArrangement = Arrangement.spacedBy(54.dp),
    ) {
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
            Label("外观", 24, weight = FontWeight.Bold)
            Spacer(Modifier.height(10.dp))
            Label("主题", 16, color = colors.onSurfaceVariant)
            Spacer(Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(18.dp)) {
                themes.forEach { theme ->
                    ThemeOption(theme, theme.id == state.theme, Modifier.weight(1f)) { onTheme(theme.id) }
                }
            }
        }
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
            Label("电脑", 24, weight = FontWeight.Bold)
            Spacer(Modifier.height(14.dp))
            state.hosts.forEach { host ->
                Row(Modifier.fillMaxWidth().heightIn(min = 58.dp), verticalAlignment = Alignment.CenterVertically) {
                    Row(
                        Modifier.weight(1f).height(56.dp).clickable { onSelect(host.id) },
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
                Modifier.fillMaxWidth().height(56.dp).clickable(onClick = onAdd),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(11.dp),
            ) {
                Symbol(R.drawable.ic_add, color = colors.primary)
                Label("添加电脑", 18, color = colors.primary)
            }
            Spacer(Modifier.height(24.dp))
            Row(
                Modifier.fillMaxWidth().heightIn(min = 56.dp)
                    .toggleable(state.follow, role = Role.Switch, onValueChange = onFollow),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Label("跟随选中的电脑亮灭屏", 18, weight = FontWeight.Bold)
                    Spacer(Modifier.height(6.dp))
                    Label("开启需授予系统锁屏权限，关闭会撤销权限", 14, color = colors.onSurfaceVariant)
                }
                Switch(checked = state.follow, onCheckedChange = null)
            }
        }
    }
    removal?.let { host ->
        AlertDialog(
            onDismissRequest = { removal = null },
            title = { Text("移除 ${host.name}？") },
            text = { Text("平板会删除这台电脑的配对信息，再次连接需要重新配对。") },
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
private fun ThemeOption(style: NookStyle, selected: Boolean, modifier: Modifier, onChoose: () -> Unit) {
    val shape = RoundedCornerShape(12.dp)
    val colors = MaterialTheme.colorScheme
    Column(modifier.selectable(selected, role = Role.RadioButton, onClick = onChoose)) {
        Backdrop(
            style,
            Modifier.fillMaxWidth().aspectRatio(1.6f)
                .border(if (selected) 2.dp else 1.dp, if (selected) colors.primary else colors.outline, shape)
                .clip(shape),
        ) {
            Column(Modifier.padding(16.dp)) {
                Label("Nook", 20, weight = FontWeight.Black, color = style.colors.onSurface)
                Spacer(Modifier.height(14.dp))
                Canvas(Modifier.fillMaxWidth().height(14.dp)) {
                    listOf(style.line, style.upload).forEachIndexed { index, color ->
                        val y = size.height * index
                        drawLine(color, Offset(0f, y), Offset(size.width * (0.84f - index * 0.32f), y),
                            4.dp.toPx(), StrokeCap.Round)
                    }
                }
            }
        }
        Row(Modifier.fillMaxWidth().height(50.dp), verticalAlignment = Alignment.CenterVertically) {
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
    Box(Modifier.fillMaxSize().padding(bottom = 74.dp), contentAlignment = Alignment.Center) {
        Column(
            Modifier.width(500.dp).verticalScroll(rememberScrollState()),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            if (pending == null) {
                Label("连接你的电脑", 32, weight = FontWeight.Bold)
                Spacer(Modifier.height(12.dp))
                Label("在电脑上打开 Nook，通过 USB 连接或接入同一局域网", 16, color = colors.onSurfaceVariant)
                Spacer(Modifier.height(28.dp))
                if (candidates.isEmpty()) {
                    Row(Modifier.height(64.dp), verticalAlignment = Alignment.CenterVertically) {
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
                                Modifier.padding(horizontal = 20.dp).height(70.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(13.dp),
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
                Label("与 ${pending.name} 配对", 28, weight = FontWeight.Bold)
                Spacer(Modifier.height(20.dp))
                Text(
                    pending.code, color = colors.primary, fontSize = 50.sp, letterSpacing = 5.sp,
                    fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace,
                )
                Spacer(Modifier.height(16.dp))
                Label("在电脑的 Nook 菜单或终端核对配对码，确认一致后再配对", 16, color = colors.onSurfaceVariant)
                Spacer(Modifier.height(18.dp))
                TextButton(onClick = onCancelPairing) { Label("取消配对", 16) }
            }
        }
    }
}
