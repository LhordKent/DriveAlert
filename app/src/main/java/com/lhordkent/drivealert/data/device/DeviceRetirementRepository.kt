package com.lhordkent.drivealert.data.device

import org.json.JSONObject

data class RetirementRequest(val deviceId: String, val deviceName: String, val successor: String?, val successorName: String?,
    val registrationId: String = "", val onlineManaged: Boolean = false)
data class RetirementPermit(val id: String, val proof: String) {
    override fun toString(): String = "RetirementPermit(id=$id)"
}
data class RetirementReceipt(val id: String, val proof: String) {
    override fun toString(): String = "RetirementReceipt(id=$id)"
}
data class RetirementResult(val released: Boolean, val isOwner: Boolean, val retired: Boolean)

class DeviceRetirementException(val status: String) : Exception(status)

class DeviceRetirementRepository {
    private val worker = DeviceWorkerClient()

    suspend fun retireOnline(uid: String, request: RetirementRequest) {
        send(uid, request.deviceId, "retire-online", JSONObject().put("successor", request.successor ?: JSONObject.NULL)
            .put("registration", request.registrationId))
    }

    suspend fun claimOnline(uid: String, deviceId: String) {
        send(uid, deviceId, "claim-online", JSONObject())
    }

    suspend fun prepare(uid: String, request: RetirementRequest): RetirementPermit {
        val result = send(uid, request.deviceId, "prepare", JSONObject().put("successor", request.successor ?: JSONObject.NULL))
        return RetirementPermit(result.getString("id"), result.getString("permit"))
    }

    suspend fun complete(uid: String, deviceId: String, receipt: RetirementReceipt): RetirementResult {
        val result = send(uid, deviceId, "complete", receipt.toJson())
        return RetirementResult(result.getString("status") == "RELEASED", result.getBoolean("isOwner"), result.getBoolean("retired"))
    }

    suspend fun claim(uid: String, deviceId: String, receipt: RetirementReceipt) {
        send(uid, deviceId, "claim", receipt.toJson())
    }

    private fun RetirementReceipt.toJson() = JSONObject().put("id", id).put("receipt", proof)

    private suspend fun send(uid: String, deviceId: String, action: String, body: JSONObject): JSONObject =
        worker.request(uid, "/v1/device-retirement", body.put("deviceId", deviceId).put("action", action),
            "RETIREMENT_UNAVAILABLE", ::DeviceRetirementException)
}
