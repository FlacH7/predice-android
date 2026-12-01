package com.predice.ime

import android.app.Activity
import android.app.DownloadManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.Uri
import android.os.Build
import org.json.JSONObject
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
 * Tapping the banner downloads the APK with the system DownloadManager
 * and hands it to the Android installer, which asks for confirmation.
 * No notifications, no background data: nothing you type ever leaves
 * the phone.
 */
object UpdateChecker {

    private const val PREFS = "predice_update"
    private const val API =
        "https://api.github.com/repos/FlacH7/predice-android/releases/latest"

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

    /**
     * Downloads the release APK and opens the system installer when done.
     * Returns the completion receiver so the caller can unregister it.
     *
     * The APK is small (a few MB) and the user explicitly asked for it, so
     * metered data (4G/5G) is allowed on purpose — the default "wait for
     * WiFi" prompt made downloads stall on mobile data.
     */
    fun downloadAndInstall(activity: Activity): BroadcastReceiver? {
        val url = prefs(activity).getString("apk_url", "") ?: ""
        if (url.isEmpty()) return null
        val dm = activity.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
        val req = DownloadManager.Request(Uri.parse(url))
            .setTitle("predice_ ${latestVersion(activity)}")
            .setMimeType("application/vnd.android.package-archive")
            .setDestinationInExternalFilesDir(activity, null, "predice-update.apk")
            .setAllowedOverMetered(true)
            .setAllowedOverRoaming(true)
            // hidden on purpose: the user asked for no notifications, ever
            .setNotificationVisibility(DownloadManager.Request.VISIBILITY_HIDDEN)
        val id = dm.enqueue(req)
        prefs(activity).edit().putLong("download_id", id).apply()
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(c: Context, i: Intent) {
                if (i.getLongExtra(DownloadManager.EXTRA_DOWNLOAD_ID, -1L) != id) return
                try { activity.unregisterReceiver(this) } catch (_: Exception) {}
                val uri = dm.getUriForDownloadedFile(id) ?: return
                val install = Intent(Intent.ACTION_VIEW)
                    .setDataAndType(uri, "application/vnd.android.package-archive")
                    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                activity.startActivity(install)
            }
        }
        // NOT_EXPORTED still receives system broadcasts; the flags overload
        // only exists on API 33+, so guard it for minSdk 24 devices
        val filter = IntentFilter(DownloadManager.ACTION_DOWNLOAD_COMPLETE)
        if (Build.VERSION.SDK_INT >= 33)
            activity.registerReceiver(receiver, filter, Context.RECEIVER_NOT_EXPORTED)
        else
            activity.registerReceiver(receiver, filter)
        return receiver
    }

    /** Id of the in-flight download, or -1 if none was started from the app. */
    fun activeDownloadId(ctx: Context): Long = prefs(ctx).getLong("download_id", -1L)

    /**
     * Snapshot of the in-flight download for the progress UI.
     * [status] is a DownloadManager STATUS_* constant (0 if unknown).
     */
    data class DownloadState(val status: Int, val soFar: Long, val total: Long)

    /**
     * State of the in-flight download, polled from the DownloadManager
     * (a local query — it never touches the network). Returns null when
     * there is no download to report on. Paused and pending downloads are
     * reported too: the UI stays up while the system waits (e.g. for the
     * metered-data approval) instead of silently reverting to the banner.
     */
    fun downloadState(ctx: Context): DownloadState? {
        val id = prefs(ctx).getLong("download_id", -1L)
        if (id < 0) return null
        val dm = ctx.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
        return try {
            val c = dm.query(DownloadManager.Query().setFilterById(id))
            c.use {
                if (!it.moveToFirst()) return null
                DownloadState(
                    it.getInt(it.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS)),
                    it.getLong(it.getColumnIndexOrThrow(DownloadManager.COLUMN_BYTES_DOWNLOADED_SO_FAR)),
                    it.getLong(it.getColumnIndexOrThrow(DownloadManager.COLUMN_TOTAL_SIZE_BYTES))
                )
            }
        } catch (_: Exception) {
            null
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
