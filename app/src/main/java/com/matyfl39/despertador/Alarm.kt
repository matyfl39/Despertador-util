package com.matyfl39.despertador

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.util.Calendar

enum class Challenge(val title: String, val description: String) {
    MATH("Matemáticas", "Resolver 3 operaciones"),
    SHAKE("Agitar", "Agitar el teléfono 40 veces"),
    TYPE("Escribir", "Escribir una frase exacta"),
    ALL("Combo", "Matemáticas + agitar + escribir");
}

data class Alarm(
    val id: Int,
    val hour: Int,
    val minute: Int,
    /** Valores de Calendar.DAY_OF_WEEK. Vacío = suena una sola vez. */
    val days: Set<Int>,
    val challenge: Challenge,
    val enabled: Boolean = true,
) {
    fun timeText(): String = "%02d:%02d".format(hour, minute)

    fun daysText(): String {
        if (days.isEmpty()) return "Una vez"
        if (days.size == 7) return "Todos los días"
        if (days == WEEKDAYS) return "Lunes a viernes"
        if (days == WEEKEND) return "Fines de semana"
        return DAY_ORDER.filter { it in days }.joinToString(" ") { DAY_SHORT.getValue(it) }
    }

    fun toJson(): JSONObject = JSONObject()
        .put("id", id)
        .put("hour", hour)
        .put("minute", minute)
        .put("days", JSONArray(days.toList()))
        .put("challenge", challenge.name)
        .put("enabled", enabled)

    companion object {
        val DAY_ORDER = listOf(
            Calendar.MONDAY, Calendar.TUESDAY, Calendar.WEDNESDAY, Calendar.THURSDAY,
            Calendar.FRIDAY, Calendar.SATURDAY, Calendar.SUNDAY,
        )
        val DAY_SHORT = mapOf(
            Calendar.MONDAY to "L", Calendar.TUESDAY to "M", Calendar.WEDNESDAY to "X",
            Calendar.THURSDAY to "J", Calendar.FRIDAY to "V", Calendar.SATURDAY to "S",
            Calendar.SUNDAY to "D",
        )
        val WEEKDAYS = setOf(
            Calendar.MONDAY, Calendar.TUESDAY, Calendar.WEDNESDAY, Calendar.THURSDAY, Calendar.FRIDAY,
        )
        val WEEKEND = setOf(Calendar.SATURDAY, Calendar.SUNDAY)

        fun fromJson(o: JSONObject): Alarm {
            val arr = o.optJSONArray("days") ?: JSONArray()
            val days = (0 until arr.length()).map { arr.getInt(it) }.toSet()
            val challenge = runCatching { Challenge.valueOf(o.getString("challenge")) }
                .getOrDefault(Challenge.MATH)
            return Alarm(
                id = o.getInt("id"),
                hour = o.getInt("hour"),
                minute = o.getInt("minute"),
                days = days,
                challenge = challenge,
                enabled = o.optBoolean("enabled", true),
            )
        }
    }
}

/** Guarda las alarmas en SharedPreferences como JSON. */
object AlarmStore {
    private const val PREFS = "alarms"
    private const val KEY = "list"

    private fun prefs(ctx: Context) =
        ctx.createDeviceProtectedStorageContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun all(ctx: Context): List<Alarm> {
        val raw = prefs(ctx).getString(KEY, null) ?: return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            (0 until arr.length()).map { Alarm.fromJson(arr.getJSONObject(it)) }
        }.getOrDefault(emptyList()).sortedWith(compareBy({ it.hour }, { it.minute }))
    }

    fun get(ctx: Context, id: Int): Alarm? = all(ctx).firstOrNull { it.id == id }

    private fun saveAll(ctx: Context, list: List<Alarm>) {
        val arr = JSONArray()
        list.forEach { arr.put(it.toJson()) }
        prefs(ctx).edit().putString(KEY, arr.toString()).commit()
    }

    fun upsert(ctx: Context, alarm: Alarm) {
        val list = all(ctx).filter { it.id != alarm.id } + alarm
        saveAll(ctx, list)
    }

    fun delete(ctx: Context, id: Int) {
        saveAll(ctx, all(ctx).filter { it.id != id })
    }

    fun newId(ctx: Context): Int = (all(ctx).maxOfOrNull { it.id } ?: 0) + 1
}

/** Ajustes generales de la app. */
object AppSettings {
    private const val PREFS = "settings"
    private const val KEY_VOLUME = "volume_percent"
    const val MIN_VOLUME = 10

    private fun prefs(ctx: Context) =
        ctx.createDeviceProtectedStorageContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    /** Volumen de la alarma en porcentaje (10–100). */
    fun volumePercent(ctx: Context): Int =
        prefs(ctx).getInt(KEY_VOLUME, 100).coerceIn(MIN_VOLUME, 100)

    fun setVolumePercent(ctx: Context, percent: Int) {
        prefs(ctx).edit().putInt(KEY_VOLUME, percent.coerceIn(MIN_VOLUME, 100)).apply()
    }

    /** Convierte el porcentaje en un nivel del volumen de alarma del sistema (mínimo 1). */
    fun alarmStreamLevel(ctx: Context, max: Int): Int =
        Math.ceil(max * volumePercent(ctx) / 100.0).toInt().coerceIn(1, max)
}
