package org.phioster.rootd.data

import java.io.File
import java.io.IOException
import java.io.InputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.phioster.rootd.core.MAX_STATE_BYTES
import org.phioster.rootd.core.StateKind
import org.phioster.rootd.core.StateMeta

class BackupStoreTest {
    @get:Rule val tmp = TemporaryFolder()

    private fun store() = BackupStore(File(tmp.root, "backups"))

    private fun BackupStore.put(kind: StateKind, now: Long, body: String = "{}"): StateMeta =
        (save(kind, now) { body } as SaveResult.Saved).meta

    @Test fun roundTrip() {
        val s = store()
        val meta = s.put(StateKind.SAVED, 1000, """{"a":"ä"}""")
        assertEquals(StateMeta(1000, StateKind.SAVED), meta)
        assertEquals(listOf(meta), s.list())
        assertEquals("""{"a":"ä"}""", s.read(meta))
        assertTrue(s.delete(meta))
        assertEquals(emptyList<StateMeta>(), s.list())
        assertNull(s.read(meta))
    }

    @Test fun newestFirst() {
        val s = store()
        s.put(StateKind.AUTO, 100)
        s.put(StateKind.SAVED, 200)
        s.put(StateKind.AUTO, 300)
        assertEquals(listOf(300L, 200L, 100L), s.list().map { it.at })
    }

    @Test fun autosKeepSeven() {
        val s = store()
        for (i in 1..8) s.put(StateKind.AUTO, i * 100L)
        val left = s.list()
        assertEquals(7, left.size)
        assertTrue(left.none { it.at == 100L })
    }

    @Test fun beforesKeepThree() {
        val s = store()
        for (i in 1..4) s.put(StateKind.BEFORE_RESTORE, i * 100L)
        assertEquals(3, s.list().size)
        assertTrue(s.list().none { it.at == 100L })
    }

    @Test fun savedNeverExpireAndTwentyFirstIsFull() {
        val s = store()
        for (i in 1..20) s.put(StateKind.SAVED, i * 100L)
        for (i in 1..10) s.put(StateKind.AUTO, 5000L + i)
        assertEquals(20, s.list().count { it.kind == StateKind.SAVED })
        val files = File(tmp.root, "backups").listFiles()!!.size
        assertEquals(SaveResult.Full, s.save(StateKind.SAVED, 9000) { "{}" })
        assertEquals(files, File(tmp.root, "backups").listFiles()!!.size)
        assertEquals(20, s.list().count { it.kind == StateKind.SAVED })
    }

    @Test fun sameTimeGetsNextAt() {
        val s = store()
        val a = s.put(StateKind.SAVED, 500)
        val b = s.put(StateKind.SAVED, 500)
        assertEquals(500L, a.at)
        assertEquals(501L, b.at)
        assertEquals(2, s.list().size)
    }

    @Test fun textGetsTheFinalAt() {
        val s = store()
        s.put(StateKind.SAVED, 500)
        val m = (s.save(StateKind.SAVED, 400) { at -> "at=$at" } as SaveResult.Saved).meta
        assertEquals(501L, m.at)
        assertEquals("at=501", s.read(m))
    }

    @Test fun foreignEntriesAreNotListed() {
        val s = store()
        s.put(StateKind.AUTO, 7)
        val dir = File(tmp.root, "backups")
        File(dir, "notes.txt").writeText("x")
        File(dir, "state-1-x.json").writeText("x")
        File(dir, "state-1-auto.json.tmp").writeText("x")
        File(dir, "state-0005-auto.json").writeText("x")
        File(dir, "state-5-auto.json").mkdirs()
        assertEquals(listOf(StateMeta(7, StateKind.AUTO)), s.list())
    }

    @Test fun failingTextLeavesNothing() {
        val s = store()
        assertEquals(SaveResult.Failed, s.save(StateKind.AUTO, 1) { throw IllegalStateException() })
        assertEquals(emptyList<StateMeta>(), s.list())
        assertEquals(0, File(tmp.root, "backups").listFiles()!!.size)
    }

    @Test fun dirIsAFile() {
        val f = tmp.newFile("backups")
        val s = BackupStore(f)
        assertEquals(SaveResult.Failed, s.save(StateKind.SAVED, 1) { "{}" })
        assertEquals(emptyList<StateMeta>(), s.list())
        assertNull(s.read(StateMeta(1, StateKind.SAVED)))
        assertEquals(false, s.delete(StateMeta(1, StateKind.SAVED)))
    }

    @Test fun readCapsAtOneMegabyte() {
        val s = store()
        val ok = s.put(StateKind.SAVED, 1, "a".repeat(MAX_STATE_BYTES))
        val big = s.put(StateKind.SAVED, 2, "a".repeat(MAX_STATE_BYTES + 1))
        assertNotNull(s.read(ok))
        assertNull(s.read(big))
    }

    @Test fun readCappedStopsOnEndlessStream() {
        var served = 0L
        val endless = object : InputStream() {
            override fun read(): Int { served++; return 1 }
            override fun read(b: ByteArray, off: Int, len: Int): Int { served += len; b.fill(1, off, off + len); return len }
        }
        assertNull(readCapped(endless, 1000))
        assertTrue(served <= 1001)
    }

    @Test fun readCappedThrowingStream() {
        val bad = object : InputStream() {
            override fun read(): Int = throw IOException("boom")
        }
        assertNull(readCapped(bad))
    }

    @Test fun readCappedInvalidUtf8() {
        val s = readCapped(byteArrayOf(0x7b, 0xff.toByte(), 0xc3.toByte(), 0x7d).inputStream())
        assertNotNull(s)
    }
}
