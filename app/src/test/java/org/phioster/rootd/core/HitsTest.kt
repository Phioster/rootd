package org.phioster.rootd.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class HitsTest {
    private fun app(label: String, pkg: String = "p." + label.filter { it.isLetter() }.lowercase()) = AppEntry(label, pkg, "$pkg.Main")
    private val apps12 = listOf(
        app("Spotify"), app("Signal"), app("Maps"), app("Magenta"), app("Whatsapp"), app("Wallet"),
        app("Wetter"), app("Settings"), app("Play Store"), app("Camera"), app("Mail"), app("Notes"),
    )
    private val hiddenSet = setOf(apps12[7].key)

    private fun link(name: String, uri: String = "https://x.org/$name") = Target(TargetKind.LINK, name = name, label = "x.org", uri = uri)
    private fun pub(label: String, pkg: String = "com.whatsapp", id: String = label, word: String = "chat") =
        Published(pkg, id, label, "whatsapp", word)
    private fun contact(name: String, vararg nums: String) = Contact(name, nums.map { PhoneNumber(it, "mobile") })
    private fun titles(h: List<Hit>) = h.map { it.title }

    private fun raw(pkg: String = "com.a", id: String = "i", short: String? = "S", long: String? = null, cats: Set<String> = emptySet(),
                    manifest: Boolean = false, cached: Boolean = false, enabled: Boolean = true) =
        RawShortcut(pkg, id, short, long, cats, manifest, cached, enabled)

    // --- equivalence with today's behaviour
    @Test fun noExtrasEqualsRankApps() {
        for (q in listOf("s", "spo", "ma", "xyz", "wa")) {
            assertEquals(q, rankApps(q, apps12, hiddenSet).take(4).map(::AppHit),
                promptHits(q, apps12, hiddenSet, emptyList(), emptyList(), emptyList()))
        }
    }
    @Test fun blankQueryGivesNoHits() {
        assertTrue(promptHits("", apps12, hiddenSet, listOf(link("a")), listOf(pub("A")), listOf(contact("A", "1"))).isEmpty())
        assertTrue(promptHits("   ", apps12, emptySet(), emptyList(), emptyList(), emptyList()).isEmpty())
    }
    @Test fun appMatchingStaysLowercaseOnly() { // like rankApps: no diacritic folding
        val a = listOf(app("Bär"))
        assertTrue(promptHits("bar", a, emptySet(), emptyList(), emptyList(), emptyList()).isEmpty())
        assertTrue(promptHits("BÄR", a, emptySet(), emptyList(), emptyList(), emptyList()).isNotEmpty())
    }

    // --- group A
    @Test fun namedLinkBeatsAppsOnPrefix() {
        val h = promptHits("ma", listOf(app("Maps"), app("Magenta")), emptySet(), listOf(link("mama")), emptyList(), emptyList())
        assertEquals(listOf("mama", "Magenta", "Maps"), titles(h))
        assertEquals(rankApps("ma", listOf(app("Maps"), app("Magenta"))).map { it.displayName }, titles(h).drop(1))
    }
    @Test fun containsMatchOfNamedLinkComesAfterApps() {
        val h = promptHits("pla", listOf(app("Play Store")), emptySet(), listOf(link("fahrplan")), emptyList(), emptyList())
        assertEquals(listOf("Play Store", "fahrplan"), titles(h))
    }
    @Test fun wordStartOfNamedTargetIsGroupA() {
        val h = promptHits("pl", listOf(app("Play Store")), emptySet(), listOf(link("mein plan")), emptyList(), emptyList())
        assertEquals("mein plan", h[0].title)
    }
    @Test fun renamedShortcutNameIsAAndOriginalLabelIsC() {
        val t = Target(TargetKind.SHORTCUT, name = "gym", label = "Workout Mix", pkg = "com.s", shortcutId = "x", source = "spotify", word = "playlist")
        val ap = listOf(app("Gymnastik"), app("Workbench"))
        assertEquals("gym", promptHits("gym", ap, emptySet(), listOf(t), emptyList(), emptyList())[0].title)
        val h = promptHits("work", ap, emptySet(), listOf(t), emptyList(), emptyList())
        assertEquals(listOf("Workbench", "gym"), titles(h))
        assertEquals("spotify playlist", h[1].tag)
    }
    @Test fun groupAOrderTierThenNameThenId() {
        val h = promptHits("m", emptyList(), emptySet(), listOf(link("x mb"), link("mz"), link("MA")), emptyList(), emptyList())
        assertEquals(listOf("MA", "mz", "x mb"), titles(h))
    }

    // --- group C
    @Test fun publishedChatNeverBeforeApp() {
        val h = promptHits("ma", listOf(app("Maps")), emptySet(), emptyList(), listOf(pub("Mama")), emptyList())
        assertEquals(listOf("Maps", "Mama"), titles(h))
        assertTrue(h[1] is ShortcutHit); assertEquals("whatsapp chat", h[1].tag)
    }
    @Test fun publishedAndContactsAreNotMatchedByLetterSequence() {
        val none = promptHits("mm", emptyList(), emptySet(), listOf(link("fahrt", "https://a.b/1")), listOf(pub("Mama")), listOf(contact("Mama", "1")))
        assertTrue(none.isEmpty())
        val apps = listOf(app("Mame"))
        assertEquals(listOf("Mame"), titles(promptHits("mm", apps, emptySet(), emptyList(), listOf(pub("Mama")), emptyList())))
    }
    @Test fun groupCOrderTierThenRoleThenTitleThenKey() {
        val t = Target(TargetKind.SHORTCUT, name = "", label = "Ma owner", pkg = "com.x", shortcutId = "o", source = "x")
        val ps = listOf(pub("Ma pub b", id = "2"), pub("Ma pub a", id = "1"), pub("Ma pub a", id = "0"), pub("a ma contains", id = "3"))
        val cs = listOf(contact("Ma contact", "1"))
        val h1 = promptHits("ma", emptyList(), emptySet(), listOf(t), ps, cs, max = 20)
        // Ruling 2026-12-15: one row per app for one person-name (the two "Ma pub a" collapse to the lower key).
        assertEquals(listOf("Ma owner", "Ma pub a", "Ma pub b", "Ma contact", "a ma contains"), titles(h1))
        assertEquals(listOf("s:com.whatsapp/0", "s:com.whatsapp/2"), h1.filterIsInstance<ShortcutHit>().take(2).map { it.key })
        val h2 = promptHits("ma", emptyList(), emptySet(), listOf(t), ps.reversed(), cs, max = 20)
        assertEquals(h1, h2)
    }
    @Test fun publishedWithOwnerEntryAppearsOnceAsTarget() {
        val t = Target(TargetKind.SHORTCUT, name = "mama", label = "Mama", pkg = "com.whatsapp", shortcutId = "Mama", source = "whatsapp", word = "chat")
        val h = promptHits("ma", emptyList(), emptySet(), listOf(t), listOf(pub("Mama")), emptyList())
        assertEquals(1, h.size); assertEquals(TargetHit(t), h[0]); assertEquals("whatsapp chat", h[0].tag); assertEquals("mama", h[0].title)
    }
    @Test fun hiddenAppsShortcutsAreSkippedUnlessOwned() {
        val wa = AppEntry("WhatsApp", "com.whatsapp", "com.whatsapp.Main")
        val hid = setOf(wa.key)
        assertTrue(promptHits("mama", listOf(wa), hid, emptyList(), listOf(pub("Mama")), emptyList()).isEmpty())
        val t = Target(TargetKind.SHORTCUT, name = "mama", label = "Mama", pkg = "com.whatsapp", shortcutId = "Mama", source = "whatsapp")
        assertEquals(1, promptHits("mama", listOf(wa), hid, listOf(t), listOf(pub("Mama")), emptyList()).size)
    }
    @Test fun ownerEntryContainsMatchIsGroupC() {
        val h = promptHits("plan", listOf(app("Planner")), emptySet(), listOf(link("fahrplan")), emptyList(), emptyList())
        assertEquals(listOf("Planner", "fahrplan"), titles(h))
    }

    // --- contacts
    @Test fun contactAfterAppsAndShortcutsWithCallTag() {
        val h = promptHits("ma", listOf(app("Maps")), emptySet(), emptyList(), listOf(pub("Mama chat")), listOf(contact("Mama", "0231 1")), max = 10)
        assertEquals(listOf("Maps", "Mama chat", "Mama"), titles(h))
        val c = h[2] as CallHit
        assertEquals("call", c.tag); assertFalse(c.direct)
    }
    @Test fun contactsMatchPrefixAndWordStartOnly() {
        val cs = listOf(contact("Hannah", "1"), contact("Anna Schmidt", "2"))
        assertEquals(listOf("Anna Schmidt"), titles(promptHits("ann", emptyList(), emptySet(), emptyList(), emptyList(), cs)))
        assertEquals(listOf("Anna Schmidt"), titles(promptHits("sch", emptyList(), emptySet(), emptyList(), emptyList(), cs)))
    }
    @Test fun noContactsNoCallHit() {
        val h = promptHits("ma", listOf(app("Maps")), emptySet(), listOf(link("mama")), listOf(pub("Mama chat")), emptyList(), max = 10)
        assertEquals(3, h.size); assertTrue(h.none { it is CallHit })
    }
    @Test fun callHitsOnePerNumberBestFirst() {
        val c = Contact("Mama", listOf(PhoneNumber("1", "mobile"), PhoneNumber("2", "home")))
        val h = callHits("ma", listOf(c, contact("Peter", "9")))
        assertEquals(listOf("mobile …1", "home …2"), h.map { it.tag }) // final review M4: last digits with two numbers
        assertTrue(h.all { it.direct }); assertEquals(listOf("1", "2"), h.map { it.number.number })
        assertTrue(callHits("", listOf(c)).isEmpty())
        assertEquals(1, callHits("ma", listOf(c), max = 1).size)
    }

    // --- publishedFrom
    @Test fun publishedDropsUnusable() {
        val long = "x".repeat(201)
        val out = publishedFrom(listOf(
            raw(id = "ok"), raw(id = "off", enabled = false), raw(id = "nolabel", short = " ", long = null),
            raw(id = long), raw(id = "  "), raw(pkg = "bad pkg", id = "p"), raw(pkg = "", id = "q"),
        ), emptyMap())
        assertEquals(listOf("ok"), out.map { it.id })
    }
    @Test fun shortLabelWinsLongIsFallback() {
        val out = publishedFrom(listOf(raw(id = "a", short = "Short", long = "Long"), raw(id = "b", short = "‮", long = "Long")), emptyMap())
        assertEquals(listOf("Short", "Long"), out.map { it.label })
    }
    @Test fun publishedCaps() {
        assertEquals(40, publishedFrom(List(10_000) { raw(id = "i$it") }, emptyMap()).size)
        assertEquals(600, publishedFrom(List(100 * 40) { raw(pkg = "com.p${it / 40}", id = "i$it") }, emptyMap()).size)
        assertEquals(600, publishedFrom(List(100 * 41) { raw(pkg = "com.p${it / 41}", id = "i$it") }, emptyMap()).size)
    }
    @Test fun publishedLabelsCleanedAndSourceResolved() {
        val big = "‮" + "a".repeat(50_000)
        val out = publishedFrom(listOf(raw(short = big), raw(pkg = "com.whatsapp", id = "w")), mapOf("com.whatsapp" to "WhatsApp"))
        assertTrue(out[0].label.codePointCount(0, out[0].label.length) <= 60); assertFalse(out[0].label.contains('‮'))
        assertEquals("a", out[0].source); assertEquals("whatsapp", out[1].source)
    }
    @Test fun publishedFastAndDeduped() {
        val t0 = System.nanoTime()
        publishedFrom(List(10_000) { raw(pkg = "com.p${it % 300}", id = "i$it", short = "label $it") }, emptyMap())
        assertTrue((System.nanoTime() - t0) / 1_000_000 < 300)
        assertEquals(1, publishedFrom(listOf(raw(id = "same"), raw(id = "same", short = "Other")), emptyMap()).size)
    }

    // --- shortcutWord
    @Test fun words() {
        assertEquals("chat", shortcutWord("com.x", "i", setOf("android.shortcut.conversation"), true, false))
        assertEquals("chat", shortcutWord("com.x", "i", emptySet(), true, true))
        assertEquals("chat", shortcutWord("com.whatsapp", "i", emptySet(), false, false))
        assertEquals("", shortcutWord("com.whatsapp", "i", emptySet(), true, false))
        assertEquals("playlist", shortcutWord("com.spotify.music", "spotify:playlist:37i9", emptySet(), false, false))
        assertEquals("album", shortcutWord("a.b", "x-album-1", emptySet(), false, false))
        assertEquals("artist", shortcutWord("a.b", "ARTIST", emptySet(), false, false))
        assertEquals("search", shortcutWord("a.b", "open_search", emptySet(), false, false))
        assertEquals("", shortcutWord("a.b", "settings", emptySet(), false, false))
    }

    // The owner's device: most WhatsApp chats carry no conversation category; these apps' dynamic entries are chats.
    @Test fun chatAppsSayChat() {
        for (pkg in listOf(
            "com.whatsapp", "com.whatsapp.w4b", "com.discord", "com.google.android.apps.messaging", "org.telegram.messenger",
            "org.thoughtcrime.securesms", "com.microsoft.teams", "com.facebook.orca", "org.telegram.messenger.web",
        )) {
            assertEquals(pkg, "chat", shortcutWord(pkg, "some-id", emptySet(), false, false))
            assertEquals(pkg, "", shortcutWord(pkg, "some-id", emptySet(), true, false)) // a manifest entry is an action
        }
        assertEquals("", shortcutWord("com.discordx", "some-id", emptySet(), false, false))
    }

    // --- contactsFrom
    private fun row(id: Long, name: String? = "Mama", number: String? = "123", type: Int = 2, sp: Boolean = false) = ContactRow(id, name, number, type, sp)
    @Test fun contactsMergeAndOrderNumbers() {
        val cs = contactsFrom(listOf(row(1, number = "1", type = 1), row(1, number = "2", type = 2), row(1, number = "3", type = 3, sp = true), row(1, number = "4", type = 7), row(2, "Papa", "5")))
        assertEquals(2, cs.size)
        assertEquals(listOf("3", "2", "1", "4"), cs[0].numbers.map { it.number })
        assertEquals(listOf("work", "mobile", "home", "other"), cs[0].numbers.map { it.type })
    }
    @Test fun contactsDedupeNumbers() {
        val cs = contactsFrom(listOf(row(1, number = "0231 12-34/5"), row(1, number = "(0231) 12345"), row(1, number = "0231123456")))
        assertEquals(listOf("0231 12-34/5", "0231123456"), cs[0].numbers.map { it.number })
    }
    @Test fun contactsDropBlankAndClean() {
        val cs = contactsFrom(listOf(row(1, name = " "), row(2, number = ""), row(3, name = null), row(4, number = null), row(5, name = "‮Anna\u0000  S")))
        assertEquals(listOf("Anna S"), cs.map { it.name })
    }
    @Test fun contactLimits() {
        val rows = List(5000) { row(it.toLong(), "N$it", "$it") }
        val cs = contactsFrom(rows)
        assertEquals(2000, cs.size); assertEquals("N1999", cs.last().name)
        assertEquals(1, contactsFrom(List(5000) { row(1, "A", "n$it") }).size)
        assertEquals(3000, contactsFrom(List(5000) { row(1, "A", "n$it") })[0].numbers.size)
    }

    // --- speed
    @Test fun rankingBigListsFast() {
        val apps = List(150) { app("App $it", "p.a$it") }
        val ps = List(600) { pub("Chat ${it}x", id = "i$it") }
        val cs = List(2000) { contact("Person $it", "$it") }
        promptHits("cha", apps, emptySet(), emptyList(), ps, cs)
        val t0 = System.nanoTime()
        val h = promptHits("per", apps, emptySet(), emptyList(), ps, cs)
        val ms = (System.nanoTime() - t0) / 1_000_000
        assertEquals(4, h.size); assertTrue("took $ms ms", ms < 200)
    }

    // --- load rule
    @Test fun loadRule() {
        val min = 60_000L; val t = 100 * min
        assertTrue(shouldLoadShortcuts(0, t, false, false, false))
        assertFalse(shouldLoadShortcuts(t, t + 9 * min, false, false, false))
        assertTrue(shouldLoadShortcuts(t, t + 10 * min, false, false, false))
        assertTrue(shouldLoadShortcuts(t, t + 1, true, false, false))
        assertTrue(shouldLoadShortcuts(t, t - 1, false, false, false))
        assertFalse(shouldLoadShortcuts(t, t + 20 * min, true, true, false))
        for (loaded in listOf(0L, t)) for (dirty in listOf(true, false)) for (loading in listOf(true, false))
            assertFalse(shouldLoadShortcuts(loaded, t + 99 * min, dirty, loading, true))
    }

    // --- resolveHits, openLine
    @Test fun resolveHitsCases() {
        val a = app("Spotify")
        assertEquals(PromptAction.Launch(a), resolveHits("spo", listOf(AppHit(a), TargetHit(link("x")))))
        val th = TargetHit(link("mama"))
        assertEquals(PromptAction.Open(th), resolveHits("ma", listOf(th, AppHit(a))))
        assertEquals(PromptAction.WebSearch("wetter kamen"), resolveHits(" wetter kamen ", emptyList()))
        assertEquals(PromptAction.None, resolveHits("  ", listOf(AppHit(a))))
    }
    @Test fun openLines() {
        assertNull(openLine(OpenResult.OK, "mama"))
        val e = mapOf(OpenResult.GONE to "gone: mama", OpenResult.APP_MISSING to "app missing: mama",
            OpenResult.NOT_HOME to "set rootd as home app first", OpenResult.NO_ACCESS to "no access: mama",
            OpenResult.NO_APP to "nothing opens this: mama", OpenResult.LOCKED to "unlock first", OpenResult.FAILED to "could not open: mama")
        e.forEach { (r, s) -> assertEquals(s, openLine(r, "mama")) }
    }

    // --- review fix round 1
    private val whatsapp = AppEntry("WhatsApp", "com.whatsapp", "com.whatsapp.Main")
    @Test fun shortcutOfInstalledVisibleAppAppearsAboveOnlyAWeakApp() {
        // Camera matches "ma" only at tier 3 (letters in order), Mama at tier 0. Ruling 2026-12-15 (device test):
        // strong before weak, so the chat and the contact now come before the app (was: app first).
        val h = promptHits("ma", listOf(app("Camera"), whatsapp), emptySet(), emptyList(), listOf(pub("Mama")), listOf(contact("Mama", "1")))
        assertEquals(listOf("Mama", "Mama", "Camera"), titles(h))
        assertTrue(h[0] is ShortcutHit); assertTrue(h[1] is CallHit); assertTrue(h[2] is AppHit)
    }
    @Test fun hiddenWhatsappDropsOnlyItsShortcut() {
        val h = promptHits("ma", listOf(app("Camera"), whatsapp), setOf(whatsapp.key), emptyList(), listOf(pub("Mama")), listOf(contact("Mama", "1")))
        assertEquals(listOf("Mama", "Camera"), titles(h)); assertTrue(h[0] is CallHit)
    }
    @Test fun hiddenAppNeverInThePromptAndEnterNeverLaunchesIt() {
        val term = app("Termux")
        val h = promptHits("term", listOf(term, app("Terminal")), setOf(term.key), emptyList(), emptyList(), emptyList())
        assertEquals(listOf("Terminal"), titles(h))
        assertEquals(PromptAction.Launch(app("Terminal")), resolveHits("term", h))
        // Only the hidden app matches: nothing to launch, Enter searches the web.
        val only = promptHits("termux", listOf(term), setOf(term.key), emptyList(), emptyList(), emptyList())
        assertTrue(only.isEmpty()); assertEquals(PromptAction.WebSearch("termux"), resolveHits("termux", only))
        // A contact of the same name is not affected.
        assertEquals(1, promptHits("termux", listOf(term), setOf(term.key), emptyList(), emptyList(), listOf(contact("Termux Tom", "1"))).size)
    }
    @Test fun contactsFromDedupesSameNameAndNumberAcrossIds() {
        val cs = contactsFrom(listOf(row(1, "Mama", "0231 1"), row(2, "Mama", "0231-1"), row(3, "Mama", "0231 2")))
        assertEquals(listOf(listOf("0231 1"), listOf("0231 2")), cs.map { c -> c.numbers.map { it.number } })
    }
    @Test fun hitKeysAreUniqueOverHostileInput() {
        val cs = contactsFrom(List(50) { row((it % 7).toLong(), "Mama", if (it % 2 == 0) "1" else "2") } + List(20) { row(100L + it, "Mama", "1") })
        val ps = publishedFrom(List(30) { raw(pkg = "com.whatsapp", id = "m${it % 5}", short = "Mama") }, emptyMap())
        val h = promptHits("ma", listOf(app("Maps")), emptySet(), listOf(link("mama")), ps, cs, max = 100)
        assertEquals(h.size, h.map { it.key }.toSet().size)
        val c = callHits("ma", cs, max = 100)
        assertEquals(c.size, c.map { it.key }.toSet().size)
    }
    @Test fun colonQueryGivesNoHits() =
        assertTrue(promptHits(":ma", listOf(app("Maps")), emptySet(), listOf(link(":mama")), listOf(pub(":Mama")), listOf(contact(":Mama", "1"))).isEmpty())
    @Test fun groupATieBreaksOnId() {
        val a = link("same", "https://a.org/1"); val b = link("same", "https://b.org/2")
        val ids = listOf(a.id, b.id).sorted()
        assertEquals(ids, promptHits("sa", emptyList(), emptySet(), listOf(a, b), emptyList(), emptyList()).map { it.key })
        assertEquals(ids, promptHits("sa", emptyList(), emptySet(), listOf(b, a), emptyList(), emptyList()).map { it.key })
    }
    @Test fun loadRuleEdges() {
        val min = 60_000L; val t = 100 * min
        assertFalse(shouldLoadShortcuts(t, t + 10 * min - 1, false, false, false))
        assertFalse(shouldLoadShortcuts(t, t - 5, false, false, true))
        assertFalse(shouldLoadShortcuts(t, t - 5, true, false, true))
    }
}
