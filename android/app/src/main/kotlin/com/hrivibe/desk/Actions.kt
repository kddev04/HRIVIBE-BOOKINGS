package com.hrivibe.desk

import android.app.Notification
import android.app.PendingIntent
import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Bundle
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * One-tap buttons on enquiry notifications. Nothing reaches the calendar as "on hold" or
 * "confirmed" unless Hritik taps it, and a tap never double-books a date.
 */
object Actions {
    const val HOLD = "hold"
    const val CONFIRM = "confirm"
    const val USE = "use"          // take the new date/time/venue they sent
    const val REPLY_OPEN = "reply_open"
    const val REPLY_TAKEN = "reply_taken"

    fun pi(ctx: Context, b: Booking, what: String, values: Map<String, String> = emptyMap()): PendingIntent {
        val i = Intent(ctx, ActionReceiver::class.java)
            .setAction("com.hrivibe.desk.ACT.$what.${b.id}")
            .putExtra("id", b.id)
            .putExtra("what", what)
            .putExtra("values", Bundle().apply { values.forEach { (k, v) -> putString(k, v) } })
        return PendingIntent.getBroadcast(ctx, (b.id + what).hashCode(), i,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
    }

    fun action(ctx: Context, b: Booking, label: String, what: String, values: Map<String, String> = emptyMap()) =
        Notification.Action.Builder(null, label, pi(ctx, b, what, values)).build()

    fun shortDate(d: LocalDate): String = d.format(DateTimeFormatter.ofPattern("EEE d MMM", Locale.ENGLISH))

    /** The buttons an enquiry notification gets, at most three. */
    fun forLead(ctx: Context, b: Booking, proposed: Map<String, String>): List<Notification.Action> {
        val out = mutableListOf<Notification.Action>()
        if (proposed.isNotEmpty()) {
            val what = proposed["date"]?.let { runCatching { shortDate(LocalDate.parse(it)) }.getOrNull() }
                ?: proposed.keys.joinToString(", ")
            out += action(ctx, b, "Use $what", USE, proposed)
            // the old date is in question, so don't offer to hold or answer about it
            if ("date" in proposed) return out
        }
        val d = b.localDate
        val hasReply = Inbox.replyFor(b.id) != null
        if (d != null && !b.isBooked && !d.isBefore(LocalDate.now())) {
            val clash = Store.clashes(b)
            if (clash.isEmpty()) {
                if (hasReply) out += action(ctx, b, "Reply: date open", REPLY_OPEN)
                out += action(ctx, b, "Hold ${shortDate(d)}", HOLD)
                out += action(ctx, b, "Confirm", CONFIRM)
            } else if (hasReply) {
                out += action(ctx, b, "Reply: date taken", REPLY_TAKEN)
            }
        }
        return out.take(3)
    }

    /** The warning line for a lead whose date is already taken. */
    fun clashLine(b: Booking): String? {
        val c = Store.clashes(b).firstOrNull() ?: return null
        return "Heads up: ${shortDate(b.localDate!!)} already has ${c.title} (${STATUS_LABEL[c.status]})."
    }
}

class ActionReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) {
        App.ensure(ctx)
        val id = intent.getStringExtra("id") ?: return
        val b = Store.get(id) ?: return
        val notifId = id.hashCode()
        fun done(title: String, text: String = "") {
            Notify.post(ctx, notifId, Notify.builder(ctx, Notify.CH_LEADS)
                .setContentTitle(title)
                .setContentText(text)
                .setContentIntent(Notify.openPI(ctx, b.id))
                .setAutoCancel(true)
                .setTimeoutAfter(15 * 60_000L)
                .setOnlyAlertOnce(true)
                .build())
        }

        when (intent.getStringExtra("what")) {
            Actions.USE -> {
                val values = intent.getBundleExtra("values") ?: return
                values.keySet().forEach { k -> values.getString(k)?.let { b[k] = it } }
                Store.save(b)
                // dates moved, so offer the next step again
                Notify.lead(ctx, b, "Updated ${b.title}", listOf(b.whenText(), b.summary()).filter { it.isNotBlank() }.joinToString(" · "))
            }
            Actions.HOLD, Actions.CONFIRM -> {
                val d = b.localDate ?: return done("${b.title} has no date yet", "Open it and pick the date first.")
                val clash = Store.clashes(b).firstOrNull()
                if (clash != null) return done("Not changed: ${Actions.shortDate(d)} is taken",
                    "${clash.title} is ${STATUS_LABEL[clash.status]} that day. Open both to decide.")
                val confirm = intent.getStringExtra("what") == Actions.CONFIRM
                b.status = if (confirm) "confirmed" else "tentative"
                Store.save(b)
                done((if (confirm) "Confirmed " else "Holding ") + Actions.shortDate(d) + " for ${b.title}",
                    "Tap to see it. Change it any time in the app.")
            }
            Actions.REPLY_OPEN, Actions.REPLY_TAKEN -> {
                val d = b.localDate ?: return
                val open = intent.getStringExtra("what") == Actions.REPLY_OPEN
                // the calendar may have changed since the notification went up
                if (open && Store.clashes(b).isNotEmpty()) return done("Not sent: ${Actions.shortDate(d)} is now taken", "Open the app to answer them.")
                val text = Replies.withDate(if (open) Replies.DATE_OPEN else Replies.DATE_TAKEN, b["name"], Actions.shortDate(d))
                val reply = Inbox.replyFor(b.id)
                if (reply == null || !Inbox.sendReply(ctx, reply, text)) {
                    return done("Couldn't reply from here", "The chat notification is gone. Open the app and use the WhatsApp button.")
                }
                if (b.status == "new") b.status = "replied"
                if (!open) {
                    // keep the chat open for another date, but take the taken date off the calendar
                    b["notes"] = listOf(b["notes"], "Asked for ${Actions.shortDate(d)}, told them it's taken.").filter { it.isNotBlank() }.joinToString("\n")
                    b["date"] = ""; b["time"] = ""
                }
                Store.save(b)
                done("Sent to ${b.title}", text)
            }
        }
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
