package io.github.pavelgutin.exactprint

import android.Manifest
import android.content.ContentUris
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.ColorSpace
import android.graphics.ImageDecoder
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.Build
import android.os.ParcelFileDescriptor
import android.provider.MediaStore
import android.util.Log
import android.util.Size
import java.io.File
import java.util.concurrent.Callable
import java.util.concurrent.Executors
import kotlin.math.max
import kotlin.math.roundToInt

class OriginalPhoto(val uri: Uri, val width: Int, val height: Int)

/**
 * Finds the photo on this phone that a flattened print page was made from.
 *
 * Newer Android versions reduce HDR photos to a cropped, low-resolution page. The page does not
 * say which photo it shows, so it is compared with the photos on the phone, newest first.
 */
class OriginalFinder(private val context: Context) {

    fun find(pdf: File, marginPoints: Double, cancelled: () -> Boolean): OriginalPhoto {
        if (!hasAccess(context)) {
            throw PrintProblem("This is an HDR photo. To print it, open Exact Print, tap Allow photo access, and choose Allow all.")
        }
        val page = render(pdf, marginPoints)
        val small = turns(page.shrink(SMALL))
        val large = turns(page.shrink(LARGE))
        val started = System.currentTimeMillis()
        val pool = Executors.newFixedThreadPool(6)
        var checked = 0
        try {
            for (batch in photos().chunked(BATCH)) {
                if (cancelled()) break
                val scores = pool.invokeAll(batch.map { uri -> Callable { uri to roughScore(uri, small) } }).map { it.get() }
                checked += batch.size
                val matches = scores.filter { it.second >= ROUGH_MATCH }.sortedByDescending { it.second }.take(20)
                    .mapNotNull { (uri, rough) -> closeScore(uri, large, rough) }
                val best = matches.filter { it.first >= CLOSE_MATCH }.maxByOrNull { it.first } ?: continue
                Log.i(TAG, "Found original after $checked photos, ${System.currentTimeMillis() - started} ms")
                // Of exact copies, use the one with the most detail.
                return matches.filter { it.first >= best.first - SAME_PHOTO }
                    .maxBy { it.second.width.toLong() * it.second.height }.second
            }
        } finally {
            pool.shutdownNow()
        }
        Log.i(TAG, "No original among $checked photos, ${System.currentTimeMillis() - started} ms")
        throw PrintProblem("Could not find the original of this HDR photo on the phone. If it is only in the cloud, download it first.")
    }

    /** Apps may draw a photo as stored, not as viewed, so every quarter turn is tried. */
    private fun turns(page: GrayImage) = generateSequence(page) { it.turned() }.take(4).toList()

    private class Pixels(val width: Int, val height: Int, val values: IntArray) {
        fun bestMatch(pages: List<GrayImage>): Double {
            val shapes = pages.take(2).map { GrayImage.fill(values, width, height, it.width, it.height) }
            return pages.withIndex().maxOf { (i, page) -> shapes[i % 2].similarity(page) }
        }

        fun shrink(longSide: Int): GrayImage {
            val scale = longSide.toDouble() / max(width, height)
            return GrayImage.fill(values, width, height,
                (width * scale).roundToInt().coerceAtLeast(1), (height * scale).roundToInt().coerceAtLeast(1))
        }
    }

    private fun pixels(bitmap: Bitmap, inset: Int = 0): Pixels {
        val width = bitmap.width - 2 * inset
        val height = bitmap.height - 2 * inset
        val values = IntArray(width * height)
        bitmap.getPixels(values, 0, width, inset, inset, width, height)
        return Pixels(width, height, values)
    }

    /** Draws the part of the page inside the margins, which the photo fills. */
    private fun render(pdf: File, marginPoints: Double): Pixels =
        ParcelFileDescriptor.open(pdf, ParcelFileDescriptor.MODE_READ_ONLY).use { file ->
            PdfRenderer(file).use { renderer ->
                renderer.openPage(0).use { page ->
                    val bitmap = Bitmap.createBitmap(page.width, page.height, Bitmap.Config.ARGB_8888)
                    bitmap.eraseColor(Color.WHITE)
                    page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_PRINT)
                    pixels(bitmap, marginPoints.roundToInt())
                }
            }
        }

    private fun photos(): List<Uri> {
        val collection = MediaStore.Images.Media.EXTERNAL_CONTENT_URI
        val ids = mutableListOf<Uri>()
        context.contentResolver.query(collection, arrayOf(MediaStore.Images.Media._ID), null, null,
            "${MediaStore.Images.Media.DATE_ADDED} DESC")?.use { cursor ->
            while (cursor.moveToNext()) ids += ContentUris.withAppendedId(collection, cursor.getLong(0))
        }
        return ids
    }

    private fun roughScore(uri: Uri, pages: List<GrayImage>): Double = runCatching {
        val thumbnail = context.contentResolver.loadThumbnail(uri, Size(320, 320), null)
        pixels(thumbnail.software()).bestMatch(pages)
    }.getOrDefault(0.0)

    private fun closeScore(uri: Uri, pages: List<GrayImage>, rough: Double): Pair<Double, OriginalPhoto>? = runCatching {
        var width = 0
        var height = 0
        val bitmap = ImageDecoder.decodeBitmap(ImageDecoder.createSource(context.contentResolver, uri)) { decoder, info, _ ->
            width = info.size.width
            height = info.size.height
            val scale = (2.0 * LARGE / minOf(width, height)).coerceAtMost(1.0)
            decoder.setTargetSize((width * scale).roundToInt().coerceAtLeast(1), (height * scale).roundToInt().coerceAtLeast(1))
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            decoder.setTargetColorSpace(ColorSpace.get(ColorSpace.Named.SRGB))
        }
        val score = pixels(bitmap).bestMatch(pages)
        if (BuildConfig.DEBUG) Log.i(TAG, "Candidate: rough %.4f, close %.5f, %d x %d".format(rough, score, width, height))
        score to OriginalPhoto(uri, width, height)
    }.getOrNull()

    private fun Bitmap.software() =
        if (config == Bitmap.Config.HARDWARE) copy(Bitmap.Config.ARGB_8888, false) else this

    companion object {
        private const val TAG = "ExactPrint"
        private const val SMALL = 32
        private const val LARGE = 384
        private const val BATCH = 60
        private const val ROUGH_MATCH = 0.85
        private const val CLOSE_MATCH = 0.99
        private const val SAME_PHOTO = 0.0005

        /** Android flattens HDR photos from version 14 on. */
        val needed = Build.VERSION.SDK_INT >= 34

        fun hasAccess(context: Context) = Build.VERSION.SDK_INT >= 33 &&
            context.checkSelfPermission(Manifest.permission.READ_MEDIA_IMAGES) == PackageManager.PERMISSION_GRANTED
    }
}
