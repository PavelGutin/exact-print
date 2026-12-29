package io.github.pavelgutin.exactprint

import android.content.SharedPreferences
import android.os.Handler
import android.os.Looper
import android.os.ParcelFileDescriptor
import android.print.PrintAttributes
import android.print.PrintAttributes.Margins
import android.print.PrintAttributes.MediaSize
import android.print.PrintAttributes.Resolution
import android.print.PrintDocumentInfo
import android.print.PrintJobId
import android.print.PrinterCapabilitiesInfo
import android.print.PrinterId
import android.print.PrinterInfo
import android.printservice.PrintJob
import android.printservice.PrintService
import android.printservice.PrinterDiscoverySession
import android.util.Log
import com.hp.jipp.model.JobState
import java.io.File
import java.net.URI
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import kotlin.math.ceil

class ExactPrintService : PrintService() {
    private val main = Handler(Looper.getMainLooper())
    private lateinit var settings: Settings
    private lateinit var workers: ExecutorService
    private val active = mutableMapOf<PrintJobId, ActiveJob>()

    private class ActiveJob {
        @Volatile var cancelled = false
    }

    override fun onCreate() {
        super.onCreate()
        settings = Settings(this)
        workers = Executors.newCachedThreadPool()
    }

    override fun onDestroy() {
        workers.shutdown()
        super.onDestroy()
    }

    override fun onCreatePrinterDiscoverySession(): PrinterDiscoverySession = Session()

    /**
     * Printers are always published together with their capabilities. If one is ever listed
     * without them, some print dialogs call it unavailable and do not recover.
     */
    private inner class Session : PrinterDiscoverySession(), SharedPreferences.OnSharedPreferenceChangeListener {
        private val finder = PrinterFinder(this@ExactPrintService) { name, uri ->
            settings.rememberPrinter(name, uri)
            publish(name)
            refresh(name)
        }
        private val published = mutableSetOf<String>()
        private var destroyed = false

        init {
            settings.prefs.registerOnSharedPreferenceChangeListener(this)
        }

        override fun onStartPrinterDiscovery(priorityList: MutableList<PrinterId>) {
            if (BuildConfig.DEBUG) publish(DRY_RUN)
            priorityList.forEach { publish(it.localId) }
            finder.start()
        }

        override fun onStopPrinterDiscovery() = finder.stop()

        override fun onValidatePrinters(printerIds: MutableList<PrinterId>) = printerIds.forEach { publish(it.localId) }

        override fun onStartPrinterStateTracking(printerId: PrinterId) {
            publish(printerId.localId)
            refresh(printerId.localId)
        }

        override fun onStopPrinterStateTracking(printerId: PrinterId) = Unit

        override fun onDestroy() {
            destroyed = true
            finder.stop()
            settings.prefs.unregisterOnSharedPreferenceChangeListener(this)
        }

        // Keeps the size shown under each printer's name up to date.
        override fun onSharedPreferenceChanged(prefs: SharedPreferences, key: String?) {
            if (key == Settings.PHOTO_SIZE) published.toList().forEach { publish(it) }
        }

        /** Asks the printer what it can do now. */
        private fun refresh(name: String) {
            val uri = settings.printerUri(name) ?: return
            workers.execute {
                val result = runCatching { IppPrinter(uri).capabilities() }
                main.post {
                    if (destroyed) return@post
                    result.onSuccess { settings.rememberCapabilities(name, it) }
                        .onFailure { Log.w(TAG, "Printer did not answer", it) }
                    publish(name, result.isSuccess)
                }
            }
        }

        private fun publish(name: String, reachable: Boolean = true) {
            if (destroyed) return
            val ipp = (if (name == DRY_RUN) DRY_RUN_CAPABILITIES.takeIf { BuildConfig.DEBUG } else settings.capabilities(name))
                ?.takeIf { it.pdf } ?: return
            published += name
            val id = generatePrinterId(name)
            addPrinters(listOf(
                PrinterInfo.Builder(id, name, if (reachable) PrinterInfo.STATUS_IDLE else PrinterInfo.STATUS_UNAVAILABLE)
                    .setDescription("Exact Print · Photo: ${PhotoSize.describe(settings.photoSize)}")
                    .setCapabilities(capabilities(id, ipp))
                    .build()))
        }
    }

    private fun capabilities(id: PrinterId, ipp: IppCapabilities): PrinterCapabilitiesInfo {
        val builder = PrinterCapabilitiesInfo.Builder(id)
        val sizes = ipp.media.mapNotNull { name -> Paper.byIppName[name]?.let { name to it } }
            .distinctBy { it.first }
            .ifEmpty { listOf("na_letter_8.5x11in" to MediaSize.NA_LETTER) }
        val default = sizes.find { it.first == ipp.defaultMedia } ?: sizes.first()
        sizes.forEach { builder.addMediaSize(it.second, it == default) }
        val margin = ceil(ipp.margin / 2.54).toInt()
        val color = PrintAttributes.COLOR_MODE_COLOR
        val mono = PrintAttributes.COLOR_MODE_MONOCHROME
        val single = PrintAttributes.DUPLEX_MODE_NONE
        val double = PrintAttributes.DUPLEX_MODE_LONG_EDGE or PrintAttributes.DUPLEX_MODE_SHORT_EDGE
        return builder
            .addResolution(Resolution("600", "600 dpi", 600, 600), true)
            .setMinMargins(Margins(margin, margin, margin, margin))
            .setColorModes(if (ipp.color) color or mono else mono, if (ipp.color) color else mono)
            .setDuplexModes(if (ipp.duplex) single or double else single, single)
            .build()
    }

    override fun onPrintJobQueued(job: PrintJob) {
        // PrintJob may be used only on the main thread, so read everything needed first.
        val info = job.info
        val printer = info.printerId?.localId
        val uri = printer?.let { settings.printerUri(it) }
        val attributes = info.attributes
        val mediaSize = attributes.mediaSize
        val media = mediaSize?.let { Paper.ippName(it) }
        if (!job.start()) return
        if (media == null || (uri == null && printer != DRY_RUN)) {
            job.fail("The printer or paper size is not available. Choose the printer again.")
            return
        }
        val source = job.document.data
        if (source == null) {
            job.fail("The app sent no document.")
            return
        }
        val isPhoto = job.document.info.contentType == PrintDocumentInfo.CONTENT_TYPE_PHOTO
        val size = if (job.hasAdvancedOption(Settings.PHOTO_SIZE)) {
            PhotoSize.decode(job.getAdvancedStringOption(Settings.PHOTO_SIZE))
        } else {
            settings.photoSize
        }
        val sheet = Paper.sheet(mediaSize, attributes.minMargins?.leftMils ?: 250)
        val options = IppJobOptions(
            name = info.label.toString().take(100),
            media = media,
            copies = info.copies,
            color = attributes.colorMode != PrintAttributes.COLOR_MODE_MONOCHROME,
            sides = when (attributes.duplexMode) {
                PrintAttributes.DUPLEX_MODE_LONG_EDGE -> "two-sided-long-edge"
                PrintAttributes.DUPLEX_MODE_SHORT_EDGE -> "two-sided-short-edge"
                else -> "one-sided"
            },
            exactScale = false,
        )
        val state = ActiveJob()
        active[job.id] = state

        workers.execute {
            val received = File.createTempFile("received", ".pdf", cacheDir)
            val resized = File.createTempFile("resized", ".pdf", cacheDir)
            val result = runCatching {
                ParcelFileDescriptor.AutoCloseInputStream(source).use { input ->
                    received.outputStream().use { input.copyTo(it) }
                }
                if (BuildConfig.DEBUG) received.copyTo(File(filesDir, "received.pdf"), overwrite = true)
                val landscape = !mediaSize.isPortrait
                val exact = try {
                    PhotoPdf.resize(received, resized, isPhoto, size, sheet, landscape)
                } catch (_: FlattenedPhoto) {
                    val original = OriginalFinder(this).find(received, sheet.margin) { state.cancelled }
                    OriginalPrinter.write(this, original, resized, size, sheet, landscape)
                    true
                } catch (_: SidewaysPhoto) {
                    val original = if (OriginalFinder.hasAccess(this)) {
                        try {
                            OriginalFinder(this).find(received, sheet.margin) { state.cancelled }
                        } catch (_: PrintProblem) {
                            null
                        }
                    } else null
                    if (original != null) {
                        OriginalPrinter.write(this, original, resized, size, sheet, landscape)
                        true
                    } else {
                        PhotoPdf.resize(received, resized, isPhoto, size, sheet, landscape, turnUpright = true)
                    }
                }
                val document = if (exact) resized else received
                if (state.cancelled) return@runCatching
                if (uri == null) {
                    document.copyTo(File(filesDir, "dry-run.pdf"), overwrite = true)
                } else {
                    deliver(job, state, uri, document, options.copy(exactScale = exact))
                }
            }
            received.delete()
            resized.delete()
            main.post {
                active.remove(job.id)
                if (state.cancelled) return@post
                result.onSuccess { job.complete() }.onFailure {
                    Log.w(TAG, "Print failed", it)
                    job.fail(if (it is PrintProblem) it.message else "Could not print: ${it.message ?: it.javaClass.simpleName}")
                }
            }
        }
    }

    /** Sends the document, then follows the job until the printer is done with it. */
    private fun deliver(job: PrintJob, state: ActiveJob, uri: URI, document: File, options: IppJobOptions) {
        val printer = IppPrinter(uri)
        val jobId = printer.print(document, options) ?: return
        val deadline = System.currentTimeMillis() + FOLLOW_MILLIS
        var stopped = false
        while (System.currentTimeMillis() < deadline) {
            if (state.cancelled) {
                runCatching { printer.cancel(jobId) }.onFailure { Log.w(TAG, "Cancel failed", it) }
                return
            }
            // The printer already has the job, so a failed status check is not a failed print.
            when (runCatching { printer.jobState(jobId) }.getOrNull()?.code) {
                JobState.Code.completed, null -> return
                JobState.Code.canceled -> throw PrintProblem("The job was canceled at the printer.")
                JobState.Code.aborted -> throw PrintProblem("The printer stopped the job.")
                JobState.Code.processingStopped -> if (!stopped) {
                    stopped = true
                    main.post { if (!state.cancelled) job.block("The printer needs attention.") }
                }
                else -> if (stopped) {
                    stopped = false
                    main.post { if (!state.cancelled) job.start() }
                }
            }
            Thread.sleep(1_500)
        }
    }

    override fun onRequestCancelPrintJob(job: PrintJob) {
        active[job.id]?.cancelled = true
        job.cancel()
    }

    private companion object {
        const val TAG = "ExactPrint"
        const val FOLLOW_MILLIS = 10 * 60 * 1000L

        /** Debug builds only: saves the finished PDF instead of printing it. */
        const val DRY_RUN = "Dry run (no paper)"
        val DRY_RUN_CAPABILITIES = IppCapabilities(
            media = listOf("na_letter_8.5x11in", "iso_a4_210x297mm", "na_index-4x6_4x6in"),
            defaultMedia = "na_letter_8.5x11in", margin = 432, color = true, duplex = false, pdf = true)
    }
}
