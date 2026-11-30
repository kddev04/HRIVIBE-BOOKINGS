package com.hrivibe.desk

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build

object Notify {
    const val CH_CALL = "calls"
    const val CH_LEADS = "leads"
    const val CH_REMIND = "reminders"
    const val CH_SERVICE = "bubble"
    const val CH_SIM = "sim"

    const val ID_DURING_CALL = 2000
    const val ID_AFTER_CALL = 2001

    fun channels(ctx: Context) {
        val nm = ctx.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannels(listOf(
            NotificationChannel(CH_CALL, "Calls: note a booking", NotificationManager.IMPORTANCE_HIGH)
                .apply { description = "Prompt during and right after a call to say the booking details" },
            NotificationChannel(CH_LEADS, "New enquiries", NotificationManager.IMPORTANCE_HIGH)
                .apply { description = "WhatsApp, Instagram and group enquiries, and auto-replies sent" },
            NotificationChannel(CH_REMIND, "Gig reminders", NotificationManager.IMPORTANCE_HIGH)
                .apply { description = "The day before a gig, on the day, and follow-ups" },
            NotificationChannel(CH_SERVICE, "Call bubble", NotificationManager.IMPORTANCE_LOW)
                .apply { description = "Shown while the note bubble is on screen during a call" },
            NotificationChannel(CH_SIM, "Test messages", NotificationManager.IMPORTANCE_HIGH)
                .apply { description = "Pretend WhatsApp messages from the Setup screen" },
        ))
    }

    fun canPost(ctx: Context) = Build.VERSION.SDK_INT < 33 ||
        ctx.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

    fun builder(ctx: Context, ch: String): Notification.Builder =
        Notification.Builder(ctx, ch).setSmallIcon(R.drawable.ic_stat).setColor(C.EMBER)

    fun post(ctx: Context, id: Int, n: Notification) {
        if (canPost(ctx)) ctx.getSystemService(NotificationManager::class.java).notify(id, n)
    }

    /** Takes the Setup test messages and anything about a (test) lead out of the shade. */
    fun clearTests(ctx: Context) {
        val nm = ctx.getSystemService(NotificationManager::class.java)
        nm.activeNotifications.filter { sbn ->
            val ex = sbn.notification.extras
            val words = listOf(Notification.EXTRA_TITLE, Notification.EXTRA_TEXT, Notification.EXTRA_BIG_TEXT)
                .joinToString(" ") { ex.getCharSequence(it)?.toString().orEmpty() }
            sbn.notification.channelId == CH_SIM || words.contains("(test)")
        }.forEach { nm.cancel(it.tag, it.id) }
    }

    fun cancel(ctx: Context, id: Int) = ctx.getSystemService(NotificationManager::class.java).cancel(id)

    fun captureIntent(ctx: Context, source: String, contact: String, bookingId: String? = null): Intent =
        Intent(ctx, CaptureActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            .putExtra("source", source)
            .putExtra("contact", contact)
            .apply { bookingId?.let { putExtra("bookingId", it) } }

    private fun capturePI(ctx: Context, contact: String) = PendingIntent.getActivity(
        ctx, 11, captureIntent(ctx, "call", contact),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    fun openPI(ctx: Context, bookingId: String?): PendingIntent {
        val i = if (bookingId != null) Intent(ctx, BookingActivity::class.java).putExtra("id", bookingId)
        else Intent(ctx, MainActivity::class.java)
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return PendingIntent.getActivity(ctx, (bookingId ?: "main").hashCode(), i, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
    }

    /** Used when the bubble can't be shown (no "display over other apps" permission). */
    fun duringCall(ctx: Context, contact: String) {
        val pi = capturePI(ctx, contact)
        post(ctx, ID_DURING_CALL, builder(ctx, CH_CALL)
            .setContentTitle("On a call")
            .setContentText("Tap to say the date, time, venue and line-up")
            .setContentIntent(pi)
            .addAction(Notification.Action.Builder(null, "Note booking", pi).build())
            .setOngoing(true)
            .setCategory(Notification.CATEGORY_CALL)
            .build())
    }

    fun afterCall(ctx: Context, contact: String) {
        cancel(ctx, ID_DURING_CALL)
        // already noted through the bubble during the call: don't ask again
        val digits = contact.filter { it.isDigit() }.takeLast(10)
        val since = java.time.Instant.now().minusSeconds(20 * 60).toString()
        if (digits.length >= 6 && Store.all().any { it.source == "call" && it["contact"].filter { c -> c.isDigit() }.endsWith(digits) && it.updatedAt > since }) return
        val pi = capturePI(ctx, contact)
        val who = if (contact.isNotBlank()) " with $contact" else ""
        post(ctx, ID_AFTER_CALL, builder(ctx, CH_CALL)
            .setContentTitle("Was that call$who a booking?")
            .setContentText("Tap and say the details while they're fresh")
            .setContentIntent(pi)
            .addAction(Notification.Action.Builder(null, "Note it", pi).build())
            .setAutoCancel(true)
            .setTimeoutAfter(20 * 60_000L)
            .build())
    }

    /** One or two lines with everything picked from the chat: when, what, where, how many, line-up. */
    fun digest(b: Booking): String {
        val first = listOf(if (b.localDate != null) b.whenText() else "", b["type"]).filter { it.isNotBlank() }.joinToString(" · ")
        val second = listOf(
            b["venue"].ifBlank { b["city"] },
            b["attendees"].let { if (it.isBlank()) "" else "$it people" },
            b["duration"], b["lineup"],
        ).filter { it.isNotBlank() }.joinToString(" · ")
        return listOf(first, second).filter { it.isNotBlank() }.joinToString("\n")
    }

    /**
     * An enquiry notification: what the app picked from the chat, anything that needs a look
     * (two dates, a weekday that doesn't match, a clash), and Confirm <date> · Edit · Decline.
     */
    fun lead(ctx: Context, b: Booking, title: String, text: String, proposed: Map<String, String> = emptyMap(), issue: String? = null) {
        val newDate = proposed["date"]?.let { runCatching { java.time.LocalDate.parse(it) }.getOrNull() }
        val body = listOfNotNull(
            text.takeIf { it.isNotBlank() },
            issue?.let { "Check the date: $it" },
            Actions.clashLine(b, newDate ?: b.localDate),
        ).joinToString("\n")
        val nb = builder(ctx, CH_LEADS)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(Notification.BigTextStyle().bigText(body))
            .setContentIntent(openPI(ctx, b.id))
            .setAutoCancel(true)
            // its own group, so stock Android doesn't fold several leads into one stack and hide the buttons
            .setGroup("lead-" + b.id)
        Actions.forLead(ctx, b, proposed, issue).forEach { nb.addAction(it) }
        post(ctx, b.id.hashCode(), nb.build())
    }
}
