package com.matyfl39.despertador

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

class AlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val id = intent.getIntExtra(AlarmScheduler.EXTRA_ALARM_ID, -1)
        val alarm = AlarmStore.get(context, id) ?: return
        if (!alarm.enabled) return

        // Las alarmas de "una vez" se desactivan; las repetitivas se programan para el siguiente día.
        if (alarm.days.isEmpty()) {
            AlarmStore.upsert(context, alarm.copy(enabled = false))
        } else {
            AlarmScheduler.schedule(context, alarm)
        }
        AlarmService.start(context, alarm.id, alarm.challenge)
    }
}

/** Vuelve a programar las alarmas tras reiniciar el teléfono, actualizar la app o cambiar la hora. */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        AlarmScheduler.rescheduleAll(context)
    }
}
