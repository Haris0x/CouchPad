package com.projectp.tvremote.ui.remote

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.indication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.PointerInputScope
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.projectp.tvremote.protocol.remote.KeyDirection
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch

/** Sends a TV key; implemented by the screen (haptics + "Not connected" hint). */
typealias KeyHandler = (keyCode: Int, direction: KeyDirection) -> Unit

/**
 * Press detection for remote keys. For each touch, [start] picks the [KeyPress] for the
 * down position (null ignores the touch). The press runs from finger-down (so repeats start
 * immediately) until finger-up; releasing outside the bounds counts as cancelled. All moves
 * are consumed, so a held key is never turned into a scroll. [onPressChange] receives the
 * down position, then null when the press ends.
 */
internal suspend fun PointerInputScope.detectKeyPresses(
    start: (Offset) -> KeyPress?,
    onPressChange: (Offset?) -> Unit,
) = coroutineScope {
    val scope = this
    awaitEachGesture {
        val down = awaitFirstDown()
        val press = start(down.position) ?: return@awaitEachGesture
        down.consume()
        onPressChange(down.position)
        val holder = scope.launch(start = CoroutineStart.UNDISPATCHED) { press.whileHeld() }
        var releasedInside = false
        try {
            while (true) {
                val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                change.consume()
                if (!change.pressed) {
                    val p = change.position
                    releasedInside = p.x >= 0 && p.y >= 0 && p.x <= size.width && p.y <= size.height
                    break
                }
            }
        } finally {
            holder.cancel()
            onPressChange(null)
            press.release(cancelled = !releasedInside)
        }
    }
}

/**
 * A round remote button that sends [keyCode] with [behavior] semantics. Pressed feedback is a
 * ripple driven straight from the pointer, so it appears on touch-down.
 */
@Composable
fun KeyButton(
    icon: ImageVector,
    contentDescription: String,
    keyCode: Int,
    onKey: KeyHandler,
    modifier: Modifier = Modifier,
    behavior: PressBehavior = PressBehavior.TAP,
    size: Dp = 64.dp,
    shape: Shape = CircleShape,
    containerColor: Color = MaterialTheme.colorScheme.secondaryContainer,
    contentColor: Color = MaterialTheme.colorScheme.onSecondaryContainer,
    iconSize: Dp = 28.dp,
) {
    PressSurface(
        contentDescription = contentDescription,
        onKey = { direction -> onKey(keyCode, direction) },
        modifier = modifier.size(size),
        behavior = behavior,
        shape = shape,
        containerColor = containerColor,
        contentColor = contentColor,
    ) {
        Icon(icon, contentDescription = null, modifier = Modifier.size(iconSize))
    }
}

/** Surface with key-press gestures, a touch-down ripple and button semantics; [content] is centred. */
@Composable
fun PressSurface(
    contentDescription: String,
    onKey: (KeyDirection) -> Unit,
    modifier: Modifier = Modifier,
    behavior: PressBehavior = PressBehavior.TAP,
    shape: Shape = CircleShape,
    containerColor: Color = MaterialTheme.colorScheme.secondaryContainer,
    contentColor: Color = MaterialTheme.colorScheme.onSecondaryContainer,
    content: @Composable () -> Unit,
) {
    val latestOnKey by rememberUpdatedState(onKey)
    val interactions = remember { MutableInteractionSource() }
    Surface(shape = shape, color = containerColor, contentColor = contentColor, modifier = modifier) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .fillMaxSize()
                .indication(interactions, ripple())
                .pointerInput(behavior) {
                    var current: PressInteraction.Press? = null
                    detectKeyPresses(
                        start = { KeyPress(behavior) { latestOnKey(it) } },
                        onPressChange = { position ->
                            current?.let { interactions.tryEmit(PressInteraction.Release(it)) }
                            current = position?.let { PressInteraction.Press(it) }
                            current?.let { interactions.tryEmit(it) }
                        },
                    )
                }
                .semantics {
                    this.contentDescription = contentDescription
                    role = Role.Button
                    onClick { latestOnKey(KeyDirection.SHORT); true }
                },
        ) {
            content()
        }
    }
}
