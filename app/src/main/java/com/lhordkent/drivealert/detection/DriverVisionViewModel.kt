package com.lhordkent.drivealert.detection

import android.app.Application
import android.graphics.Bitmap
import com.lhordkent.drivealert.detection.face.DriverRegion
import com.lhordkent.drivealert.detection.face.DriverFaceSelector
import com.lhordkent.drivealert.detection.face.DriverRegionStore
import com.lhordkent.drivealert.detection.face.SavedDriverRegion
import com.lhordkent.drivealert.detection.face.DriverTrackingState
import com.lhordkent.drivealert.detection.face.DriverTrackingStatus
import android.os.SystemClock
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import com.lhordkent.drivealert.BuildConfig
import com.lhordkent.drivealert.DriveAlertApplication
import com.lhordkent.drivealert.data.repository.CalibrationRepository
import com.lhordkent.drivealert.data.repository.AlertRepository
import com.lhordkent.drivealert.data.repository.ConfirmedAlertInput
import com.lhordkent.drivealert.data.repository.MonitoringSessionRepository
import com.lhordkent.drivealert.data.repository.ProvisionedDevice
import com.lhordkent.drivealert.data.repository.ProvisionedDeviceRepository
import com.lhordkent.drivealert.data.repository.StartMonitoringSessionInput
import com.lhordkent.drivealert.data.local.entity.MonitoringSessionStatus
import com.lhordkent.drivealert.data.sync.StageSyncRecordInput
import com.lhordkent.drivealert.data.sync.StageSyncRepository
import com.lhordkent.drivealert.detection.face.MediaPipeFaceLandmarkerProcessor
import com.lhordkent.drivealert.detection.frame.Esp32MjpegFrameSource
import com.lhordkent.drivealert.detection.frame.FramePacket
import com.lhordkent.drivealert.detection.frame.FrameLuminanceSampler
import com.lhordkent.drivealert.detection.frame.MonotonicFrameGate
import com.lhordkent.drivealert.detection.frame.SharedBitmapFrame
import com.lhordkent.drivealert.detection.frame.StreamConnectionState
import com.lhordkent.drivealert.detection.measurement.FacialMeasurementCalculator
import com.lhordkent.drivealert.detection.model.CalibrationProgress
import com.lhordkent.drivealert.detection.model.CalibrationResult
import com.lhordkent.drivealert.detection.model.CalibrationStatus
import com.lhordkent.drivealert.detection.model.FaceAttributeResult
import com.lhordkent.drivealert.detection.model.MonitoringDetectionResult
import com.lhordkent.drivealert.detection.model.RegionalVisibility
import com.lhordkent.drivealert.detection.model.SignType
import com.lhordkent.drivealert.detection.model.TemporalState
import com.lhordkent.drivealert.monitoring.ActiveMonitoringState
import com.lhordkent.drivealert.monitoring.DriverMovementTracker
import com.lhordkent.drivealert.monitoring.DriverMovementAssessment
import com.lhordkent.drivealert.monitoring.VisibilitySpeechIntent
import com.lhordkent.drivealert.monitoring.MonitoringEffect
import com.lhordkent.drivealert.monitoring.MonitoringSessionController
import com.lhordkent.drivealert.monitoring.WarningDeliveryStatus
import com.lhordkent.drivealert.monitoring.WarningOutputGateway
import com.lhordkent.drivealert.monitoring.VisibilityAlertController
import com.lhordkent.drivealert.monitoring.VisibilityAlertEffect
import com.lhordkent.drivealert.monitoring.DriverAccessoryMode
import com.lhordkent.drivealert.monitoring.SceneBrightnessTracker
import com.lhordkent.drivealert.monitoring.FaceLightingAssessment
import com.lhordkent.drivealert.monitoring.FaceLightingTracker
import com.lhordkent.drivealert.monitoring.LightingChannelAvailability
import com.lhordkent.drivealert.monitoring.RegionalLightingTracker
import com.lhordkent.drivealert.monitoring.lightingVisibilityIssue
import com.lhordkent.drivealert.monitoring.includesLowerFace
import com.lhordkent.drivealert.monitoring.forWarnings
import com.lhordkent.drivealert.monitoring.lowerFaceWarningEvidence
import com.lhordkent.drivealert.monitoring.LowerFaceWarningEvidence
import com.lhordkent.drivealert.monitoring.monitoringVisibilityIssue
import com.lhordkent.drivealert.monitoring.declaredIssue
import com.lhordkent.drivealert.monitoring.VisibilityIssue
import com.lhordkent.drivealert.monitoring.VisibilityOutputCommand
import com.lhordkent.drivealert.monitoring.VisibilityOutputGateway
import com.lhordkent.drivealert.monitoring.DriveAlertMonitoringService
import com.lhordkent.drivealert.monitoring.MonitoringRecoveryStore
import com.lhordkent.drivealert.monitoring.activateSafely
import com.lhordkent.drivealert.monitoring.warningOutputCommand
import com.lhordkent.drivealert.monitoring.recoveryAdvisory
import com.lhordkent.drivealert.monitoring.toVisibleSign
import com.lhordkent.drivealert.postauth.VisibleSign
import com.lhordkent.drivealert.notification.DriverWarningNotificationCoordinator
import com.lhordkent.drivealert.notification.DriverVisibilityNotificationCoordinator
import com.lhordkent.drivealert.postauth.PreferredVolume
import com.lhordkent.drivealert.postauth.WarningSound
import com.lhordkent.drivealert.postauth.WarningStage
import com.lhordkent.drivealert.device.AndroidDriveAlertEndpointResolver
import com.lhordkent.drivealert.device.DriveAlertEndpointResolver
import com.lhordkent.drivealert.device.DriveAlertSessionController
import com.lhordkent.drivealert.device.HttpDriveAlertSessionController
import com.lhordkent.drivealert.device.HttpWarningOutputGateway
import com.lhordkent.drivealert.device.HttpVisibilityOutputGateway
import java.io.Closeable
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class DriverVisionUiState(
    val movement: DriverMovementAssessment = DriverMovementAssessment(),
    val streamState: StreamConnectionState = StreamConnectionState.SETUP_REQUIRED,
    val deviceConfigured: Boolean = false,
    val deviceAddress: String? = null,
    val deviceName: String? = null,
    val bleSetupRequested: Boolean = false,
    val faceDetected: Boolean? = null,
    val alignmentConfirmed: Boolean = false,
    val driverRegion: DriverRegion = DriverRegion.DEFAULT,
    val driverTracking: DriverTrackingState = DriverTrackingState(),
    val detection: MonitoringDetectionResult? = null,
    val faceAttributes: FaceAttributeResult? = null,
    val calibrationProgress: CalibrationProgress? = null,
    val calibrationAudioMessage: String? = null,
    val calibrationInProgress: Boolean = false,
    val calibrationLightingGraceActive: Boolean = false,
    val activeCalibration: CalibrationResult? = null,
    val disconnectInProgress: Boolean = false,
    val monitoring: ActiveMonitoringState = ActiveMonitoringState(),
    val accessoryMode: DriverAccessoryMode = DriverAccessoryMode.NONE,
    val visibilityIssue: VisibilityIssue? = null,
    val visibilityAcknowledgementRequired: VisibilityIssue? = null,
    val warningPreviewDelivery: WarningDeliveryStatus? = null,
    val lowLight: Boolean? = null,
    val ambientLuminance: Double? = null,
    val smoothedLuminance: Double? = null,
    val lighting: FaceLightingAssessment = FaceLightingAssessment(),
    val errorMessage: String? = null,
) {
    val insufficientLighting: Boolean get() = streamState == StreamConnectionState.CONNECTED &&
        lightingVisibilityIssue(driverTracking.locked && faceDetected == true, lighting) ==
        VisibilityIssue.INSUFFICIENT_LIGHTING

    fun lightingSpeechAllowed(nowMs: Long, expectedSinceMs: Long?): Boolean =
        monitoring.isActive && streamState == StreamConnectionState.CONNECTED && alignmentConfirmed && driverTracking.locked &&
            faceDetected == true && lighting.matchesPoorEpisode(nowMs, expectedSinceMs)
}

class DriverVisionRuntime @JvmOverloads constructor(
    private val application: Application,
    private val calibrationRepository: CalibrationRepository =
        (application as DriveAlertApplication).container.calibrationRepository,
    private val deviceRepository: ProvisionedDeviceRepository =
        (application as DriveAlertApplication).container.provisionedDeviceRepository,
    private val endpointResolver: DriveAlertEndpointResolver = AndroidDriveAlertEndpointResolver(application),
    private val sessionController: DriveAlertSessionController = HttpDriveAlertSessionController(),
    private val monitoringSessionRepository: MonitoringSessionRepository =
        (application as DriveAlertApplication).container.monitoringSessionRepository,
    private val alertRepository: AlertRepository =
        (application as DriveAlertApplication).container.alertRepository,
    private val stageSyncRepository: StageSyncRepository =
        (application as DriveAlertApplication).container.stageSyncRepository,
    warningOutputGateway: WarningOutputGateway? = null,
    visibilityOutputGateway: VisibilityOutputGateway? = null,
    private val notificationCoordinator: DriverWarningNotificationCoordinator =
        (application as DriveAlertApplication).container.driverWarningNotificationCoordinator,
    private val visibilityNotificationCoordinator: DriverVisibilityNotificationCoordinator =
        (application as DriveAlertApplication).container.driverVisibilityNotificationCoordinator,
    private val elapsedClock: () -> Long = SystemClock::elapsedRealtime,
    private val wallClock: () -> Long = System::currentTimeMillis,
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate),
    private val monitoringLogWriter: com.lhordkent.drivealert.data.monitoringlog.MonitoringLogWriter? = null,
    private val deviceAccess: com.lhordkent.drivealert.data.device.DeviceAccessPolicy =
        (application as DriveAlertApplication).container.deviceAccessRepository,
) : Closeable {
    private var accountGeneration = 0L
    private var accessJob: Job? = null
    private var calibrationPingJob: Job? = null
    private val calibrationPingGateway = com.lhordkent.drivealert.device.HttpCalibrationPingGateway()

    private suspend fun mayUse(device: ProvisionedDevice, continueSession: Boolean = false, verifyConnection: Boolean = false): Boolean {
        val uid = boundDriverId ?: return false
        if (device.driverUserId != uid || device.sessionToken == null || com.google.firebase.auth.FirebaseAuth.getInstance().currentUser?.uid != uid) return false
        if (continueSession && monitoringController.state.isActive) return true
        return if (verifyConnection) deviceAccess.allowedForConnection(uid, device.deviceId) else deviceAccess.allowed(uid, device.deviceId)
    }

    private fun accessDenied() {
        mutableState.update { it.copy(streamState = StreamConnectionState.SETUP_REQUIRED,
            errorMessage = "Camera access could not be verified. Reconnect in Device Connection.") }
    }
    private val mutableState = MutableStateFlow(DriverVisionUiState())
    val state: StateFlow<DriverVisionUiState> = mutableState.asStateFlow()
    private val mutablePreviewFrame = MutableStateFlow<SharedBitmapFrame?>(null)
    val previewFrame: StateFlow<SharedBitmapFrame?> = mutablePreviewFrame.asStateFlow()
    private var engine = DriveAlertDetectionEngine()
    private val movementTracker = DriverMovementTracker()
    private var movementSpeechJob: Job? = null
    private var outputRequestsInFlight = 0
    private val stage3PlaybackGuard = com.lhordkent.drivealert.monitoring.Stage3PlaybackGuard()
    private var lastEyeDiagnosticAtMs = Long.MIN_VALUE

    private fun resetMovement() {
        movementSpeechJob?.cancel()
        movementSpeechJob = null
        movementTracker.reset()
        mutableState.update { it.copy(movement = movementTracker.assessment) }
    }

    private suspend fun <T> withSpeakerRequest(block: suspend () -> T): T {
        outputRequestsInFlight++
        return try { block() } finally { outputRequestsInFlight-- }
    }
    private val lightingTracker = FaceLightingTracker(regionalLighting = BuildConfig.REGIONAL_LIGHTING)
    private val regionalLightingTracker = if (BuildConfig.REGIONAL_LIGHTING) RegionalLightingTracker() else null
    private val calibrationLightingGrace = CalibrationLightingGrace()
    private var lastLightingDiagnosticTimestampMs: Long? = null
    private val regionStore = DriverRegionStore()
    private var regionKey: String? = null
    private var savedRegion: SavedDriverRegion? = null
    @Volatile private var targetConfigurationRevision = 0L
    private var targetGeneration = -1L
    private val processor = MediaPipeFaceLandmarkerProcessor(
        context = application,
        onObservation = { timestamp, observation, faceAttributes, lightingSample, tracking, revision ->
            val generation = streamGeneration
            if (BuildConfig.DEBUG) Log.d("DriverFaceLock", "result status=${tracking.status} target=${tracking.generation} faces=${tracking.detectedFaceCount} age=${elapsedClock() - timestamp}ms revision=$revision/$targetConfigurationRevision")
            scope.launch {
                if (revision != targetConfigurationRevision || timestamp < observationCutoffMs || !streamWanted || generation != streamGeneration ||
                    mutableState.value.streamState != StreamConnectionState.CONNECTED ||
                    elapsedClock() - timestamp > DriverFaceSelector.MAX_FRAME_GAP_MS
                ) return@launch
                val saved = savedRegion
                if (saved != null && (saved.width != tracking.frameWidth || saved.height != tracking.frameHeight)) {
                    regionKey?.let(regionStore::remove)
                    savedRegion = null
                    mutableState.update { it.copy(alignmentConfirmed = false) }
                    resetLighting()
                    return@launch
                }
                if (targetGeneration != tracking.generation) {
                    resetMovement()
                    targetGeneration = tracking.generation
                    calibrationLightingGrace.reset()
                    lightingTracker.reset()
                    regionalLightingTracker?.reset()
                    engine.driverTrackReacquired()
                    monitoringController.interruptObservations()
                    if (mutableState.value.calibrationInProgress) {
                        val progress = engine.calibrationProgress()
                        mutableState.update { it.copy(calibrationProgress = progress, errorMessage = "Face lost. Finished steps are saved; this step will restart.") }
                    }
                }
                mutableState.update { it.copy(driverTracking = tracking) }
                // Serialize quality, engine and session decisions on the runtime's main scope.
                val currentLightingSample = lightingSample?.takeIf { it.timestampMs >= observationCutoffMs }
                val now = elapsedClock()
                val monitoring = monitoringController.state.isActive
                val faceTimestamp = observation?.timestampMs?.takeIf {
                    tracking.locked && mutableState.value.alignmentConfirmed
                }
                val regionalVisibility = effectiveRegionalVisibility(faceAttributes)
                val regionalLighting = regionalLightingTracker?.update(
                    nowMs = now,
                    sample = currentLightingSample.takeIf { faceTimestamp != null },
                    eyesValid = {
                        !regionalVisibility.eyeRegionObstructed && observation != null &&
                            FacialMeasurementCalculator.eyeAspectRatio(
                                observation.landmarks, observation.frameWidth, observation.frameHeight,
                            ) != null
                    },
                    mouthValid = {
                        !regionalVisibility.lowerFaceObstructed && observation != null &&
                            FacialMeasurementCalculator.mouthAspectRatio(
                                observation.landmarks, observation.frameWidth, observation.frameHeight,
                            ) != null
                    },
                    monitoring = monitoring,
                )
                val lighting = lightingTracker.update(now, currentLightingSample, regionalLighting?.allRegionsDark == true, monitoring)
                if (BuildConfig.DEBUG && lightingSample != null && lightingSample.timestampMs != lastLightingDiagnosticTimestampMs) {
                    lastLightingDiagnosticTimestampMs = lightingSample.timestampMs
                    Log.d("DriveAlertLighting", "faceL=%.1f faceC=%.1f quality=%s recovering=%s locked=%s age=%dms".format(
                        lightingSample.luminance, lightingSample.contrast, lighting.quality, lighting.recovering,
                        tracking.locked, now - lightingSample.timestampMs,
                    ) + (lightingSample.regions?.let { " regions=$it availability=${regionalLighting?.availability}" } ?: ""))
                }
                if (BuildConfig.DEBUG && lighting.quality != mutableState.value.lighting.quality) {
                    Log.d("DriverFaceLock", "lighting=${lighting.quality} target=${tracking.generation}")
                }
                val calibrationLightingAllowed = calibrationLightingGrace.allowsAssessment(now, faceTimestamp, lighting)
                val graceActive = mutableState.value.calibrationInProgress &&
                    calibrationLightingAllowed && !lighting.allowsAssessment(now)
                val result = engine.process(
                    timestamp,
                    observation,
                    regionalVisibility,
                    assessmentAllowed = tracking.locked && mutableState.value.alignmentConfirmed &&
                        (lighting.allowsAssessment(now) || graceActive),
                    faceAttributes = faceAttributes,
                    lightingAvailability = regionalLighting?.availability ?: LightingChannelAvailability(),
                )
                if (monitoringController.state.isActive && tracking.locked &&
                    mutableState.value.alignmentConfirmed && lighting.allowsAssessment(elapsedClock()) &&
                    elapsedClock() - timestamp <= DriverFaceSelector.MAX_FRAME_GAP_MS &&
                    revision == targetConfigurationRevision && generation == streamGeneration &&
                    mutableState.value.streamState == StreamConnectionState.CONNECTED) {
                    val movement = movementTracker.update(observation)
                    mutableState.update { it.copy(movement = movement) }
                } else resetMovement()
                acceptDetection(result, faceAttributes, lighting, graceActive)
                // Drowsiness/visibility decisions and their requests take priority.
                requestMovementSpeech()
            }
        },
        onError = { error -> mutableState.update { it.copy(errorMessage = error.message ?: "Face processing stopped.") } },
    )
    private var boundDriverId: String? = null
    private var activeDevice: ProvisionedDevice? = null
    private val warningOutputGateway: WarningOutputGateway = warningOutputGateway ?: HttpWarningOutputGateway(
        deviceProvider = { activeDevice },
        endpointResolver = endpointResolver,
        onDeviceResolved = { resolved ->
            if (boundDriverId == resolved.driverUserId && com.google.firebase.auth.FirebaseAuth.getInstance().currentUser?.uid == resolved.driverUserId) {
                activeDevice = resolved
                deviceRepository.saveActive(resolved)
            }
        },
    )
    private val visibilityOutputGateway: VisibilityOutputGateway = visibilityOutputGateway ?: HttpVisibilityOutputGateway(
        deviceProvider = { activeDevice },
        endpointResolver = endpointResolver,
        onDeviceResolved = { resolved ->
            if (boundDriverId == resolved.driverUserId && com.google.firebase.auth.FirebaseAuth.getInstance().currentUser?.uid == resolved.driverUserId) {
                activeDevice = resolved
                deviceRepository.saveActive(resolved)
            }
        },
    )
    private var deviceJob: Job? = null
    private var reconnectJob: Job? = null
    private var monitoringJob: Job? = null
    private var repeatWarningJob: Job? = null
    private var repeatWarningSigns = emptySet<VisibleSign>()
    private var monitoringStartJob: Job? = null
    private var brightnessSampleJob: Job? = null
    private var visionHealthJob: Job? = null
    private var source: Esp32MjpegFrameSource? = null
    private var sourceStreamUrl: String? = null
    private var latestPreview: SharedBitmapFrame? = null
    @Volatile private var streamWanted = false
    @Volatile private var observationCutoffMs = 0L
    @Volatile private var streamGeneration = 0
    @Volatile private var lastFrameTimestampMs: Long? = null
    private val resultWatchdog = CameraResultWatchdog(DriverFaceSelector.MAX_FRAME_GAP_MS)
    private var lastBrightnessTimestampMs: Long? = null
    private var reconnectAttempt = 0
    private var heartbeatJob: Job? = null
    private val inferenceGate = MonotonicFrameGate(INFERENCE_INTERVAL_MS)
    private val brightnessGate = MonotonicFrameGate(BRIGHTNESS_SAMPLE_INTERVAL_MS)
    private val brightnessTracker = SceneBrightnessTracker()
    private var brightnessGeneration = 0
    private var persistedCalibrationId: String? = null
    private val monitoringController = MonitoringSessionController(elapsedClock)
    private val visibilityAlertController = if (BuildConfig.REGIONAL_LIGHTING) {
        // Regional monitoring already confirms five seconds of fresh darkness.
        VisibilityAlertController(lightingDelayMs = 0L)
    } else VisibilityAlertController()
    private var monitoringStarting = false
    private var sessionStartedAtElapsedMs: Long? = null
    private var sessionStartedAtEpochMillis: Long? = null
    private var monitoringSound: WarningSound = WarningSound.DIGITAL_BEEP
    private var monitoringVolume: PreferredVolume = PreferredVolume.MEDIUM
    private var monitoringNotificationsEnabled: Boolean = true
    private var monitoringAccessoryMode: DriverAccessoryMode = DriverAccessoryMode.NONE
    private var highestPersistedStage: WarningStage? = null
    private var activeAlertId: String? = null

    fun bindDriver(driverUserId: String?) {
        if (driverUserId == boundDriverId) return
        calibrationPingJob?.cancel()
        accountGeneration++
        accessJob?.cancel()
        stopMonitoring(interrupted = true)
        stopStream(resetAlignment = true)
        deviceJob?.cancel()
        boundDriverId = driverUserId
        activeDevice = null
        regionStore.clear()
        regionKey = null
        savedRegion = null
        targetConfigurationRevision = processor.configure(null)
        engine = DriveAlertDetectionEngine()
        persistedCalibrationId = null
        mutableState.value = DriverVisionUiState()
        if (driverUserId == null) return
        accessJob = scope.launch {
            (application as DriveAlertApplication).container.deviceAccessRepository.observe(driverUserId).collect {
                val device = activeDevice
                if (device != null && !monitoringController.state.isActive && !mayUse(device)) {
                    stopStream(resetAlignment = true)
                    accessDenied()
                }
            }
        }
        deviceJob = scope.launch {
            calibrationRepository.active(driverUserId)?.let { calibration ->
                engine.activatePersistedCalibration(calibration)
                persistedCalibrationId = calibration.calibrationId
                mutableState.update { it.copy(activeCalibration = calibration) }
            }
            deviceRepository.observeActive(driverUserId).collect { device ->
                val endpointChanged = activeDevice?.deviceId != device?.deviceId
                activeDevice = device
                val nextRegionKey = device?.let { "${it.driverUserId}/${it.deviceId}/${it.streamPort}${it.streamPath}" }
                if (nextRegionKey != regionKey) {
                    regionKey = nextRegionKey
                    savedRegion = nextRegionKey?.let(regionStore::load)
                    mutableState.update { it.copy(driverRegion = savedRegion?.region ?: DriverRegion.DEFAULT, alignmentConfirmed = savedRegion != null) }
                    resetLighting()
                }
                mutableState.update {
                    it.copy(
                        streamState = if (device == null) StreamConnectionState.SETUP_REQUIRED else it.streamState,
                        deviceConfigured = device != null,
                        deviceAddress = device?.lastKnownIp,
                        deviceName = device?.hostname ?: device?.deviceId,
                        alignmentConfirmed = if (endpointChanged) savedRegion != null else it.alignmentConfirmed,
                    ).let { updated ->
                        if (device != null && updated.streamState == StreamConnectionState.SETUP_REQUIRED) {
                            updated.copy(streamState = StreamConnectionState.READY)
                        } else updated
                    }
                }
                val shouldConnect = shouldConnectStreamForDeviceUpdate(
                    streamWanted = streamWanted,
                    nextStreamUrl = device?.streamUrl,
                    activeSourceStreamUrl = sourceStreamUrl,
                    connectionAttemptActive = reconnectJob?.isActive == true,
                )
                if (shouldConnect) device?.let { startVision() }
            }
        }
    }

    fun startVision() {
        streamWanted = true
        val device = activeDevice
        if (device == null) { streamWanted = true; accessDenied(); return }
        val expected = accountGeneration
        scope.launch {
            if (expected != accountGeneration) return@launch
            val permitted = mayUse(device, continueSession = true, verifyConnection = true)
            if (expected != accountGeneration) return@launch
            if (!permitted) { stopStream(resetAlignment = false); accessDenied(); return@launch }
            if (expected == accountGeneration) startAuthorizedVision()
        }
    }

    private fun startAuthorizedVision() {
        if (mutableState.value.disconnectInProgress) return
        streamWanted = true
        mutableState.update { it.copy(bleSetupRequested = false) }
        if (heartbeatJob?.isActive != true) heartbeatJob = scope.launch {
            while (streamWanted) {
                activeDevice?.let { if (mayUse(it, continueSession = true)) sessionController.heartbeat(it) }
                delay(10_000)
            }
        }
        if (visionHealthJob?.isActive != true) {
            visionHealthJob = scope.launch {
                while (streamWanted) {
                    delay(MONITORING_TICK_MS)
                    expireCameraReadings()
                }
            }
        }
        val device = activeDevice
        if (device == null) {
            mutableState.update { it.copy(streamState = StreamConnectionState.SETUP_REQUIRED, errorMessage = "Connect the DriveAlert camera first.") }
        } else if (source == null) {
            connect(device)
        }
    }

    fun retryVisionConnection() {
        if (mutableState.value.disconnectInProgress) return
        stopStream(resetAlignment = false)
        reconnectAttempt = 0
        startVision()
    }

    fun returnToBleProvisioning(onReady: () -> Unit = {}) {
        if (activeDevice == null) {
            mutableState.update { it.copy(bleSetupRequested = true) }
            onReady()
        } else disconnectCurrentSession(onReady)
    }

    fun openBleSetup(onReady: () -> Unit = {}) {
        stopMonitoring(interrupted = true)
        stopStream(resetAlignment = true)
        mutableState.update { it.copy(bleSetupRequested = true, streamState = StreamConnectionState.READY, errorMessage = null) }
        onReady()
    }

    fun beginAppAlignmentSession() {
        // A new Activity/ViewModel can share a surviving application process.
        // Returning to an ongoing drive must keep its foreground monitoring alive.
        if (monitoringController.state.isActive || monitoringStarting) return
        regionStore.clear()
        if (mutableState.value.calibrationInProgress) cancelCalibration()
        updateDriverRegion(DriverRegion.DEFAULT)
    }

    fun confirmAlignment() {
        val current = mutableState.value
        val key = regionKey ?: return
        if (current.streamState != StreamConnectionState.CONNECTED || !current.driverTracking.locked ||
            current.monitoring.isActive || current.calibrationInProgress) return
        savedRegion = SavedDriverRegion(current.driverRegion, current.driverTracking.frameWidth, current.driverTracking.frameHeight)
        regionStore.save(key, checkNotNull(savedRegion))
        mutableState.update { it.copy(alignmentConfirmed = true) }
    }

    fun updateDriverRegion(region: DriverRegion) {
        if (monitoringController.state.isActive || monitoringStarting || mutableState.value.calibrationInProgress) return
        regionKey?.let(regionStore::remove)
        savedRegion = null
        mutableState.update { it.copy(driverRegion = region, alignmentConfirmed = false) }
        resetLighting()
    }

    fun disconnectCurrentSession(onDisconnected: () -> Unit = {}) {
        val device = activeDevice
        if (device == null) {
            mutableState.update { it.copy(errorMessage = "No saved DriveAlert camera is available.") }
            return
        }
        if (mutableState.value.disconnectInProgress) return
        val driverAtRequest = boundDriverId
        stopMonitoring(interrupted = true)
        mutableState.update { it.copy(disconnectInProgress = true, errorMessage = null) }
        scope.launch {
            val result = sessionController.disconnect(device)
            if (boundDriverId != driverAtRequest) return@launch
            result.fold(
                onSuccess = {
                    stopStream(resetAlignment = true)
                    reconnectAttempt = 0
                    mutableState.update {
                        it.copy(
                            streamState = StreamConnectionState.READY,
                            disconnectInProgress = false,
                            bleSetupRequested = true,
                            errorMessage = null,
                        )
                    }
                    onDisconnected()
                },
                onFailure = { error ->
                    mutableState.update {
                        it.copy(
                            disconnectInProgress = false,
                            errorMessage = error.message ?: "Could not disconnect the DriveAlert camera.",
                        )
                    }
                },
            )
        }
    }

    fun prepareForAccountChange(onComplete: () -> Unit) {
        stopMonitoring(interrupted = true)
        val device = activeDevice
        if (device == null) {
            stopStream(resetAlignment = true)
            onComplete()
            return
        }
        scope.launch {
            // Best effort: a reachable ESP32 restarts into BLE-ready mode so the
            // next account can provision it. Logout must still complete if the
            // device is powered off or no longer on this network.
            try {
                sessionController.disconnect(device)
            } finally {
                stopStream(resetAlignment = true)
                onComplete()
            }
        }
    }

    fun startCalibration() {
        val expected = accountGeneration
        val device = activeDevice ?: return
        scope.launch {
            val permitted = mayUse(device)
            if (expected != accountGeneration) return@launch
            if (!permitted) { accessDenied(); return@launch }
            startAuthorizedCalibration()
        }
    }

    private fun startAuthorizedCalibration() {
        calibrationPingJob?.cancel()
        if (!mutableState.value.alignmentConfirmed || mutableState.value.streamState != StreamConnectionState.CONNECTED || monitoringController.state.isActive) return
        engine.startCalibration()
        val progress = engine.calibrationProgress()
        mutableState.update { it.copy(calibrationProgress = progress, calibrationInProgress = true, calibrationAudioMessage = null, errorMessage = null) }
    }

    suspend fun prepareCalibrationPhase(expected: CalibrationProgress): Boolean {
        val account = accountGeneration
        val stream = streamGeneration
        val device = activeDevice ?: return false
        fun current() = mutableState.value.calibrationInProgress && engine.calibrationProgress().let {
            it.phase == expected.phase && it.revision == expected.revision && it.status == CalibrationStatus.READY
        } && !monitoringController.state.isActive
        if (!current() || !mayUse(device) || account != accountGeneration || stream != streamGeneration) return false
        val started = withSpeakerRequest { calibrationPingGateway.countdown(device) }
        return started && account == accountGeneration && stream == streamGeneration && current()
    }

    fun beginCalibrationPhase(expected: CalibrationProgress) {
        val current = engine.calibrationProgress()
        if (!mutableState.value.calibrationInProgress || current.phase != expected.phase ||
            current.revision != expected.revision || current.status != CalibrationStatus.READY) return
        if (mutableState.value.driverTracking.locked && mutableState.value.alignmentConfirmed &&
            mutableState.value.streamState == StreamConnectionState.CONNECTED && !monitoringController.state.isActive &&
            mutableState.value.lighting.allowsAssessment(elapsedClock())) {
            calibrationPingJob?.cancel()
            engine.beginCalibrationPhase()
            val progress = engine.calibrationProgress()
            mutableState.update { it.copy(calibrationProgress = progress, calibrationAudioMessage = null, errorMessage = null) }
        }
    }

    fun previousCalibrationPhase() {
        if (!mutableState.value.calibrationInProgress || monitoringController.state.isActive) return
        calibrationPingJob?.cancel()
        engine.previousCalibrationPhase()
        val progress = engine.calibrationProgress()
        mutableState.update { it.copy(calibrationProgress = progress, calibrationAudioMessage = null, errorMessage = null) }
    }

    fun cancelCalibration() {
        calibrationPingJob?.cancel()
        val userId = boundDriverId ?: return
        val expected = accountGeneration
        scope.launch {
            val active = calibrationRepository.active(userId)
            if (expected != accountGeneration) return@launch
            engine = DriveAlertDetectionEngine()
            active?.let(engine::activatePersistedCalibration)
            mutableState.update { it.copy(calibrationProgress = null, calibrationInProgress = false, calibrationLightingGraceActive = false, calibrationAudioMessage = null, activeCalibration = active) }
        }
    }

    fun startMonitoring(
        sound: WarningSound = WarningSound.DIGITAL_BEEP,
        volume: PreferredVolume = PreferredVolume.MEDIUM,
        notificationsEnabled: Boolean = true,
        accessoryMode: DriverAccessoryMode = DriverAccessoryMode.NONE,
        existingSessionId: String? = null,
        existingStartedAtEpochMillis: Long? = null,
        onStarted: (String, Long) -> Unit = { _, _ -> },
        onFailure: (Throwable) -> Unit = {},
    ) {
        if (monitoringController.state.isActive || monitoringStarting) {
            monitoringController.state.sessionId?.let { onStarted(it, sessionStartedAtEpochMillis ?: wallClock()) }
            return
        }
        val driverId = boundDriverId ?: return onFailure(IllegalStateException("No driver is signed in."))
        val calibration = mutableState.value.activeCalibration
            ?: return onFailure(IllegalStateException("Driver calibration is required."))
        val device = activeDevice ?: return onFailure(IllegalStateException("No DriveAlert camera is configured."))
        if (mutableState.value.streamState != StreamConnectionState.CONNECTED) {
            return onFailure(IllegalStateException("The DriveAlert camera is not connected."))
        }
        if (!mutableState.value.alignmentConfirmed) {
            return onFailure(IllegalStateException("Confirm the driver area in Camera Alignment first."))
        }
        if (mutableState.value.calibrationInProgress) return onFailure(IllegalStateException("Finish calibration first."))
        monitoringStarting = true
        monitoringSound = sound
        monitoringVolume = volume
        monitoringNotificationsEnabled = notificationsEnabled
        monitoringAccessoryMode = accessoryMode
        monitoringStartJob = scope.launch {
            try {
                if (!mayUse(device, verifyConnection = true)) {
                    monitoringStarting = false
                    return@launch onFailure(IllegalStateException("Device access is not authorized for this account. Verify access in Device Connection."))
                }
                val expectedAccount = accountGeneration
                val startedAtEpoch = existingStartedAtEpochMillis ?: wallClock()
                val sessionId = existingSessionId ?: monitoringSessionRepository.start(
                    StartMonitoringSessionInput(
                        driverUserId = driverId,
                        calibrationId = calibration.calibrationId,
                        deviceId = device.deviceId,
                        startedAtEpochMillis = startedAtEpoch,
                    ),
                )
                if (expectedAccount != accountGeneration || !mayUse(device)) {
                    monitoringSessionRepository.finish(driverId, sessionId, MonitoringSessionStatus.INTERRUPTED, wallClock())
                    // The service waits for exactly one callback; returning silently leaves it stuck "starting".
                    return@launch onFailure(IllegalStateException(
                        "Device access or the signed-in account changed. Verify access in Device Connection, then start again.",
                    ))
                }
                val recoveredDuration = (wallClock() - startedAtEpoch).coerceAtLeast(0L)
                monitoringController.start(sessionId, recoveredDuration)
                resetMovement()
                visibilityAlertController.beginSession(accessoryMode)
                visibilityNotificationCoordinator.clear()
                sessionStartedAtElapsedMs = monitoringController.state.startedAtElapsedMs
                sessionStartedAtEpochMillis = startedAtEpoch
                highestPersistedStage = null
                activeAlertId = null
                mutableState.update {
                    it.copy(
                        accessoryMode = accessoryMode,
                        visibilityIssue = accessoryMode.declaredIssue(),
                        visibilityAcknowledgementRequired = null,
                    )
                }
                publishMonitoringState()
                monitoringLogWriter?.begin(driverId, sessionId, startedAtEpoch, existingSessionId != null)
                onStarted(sessionId, startedAtEpoch)
                monitoringJob?.cancel()
                monitoringJob = scope.launch {
                    while (monitoringController.state.isActive) {
                        delay(MONITORING_TICK_MS)
                        expireCameraReadings()
                        handleMonitoringEffects(monitoringController.tick(), driverId, sessionId)
                        persistHighestStage(driverId, sessionId)
                        publishMonitoringState()
                    }
                }
            } catch (error: CancellationException) {
                throw error
            } catch (error: Throwable) {
                mutableState.update { it.copy(errorMessage = error.message ?: "Monitoring could not start.") }
                onFailure(error)
            } finally {
                monitoringStarting = false
                monitoringStartJob = null
            }
        }
    }

    fun stopMonitoring(interrupted: Boolean = false, onFinished: () -> Unit = {}) {
        monitoringStartJob?.cancel()
        monitoringStartJob = null
        monitoringStarting = false
        monitoringJob?.cancel()
        monitoringJob = null
        repeatWarningJob?.cancel()
        repeatWarningJob = null
        val sessionId = monitoringController.state.sessionId
        val driverId = boundDriverId
        monitoringController.stop()
        resetBrightness()
        resetLighting()
        visibilityAlertController.reset()
        visibilityNotificationCoordinator.clear()
        monitoringAccessoryMode = DriverAccessoryMode.NONE
        mutableState.update {
            it.copy(
                accessoryMode = DriverAccessoryMode.NONE,
                visibilityIssue = null,
                visibilityAcknowledgementRequired = null,
            )
        }
        publishMonitoringState()
        sessionStartedAtElapsedMs = null
        sessionStartedAtEpochMillis = null
        highestPersistedStage = null
        activeAlertId = null
        if (sessionId != null && driverId != null) {
            scope.launch {
                runCatching {
                    monitoringSessionRepository.finish(
                        driverUserId = driverId,
                        sessionId = sessionId,
                        status = if (interrupted) MonitoringSessionStatus.INTERRUPTED else MonitoringSessionStatus.COMPLETED,
                        endedAtEpochMillis = wallClock(),
                    )
                }.onFailure { error ->
                    mutableState.update { it.copy(errorMessage = error.message ?: "Monitoring session could not be closed.") }
                }
                onFinished()
            }
        } else onFinished()
    }

    fun previewWarningSound(sound: WarningSound, volume: PreferredVolume) {
        scope.launch {
            val device = activeDevice ?: return@launch
            if (!mayUse(device, continueSession = true, verifyConnection = true)) { accessDenied(); return@launch }
            val delivery = withSpeakerRequest {
                warningOutputGateway.activateSafely(WarningStage.STAGE_1.warningOutputCommand(sound, volume))
            }
            mutableState.update {
                it.copy(
                    warningPreviewDelivery = delivery,
                    errorMessage = if (delivery == WarningDeliveryStatus.DELIVERED) null else "Speaker preview failed.",
                )
            }
        }
    }

    private fun connect(device: ProvisionedDevice) {
        reconnectJob?.cancel()
        source?.stop()
        source = null
        sourceStreamUrl = null
        val generation = ++streamGeneration
        clearCameraReadings()
        mutableState.update { it.copy(streamState = StreamConnectionState.CONNECTING, errorMessage = null) }
        reconnectJob = scope.launch {
            try {
                if (!mayUse(device, continueSession = true)) { accessDenied(); return@launch }
                val resolved = endpointResolver.resolve(device)
                if (resolved == null) {
                    scheduleReconnect("DriveAlert camera is unavailable on this network.")
                    return@launch
                }
                if (generation != streamGeneration || !mayUse(device, continueSession = true)) return@launch
                if (resolved != device) deviceRepository.saveActive(resolved)
                val next = Esp32MjpegFrameSource(
                    streamUrl = resolved.streamUrl,
                    sessionToken = resolved.sessionToken,
                    expectedDeviceId = resolved.deviceId,
                    onState = { status, message ->
                        if (generation == streamGeneration && streamWanted) {
                            mutableState.update { it.copy(streamState = status, errorMessage = message) }
                        }
                    },
                    onDisconnected = { error ->
                        if (generation == streamGeneration && streamWanted) {
                            scheduleReconnect(error?.message ?: "Camera stream ended.")
                        }
                    },
                )
                source = next
                sourceStreamUrl = resolved.streamUrl
                next.start { packet -> acceptFrame(packet, generation) }
            } catch (error: CancellationException) {
                throw error
            } catch (error: Throwable) {
                scheduleReconnect(error.message ?: "Camera connection failed.")
            }
        }
    }

    private fun acceptFrame(packet: FramePacket<SharedBitmapFrame>, generation: Int) {
        if (!streamWanted || generation != streamGeneration) {
            packet.payload.release()
            return
        }
        lastFrameTimestampMs = packet.timestampMs
        reconnectAttempt = 0
        val frame = packet.payload
        val previous = latestPreview
        latestPreview = frame
        mutablePreviewFrame.value = frame
        if (mutableState.value.streamState != StreamConnectionState.CONNECTED || mutableState.value.errorMessage != null) {
            mutableState.update { it.copy(streamState = StreamConnectionState.CONNECTED, errorMessage = null) }
        }
        previous?.release()

        sampleBrightness(frame, packet.timestampMs)

        if (!inferenceGate.tryAcquire(packet.timestampMs)) return
        val inferenceSource = frame.tryRetain() ?: return
        processor.submitLazy(
            width = packet.width,
            height = packet.height,
            timestampMs = packet.timestampMs,
            bitmapFactory = {
                // Isolate inference pixels from the Bitmap retained by Compose,
                // but only after the processor accepts the work.
                inferenceSource.bitmap.copy(Bitmap.Config.ARGB_8888, false)
                    ?: error("Camera frame could not be copied for face processing.")
            },
            releaseSource = inferenceSource::release,
        )
    }

    private fun sampleBrightness(frame: SharedBitmapFrame, timestampMs: Long) {
        if (!brightnessGate.tryAcquire(timestampMs) || brightnessSampleJob?.isActive == true) return
        val generation = brightnessGeneration
        brightnessSampleJob = scope.launch {
            val sampleSource = frame.tryRetain() ?: return@launch
            try {
                val luminance = withContext(Dispatchers.Default) {
                    FrameLuminanceSampler.sample(sampleSource.bitmap)
                }
                if (!streamWanted || generation != brightnessGeneration ||
                    mutableState.value.streamState != StreamConnectionState.CONNECTED ||
                    elapsedClock() - timestampMs > CAMERA_READING_STALE_MS
                ) return@launch
                val brightness = brightnessTracker.update(timestampMs, luminance)
                lastBrightnessTimestampMs = timestampMs
                mutableState.update {
                    it.copy(ambientLuminance = luminance, smoothedLuminance = brightness.smoothed, lowLight = brightness.lowLight)
                }
                if (BuildConfig.DEBUG) {
                    Log.d(VISIBILITY_LOG_TAG, "luminance=%.1f smoothed=%.1f lowLight=%s".format(luminance, brightness.smoothed, brightness.lowLight))
                }
            } finally {
                sampleSource.release()
            }
        }
    }

    private suspend fun acceptDetection(
        result: MonitoringDetectionResult,
        faceAttributes: FaceAttributeResult,
        lighting: FaceLightingAssessment,
        calibrationLightingGraceActive: Boolean,
    ) {
        if (!streamWanted || result.timestampMs < observationCutoffMs ||
            mutableState.value.streamState != StreamConnectionState.CONNECTED ||
            elapsedClock() - result.timestampMs > CAMERA_READING_STALE_MS
        ) return
        val receivedAtMs = elapsedClock()
        if (!resultWatchdog.accept(result.timestampMs, receivedAtMs)) return
        if (BuildConfig.DEBUG && (lastEyeDiagnosticAtMs == Long.MIN_VALUE || receivedAtMs - lastEyeDiagnosticAtMs >= 500L)) {
            lastEyeDiagnosticAtMs = receivedAtMs
            Log.d("DriveAlertEyes", "ear=${result.eye.value} threshold=${result.eye.threshold} " +
                "state=${result.eye.state} duration=${result.eye.candidateDurationMs}ms " +
                "sourceTs=${result.timestampMs} track=${mutableState.value.driverTracking.status} " +
                "aligned=${mutableState.value.alignmentConfirmed} lighting=${lighting.quality} " +
                "lightingAllows=${lighting.allowsAssessment(receivedAtMs)} monitoring=${monitoringController.state.isActive} " +
                "sampleAge=${receivedAtMs - result.timestampMs}ms " +
                "leftOpen=${faceAttributes.probabilities?.leftEyeOpen} rightOpen=${faceAttributes.probabilities?.rightEyeOpen} " +
                "glasses=${faceAttributes.probabilities?.eyeglasses} attributeAge=${faceAttributes.ageMs}ms " +
                "mar=${result.yawn.value} yawnThreshold=${result.yawn.threshold} yawnState=${result.yawn.state} yawnDuration=${result.yawn.candidateDurationMs}ms " +
                "pitch=${result.relativeHeadPitchDegrees} headState=${result.head.state} " +
                "frame=${mutableState.value.driverTracking.frameWidth}x${mutableState.value.driverTracking.frameHeight}")
        }
        val stepCompleted = mutableState.value.calibrationInProgress &&
            com.lhordkent.drivealert.detection.calibration.completedCalibrationStep(mutableState.value.calibrationProgress, result.calibration)
        val calibrationCompleted = mutableState.value.calibrationInProgress && result.calibration.status == CalibrationStatus.COMPLETE
        val regionalVisibility = effectiveRegionalVisibility(faceAttributes)
        val lowerFaceEvidence = faceAttributes.lowerFaceWarningEvidence(receivedAtMs, monitoringAccessoryMode.declaresLowerFaceObstruction)
        val observedVisibilityIssue = if (monitoringController.state.isActive) monitoringVisibilityIssue(
            faceDetected = result.faceDetected, lighting = lighting,
            tracking = mutableState.value.driverTracking,
            alignmentConfirmed = mutableState.value.alignmentConfirmed,
            regionalVisibility = regionalVisibility.forWarnings(lowerFaceEvidence),
        ) else null
        val visibilityEffects = if (monitoringController.state.isActive) {
            visibilityAlertController.update(
                result.timestampMs, observedVisibilityIssue, lighting,
                lowerFaceWarningSupported = lowerFaceEvidence == LowerFaceWarningEvidence.SUPPORTED,
            )
        } else emptyList()
        val lowerFaceEpisode = visibilityAlertController.lowerFaceWarningEpisode(observedVisibilityIssue)
        // The controller keeps the reported episode through recovery. Its old
        // lighting attribution is not evidence that the current view is dark.
        val visibilityIssue = observedVisibilityIssue ?: visibilityAlertController.reportedIssue
            ?.takeUnless { it == VisibilityIssue.INSUFFICIENT_LIGHTING }
        mutableState.update {
            it.copy(
                faceDetected = result.faceDetected,
                detection = result,
                faceAttributes = faceAttributes,
                lighting = lighting,
                calibrationProgress = if (it.calibrationInProgress) result.calibration else it.calibrationProgress,
                calibrationInProgress = if (calibrationCompleted) false else it.calibrationInProgress,
                calibrationLightingGraceActive = !calibrationCompleted && calibrationLightingGraceActive,
                calibrationAudioMessage = if (stepCompleted) "Step done. You can relax." else it.calibrationAudioMessage,
                activeCalibration = result.activeCalibration ?: it.activeCalibration,
                visibilityIssue = visibilityIssue,
                // Only a confirmed recovery or an explicit action dismisses
                // the prompt. A changed attribution is not restored visibility.
                visibilityAcknowledgementRequired = it.visibilityAcknowledgementRequired,
            )
        }
        if (stepCompleted) playCalibrationCompletionPing(result.calibration)
        val usable = result.faceDetected && mutableState.value.driverTracking.locked &&
            mutableState.value.alignmentConfirmed && lighting.allowsAssessment(elapsedClock())
        if (!usable) {
            repeatWarningJob?.cancel()
            monitoringController.interruptObservations()
        }
        if (repeatWarningSigns.none { it in result.currentlyConfirmedSigns() }) repeatWarningJob?.cancel()
        val calibration = result.activeCalibration ?: return
        val userId = boundDriverId ?: return
        if (calibrationCompleted && calibration.calibrationId != persistedCalibrationId) {
            calibrationRepository.saveAndActivate(userId, calibration, System.currentTimeMillis())
            persistedCalibrationId = calibration.calibrationId
        }
        val sessionId = monitoringController.state.sessionId
        if (sessionId != null) {
            result.events.forEach { sign ->
                if (BuildConfig.DEBUG) Log.d("DriveAlertSigns", "confirmed=${sign.type} value=${sign.measuredValue} threshold=${sign.threshold} duration=${sign.qualifyingDurationMs}ms")
                monitoringLogWriter?.sign(userId, sessionId, toEpochMillis(sign.timestampMs), sign)
            }
            val effects = if (usable) monitoringController.accept(result.events, result.currentlyConfirmedSigns())
                else emptyList()
            handleMonitoringEffects(effects, userId, sessionId)
            if (usable && sessionId == monitoringController.state.sessionId &&
                mutableState.value.streamState == StreamConnectionState.CONNECTED &&
                result.timestampMs >= observationCutoffMs &&
                elapsedClock() - result.timestampMs in 0L..DriverFaceSelector.MAX_FRAME_GAP_MS &&
                outputRequestsInFlight == 0 && repeatWarningJob?.isActive != true &&
                stage3PlaybackGuard.remainingMs(activeDevice?.deviceId, elapsedClock()) == 0L &&
                result.currentlyConfirmedSigns().isEmpty() &&
                monitoringController.claimAdvisory(result.normalSigns())
            ) {
                val delivery = activateLoggedWarning(userId, sessionId, recoveryAdvisory(monitoringSound, monitoringVolume))
                if (sessionId == monitoringController.state.sessionId) monitoringController.setWarningDelivery(delivery)
            }
            persistHighestStage(userId, sessionId)
            publishMonitoringState()
            // Speaker delivery can suspend; account for this frame's evidence first.
            if (sessionId == monitoringController.state.sessionId && result.timestampMs >= observationCutoffMs) {
                handleVisibilityEffects(visibilityEffects, lighting.poorSinceMs, lowerFaceEpisode)
            }
        }
    }

    private fun playCalibrationCompletionPing(progress: CalibrationProgress) {
        calibrationPingJob?.cancel()
        val expectedAccount = accountGeneration
        val expectedStream = streamGeneration
        val device = activeDevice ?: return
        calibrationPingJob = scope.launch {
            val permitted = mayUse(device)
            if (!permitted || expectedAccount != accountGeneration || expectedStream != streamGeneration) return@launch
            val delivered = withSpeakerRequest { calibrationPingGateway.play(device) }
            val current = mutableState.value.calibrationProgress
            if (expectedAccount != accountGeneration || expectedStream != streamGeneration ||
                current?.phase != progress.phase || current.revision != progress.revision) return@launch
            mutableState.update { it.copy(calibrationAudioMessage = if (delivered)
                "Step done. You can relax."
            else "Step done (the ping didn't play). You can relax.") }
        }
    }

    private fun requestMovementSpeech() {
        if (movementSpeechJob?.isActive == true || !movementTracker.speechDue) return
        val sessionId = monitoringController.state.sessionId ?: return
        val generation = streamGeneration
        // A single request per episode. Transport failures never change assessment availability.
        movementSpeechJob = scope.launch {
            val current = mutableState.value
            val detection = current.detection ?: return@launch
            if (sessionId != monitoringController.state.sessionId || generation != streamGeneration ||
                !monitoringController.state.isActive || current.streamState != StreamConnectionState.CONNECTED ||
                !current.alignmentConfirmed || !current.driverTracking.locked ||
                !current.lighting.allowsAssessment(elapsedClock()) ||
                elapsedClock() - detection.timestampMs !in 0L..DriverFaceSelector.MAX_FRAME_GAP_MS) return@launch
            val token = movementTracker.claimSpeech(
                drowsinessActive = detection.currentlyConfirmedSigns().isNotEmpty(),
                outputBusy = outputRequestsInFlight > 0 || repeatWarningJob?.isActive == true,
                visibilityIssueActive = current.visibilityIssue != null,
            ) ?: return@launch
            mutableState.update { it.copy(movement = movementTracker.assessment) }
            val delivery = withSpeakerRequest {
                visibilityOutputGateway.activateSafely(VisibilityOutputCommand(VisibilitySpeechIntent.MOVEMENT, monitoringVolume))
            }
            movementTracker.completeSpeech(token, delivery)
            mutableState.update { it.copy(movement = movementTracker.assessment) }
        }
    }

    private suspend fun handleVisibilityEffects(
        effects: List<VisibilityAlertEffect>,
        lightingEpisodeStartedAtMs: Long?,
        lowerFaceEpisodeStartedAtMs: Long?,
    ) {
        val sessionId = monitoringController.state.sessionId ?: return
        val generation = streamGeneration
        effects.forEach { effect ->
            when (effect) {
                is VisibilityAlertEffect.Notify -> {
                    if (mutableState.value.visibilityIssue != effect.issue) return@forEach
                    fun evidenceStillCurrent(): Boolean {
                        val now = elapsedClock()
                        val current = mutableState.value
                        return when {
                            effect.issue == VisibilityIssue.INSUFFICIENT_LIGHTING ->
                                current.lightingSpeechAllowed(now, lightingEpisodeStartedAtMs)
                            effect.issue.includesLowerFace ->
                                lowerFaceEpisodeStartedAtMs != null &&
                                    visibilityAlertController.lowerFaceWarningEpisode(effect.issue) == lowerFaceEpisodeStartedAtMs &&
                                    current.faceAttributes.lowerFaceWarningEvidence(now, current.accessoryMode.declaresLowerFaceObstruction) ==
                                    LowerFaceWarningEvidence.SUPPORTED
                            else -> true
                        }
                    }
                    if (!evidenceStillCurrent()) return@forEach
                    if (effect.issue != VisibilityIssue.FACE_UNAVAILABLE && effect.issue != VisibilityIssue.INSUFFICIENT_LIGHTING) {
                        mutableState.update { it.copy(visibilityAcknowledgementRequired = effect.issue) }
                    }
                    if (!effect.announce) return@forEach
                    // Do not cut the spoken Stage 3 advice with visibility speech.
                    // Revalidate the CURRENT issue after waiting; never play stale advice.
                    var waitMs = stage3PlaybackGuard.remainingMs(activeDevice?.deviceId, elapsedClock())
                    while (waitMs > 0L) {
                        delay(waitMs)
                        if (sessionId != monitoringController.state.sessionId || generation != streamGeneration ||
                            mutableState.value.visibilityIssue != effect.issue || !evidenceStillCurrent()) return@forEach
                        waitMs = stage3PlaybackGuard.remainingMs(activeDevice?.deviceId, elapsedClock())
                    }
                    if (!evidenceStillCurrent()) return@forEach
                    val startedAt = elapsedClock()
                    val delivery = withSpeakerRequest {
                        visibilityOutputGateway.activateSafely(VisibilityOutputCommand(effect.issue, monitoringVolume))
                    }
                    if (delivery == WarningDeliveryStatus.DELIVERED) {
                        monitoringController.speakerAccepted(sessionId, 4_300L)
                    }
                    if (BuildConfig.DEBUG) Log.d("DriveAlertSpeaker", "visibility issue=${effect.issue} result=$delivery took=${elapsedClock() - startedAt}ms")
                    if (sessionId != monitoringController.state.sessionId || generation != streamGeneration ||
                        mutableState.value.visibilityIssue != effect.issue || !evidenceStillCurrent()
                    ) return@forEach
                    visibilityNotificationCoordinator.notify(
                        issue = effect.issue,
                        enabled = monitoringNotificationsEnabled,
                    )
                }
                VisibilityAlertEffect.Clear -> {
                    if (visibilityAlertController.reportedIssue != null) return@forEach
                    visibilityNotificationCoordinator.clear()
                    mutableState.update { it.copy(visibilityAcknowledgementRequired = null) }
                }
            }
        }
    }

    fun continueWithDegradedMonitoring() {
        val issue = mutableState.value.visibilityAcknowledgementRequired ?: return
        if (issue == VisibilityIssue.INSUFFICIENT_LIGHTING || issue == VisibilityIssue.FACE_UNAVAILABLE) return
        visibilityAlertController.acknowledge(issue)
        visibilityNotificationCoordinator.clear()
        mutableState.update { it.copy(visibilityAcknowledgementRequired = null) }
    }

    fun dismissVisibilityAcknowledgement() {
        mutableState.update { it.copy(visibilityAcknowledgementRequired = null) }
    }

    private fun effectiveRegionalVisibility(faceAttributes: FaceAttributeResult): RegionalVisibility = RegionalVisibility(
        lowerFaceObstructed = monitoringController.state.isActive && monitoringAccessoryMode.declaresLowerFaceObstruction ||
            faceAttributes.lowerFaceObstructed == true,
        eyeRegionObstructed = monitoringController.state.isActive && monitoringAccessoryMode.declaresEyeRegionObstruction ||
            faceAttributes.eyeRegionObstructed == true,
    )

    private suspend fun handleMonitoringEffects(
        effects: List<MonitoringEffect>,
        driverId: String,
        sessionId: String,
    ) {
        for (effect in effects) {
            // A speaker request can suspend for seconds; stop if monitoring ended meanwhile.
            if (sessionId != monitoringController.state.sessionId) return
            handleMonitoringEffect(effect, driverId, sessionId)
        }
    }

    private suspend fun handleMonitoringEffect(
        effect: MonitoringEffect,
        driverId: String,
        sessionId: String,
    ) {
        when (effect) {
            is MonitoringEffect.ActivateWarning -> {
                repeatWarningJob?.cancel()
                val delivery = activateLoggedWarning(driverId, sessionId,
                    effect.stage.warningOutputCommand(monitoringSound, monitoringVolume),
                )
                monitoringController.setWarningDelivery(delivery)
            }
            is MonitoringEffect.RepeatWarning -> {
                // Do not block frame processing or queue reminders behind a slow HTTP request.
                if (repeatWarningJob?.isActive == true || outputRequestsInFlight > 0) return
                val generation = streamGeneration
                repeatWarningSigns = effect.signs
                repeatWarningJob = scope.launch {
                    val current = mutableState.value
                    val detection = current.detection ?: return@launch
                    if (sessionId != monitoringController.state.sessionId || generation != streamGeneration ||
                        monitoringController.state.currentStage != effect.stage ||
                        current.streamState != StreamConnectionState.CONNECTED ||
                        !current.driverTracking.locked || !current.alignmentConfirmed ||
                        !current.lighting.allowsAssessment(elapsedClock()) ||
                        detection.timestampMs < observationCutoffMs ||
                        elapsedClock() - detection.timestampMs > DriverFaceSelector.MAX_FRAME_GAP_MS ||
                        effect.signs.none { it in detection.currentlyConfirmedSigns() }
                    ) return@launch
                    activateLoggedWarning(driverId, sessionId,
                        effect.warningOutputCommand(monitoringSound, monitoringVolume),
                    )
                }
            }
            is MonitoringEffect.RecordAlert -> {
                val delivered = monitoringController.state.warningDelivery == WarningDeliveryStatus.DELIVERED
                activeAlertId = alertRepository.recordConfirmedAlert(
                    ConfirmedAlertInput(
                        sessionId = sessionId,
                        driverUserId = driverId,
                        detectedAtEpochMillis = toEpochMillis(effect.occurredAtElapsedMs),
                        warningStageAtDetection = effect.stage,
                        signs = effect.signs,
                        alarmTriggered = delivered,
                        alarmTriggeredAtEpochMillis = if (delivered) wallClock() else null,
                    ),
                )
                activeAlertId?.let { alertId ->
                    notificationCoordinator.notifyConfirmedAlert(
                        alertId = alertId,
                        stage = effect.stage,
                        signs = effect.signs,
                        enabled = monitoringNotificationsEnabled,
                    )
                }
            }
            is MonitoringEffect.MergeLatestAlertSigns -> {
                activeAlertId?.let { alertId ->
                    alertRepository.addSigns(driverId, alertId, effect.signs)
                    notificationCoordinator.notifyConfirmedAlert(
                        alertId = alertId,
                        stage = requireNotNull(monitoringController.state.currentStage),
                        signs = monitoringController.state.latestSigns,
                        enabled = monitoringNotificationsEnabled,
                    )
                }
            }
            is MonitoringEffect.RecordStage3Boundary -> stageSyncRepository.createSynchronizationRecord(
                StageSyncRecordInput(
                    sessionId = sessionId,
                    driverUserId = driverId,
                    recordType = effect.type,
                    periodStartedAtEpochMillis = toEpochMillis(effect.periodStartedAtElapsedMs),
                    periodEndedAtEpochMillis = toEpochMillis(effect.periodEndedAtElapsedMs),
                    eventCount = effect.eventCount,
                    signs = effect.signs,
                ),
            )
        }
    }

    private suspend fun activateLoggedWarning(
        driverId: String, sessionId: String,
        command: com.lhordkent.drivealert.monitoring.WarningOutputCommand,
    ): WarningDeliveryStatus {
        val cameraId = activeDevice?.deviceId
        val protectedMs = stage3PlaybackGuard.remainingMs(cameraId, elapsedClock())
        if (protectedMs > 0L) {
            // Schedule the next eligible repeat from the existing recording's end.
            monitoringController.speakerAccepted(sessionId, protectedMs)
            // The accepted warning already covers this event. Do not record a
            // fictitious new HTTP request or restart the physical audio.
            if (BuildConfig.DEBUG) Log.d("DriveAlertSpeaker", "warning stage=${command.stage} coalesced=stage3_playing")
            return WarningDeliveryStatus.DELIVERED
        }
        val requestId = monitoringLogWriter?.request(driverId, sessionId, wallClock(), command.stage.ordinal + 1, command.repeat)
        try {
            val startedAt = elapsedClock()
            val result = withSpeakerRequest { warningOutputGateway.activateSafely(command) }
            if (result == WarningDeliveryStatus.DELIVERED) {
                cameraId?.let { stage3PlaybackGuard.accepted(it, command.cameraPlaybackStage, elapsedClock()) }
                monitoringController.speakerAccepted(sessionId, command.speakerRepeatDelayMs)
            }
            if (BuildConfig.DEBUG) Log.d("DriveAlertSpeaker", "warning stage=${command.stage} repeat=${command.repeat} result=$result took=${elapsedClock() - startedAt}ms")
            requestId?.let { monitoringLogWriter?.result(driverId, sessionId, it, wallClock(), result) }
            return result
        } catch (cancelled: kotlinx.coroutines.CancellationException) {
            requestId?.let { monitoringLogWriter?.result(driverId, sessionId, it, wallClock(), null) }
            throw cancelled
        }
    }

    private suspend fun persistHighestStage(driverId: String, sessionId: String) {
        val stage = monitoringController.state.currentStage ?: return
        if ((highestPersistedStage?.ordinal ?: -1) >= stage.ordinal) return
        monitoringSessionRepository.updateHighestStage(driverId, sessionId, stage)
        highestPersistedStage = stage
    }

    private fun publishMonitoringState() {
        mutableState.update { it.copy(monitoring = monitoringController.state) }
    }

    private fun resetBrightness() {
        brightnessGeneration++
        brightnessSampleJob?.cancel()
        brightnessSampleJob = null
        brightnessGate.reset()
        brightnessTracker.reset()
        lastBrightnessTimestampMs = null
        mutableState.update { it.copy(lowLight = null, ambientLuminance = null, smoothedLuminance = null) }
    }

    private fun resetLighting() {
        resetMovement()
        repeatWarningJob?.cancel()
        // Prevent queued results from the previous session from reusing cached quality.
        observationCutoffMs = elapsedClock()
        targetConfigurationRevision = processor.configure(if (regionKey != null) mutableState.value.driverRegion else null)
        targetGeneration = -1L
        lightingTracker.reset()
        regionalLightingTracker?.reset()
        calibrationLightingGrace.reset()
        engine.invalidateDriverTarget()
        mutableState.update { it.copy(lighting = FaceLightingAssessment(), calibrationLightingGraceActive = false, driverTracking = DriverTrackingState(if (regionKey == null) DriverTrackingStatus.UNCONFIGURED else DriverTrackingStatus.ACQUIRING), detection = null, faceAttributes = null) }
    }

    private fun clearCameraReadings() {
        observationCutoffMs = elapsedClock()
        lastFrameTimestampMs = null
        resultWatchdog.reset()
        resetBrightness()
        resetLighting()
        // An unobserved interval cannot keep a previous drowsiness episode active.
        // Confirmed events and warning history remain in the current session.
        monitoringController.interruptObservations()
        visibilityAlertController.interrupt()
        visibilityNotificationCoordinator.clear()
        mutableState.update {
            it.copy(faceDetected = null, detection = null, faceAttributes = null,
                visibilityIssue = null, visibilityAcknowledgementRequired = null)
        }
    }

    /** A late result pauses evidence; it must not reconfigure the face selector or
     * turn a lighting timeout into a new driver and a full calibration restart. */
    private fun pauseCameraAssessments() {
        resultWatchdog.reset()
        resetMovement()
        repeatWarningJob?.cancel()
        engine.invalidateTracking()
        lightingTracker.update(elapsedClock(), null)
        regionalLightingTracker?.reset()
        calibrationLightingGrace.reset()
        monitoringController.interruptObservations()
        visibilityAlertController.interrupt()
        visibilityNotificationCoordinator.clear()
        val calibrationProgress = engine.calibrationProgress()
        mutableState.update {
            it.copy(faceDetected = null, detection = null, faceAttributes = null,
                lighting = FaceLightingAssessment(), calibrationLightingGraceActive = false,
                driverTracking = it.driverTracking.copy(status = DriverTrackingStatus.ACQUIRING, bounds = null),
                calibrationProgress = if (it.calibrationInProgress) calibrationProgress else it.calibrationProgress,
                visibilityIssue = null, visibilityAcknowledgementRequired = null)
        }
    }

    private fun expireCameraReadings() {
        if (mutableState.value.streamState != StreamConnectionState.CONNECTED) return
        val now = elapsedClock()
        val frameStale = lastFrameTimestampMs?.let { now - it > CAMERA_READING_STALE_MS } == true
        val detectionStale = resultWatchdog.expired(now)
        if (frameStale || detectionStale) {
            if (BuildConfig.DEBUG) Log.d("DriverFaceLock", "expire frame=$frameStale detection=$detectionStale")
            if (frameStale) lastFrameTimestampMs = null
            pauseCameraAssessments()
        } else {
            // Each result still needs fresh lighting and capture time before it
            // can assess drowsiness. Do not erase detector continuity merely
            // because the previous sample ages while a new frame is processing.
            if (mutableState.value.detection?.timestampMs?.let { now - it > DriverFaceSelector.MAX_FRAME_GAP_MS } == true) {
                // Hide old readings immediately. Keeping the engine's temporal
                // state is not permission to display or repeat stale evidence.
                calibrationLightingGrace.reset()
                mutableState.update { it.copy(detection = null, faceDetected = null, faceAttributes = null,
                    lighting = FaceLightingAssessment(), calibrationLightingGraceActive = false) }
            }
            if (lastBrightnessTimestampMs?.let { now - it > CAMERA_READING_STALE_MS } == true) resetBrightness()
        }
    }

    private fun toEpochMillis(elapsedMs: Long): Long {
        // The session can end while a slow speaker request is in flight; never crash on that.
        val elapsedStart = sessionStartedAtElapsedMs ?: return wallClock()
        val epochStart = sessionStartedAtEpochMillis ?: return wallClock()
        return epochStart + (elapsedMs - elapsedStart).coerceAtLeast(0L)
    }

    private fun scheduleReconnect(message: String) {
        streamGeneration++
        source?.stop()
        source = null
        sourceStreamUrl = null
        clearCameraReadings()
        if (!streamWanted) return
        mutableState.update {
            it.copy(
                streamState = if (reconnectAttempt >= 3) StreamConnectionState.UNAVAILABLE else StreamConnectionState.RECONNECTING,
                errorMessage = message,
            )
        }
        reconnectJob?.cancel()
        reconnectJob = scope.launch {
            val delayMs = minOf(8_000L, 1_000L shl minOf(reconnectAttempt, 3))
            reconnectAttempt++
            delay(delayMs)
            activeDevice?.let(::connect)
        }
    }

    private fun stopStream(resetAlignment: Boolean) {
        calibrationPingJob?.cancel()
        streamWanted = false
        heartbeatJob?.cancel()
        heartbeatJob = null
        streamGeneration++
        visionHealthJob?.cancel()
        visionHealthJob = null
        reconnectJob?.cancel()
        source?.stop()
        source = null
        sourceStreamUrl = null
        latestPreview?.release()
        latestPreview = null
        mutablePreviewFrame.value = null
        inferenceGate.reset()
        clearCameraReadings()
        mutableState.update {
            it.copy(
                faceDetected = null,
                faceAttributes = null,
                alignmentConfirmed = if (resetAlignment) false else it.alignmentConfirmed,
            )
        }
    }

    override fun close() {
        accessJob?.cancel()
        stopMonitoring(interrupted = true)
        stopStream(resetAlignment = true)
        processor.close()
    }

    companion object {
        private const val INFERENCE_INTERVAL_MS = 100L
        private const val MONITORING_TICK_MS = 250L
        private const val BRIGHTNESS_SAMPLE_INTERVAL_MS = 1_000L
        private const val CAMERA_READING_STALE_MS = 3_000L
        private const val VISIBILITY_LOG_TAG = "DriveAlertVisibility"
    }
}

/** Activity-scoped facade over the application-scoped camera and monitoring runtime. */
class DriverVisionViewModel(application: Application) : AndroidViewModel(application) {
    private val runtime = (application as DriveAlertApplication).container.driverVisionRuntime
    private var driverUserId: String? = null

    init { runtime.beginAppAlignmentSession() }

    val state: StateFlow<DriverVisionUiState> = runtime.state
    val previewFrame: StateFlow<SharedBitmapFrame?> = runtime.previewFrame

    fun bindDriver(driverUserId: String?) {
        this.driverUserId = driverUserId
        if (driverUserId == null &&
            (runtime.state.value.monitoring.isActive || MonitoringRecoveryStore(getApplication()).load() != null)
        ) DriveAlertMonitoringService.stop(getApplication(), interrupted = true)
        runtime.bindDriver(driverUserId)
    }

    fun startVision() = runtime.startVision()
    fun retryVisionConnection() = runtime.retryVisionConnection()

    fun returnToBleProvisioning(onReady: () -> Unit = {}) {
        runtime.returnToBleProvisioning(onReady)
        DriveAlertMonitoringService.dismissAfterRuntimeStop(getApplication())
    }

    fun openBleSetup(onReady: () -> Unit = {}) {
        runtime.openBleSetup(onReady)
        DriveAlertMonitoringService.dismissAfterRuntimeStop(getApplication())
    }

    fun confirmAlignment() = runtime.confirmAlignment()
    fun updateDriverRegion(region: DriverRegion) = runtime.updateDriverRegion(region)

    fun disconnectCurrentSession(onDisconnected: () -> Unit = {}) {
        runtime.disconnectCurrentSession(onDisconnected)
        DriveAlertMonitoringService.dismissAfterRuntimeStop(getApplication())
    }

    fun prepareForAccountChange(onComplete: () -> Unit) {
        runtime.prepareForAccountChange(onComplete)
        DriveAlertMonitoringService.dismissAfterRuntimeStop(getApplication())
    }

    fun startCalibration() = runtime.startCalibration()
    fun beginCalibrationPhase(expected: CalibrationProgress) = runtime.beginCalibrationPhase(expected)
    suspend fun prepareCalibrationPhase(expected: CalibrationProgress): Boolean = runtime.prepareCalibrationPhase(expected)
    fun previousCalibrationPhase() = runtime.previousCalibrationPhase()
    fun cancelCalibration() = runtime.cancelCalibration()

    fun startMonitoring(
        sound: WarningSound = WarningSound.DIGITAL_BEEP,
        volume: PreferredVolume = PreferredVolume.MEDIUM,
        notificationsEnabled: Boolean = true,
        accessoryMode: DriverAccessoryMode = DriverAccessoryMode.NONE,
    ) {
        val driverId = driverUserId ?: return
        DriveAlertMonitoringService.start(
            context = getApplication(),
            driverId = driverId,
            sound = sound,
            volume = volume,
            notificationsEnabled = notificationsEnabled,
            accessoryMode = accessoryMode,
        )
    }

    fun stopMonitoring(interrupted: Boolean = false) =
        DriveAlertMonitoringService.stop(getApplication(), interrupted)

    fun previewWarningSound(sound: WarningSound, volume: PreferredVolume) =
        runtime.previewWarningSound(sound, volume)

    fun continueWithDegradedMonitoring() = runtime.continueWithDegradedMonitoring()
    fun dismissVisibilityAcknowledgement() = runtime.dismissVisibilityAcknowledgement()
}

private fun MonitoringDetectionResult.normalSigns() = buildSet {
    if (eye.state == TemporalState.NORMAL) add(VisibleSign.PROLONGED_EYE_CLOSURE)
    if (yawn.state == TemporalState.NORMAL) add(VisibleSign.YAWNING)
    if (head.state == TemporalState.NORMAL) add(VisibleSign.HEAD_NODDING)
}

private fun MonitoringDetectionResult.currentlyConfirmedSigns() = buildSet {
    if (eye.state == TemporalState.CONFIRMED) add(SignType.PROLONGED_EYE_CLOSURE.toVisibleSign())
    if (yawn.state == TemporalState.CONFIRMED) add(SignType.YAWNING.toVisibleSign())
    if (head.state == TemporalState.CONFIRMED) add(SignType.HEAD_NODDING.toVisibleSign())
}

internal fun shouldConnectStreamForDeviceUpdate(
    streamWanted: Boolean,
    nextStreamUrl: String?,
    activeSourceStreamUrl: String?,
    connectionAttemptActive: Boolean,
): Boolean {
    if (!streamWanted || nextStreamUrl == null) return false
    return if (activeSourceStreamUrl != null) {
        activeSourceStreamUrl != nextStreamUrl
    } else {
        !connectionAttemptActive
    }
}
