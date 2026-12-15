package org.phioster.rootd.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

// Final whole-branch review: pure items M4 and M9.
class FinalReviewTest {
    // ---- M4: two numbers of one contact never make two identical rows ----

    @Test fun aContactWithSeveralNumbersShowsTheirLastDigits() {
        val c = Contact("Mama", listOf(PhoneNumber("+49 231 1234567", "mobile"), PhoneNumber("0231 99-88", "mobile")))
        val rows = callHits("mama", listOf(c))
        assertEquals(listOf("mobile …4567", "mobile …9988"), rows.map { it.tag })
        assertNotEquals(rows[0].tag, rows[1].tag)
        // The plain search shows one row per contact; it says which number it opens.
        val plain = promptHits("mama", emptyList(), emptySet(), emptyList(), emptyList(), listOf(c), 4).filterIsInstance<CallHit>()
        assertEquals(listOf("call …4567"), plain.map { it.tag })
    }

    @Test fun aContactWithOneNumberKeepsTheShortTag() {
        val c = Contact("Max", listOf(PhoneNumber("0170 555", "home")))
        assertEquals("home", callHits("max", listOf(c)).single().tag)
        assertEquals("call", promptHits("max", emptyList(), emptySet(), emptyList(), emptyList(), listOf(c), 4).filterIsInstance<CallHit>().single().tag)
    }

    @Test fun aShortNumberShowsWhatItHas() {
        val c = Contact("Box", listOf(PhoneNumber("12", "work"), PhoneNumber("*100#", "other")))
        assertEquals(listOf("work …12", "other …100"), callHits("box", listOf(c)).map { it.tag })
    }

    // ---- M9: `host:8080/x` without a scheme is an address (spec 7.17) ----

    @Test fun aDotlessHostWithAPortIsAnAddress() {
        assertEquals(LinkCheck.Ok("http://serverhandy:8080"), checkLink("serverhandy:8080"))
        assertEquals(LinkCheck.Ok("http://serverhandy:8080/x"), checkLink("serverhandy:8080/x"))
        assertEquals(LinkCheck.Ok("http://nas:1"), checkLink("nas:1"))
        assertEquals(LinkCheck.Ok("http://nas:65535/"), checkLink("nas:65535/"))
    }

    @Test fun realSchemesWithANumberStaySchemes() {
        for (l in listOf("tel:123", "tel:110", "sms:5", "smsto:5", "mms:5", "geo:1,2", "geo:52", "fax:12", "sip:12", "callto:12", "mailto:a@b.de", "tel:49231"))
            assertEquals(l, LinkCheck.Ok(l), checkLink(l))
    }

    @Test fun notAPortStaysAsBefore() {
        // Out of range or followed by something else: read as a scheme, as before.
        assertEquals(LinkCheck.Ok("serverhandy:0"), checkLink("serverhandy:0"))
        assertEquals(LinkCheck.Ok("serverhandy:65536"), checkLink("serverhandy:65536"))
        assertEquals(LinkCheck.Ok("myapp:12x"), checkLink("myapp:12x"))
        // Dotted hosts keep their rule (query and fragment allowed).
        assertEquals(LinkCheck.Ok("http://nas.local:8080?x=1"), checkLink("nas.local:8080?x=1"))
    }

    // ---- I3: a pin request RootD cannot check against the system (not the home app) says the not-home line ----

    @Test fun pinWhileNotHomeSaysTheHomeLine() {
        assertEquals("set rootd as home app first", pinLine(PinOutcome.NOT_HOME, "x"))
        assertEquals(openLine(OpenResult.NOT_HOME, "x"), pinLine(PinOutcome.NOT_HOME, "x"))
    }
}
