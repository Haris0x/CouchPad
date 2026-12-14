package com.projectp.tvremote.ui.remote

import com.projectp.tvremote.protocol.remote.KeyCodes
import org.junit.Assert.assertEquals
import org.junit.Test

class TouchpadStepperTest {

    private val stepper = TouchpadStepper(stepPx = 100f)

    @Test
    fun belowThresholdEmitsNothing() {
        assertEquals(emptyList<Int>(), stepper.onDrag(60f, 10f))
        assertEquals(emptyList<Int>(), stepper.onDrag(39f, 0f))
    }

    @Test
    fun accumulatesAcrossEventsUntilThreshold() {
        stepper.onDrag(60f, 0f)
        assertEquals(listOf(KeyCodes.DPAD_RIGHT), stepper.onDrag(45f, 0f))
    }

    @Test
    fun dominantAxisDecidesDirection() {
        assertEquals(listOf(KeyCodes.DPAD_DOWN), stepper.onDrag(40f, 110f))
        stepper.reset()
        assertEquals(listOf(KeyCodes.DPAD_LEFT), stepper.onDrag(-120f, 50f))
        stepper.reset()
        assertEquals(listOf(KeyCodes.DPAD_UP), stepper.onDrag(0f, -100f))
    }

    @Test
    fun longMoveEmitsOneStepPerThreshold() {
        assertEquals(List(3) { KeyCodes.DPAD_RIGHT }, stepper.onDrag(350f, 0f))
        // Remainder of 50 carries over.
        assertEquals(listOf(KeyCodes.DPAD_RIGHT), stepper.onDrag(50f, 0f))
    }

    @Test
    fun crossAxisDriftIsDroppedAfterAStep() {
        stepper.onDrag(100f, 90f) // right; the 90 of vertical drift is discarded
        assertEquals(emptyList<Int>(), stepper.onDrag(0f, 20f))
    }

    @Test
    fun reversingDirectionCancelsProgress() {
        stepper.onDrag(80f, 0f)
        assertEquals(emptyList<Int>(), stepper.onDrag(-80f, 0f))
        assertEquals(listOf(KeyCodes.DPAD_LEFT), stepper.onDrag(-100f, 0f))
    }

    @Test
    fun resetClearsProgress() {
        stepper.onDrag(90f, 0f)
        stepper.reset()
        assertEquals(emptyList<Int>(), stepper.onDrag(20f, 0f))
    }
}
