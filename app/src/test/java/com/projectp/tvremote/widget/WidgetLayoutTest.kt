package com.projectp.tvremote.widget

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class WidgetLayoutTest {

    @Test
    fun headerAboveButtonsWhenTallEnough() {
        assertEquals(WidgetMode.HEADER, WidgetLayout.modeFor(widthDp = 250f, heightDp = 68f))
        assertEquals(WidgetMode.HEADER, WidgetLayout.modeFor(widthDp = 250f, heightDp = 110f))
        assertEquals(WidgetMode.HEADER, WidgetLayout.modeFor(widthDp = 400f, heightDp = 73f))
    }

    @Test
    fun shortAndWideShowsInlineNameLabel() {
        assertEquals(WidgetMode.INLINE_LABEL, WidgetLayout.modeFor(widthDp = 304f, heightDp = 67.9f))
        assertEquals(WidgetMode.INLINE_LABEL, WidgetLayout.modeFor(widthDp = 400f, heightDp = 48f))
        assertEquals(WidgetMode.INLINE_LABEL, WidgetLayout.modeFor(widthDp = 320f, heightDp = 56f))
    }

    @Test
    fun shortAndNarrowShowsCompactRow() {
        assertEquals(WidgetMode.COMPACT, WidgetLayout.modeFor(widthDp = 303.9f, heightDp = 60f))
        assertEquals(WidgetMode.COMPACT, WidgetLayout.modeFor(widthDp = 250f, heightDp = 48f))
    }

    @Test
    fun compactRowIsOpenAppTargetPlusFiveKeys() {
        assertEquals(5, QuickKeys.widgetButtons.size)
        assertEquals(6, WidgetLayout.COMPACT_TARGETS)
    }

    @Test
    fun compactTargetsShareWidthAfterSidePadding() {
        assertEquals(40f, WidgetLayout.compactTargetWidthDp(248f), 0.001f)
        assertEquals(50f, WidgetLayout.compactTargetWidthDp(308f), 0.001f)
    }

    @Test
    fun declaredMinimumSizeGivesCompactTargetsAtLeast40By48() {
        // MIN_WIDTH_DP / MIN_HEIGHT_DP mirror minWidth/minResizeWidth and minHeight/minResizeHeight in
        // remote_widget_info.xml; the two are kept in sync manually.
        assertEquals(WidgetMode.COMPACT, WidgetLayout.modeFor(WidgetLayout.MIN_WIDTH_DP, WidgetLayout.MIN_HEIGHT_DP))
        assertTrue(WidgetLayout.compactTargetWidthDp(WidgetLayout.MIN_WIDTH_DP) >= 40f)
        assertTrue(WidgetLayout.BUTTON_DP <= WidgetLayout.MIN_HEIGHT_DP) // compact row has no vertical padding
    }
}
