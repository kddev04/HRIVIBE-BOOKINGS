package com.hrivibe.desk

import android.app.Notification
import android.app.PendingIntent
import android.app.Person
import android.app.RemoteInput
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.graphics.drawable.Icon
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.Parcelable
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import java.time.Instant
import java.time.LocalDate

/** One incoming message read from a WhatsApp, Instagram or Gmail notification. */
class Incoming(
    val channel: String,
    val sender: String,
    val text: String,
    val group: String?,
    val reply: Notification.Action?,
    /** Email only: the sender's address (when Gmail shares it) and the subject line. */
    val address: String? = null,
    val subject: String = "",
) {
    val key get() = "$channel|${group.orEmpty()}|$sender"
}

/**
 * The whiteboard flow:
 *   WhatsApp DMs and Instagram DMs -> auto-reply with the details template, log the lead
 *   WhatsApp groups ("group manager") -> log a lead when Hritik is mentioned or it's a clear booking ask; never reply
 *   Gmail -> log booking emails (no auto-reply)
 *   their answer to the template -> fills in the same lead, but never overwrites what's already there
 * Everything lands in Store, which syncs to the central list. Holding or confirming a date is always Hritik's tap.
 */
object Inbox {
    private val main = Handler(Looper.getMainLooper())
    private val seen = object : LinkedHashMap<String, Boolean>(64, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Boolean>?) = size > 500
    }
    // the chat's own reply box, kept while the app runs so a one-tap answer can go back into that chat
    private val replies = object : LinkedHashMap<String, Notification.Action>(32, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Notification.Action>?) = size > 100
    }

    // what the app itself sent, so it never reads its own replies back as the client's words
    private val sent = ArrayDeque<String>()
    private fun wasSentByUs(text: String) = synchronized(sent) {
        while (sent.size > 50) sent.removeFirst()
        text.trim() in sent || sent.any { it.startsWith(text.trim()) && text.length > 20 }
    }

    fun replyFor(bookingId: String): Notification.Action? = synchronized(replies) { replies[bookingId] }
    private fun remember(bookingId: String, a: Notification.Action?) {
        if (a != null) synchronized(replies) { replies[bookingId] = a }
    }

    /** Fields where a new message may disagree with what the lead already says. */
    private val CHECKED = setOf("date", "time", "venue", "city", "attendees", "duration", "lineup", "type")

    fun read(ctx: Context, sbn: StatusBarNotification): List<Incoming> {
        val n = sbn.notification
        val ex = n.extras
        val channel = when (sbn.packageName) {
            "com.whatsapp", "com.whatsapp.w4b" -> "whatsapp"
            "com.instagram.android" -> "instagram"
            "com.google.android.gm" -> if (Prefs.watchEmail) "email" else return emptyList()
            ctx.packageName -> if (ex.getBoolean(Sim.EXTRA)) ex.getString(Sim.EXTRA_CHANNEL, "whatsapp") else return emptyList()
            else -> return emptyList()
        }
        if (n.flags and Notification.FLAG_GROUP_SUMMARY != 0) return emptyList()
        val reply = n.actions?.firstOrNull { !it.remoteInputs.isNullOrEmpty() }
        val title = ex.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty()

        if (channel == "email") {
            // Gmail: the title is the sender, the text is the subject, the big text is "subject \n snippet"
            val subject = ex.getCharSequence(Notification.EXTRA_TEXT)?.toString().orEmpty().trim()
            val body = (ex.getCharSequence(Notification.EXTRA_BIG_TEXT) ?: subject).toString()
            val m = clean("email", title, body, null, null) ?: return emptyList()
            return listOf(Incoming("email", m.sender, m.text, null, null, emailOf(ex), subject))
        }

        @Suppress("DEPRECATION")
        val msgs: Array<Parcelable>? = ex.getParcelableArray(Notification.EXTRA_MESSAGES)
        // chats only: likes, follows, missed calls and status updates have neither messages nor a reply box
        if (msgs.isNullOrEmpty() && reply == null) return emptyList()

        val isGroup = ex.getBoolean(Notification.EXTRA_IS_GROUP_CONVERSATION)
        val group = if (isGroup) ex.getCharSequence(Notification.EXTRA_CONVERSATION_TITLE)?.toString()
            ?: title.substringBefore(":").trim() else null

        val out = mutableListOf<Incoming>()
        if (!msgs.isNullOrEmpty()) {
            // a chat notification carries the last few unread messages; read each (repeats are skipped in handle)
            val cutoff = System.currentTimeMillis() - 30 * 60_000L
            @Suppress("DEPRECATION")
            val me = (ex.getParcelable(Notification.EXTRA_MESSAGING_PERSON) as? Person)?.name?.toString()
                ?: ex.getCharSequence(Notification.EXTRA_SELF_DISPLAY_NAME)?.toString()
            for (p in msgs.takeLast(6)) {
                val m = p as? Bundle ?: continue
                val time = m.getLong("time", 0L)
                if (time in 1 until cutoff) continue
                val text = m.getCharSequence("text")?.toString().orEmpty()
                @Suppress("DEPRECATION")
                val who = (m.getCharSequence("sender") ?: (m.getParcelable("sender_person") as? Person)?.name)?.toString()
                // no sender means the message is Hritik's own (or our auto-reply) shown in the thread
                if (who == null || (me != null && who == me) || wasSentByUs(text)) continue
                clean(channel, who, text, group, reply)?.let { out += it }
            }
        } else {
            var sender = if (isGroup) title.substringAfter(":").trim() else title
            var text = ex.getCharSequence(Notification.EXTRA_TEXT)?.toString().orEmpty()
            if (channel == "instagram" && sender.equals("Instagram", ignoreCase = true)) {
                // some Instagram builds post "username: message" under the app name
                Regex("^([\\w.]+):\\s+(.+)$", RegexOption.DOT_MATCHES_ALL).find(text)?.let {
                    sender = it.groupValues[1]; text = it.groupValues[2]
                }
            }
            clean(channel, sender, text, group, reply)?.let { out += it }
        }
        return out
    }

    /** Gmail lists the sender as a mailto: person on the notification. */
    @Suppress("DEPRECATION")
    private fun emailOf(ex: Bundle): String? {
        val uris = runCatching { ex.getParcelableArrayList<Person>(Notification.EXTRA_PEOPLE_LIST)?.mapNotNull { it.uri } }.getOrNull().orEmpty() +
            (ex.getStringArray(Notification.EXTRA_PEOPLE)?.toList() ?: emptyList())
        return uris.firstOrNull { it.startsWith("mailto:") }?.removePrefix("mailto:")?.substringBefore('?')?.trim()?.takeIf { Actions.isEmail(it) }
    }

    private fun clean(channel: String, rawSender: String, rawText: String, group: String?, reply: Notification.Action?): Incoming? {
        val sender = rawSender.replace(Regex("\\s*\\(\\d+(?: messages?)?\\)$"), "").removePrefix("~").trim()
        val text = rawText.trim()
        if (text.isBlank() || sender.isBlank() || sender.equals("You", ignoreCase = true)) return null
        if (Regex("^\\d+ new messages?$", RegexOption.IGNORE_CASE).matches(text)) return null
        return Incoming(channel, sender, text, group, reply)
    }

    fun handle(ctx: Context, m: Incoming) {
        synchronized(seen) {
            val k = m.key + "|" + m.text
            if (seen.containsKey(k)) return // notification updates repeat the same message
            seen[k] = true
        }
        when {
            m.group != null -> handleGroup(ctx, m)
            m.channel == "email" -> handleEmail(ctx, m)
            else -> handleDm(ctx, m)
        }
    }

    /**
     * Adds what a new message says to a lead. Empty fields are filled in; a value that disagrees
     * with what's already there is NOT applied. It's shown to Hritik with a "Use ..." button instead,
     * so a passing "tomorrow" can never move a date on the calendar.
     */
    private fun fillLead(ctx: Context, open: Booking, m: Incoming, fields: Map<String, String>, title: String?) {
        if (m.group == null) remember(open.id, m.reply) // never answer into a group
        if (!open["msg"].contains(m.text)) open["msg"] = (open["msg"] + "\n" + m.text).trim().takeLast(1500)
        val filled = mutableListOf<String>()
        val proposed = linkedMapOf<String, String>()
        for ((k, v) in fields) {
            if (k == "name") { if (open["name"].isBlank()) open["name"] = v; continue }
            if (open[k].isBlank()) { open[k] = v; filled += k }
            else if (k in CHECKED && !open[k].equals(v, ignoreCase = true)) proposed[k] = v
        }
        Store.save(open)
        val issue = Parser.dateIssue(m.text)
        if (filled.isEmpty() && proposed.isEmpty() && issue == null) return
        val lines = mutableListOf(Notify.digest(open).ifBlank { "No date yet" })
        if (proposed.isNotEmpty()) lines += "They now say " + proposed.map { (k, v) -> "$k ${pretty(k, v)}" }.joinToString(", ") + ". Not changed yet."
        val missing = open.missing()
        lines += if (missing.isNotEmpty()) "Still to ask: ${missing.joinToString(", ")}" else "Everything the template asks for is in."
        Notify.lead(ctx, open,
            title ?: if (proposed.isNotEmpty()) "${open.title} changed details" else "${open.title} sent details",
            lines.joinToString("\n"), proposed, issue)
    }

    private fun pretty(k: String, v: String) =
        if (k == "date") runCatching { Actions.shortDate(LocalDate.parse(v)) }.getOrDefault(v) else v

    private fun handleDm(ctx: Context, m: Incoming) {
        val fields = Parser.parse(m.text)
        val details = Replies.looksLikeDetails(m.text) ||
            fields.keys.intersect(setOf("date", "attendees", "venue", "lineup", "duration")).size >= 2
        val open = Store.findOpenLead(m.channel, m.sender)
        if (open != null) return fillLead(ctx, open, m, fields, null)

        // an enquiry is a clear ask, or a softer one that comes with a date or from a number not in contacts.
        // "party tonight?" from a friend is neither, so friends don't get the template.
        val newNumber = looksLikePhone(m.sender)
        val strong = Replies.isStrongIntent(m.text)
        val soft = Replies.isBookingIntent(m.text)
        val hasDate = "date" in fields || Parser.dateIssue(m.text) != null
        if (!(details || strong || (soft && (hasDate || newNumber)) || (newNumber && hasDate))) return

        val b = Booking.create(m.channel)
        b["contact"] = m.sender
        if (!newNumber) b["name"] = m.sender
        fields.forEach { (k, v) -> if (k != "name" || b["name"].isBlank()) b[k] = v }
        b["msg"] = m.text.take(1500)
        remember(b.id, m.reply)

        val auto = if (m.channel == "instagram") Prefs.autoInstagram else Prefs.autoWhatsApp
        val recently = System.currentTimeMillis() - Prefs.repliedAt(m.key) < 3 * 86_400_000L
        val reply = m.reply
        if (auto && !recently && reply != null && !details) {
            b.status = "replied"
            Prefs.markReplied(m.key)
            Store.save(b)
            val body = Replies.fill(Prefs.template, b["name"])
            // a short pause so it doesn't read like a bot answering in 0 ms
            main.postDelayed({
                if (!sendReply(ctx, reply, body)) Store.get(b.id)?.let { it.status = "new"; Store.save(it) }
            }, 2500)
            Notify.lead(ctx, b, "Replied to ${b.title} on ${channel(m.channel).label}",
                listOf(Notify.digest(b), "Sent the details template. They said: ${m.text.take(120)}").filter { it.isNotBlank() }.joinToString("\n"),
                issue = Parser.dateIssue(m.text))
        } else {
            Store.save(b)
            Notify.lead(ctx, b, "New enquiry from ${b.title} on ${channel(m.channel).label}",
                listOf(Notify.digest(b), "“${m.text.take(160)}”").filter { it.isNotBlank() }.joinToString("\n"),
                issue = Parser.dateIssue(m.text))
        }
    }

    private fun handleGroup(ctx: Context, m: Incoming) {
        if (!Prefs.watchGroups) return
        val fields = Parser.parse(m.text)
        val mentioned = Replies.mentions(m.text, Prefs.myNames)
        val soft = Replies.isBookingIntent(m.text)
        val lead = (mentioned && (soft || "date" in fields)) || (soft && (Replies.isStrongIntent(m.text) || "date" in fields))
        if (!lead) return
        val where = if (mentioned) "You were mentioned in ${m.group}" else "Lead in ${m.group}"

        // the same person in the same group within two days is the same lead
        val since = System.currentTimeMillis() - 2 * 86_400_000L
        val open = Store.all().lastOrNull {
            it.isGroupLead && it["notes"].startsWith(Booking.GROUP_NOTE + m.group) &&
                it["contact"].equals(m.sender, ignoreCase = true) && it.status in setOf("new", "replied") &&
                (runCatching { Instant.parse(it.receivedAt).toEpochMilli() }.getOrNull() ?: 0L) > since
        }
        if (open != null) return fillLead(ctx, open, m, fields, where)

        val b = Booking.create(m.channel)
        b["contact"] = m.sender
        if (!looksLikePhone(m.sender)) b["name"] = m.sender
        b["notes"] = Booking.GROUP_NOTE + m.group
        b["msg"] = m.text.take(1500)
        fields.forEach { (k, v) -> if (k != "name") b[k] = v }
        Store.save(b)
        Notify.lead(ctx, b, where, listOf(Notify.digest(b), "${m.sender}: ${m.text.take(160)}").filter { it.isNotBlank() }.joinToString("\n"),
            issue = Parser.dateIssue(m.text))
    }

    private fun handleEmail(ctx: Context, m: Incoming) {
        val contact = m.address ?: m.sender
        if (Replies.isPromo(m.text, contact)) return
        val fields = Parser.parse(m.text)
        val open = Store.findOpenLead("email", contact)
        if (open != null) return fillLead(ctx, open, m, fields, "Email from ${open.title}")
        if (!Replies.isEmailEnquiry(m.text, "date" in fields || Parser.dateIssue(m.text) != null)) return
        val b = Booking.create("email")
        b["contact"] = contact
        b["name"] = m.sender
        fields.forEach { (k, v) -> if (k != "name") b[k] = v }
        if (m.subject.isNotBlank()) b["notes"] = "Subject: ${m.subject.take(140)}"
        b["msg"] = m.text.take(1500)
        Store.save(b)
        Notify.lead(ctx, b, "Booking email from ${b.title}",
            listOf(Notify.digest(b), m.text.take(200)).filter { it.isNotBlank() }.joinToString("\n"),
            issue = Parser.dateIssue(m.text))
    }

    fun looksLikePhone(s: String) = Regex("^[+\\d][\\d\\s()-]{6,}$").matches(s.trim())

    /** Answer through the notification's own reply box, exactly like typing in the shade. */
    fun sendReply(ctx: Context, action: Notification.Action, text: String): Boolean {
        val inputs = action.remoteInputs ?: return false
        val intent = Intent()
        val results = Bundle()
        inputs.forEach { results.putCharSequence(it.resultKey, text) }
        RemoteInput.addResultsToIntent(inputs, intent, results)
        return try {
            synchronized(sent) { sent += text.trim() }
            action.actionIntent.send(ctx, 0, intent)
            true
        } catch (e: PendingIntent.CanceledException) {
            false
        }
    }
}

class ReplyListener : NotificationListenerService() {
    override fun onListenerConnected() { App.ensure(this) }

    override fun onNotificationPosted(sbn: StatusBarNotification) {
        App.ensure(this)
        val list = runCatching { Inbox.read(this, sbn) }.getOrNull() ?: return
        list.forEach { m -> runCatching { Inbox.handle(this, m) } }
    }
}

/** Pretend messages, so the whole path can be tried without a second phone. */
object Sim {
    const val EXTRA = "hrivibe.sim"
    const val EXTRA_CHANNEL = "hrivibe.sim.channel"
    const val SENDER = "Riya Shah (test)"

    /** [group] set = a pretend WhatsApp group message from [sender]. */
    fun post(ctx: Context, text: String, sender: String = SENDER, group: String? = null, channel: String = "whatsapp") {
        val them = Person.Builder().setName(sender).build()
        val me = Person.Builder().setName("You").build()
        val style = Notification.MessagingStyle(me).addMessage(text, System.currentTimeMillis(), them)
        if (group != null) style.setConversationTitle(group).setGroupConversation(true)
        val input = RemoteInput.Builder("reply_text").setLabel("Reply").build()
        val flags = PendingIntent.FLAG_UPDATE_CURRENT or (if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0)
        val replyPi = PendingIntent.getBroadcast(ctx, 77, Intent(ctx, SimReplyReceiver::class.java), flags)
        val action = Notification.Action.Builder(Icon.createWithResource(ctx, R.drawable.ic_stat), "Reply", replyPi)
            .addRemoteInput(input).build()
        val n = Notify.builder(ctx, Notify.CH_SIM)
            .setContentTitle(group ?: sender)
            .setContentText(text)
            .setStyle(style)
            .addAction(action)
            .addExtras(Bundle().apply { putBoolean(EXTRA, true); putString(EXTRA_CHANNEL, channel) })
            .setAutoCancel(true)
            .build()
        Notify.post(ctx, 7700 + (text.hashCode() and 0xff), n)
    }
}

class SimReplyReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) {
        App.ensure(ctx)
        val text = RemoteInput.getResultsFromIntent(intent)?.getCharSequence("reply_text")?.toString() ?: return
        Prefs.simLastReply = text
        Notify.post(ctx, 7799, Notify.builder(ctx, Notify.CH_SIM)
            .setContentTitle("Test chat: your auto-reply")
            .setContentText(text.lineSequence().first())
            .setStyle(Notification.BigTextStyle().bigText(text))
            .setAutoCancel(true)
            .build())
    }
}
