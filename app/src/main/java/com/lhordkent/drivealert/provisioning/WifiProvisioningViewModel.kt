package com.lhordkent.drivealert.provisioning

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.lhordkent.drivealert.DriveAlertApplication
import com.lhordkent.drivealert.data.repository.ProvisionedDevice
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.CancellationException
import com.lhordkent.drivealert.data.device.DeviceDriverMembership
import com.lhordkent.drivealert.data.device.DeviceIdentity
import com.lhordkent.drivealert.device.DeviceCredentialCrypto
import com.lhordkent.drivealert.data.device.DeviceRetirementRepository
import com.lhordkent.drivealert.data.device.DeviceRegistration
import com.lhordkent.drivealert.data.device.RetirementReceipt
import com.lhordkent.drivealert.data.device.RetirementRequest
import com.lhordkent.drivealert.device.deviceAccessError
import com.lhordkent.drivealert.device.deviceRetirementError

data class DeviceSetupAuthorization(val deviceId: String? = null, val name: String = "DriveAlert device",
    val checking: Boolean = false, val claimable: Boolean = false, val message: String? = null, val notice: String? = null,
    val releasedOnline: Boolean = false)

internal fun retirementFeedback(name: String, released: Boolean, requested: Boolean): DeviceSetupAuthorization {
    if (!requested) {
        return DeviceSetupAuthorization(message = com.lhordkent.drivealert.device.FORMER_PRIMARY_MESSAGE)
    }
    val nextStep = if (released) "Another driver can now register the camera."
        else "The new primary driver can finish Bluetooth setup."
    return DeviceSetupAuthorization(notice = "You retired as primary driver of $name. You no longer have access. $nextStep")
}

class WifiProvisioningViewModel(application: Application) : AndroidViewModel(application) {
    private val mutableState = MutableStateFlow(ProvisioningState())
    val state: StateFlow<ProvisioningState> = mutableState.asStateFlow()
    private var authorizedAccount: String? = null
    private var selectedCredential: com.lhordkent.drivealert.device.DeviceCredential? = null
    private val credentials = (application as DriveAlertApplication).container.deviceCredentialStore
    private val mutableAdditionalDriverNotice = MutableStateFlow<String?>(null)
    val additionalDriverNotice = mutableAdditionalDriverNotice.asStateFlow()
    private val client = AndroidBleProvisioningClient(application.applicationContext, ::dispatch, allowCommand = {
        authorizedAccount != null && authorizedAccount == driverUserId &&
            com.google.firebase.auth.FirebaseAuth.getInstance().currentUser?.uid == authorizedAccount
    }, credentialProvider = { selectedCredential }, onSessionAuthorized = { id, token ->
        val uid = authorizedAccount ?: error("Account changed")
        check(com.google.firebase.auth.FirebaseAuth.getInstance().currentUser?.uid == uid)
        val credential = checkNotNull(selectedCredential?.takeIf { it.deviceId == id })
        if (credentials.saveSession(uid, id, token, additionalDriver = !credential.owner && !credential.delegatedPrimary)) {
            mutableAdditionalDriverNotice.value = id
        }
    }, onRemovalConfirmed = ::finishRemoval, revocationProvider = {
        val uid = authorizedAccount
        val id = selectedCredential?.deviceId
        if (uid != null && id != null) credentials.revocations(uid, id) else emptyList()
    })
    private val repository = (application as DriveAlertApplication).container.provisionedDeviceRepository
    private val recoveryStore = BleSetupRecoveryStore(application)
    private val access = (application as DriveAlertApplication).container.deviceAccessRepository
    private val retirement = DeviceRetirementRepository()
    private val mutableRemoval = MutableStateFlow<DeviceDriverMembership?>(null)
    val removal = mutableRemoval.asStateFlow()
    private val mutableRetirementRequest = MutableStateFlow<RetirementRequest?>(null)
    val retirementRequest = mutableRetirementRequest.asStateFlow()
    private var receipt: RetirementReceipt? = null
    private var retiredOnCamera = false
    private val mutableAuthorization = MutableStateFlow(DeviceSetupAuthorization())
    val authorization = mutableAuthorization.asStateFlow()
    private var generation = 0L
    private var authorizationJob: kotlinx.coroutines.Job? = null
    private var driverUserId: String? = null
    private var boundDriverUserId: String? = null

    fun bindDriver(userId: String?) {
        if (boundDriverUserId == userId) return
        // BLE callbacks and scan registrations are process-scoped, not account-scoped.
        // Tear down the previous Driver's session before exposing a clean state to
        // the next account; otherwise its first scan is rejected as already started.
        client.retry()
        authorizedAccount = null
        selectedCredential = null
        mutableRetirementRequest.value = null
        receipt = null
        retiredOnCamera = false
        mutableAdditionalDriverNotice.value = null
        generation++
        authorizationJob?.cancel()
        mutableAuthorization.value = DeviceSetupAuthorization()
        mutableRemoval.value = null
        boundDriverUserId = userId
        driverUserId = userId
        mutableState.value = ProvisioningState()
    }

    fun startScan() {
        if (mutableAuthorization.value.checking) return
        mutableAuthorization.value = DeviceSetupAuthorization()
        client.startScan(recoveryStore.load(driverUserId))
    }

    fun beginRemoval(member: DeviceDriverMembership) {
        if (member.ownerUserId != driverUserId || member.status != "REMOVING") return
        retry()
        mutableRetirementRequest.value = null
        mutableRemoval.value = member
    }

    private fun finishRemoval() {
        val member = mutableRemoval.value ?: return
        val uid = authorizedAccount ?: return
        val expected = generation
        client.retry()
        mutableAuthorization.value = DeviceSetupAuthorization(checking = true)
        authorizationJob = viewModelScope.launch {
            try {
                access.transition(uid, member.id, "REMOVED", member.revision)
                if (expected != generation || mutableRemoval.value != member) return@launch
                mutableRemoval.value = null
                mutableAuthorization.value = DeviceSetupAuthorization(
                    notice = "The camera confirmed removal. ${member.driverDisplayName} can no longer connect."
                )
            } catch (error: Exception) {
                if (error is CancellationException && error !is kotlinx.coroutines.TimeoutCancellationException) throw error
                if (expected == generation && mutableRemoval.value == member) {
                    mutableAuthorization.value = DeviceSetupAuthorization(
                        message = "The camera blocked this driver. Go online and refresh Driver Management to check whether removal finished."
                    )
                }
            }
        }
    }

    fun beginRetirement(request: RetirementRequest) {
        retry()
        mutableRemoval.value = null
        mutableRetirementRequest.value = request
    }

    fun exitDriverAction() {
        if (mutableRetirementRequest.value == null && mutableRemoval.value == null) return
        mutableRemoval.value = null
        mutableRetirementRequest.value = null
        retry()
    }

    fun selectDevice(deviceId: String) {
        if (mutableAuthorization.value.checking) return
        val uid = driverUserId ?: return
        val expected = generation
        val canonical = DeviceIdentity.canonical(deviceId) ?: return
        val removal = mutableRemoval.value
        if (removal != null && removal.deviceId != canonical) {
            mutableAuthorization.value = DeviceSetupAuthorization(message = "Select ${removal.deviceDisplayName} to finish removal.")
            return
        }
        val retirementRequest = mutableRetirementRequest.value
        if (retirementRequest != null && retirementRequest.deviceId != canonical) {
            mutableAuthorization.value = DeviceSetupAuthorization(message = "Select ${retirementRequest.deviceName} to finish retirement.")
            return
        }
        val name = state.value.devices.firstOrNull { it.id == deviceId }?.name ?: "DriveAlert device"
        mutableAdditionalDriverNotice.value = null
        mutableAuthorization.value = DeviceSetupAuthorization(deviceId, name, checking = true)
        authorizationJob = viewModelScope.launch {
            try {
                if (removal != null) {
                    val overview = access.refresh(uid)
                    if (expected != generation || mutableRemoval.value != removal) return@launch
                    val pending = overview.managed.singleOrNull { it.id == removal.id }
                    if (pending?.status != "REMOVING" || pending.revision != removal.revision ||
                        pending.ownerUserId != uid || pending.driverUserId != removal.driverUserId) {
                        mutableRemoval.value = null
                        mutableAuthorization.value = DeviceSetupAuthorization(message = "Access changed. Refresh Driver Management before continuing.")
                        return@launch
                    }
                    selectedCredential = credentials.load(uid, canonical)?.takeIf { it.owner }
                        ?: error("Connect as the primary driver to finish removal.")
                    authorizedAccount = uid
                    val target = DeviceCredentialCrypto.accountId(pending.driverUserId) to (pending.revision - 2)
                    check(target.second > 0)
                    client.connect(deviceId, target)
                    return@launch
                }
                if (retirementRequest != null || !access.allowedOffline(uid, canonical)) access.refresh(uid)
                if (expected != generation) return@launch
                if (access.allowed(uid, canonical)) {
                    authorizedAccount = uid
                    selectedCredential = credentials.load(uid, canonical)
                    mutableAuthorization.value = DeviceSetupAuthorization(deviceId, name)
                    client.connect(deviceId)
                } else {
                    val registration = access.registration(uid, canonical)
                    if (expected != generation) return@launch
                    if (registration == DeviceRegistration.REGISTERED) {
                        // A released camera presents a receipt only over its paired BLE link.
                        authorizedAccount = uid
                        selectedCredential = null
                        mutableAuthorization.value = DeviceSetupAuthorization(deviceId, name)
                        client.connect(deviceId)
                    } else {
                        mutableAuthorization.value = DeviceSetupAuthorization(deviceId, name, claimable = true,
                            releasedOnline = registration == DeviceRegistration.RELEASED_ONLINE)
                    }
                }
            } catch (error: CancellationException) {
                if (error !is kotlinx.coroutines.TimeoutCancellationException) throw error
                if (expected == generation) mutableAuthorization.value = DeviceSetupAuthorization(deviceId, name, message = deviceAccessError(error))
            } catch (error: Exception) {
                if (expected == generation) mutableAuthorization.value = DeviceSetupAuthorization(deviceId, name, message = deviceAccessError(error))
            }
        }
    }

    fun claimSelectedDevice() {
        val selected = authorization.value
        if (!selected.claimable || selected.checking) return
        val uid = driverUserId ?: return
        val expected = generation
        val address = selected.deviceId ?: return
        mutableAuthorization.value = selected.copy(checking = true)
        authorizationJob = viewModelScope.launch {
            try {
                val id = requireNotNull(DeviceIdentity.canonical(address))
                val pending = receipt
                if (selected.releasedOnline) {
                    retirement.claimOnline(uid, id)
                    access.refresh(uid)
                } else if (pending != null) {
                    retirement.claim(uid, id, pending)
                    access.refresh(uid)
                } else access.claim(uid, id, selected.name)
                if (expected == generation && access.allowed(uid, id)) {
                    authorizedAccount = uid
                    selectedCredential = credentials.load(uid, id)
                    receipt = null
                    retiredOnCamera = false
                    mutableAuthorization.value = DeviceSetupAuthorization(address, selected.name)
                    if (pending == null) client.connect(address) else client.resumeOwnerSetup()
                }
            } catch (error: Exception) {
                if (error is CancellationException && error !is kotlinx.coroutines.TimeoutCancellationException) throw error
                if (expected == generation) mutableAuthorization.value = selected.copy(checking = false,
                    message = if (receipt != null || selected.releasedOnline) deviceRetirementError(error) else deviceAccessError(error))
            }
        }
    }

    fun dismissClaim() {
        if (authorization.value.checking) return
        if (receipt != null) retry() else mutableAuthorization.value = DeviceSetupAuthorization()
    }

    fun retireConnectedDevice() {
        val request = mutableRetirementRequest.value ?: return
        if (authorization.value.checking || state.value.stage != ProvisioningStage.CONNECTED_BLE ||
            !state.value.credentialStatusKnown || selectedCredential?.takeIf { it.owner }?.deviceId != request.deviceId) return
        mutableAuthorization.value = authorization.value.copy(checking = true, message = null, notice = null)
        client.checkRetirementSupport()
    }

    private fun prepareRetirement() {
        val request = mutableRetirementRequest.value ?: return
        val uid = authorizedAccount ?: return
        val expected = generation
        authorizationJob = viewModelScope.launch {
            try {
                val permit = retirement.prepare(uid, request)
                if (expected == generation && mutableRetirementRequest.value == request &&
                    state.value.stage == ProvisioningStage.CONNECTED_BLE) client.retire(permit)
            } catch (error: Exception) {
                if (error is CancellationException) throw error
                if (expected == generation) mutableAuthorization.value = authorization.value.copy(checking = false, message = deviceRetirementError(error))
            }
        }
    }

    fun finishRetirement() {
        val current = receipt ?: return
        val uid = authorizedAccount ?: return
        val address = state.value.selectedDeviceId ?: return
        val id = DeviceIdentity.canonical(address) ?: return
        val expected = generation
        val request = mutableRetirementRequest.value
        val name = authorization.value.name
        mutableAuthorization.value = DeviceSetupAuthorization(address, name, checking = true)
        authorizationJob = viewModelScope.launch {
            try {
                val result = retirement.complete(uid, id, current)
                if (expected != generation) return@launch
                when {
                    result.isOwner -> {
                        access.refresh(uid)
                        selectedCredential = checkNotNull(credentials.load(uid, id))
                        receipt = null
                        retiredOnCamera = false
                        mutableAuthorization.value = DeviceSetupAuthorization(address, name)
                        client.resumeOwnerSetup()
                    }
                    result.retired || request != null -> {
                        access.forgetOwnership(uid, id)
                        mutableRetirementRequest.value = null
                        retry()
                        mutableAuthorization.value = retirementFeedback(name, result.released, request != null)
                    }
                    result.released -> {
                        access.forgetOwnership(uid, id)
                        mutableAuthorization.value = DeviceSetupAuthorization(address, name, claimable = true)
                    }
                    else -> {
                        access.forgetOwnership(uid, id)
                        retry()
                        mutableAuthorization.value = DeviceSetupAuthorization(message =
                            "This camera has a new primary driver. They need to finish Bluetooth setup before drivers with access can connect.")
                    }
                }
            } catch (error: Exception) {
                if (error is CancellationException && error !is kotlinx.coroutines.TimeoutCancellationException) throw error
                if (expected == generation) mutableAuthorization.value = DeviceSetupAuthorization(address, name, message = deviceRetirementError(error))
            }
        }
    }

    fun acknowledgeAdditionalDriverNotice() {
        val uid = driverUserId ?: return
        val deviceId = mutableAdditionalDriverNotice.value ?: return
        credentials.acknowledgeAdditionalDriverNotice(uid, deviceId)
        mutableAdditionalDriverNotice.value = null
    }

    private fun authorizedCommand(command: () -> Unit) {
        val uid = driverUserId ?: return
        val selectedId = state.value.selectedDeviceId ?: return
        val canonical = DeviceIdentity.canonical(selectedId) ?: return
        val expected = generation
        viewModelScope.launch {
            val permitted = access.allowedForConnection(uid, canonical)
            if (expected != generation) return@launch
            if (permitted) command()
            else dispatch(ProvisioningEvent.Failed("Camera access could not be verified. Connect to the internet and check Driver Management."))
        }
    }

    fun submit(ssid: String, password: String) {
        // Spaces are legal SSID bytes and are significant, including at either end.
        WifiCredentials.create(ssid, password).fold(
            onSuccess = { credentials -> authorizedCommand { client.submit(credentials) } },
            onFailure = { dispatch(ProvisioningEvent.Failed("Enter an SSID and a valid Wi-Fi password.")) },
        )
    }

    fun connectUsingSavedCredentials() = authorizedCommand(client::connectUsingSavedCredentials)

    fun retry() {
        authorizationJob?.cancel()
        authorizedAccount = null
        selectedCredential = null
        receipt = null
        retiredOnCamera = false
        mutableAuthorization.value = DeviceSetupAuthorization()
        client.retry()
    }

    fun resetAfterManualDisconnect() = retry()

    fun permissionDenied() = dispatch(ProvisioningEvent.Failed("Bluetooth permission is required for device setup."))

    fun bluetoothDisabled() = dispatch(ProvisioningEvent.Failed("Turn on Bluetooth to scan for your DriveAlert device."))

    override fun onCleared() {
        client.close()
    }

    private fun dispatch(event: ProvisioningEvent) {
        if (event !is ProvisioningEvent.Provisioned) mutableState.update { current -> ProvisioningReducer.reduce(current, event) }
        when (event) {
            ProvisioningEvent.RetirementReady -> prepareRetirement()
            is ProvisioningEvent.Retired -> {
                receipt = event.receipt
                retiredOnCamera = true
                finishRetirement()
            }
            is ProvisioningEvent.Failed -> {
                receipt = null
                mutableAuthorization.update { it.copy(checking = false, claimable = false) }
            }
            else -> Unit
        }
        if (event == ProvisioningEvent.BleReady) {
            val state = mutableState.value
            state.devices.firstOrNull { it.id == state.selectedDeviceId }?.let {
                recoveryStore.save(driverUserId, it)
            }
        }
        if (event is ProvisioningEvent.Provisioned) {
            val userId = driverUserId ?: return
            val ip = event.ip ?: return
            val deviceId = event.deviceId?.let(DeviceIdentity::canonical) ?: return
            val expected = generation
            viewModelScope.launch {
                try {
                if (expected != generation || !access.allowed(userId, deviceId)) return@launch
                repository.active(userId)?.let { previous ->
                    if (previous.deviceId != deviceId) access.mapLegacy(userId, previous.deviceId, deviceId)
                }
                if (expected != generation) return@launch
                repository.saveActive(
                    ProvisionedDevice(
                        deviceId = deviceId,
                        driverUserId = userId,
                        hostname = event.hostname,
                        lastKnownIp = ip,
                        lastConnectedAtEpochMillis = System.currentTimeMillis(),
                    ),
                )
                if (expected == generation) mutableState.update { ProvisioningReducer.reduce(it, event) }
                } catch (cancelled: kotlinx.coroutines.CancellationException) { throw cancelled }
                catch (error: Exception) {
                    if (expected == generation) mutableState.update { ProvisioningReducer.reduce(it, ProvisioningEvent.Failed("Could not save the device connection. Verify access and retry setup.")) }
                }
            }
        }
    }

    fun hasRetirementReceipt() = retiredOnCamera && receipt != null
}
