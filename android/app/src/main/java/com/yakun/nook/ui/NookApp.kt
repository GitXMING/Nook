package com.yakun.nook.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.displayCutoutPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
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
import androidx.compose.ui.unit.IntOffset
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.yakun.nook.AiChoice
import com.yakun.nook.BoardLayout
import com.yakun.nook.DashboardState
import com.yakun.nook.Host
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive

internal enum class Page { Dashboard, Settings, Pair, Details }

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
    var boardPage by remember(state.selectedId) { mutableStateOf(IntOffset.Zero) }
    val visible = when {
        state.pairing != null -> Page.Pair
        page != Page.Settings && ids.isEmpty() -> Page.Pair
        else -> page
    }
    val close = {
        if (visible == Page.Pair) onCancelPairing()
        page = Page.Dashboard
    }
    val canClose = visible == Page.Settings || visible == Page.Details ||
        (visible == Page.Pair && (ids.isNotEmpty() || state.pairing != null))
    BackHandler(canClose, close)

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
    NookTheme(state.theme, previews = visible == Page.Settings) {
        val background = if (visible == Page.Details) {
            Modifier.background(LocalStyle.current.background.copy(alpha = 0.88f))
        } else Modifier
        Box(background.fillMaxSize().displayCutoutPadding()) {
            if (editing) {
                BoardScreen(
                    state, state.hosts.single { it.id == state.selectedId }, now, boardPage, { boardPage = it },
                    onDetails = { page = Page.Details },
                    onSelectAi = { onSelectAi(checkNotNull(state.selectedId), it) },
                    onFinish = { layout ->
                        if (layout != null) onLayout(layout)
                        editing = false
                    },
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
                                BoardScreen(
                                    state, host, now, boardPage, { boardPage = it },
                                    onDetails = { page = Page.Details },
                                    onSelectAi = { onSelectAi(host.id, it) },
                                )
                            }
                        }
                    }
                    Page.Settings -> Settings(
                        state, onTheme, onFollow, onForget,
                        onTemplate = {
                            boardPage = IntOffset.Zero
                            onLayout(BoardLayout(it))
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
                    Page.Details -> AiDetails(state.hosts.single { it.id == state.selectedId }, now)
                    Page.Pair -> PairingScreen(state.candidates, state.pairing, onPair, onCancelPairing)
                }
            }
            SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter)) { data ->
                NookNotice(data.visuals.message, data::dismiss)
            }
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
