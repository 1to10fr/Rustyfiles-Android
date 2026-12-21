package com.rustyfiles.android

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Archive
import androidx.compose.material.icons.rounded.Article
import androidx.compose.material.icons.rounded.PictureAsPdf
import androidx.compose.material.icons.rounded.Slideshow
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material.icons.rounded.TableChart
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.InsertDriveFile
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.ui.graphics.vector.ImageVector
import uniffi.rf_android.FileItem
import java.io.File

enum class Kind { FOLDER, IMAGE, VIDEO, AUDIO, TEXT, CODE, ARCHIVE, PDF, DOCUMENT, SHEET, SLIDES, DATABASE, OTHER }

private val images = setOf("jpg", "jpeg", "jpe", "jfif", "png", "gif", "webp", "bmp", "wbmp", "heic", "heif", "avif", "ico", "svg")
private val videos = setOf("mp4", "m4v", "mkv", "webm", "mov", "avi", "3gp", "3g2", "ts", "mts", "m2ts", "flv", "wmv", "mpg", "mpeg", "ogv")
private val audios = setOf("mp3", "m4a", "aac", "flac", "wav", "ogg", "oga", "opus", "wma", "mid", "midi", "amr", "mka")
private val texts = setOf("txt", "md", "markdown", "log", "csv", "tsv", "ini", "cfg", "conf", "srt", "vtt", "lrc", "nfo", "properties", "env")
private val codes = setOf(
    "json", "xml", "html", "htm", "xhtml", "css", "js", "mjs", "ts", "tsx", "jsx", "kt", "kts", "java", "py", "rs", "c", "h",
    "cpp", "cc", "hpp", "cs", "go", "toml", "yaml", "yml", "sh", "bat", "ps1", "gradle", "sql", "php", "rb", "swift", "lua",
    "dart", "vue", "svelte", "gitignore", "dockerfile", "makefile", "cmake", "tex",
)
private val documents = setOf("doc", "dot", "docx", "docm", "dotx", "odt", "ott", "rtf", "epub")
private val sheets = setOf("xls", "xlsx", "xlsm", "xltx", "ods")
private val slides = setOf("ppt", "pptx", "pptm", "ppsx", "potx", "odp")
private val databases = setOf("db", "sqlite", "sqlite3", "db3")

/** Everything rustyfiles can open like a folder (the list of the Rust archive crate). */
private val archives = setOf(
    "zip", "jar", "apk", "nupkg", "vsix", "7z", "rar", "iso", "tar", "gz", "tgz", "zst", "tzst", "xz", "txz",
    "bz2", "tbz2", "tbz", "001", "cbz", "cbr", "cb7", "cbt", "r00",
)

fun kindOf(item: FileItem): Kind = if (item.isDir) Kind.FOLDER else kindOfExt(item.ext.lowercase())

fun kindOfName(name: String): Kind = kindOfExt(name.substringAfterLast('.', "").lowercase())

private fun kindOfExt(e: String): Kind {
    return when {
        e in images -> Kind.IMAGE
        e in videos -> Kind.VIDEO
        e in audios -> Kind.AUDIO
        e == "pdf" -> Kind.PDF
        e in archives -> Kind.ARCHIVE
        e in texts -> Kind.TEXT
        e in codes -> Kind.CODE
        e in documents -> Kind.DOCUMENT
        e in sheets -> Kind.SHEET
        e in slides -> Kind.SLIDES
        e in databases -> Kind.DATABASE
        else -> Kind.OTHER
    }
}

/** Old Office and e-book formats the viewer cannot read: they open in another app instead of showing an error. */
private val notReadable = setOf("xls", "xlt", "ppt", "pps", "epub")

fun canView(kind: Kind, name: String): Boolean =
    kind.viewable && name.substringAfterLast('.', "").lowercase() !in notReadable

/** What the built-in viewer can show. */
val Kind.viewable: Boolean
    get() = when (this) {
        Kind.IMAGE, Kind.VIDEO, Kind.AUDIO, Kind.PDF, Kind.TEXT, Kind.CODE,
        Kind.DOCUMENT, Kind.SHEET, Kind.SLIDES, Kind.DATABASE -> true
        else -> false
    }

fun iconFor(kind: Kind): ImageVector = when (kind) {
    Kind.FOLDER -> Icons.Rounded.Folder
    Kind.IMAGE -> Icons.Rounded.Image
    Kind.VIDEO -> Icons.Rounded.Movie
    Kind.AUDIO -> Icons.Rounded.MusicNote
    Kind.TEXT -> Icons.Rounded.Description
    Kind.CODE -> Icons.Rounded.Code
    Kind.ARCHIVE -> Icons.Rounded.Archive
    Kind.PDF -> Icons.Rounded.PictureAsPdf
    Kind.DOCUMENT -> Icons.Rounded.Article
    Kind.SHEET -> Icons.Rounded.TableChart
    Kind.SLIDES -> Icons.Rounded.Slideshow
    Kind.DATABASE -> Icons.Rounded.Storage
    Kind.OTHER -> Icons.Rounded.InsertDriveFile
}

/** The parts of the path shown in the title bar, each with where a tap on it goes. */
fun crumbs(loc: Loc): List<Pair<String, Loc>> {
    if (loc.isHome) return listOf("Home" to loc)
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
