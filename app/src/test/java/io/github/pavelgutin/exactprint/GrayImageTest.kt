package io.github.pavelgutin.exactprint

import kotlin.math.pow
import kotlin.math.sin
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class GrayImageTest {
    private fun picture(width: Int, height: Int, value: (Double, Double) -> Double) = IntArray(width * height) { i ->
        val gray = value((i % width).toDouble(), (i / width).toDouble()).coerceIn(0.0, 255.0).toInt()
        gray shl 16 or (gray shl 8) or gray
    }
    private fun scene(x: Double, y: Double) = 128 + 50 * sin(x / 9) + 40 * sin(y / 7 + x / 23) + 30 * sin(x * y / 900)

    @Test fun `finds a photo cropped to fill the page, even when brightened`() {
        val photo = GrayImage.fill(picture(400, 300, ::scene), 400, 300, 100, 150)
        val page = GrayImage.fill(picture(200, 300) { x, y -> 255 * (scene(x + 100, y) / 255).pow(0.8) }, 200, 300, 100, 150)
        assertTrue("${photo.similarity(page)}", photo.similarity(page) > 0.98)
    }

    @Test fun `tells apart frames of the same scene`() {
        val first = GrayImage.fill(picture(400, 300, ::scene), 400, 300, 200, 300)
        val second = GrayImage.fill(picture(400, 300) { x, y -> scene(x + 4, y + 3) }, 400, 300, 200, 300)
        assertTrue("${first.similarity(second)}", first.similarity(second) < 0.95)
    }

    @Test fun `blank pages match nothing`() {
        val blank = GrayImage.fill(picture(40, 40) { _, _ -> 255.0 }, 40, 40, 10, 10)
        assertEquals(0.0, blank.similarity(blank), 0.0)
    }

    @Test fun `quarter turns`() {
        // Bright on the left; after a turn to the right, bright on top.
        val left = GrayImage.fill(picture(40, 20) { x, _ -> if (x < 20) 255.0 else 0.0 }, 40, 20, 4, 2)
        val top = GrayImage.fill(picture(20, 40) { _, y -> if (y < 20) 255.0 else 0.0 }, 20, 40, 2, 4)
        assertEquals(1.0, left.turned().similarity(top), 1e-6)
        assertEquals(1.0, left.turned().turned().turned().turned().similarity(left), 1e-6)
    }
}
