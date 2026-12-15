package org.phioster.rootd.core

/** What the prompt shows while its query starts with `:` (spec 7.17). */
sealed interface CommandPanel {
    /** The command rows: [CommandInput.hits], the first one marked. */
    data class Commands(val input: CommandInput) : CommandPanel
    /** `:call <name>`: the contacts that match, dialled directly (may be empty: no contact). */
    data class Calls(val input: CommandInput, val hits: List<CallHit>) : CommandPanel
    /** `:call <name>` without the contacts permission: the one row `allow contacts`. */
    data object AllowContacts : CommandPanel
    /** `:call <name>` with the permission but no finished read yet (or one running): a dim `loading contacts` row. */
    data class LoadingContacts(val input: CommandInput) : CommandPanel
    /** The 0.5.0 device spike's panel, for the exact text `:spike` only; not a command of the table (Task 9 removes it). */
    data object Spike : CommandPanel
}

/** What Enter or a tap on a row does in command mode. */
sealed interface PromptCommand {
    data class Step(val step: CommandStep) : PromptCommand
    /** Dial this contact's number directly (`:call` only). */
    data class Call(val hit: CallHit) : PromptCommand
    /** Ask for the contacts permission (or open RootD's app page when Android will not ask). */
    data object AskContacts : PromptCommand
    /** The contacts are still being read: Enter does nothing (no call, no line) until the list is there. */
    data object WaitForContacts : PromptCommand
    data object Spike : PromptCommand
}

/**
 * The prompt's command mode for [query]; null when the query is no command. A `:call` argument that is neither
 * blank nor a number ([dialable]) is a name: the contacts that match it, `allow contacts` without [contactsGranted],
 * or `loading contacts` while no read has finished or one is running ([contactsReady] false).
 */
fun commandPanel(query: String, contacts: List<Contact>, contactsGranted: Boolean, contactsReady: Boolean = true): CommandPanel? {
    if (query.trim() == ":spike") return CommandPanel.Spike
    val input = commandInput(query) ?: return null
    if (input.resolved?.id == CommandId.CALL && input.arg.isNotBlank() && dialable(input.arg) == null) {
        return when {
            !contactsGranted -> CommandPanel.AllowContacts
            !contactsReady -> CommandPanel.LoadingContacts(input)
            else -> CommandPanel.Calls(input, callHits(input.arg, contacts))
        }
    }
    return CommandPanel.Commands(input)
}

/** A name as Enter compares it: cleaned like a typed argument, lowercase. */
private fun nameKey(s: String): String = cleanCommandText(s, 100).lowercase(java.util.Locale.ROOT)

/**
 * Enter. Behind `:call <name>` (owner's decision 2026-12-15: dialled only when written out): the top contact row is
 * dialled when the typed name is that contact's full name; otherwise the full name is written into the field
 * (`:call Mama`) and the next Enter dials; with no contact, `:call` runs with the name and says `no contact:`.
 * Every other case is [commandEnter] (where `:crash`, `:crashloop` and `:wifi restart` run only written out).
 */
fun commandSubmit(panel: CommandPanel): PromptCommand = when (panel) {
    is CommandPanel.Commands -> PromptCommand.Step(commandEnter(panel.input))
    is CommandPanel.Calls -> {
        val top = panel.hits.firstOrNull()
        when {
            top == null -> PromptCommand.Step(commandEnter(panel.input))
            nameKey(panel.input.arg) == nameKey(top.contact.name) -> PromptCommand.Call(top)
            else -> PromptCommand.Step(CommandStep.Fill(":call " + cleanCommandText(top.contact.name, 100)))
        }
    }
    CommandPanel.AllowContacts -> PromptCommand.AskContacts
    is CommandPanel.LoadingContacts -> PromptCommand.WaitForContacts
    CommandPanel.Spike -> PromptCommand.Spike
}

/** A tap on a command row. */
fun commandRowTap(spec: CommandSpec): PromptCommand = PromptCommand.Step(commandTap(spec))

/** How long Enter is ignored after a command that acts only written out was written into the field (a fast double Enter). */
const val FILL_ENTER_GUARD_MS = 400L

/**
 * Whether filling the field with [text] arms the Enter guard: the commands that act only written out (`:crash`,
 * `:crashloop`, `:wifi restart`) and a contact's full name behind `:call `.
 */
fun fillArmsEnterGuard(text: String): Boolean =
    COMMANDS.any { it.fullOnly && text == ":${it.name}" } || (text.startsWith(":call ") && text.length > ":call ".length)

/** An Enter at [nowMs] within [FILL_ENTER_GUARD_MS] after the guard was armed at [armedAtMs] (null: not armed) is ignored. */
fun enterTooSoon(armedAtMs: Long?, nowMs: Long): Boolean =
    armedAtMs != null && nowMs >= armedAtMs && nowMs - armedAtMs < FILL_ENTER_GUARD_MS

/** A tap on a contact row behind `:call`: an explicit choice of exactly that row and number, dialled at once. */
fun contactRowTap(hit: CallHit): PromptCommand = PromptCommand.Call(hit)
