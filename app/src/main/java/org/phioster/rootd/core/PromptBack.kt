package org.phioster.rootd.core

// The prompt's Back, the rows above it and how many command rows fit (owner's findings on 483ac1d, spec 7.13).

/**
 * What the prompt looks like when Back comes. Owner's decision 2026-12-15: two gestures. With the keyboard up the
 * first Back is the keyboard's own (it only hides; text, focus and rows stay); the next one reaches [promptBack].
 */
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

/**
 * Room for the command list (px): from the field's top up to the status tiles' bottom ([ceilingPx]) or the status
 * bar, less what stands above the rows in the same column ([aboveRowsPx]: the `widgets paused` line, the home-app
 * card and their gaps) and the list's own gaps and padding ([gapsPx]). NaN while the field is not measured.
 */
fun listRoom(fieldTopPx: Float, ceilingPx: Float, statusBarPx: Float, aboveRowsPx: Float, gapsPx: Float): Float =
    fieldTopPx - maxOf(ceilingPx, statusBarPx) - aboveRowsPx - gapsPx
