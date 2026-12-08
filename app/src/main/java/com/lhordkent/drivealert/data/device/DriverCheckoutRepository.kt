package com.lhordkent.drivealert.data.device

import android.net.Uri
import com.google.firebase.auth.FirebaseAuth
import com.lhordkent.drivealert.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

enum class DriverCheckoutStatus {
    VERIFYING, PENDING, SUCCEEDED, NEEDS_ATTENTION, FAILED, CANCELLED, EXPIRED
}

data class DriverCheckout(
    val id: String,
    val deviceId: String,
    val driverName: String,
    val status: DriverCheckoutStatus,
    val browserUrl: String?,
) {
    val isOpen get() = status == DriverCheckoutStatus.VERIFYING || status == DriverCheckoutStatus.PENDING
}

class DriverCheckoutException(val status: String) : Exception(status)

class DriverCheckoutRepository(
    auth: FirebaseAuth = FirebaseAuth.getInstance(),
    baseUrl: String = BuildConfig.NOTIFICATION_WORKER_URL,
) {
    private val worker = DeviceWorkerClient(auth, baseUrl)
    suspend fun start(uid: String, deviceId: String, matchId: String?, code: String?): DriverCheckout {
        val body = JSONObject().put("deviceId", deviceId)
        if (matchId != null) body.put("matchId", matchId) else body.put("connectionCode", requireNotNull(code))
        return request(uid, "", body).getJSONObject("order").toCheckout()
    }

    suspend fun status(uid: String, orderId: String): DriverCheckout =
        request(uid, "?orderId=${Uri.encode(orderId)}").getJSONObject("order").toCheckout()

    suspend fun list(uid: String, deviceId: String): List<DriverCheckout> {
        val rows = request(uid, "?deviceId=${Uri.encode(deviceId)}").getJSONArray("orders")
        return List(rows.length()) { rows.getJSONObject(it).toCheckout() }
    }

    private suspend fun request(uid: String, query: String, body: JSONObject? = null): JSONObject =
        worker.request(uid, "/v1/device-checkouts$query", body, "SANDBOX_CHECKOUT_UNAVAILABLE", ::DriverCheckoutException)

    private fun JSONObject.toCheckout(): DriverCheckout {
        val url = optString("url").takeIf { raw ->
            val uri = Uri.parse(raw)
            uri.scheme == "https" &&
                uri.encodedAuthority in setOf("payments-web-sandbox.maya.ph", "payments-web-sandbox.paymaya.com")
        }
        return DriverCheckout(getString("id"), getString("deviceId"), getString("driverName"),
            DriverCheckoutStatus.valueOf(getString("status")), url)
    }
}

internal class DeviceWorkerClient(
    private val auth: FirebaseAuth = FirebaseAuth.getInstance(),
    private val baseUrl: String = BuildConfig.NOTIFICATION_WORKER_URL,
) {
    suspend fun request(uid: String, path: String, body: JSONObject?, unavailable: String, failure: (String) -> Exception): JSONObject {
        if (baseUrl.isBlank()) throw failure(unavailable)
        val user = auth.currentUser?.takeIf { it.uid == uid } ?: throw failure("AUTH_REQUIRED")
        val token = user.getIdToken(false).await().token ?: throw failure("AUTH_REQUIRED")
        var (status, json) = send(path, token, body)
        if (status == 401 && auth.currentUser?.uid == uid) {
            val refreshed = user.getIdToken(true).await().token ?: throw failure("AUTH_REQUIRED")
            val response = send(path, refreshed, body)
            status = response.first
            json = response.second
        }
        if (auth.currentUser?.uid != uid) throw failure("AUTH_REQUIRED")
        if (status != 200) throw failure(json.optString("status", unavailable))
        return json
    }

    private suspend fun send(path: String, token: String, body: JSONObject?): Pair<Int, JSONObject> = withContext(Dispatchers.IO) {
        val endpoint = URL("${baseUrl.trimEnd('/')}$path")
        val connection = endpoint.openConnection() as HttpURLConnection
        try {
            connection.requestMethod = if (body == null) "GET" else "POST"
            connection.connectTimeout = 5_000
            connection.readTimeout = 15_000
            connection.instanceFollowRedirects = false
            connection.setRequestProperty("Authorization", "Bearer $token")
            if (body != null) {
                val bytes = body.toString().toByteArray(Charsets.UTF_8)
                connection.doOutput = true
                connection.setRequestProperty("Content-Type", "application/json")
                connection.setFixedLengthStreamingMode(bytes.size)
                connection.outputStream.use { it.write(bytes) }
            }
            val status = connection.responseCode
            val stream = if (status == 200) connection.inputStream else connection.errorStream
            val content = stream?.bufferedReader()?.use { it.readText() }.orEmpty()
            status to (if (content.isBlank()) JSONObject() else runCatching { JSONObject(content) }.getOrDefault(JSONObject()))
        } finally {
            connection.disconnect()
        }
    }

}
