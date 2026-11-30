package com.hrivibe.desk

import android.app.Activity
import android.app.AlertDialog
import android.app.DatePickerDialog
import android.app.TimePickerDialog
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.Gravity
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.util.Locale

/** One booking: status, every template field, and quick actions (call, WhatsApp template, listen & fill). */
class BookingActivity : Activity() {
    private lateinit var b: Booking
    private var isNew = false
    private var edited = false
    private val inputs = mutableMapOf<String, EditText>()
    private lateinit var statusRow: LinearLayout
    private lateinit var dateView: TextView
    private lateinit var timeView: TextView
    private lateinit var lineupView: TextView
    private lateinit var typeView: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        App.ensure(this)
        val id = intent.getStringExtra("id")
        val existing = id?.let { Store.get(it) }
        if (existing != null) b = existing
        else {
            isNew = true
            b = Booking.create(intent.getStringExtra("source") ?: "call")
            intent.getStringExtra("date")?.let { b["date"] = it }
        }
    }

    override fun onResume() {
        super.onResume()
        // pick up changes made by "Listen & fill" or a sync while away
        if (!isNew && !edited) Store.get(b.id)?.let { b = it }
        build()
    }

    override fun onPause() {
        super.onPause()
        if (edited) save(quiet = true)
    }

    private fun build() {
        inputs.clear()
        val scroll = ScrollView(this).apply { setBackgroundColor(C.INK) }
        val col = vbox().apply { setPadding(dp(20), dp(10), dp(20), dp(32)) }
        scroll.addView(col)

        val bar = col.put(hbox())
        bar.put(text("‹ Back", 16f, C.BONE2, MEDIUM).apply {
            setPadding(0, dp(12), dp(16), dp(12)); setOnClickListener { finish() }
        }, WRAP, WRAP)
        bar.put(android.view.View(this), 0, 1, weight = 1f)
        val ch = channel(b.source)
        bar.put(text(if (b.isGroupLead) "WhatsApp group" else ch.label, 14f, ch.color, MEDIUM), WRAP, WRAP, end = 10)
        bar.put(badge(ch, 32), dp(32), dp(32))

        col.put(display(if (isNew) "New booking" else b.title, 30f), top = 8)
        col.put(text(b.whenText(), 16f, C.BONE2), top = 2)

        statusRow = hbox()
        col.put(android.widget.HorizontalScrollView(this).apply { isHorizontalScrollBarEnabled = false; addView(statusRow) }, top = 14)
        renderStatus()

        // quick actions
        val acts = col.put(hbox(), top = 16)
        val phone = phoneDigits(b["contact"])
        if (phone != null) {
            acts.put(button("Call") { startActivity(Intent(Intent.ACTION_DIAL, Uri.parse("tel:${b["contact"]}"))) }, 0, WRAP, weight = 1f, end = 8)
            acts.put(button("WhatsApp template") { sendTemplate(phone) }, 0, WRAP, weight = 1.6f, end = 8)
        } else {
            acts.put(button("Share template") { sendTemplate(null) }, 0, WRAP, weight = 1.4f, end = 8)
        }
        acts.put(button("Listen & fill") {
            if (edited || isNew) save(quiet = true)
            startActivity(Notify.captureIntent(this, b.source, b["contact"], b.id))
        }, 0, WRAP, weight = 1.3f)

        // the one-tap decision: hold or confirm the date they asked for (Hritik's call, never automatic)
        val d = b.localDate
        if (!isNew && d != null && !b.isBooked && b.status != "declined" && b.status != "done") {
            val clash = Store.clashes(b).firstOrNull()
            val box = col.put(card().apply { background = rounded(C.PANEL, dp(14).toFloat(), dp(1), if (clash != null) C.EMBER else C.GOLD) }, top = 16)
            box.put(text(if (clash != null) "${Actions.shortDate(d)} already has ${clash.title} (${STATUS_LABEL[clash.status]})."
                else "${Actions.shortDate(d)} is free on your calendar.", 15f, if (clash != null) C.EMBER else C.BONE, MEDIUM))
            val row = box.put(hbox(), top = 10)
            if (clash == null) {
                row.put(button("Confirm ${Actions.shortDate(d)}", primary = true) { setStatus("confirmed") }, 0, WRAP, weight = 1.6f, end = 8)
                row.put(button("Hold") { setStatus("tentative") }, 0, WRAP, weight = 1f)
            }
            val row2 = box.put(hbox(), top = 8)
            row2.put(button("Decline") { setStatus("declined") }, 0, WRAP, weight = 1f, end = 8)
            row2.put(button(if (clash != null) "Tell them it's taken" else "Tell them it's open") { answerDate(phone) }, 0, WRAP, weight = 1.6f)
        }

        val missing = b.missing()
        if (missing.isNotEmpty() && !isNew) col.put(text("Still to ask: ${missing.joinToString(", ")}", 14f, C.GOLD), top = 14)

        moneyCard(col)

        // fields
        for ((key, labelText) in FIELDS) {
            col.put(label(labelText), top = 16)
            when (key) {
                "date" -> dateView = col.put(picker(prettyDate()) { pickDate() }, top = 6)
                "time" -> timeView = col.put(picker(prettyTime()) { pickTime() }, top = 6)
                "lineup" -> lineupView = col.put(picker(b["lineup"].ifBlank { "Choose line-up" }) {
                    choose("Line-up", LINEUPS) { b["lineup"] = it; lineupView.text = it }
                }, top = 6)
                "type" -> typeView = col.put(picker(b["type"].ifBlank { "Choose occasion" }) {
                    choose("Event / occasion", EVENT_TYPES) { b["type"] = it; typeView.text = it }
                }, top = 6)
                else -> {
                    val e = col.put(field(b[key], labelText, multi = key == "msg" || key == "notes"), top = 6)
                    if (key == "attendees") e.inputType = android.text.InputType.TYPE_CLASS_TEXT
                    if (key == "contact") e.inputType = android.text.InputType.TYPE_CLASS_TEXT
                    e.addTextChangedListener(object : android.text.TextWatcher {
                        override fun beforeTextChanged(s: CharSequence?, a: Int, c: Int, d: Int) {}
                        override fun onTextChanged(s: CharSequence?, a: Int, c: Int, d: Int) {}
                        override fun afterTextChanged(s: android.text.Editable?) { edited = true }
                    })
                    inputs[key] = e
                }
            }
        }

        val end = col.put(hbox(), top = 26)
        if (!isNew) end.put(button("Delete") { confirmDelete() }, 0, WRAP, weight = 1f, end = 10)
        end.put(button("Save", primary = true) { save(quiet = false); finish() }, 0, WRAP, weight = 1.6f)
        if (!isNew) col.put(text(if (b.dirty) "Not on the central list yet. It syncs when there's internet." else "Saved on the central list.", 13f, C.DIM).apply { gravity = Gravity.CENTER }, top = 12)

        setContentView(scroll)
        fitBars(scroll)
    }

    /** Fee, money in, costs, currency, and the budget they mentioned. Totals update as you type. */
    private fun moneyCard(col: LinearLayout) {
        val c = col.put(card().apply { background = rounded(C.PANEL, dp(14).toFloat(), dp(1), C.LINE) }, top = 18)
        val head = c.put(hbox().apply { gravity = Gravity.CENTER_VERTICAL })
        head.put(text("Money", 18f, C.BONE, MEDIUM), 0, WRAP, weight = 1f)
        val state = head.put(pill("", C.BONE2), WRAP, WRAP)
        if (b["budget"].isNotBlank()) c.put(text("They mentioned a budget of ${b["budget"]}", 14f, C.GOLD), top = 6)

        fun watch(e: EditText, after: () -> Unit) = e.addTextChangedListener(object : android.text.TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, a: Int, c: Int, d: Int) {}
            override fun onTextChanged(s: CharSequence?, a: Int, c: Int, d: Int) {}
            override fun afterTextChanged(s: android.text.Editable?) { edited = true; after() }
        })
        fun amountField(key: String, title: String, hint: String): EditText {
            c.put(label(title), top = 12)
            val e = c.put(field(b[key], hint), top = 6)
            e.inputType = android.text.InputType.TYPE_CLASS_NUMBER
            inputs[key] = e
            return e
        }

        c.put(label("Currency"), top = 12)
        val curView = c.put(picker(Money.currency(b)) {}, top = 6)
        val fee = amountField("fee", "Agreed fee", "e.g. 45000")
        val got = amountField("received", "Received so far (advance + later payments)", "0")
        val costs = amountField("costs", "Costs (band, travel, sound)", "0")
        val sum = c.put(text("", 15f, C.BONE2), top = 12)

        fun refresh() {
            collect()
            val cur = Money.currency(b)
            val f = Money.fee(b); val r = Money.received(b); val k = Money.costs(b)
            val late = b.localDate?.isBefore(LocalDate.now()) == true
            when {
                f == 0L -> { state.text = "No fee yet"; state.setTextColor(C.BONE2) }
                r >= f -> { state.text = "Paid in full"; state.setTextColor(C.GOLD) }
                else -> { state.text = "${Money.fmt(f - r, cur)} due"; state.setTextColor(if (late) C.EMBER else C.BONE) }
            }
            sum.text = if (f == 0L) "Write the fee down once it's agreed. Money only counts gigs that are confirmed or played."
            else listOfNotNull(
                "Due ${Money.fmt((f - r).coerceAtLeast(0), cur)}",
                if (r > f) "received ${Money.fmt(r - f, cur)} more than the fee" else null,
                "you keep ${Money.fmt(f - k, cur)}",
            ).joinToString(" · ")
        }
        curView.setOnClickListener {
            choose("Currency", Money.CURRENCIES) { b["currency"] = it; curView.text = it; refresh() }
        }
        listOf(fee, got, costs).forEach { watch(it) { refresh() } }

        val row = c.put(hbox(), top = 12)
        row.put(button("Paid in full") {
            collect()
            if (Money.fee(b) == 0L) { android.widget.Toast.makeText(this, "Write the fee first", android.widget.Toast.LENGTH_SHORT).show(); return@button }
            got.setText(Money.fee(b).toString()); save(quiet = true); refresh()
        }, 0, WRAP, weight = 1f, end = 8)
        row.put(button("+ Payment") { addPayment(got) { refresh() } }, 0, WRAP, weight = 1f)

        c.put(label("Budget they mentioned"), top = 12)
        val budget = c.put(field(b["budget"], "e.g. ₹40,000–50,000"), top = 6)
        inputs["budget"] = budget
        watch(budget) {}
        refresh()
    }

    /** Adds an advance or later payment on top of what's already received. */
    private fun addPayment(got: EditText, after: () -> Unit) {
        val e = field("", "Amount").apply { inputType = android.text.InputType.TYPE_CLASS_NUMBER }
        val box = android.widget.FrameLayout(this).apply { setPadding(dp(20), dp(8), dp(20), 0); addView(e) }
        AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
            .setTitle("Payment received")
            .setView(box)
            .setPositiveButton("Add") { _, _ ->
                val add = Money.amount(e.text.toString()) ?: return@setPositiveButton
                val now = (Money.amount(got.text.toString()) ?: 0L) + add
                got.setText(now.toString())
                b["notes"] = listOf(b["notes"], "Payment ${Money.fmt(add, Money.currency(b))} on ${LocalDate.now()}").filter { it.isNotBlank() }.joinToString("\n")
                inputs["notes"]?.setText(b["notes"])
                save(quiet = true); after()
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun renderStatus() {
        statusRow.removeAllViews()
        STATUSES.forEach { s ->
            statusRow.put(chip(STATUS_LABEL.getValue(s), b.status == s) { setStatus(s) }, WRAP, WRAP, end = 8)
        }
    }

    /** Holding or confirming needs a date, and warns before double-booking it. */
    private fun setStatus(s: String, force: Boolean = false) {
        if (s == "tentative" || s == "confirmed") {
            if (b.localDate == null) {
                android.widget.Toast.makeText(this, "Pick the date first", android.widget.Toast.LENGTH_SHORT).show()
                pickDate(); return
            }
            val clash = Store.clashes(b).firstOrNull()
            if (clash != null && !force) {
                AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                    .setTitle("${Actions.shortDate(b.localDate!!)} is already taken")
                    .setMessage("${clash.title} is ${STATUS_LABEL[clash.status]} that day. ${STATUS_LABEL[s]} this one too?")
                    .setPositiveButton("Yes, both") { _, _ -> setStatus(s, force = true) }
                    .setNegativeButton("Cancel", null)
                    .show()
                return
            }
        }
        b.status = s; edited = true; renderStatus()
        if (s == "tentative" || s == "confirmed" || s == "declined") { save(quiet = true); build() }
    }

    /** "Date open" / "date taken" answer, through WhatsApp for a number, or the share sheet otherwise. */
    private fun answerDate(phone: String?) {
        collect()
        val d = b.localDate ?: return
        val taken = Store.clashes(b).isNotEmpty()
        val text = Replies.withDate(if (taken) Replies.DATE_TAKEN else Replies.DATE_OPEN, b["name"], Actions.shortDate(d))
        val i = if (phone != null) Intent(Intent.ACTION_VIEW, Uri.parse("https://wa.me/$phone?text=" + Uri.encode(text)))
        else Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text), "Answer about the date")
        runCatching { startActivity(i) }
        if (b.status == "new") { b.status = "replied"; edited = true; renderStatus() }
    }

    private fun picker(value: String, onClick: () -> Unit): TextView = text(value, 16f, C.BONE).apply {
        minHeight = dp(48)
        gravity = Gravity.CENTER_VERTICAL
        setPadding(dp(14), dp(10), dp(14), dp(10))
        background = ripple(rounded(C.PANEL2, dp(10).toFloat(), dp(1), C.LINE))
        setOnClickListener { onClick() }
    }

    private fun prettyDate() = b.localDate?.format(DateTimeFormatter.ofPattern("EEEE d MMMM yyyy", Locale.ENGLISH)) ?: "Pick a date"
    private fun prettyTime() = b.localTime?.format(DateTimeFormatter.ofPattern("h:mm a", Locale.ENGLISH))?.lowercase(Locale.ENGLISH) ?: "Pick a time"

    private fun pickDate() {
        val d = b.localDate ?: LocalDate.now()
        DatePickerDialog(this, android.R.style.Theme_DeviceDefault_Dialog_Alert, { _, y, m, day ->
            b["date"] = LocalDate.of(y, m + 1, day).toString(); edited = true; dateView.text = prettyDate()
        }, d.year, d.monthValue - 1, d.dayOfMonth).show()
    }

    private fun pickTime() {
        val t = b.localTime ?: LocalTime.of(20, 0)
        TimePickerDialog(this, android.R.style.Theme_DeviceDefault_Dialog_Alert, { _, h, m ->
            b["time"] = Parser.fmt(LocalTime.of(h, m)); edited = true; timeView.text = prettyTime()
        }, t.hour, t.minute, false).show()
    }

    private fun choose(title: String, options: List<String>, set: (String) -> Unit) {
        AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
            .setTitle(title)
            .setItems(options.toTypedArray()) { _, i -> set(options[i]); edited = true }
            .show()
    }

    /** Digits for wa.me, with India's 91 added to a bare 10-digit number. */
    private fun phoneDigits(s: String): String? = Actions.waNumber(s)

    private fun sendTemplate(phone: String?) {
        collect()
        val text = Replies.fill(Prefs.template, b["name"])
        val i = if (phone != null) Intent(Intent.ACTION_VIEW, Uri.parse("https://wa.me/$phone?text=" + Uri.encode(text)))
        else Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text), "Send the details template")
        runCatching { startActivity(i) }
        if (b.status == "new") { b.status = "replied"; edited = true; renderStatus() }
    }

    private fun collect() {
        inputs.forEach { (k, e) -> b[k] = e.text.toString().trim() }
    }

    private fun save(quiet: Boolean) {
        collect()
        val empty = FIELD_KEYS.all { b[it].isBlank() }
        if (isNew && empty) return
        Store.save(b)
        isNew = false
        edited = false
        if (!quiet) android.widget.Toast.makeText(this, "Saved", android.widget.Toast.LENGTH_SHORT).show()
    }

    private fun confirmDelete() {
        AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
            .setTitle("Delete this booking?")
            .setMessage("It's removed from this phone and, at the next sync, from the central list.")
            .setPositiveButton("Delete") { _, _ -> edited = false; Store.delete(b.id); finish() }
            .setNegativeButton("Keep", null)
            .show()
    }
}
