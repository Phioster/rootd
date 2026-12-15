package org.phioster.rootd.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NewsSwipeTest {
    private fun starts(
        enabled: Boolean = true,
        page: Int = 0,
        fraction: Float = 0f,
        dx: Float = 20f,
        edit: Boolean = false,
        overlay: Boolean = false,
        shown: Float = 0f,
    ) = newsDragStarts(enabled, page, fraction, dx, edit, overlay, shown)

    @Test fun rightwardPullOnPageOneAtRestOpens() {
        assertTrue(starts())
    }

    @Test fun pageOffNeverStarts() {
        assertFalse(starts(enabled = false))
        assertFalse(starts(enabled = false, shown = 1f, dx = -20f))
    }

    @Test fun onlyFromPageOne() {
        assertFalse(starts(page = 1))
        assertFalse(starts(page = 3))
    }

    @Test fun onlyWithThePagerAtRest() {
        assertFalse(starts(fraction = 0.2f))
        assertFalse(starts(fraction = -0.01f))
    }

    @Test fun onlyRightwards() {
        assertFalse(starts(dx = -20f))
        assertFalse(starts(dx = 0f))
    }

    @Test fun neverInTheEditMode() {
        assertFalse(starts(edit = true))
        assertFalse(starts(edit = true, shown = 1f, dx = -20f))
    }

    @Test fun neverWithAnOverlayOpen() {
        assertFalse(starts(overlay = true))
        assertFalse(starts(overlay = true, shown = 1f, dx = -20f))
    }

    @Test fun leftwardDragOnTheOpenLayerBelongsToIt() {
        assertTrue(starts(shown = 1f, dx = -20f))
        assertTrue(starts(shown = 0.4f, dx = -20f))
    }

    @Test fun theOpenLayerIgnoresTheRestOfTheHomeRules() {
        // Open: page and pager position do not matter any more (the pager is pushed aside).
        assertTrue(starts(shown = 1f, dx = -20f, page = 2, fraction = 0.3f))
        // Fully open, a pull further right does nothing.
        assertFalse(starts(shown = 1f, dx = 20f))
        // Half way (settling), the finger may catch it in either direction.
        assertTrue(starts(shown = 0.5f, dx = 20f))
    }

    // settleNews(shown, start, …) without the timing (width 0): from closed (0) or open (1); 12 % is enough (owner decision 2026-12-15).
    @Test fun settleOpensPastTwelvePercent() {
        assertTrue(settleNews(0.6f, 0f, 0f, 100f, wasOpen = false, widthPx = 0f, elapsedMs = 0L))
        assertFalse(settleNews(0.4f, 1f, 0f, 100f, wasOpen = true, widthPx = 0f, elapsedMs = 0L))
        assertTrue(settleNews(0.3f, 0f, 0f, 100f, wasOpen = false, widthPx = 0f, elapsedMs = 0L))   // was: closed (under half)
    }

    @Test fun settleFollowsAFling() {
        assertTrue(settleNews(0.1f, 0f, 150f, 100f, wasOpen = false, widthPx = 0f, elapsedMs = 0L))
        assertFalse(settleNews(0.9f, 1f, -150f, 100f, wasOpen = true, widthPx = 0f, elapsedMs = 0L))
    }

    @Test fun slowReleaseUnderAQuarterKeepsItsWay() {
        assertTrue(settleNews(0.9f, 1f, -50f, 100f, wasOpen = true, widthPx = 0f, elapsedMs = 0L))
        assertFalse(settleNews(0.1f, 0f, 50f, 100f, wasOpen = false, widthPx = 0f, elapsedMs = 0L))
        assertEquals(true, settleNews(0.5f, 0.5f, 0f, 100f, wasOpen = true, widthPx = 0f, elapsedMs = 0L))
        assertEquals(false, settleNews(0.5f, 0.5f, 0f, 100f, wasOpen = false, widthPx = 0f, elapsedMs = 0L))
    }

    private fun owner(
        axis: DragAxis,
        dx: Float = 20f,
        enabled: Boolean = true,
        page: Int = 0,
        fraction: Float = 0f,
        edit: Boolean = false,
        newsBlocked: Boolean = false,
        pagingBlocked: Boolean = false,
        shown: Float = 0f,
    ) = homeDragOwner(axis, dx, enabled, page, fraction, edit, newsBlocked, pagingBlocked, shown)

    @Test fun closedLayerKeepsTheOldOwners() {
        // Exactly 0.3.0: sideways is the pager's unless an overlay blocks it; up/down is the home screen's.
        assertEquals(HomeDragOwner.PAGER, owner(DragAxis.Horizontal, dx = -20f))
        assertEquals(HomeDragOwner.PAGER, owner(DragAxis.Horizontal, page = 2))
        assertEquals(HomeDragOwner.PAGER, owner(DragAxis.Horizontal, enabled = false))
        assertEquals(HomeDragOwner.PAGER, owner(DragAxis.Horizontal, edit = true))
        assertEquals(HomeDragOwner.NONE, owner(DragAxis.Horizontal, dx = -20f, pagingBlocked = true))
        assertEquals(HomeDragOwner.HOME_VERTICAL, owner(DragAxis.Vertical))
        assertEquals(HomeDragOwner.HOME_VERTICAL, owner(DragAxis.Vertical, edit = true, newsBlocked = true, pagingBlocked = true))
    }

    @Test fun rightwardPullOnPageOneIsTheNewsLayers() {
        assertEquals(HomeDragOwner.NEWS, owner(DragAxis.Horizontal))
        // The home menu is open: no news, and the pager keeps 0.3.0's answer (the menu is not a paging block).
        assertEquals(HomeDragOwner.PAGER, owner(DragAxis.Horizontal, newsBlocked = true))
        assertEquals(HomeDragOwner.NONE, owner(DragAxis.Horizontal, newsBlocked = true, pagingBlocked = true))
    }

    @Test fun shownLayerOwnsSidewaysAndLeavesUpDownToTheList() {
        assertEquals(HomeDragOwner.NEWS, owner(DragAxis.Horizontal, dx = -20f, shown = 1f))
        // Fully open, a rightward stroke is left to the list (a slanted scroll keeps working), not swallowed.
        assertEquals(HomeDragOwner.LIST, owner(DragAxis.Horizontal, dx = 20f, shown = 1f))
        assertEquals(HomeDragOwner.NONE, owner(DragAxis.Horizontal, dx = -20f, shown = 1f, newsBlocked = true))
        assertEquals(HomeDragOwner.LIST, owner(DragAxis.Vertical, shown = 1f))
        assertEquals(HomeDragOwner.LIST, owner(DragAxis.Vertical, shown = 0.1f))
    }

    @Test fun aRightwardStrokeOnTheOpenLayerGoesToTheListOnlyWhenNothingElseHoldsIt() {
        // Half open, the finger catches the layer as before.
        assertEquals(HomeDragOwner.NEWS, owner(DragAxis.Horizontal, dx = 20f, shown = 0.5f))
        // An overlay over the open page (settings, claude panel): nobody's, as before.
        assertEquals(HomeDragOwner.NONE, owner(DragAxis.Horizontal, dx = 20f, shown = 1f, newsBlocked = true))
        // The page switched off while open (it snaps closed): nobody's.
        assertEquals(HomeDragOwner.NONE, owner(DragAxis.Horizontal, dx = 20f, shown = 1f, enabled = false))
    }

    @Test fun thePagerPositionDecidesOnlyTheClosedPull() {
        // Between pages: a rightward drag turns the pages, exactly as in 0.3.0.
        assertEquals(HomeDragOwner.PAGER, owner(DragAxis.Horizontal, fraction = 0.2f))
        assertEquals(HomeDragOwner.PAGER, owner(DragAxis.Horizontal, fraction = -0.01f))
        assertEquals(HomeDragOwner.NONE, owner(DragAxis.Horizontal, fraction = 0.2f, pagingBlocked = true))
        // Open: the pager's position no longer matters.
        assertEquals(HomeDragOwner.NEWS, owner(DragAxis.Horizontal, dx = -20f, fraction = 0.3f, page = 2, shown = 1f))
        assertEquals(HomeDragOwner.LIST, owner(DragAxis.Vertical, fraction = 0.3f, shown = 1f))
    }

    @Test fun theClosedLayerNeverAnswersList() {
        // Every closed combination keeps 0.3.0's owners: LIST appears only while the layer shows.
        for (axis in DragAxis.values()) for (dx in listOf(-20f, 20f)) for (enabled in listOf(true, false))
            for (page in listOf(0, 1)) for (fraction in listOf(0f, 0.3f)) for (edit in listOf(true, false))
                for (nb in listOf(true, false)) for (pb in listOf(true, false)) {
                    val o = owner(axis, dx, enabled, page, fraction, edit, nb, pb, shown = 0f)
                    assertTrue("$axis $dx $enabled $page $fraction $edit $nb $pb -> $o", o != HomeDragOwner.LIST)
                }
    }

    @Test fun aStopAfterAnOpenedArticleKeepsThePageUntilTheNextResume() {
        val a = ArticleLeave()
        assertFalse(a.keepOnStop())
        a.opened()
        // However long the browser takes to come up or the owner reads: the stop keeps the page.
        assertTrue(a.keepOnStop())
        assertTrue(a.keepOnStop())
        a.resumed()
        assertFalse(a.keepOnStop())
    }

    @Test fun regainingFocusWithoutAStopForgetsTheArticle() {
        // Split screen, a pop-up browser, a dismissed chooser: RootD never stopped and is in front again.
        val a = ArticleLeave()
        a.opened()
        a.focusGained()
        assertFalse(a.keepOnStop())
        a.opened()
        a.focusGained()
        a.opened()
        assertTrue(a.keepOnStop())
    }

    // --- a tap on the news page counts only while the finger stays within the touch slop ---

    @Test fun aStillFingerIsATap() {
        val t = TapSlop(8f)
        assertTrue(t.isTap)
        assertTrue(t.move(3f, -4f))
        assertTrue(t.move(-5.6f, 5.6f)) // 7.92 px from the down
        assertTrue(t.isTap)
    }

    @Test fun movingPastTheSlopEndsTheTapForGood() {
        val t = TapSlop(8f)
        assertFalse(t.move(9f, 0f)) // a short sideways flick
        assertFalse(t.isTap)
        assertFalse(t.move(0f, 0f)) // coming back does not make it a tap again
        assertFalse(t.isTap)
        val slanted = TapSlop(8f)
        assertFalse(slanted.move(6f, 6f)) // 8.49 px, diagonal
    }

    @Test fun theUpPositionCountsToo() {
        val t = TapSlop(8f)
        assertTrue(t.move(2f, 2f))
        assertFalse(t.up(12f, 0f, heldMs = 50L, longPressMs = 400L)) // the last move came only with the up
        assertTrue(TapSlop(8f).up(3f, 3f, heldMs = 50L, longPressMs = 400L))
    }

    @Test fun aHoldPastTheLongPressTimeoutIsNoTap() {
        assertTrue(TapSlop(8f).up(0f, 0f, heldMs = 399L, longPressMs = 400L))
        assertFalse(TapSlop(8f).up(0f, 0f, heldMs = 400L, longPressMs = 400L))
        assertFalse(TapSlop(8f).up(0f, 0f, heldMs = 1_000L, longPressMs = 400L))
    }

    @Test fun aSecondFingerEndsTheTap() {
        val t = TapSlop(8f)
        t.secondFinger()
        assertFalse(t.isTap)
        assertFalse(t.up(0f, 0f, heldMs = 50L, longPressMs = 400L))
    }

    @Test fun onlyTheListOwnerIsDeclined() {
        assertFalse(homeDragClaimed(HomeDragOwner.LIST))
        for (o in listOf(HomeDragOwner.NEWS, HomeDragOwner.PAGER, HomeDragOwner.HOME_VERTICAL, HomeDragOwner.NONE)) {
            assertTrue(homeDragClaimed(o))
        }
    }
}
