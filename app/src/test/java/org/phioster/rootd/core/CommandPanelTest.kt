package org.phioster.rootd.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CommandPanelTest {
    private val mama = Contact("Mama", listOf(PhoneNumber("+49 231 1234", "mobile"), PhoneNumber("0231 999", "home")))
    private val max = Contact("Max", listOf(PhoneNumber("0170 555", "mobile")))
    private val contacts = listOf(mama, max)

    private fun panel(q: String, granted: Boolean = true, list: List<Contact> = contacts) = commandPanel(q, list, granted)
    private fun submit(q: String, granted: Boolean = true, list: List<Contact> = contacts) = commandSubmit(panel(q, granted, list)!!)

    // ---- which panel ----

    @Test fun noColonIsNoCommand() {
        assertNull(panel("mama"))
        assertNull(panel(""))
        assertNull(panel("  "))
    }

    @Test fun bareColonListsAllNineteenInTableOrder() {
        val p = panel(":") as CommandPanel.Commands
        assertEquals(COMMANDS, p.input.hits)
    }

    // Task 9: the 0.5.0 device spike is gone; `:spike` is unknown text like any other (Enter clears the field).
    @Test fun spikeIsUnknownTextNow() {
        for (q in listOf(":spike", "  :spike ", ":spike x")) {
            val p = panel(q) as CommandPanel.Commands
            assertTrue(q, p.input.hits.isEmpty())
            assertEquals(q, PromptCommand.Step(CommandStep.Clear), submit(q))
        }
    }

    @Test fun callWithANameShowsContactsDialledDirectly() {
        val p = panel(":call ma") as CommandPanel.Calls
        assertEquals(listOf("+49 231 1234", "0231 999", "0170 555"), p.hits.map { it.number.number })
        assertTrue(p.hits.all { it.direct })
        // Final review M4: a contact with more than one number shows the last four digits, so two rows never look alike.
        assertEquals("mobile …1234", p.hits[0].tag)
    }

    @Test fun callWithoutPermissionShowsAllowContacts() {
        assertEquals(CommandPanel.AllowContacts, panel(":call ma", granted = false))
        assertEquals(PromptCommand.AskContacts, submit(":call ma", granted = false))
    }

    @Test fun callWithANumberIsNoContactSearch() {
        val p = panel(":call 0231 1234", granted = false)
        assertTrue(p is CommandPanel.Commands)
        assertEquals(PromptCommand.Step(CommandStep.Run(CommandId.CALL, "0231 1234")), submit(":call 0231 1234", granted = false))
        // MMI codes go out as typed, through :call only.
        assertEquals(PromptCommand.Step(CommandStep.Run(CommandId.CALL, "*#*#4636#*#*")), submit(":call *#*#4636#*#*"))
    }

    @Test fun callWithoutArgumentFillsTheField() {
        assertTrue(panel(":call") is CommandPanel.Commands)
        assertEquals(PromptCommand.Step(CommandStep.Fill(":call ")), submit(":call"))
        assertEquals(PromptCommand.Step(CommandStep.Fill(":call ")), submit(":call "))
        assertEquals(PromptCommand.Step(CommandStep.Fill(":call ")), submit(":call ", granted = false))
    }

    // ---- what Enter does ----

    // Owner's decision 2026-12-15: a name is dialled by Enter only when written out; else Enter writes it out.
    @Test fun enterOnAPartNameWritesTheTopContactOut() {
        assertEquals(PromptCommand.Step(CommandStep.Fill(":call Mama")), submit(":call ma"))
        assertEquals(PromptCommand.Step(CommandStep.Fill(":call Mama")), submit(":call mam"))
        assertEquals(PromptCommand.Step(CommandStep.Fill(":call Mama")), submit(":call m"))
        // "max " is Max written out (the trailing space is folded away): it dials.
        assertEquals(PromptCommand.Call(CallHit(max, max.numbers[0], direct = true)), submit(":call max "))
    }

    @Test fun enterOnTheWrittenOutNameCallsTheTopRow() {
        val top = PromptCommand.Call(CallHit(mama, mama.numbers[0], direct = true))
        assertEquals(top, submit(":call mama"))
        assertEquals(top, submit(":call Mama"))
        assertEquals(top, submit(":CALL   MAMA "))
        // The fill and the next Enter: the second one dials.
        val fill = (submit(":call ma") as PromptCommand.Step).step as CommandStep.Fill
        assertEquals(top, submit(fill.text))
    }

    @Test fun sameFullNameTwiceDialsTheTopRowShown() {
        val other = Contact("Mama", listOf(PhoneNumber("0999 1", "work")))
        val list = listOf(mama, other)
        val p = commandPanel(":call mama", list, true) as CommandPanel.Calls
        assertEquals(PromptCommand.Call(p.hits.first()), commandSubmit(p))
    }

    @Test fun aNameWithOddCharactersFillsToSomethingThatDials() {
        val odd = Contact(cleanLabel("Ana  Lu\u200Bcia"), listOf(PhoneNumber("0170 1", "mobile")))
        val fill = (commandSubmit(commandPanel(":call ana", listOf(odd), true)!!) as PromptCommand.Step).step as CommandStep.Fill
        assertTrue(commandSubmit(commandPanel(fill.text, listOf(odd), true)!!) is PromptCommand.Call)
    }

    @Test fun aNumberRunsAtOnce() {
        assertEquals(PromptCommand.Step(CommandStep.Run(CommandId.CALL, "0171 1234567")), submit(":call 0171 1234567"))
    }

    @Test fun enterOnANameWithNoContactRunsCallForItsLine() {
        assertEquals(PromptCommand.Step(CommandStep.Run(CommandId.CALL, "zoe")), submit(":call zoe"))
    }

    @Test fun enterOnOtherCommandsIsCommandEnter() {
        for (q in listOf(":", ":s", ":t", ":r", ":p", ":c", ":cr", ":crash", ":timer", ":timer 5", ":timer x", ":alarm 7:30", ":yt cats", ":nosuch", ":wifi restart")) {
            assertEquals(q, PromptCommand.Step(commandEnter(commandInput(q)!!)), submit(q))
        }
        assertEquals(PromptCommand.Step(CommandStep.Fill(":crash")), submit(":cr"))
        assertEquals(PromptCommand.Step(CommandStep.Run(CommandId.CLAUDE, "")), submit(":c"))
    }

    // ---- what a tap on a row does ----

    @Test fun tapOnAContactRowDialsThatRowAtOnce() {
        val p = commandPanel(":call ma", contacts, true) as CommandPanel.Calls
        for (h in p.hits) assertEquals(PromptCommand.Call(h), contactRowTap(h))
    }

    @Test fun tapOnACommandRowIsCommandTap() {
        for (s in COMMANDS) assertEquals(PromptCommand.Step(commandTap(s)), commandRowTap(s))
    }

    // ---- fix round 1: contacts still loading ----

    @Test fun callWhileContactsLoadShowsLoadingAndEnterWaits() {
        val p = commandPanel(":call ma", emptyList(), contactsGranted = true, contactsReady = false)
        assertTrue(p is CommandPanel.LoadingContacts)
        assertEquals(PromptCommand.WaitForContacts, commandSubmit(p!!))
        // Without permission the question comes first; numbers never wait.
        assertEquals(CommandPanel.AllowContacts, commandPanel(":call ma", emptyList(), contactsGranted = false, contactsReady = false))
        assertTrue(commandPanel(":call 0231 1234", emptyList(), contactsGranted = true, contactsReady = false) is CommandPanel.Commands)
        assertTrue(commandPanel(":call", emptyList(), contactsGranted = true, contactsReady = false) is CommandPanel.Commands)
    }


    // ---- fix round 1: a fast second Enter after filling a crash command ----

    @Test fun onlyAFillOfAFullOnlyCommandArmsTheEnterGuard() {
        assertTrue(fillArmsEnterGuard(":crash"))
        assertTrue(fillArmsEnterGuard(":crashloop"))
        assertTrue(fillArmsEnterGuard(":wifi restart"))
        assertTrue(fillArmsEnterGuard(":call Mama"))
        assertFalse(fillArmsEnterGuard(":timer "))
        assertFalse(fillArmsEnterGuard(":call "))
        assertFalse(fillArmsEnterGuard(":wifi"))
    }

    @Test fun enterWithin400msOfTheFillIsIgnored() {
        assertTrue(enterTooSoon(armedAtMs = 1_000L, nowMs = 1_000L))
        assertTrue(enterTooSoon(armedAtMs = 1_000L, nowMs = 1_399L))
        assertFalse(enterTooSoon(armedAtMs = 1_000L, nowMs = 1_400L))
        assertFalse(enterTooSoon(armedAtMs = null, nowMs = 1_000L))
        assertFalse(enterTooSoon(armedAtMs = 5_000L, nowMs = 1_000L)) // a clock that went back never blocks
    }

    // ---- fix round 1: Enter runs what the panel shows as its top row ----

    private fun firstRowOf(p: CommandPanel): Any? = when (p) {
        is CommandPanel.Commands -> p.input.hits.firstOrNull()?.id
        is CommandPanel.Calls -> p.hits.firstOrNull()
        else -> null
    }

    @Test fun enterRunsTheTopRowForEveryPrefixOfEveryName() {
        val queries = ArrayList<String>()
        for (spec in COMMANDS) for (n in listOf(spec.name) + spec.aliases) for (k in 1..n.length) queries.add(":" + n.substring(0, k))
        queries += listOf(":call ma", ":call max", ":call m", ":call 0231 1234", ":call zoe", ":CALL Ma", ":call  ma ")
        queries += listOf(":call mama", ":call MAX", ":wifi restart", ":WIFI  RESTART", ":crash", ":crashloop", ":r", ":wifi r")
        val writtenOutOnly = setOf(CommandId.CRASH, CommandId.CRASHLOOP, CommandId.WIFI_RESTART)
        var checked = 0
        for (q in queries) {
            val p = commandPanel(q, contacts, contactsGranted = true, contactsReady = true)!!
            when (val c = commandSubmit(p)) {
                is PromptCommand.Call -> {
                    assertEquals(q, c.hit, firstRowOf(p))
                    // By name only when the name is written out in full.
                    assertEquals(q, c.hit.contact.name.lowercase(), commandInput(q)!!.arg.lowercase())
                    checked++
                }
                is PromptCommand.Step -> (c.step as? CommandStep.Run)?.let {
                    // `:call zoe` runs CALL only to say `no contact:`; its (empty) contact rows show nothing else.
                    if (p is CommandPanel.Calls) assertTrue(q, p.hits.isEmpty())
                    else assertEquals(q, it.id, firstRowOf(p))
                    if (it.id in writtenOutOnly) assertEquals(q, it.id, commandInput(q)!!.resolved?.id)
                    checked++
                }
                else -> Unit
            }
        }
        assertTrue(checked > 40)
        assertEquals(PromptCommand.Step(CommandStep.Fill(":wifi restart")), submit(":r"))
        assertEquals(PromptCommand.Step(CommandStep.Run(CommandId.WIFI_RESTART, "")), submit(":wifi restart"))
        assertEquals(PromptCommand.Step(CommandStep.Run(CommandId.WIFI_RESTART, "")), submit(":WIFI  RESTART"))
    }

    // ---- fix round 2: hostile contact names are callable by Enter after the fill ----

    private val hostileNames = listOf(
        "Anna 👩‍💻",                                   // ZWJ emoji
        "Fam 👨‍👩‍👧",                   // ZWJ family
        "Mi‌na",                                                            // ZWNJ
        "Kim 🇩🇪",                                          // flag sequence
        "Bo 👍🏽",                                           // skin tone
        "🏴󠁧󠁢󠁥󠁮󠁧󠁿 Fan", // emoji tag sequence
        "Pia x",                                                           // private use
        "José Nfd",                                                        // combining mark (NFD)
        "  Lea   Marie  ",                                                       // spaces
        "Z" + "y".repeat(59),                                                    // 60 code points
        "ÖMER Gross", "Ömer gross",                                              // case
        "Strauß",
        "Dr: Who",
        "0800 123",                                                              // only number characters
        "İlker Öz",                                                              // dotted capital I
        "Mina",                                                                  // differs from "Mi<ZWNJ>na" above only in a dropped character
    )

    private fun hostileContacts(): List<Contact> =
        contactsFrom(hostileNames.mapIndexed { i, n -> ContactRow(i.toLong(), n, "0170 ${1000 + i}", 2, false) })

    @Test fun everyTopRowIsCalledByTheEnterAfterItsFill() {
        val list = hostileContacts()
        assertEquals(hostileNames.size, list.size)
        var filled = 0
        for (c in list) {
            val cps = c.name.codePoints().toArray()
            for (k in 1..cps.size) {
                val q = ":call " + String(cps, 0, k)
                val p = commandPanel(q, list, contactsGranted = true) as? CommandPanel.Calls ?: continue
                val top = p.hits.firstOrNull() ?: continue
                val first = commandSubmit(p)
                // A name made of number characters fills a number, and a typed number is dialled as typed (round 3).
                val filledArg = ((first as? PromptCommand.Step)?.step as? CommandStep.Fill)?.text?.removePrefix(":call ")
                if (filledArg != null && dialable(filledArg) != null) {
                    val again = commandSubmit(commandPanel(":call $filledArg", list, contactsGranted = true)!!)
                    assertEquals(q, PromptCommand.Step(CommandStep.Run(CommandId.CALL, filledArg)), again)
                    continue
                }
                when (first) {
                    is PromptCommand.Call -> assertEquals(q, top, first.hit)
                    is PromptCommand.Step -> {
                        val fill = first.step as? CommandStep.Fill ?: throw AssertionError("$q -> $first")
                        val again = commandSubmit(commandPanel(fill.text, list, contactsGranted = true)!!)
                        assertEquals("$q -> ${fill.text}", PromptCommand.Call(top), again)
                        filled++
                    }
                    else -> throw AssertionError("$q -> $first")
                }
            }
        }
        assertTrue(filled > 50)
    }

    @Test fun zwjNameFillsAndCalls() {
        val list = hostileContacts()
        val anna = list.first { it.name.startsWith("Anna") }
        val fill = (commandSubmit(commandPanel(":call an", list, true)!!) as PromptCommand.Step).step as CommandStep.Fill
        assertEquals(PromptCommand.Call(CallHit(anna, anna.numbers[0], direct = true)), commandSubmit(commandPanel(fill.text, list, true)!!))
    }

    // Fix round 3 / owner's decision: a typed number only opens the dial pad with the typed text, whatever the contacts are called.
    @Test fun aTypedNumberOpensTheDialPadWithTheTypedText() {
        val named110 = Contact("110", listOf(PhoneNumber("0171 999", "mobile")))
        val nameless = Contact("0231 555", listOf(PhoneNumber("0170 1", "mobile"), PhoneNumber("0231 555", "home")))
        val list = listOf(named110, nameless)
        for ((q, n) in listOf(":call 110" to "110", ":call 0231 555" to "0231 555", ":call 0800 123" to "0800 123")) {
            val want = PromptCommand.Step(CommandStep.Run(CommandId.CALL, n))
            assertEquals(q, want, submit(q, list = list))
            assertEquals(q, want, submit(q, granted = false, list = list))
            assertEquals(q, want, commandSubmit(commandPanel(q, list, contactsGranted = true, contactsReady = false)!!))
            assertEquals(q, want, submit(q, list = emptyList()))
            assertTrue(q, commandPanel(q, list, contactsGranted = true) is CommandPanel.Commands)
        }
    }

    @Test fun namesThatDifferOnlyInADroppedCharacter() {
        val list = hostileContacts()
        val p = commandPanel(":call mina", list, contactsGranted = true) as CommandPanel.Calls
        val minas = p.hits.filter { callNameKey(it.contact.name) == "mina" }
        assertEquals(2, minas.size)
        assertEquals(PromptCommand.Call(p.hits[0]), commandSubmit(p))   // Enter: the top row
        // Each reachable by tap, with its own stored number.
        assertEquals(2, minas.map { it.number.number }.toSet().size)
        for (h in minas) {
            val tapped = (contactRowTap(h) as PromptCommand.Call).hit
            assertEquals(h.number.number, tapped.number.number)
            assertEquals(h.contact.name, tapped.contact.name)
        }
    }

    @Test fun aNameWithAnEmptyKeyIsNeverShownOrDialled() {
        val ghost = Contact("‍", listOf(PhoneNumber("0170 7", "mobile")))
        val list = hostileContacts() + ghost
        for (q in listOf("a", "m", "z", "0", "‍", "", " ")) {
            val p = commandPanel(":call $q", list, contactsGranted = true)
            if (p is CommandPanel.Calls) assertTrue(q, p.hits.none { it.contact == ghost })
            val c = p?.let { commandSubmit(it) }
            if (c is PromptCommand.Call) assertTrue(q, c.hit.contact != ghost)
        }
    }

    // ---- owner's decision 2026-12-15: a typed number only opens the dial pad ----

    @Test fun aTypedNumberOnlyOpensTheDialPadWithExactlyThatText() {
        val named110 = Contact("110", listOf(PhoneNumber("0171 999", "mobile")))
        for (n in listOf("110", "017", "0171 1234567", "*100#")) {
            for (list in listOf(listOf(named110, mama), emptyList())) for (granted in listOf(true, false)) for (ready in listOf(true, false)) {
                val c = commandSubmit(commandPanel(":call $n", list, granted, ready)!!)
                assertEquals("$n $granted $ready", PromptCommand.Step(CommandStep.Run(CommandId.CALL, n)), c)
            }
            assertEquals(n, TypedCall.OpenDialer(n), typedCall(n))
        }
        assertEquals(TypedCall.NoContact("no contact: zoe"), typedCall("zoe"))
    }

    // ---- Task 9 ruling: one digit makes a number; short codes open the dial pad too ----

    @Test fun shortNumbersAndCodesOnlyOpenTheDialPad() {
        val named12 = Contact("12", listOf(PhoneNumber("0171 999", "mobile")))
        for (n in listOf("1", "12", "*#06#", "#31#")) {
            for (list in listOf(listOf(named12, mama), emptyList())) for (granted in listOf(true, false)) for (ready in listOf(true, false)) {
                val p = commandPanel(":call $n", list, granted, ready)!!
                assertTrue("$n $granted $ready", p is CommandPanel.Commands)
                assertEquals("$n $granted $ready", PromptCommand.Step(CommandStep.Run(CommandId.CALL, n)), commandSubmit(p))
            }
            assertEquals(n, TypedCall.OpenDialer(n), typedCall(n))
        }
    }

    @Test fun aSignAloneIsNoNumber() {
        for (n in listOf("+", "-")) {
            assertTrue(n, panel(":call $n") is CommandPanel.Calls)
            assertTrue(n, typedCall(n) is TypedCall.NoContact)
        }
    }

    // ---- Task 9: a tap on the command row keeps a typed argument ----

    private fun spec(id: CommandId) = COMMANDS.first { it.id == id }

    @Test fun tapOnTheCallRowKeepsATypedNumber() {
        val input = commandInput(":call 0171 1234")!!
        assertEquals(PromptCommand.Step(CommandStep.Run(CommandId.CALL, "0171 1234")), commandRowTap(spec(CommandId.CALL), input))
        // Without an argument, or on another row, a tap fills as before.
        assertEquals(PromptCommand.Step(CommandStep.Fill(":call ")), commandRowTap(spec(CommandId.CALL), commandInput(":call")!!))
        assertEquals(PromptCommand.Step(CommandStep.Fill(":call ")), commandRowTap(spec(CommandId.CALL), commandInput(":ca")!!))
        assertEquals(PromptCommand.Step(CommandStep.Fill(":call ")), commandRowTap(spec(CommandId.CALL), null))
    }

    @Test fun tapOnARowWithItsArgumentDoesWhatEnterDoes() {
        for (q in listOf(":timer 5", ":timer x", ":alarm 7:30", ":yt cats", ":maps dortmund hbf", ":web rootd")) {
            val input = commandInput(q)!!
            assertEquals(q, PromptCommand.Step(commandEnter(input)), commandRowTap(input.resolved!!, input))
        }
        // A fullOnly command and one without argument are unchanged by what is typed.
        for (q in listOf(":r", ":wifi r", ":cr", ":t", ":wifi restart")) {
            val input = commandInput(q)!!
            for (s in input.hits) assertEquals("$q ${s.name}", PromptCommand.Step(commandTap(s)), commandRowTap(s, input))
        }
    }
}
