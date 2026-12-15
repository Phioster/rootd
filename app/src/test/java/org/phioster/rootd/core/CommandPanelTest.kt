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

    @Test fun spikeIsTheExactTextOnly() {
        assertEquals(CommandPanel.Spike, panel(":spike"))
        assertEquals(CommandPanel.Spike, panel("  :spike "))
        assertTrue(panel(":spik") is CommandPanel.Commands)
        assertTrue(panel(":spike x") is CommandPanel.Commands)
        assertEquals(PromptCommand.Spike, submit(":spike"))
    }

    @Test fun callWithANameShowsContactsDialledDirectly() {
        val p = panel(":call ma") as CommandPanel.Calls
        assertEquals(listOf("+49 231 1234", "0231 999", "0170 555"), p.hits.map { it.number.number })
        assertTrue(p.hits.all { it.direct })
        assertEquals("mobile", p.hits[0].tag)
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
}
