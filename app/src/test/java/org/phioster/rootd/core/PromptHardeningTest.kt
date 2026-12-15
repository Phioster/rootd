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

    // Fix round 1: checked against the whole lists (by key), not the four shown hits.
    @Test fun heldHitStaysWhileItStillExists() {
        assertTrue(heldStillThere(ShortcutHit(chat), emptyList(), listOf(other, chat)))
        assertTrue(heldStillThere(TargetHit(link), listOf(link), emptyList()))
        // A shortcut named meanwhile (now a target) or a target that is also published: still there.
        assertTrue(heldStillThere(ShortcutHit(chat), listOf(chat.asTarget()), emptyList()))
        assertTrue(heldStillThere(TargetHit(chat.asTarget()), emptyList(), listOf(chat)))
    }

    @Test fun heldHitPushedOutOfTheTopFourStays() {
        // Many new chats now rank above it: the four shown rows no longer hold it, the lists still do.
        val many = (0 until 10).map { Published("com.whatsapp", "$it@a.aa", "Ma $it", "whatsapp", "chat") }
        val shown = promptHits("ma", emptyList(), emptySet(), emptyList(), many + chat, emptyList(), 4)
        assertFalse(shown.any { it.key == ShortcutHit(chat).key })
        assertTrue(heldStillThere(ShortcutHit(chat), emptyList(), many + chat))
    }

    @Test fun heldHitGoesWhenAReloadDropsIt() {
        assertFalse(heldStillThere(ShortcutHit(chat), emptyList(), listOf(other)))
        assertFalse(heldStillThere(ShortcutHit(chat), emptyList(), emptyList()))
        assertFalse(heldStillThere(TargetHit(link), emptyList(), listOf(chat)))
    }

    @Test fun aReloadedEqualShortcutCountsAsTheSame() {
        // A new list from the app with the same chat (a fresh object, a changed label) keeps the panel.
        val renamed = chat.copy(label = "Mama ❤")
        assertTrue(heldStillThere(ShortcutHit(chat), emptyList(), listOf(renamed)))
    }

    // ---- fix round 1: a load that finds RootD is not the home app leaves the list to be read again ----

    @Test fun noHostLeavesTheListDirtySoTheNextFocusLoads() {
        assertTrue(dirtyAfterLoad(ShortcutLoad.NO_HOST, dirtyNow = false))
        // Stamped just now, but dirty: the next focus (RootD home again) reads at once.
        val now = 1_000_000L
        assertTrue(shouldLoadShortcuts(loadedAtMs = now, nowMs = now + 1, dirty = dirtyAfterLoad(ShortcutLoad.NO_HOST, false), loading = false, paused = false))
        // Still never during the safe-start pause.
        assertFalse(shouldLoadShortcuts(now, now + 1, dirty = true, loading = false, paused = true))
    }

    @Test fun aDoneOrFailedLoadKeepsWhatTheAppsSaidMeanwhile() {
        assertFalse(dirtyAfterLoad(ShortcutLoad.DONE, dirtyNow = false))
        assertTrue(dirtyAfterLoad(ShortcutLoad.DONE, dirtyNow = true))
        assertFalse(dirtyAfterLoad(ShortcutLoad.FAILED, dirtyNow = false))
        assertTrue(dirtyAfterLoad(ShortcutLoad.FAILED, dirtyNow = true))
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
