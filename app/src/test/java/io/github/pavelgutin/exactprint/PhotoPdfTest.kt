package io.github.pavelgutin.exactprint

import com.tom_roush.pdfbox.cos.COSName
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDResources
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.common.PDStream
import com.tom_roush.pdfbox.pdmodel.graphics.color.PDDeviceRGB
import com.tom_roush.pdfbox.pdmodel.graphics.image.PDImageXObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.DeflaterOutputStream
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class PhotoPdfTest {
    @get:Rule val folder = TemporaryFolder()
    private val letter = Sheet(612.0, 792.0, 12.24)
    private val threeInches = PhotoSize(3.0, LengthUnit.INCHES, Side.WIDTH)
    private val pixels = ByteArrayOutputStream().also { out ->
        DeflaterOutputStream(out).use { it.write(ByteArray(40 * 30 * 3) { i -> i.toByte() }) }
    }.toByteArray()

    /** The drawing commands Android 12 really produced for a cropped landscape photo. */
    private val cropped = "1 0 0 -1 0 612 cm\nq\n12 12 768 588 re\nW* n\nq\n784 0 0 -588 4 600 cm\n/X4 Do\nQ\nQ\n"

    private fun pdf(content: String): File = folder.newFile().also { file ->
        PDDocument().use { document ->
            val image = PDImageXObject(document, pixels.inputStream(), COSName.FLATE_DECODE, 40, 30, 8, PDDeviceRGB.INSTANCE)
            val page = PDPage(PDRectangle(792f, 612f))
            page.resources = PDResources().apply { put(COSName.getPDFName("X4"), image) }
            page.setContents(PDStream(document, content.byteInputStream()))
            document.addPage(page)
            document.save(file)
        }
    }

    private fun matrix(file: File): List<Double> = PDDocument.load(file).use { document ->
        val page = document.getPage(0)
        assertEquals(612f, page.mediaBox.width, 0f)
        assertEquals(792f, page.mediaBox.height, 0f)
        val image = page.resources.getXObject(COSName.getPDFName("Photo")) as PDImageXObject
        assertArrayEquals(pixels, image.cosObject.createRawInputStream().readBytes())
        val content = page.contents.readBytes().toString(Charsets.US_ASCII)
        content.removePrefix("q ").substringBefore(" cm").split(' ').map { it.toDouble() }
    }

    @Test fun `prints the whole photo at the exact size, centered, with untouched image data`() {
        val output = folder.newFile()
        assertTrue(PhotoPdf.resize(pdf(cropped), output, false, threeInches, letter, false))
        assertEquals(listOf(216.0, 0.0, 0.0, 162.0, 198.0, 315.0), matrix(output))
    }

    @Test fun `turns the photo with a landscape page`() {
        val output = folder.newFile()
        assertTrue(PhotoPdf.resize(pdf(cropped), output, true, threeInches, letter, true))
        val (a, b, c, d) = matrix(output)
        assertEquals(listOf(0.0, 216.0, -162.0, 0.0), listOf(a, b, c, d).map { it + 0.0 })
        val (e, f) = matrix(output).drop(4)
        assertEquals(306.0, e + c / 2, 1e-3)
        assertEquals(396.0, f + b / 2, 1e-3)
    }

    @Test fun `keeps rotation applied by the app`() {
        // The 40 x 30 image is drawn turned, so it is seen as 30 wide and 40 tall.
        val output = folder.newFile()
        assertTrue(PhotoPdf.resize(pdf("q 0 400 -300 0 350 50 cm /X4 Do Q"), output, true, threeInches, letter, false))
        val (a, b, c, d) = matrix(output)
        assertEquals(listOf(0.0, 288.0, -216.0, 0.0), listOf(a, b, c, d).map { it + 0.0 })
    }

    @Test fun `leaves ordinary documents alone`() {
        val input = pdf("0 0 100 100 re f q 100 0 0 75 0 0 cm /X4 Do Q")
        assertFalse(PhotoPdf.resize(input, folder.newFile(), false, threeInches, letter, false))
    }

    @Test fun `refuses a photo whose original was flattened away`() {
        assertThrows(FlattenedPhoto::class.java) {
            PhotoPdf.resize(pdf("0 0 100 100 re f"), folder.newFile(), true, threeInches, letter, false)
        }
    }

    @Test fun `places an original at the exact size`() {
        val output = folder.newFile()
        val layout = PageLayout.place(4.0 / 3, threeInches, letter, false)
        PhotoPdf.create(pixels, 40, 30, output, layout, letter)
        assertEquals(listOf(216.0, 0.0, 0.0, 162.0, 198.0, 315.0), matrix(output))
    }

    @Test fun `applies the width to a sideways photo as it is viewed`() {
        // A photo viewed as 30 x 40, drawn as stored (40 x 30) on the portrait page it asked for.
        val input = pdf("q 1056 0 0 792 -222 0 cm /X4 Do Q")
        assertThrows(SidewaysPhoto::class.java) {
            PhotoPdf.resize(input, folder.newFile(), true, threeInches, letter, false)
        }
        val output = folder.newFile()
        assertTrue(PhotoPdf.resize(input, output, true, threeInches, letter, false, turnUpright = true))
        assertEquals(listOf(0.0, -288.0, 216.0, 0.0, 198.0, 540.0), matrix(output).map { it + 0.0 })
    }
}
