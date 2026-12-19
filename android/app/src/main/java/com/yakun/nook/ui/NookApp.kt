package com.yakun.nook.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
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
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.unit.IntOffset
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.yakun.nook.AiChoice
import com.yakun.nook.BoardLayout
import com.yakun.nook.ChargeAction
import com.yakun.nook.DashboardState
import com.yakun.nook.Host
import com.yakun.nook.ProtectionChange
import com.yakun.nook.RootManager
import com.yakun.nook.ScreenProtection
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive

internal enum class Page { Dashboard, Settings, Pair, Details }

internal val LocalPixelShift = compositionLocalOf { 0 }

@Composable
internal fun NookApp(
    state: DashboardState,
    protection: ScreenProtection,
    onProtection: (ProtectionChange) -> Unit,
    onSelect: (String) -> Unit,
    onSelectAi: (String, AiChoice) -> Unit,
    onLayout: (BoardLayout) -> Unit,
    onTheme: (String) -> Unit,
    onFollow: (Boolean) -> Unit,
    chargeSettingsRequestId: Int,
    notificationsVisible: Boolean,
    onCharge: (ChargeAction) -> Unit,
    onOpenManager: (RootManager) -> Boolean,
    onPair: (String) -> Unit,
    onCancelPairing: () -> Unit,
    onForget: (String) -> Unit,
) {
    val ids = state.hosts.map { it.id }
    // Pairing and details belong to the current host. Settings survive even the last host leaving.
    var hostPage by rememberSaveable(state.selectedId) { mutableStateOf(Page.Dashboard) }
    var section by rememberSaveable { mutableStateOf<SettingsSection?>(null) }
    var editing by remember(state.selectedId) { mutableStateOf(false) }
    var boardPage by remember(state.selectedId) { mutableStateOf(IntOffset.Zero) }
    var handledChargeSettingsRequestId by rememberSaveable { mutableIntStateOf(0) }
    // Defer notification taps until the draft or pairing is finished. Reopening settings
    // starts a fresh visit, closing any previous search, menu or confirmation dialog.
    if (chargeSettingsRequestId != handledChargeSettingsRequestId && !editing && state.pairing == null) {
        val keyboard = LocalSoftwareKeyboardController.current
        LaunchedEffect(chargeSettingsRequestId) {
            keyboard?.hide()
            section = SettingsSection.Charging
            handledChargeSettingsRequestId = chargeSettingsRequestId
        }
    }
    val visible = when {
        state.pairing != null -> Page.Pair
        section != null -> Page.Settings
        ids.isEmpty() -> Page.Pair
        else -> hostPage
    }
    val boardVisible = visible == Page.Dashboard && !editing
    if (boardVisible) {
        DisposableEffect(protection, state.protection) {
            protection.board = state.protection
            onDispose { protection.board = null }
        }
    }
    val close = {
        if (visible == Page.Pair) onCancelPairing()
        section = null
        hostPage = Page.Dashboard
    }
    val addHost = {
        section = null
        hostPage = Page.Pair
    }
    val canClose = visible == Page.Details ||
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
        val background = when (visible) {
            Page.Settings -> Modifier.background(LocalStyle.current.background)
            Page.Details -> Modifier.background(LocalStyle.current.background.copy(alpha = 0.88f))
            else -> Modifier
        }
        Box(background.fillMaxSize().displayCutoutPadding()) {
            if (editing) {
                BoardScreen(
                    state, state.hosts.single { it.id == state.selectedId }, now, boardPage, { boardPage = it },
                    onDetails = { hostPage = Page.Details },
                    onSelectAi = { onSelectAi(checkNotNull(state.selectedId), it) },
                    onFinish = { layout ->
                        if (layout != null) onLayout(layout)
                        editing = false
                    },
                )
            } else Column {
                if (visible != Page.Settings) {
                    Header(
                        state = state,
                        page = visible,
                        now = now,
                        onSelect = onSelect,
                        onSettings = { section = SettingsSection.Appearance },
                        onAdd = addHost,
                        onClose = close,
                    )
                }
                when (visible) {
                    Page.Dashboard -> key(ids) {
                        CompositionLocalProvider(LocalPixelShift provides protection.step) {
                            HostPager(state.hosts, ids, ids.indexOf(state.selectedId), onSelect, protection) { host ->
                                Box(Modifier.fillMaxSize().pointerInput(host.id) {
                                    detectTapGestures(onLongPress = { editing = true })
                                }) {
                                    BoardScreen(
                                        state, host, now, boardPage, { boardPage = it },
                                        onDetails = { hostPage = Page.Details },
                                        onSelectAi = { onSelectAi(host.id, it) },
                                    )
                                }
                            }
                        }
                    }
                    Page.Settings -> key(handledChargeSettingsRequestId) {
                        Settings(
                            state, checkNotNull(section),
                            onSection = { section = it },
                            onClose = close,
                            onTheme = onTheme,
                            onProtection = onProtection,
                            onFollow = onFollow,
                            notificationsVisible = notificationsVisible,
                            onCharge = onCharge,
                            onOpenManager = onOpenManager,
                            onForget = onForget,
                            onTemplate = {
                                boardPage = IntOffset.Zero
                                onLayout(BoardLayout(it))
                                close()
                            },
                            onEdit = {
                                close()
                                editing = true
                            },
                            onAdd = addHost,
                            onSelect = {
                                onSelect(it)
                                close()
                            },
                        )
                    }
                    Page.Details -> AiDetails(state.hosts.single { it.id == state.selectedId }, now)
                    Page.Pair -> PairingScreen(state.candidates, state.pairing, onPair, onCancelPairing)
                }
            }
            SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter)) { data ->
                NookNotice(data.visuals.message, data::dismiss)
            }
        }
        if (boardVisible && protection.shade > 0f) {
            val opacity = remember { Animatable(0f) }
            LaunchedEffect(opacity) { opacity.animateTo(protection.shade, tween(1_000)) }
            Canvas(Modifier.fillMaxSize()) { drawRect(Color.Black, alpha = opacity.value) }
        }
    }
}

@Composable
private fun HostPager(
    hosts: List<Host>,
    ids: List<String>,
    selected: Int,
    onSelect: (String) -> Unit,
    protection: ScreenProtection,
    content: @Composable (Host) -> Unit,
) {
    val count = ids.size
    if (count == 1) {
        content(hosts.single())
        return
    }
    val pager = rememberPagerState(initialPage = selected, pageCount = { count })
    if (pager.isScrollInProgress) {
        DisposableEffect(protection) {
            protection.scrolling = true
            onDispose { protection.scrolling = false }
        }
    }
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
