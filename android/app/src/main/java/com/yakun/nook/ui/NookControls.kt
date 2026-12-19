package com.yakun.nook.ui

import android.os.Build
import androidx.annotation.DrawableRes
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.yakun.nook.R

private val itemShape = RoundedCornerShape(10.dp)
private val panelShape = RoundedCornerShape(16.dp)

@Composable
internal fun NookMenu(
    expanded: Boolean,
    onDismiss: () -> Unit,
    width: Dp = 228.dp,
    content: @Composable ColumnScope.() -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val anchor = LocalView.current
    // Compose positions and scrolls the popup, including when it opens inside a dialog.
    DropdownMenu(
        expanded = expanded,
        onDismissRequest = onDismiss,
        modifier = Modifier.width(width),
        shape = panelShape,
        containerColor = colors.surfaceContainer,
        tonalElevation = 0.dp,
        shadowElevation = 10.dp,
        border = BorderStroke(1.dp, colors.outlineVariant),
    ) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) {
            // A focusable popup owns system UI flags on pre-InsetsController Android.
            // Keep the host's immersive mode while the menu has window focus.
            val popup = LocalView.current
            SideEffect {
                @Suppress("DEPRECATION")
                popup.rootView.systemUiVisibility = anchor.rootView.systemUiVisibility
            }
        }
        content()
    }
}

@Composable
internal fun MenuChoice(
    text: String,
    @DrawableRes icon: Int,
    modifier: Modifier = Modifier,
    selected: Boolean = false,
    onClick: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val accent = if (selected) colors.primary else colors.onSurface
    Row(
        modifier.fillMaxWidth().padding(horizontal = 8.dp).clip(itemShape)
            .background(if (selected) colors.primaryContainer else Color.Transparent)
            .clickable(role = Role.Button, onClick = onClick)
            .heightIn(min = 48.dp).padding(horizontal = 12.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Symbol(icon, 20.dp, color = accent)
        Text(
            text, Modifier.weight(1f), fontSize = 16.sp, color = colors.onSurface, style = numberStyle,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
        )
        if (selected) Symbol(R.drawable.ic_check, 20.dp, color = accent)
    }
}

@Composable
internal fun ExpandIcon(open: Boolean, size: Dp = 18.dp) {
    val rotation by animateFloatAsState(if (open) 180f else 0f, label = "菜单展开")
    val colors = MaterialTheme.colorScheme
    Symbol(R.drawable.ic_expand, size, Modifier.rotate(rotation), if (open) colors.primary else colors.onSurface)
}

@Composable
internal fun <T> Picker(
    items: List<T>,
    selected: T,
    modifier: Modifier,
    label: (T) -> String,
    @DrawableRes icon: Int,
    caption: String? = null,
    titleSize: Int = 16,
    menuLabel: (T) -> String = label,
    onSelect: (T) -> Unit,
) {
    var open by remember { mutableStateOf(false) }
    val colors = MaterialTheme.colorScheme
    Column(modifier, verticalArrangement = Arrangement.spacedBy(5.dp)) {
        if (caption != null) Label(caption, 14, color = colors.onSurfaceVariant)
        BoxWithConstraints {
            val field = if (caption == null) Modifier else Modifier
                .background(colors.background.copy(alpha = 0.5f), itemShape)
                .border(1.dp, if (open) colors.primary else colors.outlineVariant, itemShape)
            Row(
                Modifier.fillMaxWidth().then(field).clip(itemShape)
                    .clickable(enabled = items.size > 1, role = Role.Button) { open = true }
                    .heightIn(min = 48.dp).padding(horizontal = if (caption == null) 0.dp else 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(if (caption == null) 4.dp else 10.dp),
            ) {
                if (caption != null) Symbol(icon, color = colors.primary)
                Label(
                    label(selected), titleSize, Modifier.weight(1f, fill = caption != null),
                    if (caption == null) FontWeight.Bold else FontWeight.Medium,
                )
                if (items.size > 1) ExpandIcon(open, if (caption == null) 23.dp else 18.dp)
            }
            NookMenu(open, { open = false }, if (caption == null) 234.dp else maxWidth) {
                items.forEach { item ->
                    MenuChoice(menuLabel(item), icon, selected = item == selected) {
                        open = false
                        onSelect(item)
                    }
                }
            }
        }
    }
}

internal enum class ActionStyle { Accent, Primary, Quiet, Danger }

@Composable
internal fun NookAction(
    text: String,
    style: ActionStyle = ActionStyle.Accent,
    @DrawableRes icon: Int? = null,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val tint = if (!enabled) colors.onSurfaceVariant else when (style) {
        ActionStyle.Accent -> colors.primary
        ActionStyle.Primary -> colors.onPrimary
        ActionStyle.Quiet -> colors.onSurfaceVariant
        ActionStyle.Danger -> colors.error
    }
    val fill = when (style) {
        ActionStyle.Accent -> colors.primaryContainer
        ActionStyle.Primary -> colors.primary
        ActionStyle.Quiet -> Color.Transparent
        ActionStyle.Danger -> colors.error.copy(alpha = 0.13f)
    }
    Box(
        Modifier.widthIn(min = 48.dp).heightIn(min = 48.dp).clip(itemShape)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Row(
            Modifier.background(if (enabled) fill else colors.outlineVariant, itemShape)
                .heightIn(min = 38.dp).padding(horizontal = if (style == ActionStyle.Primary) 18.dp else 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            if (icon != null) Symbol(icon, 18.dp, color = tint)
            Label(text, 15, weight = FontWeight.Medium, color = tint)
        }
    }
}

@Composable
internal fun NookDialog(
    title: String,
    @DrawableRes icon: Int,
    onDismiss: () -> Unit,
    actions: @Composable RowScope.() -> Unit,
    content: @Composable ColumnScope.() -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(
            modifier = Modifier.padding(16.dp).widthIn(max = 440.dp).fillMaxWidth(),
            shape = RoundedCornerShape(20.dp),
            color = colors.surfaceContainer,
            border = BorderStroke(1.dp, colors.outlineVariant),
        ) {
            Column(Modifier.padding(horizontal = 20.dp, vertical = 12.dp)) {
                Row(
                    Modifier.fillMaxWidth().heightIn(min = 44.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Symbol(icon, 24.dp, color = colors.primary)
                    Label(title, 21, Modifier.weight(1f), FontWeight.Bold)
                }
                Column(
                    Modifier.fillMaxWidth().weight(1f, fill = false).verticalScroll(rememberScrollState())
                        .padding(top = 8.dp, bottom = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    content = content,
                )
                HorizontalDivider(color = colors.outlineVariant)
                Row(
                    Modifier.fillMaxWidth().padding(top = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                    verticalAlignment = Alignment.CenterVertically,
                    content = actions,
                )
            }
        }
    }
}

@Composable
internal fun NookNotice(message: String, onDismiss: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Surface(
        modifier = Modifier.padding(16.dp).widthIn(max = 480.dp),
        shape = panelShape,
        color = colors.surfaceContainer,
        border = BorderStroke(1.dp, colors.outlineVariant),
        shadowElevation = 8.dp,
    ) {
        Row(Modifier.padding(start = 18.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(message, Modifier.weight(1f, fill = false).padding(vertical = 12.dp), style = numberStyle, fontSize = 16.sp)
            Box(
                Modifier.size(48.dp).clip(itemShape).clickable(role = Role.Button, onClick = onDismiss),
                contentAlignment = Alignment.Center,
            ) {
                Symbol(R.drawable.ic_close, 18.dp, color = colors.primary, description = "关闭")
            }
        }
    }
}
