package org.phioster.rootd.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

// Owner's device test of a062877 (screenshot A): `engel` showed Messages, Contacts, Phone, Phone chat, all
// "Engel❤️💍", and no WhatsApp row and no call row. Ruling 2026-12-15: among equally good matches in group C the
// order goes by what the row does (messenger chats, WhatsApp first; the call row; SMS chats; the rest), and one
// person-name gets at most one row per app.
class PersonRankTest {
    private val withVs = "Engel❤️💍"   // heart + U+FE0F + ring
    private val noVs = "Engel❤💍"            // heart without the variation selector + ring

    private fun pub(pkg: String, id: String, label: String, source: String, word: String) = Published(pkg, id, label, source, word)

    private fun screenshot(whatsappLabel: String, othersLabel: String) = listOf(
        pub("com.google.android.apps.messaging", "m1", othersLabel, "messages", "chat"),
        pub("com.google.android.contacts", "c1", othersLabel, "contacts", ""),
        pub("com.google.android.dialer", "d1", othersLabel, "phone", ""),
        pub("com.google.android.dialer", "d2", othersLabel, "phone", "chat"),
        // WhatsApp's chat shortcut: SHARE_TARGET_DEFAULT, no conversation category; the word still says chat.
        pub("com.whatsapp", "w1", whatsappLabel, "whatsapp",
            shortcutWord("com.whatsapp", "w1", setOf("com.whatsapp.sharing.category.SHARE_TARGET_DEFAULT"), false, false)),
    )
    private val engel = Contact(noVs, listOf(PhoneNumber("0170 1234567", "mobile")))

    private fun hits(published: List<Published>, targets: List<Target> = emptyList(), apps: List<AppEntry> = emptyList()) =
        promptHits("engel", apps, emptySet(), targets, published, listOf(engel), 4)

    private fun pkgOf(h: Hit) = when (h) { is ShortcutHit -> h.shortcut.pkg; is CallHit -> "call"; is AppHit -> "app"; is TargetHit -> "target" }

    private fun check(h: List<Hit>) {
        assertEquals(4, h.size)
        assertEquals("com.whatsapp", pkgOf(h[0]))
        assertEquals("call", pkgOf(h[1]))
        assertEquals("com.google.android.apps.messaging", pkgOf(h[2]))
        val pkgs = h.map(::pkgOf)
        assertEquals("no app twice: $pkgs", pkgs.size, pkgs.toSet().size)
        assertEquals(PromptAction.Open(h[0]), resolveHits("engel", h)) // Enter = top row = the WhatsApp chat
    }

    @Test fun whatsappFirstThenTheCallRowWhenWhatsappHasTheSelector() = check(hits(screenshot(withVs, noVs)))
    @Test fun whatsappFirstThenTheCallRowWhenTheOthersHaveTheSelector() = check(hits(screenshot(noVs, withVs)))
    @Test fun whatsappFirstWhenAllLabelsAreTheSame() = check(hits(screenshot(withVs, withVs)))

    @Test fun messengersInTheirOrderWhatsappFirst() {
        val p = listOf(
            pub("org.telegram.messenger", "t", "Engel", "telegram", "chat"),
            pub("org.thoughtcrime.securesms", "s", "Engel", "signal", "chat"),
            pub("com.discord", "d", "Engel", "discord", "chat"),
            pub("com.whatsapp", "w", "Engel", "whatsapp", "chat"),
        )
        // Not by package name (com.discord < com.whatsapp): in CHAT_APPS order.
        assertEquals(listOf("com.whatsapp", "org.telegram.messenger", "org.thoughtcrime.securesms", "com.discord"),
            promptHits("engel", emptyList(), emptySet(), emptyList(), p, emptyList(), 4).map(::pkgOf))
    }

    @Test fun twoRowsOfOneAppForOnePersonCollapseToTheChat() {
        val p = listOf(
            pub("com.google.android.dialer", "d1", "Engel", "phone", ""),
            pub("com.google.android.dialer", "d2", "Engel", "phone", "chat"),
        )
        val h = promptHits("engel", emptyList(), emptySet(), emptyList(), p, emptyList(), 4)
        assertEquals(listOf("d2"), h.map { (it as ShortcutHit).shortcut.id })
    }

    @Test fun differentPeopleOfOneAppStay() {
        val p = listOf(pub("com.whatsapp", "a", "Engel Anna", "whatsapp", "chat"), pub("com.whatsapp", "b", "Engel Bea", "whatsapp", "chat"))
        assertEquals(2, promptHits("engel", emptyList(), emptySet(), emptyList(), p, emptyList(), 4).size)
    }

    @Test fun ownNamedEntriesAndAppsStayAbove() {
        val named = Target(TargetKind.LINK, name = "engelbert", label = "x.org", uri = "https://x.org")
        val h = hits(screenshot(withVs, noVs), targets = listOf(named), apps = listOf(AppEntry("Engelapp", "p.engelapp", "p.engelapp.Main")))
        assertEquals(listOf("target", "app", "com.whatsapp", "call"), h.map(::pkgOf))
    }

    @Test fun matchQualityStaysFirst() {
        // A prefix match of the phone app beats a word-start match of WhatsApp.
        val p = listOf(pub("com.whatsapp", "w", "Mama Engel", "whatsapp", "chat"), pub("com.google.android.dialer", "d", "Engel", "phone", ""))
        val h = promptHits("engel", emptyList(), emptySet(), emptyList(), p, emptyList(), 4)
        assertEquals(listOf("com.google.android.dialer", "com.whatsapp"), h.map(::pkgOf))
        assertTrue(h.size == 2)
    }

    @Test fun oneAppWritingThePersonWithAndWithoutTheSelectorIsOnePerson() {
        val p = listOf(
            pub("com.google.android.dialer", "d1", withVs, "phone", ""),
            pub("com.google.android.dialer", "d2", noVs, "phone", "chat"),
        )
        val h = promptHits("engel", emptyList(), emptySet(), emptyList(), p, emptyList(), 4)
        assertEquals(listOf("d2"), h.map { (it as ShortcutHit).shortcut.id })
    }
}
