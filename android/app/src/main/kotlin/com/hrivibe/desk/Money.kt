package com.hrivibe.desk

import java.time.LocalDate
import java.time.YearMonth

/**
 * The funds side of the desk: what each gig pays, what has come in, what's still due, and the
 * numbers behind the Money tab. Pure Kotlin (no Android), so every figure is unit-tested.
 *
 * A gig counts as income once it is ✸ confirmed or played. Holds and enquiries never count.
 * Amounts are whole units in the booking's own currency (INR unless set); totals are kept per
 * currency and never converted, so an AED gig is never mixed into rupees.
 */
object Money {
    val CURRENCIES = listOf("INR", "AED", "SGD", "THB", "MYR", "USD", "EUR", "GBP")

    /** "45,000" / "45000" / "₹ 45000" -> 45000. Blank or junk -> null. */
    fun amount(s: String): Long? {
        val t = s.replace(Regex("[,\\s₹]"), "")
        if (!Regex("^\\d{1,10}(\\.\\d{1,2})?$").matches(t)) return null
        return Math.round(t.toDouble())
    }

    fun currency(b: Booking) = b["currency"].ifBlank { "INR" }
    fun fee(b: Booking) = amount(b["fee"]) ?: 0L
    fun received(b: Booking) = amount(b["received"]) ?: 0L
    fun costs(b: Booking) = amount(b["costs"]) ?: 0L
    fun due(b: Booking) = (fee(b) - received(b)).coerceAtLeast(0L)
    fun isIncome(b: Booking) = !b.isTest && (b.status == "confirmed" || b.status == "done")

    /** ₹1,50,000 for rupees (Indian grouping), AED 5,000 for everything else. */
    fun fmt(v: Long, cur: String = "INR"): String {
        if (cur == "INR") return "₹" + indian(v)
        return "$cur " + String.format(java.util.Locale.ENGLISH, "%,d", v)
    }

    fun indian(v: Long): String {
        val neg = v < 0
        val s = kotlin.math.abs(v).toString()
        if (s.length <= 3) return (if (neg) "-" else "") + s
        var head = s.dropLast(3)
        val parts = mutableListOf<String>()
        while (head.length > 2) { parts.add(0, head.takeLast(2)); head = head.dropLast(2) }
        if (head.isNotEmpty()) parts.add(0, head)
        return (if (neg) "-" else "") + parts.joinToString(",") + "," + s.takeLast(3)
    }

    /** Per-currency totals for a set of gigs. */
    class Totals {
        var gigs = 0; var booked = 0L; var received = 0L; var due = 0L; var costs = 0L
        val profit get() = booked - costs
    }

    fun totals(gigs: List<Booking>): Map<String, Totals> {
        val out = linkedMapOf<String, Totals>()
        for (b in gigs.sortedBy { if (currency(it) == "INR") 0 else 1 }) {
            val t = out.getOrPut(currency(b)) { Totals() }
            t.gigs++; t.booked += fee(b); t.received += received(b); t.due += due(b); t.costs += costs(b)
        }
        return out
    }

    /** "₹45,000 + AED 5,000", or "₹0" when there is nothing. */
    fun show(m: Map<String, Totals>, pick: (Totals) -> Long): String {
        val parts = m.filter { pick(it.value) != 0L }.map { (c, t) -> fmt(pick(t), c) }
        return if (parts.isEmpty()) fmt(0) else parts.joinToString(" + ")
    }

    class Source(val key: String, val leads: Int, val booked: Int, val bookedInr: Long) {
        val rate get() = if (leads == 0) 0 else Math.round(booked * 100.0 / leads).toInt()
    }

    class Insights(
        val month: Map<String, Totals>,
        val year: Map<String, Totals>,
        val dues: List<Booking>,          // confirmed or played, money still to come, soonest first
        val overdue: List<Booking>,       // dues whose gig date has passed
        val noFee: List<Booking>,         // confirmed or played with no fee written down
        val ahead: Map<String, Totals>,   // confirmed in the next 90 days
        val aheadGigs: Int,
        val byMonth: List<Pair<YearMonth, Long>>, // rupees booked per month, Jan..Dec of this year
        val leads: Int, val replied: Int, val held: Int, val booked: Int, val declined: Int,
        val sources: List<Source>,
        val avgFee: Long,                 // rupee gigs with a fee
        val topOccasion: String?,
    ) {
        val conversion get() = if (leads == 0) 0 else Math.round(booked * 100.0 / leads).toInt()
    }

    fun insights(all: List<Booking>, today: LocalDate): Insights {
        val real = all.filter { !it.isTest }
        val income = real.filter { isIncome(it) }
        val dated = income.filter { it.localDate != null }
        val thisMonth = YearMonth.from(today)
        val month = dated.filter { YearMonth.from(it.localDate!!) == thisMonth }
        val year = dated.filter { it.localDate!!.year == today.year }
        val dues = income.filter { due(it) > 0 }.sortedWith(compareBy(nullsLast()) { it.localDate })
        val ahead = dated.filter { val d = it.localDate!!; !d.isBefore(today) && !d.isAfter(today.plusDays(90)) }
        val byMonth = (1..12).map { m ->
            val ym = YearMonth.of(today.year, m)
            ym to dated.filter { YearMonth.from(it.localDate!!) == ym && currency(it) == "INR" }.sumOf { fee(it) }
        }
        // the funnel counts enquiries that arrived this year, wherever they ended up
        val leadsYear = real.filter { it.receivedDate?.year == today.year }
        val sources = listOf("email", "whatsapp", "instagram", "call", "website").map { k ->
            val ls = leadsYear.filter { it.source == k }
            val bk = ls.filter { isIncome(it) }
            Source(k, ls.size, bk.size, bk.filter { currency(it) == "INR" }.sumOf { fee(it) })
        }
        val rupeeFees = income.filter { currency(it) == "INR" && fee(it) > 0 }
        return Insights(
            month = totals(month),
            year = totals(year),
            dues = dues,
            overdue = dues.filter { it.localDate?.isBefore(today) == true },
            noFee = income.filter { fee(it) == 0L }.sortedWith(compareBy(nullsLast()) { it.localDate }),
            ahead = totals(ahead),
            aheadGigs = ahead.size,
            byMonth = byMonth,
            leads = leadsYear.size,
            replied = leadsYear.count { it.status != "new" },
            held = leadsYear.count { it.status in setOf("tentative", "confirmed", "done") },
            booked = leadsYear.count { isIncome(it) },
            declined = leadsYear.count { it.status == "declined" },
            sources = sources,
            avgFee = if (rupeeFees.isEmpty()) 0 else rupeeFees.sumOf { fee(it) } / rupeeFees.size,
            topOccasion = income.map { it["type"] }.filter { it.isNotBlank() }.groupingBy { it }.eachCount().maxByOrNull { it.value }?.key,
        )
    }
}
