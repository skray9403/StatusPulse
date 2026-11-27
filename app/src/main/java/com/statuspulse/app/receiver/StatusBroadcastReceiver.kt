package com.statuspulse.app.receiver

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.statuspulse.app.data.StatusRepository
import com.statuspulse.app.model.TaskState
import com.statuspulse.app.notification.StatusNotificationManager

class StatusBroadcastReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != "com.statuspulse.app.STATUS_EVENT") return
        StatusRepository.init(context)
        val notificationManager = StatusNotificationManager(context).apply { ensureChannels() }

        val title = intent.getStringExtra("title") ?: "Background Task"
        val id = intent.getStringExtra("id")
            ?.takeIf { it.isNotBlank() }
            ?: title.lowercase().replace(Regex("[^a-z0-9]+"), "-").trim('-').ifBlank { "default" }
        val state = TaskState.fromString(intent.getStringExtra("status"))
        val step = intent.getStringExtra("step") ?: ""
        val progress = if (intent.hasExtra("progress")) intent.getIntExtra("progress", -1).takeIf { it >= 0 } else null

        StatusRepository.upsertEvent(id, title, state, step, progress)
        notificationManager.postTaskNotification(
            port = StatusRepository.settings.value.port,
            activeTasks = StatusRepository.activeTasks.value,
            recentHistory = StatusRepository.history.value,
        )
    }
}
