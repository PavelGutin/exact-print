package io.github.pavelgutin.exactprint

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.os.Bundle
import android.print.PrintAttributes.MediaSize
import android.print.PrintJobInfo
import android.printservice.PrintService
import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.AdapterView
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.RadioButton
import android.widget.RadioGroup
import android.widget.ScrollView
import android.widget.Spinner
import android.widget.TextView
import java.math.BigDecimal

/**
 * Chooses the photo size. Opened by "More options" in the print dialog, or from the app.
 *
 * This is a pop-up on purpose. A full-screen activity stops the print dialog, after which newer
 * Android versions freeze the app being printed from, and the dialog then waits for it forever.
 */
class PhotoSizeActivity : Activity() {
    private lateinit var choice: RadioGroup
    private lateinit var value: EditText
    private lateinit var unit: Spinner
    private lateinit var amount: LinearLayout
    private lateinit var message: TextView
    private lateinit var diagram: PageDiagram
    private lateinit var save: Button
    private lateinit var paper: MediaSize
    private lateinit var sheet: Sheet

    @Suppress("DEPRECATION")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val job = intent.getParcelableExtra<PrintJobInfo>(PrintService.EXTRA_PRINT_JOB_INFO)
        val settings = Settings(this)
        val current = settings.photoSize
        paper = job?.attributes?.mediaSize ?: MediaSize.NA_LETTER
        sheet = Paper.sheet(paper, job?.attributes?.minMargins?.leftMils ?: 170)

        val density = resources.displayMetrics.density
        val pad = (20 * density).toInt()
        fun radio(id: Int, label: String) = RadioButton(this).apply {
            this.id = id
            text = label
            textSize = 17f
            minHeight = (48 * density).toInt()
        }
        choice = RadioGroup(this).apply {
            addView(radio(FIT_ID, "Fit to page"))
            addView(radio(WIDTH_ID, "Set width"))
            addView(radio(HEIGHT_ID, "Set height"))
        }
        value = EditText(this).apply {
            inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL
            contentDescription = "Size"
            textSize = 20f
            setSelectAllOnFocus(true)
            setText(current?.let { BigDecimal.valueOf(it.value).stripTrailingZeros().toPlainString() } ?: "4")
        }
        unit = Spinner(this).apply {
            adapter = ArrayAdapter(context, android.R.layout.simple_spinner_item, LengthUnit.entries.map { it.label })
                .apply { setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item) }
            minimumHeight = (48 * density).toInt()
            contentDescription = "Unit"
            setSelection((current?.unit ?: LengthUnit.INCHES).ordinal)
        }
        amount = LinearLayout(this).apply {
            // Aligning text baselines pushed the row's contents out of view.
            isBaselineAligned = false
            gravity = Gravity.CENTER_VERTICAL
            addView(value, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
            addView(unit, LinearLayout.LayoutParams((110 * density).toInt(), WRAP_CONTENT))
        }
        message = TextView(this).apply { textSize = 15f }
        diagram = PageDiagram(this)
        save = Button(this).apply {
            text = "Save"
            setOnClickListener {
                val size = chosen()
                settings.photoSize = size
                if (job != null) {
                    val builder = PrintJobInfo.Builder(job)
                    builder.putAdvancedOption(Settings.PHOTO_SIZE, size?.encode() ?: PhotoSize.FIT)
                    setResult(RESULT_OK, Intent().putExtra(PrintService.EXTRA_PRINT_JOB_INFO, builder.build()))
                }
                finish()
            }
        }
        val column = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(pad, pad, pad, pad)
            addView(TextView(context).apply {
                text = getString(R.string.photo_size)
                textSize = 26f
            })
            addView(choice)
            addView(amount)
            addView(message)
            addView(diagram, LinearLayout.LayoutParams(MATCH_PARENT, (200 * density).toInt()).apply { topMargin = pad })
            addView(save, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = pad })
        }
        setContentView(ScrollView(this).apply {
            addView(column)
        })

        choice.check(when (current?.side) { null -> FIT_ID; Side.WIDTH -> WIDTH_ID; Side.HEIGHT -> HEIGHT_ID })
        choice.setOnCheckedChangeListener { _, _ -> refresh() }
        value.addTextChangedListener(object : TextWatcher {
            override fun afterTextChanged(text: Editable) = refresh()
            override fun beforeTextChanged(text: CharSequence, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(text: CharSequence, start: Int, before: Int, count: Int) = Unit
        })
        unit.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long) = refresh()
            override fun onNothingSelected(parent: AdapterView<*>?) = Unit
        }
        refresh()
    }

    private fun chosen(): PhotoSize? {
        if (choice.checkedRadioButtonId == FIT_ID) return null
        val number = value.text.toString().replace(',', '.').toDoubleOrNull() ?: 0.0
        val side = if (choice.checkedRadioButtonId == WIDTH_ID) Side.WIDTH else Side.HEIGHT
        return PhotoSize(number, LengthUnit.entries[unit.selectedItemPosition], side)
    }

    private fun refresh() {
        val size = chosen()
        amount.visibility = if (size == null) View.GONE else View.VISIBLE
        val limit = sheet.height - 2 * sheet.margin
        val problem = when {
            size == null -> null
            size.value <= 0 -> "Enter a size."
            size.points > limit -> "The most this paper can hold is ${size.unit.formatMaximum(limit)}."
            else -> null
        }
        save.isEnabled = problem == null
        val paperName = paper.getLabel(packageManager)
        message.text = problem ?: when (size?.side) {
            null -> "The whole photo, as large as $paperName paper allows."
            Side.WIDTH -> "The height follows the photo's shape. Nothing is cropped. The drawing shows a 4:3 photo on $paperName."
            Side.HEIGHT -> "The width follows the photo's shape. Nothing is cropped. The drawing shows a 4:3 photo on $paperName."
        }
        val layout = if (problem != null) null else
            runCatching { PageLayout.place(4.0 / 3, size, sheet, !paper.isPortrait) }.getOrNull()
        diagram.show(sheet, layout)
    }

    private companion object {
        const val FIT_ID = 1
        const val WIDTH_ID = 2
        const val HEIGHT_ID = 3
    }
}

/** Draws a sheet with an example photo on it, to scale. */
class PageDiagram(context: Context) : View(context) {
    private var sheet: Sheet? = null
    private var layout: PhotoLayout? = null
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)

    fun show(sheet: Sheet, layout: PhotoLayout?) {
        this.sheet = sheet
        this.layout = layout
        contentDescription = "Example of the photo on the page"
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        val sheet = sheet ?: return
        val landscape = layout?.landscape == true
        val pageWidth = (if (landscape) sheet.height else sheet.width).toFloat()
        val pageHeight = (if (landscape) sheet.width else sheet.height).toFloat()
        val scale = minOf((width - 4) / pageWidth, (height - 4) / pageHeight)
        fun box(w: Float, h: Float, color: Int, style: Paint.Style) {
            paint.color = color
            paint.style = style
            paint.strokeWidth = 2f
            canvas.drawRect((width - w * scale) / 2, (height - h * scale) / 2,
                (width + w * scale) / 2, (height + h * scale) / 2, paint)
        }
        box(pageWidth, pageHeight, Color.WHITE, Paint.Style.FILL)
        box(pageWidth, pageHeight, Color.GRAY, Paint.Style.STROKE)
        layout?.let { box(it.width.toFloat(), it.height.toFloat(), Color.rgb(31, 95, 139), Paint.Style.FILL) }
    }
}
