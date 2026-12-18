package com.classvibe.app.feedback

import android.content.Context
import android.os.Build
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.classvibe.app.BuildConfig
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.TimeUnit

/**
 * 💬 Feedback → your Google Sheet (via a Google Apps Script web app; see GUIDE.md › Feedback).
 * Only what the user types + app/phone version is sent – never the timetable or attendance.
 * Offline? It waits and sends automatically when there's internet.
 */
object Feedback {
    const val MAX_TEXT = 2000
    const val MAX_FEATURE = 500

    /** True when this build has a feedback sheet configured. */
    val configured: Boolean get() = BuildConfig.FEEDBACK_URL.startsWith("https://")

    fun payload(rating: Int, text: String, feature: String, contact: String): String = JSONObject()
        .put("key", BuildConfig.FEEDBACK_KEY)
        .put("rating", rating.coerceIn(0, 5))
        .put("feedback", com.classvibe.app.data.InputGuard.longText(text, MAX_TEXT))
        .put("feature", com.classvibe.app.data.InputGuard.longText(feature, MAX_FEATURE))
        .put("contact", com.classvibe.app.data.InputGuard.shortText(contact, 120))
        .put("appVersion", BuildConfig.VERSION_NAME)
        .put("android", "${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})")
        .put("device", "${Build.MANUFACTURER} ${Build.MODEL}".take(80))
        .toString()

    fun enqueue(context: Context, json: String) {
        val req = OneTimeWorkRequestBuilder<FeedbackWorker>()
            .setInputData(workDataOf("json" to json))
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 1, TimeUnit.MINUTES)
            .build()
        WorkManager.getInstance(context).enqueue(req)
    }

    /**
     * POSTs the JSON and confirms Google really saved it.
     * Apps Script answers the POST with a redirect; the saved/rejected result is at the redirect target.
     */
    fun post(json: String): Boolean {
        val conn = (URL(BuildConfig.FEEDBACK_URL).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            doOutput = true
            instanceFollowRedirects = false
            connectTimeout = 15_000
            readTimeout = 25_000
            setRequestProperty("Content-Type", "text/plain;charset=utf-8")
        }
        try {
            conn.outputStream.use { it.write(json.toByteArray(Charsets.UTF_8)) }
            val code = conn.responseCode
            val body = when {
                code in 300..399 -> conn.getHeaderField("Location")?.let { loc ->
                    val r = (URL(loc).openConnection() as HttpURLConnection).apply { connectTimeout = 15_000; readTimeout = 25_000 }
                    try { if (r.responseCode in 200..299) r.inputStream.bufferedReader().readText() else "" } finally { r.disconnect() }
                }.orEmpty()
                code in 200..299 -> conn.inputStream.bufferedReader().readText()
                else -> ""
            }
            return okIn(body)
        } finally {
            conn.disconnect()
        }
    }

    /** {"ok":true} from the script. */
    fun okIn(body: String): Boolean = Regex(""""ok"\s*:\s*true""").containsMatchIn(body)
}

class FeedbackWorker(ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {
    override suspend fun doWork(): Result {
        val json = inputData.getString("json") ?: return Result.failure()
        if (!Feedback.configured) return Result.failure()
        return try {
            if (Feedback.post(json)) Result.success() else if (runAttemptCount < 8) Result.retry() else Result.failure()
        } catch (e: Exception) {
            if (runAttemptCount < 8) Result.retry() else Result.failure()
        }
    }
}
