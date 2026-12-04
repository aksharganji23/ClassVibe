package com.classvibe.app.data

import com.classvibe.app.parser.ClassDraft
import com.classvibe.app.parser.DayParser
import com.classvibe.app.parser.TimeUtils

/** 👯 Bunk buddy: when are you AND a friend both free? (Lunch, library, canteen plans…) */
object BunkBuddy {

    /** A friend's class: day 1..7, start/end minutes, subject. */
    data class Slot(val day: Int, val start: Int, val end: Int, val course: String = "")

    data class DayResult(val day: Int, val bothFree: List<IntRange>, val youFreeTheyBusy: List<IntRange>, val theyFreeYouBusy: List<IntRange>)

    fun fromClasses(list: List<ClassSchedule>) = list.map { Slot(it.dayOfWeek, it.startMinutes, it.endMinutes, it.course) }

    fun fromDrafts(list: List<ClassDraft>): List<Slot> = list.mapNotNull { d ->
        val day = DayParser.parse(d.day) ?: return@mapNotNull null
        val s = TimeUtils.parse(d.startTime) ?: return@mapNotNull null
        val e = TimeUtils.parse(d.endTime) ?: return@mapNotNull null
        if (e <= s) null else Slot(day, s, e, d.course)
    }

    /** Free ranges within [dayStart, dayEnd) given busy slots. */
    fun free(busy: List<Slot>, day: Int, dayStart: Int, dayEnd: Int): List<IntRange> {
        val b = busy.filter { it.day == day }.sortedBy { it.start }
        val out = mutableListOf<IntRange>()
        var t = dayStart
        for (s in b) {
            if (s.start > t) out += t until minOf(s.start, dayEnd)
            t = maxOf(t, s.end)
            if (t >= dayEnd) break
        }
        if (t < dayEnd) out += t until dayEnd
        return out.filter { !it.isEmpty() }
    }

    private fun intersect(a: List<IntRange>, b: List<IntRange>): List<IntRange> {
        val out = mutableListOf<IntRange>()
        for (x in a) for (y in b) {
            val s = maxOf(x.first, y.first); val e = minOf(x.last, y.last)
            if (e >= s) out += s..e
        }
        return out.sortedBy { it.first }
    }

    /**
     * Per day (Mon–Sat, only days where at least one of you has classes): common free time of ≥ [minMinutes],
     * inside the college day (from the earliest class to the latest class of you two).
     */
    fun compare(me: List<Slot>, friend: List<Slot>, minMinutes: Int = 30): List<DayResult> {
        val days = (me + friend).map { it.day }.distinct().sorted()
        return days.map { d ->
            val all = (me + friend).filter { it.day == d }
            val start = all.minOf { it.start }; val end = all.maxOf { it.end }
            val mine = free(me, d, start, end)
            val theirs = free(friend, d, start, end)
            val both = intersect(mine, theirs).filter { it.last - it.first + 1 >= minMinutes }
            val busyMine = invert(mine, start, end)
            val busyTheirs = invert(theirs, start, end)
            DayResult(
                d, both,
                intersect(mine, busyTheirs).filter { it.last - it.first + 1 >= minMinutes },
                intersect(theirs, busyMine).filter { it.last - it.first + 1 >= minMinutes }
            )
        }
    }

    private fun invert(free: List<IntRange>, start: Int, end: Int): List<IntRange> {
        val out = mutableListOf<IntRange>()
        var t = start
        for (f in free.sortedBy { it.first }) {
            if (f.first > t) out += t until f.first
            t = maxOf(t, f.last + 1)
        }
        if (t < end) out += t until end
        return out
    }

    fun rangeText(r: IntRange): String = TimeUtils.formatFriendly(r.first) + " – " + TimeUtils.formatFriendly(r.last + 1)
}
