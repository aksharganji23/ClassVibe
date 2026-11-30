package com.classvibe.app.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.classvibe.app.data.AppPrefs
import com.classvibe.app.data.CalDay
import com.classvibe.app.data.CalKind
import com.classvibe.app.data.CalendarPlan
import com.classvibe.app.ui.AppViewModel
import com.classvibe.app.ui.components.LocalDockPadding
import java.time.format.DateTimeFormatter
import java.util.Locale

private val ROW_FMT: DateTimeFormatter = DateTimeFormatter.ofPattern("d MMM, EEE", Locale.ENGLISH)
private val MONTH_FMT: DateTimeFormatter = DateTimeFormatter.ofPattern("MMMM yyyy", Locale.ENGLISH)

/** 📅 Upload → review → save the college's semester calendar. */
@Composable
fun CalendarImportScreen(vm: AppViewModel, prefs: AppPrefs, onDone: () -> Unit) {
    val ui by vm.calendarUi.collectAsState()
    val saved by vm.savedCalendar.collectAsState()
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> uri?.let(vm::readCalendar) }
    val types = arrayOf(
        "application/pdf", "image/*",
        "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet", "application/vnd.ms-excel",
        "text/csv", "text/comma-separated-values", "text/plain"
    )

    when {
        ui.busy -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(14.dp)) {
                CircularProgressIndicator()
                Text(ui.progress ?: "Reading…", style = MaterialTheme.typography.bodyLarge)
                Text("Everything happens on your phone – nothing is uploaded.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        ui.table != null -> Review(vm, ui, onSaved = onDone)
        else -> LazyColumn(
            Modifier.fillMaxSize(),
            contentPadding = PaddingValues(16.dp, 16.dp, 16.dp, 16.dp + LocalDockPadding.current),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                Card(shape = RoundedCornerShape(22.dp)) {
                    Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("📅 Semester calendar", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                        Text(
                            "Upload the day-wise academic calendar your college gives (PDF, photo/screenshot, Excel .xlsx or CSV). " +
                                "ClassVibe finds holidays, exam weeks, the first and last teaching days, swapped working days and " +
                                "\"no classes from … to …\" slots – then reminders and attendance follow the real class days.",
                            style = MaterialTheme.typography.bodyMedium
                        )
                        Button(onClick = { picker.launch(types) }, modifier = Modifier.fillMaxWidth()) {
                            Text(if (saved.isEmpty()) "📄 Choose calendar file" else "📄 Upload a new calendar")
                        }
                        ui.error?.let { Text("⚠️ $it", color = MaterialTheme.colorScheme.error) }
                    }
                }
            }
            if (saved.isNotEmpty()) item {
                val plan = remember(saved) { CalendarPlan.build(saved) }
                Card(shape = RoundedCornerShape(22.dp)) {
                    Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("✅ Current calendar", style = MaterialTheme.typography.titleMedium)
                        Text(prefs.calendarSummary.ifBlank { "${plan.classDays} class days" }, style = MaterialTheme.typography.bodyMedium)
                        plan.exams.filter { it.kind != CalKind.EXAM_SUPPLY }.forEach {
                            Text("${it.kind.emoji} ${it.label}: ${CalendarPlan.rangeText(it.from, it.to)}", style = MaterialTheme.typography.bodySmall)
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(onClick = vm::editSavedCalendar) { Text("👀 View / edit") }
                            OutlinedButton(onClick = vm::removeCalendar) { Text("🗑️ Remove") }
                        }
                    }
                }
            }
            item {
                Text(
                    "Tips: the original PDF works best. For photos, keep the page flat and the text sharp. " +
                        "Only the dates and your column are used.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun Review(vm: AppViewModel, ui: AppViewModel.CalendarImportUi, onSaved: () -> Unit) {
    val table = ui.table ?: return
    var onlyCheck by remember { mutableStateOf(false) }
    var hideWeekends by remember { mutableStateOf(true) }
    var editing by remember { mutableStateOf<CalDay?>(null) }
    val plan = remember(ui.days) { CalendarPlan.build(ui.days) }
    val shown = ui.days.filter { d ->
        (!onlyCheck || d.confidence < 2) && (!hideWeekends || !(d.kind == CalKind.WEEKEND && d.title == "Weekend" && d.note.isBlank()))
    }
    val toCheck = ui.days.count { it.confidence < 2 }

    Column(Modifier.fillMaxSize()) {
        LazyColumn(
            Modifier.weight(1f),
            contentPadding = PaddingValues(16.dp, 12.dp, 16.dp, 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            item {
                Card(shape = RoundedCornerShape(22.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text("Found ${ui.days.size} days", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        val s = plan.semesterStart; val e = plan.semesterEnd
                        if (s != null && e != null) Text("📚 Classes: ${CalendarPlan.rangeText(s, e)} • ${plan.classDays} class days")
                        plan.exams.forEach { Text("${it.kind.emoji} ${it.label}: ${CalendarPlan.rangeText(it.from, it.to)}") }
                        val hol = plan.holidays.count { h -> ui.days.any { it.kind == CalKind.HOLIDAY && !it.date.isBefore(h.from) && !it.date.isAfter(h.to) } }
                        Text("🏖️ $hol holidays • ⏸️ ${plan.windows.size} days with a no-class slot" + if (plan.swaps.isNotEmpty()) " • 🔄 ${plan.swaps.size} swapped days" else "")
                        if (toCheck > 0) Text("🟡 $toCheck day(s) need a quick check – tap to fix.", color = MaterialTheme.colorScheme.onPrimaryContainer)
                    }
                }
            }
            if (table.audienceIndexes.isNotEmpty()) item {
                Text("Whose column should I follow?", style = MaterialTheme.typography.titleSmall)
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 6.dp)) {
                    item { FilterChip(selected = ui.audience == null, onClick = { vm.setCalendarAudience(null) }, label = { Text("Description only") }) }
                    items(table.audienceIndexes) { i ->
                        FilterChip(selected = ui.audience == i, onClick = { vm.setCalendarAudience(i) }, label = { Text(table.headers[i]) })
                    }
                }
            }
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(selected = onlyCheck, onClick = { onlyCheck = !onlyCheck }, label = { Text("🟡 Needs check ($toCheck)") })
                    FilterChip(selected = hideWeekends, onClick = { hideWeekends = !hideWeekends }, label = { Text("Hide plain weekends") })
                }
            }
            var lastMonth = ""
            shown.forEach { d ->
                val m = d.date.format(MONTH_FMT)
                if (m != lastMonth) {
                    lastMonth = m
                    item(key = "m$m") { Text(m, style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 8.dp)) }
                }
                item(key = d.date.toEpochDay()) { DayRow(d) { editing = d } }
            }
        }
        Row(
            Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 16.dp + LocalDockPadding.current),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            OutlinedButton(onClick = vm::closeCalendarImport, modifier = Modifier.weight(1f)) { Text("Cancel") }
            Button(onClick = { vm.saveCalendar(); onSaved() }, modifier = Modifier.weight(1f)) { Text("✅ Save calendar") }
        }
    }

    editing?.let { d -> EditDayDialog(d, onSave = { vm.editCalendarDay(it); editing = null }, onDismiss = { editing = null }) }
}

@Composable
private fun DayRow(d: CalDay, onClick: () -> Unit) {
    val dot = when (d.confidence) { 2 -> Color(0xFF2E7D32); 1 -> Color(0xFFF9A825); else -> Color(0xFFC62828) }
    val tint = when (d.kind) {
        CalKind.CLASS -> MaterialTheme.colorScheme.surfaceContainer
        CalKind.HOLIDAY -> Color(0xFF2E7D32).copy(alpha = 0.16f)
        CalKind.EXAM_MID, CalKind.EXAM_END, CalKind.EXAM_LAB, CalKind.EXAM_SUPPLY -> Color(0xFFE65100).copy(alpha = 0.16f)
        else -> MaterialTheme.colorScheme.surfaceContainerLow
    }
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(tint).clickable(onClick = onClick).padding(12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(Modifier.size(10.dp).clip(CircleShape).background(dot))
        Spacer(Modifier.width(10.dp))
        Text(d.date.format(ROW_FMT), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.width(96.dp))
        Column(Modifier.weight(1f)) {
            Text("${d.kind.emoji} ${d.title}", style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
            val extra = buildList {
                d.noClassWindows.forEach { w -> add("⏸️ no classes ${com.classvibe.app.parser.TimeUtils.formatFriendly(w.first)}–${com.classvibe.app.parser.TimeUtils.formatFriendly(w.last + 1)}") }
                if (d.note.isNotBlank()) add(d.note)
            }.joinToString(" • ")
            if (extra.isNotBlank()) Text(extra, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun EditDayDialog(d: CalDay, onSave: (CalDay) -> Unit, onDismiss: () -> Unit) {
    var kind by remember { mutableStateOf(d.kind) }
    var title by remember { mutableStateOf(d.title) }
    var follow by remember { mutableStateOf(d.followDay) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(d.date.format(ROW_FMT)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (d.note.isNotBlank()) Text(d.note, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text("This day is…", style = MaterialTheme.typography.titleSmall)
                CalKind.entries.chunked(2).forEach { pair ->
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        pair.forEach { k -> FilterChip(selected = kind == k, onClick = { kind = k }, label = { Text("${k.emoji} ${k.label}") }) }
                    }
                }
                OutlinedTextField(title, { title = it }, label = { Text("Name") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                if (kind == CalKind.CLASS) {
                    Text("Which timetable runs this day?", style = MaterialTheme.typography.titleSmall)
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        FilterChip(selected = follow == null, onClick = { follow = null }, label = { Text("Normal") })
                        listOf("M", "T", "W", "T", "F", "S").forEachIndexed { i, l ->
                            FilterChip(selected = follow == i + 1, onClick = { follow = i + 1 }, label = { Text(l) })
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = { onSave(d.copy(kind = kind, title = title.trim().ifBlank { kind.label }, followDay = if (kind == CalKind.CLASS) follow else null)) }) { Text("Save") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}
