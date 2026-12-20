package com.yakun.nook.ui

import androidx.activity.compose.BackHandler
import androidx.annotation.DrawableRes
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.yakun.nook.BoardTemplate
import com.yakun.nook.R

internal enum class SettingsSection(
    val title: String,
    @DrawableRes val icon: Int,
    val description: String,
    private val items: String,
) {
    Appearance("外观", R.drawable.ic_sun, "选择看板和设置页使用的主题。", "主题 " + themes.joinToString { it.name }),
    Layout("看板布局", R.drawable.ic_overview, "切换电脑时，保留本机的看板布局。", "看板模板 自定义布局 编辑布局 " + BoardTemplate.entries.joinToString { it.title }),
    Protection("屏幕保护", R.drawable.ic_moon, "长时间显示看板时，减少高亮内容停留在同一位置的时间。",
        "像素偏移 闲时调暗 等待时间 调暗比例 防烧屏 亮度 遮罩"),
    Computers("电脑管理", R.drawable.ic_monitor, "管理与这台设备配对的电脑。", "配对 添加电脑 移除"),
    Screen("屏幕联动", R.drawable.ic_screen_link, "跟随当前选中的电脑亮屏和息屏。", "当前电脑 跟随选中的电脑亮灭屏 系统锁屏权限"),
    Charging("充电管理", R.drawable.ic_charging, "充电设置只对本机生效，切换电脑时保持不变。",
        "自动控制充电 开始充电 停止充电 电池 电量 上限 下限 阈值 Root 权限 申请授权 打开管理器 超级用户 兼容性 重新检查 继续验证 重试恢复");

    fun matches(query: String) = title.contains(query) || items.contains(query, ignoreCase = true)
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun SettingsNavigation(
    selected: SettingsSection,
    compact: Boolean,
    modifier: Modifier,
    onSelect: (SettingsSection) -> Unit,
    onBack: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val keyboard = LocalSoftwareKeyboardController.current
    var query by remember(compact) { mutableStateOf<String?>(null) }
    val searching = query != null
    val clearSearch = {
        keyboard?.hide()
        query = null
    }
    BackHandler(searching, clearSearch)
    val matches = remember(query) { SettingsSection.entries.filter { it.matches(query.orEmpty().trim()) } }
    val selectedLocation = remember { BringIntoViewRequester() }
    LaunchedEffect(selected, searching, compact) {
        if (!searching) selectedLocation.bringIntoView()
    }
    val choose = { section: SettingsSection ->
        if (searching) clearSearch()
        onSelect(section)
    }
    val horizontalPadding = if (compact) 10.dp else 16.dp
    val verticalPadding = if (compact) 8.dp else 24.dp
    Column(
        modifier.fillMaxHeight().background(colors.surface)
            .then(if (searching) Modifier.imePadding() else Modifier)
            .padding(start = horizontalPadding, end = horizontalPadding, top = verticalPadding),
    ) {
        NookAction("返回", ActionStyle.Quiet, R.drawable.ic_back, onClick = if (searching) clearSearch else onBack)
        Column(Modifier.verticalScroll(rememberScrollState()).padding(bottom = verticalPadding)) {
            if (!compact) {
                Spacer(Modifier.height(16.dp))
                SettingsSearch(query, onChange = { query = it }, onSubmit = { matches.firstOrNull()?.let(choose) })
            }
            if (matches.isEmpty()) {
                Label("没有匹配项", 16, Modifier.padding(16.dp), color = colors.onSurfaceVariant)
            }
            matches.groupBy {
                when (it) {
                    SettingsSection.Appearance, SettingsSection.Layout, SettingsSection.Protection -> "看板"
                    SettingsSection.Computers, SettingsSection.Screen, SettingsSection.Charging -> "连接与设备"
                }
            }.entries.forEachIndexed { index, (group, sections) ->
                if (!compact) {
                    Label(group, 15, Modifier.padding(start = 14.dp, top = 24.dp, bottom = 8.dp), color = colors.onSurfaceVariant)
                } else if (index > 0) {
                    HorizontalDivider(Modifier.padding(vertical = 8.dp), color = colors.outline)
                }
                sections.forEach { section ->
                    val active = selected == section
                    val tint = if (active) colors.primary else colors.onSurfaceVariant
                    Row(
                        Modifier.fillMaxWidth()
                            .then(if (active) Modifier.bringIntoViewRequester(selectedLocation) else Modifier)
                            .clip(RoundedCornerShape(12.dp))
                            .background(if (active) colors.primaryContainer else Color.Transparent)
                            .selectable(active, role = Role.Tab) { choose(section) }
                            .heightIn(min = if (compact) 48.dp else 58.dp)
                            .padding(horizontal = if (compact) 10.dp else 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(if (compact) 10.dp else 14.dp),
                    ) {
                        Symbol(section.icon, if (compact) 20.dp else 23.dp, color = tint)
                        Label(section.title, if (compact) 16 else 18,
                            weight = if (active) FontWeight.Bold else FontWeight.Medium, color = tint)
                    }
                }
            }
        }
    }
}

@Composable
private fun SettingsSearch(query: String?, onChange: (String) -> Unit, onSubmit: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(24.dp)
    Row(
        Modifier.fillMaxWidth().heightIn(min = 48.dp).clip(shape).background(colors.background)
            .border(1.dp, if (query == null) colors.outline else colors.primary, shape)
            .then(if (query == null) Modifier.clickable { onChange("") } else Modifier)
            .padding(horizontal = 14.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Symbol(R.drawable.ic_search, color = colors.onSurfaceVariant)
        Box {
            if (query.isNullOrEmpty()) Label("搜索设置", 17, color = colors.onSurfaceVariant)
            // Disposing the editor ends the input session, including any pending IME composition.
            if (query != null) {
                val focus = remember { FocusRequester() }
                BasicTextField(
                    value = query,
                    onValueChange = onChange,
                    modifier = Modifier.fillMaxWidth().focusRequester(focus),
                    singleLine = true,
                    textStyle = numberStyle.copy(fontSize = 17.sp, color = colors.onSurface),
                    cursorBrush = SolidColor(colors.primary),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = { onSubmit() }),
                )
                LaunchedEffect(Unit) { focus.requestFocus() }
            }
        }
    }
}
