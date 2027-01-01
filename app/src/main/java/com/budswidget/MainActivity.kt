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
import android.content.res.ColorStateList
import android.content.res.Configuration
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.WindowInsetsController
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Pantalla de ajustes y pruebas. Todo el color se fija a mano para que se lea igual en claro y oscuro. */
class MainActivity : Activity() {

    private class Pal(
        val bg: Int, val card: Int, val text: Int, val sub: Int,
        val accent: Int, val accentInk: Int, val chip: Int, val ok: Int, val warn: Int
    )

    private lateinit var pal: Pal
    private lateinit var scroll: ScrollView
    private var night = false
    private var busy = false
    private var showLog = false

    private val match = ViewGroup.LayoutParams.MATCH_PARENT
    private val wrap = ViewGroup.LayoutParams.WRAP_CONTENT

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        actionBar?.hide()
        window.setDecorFitsSystemWindows(true)
        scroll = ScrollView(this)
        setContentView(scroll)
        render()
    }

    override fun onResume() {
        super.onResume()
        render()
    }

    // ------------------------------------------------------------------ utilidades de dibujo

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()

    private fun argb(v: Long): Int = v.toInt()

    private fun palette(): Pal = if (night) {
        Pal(
            bg = argb(0xFF12141B), card = argb(0xFF1E212B), text = argb(0xFFFFFFFF), sub = argb(0xFFA3A8BA),
            accent = argb(0xFF8FA8FF), accentInk = argb(0xFF101114), chip = argb(0xFF2B2F3C),
            ok = argb(0xFF3DDC97), warn = argb(0xFFFFB84D)
        )
    } else {
        Pal(
            bg = argb(0xFFF2F4F8), card = argb(0xFFFFFFFF), text = argb(0xFF14161C), sub = argb(0xFF5E6475),
            accent = argb(0xFF3556D6), accentInk = argb(0xFFFFFFFF), chip = argb(0xFFE6E9F1),
            ok = argb(0xFF0E8F68), warn = argb(0xFFB26A00)
        )
    }

    private fun rounded(color: Int, radiusDp: Int): GradientDrawable {
        val d = GradientDrawable()
        d.setColor(color)
        d.cornerRadius = dp(radiusDp).toFloat()
        return d
    }

    private fun ripple(bg: Drawable): Drawable =
        RippleDrawable(ColorStateList.valueOf(if (night) argb(0x33FFFFFF) else argb(0x22000000)), bg, null)

    private fun lp(w: Int, h: Int, weight: Float = 0f, top: Int = 0, start: Int = 0): LinearLayout.LayoutParams {
        val p = LinearLayout.LayoutParams(w, h, weight)
        p.topMargin = dp(top)
        p.marginStart = dp(start)
        return p
    }

    private fun label(s: String, sp: Float, color: Int, bold: Boolean = false): TextView {
        val t = TextView(this)
        t.text = s
        t.textSize = sp
        t.setTextColor(color)
        if (bold) t.typeface = Typeface.DEFAULT_BOLD
        return t
    }

    private fun card(title: String, hint: String? = null): LinearLayout {
        val c = LinearLayout(this)
        c.orientation = LinearLayout.VERTICAL
        c.background = rounded(pal.card, 20)
        c.setPadding(dp(16), dp(16), dp(16), dp(16))
        c.addView(label(title, 17f, pal.text, true))
        if (hint != null) c.addView(label(hint, 13f, pal.sub), lp(match, wrap, top = 4))
        return c
    }

    /** Botón o casilla con forma de píldora. Seleccionado = relleno con el color de acento. */
    private fun chip(text: String, selected: Boolean, enabled: Boolean = true, onClick: () -> Unit): TextView {
        val t = TextView(this)
        t.text = text
        t.textSize = 14f
        t.gravity = Gravity.CENTER
        t.minHeight = dp(48)
        t.setPadding(dp(12), 0, dp(12), 0)
        t.setTextColor(if (selected) pal.accentInk else pal.text)
        t.typeface = if (selected) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
        t.background = ripple(rounded(if (selected) pal.accent else pal.chip, 24))
        t.alpha = if (enabled) 1f else 0.4f
        t.isEnabled = enabled
        t.setOnClickListener { onClick() }
        return t
    }

    private fun keyValue(key: String, value: String, valueColor: Int): LinearLayout {
        val row = LinearLayout(this)
        row.orientation = LinearLayout.HORIZONTAL
        row.addView(label(key, 14f, pal.sub), lp(0, wrap, 1f))
        val v = label(value, 14f, valueColor, true)
        v.gravity = Gravity.END
        row.addView(v, lp(0, wrap, 1f))
        return row
    }

    private fun stat(name: String, value: String): LinearLayout {
        val b = LinearLayout(this)
        b.orientation = LinearLayout.VERTICAL
        b.gravity = Gravity.CENTER
        b.setPadding(dp(6), dp(12), dp(6), dp(12))
        b.background = rounded(pal.chip, 16)
        val v = label(value, 22f, pal.text, true)
        v.gravity = Gravity.CENTER
        b.addView(v)
        val n = label(name, 12f, pal.sub)
        n.gravity = Gravity.CENTER
        b.addView(n)
        return b
    }

    // ------------------------------------------------------------------ pantalla

    private fun render() {
        night = (resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES
        pal = palette()
        window.decorView.setBackgroundColor(pal.bg)
        window.statusBarColor = pal.bg
        window.navigationBarColor = pal.bg
        val light = WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS or
            WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS
        window.insetsController?.setSystemBarsAppearance(if (night) 0 else light, light)
        scroll.setBackgroundColor(pal.bg)
        val y = scroll.scrollY
        scroll.removeAllViews()
        scroll.addView(content())
        scroll.post { scroll.scrollTo(0, y) }
    }

    private fun content(): View {
        val col = LinearLayout(this)
        col.orientation = LinearLayout.VERTICAL
        col.setPadding(dp(16), dp(20), dp(16), dp(32))
        col.addView(label("Galaxy Buds3 Pro", 26f, pal.text, true))
        col.addView(label("Widget de ruido y batería", 14f, pal.sub), lp(match, wrap, top = 2))
        col.addView(connectionCard(), lp(match, wrap, top = 16))
        col.addView(testCard(), lp(match, wrap, top = 12))
        col.addView(themeCard(), lp(match, wrap, top = 12))
        col.addView(gaugesCard(), lp(match, wrap, top = 12))
        col.addView(buttonsCard(), lp(match, wrap, top = 12))
        col.addView(howToCard(), lp(match, wrap, top = 12))
        col.addView(diagnosticCard(), lp(match, wrap, top = 12))
        return col
    }

    private fun pctText(v: Int, min: Int): String = if (v in min..100) "$v%" else "--"

    private fun connectionCard(): View {
        val p = Store.prefs(this)
        val c = card("Conexión")
        val granted = hasPermission()

        val stats = LinearLayout(this)
        stats.orientation = LinearLayout.HORIZONTAL
        stats.addView(stat("Izquierdo", pctText(p.getInt("l", -1), 0)), lp(0, wrap, 1f))
        stats.addView(stat("Derecho", pctText(p.getInt("r", -1), 0)), lp(0, wrap, 1f, start = 8))
        stats.addView(stat("Estuche", pctText(p.getInt("c", -1), 1)), lp(0, wrap, 1f, start = 8))
        c.addView(stats, lp(match, wrap, top = 12))

        val mode = p.getInt("mode", -1)
        val ts = p.getLong("ts", 0L)
        val msg = p.getString("msg", "") ?: ""
        val result = when {
            busy -> "Conectando…" to pal.sub
            msg.isEmpty() -> "Correcto" to pal.ok
            else -> msg to pal.warn
        }
        val rows = LinearLayout(this)
        rows.orientation = LinearLayout.VERTICAL
        rows.addView(keyValue("Bluetooth", if (granted) "Permiso concedido" else "Falta el permiso", if (granted) pal.ok else pal.warn))
        rows.addView(keyValue("Modo actual", if (mode in 0..3) Config.modeName(mode) else "Sin leer", pal.text), lp(match, wrap, top = 8))
        rows.addView(
            keyValue(
                "Última lectura",
                if (ts > 0L) SimpleDateFormat("d MMM, HH:mm", Locale.getDefault()).format(Date(ts)) else "Todavía ninguna",
                pal.text
            ),
            lp(match, wrap, top = 8)
        )
        rows.addView(keyValue("Auriculares", deviceLabel(), pal.text), lp(match, wrap, top = 8))
        rows.addView(keyValue("Resultado", result.first, result.second), lp(match, wrap, top = 8))
        c.addView(rows, lp(match, wrap, top = 14))

        if (!granted) {
            c.addView(chip("Dar permiso de Bluetooth", true) { askPermission() }, lp(match, wrap, top = 14))
        }
        c.addView(
            chip(if (busy) "Conectando…" else "Leer batería y modo ahora", granted && !busy) { test(null) },
            lp(match, wrap, top = if (granted) 14 else 8)
        )
        c.addView(chip("Elegir auriculares", false, granted) { pickDevice() }, lp(match, wrap, top = 8))
        return c
    }

    private fun testCard(): View {
        val c = card("Probar modos", "Para cambiar el modo, los Buds tienen que estar puestos (fuera del estuche).")
        val current = Store.prefs(this).getInt("mode", -1)
        val modes = intArrayOf(Protocol.MODE_ANC, Protocol.MODE_OFF, Protocol.MODE_AMBIENT, Protocol.MODE_ADAPTIVE)
        val ok = hasPermission() && !busy
        for (pair in modes.toList().chunked(2)) {
            val row = LinearLayout(this)
            row.orientation = LinearLayout.HORIZONTAL
            pair.forEachIndexed { i, m ->
                row.addView(
                    chip(Config.modeName(m), m == current, ok) { test(m) },
                    lp(0, wrap, 1f, start = if (i == 0) 0 else 8)
                )
            }
            c.addView(row, lp(match, wrap, top = 8))
        }
        return c
    }

    private fun themeCard(): View {
        val c = card("Tema del widget", "\"Sistema\" sigue el modo claro u oscuro del móvil.")
        val current = Store.theme(this)
        val seg = LinearLayout(this)
        seg.orientation = LinearLayout.HORIZONTAL
        val options = listOf(Theme.SYSTEM to "Sistema", Theme.LIGHT to "Claro", Theme.DARK to "Oscuro")
        options.forEachIndexed { i, (value, name) ->
            seg.addView(
                chip(name, value == current) {
                    Store.setTheme(this, value)
                    Render.redrawAll(applicationContext)
                    render()
                },
                lp(0, wrap, 1f, start = if (i == 0) 0 else 8)
            )
        }
        c.addView(seg, lp(match, wrap, top = 12))
        return c
    }

    private fun gaugesCard(): View {
        val c = card("Porcentajes de batería", "Marca los que quieres ver en el widget.")
        val shown = Config.gauges(this)
        val row = LinearLayout(this)
        row.orientation = LinearLayout.HORIZONTAL
        val items = listOf("l" to "Izquierdo", "r" to "Derecho", "c" to "Estuche")
        items.forEachIndexed { i, (key, name) ->
            val on = key in shown
            row.addView(
                chip(if (on) "✓ $name" else name, on) {
                    val now = Config.gauges(this).toMutableSet()
                    if (on) now.remove(key) else now.add(key)
                    Config.setGauges(this, now)
                    Render.redrawAll(applicationContext)
                    render()
                },
                lp(0, wrap, 1f, start = if (i == 0) 0 else 8)
            )
        }
        c.addView(row, lp(match, wrap, top = 12))
        return c
    }

    private fun buttonsCard(): View {
        val c = card("Botones del widget", "Elige cuáles se ven y en qué orden.")
        val list = Config.buttons(this)
        var visible = 0
        list.forEachIndexed { i, (mode, on) ->
            if (on) visible++
            val row = LinearLayout(this)
            row.orientation = LinearLayout.HORIZONTAL
            row.gravity = Gravity.CENTER_VERTICAL

            val number = label(if (on) visible.toString() else "–", 16f, if (on) pal.accent else pal.sub, true)
            number.gravity = Gravity.CENTER
            row.addView(number, lp(dp(24), wrap))

            val name = label(Config.modeName(mode), 15f, if (on) pal.text else pal.sub)
            row.addView(name, lp(0, wrap, 1f, start = 6))

            row.addView(chip(if (on) "Visible" else "Oculto", on) { toggleButton(mode, !on) }, lp(dp(86), wrap, start = 8))
            row.addView(chip("▲", false, i > 0) { moveButton(i, -1) }, lp(dp(48), wrap, start = 6))
            row.addView(chip("▼", false, i < list.size - 1) { moveButton(i, 1) }, lp(dp(48), wrap, start = 6))
            c.addView(row, lp(match, wrap, top = 8))
        }
        return c
    }

    private fun howToCard(): View {
        val c = card("Añadir el widget")
        c.addView(
            label(
                "Mantén pulsada la pantalla de inicio, entra en Widgets y busca Buds3 Pro.\n\n" +
                    "• Completo (4×2): baterías, estado y modos\n" +
                    "• Compacto (2×2): baterías y botones\n" +
                    "• Barra (4×1): todo en una fila\n" +
                    "• Modos (2×1): solo los botones\n\n" +
                    "Tocando la cabecera del widget se vuelve a leer la batería.",
                14f, pal.sub
            ),
            lp(match, wrap, top = 8)
        )
        return c
    }

    private fun diagnosticCard(): View {
        val c = card("Diagnóstico", "Si algo falla, copia esto y envíamelo.")
        c.addView(chip("Copiar diagnóstico", false) { copyLog() }, lp(match, wrap, top = 12))
        c.addView(chip(if (showLog) "Ocultar registro" else "Ver registro", false) {
            showLog = !showLog
            render()
        }, lp(match, wrap, top = 8))
        if (showLog) {
            val log = Store.prefs(this).getString("log", "") ?: ""
            val t = label(if (log.isEmpty()) "Sin registro todavía." else log, 11f, pal.sub)
            t.typeface = Typeface.MONOSPACE
            t.setTextIsSelectable(true)
            c.addView(t, lp(match, wrap, top = 10))
        }
        return c
    }

    // ------------------------------------------------------------------ acciones

    private fun toggleButton(mode: Int, on: Boolean) {
        val next = Config.buttons(this).map { if (it.first == mode) mode to on else it }
        if (next.none { it.second }) {
            Toast.makeText(this, "Tiene que quedar al menos un botón", Toast.LENGTH_SHORT).show()
            return
        }
        Config.setButtons(this, next)
        Render.redrawAll(applicationContext)
        render()
    }

    private fun moveButton(index: Int, delta: Int) {
        val list = Config.buttons(this).toMutableList()
        val to = index + delta
        if (to !in list.indices) return
        val item = list.removeAt(index)
        list.add(to, item)
        Config.setButtons(this, list)
        Render.redrawAll(applicationContext)
        render()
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
    private fun deviceLabel(): String {
        val addr = Store.prefs(this).getString("addr", null) ?: return "Automático"
        val name = if (hasPermission()) {
            (getSystemService(Context.BLUETOOTH_SERVICE) as BluetoothManager).adapter
                ?.bondedDevices?.firstOrNull { it.address == addr }?.name
        } else {
            null
        }
        return name ?: addr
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
            devices.map { (it.name ?: "?") + "\n" + it.address }).toTypedArray()
        AlertDialog.Builder(this)
            .setTitle("Elige tus Buds3 Pro")
            .setItems(names) { _, i ->
                val e = Store.prefs(this).edit()
                if (i == 0) e.remove("addr") else e.putString("addr", devices[i - 1].address)
                e.remove("good")
                e.apply()
                render()
            }
            .show()
    }

    private fun test(mode: Int?) {
        if (!hasPermission()) {
            askPermission()
            return
        }
        if (busy) return
        busy = true
        render()
        val app = applicationContext
        Thread {
            val err = BudsClient.run(app, mode)
            Render.redrawAll(app)
            runOnUiThread {
                if (isDestroyed) return@runOnUiThread
                busy = false
                render()
                if (err.isNotEmpty()) Toast.makeText(this, err, Toast.LENGTH_LONG).show()
            }
        }.start()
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
        render()
    }
}
