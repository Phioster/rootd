package org.phioster.rootd.core

import java.time.OffsetDateTime
import java.time.ZoneOffset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FeedFixRound1Test {
    private fun ms(y: Int, mo: Int, d: Int, h: Int, mi: Int, s: Int, offH: Int = 0, nano: Int = 0) =
        OffsetDateTime.of(y, mo, d, h, mi, s, nano, ZoneOffset.ofHours(offH)).toInstant().toEpochMilli()

    private fun rss(items: String, channel: String = "") =
        "<rss xmlns:media=\"m\" xmlns:atom=\"a\"><channel>$channel$items</channel></rss>"

    private fun item(inner: String, link: String = "https://s/a/1.html") = "<item><title>T</title><link>$link</link>$inner</item>"

    private fun timed(text: String): List<FeedItem> {
        val start = System.nanoTime()
        val items = parseFeed(text)
        val elapsed = (System.nanoTime() - start) / 1_000_000
        assertTrue("took $elapsed ms", elapsed < 6000)
        return items
    }

    // --- Critical: no quadratic scans on hostile input (~1-2 MB each) ---

    @Test fun manyAmpersandsWithoutSemicolonInTitle() {
        val items = timed(rss("<item><title>" + "&".repeat(1_000_000) + "</title><link>https://s/1</link></item>"))
        assertEquals("&".repeat(300), items.single().title)
    }

    @Test fun manyAmpersandsInAttribute() {
        val items = timed(rss(item("<media:content url=\"https://s/a.jpg?" + "&".repeat(1_000_000) + "\" medium=\"image\"/>")))
        assertNull(items.single().image)
    }

    @Test fun manyForeignClosingTagsInTitle() {
        val items = timed(rss("<item><title>a" + "</a".repeat(600_000) + "></title><link>https://s/1</link></item>"))
        assertEquals("a", items.single().title)
    }

    @Test fun manyCdataSectionsInTitle() {
        val items = timed(rss("<item><title>" + "<![CDATA[a]]>".repeat(150_000) + "</title><link>https://s/1</link></item>"))
        assertEquals("a".repeat(300), items.single().title)
    }

    @Test fun manyUnclosedCdataOpenings() {
        assertEquals(0, timed(rss("<item><title><![CDATA[x".repeat(100_000))).size)
    }

    @Test fun manyImgTagsWithLongLink() {
        val link = "https://s/" + "a".repeat(2000)
        val body = "&lt;img src=\"x.gif\"&gt;".repeat(60_000)
        assertNull(timed(rss(item("<description>$body</description>", link))).single().image)
    }

    @Test fun hugeBadLogoWithManyTagsAfterCap() {
        val t = rss(item("") + "<x/>".repeat(200_000), channel = "<logo>" + "x".repeat(1_000_000) + "</logo>")
        val start = System.nanoTime()
        val scan = scanFeed(t, maxItems = 1)
        val elapsed = (System.nanoTime() - start) / 1_000_000
        assertTrue("took $elapsed ms", elapsed < 6000)
        assertNull(scan.logo)
        assertEquals(1, scan.items.size)
    }

    // --- Important: links ---

    @Test fun badLinksDropTheItem() {
        for (bad in listOf("javascript:x", "data:text/html,x", "/news/1", "https://s/a\nb", "https://s/a b", "ftp://s/1", "https://s/" + "a".repeat(3000)))
            assertEquals(bad, emptyList<FeedItem>(), parseFeed(rss(item("", bad))))
        assertEquals("https://s/1", parseFeed(rss(item("", "  https://s/1\n  "))).single().link)
    }

    @Test fun relativeAtomLinkDropsEntry() {
        val t = "<feed><entry><title>A</title><link rel=\"alternate\" href=\"/news/1\"/></entry>" +
            "<entry><title>B</title><link href=\"javascript:x\"/><link href=\"https://x/2\"/></entry></feed>"
        assertEquals(listOf(FeedItem("B", "https://x/2", 0, null)), parseFeed(t))
    }

    @Test fun unclosedRssLinkDropsOnlyThatItem() {
        val t = rss("<item><title>A</title><link>https://s/1<pubDate>Tue, 15 Dec 2026 06:10:00 +0100</pubDate></item>" +
            "<item><title>B</title><link>https://s/2</link></item>")
        assertEquals(listOf("B"), parseFeed(t).map { it.title })
    }

    // --- Important: broken channel-level element ---

    @Test fun unclosedChannelImageUrlKeepsItems() {
        val scan = scanFeed(rss(item("") + item("", "https://s/2"), channel = "<image><url>https://s/logo.png</image>"))
        assertNull(scan.logo)
        assertEquals(2, scan.items.size)
    }

    @Test fun unclosedAtomLogoKeepsEntries() {
        val scan = scanFeed("<feed><logo>https://x/l.png<entry><title>A</title><link href=\"https://x/1\"/></entry></feed>")
        assertNull(scan.logo)
        assertEquals(listOf("A"), scan.items.map { it.title })
        val scan2 = scanFeed("<feed><icon>https://x/i.png</feed><entry><title>A</title><link href=\"https://x/1\"/></entry>")
        assertNull(scan2.logo)
        assertEquals(listOf("A"), scan2.items.map { it.title })
    }

    // --- small ones ---

    @Test fun countInPathIsTracker() {
        assertNull(parseFeed(rss(item("<description>&lt;img src=\"https://s/stats/count.jpg\"&gt;</description>"))).single().image)
        assertEquals("https://s/account.jpg", parseFeed(rss(item("<description>&lt;img src=\"https://s/account.jpg\"&gt;</description>"))).single().image)
    }

    @Test fun logoAfterItemCapIsFound() {
        val items = (1..3).joinToString("") { item("<image><url>https://s/item$it.png</url></image>", "https://s/$it") }
        val t = rss(items + "<image><url>https://s/logo.png</url></image>")
        val scan = scanFeed(t, maxItems = 2)
        assertEquals(2, scan.items.size)
        assertEquals("https://s/logo.png", scan.logo)
        assertNull(scanFeed(rss(items), maxItems = 2).logo)
    }

    @Test fun mediaContentWithoutMediumOrType() {
        val img = "<description>&lt;img src=\"https://s/body.jpg\"&gt;</description>"
        assertEquals("https://s/m.webp", parseFeed(rss(item("<media:content url=\"https://s/m.webp?w=1\"/>$img"))).single().image?.substringBefore('?'))
        assertEquals("https://s/body.jpg", parseFeed(rss(item("<media:content url=\"https://s/video\"/>$img"))).single().image)
        assertEquals("https://s/video", parseFeed(rss(item("<media:content url=\"https://s/video\"/>"))).single().image)
        assertNull(parseFeed(rss(item("<media:content url=\"https://s/v.mp4\" medium=\"video\"/>"))).single().image)
    }

    @Test fun arabicLetterMarkRemoved() =
        assertEquals("ab", htmlToText("a\u061Cb"))

    @Test fun htmlToTextOddLengths() {
        assertEquals("", htmlToText("abc", -1))
        assertEquals("", htmlToText("abc", 0))
        assertEquals("abc", htmlToText("abc", Int.MAX_VALUE))
    }

    @Test fun moreDates() {
        val t = ms(2026, 12, 15, 6, 10, 0, 1)
        assertEquals(t, parseFeedDate("2026-12-15T06:10:00+01"))
        assertEquals(ms(2026, 12, 15, 5, 10, 0, 0, 123_000_000), parseFeedDate("2026-12-15T05:10:00,123Z"))
        assertEquals(t, parseFeedDate("Tue, 15 Dec 2026 06:10:00 +0100 (Central European Standard Time)"))
        assertEquals(t, parseFeedDate("Tue, 15 Dec 2026 06:10:00 +0100" + " ".repeat(40) + "and some trailing words"))
        assertEquals(t, parseFeedDate("Tue, 15 Dec 2026 06:10:00 GMT+1"))
        assertEquals(t, parseFeedDate("Tue, 15 Dec 2026 06:10:00 GMT+01:00"))
        assertEquals(t, parseFeedDate("Tue, 15 Dec 2026 06:10:00 +01"))
        assertEquals(t, parseFeedDate("Tue, 15 Dec 2026 07:10:00 CEST"))
        assertEquals(t, parseFeedDate("Tue, 15 Dec 2026 06:10:00 MEZ"))
        assertEquals(0L, parseFeedDate("Tue, 15 Dec 2026 06:10:00 +0199x"))
    }

    @Test fun itemOpenAtChannelEndIsFinished() {
        assertEquals(listOf("A"), parseFeed("<rss><channel><item><title>A</title><link>https://s/1</link></channel></rss>").map { it.title })
        assertEquals(listOf("A"), parseFeed("<feed><entry><title>A</title><link href=\"https://x/1\"/></feed>").map { it.title })
        assertEquals(listOf("A"), parseFeed("<rss><channel><item><link>https://s/1</link><title>A</channel></rss>").map { it.title })
    }

    // --- missing tests for behaviour that already worked ---

    @Test fun cdataContainingItemClose() {
        val t = rss("<item><title>A</title><description><![CDATA[a</item>b]]></description><link>https://s/1</link></item>")
        assertEquals(listOf(FeedItem("A", "https://s/1", 0, null)), parseFeed(t))
    }

    @Test fun attributeQuoting() {
        assertEquals("https://s/q.jpg", parseFeed(rss(item("<media:content url='https://s/q.jpg' medium='image'/>"))).single().image)
        assertEquals("https://s/u.jpg", parseFeed(rss(item("<media:content url=https://s/u.jpg medium=image />"))).single().image)
        assertEquals("https://s/g.jpg", parseFeed(rss(item("<media:content title=\"a > b\" url=\"https://s/g.jpg\" medium=\"image\"/>"))).single().image)
    }

    @Test fun atomSelfLinkInsideRssItem() {
        val t = rss("<item><title>A</title><atom:link rel=\"self\" href=\"https://s/feed\"/><link>https://s/1</link></item>")
        assertEquals("https://s/1", parseFeed(t).single().link)
    }

    @Test fun atomEnclosureLink() {
        val t = "<feed><entry><title>A</title><link href=\"https://x/1\"/><link rel=\"enclosure\" type=\"image/jpeg\" href=\"https://x/e.jpg\"/></entry></feed>"
        assertEquals("https://x/e.jpg", parseFeed(t).single().image)
    }

    @Test fun oddNumericEntities() {
        fun title(raw: String) = parseFeed(rss("<item><title>$raw</title><link>https://s/1</link></item>")).single().title
        assertEquals("a&#99999999999;b", title("a&#99999999999;b"))
        assertEquals("ab", title("a&#x110000;b"))
        assertEquals("ab", title("a&#0;b"))
        assertEquals("ab", title("a&#xD800;b"))
    }
}
