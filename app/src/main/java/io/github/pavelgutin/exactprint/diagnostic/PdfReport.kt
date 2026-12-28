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
