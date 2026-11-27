package com.statuspulse.app.notification

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.statuspulse.app.MainActivity
import com.statuspulse.app.R
import com.statuspulse.app.model.TaskState
import com.statuspulse.app.model.TaskStatus
import com.statuspulse.app.service.StatusMonitorService

class StatusNotificationManager(private val context: Context) {

    companion object {
        const val CHANNEL_SERVICE = "status_monitor_service"
        const val CHANNEL_ACTIVE = "status_active_tasks"
        const val CHANNEL_ALERTS = "status_alerts"
        const val SERVICE_NOTIFICATION_ID = 1001
        private const val MAX_DISPLAY_ITEMS = 5
    }

    private val manager = NotificationManagerCompat.from(context)

    fun ensureChannels() {
        val sysManager = context.getSystemService(NotificationManager::class.java) ?: return
        val channels = listOf(
            NotificationChannel(
                CHANNEL_SERVICE,
                "Persistent Status Monitor",
                NotificationManager.IMPORTANCE_LOW,
            ).apply {
                description = "Persistent notification showing currently running and recently completed chats/tasks"
                setShowBadge(false)
            },
            NotificationChannel(
                CHANNEL_ACTIVE,
                "Active Running Tasks",
                NotificationManager.IMPORTANCE_LOW,
            ).apply {
                description = "Live progress and step updates for running tasks"
                setShowBadge(false)
            },
            NotificationChannel(
                CHANNEL_ALERTS,
                "Task Completions & Errors",
                NotificationManager.IMPORTANCE_HIGH,
            ).apply {
                description = "Alerts when a running task succeeds or fails"
            },
        )
        sysManager.createNotificationChannels(channels)
    }

    fun buildServiceNotification(
        port: Int,
        activeTasks: List<TaskStatus>,
        recentHistory: List<TaskStatus>,
    ): Notification {
        val openIntent = PendingIntent.getActivity(
            context,
            0,
            Intent(context, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val stopIntent = PendingIntent.getService(
            context,
            1,
            Intent(context, StatusMonitorService::class.java).apply {
                action = StatusMonitorService.ACTION_STOP
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val activeIds = activeTasks.mapTo(HashSet()) { it.id }
        val dedupedRecent = recentHistory
            .filterNot { it.id in activeIds }
            .distinctBy { it.id }
            .take(MAX_DISPLAY_ITEMS)

        val title: String
        val text: String
        when {
            activeTasks.isNotEmpty() -> {
                val top = activeTasks.first()
                val pct = top.progress?.let { " ($it%)" } ?: ""
                title = if (activeTasks.size == 1) {
                    "▶ ${top.title}$pct"
                } else {
                    "▶ ${activeTasks.size} running • ${top.title}$pct"
                }
                text = top.step.ifBlank { "Running…" }
            }
            dedupedRecent.isNotEmpty() -> {
                val latest = dedupedRecent.first()
                val icon = if (latest.state == TaskState.SUCCESS) "✓" else "✕"
                title = "$icon ${latest.title}"
                text = latest.step.ifBlank {
                    if (latest.state == TaskState.SUCCESS) "Completed" else "Stopped / Error"
                }
            }
            else -> {
                title = "StatusPulse Active"
                text = "Listening on 127.0.0.1:$port"
            }
        }

        val bigBody = buildString {
            var count = 0
            for (task in activeTasks) {
                if (count >= MAX_DISPLAY_ITEMS) break
                if (count > 0) append("\n\n")
                val pct = task.progress?.let { " ($it%)" } ?: ""
                val stepPart = task.step.ifBlank { "Running…" }
                append("▶ ").append(task.title).append(pct).append("\n   ").append(stepPart)
                count++
            }
            for (task in dedupedRecent) {
                if (count >= MAX_DISPLAY_ITEMS) break
                if (count > 0) append("\n\n")
                val icon = if (task.state == TaskState.SUCCESS) "✓" else "✕"
                val stepPart = task.step.ifBlank {
                    if (task.state == TaskState.SUCCESS) "Completed" else "Stopped / Error"
                }
                append(icon).append(" ").append(task.title).append("\n   ").append(stepPart)
                count++
            }
            if (count == 0) {
                append("No active or recent chats yet (port ").append(port).append(")")
            }
        }

        val summary = when {
            activeTasks.isEmpty() && dedupedRecent.isEmpty() -> "127.0.0.1:$port"
            activeTasks.isNotEmpty() && dedupedRecent.isNotEmpty() -> "${activeTasks.size} running • ${dedupedRecent.size} recent"
            activeTasks.isNotEmpty() -> "${activeTasks.size} running"
            else -> "${dedupedRecent.size} recent"
        }

        val bigTextStyle = NotificationCompat.BigTextStyle()
            .setBigContentTitle(title)
            .setSummaryText(summary)
            .bigText(bigBody)

        val builder = NotificationCompat.Builder(context, CHANNEL_SERVICE)
            .setSmallIcon(R.drawable.ic_stat_pulse)
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(bigTextStyle)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setContentIntent(openIntent)
            .addAction(0, "Stop", stopIntent)

        val topRunning = activeTasks.firstOrNull()
        if (topRunning != null) {
            if (topRunning.progress != null) {
                builder.setProgress(100, topRunning.progress.coerceIn(0, 100), false)
            } else {
                builder.setProgress(0, 0, true)
            }
        }

        return builder.build()
    }

    fun updateServiceNotification(
        port: Int,
        activeTasks: List<TaskStatus>,
        recentHistory: List<TaskStatus>,
    ) {
        if (!canPostNotifications()) return
        manager.notify(
            SERVICE_NOTIFICATION_ID,
            buildServiceNotification(port, activeTasks, recentHistory),
        )
    }

    fun postTaskNotification(
        port: Int,
        activeTasks: List<TaskStatus>,
        recentHistory: List<TaskStatus>,
    ) {
        updateServiceNotification(port, activeTasks, recentHistory)
    }

    fun cancelTaskNotification(taskId: String) {
        manager.cancel(2000 + (taskId.hashCode() and 0x0FFF_FFFF))
    }

    private fun canPostNotifications(): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return true
        return ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.POST_NOTIFICATIONS,
        ) == PackageManager.PERMISSION_GRANTED
    }
}
