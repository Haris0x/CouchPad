package com.projectp.tvremote.ui.remote

import com.projectp.tvremote.protocol.remote.KeyCodes
import com.projectp.tvremote.protocol.remote.KeyDirection
import kotlinx.coroutines.delay
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.sign

/**
 * Turns touchpad drag deltas into D-pad steps: one step per [stepPx] travelled along the
 * dominant axis. Drift on the other axis is discarded whenever a step is emitted.
 */
class TouchpadStepper(private val stepPx: Float) {
    private var ax = 0f
    private var ay = 0f

    /** Adds a drag delta; returns the D-pad key codes to send (possibly none). */
    fun onDrag(dx: Float, dy: Float): List<Int> {
        ax += dx
        ay += dy
        val horizontal = abs(ax) >= abs(ay)
        val travel = if (horizontal) ax else ay
        val steps = floor(abs(travel) / stepPx).toInt()
        if (steps == 0) return emptyList()
        val key = when {
            horizontal && travel > 0 -> KeyCodes.DPAD_RIGHT
            horizontal -> KeyCodes.DPAD_LEFT
            travel > 0 -> KeyCodes.DPAD_DOWN
            else -> KeyCodes.DPAD_UP
        }
        val remainder = travel - sign(travel) * steps * stepPx
        if (horizontal) {
            ax = remainder
            ay = 0f
        } else {
            ay = remainder
            ax = 0f
        }
        return List(steps) { key }
    }

    /** Call at the start of each drag. */
    fun reset() {
        ax = 0f
        ay = 0f
    }
}

enum class DPadZone { UP, DOWN, LEFT, RIGHT, CENTER }

/**
 * The D-pad zone under ([x], [y]) for a circular pad of diameter [sizePx]: the centre disc
 * (radius = [centreFraction] × pad radius) is OK; the ring is split into four quadrants by
 * the diagonals; outside the circle is null.
 */
fun dpadZoneAt(x: Float, y: Float, sizePx: Float, centreFraction: Float): DPadZone? {
    val r = sizePx / 2f
    val dx = x - r
    val dy = y - r
    val distance = hypot(dx, dy)
    return when {
        distance > r -> null
        distance <= r * centreFraction -> DPadZone.CENTER
        abs(dx) > abs(dy) -> if (dx > 0) DPadZone.RIGHT else DPadZone.LEFT
        else -> if (dy > 0) DPadZone.DOWN else DPadZone.UP
    }
}

/** Hold time after which OK / Back / Home switch from a tap to a long press. */
const val LONG_PRESS_MS = 500L

/** Delay before a held direction starts repeating, and the repeat interval. */
const val REPEAT_DELAY_MS = 400L
const val REPEAT_INTERVAL_MS = 120L

enum class PressBehavior {
    /** One `SHORT` on release. */
    TAP,

    /** `SHORT` on press, then repeated while held. */
    REPEAT,

    /** `SHORT` on a quick release; `START_LONG` … `END_LONG` when held. */
    LONG_PRESS,
}

/**
 * Key events for one press of a remote button. Run [whileHeld] in a coroutine from finger-down,
 * cancel it on finger-up, then call [release] (with `cancelled` = true if the gesture was taken
 * by something else, e.g. a scroll).
 */
class KeyPress(private val behavior: PressBehavior, private val send: (KeyDirection) -> Unit) {
    private var longStarted = false

    suspend fun whileHeld() {
        when (behavior) {
            PressBehavior.TAP -> Unit
            PressBehavior.REPEAT -> {
                send(KeyDirection.SHORT)
                delay(REPEAT_DELAY_MS)
                while (true) {
                    send(KeyDirection.SHORT)
                    delay(REPEAT_INTERVAL_MS)
                }
            }
            PressBehavior.LONG_PRESS -> {
                delay(LONG_PRESS_MS)
                longStarted = true
                send(KeyDirection.START_LONG)
            }
        }
    }

    fun release(cancelled: Boolean) {
        when (behavior) {
            PressBehavior.TAP -> if (!cancelled) send(KeyDirection.SHORT)
            PressBehavior.REPEAT -> Unit
            PressBehavior.LONG_PRESS -> when {
                longStarted -> send(KeyDirection.END_LONG)
                !cancelled -> send(KeyDirection.SHORT)
            }
        }
    }
}

/** What to send to the TV when the phone-side keyboard text changes from [old] to [new]. */
sealed interface KeyboardEdit {
    data object None : KeyboardEdit

    /** Replace the TV field's text with [text]. */
    data class ReplaceText(val text: String) : KeyboardEdit

    /** The protocol cannot send empty text, so clearing the field deletes [count] characters with key presses. */
    data class DeleteKeys(val count: Int) : KeyboardEdit
}

fun keyboardEdit(old: String, new: String): KeyboardEdit = when {
    old == new -> KeyboardEdit.None
    new.isNotEmpty() -> KeyboardEdit.ReplaceText(new)
    else -> KeyboardEdit.DeleteKeys(old.length)
}
