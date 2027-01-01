package com.budswidget

import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import android.content.Intent

/** Lógica común de los cuatro tamaños: pintar desde la caché y, si toca, hablar con los Buds. */
abstract class BudsWidgetBase : AppWidgetProvider() {

    override fun onUpdate(context: Context, manager: AppWidgetManager, appWidgetIds: IntArray) {
        Render.redrawAll(context)
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)

        val action = intent.action
        val mode: Int? = when (action) {
            ACTION_ANC -> Protocol.MODE_ANC
            ACTION_OFF -> Protocol.MODE_OFF
            ACTION_AMB -> Protocol.MODE_AMBIENT
            ACTION_ADA -> Protocol.MODE_ADAPTIVE
            else -> null
        }
        val periodic = action == AppWidgetManager.ACTION_APPWIDGET_UPDATE
        val read = action == ACTION_REFRESH || periodic
        if (mode == null && !read) return

        val app = context.applicationContext
        val prefs = Store.prefs(app)
        val now = System.currentTimeMillis()
        // Con varios tamaños colocados, Android avisa a cada receptor: solo leemos una vez.
        if (mode == null && periodic && now - prefs.getLong("tried", 0L) < 20_000L) return
        prefs.edit().putLong("tried", now).apply()

        val pending = goAsync()
        Store.setMsg(app, if (mode != null) "Cambiando…" else "Leyendo…")
        Render.redrawAll(app)
        Thread {
            try {
                BudsClient.run(app, mode)
            } catch (e: Throwable) {
                Store.setMsg(app, "Error inesperado")
            } finally {
                Render.redrawAll(app)
                pending.finish()
            }
        }.start()
    }

    companion object {
        const val ACTION_ANC = "com.budswidget.ANC"
        const val ACTION_OFF = "com.budswidget.OFF"
        const val ACTION_AMB = "com.budswidget.AMB"
        const val ACTION_ADA = "com.budswidget.ADA"
        const val ACTION_REFRESH = "com.budswidget.REFRESH"
    }
}

/** 4×2: anillos de batería, estado de cada pieza y los tres modos. */
class BudsWidget : BudsWidgetBase()

/** 2×2: anillos compactos y botones redondos. */
class BudsWidgetSmall : BudsWidgetBase()

/** 4×1: todo en una fila. */
class BudsWidgetStrip : BudsWidgetBase()

/** 2×1: solo los tres modos. */
class BudsWidgetMini : BudsWidgetBase()
