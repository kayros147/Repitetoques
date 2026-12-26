package com.repite.toques

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.provider.Settings
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast

class MainActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val texto = TextView(this).apply {
            text = "Activa 'Repite Toques' en Accesibilidad. Aparecerá un panel flotante."
            textSize = 18f
        }
        val boton = Button(this).apply {
            text = "Abrir Accesibilidad"
            setOnClickListener { startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }
        }
        val encender = Button(this).apply {
            text = "Encender / apagar panel"
            setOnClickListener {
                val servicio = MacroService.activo
                if (servicio != null) servicio.alternarPanel()
                else Toast.makeText(
                    this@MainActivity,
                    "Primero activa el servicio en Accesibilidad",
                    Toast.LENGTH_LONG
                ).show()
            }
        }
        setContentView(LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(48, 96, 48, 48)
            addView(texto)
            addView(encender)
            addView(boton)
        })
    }
}
