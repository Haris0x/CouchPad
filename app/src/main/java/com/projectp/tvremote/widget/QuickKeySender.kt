package com.projectp.tvremote.widget

/**
 * Sends a widget/tile key. When the app's own session is connected (e.g. the notification shade
 * is pulled down over the open app), uses it via [sendViaApp] so the TV never sees a second
 * session with the same client certificate; otherwise, or if that send fails, uses [sendViaRunner].
 */
internal suspend fun sendQuickKey(
    keyCode: Int,
    appConnected: Boolean,
    sendViaApp: (Int) -> Boolean,
    sendViaRunner: suspend (Int) -> Boolean,
): Boolean = (appConnected && sendViaApp(keyCode)) || sendViaRunner(keyCode)
