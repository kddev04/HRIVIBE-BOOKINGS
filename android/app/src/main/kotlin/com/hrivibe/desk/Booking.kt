package com.hrivibe.desk

import org.json.JSONObject
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.util.Locale

/** Editable fields, in the order the reply template asks for them. Same keys as the website API. */
val FIELDS = listOf(
    "name" to "Name",
    "contact" to "Phone / handle",
    "date" to "Date",
    "time" to "Time",
    "attendees" to "No. of attendees",
    "type" to "Event / occasion",
    "genre" to "Music genre",
    "venue" to "Venue",
    "city" to "City",
    "duration" to "Duration",
    "lineup" to "Line-up",
    "msg" to "What they said",
    "notes" to "Notes",
)
/** Money, edited in its own card: agreed fee, what has come in, gig costs, currency, and the budget they mentioned. */
val MONEY_KEYS = listOf("fee", "received", "costs", "currency", "budget")
val FIELD_KEYS = FIELDS.map { it.first } + MONEY_KEYS

val LINEUPS = listOf("Solo (1 piece, acoustic)", "Duo (2 piece)", "Three-piece", "Full band")
val EVENT_TYPES = listOf(
    "Wedding / sangeet", "Corporate party", "College festival", "Flea festival",
    "Lounge / venue gig", "Private event", "Collab / studio", "Anything else",
)

/** new -> replied (template sent) -> tentative (date on hold) -> confirmed -> done, or declined */
val STATUSES = listOf("new", "replied", "tentative", "confirmed", "done", "declined")
val STATUS_LABEL = mapOf(
    "new" to "New", "replied" to "Template sent", "tentative" to "On hold",
    "confirmed" to "Confirmed", "done" to "Played", "declined" to "Declined",
)

class Booking(
    var id: String,
    var receivedAt: String,
    var updatedAt: String,
    var source: String,
    var status: String,
    val f: MutableMap<String, String> = mutableMapOf(),
    var dirty: Boolean = true,
    var onServer: Boolean = false,
) {
    operator fun get(k: String): String = f[k].orEmpty()
    operator fun set(k: String, v: String) { f[k] = v }

    val title: String get() = this["name"].ifBlank { this["contact"].ifBlank { "Unnamed enquiry" } }
    val localDate: LocalDate? get() = runCatching { LocalDate.parse(this["date"]) }.getOrNull()
    val localTime: LocalTime? get() = runCatching { LocalTime.parse(this["time"]) }.getOrNull()
    /** The day the enquiry arrived, on this phone's clock (receivedAt is UTC: 4 am in India is still yesterday there). */
    val receivedDate: LocalDate? get() = runCatching { Instant.parse(receivedAt).atZone(java.time.ZoneId.systemDefault()).toLocalDate() }.getOrNull()
    val isBooked: Boolean get() = status == "tentative" || status == "confirmed"
    val isGroupLead: Boolean get() = this["notes"].startsWith(GROUP_NOTE)
    /** Made by the Setup test buttons: never synced, never counted in Money. */
    val isTest: Boolean get() = this["name"].contains("(test)") || this["contact"].contains("(test)")

    fun whenText(): String {
        val d = localDate ?: return "No date yet"
        val ds = d.format(DateTimeFormatter.ofPattern("EEE d MMM", Locale.ENGLISH))
        val t = localTime?.format(DateTimeFormatter.ofPattern("h:mm a", Locale.ENGLISH))?.lowercase(Locale.ENGLISH)
        return if (t != null) "$ds · $t" else ds
    }

    fun summary(): String = listOf(this["type"], this["lineup"], this["venue"].ifBlank { this["city"] })
        .filter { it.isNotBlank() }.joinToString(" · ")

    /** What the reply template asks for that is still empty, in plain words. */
    fun missing(): List<String> = listOf(
        "date" to "date", "time" to "time", "attendees" to "crowd size", "type" to "occasion",
        "venue" to "venue", "duration" to "duration", "lineup" to "line-up",
    ).filter { this[it.first].isBlank() }.map { it.second }

    fun copy(): Booking = Booking(id, receivedAt, updatedAt, source, status, f.toMutableMap(), dirty, onServer)

    fun toServerJson(): JSONObject = JSONObject().also { o ->
        o.put("id", id); o.put("source", source); o.put("status", status)
        FIELD_KEYS.forEach { o.put(it, this[it]) }
    }

    fun toLocalJson(): JSONObject = toServerJson().also { o ->
        o.put("receivedAt", receivedAt); o.put("updatedAt", updatedAt)
        o.put("dirty", dirty); o.put("onServer", onServer)
    }

    companion object {
        const val GROUP_NOTE = "From WhatsApp group: "

        fun create(source: String): Booking {
            val now = Instant.now().toString()
            val stamp = now.replace(Regex("[-:.TZ]"), "").take(14)
            val rand = (1..6).map { "abcdefghijklmnopqrstuvwxyz0123456789".random() }.joinToString("")
            return Booking("app-$stamp-$rand", now, now, source, "new")
        }

        fun fromJson(o: JSONObject, fromServer: Boolean): Booking {
            val received = o.optString("receivedAt")
            val b = Booking(
                o.optString("id"), received, o.optString("updatedAt", received).ifBlank { received },
                o.optString("source", "website"), o.optString("status", "new"),
            )
            FIELD_KEYS.forEach { k -> o.optString(k, "").takeIf { it.isNotEmpty() }?.let { b[k] = it } }
            if (fromServer) {
                b.dirty = false; b.onServer = true
            } else {
                b.dirty = o.optBoolean("dirty", true); b.onServer = o.optBoolean("onServer", false)
            }
            return b
        }
    }
}
