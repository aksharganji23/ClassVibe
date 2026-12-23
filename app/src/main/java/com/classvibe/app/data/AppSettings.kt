package com.classvibe.app.data

import android.content.Context
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import java.time.LocalDate

private val Context.settingsStore by preferencesDataStore(name = "app_settings")

enum class ThemeMode(val label: String) { UNSET("Not chosen"), LIGHT("Light"), DARK("Dark"), SYSTEM("Follow phone setting") }

enum class MessageStyle(val label: String, val description: String) {
    MIX("Classic mix", "Funny, sarcastic and motivational"),
    SAVAGE("Savage", "Maximum roast 🔥"),
    MOTIVATIONAL("Motivational", "Kind, encouraging nudges"),
    TENGLISH("Tenglish", "Telugu + English vibes"),
    HINGLISH("Hinglish", "Hindi + English vibes"),
    PLAIN("Plain", "Just the facts, no jokes")
}

/**
 * User-edited reminder schedule for one exam type.
 * milestones = "days before" reminders, dailyFinal = daily reminders in the last N days, weekly = every week.
 */
/** Classes attended / held before the student started marking in ClassVibe. */
data class AttendanceBaseline(val course: String, val attended: Int, val held: Int) {
    fun encode() = "$attended|$held|$course"

    companion object {
        fun decode(s: String): AttendanceBaseline? {
            val parts = s.split('|', limit = 3)
            if (parts.size != 3) return null
            val a = parts[0].toIntOrNull() ?: return null
            val h = parts[1].toIntOrNull() ?: return null
            if (h < 0 || a < 0 || a > h || parts[2].isBlank()) return null
            return AttendanceBaseline(parts[2], a, h)
        }
    }
}

data class ExamSchedule(val milestones: List<Int>, val dailyFinal: Int, val weekly: Boolean) {
    fun encode(): String = milestones.joinToString(",") + ";" + dailyFinal + ";" + (if (weekly) 1 else 0)

    companion object {
        fun decode(s: String): ExamSchedule? {
            val parts = s.split(';')
            if (parts.size != 3) return null
            val ms = parts[0].split(',').mapNotNull { it.trim().toIntOrNull() }.filter { it in 1..365 }.distinct().sortedDescending()
            return ExamSchedule(ms, parts[1].toIntOrNull()?.coerceIn(0, 30) ?: 0, parts[2] == "1")
        }

        /** "90, 60, 30 days" → [90, 60, 30] */
        fun parseDays(text: String): List<Int> =
            text.split(',', ' ', ';').mapNotNull { it.trim().toIntOrNull() }.filter { it in 1..365 }.distinct().sortedDescending()
    }
}

/** Everything the user can configure. Defaults are the out-of-the-box experience. */
data class AppPrefs(
    val themeMode: ThemeMode = ThemeMode.UNSET,
    /** Bottom dock see-through amount, 0 (solid) … 85 (very transparent). */
    val dockTransparency: Int = 30,
    /** 0 = compact, 1 = normal, 2 = large */
    val dockSize: Int = 1,
    // Class reminders
    val remindersEnabled: Boolean = true,
    /** Placement training: tab + reminders (asked once). */
    val trainingEnabled: Boolean = false,
    val trainingAsked: Boolean = false,
    /** Evening-before reminder time (minutes of day), -1 = off. */
    val trainingEveningMinutes: Int = 20 * 60,
    /** Minutes before the training starts, 0 = off. */
    val trainingLeadMinutes: Int = 60,
    /** 🐍 "PYTHON" / ☕ "JAVA" / "" (not chosen yet) – picks the roast lines. */
    val trainingTrack: String = "",
    /** Training classroom, shown in reminders ("8004"). */
    val trainingRoom: String = "",
    /** Which built-in training schedule the user has (2 = 7–23 Dec 2026). */
    val trainingScheduleVersion: Int = 0,
    /** 💻 Daily "solve one LeetCode problem" nudge during training (minutes of day, -1 = off). */
    val codingNudgeMinutes: Int = 21 * 60,
    val leadMinutes: Set<Int> = setOf(10),
    val classEndNudge: Boolean = true,
    val morningSummary: Boolean = true,
    val morningSummaryMinutes: Int = 8 * 60,
    val messageStyle: MessageStyle = MessageStyle.MIX,
    // Exams
    val examRemindersEnabled: Boolean = true,
    val examCountdownMinutes: Int = 8 * 60,
    val examEveningMinutes: Int = 19 * 60,
    val disabledExamTypes: Set<String> = emptySet(),
    /** Per exam type (ExamType.name) schedule overrides; missing = built-in default. */
    val examSchedules: Map<String, ExamSchedule> = emptyMap(),
    /** Attendance from before using ClassVibe, per subject: course → (attended, held). */
    val attendanceBaseline: Map<String, AttendanceBaseline> = emptyMap(),
    // Weekend prep
    val weekendPrep: Boolean = true,
    val weekendDays: Set<Int> = setOf(6, 7),
    val weekendMorningMinutes: Int = 10 * 60,
    val weekendEveningMinutes: Int = 18 * 60,
    val weekendLookaheadWeeks: Int = 1,
    val weekendNoExamMessage: Boolean = false,
    // Semester
    val semesterStartEpochDay: Long? = null,
    val semesterEndEpochDay: Long? = null,
    /** 📢 Class-rep announcements: "epochDay|course|text". */
    val announcements: List<String> = emptyList(),
    /** 🌐 App language: "en", "te" (తెలుగు) or "hi" (हिन्दी). */
    val language: String = "en",
    /** Name of the timetable in use (🗂️ multiple timetables). */
    val activeTimetable: String = "My timetable",
    // 🧭 Daily helpers
    /** Minutes to reach college; "🚶 leave now" reminder before the day's first class (0 = off). */
    val travelMinutes: Int = 0,
    /** Phone on vibrate during class, back to normal after. */
    val vibrateInClass: Boolean = false,
    /** 🚌 "" = not asked, "HOSTEL" or "DAY" (day scholar). */
    val commute: String = "",
    /** Day scholars: time to leave home for college (minutes of day, -1 = not set). */
    val leaveHomeMinutes: Int = -1,
    /** ❄️ Winter snow effect (1 Dec – 15 Jan). */
    val snowEffect: Boolean = true,
    /** 📅 Calendar grid starts the week on Sunday (false = Monday). */
    val weekStartsSunday: Boolean = true,
    /** 🏖️ College reopening date set by the student (overrides the calendar's), epoch day. */
    val reopenEpochDay: Long? = null,
    /** 🎒 Show "new semester – update your timetable" on Today (set when college reopens). */
    val newSemesterNotice: Boolean = false,
    /** One-day room changes: "epochDay:classId" → room. */
    val roomOverrides: Map<String, String> = emptyMap(),
    // 📅 Semester calendar
    val calendarAsked: Boolean = false,
    /** "AY 2026-27 Odd Semester · 4 Aug – 28 Nov" – empty when none imported. */
    val calendarSummary: String = "",
    /** Swapped working days: epochDay → weekday (1 = Mon) whose timetable runs that day. */
    val daySwaps: Map<Long, Int> = emptyMap(),
    /** epochDay → windows with no classes ("Club activities 11 AM – 5 PM"). */
    val noClassWindows: Map<Long, List<IntRange>> = emptyMap(),
    // Updates
    val updateChecks: Boolean = true,
    val betaUpdates: Boolean = false,
    val skippedVersion: String = "",
    val lastSeenVersionCode: Int = 0,
    // Learned data
    val customSubjects: Set<String> = emptySet(),
    val abbreviations: Map<String, String> = emptyMap()
) {
    val semesterStart: LocalDate? get() = semesterStartEpochDay?.let { LocalDate.ofEpochDay(it) }
    val semesterEnd: LocalDate? get() = semesterEndEpochDay?.let { LocalDate.ofEpochDay(it) }
}

/** 👩‍🏫 Teacher mode (the instructor field holds the section/class). */

object AppSettings {

    /** Reminder lead-time options shown in Settings (minutes before class). */
    val LEAD_OPTIONS = listOf(0, 5, 10, 15, 20, 30, 45, 60)

    fun leadLabel(lead: Int): String = when (lead) {
        0 -> "At class start"
        60 -> "1 hour before"
        else -> "$lead minutes before"
    }

    object Keys {
        val THEME = stringPreferencesKey("theme_mode")
        val DOCK_TRANSPARENCY = intPreferencesKey("dock_transparency")
        val DOCK_SIZE = intPreferencesKey("dock_size")
        val REMINDERS = booleanPreferencesKey("reminders_enabled")
        val TRAINING = booleanPreferencesKey("training_enabled")
        val TRAINING_ASKED = booleanPreferencesKey("training_asked")
        val TRAINING_EVENING = intPreferencesKey("training_evening_minutes")
        val TRAINING_LEAD = intPreferencesKey("training_lead_minutes")
        val NOTIFIED_UPDATE = stringPreferencesKey("notified_update_tag")
        val LEADS = stringSetPreferencesKey("reminder_leads")
        val CLASS_END = booleanPreferencesKey("class_end_nudge")
        val MORNING = booleanPreferencesKey("morning_summary")
        val MORNING_TIME = intPreferencesKey("morning_summary_minutes")
        val STYLE = stringPreferencesKey("message_style")
        val EXAMS = booleanPreferencesKey("exam_reminders")
        val EXAM_COUNTDOWN_TIME = intPreferencesKey("exam_countdown_minutes")
        val EXAM_EVENING_TIME = intPreferencesKey("exam_evening_minutes")
        val EXAM_DISABLED_TYPES = stringSetPreferencesKey("exam_disabled_types")
        val EXAM_SCHEDULES = stringSetPreferencesKey("exam_schedules") // entries "TYPE=90,60;7;1"
        val ATTENDANCE_BASELINE = stringSetPreferencesKey("attendance_baseline") // entries "attended|held|course"
        val CALENDAR_REMINDERS = booleanPreferencesKey("calendar_export_reminders")
        val WEEKEND = booleanPreferencesKey("weekend_prep")
        val WEEKEND_DAYS = stringSetPreferencesKey("weekend_days")
        val WEEKEND_MORNING = intPreferencesKey("weekend_morning_minutes")
        val WEEKEND_EVENING = intPreferencesKey("weekend_evening_minutes")
        val WEEKEND_LOOKAHEAD = intPreferencesKey("weekend_lookahead_weeks")
        val WEEKEND_NO_EXAM = booleanPreferencesKey("weekend_no_exam_message")
        val SEM_START = longPreferencesKey("semester_start")
        val SEM_END = longPreferencesKey("semester_end")
        val CAL_ASKED = booleanPreferencesKey("calendar_asked")
        val TRAVEL = intPreferencesKey("travel_minutes")
        val ACTIVE_TIMETABLE = stringPreferencesKey("active_timetable")
        val ROLE = stringPreferencesKey("role")
        val ANNOUNCEMENTS = stringSetPreferencesKey("announcements")
        val LANGUAGE = stringPreferencesKey("app_language")
        val VIBRATE_CLASS = booleanPreferencesKey("vibrate_in_class")
        val VIBRATE_BY_APP = booleanPreferencesKey("vibrate_set_by_app")
        val PIN_NEXT = booleanPreferencesKey("pin_next_class") // v2.1: feature removed, key cleared on start
        val TRAINING_TRACK = stringPreferencesKey("training_track")
        val TRAINING_ROOM = stringPreferencesKey("training_room")
        val TRAINING_SCHEDULE_V = intPreferencesKey("training_schedule_version")
        val CODING_NUDGE = intPreferencesKey("coding_nudge_minutes")
        val COMMUTE = stringPreferencesKey("commute")
        val LEAVE_HOME = intPreferencesKey("leave_home_minutes")
        val SNOW = booleanPreferencesKey("snow_effect")
        val WEEK_SUNDAY = booleanPreferencesKey("week_starts_sunday")
        val REOPEN = longPreferencesKey("college_reopens")
        val NEW_SEM_NOTICE = booleanPreferencesKey("new_semester_notice")
        val ROOM_OVERRIDES = stringSetPreferencesKey("room_overrides") // "epochDay:classId=room"
        val CAL_SUMMARY = stringPreferencesKey("calendar_summary")
        val DAY_SWAPS = stringSetPreferencesKey("day_swaps")           // "epochDay:weekday"
        val NO_CLASS_WINDOWS = stringSetPreferencesKey("no_class_windows") // "epochDay:660-1020,540-660"
        val UPDATES = booleanPreferencesKey("update_checks")
        val BETA = booleanPreferencesKey("beta_updates")
        val SKIPPED = stringPreferencesKey("skipped_version")
        val LAST_SEEN_VERSION = intPreferencesKey("last_seen_version_code")
        val CUSTOM_SUBJECTS = stringSetPreferencesKey("custom_subjects")
        val ABBREVIATIONS = stringSetPreferencesKey("abbreviations")
        // Update state (not user-facing settings)
        val AVAILABLE_UPDATE = stringPreferencesKey("available_update_json")
        val LAST_UPDATE_CHECK = longPreferencesKey("last_update_check")
        val DOWNLOAD_ID = longPreferencesKey("update_download_id")
        val DOWNLOAD_TAG = stringPreferencesKey("update_download_tag")
    }

    private const val SEP = "\u001F"

    fun flow(context: Context): Flow<AppPrefs> = context.settingsStore.data.map { p -> fromPrefs(p) }

    suspend fun get(context: Context): AppPrefs = flow(context).first()

    suspend fun raw(context: Context): Preferences = context.settingsStore.data.first()

    fun rawFlow(context: Context): Flow<Preferences> = context.settingsStore.data

    suspend fun update(context: Context, block: (MutablePreferences) -> Unit) {
        context.settingsStore.edit { block(it) }
    }

    private fun fromPrefs(p: Preferences) = AppPrefs(
        themeMode = p[Keys.THEME]?.let { v -> ThemeMode.entries.firstOrNull { it.name == v } } ?: ThemeMode.UNSET,
        dockTransparency = (p[Keys.DOCK_TRANSPARENCY] ?: 30).coerceIn(0, 85),
        dockSize = (p[Keys.DOCK_SIZE] ?: 1).coerceIn(0, 2),
        remindersEnabled = p[Keys.REMINDERS] ?: true,
        trainingEnabled = p[Keys.TRAINING] ?: false,
        trainingAsked = p[Keys.TRAINING_ASKED] ?: false,
        trainingEveningMinutes = p[Keys.TRAINING_EVENING] ?: (20 * 60),
        trainingLeadMinutes = p[Keys.TRAINING_LEAD] ?: 60,
        trainingTrack = p[Keys.TRAINING_TRACK]?.takeIf { it == "PYTHON" || it == "JAVA" }.orEmpty(),
        trainingRoom = p[Keys.TRAINING_ROOM].orEmpty().take(20),
        trainingScheduleVersion = p[Keys.TRAINING_SCHEDULE_V] ?: 0,
        codingNudgeMinutes = (p[Keys.CODING_NUDGE] ?: (21 * 60)).coerceIn(-1, 24 * 60 - 1),
        leadMinutes = p[Keys.LEADS]?.mapNotNull { it.toIntOrNull() }?.toSet() ?: setOf(10),
        classEndNudge = p[Keys.CLASS_END] ?: true,
        morningSummary = p[Keys.MORNING] ?: true,
        morningSummaryMinutes = p[Keys.MORNING_TIME] ?: (8 * 60),
        messageStyle = p[Keys.STYLE]?.let { v -> MessageStyle.entries.firstOrNull { it.name == v } } ?: MessageStyle.MIX,
        examRemindersEnabled = p[Keys.EXAMS] ?: true,
        examCountdownMinutes = p[Keys.EXAM_COUNTDOWN_TIME] ?: (8 * 60),
        examEveningMinutes = p[Keys.EXAM_EVENING_TIME] ?: (19 * 60),
        disabledExamTypes = p[Keys.EXAM_DISABLED_TYPES] ?: emptySet(),
        examSchedules = (p[Keys.EXAM_SCHEDULES] ?: emptySet()).mapNotNull { entry ->
            val type = entry.substringBefore('=', "")
            ExamSchedule.decode(entry.substringAfter('=', ""))?.let { type to it }
        }.toMap(),
        attendanceBaseline = (p[Keys.ATTENDANCE_BASELINE] ?: emptySet()).mapNotNull { AttendanceBaseline.decode(it) }
            .associateBy { it.course },
        weekendPrep = p[Keys.WEEKEND] ?: true,
        weekendDays = p[Keys.WEEKEND_DAYS]?.mapNotNull { it.toIntOrNull() }?.toSet() ?: setOf(6, 7),
        weekendMorningMinutes = p[Keys.WEEKEND_MORNING] ?: (10 * 60),
        weekendEveningMinutes = p[Keys.WEEKEND_EVENING] ?: (18 * 60),
        weekendLookaheadWeeks = (p[Keys.WEEKEND_LOOKAHEAD] ?: 1).coerceIn(1, 2),
        weekendNoExamMessage = p[Keys.WEEKEND_NO_EXAM] ?: false,
        semesterStartEpochDay = p[Keys.SEM_START],
        semesterEndEpochDay = p[Keys.SEM_END],
        calendarAsked = p[Keys.CAL_ASKED] ?: false,
        travelMinutes = (p[Keys.TRAVEL] ?: 0).coerceIn(0, 180),
        activeTimetable = p[Keys.ACTIVE_TIMETABLE]?.ifBlank { null } ?: "My timetable",
        announcements = (p[Keys.ANNOUNCEMENTS] ?: emptySet()).sorted(),
        language = p[Keys.LANGUAGE]?.takeIf { it in setOf("en", "te", "hi") } ?: "en",
        vibrateInClass = p[Keys.VIBRATE_CLASS] ?: false,
        commute = p[Keys.COMMUTE]?.takeIf { it == "HOSTEL" || it == "DAY" }.orEmpty(),
        leaveHomeMinutes = (p[Keys.LEAVE_HOME] ?: -1).coerceIn(-1, 24 * 60 - 1),
        snowEffect = p[Keys.SNOW] ?: true,
        weekStartsSunday = p[Keys.WEEK_SUNDAY] ?: true,
        reopenEpochDay = p[Keys.REOPEN],
        newSemesterNotice = p[Keys.NEW_SEM_NOTICE] ?: false,
        roomOverrides = (p[Keys.ROOM_OVERRIDES] ?: emptySet()).mapNotNull { e ->
            val k = e.substringBefore('=', ""); val v = e.substringAfter('=', "")
            if (k.isBlank() || v.isBlank()) null else k to v
        }.toMap(),
        calendarSummary = p[Keys.CAL_SUMMARY].orEmpty(),
        daySwaps = (p[Keys.DAY_SWAPS] ?: emptySet()).mapNotNull { e ->
            val (d, w) = e.split(':').let { if (it.size == 2) it[0] to it[1] else return@mapNotNull null }
            val day = d.toLongOrNull(); val wd = w.toIntOrNull()
            if (day != null && wd != null && wd in 1..7) day to wd else null
        }.toMap(),
        noClassWindows = (p[Keys.NO_CLASS_WINDOWS] ?: emptySet()).mapNotNull { e ->
            val day = e.substringBefore(':').toLongOrNull() ?: return@mapNotNull null
            val ranges = e.substringAfter(':').split(',').mapNotNull { r ->
                val a = r.substringBefore('-').toIntOrNull(); val b = r.substringAfter('-').toIntOrNull()
                if (a != null && b != null && b > a) a until b else null
            }
            if (ranges.isEmpty()) null else day to ranges
        }.toMap(),
        updateChecks = p[Keys.UPDATES] ?: true,
        betaUpdates = p[Keys.BETA] ?: false,
        skippedVersion = p[Keys.SKIPPED].orEmpty(),
        lastSeenVersionCode = p[Keys.LAST_SEEN_VERSION] ?: 0,
        customSubjects = p[Keys.CUSTOM_SUBJECTS] ?: emptySet(),
        abbreviations = (p[Keys.ABBREVIATIONS] ?: emptySet()).mapNotNull { entry ->
            val parts = entry.split(SEP)
            if (parts.size == 2) parts[0] to parts[1] else null
        }.toMap()
    )

    // ---------- Convenience setters ----------

    suspend fun setTheme(context: Context, mode: ThemeMode) = update(context) { it[Keys.THEME] = mode.name }

    suspend fun setDockTransparency(context: Context, value: Int) = update(context) { it[Keys.DOCK_TRANSPARENCY] = value.coerceIn(0, 85) }
    suspend fun setDockSize(context: Context, value: Int) = update(context) { it[Keys.DOCK_SIZE] = value.coerceIn(0, 2) }

    suspend fun setLeads(context: Context, leads: Set<Int>) =
        update(context) { it[Keys.LEADS] = leads.map { l -> l.toString() }.toSet() }

    /** null schedule = reset that exam type to the built-in default. */
    suspend fun setExamSchedule(context: Context, typeName: String, schedule: ExamSchedule?) = update(context) { p ->
        val others = (p[Keys.EXAM_SCHEDULES] ?: emptySet()).filterNot { it.startsWith("$typeName=") }.toSet()
        p[Keys.EXAM_SCHEDULES] = if (schedule == null) others else others + "$typeName=${schedule.encode()}"
    }

    /** null = remove the starting numbers for that subject. */
    suspend fun setAttendanceBaseline(context: Context, course: String, baseline: AttendanceBaseline?) = update(context) { p ->
        val others = (p[Keys.ATTENDANCE_BASELINE] ?: emptySet())
            .filterNot { AttendanceBaseline.decode(it)?.course.equals(course, ignoreCase = true) }.toSet()
        p[Keys.ATTENDANCE_BASELINE] = if (baseline == null || baseline.held == 0) others else others + baseline.encode()
    }

    suspend fun addCustomSubject(context: Context, subject: String) {
        val clean = subject.trim()
        if (clean.isEmpty()) return
        update(context) { it[Keys.CUSTOM_SUBJECTS] = (it[Keys.CUSTOM_SUBJECTS] ?: emptySet()) + clean }
    }

    /** Remembers subjects typed for exams that aren't in the timetable, for the dropdown. */
    suspend fun addCustomSubjectIfNew(context: Context, subject: String, timetableCourses: List<String>) {
        if (timetableCourses.none { it.equals(subject.trim(), ignoreCase = true) }) addCustomSubject(context, subject)
    }

    suspend fun learnAbbreviation(context: Context, short: String, full: String) {
        val key = short.trim().lowercase()
        if (key.isEmpty() || full.isBlank() || key == full.trim().lowercase()) return
        update(context) { p ->
            val current = (p[Keys.ABBREVIATIONS] ?: emptySet()).filterNot { it.startsWith(key + SEP) }
            p[Keys.ABBREVIATIONS] = (current + (key + SEP + full.trim())).toSet()
        }
    }
}
