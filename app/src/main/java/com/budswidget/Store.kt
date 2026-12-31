package com.budswidget

import android.content.Context
import android.content.SharedPreferences

object Store {
    fun prefs(ctx: Context): SharedPreferences =
        ctx.getSharedPreferences("buds", Context.MODE_PRIVATE)

    fun setMsg(ctx: Context, msg: String) {
        prefs(ctx).edit().putString("msg", msg).apply()
    }
}
