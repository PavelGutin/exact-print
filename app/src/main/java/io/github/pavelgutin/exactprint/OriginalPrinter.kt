package io.github.pavelgutin.exactprint

import android.content.Context
import android.graphics.Bitmap
import android.graphics.ColorSpace
import android.graphics.ImageDecoder
import android.os.Build
import java.io.ByteArrayOutputStream
import java.io.File
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

/** Lays out a photo from the phone, at no more detail than a printer can use. */
object OriginalPrinter {
    private const val MAX_DPI = 600
    private const val MAX_PIXELS = 24_000_000.0
    private const val JPEG_QUALITY = 97

    fun write(context: Context, photo: OriginalPhoto, output: File, size: PhotoSize?, sheet: Sheet, landscape: Boolean) {
        val layout = PageLayout.place(photo.width.toDouble() / photo.height, size, sheet, landscape)
        val scale = min(min(1.0, layout.width / 72 * MAX_DPI / photo.width),
            sqrt(MAX_PIXELS / (photo.width.toDouble() * photo.height)))
        // The decoder also turns the photo upright.
        val bitmap = ImageDecoder.decodeBitmap(ImageDecoder.createSource(context.contentResolver, photo.uri)) { decoder, _, _ ->
            decoder.setTargetSize((photo.width * scale).roundToInt().coerceAtLeast(1),
                (photo.height * scale).roundToInt().coerceAtLeast(1))
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            decoder.isMutableRequired = true
            decoder.setTargetColorSpace(ColorSpace.get(ColorSpace.Named.SRGB))
        }
        // Without this, the JPEG would carry HDR data that a printer cannot use.
        if (Build.VERSION.SDK_INT >= 34) bitmap.gainmap = null
        val jpeg = ByteArrayOutputStream()
        bitmap.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, jpeg)
        PhotoPdf.create(jpeg.toByteArray(), bitmap.width, bitmap.height, output, layout, sheet)
        bitmap.recycle()
    }
}
