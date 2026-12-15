package org.phioster.rootd.core

import kotlin.coroutines.Continuation
import kotlin.coroutines.EmptyCoroutineContext
import kotlin.coroutines.startCoroutine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class NewsImageFixRound3Test {
    private val t0 = 100L * 24 * 3_600_000L
    private val source = NewsSource("s", "S", "tech", "https://s.example/feed")
    private val ownUrl = "https://s.example/own.jpg"
    private val logoUrl = "https://s.example/logo.png"
    private val iconUrl = "https://s.example/apple-touch-icon.png"
    private val logo = SourceLogo(feedLogo = logoUrl)
    private val item = NewsItem("s", "S", "tech", "t", "https://s.example/a", t0, ownUrl)

    // --- the one rule

    @Test fun keepForTheProcessOnlyAfterDefiniteEndsTable() {
        val P = CandidateEnd.PICTURE
        val D = CandidateEnd.DEFINITE
        val I = CandidateEnd.INCONCLUSIVE
        val table = listOf(
            listOf(P) to true,
            listOf(D, P) to true,
            listOf(D, D, P) to true,
            listOf(D, D, D) to true, // text after definite answers only
            emptyList<CandidateEnd>() to true, // no candidate at all: a text row for good
            listOf(I, P) to false, // own picture timed out, the logo loaded
            listOf(D, I, P) to false,
            listOf(I) to false,
            listOf(D, I) to false, // text after an inconclusive one
            listOf(I, I, I) to false, // all skipped by transient misses
        )
        for ((ends, keep) in table) assertEquals(ends.toString(), keep, keepRowForProcess(ends))
    }

    @Test fun firstPictureSkipsMissesAndNamesTheInconclusiveOnes() {
        val c = pictureCandidates(item, source, logo, t0)
        assertEquals(listOf(ownUrl to PictureKind.OWN, logoUrl to PictureKind.FEED_LOGO, iconUrl to PictureKind.SITE_ICON), c)
        val f = firstPicture(c) { u, _ -> if (u == ownUrl) MissState.INCONCLUSIVE else MissState.NONE }
        assertEquals(logoUrl to PictureKind.FEED_LOGO, f.pick)
        assertEquals(listOf(ownUrl to PictureKind.OWN), f.inconclusive)
        val none = firstPicture(c) { _, _ -> MissState.INCONCLUSIVE }
        assertNull(none.pick)
        assertFalse(none.keep)
        val gone = firstPicture(c) { _, _ -> MissState.DEFINITE }
        assertNull(gone.pick)
        assertTrue(gone.keep)
        assertTrue(firstPicture(emptyList()) { _, _ -> MissState.NONE }.keep)
    }

    @Test fun missesTellDefiniteFromInconclusive() {
        val m = PictureMisses()
        m.record("a", PictureKind.OWN, t0, permanent = false, definite = true) // 404
        m.record("b", PictureKind.OWN, t0, permanent = false) // timeout
        m.record("c", PictureKind.OWN, t0, permanent = true) // not a picture
        assertEquals(MissState.DEFINITE, m.state("a", PictureKind.OWN, t0 + 1))
        assertEquals(MissState.INCONCLUSIVE, m.state("b", PictureKind.OWN, t0 + 1))
        assertEquals(MissState.DEFINITE, m.state("c", PictureKind.OWN, t0 + 1))
        assertEquals(MissState.NONE, m.state("a", PictureKind.OWN, t0 + PICTURE_RETRY_MS))
        m.clearTransient()
        assertEquals(MissState.NONE, m.state("b", PictureKind.OWN, t0 + 1))
        assertEquals(MissState.DEFINITE, m.state("a", PictureKind.OWN, t0 + 1))
        assertEquals(MissState.DEFINITE, m.state("c", PictureKind.OWN, t0 + 1))
    }

    // --- the chain itself, with a fake loader

    /** Records misses as the loader does; [script] says what each address gives now (default: offline). */
    private class FakeLoader(var nowMs: Long) {
        val misses = PictureMisses()
        var script: Map<String, PictureTry> = emptyMap()
        val asked = ArrayList<String>()

        fun miss(url: String, kind: PictureKind) = misses.state(url, kind, nowMs)

        suspend fun fetch(url: String, kind: PictureKind): PictureTry {
            asked += url
            val r = script[url] ?: PictureTry.UNAVAILABLE
            when (r) {
                PictureTry.OK -> misses.forget(url, kind)
                PictureTry.GONE -> misses.record(url, kind, nowMs, permanent = false, definite = true)
                PictureTry.UNAVAILABLE -> misses.record(url, kind, nowMs, permanent = false)
                PictureTry.DISK -> Unit
            }
            return r
        }
    }

    private fun <T> runNow(block: suspend () -> T): T {
        var out: Result<T>? = null
        block.startCoroutine(Continuation(EmptyCoroutineContext) { out = it })
        return out!!.getOrThrow()
    }

    /** One visit as the page runs it: the row's first pick, then its chain unless nothing is left. */
    private class Visit(val pick: Pair<String, PictureKind>?, val end: ChainEnd?, val keep: Boolean, val inconclusive: List<Pair<String, PictureKind>>)

    private fun visit(l: FakeLoader): Visit {
        val c = pictureCandidates(item, source, logo, l.nowMs)
        val first = firstPicture(c, l::miss)
        if (first.pick == null) return Visit(null, null, first.keep, first.inconclusive)
        val end = runNow { runPictureChain(c, l::miss, l::fetch) }
        return Visit(first.pick, end, end.keep, end.inconclusive)
    }

    /** What the page does to a row kept for one visit only when it is shown again. */
    private fun newVisit(l: FakeLoader, last: Visit) {
        if (!last.keep) for ((u, k) in last.inconclusive) l.misses.forget(u, k)
    }

    @Test fun offlineOpenThenBackWithin10MinutesWithNetworkShowsTheOwnPicture() {
        val l = FakeLoader(t0)
        val first = visit(l)
        assertNull(first.end!!.url)
        assertFalse(first.keep)
        l.nowMs = t0 + 3 * 60_000L
        l.script = mapOf(ownUrl to PictureTry.OK, logoUrl to PictureTry.OK)
        newVisit(l, first)
        val second = visit(l)
        assertEquals(ownUrl to PictureKind.OWN, second.pick)
        assertEquals(ownUrl, second.end!!.url)
        assertTrue(second.keep)
    }

    @Test fun ownPictureTimedOutOnceTheLogoFromDiskNextVisitTheOwnPicture() {
        val l = FakeLoader(t0)
        l.script = mapOf(ownUrl to PictureTry.UNAVAILABLE, logoUrl to PictureTry.OK)
        val first = visit(l)
        assertEquals(logoUrl, first.end!!.url)
        assertEquals(PictureKind.FEED_LOGO, first.end!!.kind)
        assertFalse(first.keep)
        l.nowMs = t0 + 60_000L
        l.script = mapOf(ownUrl to PictureTry.OK, logoUrl to PictureTry.OK)
        newVisit(l, first)
        val second = visit(l)
        assertEquals(ownUrl, second.end!!.url)
        assertTrue(second.keep)
    }

    @Test fun allCandidatesTransientlyBlockedTextForThisVisitRetriedNextVisit() {
        val l = FakeLoader(t0)
        // other rows of the same source failed on these a moment ago
        for ((u, k) in pictureCandidates(item, source, logo, t0)) l.misses.record(u, k, t0, permanent = false)
        val first = visit(l)
        assertNull(first.pick)
        assertFalse(first.keep)
        assertEquals(3, first.inconclusive.size)
        assertTrue(l.asked.isEmpty())
        l.script = mapOf(ownUrl to PictureTry.OK)
        newVisit(l, first)
        val second = visit(l)
        assertEquals(ownUrl, second.end!!.url)
        assertTrue(second.keep)
    }

    @Test fun ownPictureDefinitelyGoneTheLogoIsKeptForTheProcess() {
        val l = FakeLoader(t0)
        l.script = mapOf(ownUrl to PictureTry.GONE, logoUrl to PictureTry.OK)
        val first = visit(l)
        assertEquals(logoUrl, first.end!!.url)
        assertTrue(first.keep)
        assertEquals(listOf(ownUrl, logoUrl), l.asked)
    }

    @Test fun aDiskFailureEndsTheChainForThisVisit() {
        val l = FakeLoader(t0)
        l.script = mapOf(ownUrl to PictureTry.DISK, logoUrl to PictureTry.OK)
        val first = visit(l)
        assertNull(first.end!!.url)
        assertFalse(first.keep)
        assertEquals(listOf(ownUrl), l.asked)
    }

    @Test fun noCandidateAtAllIsATextRowForGood() {
        val bare = NewsItem("x", "X", "tech", "t", "https://x.example/a", t0, null)
        val c = pictureCandidates(bare, null, null, t0)
        assertTrue(c.isEmpty())
        assertTrue(firstPicture(c) { _, _ -> MissState.NONE }.keep)
        val end = runNow { runPictureChain(c, { _, _ -> MissState.NONE }) { _, _ -> PictureTry.OK } }
        assertNull(end.url)
        assertTrue(end.keep)
    }
}
