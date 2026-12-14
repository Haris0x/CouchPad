package com.projectp.tvremote.widget

/** How the widget arranges the TV name (or an open-app target) and the five key buttons at a given size. */
enum class WidgetMode {
    /** TV name on its own line above a full-width row of buttons. */
    HEADER,

    /** Single row: a compact TV-name label at the start, then the buttons. */
    INLINE_LABEL,

    /**
     * Too narrow for a label: one row of [WidgetLayout.COMPACT_TARGETS] equal-width, 48 dp-tall targets,
     * a leading "open app" button then the five keys. Targets may be as narrow as ~40 dp here.
     */
    COMPACT,
}

/** Pure size rules for [RemoteWidget], kept free of Android types so they can be unit tested. */
object WidgetLayout {
    /** Touch target of each key button, in both directions. */
    const val BUTTON_DP = 48f

    /** Horizontal padding on each side of the widget content. */
    const val H_PADDING_DP = 4f

    /** Vertical padding above and below the content in the [WidgetMode.HEADER] layout. */
    const val HEADER_V_PADDING_DP = 2f

    /** Height reserved for the 12 sp TV-name line in the [WidgetMode.HEADER] layout. */
    const val HEADER_LINE_DP = 16f

    /** Narrowest the inline TV-name label may be (a few characters, then an ellipsis). */
    const val LABEL_MIN_WIDTH_DP = 56f

    /** Mirrors minWidth/minResizeWidth in remote_widget_info.xml (kept in sync manually). */
    const val MIN_WIDTH_DP = 250f

    /** Mirrors minHeight/minResizeHeight in remote_widget_info.xml (kept in sync manually). */
    const val MIN_HEIGHT_DP = 48f

    /** Tap targets in the [WidgetMode.COMPACT] row: open-app plus the five keys. */
    const val COMPACT_TARGETS = 6

    const val HEADER_MIN_HEIGHT_DP = 2 * HEADER_V_PADDING_DP + HEADER_LINE_DP + BUTTON_DP

    const val INLINE_MIN_WIDTH_DP = 2 * H_PADDING_DP + LABEL_MIN_WIDTH_DP + 5 * BUTTON_DP

    fun modeFor(widthDp: Float, heightDp: Float): WidgetMode = when {
        heightDp >= HEADER_MIN_HEIGHT_DP -> WidgetMode.HEADER
        widthDp >= INLINE_MIN_WIDTH_DP -> WidgetMode.INLINE_LABEL
        else -> WidgetMode.COMPACT
    }

    /** Width of each of the [COMPACT_TARGETS] equal-weight targets in the [WidgetMode.COMPACT] row. */
    fun compactTargetWidthDp(widthDp: Float): Float = (widthDp - 2 * H_PADDING_DP) / COMPACT_TARGETS
}
