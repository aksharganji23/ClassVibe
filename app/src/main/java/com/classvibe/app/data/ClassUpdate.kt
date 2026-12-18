package com.classvibe.app.data

import java.time.LocalDate
import java.util.Base64

/**
 * 📢 Class-rep broadcast: one small message ("AI&DL cancelled tomorrow", "Algorithms in LH-2 today", a note)
 * shared as a QR code or a WhatsApp link. Classmates open it and ClassVibe applies it to their own timetable.
 *
 * Wire format (URL-safe base64 of): CVU1|kind|epochDay|startMinutes|course|room|message|from
 */
data class ClassUpdate(
    val kind: Kind,
    val date: LocalDate,
    val startMinutes: Int,
    val course: String,
    val room: String = "",
    val message: String = "",
    val from: String = ""
) {
    enum class Kind(val emoji: String, val label: String) {
        CANCELLED("🚫", "Class cancelled"),
        ROOM("📍", "Room changed"),
        NOTE("📢", "Announcement")
    }

    /** One line for people without the app. */
    fun humanText(): String {
        val day = when (java.time.temporal.ChronoUnit.DAYS.between(LocalDate.now(), date)) {
            0L -> "today"; 1L -> "tomorrow"
            else -> date.format(java.time.format.DateTimeFormatter.ofPattern("EEE d MMM", java.util.Locale.ENGLISH))
        }
        val time = com.classvibe.app.parser.TimeUtils.formatFriendly(startMinutes)
        return when (kind) {
            Kind.CANCELLED -> "🚫 $course ($time) is CANCELLED $day."
            Kind.ROOM -> "📍 $course ($time) $day is in Room $room."
            Kind.NOTE -> "📢 $course ($time) $day: $message"
        } + (if (message.isNotBlank() && kind != Kind.NOTE) " $message" else "")
    }

    fun encode(): String {
        val clean = { s: String -> s.replace("|", "/").replace("\n", " ").trim().take(160) }
        val raw = listOf("CVU1", kind.name, date.toEpochDay().toString(), startMinutes.toString(),
            clean(course), clean(room), clean(message), clean(from)).joinToString("|")
        return Base64.getUrlEncoder().withoutPadding().encodeToString(raw.toByteArray(Charsets.UTF_8))
    }

    fun link(siteBase: String): String = siteBase.trimEnd('/') + "/u.html#" + encode()

    companion object {
        /** Accepts the code, a classvibe://update?d=… link, a …/u.html#… link, or a whole WhatsApp message containing one. */
        fun parse(text0: String): ClassUpdate? {
            // 🛡️ Links/QRs come from anyone – cap the size and clean every field before it's shown or saved.
            if (text0.length > 4000) return null
            val text = text0
            val code = Regex("""u\.html#([A-Za-z0-9_-]{8,})""").find(text)?.groupValues?.get(1)
                ?: Regex("""classvibe://update\?d=([A-Za-z0-9_-]{8,})""").find(text)?.groupValues?.get(1)
                ?: text.trim().takeIf { Regex("""^[A-Za-z0-9_-]{16,}$""").matches(it) }
                ?: return null
            return try {
                val raw = String(Base64.getUrlDecoder().decode(code), Charsets.UTF_8)
                val p = raw.split("|")
                if (p.size < 8 || p[0] != "CVU1") return null
                val date = LocalDate.ofEpochDay(p[2].toLong())
                val start = p[3].toInt()
                // Only updates for the near future make sense; anything else is a broken or fake link.
                val today = LocalDate.now()
                if (date.isBefore(today.minusDays(1)) || date.isAfter(today.plusDays(14)) || start !in 0 until 24 * 60) return null
                ClassUpdate(
                    kind = Kind.valueOf(p[1]), date = date, startMinutes = start,
                    course = InputGuard.shortText(p[4], 80), room = InputGuard.shortText(p[5], 20),
                    message = InputGuard.shortText(p[6], 160), from = InputGuard.shortText(p[7], 30)
                ).takeIf { it.course.isNotBlank() }
            } catch (e: Exception) {
                null
            }
        }

        /** Which of MY classes the update is about: same subject (fuzzy), running that day, closest start time. */
        fun match(u: ClassUpdate, mine: List<ClassSchedule>, prefs: AppPrefs): ClassSchedule? {
            val day = ClassCalendar.timetableDay(u.date, prefs)
            val sameDay = mine.filter { it.dayOfWeek == day }
            val name = com.classvibe.app.parser.FuzzyMatcher.bestCourse(u.course, sameDay.map { it.course }.distinct())
                ?.takeIf { it.score >= 0.75 }?.value ?: return null
            return sameDay.filter { it.course == name }.minByOrNull { kotlin.math.abs(it.startMinutes - u.startMinutes) }
        }
    }
}
