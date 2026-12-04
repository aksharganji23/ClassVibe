package com.classvibe.app.ui.screens

import android.content.Intent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.classvibe.app.feedback.Feedback
import com.classvibe.app.ui.AppViewModel
import com.classvibe.app.ui.components.LocalDockPadding

/** 💬 Rating + feedback + one optional feature idea → the developer's Google Sheet. */
@Composable
fun FeedbackScreen(vm: AppViewModel, onDone: () -> Unit) {
    val context = LocalContext.current
    var rating by rememberSaveable { mutableIntStateOf(0) }
    var text by rememberSaveable { mutableStateOf("") }
    var feature by rememberSaveable { mutableStateOf("") }
    var contact by rememberSaveable { mutableStateOf("") }
    val state by vm.feedbackState.collectAsState()
    var shared by remember { mutableStateOf(false) }
    val sent = shared || state == "sent" || state == "queued"
    androidx.compose.runtime.DisposableEffect(Unit) { onDispose { vm.resetFeedback() } }
    val canSend = rating > 0 || text.isNotBlank() || feature.isNotBlank()

    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp, 16.dp, 16.dp, 16.dp + LocalDockPadding.current),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        if (sent) {
            item {
                Card(shape = RoundedCornerShape(22.dp)) {
                    Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("🙏 Thank you!", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                        Text(
                            when (state) {
                                "sent" -> "✅ Received – it's in the feedback sheet."
                                "queued" -> "📶 You're offline – it will send by itself when you're back online."
                                else -> "Shared ✔️"
                            }
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(onClick = onDone) { Text("Done") }
                            TextButton(onClick = {
                                vm.resetFeedback(); shared = false
                                rating = 0; text = ""; feature = ""
                            }) { Text("Send another") }
                        }
                    }
                }
            }
            return@LazyColumn
        }
        item {
            Text("How's ClassVibe so far?", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            Text(
                "This is an early version – your feedback decides what gets built next.",
                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                (1..5).forEach { i ->
                    TextButton(onClick = { rating = i }) { Text(if (i <= rating) "⭐" else "☆", fontSize = 30.sp) }
                }
            }
            if (rating > 0) Text(
                listOf("", "😬 Ouch – tell me what went wrong", "🤔 Needs work", "🙂 Decent", "😄 Nice!", "🤩 Love it!")[rating],
                style = MaterialTheme.typography.bodyMedium
            )
        }
        item {
            OutlinedTextField(
                text, { text = it.take(Feedback.MAX_TEXT) },
                label = { Text("Your feedback") },
                placeholder = { Text("What do you like? What's annoying or broken?") },
                modifier = Modifier.fillMaxWidth().heightIn(min = 140.dp)
            )
        }
        item {
            OutlinedTextField(
                feature, { feature = it.take(Feedback.MAX_FEATURE) },
                label = { Text("💡 Suggest one feature (optional)") },
                placeholder = { Text("One thing you'd love ClassVibe to do") },
                modifier = Modifier.fillMaxWidth().heightIn(min = 90.dp)
            )
        }
        item {
            OutlinedTextField(
                contact, { contact = it.take(120) },
                label = { Text("Name or email (optional)") },
                supportingText = { Text("Only if you want a reply.") },
                singleLine = true, modifier = Modifier.fillMaxWidth()
            )
        }
        item {
            Button(
                enabled = canSend && state != "sending",
                onClick = {
                    val json = Feedback.payload(rating, text, feature, contact)
                    if (Feedback.configured) {
                        vm.sendFeedback(json)
                    } else {
                        // No sheet configured in this build → share it instead (WhatsApp, email…).
                        val body = buildString {
                            append("ClassVibe feedback\n")
                            if (rating > 0) append("Rating: ").append("⭐".repeat(rating)).append('\n')
                            if (text.isNotBlank()) append("Feedback: ").append(text.trim()).append('\n')
                            if (feature.isNotBlank()) append("Feature idea: ").append(feature.trim()).append('\n')
                            append("App ").append(com.classvibe.app.BuildConfig.VERSION_NAME)
                        }
                        context.startActivity(
                            Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, body), "Send feedback")
                        )
                        shared = true
                    }
                },
                modifier = Modifier.fillMaxWidth()
            ) { Text(if (state == "sending") "⏳ Sending…" else "📨 Send feedback") }
            state?.takeIf { it.startsWith("error:") }?.let {
                Text("⚠️ " + it.removePrefix("error:"), color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(top = 6.dp))
            }
            Text(
                "Sent: your rating, text, app version and phone model. Never your timetable or attendance.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 6.dp)
            )
        }
    }
}
