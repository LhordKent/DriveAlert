package com.lhordkent.drivealert.data.device

import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.Source
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException

enum class DeviceRegistration { NEW, REGISTERED, RELEASED_ONLINE }

class DeviceAccessRepository(
    private val firestore: FirebaseFirestore,
    private val dao: DeviceAccessDao,
    private val credentials: com.lhordkent.drivealert.device.DeviceCredentialStore,
    private val currentUid: () -> String? = { FirebaseAuth.getInstance().currentUser?.uid },
) : DeviceAccessPolicy {
    private val suspended = java.util.concurrent.ConcurrentHashMap.newKeySet<String>()
    private val cacheLock = Mutex()
    private fun requireUser(uid: String) = check(currentUid() == uid) { "The signed-in account changed. Try again." }

    fun observe(uid: String): Flow<List<DeviceAccessGrant>> = dao.observe(uid)

    override suspend fun allowed(uid: String, deviceId: String): Boolean {
        if (currentUid() != uid || uid in suspended || DeviceIdentity.canonical(deviceId) != deviceId) return false
        val grant = dao.get(uid, deviceId)
        val credential = credentials.load(uid, deviceId) ?: return false
        return currentUid() == uid && uid !in suspended && grant?.allowed == true &&
            if (grant.status == "OWNER") credential.owner || credential.delegatedPrimary
            else !credential.owner && !credential.delegatedPrimary && credential.serial == grant.revision - 1
    }

    suspend fun allowedOffline(uid: String, deviceId: String): Boolean {
        val credential = credentials.load(uid, deviceId) ?: return false
        // Cloud-only transfers issue account IDs scoped to their registration.
        // Their previous credentials are not invalidated on the camera.
        return credential.accountId == com.lhordkent.drivealert.device.DeviceCredentialCrypto.accountId(uid) && allowed(uid, deviceId)
    }

    override suspend fun allowedForConnection(uid: String, deviceId: String): Boolean =
        allowedOffline(uid, deviceId) || allowedOnline(uid, deviceId)

    private suspend fun allowedOnline(uid: String, deviceId: String): Boolean = try {
        refresh(uid)
        allowed(uid, deviceId)
    } catch (_: TimeoutCancellationException) {
        false
    } catch (error: CancellationException) {
        throw error
    } catch (_: Exception) {
        false
    }

    private suspend fun save(uid: String, grant: DeviceAccessGrant) {
        requireUser(uid)
        dao.saveVerified(grant)
    }

    suspend fun refresh(uid: String): DeviceAccessOverview = cacheLock.withLock { refreshLocked(uid) }

    suspend fun forgetOwnership(uid: String, deviceId: String) = cacheLock.withLock {
        requireUser(uid)
        if (dao.get(uid, deviceId)?.status == "OWNER") {
            credentials.forgetAuthorization(uid, deviceId)
            dao.removeOwnership(uid, deviceId)
        }
    }

    private suspend fun refreshLocked(uid: String): DeviceAccessOverview = online(uid) {
        // Explicit server reads cannot grant access from pending writes or stale disk cache.
        val owned = firestore.collection("deviceOwnership").whereEqualTo("ownerUserId", uid).get(Source.SERVER).await()
        val incoming = firestore.collection("deviceDriverAccess").whereEqualTo("driverUserId", uid).get(Source.SERVER).await()
        val managed = firestore.collection("deviceDriverAccess").whereEqualTo("ownerUserId", uid).get(Source.SERVER).await()
        check(listOf(owned, incoming, managed).all { !it.metadata.hasPendingWrites() && !it.metadata.isFromCache }) {
            "Wait for the sharing service to confirm device access, then retry."
        }
        requireUser(uid)
        val owners = owned.documents.map {
            DeviceOwnership(it.id, uid, it.getString("displayName") ?: "DriveAlert device", it.getString("registrationId").orEmpty(),
                it.getString("retirementId"), it.getString("retirementSuccessor"), it.getBoolean("onlineManaged") == true)
        }
        val ownerIds = owners.mapTo(mutableSetOf()) { it.deviceId }
        val received = incoming.documents.map(::membership).filterNot { it.deviceId in ownerIds }
        for (cached in dao.all(uid)) {
            if (cached.status == "OWNER" && cached.deviceId !in ownerIds) {
                credentials.forgetAuthorization(uid, cached.deviceId)
                dao.removeOwnership(uid, cached.deviceId)
            }
        }
        // Cache secrets before granting offline access. Recipients cannot read pending credentials.
        owners.forEach {
            val current = credentials.load(uid, it.deviceId)
            if (current == null || (!current.owner && !current.delegatedPrimary) || current.registrationId != it.registrationId) {
                loadCredential(uid, it.deviceId)
            }
        }
        received.filter { it.status == "ACTIVE" }.forEach {
            val current = credentials.load(uid, it.deviceId)
            if (current == null || current.owner || current.delegatedPrimary || current.serial != it.revision - 1) loadCredential(uid, it.deviceId)
        }
        for (member in managed.documents) {
            val status = member.getString("status")
            val revision = requireNotNull(member.getLong("revision"))
            val serial = revision - when (status) { "PENDING" -> 0; "REMOVING", "REMOVED", "LEFT" -> 2; else -> 1 }
            val floor = if (status in listOf("PENDING", "ACTIVE")) serial - 1 else serial
            credentials.setRevocation(uid, requireNotNull(member.getString("deviceId")),
                com.lhordkent.drivealert.device.DeviceCredentialCrypto.accountId(requireNotNull(member.getString("driverUserId"))), floor.coerceAtLeast(0))
        }
        owners.forEach {
            requireUser(uid)
            dao.saveOwnership(DeviceAccessGrant(uid, it.deviceId, uid, it.displayName, "OWNER", 1, System.currentTimeMillis()))
        }
        received.forEach { save(uid, DeviceAccessGrant(uid, it.deviceId, it.ownerUserId, it.deviceDisplayName, it.status, it.revision, System.currentTimeMillis())) }
        suspended.remove(uid)
        DeviceAccessOverview(owners, received, managed.documents.map(::membership))
    }

    suspend fun registration(uid: String, id: String): DeviceRegistration = online(uid) {
        require(DeviceIdentity.canonical(id) == id)
        val marker = firestore.collection("devices").document(id).get(Source.SERVER).await()
        check(!marker.metadata.isFromCache && !marker.metadata.hasPendingWrites())
        when {
            marker.getBoolean("onlineRelease") == true -> DeviceRegistration.RELEASED_ONLINE
            marker.exists() -> DeviceRegistration.REGISTERED
            else -> DeviceRegistration.NEW
        }
    }

    suspend fun claim(uid: String, id: String, label: String) = online(uid) {
        require(DeviceIdentity.canonical(id) == id)
        val marker = firestore.collection("devices").document(id)
        val ownership = firestore.collection("deviceOwnership").document(id)
        val ownerSecret = com.lhordkent.drivealert.device.DeviceCredential(id,
            com.lhordkent.drivealert.device.DeviceCredentialCrypto.accountId(uid), com.lhordkent.drivealert.device.DeviceCredentialCrypto.randomSecret(), true)
        firestore.runTransaction { tx ->
            val existing = tx.get(marker)
            if (existing.exists()) {
                check(tx.get(ownership).getString("ownerUserId") == uid) { "This device is registered to another account." }
            } else {
                tx.set(marker, mapOf("deviceId" to id, "claimed" to true, "createdAt" to FieldValue.serverTimestamp(), "schemaVersion" to 1))
                tx.set(ownership, mapOf("deviceId" to id, "ownerUserId" to uid, "displayName" to label.take(80), "createdAt" to FieldValue.serverTimestamp(), "schemaVersion" to 1))
                tx.set(firestore.collection("deviceCredentials").document("${id}__$uid"), credentialValues(ownerSecret, uid, uid))
            }
        }.await()
        requireUser(uid)
        refresh(uid)
    }

    suspend fun transition(uid: String, id: String, next: String, expectedRevision: Long? = null) = online(uid) {
        require(next in listOf("ACTIVE", "DECLINED", "CANCELLED", "REMOVING", "REMOVED", "LEFT"))
        val ref = firestore.collection("deviceDriverAccess").document(id)
        firestore.runTransaction { tx ->
            val current = tx.get(ref)
            val status = current.getString("status")
            check(current.getString("ownerUserId") == uid || current.getString("driverUserId") == uid)
            val revision = requireNotNull(current.getLong("revision"))
            if (expectedRevision != null) {
                check(revision == expectedRevision || (status == next && revision == expectedRevision + 1)) {
                    "Driver access changed. Refresh and try again."
                }
            }
            if (status != next) {
                val owner = current.getString("ownerUserId") == uid
                val valid = if (owner) {
                    when (status) {
                        "PENDING" -> next in listOf("ACTIVE", "CANCELLED")
                        "ACTIVE" -> next == "REMOVING" || (next == "REMOVED" && expectedRevision == null)
                        "REMOVING" -> next == "REMOVED" && expectedRevision == revision
                        else -> false
                    }
                } else (status == "PENDING" && next == "DECLINED") || (status == "ACTIVE" && next == "LEFT") || (status == "PENDING" && next == "ACTIVE")
                check(valid) { "This invitation changed. Refresh and try again." }
                tx.update(ref, mapOf("status" to next, "revision" to (revision + 1),
                    (if (next == "ACTIVE") "acceptedAt" else "endedAt") to FieldValue.serverTimestamp()))
            }
        }.await()
        refresh(uid)
    }

    suspend fun mapLegacy(uid: String, legacyId: String, canonicalId: String) {
        requireUser(uid)
        dao.mapIdentity(DeviceIdentityMapping(uid, legacyId, canonicalId))
    }

    private suspend fun loadCredential(uid: String, deviceId: String): com.lhordkent.drivealert.device.DeviceCredential {
        val doc = firestore.collection("deviceCredentials").document("${deviceId}__$uid").get(Source.SERVER).await()
        check(!doc.metadata.hasPendingWrites() && !doc.metadata.isFromCache)
        check(doc.exists()) { "Device authorization is not ready. Ask the primary driver to send a new invitation." }
        val primary = doc.getString("kind") == "OWNER"
        val hardwareOwner = primary && doc.getBoolean("hardwareOwner") != false
        val registration = doc.getString("registrationId").orEmpty()
        val secret = com.lhordkent.drivealert.device.DeviceCredential(deviceId, requireNotNull(doc.getString("accountId")),
            requireNotNull(doc.getString("secret")), hardwareOwner, requireNotNull(doc.getLong("serial")),
            doc.getString("certificate").orEmpty(), registration, delegatedPrimary = primary && !hardwareOwner)
        requireUser(uid)
        val account = if (doc.getBoolean("scopedAccount") == true) "$uid/$registration" else uid
        check(doc.getString("driverUserId") == uid && secret.accountId == com.lhordkent.drivealert.device.DeviceCredentialCrypto.accountId(account))
        if (credentials.load(uid, deviceId) != secret) credentials.clearSession(uid, deviceId)
        credentials.save(uid, secret)
        return secret
    }

    private fun credentialValues(secret: com.lhordkent.drivealert.device.DeviceCredential, ownerUid: String, driverUid: String): Map<String, Any> = mapOf(
        "deviceId" to secret.deviceId, "ownerUserId" to ownerUid, "driverUserId" to driverUid, "accountId" to secret.accountId,
        "secret" to secret.secret, "kind" to if (secret.owner) "OWNER" else "DRIVER", "serial" to secret.serial,
        "certificate" to secret.certificate, "createdAt" to FieldValue.serverTimestamp())

    private suspend fun <T> online(uid: String, action: suspend () -> T): T {
        requireUser(uid)
        try {
            return withTimeout(12_000) { action().also { requireUser(uid) } }
        } catch (error: FirebaseFirestoreException) {
            if (error.code in listOf(FirebaseFirestoreException.Code.PERMISSION_DENIED, FirebaseFirestoreException.Code.UNAUTHENTICATED)) suspended.add(uid)
            throw error
        }
    }

    private fun membership(doc: DocumentSnapshot) = DeviceDriverMembership(doc.id,
        requireNotNull(doc.getString("deviceId")), requireNotNull(doc.getString("ownerUserId")),
        requireNotNull(doc.getString("driverUserId")), doc.getString("driverDisplayName").orEmpty(),
        doc.getString("deviceDisplayName").orEmpty(), requireNotNull(doc.getString("status")), requireNotNull(doc.getLong("revision")), doc.getString("ownerDisplayName") ?: "Primary driver")
}
