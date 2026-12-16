package com.netscholar.app.data

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.core.content.FileProvider
import androidx.core.content.pm.PackageInfoCompat
import com.netscholar.app.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

/**
 * Updates without redistributing: every push to the main branch publishes a GitHub Release holding netscholar.apk and
 * latest.json. The app reads latest.json, downloads the APK and asks Android to install it.
 * An update is MANDATORY when this phone's build is older than minVersionCode (set by putting [force] in the commit message).
 */
object AppUpdate {
    data class Info(val versionCode: Int, val versionName: String, val notes: String, val minVersionCode: Int, val apkUrl: String)

    private fun base(): String? =
        BuildConfig.UPDATE_REPO.takeIf { it.isNotBlank() }?.let { "https://github.com/$it/releases/latest/download" }

    fun installedCode(ctx: Context): Int =
        PackageInfoCompat.getLongVersionCode(ctx.packageManager.getPackageInfo(ctx.packageName, 0)).toInt()

    fun installedName(ctx: Context): String = ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName ?: "?"

    /** Returns the latest release, or null when there is none yet / no connection / local build. Never throws. */
    suspend fun check(ctx: Context): Info? = withContext(Dispatchers.IO) {
        val root = base() ?: return@withContext null
        try {
            val conn = URL("$root/latest.json").openConnection() as HttpURLConnection
            conn.connectTimeout = 10_000
            conn.readTimeout = 10_000
            if (conn.responseCode !in 200..299) { conn.disconnect(); return@withContext null }
            val text = conn.inputStream.bufferedReader().use { it.readText() }
            conn.disconnect()
            val j = JSONObject(text)
            Info(
                versionCode = j.getInt("versionCode"),
                versionName = j.optString("versionName", "?"),
                notes = j.optString("notes", ""),
                minVersionCode = j.optInt("minVersionCode", 0),
                apkUrl = "$root/netscholar.apk"
            )
        } catch (e: Exception) { null }
    }

    suspend fun download(ctx: Context, url: String, onProgress: (Float) -> Unit): File = withContext(Dispatchers.IO) {
        val dir = File(ctx.cacheDir, "updates").apply { mkdirs() }
        val out = File(dir, "netscholar.apk")
        if (out.exists()) out.delete()
        val conn = URL(url).openConnection() as HttpURLConnection
        conn.connectTimeout = 20_000
        conn.readTimeout = 60_000
        if (conn.responseCode !in 200..299) { val c = conn.responseCode; conn.disconnect(); error("Download failed ($c).") }
        val total = conn.contentLengthLong
        conn.inputStream.use { input ->
            out.outputStream().use { output ->
                val buf = ByteArray(64 * 1024)
                var done = 0L
                while (true) {
                    val n = input.read(buf)
                    if (n < 0) break
                    output.write(buf, 0, n)
                    done += n
                    if (total > 0) onProgress((done.toFloat() / total).coerceIn(0f, 1f))
                }
            }
        }
        conn.disconnect()
        val archive = ctx.packageManager.getPackageArchiveInfo(out.absolutePath, 0)
        require(archive != null && archive.packageName == ctx.packageName) { "The downloaded file is not a NetScholar update." }
        out
    }

    fun canInstall(ctx: Context): Boolean = ctx.packageManager.canRequestPackageInstalls()

    /** Opens Android's "allow installs from this app" screen. */
    fun openInstallPermission(ctx: Context) {
        ctx.startActivity(
            Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${ctx.packageName}")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        )
    }

    fun install(ctx: Context, apk: File) {
        val uri = FileProvider.getUriForFile(ctx, "${ctx.packageName}.fileprovider", apk)
        ctx.startActivity(
            Intent(Intent.ACTION_VIEW)
                .setDataAndType(uri, "application/vnd.android.package-archive")
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        )
    }
}
