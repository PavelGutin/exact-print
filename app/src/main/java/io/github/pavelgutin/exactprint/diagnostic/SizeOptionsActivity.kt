package io.github.pavelgutin.exactprint.diagnostic

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.print.PrintJobInfo
import android.printservice.PrintService
import android.text.InputType
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView

const val WIDTH_OPTION = "photo_width_inches"

/** Opened by "More options" in the system print dialog. */
class SizeOptionsActivity : Activity() {
    @Suppress("DEPRECATION")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val job = intent.getParcelableExtra<PrintJobInfo>(PrintService.EXTRA_PRINT_JOB_INFO)
        if (job == null) {
            finish()
            return
        }
        val pad = (16 * resources.displayMetrics.density).toInt()
        val width = EditText(this).apply {
            hint = "For example, 3"
            inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL
        }
        setContentView(LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            fitsSystemWindows = true
            addView(LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(pad, pad, pad, pad)
                addView(TextView(context).apply {
                    text = "Photo width in inches (test only)"
                    textSize = 18f
                })
                addView(width)
                addView(Button(context).apply {
                    text = "Save"
                    setOnClickListener {
                        val updated = PrintJobInfo.Builder(job)
                            .apply { putAdvancedOption(WIDTH_OPTION, width.text.toString()) }
                            .build()
                        setResult(RESULT_OK, Intent().putExtra(PrintService.EXTRA_PRINT_JOB_INFO, updated))
                        finish()
                    }
                })
            }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))
        })
    }
}
