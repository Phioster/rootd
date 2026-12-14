package org.phioster.rootd.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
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

    @Test fun aResultOfAnotherFlowIsIgnoredEvenWithoutAnId() {
        assertEquals(WidgetResult.Ignore, widgetResult(true, null, 7, invalid, sameFlow = false))
        assertEquals(WidgetResult.Ignore, widgetResult(false, null, 7, invalid, sameFlow = false))
        assertEquals(WidgetResult.Ignore, widgetResult(true, 7, 7, invalid, sameFlow = false))
    }

    @Test fun configureRequestCodesNameTheirFlow() {
        for (flow in listOf(0, 1, 5, 255)) assertEquals(flow, configureFlowOf(configureRequestCode(flow)))
        // Wraps around, always within 16 bits and never the codes of other requests.
        assertEquals(configureRequestCode(1), configureRequestCode(257))
        assertTrue((0..1000).all { configureRequestCode(it) in CONFIGURE_REQUEST_BASE until 0x10000 })
        assertNull(configureFlowOf(1))
        assertNull(configureFlowOf(2))
        assertNull(configureFlowOf(0x10000))
    }

    @Test fun aFlowIsTheSameOnlyWithTheSameNumber() {
        assertTrue(sameConfigureFlow(configureRequestCode(3), 3))
        assertFalse(sameConfigureFlow(configureRequestCode(3), 4))
        assertFalse(sameConfigureFlow(configureRequestCode(3), 3 + 256 + 1))
    }
}
