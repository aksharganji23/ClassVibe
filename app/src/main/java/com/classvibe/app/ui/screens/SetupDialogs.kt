package com.classvibe.app.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.classvibe.app.data.DefaultTraining
import com.classvibe.app.parser.TimeUtils
import java.time.format.DateTimeFormatter
import java.util.Locale

private val D = DateTimeFormatter.ofPattern("d MMM", Locale.ENGLISH)

/**
 * 🎯 Placement training: asked once per training block. [askJoin] = false when the student is
 * already in training and only the track (🐍 / ☕) and room are missing.
 */
@Composable
fun TrainingSetupDialog(
    askJoin: Boolean,
    initialRoom: String,
    onSave: (track: String, room: String) -> Unit,
    onNo: () -> Unit
) {
    var track by remember { mutableStateOf("") }
    var room by remember { mutableStateOf(initialRoom) }
    AlertDialog(
        onDismissRequest = { },
        title = { Text(if (askJoin) "🎯 Placement training?" else "🎯 Pick your training track") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    (if (askJoin) "Are you in placement training? " else "") +
                        "Training runs ${DefaultTraining.FIRST.format(D)} – ${DefaultTraining.LAST.format(D)} " +
                        "(${DefaultTraining.DATES.size} days, Day 1 already done ✅) with the final exam on ${DefaultTraining.FINAL_EXAM.format(D)}. " +
                        "You'll get reminders, a daily LeetCode nudge and a Training tab.",
                    style = MaterialTheme.typography.bodyMedium
                )
                Text("Which training are you in?", style = MaterialTheme.typography.titleSmall)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(selected = track == "PYTHON", onClick = { track = "PYTHON" }, label = { Text("🐍 Python") })
                    FilterChip(selected = track == "JAVA", onClick = { track = "JAVA" }, label = { Text("☕ Java") })
                }
                if (track == "PYTHON") Text("Warning: Python reminders roast Python. Indentation won't save you 🐍🔥", style = MaterialTheme.typography.bodySmall)
                if (track == "JAVA") Text("Java reminders are verbose. Like Java. ☕", style = MaterialTheme.typography.bodySmall)
                OutlinedTextField(
                    room, { room = it.take(20) }, label = { Text("Classroom (optional, e.g. 8004)") },
                    singleLine = true, modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            TextButton(enabled = track.isNotEmpty(), onClick = { onSave(track, room) }) {
                Text(if (askJoin) "Yes, I'm in training" else "Save")
            }
        },
        dismissButton = { TextButton(onClick = onNo) { Text(if (askJoin) "No" else "Later") } }
    )
}

/** 🚌 Hosteller or day scholar? Day scholars set when they leave home. Asked once. */
@Composable
fun CommuteDialog(onSave: (kind: String, leaveHomeMinutes: Int) -> Unit) {
    var kind by remember { mutableStateOf("") }
    var minutes by remember { mutableStateOf(7 * 60 + 30) }
    AlertDialog(
        onDismissRequest = { },
        title = { Text("🚌 How do you get to college?") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(selected = kind == "HOSTEL", onClick = { kind = "HOSTEL" }, label = { Text("🏠 Hosteller") })
                    FilterChip(selected = kind == "DAY", onClick = { kind = "DAY" }, label = { Text("🚌 Day scholar") })
                }
                if (kind == "DAY") {
                    Text("When do you leave home to catch the bus / start for college?", style = MaterialTheme.typography.bodyMedium)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TextButton(onClick = { minutes = (minutes - 5).coerceAtLeast(4 * 60) }) { Text("− 5 min") }
                        Text(TimeUtils.formatFriendly(minutes), style = MaterialTheme.typography.headlineSmall)
                        TextButton(onClick = { minutes = (minutes + 5).coerceAtMost(12 * 60) }) { Text("+ 5 min") }
                    }
                    Text("You'll get a roast 10 min before and right at that time, on college days only.", style = MaterialTheme.typography.bodySmall)
                }
                if (kind == "HOSTEL") Text("Lucky you – walking distance. Class reminders are enough 😎", style = MaterialTheme.typography.bodySmall)
            }
        },
        confirmButton = {
            TextButton(enabled = kind.isNotEmpty(), onClick = { onSave(kind, if (kind == "DAY") minutes else -1) }) { Text("Save") }
        }
    )
}
