package com.projectp.tvremote.screenshots

import com.projectp.tvremote.data.AppCatalog
import com.projectp.tvremote.data.ControlMode
import com.projectp.tvremote.data.PairedTv
import com.projectp.tvremote.data.Settings
import com.projectp.tvremote.remote.ConnectionState
import com.projectp.tvremote.ui.remote.RemoteUiState

/** Pixel-like phone, portrait: 411 x 891 dp at 440 dpi. */
const val PHONE = "w411dp-h891dp-port-440dpi"

/**
 * Where the PNGs go: `<repo>/screenshots/`. Unit tests run with the module directory (`app/`) as
 * the working directory. Roborazzi writes only in record mode (`recordRoborazziDebug`).
 */
fun shot(name: String): String = "../screenshots/$name.png"

object Samples {
    val livingRoom = PairedTv(id = "ab12", name = "Living Room TV", host = "192.168.1.20")
    val bedroom = PairedTv(id = "cd34", name = "Bedroom TV", host = "192.168.1.34")

    fun remote(
        mode: ControlMode = ControlMode.DPAD,
        connection: ConnectionState = ConnectionState.Connected(livingRoom),
    ) = RemoteUiState(
        connection = connection,
        tvs = listOf(livingRoom, bedroom),
        shortcuts = AppCatalog.defaults,
        settings = Settings(controlMode = mode),
    )
}
