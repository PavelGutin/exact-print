package io.github.pavelgutin.exactprint

import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/** A small grayscale picture used to compare photos. */
class GrayImage(val width: Int, val height: Int, private val values: FloatArray) {

    /** 1 means identical apart from overall brightness and contrast; 0 means unrelated. */
    fun similarity(other: GrayImage): Double {
        require(width == other.width && height == other.height)
        val meanA = values.average()
        val meanB = other.values.average()
        var ab = 0.0
        var aa = 0.0
        var bb = 0.0
        for (i in values.indices) {
            val a = values[i] - meanA
            val b = other.values[i] - meanB
            ab += a * b
            aa += a * a
            bb += b * b
        }
        // A blank picture matches nothing.
        return if (aa < values.size || bb < values.size) 0.0 else ab / sqrt(aa * bb)
    }

    /** This picture turned a quarter to the right. */
    fun turned() = GrayImage(height, width, FloatArray(values.size) { i ->
        val x = i % height
        val y = i / height
        values[(height - 1 - x) * width + y]
    })

    companion object {
        /**
         * Shrinks ARGB [pixels] to [width] x [height] by averaging, after cropping the middle to
         * the same shape. This is how Android crops a photo to fill a page.
         */
        fun fill(pixels: IntArray, sourceWidth: Int, sourceHeight: Int, width: Int, height: Int): GrayImage {
            val scale = min(sourceWidth.toDouble() / width, sourceHeight.toDouble() / height)
            val left = (sourceWidth - width * scale) / 2
            val top = (sourceHeight - height * scale) / 2
            val out = FloatArray(width * height)
            for (y in 0 until height) {
                val y1 = (top + y * scale).toInt().coerceIn(0, sourceHeight - 1)
                val y2 = max(y1 + 1, min(sourceHeight, (top + (y + 1) * scale).toInt()))
                for (x in 0 until width) {
                    val x1 = (left + x * scale).toInt().coerceIn(0, sourceWidth - 1)
                    val x2 = max(x1 + 1, min(sourceWidth, (left + (x + 1) * scale).toInt()))
                    var sum = 0L
                    for (sy in y1 until y2) for (sx in x1 until x2) {
                        val p = pixels[sy * sourceWidth + sx]
                        sum += 299L * (p shr 16 and 255) + 587L * (p shr 8 and 255) + 114L * (p and 255)
                    }
                    out[y * width + x] = (sum / 1000.0 / ((y2 - y1) * (x2 - x1))).toFloat()
                }
            }
            return GrayImage(width, height, out)
        }
    }
}
