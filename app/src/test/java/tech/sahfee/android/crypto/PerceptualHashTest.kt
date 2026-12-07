package tech.sahfee.android.crypto

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PerceptualHashTest {
    private fun gradientMatrix(offset: Double = 0.0): Array<DoubleArray> {
        return Array(32) { y ->
            DoubleArray(32) { x ->
                val base = (x * 5.0 + y * 3.0 + ((x * y) % 17) * 4.0) + offset
                base.coerceIn(0.0, 255.0)
            }
        }
    }

    @Test
    fun producesDeterministic64BitHash() {
        val resultA = PerceptualHash.computeFromMatrix(gradientMatrix())
        val resultB = PerceptualHash.computeFromMatrix(gradientMatrix())

        assertEquals(16, resultA.hex.length)
        assertEquals(64, resultA.binary.length)
        assertTrue(resultA.hex.all { it in '0'..'9' || it in 'a'..'f' })
        assertEquals(resultA.hex, resultB.hex)
        assertEquals(0, PerceptualHash.hammingDistance(resultA.hex, resultB.hex))
    }

    @Test
    fun remainsStableUnderBrightnessShift() {
        val original = PerceptualHash.computeFromMatrix(gradientMatrix(offset = 0.0))
        val brighter = PerceptualHash.computeFromMatrix(gradientMatrix(offset = 18.0))

        val distance = PerceptualHash.hammingDistance(original.hex, brighter.hex)
        assertTrue("Expected low Hamming distance under brightness shift, got $distance", distance <= 4)
    }

    @Test
    fun distinguishesUnrelatedPatterns() {
        val grad = PerceptualHash.computeFromMatrix(gradientMatrix())
        val checker = PerceptualHash.computeFromMatrix(
            Array(32) { y ->
                DoubleArray(32) { x ->
                    if (((x / 4) + (y / 4)) % 2 == 0) 240.0 else 15.0
                }
            }
        )

        val distance = PerceptualHash.hammingDistance(grad.hex, checker.hex)
        assertTrue("Expected distinct Hamming distance for unrelated image, got $distance", distance > 14)
    }

    @Test
    fun hexToBinaryHandlesPrefixAndPadding() {
        assertEquals(
            "1010110010000100" + "0".repeat(48),
            PerceptualHash.hexToBinary("phash_AC84")
        )
    }
}
