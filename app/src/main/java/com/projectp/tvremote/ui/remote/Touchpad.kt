package com.projectp.tvremote.ui.remote

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.projectp.tvremote.R
import com.projectp.tvremote.protocol.remote.KeyCodes
import com.projectp.tvremote.protocol.remote.KeyDirection

/** Drag distance for one D-pad step. */
private val STEP = 48.dp

/**
 * Swipe surface: one D-pad step per 48 dp dragged along the dominant axis ([onStep], which
 * should give a haptic tick); a tap sends OK through [onKey].
 */
@Composable
fun Touchpad(onKey: KeyHandler, onStep: (keyCode: Int) -> Unit, modifier: Modifier = Modifier) {
    val latestOnKey by rememberUpdatedState(onKey)
    val latestOnStep by rememberUpdatedState(onStep)
    var pressed by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(32.dp)
    val surface = MaterialTheme.colorScheme.surfaceContainerHighest
    val pressedColor = MaterialTheme.colorScheme.secondaryContainer
    val description = stringResource(R.string.touchpad)
    val actions = listOf(
        R.string.dpad_up to KeyCodes.DPAD_UP,
        R.string.dpad_down to KeyCodes.DPAD_DOWN,
        R.string.dpad_left to KeyCodes.DPAD_LEFT,
        R.string.dpad_right to KeyCodes.DPAD_RIGHT,
    ).map { (label, key) -> stringResource(label) to key }

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .clip(shape)
            .background(surface)
            .drawBehind { if (pressed) drawRect(pressedColor) }
            .pointerInput(Unit) {
                detectTapGestures(
                    onPress = {
                        pressed = true
                        tryAwaitRelease()
                        pressed = false
                    },
                    onTap = { latestOnKey(KeyCodes.DPAD_CENTER, KeyDirection.SHORT) },
                )
            }
            .pointerInput(Unit) {
                val stepper = TouchpadStepper(STEP.toPx())
                detectDragGestures(onDragStart = { stepper.reset() }) { change, amount ->
                    change.consume()
                    stepper.onDrag(amount.x, amount.y).forEach { latestOnStep(it) }
                }
            }
            .semantics {
                contentDescription = description
                role = Role.Button
                onClick { latestOnKey(KeyCodes.DPAD_CENTER, KeyDirection.SHORT); true }
                customActions = actions.map { (label, key) ->
                    CustomAccessibilityAction(label) { latestOnStep(key); true }
                }
            },
    ) {
        Text(
            text = stringResource(R.string.touchpad_hint),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(16.dp),
        )
    }
}
