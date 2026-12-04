package com.classvibe.app.ui.screens

import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.classvibe.app.data.BunkBuddy
import com.classvibe.app.data.ClassSchedule
import com.classvibe.app.data.TimetableProfiles
import com.classvibe.app.parser.CsvTimetableParser
import com.classvibe.app.parser.DayParser

/** 👯 Compare your timetable with a friend's: when are you both free? */
@Composable
fun BunkBuddyScreen(mine: List<ClassSchedule>, savedTimetables: List<String>, activeName: String) {
    val context = LocalContext.current
    var friendText by remember { mutableStateOf("") }
    var source by remember { mutableStateOf<String?>(null) }
    var friend by remember { mutableStateOf<List<BunkBuddy.Slot>?>(null) }
    var error by remember { mutableStateOf<String?>(null) }

    fun loadText(t: String) {
        val drafts = runCatching { CsvTimetableParser.parse(t).drafts }.getOrDefault(emptyList())
        val slots = BunkBuddy.fromDrafts(drafts)
        if (slots.isEmpty()) { error = "That doesn't look like a ClassVibe timetable. Ask your friend for ⚙️ → 💾 Backup & sharing → 📤 Share timetable."; friend = null }
        else { error = null; friend = slots; source = "Friend's timetable (${slots.size} classes)" }
    }

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            Card(shape = RoundedCornerShape(22.dp)) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("👯 Bunk buddy", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                    Text(
                        "Find time when you and a friend are BOTH free – lunch, library, canteen, project work. " +
                            "Your friend shares their timetable (⚙️ → 💾 Backup & sharing → 📤 Share timetable); copy it and paste here.",
                        style = MaterialTheme.typography.bodyMedium
                    )
                    OutlinedTextField(
                        friendText, { friendText = it }, label = { Text("Paste friend's timetable") },
                        modifier = Modifier.fillMaxWidth().heightIn(min = 90.dp, max = 160.dp)
                    )
                    androidx.compose.foundation.layout.Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = {
                            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                            friendText = cm.primaryClip?.getItemAt(0)?.coerceToText(context)?.toString().orEmpty()
                            if (friendText.isNotBlank()) loadText(friendText)
                        }) { Text("📋 Paste") }
                        Button(enabled = friendText.isNotBlank(), onClick = { loadText(friendText) }) { Text("Compare") }
                    }
                    val others = savedTimetables.filter { it != activeName }
                    if (others.isNotEmpty()) {
                        Text("…or compare with a saved timetable:", style = MaterialTheme.typography.bodySmall)
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            items(others) { n ->
                                FilterChip(selected = source == n, onClick = {
                                    val slots = BunkBuddy.fromClasses(TimetableProfiles.classesOf(context, n))
                                    if (slots.isEmpty()) error = "\"$n\" has no classes yet." else { error = null; friend = slots; source = n }
                                }, label = { Text(n) })
                            }
                        }
                    }
                    error?.let { Text("⚠️ $it", color = MaterialTheme.colorScheme.error) }
                }
            }
        }
        val f = friend
        if (f != null) {
            val mySlots = BunkBuddy.fromClasses(mine)
            val results = BunkBuddy.compare(mySlots, f)
            item { Text("Compared with: $source", style = MaterialTheme.typography.titleMedium) }
            if (results.all { it.bothFree.isEmpty() }) item { Text("😅 No common free time of 30+ minutes during college hours.") }
            items(results) { r ->
                Card(shape = RoundedCornerShape(18.dp), modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(DayParser.name(r.day), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                        if (r.bothFree.isEmpty()) Text("No common free slot", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        r.bothFree.forEach { Text("🟢 Both free: ${BunkBuddy.rangeText(it)}") }
                        r.youFreeTheyBusy.forEach { Text("🙋 Only you free: ${BunkBuddy.rangeText(it)}", style = MaterialTheme.typography.bodySmall) }
                        r.theyFreeYouBusy.forEach { Text("👀 Only friend free: ${BunkBuddy.rangeText(it)}", style = MaterialTheme.typography.bodySmall) }
                    }
                }
            }
        }
    }
}
