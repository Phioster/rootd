package org.phioster.rootd.core

// The prompt's Back, the rows above it and how many command rows fit (owner's findings on 483ac1d, spec 7.13).

/** What the prompt looks like when Back comes (or the keyboard goes). */
data class PromptState(
    val focused: Boolean,
    val text: String,
    /** Rows above the field: hits, the hold panel, command rows or a line over them ([promptRowsShowing]). */
    val rowsShowing: Boolean,
    val naming: Boolean,
    val held: Boolean,
    /** False while something covers the prompt (drawer, settings, claude panel, menus): they handle Back. */
    val active: Boolean,
)

enum class PromptBack {
    /** Leave name mode and the hold panel (`[name] [tile]`); the query and its hits stay. */
    CLOSE_HELD,
    /** Empty the field, close the rows, drop the focus, hide the keyboard. */
    CLEAR,
    /** Not the prompt's: the home screen's Back as in 0.4.1 (a launcher never finishes). */
    PASS,
}

fun promptBack(s: PromptState): PromptBack = when {
    !s.active -> PromptBack.PASS
    s.naming || s.held -> PromptBack.CLOSE_HELD
    s.focused || s.text.isNotEmpty() || s.rowsShowing -> PromptBack.CLEAR
    else -> PromptBack.PASS
}

/**
 * The keyboard went from shown ([wasVisible]) to hidden ([nowVisible] false) while the owner was typing: the IME took
 * a Back (or he closed it himself), so the prompt is left as by [PromptBack.CLEAR]. Never when RootD is not resumed
 * or its window lost the focus (a permission question, the pin window, the shade, going to the background), in name
 * mode or with the hold panel open (Back closes those on its own), when the field had already lost the focus (RootD
 * hid the keyboard itself), or while something covers the prompt.
 */
fun keyboardHideLeaves(s: PromptState, wasVisible: Boolean, nowVisible: Boolean, resumed: Boolean, windowFocused: Boolean): Boolean =
    wasVisible && !nowVisible && resumed && windowFocused && s.active && s.focused && !s.naming && !s.held

/** Whether the command panel draws any row (a `loading contacts` or `allow contacts` row counts). */
fun CommandPanel.hasRows(): Boolean = when (this) {
    is CommandPanel.Commands -> input.hits.isNotEmpty()
    is CommandPanel.Calls -> hits.isNotEmpty()
    CommandPanel.AllowContacts, is CommandPanel.LoadingContacts -> true
}

/** The one notion of "rows show above the prompt": plain hits / the hold panel ([hitRows]), command rows, or a line. */
fun promptRowsShowing(hitRows: Int, panel: CommandPanel?, lineShown: Boolean): Boolean =
    hitRows > 0 || (panel != null && (panel.hasRows() || lineShown))

/** How many command rows of [rowPx] fit in [availablePx] (unknown: [max]); at least one, at most [max]. */
fun commandRowsThatFit(availablePx: Float, rowPx: Float, max: Int): Int {
    if (rowPx <= 0f || availablePx.isNaN() || availablePx.isInfinite()) return max
    return (availablePx / rowPx).toInt().coerceIn(1, max)
}
