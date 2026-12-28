package io.github.pavelgutin.exactprint.diagnostic

import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.ParcelFileDescriptor
import android.print.PrintAttributes
import android.print.PrinterCapabilitiesInfo
import android.print.PrinterId
import android.print.PrinterInfo
import android.printservice.PrintJob
import android.printservice.PrintService
import android.printservice.PrinterDiscoverySession
import java.io.File
import java.util.Date
import kotlin.concurrent.thread

class DiagnosticPrintService : PrintService() {
    private val main = Handler(Looper.getMainLooper())

    override fun onCreatePrinterDiscoverySession() = object : PrinterDiscoverySession() {
        override fun onStartPrinterDiscovery(priorityList: MutableList<PrinterId>) = publish()
        override fun onStopPrinterDiscovery() = Unit
        override fun onValidatePrinters(printerIds: MutableList<PrinterId>) = publish()
        override fun onStartPrinterStateTracking(printerId: PrinterId) = publish()
        override fun onStopPrinterStateTracking(printerId: PrinterId) = Unit
        override fun onDestroy() = Unit

        private fun publish() = addPrinters(listOf(diagnosticPrinter()))
    }

    private fun diagnosticPrinter(): PrinterInfo {
        val id = generatePrinterId("diagnostic")
        val capabilities = PrinterCapabilitiesInfo.Builder(id)
            .addMediaSize(PrintAttributes.MediaSize.NA_LETTER, true)
            .addMediaSize(PrintAttributes.MediaSize.ISO_A4, false)
            .addMediaSize(PrintAttributes.MediaSize.NA_INDEX_4X6, false)
            // Oversized pages show whether apps render more pixels for larger paper.
            .addMediaSize(PrintAttributes.MediaSize("test_letter_x4", "Test: Letter x4", 34000, 44000), false)
            .addMediaSize(PrintAttributes.MediaSize("test_square", "Test: Square", 40000, 40000), false)
            .addResolution(PrintAttributes.Resolution("600", "600 dpi", 600, 600), true)
            .setColorModes(
                PrintAttributes.COLOR_MODE_COLOR or PrintAttributes.COLOR_MODE_MONOCHROME,
                PrintAttributes.COLOR_MODE_COLOR)
            .setMinMargins(PrintAttributes.Margins(170, 170, 170, 170))
            .build()
        return PrinterInfo.Builder(id, getString(R.string.app_name), PrinterInfo.STATUS_IDLE)
            .setDescription("Creates a report; prints nothing")
            .setCapabilities(capabilities)
            .build()
    }

    override fun onPrintJobQueued(job: PrintJob) {
        if (!job.start()) return
        val source = job.document.data
        if (source == null) {
            job.fail("The app sent no document")
            return
        }
        val info = job.document.info
        val attributes = job.info.attributes
        val width = if (job.hasAdvancedOption(WIDTH_OPTION)) job.getAdvancedStringOption(WIDTH_OPTION) else "not set"
        val label = job.info.label
        val header = """
            Exact Print Diagnostic 0.2.0, ${Date()}
            Phone: ${Build.MANUFACTURER} ${Build.MODEL}, Android ${Build.VERSION.RELEASE} (SDK ${Build.VERSION.SDK_INT})
            Job name: $label
            Document name: ${info.name}
            Content type: ${info.contentType} (0 = document, 1 = photo, -1 = unknown)
            Pages: ${info.pageCount}
            Paper: ${attributes.mediaSize}
            Margins: ${attributes.minMargins}
            Width from More options: $width
        """.trimIndent()

        thread {
            val pdf = File(cacheDir, "job-${System.nanoTime()}.pdf")
            val result = runCatching {
                ParcelFileDescriptor.AutoCloseInputStream(source).use { input ->
                    pdf.outputStream().use { input.copyTo(it) }
                }
                val text = "$header\nPDF bytes: ${pdf.length()}\n${PdfReport.describe(pdf.readBytes())}"
                val originals = OriginalFinder.describe(this, listOf(label, info.name))
                reportFile(this).appendText("$text$originals\n==========\n")
            }
            pdf.delete()
            main.post {
                if (job.isCancelled) return@post
                result.fold({ job.complete() }, { job.fail(it.toString()) })
            }
        }
    }

    override fun onRequestCancelPrintJob(job: PrintJob) {
        job.cancel()
    }
}
