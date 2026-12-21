package com.rustyfiles.android

import android.content.Context
import android.content.SharedPreferences

/** The appearance settings as the file picker reads them: plain values, no Compose. Same file as [Prefs]. */
object LookStore {
    const val FILE = "rustyfiles"

    fun prefs(ctx: Context): SharedPreferences = ctx.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    /** The colours to use now, and whether they are the dark ones. */
    fun palette(ctx: Context, systemDark: Boolean): Pair<Pal, Boolean> {
        val sp = prefs(ctx)
        val dark = when (sp.getInt("look_mode", 0)) { 1 -> true; 2 -> false; else -> systemDark }
        val accent = if (sp.contains("look_accent")) sp.getInt("look_accent", 0) else null
        return Themes.resolve(sp.getString("look_theme", "ember"), dark, accent, sp.getBoolean("look_black", false)) to dark
    }
}
