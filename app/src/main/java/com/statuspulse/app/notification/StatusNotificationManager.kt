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
    }

    private val manager = NotificationManagerCompat.from(context)

    fun ensureChannels() {
        val sysManager = context.getSystemService(NotificationManager::class.java) ?: return
        val channels = listOf(
            NotificationChannel(
                CHANNEL_SERVICE,
                "Monitor Service",
                NotificationManager.IMPORTANCE_MIN,
            ).apply {
                description = "Persistent indicator while the local status server is listening"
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

    fun buildServiceNotification(port: Int, activeCount: Int): Notification {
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

        val content = if (activeCount > 0) {
            "Listening on 127.0.0.1:$port • $activeCount active"
        } else {
            "Listening on 127.0.0.1:$port"
        }

        return NotificationCompat.Builder(context, CHANNEL_SERVICE)
            .setSmallIcon(R.drawable.ic_stat_pulse)
            .setContentTitle("StatusPulse Monitor Active")
            .setContentText(content)
            .setOngoing(true)
            .setSilent(true)
            .setContentIntent(openIntent)
            .addAction(0, "Stop", stopIntent)
            .build()
    }

    fun updateServiceNotification(port: Int, activeCount: Int) {
        if (!canPostNotifications()) return
        manager.notify(SERVICE_NOTIFICATION_ID, buildServiceNotification(port, activeCount))
    }

    fun postTaskNotification(task: TaskStatus, autoDismissCompleted: Boolean) {
        if (!canPostNotifications()) return
        val notificationId = notificationIdFor(task.id)
        val openIntent = PendingIntent.getActivity(
            context,
            notificationId,
            Intent(context, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        if (task.state == TaskState.RUNNING) {
            val dismissIntent = PendingIntent.getService(
                context,
                notificationId + 1,
                Intent(context, StatusMonitorService::class.java).apply {
                    action = StatusMonitorService.ACTION_DISMISS_TASK
                    putExtra(StatusMonitorService.EXTRA_TASK_ID, task.id)
                },
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )

            val builder = NotificationCompat.Builder(context, CHANNEL_ACTIVE)
                .setSmallIcon(R.drawable.ic_stat_pulse)
                .setContentTitle(task.title)
                .setContentText(task.step.ifBlank { "Running…" })
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .setWhen(task.startedAtMillis)
                .setUsesChronometer(true)
                .setContentIntent(openIntent)
                .addAction(0, "Dismiss", dismissIntent)

            if (task.progress != null) {
                builder.setProgress(100, task.progress.coerceIn(0, 100), false)
            } else {
                builder.setProgress(0, 0, true)
            }
            manager.notify(notificationId, builder.build())
        } else {
            if (autoDismissCompleted) {
                manager.cancel(notificationId)
                return
            }
            val label = if (task.state == TaskState.SUCCESS) "Completed" else "Failed"
            val summary = task.step.ifBlank { label }
            val notification = NotificationCompat.Builder(context, CHANNEL_ALERTS)
                .setSmallIcon(R.drawable.ic_stat_pulse)
                .setContentTitle("${task.title} • $label")
                .setContentText(summary)
                .setAutoCancel(true)
                .setOngoing(false)
                .setContentIntent(openIntent)
                .build()
            manager.notify(notificationId, notification)
        }
    }

    fun cancelTaskNotification(taskId: String) {
        manager.cancel(notificationIdFor(taskId))
    }

    private fun notificationIdFor(taskId: String): Int {
        return 2000 + (taskId.hashCode() and 0x0FFF_FFFF)
    }

    private fun canPostNotifications(): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return true
        return ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.POST_NOTIFICATIONS,
        ) == PackageManager.PERMISSION_GRANTED
    }
}
