package org.phioster.rootd.core

/**
 * The size in dp a widget spanning [span] cells is shown at: the span less the inset on both sides. 0 for a
 * span below 1 or before the cells are known; never negative.
 */
fun spanDp(span: Int, cellDp: Float, insetDp: Float): Float =
    if (span < 1 || cellDp <= 0f) 0f else (span * cellDp - 2 * insetDp).coerceAtLeast(0f)

/** The widget ids a layout uses. */
fun widgetIds(layout: HomeLayout): Set<Int> =
    layout.items.filterIsInstance<WidgetItem>().mapTo(HashSet()) { it.widgetId }

/** The ids to give back after [removed] left the layout: their widget ids that [now] no longer uses, each once. */
fun releasedWidgetIds(removed: List<GridItem>, now: HomeLayout): List<Int> {
    val used = widgetIds(now)
    return removed.filterIsInstance<WidgetItem>().map { it.widgetId }.filter { it !in used }.distinct()
}

/** The ids the widget host holds that neither the layout ([keep]) nor an add flow under way ([pending]) uses. */
fun orphanWidgetIds(hostIds: List<Int>, keep: Set<Int>, pending: Set<Int>): List<Int> =
    hostIds.filter { it !in keep && it !in pending }.distinct()

/** What a drag that started on a widget does next; see [widgetDragStep]. */
enum class WidgetDrag { Wait, Grace, ChildOwns, Release }

/**
 * One move of a finger that went down on a widget, [distance] from where it went down. Within the touch
 * [slop] nothing is decided (a long press may still come). Past it, a child that claimed the gesture (a list
 * scrolling) keeps it. Otherwise the decision waits up to twice the slop, so that a child claiming only one
 * axis (a list: only vertical moves past the slop) has seen enough of a diagonal move; then the child gets
 * one more move to claim it ([WidgetDrag.Grace], [graced] from then on), and after that the home screen's
 * gestures take it over ([WidgetDrag.Release]).
 */
fun widgetDragStep(distance: Float, slop: Float, childClaimed: Boolean, graced: Boolean): WidgetDrag = when {
    distance <= slop -> WidgetDrag.Wait
    childClaimed -> WidgetDrag.ChildOwns
    distance <= 2 * slop -> WidgetDrag.Wait
    !graced -> WidgetDrag.Grace
    else -> WidgetDrag.Release
}
