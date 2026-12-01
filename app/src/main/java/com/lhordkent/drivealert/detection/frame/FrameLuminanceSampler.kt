package com.lhordkent.drivealert.detection.frame

import android.graphics.Bitmap
import com.lhordkent.drivealert.detection.measurement.FacialMeasurementCalculator
import com.lhordkent.drivealert.detection.model.NormalizedLandmark
import com.lhordkent.drivealert.monitoring.FaceLightingSample
import com.lhordkent.drivealert.monitoring.LightingPixels
import com.lhordkent.drivealert.monitoring.RegionalLightingSamples
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.hypot

object FrameLuminanceSampler {
    private const val CENTER_FRACTION = 0.60
    private const val TRIM_FRACTION = 0.10
    private const val TARGET_SAMPLE_COUNT = 2_500

    fun sample(bitmap: Bitmap): Double {
        val cropWidth = (bitmap.width * CENTER_FRACTION).toInt().coerceAtLeast(1)
        val cropHeight = (bitmap.height * CENTER_FRACTION).toInt().coerceAtLeast(1)
        val left = (bitmap.width - cropWidth) / 2
        val top = (bitmap.height - cropHeight) / 2
        return statistics(cropWidth, cropHeight) { x, y -> bitmap.getPixel(left + x, top + y) }.luminance
    }

    fun sampleFace(
        bitmap: Bitmap,
        landmarks: List<NormalizedLandmark>,
        timestampMs: Long,
        regionalLighting: Boolean = false,
    ): FaceLightingSample? {
        val region = faceRegion(landmarks, bitmap.width, bitmap.height) ?: return null
        val stats = statistics(region.width, region.height) { x, y -> bitmap.getPixel(region.left + x, region.top + y) }
        val regions = if (regionalLighting) {
            sampleRegions(landmarks, bitmap.width, bitmap.height, bitmap::getPixel)
        } else null
        return FaceLightingSample(timestampMs, stats.luminance, stats.contrast, regions)
    }

    internal fun sampleRegions(
        landmarks: List<NormalizedLandmark>,
        width: Int,
        height: Int,
        pixelAt: (Int, Int) -> Int,
    ): RegionalLightingSamples {
        val calculator = FacialMeasurementCalculator
        fun point(index: Int) = landmarks.getOrNull(index)
            ?.takeIf { it.x in 0.0..1.0 && it.y in 0.0..1.0 }
            ?.let { Point(it.x * width, it.y * height) }

        fun feature(from: Int, to: Int, upper: Int? = null, lower: Int? = null): LightingPixels? {
            val start = point(from) ?: return null
            val end = point(to) ?: return null
            val span = hypot(end.x - start.x, end.y - start.y)
            if (span < 8.0) return null
            val axis = Point((end.x - start.x) / span, (end.y - start.y) / span)
            val normal = Point(-axis.y, axis.x)
            val center = Point((start.x + end.x) / 2, (start.y + end.y) / 2)
            fun acrossAxis(point: Point) = (point.x - center.x) * normal.x + (point.y - center.y) * normal.y
            // Eye bands leave a fixed gap for the eye opening. Mouth bands follow
            // the inside lip centers outward as the distance between the lips changes.
            val upperEdge = if (upper == null) -0.24 * span else {
                minOf(0.0, acrossAxis(point(upper) ?: return null)) - 0.08 * span
            }
            val lowerEdge = if (lower == null) 0.24 * span else {
                maxOf(0.0, acrossAxis(point(lower) ?: return null)) + 0.08 * span
            }
            val columns = ceil(span).toInt().coerceIn(8, 32)
            val rows = ceil(span * 0.20).toInt().coerceIn(2, 8)
            val values = ArrayList<Int>(2 * columns * rows)
            for (band in 0..1) {
                for (row in 0 until rows) {
                    val offset = (row + 0.5) / rows * 0.20 * span
                    val across = if (band == 0) upperEdge - offset else lowerEdge + offset
                    for (column in 0 until columns) {
                        val along = ((column + 0.5) / columns - 0.5) * span
                        val x = floor(center.x + axis.x * along + normal.x * across).toInt()
                        val y = floor(center.y + axis.y * along + normal.y * across).toInt()
                        if (x !in 0 until width || y !in 0 until height) return null
                        values += luminance(pixelAt(x, y))
                    }
                }
            }
            val stats = statistics(values)
            return LightingPixels(stats.luminance, stats.contrast)
        }

        return RegionalLightingSamples(
            leftEye = feature(calculator.LEFT_EYE_INNER, calculator.LEFT_EYE_OUTER),
            rightEye = feature(calculator.RIGHT_EYE_OUTER, calculator.RIGHT_EYE_INNER),
            mouth = feature(calculator.MOUTH_LEFT, calculator.MOUTH_RIGHT, calculator.MOUTH_UPPER_INNER, calculator.MOUTH_LOWER_INNER),
        )
    }

    private data class Point(val x: Double, val y: Double)
    internal data class Region(val left: Int, val top: Int, val width: Int, val height: Int)
    internal data class Statistics(val luminance: Double, val contrast: Double)

    internal fun faceRegion(landmarks: List<NormalizedLandmark>, width: Int, height: Int): Region? {
        if (width <= 0 || height <= 0 || landmarks.size < 3 || landmarks.any { !it.x.isFinite() || !it.y.isFinite() }) return null
        val left = floor(landmarks.minOf { it.x }.coerceIn(0.0, 1.0) * width).toInt()
        val top = floor(landmarks.minOf { it.y }.coerceIn(0.0, 1.0) * height).toInt()
        val right = ceil(landmarks.maxOf { it.x }.coerceIn(0.0, 1.0) * width).toInt()
        val bottom = ceil(landmarks.maxOf { it.y }.coerceIn(0.0, 1.0) * height).toInt()
        return if (right - left < 16 || bottom - top < 16) null else Region(left, top, right - left, bottom - top)
    }

    internal fun sampleArgb(pixels: IntArray, width: Int, height: Int): Double =
        statisticsArgb(pixels, width, height).luminance

    internal fun statisticsArgb(pixels: IntArray, width: Int, height: Int, region: Region = Region(0, 0, width, height)): Statistics {
        require(width > 0 && height > 0 && pixels.size >= width * height)
        require(region.left >= 0 && region.top >= 0 && region.left + region.width <= width && region.top + region.height <= height)
        return statistics(region.width, region.height) { x, y -> pixels[(region.top + y) * width + region.left + x] }
    }

    private inline fun statistics(width: Int, height: Int, pixelAt: (Int, Int) -> Int): Statistics {
        require(width > 0 && height > 0)
        val step = ceil(kotlin.math.sqrt((width * height).toDouble() / TARGET_SAMPLE_COUNT)).toInt().coerceAtLeast(1)
        val values = ArrayList<Int>((width / step + 1) * (height / step + 1))
        var y = 0
        while (y < height) {
            var x = 0
            while (x < width) {
                values += luminance(pixelAt(x, y))
                x += step
            }
            y += step
        }
        return statistics(values)
    }

    private fun luminance(color: Int): Int {
        val red = color shr 16 and 0xff
        val green = color shr 8 and 0xff
        val blue = color and 0xff
        return (77 * red + 150 * green + 29 * blue) shr 8
    }

    private fun statistics(values: MutableList<Int>): Statistics {
        values.sort()
        val trim = (values.size * TRIM_FRACTION).toInt()
        val from = trim.coerceAtMost(values.lastIndex)
        val until = (values.size - trim).coerceAtLeast(from + 1)
        var sum = 0L
        for (index in from until until) sum += values[index]
        val p10 = values[((values.size - 1) * 0.10).toInt()]
        val p90 = values[((values.size - 1) * 0.90).toInt()]
        return Statistics(sum.toDouble() / (until - from), (p90 - p10).toDouble())
    }
}
