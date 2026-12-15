package org.phioster.rootd.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

// Task 9 (hardening pass): two small decisions of the prompt that were left to the UI.
class PromptHardeningTest {
    private val chat = Published("com.whatsapp", "123@a.aa", "Mama", "whatsapp", "chat")
    private val other = Published("com.whatsapp", "456@a.aa", "Max", "whatsapp", "chat")
    private val link = Target(TargetKind.LINK, name = "wiki", label = "wiki.org", uri = "https://wiki.org")
    private val spotify = AppEntry("Spotify", "p.spotify", "p.spotify.Main")

    // ---- the hold panel closes when a reload drops the held hit ----

    @Test fun heldHitStaysWhileItIsAmongTheHits() {
        val held = ShortcutHit(chat)
        assertTrue(heldStillThere(held, listOf(AppHit(spotify), ShortcutHit(chat), ShortcutHit(other))))
        assertTrue(heldStillThere(TargetHit(link), listOf(TargetHit(link))))
    }

    @Test fun heldHitGoesWhenAReloadDropsIt() {
        assertFalse(heldStillThere(ShortcutHit(chat), listOf(AppHit(spotify), ShortcutHit(other))))
        assertFalse(heldStillThere(ShortcutHit(chat), emptyList()))
        assertFalse(heldStillThere(TargetHit(link), listOf(ShortcutHit(chat))))
    }

    @Test fun aReloadedEqualShortcutCountsAsTheSame() {
        // A new list from the app with the same chat (a fresh object, a changed label) keeps the panel.
        val renamed = chat.copy(label = "Mama ❤")
        assertTrue(heldStillThere(ShortcutHit(chat), listOf(ShortcutHit(renamed))))
    }

    // ---- a caller's line over the command rows belongs to the text typed when it came ----

    @Test fun callerLineShowsWhileTheTextIsUnchanged() {
        assertEquals("contacts denied", callerLineOverRows("contacts denied", ":call ma", ":call ma"))
    }

    @Test fun callerLineGoesOnceTheTextChanged() {
        assertNull(callerLineOverRows("contacts denied", ":call ma", ":call max"))
        assertNull(callerLineOverRows("contacts denied", ":call ma", ":call m"))
        // Said in the empty field (`app not found`), then `:` typed: not drawn over the command rows.
        assertNull(callerLineOverRows("app not found", "", ":"))
    }

    @Test fun noCallerLineOverRowsInTheEmptyFieldOrWithoutMessage() {
        assertNull(callerLineOverRows("app not found", "", ""))
        assertNull(callerLineOverRows(null, ":call ma", ":call ma"))
        assertNull(callerLineOverRows("x", null, ":call ma"))
    }
}

class CommandTextCapTest {
    // Task 9: a fold that reaches the cap never leaves a trailing space.
    @Test fun noTrailingSpaceAtTheCap() {
        assertEquals("abcd", cleanCommandText("abcd efg", 5))
        assertEquals("ab", cleanCommandText("ab  \n cd", 3))
        assertEquals("ab cd", cleanCommandText("ab   cd", 5))
        assertEquals("ab c", cleanCommandText("ab c", 4))
    }

    @Test fun anArgumentCutAtTheCapHasNoTrailingSpace() {
        val arg = commandInput(":web " + "a".repeat(99) + " b")!!.arg
        assertEquals("a".repeat(99), arg)
    }
}
