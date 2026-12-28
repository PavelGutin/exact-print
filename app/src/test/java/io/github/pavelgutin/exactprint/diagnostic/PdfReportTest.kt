package io.github.pavelgutin.exactprint.diagnostic

import java.io.ByteArrayOutputStream
import java.util.zip.DeflaterOutputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PdfReportTest {
    @Test fun `reports image size and placement`() {
        val drawing = "q 100 0 0 75 10 20 cm /X5 Do Q"
        val packed = ByteArrayOutputStream().also { o ->
            DeflaterOutputStream(o).use { it.write(drawing.toByteArray()) }
        }.toByteArray()
        // Image bytes contain "stream" to check that image data is skipped.
        val pixels = "xx stream\nxx".toByteArray()
        val pdf = ByteArrayOutputStream().apply {
            write("5 0 obj\n<</Subtype /Image\n/Width 4000\n/Height 3000\n/Length ${pixels.size}>> stream\n".toByteArray())
            write(pixels)
            write("\nendstream\nendobj\n6 0 obj\n<</Filter /FlateDecode\n/Length ${packed.size}>> stream\n".toByteArray())
            write(packed)
            write("\nendstream\nendobj\n7 0 obj\n<</MediaBox [0 0 612 792]>>\nendobj".toByteArray())
        }.toByteArray()

        val report = PdfReport.describe(pdf)
        assertTrue(report, "Images found: 1" in report)
        assertTrue(report, "/Width 4000 /Height 3000" in report)
        assertTrue(report, "/MediaBox [0 0 612 792]" in report)
        assertTrue(report, drawing in report)
        assertEquals(1, Regex("Drawing commands").findAll(report).count())
    }

    @Test fun `measures white borders`() {
        // 4 x 3 image: white except a black pixel at column 1, row 2.
        val rgb = ByteArray(4 * 3 * 3) { 255.toByte() }
        for (i in 0..2) rgb[(2 * 4 + 1) * 3 + i] = 0
        val packed = ByteArrayOutputStream().also { o -> DeflaterOutputStream(o).use { it.write(rgb) } }.toByteArray()
        val pdf = ("4 0 obj\n<</BitsPerComponent 8/ColorSpace/DeviceRGB/Filter/FlateDecode/Height 3" +
            "/Length ${packed.size}/Subtype/Image/Width 4>> stream\n").toByteArray() +
            packed + "\nendstream\nendobj".toByteArray()
        val report = PdfReport.describe(pdf)
        assertTrue(report, "left 1, top 2, right 2, bottom 0" in report)
    }
}
