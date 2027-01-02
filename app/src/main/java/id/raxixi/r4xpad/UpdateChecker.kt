package id.raxixi.r4xpad

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.Executors

object UpdateChecker {
    private const val MANIFEST_URL = "https://raxixi.loc.cc/r4xpad-version.json"
    private val executor = Executors.newSingleThreadExecutor()

    fun check(activity: Activity, manual: Boolean = false) {
        val (currentCode, currentName) = try {
            val pi = activity.packageManager.getPackageInfo(activity.packageName, 0)
            val code = if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.P) {
                pi.longVersionCode.toInt()
            } else {
                @Suppress("DEPRECATION")
                pi.versionCode
            }
            code to (pi.versionName ?: "")
        } catch (_: Exception) {
            return
        }

        if (manual) {
            Toast.makeText(activity, "Mengecek update...", Toast.LENGTH_SHORT).show()
        }

        executor.execute {
            try {
                val conn = (URL(MANIFEST_URL).openConnection() as HttpURLConnection).apply {
                    connectTimeout = 6000
                    readTimeout = 6000
                    useCaches = false
                    setRequestProperty("Cache-Control", "no-cache")
                    requestMethod = "GET"
                }
                val code = conn.responseCode
                if (code != 200) {
                    conn.disconnect()
                    if (manual && !activity.isFinishing && !activity.isDestroyed) {
                        activity.runOnUiThread {
                            Toast.makeText(activity, "Gagal cek update (HTTP $code)", Toast.LENGTH_SHORT).show()
                        }
                    }
                    return@execute
                }
                val body = conn.inputStream.bufferedReader().use { it.readText() }
                conn.disconnect()

                val json = JSONObject(body)
                val remoteCode = json.optInt("versionCode", 0)
                val remoteName = json.optString("versionName", "")
                val dlUrl = json.optString("url", "https://raxixi.loc.cc/r4xpad-latest.apk")
                val notes = json.optString("notes", "Pembaruan tersedia.")

                if (remoteCode > currentCode && !activity.isFinishing && !activity.isDestroyed) {
                    activity.runOnUiThread {
                        if (activity.isFinishing || activity.isDestroyed) return@runOnUiThread
                        AlertDialog.Builder(activity)
                            .setTitle("Update R4xPad v$remoteName tersedia")
                            .setMessage(notes)
                            .setPositiveButton("Download Update") { _, _ ->
                                activity.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(dlUrl)))
                            }
                            .setNegativeButton("Nanti", null)
                            .show()
                    }
                } else if (manual && !activity.isFinishing && !activity.isDestroyed) {
                    activity.runOnUiThread {
                        Toast.makeText(activity, "Sudah versi terbaru (v$currentName)", Toast.LENGTH_SHORT).show()
                    }
                }
            } catch (_: Exception) {
                if (manual && !activity.isFinishing && !activity.isDestroyed) {
                    activity.runOnUiThread {
                        Toast.makeText(activity, "Gagal cek update (offline?)", Toast.LENGTH_SHORT).show()
                    }
                }
            }
        }
    }
}
