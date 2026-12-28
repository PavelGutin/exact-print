package io.github.pavelgutin.exactprint

import android.app.Application
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader

class ExactPrintApp : Application() {
    override fun onCreate() {
        super.onCreate()
        PDFBoxResourceLoader.init(this)
    }
}
