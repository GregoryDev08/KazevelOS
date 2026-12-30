package com.kazevel.air.data

import android.content.Context
import com.kazevel.air.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.URL

data class RemoteUpdateInfo(
    val versionName: String,
    val apkUrl: String,
    val notes: String
)

/**
 * Verificador ligero de actualizaciones OTA para Kazevel Air vía GitHub Releases (`air-v*`).
 * Compara versiones semánticamente para nunca ofrecer una versión anterior (downgrade),
 * y prioriza el APK correspondiente a la edición instalada (Full o Safe).
 */
object RemoteUpdateChecker {
    private const val RELEASES_API =
        "https://api.github.com/repos/GregoryDev08/KazevelOS/releases?per_page=10"

    internal fun isNewerVersion(remote: String, current: String): Boolean {
        val r = parseParts(remote)
        val c = parseParts(current)
        val len = maxOf(r.size, c.size)
        for (i in 0 until len) {
            val rv = r.getOrElse(i) { 0 }
            val cv = c.getOrElse(i) { 0 }
            if (rv != cv) return rv > cv
        }
        return false
    }

    private fun parseParts(v: String): List<Int> =
        v.trim().removePrefix("v").removePrefix("V")
            .split('.', '-', '_')
            .mapNotNull { it.takeWhile(Char::isDigit).toIntOrNull() }

    suspend fun checkForUpdate(context: Context): RemoteUpdateInfo? = withContext(Dispatchers.IO) {
        try {
            val curVersion = runCatching {
                context.packageManager.getPackageInfo(context.packageName, 0).versionName.orEmpty()
            }.getOrDefault(BuildConfig.VERSION_NAME)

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

            val edition = BuildConfig.EDITION.lowercase()
            val arr = org.json.JSONArray(body)
            for (i in 0 until arr.length()) {
                val rel = arr.getJSONObject(i)
                val tag = rel.optString("tag_name", "")
                if (!tag.startsWith("air-v", ignoreCase = true) && !tag.startsWith("remote-v", ignoreCase = true)) continue
                val remoteVer = tag.removePrefix("air-v").removePrefix("AIR-V")
                    .removePrefix("remote-v").removePrefix("REMOTE-V").trim()
                if (remoteVer.isEmpty() || !isNewerVersion(remoteVer, curVersion)) return@withContext null
                val assets = rel.optJSONArray("assets") ?: continue
                var preferredUrl = ""
                var fallbackUrl = ""
                for (j in 0 until assets.length()) {
                    val asset = assets.getJSONObject(j)
                    val name = asset.optString("name", "").lowercase()
                    if (!name.endsWith(".apk") || (!name.contains("air") && !name.contains("remote"))) continue
                    val url = asset.optString("browser_download_url", "")
                    if (url.isEmpty()) continue
                    if (name.contains("-$edition") || name.contains("_$edition")) {
                        preferredUrl = url
                        break
                    }
                    if (fallbackUrl.isEmpty()) fallbackUrl = url
                }
                val chosenUrl = preferredUrl.ifEmpty { fallbackUrl }
                if (chosenUrl.isNotEmpty()) {
                    return@withContext RemoteUpdateInfo(
                        versionName = remoteVer,
                        apkUrl = chosenUrl,
                        notes = rel.optString("body", "").take(220)
                    )
                }
            }
            null
        } catch (_: Exception) {
            null
        }
    }
}
