package com.statuspulse.app.receiver

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.statuspulse.app.data.StatusRepository
import com.statuspulse.app.service.StatusMonitorService

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_BOOT_COMPLETED) return
        StatusRepository.init(context)
        if (StatusRepository.settings.value.autoStartOnBoot) {
            StatusMonitorService.start(context)
        }
    }
}
