package com.projectp.tvremote.screenshots

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onRoot
import com.github.takahirom.roborazzi.ExperimentalRoborazziApi
import com.github.takahirom.roborazzi.captureRoboImage
import com.github.takahirom.roborazzi.captureScreenRoboImage
import com.projectp.tvremote.data.AppCatalog
import com.projectp.tvremote.data.ControlMode
import com.projectp.tvremote.data.Settings
import com.projectp.tvremote.discovery.DiscoveredTv
import com.projectp.tvremote.remote.ConnectionState
import com.projectp.tvremote.ui.pairing.DiscoveryUi
import com.projectp.tvremote.ui.pairing.PairingCallbacks
import com.projectp.tvremote.ui.pairing.PairingMessage
import com.projectp.tvremote.ui.pairing.PairingScreen
import com.projectp.tvremote.ui.pairing.PairingStep
import com.projectp.tvremote.ui.pairing.PairingTarget
import com.projectp.tvremote.ui.pairing.PairingUiState
import com.projectp.tvremote.ui.remote.KeyboardSheet
import com.projectp.tvremote.ui.remote.RemoteActions
import com.projectp.tvremote.ui.remote.RemoteScreen
import com.projectp.tvremote.ui.remote.RemoteUiState
import com.projectp.tvremote.ui.remote.TvSwitcherSheet
import com.projectp.tvremote.ui.settings.SettingsScreen
import com.projectp.tvremote.ui.shortcuts.ShortcutEditorScreen
import com.projectp.tvremote.ui.shortcuts.ShortcutEditorState
import com.projectp.tvremote.ui.theme.TvRemoteTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Renders the stateless screens to `screenshots/`. Excluded from the normal unit-test run; record with
 * `gradlew recordRoborazziDebug --tests "com.projectp.tvremote.screenshots.*"`.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
// A plain Application: the real one starts the connection controller and the widget refresher.
@Config(sdk = [35], qualifiers = PHONE, application = Application::class)
@OptIn(ExperimentalRoborazziApi::class)
class ScreenScreenshots {

    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private fun capture(name: String, dark: Boolean, wholeScreen: Boolean = false, content: @Composable () -> Unit) {
        compose.setContent { TvRemoteTheme(darkTheme = dark, dynamicColor = false, content = content) }
        compose.waitForIdle()
        // Note: indeterminate progress spinners render as a dot (their infinite animation is held at frame 0).
        if (wholeScreen) captureScreenRoboImage(shot(name)) else compose.onRoot().captureRoboImage(shot(name))
    }

    @Composable
    private fun Remote(state: RemoteUiState) {
        RemoteScreen(state, RemoteActions.None, remember { SnackbarHostState() })
    }

    // 1-2: connected
    @Test fun remoteDpadDark() = capture("01-remote-dpad-dark", dark = true) { Remote(Samples.remote()) }

    @Test fun remoteDpadLight() = capture("02-remote-dpad-light", dark = false) { Remote(Samples.remote()) }

    @Test fun remoteTouchpadDark() =
        capture("03-remote-touchpad-dark", dark = true) { Remote(Samples.remote(ControlMode.TOUCHPAD)) }

    @Test fun remoteTouchpadLight() =
        capture("04-remote-touchpad-light", dark = false) { Remote(Samples.remote(ControlMode.TOUCHPAD)) }

    // 3: not connected
    @Test fun remoteReconnecting() = capture("05-remote-reconnecting-dark", dark = true) {
        Remote(Samples.remote(connection = ConnectionState.Reconnecting(Samples.livingRoom)))
    }

    @Test fun remoteNeedsPairing() = capture("06-remote-needs-pairing-light", dark = false) {
        Remote(Samples.remote(connection = ConnectionState.NeedsPairing(Samples.livingRoom)))
    }

    // 4: no TV
    @Test fun remoteEmpty() = capture("07-remote-empty-dark", dark = true) { Remote(RemoteUiState(tvs = emptyList())) }

    // 5: pairing
    @Test fun pairingDiscovered() = capture("08-pairing-discovery-dark", dark = true) {
        PairingScreen(
            state = PairingUiState(
                discovery = DiscoveryUi(
                    tvs = listOf(
                        DiscoveredTv("Living Room TV", "192.168.1.20", 6466),
                        DiscoveredTv("Bedroom TV", "192.168.1.34", 6466),
                    ),
                    searching = true,
                ),
            ),
            code = "",
            manualHost = "",
            callbacks = PairingCallbacks(),
        )
    }

    @Test fun pairingTips() = capture("09-pairing-tips-manual-ip-light", dark = false) {
        PairingScreen(
            state = PairingUiState(discovery = DiscoveryUi(searching = false, tipsDue = true)),
            code = "",
            manualHost = "192.168.1.",
            callbacks = PairingCallbacks(),
        )
    }

    private val codeStep = PairingStep.EnterCode(PairingTarget("Living Room TV", "192.168.1.20"))

    @Test fun pairingCode() = capture("10-pairing-code-dark", dark = true) {
        PairingScreen(PairingUiState(step = codeStep), code = "A1F", manualHost = "", callbacks = PairingCallbacks())
    }

    @Test fun pairingWrongCode() = capture("11-pairing-wrong-code-light", dark = false) {
        PairingScreen(
            PairingUiState(step = codeStep, message = PairingMessage.WrongCode),
            code = "A1F9C2",
            manualHost = "",
            callbacks = PairingCallbacks(),
        )
    }

    // 6: sheets, over the remote (they open their own window, so capture the whole screen)
    @Test fun tvSwitcher() = capture("12-tv-switcher-sheet-dark", dark = true, wholeScreen = true) {
        val state = Samples.remote()
        Remote(state)
        TvSwitcherSheet(
            tvs = state.tvs!!,
            currentTvId = Samples.livingRoom.id,
            onSelect = {}, onRename = { _, _ -> }, onForget = {}, onPairAnother = {}, onDismiss = {},
        )
    }

    @Test fun keyboard() = capture("13-keyboard-sheet-light", dark = false, wholeScreen = true) {
        Remote(Samples.remote())
        KeyboardSheet(connected = true, textFieldActive = true, onSendText = {}, onKey = {}, onDismiss = {})
    }

    // 7: shortcut editor, settings
    @Test fun shortcutEditor() = capture("14-shortcut-editor-dark", dark = true) {
        ShortcutEditorScreen(
            state = ShortcutEditorState(AppCatalog.defaults, AppCatalog.all.drop(4), loaded = true),
            onAdd = {}, onRemove = {}, onMove = { _, _ -> }, onAddCustom = { _, _ -> }, onBack = {},
        )
    }

    @Test fun settings() = capture("15-settings-light", dark = false) {
        SettingsScreen(Settings(), "1.0", {}, {}, {}, {})
    }
}
