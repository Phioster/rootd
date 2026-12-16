package org.phioster.rootd.core

/**
 * The size in dp a widget spanning [span] cells is shown at: the span less the inset on both sides. 0 for a
 * span below 1 or before the cells are known; never negative.
 */
fun spanDp(span: Int, cellDp: Float, insetDp: Float): Float =
    if (span < 1 || cellDp <= 0f) 0f else (span * cellDp - 2 * insetDp).coerceAtLeast(0f)

/** The widget ids a layout uses; a `tap to restore` placeholder (negative id) has no widget behind it. */
fun widgetIds(layout: HomeLayout): Set<Int> =
    layout.items.filterIsInstance<WidgetItem>().filter { it.widgetId >= 0 }.mapTo(HashSet()) { it.widgetId }

/** The ids to give back after [removed] left the layout: their widget ids that [now] no longer uses, each once. */
fun releasedWidgetIds(removed: List<GridItem>, now: HomeLayout): List<Int> {
    val used = widgetIds(now)
    return removed.filterIsInstance<WidgetItem>().map { it.widgetId }.filter { it >= 0 && it !in used }.distinct()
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

/**
 * How a touch that starts on a widget is shared with the home screen's drag detector. Each gesture is known
 * by the time of its down (ms, the same clock on both sides). The widget's frame gets its down first and
 * marks it ([widgetDown]); the home detector, at the down it follows, takes the mark ([takeDown]): only the
 * same down counts, so a second finger on a widget (a down the home detector never takes) marks nothing that
 * a later gesture could pick up. The frame may enter the edit mode ([mayLongPress]) or hand a drag over
 * ([release], [isReleased]) only for the gesture the home detector follows. Main thread only.
 */
class WidgetTouchGate {
    private var marked: Long? = null
    private var current: Long? = null
    private var released: Long? = null

    fun widgetDown(at: Long) {
        marked = at
    }

    /** Whether the home detector's gesture that went down at [at] began on a widget; clears the mark. */
    fun takeDown(at: Long): Boolean {
        val onWidget = marked == at
        marked = null
        current = if (onWidget) at else null
        released = null
        return onWidget
    }

    fun mayLongPress(at: Long): Boolean = current == at

    /** The widget let go of the gesture that went down at [at]: the home detector may take it. */
    fun release(at: Long) {
        if (current == at) released = at
    }

    fun isReleased(at: Long): Boolean = released == at
}

/** What a bind or configure result does to the add flow under way. */
enum class WidgetResult { Accept, Ignore, Fail }

/**
 * The decision for a result ([ok] = RESULT_OK) carrying [resultId] (null: no data or no extra) for the flow
 * of [pendingId]. A result of another flow ([sameFlow] false: a configure screen started by a flow that was
 * abandoned since, see [sameConfigureFlow]) is ignored, with or without an id. So is an id that is present,
 * valid ([invalidId] is the service's "none") and another than the flow's, whatever the result. Otherwise a
 * missing or invalid id means the flow's own: OK accepts, anything else fails.
 */
fun widgetResult(ok: Boolean, resultId: Int?, pendingId: Int, invalidId: Int, sameFlow: Boolean = true): WidgetResult = when {
    !sameFlow -> WidgetResult.Ignore
    resultId != null && resultId != invalidId && resultId != pendingId -> WidgetResult.Ignore
    ok -> WidgetResult.Accept
    else -> WidgetResult.Fail
}

/** The first request code of the configure screens; codes below it belong to other requests. */
const val CONFIGURE_REQUEST_BASE = 0x100
private const val CONFIGURE_FLOWS = 0x100

/**
 * The request code a configure screen is started with by the add flow numbered [flow] (counted on, wrapping
 * around after 256): the result names the flow that started it. Within 16 bits, as Android's legacy
 * activity results need.
 */
fun configureRequestCode(flow: Int): Int = CONFIGURE_REQUEST_BASE + Math.floorMod(flow, CONFIGURE_FLOWS)

/** The flow number in a configure screen's [requestCode]; null when it is no configure request. */
fun configureFlowOf(requestCode: Int): Int? =
    (requestCode - CONFIGURE_REQUEST_BASE).takeIf { requestCode >= CONFIGURE_REQUEST_BASE && it < CONFIGURE_FLOWS }

/** Whether a configure result with [requestCode] comes from the screen the flow numbered [flow] started. */
fun sameConfigureFlow(requestCode: Int, flow: Int): Boolean =
    configureFlowOf(requestCode) == Math.floorMod(flow, CONFIGURE_FLOWS)
