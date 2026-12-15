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
}

/**
 * The prompt's command mode for [query]; null when the query is no command. A `:call` argument that is neither
 * blank nor a number ([dialable]) is a name: the contacts that match it, `allow contacts` without [contactsGranted],
 * or `loading contacts` while no read has finished or one is running ([contactsReady] false).
 */
fun commandPanel(query: String, contacts: List<Contact>, contactsGranted: Boolean, contactsReady: Boolean = true): CommandPanel? {
    val input = commandInput(query) ?: return null
    if (input.resolved?.id == CommandId.CALL && input.arg.isNotBlank()) {
        // A typed number is always dialled exactly as typed: no contact rows, no waiting, whatever the contacts are
        // called (a nameless contact's display name is one of its numbers) and whether they are read or allowed.
        if (dialable(input.arg) != null) return CommandPanel.Commands(input)
        return when {
            !contactsGranted -> CommandPanel.AllowContacts
            !contactsReady -> CommandPanel.LoadingContacts(input)
            else -> CommandPanel.Calls(input, callHits(input.arg, contacts))
        }
    }
    return CommandPanel.Commands(input)
}

/**
 * The one form in which `:call` compares a contact's name with what is typed: cleaned exactly as a typed argument
 * ([cleanCommandText]: whitespace folded, invisible format, private-use and unassigned characters dropped), lowercase.
 * [callHits] matches on it, and Enter compares with it, so the text a Fill writes (the name cleaned the same way)
 * always finds and calls the row it came from.
 */
fun callNameKey(s: String): String = cleanCommandText(s, MAX_CALL_NAME).lowercase(java.util.Locale.ROOT)

private const val MAX_CALL_NAME = 100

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
            callNameKey(panel.input.arg) == top.contact.callKey -> PromptCommand.Call(top)
            else -> PromptCommand.Step(CommandStep.Fill(":call " + cleanCommandText(top.contact.name, MAX_CALL_NAME)))
        }
    }
    CommandPanel.AllowContacts -> PromptCommand.AskContacts
    is CommandPanel.LoadingContacts -> PromptCommand.WaitForContacts
}

/**
 * A tap on a command row. When the field already holds that command with its argument (`:call 0171 1234`, `:timer 5`:
 * [input] resolved to [spec] with a non-empty argument), the tap does what Enter does instead of writing `:call `
 * over the typed argument; otherwise it is [commandTap]. Commands without an argument and the written-out-only ones
 * are unchanged.
 */
fun commandRowTap(spec: CommandSpec, input: CommandInput? = null): PromptCommand =
    if (input != null && input.resolved == spec && spec.arg != ArgKind.NONE && !spec.fullOnly && input.arg.isNotEmpty())
        PromptCommand.Step(commandEnter(input))
    else PromptCommand.Step(commandTap(spec))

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

/** What `:call` does with a typed argument that reached it as text (not as a chosen contact row). */
sealed interface TypedCall {
    /** The phone app's dial pad with exactly this text filled in; nothing is dialled (owner's decision 2026-12-15). */
    data class OpenDialer(val number: String) : TypedCall
    data class NoContact(val line: String) : TypedCall
}

/**
 * A typed number (any [dialable] text: short ones, emergency numbers, MMI codes like `*100#`) only opens the dial pad
 * with exactly what was typed; it never dials and never asks for CALL_PHONE. Direct dialling exists only for a contact
 * chosen by name. Anything else that gets here is a name with no contact.
 */
fun typedCall(arg: String): TypedCall =
    if (dialable(arg) != null) TypedCall.OpenDialer(arg) else TypedCall.NoContact("no contact: $arg")
