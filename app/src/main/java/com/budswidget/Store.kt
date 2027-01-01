package com.budswidget

import android.content.Context
import android.content.SharedPreferences

object Store {
    fun prefs(ctx: Context): SharedPreferences =
        ctx.getSharedPreferences("buds", Context.MODE_PRIVATE)

    fun setMsg(ctx: Context, msg: String) {
        prefs(ctx).edit().putString("msg", msg).apply()
    }

    /** Tema del widget: Theme.SYSTEM (por defecto), Theme.LIGHT o Theme.DARK. */
    fun theme(ctx: Context): Int = prefs(ctx).getInt("theme", Theme.SYSTEM)

    fun setTheme(ctx: Context, theme: Int) {
        prefs(ctx).edit().putInt("theme", theme).apply()
    }
}

object Theme {
    const val SYSTEM = 0
    const val LIGHT = 1
    const val DARK = 2

    fun label(theme: Int): String = when (theme) {
        LIGHT -> "Claro"
        DARK -> "Oscuro"
        else -> "Predeterminado del sistema"
    }
}

/** Ajustes de la app que valen para todos los widgets. */
object Config {
    private val ALL = intArrayOf(
        Protocol.MODE_ANC, Protocol.MODE_OFF, Protocol.MODE_AMBIENT, Protocol.MODE_ADAPTIVE
    )

    fun modeName(mode: Int): String = when (mode) {
        Protocol.MODE_ANC -> "Cancelación activa de ruido"
        Protocol.MODE_OFF -> "Desactivado"
        Protocol.MODE_AMBIENT -> "Sonido ambiente"
        Protocol.MODE_ADAPTIVE -> "Adaptativo"
        else -> "?"
    }

    /** Los cuatro modos en el orden elegido, cada uno con si se muestra como botón. */
    fun buttons(ctx: Context): List<Pair<Int, Boolean>> {
        val raw = Store.prefs(ctx).getString("buttons", "") ?: ""
        val out = ArrayList<Pair<Int, Boolean>>()
        for (part in raw.split(',')) {
            val f = part.split(':')
            val m = f[0].toIntOrNull() ?: continue
            if (m !in 0..3 || out.any { it.first == m }) continue
            out.add(m to (f.getOrNull(1) != "0"))
        }
        // Por defecto: los tres de siempre visibles y Adaptativo oculto.
        for (m in ALL) if (out.none { it.first == m }) out.add(m to (m != Protocol.MODE_ADAPTIVE))
        if (out.none { it.second }) return out.map { it.first to (it.first != Protocol.MODE_ADAPTIVE) }
        return out
    }

    fun setButtons(ctx: Context, list: List<Pair<Int, Boolean>>) {
        val raw = list.joinToString(",") { "${it.first}:${if (it.second) 1 else 0}" }
        Store.prefs(ctx).edit().putString("buttons", raw).apply()
    }

    /** Porcentajes de batería que se muestran: "l", "r" y/o "c". */
    fun gauges(ctx: Context): Set<String> {
        val raw = Store.prefs(ctx).getString("gauges", "lrc") ?: "lrc"
        return raw.map { it.toString() }.toSet()
    }

    fun setGauges(ctx: Context, on: Set<String>) {
        val raw = listOf("l", "r", "c").filter { it in on }.joinToString("")
        Store.prefs(ctx).edit().putString("gauges", raw).apply()
    }
}
