package com.projectp.tvremote

import android.app.Application
import com.projectp.tvremote.widget.RemoteWidget

class TvRemoteApp : Application() {

    /** App-wide dependencies; created in [onCreate]. */
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
        RemoteWidget.refreshOnTvChange(this, container)
    }
}
