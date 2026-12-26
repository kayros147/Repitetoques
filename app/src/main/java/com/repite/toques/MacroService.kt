package com.repite.toques

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.graphics.Color
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.PointF
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.text.InputType
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.widget.Button
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView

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

    companion object {
        var activo: MacroService? = null
    }

    private var posX = 0
    private var posY = 400

    override fun onServiceConnected() {
        wm = getSystemService(WINDOW_SERVICE) as WindowManager
        activo = this // el panel solo aparece con el botón de la app
    }

    /** Enciende o apaga el panel sin desactivar el servicio. */
    fun alternarPanel() {
        if (panel == null) mostrarPanel() else ocultarPanel()
    }

    private fun ocultarPanel() {
        parar()
        cerrarReloj()
        panel?.let { wm.removeView(it) }
        panel = null
    }

    private fun parametros(ancho: Int, alto: Int) = WindowManager.LayoutParams(
        ancho, alto,
        WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
        PixelFormat.TRANSLUCENT
    )

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    private fun mostrarPanel() {
        // Si ya existe, se vuelve a agregar para que quede por encima.
        panel?.let {
            val p = it.layoutParams
            wm.removeView(it)
            wm.addView(it, p)
            return
        }
        fun columna() = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
        }
        val caja = columna()
        caja.setBackgroundResource(R.drawable.panel)
        caja.setPadding(dp(4), dp(6), dp(4), dp(6))
        val botones = columna()
        val p = parametros(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT
        )
        p.gravity = Gravity.TOP or Gravity.START
        p.x = posX
        p.y = posY

        fun icono(grupo: LinearLayout, imagen: Int, nombre: String) = ImageView(this).also {
            it.setImageResource(imagen)
            it.contentDescription = nombre
            it.setPadding(dp(8), dp(8), dp(8), dp(8))
            grupo.addView(it, LinearLayout.LayoutParams(dp(40), dp(40)))
        }

        val asa = icono(caja, R.drawable.ic_mover, "Mover")
        var dedoX = 0f
        var dedoY = 0f
        asa.setOnTouchListener { _, e ->
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    dedoX = e.rawX - p.x
                    dedoY = e.rawY - p.y
                }
                MotionEvent.ACTION_MOVE -> {
                    p.x = (e.rawX - dedoX).toInt()
                    p.y = (e.rawY - dedoY).toInt()
                    posX = p.x
                    posY = p.y
                    wm.updateViewLayout(caja, p)
                }
            }
            true
        }

        val encoger = icono(caja, R.drawable.ic_menos, "Encoger")
        encoger.setOnClickListener {
            val oculto = botones.visibility == View.GONE
            botones.visibility = if (oculto) View.VISIBLE else View.GONE
            encoger.setImageResource(if (oculto) R.drawable.ic_menos else R.drawable.ic_mas)
        }
        icono(botones, R.drawable.ic_grabar, "Grabar").setOnClickListener { grabar() }
        icono(botones, R.drawable.ic_repetir, "Repetir").setOnClickListener { repetir() }
        icono(botones, R.drawable.ic_parar, "Parar").setOnClickListener { parar() }
        icono(botones, R.drawable.ic_reloj, "Reloj").setOnClickListener { mostrarReloj() }
        icono(botones, R.drawable.ic_apagar, "Apagar").setOnClickListener { ocultarPanel() }
        caja.addView(botones)

        cuenta = TextView(this).apply {
            setTextColor(Color.WHITE)
            textSize = 11f
            gravity = Gravity.CENTER
            visibility = View.GONE
        }
        caja.addView(cuenta)

        wm.addView(caja, p)
        panel = caja
    }

    /** Ventana flotante para elegir cada cuánto repetir. */
    private fun mostrarReloj() {
        parar()
        cerrarReloj()
        val ajustes = getSharedPreferences("ajustes", MODE_PRIVATE)
        val total = ajustes.getLong("intervalo", 0L) / 1000
        val caja = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundResource(R.drawable.panel)
            setPadding(dp(16), dp(16), dp(16), dp(16))
        }
        fun texto(t: String) = TextView(this).apply {
            text = t
            gravity = Gravity.CENTER
            setTextColor(Color.WHITE)
        }
        caja.addView(texto("Repetir cada (todo en 0 = sin pausa)"))
        val fila = LinearLayout(this).apply { gravity = Gravity.CENTER }
        fun campo(nombre: String, valor: Long): EditText {
            val columna = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
            val entrada = EditText(this).apply {
                inputType = InputType.TYPE_CLASS_NUMBER
                setText(valor.toString())
                setSelectAllOnFocus(true)
                gravity = Gravity.CENTER
                setTextColor(Color.WHITE)
            }
            columna.addView(entrada)
            columna.addView(texto(nombre))
            fila.addView(columna, LinearLayout.LayoutParams(dp(72), -2))
            return entrada
        }
        val horas = campo("Horas", total / 3600)
        val minutos = campo("Min", total / 60 % 60)
        val segundos = campo("Seg", total % 60)
        caja.addView(fila)

        val acciones = LinearLayout(this).apply { gravity = Gravity.CENTER }
        fun boton(t: String, accion: () -> Unit) = acciones.addView(Button(this).apply {
            text = t
            setOnClickListener { accion() }
        })
        fun leer(e: EditText) = (e.text.toString().toLongOrNull() ?: 0L).coerceIn(0L, 999L)
        boton("Cancelar") { cerrarReloj() }
        boton("Guardar") {
            val s = leer(horas) * 3600 + leer(minutos) * 60 + leer(segundos)
            ajustes.edit().putLong("intervalo", s * 1000).apply()
            cerrarReloj()
        }
        caja.addView(acciones)

        val p = parametros(dp(260), WindowManager.LayoutParams.WRAP_CONTENT)
        // Debe poder recibir el foco para que salga el teclado.
        p.flags = WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
        p.gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
        p.y = dp(80)
        wm.addView(caja, p)
        ventanaReloj = caja
    }

    private fun cerrarReloj() {
        ventanaReloj?.let { wm.removeView(it) }
        ventanaReloj = null
    }

    /** Evita que la pantalla se apague mientras el reloj espera. */
    private fun pantallaEncendida(si: Boolean) {
        val vista = panel ?: return
        val p = vista.layoutParams as WindowManager.LayoutParams
        val bandera = WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON
        p.flags = if (si) p.flags or bandera else p.flags and bandera.inv()
        wm.updateViewLayout(vista, p)
    }

    private fun esperar(hasta: Long, miRonda: Int) {
        if (!repitiendo || miRonda != ronda) return
        val falta = hasta - SystemClock.elapsedRealtime()
        if (falta <= 0) {
            cuenta?.visibility = View.GONE
            paso(0, miRonda)
            return
        }
        val s = (falta + 999) / 1000
        cuenta?.visibility = View.VISIBLE
        cuenta?.text = String.format("%d:%02d:%02d", s / 3600, s / 60 % 60, s % 60)
        reloj.postDelayed({ esperar(hasta, miRonda) }, minOf(falta, 1000L))
    }

    private fun grabar() {
        parar()
        cerrarReloj()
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
        cerrarReloj()
        if (trazos.isEmpty()) return
        repitiendo = true
        intervalo = getSharedPreferences("ajustes", MODE_PRIVATE).getLong("intervalo", 0L)
        pantallaEncendida(true)
        paso(0, ++ronda)
    }

    private var ronda = 0
    private var intervalo = 0L
    private var cuenta: TextView? = null
    private var ventanaReloj: View? = null

    private fun paso(i: Int, miRonda: Int) {
        if (!repitiendo || miRonda != ronda) return
        val trazo = trazos[i]
        reloj.postDelayed({
            if (repitiendo && miRonda == ronda) {
                ejecutar(trazo) {
                    if (i == trazos.lastIndex && intervalo > 0) {
                        esperar(SystemClock.elapsedRealtime() + intervalo, miRonda)
                    } else {
                        paso((i + 1) % trazos.size, miRonda)
                    }
                }
            }
        }, trazo.espera.coerceAtLeast(100))
    }

    private fun parar() {
        repitiendo = false
        ronda++
        reloj.removeCallbacksAndMessages(null)
        captura?.let { wm.removeView(it) }
        captura = null
        cuenta?.visibility = View.GONE
        pantallaEncendida(false)
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {}
    override fun onInterrupt() = parar()

    override fun onDestroy() {
        ocultarPanel()
        activo = null
        super.onDestroy()
    }
}
