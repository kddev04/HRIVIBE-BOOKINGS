package com.hrivibe.desk

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import java.time.Instant
import java.time.ZoneId

/**
 * Reminders for the artist:
 *  - the day before a gig that is on hold or confirmed (10:00)
 *  - on the day, three hours before start (or 09:00 when there's no time)
 *  - a follow-up 24 hours after an enquiry that still hasn't moved past "template sent"
 */
object Reminders {
    private const val ACTION = "com.hrivibe.desk.REMIND"

    fun schedule(ctx: Context) {
        val am = ctx.getSystemService(AlarmManager::class.java)
        val prefs = ctx.getSharedPreferences("alarms", Context.MODE_PRIVATE)
        prefs.getStringSet("codes", emptySet())?.forEach { am.cancel(pi(ctx, it.toInt(), null, "")) }

        val zone = ZoneId.systemDefault()
        val now = System.currentTimeMillis()
        val codes = mutableSetOf<String>()
        for (b in Store.all()) {
            val plan = mutableListOf<Pair<Long, String>>()
            val d = b.localDate
            if (b.isBooked && d != null) {
                plan += d.minusDays(1).atTime(10, 0).atZone(zone).toInstant().toEpochMilli() to "tomorrow"
                val t = b.localTime
                val dayOf = if (t != null) d.atTime(t).minusHours(3) else d.atTime(9, 0)
                plan += dayOf.atZone(zone).toInstant().toEpochMilli() to "today"
            }
            if (b.status == "new" || b.status == "replied") {
                runCatching { Instant.parse(b.receivedAt).toEpochMilli() }.getOrNull()
                    ?.let { plan += it + 24 * 3_600_000L to "followup" }
            }
            for ((at, kind) in plan) {
                if (at <= now) continue
                val code = (b.id + kind).hashCode()
                val p = pi(ctx, code, b.id, kind)
                // exact when Android allows it (a booking calendar qualifies), otherwise within the hour
                if (Build.VERSION.SDK_INT < 31 || am.canScheduleExactAlarms()) am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, p)
                else am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, p)
                codes += code.toString()
            }
        }
        prefs.edit().putStringSet("codes", codes).apply()
    }

    private fun pi(ctx: Context, code: Int, id: String?, kind: String): PendingIntent = PendingIntent.getBroadcast(
        ctx, code,
        Intent(ctx, ReminderReceiver::class.java).setAction(ACTION).putExtra("id", id).putExtra("kind", kind),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )
}

class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) {
        App.ensure(ctx)
        val b = Store.get(intent.getStringExtra("id") ?: return) ?: return
        val kind = intent.getStringExtra("kind")
        val (title, text) = when (kind) {
            "followup" -> {
                if (b.status != "new" && b.status != "replied") return
                val ask = b.missing().takeIf { it.isNotEmpty() }?.joinToString(", ") ?: "a final yes"
                "Follow up with ${b.title}" to "${channel(b.source).label} enquiry from yesterday. Still to ask: $ask"
            }
            "tomorrow" -> { if (!b.isBooked) return; "Tomorrow: ${b.title}" to "${b.whenText()} · ${b.summary()}" }
            else -> { if (!b.isBooked) return; "Today: ${b.title}" to "${b.whenText()} · ${b.summary()}" }
        }
        Notify.post(ctx, (b.id + kind).hashCode(), Notify.builder(ctx, Notify.CH_REMIND)
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(android.app.Notification.BigTextStyle().bigText(text))
            .setContentIntent(Notify.openPI(ctx, b.id))
            .setAutoCancel(true)
            .build())
    }
}

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_BOOT_COMPLETED) return
        App.ensure(ctx)
        Prefs.callActive = false
        Reminders.schedule(ctx)
    }
}
