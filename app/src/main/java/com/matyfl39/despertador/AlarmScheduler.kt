package com.matyfl39.despertador

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import java.util.Calendar

object AlarmScheduler {
    const val EXTRA_ALARM_ID = "alarm_id"

    /** Próximo momento (en ms) en que debe sonar la alarma. */
    fun nextTrigger(alarm: Alarm, now: Calendar = Calendar.getInstance()): Long {
        val c = (now.clone() as Calendar).apply {
            set(Calendar.HOUR_OF_DAY, alarm.hour)
            set(Calendar.MINUTE, alarm.minute)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        if (!c.after(now)) c.add(Calendar.DAY_OF_YEAR, 1)
        if (alarm.days.isNotEmpty()) {
            var guard = 0
            while (c.get(Calendar.DAY_OF_WEEK) !in alarm.days && guard++ < 8) {
                c.add(Calendar.DAY_OF_YEAR, 1)
            }
        }
        return c.timeInMillis
    }

    fun canScheduleExact(ctx: Context): Boolean {
        val am = ctx.getSystemService(AlarmManager::class.java)
        return Build.VERSION.SDK_INT < Build.VERSION_CODES.S || am.canScheduleExactAlarms()
    }

    private fun operation(ctx: Context, id: Int): PendingIntent {
        val intent = Intent(ctx, AlarmReceiver::class.java).putExtra(EXTRA_ALARM_ID, id)
        return PendingIntent.getBroadcast(
            ctx, id, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    /** Programa (o reprograma) una alarma. Devuelve la hora en ms, o null si no se programó. */
    fun schedule(ctx: Context, alarm: Alarm): Long? {
        cancel(ctx, alarm.id)
        if (!alarm.enabled) return null
        val am = ctx.getSystemService(AlarmManager::class.java)
        val time = nextTrigger(alarm)
        val showIntent = PendingIntent.getActivity(
            ctx, 0, Intent(ctx, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        return try {
            // setAlarmClock es el método más fiable: ignora el modo Doze y el ahorro de batería,
            // y muestra el ícono de alarma en la barra de estado.
            am.setAlarmClock(AlarmManager.AlarmClockInfo(time, showIntent), operation(ctx, alarm.id))
            time
        } catch (e: SecurityException) {
            null
        }
    }

    fun cancel(ctx: Context, id: Int) {
        ctx.getSystemService(AlarmManager::class.java).cancel(operation(ctx, id))
    }

    fun rescheduleAll(ctx: Context) {
        AlarmStore.all(ctx).forEach { schedule(ctx, it) }
    }

    fun describeIn(time: Long): String {
        val mins = ((time - System.currentTimeMillis()) / 60000L).coerceAtLeast(0) + 1
        val h = mins / 60
        val m = mins % 60
        return when {
            h == 0L -> "Sonará en $m min"
            m == 0L -> "Sonará en $h h"
            else -> "Sonará en $h h $m min"
        }
    }
}
