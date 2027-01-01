package com.budswidget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.util.TypedValue
import android.view.View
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
    private val A_ADA = ink(0xFF7B3FD1, 0xFFC59BFF)
    private val INK_ON = ink(0xFF101114, 0xFF101114)
    private val INK_ON_OFF = ink(0xFFFFFFFF, 0xFF101114)

    private class ModeUi(val mode: Int, val action: String, val icon: Int, val label: String, val desc: String)

    private val MODES = listOf(
        ModeUi(Protocol.MODE_ANC, BudsWidgetBase.ACTION_ANC, R.drawable.ic_mode_anc, "Cancelación", "Cancelación activa de ruido"),
        ModeUi(Protocol.MODE_OFF, BudsWidgetBase.ACTION_OFF, R.drawable.ic_mode_off, "Desactivado", "Desactivado"),
        ModeUi(Protocol.MODE_AMBIENT, BudsWidgetBase.ACTION_AMB, R.drawable.ic_mode_amb, "Ambiente", "Sonido ambiente"),
        ModeUi(Protocol.MODE_ADAPTIVE, BudsWidgetBase.ACTION_ADA, R.drawable.ic_mode_ada, "Adaptativo", "Control de ruido adaptativo"),
    )

    private class GaugeIds(
        val key: String, val cell: Int, val ring: Int, val pct: Int, val lbl: Int, val st: Int, val ic: Int
    )

    private val GAUGES = listOf(
        GaugeIds("l", R.id.g_l, R.id.ring_l, R.id.pct_l, R.id.lbl_l, R.id.st_l, R.id.ic_l),
        GaugeIds("r", R.id.g_r, R.id.ring_r, R.id.pct_r, R.id.lbl_r, R.id.st_r, R.id.ic_r),
        GaugeIds("c", R.id.g_c, R.id.ring_c, R.id.pct_c, R.id.lbl_c, R.id.st_c, R.id.ic_c),
    )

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
        Protocol.MODE_ADAPTIVE -> A_ADA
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
        Protocol.MODE_ADAPTIVE -> if (size == Size.FULL) "Control de ruido adaptativo" else "Adaptativo"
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

    /** Diámetro y separación de los botones redondos según el tamaño y cuántos hay. */
    private fun circleDiameter(size: Size, n: Int): Int = when (size) {
        Size.MINI -> if (n >= 4) 32 else 40
        else -> if (n >= 4) 30 else 34
    }

    private fun circleGap(size: Size, n: Int): Int = when (size) {
        Size.MINI -> if (n >= 4) 5 else 10
        Size.STRIP -> if (n >= 4) 4 else 6
        else -> if (n >= 4) 3 else 8
    }

    /** Un botón de modo (píldora en el 4×2, círculo en el resto); se añade a btn_box en el orden elegido. */
    private fun buttonView(
        ctx: Context, size: Size, theme: Int, m: ModeUi, index: Int, n: Int, active: Boolean
    ): RemoteViews {
        val pills = size == Size.FULL
        val c = RemoteViews(ctx.packageName, if (pills) R.layout.btn_pill else R.layout.btn_circle)
        val bgOff = if (pills) {
            pickBg(theme, R.drawable.pill_off, R.drawable.pill_off_light, R.drawable.pill_off_dark)
        } else {
            pickBg(theme, R.drawable.circle_off, R.drawable.circle_off_light, R.drawable.circle_off_dark)
        }
        val bgOn = when (m.mode) {
            Protocol.MODE_ANC -> if (pills) R.drawable.pill_anc else R.drawable.circle_anc
            Protocol.MODE_AMBIENT -> if (pills) R.drawable.pill_amb else R.drawable.circle_amb
            Protocol.MODE_ADAPTIVE -> if (pills) R.drawable.pill_ada else R.drawable.circle_ada
            else -> if (pills) {
                pickBg(theme, R.drawable.pill_none, R.drawable.pill_none_light, R.drawable.pill_none_dark)
            } else {
                pickBg(theme, R.drawable.circle_none, R.drawable.circle_none_light, R.drawable.circle_none_dark)
            }
        }
        val ink = when {
            !active -> TEXT
            m.mode == Protocol.MODE_OFF -> INK_ON_OFF
            else -> INK_ON
        }
        c.setInt(R.id.m_btn, "setBackgroundResource", if (active) bgOn else bgOff)
        c.setImageViewResource(R.id.mi_btn, m.icon)
        c.tint(R.id.mi_btn, "setColorFilter", theme, ink)
        c.setContentDescription(R.id.m_btn, m.desc)
        c.setOnClickPendingIntent(R.id.m_btn, pi(ctx, size, m.action))

        val dip = TypedValue.COMPLEX_UNIT_DIP
        if (pills) {
            c.setTextViewText(R.id.mt_btn, m.label)
            c.tint(R.id.mt_btn, "setTextColor", theme, ink)
            if (n >= 4) {
                // Con cuatro píldoras, texto e icono algo más pequeños para que quepan.
                c.setTextViewTextSize(R.id.mt_btn, TypedValue.COMPLEX_UNIT_SP, 9.5f)
                c.setViewLayoutWidth(R.id.mi_btn, 14f, dip)
                c.setViewLayoutHeight(R.id.mi_btn, 14f, dip)
                c.setViewLayoutMargin(R.id.mt_btn, RemoteViews.MARGIN_START, 3f, dip)
            }
            if (index > 0) c.setViewLayoutMargin(R.id.m_btn, RemoteViews.MARGIN_START, 6f, dip)
        } else {
            val d = circleDiameter(size, n).toFloat()
            c.setViewLayoutWidth(R.id.m_btn, d, dip)
            c.setViewLayoutHeight(R.id.m_btn, d, dip)
            c.setViewLayoutWidth(R.id.mi_btn, d * 0.58f, dip)
            c.setViewLayoutHeight(R.id.mi_btn, d * 0.58f, dip)
            if (index > 0) c.setViewLayoutMargin(R.id.m_btn, RemoteViews.MARGIN_START, circleGap(size, n).toFloat(), dip)
        }
        return c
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

        // Porcentajes de batería: solo los que se han elegido en la app.
        if (size != Size.MINI) {
            val shown = Config.gauges(ctx)
            val lbl = if (size == Size.FULL) LABEL else MUTED
            for (g in GAUGES) {
                val show = g.key in shown
                v.setViewVisibility(g.cell, if (show) View.VISIBLE else View.GONE)
                if (!show) continue
                when (g.key) {
                    "l" -> gauge(v, g.ring, g.pct, l, 0)
                    "r" -> gauge(v, g.ring, g.pct, r, 0)
                    else -> gauge(v, g.ring, g.pct, c, 1)
                }
                v.tint(g.pct, "setTextColor", theme, TEXT)
                v.tint(g.lbl, "setTextColor", theme, lbl)
                if (size == Size.FULL) {
                    val state = when {
                        pl < 0 -> ""
                        g.key == "l" -> budState(pl shr 4)
                        g.key == "r" -> budState(pl and 0x0F)
                        else -> caseState(pl)
                    }
                    v.setTextViewText(g.st, state)
                    v.tint(g.st, "setTextColor", theme, MUTED)
                    v.tint(g.ic, "setColorFilter", theme, TEXT)
                }
            }
        }

        if (size == Size.FULL) {
            v.setTextViewText(
                R.id.status,
                if (ts > 0L) SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(ts)) else ""
            )
            v.tint(R.id.status, "setTextColor", theme, SOFT)
            v.tint(R.id.btn_refresh, "setColorFilter", theme, SOFT)
        }

        // Botones de modo: los elegidos, en el orden elegido.
        val shownModes = Config.buttons(ctx).filter { it.second }.map { it.first }
        v.removeAllViews(R.id.btn_box)
        shownModes.forEachIndexed { i, m ->
            val ui = MODES.first { it.mode == m }
            v.addView(R.id.btn_box, buttonView(ctx, size, theme, ui, i, shownModes.size, m == mode))
        }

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
