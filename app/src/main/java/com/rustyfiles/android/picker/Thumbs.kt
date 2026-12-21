package com.rustyfiles.android.picker

import android.app.ActivityManager
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import android.media.ThumbnailUtils
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import android.util.LruCache
import android.util.Size
import android.widget.ImageView
import java.io.File
import java.util.concurrent.Executors

/**
 * Small pictures for the picker, with a cache that is a tenth of the memory the phone gives an app (never more
 * than 16 MB) and two worker threads. A view that has been reused for another file when its picture is ready
 * is left alone.
 */
object Thumbs {
    private var cache: LruCache<String, Bitmap>? = null
    private val pool = Executors.newFixedThreadPool(2)
    private val main = Handler(Looper.getMainLooper())
    private const val PX = 176

    fun init(ctx: Context) {
        if (cache != null) return
        val mb = (ctx.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager).memoryClass
        val bytes = (mb * 1024 * 1024 / 10).coerceIn(2 * 1024 * 1024, 16 * 1024 * 1024)
        cache = object : LruCache<String, Bitmap>(bytes) {
            override fun sizeOf(key: String, value: Bitmap): Int = value.byteCount
        }
    }

    /** Shows the picture of `path` in `iv`, now if it is cached, else when it has been made. Returns true if it was cached. */
    fun bind(iv: ImageView, path: String, video: Boolean, onReady: () -> Unit): Boolean {
        iv.tag = path
        cache?.get(path)?.let { iv.setImageBitmap(it); return true }
        iv.setImageDrawable(null)
        pool.execute {
            if (iv.tag != path) return@execute
            val b = make(path, video) ?: return@execute
            cache?.put(path, b)
            main.post { if (iv.tag == path) { iv.setImageBitmap(b); onReady() } }
        }
        return false
    }

    private fun make(path: String, video: Boolean): Bitmap? = try {
        if (Build.VERSION.SDK_INT >= 29) {
            if (video) ThumbnailUtils.createVideoThumbnail(File(path), Size(PX, PX), null)
            else ThumbnailUtils.createImageThumbnail(File(path), Size(PX, PX), null)
        } else if (video) {
            @Suppress("DEPRECATION")
            ThumbnailUtils.createVideoThumbnail(path, MediaStore.Video.Thumbnails.MINI_KIND)
        } else decodeOld(path)
    } catch (e: Throwable) {
        null
    }

    /** Before Android 10: a sampled decode (so a 12 MP photo is never held whole), turned upright by its EXIF. */
    private fun decodeOld(path: String): Bitmap? {
        val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(path, o)
        var s = 1
        while (o.outWidth / (s * 2) >= PX && o.outHeight / (s * 2) >= PX) s *= 2
        val b = BitmapFactory.decodeFile(path, BitmapFactory.Options().apply { inSampleSize = s; inPreferredConfig = Bitmap.Config.RGB_565 }) ?: return null
        val deg = when (runCatching { ExifInterface(path).getAttributeInt(ExifInterface.TAG_ORIENTATION, 1) }.getOrDefault(1)) {
            ExifInterface.ORIENTATION_ROTATE_90 -> 90f
            ExifInterface.ORIENTATION_ROTATE_180 -> 180f
            ExifInterface.ORIENTATION_ROTATE_270 -> 270f
            else -> 0f
        }
        if (deg == 0f) return b
        return Bitmap.createBitmap(b, 0, 0, b.width, b.height, Matrix().apply { postRotate(deg) }, true)
    }
}
