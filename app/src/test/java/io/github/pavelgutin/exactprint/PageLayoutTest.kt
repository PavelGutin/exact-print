package io.github.pavelgutin.exactprint

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class PageLayoutTest {
    private val letter = Sheet(612.0, 792.0, 12.24)
    private fun inches(value: Double, side: Side) = PhotoSize(value, LengthUnit.INCHES, side)

    @Test fun `width sets height from the photo shape`() {
        val layout = PageLayout.place(4.0 / 3, inches(3.0, Side.WIDTH), letter, false)
        assertEquals(216.0, layout.width, 1e-9)
        assertEquals(162.0, layout.height, 1e-9)
        assertFalse(layout.landscape)
    }

    @Test fun `height sets width from the photo shape`() {
        val layout = PageLayout.place(3.0 / 4, inches(4.0, Side.HEIGHT), letter, false)
        assertEquals(216.0, layout.width, 1e-9)
        assertEquals(288.0, layout.height, 1e-9)
    }

    @Test fun `units agree`() {
        val expected = 144.0
        assertEquals(expected, PhotoSize(2.0, LengthUnit.INCHES, Side.WIDTH).points, 1e-9)
        assertEquals(expected, PhotoSize(5.08, LengthUnit.CENTIMETERS, Side.WIDTH).points, 1e-9)
        assertEquals(expected, PhotoSize(50.8, LengthUnit.MILLIMETERS, Side.WIDTH).points, 1e-9)
    }

    @Test fun `turns the page when only that fits`() {
        assertTrue(PageLayout.place(4.0 / 3, inches(10.0, Side.WIDTH), letter, false).landscape)
    }

    @Test fun `refuses sizes that do not fit and names one that does`() {
        val problem = assertThrows(PrintProblem::class.java) {
            PageLayout.place(1.0, inches(9.0, Side.WIDTH), letter, false)
        }
        assertTrue(problem.message, "8.16 in wide" in problem.message!!)
        PageLayout.place(1.0, inches(8.16, Side.WIDTH), letter, false)
    }

    @Test fun `fit stays inside the margins and keeps the shape`() {
        for (aspect in listOf(0.3, 0.75, 1.0, 4.0 / 3, 3.0)) {
            val layout = PageLayout.place(aspect, null, letter, false)
            assertEquals(aspect, layout.width / layout.height, 1e-9)
            assertTrue(layout.width <= letter.printableWidth(layout.landscape) + 1e-6)
            assertTrue(layout.height <= letter.printableHeight(layout.landscape) + 1e-6)
        }
    }

    @Test fun `saved sizes survive a round trip`() {
        val size = PhotoSize(7.5, LengthUnit.CENTIMETERS, Side.HEIGHT)
        assertEquals(size, PhotoSize.decode(size.encode()))
        assertEquals("7.5 cm tall", PhotoSize.describe(size))
        for (bad in listOf(null, "", "fit", "0|INCHES|WIDTH", "NaN|INCHES|WIDTH", "3|FEET|WIDTH")) {
            assertEquals(null, PhotoSize.decode(bad))
        }
    }
}
