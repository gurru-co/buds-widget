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
    /** Un color con su versión para tema claro (día) y oscuro (noche). */
    private class Ink(val day: Int, val night: Int)

    private fun ink(day: Long, night: Long) = Ink(day.toInt(), night.toInt())

    private val TEXT = ink(0xFF14161C, 0xFFFFFFFF)
    private val LABEL = ink(0xFF2B2F3A, 0xFFE6E8F0)
    private val MUTED = ink(0xFF5E6475, 0xFF9A9FB0)
    private val SOFT = ink(0xFF5E6475, 0xFFB4B7C4)
    private val WARN = ink(0xFFB26A00, 0xFFFFB84D)
    private val A_ANC = ink(0xFF3556D6, 0xFF8FA8FF)
    private val A_AMB = ink(0xFF0E8F68, 0xFF5BE0B5)
    private val A_OFF = ink(0xFF4A5063, 0xFFD5D8E2)
    private val INK_ON = ink(0xFF101114, 0xFF101114)
    private val INK_ON_OFF = ink(0xFFFFFFFF, 0xFF101114)

    /**
     * Con el tema del sistema se pasan los dos colores y el lanzador elige según el modo actual
     * (y lo reevalúa solo cuando el móvil cambia de claro a oscuro). Forzado: el mismo en ambos.
     */
    private fun RemoteViews.tint(id: Int, method: String, theme: Int, c: Ink) {
        val day = if (theme == Theme.DARK) c.night else c.day
        val night = if (theme == Theme.LIGHT) c.day else c.night
        setColorInt(id, method, day, night)
    }

    private fun pickBg(theme: Int, auto: Int, light: Int, dark: Int): Int = when (theme) {
        Theme.LIGHT -> light
        Theme.DARK -> dark
        else -> auto
    }

    fun redrawAll(ctx: Context) {
        val mgr = AppWidgetManager.getInstance(ctx)
        for (s in Size.values()) {
            val ids = mgr.getAppWidgetIds(ComponentName(ctx, s.provider))
            if (ids.isNotEmpty()) mgr.updateAppWidget(ids, build(ctx, s))
        }
    }

    private fun accent(mode: Int): Ink = when (mode) {
        Protocol.MODE_ANC -> A_ANC
        Protocol.MODE_AMBIENT -> A_AMB
        Protocol.MODE_OFF -> A_OFF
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

    /** bgOn/inkOn = cómo se ve el botón cuando es el modo activo; si no, el fondo "apagado" del tema. */
    private fun modeButton(
        v: RemoteViews, theme: Int, pills: Boolean, btn: Int, ico: Int, txt: Int,
        on: Boolean, bgOn: Int, inkOn: Ink
    ) {
        val bgOff = if (pills) {
            pickBg(theme, R.drawable.pill_off, R.drawable.pill_off_light, R.drawable.pill_off_dark)
        } else {
            pickBg(theme, R.drawable.circle_off, R.drawable.circle_off_light, R.drawable.circle_off_dark)
        }
        val ink = if (on) inkOn else TEXT
        v.setInt(btn, "setBackgroundResource", if (on) bgOn else bgOff)
        v.tint(ico, "setColorFilter", theme, ink)
        if (pills) v.tint(txt, "setTextColor", theme, ink)
    }

    fun build(ctx: Context, size: Size): RemoteViews {
        val p = Store.prefs(ctx)
        val v = RemoteViews(ctx.packageName, size.layout)
        val theme = Store.theme(ctx)

        val l = p.getInt("l", -1)
        val r = p.getInt("r", -1)
        val c = p.getInt("c", -1)
        val mode = p.getInt("mode", -1)
        val pl = p.getInt("pl", -1)
        val msg = p.getString("msg", "") ?: ""
        val ts = p.getLong("ts", 0L)

        // Fondo del widget según el tema elegido.
        v.setInt(
            R.id.root, "setBackgroundResource",
            pickBg(theme, R.drawable.widget_bg, R.drawable.widget_bg_light, R.drawable.widget_bg_dark)
        )

        // Subtítulo: mensaje si lo hay (error o "Cambiando…"), si no el modo activo.
        if (msg.isNotEmpty()) {
            v.setTextViewText(R.id.mode_text, msg)
            v.tint(R.id.mode_text, "setTextColor", theme, if (msg.endsWith("…")) SOFT else WARN)
        } else {
            v.setTextViewText(R.id.mode_text, modeLabel(mode, size))
            v.tint(R.id.mode_text, "setTextColor", theme, accent(mode))
        }
        v.tint(R.id.title, "setTextColor", theme, TEXT)

        if (size != Size.MINI) {
            gauge(v, R.id.ring_l, R.id.pct_l, l, 0)
            gauge(v, R.id.ring_r, R.id.pct_r, r, 0)
            gauge(v, R.id.ring_c, R.id.pct_c, c, 1)
            for (id in intArrayOf(R.id.pct_l, R.id.pct_r, R.id.pct_c)) v.tint(id, "setTextColor", theme, TEXT)
            val lbl = if (size == Size.FULL) LABEL else MUTED
            for (id in intArrayOf(R.id.lbl_l, R.id.lbl_r, R.id.lbl_c)) v.tint(id, "setTextColor", theme, lbl)
        }

        if (size == Size.FULL) {
            v.setTextViewText(R.id.st_l, if (pl >= 0) budState(pl shr 4) else "")
            v.setTextViewText(R.id.st_r, if (pl >= 0) budState(pl and 0x0F) else "")
            v.setTextViewText(R.id.st_c, caseState(pl))
            v.setTextViewText(
                R.id.status,
                if (ts > 0L) SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(ts)) else ""
            )
            for (id in intArrayOf(R.id.st_l, R.id.st_r, R.id.st_c)) v.tint(id, "setTextColor", theme, MUTED)
            for (id in intArrayOf(R.id.ic_l, R.id.ic_r, R.id.ic_c)) v.tint(id, "setColorFilter", theme, TEXT)
            v.tint(R.id.status, "setTextColor", theme, SOFT)
            v.tint(R.id.btn_refresh, "setColorFilter", theme, SOFT)
        }

        val pills = size == Size.FULL
        val offOn = if (pills) {
            pickBg(theme, R.drawable.pill_none, R.drawable.pill_none_light, R.drawable.pill_none_dark)
        } else {
            pickBg(theme, R.drawable.circle_none, R.drawable.circle_none_light, R.drawable.circle_none_dark)
        }
        modeButton(
            v, theme, pills, R.id.m_anc, R.id.mi_anc, R.id.mt_anc, mode == Protocol.MODE_ANC,
            if (pills) R.drawable.pill_anc else R.drawable.circle_anc, INK_ON
        )
        modeButton(
            v, theme, pills, R.id.m_off, R.id.mi_off, R.id.mt_off, mode == Protocol.MODE_OFF,
            offOn, INK_ON_OFF
        )
        modeButton(
            v, theme, pills, R.id.m_amb, R.id.mi_amb, R.id.mt_amb, mode == Protocol.MODE_AMBIENT,
            if (pills) R.drawable.pill_amb else R.drawable.circle_amb, INK_ON
        )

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
