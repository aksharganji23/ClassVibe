package com.classvibe.app.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.util.Xml
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import org.xmlpull.v1.XmlPullParser
import java.io.File
import java.time.LocalDate
import java.util.zip.ZipInputStream

/**
 * Reads a semester calendar from a PDF, photo/screenshot, Excel (.xlsx) or CSV file – fully on the phone.
 * PDFs and photos go through ML Kit text recognition (word boxes → table); Excel/CSV are read cell by cell.
 */
object CalendarReader {

    class Unreadable(msg: String) : Exception(msg)

    /** The text reader comes from Google Play services and is downloaded once after install. */
    const val MODEL_MSG = "The text reader is still being set up by Google Play services. Connect to the internet, wait a minute and try again " +
        "(only needed once). Excel/CSV files work right away."

    suspend fun read(context: Context, uri: Uri, onProgress: (String) -> Unit = {}): CalTable = withContext(Dispatchers.IO) {
        val cr = context.contentResolver
        val mime = cr.getType(uri).orEmpty().lowercase()
        val name = uri.lastPathSegment.orEmpty().lowercase()
        val table = when {
            "pdf" in mime || name.endsWith(".pdf") -> fromPdf(context, uri, onProgress)
            "spreadsheetml" in mime || name.endsWith(".xlsx") -> {
                onProgress("Reading the Excel sheet…")
                cr.openInputStream(uri)?.use { CalendarTable.fromGrid(xlsxGrid(it)) }
            }
            "csv" in mime || "comma-separated" in mime || name.endsWith(".csv") || "text/plain" in mime -> {
                onProgress("Reading the CSV…")
                cr.openInputStream(uri)?.bufferedReader()?.use { CalendarTable.fromGrid(csvGrid(it.readText())) }
            }
            "excel" in mime || name.endsWith(".xls") ->
                throw Unreadable("Old .xls files can't be read – open it in Excel/Sheets and save as .xlsx or .csv, or share the PDF.")
            else -> {
                onProgress("Reading the photo…")
                val bmp = cr.openInputStream(uri)?.use { BitmapFactory.decodeStream(it) }
                    ?: throw Unreadable("Couldn't open that file. Try a PDF, photo, .xlsx or .csv.")
                CalendarTable.fromWords(ocrWords(listOf(bmp), onProgress))
            }
        }
        table ?: throw Unreadable("Couldn't find a date-wise table in that file. Make sure the dates are in the first column (like 27-07-2026).")
    }

    // ------------------------------------------------------------------ PDF

    private suspend fun fromPdf(context: Context, uri: Uri, onProgress: (String) -> Unit): CalTable? {
        val fd: ParcelFileDescriptor = context.contentResolver.openFileDescriptor(uri, "r")
            ?: throw Unreadable("Couldn't open the PDF.")
        val pages = mutableListOf<Bitmap>()
        fd.use {
            PdfRenderer(it).use { r ->
                val count = minOf(r.pageCount, 40)
                for (i in 0 until count) {
                    onProgress("Rendering page ${i + 1} of $count…")
                    r.openPage(i).use { page ->
                        // ~2600 px across a landscape page: small table text stays readable for OCR.
                        val scale = 2600f / maxOf(page.width, page.height)
                        val bmp = Bitmap.createBitmap((page.width * scale).toInt(), (page.height * scale).toInt(), Bitmap.Config.ARGB_8888)
                        bmp.eraseColor(Color.WHITE)
                        page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                        pages += bmp
                    }
                }
            }
        }
        return CalendarTable.fromWords(ocrWords(pages, onProgress))
    }

    // ------------------------------------------------------------------ OCR

    private suspend fun ocrWords(pages: List<Bitmap>, onProgress: (String) -> Unit): List<PosWord> {
        val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
        val out = mutableListOf<PosWord>()
        try {
            pages.forEachIndexed { i, bmp ->
                onProgress("Reading page ${i + 1} of ${pages.size}…")
                val text = try {
                    recognizer.process(InputImage.fromBitmap(bmp, 0)).await()
                } catch (e: com.google.mlkit.common.MlKitException) {
                    throw Unreadable(MODEL_MSG)
                }
                for (block in text.textBlocks) for (line in block.lines) for (el in line.elements) {
                    val b = el.boundingBox ?: continue
                    out += PosWord(el.text, b.left.toFloat(), b.top.toFloat(), b.width().toFloat(), b.height().toFloat(), i)
                }
                bmp.recycle()
            }
        } finally {
            recognizer.close()
        }
        return out
    }

    // ------------------------------------------------------------------ Excel (.xlsx) without extra libraries

    fun xlsxGrid(input: java.io.InputStream): List<List<String>> {
        var shared: List<String> = emptyList()
        var sheet: ByteArray? = null
        ZipInputStream(input).use { zip ->
            var e = zip.nextEntry
            while (e != null) {
                when {
                    e.name == "xl/sharedStrings.xml" -> shared = sharedStrings(zip.readBytes())
                    e.name == "xl/worksheets/sheet1.xml" -> sheet = zip.readBytes()
                }
                e = zip.nextEntry
            }
        }
        val data = sheet ?: throw Unreadable("That Excel file has no first sheet.")
        val rows = sortedMapOf<Int, MutableMap<Int, String>>()
        val p = Xml.newPullParser()
        p.setInput(data.inputStream(), "UTF-8")
        var ref = ""; var type = ""; var value = StringBuilder(); var inV = false; var inT = false
        while (p.eventType != XmlPullParser.END_DOCUMENT) {
            when (p.eventType) {
                XmlPullParser.START_TAG -> when (p.name) {
                    "c" -> { ref = p.getAttributeValue(null, "r").orEmpty(); type = p.getAttributeValue(null, "t").orEmpty(); value = StringBuilder() }
                    "v" -> inV = true
                    "t" -> inT = true
                }
                XmlPullParser.TEXT -> if (inV || inT) value.append(p.text)
                XmlPullParser.END_TAG -> when (p.name) {
                    "v" -> inV = false
                    "t" -> inT = false
                    "c" -> {
                        val col = ref.takeWhile { it.isLetter() }.fold(0) { acc, ch -> acc * 26 + (ch.uppercaseChar() - 'A' + 1) } - 1
                        val row = ref.dropWhile { it.isLetter() }.toIntOrNull() ?: 0
                        val v = value.toString()
                        val text = if (type == "s") shared.getOrNull(v.toIntOrNull() ?: -1).orEmpty() else v
                        if (col >= 0) rows.getOrPut(row) { mutableMapOf() }[col] = text
                    }
                }
            }
            p.next()
        }
        return rows.values.map { cells -> val w = (cells.keys.maxOrNull() ?: -1) + 1; List(w) { cells[it].orEmpty() } }
    }

    private fun sharedStrings(bytes: ByteArray): List<String> {
        val out = mutableListOf<String>()
        val p = Xml.newPullParser()
        p.setInput(bytes.inputStream(), "UTF-8")
        var cur: StringBuilder? = null; var inT = false
        while (p.eventType != XmlPullParser.END_DOCUMENT) {
            when (p.eventType) {
                XmlPullParser.START_TAG -> when (p.name) { "si" -> cur = StringBuilder(); "t" -> inT = true }
                XmlPullParser.TEXT -> if (inT) cur?.append(p.text)
                XmlPullParser.END_TAG -> when (p.name) { "t" -> inT = false; "si" -> { out += cur?.toString().orEmpty(); cur = null } }
            }
            p.next()
        }
        return out
    }

    // ------------------------------------------------------------------ CSV

    fun csvGrid(text: String): List<List<String>> {
        val rows = mutableListOf<List<String>>()
        var row = mutableListOf<String>()
        val cell = StringBuilder()
        var quoted = false
        var i = 0
        val sep = if (text.lineSequence().take(5).sumOf { it.count { c -> c == ';' } } > text.lineSequence().take(5).sumOf { it.count { c -> c == ',' } }) ';' else ','
        while (i < text.length) {
            val ch = text[i]
            when {
                quoted && ch == '"' && i + 1 < text.length && text[i + 1] == '"' -> { cell.append('"'); i++ }
                ch == '"' -> quoted = !quoted
                !quoted && ch == sep -> { row += cell.toString(); cell.clear() }
                !quoted && (ch == '\n' || ch == '\r') -> {
                    if (ch == '\r' && i + 1 < text.length && text[i + 1] == '\n') i++
                    row += cell.toString(); cell.clear(); rows += row; row = mutableListOf()
                }
                else -> cell.append(ch)
            }
            i++
        }
        if (cell.isNotEmpty() || row.isNotEmpty()) { row += cell.toString(); rows += row }
        return rows
    }
}

/** Saves the imported calendar (so it can be shown and re-applied when the audience changes). */
object CalendarStore {
    private fun file(context: Context) = File(context.filesDir, "semester_calendar.json")

    data class Saved(val headers: List<String>, val audience: Int?, val rows: List<CalRow>, val days: List<CalDay>)

    fun save(context: Context, table: CalTable, audience: Int?, days: List<CalDay>) {
        val o = JSONObject()
        o.put("headers", JSONArray(table.headers))
        o.put("audience", audience ?: -1)
        o.put("rows", JSONArray(table.rows.map { r -> JSONObject().put("d", r.date.toEpochDay()).put("c", JSONArray(r.cells)) }))
        o.put("days", JSONArray(days.map { d ->
            JSONObject().put("d", d.date.toEpochDay()).put("k", d.kind.name).put("t", d.title).put("n", d.note)
                .put("f", d.followDay ?: 0)
                .put("w", JSONArray(d.noClassWindows.map { "${it.first}-${it.last + 1}" }))
                .put("s", d.semesterStart).put("e", d.semesterEnd).put("c", d.confidence)
        }))
        file(context).writeText(o.toString())
    }

    fun load(context: Context): Saved? = try {
        val f = file(context)
        if (!f.exists()) null else {
            val o = JSONObject(f.readText())
            val h = o.getJSONArray("headers").let { a -> List(a.length()) { a.getString(it) } }
            val rows = o.getJSONArray("rows").let { a ->
                List(a.length()) { i ->
                    val r = a.getJSONObject(i)
                    val c = r.getJSONArray("c")
                    CalRow(LocalDate.ofEpochDay(r.getLong("d")), List(c.length()) { c.getString(it) })
                }
            }
            val days = o.getJSONArray("days").let { a ->
                List(a.length()) { i ->
                    val d = a.getJSONObject(i)
                    val w = d.optJSONArray("w")
                    CalDay(
                        date = LocalDate.ofEpochDay(d.getLong("d")),
                        kind = runCatching { CalKind.valueOf(d.getString("k")) }.getOrDefault(CalKind.CLASS),
                        title = d.optString("t"), note = d.optString("n"),
                        followDay = d.optInt("f").takeIf { it in 1..7 },
                        noClassWindows = if (w == null) emptyList() else List(w.length()) { j ->
                            val s = w.getString(j); s.substringBefore('-').toInt() until s.substringAfter('-').toInt()
                        },
                        semesterStart = d.optBoolean("s"), semesterEnd = d.optBoolean("e"), confidence = d.optInt("c", 2)
                    )
                }
            }
            Saved(h, o.optInt("audience", -1).takeIf { it >= 0 }, rows, days)
        }
    } catch (e: Exception) {
        null
    }

    fun clear(context: Context) {
        file(context).delete()
        File(context.filesDir, "calendar").deleteRecursively()
    }

    // ------------------------------------------------------------------ the original file ("View original")

    private fun dir(context: Context) = File(context.filesDir, "calendar").apply { mkdirs() }

    /** Keeps a private copy of the picked file while it's being reviewed. */
    fun keepPending(context: Context, uri: Uri) {
        val cr = context.contentResolver
        val mime = cr.getType(uri).orEmpty().ifBlank { "application/octet-stream" }
        val ext = when {
            "pdf" in mime -> "pdf"
            "spreadsheetml" in mime -> "xlsx"
            "csv" in mime || "comma" in mime -> "csv"
            "png" in mime -> "png"
            mime.startsWith("image/") -> "jpg"
            else -> uri.lastPathSegment?.substringAfterLast('.', "bin")?.take(5) ?: "bin"
        }
        dir(context).listFiles()?.filter { it.name.startsWith("pending.") }?.forEach { it.delete() }
        cr.openInputStream(uri)?.use { input -> File(dir(context), "pending.$ext").outputStream().use { input.copyTo(it) } }
        File(dir(context), "pending.mime").writeText(mime)
    }

    /** Saving the calendar makes the pending copy the original. */
    fun commitOriginal(context: Context) {
        val d = dir(context)
        val pending = d.listFiles()?.firstOrNull { it.name.startsWith("pending.") && it.name != "pending.mime" } ?: return
        d.listFiles()?.filter { it.name.startsWith("original.") }?.forEach { it.delete() }
        pending.renameTo(File(d, "original." + pending.extension))
        File(d, "pending.mime").takeIf { it.exists() }?.renameTo(File(d, "original.mime"))
    }

    /** The original calendar file and its MIME type, or null. */
    fun original(context: Context): Pair<File, String>? {
        val d = File(context.filesDir, "calendar")
        val f = d.listFiles()?.firstOrNull { it.name.startsWith("original.") && it.name != "original.mime" } ?: return null
        val mime = File(d, "original.mime").takeIf { it.exists() }?.readText()?.ifBlank { null } ?: when (f.extension) {
            "pdf" -> "application/pdf"; "png" -> "image/png"; "jpg" -> "image/jpeg"; "csv" -> "text/csv"
            "xlsx" -> "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"; else -> "application/octet-stream"
        }
        return f to mime
    }
}
