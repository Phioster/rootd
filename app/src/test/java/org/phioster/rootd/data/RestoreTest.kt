package org.phioster.rootd.data

import java.io.File
import java.time.ZoneId
import java.time.ZonedDateTime
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.phioster.rootd.core.AppItem
import org.phioster.rootd.core.GridItem
import org.phioster.rootd.core.HomeLayout
import org.phioster.rootd.core.RootdSettings
import org.phioster.rootd.core.SAFE_START_LINE
import org.phioster.rootd.core.SAVE_FAILED_LINE
import org.phioster.rootd.core.StateBody
import org.phioster.rootd.core.StateCheck
import org.phioster.rootd.core.StateKind
import org.phioster.rootd.core.StateMeta
import org.phioster.rootd.core.WidgetItem
import org.phioster.rootd.core.checkState
import org.phioster.rootd.core.encodeLayout
import org.phioster.rootd.core.encodeSettings
import org.phioster.rootd.core.encodeState

class RestoreTest {
    @get:Rule val tmp = TemporaryFolder()

    private val zone = ZoneId.of("Europe/Berlin")
    private var now = ZonedDateTime.of(2026, 12, 16, 10, 0, 0, 0, zone).toInstant().toEpochMilli()
    private var safe = false
    private val scope = CoroutineScope(Dispatchers.Unconfined)

    private val s1 = RootdSettings(paletteId = "japan neon")
    private val l1 = HomeLayout(listOf(AppItem(1, 0, 0, 0, "a/.A")), 2)
    private val s0 = RootdSettings(paletteId = "matrix", dock = listOf("a/.A"))
    private val l0 = HomeLayout(listOf(AppItem(5, 0, 1, 1, "a/.A")), 6)

    /**
     * Runs [block] at once on the Unconfined scope, as the app does it: work the block starts (a refresh, the
     * removal collector) is done before this returns. Fails when the block suspends for real.
     */
    private fun <T> sync(block: suspend () -> T): T {
        var result: Result<T>? = null
        scope.launch { result = runCatching { block() } }
        return checkNotNull(result) { "the block suspended" }.getOrThrow()
    }

    private fun w(id: Long, wid: Int, provider: String, col: Int = 0, row: Int = 0) =
        WidgetItem(id, 0, col, row, 1, 1, wid, provider)

    /** Ids from 100 up (or from [ids] first); bind refusal, configure and a throw per provider. */
    private class FakeBinder(
        var refuse: Set<String> = emptySet(),
        var configure: Set<String> = emptySet(),
        var throwOn: Set<String> = emptySet(),
        val ids: ArrayDeque<Int> = ArrayDeque(),
    ) : WidgetBinder {
        var next = 100
        var calls = 0
        val allocated = mutableListOf<Int>()
        val deleted = mutableListOf<Int>()
        val settled = mutableListOf<Int>()
        val providerOf = HashMap<Int, String>()
        var onBind: (() -> Unit)? = null
        /** Ids the service no longer has (a `widget unavailable` cell): not bound to anything. */
        var dead: Set<Int> = emptySet()

        override fun isBound(widgetId: Int, provider: String): Boolean = widgetId !in dead

        override fun allocate(): Int? {
            calls++
            val id = ids.removeFirstOrNull() ?: next++
            allocated += id
            return id
        }

        override fun bindIfAllowed(widgetId: Int, provider: String): Boolean {
            calls++
            onBind?.invoke()
            if (provider in throwOn) error("widget service")
            providerOf[widgetId] = provider
            return provider !in refuse
        }

        override fun needsConfigure(widgetId: Int): Boolean {
            calls++
            return providerOf[widgetId] in configure
        }

        override fun settle(widgetId: Int) {
            calls++
            settled += widgetId
        }

        override fun delete(widgetId: Int) {
            calls++
            deleted += widgetId
        }
    }

    private inner class Env(
        settings: RootdSettings = s1,
        layout: HomeLayout = l1,
        val binder: FakeBinder = FakeBinder(),
        isInstalled: (String) -> Boolean = { true },
        appKeys: Set<String>? = null,
    ) {
        init {
            File(tmp.root, "settings.json").writeText(encodeSettings(settings))
            File(tmp.root, "layout.json").writeText(encodeLayout(layout))
        }

        val settings = SettingsStore(File(tmp.root, "settings.json"), scope)
        val layout = LayoutStore(File(tmp.root, "layout.json"), scope)
        val removed = mutableListOf<GridItem>()
        val store = BackupStore(File(tmp.root, "backups"))
        val backups = Backups(
            store, this.settings, this.layout,
            binder = { binder },
            isInstalled = isInstalled,
            installedAppKeys = { appKeys },
            safeStart = { safe },
            versionName = "0.6.0", versionCode = 60,
            scope = scope,
            io = Dispatchers.Unconfined, main = Dispatchers.Unconfined,
            clock = { now }, zone = { zone },
        ).also { it.watch() }

        init {
            scope.launch { this@Env.layout.removed.collect { removed += it } }
        }

        fun restore(body: StateBody): String? = sync { backups.restoreNow(body) }
        fun befores() = store.list().filter { it.kind == StateKind.BEFORE_RESTORE }
        fun autos() = store.list().filter { it.kind == StateKind.AUTO }
        fun body(meta: StateMeta): StateBody = (checkState(store.read(meta), 60) as StateCheck.Ok).body
        fun removedWidgetIds() = removed.filterIsInstance<WidgetItem>().map { it.widgetId }
        fun unchanged() {
            assertEquals(s1, settings.settings.value)
            assertEquals(l1, layout.layout.value)
        }
    }

    @Test fun restoreWritesBeforeRestoreFirstThenSwitchesBoth() {
        val e = Env()
        assertEquals("restored", e.restore(StateBody(s0, l0)))
        assertEquals(s0, e.settings.settings.value)
        assertEquals(l0, e.layout.layout.value)
        val befores = e.befores()
        assertEquals(1, befores.size)
        assertEquals(StateBody(s1, l1), e.body(befores[0]))
        assertEquals(befores, e.backups.states.value)
        val note = e.backups.note.value!!
        assertEquals("restored", note.text)
        assertTrue(note.ok)
        e.backups.noteShown(note.id)
        assertNull(e.backups.note.value)
    }

    @Test fun beforeRestoreFailsNothingChanges() {
        File(tmp.root, "backups").writeText("not a directory")
        val e = Env()
        val state = StateBody(s0, l0.copy(items = l0.items + w(6, 9, "b.b/.B", col = 2), nextId = 7))
        assertEquals(SAVE_FAILED_LINE, e.restore(state))
        e.unchanged()
        assertEquals(0, e.binder.calls)
        val note = e.backups.note.value!!
        assertEquals(SAVE_FAILED_LINE, note.text)
        assertEquals(false, note.ok)
    }

    @Test fun widgetsFollowThePlan() {
        val current = HomeLayout(listOf(w(1, 7, "a.a/.A"), w(2, 8, "e.e/.E", col = 2)), 3)
        val e = Env(
            layout = current,
            binder = FakeBinder(configure = setOf("c.c/.C")),
            isInstalled = { it != "d.d" },
        )
        val state = HomeLayout(
            listOf(
                w(10, 7, "a.a/.A", row = 2),
                w(11, 9, "b.b/.B", col = 1),
                w(12, 11, "c.c/.C", col = 2),
                w(13, 13, "d.d/.D", col = 3),
            ),
            14,
        )
        assertEquals("restored", e.restore(StateBody(s0, state)))
        val expected = HomeLayout(
            listOf(
                w(10, 7, "a.a/.A", row = 2),
                w(11, 100, "b.b/.B", col = 1),
                w(12, -1, "c.c/.C", col = 2),
            ),
            14,
        )
        assertEquals(expected, e.layout.layout.value)
        assertEquals(listOf(101), e.binder.deleted)
        assertEquals(listOf(100), e.binder.settled)
        assertEquals(listOf(8), e.removedWidgetIds())
    }

    @Test fun bindRefusedBecomesPlaceholder() {
        val e = Env(binder = FakeBinder(refuse = setOf("b.b/.B")))
        assertEquals("restored", e.restore(StateBody(s0, HomeLayout(listOf(w(10, 9, "b.b/.B")), 11))))
        assertEquals(listOf(-1), e.layout.layout.value.items.filterIsInstance<WidgetItem>().map { it.widgetId })
        assertEquals(listOf(100), e.binder.deleted)
        assertEquals(emptyList<Int>(), e.binder.settled)
    }

    @Test fun foreignIdsNeverKept() {
        val e = Env(layout = HomeLayout(listOf(w(1, 7, "y.y/.Y")), 2))
        assertEquals("restored", e.restore(StateBody(s0, HomeLayout(listOf(w(10, 7, "x.x/.X")), 11))))
        assertEquals(listOf(100), e.layout.layout.value.items.filterIsInstance<WidgetItem>().map { it.widgetId })
        assertEquals(listOf(7), e.removedWidgetIds())
        assertEquals(listOf(100), e.binder.settled)
    }

    @Test fun boundIdsThatAreTakenOrNotPositiveBecomePlaceholders() {
        val current = HomeLayout(listOf(w(1, 7, "a.a/.A")), 2)
        val e = Env(layout = current, binder = FakeBinder(ids = ArrayDeque(listOf(7, 0, -3))))
        val state = HomeLayout(
            listOf(
                w(10, 7, "a.a/.A"),
                w(11, 9, "b.b/.B", col = 1),
                w(12, 10, "b.b/.B", col = 2),
                w(13, 11, "b.b/.B", col = 3),
                w(14, 12, "b.b/.B", row = 1),
            ),
            15,
        )
        assertEquals("restored", e.restore(StateBody(s0, state)))
        assertEquals(
            listOf(7, -1, -2, -3, 100),
            e.layout.layout.value.items.filterIsInstance<WidgetItem>().map { it.widgetId },
        )
        assertEquals(emptyList<Int>(), e.binder.deleted)
        // 7 came back from the binder although the layout holds it: settled (in use), never deleted.
        assertEquals(listOf(7, 100), e.binder.settled)
        assertEquals(emptyList<Int>(), e.removedWidgetIds())
    }

    @Test fun takenIdIsSettledNotDeleted() {
        val e = Env(
            layout = HomeLayout(listOf(w(1, 7, "a.a/.A")), 2),
            binder = FakeBinder(ids = ArrayDeque(listOf(7))),
        )
        val state = HomeLayout(listOf(w(10, 7, "a.a/.A"), w(11, 9, "b.b/.B", col = 1)), 12)
        assertEquals("restored", e.restore(StateBody(s0, state)))
        assertEquals(listOf(7, -1), e.layout.layout.value.items.filterIsInstance<WidgetItem>().map { it.widgetId })
        assertEquals(listOf(7), e.binder.settled)
        assertEquals(emptyList<Int>(), e.binder.deleted)
    }

    @Test fun idHandedOutTwiceAfterItsDeleteIsDeletedAgain() {
        // The first bind is refused (100 deleted); the service hands out 100 again: on no home screen, held by no
        // item, so it is given back too instead of leaking.
        val e = Env(binder = FakeBinder(refuse = setOf("b.b/.B"), ids = ArrayDeque(listOf(100, 100))))
        val state = HomeLayout(listOf(w(10, 9, "b.b/.B"), w(11, 10, "c.c/.C", col = 1)), 12)
        assertEquals("restored", e.restore(StateBody(s0, state)))
        assertEquals(listOf(-1, -2), e.layout.layout.value.items.filterIsInstance<WidgetItem>().map { it.widgetId })
        assertEquals(listOf(100, 100), e.binder.deleted)
        assertEquals(emptyList<Int>(), e.binder.settled)
    }

    @Test fun idHandedOutTwiceWhileHeldStaysWithItsItem() {
        // 100 is bound to the first item; handed out again for the second, it is neither deleted nor settled
        // twice: the first item keeps it.
        val e = Env(binder = FakeBinder(ids = ArrayDeque(listOf(100, 100))))
        val state = HomeLayout(listOf(w(10, 9, "b.b/.B"), w(11, 10, "c.c/.C", col = 1)), 12)
        assertEquals("restored", e.restore(StateBody(s0, state)))
        assertEquals(listOf(100, -1), e.layout.layout.value.items.filterIsInstance<WidgetItem>().map { it.widgetId })
        assertEquals(emptyList<Int>(), e.binder.deleted)
        assertEquals(listOf(100), e.binder.settled)
    }

    @Test fun deadIdOnTheHomeScreenIsBoundAnew() {
        // The layout still holds 7, but the service lost it (`widget unavailable`): the restore binds it anew.
        val e = Env(layout = HomeLayout(listOf(w(1, 7, "a.a/.A")), 2), binder = FakeBinder().apply { dead = setOf(7) })
        assertEquals("restored", e.restore(StateBody(s0, HomeLayout(listOf(w(10, 7, "a.a/.A")), 11))))
        assertEquals(listOf(100), e.layout.layout.value.items.filterIsInstance<WidgetItem>().map { it.widgetId })
        assertEquals(listOf(100), e.binder.settled)
        assertEquals(listOf(7), e.removedWidgetIds())
    }

    @Test fun liveIdOnTheHomeScreenIsKept() {
        val e = Env(layout = HomeLayout(listOf(w(1, 7, "a.a/.A")), 2))
        assertEquals("restored", e.restore(StateBody(s0, HomeLayout(listOf(w(10, 7, "a.a/.A", row = 1)), 11))))
        assertEquals(listOf(7), e.layout.layout.value.items.filterIsInstance<WidgetItem>().map { it.widgetId })
        assertEquals(emptyList<Int>(), e.binder.allocated)
        assertEquals(emptyList<Int>(), e.removedWidgetIds())
    }

    @Test fun keptWidgetGoneMeanwhileBecomesPlaceholder() {
        val e = Env(layout = HomeLayout(listOf(w(1, 7, "a.a/.A")), 2))
        // The kept widget leaves the home screen after the plan was made (its id is released then).
        e.binder.onBind = { e.layout.update { it.copy(items = emptyList()) } }
        val state = HomeLayout(listOf(w(10, 7, "a.a/.A"), w(11, 9, "b.b/.B", col = 1)), 12)
        assertEquals("restored", e.restore(StateBody(s0, state)))
        assertEquals(listOf(-1, 100), e.layout.layout.value.items.filterIsInstance<WidgetItem>().map { it.widgetId })
        assertEquals(listOf(100), e.binder.settled)
    }

    @Test fun binderThrowsNothingSwitched() {
        val e = Env(binder = FakeBinder(throwOn = setOf("c.c/.C")))
        val state = HomeLayout(listOf(w(10, 9, "b.b/.B"), w(11, 10, "c.c/.C", col = 1)), 12)
        assertEquals(RESTORE_FAILED_LINE, e.restore(StateBody(s0, state)))
        e.unchanged()
        assertEquals(listOf(100, 101), e.binder.allocated)
        assertEquals(listOf(100, 101), e.binder.deleted.sorted())
        assertEquals(emptyList<Int>(), e.binder.settled)
        assertEquals(1, e.befores().size)
        assertEquals(StateBody(s1, l1), e.body(e.befores()[0]))
        val note = e.backups.note.value!!
        assertEquals(RESTORE_FAILED_LINE, note.text)
        assertEquals(false, note.ok)
    }

    @Test fun guardIsReleasedOnEveryExit() {
        val e = Env(binder = FakeBinder(throwOn = setOf("b.b/.B")))
        val state = StateBody(s0, HomeLayout(listOf(w(10, 9, "b.b/.B")), 11))
        safe = true
        assertEquals(SAFE_START_LINE, e.restore(state))
        safe = false
        val dir = File(tmp.root, "backups")
        dir.writeText("not a directory")
        assertEquals(SAVE_FAILED_LINE, e.restore(state))
        dir.delete()
        assertEquals(RESTORE_FAILED_LINE, e.restore(state))
        e.binder.throwOn = emptySet()
        now += 1_000
        assertEquals("restored", e.restore(state))
        assertEquals(s0, e.settings.settings.value)
    }

    @Test fun secondRestoreIgnored() {
        val e = Env()
        val state = StateBody(s0, HomeLayout(listOf(w(10, 9, "b.b/.B")), 11))
        var inner: String? = "not called"
        // Undispatched: runs in place up to its first suspension; the refusal comes before any.
        e.binder.onBind = { scope.launch(start = CoroutineStart.UNDISPATCHED) { inner = e.backups.restoreNow(state) } }
        assertEquals("restored", e.restore(state))
        assertNull(inner)
        assertEquals(1, e.befores().size)
    }

    @Test fun refusedDuringSafeStart() {
        safe = true
        val e = Env()
        assertEquals(SAFE_START_LINE, e.restore(StateBody(s0, l0)))
        e.unchanged()
        assertEquals(emptyList<StateMeta>(), e.store.list())
        assertEquals(0, e.binder.calls)
        assertEquals(false, e.backups.note.value!!.ok)
    }

    @Test fun appsNoLongerInstalledFallAway() {
        val e = Env(appKeys = setOf("a/.A"))
        val state = StateBody(
            s0.copy(dock = listOf("a/.A", "b/.B")),
            HomeLayout(listOf(AppItem(5, 0, 0, 0, "a/.A"), AppItem(6, 0, 1, 0, "b/.B")), 7),
        )
        assertEquals("restored", e.restore(state))
        assertEquals(listOf("a/.A"), e.settings.settings.value.dock)
        assertEquals(listOf("a/.A"), e.layout.layout.value.items.filterIsInstance<AppItem>().map { it.appKey })
    }

    @Test fun restoreLeavesNoAuto() {
        val e = Env()
        assertEquals("restored", e.restore(StateBody(s0, l0)))
        assertEquals(listOf(StateKind.BEFORE_RESTORE), e.store.list().map { it.kind })
        // The day's `auto` is still free: the first real change after the restore takes it.
        now += 60_000
        e.settings.update { it.copy(paletteId = "japan neon") }
        val autos = e.autos()
        assertEquals(1, autos.size)
        assertEquals(StateBody(s0, l0), e.body(autos[0]))
    }

    @Test fun loadOfCorruptOwnFile() {
        val e = Env()
        val corrupt = (e.store.save(StateKind.SAVED, now) { "{ not a state" } as SaveResult.Saved).meta
        assertEquals(Loaded.Refused("not a rootd backup"), sync { e.backups.load(corrupt) })
        val newer = (e.store.save(StateKind.SAVED, now + 1) { at ->
            encodeState(StateBody(s0, l0), StateKind.SAVED, at, "9.9", 99)
        } as SaveResult.Saved).meta
        assertEquals(Loaded.Refused("made by a newer version"), sync { e.backups.load(newer) })
        val good = (e.store.save(StateKind.SAVED, now + 2) { at ->
            encodeState(StateBody(s0, l0), StateKind.SAVED, at, "0.6.0", 60)
        } as SaveResult.Saved).meta
        assertEquals(Loaded.Ok(StateBody(s0, l0)), sync { e.backups.load(good) })
        e.store.delete(good)
        assertEquals(Loaded.Refused("not a rootd backup"), sync { e.backups.load(good) })
    }
}
