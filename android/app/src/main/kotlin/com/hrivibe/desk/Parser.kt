package com.hrivibe.desk

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.time.temporal.TemporalAdjusters
import java.util.Locale

/**
 * Turns what was said on a call, or typed into a WhatsApp / Instagram reply, into booking fields.
 * Handles the filled-in template ("Venue: JW Marriott") and free speech
 * ("so that's the 11th of December, 7:30 pm, around 150 people, three piece").
 * Understands a little Hinglish: kal, parso, aaj, shaam, raat, baje, ghante, log.
 */
object Parser {

    fun parse(raw: String, today: LocalDate = LocalDate.now()): Map<String, String> {
        val out = linkedMapOf<String, String>()
        // template lines are read by label; everything else is read as free speech
        val rest = labelled(raw, out, today)

        val t = normalise(rest)
        if ("date" !in out) findDate(t, today)?.let { out["date"] = it.toString() }
        if ("time" !in out) findTime(t)?.let { out["time"] = fmt(it) }
        if ("attendees" !in out) findAttendees(t)?.let { out["attendees"] = it }
        if ("type" !in out) eventType(t)?.let { out["type"] = it }
        if ("genre" !in out) findGenre(t)?.let { out["genre"] = it }
        if ("venue" !in out) findVenue(rest)?.let { out["venue"] = it }
        if ("city" !in out) findCity(t)?.let { out["city"] = it }
        if ("duration" !in out) findDuration(t)?.let { out["duration"] = it }
        if ("lineup" !in out) findLineup(t)?.let { out["lineup"] = it }
        if ("name" !in out) findName(rest)?.let { out["name"] = it }
        if ("budget" !in out) findBudget(t)?.let { out["budget"] = it }
        // a date only goes in when the whole message agrees on one (no "19th or 20th", no Saturday that isn't)
        val whole = dates(normalise(raw), today)
        if (whole.issue != null) out.remove("date")
        else if ("date" !in out) whole.picked?.let { out["date"] = it.toString() }
        return out
    }

    // ---------- template answers: "Label: value" ----------

    private val LABELS: List<Pair<String, Regex>> = listOf(
        "datetime" to Regex("^(?:tentative\\s+)?date(?:\\s*(?:&|and)\\s*time)?$"),
        "time" to Regex("^(?:start\\s+)?time$"),
        "attendees" to Regex("^(?:no\\.?\\s*of\\s*)?(?:attendees|guests|people|pax|crowd)$"),
        "type" to Regex("^(?:event(?:\\s*/\\s*occasion)?|occasion)$"),
        "genre" to Regex("^(?:music\\s+)?genre(?:\\s+required)?$"),
        "venue" to Regex("^(?:venue|location)$"),
        "city" to Regex("^city$"),
        "duration" to Regex("^duration$"),
        "lineup" to Regex("^(?:type|line\\s?-?\\s?up|band(?:\\s+size)?)$"),
        "name" to Regex("^(?:name|contact person)$"),
        "budget" to Regex("^(?:budget|our budget|approx\\.? budget)$"),
    )
    private val COLON_LINE = Regex("^\\s*[*•\\-]?\\s*([A-Za-z][A-Za-z.&/ \\-]{1,40}?)\\s*:\\s*(.*)$")
    private val DASH_LINE = Regex("^\\s*[*•]?\\s*([A-Za-z][A-Za-z.&/ ]{1,40}?)\\s+[\\-–]\\s+(.*)$")

    /** Reads "Label: value" lines into [out] and returns the lines that weren't template lines. */
    private fun labelled(raw: String, out: MutableMap<String, String>, today: LocalDate): String {
        val rest = StringBuilder()
        for (line in raw.lines()) {
            val m = COLON_LINE.find(line) ?: DASH_LINE.find(line)
            val label = m?.groupValues?.get(1)?.trim()?.lowercase(Locale.ENGLISH)?.replace(Regex("\\s+"), " ")
            val key = label?.let { l -> LABELS.firstOrNull { it.second.matches(l) }?.first }
            if (m == null || key == null) { rest.append(line).append('\n'); continue }
            val value = m.groupValues[2].trim()
            // an untouched template line, e.g. "Type: (solo performance/2 piece band / ...)"
            if (value.isEmpty() || (value.startsWith("(") && value.endsWith(")"))) continue
            val v = normalise(value)
            when (key) {
                "datetime" -> {
                    findDate(v, today)?.let { out["date"] = it.toString() }
                    findTime(v)?.let { out["time"] = fmt(it) }
                }
                "time" -> findTime(v)?.let { out["time"] = fmt(it) }
                "type" -> out["type"] = eventType(v) ?: value.take(60)
                "lineup" -> findLineup(v)?.let { out["lineup"] = it }
                "attendees" -> out["attendees"] = value.take(20)
                "budget" -> out["budget"] = findBudget(v) ?: findBudget("budget $v") ?: value.take(60)
                else -> out[key] = value.take(160)
            }
        }
        return rest.toString()
    }

    // ---------- normalising speech ----------

    private val ORDINALS = listOf(
        "thirty first" to "31st", "twenty first" to "21st", "twenty second" to "22nd", "twenty third" to "23rd",
        "twenty fourth" to "24th", "twenty fifth" to "25th", "twenty sixth" to "26th", "twenty seventh" to "27th",
        "twenty eighth" to "28th", "twenty ninth" to "29th", "thirtieth" to "30th", "twentieth" to "20th",
        "nineteenth" to "19th", "eighteenth" to "18th", "seventeenth" to "17th", "sixteenth" to "16th",
        "fifteenth" to "15th", "fourteenth" to "14th", "thirteenth" to "13th", "twelfth" to "12th",
        "eleventh" to "11th", "tenth" to "10th", "ninth" to "9th", "eighth" to "8th", "seventh" to "7th",
        "sixth" to "6th", "fifth" to "5th", "fourth" to "4th", "third" to "3rd",
    )
    private val NUMBERS = listOf(
        "twelve" to "12", "eleven" to "11", "ten" to "10", "nine" to "9", "eight" to "8", "seven" to "7",
        "six" to "6", "five" to "5", "four" to "4", "three" to "3", "two" to "2", "one" to "1",
    )

    fun normalise(raw: String): String {
        var t = raw.lowercase(Locale.ENGLISH)
            .replace(Regex("\\ba\\.?\\s?m\\.?(?=\\s|$|[,;!?])"), "am")
            .replace(Regex("\\bp\\.?\\s?m\\.?(?=\\s|$|[,;!?])"), "pm")
            .replace('–', '-')
        for ((w, d) in ORDINALS) t = t.replace(Regex("\\b$w\\b"), d)
        for ((w, d) in NUMBERS) t = t.replace(Regex("\\b$w\\b"), d)
        t = t.replace(Regex("\\bhalf past (\\d{1,2})\\b"), "$1:30")
            .replace(Regex("\\b(\\d{1,2}) thirty\\b"), "$1:30")
            .replace(Regex("\\b(\\d{1,2}) fifteen\\b"), "$1:15")
            .replace(Regex("\\b(\\d{1,2}) forty five\\b"), "$1:45")
        return t.replace(Regex("[ \\t]+"), " ")
    }

    // ---------- dates ----------

    private const val MON =
        "(jan(?:uary)?|feb(?:ruary)?|mar(?:ch)?|apr(?:il)?|may|june?|july?|aug(?:ust)?|sept?(?:ember)?|oct(?:ober)?|nov(?:ember)?|dec(?:ember)?)"
    private val MONTHS = mapOf(
        "jan" to 1, "feb" to 2, "mar" to 3, "apr" to 4, "may" to 5, "jun" to 6,
        "jul" to 7, "aug" to 8, "sep" to 9, "oct" to 10, "nov" to 11, "dec" to 12,
    )
    private const val ORD = "(?:st|nd|rd|th)?"
    private const val YEAR = ",?\\s*'?(\\d{4})?"
    // "may" is also a verb: "2 may be late"
    private const val NOT_VERB = "(?!\\s+(?:be|have|not|need|want|come|go|i|we)\\b)"
    // what makes a number a count, an amount or a time rather than a day
    private const val NOT_A_DAY =
        "(?!\\s*(?:am|pm|hours?|hrs?|ghante|ghanta|minutes?|mins?|people|persons|log|guests|pax|piece|members|songs?|sets?|k\\b|lakhs?|lacs?|thousand|%|baje|o'?\\s?clock)|[:.]\\d)"
    private const val SEP = "\\s*(?:-|to|or|and|&|/|,)\\s*"

    private val ISO = Regex("\\b(\\d{4})-(\\d{2})-(\\d{2})\\b")
    private val DOTTED = Regex("\\b(\\d{1,2})\\.(\\d{1,2})\\.(\\d{2,4})\\b")
    // "19th or 20th Dec", "19-20 dec": two days, so it's Hritik's call which
    private val LIST_DM = Regex("\\b(\\d{1,2})$ORD$SEP(\\d{1,2})$ORD\\s*(?:of\\s+)?$MON\\b$NOT_VERB$YEAR")
    private val LIST_MD = Regex("\\b$MON\\s+(\\d{1,2})$ORD$SEP(\\d{1,2})$ORD\\b$NOT_A_DAY$YEAR")
    private val DAY_MONTH = Regex("\\b(\\d{1,2})$ORD\\s*(?:of\\s+)?$MON\\b$NOT_VERB$YEAR")
    private val MONTH_DAY = Regex("\\b$MON\\s+(?:the\\s+)?(\\d{1,2})$ORD\\b$NOT_A_DAY$YEAR")
    // 19/12, 19-12-2026; not 2-3 hours, 50-60 people, 3/4 piece, rs 1-2 lakh, 24/7
    private val NUMERIC = Regex(
        "(?<![₹$\\d.,/:-])(?<!rs)(?<!rs\\.)(?<!rs )\\b(\\d{1,2})[/-](\\d{1,2})(?:[/-](\\d{2,4}))?\\b$NOT_A_DAY(?![/-]\\d)",
    )
    private val DAY_ONLY = Regex("\\b(?:on\\s+(?:the\\s+)?|the\\s+)(\\d{1,2})(?:st|nd|rd|th)\\b(?!\\s+(?:time|floor|set|song|half|anniversary|birthday))")
    private val TARIKH = Regex("\\b(\\d{1,2})\\s*(?:tarikh|tareekh|tareek|tarik|taarikh)\\b")

    private val WEEKDAYS = mapOf(
        "monday" to DayOfWeek.MONDAY, "somvar" to DayOfWeek.MONDAY, "somwar" to DayOfWeek.MONDAY,
        "tuesday" to DayOfWeek.TUESDAY, "mangalvar" to DayOfWeek.TUESDAY, "mangalwar" to DayOfWeek.TUESDAY,
        "wednesday" to DayOfWeek.WEDNESDAY, "budhvar" to DayOfWeek.WEDNESDAY, "budhwar" to DayOfWeek.WEDNESDAY,
        "thursday" to DayOfWeek.THURSDAY, "guruvar" to DayOfWeek.THURSDAY, "guruwar" to DayOfWeek.THURSDAY,
        "friday" to DayOfWeek.FRIDAY, "shukravar" to DayOfWeek.FRIDAY, "shukrawar" to DayOfWeek.FRIDAY,
        "saturday" to DayOfWeek.SATURDAY, "shanivar" to DayOfWeek.SATURDAY, "shaniwar" to DayOfWeek.SATURDAY,
        "sunday" to DayOfWeek.SUNDAY, "ravivar" to DayOfWeek.SUNDAY, "raviwar" to DayOfWeek.SUNDAY, "itwar" to DayOfWeek.SUNDAY,
    )
    private val WEEKDAY = Regex("\\b(?:(this|next|coming)\\s+)?(${WEEKDAYS.keys.joinToString("|")})\\b")

    /** Every date a message names, the one that can safely go on the calendar, and why not when there isn't one. */
    class Dates(val picked: LocalDate?, val all: List<LocalDate>, val issue: String?)

    private fun short(d: LocalDate) = d.format(DateTimeFormatter.ofPattern("EEE d MMM", Locale.ENGLISH))
    private fun dayName(d: DayOfWeek) = d.name.lowercase(Locale.ENGLISH).replaceFirstChar { it.titlecase(Locale.ENGLISH) }

    fun dates(t: String, today: LocalDate): Dates {
        val found = mutableListOf<Pair<Int, LocalDate>>() // where in the text, which date
        val taken = mutableListOf<IntRange>()
        fun take(r: Regex, read: (MatchResult) -> List<LocalDate?>) {
            for (m in r.findAll(t)) {
                if (taken.any { it.first <= m.range.last && m.range.first <= it.last }) continue
                val ds = read(m).filterNotNull()
                if (ds.isEmpty()) continue
                taken += m.range
                ds.forEach { found += m.range.first to it }
            }
        }
        take(ISO) { m -> listOf(make(m.int(1), m.int(2), m.int(3))) }
        take(DOTTED) { m -> listOf(resolve(m.int(1), m.int(2), m.groupValues[3], today)) }
        take(LIST_DM) { m ->
            val mo = month(m.groupValues[3])
            listOf(resolve(m.int(1), mo, m.groupValues[4], today), resolve(m.int(2), mo, m.groupValues[4], today))
        }
        take(LIST_MD) { m ->
            val mo = month(m.groupValues[1])
            listOf(resolve(m.int(2), mo, m.groupValues[4], today), resolve(m.int(3), mo, m.groupValues[4], today))
        }
        take(DAY_MONTH) { m -> listOf(resolve(m.int(1), month(m.groupValues[2]), m.groupValues[3], today)) }
        take(MONTH_DAY) { m -> listOf(resolve(m.int(2), month(m.groupValues[1]), m.groupValues[3], today)) }
        take(NUMERIC) { m ->
            if (m.value == "24/7") emptyList()
            // India, the Gulf and South-East Asia write day/month; 12/19 can only be month/day
            else listOf(resolve(m.int(1), m.int(2), m.groupValues[3], today) ?: resolve(m.int(2), m.int(1), m.groupValues[3], today))
        }
        take(TARIKH) { m -> listOf(dayOfMonth(m.int(1), today)) }
        take(DAY_ONLY) { m -> listOf(dayOfMonth(m.int(1), today)) }

        val weekdays = WEEKDAY.findAll(t).map { WEEKDAYS.getValue(it.groupValues[2]) }.distinct().toList()
        val all = found.sortedBy { it.first }.map { it.second }.distinct()
        if (all.isEmpty()) {
            // only relative words: "this saturday", "kal", "tonight"
            val rel = weekdays.map { today.with(TemporalAdjusters.next(it)) }.ifEmpty {
                listOfNotNull(when {
                    Regex("\\b(day after tomorrow|parso|parson)\\b").containsMatchIn(t) -> today.plusDays(2)
                    Regex("\\b(tomorrow|kal)\\b").containsMatchIn(t) -> today.plusDays(1)
                    Regex("\\b(today|tonight|aaj)\\b").containsMatchIn(t) -> today
                    else -> null
                })
            }
            return if (rel.size > 1) Dates(null, rel, "They mentioned ${rel.size} days: ${rel.joinToString(" or ") { short(it) }}.")
            else Dates(rel.firstOrNull(), rel, null)
        }
        if (all.size > 1) return Dates(null, all, "They mentioned ${all.size} dates: ${all.joinToString(" or ") { short(it) }}.")
        val d = all.first()
        if (weekdays.isNotEmpty() && d.dayOfWeek !in weekdays) {
            return Dates(null, all, "They said ${weekdays.joinToString(" or ") { dayName(it) }}, but " +
                "${d.format(DateTimeFormatter.ofPattern("d MMM", Locale.ENGLISH))} is a ${dayName(d.dayOfWeek)}.")
        }
        if (d.isBefore(today)) return Dates(null, all, "${short(d)} ${d.year} has already passed.")
        if (d.isAfter(today.plusYears(2))) return Dates(null, all, "${short(d)} ${d.year} is more than two years away.")
        return Dates(d, all, null)
    }

    /** The one date to use, or null when there's none or it's unclear (see [dates] for why). */
    fun findDate(t: String, today: LocalDate): LocalDate? = dates(t, today).picked

    /** Why a message's date can't go on the calendar as-is, in plain words; null when it's clear or absent. */
    fun dateIssue(raw: String, today: LocalDate = LocalDate.now()): String? = dates(normalise(raw), today).issue

    private fun dayOfMonth(day: Int, today: LocalDate): LocalDate? {
        val thisMonth = make(today.year, today.monthValue, day)
        if (thisMonth != null && !thisMonth.isBefore(today)) return thisMonth
        val next = today.plusMonths(1)
        return make(next.year, next.monthValue, day)
    }

    private fun MatchResult.int(i: Int) = groupValues[i].toInt()
    private fun month(s: String) = MONTHS.getValue(s.take(3))
    private fun make(y: Int, m: Int, d: Int): LocalDate? = runCatching { LocalDate.of(y, m, d) }.getOrNull()

    private fun resolve(day: Int, month: Int, year: String, today: LocalDate): LocalDate? {
        val y = year.toIntOrNull()?.let { if (it < 100) 2000 + it else it }
        if (y != null) return make(y, month, day)
        val d = make(today.year, month, day) ?: return null
        return if (d.isBefore(today)) make(today.year + 1, month, day) else d
    }

    // ---------- times ----------

    private val AMPM = Regex("\\b(\\d{1,2})(?:[:.](\\d{2}))?\\s*(am|pm)\\b")
    private const val NOT_A_TIME = "(?!\\s*(?:hours?|hrs?|ghante|ghanta|minutes?|mins?|piece|people|log|guests|pax))"
    private val EVENING = Regex("\\b(?:evening|shaam|night|raat)\\s*(?:at\\s*|ko\\s*|ke\\s*)?(\\d{1,2})(?:[:.](\\d{2}))?\\b$NOT_A_TIME")
    private val MORNING = Regex("\\b(?:morning|subah)\\s*(?:at\\s*|ko\\s*|ke\\s*)?(\\d{1,2})(?:[:.](\\d{2}))?\\b$NOT_A_TIME")
    private val OCLOCK = Regex("\\b(\\d{1,2})(?:[:.](\\d{2}))?\\s*(?:o'?\\s?clock|baje)\\b")
    private val CLOCK = Regex("(?<![\\d./-])\\b(\\d{1,2})[:.](\\d{2})\\b(?![./-]\\d)")
    // "7-11pm": the start takes the end's am/pm, unless it runs across noon or midnight ("11-2am")
    private val RANGE = Regex("\\b(\\d{1,2})(?:[:.](\\d{2}))?\\s*(?:-|to|till|until)\\s*(\\d{1,2})(?:[:.]\\d{2})?\\s*(am|pm)\\b")
    private val AT_HOUR = Regex("\\bat\\s+(\\d{1,2})\\b(?!\\s*(?:st|nd|rd|th|people|guests|pax|hours?|hrs?|piece|members|log)|[/.-]\\d)")

    fun findTime(t: String): LocalTime? {
        RANGE.find(t)?.let { m ->
            val a = m.int(1); val b = m.int(3); val ap = m.groupValues[4]
            if (a in 1..12 && b in 1..12) return hm(a, m.min(2), if (a <= b || a == 12) ap else if (ap == "am") "pm" else "am")
        }
        AMPM.find(t)?.let { m -> return hm(m.int(1), m.min(2), m.groupValues[3]) }
        EVENING.find(t)?.let { m -> return hm(m.int(1), m.min(2), "pm") }
        MORNING.find(t)?.let { m -> return hm(m.int(1), m.min(2), "am") }
        OCLOCK.find(t)?.let { m -> return hm(m.int(1), m.min(2), guess(m.int(1), t)) }
        CLOCK.find(t)?.let { m -> val h = m.int(1); return hm(h, m.min(2), if (h >= 13) "" else guess(h, t)) }
        AT_HOUR.find(t)?.let { m -> return hm(m.int(1), 0, guess(m.int(1), t)) }
        if (Regex("\\bnoon\\b").containsMatchIn(t)) return LocalTime.NOON
        if (Regex("\\bmidnight\\b").containsMatchIn(t)) return LocalTime.MIDNIGHT
        return null
    }

    private fun MatchResult.min(i: Int) = groupValues[i].toIntOrNull() ?: 0

    // gigs are evening by default: "at 7" means 7 pm unless they said morning
    private fun guess(h: Int, t: String) =
        if (Regex("\\b(morning|subah)\\b").containsMatchIn(t)) "am" else if (h in 1..11) "pm" else ""

    private fun hm(h: Int, m: Int, ap: String): LocalTime? {
        var hh = h
        if (ap == "pm" && h in 1..11) hh += 12
        if (ap == "am" && h == 12) hh = 0
        return runCatching { LocalTime.of(hh, m) }.getOrNull()
    }

    fun fmt(t: LocalTime) = String.format(Locale.ENGLISH, "%02d:%02d", t.hour, t.minute)

    // ---------- crowd, duration, line-up ----------

    private val CROWD_AFTER = Regex("\\b(\\d{2,5}(?:\\s*-\\s*\\d{2,5})?)\\s*\\+?\\s*(?:people|persons|guests|pax|attendees|log|crowd|heads|audience|members)\\b")
    private val CROWD_BEFORE = Regex(
        "\\b(?:crowd|audience|guests?|attendees|footfall|people|pax)\\s*(?:(?:of|around|about|approx\\w*|is|are|will be|would be|count|:|-)\\s*)*(?:around|about|approx\\w*|~)?\\s*(\\d{2,5})\\b",
    )

    fun findAttendees(t: String): String? =
        (CROWD_AFTER.find(t) ?: CROWD_BEFORE.find(t))?.groupValues?.get(1)?.replace(" ", "")

    private val DURATION = Regex("\\b(\\d+(?:\\.\\d+)?|half an?|an?)\\s*(and a half\\s*)?(hours?|hrs?|ghante|ghanta|minutes?|mins?)\\b")

    fun findDuration(t: String): String? {
        val m = DURATION.find(t) ?: return null
        val q = m.groupValues[1]
        var n = when {
            q.startsWith("half") -> 0.5
            q == "a" || q == "an" -> 1.0
            else -> q.toDoubleOrNull() ?: return null
        }
        if (m.groupValues[2].isNotEmpty()) n += 0.5
        if (m.groupValues[3].startsWith("min")) return "${n.toInt()} min"
        val whole = n == Math.floor(n)
        val num = if (whole) n.toInt().toString() else n.toString()
        return if (whole && n.toInt() == 1) "1 hour" else "$num hours"
    }

    fun findLineup(t: String): String? = when {
        Regex("\\b(4|four)[\\s-]*piece|\\bfull[\\s-]*band").containsMatchIn(t) -> LINEUPS[3]
        Regex("\\b(3|three)[\\s-]*piece|\\btrio\\b").containsMatchIn(t) -> LINEUPS[2]
        Regex("\\b(2|two)[\\s-]*piece|\\bduo\\b").containsMatchIn(t) -> LINEUPS[1]
        Regex("\\bsolo\\b|\\b(1|one)[\\s-]*piece|\\bacoustic (set|performance)").containsMatchIn(t) -> LINEUPS[0]
        else -> null
    }

    // ---------- occasion, genre ----------

    private val EVENTS = listOf(
        Regex("\\b(wedding|sangeet|mehendi|mehndi|haldi|reception|shaadi|engagement|cocktail)\\b") to "Wedding / sangeet",
        Regex("\\b(corporate|office|company|annual day|offsite)\\b") to "Corporate party",
        Regex("\\bflea\\b") to "Flea festival",
        Regex("\\b(college|university|fest)\\b") to "College festival",
        Regex("\\b(cafe|café|lounge|bar|pub|brewery|restaurant)\\b") to "Lounge / venue gig",
        Regex("\\b(birthday|anniversary|house party|private|farewell|get together|get-together)\\b") to "Private event",
        Regex("\\b(collab|collaboration|studio|recording)\\b") to "Collab / studio",
    )

    fun eventType(t: String): String? = EVENTS.firstOrNull { it.first.containsMatchIn(t) }?.second

    private val GENRES = Regex(
        "\\b(bollywood|sufi|classic rock|rock|indie|jazz|pop|retro|punjabi|ghazal|blues|unplugged|english|hindi|edm|folk)\\b",
    )

    fun findGenre(t: String): String? {
        val found = GENRES.findAll(t).map { it.value }.distinct().toList()
        if (found.isEmpty()) return null
        return found.joinToString(", ") { g -> g.split(" ").joinToString(" ") { w -> w.replaceFirstChar { it.titlecase(Locale.ENGLISH) } } }
    }

    // ---------- budget they mention ----------

    private val CUR_WORDS = listOf(
        Regex("^(₹|rs\\.?|inr|rupees?)$") to "INR", Regex("^(aed|dhs?|dirhams?)$") to "AED",
        Regex("^(sgd|s\\$)$") to "SGD", Regex("^(usd|us\\$|\\$|dollars?)$") to "USD", Regex("^(myr|rm|ringgit)$") to "MYR",
        Regex("^(thb|baht|฿)$") to "THB", Regex("^(eur|€|euros?)$") to "EUR", Regex("^(gbp|£|pounds?)$") to "GBP",
    )
    private const val CUR = "(₹|rs\\.?|inr|rupees|aed|dhs?|dirhams?|sgd|s\\$|usd|us\\$|\\$|dollars|myr|rm|ringgit|thb|baht|฿|eur|€|euros|gbp|£)"
    private const val NUM = "(\\d+(?:,\\d+)*(?:\\.\\d+)?)"
    private const val UNIT = "(?:\\s*(k|thousand|lakhs?|lacs?|l|cr|crores?)\\b)?"
    private val AMOUNT = Regex("$NUM$UNIT(?:\\s*(?:-|to)\\s*$NUM$UNIT)?")
    private val CUR_THEN_AMOUNT = Regex("(?<![a-z])$CUR\\s*$NUM$UNIT(?:\\s*(?:-|to)\\s*$NUM$UNIT)?")
    private val AMOUNT_THEN_CUR = Regex("\\b$NUM$UNIT(?:\\s*(?:-|to)\\s*$NUM$UNIT)?\\s*$CUR(?![a-z])")
    // words that introduce the client's own number; "fee" / "charges" are them asking for Hritik's
    private val BUDGET_WORD = Regex("\\b(budget|budjet|can pay|could pay|paying|we pay|will pay|offer|offering)\\b")

    private fun scale(n: String, unit: String?): Long? {
        val v = n.replace(",", "").toDoubleOrNull() ?: return null
        val m = when (unit?.lowercase(Locale.ENGLISH)) {
            "k", "thousand" -> 1_000.0
            "lakh", "lakhs", "lac", "lacs", "l" -> 100_000.0
            "cr", "crore", "crores" -> 10_000_000.0
            else -> 1.0
        }
        return Math.round(v * m)
    }

    private fun budgetText(cur: String, a: Long, b: Long?) =
        Money.fmt(a, cur) + (b?.let { "–" + if (cur == "INR") Money.indian(it) else String.format(Locale.ENGLISH, "%,d", it) } ?: "")

    private fun curOf(s: String) = CUR_WORDS.firstOrNull { it.first.matches(s.trim()) }?.second ?: "INR"

    /** "budget is 40-50k" -> "₹40,000–50,000", "AED 5000" -> "AED 5,000". Null when no budget is named. */
    fun findBudget(t: String): String? {
        fun range(n1: String, u1: String, n2: String, u2: String): Pair<Long, Long?>? {
            // "40-50k": the unit on the second number covers the first
            val a = scale(n1, u1.ifBlank { u2 }) ?: return null
            val b = if (n2.isBlank()) null else scale(n2, u2) ?: return null
            if (a < 500 || (b != null && b < a)) return null
            return a to b
        }
        CUR_THEN_AMOUNT.find(t)?.let { m ->
            val g = m.groupValues
            range(g[2], g[3], g[4], g[5])?.let { (a, b) -> return budgetText(curOf(g[1]), a, b) }
        }
        AMOUNT_THEN_CUR.find(t)?.let { m ->
            val g = m.groupValues
            range(g[1], g[2], g[3], g[4])?.let { (a, b) -> return budgetText(curOf(g[5]), a, b) }
        }
        for (w in BUDGET_WORD.findAll(t)) {
            val window = t.substring(w.range.last + 1, minOf(t.length, w.range.last + 45))
            for (m in AMOUNT.findAll(window)) {
                // a day of the month, not money: "budget for 20 dec is 60k"
                val after = window.substring(m.range.last + 1)
                if (Regex("^\\s*(?:st|nd|rd|th)?\\s*(?:of\\s+)?$MON").containsMatchIn(after)) continue
                // a count or a time, not money: "budget for 800 guests", "8pm"
                if (Regex("^\\s*(?:people|persons|guests|pax|log|hours?|hrs?|mins?|minutes?|am|pm|baje|piece|songs?|[:./]\\d)").containsMatchIn(after)) continue
                val g = m.groupValues
                range(g[1], g[2], g[3], g[4])?.let { (a, b) -> return budgetText("INR", a, b) }
            }
        }
        return null
    }

    // ---------- place, name ----------

    private val CITIES = listOf(
        "navi mumbai", "mumbai", "bombay", "pune", "thane", "nashik", "nagpur", "goa", "bangalore", "bengaluru",
        "delhi", "gurgaon", "gurugram", "noida", "hyderabad", "chennai", "kolkata", "ahmedabad", "jaipur",
        "udaipur", "indore", "lonavala", "mahabaleshwar", "aurangabad", "kolhapur", "chandigarh", "lucknow",
        "surat", "vadodara", "alibaug", "karjat", "panchgani",
    )

    fun findCity(t: String): String? = CITIES.firstOrNull { Regex("\\b$it\\b").containsMatchIn(t) }
        ?.split(" ")?.joinToString(" ") { w -> w.replaceFirstChar { it.titlecase(Locale.ENGLISH) } }

    private val VENUE_SAID = Regex(
        "(?i)\\b(?:venue|location|place)\\s*(?:is|will be|would be|:|-)?\\s*(?:at\\s+)?(?:the\\s+)?" +
            "([^,.;\\n]{3,60}?)(?=\\s*(?:$|[,.;\\n]|\\bfor\\b|\\bon\\b|\\baround\\b|\\bfrom\\b|\\bwith\\b|\\band\\b|\\bit'?s\\b|\\bat\\s+\\d))",
    )
    // "at JW Marriott", "at The Bombay Canteen": capitalised words after "at"
    private val VENUE_AT = Regex("\\b[Aa]t\\s+(?:the\\s+|The\\s+)?([A-Z][\\w&'’-]*(?:\\s+(?:[A-Z][\\w&'’-]*|&|of|de))*)")
    private val NOT_VENUE = Regex(
        "(?i)^(night|evening|morning|noon|midnight|around|about|least|home|the moment|" +
            "monday|tuesday|wednesday|thursday|friday|saturday|sunday|jan\\w*|feb\\w*|mar\\w*|apr\\w*|may|jun\\w*|" +
            "jul\\w*|aug\\w*|sep\\w*|oct\\w*|nov\\w*|dec\\w*)$",
    )

    fun findVenue(raw: String): String? {
        VENUE_SAID.find(raw)?.groupValues?.get(1)?.trim()?.takeIf { it.isNotBlank() && !NOT_VENUE.matches(it) }?.let { return it }
        return VENUE_AT.findAll(raw).map { it.groupValues[1].trim() }
            .firstOrNull { it.length >= 3 && !NOT_VENUE.matches(it) && findCity(it.lowercase(Locale.ENGLISH)) != it }
    }

    private val NAME = Regex("(?i:my name is|this is|i am|i'm|name is|mera naam|naam hai)\\s+([A-Z][a-z]+(?:\\s+[A-Z][a-z]+)?)")
    private val NOT_NAME = setOf("Calling", "Looking", "From", "Here", "Interested", "Planning", "Hritik", "Regarding", "Just")

    fun findName(raw: String): String? = NAME.findAll(raw).map { it.groupValues[1] }
        .firstOrNull { it.split(" ").first() !in NOT_NAME }
}
