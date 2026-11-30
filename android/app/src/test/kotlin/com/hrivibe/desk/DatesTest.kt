package com.hrivibe.desk

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate

/** The calendar must never get a wrong date from a chat, so these are the messages that tend to trip readers up. */
class DatesTest {
    private val today = LocalDate.of(2026, 11, 30) // a Monday

    private fun date(s: String) = Parser.parse(s, today)["date"]
    private fun issue(s: String) = Parser.dateIssue(s, today)

    @Test fun clearDatesInEveryCommonShape() {
        assertEquals("2026-12-19", date("Are you available on 19th December?"))
        assertEquals("2026-12-19", date("are you free dec 19th for a sangeet"))
        assertEquals("2026-12-19", date("Date: 19/12"))
        assertEquals("2026-12-19", date("19-12-2026 at the club"))
        assertEquals("2026-12-19", date("19.12.2026 evening"))
        assertEquals("2026-12-19", date("Saturday 19th Dec, 8pm"))
        assertEquals("2027-01-05", date("5 jan ko shaadi hai"))
        assertEquals("2026-12-19", date("19 tarikh ko free ho?"))
        assertEquals("2026-12-31", date("NYE gig - 31st Dec 2026"))
        // only month/day makes sense, as an international client might write it
        assertEquals("2026-12-19", date("event on 12/19, can you play?"))
    }

    @Test fun numbersThatAreNotDates() {
        assertNull(date("we need a 2-3 hours set"))
        assertNull(date("50-60 people, 3/4 piece band"))
        assertNull(date("budget is 1-2 lakh"))
        assertNull(date("rs 15-20k for the evening"))
        assertNull(date("our cafe is open 24/7"))
        assertNull(date("play from 7-11pm"))
        assertNull(date("hey bro what's up"))
    }

    @Test fun twoDatesAreHritiksCall() {
        assertNull(date("19th or 20th Dec, whichever works"))
        assertEquals("They mentioned 2 dates: Sat 19 Dec or Sun 20 Dec.", issue("19th or 20th Dec, whichever works"))
        assertNull(date("dec 19-20, two day festival"))
        assertNull(date("Either 19 Dec or 2 Jan"))
        assertNull(date("this saturday or sunday?"))
        assertNotNull(issue("this saturday or sunday?"))
    }

    @Test fun weekdayThatDoesNotMatchIsFlagged() {
        // 20 Dec 2026 is a Sunday
        assertNull(date("Saturday 20th December"))
        assertEquals("They said Saturday, but 20 Dec is a Sunday.", issue("Saturday 20th December"))
        assertNull(issue("Sunday 20th December"))
    }

    @Test fun pastAndFarDatesAreFlagged() {
        assertNull(date("19/12/2025"))
        assertEquals("Fri 19 Dec 2025 has already passed.", issue("19/12/2025"))
        assertNull(date("19 Dec 2030"))
    }

    @Test fun templateAnswerWithAnExtraDateInTheChat() {
        val f = Parser.parse("Tentative date & time: 19 Dec, 8pm\nVenue: Taj\nor maybe 2 jan if that's free", today)
        assertNull(f["date"])
        assertEquals("20:00", f["time"])
    }

    @Test fun relativeWordsOnlyWithoutAnExplicitDate() {
        assertEquals("2026-12-01", date("kal shaam free ho? party hai"))
        assertEquals("2026-12-19", date("kal baat karte hain, gig is on 19 dec"))
        assertEquals("2026-12-05", date("shaniwar ko program hai"))
    }

    @Test fun timeRangesAndDottedDates() {
        assertEquals("19:00", Parser.parse("play from 7-11pm on 19 dec", today)["time"])
        assertEquals("23:00", Parser.parse("set from 11-2am on 31 dec", today)["time"])
        assertNull(Parser.parse("19.12.2026", today)["time"])
        assertEquals("19:30", Parser.parse("19.12.2026 at 7.30 pm", today)["time"])
    }
}
