package org.phioster.rootd.data

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.SystemClock
import android.provider.ContactsContract.CommonDataKinds.Phone
import android.util.Log
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import org.phioster.rootd.core.Contact
import org.phioster.rootd.core.ContactRow
import org.phioster.rootd.core.MAX_CONTACT_ROWS
import org.phioster.rootd.core.contactsFrom
import org.phioster.rootd.core.shouldLoadShortcuts

/**
 * The address book's phone numbers for `:call` and the prompt's `call` hits (spec 7.17). Memory only: nothing is
 * written anywhere and nothing about a contact is logged (counts only). Loads nothing by itself, only on the
 * owner's action: the prompt's focus (once granted, never during the safe-start pause, at most every 10 minutes), a
 * fresh grant, and typing `:call <name>` before any read was done ([callUsed]; that one also during the safe-start
 * pause, because it is his own request for the contacts). One read at a time, on [Dispatchers.IO], at most
 * [MAX_CONTACT_ROWS] rows, bounded to [READ_TIMEOUT_MS]: past that the read counts as done for this attempt (the old
 * list, empty the first time; `loading contacts` goes away) and the next focus may try again once the stuck provider
 * call has returned (its late answer is still taken). Any failure keeps the old list.
 */
class ContactsSource(context: Context, private val scope: CoroutineScope, private val paused: () -> Boolean) {
    private val app = context.applicationContext
    private val state = MutableStateFlow<List<Contact>>(emptyList())
    private val loading = AtomicBoolean(false)
    /** The provider call itself: true from its start until it returns, also past the bound (no second one meanwhile). */
    private val inFlight = AtomicBoolean(false)
    private val readyState = MutableStateFlow(false)

    /** When the last read ended (elapsedRealtime), also a failed one; 0 before the first. */
    private val loadedAtMs = AtomicLong(0L)

    /** Empty without READ_CONTACTS or before the first read; a stable instance between reads. */
    val contacts: StateFlow<List<Contact>> = state.asStateFlow()

    /** A read has finished (also a failed one) and none is running: what [contacts] holds is the answer. */
    val ready: StateFlow<Boolean> = readyState.asStateFlow()

    val granted: Boolean
        get() = runCatching { app.checkSelfPermission(Manifest.permission.READ_CONTACTS) == PackageManager.PERMISSION_GRANTED }
            .getOrDefault(false)

    /** The prompt got focus: reads when granted, not paused, and never read or 10 minutes old. */
    fun promptFocused() {
        if (!granted) return
        val busy = loading.get()
        if (!shouldLoadShortcuts(loadedAtMs.get(), SystemClock.elapsedRealtime(), false, busy, runCatching { paused() }.getOrDefault(true))) return
        load()
    }

    /** The owner just allowed contacts: reads at once. */
    fun grantedNow() {
        if (granted) load()
    }

    /** `:call <name>` typed: the owner's own action, so a first read starts even during the safe-start pause. */
    fun callUsed() {
        if (granted && loadedAtMs.get() <= 0L) load()
    }

    /** The permission was taken back: nothing of the old list stays shown. */
    fun clear() {
        state.value = emptyList()
        loadedAtMs.set(0L)
        readyState.value = false
    }

    private fun load() {
        if (inFlight.get() || !loading.compareAndSet(false, true)) return
        readyState.value = false
        inFlight.set(true)
        scope.launch {
            var timedOut = false
            try {
                // Not a child: a hanging provider cannot hold this past the bound; its late answer is still published.
                val query = scope.async(Dispatchers.IO) { readAndPublish() }
                if (withTimeoutOrNull(READ_TIMEOUT_MS) { query.await() } == null) {
                    timedOut = true
                    Log.w(TAG, "contacts read timed out")
                }
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                Log.w(TAG, "contacts read failed: ${t.javaClass.name}")
            } finally {
                // Timed out: done for this attempt, but the next focus may try again.
                loadedAtMs.set(if (timedOut) 0L else SystemClock.elapsedRealtime())
                loading.set(false)
                readyState.value = true
            }
        }
    }

    /** On IO; never throws. */
    private fun readAndPublish() {
        try {
            val rows = read()
            val list = contactsFrom(rows)
            Log.i(TAG, "contacts: ${list.size} from ${rows.size} rows")
            state.value = list
        } catch (t: Throwable) {
            Log.w(TAG, "contacts read failed: ${t.javaClass.name}")
        } finally {
            inFlight.set(false)
        }
    }

    private fun read(): List<ContactRow> {
        val rows = ArrayList<ContactRow>()
        val columns = arrayOf(Phone.CONTACT_ID, Phone.DISPLAY_NAME, Phone.NUMBER, Phone.TYPE, Phone.IS_SUPER_PRIMARY)
        app.contentResolver.query(Phone.CONTENT_URI, columns, null, null, null)?.use { c ->
            val id = c.getColumnIndexOrThrow(Phone.CONTACT_ID)
            val name = c.getColumnIndexOrThrow(Phone.DISPLAY_NAME)
            val number = c.getColumnIndexOrThrow(Phone.NUMBER)
            val type = c.getColumnIndexOrThrow(Phone.TYPE)
            val primary = c.getColumnIndexOrThrow(Phone.IS_SUPER_PRIMARY)
            while (rows.size < MAX_CONTACT_ROWS && c.moveToNext()) {
                rows.add(
                    ContactRow(
                        contactId = c.getLong(id),
                        name = c.getString(name),
                        number = c.getString(number),
                        type = if (c.isNull(type)) 0 else c.getInt(type),
                        superPrimary = !c.isNull(primary) && c.getInt(primary) != 0,
                    ),
                )
            }
        }
        return rows
    }

    private companion object {
        const val TAG = "ContactsSource"
        const val READ_TIMEOUT_MS = 5_000L
    }
}
