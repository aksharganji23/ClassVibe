package com.classvibe.app.notifications

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.ForegroundInfo
import androidx.work.WorkerParameters
import com.classvibe.app.data.AppDatabase
import com.classvibe.app.data.AppPrefs
import com.classvibe.app.data.AppSettings
import com.classvibe.app.data.AttendanceStatus
import com.classvibe.app.data.ClassCalendar
import com.classvibe.app.data.ClassSchedule
import com.classvibe.app.widget.NowNextWidget
import java.time.Duration
import java.time.LocalDate
import java.time.LocalDateTime

/**
 * Runs when any ClassVibe alarm fires. Decides whether the reminder is still relevant
 * (holidays, cancellations, odd/even weeks, semester dates), posts it, then re-arms the alarm.
 */
class ClassReminderWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {

    private val db get() = AppDatabase.get(applicationContext)

    /** Kinds that stay silent during the semester break (exams and placement training still remind). */
    private val BREAK_QUIET = setOf(
        ReminderScheduler.Kind.CLASS, ReminderScheduler.Kind.CLASS_END, ReminderScheduler.Kind.MORNING,
        ReminderScheduler.Kind.WEEKEND, ReminderScheduler.Kind.LEAVE, ReminderScheduler.Kind.HOME,
        ReminderScheduler.Kind.VIBRATE_ON, ReminderScheduler.Kind.VIBRATE_OFF
    )

    override suspend fun doWork(): Result {
        val kind = inputData.getString(ReminderScheduler.EXTRA_KIND)
            ?.let { k -> ReminderScheduler.Kind.entries.firstOrNull { it.name == k } }
            ?: return Result.failure()
        val id = inputData.getLong(ReminderScheduler.EXTRA_ID, 0L)
        val lead = inputData.getInt(ReminderScheduler.EXTRA_LEAD, 0)
        val prefs = AppSettings.get(applicationContext)
        prefsForDay = prefs
        val now = LocalDateTime.now()

        // 🏖️ Semester break: no class, morning, weekend or leave-home notifications – just the weekly note.
        if (kind != ReminderScheduler.Kind.BREAK && kind in BREAK_QUIET &&
            BreakInfo.current(applicationContext, prefs, now.toLocalDate()) != null
        ) {
            ReminderScheduler.scheduleGlobal(applicationContext, prefs)
            NowNextWidget.requestUpdate(applicationContext)
            return Result.success()
        }

        when (kind) {
            ReminderScheduler.Kind.CLASS -> handleClass(id, lead, prefs, now)
            ReminderScheduler.Kind.CLASS_END -> handleClassEnd(id, prefs, now)
            ReminderScheduler.Kind.EXAM -> handleExam(id, prefs, now)
            ReminderScheduler.Kind.WEEKEND -> handleWeekend(prefs, now)
            ReminderScheduler.Kind.MORNING -> handleMorning(prefs, now)
            ReminderScheduler.Kind.TRAINING -> handleTraining(id, lead, prefs, now)
            ReminderScheduler.Kind.LEAVE -> handleLeave(id, lead, prefs, now)
            ReminderScheduler.Kind.VIBRATE_ON -> handleVibrate(id, true, prefs, now)
            ReminderScheduler.Kind.VIBRATE_OFF -> handleVibrate(id, false, prefs, now)
            ReminderScheduler.Kind.CODING -> handleCoding(prefs, now)
            ReminderScheduler.Kind.HOME -> handleHome(lead, prefs, now)
            ReminderScheduler.Kind.BREAK -> handleBreak(prefs, now)
        }
        NowNextWidget.requestUpdate(applicationContext)
        return Result.success()
    }

    /** Today's (or tomorrow's, for classes just after midnight) real, not-cancelled classes. */
    private suspend fun activeClassesOn(date: LocalDate, prefs: AppPrefs): List<ClassSchedule> {
        val holidays = db.holidayDao().getAll()
        val classes = db.scheduleDao().getAll()
        return classes.filter { c ->
            ClassCalendar.isActive(c, date, prefs, holidays, db.attendanceDao().get(c.id, date.toEpochDay()))
        }.sortedBy { it.startMinutes }
    }

    private var prefsForDay: AppPrefs? = null

    private fun occurrenceDate(c: ClassSchedule, minuteOfDay: Int, now: LocalDateTime, lead: Int): LocalDate? =
        (0L..1L).map { now.toLocalDate().plusDays(it) }.firstOrNull { date ->
            val day = prefsForDay?.let { ClassCalendar.timetableDay(date, it) } ?: date.dayOfWeek.value
            if (day != c.dayOfWeek) return@firstOrNull false
            val target = date.atTime(minuteOfDay / 60, minuteOfDay % 60)
            val minutesUntil = Duration.between(now, target).toMinutes()
            minutesUntil in -10..(lead + 25).toLong()
        }

    private suspend fun handleClass(id: Long, lead: Int, prefs: AppPrefs, now: LocalDateTime) {
        val raw = db.scheduleDao().getById(id) ?: return
        val date = occurrenceDate(raw, raw.startMinutes, now, lead)
        val c = if (date != null) ClassCalendar.withRoom(raw, date, prefs) else raw
        if (date != null && prefs.remindersEnabled && lead in prefs.leadMinutes) {
            val todays = activeClassesOn(date, prefs)
            if (todays.any { it.id == c.id }) {
                val zone = java.time.ZoneId.systemDefault()
                val startAt = date.atStartOfDay(zone).plusMinutes(c.startMinutes.toLong()).toInstant().toEpochMilli()
                val endAt = date.atStartOfDay(zone).plusMinutes(c.endMinutes.toLong()).toInstant().toEpochMilli()
                val nowMs = System.currentTimeMillis()
                val minutesLeft = Math.ceil((startAt - nowMs) / 60_000.0).toInt().coerceAtLeast(0)
                val built = ReminderContent.classReminder(
                    applicationContext, c, lead, date, prefs, todays, db.attendanceDao().getAll(), minutesLeft
                )
                NotificationHelper.post(
                    applicationContext, NotificationHelper.classId(c.id), NotificationHelper.CH_CLASSES,
                    built.title, built.body, built.bigText,
                    subText = if (minutesLeft > 0) "${c.classType} • ${c.startTimeText} • in ${ReminderContent.leftText(minutesLeft)}" else "${c.classType} • now",
                    // Starting now/soon → "✅ I'm here" so it can be marked from the lock screen or a smartwatch.
                    actions = if (lead <= 5) listOf(
                        NotificationHelper.Action(
                            "✅ I'm here",
                            AttendanceActionReceiver.intent(applicationContext, c.id, c.course, date.toEpochDay(), AttendanceStatus.ATTENDED, NotificationHelper.classId(c.id))
                        )
                    ) + RateActionReceiver.actions(applicationContext, built.messageId)
                    else RateActionReceiver.actions(applicationContext, built.messageId),
                    countdownTo = startAt,
                    timeoutAfter = endAt - nowMs,
                    group = NotificationHelper.GROUP_CLASSES
                )
            }
        }
        ReminderScheduler.scheduleClass(applicationContext, raw, prefs)
    }

    private suspend fun handleClassEnd(id: Long, prefs: AppPrefs, now: LocalDateTime) {
        val c = db.scheduleDao().getById(id) ?: return
        val date = occurrenceDate(c, c.endMinutes, now, 5)
        if (date != null && prefs.classEndNudge) {
            val todays = activeClassesOn(date, prefs)
            if (todays.any { it.id == c.id }) {
                val next = todays.firstOrNull { it.startMinutes >= c.endMinutes - 5 && it.id != c.id }?.let { ClassCalendar.withRoom(it, date, prefs) }
                val built = ReminderContent.classEnd(applicationContext, c, next, prefs)
                val notifId = NotificationHelper.classEndId(c.id)
                val epochDay = date.toEpochDay()
                NotificationHelper.post(
                    applicationContext, notifId, NotificationHelper.CH_CLASSES, built.title, built.body, built.bigText,
                    subText = c.course,
                    actions = listOf(
                        NotificationHelper.Action("✅ Attended", AttendanceActionReceiver.intent(applicationContext, c.id, c.course, epochDay, AttendanceStatus.ATTENDED, notifId)),
                        NotificationHelper.Action("❌ Missed", AttendanceActionReceiver.intent(applicationContext, c.id, c.course, epochDay, AttendanceStatus.MISSED, notifId))
                    ),
                    group = NotificationHelper.GROUP_CLASSES
                )
            }
        }
        ReminderScheduler.scheduleClass(applicationContext, c, prefs)
    }

    private suspend fun handleExam(id: Long, prefs: AppPrefs, now: LocalDateTime) {
        val exam = db.examDao().getById(id) ?: return
        if (prefs.examRemindersEnabled && exam.examType.name !in prefs.disabledExamTypes) {
            ExamPlanner.due(exam, prefs, now)?.let { r ->
                val built = ReminderContent.examReminder(applicationContext, exam, r, prefs)
                NotificationHelper.post(
                    applicationContext, NotificationHelper.examId(exam.id), NotificationHelper.CH_EXAMS,
                    built.title, built.body, built.bigText, subText = exam.typeLabel,
                    actions = RateActionReceiver.actions(applicationContext, built.messageId),
                    contentIntent = NotificationHelper.openAppIntent(applicationContext, tab = 2),
                    group = NotificationHelper.GROUP_EXAMS
                )
            }
        }
        ReminderScheduler.scheduleExam(applicationContext, exam, prefs)
    }

    private suspend fun handleWeekend(prefs: AppPrefs, now: LocalDateTime) {
        if (prefs.weekendPrep && now.dayOfWeek.value in prefs.weekendDays) {
            val exams = db.examDao().getAll().filter { WeekendPlanner.covers(it, now.toLocalDate(), prefs) }
            // Use the slot that just fired so the right message kind is chosen.
            val slotMinutes = listOf(prefs.weekendMorningMinutes, prefs.weekendEveningMinutes)
                .minByOrNull { kotlin.math.abs(it - (now.hour * 60 + now.minute)) } ?: prefs.weekendMorningMinutes
            val slot = now.toLocalDate().atTime(slotMinutes / 60, slotMinutes % 60)
            ReminderContent.weekend(applicationContext, slot, exams, prefs)?.let { built ->
                NotificationHelper.post(
                    applicationContext, NotificationHelper.ID_WEEKEND, NotificationHelper.CH_WEEKEND,
                    built.title, built.body, built.bigText,
                    contentIntent = NotificationHelper.openAppIntent(applicationContext, tab = 2)
                )
            }
        }
        ReminderScheduler.scheduleGlobal(applicationContext, prefs)
    }

    private suspend fun handleTraining(id: Long, lead: Int, prefs: AppPrefs, now: LocalDateTime) {
        if (!prefs.trainingEnabled) return
        val day = db.trainingDao().getById(id) ?: return
        val all = db.trainingDao().getAll()
        if (day.status == "ATTENDED") return // already done (e.g. Day 1)
        val built = ReminderContent.trainingReminder(applicationContext, day, all.count { !it.isFinalExam }.coerceAtLeast(1), evening = lead == ReminderScheduler.TRAINING_EVENING, now = now, prefs = prefs)
        NotificationHelper.post(
            applicationContext, NotificationHelper.trainingId(day.id), NotificationHelper.CH_CLASSES,
            built.title, built.body, built.bigText,
            subText = "Placement training • ${day.label}",
            actions = RateActionReceiver.actions(applicationContext, built.messageId),
            contentIntent = NotificationHelper.openAppIntent(applicationContext, tab = 4),
            countdownTo = day.startsAt.atZone(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli(),
            group = NotificationHelper.GROUP_TRAINING
        )
    }

    /** 💻 Daily LeetCode nudge while training runs (re-armed for the next day). */
    private suspend fun handleCoding(prefs: AppPrefs, now: LocalDateTime) {
        val days = db.trainingDao().getAll()
        val today = now.toLocalDate()
        if (prefs.trainingEnabled && com.classvibe.app.data.DefaultTraining.activeOn(days, today)) {
            val dayNo = days.firstOrNull { it.date == today && !it.isFinalExam }?.dayNumber
            val final = days.firstOrNull { it.isFinalExam }?.date
            val daysToFinal = final?.let { java.time.temporal.ChronoUnit.DAYS.between(today, it) }
            val built = ReminderContent.codingNudge(applicationContext, prefs, dayNo, daysToFinal)
            val open = android.app.PendingIntent.getActivity(
                applicationContext, 480_002,
                android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse("https://leetcode.com/problemset/"))
                    .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK),
                android.app.PendingIntent.FLAG_IMMUTABLE or android.app.PendingIntent.FLAG_UPDATE_CURRENT
            )
            NotificationHelper.post(
                applicationContext, 480_001, NotificationHelper.CH_CLASSES,
                built.title, built.body, built.bigText,
                subText = "Placement training",
                actions = RateActionReceiver.actions(applicationContext, built.messageId),
                contentIntent = open,
                group = NotificationHelper.GROUP_TRAINING
            )
        }
        ReminderScheduler.scheduleCoding(applicationContext, days, prefs)
    }

    /** 🏖️ Once a week during the break; on reopening day it quietly starts the new semester. */
    private suspend fun handleBreak(prefs: AppPrefs, now: LocalDateTime) {
        val today = now.toLocalDate()
        if (BreakInfo.rollOverIfReopened(applicationContext, today)) return // rescheduled everything
        val state = BreakInfo.current(applicationContext, prefs, today)
        // Only the weekly slot posts (the 6 AM reopening wake-up never does).
        if (state != null && now.toLocalTime() >= ReminderScheduler.BREAK_TIME.minusMinutes(30)) {
            val built = ReminderContent.semesterBreak(applicationContext, prefs, state, today)
            NotificationHelper.post(
                applicationContext, 480_020, NotificationHelper.CH_CLASSES,
                built.title, built.body, built.bigText,
                actions = RateActionReceiver.actions(applicationContext, built.messageId),
                group = NotificationHelper.GROUP_CLASSES
            )
        }
        ReminderScheduler.scheduleGlobal(applicationContext, prefs)
    }

    /** 🚌 Day scholars: leave home – only on days with college classes (or training). */
    private suspend fun handleHome(lead: Int, prefs: AppPrefs, now: LocalDateTime) {
        if (prefs.commute == "DAY" && prefs.leaveHomeMinutes >= 0 && lead in ReminderScheduler.HOME_LEADS) {
            val today = now.toLocalDate()
            val classes = activeClassesOn(today, prefs).map { ClassCalendar.withRoom(it, today, prefs) }
            val trainingToday = prefs.trainingEnabled && db.trainingDao().getAll().any { it.date == today }
            if (classes.isNotEmpty() || trainingToday) {
                val built = ReminderContent.leaveHome(applicationContext, prefs, lead, classes.firstOrNull(), classes.size)
                NotificationHelper.post(
                    applicationContext, 480_010 + lead, NotificationHelper.CH_CLASSES,
                    built.title, built.body, built.bigText,
                    actions = RateActionReceiver.actions(applicationContext, built.messageId),
                    timeoutAfter = 60L * 60_000,
                    group = NotificationHelper.GROUP_CLASSES
                )
            }
        }
        ReminderScheduler.scheduleGlobal(applicationContext, prefs)
    }

    /** 🚶 Leave now – only before the day's first class. */
    private suspend fun handleLeave(id: Long, lead: Int, prefs: AppPrefs, now: LocalDateTime) {
        val raw = db.scheduleDao().getById(id) ?: return
        val date = occurrenceDate(raw, raw.startMinutes, now, lead)
        if (date != null && prefs.travelMinutes == lead && prefs.travelMinutes > 0) {
            val todays = activeClassesOn(date, prefs)
            if (todays.firstOrNull()?.id == raw.id) {
                val c = ClassCalendar.withRoom(raw, date, prefs)
                val built = ReminderContent.leaveNow(c, lead, todays.size, prefs)
                NotificationHelper.post(
                    applicationContext, NotificationHelper.classId(c.id) + 50_000, NotificationHelper.CH_CLASSES,
                    built.title, built.body, built.bigText, group = NotificationHelper.GROUP_CLASSES,
                    countdownTo = date.atStartOfDay(java.time.ZoneId.systemDefault()).plusMinutes(c.startMinutes.toLong()).toInstant().toEpochMilli()
                )
            }
        }
        ReminderScheduler.scheduleClass(applicationContext, raw, prefs)
    }

    /** 📳 Vibrate at class start, back to normal at the end (only if ClassVibe switched it). */
    private suspend fun handleVibrate(id: Long, on: Boolean, prefs: AppPrefs, now: LocalDateTime) {
        val c = db.scheduleDao().getById(id) ?: return
        val date = occurrenceDate(c, if (on) c.startMinutes else c.endMinutes, now, 0)
        if (date != null && prefs.vibrateInClass) {
            val todays = activeClassesOn(date, prefs)
            val audio = applicationContext.getSystemService(android.media.AudioManager::class.java)
            try {
                if (on && todays.any { it.id == c.id }) {
                    if (audio.ringerMode == android.media.AudioManager.RINGER_MODE_NORMAL) {
                        audio.ringerMode = android.media.AudioManager.RINGER_MODE_VIBRATE
                        AppSettings.update(applicationContext) { it[AppSettings.Keys.VIBRATE_BY_APP] = true }
                    }
                } else if (!on) {
                    // Stay on vibrate if the next class starts within 15 minutes.
                    val nextSoon = todays.any { it.id != c.id && it.startMinutes in c.endMinutes - 5..c.endMinutes + 15 }
                    val byApp = AppSettings.raw(applicationContext)[AppSettings.Keys.VIBRATE_BY_APP] == true
                    if (!nextSoon && byApp) {
                        if (audio.ringerMode == android.media.AudioManager.RINGER_MODE_VIBRATE) {
                            audio.ringerMode = android.media.AudioManager.RINGER_MODE_NORMAL
                        }
                        AppSettings.update(applicationContext) { it[AppSettings.Keys.VIBRATE_BY_APP] = false }
                    }
                }
            } catch (e: SecurityException) {
                // Some phones need Do-Not-Disturb access to change the ringer – nothing we can do silently.
            }
        }
        ReminderScheduler.scheduleClass(applicationContext, c, prefs)
    }

    private suspend fun handleMorning(prefs: AppPrefs, now: LocalDateTime) {
        if (prefs.morningSummary) {
            val date = now.toLocalDate()
            val holiday = ClassCalendar.holidayOn(date, db.holidayDao().getAll())
            val classes = if (holiday != null) emptyList() else activeClassesOn(date, prefs)
            val anyScheduled = db.scheduleDao().getAll().any { ClassCalendar.isScheduled(it, date, prefs) }
            val exams = db.examDao().getAll().filter { !it.date.isBefore(date) && it.date.isBefore(date.plusDays(46)) }
            // Skip empty days with nothing to say (e.g. Sundays without exams).
            if (holiday != null || classes.isNotEmpty() || exams.isNotEmpty() || anyScheduled) {
                val built = ReminderContent.morningSummary(applicationContext, date, classes, exams, holiday, prefs)
                NotificationHelper.post(
                    applicationContext, NotificationHelper.ID_MORNING, NotificationHelper.CH_SUMMARY,
                    built.title, built.body, built.bigText
                )
            }
        }
        // 📝 Exam week coming and no subject-wise exams yet → ask for the exam timetable (10, 5 and 2 days before).
        try {
            val days = com.classvibe.app.data.CalendarStore.load(applicationContext)?.days.orEmpty()
            val prompt = com.classvibe.app.data.ExamTimetable.prompt(
                days, db.examDao().getAll(), now.toLocalDate(), com.classvibe.app.ui.AppViewModel.CAL_EXAM_NOTE
            )
            val next = com.classvibe.app.data.CalendarPlan.build(days).exams
                .filter { it.kind != com.classvibe.app.data.CalKind.EXAM_SUPPLY && it.from.isAfter(now.toLocalDate()) }.minByOrNull { it.from }
            val inDays = next?.let { java.time.temporal.ChronoUnit.DAYS.between(now.toLocalDate(), it.from) }
            if (prompt != null && inDays != null && inDays in setOf(10L, 5L, 2L)) {
                NotificationHelper.post(
                    applicationContext, 460_001, NotificationHelper.CH_EXAMS,
                    "📝 Exam timetable out yet?", prompt.first, prompt.first + "\n\nOpen Exams → 📄 Upload exam timetable.",
                    contentIntent = NotificationHelper.openAppIntent(applicationContext, tab = 2)
                )
            }
        } catch (e: Exception) { /* never block the morning summary */ }
        ReminderScheduler.scheduleGlobal(applicationContext, prefs)
    }

    override suspend fun getForegroundInfo(): ForegroundInfo =
        ForegroundInfo(NotificationHelper.FOREGROUND_ID, NotificationHelper.workerNotification(applicationContext))
}
