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

class BudsWidget : AppWidgetProvider() {

    override fun onUpdate(context: Context, manager: AppWidgetManager, appWidgetIds: IntArray) {
        redraw(context)
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)

        val action = intent.action
        val mode: Int? = when (action) {
            ACTION_ANC -> Protocol.MODE_ANC
            ACTION_OFF -> Protocol.MODE_OFF
            ACTION_AMB -> Protocol.MODE_AMBIENT
            else -> null
        }
        val read = action == ACTION_REFRESH || action == AppWidgetManager.ACTION_APPWIDGET_UPDATE
        if (mode == null && !read) return

        val app = context.applicationContext
        val pending = goAsync()
        Store.setMsg(app, if (mode != null) "Cambiando…" else "Leyendo…")
        redraw(app)
        Thread {
            try {
                BudsClient.run(app, mode)
            } catch (e: Throwable) {
                Store.setMsg(app, "Error inesperado")
            } finally {
                redraw(app)
                pending.finish()
            }
        }.start()
    }

    companion object {
        const val ACTION_ANC = "com.budswidget.ANC"
        const val ACTION_OFF = "com.budswidget.OFF"
        const val ACTION_AMB = "com.budswidget.AMB"
        const val ACTION_REFRESH = "com.budswidget.REFRESH"

        fun redraw(ctx: Context) {
            val mgr = AppWidgetManager.getInstance(ctx)
            val ids = mgr.getAppWidgetIds(ComponentName(ctx, BudsWidget::class.java))
            if (ids.isEmpty()) return
            mgr.updateAppWidget(ids, build(ctx))
        }

        private fun pct(v: Int, min: Int): String = if (v in min..100) "$v%" else "--"

        private fun style(v: RemoteViews, id: Int, active: Boolean) {
            v.setInt(id, "setBackgroundResource", if (active) R.drawable.btn_on else R.drawable.btn_off)
            v.setTextColor(id, if (active) 0xFF101114.toInt() else 0xFFFFFFFF.toInt())
        }

        private fun pi(ctx: Context, action: String): PendingIntent {
            val i = Intent(ctx, BudsWidget::class.java).setAction(action)
            return PendingIntent.getBroadcast(
                ctx, action.hashCode(), i,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
        }

        private fun build(ctx: Context): RemoteViews {
            val p = Store.prefs(ctx)
            val v = RemoteViews(ctx.packageName, R.layout.widget)

            v.setTextViewText(R.id.bat_l, pct(p.getInt("l", -1), 0))
            v.setTextViewText(R.id.bat_r, pct(p.getInt("r", -1), 0))
            v.setTextViewText(R.id.bat_c, pct(p.getInt("c", -1), 1))

            val mode = p.getInt("mode", -1)
            style(v, R.id.btn_anc, mode == Protocol.MODE_ANC)
            style(v, R.id.btn_off, mode == Protocol.MODE_OFF)
            style(v, R.id.btn_amb, mode == Protocol.MODE_AMBIENT)

            val msg = p.getString("msg", "") ?: ""
            val ts = p.getLong("ts", 0L)
            val status = when {
                msg.isNotEmpty() -> msg
                ts > 0L -> SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(ts)) + " ↻"
                else -> "Toca para leer"
            }
            v.setTextViewText(R.id.status, status)

            v.setOnClickPendingIntent(R.id.btn_anc, pi(ctx, ACTION_ANC))
            v.setOnClickPendingIntent(R.id.btn_off, pi(ctx, ACTION_OFF))
            v.setOnClickPendingIntent(R.id.btn_amb, pi(ctx, ACTION_AMB))
            v.setOnClickPendingIntent(R.id.header, pi(ctx, ACTION_REFRESH))
            return v
        }
    }
}
