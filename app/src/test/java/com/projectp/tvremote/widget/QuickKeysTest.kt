package com.projectp.tvremote.widget

import com.projectp.tvremote.protocol.remote.KeyCodes
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class QuickKeysTest {

    @Test
    fun widgetButtonsArePowerVolumeDownVolumeUpPlayPauseHomeInOrder() {
        assertEquals(
            listOf(KeyCodes.POWER, KeyCodes.VOLUME_DOWN, KeyCodes.VOLUME_UP, KeyCodes.MEDIA_PLAY_PAUSE, KeyCodes.HOME),
            QuickKeys.widgetButtons.map { it.keyCode },
        )
    }

    @Test
    fun everyWidgetButtonHasDistinctIconAndLabel() {
        val buttons = QuickKeys.widgetButtons
        assertEquals(buttons.size, buttons.map { it.iconRes }.toSet().size)
        assertEquals(buttons.size, buttons.map { it.labelRes }.toSet().size)
    }

    @Test
    fun parseAcceptsOnlyQuickKeyActionWithAllowedKey() {
        for (code in QuickKeys.allowed) assertEquals(code, QuickKeys.parse(QuickKeys.ACTION, code))
        assertNull(QuickKeys.parse("other.action", KeyCodes.POWER))
        assertNull(QuickKeys.parse(null, KeyCodes.POWER))
        assertNull(QuickKeys.parse(QuickKeys.ACTION, -1)) // extra missing
        assertNull(QuickKeys.parse(QuickKeys.ACTION, KeyCodes.DPAD_CENTER)) // not a quick key
    }

    @Test
    fun tilePlayPauseIsAllowed() {
        assertTrue(KeyCodes.MEDIA_PLAY_PAUSE in QuickKeys.allowed)
    }

    @Test
    fun dataUrisAreDistinctPerKey() {
        val codes = QuickKeys.allowed
        assertEquals(codes.size, codes.map { QuickKeys.dataUri(it) }.toSet().size)
    }
}
