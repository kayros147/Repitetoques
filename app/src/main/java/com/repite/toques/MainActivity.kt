package com.repite.toques

import android.app.Activity
import android.content.Intent
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.text.InputType
import android.view.Gravity
import android.widget.Button
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast

class MainActivity : Activity() {
    private lateinit var fondo: ImageView
    private val ajustes by lazy { getSharedPreferences("ajustes", MODE_PRIVATE) }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val caja = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(dp(24), dp(48), dp(24), dp(24))
        }

        fun texto(t: String, tam: Float) = TextView(this).apply {
            text = t
            textSize = tam
            gravity = Gravity.CENTER
            setTextColor(Color.WHITE)
            setShadowLayer(6f, 0f, 2f, Color.BLACK)
            setPadding(0, dp(8), 0, dp(8))
            caja.addView(this)
        }

        fun boton(t: String, accion: () -> Unit) = Button(this).apply {
            text = t
            isAllCaps = false
            setTextColor(Color.WHITE)
            setBackgroundResource(R.drawable.boton)
            setOnClickListener { accion() }
            caja.addView(this, LinearLayout.LayoutParams(-1, dp(48)).apply { topMargin = dp(12) })
        }

        caja.addView(
            ImageView(this).apply { setImageResource(R.mipmap.ic_launcher) },
            LinearLayout.LayoutParams(dp(96), dp(96))
        )
        texto("\u266a Repite Toques \u266a", 26f)
        boton("Encender / apagar panel") {
            val servicio = MacroService.activo
            if (servicio != null) servicio.alternarPanel()
            else aviso("El servicio no está funcionando. Actívalo, o apágalo y enciéndelo, en Accesibilidad")
        }
        boton("Abrir Accesibilidad") {
            startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
        }

        texto("Reloj: repetir cada (0 y 0 = sin pausa)", 16f)
        val minutosGuardados = ajustes.getLong("intervalo", 0L) / 60_000
        fun campo(pista: String, valor: Long) = EditText(this).apply {
            inputType = InputType.TYPE_CLASS_NUMBER
            hint = pista
            setText(valor.toString())
            gravity = Gravity.CENTER
            setTextColor(Color.WHITE)
        }
        val horas = campo("Horas", minutosGuardados / 60)
        val minutos = campo("Minutos", minutosGuardados % 60)
        val fila = LinearLayout(this).apply { gravity = Gravity.CENTER }
        fun etiqueta(t: String) = TextView(this).apply { text = t; setTextColor(Color.WHITE) }
        fila.addView(horas, LinearLayout.LayoutParams(dp(72), -2))
        fila.addView(etiqueta("horas   "))
        fila.addView(minutos, LinearLayout.LayoutParams(dp(72), -2))
        fila.addView(etiqueta("min"))
        caja.addView(fila)
        boton("Guardar reloj") {
            val h = (horas.text.toString().toLongOrNull() ?: 0L).coerceAtMost(999)
            val m = (minutos.text.toString().toLongOrNull() ?: 0L).coerceAtMost(999)
            ajustes.edit().putLong("intervalo", (h * 60 + m) * 60_000).apply()
            aviso("Guardado. Toca Parar y luego Repetir para aplicarlo")
        }

        boton("Elegir fondo") {
            val pedir = Intent(Intent.ACTION_OPEN_DOCUMENT)
                .addCategory(Intent.CATEGORY_OPENABLE)
                .setType("image/*")
            startActivityForResult(pedir, 1)
        }

        fondo = ImageView(this).apply {
            scaleType = ImageView.ScaleType.CENTER_CROP
            alpha = 0.6f
        }
        val raiz = FrameLayout(this)
        raiz.setBackgroundColor(Color.parseColor("#2A1B4D"))
        raiz.addView(fondo, FrameLayout.LayoutParams(-1, -1))
        raiz.addView(ScrollView(this).apply { addView(caja) })
        setContentView(raiz)
        ponerFondo()
    }

    private fun aviso(t: String) = Toast.makeText(this, t, Toast.LENGTH_LONG).show()

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        val uri = data?.data ?: return
        if (requestCode != 1 || resultCode != RESULT_OK) return
        contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
        ajustes.edit().putString("fondo", uri.toString()).apply()
        ponerFondo()
    }

    private fun ponerFondo() {
        val guardado = ajustes.getString("fondo", null) ?: return
        try {
            fondo.setImageURI(Uri.parse(guardado))
        } catch (e: SecurityException) {
            aviso("No pude abrir el fondo. Elígelo otra vez")
        }
    }
}
