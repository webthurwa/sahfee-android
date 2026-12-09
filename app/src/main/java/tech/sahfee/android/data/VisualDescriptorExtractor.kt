package tech.sahfee.android.data

import android.graphics.Bitmap
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Extracts a compact VisualDescriptor (24-bin HSV histogram, 4x4 spatial luminance grid,
 * 8-bin gradient orientation histogram) matching Sahfee Web (`src/lib/vision/anchorMatcher.ts`).
 */
object VisualDescriptorExtractor {
    private const val SIZE = 64

    fun extractFromBitmap(source: Bitmap): VisualDescriptor {
        val scaled = if (source.width == SIZE && source.height == SIZE) {
            source
        } else {
            Bitmap.createScaledBitmap(source, SIZE, SIZE, true)
        }

        val pixels = IntArray(SIZE * SIZE)
        scaled.getPixels(pixels, 0, SIZE, 0, 0, SIZE, SIZE)
        if (scaled !== source) scaled.recycle()

        val colorHist = DoubleArray(24)
        val gridSums = DoubleArray(16)
        val gridCounts = IntArray(16)
        val edgeHist = DoubleArray(8)
        val luma = DoubleArray(SIZE * SIZE)

        for (y in 0 until SIZE) {
            val gy = min(3, (y * 4) / SIZE)
            for (x in 0 until SIZE) {
                val gx = min(3, (x * 4) / SIZE)
                val px = pixels[y * SIZE + x]
                val r = ((px shr 16) and 0xff) / 255.0
                val g = ((px shr 8) and 0xff) / 255.0
                val b = (px and 0xff) / 255.0

                val yLum = 0.299 * r + 0.587 * g + 0.114 * b
                luma[y * SIZE + x] = yLum

                val cell = gy * 4 + gx
                gridSums[cell] += yLum
                gridCounts[cell] += 1

                val maxC = max(r, max(g, b))
                val minC = min(r, min(g, b))
                val delta = maxC - minC
                val sat = if (maxC == 0.0) 0.0 else delta / maxC

                if (sat < 0.16 || maxC < 0.12) {
                    val grayBin = min(7, floor(yLum * 8.0).toInt())
                    colorHist[16 + grayBin] += 1.0
                } else {
                    var hue = 0.0
                    if (delta > 0.0) {
                        hue = when (maxC) {
                            r -> ((g - b) / delta) % 6.0
                            g -> (b - r) / delta + 2.0
                            else -> (r - g) / delta + 4.0
                        } * 60.0
                        if (hue < 0.0) hue += 360.0
                    }
                    val hueBin = min(15, floor((hue / 360.0) * 16.0).toInt())
                    colorHist[hueBin] += 1.0
                }
            }
        }

        var edgeTotal = 0.0
        for (y in 1 until SIZE - 1) {
            for (x in 1 until SIZE - 1) {
                val gx = luma[y * SIZE + (x + 1)] - luma[y * SIZE + (x - 1)]
                val gy = luma[(y + 1) * SIZE + x] - luma[(y - 1) * SIZE + x]
                val mag = hypot(gx, gy)
                if (mag > 0.04) {
                    var angle = atan2(gy, gx)
                    if (angle < 0.0) angle += PI
                    val bin = min(7, floor((angle / PI) * 8.0).toInt())
                    edgeHist[bin] += mag
                    edgeTotal += mag
                }
            }
        }

        val totalPixels = (SIZE * SIZE).toDouble()
        val safeEdge = max(1e-6, edgeTotal)

        return VisualDescriptor(
            colorHistogram = colorHist.map { ((it / totalPixels) * 10000.0).roundToInt() / 10000.0 },
            spatialGrid = List(16) { i ->
                ((gridSums[i] / max(1, gridCounts[i])) * 10000.0).roundToInt() / 10000.0
            },
            edgeHistogram = edgeHist.map { ((it / safeEdge) * 10000.0).roundToInt() / 10000.0 },
            width = source.width,
            height = source.height,
        )
    }
}
