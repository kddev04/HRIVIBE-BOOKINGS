package com.hrivibe.desk

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate

class MoneyTest {
    private val today = LocalDate.of(2026, 12, 1)

    private fun gig(status: String, date: String, fee: String = "", received: String = "", costs: String = "",
                    source: String = "whatsapp", currency: String = "", name: String = "Client", type: String = ""): Booking {
        val b = Booking("id-$name-$date-$status", "2026-11-20T10:00:00Z", "2026-11-20T10:00:00Z", source, status)
        b["name"] = name; b["date"] = date; b["fee"] = fee; b["received"] = received; b["costs"] = costs
        b["currency"] = currency; b["type"] = type
        return b
    }

    @Test fun formatsRupeesTheIndianWay() {
        assertEquals("₹999", Money.fmt(999))
        assertEquals("₹45,000", Money.fmt(45_000))
        assertEquals("₹1,50,000", Money.fmt(150_000))
        assertEquals("₹12,34,56,789", Money.fmt(123_456_789))
        assertEquals("AED 5,000", Money.fmt(5_000, "AED"))
    }

    @Test fun amountsAreStrict() {
        assertEquals(45_000L, Money.amount("45,000"))
        assertEquals(45_000L, Money.amount("₹ 45000"))
        assertNull(Money.amount("45k"))
        assertNull(Money.amount("-200"))
        assertNull(Money.amount(""))
    }

    @Test fun insightsCountOnlyConfirmedOrPlayedAndNeverTests() {
        val all = listOf(
            gig("confirmed", "2026-12-19", "45000", "15000", "12000", name = "Riya", type = "Wedding / sangeet"),
            gig("done", "2026-11-14", "30000", "20000", "8000", source = "instagram", name = "Cafe"),
            gig("tentative", "2026-12-24", "60000", name = "Hold"),             // a hold is not income
            gig("confirmed", "2026-12-31", "", name = "NoFee", source = "call"), // fee not written down yet
            gig("confirmed", "2027-03-06", "5000", currency = "AED", source = "email", name = "Dubai"),
            gig("declined", "2026-12-20", "50000", name = "Nope"),
            gig("confirmed", "2026-12-19", "99999", name = "Riya Shah (test)"), // test buttons never count
        )
        val i = Money.insights(all, today)
        assertEquals("₹45,000", Money.show(i.month) { it.booked })
        assertEquals("₹15,000", Money.show(i.month) { it.received })
        assertEquals("₹75,000", Money.show(i.year) { it.booked })
        assertEquals("₹55,000", Money.show(i.year) { it.profit })
        // due: Riya 30,000 + Cafe 10,000 (overdue, played last month) + Dubai AED 5,000
        assertEquals(listOf("Cafe", "Riya", "Dubai"), i.dues.map { it["name"] })
        assertEquals(listOf("Cafe"), i.overdue.map { it["name"] })
        assertEquals(listOf("NoFee"), i.noFee.map { it["name"] })
        // the next 90 days run to 1 Mar, so the Dubai gig on 6 Mar is not in them
        assertEquals("₹45,000", Money.show(i.ahead) { it.booked })
        assertEquals(2, i.aheadGigs)
        assertEquals("₹40,000 + AED 5,000", Money.show(Money.totals(i.dues)) { it.due })
        assertEquals(45_000L, i.byMonth[11].second)
        assertEquals(30_000L, i.byMonth[10].second)
        assertEquals(6, i.leads)
        assertEquals(4, i.booked)
        assertEquals(67, i.conversion)
        assertEquals(37_500L, i.avgFee)
        assertEquals("Wedding / sangeet", i.topOccasion)
        val ig = i.sources.first { it.key == "instagram" }
        assertEquals(1, ig.leads); assertEquals(1, ig.booked); assertEquals(100, ig.rate)
    }

    @Test fun budgetsFromChats() {
        fun b(s: String) = Parser.parse(s, today)["budget"]
        assertEquals("₹40,000–50,000", b("our budget is around 40-50k"))
        assertEquals("₹1,50,000", b("Budget: ₹1.5 lakh"))
        assertEquals("AED 5,000", b("we can pay AED 5000 for 2 hours"))
        assertEquals("₹60,000", b("budget for 20 dec is 60k"))
        assertEquals("₹75,000", b("Rs. 75,000 all inclusive"))
        assertEquals("USD 800", b("we have $800 for the evening"))
        assertEquals("₹1,00,000–2,00,000", b("budget 1-2 lakh"))
        assertNull(b("what are your charges?"))
        assertNull(b("2-3 hours, 150 people"))
        assertNull(b("budget for 800 guests, tell me your fee"))
        assertNull(b("Tentative date & time: 19 Dec, 8pm\nVenue: The Corinthians"))
    }

    @Test fun earlyMorningInIndiaCountsAsToday() {
        val old = java.util.TimeZone.getDefault()
        java.util.TimeZone.setDefault(java.util.TimeZone.getTimeZone("Asia/Kolkata"))
        try {
            // 4:36 am on 1 Dec in India is still 30 Nov in UTC
            val b = Booking("x", "2026-11-30T23:06:00Z", "2026-11-30T23:06:00Z", "call", "confirmed")
            assertEquals(LocalDate.of(2026, 12, 1), b.receivedDate)
        } finally {
            java.util.TimeZone.setDefault(old)
        }
    }
}
