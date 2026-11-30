package com.classvibe.app.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.Checkbox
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.classvibe.app.data.ExamDraftRow
import com.classvibe.app.data.ExamType
import com.classvibe.app.parser.TimeUtils
import com.classvibe.app.ui.AppViewModel
import com.classvibe.app.ui.components.DateField
import com.classvibe.app.ui.components.TimeField
import java.time.format.DateTimeFormatter
import java.util.Locale

private val FMT: DateTimeFormatter = DateTimeFormatter.ofPattern("EEE, d MMM", Locale.ENGLISH)

/** 📝 Upload the exam timetable (date sheet) → tick your subjects → subject-wise exams + reminders. */
@Composable
fun ExamTimetableScreen(vm: AppViewModel, myCourses: List<String>, onDone: () -> Unit) {
    val ui by vm.examTimetable.collectAsState()
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> uri?.let(vm::readExamTimetable) }
    val types = arrayOf(
        "application/pdf", "image/*", "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
        "text/csv", "text/comma-separated-values", "text/plain"
    )
    var editing by remember { mutableStateOf<Int?>(null) }

    if (ui.busy) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                CircularProgressIndicator()
                Text(ui.progress ?: "Reading…")
            }
        }
        return
    }

    Column(Modifier.fillMaxSize()) {
        LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            item {
                Card(shape = RoundedCornerShape(22.dp)) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("📝 Exam timetable", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                        Text(
                            "Upload the exam schedule (PDF, photo/screenshot, Excel or CSV). ClassVibe picks out YOUR subjects, " +
                                "their dates and times (FN/AN too), then reminds you before each one.",
                            style = MaterialTheme.typography.bodyMedium
                        )
                        Text("Which exams are these?", style = MaterialTheme.typography.titleSmall)
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            items(listOf(ExamType.SEMESTER, ExamType.MID, ExamType.LAB, ExamType.SLIP_TEST, ExamType.OTHER)) { t ->
                                FilterChip(selected = ui.type == t, onClick = { vm.setExamTimetableType(t) }, label = { Text("${t.emoji} ${t.label}") })
                            }
                        }
                        Button(onClick = { picker.launch(types) }, modifier = Modifier.fillMaxWidth()) {
                            Text(if (ui.loaded) "📄 Choose another file" else "📄 Choose exam timetable")
                        }
                        ui.error?.let { Text("⚠️ $it", color = MaterialTheme.colorScheme.error) }
                    }
                }
            }
            if (ui.loaded) {
                item {
                    val mine = ui.rows.count { it.mine }
                    Text(
                        "Found $mine of your subjects" + (if (ui.rows.size > mine) " • ${ui.rows.size - mine} others (unticked)" else "") +
                            ". Tap a row to fix the subject, date or time.",
                        style = MaterialTheme.typography.bodyMedium
                    )
                }
                itemsIndexed(ui.rows) { i, r ->
                    Row(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp))
                            .background(if (r.mine) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceContainer)
                            .padding(horizontal = 4.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Checkbox(checked = r.selected, onCheckedChange = { vm.updateExamDraft(i, r.copy(selected = it)) })
                        Column(Modifier.weight(1f)) {
                            Text(r.course, style = MaterialTheme.typography.bodyLarge, fontWeight = if (r.mine) FontWeight.SemiBold else FontWeight.Normal)
                            Text(
                                r.date.format(FMT) + " • " + TimeUtils.formatFriendly(r.timeMinutes) +
                                    (if (r.durationMinutes > 0) "–" + TimeUtils.formatFriendly((r.timeMinutes + r.durationMinutes).coerceAtMost(1439)) else "") +
                                    (if (!r.mine) " • not in your timetable" else ""),
                                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        TextButton(onClick = { editing = i }) { Text("Edit") }
                    }
                }
            }
        }
        Row(Modifier.fillMaxWidth().padding(16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            OutlinedButton(onClick = { vm.closeExamTimetable(); onDone() }, modifier = Modifier.weight(1f)) { Text("Cancel") }
            Button(
                enabled = ui.rows.any { it.selected },
                onClick = { vm.saveExamTimetable(); onDone() },
                modifier = Modifier.weight(1f)
            ) { Text("✅ Add ${ui.rows.count { it.selected }} exams") }
        }
    }

    editing?.let { i ->
        ui.rows.getOrNull(i)?.let { r ->
            EditDraftDialog(r, myCourses, onSave = { vm.updateExamDraft(i, it); editing = null }, onDismiss = { editing = null })
        }
    }
}

@Composable
private fun EditDraftDialog(r: ExamDraftRow, myCourses: List<String>, onSave: (ExamDraftRow) -> Unit, onDismiss: () -> Unit) {
    var course by remember { mutableStateOf(r.course) }
    var date by remember { mutableStateOf(r.date) }
    var time by remember { mutableStateOf<Int?>(r.timeMinutes) }
    val slots = (7 * 60..18 * 60 step 30).toList()
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Edit exam") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(course, { course = it }, label = { Text("Subject") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                if (myCourses.isNotEmpty()) {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(myCourses) { c -> FilterChip(selected = course == c, onClick = { course = c }, label = { Text(c) }) }
                    }
                }
                DateField("Date", date, { date = it }, modifier = Modifier.fillMaxWidth())
                TimeField("Starts", time, slots, { time = it }, Modifier.fillMaxWidth())
                Text("Original row: ${r.raw.take(160)}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        },
        confirmButton = {
            TextButton(enabled = course.isNotBlank(), onClick = {
                onSave(r.copy(course = course.trim(), date = date, timeMinutes = time ?: r.timeMinutes, mine = course in myCourses || r.mine, selected = true))
            }) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}
