package io.github.pavelgutin.exactprint.diagnostic

import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.provider.Settings
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import java.io.File

fun reportFile(context: Context) = File(context.filesDir, "report.txt")

class MainActivity : Activity() {
    private lateinit var report: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val pad = (16 * resources.displayMetrics.density).toInt()
        val column = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(pad, pad, pad, pad)
        }
        column.addView(TextView(this).apply {
            text = "1. Open Print settings and turn on Exact Print Diagnostic.\n" +
                "2. In Google Photos, open a photo, choose Print, and pick Exact Print Diagnostic.\n" +
                "3. Open More options, enter a width, and save.\n" +
                "4. Tap the print button, then come back here and copy the report."
            textSize = 16f
        })
        column.addView(Button(this).apply {
            text = "Print settings"
            setOnClickListener { startActivity(Intent(Settings.ACTION_PRINT_SETTINGS)) }
        })
        column.addView(Button(this).apply {
            text = "Copy report"
            setOnClickListener {
                getSystemService(ClipboardManager::class.java)
                    .setPrimaryClip(ClipData.newPlainText("Exact Print report", report.text))
            }
        })
        report = TextView(this).apply { setTextIsSelectable(true) }
        column.addView(report)
        setContentView(ScrollView(this).apply {
            fitsSystemWindows = true
            addView(column)
        })
    }

    override fun onResume() {
        super.onResume()
        val file = reportFile(this)
        report.text = if (file.exists()) file.readText() else "No report yet."
    }
}
