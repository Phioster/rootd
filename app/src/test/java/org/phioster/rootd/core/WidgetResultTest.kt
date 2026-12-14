package org.phioster.rootd.core

import org.junit.Assert.assertEquals
import org.junit.Test

class WidgetResultTest {
    private val invalid = 0

    @Test fun okWithTheFlowsIdIsAccepted() {
        assertEquals(WidgetResult.Accept, widgetResult(true, 7, 7, invalid))
    }

    @Test fun okWithoutAnIdCountsAsTheFlowsId() {
        assertEquals(WidgetResult.Accept, widgetResult(true, null, 7, invalid))
        assertEquals(WidgetResult.Accept, widgetResult(true, invalid, 7, invalid))
    }

    @Test fun notOkFailsTheFlow() {
        assertEquals(WidgetResult.Fail, widgetResult(false, 7, 7, invalid))
        assertEquals(WidgetResult.Fail, widgetResult(false, null, 7, invalid))
        assertEquals(WidgetResult.Fail, widgetResult(false, invalid, 7, invalid))
    }

    @Test fun anotherIdIsIgnoredWhateverTheResult() {
        assertEquals(WidgetResult.Ignore, widgetResult(true, 8, 7, invalid))
        assertEquals(WidgetResult.Ignore, widgetResult(false, 8, 7, invalid))
    }
}
