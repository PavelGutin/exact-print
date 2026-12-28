package io.github.pavelgutin.exactprint

import com.hp.jipp.encoding.Attribute
import com.hp.jipp.encoding.AttributeType
import com.hp.jipp.encoding.IppInputStream
import com.hp.jipp.encoding.IppPacket
import com.hp.jipp.encoding.Tag
import com.hp.jipp.model.JobState
import com.hp.jipp.model.Types
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URI
import java.net.URL

data class IppCapabilities(
    val media: List<String>,
    val defaultMedia: String?,
    /** Largest unprintable margin, in hundredths of a millimeter. */
    val margin: Int,
    val color: Boolean,
    val duplex: Boolean,
    val pdf: Boolean,
)

data class IppJobOptions(
    val name: String,
    val media: String,
    val copies: Int,
    val color: Boolean,
    val sides: String,
    /** Print at 100%, so the printer cannot rescale an exact layout. */
    val exactScale: Boolean,
)

/** Talks IPP to one printer. All calls block. */
class IppPrinter(private val uri: URI) {

    fun capabilities(): IppCapabilities {
        val reply = send(IppPacket.getPrinterAttributes(uri,
            Types.mediaSupported, Types.mediaDefault, Types.mediaReady,
            Types.mediaTopMarginSupported, Types.mediaBottomMarginSupported,
            Types.mediaLeftMarginSupported, Types.mediaRightMarginSupported,
            Types.printColorModeSupported, Types.sidesSupported, Types.documentFormatSupported))
        val group = Tag.printerAttributes
        val ready = reply.getStrings(group, Types.mediaReady)
        val margins = listOf(Types.mediaTopMarginSupported, Types.mediaBottomMarginSupported,
            Types.mediaLeftMarginSupported, Types.mediaRightMarginSupported)
            .flatMap { reply.getValues(group, it) }
        return IppCapabilities(
            media = reply.getStrings(group, Types.mediaSupported),
            defaultMedia = ready.firstOrNull() ?: reply.getString(group, Types.mediaDefault),
            margin = margins.maxOrNull() ?: DEFAULT_MARGIN,
            color = "color" in reply.getStrings(group, Types.printColorModeSupported),
            duplex = "two-sided-long-edge" in reply.getStrings(group, Types.sidesSupported),
            pdf = "application/pdf" in reply.getStrings(group, Types.documentFormatSupported),
        )
    }

    /** Returns the printer's job number, if it gave one. */
    fun print(pdf: File, options: IppJobOptions): Int? {
        val attributes = mutableListOf<Attribute<*>>(
            Types.media.of(options.media),
            Types.copies.of(options.copies),
            Types.sides.of(options.sides),
            Types.printColorMode.of(if (options.color) "color" else "monochrome"),
        )
        if (options.exactScale) attributes += Types.printScaling.of("none")
        val request = IppPacket.printJob(uri)
            .putOperationAttributes(
                Types.requestingUserName.of("Android"),
                Types.jobName.of(options.name),
                Types.documentFormat.of("application/pdf"))
            .putJobAttributes(attributes)
        return send(request, pdf).getValue(Tag.jobAttributes, Types.jobId)
    }

    fun jobState(jobId: Int): JobState? =
        send(IppPacket.getJobAttributes(uri, jobId, Types.jobState as AttributeType<*>))
            .getValue(Tag.jobAttributes, Types.jobState)

    fun cancel(jobId: Int) {
        send(IppPacket.cancelJob(uri, jobId).putOperationAttributes(Types.requestingUserName.of("Android")))
    }

    private fun send(request: IppPacket.Builder, document: File? = null): IppPacket {
        val connection = URL(uri.toString().replaceFirst("ipp", "http")).openConnection() as HttpURLConnection
        try {
            connection.requestMethod = "POST"
            connection.connectTimeout = 6_000
            connection.readTimeout = 60_000
            connection.doOutput = true
            connection.setRequestProperty("Content-Type", "application/ipp")
            connection.setChunkedStreamingMode(0)
            connection.outputStream.use { output ->
                request.build().write(output)
                document?.inputStream()?.use { it.copyTo(output) }
            }
            if (connection.responseCode != 200) throw IOException("Printer answered HTTP ${connection.responseCode}")
            val reply = IppInputStream(connection.inputStream.readBytes().inputStream()).readPacket()
            if (reply.code >= 0x100) throw IOException("Printer refused the request: ${reply.status.name}")
            return reply
        } finally {
            connection.disconnect()
        }
    }

    private companion object {
        const val DEFAULT_MARGIN = 635
    }
}
