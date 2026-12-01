package com.lhordkent.drivealert.monitoring

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RegionalLightingTrackerTest {
    private val good = LightingPixels(65.0, 30.0)
    private val borderline = LightingPixels(25.0, 10.0)
    private val severe = LightingPixels(9.9, 40.0)
    private val tracker = RegionalLightingTracker()

    @Test fun `borderline grace expires on source time even when frames repeat cached samples`() {
        assertTrue(update(0, sample(0)).eyes)
        val shade = sample(200, left = borderline)
        assertTrue(update(200, shade).eyes)
        assertTrue(update(599, shade).eyes)
        assertEquals(LightingChannelAvailability(eyes = false), update(600, shade))
        assertFalse(update(800, sample(800, left = borderline)).eyes)
        assertTrue(update(1_000, sample(1_000)).eyes)
    }

    @Test fun `severe darkness unknown regions and stale samples have no grace`() {
        assertTrue(update(0, sample(0)).eyes)
        assertEquals(LightingChannelAvailability(eyes = false), update(200, sample(200, right = severe)))
        assertEquals(LightingChannelAvailability(mouth = false), update(400, sample(400, mouth = null)))
        assertEquals(LightingChannelAvailability(false, false), update(1_401, sample(400)))
        assertFalse(update(1_500, sample(1_500, left = borderline)).eyes)
    }

    @Test fun `invalid facial measurement ends grace and target reset discards usable history`() {
        update(0, sample(0))
        val shade = sample(200, left = borderline, mouth = borderline)
        assertEquals(LightingChannelAvailability(eyes = false), update(200, shade, eyesValid = false))
        assertFalse(update(250, shade).eyes)
        tracker.reset()
        assertEquals(LightingChannelAvailability(false, false), update(300, sample(300, left = borderline, mouth = borderline)))
    }

    @Test fun `three borderline regions respect grace before starting whole face darkness`() {
        val wholeFace = FaceLightingTracker(regionalLighting = true)
        val usable = sample(0)
        wholeFace.update(0, usable, assess(0, usable).allRegionsDark)
        for (time in 200L..400L step 200) {
            val shade = sample(time, borderline, borderline, borderline)
            assertEquals(null, wholeFace.update(time, shade, assess(time, shade).allRegionsDark).poorSinceMs)
        }
        val shade = sample(600, borderline, borderline, borderline)
        assertEquals(600L, wholeFace.update(600, shade, assess(600, shade).allRegionsDark).poorSinceMs)
    }

    @Test fun `classic uses whole face contrast while regional pauses for severe whole face or three dark regions`() {
        val classic = FaceLightingTracker()
        val regional = FaceLightingTracker(regionalLighting = true)
        val singleShadow = sample(0, left = severe).copy(luminance = 25.0, contrast = 5.0)
        assertEquals(0L, classic.update(0, singleShadow).poorSinceMs)
        assertEquals(null, regional.update(0, singleShadow, assess(0, singleShadow).allRegionsDark).poorSinceMs)
        val severeFace = sample(200).copy(luminance = 9.9)
        assertEquals(200L, regional.update(200, severeFace).poorSinceMs)
        assertFalse(regional.update(200, severeFace).allowsAssessment(200))
        val allDark = sample(400, severe, borderline, borderline)
        assertEquals(null, classic.update(400, allDark).poorSinceMs)
        tracker.reset()
        assertEquals(200L, regional.update(400, allDark, assess(400, allDark).allRegionsDark).poorSinceMs)
    }

    @Test fun `regional darkness qualifies speech at five seconds and face loss wins`() {
        val lightingTracker = FaceLightingTracker(regionalLighting = true)
        val alerts = VisibilityAlertController(lightingDelayMs = 0L)
        for (time in 0L..2_000L step 200) {
            val sample = sample(time)
            lightingTracker.update(time, sample, assess(time, sample, monitoring = true).allRegionsDark, monitoring = true)
        }
        for (time in 2_200L..7_000L step 200) {
            val sample = sample(time, severe, severe, severe)
            val regional = assess(time, sample, monitoring = true)
            val lighting = lightingTracker.update(time, sample, regional.allRegionsDark, monitoring = true)
            assertTrue(lighting.allowsAssessment(time))
            assertEquals(LightingChannelAvailability(), regional.availability)
            assertTrue(alerts.update(time, lightingVisibilityIssue(true, lighting), lighting).isEmpty())
        }
        val sample = sample(7_200, severe, severe, severe)
        val regional = assess(7_200, sample, monitoring = true)
        val lighting = lightingTracker.update(7_200, sample, regional.allRegionsDark, monitoring = true)
        assertFalse(lighting.allowsAssessment(7_200))
        assertEquals(LightingChannelAvailability(false, false), regional.availability)
        assertEquals(
            listOf(VisibilityAlertEffect.Notify(VisibilityIssue.INSUFFICIENT_LIGHTING)),
            alerts.update(7_200, lightingVisibilityIssue(true, lighting), lighting),
        )
        assertEquals(VisibilityIssue.FACE_UNAVAILABLE, lightingVisibilityIssue(false, lighting))
        assertFalse(lightingTracker.update(7_400, null).hasConfirmedPoorLighting(7_400))
    }

    @Test fun `relaxed regional thresholds still require contrast below thirty luminance`() {
        assertFalse(LightingPixels(10.0, 20.0).dark)
        assertFalse(LightingPixels(30.0, 0.0).dark)
        assertTrue(LightingPixels(29.9, 19.9).dark)
        val dim = sample(0).copy(luminance = 14.9, contrast = 10.0)
        assertEquals(0L, FaceLightingTracker().update(0, dim).poorSinceMs)
        assertEquals(null, FaceLightingTracker(regionalLighting = true).update(0, dim).poorSinceMs)
    }

    @Test fun `a single dark mouth waits for new source evidence and a good sample restarts the timer`() {
        assess(0, sample(0), monitoring = true)
        for (time in 200L..5_000L step 200) {
            val shade = sample(time, mouth = borderline)
            assertTrue(assess(time, shade, monitoring = true).availability.mouth)
        }
        val cached = sample(5_000, mouth = borderline)
        assertTrue(assess(5_200, cached, monitoring = true).availability.mouth)
        assess(5_200, sample(5_200), monitoring = true)
        for (time in 5_400L..10_200L step 200) {
            assertTrue(assess(time, sample(time, mouth = severe), monitoring = true).availability.mouth)
        }
        assertEquals(LightingChannelAvailability(mouth = false),
            assess(10_400, sample(10_400, mouth = severe), monitoring = true).availability)
    }

    @Test fun `severe whole face lighting waits but loss of fresh evidence pauses immediately`() {
        val lightingTracker = FaceLightingTracker(regionalLighting = true)
        for (time in 0L..2_000L step 200) lightingTracker.update(time, sample(time), monitoring = true)
        val shade = sample(2_200).copy(luminance = 7.0)
        assertTrue(lightingTracker.update(2_200, shade, monitoring = true).allowsAssessment(2_200))
        assertFalse(lightingTracker.update(3_201, shade, monitoring = true).allowsAssessment(3_201))
        val freshShade = sample(3_400).copy(luminance = 7.0)
        val afterGap = lightingTracker.update(3_400, freshShade, monitoring = true)
        assertEquals(3_400L, afterGap.poorSinceMs)
        assertFalse(afterGap.hasConfirmedPoorLighting(3_400))
    }

    private fun sample(
        time: Long,
        left: LightingPixels? = good,
        right: LightingPixels? = good,
        mouth: LightingPixels? = good,
    ) = FaceLightingSample(time, 70.0, 35.0, RegionalLightingSamples(left, right, mouth))

    private fun update(now: Long, sample: FaceLightingSample, eyesValid: Boolean = true) =
        assess(now, sample, eyesValid).availability

    private fun assess(now: Long, sample: FaceLightingSample, eyesValid: Boolean = true, monitoring: Boolean = false) =
        tracker.update(now, sample, eyesValid = { eyesValid }, mouthValid = { true }, monitoring = monitoring)
}
