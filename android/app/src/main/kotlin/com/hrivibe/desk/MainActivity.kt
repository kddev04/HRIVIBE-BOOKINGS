package com.hrivibe.desk

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Switch
import android.widget.TextView
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale

class MainActivity : Activity() {
    private lateinit var content: FrameLayout
    private lateinit var nav: LinearLayout
    private var tab = 0
    private var leadFilter = "all"
    private var month: YearMonth = YearMonth.now()
    private var picked: LocalDate? = null
    private val onStore: () -> Unit = { render() }

    private val tabs = listOf("Today", "Calendar", "Leads", "Money", "Setup")
    private val SETUP = 4

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        App.ensure(this)
        tab = savedInstanceState?.getInt("tab") ?: if (setupLeft() > 0 && Store.all().isEmpty()) SETUP else 0
        val root = vbox().apply { setBackgroundColor(C.INK) }
        content = root.put(FrameLayout(this), MATCH, 0, weight = 1f)
        nav = root.put(hbox().apply {
            setBackgroundColor(C.INK)
            setPadding(dp(8), dp(4), dp(8), dp(4))
        }, MATCH, WRAP)
        setContentView(root)
        fitBars(root)
        Store.listen(onStore)
        Reminders.schedule(this)
        SyncJob.schedule(this)
        Sync.soon(this)
    }

    override fun onSaveInstanceState(out: Bundle) { super.onSaveInstanceState(out); out.putInt("tab", tab) }
    override fun onResume() { super.onResume(); render(); Sync.soon(this) }
    override fun onDestroy() { Store.unlisten(onStore); super.onDestroy() }

    private fun render() {
        nav.removeAllViews()
        tabs.forEachIndexed { i, name ->
            val on = i == tab
            val badge = if (i == SETUP && setupLeft() > 0) " ·${setupLeft()}" else ""
            nav.put(text(name + badge, 13f, if (on) C.GOLD else C.DIM, MEDIUM).apply {
                gravity = Gravity.CENTER
                minHeight = dp(52)
                maxLines = 1
                background = if (on) rounded(C.PANEL, dp(14).toFloat()) else null
                setOnClickListener { tab = i; render() }
            }, 0, WRAP, weight = 1f)
        }
        content.removeAllViews()
        content.addView(when (tab) { 0 -> today(); 1 -> calendar(); 2 -> leads(); 3 -> money(); else -> setup() })
    }

    private fun page(): Pair<ScrollView, LinearLayout> {
        val scroll = ScrollView(this)
        val col = vbox().apply { setPadding(dp(20), dp(14), dp(20), dp(32)) }
        scroll.addView(col)
        return scroll to col
    }

    private fun openBooking(id: String) = startActivity(Intent(this, BookingActivity::class.java).putExtra("id", id))

    // ---------------- Today ----------------

    private fun today(): View {
        val (scroll, col) = page()
        val now = LocalDate.now()
        val head = col.put(hbox())
        head.put(ImageView(this).apply {
            setImageResource(R.drawable.logo_word)
            adjustViewBounds = true
            scaleType = ImageView.ScaleType.FIT_START
            contentDescription = "HRIVIBE"
        }, dp(132), dp(37))
        head.put(View(this), 0, 1, weight = 1f)
        head.put(text(now.format(DateTimeFormatter.ofPattern("EEE d MMM", Locale.ENGLISH)), 15f, C.DIM, MEDIUM), WRAP, WRAP)

        val all = Store.all()
        val upcoming = all.filter { it.isBooked && it.localDate?.let { d -> !d.isBefore(now) } == true }
            .sortedWith(compareBy<Booking>({ it.localDate }, { it["time"] }))
        val fresh = all.filter { it.status == "new" }.sortedByDescending { it.receivedAt }
        val replied = all.filter { it.status == "replied" }.sortedByDescending { it.receivedAt }
        // once they've answered with a date, it's the artist's move: hold it, confirm it or pass
        val detailsIn = replied.filter { it["date"].isNotBlank() }
        val waiting = replied.filter { it["date"].isBlank() }

        val headline = when {
            upcoming.isEmpty() -> "Nothing on hold yet"
            upcoming.size == 1 -> "1 gig on the books"
            else -> "${upcoming.size} gigs on the books"
        }
        col.put(display(headline, 34f), top = 26)
        val sub = when {
            fresh.isNotEmpty() -> "${fresh.size} new ${if (fresh.size == 1) "enquiry needs" else "enquiries need"} a reply."
            detailsIn.isNotEmpty() -> "${detailsIn.size} sent their details. Hold the date or confirm."
            waiting.isNotEmpty() -> "Waiting on details from ${waiting.size}."
            else -> "Pick up calls and talk. The bookings land here."
        }
        col.put(text(sub, 16f, C.BONE2), top = 6)
        col.put(button("Note a call", primary = true) {
            startActivity(Notify.captureIntent(this, "call", ""))
        }, top = 18)

        upcoming.firstOrNull()?.let { b ->
            val card = col.put(card().apply {
                background = ripple(rounded(C.PANEL, dp(14).toFloat(), dp(1), C.LINE))
                setOnClickListener { openBooking(b.id) }
            }, top = 22)
            val row = card.put(hbox())
            row.put(label("Next gig", C.GOLD), 0, WRAP, weight = 1f)
            val days = ChronoUnit.DAYS.between(now, b.localDate)
            row.put(pill(when (days) { 0L -> "Today"; 1L -> "Tomorrow"; else -> "In $days days" }, statusColor(b.status)), WRAP, WRAP)
            card.put(text(b.title, 22f, C.BONE, MEDIUM), top = 6)
            card.put(text(b.whenText(), 16f, C.BONE2), top = 2)
            if (b.summary().isNotBlank()) card.put(text(b.summary(), 15f, C.DIM), top = 2)
            if (b["attendees"].isNotBlank() || b["duration"].isNotBlank())
                card.put(text(listOf(b["attendees"].let { if (it.isBlank()) "" else "$it people" }, b["duration"]).filter { it.isNotBlank() }.joinToString(" · "), 15f, C.DIM), top = 2)
        }

        val money = Money.insights(all, now)
        if (money.dues.isNotEmpty()) {
            val owed = Money.totals(money.dues)
            val c = col.put(card().apply {
                background = ripple(rounded(C.PANEL, dp(14).toFloat(), dp(1), if (money.overdue.isNotEmpty()) C.EMBER else C.LINE))
                setOnClickListener { tab = 3; render() }
            }, top = 14)
            c.put(label("Still to come in", if (money.overdue.isNotEmpty()) C.EMBER else C.GOLD))
            c.put(text(Money.show(owed) { it.due }, 22f, C.BONE, MEDIUM), top = 4)
            c.put(text("From ${money.dues.size} ${if (money.dues.size == 1) "gig" else "gigs"}" +
                (if (money.overdue.isNotEmpty()) " · ${money.overdue.size} already played" else "") + ". Tap for Money.", 14f, C.DIM), top = 2)
        }

        if (fresh.isNotEmpty()) {
            col.put(label("Needs a reply"), top = 26)
            fresh.take(6).forEach { b -> col.put(bookingRow(b) { openBooking(b.id) }) }
        }
        if (detailsIn.isNotEmpty()) {
            col.put(label("Details in: hold the date or confirm"), top = 22)
            detailsIn.take(6).forEach { b -> col.put(bookingRow(b) { openBooking(b.id) }) }
        }
        if (waiting.isNotEmpty()) {
            col.put(label("Template sent, waiting on details"), top = 22)
            waiting.take(6).forEach { b ->
                col.put(bookingRow(b) { openBooking(b.id) })
                b.missing().takeIf { it.isNotEmpty() }?.let { col.put(text("Still to ask: ${it.joinToString(", ")}", 13f, C.DIM).apply { setPadding(dp(50), 0, 0, dp(6)) }) }
            }
        }

        // the whiteboard row: where this month's enquiries came from
        col.put(label("This month, by where they came from"), top = 26)
        val thisMonth = all.filter { it.receivedDate?.let { d -> YearMonth.from(d) } == YearMonth.now() }
        val tiles = col.put(hbox(), top = 8)
        listOf("email", "whatsapp", "instagram", "call").forEachIndexed { i, key ->
            val ch = channel(key)
            val n = thisMonth.count { it.source == key }
            val t = tiles.put(vbox().apply {
                gravity = Gravity.CENTER_HORIZONTAL
                setPadding(0, dp(12), 0, dp(12))
                background = ripple(rounded(C.PANEL, dp(12).toFloat(), dp(1), C.LINE))
                setOnClickListener { leadFilter = key; tab = 2; render() }
            }, 0, WRAP, weight = 1f, end = if (i < 3) 8 else 0)
            t.put(display(ch.letter, 30f, ch.color).apply { gravity = Gravity.CENTER }, WRAP, WRAP)
            t.put(text("$n", 18f, C.BONE, MEDIUM).apply { gravity = Gravity.CENTER }, WRAP, WRAP)
            t.put(text(ch.label, 12f, C.DIM).apply { gravity = Gravity.CENTER }, WRAP, WRAP)
        }
        val site = thisMonth.count { it.source == "website" }
        if (site > 0) col.put(text("Plus $site from the website form.", 14f, C.DIM), top = 8)
        col.put(button("How the app works") { startActivity(Intent(this, GuideActivity::class.java)) }, top = 20)

        val left = setupLeft()
        if (left > 0) {
            val c = col.put(card().apply {
                background = ripple(rounded(C.PANEL, dp(14).toFloat(), dp(1), C.EMBER))
                setOnClickListener { tab = SETUP; render() }
            }, top = 24)
            c.put(text("Finish setup: $left ${if (left == 1) "switch" else "switches"} left", 16f, C.BONE, MEDIUM))
            c.put(text("Auto-replies and the call bubble need Android permissions.", 14f, C.DIM), top = 2)
        }
        if (Prefs.token.isBlank()) {
            val c = col.put(card().apply {
                background = ripple(rounded(C.PANEL, dp(14).toFloat(), dp(1), C.GOLD))
                setOnClickListener { tab = SETUP; render() }
            }, top = 14)
            c.put(text("Connect the central bookings list", 16f, C.BONE, MEDIUM))
            c.put(text("Website enquiries and a backup of everything. Tap, then paste the admin token.", 14f, C.DIM), top = 2)
        }
        return scroll
    }

    // ---------------- Calendar ----------------

    private fun calendar(): View {
        val (scroll, col) = page()
        val head = col.put(hbox())
        head.put(text("‹", 30f, C.BONE).apply {
            gravity = Gravity.CENTER
            setOnClickListener { month = month.minusMonths(1); picked = null; render() }
        }, dp(48), dp(48))
        head.put(display(month.format(DateTimeFormatter.ofPattern("MMM ''yy", Locale.ENGLISH)), 32f).apply { gravity = Gravity.CENTER }, 0, WRAP, weight = 1f)
        head.put(text("›", 30f, C.BONE).apply {
            gravity = Gravity.CENTER
            setOnClickListener { month = month.plusMonths(1); picked = null; render() }
        }, dp(48), dp(48))

        val all = Store.all()
        val grid = col.put(MonthView(this).apply {
            this.month = this@MainActivity.month
            bookings = all
            selected = picked
            onPick = { picked = it; render() }
        }, top = 10)
        grid.contentDescription = "Calendar for ${month.format(DateTimeFormatter.ofPattern("MMMM yyyy", Locale.ENGLISH))}"

        val legend = col.put(hbox(), top = 8)
        legend.put(text("○ enquiry   △ on hold   ✸ confirmed", 13f, C.DIM), 0, WRAP, weight = 1f)
        CHANNELS.take(4).forEach { ch -> legend.put(text(ch.letter, 13f, ch.color, DISPLAY), WRAP, WRAP, end = 8) }

        val day = picked
        val list = if (day != null) all.filter { it.localDate == day }
        else all.filter { it.localDate?.let { d -> YearMonth.from(d) == month } == true }
        val listTitle = day?.format(DateTimeFormatter.ofPattern("EEEE d MMMM", Locale.ENGLISH)) ?: "In ${month.format(DateTimeFormatter.ofPattern("MMMM", Locale.ENGLISH))}"
        col.put(label(listTitle), top = 22)
        if (list.isEmpty()) col.put(text(if (day != null) "Free. Nothing booked." else "No dated bookings this month.", 15f, C.DIM), top = 6)
        list.sortedWith(compareBy<Booking>({ it.localDate }, { it["time"] })).forEach { b -> col.put(bookingRow(b) { openBooking(b.id) }) }
        if (day != null) col.put(button("Add a booking on this date") { newBooking("call", day) }, top = 14)
        return scroll
    }

    // ---------------- Leads ----------------

    private fun leads(): View {
        val (scroll, col) = page()
        val head = col.put(hbox())
        head.put(display("Leads", 34f), 0, WRAP, weight = 1f)
        head.put(button("+ Add") { pickSource() }, WRAP, WRAP)

        val filters = listOf("all" to "All", "call" to "Calls", "whatsapp" to "WhatsApp", "groups" to "Groups", "instagram" to "Instagram", "email" to "Email", "website" to "Website")
        col.put(chipRow(*filters.map { (k, l) -> chip(l, leadFilter == k) { leadFilter = k; render() } }.toTypedArray()), top = 14)

        val all = Store.all().sortedByDescending { it.receivedAt }
        val list = when (leadFilter) {
            "all" -> all
            "groups" -> all.filter { it.isGroupLead }
            "whatsapp" -> all.filter { it.source == "whatsapp" && !it.isGroupLead }
            else -> all.filter { it.source == leadFilter }
        }
        if (leadFilter == "groups") col.put(text("Booking talk picked up from WhatsApp groups. The app never replies inside a group: open one to answer the person directly.", 14f, C.DIM), top = 12)
        if (list.isEmpty()) col.put(text("Nothing here yet.", 15f, C.DIM), top = 16)
        list.forEach { b -> col.put(bookingRow(b) { openBooking(b.id) }, top = 2) }
        if (Prefs.syncStatus.isNotBlank()) col.put(text(Prefs.syncStatus, 13f, C.DIM), top = 16)
        return scroll
    }

    private fun pickSource() {
        val opts = listOf("call", "whatsapp", "instagram", "email")
        AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
            .setTitle("Where did it come from?")
            .setItems(opts.map { channel(it).label }.toTypedArray()) { _, i -> newBooking(opts[i], null) }
            .show()
    }

    private fun newBooking(source: String, date: LocalDate?) {
        startActivity(Intent(this, BookingActivity::class.java).putExtra("source", source).apply { date?.let { putExtra("date", it.toString()) } })
    }

    // ---------------- Money ----------------

    private fun money(): View {
        val (scroll, col) = page()
        val now = LocalDate.now()
        val i = Money.insights(Store.all(), now)
        col.put(display("Money", 34f))
        col.put(text("Counts gigs that are ✸ confirmed or played. Holds and enquiries never count. Test leads are left out.", 14f, C.DIM), top = 4)

        // this month at a glance
        fun tile(row: LinearLayout, title: String, value: String, color: Int, last: Boolean = false) {
            val t = row.put(vbox().apply {
                setPadding(dp(14), dp(12), dp(14), dp(12))
                background = rounded(C.PANEL, dp(12).toFloat(), dp(1), C.LINE)
            }, 0, WRAP, weight = 1f, end = if (last) 0 else 8)
            t.put(label(title))
            t.put(text(value, 19f, color, MEDIUM), top = 4)
        }
        col.put(label(now.format(DateTimeFormatter.ofPattern("MMMM", Locale.ENGLISH)) + ": gigs on the books", C.GOLD), top = 20)
        val r1 = col.put(hbox(), top = 8)
        tile(r1, "Booked", Money.show(i.month) { it.booked }, C.BONE)
        tile(r1, "Received", Money.show(i.month) { it.received }, C.BONE, last = true)
        val r2 = col.put(hbox(), top = 8)
        tile(r2, "Costs", Money.show(i.month) { it.costs }, C.BONE2)
        tile(r2, "You keep", Money.show(i.month) { it.profit }, C.GOLD, last = true)

        // what's owed
        val owed = Money.totals(i.dues)
        col.put(label("Still to come in"), top = 24)
        if (i.dues.isEmpty()) col.put(text("Nothing due. Every confirmed gig with a fee is paid in full.", 15f, C.BONE2), top = 6)
        else {
            col.put(text(Money.show(owed) { it.due }, 26f, if (i.overdue.isNotEmpty()) C.EMBER else C.BONE, MEDIUM), top = 4)
            if (i.overdue.isNotEmpty()) col.put(text("${i.overdue.size} played ${if (i.overdue.size == 1) "gig hasn't" else "gigs haven't"} been paid in full.", 14f, C.EMBER), top = 2)
            i.dues.take(8).forEach { b ->
                val late = b.localDate?.isBefore(now) == true
                val row = col.put(hbox().apply {
                    setPadding(0, dp(10), 0, dp(10))
                    background = ripple(rounded(C.INK, dp(8).toFloat()))
                    setOnClickListener { openBooking(b.id) }
                }, top = 2)
                val left = row.put(vbox(), 0, WRAP, weight = 1f, end = 10)
                left.put(text(b.title, 16f, C.BONE, MEDIUM))
                left.put(text(listOf(if (b.localDate != null) b.whenText() else "No date", if (late) "played, unpaid" else "").filter { it.isNotBlank() }.joinToString(" · "), 13f, if (late) C.EMBER else C.DIM), top = 2)
                row.put(text(Money.fmt(Money.due(b), Money.currency(b)), 16f, if (late) C.EMBER else C.BONE, MEDIUM), WRAP, WRAP)
            }
        }
        if (i.noFee.isNotEmpty()) {
            val c = col.put(card().apply { background = rounded(C.PANEL, dp(14).toFloat(), dp(1), C.GOLD) }, top = 14)
            c.put(text("${i.noFee.size} confirmed ${if (i.noFee.size == 1) "gig has" else "gigs have"} no fee written down", 15f, C.BONE, MEDIUM))
            c.put(text("Add the fee so the totals are right: " + i.noFee.take(4).joinToString(", ") { it.title }, 14f, C.DIM), top = 2)
            c.setOnClickListener { openBooking(i.noFee.first().id) }
        }

        // the year
        col.put(label("${now.year}: booked per month"), top = 26)
        col.put(Bars(this).apply { current = YearMonth.from(now); months = i.byMonth }, top = 8)
        val r3 = col.put(hbox(), top = 10)
        tile(r3, "Booked this year", Money.show(i.year) { it.booked }, C.BONE)
        tile(r3, "You keep", Money.show(i.year) { it.profit }, C.GOLD, last = true)
        val r4 = col.put(hbox(), top = 8)
        tile(r4, "Next 90 days", "${i.aheadGigs} ${if (i.aheadGigs == 1) "gig" else "gigs"} · " + Money.show(i.ahead) { it.booked }, C.BONE)
        tile(r4, "Average fee", if (i.avgFee > 0) Money.fmt(i.avgFee) else "—", C.BONE, last = true)

        // the funnel
        col.put(label("${now.year}: enquiries to gigs"), top = 26)
        val steps = listOf("Enquiries" to i.leads, "Answered" to i.replied, "Held or booked" to i.held, "Confirmed" to i.booked, "Declined" to i.declined)
        val max = (steps.maxOf { it.second }).coerceAtLeast(1)
        steps.forEach { (name, n) ->
            val r = col.put(hbox().apply { gravity = Gravity.CENTER_VERTICAL }, top = 6)
            r.put(text(name, 14f, C.BONE2), dp(118), WRAP)
            val track = r.put(android.widget.FrameLayout(this), 0, dp(14), weight = 1f, end = 10)
            track.addView(View(this).apply { background = rounded(C.PANEL2, dp(7).toFloat()) }, android.widget.FrameLayout.LayoutParams(MATCH, MATCH))
            track.post {
                val w = (track.width * n / max.toFloat()).toInt().coerceAtLeast(if (n > 0) dp(6) else 0)
                track.addView(View(this).apply { background = rounded(if (name == "Declined") 0xFF6E6A66.toInt() else C.GOLD, dp(7).toFloat()) },
                    android.widget.FrameLayout.LayoutParams(w, MATCH))
            }
            r.put(text("$n", 14f, C.BONE, MEDIUM), dp(36), WRAP)
        }
        col.put(text(if (i.leads == 0) "No enquiries logged this year yet." else "${i.conversion}% of this year's enquiries became confirmed gigs.", 14f, C.DIM), top = 8)

        // where the gigs come from: the whiteboard letters
        col.put(label("Where the gigs come from"), top = 26)
        i.sources.filter { it.leads > 0 || it.key != "website" }.forEach { s ->
            val ch = channel(s.key)
            val r = col.put(hbox().apply { gravity = Gravity.CENTER_VERTICAL; setPadding(0, dp(8), 0, dp(8)) })
            r.put(badge(ch, 34), dp(34), dp(34), end = 12)
            val mid = r.put(vbox(), 0, WRAP, weight = 1f, end = 8)
            mid.put(text(ch.label, 15f, C.BONE, MEDIUM))
            mid.put(text("${s.leads} ${if (s.leads == 1) "enquiry" else "enquiries"} · ${s.booked} booked" + if (s.leads > 0) " · ${s.rate}%" else "", 13f, C.DIM), top = 2)
            r.put(text(if (s.bookedInr > 0) Money.fmt(s.bookedInr) else "", 15f, C.BONE, MEDIUM), WRAP, WRAP)
        }
        i.topOccasion?.let { col.put(text("Most booked occasion: $it.", 14f, C.DIM), top = 10) }
        return scroll
    }

    // ---------------- Setup ----------------

    private fun hasPerm(p: String) = checkSelfPermission(p) == PackageManager.PERMISSION_GRANTED
    private fun listenerOn() = Settings.Secure.getString(contentResolver, "enabled_notification_listeners")?.contains(packageName) == true

    private fun setupLeft(): Int = listOf(
        listenerOn(), Bubble.canShow(this), hasPerm(Manifest.permission.READ_PHONE_STATE),
        hasPerm(Manifest.permission.RECORD_AUDIO), Notify.canPost(this),
    ).count { !it }

    private fun setup(): View {
        val (scroll, col) = page()
        col.put(display("Setup", 34f))
        col.put(text("Five switches and the app runs on its own.", 16f, C.BONE2), top = 4)
        col.put(button("How the app works") { startActivity(Intent(this, GuideActivity::class.java)) }, top = 12)
        // not connected yet: this is the step people look for, so it goes first
        if (Prefs.token.isBlank()) syncSection(col)

        fun permRow(title: String, why: String, on: Boolean, action: () -> Unit) {
            val c = col.put(card(), top = 10)
            val r = c.put(hbox())
            r.put(text(title, 16f, C.BONE, MEDIUM), 0, WRAP, weight = 1f, end = 8)
            if (on) r.put(pill("On", C.GOLD), WRAP, WRAP)
            else r.put(text("Turn on", 14f, C.INK, MEDIUM).apply {
                gravity = Gravity.CENTER
                minHeight = dp(40)
                setPadding(dp(14), 0, dp(14), 0)
                background = ripple(rounded(C.GOLD, dp(20).toFloat()))
                setOnClickListener { action() }
            }, WRAP, WRAP)
            c.put(text(why, 14f, C.DIM), top = 4)
        }

        permRow("Read WhatsApp & Instagram", "Notification access. Lets the app send the details template to new DMs, read their answers and spot leads in groups.", listenerOn()) {
            startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
        }
        permRow("Bubble over calls", "Display over other apps. Puts the HRIVIBE bubble on the call screen; tap it to talk the booking in.", Bubble.canShow(this)) {
            startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")))
        }
        permRow("Know when a call starts", "Phone and call log. Only used to show the bubble and grab the caller's number.", hasPerm(Manifest.permission.READ_PHONE_STATE)) {
            requestPermissions(arrayOf(Manifest.permission.READ_PHONE_STATE, Manifest.permission.READ_CALL_LOG), 1)
        }
        permRow("Microphone", "Only while the note screen is listening, for the seconds you choose.", hasPerm(Manifest.permission.RECORD_AUDIO)) {
            requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), 2)
        }
        permRow("Notifications", "Reminders before gigs, follow-ups and new leads.", Notify.canPost(this)) {
            if (Build.VERSION.SDK_INT >= 33) requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 3)
        }
        col.put(text("If Android says a setting is restricted (common when the app came from WhatsApp or a download): open App info, tap ⋮ at the top right, choose Allow restricted settings, then try again.", 14f, C.DIM), top = 10)
        col.put(button("Open App info") {
            startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName")))
        }, top = 8)

        // auto-replies
        col.put(label("Auto-replies"), top = 28)
        fun toggle(title: String, sub: String, value: Boolean, set: (Boolean) -> Unit) {
            val r = col.put(hbox().apply { setPadding(0, dp(10), 0, dp(10)) })
            val t = r.put(vbox(), 0, WRAP, weight = 1f, end = 12)
            t.put(text(title, 16f, C.BONE, MEDIUM))
            t.put(text(sub, 14f, C.DIM), top = 2)
            r.put(Switch(this).apply { isChecked = value; setOnCheckedChangeListener { _, v -> set(v) } }, WRAP, WRAP)
        }
        toggle("WhatsApp DMs", "Reply to new booking enquiries with the template", Prefs.autoWhatsApp) { Prefs.autoWhatsApp = it }
        toggle("Instagram DMs", "Same template, through Instagram's reply box", Prefs.autoInstagram) { Prefs.autoInstagram = it }
        toggle("WhatsApp groups", "Log a lead when you're mentioned with a date or booking talk, or someone clearly asks to book. Never replies in a group.", Prefs.watchGroups) { Prefs.watchGroups = it }
        toggle("Gmail", "Log booking emails as leads (E). No auto-reply.", Prefs.watchEmail) { Prefs.watchEmail = it }
        col.put(label("Your names in groups (comma separated)"), top = 14)
        val names = col.put(field(Prefs.myNames, "Hritik, HRIVIBE"), top = 6)
        names.addTextChangedListener(object : android.text.TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun afterTextChanged(e: android.text.Editable?) { Prefs.myNames = e.toString() }
        })
        col.put(text("Each person gets the template once every 3 days at most, and only when they clearly ask to book (or ask from a number not in your contacts). Dates are never held or confirmed without your tap.", 14f, C.DIM), top = 8)

        col.put(label("Reply template ({name} becomes their first name)"), top = 22)
        val tpl = col.put(field(Prefs.template, "Template", multi = true).apply { minLines = 9 }, top = 6)
        val tplRow = col.put(hbox(), top = 8)
        tplRow.put(button("Reset") { tpl.setText(Replies.DEFAULT) }, 0, WRAP, weight = 1f, end = 10)
        tplRow.put(button("Save template", primary = true) { Prefs.template = tpl.text.toString(); toast("Template saved") }, 0, WRAP, weight = 1.6f)

        // calls
        col.put(label("Calls"), top = 28)
        toggle("Note bubble during calls", "Shows while a call is live, and a prompt after it ends", Prefs.callBubble) { Prefs.callBubble = it }
        val lens = col.put(hbox(), top = 6)
        lens.put(text("Listen for", 15f, C.BONE2), WRAP, WRAP, end = 10)
        listOf(15, 30, 45, 60).forEach { s -> lens.put(chip("${s}s", Prefs.listenSeconds == s) { Prefs.listenSeconds = s; render() }, WRAP, WRAP, end = 8) }
        col.put(text("Android gives the microphone to the phone call. If the bubble can't hear you mid-call, put the call on speaker, or tap Note it right after you hang up.", 14f, C.DIM), top = 10)

        if (Prefs.token.isNotBlank()) syncSection(col)

        // try it
        col.put(label("Try it without a real customer"), top = 28)
        col.put(text("Needs notification access on. These post pretend WhatsApp messages from \"${Sim.SENDER}\".", 14f, C.DIM), top = 2)
        col.put(button("1. Pretend someone asks to book") {
            Sim.post(this, "Hi! Are you available to perform at my sister's sangeet in Pune next month? What are your charges?")
        }, top = 10)
        col.put(button("2. Pretend they send the details") {
            Sim.post(this, "Tentative date & time: 19 Dec, 8pm\nNo. Of attendees: 180\nEvent/Occasion: Sangeet\nMusic genre required: Bollywood + retro\nVenue: The Corinthians, Pune\nDuration: 2 hrs\nType: 3 piece band")
        }, top = 8)
        col.put(button("3. Pretend they change the date") {
            Sim.post(this, "Hey, can we do 20 Dec instead?")
        }, top = 8)
        col.put(button("4. Pretend a group mentions you") {
            Sim.post(this, "@Hritik are you free on 31 Dec for the Lonavala NYE party? Need a 4 piece band", "Aman (test)", "Event Managers Pune (test)")
        }, top = 8)
        col.put(button("5. Pretend a call just ended") { Notify.afterCall(this, "Test caller (test)") }, top = 8)
        col.put(button("6. Pretend an Instagram DM") {
            Sim.post(this, "hey! are you available for our college fest on 14th Feb 2027? what's your fee for a full band", "nmims.fest (test)", channel = "instagram")
        }, top = 8)
        col.put(button("7. Pretend a booking email") {
            Sim.post(this, "Booking enquiry: annual dinner, Dubai\nHi Hritik, we'd love a 4 piece band (Bollywood + English covers) for our annual dinner on 6 March 2027 at 8pm, around 300 guests, JW Marriott Marquis Dubai.",
                "Events Desk (test)", channel = "email")
        }, top = 8)
        col.put(button("8. Pretend someone gives two dates") {
            Sim.post(this, "Hi, need a band for my brother's wedding, can you do 19th or 20th Dec?", "Kabir (test)")
        }, top = 8)
        if (Prefs.simLastReply.isNotBlank()) col.put(text("Last auto-reply sent:\n${Prefs.simLastReply}", 14f, C.BONE2), top = 10)
        val tests = Store.all().filter { it.isTest }
        col.put(text("Test leads are marked (test). They never go to the central list and never count in Money.", 14f, C.DIM), top = 14)
        col.put(button(if (tests.isEmpty()) "No test leads to remove" else "Remove ${tests.size} test ${if (tests.size == 1) "lead" else "leads"}") {
            Store.all().filter { it.isTest }.forEach { Store.delete(it.id) }
            Notify.clearTests(this)
            toast("Test leads removed"); render()
        }, top = 8)
        return scroll
    }

    /** Site address + the BOOKINGS_ADMIN_TOKEN value, so the phone and the website share one list. */
    private fun syncSection(col: LinearLayout) {
        val c = col.put(card().apply {
            background = rounded(C.PANEL, dp(14).toFloat(), dp(1), if (Prefs.token.isBlank()) C.GOLD else C.LINE)
        }, top = 18)
        c.put(text("Central bookings list", 18f, C.BONE, MEDIUM))
        c.put(text("Connects this phone to the website's list, so website enquiries show up here and everything is backed up. " +
            "Paste the BOOKINGS_ADMIN_TOKEN value that was set in Netlify.", 14f, C.DIM), top = 4)
        val site = c.put(field(Prefs.siteUrl, "https://your-site.netlify.app").apply {
            inputType = android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_VARIATION_URI
        }, top = 10)
        val tokenRow = c.put(hbox(), top = 8)
        val token = tokenRow.put(field(Prefs.token, "Admin token", password = true), 0, WRAP, weight = 1f, end = 8)
        tokenRow.put(button("Paste") {
            val clip = getSystemService(android.content.ClipboardManager::class.java)?.primaryClip
            val v = clip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(this)?.toString()?.trim().orEmpty()
            if (v.isBlank()) toast("Nothing copied yet") else token.setText(v)
        }, WRAP, WRAP)
        val syncStatus: TextView = text(Prefs.syncStatus.ifBlank { "Not connected yet." }, 14f, C.DIM)
        c.put(button("Save and sync now", primary = true) {
            Prefs.siteUrl = site.text.toString().trim()
            Prefs.token = token.text.toString().trim()
            syncStatus.text = "Syncing…"
            Sync.run(this) { syncStatus.text = it }
        }, top = 10)
        c.put(syncStatus, top = 8)
    }

    private fun toast(s: String) = android.widget.Toast.makeText(this, s, android.widget.Toast.LENGTH_SHORT).show()

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        render()
    }
}
