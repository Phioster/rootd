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
 * Where the news layer settles once released: open on a rightward fling faster than [flingThreshold], closed on
 * a leftward one, otherwise the nearer end; exactly half way keeps [wasOpen]. True = open.
 */
fun settleNews(shown: Float, velocityX: Float, flingThreshold: Float, wasOpen: Boolean): Boolean = when {
    velocityX > flingThreshold -> true
    velocityX < -flingThreshold -> false
    shown > 0.5f -> true
    shown < 0.5f -> false
    else -> wasOpen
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
 * the detector does nothing else: sideways is the layer's or nobody's, up/down is the list's.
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
        newsShown > 0f || pagingBlocked -> HomeDragOwner.NONE
        else -> HomeDragOwner.PAGER
    }
}

/** Whether the home detector takes (consumes) the gesture; only the list's is left alone. */
fun homeDragClaimed(owner: HomeDragOwner): Boolean = owner != HomeDragOwner.LIST
