package com.lhordkent.drivealert.monitoring

import com.lhordkent.drivealert.data.local.entity.StageSyncRecordType
import com.lhordkent.drivealert.detection.model.ConfirmedSignEvent
import com.lhordkent.drivealert.detection.model.SignType
import com.lhordkent.drivealert.postauth.PreferredVolume
import com.lhordkent.drivealert.postauth.VisibleSign
import com.lhordkent.drivealert.postauth.WarningSound
import com.lhordkent.drivealert.postauth.WarningStage
import kotlinx.coroutines.CancellationException

data class ActiveMonitoringState(
    val isActive: Boolean = false,
    val sessionId: String? = null,
    val startedAtElapsedMs: Long? = null,
    val durationMs: Long = 0L,
    val currentStage: WarningStage? = null,
    val confirmedEventCount: Int = 0,
    val latestSigns: Set<VisibleSign> = emptySet(),
    val latestEventAtElapsedMs: Long? = null,
    val warningDelivery: WarningDeliveryStatus = WarningDeliveryStatus.NOT_REQUESTED,
)

enum class WarningDeliveryStatus(val label: String) {
    NOT_REQUESTED("Not requested"),
    HARDWARE_PENDING("Onboard speaker delivery pending"),
    DELIVERED("Delivered"),
    FAILED("Delivery failed"),
}

data class WarningOutputCommand(
    val stage: WarningStage,
    val sound: WarningSound,
    val volume: PreferredVolume,
    val spokenAdvisory: String?,
    val repeat: Boolean = false,
) {
    // Stage 3 uses the Stage 1 alarm track until recovery. The monitoring stage stays 3.
    internal val cameraPlaybackStage: WarningStage
        get() = if (stage == WarningStage.STAGE_3 && spokenAdvisory == null) WarningStage.STAGE_1 else stage

    // Include transport and loop scheduling margin over the firmware guard.
    internal val speakerRepeatDelayMs: Long
        get() = if (cameraPlaybackStage == WarningStage.STAGE_3) STAGE_3_SPEECH_GUARD_MS else ALARM_INTERVAL_MS
}

internal const val STAGE_3_SPEECH_GUARD_MS = 10_300L

fun interface WarningOutputGateway {
    suspend fun activate(command: WarningOutputCommand): WarningDeliveryStatus
}

suspend fun WarningOutputGateway.activateSafely(command: WarningOutputCommand): WarningDeliveryStatus =
    try {
        activate(command)
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (_: Exception) {
        WarningDeliveryStatus.FAILED
    }

/** Legacy fallback for previews/tests that intentionally do not perform physical delivery. */
class PendingHardwareWarningOutputGateway : WarningOutputGateway {
    override suspend fun activate(command: WarningOutputCommand) = WarningDeliveryStatus.HARDWARE_PENDING
}

sealed interface MonitoringEffect {
    data class RecordAlert(
        val occurredAtElapsedMs: Long,
        val stage: WarningStage,
        val signs: Set<VisibleSign>,
    ) : MonitoringEffect

    data class ActivateWarning(val stage: WarningStage) : MonitoringEffect

    data class RepeatWarning(val stage: WarningStage, val signs: Set<VisibleSign>) : MonitoringEffect

    data class MergeLatestAlertSigns(val signs: Set<VisibleSign>) : MonitoringEffect

    data class RecordStage3Boundary(
        val type: StageSyncRecordType,
        val periodStartedAtElapsedMs: Long,
        val periodEndedAtElapsedMs: Long,
        val eventCount: Int,
        val signs: Set<VisibleSign>,
    ) : MonitoringEffect
}

private data class WarningPeriod(
    val stage: WarningStage,
    val startedAtMs: Long,
    val recurrence: Boolean,
    val eventCount: Int,
    val signs: Set<VisibleSign>,
)

/** Pure manuscript warning-stage state machine. All time inputs must be monotonic. */
class WarningStageController(
    private val periodDurationMs: Long = DEFAULT_PERIOD_MS,
) {
    private var period: WarningPeriod? = null

    val stage: WarningStage? get() = period?.stage

    init {
        require(periodDurationMs > 0L)
    }

    fun reset() {
        period = null
    }

    fun onDistinctEvent(
        nowMs: Long,
        signs: Set<VisibleSign>,
        persistentlyActiveSigns: Set<VisibleSign> = emptySet(),
    ): List<MonitoringEffect> {
        require(signs.isNotEmpty())
        val effects = advance(nowMs, persistentlyActiveSigns).toMutableList()
        val current = period
        period = when (current?.stage) {
            null -> WarningPeriod(WarningStage.STAGE_1, nowMs, false, 1, signs)
            WarningStage.STAGE_1 -> WarningPeriod(WarningStage.STAGE_2, nowMs, false, 1, signs)
            WarningStage.STAGE_2 -> {
                effects += current.stage3Record(
                    type = StageSyncRecordType.STAGE3_TRANSITION,
                    endedAtMs = nowMs,
                    additionalEventCount = 1,
                    additionalSigns = signs,
                )
                WarningPeriod(WarningStage.STAGE_3, nowMs, false, 1, signs)
            }
            WarningStage.STAGE_3 -> current.copy(
                recurrence = true,
                eventCount = current.eventCount + 1,
                signs = current.signs + signs,
            )
        }
        effects += MonitoringEffect.ActivateWarning(checkNotNull(period).stage)
        return effects
    }

    fun advance(
        nowMs: Long,
        persistentlyActiveSigns: Set<VisibleSign> = emptySet(),
    ): List<MonitoringEffect> {
        val effects = mutableListOf<MonitoringEffect>()
        while (true) {
            val current = period ?: break
            val boundary = current.startedAtMs + periodDurationMs
            if (nowMs < boundary) break
            period = when (current.stage) {
                WarningStage.STAGE_1 -> if (persistentlyActiveSigns.isNotEmpty()) {
                    effects += MonitoringEffect.ActivateWarning(WarningStage.STAGE_2)
                    current.nextPeriod(WarningStage.STAGE_2, boundary, persistentlyActiveSigns)
                } else null
                WarningStage.STAGE_2 -> if (persistentlyActiveSigns.isNotEmpty()) {
                    effects += current.stage3Record(
                        StageSyncRecordType.STAGE3_TRANSITION,
                        boundary,
                        additionalSigns = persistentlyActiveSigns,
                    )
                    effects += MonitoringEffect.ActivateWarning(WarningStage.STAGE_3)
                    current.nextPeriod(WarningStage.STAGE_3, boundary, persistentlyActiveSigns)
                } else {
                    WarningPeriod(WarningStage.STAGE_1, boundary, false, 0, emptySet())
                }
                WarningStage.STAGE_3 -> if (current.recurrence || persistentlyActiveSigns.isNotEmpty()) {
                    effects += current.stage3Record(
                        StageSyncRecordType.STAGE3_PERSISTENCE,
                        boundary,
                        additionalSigns = persistentlyActiveSigns,
                    )
                    if (persistentlyActiveSigns.isNotEmpty()) {
                        effects += MonitoringEffect.ActivateWarning(WarningStage.STAGE_3)
                    }
                    current.nextPeriod(WarningStage.STAGE_3, boundary, persistentlyActiveSigns)
                } else {
                    WarningPeriod(WarningStage.STAGE_2, boundary, false, 0, emptySet())
                }
            }
        }
        return effects
    }

    internal fun periodStartedAtMs(): Long? = period?.startedAtMs

    private fun WarningPeriod.nextPeriod(
        nextStage: WarningStage,
        startedAtMs: Long,
        persistentSigns: Set<VisibleSign>,
    ) = WarningPeriod(
        stage = nextStage,
        startedAtMs = startedAtMs,
        recurrence = false,
        eventCount = if (persistentSigns.isEmpty()) 0 else 1,
        signs = persistentSigns,
    )

    private fun WarningPeriod.stage3Record(
        type: StageSyncRecordType,
        endedAtMs: Long,
        additionalEventCount: Int = 0,
        additionalSigns: Set<VisibleSign> = emptySet(),
    ) = MonitoringEffect.RecordStage3Boundary(
        type = type,
        periodStartedAtElapsedMs = startedAtMs,
        periodEndedAtElapsedMs = endedAtMs,
        eventCount = (eventCount + additionalEventCount).coerceAtLeast(1),
        signs = signs + additionalSigns,
    ).also {
        check(it.signs.isNotEmpty()) {
            "A Stage 3 synchronization boundary must include its qualifying signs."
        }
    }

    companion object {
        const val DEFAULT_PERIOD_MS = 60_000L
    }
}

/** Owns distinct-event accounting for one active monitoring session. */
class MonitoringSessionController(
    private val clock: () -> Long,
    private val warningStages: WarningStageController = WarningStageController(),
) {
    private val seenEvents = mutableSetOf<Pair<SignType, Long>>()
    private var activeEpisodeSigns = emptySet<VisibleSign>()
    private val warningRepeater = PersistentWarningRepeater()
    private var awaitingRecovery = emptySet<VisibleSign>()
    private var speakerFreeAtMs = 0L
    var state: ActiveMonitoringState = ActiveMonitoringState()
        private set

    fun start(sessionId: String, initialDurationMs: Long = 0L) {
        require(sessionId.isNotBlank())
        require(initialDurationMs >= 0L)
        warningStages.reset()
        warningRepeater.reset()
        awaitingRecovery = emptySet()
        speakerFreeAtMs = 0L
        seenEvents.clear()
        activeEpisodeSigns = emptySet()
        val now = clock()
        state = ActiveMonitoringState(
            isActive = true,
            sessionId = sessionId,
            startedAtElapsedMs = now - initialDurationMs.coerceAtMost(now),
            durationMs = initialDurationMs,
        )
    }

    fun stop() {
        warningStages.reset()
        warningRepeater.reset()
        awaitingRecovery = emptySet()
        speakerFreeAtMs = 0L
        seenEvents.clear()
        activeEpisodeSigns = emptySet()
        state = ActiveMonitoringState()
    }

    fun accept(
        events: List<ConfirmedSignEvent>,
        currentlyConfirmedSigns: Set<VisibleSign> = events.mapTo(linkedSetOf()) { it.type.toVisibleSign() },
    ): List<MonitoringEffect> {
        if (!state.isActive) return emptyList()
        val effects = acceptEvents(events, currentlyConfirmedSigns).toMutableList()
        val now = clock()
        // Empty-sign calls also clear evidence on camera loss; their callers may
        // intentionally ignore effects. Leave quiet-period transitions to tick().
        if (currentlyConfirmedSigns.isNotEmpty()) effects += warningStages.advance(now, activeEpisodeSigns)
        state = state.copy(durationMs = duration(now), currentStage = warningStages.stage)
        val due = warningRepeater.update(now, currentlyConfirmedSigns)
        val stage = state.currentStage
        if (stage == WarningStage.STAGE_3) awaitingRecovery = awaitingRecovery + currentlyConfirmedSigns
        else awaitingRecovery = emptySet()
        if (effects.any { it is MonitoringEffect.ActivateWarning }) {
            warningRepeater.warningActivated(now)
        } else if (stage != null && due.isNotEmpty()) {
            effects += MonitoringEffect.RepeatWarning(stage, due)
        }
        return effects
    }

    private fun acceptEvents(
        events: List<ConfirmedSignEvent>,
        currentlyConfirmedSigns: Set<VisibleSign>,
    ): List<MonitoringEffect> {
        if (!state.isActive) return emptyList()
        val episodeContinues = activeEpisodeSigns.any { it in currentlyConfirmedSigns }
        if (!episodeContinues) activeEpisodeSigns = emptySet()
        if (events.isEmpty()) return emptyList()
        val distinct = events.filter { seenEvents.add(it.type to it.timestampMs) }
        if (distinct.isEmpty()) return emptyList()
        val now = clock()
        val signs = distinct.mapTo(linkedSetOf()) { it.type.toVisibleSign() }
        if (activeEpisodeSigns.isNotEmpty()) {
            activeEpisodeSigns = activeEpisodeSigns + signs
            state = state.copy(
                durationMs = duration(now),
                latestSigns = state.latestSigns + signs,
                latestEventAtElapsedMs = now,
            )
            return listOf(MonitoringEffect.MergeLatestAlertSigns(signs))
        }
        val stageEffects = warningStages.onDistinctEvent(now, signs, activeEpisodeSigns)
        val effects = stageEffects.filterNotTo(mutableListOf()) {
            it is MonitoringEffect.RecordStage3Boundary
        }
        val stage = requireNotNull(warningStages.stage)
        state = state.copy(
            durationMs = duration(now),
            currentStage = stage,
            confirmedEventCount = state.confirmedEventCount + 1,
            latestSigns = signs,
            latestEventAtElapsedMs = now,
        )
        activeEpisodeSigns = signs
        effects += MonitoringEffect.RecordAlert(now, stage, signs)
        effects += stageEffects.filterIsInstance<MonitoringEffect.RecordStage3Boundary>()
        return effects
    }

    fun tick(): List<MonitoringEffect> {
        if (!state.isActive) return emptyList()
        val now = clock()
        val effects = warningStages.advance(now, activeEpisodeSigns)
        if (warningStages.stage != WarningStage.STAGE_3) awaitingRecovery = emptySet()
        if (effects.any { it is MonitoringEffect.ActivateWarning }) {
            warningRepeater.warningActivated(now)
            if (warningStages.stage == WarningStage.STAGE_3) awaitingRecovery = awaitingRecovery + activeEpisodeSigns
        }
        state = state.copy(durationMs = duration(now), currentStage = warningStages.stage)
        return effects
    }

    fun interruptObservations() {
        awaitingRecovery = emptySet()
        accept(emptyList(), emptySet())
    }

    // Called only on fresh, usable frames. Missing measurements cannot prove recovery.
    internal fun claimAdvisory(normalSigns: Set<VisibleSign>): Boolean {
        if (state.currentStage != WarningStage.STAGE_3 || awaitingRecovery.isEmpty() ||
            activeEpisodeSigns.isNotEmpty() || !normalSigns.containsAll(awaitingRecovery) ||
            clock() < speakerFreeAtMs) return false
        awaitingRecovery = emptySet()
        return true
    }

    fun setWarningDelivery(status: WarningDeliveryStatus) {
        state = state.copy(warningDelivery = status)
    }

    fun speakerAccepted(sessionId: String, minimumDelayMs: Long) {
        if (state.isActive && state.sessionId == sessionId) {
            val now = clock()
            speakerFreeAtMs = maxOf(speakerFreeAtMs, now + minimumDelayMs)
            warningRepeater.speakerAccepted(now, minimumDelayMs)
        }
    }

    private fun duration(nowMs: Long) = (nowMs - checkNotNull(state.startedAtElapsedMs)).coerceAtLeast(0L)
}

fun SignType.toVisibleSign() = when (this) {
    SignType.PROLONGED_EYE_CLOSURE -> VisibleSign.PROLONGED_EYE_CLOSURE
    SignType.YAWNING -> VisibleSign.YAWNING
    SignType.HEAD_NODDING -> VisibleSign.HEAD_NODDING
}

fun WarningStage.warningOutputCommand(sound: WarningSound, volume: PreferredVolume) = WarningOutputCommand(
    stage = this,
    sound = sound,
    volume = volume,
    spokenAdvisory = null,
)

internal fun MonitoringEffect.RepeatWarning.warningOutputCommand(sound: WarningSound, volume: PreferredVolume) =
    stage.warningOutputCommand(sound, volume).copy(repeat = true)

internal fun recoveryAdvisory(sound: WarningSound, volume: PreferredVolume) =
    WarningOutputCommand(WarningStage.STAGE_3, sound, volume, REST_ADVISORY)

const val REST_ADVISORY = "DriveAlert recommends stopping in a safe place and taking a rest."
