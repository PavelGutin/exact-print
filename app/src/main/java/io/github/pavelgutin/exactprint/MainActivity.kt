package io.github.pavelgutin.exactprint

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.View
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView

class MainActivity : Activity() {
    private lateinit var size: TextView
    private lateinit var access: Button
    private lateinit var accessNote: TextView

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
        access = Button(this).apply {
            text = "Allow photo access"
            setOnClickListener { requestAccess() }
        }.also(column::addView)
        accessNote = text("Needed only for HDR photos. Android gives print services a cropped, blurry copy of those, " +
            "so Exact Print looks for the original on this phone. Choose Allow all.", 14f)
        size = text("", 16f)
        text("Version ${BuildConfig.VERSION_NAME}. Photos are sent only to your printer.", 14f)
        setContentView(ScrollView(this).apply {
            fitsSystemWindows = true
            addView(column)
        })
    }

    private fun requestAccess() {
        val permission = Manifest.permission.READ_MEDIA_IMAGES
        val asked = getPreferences(MODE_PRIVATE)
        // After a refusal Android stops showing the question, so open the app's settings instead.
        if (asked.getBoolean(permission, false) && !shouldShowRequestPermissionRationale(permission)) {
            startActivity(Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                Uri.fromParts("package", packageName, null)))
        } else {
            asked.edit().putBoolean(permission, true).apply()
            requestPermissions(arrayOf(permission), 1)
        }
    }

    override fun onResume() {
        super.onResume()
        val visibility = if (OriginalFinder.needed && !OriginalFinder.hasAccess(this)) View.VISIBLE else View.GONE
        access.visibility = visibility
        accessNote.visibility = visibility
        size.text = "Current photo size: ${PhotoSize.describe(Settings(this).photoSize)}"
    }
}
