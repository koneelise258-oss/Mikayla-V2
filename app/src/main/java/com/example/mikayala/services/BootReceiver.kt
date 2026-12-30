package com.example.mikayala.services

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import com.example.mikayala.data.repository.MikayalaRepository

/** Android efface les alarmes au redémarrage : on reprogramme les rappels du calendrier et du cycle. */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        try {
            com.example.mikayala.util.AppIconManager.repairIfRemoved(context.applicationContext)
        } catch (_: Exception) {
        }
        if (intent.action != Intent.ACTION_BOOT_COMPLETED && intent.action != "android.intent.action.MY_PACKAGE_REPLACED") return
        try {
            MikayalaRepository.getInstance(context.applicationContext).rescheduleAllReminders()
            com.example.mikayala.util.LoveTimeNotifier.refresh(context.applicationContext)
            com.example.mikayala.util.ScheduledMessages.rescheduleAll(context.applicationContext)
        } catch (e: Exception) {
            Log.w("BootReceiver", "Reprogrammation des rappels impossible : ${e.message}")
        }
    }
}
