package com.hrivibe.desk

/** The details template Hritik sends, plus the checks that decide when to send it. */
object Replies {
    val DEFAULT = """
        Hi {name}! Kindly let me know a few details please?

        Tentative date & time:
        No. Of attendees:
        Event/Occasion:
        Music genre required:
        Venue:
        Duration:
        Type: (solo performance/2 piece band / 3 piece band / 4 piece band)
    """.trimIndent()

    /** Put the person's first name in, or drop the placeholder when there is no usable name. */
    fun fill(template: String, name: String): String {
        // "Events Desk", "Taj Hotels", "XYZ Entertainment": a company, so no first name
        val business = BUSINESS.containsMatchIn(name)
        val first = name.trim().split(Regex("\\s+")).firstOrNull().orEmpty()
            .takeIf { !business && it.length in 2..20 && it.first().isLetter() }
        return if (first != null) template.replace("{name}", first)
        else template.replace(Regex("\\s?\\{name\\}"), "")
    }

    private val BUSINESS = Regex(
        "\\b(desk|team|events?|entertainment|pvt|ltd|llc|inc|hotels?|resorts?|group|management|agency|media|productions?|" +
            "club|cafe|café|lounge|bar|restaurant|studios?|official|bookings?|info|admin|hr|marketing|weddings?|planners?)\\b",
        RegexOption.IGNORE_CASE,
    )

    private val INTENT = Regex(
        "\\b(book|booking|bookings|gig|gigs|perform|performance|event|wedding|sangeet|mehendi|mehndi|haldi|" +
            "reception|party|corporate|college|fest|festival|birthday|anniversary|available|availability|" +
            "charges?|rates?|price|pricing|quote|quotation|budget|fees?|live music|live band|band for|" +
            "show|concert|cafe|lounge|venue|inquiry|enquiry|shaadi|shadi|program|programme|singer|musician|" +
            "artist|kitna|kitne)\\b",
        RegexOption.IGNORE_CASE,
    )

    // a clear ask: enough on its own to auto-reply in a DM or log a lead from a group
    private val STRONG = Regex(
        "\\b(book|booking|bookings|gig|band|perform|performance|available|availability|charges?|quote|quotation|" +
            "budget|live music|rates?|fees?|kitna lenge|kitne ka)\\b",
        RegexOption.IGNORE_CASE,
    )

    private val LABEL_LINE = Regex(
        "(?im)^\\s*(tentative|date|time|no\\.? ?of|attendees|event|occasion|music genre|genre|venue|duration|type)\\b[^:\\n]{0,30}[:\\-][ \\t]*[^\\s(]",
    )

    /** Sent with one tap when the date they asked about is free on the calendar. */
    const val DATE_OPEN = "Hi {name}! {date} is open as of now. Kindly share the remaining details so I can hold it for you."
    /** Sent with one tap when the date already has a gig on hold or confirmed. */
    const val DATE_TAKEN = "Hi {name}! Sorry, I'm already booked on {date}. Is there another date that works for you?"

    /** "Tell them" after Confirm. */
    const val CONFIRMED = "Hi {name}! {date} is confirmed from my side. Looking forward to it! I'll share the next steps soon."
    /** "Tell them" after Decline, when the date isn't simply taken. */
    const val DECLINED = "Hi {name}! Thank you for thinking of me. Sorry, I won't be able to take this one. Hope to play for you another time!"

    fun withDate(template: String, name: String, date: String) = fill(template.replace("{date}", date), name)

    // ---------- Gmail ----------

    private val EMAIL_ASK = Regex(
        "\\b(enquiry|inquiry|booking request|performance request|artist availability|live act|live performance|" +
            "tech rider|rider|performance fee|artist fee|line-?up for|book (?:you|your band|hrivibe|hritik))\\b",
        RegexOption.IGNORE_CASE,
    )
    private val PROMO_SENDER = Regex(
        "(no-?reply|do-?not-?reply|notifications?@|newsletter|mailer|news@|alerts?@|marketing|promo|offers?@|updates?@|support@)",
        RegexOption.IGNORE_CASE,
    )
    private val PROMO_TEXT = Regex(
        "(unsubscribe|\\d+\\s?% off|\\bsale\\b|\\botp\\b|verification code|your order|has shipped|receipt for|webinar|" +
            "newsletter|grab your tickets|book now|limited seats|tickets? (?:are )?(?:live|selling fast)|password)",
        RegexOption.IGNORE_CASE,
    )

    /** Newsletters, OTPs, shop and ticketing mail: never a booking, whatever words they use. */
    fun isPromo(text: String, from: String) = PROMO_SENDER.containsMatchIn(from) || PROMO_TEXT.containsMatchIn(text)

    /** A real booking email: the filled template, a clear ask, booking-desk words, or softer words with a date. */
    fun isEmailEnquiry(text: String, hasDate: Boolean) =
        looksLikeDetails(text) || isStrongIntent(text) || EMAIL_ASK.containsMatchIn(text) || (isBookingIntent(text) && hasDate)

    /** Did a group message call Hritik out by name or @-mention? */
    fun mentions(text: String, names: String): Boolean {
        if (Regex("@\\s?you\\b", RegexOption.IGNORE_CASE).containsMatchIn(text)) return true
        return names.split(',').map { it.trim().removePrefix("@") }.filter { it.length >= 3 }
            .any { Regex("(?<![\\w])@?" + Regex.escape(it) + "(?![\\w])", RegexOption.IGNORE_CASE).containsMatchIn(text) }
    }

    fun isBookingIntent(text: String) = INTENT.containsMatchIn(text)
    fun isStrongIntent(text: String) = STRONG.containsMatchIn(text)

    /** True when the message answers the template (two or more filled "Label: value" lines). */
    fun looksLikeDetails(text: String) = LABEL_LINE.findAll(text).count() >= 2
}
