package com.classvibe.app.data

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * 📅 Semester (academic) calendar import – pure logic, no Android.
 *
 * Works on calendars laid out as a table: one row per date, a Description column and
 * (optionally) one column per audience ("For UG Students", "For Faculty"…).
 *  1. [CalendarTable] turns positioned words (PDF/photo OCR) or a cell grid (Excel/CSV) into rows.
 *  2. [CalendarClassifier] decides what each day is for the chosen audience.
 *  3. [CalendarPlan] turns the days into holidays, exam periods, semester dates, day swaps and
 *     "no classes from … to …" windows that the rest of the app understands.
 */

/** A word with its box, from OCR or a PDF. y grows downwards. */
data class PosWord(val text: String, val x: Float, val y: Float, val w: Float, val h: Float, val page: Int = 0) {
    val right get() = x + w
    val midY get() = y + h / 2
}

data class CalRow(val date: LocalDate, val cells: List<String>)
data class CalTable(val headers: List<String>, val rows: List<CalRow>) {
    /** Index of the main "Description" column (or the first text column after Date/Day). */
    val descriptionIndex: Int
        get() = headers.indexOfFirst { it.lowercase().let { h -> "description" in h || "event" in h || "particular" in h || "activity" in h } }
            .takeIf { it >= 0 } ?: headers.indices.firstOrNull { i -> !isDateOrDayHeader(headers[i]) } ?: 0

    /** Columns aimed at a group of people (students, scholars, faculty…). */
    val audienceIndexes: List<Int>
        get() = headers.indices.filter { i ->
            i != descriptionIndex && !isDateOrDayHeader(headers[i]) && headers[i].isNotBlank()
        }

    /** Best default audience for a student: the UG students column, else any "student" column. */
    fun defaultStudentAudience(): Int? {
        val a = audienceIndexes
        return a.firstOrNull { headers[it].lowercase().let { h -> "ug" in h && "student" in h && "final" !in h } }
            ?: a.firstOrNull { "student" in headers[it].lowercase() }
    }

    companion object {
        fun isDateOrDayHeader(h: String): Boolean {
            val l = h.lowercase().trim()
            return l == "date" || l == "day" || l == "dates" || l == "days" || l.startsWith("date ") || l == "s.no" || l == "sno" || l == "s. no"
        }
    }
}

object CalendarTable {

    private val MONTHS = mapOf(
        "jan" to 1, "feb" to 2, "mar" to 3, "apr" to 4, "may" to 5, "jun" to 6,
        "jul" to 7, "aug" to 8, "sep" to 9, "sept" to 9, "oct" to 10, "nov" to 11, "dec" to 12
    )
    private val NUMERIC = Regex("""^(\d{1,2})[-/.](\d{1,2})[-/.](\d{2}|\d{4})$""")
    private val NAMED = Regex("""^(\d{1,2})[-/. ]?([A-Za-z]{3,9})[-/., ]*(\d{2}|\d{4})$""")
    private val ISO = Regex("""^(\d{4})-(\d{1,2})-(\d{1,2})$""")

    /** "27-07-2026", "27/7/26", "27-Jul-2026", "27 July 2026", "2026-07-27" → date (day first, Indian style). */
    fun parseDate(raw: String): LocalDate? {
        val s = raw.trim().trimEnd(',', ';', '.').replace(Regex("""\s+"""), " ")
        fun year(y: String) = if (y.length == 2) 2000 + y.toInt() else y.toInt()
        return try {
            ISO.matchEntire(s)?.let { m -> return LocalDate.of(m.groupValues[1].toInt(), m.groupValues[2].toInt(), m.groupValues[3].toInt()) }
            NUMERIC.matchEntire(s)?.let { m ->
                return LocalDate.of(year(m.groupValues[3]), m.groupValues[2].toInt(), m.groupValues[1].toInt())
            }
            NAMED.matchEntire(s)?.let { m ->
                val mon = MONTHS[m.groupValues[2].lowercase().take(4)] ?: MONTHS[m.groupValues[2].lowercase().take(3)] ?: return null
                return LocalDate.of(year(m.groupValues[3]), mon, m.groupValues[1].toInt())
            }
            null
        } catch (e: Exception) {
            null
        }
    }

    private val LOOSE = Regex("""(\d{1,2})\s*[-/.,_]\s*(\d{1,2})\s*[-/.,_]\s*(\d{4}|\d{2})(?!\d)""")

    /**
     * Date from OCR text that may be glued to table lines or the day name:
     * "03-12-2026|", "|O3-12-2026", "03-12-2026Thurs", "03 - 12 - 2026", "O3-l2-2O26".
     */
    fun looseDate(raw: String): LocalDate? {
        parseDate(raw)?.let { return it }
        // Fix the usual OCR digit look-alikes, but only next to digits/separators.
        val fixed = StringBuilder()
        val t = raw.replace(Regex("""[|!\[\]{}()"'`]"""), " ")
        for (i in t.indices) {
            val c = t[i]
            val near = (i > 0 && (t[i - 1].isDigit() || t[i - 1] in "-/.")) || (i + 1 < t.length && (t[i + 1].isDigit() || t[i + 1] in "-/."))
            fixed.append(
                if (near) when (c) { 'O', 'o', 'Q', 'D' -> '0'; 'l', 'I', 'i', 'L' -> '1'; 'S', 's' -> '5'; 'B' -> '8'; 'Z', 'z' -> '2'; else -> c } else c
            )
        }
        val m = LOOSE.find(fixed) ?: return null
        val y = m.groupValues[3].let { if (it.length == 2) 2000 + it.toInt() else it.toInt() }
        return try {
            LocalDate.of(y, m.groupValues[2].toInt(), m.groupValues[1].toInt())
        } catch (e: Exception) {
            null
        }
    }

    /** "Mon", "Tues", "Wednes", "THURSDAY", "Satur" → 1..7 (null if it isn't a day name). */
    fun weekdayOf(raw: String): Int? {
        val w = Regex("""(mon|tue|wed|thu|fri|sat|sun)""", RegexOption.IGNORE_CASE).find(raw)?.value?.lowercase() ?: return null
        return listOf("mon", "tue", "wed", "thu", "fri", "sat", "sun").indexOf(w) + 1
    }

    /** Excel stores dates as days since 30-Dec-1899. */
    fun excelSerial(v: String): LocalDate? {
        val d = v.toDoubleOrNull() ?: return null
        if (d < 20000 || d > 80000) return null
        return LocalDate.of(1899, 12, 30).plusDays(d.toLong())
    }

    // ------------------------------------------------------------------ grid (Excel / CSV)

    fun fromGrid(grid: List<List<String>>): CalTable? {
        val headerRow = grid.indexOfFirst { row -> row.any { it.trim().lowercase() == "date" || it.trim().lowercase() == "dates" } }
        val headers: List<String>
        val start: Int
        val dateCol: Int
        if (headerRow >= 0) {
            headers = grid[headerRow].map { it.replace('\n', ' ').trim() }
            dateCol = headers.indexOfFirst { it.lowercase().startsWith("date") }
            start = headerRow + 1
        } else {
            // No header: first column that looks like dates.
            dateCol = (0 until (grid.maxOfOrNull { it.size } ?: 0)).firstOrNull { c ->
                grid.count { r -> r.getOrNull(c)?.let { parseDate(it) ?: excelSerial(it) } != null } >= 3
            } ?: return null
            val width = grid.maxOf { it.size }
            headers = List(width) { i -> when (i) { dateCol -> "Date"; dateCol + 1 -> "Day"; dateCol + 2 -> "Description"; else -> "Column ${i + 1}" } }
            start = 0
        }
        val rows = mutableListOf<CalRow>()
        var current: MutableList<String>? = null
        var currentDate: LocalDate? = null
        for (r in start until grid.size) {
            val row = grid[r]
            val cell = row.getOrNull(dateCol)?.trim().orEmpty()
            val date = excelSerial(cell) ?: looseDate(cell)
            if (date != null) {
                if (currentDate != null && current != null) rows += CalRow(currentDate, current)
                currentDate = date
                current = MutableList(headers.size) { i -> row.getOrNull(i)?.replace('\n', ' ')?.trim().orEmpty() }
                current[dateCol] = cell
            } else if (current != null && row.any { it.isNotBlank() } && row.none { it.trim().lowercase() == "date" }) {
                // Continuation line of the previous date (merged cells / wrapped text).
                row.forEachIndexed { i, v -> if (i < current!!.size && v.isNotBlank()) current!![i] = (current!![i] + " " + v.trim()).trim() }
            }
        }
        if (currentDate != null && current != null) rows += CalRow(currentDate, current)
        return if (rows.isEmpty()) null else CalTable(headers, rows)
    }

    // ------------------------------------------------------------------ positioned words (PDF / photo)

    private data class Line(val page: Int, val y: Float, val words: List<PosWord>)

    private fun lines(words: List<PosWord>): List<Line> {
        val out = mutableListOf<Line>()
        words.groupBy { it.page }.toSortedMap().forEach { (page, ws) ->
            val sorted = ws.sortedBy { it.midY }
            var bucket = mutableListOf<PosWord>()
            var y = Float.NaN
            var sumY = 0.0 // running total → the line's average height in O(1) per word
            for (w in sorted) {
                if (bucket.isEmpty() || kotlin.math.abs(w.midY - y) <= w.h * 0.45f) {
                    bucket += w
                    sumY += w.midY
                    y = (sumY / bucket.size).toFloat()
                } else {
                    out += Line(page, y, bucket.sortedBy { it.x }); bucket = mutableListOf(w); y = w.midY; sumY = w.midY.toDouble()
                }
            }
            if (bucket.isNotEmpty()) out += Line(page, y, bucket.sortedBy { it.x })
        }
        return out
    }

    /** Splits a line into phrases where the gap between words is wider than a normal space. */
    private fun phrases(line: Line): List<List<PosWord>> {
        val out = mutableListOf<MutableList<PosWord>>()
        for (w in line.words) {
            val last = out.lastOrNull()?.lastOrNull()
            if (last == null || w.x - last.right > w.h * 0.9f) out += mutableListOf(w) else out.last() += w
        }
        return out
    }

    private fun isHeaderLine(l: Line): Boolean {
        val t = l.words.map { it.text.lowercase().trim(':', '.') }
        return "date" in t && ("day" in t || "description" in t || "event" in t || "events" in t || "particulars" in t ||
            "subject" in t || "course" in t || "session" in t || "time" in t || "code" in t || "paper" in t || "exam" in t)
    }

    fun fromWords(words: List<PosWord>): CalTable? {
        if (words.isEmpty()) return null
        val all = lines(words)
        val headerLines = all.filter(::isHeaderLine)
        val header = headerLines.firstOrNull() ?: return null
        val headerPhrases = phrases(header)
        val headers = headerPhrases.map { p -> p.joinToString(" ") { it.text } }
        val dataLines = all.filter { l -> headerLines.none { it === l } }

        // Column edges per page: every page repeats the header, but the table can sit a few points
        // left/right (and photos differ completely), so each page uses its own header + its own text.
        fun layoutFor(hl: Line, lines: List<Line>): List<Float> {
            val ph = phrases(hl).let { if (it.size == headerPhrases.size) it else headerPhrases }
            val hStarts = ph.map { it.first().x }
            val hEnds = ph.map { it.last().right }
            val h = hl.words.map { it.h }.average().toFloat()
            val starts = lines.flatMap { l -> phrases(l).map { it.first().x } }.sorted()
            val clusters = mutableListOf<MutableList<Float>>()
            for (x in starts) {
                if (clusters.isEmpty() || x - clusters.last().last() > h * 0.8f) clusters += mutableListOf(x) else clusters.last() += x
            }
            val minHits = if (lines.size >= 12) 3 else 2
            val strong = clusters.filter { it.size >= minHits }.map { it.first() }
            return hStarts.mapIndexed { i, hs ->
                val prevEnd = if (i == 0) Float.NEGATIVE_INFINITY else hEnds[i - 1]
                strong.filter { it > prevEnd - h * 0.2f && it <= hs + h * 0.5f }.minOrNull() ?: hs
            }
        }
        val pageHeader = headerLines.groupBy { it.page }.mapValues { (_, ls) -> ls.minBy { it.y } }
        val layouts = dataLines.groupBy { it.page }.mapValues { (page, ls) ->
            val hl = pageHeader[page] ?: header
            // Don't mix positions from pages with a different header layout.
            layoutFor(hl, ls.filter { it.y > hl.y || hl.page != page })
        }
        val h = header.words.map { it.h }.average().toFloat()
        fun columnOf(w: PosWord): Int {
            val colLeft = layouts[w.page] ?: layoutFor(header, dataLines)
            var col = 0
            for (i in colLeft.indices) if (w.x + h * 0.3f >= colLeft[i]) col = i
            return col
        }

        val dateCol = headers.indexOfFirst { it.lowercase().startsWith("date") }.coerceAtLeast(0)
        val dayCol = headers.indexOfFirst { it.lowercase().trim() == "day" || it.lowercase().trim() == "days" }
        val rows = mutableListOf<CalRow>()
        var current: MutableList<StringBuilder>? = null
        var currentDate: LocalDate? = null
        for (l in dataLines) {
            val ph = pageHeader[l.page]
            if (ph != null && l.y < ph.y) continue // title block / repeated header area above the table
            val cells = List(headers.size) { StringBuilder() }
            l.words.forEach { w ->
                val c = columnOf(w)
                if (cells[c].isNotEmpty()) cells[c].append(' ')
                cells[c].append(w.text)
            }
            val firstWord = l.words.first()
            val firstCol = columnOf(firstWord)
            // A new row starts with something in the Date column (or a date glued to the day name).
            val dateText = (cells[dateCol].toString() + " " + (if (dayCol >= 0) cells[dayCol].toString() else "")).trim()
            val dayText = if (dayCol >= 0) cells[dayCol].toString() else dateText
            val parsed = if (firstCol <= maxOf(dateCol, dayCol)) looseDate(dateText) ?: looseDate(firstWord.text) else null
            val digits = cells[dateCol].count { it.isDigit() }
            // Date lost completely but the Day column says "Tue" right after a Monday row → still a new row.
            val dayOnly = dayCol >= 0 && firstCol <= dayCol && currentDate != null && firstWord.text.none { it.isDigit() } &&
                weekdayOf(firstWord.text) == currentDate!!.plusDays(1).dayOfWeek.value && firstWord.text.length <= 10
            val startsRow = firstCol <= dateCol && (parsed != null || digits >= 4) ||
                (parsed != null && firstCol <= maxOf(dateCol, dayCol)) || dayOnly
            if (startsRow) {
                val expected = currentDate?.plusDays(1)
                val wd = weekdayOf(dayText)
                val date = when {
                    parsed == null -> expected                      // unreadable date → calendars go day by day
                    expected == null -> parsed
                    parsed == expected -> parsed
                    // OCR misread (e.g. 08 ↔ 03): trust the day name + continuity
                    wd != null && wd == expected.dayOfWeek.value && parsed.dayOfWeek.value != wd -> expected
                    parsed.isAfter(currentDate) || parsed.year != currentDate!!.year -> parsed
                    wd != null && wd == expected.dayOfWeek.value -> expected
                    else -> parsed
                }
                if (date != null) {
                    if (currentDate != null && current != null) rows += CalRow(currentDate, current.map { it.toString().trim() })
                    currentDate = date
                    current = cells.map { StringBuilder(it) }.toMutableList()
                    current[dateCol].clear(); current[dateCol].append(date.format(DateTimeFormatter.ofPattern("dd-MM-yyyy")))
                    continue
                }
            }
            if (current != null) {
                cells.forEachIndexed { i, sb -> if (sb.isNotEmpty()) { if (current!![i].isNotEmpty()) current!![i].append(' '); current!![i].append(sb) } }
            }
        }
        if (currentDate != null && current != null) rows += CalRow(currentDate, current.map { it.toString().trim() })
        // Same date twice (OCR noise): keep the one with more text.
        val unique = rows.groupBy { it.date }.map { (_, rs) -> rs.maxBy { r -> r.cells.sumOf { it.length } } }
        return if (unique.isEmpty()) null else CalTable(headers, unique.sortedBy { it.date })
    }
}

// ====================================================================== classification

enum class CalKind(val emoji: String, val label: String, val classes: Boolean) {
    CLASS("📚", "Class day", true),
    HOLIDAY("🏖️", "Holiday", false),
    WEEKEND("😴", "Weekend", false),
    EXAM_MID("📝", "Mid-term exams", false),
    EXAM_END("🎓", "End-term exams", false),
    EXAM_LAB("🧪", "Lab / practical exams", false),
    EXAM_SUPPLY("🔁", "Supplementary exams", false),
    ORIENTATION("🎉", "Orientation", false),
    OFF("🌙", "No classes", false)
}

data class CalDay(
    val date: LocalDate,
    val kind: CalKind,
    /** Short name: "Diwali", "Mid-Term Exam", "Teaching day". */
    val title: String,
    /** Other things happening that day for this audience (events, deadlines). */
    val note: String = "",
    /** On a swapped working day, follow this weekday's timetable (1 = Mon … 7 = Sun). */
    val followDay: Int? = null,
    /** "No classes from 11:00 to 17:00" windows, minutes from midnight. */
    val noClassWindows: List<IntRange> = emptyList(),
    val semesterStart: Boolean = false,
    val semesterEnd: Boolean = false,
    /** 🟢 2 = sure, 🟡 1 = check, 🔴 0 = unknown. */
    val confidence: Int = 2
)

object CalendarClassifier {

    private val LIEU = Regex("""in\s+lieu\s+of[^;)\n]*""", RegexOption.IGNORE_CASE)
    private val LIEU_DATE = Regex("""in\s+lieu\s+of\s+(?:the\s+)?(?:holiday\s+)?(?:on\s+)?(\d{1,2}[/.-]\d{1,2}[/.-]\d{2,4})""", RegexOption.IGNORE_CASE)
    private val FOLLOW = Regex("""follow(?:s|ing)?\s+(monday|tuesday|wednesday|thursday|friday|saturday)""", RegexOption.IGNORE_CASE)
    private val NO_CLASS = Regex(
        """no\s+class(?:es)?\s+(?:from\s+)?(\d{1,2}(?:[:.]\d{2})?\s*(?:am|pm)?)\s*(?:to|-|–)\s*(\d{1,2}(?:[:.]\d{2})?\s*(?:am|pm)?)""",
        RegexOption.IGNORE_CASE
    )
    private val WILL_BE = Regex("""\d{1,2}[/.-]\d{1,2}[/.-]\d{2,4}\s+will\s+be\s+a?\s*working\s+day""", RegexOption.IGNORE_CASE)
    private fun strip(s: String): String = LIEU.replace(WILL_BE.replace(s.lowercase(), ""), "")
    private val HOLIDAY_NAME = Regex("""holiday\s*[:\-–]\s*([^;.\n]+)""", RegexOption.IGNORE_CASE)

    /** "11 AM" → 660, "5:00 PM" → 1020, "9.20" → 560 (bare hours 1–7 are read as PM). */
    fun parseTime(raw: String): Int? {
        val m = Regex("""(\d{1,2})(?:[:.](\d{2}))?\s*(am|pm)?""", RegexOption.IGNORE_CASE).find(raw.trim()) ?: return null
        var hr = m.groupValues[1].toInt()
        val min = m.groupValues[2].ifEmpty { "0" }.toInt()
        val ap = m.groupValues[3].lowercase()
        if (ap == "pm" && hr < 12) hr += 12
        if (ap == "am" && hr == 12) hr = 0
        if (ap.isEmpty() && hr in 1..7) hr += 12
        if (hr > 23 || min > 59) return null
        return hr * 60 + min
    }

    private fun isAdmin(s: String): Boolean {
        val l = s.lowercase()
        return listOf("registration", "fee", "answer sheet", "answersheet", "seating", "date sheet", "notification",
            "invigilation", "result", "feedback", "to check", "hall-wise", "release").any { it in l }
    }

    /** Is this (part of a) sentence about an exam actually being written that day? */
    private fun examKind(part: String): CalKind? {
        val l = part.lowercase()
        if (isAdmin(l)) return null
        if ("exam" !in l && "test" !in l && "examination" !in l) return null
        return when {
            "supplementary" in l || "make-up exam" in l && "end term" in l -> CalKind.EXAM_SUPPLY
            "make up" in l || "make-up" in l || "makeup" in l -> null // only for absentees → just a note
            "practical" in l || "lab exam" in l || "lab test" in l -> CalKind.EXAM_LAB
            "end term" in l || "end-term" in l || "endterm" in l || "end sem" in l || "semester exam" in l ||
                "end semester" in l || "final exam" in l || "university exam" in l -> CalKind.EXAM_END
            "mid" in l || "internal" in l || "sessional" in l || "cia" in l || "periodical" in l -> CalKind.EXAM_MID
            else -> null
        }
    }

    private fun parts(s: String): List<String> =
        s.split(';', '\n').map { it.trim().trim('.', ',').trim() }.filter { it.isNotBlank() }

    /**
     * @param description main Description column
     * @param audience the chosen audience column (e.g. "For UG Students"), may be blank
     */
    fun classify(date: LocalDate, description: String, audience: String): CalDay {
        val desc = description.replace(Regex("""\s+"""), " ").trim()
        val aud = audience.replace(Regex("""\s+"""), " ").trim()
        val both = listOf(desc, aud).filter { it.isNotBlank() }.joinToString("; ")
        val lower = both.lowercase()
        val audLower = aud.lowercase()
        val descLower = desc.lowercase()

        val windows = NO_CLASS.findAll(both).mapNotNull { m ->
            val a = parseTime(m.groupValues[1]); val b = parseTime(m.groupValues[2])
            if (a != null && b != null && b > a) a until b else null
        }.toList()
        val semStart = "first teaching day" in lower || "classes commence" in lower || "commencement of class" in lower ||
            "instruction begins" in lower || "commencement of instruction" in lower
        val semEnd = "last working day" in lower || "last teaching day" in lower || "last instruction day" in lower ||
            "last day of instruction" in lower || "end of instruction" in lower

        // Notes = the audience column (or description) minus the bits we turned into the kind.
        fun note(vararg drop: String): String = parts(if (aud.isNotBlank()) aud else desc)
            .filter { p -> drop.none { d -> p.lowercase().startsWith(d) } }
            .joinToString(" • ")
            .take(240)

        // 1) Exams actually being written (audience column first – it's more specific).
        val exam = parts(aud).firstNotNullOfOrNull(::examKind) ?: parts(desc).firstNotNullOfOrNull(::examKind)
        if (exam != null) {
            val title = when (exam) {
                CalKind.EXAM_MID -> "Mid-term exam"
                CalKind.EXAM_END -> "End-term exam"
                CalKind.EXAM_LAB -> "Practical / lab exam"
                else -> "Supplementary exam"
            }
            return CalDay(date, exam, title, note(), semesterEnd = semEnd)
        }

        // 2) Holidays (but not "working day in lieu of the holiday on …" / "… will be a working day in lieu of this").
        val hol = Regex("""\bholidays?\b|\bvacations?\b""")
        val audS = strip(aud)
        val descS = strip(desc)
        val audHoliday = aud.isNotBlank() && hol.containsMatchIn(audS)
        val audWorking = aud.isNotBlank() && Regex("""teaching day|working day|buffer class|\bclasses\b""").containsMatchIn(audS) && "weekend" !in audS
        val descHoliday = hol.containsMatchIn(descS) && !Regex("""^\s*(teaching|working|buffer)""").containsMatchIn(descS)
        if (audHoliday || (descHoliday && !audWorking && "weekend" !in audS)) {
            val name = HOLIDAY_NAME.find(both)?.groupValues?.get(1)?.trim()
                ?: if ("vacation" in lower) (if ("summer" in lower) "Summer vacation" else if ("winter" in lower) "Winter vacation" else "Vacation")
                else if ("dusshera" in lower || "dussehra" in lower || "dasara" in lower) "Dussehra holidays"
                else if ("sankranti" in lower || "pongal" in lower) "Sankranti holidays"
                else "Holiday"
            return CalDay(date, CalKind.HOLIDAY, name.replaceFirstChar { it.uppercase() }, note("holiday", "weekend"))
        }
        val workingDeclared = Regex("""teaching day|working day|buffer class""").containsMatchIn(strip(both))
        val audWeekend = "weekend" in audLower

        // 3) Weekend break for this audience (even if staff work that day).
        if (audWeekend || (aud.isBlank() && ("weekend" in descLower || "sunday" in descLower && "working" !in descLower))) {
            val n = note("weekend break")
            val festival = Regex("""\b(deepavali|diwali|sankranti|ugadi|holi|christmas|pongal|bathukamma)\b""", RegexOption.IGNORE_CASE).find(both)?.value
            return CalDay(date, CalKind.WEEKEND, festival?.replaceFirstChar { it.uppercase() } ?: "Weekend", n)
        }

        // 4) Orientation / commencement without teaching.
        if (("commencement of" in lower && "semester" in lower || "orientation program" in descLower) && "teaching day" !in lower) {
            return CalDay(date, CalKind.ORIENTATION, "Semester begins – orientation", note())
        }

        // 5) Teaching / working day (maybe a swap).
        if (workingDeclared || "instruction" in lower || semStart || "class" in lower) {
            val follow = FOLLOW.find(both)?.groupValues?.get(1)?.let { DayOfWeek.valueOf(it.uppercase()).value }
                ?: LIEU_DATE.find(both)?.groupValues?.get(1)?.let { CalendarTable.parseDate(it) }?.dayOfWeek?.value
                    ?.takeIf { date.dayOfWeek == DayOfWeek.SATURDAY || date.dayOfWeek == DayOfWeek.SUNDAY }
                    ?.takeIf { it in 1..6 }
            val title = when {
                semStart -> "First teaching day"
                semEnd -> "Last working day"
                "buffer" in lower -> "Buffer classes"
                follow != null -> "Working day – " + DayOfWeek.of(follow).getDisplayName(java.time.format.TextStyle.FULL, Locale.ENGLISH) + " timetable"
                else -> "Teaching day"
            }
            val needsCheck = (date.dayOfWeek == DayOfWeek.SATURDAY || date.dayOfWeek == DayOfWeek.SUNDAY) && follow == null
            return CalDay(
                date, CalKind.CLASS, title, note("teaching day", "first teaching day", "working day", "buffer"),
                followDay = follow, noClassWindows = windows, semesterStart = semStart, semesterEnd = semEnd,
                confidence = if (needsCheck) 1 else 2
            )
        }

        // 6) Nothing for this audience.
        if (both.isBlank()) return CalDay(date, CalKind.OFF, "No classes", confidence = 2)
        // Only admin items (fees, results, registrations) → clearly no teaching.
        val onlyAdmin = parts(both).all(::isAdmin)
        return CalDay(date, CalKind.OFF, "No classes", note(), confidence = if (onlyAdmin) 2 else 0)
    }

    fun classifyTable(table: CalTable, audienceIndex: Int?): List<CalDay> {
        val d = table.descriptionIndex
        return table.rows.map { r ->
            classify(r.date, r.cells.getOrNull(d).orEmpty(), audienceIndex?.let { r.cells.getOrNull(it) }.orEmpty())
        }
    }
}

// ====================================================================== plan

data class ExamPeriod(val kind: CalKind, val from: LocalDate, val to: LocalDate) {
    val label: String get() = when (kind) {
        CalKind.EXAM_MID -> "Mid-Term Exams"
        CalKind.EXAM_END -> "End-Term Exams"
        CalKind.EXAM_LAB -> "Practical / Lab Exams"
        else -> "Supplementary Exams"
    }
}

data class HolidaySpan(val from: LocalDate, val to: LocalDate, val label: String)

data class CalendarPlanResult(
    val semesterStart: LocalDate?,
    val semesterEnd: LocalDate?,
    val holidays: List<HolidaySpan>,
    val exams: List<ExamPeriod>,
    /** epochDay → weekday to follow */
    val swaps: Map<Long, Int>,
    /** epochDay → windows without classes */
    val windows: Map<Long, List<IntRange>>,
    val classDays: Int
)

object CalendarPlan {
    private val SHORT: DateTimeFormatter = DateTimeFormatter.ofPattern("d MMM", Locale.ENGLISH)

    fun build(days: List<CalDay>, classWeekdays: Set<Int> = setOf(1, 2, 3, 4, 5, 6)): CalendarPlanResult {
        val sorted = days.sortedBy { it.date }
        val classDays = sorted.filter { it.kind.classes }
        val start = sorted.firstOrNull { it.semesterStart }?.date ?: classDays.firstOrNull()?.date
        val firstEndExam = sorted.firstOrNull { it.kind == CalKind.EXAM_END && (start == null || it.date.isAfter(start)) }?.date
        val end = sorted.lastOrNull { it.semesterEnd }?.date
            ?: classDays.lastOrNull { firstEndExam == null || it.date.isBefore(firstEndExam) }?.date

        // Exam periods: same kind, allowing weekends/holidays in between (≤ 4 days gap).
        val periods = mutableListOf<ExamPeriod>()
        sorted.filter { it.kind in setOf(CalKind.EXAM_MID, CalKind.EXAM_END, CalKind.EXAM_LAB, CalKind.EXAM_SUPPLY) }.forEach { d ->
            val last = periods.lastOrNull()
            if (last != null && last.kind == d.kind && java.time.temporal.ChronoUnit.DAYS.between(last.to, d.date) <= 4) {
                periods[periods.lastIndex] = last.copy(to = d.date)
            } else periods += ExamPeriod(d.kind, d.date, d.date)
        }

        // Days without classes, inside the semester (+ the exam period right after it) – merged into spans.
        val spans = mutableListOf<HolidaySpan>()
        val lastRelevant = listOfNotNull(end, periods.lastOrNull { it.kind != CalKind.EXAM_SUPPLY }?.to).maxOrNull()
        sorted.filter { d ->
            !d.kind.classes &&
                (start == null || !d.date.isBefore(start)) && (lastRelevant == null || !d.date.isAfter(lastRelevant)) &&
                // Plain weekends only matter if you have classes that weekday.
                !(d.kind == CalKind.WEEKEND && d.date.dayOfWeek.value !in classWeekdays && d.title == "Weekend")
        }.forEach { d ->
            val label = when (d.kind) {
                CalKind.HOLIDAY -> d.title
                CalKind.WEEKEND -> if (d.title == "Weekend") "Weekend (no classes)" else d.title
                CalKind.EXAM_MID, CalKind.EXAM_END, CalKind.EXAM_LAB, CalKind.EXAM_SUPPLY -> d.kind.label.replaceFirstChar { it.uppercase() }
                else -> d.title
            }
            val last = spans.lastOrNull()
            if (last != null && last.label == label && last.to.plusDays(1) == d.date) spans[spans.lastIndex] = last.copy(to = d.date)
            else spans += HolidaySpan(d.date, d.date, label)
        }

        return CalendarPlanResult(
            semesterStart = start,
            semesterEnd = end,
            holidays = spans,
            exams = periods,
            swaps = sorted.filter { it.followDay != null && it.kind.classes }.associate { it.date.toEpochDay() to it.followDay!! },
            windows = sorted.filter { it.noClassWindows.isNotEmpty() && it.kind.classes }.associate { it.date.toEpochDay() to it.noClassWindows },
            classDays = classDays.count { (start == null || !it.date.isBefore(start)) && (end == null || !it.date.isAfter(end)) }
        )
    }

    /**
     * One-line heads-up for the Today screen, or null:
     * "⏸️ No classes 11:00 AM – 5:00 PM today (Club activities)", "🏖️ Tomorrow: Diwali – no classes",
     * "📝 Mid-term exams start in 3 days (25 Sep – 1 Oct)", "📅 Today: Library Day".
     */
    fun headsUp(days: List<CalDay>, today: LocalDate): String? {
        if (days.isEmpty()) return null
        val byDate = days.associateBy { it.date }
        val t = byDate[today]
        val tm = byDate[today.plusDays(1)]
        fun time(m: Int) = com.classvibe.app.parser.TimeUtils.formatFriendly(m)
        t?.noClassWindows?.firstOrNull()?.let { w ->
            val why = t.note.split(" • ").firstOrNull { it.contains("no class", true) || it.contains("club", true) || it.contains("test", true) }
                ?.substringBefore("(")?.trim()?.take(60)
            return "⏸️ No classes ${time(w.first)} – ${time(w.last + 1)} today" + (if (!why.isNullOrBlank()) " ($why)" else "")
        }
        if (t != null && t.followDay != null) return "🔄 Today runs the " + DayOfWeek.of(t.followDay).getDisplayName(java.time.format.TextStyle.FULL, Locale.ENGLISH) + " timetable"
        if (tm != null && tm.kind == CalKind.HOLIDAY) return "🏖️ Tomorrow: ${tm.title} – no classes"
        if (tm != null && tm.followDay != null) return "🔄 Tomorrow runs the " + DayOfWeek.of(tm.followDay).getDisplayName(java.time.format.TextStyle.FULL, Locale.ENGLISH) + " timetable"
        val plan = build(days)
        plan.exams.filter { it.kind != CalKind.EXAM_SUPPLY }.firstOrNull { !it.to.isBefore(today) }?.let { p ->
            val inDays = java.time.temporal.ChronoUnit.DAYS.between(today, p.from)
            if (inDays in 0..10) return when (inDays) {
                0L -> "📝 ${p.label} are on (${rangeText(p.from, p.to)}) – all the best!"
                1L -> "📝 ${p.label} start tomorrow (${rangeText(p.from, p.to)})"
                else -> "📝 ${p.label} start in $inDays days (${rangeText(p.from, p.to)})"
            }
        }
        plan.semesterEnd?.let { e ->
            val left = java.time.temporal.ChronoUnit.DAYS.between(today, e)
            if (left in 0..7) return if (left == 0L) "🏁 Last working day of the semester" else "🏁 Last working day in $left day" + (if (left == 1L) "" else "s")
        }
        if (t != null && t.note.isNotBlank() && t.kind.classes) {
            val event = t.note.split(" • ").firstOrNull { p -> listOf("fee", "registration", "release", "result", "nomination").none { p.contains(it, true) } }
            if (event != null) return "📅 Today: " + event.take(80)
        }
        return null
    }

    fun rangeText(from: LocalDate, to: LocalDate): String =
        if (from == to) from.format(SHORT) else from.format(SHORT) + " – " + to.format(SHORT)
}
