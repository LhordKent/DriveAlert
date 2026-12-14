package com.lhordkent.drivealert.ui.postauth

import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothManager
import android.content.ActivityNotFoundException
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.location.LocationManager
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.core.location.LocationManagerCompat
import androidx.lifecycle.viewmodel.compose.viewModel
import com.lhordkent.drivealert.provisioning.BlePermissionPolicy
import com.lhordkent.drivealert.provisioning.PhoneHotspotSignal
import com.lhordkent.drivealert.provisioning.PhoneHotspotState
import com.lhordkent.drivealert.provisioning.ProvisioningState
import com.lhordkent.drivealert.provisioning.ProvisioningStage
import com.lhordkent.drivealert.provisioning.WifiProvisioningViewModel
import com.lhordkent.drivealert.detection.DriverVisionUiState
import com.lhordkent.drivealert.detection.frame.StreamConnectionState
import com.lhordkent.drivealert.ui.theme.DriveRed
import com.lhordkent.drivealert.ui.theme.Success
import com.lhordkent.drivealert.ui.theme.TextMuted
import com.lhordkent.drivealert.ui.theme.TextPrimary
import com.lhordkent.drivealert.ui.theme.TextSecondary

@Composable
fun WifiProvisioningPanel(
    provisioningViewModel: WifiProvisioningViewModel = viewModel(),
    vision: DriverVisionUiState? = null,
    onDisconnect: () -> Unit = {},
    onRetryConnection: () -> Unit = {},
    onReturnToBleSetup: () -> Unit = {},
    onOpenBleSetup: () -> Unit = {},
) {
    val context = LocalContext.current
    val focusManager = LocalFocusManager.current
    val bluetoothAdapter = remember {
        context.getSystemService(BluetoothManager::class.java)?.adapter
    }
    val locationManager = remember { context.getSystemService(LocationManager::class.java) }
    val state by provisioningViewModel.state.collectAsState()
    val authorization by provisioningViewModel.authorization.collectAsState()
    val removal by provisioningViewModel.removal.collectAsState()
    val retirementRequest by provisioningViewModel.retirementRequest.collectAsState()
    val additionalDriverNotice by provisioningViewModel.additionalDriverNotice.collectAsState()
    var ssid by rememberSaveable { mutableStateOf("") }
    var password by rememberSaveable { mutableStateOf("") }
    var showLocationPrompt by rememberSaveable { mutableStateOf(false) }
    var hotspotPromptDismissed by rememberSaveable(state.selectedDeviceId) { mutableStateOf(false) }
    var showRestartRecovery by rememberSaveable { mutableStateOf(false) }
    val permissions = remember { BlePermissionPolicy.runtimePermissions() }
    val streamState = vision?.streamState
    val connectionVerified = streamState == StreamConnectionState.CONNECTED
    if (additionalDriverNotice != null) {
        AdditionalDriverConnectionNotice(provisioningViewModel::acknowledgeAdditionalDriverNotice)
    }
    if (showsSavedCameraConnection(vision)) {
        removal?.let {
            Text("Disconnect the camera, then connect to ${it.deviceDisplayName} over Bluetooth to finish removal.", color = TextSecondary)
        }
        retirementRequest?.let { request ->
            Text(
                "Disconnect the camera, then scan for ${request.deviceName} to finish retirement over Bluetooth.",
                color = TextSecondary,
            )
        }
        SavedCameraConnectionPanel(checkNotNull(vision), onDisconnect, onRetryConnection, onReturnToBleSetup, onOpenBleSetup)
        return
    }
    val hotspotState = rememberPhoneHotspotState(context)
    fun locationServicesRequiredAndOff(): Boolean =
        BlePermissionPolicy.requiresLocationServices() &&
            !LocationManagerCompat.isLocationEnabled(locationManager)
    val displayedStatus = when {
        state.stage == ProvisioningStage.DEVICE_FOUND && state.devices.all { it.previouslyKnown } -> "SAVED"
        state.stage != ProvisioningStage.PROVISIONED -> state.stage.name.replace('_', ' ')
        connectionVerified -> "CONNECTED"
        streamState == StreamConnectionState.UNAVAILABLE -> "CHECK DEVICE"
        else -> "STARTING CAMERA"
    }
    val bluetoothEnableLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult(),
    ) {
        if (bluetoothAdapter?.isEnabled == true) {
            provisioningViewModel.startScan()
        } else {
            provisioningViewModel.bluetoothDisabled()
        }
    }
    val locationSettingsLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult(),
    ) {
        if (!locationServicesRequiredAndOff()) {
            if (bluetoothAdapter?.isEnabled == true) {
                provisioningViewModel.startScan()
            } else {
                bluetoothEnableLauncher.launch(Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE))
            }
        } else {
            showLocationPrompt = true
        }
    }
    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions(),
    ) { results ->
        if (permissions.all { results[it] == true || ContextCompat.checkSelfPermission(context, it) == PackageManager.PERMISSION_GRANTED }) {
            if (locationServicesRequiredAndOff()) {
                showLocationPrompt = true
            } else if (bluetoothAdapter?.isEnabled == true) {
                provisioningViewModel.startScan()
            } else {
                bluetoothEnableLauncher.launch(Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE))
            }
        } else {
            provisioningViewModel.permissionDenied()
        }
    }

    fun scanWithPermission() {
        val missing = permissions.filter {
            ContextCompat.checkSelfPermission(context, it) != PackageManager.PERMISSION_GRANTED
        }
        if (missing.isNotEmpty()) {
            permissionLauncher.launch(missing.toTypedArray())
        } else if (locationServicesRequiredAndOff()) {
            showLocationPrompt = true
        } else if (bluetoothAdapter?.isEnabled == true) {
            provisioningViewModel.startScan()
        } else {
            bluetoothEnableLauncher.launch(Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE))
        }
    }

    LaunchedEffect(state.stage) {
        if (state.stage == ProvisioningStage.IDLE || state.stage == ProvisioningStage.PROVISIONED) {
            ssid = ""
            password = ""
        }
    }

    GroupSurface {
        removal?.let {
            Text("Removal pending", style = MaterialTheme.typography.titleLarge, color = TextPrimary)
            Text("Connect to ${it.deviceDisplayName} to block ${it.driverDisplayName} on the camera. Stay online until removal is confirmed.",
                color = TextSecondary, modifier = Modifier.padding(bottom = 12.dp))
        }
        retirementRequest?.let { request ->
            Text("Retire as primary driver", style = MaterialTheme.typography.titleLarge, color = TextPrimary)
            Text(request.deviceName, color = TextPrimary)
            Text(
                request.successorName?.let { "$it will become the primary driver." }
                    ?: if (request.successor == null) "Another driver can register this camera after you retire."
                    else "The selected additional driver will become the primary driver.",
                color = TextSecondary,
            )
            Text("Scan for the camera over Bluetooth. Restart the camera and scan again if needed.", color = TextSecondary)
            Spacer(Modifier.height(16.dp))
        }
        authorization.notice?.let { Text(it, color = Success, modifier = Modifier.padding(bottom = 12.dp)) }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text("BLE provisioning", style = MaterialTheme.typography.titleMedium, color = TextPrimary)
                Text(
                    if (state.stage == ProvisioningStage.PROVISIONED && !connectionVerified) {
                        "Wi-Fi was accepted. Verifying the live camera stream."
                    } else state.message,
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary,
                )
            }
            StatusPill(
                label = displayedStatus,
                tone = when (state.stage) {
                    ProvisioningStage.PROVISIONED -> when {
                        connectionVerified -> StatusTone.SUCCESS
                        else -> StatusTone.WARNING
                    }
                    ProvisioningStage.FAILED -> StatusTone.ERROR
                    ProvisioningStage.IDLE -> StatusTone.NEUTRAL
                    else -> StatusTone.WARNING
                },
            )
        }

        Spacer(Modifier.height(16.dp))
        if (authorization.checking && state.stage != ProvisioningStage.DEVICE_FOUND) {
            Text(if (removal != null) "Confirming removal…" else "Checking device access…", color = TextSecondary, modifier = Modifier.padding(bottom = 12.dp))
        }
        if (state.stage != ProvisioningStage.DEVICE_FOUND && !authorization.claimable) {
            authorization.message?.let { Text(it, color = DriveRed, modifier = Modifier.padding(bottom = 12.dp)) }
        }
        val retirementReceipt = provisioningViewModel.hasRetirementReceipt()
        if (retirementReceipt && !authorization.checking && !authorization.claimable) {
            PrimaryButton("Finish retirement", provisioningViewModel::finishRetirement)
        }
        when (state.stage) {
            ProvisioningStage.IDLE -> PrimaryButton("Scan for DriveAlert", ::scanWithPermission)
            ProvisioningStage.SCANNING -> Text("Keep the DriveAlert Device powered and in provisioning mode.", color = TextMuted)
            ProvisioningStage.DEVICE_FOUND -> {
                state.devices.forEach { device ->
                    PrimaryButton(
                        text = "Connect to ${device.name}",
                        onClick = { provisioningViewModel.selectDevice(device.id) },
                        enabled = !authorization.checking,
                    )
                    Spacer(Modifier.height(8.dp))
                }
                if (authorization.checking) Text("Verifying device access…", color = TextSecondary)
                authorization.message?.let { Text(it, color = DriveRed, modifier = Modifier.padding(top = 12.dp)) }
                if (state.devices.any { it.previouslyKnown } && !authorization.checking && authorization.message == null) {
                    Text("Bluetooth remembers this camera. Tap Connect to check your access.",
                        style = MaterialTheme.typography.bodySmall, color = TextMuted)
                }
                Spacer(Modifier.height(12.dp))
                SecondaryButton("Scan again", ::scanWithPermission, enabled = !authorization.checking)
            }
            ProvisioningStage.CONNECTED_BLE -> {
                if (retirementRequest != null || retirementReceipt) {
                    if (!retirementReceipt) {
                        Text("Retirement removes your camera access and clears the camera's saved Wi-Fi.", color = TextSecondary)
                        Spacer(Modifier.height(12.dp))
                        PrimaryButton("Confirm retirement", provisioningViewModel::retireConnectedDevice,
                            enabled = state.credentialStatusKnown && !authorization.checking,
                            containerColor = DriveRed)
                    }
                } else if (!wifiCredentialFieldsAvailable(state)) {
                    Text(
                        "Reading the saved network from your DriveAlert device.",
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary,
                    )
                } else {
                    state.savedNetworkSsid?.let { savedSsid ->
                        Text("Saved on this DriveAlert Device", style = MaterialTheme.typography.labelLarge, color = TextSecondary)
                        Spacer(Modifier.height(4.dp))
                        Text("\u201c$savedSsid\u201d", style = MaterialTheme.typography.titleMedium, color = TextPrimary)
                        Spacer(Modifier.height(6.dp))
                        Text(
                            "This network belongs to the device, not the signed-in DriveAlert account.",
                            style = MaterialTheme.typography.bodySmall,
                            color = TextSecondary,
                        )
                        Spacer(Modifier.height(12.dp))
                        SecondaryButton("Connect using saved network", provisioningViewModel::connectUsingSavedCredentials)
                        Spacer(Modifier.height(20.dp))
                    }

                    Text(
                        if (state.savedNetworkSsid == null) "Connect this DriveAlert Device to a network" else "Replace the saved network",
                        style = MaterialTheme.typography.titleMedium,
                        color = TextPrimary,
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "Enable your hotspot or Wi-Fi, then enter its details. The network name is sent exactly as entered.",
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary,
                    )
                    Spacer(Modifier.height(12.dp))
                    OutlinedTextField(
                        value = ssid,
                        onValueChange = { ssid = it },
                        label = { Text("Wi-Fi or hotspot SSID") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                        keyboardActions = KeyboardActions(onNext = { focusManager.moveFocus(FocusDirection.Down) }),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    if (ssid.firstOrNull()?.isWhitespace() == true || ssid.lastOrNull()?.isWhitespace() == true) {
                        Spacer(Modifier.height(6.dp))
                        Text(
                            "This network name includes a space at the beginning or end. It will be sent exactly as entered.",
                            style = MaterialTheme.typography.bodySmall,
                            color = TextSecondary,
                        )
                    }
                    Spacer(Modifier.height(10.dp))
                    OutlinedTextField(
                        value = password,
                        onValueChange = { password = it },
                        label = { Text("Wi-Fi password") },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Done),
                        keyboardActions = KeyboardActions(onDone = { focusManager.clearFocus() }),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(Modifier.height(14.dp))
                    PrimaryButton(
                        if (state.savedNetworkSsid == null) "Save and connect" else "Replace network and connect",
                        onClick = { provisioningViewModel.submit(ssid, password) },
                    )
                }
            }
            ProvisioningStage.PROVISIONED -> {
                Text(
                    if (connectionVerified) {
                        "Live camera connected at ${state.assignedIp ?: "the assigned address"}."
                    } else if (streamState == StreamConnectionState.UNAVAILABLE) {
                        "DriveAlert cannot reach the camera at ${state.assignedIp ?: "the assigned address"} yet."
                    } else {
                        "DriveAlert is starting the camera at ${state.assignedIp ?: "the assigned address"}."
                    },
                    color = if (connectionVerified) Success else TextSecondary,
                )
                state.hostname?.let { Text("Device name: $it.local", color = TextSecondary) }
                vision?.errorMessage?.let {
                    Spacer(Modifier.height(8.dp))
                    Text(it, color = DriveRed, style = MaterialTheme.typography.bodyMedium)
                }
                Spacer(Modifier.height(6.dp))
                if (!connectionVerified) {
                    Text(
                        if (streamState == StreamConnectionState.UNAVAILABLE) {
                            "Check that the DriveAlert Device is powered and connected to the same hotspot. DriveAlert will keep trying automatically."
                        } else {
                            "This can take a moment. Keep the DriveAlert Device powered and connected to the same hotspot. DriveAlert will connect automatically."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = TextMuted,
                    )
                    if (streamState == StreamConnectionState.UNAVAILABLE) {
                        Spacer(Modifier.height(12.dp))
                        SecondaryButton("Try again", onRetryConnection, enabled = vision?.disconnectInProgress != true)
                    }
                    if (shouldOfferBleRecovery(streamState)) {
                        Spacer(Modifier.height(12.dp))
                        SecondaryButton("Go back to Bluetooth setup", { showRestartRecovery = true }, enabled = vision?.disconnectInProgress != true)
                    }
                } else {
                    Text("Connection verified through the live stream.", style = MaterialTheme.typography.bodySmall, color = TextMuted)
                    Spacer(Modifier.height(12.dp))
                    SecondaryButton(
                        if (vision?.disconnectInProgress == true) "Disconnecting" else "Disconnect",
                        onClick = onDisconnect,
                    enabled = vision?.disconnectInProgress != true,
                    )
                }
            }
            ProvisioningStage.FAILED -> {
                Text(state.message, color = DriveRed, style = MaterialTheme.typography.bodyMedium)
                Spacer(Modifier.height(12.dp))
                SecondaryButton("Retry setup", onClick = {
                    provisioningViewModel.retry()
                    scanWithPermission()
                })
            }
            else -> Unit
        }
        if (!authorization.checking && !authorization.claimable && state.stage in setOf(
                ProvisioningStage.CONNECTING_BLE,
                ProvisioningStage.PAIRING,
                ProvisioningStage.CONNECTED_BLE,
                ProvisioningStage.SENDING_CREDENTIALS,
                ProvisioningStage.CONNECTING_WIFI,
                ProvisioningStage.FAILED,
            )
        ) {
            Spacer(Modifier.height(12.dp))
            SecondaryButton("Back to BLE setup", onClick = {
                focusManager.clearFocus()
                onOpenBleSetup()
            })
            Spacer(Modifier.height(8.dp))
            Text(
                "Saved Wi-Fi details are kept. If the device does not appear when scanning, restart it.",
                style = MaterialTheme.typography.bodySmall,
                color = TextMuted,
            )
        }
    }

    if (showLocationPrompt) {
        ConfirmDialog(
            title = "Turn on Location",
            body = "Android requires Location to discover nearby Bluetooth devices during setup. DriveAlert does not use your GPS position.",
            confirmLabel = "Open Location settings",
            onConfirm = {
                showLocationPrompt = false
                locationSettingsLauncher.launch(Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS))
            },
            onDismiss = { showLocationPrompt = false },
        )
    }

    if (showRestartRecovery) {
        ConfirmDialog("Has the board been restarted?",
            "Power the board off and on, then open Bluetooth setup. This opens discovery on the phone; it does not restart the board or erase registration, Wi-Fi details, or history.",
            "Open Bluetooth setup", onConfirm = { showRestartRecovery = false; onOpenBleSetup() },
            onDismiss = { showRestartRecovery = false }, actionColor = TextPrimary)
    }

    if (removal == null && retirementRequest == null && !provisioningViewModel.hasRetirementReceipt() &&
        additionalDriverNotice == null && !showLocationPrompt && !showRestartRecovery && !authorization.claimable &&
        shouldPromptForHotspot(state, hotspotState, hotspotPromptDismissed)
    ) {
        ConfirmDialog(
            title = "Turn on your hotspot",
            body = "If you use this phone's hotspot, turn it on before connecting the camera. You can cancel to use another Wi-Fi network.",
            confirmLabel = "Open hotspot settings",
            onConfirm = {
                hotspotPromptDismissed = true
                try {
                    context.startActivity(Intent("android.settings.TETHER_SETTINGS"))
                } catch (_: ActivityNotFoundException) {
                    context.startActivity(Intent(Settings.ACTION_WIRELESS_SETTINGS))
                }
            },
            onDismiss = { hotspotPromptDismissed = true },
        )
    }

    if (authorization.claimable) {
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { provisioningViewModel.dismissClaim() },
            title = { Text("Register as primary driver?") },
            text = { Column {
                Text("Register ${authorization.name} to your account. As the primary driver, you can add other drivers.")
                Spacer(Modifier.height(12.dp))
                Text("Connect to the internet to verify device access before starting.")
                authorization.message?.let { Text(it, color = DriveRed, modifier = Modifier.padding(top = 12.dp)) }
            } },
            confirmButton = { androidx.compose.material3.TextButton(onClick = provisioningViewModel::claimSelectedDevice,
                enabled = !authorization.checking, colors = androidx.compose.material3.ButtonDefaults.textButtonColors(contentColor = TextPrimary)) {
                Text(if (authorization.checking) "Registering…" else "Register device")
            } },
            dismissButton = { androidx.compose.material3.TextButton(onClick = provisioningViewModel::dismissClaim, enabled = !authorization.checking, colors = androidx.compose.material3.ButtonDefaults.textButtonColors(contentColor = TextSecondary)) { Text("Cancel") } },
        )
    }
}

@Composable
internal fun AdditionalDriverConnectionNotice(onContinue: () -> Unit) {
    androidx.compose.material3.AlertDialog(
        onDismissRequest = onContinue,
        title = { Text("You’re connected") },
        text = { Text("The primary driver added you to this device.") },
        confirmButton = { androidx.compose.material3.TextButton(onClick = onContinue) { Text("Continue") } },
    )
}

@Composable
private fun rememberPhoneHotspotState(context: Context): PhoneHotspotState {
    var hotspotState by remember(context) { mutableStateOf(PhoneHotspotState.UNKNOWN) }
    DisposableEffect(context) {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                hotspotState = PhoneHotspotSignal.read(intent)
            }
        }
        val initial = ContextCompat.registerReceiver(
            context,
            receiver,
            IntentFilter(PhoneHotspotSignal.ACTION),
            ContextCompat.RECEIVER_EXPORTED,
        )
        hotspotState = PhoneHotspotSignal.read(initial)
        onDispose { context.unregisterReceiver(receiver) }
    }
    return hotspotState
}

internal fun shouldPromptForHotspot(
    state: ProvisioningState,
    hotspotState: PhoneHotspotState,
    dismissed: Boolean,
): Boolean = wifiCredentialFieldsAvailable(state) && hotspotState == PhoneHotspotState.OFF && !dismissed

internal fun wifiCredentialFieldsAvailable(state: ProvisioningState): Boolean =
    state.stage == ProvisioningStage.CONNECTED_BLE && state.credentialStatusKnown

internal fun shouldOfferBleRecovery(streamState: StreamConnectionState?): Boolean =
    streamState != StreamConnectionState.CONNECTED
