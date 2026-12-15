package org.phioster.rootd.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class FeedFixRound2Test {
    private val a = FeedItem("A", "https://s/1", 0, null)
    private val b = FeedItem("B", "https://s/2", 0, null)
    private val c = FeedItem("C", "https://s/3", 0, null)

    private fun item(inner: String) = "<item><title>T</title><link>https://s/a/1.html</link>$inner</item>"
    private fun one(inner: String) = parseFeed("<rss xmlns:media=\"m\"><channel>${item(inner)}</channel></rss>").single()

    // --- Important: a stray quote in raw HTML costs at most its own item ---

    @Test fun strayQuoteInsideTextElement() {
        val t = "<rss><channel><item><title>A</title><link>https://s/1</link><description><p class=\"x>Hi</p></description></item>" +
            "<item><title>B</title><link>https://s/2</link></item></channel></rss>"
        assertEquals(listOf(a, b), parseFeed(t))
    }

    @Test fun strayQuoteWithLaterQuoteKeepsFollowingItems() {
        val t = "<rss><channel><item><title>A</title><link>https://s/1</link><description><p class=\"x>Hi</p></description></item>" +
            "<item><title>B</title><link>https://s/2</link><guid isPermaLink=\"false\">g2</guid></item>" +
            "<item><title>C</title><link>https://s/3</link><guid isPermaLink=\"false\">g3</guid></item></channel></rss>"
        assertEquals(listOf(a, b, c), parseFeed(t))
    }

    @Test fun strayQuoteDirectlyInsideItem() {
        val t = "<rss><channel><item><title>A</title><link>https://s/1</link><p class=\"x>Hi</p></item>" +
            "<item><title>B</title><link>https://s/2</link><guid isPermaLink=\"false\">g2</guid></item>" +
            "<item><title>C</title><link>https://s/3</link></item></channel></rss>"
        assertEquals(listOf(a, b, c), parseFeed(t))   // the stray quote costs at most item A; here not even that
    }

    @Test fun strayQuoteInImgKeepsLaterImg() =
        assertEquals("https://s/ok.jpg", one("<description><![CDATA[<img alt=\"x src=\"https://s/bad.jpg\"><p>t</p><img src=\"https://s/ok.jpg\">]]></description>").image)

    // --- small ones ---

    @Test fun atMostTwentyImgsPerBody() {
        val junk = "&lt;img src=\"https://s/t.gif\"&gt;".repeat(20)
        assertNull(one("<description>$junk&lt;img src=\"https://s/late.jpg\"&gt;</description>").image)
        val fewer = "&lt;img src=\"https://s/t.gif\"&gt;".repeat(19)
        assertEquals("https://s/late.jpg", one("<description>$fewer&lt;img src=\"https://s/late.jpg\"&gt;</description>").image)
    }

    @Test fun atMostTwentyMediaEntriesPerItem() {
        val junk = "<media:content url=\"javascript:x\" medium=\"image\"/>".repeat(20)
        assertNull(one("$junk<media:content url=\"https://s/late.jpg\" medium=\"image\"/>").image)
        val enc = "<enclosure url=\"ftp://s/x.jpg\" type=\"image/jpeg\"/>".repeat(20)
        assertNull(one("$enc<enclosure url=\"https://s/late.jpg\" type=\"image/jpeg\"/>").image)
    }

    @Test fun videoIsNoPictureEvenIfTheOtherAttributeSaysImage() {
        assertNull(one("<media:content url=\"https://s/a.jpg\" medium=\"video\" type=\"image/jpeg\"/>").image)
        assertNull(one("<media:content url=\"https://s/a.jpg\" medium=\"image\" type=\"video/mp4\"/>").image)
        assertNull(one("<media:thumbnail url=\"https://s/a.jpg\" medium=\"video\"/>").image)
        assertNull(one("<media:thumbnail url=\"https://s/a.jpg\" type=\"video/mp4\"/>").image)
        assertEquals("https://s/t.jpg", one("<media:thumbnail url=\"https://s/t.jpg\"/>").image)
        assertEquals("https://s/m.jpg", one("<media:content url=\"https://s/m.jpg\" medium=\"image\" type=\"image/jpeg\"/>").image)
    }
}
