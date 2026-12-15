package org.phioster.rootd.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The settings section `news` (plan 4, task 6): list model, `[+ feed]` form, reset, changes. */
class NewsSettingsTest {
    private fun custom(id: String, topic: String, url: String = "https://$id.example.org/feed", enabled: Boolean = true) =
        NewsSource(id, id, topic, url, enabled = enabled, custom = true)

    // --- list model

    @Test fun groupsFollowTopicOrderAndKeepSourceOrder() {
        val groups = newsSourceGroups(DEFAULT_NEWS_SOURCES)
        assertEquals(NEWS_TOPICS, groups.map { it.topic })
        assertEquals(DEFAULT_NEWS_SOURCES.filter { it.topic == "tech" }.map { it.id }, groups[3].sources.map { it.id })
        assertEquals(21, groups.sumOf { it.sources.size })
    }

    @Test fun groupsKeepSwitchedOffSourcesAndTopicsInPlace() {
        // Switching every source of a topic off must not move or drop the group: the list never jumps.
        val off = DEFAULT_NEWS_SOURCES.map { if (it.topic == "polizei") it.copy(enabled = false) else it }
        assertEquals(newsSourceGroups(DEFAULT_NEWS_SOURCES).map { it.topic }, newsSourceGroups(off).map { it.topic })
        assertEquals(2, newsSourceGroups(off)[1].sources.size)
    }

    @Test fun customTopicsComeLastInOrderOfAppearanceAndKnownTopicsJoinTheirGroup() {
        val sources = DEFAULT_NEWS_SOURCES + custom("a", "kamen") + custom("b", "tech") + custom("c", "sanctum") + custom("d", "kamen")
        val groups = newsSourceGroups(sources)
        assertEquals(NEWS_TOPICS + listOf("kamen", "sanctum"), groups.map { it.topic })
        assertEquals("b", groups[3].sources.last().id)
        assertEquals(listOf("a", "d"), groups[8].sources.map { it.id })
    }

    @Test fun topicChoicesAreAllTopicsOfAllSources() {
        val sources = DEFAULT_NEWS_SOURCES + custom("a", "kamen", enabled = false)
        assertEquals(NEWS_TOPICS + "kamen", newsTopicChoices(sources))
        assertEquals(NEWS_TOPICS, newsTopicChoices(emptyList()))
    }

    @Test fun hostIsShownWithoutWww() {
        assertEquals("tagesschau.de", newsSourceHost("https://www.tagesschau.de/index~rss2.xml"))
        assertEquals("rss.golem.de", newsSourceHost("https://rss.golem.de/rss.php?feed=RSS2.0"))
        assertEquals("example.org", newsSourceHost("http://Example.org:8080/feed"))
    }

    // --- changes

    @Test fun toggleSwitchesOneSourceInPlace() {
        val s = RootdSettings().toggleNewsSource("golem")
        assertFalse(s.newsSources.first { it.id == "golem" }.enabled)
        assertEquals(DEFAULT_NEWS_SOURCES.map { it.id }, s.newsSources.map { it.id })
        assertEquals(RootdSettings().newsSources, s.toggleNewsSource("golem").newsSources)
        assertEquals(RootdSettings(), RootdSettings().toggleNewsSource("nope"))
    }

    @Test fun removeTakesOnlyCustomSources() {
        val s = RootdSettings(newsSources = DEFAULT_NEWS_SOURCES + custom("custom-a", "kamen"))
        assertEquals(DEFAULT_NEWS_SOURCES, s.removeNewsSource("custom-a").newsSources)
        assertEquals(s, s.removeNewsSource("tagesschau"))
    }

    @Test fun addAppendsOnceAndNeverADuplicateAddress() {
        val src = custom("custom-a", "kamen")
        val once = RootdSettings().addNewsSource(src)
        assertEquals(DEFAULT_NEWS_SOURCES + src, once.newsSources)
        assertEquals(once, once.addNewsSource(src))
        assertEquals(once, once.addNewsSource(src.copy(id = "custom-b", url = "https://www.custom-a.example.org/feed/")))
    }

    @Test fun resetRestoresTheDefaultsAllOnAndDropsCustomOnes() {
        val s = RootdSettings(
            newsSources = DEFAULT_NEWS_SOURCES.map { it.copy(enabled = false) } + custom("custom-a", "kamen"),
            newsEnabled = true,
        ).resetNewsSources()
        assertEquals(DEFAULT_NEWS_SOURCES, s.newsSources)
        assertTrue(s.newsSources.all { it.enabled })
    }

    // --- reset availability and its two taps

    @Test fun resetIsOfferedOnlyWhenThereIsSomethingToReset() {
        assertFalse(newsResetAvailable(DEFAULT_NEWS_SOURCES))
        assertTrue(newsResetAvailable(DEFAULT_NEWS_SOURCES + custom("a", "kamen")))
        assertTrue(newsResetAvailable(DEFAULT_NEWS_SOURCES.map { if (it.id == "t3n") it.copy(enabled = false) else it }))
        assertTrue(newsResetAvailable(DEFAULT_NEWS_SOURCES.drop(1)))
    }

    @Test fun resetNeedsASecondTapWithinThreeSeconds() {
        assertEquals(NewsResetPress.ARM, newsResetPress(armedAtMs = 0L, nowMs = 10_000L))
        assertEquals(NewsResetPress.RESET, newsResetPress(armedAtMs = 10_000L, nowMs = 12_999L))
        assertEquals(NewsResetPress.ARM, newsResetPress(armedAtMs = 10_000L, nowMs = 13_000L))
        assertEquals(NewsResetPress.ARM, newsResetPress(armedAtMs = 10_000L, nowMs = 9_000L)) // clock went back
        assertEquals(3_000L, NEWS_RESET_ARMED_MS)
    }

    @Test fun resetLabels() {
        assertEquals("reset sources", newsResetLabel(armed = false))
        assertEquals("tap again to reset", newsResetLabel(armed = true))
    }

    // --- [+ feed]

    @Test fun addressWithoutSchemeGetsHttps() {
        assertEquals("https://www.heise.de/security/rss/news-atom.xml", feedAddress("  www.heise.de/security/rss/news-atom.xml "))
        assertEquals("https://example.org/feed", feedAddress("https://example.org/feed"))
        assertEquals("http://example.org/feed", feedAddress("http://example.org/feed"))
        assertEquals("ftp://example.org/feed", feedAddress("ftp://example.org/feed"))
        assertEquals("", feedAddress("   "))
    }

    @Test fun emptyFieldsAreRefusedWithoutACheck() {
        val needed = FeedFormPress.Refused("name, topic and address needed")
        assertEquals(needed, feedFormPress("", "kamen", "https://a.example.org/feed", DEFAULT_NEWS_SOURCES, checking = false))
        assertEquals(needed, feedFormPress("A", " ", "https://a.example.org/feed", DEFAULT_NEWS_SOURCES, checking = false))
        assertEquals(needed, feedFormPress("A", "kamen", "", DEFAULT_NEWS_SOURCES, checking = false))
        assertEquals(needed, feedFormPress("A", "!!!", "https://a.example.org/feed", DEFAULT_NEWS_SOURCES, checking = false))
    }

    @Test fun badAddressesAreRefusedWithoutACheck() {
        val bad = FeedFormPress.Refused("address must start with https://")
        assertEquals(bad, feedFormPress("A", "kamen", "ftp://a.example.org/feed", DEFAULT_NEWS_SOURCES, checking = false))
        assertEquals(bad, feedFormPress("A", "kamen", "javascript:alert(1)", DEFAULT_NEWS_SOURCES, checking = false))
        assertEquals(bad, feedFormPress("A", "kamen", "https://localhost/feed", DEFAULT_NEWS_SOURCES, checking = false))
    }

    @Test fun aSourceAlreadyListedIsRefused() {
        assertEquals(
            FeedFormPress.Refused("already in the list"),
            feedFormPress("tagesschau 2", "welt", "https://www.tagesschau.de/index~rss2.xml", DEFAULT_NEWS_SOURCES, checking = false),
        )
        assertEquals(
            FeedFormPress.Refused("already in the list"),
            feedFormPress("tagesschau 2", "welt", "tagesschau.de/index~rss2.xml", DEFAULT_NEWS_SOURCES, checking = false),
        )
    }

    @Test fun theFortyFirstCustomFeedIsRefused() {
        val many = DEFAULT_NEWS_SOURCES + (1..MAX_CUSTOM_FEEDS).map { custom("c$it", "kamen") }
        assertEquals(
            FeedFormPress.Refused("too many feeds"),
            feedFormPress("A", "kamen", "https://a.example.org/feed", many, checking = false),
        )
    }

    @Test fun aGoodFormIsCheckedWithTheCompletedAddress() {
        val press = feedFormPress(" Kamen Blog ", "Kamen", "kamen.example.org/feed", DEFAULT_NEWS_SOURCES, checking = false)
        val source = (press as FeedFormPress.Check).source
        assertEquals("https://kamen.example.org/feed", source.url)
        assertEquals("Kamen Blog", source.name)
        assertEquals("kamen", source.topic)
        assertTrue(source.custom && source.enabled)
        assertEquals("custom-kamen-blog", source.id)
    }

    @Test fun theTopicAllIsTaken() {
        val taken = FeedFormPress.Refused("topic all is taken")
        assertEquals(taken, feedFormPress("A", "all", "https://a.example.org/feed", DEFAULT_NEWS_SOURCES, checking = false))
        assertEquals(taken, feedFormPress("A", " ALL ", "https://a.example.org/feed", DEFAULT_NEWS_SOURCES, checking = false))
        assertTrue(feedFormPress("A", "allerlei", "https://a.example.org/feed", DEFAULT_NEWS_SOURCES, checking = false) is FeedFormPress.Check)
    }

    @Test fun aSecondTapWhileCheckingDoesNothing() {
        assertEquals(
            FeedFormPress.Ignore,
            feedFormPress("A", "kamen", "https://a.example.org/feed", DEFAULT_NEWS_SOURCES, checking = true),
        )
    }

    @Test fun checkLines() {
        assertEquals(null, feedCheckLine(FeedCheck.OK))
        assertEquals("not a feed", feedCheckLine(FeedCheck.NOT_A_FEED))
        assertEquals("not reachable", feedCheckLine(FeedCheck.UNREACHABLE))
        assertEquals("address must start with https://", feedCheckLine(FeedCheck.BAD_ADDRESS))
        assertEquals("checking…", FEED_CHECKING_LINE)
    }
}
