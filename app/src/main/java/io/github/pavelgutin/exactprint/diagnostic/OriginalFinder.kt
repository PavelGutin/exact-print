package io.github.pavelgutin.exactprint.diagnostic

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.provider.MediaStore

/** Checks whether a print job's name identifies a photo stored on the phone. */
object OriginalFinder {
    fun describe(context: Context, names: List<String?>): String {
        if (context.checkSelfPermission(Manifest.permission.READ_MEDIA_IMAGES) != PackageManager.PERMISSION_GRANTED) {
            return "Originals: full photo access not granted\n"
        }
        val columns = arrayOf(
            MediaStore.Images.Media.DISPLAY_NAME,
            MediaStore.Images.Media.WIDTH,
            MediaStore.Images.Media.HEIGHT,
            MediaStore.Images.Media.ORIENTATION,
        )
        val out = StringBuilder()
        context.contentResolver.query(
            MediaStore.Images.Media.EXTERNAL_CONTENT_URI, columns, null, null, null
        )?.use { cursor ->
            out.append("Photos visible on phone: ${cursor.count}\n")
            val wanted = names.filterNotNull().filter { it.isNotBlank() }.toSet()
            var matches = 0
            while (cursor.moveToNext()) {
                val name = cursor.getString(0) ?: continue
                if (wanted.none { it.equals(name, true) || it.equals(name.substringBeforeLast('.'), true) }) continue
                matches++
                if (matches <= 5) {
                    out.append("Original match: $name, ${cursor.getInt(1)} x ${cursor.getInt(2)}, rotation ${cursor.getInt(3)}\n")
                }
            }
            out.append("Original matches: $matches\n")
        } ?: out.append("Originals: photo list unavailable\n")
        return out.toString()
    }
}
