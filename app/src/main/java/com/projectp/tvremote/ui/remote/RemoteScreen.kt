package com.projectp.tvremote.ui.remote

import android.view.HapticFeedbackConstants
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.min
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.projectp.tvremote.R
import com.projectp.tvremote.TvRemoteApp
import com.projectp.tvremote.monetization.AdBanner
import com.projectp.tvremote.ui.premium.UpgradeDialog
import com.projectp.tvremote.data.AppCatalog
import com.projectp.tvremote.data.ControlMode
import com.projectp.tvremote.data.PairedTv
import com.projectp.tvremote.data.Settings
import com.projectp.tvremote.data.Shortcut
import com.projectp.tvremote.protocol.remote.KeyDirection
import com.projectp.tvremote.remote.ConnectionState
import com.projectp.tvremote.ui.theme.TvRemoteTheme
import kotlinx.coroutines.launch

/** Everything the remote screen can ask for. */
interface RemoteActions {
    fun key(keyCode: Int, direction: KeyDirection)
    fun touchpadStep(keyCode: Int)
    fun launch(shortcut: Shortcut)
    fun sendText(text: String)
    fun selectTv(tv: PairedTv)
    fun renameTv(tv: PairedTv, name: String)
    fun forgetTv(tv: PairedTv)
    fun pairNewTv()
    fun pairAgain(tv: PairedTv)
    fun openShortcuts()
    fun openSettings()

    /** Does nothing; for previews. */
    object None : RemoteActions {
        override fun key(keyCode: Int, direction: KeyDirection) = Unit
        override fun touchpadStep(keyCode: Int) = Unit
        override fun launch(shortcut: Shortcut) = Unit
        override fun sendText(text: String) = Unit
        override fun selectTv(tv: PairedTv) = Unit
        override fun renameTv(tv: PairedTv, name: String) = Unit
        override fun forgetTv(tv: PairedTv) = Unit
        override fun pairNewTv() = Unit
        override fun pairAgain(tv: PairedTv) = Unit
        override fun openShortcuts() = Unit
        override fun openSettings() = Unit
    }
}

/** Stateful remote screen: wires [RemoteViewModel], haptics and the "Not connected" hint. */
@Composable
fun RemoteRoute(
    onPairNewTv: () -> Unit,
    onPairAgain: (PairedTv) -> Unit,
    onOpenShortcuts: () -> Unit,
    onOpenSettings: () -> Unit,
    viewModel: RemoteViewModel = viewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val view = LocalView.current
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val notConnected = stringResource(R.string.not_connected)
    val haptics by rememberUpdatedState(state.settings.haptics)
    val latestOnPairNewTv by rememberUpdatedState(onPairNewTv)
    val latestOnOpenShortcuts by rememberUpdatedState(onOpenShortcuts)
    val latestOnOpenSettings by rememberUpdatedState(onOpenSettings)
    val latestOnPairAgain by rememberUpdatedState(onPairAgain)
    val monetization = remember(view) { (view.context.applicationContext as TvRemoteApp).container.monetization }
    val premium by monetization.premium.collectAsStateWithLifecycle()
    val adsAllowed by monetization.adsAllowed.collectAsStateWithLifecycle()
    val latestPremium by rememberUpdatedState(premium)
    var showUpgrade by rememberSaveable { mutableStateOf(false) }

    val actions = remember(viewModel, view, snackbarHostState, scope) {
        object : RemoteActions {
            private fun haptic(type: Int) {
                if (haptics) view.performHapticFeedback(type)
            }

            private fun report(ok: Boolean) {
                // One hint at a time, so a burst of presses doesn't queue a stack of snackbars.
                if (!ok && snackbarHostState.currentSnackbarData == null) {
                    scope.launch { snackbarHostState.showSnackbar(notConnected, duration = SnackbarDuration.Short) }
                }
            }

            override fun key(keyCode: Int, direction: KeyDirection) {
                if (direction != KeyDirection.END_LONG) haptic(HapticFeedbackConstants.KEYBOARD_TAP)
                report(viewModel.sendKey(keyCode, direction))
            }

            override fun touchpadStep(keyCode: Int) {
                haptic(HapticFeedbackConstants.CLOCK_TICK)
                report(viewModel.sendKey(keyCode))
            }

            override fun launch(shortcut: Shortcut) {
                haptic(HapticFeedbackConstants.KEYBOARD_TAP)
                report(viewModel.launch(shortcut.link))
            }

            // The keyboard sheet shows its own "Not connected" hint; a snackbar would be hidden behind it.
            override fun sendText(text: String) {
                viewModel.sendText(text)
            }

            override fun selectTv(tv: PairedTv) = viewModel.selectTv(tv.id)
            override fun renameTv(tv: PairedTv, name: String) = viewModel.renameTv(tv.id, name)
            override fun forgetTv(tv: PairedTv) = viewModel.forgetTv(tv.id)
            override fun pairNewTv() = latestOnPairNewTv()
            override fun pairAgain(tv: PairedTv) = latestOnPairAgain(tv)
            override fun openShortcuts() {
                // Editing the shortcut strip is a premium feature; free users get the upgrade offer instead.
                if (latestPremium) latestOnOpenShortcuts() else showUpgrade = true
            }
            override fun openSettings() = latestOnOpenSettings()
        }
    }

    RemoteScreen(
        state = state,
        actions = actions,
        snackbarHostState = snackbarHostState,
        showAds = !premium && adsAllowed,
        editLocked = !premium,
    )
    if (showUpgrade) UpgradeDialog(monetization, onDismiss = { showUpgrade = false })
}

/** Stateless remote screen. */
@Composable
fun RemoteScreen(
    state: RemoteUiState,
    actions: RemoteActions,
    snackbarHostState: SnackbarHostState,
    modifier: Modifier = Modifier,
    showAds: Boolean = false,
    editLocked: Boolean = false,
) {
    var showSwitcher by rememberSaveable { mutableStateOf(false) }
    var showKeyboard by rememberSaveable { mutableStateOf(false) }
    val tvs = state.tvs

    Scaffold(
        modifier = modifier,
        topBar = {
            RemoteTopBar(
                state = state,
                onOpenSwitcher = { showSwitcher = true },
                onPower = actions::key,
                onOpenShortcuts = actions::openShortcuts,
                onOpenSettings = actions::openSettings,
            )
        },
        snackbarHost = { SnackbarHost(snackbarHostState) },
    ) { padding ->
        when {
            tvs == null -> Box(Modifier.padding(padding)) // still reading the TV list; avoid flashing the empty state
            tvs.isEmpty() -> EmptyState(onFindTv = actions::pairNewTv, modifier = Modifier.padding(padding))
            else -> Column(Modifier.padding(padding).fillMaxSize()) {
                StatusBanner(state.connection, onPairAgain = actions::pairAgain)
                // Pinned banner in the gap under the top bar, well away from the D-pad and volume keys.
                if (showAds) AdBanner()
                RemoteBody(state = state, actions = actions, onOpenKeyboard = { showKeyboard = true }, editLocked = editLocked)
            }
        }
    }

    if (showSwitcher && !tvs.isNullOrEmpty()) {
        TvSwitcherSheet(
            tvs = tvs,
            currentTvId = state.currentTv?.id,
            onSelect = { tv ->
                actions.selectTv(tv)
                showSwitcher = false
            },
            onRename = actions::renameTv,
            onForget = { tv ->
                actions.forgetTv(tv)
                if (tvs.size == 1) showSwitcher = false // the last TV: back to the empty state
            },
            onPairAnother = {
                showSwitcher = false
                actions.pairNewTv()
            },
            onDismiss = { showSwitcher = false },
        )
    }

    if (showKeyboard) {
        KeyboardSheet(
            connected = state.connected,
            textFieldActive = state.textFieldActive,
            onSendText = actions::sendText,
            onKey = { actions.key(it, KeyDirection.SHORT) },
            onDismiss = { showKeyboard = false },
        )
    }
}

/** Remote controls; portrait stacks everything with the pad in the middle, landscape puts the pad beside the rest. */
@Composable
private fun RemoteBody(state: RemoteUiState, actions: RemoteActions, onOpenKeyboard: () -> Unit, editLocked: Boolean) {
    val mode = state.settings.controlMode
    BoxWithConstraints(Modifier.fillMaxSize()) {
        if (maxWidth > maxHeight) {
            val padSize = min(280.dp, maxHeight - 32.dp).coerceAtLeast(160.dp)
            Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.weight(1f).padding(16.dp), contentAlignment = Alignment.Center) {
                    NavigationPad(mode, actions::key, actions::touchpadStep, padSize)
                }
                Column(
                    verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
                    modifier = Modifier
                        .weight(1f)
                        .verticalScroll(rememberScrollState())
                        .padding(vertical = 16.dp),
                ) {
                    ShortcutRow(state.shortcuts, actions::launch, actions::openShortcuts, editLocked = editLocked)
                    NavigationRow(actions::key, onOpenKeyboard)
                    VolumeMediaChannelRow(actions::key, Modifier.padding(horizontal = 16.dp))
                }
            }
        } else {
            val padSize = min(280.dp, maxWidth - 48.dp)
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                // Content sits at the bottom (thumb reach) and scrolls when the screen is short.
                verticalArrangement = Arrangement.spacedBy(20.dp, Alignment.Bottom),
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .heightIn(min = maxHeight)
                    .padding(bottom = 24.dp, top = 8.dp),
            ) {
                ShortcutRow(state.shortcuts, actions::launch, actions::openShortcuts, Modifier.fillMaxWidth(), editLocked = editLocked)
                NavigationPad(
                    mode, actions::key, actions::touchpadStep, padSize,
                    Modifier.padding(horizontal = 24.dp),
                )
                NavigationRow(actions::key, onOpenKeyboard, Modifier.padding(horizontal = 16.dp))
                VolumeMediaChannelRow(actions::key, Modifier.padding(horizontal = 16.dp))
            }
        }
    }
}

private val previewTv = PairedTv(id = "ab12", name = "Living room TV", host = "192.168.1.20")

private fun previewState(mode: ControlMode) = RemoteUiState(
    connection = ConnectionState.Connected(previewTv),
    tvs = listOf(previewTv),
    shortcuts = AppCatalog.defaults,
    settings = Settings(controlMode = mode),
)

@Preview(name = "Remote — connected, D-pad", showSystemUi = true)
@Composable
private fun RemoteScreenDPadPreview() {
    TvRemoteTheme {
        RemoteScreen(previewState(ControlMode.DPAD), RemoteActions.None, remember { SnackbarHostState() })
    }
}

@Preview(name = "Remote — touchpad, dark", showSystemUi = true, uiMode = android.content.res.Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun RemoteScreenTouchpadPreview() {
    TvRemoteTheme {
        RemoteScreen(previewState(ControlMode.TOUCHPAD), RemoteActions.None, remember { SnackbarHostState() })
    }
}

@Preview(name = "Remote — needs pairing", showSystemUi = true)
@Composable
private fun RemoteScreenNeedsPairingPreview() {
    TvRemoteTheme {
        RemoteScreen(
            previewState(ControlMode.DPAD).copy(connection = ConnectionState.NeedsPairing(previewTv)),
            RemoteActions.None,
            remember { SnackbarHostState() },
        )
    }
}

@Preview(name = "Remote — no TV", showSystemUi = true)
@Composable
private fun RemoteScreenEmptyPreview() {
    TvRemoteTheme {
        RemoteScreen(RemoteUiState(tvs = emptyList()), RemoteActions.None, remember { SnackbarHostState() })
    }
}
