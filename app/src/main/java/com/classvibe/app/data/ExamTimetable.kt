package com.classvibe.app.data

import com.classvibe.app.parser.FuzzyMatcher
import java.time.LocalDate

/**
 * 📝 Exam timetable (date sheet) → subject-wise exams.
 * Uses the same table reader as the semester calendar, then finds YOUR subjects in each row
 * (full names, codes-with-names, short forms like "AI & DL" / "SESD"), the time or session (FN/AN).
 */
data class ExamDraftRow(
    val date: LocalDate,
    val course: String,
    /** True when it matched one of your subjects. */
    val mine: Boolean,
    val timeMinutes: Int,
    val durationMinutes: Int,
    val raw: String,
    val selected: Boolean = mine
)

object ExamTimetable {

    private val RANGE = Regex(
        """(\d{1,2})(?:[:.](\d{2}))?\s*(am|pm|a\.m\.|p\.m\.)?\s*(?:-|–|to)\s*(\d{1,2})(?:[:.](\d{2}))?\s*(am|pm|a\.m\.|p\.m\.)?""",
        RegexOption.IGNORE_CASE
    )

    /** "09:30 AM - 12:30 PM" → 570 to 180; "FN" → 9:30 (3 h); "AN" → 2:00 PM. */
    fun timeOf(text: String, defaultStart: Int = 9 * 60 + 30): Pair<Int, Int> {
        // Dates ("03-12-2026") look like "3 - 12" ranges – remove them first.
        val clean = text.replace(Regex("""\d{1,2}[-/.]\d{1,2}[-/.]\d{2,4}"""), " ")
        for (m in RANGE.findAll(clean)) {
            fun mins(h: String, mm: String, ap: String, other: String): Int {
                var hr = h.toInt()
                val a = (ap.ifBlank { other }).lowercase().replace(".", "")
                if (a == "pm" && hr < 12) hr += 12
                if (a == "am" && hr == 12) hr = 0
                if (a.isBlank() && hr in 1..7) hr += 12
                return hr * 60 + (mm.ifBlank { "0" }.toInt())
            }
            val g = m.groupValues
            // "2:00 - 5:00 PM" → both PM; "9:30 - 12:30 PM" / "10 - 1 PM" → start is AM.
            val sh = g[1].toInt(); val eh = g[4].toInt()
            val startAp = when {
                g[3].isNotBlank() -> g[3]
                g[6].isBlank() -> ""
                eh == 12 && sh < 12 -> "am"
                sh > eh -> "am"
                else -> g[6]
            }
            val start = mins(g[1], g[2], startAp, "")
            var end = mins(g[4], g[5], g[6], "")
            if (end <= start) end += 12 * 60
            if (start in 6 * 60..20 * 60 && end - start in 20..360) return start to (end - start)
        }
        val l = clean.lowercase()
        return when {
            Regex("""\b(an|a\.n\.|afternoon|evening|session\s*-?\s*ii|session\s*2)\b""").containsMatchIn(l) -> 14 * 60 to 180
            Regex("""\b(fn|f\.n\.|forenoon|morning|session\s*-?\s*i|session\s*1)\b""").containsMatchIn(l) -> 9 * 60 + 30 to 180
            else -> defaultStart to 0
        }
    }

    private val STOP = setOf("and", "of", "the", "for", "in", "to", "with", "&", "lab", "laboratory", "theory")

    private fun words(s: String): List<String> =
        s.lowercase().split(Regex("""[^a-z0-9]+""")).filter { it.isNotBlank() && it !in STOP }

    /** "AI & DL" → AIDL, "Software Engg. and System Design" → prefixes of each word, plus the usual fuzzy match. */
    fun matchSubject(raw: String, mine: Collection<String>): String? {
        val text = cleanSubject(raw)
        if (text.isBlank()) return null
        FuzzyMatcher.bestCourse(text, mine)?.takeIf { it.score >= 0.8 }?.let { return it.value }
        val letters = text.filter { it.isLetter() }
        if (letters.length in 2..7 && letters.all { it.isUpperCase() }) {
            mine.filter { c -> words(c).joinToString("") { it.take(1) }.uppercase() == letters }.singleOrNull()?.let { return it }
        }
        val w = words(text)
        if (w.size >= 2) {
            val hits = mine.filter { c ->
                val cw = words(c)
                var j = 0
                var matched = 0
                for (x in w) {
                    while (j < cw.size && !abbreviates(x, cw[j])) j++
                    if (j < cw.size) { matched++; j++ }
                }
                matched == w.size && matched >= (cw.size * 0.6)
            }
            hits.singleOrNull()?.let { return it }
        }
        return null
    }

    /** "engg" ↔ "engineering", "mgmt" ↔ "management", "comp" ↔ "computer": same first letter, letters in order. */
    private fun abbreviates(short: String, word: String): Boolean {
        if (short.isEmpty() || word.isEmpty() || short[0] != word[0]) return false
        if (short == word || word.startsWith(short)) return true
        if (short.length < 3) return false
        var k = 0
        for (ch in word) if (k < short.length && ch == short[k]) k++
        return k == short.length
    }

    private fun looksLikeSubject(cell: String): Boolean {
        val letters = cell.count { it.isLetter() }
        if (letters < 3) return false
        val l = cell.lowercase().trim()
        if (CalendarTable.weekdayOf(l) != null && l.length <= 10) return false
        if (Regex("""^(fn|an|am|pm|forenoon|afternoon|morning|evening|session.*|time|date|day)$""").matches(l)) return false
        return true
    }

    /** Strips subject codes like "22CS301PC" / "CS-301" from "22CS301PC Algorithms". */
    private fun cleanSubject(cell: String): String =
        cell.replace(Regex("""\b[0-9]{0,2}[A-Z]{2,5}[-\s]?[0-9]{3,4}[A-Z]{0,3}\b"""), " ")
            .replace(Regex("""^[\s:–-]+|[\s:–-]+$"""), "").replace(Regex("""\s+"""), " ").trim()

    fun drafts(table: CalTable, myCourses: Collection<String>, defaultDuration: Int = 180): List<ExamDraftRow> {
        val out = mutableListOf<ExamDraftRow>()
        for (r in table.rows) {
            val all = r.cells.joinToString(" | ")
            val (start, dur) = timeOf(all)
            // Every cell (and every "a / b" part of a cell) that is one of my subjects.
            val found = linkedSetOf<String>()
            r.cells.forEach { cell ->
                (listOf(cell) + cell.split('/', ';', '|', '\n').map { it.trim() }).distinct().filter(::looksLikeSubject).forEach { part ->
                    matchSubject(part, myCourses)?.let { found += it }
                }
            }
            if (found.isNotEmpty()) {
                found.forEach { c -> out += ExamDraftRow(r.date, c, true, start, if (dur > 0) dur else defaultDuration, all) }
            } else {
                // Not one of mine (other branch / elective) – shown unticked so it can be added if needed.
                val subject = r.cells.map(::cleanSubject).filter(::looksLikeSubject)
                    .filter { CalendarTable.looseDate(it) == null }.maxByOrNull { it.length }
                if (subject != null) out += ExamDraftRow(r.date, subject.take(80), false, start, if (dur > 0) dur else defaultDuration, all)
            }
        }
        return out.sortedWith(compareBy({ it.date }, { it.timeMinutes }))
    }

    /**
     * Exam week coming up (≤ 12 days away or running) without subject-wise exams yet → ask for the timetable.
     * Returns the message and the exam type, or null.
     */
    fun prompt(days: List<CalDay>, exams: List<Exam>, today: LocalDate, calendarNote: String): Pair<String, ExamType>? {
        if (days.isEmpty()) return null
        val plan = CalendarPlan.build(days)
        val p = plan.exams.filter { it.kind != CalKind.EXAM_SUPPLY && !it.to.isBefore(today) }.minByOrNull { it.from } ?: return null
        val inDays = java.time.temporal.ChronoUnit.DAYS.between(today, p.from)
        if (inDays > 12) return null
        val type = when (p.kind) { CalKind.EXAM_MID -> ExamType.MID; CalKind.EXAM_LAB -> ExamType.LAB; else -> ExamType.SEMESTER }
        val haveReal = exams.any { e ->
            !e.notes.startsWith(calendarNote) && e.examType == type && !e.date.isBefore(p.from) && !e.date.isAfter(p.to)
        }
        if (haveReal) return null
        val whenText = when {
            inDays <= 0 -> "are on (${CalendarPlan.rangeText(p.from, p.to)})"
            inDays == 1L -> "start tomorrow"
            else -> "start in $inDays days"
        }
        return "📝 ${p.label} $whenText – got the exam timetable? Upload it for subject-wise reminders." to type
    }
}
