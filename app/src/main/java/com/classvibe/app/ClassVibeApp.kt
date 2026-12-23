package com.classvibe.app

import android.app.Application
import com.classvibe.app.notifications.NotificationHelper
import com.classvibe.app.notifications.ReminderScheduler
import com.classvibe.app.update.UpdateWorker
import com.classvibe.app.util.AppShortcuts
import kotlinx.coroutines.launch

class ClassVibeApp : Application() {
    override fun onCreate() {
        super.onCreate()
        NotificationHelper.createChannels(this)
        ReminderScheduler.enqueuePeriodicResync(this)
        // Re-register all alarms on every app start (cheap, and covers upgrades from older versions).
        ReminderScheduler.enqueueImmediateResync(this)
        UpdateWorker.schedule(this) // the worker itself respects the "Check for updates" setting
        // 🧹 Delete installed/old update APKs and failed downloads (keeps a newer update that's waiting to be installed).
        com.classvibe.app.update.UpdateFiles.cleanupAfterUpdate(this)
        AppShortcuts.publish(this)
        val app = this
        kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + kotlinx.coroutines.Dispatchers.IO).launch {
            // 🎯 New placement-training block (7–23 Dec 2026 + final exam) for anyone on the old schedule.
            runCatching { com.classvibe.app.data.TrainingUpgrade.run(app) }
            // v2.1: the always-on "next class" notification is gone – remove any that's still showing.
            runCatching { NotificationHelper.removeLegacyPin(app) }
            // 🎒 College reopened after the semester break → start the new semester.
            runCatching { com.classvibe.app.notifications.BreakInfo.rollOverIfReopened(app) }
        }
    }
}
