package com.rustyfiles.android

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.net.Uri
import android.os.Build
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

/**
 * Checks this GitHub repo's releases for a newer version, downloads the right APK, and hands it to
 * the system installer.
 *
 * What this cannot do: Android does not let a normal, sideloaded app replace itself with no one
 * tapping anything, and it never will unless the app is the device's own installer (something only
 * a small number of special apps, like an OEM's own app store, can be). So this gets the person as
 * close to "automatic" as a sideloaded app can get: it checks by itself, downloads by itself, and
 * then opens the system's own "Install" screen, which still asks for one tap. The first update ever
 * also asks the person to allow rustyfiles to install apps, in Settings; after that, later updates
 * only ask for the one tap.
 *
 * An update can only be installed this way when it is signed with the same key as the copy already
 * on the phone. A copy built by CI without a configured release key (signed with a throwaway debug
 * key) can see an update is out but will have it rejected by Android when it tries to install it;
 * [checkedBuildHasStableSigning] says which situation this build is in, so the UI can explain it
 * instead of only failing silently.
 */
object UpdateChecker {
    private const val OWNER = "1to10fr"
    private const val REPO = "Rustyfiles-Android"
    private const val API = "https://api.github.com/repos/$OWNER/$REPO/releases/latest"
    const val RELEASES_PAGE = "https://github.com/$OWNER/$REPO/releases"

    data class Release(val tag: String, val version: String, val notes: String, val htmlUrl: String, val assetUrl: String, val assetName: String, val assetSize: Long)

    /** True only for a release build whose signature will stay the same from one version to the next. */
    val checkedBuildHasStableSigning: Boolean get() = BuildConfig.STABLE_SIGNING

    /** "v1.2.0", "1.2.0-beta" → "1.2.0"; the leading "v" and anything after a "-" are not compared. */
    private fun normalize(v: String): List<Int> =
        v.trim().removePrefix("v").substringBefore('-').split('.').map { it.toIntOrNull() ?: 0 }

    /** True if `remote` is a newer version than `local` (numeric, component by component). */
    fun isNewer(remote: String, local: String): Boolean {
        val r = normalize(remote)
        val l = normalize(local)
        for (i in 0 until maxOf(r.size, l.size)) {
            val a = r.getOrElse(i) { 0 }
            val b = l.getOrElse(i) { 0 }
            if (a != b) return a > b
        }
        return false
    }

    private fun get(url: String): String {
        val c = (URL(url).openConnection() as HttpURLConnection)
        c.setRequestProperty("Accept", "application/vnd.github+json")
        c.connectTimeout = 10_000
        c.readTimeout = 15_000
        c.instanceFollowRedirects = true
        try {
            if (c.responseCode !in 200..299) throw java.io.IOException("GitHub returned ${c.responseCode}")
            return c.inputStream.bufferedReader().readText()
        } finally {
            c.disconnect()
        }
    }

    /** The preferred asset for this phone: its own ABI first, then the universal APK, then any release APK. */
    private fun pickAsset(assets: List<JSONObject>): JSONObject? {
        val names = assets.map { it to it.getString("name") }
        fun find(pred: (String) -> Boolean) = names.firstOrNull { (_, n) -> n.endsWith(".apk") && !n.contains("debug") && pred(n) }?.first
        for (abi in Build.SUPPORTED_ABIS) {
            find { it.contains(abi) }?.let { return it }
        }
        return find { it.contains("universal") } ?: names.firstOrNull { (_, n) -> n.endsWith(".apk") && !n.contains("debug") }?.first
    }

    /** Looks up the latest release; null if this is already the newest, or nothing usable was published. */
    suspend fun fetchIfNewer(currentVersionName: String): Release? = withContext(Dispatchers.IO) {
        val body = runCatching { get(API) }.getOrElse { return@withContext null }
        val json = JSONObject(body)
        if (json.optBoolean("draft", false) || json.optBoolean("prerelease", false)) return@withContext null
        val tag = json.optString("tag_name")
        if (tag.isEmpty() || !isNewer(tag, currentVersionName)) return@withContext null
        val assets = (0 until json.optJSONArray("assets")?.length().let { it ?: 0 }).map { json.getJSONArray("assets").getJSONObject(it) }
        val asset = pickAsset(assets) ?: return@withContext null
        Release(
            tag = tag,
            version = tag.removePrefix("v"),
            notes = json.optString("body"),
            htmlUrl = json.optString("html_url", RELEASES_PAGE),
            assetUrl = asset.getString("browser_download_url"),
            assetName = asset.getString("name"),
            assetSize = asset.optLong("size", 0),
        )
    }

    /** Downloads the APK into this app's own cache, reporting 0..1 as it goes. Resumable only by restarting. */
    suspend fun download(ctx: Context, release: Release, onProgress: (Float) -> Unit): File = withContext(Dispatchers.IO) {
        val dir = File(ctx.cacheDir, "updates").apply { mkdirs() }
        // a stale partial download from an older check is never reused
        dir.listFiles()?.forEach { it.delete() }
        val out = File(dir, release.assetName)
        val c = (URL(release.assetUrl).openConnection() as HttpURLConnection)
        c.instanceFollowRedirects = true
        c.connectTimeout = 10_000
        c.readTimeout = 30_000
        try {
            if (c.responseCode !in 200..299) throw java.io.IOException("Download failed: HTTP ${c.responseCode}")
            val total = c.contentLengthLong.takeIf { it > 0 } ?: release.assetSize
            var done = 0L
            c.inputStream.use { input ->
                out.outputStream().use { output ->
                    val buf = ByteArray(64 * 1024)
                    while (true) {
                        val n = input.read(buf)
                        if (n <= 0) break
                        output.write(buf, 0, n)
                        done += n
                        if (total > 0) onProgress((done.toFloat() / total).coerceIn(0f, 1f))
                    }
                }
            }
            out
        } finally {
            c.disconnect()
        }
    }

    /** Whether the phone currently lets this app ask the system to install packages. */
    fun canRequestInstall(ctx: Context): Boolean =
        Build.VERSION.SDK_INT < 26 || ctx.packageManager.canRequestPackageInstalls()

    /** Settings' "install unknown apps" page for this app, the one-time permission an update needs first. */
    fun requestInstallPermissionIntent(ctx: Context): Intent =
        Intent(android.provider.Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${ctx.packageName}"))

    /** Opens the system installer on the downloaded APK (one tap from the person to finish). */
    fun install(ctx: Context, apk: File) {
        val uri = FileProvider.getUriForFile(ctx, "${ctx.packageName}.files", apk)
        val intent = Intent(Intent.ACTION_VIEW)
            .setDataAndType(uri, "application/vnd.android.package-archive")
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        ctx.startActivity(intent)
    }
}
