package com.matyfl39.despertador

import android.app.Activity
import android.app.KeyguardManager
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import android.view.Gravity
import android.view.KeyEvent
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.window.OnBackInvokedDispatcher
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Pantalla que aparece cuando suena la alarma. No tiene botón de "apagar": la única forma
 * de silenciarla es completar el reto. Atrás está bloqueado y el volumen no la baja.
 */
class AlarmActivity : Activity() {

    private var steps: List<ChallengeStep> = emptyList()
    private var index = 0
    private var current: ChallengeStep? = null
    private lateinit var container: FrameLayout
    private lateinit var stepLabel: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setShowWhenLocked(true)
        setTurnScreenOn(true)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        getSystemService(KeyguardManager::class.java)?.requestDismissKeyguard(this, null)

        if (Build.VERSION.SDK_INT >= 33) {
            // Bloquea el gesto/botón "atrás".
            onBackInvokedDispatcher.registerOnBackInvokedCallback(OnBackInvokedDispatcher.PRIORITY_OVERLAY) {}
        }

        val challenge = intent.getStringExtra(AlarmService.EXTRA_CHALLENGE)
            ?.let { runCatching { Challenge.valueOf(it) }.getOrNull() }
            ?: AlarmService.currentChallenge

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            val pad = (24 * resources.displayMetrics.density).toInt()
            setPadding(pad, pad * 2, pad, pad)
        }
        root.addView(TextView(this).apply {
            text = SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date())
            textSize = 72f
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
        })
        root.addView(TextView(this).apply {
            text = "¡Arriba! Completa el reto para apagarla"
            textSize = 18f
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
        })
        stepLabel = TextView(this).apply {
            textSize = 14f
            setTextColor(0xCCFFFFFF.toInt())
            gravity = Gravity.CENTER
        }
        root.addView(stepLabel)
        container = FrameLayout(this)
        root.addView(container, LinearLayout.LayoutParams(-1, -2).apply {
            topMargin = (32 * resources.displayMetrics.density).toInt()
        })
        setContentView(ScrollView(this).apply { addView(root) })

        steps = ChallengeStep.forChallenge(challenge).map { factory -> factory(this) { advance() } }
        showStep(0)
    }

    private fun showStep(i: Int) {
        current?.stop()
        index = i
        val step = steps[i]
        current = step
        stepLabel.text = if (steps.size > 1) "Reto ${i + 1} de ${steps.size}" else ""
        container.removeAllViews()
        container.addView(step.createView())
        step.start()
    }

    private fun advance() {
        runOnUiThread {
            if (index + 1 < steps.size) showStep(index + 1) else finishAlarm()
        }
    }

    private fun finishAlarm() {
        current?.stop()
        current = null
        AlarmService.stop(this)
        finish()
    }

    override fun onResume() {
        super.onResume()
        current?.start()
        // Si la alarma ya no suena (p. ej. se apagó sola), no tiene sentido mostrar el reto.
        if (!AlarmService.isRinging) finish()
    }

    override fun onPause() {
        super.onPause()
        current?.stop()
    }

    @Deprecated("Bloqueamos atrás en versiones antiguas")
    override fun onBackPressed() {
        // No hacer nada: no se puede salir con "atrás".
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean {
        // Los botones de volumen no silencian la alarma.
        if (keyCode == KeyEvent.KEYCODE_VOLUME_DOWN || keyCode == KeyEvent.KEYCODE_VOLUME_UP ||
            keyCode == KeyEvent.KEYCODE_VOLUME_MUTE
        ) return true
        return super.onKeyDown(keyCode, event)
    }
}
