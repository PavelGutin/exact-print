package io.github.pavelgutin.exactprint

import com.tom_roush.pdfbox.contentstream.PDFStreamEngine
import com.tom_roush.pdfbox.contentstream.operator.Operator
import com.tom_roush.pdfbox.contentstream.operator.state.Concatenate
import com.tom_roush.pdfbox.contentstream.operator.state.Restore
import com.tom_roush.pdfbox.contentstream.operator.state.Save
import com.tom_roush.pdfbox.cos.COSBase
import com.tom_roush.pdfbox.cos.COSName
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDResources
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.common.PDStream
import com.tom_roush.pdfbox.pdmodel.graphics.color.PDDeviceRGB
import com.tom_roush.pdfbox.pdmodel.graphics.form.PDFormXObject
import com.tom_roush.pdfbox.pdmodel.graphics.image.PDImageXObject
import com.tom_roush.pdfbox.util.Matrix
import java.io.File
import java.util.Locale
import kotlin.math.abs
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.sign

/**
 * Re-lays out a print job that holds one photo.
 *
 * Apps usually crop a photo only by drawing it larger than the page, so the PDF still holds the
 * whole image. The image data is reused as it is, without decoding or recompressing it.
 */
object PhotoPdf {
    /**
     * Returns false, leaving [output] unwritten, if the document is not a single photo.
     *
     * Google Photos picks the page direction from the photo as it is viewed, but may draw it as it
     * is stored: a portrait shot then lies sideways on a portrait page. Width and height would be
     * swapped, so this throws [SidewaysPhoto] unless [turnUpright] is set. Cameras nearly always
     * store such photos turned a quarter to the left; the opposite only puts the page upside down.
     */
    fun resize(input: File, output: File, isPhoto: Boolean, size: PhotoSize?, sheet: Sheet, landscape: Boolean,
               turnUpright: Boolean = false): Boolean =
        PDDocument.load(input).use { document ->
            if (document.numberOfPages != 1) return false
            val page = document.getPage(0)
            val finder = ImageFinder().apply { processPage(page) }
            if (isPhoto && finder.images.isEmpty()) {
                throw FlattenedPhoto()
            }
            if (finder.images.size != 1 || (finder.hasOtherContent && !isPhoto)) return false

            val (image, matrix) = finder.images.single()
            val a = matrix.getValue(0, 0).toDouble()
            val b = matrix.getValue(0, 1).toDouble()
            val c = matrix.getValue(1, 0).toDouble()
            val d = matrix.getValue(1, 1).toDouble()
            val scale = max(max(abs(a), abs(b)), max(abs(c), abs(d)))
            val upright = abs(b) < scale * 1e-3 && abs(c) < scale * 1e-3
            val sideways = abs(a) < scale * 1e-3 && abs(d) < scale * 1e-3
            if (upright == sideways) return false

            // Use the pixel shape rather than the drawn shape, which the app may have rounded.
            val pixelAspect = image.width.toDouble() / image.height
            val drawnAspect = if (upright) pixelAspect else 1 / pixelAspect
            val turned = isPhoto && abs(ln(drawnAspect)) > 0.01 && (drawnAspect > 1) != landscape
            if (turned && !turnUpright) throw SidewaysPhoto()
            val layout = PageLayout.place(if (turned) 1 / drawnAspect else drawnAspect, size, sheet, landscape)
            val drawnWidth = if (turned) layout.height else layout.width
            val drawnHeight = if (turned) layout.width else layout.height

            // Images of the unit square's x and y axes, keeping the app's rotation and mirroring.
            var x = if (upright) sign(a) * drawnWidth to 0.0 else 0.0 to sign(b) * drawnHeight
            var y = if (upright) 0.0 to sign(d) * drawnHeight else sign(c) * drawnWidth to 0.0
            if (turned) {
                x = x.second to -x.first
                y = y.second to -y.first
            }
            write(document, page, image, x, y, layout.landscape, sheet)
            document.save(output)
            true
        }

    /** Creates a page from an upright JPEG photo. */
    fun create(jpeg: ByteArray, width: Int, height: Int, output: File, layout: PhotoLayout, sheet: Sheet) {
        PDDocument().use { document ->
            val page = PDPage()
            document.addPage(page)
            val image = PDImageXObject(document, jpeg.inputStream(), COSName.DCT_DECODE, width, height, 8, PDDeviceRGB.INSTANCE)
            write(document, page, image, layout.width to 0.0, 0.0 to layout.height, layout.landscape, sheet)
            document.save(output)
        }
    }

    /** Centers the image; [acrossAxis] and [upAxis] are where its bottom and left edges point. */
    private fun write(document: PDDocument, page: PDPage, image: PDImageXObject,
                      acrossAxis: Pair<Double, Double>, upAxis: Pair<Double, Double>, landscape: Boolean, sheet: Sheet) {
        val x = if (landscape) -acrossAxis.second to acrossAxis.first else acrossAxis
        val y = if (landscape) -upAxis.second to upAxis.first else upAxis
        val left = sheet.width / 2 - (x.first + y.first) / 2
        val bottom = sheet.height / 2 - (x.second + y.second) / 2

        val content = String.format(Locale.ROOT, "q %.4f %.4f %.4f %.4f %.4f %.4f cm /Photo Do Q",
            x.first, x.second, y.first, y.second, left, bottom)
        val box = PDRectangle(sheet.width.toFloat(), sheet.height.toFloat())
        page.mediaBox = box
        page.cropBox = box
        page.rotation = 0
        page.resources = PDResources().apply { put(COSName.getPDFName("Photo"), image) }
        page.setContents(PDStream(document, content.byteInputStream()))
    }

    private class ImageFinder : PDFStreamEngine() {
        val images = mutableListOf<Pair<PDImageXObject, Matrix>>()
        var hasOtherContent = false

        init {
            addOperator(Concatenate())
            addOperator(Save())
            addOperator(Restore())
        }

        override fun processOperator(operator: Operator, operands: MutableList<COSBase>) {
            val name = operator.name
            if (name in PAINTING) hasOtherContent = true
            if (name != "Do") {
                super.processOperator(operator, operands)
                return
            }
            when (val item = resources.getXObject(operands[0] as COSName)) {
                is PDImageXObject -> images += item to graphicsState.currentTransformationMatrix.clone()
                is PDFormXObject -> showForm(item)
            }
        }
    }

    private val PAINTING = setOf("f", "F", "f*", "B", "B*", "b", "b*", "S", "s", "sh", "Tj", "TJ", "'", "\"", "BI")
}
