package com.projectp.tvremote.ui.remote

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class DPadGeometryTest {

    // 200 px pad: centre (100,100), radius 100, OK button radius 35.
    private fun zone(x: Float, y: Float) = dpadZoneAt(x, y, sizePx = 200f, centreFraction = 0.35f)

    @Test
    fun centreIsOk() {
        assertEquals(DPadZone.CENTER, zone(100f, 100f))
        assertEquals(DPadZone.CENTER, zone(120f, 120f))
    }

    @Test
    fun ringIsSplitIntoFourQuadrantsByDiagonals() {
        assertEquals(DPadZone.UP, zone(100f, 10f))
        assertEquals(DPadZone.DOWN, zone(100f, 190f))
        assertEquals(DPadZone.LEFT, zone(10f, 100f))
        assertEquals(DPadZone.RIGHT, zone(190f, 100f))
        assertEquals(DPadZone.UP, zone(130f, 20f)) // up and slightly right
        assertEquals(DPadZone.RIGHT, zone(180f, 70f)) // right and slightly up
    }

    @Test
    fun outsideTheCircleIsNothing() {
        assertNull(zone(5f, 5f))
        assertNull(zone(195f, 195f))
        assertNull(zone(-1f, 100f))
    }
}
