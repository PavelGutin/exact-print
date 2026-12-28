package io.github.pavelgutin.exactprint

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView

class MainActivity : Activity() {
    private lateinit var size: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val pad = (20 * resources.displayMetrics.density).toInt()
        val column = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(pad, pad, pad, pad)
        }
        fun text(value: String, sp: Float) = TextView(this).apply {
            text = value
            textSize = sp
            setPadding(0, 0, 0, pad / 2)
        }.also(column::addView)
        fun button(label: String, action: () -> Unit) = column.addView(Button(this).apply {
            text = label
            setOnClickListener { action() }
        })
        text(getString(R.string.app_name), 26f)
        text("1. Turn on Exact Print in Print settings.\n" +
            "2. In Google Photos, open a photo and choose Print.\n" +
            "3. Choose the printer marked Exact Print.\n" +
            "4. To change the size, expand the print options and tap More options.", 16f)
        button("Print settings") { startActivity(Intent(android.provider.Settings.ACTION_PRINT_SETTINGS)) }
        button("Photo size") { startActivity(Intent(this, PhotoSizeActivity::class.java)) }
        size = text("", 16f)
        text("Version ${BuildConfig.VERSION_NAME}. Photos are sent only to your printer.", 14f)
        setContentView(ScrollView(this).apply {
            fitsSystemWindows = true
            addView(column)
        })
    }

    override fun onResume() {
        super.onResume()
        size.text = "Current photo size: ${PhotoSize.describe(Settings(this).photoSize)}"
    }
}
