package com.repite.toques

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.PointF
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.widget.Button
import android.widget.LinearLayout

/** Un toque o deslizamiento: espera previa, duración y puntos recorridos. */
data class Trazo(val espera: Long, val duracion: Long, val puntos: List<PointF>)

class MacroService : AccessibilityService() {
    private lateinit var wm: WindowManager
    private val reloj = Handler(Looper.getMainLooper())
    private val trazos = mutableListOf<Trazo>()
    private var panel: View? = null
    private var captura: View? = null
    private var repitiendo = false
    private var finAnterior = 0L

    override fun onServiceConnected() {
        wm = getSystemService(WINDOW_SERVICE) as WindowManager
        mostrarPanel()
    }

    private fun parametros(ancho: Int, alto: Int) = WindowManager.LayoutParams(
        ancho, alto,
        WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
        PixelFormat.TRANSLUCENT
    )

    private fun mostrarPanel() {
        panel?.let { wm.removeView(it) }
        val caja = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        fun boton(nombre: String, accion: () -> Unit) =
            caja.addView(Button(this).apply { text = nombre; setOnClickListener { accion() } })
        boton("Grabar") { grabar() }
        boton("Repetir") { repetir() }
        boton("Parar") { parar() }
        val p = parametros(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT
        )
        p.gravity = Gravity.END or Gravity.CENTER_VERTICAL
        wm.addView(caja, p)
        panel = caja
    }

    private fun grabar() {
        parar()
        trazos.clear()
        finAnterior = SystemClock.uptimeMillis()

        val vista = View(this)
        vista.setBackgroundColor(0x22FF0000) // tono rojo = grabando
        var puntos = mutableListOf<PointF>()
        var inicio = 0L

        vista.setOnTouchListener { _, e ->
            val punto = PointF(e.rawX.coerceAtLeast(0f), e.rawY.coerceAtLeast(0f))
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    puntos = mutableListOf(punto)
                    inicio = e.eventTime
                }
                MotionEvent.ACTION_MOVE -> puntos.add(punto)
                MotionEvent.ACTION_UP -> {
                    puntos.add(punto)
                    val trazo = Trazo(
                        (inicio - finAnterior).coerceAtLeast(0),
                        (e.eventTime - inicio).coerceIn(1, 59_000),
                        puntos.toList()
                    )
                    trazos.add(trazo)
                    pasarALaApp(trazo)
                }
            }
            true
        }
        wm.addView(
            vista,
            parametros(
                WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.MATCH_PARENT
            )
        )
        captura = vista
        mostrarPanel() // el panel queda por encima de la capa de grabación
    }

    /** La capa deja pasar el gesto a la app de abajo y luego vuelve a escuchar. */
    private fun pasarALaApp(trazo: Trazo) {
        tocable(false)
        reloj.postDelayed({
            ejecutar(trazo) {
                finAnterior = SystemClock.uptimeMillis()
                tocable(true)
            }
        }, 100)
    }

    private fun tocable(si: Boolean) {
        val vista = captura ?: return
        val p = vista.layoutParams as WindowManager.LayoutParams
        val bandera = WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
        p.flags = if (si) p.flags and bandera.inv() else p.flags or bandera
        wm.updateViewLayout(vista, p)
    }

    private fun ejecutar(trazo: Trazo, alTerminar: () -> Unit) {
        val camino = Path()
        camino.moveTo(trazo.puntos[0].x, trazo.puntos[0].y)
        trazo.puntos.drop(1).forEach { camino.lineTo(it.x, it.y) }
        val gesto = GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(camino, 0, trazo.duracion))
            .build()
        val aviso = object : GestureResultCallback() {
            override fun onCompleted(g: GestureDescription?) = alTerminar()
            override fun onCancelled(g: GestureDescription?) = alTerminar()
        }
        if (!dispatchGesture(gesto, aviso, null)) alTerminar()
    }

    private fun repetir() {
        parar()
        if (trazos.isEmpty()) return
        repitiendo = true
        paso(0, ++ronda)
    }

    private var ronda = 0

    private fun paso(i: Int, miRonda: Int) {
        if (!repitiendo || miRonda != ronda) return
        val trazo = trazos[i]
        reloj.postDelayed({
            if (repitiendo && miRonda == ronda) {
                ejecutar(trazo) { paso((i + 1) % trazos.size, miRonda) }
            }
        }, trazo.espera.coerceAtLeast(100))
    }

    private fun parar() {
        repitiendo = false
        ronda++
        reloj.removeCallbacksAndMessages(null)
        captura?.let { wm.removeView(it) }
        captura = null
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {}
    override fun onInterrupt() = parar()

    override fun onDestroy() {
        parar()
        panel?.let { wm.removeView(it) }
        panel = null
        super.onDestroy()
    }
}
