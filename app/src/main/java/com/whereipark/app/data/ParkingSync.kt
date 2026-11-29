package com.whereipark.app.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.whereipark.app.BuildConfig
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import org.json.JSONObject

private val Context.syncAuthStore by preferencesDataStore(name = "sync_auth")

class NotSignedInException : IOException("Not signed in to the park server")

/** Talks to the Pi's park/server.py. Newest savedAtMillis wins. */
class ParkingSync(private val baseUrl: String, private val auth: DataStore<Preferences>) {

    val isSignedIn: Flow<Boolean> = auth.data.map { it[TOKEN] != null }

    /**
     * Sign-in step 1: open this in the browser. After Google SSO the page hands a one-time code
     * back through whereipark://auth. The verifier stays here, so a stolen code is useless (PKCE).
     */
    suspend fun loginUrl(deviceName: String): String {
        val verifier = Base64.getUrlEncoder().withoutPadding().encodeToString(ByteArray(32).also(SecureRandom()::nextBytes))
        auth.edit { it[VERIFIER] = verifier } // persisted: the process may die while the browser is open
        return "${baseUrl.trimEnd('/')}/login?challenge=${sha256(verifier)}&device=${URLEncoder.encode(deviceName, "UTF-8")}"
    }

    /** Sign-in step 2: trade the code + verifier for this device's token. */
    suspend fun completeLogin(code: String) {
        val verifier = auth.data.first()[VERIFIER] ?: throw IOException("No sign-in in progress")
        val body = JSONObject().put("code", code).put("verifier", verifier).toString()
        val token = request("POST", "/token", body, token = null) { JSONObject(it).getString("token") }
        auth.edit {
            it[TOKEN] = token
            it.remove(VERIFIER)
        }
    }

    suspend fun fetchAll(): List<ParkingSpot> = authed("GET", "/spots") { body ->
        val json = JSONObject(body)
        json.keys().asSequence().map { json.getJSONObject(it).toSpot() }.toList()
    }

    suspend fun push(spot: ParkingSpot) = authed("PUT", "/spots/${spot.id}", spot.toJson().toString()) {}

    suspend fun delete(id: String) = authed("DELETE", "/spots/$id") {}

    /** Two-way: pulls newer spots into [store], pushes newer local ones (also retries failed uploads). */
    // ponytail: a vehicle deleted while offline comes back on next sync; add tombstones if that bites.
    suspend fun sync(store: ParkingStore) {
        val (toSave, toUpload) = merge(store.vehicles.first(), fetchAll())
        toSave.forEach { store.save(it, activate = false) }
        toUpload.forEach { push(it) }
    }

    private suspend fun <T> authed(method: String, path: String, body: String? = null, parse: (String) -> T): T {
        val token = auth.data.first()[TOKEN] ?: throw NotSignedInException()
        return request(method, path, body, token, parse)
    }

    private suspend fun <T> request(method: String, path: String, body: String?, token: String?, parse: (String) -> T): T =
        withContext(Dispatchers.IO) {
            val conn = URL(baseUrl.trimEnd('/') + path).openConnection() as HttpURLConnection
            try {
                conn.requestMethod = method
                conn.connectTimeout = TIMEOUT_MILLIS
                conn.readTimeout = TIMEOUT_MILLIS
                token?.let { conn.setRequestProperty("Authorization", "Bearer $it") }
                if (body != null) {
                    conn.doOutput = true
                    conn.setRequestProperty("Content-Type", "application/json")
                    conn.outputStream.use { it.write(body.toByteArray()) }
                }
                val code = conn.responseCode
                if (code == HttpURLConnection.HTTP_UNAUTHORIZED && token != null) {
                    auth.edit { it.remove(TOKEN) } // expired or revoked: the UI now offers sign-in again
                    throw NotSignedInException()
                }
                if (code !in 200..299) throw IOException("Park server answered HTTP $code")
                parse(conn.inputStream.bufferedReader().use { it.readText() })
            } finally {
                conn.disconnect()
            }
        }

    companion object {
        private const val TIMEOUT_MILLIS = 10_000
        private val TOKEN = stringPreferencesKey("token")
        private val VERIFIER = stringPreferencesKey("verifier")

        /** Null when local.properties has no park.serverUrl: the app stays local-only. */
        fun create(context: Context): ParkingSync? =
            BuildConfig.PARK_SERVER_URL.takeIf { it.isNotBlank() }
                ?.let { ParkingSync(it, context.applicationContext.syncAuthStore) }

        /** Returns (save locally, upload). */
        fun merge(local: List<ParkingSpot>, remote: List<ParkingSpot>): Pair<List<ParkingSpot>, List<ParkingSpot>> {
            val localById = local.associateBy { it.id }
            val remoteById = remote.associateBy { it.id }
            val pull = remote.filter { r -> localById[r.id].let { it == null || r.savedAtMillis > it.savedAtMillis } }
            val push = local.filter { l -> remoteById[l.id].let { it == null || l.savedAtMillis > it.savedAtMillis } }
            return pull to push
        }

        private fun sha256(text: String): String = Base64.getUrlEncoder().withoutPadding()
            .encodeToString(MessageDigest.getInstance("SHA-256").digest(text.toByteArray()))

        private fun ParkingSpot.toJson() = JSONObject().apply {
            put("id", id)
            put("name", name)
            put("lat", lat)
            put("lng", lng)
            put("savedAtMillis", savedAtMillis)
            put("accuracyMeters", accuracyMeters?.toDouble() ?: JSONObject.NULL)
            put("notes", notes ?: JSONObject.NULL)
        }

        private fun JSONObject.toSpot() = ParkingSpot(
            id = getString("id"),
            name = getString("name"),
            lat = getDouble("lat"),
            lng = getDouble("lng"),
            accuracyMeters = if (isNull("accuracyMeters")) null else getDouble("accuracyMeters").toFloat(),
            savedAtMillis = getLong("savedAtMillis"),
            notes = if (isNull("notes")) null else getString("notes")
        )
    }
}
