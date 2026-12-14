package com.projectp.tvremote.ui.remote

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.VolumeDown
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.FastForward
import androidx.compose.material.icons.filled.FastRewind
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Keyboard
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.projectp.tvremote.R
import com.projectp.tvremote.data.ControlMode
import com.projectp.tvremote.protocol.remote.KeyCodes

/** Width of the volume and channel pills. */
private val PILL_WIDTH = 60.dp

/** D-pad or touchpad, per [mode]. */
@Composable
fun NavigationPad(mode: ControlMode, onKey: KeyHandler, onStep: (Int) -> Unit, size: Dp, modifier: Modifier = Modifier) {
    when (mode) {
        ControlMode.DPAD -> DPad(onKey = onKey, size = size, modifier = modifier)
        ControlMode.TOUCHPAD -> Touchpad(
            onKey = onKey,
            onStep = onStep,
            modifier = modifier
                .fillMaxWidth()
                .height(size),
        )
    }
}

/** Back (long-press aware), Home (long-press aware) and the keyboard opener. */
@Composable
fun NavigationRow(onKey: KeyHandler, onOpenKeyboard: () -> Unit, modifier: Modifier = Modifier) {
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceEvenly,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        KeyButton(
            Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.back), KeyCodes.BACK, onKey,
            behavior = PressBehavior.LONG_PRESS,
        )
        KeyButton(
            Icons.Filled.Home, stringResource(R.string.home), KeyCodes.HOME, onKey,
            behavior = PressBehavior.LONG_PRESS,
        )
        FilledTonalIconButton(onClick = onOpenKeyboard, modifier = Modifier.size(64.dp)) {
            Icon(Icons.Filled.Keyboard, contentDescription = stringResource(R.string.keyboard), modifier = Modifier.size(28.dp))
        }
    }
}

/**
 * Volume pill (+ / mute / −), media keys, channel pill (+ / −) in one row. When the row is too
 * narrow for that (e.g. the side column in landscape), the media keys move above the pills.
 */
@Composable
fun VolumeMediaChannelRow(onKey: KeyHandler, modifier: Modifier = Modifier) {
    BoxWithConstraints(modifier.fillMaxWidth()) {
        if (maxWidth >= ONE_ROW_MIN_WIDTH) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                VolumePill(onKey)
                MediaKeys(onKey)
                ChannelPill(onKey)
            }
        } else {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(16.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                MediaKeys(onKey)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    VolumePill(onKey)
                    ChannelPill(onKey)
                }
            }
        }
    }
}

/** Size of each media key (rewind, play/pause, fast-forward). */
private val MEDIA_KEY_SIZE = 56.dp
private val MEDIA_KEY_GAP = 4.dp

/** Two pills, three media keys and at least 8 dp on each side of the media keys. */
private val ONE_ROW_MIN_WIDTH = PILL_WIDTH * 2 + MEDIA_KEY_SIZE * 3 + MEDIA_KEY_GAP * 2 + 16.dp

@Composable
private fun VolumePill(onKey: KeyHandler) {
    Pill {
        PillKey(Icons.AutoMirrored.Filled.VolumeUp, R.string.volume_up, KeyCodes.VOLUME_UP, onKey, PressBehavior.REPEAT)
        PillKey(Icons.AutoMirrored.Filled.VolumeOff, R.string.mute, KeyCodes.VOLUME_MUTE, onKey, PressBehavior.TAP)
        PillKey(Icons.AutoMirrored.Filled.VolumeDown, R.string.volume_down, KeyCodes.VOLUME_DOWN, onKey, PressBehavior.REPEAT)
    }
}

@Composable
private fun ChannelPill(onKey: KeyHandler) {
    Pill {
        PillKey(Icons.Filled.Add, R.string.channel_up, KeyCodes.CHANNEL_UP, onKey, PressBehavior.TAP)
        Text(
            stringResource(R.string.channel_short),
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(vertical = 2.dp),
        )
        PillKey(Icons.Filled.Remove, R.string.channel_down, KeyCodes.CHANNEL_DOWN, onKey, PressBehavior.TAP)
    }
}

/** Rewind and fast-forward in a quieter colour around the play/pause key; all 56 dp. */
@Composable
private fun MediaKeys(onKey: KeyHandler) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(MEDIA_KEY_GAP),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val quiet = MaterialTheme.colorScheme.surfaceContainerHigh
        val onQuiet = MaterialTheme.colorScheme.onSurfaceVariant
        KeyButton(
            Icons.Filled.FastRewind, stringResource(R.string.rewind), KeyCodes.MEDIA_REWIND, onKey,
            size = MEDIA_KEY_SIZE, iconSize = 26.dp, containerColor = quiet, contentColor = onQuiet,
        )
        PressSurface(
            contentDescription = stringResource(R.string.play_pause),
            onKey = { onKey(KeyCodes.MEDIA_PLAY_PAUSE, it) },
            modifier = Modifier.size(MEDIA_KEY_SIZE),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Filled.PlayArrow, contentDescription = null, modifier = Modifier.size(22.dp))
                Icon(Icons.Filled.Pause, contentDescription = null, modifier = Modifier.size(20.dp))
            }
        }
        KeyButton(
            Icons.Filled.FastForward, stringResource(R.string.fast_forward), KeyCodes.MEDIA_FAST_FORWARD, onKey,
            size = MEDIA_KEY_SIZE, iconSize = 26.dp, containerColor = quiet, contentColor = onQuiet,
        )
    }
}

@Composable
private fun Pill(content: @Composable () -> Unit) {
    Surface(
        shape = RoundedCornerShape(PILL_WIDTH / 2),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = Modifier.width(PILL_WIDTH),
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            content()
        }
    }
}

@Composable
private fun PillKey(
    icon: ImageVector,
    labelRes: Int,
    keyCode: Int,
    onKey: KeyHandler,
    behavior: PressBehavior,
) {
    KeyButton(
        icon = icon,
        contentDescription = stringResource(labelRes),
        keyCode = keyCode,
        onKey = onKey,
        behavior = behavior,
        size = PILL_WIDTH,
        shape = CircleShape,
        containerColor = Color.Transparent,
        contentColor = MaterialTheme.colorScheme.onSurface,
    )
}
