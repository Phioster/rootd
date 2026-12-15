package org.phioster.rootd.core

import org.junit.Assert.assertEquals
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

    @Test fun enterOnContactsCallsTheTopOne() {
        assertEquals(PromptCommand.Call(CallHit(mama, mama.numbers[0], direct = true)), submit(":call ma"))
    }

    @Test fun enterOnANameWithNoContactRunsCallForItsLine() {
        assertEquals(PromptCommand.Step(CommandStep.Run(CommandId.CALL, "zoe")), submit(":call zoe"))
        // Contacts not loaded yet: the same, never a guessed call.
        assertEquals(PromptCommand.Step(CommandStep.Run(CommandId.CALL, "ma")), submit(":call ma", list = emptyList()))
    }

    @Test fun enterOnOtherCommandsIsCommandEnter() {
        for (q in listOf(":", ":s", ":t", ":r", ":p", ":c", ":cr", ":crash", ":timer", ":timer 5", ":timer x", ":alarm 7:30", ":yt cats", ":nosuch", ":wifi restart")) {
            assertEquals(q, PromptCommand.Step(commandEnter(commandInput(q)!!)), submit(q))
        }
        assertEquals(PromptCommand.Step(CommandStep.Fill(":crash")), submit(":cr"))
        assertEquals(PromptCommand.Step(CommandStep.Run(CommandId.CLAUDE, "")), submit(":c"))
    }

    // ---- what a tap on a row does ----

    @Test fun tapOnACommandRowIsCommandTap() {
        for (s in COMMANDS) assertEquals(PromptCommand.Step(commandTap(s)), commandRowTap(s))
    }
}
