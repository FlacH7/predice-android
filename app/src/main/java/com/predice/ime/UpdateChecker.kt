package com.predice.ime

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.content.FileProvider
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Self-update checker — the ONLY code in the app that uses the internet.
 *
 * Once a day (first use after midnight) it reads this repo's public
 * "latest release" endpoint and stores the newest version code + APK URL.
 * If that code is higher than the installed one, the panel shows a banner
 * and the keyboard bar mentions it once a day for a few seconds.
 * Tapping the banner downloads the APK — inside the app, into internal
 * storage — and hands it to the Android installer through a FileProvider,
 * which asks for confirmation. No notifications, no background data:
 * nothing you type ever leaves the phone.
 *
 * Why not the system DownloadManager? Because that is exactly what broke
 * updates on MIUI/HyperOS: the system's downloader forces a "wait for
 * WiFi" dialog whenever a file exceeds the ROM's recommended mobile-data
 * limit — a vendor setting that can sit far below our 1-2 MB APK — and,
 * after the user approves mobile data anyway, silently stalls downloads
 * requested with VISIBILITY_HIDDEN. Downloading the file ourselves keeps
 * the whole flow inside the app: no system dialogs, no notifications and
 * a progress bar fed by the real byte count.
 */
object UpdateChecker {

    private const val PREFS = "predice_update"
    private const val API =
        "https://api.github.com/repos/FlacH7/predice-android/releases/latest"
    private const val APK_FILE = "predice-update.apk"

    /** versionCode of the installed APK (CI releases use the run number). */
    @Suppress("DEPRECATION")
    fun currentCode(ctx: Context): Long {
        val p = ctx.packageManager.getPackageInfo(ctx.packageName, 0)
        return if (Build.VERSION.SDK_INT >= 28) p.longVersionCode
        else p.versionCode.toLong()
    }

    fun latestCode(ctx: Context): Int = prefs(ctx).getInt("latest_code", 0)
    fun latestTag(ctx: Context): String = prefs(ctx).getString("latest_tag", "") ?: ""

    /**
     * Full version name of the latest release (e.g. "1.1.2.22"), stored
     * from the release title «predice_ X.Y.Z.N». Falls back to the tag
     * ("v22") for checks made before this accessor existed.
     */
    fun latestVersion(ctx: Context): String {
        val v = prefs(ctx).getString("latest_version", "") ?: ""
        return if (v.isEmpty()) latestTag(ctx) else v
    }

    fun updateAvailable(ctx: Context): Boolean = latestCode(ctx).toLong() > currentCode(ctx)

    /** True once per calendar day: the check fires on first use after midnight. */
    fun dueToday(ctx: Context): Boolean = prefs(ctx).getString("last_check", "") != today()

    /** Date (yyyy-MM-dd) of the last update check, or "" if it never ran. */
    fun lastCheck(ctx: Context): String = prefs(ctx).getString("last_check", "") ?: ""

    /** True while the keyboard-bar notice has not been shown today. */
    fun bannerDueToday(ctx: Context): Boolean =
        prefs(ctx).getString("banner_seen", "") != today()

    fun markBannerSeen(ctx: Context) {
        prefs(ctx).edit().putString("banner_seen", today()).apply()
    }

    /**
     * Fetches the latest release on a background thread and persists it.
     * The daily mark is written BEFORE the request so a failed day does
     * not retry on every keystroke — it just tries again tomorrow.
     */
    fun checkAsync(ctx: Context, done: (() -> Unit)? = null) {
        prefs(ctx).edit().putString("last_check", today()).apply()
        Thread {
            try {
                val conn = URL(API).openConnection() as HttpURLConnection
                conn.connectTimeout = 8000
                conn.readTimeout = 8000
                conn.setRequestProperty("Accept", "application/vnd.github+json")
                conn.setRequestProperty("User-Agent", "predice-updater")
                val body = conn.inputStream.bufferedReader().readText()
                conn.disconnect()
                val o = JSONObject(body)
                val tag = o.optString("tag_name")
                val code = tag.filter { it.isDigit() }.toIntOrNull() ?: 0
                // CI titles its releases «predice_ X.Y.Z.N»; keep the full
                // version name so the UI can show it instead of bare tags
                val version = o.optString("name").removePrefix("predice_").trim()
                var apkUrl = ""
                val assets = o.optJSONArray("assets")
                if (assets != null) for (i in 0 until assets.length()) {
                    val a = assets.getJSONObject(i)
                    if (a.optString("name").endsWith(".apk")) {
                        apkUrl = a.optString("browser_download_url")
                        break
                    }
                }
                if (code > 0 && apkUrl.isNotEmpty()) {
                    prefs(ctx).edit()
                        .putInt("latest_code", code)
                        .putString("latest_tag", tag)
                        .putString("latest_version", version)
                        .putString("apk_url", apkUrl)
                        .apply()
                }
            } catch (_: Exception) {
                // offline or rate-limited: try again tomorrow
            }
            done?.invoke()
        }.start()
    }

    // ---- in-app download + install ----

    /** Download statuses, polled by the panel's progress bar. */
    const val STATUS_RUNNING = 1
    const val STATUS_SUCCESSFUL = 2
    const val STATUS_FAILED = 3

    /** Snapshot of the in-app download for the progress UI. */
    data class DownloadState(val status: Int, val soFar: Long, val total: Long)

    // written by the worker thread, read by the UI poller
    @Volatile private var state: DownloadState? = null

    /** State of the in-app download, or null if none was started. */
    fun downloadState(): DownloadState? = state

    /**
     * Downloads the release APK into internal storage and, when done,
     * opens the system installer with it. Returns false only when there
     * is no URL to download (no successful update check yet); a download
     * already running is left alone and true is returned.
     *
     * Plain HttpURLConnection — the same library-free style as the update
     * check itself — following redirects, because GitHub serves release
     * assets from a CDN behind a 302. The installer receives the file
     * through a FileProvider (androidx.core, already on the classpath
     * via androidx.activity — no new dependency): internal storage stays
     * private and the installer gets a temporary read grant.
     */
    fun downloadAndInstall(activity: Activity): Boolean {
        val url = prefs(activity).getString("apk_url", "") ?: ""
        if (url.isEmpty()) return false
        if (state?.status == STATUS_RUNNING) return true
        val out = File(activity.filesDir, APK_FILE)
        state = DownloadState(STATUS_RUNNING, 0, -1)
        Thread {
            var conn: HttpURLConnection? = null
            try {
                conn = (URL(url).openConnection() as HttpURLConnection).apply {
                    connectTimeout = 15000
                    readTimeout = 15000
                    // github.com/.../releases/download answers a 302 to the
                    // CDN (objects.githubusercontent.com); same protocol, so
                    // HttpURLConnection follows it by itself
                    instanceFollowRedirects = true
                    setRequestProperty("User-Agent", "predice-updater")
                }
                val total = conn.contentLength.toLong()
                conn.inputStream.use { input ->
                    out.outputStream().use { fileOut ->
                        val buf = ByteArray(32 * 1024)
                        var soFar = 0L
                        while (true) {
                            val n = input.read(buf)
                            if (n < 0) break
                            fileOut.write(buf, 0, n)
                            soFar += n
                            state = DownloadState(STATUS_RUNNING, soFar, total)
                        }
                    }
                }
                // never hand a truncated file to the installer
                if (total > 0 && out.length() != total) throw IOException("short download")
                state = DownloadState(STATUS_SUCCESSFUL, out.length(), out.length())
                activity.runOnUiThread { openInstaller(activity, out) }
            } catch (_: Exception) {
                out.delete()
                state = DownloadState(STATUS_FAILED, 0, -1)
            } finally {
                conn?.disconnect()
            }
        }.start()
        return true
    }

    /**
     * Hands the downloaded APK to the Android package installer, which
     * shows the usual confirmation screen. If the install cannot be
     * launched, the download is reported as failed so the panel shows
     * its error toast instead of a silent dead end.
     */
    private fun openInstaller(activity: Activity, file: File) {
        try {
            val uri = FileProvider.getUriForFile(
                activity, "${activity.packageName}.fileprovider", file
            )
            val install = Intent(Intent.ACTION_VIEW)
                .setDataAndType(uri, "application/vnd.android.package-archive")
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            activity.startActivity(install)
        } catch (_: Exception) {
            state = DownloadState(STATUS_FAILED, 0, -1)
        }
    }

    /** Formats a byte count as KB / MB for the progress label. */
    fun humanBytes(n: Long): String = when {
        n < 0 -> "?"
        n >= 1024 * 1024 -> String.format(Locale.US, "%.1f MB", n / (1024f * 1024f))
        else -> "${n / 1024} KB"
    }

    private fun prefs(ctx: Context) = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    private fun today() = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
}
