package com.projectp.tvremote.widget

import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import com.projectp.tvremote.TvRemoteApp
import com.projectp.tvremote.protocol.remote.KeyCodes
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * "TV Remote" quick-settings tile: a tap sends play/pause to the last-used TV via [QuickKeyReceiver];
 * a long-press opens the app (MainActivity handles ACTION_QS_TILE_PREFERENCES). The tile is ACTIVE
 * when a TV is paired and UNAVAILABLE otherwise.
 */
class RemoteTileService : TileService() {

    private var stateJob: Job? = null

    override fun onStartListening() {
        super.onStartListening()
        val container = (application as TvRemoteApp).container
        stateJob?.cancel()
        stateJob = container.appScope.launch {
            val paired = try {
                container.tvStore.lastUsed.first() != null
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // appScope has no CoroutineExceptionHandler: treat any store failure as "no TV".
                false
            }
            withContext(Dispatchers.Main) {
                // Cancelled in onStopListening (also on the main thread), so we never update a stopped tile.
                val tile = qsTile ?: return@withContext
                tile.state = if (paired) Tile.STATE_ACTIVE else Tile.STATE_UNAVAILABLE
                tile.updateTile()
            }
        }
    }

    override fun onStopListening() {
        stateJob?.cancel()
        stateJob = null
        super.onStopListening()
    }

    override fun onClick() {
        super.onClick()
        // A short explicit broadcast; no foreground work is started from the tile.
        sendBroadcast(QuickKeys.intent(this, KeyCodes.MEDIA_PLAY_PAUSE))
    }
}
