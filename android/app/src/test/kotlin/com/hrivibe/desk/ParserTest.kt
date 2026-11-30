package com.hrivibe.desk

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class ParserTest {
    private val today = LocalDate.of(2026, 11, 30)

    @Test fun spokenCallNotes() {
        val f = Parser.parse(
            "okay so that's the 11th of December at 7:30 pm, around 150 people, it's a sangeet, " +
                "Bollywood rock, at JW Marriott Pune for 2 hours, three piece band",
            today,
        )
        assertEquals("2026-12-11", f["date"])
        assertEquals("19:30", f["time"])
        assertEquals("150", f["attendees"])
        assertEquals("Wedding / sangeet", f["type"])
        assertEquals("Bollywood, Rock", f["genre"])
        assertEquals("JW Marriott Pune", f["venue"])
        assertEquals("Pune", f["city"])
        assertEquals("2 hours", f["duration"])
        assertEquals("Three-piece", f["lineup"])
    }

    @Test fun filledTemplateFromWhatsApp() {
        val f = Parser.parse(
            """
            Tentative date & time: 31 Dec, 9pm
            No. Of attendees: 200-250
            Event/Occasion: New year party at our cafe
            Music genre required: Retro + Bollywood
            Venue: Hard Rock Cafe, Andheri
            Duration: 2.5 hrs
            Type: 4 piece band
            """.trimIndent(),
            today,
        )
        assertEquals("2026-12-31", f["date"])
        assertEquals("21:00", f["time"])
        assertEquals("200-250", f["attendees"])
        assertEquals("Lounge / venue gig", f["type"])
        assertEquals("Retro + Bollywood", f["genre"])
        assertEquals("Hard Rock Cafe, Andheri", f["venue"])
        assertEquals("2.5 hrs", f["duration"])
        assertEquals("Full band", f["lineup"])
    }

    @Test fun untouchedTemplateGivesNothing() {
        val f = Parser.parse(Replies.fill(Replies.DEFAULT, "Riya"), today)
        assertNull(f["lineup"]); assertNull(f["date"]); assertNull(f["venue"])
    }

    @Test fun hinglish() {
        val f = Parser.parse("kal shaam 7 baje, 100 log, birthday party, 1 ghanta, solo", today)
        assertEquals("2026-12-01", f["date"])
        assertEquals("19:00", f["time"])
        assertEquals("100", f["attendees"])
        assertEquals("Private event", f["type"])
        assertEquals("1 hour", f["duration"])
        assertEquals("Solo (1 piece, acoustic)", f["lineup"])
    }

    @Test fun datesRollIntoNextYearAndWeekdays() {
        assertEquals(LocalDate.of(2027, 1, 14), Parser.findDate("january 14th", today))
        assertEquals(LocalDate.of(2027, 3, 5), Parser.findDate("05/03", today))
        assertEquals(LocalDate.of(2026, 12, 5), Parser.findDate("this saturday works", today))
        assertEquals(LocalDate.of(2026, 12, 22), Parser.findDate(Parser.normalise("on the twenty second"), today))
        assertNull(Parser.findDate("this is my first time booking", today))
    }

    @Test fun timeWordsAndGuards() {
        assertEquals("20:00", Parser.findTime(Parser.normalise("starts at eight"))?.let(Parser::fmt))
        assertEquals("11:00", Parser.findTime("morning 11 baje")?.let(Parser::fmt))
        assertNull(Parser.findTime("saturday night 2 hours set"))
    }

    @Test fun nameFromCall() {
        assertEquals("Riya Shah", Parser.parse("Hi this is Riya Shah, looking for a band", today)["name"])
        assertNull(Parser.parse("this is a wedding enquiry", today)["name"])
    }

    @Test fun repliesDecideWhenToAnswer() {
        assertTrue(Replies.isBookingIntent("Hey! Are you available for a gig on 12th?"))
        assertFalse(Replies.isBookingIntent("bro where are you"))
        assertTrue(Replies.looksLikeDetails("Venue: Taj\nDuration: 2 hrs"))
        assertFalse(Replies.looksLikeDetails(Replies.DEFAULT))
        assertEquals(true, Replies.fill(Replies.DEFAULT, "Riya Shah").startsWith("Hi Riya! Kindly"))
        assertEquals(true, Replies.fill(Replies.DEFAULT, "+91 98765 43210").startsWith("Hi! Kindly"))
    }
}
