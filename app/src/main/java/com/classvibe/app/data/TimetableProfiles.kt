package com.classvibe.app.data

import android.content.Context
import com.classvibe.app.notifications.ReminderScheduler
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * 🗂️ Multiple timetables (new semester, a friend's, lab batch A/B…).
 * The active one lives in the database as usual; the others are saved as small JSON files.
 * Switching keeps class IDs, so attendance stays linked to the right timetable.
 */
object TimetableProfiles {
    const val DEFAULT = "My timetable"

    private fun dir(context: Context) = File(context.filesDir, "timetables").apply { mkdirs() }
    private fun file(context: Context, name: String) = File(dir(context), safe(name) + ".json")
    private fun safe(name: String) = name.replace(Regex("""[^A-Za-z0-9 _\-]"""), "_").trim().take(40).ifBlank { "timetable" }

    /** All timetable names, active one included. */
    fun names(context: Context, active: String): List<String> =
        (listOf(active) + (dir(context).listFiles()?.filter { it.extension == "json" }?.mapNotNull { f ->
            runCatching { JSONObject(f.readText()).optString("name") }.getOrNull()?.ifBlank { null }
        } ?: emptyList())).distinct()

    fun classCount(context: Context, name: String): Int =
        runCatching { JSONObject(file(context, name).readText()).getJSONArray("classes").length() }.getOrDefault(0)

    private suspend fun snapshot(context: Context, name: String) {
        val db = AppDatabase.get(context)
        val p = AppSettings.get(context)
        val o = JSONObject().put("name", name)
            .put("semesterStart", p.semesterStartEpochDay ?: JSONObject.NULL)
            .put("semesterEnd", p.semesterEndEpochDay ?: JSONObject.NULL)
            .put("classes", JSONArray(db.scheduleDao().getAll().map { c ->
                JSONObject().put("id", c.id).put("dayOfWeek", c.dayOfWeek).put("startMinutes", c.startMinutes)
                    .put("endMinutes", c.endMinutes).put("course", c.course).put("classType", c.classType)
                    .put("room", c.room).put("instructor", c.instructor).put("weekParity", c.weekParity)
            }))
        file(context, name).writeText(o.toString())
    }

    /** Classes of a saved (not active) timetable – for 👯 bunk buddy. */
    fun classesOf(context: Context, name: String): List<ClassSchedule> = runCatching { load(context, name).first }.getOrDefault(emptyList())

    private fun load(context: Context, name: String): Triple<List<ClassSchedule>, Long?, Long?> {
        val f = file(context, name)
        if (!f.exists()) return Triple(emptyList(), null, null)
        val o = JSONObject(f.readText())
        val a = o.getJSONArray("classes")
        val classes = (0 until a.length()).map { i ->
            val c = a.getJSONObject(i)
            ClassSchedule(
                id = c.optLong("id", 0), dayOfWeek = c.getInt("dayOfWeek"), startMinutes = c.getInt("startMinutes"),
                endMinutes = c.getInt("endMinutes"), course = c.getString("course"), classType = c.optString("classType", "Lecture"),
                room = c.optString("room"), instructor = c.optString("instructor"), weekParity = c.optInt("weekParity", 0)
            )
        }
        val s = if (o.isNull("semesterStart")) null else o.optLong("semesterStart")
        val e = if (o.isNull("semesterEnd")) null else o.optLong("semesterEnd")
        return Triple(classes, s, e)
    }

    /** Saves the current timetable under [current], then loads [target] (empty if it's new). */
    suspend fun switchTo(context: Context, current: String, target: String) {
        if (current == target) return
        snapshot(context, current)
        val db = AppDatabase.get(context)
        db.scheduleDao().getAll().forEach { ReminderScheduler.cancelClass(context, it) }
        val (classes, s, e) = load(context, target)
        db.scheduleDao().replaceAll(classes)
        file(context, target).delete() // it's the active one now
        AppSettings.update(context) { p ->
            p[AppSettings.Keys.ACTIVE_TIMETABLE] = target
            if (s != null) p[AppSettings.Keys.SEM_START] = s else p.remove(AppSettings.Keys.SEM_START)
            if (e != null) p[AppSettings.Keys.SEM_END] = e else p.remove(AppSettings.Keys.SEM_END)
        }
        ReminderScheduler.rescheduleAll(context)
    }

    fun rename(context: Context, from: String, to: String) {
        val f = file(context, from)
        if (!f.exists()) return
        val o = JSONObject(f.readText()).put("name", to)
        file(context, to).writeText(o.toString())
        if (safe(from) != safe(to)) f.delete()
    }

    fun delete(context: Context, name: String) { file(context, name).delete() }
}
