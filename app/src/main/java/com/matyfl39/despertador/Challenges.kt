package com.matyfl39.despertador

import android.app.Activity
import android.graphics.Color
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.text.InputType
import android.view.ActionMode
import android.view.Gravity
import android.view.Menu
import android.view.MenuItem
import android.view.View
import android.view.inputmethod.EditorInfo
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import kotlin.math.sqrt
import kotlin.random.Random

/** Un reto que hay que superar para apagar la alarma. */
abstract class ChallengeStep(protected val activity: Activity, protected val onDone: () -> Unit) {
    abstract fun createView(): View
    open fun start() {}
    open fun stop() {}

    protected fun label(text: String, size: Float, bold: Boolean = false) = TextView(activity).apply {
        this.text = text
        textSize = size
        setTextColor(Color.WHITE)
        gravity = Gravity.CENTER
        if (bold) setTypeface(typeface, android.graphics.Typeface.BOLD)
    }

    protected fun column() = LinearLayout(activity).apply {
        orientation = LinearLayout.VERTICAL
        gravity = Gravity.CENTER_HORIZONTAL
    }

    protected fun dp(v: Int) = (v * activity.resources.displayMetrics.density).toInt()

    companion object {
        fun forChallenge(c: Challenge): List<(Activity, () -> Unit) -> ChallengeStep> = when (c) {
            Challenge.MATH -> listOf(::MathStep)
            Challenge.SHAKE -> listOf(::ShakeStep)
            Challenge.TYPE -> listOf(::TypeStep)
            Challenge.ALL -> listOf(::MathStep, ::ShakeStep, ::TypeStep)
        }
    }
}

/** Resolver 3 operaciones tipo "17 × 8 + 46". Si fallas, cambia la operación. */
class MathStep(activity: Activity, onDone: () -> Unit) : ChallengeStep(activity, onDone) {
    private val total = 3
    private var solved = 0
    private var answer = 0
    private lateinit var problem: TextView
    private lateinit var progress: TextView
    private lateinit var input: EditText

    override fun createView(): View = column().apply {
        progress = label("", 18f)
        problem = label("", 40f, bold = true)
        input = EditText(activity).apply {
            inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_SIGNED
            textSize = 32f
            gravity = Gravity.CENTER
            setTextColor(Color.WHITE)
            setHintTextColor(0x99FFFFFF.toInt())
            hint = "?"
            imeOptions = EditorInfo.IME_ACTION_DONE
            setOnEditorActionListener { _, _, _ -> check(); true }
        }
        val ok = Button(activity).apply {
            text = "Comprobar"
            textSize = 20f
            setOnClickListener { check() }
        }
        addView(progress)
        addView(problem, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(16) })
        addView(input, LinearLayout.LayoutParams(dp(220), -2).apply { topMargin = dp(16) })
        addView(ok, LinearLayout.LayoutParams(dp(220), -2).apply { topMargin = dp(12) })
        next()
    }

    private fun next() {
        val a = Random.nextInt(12, 30)
        val b = Random.nextInt(3, 10)
        val c = Random.nextInt(10, 100)
        answer = a * b + c
        problem.text = "$a × $b + $c"
        progress.text = "Operación ${solved + 1} de $total"
        input.setText("")
        input.requestFocus()
    }

    private fun check() {
        val value = input.text.toString().trim().toIntOrNull()
        if (value == answer) {
            solved++
            if (solved >= total) onDone() else next()
        } else {
            input.error = "Incorrecto, prueba otra"
            next()
        }
    }
}

/** Agitar el teléfono N veces (te obliga a tenerlo en la mano y moverte). */
class ShakeStep(activity: Activity, onDone: () -> Unit) : ChallengeStep(activity, onDone), SensorEventListener {
    private val goal = 40
    private var count = 0
    private var lastShake = 0L
    private var finished = false
    private lateinit var counter: TextView
    private lateinit var bar: ProgressBar
    private val sensorManager = activity.getSystemService(SensorManager::class.java)
    private val accel: Sensor? = sensorManager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)

    override fun createView(): View = column().apply {
        addView(label("¡Agita el teléfono!", 28f, bold = true))
        counter = label("0 / $goal", 48f, bold = true)
        bar = ProgressBar(activity, null, android.R.attr.progressBarStyleHorizontal).apply {
            max = goal
            progress = 0
        }
        addView(counter, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(24) })
        addView(bar, LinearLayout.LayoutParams(dp(260), dp(24)).apply { topMargin = dp(16) })
        if (accel == null) {
            // Sin acelerómetro no se puede agitar: este reto se da por superado.
            addView(label("Este teléfono no tiene acelerómetro", 16f))
        }
    }

    private var registered = false

    override fun start() {
        if (finished || registered) return
        if (accel == null) {
            finished = true
            onDone()
            return
        }
        registered = sensorManager.registerListener(this, accel, SensorManager.SENSOR_DELAY_GAME)
    }

    override fun stop() {
        if (registered) sensorManager.unregisterListener(this)
        registered = false
    }

    override fun onSensorChanged(event: SensorEvent) {
        if (finished) return
        val (x, y, z) = Triple(event.values[0], event.values[1], event.values[2])
        val force = sqrt(x * x + y * y + z * z) - SensorManager.GRAVITY_EARTH
        val now = System.currentTimeMillis()
        if (force > 12f && now - lastShake > 250) {
            lastShake = now
            count++
            counter.text = "$count / $goal"
            bar.progress = count
            if (count >= goal) {
                finished = true
                stop()
                onDone()
            }
        }
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {}
}

/** Escribir exactamente una frase (sin poder pegar). */
class TypeStep(activity: Activity, onDone: () -> Unit) : ChallengeStep(activity, onDone) {
    private val phrase = PHRASES.random()
    private lateinit var input: EditText

    override fun createView(): View = column().apply {
        addView(label("Escribe exactamente:", 20f))
        addView(label(phrase, 24f, bold = true), LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(16) })
        input = EditText(activity).apply {
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
            textSize = 20f
            setTextColor(Color.WHITE)
            setHintTextColor(0x99FFFFFF.toInt())
            hint = "Escribe aquí…"
            isLongClickable = false
            customSelectionActionModeCallback = NoPaste
            customInsertionActionModeCallback = NoPaste
        }
        val ok = Button(activity).apply {
            text = "Comprobar"
            textSize = 20f
            setOnClickListener { check() }
        }
        addView(input, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(16) })
        addView(ok, LinearLayout.LayoutParams(dp(220), -2).apply { topMargin = dp(12) })
    }

    private fun check() {
        if (normalize(input.text.toString()) == normalize(phrase)) onDone()
        else input.error = "No coincide. Revisa mayúsculas y puntos."
    }

    /** Ignora tildes y espacios extra (algunos teclados no las ponen fácil). */
    private fun normalize(s: String): String =
        java.text.Normalizer.normalize(s.trim(), java.text.Normalizer.Form.NFD)
            .replace(Regex("\\p{M}+"), "")
            .replace(Regex("\\s+"), " ")

    private object NoPaste : ActionMode.Callback {
        override fun onCreateActionMode(mode: ActionMode?, menu: Menu?) = false
        override fun onPrepareActionMode(mode: ActionMode?, menu: Menu?) = false
        override fun onActionItemClicked(mode: ActionMode?, item: MenuItem?) = false
        override fun onDestroyActionMode(mode: ActionMode?) {}
    }

    companion object {
        val PHRASES = listOf(
            "Hoy me levanto a la primera y sin excusas.",
            "Ya estoy despierto y voy a tomar agua.",
            "Cinco minutos más nunca son cinco minutos.",
            "El día empieza ahora, no después.",
            "Me levanto, abro la cortina y me estiro.",
            "Dormir más no me va a quitar el sueño.",
        )
    }
}
