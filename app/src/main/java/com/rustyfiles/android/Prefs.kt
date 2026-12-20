package com.rustyfiles.android

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import uniffi.rf_android.SortColumn

/** The user's settings, kept in SharedPreferences and observable from Compose. */
object Prefs {
    private lateinit var sp: SharedPreferences

    var column by mutableStateOf(SortColumn.NAME); private set
    var ascending by mutableStateOf(true); private set
    var foldersFirst by mutableStateOf(true); private set
    var showHidden by mutableStateOf(false); private set
    var grid by mutableStateOf(false); private set
    /** Light mode for slow phones: no video thumbnails, smaller pictures, no animations. */
    var light by mutableStateOf(false); private set
    /** What the phone said about itself (a low-RAM device), the first time. */
    var detectedLow = false; private set
    var pinned by mutableStateOf<List<String>>(emptyList()); private set

    fun init(ctx: Context) {
        sp = ctx.getSharedPreferences("rustyfiles", Context.MODE_PRIVATE)
        column = runCatching { SortColumn.valueOf(sp.getString("column", "NAME")!!) }.getOrDefault(SortColumn.NAME)
        ascending = sp.getBoolean("ascending", true)
        foldersFirst = sp.getBoolean("foldersFirst", true)
        showHidden = sp.getBoolean("showHidden", false)
        grid = sp.getBoolean("grid", false)
        val am = ctx.getSystemService(android.app.ActivityManager::class.java)
        detectedLow = am.isLowRamDevice || am.memoryClass <= 128
        light = sp.getBoolean("light", detectedLow)
        pinned = sp.getString("pinned", "")!!.split('\n').filter { it.isNotEmpty() }
    }

    private fun save() {
        sp.edit()
            .putString("column", column.name)
            .putBoolean("ascending", ascending)
            .putBoolean("foldersFirst", foldersFirst)
            .putBoolean("showHidden", showHidden)
            .putBoolean("grid", grid)
            .putBoolean("light", light)
            .putString("pinned", pinned.joinToString("\n"))
            .apply()
    }

    /** Picking the column that is already used flips the direction. */
    fun sortBy(c: SortColumn) {
        if (c == column) ascending = !ascending else { column = c; ascending = true }
        save()
    }

    fun toggleFoldersFirst() { foldersFirst = !foldersFirst; save() }
    fun toggleHidden() { showHidden = !showHidden; save() }
    fun toggleGrid() { grid = !grid; save() }
    fun toggleLight() { light = !light; save() }

    fun togglePin(path: String) {
        pinned = if (path in pinned) pinned - path else pinned + path
        save()
    }
}
