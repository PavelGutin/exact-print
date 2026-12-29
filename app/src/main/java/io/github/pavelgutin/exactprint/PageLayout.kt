package io.github.pavelgutin.exactprint

/** A sheet of paper in points, always described upright (portrait). */
data class Sheet(val width: Double, val height: Double, val margin: Double) {
    fun printableWidth(landscape: Boolean) = (if (landscape) height else width) - 2 * margin
    fun printableHeight(landscape: Boolean) = (if (landscape) width else height) - 2 * margin
}

/** Size of the printed photo as the viewer sees it, and whether the page is turned sideways. */
data class PhotoLayout(val width: Double, val height: Double, val landscape: Boolean)

open class PrintProblem(message: String) : Exception(message)

/** The app drew the photo sideways, ignoring the rotation stored in it. */
class SidewaysPhoto : PrintProblem("The app sent this photo sideways.")

/** The app sent only a cropped, low-resolution picture of the page. */
class FlattenedPhoto : PrintProblem("The app sent only a cropped, low-resolution copy of this photo.")

object PageLayout {
    private const val TOLERANCE = 0.01

    /** [aspect] is the photo's width divided by its height. */
    fun place(aspect: Double, size: PhotoSize?, sheet: Sheet, preferLandscape: Boolean): PhotoLayout {
        require(aspect.isFinite() && aspect > 0)
        if (size == null) return largest(aspect, sheet, aspect > 1)

        val width = if (size.side == Side.WIDTH) size.points else size.points * aspect
        val height = if (size.side == Side.HEIGHT) size.points else size.points / aspect
        for (landscape in listOf(preferLandscape, !preferLandscape)) {
            if (width <= sheet.printableWidth(landscape) + TOLERANCE &&
                height <= sheet.printableHeight(landscape) + TOLERANCE) {
                return PhotoLayout(width, height, landscape)
            }
        }
        val best = listOf(true, false).map { largest(aspect, sheet, it) }.maxBy { it.width }
        val limit = size.unit.formatMaximum(if (size.side == Side.WIDTH) best.width else best.height)
        throw PrintProblem("${PhotoSize.describe(size)} doesn't fit this paper. The most for this photo is $limit ${size.side.label}.")
    }

    private fun largest(aspect: Double, sheet: Sheet, landscape: Boolean): PhotoLayout {
        val width = minOf(sheet.printableWidth(landscape), sheet.printableHeight(landscape) * aspect)
        return PhotoLayout(width, width / aspect, landscape)
    }
}
