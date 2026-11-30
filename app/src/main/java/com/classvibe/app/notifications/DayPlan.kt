package com.classvibe.app.notifications

import com.classvibe.app.data.ClassSchedule
import com.classvibe.app.data.Exam
import com.classvibe.app.data.ExamType
import com.classvibe.app.parser.TimeUtils

/** Pure helpers for the smart morning summary and exam-day mode ("what to carry", day shape). */
object DayPlan {

    /** What to take to an exam. */
    fun examChecklist(exam: Exam): List<String> = buildList {
        when (exam.examType) {
            ExamType.SEMESTER -> { add("🎫 Hall ticket"); add("🪪 College ID card") }
            ExamType.MID, ExamType.OTHER -> add("🪪 College ID card")
            ExamType.LAB -> { add("🪪 College ID card"); add("📓 Lab record / observation book"); add("🥼 Lab coat (if your lab needs it)") }
            ExamType.SLIP_TEST, ExamType.QUIZ -> add("🪪 College ID card")
            ExamType.VIVA -> { add("🪪 College ID card"); add("📓 Record / project report") }
            ExamType.ASSIGNMENT -> add("📄 The finished assignment (printed / uploaded)")
        }
        if (exam.examType != ExamType.ASSIGNMENT && exam.examType != ExamType.VIVA) {
            add("🖊️ 2 pens + pencil, eraser, scale")
            if (needsCalculator(exam.course)) add("🧮 Calculator (allowed model)")
        }
        add("💧 Water bottle")
    }

    /** Subjects where a calculator is usually needed. */
    fun needsCalculator(course: String): Boolean {
        val c = course.lowercase()
        return listOf("math", "statistic", "probability", "physics", "chemistry", "electr", "circuit", "signal",
            "mechanic", "thermo", "aptitude", "quantitative", "numerical", "accounts", "finance", "econom", "survey",
            "fluid", "structur", "control").any { it in c }
    }

    /** "Reach by 9:15 (15 min early)" for an exam. */
    fun reachBy(exam: Exam, earlyMinutes: Int = 15): String =
        TimeUtils.formatFriendly((exam.timeMinutes - earlyMinutes).coerceAtLeast(0))

    /** What to carry for today's classes + exams, without duplicates. */
    fun carryToday(classes: List<ClassSchedule>, examsToday: List<Exam>): List<String> {
        val out = LinkedHashSet<String>()
        examsToday.sortedBy { it.timeMinutes }.forEach { e -> examChecklist(e).filter { !it.startsWith("💧") }.forEach { out += it } }
        val labs = classes.filter { isLab(it) }
        if (labs.isNotEmpty()) {
            out += "📓 Record / observation for " + labs.map { it.course.shortName() }.distinct().joinToString(", ")
        }
        if (classes.any { needsCalculator(it.course) }) out += "🧮 Calculator"
        if (classes.size >= 4) out += "🍱 Lunch / snacks – long day"
        if (classes.isNotEmpty() || examsToday.isNotEmpty()) out += "💧 Water bottle"
        return out.toList()
    }

    fun isLab(c: ClassSchedule): Boolean = c.classType.lowercase().let { "lab" in it || "practical" in it }

    /** "4 classes · 9:30 – 16:30 · 1 lab · 1 free period" */
    fun dayShape(classes: List<ClassSchedule>): String {
        if (classes.isEmpty()) return ""
        val sorted = classes.sortedBy { it.startMinutes }
        val labs = sorted.count { isLab(it) }
        var free = 0
        sorted.zipWithNext().forEach { (a, b) -> if (b.startMinutes - a.endMinutes >= 30) free++ }
        return buildList {
            add("${sorted.size} class" + if (sorted.size == 1) "" else "es")
            add(TimeUtils.formatFriendly(sorted.first().startMinutes) + " – " + TimeUtils.formatFriendly(sorted.maxOf { it.endMinutes }))
            if (labs > 0) add("$labs lab" + if (labs == 1) "" else "s")
            if (free > 0) add("$free free period" + if (free == 1) "" else "s")
        }.joinToString(" · ")
    }

    private fun String.shortName(): String {
        val words = split(' ', '-', '&').filter { it.length > 2 && it.lowercase() !in setOf("and", "the", "for", "lab") }
        return if (length <= 18 || words.size < 2) this else words.joinToString("") { it.first().uppercase() }
    }
}
