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
