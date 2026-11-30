package com.classvibe.app.notifications

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.classvibe.app.R
import com.classvibe.app.data.AppDatabase
import com.classvibe.app.data.AppPrefs
import com.classvibe.app.data.AppSettings
import com.classvibe.app.data.ClassCalendar
import com.classvibe.app.data.ClassSchedule
import com.classvibe.app.parser.TimeUtils
import java.time.LocalDate
import java.time.LocalDateTime

/** "Now / Next" for the lock-screen pin, the Quick Settings tile and anything else that needs one line. */
object NextClass {

    data class Info(val now: ClassSchedule?, val next: ClassSchedule?, val nextDate: LocalDate?) {
        /** "Now: Algorithms till 12:30 · Room 1205" / "Next: SESD 2:30 PM · Room 1114" / "No more classes today". */
        fun line(today: LocalDate): String = when {
            now != null -> "Now: ${now.course} till ${TimeUtils.formatFriendly(now.endMinutes)}" + room(now)
            next != null && nextDate == today -> "Next: ${next.course} at ${TimeUtils.formatFriendly(next.startMinutes)}" + room(next)
            next != null -> "Tomorrow: ${next.course} at ${TimeUtils.formatFriendly(next.startMinutes)}" + room(next)
            else -> "No more classes today 🎉"
        }
        private fun room(c: ClassSchedule) = if (c.room.isNotBlank()) " · Room ${c.room}" else ""
    }

    suspend fun compute(context: Context, prefsOrNull: AppPrefs? = null, at: LocalDateTime = LocalDateTime.now()): Info {
        val prefs = prefsOrNull ?: AppSettings.get(context)
        val db = AppDatabase.get(context)
        val all = db.scheduleDao().getAll()
        val holidays = db.holidayDao().getAll()
        suspend fun on(date: LocalDate) = all.filter { c ->
            ClassCalendar.isActive(c, date, prefs, holidays, db.attendanceDao().get(c.id, date.toEpochDay()))
        }.map { ClassCalendar.withRoom(it, date, prefs) }.sortedBy { it.startMinutes }
        val today = at.toLocalDate()
        val m = at.hour * 60 + at.minute
        val todays = on(today)
        val now = todays.firstOrNull { m >= it.startMinutes && m < it.endMinutes }
        val next = todays.firstOrNull { it.startMinutes > m }
        if (now != null || next != null) return Info(now, next, today)
        val tomorrow = today.plusDays(1)
        return Info(null, on(tomorrow).firstOrNull(), tomorrow)
    }
}

/** 📌 Ongoing, silent "next class" notification – visible on the lock screen. */
object NextClassPin {
    private const val CHANNEL = "next_class_pin"
    private const val ID = 470_001

    suspend fun update(context: Context) {
        val prefs = AppSettings.get(context)
        val nm = NotificationManagerCompat.from(context)
        if (!prefs.pinNextClass) { nm.cancel(ID); return }
        val sys = context.getSystemService(NotificationManager::class.java)
        if (sys.getNotificationChannel(CHANNEL) == null) {
            sys.createNotificationChannel(
                NotificationChannel(CHANNEL, "Next class (pinned)", NotificationManager.IMPORTANCE_LOW).apply {
                    description = "Shows your current / next class on the lock screen"
                    setShowBadge(false)
                }
            )
        }
        val info = NextClass.compute(context, prefs)
        val today = LocalDate.now()
        val n = NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(info.line(today))
            .setContentText(
                info.next?.takeIf { info.now != null }?.let { "Then: ${it.course} at ${TimeUtils.formatFriendly(it.startMinutes)}" }
                    ?: "ClassVibe"
            )
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setContentIntent(NotificationHelper.openAppIntent(context, tab = 0))
            .build()
        try { nm.notify(ID, n) } catch (e: SecurityException) { /* notifications off */ }
    }
}