package org.phioster.rootd.core

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TargetsTest {
    private fun shortcut(pkg: String = "com.whatsapp", sid: String = "abc", name: String = "", added: Boolean = false, word: String = "chat") =
        Target(TargetKind.SHORTCUT, name = name, label = "Mama", pkg = pkg, shortcutId = sid, source = "whatsapp", word = word, added = added)

    private fun link(url: String = "https://example.org/a", name: String = "fahrplan") =
        Target(TargetKind.LINK, name = name, label = linkLabel(url), uri = url)

    private fun file(uri: String = "content://docs/f1") = Target(TargetKind.FILE, "movie", "movie.mp4", uri = uri, mime = "video/mp4")
    private fun folder(uri: String = "content://docs/tree/x") = Target(TargetKind.FOLDER, "pics", "pics", uri = uri)

    /** At most 6 target tiles, each with an entry, no idle shortcut entry, at most 100 entries, no repeated tile. */
    private fun inv(s: RootdSettings): RootdSettings {
        val tt = s.tiles.filterIsInstance<TargetTile>()
        assertTrue(tt.size <= MAX_TARGET_TILES)
        assertTrue(tt.all { s.target(it.targetId) != null })
        assertEquals(s.tiles.distinct(), s.tiles)
        assertTrue(s.targets.none { it.kind == TargetKind.SHORTCUT && it.name.isEmpty() && !it.added && !s.isTargetTiled(it.id) })
        assertTrue(s.targets.size <= MAX_TARGETS)
        return s
    }

    // --- cleaning

    @Test fun cleanLabelFoldsWhitespaceAndTrims() {
        assertEquals("Mama ❤ Handy", cleanLabel("  Mama \n ❤\t Handy "))
    }

    @Test fun cleanLabelRemovesControlAndBidiCharacters() {
        val bad = "‮⁦⁧⁨⁩‎‏\u0000\u0001\u001F\u007F\u0080\u009F"
        assertEquals("ab", cleanLabel("a${bad}b"))
        assertEquals("", cleanLabel(bad))
        assertEquals("", cleanLabel(null))
        assertEquals("", cleanLabel(""))
    }

    @Test fun cleanLabelCutsHugeInputFastOnACodePoint() {
        val long = "a".repeat(50_000)
        val t0 = System.nanoTime()
        val out = cleanLabel(long)
        assertTrue((System.nanoTime() - t0) / 1_000_000 < 5_000)
        assertEquals(MAX_LABEL, out.codePointCount(0, out.length))
        val emoji = "a".repeat(MAX_LABEL - 1) + "😀" + "b".repeat(100)
        val cut = cleanLabel(emoji, MAX_LABEL - 1)
        assertEquals("a".repeat(MAX_LABEL - 1), cut)
        val withEmoji = cleanLabel("😀".repeat(100), 5)
        assertEquals(5, withEmoji.codePointCount(0, withEmoji.length))
        assertEquals("😀".repeat(5), withEmoji)
    }

    @Test fun cleanNameCutsAt24() {
        assertEquals(24, cleanName("x".repeat(5000)).length)
    }

    @Test fun sourceLabelRules() {
        assertEquals("whatsapp", sourceLabel("WhatsApp", "com.whatsapp"))
        assertEquals("youtube morph…", sourceLabel("YouTube Morphe Extended", "x.y"))
        assertEquals(14, sourceLabel("YouTube Morphe Extended", "x.y").length)
        assertEquals("music", sourceLabel(null, "com.spotify.music"))
        assertEquals("music", sourceLabel("  ‮ ", "com.spotify.music"))
    }

    @Test fun validPackageRules() {
        assertTrue(validPackage("com.whatsapp"))
        assertTrue(validPackage("a_b.C1"))
        assertFalse(validPackage("a b"))
        assertFalse(validPackage(""))
        assertFalse(validPackage(null))
        assertFalse(validPackage("a".repeat(201)))
        assertFalse(validPackage("com.a\n"))
    }

    // --- link rules

    @Test fun checkLinkAddsHttpsWhenNoScheme() {
        assertEquals(LinkCheck.Ok("https://example.org/a"), checkLink("example.org/a"))
        assertEquals(LinkCheck.Ok("http://nas.local:8080/x"), checkLink("nas.local:8080/x"))
        assertEquals(LinkCheck.Ok("http://192.168.1.5:8080"), checkLink("192.168.1.5:8080"))
        assertEquals(LinkCheck.Ok("http://x.y"), checkLink("HTTP://x.y"))
    }

    @Test fun checkLinkKeepsOtherSchemes() {
        for (l in listOf("tel:+4923112345", "mailto:a@b.c", "geo:0,0?q=kamen", "spotify:playlist:abc", "obsidian://open?vault=x"))
            assertEquals(l, LinkCheck.Ok(l), checkLink(l))
    }

    @Test fun checkLinkForbidsDangerousSchemes() {
        for (l in listOf(
            "javascript:alert(1)", "JAVASCRIPT:x", "javascript:1", "file:///sdcard/a", "content://x/y", "intent://x#Intent;end",
            "android-app://x", "data:text/html,x", "blob:x", "about:blank", "vbscript:x",
        )) assertEquals(l, LinkCheck.Forbidden, checkLink(l))
    }

    @Test fun checkLinkForbidsWhitespaceAndControl() {
        assertEquals(LinkCheck.Spaces, checkLink("a b"))
        assertEquals(LinkCheck.Spaces, checkLink("example.org/a\nb"))
        assertEquals(LinkCheck.Spaces, checkLink("example.org/a\u0000b"))
    }

    @Test fun checkLinkEmptyAndTooLong() {
        assertEquals(LinkCheck.Empty, checkLink(""))
        assertEquals(LinkCheck.Empty, checkLink("   \n"))
        assertEquals(LinkCheck.TooLong, checkLink("https://a.b/" + "x".repeat(2001 - 12)))
        assertTrue(checkLink("https://a.b/" + "x".repeat(2000 - 12)) is LinkCheck.Ok)
    }

    @Test fun linkLabelIsHostOrScheme() {
        assertEquals("bahn.de", linkLabel("https://www.bahn.de/x"))
        assertEquals("nas.local", linkLabel("https://nas.local:8080/x"))
        assertEquals("tel", linkLabel("tel:+49231"))
        assertEquals("spotify", linkLabel("spotify:playlist:abc"))
    }

    @Test fun fileBaseNameDropsExtension() {
        assertEquals("Urlaub 2026", fileBaseName("Urlaub 2026.mp4"))
        assertEquals("file", fileBaseName(null))
        assertEquals("file", fileBaseName("  "))
        assertEquals("file", fileBaseName("‮"))
        assertEquals("archive.tar", fileBaseName("archive.tar.gz"))
        assertEquals(".bashrc", fileBaseName(".bashrc"))
    }

    // --- ids and tags

    @Test fun targetIds() {
        assertEquals("s:com.whatsapp/abc", shortcut().id)
        val a = link("https://a.b/1"); val b = link("https://a.b/2")
        assertTrue(Regex("l:[0-9a-f]{12}").matches(a.id))
        assertEquals(a.id, link("https://a.b/1", name = "other").id)
        assertNotEquals(a.id, b.id)
        assertTrue(Regex("f:[0-9a-f]{12}").matches(file().id))
        assertTrue(Regex("d:[0-9a-f]{12}").matches(folder().id))
    }

    @Test fun shownIsNameElseLabel() {
        assertEquals("Mama", shortcut().shown)
        assertEquals("mum", shortcut(name = "mum").shown)
    }

    @Test fun tagsAndTileLabels() {
        assertEquals("whatsapp chat", targetTag(shortcut()))
        assertEquals("spotify", targetTag(Target(TargetKind.SHORTCUT, label = "x", pkg = "com.spotify.music", shortcutId = "s", source = "spotify")))
        assertEquals("link", targetTag(link())); assertEquals("file", targetTag(file())); assertEquals("folder", targetTag(folder()))
        assertEquals("whatsapp", targetTileLabel(shortcut()))
        assertEquals("link", targetTileLabel(link())); assertEquals("file", targetTileLabel(file())); assertEquals("folder", targetTileLabel(folder()))
    }

    // --- new targets

    @Test fun newLinkRefusals() {
        assertEquals(NewTarget.Refused("name and link needed"), newLink("", "a.b", emptyList()))
        assertEquals(NewTarget.Refused("name and link needed"), newLink("x", "  ", emptyList()))
        assertEquals(NewTarget.Refused("name and link needed"), newLink("‮", "a.b", emptyList()))
        assertEquals(NewTarget.Refused("this kind of link is not allowed"), newLink("x", "javascript:alert(1)", emptyList()))
        assertEquals(NewTarget.Refused("link too long"), newLink("x", "https://a.b/" + "x".repeat(2000), emptyList()))
        val first = (newLink("x", "a.b/c", emptyList()) as NewTarget.Added).target
        assertEquals(NewTarget.Refused("already there"), newLink("y", "a.b/c", listOf(first)))
        val full = (0 until 100).map { link("https://a.b/$it") }
        assertEquals(NewTarget.Refused("list is full (100)"), newLink("x", "https://new.org", full))
    }

    @Test fun newLinkSuccess() {
        val t = (newLink("  Fahr\nplan ", "www.bahn.de/x", emptyList()) as NewTarget.Added).target
        assertEquals(TargetKind.LINK, t.kind); assertEquals("Fahr plan", t.name)
        assertEquals("https://www.bahn.de/x", t.uri); assertEquals("bahn.de", t.label); assertEquals(linkLabel(t.uri), t.label)
    }

    @Test fun newDocumentRules() {
        assertEquals(NewTarget.Refused("could not add"), newDocument(TargetKind.FILE, "file:///x", "a.txt", "text/plain", emptyList()))
        assertEquals(NewTarget.Refused("could not add"), newDocument(TargetKind.FILE, "https://a.b", "a.txt", "text/plain", emptyList()))
        val f = (newDocument(TargetKind.FILE, "content://docs/1", "Urlaub 2026.mp4", "video/mp4", emptyList()) as NewTarget.Added).target
        assertEquals(TargetKind.FILE, f.kind); assertEquals("Urlaub 2026", f.name); assertEquals("Urlaub 2026.mp4", f.label); assertEquals("video/mp4", f.mime)
        val blankMime = (newDocument(TargetKind.FILE, "content://docs/2", "a.txt", " ", emptyList()) as NewTarget.Added).target
        assertEquals("*/*", blankMime.mime)
        val d = (newDocument(TargetKind.FOLDER, "content://docs/tree/3", null, null, emptyList()) as NewTarget.Added).target
        assertEquals(TargetKind.FOLDER, d.kind); assertEquals("folder", d.name)
        assertEquals(NewTarget.Refused("already there"), newDocument(TargetKind.FILE, "content://docs/1", "x", null, listOf(f)))
        val full = (0 until 100).map { link("https://a.b/$it") }
        assertEquals(NewTarget.Refused("list is full (100)"), newDocument(TargetKind.FILE, "content://docs/9", "x", null, full))
    }

    @Test fun pinLines() {
        assertEquals("added: mama", pinLine(PinOutcome.ADDED, "mama"))
        assertEquals("already there: mama", pinLine(PinOutcome.ALREADY, "mama"))
        assertEquals("could not add", pinLine(PinOutcome.INVALID, "mama"))
        assertEquals("list is full (100)", pinLine(PinOutcome.FULL, "mama"))
        assertEquals("widgets: long press on the home screen", pinLine(PinOutcome.WIDGET, "mama"))
    }

    // --- settings operations

    @Test fun nameTargetCreatesAndRemovesAnEntry() {
        val sc = shortcut()
        val named = RootdSettings().nameTarget(sc, "  mama ")
        assertEquals("mama", named.target(sc.id)?.name)
        assertEquals(1, named.targets.size)
        val cleared = named.nameTarget(sc, "")
        assertNull(cleared.target(sc.id)); assertTrue(cleared.targets.isEmpty())
    }

    @Test fun nameTargetKeepsEntryHeldByTileOrPin() {
        val sc = shortcut()
        val tiled = RootdSettings().nameTarget(sc, "mama").toggleTargetTile(sc).nameTarget(sc, "")
        assertEquals("", tiled.target(sc.id)?.name)
        val added = RootdSettings().addTarget(shortcut(added = true)).nameTarget(sc, "x").nameTarget(sc, "")
        assertEquals(1, added.targets.size)
    }

    @Test fun nameTargetBlankOnLinkKeepsOldName() {
        val l = link()
        val s = RootdSettings().addTarget(l)
        assertEquals("fahrplan", s.nameTarget(l, " ").target(l.id)?.name)
        assertEquals("zug", s.nameTarget(l, "zug").target(l.id)?.name)
    }

    @Test fun addTargetRules() {
        val l = link()
        val s = RootdSettings().addTarget(l)
        assertEquals(s, s.addTarget(l.copy(name = "other")))
        var full = RootdSettings()
        for (i in 0 until 100) full = full.addTarget(link("https://a.b/$i"))
        assertEquals(100, full.targets.size)
        assertEquals(full, full.addTarget(link("https://new.org")))
    }

    @Test fun toggleTargetTileAppendsAndRemoves() {
        val l = link()
        val on = RootdSettings().toggleTargetTile(l)
        assertEquals(TargetTile(l.id), on.tiles.last())
        assertEquals(RootdSettings().tiles.size + 1, on.tiles.size)
        assertTrue(on.isTargetTiled(l.id))
        val off = on.toggleTargetTile(l)
        assertEquals(RootdSettings().tiles, off.tiles); assertFalse(off.isTargetTiled(l.id))
        assertEquals(l.id, off.targets.single().id) // an owner-named link stays
    }

    @Test fun untilingAnUnnamedShortcutDropsItsEntry() {
        val sc = shortcut()
        val on = RootdSettings().toggleTargetTile(sc)
        assertEquals(1, on.targets.size)
        assertTrue(on.toggleTargetTile(sc).targets.isEmpty())
        val kept = RootdSettings().addTarget(shortcut(added = true)).toggleTargetTile(sc).toggleTargetTile(sc)
        assertEquals(1, kept.targets.size)
    }

    @Test fun seventhTargetTileIsRefused() {
        var s = RootdSettings()
        for (i in 0 until 6) s = s.toggleTargetTile(link("https://a.b/$i"))
        assertEquals(6, s.tiles.count { it is TargetTile })
        assertEquals(s, s.toggleTargetTile(link("https://a.b/7")))
    }

    @Test fun toggleTargetTileRefusedWhenListFull() {
        var s = RootdSettings()
        for (i in 0 until 100) s = s.addTarget(link("https://a.b/$i"))
        assertEquals(s, s.toggleTargetTile(shortcut()))
    }

    @Test fun removeTargetDropsEntryAndTile() {
        val l = link()
        val s = RootdSettings().toggleTargetTile(l).removeTarget(l.id)
        assertTrue(s.targets.isEmpty()); assertEquals(RootdSettings().tiles, s.tiles)
        assertEquals(s, s.removeTarget("nope"))
    }

    @Test fun pinnedShortcutIdsGroupByPackage() {
        val s = RootdSettings().addTarget(shortcut("com.a", "1", added = true)).addTarget(shortcut("com.b", "2", added = true)).addTarget(shortcut("com.a", "3", added = true))
            .addTarget(link()).addTarget(file()).addTarget(folder())
        assertEquals(mapOf("com.a" to listOf("1", "3"), "com.b" to listOf("2")), s.pinnedShortcutIds())
    }

    @Test fun moveAndToggleTileAcceptTargetTiles() {
        val l = link()
        val s = RootdSettings(tiles = listOf(TileId.CLOCK, TileId.DATE)).toggleTargetTile(l)
        assertEquals(listOf<Tile>(TileId.CLOCK, TargetTile(l.id), TileId.DATE), s.moveTile(TargetTile(l.id), -1).tiles)
        assertEquals(listOf<Tile>(TileId.CLOCK, TileId.DATE), s.toggleTile(TargetTile(l.id)).tiles)
        assertEquals(listOf<Tile>(TileId.CLOCK, TargetTile(l.id), TileId.RAM), s.toggleTile(TileId.DATE).toggleTile(TileId.RAM).tiles)
    }

    // --- codec

    private fun allKinds(): RootdSettings {
        val l = link()
        return RootdSettings(tiles = listOf(TileId.CLOCK, TileId.DATE))
            .addTarget(shortcut(name = "mama", added = true)).addTarget(l).addTarget(file()).addTarget(folder())
            .toggleTargetTile(l).let { it.copy(tiles = listOf(TileId.CLOCK, TargetTile(l.id), TileId.DATE)) }
    }

    @Test fun roundTripWithOneTargetOfEachKind() {
        val s = allKinds()
        assertEquals(inv(s), inv(decodeSettings(encodeSettings(s))))
        val tiles = JSONObject(encodeSettings(s)).getJSONArray("tiles")
        assertEquals("CLOCK", tiles.getString(0)); assertEquals("t:" + link().id, tiles.getString(1)); assertEquals("DATE", tiles.getString(2))
    }

    @Test fun oldFilesDecodeUnchanged() {
        val literals = listOf(
            """{"paletteId":"amber"}""",
            """{"tiles":["CLOCK","WEATHER"],"claudeTileOffered":true,"tileAlpha":0.72}""",
            """{"paletteId":"amber","dock":"oops","tileAlpha":"x","drawerIcons":7,"tiles":["RAM","NOPE"]}""",
            """{"tiles":["RAM","CLOCK"]}""",
            """{"tiles":["RAM","CLOCK","CLAUDE"]}""",
            """{"tiles":["RAM"],"claudeTileOffered":true}""",
        )
        val tiles = listOf(
            listOf<Tile>(TileId.CLOCK, TileId.DATE, TileId.WEATHER, TileId.BATTERY, TileId.RAM, TileId.STORAGE, TileId.CLAUDE),
            listOf<Tile>(TileId.CLOCK, TileId.WEATHER),
            listOf<Tile>(TileId.RAM, TileId.CLAUDE),
            listOf<Tile>(TileId.RAM, TileId.CLOCK, TileId.CLAUDE),
            listOf<Tile>(TileId.RAM, TileId.CLOCK, TileId.CLAUDE),
            listOf<Tile>(TileId.RAM),
        )
        literals.forEachIndexed { i, j ->
            val s = decodeSettings(j)
            assertEquals(j, emptyList<Target>(), s.targets); assertEquals(j, tiles[i], s.tiles)
        }
    }

    @Test fun downgradeSimulationKeepsFixedTilesInOrder() {
        val arr = JSONObject(encodeSettings(allKinds())).getJSONArray("tiles")
        val names = TileId.values().map { it.name }.toSet()
        val kept = (0 until arr.length()).map { arr.getString(it) }.filter { it in names }
        assertEquals(listOf("CLOCK", "DATE"), kept)
    }

    private fun decodeTargets(json: String) = decodeSettings("""{"claudeTileOffered":true,"tiles":["CLOCK"],"targets":$json}""")

    @Test fun hostileTargetsFieldTypes() {
        for (v in listOf("\"oops\"", "12", "{}", "null", "[1,\"a\",null,[]]"))
            assertEquals(v, emptyList<Target>(), decodeTargets(v).targets)
        assertEquals(RootdSettings().targets, decodeSettings("""{"targets":"${"x".repeat(5_000_000)}"}""").targets)
    }

    @Test fun tenThousandEntriesKeepTheFirstHundredValid() {
        val arr = JSONArray()
        for (i in 0 until 10_000) arr.put(JSONObject().put("kind", "LINK").put("name", "n$i").put("uri", "https://a.b/$i"))
        val s = decodeTargets(arr.toString())
        assertEquals(100, s.targets.size)
        assertEquals("https://a.b/0", s.targets.first().uri); assertEquals("https://a.b/99", s.targets.last().uri)
    }

    @Test fun badEntriesAreDroppedOneByOne() {
        val long = "x".repeat(201)
        val arr = JSONArray(
            """[
            {"kind":"X","name":"a","uri":"https://a.b"},
            {"kind":"SHORTCUT","name":"a","pkg":"a b","sid":"1"},
            {"kind":"SHORTCUT","name":"a","pkg":"com.a","sid":"$long"},
            {"kind":"SHORTCUT","name":"","pkg":"com.a","sid":"unnamed"},
            {"kind":"LINK","name":"j","uri":"javascript:alert(1)"},
            {"kind":"FILE","name":"f","uri":"file:///x"},
            {"kind":"LINK","name":"","uri":"https://noname.org"},
            {"kind":"LINK","name":"ok","uri":"https://ok.org"},
            {"kind":"SHORTCUT","name":"mama","pkg":"com.a","sid":"good"},
            "string", 7, null
            ]""",
        )
        val s = decodeTargets(arr.toString())
        assertEquals(listOf("ok", "mama"), s.targets.map { it.name })
    }

    @Test fun storedIdIsIgnoredAndRecomputed() {
        val s = decodeTargets("""[{"id":"s:evil/x","kind":"LINK","name":"a","uri":"https://a.b"}]""")
        assertEquals(link("https://a.b").id, s.targets.single().id)
    }

    @Test fun longNameIsCutAndDuplicatesKeepTheFirst() {
        val s = decodeTargets(
            """[{"kind":"LINK","name":"${"n".repeat(5000)}","uri":"https://a.b"},{"kind":"LINK","name":"second","uri":"https://a.b"}]""",
        )
        assertEquals(1, s.targets.size); assertEquals(24, s.targets.single().name.length)
    }

    @Test fun unnamedNotAddedShortcutWithoutTileIsDroppedButWithTileKept() {
        val e = """{"kind":"SHORTCUT","pkg":"com.a","sid":"1","label":"Mama"}"""
        assertTrue(decodeTargets("[$e]").targets.isEmpty())
        val kept = decodeSettings("""{"claudeTileOffered":true,"tiles":["CLOCK","t:s:com.a/1"],"targets":[$e]}""")
        assertEquals(1, kept.targets.size); assertEquals(listOf<Tile>(TileId.CLOCK, TargetTile("s:com.a/1")), kept.tiles)
        val added = decodeTargets("""[{"kind":"SHORTCUT","pkg":"com.a","sid":"1","added":true}]""")
        assertEquals(1, added.targets.size)
    }

    @Test fun unknownAndSeventhTargetTilesAreDropped() {
        val targets = (0 until 8).joinToString(",") { """{"kind":"LINK","name":"n$it","uri":"https://a.b/$it"}""" }
        val ids = (0 until 8).map { link("https://a.b/$it").id }
        val tiles = (listOf("\"CLOCK\"", "\"t:unknown\"", "\"t:l:000000000000\"") + ids.map { "\"t:$it\"" }).joinToString(",")
        val s = decodeSettings("""{"claudeTileOffered":true,"tiles":[$tiles],"targets":[$targets]}""")
        assertEquals(listOf<Tile>(TileId.CLOCK) + ids.take(6).map { TargetTile(it) }, s.tiles)
    }

    @Test fun duplicateTileIsDropped() {
        val l = link()
        val s = decodeSettings("""{"claudeTileOffered":true,"tiles":["t:${l.id}","CLOCK","t:${l.id}","CLOCK"],"targets":[{"kind":"LINK","name":"a","uri":"https://example.org/a"}]}""")
        assertEquals(listOf<Tile>(TargetTile(l.id), TileId.CLOCK), s.tiles)
    }

    @Test fun garbageDecodesFast() {
        val t0 = System.nanoTime()
        decodeSettings("""{"targets":[${"{\"kind\":\"FILE\",\"uri\":\"file:///x\"},".repeat(10_000)}7],"tiles":["t:a","t:b"]}""")
        decodeTargets("[" + "{\"kind\":\"LINK\",\"name\":\"a\",\"uri\":\"javascript:x\"},".repeat(10_000) + "7]")
        assertTrue((System.nanoTime() - t0) / 1_000_000 < 5_000)
    }

    // --- summary and row label

    @Test fun sectionSummaryShortcuts() {
        fun sum(s: RootdSettings) = sectionSummary(SettingsSection.SHORTCUTS, s, "x", HomeLayout(), true, "1")
        assertEquals("none", sum(RootdSettings()))
        assertEquals("1 own", sum(RootdSettings().addTarget(link())))
        var s = RootdSettings()
        for (i in 0 until 4) s = s.addTarget(link("https://a.b/$i"))
        assertEquals("4 own", sum(s))
        assertEquals(SettingsSection.DOCK, SettingsSection.values()[SettingsSection.SHORTCUTS.ordinal - 1])
    }

    @Test fun tileRowLabels() {
        val sc = shortcut(name = "mama"); val l = link()
        val s = RootdSettings().addTarget(sc).addTarget(l)
        assertEquals("clock", tileRowLabel(TileId.CLOCK, s))
        assertEquals("whatsapp: mama", tileRowLabel(TargetTile(sc.id), s))
        assertEquals("link: fahrplan", tileRowLabel(TargetTile(l.id), s))
    }

    // --- fix round 1

    @Test fun toggleTileOnTargetTileUsesTheSameChecks() {
        val sc = shortcut()
        assertEquals(RootdSettings(), RootdSettings().toggleTile(TargetTile(sc.id)))          // no entry: refused
        val on = RootdSettings().toggleTargetTile(sc)
        val off = inv(on.toggleTile(TargetTile(sc.id)))                                         // removal drops the idle entry
        assertTrue(off.targets.isEmpty()); assertTrue(off.pinnedShortcutIds().isEmpty())
        var s = RootdSettings()
        for (i in 0 until 7) s = s.addTarget(link("https://a.b/$i"))
        for (i in 0 until 7) s = inv(s.toggleTile(TargetTile(link("https://a.b/$i").id)))
        assertEquals(6, s.tiles.count { it is TargetTile })
        val again = s.toggleTile(TargetTile(link("https://a.b/0").id))
        assertEquals(5, inv(again).tiles.count { it is TargetTile })
    }

    @Test fun mutatorsKeepTheInvariant() {
        val sc = shortcut(); val l = link()
        inv(RootdSettings().nameTarget(sc, "x").nameTarget(sc, ""))
        inv(RootdSettings().toggleTargetTile(sc).toggleTargetTile(sc))
        inv(RootdSettings().toggleTargetTile(l).removeTarget(l.id))
        inv(RootdSettings().addTarget(sc).addTarget(l).toggleTargetTile(l))
        assertTrue(RootdSettings().addTarget(sc).targets.isEmpty())
    }

    @Test fun decodeCountsTilesAfterDistinctAndCut() {
        val targets = """[{"kind":"LINK","name":"a","uri":"https://a.b/A"},{"kind":"LINK","name":"b","uri":"https://a.b/B"}]"""
        val a = link("https://a.b/A").id; val b = link("https://a.b/B").id
        val tiles = (List(6) { "\"t:$a\"" } + "\"t:$b\"").joinToString(",")
        val s = inv(decodeSettings("""{"claudeTileOffered":true,"tiles":[$tiles],"targets":$targets}"""))
        assertEquals(listOf<Tile>(TargetTile(a), TargetTile(b)), s.tiles)
    }

    @Test fun decodeDropsIdleShortcutWhoseTileWasCut() {
        val entries = (0 until 7).joinToString(",") { """{"kind":"SHORTCUT","pkg":"com.a","sid":"$it","label":"x"}""" }
        val tiles = (0 until 7).joinToString(",") { "\"t:s:com.a/$it\"" }
        val s = inv(decodeSettings("""{"claudeTileOffered":true,"tiles":[$tiles],"targets":[$entries]}"""))
        assertEquals(6, s.targets.size); assertEquals(6, s.tiles.size)
    }

    @Test fun invisibleCharactersAreRemovedButEmojiSequencesStay() {
        assertEquals("ab", cleanLabel("a\u200B\u2060\uFEFF\u00ADb"))
        assertEquals("ab", cleanLabel("a\uD800b"))
        assertEquals("", cleanLabel("\u200B\uFEFF"))
        assertEquals("", cleanName("\u200B"))
        val heart = "\u2764\uFE0F"; val family = "\uD83D\uDC68\u200D\uD83D\uDC69\u200D\uD83D\uDC67"
        assertEquals(heart, cleanLabel(heart)); assertEquals(family, cleanLabel(family))
        assertEquals(heart, cleanName(heart)); assertEquals(family, cleanName(family))
        assertEquals(LinkCheck.Forbidden, checkLink("example.org/a\u200Bb"))
        assertEquals(NewTarget.Refused("name and link needed"), newLink("\u200B", "a.b", emptyList()))
    }

    // Task 9: a pasted link often carries a zero-width space or a BOM at an end; those are dropped, not refused.
    @Test fun checkLinkStripsInvisibleCharactersAtTheEnds() {
        assertEquals(LinkCheck.Ok("https://example.org/a"), checkLink("\uFEFFexample.org/a\u200B"))
        assertEquals(LinkCheck.Ok("https://example.org/a"), checkLink(" \u200B https://example.org/a \u2060\u00AD "))
        assertEquals(LinkCheck.Ok("tel:110"), checkLink("\u200Btel:110\uFEFF"))
        assertEquals(LinkCheck.Empty, checkLink("\u200B\uFEFF \u2060"))
        // Inside the link they still refuse it, and so do bidi marks and lone surrogates at an end.
        assertEquals(LinkCheck.Forbidden, checkLink("\u200Bexample.org/a\u200Bb"))
        assertEquals(LinkCheck.Forbidden, checkLink("example.org/a\u202E"))
        assertEquals(LinkCheck.Forbidden, checkLink("example.org/a\uD800"))
        assertTrue(newLink("x", "\uFEFFexample.org\u200B", emptyList()) is NewTarget.Added)
        assertEquals(NewTarget.Refused("name and link needed"), newLink("x", "\u200B", emptyList()))
    }

    @Test fun schemesAreLowercasedRestKeepsCase() {
        assertEquals(LinkCheck.Ok("http://x.y/Path?Q=1"), checkLink("HTTP://x.y/Path?Q=1"))
        assertEquals(LinkCheck.Ok("tel:1"), checkLink("Tel:1"))
        assertEquals(LinkCheck.Ok("Obsidian".lowercase() + "://Open?Vault=X"), checkLink("Obsidian://Open?Vault=X"))
    }

    @Test fun localAddressesGetHttp() {
        for (l in listOf("localhost:3000", "localhost", "nas.local/x", "nas.local:8080", "10.0.0.5", "172.16.0.1:80", "172.31.1.1", "192.168.1.5:8080/x", "169.254.1.1", "127.0.0.1:81"))
            assertEquals(l, LinkCheck.Ok("http://$l"), checkLink(l))
        for (l in listOf("172.32.0.1", "8.8.8.8", "example.org", "192.169.0.1", "example.local.org"))
            assertEquals(l, LinkCheck.Ok("https://$l"), checkLink(l))
        assertEquals(LinkCheck.Ok("tel:110"), checkLink("tel:110"))
        assertEquals(LinkCheck.Ok("sms:112"), checkLink("sms:112"))
    }

    @Test fun spacesHaveTheirOwnRefusal() {
        assertEquals(NewTarget.Refused("links cannot contain spaces"), newLink("x", "a b.org", emptyList()))
        assertEquals(NewTarget.Refused("links cannot contain spaces"), newLink("x", "a.org/\nb", emptyList()))
        assertEquals(NewTarget.Refused("this kind of link is not allowed"), newLink("x", "file:///x", emptyList()))
    }

    @Test fun rowTagNamesWhatIsWrong() {
        assertEquals("whatsapp chat", targetRowTag(shortcut(), null))
        assertEquals("whatsapp chat", targetRowTag(shortcut(), OpenResult.OK))
        assertEquals("whatsapp chat · gone", targetRowTag(shortcut(), OpenResult.GONE))
        assertEquals("whatsapp chat · app missing", targetRowTag(shortcut(), OpenResult.APP_MISSING))
        assertEquals("file · no access", targetRowTag(file(), OpenResult.NO_ACCESS))
        assertEquals("folder · gone", targetRowTag(folder(), OpenResult.GONE))
        assertEquals("link", targetRowTag(link(), null))
        // The home line says it once above the list; the rest is no state of the entry itself.
        for (r in listOf(OpenResult.NOT_HOME, OpenResult.NO_APP, OpenResult.LOCKED, OpenResult.FAILED))
            assertEquals(r.name, "whatsapp chat", targetRowTag(shortcut(), r))
    }
}
