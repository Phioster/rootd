package org.phioster.rootd.core

import org.junit.Assert.assertEquals
import org.junit.Test

// Owner's device test of 3a330e8: `enge` put MeinMagenta and NextDNS Manager (scattered letters) above the WhatsApp
// chat and the contact (prefix). Ruling 2026-12-15: strong matches (prefix, word start, contained) of every group
// before weak ones (scattered letters); inside each, the approved order.
class StrongFirstTest {
    private val engel = "Engel❤️💍"
    private fun app(label: String) = AppEntry(label, "p." + label.filter { it.isLetter() }.lowercase(), "Main")
    private val magenta = app("MeinMagenta")
    private val nextdns = app("NextDNS Manager")
    private val chat = Published("com.whatsapp", "w1", engel, "whatsapp", "chat")
    private val contact = Contact(engel, listOf(PhoneNumber("0170 1234567", "mobile")))

    private fun kindOf(h: Hit) = when (h) {
        is AppHit -> h.app.label; is ShortcutHit -> "chat"; is CallHit -> "call"; is TargetHit -> "target:" + h.target.name
    }

    @Test fun strongChatAndContactBeforeWeakApps() {
        val h = promptHits("enge", listOf(magenta, nextdns), emptySet(), emptyList(), listOf(chat), listOf(contact), 4)
        assertEquals(listOf("chat", "call", "MeinMagenta", "NextDNS Manager"), h.map(::kindOf))
        assertEquals(PromptAction.Open(h[0]), resolveHits("enge", h)) // Enter = the first row drawn
    }

    @Test fun sameStrengthKeepsTheGroupOrder() {
        val h = promptHits("spo", listOf(app("Spotify")), emptySet(), emptyList(),
            listOf(Published("com.whatsapp", "s", "Sport", "whatsapp", "chat")), emptyList(), 4)
        assertEquals(listOf("Spotify", "chat"), h.map(::kindOf))
    }

    @Test fun onlyWeakAppMatchesAsToday() {
        val apps = listOf(magenta, nextdns, app("Gmail"))
        assertEquals(rankApps("enge", apps).take(4).map { AppHit(it) },
            promptHits("enge", apps, emptySet(), emptyList(), listOf(Published("com.x", "1", "Zzz", "x", "")), emptyList(), 4))
    }

    @Test fun withoutTargetsShortcutsContactsItIsRankApps() {
        val apps = listOf(magenta, nextdns, app("Engelbert"), app("Agenda"), app("Gene"))
        for (q in listOf("enge", "e", "ge", "ma", "n", "xyz"))
            assertEquals(q, rankApps(q, apps).take(4).map { AppHit(it) }, promptHits(q, apps, emptySet(), emptyList(), emptyList(), emptyList(), 4))
    }

    @Test fun strongAppsStayAboveStrongOthersAndWeakAppsGoBelowThem() {
        val h = promptHits("enge", listOf(magenta, app("Engelapp")), emptySet(), emptyList(), listOf(chat), emptyList(), 4)
        assertEquals(listOf("Engelapp", "chat", "MeinMagenta"), h.map(::kindOf))
    }

    @Test fun ownNamedTargetsOnlyEverMatchStrongly() {
        // An own name matching only by scattered letters is not in group A and does not beat a strong app.
        val t = Target(TargetKind.LINK, name = "meinengel", label = "x.org", uri = "https://x.org") // contains: strong, group C
        val weak = Target(TargetKind.LINK, name = "m e n g e", label = "y.org", uri = "https://y.org") // no contiguous match
        val h = promptHits("enge", listOf(app("Engelapp")), emptySet(), listOf(t, weak), emptyList(), emptyList(), 4)
        assertEquals(listOf("Engelapp", "target:meinengel"), h.map(::kindOf))
    }
}
