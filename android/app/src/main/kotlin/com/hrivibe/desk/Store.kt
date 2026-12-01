package com.hrivibe.desk

import android.content.Context
import android.os.Handler
import android.os.Looper
import org.json.JSONArray
import java.io.File
import java.time.Instant

/**
 * The phone's copy of the central booking list. Works offline; Sync pushes changes to
 * the Netlify API and pulls website enquiries back in.
 */
object Store {
    private lateinit var app: Context
    private lateinit var file: File
    private val items = mutableListOf<Booking>()
    private val listeners = mutableListOf<() -> Unit>()
    private val main = Handler(Looper.getMainLooper())

    fun init(ctx: Context) {
        if (::file.isInitialized) return
        app = ctx.applicationContext
        file = File(app.filesDir, "bookings.json")
        runCatching {
            if (file.exists()) {
                val arr = JSONArray(file.readText())
                for (i in 0 until arr.length()) items += Booking.fromJson(arr.getJSONObject(i), false)
            }
        }
    }

    @Synchronized fun all(): List<Booking> = items.map { it.copy() }
    @Synchronized fun get(id: String): Booking? = items.firstOrNull { it.id == id }?.copy()

    /** The open conversation with this person on this channel, if there is one. */
    @Synchronized fun findOpenLead(source: String, contact: String): Booking? = items.lastOrNull {
        it.source == source && it["contact"].equals(contact, ignoreCase = true) &&
            it.status in setOf("new", "replied", "tentative", "confirmed") && !it.isGroupLead
    }?.copy()

    fun save(b: Booking) {
        synchronized(this) {
            b.updatedAt = Instant.now().toString()
            b.dirty = true
            val i = items.indexOfFirst { it.id == b.id }
            if (i >= 0) items[i] = b.copy() else items += b.copy()
            write()
        }
        changed(local = true)
    }

    fun delete(id: String) {
        synchronized(this) {
            val wasOnServer = items.any { it.id == id && it.onServer }
            items.removeAll { it.id == id }
            if (wasOnServer) Prefs.deleted = Prefs.deleted + id
            write()
        }
        changed(local = true)
    }

    /** Called after a push succeeded. If the record was edited meanwhile it stays dirty. */
    fun markSynced(id: String, updatedAt: String) = synchronized(this) {
        items.firstOrNull { it.id == id && it.updatedAt == updatedAt }?.let { it.dirty = false; it.onServer = true }
        write()
    }

    /**
     * Merge the server list in: unsynced local edits win unless the server copy is newer.
     * Returns the bookings this phone had never seen (website enquiries, mostly).
     */
    fun merge(server: List<Booking>): List<Booking> {
        val arrived = mutableListOf<Booking>()
        synchronized(this) {
            val gone = Prefs.deleted
            for (s in server) {
                if (s.id in gone) continue
                val i = items.indexOfFirst { it.id == s.id }
                if (i < 0) { items += s; arrived += s.copy() }
                // an unsynced edit here wins unless the server copy was changed later
                else if (items[i].dirty) { if (newer(s.updatedAt, items[i].updatedAt)) items[i] = s else items[i].onServer = true }
                // never let an older server copy (a stale read) overwrite what this phone already has
                else if (!newer(items[i].updatedAt, s.updatedAt)) items[i] = s
                else items[i].onServer = true
            }
            write()
        }
        changed(local = false)
        return arrived
    }

    // timestamps come from both JavaScript and Java, with different fraction digits, so compare as instants
    private fun newer(a: String, b: String): Boolean {
        val x = runCatching { Instant.parse(a) }.getOrNull() ?: return false
        val y = runCatching { Instant.parse(b) }.getOrNull() ?: return true
        return x.isAfter(y)
    }

    /** Other gigs already on hold or confirmed for the same date. */
    @Synchronized fun clashes(b: Booking, on: java.time.LocalDate? = b.localDate): List<Booking> {
        val d = on ?: return emptyList()
        return items.filter { it.id != b.id && it.isBooked && it.localDate == d }.map { it.copy() }
    }

    /** Status change from a one-tap button (callers check dates and clashes first). */
    fun setStatus(id: String, status: String): Booking? {
        val b = get(id) ?: return null
        b.status = status
        save(b)
        return b
    }

    fun listen(l: () -> Unit) { listeners += l }
    fun unlisten(l: () -> Unit) { listeners -= l }

    private fun write() {
        val tmp = File(file.path + ".tmp")
        tmp.writeText(JSONArray(items.map { it.toLocalJson() }).toString())
        if (!tmp.renameTo(file)) { file.delete(); tmp.renameTo(file) }
    }

    private fun changed(local: Boolean) {
        main.post {
            listeners.toList().forEach { it() }
            Reminders.schedule(app)
            if (local) Sync.soon(app)
        }
    }
}
