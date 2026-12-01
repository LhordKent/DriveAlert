package com.lhordkent.drivealert.postauth

import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.runtime.mutableStateOf
import androidx.lifecycle.viewmodel.compose.viewModel
import com.lhordkent.drivealert.auth.AuthCallbacks
import com.lhordkent.drivealert.auth.AuthSessionState
import com.lhordkent.drivealert.auth.AuthenticatedUser
import com.lhordkent.drivealert.auth.AuthenticationEntry
import com.lhordkent.drivealert.monitoring.ActiveMonitoringState
import com.lhordkent.drivealert.monitoring.WarningDeliveryStatus
import com.lhordkent.drivealert.ui.DriveAlertApp
import com.lhordkent.drivealert.data.profile.UserRole
import com.lhordkent.drivealert.ui.postauth.AlertDetailScreen
import com.lhordkent.drivealert.ui.postauth.AlertHistoryScreen
import com.lhordkent.drivealert.ui.postauth.ScrollableScreen
import com.lhordkent.drivealert.ui.postauth.MonitoringPreviewScreen
import com.lhordkent.drivealert.ui.postauth.DriverHomeScreen
import com.lhordkent.drivealert.detection.DriverVisionUiState
import com.lhordkent.drivealert.detection.frame.StreamConnectionState
import com.lhordkent.drivealert.detection.model.CalibrationResult
import com.lhordkent.drivealert.ui.postauth.Stage3SyncRecordDetailScreen
import com.lhordkent.drivealert.ui.postauth.RequestsScreen
import com.lhordkent.drivealert.ui.postauth.WarningSoundScreen
import com.lhordkent.drivealert.ui.theme.DriveAlertTheme
import org.junit.Rule
import org.junit.Test
import org.junit.Assert.assertEquals

class PostAuthFlowTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun newAccountStaysOnHomeAfterSetupAndCannotBypassMonitoringRequirements() {
        launchSignedIn(AuthenticationEntry.ACCOUNT_CREATED)

        composeRule.onNodeWithText("Choose your view").assertIsDisplayed()
        composeRule.onNodeWithText("Continue as Driver").performScrollTo().performClick()
        composeRule.onNodeWithText("Set up DriveAlert").assertIsDisplayed()
        composeRule.onNodeWithText("Device connection").performScrollTo().performClick()
        composeRule.onNodeWithText("Connect your DriveAlert camera").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("Back").performClick()
        composeRule.onNodeWithText("Driver calibration").performScrollTo().performClick()
        composeRule.onNodeWithText("Personalized calibration").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("Back").performClick()
        composeRule.onNodeWithText("Continue to Home").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Setup needed").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Choose your view").assertDoesNotExist()
        composeRule.onNodeWithText("Start Monitoring").performScrollTo().performClick()
        composeRule.onNodeWithText("Connect your DriveAlert camera").assertIsDisplayed()
    }

    @Test
    fun freshAuthenticationConnectsTrustedContactNavigation() {
        launchSignedIn(AuthenticationEntry.ACCOUNT_CREATED)

        composeRule.onNodeWithText("Continue as Trusted Contact").performScrollTo().performClick()
        composeRule.onNodeWithText("Connected Drivers").assertIsDisplayed()
        composeRule.onNodeWithText("Adrian Cruz").performScrollTo().performClick()
        composeRule.onNodeWithText("Stage 3 synchronization timeline").assertIsDisplayed()
        val alert = composeRule.onNodeWithText("Prolonged Eye Closure")
        alert.performScrollTo().assertIsDisplayed()
        alert.assert(hasClickAction().not())
        composeRule.onNodeWithText("Clear history").performScrollTo().assertIsDisplayed()
        captureNavigationScreen("shared-alert-history")
    }

    @Test
    fun everyMonitoringAvailabilityScenarioHasPlainLanguageStatus() {
        val expected = mapOf(
            MonitoringScenario.NORMAL to "Monitoring active",
            MonitoringScenario.EYE_UNAVAILABLE to "Eye monitoring is unavailable",
            MonitoringScenario.YAWNING_UNAVAILABLE to "Yawning monitoring is unavailable",
            MonitoringScenario.EYE_AND_YAWNING_UNAVAILABLE to "Two or more monitoring signs are unavailable",
            MonitoringScenario.FACE_TRACKING_UNAVAILABLE to "Face not visible. Check camera position",
        )
        val selected = mutableStateOf(MonitoringScenario.NORMAL)
        composeRule.setContent {
            DriveAlertTheme {
                MonitoringPreviewScreen(
                    scenario = selected.value,
                    monitoring = ActiveMonitoringState(isActive = true),
                    onExit = {},
                )
            }
        }
        expected.forEach { (scenario, text) ->
            composeRule.runOnIdle { selected.value = scenario }
            composeRule.onNodeWithText(text, substring = true).performScrollTo().assertIsDisplayed()
        }
    }

    @Test
    fun monitoringPreviewCanPresentEveryLiveWarningStage() {
        val darkTheme = mutableStateOf(true)
        val monitoring = mutableStateOf(
            ActiveMonitoringState(
                isActive = true,
                currentStage = WarningStage.STAGE_1,
                confirmedEventCount = 3,
                latestSigns = setOf(VisibleSign.YAWNING),
                warningDelivery = WarningDeliveryStatus.HARDWARE_PENDING,
            ),
        )
        composeRule.setContent {
            DriveAlertTheme(darkTheme = darkTheme.value) {
                MonitoringPreviewScreen(MonitoringScenario.NORMAL, monitoring.value, {})
            }
        }

        for (dark in listOf(true, false)) {
            composeRule.runOnIdle {
                darkTheme.value = dark
                monitoring.value = monitoring.value.copy(currentStage = WarningStage.STAGE_1)
            }
            composeRule.onNodeWithText("Warning Stage 1").performScrollTo().assertIsDisplayed()
            composeRule.onNodeWithText("3").performScrollTo().assertIsDisplayed()
            composeRule.onNodeWithText("Yawning").performScrollTo().assertIsDisplayed()
            composeRule.onNodeWithText("Onboard speaker delivery pending", substring = true).performScrollTo().assertIsDisplayed()
            composeRule.runOnIdle { monitoring.value = monitoring.value.copy(currentStage = WarningStage.STAGE_2) }
            composeRule.onNodeWithText("fixed rest advisory", substring = true).performScrollTo().assertIsDisplayed()
            composeRule.runOnIdle { monitoring.value = monitoring.value.copy(currentStage = WarningStage.STAGE_3) }
            composeRule.onNodeWithText("Maximum Driver warning", substring = true).performScrollTo().assertIsDisplayed()
        }
    }

    @Test
    fun driverHomeSeparatesMonitoringToggleFromCameraPreview() {
        var startCount = 0
        var stopCount = 0
        var activityCount = 0
        var accessoryMode = com.lhordkent.drivealert.monitoring.DriverAccessoryMode.NONE
        val active = mutableStateOf(false)
        val calibration = CalibrationResult(
            calibrationId = "test", schemaVersion = 3, calibratedAtTimestampMs = 1,
            neutralEar = 0.3, closedEyeEar = 0.1, earThreshold = 0.2,
            neutralMar = 0.1, openMouthMar = 0.5, marThreshold = 0.3,
            neutralHeadPitchDegrees = 0.0, downwardPitchMultiplier = 1.0,
        )
        composeRule.setContent {
            DriveAlertTheme {
                DriverHomeScreen(
                    state = PostAuthUiState(),
                    vision = DriverVisionUiState(
                        streamState = StreamConnectionState.CONNECTED,
                        activeCalibration = calibration,
                        alignmentConfirmed = true,
                        monitoring = ActiveMonitoringState(isActive = active.value),
                    ),
                    onStartMonitoring = { selected -> accessoryMode = selected; startCount++; active.value = true },
                    onStopMonitoring = { stopCount++; active.value = false },
                    onPreviewCamera = { activityCount++ },
                    onSetupDevice = {},
                    onOpenAlerts = {},
                )
            }
        }

        composeRule.onNodeWithText("Start Monitoring").performClick()
        composeRule.onNodeWithText("Face mask").performClick()
        composeRule.onNodeWithText("Start monitoring").performClick()
        composeRule.onNodeWithText("Stop Monitoring").assertIsDisplayed()
        composeRule.onNodeWithText("Preview Camera").performClick()
        composeRule.onNodeWithText("Stop Monitoring").performClick()
        composeRule.runOnIdle {
            assertEquals(1, startCount)
            assertEquals(1, activityCount)
            assertEquals(1, stopCount)
            assertEquals(com.lhordkent.drivealert.monitoring.DriverAccessoryMode.MASK, accessoryMode)
        }
    }

    @Test
    fun alertDetailsUseInterventionLanguageAndSharingRules() {
        val stage1 = com.lhordkent.drivealert.postauth.AlertEvent("stage1", java.time.LocalDateTime.now(), setOf(com.lhordkent.drivealert.postauth.VisibleSign.YAWNING), WarningStage.STAGE_1)
        val stage3 = stage1.copy(id = "stage3", stage = WarningStage.STAGE_3)
        val selected = mutableStateOf(stage1)

        composeRule.setContent { DriveAlertTheme { AlertDetailScreen(selected.value, {}) } }
        composeRule.onAllNodesWithText("Monitoring session", ignoreCase = true).assertCountEquals(0)
        composeRule.onNodeWithText("Stage 1: Initial Warning").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("not eligible for Trusted Contact synchronization", substring = true).performScrollTo().assertIsDisplayed()

        composeRule.runOnIdle { selected.value = stage3 }
        composeRule.onNodeWithText("Stage 3: Maximum Warning Stage").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("drowsiness severity", substring = true).performScrollTo().assertIsDisplayed()
    }

    @Test
    fun twoAlertsInOneSessionShowOneSharingTotal() {
        val now = java.time.LocalDateTime.now()
        val events = listOf(
            AlertEvent("eye", now, setOf(VisibleSign.PROLONGED_EYE_CLOSURE), WarningStage.STAGE_3, sessionId = "session"),
            AlertEvent("yawn", now.minusSeconds(10), setOf(VisibleSign.YAWNING), WarningStage.STAGE_3, sessionId = "session"),
        )
        val record = Stage3SyncRecord("shared", now, SyncRecordKind.STAGE_3_TRANSITION,
            setOf(VisibleSign.PROLONGED_EYE_CLOSURE, VisibleSign.YAWNING), SharingState.SHARED, sessionId = "session", eventCount = 2)
        composeRule.setContent {
            DriveAlertTheme {
                ScrollableScreen("Alert History", onBack = {}) {
                    AlertHistoryScreen(events, listOf(record), AlertHistoryFilter.STAGE_3, {}, onEventSelected = {})
                }
            }
        }
        composeRule.onAllNodesWithText("1 shared, 0 waiting").assertCountEquals(1)
        composeRule.onAllNodesWithText("Stage 3 sync:", substring = true).assertCountEquals(0)
        composeRule.onAllNodesWithText("Session session").assertCountEquals(0)
        captureNavigationScreen("sharing-history-summary")
        composeRule.onNodeWithText("Prolonged Eye Closure").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Yawning").performScrollTo().assertIsDisplayed()
        captureNavigationScreen("sharing-history-alerts")
    }

    @Test
    fun syncedFilterShowsOnlySharedStage3RecordsAtTheirWarningTimes() {
        val startedAt = java.time.LocalDateTime.of(2026, 12, 1, 22, 23, 10)
        val event = AlertEvent("local", startedAt, setOf(VisibleSign.HEAD_NODDING), WarningStage.STAGE_3)
        val started = Stage3SyncRecord(
            "started", startedAt.minusSeconds(7), SyncRecordKind.STAGE_3_TRANSITION,
            setOf(VisibleSign.PROLONGED_EYE_CLOSURE), SharingState.SHARED,
            periodEndedAt = startedAt,
        )
        val continued = started.copy(
            id = "continued", occurredAt = startedAt, kind = SyncRecordKind.STAGE_3_PERSISTENCE,
            signs = setOf(VisibleSign.YAWNING), periodEndedAt = startedAt.plusMinutes(1),
        )
        val unsynced = listOf(SharingState.PENDING, SharingState.FAILED, SharingState.NO_CONTACT).map { status ->
            continued.copy(id = status.name, sharingState = status)
        }
        val records = mutableStateOf(listOf(started, continued) + unsynced)
        val filter = mutableStateOf(AlertHistoryFilter.ALL)

        composeRule.setContent {
            DriveAlertTheme {
                ScrollableScreen("Alert History", onBack = {}) {
                    AlertHistoryScreen(listOf(event), records.value, filter.value, { filter.value = it }, onEventSelected = {})
                }
            }
        }

        composeRule.onNodeWithText("Synced").performScrollTo().performClick()
        composeRule.onNodeWithText("Stage 3 continued").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("10:24:10 PM").assertIsDisplayed()
        composeRule.onNodeWithText("Stage 3 started").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("10:23:10 PM").assertIsDisplayed()
        composeRule.onAllNodesWithText("Yawning").assertCountEquals(1)
        composeRule.onNodeWithText("Head Nodding").assertDoesNotExist()
        composeRule.onNodeWithText("Synced").performScrollTo()
        captureNavigationScreen("sharing-history-synced")

        composeRule.runOnIdle { records.value = unsynced }
        composeRule.onNodeWithText("No synced alerts yet").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("All").performScrollTo().performClick()
        composeRule.onNodeWithText("Head Nodding").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun sharedAlertDetailShowsDriverTimeAndSigns() {
        val occurredAt = java.time.LocalDateTime.of(2026, 12, 1, 22, 25)
        val record = Stage3SyncRecord(
            "sync", occurredAt, SyncRecordKind.STAGE_3_TRANSITION,
            setOf(VisibleSign.YAWNING), SharingState.SHARED,
            sourceDriverName = "Test Driver", receivedAt = occurredAt.plusMinutes(10), eventCount = 2,
        )
        composeRule.setContent { DriveAlertTheme { Stage3SyncRecordDetailScreen(record, {}) } }
        composeRule.onNodeWithText("Shared alert").assertIsDisplayed()
        composeRule.onNodeWithText("Test Driver").assertIsDisplayed()
        composeRule.onNodeWithText("Alert time").assertIsDisplayed()
        composeRule.onNodeWithText("10:25 PM", substring = true).assertIsDisplayed()
        composeRule.onNodeWithText("Detected signs").assertIsDisplayed()
        composeRule.onNodeWithText("Yawning").assertIsDisplayed()
        composeRule.onNodeWithText("Events counted in this period").assertDoesNotExist()
        composeRule.onNodeWithText("Delayed synchronization").assertDoesNotExist()
        composeRule.onNodeWithText("Record type").assertDoesNotExist()
        captureNavigationScreen("sharing-record-detail")
    }

    @Test
    fun warningSoundKeepsPreviewAndMinimumWithoutDebugControls() {
        var preview: Pair<WarningSound, PreferredVolume>? = null
        composeRule.setContent {
            DriveAlertTheme {
                WarningSoundScreen(
                    selectedSound = WarningSound.DIGITAL_BEEP,
                    selectedVolume = PreferredVolume.MEDIUM,
                    onSoundSelected = {},
                    onVolumeSelected = {},
                    onBack = {},
                    previewDelivery = WarningDeliveryStatus.DELIVERED,
                    onPreviewSelection = { sound, volume -> preview = sound to volume },
                )
            }
        }
        composeRule.onNodeWithText(WarningSound.ALARM_CLOCK.label).performScrollTo().performClick()
        composeRule.runOnIdle { assertEquals(WarningSound.ALARM_CLOCK to PreferredVolume.MEDIUM, preview) }
        composeRule.onNodeWithText("Speaker preview: Delivered").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Minimum is enforced").performScrollTo().assertIsDisplayed()
        composeRule.onAllNodesWithText("dBA", substring = true).assertCountEquals(0)
        composeRule.onAllNodesWithText("Device application").assertCountEquals(0)
        composeRule.onAllNodesWithText("Debug speaker test").assertCountEquals(0)
        captureNavigationScreen("warning-sound-cleanup")
    }

    @Test
    fun initialCloudLoadingDoesNotRenderFalseEmptyState() {
        composeRule.setContent {
            DriveAlertTheme {
                RequestsScreen(
                    incoming = emptyList(), onAccept = {}, onDecline = {}, isLoading = true,
                )
            }
        }
        composeRule.onNodeWithText("Loading requests…").assertIsDisplayed()
        composeRule.onAllNodesWithText("No pending requests").assertCountEquals(0)
    }

    @Test
    fun restoredSessionAndRoleSwitchUseTheExistingNavigationHost() {
        launchSignedIn(AuthenticationEntry.RESTORED)

        composeRule.onNodeWithText("Set up DriveAlert").assertIsDisplayed()
        composeRule.onNodeWithText("Continue to Home").performScrollTo().performClick()
        composeRule.onNodeWithText("Settings").performClick()
        composeRule.onNodeWithText("Switch to Trusted Contact view").performScrollTo().performClick()
        composeRule.onNodeWithText("Connected Drivers").assertIsDisplayed()
        composeRule.onNodeWithText("Requests", substring = true).performClick()
        composeRule.onNodeWithText("Requests to you").assertIsDisplayed()
    }

    @Test
    fun homeCameraPreviewAndSettingsKeepMonitoringActivityHidden() {
        launchSignedIn(AuthenticationEntry.RESTORED)
        composeRule.onNodeWithText("Continue to Home").performScrollTo().performClick()
        composeRule.onNodeWithText("Preview Camera").assertIsDisplayed()
        composeRule.onAllNodesWithText("Monitoring Activity").assertCountEquals(0)
        captureNavigationScreen("home")
        composeRule.onNodeWithText("Preview Camera").performClick()
        composeRule.onNodeWithText("Preview Camera").assertIsDisplayed()
        composeRule.onAllNodesWithText("Horizontal position").assertCountEquals(0)
        composeRule.onAllNodesWithText("Confirm Alignment").assertCountEquals(0)
        composeRule.onAllNodesWithText("Driver area").assertCountEquals(0)
        captureNavigationScreen("camera-preview")
        composeRule.onNodeWithContentDescription("Back").performClick()
        composeRule.onNodeWithText("Setup & Device").performClick()
        composeRule.onNodeWithText("Device connection").performScrollTo().performClick()
        composeRule.onNodeWithText("Manage device access").assertIsDisplayed()
        captureNavigationScreen("device-access-shortcut")
        composeRule.onNodeWithText("Manage device access").performClick()
        composeRule.onNodeWithText("Additional Drivers").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("Back").performClick()
        composeRule.onNodeWithText("Device Connection").assertIsDisplayed()
        composeRule.onNodeWithText("Manage device access").performClick()
        androidx.test.espresso.Espresso.pressBack()
        composeRule.onNodeWithText("Device Connection").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("Back").performClick()
        composeRule.onNodeWithText("Camera alignment").performScrollTo().performClick()
        composeRule.onNodeWithText("Camera Alignment").assertIsDisplayed()
        composeRule.onNodeWithText("Horizontal position").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithContentDescription("Back").performClick()
        composeRule.onNodeWithContentDescription("Back").performClick()
        composeRule.onNodeWithText("Settings").performClick()
        composeRule.onNodeWithText("Driver Settings").assertIsDisplayed()
        composeRule.onAllNodesWithText("Monitoring Activity").assertCountEquals(0)
        captureNavigationScreen("settings")
        composeRule.onNodeWithText("Monitoring Logs").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Switch to Trusted Contact view").performScrollTo().performClick()
        composeRule.onNodeWithText("Settings").performClick()
        composeRule.onAllNodesWithText("Monitoring Activity").assertCountEquals(0)
    }

    private fun captureNavigationScreen(name: String) {
        composeRule.waitForIdle()
        // Allow the emulator to present the completed navigation transition.
        android.os.SystemClock.sleep(600)
        val device = androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().uiAutomation
        val context = androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().targetContext
        val output = java.io.File(context.getExternalFilesDir(null), "home-navigation-$name.png")
        output.outputStream().use { device.takeScreenshot().compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun launchSignedIn(entry: AuthenticationEntry) {
        composeRule.setContent {
            DriveAlertTheme {
                val postAuthViewModel: PostAuthViewModel = viewModel {
                    PostAuthViewModel(initialState = PostAuthViewModel.seedState().copy(userRole = UserRole.DRIVER))
                }
                DriveAlertApp(
                    callbacks = AuthCallbacks(),
                    sessionState = AuthSessionState(
                        isResolving = false,
                        user = AuthenticatedUser("test-user", "Lhord Kent", "lhord@drivealert.app"),
                        entry = entry,
                    ),
                    postAuthState = postAuthViewModel.state,
                    onSetAccountEmail = postAuthViewModel::setAccountEmail,
                    onSetProfileName = postAuthViewModel::setProfileDisplayName,
                    onChooseView = postAuthViewModel::chooseView,
                    onCompleteSetup = postAuthViewModel::completeDriverSetup,
                    onFilterChange = postAuthViewModel::selectAlertFilter,
                    onSendTrustedContactRequest = postAuthViewModel::sendTrustedContactRequest,
                    onAcceptTrustedIncomingRequest = postAuthViewModel::acceptTrustedIncomingRequest,
                    onDeclineTrustedIncomingRequest = postAuthViewModel::declineTrustedIncomingRequest,
                    onCancelDriverOutgoingRequest = postAuthViewModel::cancelDriverOutgoingRequest,
                    onRevokeDriverContact = postAuthViewModel::revokeDriverContact,
                    onDisconnectDriver = postAuthViewModel::disconnectDriver,
                    onWarningSoundChange = postAuthViewModel::selectWarningSound,
                    onVolumeChange = postAuthViewModel::selectPreferredVolume,
                    onNotificationsChange = postAuthViewModel::updateNotifications,
                    onClearPostAuth = postAuthViewModel::clearForSignOut,
                )
            }
        }
    }
}
