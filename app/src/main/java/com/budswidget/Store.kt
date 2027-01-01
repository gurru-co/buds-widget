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
