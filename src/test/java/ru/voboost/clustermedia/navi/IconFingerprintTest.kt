package ru.voboost.clustermedia.navi

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class IconFingerprintTest {
    // "L"-shaped arrow: vertical bar and a horizontal bar to the right (or left) at the top
    private fun arrow(
        size: Int,
        pad: Int,
        right: Boolean,
    ): IntArray {
        val alpha = IntArray(size * size)
        val side = size - 2 * pad
        for (y in pad until size - pad) {
            for (x in pad until size - pad) {
                // Cell of a 6x6 grid over the shape area
                val lx = (x - pad) * 6 / side
                val ly = (y - pad) * 6 / side
                val stem = if (right) lx in 1..2 else lx in 3..4
                val bar = ly in 1..2
                if (stem || bar) alpha[y * size + x] = 255
            }
        }
        return alpha
    }

    @Test
    fun sameShapeAtDifferentSizeAndPaddingMatches() {
        val small = IconFingerprint.of(arrow(48, 4, right = true), 48, 48)!!
        val large = IconFingerprint.of(arrow(120, 30, right = true), 120, 120)!!
        assertTrue(small.distance(large) < 20)
    }

    @Test
    fun mirroredShapeDiffers() {
        val right = IconFingerprint.of(arrow(96, 8, right = true), 96, 96)!!
        val left = IconFingerprint.of(arrow(96, 8, right = false), 96, 96)!!
        assertTrue(right.distance(left) > 100)
    }

    @Test
    fun emptyImageHasNoFingerprint() {
        assertNull(IconFingerprint.of(IntArray(16), 4, 4))
    }

    @Test
    fun identicalImagesHaveZeroDistance() {
        val a = IconFingerprint.of(arrow(64, 0, right = true), 64, 64)!!
        assertEquals(0, a.distance(IconFingerprint.of(arrow(64, 0, right = true), 64, 64)!!))
    }

    @Test
    fun whiteArrowOnBlueMatchesTransparentIcon() {
        val coverage = arrow(72, 6, right = true)
        val icon = IntArray(coverage.size) { if (coverage[it] > 0) 0xFFFFFFFF.toInt() else 0 }
        val screen = IntArray(coverage.size) { if (coverage[it] > 0) 0xFFFFFFFF.toInt() else 0xFF1669FA.toInt() }
        val fromIcon = IconFingerprint.ofAlpha(icon, 72, 72)!!
        val fromScreen = IconFingerprint.ofBrightness(screen, 72, 72)!!
        assertEquals(0, fromIcon.distance(fromScreen))
    }
}
