package com.matyfl39.despertador

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.app.NotificationManager
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.Ringtone
import android.media.RingtoneManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.LinearLayout
import android.widget.RadioButton
import android.widget.RadioGroup
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.Switch
import android.widget.TextView
import android.widget.TimePicker
import android.widget.Toast
import android.widget.ToggleButton

class MainActivity : Activity() {

    private lateinit var warnings: LinearLayout
    private lateinit var list: LinearLayout

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(32), dp(20), dp(32))
        }
        root.addView(text("Despertador", 34f, bold = true))
        root.addView(text("Solo se apaga si completas el reto.", 15f, color = 0xAAFFFFFF.toInt()))
        val version = runCatching { packageManager.getPackageInfo(packageName, 0).versionName }.getOrNull()
        root.addView(text("Versión ${version ?: "?"}", 12f, color = 0x66FFFFFF))

        warnings = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        root.addView(warnings, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(16) })

        root.addView(volumeCard(), LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(8) })

        root.addView(Button(this).apply {
            text = "+  Nueva alarma"
            textSize = 18f
            setOnClickListener { editAlarm(null) }
        }, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(16) })

        list = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        root.addView(list, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(8) })

        root.addView(Button(this).apply {
            text = "Probar alarma ahora"
            setOnClickListener { testAlarm() }
        }, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(24) })

        setContentView(ScrollView(this).apply { addView(root) })

        if (Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 1)
        }
    }

    override fun onResume() {
        super.onResume()
        AlarmScheduler.rescheduleAll(this)
        refresh()
        // Si la alarma está sonando y se abre la app, lleva directo al reto.
        if (AlarmService.isRinging) {
            startActivity(AlarmService.challengeIntent(this, AlarmService.currentChallenge))
        }
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        refresh()
    }

    // ---------- UI ----------

    private fun text(s: String, size: Float, bold: Boolean = false, color: Int = Color.WHITE) =
        TextView(this).apply {
            text = s
            textSize = size
            setTextColor(color)
            if (bold) setTypeface(typeface, Typeface.BOLD)
        }

    private fun card(color: Int = 0xFF1E1E1E.toInt()) = LinearLayout(this).apply {
        background = GradientDrawable().apply {
            setColor(color)
            cornerRadius = dp(16).toFloat()
        }
        setPadding(dp(16), dp(14), dp(16), dp(14))
    }

    private fun refresh() {
        refreshWarnings()
        list.removeAllViews()
        val alarms = AlarmStore.all(this)
        if (alarms.isEmpty()) {
            list.addView(text("Aún no tienes alarmas. Crea una con el botón de arriba.", 15f, color = 0x99FFFFFF.toInt()).apply {
                gravity = Gravity.CENTER
                setPadding(0, dp(32), 0, dp(32))
            })
        }
        alarms.forEach { alarm -> list.addView(alarmRow(alarm), LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(10) }) }
    }

    private fun alarmRow(alarm: Alarm): View = card().apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        val info = LinearLayout(this@MainActivity).apply { orientation = LinearLayout.VERTICAL }
        val dim = if (alarm.enabled) Color.WHITE else 0x66FFFFFF
        info.addView(text(alarm.timeText(), 40f, bold = true, color = dim))
        info.addView(text("${alarm.daysText()} · Reto: ${alarm.challenge.title}", 14f, color = 0xAAFFFFFF.toInt()))
        addView(info, LinearLayout.LayoutParams(0, -2, 1f))
        addView(Switch(this@MainActivity).apply {
            isChecked = alarm.enabled
            setOnCheckedChangeListener { _, on -> saveAlarm(alarm.copy(enabled = on)) }
        })
        setOnClickListener { editAlarm(alarm) }
        setOnLongClickListener { confirmDelete(alarm); true }
    }

    private fun volumeCard(): View = card().apply {
        orientation = LinearLayout.VERTICAL
        val title = text("", 16f, bold = true)
        fun label(p: Int) { title.text = "🔊 Volumen de la alarma: $p%" }
        val current = AppSettings.volumePercent(this@MainActivity)
        label(current)
        addView(title)
        addView(text("Al soltar la barra suena una muestra. Aunque bajes el volumen del teléfono, la alarma vuelve a este nivel.", 13f, color = 0xAAFFFFFF.toInt()))
        addView(SeekBar(this@MainActivity).apply {
            min = AppSettings.MIN_VOLUME / 10
            max = 10
            progress = current / 10
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(sb: SeekBar, value: Int, fromUser: Boolean) = label(value * 10)
                override fun onStartTrackingTouch(sb: SeekBar) {}
                override fun onStopTrackingTouch(sb: SeekBar) {
                    AppSettings.setVolumePercent(this@MainActivity, sb.progress * 10)
                    previewVolume()
                }
            })
        }, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(12) })
    }

    private var preview: Ringtone? = null
    private val previewHandler = Handler(Looper.getMainLooper())

    /** Reproduce 2 segundos del tono de alarma al volumen elegido y deja el volumen como estaba. */
    private fun previewVolume() {
        if (AlarmService.isRinging) return
        val am = getSystemService(AudioManager::class.java)
        val before = am.getStreamVolume(AudioManager.STREAM_ALARM)
        val max = am.getStreamMaxVolume(AudioManager.STREAM_ALARM)
        previewHandler.removeCallbacksAndMessages(null)
        preview?.stop()
        runCatching { am.setStreamVolume(AudioManager.STREAM_ALARM, AppSettings.alarmStreamLevel(this, max), 0) }
        val uri = RingtoneManager.getActualDefaultRingtoneUri(this, RingtoneManager.TYPE_ALARM)
            ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
        preview = RingtoneManager.getRingtone(this, uri)?.apply {
            audioAttributes = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM).build()
            play()
        }
        previewHandler.postDelayed({
            preview?.stop()
            preview = null
            runCatching { am.setStreamVolume(AudioManager.STREAM_ALARM, before, 0) }
        }, 2000)
    }

    override fun onPause() {
        super.onPause()
        // Corta el sonido de muestra; el volumen se restaura igual con la tarea programada.
        preview?.stop()
    }

    private fun refreshWarnings() {
        warnings.removeAllViews()
        val pkg = Uri.parse("package:$packageName")

        if (Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            addWarning("Activa las notificaciones para que la alarma pueda mostrarse.") {
                startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, packageName))
            }
        }
        if (!AlarmScheduler.canScheduleExact(this) && Build.VERSION.SDK_INT >= 31) {
            addWarning("Permite \"Alarmas y recordatorios\" para que suene a la hora exacta.") {
                startActivity(Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, pkg))
            }
        }
        if (Build.VERSION.SDK_INT >= 34 &&
            !getSystemService(NotificationManager::class.java).canUseFullScreenIntent()
        ) {
            addWarning("Permite \"notificaciones de pantalla completa\" para que el reto aparezca con el teléfono bloqueado.") {
                startActivity(Intent(Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT, pkg))
            }
        }
        if (!getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(packageName)) {
            addWarning("Quita la optimización de batería para que el sistema no mate la alarma.") {
                startActivity(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, pkg))
            }
        }
    }

    private fun addWarning(message: String, action: () -> Unit) {
        val c = card(0xFF4E342E.toInt()).apply {
            orientation = LinearLayout.VERTICAL
            addView(text("⚠ $message", 14f))
            addView(Button(this@MainActivity).apply {
                text = "Arreglar"
                setOnClickListener { runCatching(action) }
            })
        }
        warnings.addView(c, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(8) })
    }

    // ---------- Acciones ----------

    private fun saveAlarm(alarm: Alarm) {
        AlarmStore.upsert(this, alarm)
        val time = AlarmScheduler.schedule(this, alarm)
        if (alarm.enabled) {
            val msg = if (time != null) AlarmScheduler.describeIn(time)
            else "No se pudo programar: revisa los permisos"
            Toast.makeText(this, msg, Toast.LENGTH_LONG).show()
        }
        refresh()
    }

    private fun confirmDelete(alarm: Alarm) {
        AlertDialog.Builder(this)
            .setTitle("¿Borrar la alarma de las ${alarm.timeText()}?")
            .setPositiveButton("Borrar") { _, _ ->
                AlarmScheduler.cancel(this, alarm.id)
                AlarmStore.delete(this, alarm.id)
                refresh()
            }
            .setNegativeButton("Cancelar", null)
            .show()
    }

    private fun editAlarm(existing: Alarm?) {
        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(8), dp(16), 0)
        }

        val picker = TimePicker(this).apply {
            setIs24HourView(true)
            hour = existing?.hour ?: 6
            minute = existing?.minute ?: 0
        }
        content.addView(picker)

        content.addView(TextView(this).apply { text = "Repetir (vacío = una vez)" })
        val dayRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        val toggles = Alarm.DAY_ORDER.associateWith { day ->
            ToggleButton(this).apply {
                val letter = Alarm.DAY_SHORT.getValue(day)
                textOn = letter
                textOff = letter
                isChecked = existing?.days?.contains(day) ?: false
                setPadding(0, 0, 0, 0)
                minWidth = 0
                minimumWidth = 0
            }
        }
        toggles.values.forEach { dayRow.addView(it, LinearLayout.LayoutParams(0, -2, 1f)) }
        content.addView(dayRow)

        content.addView(TextView(this).apply {
            text = "Reto para apagarla"
            setPadding(0, dp(12), 0, 0)
        })
        val group = RadioGroup(this)
        Challenge.entries.forEachIndexed { i, ch ->
            group.addView(RadioButton(this).apply {
                id = 1000 + i
                text = "${ch.title} — ${ch.description}"
                isChecked = (existing?.challenge ?: Challenge.MATH) == ch
            })
        }
        content.addView(group)

        AlertDialog.Builder(this)
            .setTitle(if (existing == null) "Nueva alarma" else "Editar alarma")
            .setView(ScrollView(this).apply { addView(content) })
            .setPositiveButton("Guardar") { _, _ ->
                val days = toggles.filterValues { it.isChecked }.keys
                val challenge = Challenge.entries.getOrElse(group.checkedRadioButtonId - 1000) { Challenge.MATH }
                saveAlarm(
                    Alarm(
                        id = existing?.id ?: AlarmStore.newId(this),
                        hour = picker.hour,
                        minute = picker.minute,
                        days = days,
                        challenge = challenge,
                        enabled = true,
                    ),
                )
            }
            .setNegativeButton("Cancelar", null)
            .show()
    }

    private fun testAlarm() {
        val names = Challenge.entries.map { it.title }.toTypedArray()
        AlertDialog.Builder(this)
            .setTitle("¿Con qué reto quieres probar?")
            .setItems(names) { _, which ->
                AlarmService.start(this, -1, Challenge.entries[which])
            }
            .setNegativeButton("Cancelar", null)
            .show()
    }
}
