package io.github.pavelgutin.exactprint.diagnostic

import java.io.ByteArrayOutputStream
import java.util.zip.DataFormatException
import java.util.zip.Inflater

/** Describes images and drawing commands in a simple PDF, without including any image data. */
object PdfReport {
    private const val MAX_CONTENT = 3000
    private val length = Regex("""/Length\s+(\d+)(?!\s+\d+\s+R)\b""")
    private val image = Regex("""/Subtype\s*/Image\b""")
    private val mediaBox = Regex("""/MediaBox\s*\[[^\]]*]""")
    private val drawsObject = Regex("""/\S+\s+Do\b""")

    fun describe(pdf: ByteArray): String {
        val text = String(pdf, Charsets.ISO_8859_1)
        val out = StringBuilder()
        var pos = 0
        var images = 0
        while (true) {
            val keyword = text.indexOf("stream", pos)
            if (keyword < 0) break
            pos = keyword + 6
            if (text.startsWith("end", keyword - 3)) continue
            var start = pos
            if (text.startsWith("\r\n", start)) start += 2
            else if (text.startsWith("\n", start)) start += 1
            else continue
            val objectStart = text.lastIndexOf(" obj", keyword)
            if (objectStart < 0) continue
            val dict = text.substring(objectStart + 4, keyword)
            val size = length.find(dict)?.groupValues?.get(1)?.toIntOrNull()
            val end = (if (size != null) start.toLong() + size
                else text.indexOf("endstream", start).toLong())
                .let { if (it < start || it > pdf.size) pdf.size else it.toInt() }
            pos = end

            if (image.containsMatchIn(dict)) {
                images++
                out.append("Image $images: ").append(dict.replace(Regex("\\s+"), " ").trim().take(500)).append('\n')
                out.append(whiteBorders(dict, pdf, start, end))
            } else {
                val content = if ("/FlateDecode" in dict) inflate(pdf, start, end)
                    else String(pdf, start, minOf(end - start, 100_000), Charsets.ISO_8859_1)
                if (drawsObject.containsMatchIn(content)) {
                    out.append("Drawing dictionary: ").append(dict.replace(Regex("\\s+"), " ").trim().take(500))
                    out.append("\nDrawing commands:\n").append(content.take(MAX_CONTENT)).append('\n')
                }
            }
        }
        val boxes = mediaBox.findAll(text).map { it.value }.distinct().take(5).joinToString()
        return "Page boxes: ${boxes.ifEmpty { "not found" }}\nImages found: $images\n$out"
    }

    /** White borders mean the app fitted the photo to the page; none suggests it was cropped to fill. */
    private fun whiteBorders(dict: String, pdf: ByteArray, start: Int, end: Int): String {
        fun number(key: String) = Regex("/$key\\s+(\\d+)").find(dict)?.groupValues?.get(1)?.toIntOrNull() ?: 0
        val width = number("Width")
        val height = number("Height")
        val bytes = width.toLong() * height * 3
        if ("/DeviceRGB" !in dict || "/FlateDecode" !in dict || "/Predictor" in dict ||
            number("BitsPerComponent") != 8 || bytes !in 1..60_000_000) return "White borders: not checked\n"
        val rgb = ByteArray(bytes.toInt())
        val inflater = Inflater()
        try {
            inflater.setInput(pdf, start, end - start)
            var filled = 0
            while (filled < rgb.size) {
                val count = inflater.inflate(rgb, filled, rgb.size - filled)
                if (count == 0) return "White borders: image data incomplete\n"
                filled += count
            }
        } catch (_: DataFormatException) {
            return "White borders: image data unreadable\n"
        } finally {
            inflater.end()
        }
        fun white(x: Int, y: Int) = (0..2).all { (rgb[(y * width + x) * 3 + it].toInt() and 255) >= 250 }
        fun whiteRow(y: Int) = (0 until width).all { white(it, y) }
        fun whiteColumn(x: Int) = (0 until height).all { white(x, it) }
        val top = (0 until height).takeWhile(::whiteRow).size
        val bottom = (height - 1 downTo 0).takeWhile(::whiteRow).size
        val left = (0 until width).takeWhile(::whiteColumn).size
        val right = (width - 1 downTo 0).takeWhile(::whiteColumn).size
        return "White borders in pixels: left $left, top $top, right $right, bottom $bottom\n"
    }

    private fun inflate(data: ByteArray, start: Int, end: Int): String {
        val inflater = Inflater()
        val out = ByteArrayOutputStream()
        try {
            inflater.setInput(data, start, end - start)
            val buffer = ByteArray(8192)
            while (!inflater.finished() && out.size() < 100_000) {
                val count = inflater.inflate(buffer)
                if (count == 0) break
                out.write(buffer, 0, count)
            }
        } catch (_: DataFormatException) {
            // Keep whatever was readable.
        } finally {
            inflater.end()
        }
        return String(out.toByteArray(), Charsets.ISO_8859_1)
    }
}
