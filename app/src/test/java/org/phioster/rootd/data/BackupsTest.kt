package org.phioster.rootd.data

import java.io.File
import java.time.ZoneId
import java.time.ZonedDateTime
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.phioster.rootd.core.AppItem
import org.phioster.rootd.core.HomeLayout
import org.phioster.rootd.core.MAX_STATE_BYTES
import org.phioster.rootd.core.SAVED_FULL_LINE
import org.phioster.rootd.core.SAVE_FAILED_LINE
import org.phioster.rootd.core.StateBody
import org.phioster.rootd.core.StateCheck
import org.phioster.rootd.core.StateKind
import org.phioster.rootd.core.StateMeta
import org.phioster.rootd.core.checkState
import org.phioster.rootd.core.encodeLayout

class BackupsTest {
    @get:Rule val tmp = TemporaryFolder()

    private val zone = ZoneId.of("Europe/Berlin")
    private var now = ZonedDateTime.of(2026, 12, 16, 10, 0, 0, 0, zone).toInstant().toEpochMilli()
    private var safe = false
    private val scope = CoroutineScope(Dispatchers.Unconfined)
    private val app = AppItem(1, 0, 0, 0, "com.example/.Main")

    private inner class Env(layoutText: String? = null) {
        val settings = SettingsStore(File(tmp.root, "settings.json"), scope)
        val layout = run {
            val f = File(tmp.root, "layout.json")
            if (layoutText != null) f.writeText(layoutText)
            LayoutStore(f, scope)
        }
        val store = BackupStore(File(tmp.root, "backups"))
        val backups = Backups(
            store, settings, layout,
            binder = { error("no binder in this test") },
            isInstalled = { true },
            installedAppKeys = { null },
            safeStart = { safe },
            versionName = "0.6.0", versionCode = 60,
            scope = scope,
            io = Dispatchers.Unconfined, main = Dispatchers.Unconfined,
            clock = { now }, zone = { zone },
        ).also { it.watch() }

        fun autos() = store.list().filter { it.kind == StateKind.AUTO }
        fun body(meta: StateMeta): StateBody = (checkState(store.read(meta), 60) as StateCheck.Ok).body
        fun palette(id: String) = settings.update { it.copy(paletteId = id) }
    }

    @Test fun firstChangeOfTheDaySavesTheStateBeforeIt() {
        val e = Env(layoutText = encodeLayout(HomeLayout(listOf(app), 2)))
        val old = e.settings.settings.value
        e.palette("japan neon")
        val autos = e.autos()
        assertEquals(1, autos.size)
        val body = e.body(autos[0])
        assertEquals(old, body.settings)
        assertEquals(HomeLayout(listOf(app), 2), body.layout)
    }

    @Test fun laterChangesThatDaySaveNothing() {
        val e = Env()
        repeat(50) { i -> e.palette("p$i"); now += 1_000 }
        assertEquals(1, e.autos().size)
    }

    @Test fun nextDaySavesAgain() {
        val e = Env()
        e.palette("a")
        now += 24 * 3_600_000L
        e.palette("b")
        assertEquals(2, e.autos().size)
        assertEquals("a", e.body(e.autos()[0]).settings.paletteId)
    }

    @Test fun layoutChangeCountsToo() {
        val e = Env()
        e.palette("japan neon")
        now += 24 * 3_600_000L
        val oldLayout = e.layout.layout.value
        e.layout.update { it.copy(items = listOf(app), nextId = 2) }
        val newest = e.autos().first()
        val body = e.body(newest)
        assertEquals(oldLayout, body.layout)
        assertEquals("japan neon", body.settings.paletteId)
    }

    @Test fun noAutoDuringSafeStart() {
        safe = true
        val e = Env()
        e.palette("japan neon")
        assertEquals(emptyList<StateMeta>(), e.autos())
    }

    @Test fun noAutoWhenLayoutUnreadable() {
        val e = Env(layoutText = "{")
        e.palette("japan neon")
        assertEquals(emptyList<StateMeta>(), e.autos())
    }

    @Test fun noAutoWhenSameAsNewest() {
        val e = Env()
        e.backups.saveNow()
        now += 1_000
        e.palette("japan neon")
        assertEquals(emptyList<StateMeta>(), e.autos())
        assertEquals(1, e.store.list().size)
    }

    @Test fun noAutoForAChangeWithoutDifference() {
        val e = Env()
        e.settings.update { it }
        e.layout.update { it }
        assertEquals(emptyList<StateMeta>(), e.store.list())
    }

    @Test fun failedAutoKeepsTheChange() {
        File(tmp.root, "backups").writeText("not a directory")
        val e = Env()
        e.palette("japan neon")
        assertEquals("japan neon", e.settings.settings.value.paletteId)
        assertEquals(SAVE_FAILED_LINE, e.backups.line.value)
    }

    @Test fun laterAutoClearsTheFailedLine() {
        val dir = File(tmp.root, "backups")
        dir.writeText("not a directory")
        val e = Env()
        e.palette("japan neon")
        assertEquals(SAVE_FAILED_LINE, e.backups.line.value)
        dir.delete()
        now += 24 * 3_600_000L
        e.palette("matrix")
        assertEquals(1, e.autos().size)
        assertNull(e.backups.line.value)
    }

    @Test fun saveNowPutsSavedOnTop() {
        val e = Env()
        e.palette("japan neon")
        now += 60_000
        e.backups.saveNow()
        assertEquals(StateKind.SAVED, e.backups.states.value.first().kind)
        assertEquals(2, e.backups.states.value.size)
        assertNull(e.backups.line.value)
    }

    @Test fun saveNowAtTwenty() {
        val e = Env()
        repeat(20) { i -> e.store.save(StateKind.SAVED, 1_000L + i) { "{}" } }
        e.backups.saveNow()
        assertEquals(SAVED_FULL_LINE, e.backups.line.value)
        assertEquals(20, e.store.list().count { it.kind == StateKind.SAVED })
        assertEquals(20, e.backups.states.value.size)
        e.backups.delete(e.backups.states.value.first())
        assertNull(e.backups.line.value)
        assertEquals(19, e.backups.states.value.size)
    }

    @Test fun deleteRemovesTheRow() {
        val e = Env()
        e.backups.saveNow()
        val row = e.backups.states.value.single()
        e.backups.delete(row)
        assertEquals(emptyList<StateMeta>(), e.backups.states.value)
        assertEquals(emptyList<StateMeta>(), e.store.list())
    }

    @Test fun tooLargeStateIsNotWritten() {
        val e = Env()
        safe = true // no auto for the change below
        e.settings.update { it.copy(hidden = setOf("x".repeat(MAX_STATE_BYTES))) }
        safe = false
        e.backups.saveNow()
        assertEquals(SAVE_FAILED_LINE, e.backups.line.value)
        assertEquals(emptyList<StateMeta>(), e.store.list())
        assertEquals(0, File(tmp.root, "backups").listFiles().orEmpty().size)
    }

    @Test fun changeWhileRestoringLeavesNoAutoAndKeepsTheDay() {
        val e = Env()
        e.backups.restoring = true
        e.palette("restored")
        e.backups.restoring = false
        assertEquals(emptyList<StateMeta>(), e.autos())
        now += 60_000
        e.palette("japan neon")
        val autos = e.autos()
        assertEquals(1, autos.size)
        assertEquals("restored", e.body(autos[0]).settings.paletteId)
    }
}
