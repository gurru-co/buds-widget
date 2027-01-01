package com.budswidget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Los cuatro tamaños de widget: cada uno con su layout y su receptor. */
enum class Size(val layout: Int, val provider: Class<out AppWidgetProvider>) {
    FULL(R.layout.widget, BudsWidget::class.java),
    SMALL(R.layout.widget_compact, BudsWidgetSmall::class.java),
    STRIP(R.layout.widget_strip, BudsWidgetStrip::class.java),
    MINI(R.layout.widget_mini, BudsWidgetMini::class.java),
}

/** Pinta todos los widgets colocados a partir de la caché (no toca el Bluetooth). */
object Render {
    private val WHITE = 0xFFFFFFFF.toInt()
    private val DARK = 0xFF101114.toInt()
    private val SOFT = 0xFFB4B7C4.toInt()
    private val WARN = 0xFFFFB84D.toInt()
    private val C_ANC = 0xFF8FA8FF.toInt()
    private val C_AMB = 0xFF5BE0B5.toInt()
    private val C_OFF = 0xFFD5D8E2.toInt()

    fun redrawAll(ctx: Context) {
        val mgr = AppWidgetManager.getInstance(ctx)
        for (s in Size.values()) {
            val ids = mgr.getAppWidgetIds(ComponentName(ctx, s.provider))
            if (ids.isNotEmpty()) mgr.updateAppWidget(ids, build(ctx, s))
        }
    }

    private fun accent(mode: Int): Int = when (mode) {
        Protocol.MODE_ANC -> C_ANC
        Protocol.MODE_AMBIENT -> C_AMB
        Protocol.MODE_OFF -> C_OFF
        else -> SOFT
    }

    /** Nombres de los modos tal y como los llama Samsung en su app. */
    private fun modeLabel(mode: Int, size: Size): String = when (mode) {
        Protocol.MODE_ANC -> when (size) {
            Size.FULL -> "Cancelación activa de ruido"
            Size.SMALL -> "Cancelación activa"
            else -> "Cancelación"
        }
        Protocol.MODE_AMBIENT -> "Sonido ambiente"
        Protocol.MODE_OFF -> "Desactivado"
        else -> "Toca para leer"
    }

    private fun budState(n: Int): String = when (n) {
        1 -> "Puesto"
        2 -> "Fuera"
        3, 4 -> "En estuche"
        else -> ""
    }

    private fun caseState(pl: Int): String {
        if (pl < 0) return ""
        val inside = (if ((pl shr 4) in 3..4) 1 else 0) + (if ((pl and 0x0F) in 3..4) 1 else 0)
        return when (inside) {
            2 -> "2 dentro"
            1 -> "1 dentro"
            else -> "Vacío"
        }
    }

    private fun gauge(v: RemoteViews, ringId: Int, pctId: Int, value: Int, min: Int) {
        val ok = value in min..100
        v.setImageViewBitmap(ringId, Gfx.ring(if (ok) value else -1))
        v.setTextViewText(pctId, if (ok) "$value%" else "--")
    }

    private fun pi(ctx: Context, size: Size, action: String): PendingIntent {
        val i = Intent(ctx, size.provider).setAction(action)
        return PendingIntent.getBroadcast(
            ctx, action.hashCode(), i,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    private fun modeButton(
        v: RemoteViews, pills: Boolean, btn: Int, ico: Int, txt: Int,
        on: Boolean, pillOn: Int, circleOn: Int
    ) {
        val bg = when {
            pills -> if (on) pillOn else R.drawable.pill_off
            else -> if (on) circleOn else R.drawable.circle_off
        }
        v.setInt(btn, "setBackgroundResource", bg)
        v.setInt(ico, "setColorFilter", if (on) DARK else WHITE)
        if (pills) v.setTextColor(txt, if (on) DARK else WHITE)
    }

    fun build(ctx: Context, size: Size): RemoteViews {
        val p = Store.prefs(ctx)
        val v = RemoteViews(ctx.packageName, size.layout)

        val l = p.getInt("l", -1)
        val r = p.getInt("r", -1)
        val c = p.getInt("c", -1)
        val mode = p.getInt("mode", -1)
        val pl = p.getInt("pl", -1)
        val msg = p.getString("msg", "") ?: ""
        val ts = p.getLong("ts", 0L)

        // Subtítulo: mensaje si lo hay (error o "Cambiando…"), si no el modo activo.
        val sub: String
        val subColor: Int
        if (msg.isNotEmpty()) {
            sub = msg
            subColor = if (msg.endsWith("…")) SOFT else WARN
        } else {
            sub = modeLabel(mode, size)
            subColor = accent(mode)
        }
        v.setTextViewText(R.id.mode_text, sub)
        v.setTextColor(R.id.mode_text, subColor)

        if (size != Size.MINI) {
            gauge(v, R.id.ring_l, R.id.pct_l, l, 0)
            gauge(v, R.id.ring_r, R.id.pct_r, r, 0)
            gauge(v, R.id.ring_c, R.id.pct_c, c, 1)
        }

        if (size == Size.FULL) {
            v.setTextViewText(R.id.st_l, if (pl >= 0) budState(pl shr 4) else "")
            v.setTextViewText(R.id.st_r, if (pl >= 0) budState(pl and 0x0F) else "")
            v.setTextViewText(R.id.st_c, caseState(pl))
            v.setTextViewText(
                R.id.status,
                if (ts > 0L) SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(ts)) else ""
            )
        }

        val pills = size == Size.FULL
        modeButton(v, pills, R.id.m_anc, R.id.mi_anc, R.id.mt_anc, mode == Protocol.MODE_ANC, R.drawable.pill_anc, R.drawable.circle_anc)
        modeButton(v, pills, R.id.m_off, R.id.mi_off, R.id.mt_off, mode == Protocol.MODE_OFF, R.drawable.pill_none, R.drawable.circle_none)
        modeButton(v, pills, R.id.m_amb, R.id.mi_amb, R.id.mt_amb, mode == Protocol.MODE_AMBIENT, R.drawable.pill_amb, R.drawable.circle_amb)

        v.setOnClickPendingIntent(R.id.m_anc, pi(ctx, size, BudsWidgetBase.ACTION_ANC))
        v.setOnClickPendingIntent(R.id.m_off, pi(ctx, size, BudsWidgetBase.ACTION_OFF))
        v.setOnClickPendingIntent(R.id.m_amb, pi(ctx, size, BudsWidgetBase.ACTION_AMB))

        // Tocar la cabecera (o el texto de estado en el 2×1) vuelve a leer.
        val refresh = pi(ctx, size, BudsWidgetBase.ACTION_REFRESH)
        if (size == Size.MINI) {
            v.setOnClickPendingIntent(R.id.mode_text, refresh)
        } else {
            v.setOnClickPendingIntent(R.id.header, refresh)
        }
        if (size == Size.FULL) v.setOnClickPendingIntent(R.id.btn_refresh, refresh)
        return v
    }
}
