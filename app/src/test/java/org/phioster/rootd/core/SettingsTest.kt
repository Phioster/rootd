package org.phioster.rootd.core

import org.junit.Assert.assertEquals
import org.junit.Test

class SettingsTest {
    @Test fun roundTrip() {
        val s = RootdSettings("tron", listOf("a/A", "b/B"), setOf("c/C"), listOf(TileId.RAM, TileId.CLOCK), 0.5f, false)
        assertEquals(s, decodeSettings(encodeSettings(s)))
    }

    @Test fun roundTripKeepsHomeCardDismissed() {
        val s = RootdSettings(homeCardDismissed = true)
        assertEquals(s, decodeSettings(encodeSettings(s)))
    }

    @Test fun defaultsShowSixTilesAndHomeCard() {
        val d = RootdSettings()
        assertEquals(TileId.values().toList(), d.tiles)
        assertEquals(0.86f, d.tileAlpha)
        assertEquals(false, d.homeCardDismissed)
    }

    @Test fun homeCardDismissedIsTolerant() {
        assertEquals(false, decodeSettings("""{"paletteId":"amber"}""").homeCardDismissed)
        assertEquals(false, decodeSettings("""{"homeCardDismissed":"yes"}""").homeCardDismissed)
        assertEquals(true, decodeSettings("""{"homeCardDismissed":true}""").homeCardDismissed)
    }

    @Test fun savedTilesAndOpacityStayAsSaved() {
        val s = decodeSettings("""{"tiles":["CLOCK","WEATHER"],"claudeTileOffered":true,"tileAlpha":0.72}""")
        assertEquals(listOf(TileId.CLOCK, TileId.WEATHER), s.tiles); assertEquals(0.72f, s.tileAlpha)
    }

    @Test fun garbageGivesDefaults() {
        for (t in listOf(null, "", "   ", "{", "[1,2]", "null", "{\"dock\":")) assertEquals(RootdSettings(), decodeSettings(t))
    }

    @Test fun wrongTypesFallBackPerField() {
        val s = decodeSettings("""{"paletteId":"amber","dock":"oops","tileAlpha":"x","drawerIcons":7,"tiles":["RAM","NOPE"]}""")
        assertEquals("amber", s.paletteId); assertEquals(emptyList<String>(), s.dock)
        assertEquals(0.86f, s.tileAlpha); assertEquals(true, s.drawerIcons); assertEquals(listOf(TileId.RAM, TileId.CLAUDE), s.tiles)
    }

    @Test fun clampsAndDedupes() {
        val s = decodeSettings("""{"tileAlpha":9,"dock":["a","a","b","c","d","e","f"]}""")
        assertEquals(1f, s.tileAlpha); assertEquals(listOf("a", "b", "c", "d", "e"), s.dock)
    }

    @Test fun pruneDropsUninstalledDockAndHidden() {
        val s = RootdSettings(dock = listOf("a", "gone", "b"), hidden = setOf("gone", "b")).withDockPruned(setOf("a", "b"))
        assertEquals(listOf("a", "b"), s.dock); assertEquals(setOf("b"), s.hidden)
    }

    @Test fun toggleDockAddsRemovesAndStopsAtFive() {
        var s = RootdSettings().toggleDock("a"); assertEquals(listOf("a"), s.dock)
        s = s.toggleDock("a"); assertEquals(emptyList<String>(), s.dock)
        s = RootdSettings(dock = listOf("1", "2", "3", "4", "5")).toggleDock("6"); assertEquals(5, s.dock.size)
    }

    @Test fun moveDockSwapsAndClampsAtEnds() {
        val s = RootdSettings(dock = listOf("a", "b", "c"))
        assertEquals(listOf("b", "a", "c"), s.moveDock("b", -1).dock)
        assertEquals(listOf("a", "c", "b"), s.moveDock("b", 1).dock)
        assertEquals(s, s.moveDock("a", -1)); assertEquals(s, s.moveDock("c", 1)); assertEquals(s, s.moveDock("x", 1))
    }

    @Test fun moveDockToInsertsAtTheDropPlace() {
        val s = RootdSettings(dock = listOf("a", "b", "c", "d", "e"))
        assertEquals(listOf("b", "c", "d", "a", "e"), s.moveDockTo("a", 3).dock)
        assertEquals(listOf("e", "a", "b", "c", "d"), s.moveDockTo("e", 0).dock)
        assertEquals(listOf("a", "c", "b", "d", "e"), s.moveDockTo("c", 1).dock)
        assertEquals(s, s.moveDockTo("b", 1))
    }

    @Test fun moveDockToClampsAndIgnoresUnknownKeys() {
        val s = RootdSettings(dock = listOf("a", "b", "c"))
        assertEquals(listOf("b", "c", "a"), s.moveDockTo("a", 9).dock)
        assertEquals(listOf("c", "a", "b"), s.moveDockTo("c", -2).dock)
        assertEquals(s, s.moveDockTo("x", 0))
    }

    @Test fun moveTileSwapsAndClampsAtEnds() {
        val s = RootdSettings(tiles = listOf(TileId.CLOCK, TileId.RAM, TileId.DATE))
        assertEquals(listOf(TileId.RAM, TileId.CLOCK, TileId.DATE), s.moveTile(TileId.RAM, -1).tiles)
        assertEquals(listOf(TileId.CLOCK, TileId.DATE, TileId.RAM), s.moveTile(TileId.RAM, 1).tiles)
        assertEquals(s, s.moveTile(TileId.CLOCK, -1)); assertEquals(s, s.moveTile(TileId.DATE, 1))
        assertEquals(s, s.moveTile(TileId.WEATHER, 1))
    }

    @Test fun toggleTileRemovesOrAppends() {
        val s = RootdSettings(tiles = listOf(TileId.CLOCK, TileId.RAM))
        assertEquals(listOf(TileId.CLOCK), s.toggleTile(TileId.RAM).tiles)
        assertEquals(listOf(TileId.CLOCK, TileId.RAM, TileId.DATE), s.toggleTile(TileId.DATE).tiles)
    }

    @Test fun unhideRemovesOnlyThatKey() {
        val s = RootdSettings(hidden = setOf("a", "b")).unhide("a")
        assertEquals(setOf("b"), s.hidden)
        assertEquals(s, s.unhide("zzz"))
    }

    @Test fun tintIconsDefaultsOnAndRoundTrips() {
        assertEquals(true, RootdSettings().tintIcons)
        val s = RootdSettings(tintIcons = false)
        assertEquals(s, decodeSettings(encodeSettings(s)))
    }

    @Test fun tintIconsIsTolerant() {
        assertEquals(true, decodeSettings("""{"paletteId":"amber"}""").tintIcons)
        assertEquals(true, decodeSettings("""{"tintIcons":"no"}""").tintIcons)
        assertEquals(true, decodeSettings("""{"tintIcons":0}""").tintIcons)
        assertEquals(false, decodeSettings("""{"tintIcons":false}""").tintIcons)
    }

    @Test fun backgroundModeDefaultsToPresetAndRoundTrips() {
        assertEquals(BackgroundMode.PRESET, RootdSettings().backgroundMode)
        for (m in BackgroundMode.values()) {
            val s = RootdSettings(backgroundMode = m)
            assertEquals(s, decodeSettings(encodeSettings(s)))
        }
        assertEquals(true, encodeSettings(RootdSettings(backgroundMode = BackgroundMode.OLED)).contains("\"backgroundMode\":\"oled\""))
    }

    @Test fun backgroundModeUnknownOrMissingIsPreset() {
        assertEquals(BackgroundMode.PRESET, decodeSettings("""{"backgroundMode":"plaid"}""").backgroundMode)
        assertEquals(BackgroundMode.PRESET, decodeSettings("""{"backgroundMode":3}""").backgroundMode)
        assertEquals(BackgroundMode.PRESET, decodeSettings("""{"paletteId":"amber"}""").backgroundMode)
        assertEquals(BackgroundMode.ANTHRACITE, decodeSettings("""{"backgroundMode":"anthracite"}""").backgroundMode)
    }

    @Test fun defaultsShowClaudeLastAndPinThreeFolders() {
        val d = RootdSettings()
        assertEquals(TileId.CLAUDE, d.tiles.last())
        assertEquals(
            listOf(
                "p:/data/data/com.termux/files/home/sanctumd",
                "p:/data/data/com.termux/files/home/glyphsmith",
                "p:/data/data/com.termux/files/home/flaresmith",
            ),
            d.claudePins,
        )
    }

    @Test fun oldDocumentGainsClaudeTileOnceAtTheEnd() {
        val old = decodeSettings("""{"tiles":["RAM","CLOCK"]}""")
        assertEquals(listOf(TileId.RAM, TileId.CLOCK, TileId.CLAUDE), old.tiles)
        assertEquals(true, old.claudeTileOffered)
        val again = decodeSettings(encodeSettings(old.toggleTile(TileId.CLAUDE)))
        assertEquals(listOf(TileId.RAM, TileId.CLOCK), again.tiles)
        assertEquals(listOf(TileId.RAM, TileId.CLOCK, TileId.CLAUDE), decodeSettings("""{"tiles":["RAM","CLOCK","CLAUDE"]}""").tiles)
    }

    @Test fun documentWithFlagKeepsOwnersChoice() {
        val s = decodeSettings("""{"tiles":["RAM"],"claudeTileOffered":true}""")
        assertEquals(listOf(TileId.RAM), s.tiles)
    }

    @Test fun pinsRoundTripAndTolerateGarbage() {
        val s = RootdSettings(claudePins = listOf("s:abc", "p:/x/y"))
        assertEquals(s, decodeSettings(encodeSettings(s)))
        assertEquals(DEFAULT_CLAUDE_PINS, decodeSettings("""{"claudePins":"oops"}""").claudePins)
        assertEquals(listOf("a"), decodeSettings("""{"claudePins":["a",3,"a"]}""").claudePins)
        assertEquals(emptyList<String>(), decodeSettings("""{"claudePins":[]}""").claudePins)
    }

    @Test fun toggleClaudePinAddsAtEndAndRemoves() {
        val s = RootdSettings(claudePins = listOf("p:/a"))
        assertEquals(listOf("p:/a", "s:1"), s.toggleClaudePin("s:1").claudePins)
        assertEquals(emptyList<String>(), s.toggleClaudePin("p:/a").claudePins)
    }

    @Test fun pinnedFoldersAreTheProjectKeysWithoutPrefix() {
        val s = RootdSettings(claudePins = listOf("p:/a", "s:1", "p:/b"))
        assertEquals(listOf("/a", "/b"), s.pinnedFolders())
    }

    @Test fun newsDefaultsWhenTheKeysAreMissing() {
        val s = decodeSettings("""{"paletteId":"amber"}""")
        assertEquals(true, s.newsEnabled)
        assertEquals(DEFAULT_NEWS_SOURCES, s.newsSources)
        assertEquals(21, s.newsSources.size)
        assertEquals("all", s.newsTopic)
    }

    @Test fun newsRoundTripWithDisabledDefaultAndCustomSource() {
        val custom = (newSource("Mein Blog", "zeug", "https://blog.example/feed", DEFAULT_NEWS_SOURCES) as NewSourceResult.Added).source
        val sources = DEFAULT_NEWS_SOURCES.map { if (it.id == "spiegel") it.copy(enabled = false) else it } + custom
        val s = RootdSettings(newsEnabled = false, newsSources = sources, newsTopic = "tech")
        assertEquals(s, decodeSettings(encodeSettings(s)))
    }

    @Test fun newsMissingDefaultIsAppendedRemovedCustomStaysRemoved() {
        val keep = DEFAULT_NEWS_SOURCES.filter { it.id != "gamestar" }.map { if (it.id == "heise") it.copy(enabled = false) else it }
        val custom = (newSource("Mein Blog", "zeug", "https://blog.example/feed", DEFAULT_NEWS_SOURCES) as NewSourceResult.Added).source
        val stored = encodeSettings(RootdSettings(newsSources = keep + custom))
        val s = decodeSettings(stored)
        assertEquals(keep.map { it.id } + custom.id + "gamestar", s.newsSources.map { it.id })
        assertEquals(false, s.newsSources.first { it.id == "heise" }.enabled)
        val withoutCustom = decodeSettings(encodeSettings(s.copy(newsSources = s.newsSources - custom)))
        assertEquals(false, withoutCustom.newsSources.any { it.custom })
    }

    @Test fun newsDefaultsTakeTheirAddressFromTheCurrentTable() {
        val stored = """{"newsSources":[{"id":"heise","name":"old","topic":"welt","url":"https://old.example/feed","enabled":false}]}"""
        val heise = decodeSettings(stored).newsSources.first { it.id == "heise" }
        assertEquals(DEFAULT_NEWS_SOURCES.first { it.id == "heise" }.copy(enabled = false), heise)
    }

    @Test fun newsGarbageGivesDefaults() {
        for (v in listOf("\"oops\"", "7", "{}", "null", "[1,\"x\",{\"id\":\"c1\",\"custom\":true,\"url\":\"ftp://x\",\"name\":\"n\",\"topic\":\"t\"}]")) {
            val s = decodeSettings("""{"newsSources":$v,"newsEnabled":"yes","newsTopic":3}""")
            assertEquals(v, DEFAULT_NEWS_SOURCES, s.newsSources)
            assertEquals(true, s.newsEnabled); assertEquals("all", s.newsTopic)
        }
    }

    @Test fun newsDuplicateIdsAndNamelessCustomsAreDropped() {
        val stored = """{"newsSources":[
            {"id":"c1","custom":true,"name":"Eins","topic":"zeug","url":"https://eins.example/feed","enabled":false},
            {"id":"c1","custom":true,"name":"Doppelt","topic":"zeug","url":"https://zwei.example/feed"},
            {"id":"c2","custom":true,"name":" \n ","topic":"zeug","url":"https://drei.example/feed"},
            {"id":"c3","custom":true,"topic":"zeug","url":"https://vier.example/feed"},
            {"id":"c4","custom":true,"name":"Bunt\u0007\nName","topic":"Mein Thema","url":"https://fuenf.example/feed"},
            {"id":"heise","enabled":false},{"id":"heise","enabled":true},
            {"id":"weg","name":"Alt","topic":"tech","url":"https://alt.example/feed"}
        ]}"""
        val s = decodeSettings(stored)
        val customs = s.newsSources.filter { it.custom }
        assertEquals(listOf("c1", "c4"), customs.map { it.id })
        assertEquals(NewsSource("c1", "Eins", "zeug", "https://eins.example/feed", enabled = false, custom = true), customs[0])
        assertEquals("Bunt Name" to "mein-thema", customs[1].name to customs[1].topic)
        assertEquals(false, s.newsSources.first { it.id == "heise" }.enabled)
        assertEquals(21 + 2, s.newsSources.size)
    }

    @Test fun newsAtMostFortyCustomFeedsAreRead() {
        val customs = (1..45).map { NewsSource("c$it", "n$it", "x", "https://f$it.example/feed", custom = true) }
        val s = decodeSettings(encodeSettings(RootdSettings(newsSources = DEFAULT_NEWS_SOURCES + customs)))
        assertEquals((1..40).map { "c$it" }, s.newsSources.filter { it.custom }.map { it.id })
    }
}
