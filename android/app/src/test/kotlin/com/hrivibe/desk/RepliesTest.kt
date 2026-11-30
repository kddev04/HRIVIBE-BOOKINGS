package com.hrivibe.desk

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RepliesTest {
    @Test fun mentionByNameOrAt() {
        assertTrue(Replies.mentions("@Hritik are you free on 31st?", "Hritik, HRIVIBE"))
        assertTrue(Replies.mentions("ask hrivibe for the sangeet", "Hritik, HRIVIBE"))
        assertTrue(Replies.mentions("@You can you do this one", "Hritik"))
        assertFalse(Replies.mentions("Hritikaa is coming too", "Hritik"))
        assertFalse(Replies.mentions("need a band for 31st", "Hritik"))
    }

    @Test fun friendsChatIsNotAStrongAsk() {
        assertFalse(Replies.isStrongIntent("party tonight at my place?"))
        assertTrue(Replies.isBookingIntent("party tonight at my place?"))
        assertTrue(Replies.isStrongIntent("Are you available on 12 Jan? What are your charges?"))
        assertTrue(Replies.isStrongIntent("bhai shaadi ke liye kitna lenge"))
    }

    @Test fun gmailKeepsBookingsAndDropsPromos() {
        assertTrue(Replies.isEmailEnquiry("Booking enquiry: annual dinner in Dubai on 6 March", true))
        assertTrue(Replies.isEmailEnquiry("Hi Hritik, could you share your performance fee and tech rider?", false))
        assertFalse(Replies.isEmailEnquiry("Your weekly digest is here", false))
        assertTrue(Replies.isPromo("Book now! 30% off concert tickets this weekend", "deals@bookmyshow.com"))
        assertTrue(Replies.isPromo("Are you available? Reply to this email", "no-reply@linkedin.com"))
        assertFalse(Replies.isPromo("Are you available for our wedding on 19 Dec?", "riya.shah@gmail.com"))
    }

    @Test fun tellThemTexts() {
        assertEquals("Hi Riya! Sat 19 Dec is confirmed from my side. Looking forward to it! I'll share the next steps soon.",
            Replies.withDate(Replies.CONFIRMED, "Riya", "Sat 19 Dec"))
        assertTrue(Replies.fill(Replies.DECLINED, "").startsWith("Hi! Thank you"))
        assertTrue(Replies.fill(Replies.DECLINED, "Events Desk").startsWith("Hi! Thank you"))
        assertTrue(Replies.fill(Replies.DECLINED, "Riya Shah").startsWith("Hi Riya! Thank you"))
    }

    @Test fun availabilityRepliesUseTheDate() {
        assertEquals(
            "Hi Riya! Sun 20 Dec is open as of now. Kindly share the remaining details so I can hold it for you.",
            Replies.withDate(Replies.DATE_OPEN, "Riya Shah", "Sun 20 Dec"),
        )
        assertEquals(
            "Hi! Sorry, I'm already booked on Sun 20 Dec. Is there another date that works for you?",
            Replies.withDate(Replies.DATE_TAKEN, "+91 98765 43210", "Sun 20 Dec"),
        )
    }
}
