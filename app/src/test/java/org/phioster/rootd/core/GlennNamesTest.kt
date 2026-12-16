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

    // Controller's decision: `claude` and `c` are second names only, so a prefix of `claude` lists nothing.
    @Test fun aPrefixOfTheSecondNameListsNothing() {
        assertTrue(commandInput(":cla")!!.hits.isEmpty())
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
