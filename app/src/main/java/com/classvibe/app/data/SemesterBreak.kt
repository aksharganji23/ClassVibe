package com.classvibe.app.data

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale

/**
 * 🏖️ Semester break: after the last working day AND the end-term / lab exams that follow it,
 * there are no classes until college reopens. During the break ClassVibe sends no class,
 * morning, weekend or leave-home notifications – only one "semester break" note a week.
 */
object SemesterBreak {

    data class State(val from: LocalDate, val reopen: LocalDate?) {
        fun daysLeft(today: LocalDate): Long? = reopen?.let { ChronoUnit.DAYS.between(today, it) }
    }

    private val D: DateTimeFormatter = DateTimeFormatter.ofPattern("EEE, d MMM", Locale.ENGLISH)

    // Strong signals for "classes start again" (checked first) and weaker "new semester" ones.
    private val TEACHING_START = Regex(
        "first teaching day|commencement of (1st )?instructions?|classes (begin|commence|start)|instruction(s)? (begin|commence|start)|college re-?opens?|re-?opening",
        RegexOption.IGNORE_CASE
    )
    private val SEMESTER_START = Regex("commencement of (the )?(even|odd|next|new)? ?semester", RegexOption.IGNORE_CASE)

    /** Exams up to 45 days after the last working day still belong to this semester. */
    fun breakStart(semesterEnd: LocalDate, examDates: List<LocalDate>): LocalDate {
        val last = examDates.filter { it.isAfter(semesterEnd) && !it.isAfter(semesterEnd.plusDays(45)) }.maxOrNull()
        return (last ?: semesterEnd).plusDays(1)
    }

    /** Exam days in the calendar that keep students busy (end-term and lab – not supplementary). */
    fun calendarExamDates(days: List<CalDay>): List<LocalDate> =
        days.filter { it.kind == CalKind.EXAM_END || it.kind == CalKind.EXAM_LAB }.map { it.date }

    /** College reopening day from the semester calendar, or null if it doesn't say. */
    fun reopenFromCalendar(days: List<CalDay>, breakFrom: LocalDate): LocalDate? {
        val after = days.filter { !it.date.isBefore(breakFrom) }.sortedBy { it.date }
        after.firstOrNull { TEACHING_START.containsMatchIn(it.title + " • " + it.note) }?.let { return it.date }
        // "Commencement of Even Semester" / orientation → the first teaching day from then on.
        val marker = after.firstOrNull {
            it.kind == CalKind.ORIENTATION || it.semesterStart || SEMESTER_START.containsMatchIn(it.title + " • " + it.note)
        } ?: return null
        after.firstOrNull { !it.date.isBefore(marker.date) && it.kind == CalKind.CLASS }?.let { return it.date }
        var day = marker.date
        while (day.dayOfWeek == DayOfWeek.SUNDAY) day = day.plusDays(1)
        return day
    }

    /** Null when not on a break today. */
    fun state(today: LocalDate, semesterEnd: LocalDate?, examDates: List<LocalDate>, reopen: LocalDate?): State? {
        semesterEnd ?: return null
        val from = breakStart(semesterEnd, examDates)
        if (today.isBefore(from)) return null
        if (reopen != null && !today.isBefore(reopen)) return null
        // A reopening date before the break even started is stale → treat as unknown.
        return State(from, reopen?.takeIf { it.isAfter(from) })
    }

    /** Next weekly note: every 7 days from the first break day, at [time]; none once college reopens. */
    fun nextWeekly(s: State, now: LocalDateTime, time: LocalTime): LocalDateTime? {
        var d = s.from
        val today = now.toLocalDate()
        if (d.isBefore(today)) d = d.plusDays(((ChronoUnit.DAYS.between(d, today) + 6) / 7) * 7)
        var at = d.atTime(time)
        if (!at.isAfter(now)) at = at.plusDays(7)
        if (s.reopen != null && !at.toLocalDate().isBefore(s.reopen)) return null
        return at
    }

    /** "🏖️ Semester break – college reopens Mon, 4 Jan (12 days)". */
    fun headline(s: State, today: LocalDate): String {
        val left = s.daysLeft(today)
        return when {
            s.reopen == null -> "🏖️ Semester break – no classes"
            left == 1L -> "🏖️ Semester break – college reopens tomorrow (${s.reopen.format(D)})"
            else -> "🏖️ Semester break – college reopens ${s.reopen.format(D)} ($left days)"
        }
    }
}
