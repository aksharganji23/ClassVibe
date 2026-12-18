package com.classvibe.app.data

import androidx.room.ColumnInfo
import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow
import java.time.LocalDate
import java.time.LocalDateTime

/** One day of placement training (Day 1 … Day N). */
@Entity(tableName = "training_day")
data class TrainingDay(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val dayNumber: Int,
    val epochDay: Long,
    val startMinutes: Int,
    val endMinutes: Int,
    val title: String = "",
    val venue: String = "",
    /** "" = not marked, ATTENDED, MISSED */
    @ColumnInfo(defaultValue = "''") val status: String = ""
) {
    val date: LocalDate get() = LocalDate.ofEpochDay(epochDay)
    val startsAt: LocalDateTime get() = date.atStartOfDay().plusMinutes(startMinutes.toLong())
    val endsAt: LocalDateTime get() = date.atStartOfDay().plusMinutes(endMinutes.toLong())
    val label: String get() = when {
        title == DefaultTraining.FINAL_EXAM_TITLE -> title
        title.isNotBlank() -> "Day $dayNumber – $title"
        else -> "Day $dayNumber"
    }
    val isFinalExam: Boolean get() = title == DefaultTraining.FINAL_EXAM_TITLE
}

@Dao
interface TrainingDao {
    @Query("SELECT * FROM training_day ORDER BY epochDay ASC, startMinutes ASC")
    fun observeAll(): Flow<List<TrainingDay>>

    @Query("SELECT * FROM training_day ORDER BY epochDay ASC, startMinutes ASC")
    suspend fun getAll(): List<TrainingDay>

    @Query("SELECT * FROM training_day WHERE id = :id LIMIT 1")
    suspend fun getById(id: Long): TrainingDay?

    @Upsert
    suspend fun upsert(day: TrainingDay): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(days: List<TrainingDay>)

    @Delete
    suspend fun delete(day: TrainingDay)

    @Query("DELETE FROM training_day")
    suspend fun deleteAll()
}

/** The default placement-training calendar (added when a student opts in). */
object DefaultTraining {
    const val DEFAULT_START = 9 * 60      // 9:00 AM
    const val DEFAULT_END = 16 * 60       // 4:00 PM

    /** Bump when the built-in schedule changes – users on an older one get the new days once. */
    const val SCHEDULE_VERSION = 2
    const val FINAL_EXAM_TITLE = "🎯 Final exam"

    /** Training block 7 – 23 Dec 2026 (Mon–Sat), final exam on 24 Dec 2026. */
    val FIRST: LocalDate = LocalDate.of(2026, 12, 7)
    val LAST: LocalDate = LocalDate.of(2026, 12, 23)
    val FINAL_EXAM: LocalDate = LocalDate.of(2026, 12, 24)

    val DATES: List<LocalDate> = generateSequence(FIRST) { it.plusDays(1) }
        .takeWhile { !it.isAfter(LAST) }
        .filter { it.dayOfWeek != java.time.DayOfWeek.SUNDAY }
        .toList()

    /** Training days + the final exam as the last "day". Day 1 (7 Dec) is already done. */
    fun days(start: Int = DEFAULT_START, end: Int = DEFAULT_END, room: String = ""): List<TrainingDay> =
        DATES.mapIndexed { i, d ->
            TrainingDay(
                dayNumber = i + 1, epochDay = d.toEpochDay(), startMinutes = start, endMinutes = end,
                venue = room, status = if (i == 0) "ATTENDED" else ""
            )
        } + TrainingDay(
            dayNumber = DATES.size + 1, epochDay = FINAL_EXAM.toEpochDay(), startMinutes = start, endMinutes = end,
            title = FINAL_EXAM_TITLE, venue = room
        )

    /** The next day that hasn't finished yet (null when training is over). */
    fun next(days: List<TrainingDay>, now: LocalDateTime): TrainingDay? =
        days.filter { it.endsAt.isAfter(now) }.minByOrNull { it.startsAt }

    /** Training (incl. final exam) still running on [date]? Used for the daily coding nudge. */
    fun activeOn(days: List<TrainingDay>, date: LocalDate): Boolean {
        if (days.isEmpty()) return false
        val first = days.minOf { it.epochDay }; val last = days.maxOf { it.epochDay }
        return date.toEpochDay() in first..last
    }
}

/** Moves users from an older built-in training schedule to the current one (runs once per version). */
object TrainingUpgrade {
    suspend fun run(context: android.content.Context) {
        val prefs = AppSettings.get(context)
        if (prefs.trainingScheduleVersion >= DefaultTraining.SCHEDULE_VERSION) return
        val dao = AppDatabase.get(context).trainingDao()
        val old = dao.getAll()
        val today = LocalDate.now()
        val stillRunning = !today.isAfter(DefaultTraining.FINAL_EXAM)
        if (prefs.trainingEnabled || old.isNotEmpty()) {
            old.forEach { com.classvibe.app.notifications.ReminderScheduler.cancelTraining(context, it.id) }
            dao.deleteAll()
            if (prefs.trainingEnabled && stillRunning) {
                val start = old.firstOrNull()?.startMinutes ?: DefaultTraining.DEFAULT_START
                val end = old.firstOrNull()?.endMinutes ?: DefaultTraining.DEFAULT_END
                dao.insertAll(DefaultTraining.days(start, end, prefs.trainingRoom))
            }
        }
        AppSettings.update(context) {
            it[AppSettings.Keys.TRAINING_SCHEDULE_V] = DefaultTraining.SCHEDULE_VERSION
            // A new training block → ask again (once) the students who said no to the old one.
            if (!prefs.trainingEnabled && stillRunning) it[AppSettings.Keys.TRAINING_ASKED] = false
        }
        com.classvibe.app.notifications.ReminderScheduler.rescheduleTraining(context)
    }
}
