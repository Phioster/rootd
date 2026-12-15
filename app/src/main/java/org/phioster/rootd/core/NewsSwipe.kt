package org.phioster.rootd.core

/**
 * Whether a horizontal home-screen drag belongs to the news layer (spec 7.15), decided once when the axis is
 * fixed and never handed over mid-gesture. [dx] is the move past the slop (positive = rightwards), [newsShown]
 * the layer's position (0 closed … 1 open).
 *
 * Closed, the layer takes only a rightward pull from page 1 ([page] 0) at rest ([pageFraction] 0), outside the
 * edit mode and with no overlay open; everything else stays the pager's, exactly as before. Shown at all, a
 * leftward drag is the layer's (it closes it), and so is a rightward one while it is not fully open (a finger
 * catching it mid-settle). With the page off ([enabled] false) the layer never takes a drag.
 */
fun newsDragStarts(
    enabled: Boolean,
    page: Int,
    pageFraction: Float,
    dx: Float,
    editActive: Boolean,
    overlayOpen: Boolean,
    newsShown: Float,
): Boolean {
    if (!enabled || editActive || overlayOpen) return false
    if (newsShown > 0f) return dx < 0f || newsShown < 1f
    return page == 0 && pageFraction == 0f && dx > 0f
}

/**
 * Where the news layer settles once released (true = open). The drag began at [startShown] [elapsedMs] ago on a
 * layer [widthPx] wide. Faster than [flingThreshold] rightwards it opens, leftwards it closes; slower,
 * [swipeGoes] on the net travel opens or closes; otherwise it keeps where it was going ([wasOpen]), so a drag
 * back towards the start stays. The same rules as [settlePage].
 */
fun settleNews(
    shown: Float, startShown: Float, velocityX: Float, flingThreshold: Float, wasOpen: Boolean,
    widthPx: Float, elapsedMs: Long,
    /** Where the layer stood after the first applied move ([elapsedMs] counts from it); default: no lump. */
    flickFrom: Float = startShown,
): Boolean {
    val travel = shown - startShown
    val flick = shown - flickFrom
    return when {
        velocityX > flingThreshold -> true
        velocityX < -flingThreshold -> false
        swipeGoes(travel, widthPx, elapsedMs, flingThreshold, flick) -> true
        swipeGoes(-travel, widthPx, elapsedMs, flingThreshold, -flick) -> false
        else -> wasOpen
    }
}

/**
 * Who a home-screen drag belongs to, decided once when its axis is fixed:
 * [NEWS] the news layer moves; [PAGER] the pages turn; [HOME_VERTICAL] the drawer swipe up / notification
 * pull (which decide the rest themselves, as in 0.3.0); [NONE] the home detector keeps the gesture and does
 * nothing with it; [LIST] the home detector declines it without consuming anything, so the news list scrolls.
 */
enum class HomeDragOwner { NEWS, PAGER, HOME_VERTICAL, NONE, LIST }

/**
 * The one rule for the home drag detector. With the layer closed ([newsShown] 0) every answer is 0.3.0's
 * (sideways [HomeDragOwner.PAGER] unless [pagingBlocked], up/down [HomeDragOwner.HOME_VERTICAL]) except the
 * rightward pull from page 1 at rest that [newsDragStarts] gives to the layer. While the layer shows at all,
 * the detector does nothing else: sideways is the layer's, or (a rightward stroke on the fully open layer) the
 * list's, else nobody's; up/down is the list's.
 * [newsBlocked] is every overlay that keeps the news pull away (the home menu included); [pagingBlocked] is
 * the set that stopped a page swipe in 0.3.0.
 */
fun homeDragOwner(
    axis: DragAxis,
    dx: Float,
    newsEnabled: Boolean,
    page: Int,
    pageFraction: Float,
    editActive: Boolean,
    newsBlocked: Boolean,
    pagingBlocked: Boolean,
    newsShown: Float,
): HomeDragOwner = when (axis) {
    DragAxis.Vertical -> if (newsShown > 0f) HomeDragOwner.LIST else HomeDragOwner.HOME_VERTICAL
    DragAxis.Horizontal -> when {
        newsDragStarts(newsEnabled, page, pageFraction, dx, editActive, newsBlocked, newsShown) -> HomeDragOwner.NEWS
        // Only while fully open (never with the layer closed): a slanted scroll that leans right stays the list's.
        newsShown >= 1f && dx > 0f && newsEnabled && !editActive && !newsBlocked -> HomeDragOwner.LIST
        newsShown > 0f || pagingBlocked -> HomeDragOwner.NONE
        else -> HomeDragOwner.PAGER
    }
}

/** Whether the home detector takes (consumes) the gesture; only the list's is left alone. */
fun homeDragClaimed(owner: HomeDragOwner): Boolean = owner != HomeDragOwner.LIST

/**
 * Whether a stop of RootD keeps the news page open (so the browser's Back returns to the same list): only when
 * an article was [opened] from it since RootD was last in front. Being in front again clears it: the next
 * [resumed], or [focusGained] without a stop in between (split screen, a pop-up browser, a dismissed chooser),
 * so a later stop closes the page as usual. No timer: the browser may take as long as it likes.
 */
class ArticleLeave {
    private var open = false

    fun opened() { open = true }

    fun resumed() { open = false }

    fun focusGained() { open = false }

    fun keepOnStop(): Boolean = open
}

/**
 * Whether a press on the news page is still a tap: only while the finger has stayed within [slop] of where it
 * went down, as Android's views decide. [move] takes the whole offset since the down; once past the slop the
 * press is no tap for the rest of the gesture, even if the finger comes back. A hold past the long-press
 * timeout and a second finger end it as well ([up], [secondFinger]).
 */
class TapSlop(private val slop: Float) {
    var isTap = true
        private set

    fun move(dx: Float, dy: Float): Boolean {
        if (isTap && dx * dx + dy * dy > slop * slop) isTap = false
        return isTap
    }

    /**
     * The finger lifted at offset ([dx], [dy]) after [heldMs]: a tap only if that position is within the slop
     * too and the press was shorter than the long-press timeout [longPressMs] (a hold is never a tap).
     */
    fun up(dx: Float, dy: Float, heldMs: Long, longPressMs: Long): Boolean {
        move(dx, dy)
        if (heldMs >= longPressMs) isTap = false
        return isTap
    }

    /** A second finger went down: no tap for the rest of the gesture. */
    fun secondFinger() {
        isTap = false
    }
}
