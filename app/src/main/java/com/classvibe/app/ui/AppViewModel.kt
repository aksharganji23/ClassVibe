package com.classvibe.app.ui

import android.app.Application
import android.content.Context
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.classvibe.app.BuildConfig
import com.classvibe.app.data.AppPrefs
import com.classvibe.app.data.AppSettings
import com.classvibe.app.data.AttendanceRecord
import com.classvibe.app.data.AttendanceStatus
import com.classvibe.app.data.BackupManager
import com.classvibe.app.data.ClassCalendar
import com.classvibe.app.data.ClassSchedule
import com.classvibe.app.data.ClassVibeRepository
import com.classvibe.app.data.CustomMessage
import com.classvibe.app.data.Exam
import com.classvibe.app.data.Holiday
import com.classvibe.app.data.MessageStyle
import com.classvibe.app.data.ThemeMode
import com.classvibe.app.messages.MessageBank
import com.classvibe.app.notifications.NotificationHelper
import com.classvibe.app.notifications.ReminderContent
import com.classvibe.app.notifications.ReminderScheduler
import com.classvibe.app.parser.ClassDraft
import com.classvibe.app.parser.DayParser
import com.classvibe.app.parser.ExamCsvParser
import com.classvibe.app.update.UpdateChecker
import com.classvibe.app.update.UpdateInfo
import com.classvibe.app.update.UpdateWorker
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.LocalDateTime

/** What to put in a share QR. Empty [days] = all days. examFilter = ALL, UPCOMING or an ExamType name. */
data class ShareSelection(
    val classes: Boolean = true,
    val days: Set<Int> = emptySet(),
    val exams: Boolean = true,
    val examFilter: String = "UPCOMING",
    val holidays: Boolean = true,
    val semester: Boolean = true,
    val subjects: Boolean = true,
    val attendance: Boolean = false
)

/** State of the QR scanner + merge preview. */
data class ScanUi(
    val message: String? = null,
    val progress: Pair<Int, Int>? = null,
    val payload: com.classvibe.app.data.SharePayload? = null,
    val plan: com.classvibe.app.data.MergePlan? = null,
    val busy: Boolean = false
)

/** Shared state + actions for Today, Timetable, Exams, Stats and Settings. */
class AppViewModel(app: Application) : AndroidViewModel(app) {
    /** Fire-and-forget coroutine that returns Unit (so actions can be passed as function references). */
    private fun io(
        context: kotlin.coroutines.CoroutineContext = kotlin.coroutines.EmptyCoroutineContext,
        block: suspend kotlinx.coroutines.CoroutineScope.() -> Unit
    ) {
        viewModelScope.launch(context, block = block)
    }


    private val repo = ClassVibeRepository(app)
    private val context: Context get() = getApplication()

    private fun <T> kotlinx.coroutines.flow.Flow<T>.state(initial: T): StateFlow<T> =
        stateIn(viewModelScope, SharingStarted.Eagerly, initial)

    val classes: StateFlow<List<ClassSchedule>> = repo.observeClasses().state(emptyList())
    val exams: StateFlow<List<Exam>> = repo.observeExams().state(emptyList())
    val training: StateFlow<List<com.classvibe.app.data.TrainingDay>> =
        com.classvibe.app.data.AppDatabase.get(app).trainingDao().observeAll().state(emptyList())
    val attendance: StateFlow<List<AttendanceRecord>> = repo.observeAttendance().state(emptyList())
    val holidays: StateFlow<List<Holiday>> = repo.observeHolidays().state(emptyList())
    val customMessages: StateFlow<List<CustomMessage>> = repo.observeCustomMessages().state(emptyList())

    /** null until DataStore has loaded (so we never flash the wrong theme / onboarding). */
    val prefs: StateFlow<AppPrefs?> = AppSettings.flow(app).state<AppPrefs?>(null)

    val availableUpdate: StateFlow<UpdateInfo?> = AppSettings.rawFlow(app)
        .map { raw ->
            // Hide (and forget) an update that is already installed – e.g. right after updating.
            UpdateInfo.fromJson(raw[AppSettings.Keys.AVAILABLE_UPDATE])?.takeIf { UpdateChecker.isNewer(it.tag) }
                ?: run {
                    if (!raw[AppSettings.Keys.AVAILABLE_UPDATE].isNullOrEmpty()) {
                        viewModelScope.launch { AppSettings.update(app) { it[AppSettings.Keys.AVAILABLE_UPDATE] = "" } }
                    }
                    null
                }
        }
        .state<UpdateInfo?>(null)

    /** Ticks every 30 s so status badges and progress bars stay live. */
    val now: StateFlow<LocalDateTime> = flow {
        while (true) {
            emit(LocalDateTime.now())
            delay(30_000)
        }
    }.state(LocalDateTime.now())

    private val _messages = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val messages: SharedFlow<String> = _messages.asSharedFlow()

    private val _recentMessages = MutableStateFlow<List<MessageBank.Logged>>(emptyList())
    val recentMessages: StateFlow<List<MessageBank.Logged>> = _recentMessages.asStateFlow()

    private val _updateStatus = MutableStateFlow<String?>(null)
    val updateStatus: StateFlow<String?> = _updateStatus.asStateFlow()

    val messageCount: Int get() = MessageBank.count(context)

    private fun toast(text: String) { _messages.tryEmit(text) }

    private fun resync() = io(Dispatchers.IO) {
        ReminderScheduler.rescheduleAll(context)
        com.classvibe.app.notifications.NextClassPin.update(context)
    }

    companion object {
        /** Holidays added by the semester calendar start with this (so a re-import replaces only them). */
        const val CAL_TAG = "📅 "
        const val CAL_EXAM_NOTE = "📅 From your semester calendar: "
    }

    // =============================================================== settings

    fun setTheme(mode: ThemeMode) = io { AppSettings.setTheme(context, mode) }

    fun setDockTransparency(value: Int) = io { AppSettings.setDockTransparency(context, value) }
    fun setDockSize(value: Int) = io { AppSettings.setDockSize(context, value) }

    // ---------------- 📢 class-rep broadcast
    private val _incomingUpdate = MutableStateFlow<com.classvibe.app.data.ClassUpdate?>(null)
    /** An update opened from a link/QR, waiting for "Apply". */
    val incomingUpdate: StateFlow<com.classvibe.app.data.ClassUpdate?> = _incomingUpdate.asStateFlow()

    /** Returns true when [text] was a class update (so other handlers can ignore it). */
    fun receiveClassUpdate(text: String?): Boolean {
        val u = text?.let { com.classvibe.app.data.ClassUpdate.parse(it) } ?: return false
        _incomingUpdate.value = u
        return true
    }

    fun dismissIncomingUpdate() { _incomingUpdate.value = null }

    /** Site that relays links to the app, e.g. https://aksharganji23.github.io/ClassVibe */
    val siteBase: String get() {
        val (owner, repo) = BuildConfig.GITHUB_REPO.split("/").let { (it.getOrNull(0) ?: "") to (it.getOrNull(1) ?: "ClassVibe") }
        return "https://${owner.lowercase()}.github.io/$repo"
    }

    fun applyIncomingUpdate() = io {
        val u = _incomingUpdate.value ?: return@io
        _incomingUpdate.value = null
        val p = AppSettings.get(context)
        val c = com.classvibe.app.data.ClassUpdate.match(u, classes.value, p)
        when (u.kind) {
            com.classvibe.app.data.ClassUpdate.Kind.CANCELLED -> {
                if (c == null) { toast("Couldn't find ${u.course} on that day in your timetable"); return@io }
                repo.mark(c, u.date, AttendanceStatus.CANCELLED)
                toast("🚫 ${c.course} marked cancelled – no reminder for it")
            }
            com.classvibe.app.data.ClassUpdate.Kind.ROOM -> {
                if (c == null) { toast("Couldn't find ${u.course} on that day in your timetable"); return@io }
                setRoomForDay(c, u.date, u.room)
            }
            com.classvibe.app.data.ClassUpdate.Kind.NOTE -> {
                val keep = LocalDate.now().minusDays(1).toEpochDay()
                AppSettings.update(context) { prefs ->
                    val cur = (prefs[AppSettings.Keys.ANNOUNCEMENTS] ?: emptySet())
                        .filter { (it.substringBefore('|').toLongOrNull() ?: 0) >= keep }.toSet()
                    prefs[AppSettings.Keys.ANNOUNCEMENTS] = cur + "${u.date.toEpochDay()}|${c?.course ?: u.course}|${u.message.take(200)}"
                }
                toast("📢 Added to your Today screen")
            }
        }
        resync()
    }

    fun dismissAnnouncement(entry: String) = io {
        AppSettings.update(context) { p -> p[AppSettings.Keys.ANNOUNCEMENTS] = (p[AppSettings.Keys.ANNOUNCEMENTS] ?: emptySet()) - entry }
    }

    // ---------------- 👩‍🏫 role & 🌐 language
    fun setRole(teacher: Boolean) = io {
        AppSettings.update(context) {
            it[AppSettings.Keys.ROLE] = if (teacher) "TEACHER" else "STUDENT"
            if (teacher) it[AppSettings.Keys.TRAINING_ASKED] = true // placement training is a student thing
        }
        resync()
    }

    fun setLanguage(code: String) = io { AppSettings.update(context) { it[AppSettings.Keys.LANGUAGE] = code } }

    // ---------------- 🧭 daily helpers
    fun setTravelMinutes(min: Int) = io {
        AppSettings.update(context) { it[AppSettings.Keys.TRAVEL] = min.coerceIn(0, 180) }
        resync()
        toast(if (min > 0) "🚶 You'll get a 'leave now' reminder $min min before your first class" else "Leave-now reminder off")
    }

    fun setVibrateInClass(on: Boolean) = io {
        AppSettings.update(context) { it[AppSettings.Keys.VIBRATE_CLASS] = on }
        resync()
    }

    // ---------------- 🗂️ multiple timetables
    private val _timetables = MutableStateFlow<List<String>>(emptyList())
    val timetables: StateFlow<List<String>> = _timetables.asStateFlow()

    fun refreshTimetables() = io {
        val active = AppSettings.get(context).activeTimetable
        _timetables.value = com.classvibe.app.data.TimetableProfiles.names(context, active)
    }

    fun timetableSize(name: String): Int = com.classvibe.app.data.TimetableProfiles.classCount(context, name)

    fun switchTimetable(target: String) = io {
        val active = AppSettings.get(context).activeTimetable
        com.classvibe.app.data.TimetableProfiles.switchTo(context, active, target.trim())
        com.classvibe.app.notifications.NextClassPin.update(context)
        com.classvibe.app.widget.NowNextWidget.requestUpdate(context)
        refreshTimetables()
        toast("🗂️ Switched to \"${target.trim()}\"" + if (classes.value.isEmpty()) " – import its classes" else "")
    }

    fun renameTimetable(from: String, to: String) = io {
        val p = AppSettings.get(context)
        if (to.isBlank()) return@io
        if (from == p.activeTimetable) AppSettings.update(context) { it[AppSettings.Keys.ACTIVE_TIMETABLE] = to.trim() }
        else com.classvibe.app.data.TimetableProfiles.rename(context, from, to.trim())
        refreshTimetables()
    }

    fun deleteTimetable(name: String) = io {
        if (name == AppSettings.get(context).activeTimetable) { toast("Switch to another timetable first"); return@io }
        com.classvibe.app.data.TimetableProfiles.delete(context, name)
        refreshTimetables()
        toast("Deleted \"$name\"")
    }

    fun refreshPin() = io { com.classvibe.app.notifications.NextClassPin.update(context) }

    fun setPinNextClass(on: Boolean) = io {
        AppSettings.update(context) { it[AppSettings.Keys.PIN_NEXT] = on }
        com.classvibe.app.notifications.NextClassPin.update(context)
        ReminderScheduler.rescheduleAll(context)
    }

    /** 📍 Room changed for one day only (null/blank = back to the usual room). */
    fun setRoomForDay(c: ClassSchedule, date: LocalDate, room: String?) = io {
        val key = "${date.toEpochDay()}:${c.id}"
        val today = LocalDate.now().toEpochDay()
        AppSettings.update(context) { p ->
            val cur = (p[AppSettings.Keys.ROOM_OVERRIDES] ?: emptySet())
                .filter { !it.startsWith("$key=") && (it.substringBefore(':').toLongOrNull() ?: 0) >= today - 1 }
                .toSet()
            p[AppSettings.Keys.ROOM_OVERRIDES] = if (room.isNullOrBlank()) cur else cur + "$key=${room.trim()}"
        }
        com.classvibe.app.notifications.NextClassPin.update(context)
        com.classvibe.app.widget.NowNextWidget.requestUpdate(context)
        toast(if (room.isNullOrBlank()) "Room back to ${c.room.ifBlank { "the usual one" }}" else "📍 ${c.course} is in ${room.trim()} today – reminders updated")
    }

    // =============================================================== placement training

    private val trainingDao get() = com.classvibe.app.data.AppDatabase.get(context).trainingDao()

    /** Turn training on/off. First time on: the default training calendar is added. */
    fun setTrainingEnabled(enabled: Boolean) = io {
        AppSettings.update(context) {
            it[AppSettings.Keys.TRAINING] = enabled
            it[AppSettings.Keys.TRAINING_ASKED] = true
        }
        if (enabled && trainingDao.getAll().isEmpty()) trainingDao.insertAll(com.classvibe.app.data.DefaultTraining.days())
        val p = AppSettings.get(context)
        trainingDao.getAll().forEach {
            if (enabled) com.classvibe.app.notifications.ReminderScheduler.scheduleTraining(context, it, p)
            else com.classvibe.app.notifications.ReminderScheduler.cancelTraining(context, it.id)
        }
        toast(if (enabled) "🎯 Placement training added – ${trainingDao.getAll().size} days" else "Training tab hidden (your days are kept)")
    }

    // =============================================================== 📅 semester calendar

    data class CalendarImportUi(
        val busy: Boolean = false,
        val progress: String? = null,
        val error: String? = null,
        val table: com.classvibe.app.data.CalTable? = null,
        val audience: Int? = null,
        val days: List<com.classvibe.app.data.CalDay> = emptyList()
    )

    private val _calendarUi = MutableStateFlow(CalendarImportUi())
    val calendarUi: StateFlow<CalendarImportUi> = _calendarUi.asStateFlow()

    private val _savedCalendar = MutableStateFlow(com.classvibe.app.data.CalendarStore.load(app)?.days ?: emptyList())
    /** The imported calendar (empty when none). */
    val savedCalendar: StateFlow<List<com.classvibe.app.data.CalDay>> = _savedCalendar.asStateFlow()

    /** null = idle, "sending", "sent", "queued" (offline – sends later), "error:<msg>" */
    private val _feedbackState = MutableStateFlow<String?>(null)
    val feedbackState: StateFlow<String?> = _feedbackState.asStateFlow()

    fun resetFeedback() { _feedbackState.value = null }

    /** Sends right away and confirms Google saved it; if there's no internet it waits in the background. */
    fun sendFeedback(json: String) {
        if (_feedbackState.value == "sending") return
        _feedbackState.value = "sending"
        viewModelScope.launch(Dispatchers.IO) {
            val ok = try { com.classvibe.app.feedback.Feedback.post(json) } catch (e: java.io.IOException) { null } catch (e: Exception) { false }
            _feedbackState.value = when (ok) {
                true -> "sent"
                null -> { com.classvibe.app.feedback.Feedback.enqueue(context, json); "queued" }
                false -> "error:The feedback sheet didn't accept it. Please try again in a minute."
            }
        }
    }

    fun dismissCalendarQuestion() = io { AppSettings.update(context) { it[AppSettings.Keys.CAL_ASKED] = true } }

    /** Opens the review screen with the saved calendar (to change the audience or fix a day). */
    fun editSavedCalendar() {
        val saved = com.classvibe.app.data.CalendarStore.load(context) ?: return
        val table = com.classvibe.app.data.CalTable(saved.headers, saved.rows)
        _calendarUi.value = CalendarImportUi(table = table, audience = saved.audience, days = saved.days)
    }

    fun readCalendar(uri: android.net.Uri) = io {
        _calendarUi.value = CalendarImportUi(busy = true, progress = "Opening the file…")
        try {
            runCatching { com.classvibe.app.data.CalendarStore.keepPending(context, uri) }
            val table = com.classvibe.app.data.CalendarReader.read(context, uri) { msg ->
                _calendarUi.value = _calendarUi.value.copy(progress = msg)
            }
            val audience = table.defaultStudentAudience()
            val days = com.classvibe.app.data.CalendarClassifier.classifyTable(table, audience)
            _calendarUi.value = CalendarImportUi(table = table, audience = audience, days = days)
        } catch (e: com.classvibe.app.data.CalendarReader.Unreadable) {
            _calendarUi.value = CalendarImportUi(error = e.message)
        } catch (e: Exception) {
            _calendarUi.value = CalendarImportUi(error = "Couldn't read that calendar (${e.message ?: e.javaClass.simpleName}). Try the PDF, an .xlsx/.csv or a clearer photo.")
        }
    }

    /** "For UG Students" / "UG/PG Final Year" / … – re-reads every day for that group. */
    fun setCalendarAudience(index: Int?) {
        val ui = _calendarUi.value
        val table = ui.table ?: return
        _calendarUi.value = ui.copy(audience = index, days = com.classvibe.app.data.CalendarClassifier.classifyTable(table, index))
    }

    fun editCalendarDay(day: com.classvibe.app.data.CalDay) {
        val ui = _calendarUi.value
        _calendarUi.value = ui.copy(days = ui.days.map { if (it.date == day.date) day.copy(confidence = 2) else it })
    }

    fun closeCalendarImport() { _calendarUi.value = CalendarImportUi() }

    fun saveCalendar() = io {
        val ui = _calendarUi.value
        val table = ui.table ?: return@io
        com.classvibe.app.data.CalendarStore.save(context, table, ui.audience, ui.days)
        com.classvibe.app.data.CalendarStore.commitOriginal(context)
        val summary = applyCalendar(ui.days, table)
        _savedCalendar.value = ui.days
        _calendarUi.value = CalendarImportUi()
        toast("📅 Semester calendar saved – $summary")
    }

    fun removeCalendar() = io {
        val db = com.classvibe.app.data.AppDatabase.get(context)
        db.holidayDao().getAll().filter { it.label.startsWith(CAL_TAG) }.forEach { db.holidayDao().delete(it) }
        db.examDao().getAll().filter { it.notes.startsWith(CAL_EXAM_NOTE) }.forEach { repo.deleteExam(it) }
        AppSettings.update(context) {
            it.remove(AppSettings.Keys.DAY_SWAPS); it.remove(AppSettings.Keys.NO_CLASS_WINDOWS); it[AppSettings.Keys.CAL_SUMMARY] = ""
        }
        com.classvibe.app.data.CalendarStore.clear(context)
        _savedCalendar.value = emptyList()
        resync()
        toast("Semester calendar removed")
    }

    /** Turns the reviewed days into holidays, exam periods, semester dates, swaps and no-class windows. */
    private suspend fun applyCalendar(days: List<com.classvibe.app.data.CalDay>, table: com.classvibe.app.data.CalTable): String {
        val db = com.classvibe.app.data.AppDatabase.get(context)
        val classWeekdays = db.scheduleDao().getAll().map { it.dayOfWeek }.toSet().ifEmpty { setOf(1, 2, 3, 4, 5) }
        val plan = com.classvibe.app.data.CalendarPlan.build(days, classWeekdays)

        // Replace what an earlier import added – never touch the student's own holidays/exams.
        db.holidayDao().getAll().filter { it.label.startsWith(CAL_TAG) }.forEach { db.holidayDao().delete(it) }
        db.holidayDao().insertAll(plan.holidays.map { h ->
            Holiday(startEpochDay = h.from.toEpochDay(), endEpochDay = h.to.toEpochDay(), label = CAL_TAG + h.label)
        })
        db.examDao().getAll().filter { it.notes.startsWith(CAL_EXAM_NOTE) }.forEach { repo.deleteExam(it) }
        val today = LocalDate.now()
        val ownExams = db.examDao().getAll()
        plan.exams.filter { it.kind != com.classvibe.app.data.CalKind.EXAM_SUPPLY && !it.to.isBefore(today) }.forEach { period ->
            val type = when (period.kind) {
                com.classvibe.app.data.CalKind.EXAM_MID -> com.classvibe.app.data.ExamType.MID
                com.classvibe.app.data.CalKind.EXAM_LAB -> com.classvibe.app.data.ExamType.LAB
                else -> com.classvibe.app.data.ExamType.SEMESTER
            }
            // Skip if the student already added subject-wise exams of this type in that period.
            val covered = ownExams.any { e -> e.examType == type && !e.date.isBefore(period.from) && !e.date.isAfter(period.to) }
            if (!covered) db.examDao().insert(
                Exam(
                    type = type.name, customType = "", course = period.label,
                    epochDay = period.from.toEpochDay(), timeMinutes = 9 * 60 + 30, room = "", instructor = "",
                    notes = CAL_EXAM_NOTE + com.classvibe.app.data.CalendarPlan.rangeText(period.from, period.to) +
                        ". Add each subject's exact date & time in Exams for subject-wise reminders.",
                    createdEpochDay = today.toEpochDay()
                )
            )
        }
        val summary = listOfNotNull(
            plan.semesterStart?.let { s -> plan.semesterEnd?.let { e -> com.classvibe.app.data.CalendarPlan.rangeText(s, e) } },
            "${plan.classDays} class days",
            "${plan.holidays.count { !it.label.contains("exam", true) && !it.label.startsWith("Weekend") }} holidays",
            if (plan.exams.isNotEmpty()) "${plan.exams.count { it.kind != com.classvibe.app.data.CalKind.EXAM_SUPPLY }} exam periods" else null
        ).joinToString(" · ")
        AppSettings.update(context) { p ->
            plan.semesterStart?.let { p[AppSettings.Keys.SEM_START] = it.toEpochDay() }
            plan.semesterEnd?.let { p[AppSettings.Keys.SEM_END] = it.toEpochDay() }
            p[AppSettings.Keys.DAY_SWAPS] = plan.swaps.map { (d, w) -> "$d:$w" }.toSet()
            p[AppSettings.Keys.NO_CLASS_WINDOWS] = plan.windows.map { (d, ws) -> "$d:" + ws.joinToString(",") { "${it.first}-${it.last + 1}" } }.toSet()
            p[AppSettings.Keys.CAL_SUMMARY] = summary
            p[AppSettings.Keys.CAL_ASKED] = true
        }
        ReminderScheduler.rescheduleAll(context)
        return summary
    }

    fun dismissTrainingQuestion() = io { AppSettings.update(context) { it[AppSettings.Keys.TRAINING_ASKED] = true } }

    fun saveTrainingDay(day: com.classvibe.app.data.TrainingDay) = io {
        val id = trainingDao.upsert(day)
        val saved = trainingDao.getById(if (day.id == 0L) id else day.id) ?: return@io
        com.classvibe.app.notifications.ReminderScheduler.scheduleTraining(context, saved)
    }

    fun deleteTrainingDay(day: com.classvibe.app.data.TrainingDay) = io {
        com.classvibe.app.notifications.ReminderScheduler.cancelTraining(context, day.id)
        trainingDao.delete(day)
    }

    fun markTraining(day: com.classvibe.app.data.TrainingDay, status: String) = io {
        trainingDao.upsert(day.copy(status = if (day.status == status) "" else status))
    }

    /** Replace all training days with the default calendar (keeps the chosen times). */
    fun resetTrainingDefaults() = io {
        val old = trainingDao.getAll()
        old.forEach { com.classvibe.app.notifications.ReminderScheduler.cancelTraining(context, it.id) }
        val start = old.firstOrNull()?.startMinutes ?: com.classvibe.app.data.DefaultTraining.DEFAULT_START
        val end = old.firstOrNull()?.endMinutes ?: com.classvibe.app.data.DefaultTraining.DEFAULT_END
        trainingDao.deleteAll()
        trainingDao.insertAll(com.classvibe.app.data.DefaultTraining.days(start, end))
        com.classvibe.app.notifications.ReminderScheduler.rescheduleTraining(context)
        toast("Default training dates restored")
    }

    /** Same start/end time for every training day. */
    fun setTrainingTimes(start: Int, end: Int) = io {
        trainingDao.getAll().forEach { trainingDao.upsert(it.copy(startMinutes = start, endMinutes = end)) }
        com.classvibe.app.notifications.ReminderScheduler.rescheduleTraining(context)
    }

    fun setTrainingReminders(eveningMinutes: Int, leadMinutes: Int) = io {
        AppSettings.update(context) {
            it[AppSettings.Keys.TRAINING_EVENING] = eveningMinutes
            it[AppSettings.Keys.TRAINING_LEAD] = leadMinutes
        }
        com.classvibe.app.notifications.ReminderScheduler.rescheduleTraining(context)
    }

    fun toggleLead(lead: Int) = io {
        val current = AppSettings.get(context).leadMinutes
        val updated = if (lead in current) current - lead else current + lead
        AppSettings.setLeads(context, updated)
        resync()
    }

    private fun setBool(key: androidx.datastore.preferences.core.Preferences.Key<Boolean>, value: Boolean, reschedule: Boolean = true) =
        io {
            AppSettings.update(context) { it[key] = value }
            if (reschedule) resync()
        }

    private fun setInt(key: androidx.datastore.preferences.core.Preferences.Key<Int>, value: Int, reschedule: Boolean = true) =
        io {
            AppSettings.update(context) { it[key] = value }
            if (reschedule) resync()
        }

    fun setRemindersEnabled(v: Boolean) = setBool(AppSettings.Keys.REMINDERS, v)
    fun setClassEndNudge(v: Boolean) = setBool(AppSettings.Keys.CLASS_END, v)
    fun setMorningSummary(v: Boolean) = setBool(AppSettings.Keys.MORNING, v)
    fun setMorningTime(min: Int) = setInt(AppSettings.Keys.MORNING_TIME, min)
    fun setExamReminders(v: Boolean) = setBool(AppSettings.Keys.EXAMS, v)
    fun setExamCountdownTime(min: Int) = setInt(AppSettings.Keys.EXAM_COUNTDOWN_TIME, min)
    fun setExamEveningTime(min: Int) = setInt(AppSettings.Keys.EXAM_EVENING_TIME, min)
    fun setWeekendPrep(v: Boolean) = setBool(AppSettings.Keys.WEEKEND, v)
    fun setWeekendMorning(min: Int) = setInt(AppSettings.Keys.WEEKEND_MORNING, min)
    fun setWeekendEvening(min: Int) = setInt(AppSettings.Keys.WEEKEND_EVENING, min)
    fun setWeekendLookahead(weeks: Int) = setInt(AppSettings.Keys.WEEKEND_LOOKAHEAD, weeks.coerceIn(1, 2))
    fun setWeekendNoExamMessage(v: Boolean) = setBool(AppSettings.Keys.WEEKEND_NO_EXAM, v, reschedule = false)
    fun setBetaUpdates(v: Boolean) = setBool(AppSettings.Keys.BETA, v, reschedule = false)

    fun setUpdateChecks(v: Boolean) = io {
        AppSettings.update(context) { it[AppSettings.Keys.UPDATES] = v }
        if (v) UpdateWorker.schedule(context) else UpdateWorker.cancel(context)
    }

    fun setStyle(style: MessageStyle) = io {
        AppSettings.update(context) { it[AppSettings.Keys.STYLE] = style.name }
    }

    fun toggleExamType(typeName: String) = io {
        AppSettings.update(context) { p ->
            val cur = p[AppSettings.Keys.EXAM_DISABLED_TYPES] ?: emptySet()
            p[AppSettings.Keys.EXAM_DISABLED_TYPES] = if (typeName in cur) cur - typeName else cur + typeName
        }
        resync()
    }

    fun toggleWeekendDay(day: Int) = io {
        AppSettings.update(context) { p ->
            val cur = p[AppSettings.Keys.WEEKEND_DAYS] ?: setOf("6", "7")
            val key = day.toString()
            p[AppSettings.Keys.WEEKEND_DAYS] = if (key in cur) cur - key else cur + key
        }
        resync()
    }

    fun setSemesterStart(date: LocalDate?) = io {
        AppSettings.update(context) { p ->
            val day = date?.toEpochDay()
            if (day == null) p.remove(AppSettings.Keys.SEM_START)
            if (day != null) p[AppSettings.Keys.SEM_START] = day
        }
        resync()
    }

    fun setSemesterEnd(date: LocalDate?) = io {
        AppSettings.update(context) { p ->
            val day = date?.toEpochDay()
            if (day == null) p.remove(AppSettings.Keys.SEM_END)
            if (day != null) p[AppSettings.Keys.SEM_END] = day
        }
        resync()
    }

    fun markWhatsNewSeen() = io {
        AppSettings.update(context) { it[AppSettings.Keys.LAST_SEEN_VERSION] = BuildConfig.VERSION_CODE }
    }

    // =============================================================== 📝 exam timetable (date sheet)

    data class ExamTimetableUi(
        val busy: Boolean = false,
        val progress: String? = null,
        val error: String? = null,
        val rows: List<com.classvibe.app.data.ExamDraftRow> = emptyList(),
        val type: com.classvibe.app.data.ExamType = com.classvibe.app.data.ExamType.SEMESTER,
        val loaded: Boolean = false
    )

    private val _examTt = MutableStateFlow(ExamTimetableUi())
    val examTimetable: StateFlow<ExamTimetableUi> = _examTt.asStateFlow()

    /** Opens the exam-timetable screen, pre-set to the exam type of the coming exam period. */
    fun startExamTimetable(type: com.classvibe.app.data.ExamType) {
        _examTt.value = ExamTimetableUi(type = type)
    }

    fun readExamTimetable(uri: android.net.Uri) = io {
        val type = _examTt.value.type
        _examTt.value = ExamTimetableUi(busy = true, progress = "Opening the exam timetable…", type = type)
        try {
            val table = com.classvibe.app.data.CalendarReader.read(context, uri) { msg -> _examTt.value = _examTt.value.copy(progress = msg) }
            val mine = (classes.value.map { it.course } + (prefs.value?.customSubjects ?: emptySet())).distinct()
            val rows = com.classvibe.app.data.ExamTimetable.drafts(table, mine, type.defaultDuration.takeIf { it > 0 } ?: 180)
            _examTt.value = if (rows.isEmpty()) ExamTimetableUi(error = "Couldn't find dates with subjects in that file. Try the PDF or a clearer photo.", type = type)
            else ExamTimetableUi(rows = rows, type = type, loaded = true)
        } catch (e: com.classvibe.app.data.CalendarReader.Unreadable) {
            _examTt.value = ExamTimetableUi(error = e.message, type = type)
        } catch (e: Exception) {
            _examTt.value = ExamTimetableUi(error = "Couldn't read that file (${e.message ?: e.javaClass.simpleName}).", type = type)
        }
    }

    fun updateExamDraft(index: Int, row: com.classvibe.app.data.ExamDraftRow) {
        val ui = _examTt.value
        _examTt.value = ui.copy(rows = ui.rows.mapIndexed { i, r -> if (i == index) row else r })
    }

    fun setExamTimetableType(type: com.classvibe.app.data.ExamType) { _examTt.value = _examTt.value.copy(type = type) }

    fun closeExamTimetable() { _examTt.value = ExamTimetableUi() }

    fun saveExamTimetable() = io {
        val ui = _examTt.value
        val picked = ui.rows.filter { it.selected }
        if (picked.isEmpty()) { toast("Tick at least one exam"); return@io }
        val db = com.classvibe.app.data.AppDatabase.get(context)
        val first = picked.minOf { it.date }; val last = picked.maxOf { it.date }
        // The general "End-Term Exams" entry from the semester calendar is replaced by the real ones.
        db.examDao().getAll().filter { e ->
            e.notes.startsWith(CAL_EXAM_NOTE) && e.examType == ui.type && !e.date.isAfter(last.plusDays(7)) && !e.date.isBefore(first.minusDays(10))
        }.forEach { repo.deleteExam(it) }
        val existing = db.examDao().getAll()
        val today = LocalDate.now()
        val new = picked.filter { r -> existing.none { it.course.equals(r.course, true) && it.epochDay == r.date.toEpochDay() } }.map { r ->
            Exam(
                type = ui.type.name, customType = "", course = r.course, epochDay = r.date.toEpochDay(),
                timeMinutes = r.timeMinutes, room = "", instructor = "", notes = "📝 From the exam timetable",
                createdEpochDay = today.toEpochDay(), durationMinutes = r.durationMinutes
            )
        }
        repo.saveExams(new)
        new.forEach { AppSettings.addCustomSubjectIfNew(context, it.course, classes.value.map { c -> c.course }) }
        _examTt.value = ExamTimetableUi()
        toast("📝 ${new.size} exam(s) added – reminders are set" + if (picked.size > new.size) " (${picked.size - new.size} already there)" else "")
    }

    fun dismissCalendarQuestion() = io { AppSettings.update(context) { it[AppSettings.Keys.CAL_ASKED] = true } }

    /** Opens the review screen with the saved calendar (to change the audience or fix a day). */
    fun editSavedCalendar() {
        val saved = com.classvibe.app.data.CalendarStore.load(context) ?: return
        val table = com.classvibe.app.data.CalTable(saved.headers, saved.rows)
        _calendarUi.value = CalendarImportUi(table = table, audience = saved.audience, days = saved.days)
    }

    fun readCalendar(uri: android.net.Uri) = io {
        _calendarUi.value = CalendarImportUi(busy = true, progress = "Opening the file…")
        try {
            runCatching { com.classvibe.app.data.CalendarStore.keepPending(context, uri) }
            val table = com.classvibe.app.data.CalendarReader.read(context, uri) { msg ->
                _calendarUi.value = _calendarUi.value.copy(progress = msg)
            }
            val audience = table.defaultStudentAudience()
            val days = com.classvibe.app.data.CalendarClassifier.classifyTable(table, audience)
            _calendarUi.value = CalendarImportUi(table = table, audience = audience, days = days)
        } catch (e: com.classvibe.app.data.CalendarReader.Unreadable) {
            _calendarUi.value = CalendarImportUi(error = e.message)
        } catch (e: Exception) {
            _calendarUi.value = CalendarImportUi(error = "Couldn't read that calendar (${e.message ?: e.javaClass.simpleName}). Try the PDF, an .xlsx/.csv or a clearer photo.")
        }
    }

    /** "For UG Students" / "UG/PG Final Year" / … – re-reads every day for that group. */
    fun setCalendarAudience(index: Int?) {
        val ui = _calendarUi.value
        val table = ui.table ?: return
        _calendarUi.value = ui.copy(audience = index, days = com.classvibe.app.data.CalendarClassifier.classifyTable(table, index))
    }

    fun editCalendarDay(day: com.classvibe.app.data.CalDay) {
        val ui = _calendarUi.value
        _calendarUi.value = ui.copy(days = ui.days.map { if (it.date == day.date) day.copy(confidence = 2) else it })
    }

    fun closeCalendarImport() { _calendarUi.value = CalendarImportUi() }

    fun saveCalendar() = io {
        val ui = _calendarUi.value
        val table = ui.table ?: return@io
        com.classvibe.app.data.CalendarStore.save(context, table, ui.audience, ui.days)
        com.classvibe.app.data.CalendarStore.commitOriginal(context)
        val summary = applyCalendar(ui.days, table)
        _savedCalendar.value = ui.days
        _calendarUi.value = CalendarImportUi()
        toast("📅 Semester calendar saved – $summary")
    }

    fun removeCalendar() = io {
        val db = com.classvibe.app.data.AppDatabase.get(context)
        db.holidayDao().getAll().filter { it.label.startsWith(CAL_TAG) }.forEach { db.holidayDao().delete(it) }
        db.examDao().getAll().filter { it.notes.startsWith(CAL_EXAM_NOTE) }.forEach { repo.deleteExam(it) }
        AppSettings.update(context) {
            it.remove(AppSettings.Keys.DAY_SWAPS); it.remove(AppSettings.Keys.NO_CLASS_WINDOWS); it[AppSettings.Keys.CAL_SUMMARY] = ""
        }
        com.classvibe.app.data.CalendarStore.clear(context)
        _savedCalendar.value = emptyList()
        resync()
        toast("Semester calendar removed")
    }

    /** Turns the reviewed days into holidays, exam periods, semester dates, swaps and no-class windows. */
    private suspend fun applyCalendar(days: List<com.classvibe.app.data.CalDay>, table: com.classvibe.app.data.CalTable): String {
        val db = com.classvibe.app.data.AppDatabase.get(context)
        val classWeekdays = db.scheduleDao().getAll().map { it.dayOfWeek }.toSet().ifEmpty { setOf(1, 2, 3, 4, 5) }
        val plan = com.classvibe.app.data.CalendarPlan.build(days, classWeekdays)

        // Replace what an earlier import added – never touch the student's own holidays/exams.
        db.holidayDao().getAll().filter { it.label.startsWith(CAL_TAG) }.forEach { db.holidayDao().delete(it) }
        db.holidayDao().insertAll(plan.holidays.map { h ->
            Holiday(startEpochDay = h.from.toEpochDay(), endEpochDay = h.to.toEpochDay(), label = CAL_TAG + h.label)
        })
        db.examDao().getAll().filter { it.notes.startsWith(CAL_EXAM_NOTE) }.forEach { repo.deleteExam(it) }
        val today = LocalDate.now()
        val ownExams = db.examDao().getAll()
        plan.exams.filter { it.kind != com.classvibe.app.data.CalKind.EXAM_SUPPLY && !it.to.isBefore(today) }.forEach { period ->
            val type = when (period.kind) {
                com.classvibe.app.data.CalKind.EXAM_MID -> com.classvibe.app.data.ExamType.MID
                com.classvibe.app.data.CalKind.EXAM_LAB -> com.classvibe.app.data.ExamType.LAB
                else -> com.classvibe.app.data.ExamType.SEMESTER
            }
            // Skip if the student already added subject-wise exams of this type in that period.
            val covered = ownExams.any { e -> e.examType == type && !e.date.isBefore(period.from) && !e.date.isAfter(period.to) }
            if (!covered) db.examDao().insert(
                Exam(
                    type = type.name, customType = "", course = period.label,
                    epochDay = period.from.toEpochDay(), timeMinutes = 9 * 60 + 30, room = "", instructor = "",
                    notes = CAL_EXAM_NOTE + com.classvibe.app.data.CalendarPlan.rangeText(period.from, period.to) +
                        ". Add each subject's exact date & time in Exams for subject-wise reminders.",
                    createdEpochDay = today.toEpochDay()
                )
            )
        }
        val summary = listOfNotNull(
            plan.semesterStart?.let { s -> plan.semesterEnd?.let { e -> com.classvibe.app.data.CalendarPlan.rangeText(s, e) } },
            "${plan.classDays} class days",
            "${plan.holidays.count { !it.label.contains("exam", true) && !it.label.startsWith("Weekend") }} holidays",
            if (plan.exams.isNotEmpty()) "${plan.exams.count { it.kind != com.classvibe.app.data.CalKind.EXAM_SUPPLY }} exam periods" else null
        ).joinToString(" · ")
        AppSettings.update(context) { p ->
            plan.semesterStart?.let { p[AppSettings.Keys.SEM_START] = it.toEpochDay() }
            plan.semesterEnd?.let { p[AppSettings.Keys.SEM_END] = it.toEpochDay() }
            p[AppSettings.Keys.DAY_SWAPS] = plan.swaps.map { (d, w) -> "$d:$w" }.toSet()
            p[AppSettings.Keys.NO_CLASS_WINDOWS] = plan.windows.map { (d, ws) -> "$d:" + ws.joinToString(",") { "${it.first}-${it.last + 1}" } }.toSet()
            p[AppSettings.Keys.CAL_SUMMARY] = summary
            p[AppSettings.Keys.CAL_ASKED] = true
        }
        ReminderScheduler.rescheduleAll(context)
        return summary
    }

    fun dismissTrainingQuestion() = io { AppSettings.update(context) { it[AppSettings.Keys.TRAINING_ASKED] = true } }

    fun saveTrainingDay(day: com.classvibe.app.data.TrainingDay) = io {
        val id = trainingDao.upsert(day)
        val saved = trainingDao.getById(if (day.id == 0L) id else day.id) ?: return@io
        com.classvibe.app.notifications.ReminderScheduler.scheduleTraining(context, saved)
    }

    fun deleteTrainingDay(day: com.classvibe.app.data.TrainingDay) = io {
        com.classvibe.app.notifications.ReminderScheduler.cancelTraining(context, day.id)
        trainingDao.delete(day)
    }

    fun markTraining(day: com.classvibe.app.data.TrainingDay, status: String) = io {
        trainingDao.upsert(day.copy(status = if (day.status == status) "" else status))
    }

    /** Replace all training days with the default calendar (keeps the chosen times). */
    fun resetTrainingDefaults() = io {
        val old = trainingDao.getAll()
        old.forEach { com.classvibe.app.notifications.ReminderScheduler.cancelTraining(context, it.id) }
        val start = old.firstOrNull()?.startMinutes ?: com.classvibe.app.data.DefaultTraining.DEFAULT_START
        val end = old.firstOrNull()?.endMinutes ?: com.classvibe.app.data.DefaultTraining.DEFAULT_END
        trainingDao.deleteAll()
        trainingDao.insertAll(com.classvibe.app.data.DefaultTraining.days(start, end))
        com.classvibe.app.notifications.ReminderScheduler.rescheduleTraining(context)
        toast("Default training dates restored")
    }

    /** Same start/end time for every training day. */
    fun setTrainingTimes(start: Int, end: Int) = io {
        trainingDao.getAll().forEach { trainingDao.upsert(it.copy(startMinutes = start, endMinutes = end)) }
        com.classvibe.app.notifications.ReminderScheduler.rescheduleTraining(context)
    }

    fun setTrainingReminders(eveningMinutes: Int, leadMinutes: Int) = io {
        AppSettings.update(context) {
            it[AppSettings.Keys.TRAINING_EVENING] = eveningMinutes
            it[AppSettings.Keys.TRAINING_LEAD] = leadMinutes
        }
        com.classvibe.app.notifications.ReminderScheduler.rescheduleTraining(context)
    }

    fun toggleLead(lead: Int) = io {
        val current = AppSettings.get(context).leadMinutes
        val updated = if (lead in current) current - lead else current + lead
        AppSettings.setLeads(context, updated)
        resync()
    }

    private fun setBool(key: androidx.datastore.preferences.core.Preferences.Key<Boolean>, value: Boolean, reschedule: Boolean = true) =
        io {
            AppSettings.update(context) { it[key] = value }
            if (reschedule) resync()
        }

    private fun setInt(key: androidx.datastore.preferences.core.Preferences.Key<Int>, value: Int, reschedule: Boolean = true) =
        io {
            AppSettings.update(context) { it[key] = value }
            if (reschedule) resync()
        }

    fun setRemindersEnabled(v: Boolean) = setBool(AppSettings.Keys.REMINDERS, v)
    fun setClassEndNudge(v: Boolean) = setBool(AppSettings.Keys.CLASS_END, v)
    fun setMorningSummary(v: Boolean) = setBool(AppSettings.Keys.MORNING, v)
    fun setMorningTime(min: Int) = setInt(AppSettings.Keys.MORNING_TIME, min)
    fun setExamReminders(v: Boolean) = setBool(AppSettings.Keys.EXAMS, v)
    fun setExamCountdownTime(min: Int) = setInt(AppSettings.Keys.EXAM_COUNTDOWN_TIME, min)
    fun setExamEveningTime(min: Int) = setInt(AppSettings.Keys.EXAM_EVENING_TIME, min)
    fun setWeekendPrep(v: Boolean) = setBool(AppSettings.Keys.WEEKEND, v)
    fun setWeekendMorning(min: Int) = setInt(AppSettings.Keys.WEEKEND_MORNING, min)
    fun setWeekendEvening(min: Int) = setInt(AppSettings.Keys.WEEKEND_EVENING, min)
    fun setWeekendLookahead(weeks: Int) = setInt(AppSettings.Keys.WEEKEND_LOOKAHEAD, weeks.coerceIn(1, 2))
    fun setWeekendNoExamMessage(v: Boolean) = setBool(AppSettings.Keys.WEEKEND_NO_EXAM, v, reschedule = false)
    fun setBetaUpdates(v: Boolean) = setBool(AppSettings.Keys.BETA, v, reschedule = false)

    fun setUpdateChecks(v: Boolean) = io {
        AppSettings.update(context) { it[AppSettings.Keys.UPDATES] = v }
        if (v) UpdateWorker.schedule(context) else UpdateWorker.cancel(context)
    }

    fun setStyle(style: MessageStyle) = io {
        AppSettings.update(context) { it[AppSettings.Keys.STYLE] = style.name }
    }

    fun toggleExamType(typeName: String) = io {
        AppSettings.update(context) { p ->
            val cur = p[AppSettings.Keys.EXAM_DISABLED_TYPES] ?: emptySet()
            p[AppSettings.Keys.EXAM_DISABLED_TYPES] = if (typeName in cur) cur - typeName else cur + typeName
        }
        resync()
    }

    fun toggleWeekendDay(day: Int) = io {
        AppSettings.update(context) { p ->
            val cur = p[AppSettings.Keys.WEEKEND_DAYS] ?: setOf("6", "7")
            val key = day.toString()
            p[AppSettings.Keys.WEEKEND_DAYS] = if (key in cur) cur - key else cur + key
        }
        resync()
    }

    fun setSemesterStart(date: LocalDate?) = io {
        AppSettings.update(context) { p ->
            val day = date?.toEpochDay()
            if (day == null) p.remove(AppSettings.Keys.SEM_START)
            if (day != null) p[AppSettings.Keys.SEM_START] = day
        }
        resync()
    }

    fun setSemesterEnd(date: LocalDate?) = io {
        AppSettings.update(context) { p ->
            val day = date?.toEpochDay()
            if (day == null) p.remove(AppSettings.Keys.SEM_END)
            if (day != null) p[AppSettings.Keys.SEM_END] = day
        }
        resync()
    }

    fun markWhatsNewSeen() = io {
        AppSettings.update(context) { it[AppSettings.Keys.LAST_SEEN_VERSION] = BuildConfig.VERSION_CODE }
    }

    // =============================================================== timetable

    fun saveEdit(draft: ClassDraft) = io {
        val entity = draft.toEntityOrNull()
        if (entity == null) { toast("Please fix the highlighted fields ✏️"); return@io }
        repo.updateClass(entity)
        toast("Updated ${entity.course} ✅")
    }

    fun deleteClass(c: ClassSchedule) = io {
        repo.deleteClass(c)
        toast("Deleted ${c.course} 🗑️")
    }

    fun clearTimetable() = io { repo.clearTimetable(); toast("Timetable cleared") }

    /** Stats → ✏️ Edit: attendance from before using the app. held = 0 removes it. */
    fun setAttendanceBaseline(course: String, attended: Int, held: Int) = io {
        val b = if (held <= 0) null else com.classvibe.app.data.AttendanceBaseline(course, attended.coerceIn(0, held), held)
        AppSettings.setAttendanceBaseline(context, course, b)
        toast(if (b == null) "Starting numbers removed" else "Saved: ${b.attended}/${b.held} before ClassVibe 👍")
    }

    /** Fix a single mark: change ✅ ↔ ❌ (or 🚫), or remove it (status = null). */
    fun fixMark(record: com.classvibe.app.data.AttendanceRecord, status: AttendanceStatus?) = io {
        val dao = com.classvibe.app.data.AppDatabase.get(context).attendanceDao()
        if (status == null) dao.deleteById(record.id) else dao.upsert(record.copy(status = status.name))
    }

    fun mark(c: ClassSchedule, date: LocalDate, status: AttendanceStatus?) = io {
        repo.mark(c, date, status)
        when (status) {
            AttendanceStatus.CANCELLED -> toast("Marked as cancelled – no reminders for it today 🚫")
            AttendanceStatus.ATTENDED -> toast("Nice! Attendance marked ✅")
            AttendanceStatus.MISSED -> toast("Marked as missed. Next time! 💪")
            null -> toast("Mark cleared")
        }
    }

    // =============================================================== exams

    fun saveExam(exam: Exam, quiet: Boolean = false) = io {
        repo.saveExam(exam)
        AppSettings.addCustomSubjectIfNew(context, exam.course, classes.value.map { it.course })
        if (!quiet) toast("${exam.examType.emoji} ${exam.typeLabel} saved – reminders are set")
    }

    fun deleteExam(exam: Exam) = io { repo.deleteExam(exam); toast("Exam removed") }

    fun importExamsCsv(text: String) = io {
        val result = ExamCsvParser.parse(text)
        if (result.exams.isEmpty()) { toast(result.warnings.firstOrNull() ?: "No exams found in that file"); return@io }
        repo.saveExams(result.exams)
        toast("Imported ${result.exams.size} exams" + if (result.warnings.isNotEmpty()) " (${result.warnings.size} rows skipped)" else "")
    }

    fun addCustomSubject(subject: String) = io { AppSettings.addCustomSubject(context, subject) }

    // =============================================================== holidays

    fun addHoliday(start: LocalDate, end: LocalDate, label: String) = io {
        repo.addHoliday(start, end, label)
        toast("🏖️ Holiday added – class reminders paused")
    }

    fun pauseToday() = addHoliday(LocalDate.now(), LocalDate.now(), "Paused today")

    fun deleteHoliday(h: Holiday) = io { repo.deleteHoliday(h) }

    // =============================================================== messages

    fun refreshRecentMessages() = io { _recentMessages.value = MessageBank.recent(context) }

    fun rateMessage(id: String, rating: Int) = io {
        MessageBank.rate(context, id, rating)
        _recentMessages.value = MessageBank.recent(context)
    }

    fun addCustomMessage(category: String, text: String) = io {
        repo.addCustomMessage(category, text)
        toast("Added to your message mix 😄")
    }

    fun deleteCustomMessage(m: CustomMessage) = io { repo.deleteCustomMessage(m) }

    /** What the 🧪 test button sends. */
    enum class TestKind(val label: String) {
        CLASS("⏰ Class reminder"), CLASS_END("✅ Class-ending (attendance buttons)"),
        EXAM("📝 Exam countdown"), MORNING("🌅 Morning summary"), TRAINING("🎯 Placement training")
    }

    /** The class a test is built from: on now → next today → next this week → a sample. */
    private fun testTarget(today: LocalDate, nowMin: Int): ClassSchedule {
        val all = classes.value
        return all.firstOrNull { it.dayOfWeek == today.dayOfWeek.value && nowMin in it.startMinutes until it.endMinutes }
            ?: all.filter { it.dayOfWeek == today.dayOfWeek.value && it.startMinutes > nowMin }.minByOrNull { it.startMinutes }
            ?: all.minByOrNull { c ->
                val ahead = (c.dayOfWeek - today.dayOfWeek.value + 7) % 7
                (if (ahead == 0) 7 else ahead) * 1440 + c.startMinutes
            }
            ?: ClassSchedule(
                id = 9_998, dayOfWeek = today.dayOfWeek.value, startMinutes = 9 * 60 + 30, endMinutes = 10 * 60 + 30,
                course = "Artificial Intelligence and Deep Learning", classType = "Lecture",
                room = "1205-BL1-SF", instructor = "Ms. Jyoshmadevi Kusumba"
            )
    }

    fun sendTestNotification(kind: TestKind = TestKind.CLASS) = io {
        if (!NotificationHelper.canPostNotifications(context)) { toast("Notifications are off – allow them in Settings 🔕"); return@io }
        val p = AppSettings.get(context)
        val now = LocalDateTime.now()
        val today = now.toLocalDate()
        val nowMin = now.hour * 60 + now.minute
        val all = classes.value
        val target = testTarget(today, nowMin)
        val todays = all.filter { it.dayOfWeek == today.dayOfWeek.value }.sortedBy { it.startMinutes }
        val id = NotificationHelper.nextTestId()
        when (kind) {
            TestKind.CLASS -> {
                val lead = p.leadMinutes.filter { it > 0 }.minOrNull() ?: 10
                // Minutes until this class's next start (0 if it's on right now).
                val ahead = (target.dayOfWeek - today.dayOfWeek.value + 7) % 7
                val minutesLeft = when {
                    ahead == 0 && nowMin in target.startMinutes until target.endMinutes -> 0
                    ahead == 0 && target.startMinutes > nowMin -> target.startMinutes - nowMin
                    else -> (if (ahead == 0) 7 else ahead) * 1440 + target.startMinutes - nowMin
                }
                val built = ReminderContent.classReminder(context, target, lead, today, p, todays, attendance.value, minutesLeft)
                val startAt = System.currentTimeMillis() + minutesLeft * 60_000L
                NotificationHelper.post(
                    context, id, NotificationHelper.CH_CLASSES,
                    "🧪 Test • " + built.title, built.body, built.bigText,
                    subText = "Class reminder test • " + if (minutesLeft > 0) "${target.startTimeText} • in ${ReminderContent.leftText(minutesLeft)}" else "now",
                    actions = com.classvibe.app.notifications.RateActionReceiver.actions(context, built.messageId),
                    countdownTo = if (minutesLeft in 1..(24 * 60)) startAt else null,
                    group = NotificationHelper.GROUP_TESTS
                )
                toast("Class reminder test sent for ${target.course} 🔔")
            }
            TestKind.CLASS_END -> {
                val next = todays.firstOrNull { it.startMinutes >= target.endMinutes - 5 && it.id != target.id }
                val built = ReminderContent.classEnd(context, target, next, p)
                NotificationHelper.post(
                    context, id, NotificationHelper.CH_CLASSES, "🧪 Test • " + built.title, built.body, built.bigText,
                    subText = "Class-ending test • nothing is saved",
                    actions = listOf(
                        NotificationHelper.Action("✅ Attended", com.classvibe.app.notifications.AttendanceActionReceiver.intent(context, target.id, target.course, today.toEpochDay(), AttendanceStatus.ATTENDED, id, test = true)),
                        NotificationHelper.Action("❌ Missed", com.classvibe.app.notifications.AttendanceActionReceiver.intent(context, target.id, target.course, today.toEpochDay(), AttendanceStatus.MISSED, id, test = true))
                    ),
                    group = NotificationHelper.GROUP_TESTS
                )
                toast("Class-ending test sent 🔔")
            }
            TestKind.EXAM -> {
                val exam = exams.value.filter { !it.isOver(now) }.minByOrNull { it.startsAt }
                    ?: com.classvibe.app.data.Exam(
                        id = 9_997, type = "MID", customType = "", course = target.course, epochDay = today.plusDays(3).toEpochDay(),
                        timeMinutes = 10 * 60, room = target.room, instructor = target.instructor, notes = "", createdEpochDay = today.toEpochDay()
                    )
                val daysLeft = java.time.temporal.ChronoUnit.DAYS.between(today, exam.date)
                val r = com.classvibe.app.notifications.ExamReminder(now, com.classvibe.app.notifications.ExamReminderKind.MILESTONE, daysLeft)
                val built = ReminderContent.examReminder(context, exam, r, p)
                NotificationHelper.post(
                    context, id, NotificationHelper.CH_EXAMS, "🧪 Test • " + built.title, built.body, built.bigText,
                    subText = "Exam countdown test • ${exam.typeLabel}",
                    group = NotificationHelper.GROUP_TESTS
                )
                toast("Exam countdown test sent 📝")
            }
            TestKind.TRAINING -> {
                val days = training.value
                val day = com.classvibe.app.data.DefaultTraining.next(days, now) ?: days.lastOrNull()
                    ?: com.classvibe.app.data.TrainingDay(id = 9_996, dayNumber = 1, epochDay = today.plusDays(1).toEpochDay(), startMinutes = 9 * 60, endMinutes = 16 * 60)
                val built = ReminderContent.trainingReminder(day, maxOf(days.size, 1), evening = day.date.isAfter(today), now = now)
                NotificationHelper.post(
                    context, id, NotificationHelper.CH_CLASSES, "🧪 Test • " + built.title, built.body, built.bigText,
                    subText = "Training reminder test • ${day.label}",
                    countdownTo = day.startsAt.atZone(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli(),
                    group = NotificationHelper.GROUP_TESTS
                )
                toast("Training reminder test sent for ${day.label} 🎯")
            }
            TestKind.MORNING -> {
                val upcoming = exams.value.filter { !it.date.isBefore(today) && it.date.isBefore(today.plusDays(46)) }
                val built = ReminderContent.morningSummary(context, today, todays, upcoming, null, p)
                NotificationHelper.post(
                    context, id, NotificationHelper.CH_SUMMARY, "🧪 Test • " + built.title, built.body, built.bigText,
                    subText = "Morning summary test",
                    group = NotificationHelper.GROUP_TESTS
                )
                toast("Morning summary test sent 🌅")
            }
        }
    }

    // =============================================================== backup

    suspend fun exportBackup(): String = withContext(Dispatchers.IO) { BackupManager.export(context) }

    fun importBackup(json: String) = io {
        try {
            val summary = withContext(Dispatchers.IO) { BackupManager.import(context, json) }
            toast("✅ $summary")
        } catch (e: Exception) {
            toast("Couldn't restore: ${e.message}")
        }
    }

    /** Timetable as CSV (for sharing or QR). */
    fun timetableCsv(): String = buildString {
        append("Day,Start Time,End Time,Course,Class Type,Room,Instructor,Week\n")
        classes.value.forEach { c ->
            fun q(s: String) = if (s.contains(',') || s.contains('"')) "\"" + s.replace("\"", "\"\"") + "\"" else s
            append(listOf(
                DayParser.name(c.dayOfWeek), c.startTimeText, c.endTimeText, q(c.course), q(c.classType),
                q(c.room), q(c.instructor), ClassDraft.PARITY_LABELS[c.weekParity.coerceIn(0, 2)].substringBefore(' ')
            ).joinToString(",")).append('\n')
        }
    }

    fun wipeEverything() = io { repo.wipeAll(); toast("All data deleted") }

    // =============================================================== QR sharing

    fun sharePayload(sel: ShareSelection): com.classvibe.app.data.SharePayload {
        val p = prefs.value ?: AppPrefs()
        val today = LocalDate.now()
        val examList = if (!sel.exams) emptyList() else exams.value.filter { e ->
            when (sel.examFilter) {
                "ALL" -> true
                "UPCOMING" -> !e.date.isBefore(today)
                else -> e.type == sel.examFilter && !e.date.isBefore(today)
            }
        }
        val classList = if (!sel.classes) emptyList() else classes.value.filter { sel.days.isEmpty() || it.dayOfWeek in sel.days }
        val att = if (!sel.attendance) emptyList() else {
            val byId = classes.value.associateBy { it.id }
            attendance.value.mapNotNull { a ->
                val c = byId[a.classId] ?: return@mapNotNull null
                com.classvibe.app.data.SharedAttendance(c.dayOfWeek, c.startMinutes, c.course, a.epochDay, a.status)
            }
        }
        return com.classvibe.app.data.SharePayload(
            classes = classList,
            exams = examList,
            holidays = if (sel.holidays) holidays.value else emptyList(),
            semesterStart = if (sel.semester) p.semesterStartEpochDay else null,
            semesterEnd = if (sel.semester) p.semesterEndEpochDay else null,
            subjects = if (sel.subjects) p.customSubjects.toList() else emptyList(),
            attendance = att
        )
    }

    private val assembler = com.classvibe.app.data.ShareCodec.Assembler()
    private val _scan = MutableStateFlow(ScanUi())
    val scan: StateFlow<ScanUi> = _scan.asStateFlow()

    fun onScanned(raw: String) {
        when (val r = assembler.add(raw)) {
            is com.classvibe.app.data.ShareCodec.Scan.Complete -> {
                val p = prefs.value ?: AppPrefs()
                val plan = com.classvibe.app.data.ShareMerge.plan(classes.value, exams.value, holidays.value, p.customSubjects, p, r.payload)
                _scan.value = ScanUi(message = "✅ Scanned: ${r.payload.summary()}", payload = r.payload, plan = plan)
            }
            is com.classvibe.app.data.ShareCodec.Scan.Partial ->
                _scan.value = ScanUi(message = "📦 Part ${r.have} of ${r.total} scanned – scan the next one", progress = r.have to r.total)
            is com.classvibe.app.data.ShareCodec.Scan.Invalid -> _scan.value = _scan.value.copy(message = "⚠️ ${r.reason}", busy = false)
        }
    }

    fun scanWithCamera(activityContext: Context) = io {
        _scan.value = _scan.value.copy(busy = true, message = null)
        try {
            val raw = com.classvibe.app.qr.QrScanner.scanWithCamera(activityContext)
            if (raw != null && receiveClassUpdate(raw)) _scan.value = _scan.value.copy(busy = false)
            else if (raw != null) onScanned(raw) else _scan.value = _scan.value.copy(busy = false)
        } catch (e: Exception) {
            _scan.value = _scan.value.copy(busy = false, message = "⚠️ Camera scanner unavailable (needs Google Play services). Use \"Scan from image\" instead.")
        }
    }

    fun scanImage(uri: android.net.Uri) = io {
        _scan.value = _scan.value.copy(busy = true, message = null)
        try {
            val values = withContext(Dispatchers.IO) { com.classvibe.app.qr.QrScanner.scanImage(context, uri) }
            if (values.isEmpty()) _scan.value = _scan.value.copy(busy = false, message = "⚠️ No QR code found in that image.")
            values.forEach { if (receiveClassUpdate(it)) _scan.value = _scan.value.copy(busy = false) else onScanned(it) }
        } catch (e: Exception) {
            _scan.value = _scan.value.copy(busy = false, message = "⚠️ Couldn't read the image: ${e.message}")
        }
    }

    fun resetScan() { assembler.reset(); _scan.value = ScanUi() }

    fun applyScan(clashesToAdd: Set<Int>, includeAttendance: Boolean) = io {
        val plan = _scan.value.plan ?: return@io
        val extra = plan.clashes.filterIndexed { i, _ -> i in clashesToAdd }.map { it.first }
        repo.applyMerge(plan, extra, includeAttendance, LocalDate.now())
        resetScan()
        toast("✅ Added to your ClassVibe: ${plan.summary().removePrefix("Adds ")}")
    }

    // =============================================================== calendar export

    fun buildIcs(options: com.classvibe.app.data.CalendarExport.Options): String =
        com.classvibe.app.data.CalendarExport.build(classes.value, exams.value, holidays.value, prefs.value ?: AppPrefs(), options)

    // =============================================================== cloud backup + exam schedules

    private val _cloudBackup = MutableStateFlow(com.classvibe.app.backup.ClassVibeBackupAgent.isEnabled(app))
    val cloudBackup: StateFlow<Boolean> = _cloudBackup.asStateFlow()

    fun setCloudBackup(v: Boolean) {
        com.classvibe.app.backup.ClassVibeBackupAgent.setEnabled(context, v)
        _cloudBackup.value = v
    }

    fun setExamSchedule(typeName: String, schedule: com.classvibe.app.data.ExamSchedule?) = io {
        AppSettings.setExamSchedule(context, typeName, schedule)
        resync()
        toast(if (schedule == null) "Reset to the default schedule" else "Exam schedule updated 📝")
    }

    // =============================================================== updates

    fun checkForUpdates(manual: Boolean) = io {
        val p = AppSettings.get(context)
        if (!manual) {
            if (!p.updateChecks) return@io
            val last = AppSettings.raw(context)[AppSettings.Keys.LAST_UPDATE_CHECK] ?: 0L
            if (System.currentTimeMillis() - last < 10 * 60 * 1000) return@io // at most every 10 min on app open
        }
        if (manual) _updateStatus.value = "Checking…"
        val result = UpdateChecker.check(context, p.betaUpdates)
        // Also notify from the app-open check (once per version) so nobody misses an update.
        if (result is UpdateChecker.Result.Available && result.info.tag != p.skippedVersion) {
            UpdateChecker.notifyAvailable(context, result.info)
        }
        if (manual) {
            _updateStatus.value = when (result) {
                is UpdateChecker.Result.Available -> "🚀 ${result.info.tag} is available!"
                UpdateChecker.Result.UpToDate -> "✅ You're on the latest version (${UpdateChecker.currentVersion})"
                is UpdateChecker.Result.Failed -> "⚠️ Couldn't check: ${result.reason}"
                UpdateChecker.Result.NotConfigured -> "ℹ️ Updates aren't configured in this build (see GUIDE.md)"
            }
        }
    }

    /** Download progress of an update: null = idle, 0..100 = downloading, 101 = verified & ready to install. */
    private val _downloadProgress = MutableStateFlow<Int?>(null)
    val downloadProgress: StateFlow<Int?> = _downloadProgress.asStateFlow()
    /**
     * Tap on "Update": download → verify (SHA-256 + same signing key) → saved to Downloads/ClassVibe.
     * Android's own installer (Files/Downloads app) installs it – ClassVibe never installs apps
     * itself, which keeps Google Play Protect happy.
     */
    fun downloadUpdate(info: UpdateInfo) = io {
        try {
            val id = UpdateChecker.download(context, info)
            toast("⬇️ Downloading ${info.apkName}…")
            trackDownload(id)
        } catch (e: Exception) {
            _downloadProgress.value = null
            toast("Download failed: ${e.message}")
        }
    }

    /** Opens Downloads so the user can tap the verified APK. */
    fun openDownloads() {
        try { UpdateChecker.openDownloads(context) } catch (e: Exception) { toast("Open your Files app › Downloads › ClassVibe") }
    }

    private suspend fun trackDownload(id: Long) {
        val dm = context.getSystemService(android.app.DownloadManager::class.java)
        _downloadProgress.value = 0
        while (true) {
            kotlinx.coroutines.delay(500)
            val cursor = dm.query(android.app.DownloadManager.Query().setFilterById(id)) ?: break
            val row: Triple<Int, Long, Long>? = cursor.use {
                if (!it.moveToFirst()) null
                else Triple(
                    it.getInt(it.getColumnIndexOrThrow(android.app.DownloadManager.COLUMN_STATUS)),
                    it.getLong(it.getColumnIndexOrThrow(android.app.DownloadManager.COLUMN_BYTES_DOWNLOADED_SO_FAR)),
                    it.getLong(it.getColumnIndexOrThrow(android.app.DownloadManager.COLUMN_TOTAL_SIZE_BYTES))
                )
            }
            if (row == null) break
            val (status, done, total) = row
            when (status) {
                android.app.DownloadManager.STATUS_SUCCESSFUL -> {
                    _downloadProgress.value = 101
                    kotlinx.coroutines.delay(60_000)
                    _downloadProgress.value = null
                    return
                }
                android.app.DownloadManager.STATUS_FAILED -> {
                    _downloadProgress.value = null
                    toast("Download failed – check your internet and try again")
                    return
                }
                else -> if (total > 0) _downloadProgress.value = ((done * 100) / total).toInt().coerceIn(0, 100)
            }
        }
        _downloadProgress.value = null
    }

    fun skipUpdate(info: UpdateInfo) = io {
        AppSettings.update(context) { it[AppSettings.Keys.SKIPPED] = info.tag }
    }

    // =============================================================== helpers for UI

    fun isClassActiveToday(c: ClassSchedule, date: LocalDate, p: AppPrefs): Boolean =
        ClassCalendar.isScheduled(c, date, p)
}
