package ru.voboost.clustermedia.navi

/**
 * Black and white shape of an icon, independent of its size, padding and color:
 * opaque pixels are cropped to a centered square and sampled into a [SIZE] x [SIZE] grid.
 */
class IconFingerprint private constructor(
    private val bits: BooleanArray,
) {
    /** Number of differing cells, 0..[SIZE] * [SIZE]. */
    fun distance(other: IconFingerprint): Int = bits.indices.count { bits[it] != other.bits[it] }

    companion object {
        const val SIZE = 24
        private const val OPAQUE = 128

        /** Fingerprint of ARGB pixels: shape is the opaque part (icons drawn on transparent background). */
        fun ofAlpha(
            pixels: IntArray,
            width: Int,
            height: Int,
        ): IconFingerprint? = of(IntArray(pixels.size) { pixels[it] ushr 24 }, width, height)

        /** Fingerprint of ARGB pixels: shape is the bright part (white arrow on a colored screen balloon). */
        fun ofBrightness(
            pixels: IntArray,
            width: Int,
            height: Int,
        ): IconFingerprint? =
            of(
                IntArray(pixels.size) {
                    val p = pixels[it]
                    // Min channel: white is bright in all of them, saturated balloon colors are not
                    minOf((p shr 16) and 0xFF, (p shr 8) and 0xFF, p and 0xFF)
                },
                width,
                height,
            )

        /** Fingerprint of a coverage map ([alpha] holds 0..255 per pixel); null if it is empty. */
        fun of(
            alpha: IntArray,
            width: Int,
            height: Int,
        ): IconFingerprint? {
            var left = width
            var top = height
            var right = -1
            var bottom = -1
            for (y in 0 until height) {
                for (x in 0 until width) {
                    if (alpha[y * width + x] < OPAQUE) continue
                    if (x < left) left = x
                    if (x > right) right = x
                    if (y < top) top = y
                    if (y > bottom) bottom = y
                }
            }
            if (right < 0) return null
            // Square around the shape keeps its aspect: "left" and "hard left" stay different
            val side = maxOf(right - left + 1, bottom - top + 1)
            val originX = left - (side - (right - left + 1)) / 2
            val originY = top - (side - (bottom - top + 1)) / 2
            val bits = BooleanArray(SIZE * SIZE)
            for (cy in 0 until SIZE) {
                for (cx in 0 until SIZE) {
                    val x = originX + ((cx + 0.5f) * side / SIZE).toInt()
                    val y = originY + ((cy + 0.5f) * side / SIZE).toInt()
                    bits[cy * SIZE + cx] = x in 0 until width && y in 0 until height && alpha[y * width + x] >= OPAQUE
                }
            }
            return IconFingerprint(bits)
        }
    }
}
