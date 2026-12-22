package com.rustyfiles.android

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** How the app looks and behaves, as chosen in Settings (the desktop app's Appearance and Behaviour pages). */
object Look {
    private lateinit var sp: SharedPreferences

    var themeId by mutableStateOf("ember"); private set
    /** 0 follow the phone, 1 dark, 2 light */
    var mode by mutableIntStateOf(0); private set
    /** null: the theme's own accent */
    var accent by mutableStateOf<Int?>(null); private set
    /** pure black in dark mode (saves battery on OLED screens) */
    var black by mutableStateOf(false); private set
    /** 0 (smallest) to 4, as the desktop app's row and tile sizes */
    var rowSize by mutableIntStateOf(2); private set
    var gridSize by mutableIntStateOf(2); private set
    /** 0 Home, 1 internal storage, 2 where it was left (tabs included) */
    var startIn by mutableIntStateOf(2); private set
    /** pictures, videos and music in the built-in viewer (off: in another app) */
    var viewerForMedia by mutableStateOf(true); private set
    var confirmDelete by mutableStateOf(true); private set
    /** the file picker's first page: 0 by what the app asked for, 1 recent, 2 folders */
    var pickerStart by mutableIntStateOf(0); private set
    /** look for a newer release on GitHub each time the app opens (at most once a day) */
    var autoUpdateCheck by mutableStateOf(true); private set
    /** a version the person chose "Skip this version" for; no further nagging until a newer one appears */
    var skippedVersion by mutableStateOf<String?>(null); private set
    private var lastUpdateCheckMs = 0L

    fun init(ctx: Context) {
        sp = LookStore.prefs(ctx)
        themeId = sp.getString("look_theme", "ember") ?: "ember"
        mode = sp.getInt("look_mode", 0)
        accent = if (sp.contains("look_accent")) sp.getInt("look_accent", 0) else null
        black = sp.getBoolean("look_black", false)
        rowSize = sp.getInt("look_row", 2).coerceIn(0, 4)
        gridSize = sp.getInt("look_grid", 2).coerceIn(0, 4)
        startIn = sp.getInt("look_start", 2).coerceIn(0, 2)
        viewerForMedia = sp.getBoolean("look_viewer", true)
        confirmDelete = sp.getBoolean("look_confirm", true)
        pickerStart = sp.getInt("look_picker", 0).coerceIn(0, 2)
        autoUpdateCheck = sp.getBoolean("update_auto", true)
        skippedVersion = sp.getString("update_skip", null)
        lastUpdateCheckMs = sp.getLong("update_last_check", 0L)
    }

    private fun edit(block: SharedPreferences.Editor.() -> Unit) = sp.edit().apply(block).apply()

    fun setTheme(id: String) { themeId = id; edit { putString("look_theme", id) } }
    @JvmName("applyMode") fun setMode(m: Int) { mode = m; edit { putInt("look_mode", m) } }
    @JvmName("applyAccent") fun setAccent(a: Int?) { accent = a; edit { if (a == null) remove("look_accent") else putInt("look_accent", a) } }
    @JvmName("applyBlack") fun setBlack(b: Boolean) { black = b; edit { putBoolean("look_black", b) } }
    @JvmName("applyRowSize") fun setRowSize(v: Int) { rowSize = v; edit { putInt("look_row", v) } }
    @JvmName("applyGridSize") fun setGridSize(v: Int) { gridSize = v; edit { putInt("look_grid", v) } }
    @JvmName("applyStartIn") fun setStartIn(v: Int) { startIn = v; edit { putInt("look_start", v) } }
    @JvmName("applyViewerForMedia") fun setViewerForMedia(b: Boolean) { viewerForMedia = b; edit { putBoolean("look_viewer", b) } }
    @JvmName("applyConfirmDelete") fun setConfirmDelete(b: Boolean) { confirmDelete = b; edit { putBoolean("look_confirm", b) } }
    @JvmName("applyPickerStart") fun setPickerStart(v: Int) { pickerStart = v; edit { putInt("look_picker", v) } }
    @JvmName("applyAutoUpdateCheck") fun setAutoUpdateCheck(b: Boolean) { autoUpdateCheck = b; edit { putBoolean("update_auto", b) } }
    @JvmName("applySkippedVersion") fun setSkippedVersion(v: String?) { skippedVersion = v; edit { if (v == null) remove("update_skip") else putString("update_skip", v) } }

    /** True when the last look for an update was a day ago or more (a little under, so a daily open never just misses). */
    fun dueForUpdateCheck(): Boolean = System.currentTimeMillis() - lastUpdateCheckMs > 20L * 60 * 60 * 1000
    fun markUpdateChecked() { lastUpdateCheckMs = System.currentTimeMillis(); edit { putLong("update_last_check", lastUpdateCheckMs) } }

    /** Where the tabs were when the app was left, so a phone that closed it in the background can reopen them. */
    fun saveTabs(dirs: List<String>, current: Int) = edit { putString("tabs", dirs.joinToString("\n")); putInt("tab_current", current) }
    fun savedTabs(): List<String> = sp.getString("tabs", "")!!.split('\n').filter { it.isNotEmpty() }
    fun savedCurrent(): Int = sp.getInt("tab_current", 0)

    // ---- sizes the lists use (the same five steps as the desktop app)
    val rowIcon: Dp get() = listOf(36, 41, 46, 52, 58)[rowSize].dp
    val rowPadV: Dp get() = listOf(3, 6, 8, 11, 14)[rowSize].dp
    val gridMin: Dp get() = listOf(84, 94, 104, 124, 148)[gridSize].dp
    val gridThumb: Dp get() = listOf(54, 64, 76, 92, 112)[gridSize].dp

    val rowSizeNames = listOf("Compact", "Snug", "Default", "Roomy", "Large")

    /** The colours for the Compose screens. */
    fun colors(systemDark: Boolean): RfColors {
        val dark = when (mode) { 1 -> true; 2 -> false; else -> systemDark }
        val p = Themes.resolve(themeId, dark, accent, black)
        return RfColors(
            dark = dark,
            window = Color(p.window), content = Color(p.content), card = Color(p.card), tile = Color(p.tile), tileHover = Color(p.tileHover),
            border = Color(p.border), divider = Color(p.divider), text = Color(p.text), text2 = Color(p.text2), text3 = Color(p.text3),
            accent = Color(p.accent), accentText = Color(p.accentText), selection = Color(p.selection), danger = Color(p.danger),
        )
    }
}
