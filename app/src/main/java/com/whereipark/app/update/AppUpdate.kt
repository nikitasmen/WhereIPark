package com.whereipark.app.update

import java.net.HttpURLConnection
import java.net.URL
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject

data class AppUpdate(val version: String, val apkUrl: String)

private const val LATEST_RELEASE_URL = "https://api.github.com/repos/nikitasmen/WhereIpark/releases/latest"

/** Latest GitHub release if it is newer than [currentVersion] and has an APK; null otherwise or when offline. */
suspend fun fetchAppUpdate(currentVersion: String): AppUpdate? = withContext(Dispatchers.IO) {
    runCatching {
        val connection = URL(LATEST_RELEASE_URL).openConnection() as HttpURLConnection
        try {
            connection.connectTimeout = 10_000
            connection.readTimeout = 10_000
            connection.setRequestProperty("Accept", "application/vnd.github+json")
            if (connection.responseCode != HttpURLConnection.HTTP_OK) return@runCatching null
            val release = JSONObject(connection.inputStream.bufferedReader().use { it.readText() })
            val version = release.getString("tag_name").removePrefix("v")
            if (!isNewerVersion(version, currentVersion)) return@runCatching null
            val assets = release.getJSONArray("assets")
            (0 until assets.length()).map(assets::getJSONObject)
                .firstOrNull { it.getString("name").endsWith(".apk") }
                ?.let { AppUpdate(version, it.getString("browser_download_url")) }
        } finally {
            connection.disconnect()
        }
    }.getOrNull()
}

/** Dotted numeric compare: "1.10" > "1.9". Non-numeric parts count as 0. */
internal fun isNewerVersion(candidate: String, current: String): Boolean {
    val a = candidate.split('.').map { it.toIntOrNull() ?: 0 }
    val b = current.split('.').map { it.toIntOrNull() ?: 0 }
    for (i in 0 until maxOf(a.size, b.size)) {
        val x = a.getOrElse(i) { 0 }
        val y = b.getOrElse(i) { 0 }
        if (x != y) return x > y
    }
    return false
}
