package com.lhordkent.drivealert.ui

import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.delay
import com.lhordkent.drivealert.ui.postauth.HistorySettingsScreen
import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.DirectionsCar
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Mail
import androidx.compose.material.icons.rounded.People
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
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
import androidx.core.content.ContextCompat
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import androidx.navigation.navDeepLink
import com.lhordkent.drivealert.R
import com.lhordkent.drivealert.DriveAlertApplication
import com.lhordkent.drivealert.auth.AuthCallbacks
import com.lhordkent.drivealert.auth.AuthOperationState
import com.lhordkent.drivealert.auth.AuthRoutes
import com.lhordkent.drivealert.auth.AuthSessionState
import com.lhordkent.drivealert.auth.AuthViewModel
import com.lhordkent.drivealert.auth.AuthViewModelFactory
import com.lhordkent.drivealert.auth.AuthenticationEntry
import com.lhordkent.drivealert.detection.DriverVisionUiState
import com.lhordkent.drivealert.detection.DriverVisionViewModel
import com.lhordkent.drivealert.detection.model.MonitoringDetectionResult
import com.lhordkent.drivealert.detection.model.TemporalState
import com.lhordkent.drivealert.postauth.MonitoringScenario
import com.lhordkent.drivealert.provisioning.ProvisioningStage
import com.lhordkent.drivealert.notification.TrustedContactDeviceRegistrationWorker
import com.lhordkent.drivealert.provisioning.WifiProvisioningViewModel
import com.lhordkent.drivealert.postauth.PostAuthUiState
import com.lhordkent.drivealert.postauth.PostAuthViewModel
import com.lhordkent.drivealert.postauth.PostAuthViewModelFactory
import com.lhordkent.drivealert.postauth.UserView
import com.lhordkent.drivealert.data.profile.UserRole
import com.lhordkent.drivealert.data.profile.UserProfileUpdate
import com.lhordkent.drivealert.ui.auth.CreateAccountScreen
import com.lhordkent.drivealert.ui.auth.ForgotPasswordScreen
import com.lhordkent.drivealert.ui.auth.SignInScreen
import com.lhordkent.drivealert.ui.auth.StarterScreen
import com.lhordkent.drivealert.ui.postauth.AboutDriveAlertScreen
import com.lhordkent.drivealert.ui.postauth.AccountScreen
import com.lhordkent.drivealert.ui.postauth.AlertDetailScreen
import com.lhordkent.drivealert.ui.postauth.AlertHistoryScreen
import com.lhordkent.drivealert.ui.postauth.AppNavItem
import com.lhordkent.drivealert.ui.postauth.ChooseViewScreen
import com.lhordkent.drivealert.ui.postauth.CalibrationScreen
import com.lhordkent.drivealert.ui.postauth.CameraAlignmentScreen
import com.lhordkent.drivealert.ui.postauth.DeviceConnectionScreen
import com.lhordkent.drivealert.ui.postauth.DriverContactsScreen
import com.lhordkent.drivealert.ui.postauth.DriverHomeScreen
import com.lhordkent.drivealert.ui.postauth.InviteConnectionScreen
import com.lhordkent.drivealert.ui.postauth.MonitoringPreviewScreen
import com.lhordkent.drivealert.ui.postauth.VisibilityAcknowledgementDialog
import com.lhordkent.drivealert.monitoring.DriverAccessoryMode
import com.lhordkent.drivealert.monitoring.cameraVisibilityPresentation
import com.lhordkent.drivealert.ui.postauth.NotificationSettingsScreen
import com.lhordkent.drivealert.ui.postauth.PostAuthScaffold
import com.lhordkent.drivealert.ui.postauth.RequestsScreen
import com.lhordkent.drivealert.ui.postauth.RootContent
import com.lhordkent.drivealert.ui.postauth.SettingsScreen
import com.lhordkent.drivealert.ui.postauth.SetupDeviceScreen
import com.lhordkent.drivealert.ui.postauth.Stage3SyncRecordDetailScreen
import com.lhordkent.drivealert.ui.postauth.SharedRecordsScreen
import com.lhordkent.drivealert.ui.postauth.TrustedDriversScreen
import com.lhordkent.drivealert.ui.postauth.SentConnectionRequestsScreen
import com.lhordkent.drivealert.ui.postauth.rememberConnectionDetails
import com.lhordkent.drivealert.data.connection.ConnectionContactDetails
import com.lhordkent.drivealert.ui.postauth.WarningSoundScreen
import com.lhordkent.drivealert.ui.theme.Ink

private const val SHOW_MONITORING_ACTIVITY = false

object PostAuthRoutes {
    const val ROLE_CHOICE = "post-auth/choose-view"
    const val DRIVER_SETUP = "driver/setup"
    const val DRIVER_DEVICE_CONNECTION = "driver/setup/connection"
    const val DRIVER_SUBSCRIPTIONS = "driver/settings/subscriptions"
    const val DRIVER_ALIGNMENT = "driver/setup/alignment"
    const val DRIVER_CAMERA_PREVIEW = "driver/camera-preview"
    const val DRIVER_CALIBRATION = "driver/setup/calibration"
    const val DRIVER_HOME = "driver/home"
    const val DRIVER_MONITORING = "driver/monitoring"
    const val DRIVER_ALERTS = "driver/alerts"
    const val DRIVER_ALERT_DETAIL = "driver/alerts/{eventId}"
    const val DRIVER_CONTACTS = "driver/contacts"
    const val DRIVER_INVITE = "driver/contacts/invite"
    const val DRIVER_SENT_REQUESTS = "driver/contacts/sent"
    const val DRIVER_SETTINGS = "driver/settings"
    const val TRUSTED_DRIVERS = "trusted/drivers"
    const val TRUSTED_SHARED = "trusted/drivers/{driverId}"
    const val TRUSTED_ALERT_DETAIL = "trusted/drivers/{driverId}/alerts/{eventId}"
    const val TRUSTED_REQUESTS = "trusted/requests"
    const val TRUSTED_SETTINGS = "trusted/settings"
    const val ACCOUNT = "post-auth/account"
    const val HISTORY_STORAGE = "post-auth/history-storage"
    const val MONITORING_LOGS = "driver/monitoring-logs"
    const val NOTIFICATIONS = "post-auth/notifications"
    const val WARNING_SOUND = "post-auth/warning-sound"
    const val ABOUT = "post-auth/about"

    fun driverAlert(eventId: String) = "driver/alerts/$eventId"
    fun trustedDriver(driverId: String) = "trusted/drivers/$driverId"
}

internal fun restoredRoleDestination(
    role: UserRole?,
    driverSetupComplete: Boolean,
    rememberedView: UserView? = null,
): String = when {
    role == null -> PostAuthRoutes.ROLE_CHOICE
    com.lhordkent.drivealert.postauth.restoredUserView(role, rememberedView) == UserView.TRUSTED_CONTACT -> PostAuthRoutes.TRUSTED_DRIVERS
    driverSetupComplete -> PostAuthRoutes.DRIVER_HOME
    else -> PostAuthRoutes.DRIVER_SETUP
}

private val driverNavItems = listOf(
    AppNavItem(PostAuthRoutes.DRIVER_HOME, "Home", Icons.Rounded.Home),
    AppNavItem(PostAuthRoutes.DRIVER_ALERTS, "Alerts", Icons.Rounded.History),
    AppNavItem(PostAuthRoutes.DRIVER_CONTACTS, "Contacts", Icons.Rounded.People),
    AppNavItem(PostAuthRoutes.DRIVER_SETTINGS, "Settings", Icons.Rounded.Settings),
)

@Composable
fun DriveAlertApp(checkoutReturnOrder: String? = null, onCheckoutReturnHandled: () -> Unit = {}) {
    val application = LocalContext.current.applicationContext as DriveAlertApplication
    val permissionPreferences = remember {
        application.getSharedPreferences("drivealert_permission_prompts", android.content.Context.MODE_PRIVATE)
    }
    var showNotificationExplanation by remember { mutableStateOf(false) }
    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { }
    val requestNotificationPermission = {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(application, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
    }
    val showSetupNotificationPrompt = {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(application, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED &&
            !permissionPreferences.getBoolean("notification_setup_prompt_v2_shown", false)
        ) showNotificationExplanation = true
    }
    val authViewModel: AuthViewModel = viewModel(
        factory = AuthViewModelFactory(
            application.container.userProfileRepository,
            application.container.trustedContactDeviceRegistrar,
            com.lhordkent.drivealert.auth.PendingRegistrationStore(
                application.getSharedPreferences("pending_registration", android.content.Context.MODE_PRIVATE),
            ),
        ),
    )
    val postAuthViewModel: PostAuthViewModel = viewModel(
        factory = PostAuthViewModelFactory(
            application.container.alertRepository,
            application.container.monitoringSessionRepository,
            application.container.userProfileRepository,
            application.container.driverPreferenceRepository,
            application.container.trustedContactRepository,
            application.container.stageSyncRepository,
            application.container.sharedStage3Repository,
            application.container.historyRepository,
            trustedContactEmailDirectory = application.container.trustedContactEmailDirectory,
            userViewPreferenceStore = com.lhordkent.drivealert.postauth.SharedPreferencesUserViewStore(
                application.getSharedPreferences("post_auth_view_preferences", android.content.Context.MODE_PRIVATE),
            ),
        ),
    )
    val historyLifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(authViewModel.sessionState.user?.uid, historyLifecycle) {
        if (authViewModel.sessionState.user == null) return@LaunchedEffect
        historyLifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) { postAuthViewModel.refreshHistory(); delay(60_000) }
        }
    }
    val provisioningViewModel: WifiProvisioningViewModel = viewModel()
    val deviceDriversViewModel: com.lhordkent.drivealert.device.DeviceDriversViewModel = viewModel()
    val visionViewModel: DriverVisionViewModel = viewModel()
    val visionState by visionViewModel.state.collectAsState()
    val provisioningState by provisioningViewModel.state.collectAsState()
    LaunchedEffect(authViewModel.sessionState.user?.uid) {
        if (authViewModel.sessionState.user != null) {
            TrustedContactDeviceRegistrationWorker.schedule(application)
        }
        authViewModel.sessionState.user?.uid?.let(postAuthViewModel::bindLocalData)
        authViewModel.sessionState.user?.let { user ->
            postAuthViewModel.bindCloudProfile(user.uid, user.displayName, user.email)
        }
        authViewModel.sessionState.user?.uid?.let(postAuthViewModel::bindPreferences)
        authViewModel.sessionState.user?.uid?.let(postAuthViewModel::bindConnections)
        authViewModel.sessionState.user?.uid?.let(postAuthViewModel::bindStageSyncRecords)
        provisioningViewModel.bindDriver(authViewModel.sessionState.user?.uid)
        deviceDriversViewModel.bind(authViewModel.sessionState.user?.uid)
        visionViewModel.bindDriver(authViewModel.sessionState.user?.uid)
    }
    LaunchedEffect(authViewModel.sessionState.user?.uid, postAuthViewModel.state.userRole) {
        if (authViewModel.sessionState.user != null &&
            postAuthViewModel.state.userRole in setOf(UserRole.TRUSTED_CONTACT, UserRole.BOTH) &&
            !permissionPreferences.getBoolean("notification_permission_asked", false)
        ) {
            permissionPreferences.edit().putBoolean("notification_permission_asked", true).apply()
            requestNotificationPermission()
        }
    }
    LaunchedEffect(provisioningState.stage) {
        if (provisioningState.stage == ProvisioningStage.PROVISIONED) {
            visionViewModel.startVision()
        }
    }
    DriveAlertApp(
        callbacks = authViewModel.callbacks,
        monitoringLogRepository = application.container.monitoringLogRepository,
        monitoringLogWriter = application.container.monitoringLogWriter,
        operationState = authViewModel.state,
        sessionState = authViewModel.sessionState,
        postAuthState = postAuthViewModel.state,
        visionState = visionState,
        previewFrames = visionViewModel.previewFrame,
        provisioningViewModel = provisioningViewModel,
        deviceDriversViewModel = deviceDriversViewModel,
        checkoutReturnOrder = checkoutReturnOrder,
        onCheckoutReturnHandled = onCheckoutReturnHandled,
        onStartVision = visionViewModel::startVision,
        onRetryDeviceConnection = visionViewModel::retryVisionConnection,
        onConfirmAlignment = visionViewModel::confirmAlignment,
        onDriverRegionChange = visionViewModel::updateDriverRegion,
        onStartCalibration = visionViewModel::startCalibration,
        onBeginCalibrationPhase = visionViewModel::beginCalibrationPhase,
        onPrepareCalibrationPhase = visionViewModel::prepareCalibrationPhase,
        onPreviousCalibrationPhase = visionViewModel::previousCalibrationPhase,
        onCancelCalibration = visionViewModel::cancelCalibration,
        onStartMonitoring = { sound, volume, notificationsEnabled, accessoryMode ->
            visionViewModel.startMonitoring(sound, volume, notificationsEnabled, accessoryMode)
        },
        onContinueDegradedMonitoring = visionViewModel::continueWithDegradedMonitoring,
        onDismissVisibilityAcknowledgement = visionViewModel::dismissVisibilityAcknowledgement,
        onPreviewWarningSound = visionViewModel::previewWarningSound,
        onStopMonitoring = { visionViewModel.stopMonitoring() },
        onDisconnectDevice = {
            visionViewModel.disconnectCurrentSession(provisioningViewModel::resetAfterManualDisconnect)
        },
        onReturnToBleSetup = {
            visionViewModel.returnToBleProvisioning(provisioningViewModel::resetAfterManualDisconnect)
        },
        onOpenBleSetup = { visionViewModel.openBleSetup(provisioningViewModel::resetAfterManualDisconnect) },
        onPrepareSignOut = { onComplete ->
            visionViewModel.prepareForAccountChange {
                provisioningViewModel.resetAfterManualDisconnect()
                onComplete()
            }
        },
        onNavigate = authViewModel::clearMessages,
        onSetAccountEmail = postAuthViewModel::setAccountEmail,
        onSetProfileName = postAuthViewModel::setProfileDisplayName,
        onUpdateProfile = postAuthViewModel::updateProfile,
        onChooseView = postAuthViewModel::chooseView,
        onCompleteSetup = postAuthViewModel::completeDriverSetup,
        onFilterChange = postAuthViewModel::selectAlertFilter,
        onLookupConnectionCode = postAuthViewModel::lookupConnectionCode,
        onLookupConnectionEmail = postAuthViewModel::lookupConnectionEmail,
        loadConnectionDetails = application.container.trustedContactEmailDirectory::connectionContactDetails,
        onSendTrustedContactRequest = postAuthViewModel::sendTrustedContactRequest,
        onClearConnectionInvite = postAuthViewModel::clearConnectionInvite,
        onAcceptTrustedIncomingRequest = postAuthViewModel::acceptTrustedIncomingRequest,
        onDeclineTrustedIncomingRequest = postAuthViewModel::declineTrustedIncomingRequest,
        onCancelDriverOutgoingRequest = postAuthViewModel::cancelDriverOutgoingRequest,
        onRevokeDriverContact = postAuthViewModel::revokeDriverContact,
        onDisconnectDriver = postAuthViewModel::disconnectDriver,
        onMarkSharedRecordsViewed = postAuthViewModel::markSharedRecordsViewed,
        onWarningSoundChange = postAuthViewModel::selectWarningSound,
        onVolumeChange = postAuthViewModel::selectPreferredVolume,
        onNotificationsChange = postAuthViewModel::updateNotifications,
        onPreviewRetention = postAuthViewModel::previewRetention,
        onConfirmRetention = postAuthViewModel::confirmRetention,
        onDismissRetention = postAuthViewModel::dismissRetentionPreview,
        onDeleteAlert = postAuthViewModel::deleteHistoryAlert,
        onClearAlertHistory = postAuthViewModel::clearAlertHistory,
        onDeleteSharedHistory = postAuthViewModel::deleteSharedHistory,
        onRefreshHistory = postAuthViewModel::refreshHistory,
        onRequestNotificationPermission = requestNotificationPermission,
        onShowSetupNotificationPrompt = showSetupNotificationPrompt,
        onClearPostAuth = postAuthViewModel::clearForSignOut,
    )
    if (showNotificationExplanation) {
        AlertDialog(
            onDismissRequest = {
                permissionPreferences.edit().putBoolean("notification_setup_prompt_v2_shown", true).apply()
                showNotificationExplanation = false
            },
            title = { Text("Allow DriveAlert notifications?") },
            text = {
                Text("Notifications can show monitoring status and warning updates when DriveAlert is not visible. The ESP32 speaker remains the primary warning output, so setup can continue without this permission.")
            },
            confirmButton = {
                TextButton(onClick = {
                    val permissionWasAlreadyRequested = permissionPreferences.getBoolean("notification_permission_asked", false)
                    permissionPreferences.edit()
                        .putBoolean("notification_permission_asked", true)
                        .putBoolean("notification_setup_prompt_v2_shown", true)
                        .apply()
                    showNotificationExplanation = false
                    if (permissionWasAlreadyRequested) {
                        application.startActivity(
                            Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                                .putExtra(Settings.EXTRA_APP_PACKAGE, application.packageName)
                                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                        )
                    } else requestNotificationPermission()
                }) { Text(if (permissionPreferences.getBoolean("notification_permission_asked", false)) "Open settings" else "Allow notifications") }
            },
            dismissButton = {
                TextButton(onClick = {
                    permissionPreferences.edit().putBoolean("notification_setup_prompt_v2_shown", true).apply()
                    showNotificationExplanation = false
                }) { Text("Not now") }
            },
        )
    }
}

@Composable
fun DriveAlertApp(
    callbacks: AuthCallbacks,
    operationState: AuthOperationState = AuthOperationState(),
    sessionState: AuthSessionState = AuthSessionState(isResolving = false),
    postAuthState: PostAuthUiState = PostAuthViewModel.seedState(),
    visionState: DriverVisionUiState = DriverVisionUiState(),
    previewFrames: kotlinx.coroutines.flow.StateFlow<com.lhordkent.drivealert.detection.frame.SharedBitmapFrame?>? = null,
    provisioningViewModel: WifiProvisioningViewModel? = null,
    deviceDriversViewModel: com.lhordkent.drivealert.device.DeviceDriversViewModel? = null,
    checkoutReturnOrder: String? = null,
    onCheckoutReturnHandled: () -> Unit = {},
    onStartVision: () -> Unit = {},
    onRetryDeviceConnection: () -> Unit = onStartVision,
    onConfirmAlignment: () -> Unit = {},
    onDriverRegionChange: (com.lhordkent.drivealert.detection.face.DriverRegion) -> Unit = {},
    onStartCalibration: () -> Unit = {},
    onBeginCalibrationPhase: (com.lhordkent.drivealert.detection.model.CalibrationProgress) -> Unit = {},
    onPrepareCalibrationPhase: suspend (com.lhordkent.drivealert.detection.model.CalibrationProgress) -> Boolean = { false },
    onPreviousCalibrationPhase: () -> Unit = {},
    onCancelCalibration: () -> Unit = {},
    onStartMonitoring: (com.lhordkent.drivealert.postauth.WarningSound, com.lhordkent.drivealert.postauth.PreferredVolume, Boolean, DriverAccessoryMode) -> Unit = { _, _, _, _ -> },
    onContinueDegradedMonitoring: () -> Unit = {},
    onDismissVisibilityAcknowledgement: () -> Unit = {},
    onPreviewWarningSound: (com.lhordkent.drivealert.postauth.WarningSound, com.lhordkent.drivealert.postauth.PreferredVolume) -> Unit = { _, _ -> },
    onStopMonitoring: () -> Unit = {},
    onDisconnectDevice: () -> Unit = {},
    onReturnToBleSetup: () -> Unit = {},
    onOpenBleSetup: () -> Unit = {},
    onPrepareSignOut: (() -> Unit) -> Unit = { onComplete -> onComplete() },
    onNavigate: () -> Unit = {},
    onSetAccountEmail: (String) -> Unit = {},
    onSetProfileName: (String) -> Unit = {},
    onUpdateProfile: (UserProfileUpdate) -> Unit = {},
    onChooseView: (UserView) -> Unit = {},
    onCompleteSetup: () -> Unit = {},
    onFilterChange: (com.lhordkent.drivealert.postauth.AlertHistoryFilter) -> Unit = {},
    onLookupConnectionCode: (String) -> Unit = {},
    onLookupConnectionEmail: (String) -> Unit = {},
    loadConnectionDetails: suspend (String, List<String>) -> Map<String, ConnectionContactDetails> = { _, _ -> emptyMap() },
    onSendTrustedContactRequest: () -> Unit = {},
    onClearConnectionInvite: () -> Unit = {},
    onAcceptTrustedIncomingRequest: (String) -> Unit = {},
    onDeclineTrustedIncomingRequest: (String) -> Unit = {},
    onCancelDriverOutgoingRequest: (String) -> Unit = {},
    onRevokeDriverContact: (String) -> Unit = {},
    onDisconnectDriver: (String) -> Unit = {},
    onMarkSharedRecordsViewed: (String) -> Unit = {},
    onWarningSoundChange: (com.lhordkent.drivealert.postauth.WarningSound) -> Unit = {},
    onVolumeChange: (com.lhordkent.drivealert.postauth.PreferredVolume) -> Unit = {},
    onNotificationsChange: (com.lhordkent.drivealert.postauth.NotificationPreferences) -> Unit = {},
    onRequestNotificationPermission: () -> Unit = {},
    onShowSetupNotificationPrompt: () -> Unit = {},
    onPreviewRetention: (Int?) -> Unit = {},
    onConfirmRetention: () -> Unit = {},
    onDismissRetention: () -> Unit = {},
    onDeleteAlert: (String) -> Unit = {},
    onClearAlertHistory: () -> Unit = {},
    onDeleteSharedHistory: (String, String?) -> Unit = { _, _ -> },
    onRefreshHistory: () -> Unit = {},
    onClearPostAuth: () -> Unit = {},
    monitoringLogRepository: com.lhordkent.drivealert.data.monitoringlog.MonitoringLogRepository? = null,
    monitoringLogWriter: com.lhordkent.drivealert.data.monitoringlog.MonitoringLogWriter? = null,
) {
    if (sessionState.isResolving) {
        SessionLoadingScreen()
        return
    }

    if (sessionState.verificationEmail != null) {
        com.lhordkent.drivealert.ui.auth.VerifyEmailScreen(sessionState.verificationEmail, callbacks, operationState)
        return
    }
    val navController = rememberNavController()
    val user = sessionState.user
    var accountCreationNavigationHandled by rememberSaveable(user?.uid, sessionState.entry) { mutableStateOf(false) }
    var logoutInProgress by remember(user?.uid) { mutableStateOf(false) }

    fun logOut() {
        if (logoutInProgress || operationState.isLoading) return
        logoutInProgress = true
        onPrepareSignOut {
            onClearPostAuth()
            callbacks.onSignOut()
        }
    }

    LaunchedEffect(user?.uid, sessionState.entry, postAuthState.userRole, postAuthState.isProfileLoading, postAuthState.driverSetupComplete) {
        // Profile/setup updates must not reopen role choice after the new account has entered the app.
        if (sessionState.entry == AuthenticationEntry.ACCOUNT_CREATED && accountCreationNavigationHandled) return@LaunchedEffect
        if (user == null) {
            navController.navigate(AuthRoutes.STARTER) {
                popUpTo(navController.graph.id) { inclusive = true }
                launchSingleTop = true
            }
        } else {
            onSetAccountEmail(user.email)
            onSetProfileName(user.displayName)
            val destination = when (sessionState.entry) {
                AuthenticationEntry.ACCOUNT_CREATED -> PostAuthRoutes.ROLE_CHOICE
                AuthenticationEntry.FRESH, AuthenticationEntry.RESTORED, AuthenticationEntry.NONE ->
                    if (postAuthState.isProfileLoading) null else restoredRoleDestination(postAuthState.userRole, postAuthState.driverSetupComplete, postAuthState.activeView)
            }
            destination?.let {
                navController.navigate(it) {
                    popUpTo(navController.graph.id) { inclusive = true }
                    launchSingleTop = true
                }
                if (sessionState.entry == AuthenticationEntry.ACCOUNT_CREATED) accountCreationNavigationHandled = true
            }
        }
    }

    LaunchedEffect(checkoutReturnOrder, user?.uid, postAuthState.isProfileLoading, postAuthState.userRole) {
        val order = checkoutReturnOrder ?: return@LaunchedEffect
        if (user == null || postAuthState.isProfileLoading) return@LaunchedEffect
        val viewModel = deviceDriversViewModel ?: return@LaunchedEffect
        if (postAuthState.userRole == UserRole.DRIVER || postAuthState.userRole == UserRole.BOTH) {
            viewModel.bind(user.uid)
            navController.navigate(PostAuthRoutes.DRIVER_SUBSCRIPTIONS) { launchSingleTop = true }
            viewModel.checkCheckout(order)
        }
        onCheckoutReturnHandled()
    }

    Surface(color = MaterialTheme.colorScheme.background) {
        NavHost(navController = navController, startDestination = AuthRoutes.STARTER) {
            authGraph(navController, callbacks, operationState, onNavigate)

            composable(PostAuthRoutes.ROLE_CHOICE) {
                ChooseViewScreen(
                    onDriver = {
                        onChooseView(UserView.DRIVER)
                        navController.navigate(if (postAuthState.driverSetupComplete) PostAuthRoutes.DRIVER_HOME else PostAuthRoutes.DRIVER_SETUP)
                    },
                    onTrustedContact = {
                        onChooseView(UserView.TRUSTED_CONTACT)
                        navController.navigate(PostAuthRoutes.TRUSTED_DRIVERS)
                    },
                )
            }
            composable(PostAuthRoutes.DRIVER_SETUP) {
                SetupDeviceScreen(
                    onContinue = {
                        onCompleteSetup()
                        navController.navigate(PostAuthRoutes.DRIVER_HOME) {
                            popUpTo(PostAuthRoutes.DRIVER_SETUP) { inclusive = true }
                            launchSingleTop = true
                        }
                    },
                    onDeviceConnection = { navController.navigate(PostAuthRoutes.DRIVER_DEVICE_CONNECTION) },
                    onCameraAlignment = { navController.navigate(PostAuthRoutes.DRIVER_ALIGNMENT) },
                    onCalibration = { navController.navigate(PostAuthRoutes.DRIVER_CALIBRATION) },
                    onShowNotificationPrompt = onShowSetupNotificationPrompt,
                    onBack = if (postAuthState.driverSetupComplete) ({ navController.popBackStack() }) else null,
                    vision = visionState,
                )
            }
            composable(PostAuthRoutes.DRIVER_DEVICE_CONNECTION) {
                DeviceConnectionScreen(
                    onBack = {
                        provisioningViewModel?.exitDriverAction()
                        navController.popBackStack()
                    },
                    provisioningViewModel = provisioningViewModel,
                    vision = visionState,
                    onManageDeviceAccess = {
                        provisioningViewModel?.exitDriverAction()
                        navController.navigate(PostAuthRoutes.DRIVER_SUBSCRIPTIONS) { launchSingleTop = true }
                    },
                    onDisconnect = onDisconnectDevice,
                    onRetryConnection = onRetryDeviceConnection,
                    onReturnToBleSetup = onReturnToBleSetup,
                    onOpenBleSetup = onOpenBleSetup,
                )
            }
            composable(PostAuthRoutes.DRIVER_CAMERA_PREVIEW) {
                com.lhordkent.drivealert.ui.postauth.CameraPreviewScreen(
                    vision = visionState,
                    previewFrames = previewFrames,
                    onStartVision = onStartVision,
                    onBack = navController::popBackStack,
                )
            }
            composable(PostAuthRoutes.DRIVER_SUBSCRIPTIONS) {
                com.lhordkent.drivealert.ui.postauth.ScrollableScreen("Driver Management", navController::popBackStack) {
                    deviceDriversViewModel?.let {
                        com.lhordkent.drivealert.ui.postauth.DeviceDriversPanel(
                            it, sessionState.user?.uid,
                            onFinishRemoval = { member ->
                                provisioningViewModel?.beginRemoval(member)
                                navController.navigate(PostAuthRoutes.DRIVER_DEVICE_CONNECTION) { launchSingleTop = true }
                            },
                            onResumeRetirement = { request ->
                                provisioningViewModel?.beginRetirement(request)
                                navController.navigate(PostAuthRoutes.DRIVER_DEVICE_CONNECTION) { launchSingleTop = true }
                            },
                            onRetire = { request ->
                                if (request.onlineManaged) {
                                    onOpenBleSetup()
                                    it.retireOnline(request)
                                } else {
                                    provisioningViewModel?.beginRetirement(request)
                                    navController.navigate(PostAuthRoutes.DRIVER_DEVICE_CONNECTION) { launchSingleTop = true }
                                }
                            },
                        )
                    }
                }
            }
            composable(PostAuthRoutes.DRIVER_ALIGNMENT) {
                CameraAlignmentScreen(
                    vision = visionState,
                    previewFrames = previewFrames,
                    onStartVision = onStartVision,
                    onConfirmAlignment = onConfirmAlignment,
                    onDriverRegionChange = onDriverRegionChange,
                    onBack = navController::popBackStack,
                )
            }
            composable(PostAuthRoutes.DRIVER_CALIBRATION) {
                CalibrationScreen(
                    vision = visionState,
                    previewFrames = previewFrames,
                    onStartVision = onStartVision,
                    onStartCalibration = onStartCalibration,
                    onBeginPhase = onBeginCalibrationPhase,
                    onPreparePhase = onPrepareCalibrationPhase,
                    onPreviousPhase = onPreviousCalibrationPhase,
                    onCancel = onCancelCalibration,
                    onBack = navController::popBackStack,
                )
            }
            composable(PostAuthRoutes.DRIVER_HOME) {
                DriverRoot(navController, PostAuthRoutes.DRIVER_HOME, "Driver Home") {
                    DriverHomeScreen(
                        state = postAuthState,
                        vision = visionState,
                        onStartMonitoring = { accessoryMode ->
                            when {
                                visionState.streamState != com.lhordkent.drivealert.detection.frame.StreamConnectionState.CONNECTED ->
                                    navController.navigate(PostAuthRoutes.DRIVER_DEVICE_CONNECTION)
                                !visionState.alignmentConfirmed -> navController.navigate(PostAuthRoutes.DRIVER_ALIGNMENT)
                                visionState.activeCalibration == null -> navController.navigate(PostAuthRoutes.DRIVER_CALIBRATION)
                                else -> onStartMonitoring(
                                    postAuthState.warningSound,
                                    postAuthState.preferredVolume,
                                    postAuthState.notifications.warningAlerts,
                                    accessoryMode,
                                )
                            }
                        },
                        onStopMonitoring = onStopMonitoring,
                        onPreviewCamera = { navController.navigate(PostAuthRoutes.DRIVER_CAMERA_PREVIEW) },
                        onSetupDevice = { navController.navigate(PostAuthRoutes.DRIVER_SETUP) },
                        onOpenAlerts = { navigateRoot(navController, PostAuthRoutes.DRIVER_ALERTS, PostAuthRoutes.DRIVER_HOME) },
                    )
                }
            }
            composable(PostAuthRoutes.DRIVER_MONITORING) {
                if (!SHOW_MONITORING_ACTIVITY) {
                    // Older versions may have saved this screen in the navigation stack.
                    LaunchedEffect(Unit) { navController.popBackStack() }
                    return@composable
                }
                LaunchedEffect(Unit) { onStartVision() }
                MonitoringPreviewScreen(
                    vision = visionState,
                    previewFrames = previewFrames,
                    scenario = visionState.detection.toMonitoringScenario(),
                    monitoring = visionState.monitoring,
                    onExit = navController::popBackStack,
                    detectionResult = visionState.detection,
                    faceAttributes = visionState.faceAttributes,
                    accessoryMode = visionState.accessoryMode,
                    cameraVisibility = cameraVisibilityPresentation(
                        streamState = visionState.streamState,
                        scenario = visionState.detection.toMonitoringScenario(),
                        hasFreshDetection = visionState.detection != null,
                        lowLight = visionState.lowLight,
                        pendingIssue = visionState.visibilityIssue,
                        headAvailable = visionState.detection?.head?.state != TemporalState.UNAVAILABLE,
                        lighting = visionState.lighting,
                        driverTracking = visionState.driverTracking,
                        alignmentConfirmed = visionState.alignmentConfirmed,
                    ),
                    ambientLuminance = visionState.ambientLuminance,
                    smoothedLuminance = visionState.smoothedLuminance,
                    lighting = visionState.lighting,
                )
            }
            composable(PostAuthRoutes.DRIVER_ALERTS) {
                LaunchedEffect(Unit) { onRefreshHistory() }
                DriverRoot(navController, PostAuthRoutes.DRIVER_ALERTS, "Alert History") {
                    AlertHistoryScreen(
                        postAuthState.driverAlerts,
                        postAuthState.driverSyncRecords,
                        postAuthState.alertFilter,
                        onFilterChange,
                        insights = postAuthState.alertInsights,
                        errorMessage = postAuthState.localDataErrorMessage,
                        isLoading = postAuthState.isLocalDataLoading,
                        onClearHistory = onClearAlertHistory,
                        historyBusy = postAuthState.historyBusy,
                        historyError = postAuthState.historyError,
                        historyMessage = postAuthState.historyMessage,
                    ) {
                        navController.navigate(PostAuthRoutes.driverAlert(it))
                    }
                }
            }
            composable(
                route = PostAuthRoutes.DRIVER_ALERT_DETAIL,
                arguments = listOf(navArgument("eventId") { type = NavType.StringType }),
            ) { entry ->
                val eventId = entry.arguments?.getString("eventId")
                val event = postAuthState.driverAlerts.firstOrNull { it.id == eventId }
                if (event != null) AlertDetailScreen(
                    event = event,
                    onDelete = { onDeleteAlert(event.id); navController.popBackStack() },
                    canDelete = !postAuthState.historyBusy && postAuthState.monitoringSessions.any { it.id == event.sessionId && it.status in listOf("Completed", "Interrupted") },
                    syncRecords = postAuthState.driverSyncRecords.filter { it.sessionId != null && it.sessionId == event.sessionId },
                    onBack = navController::popBackStack,
                )
                else com.lhordkent.drivealert.ui.postauth.ScrollableScreen("Alert Detail", navController::popBackStack) {
                    Text("This record is no longer in your history.")
                }
            }
            composable(PostAuthRoutes.DRIVER_CONTACTS) {
                DriverRoot(navController, PostAuthRoutes.DRIVER_CONTACTS, "Trusted Contacts") {
                    DriverContactsScreen(
                        contacts = postAuthState.approvedContacts,
                        onInvite = { navController.navigate(PostAuthRoutes.DRIVER_INVITE) },
                        onSentRequests = { navController.navigate(PostAuthRoutes.DRIVER_SENT_REQUESTS) },
                        onRemove = onRevokeDriverContact,
                        details = rememberConnectionDetails(
                            sessionState.user?.uid,
                            postAuthState.approvedContacts.map { it.id },
                            loadConnectionDetails,
                        ),
                        isLoading = postAuthState.driverConnectionsLoading,
                        actionInProgressIds = postAuthState.connectionActionInProgressIds,
                        cloudErrorMessage = postAuthState.cloudConnectionErrorMessage,
                    )
                }
            }
            composable(PostAuthRoutes.DRIVER_SENT_REQUESTS) {
                SentConnectionRequestsScreen(
                    outgoing = postAuthState.driverOutgoingRequests,
                    onCancel = onCancelDriverOutgoingRequest,
                    onBack = navController::popBackStack,
                    isLoading = postAuthState.driverConnectionsLoading,
                    actionInProgressIds = postAuthState.connectionActionInProgressIds,
                    cloudErrorMessage = postAuthState.cloudConnectionErrorMessage,
                )
            }
            composable(PostAuthRoutes.DRIVER_INVITE) {
                InviteConnectionScreen(
                    inviteState = postAuthState.connectionInvite,
                    onLookup = onLookupConnectionCode,
                    onLookupEmail = onLookupConnectionEmail,
                    onSend = onSendTrustedContactRequest,
                    onClear = onClearConnectionInvite,
                    onBack = navController::popBackStack,
                )
            }
            composable(PostAuthRoutes.DRIVER_SETTINGS) {
                DriverRoot(navController, PostAuthRoutes.DRIVER_SETTINGS, "Driver Settings") {
                    SettingsScreen(
                        view = UserView.DRIVER,
                        onMonitoringActivity = if (SHOW_MONITORING_ACTIVITY) {
                            { navController.navigate(PostAuthRoutes.DRIVER_MONITORING) }
                        } else {
                            null
                        },
                        onSwitchView = {
                            onChooseView(UserView.TRUSTED_CONTACT)
                            navController.navigate(PostAuthRoutes.TRUSTED_DRIVERS) {
                                popUpTo(PostAuthRoutes.DRIVER_HOME) { inclusive = true }
                            }
                        },
                        onAccount = { navController.navigate(PostAuthRoutes.ACCOUNT) },
                        onSetupDevice = { navController.navigate(PostAuthRoutes.DRIVER_SETUP) },
                        onSubscriptions = { navController.navigate(PostAuthRoutes.DRIVER_SUBSCRIPTIONS) },
                        onNotifications = { navController.navigate(PostAuthRoutes.NOTIFICATIONS) },
                        onHistory = { navController.navigate(PostAuthRoutes.HISTORY_STORAGE) },
                        onMonitoringLogs = { navController.navigate(PostAuthRoutes.MONITORING_LOGS) },
                        onWarningSound = { navController.navigate(PostAuthRoutes.WARNING_SOUND) },
                        onAbout = { navController.navigate(PostAuthRoutes.ABOUT) },
                        onLogout = ::logOut,
                    )
                }
            }
            composable(PostAuthRoutes.TRUSTED_DRIVERS) {
                TrustedRoot(navController, postAuthState, PostAuthRoutes.TRUSTED_DRIVERS, "Connected Drivers") {
                    TrustedDriversScreen(
                        drivers = postAuthState.connectedDrivers,
                        onDriverSelected = { navController.navigate(PostAuthRoutes.trustedDriver(it)) },
                        onRemove = onDisconnectDriver,
                        details = rememberConnectionDetails(
                            sessionState.user?.uid,
                            postAuthState.connectedDrivers.map { it.connectionId },
                            loadConnectionDetails,
                        ),
                        isLoading = postAuthState.trustedConnectionsLoading,
                        actionInProgressIds = postAuthState.connectionActionInProgressIds,
                        cloudErrorMessage = postAuthState.cloudConnectionErrorMessage,
                    )
                }
            }
            composable(
                route = PostAuthRoutes.TRUSTED_SHARED,
                arguments = listOf(navArgument("driverId") { type = NavType.StringType }),
                deepLinks = listOf(navDeepLink { uriPattern = "drivealert://trusted/drivers/{driverId}" }),
            ) { entry ->
                val driverId = entry.arguments?.getString("driverId")
                val driver = postAuthState.connectedDrivers.firstOrNull { it.id == driverId }
                LaunchedEffect(driverId) { onRefreshHistory(); driverId?.let(onMarkSharedRecordsViewed) }
                if (driver != null) SharedRecordsScreen(
                    driver = driver,
                    onClearHistory = { onDeleteSharedHistory(driver.id, null) },
                    historyBusy = postAuthState.historyBusy,
                    historyError = postAuthState.historyError,
                    historyMessage = postAuthState.historyMessage,
                    onBack = navController::popBackStack,
                )
            }
            composable(
                route = PostAuthRoutes.TRUSTED_ALERT_DETAIL,
                arguments = listOf(
                    navArgument("driverId") { type = NavType.StringType },
                    navArgument("eventId") { type = NavType.StringType },
                ),
            ) { entry ->
                val driver = postAuthState.connectedDrivers.firstOrNull { it.id == entry.arguments?.getString("driverId") }
                val record = driver?.sharedRecords?.firstOrNull { it.id == entry.arguments?.getString("eventId") }
                if (record != null) Stage3SyncRecordDetailScreen(record, onBack = navController::popBackStack,
                    deleteEnabled = !postAuthState.historyBusy,
                    onDelete = { onDeleteSharedHistory(driver.id, record.id); navController.popBackStack() })
                else com.lhordkent.drivealert.ui.postauth.ScrollableScreen("Shared Record", navController::popBackStack) {
                    Text("This record is no longer in your history.")
                }
            }
            composable(PostAuthRoutes.TRUSTED_REQUESTS) {
                TrustedRoot(navController, postAuthState, PostAuthRoutes.TRUSTED_REQUESTS, "Requests") {
                    RequestsScreen(
                        incoming = postAuthState.trustedIncomingRequests,
                        onAccept = onAcceptTrustedIncomingRequest,
                        onDecline = onDeclineTrustedIncomingRequest,
                        isLoading = postAuthState.trustedConnectionsLoading,
                        actionInProgressIds = postAuthState.connectionActionInProgressIds,
                        cloudErrorMessage = postAuthState.cloudConnectionErrorMessage,
                    )
                }
            }
            composable(PostAuthRoutes.TRUSTED_SETTINGS) {
                TrustedRoot(navController, postAuthState, PostAuthRoutes.TRUSTED_SETTINGS, "Trusted Contact Settings") {
                    SettingsScreen(
                        view = UserView.TRUSTED_CONTACT,
                        onSwitchView = {
                            onChooseView(UserView.DRIVER)
                            navController.navigate(if (postAuthState.driverSetupComplete) PostAuthRoutes.DRIVER_HOME else PostAuthRoutes.DRIVER_SETUP) {
                                popUpTo(PostAuthRoutes.TRUSTED_DRIVERS) { inclusive = true }
                            }
                        },
                        onAccount = { navController.navigate(PostAuthRoutes.ACCOUNT) },
                        onSetupDevice = {},
                        onNotifications = { navController.navigate(PostAuthRoutes.NOTIFICATIONS) },
                        onHistory = { navController.navigate(PostAuthRoutes.HISTORY_STORAGE) },
                        onWarningSound = {},
                        onAbout = { navController.navigate(PostAuthRoutes.ABOUT) },
                        onLogout = ::logOut,
                    )
                }
            }
            composable(PostAuthRoutes.ACCOUNT) {
                AccountScreen(
                    firstName = postAuthState.profileFirstName,
                    middleName = postAuthState.profileMiddleName,
                    lastName = postAuthState.profileLastName,
                    suffix = postAuthState.profileSuffix.orEmpty(),
                    phoneNumber = postAuthState.profilePhoneNumber,
                    displayName = postAuthState.profileDisplayName.ifBlank { user?.displayName.orEmpty() },
                    email = user?.email.orEmpty(),
                    connectionCode = postAuthState.connectionCode,
                    profileErrorMessage = postAuthState.profileErrorMessage,
                    isProfileUpdating = postAuthState.isProfileUpdating,
                    profileUpdateSuccessMessage = postAuthState.profileUpdateSuccessMessage,
                    profileUpdateErrorMessage = postAuthState.profileUpdateErrorMessage,
                    onUpdateProfile = onUpdateProfile,
                    onBack = navController::popBackStack,
                )
            }
            composable(PostAuthRoutes.HISTORY_STORAGE) {
                LaunchedEffect(Unit) { onRefreshHistory() }
                HistorySettingsScreen(postAuthState, onPreviewRetention, onConfirmRetention, onDismissRetention, navController::popBackStack)
            }
            composable(PostAuthRoutes.MONITORING_LOGS) {
                if (user != null && postAuthState.activeView == UserView.DRIVER &&
                    postAuthState.userRole in setOf(UserRole.DRIVER, UserRole.BOTH) &&
                    monitoringLogRepository != null && monitoringLogWriter != null) {
                    com.lhordkent.drivealert.ui.postauth.MonitoringLogsScreen(user.uid,
                        monitoringLogRepository, monitoringLogWriter, navController::popBackStack)
                } else LaunchedEffect(Unit) { navController.popBackStack() }
            }
            composable(PostAuthRoutes.NOTIFICATIONS) {
                NotificationSettingsScreen(
                    postAuthState.activeView,
                    postAuthState.notifications,
                    onPreferencesChange = onNotificationsChange,
                    onRequestNotificationPermission = onRequestNotificationPermission,
                    onBack = navController::popBackStack,
                )
            }
            composable(PostAuthRoutes.WARNING_SOUND) {
                WarningSoundScreen(
                    selectedSound = postAuthState.warningSound,
                    selectedVolume = postAuthState.preferredVolume,
                    onSoundSelected = onWarningSoundChange,
                    onVolumeSelected = onVolumeChange,
                    onBack = navController::popBackStack,
                    previewDelivery = visionState.warningPreviewDelivery,
                    onPreviewSelection = onPreviewWarningSound,
                )
            }
            composable(PostAuthRoutes.ABOUT) { AboutDriveAlertScreen(navController::popBackStack) }
        }
    }
    if (logoutInProgress) {
        Dialog(
            onDismissRequest = {},
            properties = DialogProperties(dismissOnBackPress = false, dismissOnClickOutside = false),
        ) {
            Surface(shape = MaterialTheme.shapes.large) {
                Row(
                    modifier = Modifier.padding(24.dp),
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    CircularProgressIndicator(modifier = Modifier.size(24.dp))
                    Text("Logging out…", style = MaterialTheme.typography.bodyLarge)
                }
            }
        }
    } else {
        visionState.visibilityAcknowledgementRequired?.let { issue ->
            VisibilityAcknowledgementDialog(
                issue = issue,
                onContinueLimited = onContinueDegradedMonitoring,
                onRestoreVisibility = onDismissVisibilityAcknowledgement,
            )
        }
    }
}

private fun MonitoringDetectionResult?.toMonitoringScenario(): MonitoringScenario = when {
    this == null || !faceDetected -> MonitoringScenario.FACE_TRACKING_UNAVAILABLE
    listOf(eye, yawn, head).count { it.state != TemporalState.UNAVAILABLE } < 2 -> MonitoringScenario.EYE_AND_YAWNING_UNAVAILABLE
    eye.state == TemporalState.UNAVAILABLE -> MonitoringScenario.EYE_UNAVAILABLE
    yawn.state == TemporalState.UNAVAILABLE -> MonitoringScenario.YAWNING_UNAVAILABLE
    else -> MonitoringScenario.NORMAL
}

private fun androidx.navigation.NavGraphBuilder.authGraph(
    navController: NavHostController,
    callbacks: AuthCallbacks,
    operationState: AuthOperationState,
    onNavigate: () -> Unit,
) {
    composable(AuthRoutes.STARTER) {
        StarterScreen(
            state = operationState,
            onSignIn = { onNavigate(); navController.navigate(AuthRoutes.SIGN_IN) { launchSingleTop = true } },
            onCreateAccount = { onNavigate(); navController.navigate(AuthRoutes.CREATE_ACCOUNT) { launchSingleTop = true } },
        )
    }
    composable(AuthRoutes.SIGN_IN) {
        SignInScreen(
            callbacks = callbacks,
            state = operationState,
            onForgotPassword = { onNavigate(); navController.navigate(AuthRoutes.FORGOT_PASSWORD) { launchSingleTop = true } },
            onCreateAccount = { onNavigate(); navController.navigate(AuthRoutes.CREATE_ACCOUNT) { launchSingleTop = true } },
        )
    }
    composable(AuthRoutes.CREATE_ACCOUNT) {
        CreateAccountScreen(
            callbacks = callbacks,
            state = operationState,
            onSignIn = { onNavigate(); navController.navigate(AuthRoutes.SIGN_IN) { launchSingleTop = true } },
        )
    }
    composable(AuthRoutes.FORGOT_PASSWORD) {
        ForgotPasswordScreen(
            callbacks = callbacks,
            state = operationState,
            onBackToSignIn = {
                onNavigate()
                if (!navController.popBackStack(AuthRoutes.SIGN_IN, inclusive = false)) {
                    navController.navigate(AuthRoutes.SIGN_IN) { launchSingleTop = true }
                }
            },
        )
    }
}

@Composable
private fun DriverRoot(
    navController: NavHostController,
    selectedRoute: String,
    title: String,
    content: @Composable () -> Unit,
) {
    PostAuthScaffold(title, driverNavItems, selectedRoute, { navigateRoot(navController, it, PostAuthRoutes.DRIVER_HOME) }) { padding ->
        RootContent(padding) { content() }
    }
}

@Composable
private fun TrustedRoot(
    navController: NavHostController,
    state: PostAuthUiState,
    selectedRoute: String,
    title: String,
    content: @Composable () -> Unit,
) {
    val navItems = listOf(
        AppNavItem(PostAuthRoutes.TRUSTED_DRIVERS, "Drivers", Icons.Rounded.Groups),
        AppNavItem(PostAuthRoutes.TRUSTED_REQUESTS, "Requests", Icons.Rounded.Mail, state.trustedIncomingRequests.size),
        AppNavItem(PostAuthRoutes.TRUSTED_SETTINGS, "Settings", Icons.Rounded.Settings),
    )
    PostAuthScaffold(title, navItems, selectedRoute, { navigateRoot(navController, it, PostAuthRoutes.TRUSTED_DRIVERS) }) { padding ->
        RootContent(padding) { content() }
    }
}

private fun navigateRoot(navController: NavHostController, route: String, graphStart: String) {
    navController.navigate(route) {
        launchSingleTop = true
        restoreState = true
        popUpTo(graphStart) { saveState = true }
    }
}

@Composable
private fun SessionLoadingScreen() {
    Box(Modifier.fillMaxSize().background(Ink), contentAlignment = Alignment.Center) {
        Image(
            painter = painterResource(R.drawable.drivealert_logo),
            contentDescription = "DriveAlert",
            modifier = Modifier.size(72.dp),
        )
    }
}
