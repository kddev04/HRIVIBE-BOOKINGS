package com.hrivibe.desk

import android.app.Activity
import android.os.Bundle
import android.view.Gravity
import android.widget.LinearLayout
import android.widget.ScrollView

/** The explainer: how HRIVIBE Desk works, in Hritik's words, one screen. */
class GuideActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        App.ensure(this)
        val scroll = ScrollView(this).apply { setBackgroundColor(C.INK) }
        val col = vbox().apply { setPadding(dp(20), dp(10), dp(20), dp(40)) }
        scroll.addView(col)

        col.put(text("‹ Back", 16f, C.BONE2, MEDIUM).apply {
            setPadding(0, dp(12), dp(16), dp(12)); setOnClickListener { finish() }
        }, WRAP, WRAP)
        col.put(display("How it works", 34f), top = 4)
        col.put(text("Every enquiry, from anywhere, lands in one list. The app reads the details for you. Nothing goes on your calendar until you tap.", 16f, C.BONE2), top = 6)

        section(col, "Where enquiries come from")
        source(col, "email", "Gmail", "Booking emails become leads. Newsletters, OTPs and ticket offers are ignored. No auto-reply: you answer from the notification.")
        source(col, "whatsapp", "WhatsApp", "A new booking ask gets your details template back automatically (once per person every 3 days). Their answer fills in the lead. In groups, the app logs a lead when you're mentioned or someone clearly asks to book, and never replies in the group.")
        source(col, "instagram", "Instagram", "Same as WhatsApp DMs, through Instagram's reply box.")
        source(col, "call", "Calls", "When a call connects, the HRIVIBE bubble floats over the call. Tap it and say the date, time, crowd, venue and line-up. After every call you also get \"Was that a booking?\".")
        source(col, "website", "Website", "The enquiry form on hrivibetest.netlify.app. These arrive once the central list is connected (Setup).")

        section(col, "The three buttons")
        para(col, "Each enquiry notification shows what the app picked out (date, time, occasion, venue, crowd, line-up), then:")
        bullet(col, "Confirm Sat 19 Dec", "puts ✸ on that date. The app checks the date is clear, ahead and free first, and never double-books.")
        bullet(col, "Edit", "opens the booking to fix anything or pick the date yourself.")
        bullet(col, "Decline", "takes it off the calendar.")
        para(col, "After Confirm or Decline you get Tell them (sends the reply into their chat, or opens WhatsApp, a Gmail draft or Instagram with it typed) and Undo.")

        section(col, "When the app asks you instead")
        para(col, "Confirm is left off, and the notification says why, when:")
        bullet(col, "Two dates", "\"19th or 20th Dec\". You pick with Edit.")
        bullet(col, "Wrong weekday", "\"Saturday 20 Dec\", but 20 Dec is a Sunday.")
        bullet(col, "Past date", "a date that has already gone.")
        bullet(col, "Clash", "that date already has a gig on hold or confirmed.")
        para(col, "\"2-3 hours\", \"50-60 people\", \"3/4 piece\", \"1-2 lakh\" and \"7-11pm\" are never read as dates.")

        section(col, "Calendar")
        para(col, "Marked like the whiteboard: ○ enquiry, △ on hold, ✸ confirmed. The letters under a date (E W I C) show where the enquiries came from. Reminders come the day before a gig and three hours before it.")

        section(col, "Money")
        bullet(col, "On each booking", "write the agreed fee, what you've received and the costs (band, travel, sound). + Payment adds an advance or a later payment; Paid in full settles it. A budget they mentioned in the chat is picked up for you.")
        bullet(col, "The morning after a gig", "a notification asks how it went, with Mark played and Paid in full.")
        bullet(col, "Money tab", "this month booked, received, costs and what you keep; everything still owed (played gigs in red); the year month by month; how many enquiries became gigs; and which of E, W, I, C brings the most work.")
        para(col, "Only ✸ confirmed and played gigs count. Gigs in AED, SGD and other currencies are added up separately, never converted.")

        section(col, "Keep it running")
        bullet(col, "Setup", "all five switches On. Central bookings list: paste the admin token once.")
        bullet(col, "Battery", "on OnePlus: App info → Battery → Allow background activity, so replies go out with the screen off.")
        bullet(col, "Try it", "Setup has test buttons that post pretend messages. Test leads are marked (test), stay on the phone, and Remove test leads clears them.")
        setContentView(scroll)
        fitBars(scroll)
    }

    private fun section(col: LinearLayout, s: String) = col.put(label(s.uppercase(), C.GOLD), top = 28)
    private fun para(col: LinearLayout, s: String) = col.put(text(s, 15f, C.BONE2), top = 8)

    private fun bullet(col: LinearLayout, head: String, body: String) {
        val r = col.put(vbox().apply { setPadding(dp(14), dp(10), dp(14), dp(10)); background = rounded(C.PANEL, dp(12).toFloat()) }, top = 8)
        r.put(text(head, 15f, C.BONE, MEDIUM))
        r.put(text(body, 14f, C.DIM), top = 2)
    }

    private fun source(col: LinearLayout, key: String, title: String, body: String) {
        val row = col.put(hbox().apply { gravity = Gravity.TOP; setPadding(0, dp(10), 0, dp(4)) }, top = 4)
        row.put(badge(channel(key), 36), dp(36), dp(36), end = 12)
        val t = row.put(vbox(), 0, WRAP, weight = 1f)
        t.put(text(title, 16f, C.BONE, MEDIUM))
        t.put(text(body, 14f, C.DIM), top = 2)
    }
}
