package io.github.pavelgutin.exactprint

import java.math.BigDecimal
import java.math.RoundingMode

enum class LengthUnit(val label: String, private val perInch: Double) {
    INCHES("in", 1.0), CENTIMETERS("cm", 2.54), MILLIMETERS("mm", 25.4);

    fun toPoints(value: Double) = value / perInch * 72
    fun fromPoints(points: Double) = points / 72 * perInch

    /** Rounds down, so a suggested maximum always fits. */
    fun formatMaximum(points: Double): String =
        BigDecimal(fromPoints(points)).setScale(if (this == MILLIMETERS) 0 else 2, RoundingMode.DOWN)
            .stripTrailingZeros().toPlainString() + " " + label
}

enum class Side(val label: String) { WIDTH("wide"), HEIGHT("tall") }

/** One requested dimension of the printed photo. The other always follows from the photo's shape. */
data class PhotoSize(val value: Double, val unit: LengthUnit, val side: Side) {
    val points get() = unit.toPoints(value)

    fun encode() = "$value|${unit.name}|${side.name}"

    companion object {
        const val FIT = "fit"

        /** Returns null for "fit to page". */
        fun decode(text: String?): PhotoSize? {
            val parts = text?.split('|') ?: return null
            if (parts.size != 3) return null
            val value = parts[0].toDoubleOrNull()?.takeIf { it.isFinite() && it > 0 } ?: return null
            val unit = LengthUnit.entries.find { it.name == parts[1] } ?: return null
            val side = Side.entries.find { it.name == parts[2] } ?: return null
            return PhotoSize(value, unit, side)
        }

        fun describe(size: PhotoSize?) = if (size == null) "fit to page" else
            "${BigDecimal.valueOf(size.value).stripTrailingZeros().toPlainString()} ${size.unit.label} ${size.side.label}"
    }
}
