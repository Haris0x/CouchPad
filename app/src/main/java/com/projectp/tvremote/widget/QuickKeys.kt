package com.projectp.tvremote.widget

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import com.projectp.tvremote.R
import com.projectp.tvremote.protocol.remote.KeyCodes

/** One widget button: the TV key it sends, its icon and its accessible label. */
data class QuickButton(val keyCode: Int, @DrawableRes val iconRes: Int, @StringRes val labelRes: Int)

/** The keys the tile and widget may send, and the broadcast that carries them to [QuickKeyReceiver]. */
object QuickKeys {
    const val ACTION = "com.projectp.tvremote.QUICK_KEY"
    const val EXTRA_KEY_CODE = "keyCode"

    /** Widget buttons, left to right. */
    val widgetButtons: List<QuickButton> = listOf(
        QuickButton(KeyCodes.POWER, R.drawable.ic_quick_power, R.string.power),
        QuickButton(KeyCodes.VOLUME_DOWN, R.drawable.ic_quick_volume_down, R.string.volume_down),
        QuickButton(KeyCodes.VOLUME_UP, R.drawable.ic_quick_volume_up, R.string.volume_up),
        QuickButton(KeyCodes.MEDIA_PLAY_PAUSE, R.drawable.ic_quick_play_pause, R.string.play_pause),
        QuickButton(KeyCodes.HOME, R.drawable.ic_quick_home, R.string.home),
    )

    /** Keys [QuickKeyReceiver] will send; the tile's play/pause is one of the widget keys. */
    val allowed: Set<Int> = widgetButtons.map { it.keyCode }.toSet()

    /** The key code to send for a received broadcast, or null if it is not a quick-key request. */
    fun parse(action: String?, keyCode: Int): Int? = keyCode.takeIf { action == ACTION && it in allowed }

    /**
     * Per-key data URI. Glance builds the widget's PendingIntents itself (we cannot pick their request
     * codes), and PendingIntent identity ignores extras, so the data URI keeps each key's intent distinct.
     */
    fun dataUri(keyCode: Int): String = "tvremote://quick-key/$keyCode"

    /** Explicit broadcast to [QuickKeyReceiver] asking it to send [keyCode] to the last-used TV. */
    fun intent(context: Context, keyCode: Int): Intent =
        Intent(context, QuickKeyReceiver::class.java)
            .setAction(ACTION)
            .setData(Uri.parse(dataUri(keyCode)))
            .putExtra(EXTRA_KEY_CODE, keyCode)
}
