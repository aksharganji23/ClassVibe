package com.classvibe.app.ui.screens

import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color as AColor
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import android.widget.Toast
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.rememberTransformableState
import androidx.compose.foundation.gestures.transformable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import com.classvibe.app.data.CalDay
import com.classvibe.app.data.CalKind
import com.classvibe.app.data.CalendarPlan
import com.classvibe.app.data.CalendarStore
import com.classvibe.app.parser.TimeUtils
import com.classvibe.app.ui.components.LocalDockPadding
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale

private val MONTH: DateTimeFormatter = DateTimeFormatter.ofPattern("MMMM yyyy", Locale.ENGLISH)
private val DAY_FULL: DateTimeFormatter = DateTimeFormatter.ofPattern("EEEE, d MMMM", Locale.ENGLISH)

private fun kindColor(k: CalKind): Color = when (k) {
    CalKind.CLASS -> Color(0xFF1E88E5)
    CalKind.HOLIDAY -> Color(0xFF43A047)
    CalKind.WEEKEND -> Color(0xFF757575)
    CalKind.EXAM_MID, CalKind.EXAM_END, CalKind.EXAM_LAB -> Color(0xFFEF6C00)
    CalKind.EXAM_SUPPLY -> Color(0xFF8D6E63)
    CalKind.ORIENTATION -> Color(0xFF8E24AA)
    CalKind.OFF -> Color(0xFF546E7A)
}

/** 📅 The imported semester calendar in ClassVibe's style, with "View original". */
@Composable
fun CalendarTabScreen(
    days: List<CalDay>, today: LocalDate, onEdit: () -> Unit,
    onAttachOriginal: (android.net.Uri, (Boolean) -> Unit) -> Unit = { _, _ -> },
    weekStartsSunday: Boolean = true
) {
    val context = LocalContext.current
    // Checked once (file I/O), not on every recomposition.
    var hasOriginal by remember { mutableStateOf(CalendarStore.original(context) != null) }
    var showOriginal by remember { mutableStateOf(false) }
    val attachPicker = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.OpenDocument()
    ) { uri -> if (uri != null) onAttachOriginal(uri) { ok -> if (ok) { hasOriginal = true; showOriginal = true } } }
    val byDate = remember(days) { days.associateBy { it.date } }
    val plan = remember(days) { CalendarPlan.build(days) }
    var month by remember { mutableStateOf(YearMonth.from(today)) }
    var picked by remember { mutableStateOf<CalDay?>(byDate[today]) }
    val first = days.minOfOrNull { it.date }?.let { YearMonth.from(it) }
    val last = days.maxOfOrNull { it.date }?.let { YearMonth.from(it) }

    if (showOriginal) {
        OriginalViewer(onClose = { showOriginal = false })
        return
    }

    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp, 16.dp, 16.dp, 16.dp + LocalDockPadding.current),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // ------------------------------------------------ coming up
        item {
            Card(shape = RoundedCornerShape(24.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("📅 Semester calendar", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                    val s = plan.semesterStart; val e = plan.semesterEnd
                    if (s != null && e != null) {
                        val left = days.count { it.kind.classes && !it.date.isBefore(today) && !it.date.isAfter(e) }
                        Text("📚 Classes ${CalendarPlan.rangeText(s, e)} • $left class days left")
                    }
                    days.firstOrNull { it.kind == CalKind.HOLIDAY && !it.date.isBefore(today) }?.let { h ->
                        val n = ChronoUnit.DAYS.between(today, h.date)
                        Text("🏖️ Next holiday: ${h.title} – " + when (n) { 0L -> "today"; 1L -> "tomorrow"; else -> "in $n days (${h.date.format(DateTimeFormatter.ofPattern("d MMM", Locale.ENGLISH))})" })
                    }
                    plan.exams.filter { it.kind != CalKind.EXAM_SUPPLY && !it.to.isBefore(today) }.take(2).forEach { p ->
                        Text("${p.kind.emoji} ${p.label}: ${CalendarPlan.rangeText(p.from, p.to)}")
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 6.dp)) {
                        if (hasOriginal) {
                            OutlinedButton(onClick = { showOriginal = true }) { Text("📄 View original") }
                        } else {
                            OutlinedButton(onClick = {
                                attachPicker.launch(arrayOf("application/pdf", "image/*", "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet", "text/*"))
                            }) { Text("📎 Attach original") }
                        }
                        OutlinedButton(onClick = onEdit) { Text("✏️ Edit") }
                    }
                }
            }
        }

        // ------------------------------------------------ month grid
        item {
            Card(shape = RoundedCornerShape(24.dp)) {
                Column(Modifier.padding(12.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        TextButton(enabled = first == null || month > first, onClick = { month = month.minusMonths(1) }) { Text("‹") }
                        Text(month.atDay(1).format(MONTH), style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center, modifier = Modifier.weight(1f))
                        TextButton(enabled = last == null || month < last, onClick = { month = month.plusMonths(1) }) { Text("›") }
                    }
                    Row {
                        (if (weekStartsSunday) listOf("S", "M", "T", "W", "T", "F", "S") else listOf("M", "T", "W", "T", "F", "S", "S")).forEach {
                            Text(it, Modifier.weight(1f), textAlign = TextAlign.Center, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    val firstDay = month.atDay(1)
                    // Empty cells before the 1st: Sunday-first (S M T W T F S) or Monday-first.
                    val lead = if (weekStartsSunday) firstDay.dayOfWeek.value % 7 else firstDay.dayOfWeek.value - 1
                    val cells = lead + month.lengthOfMonth()
                    (0 until (cells + 6) / 7).forEach { week ->
                        Row {
                            (0 until 7).forEach { col ->
                                val i = week * 7 + col - lead
                                Box(Modifier.weight(1f).aspectRatio(1f).padding(2.dp), contentAlignment = Alignment.Center) {
                                    if (i in 0 until month.lengthOfMonth()) {
                                        val date = firstDay.plusDays(i.toLong())
                                        val d = byDate[date]
                                        val isToday = date == today
                                        val sel = picked?.date == date
                                        val bg = d?.let { kindColor(it.kind).copy(alpha = if (it.kind == CalKind.CLASS) 0.12f else 0.28f) } ?: Color.Transparent
                                        Box(
                                            Modifier.fillMaxSize().clip(RoundedCornerShape(10.dp)).background(bg)
                                                .then(if (isToday) Modifier.border(2.dp, MaterialTheme.colorScheme.primary, RoundedCornerShape(10.dp)) else Modifier)
                                                .then(if (sel) Modifier.border(2.dp, MaterialTheme.colorScheme.onSurface, RoundedCornerShape(10.dp)) else Modifier)
                                                .clickable { picked = d ?: CalDay(date, CalKind.OFF, "Not in the calendar", confidence = 2) },
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                                Text("${date.dayOfMonth}", style = MaterialTheme.typography.bodyMedium, fontWeight = if (isToday) FontWeight.Bold else FontWeight.Normal)
                                                val mark = when {
                                                    d == null -> ""
                                                    d.noClassWindows.isNotEmpty() -> "⏸️"
                                                    d.followDay != null -> "🔄"
                                                    d.kind == CalKind.CLASS || d.kind == CalKind.WEEKEND -> ""
                                                    else -> d.kind.emoji
                                                }
                                                if (mark.isNotEmpty()) Text(mark, style = MaterialTheme.typography.labelSmall)
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                    // Legend
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.padding(top = 8.dp)) {
                        listOf(CalKind.CLASS to "Class", CalKind.HOLIDAY to "Holiday", CalKind.EXAM_END to "Exam", CalKind.WEEKEND to "Off").forEach { (k, l) ->
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Box(Modifier.size(10.dp).clip(CircleShape).background(kindColor(k)))
                                Text(" $l", style = MaterialTheme.typography.labelSmall)
                            }
                        }
                    }
                }
            }
        }

        // ------------------------------------------------ the tapped day
        picked?.let { d ->
            item {
                Card(shape = RoundedCornerShape(20.dp)) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(d.date.format(DAY_FULL), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        Text("${d.kind.emoji} ${d.title}", style = MaterialTheme.typography.bodyLarge)
                        d.noClassWindows.forEach { w -> Text("⏸️ No classes ${TimeUtils.formatFriendly(w.first)} – ${TimeUtils.formatFriendly(w.last + 1)}") }
                        if (d.note.isNotBlank()) d.note.split(" • ").forEach { Text("• $it", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                    }
                }
            }
        }

        // ------------------------------------------------ list of special days this month
        val special = days.filter { YearMonth.from(it.date) == month && (it.kind != CalKind.CLASS || it.noClassWindows.isNotEmpty() || it.followDay != null) && !(it.kind == CalKind.WEEKEND && it.title == "Weekend") }
        if (special.isNotEmpty()) item { Text("This month", style = MaterialTheme.typography.titleMedium) }
        items(special, key = { it.date.toEpochDay() }) { d ->
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(kindColor(d.kind).copy(alpha = 0.14f)).clickable { picked = d }.padding(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(d.date.format(DateTimeFormatter.ofPattern("d MMM, EEE", Locale.ENGLISH)), modifier = Modifier.padding(end = 12.dp), style = MaterialTheme.typography.bodyMedium)
                Text(
                    "${d.kind.emoji} ${d.title}" + (d.noClassWindows.firstOrNull()?.let { " • ⏸️ ${TimeUtils.formatFriendly(it.first)}–${TimeUtils.formatFriendly(it.last + 1)}" } ?: ""),
                    style = MaterialTheme.typography.bodyMedium
                )
            }
        }
    }
}

/** Shows the uploaded calendar as it was: PDF pages / photo in the app (pinch to zoom), Excel/CSV in another app. */
@Composable
fun OriginalViewer(onClose: () -> Unit) {
    val context = LocalContext.current
    val original = remember { CalendarStore.original(context) }
    var pages by remember { mutableStateOf<List<Bitmap>?>(null) }
    var scale by remember { mutableFloatStateOf(1f) }
    var offsetX by remember { mutableFloatStateOf(0f) }
    var offsetY by remember { mutableFloatStateOf(0f) }
    val zoom = rememberTransformableState { z, pan, _ ->
        scale = (scale * z).coerceIn(1f, 5f)
        offsetX = if (scale == 1f) 0f else offsetX + pan.x
        offsetY = if (scale == 1f) 0f else offsetY + pan.y
    }

    LaunchedEffect(original) {
        val (file, mime) = original ?: return@LaunchedEffect
        pages = withContext(Dispatchers.IO) {
            when {
                "pdf" in mime -> renderPdf(file)
                mime.startsWith("image/") -> listOfNotNull(BitmapFactory.decodeFile(file.absolutePath))
                else -> null
            }
        }
        if (pages == null) {
            // Excel / CSV → open in Sheets, Excel, WPS…
            openExternally(context, file, mime)
            onClose()
        }
    }

    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = onClose) { Text("← Back") }
            Text("Original calendar", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
            original?.let { (f, m) -> TextButton(onClick = { openExternally(context, f, m) }) { Text("Open in…") } }
        }
        Text(
            "Pinch to zoom • drag to move",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 16.dp)
        )
        Spacer(Modifier.height(6.dp))
        val list = pages
        if (list == null) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
        } else {
            Box(Modifier.fillMaxSize().clip(RoundedCornerShape(0.dp)).transformable(zoom)) {
                LazyColumn(
                    Modifier.fillMaxSize().graphicsLayer {
                        scaleX = scale; scaleY = scale; translationX = offsetX; translationY = offsetY
                    },
                    contentPadding = PaddingValues(start = 8.dp, end = 8.dp, bottom = 16.dp + LocalDockPadding.current),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(list.size) { i ->
                        val bmp = list[i]
                        Image(
                            bmp.asImageBitmap(), contentDescription = "Page ${i + 1}",
                            modifier = Modifier.fillMaxWidth().aspectRatio(bmp.width / bmp.height.toFloat()).background(Color.White)
                        )
                    }
                }
            }
        }
    }
}

private fun renderPdf(file: File): List<Bitmap> {
    val out = mutableListOf<Bitmap>()
    ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY).use { fd ->
        PdfRenderer(fd).use { r ->
            for (i in 0 until minOf(r.pageCount, 40)) {
                r.openPage(i).use { page ->
                    val scale = 1600f / maxOf(page.width, page.height)
                    val bmp = Bitmap.createBitmap((page.width * scale).toInt(), (page.height * scale).toInt(), Bitmap.Config.ARGB_8888)
                    bmp.eraseColor(AColor.WHITE)
                    page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                    out += bmp
                }
            }
        }
    }
    return out
}

private fun openExternally(context: android.content.Context, file: File, mime: String) {
    try {
        val uri = FileProvider.getUriForFile(context, context.packageName + ".fileprovider", file)
        context.startActivity(
            Intent.createChooser(
                Intent(Intent.ACTION_VIEW).setDataAndType(uri, mime).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION),
                "Open calendar with"
            ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        )
    } catch (e: Exception) {
        Toast.makeText(context, "No app found to open this file.", Toast.LENGTH_LONG).show()
    }
}
