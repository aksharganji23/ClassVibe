package com.classvibe.app.data

/**
 * 🛡️ Cleans text that comes from outside the app (QR codes, class-update links, shared timetables,
 * imported files, typed fields) before it is stored or shown.
 * Everything in ClassVibe is shown as plain text (never run as code or HTML), so the main risks are
 * huge inputs that freeze the phone and invisible control characters that hide or fake text.
 */
object InputGuard {

    /** Largest file ClassVibe will try to read (PDF / photo / Excel). */
    const val MAX_FILE_BYTES = 15L * 1024 * 1024
    /** Pages of a PDF that are read at most. */
    const val MAX_PDF_PAGES = 40
    /** Longest shared text (timetable CSV, QR payload, link) that is parsed. */
    const val MAX_SHARED_CHARS = 200_000

    // Control chars (except tab/newline) and Unicode direction overrides used to disguise text.
    private val HIDDEN = Regex("[\\u0000-\\u0008\\u000B\\u000C\\u000E-\\u001F\\u007F\\u202A-\\u202E\\u2066-\\u2069\\u200B\\u200E\\u200F\\uFEFF]")

    /** One-line field (room, name, course …): hidden characters removed, spaces squeezed, length capped. */
    fun shortText(text: String, max: Int = 80): String =
        text.replace(HIDDEN, "").replace('\n', ' ').replace('\r', ' ').replace(Regex(" {2,}"), " ").trim().take(max)

    /** Multi-line text (announcement, feedback): hidden characters removed, length capped. */
    fun longText(text: String, max: Int = 2000): String =
        text.replace(HIDDEN, "").replace("\r\n", "\n").trim().take(max)

    /** Shared / pasted payloads are cut before parsing, so a giant paste can't freeze the app. */
    fun payload(text: String): String = if (text.length > MAX_SHARED_CHARS) text.take(MAX_SHARED_CHARS) else text
}
