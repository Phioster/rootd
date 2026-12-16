package org.phioster.rootd.core

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Plan 7 task 4 (spec 7.19): the visible names are `glenn`; the stored keys stay those of 0.6.0. */
class GlennNamesTest {
    private fun enter(q: String) = commandEnter(commandInput(q)!!)

    // ---- the command ----

    @Test fun glennAndItsSecondNamesRunTheSameCommand() {
        for (q in listOf(":glenn", ":g", ":G", ":claude", ":c", " :glenn ")) {
            assertEquals(q, CommandStep.Run(CommandId.CLAUDE, ""), enter(q))
        }
    }

    @Test fun glPrefixSuggestsGlenn() {
        assertEquals(":glenn", commandInput(":gl")!!.hits.first().title)
    }

    @Test fun noCommandIsNamedClaude() {
        assertTrue(COMMANDS.none { it.name == "claude" })
    }

    // Fix round 1: as in 0.6.0, `:cl` + Enter runs the command; the row shows its first name.
    @Test fun aPrefixOfTheSecondNameListsGlennAndEnterRunsIt() {
        for (q in listOf(":cl", ":cla", ":claud", ":CLA")) {
            val i = commandInput(q)!!
            assertEquals(q, listOf(":glenn"), i.hits.map { it.title })
            assertEquals(q, CommandStep.Run(CommandId.CLAUDE, ""), commandEnter(i))
        }
    }

    @Test fun oneLetterPrefixesAndGlPrefixAreUnchanged() {
        assertEquals(listOf("glenn", "call", "crash", "crashloop"), commandInput(":c")!!.hits.map { it.name })
        assertEquals(listOf("glenn"), commandInput(":gl")!!.hits.map { it.name })
        assertEquals(listOf("glenn"), commandInput(":g")!!.hits.map { it.name })
        assertEquals(listOf("call"), commandInput(":ca")!!.hits.map { it.name })
        assertEquals(listOf("crash", "crashloop"), commandInput(":cr")!!.hits.map { it.name })
    }

    // `claude` is the only alias of 2+ letters; no other command gains or loses a row by the alias rule.
    @Test fun onlyGlennHasMultiLetterAliases() {
        assertEquals(listOf(CommandId.CLAUDE), COMMANDS.filter { s -> s.aliases.any { it.length > 1 } }.map { it.id })
    }

    @Test fun noCommandIsListedTwice() {
        val queries = ArrayList<String>()
        for (spec in COMMANDS) for (n in listOf(spec.name) + spec.aliases) for (k in 1..n.length) queries.add(":" + n.substring(0, k))
        queries += listOf(":", ":CLAUDE", ":Gle", " :cl ")
        for (q in queries) {
            val hits = commandInput(q)!!.hits
            assertEquals(q, hits.size, hits.toSet().size)
        }
    }

    // ---- tile and settings section ----

    @Test fun tileIsNamedGlenn() {
        assertEquals("glenn", tileLabel(TileId.CLAUDE))
        assertEquals("glenn", tileRowLabel(TileId.CLAUDE, RootdSettings()))
        assertEquals("clock", tileRowLabel(TileId.CLOCK, RootdSettings()))
    }

    @Test fun settingsSectionIsNamedGlenn() {
        assertEquals("glenn", SettingsSection.CLAUDE.label)
        assertEquals("backup", SettingsSection.BACKUP.label)
        for (s in SettingsSection.values().filter { it != SettingsSection.CLAUDE }) assertEquals(s.name.lowercase(), s.label)
    }

    // ---- compatibility with 0.6.0 ----

    private val folder = "/data/data/com.termux/files/home/a"

    /** A settings file as RootD 0.6.0 wrote it. */
    private val settings060 = """{"paletteId":"japan neon","dock":["a/A"],"hidden":[],"tiles":["CLOCK","CLAUDE"],""" +
        """"tileAlpha":1,"drawerIcons":true,"homeCardDismissed":false,"tintIcons":false,"backgroundMode":"preset",""" +
        """"claudePins":["p:/x"],"claudeFolders":["$folder"],"claudeTileOffered":true,"newsEnabled":true,""" +
        """"newsTopic":"all","doubleTapLocks":true,"newsHideAds":true}"""

    /** A backup state as RootD 0.6.0 (version code 8) wrote it, holding those settings. */
    private val state060 = """{"rootd":"state","format":1,"kind":"saved","at":1765890000000,"version":"0.6.0","code":8,""" +
        """"settings":$settings060,""" +
        """"layout":{"nextId":2,"items":[{"id":1,"page":0,"col":0,"row":0,"type":"app","app":"a/A"}]}}"""

    private fun assert060(s: RootdSettings) {
        assertEquals(listOf<Tile>(TileId.CLOCK, TileId.CLAUDE), s.tiles)
        assertEquals(listOf("p:/x"), s.claudePins)
        assertEquals(listOf(folder), s.claudeFolders)
        assertTrue(s.claudeTileOffered)
    }

    @Test fun settingsOf060LoadUnchanged() {
        assert060(decodeSettings(settings060))
    }

    @Test fun storedKeysStayThoseOf060() {
        val o = JSONObject(encodeSettings(decodeSettings(settings060)))
        val tiles = o.getJSONArray("tiles")
        assertEquals(listOf("CLOCK", "CLAUDE"), (0 until tiles.length()).map { tiles.getString(it) })
        assertEquals("p:/x", o.getJSONArray("claudePins").getString(0))
        assertEquals(folder, o.getJSONArray("claudeFolders").getString(0))
        assertEquals(true, o.getBoolean("claudeTileOffered"))
    }

    @Test fun backupStateOf060Restores() {
        val c = checkState(state060, 9)
        assertTrue(c is StateCheck.Ok)
        val body = (c as StateCheck.Ok).body
        assert060(body.settings)
        assertEquals(decodeSettings(settings060), body.settings)
        assertEquals(1, body.layout.items.size)
    }
}
