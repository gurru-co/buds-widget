package com.budswidget

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF

/** Dibujos para el widget (los RemoteViews no pueden pintar arcos, así que van como bitmap). */
object Gfx {
    private const val SIZE = 128

    /** Verde normal, ámbar bajo, rojo crítico, gris si no hay dato. Se leen bien en claro y en oscuro. */
    fun levelColor(pct: Int): Int = when {
        pct < 0 -> 0xFF8E93A6.toInt()
        pct <= 10 -> 0xFFEF4B5B.toInt()
        pct <= 25 -> 0xFFF0A020.toInt()
        else -> 0xFF2BBE7F.toInt()
    }

    /** Anillo de batería: pista gris tenue y arco de color con el porcentaje. pct < 0 = sin dato. */
    fun ring(pct: Int): Bitmap {
        val bmp = Bitmap.createBitmap(SIZE, SIZE, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        val stroke = SIZE * 0.12f
        val half = stroke / 2f
        val box = RectF(half, half, SIZE - half, SIZE - half)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = stroke
            strokeCap = Paint.Cap.ROUND
        }
        paint.color = 0x478A90A0
        canvas.drawArc(box, 0f, 360f, false, paint)
        if (pct in 1..100) {
            paint.color = levelColor(pct)
            canvas.drawArc(box, -90f, 360f * pct / 100f, false, paint)
        }
        return bmp
    }
}
