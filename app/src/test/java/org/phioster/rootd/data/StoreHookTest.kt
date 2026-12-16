package org.phioster.rootd.data

import java.io.File
import java.util.concurrent.atomic.AtomicReference
import kotlin.concurrent.thread
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.phioster.rootd.core.AppItem
import org.phioster.rootd.core.HomeLayout
import org.phioster.rootd.core.RootdSettings

class StoreHookTest {
    @get:Rule val tmp = TemporaryFolder()

    private val scope = CoroutineScope(Dispatchers.Unconfined)
    private val app = AppItem(1, 0, 0, 0, "com.example/.Main")

    private fun settings() = SettingsStore(File(tmp.root, "settings.json"), scope)
    private fun layout() = LayoutStore(File(tmp.root, "layout.json"), scope)

    @Test fun settingsChangeCallsTheHookOnceWithTheOldValue() {
        val s = settings()
        val old = s.settings.value
        val calls = mutableListOf<RootdSettings>()
        s.onChanged = { calls += it }
        s.update { it.copy(paletteId = "japan neon") }
        assertEquals(listOf(old), calls)
        assertEquals("japan neon", s.settings.value.paletteId)
    }

    @Test fun settingsUpdateWithoutDifferenceCallsNothing() {
        val s = settings()
        val calls = mutableListOf<RootdSettings>()
        s.onChanged = { calls += it }
        s.update { it }
        assertEquals(emptyList<RootdSettings>(), calls)
    }

    @Test fun settingsHookThatThrowsKeepsTheChange() {
        val s = settings()
        s.onChanged = { error("boom") }
        s.update { it.copy(paletteId = "japan neon") }
        assertEquals("japan neon", s.settings.value.paletteId)
    }

    @Test fun settingsHookRunsOnTheChangingThread() {
        val s = settings()
        val old = s.settings.value
        val seen = AtomicReference<Pair<Thread, RootdSettings>?>(null)
        s.onChanged = { seen.set(Thread.currentThread() to it) }
        val t = thread { s.update { it.copy(paletteId = "japan neon") } }
        t.join()
        assertSame(t, seen.get()?.first)
        assertEquals(old, seen.get()?.second)
    }

    @Test fun layoutChangeCallsTheHookOnceWithTheOldValue() {
        val l = layout()
        val old = l.layout.value
        val calls = mutableListOf<HomeLayout>()
        l.onChanged = { calls += it }
        l.update { it.copy(items = listOf(app), nextId = 2) }
        assertEquals(listOf(old), calls)
        assertEquals(listOf(app), l.layout.value.items)
    }

    @Test fun layoutUpdateWithoutDifferenceCallsNothing() {
        val l = layout()
        val calls = mutableListOf<HomeLayout>()
        l.onChanged = { calls += it }
        l.update { it }
        assertEquals(emptyList<HomeLayout>(), calls)
    }

    @Test fun layoutHookThatThrowsKeepsTheChange() {
        val l = layout()
        l.onChanged = { error("boom") }
        l.update { it.copy(items = listOf(app), nextId = 2) }
        assertEquals(listOf(app), l.layout.value.items)
    }

    @Test fun layoutHookRunsOnTheChangingThread() {
        val l = layout()
        val old = l.layout.value
        val seen = AtomicReference<Pair<Thread, HomeLayout>?>(null)
        l.onChanged = { seen.set(Thread.currentThread() to it) }
        val t = thread { l.update { it.copy(items = listOf(app), nextId = 2) } }
        t.join()
        assertSame(t, seen.get()?.first)
        assertEquals(old, seen.get()?.second)
    }
}
