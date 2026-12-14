package com.projectp.tvremote.ui.remote

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.Icon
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
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.projectp.tvremote.R
import com.projectp.tvremote.protocol.remote.KeyCodes
import com.projectp.tvremote.protocol.remote.KeyDirection

/** Radius of the OK disc as a fraction of the pad's radius. */
private const val CENTRE_FRACTION = 0.38f

private val DPadZone.keyCode: Int
    get() = when (this) {
        DPadZone.UP -> KeyCodes.DPAD_UP
        DPadZone.DOWN -> KeyCodes.DPAD_DOWN
        DPadZone.LEFT -> KeyCodes.DPAD_LEFT
        DPadZone.RIGHT -> KeyCodes.DPAD_RIGHT
        DPadZone.CENTER -> KeyCodes.DPAD_CENTER
    }

/** Directions repeat while held; OK supports long press. */
private val DPadZone.behavior: PressBehavior
    get() = if (this == DPadZone.CENTER) PressBehavior.LONG_PRESS else PressBehavior.REPEAT

/** Start angle (degrees, clockwise from 3 o'clock) of each direction's 90° wedge. */
private val DPadZone.startAngle: Float
    get() = when (this) {
        DPadZone.RIGHT -> -45f
        DPadZone.DOWN -> 45f
        DPadZone.LEFT -> 135f
        DPadZone.UP -> 225f
        DPadZone.CENTER -> 0f
    }

/**
 * Circular D-pad: four direction wedges around a centre OK disc. Directions repeat `SHORT`
 * while held; OK sends `SHORT` on a tap and `START_LONG`/`END_LONG` when held.
 */
@Composable
fun DPad(onKey: KeyHandler, modifier: Modifier = Modifier, size: Dp = 272.dp) {
    val latestOnKey by rememberUpdatedState(onKey)
    var pressed by remember { mutableStateOf<DPadZone?>(null) }
    val colors = MaterialTheme.colorScheme
    val ring = colors.surfaceContainerHighest
    val wedgePressed = colors.secondaryContainer
    val centre = colors.primaryContainer
    val centrePressed = colors.primary
    val outline = colors.outlineVariant

    Box(
        modifier = modifier
            .size(size)
            .clip(CircleShape)
            .drawBehind {
                val r = this.size.minDimension / 2f
                drawCircle(ring, radius = r)
                pressed?.takeIf { it != DPadZone.CENTER }?.let { zone ->
                    drawArc(wedgePressed, startAngle = zone.startAngle, sweepAngle = 90f, useCenter = true)
                }
                drawCircle(outline, radius = r * CENTRE_FRACTION + 2.dp.toPx())
                drawCircle(if (pressed == DPadZone.CENTER) centrePressed else centre, radius = r * CENTRE_FRACTION)
            }
            .pointerInput(Unit) {
                var zone: DPadZone? = null
                detectKeyPresses(
                    start = { position ->
                        zone = dpadZoneAt(position.x, position.y, this.size.width.toFloat(), CENTRE_FRACTION)
                        zone?.let { z -> KeyPress(z.behavior) { latestOnKey(z.keyCode, it) } }
                    },
                    onPressChange = { position -> pressed = if (position == null) null else zone },
                )
            },
    ) {
        ArrowIcon(R.string.dpad_up, 0f, Alignment.TopCenter, DPadZone.UP) { latestOnKey(it, KeyDirection.SHORT) }
        ArrowIcon(R.string.dpad_right, 90f, Alignment.CenterEnd, DPadZone.RIGHT) { latestOnKey(it, KeyDirection.SHORT) }
        ArrowIcon(R.string.dpad_down, 180f, Alignment.BottomCenter, DPadZone.DOWN) { latestOnKey(it, KeyDirection.SHORT) }
        ArrowIcon(R.string.dpad_left, 270f, Alignment.CenterStart, DPadZone.LEFT) { latestOnKey(it, KeyDirection.SHORT) }

        val okLabel = stringResource(R.string.dpad_ok)
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .align(Alignment.Center)
                .size(size * CENTRE_FRACTION * 2)
                .semantics {
                    contentDescription = okLabel
                    role = Role.Button
                    onClick { latestOnKey(KeyCodes.DPAD_CENTER, KeyDirection.SHORT); true }
                },
        ) {
            Text(
                text = okLabel,
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.SemiBold,
                color = if (pressed == DPadZone.CENTER) colors.onPrimary else colors.onPrimaryContainer,
            )
        }
    }
}

/** Arrow glyph for one direction; also the accessibility target for that direction (touch is handled by the pad). */
@Composable
private fun BoxScope.ArrowIcon(
    labelRes: Int,
    rotation: Float,
    alignment: Alignment,
    zone: DPadZone,
    onAccessibilityClick: (Int) -> Unit,
) {
    val label = stringResource(labelRes)
    Icon(
        imageVector = Icons.Filled.KeyboardArrowUp,
        contentDescription = null,
        tint = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier
            .align(alignment)
            .padding(20.dp)
            .size(36.dp)
            .rotate(rotation)
            .semantics {
                contentDescription = label
                role = Role.Button
                onClick { onAccessibilityClick(zone.keyCode); true }
            },
    )
}
