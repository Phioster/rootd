package org.phioster.rootd.core

import java.time.OffsetDateTime
import java.time.ZoneOffset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FeedTest {
    private fun ms(y: Int, mo: Int, d: Int, h: Int, mi: Int, s: Int, offH: Int = 0, nano: Int = 0) =
        OffsetDateTime.of(y, mo, d, h, mi, s, nano, ZoneOffset.ofHours(offH)).toInstant().toEpochMilli()

    private val atomLikeHeise = """<?xml version="1.0" encoding="utf-8"?>
<feed xmlns="http://www.w3.org/2005/Atom">
  <title type="text">heise online News</title>
  <link rel="self" href="https://x/feed.xml"/>
  <entry>
    <title type="html"><![CDATA[Lücke: Angreifer dringen ein]]></title>
    <id>http://x/-1</id>
    <link rel="self" href="https://x/self-1"/>
    <link rel="alternate" href="https://x/news/1.html"/>
    <updated>2026-12-15T06:10:00+01:00</updated>
    <summary type="html">Kurz.</summary>
    <content type="html">&lt;p&gt;&lt;img src="https://x/a.jpg" width="696" height="391"&gt;&lt;/p&gt;&lt;p&gt;Text&lt;/p&gt;</content>
  </entry>
  <entry>
    <title>Zweite Meldung</title>
    <link href="https://x/news/2.html"/>
    <updated>2026-12-15T05:00:00Z</updated>
  </entry>
</feed>"""

    private val rssLikeTagesschau = """<?xml version='1.0' encoding='UTF-8'?>
<rss version="2.0" xmlns:content="http://purl.org/rss/1.0/modules/content/" xmlns:dc="http://purl.org/dc/elements/1.1/">
  <channel>
    <title>tagesschau.de</title>
    <link>https://t/</link>
    <item>
      <title>Merz in Florida</title>
      <link>https://t/ausland/1.html</link>
      <description>Eigentlich wollte niemand.</description>
      <pubDate>Tue, 15 Dec 2026 06:10:00 +0100</pubDate>
      <content:encoded><![CDATA[<p> <a href="https://t/ausland/1.html"><img src="https://x/b.jpg" alt="Bild | dpa" /></a> <br/>Text</p>]]></content:encoded>
    </item>
    <item>
      <title>Zweite</title>
      <link>https://t/inland/2.html</link>
      <pubDate>Tue, 15 Dec 2026 05:00:00 +0100</pubDate>
    </item>
    <item>
      <title>Dritte</title>
      <link>https://t/inland/3.html</link>
      <pubDate>Tue, 15 Dec 2026 04:00:00 +0100</pubDate>
    </item>
  </channel>
</rss>"""

    private val rssWithTrackingPixels = """<rss version="2.0"><channel>
<item><title>Mit Pixel</title><link>https://g/1.html</link>
<description>Text &lt;img src="https://cpx.x/pixel.gif" width="1" height="1"&gt; mehr &lt;img src="https://x/c.jpg" width="140" height="140"&gt;</description></item>
<item><title>Nur Pixel</title><link>https://g/2.html</link>
<description>Text &lt;img src="https://cpx.x/cpx.php?a=1&amp;amp;b=2" alt="" width="1" height="1" /&gt;</description></item>
<item><title>Zaehler</title><link>https://g/3.html</link>
<description><![CDATA[<img src="https://x/pixel/1.jpg"><img src="https://count.x/a.jpg"><img src="https://vgwort.x/a.jpg"><img src="https://x/spacer.gif"><img src="https://x/d.jpg">]]></description></item>
</channel></rss>"""

    private val rssNoImages = """<?xml version="1.0" encoding="UTF-8"?><rss version="2.0"><channel><title>Presseportal.de - Polizei</title><link>https://p/nr/1</link>
<item><title>POL-UN: Unna - Bilanz</title><description>Unna (ots) - Am Freitag ...</description><link>https://p/pm/1</link><pubDate>Mon, 14 Dec 2026 09:26:11 +0100</pubDate><guid>https://p/pm/1</guid></item>
<item><title>POL-UN: Werne - Diebstahl</title><description>Werne (ots) - Im Zeitraum ...</description><link>https://p/pm/2</link><pubDate>Mon, 14 Dec 2026 08:00:00 +0100</pubDate><guid>https://p/pm/2</guid></item>
</channel></rss>"""

    private fun rssItem(inner: String, link: String = "https://s/a/1.html") =
        parseFeed("""<rss xmlns:media="http://search.yahoo.com/mrss/"><channel><item><title>T</title><link>$link</link>$inner</item></channel></rss>""").single()

    private fun titleOf(raw: String) =
        parseFeed("<rss><channel><item><title>$raw</title><link>https://s/1</link></item></channel></rss>").single().title

    // --- the four shapes ---

    @Test fun atomEntry() {
        val items = parseFeed(atomLikeHeise)
        assertEquals(2, items.size)
        assertEquals(FeedItem("Lücke: Angreifer dringen ein", "https://x/news/1.html", ms(2026, 12, 15, 6, 10, 0, 1), "https://x/a.jpg"), items[0])
        assertEquals(FeedItem("Zweite Meldung", "https://x/news/2.html", ms(2026, 12, 15, 5, 0, 0), null), items[1])
    }

    @Test fun rssItemWithCdataImage() {
        val items = parseFeed(rssLikeTagesschau)
        assertEquals(3, items.size)
        assertEquals(FeedItem("Merz in Florida", "https://t/ausland/1.html", ms(2026, 12, 15, 6, 10, 0, 1), "https://x/b.jpg"), items[0])
        assertEquals(listOf("Zweite", "Dritte"), items.drop(1).map { it.title })
    }

    @Test fun trackingPixelsSkipped() {
        val items = parseFeed(rssWithTrackingPixels)
        assertEquals("https://x/c.jpg", items[0].image)
        assertNull(items[1].image)
        assertEquals("https://x/d.jpg", items[2].image)
    }

    @Test fun gifWithDeclaredSizeIsKept() =
        assertEquals("https://x/e.gif", rssItem("<description>&lt;img src=\"https://x/e.gif\" width=\"300\" height=\"200\"&gt;</description>").image)

    @Test fun noImages() {
        val items = parseFeed(rssNoImages)
        assertEquals(2, items.size)
        assertTrue(items.all { it.image == null })
        assertEquals(FeedItem("POL-UN: Unna - Bilanz", "https://p/pm/1", ms(2026, 12, 14, 9, 26, 11, 1), null), items[0])
        assertEquals("https://p/pm/2", items[1].link)
    }

    // --- image precedence and addresses ---

    private val img = "<description>&lt;img src=\"https://s/img.jpg\"&gt;</description>"
    private val enc = "<enclosure url=\"https://s/enc.jpg\" type=\"image/jpeg\" length=\"1\"/>"
    private val thumb = "<media:thumbnail url=\"https://s/thumb.jpg\"/>"
    private val media = "<media:content url=\"https://s/media.jpg\" medium=\"image\"/>"

    @Test fun imagePrecedence() {
        assertEquals("https://s/media.jpg", rssItem(img + enc + thumb + media).image)
        assertEquals("https://s/thumb.jpg", rssItem(img + enc + thumb).image)
        assertEquals("https://s/enc.jpg", rssItem(img + enc).image)
        assertEquals("https://s/img.jpg", rssItem(img).image)
    }

    @Test fun audioEnclosureIsNoImage() {
        assertNull(rssItem("<enclosure url=\"https://s/a.mp3\" type=\"audio/mpeg\" length=\"1\"/>").image)
        assertEquals("https://s/img.jpg", rssItem("<enclosure url=\"https://s/a.mp3\" type=\"audio/mpeg\"/>$img").image)
    }

    @Test fun relativeImagesResolvedAgainstLink() {
        assertEquals("https://s/img/a.jpg", rssItem("<description>&lt;img src=\"/img/a.jpg\"&gt;</description>").image)
        assertEquals("https://cdn.x/a.jpg", rssItem("<description>&lt;img src=\"//cdn.x/a.jpg\"&gt;</description>").image)
        assertEquals("http://cdn.x/a.jpg", rssItem("<description>&lt;img src=\"//cdn.x/a.jpg\"&gt;</description>", link = "http://s/a/1.html").image)
        assertEquals("https://s/a/b.jpg", rssItem("<description>&lt;img src=\"b.jpg\"&gt;</description>").image)
    }

    @Test fun nonHttpImagesDropped() {
        assertNull(rssItem("<description>&lt;img src=\"data:image/png;base64,AAAA\"&gt;</description>").image)
        assertNull(rssItem("<media:content url=\"javascript:alert(1)\" medium=\"image\"/>").image)
        assertEquals(emptyList<FeedItem>(), parseFeed("<rss><channel><item><title>T</title><link>ftp://s/1</link><description>&lt;img src=\"/img/a.jpg\"&gt;</description></item></channel></rss>"))
        assertEquals("https://s/ok.jpg", rssItem("<media:content url=\"ftp://s/x.jpg\" medium=\"image\"/>" +
            "<description>&lt;img src=\"https://s/ok.jpg\"&gt;</description>").image)
    }

    @Test fun imageAddressEntitiesDecoded() =
        assertEquals("https://s/i.jpg?a=1&b=2", rssItem("<media:content url=\"https://s/i.jpg?a=1&amp;b=2\" medium=\"image\"/>").image)

    // --- titles ---

    @Test fun titleEntitiesDecoded() = assertEquals("Café & „Bar“ 😀", titleOf("Caf&eacute; &amp; &#8222;Bar&#8220; &#x1F600;"))
    @Test fun titleTagsDropped() = assertEquals("a bold word", titleOf("a <b>bold</b> word"))
    @Test fun titleEscapedTagStaysText() = assertEquals("<script> x", titleOf("&amp;lt;script&amp;gt; x"))
    @Test fun titleWhitespaceFolded() = assertEquals("a b c d", titleOf("  a\n\n b\t\tc\u0007\u0000d  "))
    @Test fun titleCut() = assertEquals(300, titleOf("a".repeat(5000)).length)
    @Test fun titleRtlRemoved() = assertEquals("abcdefghi", titleOf("a\u202Ab\u202Bc\u202Cd\u202De\u202Ef\u2066g\u2067h\u2068\u2069i"))

    @Test fun htmlToTextDirect() {
        assertEquals("x < y", htmlToText("x &lt; y"))
        assertEquals("1 < 2", htmlToText("1 < 2"))
        assertEquals("&unknown; ok", htmlToText("&unknown; ok"))
        assertEquals("abc", htmlToText("abcdef", maxLength = 3))
        assertEquals("", htmlToText(""))
        assertEquals("a", htmlToText("a😀", maxLength = 2))
    }

    // --- dates ---

    @Test fun rfc822Dates() {
        val t = ms(2026, 12, 15, 6, 10, 0, 1)
        assertEquals(t, parseFeedDate("Tue, 15 Dec 2026 06:10:00 +0100"))
        assertEquals(t, parseFeedDate("Tue, 15 Dec 2026 05:10:00 GMT"))
        assertEquals(t, parseFeedDate("Tue, 15 Dec 2026 05:10:00 Z"))
        assertEquals(t, parseFeedDate("Tue, 15 Dec 26 06:10:00 +0100"))
        assertEquals(t, parseFeedDate("15 Dec 2026 06:10:00 +0100"))
        assertEquals(t, parseFeedDate("Tue, 15 Dec 2026 06:10 +0100"))
        assertEquals(ms(2026, 12, 15, 6, 10, 0, -5), parseFeedDate("Tue, 15 Dec 2026 06:10:00 EST"))
        assertEquals(ms(2026, 12, 5, 6, 10, 0), parseFeedDate("Sat, 5 Dec 2026 06:10:00"))
    }

    @Test fun isoDates() {
        assertEquals(ms(2026, 12, 15, 5, 10, 0), parseFeedDate("2026-12-15T05:10:00Z"))
        assertEquals(ms(2026, 12, 15, 6, 10, 0, 1), parseFeedDate("2026-12-15T06:10:00+01:00"))
        assertEquals(ms(2026, 12, 15, 5, 10, 0, 0, 123_000_000), parseFeedDate("2026-12-15T05:10:00.123Z"))
        assertEquals(ms(2026, 12, 15, 0, 0, 0), parseFeedDate("2026-12-15"))
        assertEquals(ms(2026, 12, 15, 6, 10, 0, 1), parseFeedDate(" 2026-12-15T06:10:00+0100 "))
    }

    @Test fun dcDate() =
        assertEquals(ms(2026, 12, 15, 6, 2, 52), rssItem("<dc:date>2026-12-15T06:02:52Z</dc:date>").publishedMs)

    @Test fun badDates() {
        for (s in listOf(null, "", "   ", "gestern", "Tue, 45 Dec 2026 06:10:00 +0100", "2026-13-40", "99 Foo 2026 06:10", "Tue,"))
            assertEquals(s, 0L, parseFeedDate(s))
        assertEquals(0L, rssItem("<pubDate>soon</pubDate>").publishedMs)
    }

    // --- broken input ---

    @Test fun truncatedThirdItem() {
        val cut = rssLikeTagesschau.substring(0, rssLikeTagesschau.indexOf("<title>Dritte") + 10)
        assertEquals(listOf("Merz in Florida", "Zweite"), parseFeed(cut).map { it.title })
    }

    @Test fun htmlIsNoFeed() {
        val html = "<html><body>404</body></html>"
        assertEquals(emptyList<FeedItem>(), parseFeed(html))
        assertFalse(looksLikeFeed(html))
    }

    @Test fun emptyAndGarbage() {
        for (s in listOf("", "<", "<<<>>>", "<![CDATA[", "<!--", "<item", "<item><title", "\u0000￿", "<rss><channel><item><title>A</title><link>https://s/1</link>"))
            assertEquals(s, emptyList<FeedItem>(), parseFeed(s))
        assertFalse(looksLikeFeed(""))
    }

    @Test fun unclosedCdata() {
        val t = "<rss><channel><item><title>A</title><link>https://s/1</link></item><item><title><![CDATA[B</title><link>https://s/2</link></item></channel></rss>"
        assertEquals(listOf("A"), parseFeed(t).map { it.title })
    }

    @Test fun itemWithoutLinkOrTitleDropped() {
        val t = "<rss><channel><item><title>No link</title></item><item><link>https://s/2</link></item>" +
            "<item><title>  </title><link>https://s/3</link></item><item><title>ok</title><link>https://s/4</link></item></channel></rss>"
        assertEquals(listOf("ok"), parseFeed(t).map { it.title })
    }

    @Test fun maxItemsRespected() {
        val t = "<rss><channel>" + (1..10).joinToString("") { "<item><title>t$it</title><link>https://s/$it</link></item>" } + "</channel></rss>"
        assertEquals(10, parseFeed(t).size)
        assertEquals(listOf("t1", "t2", "t3"), parseFeed(t, maxItems = 3).map { it.title })
        assertEquals(0, parseFeed(t, maxItems = 0).size)
    }

    @Test fun manyEmptyItemsAreFast() {
        val t = "<rss><channel>" + "<item>".repeat(100_000)
        val start = System.nanoTime()
        val items = parseFeed(t)
        val elapsed = (System.nanoTime() - start) / 1_000_000
        assertTrue("took $elapsed ms", elapsed < 2000)
        assertEquals(0, items.size)
    }

    // --- feed logo (document level) ---

    @Test fun rssChannelImageIsLogo() {
        val t = "<rss><channel><title>S</title><image><url> https://s/logo.png?a=1&amp;b=2 </url><title>S</title><link>https://s/</link></image>" +
            "<item><title>A</title><link>https://s/1</link></item></channel></rss>"
        val scan = scanFeed(t)
        assertEquals("https://s/logo.png?a=1&b=2", scan.logo)
        assertEquals(listOf("A"), scan.items.map { it.title })
    }

    @Test fun itemImageIsNotLogo() {
        val t = "<rss><channel><item><title>A</title><link>https://s/1</link><image><url>https://s/item.png</url></image></item></channel></rss>"
        assertNull(scanFeed(t).logo)
        assertEquals(1, scanFeed(t).items.size)
    }

    @Test fun itunesImageIsLogoWhenNoChannelImage() {
        val t = "<rss xmlns:itunes=\"x\"><channel><itunes:image href=\"https://s/it.jpg\"/><item><title>A</title><link>https://s/1</link>" +
            "<itunes:image href=\"https://s/item.jpg\"/></item></channel></rss>"
        assertEquals("https://s/it.jpg", scanFeed(t).logo)
        assertEquals("https://s/ch.png", scanFeed(t.replace("<channel>", "<channel><image><url>https://s/ch.png</url></image>")).logo)
    }

    @Test fun atomLogoBeforeIcon() {
        assertEquals("https://x/logo.png", scanFeed("<feed><icon>https://x/icon.ico</icon><logo>https://x/logo.png</logo></feed>").logo)
        assertEquals("https://x/icon.ico", scanFeed("<feed><icon>https://x/icon.ico</icon></feed>").logo)
    }

    @Test fun badLogoIsNull() {
        assertNull(scanFeed("<rss><channel><image><url>/logo.png</url></image></channel></rss>").logo)
        assertNull(scanFeed("<rss><channel><image><url>javascript:alert(1)</url></image></channel></rss>").logo)
        assertNull(scanFeed("<feed><logo>javascript:alert(1)</logo></feed>").logo)
        assertNull(scanFeed(rssLikeTagesschau).logo)
        assertNull(scanFeed(atomLikeHeise).logo)
        assertNull(scanFeed("").logo)
    }

    @Test fun logoAfterCutIsNull() {
        val t = "<rss><channel><item><title>A</title><link>https://s/1</link></item><image><url>https://s/logo.png</url></image></channel></rss>"
        assertEquals("https://s/logo.png", scanFeed(t).logo)
        val cut = t.substring(0, t.indexOf("<image>") + 12)
        val scan = scanFeed(cut)
        assertNull(scan.logo)
        assertEquals(listOf("A"), scan.items.map { it.title })
    }

    @Test fun looksLikeFeedGood() {
        assertTrue(looksLikeFeed(atomLikeHeise))
        assertTrue(looksLikeFeed(rssLikeTagesschau))
        assertTrue(looksLikeFeed("\uFEFF<?xml version=\"1.0\"?><!-- x --><rdf:RDF><channel/><item><title>a</title></item></rdf:RDF>"))
        assertFalse(looksLikeFeed("<rss><channel><title>empty</title></channel></rss>"))
        assertFalse(looksLikeFeed("<html><body><item>x</item></body></html>"))
    }
}
