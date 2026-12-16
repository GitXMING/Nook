package com.yakun.nook.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.displayCutoutPadding
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.yakun.nook.AiChoice
import com.yakun.nook.BoardLayout
import com.yakun.nook.BoardTemplate
import com.yakun.nook.DashboardState
import com.yakun.nook.Host
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive

internal enum class Page { Dashboard, Settings, Pair }

@Composable
fun NookApp(
    state: DashboardState,
    onSelect: (String) -> Unit,
    onSelectAi: (String, AiChoice) -> Unit,
    onLayout: (BoardLayout) -> Unit,
    onTheme: (String) -> Unit,
    onFollow: (Boolean) -> Unit,
    onPair: (String) -> Unit,
    onCancelPairing: () -> Unit,
    onForget: (String) -> Unit,
) {
    val ids = state.hosts.map { it.id }
    var page by rememberSaveable(ids) { mutableStateOf(Page.Dashboard) }
    var editing by remember(state.selectedId) { mutableStateOf(false) }
    val visible = when {
        state.pairing != null -> Page.Pair
        page == Page.Dashboard && ids.isEmpty() -> Page.Pair
        else -> page
    }
    val close = {
        if (visible == Page.Pair) onCancelPairing()
        page = Page.Dashboard
    }
    BackHandler(visible == Page.Settings || (visible == Page.Pair && (ids.isNotEmpty() || state.pairing != null)), close)

    val owner = LocalLifecycleOwner.current
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(owner) {
        owner.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (isActive) {
                now = System.currentTimeMillis()
                delay(60_000L - now % 60_000L)
            }
        }
    }
    val snackbar = remember { SnackbarHostState() }
    LaunchedEffect(state.error) {
        state.error?.let { snackbar.showSnackbar(it) }
    }
    NookTheme(state.theme) {
        Box(Modifier.fillMaxSize().displayCutoutPadding()) {
            if (editing) {
                BoardEditor(
                    state, state.hosts.single { it.id == state.selectedId }, now,
                    onSave = {
                        onLayout(it)
                        editing = false
                    },
                    onCancel = { editing = false },
                )
            } else Column {
                Header(
                    state = state,
                    page = visible,
                    now = now,
                    onSelect = onSelect,
                    onSettings = { page = Page.Settings },
                    onAdd = { page = Page.Pair },
                    onClose = close,
                )
                when (visible) {
                    Page.Dashboard -> key(ids) {
                        HostPager(state.hosts, ids, ids.indexOf(state.selectedId), onSelect) { host ->
                            Box(Modifier.fillMaxSize().pointerInput(host.id) {
                                detectTapGestures(onLongPress = { editing = true })
                            }) {
                                HostPage(state, host, now) { onSelectAi(host.id, it) }
                            }
                        }
                    }
                    Page.Settings -> Settings(
                        state, onTheme, onFollow, onForget,
                        onTemplate = {
                            onLayout(BoardLayout(template = it))
                            close()
                        },
                        onEdit = {
                            close()
                            editing = true
                        },
                        onAdd = { page = Page.Pair },
                        onSelect = {
                            onSelect(it)
                            close()
                        },
                    )
                    Page.Pair -> PairingScreen(state.candidates, state.pairing, onPair, onCancelPairing)
                }
            }
            SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter))
        }
    }
}

@Composable
private fun HostPager(
    hosts: List<Host>,
    ids: List<String>,
    selected: Int,
    onSelect: (String) -> Unit,
    content: @Composable (Host) -> Unit,
) {
    val count = ids.size
    if (count == 1) {
        content(hosts.single())
        return
    }
    val pager = rememberPagerState(initialPage = selected, pageCount = { count })
    val pageKey = remember(ids) { ids::get }
    LaunchedEffect(pager, selected) {
        if (pager.settledPage != selected) pager.scrollToPage(selected)
        snapshotFlow { pager.settledPage }.collect { page ->
            if (page != selected) onSelect(ids[page])
        }
    }
    HorizontalPager(
        state = pager,
        modifier = Modifier.fillMaxSize(),
        key = pageKey,
        verticalAlignment = Alignment.Top,
    ) { index ->
        content(hosts[index])
    }
}

@Composable
private fun HostPage(state: DashboardState, host: Host, now: Long, onSelectAi: (AiChoice) -> Unit) {
    val template = state.layout.template
    if (template == BoardTemplate.Custom) {
        CustomBoard(state, host, now)
        return
    }
    val choice = state.aiChoices[host.id] ?: AiChoice()
    val style = LocalStyle.current
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val scale = LocalDensity.current.fontScale.coerceAtLeast(1f)
        val short = maxHeight / scale < 460.dp
        val narrow = maxWidth / scale < 760.dp
        val margin = if (narrow) 12.dp else 27.dp
        val gap = if (narrow) 8.dp else if (short) 14.dp else 23.dp
        val height = if (style.wallpaper == null) 1f else (460.dp * scale / maxHeight).coerceIn(0.7f, 1f)
        val available = maxWidth - (margin + gap) * 2 - if (style.showGuides) 1.dp else 0.dp
        if (template == BoardTemplate.Usage) {
            val ai = host.ai
            if (ai == null) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Label(if (host.history.isEmpty()) "等待电脑数据" else "这台电脑未共享 AI 用量", 20)
                }
            } else {
                AiPanel(ai, now, choice, onSelectAi,
                    Modifier.fillMaxWidth().fillMaxHeight(height).padding(horizontal = margin, vertical = 8.dp),
                    usageOnly = true,
                )
            }
            return@BoxWithConstraints
        }
        Row(
            Modifier.fillMaxWidth().fillMaxHeight(height)
                .padding(horizontal = margin)
                .padding(top = if (short) 2.dp else 14.dp, bottom = if (short) 6.dp else if (style.showGuides) 28.dp else 0.dp),
        ) {
            Metrics(host.history, Modifier.weight(1f).fillMaxHeight())
            if (template == BoardTemplate.Overview) host.ai?.let { ai ->
                Spacer(Modifier.width(gap))
                if (style.showGuides) VerticalDivider(color = style.colors.outline)
                Spacer(Modifier.width(gap))
                val panelWidth = (available * 0.38f).coerceAtLeast(238.dp * scale).coerceAtMost(available * 0.5f)
                AiPanel(ai, now, choice, onSelectAi, Modifier.width(panelWidth).fillMaxHeight())
            }
        }
    }
}
