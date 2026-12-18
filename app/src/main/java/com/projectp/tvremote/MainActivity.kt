package com.projectp.tvremote

import android.os.Bundle
import android.view.KeyEvent
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.projectp.tvremote.protocol.remote.KeyCodes
import com.projectp.tvremote.remote.ConnectionState
import com.projectp.tvremote.ui.AppNavHost
import com.projectp.tvremote.ui.Routes
import com.projectp.tvremote.ui.theme.TvRemoteTheme
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {

    private val container: AppContainer get() = (application as TvRemoteApp).container

    /** True while the remote screen is the current destination; phone volume keys then control the TV. */
    private var remoteVisible = false

    /** The phone key code whose key-down we consumed, so the matching key-up is consumed too. */
    private var consumedVolumeKey: Int? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            TvRemoteTheme {
                AppNavHost(onDestinationChange = { route -> remoteVisible = route == Routes.REMOTE })
            }
        }
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                container.settingsStore.settings.map { it.keepScreenOn }.distinctUntilChanged().collect { on ->
                    if (on) {
                        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                    } else {
                        window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                    }
                }
            }
        }
    }

    override fun onStart() {
        super.onStart()
        container.controller.setForeground(true)
        container.monetization.onActivityStart(this)
    }

    override fun onStop() {
        container.controller.setForeground(false)
        super.onStop()
    }

    /** One TV volume step per key-down, auto-repeat included, while the remote screen is shown and connected. */
    override fun onKeyDown(keyCode: Int, event: KeyEvent): Boolean {
        val tvKey = tvVolumeKey(keyCode)
        if (tvKey != null && remoteVisible && container.controller.state.value is ConnectionState.Connected) {
            container.controller.sendKey(tvKey)
            consumedVolumeKey = keyCode
            return true
        }
        return super.onKeyDown(keyCode, event)
    }

    override fun onKeyUp(keyCode: Int, event: KeyEvent): Boolean {
        if (consumedVolumeKey == keyCode) {
            consumedVolumeKey = null
            return true
        }
        return super.onKeyUp(keyCode, event)
    }

    private fun tvVolumeKey(keyCode: Int): Int? = when (keyCode) {
        KeyEvent.KEYCODE_VOLUME_UP -> KeyCodes.VOLUME_UP
        KeyEvent.KEYCODE_VOLUME_DOWN -> KeyCodes.VOLUME_DOWN
        else -> null
    }
}
