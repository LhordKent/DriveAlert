package com.lhordkent.drivealert.data.profile

import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.SetOptions
import com.lhordkent.drivealert.data.connection.ConnectionCode
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.tasks.await

interface UserProfileRepository {
    fun observe(uid: String): Flow<UserProfile?>
    suspend fun create(profile: NewUserProfile)
    suspend fun ensureProfile(uid: String, displayName: String, email: String): String
    suspend fun selectRole(uid: String, selectedRole: UserRole): UserRole
    suspend fun update(uid: String, profile: UserProfileUpdate)
}

class FirestoreUserProfileRepository(
    private val firestore: FirebaseFirestore,
) : UserProfileRepository {
    private val users = firestore.collection(USERS_COLLECTION)

    override fun observe(uid: String): Flow<UserProfile?> = callbackFlow {
        val registration = users.document(uid).addSnapshotListener { snapshot, error ->
            if (error != null) {
                close(error)
            } else {
                trySend(snapshot?.takeIf(DocumentSnapshot::exists)?.toProfile())
            }
        }
        awaitClose { registration.remove() }
    }

    override suspend fun create(profile: NewUserProfile) {
        val values = mutableMapOf<String, Any?>(
            "uid" to profile.uid,
            "firstName" to profile.firstName,
            "lastName" to profile.lastName,
            "email" to profile.email,
            "accountStatus" to AccountStatus.ACTIVE.name,
            "registeredAt" to FieldValue.serverTimestamp(),
            "deactivatedAt" to null,
        )
        profile.middleName?.takeIf(String::isNotBlank)?.let { values["middleName"] = it }
        profile.suffix?.trim()?.takeIf(String::isNotBlank)?.let { values["suffix"] = it }
        profile.phoneNumber?.takeIf(String::isNotBlank)?.let { values["phoneNumber"] = it }
        firestore.runTransaction { transaction ->
            val reference = users.document(profile.uid)
            if (!transaction.get(reference).exists()) transaction.set(reference, values)
        }.await()
        ensureProfile(profile.uid, formatProfileName(profile.firstName, profile.middleName, profile.lastName, profile.suffix), profile.email)
    }

    override suspend fun ensureProfile(uid: String, displayName: String, email: String): String {
        repeat(MAX_CODE_ATTEMPTS) {
            val proposedCode = ConnectionCode.generate()
            try {
                return firestore.runTransaction { transaction ->
                    val userReference = users.document(uid)
                    val userSnapshot = transaction.get(userReference)
                    val draft = if (userSnapshot.exists()) null else {
                        transaction.get(firestore.collection("pendingRegistrations").document(uid))
                            .takeIf(DocumentSnapshot::exists)
                    }
                    val existingCode = userSnapshot.getString("connectionCode")
                        ?.let(ConnectionCode::normalize)
                        ?.takeIf(ConnectionCode::isValid)
                    val code = existingCode ?: proposedCode
                    val codeReference = firestore.collection(CONNECTION_CODES_COLLECTION).document(code)
                    val codeSnapshot = transaction.get(codeReference)
                    check(!codeSnapshot.exists() || codeSnapshot.getString("ownerUserId") == uid) {
                        CODE_COLLISION_MESSAGE
                    }

                    val fallbackName = displayName.trim().ifBlank {
                        email.substringBefore('@').replace('.', ' ').replaceFirstChar(Char::uppercase)
                    }
                    val profileValues = mutableMapOf<String, Any?>(
                        "uid" to uid,
                        "email" to email.trim().lowercase(),
                        "connectionCode" to code,
                    )
                    if (!userSnapshot.exists()) {
                        profileValues["accountStatus"] = AccountStatus.ACTIVE.name
                        profileValues["firstName"] = fallbackName
                        profileValues["lastName"] = ""
                        profileValues["registeredAt"] = FieldValue.serverTimestamp()
                        profileValues["deactivatedAt"] = null
                        if (draft != null) {
                            profileValues["firstName"] = draft.getString("firstName").orEmpty()
                            profileValues["lastName"] = draft.getString("lastName").orEmpty()
                            profileValues["phoneNumber"] = draft.getString("phoneNumber").orEmpty()
                            draft.getString("middleName")?.takeIf(String::isNotBlank)?.let { profileValues["middleName"] = it }
                            draft.getString("suffix")?.takeIf(String::isNotBlank)?.let { profileValues["suffix"] = it }
                            profileValues["userRole"] = UserRole.TRUSTED_CONTACT.name
                        }
                    }
                    transaction.set(userReference, profileValues, SetOptions.merge())
                    val codeValues = mutableMapOf<String, Any?>(
                        "ownerUserId" to uid,
                        "displayName" to (draft ?: userSnapshot).toDisplayName().ifBlank { fallbackName },
                        "active" to true,
                    )
                    if (!codeSnapshot.exists()) codeValues["createdAt"] = FieldValue.serverTimestamp()
                    transaction.set(codeReference, codeValues, SetOptions.merge())
                    if (draft != null) transaction.delete(draft.reference)
                    code
                }.await()
            } catch (error: IllegalStateException) {
                if (error.message != CODE_COLLISION_MESSAGE) throw error
            }
        }
        error("A unique connection code could not be created. Please try again.")
    }

    override suspend fun selectRole(uid: String, selectedRole: UserRole): UserRole {
        require(selectedRole != UserRole.BOTH) { "BOTH is derived after both capabilities are used." }
        return firestore.runTransaction { transaction ->
            val reference = users.document(uid)
            val current = transaction.get(reference).getString("userRole")?.let(UserRole::valueOf)
            val next = when {
                current == null -> selectedRole
                current == selectedRole -> current
                else -> UserRole.BOTH
            }
            transaction.set(reference, mapOf("uid" to uid, "userRole" to next.name), SetOptions.merge())
            next
        }.await()
    }

    override suspend fun update(uid: String, profile: UserProfileUpdate) {
        val firstName = profile.firstName.trim()
        val middleName = profile.middleName.orEmpty().trim()
        val lastName = profile.lastName.trim()
        val phoneNumber = profile.phoneNumber.orEmpty().trim()
        val suffix = profile.suffix?.trim()
        require(firstName.isNotBlank()) { "First name is required." }
        require(lastName.isNotBlank()) { "Last name is required." }

        firestore.runTransaction { transaction ->
            val userReference = users.document(uid)
            val userSnapshot = transaction.get(userReference)
            check(userSnapshot.exists()) { "Your DriveAlert profile could not be found." }

            val connectionCode = userSnapshot.getString("connectionCode").orEmpty()
            val codeReference = connectionCode.takeIf(String::isNotBlank)?.let {
                firestore.collection(CONNECTION_CODES_COLLECTION).document(it)
            }
            val codeSnapshot = codeReference?.let(transaction::get)

            transaction.update(
                userReference,
                buildMap<String, Any> {
                    put("firstName", firstName)
                    put("middleName", middleName)
                    put("lastName", lastName)
                    put("phoneNumber", phoneNumber)
                    if (suffix != null) {
                        put("suffix", if (suffix.isEmpty()) FieldValue.delete() else suffix)
                    }
                },
            )
            if (codeReference != null && codeSnapshot?.exists() == true) {
                val displayName = formatProfileName(firstName, middleName, lastName, suffix ?: userSnapshot.getString("suffix"))
                transaction.update(codeReference, "displayName", displayName)
            }
        }.await()
    }

    private fun DocumentSnapshot.toProfile(): UserProfile = UserProfile(
        uid = getString("uid") ?: id,
        firstName = getString("firstName").orEmpty(),
        middleName = getString("middleName"),
        lastName = getString("lastName").orEmpty(),
        email = getString("email").orEmpty(),
        phoneNumber = getString("phoneNumber"),
        userRole = getString("userRole")?.let(UserRole::valueOf),
        accountStatus = getString("accountStatus")?.let(AccountStatus::valueOf) ?: AccountStatus.ACTIVE,
        registeredAtEpochMillis = getTimestamp("registeredAt")?.toEpochMillis(),
        deactivatedAtEpochMillis = getTimestamp("deactivatedAt")?.toEpochMillis(),
        connectionCode = getString("connectionCode").orEmpty(),
        suffix = getString("suffix"),
    )

    private fun DocumentSnapshot.toDisplayName(): String =
        formatProfileName(getString("firstName").orEmpty(), getString("middleName"), getString("lastName").orEmpty(), getString("suffix"))

    private fun Timestamp.toEpochMillis(): Long = seconds * 1_000L + nanoseconds / 1_000_000L

    companion object {
        const val USERS_COLLECTION = "users"
        const val CONNECTION_CODES_COLLECTION = "connectionCodes"
        private const val MAX_CODE_ATTEMPTS = 5
        private const val CODE_COLLISION_MESSAGE = "connection-code-collision"
    }
}
