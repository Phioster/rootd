package org.phioster.rootd.core

import kotlin.coroutines.Continuation
import kotlin.coroutines.EmptyCoroutineContext
import kotlin.coroutines.startCoroutine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Fix round 4: visits. The walks drive [PictureVisits] exactly as `NewsPictures` does (`shown`, `newVisit`, `load`). */
class NewsImageFixRound4Test {
    private val t0 = 100L * 24 * 3_600_000L
    private val source = NewsSource("s", "S", "tech", "https://s.example/feed")
    private val ownUrl = "https://s.example/own.jpg"
    private val logoUrl = "https://s.example/logo.png"
    private val iconUrl = "https://s.example/apple-touch-icon.png"
    private val logo = SourceLogo(feedLogo = logoUrl)
    private val withOwn = NewsItem("s", "S", "tech", "t", "https://s.example/a", t0, ownUrl)
    private val bare = NewsItem("s", "S", "tech", "u", "https://s.example/b", t0, null)
    private val own = PictureChoice(ownUrl, PictureKind.OWN)
    private val feedLogo = PictureChoice(logoUrl, PictureKind.FEED_LOGO)
    private val siteIcon = PictureChoice(iconUrl, PictureKind.SITE_ICON)
    private val text = PictureChoice(null, null)

    private fun <T> runNow(block: suspend () -> T): T {
        var out: Result<T>? = null
        block.startCoroutine(Continuation(EmptyCoroutineContext) { out = it })
        return out!!.getOrThrow()
    }

    /**
     * The process: the visits with their misses, and a loader that answers as `NewsImages.fetch` does (memory or
     * disk first, then a remembered miss through [blockedTry], then the network as [script] says; default offline).
     */
    private inner class Process(var nowMs: Long = t0, maxRows: Int = 2_000) {
        val visits = PictureVisits(maxRows = maxRows, now = { nowMs })
        var script: Map<String, PictureTry> = emptyMap()
        val cached = HashSet<String>()
        val asked = ArrayList<String>()
        /** Runs once inside the next fetch of that address, before it looks at the misses (another row was faster). */
        var meanwhile: Map<String, () -> Unit> = emptyMap()

        suspend fun fetch(url: String, kind: PictureKind): PictureTry {
            if (url in cached) return PictureTry.OK
            meanwhile[url]?.let {
                meanwhile = meanwhile - url
                it()
            }
            blockedTry(visits.misses.state(url, kind, nowMs))?.let { return it }
            asked += url
            val r = script[url] ?: PictureTry.UNAVAILABLE
            when (r) {
                PictureTry.OK -> {
                    cached += url
                    visits.misses.forget(url, kind)
                }
                PictureTry.GONE -> visits.misses.record(url, kind, nowMs, permanent = false, definite = true)
                PictureTry.UNAVAILABLE -> visits.misses.record(url, kind, nowMs, permanent = false)
                PictureTry.DISK -> Unit
            }
            return r
        }

        fun online() {
            script = mapOf(ownUrl to PictureTry.OK, logoUrl to PictureTry.OK, iconUrl to PictureTry.OK)
        }
    }

    /**
     * The page object (`NewsPictures` with its rows): what each row shows, built with `shown` and changed only by
     * what `load` returns. A new [Page] is the layer closed and opened again.
     */
    private inner class Page(val p: Process, val items: List<NewsItem>) {
        val shows = HashMap<Int, PictureChoice>()
        val formChanges = HashMap<Int, Int>()

        private fun candidates(i: Int) = pictureCandidates(items[i], source, logo, p.nowMs)
        fun form(i: Int): NewsRowKind = pictureRowKind(i, row(i).kind)
        fun row(i: Int): PictureChoice = shows.getOrPut(i) { p.visits.shown("k$i", items[i].image, candidates(i)) }

        fun work(i: Int) {
            val before = form(i)
            shows[i] = runNow { p.visits.load("k$i", items[i].image, candidates(i), p::fetch) }
            if (form(i) != before) formChanges[i] = changes(i) + 1
        }

        fun changes(i: Int) = formChanges[i] ?: 0

        /** The page becomes shown (opened, back from an article or another app) or is pulled: rows built, visit, loads. */
        fun visit(): Page {
            for (i in items.indices) row(i)
            p.visits.newVisit()
            formChanges.clear()
            for (i in items.indices) work(i)
            return this
        }
    }

    // --- the walks

    private fun offlineOpen(p: Process): Page {
        val page = Page(p, listOf(withOwn))
        assertEquals(own, page.row(0)) // never seen: the placeholder in the first candidate's form
        page.visit()
        assertEquals(text, page.row(0))
        assertEquals(1, page.changes(0))
        return page
    }

    @Test fun offlineOpenNetworkBackCloseAndReopenWithin10MinutesShowsTheOwnPictureWithOneFormChange() {
        val p = Process()
        offlineOpen(p)
        p.nowMs = t0 + 3 * 60_000L
        p.online()
        val again = Page(p, listOf(withOwn)) // the page object was thrown away
        assertEquals(text, again.row(0)) // drawn as last time, no placeholder
        again.visit()
        assertEquals(own, again.row(0))
        assertEquals(NewsRowKind.HERO, again.form(0))
        assertEquals(1, again.changes(0))
        // final now: no later visit asks anything
        val asked = p.asked.size
        again.visit()
        Page(p, listOf(withOwn)).visit()
        assertEquals(asked, p.asked.size)
    }

    @Test fun offlineOpenNetworkBackThenAPullShowsTheOwnPictureWithOneFormChange() {
        val p = Process()
        val page = offlineOpen(p)
        p.nowMs = t0 + 60_000L
        p.online()
        page.visit() // the pull
        assertEquals(own, page.row(0))
        assertEquals(1, page.changes(0))
    }

    @Test fun offlineOpenNetworkBackThenTheReturnFromAnArticleShowsTheOwnPictureWithOneFormChange() {
        val p = Process()
        val page = offlineOpen(p)
        p.nowMs = t0 + 5 * 60_000L
        p.online()
        page.visit() // shown again
        assertEquals(own, page.row(0))
        assertEquals(1, page.changes(0))
    }

    @Test fun reopenWhileStillOfflineChangesNothingVisible() {
        val p = Process()
        p.cached += logoUrl // on disk from an earlier day
        val first = Page(p, listOf(withOwn)).visit()
        assertEquals(feedLogo, first.row(0))
        assertEquals(NewsRowKind.THUMB, first.form(0))
        p.nowMs = t0 + 2 * 60_000L
        val again = Page(p, listOf(withOwn))
        assertEquals(feedLogo, again.row(0))
        assertEquals(NewsRowKind.THUMB, again.form(0))
        again.visit()
        assertEquals(feedLogo, again.row(0))
        assertEquals(0, again.changes(0))
        // the own picture was asked once per visit, top first
        assertEquals(listOf(ownUrl, ownUrl), p.asked)
        // with the logo's file gone meanwhile it cannot be shown: a text row for this visit, never an empty box
        p.cached.clear()
        val third = Page(p, listOf(withOwn)).visit()
        assertEquals(text, third.row(0))
        assertEquals(1, third.changes(0))
    }

    @Test fun noRetryWhileThePageSimplyStaysOpen() {
        val p = Process()
        val page = offlineOpen(p)
        val asked = p.asked.size
        p.online()
        page.work(0) // scrolled away and back
        page.work(0)
        assertEquals(text, page.row(0))
        assertEquals(asked, p.asked.size)
    }

    @Test fun own404AndLogoOkIsFinalAndTheOwnPictureIsNeverAskedAgain() {
        val p = Process()
        p.script = mapOf(ownUrl to PictureTry.GONE, logoUrl to PictureTry.OK)
        val page = Page(p, listOf(withOwn)).visit()
        assertEquals(feedLogo, page.row(0))
        p.nowMs = t0 + 60 * 60_000L // the 404's 10 minutes are long over
        p.online()
        page.visit()
        val again = Page(p, listOf(withOwn)).visit()
        assertEquals(feedLogo, again.row(0))
        assertEquals(listOf(ownUrl, logoUrl), p.asked)
    }

    @Test fun allCandidatesDefiniteWhenTheRowIsBuiltIsTextForGoodAndStored() {
        val p = Process()
        for ((u, k) in pictureCandidates(withOwn, source, logo, t0)) p.visits.misses.record(u, k, t0, permanent = false, definite = true)
        val page = Page(p, listOf(withOwn))
        assertEquals(text, page.row(0))
        page.visit()
        assertEquals(0, page.changes(0))
        // stored: with the misses run out and the network there, it stays text and asks nothing
        p.nowMs = t0 + 60 * 60_000L
        p.online()
        val again = Page(p, listOf(withOwn))
        assertEquals(text, again.row(0))
        again.visit()
        assertEquals(text, again.row(0))
        assertTrue(p.asked.isEmpty())
    }

    @Test fun twoRowsSharingALogoTheOneSeeingTheOthersDefiniteMissIsDefiniteToo() {
        val p = Process()
        p.script = mapOf(logoUrl to PictureTry.GONE, iconUrl to PictureTry.OK)
        val page = Page(p, listOf(bare, bare))
        // row 1 is inside its fetch of the logo when row 0 gets the 404 first
        p.meanwhile = mapOf(logoUrl to { page.work(0) })
        page.row(0)
        page.work(1)
        assertEquals(siteIcon, page.row(0))
        assertEquals(siteIcon, page.row(1))
        assertEquals(listOf(logoUrl, iconUrl), p.asked)
        assertEquals(MissState.DEFINITE, p.visits.misses.state(logoUrl, PictureKind.FEED_LOGO, p.nowMs))
        // both final: a later visit with the logo back asks nothing, and the visit start left the definite miss
        p.visits.newVisit()
        assertEquals(MissState.DEFINITE, p.visits.misses.state(logoUrl, PictureKind.FEED_LOGO, p.nowMs))
        p.nowMs = t0 + 60 * 60_000L
        p.online()
        Page(p, listOf(bare, bare)).visit()
        assertEquals(listOf(logoUrl, iconUrl), p.asked)
    }

    // --- the rules behind them

    @Test fun aRememberedMissAnswersATryByItsKind() {
        assertEquals(PictureTry.GONE, blockedTry(MissState.DEFINITE))
        assertEquals(PictureTry.UNAVAILABLE, blockedTry(MissState.INCONCLUSIVE))
        assertEquals(null, blockedTry(MissState.NONE))
    }

    @Test fun aVisitStartClearsEveryInconclusiveMissAndNoDefiniteOne() {
        val v = PictureVisits(now = { t0 })
        v.misses.record("a", PictureKind.OWN, t0, permanent = false)
        v.misses.record("b", PictureKind.FEED_LOGO, t0, permanent = false)
        v.misses.record("c", PictureKind.OWN, t0, permanent = false, definite = true)
        v.misses.record("d", PictureKind.OWN, t0, permanent = true)
        v.newVisit()
        assertEquals(MissState.NONE, v.misses.state("a", PictureKind.OWN, t0))
        assertEquals(MissState.NONE, v.misses.state("b", PictureKind.FEED_LOGO, t0))
        assertEquals(MissState.DEFINITE, v.misses.state("c", PictureKind.OWN, t0))
        assertEquals(MissState.DEFINITE, v.misses.state("d", PictureKind.OWN, t0))
    }

    @Test fun aRetriedRowChangesOnlyForABetterPictureOrWhenItsOwnIsGoneTable() {
        val c = pictureCandidates(withOwn, source, logo, t0)
        val P = CandidateEnd.PICTURE
        val D = CandidateEnd.DEFINITE
        val I = CandidateEnd.INCONCLUSIVE
        fun end(ends: List<CandidateEnd>, keep: Boolean): ChainEnd {
            val at = ends.indexOf(P)
            return ChainEnd(c.getOrNull(at)?.first, c.getOrNull(at)?.second, keep, ends)
        }
        class Case(val prev: PictureChoice, val ends: List<CandidateEnd>, val keep: Boolean, val shows: PictureChoice, val final: Boolean)
        val table = listOf(
            Case(feedLogo, listOf(I, P), false, feedLogo, false), // offline again, the logo from disk
            Case(feedLogo, listOf(P), true, own, true), // the better one loaded
            Case(feedLogo, listOf(D, P), true, feedLogo, true), // the own picture is definitely gone now
            Case(feedLogo, listOf(I, I, P), false, feedLogo, false), // a lower one loaded, the shown one may still be there
            Case(feedLogo, listOf(I, I, I), false, feedLogo, false),
            Case(feedLogo, listOf(I, D, P), false, siteIcon, false), // the shown one is definitely gone
            Case(feedLogo, listOf(I, D, I), false, text, false),
            Case(feedLogo, listOf(D, D, D), true, text, true),
            Case(siteIcon, listOf(I), false, siteIcon, false), // a disk failure at the top: nothing known below
            Case(text, listOf(I, I, I), false, text, false),
            Case(text, listOf(I, P), false, feedLogo, false),
            Case(text, listOf(P), true, own, true),
            Case(PictureChoice("https://old.example/logo.png", PictureKind.FEED_LOGO), listOf(I, I, I), false, PictureChoice("https://old.example/logo.png", PictureKind.FEED_LOGO), false),
            Case(PictureChoice("https://old.example/logo.png", PictureKind.FEED_LOGO), listOf(I, P), false, feedLogo, false),
        )
        for (t in table) {
            val r = retriedRow(t.prev, c, end(t.ends, t.keep))
            assertEquals("${t.prev.kind} ${t.ends}", t.shows, r.choice)
            assertEquals("${t.prev.kind} ${t.ends}", t.final, r.final)
        }
    }

    @Test fun aFinalRowWhosePictureIsDefinitelyGoneNowTakesTheNextOne() {
        val p = Process()
        p.online()
        val page = Page(p, listOf(withOwn)).visit()
        assertEquals(own, page.row(0))
        p.cached.clear() // evicted from disk
        p.script = mapOf(ownUrl to PictureTry.GONE, logoUrl to PictureTry.OK)
        page.work(0)
        assertEquals(feedLogo, page.row(0))
        // evicted and offline says nothing: what there is instead for this visit (here text), never an empty box
        val q = Process()
        q.online()
        val other = Page(q, listOf(withOwn)).visit()
        q.cached.clear()
        q.script = emptyMap()
        other.work(0)
        assertEquals(text, other.row(0))
        assertEquals(listOf(ownUrl, ownUrl, logoUrl, iconUrl), q.asked)
    }

    @Test fun theRowMemoIsBounded() {
        val p = Process(maxRows = 2)
        val items = listOf(bare, bare, bare)
        p.script = mapOf(logoUrl to PictureTry.GONE, iconUrl to PictureTry.GONE)
        Page(p, items).visit() // three text rows for good; the first one's memo is dropped
        p.nowMs = t0 + 60 * 60_000L
        p.online()
        val again = Page(p, items)
        assertEquals(feedLogo, again.row(0))
        assertEquals(text, again.row(1))
        assertEquals(text, again.row(2))
        assertFalse(p.visits.misses.blocks(logoUrl, PictureKind.FEED_LOGO, p.nowMs))
    }
}
