package org.phioster.rootd.data

import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.time.ZoneId
import java.time.ZonedDateTime
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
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
import org.phioster.rootd.core.WidgetItem
import org.phioster.rootd.core.checkState
import org.phioster.rootd.core.encodeLayout
import org.phioster.rootd.core.encodeState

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

    /** Runs [block] at once on the Unconfined scope; fails when it suspends for real. */
    private fun <T> sync(block: suspend () -> T): T {
        var result: Result<T>? = null
        scope.launch { result = runCatching { block() } }
        return checkNotNull(result) { "the block suspended" }.getOrThrow()
    }

    /** [bytes] as a stream that counts what was read and whether it was closed. */
    private class CountingStream(private val bytes: ByteArray) : InputStream() {
        var read = 0L
        var closed = false
        private var pos = 0

        override fun read(): Int {
            if (pos >= bytes.size) return -1
            read++
            return bytes[pos++].toInt() and 0xff
        }

        override fun read(b: ByteArray, off: Int, len: Int): Int {
            if (len == 0) return 0
            if (pos >= bytes.size) return -1
            val n = minOf(len, bytes.size - pos)
            System.arraycopy(bytes, pos, b, off, n)
            pos += n
            read += n
            return n
        }

        override fun close() {
            closed = true
        }
    }

    private fun import(e: Env, bytes: ByteArray): Loaded {
        val stream = CountingStream(bytes)
        val loaded = sync { e.backups.load { stream } }
        assertTrue(stream.closed)
        return loaded
    }

    private val notABackup = Loaded.Refused("not a rootd backup")

    @Test fun exportThenImportIsLossless() {
        val widget = WidgetItem(2, 1, 0, 0, 2, 2, 7, "b.b/.B")
        val e = Env(layoutText = encodeLayout(HomeLayout(listOf(app, widget), 3)))
        e.palette("japan neon")
        val out = ByteArrayOutputStream()
        assertTrue(sync { e.backups.export { out } })
        val current = StateBody(e.settings.settings.value, e.layout.layout.value)
        assertEquals(Loaded.Ok(current), import(e, out.toByteArray()))
    }

    @Test fun importOverOneMegabyte() {
        val e = Env()
        // A valid state behind a megabyte of spaces: read whole, it would come back; capped, it is refused.
        val state = encodeState(StateBody(e.settings.settings.value, e.layout.layout.value), StateKind.SAVED, now, "0.6.0", 60)
        val bytes = " ".repeat(MAX_STATE_BYTES).toByteArray() + state.toByteArray()
        assertTrue(checkState(String(bytes, Charsets.UTF_8), 60) is StateCheck.Ok)
        val stream = CountingStream(bytes)
        assertEquals(notABackup, sync { e.backups.load { stream } })
        assertTrue(bytes.size > MAX_STATE_BYTES + 1)
        assertTrue(stream.read <= MAX_STATE_BYTES + 1L)
        assertTrue(stream.closed)
    }

    @Test fun importGarbage() {
        val e = Env()
        val photo = ByteArray(4_000) { (it * 37 + 11).toByte() }
        photo[0] = 0xff.toByte(); photo[1] = 0xd8.toByte()
        assertEquals(notABackup, import(e, photo))
        assertEquals(notABackup, import(e, "[1,2,3]".toByteArray()))
        assertEquals(notABackup, import(e, "{\"rootd\":\"state\",\"layout\":\"x\"}".toByteArray()))
    }

    @Test fun importEmpty() {
        assertEquals(notABackup, import(Env(), ByteArray(0)))
    }

    @Test fun importNullStream() {
        assertEquals(notABackup, sync { Env().backups.load { null } })
    }

    @Test fun importThrowingStream() {
        val e = Env()
        assertEquals(notABackup, sync { e.backups.load { throw SecurityException("no access") } })
        var closed = false
        val failing = object : InputStream() {
            override fun read(): Int = throw IOException("gone")
            override fun close() { closed = true }
        }
        assertEquals(notABackup, sync { e.backups.load { failing } })
        assertTrue(closed)
    }

    @Test fun importNewer() {
        val e = Env()
        val text = encodeState(StateBody(e.settings.settings.value, e.layout.layout.value), StateKind.SAVED, now, "9.9", 99)
        assertEquals(Loaded.Refused("made by a newer version"), import(e, text.toByteArray()))
    }

    @Test fun exportFailure() {
        val e = Env()
        assertFalse(sync { e.backups.export { null } })
        assertEquals("could not save a state", e.backups.line.value)
        e.backups.saveNow()
        assertNull(e.backups.line.value)
        var closed = false
        val failing = object : OutputStream() {
            override fun write(b: Int) = throw IOException("disk full")
            override fun write(b: ByteArray, off: Int, len: Int) = throw IOException("disk full")
            override fun close() { closed = true }
        }
        assertFalse(sync { e.backups.export { failing } })
        assertEquals("could not save a state", e.backups.line.value)
        assertTrue(closed)
        assertFalse(sync { e.backups.export { throw SecurityException("no access") } })
        assertEquals("could not save a state", e.backups.line.value)
    }

    @Test fun failedExportDiscardsItsTarget() {
        val e = Env()
        var discarded = 0
        val failing = object : OutputStream() {
            override fun write(b: Int) = throw IOException("disk full")
        }
        assertFalse(sync { e.backups.export(discard = { discarded++ }) { failing } })
        assertEquals(1, discarded)
        // A discard that fails is ignored: the line still says what happened.
        assertFalse(sync { e.backups.export(discard = { throw SecurityException("no access") }) { failing } })
        assertEquals("could not save a state", e.backups.line.value)
    }

    @Test fun exportThatNeverOpenedLeavesTheTargetAlone() {
        // The picked file may be an earlier good export: untouched until its stream is opened, so never deleted.
        val e = Env()
        var discarded = 0
        assertFalse(sync { e.backups.export(discard = { discarded++ }) { null } })
        assertFalse(sync { e.backups.export(discard = { discarded++ }) { throw SecurityException("no access") } })
        assertEquals(0, discarded)
        safe = true // no auto for the change below
        e.settings.update { it.copy(hidden = setOf("x".repeat(MAX_STATE_BYTES))) }
        safe = false
        var opened = false
        assertFalse(sync { e.backups.export(discard = { discarded++ }) { opened = true; ByteArrayOutputStream() } })
        assertFalse(opened)
        assertEquals(0, discarded)
        assertEquals("could not save a state", e.backups.line.value)
    }

    @Test fun exportWhoseCloseFails() {
        val e = Env()
        var discarded = 0
        val out = object : ByteArrayOutputStream() {
            override fun close() = throw IOException("cloud upload failed")
        }
        assertFalse(sync { e.backups.export(discard = { discarded++ }) { out } })
        assertEquals("could not save a state", e.backups.line.value)
        assertEquals(1, discarded)
    }

    @Test fun exportToRunsInTheAppScope() {
        val e = Env()
        val out = ByteArrayOutputStream()
        var discarded = 0
        e.backups.exportTo(discard = { discarded++ }) { out }
        assertEquals("exported", e.backups.line.value)
        assertTrue(checkState(out.toString(Charsets.UTF_8.name()), 60) is StateCheck.Ok)
        assertEquals(0, discarded)
    }

    @Test fun exportSuccess() {
        val e = Env()
        var closed = false
        var discarded = 0
        val out = object : ByteArrayOutputStream() {
            override fun close() { closed = true; super.close() }
        }
        assertTrue(sync { e.backups.export(discard = { discarded++ }) { out } })
        assertEquals("exported", e.backups.line.value)
        assertTrue(closed)
        assertEquals(0, discarded)
        val check = checkState(out.toString(Charsets.UTF_8.name()), 60)
        assertTrue(check is StateCheck.Ok)
        // An export is a file of its own: nothing is added to the list.
        assertEquals(emptyList<StateMeta>(), e.store.list())
    }
}
