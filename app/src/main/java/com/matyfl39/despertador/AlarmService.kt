package com.matyfl39.despertador

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.MediaPlayer
import android.media.RingtoneManager
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager

/**
 * Servicio en primer plano que hace sonar la alarma. No se detiene hasta que se
 * complete el reto en [AlarmActivity] (o tras [MAX_RING_MS] por seguridad).
 */
class AlarmService : Service() {

    private var player: MediaPlayer? = null
    private var vibrator: Vibrator? = null
    private var wakeLock: PowerManager.WakeLock? = null
    private var savedVolume: Int = -1
    private val handler = Handler(Looper.getMainLooper())

    private var alarmId = -1
    private var challenge = Challenge.MATH

    /** Cada pocos segundos vuelve a subir el volumen al nivel elegido (por si lo bajas dormido). */
    private val volumeKeeper = object : Runnable {
        override fun run() {
            enforceVolume()
            handler.postDelayed(this, 2000)
        }
    }

    private val autoStop = Runnable { stopRinging() }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopRinging()
            return START_NOT_STICKY
        }
        alarmId = intent?.getIntExtra(AlarmScheduler.EXTRA_ALARM_ID, -1) ?: -1
        challenge = intent?.getStringExtra(EXTRA_CHALLENGE)
            ?.let { runCatching { Challenge.valueOf(it) }.getOrNull() } ?: Challenge.MATH

        isRinging = true
        currentChallenge = challenge

        val notification = buildNotification()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(NOTIF_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK)
        } else {
            startForeground(NOTIF_ID, notification)
        }

        acquireWakeLock()
        startSound()
        startVibration()
        handler.removeCallbacks(volumeKeeper)
        handler.post(volumeKeeper)
        handler.removeCallbacks(autoStop)
        handler.postDelayed(autoStop, MAX_RING_MS)

        // Intenta abrir la pantalla del reto directamente (si el sistema lo permite).
        runCatching { startActivity(challengeIntent(this, challenge)) }

        return START_STICKY
    }

    private fun buildNotification(): Notification {
        val nm = getSystemService(NotificationManager::class.java)
        if (nm.getNotificationChannel(CHANNEL_ID) == null) {
            val ch = NotificationChannel(CHANNEL_ID, "Alarma sonando", NotificationManager.IMPORTANCE_HIGH).apply {
                description = "Se muestra mientras la alarma está sonando"
                setSound(null, null) // el sonido lo reproduce el servicio
                enableVibration(false)
                lockscreenVisibility = Notification.VISIBILITY_PUBLIC
                setBypassDnd(true)
            }
            nm.createNotificationChannel(ch)
        }
        val pi = PendingIntent.getActivity(
            this, 1, challengeIntent(this, challenge),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        return Notification.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_alarm)
            .setContentTitle("¡Despierta! ⏰")
            .setContentText("Toca para completar el reto (${challenge.title}) y apagar la alarma")
            .setCategory(Notification.CATEGORY_ALARM)
            .setVisibility(Notification.VISIBILITY_PUBLIC)
            .setOngoing(true)
            .setAutoCancel(false)
            .setContentIntent(pi)
            .setFullScreenIntent(pi, true)
            .build()
    }

    private fun acquireWakeLock() {
        if (wakeLock?.isHeld == true) return
        val pm = getSystemService(PowerManager::class.java)
        wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "Despertador:ring").apply {
            acquire(MAX_RING_MS + 60_000L)
        }
    }

    /** Pone el volumen de alarma al nivel elegido en ajustes y no deja que baje de ahí. */
    private fun enforceVolume() {
        val am = getSystemService(AudioManager::class.java)
        runCatching {
            val max = am.getStreamMaxVolume(AudioManager.STREAM_ALARM)
            val target = AppSettings.alarmStreamLevel(this, max)
            if (am.getStreamVolume(AudioManager.STREAM_ALARM) < target) {
                am.setStreamVolume(AudioManager.STREAM_ALARM, target, 0)
            }
        }
    }

    private fun startSound() {
        if (player != null) return
        val am = getSystemService(AudioManager::class.java)
        if (savedVolume < 0) savedVolume = am.getStreamVolume(AudioManager.STREAM_ALARM)
        // Fija exactamente el volumen elegido (también lo baja si el sistema estaba más alto).
        runCatching {
            val max = am.getStreamMaxVolume(AudioManager.STREAM_ALARM)
            am.setStreamVolume(AudioManager.STREAM_ALARM, AppSettings.alarmStreamLevel(this, max), 0)
        }

        val uri = RingtoneManager.getActualDefaultRingtoneUri(this, RingtoneManager.TYPE_ALARM)
            ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
            ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE)
        player = MediaPlayer().apply {
            setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_ALARM)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build(),
            )
            isLooping = true
            try {
                setDataSource(this@AlarmService, uri)
                prepare()
                start()
            } catch (e: Exception) {
                // Si falla el tono del sistema, usa el de notificación como último recurso.
                runCatching {
                    reset()
                    setAudioAttributes(
                        AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM).build(),
                    )
                    isLooping = true
                    setDataSource(
                        this@AlarmService,
                        RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION),
                    )
                    prepare()
                    start()
                }
            }
        }
    }

    private fun startVibration() {
        val v = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            getSystemService(VibratorManager::class.java).defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            getSystemService(Vibrator::class.java)
        }
        vibrator = v
        val pattern = longArrayOf(0, 800, 400, 800, 400)
        val attrs = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM).build()
        @Suppress("DEPRECATION")
        v?.vibrate(VibrationEffect.createWaveform(pattern, 0), attrs)
    }

    private fun stopRinging() {
        handler.removeCallbacksAndMessages(null)
        runCatching { player?.stop() }
        runCatching { player?.release() }
        player = null
        vibrator?.cancel()
        if (savedVolume >= 0) {
            runCatching {
                getSystemService(AudioManager::class.java)
                    .setStreamVolume(AudioManager.STREAM_ALARM, savedVolume, 0)
            }
            savedVolume = -1
        }
        if (wakeLock?.isHeld == true) wakeLock?.release()
        isRinging = false
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() {
        if (isRinging) stopRinging()
        super.onDestroy()
    }

    companion object {
        const val ACTION_STOP = "com.matyfl39.despertador.STOP"
        const val EXTRA_CHALLENGE = "challenge"
        private const val CHANNEL_ID = "ringing"
        private const val NOTIF_ID = 42
        private const val MAX_RING_MS = 30 * 60 * 1000L

        @Volatile
        var isRinging = false
            private set

        @Volatile
        var currentChallenge = Challenge.MATH
            private set

        fun start(ctx: Context, alarmId: Int, challenge: Challenge) {
            val i = Intent(ctx, AlarmService::class.java)
                .putExtra(AlarmScheduler.EXTRA_ALARM_ID, alarmId)
                .putExtra(EXTRA_CHALLENGE, challenge.name)
            ctx.startForegroundService(i)
        }

        fun stop(ctx: Context) {
            ctx.startService(Intent(ctx, AlarmService::class.java).setAction(ACTION_STOP))
        }

        fun challengeIntent(ctx: Context, challenge: Challenge): Intent =
            Intent(ctx, AlarmActivity::class.java)
                .putExtra(EXTRA_CHALLENGE, challenge.name)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_USER_ACTION)
    }
}
