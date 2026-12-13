package com.lhordkent.drivealert.monitoring

import com.lhordkent.drivealert.detection.model.ConfirmedSignEvent
import com.lhordkent.drivealert.detection.model.SignType
import com.lhordkent.drivealert.postauth.PreferredVolume
import com.lhordkent.drivealert.postauth.VisibleSign
import com.lhordkent.drivealert.postauth.WarningSound
import com.lhordkent.drivealert.postauth.WarningStage
import org.junit.Assert.*
import org.junit.Test

class PersistentWarningRepeaterTest {
    private var now = 0L
    private val stages = WarningStageController()
    private val controller = MonitoringSessionController({ now }, stages)

    @Test
    fun `continuous closure records once and repeats every 2300 ms`() {
        controller.start("session")
        now = 2_000L
        val first = controller.accept(listOf(event(SignType.PROLONGED_EYE_CLOSURE)))
        assertEquals(1, first.filterIsInstance<MonitoringEffect.RecordAlert>().size)
        assertEquals(1, first.filterIsInstance<MonitoringEffect.ActivateWarning>().size)
        now = 4_299L
        assertTrue(eyes().isEmpty())
        for (time in listOf(4_300L, 6_600L)) {
            now = time
            assertEquals(listOf(MonitoringEffect.RepeatWarning(WarningStage.STAGE_1, eyeSigns)), eyes())
            assertEquals(1, controller.state.confirmedEventCount)
            assertEquals(WarningStage.STAGE_1, controller.state.currentStage)
            assertEquals(2_000L, stages.periodStartedAtMs())
            assertEquals(2_000L, controller.state.latestEventAtElapsedMs)
        }
    }

    @Test
    fun `yawn and head reminders share one alarm interval and merge simultaneous requests`() {
        controller.start("session")
        now = 3_000L
        val signs = setOf(VisibleSign.YAWNING, VisibleSign.HEAD_NODDING)
        controller.accept(listOf(event(SignType.YAWNING), event(SignType.HEAD_NODDING)), signs)
        now = 5_299L
        assertTrue(controller.accept(emptyList(), signs).isEmpty())
        now = 5_300L
        assertEquals(listOf(MonitoringEffect.RepeatWarning(WarningStage.STAGE_1, signs)), controller.accept(emptyList(), signs))
        assertEquals(1, controller.state.confirmedEventCount)
    }

    @Test
    fun `recovery or unavailable channel clears reminders and new closure is a new incident`() {
        controller.start("session")
        controller.accept(listOf(event(SignType.PROLONGED_EYE_CLOSURE)))
        now = 1_000L
        controller.accept(emptyList(), emptySet())
        now = 4_000L
        assertTrue(controller.accept(emptyList(), emptySet()).isEmpty())
        now = 6_000L
        val next = controller.accept(listOf(event(SignType.PROLONGED_EYE_CLOSURE)))
        assertEquals(1, next.filterIsInstance<MonitoringEffect.RecordAlert>().size)
        assertEquals(2, controller.state.confirmedEventCount)
        now = 8_300L
        assertEquals(WarningStage.STAGE_2, eyes().filterIsInstance<MonitoringEffect.RepeatWarning>().single().stage)
    }

    @Test
    fun `overlapping signs share one repeat schedule`() {
        val repeater = PersistentWarningRepeater()
        val both = eyeSigns + VisibleSign.YAWNING
        repeater.update(0, both)
        repeater.update(1_000, setOf(VisibleSign.YAWNING))
        assertEquals(both, repeater.update(3_000, both))
        assertTrue(repeater.update(5_000, both).isEmpty())
        assertEquals(eyeSigns, repeater.update(5_300, eyeSigns))
    }

    @Test
    fun `delayed frames skip missed slots and tick alone never generates reminders`() {
        controller.start("session")
        controller.accept(listOf(event(SignType.PROLONGED_EYE_CLOSURE)))
        now = 10_500L
        assertTrue(controller.tick().isEmpty())
        assertEquals(1, eyes().filterIsInstance<MonitoringEffect.RepeatWarning>().size)
        assertTrue(eyes().isEmpty())
        now = 12_799L
        assertTrue(eyes().isEmpty())
        now = 12_800L
        assertEquals(1, eyes().filterIsInstance<MonitoringEffect.RepeatWarning>().size)
    }

    @Test
    fun `sixty second transition supersedes repeat regardless of ticker order`() {
        for (tickFirst in listOf(false, true)) {
            now = 0
            controller.start("session")
            controller.accept(listOf(event(SignType.PROLONGED_EYE_CLOSURE)))
            now = 60_000L
            val effects = if (tickFirst) controller.tick() + eyes() else eyes() + controller.tick()
            assertEquals(listOf(MonitoringEffect.ActivateWarning(WarningStage.STAGE_2)), effects)
            assertEquals(1, controller.state.confirmedEventCount)
            now = 62_300L
            assertEquals(listOf(MonitoringEffect.RepeatWarning(WarningStage.STAGE_2, eyeSigns)), eyes())
        }
    }

    @Test
    fun `stop and restart discard previous repeat schedules`() {
        controller.start("old")
        controller.accept(listOf(event(SignType.PROLONGED_EYE_CLOSURE)))
        controller.stop()
        now = 4_000L
        assertTrue(eyes().isEmpty())
        controller.start("new")
        assertTrue(controller.tick().isEmpty())
        assertTrue(controller.accept(emptyList(), emptySet()).isEmpty())
        controller.accept(listOf(event(SignType.PROLONGED_EYE_CLOSURE)))
        now = 6_299L
        assertTrue(eyes().isEmpty())
        now = 6_300L
        assertEquals(1, eyes().filterIsInstance<MonitoringEffect.RepeatWarning>().size)
    }

    @Test
    fun `clearing camera evidence does not consume a pending stage three synchronization boundary`() {
        controller.start("session")
        repeat(4) { index ->
            now = index * 1_000L
            controller.accept(emptyList(), emptySet())
            controller.accept(listOf(event(SignType.PROLONGED_EYE_CLOSURE)))
        }
        assertEquals(WarningStage.STAGE_3, controller.state.currentStage)
        now = 62_000L
        assertTrue(controller.accept(emptyList(), emptySet()).isEmpty())
        val effects = controller.tick()
        assertEquals(1, effects.filterIsInstance<MonitoringEffect.RecordStage3Boundary>().size)
    }

    private fun eyes() = controller.accept(emptyList(), eyeSigns)

    @Test
    fun `late camera acceptance spaces repeats from playback instead of detection`() {
        controller.start("session")
        controller.accept(listOf(event(SignType.PROLONGED_EYE_CLOSURE)))
        now = 400L
        controller.speakerAccepted("session", 2_300L)
        now = 2_699L
        assertTrue(eyes().isEmpty())
        now = 2_700L
        assertEquals(1, eyes().filterIsInstance<MonitoringEffect.RepeatWarning>().size)
        now = 2_800L
        controller.speakerAccepted("session", 2_300L)
        now = 5_099L
        assertTrue(eyes().isEmpty())
        now = 5_100L
        assertEquals(1, eyes().filterIsInstance<MonitoringEffect.RepeatWarning>().size)
        assertEquals(1, controller.state.confirmedEventCount)
    }

    @Test
    fun `long speech defers reminders and old session responses cannot delay a new session`() {
        controller.start("old")
        controller.accept(listOf(event(SignType.PROLONGED_EYE_CLOSURE)))
        now = 100L
        controller.speakerAccepted("old", 10_300L)
        now = 10_399L
        assertTrue(eyes().isEmpty())
        now = 10_400L
        assertEquals(1, eyes().filterIsInstance<MonitoringEffect.RepeatWarning>().size)
        controller.stop()
        controller.start("new")
        controller.accept(listOf(event(SignType.PROLONGED_EYE_CLOSURE)))
        controller.speakerAccepted("old", 10_300L)
        now = 12_700L
        assertEquals(1, eyes().filterIsInstance<MonitoringEffect.RepeatWarning>().size)
    }

    @Test
    fun `each sign gets alarms at every stage and one combined track after stage three recovery`() {
        for (type in SignType.values()) {
            now = 0
            controller.start("session")
            val signs = setOf(type.toVisibleSign())
            for (stage in WarningStage.values() + WarningStage.STAGE_3) {
                now += 11_000
                val activation = controller.accept(listOf(event(type))).filterIsInstance<MonitoringEffect.ActivateWarning>().single()
                assertEquals(stage, activation.stage)
                val alarm = activation.stage.warningOutputCommand(WarningSound.ALARM_CLOCK, PreferredVolume.HIGH)
                assertNull(alarm.spokenAdvisory)
                assertNotEquals(WarningStage.STAGE_3, alarm.cameraPlaybackStage)
                now += 2_300
                val repeat = controller.accept(emptyList(), signs).single() as MonitoringEffect.RepeatWarning
                assertEquals(alarm.copy(repeat = true), repeat.warningOutputCommand(alarm.sound, alarm.volume))
                controller.speakerAccepted("session", alarm.speakerRepeatDelayMs)
                assertFalse(controller.claimAdvisory(signs))
                controller.accept(emptyList(), emptySet())
                now += 2_299
                assertFalse(controller.claimAdvisory(signs))
                now++
                assertFalse(controller.claimAdvisory(emptySet()))
                assertEquals(stage == WarningStage.STAGE_3, controller.claimAdvisory(signs))
                assertFalse(controller.claimAdvisory(signs))
            }
            assertEquals(4, controller.state.confirmedEventCount)
        }
    }

    @Test
    fun `overlapping signs must all recover with usable evidence`() {
        reachStage3WithClosedEyes()
        val yawning = setOf(VisibleSign.YAWNING)
        val both = eyeSigns + yawning
        now += 500
        controller.accept(listOf(event(SignType.YAWNING)), both)
        now += 1_800
        assertEquals(listOf(MonitoringEffect.RepeatWarning(WarningStage.STAGE_3, yawning)),
            controller.accept(emptyList(), yawning))
        assertFalse(controller.claimAdvisory(eyeSigns))
        controller.accept(emptyList(), emptySet())
        assertFalse(controller.claimAdvisory(yawning))
        assertTrue(controller.claimAdvisory(both))
        assertEquals(3, controller.state.confirmedEventCount)
    }

    @Test
    fun `camera loss and session restart discard speech`() {
        reachStage3WithClosedEyes()
        controller.interruptObservations()
        assertFalse(controller.claimAdvisory(eyeSigns))
        reachStage3WithClosedEyes()
        controller.stop()
        controller.start("new")
        assertFalse(controller.claimAdvisory(eyeSigns))
    }

    @Test
    fun `timer escalation with ongoing sign arms recovery speech`() {
        controller.start("session")
        controller.accept(listOf(event(SignType.PROLONGED_EYE_CLOSURE)))
        now = 120_000
        controller.tick()
        controller.accept(emptyList(), emptySet())
        assertTrue(controller.claimAdvisory(eyeSigns))
        assertEquals(1, controller.state.confirmedEventCount)
    }

    @Test
    fun `persistent new sign resumes when the existing camera recording ends`() {
        reachStage3WithClosedEyes()
        controller.accept(emptyList(), emptySet())
        assertTrue(controller.claimAdvisory(eyeSigns))
        val guard = Stage3PlaybackGuard()
        val mixed = recoveryAdvisory(WarningSound.ALARM_CLOCK, PreferredVolume.HIGH)
        guard.accepted("camera", mixed.cameraPlaybackStage, now)
        controller.speakerAccepted("session", mixed.speakerRepeatDelayMs)
        now += 3_000
        controller.accept(listOf(event(SignType.YAWNING)))
        controller.speakerAccepted("session", guard.remainingMs("camera", now))
        val signs = setOf(VisibleSign.YAWNING)
        now += 7_299
        assertTrue(controller.accept(emptyList(), signs).isEmpty())
        now++
        assertEquals(listOf(MonitoringEffect.RepeatWarning(WarningStage.STAGE_3, signs)),
            controller.accept(emptyList(), signs))
    }

    @Test
    fun `new incident during protected speech waits for speaker and quiet boundary stays silent`() {
        reachStage3WithClosedEyes()
        controller.accept(emptyList(), emptySet())
        assertTrue(controller.claimAdvisory(eyeSigns))
        controller.speakerAccepted("session", 10_300)
        now += 3_000
        controller.accept(listOf(event(SignType.PROLONGED_EYE_CLOSURE)))
        controller.accept(emptyList(), emptySet())
        assertFalse(controller.claimAdvisory(eyeSigns))
        now += 7_300
        assertTrue(controller.claimAdvisory(eyeSigns))
        now = 68_000
        assertTrue(controller.tick().single() is MonitoringEffect.RecordStage3Boundary)
    }

    private fun reachStage3WithClosedEyes(): List<MonitoringEffect> {
        controller.start("session")
        now = 3_000L
        controller.accept(listOf(event(SignType.YAWNING)))
        controller.accept(emptyList(), emptySet())
        now = 5_000L
        controller.accept(listOf(event(SignType.HEAD_NODDING)))
        controller.accept(emptyList(), emptySet())
        now = 8_000L
        return controller.accept(listOf(event(SignType.PROLONGED_EYE_CLOSURE)))
    }

    private fun event(type: SignType) = ConfirmedSignEvent(type, now, 2_000L, 0.1, 0.2, "calibration", 3)

    private val eyeSigns = setOf(VisibleSign.PROLONGED_EYE_CLOSURE)
}
