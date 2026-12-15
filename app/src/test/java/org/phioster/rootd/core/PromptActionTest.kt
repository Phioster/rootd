package org.phioster.rootd.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PromptActionTest {
    private val spotify = AppEntry("Spotify", "p.spotify", "p.spotify.Main")

    @Test fun enterLaunchesTopHit() =
        assertEquals(PromptAction.Launch(spotify), resolvePrompt("spo", listOf(spotify)))

    @Test fun noHitSearchesWebWithTrimmedQuery() =
        assertEquals(PromptAction.WebSearch("wetter morgen"), resolvePrompt("  wetter morgen ", emptyList()))

    @Test fun blankDoesNothing() = assertEquals(PromptAction.None, resolvePrompt("   ", listOf(spotify)))

    @Test fun colonCommands() {
        assertEquals("crash", parseCommand(" :crash ")); assertEquals("crashloop", parseCommand(":CrashLoop"))
        assertNull(parseCommand("crash")); assertNull(parseCommand(":")); assertNull(parseCommand(""))
    }

    @Test fun newsCommandParsesLikeClaude() {
        assertEquals("claude", parseCommand(":claude"))
        assertEquals("news", parseCommand(":news")); assertEquals("news", parseCommand("  :News "))
    }
}
