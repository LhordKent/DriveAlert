package com.lhordkent.drivealert.monitoring

import com.lhordkent.drivealert.detection.face.DriverTrackingState
import com.lhordkent.drivealert.detection.face.DriverTrackingStatus
import com.lhordkent.drivealert.detection.face.FaceAttributeShadowTracker
import com.lhordkent.drivealert.detection.model.FaceAttributeProbabilities
import com.lhordkent.drivealert.detection.model.RegionalVisibility
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.assertNull
import org.junit.Test

class VisibilityAlertControllerTest {
    @Test
    fun `the recorded mask spike cannot warn after a clear mouth sample`() {
        val controller = VisibilityAlertController()
        val tracker = FaceAttributeShadowTracker()
        val tracking = DriverTrackingState(status = DriverTrackingStatus.LOCKED)
        val scores = listOf(0L to 0.98046875f, 558L to 0.921875f, 1_231L to 0.07421875f,
            1_964L to 0.5390625f, 2_661L to 0.00390625f, 3_232L to 0f)
        fun effects(time: Long): List<VisibilityAlertEffect> {
            val attributes = tracker.snapshot(time)
            val evidence = attributes.lowerFaceWarningEvidence(time, declared = false)
            val visibility = RegionalVisibility(lowerFaceObstructed = attributes.lowerFaceObstructed == true)
                .forWarnings(evidence)
            val lighting = FaceLightingAssessment(timestampMs = time, quality = LightingQuality.USABLE)
            val issue = monitoringVisibilityIssue(true, lighting, tracking, true, visibility)
            return controller.update(time, issue, lighting, evidence == LowerFaceWarningEvidence.SUPPORTED)
        }
        for ((time, score) in scores) {
            tracker.accept(time, FaceAttributeProbabilities(1f, 1f, 0f, score, 0f), 320.0)
            assertTrue(effects(time).isEmpty())
        }
        assertEquals(true, tracker.snapshot(3_600).lowerFaceObstructed)
        assertTrue(effects(3_600).isEmpty())
        assertNull(controller.reportedIssue)
    }

    @Test
    fun `mouth warning and reminders need current support and clear evidence starts a new countdown`() {
        val controller = VisibilityAlertController()
        val issue = VisibilityIssue.LOWER_FACE_OBSTRUCTED
        val notify = listOf(VisibilityAlertEffect.Notify(issue))
        controller.update(0, issue)
        assertTrue(controller.update(3_000, issue, lowerFaceWarningSupported = false).isEmpty())
        assertEquals(notify, controller.update(3_100, issue))
        assertEquals(0L, controller.lowerFaceWarningEpisode(issue))
        assertTrue(controller.update(33_100, issue, lowerFaceWarningSupported = false).isEmpty())
        controller.update(33_200, null)
        assertNull(controller.lowerFaceWarningEpisode(issue))
        controller.update(33_300, issue)
        assertEquals(33_300L, controller.lowerFaceWarningEpisode(issue))
        assertTrue(controller.update(36_299, issue).isEmpty())
        assertEquals(notify, controller.update(36_300, issue))
    }

    @Test
    fun `stale positives cannot support a mouth warning and clear mouth preserves the eye issue`() {
        val attributes = FaceAttributeShadowTracker().accept(
            100L, FaceAttributeProbabilities(1f, 1f, 0f, 0.80f, 0f), 100.0,
        )
        assertEquals(LowerFaceWarningEvidence.SUPPORTED, attributes.lowerFaceWarningEvidence(1_100, declared = false))
        assertEquals(LowerFaceWarningEvidence.CLEAR, attributes.lowerFaceWarningEvidence(1_101, declared = false))
        assertEquals(RegionalVisibility(eyeRegionObstructed = true),
            RegionalVisibility(lowerFaceObstructed = true, eyeRegionObstructed = true)
                .forWarnings(LowerFaceWarningEvidence.CLEAR))
    }

    @Test
    fun `mask attribution changes update the same episode without repeated speech`() {
        val controller = VisibilityAlertController()
        controller.update(0, VisibilityIssue.LOWER_FACE_OBSTRUCTED)
        assertEquals(listOf(VisibilityAlertEffect.Notify(VisibilityIssue.LOWER_FACE_OBSTRUCTED)),
            controller.update(3_000, VisibilityIssue.LOWER_FACE_OBSTRUCTED))
        controller.update(3_400, VisibilityIssue.BOTH_REGIONS_OBSTRUCTED)
        assertEquals(VisibilityIssue.LOWER_FACE_OBSTRUCTED, controller.reportedIssue)
        assertEquals(listOf(VisibilityAlertEffect.Notify(VisibilityIssue.BOTH_REGIONS_OBSTRUCTED, announce = false)),
            controller.update(6_400, VisibilityIssue.BOTH_REGIONS_OBSTRUCTED))
        controller.update(6_900, VisibilityIssue.LOWER_FACE_OBSTRUCTED)
        assertEquals(listOf(VisibilityAlertEffect.Notify(VisibilityIssue.LOWER_FACE_OBSTRUCTED, announce = false)),
            controller.update(9_900, VisibilityIssue.LOWER_FACE_OBSTRUCTED))
        assertTrue(controller.update(17_999, VisibilityIssue.LOWER_FACE_OBSTRUCTED).isEmpty())
        assertEquals(listOf(VisibilityAlertEffect.Notify(VisibilityIssue.LOWER_FACE_OBSTRUCTED)),
            controller.update(18_000, VisibilityIssue.LOWER_FACE_OBSTRUCTED))
    }

    @Test
    fun `face loss during a reported mouth obstruction is not recovery`() {
        val controller = VisibilityAlertController()
        controller.update(0, VisibilityIssue.LOWER_FACE_OBSTRUCTED)
        controller.update(3_000, VisibilityIssue.LOWER_FACE_OBSTRUCTED)
        assertTrue(controller.update(3_100, VisibilityIssue.FACE_UNAVAILABLE).isEmpty())
        assertEquals(VisibilityIssue.LOWER_FACE_OBSTRUCTED, controller.reportedIssue)
        assertEquals(listOf(VisibilityAlertEffect.Notify(VisibilityIssue.FACE_UNAVAILABLE, announce = false)),
            controller.update(6_100, VisibilityIssue.FACE_UNAVAILABLE))
        controller.update(6_200, VisibilityIssue.LOWER_FACE_OBSTRUCTED)
        assertEquals(listOf(VisibilityAlertEffect.Notify(VisibilityIssue.LOWER_FACE_OBSTRUCTED, announce = false)),
            controller.update(9_200, VisibilityIssue.LOWER_FACE_OBSTRUCTED))
    }

    @Test
    fun `recovery clears the previous notification even if new attribution never matured`() {
        val controller = VisibilityAlertController()
        controller.update(0, VisibilityIssue.LOWER_FACE_OBSTRUCTED)
        controller.update(3_000, VisibilityIssue.LOWER_FACE_OBSTRUCTED)
        controller.update(3_100, VisibilityIssue.FACE_UNAVAILABLE)
        assertTrue(controller.update(3_500, null).isEmpty())
        assertTrue(controller.update(5_499, null).isEmpty())
        assertEquals(listOf(VisibilityAlertEffect.Clear), controller.update(5_500, null))
        assertNull(controller.reportedIssue)
        controller.update(6_000, VisibilityIssue.LOWER_FACE_OBSTRUCTED)
        assertEquals(listOf(VisibilityAlertEffect.Notify(VisibilityIssue.LOWER_FACE_OBSTRUCTED)),
            controller.update(9_000, VisibilityIssue.LOWER_FACE_OBSTRUCTED))
    }

    @Test
    fun `rapid unconfirmed issue changes do not fabricate a regional notification`() {
        val controller = VisibilityAlertController()
        controller.update(0, VisibilityIssue.FACE_UNAVAILABLE)
        controller.update(3_000, VisibilityIssue.FACE_UNAVAILABLE)
        controller.update(3_100, VisibilityIssue.LOWER_FACE_OBSTRUCTED)
        assertTrue(controller.update(4_000, VisibilityIssue.BOTH_REGIONS_OBSTRUCTED).isEmpty())
        assertTrue(controller.update(5_000, VisibilityIssue.FACE_UNAVAILABLE).isEmpty())
        assertEquals(VisibilityIssue.FACE_UNAVAILABLE, controller.reportedIssue)
        assertTrue(controller.update(6_000, null).isEmpty())
        assertEquals(listOf(VisibilityAlertEffect.Clear), controller.update(8_000, null))
    }

    @Test
    fun `lighting never inherits missing face time and attribution cannot double announce`() {
        val controller = VisibilityAlertController()
        assertTrue(controller.update(0, VisibilityIssue.FACE_UNAVAILABLE).isEmpty())
        assertTrue(controller.update(2_000, VisibilityIssue.INSUFFICIENT_LIGHTING).isEmpty())
        assertTrue(controller.update(3_000, VisibilityIssue.INSUFFICIENT_LIGHTING).isEmpty())
        assertEquals(listOf(VisibilityAlertEffect.Notify(VisibilityIssue.INSUFFICIENT_LIGHTING)),
            controller.update(5_000, VisibilityIssue.INSUFFICIENT_LIGHTING))
        assertTrue(controller.update(5_100, VisibilityIssue.FACE_UNAVAILABLE).isEmpty())
        assertEquals(listOf(VisibilityAlertEffect.Notify(VisibilityIssue.FACE_UNAVAILABLE, announce = false)),
            controller.update(8_100, VisibilityIssue.FACE_UNAVAILABLE))
        controller.update(8_200, VisibilityIssue.INSUFFICIENT_LIGHTING)
        assertEquals(listOf(VisibilityAlertEffect.Notify(VisibilityIssue.INSUFFICIENT_LIGHTING, announce = false)),
            controller.update(11_200, VisibilityIssue.INSUFFICIENT_LIGHTING))
        assertTrue(controller.update(34_999, VisibilityIssue.INSUFFICIENT_LIGHTING).isEmpty())
        assertEquals(listOf(VisibilityAlertEffect.Notify(VisibilityIssue.INSUFFICIENT_LIGHTING)),
            controller.update(35_000, VisibilityIssue.INSUFFICIENT_LIGHTING))
    }

    @Test
    fun `lighting cannot be acknowledged and repeats every thirty seconds`() {
        val controller = VisibilityAlertController()
        controller.beginSession(DriverAccessoryMode.MASK_AND_SUNGLASSES)
        controller.update(0, VisibilityIssue.INSUFFICIENT_LIGHTING)
        val notify = listOf(VisibilityAlertEffect.Notify(VisibilityIssue.INSUFFICIENT_LIGHTING))
        assertEquals(notify, controller.update(3_000, VisibilityIssue.INSUFFICIENT_LIGHTING))
        controller.acknowledge(VisibilityIssue.INSUFFICIENT_LIGHTING)
        assertTrue(controller.update(32_999, VisibilityIssue.INSUFFICIENT_LIGHTING).isEmpty())
        assertEquals(notify, controller.update(33_000, VisibilityIssue.INSUFFICIENT_LIGHTING))
    }

    @Test
    fun `lower face obstruction notifies once after three seconds`() {
        val controller = VisibilityAlertController()

        assertTrue(controller.update(0, VisibilityIssue.LOWER_FACE_OBSTRUCTED).isEmpty())
        assertTrue(controller.update(2_999, VisibilityIssue.LOWER_FACE_OBSTRUCTED).isEmpty())
        assertEquals(
            listOf(VisibilityAlertEffect.Notify(VisibilityIssue.LOWER_FACE_OBSTRUCTED)),
            controller.update(3_000, VisibilityIssue.LOWER_FACE_OBSTRUCTED),
        )
        assertTrue(controller.update(5_000, VisibilityIssue.LOWER_FACE_OBSTRUCTED).isEmpty())
    }

    @Test
    fun `sustained facial obstructions repeat every fifteen seconds`() {
        val obstructions = listOf(
            VisibilityIssue.LOWER_FACE_OBSTRUCTED,
            VisibilityIssue.EYE_REGION_OBSTRUCTED,
            VisibilityIssue.BOTH_REGIONS_OBSTRUCTED,
        )
        for (issue in obstructions) {
            val controller = VisibilityAlertController()
            val notify = listOf(VisibilityAlertEffect.Notify(issue))
            controller.update(0, issue)
            assertEquals(notify, controller.update(3_000, issue))
            assertTrue(controller.update(17_999, issue).isEmpty())
            assertEquals(notify, controller.update(18_000, issue))
            assertTrue(controller.update(32_999, issue).isEmpty())
            assertEquals(notify, controller.update(33_000, issue))
        }
    }

    @Test
    fun `face loss waits three seconds and repeats after fifteen seconds`() {
        val controller = VisibilityAlertController()

        controller.update(100, VisibilityIssue.FACE_UNAVAILABLE)
        assertTrue(controller.update(3_099, VisibilityIssue.FACE_UNAVAILABLE).isEmpty())

        assertEquals(
            listOf(VisibilityAlertEffect.Notify(VisibilityIssue.FACE_UNAVAILABLE)),
            controller.update(3_100, VisibilityIssue.FACE_UNAVAILABLE),
        )
        assertTrue(controller.update(18_099, VisibilityIssue.FACE_UNAVAILABLE).isEmpty())
        assertEquals(
            listOf(VisibilityAlertEffect.Notify(VisibilityIssue.FACE_UNAVAILABLE)),
            controller.update(18_100, VisibilityIssue.FACE_UNAVAILABLE),
        )
    }

    @Test
    fun `eye and combined obstructions both require three seconds`() {
        val eyeController = VisibilityAlertController()
        eyeController.update(0, VisibilityIssue.EYE_REGION_OBSTRUCTED)
        assertTrue(eyeController.update(1_000, VisibilityIssue.EYE_REGION_OBSTRUCTED).isEmpty())
        assertEquals(
            listOf(VisibilityAlertEffect.Notify(VisibilityIssue.EYE_REGION_OBSTRUCTED)),
            eyeController.update(3_000, VisibilityIssue.EYE_REGION_OBSTRUCTED),
        )

        val bothController = VisibilityAlertController()
        bothController.update(0, VisibilityIssue.BOTH_REGIONS_OBSTRUCTED)
        assertEquals(
            listOf(VisibilityAlertEffect.Notify(VisibilityIssue.BOTH_REGIONS_OBSTRUCTED)),
            bothController.update(3_000, VisibilityIssue.BOTH_REGIONS_OBSTRUCTED),
        )
    }

    @Test
    fun `brief obstruction clears silently and notified obstruction clears after recovery`() {
        val controller = VisibilityAlertController()
        controller.update(0, VisibilityIssue.LOWER_FACE_OBSTRUCTED)
        assertTrue(controller.update(500, null).isEmpty())

        controller.update(2_000, VisibilityIssue.LOWER_FACE_OBSTRUCTED)
        controller.update(5_000, VisibilityIssue.LOWER_FACE_OBSTRUCTED)
        assertTrue(controller.update(5_100, null).isEmpty())
        assertEquals(VisibilityIssue.LOWER_FACE_OBSTRUCTED, controller.reportedIssue)
        assertTrue(controller.update(7_099, null).isEmpty())
        assertEquals(listOf(VisibilityAlertEffect.Clear), controller.update(7_100, null))
        assertNull(controller.reportedIssue)
    }

    @Test
    fun `separate brief obstructions are not combined`() {
        val controller = VisibilityAlertController()
        controller.update(0, VisibilityIssue.LOWER_FACE_OBSTRUCTED)
        controller.update(1_500, null)

        controller.update(1_600, VisibilityIssue.LOWER_FACE_OBSTRUCTED)

        assertTrue(controller.update(2_100, VisibilityIssue.LOWER_FACE_OBSTRUCTED).isEmpty())
        assertEquals(
            listOf(VisibilityAlertEffect.Notify(VisibilityIssue.LOWER_FACE_OBSTRUCTED)),
            controller.update(4_600, VisibilityIssue.LOWER_FACE_OBSTRUCTED),
        )
    }

    @Test
    fun `declared mask suppresses mouth alerts but a new eye obstruction escalates`() {
        val controller = VisibilityAlertController()
        controller.beginSession(DriverAccessoryMode.MASK)

        assertTrue(controller.update(0, VisibilityIssue.LOWER_FACE_OBSTRUCTED).isEmpty())
        assertTrue(controller.update(5_000, VisibilityIssue.LOWER_FACE_OBSTRUCTED).isEmpty())
        assertTrue(controller.update(6_000, VisibilityIssue.BOTH_REGIONS_OBSTRUCTED).isEmpty())
        assertEquals(
            listOf(VisibilityAlertEffect.Notify(VisibilityIssue.BOTH_REGIONS_OBSTRUCTED)),
            controller.update(9_000, VisibilityIssue.BOTH_REGIONS_OBSTRUCTED),
        )
    }

    @Test
    fun `acknowledged obstruction stays quiet for the rest of the session`() {
        val controller = VisibilityAlertController(reminderIntervalMs = 30_000)
        controller.update(0, VisibilityIssue.EYE_REGION_OBSTRUCTED)
        assertEquals(
            listOf(VisibilityAlertEffect.Notify(VisibilityIssue.EYE_REGION_OBSTRUCTED)),
            controller.update(3_000, VisibilityIssue.EYE_REGION_OBSTRUCTED),
        )

        controller.acknowledge(VisibilityIssue.EYE_REGION_OBSTRUCTED)

        assertTrue(controller.update(40_000, VisibilityIssue.EYE_REGION_OBSTRUCTED).isEmpty())
        assertTrue(controller.update(80_000, VisibilityIssue.EYE_REGION_OBSTRUCTED).isEmpty())
    }

    @Test
    fun `ordinary eyeglasses do not suppress a real obstruction`() {
        val controller = VisibilityAlertController()
        controller.beginSession(DriverAccessoryMode.EYEGLASSES)
        controller.update(0, VisibilityIssue.EYE_REGION_OBSTRUCTED)

        assertEquals(
            listOf(VisibilityAlertEffect.Notify(VisibilityIssue.EYE_REGION_OBSTRUCTED)),
            controller.update(3_000, VisibilityIssue.EYE_REGION_OBSTRUCTED),
        )
    }

    @Test
    fun `disconnect interrupts an episode without forgetting accepted accessories`() {
        val controller = VisibilityAlertController()
        controller.beginSession(DriverAccessoryMode.MASK)
        controller.update(0, VisibilityIssue.FACE_UNAVAILABLE)
        controller.update(3_000, VisibilityIssue.FACE_UNAVAILABLE)
        controller.interrupt()

        assertTrue(controller.update(40_000, VisibilityIssue.LOWER_FACE_OBSTRUCTED).isEmpty())
        assertTrue(controller.update(41_000, VisibilityIssue.FACE_UNAVAILABLE).isEmpty())
        assertTrue(controller.update(43_999, VisibilityIssue.FACE_UNAVAILABLE).isEmpty())
        assertEquals(
            listOf(VisibilityAlertEffect.Notify(VisibilityIssue.FACE_UNAVAILABLE)),
            controller.update(44_000, VisibilityIssue.FACE_UNAVAILABLE),
        )
    }
}
