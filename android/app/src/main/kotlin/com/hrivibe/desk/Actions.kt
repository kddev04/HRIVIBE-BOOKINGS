package com.hrivibe.desk

import android.app.Activity
import android.app.Notification
import android.app.PendingIntent
import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.BroadcastReceiver
import android.content.ClipData
import android.content.ClipboardManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import org.json.JSONObject
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * The three buttons on every enquiry: Confirm <date> · Edit · Decline.
 * The app picks the date from the chat; nothing reaches the calendar until Hritik taps Confirm,
 * a tap never double-books, and every Confirm or Decline can be undone from the next notification.
 */
object Actions {
    const val CONFIRM = "confirm"
    const val HOLD = "hold"       // from in-app and older notifications
    const val USE = "use"         // take new details (not a date) they sent
    const val DECLINE = "decline"
    const val TELL = "tell"       // send the confirm / decline message into their chat
    const val UNDO = "undo"
    const val PLAYED = "played"   // the morning after: status -> played
    const val PAID = "paid"       // received = fee

    fun pi(ctx: Context, b: Booking, what: String, extras: Bundle = Bundle()): PendingIntent {
        val i = Intent(ctx, ActionReceiver::class.java)
            .setAction("com.hrivibe.desk.ACT.$what.${b.id}")
            .putExtra("id", b.id)
            .putExtra("what", what)
            .putExtras(extras)
        return PendingIntent.getBroadcast(ctx, (b.id + what).hashCode(), i,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
    }

    fun action(label: String, pi: PendingIntent): Notification.Action = Notification.Action.Builder(null, label, pi).build()

    fun shortDate(d: LocalDate): String = d.format(DateTimeFormatter.ofPattern("EEE d MMM", Locale.ENGLISH))

    private fun bundleOf(m: Map<String, String>) = Bundle().apply { m.forEach { (k, v) -> putString(k, v) } }

    /** Confirm <date> (only when the date is clear, ahead, and free), Edit, Decline. */
    fun forLead(ctx: Context, b: Booking, proposed: Map<String, String>, issue: String?): List<Notification.Action> {
        val out = mutableListOf<Notification.Action>()
        val newDate = proposed["date"]?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
        val d = newDate ?: b.localDate
        val others = proposed - "date"
        if (newDate == null && others.isNotEmpty()) {
            // a new venue or time on its own: take it first, then the date question comes back
            out += action("Use new ${others.keys.joinToString(", ")}", pi(ctx, b, USE, Bundle().apply { putBundle("apply", bundleOf(others)) }))
        } else if (issue == null && d != null && !d.isBefore(LocalDate.now()) && Store.clashes(b, d).isEmpty() &&
            (newDate != null || b.status != "confirmed") && b.status != "done") {
            out += action("Confirm ${shortDate(d)}", pi(ctx, b, CONFIRM, Bundle().apply {
                putString("expect", d.toString())
                putBundle("apply", bundleOf(proposed))
            }))
        }
        out += action("Edit", Notify.openPI(ctx, b.id))
        if (b.status != "declined" && out.size < 3) out += action("Decline", pi(ctx, b, DECLINE))
        return out
    }

    /** The warning line for a lead whose date is already taken. */
    fun clashLine(b: Booking, on: LocalDate? = b.localDate): String? {
        val d = on ?: return null
        val c = Store.clashes(b, d).firstOrNull() ?: return null
        return "Heads up: ${shortDate(d)} already has ${c.title} (${STATUS_LABEL[c.status]})."
    }

    /** What "Tell them" sends after a confirm or a decline. */
    fun tellText(b: Booking, kind: String): String {
        val d = b.localDate
        return when {
            kind == CONFIRM && d != null -> Replies.withDate(Replies.CONFIRMED, b["name"], shortDate(d))
            d != null && Store.clashes(b).isNotEmpty() -> Replies.withDate(Replies.DATE_TAKEN, b["name"], shortDate(d))
            else -> Replies.fill(Replies.DECLINED, b["name"])
        }
    }

    /** Sends straight into the chat when its reply box is at hand, otherwise opens the right app with the text. */
    fun tell(ctx: Context, b: Booking, kind: String): Notification.Action {
        val extras = Bundle().apply { putString("kind", kind) }
        if (!b.isGroupLead && Inbox.replyFor(b.id) != null) return action("Tell them", pi(ctx, b, TELL, extras))
        return action("Tell them", tellActivityPI(ctx, b, kind))
    }

    fun tellActivityPI(ctx: Context, b: Booking, kind: String): PendingIntent = PendingIntent.getActivity(
        ctx, (b.id + "tellA" + kind).hashCode(),
        Intent(ctx, TellActivity::class.java).putExtra("id", b.id).putExtra("kind", kind).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    fun undo(ctx: Context, b: Booking, before: Booking): Notification.Action =
        action("Undo", pi(ctx, b, UNDO, Bundle().apply { putString("prev", before.toLocalJson().toString()) }))

    /** Digits for wa.me, with India's 91 added to a bare 10-digit number. */
    fun waNumber(s: String): String? {
        if (!Inbox.looksLikePhone(s)) return null
        val d = s.filter { it.isDigit() }
        return when {
            d.length == 10 -> "91$d"
            d.length in 11..15 -> d.trimStart('0')
            else -> null
        }
    }

    fun isEmail(s: String) = Regex("^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$").matches(s.trim())
}

class ActionReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) {
        App.ensure(ctx)
        val id = intent.getStringExtra("id") ?: return
        val b = Store.get(id) ?: return
        val before = b.copy()
        val notifId = id.hashCode()
        fun done(title: String, text: String = "", actions: List<Notification.Action> = emptyList()) {
            val nb = Notify.builder(ctx, Notify.CH_LEADS)
                .setContentTitle(title)
                .setContentText(text)
                .setStyle(Notification.BigTextStyle().bigText(text))
                .setContentIntent(Notify.openPI(ctx, b.id))
                .setAutoCancel(true)
                .setTimeoutAfter(30 * 60_000L)
                .setOnlyAlertOnce(true)
            actions.forEach { nb.addAction(it) }
            Notify.post(ctx, notifId, nb.build())
        }
        fun apply() = intent.getBundleExtra("apply")?.let { a -> a.keySet().forEach { k -> a.getString(k)?.let { b[k] = it } } }

        when (val what = intent.getStringExtra("what")) {
            Actions.USE -> {
                apply()
                Store.save(b)
                Notify.lead(ctx, b, "Updated ${b.title}", Notify.digest(b))
            }
            Actions.CONFIRM, Actions.HOLD -> {
                apply()
                val d = b.localDate ?: return done("${b.title} has no date yet", "Tap to open it and pick the date.")
                val expect = intent.getStringExtra("expect")
                // the chat may have moved on since the button went up
                if (expect != null && expect != b["date"]) return done("Not changed: the date moved",
                    "${b.title} now says ${Actions.shortDate(d)}. Tap to check it.")
                if (d.isBefore(LocalDate.now())) return done("Not changed: ${Actions.shortDate(d)} has passed", "Tap to fix the date.")
                val clash = Store.clashes(b).firstOrNull()
                if (clash != null) return done("Not changed: ${Actions.shortDate(d)} is taken",
                    "${clash.title} is ${STATUS_LABEL[clash.status]} that day. Tap to decide.")
                val confirm = what == Actions.CONFIRM
                b.status = if (confirm) "confirmed" else "tentative"
                Store.save(b)
                done((if (confirm) "✸ Confirmed " else "△ Holding ") + Actions.shortDate(d) + " · ${b.title}",
                    listOf(Notify.digest(b), "On your calendar. Tell them, or undo if that was a slip.").joinToString("\n"),
                    listOf(Actions.tell(ctx, b, Actions.CONFIRM), Actions.undo(ctx, b, before)))
            }
            Actions.DECLINE -> {
                b.status = "declined"
                Store.save(b)
                done("Declined · ${b.title}", "Off the calendar. Tell them, or undo if that was a slip.",
                    listOf(Actions.tell(ctx, b, Actions.DECLINE), Actions.undo(ctx, b, before)))
            }
            Actions.PLAYED, Actions.PAID -> {
                if (what == Actions.PLAYED) b.status = "done"
                if (what == Actions.PAID) {
                    if (Money.fee(b) == 0L) return done("${b.title} has no fee yet", "Tap to add the fee first.")
                    b["received"] = Money.fee(b).toString()
                }
                Store.save(b)
                val nid = (b.id + "after").hashCode()
                Notify.cancel(ctx, nid)
                val cur = Money.currency(b)
                // what's left: still owed after "played", or nothing after "paid"
                if (Money.due(b) > 0) afterGig(ctx, b)
                else Notify.post(ctx, nid, Notify.builder(ctx, Notify.CH_REMIND)
                    .setContentTitle(if (what == Actions.PAID) "Paid in full · ${b.title}" else "Played · ${b.title}")
                    .setContentText(if (Money.fee(b) > 0) "${Money.fmt(Money.fee(b), cur)} received. Undo if that was a slip." else "Marked played.")
                    .setContentIntent(Notify.openPI(ctx, b.id))
                    .addAction(Actions.undo(ctx, b, before))
                    .setAutoCancel(true)
                    .setTimeoutAfter(30 * 60_000L)
                    .build())
            }
            Actions.UNDO -> {
                val prev = intent.getStringExtra("prev")?.let { runCatching { Booking.fromJson(JSONObject(it), false) }.getOrNull() } ?: return
                b.status = prev.status
                FIELD_KEYS.forEach { k -> b[k] = prev[k] }
                Store.save(b)
                Notify.lead(ctx, b, "Undone · ${b.title} is ${STATUS_LABEL[b.status]} again", Notify.digest(b))
            }
            Actions.TELL -> {
                val kind = intent.getStringExtra("kind") ?: Actions.CONFIRM
                val text = Actions.tellText(b, kind)
                val reply = Inbox.replyFor(b.id)
                if (reply == null || !Inbox.sendReply(ctx, reply, text)) {
                    return done("Couldn't send from here", "The chat notification is gone. Tap Open chat; the message is ready to paste.",
                        listOf(Actions.action("Open chat", Actions.tellActivityPI(ctx, b, kind))))
                }
                if (b.status == "new") { b.status = "replied"; Store.save(b) }
                done("Sent to ${b.title}", text)
            }
            else -> done("That button is from an older version", "Tap to open ${b.title}.")
        }
    }
}

/**
 * "Tell them" when the chat's reply box isn't at hand: WhatsApp with the text typed in for a number,
 * a Gmail draft for an email address, Instagram with the text on the clipboard, or the share sheet.
 */
class TellActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        App.ensure(this)
        val b = intent.getStringExtra("id")?.let { Store.get(it) }
        if (b == null) { finish(); return }
        val text = Actions.tellText(b, intent.getStringExtra("kind") ?: Actions.CONFIRM)
        val contact = b["contact"].trim()
        val phone = Actions.waNumber(contact)
        val go: Intent = when {
            phone != null -> Intent(Intent.ACTION_VIEW, Uri.parse("https://wa.me/$phone?text=" + Uri.encode(text)))
            Actions.isEmail(contact) -> Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:" + Uri.encode(contact) +
                "?subject=" + Uri.encode("Re: " + b["notes"].lineSequence().firstOrNull { it.startsWith("Subject: ") }?.removePrefix("Subject: ").orEmpty().ifBlank { "your enquiry" }) +
                "&body=" + Uri.encode(text)))
            b.source == "instagram" && contact.isNotBlank() -> {
                copy(text)
                Intent(Intent.ACTION_VIEW, Uri.parse("https://ig.me/m/" + contact.removePrefix("@")))
            }
            else -> Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text), "Tell ${b.title}")
        }
        runCatching { startActivity(go) }.onFailure {
            copy(text)
            android.widget.Toast.makeText(this, "Couldn't open the chat. The message is copied.", android.widget.Toast.LENGTH_LONG).show()
        }
        if (b.status == "new") { b.status = "replied"; Store.save(b) }
        finish()
    }

    private fun copy(text: String) {
        getSystemService(ClipboardManager::class.java)?.setPrimaryClip(ClipData.newPlainText("HRIVIBE reply", text))
        android.widget.Toast.makeText(this, "Message copied. Paste it in the chat.", android.widget.Toast.LENGTH_LONG).show()
    }
}

/** Pulls the central list every half hour, so website enquiries show up without opening the app. */
class SyncJob : JobService() {
    override fun onStartJob(params: JobParameters): Boolean {
        App.ensure(this)
        if (Prefs.token.isBlank()) return false
        Sync.run(this) { jobFinished(params, false) }
        return true
    }

    override fun onStopJob(params: JobParameters) = true

    companion object {
        private const val ID = 4242

        fun schedule(ctx: Context) = runCatching {
            val js = ctx.getSystemService(JobScheduler::class.java)
            if (js.getPendingJob(ID) != null) return@runCatching
            js.schedule(JobInfo.Builder(ID, ComponentName(ctx, SyncJob::class.java))
                .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
                .setPeriodic(30 * 60_000L)
                .setPersisted(true)
                .build())
        }
    }
}
