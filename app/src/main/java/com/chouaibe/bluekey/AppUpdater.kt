package com.chouaibe.bluekey

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.util.Log
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.core.content.FileProvider
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.Executors

object AppUpdater {
    private const val TAG = "AppUpdater"
    private const val VERSION_JSON_URL =
        "https://raw.githubusercontent.com/chouaibe-k/BlueKey/main/version.json"

    private val executor = Executors.newSingleThreadExecutor()

    fun checkForUpdates(activity: Activity) {
        executor.execute {
            try {
                val conn = (URL(VERSION_JSON_URL).openConnection() as HttpURLConnection).apply {
                    connectTimeout = 5000
                    readTimeout = 5000
                    requestMethod = "GET"
                }
                if (conn.responseCode != HttpURLConnection.HTTP_OK) return@execute
                val body = conn.inputStream.bufferedReader().use { it.readText() }
                conn.disconnect()

                val json = JSONObject(body)
                val remoteCode = json.optLong("versionCode", 0L)
                val remoteName = json.optString("versionName", "")
                val apkUrl = json.optString("apkUrl", "")
                val notes = json.optString("releaseNotes", "A new version of BlueKey is available.")

                val pkgInfo = activity.packageManager.getPackageInfo(activity.packageName, 0)
                val currentCode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                    pkgInfo.longVersionCode
                } else {
                    @Suppress("DEPRECATION")
                    pkgInfo.versionCode.toLong()
                }

                if (remoteCode > currentCode && apkUrl.isNotBlank()) {
                    activity.runOnUiThread {
                        if (activity.isFinishing || activity.isDestroyed) return@runOnUiThread
                        AlertDialog.Builder(activity)
                            .setTitle("Update Available (v$remoteName)")
                            .setMessage("$notes\n\nDownload and install now?")
                            .setPositiveButton("Update Now") { _, _ ->
                                downloadAndInstall(activity, apkUrl, remoteName)
                            }
                            .setNegativeButton("Later", null)
                            .show()
                    }
                }
            } catch (e: Exception) {
                Log.d(TAG, "Update check skipped: ${e.message}")
            }
        }
    }

    private fun downloadAndInstall(activity: Activity, apkUrl: String, versionName: String) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
            !activity.packageManager.canRequestPackageInstalls()
        ) {
            Toast.makeText(
                activity,
                "Please allow BlueKey to install app updates, then tap Update again.",
                Toast.LENGTH_LONG
            ).show()
            val intent = Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES).apply {
                data = Uri.parse("package:${activity.packageName}")
            }
            activity.startActivity(intent)
            return
        }

        Toast.makeText(activity, "Downloading BlueKey v$versionName...", Toast.LENGTH_SHORT).show()
        executor.execute {
            try {
                val updatesDir = File(activity.cacheDir, "updates").apply { mkdirs() }
                val apkFile = File(updatesDir, "BlueKey-update.apk")

                val conn = (URL(apkUrl).openConnection() as HttpURLConnection).apply {
                    connectTimeout = 10000
                    readTimeout = 30000
                    instanceFollowRedirects = true
                }
                conn.inputStream.use { input ->
                    FileOutputStream(apkFile).use { output ->
                        input.copyTo(output)
                    }
                }
                conn.disconnect()

                val uri = FileProvider.getUriForFile(
                    activity,
                    "${activity.packageName}.fileprovider",
                    apkFile
                )
                val installIntent = Intent(Intent.ACTION_VIEW).apply {
                    setDataAndType(uri, "application/vnd.android.package-archive")
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                activity.runOnUiThread {
                    activity.startActivity(installIntent)
                }
            } catch (e: Exception) {
                Log.w(TAG, "Failed to download update", e)
                activity.runOnUiThread {
                    Toast.makeText(activity, "Update download failed: ${e.message}", Toast.LENGTH_LONG).show()
                }
            }
        }
    }
}
