package com.rustyfiles.android

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.Settings
import java.io.File

enum class PlaceKind { INTERNAL, SD, FOLDER }

data class Place(val name: String, val path: String, val kind: PlaceKind)

/** Where the files are, and whether the app may read them. */
object Storage {
    fun hasAccess(ctx: Context): Boolean =
        if (Build.VERSION.SDK_INT >= 30) Environment.isExternalStorageManager()
        else ctx.checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED

    /** Android 11+: the "All files access" page for this app. */
    fun settingsIntent(ctx: Context): Intent =
        Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION, Uri.parse("package:${ctx.packageName}"))

    fun settingsFallbackIntent(): Intent = Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION)

    @Suppress("DEPRECATION")
    fun internalRoot(): String = Environment.getExternalStorageDirectory().absolutePath

    private fun removable(): List<File> =
        File("/storage").listFiles()
            ?.filter { it.isDirectory && it.name != "emulated" && it.name != "self" && it.canRead() }
            .orEmpty()

    /** The tops of the volumes: going up stops there. */
    fun roots(): Set<String> = (listOf(internalRoot(), "/") + removable().map { it.path }).toSet()

    fun isTop(dir: String): Boolean = dir in roots()

    @Suppress("DEPRECATION")
    fun places(): List<Place> {
        val out = mutableListOf(Place("Internal storage", internalRoot(), PlaceKind.INTERNAL))
        val known = listOf(
            "Downloads" to Environment.DIRECTORY_DOWNLOADS,
            "Pictures" to Environment.DIRECTORY_PICTURES,
            "Camera" to Environment.DIRECTORY_DCIM,
            "Music" to Environment.DIRECTORY_MUSIC,
            "Movies" to Environment.DIRECTORY_MOVIES,
            "Documents" to Environment.DIRECTORY_DOCUMENTS,
        )
        for ((label, dir) in known) {
            val f = Environment.getExternalStoragePublicDirectory(dir)
            if (f.isDirectory) out += Place(label, f.absolutePath, PlaceKind.FOLDER)
        }
        for (f in removable()) out += Place("SD card (${f.name})", f.path, PlaceKind.SD)
        return out
    }
}
