package com.classvibe.app.notifications

import android.app.PendingIntent
import android.content.Intent
import android.graphics.drawable.Icon
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import com.classvibe.app.MainActivity
import com.classvibe.app.R
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate

/** ⚡ Quick Settings tile: swipe down → see your next class; tap → open ClassVibe. */
class NextClassTile : TileService() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    override fun onStartListening() {
        super.onStartListening()
        scope.launch {
            val info = withContext(Dispatchers.IO) { NextClass.compute(applicationContext) }
            val tile = qsTile ?: return@launch
            val line = info.line(LocalDate.now())
            tile.icon = Icon.createWithResource(this@NextClassTile, R.drawable.ic_notification)
            tile.state = if (info.now != null || info.next != null) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                tile.label = when {
                    info.now != null -> info.now.course
                    info.next != null -> info.next.course
                    else -> "ClassVibe"
                }
                tile.subtitle = line.substringAfter(": ", line).substringAfter(" at ", "").ifBlank { line }.take(40)
            } else {
                tile.label = line.take(40)
            }
            tile.contentDescription = line
            tile.updateTile()
        }
    }

    override fun onClick() {
        super.onClick()
        val intent = Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        if (Build.VERSION.SDK_INT >= 34) {
            startActivityAndCollapse(PendingIntent.getActivity(this, 0, intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT))
        } else {
            @Suppress("DEPRECATION")
            startActivityAndCollapse(intent)
        }
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }
}
