package com.lhordkent.drivealert.ui.postauth

import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.lhordkent.drivealert.data.connection.DeviceDriverDetails
import com.lhordkent.drivealert.data.device.DriverCheckoutStatus
import com.lhordkent.drivealert.data.device.DeviceDriverMembership
import com.lhordkent.drivealert.data.device.DeviceOwnership
import com.lhordkent.drivealert.data.device.RetirementRequest
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.lhordkent.drivealert.device.DeviceDriversState
import com.lhordkent.drivealert.device.DeviceDriversViewModel
import com.lhordkent.drivealert.device.DeviceDriverInviteTarget
import com.lhordkent.drivealert.ui.theme.*

private val visibleDriverAccess = setOf("PENDING", "ACTIVE")
private const val ADDITIONAL_DRIVER_CHECKOUT_PRICE = "₱500.00"

@Composable
fun DeviceDriversPanel(
    viewModel: DeviceDriversViewModel,
    userId: String?,
    onFinishRemoval: (DeviceDriverMembership) -> Unit = {},
    onResumeRetirement: (RetirementRequest) -> Unit = {},
    onRetire: (RetirementRequest) -> Unit = viewModel::retireOnline,
) {
    val state by viewModel.state.collectAsState()
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val openCheckout: (String) -> Unit = { url ->
        try {
            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
        } catch (_: ActivityNotFoundException) {
            viewModel.showCheckoutBrowserError()
        }
    }
    LaunchedEffect(state.checkoutUrlToOpen) {
        state.checkoutUrlToOpen?.let {
            viewModel.clearCheckoutUrl()
            openCheckout(it)
        }
    }
    DisposableEffect(lifecycle, viewModel, state.selectedDeviceId) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) viewModel.refreshCheckoutsQuietly()
        }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }
    var detailsRefresh by remember { mutableIntStateOf(0) }
    val managedIds = state.overview.managed.filter {
        it.ownerUserId == userId && it.deviceId == state.selectedDeviceId && it.status in visibleDriverAccess
    }.map { it.id }
    val sharedIds = state.overview.incoming.filter { it.driverUserId == userId && it.status == "ACTIVE" }.map { it.id }
    val accessIds = (managedIds + sharedIds).sorted()
    val details = rememberConnectionDetails(userId, accessIds, viewModel::loadDeviceDriverDetails, detailsRefresh)
    LaunchedEffect(viewModel, userId) { viewModel.refresh() }
    DeviceDriversContent(
        state, { detailsRefresh++; viewModel.refresh() }, viewModel::selectDevice, viewModel::setInviteInput,
        viewModel::lookup, viewModel::confirmActivation, viewModel::dismissTarget, viewModel::transition,
        viewModel::setInviteByEmail, details,
        viewModel::checkCheckout, openCheckout, onRetire,
        onFinishRemoval = onFinishRemoval, onResumeRetirement = onResumeRetirement,
        onStartRemoval = viewModel::startRemoval,
    )
}

@Composable
internal fun DeviceDriversContent(
    state: DeviceDriversState,
    onRefresh: () -> Unit,
    onSelect: (String) -> Unit,
    onInviteInput: (String) -> Unit,
    onLookup: () -> Unit,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    onTransition: (String, String) -> Unit,
    onInviteByEmail: (Boolean) -> Unit = {},
    details: Map<String, DeviceDriverDetails> = emptyMap(),
    onCheckCheckout: (String) -> Unit = {},
    onOpenCheckout: (String) -> Unit = {},
    onRetire: (RetirementRequest) -> Unit = {},
    onStartRemoval: (DeviceDriverMembership) -> Unit = {},
    onFinishRemoval: (DeviceDriverMembership) -> Unit = {},
    onResumeRetirement: (RetirementRequest) -> Unit = {},
) {
    var pendingConfirmation by remember { mutableStateOf<DeviceDriverMembership?>(null) }
    var removal by remember { mutableStateOf<Pair<String, String>?>(null) }
    var retirementDevice by remember { mutableStateOf<DeviceOwnership?>(null) }
    val savedOwners = state.grants.filter { it.status == "OWNER" && it.allowed }
    val sharedDevices = state.overview.incoming.filter { it.status in visibleDriverAccess }
    GroupSurface {
        Text("Your device access", style = MaterialTheme.typography.titleLarge, color = TextPrimary)
        Spacer(Modifier.height(6.dp))
        Text("The primary driver can add other drivers to this device. Each driver uses their own account.", color = TextSecondary)
        Spacer(Modifier.height(12.dp))
        run {
            state.error?.let { Text(it, color = DriveRed, modifier = Modifier.padding(top = 12.dp)) }
            state.message?.let { Text(it, color = Success, modifier = Modifier.padding(top = 12.dp)) }
            if (state.overview.owned.isEmpty() && savedOwners.isNotEmpty()) {
                Spacer(Modifier.height(20.dp))
                Text("You are the primary driver", style = MaterialTheme.typography.titleLarge, color = TextPrimary)
                savedOwners.forEach { Text(it.displayName, style = MaterialTheme.typography.titleMedium, color = TextPrimary, modifier = Modifier.padding(top = 8.dp)) }
                Text("Connect to the internet to verify camera access and manage additional drivers.", color = TextSecondary, modifier = Modifier.padding(top = 8.dp))
            } else if (state.overview.owned.isEmpty() && sharedDevices.isEmpty()) {
                Spacer(Modifier.height(16.dp))
                Text("No registered device loaded", style = MaterialTheme.typography.titleMedium, color = TextPrimary)
                Text("Open Device Connection in Setup & Device to register a nearby camera. Internet is needed to start camera access.", color = TextSecondary)
                state.grants.filter { grant ->
                    grant.allowed && state.overview.incoming.none { it.deviceId == grant.deviceId }
                }.forEach {
                    Text("${it.displayName} · ${if (it.status == "OWNER") "Primary driver" else "Additional driver"} · Verify online", color = TextSecondary, modifier = Modifier.padding(top = 8.dp))
                }
            }
            if (state.overview.owned.size > 1) {
                Spacer(Modifier.height(20.dp))
                Text("Choose a device to manage", style = MaterialTheme.typography.titleMedium, color = TextPrimary)
                state.overview.owned.forEach { device ->
                    val selected = state.selectedDeviceId == device.deviceId
                    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).selectable(selected = selected, enabled = !state.busy, role = Role.RadioButton,
                        onClick = { onSelect(device.deviceId) }).padding(vertical = 8.dp), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                        RadioButton(selected = selected, onClick = null, enabled = !state.busy)
                        Spacer(Modifier.width(12.dp))
                        Text(device.displayName, color = TextPrimary)
                    }
                }
            }
            state.overview.owned.firstOrNull { it.deviceId == state.selectedDeviceId }?.let { device ->
                Spacer(Modifier.height(16.dp))
                Text("You are the primary driver", style = MaterialTheme.typography.titleLarge, color = TextPrimary)
                Spacer(Modifier.height(8.dp))
                Text(device.displayName, style = MaterialTheme.typography.titleMedium, color = TextPrimary)
                Text("You can add and remove additional drivers.", color = TextSecondary, modifier = Modifier.padding(top = 8.dp))
                Spacer(Modifier.height(24.dp))
                Text("Additional drivers", style = MaterialTheme.typography.titleMedium, color = TextPrimary)
                val additionalDrivers = state.overview.managed.filter {
                    it.deviceId == device.deviceId && (it.status in visibleDriverAccess || it.status == "REMOVING")
                }
                Spacer(Modifier.height(8.dp))
                SecondaryButton(
                    if (device.retirementId != null) "Finish retirement" else "Retire as primary driver",
                    {
                        if (device.retirementId == null) retirementDevice = device
                        else onResumeRetirement(RetirementRequest(device.deviceId, device.displayName, device.retirementSuccessor,
                            additionalDrivers.firstOrNull { it.driverUserId == device.retirementSuccessor }?.driverDisplayName))
                    },
                    enabled = !state.busy && additionalDrivers.none { it.status == "REMOVING" },
                )
                if (device.retirementId != null) {
                    Text("Reconnect to the camera over Bluetooth to finish. Driver access changes are paused.",
                        color = TextSecondary, style = MaterialTheme.typography.bodySmall)
                }
                if (additionalDrivers.isEmpty()) {
                    Text("No additional drivers yet.", color = TextSecondary, modifier = Modifier.padding(top = 8.dp))
                }
                additionalDrivers.forEach { member ->
                    HorizontalDivider(Modifier.padding(vertical = 16.dp), color = Border)
                    Text(member.driverDisplayName, style = MaterialTheme.typography.titleMedium, color = TextPrimary)
                    Text(
                        details[member.id]?.phoneNumber ?: "Phone number unavailable",
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary,
                    )
                    Spacer(Modifier.height(8.dp))
                    if (member.status == "REMOVING") {
                        Text("Removal pending. Offline access may still work until the camera confirms.", color = TextSecondary)
                        Spacer(Modifier.height(8.dp))
                        PrimaryButton("Finish removal", { onFinishRemoval(member) }, enabled = !state.busy)
                    } else if (member.status == "PENDING") {
                        PrimaryButton("Activate access", { onTransition(member.id, "ACTIVE") }, enabled = !state.busy && device.retirementId == null)
                        Spacer(Modifier.height(8.dp))
                        SecondaryButton(
                            "Cancel invitation",
                            { removal = member.id to "CANCELLED" },
                            enabled = !state.busy && device.retirementId == null,
                        )
                    } else {
                        PrimaryButton(
                            "Remove driver",
                            {
                                if (device.onlineManaged) removal = member.id to "REMOVED"
                                else pendingConfirmation = member
                            },
                            enabled = !state.busy && device.retirementId == null,
                            containerColor = DriveRedPressed,
                        )
                    }
                }
                Spacer(Modifier.height(20.dp))
                Text("Add an additional driver", style = MaterialTheme.typography.titleMedium, color = TextPrimary)
                state.checkouts.filter { it.deviceId == device.deviceId }.forEach { checkout ->
                    Spacer(Modifier.height(12.dp))
                    Text(checkout.driverName, style = MaterialTheme.typography.titleSmall, color = TextPrimary)
                    Text(when (checkout.status) {
                        DriverCheckoutStatus.VERIFYING, DriverCheckoutStatus.PENDING -> "Verifying payment"
                        DriverCheckoutStatus.SUCCEEDED -> "Payment successful. Driver added."
                        DriverCheckoutStatus.NEEDS_ATTENTION -> "Payment confirmed. Driver access needs attention."
                        DriverCheckoutStatus.FAILED -> "Payment failed. Find the driver to try again."
                        DriverCheckoutStatus.CANCELLED -> "Payment canceled. Find the driver to try again."
                        DriverCheckoutStatus.EXPIRED -> "Checkout expired. Find the driver to try again."
                    }, color = TextSecondary)
                    if (checkout.isOpen) {
                        checkout.browserUrl?.let { url ->
                            TextButton(onClick = { onOpenCheckout(url) }, enabled = !state.busy) { Text("Resume checkout") }
                        }
                        TextButton(onClick = { onCheckCheckout(checkout.id) }, enabled = !state.busy) { Text("Check status") }
                    }
                }
                Text(
                    if (state.inviteByEmail) "Enter the email address the driver uses for DriveAlert."
                    else "Enter the connection code from the driver’s DriveAlert Account screen.",
                    color = TextSecondary,
                    modifier = Modifier.padding(top = 8.dp),
                )
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = state.inviteInput,
                    onValueChange = onInviteInput,
                    label = { Text(if (state.inviteByEmail) "Email address" else "Driver connection code") },
                    supportingText = state.inviteLookupError?.let { message ->
                        { Text(message, color = TextSecondary, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }) }
                    },
                    keyboardOptions = KeyboardOptions(
                        keyboardType = if (state.inviteByEmail) KeyboardType.Email else KeyboardType.Ascii,
                        capitalization = if (state.inviteByEmail) KeyboardCapitalization.None else KeyboardCapitalization.Characters,
                        autoCorrect = false,
                    ),
                    singleLine = true,
                    enabled = !state.busy,
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(12.dp))
                PrimaryButton(
                    if (state.inviteByEmail) "Search" else "Find Driver",
                    onLookup,
                    enabled = !state.busy && state.inviteInput.isNotBlank(),
                    containerColor = DriveRedPressed,
                )
                TextButton(onClick = { onInviteByEmail(!state.inviteByEmail) }, enabled = !state.busy) {
                    Text(if (state.inviteByEmail) "Use a connection code" else "Search by email")
                }
            }
            Spacer(Modifier.height(24.dp))
            Text("Shared devices", style = MaterialTheme.typography.titleMedium, color = TextPrimary)
            if (sharedDevices.isEmpty()) {
                Text("No shared devices loaded. Refresh online to check your access.", color = TextSecondary, modifier = Modifier.padding(top = 8.dp))
            }
            sharedDevices.forEach { member ->
                HorizontalDivider(Modifier.padding(vertical = 16.dp), color = Border)
                Text(member.deviceDisplayName, style = MaterialTheme.typography.titleMedium, color = TextPrimary)
                Text("${member.status.lowercase().replaceFirstChar { it.uppercase() }} · Device ${member.deviceId.takeLast(6)}", color = TextSecondary)
                if (member.status == "PENDING") {
                    Text("Ask ${member.ownerDisplayName} to activate your access.", color = TextSecondary, modifier = Modifier.padding(top = 8.dp))
                } else if (member.status == "ACTIVE") {
                    Text(
                        "Added by ${member.ownerDisplayName.ifBlank { "Primary driver" }}",
                        color = TextPrimary,
                        modifier = Modifier.padding(top = 8.dp),
                    )
                    details[member.id]?.primaryDriverEmail?.let { email ->
                        Text(email, style = MaterialTheme.typography.bodySmall, color = TextSecondary)
                    }
                    Text(
                        "To connect, go online and open Device Connection in Setup & Device.",
                        color = TextSecondary,
                        modifier = Modifier.padding(top = 8.dp),
                    )
                    Spacer(Modifier.height(8.dp))
                    SecondaryButton("Leave device", { removal = member.id to "LEFT" }, enabled = !state.busy)
                }
            }
            Spacer(Modifier.height(16.dp))
            Text("Each driver's calibration and alert history stay separate.", style = MaterialTheme.typography.bodySmall, color = TextSecondary)
            Spacer(Modifier.height(20.dp))
            SecondaryButton(if (state.busy) "Updating access…" else "Refresh access online", onRefresh, enabled = !state.busy)
        }
    }
    retirementDevice?.let { device ->
        val active = state.overview.managed.filter { it.deviceId == device.deviceId && it.status == "ACTIVE" }
        var successor by remember(device.deviceId) { mutableStateOf<String?>(null) }
        val selected = active.firstOrNull { it.driverUserId == successor }
        AlertDialog(
            onDismissRequest = { retirementDevice = null },
            title = { Text("Retire as primary driver?") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(device.displayName, style = MaterialTheme.typography.titleMedium)
                    Text("Retiring is free. You’ll lose access to this camera and can’t register it again yourself.")
                    Text("To use it again, the new primary driver must add you through a one-time $ADDITIONAL_DRIVER_CHECKOUT_PRICE sandbox checkout. No real charge.")
                    if (active.isEmpty()) {
                        Text("The next driver can register this camera in Device Connection. Pending invitations will end.")
                    } else {
                        Text("Choose the additional driver who will take over.")
                        active.forEach { driver ->
                            val isSelected = driver.driverUserId == successor
                            Row(Modifier.fillMaxWidth().heightIn(min = 48.dp)
                                .selectable(selected = isSelected, role = Role.RadioButton, onClick = { successor = driver.driverUserId }),
                                verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                                RadioButton(selected = isSelected, onClick = null)
                                Spacer(Modifier.width(12.dp))
                                Text(driver.driverDisplayName)
                            }
                        }
                    }
                    Text(if (device.onlineManaged) "Park and stay online to finish."
                        else "Park and stay online, then connect to the camera over Bluetooth to finish.")
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    retirementDevice = null
                    onRetire(RetirementRequest(device.deviceId, device.displayName, selected?.driverUserId, selected?.driverDisplayName,
                        device.registrationId, device.onlineManaged))
                }, enabled = !state.busy && (active.isEmpty() || selected != null)) { Text("Confirm retirement") }
            },
            dismissButton = { TextButton(onClick = { retirementDevice = null }) { Text("Cancel") } },
        )
    }
    state.target?.let { target ->
        val deviceName = state.overview.owned.firstOrNull { it.deviceId == state.selectedDeviceId }?.displayName
        AlertDialog(
            onDismissRequest = { if (!state.busy) onDismiss() },
            title = { Text("Additional driver checkout") },
            text = {
                Column(
                    Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(target.displayName, style = MaterialTheme.typography.titleMedium, color = TextPrimary)
                    deviceName?.let { Text(it, color = TextSecondary) }
                    if (target is DeviceDriverInviteTarget.ByEmail) Text(target.match.email, color = TextSecondary)
                    HorizontalDivider(color = Border)
                    Text("$ADDITIONAL_DRIVER_CHECKOUT_PRICE · One-time payment", style = MaterialTheme.typography.titleSmall, color = TextPrimary)
                    Text(
                        "Sandbox only. No real charge. Use a test card.",
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary,
                    )
                    state.error?.let { Text(it, color = DriveRed) }
                }
            },
            confirmButton = {
                TextButton(onConfirm, enabled = !state.busy, colors = ButtonDefaults.textButtonColors(contentColor = TextPrimary)) {
                    Text(if (state.busy) "Starting checkout…" else "Continue to Maya")
                }
            },
            dismissButton = {
                TextButton(onDismiss, enabled = !state.busy, colors = ButtonDefaults.textButtonColors(contentColor = TextSecondary)) {
                    Text("Cancel")
                }
            },
        )
    }
    pendingConfirmation?.let { member ->
        ConfirmDialog("Remove ${member.driverDisplayName}?",
            "Online access stops first. Tap Finish removal and connect to ${member.deviceDisplayName} over Bluetooth to block offline access. Saved history is kept.",
            "Start removal", onConfirm = {
                pendingConfirmation = null
                onStartRemoval(member)
            }, onDismiss = { pendingConfirmation = null }, actionColor = TextPrimary)
    }
    removal?.let { (id, next) ->
        ConfirmDialog("${if (next == "LEFT") "Leave device" else if (next == "CANCELLED") "Cancel invitation" else "Remove driver"}?",
            "This updates access online. Saved history is kept.",
            "Confirm", onConfirm = { removal = null; onTransition(id, next) }, onDismiss = { removal = null }, actionColor = TextPrimary)
    }
}
