package com.yakun.nook.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.yakun.nook.BoardTemplate
import com.yakun.nook.Candidate
import com.yakun.nook.ChargeAction
import com.yakun.nook.DashboardState
import com.yakun.nook.Host
import com.yakun.nook.Pairing
import com.yakun.nook.ProtectionChange
import com.yakun.nook.ProtectionSettings
import com.yakun.nook.R
import com.yakun.nook.RootManager

@Composable
internal fun Settings(
    state: DashboardState,
    section: SettingsSection,
    onSection: (SettingsSection) -> Unit,
    onClose: () -> Unit,
    onTheme: (String) -> Unit,
    onProtection: (ProtectionChange) -> Unit,
    onFollow: (Boolean) -> Unit,
    notificationsVisible: Boolean,
    onCharge: (ChargeAction) -> Unit,
    onOpenManager: (RootManager) -> Boolean,
    onForget: (String) -> Unit,
    onTemplate: (BoardTemplate) -> Unit,
    onEdit: () -> Unit,
    onAdd: () -> Unit,
    onSelect: (String) -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    var inDetail by rememberSaveable { mutableStateOf(section == SettingsSection.Charging) }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val scale = LocalDensity.current.fontScale.coerceAtLeast(1f)
        val compact = maxHeight / scale < 390.dp || maxWidth / scale < 900.dp
        val singlePane = maxWidth / scale < 680.dp
        val padding = when {
            singlePane -> 16.dp
            compact -> maxWidth * 0.055f
            else -> maxWidth * 0.07f
        }
        val previewHeight = maxHeight - if (singlePane) 196.dp else 148.dp
        val back = {
            if (singlePane && inDetail) inDetail = false else onClose()
        }
        BackHandler(onBack = back)
        Row(Modifier.fillMaxSize()) {
            if (!singlePane || !inDetail) {
                SettingsNavigation(
                    section, compact,
                    if (singlePane) Modifier.fillMaxWidth() else Modifier.fillMaxWidth(if (compact) 0.22f else 0.25f),
                    onSelect = {
                        onSection(it)
                        inDetail = true
                    },
                    onBack = back,
                )
            }
            if (!singlePane) VerticalDivider(color = colors.outline)
            if (singlePane && !inDetail) return@Row
            Column(Modifier.weight(1f).padding(horizontal = padding)) {
                if (singlePane) NookAction("返回", ActionStyle.Quiet, R.drawable.ic_back, onClick = back)
                key(section) {
                    Column(
                        Modifier.fillMaxWidth().verticalScroll(rememberScrollState())
                            .padding(vertical = if (compact) 16.dp else 48.dp),
                    ) {
                        Label(section.title, if (compact) 24 else 30, weight = FontWeight.Bold)
                        if (!compact) {
                            Spacer(Modifier.height(10.dp))
                            Text(section.description, fontSize = 17.sp, color = colors.onSurfaceVariant, style = numberStyle)
                        }
                        Spacer(Modifier.height(if (compact) 16.dp else 36.dp))
                        when (section) {
                            SettingsSection.Appearance -> AppearanceSettings(state.theme, compact, previewHeight, onTheme)
                            SettingsSection.Layout -> LayoutSelection(state.layout.template, state.hosts.isNotEmpty(), onTemplate, onEdit)
                            SettingsSection.Protection -> ScreenProtectionSettings(state.protection, onProtection)
                            SettingsSection.Computers -> {
                                state.hosts.forEach { host ->
                                    key(host.id) { ComputerRow(host, host.id == state.selectedId, onSelect, onForget) }
                                    HorizontalDivider(color = colors.outline)
                                }
                                NookAction("添加电脑", icon = R.drawable.ic_add, onClick = onAdd)
                            }
                            SettingsSection.Screen -> ScreenLinkSettings(state, onFollow)
                            SettingsSection.Charging -> ChargingSettings(state, notificationsVisible, onCharge, onOpenManager)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AppearanceSettings(selected: String, compact: Boolean, previewHeight: Dp, onTheme: (String) -> Unit) {
    val gap = if (compact) 12.dp else 18.dp
    val width = previewHeight.coerceIn(88.dp, 252.dp) * 1.6f
    Row(Modifier.widthIn(max = width * 2 + gap), horizontalArrangement = Arrangement.spacedBy(gap)) {
        themes.forEach { theme ->
            ThemeOption(theme, theme.id == selected, compact, Modifier.weight(1f)) { onTheme(theme.id) }
        }
    }
}

@Composable
private fun ComputerRow(host: Host, selected: Boolean, onSelect: (String) -> Unit, onForget: (String) -> Unit) {
    val colors = MaterialTheme.colorScheme
    var removing by remember { mutableStateOf(false) }
    Row(Modifier.fillMaxWidth().heightIn(min = 64.dp), verticalAlignment = Alignment.CenterVertically) {
        Row(
            Modifier.weight(1f).heightIn(min = 56.dp).clip(RoundedCornerShape(10.dp)).clickable { onSelect(host.id) },
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(11.dp),
        ) {
            Symbol(R.drawable.ic_monitor)
            Label(host.name, 18, Modifier.weight(1f, fill = false))
            if (selected) Symbol(R.drawable.ic_check, color = colors.primary)
        }
        NookAction("移除", ActionStyle.Quiet) { removing = true }
    }
    if (removing) {
        NookDialog(
            title = "移除电脑？",
            icon = R.drawable.ic_monitor,
            onDismiss = { removing = false },
            actions = {
                NookAction("取消", ActionStyle.Quiet) { removing = false }
                NookAction("移除", ActionStyle.Danger, R.drawable.ic_trash) {
                    onForget(host.id)
                    removing = false
                }
            },
        ) {
            Text(host.name, fontSize = 18.sp, fontWeight = FontWeight.Bold)
            Text("此设备会删除这台电脑的配对信息，再次连接需要重新配对。", color = colors.onSurfaceVariant)
        }
    }
}

@Composable
private fun ScreenProtectionSettings(settings: ProtectionSettings, onChange: (ProtectionChange) -> Unit) {
    val colors = MaterialTheme.colorScheme
    val scale = LocalDensity.current.fontScale.coerceAtLeast(1f)
    if (settings.saveFailed) {
        Text("屏幕保护设置保存失败，仍使用上次的设置。", fontSize = 15.sp, color = colors.error)
    }
    SettingToggle("像素偏移", "每 30 秒将大号读数横移 1 个像素，空间不足时保持原位。", settings.pixelShiftEnabled) {
        onChange(ProtectionChange.PixelShift(it))
    }
    if (settings.invalidPixelShift) {
        Text("像素偏移开关记录无效，已停用。可重新开启。", fontSize = 15.sp, color = colors.error)
    }
    HorizontalDivider(color = colors.outline)
    SettingToggle("闲时调暗", "一段时间没有操作就调暗看板，触摸即恢复。", settings.idleDimEnabled) {
        onChange(ProtectionChange.IdleDim(it))
    }
    if (settings.invalidIdleDim) {
        Text("闲时调暗设置无效，已停用。重新开启将使用下方数值。", fontSize = 15.sp, color = colors.error)
    }
    HorizontalDivider(color = colors.outline)
    SettingRow("等待时间", "从最后一次操作结束时开始计时。") {
        val minutes = settings.idleDimMinutes
        if (settings.idleDimEnabled) {
            Picker(
                ProtectionSettings.minuteOptions, minutes, Modifier.width(96.dp * scale),
                label = { "$it 分钟" }, icon = R.drawable.ic_clock, titleSize = 17,
            ) { if (it != minutes) onChange(ProtectionChange.Minutes(it)) }
        } else Label("$minutes 分钟", 17, color = colors.onSurfaceVariant)
    }
    HorizontalDivider(color = colors.outline)
    SettingRow("调暗比例", "比例越高，看板越暗。") {
        val percent = settings.idleDimPercent
        if (settings.idleDimEnabled) {
            Picker(
                ProtectionSettings.percentOptions, percent, Modifier.width(72.dp * scale),
                label = { "$it%" }, icon = R.drawable.ic_moon, titleSize = 17,
            ) { if (it != percent) onChange(ProtectionChange.Percent(it)) }
        } else Label("$percent%", 17, color = colors.onSurfaceVariant)
    }
}

@Composable
private fun ScreenLinkSettings(state: DashboardState, onFollow: (Boolean) -> Unit) {
    val colors = MaterialTheme.colorScheme
    SettingToggle("跟随选中的电脑亮灭屏", "开启需授予系统锁屏权限，关闭会撤销权限", state.follow, onChange = onFollow)
    HorizontalDivider(color = colors.outline)
    Row(Modifier.fillMaxWidth().heightIn(min = 58.dp), verticalAlignment = Alignment.CenterVertically) {
        Label("当前电脑", 17, weight = FontWeight.Medium)
        Spacer(Modifier.width(12.dp))
        val current = state.hosts.find { it.id == state.selectedId }
        Text(
            current?.name ?: "未配对", Modifier.weight(1f), fontSize = 17.sp,
            color = colors.onSurfaceVariant, textAlign = TextAlign.End, style = numberStyle,
        )
    }
}

@Composable
internal fun SettingRow(
    title: String,
    description: String,
    modifier: Modifier = Modifier,
    control: @Composable () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    Row(
        modifier.fillMaxWidth().heightIn(min = 56.dp).padding(vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f).padding(end = 8.dp)) {
            Text(title, color = colors.onSurface, fontSize = 18.sp, fontWeight = FontWeight.Bold, style = numberStyle)
            Spacer(Modifier.height(6.dp))
            Text(description, fontSize = 15.sp, color = colors.onSurfaceVariant, style = numberStyle)
        }
        control()
    }
}

@Composable
internal fun SettingToggle(
    title: String,
    description: String,
    checked: Boolean,
    enabled: Boolean = true,
    onChange: (Boolean) -> Unit,
) {
    SettingRow(
        title, description,
        Modifier.clip(RoundedCornerShape(10.dp))
            .toggleable(checked, enabled = enabled, role = Role.Switch, onValueChange = onChange),
    ) {
        val colors = MaterialTheme.colorScheme
        val progress by animateFloatAsState(if (checked) 1f else 0f, label = title)
        Canvas(Modifier.size(46.dp, 26.dp)) {
            val radius = size.height / 2
            val track = if (checked) colors.primary else colors.onSurface.copy(alpha = 0.22f)
            drawRoundRect(track, cornerRadius = CornerRadius(radius))
            drawCircle(
                if (checked) colors.onPrimary else if (enabled) colors.onSurface else colors.onSurfaceVariant,
                radius - 3.dp.toPx(), Offset(radius + (size.width - size.height) * progress, radius),
            )
        }
    }
}

@Composable
private fun LayoutSelection(template: BoardTemplate, enabled: Boolean, onTemplate: (BoardTemplate) -> Unit, onEdit: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    var open by remember(enabled) { mutableStateOf(false) }
    var replace by remember(enabled) { mutableStateOf<BoardTemplate?>(null) }
    if (!enabled) Label("请先添加电脑", 16, color = colors.onSurfaceVariant)
    Row(
        Modifier.fillMaxWidth().heightIn(min = 60.dp).clip(RoundedCornerShape(10.dp))
            .clickable(enabled = enabled) { open = true },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Label("看板模板", 18, Modifier.weight(1f), FontWeight.Medium)
        Box {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Label(template.title, 17, color = colors.onSurfaceVariant)
                if (enabled) ExpandIcon(open)
            }
            NookMenu(open, { open = false }) {
                BoardTemplate.entries.forEach { item ->
                    val icon = when (item) {
                        BoardTemplate.Overview -> R.drawable.ic_overview
                        BoardTemplate.System -> R.drawable.ic_pulse
                        BoardTemplate.Usage -> R.drawable.ic_usage
                        BoardTemplate.Custom -> return@forEach
                    }
                    MenuChoice(item.title, icon, selected = item == template) {
                        open = false
                        if (template == BoardTemplate.Custom) replace = item else onTemplate(item)
                    }
                }
            }
        }
    }
    HorizontalDivider(color = colors.outline)
    Row(Modifier.fillMaxWidth().heightIn(min = 64.dp), verticalAlignment = Alignment.CenterVertically) {
        Label("自定义布局", 18, Modifier.weight(1f), FontWeight.Medium)
        NookAction("编辑布局", icon = R.drawable.ic_edit, enabled = enabled, onClick = onEdit)
    }
    replace?.let { item ->
        NookDialog(
            title = "切换到「${item.title}」？",
            icon = R.drawable.ic_overview,
            onDismiss = { replace = null },
            actions = {
                NookAction("取消", ActionStyle.Quiet) { replace = null }
                NookAction("替换", ActionStyle.Primary) { onTemplate(item) }
            },
        ) {
            Text("此屏幕上的自定义布局将被替换。", color = colors.onSurfaceVariant)
        }
    }
}

@Composable
private fun ThemeOption(style: NookStyle, selected: Boolean, compact: Boolean, modifier: Modifier, onChoose: () -> Unit) {
    val shape = RoundedCornerShape(12.dp)
    val colors = MaterialTheme.colorScheme
    Column(modifier.clip(shape).selectable(selected, role = Role.RadioButton, onClick = onChoose)) {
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
                            CircularProgressIndicator(
                                Modifier.size(20.dp), strokeWidth = 2.dp, color = colors.primary,
                                trackColor = colors.primaryContainer, strokeCap = StrokeCap.Round,
                            )
                            Spacer(Modifier.width(12.dp))
                            Label("正在查找电脑…", 16)
                        }
                    } else {
                        candidates.forEach { candidate ->
                            Surface(
                                onClick = { onPair(candidate.id) },
                                modifier = Modifier.fillMaxWidth().padding(vertical = 5.dp),
                                shape = RoundedCornerShape(14.dp),
                                color = colors.surfaceContainer,
                                border = BorderStroke(1.dp, colors.outlineVariant),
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
                    NookAction("取消配对", onClick = onCancelPairing)
                }
            }
        }
    }
}
