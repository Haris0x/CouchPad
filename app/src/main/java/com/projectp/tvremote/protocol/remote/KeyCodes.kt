package com.projectp.tvremote.protocol.remote

/** Android `KeyEvent` key codes sent in `remote_key_inject`. */
object KeyCodes {
    const val DPAD_UP = 19
    const val DPAD_DOWN = 20
    const val DPAD_LEFT = 21
    const val DPAD_RIGHT = 22
    const val DPAD_CENTER = 23
    const val BACK = 4
    const val HOME = 3
    const val POWER = 26
    const val VOLUME_UP = 24
    const val VOLUME_DOWN = 25
    const val VOLUME_MUTE = 164
    const val MEDIA_PLAY_PAUSE = 85
    const val MEDIA_REWIND = 89
    const val MEDIA_FAST_FORWARD = 90
    const val CHANNEL_UP = 166
    const val CHANNEL_DOWN = 167
}

/** `SHORT` for a tap; `START_LONG` on press and `END_LONG` on release for press-and-hold. */
enum class KeyDirection { SHORT, START_LONG, END_LONG }
