package org.phioster.rootd.data

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.OpenableColumns
import android.util.Log
import java.util.concurrent.ConcurrentHashMap
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.phioster.rootd.core.LinkCheck
import org.phioster.rootd.core.MAX_TARGETS
import org.phioster.rootd.core.OpenResult
import org.phioster.rootd.core.Target
import org.phioster.rootd.core.TargetKind
import org.phioster.rootd.core.checkLink

/** How a folder entry is opened (spec 7.17, "Ordner öffnen"). */
enum class FolderOpen { VIEW_DOCUMENT, VIEW_TREE, PICKER }

/** Spike result G3 (owner's device, 2026-12-15): `view document` lands in the folder; the picker is the fallback. */
val FOLDER_OPEN = FolderOpen.VIEW_DOCUMENT

/**
 * Opens the owner's own targets (link, file, folder) and app shortcuts (through [ShortcutRepository]), and
 * holds RootD's read grants on picked documents. Every provider and binder call runs on [Dispatchers.IO],
 * bounded in time where a document provider (cloud storage) may be slow, and inside a catch; only
 * `startActivity` itself runs on the main thread. Logs carry class names only, never a uri, name or link.
 */
class TargetOpener(context: Context, private val shortcuts: ShortcutRepository) {
    private val appContext = context.applicationContext
    private val resolver = appContext.contentResolver

    /** Not the caller's scope: a provider call that hangs cannot hold the caller past its time-out. */
    private val ioScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    /** What [open] did: a result for [org.phioster.rootd.core.openLine], or "launch [folderPickerIntent]". */
    sealed interface Opened {
        data class Done(val result: OpenResult) : Opened

        /** The folder exists and RootD may read it, but nothing views it: the caller launches the picker there. */
        data object PickFolder : Opened
    }

    /** Every kind; never throws (a [CancellationException] of the caller excepted). */
    suspend fun open(target: Target): Opened = try {
        when (target.kind) {
            TargetKind.SHORTCUT -> Opened.Done(shortcuts.open(target.pkg, target.shortcutId))
            TargetKind.LINK -> Opened.Done(openLink(target.uri))
            TargetKind.FILE -> Opened.Done(openFile(target))
            TargetKind.FOLDER -> openFolder(target)
        }
    } catch (e: CancellationException) {
        throw e
    } catch (t: Throwable) {
        Log.w(TAG, "could not open a ${target.kind}: ${t.javaClass.name}")
        Opened.Done(OpenResult.FAILED)
    }

    private suspend fun openLink(stored: String): OpenResult {
        val link = (checkLink(stored) as? LinkCheck.Ok)?.link ?: return OpenResult.FAILED
        return start(Intent(Intent.ACTION_VIEW, Uri.parse(link)))
    }

    private suspend fun openFile(target: Target): OpenResult {
        val uri = Uri.parse(target.uri)
        val state = documentState(uri, isTree = false, granted = withContext(Dispatchers.IO) { grantedUris() })
        if (state != null && state != OpenResult.OK) return state
        val type = bounded { resolver.getType(uri) }?.takeIf { it.isNotBlank() && it.length <= MAX_TYPE }
            ?: target.mime.ifEmpty { "*/*" }
        return start(Intent(Intent.ACTION_VIEW).setDataAndType(uri, type).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION))
    }

    private suspend fun openFolder(target: Target): Opened {
        val tree = Uri.parse(target.uri)
        // Only the lasting grant decides here: a provider query that fails or hangs never blocks the view.
        val granted = withContext(Dispatchers.IO) { grantedUris() }
        if (granted == null || tree !in granted) return Opened.Done(OpenResult.NO_ACCESS)
        val view = when (FOLDER_OPEN) {
            FolderOpen.PICKER -> return Opened.PickFolder
            // As the spike built it (G3): the tree's own plain document uri, no grant flag.
            FolderOpen.VIEW_DOCUMENT -> documentOf(tree) ?: return Opened.PickFolder
            FolderOpen.VIEW_TREE -> tree
        }
        val intent = Intent(Intent.ACTION_VIEW).setDataAndType(view, DIRECTORY_TYPE).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return withContext(Dispatchers.Main) {
            try {
                appContext.startActivity(intent)
                Opened.Done(OpenResult.OK)
            } catch (e: ActivityNotFoundException) {
                Opened.PickFolder
            } catch (e: SecurityException) {
                Opened.PickFolder // the viewer refused the uri: the picker at that folder is the documented way
            } catch (t: Throwable) {
                Log.w(TAG, "could not start: ${t.javaClass.name}")
                Opened.Done(OpenResult.FAILED)
            }
        }
    }

    /** On the main thread, in its own task; no app → [OpenResult.NO_APP]. */
    private suspend fun start(intent: Intent): OpenResult = withContext(Dispatchers.Main) {
        try {
            appContext.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            OpenResult.OK
        } catch (e: ActivityNotFoundException) {
            OpenResult.NO_APP
        } catch (t: Throwable) {
            Log.w(TAG, "could not start: ${t.javaClass.name}")
            OpenResult.FAILED
        }
    }

    /** `ACTION_OPEN_DOCUMENT` beginning in the folder; null for anything that is not a usable folder entry. */
    fun folderPickerIntent(target: Target): Intent? = try {
        if (target.kind != TargetKind.FOLDER) null
        else {
            val doc = documentOf(Uri.parse(target.uri))
            Intent(Intent.ACTION_OPEN_DOCUMENT)
                .addCategory(Intent.CATEGORY_OPENABLE)
                .setType("*/*")
                .apply { if (doc != null) putExtra(DocumentsContract.EXTRA_INITIAL_URI, doc) }
        }
    } catch (t: Throwable) {
        Log.w(TAG, "no folder picker: ${t.javaClass.name}")
        null
    }

    /** A file picked from [folderPickerIntent]'s picker, with a read grant for the app that opens it. */
    fun openPicked(uri: Uri): OpenResult = try {
        // The system resolves the type of a content uri itself.
        appContext.startActivity(
            Intent(Intent.ACTION_VIEW, uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK),
        )
        OpenResult.OK
    } catch (e: ActivityNotFoundException) {
        OpenResult.NO_APP
    } catch (t: Throwable) {
        Log.w(TAG, "could not open a picked file: ${t.javaClass.name}")
        OpenResult.FAILED
    }

    /** Takes RootD's lasting read grant (read only); false when refused. Call off the main thread. */
    fun takeRead(uri: Uri): Boolean = try {
        resolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
        true
    } catch (t: Throwable) {
        Log.w(TAG, "read grant refused: ${t.javaClass.name}")
        false
    }

    /** Gives the read grant of a file or folder entry back, off the main thread; failures are ignored. */
    fun release(target: Target) {
        if (target.kind != TargetKind.FILE && target.kind != TargetKind.FOLDER) return
        ioScope.launch {
            try {
                resolver.releasePersistableUriPermission(Uri.parse(target.uri), Intent.FLAG_GRANT_READ_URI_PERMISSION)
            } catch (t: Throwable) {
                Log.w(TAG, "could not release a grant: ${t.javaClass.name}")
            }
        }
    }

    /**
     * Display name and type of a picked document (a tree's own document for a folder), each bounded, both null
     * when they cannot be read. Blocking: call it off the main thread and bound it in time, as a slow provider
     * may take long. Never throws.
     */
    fun describe(uri: Uri): Pair<String?, String?> = try {
        val doc = if (DocumentsContract.isTreeUri(uri)) queryUriOf(uri) ?: uri else uri
        resolver.query(doc, arrayOf(OpenableColumns.DISPLAY_NAME, DocumentsContract.Document.COLUMN_MIME_TYPE), null, null, null)
            ?.use { c ->
                if (!c.moveToFirst()) null to null
                else {
                    fun col(name: String): String? {
                        val i = c.getColumnIndex(name)
                        return if (i < 0 || c.isNull(i)) null else c.getString(i)?.take(MAX_RAW_NAME)
                    }
                    col(OpenableColumns.DISPLAY_NAME) to col(DocumentsContract.Document.COLUMN_MIME_TYPE)
                }
            } ?: (null to null)
    } catch (t: Throwable) {
        Log.w(TAG, "could not describe a document: ${t.javaClass.name}")
        null to null
    }

    /**
     * For the settings rows (at most [MAX_TARGETS] entries): shortcuts through the repository; files and folders
     * by RootD's lasting grants and whether the document can be read. Links have no state. An entry that could
     * not be asked in time has no state either.
     */
    suspend fun states(targets: List<Target>): Map<String, OpenResult> {
        val entries = targets.take(MAX_TARGETS)
        val out = ConcurrentHashMap<String, OpenResult>()
        try {
            out.putAll(shortcuts.states(entries))
        } catch (e: CancellationException) {
            throw e
        } catch (t: Throwable) {
            Log.w(TAG, "shortcut states failed: ${t.javaClass.name}")
        }
        val docs = entries.filter { it.kind == TargetKind.FILE || it.kind == TargetKind.FOLDER }
        if (docs.isEmpty()) return out
        val job = ioScope.async {
            val granted = grantedUris()
            // A provider that did not answer once is not asked again in this round (each hung call keeps a thread).
            val silent = HashSet<String?>()
            for (t in docs) {
                val uri = runCatching { Uri.parse(t.uri) }.getOrNull() ?: continue
                if (uri.authority in silent) continue
                val state = documentState(uri, isTree = t.kind == TargetKind.FOLDER, granted = granted)
                if (state == null) silent.add(uri.authority) else out[t.id] = state
            }
        }
        try {
            withTimeoutOrNull(STATES_TIMEOUT_MS) { job.await() }
        } finally {
            job.cancel() // also when the caller (the section) is gone
        }
        return HashMap(out)
    }

    /** The uris RootD holds a lasting read grant on; null when they cannot be read. Blocking: on IO. */
    private fun grantedUris(): Set<Uri>? = try {
        resolver.persistedUriPermissions.filter { it.isReadPermission }.mapTo(HashSet()) { it.uri }
    } catch (t: Throwable) {
        null
    }

    /**
     * No lasting grant, or the grant list unreadable → [OpenResult.NO_ACCESS], the document cannot be read → [OpenResult.GONE], else OK;
     * null when the provider did not answer in time (then nothing is claimed).
     */
    private suspend fun documentState(
        uri: Uri,
        isTree: Boolean,
        granted: Set<Uri>?,
    ): OpenResult? {
        // A grant list that cannot be read proves no grant: never an ACTION_VIEW with a read grant on a guess.
        if (granted == null || uri !in granted) return OpenResult.NO_ACCESS
        val doc = if (isTree) queryUriOf(uri) ?: return OpenResult.GONE else uri
        return bounded {
            try {
                resolver.query(doc, arrayOf(DocumentsContract.Document.COLUMN_DOCUMENT_ID), null, null, null)
                    ?.use { if (it.moveToFirst()) OpenResult.OK else OpenResult.GONE } ?: OpenResult.GONE
            } catch (e: SecurityException) {
                OpenResult.NO_ACCESS
            } catch (t: Throwable) {
                OpenResult.GONE // FileNotFoundException, IllegalArgumentException: moved or deleted
            }
        }
    }

    /**
     * A provider call on [ioScope], waited for at most [DOCUMENT_TIMEOUT_MS]; null on a time-out or a failure.
     * Not a child of the caller: a call that hangs keeps only its own thread.
     */
    private suspend fun <T> bounded(call: () -> T?): T? {
        val job = ioScope.async { runCatching(call).getOrNull() }
        return withTimeoutOrNull(DOCUMENT_TIMEOUT_MS) { job.await() }
    }

    /**
     * The tree's own document addressed under the tree, for RootD's own queries: the lasting grant is on the
     * tree and covers only uris below it (a plain `/document/` uri would need MANAGE_DOCUMENTS).
     */
    private fun queryUriOf(tree: Uri): Uri? = try {
        DocumentsContract.buildDocumentUriUsingTree(tree, DocumentsContract.getTreeDocumentId(tree))
    } catch (t: Throwable) {
        null
    }

    /** The tree's own plain document uri (the folder itself), as the spike built it: for the view intent and the picker. */
    private fun documentOf(tree: Uri): Uri? = try {
        DocumentsContract.buildDocumentUri(tree.authority, DocumentsContract.getTreeDocumentId(tree))
    } catch (t: Throwable) {
        null
    }

    private companion object {
        const val TAG = "TargetOpener"
        const val DIRECTORY_TYPE = "vnd.android.document/directory"
        const val DOCUMENT_TIMEOUT_MS = 3_000L
        const val STATES_TIMEOUT_MS = 5_000L
        const val MAX_TYPE = 100
        const val MAX_RAW_NAME = 2_000
    }
}
