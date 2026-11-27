package com.statuspulse.app.service

import android.app.Service
import android.content.Context
import android.content.Intent
import android.os.IBinder
import androidx.core.content.ContextCompat
import com.statuspulse.app.data.StatusRepository
import com.statuspulse.app.notification.StatusNotificationManager
import com.statuspulse.app.server.LocalStatusServer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

class StatusMonitorService : Service() {

    companion object {
        const val ACTION_START = "com.statuspulse.app.action.START"
        const val ACTION_STOP = "com.statuspulse.app.action.STOP"
        const val ACTION_RESTART = "com.statuspulse.app.action.RESTART"
        const val ACTION_DISMISS_TASK = "com.statuspulse.app.action.DISMISS_TASK"
        const val EXTRA_TASK_ID = "task_id"

        fun start(context: Context) {
            val intent = Intent(context, StatusMonitorService::class.java).apply {
                action = ACTION_START
            }
            ContextCompat.startForegroundService(context, intent)
        }

        fun stop(context: Context) {
            val intent = Intent(context, StatusMonitorService::class.java).apply {
                action = ACTION_STOP
            }
            context.startService(intent)
        }

        fun restart(context: Context) {
            val intent = Intent(context, StatusMonitorService::class.java).apply {
                action = ACTION_RESTART
            }
            ContextCompat.startForegroundService(context, intent)
        }
    }

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private lateinit var notificationManager: StatusNotificationManager
    private var server: LocalStatusServer? = null

    override fun onCreate() {
        super.onCreate()
        StatusRepository.init(this)
        notificationManager = StatusNotificationManager(this)
        notificationManager.ensureChannels()

        val port = StatusRepository.settings.value.port
        startForeground(
            StatusNotificationManager.SERVICE_NOTIFICATION_ID,
            notificationManager.buildServiceNotification(
                port = port,
                activeTasks = StatusRepository.activeTasks.value,
                recentHistory = StatusRepository.history.value,
            ),
        )
        startServer(port)

        serviceScope.launch {
            combine(
                StatusRepository.activeTasks,
                StatusRepository.history,
            ) { active, history -> active to history }
                .collectLatest { (active, history) ->
                    val currentPort = StatusRepository.settings.value.port
                    notificationManager.updateServiceNotification(currentPort, active, history)
                }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                server?.stop()
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
                return START_NOT_STICKY
            }

            ACTION_RESTART -> {
                val port = StatusRepository.settings.value.port
                startServer(port)
                notificationManager.updateServiceNotification(
                    port,
                    StatusRepository.activeTasks.value,
                    StatusRepository.history.value,
                )
            }

            ACTION_DISMISS_TASK -> {
                val taskId = intent.getStringExtra(EXTRA_TASK_ID)
                if (!taskId.isNullOrBlank()) {
                    StatusRepository.dismissActiveTask(taskId)
                    notificationManager.updateServiceNotification(
                        StatusRepository.settings.value.port,
                        StatusRepository.activeTasks.value,
                        StatusRepository.history.value,
                    )
                }
            }
        }
        return START_STICKY
    }

    private fun startServer(port: Int) {
        server?.stop()
        server = LocalStatusServer(
            port = port,
            onTaskUpdated = {
                notificationManager.postTaskNotification(
                    port = StatusRepository.settings.value.port,
                    activeTasks = StatusRepository.activeTasks.value,
                    recentHistory = StatusRepository.history.value,
                )
            },
            onTaskDismissed = {
                notificationManager.updateServiceNotification(
                    port = StatusRepository.settings.value.port,
                    activeTasks = StatusRepository.activeTasks.value,
                    recentHistory = StatusRepository.history.value,
                )
            },
        ).also { it.start(serviceScope) }
    }

    override fun onDestroy() {
        server?.stop()
        serviceScope.cancel()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null
}
