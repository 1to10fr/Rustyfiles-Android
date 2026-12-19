package com.rustyfiles.android

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Archive
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.InsertDriveFile
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.ui.graphics.vector.ImageVector
import uniffi.rf_android.FileItem
import java.io.File

enum class Kind { FOLDER, IMAGE, VIDEO, AUDIO, TEXT, CODE, ARCHIVE, OTHER }

private val images = setOf("jpg", "jpeg", "png", "gif", "webp", "bmp", "heic", "heif", "avif")
private val videos = setOf("mp4", "mkv", "webm", "mov", "avi", "3gp", "m4v")
private val audios = setOf("mp3", "m4a", "aac", "flac", "wav", "ogg", "opus")
private val texts = setOf("txt", "md", "log", "csv", "tsv", "ini", "cfg", "conf", "rtf")
private val codes = setOf(
    "json", "xml", "html", "css", "js", "ts", "kt", "java", "py", "rs", "c", "h", "cpp", "go", "toml",
    "yaml", "yml", "sh", "gradle", "sql", "php", "rb", "swift",
)
private val archives = setOf("zip", "7z", "rar", "tar", "gz", "tgz", "zst", "bz2", "xz", "iso", "jar", "apk")

fun kindOf(item: FileItem): Kind = when {
    item.isDir -> Kind.FOLDER
    item.ext in images -> Kind.IMAGE
    item.ext in videos -> Kind.VIDEO
    item.ext in audios -> Kind.AUDIO
    item.ext in texts -> Kind.TEXT
    item.ext in codes -> Kind.CODE
    item.ext in archives -> Kind.ARCHIVE
    else -> Kind.OTHER
}

fun iconFor(kind: Kind): ImageVector = when (kind) {
    Kind.FOLDER -> Icons.Filled.Folder
    Kind.IMAGE -> Icons.Filled.Image
    Kind.VIDEO -> Icons.Filled.Movie
    Kind.AUDIO -> Icons.Filled.MusicNote
    Kind.TEXT -> Icons.Filled.Description
    Kind.CODE -> Icons.Filled.Code
    Kind.ARCHIVE -> Icons.Filled.Archive
    Kind.OTHER -> Icons.Filled.InsertDriveFile
}

/** The parts of the path shown in the title bar, each with where a tap on it goes. */
fun crumbs(loc: Loc): List<Pair<String, Loc>> {
    val out = mutableListOf<Pair<String, Loc>>()
    val root = Storage.roots()
        .filter { loc.dir == it || loc.dir.startsWith(it.trimEnd('/') + "/") }
        .maxByOrNull { it.length } ?: "/"
    val rootName = when (root) {
        Storage.internalRoot() -> "Internal storage"
        "/" -> "/"
        else -> File(root).name
    }
    out += rootName to Loc(root)
    var cur = root
    for (seg in loc.dir.removePrefix(root).split('/').filter { it.isNotEmpty() }) {
        cur = File(cur, seg).path
        out += seg to Loc(cur)
    }
    val archive = loc.archive
    if (archive != null) {
        out += File(archive).name to Loc(loc.dir, archive)
        var inner = ""
        for (seg in loc.inner.split('/').filter { it.isNotEmpty() }) {
            inner = if (inner.isEmpty()) seg else "$inner/$seg"
            out += seg to Loc(loc.dir, archive, inner)
        }
    }
    return out
}
