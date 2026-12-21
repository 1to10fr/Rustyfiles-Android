package com.rustyfiles.android.picker

import android.content.ContentResolver
import android.content.Context
import android.os.Bundle
import android.os.Environment
import android.provider.MediaStore
import com.rustyfiles.android.Intents
import com.rustyfiles.android.Storage
import java.io.File

/** What the app that asked for a file can take: the types of its request ("image/*", "application/pdf", "*/*"). */
class Filter(types: List<String>) {
    private val t = types.map { it.trim().lowercase() }.filter { it.isNotEmpty() }
    val any: Boolean = t.isEmpty() || t.any { it == "*/*" || it == "*" }

    fun accepts(mime: String?): Boolean {
        if (any) return true
        val m = mime?.lowercase() ?: return false
        return t.any { f -> if (f.endsWith("/*")) m.startsWith(f.dropLast(1)) else f == m }
    }

    /** The one family asked for ("image", "video", "audio"), when it is just one. */
    val family: String? get() = if (any) null else t.map { it.substringBefore('/') }.distinct().singleOrNull()
}

const val K_FOLDER = 0
const val K_IMAGE = 1
const val K_VIDEO = 2
const val K_AUDIO = 3
const val K_DOC = 4
const val K_FILE = 5

class PItem(
    val path: String, val name: String, val size: Long, val modifiedSec: Long,
    val isDir: Boolean, val mime: String?, val enabled: Boolean, val label: String? = null,
) {
    val kind: Int = when {
        isDir -> K_FOLDER
        mime == null -> K_FILE
        mime.startsWith("image/") -> K_IMAGE
        mime.startsWith("video/") -> K_VIDEO
        mime.startsWith("audio/") -> K_AUDIO
        mime == "application/pdf" || mime.startsWith("text/") || mime.contains("word") || mime.contains("sheet") ||
            mime.contains("excel") || mime.contains("presentation") || mime.contains("powerpoint") || mime.contains("opendocument") -> K_DOC
        else -> K_FILE
    }
}

enum class Src(val label: String) {
    RECENT("Recent"), IMAGES("Images"), VIDEOS("Videos"), AUDIO("Audio"), DOCS("Documents"), DOWNLOADS("Downloads"), BROWSE("Folders"),
}

object PickerData {
    private fun mimeOf(name: String): String? = Intents.mime(name).takeIf { it != "*/*" }

    private val docMimes = listOf(
        "application/pdf", "application/msword", "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
        "application/vnd.ms-excel", "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
        "application/vnd.ms-powerpoint", "application/vnd.openxmlformats-officedocument.presentationml.presentation",
        "text/plain", "text/csv", "application/rtf", "application/epub+zip",
        "application/vnd.oasis.opendocument.text", "application/vnd.oasis.opendocument.spreadsheet", "application/vnd.oasis.opendocument.presentation",
    )

    @Suppress("DEPRECATION")
    private fun downloads(): String = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS).absolutePath

    /**
     * The newest files of a kind, straight from the phone's media index: no walk through the folders, so it is
     * ready at once however many files there are.
     */
    fun media(ctx: Context, src: Src, filter: Filter, limit: Int = 300): List<PItem> {
        val f = MediaStore.Files.FileColumns.DATA
        val sel = StringBuilder("${MediaStore.Files.FileColumns.SIZE} > 0 AND $f NOT LIKE ? AND $f NOT LIKE ? AND ${MediaStore.Files.FileColumns.MIME_TYPE} IS NOT NULL")
        val args = arrayListOf("%/Android/%", "%/.%")
        when (src) {
            Src.IMAGES -> sel.append(" AND ${MediaStore.Files.FileColumns.MEDIA_TYPE} = ${MediaStore.Files.FileColumns.MEDIA_TYPE_IMAGE}")
            Src.VIDEOS -> sel.append(" AND ${MediaStore.Files.FileColumns.MEDIA_TYPE} = ${MediaStore.Files.FileColumns.MEDIA_TYPE_VIDEO}")
            Src.AUDIO -> sel.append(" AND ${MediaStore.Files.FileColumns.MEDIA_TYPE} = ${MediaStore.Files.FileColumns.MEDIA_TYPE_AUDIO}")
            Src.DOCS -> {
                sel.append(" AND ${MediaStore.Files.FileColumns.MIME_TYPE} IN (${docMimes.joinToString(",") { "?" }})")
                args.addAll(docMimes)
            }
            Src.DOWNLOADS -> { sel.append(" AND $f LIKE ?"); args.add(downloads() + "/%") }
            else -> {}
        }
        // a request for one kind of file asks for more rows, since the rest are thrown away
        val rows = if (filter.any) limit else limit * 5
        val q = Bundle().apply {
            putString(ContentResolver.QUERY_ARG_SQL_SELECTION, sel.toString())
            putStringArray(ContentResolver.QUERY_ARG_SQL_SELECTION_ARGS, args.toTypedArray())
            putStringArray(ContentResolver.QUERY_ARG_SORT_COLUMNS, arrayOf(MediaStore.Files.FileColumns.DATE_MODIFIED))
            putInt(ContentResolver.QUERY_ARG_SORT_DIRECTION, ContentResolver.QUERY_SORT_DIRECTION_DESCENDING)
            putInt(ContentResolver.QUERY_ARG_LIMIT, rows)
        }
        val proj = arrayOf(
            f, MediaStore.Files.FileColumns.DISPLAY_NAME, MediaStore.Files.FileColumns.SIZE,
            MediaStore.Files.FileColumns.DATE_MODIFIED, MediaStore.Files.FileColumns.MIME_TYPE,
        )
        val out = ArrayList<PItem>()
        ctx.contentResolver.query(MediaStore.Files.getContentUri("external"), proj, q, null)?.use { c ->
            while (c.moveToNext() && out.size < limit) {
                val mime = c.getString(4)
                if (!filter.accepts(mime)) continue
                val path = c.getString(0) ?: continue
                out += PItem(path, c.getString(1) ?: File(path).name, c.getLong(2), c.getLong(3), false, mime, true)
            }
        }
        return out
    }

    /** A folder's content: folders first, then files by name; files the asking app cannot take are listed but not selectable. */
    fun browse(dir: File?, filter: Filter, showHidden: Boolean): List<PItem> {
        if (dir == null) {
            return Storage.places().filter { it.kind != com.rustyfiles.android.PlaceKind.FOLDER }
                .map { PItem(it.path, it.name, 0, 0, true, null, true, label = it.name) }
        }
        val files = dir.listFiles() ?: return emptyList()
        val out = ArrayList<PItem>(files.size)
        for (f in files) {
            if (!showHidden && f.name.startsWith(".")) continue
            if (f.isDirectory) out += PItem(f.path, f.name, 0, f.lastModified() / 1000, true, null, true)
            else {
                val mime = mimeOf(f.name)
                out += PItem(f.path, f.name, f.length(), f.lastModified() / 1000, false, mime, filter.accepts(mime))
            }
        }
        out.sortWith(compareBy<PItem>({ !it.isDir }, { it.name.lowercase() }))
        return out
    }
}
