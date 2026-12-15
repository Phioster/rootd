package org.phioster.rootd.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

private fun app(label: String, pkg: String = "p.${label.lowercase()}") = AppEntry(label, pkg, "$pkg.Main")
private val apps = listOf(app("Spotify"), app("YouTube"), app("Brave"), app("WhatsApp"),
    app("Claude"), app("Play Store"), app("Sanctumd"), app("Termux"))

class AppSearchTest {
    @Test fun prefixWins() = assertEquals("Spotify", rankApps("spo", apps).first().label)

    @Test fun wordPrefixBeatsSubstring() {
        val r = rankApps("st", apps + app("Instagram")).map { it.label }
        assertEquals(listOf("Play Store", "Instagram", "Sanctumd", "Spotify"), r)
    }

    @Test fun subsequenceMatchesLast() = assertEquals(listOf("YouTube"), rankApps("ytb", apps).map { it.label })

    @Test fun noMatchIsEmpty() = assertTrue(rankApps("zzzq", apps).isEmpty())

    @Test fun blankListsAllAlphabetically() =
        assertEquals(listOf("Brave", "Claude", "Play Store", "Sanctumd", "Spotify", "Termux", "WhatsApp", "YouTube"),
            rankApps("  ", apps).map { it.label })

    // Owner decision 2026-12-15 (was 0.4.1: hidden only from the blank list): a hidden app is out of every list
    // and every search; it comes back only by `show` in settings → drawer → hidden apps.
    @Test fun hiddenIsOutOfEverySearch() {
        val h = setOf(app("Termux").key)
        assertFalse(rankApps("", apps, h).any { it.label == "Termux" })
        assertFalse(rankApps("ter", apps, h).any { it.label == "Termux" })
        assertFalse(rankApps("termux", apps, h).any { it.label == "Termux" })
        assertFalse(rankApps("tx", apps, h).any { it.label == "Termux" }) // letters in order too
        assertTrue(rankApps("ter", apps).any { it.label == "Termux" })    // not hidden: found as before
    }

    @Test fun sameLabelKeepsBoth() {
        val two = listOf(app("Files", "a.files"), app("Files", "b.files"))
        assertEquals(listOf("a.files", "b.files"), rankApps("fil", two).map { it.packageName })
    }

    @Test fun emptyLabelFallsBackToPackage() {
        val e = AppEntry("  ", "org.example.tool", "org.example.tool.Main")
        assertEquals("org.example.tool", e.displayName)
        assertEquals(listOf(e), rankApps("example", listOf(e)))
    }

    @Test fun emojiAndUmlautsDoNotThrow() {
        val odd = listOf(app("Über 🚀", "x.uber"), app("ÄÖÜ", "x.aou"))
        assertEquals(1, rankApps("üb", odd).size)
        rankApps("🚀", odd); rankApps("\\", odd); rankApps("a".repeat(500), odd)
    }

    @Test fun appsRoundTrip() { val l = listOf(app("Spotify"), app("Über 🚀", "x.u")); assertEquals(l, decodeApps(encodeApps(l))) }

    @Test fun appsGarbageIsEmpty() { for (t in listOf(null, "", "{", "{}", "[1,\"x\",{}]")) assertEquals(emptyList<AppEntry>(), decodeApps(t)) }
    @Test fun appsDuplicateKeyKeepsFirst() {
        val a = app("Spotify")
        assertEquals(listOf(a), decodeApps(encodeApps(listOf(a, a.copy(label = "Spotify 2")))))
    }
    @Test fun appsMixedArrayKeepsValidEntries() {
        val t = """[{"label":"A","package":"p.a","activity":"p.a.Main"},1,"x",{"label":"B"},""" +
            """{"label":"C","package":"","activity":"p.c.Main"},{"label":"D","package":"p.d","activity":"p.d.Main"}]"""
        assertEquals(listOf(AppEntry("A", "p.a", "p.a.Main"), AppEntry("D", "p.d", "p.d.Main")), decodeApps(t))
    }
}
