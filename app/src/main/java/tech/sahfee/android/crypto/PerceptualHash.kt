package tech.sahfee.android.crypto

import android.graphics.Bitmap
import android.graphics.Color
import kotlin.math.cos
import kotlin.math.PI
import kotlin.math.sqrt

/**
 * 64-bit DCT Perceptual Image Hash (pHash) matching Sahfee Server bit-for-bit.
 *
 * Produces an 8-byte (16-hex character) one-way visual fingerprint that survives
 * EXIF stripping, WhatsApp/Facebook compression, brightness tweaks, and cropped screenshots.
 */
object PerceptualHash {
    private const val SAMPLE_SIZE = 32
    private const val DCT_SIZE = 8

    data class Result(
        val hex: String,
        val binary: String,
    )

    fun computeFromMatrix(matrix: Array<DoubleArray>): Result {
        require(matrix.size == SAMPLE_SIZE && matrix[0].size == SAMPLE_SIZE) {
            "Expected ${SAMPLE_SIZE}x${SAMPLE_SIZE} grayscale matrix"
        }

        val n = SAMPLE_SIZE
        val cosTable = Array(DCT_SIZE) { u ->
            DoubleArray(n) { x ->
                cos(((2.0 * x + 1.0) * u * PI) / (2.0 * n))
            }
        }

        val coefficients = DoubleArray(DCT_SIZE * DCT_SIZE)
        var idx = 0
        for (u in 0 until DCT_SIZE) {
            val alphaU = if (u == 0) 1.0 / sqrt(n.toDouble()) else sqrt(2.0 / n.toDouble())
            for (v in 0 until DCT_SIZE) {
                val alphaV = if (v == 0) 1.0 / sqrt(n.toDouble()) else sqrt(2.0 / n.toDouble())
                var sum = 0.0
                for (x in 0 until n) {
                    val row = matrix[x]
                    val cu = cosTable[u][x]
                    for (y in 0 until n) {
                        sum += row[y] * cu * cosTable[v][y]
                    }
                }
                coefficients[idx++] = sum * alphaU * alphaV
            }
        }

        // Exclude DC component at (0, 0) for luminance invariance
        val acSorted = coefficients.copyOfRange(1, coefficients.size).sortedArray()
        val median = if (acSorted.size % 2 == 0) {
            (acSorted[acSorted.size / 2 - 1] + acSorted[acSorted.size / 2]) / 2.0
        } else {
            acSorted[acSorted.size / 2]
        }

        val binaryBuilder = StringBuilder(64)
        for (c in coefficients) {
            binaryBuilder.append(if (c > median) '1' else '0')
        }
        val binary = binaryBuilder.toString()

        val hexBuilder = StringBuilder(16)
        for (i in 0 until 64 step 4) {
            hexBuilder.append(binary.substring(i, i + 4).toInt(2).toString(16))
        }

        return Result(hex = hexBuilder.toString(), binary = binary)
    }

    fun computeFromBitmap(bitmap: Bitmap): Result {
        val scaled = if (bitmap.width == SAMPLE_SIZE && bitmap.height == SAMPLE_SIZE) {
            bitmap
        } else {
            Bitmap.createScaledBitmap(bitmap, SAMPLE_SIZE, SAMPLE_SIZE, true)
        }

        val pixels = IntArray(SAMPLE_SIZE * SAMPLE_SIZE)
        scaled.getPixels(pixels, 0, SAMPLE_SIZE, 0, 0, SAMPLE_SIZE, SAMPLE_SIZE)
        if (scaled !== bitmap) {
            scaled.recycle()
        }

        val matrix = Array(SAMPLE_SIZE) { y ->
            DoubleArray(SAMPLE_SIZE) { x ->
                val px = pixels[y * SAMPLE_SIZE + x]
                0.299 * Color.red(px) + 0.587 * Color.green(px) + 0.114 * Color.blue(px)
            }
        }

        return computeFromMatrix(matrix)
    }

    fun hexToBinary(hex: String): String {
        val clean = hex.trim().lowercase().removePrefix("phash_").filter { it in '0'..'9' || it in 'a'..'f' }.take(16)
        val sb = StringBuilder(64)
        for (ch in clean) {
            sb.append(ch.digitToInt(16).toString(2).padStart(4, '0'))
        }
        while (sb.length < 64) sb.append('0')
        return sb.toString()
    }

    fun hammingDistance(hashA: String, hashB: String): Int {
        val binA = if (hashA.length == 64 && hashA.all { it == '0' || it == '1' }) hashA else hexToBinary(hashA)
        val binB = if (hashB.length == 64 && hashB.all { it == '0' || it == '1' }) hashB else hexToBinary(hashB)
        var distance = 0
        for (i in 0 until 64) {
            if (binA[i] != binB[i]) distance++
        }
        return distance
    }
}
