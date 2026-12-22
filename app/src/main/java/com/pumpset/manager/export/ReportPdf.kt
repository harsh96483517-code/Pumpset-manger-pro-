package com.pumpset.manager.export

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.pdf.PdfDocument
import com.pumpset.manager.core.Report
import com.pumpset.manager.core.ReportTable
import com.pumpset.manager.data.OwnerProfile
import java.io.OutputStream

/** Multi-page A4 report (landscape when a table has many columns) with repeating table headers. */
object ReportPdf {
    private const val MARGIN = 36f
    private const val ROW_H = 18f

    private val rightAligned = Regex("""^-?(\u20B9[\d,.]+|[\d.,]+%?)$|^\d+h( \d+m)?$|^\d+m$|^\d+:\d{2}:\d{2}$""")

    fun fileName(report: Report): String =
        PdfStyle.safeName("${report.title} ${report.subtitle}") + ".pdf"

    fun write(report: Report, owner: OwnerProfile, out: OutputStream) {
        val landscape = report.tables.any { it.columns.size > 7 }
        val pageW = if (landscape) 842 else 595
        val pageH = if (landscape) 595 else 842
        val doc = PdfDocument()
        var pageNo = 0
        var page: PdfDocument.Page? = null
        var c: Canvas? = null
        var y = 0f

        fun footer() {
            val canvas = c ?: return
            canvas.drawText("${owner.businessName.ifBlank { "PumpSet Services" }}  |  ${report.title}", MARGIN, pageH - 20f, PdfStyle.paint(8f, PdfStyle.muted))
            canvas.drawText("Page $pageNo", pageW - MARGIN, pageH - 20f, PdfStyle.paint(8f, PdfStyle.muted, false, Paint.Align.RIGHT))
        }

        fun finishPage() {
            val p = page ?: return
            footer()
            doc.finishPage(p)
            page = null
            c = null
        }

        fun newPage() {
            finishPage()
            pageNo++
            val p = doc.startPage(PdfDocument.PageInfo.Builder(pageW, pageH, pageNo).create())
            page = p
            c = p.canvas
            y = MARGIN + 8f
        }

        fun ensure(height: Float) {
            if (page == null || y + height > pageH - 40f) newPage()
        }

        try {
            newPage()
            // ---- title block ----
            val canvas0 = c!!
            canvas0.drawRect(0f, 0f, pageW.toFloat(), 74f, PdfStyle.fill(PdfStyle.brand))
            canvas0.drawText(owner.businessName.ifBlank { "PumpSet Services" }, MARGIN, 32f, PdfStyle.paint(16f, PdfStyle.white, true))
            canvas0.drawText(report.title, MARGIN, 54f, PdfStyle.paint(12f, PdfStyle.white))
            canvas0.drawText(report.subtitle, pageW - MARGIN, 54f, PdfStyle.paint(10f, PdfStyle.white, false, Paint.Align.RIGHT))
            y = 98f

            // ---- summary ----
            if (report.summary.isNotEmpty()) {
                val cols = if (landscape) 4 else 3
                val cellW = (pageW - 2 * MARGIN) / cols
                report.summary.chunked(cols).forEach { line ->
                    ensure(40f)
                    line.forEachIndexed { i, (label, value) ->
                        val x = MARGIN + i * cellW
                        c!!.drawText(PdfStyle.fit(label, PdfStyle.paint(8.5f, PdfStyle.muted), cellW - 8f), x, y, PdfStyle.paint(8.5f, PdfStyle.muted))
                        c!!.drawText(PdfStyle.fit(value, PdfStyle.paint(13f, bold = true), cellW - 8f), x, y + 16f, PdfStyle.paint(13f, bold = true))
                    }
                    y += 38f
                }
                y += 4f
            }

            // ---- tables ----
            for (table in report.tables) {
                if (table.rows.isEmpty()) continue
                ensure(ROW_H * 3 + 24f)
                c!!.drawText(table.title, MARGIN, y + 6f, PdfStyle.paint(11f, PdfStyle.brand, true))
                y += 16f
                val widths = columnWidths(table, pageW - 2 * MARGIN)
                val aligns = table.columns.indices.map { col ->
                    val cells = table.rows.map { it.getOrElse(col) { "" } }.filter { it.isNotEmpty() }
                    cells.isNotEmpty() && cells.count { rightAligned.matches(it) } * 10 >= cells.size * 8
                }

                fun header() {
                    c!!.drawRect(MARGIN, y, pageW - MARGIN, y + ROW_H + 2f, PdfStyle.fill(PdfStyle.tint))
                    var x = MARGIN
                    table.columns.forEachIndexed { i, name ->
                        drawCell(c!!, name, x, y + 13f, widths[i], aligns[i], bold = true, color = PdfStyle.ink)
                        x += widths[i]
                    }
                    y += ROW_H + 2f
                }
                header()
                table.rows.forEachIndexed { index, row ->
                    if (y + ROW_H > pageH - 40f) { newPage(); header() }
                    if (index % 2 == 1) c!!.drawRect(MARGIN, y, pageW - MARGIN, y + ROW_H, PdfStyle.fill(PdfStyle.zebra))
                    var x = MARGIN
                    table.columns.indices.forEach { i ->
                        drawCell(c!!, row.getOrElse(i) { "" }, x, y + 12.5f, widths[i], aligns[i], bold = false, color = PdfStyle.ink)
                        x += widths[i]
                    }
                    y += ROW_H
                }
                table.footer?.let { footerRow ->
                    if (y + ROW_H > pageH - 40f) { newPage(); header() }
                    c!!.drawLine(MARGIN, y, pageW - MARGIN, y, PdfStyle.stroke(PdfStyle.brand, 1.2f))
                    var x = MARGIN
                    table.columns.indices.forEach { i ->
                        drawCell(c!!, footerRow.getOrElse(i) { "" }, x, y + 13f, widths[i], aligns[i], bold = true, color = PdfStyle.brand)
                        x += widths[i]
                    }
                    y += ROW_H + 2f
                }
                y += 18f
            }
            if (report.isEmpty) {
                ensure(30f)
                c!!.drawText("No records in this period.", MARGIN, y + 10f, PdfStyle.paint(11f, PdfStyle.muted))
            }
            finishPage()
            doc.writeTo(out)
        } finally {
            doc.close()
        }
    }

    private fun drawCell(c: Canvas, text: String, x: Float, baseline: Float, width: Float, right: Boolean, bold: Boolean, color: Int) {
        val paint = PdfStyle.paint(8.2f, color, bold, if (right) Paint.Align.RIGHT else Paint.Align.LEFT)
        val inner = width - 8f
        val shown = PdfStyle.fit(text, paint, inner)
        c.drawText(shown, if (right) x + width - 4f else x + 4f, baseline, paint)
    }

    /** Column widths proportional to the longest text in each column (clamped), summing to [total]. */
    private fun columnWidths(table: ReportTable, total: Float): List<Float> {
        val weights = table.columns.indices.map { i ->
            val longest = maxOf(
                table.columns[i].length,
                table.rows.maxOfOrNull { it.getOrElse(i) { "" }.length } ?: 0,
                table.footer?.getOrElse(i) { "" }?.length ?: 0,
            )
            longest.coerceIn(5, 26).toFloat()
        }
        val sum = weights.sum()
        return weights.map { it / sum * total }
    }
}
