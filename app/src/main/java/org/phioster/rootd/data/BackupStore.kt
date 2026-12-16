package org.phioster.rootd.data

import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.InputStream
import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import org.phioster.rootd.core.MAX_STATE_BYTES
import org.phioster.rootd.core.StateKind
import org.phioster.rootd.core.StateMeta
import org.phioster.rootd.core.expiredStates
import org.phioster.rootd.core.parseStateFileName
import org.phioster.rootd.core.savedFull

sealed interface SaveResult {
    data class Saved(val meta: StateMeta) : SaveResult
    data object Full : SaveResult
    data object Failed : SaveResult
}

/**
 * One file per state in [dir] (`state-<at>-<kind>.json`). Blocking: call from an IO thread. One lock for every
 * operation. Never throws. Only files whose name is exactly the canonical name of their meta are listed; anything
 * else (notes, `.tmp`, leading zeros, directories) is foreign and left alone. Nothing is logged: no names, no paths.
 */
class BackupStore(private val dir: File) {
    private val lock = Any()

    fun list(): List<StateMeta> = synchronized(lock) { listLocked() }

    private fun listLocked(): List<StateMeta> = try {
        dir.listFiles().orEmpty()
            .filter { it.isFile }
            .mapNotNull { f -> parseStateFileName(f.name)?.takeIf { it.fileName == f.name } }
            .sortedByDescending { it.at }
    } catch (e: Throwable) {
        emptyList()
    }

    fun save(kind: StateKind, nowMs: Long, text: (at: Long) -> String): SaveResult = synchronized(lock) {
        var tmp: File? = null
        try {
            if (!dir.isDirectory && !dir.mkdirs() && !dir.isDirectory) return@synchronized SaveResult.Failed
            val existing = listLocked()
            if (kind == StateKind.SAVED && savedFull(existing)) return@synchronized SaveResult.Full
            val newest = existing.firstOrNull()?.at
            val at = if (newest != null && newest >= nowMs) newest + 1 else nowMs
            val meta = StateMeta(at, kind)
            val target = File(dir, meta.fileName)
            val t = File(dir, meta.fileName + ".tmp")
            tmp = t
            t.writeBytes(text(at).toByteArray(StandardCharsets.UTF_8))
            Files.move(t.toPath(), target.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
            tmp = null
            for (old in expiredStates(listLocked())) {
                try { File(dir, old.fileName).delete() } catch (_: Throwable) {}
            }
            SaveResult.Saved(meta)
        } catch (e: Throwable) {
            try { tmp?.delete() } catch (_: Throwable) {}
            SaveResult.Failed
        }
    }

    fun read(meta: StateMeta): String? = synchronized(lock) {
        try {
            val f = File(dir, meta.fileName)
            if (!f.isFile) null else readCapped(FileInputStream(f))
        } catch (e: Throwable) {
            null
        }
    }

    fun delete(meta: StateMeta): Boolean = synchronized(lock) {
        try {
            val f = File(dir, meta.fileName)
            f.isFile && f.delete()
        } catch (e: Throwable) {
            false
        }
    }
}

/** UTF-8 text of [input]; null when it is longer than [max] bytes or fails. Reads at most max + 1 bytes. Closes the stream. */
fun readCapped(input: InputStream, max: Int = MAX_STATE_BYTES): String? = try {
    input.use { ins ->
        val out = ByteArrayOutputStream()
        val buf = ByteArray(8192)
        var total = 0
        var over = false
        while (true) {
            val want = minOf(buf.size, max + 1 - total)
            val n = ins.read(buf, 0, want)
            if (n < 0) break
            out.write(buf, 0, n)
            total += n
            if (total > max) { over = true; break }
        }
        if (over) null else String(out.toByteArray(), StandardCharsets.UTF_8)
    }
} catch (e: Throwable) {
    null
}
