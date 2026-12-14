package com.projectp.tvremote.widget

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.widget.Toast
import com.projectp.tvremote.R
import com.projectp.tvremote.TvRemoteApp
import com.projectp.tvremote.remote.ConnectionState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Not exported. Receives explicit [QuickKeys.ACTION] broadcasts from the widget buttons and the
 * quick-settings tile and sends the key through the app's connected session if there is one
 * (see [sendQuickKey]), else through [com.projectp.tvremote.remote.QuickCommandRunner].
 * Shows "TV not reachable" when the key could not be delivered.
 */
class QuickKeyReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val keyCode = QuickKeys.parse(intent.action, intent.getIntExtra(QuickKeys.EXTRA_KEY_CODE, -1)) ?: return
        val app = context.applicationContext as TvRemoteApp
        val container = app.container
        val pendingResult = goAsync()
        container.appScope.launch {
            try {
                val sent = try {
                    withTimeoutOrNull(SEND_TIMEOUT_MS) {
                        val controller = container.controller
                        sendQuickKey(
                            keyCode = keyCode,
                            appConnected = controller.state.value is ConnectionState.Connected,
                            sendViaApp = { controller.sendKey(it) },
                            sendViaRunner = { container.quickCommands.send(it) },
                        )
                    } ?: false
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    false
                }
                if (!sent) {
                    withContext(Dispatchers.Main) {
                        Toast.makeText(app, R.string.tv_not_reachable, Toast.LENGTH_SHORT).show()
                    }
                }
            } finally {
                pendingResult.finish()
            }
        }
    }

    private companion object {
        /** Inside the ~10 s goAsync() window. */
        const val SEND_TIMEOUT_MS = 8_000L
    }
}
