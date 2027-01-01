package com.budswidget

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.app.AlertDialog
import android.bluetooth.BluetoothManager
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.pm.PackageManager
import android.os.Bundle
import android.view.Gravity
import android.widget.Button
import android.widget.CheckBox
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast

class MainActivity : Activity() {
    private lateinit var info: TextView
    private lateinit var themeButton: Button
    private lateinit var buttonsBox: LinearLayout

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val pad = (16 * resources.displayMetrics.density).toInt()
        val root = LinearLayout(this)
        root.orientation = LinearLayout.VERTICAL
        root.setPadding(pad, pad, pad, pad)

        val title = TextView(this)
        title.text = "Buds3 Pro Widget"
        title.textSize = 22f
        root.addView(title)

        val help = TextView(this)
        help.text = "1) Da permiso de Bluetooth.\n" +
            "2) Prueba que lee los Buds. Para CAMBIAR el modo de ruido tienen que estar puestos (fuera de la caja).\n" +
            "3) Añade el widget desde la pantalla de inicio: mantén pulsado > Widgets > Buds3 Pro Widget. " +
            "Hay cuatro tamaños: Completo (4×2), Compacto (2×2), Barra (4×1) y Modos (2×1)."
        help.setPadding(0, pad / 2, 0, pad / 2)
        root.addView(help)

        root.addView(button("1. Dar permiso de Bluetooth") { askPermission() })
        root.addView(button("Elegir auriculares (opcional)") { pickDevice() })
        themeButton = button("") { pickTheme() }
        root.addView(themeButton)
        refreshThemeLabel()

        root.addView(section("Porcentajes de batería del widget"))
        val shown = Config.gauges(this)
        for ((key, label) in listOf("l" to "Auricular izquierdo", "r" to "Auricular derecho", "c" to "Estuche")) {
            val cb = CheckBox(this)
            cb.text = label
            cb.isChecked = key in shown
            cb.setOnCheckedChangeListener { _, on -> setGauge(key, on) }
            root.addView(cb)
        }

        root.addView(section("Botones del widget: marca los que quieras y ordénalos"))
        buttonsBox = LinearLayout(this)
        buttonsBox.orientation = LinearLayout.VERTICAL
        root.addView(buttonsBox)
        renderButtons()

        root.addView(button("2. Probar: leer batería y modo") { test(null) })
        root.addView(button("Probar: Aislamiento") { test(Protocol.MODE_ANC) })
        root.addView(button("Probar: Apagado") { test(Protocol.MODE_OFF) })
        root.addView(button("Probar: Transparencia") { test(Protocol.MODE_AMBIENT) })
        root.addView(button("Probar: Adaptativo") { test(Protocol.MODE_ADAPTIVE) })
        root.addView(button("Copiar diagnóstico") { copyLog() })

        info = TextView(this)
        info.setPadding(0, pad, 0, 0)
        info.setTextIsSelectable(true)
        root.addView(info)

        val scroll = ScrollView(this)
        scroll.addView(root)
        setContentView(scroll)
    }

    override fun onResume() {
        super.onResume()
        showInfo()
    }

    private fun button(label: String, onClick: () -> Unit): Button {
        val b = Button(this)
        b.text = label
        b.setOnClickListener { onClick() }
        return b
    }

    private fun hasPermission(): Boolean =
        checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED

    private fun askPermission() {
        if (hasPermission()) {
            Toast.makeText(this, "Permiso ya concedido", Toast.LENGTH_SHORT).show()
        } else {
            requestPermissions(arrayOf(Manifest.permission.BLUETOOTH_CONNECT), 1)
        }
    }

    @SuppressLint("MissingPermission")
    private fun pickDevice() {
        if (!hasPermission()) {
            askPermission()
            return
        }
        val adapter = (getSystemService(Context.BLUETOOTH_SERVICE) as BluetoothManager).adapter
        val devices = adapter?.bondedDevices?.toList() ?: emptyList()
        if (devices.isEmpty()) {
            Toast.makeText(this, "No hay dispositivos emparejados", Toast.LENGTH_SHORT).show()
            return
        }
        val names = (listOf("Automático (recomendado)") +
            devices.map { (it.name ?: "?") + "  " + it.address }).toTypedArray()
        AlertDialog.Builder(this)
            .setTitle("Elige tus Buds3 Pro")
            .setItems(names) { _, i ->
                val e = Store.prefs(this).edit()
                if (i == 0) e.remove("addr") else e.putString("addr", devices[i - 1].address)
                e.remove("good")
                e.apply()
                showInfo()
            }
            .show()
    }

    private fun section(text: String): TextView {
        val t = TextView(this)
        t.text = text
        t.textSize = 16f
        t.setPadding(0, (16 * resources.displayMetrics.density).toInt(), 0, 0)
        return t
    }

    private fun setGauge(key: String, on: Boolean) {
        val now = Config.gauges(this).toMutableSet()
        if (on) now.add(key) else now.remove(key)
        Config.setGauges(this, now)
        Render.redrawAll(applicationContext)
    }

    /** Lista de botones: casilla para mostrarlo y flechas para cambiar el orden. */
    private fun renderButtons() {
        buttonsBox.removeAllViews()
        val list = Config.buttons(this)
        list.forEachIndexed { i, (mode, on) ->
            val row = LinearLayout(this)
            row.orientation = LinearLayout.HORIZONTAL
            row.gravity = Gravity.CENTER_VERTICAL
            val cb = CheckBox(this)
            cb.text = Config.modeName(mode)
            cb.isChecked = on
            cb.layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            cb.setOnCheckedChangeListener { _, checked -> setButtonOn(mode, checked) }
            row.addView(cb)
            row.addView(arrow("▲", i > 0) { moveButton(i, -1) })
            row.addView(arrow("▼", i < list.size - 1) { moveButton(i, 1) })
            buttonsBox.addView(row)
        }
    }

    private fun arrow(label: String, enabled: Boolean, onClick: () -> Unit): Button {
        val b = Button(this)
        b.text = label
        b.minWidth = 0
        b.minimumWidth = 0
        b.isEnabled = enabled
        b.setOnClickListener { onClick() }
        return b
    }

    private fun setButtonOn(mode: Int, on: Boolean) {
        val list = Config.buttons(this)
        val next = list.map { if (it.first == mode) mode to on else it }
        if (next.none { it.second }) {
            Toast.makeText(this, "Tiene que quedar al menos un botón", Toast.LENGTH_SHORT).show()
            buttonsBox.post { renderButtons() }
            return
        }
        Config.setButtons(this, next)
        Render.redrawAll(applicationContext)
    }

    private fun moveButton(index: Int, delta: Int) {
        val list = Config.buttons(this).toMutableList()
        val to = index + delta
        if (to !in list.indices) return
        val item = list.removeAt(index)
        list.add(to, item)
        Config.setButtons(this, list)
        Render.redrawAll(applicationContext)
        renderButtons()
    }

    private fun refreshThemeLabel() {
        themeButton.text = "Tema del widget: " + Theme.label(Store.theme(this))
    }

    private fun pickTheme() {
        val options = intArrayOf(Theme.SYSTEM, Theme.LIGHT, Theme.DARK)
        val names = options.map { Theme.label(it) }.toTypedArray()
        AlertDialog.Builder(this)
            .setTitle("Tema del widget")
            .setSingleChoiceItems(names, options.indexOf(Store.theme(this))) { dialog, i ->
                Store.setTheme(this, options[i])
                Render.redrawAll(applicationContext)
                refreshThemeLabel()
                dialog.dismiss()
            }
            .setNegativeButton("Cancelar", null)
            .show()
    }

    private fun test(mode: Int?) {
        if (!hasPermission()) {
            askPermission()
            return
        }
        info.text = "Conectando…"
        val app = applicationContext
        Thread {
            val err = BudsClient.run(app, mode)
            Render.redrawAll(app)
            runOnUiThread {
                showInfo()
                if (err.isNotEmpty()) Toast.makeText(this, err, Toast.LENGTH_LONG).show()
            }
        }.start()
    }

    private fun showInfo() {
        val p = Store.prefs(this)
        val sb = StringBuilder()
        sb.append("Permiso: ").append(if (hasPermission()) "sí" else "NO").append('\n')
        sb.append("Elegidos: ").append(p.getString("addr", "automático"))
            .append("  Último que funcionó: ").append(p.getString("good", "ninguno")).append('\n')
        sb.append("Izq ").append(p.getInt("l", -1))
            .append("  Der ").append(p.getInt("r", -1))
            .append("  Caja ").append(p.getInt("c", -1)).append('\n')
        sb.append("Modo (0=off,1=aislamiento,2=transparencia,3=adaptativo): ").append(p.getInt("mode", -1)).append('\n')
        sb.append("Último resultado: ").append(p.getString("msg", "") ?: "").append("\n\n")
        sb.append(p.getString("log", "") ?: "")
        info.text = sb.toString()
    }

    private fun copyLog() {
        val p = Store.prefs(this)
        val text = (p.getString("msg", "") ?: "") + "\n" + (p.getString("log", "") ?: "")
        val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        cm.setPrimaryClip(ClipData.newPlainText("diagnostico", text))
        Toast.makeText(this, "Diagnóstico copiado", Toast.LENGTH_SHORT).show()
    }

    @Deprecated("Deprecated in Java")
    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        showInfo()
    }
}
