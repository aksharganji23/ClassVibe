package com.classvibe.app.ui.screens

import android.content.Intent
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.classvibe.app.data.ClassSchedule
import com.classvibe.app.data.ClassUpdate
import com.classvibe.app.ui.components.QrCode
import java.time.LocalDate

/** 📢 Class rep / teacher: tell the class "cancelled", "room changed" or a note – as a WhatsApp link or QR. */
@Composable
fun ClassUpdateDialog(c: ClassSchedule, today: LocalDate, siteBase: String, defaultFrom: String, onDismiss: () -> Unit) {
    val context = LocalContext.current
    var kind by remember { mutableStateOf(ClassUpdate.Kind.CANCELLED) }
    var tomorrow by remember { mutableStateOf(false) }
    var room by remember { mutableStateOf("") }
    var message by remember { mutableStateOf("") }
    var from by remember { mutableStateOf(defaultFrom) }
    var showQr by remember { mutableStateOf(false) }

    val update = ClassUpdate(
        kind = kind, date = if (tomorrow) today.plusDays(1) else today, startMinutes = c.startMinutes,
        course = c.course, room = room.trim(), message = message.trim(), from = from.trim()
    )
    val valid = when (kind) {
        ClassUpdate.Kind.ROOM -> room.isNotBlank()
        ClassUpdate.Kind.NOTE -> message.isNotBlank()
        else -> true
    }
    val link = update.link(siteBase)

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("📢 Tell the class – ${c.course}") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    ClassUpdate.Kind.entries.forEach { k ->
                        FilterChip(selected = kind == k, onClick = { kind = k }, label = { Text(k.emoji + " " + k.label.substringBefore(' ')) })
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    FilterChip(selected = !tomorrow, onClick = { tomorrow = false }, label = { Text("Today") })
                    FilterChip(selected = tomorrow, onClick = { tomorrow = true }, label = { Text("Tomorrow") })
                }
                if (kind == ClassUpdate.Kind.ROOM) OutlinedTextField(room, { room = it.take(30) }, label = { Text("New room") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(
                    message, { message = it.take(160) },
                    label = { Text(if (kind == ClassUpdate.Kind.NOTE) "Announcement" else "Extra note (optional)") },
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(from, { from = it.take(30) }, label = { Text("Your name (optional)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                if (valid) Text(update.humanText(), style = MaterialTheme.typography.bodyMedium)
                if (showQr && valid) {
                    QrCode.generate(link)?.let { img ->
                        Image(img, contentDescription = "QR", modifier = Modifier.size(220.dp).background(Color.White).padding(8.dp).align(Alignment.CenterHorizontally))
                    }
                    Text("Classmates scan this with ClassVibe (⚙️ → QR sharing → Scan) or any camera.", style = MaterialTheme.typography.bodySmall)
                }
            }
        },
        confirmButton = {
            TextButton(enabled = valid, onClick = {
                val text = update.humanText() + (if (update.from.isNotBlank()) " – ${update.from}" else "") +
                    "\n\n📲 Apply it in ClassVibe: $link"
                context.startActivity(
                    Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text), "Send to your class")
                )
                onDismiss()
            }) { Text("📤 Share") }
        },
        dismissButton = {
            Row {
                TextButton(enabled = valid, onClick = { showQr = !showQr }) { Text(if (showQr) "Hide QR" else "🔳 QR") }
                TextButton(onClick = onDismiss) { Text("Close") }
            }
        }
    )
}
