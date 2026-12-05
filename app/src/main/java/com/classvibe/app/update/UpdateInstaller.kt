package com.classvibe.app.update

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import com.classvibe.app.BuildConfig
import com.classvibe.app.data.AppSettings
import com.classvibe.app.notifications.NotificationHelper
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.io.File

/**
 * Puts a verified update where the user can install it with Android's own installer.
 *
 * v1.7.0: ClassVibe no longer installs APKs itself (no REQUEST_INSTALL_PACKAGES, no
 * PackageInstaller session). Apps that install other APKs are exactly what Google Play
 * Protect flags as "Harmful app blocked", so the update is saved to Downloads/ClassVibe/
 * and opened from the Files/Downloads app – the same way the very first install works.
 */
object UpdateFiles {

    private val FOLDER = Environment.DIRECTORY_DOWNLOADS + "/ClassVibe/"

    /** Copies the APK to Downloads/ClassVibe/ (Android 10+, no storage permission needed). */
    fun saveToDownloads(context: Context, apk: File, name: String): Uri? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return null
        return try {
            val resolver = context.contentResolver
            val collection = MediaStore.Downloads.EXTERNAL_CONTENT_URI
            // Replace an older copy with the same name (only files this app created are visible to it).
            resolver.delete(
                collection,
                "${MediaStore.MediaColumns.DISPLAY_NAME}=? AND ${MediaStore.MediaColumns.RELATIVE_PATH}=?",
                arrayOf(name, FOLDER)
            )
            val values = ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, name)
                put(MediaStore.MediaColumns.MIME_TYPE, "application/vnd.android.package-archive")
                put(MediaStore.MediaColumns.RELATIVE_PATH, FOLDER)
                put(MediaStore.MediaColumns.IS_PENDING, 1)
            }
            val uri = resolver.insert(collection, values) ?: return null
            resolver.openOutputStream(uri)?.use { out -> apk.inputStream().use { it.copyTo(out) } }
            values.clear()
            values.put(MediaStore.MediaColumns.IS_PENDING, 0)
            resolver.update(uri, values, null, null)
            uri
        } catch (e: Exception) {
            null
        }
    }

    /**
     * 🧹 Removes update files that aren't needed any more:
     *  • the APK of an update that is now installed (app folder + Downloads/ClassVibe),
     *  • older leftover APKs from earlier updates,
     *  • failed / half-finished downloads.
     * Only a verified-but-not-yet-installed newer update is kept ([keepName]).
     * Only touches files ClassVibe created itself.
     */
    suspend fun cleanup(context: Context, keepName: String?) {
        // 1) Failed, stuck or finished-but-unneeded DownloadManager entries (removing one also deletes its file).
        val raw = AppSettings.raw(context)
        runCatching {
            val dm = context.getSystemService(android.app.DownloadManager::class.java)
            val current = if (keepName != null) raw[AppSettings.Keys.DOWNLOAD_ID] else null
            dm.query(android.app.DownloadManager.Query()).use { c ->
                val idCol = c.getColumnIndexOrThrow(android.app.DownloadManager.COLUMN_ID)
                val stCol = c.getColumnIndexOrThrow(android.app.DownloadManager.COLUMN_STATUS)
                val ids = mutableListOf<Long>()
                while (c.moveToNext()) {
                    val id = c.getLong(idCol)
                    val status = c.getInt(stCol)
                    val running = status == android.app.DownloadManager.STATUS_RUNNING ||
                        status == android.app.DownloadManager.STATUS_PENDING || status == android.app.DownloadManager.STATUS_PAUSED
                    if (id != current && !(running && keepName != null)) ids += id
                }
                if (ids.isNotEmpty()) dm.remove(*ids.toLongArray())
            }
        }
        // 2) The app's own download folder: old APKs and partial files.
        runCatching {
            context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS)?.listFiles()?.forEach { f ->
                if (f.isFile && f.name != keepName) f.delete()
            }
        }
        // 3) Copies saved to Downloads/ClassVibe/ (Android 10+; only entries this app created are visible).
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) runCatching {
            val resolver = context.contentResolver
            val collection = MediaStore.Downloads.EXTERNAL_CONTENT_URI
            val ids = mutableListOf<Long>()
            resolver.query(
                collection, arrayOf(MediaStore.MediaColumns._ID, MediaStore.MediaColumns.DISPLAY_NAME),
                "${MediaStore.MediaColumns.RELATIVE_PATH}=?", arrayOf(FOLDER), null
            )?.use { c ->
                while (c.moveToNext()) {
                    val name = c.getString(1) ?: ""
                    if (name != keepName && (name.endsWith(".apk") || name.startsWith(".pending"))) ids += c.getLong(0)
                }
            }
            ids.forEach { id -> runCatching { resolver.delete(android.content.ContentUris.withAppendedId(collection, id), null, null) } }
        }
    }

    /** Cleans up after an update / on app start: keeps only a downloaded update that is newer than this app. */
    fun cleanupAfterUpdate(context: Context) {
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            val raw = AppSettings.raw(context)
            val tag = raw[AppSettings.Keys.DOWNLOAD_TAG]
            val installed = Semver.parse(BuildConfig.VERSION_NAME)
            val wanted = tag?.let { Semver.parse(it) }
            val pendingNewer = installed != null && wanted != null && wanted > installed
            val keep = if (pendingNewer) UpdateChecker.apkNameFor(tag!!) else null
            if (!pendingNewer && tag != null) AppSettings.update(context) { it.remove(AppSettings.Keys.DOWNLOAD_ID) }
            cleanup(context, keep)
        }
    }

    /** Where the user should look for the file, in plain words. */
    fun whereIsIt(): String =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) "Downloads › ClassVibe" else "the Downloads list"
}

/** Posts "✅ Updated – tap to open" once, after the app was replaced by a newer version. */
object UpdatedNotifier {
    fun notifyIfJustUpdated(context: Context) {
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            val raw = AppSettings.raw(context)
            val tag = raw[AppSettings.Keys.DOWNLOAD_TAG] ?: return@launch
            val installed = Semver.parse(BuildConfig.VERSION_NAME) ?: return@launch
            val wanted = Semver.parse(tag) ?: return@launch
            if (installed < wanted) return@launch
            AppSettings.update(context) { it.remove(AppSettings.Keys.DOWNLOAD_TAG); it.remove(AppSettings.Keys.DOWNLOAD_ID) }
            UpdateFiles.cleanup(context, keepName = null) // 🧹 the installed APK isn't needed any more
            NotificationHelper.post(
                context, NotificationHelper.ID_UPDATE, NotificationHelper.CH_UPDATES,
                "✅ ClassVibe updated to ${BuildConfig.VERSION_NAME}",
                "Tap to open and see what's new 🎉",
                contentIntent = NotificationHelper.openAppIntent(context, tab = 0),
                category = androidx.core.app.NotificationCompat.CATEGORY_STATUS
            )
        }
    }
}
