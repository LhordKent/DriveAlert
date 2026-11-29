package com.lhordkent.drivealert.monitoring

internal const val REGIONAL_SEVERE_DARKNESS = 10.0
internal const val REGIONAL_POOR_LIGHT_MS = 5_000L

data class LightingPixels(val luminance: Double, val contrast: Double) {
    internal val veryDark get() = luminance < REGIONAL_SEVERE_DARKNESS
    internal val dark get() = veryDark || luminance < 30.0 && contrast < 20.0
}

data class RegionalLightingSamples(
    val leftEye: LightingPixels?,
    val rightEye: LightingPixels?,
    val mouth: LightingPixels?,
) {
    internal val allDark get() = leftEye?.dark == true && rightEye?.dark == true && mouth?.dark == true
}

data class LightingChannelAvailability(val eyes: Boolean = true, val mouth: Boolean = true)

internal data class RegionalLightingAssessment(
    val availability: LightingChannelAvailability,
    val allRegionsDark: Boolean = false,
)

/** Source timestamps bound the grace period even when the processor repeats a cached reading. */
internal class RegionalLightingTracker {
    private val leftEye = Region()
    private val rightEye = Region()
    private val mouth = Region()

    fun update(
        nowMs: Long,
        sample: FaceLightingSample?,
        eyesValid: () -> Boolean,
        mouthValid: () -> Boolean,
        monitoring: Boolean = false,
    ): RegionalLightingAssessment {
        val regions = sample?.regions
        if (sample == null || regions == null || nowMs - sample.timestampMs !in 0L..FaceLightingAssessment.FRESHNESS_MS) {
            reset()
            return RegionalLightingAssessment(LightingChannelAvailability(eyes = false, mouth = false))
        }
        val eyeMeasurementValid by lazy(LazyThreadSafetyMode.NONE, eyesValid)
        val leftUsable = leftEye.update(nowMs, sample.timestampMs, regions.leftEye, monitoring) { eyeMeasurementValid }
        val rightUsable = rightEye.update(nowMs, sample.timestampMs, regions.rightEye, monitoring) { eyeMeasurementValid }
        val mouthUsable = mouth.update(nowMs, sample.timestampMs, regions.mouth, monitoring, mouthValid)
        return RegionalLightingAssessment(
            availability = LightingChannelAvailability(eyes = leftUsable && rightUsable, mouth = mouthUsable),
            allRegionsDark = regions.allDark && (monitoring || !leftUsable && !rightUsable && !mouthUsable),
        )
    }

    fun reset() {
        leftEye.reset()
        rightEye.reset()
        mouth.reset()
    }

    private class Region {
        private var lastSampleMs: Long? = null
        private var previouslyUsable = false
        private var darkSinceMs: Long? = null

        fun update(
            nowMs: Long,
            sampleMs: Long,
            pixels: LightingPixels?,
            monitoring: Boolean,
            measurementValid: () -> Boolean,
        ): Boolean {
            val previousMs = lastSampleMs
            if (previousMs != null && sampleMs < previousMs) return false
            if (previousMs == null || sampleMs > previousMs) {
                if (previousMs != null && sampleMs - previousMs > FaceLightingAssessment.FRESHNESS_MS) reset()
                lastSampleMs = sampleMs
                when {
                    pixels == null || (pixels.veryDark && !monitoring) -> {
                        previouslyUsable = false
                        darkSinceMs = null
                    }
                    !pixels.dark -> {
                        previouslyUsable = true
                        darkSinceMs = null
                    }
                    darkSinceMs == null -> darkSinceMs = sampleMs
                }
            }
            if (!previouslyUsable) return false
            val since = darkSinceMs ?: return true
            val expired = if (monitoring) sampleMs - since >= REGIONAL_POOR_LIGHT_MS else nowMs - since >= BORDERLINE_GRACE_MS
            if (expired) {
                previouslyUsable = false
                return false
            }
            val valid = measurementValid()
            if (!valid && !monitoring) previouslyUsable = false
            return valid
        }

        fun reset() {
            lastSampleMs = null
            previouslyUsable = false
            darkSinceMs = null
        }
    }

    private companion object {
        const val BORDERLINE_GRACE_MS = 400L
    }
}
