package org.phioster.rootd.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 0.4.1 `hide ads`: items the publisher itself marks as advertising in the title are not shown. */
class NewsAdsTest {
    @Test fun markedTitlesAreAds() {
        for (t in listOf(
            "Anzeige: Videotürklingel mit Dual-Kamera und Kartenslot reduziert bei Amazon",
            "  ANZEIGE: x", "anzeige | Deal", "Anzeige - Deal", "Anzeige – Deal", "[Anzeige] Deal", "(Anzeige) Deal",
            "Werbung: Deal", "[Werbung] Deal", "Sponsored: Deal", "[Sponsored] Deal", "Sponsored Post: Deal",
            "Gesponsert: Deal", "Advertorial: Deal", "Promoted: Deal", "[Ad] Deal", "Partnerinhalt: Deal",
            "Anzeige: Polizei sucht Zeugen",
        )) assertTrue(t, isMarkedAd(t))
    }

    @Test fun ordinaryHeadlinesAreNot() {
        for (t in listOf(
            "Anzeigetafel am Bahnhof fällt aus", "Anzeigen gegen Raser", "Anzeige erstattet: Polizei sucht Zeugen",
            "Sponsored by nobody: essay", "Werbung im Netz nimmt zu", "Adblocker im Test", "Promotion für alle",
            "Die Anzeige: ein Film", "", "   ",
        )) assertFalse(t, isMarkedAd(t))
    }

    private fun item(title: String, topic: String = "tech", ms: Long = 1_000L) =
        NewsItem("s-$topic", "src", topic, title, "https://x.example/$title", ms, null)

    @Test fun shownListWithoutAdsUnlessSwitchedOff() {
        val src = listOf(NewsSource("s-tech", "src", "tech", "https://x.example/f"), NewsSource("s-polizei", "p", "polizei", "https://x.example/p"))
        val items = listOf(item("Anzeige: Deal", ms = 3_000), item("Echte Meldung", ms = 2_000), item("Anzeige: Polizei sucht Zeugen", "polizei"))
        // The ad was the newest: it never becomes the first row (the hero).
        assertEquals(listOf("Echte Meldung", "Anzeige: Polizei sucht Zeugen"), newsShown(items, "all", src, 5_000, hideAds = true).map { it.title })
        assertEquals(3, newsShown(items, "all", src, 5_000, hideAds = false).size)
        // Police sources are exempt: "Anzeige" there means a criminal complaint.
        assertEquals(listOf("Anzeige: Polizei sucht Zeugen"), newsShown(items, "polizei", src, 5_000, hideAds = true).map { it.title })
    }

    @Test fun emptinessFollowsTheFilteredList() {
        val src = listOf(NewsSource("s-tech", "src", "tech", "https://x.example/f"))
        val m = newsListModel(listOf(item("Anzeige: Deal")), 1_000L, false, false, true, "tech", src, 5_000L, 0L, hideAds = true)
        assertTrue(m.items.isEmpty())
        assertEquals("nothing here right now", m.empty?.line)
        val off = newsListModel(listOf(item("Anzeige: Deal")), 1_000L, false, false, true, "tech", src, 5_000L, 0L, hideAds = false)
        assertEquals(1, off.items.size)
    }

    @Test fun settingDefaultsOnAndRoundTrips() {
        assertTrue(RootdSettings().newsHideAds)
        assertTrue(decodeSettings("{}").newsHideAds)
        assertTrue(decodeSettings("""{"newsHideAds":"no"}""").newsHideAds)
        assertFalse(decodeSettings(encodeSettings(RootdSettings(newsHideAds = false))).newsHideAds)
        assertTrue(decodeSettings(encodeSettings(RootdSettings(newsHideAds = true))).newsHideAds)
    }
}
