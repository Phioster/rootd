package org.phioster.rootd.core

import java.time.ZoneId
import java.time.ZonedDateTime
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BackupTest {
    private val zone = ZoneId.of("Europe/Berlin")

    private fun ms(y: Int, mo: Int, d: Int, h: Int, mi: Int): Long =
        ZonedDateTime.of(y, mo, d, h, mi, 0, 0, zone).toInstant().toEpochMilli()

    private val now = ms(2026, 12, 16, 15, 0)

    private val link = Target(TargetKind.LINK, name = "docs", label = "example.com", uri = "https://example.com/x")
    private val shortcut = Target(
        TargetKind.SHORTCUT, name = "mum", label = "Mum", pkg = "com.whatsapp", shortcutId = "abc",
        source = "whatsapp", word = "chat",
    )
    private val file = Target(TargetKind.FILE, name = "notes", label = "notes.txt", uri = "content://x/doc/2", mime = "text/plain")
    private val folder = Target(TargetKind.FOLDER, name = "pics", label = "Pictures", uri = "content://x/tree/1")

    private val feed = (newSource("myfeed", "tech", "https://example.com/feed.xml", DEFAULT_NEWS_SOURCES) as NewSourceResult.Added).source

    private fun fullBody() = StateBody(
        RootdSettings(
            paletteId = "japan neon",
            dock = listOf("a/A", "b/B", "c/C"),
            hidden = setOf("h/H1", "h/H2"),
            tiles = listOf(TileId.CLOCK, TargetTile(link.id), TileId.DATE),
            tileAlpha = 0.5f,
            doubleTapLocks = false,
            claudeFolders = DEFAULT_CLAUDE_FOLDERS + "/data/data/com.termux/files/home/extra",
            newsSources = listOf(DEFAULT_NEWS_SOURCES[0].copy(enabled = false)) + DEFAULT_NEWS_SOURCES.drop(1) + feed,
            targets = listOf(shortcut, link, file, folder),
        ),
        HomeLayout(
            listOf(
                AppItem(1, 0, 0, 0, "a/A"), AppItem(2, 0, 1, 0, "b/B"),
                WidgetItem(3, 0, 0, 1, 2, 2, 17, "p/W"),
                AppItem(4, 1, 0, 0, "c/C"), WidgetItem(5, 1, 1, 1, 3, 2, 18, "p/V"),
            ),
            nextId = 40,
        ),
    )

    private fun apps(n: Int) = HomeLayout((1..n).map { AppItem(it.toLong(), 0, it % 4, it / 4, "a/A$it") }, n + 1L)

    private fun doc(settings: Any? = JSONObject(encodeSettings(RootdSettings())), layout: Any? = JSONObject(encodeLayout(HomeLayout())),
                    code: Any? = 8, marker: Any? = "state") = JSONObject().apply {
        if (marker != null) put("rootd", marker)
        put("format", 1); put("kind", "auto"); put("at", 1L); put("version", "0.6.0")
        if (code != null) put("code", code)
        if (settings != null) put("settings", settings)
        if (layout != null) put("layout", layout)
    }.toString()

    private fun meta(at: Long, kind: StateKind = StateKind.AUTO) = StateMeta(at, kind)

    // --- file names

    @Test fun fileNameAndParseRoundTrip() {
        assertEquals("state-1765890000000-auto.json", StateMeta(1765890000000, StateKind.AUTO).fileName)
        for (k in StateKind.values()) {
            val m = StateMeta(1765890000000, k)
            assertEquals(m, parseStateFileName(m.fileName))
        }
        assertEquals("state-5-saved.json", StateMeta(5, StateKind.SAVED).fileName)
        assertEquals("state-5-before.json", StateMeta(5, StateKind.BEFORE_RESTORE).fileName)
    }

    @Test fun badFileNamesAreNull() {
        for (n in listOf("state-12-x.json", "state--auto.json", "state-12-auto.json.tmp", "notes.txt", "state-99999999999999999999-auto.json"))
            assertNull(n, parseStateFileName(n))
    }

    // --- the document

    @Test fun stateRoundTripIsLossless() {
        val body = fullBody()
        val text = encodeState(body, StateKind.BEFORE_RESTORE, now, "0.6.0", 8)
        assertEquals(StateCheck.Ok(body), checkState(text, 8))
        assertTrue(text.contains("\"rootd\":\"state\""))
        assertTrue(text.contains("\"kind\":\"before\""))
        assertTrue(text.contains("\"version\":\"0.6.0\""))
        assertTrue(text.contains("\"code\":8"))
    }

    @Test fun olderStateLoadsWithDefaults() {
        val old = JSONObject(encodeSettings(RootdSettings(paletteId = "japan neon"))).apply { remove("targets"); remove("newsHideAds") }
        val r = checkState(doc(settings = old, code = 7), 8) as StateCheck.Ok
        assertEquals("japan neon", r.body.settings.paletteId)
        assertEquals(emptyList<Target>(), r.body.settings.targets)
        assertEquals(RootdSettings().newsHideAds, r.body.settings.newsHideAds)
        assertTrue(checkState(doc(code = null), 8) is StateCheck.Ok)
    }

    @Test fun newerStateIsRefused() {
        assertEquals(StateCheck.Newer, checkState(doc(code = 9), 8))
        assertEquals(StateCheck.Newer, checkState(doc(code = 999), 8))
        assertEquals(StateCheck.Newer, checkState(doc(settings = "garbage", code = 9), 8))
        assertTrue(checkState(doc(code = 8), 8) is StateCheck.Ok)
    }

    @Test fun notAStateCases() {
        val half = encodeState(fullBody(), StateKind.AUTO, now, "0.6.0", 8).let { it.substring(0, it.length / 2) }
        val random = String(ByteArray(2000).also { java.util.Random(1).nextBytes(it) }, Charsets.ISO_8859_1)
        val cases = listOf(
            null, "", "  ", "[]", "{}",
            doc(marker = "other"), doc(marker = null),
            doc(settings = "x"), doc(layout = null), doc(layout = "x"),
            doc(settings = null),
            """{"paletteId":"matrix"}""",
            random, "[".repeat(100_000), half,
        )
        for (c in cases) assertEquals(c?.take(40), StateCheck.NotAState, checkState(c, 8))
    }

    @Test fun hostileEntriesAreDropped() {
        val s = JSONObject(encodeSettings(RootdSettings())).apply {
            put("targets", JSONArray().apply {
                put(JSONObject().put("kind", "LINK").put("name", "bad").put("uri", "javascript:alert(1)"))
                put(JSONObject().put("kind", "LINK").put("name", "ok").put("uri", "https://example.com/x"))
            })
            put("tiles", JSONArray(listOf("CLOCK", "t:nowhere")))
        }
        val r = checkState(doc(settings = s), 8) as StateCheck.Ok
        assertEquals(listOf("ok"), r.body.settings.targets.map { it.name })
        assertEquals(listOf<Tile>(TileId.CLOCK), r.body.settings.tiles)
    }

    @Test fun importedItemsWithOverflowingPlacesAreDropped() {
        val good = WidgetItem(3, 0, 1, 1, 2, 2, 9, "w.x/.W")
        val hostile = HomeLayout(
            listOf(
                WidgetItem(1, 0, 2147483000, 0, 2000, 1, 7, "w.x/.W"),
                WidgetItem(2, 0, 0, 2147483000, 1, 2000, 8, "w.x/.W"),
                WidgetItem(4, -1, -1, -1, -1, -1, 10, "w.x/.W"),
                good,
            ),
            5,
        )
        val r = checkState(encodeState(StateBody(RootdSettings(), hostile), StateKind.SAVED, now, "0.6.0", 8), 8) as StateCheck.Ok
        assertEquals(listOf<GridItem>(good), r.body.layout.items)
    }

    @Test fun validLayoutDecodesIdentically() {
        val l = HomeLayout(
            listOf(
                AppItem(1, 0, 3, 7, "a/.A"),
                WidgetItem(2, 1, 0, 0, 4, 8, 11, "w.x/.W"),
                WidgetItem(3, 1, 1, 8, 2, 1, -1, "w.x/.V"),
            ),
            4,
        )
        val r = checkState(encodeState(StateBody(RootdSettings(), l), StateKind.AUTO, now, "0.6.0", 8), 8) as StateCheck.Ok
        assertEquals(l, r.body.layout)
    }

    @Test fun hugeLayoutIsCutToTheFirst500() {
        val text = encodeState(StateBody(RootdSettings(), apps(30_000)), StateKind.AUTO, now, "0.6.0", 8)
        val r = checkState(text, 8) as StateCheck.Ok
        assertEquals(MAX_STATE_ITEMS, r.body.layout.items.size)
        assertEquals((1L..500L).toList(), r.body.layout.items.map { it.id })
        assertEquals(30_001L, r.body.layout.nextId)
    }

    @Test fun aboutOneMegabyteDecodes() {
        val text = encodeState(StateBody(RootdSettings(), apps(14_000)), StateKind.AUTO, now, "0.6.0", 8)
        assertTrue(text.length in 500_000..MAX_STATE_BYTES)
        assertTrue(checkState(text, 8) is StateCheck.Ok)
    }

    @Test fun checkLines() {
        assertEquals("made by a newer version", stateCheckLine(StateCheck.Newer))
        assertEquals("not a rootd backup", stateCheckLine(StateCheck.NotAState))
        assertNull(stateCheckLine(StateCheck.Ok(fullBody())))
    }

    // --- retention

    @Test fun expiredAutosKeepTheNewest7() {
        val metas = (1L..9L).map { meta(it) }
        assertEquals(setOf(meta(1), meta(2)), expiredStates(metas).toSet())
        assertEquals(2, expiredStates(metas).size)
    }

    @Test fun expiredBeforesKeepTheNewest3() {
        val metas = (1L..5L).map { meta(it, StateKind.BEFORE_RESTORE) }
        assertEquals(setOf(meta(1, StateKind.BEFORE_RESTORE), meta(2, StateKind.BEFORE_RESTORE)), expiredStates(metas).toSet())
    }

    @Test fun savedNeverExpire() {
        assertTrue(expiredStates((1L..25L).map { meta(it, StateKind.SAVED) }).isEmpty())
    }

    @Test fun mixAppliesEachRuleToItsKind() {
        val metas = (1L..8L).map { meta(it) } + (11L..14L).map { meta(it, StateKind.BEFORE_RESTORE) } +
            (21L..45L).map { meta(it, StateKind.SAVED) }
        assertEquals(setOf(meta(1), meta(11, StateKind.BEFORE_RESTORE)), expiredStates(metas).toSet())
    }

    @Test fun savedFullAtTwenty() {
        assertFalse(savedFull((1L..19L).map { meta(it, StateKind.SAVED) }))
        assertTrue(savedFull((1L..20L).map { meta(it, StateKind.SAVED) }))
        assertFalse(savedFull((1L..30L).map { meta(it) }))
    }

    // --- the day rule

    private val a = fullBody()
    private val b = StateBody(RootdSettings(paletteId = "other"), HomeLayout())

    @Test fun autoSaveDueCases() {
        assertTrue(autoSaveDue(emptyList(), null, a, now, zone))
        assertFalse(autoSaveDue(listOf(meta(ms(2026, 12, 16, 0, 10))), b, a, now, zone))
        assertTrue(autoSaveDue(listOf(meta(ms(2026, 12, 15, 23, 59))), b, a, ms(2026, 12, 16, 0, 1), zone))
        assertTrue(autoSaveDue(listOf(meta(ms(2026, 12, 16, 9, 0), StateKind.SAVED)), b, a, now, zone))
        assertFalse(autoSaveDue(emptyList(), a, a, now, zone))
        assertTrue(autoSaveDue(listOf(meta(ms(2026, 12, 15, 9, 0))), null, a, now, zone))
        assertTrue(autoSaveDue(listOf(meta(ms(2026, 12, 17, 9, 0))), b, a, now, zone))
    }

    // --- labels

    @Test fun timeLabels() {
        assertEquals("today 14:02", stateTimeLabel(ms(2026, 12, 16, 14, 2), now, zone))
        assertEquals("yesterday 18:40", stateTimeLabel(ms(2026, 12, 15, 18, 40), now, zone))
        assertEquals("mon 14 dec", stateTimeLabel(ms(2026, 12, 14, 9, 31), now, zone))
        assertEquals("today 00:00", stateTimeLabel(ms(2026, 12, 16, 0, 0), now, zone))
        assertEquals("yesterday 23:59", stateTimeLabel(ms(2026, 12, 15, 23, 59), now, zone))
        assertEquals("sun 14 dec", stateTimeLabel(ms(2025, 12, 14, 9, 0), now, zone))
        assertEquals("thu 17 dec", stateTimeLabel(ms(2026, 12, 17, 9, 0), now, zone))
    }

    @Test fun exportName() {
        assertEquals("rootd-backup-2026-12-16.json", exportFileName(now, zone))
        assertEquals("rootd-backup-2026-12-16.json", exportFileName(ms(2026, 12, 16, 23, 30), zone))
    }

    @Test fun summaries() {
        assertEquals("none", backupSummary(0))
        assertEquals("1 state", backupSummary(1))
        assertEquals("5 states", backupSummary(5))
        assertEquals(
            "5 states",
            sectionSummary(SettingsSection.BACKUP, RootdSettings(), "Japan Neon", HomeLayout(), true, "0.6.0", stateCount = 5),
        )
    }

    @Test fun kindLabels() {
        assertEquals(listOf("auto", "saved by you", "before restore"), StateKind.values().map { it.label })
    }
}
