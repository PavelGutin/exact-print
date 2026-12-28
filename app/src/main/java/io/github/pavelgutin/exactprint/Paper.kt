package io.github.pavelgutin.exactprint

import android.print.PrintAttributes.MediaSize

/** Android paper sizes and their standard IPP names. */
object Paper {
    val byIppName: Map<String, MediaSize> = mapOf(
        "na_letter_8.5x11in" to MediaSize.NA_LETTER,
        "na_legal_8.5x14in" to MediaSize.NA_LEGAL,
        "na_ledger_11x17in" to MediaSize.NA_TABLOID,
        "na_executive_7.25x10.5in" to MediaSize.NA_MONARCH,
        "na_index-3x5_3x5in" to MediaSize.NA_INDEX_3X5,
        "na_index-4x6_4x6in" to MediaSize.NA_INDEX_4X6,
        "na_index-5x8_5x8in" to MediaSize.NA_INDEX_5X8,
        "iso_a3_297x420mm" to MediaSize.ISO_A3,
        "iso_a4_210x297mm" to MediaSize.ISO_A4,
        "iso_a5_148x210mm" to MediaSize.ISO_A5,
        "iso_a6_105x148mm" to MediaSize.ISO_A6,
        "iso_b5_176x250mm" to MediaSize.ISO_B5,
        "jis_b5_182x257mm" to MediaSize.JIS_B5,
        "jis_b6_128x182mm" to MediaSize.JIS_B6,
        "jpn_hagaki_100x148mm" to MediaSize.JPN_HAGAKI,
    )

    fun ippName(size: MediaSize): String? =
        byIppName.entries.find { it.value.asPortrait() == size.asPortrait() }?.key

    fun sheet(size: MediaSize, marginMils: Int): Sheet {
        val portrait = size.asPortrait()
        return Sheet(portrait.widthMils * 0.072, portrait.heightMils * 0.072, marginMils * 0.072)
    }
}
