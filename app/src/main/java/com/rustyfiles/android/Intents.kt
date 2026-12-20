package com.rustyfiles.android

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.webkit.MimeTypeMap
import androidx.core.content.FileProvider
import java.io.File

object Intents {
    // types Android's table does not know
    private val extra = mapOf(
        "7z" to "application/x-7z-compressed", "rar" to "application/vnd.rar", "md" to "text/markdown",
        "markdown" to "text/markdown", "mkv" to "video/x-matroska", "opus" to "audio/ogg", "flac" to "audio/flac",
        "heic" to "image/heic", "heif" to "image/heif", "avif" to "image/avif", "epub" to "application/epub+zip",
        "cbz" to "application/vnd.comicbook+zip", "cbr" to "application/vnd.comicbook-rar", "iso" to "application/x-iso9660-image",
        "zst" to "application/zstd", "tar" to "application/x-tar", "gz" to "application/gzip", "json" to "application/json",
        "yaml" to "text/yaml", "yml" to "text/yaml", "toml" to "text/plain", "kt" to "text/plain", "rs" to "text/plain",
    )

    fun mime(path: String): String {
        val ext = File(path).extension.lowercase()
        return MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext) ?: extra[ext] ?: "*/*"
    }

    private fun uri(ctx: Context, path: String): Uri =
        FileProvider.getUriForFile(ctx, "${ctx.packageName}.files", File(path))

    /** Opens a file in another app. Returns an error text, or null when an app took it. */
    fun view(ctx: Context, path: String): String? = try {
        val i = Intent(Intent.ACTION_VIEW)
            .setDataAndType(uri(ctx, path), mime(path))
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        ctx.startActivity(Intent.createChooser(i, null).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        null
    } catch (e: ActivityNotFoundException) {
        "No app can open this file"
    } catch (e: Exception) {
        e.message ?: "Could not open the file"
    }

    /** Shares files (not folders) with other apps. */
    fun share(ctx: Context, paths: List<String>): String? {
        val files = paths.filter { File(it).isFile }
        if (files.isEmpty()) return "Only files can be shared"
        return try {
            val i = if (files.size == 1) {
                Intent(Intent.ACTION_SEND).putExtra(Intent.EXTRA_STREAM, uri(ctx, files[0])).setType(mime(files[0]))
            } else {
                Intent(Intent.ACTION_SEND_MULTIPLE)
                    .putParcelableArrayListExtra(Intent.EXTRA_STREAM, ArrayList(files.map { uri(ctx, it) }))
                    .setType("*/*")
            }
            i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            ctx.startActivity(Intent.createChooser(i, null).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            null
        } catch (e: Exception) {
            e.message ?: "Could not share"
        }
    }
}
