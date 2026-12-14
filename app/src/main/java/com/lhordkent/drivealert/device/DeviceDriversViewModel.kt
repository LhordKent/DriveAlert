package com.lhordkent.drivealert.device

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.lhordkent.drivealert.DriveAlertApplication
import com.lhordkent.drivealert.data.connection.ConnectionCodeTarget
import com.lhordkent.drivealert.data.connection.DeviceDriverDetails
import com.lhordkent.drivealert.data.device.DriverCheckout
import com.lhordkent.drivealert.data.device.DriverCheckoutException
import com.lhordkent.drivealert.data.device.DriverCheckoutRepository
import com.lhordkent.drivealert.data.device.DriverCheckoutStatus
import com.lhordkent.drivealert.data.connection.TrustedContactEmailException
import com.lhordkent.drivealert.data.connection.TrustedContactEmailMatch
import com.lhordkent.drivealert.data.device.DeviceAccessOverview
import com.lhordkent.drivealert.data.device.DeviceAccessGrant
import com.lhordkent.drivealert.data.device.DeviceRetirementException
import com.lhordkent.drivealert.data.device.DeviceRetirementRepository
import com.lhordkent.drivealert.data.device.RetirementRequest
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

sealed interface DeviceDriverInviteTarget {
    val displayName: String

    data class ByEmail(val match: TrustedContactEmailMatch) : DeviceDriverInviteTarget {
        override val displayName get() = match.displayName
    }

    data class ByCode(val match: ConnectionCodeTarget) : DeviceDriverInviteTarget {
        override val displayName get() = match.displayName
    }
}

data class DeviceDriversState(
    val overview: DeviceAccessOverview = DeviceAccessOverview(),
    val grants: List<DeviceAccessGrant> = emptyList(),
    val selectedDeviceId: String? = null,
    val inviteInput: String = "",
    val inviteByEmail: Boolean = true,
    val inviteLookupError: String? = null,
    val target: DeviceDriverInviteTarget? = null,
    val checkouts: List<DriverCheckout> = emptyList(),
    val checkoutUrlToOpen: String? = null,
    val busy: Boolean = false,
    val error: String? = null,
    val message: String? = null,
)

class DeviceDriversViewModel(application: Application) : AndroidViewModel(application) {
    private val container = (application as DriveAlertApplication).container
    private val repository = container.deviceAccessRepository
    private val checkouts = DriverCheckoutRepository()
    private val retirement = DeviceRetirementRepository()
    private val checkoutPreferences = application.getSharedPreferences("driver_checkout", android.content.Context.MODE_PRIVATE)
    private val mutableState = MutableStateFlow(DeviceDriversState())
    val state = mutableState.asStateFlow()
    private var uid: String? = null
    private var binding: Job? = null
    private var local: Job? = null
    private var action: Job? = null
    private var checkoutRefresh: Job? = null
    private var generation = 0L

    fun bind(userId: String?) {
        if (uid == userId) return
        generation++
        binding?.cancel(); local?.cancel(); action?.cancel(); checkoutRefresh?.cancel()
        uid = userId
        mutableState.value = DeviceDriversState()
        if (userId == null) return
        local = viewModelScope.launch { repository.observe(userId).collect { grants ->
            if (uid == userId) mutableState.update { it.copy(grants = grants) }
        } }
        binding = viewModelScope.launch {
            while (uid == userId) {
                refreshQuietly(userId)
                delay(30_000)
            }
        }
    }

    private suspend fun refreshQuietly(userId: String) {
        try {
            val overview = repository.refresh(userId)
            if (uid == userId) mutableState.update {
                val selected = it.selectedDeviceId?.takeIf { id -> overview.owned.any { owner -> owner.deviceId == id } }
                    ?: overview.owned.firstOrNull()?.deviceId
                val sameDevice = selected == it.selectedDeviceId
                it.copy(
                    overview = overview,
                    selectedDeviceId = selected,
                    target = it.target.takeIf { sameDevice },
                    inviteLookupError = it.inviteLookupError.takeIf { sameDevice },
                )
            }
        } catch (_: kotlinx.coroutines.TimeoutCancellationException) { /* Retry when the periodic loop runs again. */ }
        catch (error: CancellationException) { throw error }
        catch (_: Exception) { /* A background transport failure never erases verified offline access. */ }
    }

    fun refresh() = runAction("Device access refreshed.") { userId ->
        val overview = repository.refresh(userId)
        mutableState.update { state ->
            val selected = state.selectedDeviceId?.takeIf { id -> overview.owned.any { it.deviceId == id } }
            state.copy(overview = overview, selectedDeviceId = selected ?: overview.owned.firstOrNull()?.deviceId)
        }
    }

    fun retireOnline(request: RetirementRequest) = runAction(
        if (request.successor == null) "You retired as primary driver. The camera is available in Device Connection."
        else "You retired as primary driver. The new primary driver can now open Device Connection."
    ) { userId ->
        retirement.retireOnline(userId, request)
        repository.forgetOwnership(userId, request.deviceId)
        val overview = repository.refresh(userId)
        mutableState.update { state ->
            state.copy(overview = overview, target = null,
                selectedDeviceId = overview.owned.firstOrNull()?.deviceId)
        }
    }

    suspend fun loadDeviceDriverDetails(userId: String, accessIds: List<String>): Map<String, DeviceDriverDetails> =
        container.trustedContactEmailDirectory.deviceDriverDetails(userId, accessIds)

    fun selectDevice(id: String) {
        mutableState.update { it.copy(selectedDeviceId = id, target = null, inviteInput = "", inviteLookupError = null, error = null) }
        refreshCheckoutsQuietly()
    }
    fun setInviteInput(value: String) { mutableState.update { it.copy(inviteInput = value, target = null, inviteLookupError = null, error = null, message = null) } }
    fun setInviteByEmail(enabled: Boolean) {
        mutableState.update { it.copy(inviteByEmail = enabled, inviteInput = "", target = null, inviteLookupError = null, error = null, message = null) }
    }
    fun dismissTarget() { if (!state.value.busy) mutableState.update { it.copy(target = null) } }

    fun lookup() = runAction(null) { userId ->
        val current = state.value
        val id = current.selectedDeviceId ?: error("Register a device first.")
        val target = if (current.inviteByEmail) {
            val match = try {
                container.trustedContactEmailDirectory.lookupDeviceDriver(userId, id, current.inviteInput)
            } catch (error: TrustedContactEmailException) {
                if (error.status != "NO_EMAIL_MATCH") throw error
                mutableState.update {
                    if (uid == userId && it.selectedDeviceId == id) {
                        it.copy(target = null, inviteLookupError = deviceAccessError(error))
                    } else it
                }
                return@runAction
            }
            DeviceDriverInviteTarget.ByEmail(match)
        } else {
            val match = container.trustedContactRepository.resolveConnectionCode(current.inviteInput)
                ?: error("No active account was found. Check the connection code.")
            check(match.userId != userId) { "Your primary driver access is already included." }
            check(current.overview.managed.none { it.deviceId == id && it.driverUserId == match.userId && it.status in listOf("PENDING", "ACTIVE", "REMOVING") }) {
                "This driver is already invited or authorized."
            }
            DeviceDriverInviteTarget.ByCode(match)
        }
        mutableState.update { if (it.selectedDeviceId == id) it.copy(target = target) else it }
    }

    fun confirmActivation() = runAction(null) { userId ->
        val current = state.value
        val deviceId = requireNotNull(current.selectedDeviceId)
        val target = requireNotNull(current.target)
        val order = checkouts.start(
            userId, deviceId, (target as? DeviceDriverInviteTarget.ByEmail)?.match?.matchId,
            (target as? DeviceDriverInviteTarget.ByCode)?.match?.normalizedCode,
        )
        checkoutPreferences.edit().putString("$userId/$deviceId", order.id).apply()
        saveCheckout(order)
        mutableState.update { it.copy(target = null, inviteInput = "", checkoutUrlToOpen = order.browserUrl) }
        if (order.status == DriverCheckoutStatus.SUCCEEDED) refreshQuietly(userId)
    }

    fun refreshCheckoutsQuietly() {
        val userId = uid ?: return
        val deviceId = state.value.selectedDeviceId ?: return
        checkoutRefresh?.cancel()
        checkoutRefresh = viewModelScope.launch {
            try {
                val orders = checkouts.list(userId, deviceId)
                if (uid != userId || state.value.selectedDeviceId != deviceId) return@launch
                val previous = checkoutPreferences.getString("$userId/$deviceId", null)
                val latest = orders.firstOrNull { it.id == previous } ?: orders.firstOrNull()
                mutableState.update { current ->
                    val retained = current.checkouts.filter { it.deviceId != deviceId }
                    current.copy(checkouts = retained + orders.filter { it.isOpen || it.id == latest?.id })
                }
                if (latest?.isOpen == true) {
                    val confirmed = checkouts.status(userId, latest.id)
                    if (uid != userId) return@launch
                    saveCheckout(confirmed)
                    if (confirmed.status == DriverCheckoutStatus.SUCCEEDED) refreshQuietly(userId)
                } else if (latest?.status == DriverCheckoutStatus.SUCCEEDED) {
                    refreshQuietly(userId)
                }
            } catch (error: CancellationException) {
                throw error
            } catch (_: Exception) {
                // Routine recovery is best-effort. Explicit checkout actions report errors.
            }
        }
    }

    fun checkCheckout(id: String) = runAction(null) { userId ->
        val order = checkouts.status(userId, id)
        checkoutPreferences.edit().putString("$userId/${order.deviceId}", order.id).apply()
        mutableState.update { it.copy(selectedDeviceId = order.deviceId) }
        saveCheckout(order)
        if (order.status == DriverCheckoutStatus.SUCCEEDED) refreshQuietly(userId)
    }

    private fun saveCheckout(order: DriverCheckout) {
        mutableState.update { current -> current.copy(checkouts = current.checkouts.filterNot { it.id == order.id } + order) }
    }

    fun clearCheckoutUrl() { mutableState.update { it.copy(checkoutUrlToOpen = null) } }
    fun showCheckoutBrowserError() {
        mutableState.update { it.copy(error = "Could not open Maya. Try again.") }
    }

    fun startRemoval(member: com.lhordkent.drivealert.data.device.DeviceDriverMembership) = runAction(null) { userId ->
        val overview = repository.transition(userId, member.id, "REMOVING", member.revision)
        mutableState.update { it.copy(overview = overview) }
    }

    fun transition(id: String, status: String) = runAction(if (status == "ACTIVE") "Driver access activated." else "Device access updated.") { userId ->
        val overview = repository.transition(userId, id, status)
        mutableState.update { it.copy(overview = overview) }
    }

    private fun runAction(success: String?, block: suspend (String) -> Unit) {
        if (state.value.busy) return
        val userId = uid ?: return
        val expected = generation
        mutableState.update { it.copy(busy = true, inviteLookupError = null, error = null, message = null) }
        action = viewModelScope.launch {
            try {
                block(userId)
                if (expected == generation) mutableState.update { it.copy(busy = false, message = success) }
            } catch (error: CancellationException) {
                if (expected == generation) mutableState.update { it.copy(busy = false, error = "The request timed out or was cancelled. Connect to the internet and retry; an existing confirmation will be reused.") }
            } catch (error: Exception) {
                val matchExpired = error is TrustedContactEmailException && error.status == "EMAIL_MATCH_EXPIRED"
                if (expected == generation) mutableState.update {
                        it.copy(busy = false,
                            error = if (error is DeviceRetirementException) deviceRetirementError(error) else deviceAccessError(error),
                            target = it.target.takeUnless { matchExpired })
                }
            }
        }
    }
}

fun deviceAccessError(error: Throwable): String = when (error) {
    is DriverCheckoutException -> when (error.status) {
        "EMAIL_MATCH_EXPIRED" -> "This search expired. Find the driver again."
        "DRIVER_ALREADY_ADDED" -> "This driver is already invited or has access."
        "DRIVER_NOT_FOUND", "DRIVER_NOT_ELIGIBLE" -> "This driver is no longer eligible. Ask them to check their account."
        "PRIMARY_DRIVER_REQUIRED" -> "Only the primary driver can start checkout for this device."
        "RETIREMENT_IN_PROGRESS" -> "Finish retirement before adding another driver."
        "CHECKOUT_NOT_FOUND" -> "This checkout could not be found for your account."
        "SANDBOX_CHECKOUT_PAUSED" -> "New checkouts are temporarily paused. You can still check an existing payment."
        "AUTH_REQUIRED" -> "Sign in again to check or start a payment."
        else -> "The payment service is temporarily unavailable. Try again later."
    }
    is java.io.IOException -> "Could not reach checkout. Check your connection and try again."
    is TrustedContactEmailException -> when (error.status) {
        "INVALID_EMAIL" -> "Enter a valid email address."
        "NO_EMAIL_MATCH" -> "No match found for this email. Check the address or use a connection code."
        "EMAIL_MATCH_EXPIRED" -> "This search expired or the account changed. Search again."
        "EMAIL_SEARCH_LIMIT" -> "Too many searches. Try again in a few minutes."
        "PRIMARY_DRIVER_REQUIRED" -> "Only the primary driver can invite drivers to this device."
        "DRIVER_REQUIRED", "AUTH_REQUIRED", "AUTH_INVALID" -> "Sign in with a verified Driver account to search by email."
        else -> "Email lookup could not be completed. Check your internet connection and try again."
    }
    is com.google.firebase.firestore.FirebaseFirestoreException -> when (error.code) {
        com.google.firebase.firestore.FirebaseFirestoreException.Code.PERMISSION_DENIED -> "Device access could not be verified. Check your account and ask the owner to check access. The sharing service may also need an update."
        com.google.firebase.firestore.FirebaseFirestoreException.Code.UNAUTHENTICATED -> "Sign in again to manage device access."
        else -> "Connect to the internet and try again."
    }
    is kotlinx.coroutines.TimeoutCancellationException -> "Connect to the internet and retry. This operation needs an online confirmation."
    else -> error.message ?: "Device access could not be updated. Try again."
}

internal const val FORMER_PRIMARY_MESSAGE =
    "You retired from this camera. Ask its next primary driver to add you under Driver Management."

fun deviceRetirementError(error: Throwable): String = when (error) {
    is DeviceRetirementException -> when (error.status) {
        "PRIMARY_DRIVER_REQUIRED" -> "Only the current primary driver can retire this device."
        "REMOVAL_PENDING" -> "Finish the pending driver removal before retiring."
        "SUCCESSOR_REQUIRED" -> "An additional driver now has access. Refresh Driver Management and choose a successor."
        "SUCCESSOR_UNAVAILABLE" -> "That driver is no longer eligible. Refresh Driver Management and choose again."
        "RETIREMENT_CHANGED" -> "The device's retirement changed. Refresh Driver Management or reconnect to the camera."
        "DEVICE_ALREADY_ASSIGNED" -> "Another driver has already registered this device. Reconnect to check access."
        "DEVICE_NOT_AVAILABLE" -> "This camera is unavailable for registration. Scan again to refresh its status."
        "FORMER_PRIMARY_DRIVER" -> FORMER_PRIMARY_MESSAGE
        "DRIVER_REQUIRED" -> "Sign in with an active, verified Driver account to register the device."
        "DEVICE_ACCESS_LIMIT" -> "There are too many active device grants to retire this device in one operation."
        "AUTH_REQUIRED" -> "Sign in again to continue."
        else -> "Could not reach the retirement service. Check your internet connection and retry."
    }
    is java.io.IOException -> "Check your internet connection, then retry."
    else -> deviceAccessError(error)
}
