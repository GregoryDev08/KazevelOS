package com.kazevel.air.data

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

data class RemoteUpdateInfo(
    val versionName: String,
    val apkUrl: String,
    val notes: String
)

/**
 * Verificador ligero de actualizaciones OTA para Kazevel Air vía GitHub Releases (`remote-v*`).
 */
object RemoteUpdateChecker {
    private const val RELEASES_API =
        "https://api.github.com/repos/GregoryDev08/GreSoftLauncher/releases?per_page=10"

    suspend fun checkForUpdate(context: Context): RemoteUpdateInfo? = withContext(Dispatchers.IO) {
        try {
            val curVersion = runCatching {
                context.packageManager.getPackageInfo(context.packageName, 0).versionName.orEmpty()
            }.getOrDefault("1.0.0")

            val conn = (URL(RELEASES_API).openConnection() as HttpURLConnection).apply {
                connectTimeout = 10_000
                readTimeout = 10_000
                setRequestProperty("User-Agent", "KazevelAir/$curVersion")
            }
            val code = conn.responseCode
            if (code !in 200..299) {
                conn.disconnect()
                return@withContext null
            }
            val body = conn.inputStream.bufferedReader().use { it.readText() }
            conn.disconnect()

            val arr = org.json.JSONArray(body)
            for (i in 0 until arr.length()) {
                val rel = arr.getJSONObject(i)
                val tag = rel.optString("tag_name", "")
                if (!tag.startsWith("air-v", ignoreCase = true) && !tag.startsWith("remote-v", ignoreCase = true)) continue
                val remoteVer = tag.removePrefix("air-v").removePrefix("AIR-V")
                    .removePrefix("remote-v").removePrefix("REMOTE-V").trim()
                if (remoteVer == curVersion || remoteVer.isEmpty()) return@withContext null
                val assets = rel.optJSONArray("assets") ?: continue
                for (j in 0 until assets.length()) {
                    val asset = assets.getJSONObject(j)
                    val name = asset.optString("name", "").lowercase()
                    if (name.endsWith(".apk") && (name.contains("air") || name.contains("remote"))) {
                        return@withContext RemoteUpdateInfo(
                            versionName = remoteVer,
                            apkUrl = asset.optString("browser_download_url", ""),
                            notes = rel.optString("body", "").take(220)
                        )
                    }
                }
            }
            null
        } catch (_: Exception) {
            null
        }
    }
}
