package com.classvibe.app.notifications

import android.content.Context
import com.classvibe.app.data.AppDatabase
import com.classvibe.app.data.AppPrefs
import com.classvibe.app.data.AppSettings
import com.classvibe.app.data.CalendarStore
import com.classvibe.app.data.SemesterBreak
import java.time.LocalDate

/** 🏖️ Semester break, worked out from the semester dates, the calendar and the student's exams. */
object BreakInfo {

    /** Break start, reopening day (null = unknown), or null when there's no semester end at all. */
    suspend fun plan(context: Context, prefs: AppPrefs): SemesterBreak.State? {
        val end = prefs.semesterEnd ?: return null
        val cal = runCatching { CalendarStore.load(context)?.days }.getOrNull().orEmpty()
        val exams = SemesterBreak.calendarExamDates(cal) +
            runCatching { AppDatabase.get(context).examDao().getAll().map { it.date } }.getOrDefault(emptyList())
        val from = SemesterBreak.breakStart(end, exams)
        val reopen = prefs.reopenEpochDay?.let { LocalDate.ofEpochDay(it) }?.takeIf { it.isAfter(from) }
            ?: SemesterBreak.reopenFromCalendar(cal, from)
        return SemesterBreak.State(from, reopen)
    }

    /** The break we're in today, or null. */
    suspend fun current(context: Context, prefs: AppPrefs, today: LocalDate = LocalDate.now()): SemesterBreak.State? {
        val p = plan(context, prefs) ?: return null
        if (today.isBefore(p.from)) return null
        if (p.reopen != null && !today.isBefore(p.reopen)) return null
        return p
    }

    /**
     * College reopened: start the new semester so the timetable works again (the old semester's end
     * date would otherwise block every class) and ask the student to update timetable + calendar.
     * Returns true when it rolled over.
     */
    suspend fun rollOverIfReopened(context: Context, today: LocalDate = LocalDate.now()): Boolean {
        val prefs = AppSettings.get(context)
        val p = plan(context, prefs) ?: return false
        val reopen = p.reopen ?: return false
        if (today.isBefore(reopen)) return false
        AppSettings.update(context) {
            it[AppSettings.Keys.SEM_START] = reopen.toEpochDay()
            it.remove(AppSettings.Keys.SEM_END)
            it.remove(AppSettings.Keys.REOPEN)
            it[AppSettings.Keys.NEW_SEM_NOTICE] = true
        }
        ReminderScheduler.rescheduleAll(context)
        return true
    }
}
